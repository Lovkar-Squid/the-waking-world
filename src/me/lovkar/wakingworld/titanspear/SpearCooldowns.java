package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable;

/**
 * Every cooldown a use of the spear costs (round 3 plan section 2, "Cooldown effects"), in this order: the config's seconds for the
 * ability plus the dual-element surcharge; x {@code spearOverchargeCooldownScale} when overcharged; x (1 - {@code spearHeartCooldownCut})
 * with the Heart of the End bound; a Chain miss takes at most {@link Ability#CHAIN_MISS_COOLDOWN_TICKS}; then clamped to
 * {@link SpearReady#MAX_COOLDOWN_TICKS}, so the stamp's clock guard never mistakes it for one from another clock.
 *
 * <p>{@link #ticks} is the pure rule (the headless check runs its table); {@link #total} feeds it the config.</p>
 */
public final class SpearCooldowns {
    private SpearCooldowns() {
    }

    /**
     * The pure rule: {@code baseWithDual} (the config's ticks plus the dual surcharge), scaled by the overcharge and the Heart, rounded
     * once, then the Chain-miss minimum and the clamp.
     */
    public static int ticks(int baseWithDual, boolean over, double overScale, boolean heart, double heartCut, boolean miss) {
        double x = baseWithDual;
        if (over) x *= overScale;
        if (heart) x *= 1.0 - heartCut;
        int r = (int) Math.round(x);
        if (miss) r = Math.min(Ability.CHAIN_MISS_COOLDOWN_TICKS, r);
        return (int) Math.max(0L, Math.min(SpearReady.MAX_COOLDOWN_TICKS, r));
    }

    /** The cooldown, in ticks, of a use of {@code a} with the elements of {@code mask}, from the server config. */
    public static int total(Ability a, int mask, boolean over, boolean heart, boolean miss) {
        int base = ElementTable.dualCooldownTicks(mask, a.cooldownTicks(), WakingConfig.spearDualCooldownSeconds());
        return ticks(base, over, WakingConfig.spearOverchargeCooldownScale(), heart, WakingConfig.spearHeartCooldownCut(), miss);
    }

    /** The combo window, in ticks, for {@code spearComboSeconds} (0 = no window), at most {@link SpearReady#MAX_COMBO_TICKS}. */
    public static int comboTicks(double seconds) {
        return (int) Math.max(0L, Math.min(SpearReady.MAX_COMBO_TICKS, Math.round(seconds * 20.0)));
    }
}
