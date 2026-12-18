package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * A spear awakens (AWAKEN: {@code entityId} the player, {@code a} his place, {@code b} = (the level, the accent rgb, levels
 * gained)), seen by everyone near, the holder too: a column of light falls on him for 10 ticks in the new ability's accent
 * (four crossed planes, 0.7 out, 6 tall, in over 2 ticks and out over the last 4), then a ring opens at his feet to 2.5 blocks,
 * a flash and 24 motes. The server plays the awakening's sound with the ring.
 */
public final class AwakenFx extends Fx {
    private static final int COLUMN_TICKS = 10, FADE_IN = 2, FADE_OUT = 4, RING_TICKS = 10, MOTES = 24;
    private static final double COLUMN_RADIUS = 0.7, COLUMN_HEIGHT = 6.0, RING_RADIUS = 2.5;
    private static final ResourceLocation COLUMN = SpearRenderTypes.tex("fx/spear/column");
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");

    private final int entityId;
    private final int accent;
    private final long seed;
    private Vec3 at, atO;
    private int waited;

    public AwakenFx(SpearFx fx) {
        this.entityId = fx.entityId();
        this.at = this.atO = fx.a();
        this.accent = fx.b().y > 0 ? ((int) Math.round(fx.b().y)) & 0xFFFFFF : TITAN;
        this.seed = fx.seed();
        this.age = -1;
    }

    @Override
    public boolean tick() {
        Entity e = entity(entityId);
        if (e == null && entityId >= 0 && waited < ENTITY_WAIT && age < 0) {
            waited++;
            return true;
        }
        atO = at;
        if (e != null) at = e.position();
        age++;
        if (age == COLUMN_TICKS) {
            SpearFxClient.particle(WakingParticles.flash(accent, 3.0F), at.x, at.y + 1.0, at.z, 0.0, 0.0, 0.0);
            RandomSource shape = RandomSource.create(seed);
            int n = SpearFxClient.budget(MOTES);
            for (int i = 0; i < n; i++) {
                double a = i * Math.PI * 2.0 / Math.max(1, n) + shape.nextDouble() * 0.2;
                double s = 0.15 + shape.nextDouble() * 0.1;
                SpearFxClient.particle(WakingParticles.voidMote(i % 3 == 0 ? WHITE : accent, 0.4F), at.x, at.y + 0.2, at.z,
                        Math.cos(a) * s, 0.02 + shape.nextDouble() * 0.05, Math.sin(a) * s);
            }
        }
        return age < COLUMN_TICKS + RING_TICKS;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float pt = draw.partialTick;
        float t = age + pt;
        double x = atO.x + (at.x - atO.x) * pt, y = atO.y + (at.y - atO.y) * pt, z = atO.z + (at.z - atO.z) * pt;
        if (t < COLUMN_TICKS) {
            float alpha = Math.min(1.0F, t / FADE_IN) * Math.min(1.0F, (COLUMN_TICKS - t) / FADE_OUT);
            // the texture tiles along V, one tile per four widths, falling
            float tiles = (float) (COLUMN_HEIGHT / (COLUMN_RADIUS * 2.0 * 4.0));
            float v0 = -t * 0.12F;
            draw.crossed(FxRenderer.ADDITIVE, COLUMN, x, y, z, COLUMN_RADIUS, COLUMN_HEIGHT, draw.far ? 2 : 4, v0, v0 + tiles, accent, alpha, alpha * 0.4F);
        } else {
            float r = t - COLUMN_TICKS;
            double radius = RING_RADIUS * Math.min(1.0, r / 6.0);
            float alpha = r < RING_TICKS - FADE_OUT ? 1.0F : Math.max(0.0F, (RING_TICKS - r) / FADE_OUT);
            float[] u = SpearFxMath.frameU(Math.min(3, (int) (r / 3.0F)), 4);
            draw.flat(FxRenderer.DECAL, RING, x, y + 0.03, z, radius, r * 0.07, u[0], 0.0F, u[1], 1.0F, accent, alpha);
        }
    }

    @Override
    public Vec3 centre() {
        return at.add(0.0, COLUMN_HEIGHT * 0.5, 0.0);
    }

    @Override
    public double radius() {
        return COLUMN_HEIGHT * 0.5 + 1.0;
    }
}
