package id.sintas.core.perk;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Resolves the highest applicable membership perk values for a player
 * across perks.yml tiers (permission or LuckPerms group.<name>) plus legacy wallet permissions.
 */
public final class PerkResolver {

    private static final DecimalFormat PCT_FMT = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private final SintasCore plugin;

    public PerkResolver(SintasCore plugin) {
        this.plugin = plugin;
    }

    public int getWalletSlots(Player player) {
        Settings s = plugin.settings();
        int best = s.walletFreeSlots();
        if (s.walletPremiumPermission() != null && !s.walletPremiumPermission().isBlank()
                && player.hasPermission(s.walletPremiumPermission())) {
            best = Math.max(best, s.walletPremiumSlots());
        } else if (s.walletRegularPermission() != null && !s.walletRegularPermission().isBlank()
                && player.hasPermission(s.walletRegularPermission())) {
            best = Math.max(best, s.walletRegularSlots());
        }

        PerkConfig pc = plugin.perkConfig();
        if (pc != null && pc.enabled()) {
            for (PerkConfig.PerkTier tier : pc.tiers().values()) {
                if (tier.matches(player)) {
                    best = Math.max(best, tier.walletSlots());
                }
            }
        }
        return Math.max(9, Math.min(27, best));
    }

    public int getWalletSlots(OfflinePlayer offlinePlayer) {
        if (offlinePlayer instanceof Player player) {
            return getWalletSlots(player);
        }
        if (offlinePlayer != null && offlinePlayer.isOnline()) {
            Player online = offlinePlayer.getPlayer();
            if (online != null) {
                return getWalletSlots(online);
            }
        }
        PerkConfig pc = plugin.perkConfig();
        if (pc != null && pc.enabled()) {
            return pc.defaultTier().walletSlots();
        }
        return plugin.settings().walletFreeSlots();
    }

    public int getExtraEnderchestSlots(Player player) {
        PerkConfig pc = plugin.perkConfig();
        if (pc == null || !pc.enabled() || !pc.extraEcEnabled()) {
            return 0;
        }
        int best = 0;
        for (PerkConfig.PerkTier tier : pc.tiers().values()) {
            if (tier.matches(player)) {
                best = Math.max(best, tier.extraEnderchestSlots());
            }
        }
        return Math.max(0, Math.min(27, best));
    }

    public double getFactionDiscountPercent(Player player) {
        PerkConfig pc = plugin.perkConfig();
        if (pc == null || !pc.enabled()) {
            return 0.0;
        }
        double best = 0.0;
        for (PerkConfig.PerkTier tier : pc.tiers().values()) {
            if (tier.matches(player)) {
                best = Math.max(best, tier.factionDiscountPercent());
            }
        }
        return Math.max(0.0, Math.min(95.0, best));
    }

    public double getRedeemDiscountPercent(Player player) {
        PerkConfig pc = plugin.perkConfig();
        if (pc == null || !pc.enabled()) {
            return 0.0;
        }
        double best = 0.0;
        for (PerkConfig.PerkTier tier : pc.tiers().values()) {
            if (tier.matches(player)) {
                best = Math.max(best, tier.redeemDiscountPercent());
            }
        }
        return Math.max(0.0, Math.min(95.0, best));
    }

    public static int applyDiscount(int baseCost, double discountPercent) {
        if (baseCost <= 0) {
            return 0;
        }
        if (discountPercent <= 0.0) {
            return baseCost;
        }
        return Math.max(1, (int) Math.floor(baseCost * (1.0 - (discountPercent / 100.0))));
    }

    public static String formatPercent(double percent) {
        return PCT_FMT.format(Math.max(0.0, percent)) + "%";
    }
}
