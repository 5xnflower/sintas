package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder khusus GUI undang member Fraksi.
 */
public final class FraksiInviteGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int fraksiId;
    private final Map<Integer, UUID> targetSlots;
    private Inventory inventory;

    public FraksiInviteGuiHolder(UUID owner, int fraksiId, Map<Integer, UUID> targetSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.targetSlots = targetSlots;
    }

    public UUID owner() {
        return owner;
    }

    public int fraksiId() {
        return fraksiId;
    }

    public UUID targetAt(int slot) {
        return targetSlots.get(slot);
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
