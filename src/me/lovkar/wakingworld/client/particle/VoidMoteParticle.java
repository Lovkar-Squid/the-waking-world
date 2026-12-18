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
 * A mote of void (plan 2 section 6.2): flies with the velocity it was given, slows (friction 0.9, no gravity), runs through its
 * eight frames over a life of 14-22 ticks and fades at the end. Full-bright, additive (the spear's shared sheet).
 */
public class VoidMoteParticle extends TextureSheetParticle {
    private final SpriteSet sprites;

    VoidMoteParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, ColorParticleOption color, SpriteSet sprites) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.rCol = color.getRed();
        this.gCol = color.getGreen();
        this.bCol = color.getBlue();
        this.quadSize = 0.5F * WakingParticles.scaleOf(color);
        this.lifetime = 14 + this.random.nextInt(9);
        this.gravity = 0.0F;
        this.friction = 0.9F;
        this.hasPhysics = false;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.removed) return;
        this.setSpriteFromAge(sprites);
        float t = this.age / (float) this.lifetime;
        this.alpha = t < 0.7F ? 1.0F : 1.0F - (t - 0.7F) / 0.3F;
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
        public VoidMoteParticle createParticle(ColorParticleOption type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new VoidMoteParticle(level, x, y, z, vx, vy, vz, type, sprites);
        }
    }
}
