package id.sintas.core.waystone;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

public final class WaystoneGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final String sourceWaystoneId;
    private final int page;
    private final int totalPages;
    private final Map<Integer, String> slotToWaystoneId;
    private Inventory inventory;

    public WaystoneGuiHolder(UUID owner,
                             String sourceWaystoneId,
                             int page,
                             int totalPages,
                             Map<Integer, String> slotToWaystoneId) {
        this.owner = owner;
        this.sourceWaystoneId = sourceWaystoneId;
        this.page = page;
        this.totalPages = totalPages;
        this.slotToWaystoneId = slotToWaystoneId;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public UUID owner() {
        return owner;
    }

    public String sourceWaystoneId() {
        return sourceWaystoneId;
    }

    public int page() {
        return page;
    }

    public int totalPages() {
        return totalPages;
    }

    public Map<Integer, String> slotToWaystoneId() {
        return slotToWaystoneId;
    }
}
