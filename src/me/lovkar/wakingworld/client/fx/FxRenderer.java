package me.lovkar.wakingworld.client.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;

import java.util.List;

/**
 * Draws the live spear effects once a frame, right after the particles (plan 2 section 6.2). Its own buffer source, so nothing
 * of the world's batches is touched; three passes - the dark shapes, then the decals, then the light - each ended before the
 * next. The render system's model-view already holds the camera's turn and the event's pose stack is the identity at this
 * stage, so vertices are world positions minus the camera's (never multiplied by the model-view again); under Fabulous the
 * draw goes into the particles target that is bound here. An effect outside the frustum is skipped, one beyond {@link #FAR}
 * blocks drops its second glow layers, one beyond {@link #GONE} ({@link #GONE_OWN} for the local player's own) is not drawn. A failure is logged once and turns the drawing
 * off for the session; the GL state is put back either way.
 */
public final class FxRenderer {
    private FxRenderer() {
    }

    /** The passes and the kinds of shape: alpha-blended dark, additive decal on a surface, additive light. */
    public static final int DARK = 0, DECAL = 1, ADDITIVE = 2;
    /** Beyond this many blocks an effect drops its second glow layers; beyond {@link #GONE} it is not drawn at all. */
    public static final double FAR = 48.0, GONE = 96.0;
    /** The local player's own effects (a 40-block dash, a 64-block chain, a rift 150 blocks out) are drawn this far (round 3). */
    public static final double GONE_OWN = 176.0;
    private static final int BUFFER_BYTES = 262144;

    private static MultiBufferSource.BufferSource buffers;
    private static boolean broken;
    private static final Draw DRAW = new Draw();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(FxRenderer::onRenderLevel);
    }

    private static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        // the spear's particle sheet sets additive blending and the particle engine has no end step to undo it (it only turns
        // blending off): put the default function back for whatever is drawn after the particles, effects live or not
        RenderSystem.defaultBlendFunc();
        Camera camera = event.getCamera();
        ScreenFx.capture(event.getModelViewMatrix(), event.getProjectionMatrix(), camera.getPosition());
        List<Fx> live = SpearFxClient.live();
        if (broken || live.isEmpty()) return;
        if (buffers == null) buffers = MultiBufferSource.immediate(new ByteBufferBuilder(BUFFER_BYTES));
        Frustum frustum = event.getFrustum();
        Vec3 cam = camera.getPosition();
        try {
            DRAW.begin(camera, event.getPartialTick().getGameTimeDeltaPartialTick(false));
            for (int pass = DARK; pass <= ADDITIVE; pass++) {
                DRAW.pass = pass;
                for (int i = 0; i < live.size(); i++) {
                    Fx fx = live.get(i);
                    Vec3 c = fx.centre();
                    double r = fx.radius();
                    double away = c.distanceTo(cam) - r;
                    if (away > (fx.own() ? GONE_OWN : GONE)) continue;
                    if (frustum != null && !frustum.isVisible(new AABB(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r))) continue;
                    DRAW.far = away > FAR;
                    fx.render(DRAW);
                }
                buffers.endBatch();
            }
        } catch (Throwable t) {
            broken = true;
            WakingWorld.LOGGER.error("The spear's FX renderer failed and is off for this session", t);
        } finally {
            try {
                buffers.endBatch();
            } catch (Throwable ignored) {
                // a batch left half built by the failure above: dropped with the renderer
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(515);
            RenderSystem.enableCull();
            RenderSystem.polygonOffset(0.0F, 0.0F);
            RenderSystem.disablePolygonOffset();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    /**
     * The shapes an effect draws with, in world coordinates. Each takes the kind of shape ({@link #DARK}, {@link #DECAL},
     * {@link #ADDITIVE}) and draws only in that pass; colours are rgb with a separate alpha. No allocation per vertex.
     */
    public static final class Draw {
        private static final int MAX_POINTS = 32;
        /** The pass being drawn. */
        public int pass;
        /** Beyond {@link #FAR}: leave out second glow layers. */
        public boolean far;
        public float partialTick;
        private double cx, cy, cz;
        private final Vector3f left = new Vector3f(), up = new Vector3f();
        private final float[] sx = new float[MAX_POINTS], sy = new float[MAX_POINTS], sz = new float[MAX_POINTS];

        private Draw() {
        }

        void begin(Camera camera, float partialTick) {
            Vec3 c = camera.getPosition();
            this.cx = c.x;
            this.cy = c.y;
            this.cz = c.z;
            this.left.set(camera.getLeftVector());
            this.up.set(camera.getUpVector());
            this.partialTick = partialTick;
        }

        public double camX() {
            return cx;
        }

        public double camY() {
            return cy;
        }

        public double camZ() {
            return cz;
        }

        private VertexConsumer buffer(int kind, ResourceLocation texture) {
            RenderType type = kind == DARK ? SpearRenderTypes.dark(texture) : kind == DECAL ? SpearRenderTypes.decal(texture) : SpearRenderTypes.additive(texture);
            return buffers.getBuffer(type);
        }

        /**
         * The buffer of a render type of {@link SpearRenderTypes}, for an effect that draws a model into the additive pass (the dash's
         * afterimages): vertices are the entity format and positions are relative to the camera ({@link #camX}).
         */
        public VertexConsumer consumer(RenderType type) {
            return buffers.getBuffer(type);
        }

        private void vertex(VertexConsumer vc, double x, double y, double z, float u, float v, int rgb, float alpha) {
            vc.addVertex((float) (x - cx), (float) (y - cy), (float) (z - cz))
                    .setColor(((rgb >> 16) & 0xFF) / 255.0F, ((rgb >> 8) & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F, Math.max(0.0F, Math.min(1.0F, alpha)))
                    .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0.0F, 1.0F, 0.0F);
        }

        /**
         * A quad by its corners: (x0..) at (u0, v0), (x1..) at (u0, v1), (x2..) at (u1, v1), (x3..) at (u1, v0); a0..a3 their
         * alphas.
         */
        public void quad(int kind, ResourceLocation texture, double x0, double y0, double z0, double x1, double y1, double z1,
                         double x2, double y2, double z2, double x3, double y3, double z3,
                         float u0, float v0, float u1, float v1, int rgb, float a0, float a1, float a2, float a3) {
            if (kind != pass) return;
            if (a0 <= 0.0F && a1 <= 0.0F && a2 <= 0.0F && a3 <= 0.0F) return;
            VertexConsumer vc = buffer(kind, texture);
            vertex(vc, x0, y0, z0, u0, v0, rgb, a0);
            vertex(vc, x1, y1, z1, u0, v1, rgb, a1);
            vertex(vc, x2, y2, z2, u1, v1, rgb, a2);
            vertex(vc, x3, y3, z3, u1, v0, rgb, a3);
        }

        /** A square of half size {@code half} facing the camera, turned {@code roll} radians. */
        public void billboard(int kind, ResourceLocation texture, double x, double y, double z, double half, float roll,
                              float u0, float v0, float u1, float v1, int rgb, float alpha) {
            if (kind != pass) return;
            float c = (float) Math.cos(roll), s = (float) Math.sin(roll);
            // right = -left; turned by roll in the camera's plane
            double rx = (-left.x * c + up.x * s) * half, ry = (-left.y * c + up.y * s) * half, rz = (-left.z * c + up.z * s) * half;
            double ux = (left.x * s + up.x * c) * half, uy = (left.y * s + up.y * c) * half, uz = (left.z * s + up.z * c) * half;
            quad(kind, texture, x - rx + ux, y - ry + uy, z - rz + uz, x - rx - ux, y - ry - uy, z - rz - uz,
                    x + rx - ux, y + ry - uy, z + rz - uz, x + rx + ux, y + ry + uy, z + rz + uz, u0, v0, u1, v1, rgb, alpha, alpha, alpha, alpha);
        }

        /** An upright quad turned about its vertical axis to face the camera (a cylindrical billboard). */
        public void upright(int kind, ResourceLocation texture, double x, double y, double z, double halfWidth, double halfHeight,
                            float u0, float v0, float u1, float v1, int rgb, float alpha) {
            if (kind != pass) return;
            double tx = cx - x, tz = cz - z;
            double len = Math.sqrt(tx * tx + tz * tz);
            if (len < 1.0E-4) {
                tx = -left.z;
                tz = left.x;
                len = Math.max(1.0E-4, Math.sqrt(tx * tx + tz * tz));
            }
            // right = up x toCamera
            double rx = tz / len * halfWidth, rz = -tx / len * halfWidth;
            quad(kind, texture, x - rx, y + halfHeight, z - rz, x - rx, y - halfHeight, z - rz,
                    x + rx, y - halfHeight, z + rz, x + rx, y + halfHeight, z + rz, u0, v0, u1, v1, rgb, alpha, alpha, alpha, alpha);
        }

        /** A flat, level quad (a disc's square) of half size {@code radius}, turned {@code angle} radians about the vertical. */
        public void flat(int kind, ResourceLocation texture, double x, double y, double z, double radius, double angle,
                         float u0, float v0, float u1, float v1, int rgb, float alpha) {
            if (kind != pass) return;
            double ax = Math.cos(angle) * radius, az = Math.sin(angle) * radius;
            double bx = -az, bz = ax;
            quad(kind, texture, x - ax - bx, y, z - az - bz, x - ax + bx, y, z - az + bz,
                    x + ax + bx, y, z + az + bz, x + ax - bx, y, z + az - bz, u0, v0, u1, v1, rgb, alpha, alpha, alpha, alpha);
        }

        /**
         * {@code planes} upright quads crossed through a vertical axis from (x, y, z) up {@code height} blocks, each
         * {@code 2 halfWidth} wide; the texture's V runs from {@code v1} at the bottom to {@code v0} at the top, the alpha from
         * {@code bottom} to {@code top}.
         */
        public void crossed(int kind, ResourceLocation texture, double x, double y, double z, double halfWidth, double height, int planes,
                            float v0, float v1, int rgb, float bottom, float top) {
            if (kind != pass) return;
            for (int k = 0; k < planes; k++) {
                double a = Math.PI * k / planes;
                double ax = Math.cos(a) * halfWidth, az = Math.sin(a) * halfWidth;
                quad(kind, texture, x - ax, y + height, z - az, x - ax, y, z - az, x + ax, y, z + az, x + ax, y + height, z + az,
                        0.0F, v0, 1.0F, v1, rgb, top, bottom, bottom, top);
            }
        }

        /**
         * A strip through {@code n} points (2..32) that faces the camera, {@code width} wide: each point's side is
         * cross(next - previous, camera - point). {@code us} the texture's U at each point, {@code alphas} the alpha there; the
         * texture's V runs across the strip from {@code v0} to {@code v1}.
         */
        public void ribbon(int kind, ResourceLocation texture, double[] xs, double[] ys, double[] zs, float[] us, float[] alphas, int n,
                           double width, float v0, float v1, int rgb) {
            if (kind != pass || n < 2) return;
            n = Math.min(n, MAX_POINTS);
            double half = width * 0.5;
            // a point seen edge-on keeps the side before it (straight up for the first)
            float px = 0.0F, py = (float) half, pz = 0.0F;
            for (int i = 0; i < n; i++) {
                int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
                double tx = xs[b] - xs[a], ty = ys[b] - ys[a], tz = zs[b] - zs[a];
                double vx = cx - xs[i], vy = cy - ys[i], vz = cz - zs[i];
                double sx0 = ty * vz - tz * vy, sy0 = tz * vx - tx * vz, sz0 = tx * vy - ty * vx;
                double len = Math.sqrt(sx0 * sx0 + sy0 * sy0 + sz0 * sz0);
                if (len < 1.0E-6) {
                    sx[i] = px;
                    sy[i] = py;
                    sz[i] = pz;
                } else {
                    sx[i] = px = (float) (sx0 / len * half);
                    sy[i] = py = (float) (sy0 / len * half);
                    sz[i] = pz = (float) (sz0 / len * half);
                }
            }
            VertexConsumer vc = buffer(kind, texture);
            for (int i = 0; i + 1 < n; i++) {
                int j = i + 1;
                if (alphas[i] <= 0.0F && alphas[j] <= 0.0F) continue;
                vertex(vc, xs[i] + sx[i], ys[i] + sy[i], zs[i] + sz[i], us[i], v0, rgb, alphas[i]);
                vertex(vc, xs[i] - sx[i], ys[i] - sy[i], zs[i] - sz[i], us[i], v1, rgb, alphas[i]);
                vertex(vc, xs[j] - sx[j], ys[j] - sy[j], zs[j] - sz[j], us[j], v1, rgb, alphas[j]);
                vertex(vc, xs[j] + sx[j], ys[j] + sy[j], zs[j] + sz[j], us[j], v0, rgb, alphas[j]);
            }
        }
    }
}
