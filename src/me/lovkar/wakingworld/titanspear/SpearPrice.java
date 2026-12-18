package me.lovkar.wakingworld.titanspear;

/**
 * The price the game suggests when a spear is handed over (plan 2 section 9.3), as plain arithmetic with no game in it so
 * HeadlessCheck can try the examples of the plan. The giver may ask anything from 0 to {@link #MAX}; this is only what the
 * hand-over screen fills in.
 *
 * <pre>round50(base x (1 + 0.5 x (a - 2)) x (1 + 0.25 x (cap - n) / max(1, cap - 1)) x (1 + min(0.4, 0.04 x e)))</pre>
 *
 * with {@code a} the abilities the copy has unlocked, {@code n} its number, {@code cap} the most copies there are, and
 * {@code e} the sum of the levels of its enchantments. A free copy (no cap) has a copy factor of 1.
 */
public final class SpearPrice {
    private SpearPrice() {
    }

    /** The dearest a giver may ask: the stall maximum of the hub. */
    public static final int MAX = 100_000;

    /** The suggestion, rounded to the nearest 50 and clamped to 0..{@link #MAX}. */
    public static int suggest(int base, int abilities, int n, int cap, boolean limited, int enchantLevels) {
        double byAbilities = 1.0 + 0.5 * (abilities - 2);
        double byNumber = limited ? 1.0 + 0.25 * (cap - n) / Math.max(1, cap - 1) : 1.0;
        double byEnchantments = 1.0 + Math.min(0.4, 0.04 * Math.max(0, enchantLevels));
        double raw = base * byAbilities * byNumber * byEnchantments;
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
