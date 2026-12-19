package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ChargeRing;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearReach;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * The charge markers (round 3 plan 3.2, R3f): while the local player draws the Void Dash, the Void Chain or the Rift Throw, a guide to where it will
 * go, drawn each frame from a point worked out each tick by the same rules the server uses at the release. Holder only, and only with the client key
 * {@code spearChargeMarkers}. The Volley and the Slam get none. A guide, not a promise: the server decides.
 * <ul>
 * <li><b>Dash:</b> a ring decal at the end of {@code Dash.plan(f)} (the very plan the release moves him by) and a faint line to it.</li>
 * <li><b>Chain:</b> a hook glyph where the ray from the eye (the chain's range at {@code f}, cut at the first 16-block segment that is not loaded) meets
 * the nearest entity the spear may hit, or else the first block; nothing when it finds none.</li>
 * <li><b>Rift:</b> the throw flown tick by tick with {@code SpearMotion.riftGravity(f)} and the throw's speed, at most {@code riftMaxFlight} (47 at full
 * charge) steps and one block clip a step; a ring decal where it lands, or a small rift glyph where the path limit (or ground that is not loaded)
 * ends it in mid air. The holder's own momentum is left out: a guide must not wobble as he walks.</li>
 * </ul>
 * One instance lives while the hold does ({@link #update} keeps it alive for two more ticks, {@link #stop} ends it); it has no state of its own beyond the
 * last point worked out.
 */
public final class ChargeMarkersFx extends Fx {
    private enum Kind {
        NONE, DASH, CHAIN, LAND, AIR
    }

    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");
    private static final ResourceLocation HOOK = SpearRenderTypes.tex("fx/spear/hook");
    private static final double RING_RADIUS = 0.8, HOOK_HALF = 0.3, GLYPH_HALF = 0.55;
    /** The path of the rift throw is flown at most this many steps ({@code riftMaxFlight} at full charge); a bound on the work a tick. */
    public static final int MAX_STEPS = 47;

    private static ChargeMarkersFx live;
    /** The gravity solved last, by its charge and range (the bisection runs 30 landings: not every tick). */
    private static float gravityF = Float.NaN;
    private static double gravityFull = Double.NaN, gravityValue;

    private Kind kind = Kind.NONE;
    private Vec3 from = Vec3.ZERO, at = Vec3.ZERO;
    private int colour = TITAN;
    private int ttl = 2;

    private ChargeMarkersFx() {
    }

    // ---- driven by the client's tick ---------------------------------------------------------------------------------------

    /** The marker for this tick's hold: worked out, and kept up for two more ticks. */
    public static void update(ClientLevel level, LocalPlayer me, ChargeRing.Charge c) {
        Kind kind = Kind.NONE;
        Vec3 from = Vec3.ZERO, at = Vec3.ZERO;
        if (c.f() >= 0.0F) {
            try {
                switch (c.ability()) {
                    case DASH -> {
                        Dash.Plan plan = Dash.plan(level, me, c.f0());
                        if (plan.length() >= SpearMotion.MIN_DASH) {
                            kind = Kind.DASH;
                            from = plan.start().add(0.0, 0.15, 0.0);
                            at = plan.end();
                        }
                    }
                    case CHAIN -> {
                        Vec3 hit = chainPoint(level, me, c.f0());
                        if (hit != null) {
                            kind = Kind.CHAIN;
                            at = hit;
                        }
                    }
                    case RIFT -> {
                        Vec3[] end = riftEnd(level, me, c.f0());
                        kind = end[1] != null ? Kind.LAND : Kind.AIR;
                        at = end[0];
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException e) {
                kind = Kind.NONE;                                                // a guide never breaks a tick
            }
        }
        if (live == null || live.ttl <= 0) {
            live = new ChargeMarkersFx();
            if (!SpearFxClient.add(live, true)) {
                live = null;
                return;
            }
        }
        live.kind = kind;
        live.from = from;
        live.at = at;
        live.colour = c.ability().accent();
        live.ttl = 2;
    }

    /** The hold ended (or the markers were switched off): the marker goes. */
    public static void stop() {
        if (live != null) live.ttl = 0;
        live = null;
    }

    // ---- where things land -----------------------------------------------------------------------------------------------

    /**
     * Where the chain's ray meets what it hooks, or null for a miss: the same range ({@code chainRange(f, spearChainRangeFull)}), the same reach cut
     * at the first 16-block segment that is not loaded, the nearest entity a spear may hit (its box widened by the chain's pick, a colossus' parts
     * included) nearer than the first block, else that block.
     */
    static Vec3 chainPoint(ClientLevel level, LocalPlayer me, float f) {
        Vec3 eye = me.getEyePosition();
        Vec3 dir = me.getLookAngle().normalize();
        double range = SpearMotion.chainRange(f, WakingConfig.spearChainRangeFull());
        double usable = 0.0;
        while (usable < range - 1.0E-9) {
            double next = Math.min(range, usable + SpearMotion.CHAIN_SEGMENT);
            if (!SpearReach.loaded(level, BlockPos.containing(eye.add(dir.scale(next))))) break;
            usable = next;
        }
        Vec3 end = eye.add(dir.scale(usable));
        BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
        boolean blocked = block.getType() == HitResult.Type.BLOCK;
        double reach = blocked ? eye.distanceTo(block.getLocation()) : usable;
        Vec3 stop = eye.add(dir.scale(reach));
        double best = reach + 1.0E-9;
        Vec3 point = null;
        AABB area = new AABB(eye, stop).inflate(SpearMotion.CHAIN_PICK + 1.0);
        for (Entity e : level.getEntities(me, area, x -> true)) {
            LivingEntity living = SpearTargets.livingOf(e);
            if (living == null || living == me || SpearTargets.roleOf(living, me) == SpearTargets.Role.NONE) continue;
            for (AABB box : SpearSkills.hitBoxes(living)) {
                AABB fat = box.inflate(SpearMotion.CHAIN_PICK);
                Optional<Vec3> hit = fat.contains(eye) ? Optional.of(eye) : fat.clip(eye, stop);
                if (hit.isEmpty()) continue;
                double d = eye.distanceTo(hit.get());
                if (d < best) {
                    best = d;
                    point = hit.get();
                }
            }
        }
        if (point != null) return point;
        return blocked ? block.getLocation() : null;
    }

    /** {@code SpearMotion.riftGravity} for this charge, solved once per distinct charge. */
    private static double gravity(float f, double full) {
        if (f != gravityF || full != gravityFull) {
            gravityValue = SpearMotion.riftGravity(f, full);
            gravityF = f;
            gravityFull = full;
        }
        return gravityValue;
    }

    /**
     * The end of the Rift Throw's flight at charge {@code f}: [point, block-hit-or-null]; the second is non-null when a block stopped it (the ring goes
     * there) and null when the path limit, or ground that is not loaded, ended it in mid air (the rift glyph goes there). The flight is the entity's own
     * step: move, drag 0.99, then gravity; one {@code level.clip} a step, at most {@link #MAX_STEPS}.
     */
    static Vec3[] riftEnd(ClientLevel level, LocalPlayer me, float f) {
        double full = WakingConfig.spearRiftRangeFull();
        double g = f <= 0.0F ? SpearMotion.RIFT_GRAVITY : gravity(f, full);
        double speed = f <= 0.0F ? ThrownTitanSpear.SPEED : SpearMotion.riftSpeed(f);
        int steps = Math.min(MAX_STEPS, f <= 0.0F ? 30 : SpearMotion.riftMaxFlight(f, full));
        Vec3 pos = new Vec3(me.getX(), me.getEyeY() - 0.1, me.getZ());
        Vec3 motion = me.getLookAngle().normalize().scale(speed);
        for (int i = 0; i < steps; i++) {
            Vec3 next = pos.add(motion);
            if (!SpearReach.loaded(level, BlockPos.containing(next))) return new Vec3[]{pos, null};
            BlockHitResult hit = level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
            if (hit.getType() == HitResult.Type.BLOCK) return new Vec3[]{hit.getLocation(), hit.getLocation()};
            pos = next;
            motion = motion.scale(ThrownTitanSpear.DRAG).add(0.0, -g, 0.0);
        }
        return new Vec3[]{pos, null};
    }

    // ---- the effect ------------------------------------------------------------------------------------------------------------

    @Override
    public boolean tick() {
        age++;
        return --ttl > 0;
    }

    @Override
    public void discard() {
        ttl = 0;
        if (live == this) live = null;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (kind == Kind.NONE || ttl <= 0) return;
        float pulse = 0.75F + 0.25F * (float) Math.sin((age + draw.partialTick) * 0.4);
        switch (kind) {
            case DASH -> {
                // a faint line from his feet to the end, and the ring where he will stand
                double[] xs = {from.x, at.x}, ys = {from.y, at.y + 0.15}, zs = {from.z, at.z};
                double len = from.distanceTo(at);
                float[] us = {0.0F, (float) (len * 0.5)}, alphas = {0.0F, 0.34F};
                draw.ribbon(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/ribbon_void"), xs, ys, zs, us, alphas, 2, 0.06, 0.0F, 1.0F, colour);
                ring(draw, at, colour, pulse);
            }
            case CHAIN -> {
                // the hook glyph: the hook's head facing the camera over a soft glow
                draw.billboard(FxRenderer.DARK, HOOK, at.x, at.y, at.z, HOOK_HALF, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, 0.9F);
                draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), at.x, at.y, at.z, HOOK_HALF * 2.0, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, colour, 0.5F * pulse);
            }
            case LAND -> ring(draw, at, colour, pulse);
            case AIR -> {
                // the path limit ends it in the air: a small rift glyph (the dash's small rift disc, facing the camera)
                draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/rift_small"), at.x, at.y, at.z, GLYPH_HALF, (age + draw.partialTick) * 0.08F,
                        0.0F, 0.0F, 1.0F, 1.0F, colour, 0.8F * pulse);
            }
            default -> {
            }
        }
    }

    /** A ring decal lying at {@code p}: one frame of the shock ring, turning slowly. */
    private void ring(FxRenderer.Draw draw, Vec3 p, int rgb, float pulse) {
        float[] u = SpearFxMath.frameU(1, 4);
        draw.flat(FxRenderer.DECAL, RING, p.x, p.y + 0.05, p.z, RING_RADIUS, (age + draw.partialTick) * 0.05, u[0], 0.0F, u[1], 1.0F, rgb, 0.7F * pulse);
    }

    @Override
    public Vec3 centre() {
        return kind == Kind.DASH ? from.add(at).scale(0.5) : at;
    }

    @Override
    public double radius() {
        return kind == Kind.DASH ? from.distanceTo(at) * 0.5 + 2.0 : 2.0;
    }
}
