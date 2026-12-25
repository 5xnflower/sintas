package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder for the Top Bounty Factions leaderboard GUI.
 */
public final class FraksiTopGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final boolean hasBack;
    private Inventory inventory;

    public FraksiTopGuiHolder(UUID owner, boolean hasBack) {
        this.owner = owner;
        this.hasBack = hasBack;
    }

    public UUID owner() { return owner; }
    public boolean hasBack() { return hasBack; }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
