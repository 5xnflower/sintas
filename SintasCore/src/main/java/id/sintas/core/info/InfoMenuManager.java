package id.sintas.core.info;

import id.sintas.core.SintasCore;
import id.sintas.core.display.TextFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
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

import java.util.Locale;

/**
 * Manages the read-only /rules and clickable /discord GUIs backed by info.yml.
 */
public final class InfoMenuManager implements Listener {

    private final SintasCore plugin;

    public InfoMenuManager(SintasCore plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof InfoGuiHolder) {
                player.closeInventory();
            }
        }
    }

    public void openRules(Player player) {
        InfoConfig cfg = plugin.infoConfig();
        if (cfg == null || !cfg.rulesEnabled()) {
            String msg = cfg != null ? cfg.rulesDisabledMessage() : "<red>Rules menu is currently disabled.</red>";
            player.sendMessage(TextFormatter.parse(plugin.messages().prefix() + msg));
            if (cfg != null) {
                cfg.errorSound().play(player);
            }
            return;
        }

        int size = cfg.rulesGuiSize();
        InfoGuiHolder holder = new InfoGuiHolder(player.getUniqueId(), InfoGuiHolder.Kind.RULES);
        Component title = TextFormatter.parse(cfg.rulesGuiTitle());
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);
        fillBackground(inv, size);

        for (InfoConfig.MenuItemSpec item : cfg.rulesItems()) {
            inv.setItem(item.slot(), item.buildItem());
        }

        player.openInventory(inv);
        cfg.openSound().play(player);
    }

    public void openDiscord(Player player) {
        InfoConfig cfg = plugin.infoConfig();
        if (cfg == null || !cfg.discordEnabled()) {
            String msg = cfg != null ? cfg.discordDisabledMessage() : "<red>Discord menu is currently disabled.</red>";
            player.sendMessage(TextFormatter.parse(plugin.messages().prefix() + msg));
            if (cfg != null) {
                cfg.errorSound().play(player);
            }
            return;
        }

        int size = cfg.discordGuiSize();
        InfoGuiHolder holder = new InfoGuiHolder(player.getUniqueId(), InfoGuiHolder.Kind.DISCORD);
        Component title = TextFormatter.parse(cfg.discordGuiTitle());
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.setInventory(inv);
        fillBackground(inv, size);

        InfoConfig.MenuItemSpec item = cfg.discordItem();
        inv.setItem(item.slot(), item.buildItem());

        player.openInventory(inv);
        cfg.openSound().play(player);
    }

    public void sendDiscordLink(Player player) {
        InfoConfig cfg = plugin.infoConfig();
        if (cfg == null) {
            return;
        }
        String rawUrl = cfg.discordUrl();
        String safeUrl = normalizeUrl(rawUrl);

        Component hover = TextFormatter.parse(cfg.discordHoverText(),
                Placeholder.unparsed("url", rawUrl));
        Component message = TextFormatter.parse(plugin.messages().prefix() + cfg.discordChatMessage(),
                Placeholder.unparsed("url", rawUrl))
                .clickEvent(ClickEvent.openUrl(safeUrl))
                .hoverEvent(HoverEvent.showText(hover));

        player.sendMessage(message);
        cfg.clickSound().play(player);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof InfoGuiHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (!player.isOnline() || player.isDead() || !holder.owner().equals(player.getUniqueId())) {
            return;
        }
        if (holder.kind() != InfoGuiHolder.Kind.DISCORD) {
            return;
        }
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }
        InfoConfig cfg = plugin.infoConfig();
        if (cfg == null) {
            return;
        }
        if (event.getRawSlot() == cfg.discordItem().slot()) {
            player.closeInventory();
            sendDiscordLink(player);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof InfoGuiHolder) {
            event.setCancelled(true);
        }
    }

    private static String normalizeUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "https://discord.gg/sintas";
        }
        String trimmed = raw.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return trimmed;
        }
        return "https://" + trimmed;
    }

    private static void fillBackground(Inventory inv, int size) {
        int rows = size / 9;
        ItemStack black = glassPane(Material.BLACK_STAINED_GLASS_PANE);
        ItemStack gray = glassPane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot = 0; slot < size; slot++) {
            int row = slot / 9;
            boolean borderRow = (row == 0 || row == rows - 1);
            inv.setItem(slot, borderRow ? black.clone() : gray.clone());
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
}
