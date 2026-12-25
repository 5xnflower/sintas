package id.sintas.core.config;

import id.sintas.core.display.TextFormatter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Pengambil nama &amp; lore item GUI dari config.yml (bagian gui-items.*).
 * Dibuat ulang setiap /sc reload agar perubahan langsung aktif tanpa restart atau compile ulang.
 * Menggunakan TextFormatter sehingga mendukung MiniMessage, &lt;#RRGGBB&gt;, gradient,
 * &lt;font:...&gt;, Unicode, serta kode warna legacy (&amp; / &sect; / &amp;#RRGGBB).
 */
public final class GuiConfig {

    private final FileConfiguration config;

    public GuiConfig(FileConfiguration config) {
        this.config = config;
    }

    public Component title(String raw, TagResolver... resolvers) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        try {
            return TextFormatter.parse(raw, TagResolver.resolver(resolvers));
        } catch (RuntimeException ex) {
            return Component.text(raw);
        }
    }

    public Component name(String itemPath, String fallback, TagResolver... resolvers) {
        return nameAt("gui-items." + itemPath + ".name", fallback, resolvers);
    }

    public Component nameAt(String fullPath, String fallback, TagResolver... resolvers) {
        String raw = fallback;
        try {
            if (config != null && config.isString(fullPath)) {
                raw = config.getString(fullPath, fallback);
            }
        } catch (RuntimeException ignored) {
            raw = fallback;
        }
        String safeRaw = raw != null ? raw : (fallback != null ? fallback : "");
        try {
            return clean(TextFormatter.parse(safeRaw, TagResolver.resolver(resolvers)));
        } catch (RuntimeException ex) {
            return clean(Component.text(safeRaw));
        }
    }

    public List<Component> lore(String itemPath, List<String> fallback, TagResolver... resolvers) {
        return loreAt("gui-items." + itemPath + ".lore", fallback, resolvers);
    }

    public List<Component> loreAt(String fullPath, List<String> fallback, TagResolver... resolvers) {
        List<String> lines = fallback;
        try {
            if (config != null && config.isList(fullPath)) {
                lines = config.getStringList(fullPath);
            }
        } catch (RuntimeException ignored) {
            lines = fallback;
        }
        return renderLore(lines, TagResolver.resolver(resolvers));
    }

    public ItemStack item(Material material, String itemPath, String defaultName,
                          List<String> defaultLore, TagResolver... resolvers) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name(itemPath, defaultName, resolvers));
            meta.lore(lore(itemPath, defaultLore, resolvers));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack head(UUID ownerUuid, String itemPath, String defaultName,
                          List<String> defaultLore, TagResolver... resolvers) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) stack.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(ownerUuid));
            meta.displayName(name(itemPath, defaultName, resolvers));
            meta.lore(lore(itemPath, defaultLore, resolvers));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public boolean has(String fullPath) {
        try {
            return config != null && config.contains(fullPath);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public static String safe(String value, String fallback) {
        return (value == null || value.isEmpty()) ? fallback : value;
    }

    private static List<Component> renderLore(List<String> lines, TagResolver resolver) {
        if (lines == null || lines.isEmpty()) {
            return List.of();
        }
        List<Component> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            if (line == null || line.isEmpty()) {
                out.add(Component.empty());
            } else {
                try {
                    out.add(clean(TextFormatter.parse(line, resolver)));
                } catch (RuntimeException ex) {
                    out.add(clean(Component.text(line)));
                }
            }
        }
        return out;
    }

    private static Component clean(Component component) {
        return component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
