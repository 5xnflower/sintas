package id.sintas.core.ticket;

import id.sintas.core.SintasCore;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Settings;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Mengelola Rank Ticket (Regular &amp; Premium): pembuatan item unik unstackable (PDC UUID),
 * GUI konfirmasi klik kanan anti-dupe, durasi akhir bulan kalender (perpanjangan stackable),
 * SQLite membership.db, dan sinkronisasi grup LuckPerms dengan auto-revoke periodik.
 */
public final class TicketManager implements Listener {

    private static final int CONFIRM_INFO_SLOT = 4;
    private static final int CONFIRM_ACCEPT_SLOT = 12;
    private static final int CONFIRM_CANCEL_SLOT = 14;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private final SintasCore plugin;
    private final TicketStorage storage;
    private final NamespacedKey ticketIdKey;
    private final NamespacedKey ticketRankKey;
    private final Set<UUID> processingClaims = ConcurrentHashMap.newKeySet();

    private Consumer<Player> displayRefreshCallback;
    private BukkitTask expireTask;

    public TicketManager(SintasCore plugin, TicketStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
        this.ticketIdKey = new NamespacedKey(plugin, "ticket_id");
        this.ticketRankKey = new NamespacedKey(plugin, "ticket_rank");
    }

    public void setDisplayRefreshCallback(Consumer<Player> callback) {
        this.displayRefreshCallback = callback;
    }

    public void init() {
        storage.init();
    }

    public void start() {
        cancelExpireTask();
        Settings.TicketSettings t = plugin.settings().tickets();
        if (!t.enabled()) {
            return;
        }
        checkExpiredMemberships();
        long intervalTicks = t.expireCheckIntervalSeconds() * 20L;
        expireTask = Bukkit.getScheduler().runTaskTimer(plugin, this::checkExpiredMemberships,
                intervalTicks, intervalTicks);
    }

    public void reload() {
        start();
    }

    public void shutdown() {
        cancelExpireTask();
        processingClaims.clear();
        storage.close();
    }

    private void cancelExpireTask() {
        if (expireTask != null) {
            expireTask.cancel();
            expireTask = null;
        }
    }

    // ------------------------------------------------------------------ Item Creation & Giving

    public ItemStack createTicketItem(RankTier rank) {
        Settings.TicketSettings t = plugin.settings().tickets();
        boolean isPremium = rank == RankTier.PREMIUM;
        Material mat = isPremium ? t.premiumMaterial() : t.regularMaterial();
        boolean glow = isPremium ? t.premiumGlow() : t.regularGlow();
        String displayName = isPremium ? t.premiumDisplayName() : t.regularDisplayName();
        String groupName = isPremium ? t.premiumGroup() : t.regularGroup();
        String guiPath = isPremium ? "tickets.premium" : "tickets.regular";
        String defaultName = isPremium
                ? "<red><bold>Premium Rank</bold></red>"
                : "<yellow><bold>Regular Rank</bold></yellow>";
        List<String> defaultLore = List.of(
                "<gray>Rank: <white><rank></white></gray>",
                "<gray>Active until end of month.</gray>",
                "<gray>Stackable monthly extension.</gray>",
                "<green>Right-click to activate.</green>"
        );

        ItemStack item = plugin.guiConfig().item(
                mat,
                guiPath,
                defaultName,
                defaultLore,
                Placeholder.unparsed("rank", displayName),
                Placeholder.unparsed("group", groupName)
        );

        item.setAmount(1);
        item.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        item.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                TooltipDisplay.tooltipDisplay()
                        .addHiddenComponents(DataComponentTypes.PROVIDES_BANNER_PATTERNS)
                        .build());
        if (glow) {
            item.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
        }

        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            pdc.set(ticketIdKey, PersistentDataType.STRING, UUID.randomUUID().toString());
            pdc.set(ticketRankKey, PersistentDataType.STRING, rank.id());
            item.setItemMeta(meta);
        }
        return item;
    }

    public void giveTickets(CommandSender sender, Player target, RankTier rank, int amount) {
        Settings.TicketSettings t = plugin.settings().tickets();
        if (!t.enabled()) {
            plugin.messages().send(sender, "ticket-disabled");
            return;
        }
        String displayName = rankDisplayName(t, rank);
        for (int i = 0; i < amount; i++) {
            ItemStack ticket = createTicketItem(rank);
            Map<Integer, ItemStack> overflow = target.getInventory().addItem(ticket);
            for (ItemStack rem : overflow.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), rem);
            }
        }
        plugin.messages().send(sender, "ticket-given-sender",
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.unparsed("rank", displayName),
                Placeholder.unparsed("player", target.getName()));
        plugin.messages().send(target, "ticket-given-target",
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.unparsed("rank", displayName));
    }

    // ------------------------------------------------------------------ Expiry Calculation

    private long calculateNewExpiry(MembershipRecord existing, long now, ZoneId zone) {
        YearMonth currentMonth = YearMonth.from(Instant.ofEpochMilli(now).atZone(zone));
        if (existing != null && existing.expiresAt() > now) {
            YearMonth existingMonth = YearMonth.from(Instant.ofEpochMilli(existing.expiresAt()).atZone(zone));
            YearMonth baseMonth = existingMonth.isAfter(currentMonth) ? existingMonth : currentMonth;
            return endOfMonthMillis(baseMonth.plusMonths(1), zone);
        }
        return endOfMonthMillis(currentMonth, zone);
    }

    private static long endOfMonthMillis(YearMonth month, ZoneId zone) {
        return month.atEndOfMonth().atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli();
    }

    private static String formatTimestamp(long millis, ZoneId zone) {
        return DATE_FORMAT.format(Instant.ofEpochMilli(millis).atZone(zone));
    }

    private static String rankDisplayName(Settings.TicketSettings t, RankTier rank) {
        return rank == RankTier.PREMIUM ? t.premiumDisplayName() : t.regularDisplayName();
    }

    private static String rankGroupName(Settings.TicketSettings t, RankTier rank) {
        return rank == RankTier.PREMIUM ? t.premiumGroup() : t.regularGroup();
    }

    // ------------------------------------------------------------------ Right-Click & Confirm GUI

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String ticketId = pdc.get(ticketIdKey, PersistentDataType.STRING);
        String rankRaw = pdc.get(ticketRankKey, PersistentDataType.STRING);
        if (ticketId == null || rankRaw == null) {
            return;
        }
        event.setCancelled(true);

        Player player = event.getPlayer();
        Settings.TicketSettings t = plugin.settings().tickets();
        if (!t.enabled()) {
            plugin.messages().send(player, "ticket-disabled");
            return;
        }
        RankTier rank = RankTier.fromString(rankRaw);
        if (rank == null) {
            return;
        }
        if (storage.isTicketRedeemed(ticketId)) {
            consumeOneFromSlot(player.getInventory(), player.getInventory().getHeldItemSlot());
            t.errorSound().play(player);
            plugin.messages().send(player, "ticket-already-used");
            return;
        }

        openConfirmGui(player, rank, ticketId);
    }

    private void openConfirmGui(Player player, RankTier rank, String ticketId) {
        Settings.TicketSettings t = plugin.settings().tickets();
        GuiConfig gui = plugin.guiConfig();
        ZoneId zone = t.timezone();
        long now = System.currentTimeMillis();

        MembershipRecord existing = storage.getMembership(player.getUniqueId(), rank);
        boolean extending = existing != null && existing.expiresAt() > now;
        long newExpires = calculateNewExpiry(existing, now, zone);

        String displayName = rankDisplayName(t, rank);
        String actionText = extending ? "Extend" : "Activate";
        String currentText = extending ? formatTimestamp(existing.expiresAt(), zone) : "Not active";
        String newText = formatTimestamp(newExpires, zone);

        TagResolver res = TagResolver.resolver(
                Placeholder.unparsed("rank", displayName),
                Placeholder.unparsed("action", actionText),
                Placeholder.unparsed("current_expires", currentText),
                Placeholder.unparsed("new_expires", newText)
        );

        Component title = gui.title(t.confirmGuiTitle(), res);
        TicketConfirmGuiHolder holder = new TicketConfirmGuiHolder(player.getUniqueId(), rank, ticketId);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, (i / 9 == 1) ? gray.clone() : black.clone());
        }

        inv.setItem(CONFIRM_INFO_SLOT, gui.item(
                Material.BOOK,
                "ticket-confirm.info",
                "<gold><bold><rank> Rank</bold></gold>",
                List.of(
                        "<gray>Action: <yellow><action></yellow></gray>",
                        "<gray>Current: <white><current_expires></white></gray>",
                        "<gray>Active Until: <green><new_expires></green></gray>"
                ),
                res
        ));

        inv.setItem(CONFIRM_ACCEPT_SLOT, gui.item(
                Material.LIME_CONCRETE,
                "ticket-confirm.confirm",
                "<green><bold>Confirm</bold></green>",
                List.of(
                        "<gray><action> <white><rank></white> until <green><new_expires></green>.</gray>",
                        "<red>Consumes 1 ticket.</red>"
                ),
                res
        ));

        inv.setItem(CONFIRM_CANCEL_SLOT, gui.item(
                Material.RED_CONCRETE,
                "ticket-confirm.cancel",
                "<red><bold>Cancel</bold></red>",
                List.of("<gray>Cancel ticket activation.</gray>"),
                res
        ));

        t.openSound().play(player);
        player.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof TicketConfirmGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof TicketConfirmGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            player.closeInventory();
            return;
        }

        int slot = event.getRawSlot();
        Settings.TicketSettings t = plugin.settings().tickets();
        if (slot == CONFIRM_CANCEL_SLOT) {
            t.cancelSound().play(player);
            player.closeInventory();
            plugin.messages().send(player, "ticket-cancelled");
            return;
        }
        if (slot == CONFIRM_ACCEPT_SLOT) {
            confirmActivation(player, holder);
        }
    }

    private void confirmActivation(Player player, TicketConfirmGuiHolder holder) {
        UUID uuid = player.getUniqueId();
        if (!processingClaims.add(uuid)) {
            return;
        }
        try {
            Settings.TicketSettings t = plugin.settings().tickets();
            if (!t.enabled()) {
                player.closeInventory();
                plugin.messages().send(player, "ticket-disabled");
                return;
            }
            if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
                t.errorSound().play(player);
                player.closeInventory();
                plugin.messages().send(player, "ticket-luckperms-missing");
                return;
            }

            // Anti-dupe: verifikasi ulang tiket dengan UUID & rank yang sama masih ada di tangan/inventory.
            int verifiedSlot = findTicketSlot(player.getInventory(), holder.ticketId(), holder.rank());
            if (verifiedSlot < 0) {
                t.errorSound().play(player);
                player.closeInventory();
                plugin.messages().send(player, "ticket-missing");
                return;
            }

            long now = System.currentTimeMillis();
            ZoneId zone = t.timezone();
            MembershipRecord existing = storage.getMembership(uuid, holder.rank());
            boolean extending = existing != null && existing.expiresAt() > now;
            long newExpires = calculateNewExpiry(existing, now, zone);

            // Klaim atomik di SQLite sebelum menghapus tiket / memberi grup.
            if (!storage.redeemTicketAtomic(holder.ticketId(), uuid, player.getName(), holder.rank(), newExpires, now)) {
                consumeOneFromSlot(player.getInventory(), verifiedSlot);
                t.errorSound().play(player);
                player.closeInventory();
                plugin.messages().send(player, "ticket-already-used");
                return;
            }

            // Hapus tepat 1 tiket dari slot terverifikasi.
            consumeOneFromSlot(player.getInventory(), verifiedSlot);

            String groupName = rankGroupName(t, holder.rank());
            String displayName = rankDisplayName(t, holder.rank());
            String formattedExpiry = formatTimestamp(newExpires, zone);

            LuckPermsGroupBridge.addParentGroup(uuid, groupName, plugin.getLogger())
                    .thenAccept(ok -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!ok) {
                            plugin.getLogger().warning("Ticket redeemed for " + player.getName()
                                    + " but failed assigning LuckPerms group '" + groupName + "'.");
                        }
                        if (displayRefreshCallback != null && player.isOnline()) {
                            displayRefreshCallback.accept(player);
                        }
                    }));

            t.confirmSound().play(player);
            player.closeInventory();
            plugin.messages().send(player, extending ? "ticket-extended" : "ticket-activated",
                    Placeholder.unparsed("rank", displayName),
                    Placeholder.unparsed("expires", formattedExpiry));
        } finally {
            processingClaims.remove(uuid);
        }
    }

    // ------------------------------------------------------------------ Expiration Sweep

    public void checkExpiredMemberships() {
        long now = System.currentTimeMillis();
        List<MembershipRecord> expired = storage.loadExpired(now);
        if (expired.isEmpty()) {
            return;
        }
        boolean hasLuckPerms = Bukkit.getPluginManager().isPluginEnabled("LuckPerms");
        Settings.TicketSettings t = plugin.settings().tickets();

        for (MembershipRecord record : expired) {
            if (!storage.deleteMembership(record.playerUuid(), record.rank())) {
                continue;
            }
            String groupName = rankGroupName(t, record.rank());
            String displayName = rankDisplayName(t, record.rank());
            if (hasLuckPerms) {
                LuckPermsGroupBridge.removeParentGroup(record.playerUuid(), groupName, plugin.getLogger())
                        .thenRun(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                            Player online = Bukkit.getPlayer(record.playerUuid());
                            if (online != null && online.isOnline()) {
                                if (displayRefreshCallback != null) {
                                    displayRefreshCallback.accept(online);
                                }
                                plugin.messages().send(online, "ticket-expired",
                                        Placeholder.unparsed("rank", displayName));
                            }
                        }));
            } else {
                Player online = Bukkit.getPlayer(record.playerUuid());
                if (online != null && online.isOnline()) {
                    plugin.messages().send(online, "ticket-expired",
                            Placeholder.unparsed("rank", displayName));
                }
            }
            plugin.getLogger().info("Expired " + record.rank().id() + " membership for "
                    + (record.playerName().isEmpty() ? record.playerUuid() : record.playerName()));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Settings.TicketSettings t = plugin.settings().tickets();
        if (!t.enabled()) {
            return;
        }
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        boolean hasLuckPerms = Bukkit.getPluginManager().isPluginEnabled("LuckPerms");

        for (RankTier tier : RankTier.values()) {
            MembershipRecord record = storage.getMembership(uuid, tier);
            if (record == null || record.expiresAt() > now) {
                continue;
            }
            if (!storage.deleteMembership(uuid, tier)) {
                continue;
            }
            String groupName = rankGroupName(t, tier);
            String displayName = rankDisplayName(t, tier);
            if (hasLuckPerms) {
                LuckPermsGroupBridge.removeParentGroup(uuid, groupName, plugin.getLogger())
                        .thenRun(() -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                if (displayRefreshCallback != null) {
                                    displayRefreshCallback.accept(player);
                                }
                                plugin.messages().send(player, "ticket-expired",
                                        Placeholder.unparsed("rank", displayName));
                            }
                        }));
            } else {
                plugin.messages().send(player, "ticket-expired",
                        Placeholder.unparsed("rank", displayName));
            }
        }
    }

    // ------------------------------------------------------------------ Inventory Helpers

    private int findTicketSlot(PlayerInventory inv, String expectedId, RankTier expectedRank) {
        int held = inv.getHeldItemSlot();
        if (matchesTicket(inv.getItem(held), expectedId, expectedRank)) {
            return held;
        }
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (i == held) {
                continue;
            }
            if (matchesTicket(contents[i], expectedId, expectedRank)) {
                return i;
            }
        }
        return -1;
    }

    private boolean matchesTicket(ItemStack item, String expectedId, RankTier expectedRank) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(ticketIdKey, PersistentDataType.STRING);
        String rank = pdc.get(ticketRankKey, PersistentDataType.STRING);
        return expectedId.equals(id) && expectedRank.id().equals(rank);
    }

    private static void consumeOneFromSlot(PlayerInventory inv, int slot) {
        ItemStack item = inv.getItem(slot);
        if (item == null || item.getType().isAir()) {
            return;
        }
        if (item.getAmount() <= 1) {
            inv.setItem(slot, null);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }

    private static ItemStack glassPane(Material mat) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            item.setItemMeta(meta);
        }
        return item;
    }
}
