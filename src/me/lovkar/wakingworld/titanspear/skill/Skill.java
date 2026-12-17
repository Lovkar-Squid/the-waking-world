package me.lovkar.wakingworld.titanspear.skill;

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

    /** True while the holder's fall damage is cancelled (a dash: until {@code NO_FALL_UNTIL}). */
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

    /** Catches the timeline up to {@code now} (every tick since the last call runs, in order); true when the skill is finished. */
    public final boolean tick(long now) {
        int t = (int) Math.min(Integer.MAX_VALUE, now - t0);
        for (int i = done + 1; i <= t; i++) {
            at(i);
            done = i;
        }
        return over(t);
    }

    /** The last tick of the timeline that has run, or -1 before the first (test seam). */
    public int ran() {
        return done;
    }
}
