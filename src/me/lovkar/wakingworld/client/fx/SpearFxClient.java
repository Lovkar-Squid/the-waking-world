package me.lovkar.wakingworld.client.fx;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.fx.effects.ArriveFx;
import me.lovkar.wakingworld.client.fx.effects.AwakenFx;
import me.lovkar.wakingworld.client.fx.effects.DashFx;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import me.lovkar.wakingworld.client.fx.effects.RiftFx;
import me.lovkar.wakingworld.client.fx.effects.RiteFx;
import me.lovkar.wakingworld.client.fx.effects.VolleyFx;
import me.lovkar.wakingworld.client.spear.SpearFallbackFx;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The spear's FX engine on the client (plan 2 section 6.2, W8): it performs the effects the server sends ({@link SpearFx}),
 * the local player's predicted ones, and the thrown spear's flight and rift; {@link FxRenderer} draws them and {@link ScreenFx}
 * does what happens on the screen itself. It never sends anything and never moves the player.
 * <p>
 * Rules (plan 2 section 6.2): at most {@link #MAX_FX} effects live at once - when full a newcomer is dropped, but the local
 * player's own effect is never dropped while a farther one lives (that one goes instead); every particle is made through
 * {@link #particle}, the one place that calls the particle engine, within the budgets of the particle setting (half at
 * Decreased, none at Minimal - while ribbons, bolts, tears, rings, decals, columns, flashes and shards still draw); everything
 * is forgotten on a change of level or a disconnect, and nothing ages while the game is paused. Void Chain and Sky Slam are
 * still the stand-in's ({@link SpearFallbackFx}, plan 2 W9).
 */
public final class SpearFxClient {
    private SpearFxClient() {
    }

    /** The most effects alive at once. */
    public static final int MAX_FX = 64;
    /** Particles are not made for an effect farther than this from the camera (the renderer's own limit). */
    private static final double PARTICLE_RANGE = FxRenderer.GONE;

    private static final List<Fx> LIVE = new ArrayList<>();
    private static final Map<Integer, RiftFx> SPEARS = new HashMap<>();
    private static final Map<Integer, RiteFx> RITES = new HashMap<>();
    private static DashFx ownDash;
    private static ClientLevel lastLevel;
    private static boolean loggedFailure;

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(SpearFxClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(SpearFxClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(SpearFxCommand::register);
        FxRenderer.register();
        ScreenFx.register(modBus);
        SpearFallbackFx.register();
    }

    // ---- what the server sends -------------------------------------------------------------------------------------

    /**
     * Performs one effect. {@code preview}: a local preview ({@code /spearfx}) - it counts as the local player's own. Holder rules
     * (who already predicted what) are the router's ({@code TitanSpearClient.fx}); ABORT is the motion's.
     */
    public static void play(SpearFx fx, boolean preview) {
        switch (fx.kind()) {
            case SpearFx.DASH -> add(new DashFx(fx.a(), fx.b(), fx.seed()), preview);
            case SpearFx.VOLLEY -> add(new VolleyFx(fx), preview);
            case SpearFx.CHAIN_THROW -> SpearFallbackFx.chain(fx);
            case SpearFx.CHAIN_END -> SpearFallbackFx.chainEnd(fx);
            case SpearFx.SLAM_START -> SpearFallbackFx.slam(fx.entityId(), fx.seed(), false);
            case SpearFx.SLAM_IMPACT -> SpearFallbackFx.slamImpact(fx);
            case SpearFx.AWAKEN -> add(new AwakenFx(fx), preview);
            case SpearFx.ARRIVE -> add(new ArriveFx(fx), preview);
            case SpearFx.RITE_START -> rite(fx, preview);
            case SpearFx.RITE_END -> riteEnd(fx, preview);
            default -> {
                // ABORT: the motion takes the prediction back (cancelDash / cancelSlam)
            }
        }
    }

    private static void rite(SpearFx fx, boolean preview) {
        remove(RITES.remove(fx.entityId()));
        RiteFx rite = new RiteFx(fx);
        if (add(rite, preview)) RITES.put(fx.entityId(), rite);
    }

    private static void riteEnd(SpearFx fx, boolean preview) {
        remove(RITES.remove(fx.entityId()));
        add(RiteFx.end(fx), preview);
    }

    // ---- the local player's predictions -----------------------------------------------------------------------------

    /**
     * A dash from {@code start} to {@code end} (feet positions). {@code own}: the local player's predicted dash, the one an ABORT
     * takes back; another player's dash comes through {@link #play}.
     */
    public static void dash(Vec3 start, Vec3 end, long seed, boolean own) {
        DashFx fx = new DashFx(start, end, seed);
        if (own) cancelDash();
        if (add(fx, own) && own) ownDash = fx;
    }

    /** The server refused the local player's dash. */
    public static void cancelDash() {
        remove(ownDash);
        ownDash = null;
    }

    /** A slam begun (the stand-in's, plan 2 W9). */
    public static void slam(int entityId, long seed, boolean own) {
        SpearFallbackFx.slam(entityId, seed, own);
    }

    /** The server refused the local player's slam. */
    public static void cancelSlam() {
        SpearFallbackFx.cancelSlam();
    }

    // ---- the thrown spear ------------------------------------------------------------------------------------------

    /** Once a client tick per thrown spear (from {@code TitanSpearClient.tick}): its ribbon, its rift and the burst. */
    public static void spear(ThrownTitanSpear spear) {
        RiftFx fx = SPEARS.get(spear.getId());
        boolean fresh = fx == null || !LIVE.contains(fx);
        if (fresh) {
            if (spear.state() == ThrownTitanSpear.State.LYING) return;
            fx = new RiftFx();
        }
        try {
            // a newcomer is seen before it is added: the cap's distance rule then measures where it is, not the world's origin
            fx.observe(spear);
        } catch (RuntimeException e) {
            failed(fx.getClass().getSimpleName(), e);
            remove(fx);
            return;
        }
        if (fresh && add(fx, ownSpear(spear))) SPEARS.put(spear.getId(), fx);
    }

    private static boolean ownSpear(ThrownTitanSpear spear) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && spear.getOwner() == mc.player;
    }

    /**
     * A rift with no entity, for {@code /spearfx rift}, already seen in the hand ({@link RiftFx#preview}); the caller drives it
     * on with {@link RiftFx#observe(ThrownTitanSpear.State, int, Vec3, Vec3)}.
     */
    static RiftFx previewRift(long seed, Vec3 target, Vec3 from) {
        RiftFx fx = RiftFx.preview(seed, target, from);
        return add(fx, true) ? fx : null;
    }

    // ---- the engine's rules ----------------------------------------------------------------------------------------

    /** The live effects, for the renderer (read only, render thread). */
    static List<Fx> live() {
        return LIVE;
    }

    /**
     * Adds an effect within the cap: when full, a newcomer is dropped, unless it is the local player's own and a farther effect
     * that is not lives - that one is dropped instead. True when it was added.
     */
    public static boolean add(Fx fx, boolean own) {
        if (fx == null) return false;
        // a packet handled after a change of level but before the next tick: forget the old level now, not this newcomer then
        syncLevel();
        fx.setOwn(own);
        if (LIVE.size() < MAX_FX) {
            LIVE.add(fx);
            return true;
        }
        if (!own) return false;
        Vec3 cam = camera();
        double mine = fx.centre().distanceToSqr(cam);
        int farthest = -1;
        double far = mine;
        for (int i = 0; i < LIVE.size(); i++) {
            Fx other = LIVE.get(i);
            if (other.own()) continue;
            double d = other.centre().distanceToSqr(cam);
            if (d > far) {
                far = d;
                farthest = i;
            }
        }
        if (farthest < 0) return false;
        LIVE.set(farthest, fx).discard();
        return true;
    }

    private static void remove(Fx fx) {
        if (fx != null && LIVE.remove(fx)) fx.discard();
    }

    /** 1 at "All" particles, a half at "Decreased", 0 at "Minimal". */
    public static float density() {
        ParticleStatus status = Minecraft.getInstance().options.particles().get();
        return status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.5F : 0.0F;
    }

    /** {@code n} particles at the current density. */
    public static int budget(int n) {
        return SpearFxMath.scaled(n, density());
    }

    /**
     * The one place a spear effect makes a particle: straight through the particle engine (so it is not thinned by the
     * setting a second time, nor dropped beyond 32 blocks), and only within {@link #PARTICLE_RANGE} of the camera. Callers
     * have already applied the budget. Null when none was made.
     */
    public static Particle particle(ParticleOptions options, double x, double y, double z, double vx, double vy, double vz) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        Vec3 cam = camera();
        double dx = x - cam.x, dy = y - cam.y, dz = z - cam.z;
        if (dx * dx + dy * dy + dz * dz > PARTICLE_RANGE * PARTICLE_RANGE) return null;
        return mc.particleEngine.createParticle(options, x, y, z, vx, vy, vz);
    }

    /** The camera's position (the player's eyes before the first frame). */
    public static Vec3 camera() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera().isInitialized()) return mc.gameRenderer.getMainCamera().getPosition();
        return mc.player != null ? mc.player.getEyePosition() : Vec3.ZERO;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        syncLevel();
        if (mc.level == null || mc.isPaused()) return;
        try {
            SpearFxCommand.tick();
        } catch (RuntimeException e) {
            failed("/spearfx", e);
            SpearFxCommand.stop();
        }
        for (int i = 0; i < LIVE.size(); i++) {
            Fx fx = LIVE.get(i);
            boolean on;
            try {
                on = fx.tick();
            } catch (RuntimeException e) {
                // one broken effect is dropped, not the game
                failed(fx.getClass().getSimpleName(), e);
                on = false;
                fx.discard();
            }
            if (!on) LIVE.remove(i--);
        }
        if (ownDash != null && !LIVE.contains(ownDash)) ownDash = null;
        SPEARS.values().removeIf(f -> !LIVE.contains(f));
        RITES.values().removeIf(f -> !LIVE.contains(f));
        ScreenFx.tick();
    }

    /** Forgets everything once the client's level is another than the one the live effects belong to. */
    private static void syncLevel() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == lastLevel) return;
        lastLevel = level;
        clear();
    }

    /** An effect (or a preview) that threw is dropped; the first such failure of a session is logged. */
    private static void failed(String what, RuntimeException e) {
        if (loggedFailure) return;
        loggedFailure = true;
        WakingWorld.LOGGER.error("A spear effect ({}) failed and was dropped; later failures are not logged", what, e);
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /** Forgets every effect (a change of level, a disconnect). */
    public static void clear() {
        for (Fx fx : LIVE) fx.discard();
        LIVE.clear();
        SPEARS.clear();
        RITES.clear();
        ownDash = null;
        SpearFxCommand.stop();
        ScreenFx.clear();
    }
}
