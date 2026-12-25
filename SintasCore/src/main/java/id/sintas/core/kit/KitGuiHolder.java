package id.sintas.core.kit;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

public final class KitGuiHolder implements InventoryHolder {

    public enum Screen {
        MAIN,
        FREE,
        DONOR
    }

    private final UUID owner;
    private final Screen screen;
    private final Map<Integer, String> slotToKitId;
    private Inventory inventory;

    public KitGuiHolder(UUID owner, Screen screen, Map<Integer, String> slotToKitId) {
        this.owner = owner;
        this.screen = screen;
        this.slotToKitId = slotToKitId;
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

    public Map<Integer, String> slotToKitId() {
        return slotToKitId;
    }
}
