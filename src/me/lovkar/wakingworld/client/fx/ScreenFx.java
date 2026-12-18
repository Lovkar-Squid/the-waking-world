package me.lovkar.wakingworld.client.fx;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * What the spear does to the screen itself (plan 2 section 6.2), drawn under the HUD:
 * <ul>
 * <li>{@link #flash}, {@link #vignette} and {@link #speedLines} - overlays, behind the client option {@code spearScreenEffects}
 * (their callers come with the beats, plan 2 W9); the flash also keeps to vanilla's "hide lightning flashes";</li>
 * <li>{@link #ripple} - a ring of distortion running out from a burst on the screen, behind {@code spearScreenDistortion}: the
 * picture is copied (a blit of the main target's colour into a target of the window's size, made when first needed, made
 * again on a resize, freed after 100 idle ticks, a change of level or the option turned off) and drawn back through the
 * {@code wakingworld:spear_ripple} shader; only the strongest ripple runs, none for a point behind the camera.</li>
 * </ul>
 * Everything is scaled by vanilla's screen effect scale. A shader that fails to load turns the ripple off; a failure while
 * drawing is logged once and turns that part off for the session, and the GL state and the main target are put back either way.
 */
public final class ScreenFx {
    private ScreenFx() {
    }

    public static final String SHADER = WakingWorld.MODID + ":spear_ripple";
    private static final ResourceLocation VIGNETTE = SpearRenderTypes.tex("gui/spear/vignette_void");
    private static final ResourceLocation SPEED_LINES = SpearRenderTypes.tex("gui/spear/speedlines");
    private static final int IDLE_FREE = 100;

    private static ShaderInstance shader;
    private static boolean rippleBroken, overlayBroken;
    private static TextureTarget copy;
    private static int idle;

    // the camera of the last frame, captured after the particles
    private static final Matrix4f VIEW = new Matrix4f(), PROJECTION = new Matrix4f();
    private static Vec3 eye = Vec3.ZERO;
    private static boolean captured;

    private static Vec3 rippleAt;
    private static int rippleAge = -1;
    private static float flashAlpha;
    private static int flashTicks, flashAge;
    private static int vignetteRgb;
    private static float vignetteAlpha;
    private static int vignetteTicks, vignetteAge;
    private static int speedTicks, speedAge;

    static void register(IEventBus modBus) {
        modBus.addListener(ScreenFx::onRegisterShaders);
        NeoForge.EVENT_BUS.addListener(ScreenFx::onRenderGui);
    }

    private static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), SHADER, DefaultVertexFormat.POSITION_TEX), s -> shader = s);
        } catch (Exception e) {
            shader = null;
            WakingWorld.LOGGER.warn("The spear's ripple shader did not load; the ripple is off", e);
        }
    }

    // ---- what effects ask for ----------------------------------------------------------------------------------------

    /** A white flash of {@code alpha}, fading over {@code ticks}. */
    public static void flash(float alpha, int ticks) {
        if (!WakingConfig.spearScreenEffects() || ticks <= 0) return;
        flashAlpha = Math.max(0.0F, Math.min(1.0F, alpha));
        flashTicks = ticks;
        flashAge = 0;
    }

    /** The void vignette tinted {@code rgb} at {@code alpha}, fading over {@code ticks}. */
    public static void vignette(int rgb, float alpha, int ticks) {
        if (!WakingConfig.spearScreenEffects() || ticks <= 0) return;
        vignetteRgb = rgb;
        vignetteAlpha = Math.max(0.0F, Math.min(1.0F, alpha));
        vignetteTicks = ticks;
        vignetteAge = 0;
    }

    /** Speed lines for {@code ticks}. */
    public static void speedLines(int ticks) {
        if (!WakingConfig.spearScreenEffects() || ticks <= 0) return;
        speedTicks = ticks;
        speedAge = 0;
    }

    /** A ripple running out from the world point {@code at} (a new one is always the strongest: it replaces the old). */
    public static void ripple(Vec3 at) {
        if (!WakingConfig.spearScreenDistortion() || rippleBroken || shader == null) return;
        rippleAt = at;
        rippleAge = 0;
    }

    // ---- the engine's side -------------------------------------------------------------------------------------------

    /** The camera of this frame, from the world's render (after the particles). */
    static void capture(Matrix4f view, Matrix4f projection, Vec3 camera) {
        VIEW.set(view);
        PROJECTION.set(projection);
        eye = camera;
        captured = true;
    }

    /** One client tick (not while paused). */
    static void tick() {
        if (flashTicks > 0 && ++flashAge >= flashTicks) flashTicks = 0;
        if (vignetteTicks > 0 && ++vignetteAge >= vignetteTicks) vignetteTicks = 0;
        if (speedTicks > 0 && ++speedAge >= speedTicks) speedTicks = 0;
        if (rippleAge >= 0 && ++rippleAge >= SpearFxMath.RIPPLE_TICKS) rippleAge = -1;
        if (rippleAge < 0) idle++;
        if (copy != null && (idle > IDLE_FREE || !WakingConfig.spearScreenDistortion())) freeCopy();
    }

    /** Forgets everything (a change of level, a disconnect) and frees the copy. */
    static void clear() {
        flashTicks = vignetteTicks = speedTicks = 0;
        rippleAge = -1;
        rippleAt = null;
        captured = false;
        freeCopy();
    }

    private static void freeCopy() {
        if (copy == null) return;
        TextureTarget c = copy;
        copy = null;
        RenderSystem.recordRenderCall(c::destroyBuffers);
    }

    private static void onRenderGui(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        GuiGraphics g = event.getGuiGraphics();
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float scale = mc.options.screenEffectScale().get().floatValue();
        if (rippleAge >= 0 && !rippleBroken && shader != null && captured && WakingConfig.spearScreenDistortion() && scale > 0.0F) {
            try {
                ripple(mc, g, rippleAge + pt, scale);
            } catch (Throwable t) {
                rippleBroken = true;
                WakingWorld.LOGGER.error("The spear's screen ripple failed and is off for this session", t);
            } finally {
                restore(mc);
            }
        }
        if (!overlayBroken && (flashTicks > 0 || vignetteTicks > 0 || speedTicks > 0) && scale > 0.0F) {
            try {
                overlays(mc, g, pt, scale);
            } catch (Throwable t) {
                overlayBroken = true;
                WakingWorld.LOGGER.error("The spear's screen overlays failed and are off for this session", t);
            } finally {
                g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
                restore(mc);
            }
        }
    }

    private static void ripple(Minecraft mc, GuiGraphics g, float age, float scale) {
        // where the burst is on the screen (0..1 both ways, y up), from the camera captured after the particles
        Vector4f p = new Vector4f((float) (rippleAt.x - eye.x), (float) (rippleAt.y - eye.y), (float) (rippleAt.z - eye.z), 1.0F);
        VIEW.transform(p);
        PROJECTION.transform(p);
        if (p.w <= 1.0E-4F) return;                                   // behind the camera
        float cx = p.x / p.w * 0.5F + 0.5F, cy = p.y / p.w * 0.5F + 0.5F;
        float amp = (float) SpearFxMath.rippleAmp(age) * scale;
        if (amp <= 0.0F) return;
        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width, h = main.height;
        if (copy == null || copy.width != w || copy.height != h) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            copy.setFilterMode(GlConst.GL_NEAREST);
        }
        idle = 0;
        GlStateManager._glBindFramebuffer(GlConst.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GlConst.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GlConst.GL_COLOR_BUFFER_BIT, GlConst.GL_NEAREST);
        main.bindWrite(true);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        ShaderInstance s = shader;
        RenderSystem.setShader(() -> s);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        s.safeGetUniform(SpearFxMath.U_CENTER).set(cx, cy);
        s.safeGetUniform(SpearFxMath.U_RADIUS).set((float) SpearFxMath.rippleRadius(age));
        s.safeGetUniform(SpearFxMath.U_AMP).set(amp);
        s.safeGetUniform(SpearFxMath.U_ASPECT).set(w / (float) Math.max(1, h));
        float gw = g.guiWidth(), gh = g.guiHeight();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m, 0.0F, 0.0F, 0.0F).setUv(0.0F, 1.0F);
        b.addVertex(m, 0.0F, gh, 0.0F).setUv(0.0F, 0.0F);
        b.addVertex(m, gw, gh, 0.0F).setUv(1.0F, 0.0F);
        b.addVertex(m, gw, 0.0F, 0.0F).setUv(1.0F, 1.0F);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void overlays(Minecraft mc, GuiGraphics g, float pt, float scale) {
        int w = g.guiWidth(), h = g.guiHeight();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (vignetteTicks > 0) {
            float a = vignetteAlpha * (1.0F - Math.min(1.0F, (vignetteAge + pt) / vignetteTicks)) * scale;
            g.setColor(((vignetteRgb >> 16) & 0xFF) / 255.0F, ((vignetteRgb >> 8) & 0xFF) / 255.0F, (vignetteRgb & 0xFF) / 255.0F, a);
            g.blit(VIGNETTE, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);
        }
        if (speedTicks > 0) {
            float t = (speedAge + pt) / speedTicks;
            float a = Math.min(1.0F, t * 4.0F) * (1.0F - t) * scale;
            g.setColor(1.0F, 1.0F, 1.0F, a);
            g.blit(SPEED_LINES, 0, 0, w, h, 0.0F, 0.0F, 256, 256, 256, 256);
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (flashTicks > 0 && !mc.options.hideLightningFlash().get()) {
            float a = flashAlpha * (1.0F - Math.min(1.0F, (flashAge + pt) / flashTicks)) * scale;
            g.fill(0, 0, w, h, ((int) (Math.max(0.0F, Math.min(1.0F, a)) * 255.0F) << 24) | 0xFFFFFF);
        }
    }

    /** The state the HUD expects: the main target bound, depth on and written, culling on, no blending. */
    private static void restore(Minecraft mc) {
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
