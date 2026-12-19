package me.lovkar.wakingworld.titanspear;

/**
 * The charge of a use (round 3 plan section 3.1): how far a hold has come, from 0 at the ability's minimum to 1 at full charge, whether
 * it went on into an overcharge, and how the server's own count of ticks is reconciled with the one the holder's client reports.
 *
 * <p>Pure: no Minecraft classes and no config. Everything config-dependent ({@code spearFullChargeTicks}, {@code spearOverchargeTicks},
 * whether the Void Sigil is bound) is passed in, so the headless check can test every rule.</p>
 */
public final class SpearCharge {
    private SpearCharge() {
    }

    /** The minimum charge of any ability inside a combo window (round 3 plan 3.3). */
    public static final int COMBO_MIN_CHARGE = 2;
    /** How far, in ticks, a client's report may be from the server's own count and still be used as it is; beyond, it is clamped. */
    public static final int CHARGE_TOLERANCE = 3;
    /** A report older than this many ticks is ignored: the server keeps its own count. */
    public static final int REPORT_MAX_AGE = 5;

    /** The ticks a release needs before it fires: the ability's own minimum, or {@link #COMBO_MIN_CHARGE} inside a combo. */
    public static int minCharge(Ability a, boolean combo) {
        return combo ? COMBO_MIN_CHARGE : a.minCharge();
    }

    /** Full charge, never at or below the ability's own minimum (a config set below it would divide by zero or run backwards). */
    public static int fullPrime(Ability a, int full) {
        return Math.max(full, a.minCharge() + 1);
    }

    /**
     * The charge fraction of a hold of {@code held} ticks (round 3's rule, without the combo floor; the item and the HUD use the overload with
     * the floor): -1 below the minimum (the release does nothing), else 0 at the minimum rising
     * to 1 at full charge and staying there. In a combo the minimum is 2 and the span to full is the ability's own, so a combo reaches 1
     * that many ticks sooner.
     */
    public static float fraction(int held, Ability a, boolean combo, int full) {
        int min = minCharge(a, combo);
        if (held < min) return -1.0F;
        float f = (held - min) / (float) (fullPrime(a, full) - a.minCharge());
        return Math.max(0.0F, Math.min(1.0F, f));
    }

    /**
     * {@link #fraction(int, Ability, boolean, int)} with the combo's floor (the {@code spearComboCharge} key): inside a combo a hold that
     * reaches the combo minimum fires with at least {@code comboFloor} of the charge (1 = full charge from a quick click, 0 = round 3's
     * rule, the hold decides). Below the minimum it is still -1, and outside a combo the floor is not used. It never overcharges: that is
     * {@link #overcharged}'s rule alone, which goes by the held ticks.
     */
    public static float fraction(int held, Ability a, boolean combo, int full, double comboFloor) {
        float f = fraction(held, a, combo, full);
        if (!combo || f < 0.0F) return f;
        return Math.max(f, (float) Math.max(0.0, Math.min(1.0, comboFloor)));
    }

    /** Whether a hold went past full charge by {@code over} ticks; only with the Void Sigil bound. */
    public static boolean overcharged(int held, Ability a, boolean combo, int full, int over, boolean voidBound) {
        return voidBound && held >= fullPrime(a, full) - (a.minCharge() - minCharge(a, combo)) + over;
    }

    /**
     * The held count the server goes by: its own when there is no report or the report is older than {@link #REPORT_MAX_AGE} (or from
     * the future), else the report clamped to within {@link #CHARGE_TOLERANCE} of its own.
     */
    public static int reconcile(Integer report, int reportAge, int serverHeld) {
        if (report == null || reportAge < 0 || reportAge > REPORT_MAX_AGE) return serverHeld;
        return Math.max(serverHeld - CHARGE_TOLERANCE, Math.min(serverHeld + CHARGE_TOLERANCE, report));
    }

    /** The factor on the movement input while charging, before vanilla's x0.2: {@code spearChargeMoveSpeed} (0.2-1.0) over 0.2. */
    public static float moveScale(double speed) {
        return (float) (Math.max(0.2, Math.min(1.0, speed)) / 0.2);
    }

    public static double lerp(double a, double b, float f) {
        return a + (b - a) * f;
    }
}
