package id.sintas.core.bounty;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI utama /bounty (Bounty, PvP Status, Stat Perks, Top Wanted).
 */
public final class BountyGuiHolder implements InventoryHolder {

    private final UUID owner;
    private Inventory inventory;

    public BountyGuiHolder(UUID owner) {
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
