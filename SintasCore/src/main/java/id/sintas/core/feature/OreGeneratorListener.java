package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import org.bukkit.Material;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFormEvent;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * KONSEP 7: Lava &amp; Water Generator memiliki peluang langka memunculkan ore
 * (termasuk Gold Ore) saat Cobblestone atau Stone terbentuk.
 */
public final class OreGeneratorListener implements Listener {

    private final SintasCore plugin;

    public OreGeneratorListener(SintasCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBlockForm(BlockFormEvent event) {
        Settings s = plugin.settings();
        if (!s.oreGeneratorEnabled() || s.oreGeneratorChances().isEmpty()) {
            return;
        }
        Material formed = event.getNewState().getType();
        boolean matches = (formed == Material.COBBLESTONE && s.oreGeneratorCobblestone())
                || (formed == Material.STONE && s.oreGeneratorStone());
        if (!matches) {
            return;
        }

        double roll = ThreadLocalRandom.current().nextDouble(100.0);
        double cumulative = 0.0;
        for (Map.Entry<Material, Double> entry : s.oreGeneratorChances().entrySet()) {
            cumulative += entry.getValue();
            if (roll < cumulative) {
                event.getNewState().setType(entry.getKey());
                return;
            }
        }
    }
}
