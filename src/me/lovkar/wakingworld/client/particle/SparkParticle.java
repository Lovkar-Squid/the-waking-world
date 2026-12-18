package me.lovkar.wakingworld.client.particle;

import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.ColorParticleOption;

/**
 * A spark (plan 2 section 6.2): flies with its velocity under a little gravity (0.02), runs through its four frames over a life
 * of 6-10 ticks. Full-bright, additive (the spear's shared sheet).
 */
public class SparkParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    SparkParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, ColorParticleOption color, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.rCol = color.getRed();
        this.gCol = color.getGreen();
        this.bCol = color.getBlue();
        this.quadSize = 0.5F * WakingParticles.scaleOf(color);
        this.lifetime = 6 + this.random.nextInt(5);
        this.gravity = 0.02F;
        this.friction = 0.92F;
        this.hasPhysics = false;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.removed) return;
        this.setSpriteFromAge(sprites);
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
        public SparkParticle createParticle(ColorParticleOption type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new SparkParticle(level, x, y, z, vx, vy, vz, type, sprites);
        }
    }
}
