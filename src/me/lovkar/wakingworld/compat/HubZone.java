package me.lovkar.wakingworld.compat;

import java.lang.reflect.Method;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.fml.ModList;

/**
 * The protected zone of Lovkar Hub, a server-only mod that makes a server's spawn into a walled town
 * (modid {@code lovkar_hub}). When it is installed its zone is sheltered by {@link Sanctuary} exactly
 * like the ground round the world spawn.
 *
 * <p>The mod does not depend on Lovkar Hub, and nothing here names one of its types: its config
 * class is looked up by name and asked through reflection, as {@code HubConfig.layout()} and the
 * {@code dimension()} and {@code zone()} of what that returns. The zone is read as a whole box, not
 * asked one position at a time, so that a margin can be put round it and so that the question costs
 * four comparisons: a crater asks it for every block. The box is read when the server starts and
 * looked at again every five seconds; Lovkar Hub's {@code /hub reload} makes a new layout, and the
 * new box is read then.</p>
 *
 * <p>When it is not installed nothing happens and nothing is logged. When it is but cannot be read
 * (a version this class does not fit), one warning is logged and from then on its zone is sheltered
 * by nothing more than the spawn shelter round the world spawn.</p>
 */
public final class HubZone {
    private HubZone() {
    }

    public static final String MODID = "lovkar_hub";
    private static final String CONFIG = "me.lovkar.hub.HubConfig";
    /** Server ticks between two looks at the hub's layout. */
    private static final int POLL_TICKS = 100;

    /** The box as last read; {@code source} is the layout it came from, so a new one is noticed. */
    private record Snap(ResourceKey<Level> dim, int minX, int minZ, int maxX, int maxZ, Object source) {
    }

    private static volatile Snap snap;
    private static volatile boolean tried;
    private static volatile boolean failed;
    private static volatile Boolean present;
    private static Method layout, dimension, zone;

    /** Lovkar Hub is installed. Asked of the mod list once; outside a running game the answer is no. */
    public static boolean present() {
        Boolean p = present;
        if (p == null) {
            boolean found;
            try {
                found = ModList.get() != null && ModList.get().isLoaded(MODID);
            } catch (Throwable t) {
                found = false;
            }
            present = p = found;
        }
        return p;
    }

    /** It is installed, but its zone could not be read, and is not sheltered for the rest of this run. */
    public static boolean failed() {
        return failed;
    }

    /**
     * True when (x, z) is inside the hub's zone grown by {@code inflate} blocks on every side, in the
     * zone's own dimension. The zone runs from bedrock to the build limit, so the height is not asked.
     */
    public static boolean in(ServerLevel level, int x, int z, int inflate) {
        Snap s = snap;
        if (s == null) {
            if (tried) return false;
            s = first();
            if (s == null) return false;
        }
        if (!s.dim.equals(level.dimension())) return false;
        return Sanctuary.inBox(x, z, s.minX, s.minZ, s.maxX, s.maxZ, inflate);
    }

    /** {minX, minZ, maxX, maxZ} of the zone as last read, or null. For the probe and the command. */
    public static int[] box() {
        Snap s = snap;
        if (s == null && !tried) s = first();
        return s == null ? null : new int[]{s.minX, s.minZ, s.maxX, s.maxZ};
    }

    /** The same, only when the zone is in this level. */
    public static int[] box(ServerLevel level) {
        Snap s = snap;
        if (s == null && !tried) s = first();
        if (s == null || !s.dim.equals(level.dimension())) return null;
        return new int[]{s.minX, s.minZ, s.maxX, s.maxZ};
    }

    /** The dimension of the zone as last read, or null. For the command. */
    public static ResourceKey<Level> dimension() {
        Snap s = snap;
        return s == null ? null : s.dim;
    }

    // ---- reading it ------------------------------------------------------------------------

    /** The first question of a run, before the server-start read got to it. */
    private static synchronized Snap first() {
        if (!tried) refresh();
        return snap;
    }

    /** Reads the layout again if it is a new one (or the first). Never throws; a failure is said once. */
    public static synchronized void refresh() {
        tried = true;
        if (failed || !present()) {
            snap = null;
            return;
        }
        try {
            if (layout == null) {
                Class<?> config = find(CONFIG);
                layout = config.getMethod("layout");
            }
            Object l = layout.invoke(null);
            if (l == null) {
                throw new IllegalStateException("HubConfig.layout() returned nothing");
            }
            Snap old = snap;
            if (old != null && old.source == l) return;     // the same layout: nothing to read
            if (dimension == null || !dimension.getDeclaringClass().isInstance(l)) {
                dimension = l.getClass().getMethod("dimension");
                zone = l.getClass().getMethod("zone");
            }
            @SuppressWarnings("unchecked")
            ResourceKey<Level> dim = (ResourceKey<Level>) dimension.invoke(l);
            BoundingBox box = (BoundingBox) zone.invoke(l);
            if (dim == null || box == null) throw new IllegalStateException("the layout has no dimension or no zone");
            Snap now = new Snap(dim, box.minX(), box.minZ(), box.maxX(), box.maxZ(), l);
            snap = now;
            if (old == null || old.minX != now.minX || old.minZ != now.minZ || old.maxX != now.maxX
                    || old.maxZ != now.maxZ || !old.dim.equals(now.dim)) {
                WakingWorld.LOGGER.info("lovkar_hub: sheltering its zone x {}..{} z {}..{} in {}",
                        now.minX, now.maxX, now.minZ, now.maxZ, now.dim.location());
            }
        } catch (Throwable t) {
            Throwable why = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
            WakingWorld.LOGGER.warn("lovkar_hub: cannot read its zone ({}) - it is not sheltered beyond the spawn shelter",
                    why.getClass().getSimpleName() + (why.getMessage() == null ? "" : ": " + why.getMessage()));
            failed = true;
            snap = null;
        }
    }

    private static Class<?> find(String name) throws ClassNotFoundException {
        try {
            return Class.forName(name, true, HubZone.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            ClassLoader context = Thread.currentThread().getContextClassLoader();
            if (context == null) throw e;
            return Class.forName(name, true, context);
        }
    }

    /** Forget the box: the server has stopped, and the next one reads it afresh. */
    public static synchronized void forget() {
        snap = null;
        tried = false;
    }

    // ---- the events (registered in WakingWorld) --------------------------------------------

    public static void onServerAboutToStart(net.neoforged.neoforge.event.server.ServerAboutToStartEvent event) {
        refresh();
    }

    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % POLL_TICKS != 0) return;
        if (failed || !present()) return;
        refresh();
    }

    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        forget();
    }
}
