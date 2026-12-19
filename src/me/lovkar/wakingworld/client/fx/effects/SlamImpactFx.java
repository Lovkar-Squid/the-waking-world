package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ElementRim;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Sky Slam's impact (plan 2 section 4.5; SLAM_IMPACT: {@code a} the place, {@code b} = (radius, fall bonus, height of the leap)):
 * a 128-pixel flash; a {@code shock_ring} decal running out over 10 ticks to a block past the radius; 8 to 12 fissures (more with a big
 * fall) of 2.5 to 5 blocks radiating over the ground's top faces, each a dark crack with its glowing twin laid 2 to 3 slices along it, the glow
 * flaring twice (about ticks 5 and 20) and everything fading over 50 ticks; the debris of up to 4 of the blocks under it; and 120 motes
 * and 40 sparks over its first 3 ticks (80, 50 and 30). In water (radius 3) there is the ring and the particles but no cracks.
 *
 * <p>The ground under the cracks is read once, when this is made - loaded chunks only, the top face of a solid block within 2 blocks of
 * the impact - so nothing reads the world per frame. Minimal particles: no motes, sparks or debris, the geometry still draws.</p>
 */
public final class SlamImpactFx extends Fx {
    private static final int RING_TICKS = 10, LIFE = 50, MAX_FISSURES = 12;
    private static final int[] MOTES = {60, 38, 22}, SPARKS = {20, 12, 8};
    private static final double MIN_LEN = 2.5, MAX_LEN = 5.0, DARK_LIFT = 0.04, GLOW_LIFT = 0.02;
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");
    private static final ResourceLocation[] CRACK = new ResourceLocation[4], GLOW = new ResourceLocation[4];

    static {
        for (int i = 0; i < 4; i++) {
            CRACK[i] = SpearRenderTypes.tex("fx/spear/fissure_" + i);
            GLOW[i] = SpearRenderTypes.tex("fx/spear/fissure_glow_" + i);
        }
    }

    private final Vec3 at;
    private final double radius;
    private final long seed;
    private final int bonus;
    /** The elements on the Slam (the top bits of the packet's seed): the rim of its impact ring; 0 draws exactly what round 2 drew. */
    private final int mask;
    private final boolean water;
    // one fissure each: its direction, length, the variant of its texture, and the ground height at each slice edge (NaN: none found)
    private final double[] dirX, dirZ, len;
    private final int[] variant;
    private final double[][] ground;
    private int fissures;

    public SlamImpactFx(SpearFx fx) {
        this.at = fx.a();
        this.radius = fx.b().x > 0.0 ? fx.b().x : 6.0;
        this.bonus = (int) Math.round(fx.b().y);
        this.seed = fx.seed();
        this.mask = SpearFx.elementsOf(fx.seed());
        // an overcharged impact is 9 on land and 4.5 in water: the plain "under 4.5" rule would draw land fissures for that water slam
        this.water = SpearMotion.slamWater(radius, SpearFx.isOver(fx.seed()));
        this.dirX = new double[MAX_FISSURES];
        this.dirZ = new double[MAX_FISSURES];
        this.len = new double[MAX_FISSURES];
        this.variant = new int[MAX_FISSURES];
        this.ground = new double[MAX_FISSURES][4];
        this.age = -1;
        if (!water) layFissures();
    }

    private static int slices(double length) {
        return length > 3.5 ? 3 : 2;
    }

    /** Eight to twelve cracks round the impact, and the ground each crosses, read once. */
    private void layFissures() {
        RandomSource shape = RandomSource.create(seed ^ 0x51AB5L);
        int n = Math.min(MAX_FISSURES, 8 + (int) Math.round(Math.min(6, Math.max(0, bonus)) * 2.0 / 3.0));
        ClientLevel level = Minecraft.getInstance().level;
        for (int i = 0; i < n; i++) {
            double a = (i + (shape.nextDouble() - 0.5) * 0.6) * Math.PI * 2.0 / n;
            dirX[i] = Math.cos(a);
            dirZ[i] = Math.sin(a);
            len[i] = (MIN_LEN + shape.nextDouble() * (MAX_LEN - MIN_LEN)) * (radius > SpearMotion.SLAM_RADIUS ? radius / SpearMotion.SLAM_RADIUS : 1.0);   // an overcharged slam (9) cracks half as far again
            variant[i] = shape.nextInt(4);
            int s = slices(len[i]);
            for (int j = 0; j <= s; j++) {
                double r = len[i] * j / s;
                ground[i][j] = groundAt(level, at.x + dirX[i] * r, at.z + dirZ[i] * r);
            }
        }
        fissures = n;
    }

    /** The top face of the highest solid block within 2 blocks of the impact at (x, z), or NaN (not loaded, none). */
    private double groundAt(ClientLevel level, double x, double z) {
        if (level == null) return Double.NaN;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.hasChunkAt(new BlockPos(bx, (int) at.y, bz))) return Double.NaN;
        for (int by = (int) Math.floor(at.y) + 2; by >= (int) Math.floor(at.y) - 2; by--) {
            BlockPos pos = new BlockPos(bx, by, bz);
            BlockState state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty()) return Double.NaN;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) return by + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    @Override
    public boolean tick() {
        age++;
        RandomSource shape = RandomSource.create(seed + age * 131L);
        if (age == 0) {
            SpearFxClient.particle(WakingParticles.flash(WHITE, 5.0F), at.x, at.y + 0.3, at.z, 0.0, 0.0, 0.0);
            debris(shape);
        }
        if (age < MOTES.length) {
            int motes = SpearFxClient.budget(MOTES[age]), sparks = SpearFxClient.budget(SPARKS[age]);
            for (int i = 0; i < motes; i++) {
                double a = shape.nextDouble() * Math.PI * 2.0, s = 0.15 + shape.nextDouble() * 0.5;
                SpearFxClient.particle(WakingParticles.voidMote(i % 3 == 0 ? WHITE : TITAN, 0.4F), at.x, at.y + 0.1, at.z,
                        Math.cos(a) * s, 0.05 + shape.nextDouble() * 0.2, Math.sin(a) * s);
            }
            for (int i = 0; i < sparks; i++) {
                double a = shape.nextDouble() * Math.PI * 2.0, s = 0.2 + shape.nextDouble() * 0.5;
                SpearFxClient.particle(WakingParticles.spark(i % 2 == 0 ? LILAC : WHITE, 0.3F), at.x, at.y + 0.2, at.z,
                        Math.cos(a) * s, 0.1 + shape.nextDouble() * 0.3, Math.sin(a) * s);
            }
        }
        return age < (water ? RING_TICKS + 2 : LIFE);
    }

    /** The debris of up to 4 blocks under the impact (2 at Decreased particles, none at Minimal), through the engine's own block effect. */
    private void debris(RandomSource shape) {
        int n = Math.min(4, SpearFxClient.budget(4));
        Minecraft mc = Minecraft.getInstance();
        if (n <= 0 || mc.level == null) return;
        for (int i = 0; i < n; i++) {
            double a = (i + shape.nextDouble() * 0.5) * Math.PI * 2.0 / n, r = i == 0 ? 0.0 : 1.5 + shape.nextDouble();
            BlockPos pos = BlockPos.containing(at.x + Math.cos(a) * r, at.y - 0.5, at.z + Math.sin(a) * r);
            BlockState state = mc.level.getBlockState(pos);
            if (!state.isAir() && state.getFluidState().isEmpty()) mc.particleEngine.destroy(pos, state);
        }
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float t = age + draw.partialTick;
        // the ring: four frames over 10 ticks, out to a block past the radius, fading in its last four
        if (t < RING_TICKS) {
            double grow = SpearFxMath.quadratic(0.0, radius * 0.9, radius + 1.0, t / RING_TICKS);
            float alpha = Math.min(1.0F, (RING_TICKS - t) / 4.0F);
            float[] u = SpearFxMath.frameU(Math.min(3, (int) (t / 2.5F)), 4);
            draw.flat(FxRenderer.DECAL, RING, at.x, at.y + 0.05, at.z, grow, t * 0.05, u[0], 0.0F, u[1], 1.0F, TITAN, alpha);
            if (!draw.far) draw.flat(FxRenderer.DECAL, RING, at.x, at.y + 0.06, at.z, grow * 0.8, -t * 0.05, u[0], 0.0F, u[1], 1.0F, WHITE, alpha * 0.6F);
            // the element's rim round the outer ring (two elements: its two halves, turning with it); nothing for a spear with none
            if (!draw.far) ElementRim.ring(draw, mask, at.x, at.y + 0.05, at.z, grow, t * 0.05, u[0], u[1], alpha * ElementRim.ALPHA);
        }
        if (water || fissures == 0) return;
        float fade = t < 6.0F ? 1.0F : Math.max(0.0F, 1.0F - (t - 6.0F) / (LIFE - 6.0F));
        // the glow flares twice, and in between smoulders
        float flare = Math.max(bump(t, 5.0F, 3.0F), bump(t, 20.0F, 4.0F));
        float glow = fade * (0.3F + 0.7F * flare);
        for (int i = 0; i < fissures; i++) fissure(draw, i, fade, glow);
    }

    private static float bump(float t, float centre, float width) {
        float x = (t - centre) / width;
        return (float) Math.exp(-x * x);
    }

    /** One crack: 2-3 slices along it, each a quad over the ground's height there, the dark crack and then its glow. */
    private void fissure(FxRenderer.Draw draw, int i, float fade, float glow) {
        int s = slices(len[i]);
        double half = len[i] * 0.5, px = -dirZ[i] * half, pz = dirX[i] * half;
        for (int j = 0; j < s; j++) {
            double y0 = ground[i][j], y1 = ground[i][j + 1];
            if (Double.isNaN(y0) || Double.isNaN(y1)) continue;
            double r0 = len[i] * j / s, r1 = len[i] * (j + 1) / s;
            double x0 = at.x + dirX[i] * r0, z0 = at.z + dirZ[i] * r0, x1 = at.x + dirX[i] * r1, z1 = at.z + dirZ[i] * r1;
            float u0 = (float) (r0 / len[i]), u1 = (float) (r1 / len[i]);
            if (!draw.far) {
                draw.quad(FxRenderer.DARK, CRACK[variant[i]], x0 - px, y0 + DARK_LIFT, z0 - pz, x0 + px, y0 + DARK_LIFT, z0 + pz,
                        x1 + px, y1 + DARK_LIFT, z1 + pz, x1 - px, y1 + DARK_LIFT, z1 - pz, u0, 0.0F, u1, 1.0F, WHITE, fade, fade, fade, fade);
            }
            draw.quad(FxRenderer.DECAL, GLOW[variant[i]], x0 - px, y0 + GLOW_LIFT, z0 - pz, x0 + px, y0 + GLOW_LIFT, z0 + pz,
                    x1 + px, y1 + GLOW_LIFT, z1 + pz, x1 - px, y1 + GLOW_LIFT, z1 - pz, u0, 0.0F, u1, 1.0F, TITAN, glow, glow, glow, glow);
        }
    }

    @Override
    public Vec3 centre() {
        return at;
    }

    @Override
    public double radius() {
        return radius + 6.0;
    }
}
