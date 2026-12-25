package id.sintas.core.skill;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

public final class SkillGuiHolder implements InventoryHolder {

    public enum Screen {
        PLAYTIME,
        BOUNTY
    }

    private final UUID owner;
    private final Screen screen;
    private Inventory inventory;

    public SkillGuiHolder(UUID owner, Screen screen) {
        this.owner = owner;
        this.screen = screen;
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

    public Screen screen() {
        return screen;
    }
}
