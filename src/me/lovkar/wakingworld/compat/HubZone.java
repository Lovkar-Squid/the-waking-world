package me.lovkar.wakingworld.compat;

import java.lang.reflect.Method;
import java.util.function.BiPredicate;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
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
 * (a version this class does not fit, or its layout is not there yet), one warning is logged, and its
 * zone is sheltered by nothing more than the spawn shelter round the world spawn until a read works
 * again: it is tried again every five seconds, and a read that works is logged.</p>
 *
 * <p>Its damage rule is asked the same way ({@link #refusesDamage}): the hub's own {@code Protection.blocksDamage}, the pure
 * question its damage listener asks, so that something that moves an entity ahead of any blow (the spear's rift pull) can leave
 * alone whom the zone would keep from harm.</p>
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
    private static volatile boolean warned;
    private static volatile Boolean present;
    private static Method layout, dimension, zone;

    /** Lovkar Hub is installed. Asked of the mod list once; outside a running game the answer is no. */
    public static boolean present() {
        Boolean p = present;
        if (p == null) {
            boolean found;
            try {
                ModList mods = ModList.get();
                if (mods == null) return false;  // too early to know: asked again next time
                found = mods.isLoaded(MODID);
            } catch (Throwable t) {
                found = false;
            }
            present = p = found;
        }
        return p;
    }

    /** It is installed, but the last read of its zone failed; until one works its zone is not sheltered. */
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
        if (!present()) {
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
            failed = false;                                     // a failed read before: old is null, so the box is logged below
            if (old == null || old.minX != now.minX || old.minZ != now.minZ || old.maxX != now.maxX
                    || old.maxZ != now.maxZ || !old.dim.equals(now.dim)) {
                WakingWorld.LOGGER.info("lovkar_hub: sheltering its zone x {}..{} z {}..{} in {}",
                        now.minX, now.maxX, now.minZ, now.maxZ, now.dim.location());
            }
        } catch (Throwable t) {
            Throwable why = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
            if (!warned) {
                warned = true;
                WakingWorld.LOGGER.warn("lovkar_hub: cannot read its zone ({}) - it is not sheltered beyond the spawn shelter until a read works; tried again every five seconds",
                        why.getClass().getSimpleName() + (why.getMessage() == null ? "" : ": " + why.getMessage()));
            }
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

    // ---- its damage rule, asked without a blow ---------------------------------------------

    private static final String HUB = "me.lovkar.hub.LovkarHub";
    private static final String PROTECTION = "me.lovkar.hub.Protection";

    /** Test seam: when set, {@link #refusesDamage} answers this instead of the hub. */
    public static volatile BiPredicate<LivingEntity, DamageSource> refusesForTest;

    private static volatile boolean damageResolved;
    private static volatile boolean damageBroken;
    private static volatile boolean damageWarned;
    private static Method active, blocksDamage;

    /**
     * True when the hub would refuse this damage to {@code victim} - a player in its zone, or one a player in it aims at, and
     * whatever else its own rule names - asked without a blow: {@code Protection.blocksDamage(LivingEntity, DamageSource)}, public
     * and free of side effects, the very question its {@code LivingIncomingDamageEvent} listener asks. Only while the hub is on
     * ({@code LovkarHub.active()}; its protection is not registered otherwise). False when it is not installed, or when it cannot
     * be asked (logged once). Server thread only.
     */
    public static boolean refusesDamage(LivingEntity victim, DamageSource source) {
        BiPredicate<LivingEntity, DamageSource> seam = refusesForTest;
        if (seam != null) return seam.test(victim, source);
        if (!present() || !resolveDamage()) return false;
        try {
            return Boolean.TRUE.equals(active.invoke(null)) && Boolean.TRUE.equals(blocksDamage.invoke(null, victim, source));
        } catch (Throwable t) {
            warnDamage("asking its damage rule", t);
            return false;
        }
    }

    private static synchronized boolean resolveDamage() {
        if (damageResolved) return !damageBroken;
        damageResolved = true;
        try {
            active = find(HUB).getMethod("active");
            blocksDamage = find(PROTECTION).getMethod("blocksDamage", LivingEntity.class, DamageSource.class);
        } catch (Throwable t) {
            damageBroken = true;
            warnDamage("looking up its damage rule", t);
        }
        return !damageBroken;
    }

    private static void warnDamage(String what, Throwable t) {
        Throwable why = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
        if (!damageWarned) {
            damageWarned = true;
            WakingWorld.LOGGER.warn("lovkar_hub: {} failed ({}) - the spear's rift pull does not know its zone and pulls as anywhere else",
                    what, why.getClass().getSimpleName() + (why.getMessage() == null ? "" : ": " + why.getMessage()));
        }
    }

    /** Forget the box: the server has stopped, and the next one reads it afresh. */
    public static synchronized void forget() {
        snap = null;
        tried = false;
        failed = false;
        warned = false;
        damageResolved = false;
        damageBroken = false;
        damageWarned = false;
        active = blocksDamage = null;
    }

    // ---- the events (registered in WakingWorld) --------------------------------------------

    public static void onServerAboutToStart(net.neoforged.neoforge.event.server.ServerAboutToStartEvent event) {
        refresh();
    }

    public static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % POLL_TICKS != 0) return;
        if (!present()) return;
        refresh();
    }

    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        forget();
    }
}
