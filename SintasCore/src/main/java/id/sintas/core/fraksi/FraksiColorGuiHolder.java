package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder for the Faction Color picker GUI.
 */
public final class FraksiColorGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int fraksiId;
    private final Map<Integer, String> colorSlots;
    private Inventory inventory;

    public FraksiColorGuiHolder(UUID owner, int fraksiId, Map<Integer, String> colorSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.colorSlots = colorSlots;
    }

    public UUID owner() { return owner; }
    public int fraksiId() { return fraksiId; }
    public String colorAt(int slot) { return colorSlots.get(slot); }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
