package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ElementRim;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Void Chain (plan 2 section 4.4): a sagging chain of twisted links from the holder's hand to its head. The head flies out at 2.5 blocks a
 * tick and lands on the hook tick; the chain then hangs between the hand and what it holds - a mob (its middle, or a colossus' part), or
 * the hook's point - tightening over 6 ticks (the sag is 0.08 of its length, going to 0). A miss does not hold: the head comes back in
 * {@link SpearMotion#MISS_RETRACT} ticks. It is {@code ceil(length / 0.35)} links (at most 192: a 64-block chain keeps its spacing) of the 0.35-block {@code chain_link}
 * texture, every other one turned a quarter about the chain so that it reads from every side, drawn dark with its emissive edge
 * ({@code chain_link_e}) added; the {@code hook} at the head; two teal sparks a tick at the hook; a small {@code rift_tear} ripple at the
 * contact for 10 ticks; on release a flash and 8 motes and the chain fades in 2 ticks. Everything is drawn from the packet's seed and
 * the live positions of the holder and the target. 2 particles a tick at most.
 *
 * <p>{@code ids} of the packet = [what it found (0 pull, 1 reel, 2 grapple, 3 miss), the target's id, the box that was hit],
 * {@code ticks} = [the hook tick, the charge x 1000], {@code b} = the hook.</p>
 */
public final class ChainFx extends Fx {
    private static final double LINK = 0.35, LINK_HALF_WIDTH = 0.1, SAG = 0.08;
    private static final int MAX_LINKS = 192, HARD_CAP = 120, SLACK_TICKS = 6, TEAR_TICKS = 10, SPARKS = 2, RELEASE_MOTES = 8, FADE = 2;
    private static final ResourceLocation LINK_TEX = SpearRenderTypes.tex("fx/spear/chain_link");
    private static final ResourceLocation LINK_EDGE = SpearRenderTypes.tex("fx/spear/chain_link_e");
    private static final ResourceLocation HOOK_TEX = SpearRenderTypes.tex("fx/spear/hook");
    private static final ResourceLocation TEAR = SpearRenderTypes.tex("fx/spear/rift_tear");
    /** The tear's frame on each of the 10 ticks of the contact ripple (open, hold, close). */
    private static final int[] TEAR_FRAMES = {0, 0, 1, 2, 3, 3, 4, 5, 6, 7};

    private final int holderId, mode, targetId, box, hookTick;
    private final Vec3 hook;
    private final long seed;
    /** The elements on the Chain (the top bits of the packet's seed): the rim of its head; 0 draws exactly what round 2 drew. */
    private final int mask;
    private Entity holder;
    private int waited, gone, releasedAge = -1;
    private boolean released;
    private Vec3 lastStart;

    public ChainFx(SpearFx fx) {
        this.holderId = fx.entityId();
        this.mode = fx.ids().length > 0 ? fx.ids()[0] : 3;
        this.targetId = fx.ids().length > 1 ? fx.ids()[1] : -1;
        this.box = fx.ids().length > 2 ? fx.ids()[2] : 0;
        this.hookTick = fx.ticks().length > 0 ? Math.max(1, fx.ticks()[0]) : 1;
        this.hook = fx.b();
        this.seed = fx.seed();
        this.mask = SpearFx.elementsOf(fx.seed());
        this.lastStart = fx.a();
        this.age = -1;
    }

    /** The server let the chain go: it flashes at the head, and fades. */
    public void release() {
        released = true;
    }

    public int holderId() {
        return holderId;
    }

    @Override
    public boolean tick() {
        holder = entity(holderId);
        if ((holder == null || holder.isRemoved()) && !released) {
            // the holder left (or was never here): wait for him a moment, then let the chain go at the hook
            holder = null;
            if (age < 0 && waited < ENTITY_WAIT) {
                waited++;
                return true;
            }
            if (++gone > ENTITY_WAIT) released = true;
        } else if (holder != null) {
            gone = 0;
        }
        age++;
        if (age > HARD_CAP) return false;
        Vec3 start = start(1.0F);
        Vec3 head = head(1.0F, start);
        if (released && releasedAge < 0) {
            releasedAge = 0;
            Vec3 at = holder == null ? hook : head;
            SpearFxClient.particle(WakingParticles.flash(LILAC, 1.5F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
            RandomSource shape = RandomSource.create(seed + 77L);
            for (int i = 0; i < SpearFxClient.budget(RELEASE_MOTES); i++) {
                SpearFxClient.particle(WakingParticles.voidMote(i % 3 == 0 ? TEAL : VIOLET, 0.3F), at.x, at.y, at.z,
                        (shape.nextDouble() - 0.5) * 0.2, 0.03 + shape.nextDouble() * 0.05, (shape.nextDouble() - 0.5) * 0.2);
            }
            return true;
        }
        if (releasedAge >= 0) return ++releasedAge <= FADE;
        if (mode == 3) return age < hookTick + SpearMotion.MISS_RETRACT;
        if (age == hookTick) {
            SpearFxClient.particle(WakingParticles.flash(LILAC, 1.0F), head.x, head.y, head.z, 0.0, 0.0, 0.0);
        }
        if (age >= hookTick) {
            RandomSource shape = RandomSource.create(seed + age * 31L);
            for (int i = 0; i < SpearFxClient.budget(SPARKS); i++) {
                SpearFxClient.particle(WakingParticles.spark(TEAL, 0.25F), head.x + (shape.nextDouble() - 0.5) * 0.3, head.y + (shape.nextDouble() - 0.5) * 0.3,
                        head.z + (shape.nextDouble() - 0.5) * 0.3, 0.0, 0.02, 0.0);
            }
        }
        return true;
    }

    /** Where the chain leaves the holder: a little ahead of his eye and below it, where the spear's tip is. */
    private Vec3 start(float pt) {
        if (holder != null) {
            lastStart = holder.getEyePosition(pt).add(holder.getViewVector(pt).scale(0.8)).add(0.0, -0.3, 0.0);
        }
        return lastStart;
    }

    /** The target's place now, interpolated; null when the chain is not on a mob. */
    private Vec3 attach(float pt, Vec3 from) {
        if (targetId < 0 || (mode != 0 && mode != 1)) return hook;
        Entity found = entity(targetId);
        if (found instanceof LivingEntity living && !found.isRemoved()) {
            Vec3 shift = found.getPosition(pt).subtract(found.position());
            if (mode == 1) {
                List<AABB> boxes = SpearSkills.hitBoxes(living);
                return boxes.get(Math.min(Math.max(box, 0), boxes.size() - 1)).getCenter().add(shift);
            }
            return SpearSkills.aimPoint(living, from).add(shift);
        }
        return hook;
    }

    /** The head of the chain: in flight to the hook, then on what it holds, or - after a miss - coming back. */
    private Vec3 head(float pt, Vec3 start) {
        double t = age + pt;
        if (t < hookTick) return start.lerp(hook, Math.min(1.0, Math.max(0.0, (t + 0.5) / hookTick)));
        if (mode == 3) return hook.lerp(start, Math.min(1.0, (t - hookTick) / SpearMotion.MISS_RETRACT));
        return attach(pt, start);
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float pt = draw.partialTick;
        Vec3 start = start(pt);
        Vec3 head = head(pt, start);
        float t = age + pt;
        float fade = releasedAge >= 0 ? Math.max(0.0F, 1.0F - (releasedAge + pt) / FADE) : 1.0F;
        double length = start.distanceTo(head);
        if (length < 0.05 || fade <= 0.0F) return;
        float slack = t < hookTick || mode == 3 ? 1.0F : Math.max(0.0F, 1.0F - (t - hookTick) / SLACK_TICKS);
        Vec3 dir = head.subtract(start).normalize();
        // the sag lifts from the straight line by 0.08 of the length, twice as much in the middle
        Vec3 lift = new Vec3(0.0, -SAG * length * slack, 0.0);
        Vec3 side1 = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (side1.lengthSqr() < 1.0E-6) side1 = dir.cross(new Vec3(1.0, 0.0, 0.0));
        side1 = side1.normalize();
        links(draw, start, head, slack, fade, LINK_HALF_WIDTH);
        // the hook: a head 0.5 across, along the chain's last stretch, two crossed quads; the element's rim on it is the additive layer
        if (draw.pass == FxRenderer.DARK || (draw.pass == FxRenderer.ADDITIVE && mask != 0 && !draw.far)) {
            Vec3 end = start.lerp(head, Math.max(0.0, 1.0 - 0.5 / length)).add(lift.scale(4.0 * (1.0 - 0.5 / length) * (0.5 / length)));
            Vec3 d = head.subtract(end);
            d = d.lengthSqr() < 1.0E-9 ? dir : d.normalize();
            Vec3 p1 = d.cross(new Vec3(0.0, 1.0, 0.0));
            p1 = p1.lengthSqr() < 1.0E-6 ? side1 : p1.normalize();
            Vec3 p2 = d.cross(p1).normalize();
            Vec3 c = head.subtract(d.scale(0.2));
            if (draw.pass == FxRenderer.DARK) {
                quad(draw, FxRenderer.DARK, HOOK_TEX, c, d, p1, 0.3, 0.25, WHITE, fade);
                quad(draw, FxRenderer.DARK, HOOK_TEX, c, d, p2, 0.3, 0.25, WHITE, fade);
            } else {
                ElementRim.hook(draw, mask, c.x, c.y, c.z, d.x, d.y, d.z, p1.x, p1.y, p1.z, 0.3, 0.25, ElementRim.ALPHA * fade);
                ElementRim.hook(draw, mask, c.x, c.y, c.z, d.x, d.y, d.z, p2.x, p2.y, p2.z, 0.3, 0.25, ElementRim.ALPHA * fade);
            }
        }
        // the contact ripple: a small tear opens and shuts on what it bit into
        int since = (int) (t - hookTick);
        if (mode != 3 && since >= 0 && since < TEAR_TICKS && releasedAge < 0) {
            float[] u = SpearFxMath.frameU(TEAR_FRAMES[since], SpearFxMath.TEAR_FRAMES);
            draw.upright(FxRenderer.DARK, TEAR, head.x, head.y, head.z, 0.22, 0.45, u[0], 0.0F, u[1], 1.0F, WHITE, 1.0F);
            if (!draw.far) draw.upright(FxRenderer.ADDITIVE, TEAR, head.x, head.y, head.z, 0.25, 0.47, u[0], 0.0F, u[1], 1.0F, TEAL, 0.6F);
            if (!draw.far) ElementRim.tear(draw, mask, head.x, head.y, head.z, 0.25, 0.47, u[0], u[1], ElementRim.ALPHA);
        }
    }

    /**
     * The links of a chain between {@code start} and {@code head}: {@code slack} 1 sags by 0.08 of the length, 0 hangs straight; {@code fade} is
     * the alpha; {@code width} the half width of a link (the chain's own {@link #LINK_HALF_WIDTH}, or a thinner one for a group's extras).
     */
    static void links(FxRenderer.Draw draw, Vec3 start, Vec3 head, float slack, float fade, double width) {
        if (draw.pass != FxRenderer.DARK && draw.pass != FxRenderer.ADDITIVE) return;
        boolean dark = draw.pass == FxRenderer.DARK;
        if (!dark && draw.far) return;                                      // the emissive edge is the second glow layer: far away only the dark links
        double length = start.distanceTo(head);
        if (length < 0.05) return;
        int n = Math.min(MAX_LINKS, Math.max(1, (int) Math.ceil(length / LINK)));
        Vec3 dir = head.subtract(start).normalize();
        Vec3 lift = new Vec3(0.0, -SAG * length * slack, 0.0);
        Vec3 side1 = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (side1.lengthSqr() < 1.0E-6) side1 = dir.cross(new Vec3(1.0, 0.0, 0.0));
        side1 = side1.normalize();
        Vec3 side2 = dir.cross(side1).normalize();
        double halfLink = length / n * 0.5;
        for (int i = 0; i < n; i++) {
            double u0 = i / (double) n, u1 = (i + 1) / (double) n;
            Vec3 a = start.lerp(head, u0).add(lift.scale(4.0 * u0 * (1.0 - u0)));
            Vec3 b = start.lerp(head, u1).add(lift.scale(4.0 * u1 * (1.0 - u1)));
            Vec3 along = b.subtract(a);
            Vec3 d = along.lengthSqr() < 1.0E-9 ? dir : along.normalize();
            Vec3 s = (i & 1) == 0 ? side1 : side2;
            // a link follows the chain's own direction; its sides stay perpendicular to it
            Vec3 perp = s.subtract(d.scale(s.dot(d)));
            perp = perp.lengthSqr() < 1.0E-9 ? side1 : perp.normalize();
            Vec3 c = a.add(b).scale(0.5);
            quad(draw, dark ? FxRenderer.DARK : FxRenderer.ADDITIVE, dark ? LINK_TEX : LINK_EDGE, c, d, perp, halfLink * 1.15, width,
                    WHITE, dark ? fade : 0.85F * fade);
        }
    }

    /** Where the chain's head is now (the hook's point once it has landed), for the group's thinner chains to start from. */
    Vec3 headAt(float pt) {
        return head(pt, start(pt));
    }

    boolean isReleased() {
        return released;
    }

    /**
     * An overcharged chain's group (round 3 plan 3.7, CHAIN_GROUP: {@code ids} the extra targets the server pulled, {@code ticks[0]} the hook
     * tick): a thinner chain (60 % of the width) from the main chain's head to each extra, drawn while the main chain holds, and let go with it.
     * It lasts {@link #LIFE} ticks at most, and 2 ticks to fade.
     */
    public static final class Group extends Fx {
        private static final int LIFE = 40;
        private static final double THIN = 0.6;
        private final int holderId;
        private final int[] ids;
        private final Vec3 hook;
        private ChainFx main;
        private int fading = -1;

        public Group(SpearFx fx, ChainFx main) {
            this.holderId = fx.entityId();
            this.ids = fx.ids().clone();
            this.hook = fx.a();
            this.main = main;
            this.age = -1;
        }

        public int holderId() {
            return holderId;
        }

        @Override
        public boolean tick() {
            age++;
            if (fading < 0 && (age >= LIFE || (main != null && main.isReleased()))) fading = 0;
            if (fading >= 0) return ++fading <= FADE;
            return true;
        }

        @Override
        public void render(FxRenderer.Draw draw) {
            if (age < 0) return;
            float pt = draw.partialTick;
            Vec3 from = main != null ? main.headAt(pt) : hook;
            float fade = fading >= 0 ? Math.max(0.0F, 1.0F - (fading + pt) / FADE) : 1.0F;
            if (fade <= 0.0F) return;
            float slack = Math.max(0.0F, 1.0F - (age + pt) / SLACK_TICKS);
            for (int id : ids) {
                Entity found = entity(id);
                if (!(found instanceof LivingEntity living) || found.isRemoved()) continue;
                Vec3 shift = found.getPosition(pt).subtract(found.position());
                links(draw, from, SpearSkills.aimPoint(living, from).add(shift), slack, fade, LINK_HALF_WIDTH * THIN);
            }
        }

        @Override
        public Vec3 centre() {
            return hook;
        }

        @Override
        public double radius() {
            return SpearMotion.CHAIN_GROUP_RADIUS * 3.0 + 4.0;
        }
    }

    /** A quad centred on {@code c}, {@code halfLen} along {@code d} (the texture's V) and {@code halfWidth} along {@code s} (its U). */
    private static void quad(FxRenderer.Draw draw, int kind, ResourceLocation tex, Vec3 c, Vec3 d, Vec3 s, double halfLen, double halfWidth, int rgb, float alpha) {
        double dx = d.x * halfLen, dy = d.y * halfLen, dz = d.z * halfLen, sx = s.x * halfWidth, sy = s.y * halfWidth, sz = s.z * halfWidth;
        draw.quad(kind, tex, c.x - dx - sx, c.y - dy - sy, c.z - dz - sz, c.x + dx - sx, c.y + dy - sy, c.z + dz - sz,
                c.x + dx + sx, c.y + dy + sy, c.z + dz + sz, c.x - dx + sx, c.y - dy + sy, c.z - dz + sz,
                0.0F, 0.0F, 1.0F, 1.0F, rgb, alpha, alpha, alpha, alpha);
    }

    @Override
    public Vec3 centre() {
        Vec3 s = lastStart == null ? hook : lastStart;
        return s.lerp(hook, 0.5);
    }

    @Override
    public double radius() {
        Vec3 s = lastStart == null ? hook : lastStart;
        return s.distanceTo(hook) * 0.5 + 3.0;
    }
}
