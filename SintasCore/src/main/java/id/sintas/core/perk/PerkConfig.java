package id.sintas.core.perk;

import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by perks.yml.
 */
public final class PerkConfig {

    public record PerkTier(
            String id,
            String permission,
            String luckpermsGroup,
            int walletSlots,
            int extraEnderchestSlots,
            double factionDiscountPercent,
            double redeemDiscountPercent
    ) {
        public boolean matches(Player player) {
            if ("default".equalsIgnoreCase(id)) {
                return true;
            }
            if (permission != null && !permission.isBlank() && player.hasPermission(permission)) {
                return true;
            }
            if (luckpermsGroup != null && !luckpermsGroup.isBlank()
                    && player.hasPermission("group." + luckpermsGroup.toLowerCase(Locale.ROOT))) {
                return true;
            }
            return false;
        }
    }

    private final boolean enabled;
    private final boolean extraEcEnabled;
    private final boolean extraEcInterceptBlock;
    private final boolean extraEcAllowCommandOpen;
    private final boolean extraEcBlockInCombat;
    private final String extraEcUnifiedTitle;
    private final String extraEcExtraTitle;
    private final String lockedSlotName;
    private final List<String> lockedSlotLore;
    private final Settings.SoundSetting extraEcOpenSound;
    private final Settings.SoundSetting extraEcCloseSound;
    private final Settings.SoundSetting extraEcErrorSound;
    private final Map<String, PerkTier> tiers;
    private final PerkTier defaultTier;

    public PerkConfig(FileConfiguration c, Logger log) {
        this.enabled = c.getBoolean("enabled", true);
        this.extraEcEnabled = c.getBoolean("extra-enderchest.enabled", true);
        this.extraEcInterceptBlock = c.getBoolean("extra-enderchest.intercept-enderchest-block", true);
        this.extraEcAllowCommandOpen = c.getBoolean("extra-enderchest.allow-command-open", true);
        this.extraEcBlockInCombat = c.getBoolean("extra-enderchest.block-in-combat", true);
        this.extraEcUnifiedTitle = c.getString("extra-enderchest.gui-title-unified",
                "<dark_purple><bold>Ender Chest</bold></dark_purple> <dark_gray>(<slots> Slots)</dark_gray>");
        this.extraEcExtraTitle = c.getString("extra-enderchest.gui-title-extra",
                "<dark_purple><bold>Extra Ender Chest</bold></dark_purple> <dark_gray>(+<slots> Slots)</dark_gray>");
        this.lockedSlotName = c.getString("extra-enderchest.locked-slot-name",
                "<red><bold>Locked Slot</bold></red>");
        List<String> loreLines = c.getStringList("extra-enderchest.locked-slot-lore");
        this.lockedSlotLore = (loreLines == null || loreLines.isEmpty())
                ? List.of("<gray>Upgrade your rank to unlock this slot.</gray>")
                : List.copyOf(loreLines);

        this.extraEcOpenSound = sound(c, "extra-enderchest.sounds.open",
                "minecraft:block.ender_chest.open", Sound.BLOCK_ENDER_CHEST_OPEN, 0.7, 1.0, log);
        this.extraEcCloseSound = sound(c, "extra-enderchest.sounds.close",
                "minecraft:block.ender_chest.close", Sound.BLOCK_ENDER_CHEST_CLOSE, 0.7, 1.0, log);
        this.extraEcErrorSound = sound(c, "extra-enderchest.sounds.error",
                "minecraft:entity.villager.no", Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);

        LinkedHashMap<String, PerkTier> loaded = new LinkedHashMap<>();
        ConfigurationSection tierSec = c.getConfigurationSection("tiers");
        if (tierSec != null) {
            for (String key : tierSec.getKeys(false)) {
                ConfigurationSection entry = tierSec.getConfigurationSection(key);
                if (entry == null) {
                    continue;
                }
                String id = key.trim().toLowerCase(Locale.ROOT);
                String perm = entry.getString("permission", "").trim();
                String group = entry.getString("luckperms-group", "").trim();
                int walletSlots = Math.max(9, Math.min(27, entry.getInt("wallet-slots", 9)));
                int extraEc = Math.max(0, Math.min(27, entry.getInt("extra-enderchest-slots", 0)));
                double factionDisc = Math.max(0.0, Math.min(95.0, entry.getDouble("faction-discount-percent", 0.0)));
                double redeemDisc = Math.max(0.0, Math.min(95.0, entry.getDouble("redeem-discount-percent", 0.0)));
                loaded.put(id, new PerkTier(id, perm, group, walletSlots, extraEc, factionDisc, redeemDisc));
            }
        }
        PerkTier def = loaded.get("default");
        if (def == null) {
            def = new PerkTier("default", "", "", 9, 0, 0.0, 0.0);
            loaded.put("default", def);
        }
        this.defaultTier = def;
        this.tiers = Collections.unmodifiableMap(loaded);
    }

    public Component parseTitle(String raw, TagResolver... resolvers) {
        try {
            return TextFormatter.parse(raw, TagResolver.resolver(resolvers));
        } catch (RuntimeException ex) {
            return Component.text("Ender Chest");
        }
    }

    public Component lockedSlotNameComponent() {
        return clean(safeParse(lockedSlotName));
    }

    public List<Component> lockedSlotLoreComponents() {
        List<Component> out = new ArrayList<>(lockedSlotLore.size());
        for (String line : lockedSlotLore) {
            out.add(clean(safeParse(line)));
        }
        return out;
    }

    private static Component safeParse(String raw) {
        try {
            return TextFormatter.parse(raw != null ? raw : "");
        } catch (RuntimeException ex) {
            return Component.text(raw != null ? raw : "");
        }
    }

    private static Component clean(Component c) {
        return c.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public boolean enabled() { return enabled; }
    public boolean extraEcEnabled() { return extraEcEnabled; }
    public boolean extraEcInterceptBlock() { return extraEcInterceptBlock; }
    public boolean extraEcAllowCommandOpen() { return extraEcAllowCommandOpen; }
    public boolean extraEcBlockInCombat() { return extraEcBlockInCombat; }
    public String extraEcUnifiedTitle() { return extraEcUnifiedTitle; }
    public String extraEcExtraTitle() { return extraEcExtraTitle; }
    public Settings.SoundSetting extraEcOpenSound() { return extraEcOpenSound; }
    public Settings.SoundSetting extraEcCloseSound() { return extraEcCloseSound; }
    public Settings.SoundSetting extraEcErrorSound() { return extraEcErrorSound; }
    public Map<String, PerkTier> tiers() { return tiers; }
    public PerkTier defaultTier() { return defaultTier; }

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
