package id.sintas.core.display;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Mengambil prefix, nama rank, dan bobot urutan pemain secara opsional dari LuckPerms (utama)
 * atau Vault (cadangan) menggunakan refleksi ter-cache agar ringan tanpa dependensi compile-time.
 */
public final class PrefixResolver {

    public record RankInfo(Component prefix, String rankName, int weight) {
    }

    // LuckPerms handles
    private Object lpPlayerAdapter;
    private Method lpGetMetaData;
    private Method lpGetPrefix;
    private Method lpGetPrimaryGroup;
    private Method lpGetWeight;

    // Vault handles
    private Object vaultChat;
    private Method vaultGetPlayerPrefix;
    private Method vaultGetPrimaryGroup;

    public PrefixResolver(SintasCore plugin) {
        initLuckPerms(plugin);
        if (lpPlayerAdapter == null) {
            initVault(plugin);
        }
    }

    private void initLuckPerms(SintasCore plugin) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            return;
        }
        try {
            Class<?> providerClass = Class.forName("net.luckperms.api.LuckPermsProvider");
            Object lp = providerClass.getMethod("get").invoke(null);
            Method getAdapter = lp.getClass().getMethod("getPlayerAdapter", Class.class);
            lpPlayerAdapter = getAdapter.invoke(lp, Player.class);
            lpGetMetaData = lpPlayerAdapter.getClass().getMethod("getMetaData", Object.class);
            Class<?> metaClass = Class.forName("net.luckperms.api.cacheddata.CachedMetaData");
            lpGetPrefix = metaClass.getMethod("getPrefix");
            lpGetPrimaryGroup = metaClass.getMethod("getPrimaryGroup");
            lpGetWeight = metaClass.getMethod("getWeight");
            plugin.getLogger().info("Hook LuckPerms rank & prefix aktif untuk Tab List.");
        } catch (ReflectiveOperationException | RuntimeException ex) {
            lpPlayerAdapter = null;
            lpGetMetaData = null;
            lpGetPrefix = null;
            lpGetPrimaryGroup = null;
            lpGetWeight = null;
            plugin.getLogger().warning("Gagal hook LuckPerms: " + ex.getMessage());
        }
    }

    private void initVault(SintasCore plugin) {
        try {
            Class<?> chatClass = Class.forName("net.milkbowl.vault.chat.Chat");
            RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(chatClass);
            if (rsp != null && rsp.getProvider() != null) {
                vaultChat = rsp.getProvider();
                vaultGetPlayerPrefix = chatClass.getMethod("getPlayerPrefix", Player.class);
                vaultGetPrimaryGroup = chatClass.getMethod("getPrimaryGroup", Player.class);
                plugin.getLogger().info("Hook Vault rank & prefix aktif untuk Tab List.");
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            vaultChat = null;
            vaultGetPlayerPrefix = null;
            vaultGetPrimaryGroup = null;
        }
    }

    public RankInfo resolve(Player player, Settings s) {
        String rawPrefix = "";
        String group = "";
        int lpWeight = 0;

        if (lpPlayerAdapter != null && lpGetMetaData != null) {
            try {
                Object meta = lpGetMetaData.invoke(lpPlayerAdapter, player);
                if (meta != null) {
                    Object p = lpGetPrefix.invoke(meta);
                    if (p instanceof String str) {
                        rawPrefix = str;
                    }
                    Object g = lpGetPrimaryGroup.invoke(meta);
                    if (g instanceof String str) {
                        group = str;
                    }
                    Object w = lpGetWeight.invoke(meta);
                    if (w instanceof Integer i) {
                        lpWeight = i;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        } else if (vaultChat != null) {
            try {
                Object p = vaultGetPlayerPrefix.invoke(vaultChat, player);
                if (p instanceof String str) {
                    rawPrefix = str;
                }
                if (vaultGetPrimaryGroup != null) {
                    Object g = vaultGetPrimaryGroup.invoke(vaultChat, player);
                    if (g instanceof String str) {
                        group = str;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }

        // 1. Prefix khusus STAFF (hanya pemain dengan permission/grup staff).
        if (s.tabStaffEnabled()) {
            boolean isStaff = (s.tabStaffPermission() != null && !s.tabStaffPermission().isBlank()
                    && player.hasPermission(s.tabStaffPermission()))
                    || (s.tabStaffGroup() != null && !s.tabStaffGroup().isBlank()
                    && group.equalsIgnoreCase(s.tabStaffGroup()));
            if (isStaff) {
                return new RankInfo(
                        TextFormatter.parse(s.tabStaffTag()),
                        s.tabStaffName(),
                        Math.max(0, s.tabStaffOrder())
                );
            }
        }

        // 2. Cek membership Premium terlebih dahulu (setelah Staff).
        boolean isPremium = (s.tabPremiumPermission() != null && !s.tabPremiumPermission().isBlank()
                && player.hasPermission(s.tabPremiumPermission()))
                || (s.tabPremiumGroup() != null && !s.tabPremiumGroup().isBlank()
                && group.equalsIgnoreCase(s.tabPremiumGroup()));
        if (isPremium) {
            return new RankInfo(
                    TextFormatter.parse(s.tabPremiumTag()),
                    s.tabPremiumName(),
                    Math.max(0, s.tabPremiumOrder())
            );
        }

        // 3. Cek membership Regular setelah Premium.
        boolean isRegular = (s.tabRegularPermission() != null && !s.tabRegularPermission().isBlank()
                && player.hasPermission(s.tabRegularPermission()))
                || (s.tabRegularGroup() != null && !s.tabRegularGroup().isBlank()
                && group.equalsIgnoreCase(s.tabRegularGroup()));
        if (isRegular) {
            return new RankInfo(
                    TextFormatter.parse(s.tabRegularTag()),
                    s.tabRegularName(),
                    Math.max(0, s.tabRegularOrder())
            );
        }

        // 4. Pemain biasa / rank lain: jangan tampilkan prefix Owner/Admin/rank lain.
        String groupLower = (group == null || group.isBlank()) ? "default" : group.trim().toLowerCase(Locale.ROOT);
        int maxFallbackWeight = Math.max(0, s.tabRegularOrder() - 1);
        int weight = s.tabListGroupWeights().getOrDefault(groupLower, Math.max(0, Math.min(maxFallbackWeight, lpWeight)));
        if (weight > maxFallbackWeight) {
            weight = maxFallbackWeight;
        }

        Component prefix = (s.tabListDefaultPrefix() != null && !s.tabListDefaultPrefix().isEmpty())
                ? TextFormatter.parse(s.tabListDefaultPrefix())
                : Component.empty();

        return new RankInfo(prefix, s.tabListDefaultRankName(), weight);
    }

    private static String capitalize(String raw) {
        String[] parts = raw.split("[_\\-\\s]+");
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
        }
        return sb.length() == 0 ? raw : sb.toString();
    }
}
