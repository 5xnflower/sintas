package id.sintas.core.ticket;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * InventoryHolder khusus GUI konfirmasi aktivasi Rank Ticket.
 */
public final class TicketConfirmGuiHolder implements InventoryHolder {

    private final UUID owner;
    private final RankTier rank;
    private final String ticketId;
    private Inventory inventory;

    public TicketConfirmGuiHolder(UUID owner, RankTier rank, String ticketId) {
        this.owner = owner;
        this.rank = rank;
        this.ticketId = ticketId;
    }

    public UUID owner() {
        return owner;
    }

    public RankTier rank() {
        return rank;
    }

    public String ticketId() {
        return ticketId;
    }

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }
}
