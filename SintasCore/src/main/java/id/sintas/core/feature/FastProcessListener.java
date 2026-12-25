package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BrewingStartEvent;
import org.bukkit.event.inventory.FurnaceBurnEvent;
import org.bukkit.event.inventory.FurnaceStartSmeltEvent;

/**
 * KONSEP 6: Fast Smelt (0,3 detik/item dengan konsumsi fuel proporsional normal)
 * dan Fast Brew (0,5 detik/proses di Brewing Stand).
 */
public final class FastProcessListener implements Listener {

    private final SintasCore plugin;

    public FastProcessListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onFurnaceStartSmelt(FurnaceStartSmeltEvent event) {
        Settings s = plugin.settings();
        if (!s.fastSmeltEnabled()) {
            return;
        }
        // Pastikan hasil resep terlarang (mis. Gold Ingot) tidak dipercepat/disentuh.
        if (s.recipeBlockEnabled()
                && s.blockedRecipeResults().contains(event.getRecipe().getResult().getType())) {
            return;
        }
        int cookTicks = Math.max(1, (int) Math.round(s.fastSmeltSeconds() * 20.0));
        event.setTotalCookTime(cookTicks);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFurnaceBurn(FurnaceBurnEvent event) {
        Settings s = plugin.settings();
        if (!s.fastSmeltEnabled() || !s.fastSmeltScaleFuel()) {
            return;
        }
        Material blockType = event.getBlock().getType();
        double vanillaBase = (blockType == Material.BLAST_FURNACE || blockType == Material.SMOKER)
                ? 100.0
                : 200.0;
        int cookTicks = Math.max(1, (int) Math.round(s.fastSmeltSeconds() * 20.0));
        int scaledBurn = Math.max(1, (int) Math.round(event.getBurnTime() * (cookTicks / vanillaBase)));
        event.setBurnTime(scaledBurn);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBrewingStart(BrewingStartEvent event) {
        Settings s = plugin.settings();
        if (!s.fastBrewEnabled()) {
            return;
        }
        int brewTicks = Math.max(1, (int) Math.round(s.fastBrewSeconds() * 20.0));
        event.setRecipeBrewTime(brewTicks);
        event.setBrewingTime(brewTicks);
    }
}
