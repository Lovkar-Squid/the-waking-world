package me.lovkar.wakingworld.compat;

import me.lovkar.wakingworld.WakingConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * The one question everything in this mod that changes the world on its own asks first: may it
 * happen here?
 *
 * <p>Three kinds of ground say no. A colony's land ({@link Colonies}), as it always has. The ground
 * round the world spawn, {@code spawnShelterRadius} blocks of it in the overworld - the walk every
 * new player takes first, and on a server the town most of them live in. And the zone of Lovkar Hub,
 * a server's walled spawn town, when that mod is installed ({@link HubZone}); it is colony land as far
 * as this mod is concerned, so it gets the colony buffer round it.</p>
 *
 * <p>The spawn and the hub are "the shelter": {@link #sheltered} asks only those two, which is pure
 * arithmetic, and is what the rules a colony does not have yet ask - a tornado turning away, a bomb
 * thrown short, lava kept from running in, a Blood Moon mob kept from hunting inside. The
 * {@code keepOff}/{@code claimed} doors have the same contracts as the ones on {@link Colonies} and
 * ask the shelter first, because it is the cheap part: a crater asks for every block it eats.</p>
 *
 * <p>Nothing here reflects, locks, allocates or logs. The world spawn is read live on every call
 * (a command can move it), the hub's box is a snapshot {@link HubZone} keeps fresh on its own.</p>
 */
public final class Sanctuary {
    private Sanctuary() {
    }

    // ---- the shelter: the world spawn and the Lovkar Hub zone ------------------------------

    /**
     * True when (x, z) is in the shelter, reaching {@code margin} blocks further out (a negative
     * margin shrinks it). Colonies are not asked.
     */
    public static boolean sheltered(ServerLevel level, int x, int z, int margin) {
        return inSpawn(level, x, z, margin) || HubZone.in(level, x, z, WakingConfig.colonyBuffer() + margin);
    }

    public static boolean sheltered(ServerLevel level, BlockPos p, int margin) {
        return sheltered(level, p.getX(), p.getZ(), margin);
    }

    /** Within {@code spawnShelterRadius} (plus the margin) of the world spawn, in the overworld. */
    public static boolean inSpawn(ServerLevel level, int x, int z, int margin) {
        int radius = WakingConfig.spawnShelterRadius();
        if (radius <= 0 || level.dimension() != Level.OVERWORLD) return false;
        BlockPos spawn = level.getSharedSpawnPos();
        return inCircle((long) x - spawn.getX(), (long) z - spawn.getZ(), radius, margin);
    }

    // ---- the colony-shaped doors: the shelter, then the colonies ---------------------------

    /** {@link Colonies#keepOff(ServerLevel, BlockPos)}, and the shelter. */
    public static boolean keepOff(ServerLevel level, BlockPos p) {
        return sheltered(level, p, 0) || Colonies.keepOff(level, p);
    }

    /** {@link Colonies#keepOff(ServerLevel, BlockPos, int)}, and the shelter grown by the same margin. */
    public static boolean keepOff(ServerLevel level, BlockPos p, int margin) {
        return sheltered(level, p, Math.max(0, margin)) || Colonies.keepOff(level, p, margin);
    }

    /** {@link Colonies#keepOffLoading}, and the shelter grown by the same margin. The shelter loads nothing. */
    public static boolean keepOffLoading(ServerLevel level, BlockPos p, int margin) {
        return sheltered(level, p, Math.max(0, margin)) || Colonies.keepOffLoading(level, p, margin);
    }

    /** {@link Colonies#claimed}: the ground itself, no buffer - the spawn circle and the hub's own box. */
    public static boolean claimed(ServerLevel level, BlockPos p) {
        return inSpawn(level, p.getX(), p.getZ(), 0) || HubZone.in(level, p.getX(), p.getZ(), 0) || Colonies.claimed(level, p);
    }

    // ---- the arithmetic (pure, for the headless checks) ------------------------------------

    /** Strictly inside a circle of {@code radius + margin}; a radius of 0 or less is off whatever the margin. */
    public static boolean inCircle(long dx, long dz, int radius, int margin) {
        if (radius <= 0) return false;
        long r = (long) radius + margin;
        if (r <= 0) return false;
        return dx * dx + dz * dz < r * r;
    }

    /** Inside a box (edges included) grown by {@code inflate} on every side (a negative one shrinks it). */
    public static boolean inBox(int x, int z, int minX, int minZ, int maxX, int maxZ, int inflate) {
        return x >= minX - inflate && x <= maxX + inflate && z >= minZ - inflate && z <= maxZ + inflate;
    }

    /**
     * A unit direction (x, z) pointing from the nearest part of the shelter towards (x, z), or null
     * when there is no shelter here. For things that move and must turn away from it: the tornado,
     * and what it throws.
     */
    public static double[] awayFrom(ServerLevel level, double x, double z) {
        double best = Double.MAX_VALUE, ax = 0, az = 0;
        int radius = WakingConfig.spawnShelterRadius();
        if (radius > 0 && level.dimension() == Level.OVERWORLD) {
            BlockPos s = level.getSharedSpawnPos();
            double dx = x - (s.getX() + 0.5), dz = z - (s.getZ() + 0.5);
            double d = Math.sqrt(dx * dx + dz * dz) - radius;
            best = d;
            ax = dx;
            az = dz;
        }
        int[] box = HubZone.box(level);
        if (box != null) {
            double nx = Math.max(box[0], Math.min(box[2] + 1, x));
            double nz = Math.max(box[1], Math.min(box[3] + 1, z));
            double dx = x - nx, dz = z - nz;
            if (dx == 0 && dz == 0) {                          // inside the box: out through the nearest side
                double cx = (box[0] + box[2] + 1) / 2.0, cz = (box[1] + box[3] + 1) / 2.0;
                dx = x - cx;
                dz = z - cz;
            }
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < best) {
                best = d;
                ax = dx;
                az = dz;
            }
        }
        if (best == Double.MAX_VALUE) return null;
        double len = Math.sqrt(ax * ax + az * az);
        if (len < 1.0E-6) return new double[]{1, 0};
        return new double[]{ax / len, az / len};
    }
}
