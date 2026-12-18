package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Sky Slam in the air (plan 2 section 4.5), from the release to the impact, following the leaper:
 * <ul>
 * <li>LIFT (ticks 1-12): a column of V-scrolling light round him (two crossed planes, radius 0.7, in over 2 ticks and out by the end of the
 * hang), and white motes rising;</li>
 * <li>HANG (13-16): 30 motes converge on the spear's tip over his head;</li>
 * <li>DIVE (17 on): a streak behind him, white at first and then Titan violet (a ribbon of his last 12 places), and motes in the two colours.</li>
 * </ul>
 * The impact is {@link SlamImpactFx}; the engine takes this one away when the server's SLAM_IMPACT comes, or when the use is refused. The
 * local player's own begins at the release (predicted), everyone else's at the server's SLAM_START. 8 particles a tick at most.
 */
public final class SlamFx extends Fx {
    private static final double COLUMN_RADIUS = 0.7, COLUMN_HEIGHT = 3.4;
    private static final int HISTORY = 12, COLUMN_IN = 2;
    /** The hang's 30 motes over its 4 ticks. */
    private static final int[] HANG_MOTES = {8, 8, 7, 7};
    private static final ResourceLocation COLUMN = SpearRenderTypes.tex("fx/spear/column");

    private final int entityId;
    private final long seed;
    private Entity holder;
    private int waited;
    private Vec3 at, atO;
    private double height = 1.8;
    // his last places, newest first, taken once a tick from the dive on
    private final double[] hx = new double[HISTORY], hy = new double[HISTORY], hz = new double[HISTORY];
    private int count;
    private final double[] rx = new double[HISTORY + 1], ry = new double[HISTORY + 1], rz = new double[HISTORY + 1];
    private final float[] ru = new float[HISTORY + 1], ra = new float[HISTORY + 1], rb = new float[HISTORY + 1];

    public SlamFx(int entityId, long seed, Vec3 where) {
        this.entityId = entityId;
        this.seed = seed;
        this.at = this.atO = where;
        this.age = -1;
    }

    public int entityId() {
        return entityId;
    }

    @Override
    public boolean tick() {
        holder = entity(entityId);
        if (holder == null || holder.isRemoved()) {
            if (age < 0 && waited < ENTITY_WAIT) {
                waited++;
                return true;
            }
            return false;
        }
        atO = at;
        at = holder.position();
        height = holder.getBbHeight();
        age++;
        if (age > SpearMotion.SLAM_DIVE_END + 4) return false;
        RandomSource shape = RandomSource.create(seed + age * 31L);
        int tick = age + 1;
        if (tick <= SpearMotion.SLAM_LIFT_END) {
            for (int i = 0; i < SpearFxClient.budget(3); i++) {
                double a = shape.nextDouble() * Math.PI * 2.0;
                SpearFxClient.particle(WakingParticles.voidMote(i == 2 ? LILAC : WHITE, 0.3F), at.x + Math.cos(a) * COLUMN_RADIUS, at.y + shape.nextDouble() * height,
                        at.z + Math.sin(a) * COLUMN_RADIUS, 0.0, 0.12, 0.0);
            }
        } else if (tick <= SpearMotion.SLAM_HANG_END) {
            Vec3 tip = at.add(0.0, height + 0.6, 0.0);
            int n = SpearFxClient.budget(HANG_MOTES[Math.min(HANG_MOTES.length - 1, tick - SpearMotion.SLAM_LIFT_END - 1)]);
            for (int i = 0; i < n; i++) {
                Vec3 from = tip.add((shape.nextDouble() - 0.5) * 5.0, (shape.nextDouble() - 0.5) * 3.0, (shape.nextDouble() - 0.5) * 5.0);
                Vec3 v = tip.subtract(from).scale(0.1);
                SpearFxClient.particle(WakingParticles.voidMote(i % 3 == 0 ? WHITE : TITAN, 0.3F), from.x, from.y, from.z, v.x, v.y, v.z);
            }
        } else {
            push(at.x, at.y + height * 0.5, at.z);
            boolean white = tick < SpearMotion.SLAM_DIVE_START + 8;
            for (int i = 0; i < SpearFxClient.budget(3); i++) {
                SpearFxClient.particle(WakingParticles.voidMote(white || i == 0 ? WHITE : TITAN, 0.35F), at.x + (shape.nextDouble() - 0.5) * 0.5,
                        at.y + height * 0.5 + i * 0.9, at.z + (shape.nextDouble() - 0.5) * 0.5, 0.0, 0.0, 0.0);
            }
        }
        return true;
    }

    private void push(double x, double y, double z) {
        int n = Math.min(count, HISTORY - 1);
        System.arraycopy(hx, 0, hx, 1, n);
        System.arraycopy(hy, 0, hy, 1, n);
        System.arraycopy(hz, 0, hz, 1, n);
        hx[0] = x;
        hy[0] = y;
        hz[0] = z;
        count = n + 1;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0 || holder == null || draw.pass != FxRenderer.ADDITIVE) return;
        float pt = draw.partialTick;
        float t = age + 1 + pt;
        double x = atO.x + (at.x - atO.x) * pt, y = atO.y + (at.y - atO.y) * pt, z = atO.z + (at.z - atO.z) * pt;
        int lift = SpearMotion.SLAM_LIFT_END, hang = SpearMotion.SLAM_HANG_END;
        if (t < hang + 1) {
            float alpha = Math.min(1.0F, t / COLUMN_IN) * Math.min(1.0F, Math.max(0.0F, (hang + 1 - t) / 3.0F));
            float tiles = (float) (COLUMN_HEIGHT / (COLUMN_RADIUS * 2.0 * 4.0));
            float v0 = -t * 0.15F;
            draw.crossed(FxRenderer.ADDITIVE, COLUMN, x, y - 0.2, z, COLUMN_RADIUS, COLUMN_HEIGHT, draw.far ? 1 : 2, v0, v0 + tiles, t <= lift ? WHITE : LILAC, alpha, alpha * 0.3F);
        }
        if (count > 0 && t >= SpearMotion.SLAM_DIVE_START) ribbon(draw, x, y + height * 0.5, z, t);
    }

    /** The dive's streak: a ribbon through his last places, white to start with and Titan violet after, fading to its tail. */
    private void ribbon(FxRenderer.Draw draw, double x, double y, double z, float t) {
        ResourceLocation tex = SpearRenderTypes.glow("fx/spear/ribbon_void");
        int n = 0;
        rx[n] = x;
        ry[n] = y;
        rz[n] = z;
        ra[n] = 1.0F;
        n++;
        for (int i = 0; i < count && n < rx.length; i++, n++) {
            rx[n] = hx[i];
            ry[n] = hy[i];
            rz[n] = hz[i];
            ra[n] = Math.max(0.0F, 1.0F - (i + 1) / (float) HISTORY);
        }
        if (n < 2) return;
        ru[0] = 0.0F;
        for (int i = 1; i < n; i++) {
            double ex = rx[i] - rx[i - 1], ey = ry[i] - ry[i - 1], ez = rz[i] - rz[i - 1];
            ru[i] = ru[i - 1] + (float) (Math.sqrt(ex * ex + ey * ey + ez * ez) / 2.0);
        }
        draw.ribbon(FxRenderer.ADDITIVE, tex, rx, ry, rz, ru, ra, n, 0.7, 0.0F, 1.0F, TITAN);
        // white at the start of the dive, going out as the violet takes over
        float whiteness = Math.max(0.0F, 1.0F - (t - SpearMotion.SLAM_DIVE_START) / 8.0F);
        if (whiteness > 0.0F && !draw.far) {
            for (int i = 0; i < n; i++) rb[i] = ra[i] * whiteness;
            draw.ribbon(FxRenderer.ADDITIVE, tex, rx, ry, rz, ru, rb, n, 0.35, 0.0F, 1.0F, WHITE);
        }
    }

    @Override
    public Vec3 centre() {
        return at.add(0.0, height * 0.5, 0.0);
    }

    @Override
    public double radius() {
        return 8.0;
    }
}
