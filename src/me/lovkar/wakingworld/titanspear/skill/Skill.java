package me.lovkar.wakingworld.titanspear.skill;

import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * One running use of an ability on the server (plan 2 section 2.4): a timeline in game ticks from the release ({@code t = 0})
 * that deals the damage, plays the sounds and ends by itself. The server never sets the holder's velocity; a player's motion
 * is predicted by his own client, and this only runs the same clock for the hits, the fall protection and the cleanup.
 *
 * <p>{@link me.lovkar.wakingworld.titanspear.SpearSkills} ticks every running skill once a server tick, and drops them when
 * the holder logs out, dies, changes dimension or mounts.</p>
 */
public abstract class Skill {
    protected final ServerPlayer player;
    protected final ServerLevel level;
    /** The overworld game time of the release (the clock cooldowns are written in). */
    protected final long t0;
    private int done = -1;
    /** The tick this skill was cut short at (round 3 plan 3.3), or -1 while it was not. */
    private int cutAt = -1;
    /** The first tick after the cut at which the holder was seen landed, or -1 until then. */
    private int cutLanded = -1;

    protected Skill(ServerPlayer player, ServerLevel level, long t0) {
        this.player = player;
        this.level = level;
        this.t0 = t0;
    }

    public ServerPlayer player() {
        return player;
    }

    public ServerLevel level() {
        return level;
    }

    public long startedAt() {
        return t0;
    }

    /** A short name for logs and the probes: "dash", "volley". */
    public abstract String name();

    /** Runs the events of one tick of the timeline ({@code t} counts from the release). */
    protected abstract void at(int t);

    /** True once nothing more will happen at tick {@code t} or later. */
    protected abstract boolean over(int t);

    /** True while the holder's fall damage is cancelled (a dash or a cut skill: until he lands; a chain or a slam: for a fixed time after its end). */
    public boolean noFall(long now) {
        return false;
    }

    /**
     * True while the skill is still doing its thing and the holder may not start another moving ability (a grapple or a slam;
     * their fall-protection tail after the end does not count). The default is false: a dash and a volley are over in a few ticks.
     */
    public boolean moving() {
        return false;
    }

    /**
     * Cuts this skill short at {@code now} (round 3 plan 3.3, the one rule: a combo release of a moving ability cuts every running moving skill
     * of its holder first). It does nothing to a skill that is not {@link #moving()} or was cut already, and says whether it cut. What stops is
     * the skill's own ({@link #onCut}: no dive and no impact for a slam, the chain let go, the dash's travel ended); what stays is fall
     * protection until the holder lands ({@link SpearMotion#noFall} with {@code motionEnd} = the cut tick).
     */
    public final boolean cut(long now) {
        if (cutAt >= 0 || !moving()) return false;
        int t = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, now - t0));
        cutAt = t;
        onCut(t);
        return true;
    }

    /** What this skill does the moment it is cut at tick {@code t}: stop its own motion and what hangs on it. Nothing for a skill that never moves its holder. */
    protected void onCut(int t) {
    }

    /** The tick this skill was cut at, or -1 (test seam). */
    public final int cutAt() {
        return cutAt;
    }

    /** Whether this skill was cut short. */
    public final boolean wasCut() {
        return cutAt >= 0;
    }

    /** The first tick after the cut at which the holder was seen landed, or -1 (test seam). */
    public final int cutLandedAt() {
        return cutLanded;
    }

    /** The cut's fall protection: until the first landing after the cut (at most {@link SpearMotion#NO_FALL_CAP} ticks), two ticks more after it. */
    protected final boolean cutNoFall(long now) {
        return SpearMotion.noFall((int) Math.min(Integer.MAX_VALUE, now - t0), cutAt, cutLanded);
    }

    /** A cut skill is over once its protection has run out; the cap and the grace keep a holder who never lands from keeping it for ever. */
    protected final boolean cutOver(int t) {
        return !SpearMotion.noFall(t, cutAt, cutLanded) || t > cutAt + SpearMotion.NO_FALL_CAP + SpearMotion.STATE_GRACE;
    }

    /** True while the holder is on the ground, in a fluid, on a ladder or gliding: what a landing is for the fall protection. */
    protected final boolean landedNow() {
        return player.onGround() || player.isInWater() || player.isInLava() || player.onClimbable() || player.isFallFlying();
    }

    /** Catches the timeline up to {@code now} (every tick since the last call runs, in order); true when the skill is finished. */
    public final boolean tick(long now) {
        int t = (int) Math.min(Integer.MAX_VALUE, now - t0);
        for (int i = done + 1; i <= t; i++) {
            at(i);
            if (cutAt >= 0 && cutLanded < 0 && i > cutAt && landedNow()) cutLanded = i;
            done = i;
        }
        return over(t);
    }

    /** The last tick of the timeline that has run, or -1 before the first (test seam). */
    public int ran() {
        return done;
    }
}
