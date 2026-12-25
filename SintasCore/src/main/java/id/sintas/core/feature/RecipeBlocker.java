package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockCookEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * KONSEP 1 &amp; 6: Gold Ingot tidak bisa dibuat lewat smelting/crafting (Raw Gold, Gold Ore,
 * Gold Nugget, Gold Block), Raw Gold Block tidak bisa di-craft, dan TNT Minecart tidak bisa di-craft.
 *
 * <p>Lapisan utama: hapus resep dari server. Lapisan cadangan: batalkan hasil di event craft/smelt
 * seandainya resep ditambahkan lagi oleh datapack/plugin lain.</p>
 */
public final class RecipeBlocker implements Listener {

    private final SintasCore plugin;

    public RecipeBlocker(SintasCore plugin) {
        this.plugin = plugin;
    }

    /** Hapus semua resep yang hasilnya ada di daftar blokir. */
    public void apply() {
        Settings s = plugin.settings();
        if (!s.recipeBlockEnabled() || s.blockedRecipeResults().isEmpty()) {
            return;
        }

        List<NamespacedKey> toRemove = new ArrayList<>();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            Recipe recipe = it.next();
            if (recipe instanceof Keyed keyed && isBlocked(recipe.getResult())) {
                toRemove.add(keyed.getKey());
            }
        }

        int removed = 0;
        for (NamespacedKey key : toRemove) {
            if (Bukkit.removeRecipe(key, false)) {
                removed++;
            }
        }
        if (removed > 0) {
            // Kirim ulang daftar resep ke pemain online sekali saja.
            Bukkit.updateRecipes();
        }
        plugin.getLogger().info("Menghapus " + removed + " resep terlarang: " + toRemove);
    }

    private boolean isBlocked(ItemStack result) {
        Settings s = plugin.settings();
        return s.recipeBlockEnabled()
                && result != null
                && s.blockedRecipeResults().contains(result.getType());
    }

    // /minecraft:reload memuat ulang resep vanilla -> hapus lagi.
    @EventHandler
    public void onResourcesReload(ServerResourcesReloadedEvent event) {
        apply();
    }

    // Cadangan: crafting table & inventory crafting.
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (isBlocked(event.getInventory().getResult())) {
            event.getInventory().setResult(null);
        }
    }

    // Cadangan: block Crafter (redstone).
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (isBlocked(event.getResult())) {
            event.setCancelled(true);
        }
    }

    // Cadangan: furnace, blast furnace, smoker, campfire.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCook(BlockCookEvent event) {
        if (isBlocked(event.getResult())) {
            event.setCancelled(true);
        }
    }
}
