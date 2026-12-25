package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder for the Custom Roles list GUI.
 */
public final class FraksiRolesGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int fraksiId;
    private final Map<Integer, Integer> roleSlots;
    private Inventory inventory;

    public FraksiRolesGuiHolder(UUID owner, int fraksiId, Map<Integer, Integer> roleSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.roleSlots = roleSlots;
    }

    public UUID owner() { return owner; }
    public int fraksiId() { return fraksiId; }
    public Integer roleAt(int slot) { return roleSlots.get(slot); }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
