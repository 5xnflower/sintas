package id.sintas.core.bounty;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI Penebusan Bounty.
 */
public final class RedeemGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int partialAmount;
    private Inventory inventory;

    public RedeemGuiHolder(UUID owner, int partialAmount) {
        this.owner = owner;
        this.partialAmount = partialAmount;
    }

    public UUID owner() {
        return owner;
    }

    public int partialAmount() {
        return partialAmount;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
