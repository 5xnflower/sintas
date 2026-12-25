package id.sintas.core.bounty;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder khusus GUI Klaim Reward Bounty (berhalaman).
 */
public final class ClaimGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final int page;
    private final int totalPages;
    private final Map<Integer, BountyReward> slotRewards;
    private Inventory inventory;

    public ClaimGuiHolder(UUID owner, int page, int totalPages, Map<Integer, BountyReward> slotRewards) {
        this.owner = owner;
        this.page = page;
        this.totalPages = totalPages;
        this.slotRewards = slotRewards;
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

    public BountyReward rewardAt(int slot) {
        return slotRewards.get(slot);
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
