package id.sintas.core.kit;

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
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by kits.yml.
 */
public final class KitConfig {

    private final FileConfiguration config;
    private final boolean enabled;
    private final boolean blockInCombat;
    private final Settings.SoundSetting openSound;
    private final Settings.SoundSetting clickSound;
    private final Settings.SoundSetting claimSound;
    private final Settings.SoundSetting errorSound;
    private final Map<String, KitDefinition> kits;

    public KitConfig(FileConfiguration c, Logger log) {
        this.config = c;
        this.enabled = c.getBoolean("enabled", true);
        this.blockInCombat = c.getBoolean("block-in-combat", true);

        this.openSound = sound(c, "sounds.open", "minecraft:block.chest.open", Sound.BLOCK_CHEST_OPEN, 0.8, 1.1, log);
        this.clickSound = sound(c, "sounds.click", "minecraft:ui.button.click", Sound.UI_BUTTON_CLICK, 0.8, 1.1, log);
        this.claimSound = sound(c, "sounds.claim", "minecraft:entity.player.levelup", Sound.ENTITY_PLAYER_LEVELUP, 0.9, 1.2, log);
        this.errorSound = sound(c, "sounds.error", "minecraft:entity.villager.no", Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);

        LinkedHashMap<String, KitDefinition> loaded = new LinkedHashMap<>();
        ConfigurationSection kitsSec = c.getConfigurationSection("kits");
        if (kitsSec != null) {
            for (String key : kitsSec.getKeys(false)) {
                ConfigurationSection entry = kitsSec.getConfigurationSection(key);
                if (entry == null) {
                    continue;
                }
                String id = key.trim().toLowerCase(Locale.ROOT);
                KitCategory category = KitCategory.fromString(entry.getString("category", "FREE"));
                int slot = Math.max(0, Math.min(26, entry.getInt("slot", 13)));
                Material icon = parseMaterial(entry.getString("icon", "CHEST"), Material.CHEST, "kits." + id + ".icon", log);
                String name = entry.getString("name", "<gold><bold>" + id + "</bold></gold>");
                String perm = entry.getString("permission", "").trim();
                String group = entry.getString("luckperms-group", "").trim();
                long cooldownSec = Math.max(0L, entry.getLong("cooldown-seconds", 3600L));
                List<String> lore = entry.getStringList("lore");
                List<ItemStack> items = parseItems(entry.getList("items"), "kits." + id + ".items", log);

                loaded.put(id, new KitDefinition(id, category, slot, icon, name, perm, group, cooldownSec,
                        lore == null ? List.of() : List.copyOf(lore), items));
            }
        }
        this.kits = Collections.unmodifiableMap(loaded);
    }

    // ------------------------------------------------------------------ GUI Helpers

    public Component title(String key, String fallback) {
        String raw = config.isString("gui-titles." + key) ? config.getString("gui-titles." + key, fallback) : fallback;
        try {
            return TextFormatter.parse(raw != null ? raw : fallback);
        } catch (RuntimeException ex) {
            return Component.text(fallback);
        }
    }

    public int itemSlot(String path, int fallback) {
        return Math.max(0, Math.min(26, config.getInt("gui-items." + path + ".slot", fallback)));
    }

    public ItemStack guiItem(String path, Material fallbackMat, String fallbackName, List<String> fallbackLore) {
        Material mat = parseMaterial(config.getString("gui-items." + path + ".icon", fallbackMat.name()),
                fallbackMat, "gui-items." + path + ".icon", null);
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            String rawName = config.isString("gui-items." + path + ".name")
                    ? config.getString("gui-items." + path + ".name", fallbackName)
                    : fallbackName;
            List<String> rawLore = config.isList("gui-items." + path + ".lore")
                    ? config.getStringList("gui-items." + path + ".lore")
                    : fallbackLore;
            meta.displayName(cleanParse(rawName, TagResolver.empty()));
            List<Component> loreOut = new ArrayList<>();
            if (rawLore != null) {
                for (String line : rawLore) {
                    loreOut.add(line == null || line.isEmpty() ? Component.empty() : cleanParse(line, TagResolver.empty()));
                }
            }
            meta.lore(loreOut);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public String statusLine(String key, String fallback) {
        String raw = config.getString("gui-items." + key, fallback);
        return raw != null ? raw : fallback;
    }

    public Component cleanParse(String raw, TagResolver resolver) {
        try {
            return TextFormatter.parse(raw != null ? raw : "", resolver)
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        } catch (RuntimeException ex) {
            return Component.text(raw != null ? raw : "")
                    .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        }
    }

    // ------------------------------------------------------------------ Item Parsing

    private List<ItemStack> parseItems(List<?> rawList, String path, Logger log) {
        if (rawList == null || rawList.isEmpty()) {
            return List.of();
        }
        Registry<Enchantment> enchantRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT);
        List<ItemStack> out = new ArrayList<>();
        int index = 0;
        for (Object obj : rawList) {
            index++;
            if (!(obj instanceof Map<?, ?> map)) {
                continue;
            }
            Object matObj = map.get("material");
            if (matObj == null) {
                continue;
            }
            Material mat = parseMaterial(String.valueOf(matObj), null, path + "[" + index + "].material", log);
            if (mat == null || mat.isAir() || !mat.isItem()) {
                continue;
            }
            int amount = 1;
            Object amtObj = map.get("amount");
            if (amtObj instanceof Number num) {
                amount = Math.max(1, Math.min(mat.getMaxStackSize(), num.intValue()));
            } else if (amtObj != null) {
                try {
                    amount = Math.max(1, Math.min(mat.getMaxStackSize(), Integer.parseInt(String.valueOf(amtObj).trim())));
                } catch (NumberFormatException ignored) {
                }
            }

            ItemStack stack = new ItemStack(mat, amount);
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                Object nameObj = map.get("name");
                if (nameObj instanceof String s && !s.isBlank()) {
                    meta.displayName(cleanParse(s, TagResolver.empty()));
                }

                Object potionObj = map.get("potion-type");
                if (potionObj instanceof String pStr && !pStr.isBlank() && meta instanceof PotionMeta pm) {
                    try {
                        String norm = pStr.trim().toUpperCase(Locale.ROOT);
                        if (norm.startsWith("MINECRAFT:")) {
                            norm = norm.substring("MINECRAFT:".length());
                        }
                        pm.setBasePotionType(PotionType.valueOf(norm));
                    } catch (IllegalArgumentException ex) {
                        log.warning("Unknown potion-type '" + pStr + "' at " + path + "[" + index + "].");
                    }
                }

                Object enchObj = map.get("enchantments");
                if (enchObj instanceof List<?> enchList) {
                    for (Object eEntry : enchList) {
                        if (eEntry == null) {
                            continue;
                        }
                        String[] parts = String.valueOf(eEntry).trim().split(":", 2);
                        if (parts.length == 2) {
                            applyEnchant(meta, enchantRegistry, parts[0], parts[1], path + "[" + index + "]", log);
                        }
                    }
                } else if (enchObj instanceof Map<?, ?> enchMap) {
                    for (Map.Entry<?, ?> entry : enchMap.entrySet()) {
                        applyEnchant(meta, enchantRegistry,
                                String.valueOf(entry.getKey()),
                                String.valueOf(entry.getValue()),
                                path + "[" + index + "]", log);
                    }
                }
                stack.setItemMeta(meta);
            }
            out.add(stack);
        }
        return Collections.unmodifiableList(out);
    }

    private void applyEnchant(ItemMeta meta, Registry<Enchantment> registry,
                              String rawName, String rawLevel, String path, Logger log) {
        String keyStr = rawName.trim().toLowerCase(Locale.ROOT);
        if (keyStr.startsWith("minecraft:")) {
            keyStr = keyStr.substring("minecraft:".length());
        }
        int level;
        try {
            level = Math.max(1, Integer.parseInt(rawLevel.trim()));
        } catch (NumberFormatException ex) {
            log.warning("Invalid enchantment level '" + rawLevel + "' for '" + rawName + "' at " + path);
            return;
        }
        Enchantment ench = registry.get(NamespacedKey.minecraft(keyStr));
        if (ench == null) {
            log.warning("Unknown enchantment '" + rawName + "' at " + path);
            return;
        }
        meta.addEnchant(ench, level, true);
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
            if (log != null) {
                log.warning("Invalid item material '" + raw + "' at " + path + ".");
            }
            return fallback;
        }
        return mat;
    }

    // ------------------------------------------------------------------ Getters

    public boolean enabled() { return enabled; }
    public boolean blockInCombat() { return blockInCombat; }
    public Settings.SoundSetting openSound() { return openSound; }
    public Settings.SoundSetting clickSound() { return clickSound; }
    public Settings.SoundSetting claimSound() { return claimSound; }
    public Settings.SoundSetting errorSound() { return errorSound; }
    public Map<String, KitDefinition> kits() { return kits; }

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
