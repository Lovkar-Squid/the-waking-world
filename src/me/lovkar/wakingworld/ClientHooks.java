package me.lovkar.wakingworld;

import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.UUID;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.mage.MageEntity;
import me.lovkar.wakingworld.story.Cinematics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;

public interface ClientHooks {
    ClientHooks NONE = new ClientHooks() {
    };

    /** A tremor felt at full strength at {@code at} (degrees of camera wobble), fading to nothing at {@code range} blocks. */
    default void shakeAt(Vec3 at, float strength, double range) {
    }

    /**
     * The Titan's Void Spear in the air, once a client tick: the trail, the rift swirl and the sound loops that follow it
     * (the real work is in client/TitanSpearClient, so this interface stays free of client classes).
     */
    default void spearFlight(net.minecraft.world.entity.Entity spear) {
    }

    /**
     * A spear effect to play (plan 2 section 2.4): the server decided, this performs it. Does nothing until the effects exist;
     * the holder's own client ignores its own start kinds, which it played at once.
     */
    default void spearFx(me.lovkar.wakingworld.titanspear.SpearFx fx) {
    }

    /**
     * The sigil screen's state (sigil plan 5.6), to the holder alone: open, refresh or close. Real work: client/spear/SigilScreen.
     */
    default void sigilState(me.lovkar.wakingworld.network.WakingNet.SigilState state) {
    }

    /**
     * Opens the Sigil Altar's screen (sigil plan 5.3), the {@code OpenTrade} pattern: the server's {@code SigilState(open)} reaches
     * {@link #sigilState} and, when no sigil screen is up, comes here. Real work: client/spear/SigilScreen.
     */
    default void openSigils(me.lovkar.wakingworld.network.WakingNet.SigilState state) {
    }

    /**
     * The hand-over screen (plan 2 section 9.1 step 3): the giver asked to hand the spear in his hand to {@code target}; the server
     * suggests {@code suggested} Ink, and {@code inkAvailable} says whether there is Ink here at all. Real work: client/spear/HandoverScreen.
     */
    default void handoverOpen(java.util.UUID target, String targetName, long suggested, boolean inkAvailable) {
    }

    /**
     * The holder's own client starts a Void Dash (plan 2 section 2.4: motion is predicted, like vanilla's Riptide): {@code start} is
     * the middle of the body, {@code dir} the unit direction of the plan, {@code length} the blocks the world lets it go out of the
     * charge's {@code range}, {@code speed} blocks a tick for {@code ticks} ticks (round 3: they grow with the charge). The
     * real work is in client/spear/SpearMotionClient.
     */
    default void spearDash(net.minecraft.world.entity.player.Player player, Vec3 start, Vec3 dir, double length, double range, double speed, int ticks) {
    }

    /**
     * The holder's own client released a Void Chain (plan 2 section 4.4): it only notes the moment, because what the ray found
     * (and so whether he is moved, and where to) comes from the server's CHAIN_THROW packet. Real work: client/spear/SpearMotionClient.
     */
    default void spearChainReleased(net.minecraft.world.entity.player.Player player) {
    }

    /**
     * The holder's own client released a charged spear: whatever the ability, his hand and arms go into its beat (plan 2 section 5, W9).
     * Called once per main-hand release, after the checks the server makes too (charged, working, not refused). Real work: client/spear/SpearAnim.
     */
    default void spearReleased(net.minecraft.world.entity.player.Player player, me.lovkar.wakingworld.titanspear.Ability ability) {
    }

    /**
     * The ability a use of the spear in the local player's main hand fires (round 3 plan 3.3): the pending pick first (what the wheel and the
     * hotbar show, though the server may not have taken it yet), else the stack's selection. The use, its refusal, the release and the
     * charge pose all go by it, and the use intent tells the server. Real work: client/spear/SpearKeys.displayed.
     */
    default me.lovkar.wakingworld.titanspear.Ability spearUseAbility(ItemStack stack) {
        return me.lovkar.wakingworld.item.TitanSpearItem.selected(stack);
    }

    /**
     * A main-hand use of the spear begins on the local client, before it asks {@link #spearUseAbility} what it fires: a wheel-key press made
     * with the click or just before it, whose tap would otherwise only be taken on the key's release, is taken now, so the use fires the
     * next ability (R3c's "V and right-click pressed together"). Real work: client/spear/SpearKeys.beforeUse.
     */
    default void spearUseBegins(ItemStack stack) {
    }

    /**
     * Whether a use of {@code ability} that began at game time {@code start} is inside the combo window the local player's own last release
     * opened (round 3 plan 3.3): the client decides, the server checks. Real work: client/spear/SpearComboClient.
     */
    default boolean spearComboOpen(me.lovkar.wakingworld.titanspear.Ability ability, long start) {
        return false;
    }

    /**
     * The local player's own accepted release of {@code ability}, at game time {@code now}: written as the last use (it opens the next combo
     * window). Real work: client/spear/SpearComboClient.
     */
    default void spearComboUsed(me.lovkar.wakingworld.titanspear.Ability ability, long now) {
    }

    /** The local player's use that just began is a combo: the chime and the first-time "Combo!" hint. Real work: client/spear/SpearComboClient. */
    default void spearComboStarted() {
    }

    /**
     * A combo release of a moving ability cuts the local player's own motion (a slam, a grapple, a dash) before the new one starts
     * (round 3 plan 3.3). Real work: client/spear/SpearMotionClient.cut.
     */
    default void spearCut(net.minecraft.world.entity.player.Player player) {
    }

    /** The holder's own client starts a Sky Slam (plan 2 section 2.4: predicted at the release). Real work: client/spear/SpearMotionClient. */
    default void spearSlam(net.minecraft.world.entity.player.Player player) {
    }

    /** A tremor right here, whatever the distance. */
    default void shake(float strength) {
    }

    /** A ground wave leaving {@code from} that will reach the camera a moment later. */
    default void wave(Vec3 from, double speed, double maxRadius, float strength) {
    }

    /** The moon has turned red, or it has not any more: the sky and the fog go with it. */
    default void landCard(String name, String lore, String kind, net.minecraft.core.BlockPos at) {
    }

    default void omen(int tint, int ticks) {
    }

    default void atlas(String lands) {
    }

    default void bloodMoon(boolean on) {
    }

    /** Opens the Waker's Almanac. */
    default void openAlmanac() {
    }


    /** Open the Wayfarer's Chart on this client. */
    default void openAtlas() {
    }

    /** Unfolds a Dead Letter. */
    default void openLetter(net.minecraft.world.item.ItemStack stack) {
    }

    /** An audience with a king. */
    default void openKing(me.lovkar.wakingworld.kingdom.KingEntity king) {
    }

    default void openMage(MageEntity var1) {
    }

    /** A trader's stall: their offers, in the kingdom's own screen. */
    default void openTrade(me.lovkar.wakingworld.kingdom.TownsfolkEntity trader, net.minecraft.world.item.trading.MerchantOffers offers) {
    }

    /** A run of the director begins: draw the world at this render distance until the cut. */
    default void cineSetup(int renderDistance) {
    }

    /** The director's camera path: the client becomes the camera. */
    default void cineStart(java.util.List<me.lovkar.wakingworld.story.Cinematics.Key> keys, int fadeIn, int fadeOut, boolean bossBar) {
    }

    /** Cut: the player is a player again. */
    default void cineStop() {
    }

    /** A piece of a letter's voice, or its status (see WakingNet.VoiceData). */
    default void voiceData(java.util.UUID id, int status, int index, int total, byte[] data) {
    }

    /** What the client knows of a letter's voice: "ready", "pending", or null when there is none (or no word yet). Asks if it has not. */
    default String voiceState(java.util.UUID id) {
        return null;
    }
}
