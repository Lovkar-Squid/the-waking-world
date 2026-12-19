package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCooldowns;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The local player's own record of his last accepted release, and with it the combo window (round 3 plan 3.3). The client and the server
 * see each other's state about a round trip late, so the client decides a combo and the server checks it: this record is written in
 * {@code TitanSpearItem.clientRelease} the moment a release is accepted, and does not wait for the stack's synced {@code SpearReady}.
 *
 * <p>A use of {@code ability} that began at game time {@code start} is a combo when {@code spearComboSeconds} is above 0, the ability is not
 * the one used last and the use began no later than the window's length after that release. The server then judges the same claim with
 * 4 ticks of grace ({@code SpearReady.COMBO_GRACE}). The rule itself is pure ({@link #windowOpen(int, long, int, int, long)}) so that the
 * headless check can run it.</p>
 */
public final class SpearComboClient {
    private SpearComboClient() {
    }

    private static int lastAbility = -1;
    private static long lastAt = Long.MIN_VALUE;
    private static boolean hinted;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearComboClient::onLoggingOut);
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    /** Forgets the last release (a new world, a respawn does not matter: the server's window is on the stack). */
    public static void clear() {
        lastAbility = -1;
        lastAt = Long.MIN_VALUE;
    }

    /**
     * The pure rule. A use of {@code ability} began at {@code start}; the last accepted release was of {@code lastAbility} at {@code lastAt}
     * and the window is {@code comboTicks} long (0: combos are off). It is open when the ability differs and the use began at or after that
     * release (a use cannot begin before the release that ended the last one: an earlier time is another world's clock) and no later than
     * {@code lastAt + comboTicks}.
     */
    public static boolean windowOpen(int lastAbility, long lastAt, int comboTicks, int ability, long start) {
        return comboTicks > 0 && lastAbility >= 0 && ability != lastAbility && start >= lastAt && start <= lastAt + comboTicks;
    }

    /** The window's length in ticks, from the config the server synced (0: off). */
    public static int comboTicks() {
        return SpearCooldowns.comboTicks(WakingConfig.spearComboSeconds());
    }

    /** Whether a use of {@code ability} that began at {@code start} is inside the window the last release opened. */
    public static boolean open(Ability ability, long start) {
        return windowOpen(lastAbility, lastAt, comboTicks(), ability.index(), start);
    }

    /**
     * How much of the window the last release opened is left at game time {@code now} plus {@code partial} ticks: 1 at the release, shrinking to 0 at its
     * end; -1 when no window is open (combos off, nothing released yet, or it has closed). The combo arc under the crosshair draws it.
     */
    public static float windowLeft(long now, float partial) {
        return windowLeft(lastAbility, lastAt, comboTicks(), now, partial);
    }

    /** {@link #windowLeft(long, float)} of a given record (pure, for the headless check): the last ability and its release time, and the window's length. */
    public static float windowLeft(int lastAbility, long lastAt, int comboTicks, long now, float partial) {
        if (comboTicks <= 0 || lastAbility < 0 || now < lastAt) return -1.0F;
        float left = (lastAt + comboTicks - (now + partial)) / comboTicks;
        return left > 0.0F ? Math.min(1.0F, left) : -1.0F;
    }

    /** The index of the ability released last (-1 before the first release): a combo needs another one. */
    public static int lastAbilityIndex() {
        return lastAbility;
    }

    /** Whether any ability may be picked at {@code now}, lock or not: the window the last release opened is still open (SpearKeys.pick). */
    public static boolean windowOpenNow(long now) {
        int ticks = comboTicks();
        return ticks > 0 && lastAbility >= 0 && now >= lastAt && now <= lastAt + ticks;
    }

    /**
     * An accepted release of {@code ability} at game time {@code now} (the client's own, after the checks the server makes too): it is the
     * last use, and opens the next window.
     */
    public static void used(Ability ability, long now) {
        lastAbility = ability.index();
        lastAt = now;
    }

    /**
     * A combo use starts (the local player's charge began inside the window, plan 3.3: "combo_chime plays when a combo use starts"): the
     * chime and - once per session, the first time - the "Combo!" hint.
     */
    public static void started() {
        SpearKeys.play(WakingSounds.SPEAR_COMBO_CHIME.get(), 1.0F);
        if (!hinted) {
            hinted = true;
            SpearKeys.say(Component.translatable("chat.wakingworld.titan_spear.combo"));
        }
    }

    /** The cut's sound (a move was cut short by the next ability). */
    public static void cutSound() {
        SpearKeys.play(WakingSounds.SPEAR_COMBO_CUT.get(), 1.0F);
    }

    /** Test seam: whether the hint has been shown this session. */
    public static boolean hinted() {
        return hinted;
    }
}
