package id.sintas.core.redeem;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI /redeem Code.
 */
public final class RedeemCodeGuiHolder implements InventoryHolder {

    private final UUID owner;
    private Inventory inventory;

    public RedeemCodeGuiHolder(UUID owner) {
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
