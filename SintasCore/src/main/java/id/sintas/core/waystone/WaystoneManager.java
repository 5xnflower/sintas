package id.sintas.core.waystone;

import id.sintas.core.SintasCore;
import id.sintas.core.feature.CasualSkillListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * Manages Lodestone-based Waystones:
 * - Admin CRUD (/sc waystone ...)
 * - Block protection (break, pistons, explosions, entity change)
 * - GLOBAL (always visible) and PUBLIC (discover by right-clicking) types
 * - Paginated ENDER_EYE destination GUI (no close button)
 * - Combat block, warmup timer (cancel on move/damage/combat), cooldown, SFX, and lightweight ambient sound
 */
public final class WaystoneManager implements Listener {

    private static final Pattern ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{2,32}$");
    private static final int GUI_SIZE = 45;
    private static final int PAGE_SIZE = 36;
    private static final int SLOT_PREV = 36;
    private static final int SLOT_INFO = 40;
    private static final int SLOT_NEXT = 44;

    private static final Set<Material> HAZARD_BLOCKS = EnumSet.of(
            Material.LAVA,
            Material.MAGMA_BLOCK,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.CACTUS,
            Material.SWEET_BERRY_BUSH,
            Material.POWDER_SNOW,
            Material.WITHER_ROSE,
            Material.POINTED_DRIPSTONE
    );

    private static final class PendingTeleport {
        final String targetId;
        final String targetName;
        final Location startLocation;
        final boolean levitationApplied;
        int secondsLeft;
        BukkitTask task;

        PendingTeleport(String targetId, String targetName, Location startLocation,
                        int secondsLeft, boolean levitationApplied) {
            this.targetId = targetId;
            this.targetName = targetName;
            this.startLocation = startLocation;
            this.secondsLeft = secondsLeft;
            this.levitationApplied = levitationApplied;
        }
    }

    private final SintasCore plugin;
    private final WaystoneStorage storage;
    private final CasualSkillListener casualSkillListener;

    private final Map<String, Waystone> byId = new ConcurrentHashMap<>();
    private final Map<String, Waystone> byBlockKey = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> discoveries = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntilMs = new ConcurrentHashMap<>();
    private final Map<UUID, PendingTeleport> pendingTeleports = new ConcurrentHashMap<>();

    private BukkitTask ambientTask;
    private BukkitTask ambientParticleTask;

    public WaystoneManager(SintasCore plugin, WaystoneStorage storage, CasualSkillListener casualSkillListener) {
        this.plugin = plugin;
        this.storage = storage;
        this.casualSkillListener = casualSkillListener;
    }

    // ------------------------------------------------------------------ Lifecycle

    public void init() {
        storage.init();
        byId.clear();
        byBlockKey.clear();
        for (Waystone ws : storage.loadAllWaystones()) {
            byId.put(ws.id(), ws);
            byBlockKey.put(ws.blockKey(), ws);
        }
        plugin.getLogger().info("Loaded " + byId.size() + " waystone(s) from waystones.db.");
    }

    public void start() {
        restartAmbientTask();
    }

    public void reload() {
        restartAmbientTask();
    }

    public void shutdown() {
        if (ambientTask != null) {
            ambientTask.cancel();
            ambientTask = null;
        }
        if (ambientParticleTask != null) {
            ambientParticleTask.cancel();
            ambientParticleTask = null;
        }
        for (UUID uuid : new ArrayList<>(pendingTeleports.keySet())) {
            cancelPendingSilent(uuid);
        }
        pendingTeleports.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof WaystoneGuiHolder) {
                p.closeInventory();
            }
        }
        storage.close();
    }

    private void restartAmbientTask() {
        if (ambientTask != null) {
            ambientTask.cancel();
            ambientTask = null;
        }
        if (ambientParticleTask != null) {
            ambientParticleTask.cancel();
            ambientParticleTask = null;
        }
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.enabled()) {
            return;
        }
        if (cfg.ambientEnabled()) {
            long interval = cfg.ambientIntervalTicks();
            ambientTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickAmbientSounds, interval, interval);
        }
        if (cfg.ambientParticlesEnabled()) {
            long particleInterval = cfg.ambientParticleIntervalTicks();
            ambientParticleTask = Bukkit.getScheduler().runTaskTimer(
                    plugin, this::tickAmbientParticles, particleInterval, particleInterval);
        }
    }

    private void tickAmbientSounds() {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.enabled() || !cfg.ambientEnabled()) {
            return;
        }
        if (byId.isEmpty() || Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }
        double radiusSq = cfg.ambientRadius() * cfg.ambientRadius();
        for (Waystone ws : byId.values()) {
            World world = Bukkit.getWorld(ws.world());
            if (world == null || world.getPlayers().isEmpty()) {
                continue;
            }
            if (!world.isChunkLoaded(ws.x() >> 4, ws.z() >> 4)) {
                continue;
            }
            Location center = new Location(world, ws.x() + 0.5, ws.y() + 0.5, ws.z() + 0.5);
            for (Player player : world.getPlayers()) {
                if (player.getLocation().distanceSquared(center) <= radiusSq) {
                    player.playSound(center, cfg.ambientSound(), SoundCategory.AMBIENT,
                            cfg.ambientVolume(), cfg.ambientPitch());
                }
            }
        }
    }

    private void tickAmbientParticles() {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.enabled() || !cfg.ambientParticlesEnabled()) {
            return;
        }
        if (byId.isEmpty() || Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }
        double radiusSq = cfg.ambientParticleRadius() * cfg.ambientParticleRadius();
        for (Waystone ws : byId.values()) {
            World world = Bukkit.getWorld(ws.world());
            if (world == null || world.getPlayers().isEmpty()) {
                continue;
            }
            if (!world.isChunkLoaded(ws.x() >> 4, ws.z() >> 4)) {
                continue;
            }
            double px = ws.x() + 0.5;
            double py = ws.y() + cfg.ambientParticleYOffset();
            double pz = ws.z() + 0.5;
            Location checkLoc = new Location(world, px, ws.y() + 0.5, pz);
            for (Player player : world.getPlayers()) {
                if (player.getLocation().distanceSquared(checkLoc) <= radiusSq) {
                    player.spawnParticle(
                            cfg.ambientParticle(),
                            px, py, pz,
                            cfg.ambientParticleCount(),
                            cfg.ambientParticleOffsetX(),
                            cfg.ambientParticleOffsetY(),
                            cfg.ambientParticleOffsetZ(),
                            cfg.ambientParticleExtra()
                    );
                }
            }
        }
    }

    // ------------------------------------------------------------------ Admin Operations

    public void createWaystone(Player admin, String rawId, WaystoneType type, String displayName) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (!ID_PATTERN.matcher(rawId).matches()) {
            plugin.messages().send(admin, "waystone-invalid-id");
            cfg.errorSound().play(admin);
            return;
        }
        String id = rawId.toLowerCase(Locale.ROOT);
        if (byId.containsKey(id)) {
            plugin.messages().send(admin, "waystone-exists", Placeholder.unparsed("id", id));
            cfg.errorSound().play(admin);
            return;
        }

        Block target = findTargetLodestone(admin);
        if (target == null) {
            plugin.messages().send(admin, "waystone-no-lodestone");
            cfg.errorSound().play(admin);
            return;
        }

        String blockKey = Waystone.blockKey(target);
        Waystone existingAtBlock = byBlockKey.get(blockKey);
        if (existingAtBlock != null) {
            plugin.messages().send(admin, "waystone-location-taken",
                    Placeholder.unparsed("id", existingAtBlock.id()));
            cfg.errorSound().play(admin);
            return;
        }

        String cleanName = displayName.trim();
        if (cleanName.isEmpty()) {
            cleanName = rawId;
        }
        Waystone ws = new Waystone(
                id,
                cleanName,
                type,
                target.getWorld().getName(),
                target.getX(),
                target.getY(),
                target.getZ(),
                System.currentTimeMillis()
        );
        if (!storage.insertWaystone(ws)) {
            plugin.messages().send(admin, "waystone-exists", Placeholder.unparsed("id", id));
            cfg.errorSound().play(admin);
            return;
        }

        byId.put(ws.id(), ws);
        byBlockKey.put(ws.blockKey(), ws);
        plugin.messages().send(admin, "waystone-created",
                Placeholder.unparsed("id", ws.id()),
                Placeholder.unparsed("name", ws.displayName()),
                Placeholder.unparsed("type", ws.type().displayLabel()),
                Placeholder.unparsed("world", ws.world()),
                Placeholder.unparsed("x", String.valueOf(ws.x())),
                Placeholder.unparsed("y", String.valueOf(ws.y())),
                Placeholder.unparsed("z", String.valueOf(ws.z())));
    }

    public void removeWaystone(CommandSender sender, String rawId) {
        String id = rawId.toLowerCase(Locale.ROOT);
        Waystone ws = byId.get(id);
        if (ws == null) {
            plugin.messages().send(sender, "waystone-not-found", Placeholder.unparsed("id", id));
            return;
        }
        storage.deleteWaystone(id);
        byId.remove(id);
        byBlockKey.remove(ws.blockKey());
        for (Set<String> set : discoveries.values()) {
            set.remove(id);
        }
        for (Map.Entry<UUID, PendingTeleport> entry : new ArrayList<>(pendingTeleports.entrySet())) {
            if (entry.getValue().targetId.equals(id)) {
                cancelPendingSilent(entry.getKey());
            }
        }
        plugin.messages().send(sender, "waystone-removed",
                Placeholder.unparsed("id", ws.id()),
                Placeholder.unparsed("name", ws.displayName()));
    }

    public void setWaystoneType(CommandSender sender, String rawId, WaystoneType newType) {
        String id = rawId.toLowerCase(Locale.ROOT);
        Waystone ws = byId.get(id);
        if (ws == null) {
            plugin.messages().send(sender, "waystone-not-found", Placeholder.unparsed("id", id));
            return;
        }
        if (!storage.updateWaystoneType(id, newType)) {
            plugin.messages().send(sender, "waystone-not-found", Placeholder.unparsed("id", id));
            return;
        }
        Waystone updated = ws.withType(newType);
        byId.put(id, updated);
        byBlockKey.put(updated.blockKey(), updated);
        plugin.messages().send(sender, "waystone-type-updated",
                Placeholder.unparsed("id", updated.id()),
                Placeholder.unparsed("name", updated.displayName()),
                Placeholder.unparsed("type", updated.type().displayLabel()));
    }

    public void listWaystones(CommandSender sender) {
        if (byId.isEmpty()) {
            plugin.messages().send(sender, "waystone-list-empty");
            return;
        }
        List<Waystone> sorted = new ArrayList<>(byId.values());
        sorted.sort(Comparator.comparing(Waystone::type).thenComparing(Waystone::displayName, String.CASE_INSENSITIVE_ORDER));
        plugin.messages().send(sender, "waystone-list-header",
                Placeholder.unparsed("count", String.valueOf(sorted.size())));
        for (Waystone ws : sorted) {
            plugin.messages().sendRaw(sender, "waystone-list-entry",
                    Placeholder.unparsed("id", ws.id()),
                    Placeholder.unparsed("name", ws.displayName()),
                    Placeholder.unparsed("type", ws.type().displayLabel()),
                    Placeholder.unparsed("world", ws.world()),
                    Placeholder.unparsed("x", String.valueOf(ws.x())),
                    Placeholder.unparsed("y", String.valueOf(ws.y())),
                    Placeholder.unparsed("z", String.valueOf(ws.z())));
        }
    }

    public List<String> listWaystoneIds() {
        List<String> ids = new ArrayList<>(byId.keySet());
        ids.sort(String.CASE_INSENSITIVE_ORDER);
        return ids;
    }

    private Block findTargetLodestone(Player player) {
        Block looked = player.getTargetBlockExact(6);
        if (looked != null && looked.getType() == Material.LODESTONE) {
            return looked;
        }
        Block under = player.getLocation().getBlock().getRelative(BlockFace.DOWN);
        if (under.getType() == Material.LODESTONE) {
            return under;
        }
        return null;
    }

    public boolean isWaystoneBlock(Block block) {
        return block != null
                && block.getType() == Material.LODESTONE
                && byBlockKey.containsKey(Waystone.blockKey(block));
    }

    // ------------------------------------------------------------------ Block Protection

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        if (isWaystoneBlock(event.getBlock())) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            plugin.messages().actionBar(player, "waystone-protected");
            cfg.errorSound().play(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        for (Block block : event.getBlocks()) {
            if (isWaystoneBlock(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        for (Block block : event.getBlocks()) {
            if (isWaystoneBlock(block)) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        event.blockList().removeIf(this::isWaystoneBlock);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        event.blockList().removeIf(this::isWaystoneBlock);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg == null || !cfg.protectBlocks()) {
            return;
        }
        if (isWaystoneBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Interaction & Discovery

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.LODESTONE) {
            return;
        }
        Waystone ws = byBlockKey.get(Waystone.blockKey(block));
        if (ws == null) {
            return;
        }
        event.setCancelled(true);

        Player player = event.getPlayer();
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (!cfg.enabled()) {
            plugin.messages().send(player, "waystone-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "waystone-combat-blocked");
            cfg.errorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isWaystoneBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.errorSound().play(player);
            return;
        }

        Set<String> playerDiscovered = getDiscoveries(player.getUniqueId());
        if (ws.type() == WaystoneType.PUBLIC && !playerDiscovered.contains(ws.id())) {
            if (storage.recordDiscovery(player.getUniqueId(), ws.id(), System.currentTimeMillis())) {
                playerDiscovered.add(ws.id());
            } else {
                // Ensure memory stays consistent even if already present in DB.
                playerDiscovered.add(ws.id());
            }
            cfg.discoverSound().play(player);
            plugin.messages().send(player, "waystone-discovered",
                    Placeholder.unparsed("name", ws.displayName()));
            return;
        }

        openGui(player, ws.id(), 0, true);
    }

    private Set<String> getDiscoveries(UUID uuid) {
        return discoveries.computeIfAbsent(uuid, k -> {
            Set<String> loaded = storage.loadDiscoveries(k);
            Set<String> concurrent = ConcurrentHashMap.newKeySet();
            concurrent.addAll(loaded);
            return concurrent;
        });
    }

    // ------------------------------------------------------------------ GUI

    public void openGui(Player player, String sourceWaystoneId, int requestedPage, boolean playOpenSound) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (!cfg.enabled()) {
            plugin.messages().send(player, "waystone-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "waystone-combat-blocked");
            cfg.errorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isWaystoneBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.errorSound().play(player);
            return;
        }

        Set<String> discovered = getDiscoveries(player.getUniqueId());
        List<Waystone> available = new ArrayList<>();
        for (Waystone ws : byId.values()) {
            if (ws.type() == WaystoneType.GLOBAL || discovered.contains(ws.id())) {
                available.add(ws);
            }
        }
        available.sort(Comparator.comparing(Waystone::type)
                .thenComparing(Waystone::displayName, String.CASE_INSENSITIVE_ORDER));

        int totalPages = Math.max(1, (int) Math.ceil(available.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));

        Map<Integer, String> slotMap = new HashMap<>();
        WaystoneGuiHolder holder = new WaystoneGuiHolder(player.getUniqueId(), sourceWaystoneId, page, totalPages, slotMap);
        Component title = cfg.title("main",
                "<gold><bold>Waystones</bold></gold> <dark_gray>(<page>/<total_pages>)</dark_gray>",
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages)));
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, title);
        holder.setInventory(inv);

        // Bottom navigation bar filler (no Close button).
        ItemStack filler = blankPane();
        for (int s = PAGE_SIZE; s < GUI_SIZE; s++) {
            inv.setItem(s, filler);
        }

        if (available.isEmpty()) {
            inv.setItem(13, cfg.item(
                    Material.BARRIER,
                    "empty",
                    "<red>No Waystones Available</red>",
                    List.of(
                            "<gray>Discover a public Waystone by</gray>",
                            "<gray>right-clicking its Lodestone.</gray>"
                    ),
                    false
            ));
        } else {
            Location playerLoc = player.getLocation();
            int start = page * PAGE_SIZE;
            int end = Math.min(start + PAGE_SIZE, available.size());
            int slot = 0;
            for (int i = start; i < end; i++) {
                Waystone ws = available.get(i);
                boolean isCurrent = ws.id().equalsIgnoreCase(sourceWaystoneId);
                String distance = formatDistance(playerLoc, ws);
                String path = isCurrent ? "entry-current" : "entry";
                String defName = isCurrent ? "<gold><bold><name></bold></gold>" : "<aqua><bold><name></bold></aqua>";
                List<String> defLore = isCurrent
                        ? List.of(
                        "<gray>Type: <yellow><type></yellow></gray>",
                        "<gray>World: <white><world></white></gray>",
                        "<gray>Coords: <white><x>, <y>, <z></white></gray>",
                        "<yellow>You are currently here.</yellow>"
                )
                        : List.of(
                        "<gray>Type: <yellow><type></yellow></gray>",
                        "<gray>World: <white><world></white></gray>",
                        "<gray>Coords: <white><x>, <y>, <z></white></gray>",
                        "<gray>Distance: <white><distance></white></gray>",
                        "<green>Click to travel.</green>"
                );
                inv.setItem(slot, cfg.item(
                        Material.ENDER_EYE,
                        path,
                        defName,
                        defLore,
                        isCurrent,
                        Placeholder.unparsed("name", ws.displayName()),
                        Placeholder.unparsed("id", ws.id()),
                        Placeholder.unparsed("type", ws.type().displayLabel()),
                        Placeholder.unparsed("world", ws.world()),
                        Placeholder.unparsed("x", String.valueOf(ws.x())),
                        Placeholder.unparsed("y", String.valueOf(ws.y())),
                        Placeholder.unparsed("z", String.valueOf(ws.z())),
                        Placeholder.unparsed("distance", distance)
                ));
                slotMap.put(slot, ws.id());
                slot++;
            }
        }

        if (page > 0) {
            inv.setItem(SLOT_PREV, cfg.item(
                    Material.ARROW,
                    "prev-page",
                    "<yellow>Previous Page</yellow>",
                    List.of("<gray>Go to page <white><prev></white>.</gray>"),
                    false,
                    Placeholder.unparsed("prev", String.valueOf(page))
            ));
        }
        inv.setItem(SLOT_INFO, cfg.item(
                Material.COMPASS,
                "page-info",
                "<gold>Page <page>/<total_pages></gold>",
                List.of("<gray>Total Waystones: <white><total></white></gray>"),
                false,
                Placeholder.unparsed("page", String.valueOf(page + 1)),
                Placeholder.unparsed("total_pages", String.valueOf(totalPages)),
                Placeholder.unparsed("total", String.valueOf(available.size()))
        ));
        if (page < totalPages - 1) {
            inv.setItem(SLOT_NEXT, cfg.item(
                    Material.ARROW,
                    "next-page",
                    "<yellow>Next Page</yellow>",
                    List.of("<gray>Go to page <white><next></white>.</gray>"),
                    false,
                    Placeholder.unparsed("next", String.valueOf(page + 2))
            ));
        }

        player.openInventory(inv);
        if (playOpenSound) {
            cfg.openSound().play(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof WaystoneGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            return;
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GUI_SIZE) {
            return;
        }

        WaystoneConfig cfg = plugin.waystoneConfig();
        if (slot == SLOT_PREV && holder.page() > 0) {
            openGui(player, holder.sourceWaystoneId(), holder.page() - 1, true);
            return;
        }
        if (slot == SLOT_NEXT && holder.page() < holder.totalPages() - 1) {
            openGui(player, holder.sourceWaystoneId(), holder.page() + 1, true);
            return;
        }

        String targetId = holder.slotToWaystoneId().get(slot);
        if (targetId == null) {
            return;
        }
        Waystone target = byId.get(targetId);
        if (target == null) {
            player.closeInventory();
            plugin.messages().send(player, "waystone-not-found", Placeholder.unparsed("id", targetId));
            cfg.errorSound().play(player);
            return;
        }
        if (target.id().equalsIgnoreCase(holder.sourceWaystoneId())) {
            plugin.messages().send(player, "waystone-already-here",
                    Placeholder.unparsed("name", target.displayName()));
            cfg.errorSound().play(player);
            return;
        }

        player.closeInventory();
        startTeleport(player, target);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof WaystoneGuiHolder) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Teleport Warmup & Cooldown

    private void startTeleport(Player player, Waystone target) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        UUID uuid = player.getUniqueId();
        if (!cfg.enabled()) {
            plugin.messages().send(player, "waystone-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(uuid)) {
            plugin.messages().send(player, "waystone-combat-blocked");
            cfg.errorSound().play(player);
            return;
        }
        if (pendingTeleports.containsKey(uuid)) {
            plugin.messages().send(player, "waystone-warmup-already-active");
            cfg.errorSound().play(player);
            return;
        }
        long now = System.currentTimeMillis();
        long cdUntil = cooldownUntilMs.getOrDefault(uuid, 0L);
        if (cdUntil > now) {
            long remSec = (long) Math.ceil((cdUntil - now) / 1000.0);
            plugin.messages().send(player, "waystone-cooldown",
                    Placeholder.unparsed("time", formatDuration(remSec)));
            cfg.errorSound().play(player);
            return;
        }
        if (Bukkit.getWorld(target.world()) == null) {
            plugin.messages().send(player, "waystone-world-missing",
                    Placeholder.unparsed("name", target.displayName()));
            cfg.errorSound().play(player);
            return;
        }

        int warmup = cfg.warmupSeconds();
        if (warmup <= 0) {
            executeTeleport(player, target);
            return;
        }

        boolean levitationApplied = false;
        if (cfg.warmupLevitationEnabled()) {
            int durationTicks = (warmup * 20) + 10;
            player.addPotionEffect(new PotionEffect(
                    PotionEffectType.LEVITATION,
                    durationTicks,
                    cfg.warmupLevitationAmplifier(),
                    false,
                    false,
                    false
            ));
            levitationApplied = true;
        }

        PendingTeleport pending = new PendingTeleport(target.id(), target.displayName(),
                player.getLocation().clone(), warmup, levitationApplied);
        pendingTeleports.put(uuid, pending);

        plugin.messages().send(player, "waystone-warmup-start",
                Placeholder.unparsed("name", target.displayName()),
                Placeholder.unparsed("seconds", String.valueOf(warmup)));
        plugin.messages().actionBar(player, "waystone-warmup-tick",
                Placeholder.unparsed("name", target.displayName()),
                Placeholder.unparsed("seconds", String.valueOf(warmup)));
        cfg.startSound().play(player);

        pending.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            PendingTeleport current = pendingTeleports.get(uuid);
            if (current != pending) {
                return;
            }
            Player online = Bukkit.getPlayer(uuid);
            if (online == null || !online.isOnline() || online.isDead()) {
                cancelPendingSilent(uuid);
                return;
            }
            WaystoneConfig liveCfg = plugin.waystoneConfig();
            if (liveCfg.blockInCombat() && casualSkillListener.isInCombatTag(uuid)) {
                cancelPending(online, "waystone-warmup-cancelled-combat");
                return;
            }
            Waystone dest = byId.get(pending.targetId);
            if (dest == null) {
                cancelPending(online, "waystone-world-missing");
                return;
            }
            pending.secondsLeft--;
            if (pending.secondsLeft > 0) {
                plugin.messages().actionBar(online, "waystone-warmup-tick",
                        Placeholder.unparsed("name", dest.displayName()),
                        Placeholder.unparsed("seconds", String.valueOf(pending.secondsLeft)));
                liveCfg.tickSound().play(online);
                return;
            }
            executeTeleport(online, dest);
        }, 20L, 20L);
    }

    private void executeTeleport(Player player, Waystone target) {
        UUID uuid = player.getUniqueId();
        cancelPendingSilent(uuid);

        WaystoneConfig cfg = plugin.waystoneConfig();
        World world = Bukkit.getWorld(target.world());
        if (world == null) {
            plugin.messages().send(player, "waystone-world-missing",
                    Placeholder.unparsed("name", target.displayName()));
            cfg.errorSound().play(player);
            return;
        }

        Location dest = findSafeDestination(world, target, player.getLocation().getYaw(), player.getLocation().getPitch());
        player.setFallDistance(0f);
        if (!player.teleport(dest)) {
            cfg.errorSound().play(player);
            return;
        }

        int cooldownSec = cfg.cooldownSeconds();
        if (cooldownSec > 0) {
            cooldownUntilMs.put(uuid, System.currentTimeMillis() + (cooldownSec * 1000L));
        }
        cfg.teleportSound().play(player);
        plugin.messages().send(player, "waystone-teleported",
                Placeholder.unparsed("name", target.displayName()));
    }

    private Location findSafeDestination(World world, Waystone ws, float yaw, float pitch) {
        WaystoneConfig cfg = plugin.waystoneConfig();
        int minR = cfg.teleportMinRadius();
        int maxR = cfg.teleportMaxRadius();
        int vSearch = cfg.teleportVerticalSearch();

        // Pass 1: random safe spot within the configured horizontal ring (default 3-5 blocks).
        Location primary = findSafeInRing(world, ws.x(), ws.y(), ws.z(), minR, maxR, vSearch, yaw, pitch);
        if (primary != null) {
            return primary;
        }

        // Pass 2: fallback rings (slightly outside, then closer inward, then slightly wider outward).
        Location outer1 = findSafeInRing(world, ws.x(), ws.y(), ws.z(), maxR + 1, maxR + 1, vSearch, yaw, pitch);
        if (outer1 != null) {
            return outer1;
        }
        for (int r = minR - 1; r >= 1; r--) {
            Location inner = findSafeInRing(world, ws.x(), ws.y(), ws.z(), r, r, vSearch, yaw, pitch);
            if (inner != null) {
                return inner;
            }
        }
        for (int r = maxR + 2; r <= maxR + 3; r++) {
            Location outer = findSafeInRing(world, ws.x(), ws.y(), ws.z(), r, r, vSearch, yaw, pitch);
            if (outer != null) {
                return outer;
            }
        }

        // Pass 3: absolute last resort if the entire surrounding area is blocked.
        return new Location(world, ws.x() + 0.5, ws.y() + 1.0, ws.z() + 0.5, yaw, pitch);
    }

    private Location findSafeInRing(World world, int cx, int cy, int cz,
                                    int minR, int maxR, int verticalSearch,
                                    float yaw, float pitch) {
        int minSq = minR * minR;
        int maxSq = maxR * maxR;
        List<int[]> offsets = new ArrayList<>();
        for (int dx = -maxR; dx <= maxR; dx++) {
            for (int dz = -maxR; dz <= maxR; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq >= minSq && distSq <= maxSq) {
                    offsets.add(new int[]{dx, dz});
                }
            }
        }
        Collections.shuffle(offsets, ThreadLocalRandom.current());
        for (int[] off : offsets) {
            int tx = cx + off[0];
            int tz = cz + off[1];
            Integer safeY = findSafeY(world, tx, cy, tz, verticalSearch);
            if (safeY != null) {
                return new Location(world, tx + 0.5, safeY, tz + 0.5, yaw, pitch);
            }
        }
        return null;
    }

    private Integer findSafeY(World world, int x, int baseY, int z, int verticalSearch) {
        int minY = world.getMinHeight() + 1;
        int maxY = world.getMaxHeight() - 2;
        if (baseY >= minY && baseY <= maxY && isSafeStandSpot(world, x, baseY, z)) {
            return baseY;
        }
        for (int dy = 1; dy <= verticalSearch; dy++) {
            int up = baseY + dy;
            if (up >= minY && up <= maxY && isSafeStandSpot(world, x, up, z)) {
                return up;
            }
            int down = baseY - dy;
            if (down >= minY && down <= maxY && isSafeStandSpot(world, x, down, z)) {
                return down;
            }
        }
        return null;
    }

    private boolean isSafeStandSpot(World world, int x, int y, int z) {
        Block floor = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return floor.isSolid()
                && !HAZARD_BLOCKS.contains(floor.getType())
                && feet.isPassable()
                && !feet.isLiquid()
                && !HAZARD_BLOCKS.contains(feet.getType())
                && head.isPassable()
                && !head.isLiquid()
                && !HAZARD_BLOCKS.contains(head.getType());
    }

    private void clearWarmupLevitation(Player player, boolean applied) {
        if (applied && player != null && player.isOnline()) {
            player.removePotionEffect(PotionEffectType.LEVITATION);
            player.setFallDistance(0f);
        }
    }

    public void cancelIfCombatTagged(Player player) {
        if (player == null) {
            return;
        }
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg != null && cfg.blockInCombat() && pendingTeleports.containsKey(player.getUniqueId())) {
            cancelPending(player, "waystone-warmup-cancelled-combat");
        }
    }

    private void cancelPending(Player player, String messageKey) {
        PendingTeleport pending = pendingTeleports.remove(player.getUniqueId());
        if (pending == null) {
            return;
        }
        if (pending.task != null) {
            pending.task.cancel();
        }
        clearWarmupLevitation(player, pending.levitationApplied);
        if (player.isOnline()) {
            plugin.messages().send(player, messageKey,
                    Placeholder.unparsed("name", pending.targetName));
            plugin.waystoneConfig().cancelSound().play(player);
        }
    }

    private void cancelPendingSilent(UUID uuid) {
        PendingTeleport pending = pendingTeleports.remove(uuid);
        if (pending == null) {
            return;
        }
        if (pending.task != null) {
            pending.task.cancel();
        }
        clearWarmupLevitation(Bukkit.getPlayer(uuid), pending.levitationApplied);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        PendingTeleport pending = pendingTeleports.get(uuid);
        if (pending == null) {
            return;
        }
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (!cfg.cancelOnMove()) {
            return;
        }
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Location start = pending.startLocation;
        if (start.getWorld() == null || !start.getWorld().equals(to.getWorld())) {
            cancelPending(event.getPlayer(), "waystone-warmup-cancelled-move");
            return;
        }
        // Check horizontal (X/Z) movement only so Levitation vertical lift never cancels warmup.
        double dx = to.getX() - start.getX();
        double dz = to.getZ() - start.getZ();
        double maxDist = cfg.moveCancelDistance();
        if ((dx * dx + dz * dz) > (maxDist * maxDist)) {
            cancelPending(event.getPlayer(), "waystone-warmup-cancelled-move");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getFinalDamage() <= 0.0) {
            return;
        }
        WaystoneConfig cfg = plugin.waystoneConfig();
        if (cfg.cancelOnDamage() && pendingTeleports.containsKey(player.getUniqueId())) {
            cancelPending(player, "waystone-warmup-cancelled-damage");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cancelPendingSilent(uuid);
        discoveries.remove(uuid);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        cancelPendingSilent(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ Utilities

    private static ItemStack blankPane() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static String formatDistance(Location from, Waystone ws) {
        World fromWorld = from.getWorld();
        if (fromWorld == null || !fromWorld.getName().equalsIgnoreCase(ws.world())) {
            return "Other world";
        }
        double dx = from.getX() - (ws.x() + 0.5);
        double dy = from.getY() - (ws.y() + 0.5);
        double dz = from.getZ() - (ws.z() + 0.5);
        long meters = Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
        return meters + "m";
    }

    private static String formatDuration(long seconds) {
        if (seconds < 60) {
            return seconds + "s";
        }
        long min = seconds / 60;
        long sec = seconds % 60;
        return sec == 0 ? min + "m" : min + "m " + sec + "s";
    }
}
