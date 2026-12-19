package me.lovkar.wakingworld.titanspear;

import io.netty.buffer.ByteBuf;
import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Server -> client (plan 2 section 2.4): the one payload that tells nearby clients which spear effect to play. The server
 * decides, the client performs. Under 100 bytes even for the largest volley (five ids and five ticks), sent with
 * {@code PacketDistributor.sendToPlayersNear} to players within 96 blocks, at most two per use.
 *
 * <p>This chunk only defines and routes it: {@code ClientHooks.spearFx} does nothing until the effects are built. The
 * holder's own client ignores its own start kinds (it played them at once) except {@link #CHAIN_THROW},
 * {@link #SLAM_IMPACT} and {@link #ABORT}.</p>
 *
 * <p>The seed (round 3 plan 3.7, 3.10): its low 57 bits are the effect's own random seed, bit 57 ({@link #OVER_BIT}) says the use was
 * overcharged, and the top six bits are the elements of the cast ({@link #MASK_SHIFT}). Only {@link #tag} sets them, inside every
 * {@code WakingNet.sendSpearFx*}.</p>
 *
 * <p>The layouts round 3 adds (each kind keeps its round-2 fields; the chunks named fill them):</p>
 * <ul>
 *   <li>{@link #CHAIN_THROW}: {@code ticks[1] = round(1000 f)}, the charge fraction of the throw (R3b);</li>
 *   <li>{@link #DASH}: {@code ticks = {dashTicks, round(1000 f)}} (R3b);</li>
 *   <li>{@link #SLAM_IMPACT}: {@code b} = (radius, bonus, apex - land) as in round 2 and {@code ids} stay the statuses the impact landed (the marks go
 *   over them); whether it was a water slam is read from {@code b.x} and the over bit ({@code SpearMotion.slamWater}), not carried in a list (R3e);</li>
 *   <li>{@link #SOUL}: {@code a} = the holder, {@code ids} = up to 5 victims, {@code ticks} = 0 for a hit or 1 for a kill, one per id (R3d);</li>
 *   <li>{@link #CHAIN_GROUP}: {@code ids} = the extra targets of an overcharged chain, {@code ticks = {hookTick}} (R3e).</li>
 * </ul>
 *
 * @param kind     one of the kind constants below
 * @param entityId the entity the effect is about (the holder, a target, a spear), or -1
 * @param a        the first point (a start, a place)
 * @param b        the second point (an end, a direction)
 * @param ids      entity ids (the shards' targets), at most 5
 * @param ticks    tick offsets, one per id or per wave, at most 5
 * @param seed     the effect's random seed, so every client draws the same shapes
 */
public record SpearFx(byte kind, int entityId, Vec3 a, Vec3 b, int[] ids, int[] ticks, long seed) implements CustomPacketPayload {
    public static final byte DASH = 0, VOLLEY = 1, CHAIN_THROW = 2, CHAIN_END = 3, SLAM_START = 4, SLAM_IMPACT = 5, AWAKEN = 6,
            ARRIVE = 7, RITE_START = 8, RITE_END = 9, ABORT = 10,
            /** The sigil ritual at an altar (sigil plan 5.6): start (a = the altar's top centre, ids = element and socketed mask, ticks[0] = length), end, break. */
            SOCKET_START = 11, SOCKET_END = 12,
            /** The statuses a cast landed (up to 5 targets, with their durations); a = the cast's place. */
            ELEMENT_APPLY = 13,
            /** A sigil ritual that broke: never the ability {@link #ABORT}, which the holder's motion prediction reacts to. */
            SOCKET_ABORT = 14,
            /** Life steal (round 3 plan 3.8): the souls torn from up to five victims fly to the holder. */
            SOUL = 15,
            /** An overcharged chain's group (round 3 plan 3.7): thinner chains from the hook to the extra targets. */
            CHAIN_GROUP = 16;
    /** The bits of {@code seed} the element mask takes: the top six. */
    public static final int MASK_SHIFT = 58;
    /** The bit of {@code seed} that says the use was overcharged (round 3 plan 3.7). */
    public static final int OVER_BIT = 57;
    /** The effect's own random part of the seed: the low 57 bits. */
    private static final long SEED_BITS = (1L << OVER_BIT) - 1L;
    /** The most ids or ticks one payload carries. */
    public static final int MAX_LIST = 5;

    public static final Type<SpearFx> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "spear_fx"));

    public static final StreamCodec<ByteBuf, SpearFx> CODEC = new StreamCodec<>() {
        @Override
        public SpearFx decode(ByteBuf buf) {
            byte kind = buf.readByte();
            int entityId = ByteBufCodecs.VAR_INT.decode(buf);
            Vec3 a = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Vec3 b = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            int[] ids = readInts(buf);
            int[] ticks = readInts(buf);
            long seed = buf.readLong();
            return new SpearFx(kind, entityId, a, b, ids, ticks, seed);
        }

        @Override
        public void encode(ByteBuf buf, SpearFx fx) {
            buf.writeByte(fx.kind);
            ByteBufCodecs.VAR_INT.encode(buf, fx.entityId);
            buf.writeDouble(fx.a.x).writeDouble(fx.a.y).writeDouble(fx.a.z);
            buf.writeDouble(fx.b.x).writeDouble(fx.b.y).writeDouble(fx.b.z);
            writeInts(buf, fx.ids);
            writeInts(buf, fx.ticks);
            buf.writeLong(fx.seed);
        }
    };

    public SpearFx {
        a = a == null ? Vec3.ZERO : a;
        b = b == null ? Vec3.ZERO : b;
        ids = ids == null ? new int[0] : ids;
        ticks = ticks == null ? new int[0] : ticks;
    }

    /** A payload with no ids or ticks. */
    public static SpearFx of(byte kind, int entityId, Vec3 a, Vec3 b, long seed) {
        return new SpearFx(kind, entityId, a, b, new int[0], new int[0], seed);
    }

    /**
     * The seed with the elements of the cast in its top six bits (sigil plan 7), not overcharged: the low 57 bits are the effect's own
     * random seed and keep their value, so a cast with no elements reads as 0 and draws what it always drew.
     */
    public static long tag(long seed, int mask) {
        return tag(seed, mask, false);
    }

    /**
     * The seed with the elements of the cast in its top six bits and, when {@code over}, the overcharge bit 57 (round 3 plan 3.7): the low
     * 57 bits are the effect's own random seed and keep their value. Every send goes through this.
     */
    public static long tag(long seed, int mask, boolean over) {
        return (seed & SEED_BITS) | (over ? 1L << OVER_BIT : 0L) | ((long) (mask & 63) << MASK_SHIFT);
    }

    /** Whether a tagged seed says the use was overcharged. */
    public static boolean isOver(long seed) {
        return ((seed >>> OVER_BIT) & 1L) != 0L;
    }

    /** Whether {@code p} is within {@code r} blocks of {@code a} or of {@code b}: who sees an effect that spans from one to the other. */
    public static boolean spanReaches(Vec3 p, Vec3 a, Vec3 b, double r) {
        double rr = r * r;
        return p.distanceToSqr(a) <= rr || p.distanceToSqr(b) <= rr;
    }

    /** The element mask a tagged seed carries. */
    public static int elementsOf(long seed) {
        return (int) ((seed >>> MASK_SHIFT) & 63L);
    }

    /** This effect with another seed. */
    public SpearFx withSeed(long newSeed) {
        return new SpearFx(kind, entityId, a, b, ids, ticks, newSeed);
    }

    private static void writeInts(ByteBuf buf, int[] values) {
        int n = Math.min(values.length, MAX_LIST);
        ByteBufCodecs.VAR_INT.encode(buf, n);
        for (int i = 0; i < n; i++) ByteBufCodecs.VAR_INT.encode(buf, values[i]);
    }

    private static int[] readInts(ByteBuf buf) {
        int n = ByteBufCodecs.VAR_INT.decode(buf);
        if (n < 0 || n > MAX_LIST) throw new IllegalArgumentException("SpearFx list of " + n);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = ByteBufCodecs.VAR_INT.decode(buf);
        return out;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
