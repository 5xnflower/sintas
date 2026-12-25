package id.sintas.core.feature;

import id.sintas.core.SintasCore;
import id.sintas.core.config.Settings;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;

import java.util.ArrayList;
import java.util.List;

/**
 * KONSEP 6: Resep custom (Golden Apple, Cobweb, Wind Charge / Breeze Rod, Enderchest, Anvil).
 */
public final class CustomRecipeManager implements Listener {

    private final SintasCore plugin;
    private final NamespacedKey goldenAppleKey;
    private final NamespacedKey cobwebKey;
    private final NamespacedKey breezeRodKey;
    private final NamespacedKey enderChestKey;
    private final NamespacedKey anvilKey;
    private final List<NamespacedKey> allKeys;
    private final List<NamespacedKey> activeKeys = new ArrayList<>();

    public CustomRecipeManager(SintasCore plugin) {
        this.plugin = plugin;
        this.goldenAppleKey = new NamespacedKey(plugin, "custom_golden_apple");
        this.cobwebKey = new NamespacedKey(plugin, "custom_cobweb");
        this.breezeRodKey = new NamespacedKey(plugin, "custom_breeze_rod");
        this.enderChestKey = new NamespacedKey(plugin, "custom_ender_chest");
        this.anvilKey = new NamespacedKey(plugin, "custom_anvil");
        this.allKeys = List.of(goldenAppleKey, cobwebKey, breezeRodKey, enderChestKey, anvilKey);
    }

    /** Mendaftarkan ulang semua resep custom sesuai config.yml. */
    public void apply() {
        for (NamespacedKey key : allKeys) {
            Bukkit.removeRecipe(key, false);
        }
        activeKeys.clear();

        Settings s = plugin.settings();
        if (s.customRecipesEnabled()) {
            // 1. Golden Apple: 8 Gold Nugget mengelilingi 1 Apple.
            if (s.customGoldenAppleEnabled()) {
                if (s.customGoldenAppleReplaceVanilla()) {
                    Bukkit.removeRecipe(NamespacedKey.minecraft("golden_apple"), false);
                }
                ShapedRecipe recipe = new ShapedRecipe(
                        goldenAppleKey,
                        new ItemStack(Material.GOLDEN_APPLE, s.customGoldenAppleAmount())
                );
                recipe.shape("NNN", "NAN", "NNN");
                recipe.setIngredient('N', Material.GOLD_NUGGET);
                recipe.setIngredient('A', Material.APPLE);
                if (Bukkit.addRecipe(recipe, false)) {
                    activeKeys.add(goldenAppleKey);
                }
            }

            // 2. Cobweb: 5 String pola silang (4 pojok dan 1 tengah).
            if (s.customCobwebEnabled()) {
                ShapedRecipe recipe = new ShapedRecipe(
                        cobwebKey,
                        new ItemStack(Material.COBWEB, s.customCobwebAmount())
                );
                recipe.shape("S S", " S ", "S S");
                recipe.setIngredient('S', Material.STRING);
                if (Bukkit.addRecipe(recipe, false)) {
                    activeKeys.add(cobwebKey);
                }
            }

            // 3. Wind Charge / Breeze Rod: 1 Stick di tengah, 1 Iron Nugget di atas dan 1 di bawah.
            if (s.customBreezeRodEnabled()) {
                ShapedRecipe recipe = new ShapedRecipe(
                        breezeRodKey,
                        new ItemStack(s.customBreezeRodResult(), s.customBreezeRodAmount())
                );
                recipe.shape("I", "S", "I");
                recipe.setIngredient('I', Material.IRON_NUGGET);
                recipe.setIngredient('S', Material.STICK);
                if (Bukkit.addRecipe(recipe, false)) {
                    activeKeys.add(breezeRodKey);
                }
            }

            // 4. Enderchest: 8 Obsidian mengelilingi 1 Chest.
            if (s.customEnderChestEnabled()) {
                if (s.customEnderChestReplaceVanilla()) {
                    Bukkit.removeRecipe(NamespacedKey.minecraft("ender_chest"), false);
                }
                ShapedRecipe recipe = new ShapedRecipe(
                        enderChestKey,
                        new ItemStack(Material.ENDER_CHEST, s.customEnderChestAmount())
                );
                recipe.shape("OOO", "OCO", "OOO");
                recipe.setIngredient('O', Material.OBSIDIAN);
                recipe.setIngredient('C', Material.CHEST);
                if (Bukkit.addRecipe(recipe, false)) {
                    activeKeys.add(enderChestKey);
                }
            }

            // 5. Anvil: 3 Iron Ingot dan 3 Iron Nugget (shapeless).
            if (s.customAnvilEnabled()) {
                if (s.customAnvilReplaceVanilla()) {
                    Bukkit.removeRecipe(NamespacedKey.minecraft("anvil"), false);
                }
                ShapelessRecipe recipe = new ShapelessRecipe(
                        anvilKey,
                        new ItemStack(Material.ANVIL, s.customAnvilAmount())
                );
                recipe.addIngredient(3, Material.IRON_INGOT);
                recipe.addIngredient(3, Material.IRON_NUGGET);
                if (Bukkit.addRecipe(recipe, false)) {
                    activeKeys.add(anvilKey);
                }
            }
        }

        Bukkit.updateRecipes();

        List<NamespacedKey> disabledKeys = new ArrayList<>();
        for (NamespacedKey key : allKeys) {
            if (!activeKeys.contains(key)) {
                disabledKeys.add(key);
            }
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!disabledKeys.isEmpty()) {
                player.undiscoverRecipes(disabledKeys);
            }
            if (s.customRecipesDiscoverOnJoin() && !activeKeys.isEmpty()) {
                player.discoverRecipes(activeKeys);
            }
        }

        plugin.getLogger().info("Mendaftarkan " + activeKeys.size() + " resep custom: " + activeKeys);
    }

    // Dijalankan setelah RecipeBlocker saat /minecraft:reload.
    @EventHandler(priority = EventPriority.HIGH)
    public void onResourcesReload(ServerResourcesReloadedEvent event) {
        apply();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (plugin.settings().customRecipesDiscoverOnJoin() && !activeKeys.isEmpty()) {
            event.getPlayer().discoverRecipes(activeKeys);
        }
    }
}
