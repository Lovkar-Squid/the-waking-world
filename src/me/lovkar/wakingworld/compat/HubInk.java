package me.lovkar.wakingworld.compat;

import java.lang.reflect.Method;
import java.util.UUID;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Ink, the currency of Lovkar Hub (modid {@code lovkar_hub}), by reflection, as {@link HubZone} reads its zone: the mod does not
 * depend on the hub and nothing here names one of its types (plan 2 section 9.4). Ink exists only when the hub is loaded and
 * {@code me.lovkar.hub.LovkarHub.active()} is true; in singleplayer, on a LAN world, with the hub off or with a hub that has no
 * {@code Ink.pay} it does not, and a priced hand-over is refused while a free one works.
 *
 * <p>The only call that moves Ink is {@code Ink.pay(ServerPlayer from, ServerPlayer to, long n)}: it books a plain payment, no fee,
 * and refuses {@code BAD_AMOUNT}, {@code SELF}, {@code NOT_ENOUGH} and {@code TOO_MUCH} before it writes anything. It takes no
 * goods callback, so the caller pays after every check and runs the goods right behind an {@code OK}. {@code Ink.trade} is never
 * used: it books a market sale. The methods are looked up once and cached; a {@link Throwable} is logged once and means "no
 * Ink". Server thread only. Results are read by their {@code name()}.</p>
 */
public final class HubInk {
    private HubInk() {
    }

    public static final String MODID = "lovkar_hub";
    private static final String HUB = "me.lovkar.hub.LovkarHub";
    private static final String INK = "me.lovkar.hub.Ink";

    /** What a payment came to. {@code UNAVAILABLE}: no Ink here. {@code ERROR}: the call failed or answered with a name this class does not know. */
    public enum Pay {
        OK, BAD_AMOUNT, SELF, NOT_ENOUGH, TOO_MUCH, LIMIT, UNAVAILABLE, ERROR;

        public boolean ok() {
            return this == OK;
        }

        static Pay of(String name) {
            for (Pay p : values()) if (p.name().equals(name) && p != UNAVAILABLE && p != ERROR) return p;
            return ERROR;
        }
    }

    /** A test stand-in for {@code Ink.pay}: the probe sets it to answer without the hub. */
    @FunctionalInterface
    public interface PayStub {
        Pay pay(ServerPlayer from, ServerPlayer to, long n);
    }

    /** Test seam: {@code true} or {@code false} replaces the question "is Ink here"; null asks the hub. */
    public static volatile Boolean availableForTest;
    /** Test seam: when set, {@link #pay} calls this instead of the hub. */
    public static volatile PayStub payForTest;
    /** Test seam: when set, {@link #balance} answers this (a negative number means "not known"). */
    public static volatile java.util.function.ToLongFunction<UUID> balanceForTest;

    private static volatile boolean warned;
    private static volatile boolean resolved;
    private static volatile boolean broken;
    private static Method active, pay, balance;

    /**
     * Whether Ink exists here: a dedicated server (never singleplayer or a LAN world, plan 2 section 9.4) with the hub loaded,
     * active, and with the calls this class needs.
     */
    public static boolean available() {
        Boolean forced = availableForTest;
        if (forced != null) return forced;
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null || !server.isDedicatedServer()) return false;
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded(MODID)) return false;
            if (!resolve()) return false;
            return Boolean.TRUE.equals(active.invoke(null));
        } catch (Throwable t) {
            fail("asking whether the hub is active", t);
            return false;
        }
    }

    /**
     * {@code from} pays {@code n} Ink to {@code to}. Any answer but {@link Pay#OK} means nothing was written. Without Ink here
     * (or when the call fails) it answers {@link Pay#UNAVAILABLE} or {@link Pay#ERROR} and nothing is paid.
     */
    public static Pay pay(ServerPlayer from, ServerPlayer to, long n) {
        PayStub stub = payForTest;
        if (stub != null) return stub.pay(from, to, n);
        if (!available()) return Pay.UNAVAILABLE;
        try {
            Object result = pay.invoke(null, from, to, n);
            return result instanceof Enum<?> e ? Pay.of(e.name()) : Pay.ERROR;
        } catch (Throwable t) {
            fail("Ink.pay", t);
            return Pay.ERROR;
        }
    }

    /** A player's Ink balance, or -1 when it cannot be read (no Ink here, or the call failed). */
    public static long balance(MinecraftServer server, UUID id) {
        java.util.function.ToLongFunction<UUID> stub = balanceForTest;
        if (stub != null) return stub.applyAsLong(id);
        if (!available() || balance == null) return -1L;
        try {
            Object value = balance.invoke(null, server, id);
            return value instanceof Number n ? n.longValue() : -1L;
        } catch (Throwable t) {
            fail("Ink.balance", t);
            return -1L;
        }
    }

    private static synchronized boolean resolve() {
        if (resolved) return !broken;
        resolved = true;
        try {
            Class<?> hub = find(HUB);
            Class<?> ink = find(INK);
            active = hub.getMethod("active");
            pay = ink.getMethod("pay", ServerPlayer.class, ServerPlayer.class, long.class);
            try {
                balance = ink.getMethod("balance", MinecraftServer.class, UUID.class);
            } catch (NoSuchMethodException e) {
                balance = null;                                    // the balance is only a courtesy: the payment still works
            }
        } catch (Throwable t) {
            broken = true;
            fail("looking up the hub's Ink", t);
        }
        return !broken;
    }

    private static void fail(String what, Throwable t) {
        Throwable why = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
        if (!warned) {
            warned = true;
            WakingWorld.LOGGER.warn("lovkar_hub: {} failed ({}) - hand-overs for Ink are off, free ones still work",
                    what, why.getClass().getSimpleName() + (why.getMessage() == null ? "" : ": " + why.getMessage()));
        }
    }

    private static Class<?> find(String name) throws ClassNotFoundException {
        try {
            return Class.forName(name, true, HubInk.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            ClassLoader context = Thread.currentThread().getContextClassLoader();
            if (context == null) throw e;
            return Class.forName(name, true, context);
        }
    }

    /** Forget what was looked up: the server has stopped. */
    public static synchronized void forget() {
        resolved = false;
        broken = false;
        warned = false;
        active = pay = balance = null;
    }
}
