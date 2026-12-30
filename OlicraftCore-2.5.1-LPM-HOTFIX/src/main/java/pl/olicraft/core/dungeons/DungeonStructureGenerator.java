package pl.olicraft.core.dungeons;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.ThreadLocalRandom;

/** Builds a fixed, themed dungeon layout with a spawn hall, corridors, combat rooms and a boss hall. */
public final class DungeonStructureGenerator {
    public record BuildResult(Location entrance, Location bossRoom, Location chestOne, Location chestTwo, Location roomChestOne, Location roomChestTwo) { }

    private final JavaPlugin plugin;
    public DungeonStructureGenerator(JavaPlugin plugin) { this.plugin = plugin; }

    public BuildResult build(Location origin, String tier) {
        World world = origin.getWorld();
        if (world == null) throw new IllegalArgumentException("Brak swiata.");
        int x = origin.getBlockX(), y = origin.getBlockY(), z = origin.getBlockZ();
        // Clear only the planned footprint; the generator never edits beyond this rectangle.
        clear(world, x - 16, y, z - 16, x + 80, y + 15, z + 16);

        // Themed foundation and a monumental entrance.
        floor(world, x - 13, y, z - 8, x + 80, z + 8, Material.POLISHED_BLACKSTONE_BRICKS);
        room(world, x, y, z, 15, 9, 15, Material.POLISHED_BLACKSTONE_BRICKS, Material.POLISHED_BASALT);
        decorateRoom(world, x, y, z, 15, 9, 15);
        doorway(world, x + 15, y, z);
        arch(world, x, y, z - 8, 5, Material.GILDED_BLACKSTONE);
        arch(world, x, y, z + 8, 5, Material.GILDED_BLACKSTONE);
        pillars(world, x - 6, y, z, x + 6, y, 4);
        set(world, x, y + 1, z, Material.RESPAWN_ANCHOR);
        set(world, x, y + 2, z, Material.AMETHYST_CLUSTER);

        // Three compact encounter chambers connected by a decorated corridor.
        corridor(world, x + 8, y, z, x + 17, Material.DEEPSLATE_TILES);
        chamber(world, x + 25, y, z, 8, 7, 7, 0);
        doorway(world, x + 17, y, z);
        doorway(world, x + 33, y, z);
        corridor(world, x + 29, y, z, x + 37, Material.CRACKED_DEEPSLATE_BRICKS);
        chamber(world, x + 45, y, z, 8, 7, 7, 1);
        doorway(world, x + 37, y, z);
        doorway(world, x + 53, y, z);
        corridor(world, x + 49, y, z, x + 57, Material.POLISHED_BLACKSTONE_BRICKS);

        // Sequential progression gates: clear room one to reach room two, then
        // clear room two to enter the boss hall.
        for (int dy = 1; dy <= 3; dy++) for (int dz = -1; dz <= 1; dz++) {
            set(world, x + 37, y + dy, z + dz, Material.IRON_BARS);
            set(world, x + 52, y + dy, z + dz, Material.IRON_BARS);
        }

        // Each combat chamber has a reward chest, locked by DungeonRunManager until cleared.
        set(world, x + 25, y + 1, z - 4, Material.CHEST);
        set(world, x + 45, y + 1, z - 4, Material.CHEST);

        // Grand boss chamber: taller, wider, with a raised dais and two chest plinths.
        room(world, x + 65, y, z, 13, 13, 13, Material.POLISHED_BLACKSTONE_BRICKS, Material.CHISELED_POLISHED_BLACKSTONE);
        doorway(world, x + 52, y, z);
        // Reinstall the second gate after the boss-room wall/doorway has been built.
        for (int dy = 1; dy <= 3; dy++) for (int dz = -1; dz <= 1; dz++)
            set(world, x + 52, y + dy, z + dz, Material.IRON_BARS);
        decorateRoom(world, x + 65, y, z, 13, 13, 13);
        pillars(world, x + 54, y, z, x + 76, y, 6);
        floor(world, x + 60, y + 1, z - 3, x + 70, z + 3, Material.POLISHED_DEEPSLATE);
        floor(world, x + 61, y + 2, z - 2, x + 69, z + 2, Material.GILDED_BLACKSTONE);
        set(world, x + 65, y + 3, z, Material.CRYING_OBSIDIAN);
        set(world, x + 65, y + 4, z, Material.SOUL_LANTERN);
        set(world, x + 61, y + 1, z - 5, Material.COPPER_BLOCK);
        set(world, x + 69, y + 1, z - 5, Material.COPPER_BLOCK);
        set(world, x + 61, y + 2, z - 5, Material.COPPER_CHEST);
        set(world, x + 69, y + 2, z - 5, Material.COPPER_CHEST);
        // Accent blocks and lighting make the rooms feel distinct, not like a plain brick box.
        for (int dx = -5; dx <= 5; dx += 5) for (int dz = -5; dz <= 5; dz += 5) {
            set(world, x + 65 + dx, y + 10, z + dz, Material.AMETHYST_BLOCK);
            set(world, x + 65 + dx, y + 11, z + dz, Material.CHAIN);
        }
        set(world, x + 59, y + 5, z, Material.SOUL_LANTERN);
        set(world, x + 71, y + 5, z, Material.SOUL_LANTERN);
        // S+ gets a visibly grander Nether-forged crown and a netherite/gilded floor motif.
        if (tier.equalsIgnoreCase("S+")) {
            for (int dx : new int[]{-10,-5,0,5,10}) {
                set(world, x + 65 + dx, y + 1, z - 10, Material.NETHERITE_BLOCK);
                set(world, x + 65 + dx, y + 1, z + 10, Material.NETHERITE_BLOCK);
                for (int dy = 1; dy <= 10; dy++) {
                    set(world, x + 65 + dx, y + dy, z - 10, dy % 2 == 0 ? Material.GILDED_BLACKSTONE : Material.CRYING_OBSIDIAN);
                    set(world, x + 65 + dx, y + dy, z + 10, dy % 2 == 0 ? Material.GILDED_BLACKSTONE : Material.CRYING_OBSIDIAN);
                }
            }
            for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                if (Math.abs(dx) == Math.abs(dz)) set(world, x + 65 + dx, y + 1, z + dz, Material.GILDED_BLACKSTONE);
            }
            set(world, x + 65, y + 12, z, Material.RESPAWN_ANCHOR);
            set(world, x + 65, y + 13, z, Material.SHROOMLIGHT);
        }
        return new BuildResult(new Location(world, x + 0.5, y + 1, z + 0.5),
                new Location(world, x + 65.5, y + 1, z + 0.5),
                new Location(world, x + 61.5, y + 2, z - 4.5),
                new Location(world, x + 69.5, y + 2, z - 4.5),
                new Location(world, x + 25.5, y + 1, z - 3.5),
                new Location(world, x + 45.5, y + 1, z - 3.5));
    }


    private void doorway(World w, int x, int y, int z) {
        for (int dz=-1; dz<=1; dz++) for (int dy=1; dy<=3; dy++) set(w,x,y+dy,z+dz,Material.AIR);
    }

    private void chamber(World w, int cx, int y, int cz, int rx, int height, int rz, int style) {
        Material floor = style == 0 ? Material.POLISHED_DEEPSLATE : Material.BLACKSTONE;
        Material wall = style == 0 ? Material.DEEPSLATE_BRICKS : Material.POLISHED_BLACKSTONE;
        room(w, cx, y, cz, rx, height, rz, floor, wall);
        decorateRoom(w, cx, y, cz, rx, height, rz);
        for (int dx = -rx + 2; dx <= rx - 2; dx += 4) {
            set(w, cx + dx, y + 1, cz - rz + 1, style == 0 ? Material.AMETHYST_BLOCK : Material.COPPER_BLOCK);
            set(w, cx + dx, y + 1, cz + rz - 1, Material.SOUL_LANTERN);
        }
    }

    private void corridor(World w, int startX, int y, int z, int endX, Material floor) {
        for (int x = startX; x <= endX; x++) {
            for (int dz = -2; dz <= 2; dz++) {
                set(w, x, y, z + dz, floor);
                set(w, x, y + 1, z + dz, Material.AIR);
                set(w, x, y + 2, z + dz, Material.AIR);
            }
            set(w, x, y + 3, z - 2, Material.POLISHED_BLACKSTONE_BRICKS);
            set(w, x, y + 3, z + 2, Material.POLISHED_BLACKSTONE_BRICKS);
        }
        for (int x = startX + 2; x < endX; x += 4) {
            set(w, x, y + 3, z, Material.CHAIN);
            set(w, x, y + 2, z, Material.SOUL_LANTERN);
        }
    }

    private void room(World w, int cx, int y, int cz, int rx, int height, int rz, Material floor, Material wall) {
        for (int x = cx - rx; x <= cx + rx; x++) for (int z = cz - rz; z <= cz + rz; z++) {
            set(w, x, y, z, floor);
            for (int dy = 1; dy <= height; dy++) {
                boolean edge = x == cx - rx || x == cx + rx || z == cz - rz || z == cz + rz;
                set(w, x, y + dy, z, edge ? wall : Material.AIR);
            }
            if ((x + z) % 4 == 0) set(w, x, y + height + 1, z, Material.POLISHED_BLACKSTONE_BRICKS);
        }
        for (int x = cx - rx; x <= cx + rx; x++) for (int z = cz - rz; z <= cz + rz; z++)
            set(w, x, y + height + 1, z, Material.POLISHED_BLACKSTONE_BRICKS);
    }

    private void decorateRoom(World w, int cx, int y, int cz, int rx, int height, int rz) {
        Material[] accents = {Material.GILDED_BLACKSTONE, Material.CHISELED_POLISHED_BLACKSTONE,
                Material.POLISHED_BASALT, Material.CRYING_OBSIDIAN, Material.AMETHYST_BLOCK};
        for (int x : new int[]{cx - rx, cx + rx}) for (int z = cz - rz + 2; z <= cz + rz - 2; z += 4) {
            set(w, x, y + 2, z, accents[ThreadLocalRandom.current().nextInt(accents.length)]);
            set(w, x, y + 3, z, Material.SOUL_LANTERN);
        }
        for (int z : new int[]{cz - rz, cz + rz}) for (int x = cx - rx + 2; x <= cx + rx - 2; x += 4) {
            set(w, x, y + 2, z, Material.COPPER_BLOCK);
            set(w, x, y + 3, z, Material.CHAIN);
        }
    }

    private void pillars(World w, int x1, int y, int z, int x2, int ignoredY, int height) {
        for (int x : new int[]{x1, x2}) for (int dz : new int[]{-5, 5}) {
            for (int dy = 1; dy <= height; dy++) set(w, x, y + dy, z + dz, dy % 3 == 0 ? Material.GILDED_BLACKSTONE : Material.POLISHED_BASALT);
            set(w, x, y + height + 1, z + dz, Material.SOUL_LANTERN);
        }
    }

    private void arch(World w, int cx, int y, int z, int half, Material material) {
        for (int dx = -half; dx <= half; dx++) {
            set(w, cx + dx, y + 1, z, material);
            set(w, cx + dx, y + 5, z, material);
        }
        for (int dy = 1; dy <= 5; dy++) {
            set(w, cx - half, y + dy, z, material);
            set(w, cx + half, y + dy, z, material);
        }
    }

    private void floor(World w, int x1, int y, int z1, int x2, int z2, Material material) {
        for (int x = Math.min(x1, x2); x <= Math.max(x1, x2); x++)
            for (int z = Math.min(z1, z2); z <= Math.max(z1, z2); z++) set(w, x, y, z, material);
    }
    private void clear(World w, int x1, int y1, int z1, int x2, int y2, int z2) {
        for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) set(w, x, y, z, Material.AIR);
    }
    private void set(World w, int x, int y, int z, Material m) { Block b = w.getBlockAt(x, y, z); if (b.getType() != m) b.setType(m, false); }
}
