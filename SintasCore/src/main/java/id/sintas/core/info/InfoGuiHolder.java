package id.sintas.core.info;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public final class InfoGuiHolder implements InventoryHolder {

    public enum Kind {
        RULES,
        DISCORD
    }

    private final UUID owner;
    private final Kind kind;
    private Inventory inventory;

    public InfoGuiHolder(UUID owner, Kind kind) {
        this.owner = owner;
        this.kind = kind;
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

    public Kind kind() {
        return kind;
    }
}
