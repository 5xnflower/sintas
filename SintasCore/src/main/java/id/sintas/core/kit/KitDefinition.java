package id.sintas.core.kit;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;

public record KitDefinition(
        String id,
        KitCategory category,
        int slot,
        Material icon,
        String name,
        String permission,
        String luckpermsGroup,
        long cooldownSeconds,
        List<String> lore,
        List<ItemStack> items
) {
}
