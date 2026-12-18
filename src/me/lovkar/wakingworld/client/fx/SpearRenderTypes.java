package me.lovkar.wakingworld.client.fx;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * The render states of the spear's FX (plan 2 section 6.2): vanilla shader programs and blend modes only, so shader packs see
 * them as what they are (Iris maps the eyes program to its emissive pass). Every type is made once per texture, with nearest
 * filtering and no mipmaps (the art is pixel art), and no output target of its own: it draws into whatever target is bound,
 * which is the particles target under Fabulous.
 * <ul>
 * <li>{@link #additive} - adds light (SRC_ALPHA, ONE), no depth write, no culling, full-bright: glows, bolts, tears, rings;</li>
 * <li>{@link #dark} - ordinary alpha blending, sorted, emissive: the void core of a ribbon, which has to darken;</li>
 * <li>{@link #decal} - additive, pulled towards the camera a little so that it lies on the ground without fighting it;</li>
 * <li>{@link #PARTICLES} - the one particle sheet all four spear particles share (additive, depth kept but not written).</li>
 * </ul>
 * The vertex format of the three world types is {@code NEW_ENTITY}: position, colour, uv, overlay, light, normal.
 */
public final class SpearRenderTypes {
    private SpearRenderTypes() {
    }

    private static final Map<ResourceLocation, RenderType> ADDITIVE = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> DARK = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> DECAL = new HashMap<>();
    /** Each glow's pixel and smooth texture, by path. */
    private static final Map<String, ResourceLocation[]> GLOWS = new HashMap<>();

    /** Light added on top of the world. */
    public static RenderType additive(ResourceLocation texture) {
        return ADDITIVE.computeIfAbsent(texture, t -> Shards.make("wakingworld_fx_additive", t, false, false));
    }

    /** Alpha-blended and sorted: for what has to darken what is behind it. */
    public static RenderType dark(ResourceLocation texture) {
        return DARK.computeIfAbsent(texture, t -> Shards.make("wakingworld_fx_dark", t, true, false));
    }

    /** Additive, lying on a surface (polygon offset). */
    public static RenderType decal(ResourceLocation texture) {
        return DECAL.computeIfAbsent(texture, t -> Shards.make("wakingworld_fx_decal", t, false, true));
    }

    /** A texture of the mod by its path under {@code textures/} without the extension, e.g. {@code fx/spear/rift_tear}. */
    public static ResourceLocation tex(String path) {
        return ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/" + path + ".png");
    }

    /**
     * One of the three glows the owner has not decided on yet (plan Q16: {@code fx/spear/glow_soft}, {@code fx/spear/ribbon_void};
     * the flash frames are picked inside the particle): the smooth flavour when the client option {@code spearSmoothGlow} is on,
     * else the pixel one.
     */
    public static ResourceLocation glow(String path) {
        // both flavours are made once per path: this runs every frame, from the render thread only
        ResourceLocation[] both = GLOWS.computeIfAbsent(path, p -> new ResourceLocation[]{tex(p), tex(p + "_smooth")});
        return both[WakingConfig.spearSmoothGlow() ? 1 : 0];
    }

    /**
     * The spear particles' sheet: the particle atlas, added (SRC_ALPHA, ONE), depth tested but not written. The engine sorts the
     * sheets of other mods by identity, so this is one instance for all four particles. The engine has no end step, so
     * {@link FxRenderer} puts the default blend function back right after the particles. Should it ever misbehave (gate R2), the
     * fallback is to return {@code ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT} here: one line.
     */
    public static final ParticleRenderType PARTICLES = new ParticleRenderType() {
        @Override
        public BufferBuilder begin(Tesselator tesselator, TextureManager textures) {
            RenderSystem.depthMask(false);
            RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_PARTICLES);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            return tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        }

        @Override
        public String toString() {
            return "wakingworld:spear_additive";
        }
    };

    /** Reaches vanilla's protected shards (a subclass may); builds the types. */
    private abstract static class Shards extends RenderStateShard {
        private Shards() {
            super("wakingworld_fx_shards", () -> {
            }, () -> {
            });
        }

        static RenderType make(String name, ResourceLocation texture, boolean dark, boolean layered) {
            RenderStateShard[] order = {
                    new RenderStateShard.TextureStateShard(texture, false, false),
                    dark ? TRANSLUCENT_TRANSPARENCY : LIGHTNING_TRANSPARENCY,
                    LEQUAL_DEPTH_TEST,
                    NO_CULL,
                    layered ? POLYGON_OFFSET_LAYERING : NO_LAYERING,
                    COLOR_WRITE,
                    dark ? OVERLAY : NO_OVERLAY,
                    NO_LIGHTMAP,
                    dark ? RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER : RENDERTYPE_EYES_SHADER,
            };
            Runnable setup = () -> {
                for (RenderStateShard s : order) s.setupRenderState();
            };
            Runnable clear = () -> {
                for (int i = order.length - 1; i >= 0; i--) order[i].clearRenderState();
            };
            return new RenderType(name + "[" + texture + "]", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, dark, setup, clear) {
            };
        }
    }
}
