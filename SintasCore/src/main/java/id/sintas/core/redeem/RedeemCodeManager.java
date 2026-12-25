package id.sintas.core.redeem;

import id.sintas.core.SintasCore;
import id.sintas.core.config.GuiConfig;
import id.sintas.core.config.Settings;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sistem /redeem Code dengan GUI, input chat rapi, dukungan Gold Ingot fisik &amp; item custom,
 * batas waktu kadaluwarsa, batas total pemakaian, 1x klaim per pemain, dan SQLite atomik (codes.db).
 */
public final class RedeemCodeManager implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{2,32}$");
    private static final Pattern DURATION_PATTERN = Pattern.compile("(\\d+)([dhm])", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter DISPLAY_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter INPUT_DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final int INPUT_SLOT = 13;

    private final SintasCore plugin;
    private final CodeStorage storage;
    private final Map<UUID, Long> pendingPrompts = new ConcurrentHashMap<>();

    public RedeemCodeManager(SintasCore plugin, CodeStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public void init() {
        storage.init();
        syncConfigCodes();
    }

    public void shutdown() {
        pendingPrompts.clear();
        storage.close();
    }

    public void syncConfigCodes() {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("redeem-code.codes");
        if (section == null) {
            return;
        }
        int synced = 0;
        for (String key : section.getKeys(false)) {
            if (!CODE_PATTERN.matcher(key).matches()) {
                plugin.getLogger().warning("Skipping invalid redeem code key in config.yml: " + key);
                continue;
            }
            ConfigurationSection codeSec = section.getConfigurationSection(key);
            if (codeSec == null) {
                continue;
            }
            int gold = Math.max(0, codeSec.getInt("gold", 0));
            int maxUses = Math.max(0, codeSec.getInt("max-uses", 0));
            String expiresRaw = codeSec.getString("expires", "never");
            Long expiresAt = parseExpiry(expiresRaw);
            if (expiresAt == null) {
                plugin.getLogger().warning("Invalid expiry '" + expiresRaw + "' for code '" + key + "', treating as never.");
                expiresAt = 0L;
            }
            List<ItemStack> items = parseConfigItems(codeSec.getMapList("items"), key);
            storage.upsertConfigCode(key, gold, items, maxUses, expiresAt);
            synced++;
        }
        if (synced > 0) {
            plugin.getLogger().info("Synced " + synced + " redeem code(s) from config.yml.");
        }
    }

    private List<ItemStack> parseConfigItems(List<Map<?, ?>> rawList, String codeKey) {
        List<ItemStack> items = new ArrayList<>();
        if (rawList == null || rawList.isEmpty()) {
            return items;
        }
        for (Map<?, ?> entry : rawList) {
            Object matObj = entry.get("material");
            if (matObj == null) {
                continue;
            }
            String matName = String.valueOf(matObj).trim().toUpperCase(Locale.ROOT);
            Material mat;
            try {
                mat = Material.valueOf(matName);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Unknown material '" + matName + "' in redeem code '" + codeKey + "'.");
                continue;
            }
            if (!mat.isItem()) {
                plugin.getLogger().warning("Material '" + matName + "' is not an item in redeem code '" + codeKey + "'.");
                continue;
            }
            int amount = 1;
            Object amtObj = entry.get("amount");
            if (amtObj instanceof Number num) {
                amount = Math.max(1, Math.min(mat.getMaxStackSize(), num.intValue()));
            }
            ItemStack item = new ItemStack(mat, amount);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                Object nameObj = entry.get("name");
                if (nameObj != null && !String.valueOf(nameObj).isBlank()) {
                    meta.displayName(clean(MM.deserialize(String.valueOf(nameObj))));
                }
                Object loreObj = entry.get("lore");
                if (loreObj instanceof List<?> loreList && !loreList.isEmpty()) {
                    List<Component> lore = new ArrayList<>(loreList.size());
                    for (Object line : loreList) {
                        String text = String.valueOf(line);
                        lore.add(text.isEmpty() ? Component.empty() : clean(MM.deserialize(text)));
                    }
                    meta.lore(lore);
                }
                item.setItemMeta(meta);
            }
            items.add(item);
        }
        return items;
    }

    // ------------------------------------------------------------------ Player GUI

    public void openGui(Player player) {
        Settings s = plugin.settings();
        if (!s.redeemCodeEnabled()) {
            plugin.messages().send(player, "redeem-disabled");
            return;
        }
        s.redeemCodeOpenSound().play(player);

        int claimed = storage.countPlayerClaims(player.getUniqueId());
        GuiConfig gui = plugin.guiConfig();
        Component title = gui.title(s.redeemCodeGuiTitle(),
                Placeholder.unparsed("player", player.getName()),
                Placeholder.unparsed("claimed", String.valueOf(claimed)));
        RedeemCodeGuiHolder holder = new RedeemCodeGuiHolder(player.getUniqueId());
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            int row = i / 9;
            inv.setItem(i, row == 1 ? gray.clone() : black.clone());
        }

        inv.setItem(4, gui.item(
                Material.BOOK,
                "redeem-code.info",
                "<gold><bold>Redeem Code</bold></gold>",
                List.of(
                        "<gray>Claim Gold Ingots and special items.</gray>",
                        "<gray>Codes Claimed: <yellow><claimed></yellow></gray>",
                        "<gray>Limit: <white>1x per player</white></gray>"
                ),
                Placeholder.unparsed("claimed", String.valueOf(claimed)),
                Placeholder.unparsed("player", player.getName())
        ));

        inv.setItem(INPUT_SLOT, gui.item(
                Material.NAME_TAG,
                "redeem-code.enter",
                "<green><bold>Enter Redeem Code</bold></green>",
                List.of(
                        "<gray>Click to type a code in chat,</gray>",
                        "<gray>or use <yellow>/redeem [code]</yellow>.</gray>"
                ),
                Placeholder.unparsed("claimed", String.valueOf(claimed)),
                Placeholder.unparsed("player", player.getName())
        ));

        player.openInventory(inv);
    }

    private void startCodePrompt(Player player) {
        Settings s = plugin.settings();
        s.redeemCodeClickSound().play(player);
        pendingPrompts.put(player.getUniqueId(),
                System.currentTimeMillis() + s.redeemCodePromptSeconds() * 1000L);
        player.closeInventory();
        plugin.messages().send(player, "redeem-prompt");
    }

    // ------------------------------------------------------------------ Claim Flow

    public void redeemCode(Player player, String rawCode) {
        Settings s = plugin.settings();
        if (!s.redeemCodeEnabled()) {
            plugin.messages().send(player, "redeem-disabled");
            return;
        }
        String codeStr = CodeStorage.normalize(rawCode);
        if (codeStr.isEmpty() || !CODE_PATTERN.matcher(codeStr).matches()) {
            plugin.messages().send(player, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            s.redeemCodeErrorSound().play(player);
            return;
        }

        RedeemCode code = storage.getCode(codeStr);
        long now = System.currentTimeMillis();
        if (code == null || !code.enabled()) {
            plugin.messages().send(player, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            s.redeemCodeErrorSound().play(player);
            return;
        }
        if (code.isExpired(now)) {
            plugin.messages().send(player, "redeem-expired", Placeholder.unparsed("code", code.code()));
            s.redeemCodeErrorSound().play(player);
            return;
        }
        if (code.isMaxUsesReached()) {
            plugin.messages().send(player, "redeem-max-uses", Placeholder.unparsed("code", code.code()));
            s.redeemCodeErrorSound().play(player);
            return;
        }
        UUID uuid = player.getUniqueId();
        if (storage.hasClaimed(code.code(), uuid)) {
            plugin.messages().send(player, "redeem-already-claimed", Placeholder.unparsed("code", code.code()));
            s.redeemCodeErrorSound().play(player);
            return;
        }

        List<ItemStack> rewards = buildRewardItems(code);
        if (!canFitItems(player, rewards)) {
            plugin.messages().send(player, "redeem-no-space", Placeholder.unparsed("code", code.code()));
            s.redeemCodeErrorSound().play(player);
            return;
        }

        CodeStorage.ClaimResult result = storage.tryClaimCode(code.code(), uuid, player.getName(), now);
        switch (result) {
            case SUCCESS -> {
                for (ItemStack reward : rewards) {
                    Map<Integer, ItemStack> overflow = player.getInventory().addItem(reward.clone());
                    for (ItemStack rem : overflow.values()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), rem);
                    }
                }
                s.redeemCodeSuccessSound().play(player);
                plugin.messages().send(player, "redeem-success",
                        Placeholder.unparsed("code", code.code()),
                        Placeholder.unparsed("rewards", formatRewardSummary(code)));
            }
            case NOT_FOUND -> {
                plugin.messages().send(player, "redeem-not-found", Placeholder.unparsed("code", code.code()));
                s.redeemCodeErrorSound().play(player);
            }
            case EXPIRED -> {
                plugin.messages().send(player, "redeem-expired", Placeholder.unparsed("code", code.code()));
                s.redeemCodeErrorSound().play(player);
            }
            case MAX_USES -> {
                plugin.messages().send(player, "redeem-max-uses", Placeholder.unparsed("code", code.code()));
                s.redeemCodeErrorSound().play(player);
            }
            case ALREADY_CLAIMED -> {
                plugin.messages().send(player, "redeem-already-claimed", Placeholder.unparsed("code", code.code()));
                s.redeemCodeErrorSound().play(player);
            }
            case ERROR -> {
                plugin.messages().send(player, "redeem-error", Placeholder.unparsed("code", code.code()));
                s.redeemCodeErrorSound().play(player);
            }
        }
    }

    private static List<ItemStack> buildRewardItems(RedeemCode code) {
        List<ItemStack> list = new ArrayList<>();
        int gold = code.goldAmount();
        while (gold > 0) {
            int take = Math.min(64, gold);
            list.add(new ItemStack(Material.GOLD_INGOT, take));
            gold -= take;
        }
        for (ItemStack item : code.items()) {
            if (item != null && !item.getType().isAir()) {
                list.add(item.clone());
            }
        }
        return list;
    }

    private static String formatRewardSummary(RedeemCode code) {
        List<String> parts = new ArrayList<>();
        if (code.goldAmount() > 0) {
            parts.add(code.goldAmount() + " Gold Ingot");
        }
        if (!code.items().isEmpty()) {
            parts.add(code.items().size() + " custom item(s)");
        }
        return parts.isEmpty() ? "no items" : String.join(" + ", parts);
    }

    private static boolean canFitItems(Player player, List<ItemStack> additions) {
        if (additions.isEmpty()) {
            return true;
        }
        ItemStack[] base = player.getInventory().getStorageContents();
        ItemStack[] sim = new ItemStack[base.length];
        for (int i = 0; i < base.length; i++) {
            sim[i] = (base[i] == null || base[i].getType().isAir()) ? null : base[i].clone();
        }
        for (ItemStack add : additions) {
            int remaining = add.getAmount();
            int maxStack = add.getMaxStackSize();
            for (int i = 0; i < sim.length && remaining > 0; i++) {
                ItemStack slot = sim[i];
                if (slot != null && slot.isSimilar(add) && slot.getAmount() < maxStack) {
                    int put = Math.min(remaining, maxStack - slot.getAmount());
                    slot.setAmount(slot.getAmount() + put);
                    remaining -= put;
                }
            }
            for (int i = 0; i < sim.length && remaining > 0; i++) {
                if (sim[i] == null) {
                    int put = Math.min(remaining, maxStack);
                    ItemStack copy = add.clone();
                    copy.setAmount(put);
                    sim[i] = copy;
                    remaining -= put;
                }
            }
            if (remaining > 0) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ Admin Operations

    public void adminCreate(CommandSender sender, String rawCode, String rawGold,
                            String rawMaxUses, String rawExpiry) {
        String code = CodeStorage.normalize(rawCode);
        if (!CODE_PATTERN.matcher(code).matches()) {
            plugin.messages().send(sender, "code-admin-invalid", Placeholder.unparsed("detail", rawCode));
            return;
        }
        int gold;
        try {
            gold = Integer.parseInt(rawGold);
            if (gold < 0) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            plugin.messages().send(sender, "code-admin-invalid", Placeholder.unparsed("detail", rawGold));
            return;
        }
        int maxUses = 0;
        if (rawMaxUses != null) {
            try {
                maxUses = Integer.parseInt(rawMaxUses);
                if (maxUses < 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                plugin.messages().send(sender, "code-admin-invalid", Placeholder.unparsed("detail", rawMaxUses));
                return;
            }
        }
        Long expiresAt = rawExpiry == null ? 0L : parseExpiry(rawExpiry);
        if (expiresAt == null) {
            plugin.messages().send(sender, "code-admin-invalid", Placeholder.unparsed("detail", rawExpiry));
            return;
        }

        if (!storage.createAdminCode(code, gold, List.of(), maxUses, expiresAt)) {
            plugin.messages().send(sender, "code-admin-exists", Placeholder.unparsed("code", code));
            return;
        }
        plugin.messages().send(sender, "code-admin-created",
                Placeholder.unparsed("code", code),
                Placeholder.unparsed("gold_amount", String.valueOf(gold)),
                Placeholder.unparsed("max_uses", maxUses > 0 ? String.valueOf(maxUses) : "unlimited"),
                Placeholder.unparsed("expires", formatExpiry(expiresAt)));
    }

    public void adminAddItem(Player admin, String rawCode) {
        String codeStr = CodeStorage.normalize(rawCode);
        RedeemCode code = storage.getCode(codeStr);
        if (code == null) {
            plugin.messages().send(admin, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            return;
        }
        ItemStack hand = admin.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            plugin.messages().send(admin, "code-admin-item-empty");
            return;
        }
        List<ItemStack> updated = new ArrayList<>(code.items());
        updated.add(hand.clone());
        storage.updateItems(code.code(), updated);
        plugin.messages().send(admin, "code-admin-item-added",
                Placeholder.unparsed("code", code.code()),
                Placeholder.unparsed("count", String.valueOf(updated.size())));
    }

    public void adminClearItems(CommandSender sender, String rawCode) {
        String codeStr = CodeStorage.normalize(rawCode);
        if (!storage.updateItems(codeStr, List.of())) {
            plugin.messages().send(sender, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            return;
        }
        plugin.messages().send(sender, "code-admin-items-cleared", Placeholder.unparsed("code", codeStr));
    }

    public void adminDelete(CommandSender sender, String rawCode) {
        String codeStr = CodeStorage.normalize(rawCode);
        if (!storage.deleteCode(codeStr)) {
            plugin.messages().send(sender, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            return;
        }
        plugin.messages().send(sender, "code-admin-deleted", Placeholder.unparsed("code", codeStr));
    }

    public void adminInfo(CommandSender sender, String rawCode) {
        String codeStr = CodeStorage.normalize(rawCode);
        RedeemCode code = storage.getCode(codeStr);
        if (code == null) {
            plugin.messages().send(sender, "redeem-not-found", Placeholder.unparsed("code", codeStr));
            return;
        }
        plugin.messages().send(sender, "code-admin-info",
                Placeholder.unparsed("code", code.code()),
                Placeholder.unparsed("gold_amount", String.valueOf(code.goldAmount())),
                Placeholder.unparsed("items", String.valueOf(code.items().size())),
                Placeholder.unparsed("uses", String.valueOf(code.uses())),
                Placeholder.unparsed("max_uses", code.maxUses() > 0 ? String.valueOf(code.maxUses()) : "∞"),
                Placeholder.unparsed("expires", formatExpiry(code.expiresAt())),
                Placeholder.unparsed("source", code.source()));
    }

    public void adminList(CommandSender sender) {
        List<RedeemCode> codes = storage.listCodes();
        if (codes.isEmpty()) {
            plugin.messages().send(sender, "code-admin-list-empty");
            return;
        }
        plugin.messages().send(sender, "code-admin-list-header",
                Placeholder.unparsed("count", String.valueOf(codes.size())));
        for (RedeemCode code : codes) {
            plugin.messages().send(sender, "code-admin-list-entry",
                    Placeholder.unparsed("code", code.code()),
                    Placeholder.unparsed("gold_amount", String.valueOf(code.goldAmount())),
                    Placeholder.unparsed("items", String.valueOf(code.items().size())),
                    Placeholder.unparsed("uses", String.valueOf(code.uses())),
                    Placeholder.unparsed("max_uses", code.maxUses() > 0 ? String.valueOf(code.maxUses()) : "∞"),
                    Placeholder.unparsed("expires", formatExpiry(code.expiresAt())));
        }
    }

    public List<String> listCodeNames() {
        List<RedeemCode> codes = storage.listCodes();
        List<String> names = new ArrayList<>(codes.size());
        for (RedeemCode code : codes) {
            names.add(code.code());
        }
        return names;
    }

    // ------------------------------------------------------------------ Events

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        Long expiry = pendingPrompts.remove(uuid);
        if (expiry == null || System.currentTimeMillis() > expiry) {
            return;
        }
        event.setCancelled(true);
        String text = PLAIN.serialize(event.message()).trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (text.equalsIgnoreCase("cancel") || text.equalsIgnoreCase("batal")) {
                plugin.messages().send(player, "redeem-cancelled");
                plugin.settings().redeemCodeClickSound().play(player);
                return;
            }
            redeemCode(player, text);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof RedeemCodeGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof RedeemCodeGuiHolder holder)) {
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
        if (event.getRawSlot() == INPUT_SLOT) {
            startCodePrompt(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pendingPrompts.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        pendingPrompts.remove(event.getEntity().getUniqueId());
    }

    // ------------------------------------------------------------------ Helpers

    public static Long parseExpiry(String raw) {
        if (raw == null || raw.isBlank() || raw.equalsIgnoreCase("never") || raw.equals("0")) {
            return 0L;
        }
        String trimmed = raw.trim();
        // 1. Durasi relatif seperti 30m, 12h, 7d, 1d12h
        Matcher m = DURATION_PATTERN.matcher(trimmed);
        long totalMs = 0L;
        int matchedLen = 0;
        while (m.find()) {
            matchedLen += m.group(0).length();
            long val = Long.parseLong(m.group(1));
            String unit = m.group(2).toLowerCase(Locale.ROOT);
            totalMs += switch (unit) {
                case "d" -> val * 86_400_000L;
                case "h" -> val * 3_600_000L;
                case "m" -> val * 60_000L;
                default -> 0L;
            };
        }
        if (matchedLen == trimmed.length() && totalMs > 0L) {
            return System.currentTimeMillis() + totalMs;
        }
        // 2. Format tanggal absolut
        ZoneId zone = ZoneId.systemDefault();
        try {
            return LocalDateTime.parse(trimmed, INPUT_DT_FMT).atZone(zone).toInstant().toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDateTime.parse(trimmed).atZone(zone).toInstant().toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDate.parse(trimmed).atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli();
        } catch (DateTimeParseException ignored) {
        }
        return null;
    }

    public static String formatExpiry(long expiresAt) {
        if (expiresAt <= 0L) {
            return "never";
        }
        return DISPLAY_FMT.format(Instant.ofEpochMilli(expiresAt));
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

    private static ItemStack buildItem(Material mat, String name, List<String> loreLines) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(clean(MM.deserialize(name)));
            List<Component> lore = new ArrayList<>(loreLines.size());
            for (String line : loreLines) {
                lore.add(line.isEmpty() ? Component.empty() : clean(MM.deserialize(line)));
            }
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static Component clean(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }
}
