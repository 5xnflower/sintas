package id.sintas.core.info;

import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by info.yml (/rules and /discord menus).
 */
public final class InfoConfig {

    public record MenuItemSpec(int slot, Material material, String name, List<String> lore) {
        public ItemStack buildItem() {
            ItemStack stack = new ItemStack(material);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.displayName(cleanParse(name, TagResolver.empty()));
                if (lore != null && !lore.isEmpty()) {
                    List<Component> out = new ArrayList<>(lore.size());
                    for (String line : lore) {
                        out.add(line == null || line.isEmpty()
                                ? Component.empty()
                                : cleanParse(line, TagResolver.empty()));
                    }
                    meta.lore(out);
                }
                stack.setItemMeta(meta);
            }
            return stack;
        }
    }

    private final Settings.SoundSetting openSound;
    private final Settings.SoundSetting clickSound;
    private final Settings.SoundSetting errorSound;

    private final boolean rulesEnabled;
    private final String rulesDisabledMessage;
    private final String rulesGuiTitle;
    private final int rulesGuiSize;
    private final List<MenuItemSpec> rulesItems;

    private final boolean discordEnabled;
    private final String discordDisabledMessage;
    private final String discordGuiTitle;
    private final int discordGuiSize;
    private final String discordUrl;
    private final String discordChatMessage;
    private final String discordHoverText;
    private final MenuItemSpec discordItem;

    public InfoConfig(FileConfiguration c, Logger log) {
        this.openSound = sound(c, "sounds.open", "minecraft:ui.button.click",
                Sound.UI_BUTTON_CLICK, 0.8, 1.1, log);
        this.clickSound = sound(c, "sounds.click", "minecraft:entity.experience_orb.pickup",
                Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.2, log);
        this.errorSound = sound(c, "sounds.error", "minecraft:entity.villager.no",
                Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);

        this.rulesEnabled = c.getBoolean("rules.enabled", true);
        this.rulesDisabledMessage = c.getString("rules.disabled-message",
                "<red>Rules menu is currently disabled.</red>");
        this.rulesGuiTitle = c.getString("rules.gui-title", "<gold><bold>Server Rules</bold></gold>");
        this.rulesGuiSize = normalizeGuiSize(c.getInt("rules.gui-size", 27));

        List<MenuItemSpec> loadedRules = new ArrayList<>();
        ConfigurationSection rulesItemsSec = c.getConfigurationSection("rules.items");
        if (rulesItemsSec != null) {
            for (String key : rulesItemsSec.getKeys(false)) {
                ConfigurationSection sec = rulesItemsSec.getConfigurationSection(key);
                if (sec == null) {
                    continue;
                }
                int slot = clampSlot(sec.getInt("slot", 13), this.rulesGuiSize);
                Material mat = parseMaterial(sec.getString("material", "BOOK"),
                        Material.BOOK, "rules.items." + key + ".material", log);
                String name = sec.getString("name", "<gold><bold>" + key + "</bold></gold>");
                List<String> lore = sec.getStringList("lore");
                loadedRules.add(new MenuItemSpec(slot, mat, name, lore == null ? List.of() : List.copyOf(lore)));
            }
        }
        this.rulesItems = Collections.unmodifiableList(loadedRules);

        this.discordEnabled = c.getBoolean("discord.enabled", true);
        this.discordDisabledMessage = c.getString("discord.disabled-message",
                "<red>Discord menu is currently disabled.</red>");
        this.discordGuiTitle = c.getString("discord.gui-title", "<aqua><bold>Discord Server</bold></aqua>");
        this.discordGuiSize = normalizeGuiSize(c.getInt("discord.gui-size", 27));
        this.discordUrl = c.getString("discord.url", "https://discord.gg/sintas").trim();
        this.discordChatMessage = c.getString("discord.chat-message",
                "<aqua>Join our Discord community: <underlined><white><url></white></underlined></aqua>");
        this.discordHoverText = c.getString("discord.hover-text",
                "<green>Click to open Discord link.</green>");

        int discordSlot = clampSlot(c.getInt("discord.item.slot", 13), this.discordGuiSize);
        Material discordMat = parseMaterial(c.getString("discord.item.material", "LIGHT_BLUE_CANDLE"),
                Material.LIGHT_BLUE_CANDLE, "discord.item.material", log);
        String discordName = c.getString("discord.item.name", "<aqua><bold>Discord Server</bold></aqua>");
        List<String> discordLore = c.getStringList("discord.item.lore");
        this.discordItem = new MenuItemSpec(
                discordSlot,
                discordMat,
                discordName,
                discordLore == null ? List.of() : List.copyOf(discordLore)
        );
    }

    public Settings.SoundSetting openSound() { return openSound; }
    public Settings.SoundSetting clickSound() { return clickSound; }
    public Settings.SoundSetting errorSound() { return errorSound; }

    public boolean rulesEnabled() { return rulesEnabled; }
    public String rulesDisabledMessage() { return rulesDisabledMessage; }
    public String rulesGuiTitle() { return rulesGuiTitle; }
    public int rulesGuiSize() { return rulesGuiSize; }
    public List<MenuItemSpec> rulesItems() { return rulesItems; }

    public boolean discordEnabled() { return discordEnabled; }
    public String discordDisabledMessage() { return discordDisabledMessage; }
    public String discordGuiTitle() { return discordGuiTitle; }
    public int discordGuiSize() { return discordGuiSize; }
    public String discordUrl() { return discordUrl; }
    public String discordChatMessage() { return discordChatMessage; }
    public String discordHoverText() { return discordHoverText; }
    public MenuItemSpec discordItem() { return discordItem; }

    public static Component cleanParse(String raw, TagResolver resolver) {
        try {
            return TextFormatter.parse(raw != null ? raw : "", resolver)
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        } catch (RuntimeException ex) {
            return Component.text(raw != null ? raw : "")
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        }
    }

    private static int normalizeGuiSize(int raw) {
        int clamped = Math.max(9, Math.min(54, raw));
        return ((clamped + 8) / 9) * 9;
    }

    private static int clampSlot(int raw, int size) {
        return Math.max(0, Math.min(size - 1, raw));
    }

    private static Material parseMaterial(String raw, Material fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (norm.startsWith("MINECRAFT:")) {
            norm = norm.substring("MINECRAFT:".length());
        }
        Material mat = Material.matchMaterial(norm);
        if (mat == null || !mat.isItem()) {
            log.warning("Invalid material '" + raw + "' at " + path + " (using fallback " + fallback.name() + ").");
            return fallback;
        }
        return mat;
    }

    private static Settings.SoundSetting sound(FileConfiguration c, String path, String defSound,
                                               Sound fallback, double defVol, double defPitch, Logger log) {
        String raw = c.getString(path + ".sound", defSound);
        Sound parsed = parseSound(raw, fallback, path + ".sound", log);
        float vol = (float) Math.max(0.0, c.getDouble(path + ".volume", defVol));
        float pitch = (float) Math.max(0.1, Math.min(2.0, c.getDouble(path + ".pitch", defPitch)));
        return new Settings.SoundSetting(parsed, vol, pitch);
    }

    private static Sound parseSound(String raw, Sound fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        Registry<Sound> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.SOUND_EVENT);
        NamespacedKey key = NamespacedKey.fromString(lower);
        if (key != null) {
            Sound s = registry.get(key);
            if (s != null) {
                return s;
            }
        }
        String norm = lower.replace('.', '_');
        NamespacedKey matched = registry.keyStream()
                .filter(k -> k.getKey().replace('.', '_').equals(norm))
                .findFirst()
                .orElse(null);
        if (matched != null) {
            Sound s = registry.get(matched);
            if (s != null) {
                return s;
            }
        }
        log.warning("Unknown sound '" + raw + "' at " + path + " (using fallback).");
        return fallback;
    }
}
