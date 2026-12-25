package id.sintas.core.perk;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public final class ExtraEnderchestHolder implements InventoryHolder {

    private final UUID owner;
    private final boolean includesVanilla;
    private final int extraOffset;
    private final int allowedExtraSlots;
    private Inventory inventory;

    public ExtraEnderchestHolder(UUID owner, boolean includesVanilla, int extraOffset, int allowedExtraSlots) {
        this.owner = owner;
        this.includesVanilla = includesVanilla;
        this.extraOffset = extraOffset;
        this.allowedExtraSlots = allowedExtraSlots;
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

    public boolean includesVanilla() {
        return includesVanilla;
    }

    public int extraOffset() {
        return extraOffset;
    }

    public int allowedExtraSlots() {
        return allowedExtraSlots;
    }
}
