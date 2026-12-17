package me.lovkar.wakingworld.titanspear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.UUID;

/**
 * The data component {@code wakingworld:titan_spear_power} (plan 2 section 2.2): a mirror of what the ledger says about the
 * stack's copy - its Awakening level, which abilities are unlocked, and who holds it - written only by
 * {@link TitanSpears#refreshState}. The client reads it to know what to wind up and what the wheel may show; the server
 * never trusts it and asks the ledger.
 *
 * @param level      the Awakening level, 1-4
 * @param unlocked   the unlock mask, one bit per {@link Ability}
 * @param holder     the player the copy is bound to, when the ledger knows one
 * @param holderName that player's name at the binding
 */
public record SpearPower(int level, int unlocked, Optional<UUID> holder, String holderName) {
    /** A marked spear before anything is won on it: Awakening I, the Rift and the Dash. */
    public static final SpearPower MARKED = new SpearPower(1, Ability.maskForLevel(1), Optional.empty(), "");
    /** A spear with no copy behind it (creative, the unlimited scope): Awakening IV, all five. */
    public static final SpearPower UNMARKED = new SpearPower(Ability.MAX_LEVEL, Ability.fullMask(), Optional.empty(), "");

    public static final Codec<SpearPower> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(1, Ability.MAX_LEVEL).fieldOf("level").forGetter(SpearPower::level),
            Codec.INT.fieldOf("unlocked").forGetter(SpearPower::unlocked),
            UUIDUtil.CODEC.optionalFieldOf("holder").forGetter(SpearPower::holder),
            Codec.STRING.optionalFieldOf("holder_name", "").forGetter(SpearPower::holderName)
    ).apply(i, SpearPower::new));

    public static final StreamCodec<ByteBuf, SpearPower> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpearPower::level,
            ByteBufCodecs.VAR_INT, SpearPower::unlocked,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), SpearPower::holder,
            ByteBufCodecs.STRING_UTF8, SpearPower::holderName,
            SpearPower::new);

    public SpearPower {
        holder = holder == null ? Optional.empty() : holder;
        holderName = holderName == null ? "" : holderName;
    }

    public boolean has(Ability ability) {
        return Ability.has(unlocked, ability);
    }
}
