package me.lovkar.wakingworld.titanspear;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * The data component {@code wakingworld:titan_spear_ready} (plan 2 section 2.2): when each ability can be used again, in overworld
 * game time, and until when the whole spear is locked after any ability (the 10-tick global lock). It lives on the stack, so
 * a cooldown follows the spear through a throw, a drop and a catch; {@code ItemCooldowns} is no longer used.
 *
 * <p>Pure and immutable: every change returns a new value, and the item writes it back onto the very stack in hand.</p>
 *
 * @param readyAt   one game time per {@link Ability}, in table order; always exactly {@link Ability#COUNT} entries
 * @param lockUntil the game time the global lock ends
 */
public record SpearReady(List<Long> readyAt, long lockUntil) {
    /** Every ability adds this global lock. */
    public static final int LOCK_TICKS = 10;
    /** The largest cooldown, in seconds, the config allows for any one ability (the maximum of every {@code spear*Cooldown} key). */
    public static final int MAX_ABILITY_COOLDOWN_SECONDS = 120;
    /** The largest surcharge, in seconds, the config allows for an ability carrying two elements ({@code spearDualCooldownSeconds}). */
    public static final int MAX_DUAL_SURCHARGE_SECONDS = 10;
    /**
     * The longest cooldown the config allows, a two-element ability at both maxima (120 + 10 s): a stamp further ahead than this
     * is from another clock and counts as expired. The config's ranges are built from the two constants above, so they stay in step.
     */
    public static final long MAX_COOLDOWN_TICKS = (MAX_ABILITY_COOLDOWN_SECONDS + MAX_DUAL_SURCHARGE_SECONDS) * 20L;

    public static final SpearReady NONE = new SpearReady(List.of(), 0L);

    public static final Codec<SpearReady> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("ready_at").forGetter(SpearReady::readyAt),
            Codec.LONG.fieldOf("lock_until").forGetter(SpearReady::lockUntil)
    ).apply(i, SpearReady::new));

    public static final StreamCodec<ByteBuf, SpearReady> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Ability.COUNT)), SpearReady::readyAt,
            ByteBufCodecs.VAR_LONG, SpearReady::lockUntil,
            SpearReady::new);

    /** What a use finds: free, locked for the moment, or cooling. */
    public enum Check {
        OK, BUSY, COOLING
    }

    /** A list of any length is made exactly {@link Ability#COUNT} long (missing entries are 0, extra ones dropped). */
    public SpearReady {
        List<Long> fixed = new ArrayList<>(Ability.COUNT);
        for (int i = 0; i < Ability.COUNT; i++) fixed.add(readyAt != null && i < readyAt.size() && readyAt.get(i) != null ? readyAt.get(i) : 0L);
        readyAt = List.copyOf(fixed);
    }

    public long readyAt(Ability ability) {
        return readyAt.get(ability.index());
    }

    /** Ticks left of an ability's cooldown at {@code now} (0 when it is ready). */
    public long remaining(Ability ability, long now) {
        long left = readyAt(ability) - now;
        return left <= 0 || left > MAX_COOLDOWN_TICKS ? 0 : left;
    }

    /** Ticks left of the global lock at {@code now}. */
    public long lockLeft(long now) {
        long left = lockUntil - now;
        return left <= 0 || left > LOCK_TICKS ? 0 : left;
    }

    /** Whether the ability can be used now: the global lock first, then its own cooldown. */
    public Check check(Ability ability, long now) {
        if (lockLeft(now) > 0) return Check.BUSY;
        return remaining(ability, now) > 0 ? Check.COOLING : Check.OK;
    }

    /** The value after using an ability at {@code now}: its cooldown starts, and the global lock. */
    public SpearReady used(Ability ability, long now, int cooldownTicks) {
        return withReadyAt(ability, now + cooldownTicks).withLock(now + LOCK_TICKS);
    }

    public SpearReady withReadyAt(Ability ability, long tick) {
        List<Long> next = new ArrayList<>(readyAt);
        next.set(ability.index(), tick);
        return new SpearReady(next, lockUntil);
    }

    public SpearReady withLock(long until) {
        return new SpearReady(readyAt, until);
    }
}
