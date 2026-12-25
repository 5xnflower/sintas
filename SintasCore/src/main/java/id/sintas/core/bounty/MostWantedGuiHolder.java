package id.sintas.core.bounty;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI Most Wanted Leaderboard (berhalaman).
 */
public final class MostWantedGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int page;
    private final int totalPages;
    private Inventory inventory;

    public MostWantedGuiHolder(UUID owner, int page, int totalPages) {
        this.owner = owner;
        this.page = page;
        this.totalPages = totalPages;
    }

    public UUID owner() {
        return owner;
    }

    public int page() {
        return page;
    }

    public int totalPages() {
        return totalPages;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
