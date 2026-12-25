package id.sintas.core.display;

import id.sintas.core.SintasCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.reflect.Array;
import java.lang.reflect.Method;

/**
 * Mengecek apakah pemain berada di Safe Zone (region WorldGuard dengan flag PVP = DENY)
 * menggunakan refleksi ter-cache agar tanpa dependensi compile-time.
 */
public final class SafeZoneResolver {

    private Object regionContainer;
    private Method createQuery;
    private Method adaptLocation;
    private Method testState;
    private Object pvpFlagArray;

    public SafeZoneResolver(SintasCore plugin) {
        if (!Bukkit.getPluginManager().isPluginEnabled("WorldGuard")) {
            return;
        }
        try {
            Class<?> wgClass = Class.forName("com.sk89q.worldguard.WorldGuard");
            Object wg = wgClass.getMethod("getInstance").invoke(null);
            Object platform = wg.getClass().getMethod("getPlatform").invoke(wg);
            regionContainer = platform.getClass().getMethod("getRegionContainer").invoke(platform);
            createQuery = regionContainer.getClass().getMethod("createQuery");

            Class<?> adapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter");
            adaptLocation = adapterClass.getMethod("adapt", Location.class);

            Class<?> flagsClass = Class.forName("com.sk89q.worldguard.protection.flags.Flags");
            Object pvpFlag = flagsClass.getField("PVP").get(null);

            Class<?> stateFlagClass = Class.forName("com.sk89q.worldguard.protection.flags.StateFlag");
            pvpFlagArray = Array.newInstance(stateFlagClass, 1);
            Array.set(pvpFlagArray, 0, pvpFlag);

            Class<?> weLocationClass = Class.forName("com.sk89q.worldedit.util.Location");
            Class<?> associableClass = Class.forName("com.sk89q.worldguard.protection.association.RegionAssociable");
            Class<?> queryClass = Class.forName("com.sk89q.worldguard.protection.regions.RegionQuery");
            testState = queryClass.getMethod("testState", weLocationClass, associableClass, pvpFlagArray.getClass());

            plugin.getLogger().info("Hook WorldGuard Safe Zone aktif untuk Scoreboard.");
        } catch (ReflectiveOperationException | RuntimeException ex) {
            regionContainer = null;
            createQuery = null;
            adaptLocation = null;
            testState = null;
            pvpFlagArray = null;
            plugin.getLogger().warning("Gagal hook WorldGuard Safe Zone: " + ex.getMessage());
        }
    }

    public boolean isInSafeZone(Player player) {
        if (regionContainer == null || createQuery == null || adaptLocation == null || testState == null) {
            return false;
        }
        try {
            Object weLoc = adaptLocation.invoke(null, player.getLocation());
            Object query = createQuery.invoke(regionContainer);
            Object allowed = testState.invoke(query, weLoc, null, pvpFlagArray);
            return Boolean.FALSE.equals(allowed);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }
}
