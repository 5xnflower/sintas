package id.sintas.core.fraksi;

import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by factions.yml.
 */
public final class FactionConfig {

    private static final FactionColor FALLBACK_COLOR = new FactionColor(
            "gold", "Gold", TextColor.color(0xF59E0B), NamedTextColor.GOLD, Material.GOLD_BLOCK, "#f59e0b"
    );

    private final FileConfiguration config;
    private final boolean enabled;
    private final int minBounty;
    private final int createCostGold;
    private final int initialMaxMembers;
    private final int minNameLength;
    private final int maxNameLength;
    private final int namePromptSeconds;
    private final int inviteExpireSeconds;

    private final boolean upgradeEnabled;
    private final int maxMembersCap;
    private final int slotsPerUpgrade;
    private final int upgradeCostGold;

    private final boolean allyEnabled;
    private final int maxAllies;
    private final int allyRequestExpireSeconds;
    private final boolean allyPreventFriendlyFire;

    private final int maxCustomRoles;
    private final int roleMinNameLength;
    private final int roleMaxNameLength;
    private final int rolePromptSeconds;

    private final boolean nametagEnabled;
    private final boolean nametagShowPrefix;
    private final String nametagPrefixFormat;

    private final String defaultColorId;
    private final Map<String, FactionColor> colors;

    private final Settings.SoundSetting npcOpenSound;
    private final Settings.SoundSetting openSound;
    private final Settings.SoundSetting clickSound;
    private final Settings.SoundSetting createdSound;
    private final Settings.SoundSetting upgradeSound;
    private final Settings.SoundSetting allySound;
    private final Settings.SoundSetting roleSound;
    private final Settings.SoundSetting colorSound;
    private final Settings.SoundSetting inviteSound;
    private final Settings.SoundSetting joinSound;
    private final Settings.SoundSetting kickSound;
    private final Settings.SoundSetting leaveSound;
    private final Settings.SoundSetting disbandSound;
    private final Settings.SoundSetting errorSound;

    public FactionConfig(FileConfiguration c, Logger log) {
        this.config = c;
        this.enabled = c.getBoolean("enabled", true);
        this.minBounty = Math.max(0, c.getInt("create.min-bounty", 300));
        this.createCostGold = Math.max(0, c.getInt("create.cost-gold", 250));
        this.initialMaxMembers = Math.max(1, Math.min(21, c.getInt("create.initial-max-members", 10)));
        this.minNameLength = Math.max(2, c.getInt("create.min-name-length", 3));
        this.maxNameLength = Math.max(this.minNameLength, Math.min(32, c.getInt("create.max-name-length", 16)));
        this.namePromptSeconds = Math.max(10, c.getInt("create.name-prompt-seconds", 30));
        this.inviteExpireSeconds = Math.max(10, c.getInt("create.invite-expire-seconds", 60));

        this.upgradeEnabled = c.getBoolean("upgrade.enabled", true);
        this.maxMembersCap = Math.max(this.initialMaxMembers, Math.min(45, c.getInt("upgrade.max-members-cap", 25)));
        this.slotsPerUpgrade = Math.max(1, c.getInt("upgrade.slots-per-upgrade", 5));
        this.upgradeCostGold = Math.max(0, c.getInt("upgrade.cost-gold", 50));

        this.allyEnabled = c.getBoolean("ally.enabled", true);
        this.maxAllies = Math.max(1, Math.min(21, c.getInt("ally.max-allies", 3)));
        this.allyRequestExpireSeconds = Math.max(10, c.getInt("ally.request-expire-seconds", 60));
        this.allyPreventFriendlyFire = c.getBoolean("ally.prevent-friendly-fire", true);

        this.maxCustomRoles = Math.max(1, Math.min(21, c.getInt("roles.max-custom-roles", 5)));
        this.roleMinNameLength = Math.max(2, c.getInt("roles.min-name-length", 2));
        this.roleMaxNameLength = Math.max(this.roleMinNameLength, Math.min(24, c.getInt("roles.max-name-length", 16)));
        this.rolePromptSeconds = Math.max(10, c.getInt("roles.prompt-seconds", 30));

        this.nametagEnabled = c.getBoolean("nametag.enabled", true);
        this.nametagShowPrefix = c.getBoolean("nametag.show-prefix", true);
        this.nametagPrefixFormat = c.getString("nametag.prefix-format", "[<faction>] ");

        this.colors = parseColors(c.getConfigurationSection("colors"), log);
        String def = c.getString("default-color", "gold").trim().toLowerCase(Locale.ROOT);
        this.defaultColorId = this.colors.containsKey(def) ? def : this.colors.keySet().iterator().next();

        this.npcOpenSound = sound(c, "sounds.npc-open", "minecraft:item.armor.equip_gold", Sound.ITEM_ARMOR_EQUIP_GOLD, 1.0, 1.0, log);
        this.openSound = sound(c, "sounds.open", "minecraft:ui.button.click", Sound.UI_BUTTON_CLICK, 0.7, 1.1, log);
        this.clickSound = sound(c, "sounds.click", "minecraft:ui.button.click", Sound.UI_BUTTON_CLICK, 0.8, 1.0, log);
        this.createdSound = sound(c, "sounds.created", "minecraft:ui.toast.challenge_complete", Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8, 1.1, log);
        this.upgradeSound = sound(c, "sounds.upgrade", "minecraft:entity.player.levelup", Sound.ENTITY_PLAYER_LEVELUP, 0.9, 1.2, log);
        this.allySound = sound(c, "sounds.ally", "minecraft:entity.experience_orb.pickup", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.3, log);
        this.roleSound = sound(c, "sounds.role", "minecraft:ui.button.click", Sound.UI_BUTTON_CLICK, 0.8, 1.2, log);
        this.colorSound = sound(c, "sounds.color", "minecraft:entity.experience_orb.pickup", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.4, log);
        this.inviteSound = sound(c, "sounds.invite", "minecraft:entity.experience_orb.pickup", Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8, 1.2, log);
        this.joinSound = sound(c, "sounds.join", "minecraft:entity.player.levelup", Sound.ENTITY_PLAYER_LEVELUP, 0.8, 1.2, log);
        this.kickSound = sound(c, "sounds.kick", "minecraft:entity.villager.no", Sound.ENTITY_VILLAGER_NO, 0.9, 0.9, log);
        this.leaveSound = sound(c, "sounds.leave", "minecraft:block.wooden_door.close", Sound.BLOCK_WOODEN_DOOR_CLOSE, 0.8, 1.0, log);
        this.disbandSound = sound(c, "sounds.disband", "minecraft:entity.item.break", Sound.ENTITY_ITEM_BREAK, 0.8, 0.9, log);
        this.errorSound = sound(c, "sounds.error", "minecraft:entity.villager.no", Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);
    }

    // ------------------------------------------------------------------ GUI Helpers

    public Component title(String key, String fallback, TagResolver... resolvers) {
        String raw = config.isString("gui-titles." + key) ? config.getString("gui-titles." + key, fallback) : fallback;
        try {
            return TextFormatter.parse(raw != null ? raw : fallback, TagResolver.resolver(resolvers));
        } catch (RuntimeException ex) {
            return Component.text(fallback);
        }
    }

    public ItemStack item(Material mat, String path, String defaultName, List<String> defaultLore, TagResolver... resolvers) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            TagResolver combined = TagResolver.resolver(resolvers);
            meta.displayName(name("gui-items." + path + ".name", defaultName, combined));
            meta.lore(lore("gui-items." + path + ".lore", defaultLore, combined));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public ItemStack head(UUID ownerUuid, String path, String defaultName, List<String> defaultLore, TagResolver... resolvers) {
        ItemStack stack = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) stack.getItemMeta();
        if (meta != null) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(ownerUuid));
            TagResolver combined = TagResolver.resolver(resolvers);
            meta.displayName(name("gui-items." + path + ".name", defaultName, combined));
            meta.lore(lore("gui-items." + path + ".lore", defaultLore, combined));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private Component name(String fullPath, String fallback, TagResolver resolver) {
        String raw = config.isString(fullPath) ? config.getString(fullPath, fallback) : fallback;
        String safe = raw != null ? raw : fallback;
        try {
            return clean(TextFormatter.parse(safe, resolver));
        } catch (RuntimeException ex) {
            return clean(Component.text(safe));
        }
    }

    private List<Component> lore(String fullPath, List<String> fallback, TagResolver resolver) {
        List<String> lines = config.isList(fullPath) ? config.getStringList(fullPath) : fallback;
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

    private static Component clean(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    // ------------------------------------------------------------------ Color Helpers

    public FactionColor resolveColor(String id) {
        if (id != null && !id.isBlank()) {
            FactionColor found = colors.get(id.trim().toLowerCase(Locale.ROOT));
            if (found != null) {
                return found;
            }
        }
        return colors.getOrDefault(defaultColorId, FALLBACK_COLOR);
    }

    public FactionColor findColor(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return colors.get(id.trim().toLowerCase(Locale.ROOT));
    }

    public Map<String, FactionColor> colors() {
        return colors;
    }

    // ------------------------------------------------------------------ Getters

    public boolean enabled() { return enabled; }
    public int minBounty() { return minBounty; }
    public int createCostGold() { return createCostGold; }
    public int initialMaxMembers() { return initialMaxMembers; }
    public int minNameLength() { return minNameLength; }
    public int maxNameLength() { return maxNameLength; }
    public int namePromptSeconds() { return namePromptSeconds; }
    public int inviteExpireSeconds() { return inviteExpireSeconds; }

    public boolean upgradeEnabled() { return upgradeEnabled; }
    public int maxMembersCap() { return maxMembersCap; }
    public int slotsPerUpgrade() { return slotsPerUpgrade; }
    public int upgradeCostGold() { return upgradeCostGold; }

    public boolean allyEnabled() { return allyEnabled; }
    public int maxAllies() { return maxAllies; }
    public int allyRequestExpireSeconds() { return allyRequestExpireSeconds; }
    public boolean allyPreventFriendlyFire() { return allyPreventFriendlyFire; }

    public int maxCustomRoles() { return maxCustomRoles; }
    public int roleMinNameLength() { return roleMinNameLength; }
    public int roleMaxNameLength() { return roleMaxNameLength; }
    public int rolePromptSeconds() { return rolePromptSeconds; }

    public boolean nametagEnabled() { return nametagEnabled; }
    public boolean nametagShowPrefix() { return nametagShowPrefix; }
    public String nametagPrefixFormat() { return nametagPrefixFormat; }
    public String defaultColorId() { return defaultColorId; }

    public Settings.SoundSetting npcOpenSound() { return npcOpenSound; }
    public Settings.SoundSetting openSound() { return openSound; }
    public Settings.SoundSetting clickSound() { return clickSound; }
    public Settings.SoundSetting createdSound() { return createdSound; }
    public Settings.SoundSetting upgradeSound() { return upgradeSound; }
    public Settings.SoundSetting allySound() { return allySound; }
    public Settings.SoundSetting roleSound() { return roleSound; }
    public Settings.SoundSetting colorSound() { return colorSound; }
    public Settings.SoundSetting inviteSound() { return inviteSound; }
    public Settings.SoundSetting joinSound() { return joinSound; }
    public Settings.SoundSetting kickSound() { return kickSound; }
    public Settings.SoundSetting leaveSound() { return leaveSound; }
    public Settings.SoundSetting disbandSound() { return disbandSound; }
    public Settings.SoundSetting errorSound() { return errorSound; }

    // ------------------------------------------------------------------ Parsers

    private static Map<String, FactionColor> parseColors(ConfigurationSection sec, Logger log) {
        LinkedHashMap<String, FactionColor> map = new LinkedHashMap<>();
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection entry = sec.getConfigurationSection(key);
                if (entry == null) {
                    continue;
                }
                String id = key.trim().toLowerCase(Locale.ROOT);
                String displayName = entry.getString("name", capitalize(id));
                String hex = entry.getString("hex", "#f59e0b").trim();
                TextColor textColor = TextColor.fromHexString(hex);
                if (textColor == null) {
                    log.warning("Invalid hex color '" + hex + "' for faction color '" + key + "'. Using gold.");
                    textColor = TextColor.color(0xF59E0B);
                    hex = "#f59e0b";
                }
                String namedRaw = entry.getString("named", "GOLD").trim().toUpperCase(Locale.ROOT);
                NamedTextColor namedColor = NamedTextColor.NAMES.value(namedRaw.toLowerCase(Locale.ROOT));
                if (namedColor == null) {
                    namedColor = NamedTextColor.nearestTo(textColor);
                }
                String iconRaw = entry.getString("icon", "GOLD_BLOCK").trim().toUpperCase(Locale.ROOT);
                Material icon;
                try {
                    icon = Material.valueOf(iconRaw);
                    if (!icon.isItem()) {
                        icon = Material.GOLD_BLOCK;
                    }
                } catch (IllegalArgumentException ex) {
                    log.warning("Invalid icon '" + iconRaw + "' for faction color '" + key + "'. Using GOLD_BLOCK.");
                    icon = Material.GOLD_BLOCK;
                }
                map.put(id, new FactionColor(id, displayName, textColor, namedColor, icon, hex));
            }
        }
        if (map.isEmpty()) {
            map.put("gold", FALLBACK_COLOR);
            map.put("red", new FactionColor("red", "Red", TextColor.color(0xEF4444), NamedTextColor.RED, Material.RED_WOOL, "#ef4444"));
            map.put("blue", new FactionColor("blue", "Blue", TextColor.color(0x3B82F6), NamedTextColor.BLUE, Material.BLUE_WOOL, "#3b82f6"));
            map.put("green", new FactionColor("green", "Green", TextColor.color(0x22C55E), NamedTextColor.DARK_GREEN, Material.GREEN_WOOL, "#22c55e"));
        }
        return Collections.unmodifiableMap(map);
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

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
