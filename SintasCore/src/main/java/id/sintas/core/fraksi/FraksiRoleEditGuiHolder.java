package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder for editing a single custom role's permissions.
 */
public final class FraksiRoleEditGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int fraksiId;
    private final int roleId;
    private final Map<Integer, FactionPermission> permSlots;
    private Inventory inventory;

    public FraksiRoleEditGuiHolder(UUID owner, int fraksiId, int roleId,
                                   Map<Integer, FactionPermission> permSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.roleId = roleId;
        this.permSlots = permSlots;
    }

    public UUID owner() { return owner; }
    public int fraksiId() { return fraksiId; }
    public int roleId() { return roleId; }
    public FactionPermission permAt(int slot) { return permSlots.get(slot); }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
