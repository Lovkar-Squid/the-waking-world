package me.lovkar.wakingworld.client.fx;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.fx.effects.Afterimages;
import me.lovkar.wakingworld.client.fx.effects.ArriveFx;
import me.lovkar.wakingworld.client.fx.effects.AwakenFx;
import me.lovkar.wakingworld.client.fx.effects.ChainFx;
import me.lovkar.wakingworld.client.fx.effects.DashFx;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import me.lovkar.wakingworld.client.fx.effects.RiftFx;
import me.lovkar.wakingworld.client.fx.effects.RiteFx;
import me.lovkar.wakingworld.client.fx.effects.SlamFx;
import me.lovkar.wakingworld.client.fx.effects.SlamImpactFx;
import me.lovkar.wakingworld.client.fx.effects.VolleyFx;
import me.lovkar.wakingworld.client.spear.ElementFx;
import me.lovkar.wakingworld.client.spear.SigilRiteFx;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
 * is forgotten on a change of level or a disconnect, and nothing ages while the game is paused. The Dash's afterimages, Void Chain
 * and Sky Slam (in the air and at the impact) are the animation chunk's (plan 2 W9) and live here like the rest.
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
    private static final Map<Integer, ChainFx> CHAINS = new HashMap<>();
    private static final Map<Integer, SlamFx> SLAMS = new HashMap<>();
    private static DashFx ownDash;
    private static Afterimages ownGhosts;
    private static SlamFx ownSlam;
    private static ClientLevel lastLevel;
    private static boolean loggedFailure;

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(SpearFxClient::onClientTick);
        NeoForge.EVENT_BUS.addListener(SpearFxClient::onLoggingOut);
        NeoForge.EVENT_BUS.addListener(SpearFxCommand::register);
        FxRenderer.register();
        ScreenFx.register(modBus);
    }

    // ---- what the server sends -------------------------------------------------------------------------------------

    /**
     * Performs one effect. {@code preview}: a local preview ({@code /spearfx}) - it counts as the local player's own. Holder rules
     * (who already predicted what) are the router's ({@code TitanSpearClient.fx}); ABORT is the motion's.
     */
    public static void play(SpearFx fx, boolean preview) {
        // the elements of the cast (the top bits of its seed) add their own look beside the ability's: sigil plan 7
        ElementFx.cast(fx, preview);
        switch (fx.kind()) {
            case SpearFx.SOCKET_START -> SigilRiteFx.start(fx, preview);
            case SpearFx.SOCKET_END -> SigilRiteFx.end(fx);
            case SpearFx.SOCKET_ABORT -> SigilRiteFx.abort(fx);
            case SpearFx.DASH -> {
                add(new DashFx(fx.a(), fx.b(), fx.seed(), SpearFx.elementsOf(fx.seed()), fx.ticks().length > 0 ? fx.ticks()[0] : SpearMotion.DASH_TICKS), preview);
                add(new Afterimages(fx.entityId(), fx.a(), fx.b(), fx.ticks().length > 1 ? fx.ticks()[1] / 1000.0F : 0.0F), preview);
            }
            case SpearFx.VOLLEY -> add(new VolleyFx(fx), preview || isLocal(fx.entityId()));
            case SpearFx.CHAIN_THROW -> chain(fx, preview);
            case SpearFx.CHAIN_END -> chainEnd(fx);
            // an overcharged chain's group: thinner chains from the main chain's head to each extra it pulled (round 3 plan 3.7)
            case SpearFx.CHAIN_GROUP -> add(new ChainFx.Group(fx, CHAINS.get(fx.entityId())), preview || isLocal(fx.entityId()));
            case SpearFx.SLAM_START -> slam(fx.entityId(), fx.seed(), preview);
            case SpearFx.SLAM_IMPACT -> slamImpact(fx, preview);
            case SpearFx.AWAKEN -> add(new AwakenFx(fx), preview);
            case SpearFx.ARRIVE -> add(new ArriveFx(fx), preview);
            case SpearFx.RITE_START -> rite(fx, preview);
            case SpearFx.RITE_END -> riteEnd(fx, preview);
            case SpearFx.SOUL -> add(new SoulPlaceholder(fx), preview || isLocal(fx.entityId()));
            default -> {
                // ABORT: the motion takes the prediction back (cancelDash / cancelSlam)
            }
        }
    }

    /** The element mask a spear effect carries in the top six bits of its seed (0 for none; sigil plan 7). */
    public static int elementsOf(SpearFx fx) {
        return SpearFx.elementsOf(fx.seed());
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
        dash(start, end, seed, own, 0.0F, SpearMotion.DASH_TICKS);
    }

    /**
     * {@link #dash(Vec3, Vec3, long, boolean)} of a charged dash: {@code f} sets how many afterimages it leaves and how fast, {@code ticks} (the
     * dash's own) how long a hit on the path still gets its flash.
     */
    public static void dash(Vec3 start, Vec3 end, long seed, boolean own, float f, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        // the holder's own dash is predicted here with a random seed, so its elements (the rim of the bolt and the tear, and the element
        // trail beside them) are read from the spear in his hand (the others' come from the packet's seed)
        int mask = own && mc.player != null ? ElementFx.maskOn(mc.player.getMainHandItem(), Ability.DASH.index()) : SpearFx.elementsOf(seed);
        DashFx fx = new DashFx(start, end, seed, mask, ticks);
        if (own) cancelDash();
        if (add(fx, own) && own) ownDash = fx;
        if (own && mc.player != null) ElementFx.dash(mask, start, end, seed);
        if (own && mc.player != null) {
            Afterimages ghosts = new Afterimages(mc.player.getId(), start, end, f);
            if (add(ghosts, true)) ownGhosts = ghosts;
        }
    }

    /**
     * The holder's own overcharged dash, from the server's packet (round 3 plan 3.7): his client drew the bolt at the release, so this plays only
     * the rift at the start point, its 40 ticks and its burst; the predicted dash's own tear (which would snap at tick 20) gives way to it.
     */
    public static void ownOverRift(SpearFx fx) {
        if (ownDash != null) ownDash.dropTear();
        add(DashFx.riftOnly(fx.a(), fx.seed(), SpearFx.elementsOf(fx.seed()), ownDash), true);
    }

    /** The server refused the local player's dash. */
    public static void cancelDash() {
        remove(ownDash);
        remove(ownGhosts);
        ownDash = null;
        ownGhosts = null;
    }

    // ---- Void Chain and Sky Slam (W9) --------------------------------------------------------------------------------

    private static boolean isLocal(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == entityId;
    }

    /** A chain thrown: it replaces the holder's old one. */
    private static void chain(SpearFx fx, boolean preview) {
        remove(CHAINS.remove(fx.entityId()));
        ChainFx chain = new ChainFx(fx);
        if (add(chain, preview || isLocal(fx.entityId()))) CHAINS.put(fx.entityId(), chain);
    }

    /** The server let the chain go (one with no chain to let go is ignored). */
    private static void chainEnd(SpearFx fx) {
        ChainFx chain = CHAINS.get(fx.entityId());
        if (chain != null) chain.release();
    }

    /**
     * A slam begun: the effect follows the leaper. {@code own}: the local player's predicted slam (the one an ABORT takes back) or a
     * preview; another player's comes from the server's SLAM_START.
     */
    public static void slam(int entityId, long seed, boolean own) {
        remove(SLAMS.remove(entityId));
        Minecraft mc = Minecraft.getInstance();
        Entity who = mc.level == null ? null : mc.level.getEntity(entityId);
        SlamFx slam = new SlamFx(entityId, seed, who == null ? Vec3.ZERO : who.position());
        if (!add(slam, own)) return;
        SLAMS.put(entityId, slam);
        if (own && isLocal(entityId)) ownSlam = slam;
    }

    /** The server refused the local player's slam. */
    public static void cancelSlam() {
        remove(ownSlam);
        if (ownSlam != null) SLAMS.values().remove(ownSlam);
        ownSlam = null;
    }

    private static void slamImpact(SpearFx fx, boolean preview) {
        SlamFx flying = SLAMS.remove(fx.entityId());
        if (flying != null && flying == ownSlam) ownSlam = null;
        remove(flying);
        add(new SlamImpactFx(fx), preview || isLocal(fx.entityId()));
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

    // ---- life steal (round 3 plan 3.8): a placeholder until the look chunk draws the souls -----------------------------------

    /**
     * {@code SOUL}: for each drawn victim one lilac mote (a kill's 1.4 times the size) flies from the victim (else the packet's {@code b}) to
     * the holder's eyes (else {@code a}) over {@link #FLIGHT} ticks on a smoothstep with a 0.6-block arc, three fading motes behind it at the
     * particle budget. A placeholder look, the heal lands when the motes arrive ({@code SpearLifeSteal.DELAY}).
     */
    private static final class SoulPlaceholder extends Fx {
        private static final int FLIGHT = 12, TRAIL = 3;
        private static final double ARC = 0.6, HALF = 0.15, KILL = 1.4;
        private static final net.minecraft.resources.ResourceLocation GLOW = SpearRenderTypes.glow("fx/spear/glow_soft");

        private final int holderId;
        private final int[] kills;
        private final Vec3[] from;
        private Vec3 to;
        private final int trail;

        SoulPlaceholder(SpearFx fx) {
            this.holderId = fx.entityId();
            int n = Math.min(fx.ids().length, SpearFx.MAX_LIST);
            this.kills = new int[n];
            this.from = new Vec3[n];
            for (int i = 0; i < n; i++) {
                Entity victim = entity(fx.ids()[i]);
                from[i] = victim != null ? victim.getBoundingBox().getCenter() : fx.b();
                kills[i] = i < fx.ticks().length ? fx.ticks()[i] : 0;
            }
            this.to = fx.a();
            this.trail = budget(TRAIL);
        }

        @Override
        public boolean tick() {
            Entity holder = entity(holderId);
            if (holder != null) to = holder.getEyePosition().subtract(0.0, 0.3, 0.0);
            age++;
            return age <= FLIGHT + TRAIL;
        }

        private Vec3 at(int i, float t) {
            float u = Mth.clamp(t / FLIGHT, 0.0F, 1.0F);
            double s = u * u * (3.0 - 2.0 * u);
            Vec3 p = from[i].add(to.subtract(from[i]).scale(s));
            return p.add(0.0, ARC * Math.sin(Math.PI * s), 0.0);
        }

        @Override
        public void render(FxRenderer.Draw draw) {
            float t = age + draw.partialTick;
            for (int i = 0; i < from.length; i++) {
                double size = HALF * (kills[i] != 0 ? KILL : 1.0);
                for (int j = 0; j <= trail; j++) {
                    float tj = t - j * 1.2F;
                    if (tj < 0.0F || tj > FLIGHT) continue;
                    Vec3 p = at(i, tj);
                    float alpha = (1.0F - j / (float) (trail + 1)) * (tj > FLIGHT - 2 ? (FLIGHT - tj) / 2.0F : 1.0F);
                    draw.billboard(FxRenderer.ADDITIVE, GLOW, p.x, p.y, p.z, size * (1.0 - 0.2 * j), 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, LILAC, alpha);
                    // the head's white core: the brief's lilac and white
                    if (j == 0) draw.billboard(FxRenderer.ADDITIVE, GLOW, p.x, p.y, p.z, size * 0.45, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, alpha);
                }
            }
        }

        @Override
        public Vec3 centre() {
            return to;
        }

        @Override
        public double radius() {
            double r = 2.0;
            for (Vec3 f : from) r = Math.max(r, f.distanceTo(to) + 1.0);
            return r;
        }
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
        CHAINS.values().removeIf(f -> !LIVE.contains(f));
        SLAMS.values().removeIf(f -> !LIVE.contains(f));
        if (ownGhosts != null && !LIVE.contains(ownGhosts)) ownGhosts = null;
        if (ownSlam != null && !LIVE.contains(ownSlam)) ownSlam = null;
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
        CHAINS.clear();
        SLAMS.clear();
        ownDash = null;
        ownGhosts = null;
        ownSlam = null;
        SpearFxCommand.stop();
        ScreenFx.clear();
        SigilRiteFx.clear();
    }
}
