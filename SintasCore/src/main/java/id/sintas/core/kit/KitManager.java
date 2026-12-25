package id.sintas.core.kit;

import id.sintas.core.SintasCore;
import id.sintas.core.feature.CasualSkillListener;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Manages the NPC Kit GUI (/sc openkits <player>):
 * - Main GUI: Free Kits & Donor Kits (2 options only, no close button).
 * - Free Kits submenu: Starter, Booster, Media.
 * - Donor Kits submenu: Regular, Premium.
 * - Cooldowns stored atomically in SQLite (kits.db).
 */
public final class KitManager implements Listener {

    private static final int GUI_SIZE = 27;

    private final SintasCore plugin;
    private final KitStorage storage;
    private final CasualSkillListener casualSkillListener;

    public KitManager(SintasCore plugin, KitStorage storage, CasualSkillListener casualSkillListener) {
        this.plugin = plugin;
        this.storage = storage;
        this.casualSkillListener = casualSkillListener;
    }

    public void init() {
        storage.init();
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof KitGuiHolder) {
                p.closeInventory();
            }
        }
        storage.close();
    }

    // ------------------------------------------------------------------ GUIs

    public void openMainGui(Player player, boolean playOpenSound) {
        KitConfig cfg = plugin.kitConfig();
        if (cfg == null || !cfg.enabled()) {
            plugin.messages().send(player, "kit-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "kit-combat-blocked");
            cfg.errorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isKitBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.errorSound().play(player);
            return;
        }

        KitGuiHolder holder = new KitGuiHolder(player.getUniqueId(), KitGuiHolder.Screen.MAIN, Map.of());
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, cfg.title("main", "<gold><bold>Kits</bold></gold>"));
        holder.setInventory(inv);
        fillBorder27(inv);

        int freeSlot = cfg.itemSlot("free-category", 11);
        int donorSlot = cfg.itemSlot("donor-category", 15);
        inv.setItem(freeSlot, cfg.guiItem(
                "free-category",
                Material.CHEST,
                "<green><bold>Free Kits</bold></green>",
                List.of("<gray>Starter, Booster, and Media kits.</gray>", "<green>Click to view.</green>")
        ));
        inv.setItem(donorSlot, cfg.guiItem(
                "donor-category",
                Material.ENDER_CHEST,
                "<gold><bold>Donor Kits</bold></gold>",
                List.of("<gray>Regular and Premium membership kits.</gray>", "<yellow>Click to view.</yellow>")
        ));

        player.openInventory(inv);
        if (playOpenSound) {
            cfg.openSound().play(player);
        }
    }

    public void openCategoryGui(Player player, KitCategory category) {
        KitConfig cfg = plugin.kitConfig();
        if (cfg == null || !cfg.enabled()) {
            plugin.messages().send(player, "kit-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "kit-combat-blocked");
            cfg.errorSound().play(player);
            return;
        }
        if (plugin.skillManager() != null && plugin.skillManager().isKitBlocked(player.getUniqueId())) {
            plugin.messages().send(player, "bounty-lock-blocked",
                    Placeholder.unparsed("threshold", String.valueOf(plugin.skillConfig().bountyLockThreshold())));
            cfg.errorSound().play(player);
            return;
        }

        KitGuiHolder.Screen screen = category == KitCategory.FREE
                ? KitGuiHolder.Screen.FREE : KitGuiHolder.Screen.DONOR;
        String titleKey = category == KitCategory.FREE ? "free" : "donor";
        String titleFallback = category == KitCategory.FREE
                ? "<green><bold>Free Kits</bold></green>"
                : "<gold><bold>Donor Kits</bold></gold>";

        Map<Integer, String> slotMap = new HashMap<>();
        KitGuiHolder holder = new KitGuiHolder(player.getUniqueId(), screen, slotMap);
        Inventory inv = Bukkit.createInventory(holder, GUI_SIZE, cfg.title(titleKey, titleFallback));
        holder.setInventory(inv);
        fillBorder27(inv);

        long now = System.currentTimeMillis();
        Map<String, Long> cooldowns = storage.loadAllCooldowns(player.getUniqueId());

        for (KitDefinition kit : cfg.kits().values()) {
            if (kit.category() != category) {
                continue;
            }
            boolean hasPerm = hasKitPermission(player, kit);
            long nextClaim = cooldowns.getOrDefault(kit.id(), 0L);
            long remainingSec = nextClaim > now ? (long) Math.ceil((nextClaim - now) / 1000.0) : 0L;

            TagResolver res = TagResolver.resolver(
                    Placeholder.unparsed("cooldown", formatDuration(kit.cooldownSeconds())),
                    Placeholder.unparsed("remaining", formatDuration(remainingSec))
            );

            ItemStack icon = new ItemStack(kit.icon());
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(cfg.cleanParse(kit.name(), res));
                List<Component> loreOut = new ArrayList<>();
                for (String line : kit.lore()) {
                    loreOut.add(line == null || line.isEmpty() ? Component.empty() : cfg.cleanParse(line, res));
                }
                if (!hasPerm) {
                    loreOut.add(cfg.cleanParse(cfg.statusLine("status-locked",
                            "<red>Locked. Required rank not active.</red>"), res));
                } else if (remainingSec > 0L) {
                    loreOut.add(cfg.cleanParse(cfg.statusLine("status-cooldown",
                            "<yellow>Cooldown: <white><remaining></white></yellow>"), res));
                } else {
                    loreOut.add(cfg.cleanParse(cfg.statusLine("status-ready",
                            "<green>Ready to claim! Click to receive.</green>"), res));
                }
                meta.lore(loreOut);
                icon.setItemMeta(meta);
            }
            inv.setItem(kit.slot(), icon);
            slotMap.put(kit.slot(), kit.id());
        }

        int backSlot = cfg.itemSlot("back", 22);
        inv.setItem(backSlot, cfg.guiItem(
                "back",
                Material.ARROW,
                "<yellow><bold>Back</bold></yellow>",
                List.of("<gray>Return to kit categories.</gray>")
        ));

        player.openInventory(inv);
    }

    // ------------------------------------------------------------------ Claiming

    private void claimKit(Player player, KitDefinition kit) {
        KitConfig cfg = plugin.kitConfig();
        if (cfg == null || !cfg.enabled()) {
            plugin.messages().send(player, "kit-disabled");
            return;
        }
        if (cfg.blockInCombat() && casualSkillListener.isInCombatTag(player.getUniqueId())) {
            plugin.messages().send(player, "kit-combat-blocked");
            cfg.errorSound().play(player);
            player.closeInventory();
            return;
        }
        Component kitNameComp = cfg.cleanParse(kit.name(), TagResolver.empty());
        if (!hasKitPermission(player, kit)) {
            plugin.messages().send(player, "kit-no-permission",
                    Placeholder.component("kit", kitNameComp));
            cfg.errorSound().play(player);
            return;
        }

        long now = System.currentTimeMillis();
        long nextClaim = storage.getNextClaimAt(player.getUniqueId(), kit.id());
        if (nextClaim > now) {
            long remSec = (long) Math.ceil((nextClaim - now) / 1000.0);
            plugin.messages().send(player, "kit-cooldown",
                    Placeholder.component("kit", kitNameComp),
                    Placeholder.unparsed("time", formatDuration(remSec)));
            cfg.errorSound().play(player);
            openCategoryGui(player, kit.category());
            return;
        }

        int neededSlots = kit.items().size();
        int emptySlots = countEmptyStorageSlots(player);
        if (emptySlots < neededSlots) {
            plugin.messages().send(player, "kit-no-space",
                    Placeholder.unparsed("slots", String.valueOf(neededSlots)));
            cfg.errorSound().play(player);
            return;
        }

        long newNextClaim = now + (kit.cooldownSeconds() * 1000L);
        if (!storage.tryClaim(player.getUniqueId(), kit.id(), now, newNextClaim)) {
            long latestNext = storage.getNextClaimAt(player.getUniqueId(), kit.id());
            long remSec = latestNext > now ? (long) Math.ceil((latestNext - now) / 1000.0) : 0L;
            plugin.messages().send(player, "kit-cooldown",
                    Placeholder.component("kit", kitNameComp),
                    Placeholder.unparsed("time", formatDuration(remSec)));
            cfg.errorSound().play(player);
            openCategoryGui(player, kit.category());
            return;
        }

        for (ItemStack item : kit.items()) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.clone());
            for (ItemStack rem : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), rem);
            }
        }
        cfg.claimSound().play(player);
        plugin.messages().send(player, "kit-claimed", Placeholder.component("kit", kitNameComp));
        openCategoryGui(player, kit.category());
    }

    public boolean hasKitPermission(Player player, KitDefinition kit) {
        if (kit.permission() != null && !kit.permission().isBlank() && player.hasPermission(kit.permission())) {
            return true;
        }
        if (kit.luckpermsGroup() != null && !kit.luckpermsGroup().isBlank()
                && player.hasPermission("group." + kit.luckpermsGroup().toLowerCase(Locale.ROOT))) {
            return true;
        }
        return (kit.permission() == null || kit.permission().isBlank())
                && (kit.luckpermsGroup() == null || kit.luckpermsGroup().isBlank());
    }

    // ------------------------------------------------------------------ GUI Events

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof KitGuiHolder holder)) {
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
        KitConfig cfg = plugin.kitConfig();
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= GUI_SIZE) {
            return;
        }

        if (holder.screen() == KitGuiHolder.Screen.MAIN) {
            if (slot == cfg.itemSlot("free-category", 11)) {
                cfg.clickSound().play(player);
                openCategoryGui(player, KitCategory.FREE);
            } else if (slot == cfg.itemSlot("donor-category", 15)) {
                cfg.clickSound().play(player);
                openCategoryGui(player, KitCategory.DONOR);
            }
            return;
        }

        if (slot == cfg.itemSlot("back", 22)) {
            cfg.clickSound().play(player);
            openMainGui(player, false);
            return;
        }

        String kitId = holder.slotToKitId().get(slot);
        if (kitId == null) {
            return;
        }
        KitDefinition kit = cfg.kits().get(kitId);
        if (kit == null) {
            plugin.messages().send(player, "kit-not-found");
            cfg.errorSound().play(player);
            return;
        }
        claimKit(player, kit);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof KitGuiHolder) {
            event.setCancelled(true);
        }
    }

    // ------------------------------------------------------------------ Helpers

    private static int countEmptyStorageSlots(Player player) {
        int empty = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item == null || item.getType().isAir()) {
                empty++;
            }
        }
        return empty;
    }

    private static void fillBorder27(Inventory inv) {
        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < GUI_SIZE; slot++) {
            int row = slot / 9;
            inv.setItem(slot, row == 1 ? gray.clone() : black.clone());
        }
    }

    private static ItemStack glassPane(Material mat) {
        ItemStack pane = new ItemStack(mat);
        ItemMeta meta = pane.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.empty());
            pane.setItemMeta(meta);
        }
        return pane;
    }

    private static String formatDuration(long seconds) {
        if (seconds <= 0) {
            return "0s";
        }
        long days = seconds / 86400;
        long rem = seconds % 86400;
        long hours = rem / 3600;
        rem %= 3600;
        long mins = rem / 60;
        long secs = rem % 60;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (mins > 0) sb.append(mins).append("m ");
        if (secs > 0 && days == 0) sb.append(secs).append("s");
        return sb.toString().trim();
    }
}
