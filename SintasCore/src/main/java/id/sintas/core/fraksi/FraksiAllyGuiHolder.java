package id.sintas.core.fraksi;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * InventoryHolder for the Faction Allies &amp; Ally Request GUIs.
 */
public final class FraksiAllyGuiHolder implements InventoryHolder {

    public enum Mode {
        MAIN,
        SEND
    }

    private final UUID owner;
    private final int fraksiId;
    private final Mode mode;
    private final Map<Integer, Integer> allySlots;
    private final Map<Integer, Integer> requestSlots;
    private final Map<Integer, Integer> targetSlots;
    private Inventory inventory;

    public FraksiAllyGuiHolder(UUID owner, int fraksiId, Mode mode,
                               Map<Integer, Integer> allySlots,
                               Map<Integer, Integer> requestSlots,
                               Map<Integer, Integer> targetSlots) {
        this.owner = owner;
        this.fraksiId = fraksiId;
        this.mode = mode;
        this.allySlots = allySlots;
        this.requestSlots = requestSlots;
        this.targetSlots = targetSlots;
    }

    public UUID owner() { return owner; }
    public int fraksiId() { return fraksiId; }
    public Mode mode() { return mode; }
    public Integer allyAt(int slot) { return allySlots.get(slot); }
    public Integer requestAt(int slot) { return requestSlots.get(slot); }
    public Integer targetAt(int slot) { return targetSlots.get(slot); }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
