package me.lovkar.wakingworld.particle;

import com.mojang.serialization.MapCodec;
import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's own particles, all coloured through vanilla's ColorParticleOption (ARGB; the alpha
 * byte doubles as a size hint, 0 = default):
 * <ul>
 * <li>{@code rune} - a glowing glyph (eight shapes) that drifts up, flickers and fades;</li>
 * <li>{@code ring} - a flat ring lying on the ground that widens and fades: stomps, landings, rites;</li>
 * <li>{@code ember} - a bright spark with a little gravity and a long fade, for cores and altars.</li>
 * </ul>
 * The Titan's Void Spear has four of its own (plan 2 section 6.2), drawn additively in one sheet by the client's FX engine; for
 * them the size hint is the particle's size in blocks across:
 * <ul>
 * <li>{@code void_mote} - a mote of void that drifts, slows and fades (8 frames);</li>
 * <li>{@code spark} - a short-lived spark with a little gravity (4 frames);</li>
 * <li>{@code flash} - a still flash that blooms and fades in 6 ticks (6 frames, pixel or smooth glow);</li>
 * <li>{@code shard} - a void shard stretched along its flight, moved by the effect that owns it (3 shapes).</li>
 * </ul>
 */
public final class WakingParticles {
    private WakingParticles() {
    }

    public static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, WakingWorld.MODID);

    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> RUNE = PARTICLES.register("rune", () -> colored(false));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> RING = PARTICLES.register("ring", () -> colored(true));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> EMBER = PARTICLES.register("ember", () -> colored(false));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> VOID_MOTE = PARTICLES.register("void_mote", () -> colored(false));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> SPARK = PARTICLES.register("spark", () -> colored(false));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> FLASH = PARTICLES.register("flash", () -> colored(false));
    public static final DeferredHolder<ParticleType<?>, ParticleType<ColorParticleOption>> SHARD = PARTICLES.register("shard", () -> colored(false));

    private static ParticleType<ColorParticleOption> colored(boolean overrideLimiter) {
        return new ParticleType<ColorParticleOption>(overrideLimiter) {
            @Override
            public MapCodec<ColorParticleOption> codec() {
                return ColorParticleOption.codec(this);
            }

            @Override
            public StreamCodec<? super RegistryFriendlyByteBuf, ColorParticleOption> streamCodec() {
                return ColorParticleOption.streamCodec(this);
            }
        };
    }

    /** rgb + a size hint in the alpha byte (1..255 -> scale 0.1..10; 0 = default). */
    public static ColorParticleOption rune(int rgb, float scale) {
        return ColorParticleOption.create(RUNE.get(), pack(rgb, scale));
    }

    public static ColorParticleOption ring(int rgb, float scale) {
        return ColorParticleOption.create(RING.get(), pack(rgb, scale));
    }

    public static ColorParticleOption ember(int rgb, float scale) {
        return ColorParticleOption.create(EMBER.get(), pack(rgb, scale));
    }

    /** A void mote {@code size} blocks across, tinted {@code rgb} (white keeps the sprite's own colours). */
    public static ColorParticleOption voidMote(int rgb, float size) {
        return ColorParticleOption.create(VOID_MOTE.get(), pack(rgb, size));
    }

    /** A spark {@code size} blocks across. */
    public static ColorParticleOption spark(int rgb, float size) {
        return ColorParticleOption.create(SPARK.get(), pack(rgb, size));
    }

    /** A flash {@code size} blocks across (up to 10). */
    public static ColorParticleOption flash(int rgb, float size) {
        return ColorParticleOption.create(FLASH.get(), pack(rgb, size));
    }

    /** A shard {@code size} blocks long at rest (it stretches with speed). */
    public static ColorParticleOption shard(int rgb, float size) {
        return ColorParticleOption.create(SHARD.get(), pack(rgb, size));
    }

    private static int pack(int rgb, float scale) {
        int a = scale <= 0 ? 0 : Math.max(1, Math.min(255, Math.round(scale * 25f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** The size hint back out of an option (1 when none was given). */
    public static float scaleOf(ColorParticleOption o) {
        float a = o.getAlpha();
        return a <= 0f ? 1f : a * 255f / 25f;
    }

    public static void register(IEventBus modBus) {
        PARTICLES.register(modBus);
    }
}
