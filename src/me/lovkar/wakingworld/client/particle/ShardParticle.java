package me.lovkar.wakingworld.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A void shard of Shard Volley (plan 2 section 4.3): one of three shapes, drawn as a quad stretched along its flight,
 * size x (1 + 0.6 x speed) blocks long (the plan's shard is size 0.5) and half as wide, turned about its axis to face the camera. It does not move
 * by itself: the effect that owns it {@link #guide guides} it every client tick (after the particle engine's own tick) and
 * {@link #fade fades} or removes it. Full-bright, additive (the spear's shared sheet).
 */
public class ShardParticle extends TextureSheetParticle {
    /** Ticks a shard lives at most if nobody removes it (a lost owner). */
    private static final int MAX_LIFE = 100;
    private final float size;
    private float dx = 0.0F, dy = 0.0F, dz = 1.0F, speed;

    ShardParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz, ColorParticleOption color, SpriteSet sprites) {
        super(level, x, y, z);
        this.xd = 0.0;
        this.yd = 0.0;
        this.zd = 0.0;
        this.rCol = color.getRed();
        this.gCol = color.getGreen();
        this.bCol = color.getBlue();
        this.size = WakingParticles.scaleOf(color);
        this.quadSize = size;
        this.lifetime = MAX_LIFE;
        this.gravity = 0.0F;
        this.hasPhysics = false;
        aim(vx, vy, vz);
        this.pickSprite(sprites);
    }

    /** Moves the shard to {@code at} (called once a client tick by its owner); it points along the move. */
    public void guide(Vec3 at) {
        double mx = at.x - this.x, my = at.y - this.y, mz = at.z - this.z;
        this.setPos(at.x, at.y, at.z);
        aim(mx, my, mz);
    }

    /** Its alpha, for a fizzle's fade. */
    public void fade(float alpha) {
        this.alpha = Mth.clamp(alpha, 0.0F, 1.0F);
    }

    private void aim(double mx, double my, double mz) {
        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len < 1.0E-4) return;
        this.dx = (float) (mx / len);
        this.dy = (float) (my / len);
        this.dz = (float) (mz / len);
        this.speed = (float) len;
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (this.age++ >= this.lifetime) this.remove();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        Vec3 cam = camera.getPosition();
        float px = (float) (Mth.lerp(partialTick, this.xo, this.x) - cam.x);
        float py = (float) (Mth.lerp(partialTick, this.yo, this.y) - cam.y);
        float pz = (float) (Mth.lerp(partialTick, this.zo, this.z) - cam.z);
        float half = size * (1.0F + 0.6F * speed) * 0.5F;
        float wide = size * 0.25F;
        // across = axis x (towards the camera), so the flat quad faces the camera as well as it can about its axis
        Vector3f side = new Vector3f(dx, dy, dz).cross(-px, -py, -pz);
        if (side.lengthSquared() < 1.0E-8F) side.set(camera.getUpVector());
        side.normalize(wide);
        float ax = dx * half, ay = dy * half, az = dz * half;
        float u0 = this.getU0(), u1 = this.getU1(), v0 = this.getV0(), v1 = this.getV1();
        int light = LightTexture.FULL_BRIGHT;
        // the sprite points up (its tip at v0): its length runs along the flight, the tip in front
        vertex(buffer, px - ax - side.x, py - ay - side.y, pz - az - side.z, u0, v1, light);
        vertex(buffer, px - ax + side.x, py - ay + side.y, pz - az + side.z, u1, v1, light);
        vertex(buffer, px + ax + side.x, py + ay + side.y, pz + az + side.z, u1, v0, light);
        vertex(buffer, px + ax - side.x, py + ay - side.y, pz + az - side.z, u0, v0, light);
    }

    private void vertex(VertexConsumer buffer, float x, float y, float z, float u, float v, int light) {
        buffer.addVertex(x, y, z).setUv(u, v).setColor(this.rCol, this.gCol, this.bCol, this.alpha).setLight(light);
    }

    /** The engine culls a particle by its box: a shard is as long as it looks. (NeoForge's hook; no @Override, vanilla has none.) */
    public AABB getRenderBoundingBox(float partialTick) {
        return this.getBoundingBox().inflate(size * (1.0F + 0.6F * speed) + 0.5F);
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
        public ShardParticle createParticle(ColorParticleOption type, ClientLevel level, double x, double y, double z, double vx, double vy, double vz) {
            return new ShardParticle(level, x, y, z, vx, vy, vz, type, sprites);
        }
    }
}
