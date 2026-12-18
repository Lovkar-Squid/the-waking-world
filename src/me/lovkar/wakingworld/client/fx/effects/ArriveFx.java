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
 * The spear arrives in its holder's hands (ARRIVE: {@code entityId} the holder, {@code a} his place, {@code b} where it came
 * from), seen by everyone near, the holder too: a small tear, 1.2 tall, blinks open and shut just before him (0.8 out along his
 * facing, so the holder sees it in first person) over 8 ticks (frames 0-2, 3, then 6-7), with a 1.5-block flash and 12 motes.
 */
public final class ArriveFx extends Fx {
    /** The tear's frame on each of its 8 ticks. */
    private static final int[] FRAMES = {0, 1, 2, 3, 3, 6, 7, 7};
    private static final int MOTES = 12;
    private static final double LIFT = 1.1, OUT = 0.8, HALF_WIDTH = 0.3, HALF_HEIGHT = 0.6;
    private static final ResourceLocation TEAR = SpearRenderTypes.tex("fx/spear/rift_tear");

    private final int entityId;
    private final long seed;
    private Vec3 at;
    private int waited;

    public ArriveFx(SpearFx fx) {
        this.entityId = fx.entityId();
        this.at = fx.a();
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
        if (e != null) at = e.position().add(Vec3.directionFromRotation(0.0F, e.getYRot()).scale(OUT));
        age++;
        if (age == 0) {
            Vec3 c = at.add(0.0, LIFT, 0.0);
            SpearFxClient.particle(WakingParticles.flash(TITAN, 1.5F), c.x, c.y, c.z, 0.0, 0.0, 0.0);
            RandomSource shape = RandomSource.create(seed);
            for (int i = 0; i < SpearFxClient.budget(MOTES); i++) {
                SpearFxClient.particle(WakingParticles.voidMote(i % 2 == 0 ? WHITE : TITAN, 0.3F), c.x, c.y, c.z,
                        (shape.nextDouble() - 0.5) * 0.25, (shape.nextDouble() - 0.3) * 0.2, (shape.nextDouble() - 0.5) * 0.25);
            }
        }
        return age < FRAMES.length;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0 || age >= FRAMES.length) return;
        float[] u = SpearFxMath.frameU(FRAMES[age], SpearFxMath.TEAR_FRAMES);
        draw.upright(FxRenderer.DARK, TEAR, at.x, at.y + LIFT, at.z, HALF_WIDTH, HALF_HEIGHT, u[0], 0.0F, u[1], 1.0F, WHITE, 1.0F);
        draw.upright(FxRenderer.ADDITIVE, TEAR, at.x, at.y + LIFT, at.z, HALF_WIDTH * 1.12, HALF_HEIGHT * 1.04, u[0], 0.0F, u[1], 1.0F, TITAN, 0.7F);
    }

    @Override
    public Vec3 centre() {
        return at.add(0.0, LIFT, 0.0);
    }

    @Override
    public double radius() {
        return 2.0;
    }
}
