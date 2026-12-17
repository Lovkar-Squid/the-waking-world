package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;

/**
 * The five abilities of the Titan's Void Spear (plan 2 section 2.1), in wheel order: the table the item, the wheel, the
 * ledger's unlock mask and the probes all read. Pure data: {@link #cooldownTicks()} is the one method that asks the
 * config, and it is only called in a running game.
 */
public enum Ability {
    /** Awakening I. R1's throw, the rift and the way home. */
    RIFT("rift_throw", 10, 8, 0xB266FF, 1, true),
    /** Awakening I. */
    DASH("void_dash", 6, 6, 0x5CE1E6, 1, true),
    /** Awakening II. */
    VOLLEY("shard_volley", 8, 7, 0xE6D4FF, 2, true),
    /** Awakening III. */
    CHAIN("void_chain", 6, 8, 0x6B2FD8, 3, true),
    /** Awakening IV. White at the start of the leap, this violet at the impact. */
    SLAM("sky_slam", 12, 12, 0xB266FF, 4, true);

    /** How many abilities there are: the length of {@link SpearReady#readyAt()} and of the unlock mask. */
    public static final int COUNT = 5;
    /** The highest Awakening level. */
    public static final int MAX_LEVEL = 4;
    /** The chain's cooldown after a miss (plan 2.1), in ticks: 2 seconds. */
    public static final int CHAIN_MISS_COOLDOWN_TICKS = 40;

    private final String id;
    private final int minCharge;
    private final int defaultCooldownSeconds;
    private final int accent;
    private final int awakening;
    private final boolean fires;

    Ability(String id, int minCharge, int defaultCooldownSeconds, int accent, int awakening, boolean fires) {
        this.id = id;
        this.minCharge = minCharge;
        this.defaultCooldownSeconds = defaultCooldownSeconds;
        this.accent = accent;
        this.awakening = awakening;
        this.fires = fires;
    }

    /** Its place in the table, 0-4: the value of the {@code titan_spear_ability} component. */
    public int index() {
        return ordinal();
    }

    /** Its short id, for logs and the command. */
    public String id() {
        return id;
    }

    /** Ticks of holding right-click before a release does anything. */
    public int minCharge() {
        return minCharge;
    }

    public int defaultCooldownSeconds() {
        return defaultCooldownSeconds;
    }

    public int defaultCooldownTicks() {
        return defaultCooldownSeconds * 20;
    }

    /** The accent colour (0xRRGGBB) of its effects and its slice of the wheel. */
    public int accent() {
        return accent;
    }

    /** The Awakening level that unlocks it (1-4). */
    public int awakening() {
        return awakening;
    }

    /** True when the item fires it: all five are built (a spear that has not awakened one still answers "locked", from the ledger). */
    public boolean fires() {
        return fires;
    }

    /** Its bit in the unlock mask. */
    public int bit() {
        return 1 << ordinal();
    }

    /** The cooldown the server config says, in ticks. */
    public int cooldownTicks() {
        return 20 * switch (this) {
            case RIFT -> WakingConfig.spearCooldown();
            case DASH -> WakingConfig.spearDashCooldown();
            case VOLLEY -> WakingConfig.spearVolleyCooldown();
            case CHAIN -> WakingConfig.spearChainCooldown();
            case SLAM -> WakingConfig.spearSlamCooldown();
        };
    }

    /** Its display name's lang key (a full literal, so a grep finds every one). */
    public String nameKey() {
        return switch (this) {
            case RIFT -> "item.wakingworld.titan_spear.ability.rift_throw";
            case DASH -> "item.wakingworld.titan_spear.ability.void_dash";
            case VOLLEY -> "item.wakingworld.titan_spear.ability.shard_volley";
            case CHAIN -> "item.wakingworld.titan_spear.ability.void_chain";
            case SLAM -> "item.wakingworld.titan_spear.ability.sky_slam";
        };
    }

    /** The ability at a table index, or null when the number is not 0-4. */
    public static Ability byIndex(int index) {
        Ability[] all = values();
        return index >= 0 && index < all.length ? all[index] : null;
    }

    /** The unlock mask of an Awakening level (clamped 1-4): the abilities whose {@link #awakening()} is at most that. */
    public static int maskForLevel(int level) {
        int l = Math.max(1, Math.min(MAX_LEVEL, level));
        int mask = 0;
        for (Ability a : values()) if (a.awakening <= l) mask |= a.bit();
        return mask;
    }

    /** The mask with every ability: an unmarked spear (creative, the unlimited scope) has them all. */
    public static int fullMask() {
        return (1 << COUNT) - 1;
    }

    public static boolean has(int mask, Ability ability) {
        return (mask & ability.bit()) != 0;
    }

    /** The next unlocked ability after {@code from}, wheel order, wrapping round; {@code from} itself when it is the only one. */
    public static Ability next(int mask, Ability from) {
        for (int i = 1; i <= COUNT; i++) {
            Ability a = values()[(from.ordinal() + i) % COUNT];
            if (has(mask, a)) return a;
        }
        return from;
    }
}
