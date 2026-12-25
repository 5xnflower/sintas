package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI NPC pembuatan Fraksi.
 */
public final class FraksiNpcGuiHolder implements InventoryHolder {

    private final UUID owner;
    private Inventory inventory;

    public FraksiNpcGuiHolder(UUID owner) {
        this.owner = owner;
    }

    public UUID owner() {
        return owner;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
