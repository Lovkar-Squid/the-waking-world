package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.ScreenShake;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.sigil.SigilRite;
import me.lovkar.wakingworld.titanspear.sigil.SigilTimeline;
import me.lovkar.wakingworld.titanspear.sigil.SigilText;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.Map;

/**
 * The binding ritual at a Sigil Altar as the client plays it (sigil plan 5.4): a seeded timeline run from {@code SOCKET_START} and ended by
 * {@code SOCKET_END} or {@code SOCKET_ABORT}, centred on the altar and never on the holder, seen by everyone within 96 blocks.
 *
 * <table>
 * <tr><td>0-12 Call</td><td>the ring ({@code sigil_ring}, a 5-block decal) fades in on the ground in the incoming element's colour, with a lit
 * glyph station for each bound element and the incoming one pulsing; the altar's cups light the same way ({@link SigilAltarRenderer}); {@code sigil_call}</td></tr>
 * <tr><td>12-40 Rise</td><td>the ghost spear lifts to 1.8 blocks over the altar turning 4 degrees a tick, in a tinted column, the element's motes round it</td></tr>
 * <tr><td>40-80 Draw</td><td>the sigil leaves the holder's chest along a spiral ribbon into the ghost, shrinking, 12 motes trailing, a thread rising from the
 * incoming cup; {@code sigil_draw}; the holder's field of view closes by 4 % and the screen rumbles faintly</td></tr>
 * <tr><td>80 Bind</td><td>{@code SOCKET_END}: a flash, a ring out to 6 blocks, {@code sigil_bind} and the element's accent, the cup and station stay lit, a shake</td></tr>
 * <tr><td>80-100 Settle</td><td>the ghost lowers, the ring collapses over the last 10 ticks, 20 sparks rise from the cups, "The spear carries Ice."</td></tr>
 * </table>
 *
 * <p>A relic's rite (round 3 plan 3.7: {@code ids[0]} 6 the Void Sigil or 7 the Heart of the End, no element mask) runs the same timeline in the
 * relic's colour ({@link ElementFx#colour}): no glyph station and no cup thread (a relic has no cup), sparks rising from the altar instead of an
 * element's motes, the relic's glyph at the head of the draw, and its own bind sound ({@code void_bind} or {@code heart_bind}, in place of {@code sigil_bind}) at the commit; the Heart's flash has a white core.</p>
 *
 * <p>{@code SOCKET_ABORT} shatters the ring in 8 ticks with {@code sigil_break}. The timeline holds at the commit beat until the end arrives
 * (the server's commit is the truth) and gives up 30 ticks later. Phase starts are {@link SigilRite}'s constants, the same numbers the server
 * commits on. The ghost spear and the lit cups are drawn by {@link SigilAltarRenderer}, which asks this class where the rite is.</p>
 */
public final class SigilRiteFx extends Fx {
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/sigil/sigil_ring");
    private static final ResourceLocation COLUMN = SpearRenderTypes.tex("fx/spear/column");
    private static final ResourceLocation SHOCK = SpearRenderTypes.tex("fx/spear/shock_ring");
    private static final ResourceLocation SHATTER = SpearRenderTypes.tex("fx/spear/sigil/shatter_ring");
    /** The relics' glyphs (round 3): rows Void, Heart; columns empty, filled, carried; 16x12 cells on 48x24 (relic_fx.py). */
    public static final ResourceLocation RELIC_GLYPHS = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/spear/relic_glyphs.png");
    /** The ring decal: 5 blocks across; its glyph stations at 92/128 of the radius, 17/128 across (sigil_fx.py). */
    private static final double RING_HALF = 2.5, STATION_AT = 92.0 / 128.0, STATION_HALF = 17.0 / 128.0;
    /** The ghost's height over the altar at the top of the Rise, in blocks, and the turn it spins, in degrees a tick. */
    public static final float GHOST_LIFT = SigilTimeline.GHOST_LIFT;
    private static final int LINGER = 30, COLLAPSE = 10, ABORT_TICKS = 16, SETTLE_SPARKS = 20, RIBBON_POINTS = 9, TRAIL_MOTES = 12;
    private static final float FOV_CLOSE = 0.04F;

    private static final Map<BlockPos, SigilRiteFx> BY_ALTAR = new HashMap<>();
    private static Entity orbitStand;
    private static CameraType orbitBefore;
    private static boolean warnedLength;

    private final BlockPos altar;
    private final Vec3 top;
    private final int holderId;
    /** What the rite binds: 0-5 an element, 6 the Void Sigil, 7 the Heart of the End. */
    private final int offering;
    /** The element (0-5) for the element arrays only (motes, glyph stations, cups, sounds); a relic's rite never reads it. */
    private final int element;
    private final boolean relic;
    private final int boundBefore;
    private final long seed;
    private boolean committed, aborted;
    private int sinceCommit, sinceAbort;
    private double holderX, holderY, holderZ;
    private final ElementFx.Motes motes = new ElementFx.Motes();
    private final double[] px = new double[RIBBON_POINTS], py = new double[RIBBON_POINTS], pz = new double[RIBBON_POINTS];
    private final float[] pu = new float[RIBBON_POINTS], pa = new float[RIBBON_POINTS];

    private SigilRiteFx(SpearFx fx) {
        this.top = fx.a();
        this.altar = BlockPos.containing(fx.a().x, fx.a().y - 0.5, fx.a().z);
        this.holderId = fx.entityId();
        this.offering = fx.ids().length > 0 ? Mth.clamp(fx.ids()[0], 0, SigilRite.OFFERINGS - 1) : 0;
        this.element = Mth.clamp(offering, 0, 5);
        this.relic = offering >= SigilRite.FIRST_RELIC;
        this.boundBefore = fx.ids().length > 1 ? fx.ids()[1] & 63 : 0;
        this.seed = fx.seed();
        this.holderX = fx.b().x;
        this.holderY = fx.b().y;
        this.holderZ = fx.b().z;
        this.age = -1;
    }

    // ---- the registry and the options -------------------------------------------------------------------------------

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SigilRiteFx::onFov);
        NeoForge.EVENT_BUS.addListener(SigilRiteFx::onTick);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> clear());
    }

    /** The rite running at an altar, or null. */
    public static SigilRiteFx at(BlockPos altar) {
        return BY_ALTAR.get(altar);
    }

    /** Forgets every rite (a change of level, a disconnect) and gives the camera back. */
    public static void clear() {
        BY_ALTAR.clear();
        stopOrbit();
    }

    /** {@code SOCKET_START}: a rite begins at the altar ({@code a} its top centre). */
    public static void start(SpearFx fx, boolean preview) {
        // SOCKET_START's ticks[0] is the server's rite length: a client of another version plays its own timeline, but says so once
        if (fx.ticks().length > 0 && fx.ticks()[0] != SigilRite.TICKS && !warnedLength) {
            warnedLength = true;
            WakingWorld.LOGGER.warn("The server's sigil rite lasts {} ticks, this client's {}: the mod differs between them", fx.ticks()[0], SigilRite.TICKS);
        }
        SigilRiteFx old = BY_ALTAR.get(BlockPos.containing(fx.a().x, fx.a().y - 0.5, fx.a().z));
        if (old != null) old.age = 1000;
        SigilRiteFx rite = new SigilRiteFx(fx);
        if (SpearFxClient.add(rite, preview || rite.holderIsMe())) {
            BY_ALTAR.put(rite.altar, rite);
            rite.sound(WakingSounds.SPEAR_SIGIL_CALL.get(), 1.0F);
        }
    }

    /** {@code SOCKET_END}: the server committed: the element or the relic is bound (ids = offering, new mask[, relics]). */
    public static void end(SpearFx fx) {
        SigilRiteFx rite = BY_ALTAR.get(BlockPos.containing(fx.a().x, fx.a().y - 0.5, fx.a().z));
        if (rite != null && !rite.committed && !rite.aborted) rite.commit();
    }

    /** {@code SOCKET_ABORT}: the rite broke (nothing was consumed). */
    public static void abort(SpearFx fx) {
        SigilRiteFx rite = BY_ALTAR.get(BlockPos.containing(fx.a().x, fx.a().y - 0.5, fx.a().z));
        if (rite != null && !rite.committed && !rite.aborted) rite.breakRite();
    }

    private boolean holderIsMe() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == holderId;
    }

    private void sound(SoundEvent sound, float volume) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) level.playLocalSound(top.x, top.y, top.z, sound, SoundSource.PLAYERS, volume, 1.0F, false);
    }

    // ---- what the altar's renderer asks ------------------------------------------------------------------------------

    /** The rite's own time in ticks at a partial tick: it holds at the commit beat until the server's end arrives. */
    public float time(float partial) {
        if (aborted) return Math.min(SigilRite.COMMIT, Math.max(0, abortedAt));
        if (committed) return SigilRite.COMMIT + sinceCommit + partial;
        return Math.min(SigilRite.COMMIT - 0.01F, Math.max(0, age) + partial);
    }

    private int abortedAt;

    /** The ghost spear's height over the cradle, in blocks, at a partial tick. */
    public float lift(float partial) {
        float height = SigilTimeline.lift(time(partial));
        if (!aborted) return height;
        float down = Mth.clamp((sinceAbort + partial) / 8.0F, 0.0F, 1.0F);                   // a broken rite lets the ghost fall back quickly
        return height * (1.0F - down * down * (3.0F - 2.0F * down));
    }

    /** How far the ghost has turned, in degrees (4 a tick from the start of the Rise). */
    public float spin(float partial) {
        return SigilTimeline.spin(time(partial));
    }

    /** The element being bound (0-5); -1 for a relic's rite (no cup of the altar is its). */
    public int incoming() {
        return relic ? -1 : element;
    }

    /** The mask of elements already bound, the incoming one included once the server committed (a relic's rite adds none). */
    public int boundMask() {
        return boundBefore | (committed && !relic ? 1 << element : 0);
    }

    /** What the rite binds: 0-5 an element, 6 the Void Sigil, 7 the Heart of the End. */
    public int offering() {
        return offering;
    }

    /** The incoming cup's pulse 0-1 while the rite runs (before the commit), else -1. */
    public float pulse(float partial) {
        if (committed || aborted) return -1.0F;
        return 0.5F + 0.5F * Mth.sin((Math.max(0, age) + partial) * 0.55F);
    }

    // ---- the timeline ----------------------------------------------------------------------------------------------------

    private void commit() {
        committed = true;
        sinceCommit = 0;
        age = SigilRite.COMMIT;
        // an element is bound with the sigil bind and its own accent; a relic has its own long sound (round 3 R3f): the Void Sigil's or the Heart's
        if (relic) sound(offering == SigilRite.FIRST_RELIC ? WakingSounds.SPEAR_VOID_BIND.get() : WakingSounds.SPEAR_HEART_BIND.get(), 1.0F);
        else {
            sound(WakingSounds.SPEAR_SIGIL_BIND.get(), 1.0F);
            sound(WakingSounds.elementSound(element), 1.0F);
        }
        Vec3 ghost = top.add(0.0, GHOST_LIFT, 0.0);
        SpearFxClient.particle(WakingParticles.flash(0xFFFFFF, 4.0F), ghost.x, ghost.y, ghost.z, 0.0, 0.0, 0.0);
        SpearFxClient.particle(WakingParticles.flash(ElementFx.colour(offering), 5.5F), ghost.x, ghost.y, ghost.z, 0.0, 0.0, 0.0);
        if (ElementFx.whiteCore(offering)) SpearFxClient.particle(WakingParticles.flash(0xFFFFFF, 2.5F), ghost.x, ghost.y, ghost.z, 0.0, 0.0, 0.0);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && WakingConfig.spearScreenEffects()) {
            if (holderIsMe()) WakingWorld.hooks.shake(0.1F);
            else if (mc.player.position().distanceTo(top) <= 24.0) WakingWorld.hooks.shakeAt(top, 0.05F, 24.0);
        }
        if (holderIsMe()) mc.gui.setOverlayMessage(Component.translatable("gui.wakingworld.titan_spear.sigil.bound", offeringName()), false);
    }

    /** The name of what the rite binds: the element's, or the relic's as the altar screen names it. */
    private Component offeringName() {
        if (!relic) return Component.translatable(SigilText.name(element));
        return Component.translatable(offering == SigilRite.FIRST_RELIC ? "gui.wakingworld.sigil_altar.relic.void" : "gui.wakingworld.sigil_altar.relic.heart");
    }

    private void breakRite() {
        aborted = true;
        abortedAt = Math.max(0, age);
        sinceAbort = 0;
        sound(WakingSounds.SPEAR_SIGIL_BREAK.get(), 1.0F);
        RandomSource r = RandomSource.create(seed ^ 0xB4EAL);
        int n = SpearFxClient.budget(24);
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2.0, s = 0.08 + r.nextDouble() * 0.16;
            SpearFxClient.particle(WakingParticles.spark(ElementFx.colour(offering), 0.35F), top.x + Math.cos(a) * 1.4, top.y - 0.9, top.z + Math.sin(a) * 1.4,
                    Math.cos(a) * s, 0.04 + r.nextDouble() * 0.1, Math.sin(a) * s);
        }
        stopOrbit();
    }

    @Override
    public boolean tick() {
        Minecraft mc = Minecraft.getInstance();
        if (age >= 1000) {                                    // replaced by a newer rite at this altar
            return false;
        }
        age++;
        Entity holder = entity(holderId);
        if (holder != null) {
            holderX = holder.getX();
            holderY = holder.getY();
            holderZ = holder.getZ();
        }
        motes.tick();
        if (!aborted) orbit(mc);
        if (aborted) {
            sinceAbort++;
            if (sinceAbort >= ABORT_TICKS && motes.n == 0) return done();
            return true;
        }
        RandomSource r = RandomSource.create(seed + age * 31L);
        int colour = ElementFx.colour(offering);
        if (committed) {
            sinceCommit++;
            if (sinceCommit >= 4 && sinceCommit < 14) sparks(r, 2);
            if (sinceCommit >= SigilRite.TICKS - SigilRite.COMMIT && motes.n == 0) return done();
            return true;
        }
        if (age == SigilRite.DRAW) sound(WakingSounds.SPEAR_SIGIL_DRAW.get(), 1.0F);
        if (relic) {
            relicSparks(r, colour);
            if (age > SigilRite.COMMIT + LINGER) breakRiteQuietly();
            return true;
        }
        // Rise: the element's motes round the ghost
        if (age >= SigilRite.RISE && age < SigilRite.COMMIT) {
            float lift = lift(0.0F);
            int n = SpearFxClient.budget(1);
            for (int i = 0; i < n && age % 2 == 0; i++) {
                double a = Math.toRadians(spin(0.0F) * 1.5 + r.nextDouble() * 360.0);
                motes.emit(element, colour, top.x + Math.cos(a) * 0.6, top.y + lift + 0.1 * r.nextDouble(), top.z + Math.sin(a) * 0.6,
                        -Math.sin(a) * 0.03, 0.01 + r.nextDouble() * 0.02, Math.cos(a) * 0.03, 16 + r.nextInt(8), i);
            }
        }
        // Draw: the sigil's trail of 12 motes, the holder's zoom and rumble
        if (age >= SigilRite.DRAW && age < SigilRite.COMMIT) {
            double[] head = head((age - SigilRite.DRAW) / (double) (SigilRite.COMMIT - SigilRite.DRAW));
            int n = SpearFxClient.budget(TRAIL_MOTES / 6);
            for (int i = 0; i < n; i++) {
                motes.emit(element, colour, head[0], head[1], head[2], (r.nextDouble() - 0.5) * 0.03, (r.nextDouble() - 0.3) * 0.03, (r.nextDouble() - 0.5) * 0.03, 10 + r.nextInt(8), i);
            }
            if (holderIsMe() && WakingConfig.spearScreenEffects() && age % 3 == 0) WakingWorld.hooks.shake(0.04F);
        }
        if (age > SigilRite.COMMIT + LINGER) {                // the end never came: the server's word is the only truth, so this one gives up
            breakRiteQuietly();
        }
        return true;
    }

    /**
     * A relic's rite has no element motes: sparks in its colour instead, round the ghost through the Rise and rising from the altar's middle
     * through the Draw (about two a tick), and the holder's faint rumble as an element's Draw has.
     */
    private void relicSparks(RandomSource r, int colour) {
        if (age >= SigilRite.RISE && age < SigilRite.DRAW && age % 2 == 0) {
            float lift = lift(0.0F);
            for (int i = 0; i < SpearFxClient.budget(1); i++) {
                double a = Math.toRadians(spin(0.0F) * 1.5 + r.nextDouble() * 360.0);
                SpearFxClient.particle(WakingParticles.spark(colour, 0.6F + 0.3F * r.nextFloat()), top.x + Math.cos(a) * 0.6, top.y + lift + 0.1 * r.nextDouble(),
                        top.z + Math.sin(a) * 0.6, -Math.sin(a) * 0.03, 0.01 + r.nextDouble() * 0.02, Math.cos(a) * 0.03);
            }
        }
        if (age >= SigilRite.DRAW && age < SigilRite.COMMIT) {
            for (int i = 0; i < SpearFxClient.budget(2); i++) {
                double a = r.nextDouble() * Math.PI * 2.0, d = 0.15 + r.nextDouble() * 0.3;
                int c = ElementFx.whiteCore(offering) && r.nextInt(3) == 0 ? 0xFFFFFF : colour;
                SpearFxClient.particle(WakingParticles.spark(c, 0.6F + 0.3F * r.nextFloat()), top.x + Math.cos(a) * d, top.y + 0.05, top.z + Math.sin(a) * d,
                        Math.cos(a) * 0.01, 0.05 + r.nextDouble() * 0.04, Math.sin(a) * 0.01);
            }
            if (holderIsMe() && WakingConfig.spearScreenEffects() && age % 3 == 0) WakingWorld.hooks.shake(0.04F);
        }
    }

    private void breakRiteQuietly() {
        aborted = true;
        abortedAt = SigilRite.COMMIT;
        sinceAbort = 0;
        stopOrbit();
    }

    private boolean done() {
        if (BY_ALTAR.get(altar) == this) BY_ALTAR.remove(altar);
        stopOrbit();
        return false;
    }

    @Override
    public void discard() {
        if (BY_ALTAR.get(altar) == this) BY_ALTAR.remove(altar);
        stopOrbit();
    }

    private void sparks(RandomSource r, int n) {
        int cups = 6;
        for (int i = 0; i < SpearFxClient.budget(n); i++) {
            int k = r.nextInt(cups);
            Vec3 c = cup(k);
            SpearFxClient.particle(WakingParticles.spark(ElementFx.colour(boundMaskIndex(k)), 0.3F), c.x, c.y, c.z, (r.nextDouble() - 0.5) * 0.02, 0.03 + r.nextDouble() * 0.04, (r.nextDouble() - 0.5) * 0.02);
        }
    }

    /** The colour index of cup {@code k}'s settle sparks: its own element when bound, else what the rite bound. */
    private int boundMaskIndex(int k) {
        return (boundMask() & (1 << k)) != 0 ? k : offering;
    }

    // ---- geometry ----------------------------------------------------------------------------------------------------------

    /** The altar's turn in quarter turns clockwise from above: north 0, east 1, south 2, west 3 (the blockstate's y / 90). */
    private int turns() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return 0;
        BlockState state = level.getBlockState(altar);
        if (!(state.getBlock() instanceof SigilAltarBlock)) return 0;
        return SigilAltarRenderer.turns(state.getValue(SigilAltarBlock.FACING));
    }

    private Vec3 cup(int k) {
        return SigilAltarRenderer.cup(altar, k, turns());
    }

    /** The head of the sigil's path at progress u (0-1): the holder's chest to the ghost, spiralling. */
    private double[] head(double u) {
        return path(u, 0.0, new double[3]);
    }

    private double[] path(double u, double phase, double[] out) {
        Vec3 from = new Vec3(holderX, holderY + 1.2, holderZ);
        Vec3 to = top.add(0.0, GHOST_LIFT + 0.2, 0.0);
        Vec3 ctrl = from.add(to).scale(0.5).add(0.0, 0.7, 0.0);
        double a = 1.0 - u;
        double bx = a * a * from.x + 2 * a * u * ctrl.x + u * u * to.x, by = a * a * from.y + 2 * a * u * ctrl.y + u * u * to.y, bz = a * a * from.z + 2 * a * u * ctrl.z + u * u * to.z;
        double dx = to.x - from.x, dz = to.z - from.z, len = Math.max(1.0E-3, Math.hypot(dx, dz));
        double sx = -dz / len, sz = dx / len;
        double swirl = Math.sin(u * Math.PI * 3.0 + phase) * 0.35 * (1.0 - u), lift = Math.cos(u * Math.PI * 3.0 + phase) * 0.3 * (1.0 - u);
        out[0] = bx + sx * swirl;
        out[1] = by + lift;
        out[2] = bz + sz * swirl;
        return out;
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float pt = draw.partialTick;
        float t = time(pt);
        int colour = ElementFx.colour(offering);
        double turn = turns() * Math.PI / 2.0;
        double groundY = top.y - 1.0 + 0.03;
        // the ring on the ground: fades in over the Call, collapses over the last 10 ticks, shatters on a break
        float ring = Mth.clamp(t / SigilRite.RISE, 0.0F, 1.0F);
        double scale = 1.0;
        if (committed) {
            float c = Mth.clamp((t - (SigilRite.TICKS - COLLAPSE)) / COLLAPSE, 0.0F, 1.0F);
            scale = 1.0 - c * c;
            ring *= (float) (1.0 - c * 0.7);
        }
        if (aborted) ring *= Math.max(0.0F, 1.0F - (sinceAbort + pt) / 8.0F);
        if (ring > 0.0F && scale > 0.02) {
            double half = RING_HALF * scale;
            draw.flat(FxRenderer.DECAL, RING, top.x, groundY, top.z, half, turn, 0.0F, 0.0F, 1.0F, 1.0F, colour, 0.85F * ring);
            for (int k = 0; k < 6; k++) {
                boolean bound = (boundMask() & (1 << k)) != 0;
                boolean incomingNow = !relic && k == element && !committed;
                if (!bound && !incomingNow) continue;
                float pulse = incomingNow ? 0.45F + 0.55F * pulse(pt) : 1.0F;
                double a = Math.toRadians(30 + 60 * k) + turn;
                double r = half * STATION_AT;
                float[] u = ElementFx.glyphU(k);
                draw.flat(FxRenderer.DECAL, ElementFx.GLYPHS_32, top.x + Math.cos(a) * r, groundY + 0.012, top.z + Math.sin(a) * r, half * STATION_HALF * 0.92, a + Math.PI / 2.0,
                        u[0], 0.0F, u[1], 1.0F, 0xFFFFFF, pulse * ring);
            }
        }
        if (aborted) {
            float u = (sinceAbort + pt) / 8.0F;
            if (u < 1.0F) {
                draw.flat(FxRenderer.DECAL, SHATTER, top.x, groundY + 0.02, top.z, RING_HALF * (0.4 + 0.9 * u), turn, 0.0F, 0.0F, 1.0F, 1.0F, colour, 1.0F - u);
            }
            return;
        }
        double lift = lift(pt);
        Vec3 ghost = top.add(0.0, lift, 0.0);
        // the column and the halo round the ghost while it is up
        if (t >= SigilRite.RISE) {
            float fade = Mth.clamp((t - SigilRite.RISE) / 8.0F, 0.0F, 1.0F) * (committed ? Mth.clamp(1.0F - (t - SigilRite.COMMIT) / 6.0F, 0.0F, 1.0F) : 1.0F);
            float scroll = -(age + pt) * 0.04F;
            draw.crossed(FxRenderer.ADDITIVE, COLUMN, top.x, top.y + 0.1, top.z, 0.26, GHOST_LIFT + 0.4, 2, scroll, scroll + 0.9F, colour, 0.7F * fade, 0.1F * fade);
            if (!draw.far) {
                draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), ghost.x, ghost.y + 0.1, ghost.z, 1.0, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, colour, 0.45F * fade);
            }
        }
        // the Draw: the ribbon from the holder's chest into the ghost, the sigil sprite at its head, a thread from the incoming cup
        if (!committed && t >= SigilRite.DRAW) {
            double hu = (t - SigilRite.DRAW) / (SigilRite.COMMIT - SigilRite.DRAW);
            double[] tmp = new double[3];
            for (int i = 0; i < RIBBON_POINTS; i++) {
                double u = Mth.clamp(hu - 0.32 * i / (RIBBON_POINTS - 1), 0.0, 1.0);
                path(u, 0.0, tmp);
                px[i] = tmp[0];
                py[i] = tmp[1];
                pz[i] = tmp[2];
                pu[i] = (float) (u * 6.0 - (age + pt) * 0.1);
                pa[i] = (float) (1.0 - (double) i / RIBBON_POINTS) * 0.95F;
            }
            ResourceLocation tex = SpearRenderTypes.glow("fx/spear/sigil/spiral_ribbon");
            draw.ribbon(FxRenderer.ADDITIVE, tex, px, py, pz, pu, pa, RIBBON_POINTS, 0.2, 0.0F, 1.0F, colour);
            double[] h = head(hu);
            double size = 0.22 * (1.0 - 0.6 * hu);
            if (relic) {
                // the relic's own glyph (its "filled" cell, 16x12) at the head of the draw
                float v0 = offering == SigilRite.FIRST_RELIC ? 0.0F : 0.5F;
                draw.upright(FxRenderer.DARK, RELIC_GLYPHS, h[0], h[1], h[2], size, size * 0.75, 1.0F / 3.0F, v0, 2.0F / 3.0F, v0 + 0.5F, 0xFFFFFF, 1.0F);
            } else {
                float[] g = ElementFx.glyphU(element);
                draw.billboard(FxRenderer.DARK, ElementFx.GLYPHS_16, h[0], h[1], h[2], size, 0.0F, g[0], 0.0F, g[1], 1.0F, 0xFFFFFF, 1.0F);
            }
            if (!draw.far) {
                draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), h[0], h[1], h[2], 0.35, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, colour, 0.55F);
            }
            if (relic) {
                motes.render(draw);
                return;
            }
            Vec3 cup = cup(element);
            Vec3 up = ghost;
            for (int i = 0; i < 3; i++) {
                double f = i / 2.0;
                px[i] = cup.x + (up.x - cup.x) * f + Math.sin((age + pt) * 0.3 + f * 4.0) * 0.05 * f;
                py[i] = cup.y + 0.1 + (up.y - cup.y - 0.1) * f;
                pz[i] = cup.z + (up.z - cup.z) * f + Math.cos((age + pt) * 0.3 + f * 4.0) * 0.05 * f;
                pu[i] = (float) (f * 2.0 - (age + pt) * 0.08);
                pa[i] = 0.8F;
            }
            draw.ribbon(FxRenderer.ADDITIVE, tex, px, py, pz, pu, pa, 3, 0.07, 0.0F, 1.0F, colour);
        }
        // the commit: a ring out to 6 blocks from the altar
        if (committed && sinceCommit < 12) {
            float u = (sinceCommit + pt) / 12.0F;
            float[] f = SpearFxMath.frameU(Math.min(3, (int) (u * 4.0F)), 4);
            draw.flat(FxRenderer.DECAL, SHOCK, top.x, groundY + 0.015, top.z, 6.0 * Math.min(1.0F, u * 1.3F), 0.0, f[0], 0.0F, f[1], 1.0F, colour, 1.0F - u * u);
        }
        motes.render(draw);
    }

    @Override
    public Vec3 centre() {
        return top;
    }

    @Override
    public double radius() {
        return 7.5;
    }

    // ---- the holder's camera: a slight zoom (and, as an option, an orbit) -------------------------------------------------

    private static void onFov(ComputeFovModifierEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !WakingConfig.spearScreenEffects() || BY_ALTAR.isEmpty()) return;
        for (SigilRiteFx rite : BY_ALTAR.values()) {
            if (!rite.holderIsMe() || rite.aborted || rite.age < SigilRite.DRAW) continue;
            float t = rite.committed ? Math.max(0.0F, 1.0F - (rite.sinceCommit) / 8.0F) : Mth.clamp((rite.age - SigilRite.DRAW) / 10.0F, 0.0F, 1.0F);
            event.setNewFovModifier(event.getNewFovModifier() * (1.0F - FOV_CLOSE * t));
        }
    }

    /** Once a client tick: gives the camera back if no rite of the local player runs. */
    private static void onTick(ClientTickEvent.Post event) {
        if (orbitStand == null) return;
        boolean any = false;
        for (SigilRiteFx r : BY_ALTAR.values()) any |= r.holderIsMe() && !r.aborted;
        if (!any || Minecraft.getInstance().level == null) stopOrbit();
    }

    /** {@code sigilRiteCamera}: the camera orbits the altar at 4 blocks while the local player's own rite runs; never turns his own view. */
    private void orbit(Minecraft mc) {
        if (!holderIsMe() || !WakingConfig.sigilRiteCamera() || mc.level == null || mc.player == null) return;
        if (orbitStand == null) {
            orbitStand = new ArmorStand(EntityType.ARMOR_STAND, mc.level);
            orbitBefore = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setCameraEntity(orbitStand);
        }
        double a = Math.toRadians(age * 1.5 + 200.0);
        double x = top.x + Math.cos(a) * 4.0, z = top.z + Math.sin(a) * 4.0, y = top.y + 0.6;
        boolean first = orbitStand.tickCount++ == 0;
        double px = orbitStand.getX(), py = orbitStand.getY(), pz = orbitStand.getZ();
        float pYaw = orbitStand.getYRot(), pPitch = orbitStand.getXRot();
        orbitStand.moveTo(x, y - orbitStand.getEyeHeight(), z, 0.0F, 0.0F);
        orbitStand.xo = orbitStand.xOld = first ? x : px;
        orbitStand.yo = orbitStand.yOld = first ? y - orbitStand.getEyeHeight() : py;
        orbitStand.zo = orbitStand.zOld = first ? z : pz;
        double dx = top.x - x, dz = top.z - z, dy = top.y + 0.7 - y;
        float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
        if (!first) yaw = pYaw + Mth.wrapDegrees(yaw - pYaw);     // continuous, so the turn never lerps the long way round at +-180
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        orbitStand.setYRot(yaw);
        orbitStand.setXRot(pitch);
        orbitStand.yRotO = first ? yaw : pYaw;
        orbitStand.xRotO = first ? pitch : pPitch;
    }

    private static void stopOrbit() {
        if (orbitStand == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (orbitBefore != null) mc.options.setCameraType(orbitBefore);
        orbitStand = null;
        orbitBefore = null;
    }

    /** The turn of an altar's facing in quarter turns (kept here for the renderer's sake). */
    static int turnsOf(Direction facing) {
        return SigilAltarRenderer.turns(facing);
    }
}
