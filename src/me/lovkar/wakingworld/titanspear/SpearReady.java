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
 * <p>Round 3 (plan 3 section 3.3) adds what the combo window needs: the last ability used, until when its window is open, and the
 * cooldown total each ability got last (the client's wipe starts full from it). Old data loads with -1, 0 and five zeros.</p>
 *
 * <p>Pure and immutable: every change returns a new value, and the item writes it back onto the very stack in hand. It reads no
 * config: everything config-dependent (the cooldown total, the combo window's length) is passed in.</p>
 *
 * @param readyAt     one game time per {@link Ability}, in table order; always exactly {@link Ability#COUNT} entries
 * @param lockUntil   the game time the global lock ends
 * @param lastAbility the index of the ability used last, or -1 for none
 * @param comboUntil  the game time the combo window after that use closes; 0 for no window
 * @param spans       the cooldown total, in ticks, each ability got at its last use (0 before any); always {@link Ability#COUNT} entries
 */
public record SpearReady(List<Long> readyAt, long lockUntil, int lastAbility, long comboUntil, List<Integer> spans) {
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
    /** The longest combo window: {@code spearComboSeconds}' maximum of 5 s (its range is built from this). */
    public static final int MAX_COMBO_TICKS = 100;
    /** How late, in ticks, the server still takes a client's combo claim (network jitter). */
    public static final int COMBO_GRACE = 4;
    /** No cooldown totals yet: five zeros. */
    public static final List<Integer> NO_SPANS = List.of(0, 0, 0, 0, 0);

    public static final SpearReady NONE = new SpearReady(List.of(), 0L);

    public static final Codec<SpearReady> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("ready_at").forGetter(SpearReady::readyAt),
            Codec.LONG.fieldOf("lock_until").forGetter(SpearReady::lockUntil),
            Codec.INT.lenientOptionalFieldOf("last_ability", -1).forGetter(SpearReady::lastAbility),
            Codec.LONG.lenientOptionalFieldOf("combo_until", 0L).forGetter(SpearReady::comboUntil),
            Codec.INT.listOf().lenientOptionalFieldOf("spans", NO_SPANS).forGetter(SpearReady::spans)
    ).apply(i, SpearReady::new));

    /** {@code lastAbility} goes over the wire plus one, so the usual -1 costs one byte. */
    public static final StreamCodec<ByteBuf, SpearReady> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Ability.COUNT)), SpearReady::readyAt,
            ByteBufCodecs.VAR_LONG, SpearReady::lockUntil,
            ByteBufCodecs.VAR_INT.map(i -> i - 1, i -> i + 1), SpearReady::lastAbility,
            ByteBufCodecs.VAR_LONG, SpearReady::comboUntil,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(Ability.COUNT)), SpearReady::spans,
            SpearReady::new);

    /** What a use finds: free, locked for the moment, or cooling. */
    public enum Check {
        OK, BUSY, COOLING
    }

    /**
     * A list of any length is made exactly {@link Ability#COUNT} long (missing entries are 0, extra ones dropped); each span is held to
     * 0..{@link #MAX_COOLDOWN_TICKS}; a last ability outside the table reads as none, and a negative window as none.
     */
    public SpearReady {
        List<Long> fixed = new ArrayList<>(Ability.COUNT);
        for (int i = 0; i < Ability.COUNT; i++) fixed.add(readyAt != null && i < readyAt.size() && readyAt.get(i) != null ? readyAt.get(i) : 0L);
        readyAt = List.copyOf(fixed);
        List<Integer> s = new ArrayList<>(Ability.COUNT);
        for (int i = 0; i < Ability.COUNT; i++) {
            Integer v = spans != null && i < spans.size() ? spans.get(i) : null;
            s.add(v == null ? 0 : (int) Math.max(0L, Math.min(MAX_COOLDOWN_TICKS, v)));
        }
        spans = List.copyOf(s);
        if (lastAbility < -1 || lastAbility >= Ability.COUNT) lastAbility = -1;
        if (comboUntil < 0L) comboUntil = 0L;
    }

    /** The round-2 shape: no last ability, no window, no totals. */
    public SpearReady(List<Long> readyAt, long lockUntil) {
        this(readyAt, lockUntil, -1, 0L, NO_SPANS);
    }

    public long readyAt(Ability ability) {
        return readyAt.get(ability.index());
    }

    /** The cooldown total the ability got at its last use, in ticks (0 before any). */
    public int spans(Ability ability) {
        return spans.get(ability.index());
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

    /** Whether the ability can be used now: the global lock first, then its own cooldown (outside a combo). */
    public Check check(Ability ability, long now) {
        return check(ability, now, false);
    }

    /**
     * Whether the ability can be used now. A combo skips the global lock, except for the ability that was used last (it is busy inside
     * the lock whatever the claim); its own cooldown always applies.
     */
    public Check check(Ability ability, long now, boolean combo) {
        if (lockLeft(now) > 0 && (!combo || ability.index() == lastAbility)) return Check.BUSY;
        return remaining(ability, now) > 0 ? Check.COOLING : Check.OK;
    }

    /**
     * Whether a use of {@code ability} that began at {@code start} falls in the combo window: there is one, the ability differs from the
     * last, and the use began no later than {@code grace} ticks after the window closed. A window further ahead than the longest one is
     * from another clock and counts as none.
     */
    public boolean comboWindow(Ability ability, long start, int grace) {
        return comboUntil > 0 && ability.index() != lastAbility && start <= comboUntil + grace && comboUntil - start <= MAX_COMBO_TICKS;
    }

    /** The value after using an ability at {@code now} with no combo window (round 2). */
    public SpearReady used(Ability ability, long now, int cooldownTicks) {
        return used(ability, now, cooldownTicks, 0);
    }

    /**
     * The value after using an ability at {@code now}: its cooldown of {@code total} ticks starts, and the global lock; it is the last
     * ability, its combo window of {@code comboTicks} opens (0: none), and {@code total} is its span.
     */
    public SpearReady used(Ability ability, long now, int total, int comboTicks) {
        List<Long> next = new ArrayList<>(readyAt);
        next.set(ability.index(), now + total);
        List<Integer> nextSpans = new ArrayList<>(spans);
        nextSpans.set(ability.index(), total);
        return new SpearReady(next, now + LOCK_TICKS, ability.index(), comboTicks > 0 ? now + comboTicks : 0L, nextSpans);
    }

    public SpearReady withReadyAt(Ability ability, long tick) {
        List<Long> next = new ArrayList<>(readyAt);
        next.set(ability.index(), tick);
        return new SpearReady(next, lockUntil, lastAbility, comboUntil, spans);
    }

    public SpearReady withLock(long until) {
        return new SpearReady(readyAt, until, lastAbility, comboUntil, spans);
    }
}
