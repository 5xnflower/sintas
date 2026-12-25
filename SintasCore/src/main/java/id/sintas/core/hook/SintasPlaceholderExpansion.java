package id.sintas.core.hook;

import id.sintas.core.SintasCore;
import id.sintas.core.bounty.BountyManager;
import id.sintas.core.bounty.BountyTopEntry;
import id.sintas.core.config.Settings;
import id.sintas.core.fraksi.Fraksi;
import id.sintas.core.fraksi.FraksiManager;
import id.sintas.core.wallet.WalletManager;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Integrasi PlaceholderAPI untuk SintasCore (identifier: %sintascore_...%).
 */
public final class SintasPlaceholderExpansion extends PlaceholderExpansion {

    private static final NumberFormat NUMBER_FORMAT = NumberFormat.getIntegerInstance(Locale.US);

    private final SintasCore plugin;
    private final BountyManager bountyManager;
    private final WalletManager walletManager;
    private final FraksiManager fraksiManager;

    public SintasPlaceholderExpansion(SintasCore plugin,
                                      BountyManager bountyManager,
                                      WalletManager walletManager,
                                      FraksiManager fraksiManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.walletManager = walletManager;
        this.fraksiManager = fraksiManager;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "sintascore";
    }

    @Override
    public @NotNull String getAuthor() {
        return "SintasSMP";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);

        // Leaderboard global (tidak membutuhkan player)
        if (key.startsWith("bounty_top_name_")) {
            return topEntryField(key.substring("bounty_top_name_".length()), true);
        }
        if (key.startsWith("bounty_top_value_")) {
            return topEntryField(key.substring("bounty_top_value_".length()), false);
        }

        if (player == null) {
            return "";
        }

        UUID uuid = player.getUniqueId();
        Settings s = plugin.settings();

        return switch (key) {
            case "bounty" -> String.valueOf(bountyManager.getBounty(uuid));
            case "bounty_formatted" -> NUMBER_FORMAT.format(bountyManager.getBounty(uuid));
            case "bounty_attack_buff", "bounty_melee_damage" ->
                    BountyManager.formatDecimal(bountyManager.getMeleeDamageBonus(uuid));
            case "bounty_defense_buff" ->
                    BountyManager.formatDecimal(bountyManager.getDefenseBuffPercent(uuid));
            case "bounty_attack_buff_display", "bounty_attack_buff_percent" ->
                    "+" + BountyManager.formatDecimal(bountyManager.getMeleeDamageBonus(uuid)) + " DMG";
            case "bounty_defense_buff_percent" ->
                    BountyManager.formatDecimal(bountyManager.getDefenseBuffPercent(uuid)) + "%";
            case "pvp_status" -> {
                if (bountyManager.isPvpLocked(uuid)) {
                    yield "LOCKED";
                }
                yield bountyManager.isPvpEnabled(uuid) ? "ON" : "OFF";
            }
            case "pvp_enabled" -> String.valueOf(bountyManager.isPvpEnabled(uuid));
            case "bounty_rewards" -> String.valueOf(bountyManager.getPendingRewardCount(uuid));
            case "bounty_rewards_gold" -> String.valueOf(bountyManager.getPendingRewardGold(uuid));
            case "bounty_can_redeem" -> {
                int b = bountyManager.getBounty(uuid);
                yield String.valueOf(b >= 1 && b <= s.bountyRedeemMax());
            }
            case "bounty_redeem_cost" -> {
                int b = bountyManager.getBounty(uuid);
                yield String.valueOf(b * s.bountyRedeemCostPerBounty());
            }
            case "wallet_balance" -> String.valueOf(walletManager.getBalance(uuid));
            case "wallet_max" -> {
                Player online = player.getPlayer();
                int slots = online != null ? walletManager.getAllowedSlots(online) : s.walletFreeSlots();
                yield String.valueOf(slots * 64);
            }
            case "fraksi", "faction" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f != null ? f.name() : "-";
            }
            case "fraksi_role", "faction_role" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f == null ? "-" : f.roleNameOf(uuid);
            }
            case "fraksi_color", "faction_color" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f == null ? "" : fraksiManager.getColor(f).hex();
            }
            case "fraksi_bounty", "faction_bounty" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f != null ? String.valueOf(fraksiManager.getTotalBounty(f)) : "0";
            }
            case "fraksi_members", "faction_members" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f != null ? String.valueOf(f.size()) : "0";
            }
            case "fraksi_max_members", "faction_max_members" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f != null ? String.valueOf(f.maxMembers()) : "0";
            }
            case "fraksi_allies", "faction_allies" -> {
                Fraksi f = fraksiManager.getFraksiByPlayer(uuid);
                yield f != null ? String.valueOf(f.allies().size()) : "0";
            }
            default -> null;
        };
    }

    private String topEntryField(String rawRank, boolean nameField) {
        int rank;
        try {
            rank = Integer.parseInt(rawRank);
        } catch (NumberFormatException ex) {
            return "";
        }
        if (rank < 1 || rank > 10) {
            return "";
        }
        List<BountyTopEntry> top = bountyManager.getTopBounties(10);
        if (rank > top.size()) {
            return nameField ? "-" : "0";
        }
        BountyTopEntry entry = top.get(rank - 1);
        return nameField ? entry.name() : String.valueOf(entry.bounty());
    }
}
