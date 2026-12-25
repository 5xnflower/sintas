package id.sintas.core.wallet;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI /wallet.
 */
public final class WalletHolder implements InventoryHolder {

    private final UUID owner;
    private final int allowedSlots;
    private Inventory inventory;

    public WalletHolder(UUID owner, int allowedSlots) {
        this.owner = owner;
        this.allowedSlots = allowedSlots;
    }

    public UUID owner() {
        return owner;
    }

    public int allowedSlots() {
        return allowedSlots;
    }

    public int allowedMaxGold() {
        return allowedSlots * 64;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
