package id.sintas.core.waystone;

import org.bukkit.block.Block;

import java.util.Locale;

public record Waystone(
        String id,
        String displayName,
        WaystoneType type,
        String world,
        int x,
        int y,
        int z,
        long createdAt
) {
    public String blockKey() {
        return blockKey(world, x, y, z);
    }

    public static String blockKey(Block block) {
        return blockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public static String blockKey(String world, int x, int y, int z) {
        return world.toLowerCase(Locale.ROOT) + ":" + x + ":" + y + ":" + z;
    }

    public Waystone withType(WaystoneType newType) {
        return new Waystone(id, displayName, newType, world, x, y, z, createdAt);
    }
}
