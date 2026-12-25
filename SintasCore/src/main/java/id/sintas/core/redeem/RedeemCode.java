package id.sintas.core.redeem;

import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Definisi satu kode /redeem beserta hadiah, batas pemakaian, dan waktu kadaluwarsa.
 */
public record RedeemCode(
        String code,
        int goldAmount,
        List<ItemStack> items,
        int maxUses,
        int uses,
        long expiresAt,
        boolean enabled,
        long createdAt,
        String source
) {
    public boolean isExpired(long now) {
        return expiresAt > 0L && now >= expiresAt;
    }

    public boolean isMaxUsesReached() {
        return maxUses > 0 && uses >= maxUses;
    }
}
