package id.sintas.core.waystone;

import id.sintas.core.config.Settings;
import id.sintas.core.display.TextFormatter;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/**
 * Reloadable configuration wrapper backed by waystones.yml.
 */
public final class WaystoneConfig {

    private final FileConfiguration config;
    private final boolean enabled;
    private final int warmupSeconds;
    private final int cooldownSeconds;
    private final boolean warmupLevitationEnabled;
    private final int warmupLevitationAmplifier;
    private final int teleportMinRadius;
    private final int teleportMaxRadius;
    private final int teleportVerticalSearch;
    private final boolean cancelOnMove;
    private final boolean cancelOnDamage;
    private final double moveCancelDistance;
    private final boolean blockInCombat;
    private final boolean protectBlocks;

    private final boolean ambientEnabled;
    private final Sound ambientSound;
    private final float ambientVolume;
    private final float ambientPitch;
    private final double ambientRadius;
    private final long ambientIntervalTicks;

    private final boolean ambientParticlesEnabled;
    private final Particle ambientParticle;
    private final int ambientParticleCount;
    private final double ambientParticleOffsetX;
    private final double ambientParticleOffsetY;
    private final double ambientParticleOffsetZ;
    private final double ambientParticleExtra;
    private final double ambientParticleYOffset;
    private final double ambientParticleRadius;
    private final long ambientParticleIntervalTicks;

    private final Settings.SoundSetting discoverSound;
    private final Settings.SoundSetting openSound;
    private final Settings.SoundSetting startSound;
    private final Settings.SoundSetting tickSound;
    private final Settings.SoundSetting teleportSound;
    private final Settings.SoundSetting cancelSound;
    private final Settings.SoundSetting errorSound;

    public WaystoneConfig(FileConfiguration c, Logger log) {
        this.config = c;
        this.enabled = c.getBoolean("enabled", true);
        this.warmupSeconds = Math.max(0, c.getInt("warmup-seconds", 3));
        this.cooldownSeconds = Math.max(0, c.getInt("cooldown-seconds", 15));
        this.warmupLevitationEnabled = c.getBoolean("warmup-levitation.enabled", true);
        this.warmupLevitationAmplifier = Math.max(0, Math.min(10, c.getInt("warmup-levitation.amplifier", 0)));
        this.teleportMinRadius = Math.max(1, Math.min(12, c.getInt("teleport-radius.min", 3)));
        this.teleportMaxRadius = Math.max(this.teleportMinRadius, Math.min(16, c.getInt("teleport-radius.max", 5)));
        this.teleportVerticalSearch = Math.max(1, Math.min(8, c.getInt("teleport-radius.vertical-search", 3)));
        this.cancelOnMove = c.getBoolean("cancel-on-move", true);
        this.cancelOnDamage = c.getBoolean("cancel-on-damage", true);
        this.moveCancelDistance = Math.max(0.1, c.getDouble("move-cancel-distance", 0.35));
        this.blockInCombat = c.getBoolean("block-in-combat", true);
        this.protectBlocks = c.getBoolean("protect-blocks", true);

        this.ambientEnabled = c.getBoolean("ambient.enabled", true);
        this.ambientSound = parseSound(c.getString("ambient.sound", "minecraft:block.beacon.ambient"),
                Sound.BLOCK_BEACON_AMBIENT, "ambient.sound", log);
        this.ambientVolume = (float) Math.max(0.0, c.getDouble("ambient.volume", 0.35));
        this.ambientPitch = (float) Math.max(0.1, Math.min(2.0, c.getDouble("ambient.pitch", 1.0)));
        this.ambientRadius = Math.max(1.0, Math.min(64.0, c.getDouble("ambient.radius", 10.0)));
        this.ambientIntervalTicks = Math.max(20L, c.getLong("ambient.interval-ticks", 80L));

        this.ambientParticlesEnabled = c.getBoolean("ambient-particles.enabled", true);
        this.ambientParticle = parseParticle(c.getString("ambient-particles.particle", "END_ROD"),
                Particle.END_ROD, "ambient-particles.particle", log);
        this.ambientParticleCount = Math.max(1, Math.min(50, c.getInt("ambient-particles.count", 6)));
        this.ambientParticleOffsetX = Math.max(0.0, Math.min(5.0, c.getDouble("ambient-particles.offset-x", 0.45)));
        this.ambientParticleOffsetY = Math.max(0.0, Math.min(5.0, c.getDouble("ambient-particles.offset-y", 0.65)));
        this.ambientParticleOffsetZ = Math.max(0.0, Math.min(5.0, c.getDouble("ambient-particles.offset-z", 0.45)));
        this.ambientParticleExtra = Math.max(0.0, Math.min(2.0, c.getDouble("ambient-particles.extra", 0.01)));
        this.ambientParticleYOffset = Math.max(-2.0, Math.min(5.0, c.getDouble("ambient-particles.y-offset", 1.15)));
        this.ambientParticleRadius = Math.max(1.0, Math.min(64.0, c.getDouble("ambient-particles.radius", 16.0)));
        this.ambientParticleIntervalTicks = Math.max(5L, c.getLong("ambient-particles.interval-ticks", 20L));

        this.discoverSound = sound(c, "sounds.discover", "minecraft:block.beacon.power_select",
                Sound.BLOCK_BEACON_POWER_SELECT, 0.9, 1.0, log);
        this.openSound = sound(c, "sounds.open", "minecraft:item.bottle.fill_dragonbreath",
                Sound.ITEM_BOTTLE_FILL_DRAGONBREATH, 0.8, 1.0, log);
        this.startSound = sound(c, "sounds.start", "minecraft:block.beacon.activate",
                Sound.BLOCK_BEACON_ACTIVATE, 0.9, 1.0, log);
        this.tickSound = sound(c, "sounds.tick", "minecraft:block.note_block.hat",
                Sound.BLOCK_NOTE_BLOCK_HAT, 0.5, 1.2, log);
        this.teleportSound = sound(c, "sounds.teleport", "minecraft:block.beacon.deactivate",
                Sound.BLOCK_BEACON_DEACTIVATE, 0.9, 1.0, log);
        this.cancelSound = sound(c, "sounds.cancel", "minecraft:block.vault.break",
                Sound.BLOCK_VAULT_BREAK, 0.9, 1.0, log);
        this.errorSound = sound(c, "sounds.error", "minecraft:entity.villager.no",
                Sound.ENTITY_VILLAGER_NO, 1.0, 1.0, log);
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

    public ItemStack item(Material mat, String path, String defaultName, List<String> defaultLore,
                          boolean glint, TagResolver... resolvers) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            TagResolver combined = TagResolver.resolver(resolvers);
            meta.displayName(name("gui-items." + path + ".name", defaultName, combined));
            meta.lore(lore("gui-items." + path + ".lore", defaultLore, combined));
            if (glint) {
                meta.setEnchantmentGlintOverride(true);
            }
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

    // ------------------------------------------------------------------ Getters

    public boolean enabled() { return enabled; }
    public int warmupSeconds() { return warmupSeconds; }
    public int cooldownSeconds() { return cooldownSeconds; }
    public boolean warmupLevitationEnabled() { return warmupLevitationEnabled; }
    public int warmupLevitationAmplifier() { return warmupLevitationAmplifier; }
    public int teleportMinRadius() { return teleportMinRadius; }
    public int teleportMaxRadius() { return teleportMaxRadius; }
    public int teleportVerticalSearch() { return teleportVerticalSearch; }
    public boolean cancelOnMove() { return cancelOnMove; }
    public boolean cancelOnDamage() { return cancelOnDamage; }
    public double moveCancelDistance() { return moveCancelDistance; }
    public boolean blockInCombat() { return blockInCombat; }
    public boolean protectBlocks() { return protectBlocks; }

    public boolean ambientEnabled() { return ambientEnabled; }
    public Sound ambientSound() { return ambientSound; }
    public float ambientVolume() { return ambientVolume; }
    public float ambientPitch() { return ambientPitch; }
    public double ambientRadius() { return ambientRadius; }
    public long ambientIntervalTicks() { return ambientIntervalTicks; }

    public boolean ambientParticlesEnabled() { return ambientParticlesEnabled; }
    public Particle ambientParticle() { return ambientParticle; }
    public int ambientParticleCount() { return ambientParticleCount; }
    public double ambientParticleOffsetX() { return ambientParticleOffsetX; }
    public double ambientParticleOffsetY() { return ambientParticleOffsetY; }
    public double ambientParticleOffsetZ() { return ambientParticleOffsetZ; }
    public double ambientParticleExtra() { return ambientParticleExtra; }
    public double ambientParticleYOffset() { return ambientParticleYOffset; }
    public double ambientParticleRadius() { return ambientParticleRadius; }
    public long ambientParticleIntervalTicks() { return ambientParticleIntervalTicks; }

    public Settings.SoundSetting discoverSound() { return discoverSound; }
    public Settings.SoundSetting openSound() { return openSound; }
    public Settings.SoundSetting startSound() { return startSound; }
    public Settings.SoundSetting tickSound() { return tickSound; }
    public Settings.SoundSetting teleportSound() { return teleportSound; }
    public Settings.SoundSetting cancelSound() { return cancelSound; }
    public Settings.SoundSetting errorSound() { return errorSound; }

    // ------------------------------------------------------------------ Sound & Particle Parsing

    private static Particle parseParticle(String raw, Particle fallback, String path, Logger log) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("MINECRAFT:")) {
            normalized = normalized.substring("MINECRAFT:".length());
        }
        try {
            Particle parsed = Particle.valueOf(normalized);
            if (parsed.getDataType() != Void.class) {
                log.warning("Particle '" + raw + "' at " + path + " requires extra data (using fallback).");
                return fallback;
            }
            return parsed;
        } catch (IllegalArgumentException ex) {
            log.warning("Unknown particle '" + raw + "' at " + path + " (using fallback).");
            return fallback;
        }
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
