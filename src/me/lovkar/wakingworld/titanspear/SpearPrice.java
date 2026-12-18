package me.lovkar.wakingworld.titanspear;

/**
 * The price the game suggests when a spear is handed over (plan 2 section 9.3), as plain arithmetic with no game in it so
 * HeadlessCheck can try the examples of the plan. The giver may ask anything from 0 to {@link #MAX}; this is only what the
 * hand-over screen fills in.
 *
 * <pre>round50(base x (1 + 0.5 x (a - 2)) x (1 + 0.25 x (cap - n) / max(1, cap - 1)) x (1 + min(0.4, 0.04 x e)))</pre>
 *
 * times {@code (1 + sigilPriceStep x s)} before the rounding, with {@code a} the abilities the copy has unlocked, {@code n} its number,
 * {@code cap} the most copies there are, {@code e} the sum of the levels of its enchantments and {@code s} the sigils socketed (0
 * without any). A free copy (no cap) has a copy factor of 1.
 */
public final class SpearPrice {
    private SpearPrice() {
    }

    /** The dearest a giver may ask: the stall maximum of the hub. */
    public static final int MAX = 100_000;

    /** The suggestion, rounded to the nearest 50 and clamped to 0..{@link #MAX}: a copy with no sigils socketed (the price of round 2). */
    public static int suggest(int base, int abilities, int n, int cap, boolean limited, int enchantLevels) {
        return suggest(base, abilities, n, cap, limited, enchantLevels, 0, 0.0);
    }

    /**
     * The same with the sigils (sigil plan 6): the price is also multiplied by {@code 1 + step x sigils}, {@code sigils} being how many
     * of the six are socketed, before the rounding.
     */
    public static int suggest(int base, int abilities, int n, int cap, boolean limited, int enchantLevels, int sigils, double step) {
        double byAbilities = 1.0 + 0.5 * (abilities - 2);
        double byNumber = limited ? 1.0 + 0.25 * (cap - n) / Math.max(1, cap - 1) : 1.0;
        double byEnchantments = 1.0 + Math.min(0.4, 0.04 * Math.max(0, enchantLevels));
        double bySigils = 1.0 + step * Math.max(0, Math.min(6, sigils));
        double raw = base * byAbilities * byNumber * byEnchantments * bySigils;
        return clamp(round50(raw));
    }

    /** The nearest multiple of 50 (a half goes up). */
    public static long round50(double value) {
        return Math.round(value / 50.0) * 50L;
    }

    /** A price brought into 0..{@link #MAX}. */
    public static int clamp(long price) {
        return (int) Math.max(0L, Math.min(MAX, price));
    }

    /** Whether a price a client sent may be taken at all. */
    public static boolean valid(long price) {
        return price >= 0 && price <= MAX;
    }
}
