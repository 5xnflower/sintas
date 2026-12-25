package id.sintas.core.skill;

import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.inventory.ItemStack;

import java.util.Locale;

public enum CasualWeapon {
    SHOVEL("shovel"),
    PICKAXE("pickaxe"),
    HOE("hoe"),
    SHIELD("shield"),
    AXE("axe"),
    SWORD("sword");

    private final String configKey;

    CasualWeapon(String configKey) {
        this.configKey = configKey;
    }

    public String configKey() {
        return configKey;
    }

    public static CasualWeapon detect(ItemStack mainHand, ItemStack offHand) {
        if (mainHand != null && !mainHand.getType().isAir()) {
            Material mat = mainHand.getType();
            if (Tag.ITEMS_SHOVELS.isTagged(mat)) return SHOVEL;
            if (Tag.ITEMS_PICKAXES.isTagged(mat)) return PICKAXE;
            if (Tag.ITEMS_HOES.isTagged(mat)) return HOE;
            if (mat == Material.SHIELD) return SHIELD;
            if (Tag.ITEMS_AXES.isTagged(mat)) return AXE;
            if (Tag.ITEMS_SWORDS.isTagged(mat)) return SWORD;
        }
        if ((mainHand == null || mainHand.getType().isAir())
                && offHand != null && offHand.getType() == Material.SHIELD) {
            return SHIELD;
        }
        return null;
    }

    public static CasualWeapon fromKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (CasualWeapon w : values()) {
            if (w.configKey.equals(norm)) {
                return w;
            }
        }
        return null;
    }
}
