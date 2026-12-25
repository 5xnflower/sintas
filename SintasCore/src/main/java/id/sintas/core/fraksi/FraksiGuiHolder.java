package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder for the main /faction GUI.
 */
public final class FraksiGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int fraksiId;
    private final Map<Integer, UUID> memberSlots;
    private final Map<Integer, String> actionSlots;
    private Inventory inventory;

    public FraksiGuiHolder(UUID owner, int fraksiId,
                           Map<Integer, UUID> memberSlots,
                           Map<Integer, String> actionSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.memberSlots = memberSlots;
        this.actionSlots = actionSlots;
    }

    public UUID owner() {
        return owner;
    }

    public int fraksiId() {
        return fraksiId;
    }

    public UUID memberAt(int slot) {
        return memberSlots.get(slot);
    }

    public String actionAt(int slot) {
        return actionSlots.get(slot);
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
