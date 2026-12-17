package me.lovkar.wakingworld.titanspear;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * The data component {@code wakingworld:titan_spear_state} (plan 2.6). The client has no ledger and does
 * not know the scope, so this synced value is the only thing the tooltip, the throw and the attributes read.
 * No component at all means {@link #OK}.
 *
 * <ul>
 *   <li>{@link #OK}: a working copy (and every copy under the unlimited scope);</li>
 *   <li>{@link #HOLLOW_UNWON}: on a limited server, a stack that was never won here (no mark, or a free copy
 *       carried over from singleplayer);</li>
 *   <li>{@link #HOLLOW_STALE}: on a limited server, a stack whose token is not the ledger's current one (an old
 *       stack after a reissue, a clone, a crash duplicate).</li>
 * </ul>
 */
public enum SpearState implements StringRepresentable {
    OK("ok"), HOLLOW_UNWON("hollow_unwon"), HOLLOW_STALE("hollow_stale");

    public static final Codec<SpearState> CODEC = StringRepresentable.fromEnum(SpearState::values);
    public static final StreamCodec<ByteBuf, SpearState> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)], SpearState::ordinal);

    private final String id;

    SpearState(String id) {
        this.id = id;
    }

    public boolean hollow() {
        return this != OK;
    }

    @Override
    public String getSerializedName() {
        return id;
    }
}
