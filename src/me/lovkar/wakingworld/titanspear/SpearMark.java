package me.lovkar.wakingworld.titanspear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

/**
 * The data component {@code wakingworld:titan_spear_mark}: which copy a Titan's Void Spear is (plan 2.6).
 *
 * @param n         the copy's number, 1-based, on its own counter (limited copies and free copies count apart)
 * @param cap       {@code spearMaxCopies} when it was claimed, for a limited copy; 0 for a free one
 * @param limited   claimed under the limited scope (a dedicated server) or not (singleplayer, LAN)
 * @param owner     who claimed it: the engraving never changes, even when the spear is given away
 * @param ownerName their profile name at the claim
 * @param token     the ledger's token for this copy when this stack last moved; an old token means a stale stack
 */
public record SpearMark(int n, int cap, boolean limited, UUID owner, String ownerName, long token) {
    public static final Codec<SpearMark> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("n").forGetter(SpearMark::n),
            Codec.INT.fieldOf("cap").forGetter(SpearMark::cap),
            Codec.BOOL.fieldOf("limited").forGetter(SpearMark::limited),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(SpearMark::owner),
            Codec.STRING.fieldOf("owner_name").forGetter(SpearMark::ownerName),
            Codec.LONG.fieldOf("token").forGetter(SpearMark::token)
    ).apply(i, SpearMark::new));

    public static final StreamCodec<ByteBuf, SpearMark> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpearMark::n,
            ByteBufCodecs.VAR_INT, SpearMark::cap,
            ByteBufCodecs.BOOL, SpearMark::limited,
            UUIDUtil.STREAM_CODEC, SpearMark::owner,
            ByteBufCodecs.STRING_UTF8, SpearMark::ownerName,
            ByteBufCodecs.VAR_LONG, SpearMark::token,
            SpearMark::new);

    /** The same mark with a new token (a rotation, plan 2.5). */
    public SpearMark withToken(long newToken) {
        return new SpearMark(n, cap, limited, owner, ownerName, newToken);
    }

    /** "I/5" for a limited copy, "VII" for a free one: Roman numerals for the number, the cap in digits. */
    public String label() {
        return label(n, cap, limited);
    }

    public static String label(int n, int cap, boolean limited) {
        return limited ? SpearRules.roman(n) + "/" + cap : SpearRules.roman(n);
    }
}
