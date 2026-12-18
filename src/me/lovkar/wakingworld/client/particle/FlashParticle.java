package me.lovkar.wakingworld.client.particle;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.world.phys.AABB;

/**
 * A flash (plan 2 section 6.2): still, as many blocks across as its size hint, one frame a tick for six ticks. Its sprite set
 * holds the pixel frames (0-5) and then the smooth ones (6-11); the client option {@code spearSmoothGlow} picks which.
 * Full-bright, additive (the spear's shared sheet).
 */
public class FlashParticle extends TextureSheetParticle {
    /** Frames of one flavour; the sprite set holds two flavours. */
    private static final int FRAMES = 6;
    private final SpriteSet sprites;
    private final int base;

    FlashParticle(ClientLevel level, double x, double y, double z, ColorParticleOption color, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = 0.0;
        this.yd = 0.0;
        this.zd = 0.0;
        this.rCol = color.getRed();
        this.gCol = color.getGreen();
        this.bCol = color.getBlue();
        this.quadSize = 0.5F * WakingParticles.scaleOf(color);
        this.lifetime = FRAMES;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        this.base = WakingConfig.spearSmoothGlow() ? FRAMES : 0;
        frame();
    }

    private void frame() {
        this.setSprite(sprites.get(base + Math.min(this.age, FRAMES - 1), 2 * FRAMES - 1));
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime - 1) {
            this.remove();
            return;
        }
        frame();
    }

    /** The engine culls a particle by its box: a flash is as wide as it looks. (NeoForge's hook; no @Override, vanilla has none.) */
    public AABB getRenderBoundingBox(float partialTick) {
        return this.getBoundingBox().inflate(this.quadSize + 0.5F);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return SpearRenderTypes.PARTICLES;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<ColorParticleOption> {
        @Override
        public FlashParticle createParticle(ColorParticleOption type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new FlashParticle(level, x, y, z, type, sprites);
        }
    }
}
