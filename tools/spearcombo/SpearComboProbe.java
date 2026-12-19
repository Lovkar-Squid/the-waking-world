package me.lovkar.wwspearcombo;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCharge;
import me.lovkar.wakingworld.titanspear.SpearChargeReports;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.skill.Chain;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import me.lovkar.wakingworld.titanspear.skill.Slam;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear round 3, chunk R3c (docs/PLAN-TITAN-SPEAR-3.md, 3.3 and 4.3 spearcombo), on the dedicated rig, at the
 * defaults (combo window 1.5 s). A use goes the way the network brings it: the client's intent is stored where its payload handler stores it,
 * the item's {@code use} runs, and the release has the server's own count of ticks held. FakePlayers neither move nor tick, so a skill's clock is
 * the server's and the holder's feet are set by hand. One scene per rule:
 * <ol start="0">
 *   <li>setup;</li>
 *   <li>a Dash, then a Chain 4 ticks later (inside the 10-tick lock) with a combo claim: not busy, fires from a 3-tick charge, both cooldowns set;</li>
 *   <li>a Dash then a Dash with the claim is busy, a Chain without the claim is busy, and nothing more is sent;</li>
 *   <li>the window's edge: a Chain started 29 ticks after the Dash fires from 2 ticks (and does not without the claim), one started 35 ticks
 *       after is refused, and one accepted when it began but judged at its release from a count that makes it too late gets an ABORT;</li>
 *   <li>the intent wins: a pick of the Rift, a second pick of the Dash dropped by the gap, an intent for the Dash and a use: the Dash fires and no
 *       spear is thrown;</li>
 *   <li>switching during the lock: {@code setAbility} inside the lock is taken while the window is open, refused with the window off at run
 *       time, and a claim with the window off is busy;</li>
 *   <li>a Slam, then a Dash at lift tick 6: the slam is cut (no SLAM_IMPACT, no damage to a zombie behind at the landing), the dash flies, and
 *       the fall protection holds until the landing and two ticks after it;</li>
 *   <li>a Slam, then a Chain that pulls a zombie, inside the lift: the slam is cut at the release tick, no SLAM_IMPACT, a CHAIN_THROW;</li>
 *   <li>a Chain's grapple, then a Dash: CHAIN_END at the cut tick, fall protection until the landing;</li>
 *   <li>a Dash, then a Volley mid-dash: nothing is cut;</li>
 *   <li>R3h, a combo follow-up fires at full charge from a quick click ({@code spearComboCharge} 1): the Dash plans its 40 blocks, the Chain
 *       throws at 64, the Volley fires four volleys, the Rift flies at its full speed; with the key at 0 (round 3's rule) each is the minimum;
 *       outside a combo the key changes nothing; with the Void Sigil bound a combo from a quick click is not overcharged, and one held past full
 *       plus the overcharge ticks is.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearcombo")
public class SpearComboProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearcombo");
    private static final String TAG = "[spearcombo] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 5;
    private static final int STEP_LIMIT = 700;

    private interface Step {
        boolean run(ServerLevel level) throws Exception;
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private final List<Entity> scrap = new ArrayList<>();
    private int tick;
    private int stepIndex;
    private int stepStart;
    private int ph;
    private int failures;
    private long t0, t1;

    private FakePlayer a;
    private TitanSpearLedger.Copy c1;
    private TitanSpearItem item;
    private ItemStack stackA;
    private Zombie behind, target;
    private Slam.Run slam;
    private Chain.Run chain;
    private Dash.Run dash0;

    public SpearComboProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("a Dash, then a Chain inside the lock", this::dashThenChain);
        add("busy: the same ability and no claim", this::busyScene);
        add("the window's edge", this::edgeScene);
        add("the intent wins", this::intentScene);
        add("switching during the lock", this::switchScene);
        add("a Slam, then a Dash", this::slamThenDash);
        add("a Slam, then a pulling Chain", this::slamThenChain);
        add("a Chain's grapple, then a Dash", this::grappleThenDash);
        add("a Dash, then a Volley", this::dashThenVolley);
        add("R3h: a combo follow-up fires at full charge", this::comboCharge);
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void add(final String name, final Step step) {
        names.add(name);
        steps.add(step);
    }

    private void onTick(final ServerTickEvent.Post event) {
        tick++;
        if (stepIndex >= steps.size()) return;
        final MinecraftServer server = event.getServer();
        final ServerLevel level = server.overworld();
        try {
            if (stepIndex == 0 && tick < 60) return;
            boolean done = steps.get(stepIndex).run(level);
            if (!done && tick - stepStart > STEP_LIMIT) {
                check("step '" + names.get(stepIndex) + "' finishes", false, "abandoned after " + STEP_LIMIT + " ticks in phase " + ph);
                done = true;
            }
            if (done) {
                stepIndex++;
                stepStart = tick;
                ph = 0;
                if (stepIndex >= steps.size()) finish(level);
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION", t);
            LOG.info(TAG + "RESULT spearcombo: FAIL");
            stepIndex = steps.size();
            WakingNet.sentForTest = null;
            setCombo(1.5);
            server.execute(() -> server.halt(false));
        }
    }

    private long now(final ServerLevel level) {
        return TitanSpears.now(level.getServer());
    }

    // ---- setup ---------------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "ComboA");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "ComboA", 5, 0, 0, 0);
        TitanSpears.setLevel(server, true, c1.n(), 4);                                // all five powers
        stackA = TitanSpears.makeStack(server, c1);
        platform(level);
        stand();
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        WakingNet.sentForTest = new ArrayList<>();
        check("setup: a dedicated server, A at Awakening IV with all five powers, the combo window at its default (1.5 s)",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && WakingConfig.spearComboSeconds() == 1.5, "mask " + c1.unlocked() + ", combo " + WakingConfig.spearComboSeconds());
        return true;
    }

    // ---- 1. a Dash, then a Chain inside the lock -------------------------------------------------------------------------

    private boolean dashThenChain(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                t0 = now(level);
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.DASH, false);
                end(level, 8);
                dash0 = (Dash.Run) SpearSkills.running(id, "dash");
                check("1 a Dash (no claim, held 8) fires and runs", used.getResult().consumesAction() && dash0 != null && ready().readyAt(Ability.DASH) == t0 + 120,
                        "result " + used.getResult() + ", ready " + ready());
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 4) return false;
                final long now = now(level);
                check("1 four ticks later the lock is still on (inside its 10 ticks), so without the claim a Chain is busy",
                        ready().lockLeft(now) > 0 && "chat.wakingworld.titan_spear.busy".equals(TitanSpearItem.refusal(level, a, stackA, Ability.CHAIN, false)),
                        "lock left " + ready().lockLeft(now));
                WakingNet.sentForTest.clear();
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.CHAIN, true);
                final boolean using = a.isUsingItem();
                end(level, 3);                                                         // 3 ticks: short of the chain's 6, but enough in a combo (2)
                final SpearReady r = ready();
                check("1 a Chain with the combo claim is not busy: the use starts, and a 3-tick charge fires it (the combo's minimum is 2)",
                        used.getResult().consumesAction() && using && SpearSkills.running(id, "chain") != null, "result " + used.getResult() + ", using " + using);
                check("1 both cooldowns are set: the Dash's untouched at t + 120, the Chain's 40 (a chain at nothing), the lock restarted, the Chain is the last ability, a window opened",
                        r.readyAt(Ability.DASH) == t0 + 120 && r.readyAt(Ability.CHAIN) == now + 40 && r.lockUntil() == now + 10 && r.lastAbility() == Ability.CHAIN.index()
                                && r.comboUntil() == now + 30, "ready " + r + ", now " + now);
                check("1 the Chain is a moving ability, so its combo release cut the Dash that was still flying (at the release tick), and no ABORT was sent",
                        dash0.wasCut() && dash0.cutAt() == 4 && !dash0.moving() && aborts() == 0, "cut at " + dash0.cutAt() + ", aborts " + aborts());
                ph = 2;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 2. busy ----------------------------------------------------------------------------------------------------------

    private boolean busyScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 4) return false;
                WakingNet.sentForTest.clear();
                final SpearReady before = ready();
                final InteractionResultHolder<ItemStack> dash = begin(level, Ability.DASH, true);
                check("2 a Dash then a Dash with the claim is busy: the use is refused, nothing starts, nothing is written",
                        !dash.getResult().consumesAction() && !a.isUsingItem() && ready().equals(before) && dashFx() == 0, "result " + dash.getResult() + ", using " + a.isUsingItem());
                final InteractionResultHolder<ItemStack> chain = begin(level, Ability.CHAIN, false);
                check("2 the same Chain with no claim is busy (no claim, no combo)", !chain.getResult().consumesAction() && !a.isUsingItem() && SpearSkills.running(id, "chain") == null
                        && ready().readyAt(Ability.CHAIN) == 0L, "result " + chain.getResult() + ", ready " + ready());
                ph = 2;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 3. the window's edge -----------------------------------------------------------------------------------------------

    private boolean edgeScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                ph = 1;
            }
            case 1 -> {
                // 29 ticks after the Dash: the lock is long over, so only the minimum charge tells a combo from none
                if (now(level) < t0 + 29) return false;
                begin(level, Ability.CHAIN, false);
                end(level, 2);
                final boolean none = SpearSkills.running(id, "chain") == null && ready().readyAt(Ability.CHAIN) == 0L;
                begin(level, Ability.CHAIN, true);
                end(level, 2);
                check("3 a Chain started 29 ticks after the Dash fires from a 2-tick charge with the claim, and does nothing from 2 ticks without it",
                        none && SpearSkills.running(id, "chain") != null && ready().readyAt(Ability.CHAIN) > 0L, "none without " + none + ", ready " + ready());
                clean();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                ph = 2;
            }
            case 2 -> {
                // 35 ticks after: outside comboUntil (30) + the 4 ticks of grace
                if (now(level) < t0 + 35) return false;
                WakingNet.sentForTest.clear();
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.CHAIN, true);
                check("3 a Chain started 35 ticks after the Dash with the claim is refused (the claim is outside comboUntil + 4): no use, no chain, no cooldown",
                        !used.getResult().consumesAction() && !a.isUsingItem() && SpearSkills.running(id, "chain") == null && ready().readyAt(Ability.CHAIN) == 0L,
                        "result " + used.getResult() + ", ready " + ready());
                clean();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                ph = 3;
            }
            case 3 -> {
                // accepted when it began (20 ticks after), judged at its release by the count the server went by: a count of 2 puts its start 35 ticks after the Dash
                if (now(level) < t0 + 20) return false;
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.CHAIN, true);
                check("3 a Chain started 20 ticks after the Dash is taken", used.getResult().consumesAction() && a.isUsingItem(), "result " + used.getResult());
                t1 = t0 + 37;
                ph = 4;
            }
            case 4 -> {
                if (now(level) < t1) return false;
                WakingNet.sentForTest.clear();
                end(level, 2);                                                      // its start, now - 2, is 35 ticks after the Dash: outside the window and the grace
                check("3 judged again at the release from that count, the claim is too late: one ABORT, no chain, no cooldown, the dash is still the last ability",
                        aborts() == 1 && SpearSkills.running(id, "chain") == null && ready().readyAt(Ability.CHAIN) == 0L && ready().lastAbility() == Ability.DASH.index(),
                        "aborts " + aborts() + ", ready " + ready());
                ph = 5;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 4. the intent wins ---------------------------------------------------------------------------------------------------

    private boolean intentScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        clean();
        TitanSpears.forgetSets(id);
        final TitanSpears.SetResult rift = TitanSpears.setAbility(a, Ability.RIFT.index());
        final TitanSpears.SetResult dropped = TitanSpears.setAbility(a, Ability.DASH.index());
        check("4 a pick of the Rift is taken, a second pick of the Dash in the same tick is dropped by the gap", rift == TitanSpears.SetResult.SET && dropped == TitanSpears.SetResult.REPEAT
                && TitanSpearItem.selected(stackA) == Ability.RIFT, "first " + rift + ", second " + dropped + ", selected " + TitanSpearItem.selected(stackA));
        final InteractionResultHolder<ItemStack> used = begin(level, Ability.DASH, false);
        check("4 the intent for the Dash is written onto the stack in hand by the use (no gap, no lock check)",
                used.getResult().consumesAction() && TitanSpearItem.selected(stackA) == Ability.DASH, "selected " + TitanSpearItem.selected(stackA));
        end(level, 8);
        check("4 the Dash fires, and no spear is thrown: the spear is still in the hand and no thrown copy flies",
                SpearSkills.running(id, "dash") != null && a.getMainHandItem() == stackA && thrown(level).isEmpty() && ready().readyAt(Ability.DASH) > 0L,
                "dash " + SpearSkills.running(id, "dash") + ", thrown " + thrown(level).size());
        // an intent for an ability the spear has not unlocked leaves the selection alone
        clean();
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.RIFT.index());
        final boolean applied = TitanSpears.applyUseIntent(a, stackA, 9);
        check("4 an intent for an ability that does not exist is refused and leaves the selection alone", !applied && TitanSpearItem.selected(stackA) == Ability.RIFT, "applied " + applied);
        return true;
    }

    // ---- 5. switching during the lock -----------------------------------------------------------------------------------------

    private boolean switchScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                begin(level, Ability.DASH, false);
                end(level, 8);
                TitanSpears.forgetSets(id);
                final TitanSpears.SetResult inside = TitanSpears.setAbility(a, Ability.CHAIN.index());
                check("5 setAbility inside the lock is taken while the combo window is open", inside == TitanSpears.SetResult.SET && TitanSpearItem.selected(stackA) == Ability.CHAIN
                        && ready().lockLeft(now(level)) > 0, "result " + inside + ", lock left " + ready().lockLeft(now(level)));
                setCombo(0.0);
                clean();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                TitanSpears.forgetSets(id);
                final TitanSpears.SetResult off = TitanSpears.setAbility(a, Ability.CHAIN.index());
                check("5 with spearComboSeconds 0 the same pick inside the lock is refused (busy), and the Dash wrote no window",
                        off == TitanSpears.SetResult.BUSY && ready().comboUntil() == 0L && TitanSpearItem.selected(stackA) == Ability.DASH, "result " + off + ", ready " + ready());
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 4) return false;
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.CHAIN, true);
                check("5 with spearComboSeconds 0 set at runtime, a Dash then a Chain 4 ticks later with the claim is busy",
                        !used.getResult().consumesAction() && !a.isUsingItem() && SpearSkills.running(id, "chain") == null, "result " + used.getResult());
                setCombo(1.5);
                ph = 2;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 6. a Slam, then a Dash -------------------------------------------------------------------------------------------------

    private boolean slamThenDash(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                behind = mob(level, SX - 4.5, FLOOR + 1, SZ + 0.5);
                WakingNet.sentForTest.clear();
                t0 = now(level);
                begin(level, Ability.SLAM, false);
                end(level, 12);
                a.setOnGround(false);                                                // up in the lift
                slam = (Slam.Run) SpearSkills.running(id, "slam");
                check("6 a Slam fires and runs (the zombie stands 4 blocks behind: well inside its 6)", slam != null && slam.moving() && behind.getHealth() == 20F, "slam " + slam);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 6) return false;
                WakingNet.sentForTest.clear();
                t1 = now(level);
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.DASH, true);
                end(level, 2);
                final Dash.Run dash = (Dash.Run) SpearSkills.running(id, "dash");
                check("6 at lift tick 6 a Dash with the claim fires from a 2-tick charge (the lock is still on)", used.getResult().consumesAction() && dash != null, "result " + used.getResult());
                check("6 the slam is cut at that tick: it is no longer moving, its cut tick is the release's, and no ABORT was sent",
                        slam.wasCut() && !slam.moving() && slam.cutAt() == (int) (t1 - t0) && aborts() == 0, "cut at " + slam.cutAt() + ", release " + (t1 - t0));
                check("6 fall protection holds from the cut on", noFall(), "cancelled " + noFall());
                ph = 2;
            }
            case 2 -> {
                // through the dive's ticks (17+) with no ground: nothing may land, and the holder is still protected in the air
                if (now(level) < t0 + 24) return false;
                check("6 24 ticks after the release the slam has not landed: no SLAM_IMPACT was sent, it did not impact, the zombie behind is untouched, the holder is still protected in the air",
                        slamImpacts() == 0 && !slam.impacted() && behind.getHealth() == 20F && noFall() && SpearSkills.running(a.getUUID(), "slam") != null,
                        "impacts " + slamImpacts() + ", impacted " + slam.impacted() + ", health " + behind.getHealth() + ", cancelled " + noFall());
                a.setOnGround(true);                                                 // he lands
                ph = 3;
            }
            case 3 -> {
                if (now(level) < t0 + 26) return false;
                check("6 the slam saw the landing (the tick after the cut it first saw ground) and still no impact, no damage", slam.cutLandedAt() > slam.cutAt() && !slam.impacted()
                        && slamImpacts() == 0 && behind.getHealth() == 20F, "landed at " + slam.cutLandedAt() + ", impacts " + slamImpacts() + ", health " + behind.getHealth());
                ph = 4;
            }
            case 4 -> {
                if (now(level) < t0 + 30) return false;
                check("6 two ticks after the landing the protection is gone: a fall counts again, and the skills are gone", !noFall() && !SpearSkills.any(id),
                        "cancelled " + noFall() + ", running " + SpearSkills.any(id));
                clearScrap();
                ph = 5;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 7. a Slam, then a pulling Chain ---------------------------------------------------------------------------------------

    private boolean slamThenChain(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                behind = mob(level, SX - 4.5, FLOOR + 1, SZ + 0.5);
                target = mob(level, SX + 8.5, FLOOR + 1, SZ + 0.5);
                target.setNoGravity(true);
                WakingNet.sentForTest.clear();
                t0 = now(level);
                begin(level, Ability.SLAM, false);
                end(level, 12);
                a.setOnGround(false);
                slam = (Slam.Run) SpearSkills.running(id, "slam");
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 6) return false;
                WakingNet.sentForTest.clear();
                t1 = now(level);
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.CHAIN, true);
                end(level, 2);
                chain = (Chain.Run) SpearSkills.running(id, "chain");
                check("7 at lift tick 6 a Chain with the claim fires at the zombie (a pull)", used.getResult().consumesAction() && chain != null && chain.state() == Chain.State.PULL,
                        "result " + used.getResult() + ", chain " + (chain == null ? null : chain.state()));
                check("7 the slam is cut at the release tick, a CHAIN_THROW was sent, and no SLAM_IMPACT",
                        slam.wasCut() && slam.cutAt() == (int) (t1 - t0) && chainThrows() == 1 && slamImpacts() == 0, "cut at " + slam.cutAt() + ", throws " + chainThrows() + ", impacts " + slamImpacts());
                ph = 2;
            }
            case 2 -> {
                if (now(level) < t0 + 24) return false;
                a.setOnGround(true);
                ph = 3;
            }
            case 3 -> {
                if (now(level) < t0 + 30) return false;
                check("7 after the dive's ticks and a landing the slam never impacted: no SLAM_IMPACT, the zombie behind is untouched",
                        !slam.impacted() && slamImpacts() == 0 && behind.getHealth() == 20F, "impacted " + slam.impacted() + ", impacts " + slamImpacts() + ", health " + behind.getHealth());
                clearScrap();
                ph = 4;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 8. a Chain's grapple, then a Dash ----------------------------------------------------------------------------------------

    private boolean grappleThenDash(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                wall(level, true);
                WakingNet.sentForTest.clear();
                t0 = now(level);
                begin(level, Ability.CHAIN, false);
                end(level, 7);
                chain = (Chain.Run) SpearSkills.running(id, "chain");
                a.setOnGround(false);
                check("8 a Chain at the wall is a grapple", chain != null && chain.state() == Chain.State.GRAPPLE, "chain " + (chain == null ? null : chain.state()));
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 10) return false;
                check("8 ten ticks in, the hook has landed and the grapple holds (still moving, not ended)", chain.moving() && chain.endedAt() < 0, "ended at " + chain.endedAt());
                WakingNet.sentForTest.clear();
                t1 = now(level);
                begin(level, Ability.DASH, true);
                end(level, 2);
                check("8 a Dash with the claim fires: the grapple is let go at the cut tick (CHAIN_END sent once, the chain ended at the release tick), and no ABORT",
                        chain.wasCut() && chain.endedAt() == (int) (t1 - t0) && chainEnds() == 1 && aborts() == 0 && SpearSkills.running(id, "dash") != null,
                        "ended at " + chain.endedAt() + ", release " + (t1 - t0) + ", ends " + chainEnds());
                check("8 fall protection from the cut on, by the landing rule (the chain's fixed 40 ticks no longer count)", noFall(), "cancelled " + noFall());
                ph = 2;
            }
            case 2 -> {
                // far past the chain's fixed 40 ticks after its end: still in the air, still protected
                if (now(level) < t1 + 45) return false;
                check("8 45 ticks after the cut, still in the air: still protected (until the landing, not 40 ticks)", noFall() && SpearSkills.running(id, "chain") != null,
                        "cancelled " + noFall() + ", chain " + SpearSkills.running(id, "chain"));
                a.setOnGround(true);
                ph = 3;
            }
            case 3 -> {
                if (now(level) < t1 + 50) return false;
                check("8 landed: two ticks later a fall counts again, and the skills are gone", !noFall() && !SpearSkills.any(id), "cancelled " + noFall() + ", running " + SpearSkills.any(id));
                wall(level, false);
                ph = 4;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- 9. a Dash, then a Volley -------------------------------------------------------------------------------------------------

    private boolean dashThenVolley(final ServerLevel level) {
        final UUID id = a.getUUID();
        switch (ph) {
            case 0 -> {
                clean();
                WakingNet.sentForTest.clear();
                t0 = now(level);
                begin(level, Ability.DASH, false);
                end(level, 8);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 2) return false;
                final Dash.Run dash = (Dash.Run) SpearSkills.running(id, "dash");
                final boolean flying = dash != null && dash.moving();
                final InteractionResultHolder<ItemStack> used = begin(level, Ability.VOLLEY, true);
                end(level, 2);
                check("9 mid-dash a Volley with the claim fires (2-tick charge), and nothing is cut: the dash is still flying and uncut, no ABORT, no CHAIN_END",
                        flying && used.getResult().consumesAction() && SpearSkills.running(id, "volley") != null && !dash.wasCut() && dash.moving() && aborts() == 0 && chainEnds() == 0,
                        "flying " + flying + ", result " + used.getResult() + ", cut " + (dash != null && dash.wasCut()));
                ph = 2;
            }
            default -> {
                clean();
                return true;
            }
        }
        return false;
    }

    // ---- R3h: a combo follow-up fires at full charge -----------------------------------------------------------------------------

    /**
     * The trials of the scene, each a first use with no claim and then, 5 ticks later, a second ability with the combo claim and a quick hold:
     * 0 Dash, 1 Chain, 2 Volley, 3 Rift at the default floor 1; 4 Dash and 5 Chain at floor 0 (round 3's rule); 6 a plain use at floor 1 (no
     * combo, nothing changes); 7-9 a Dash with the Void Sigil bound, held 2, one tick short of the overcharge and exactly at it.
     */
    private static final Ability[] FIRST = {Ability.VOLLEY, Ability.VOLLEY, Ability.DASH, Ability.VOLLEY, Ability.VOLLEY, Ability.VOLLEY, null, Ability.VOLLEY, Ability.VOLLEY, Ability.VOLLEY};

    private boolean comboCharge(final ServerLevel level) {
        final UUID id = a.getUUID();
        final int t = ph >> 1;
        if (t >= FIRST.length) {
            setVoid(false);
            setComboCharge(1.0);
            clean();
            return true;
        }
        if ((ph & 1) == 0) {
            clean();
            wall(level, false);
            setComboCharge(t == 4 || t == 5 ? 0.0 : 1.0);
            setVoid(t >= 7);
            WakingNet.sentForTest.clear();
            t0 = now(level);
            if (FIRST[t] != null) {
                begin(level, FIRST[t], false);
                end(level, 8);
            }
            ph++;
            return false;
        }
        if (FIRST[t] != null && now(level) < t0 + 5) return false;
        WakingNet.sentForTest.clear();
        final int overHeld = firstOvercharged();
        switch (t) {
            case 0 -> {
                Dash.lastPlan = null;
                begin(level, Ability.DASH, true);
                end(level, 2);
                final Dash.Plan plan = Dash.lastPlan;
                final SpearFx fx = lastFx(SpearFx.DASH);
                final Dash.Run run = (Dash.Run) SpearSkills.running(id, "dash");
                check("10 a combo Dash from a 2-tick click goes the full 40 blocks (spearComboCharge 1) and tells the clients f = 1",
                        plan != null && plan.f() == 1.0F && Math.abs(plan.length() - 40.0) < 0.01 && fx != null && fx.ticks()[1] == 1000,
                        "plan " + (plan == null ? "none" : plan.length() + " blocks, f " + plan.f()) + ", fx " + (fx == null ? "none" : fx.ticks()[1]));
                check("10 a combo is no overcharge: that dash is the plain one, its cooldown the plain 120 ticks",
                        run != null && !run.overcharged() && ready().readyAt(Ability.DASH) == now(level) + 120, "ready " + ready());
            }
            case 1 -> {
                begin(level, Ability.CHAIN, true);
                end(level, 2);
                final SpearFx fx = lastFx(SpearFx.CHAIN_THROW);
                check("10 a combo Chain from a 2-tick click throws at full charge: CHAIN_THROW says f = 1 and the hook is 64 blocks out",
                        SpearSkills.running(id, "chain") != null && fx != null && fx.ticks().length > 1 && fx.ticks()[1] == 1000 && Math.abs(fx.b().distanceTo(fx.a()) - 64.0) < 1.5,
                        "fx " + (fx == null ? "none" : fx.ticks()[1] + ", reach " + fx.b().distanceTo(fx.a())));
            }
            case 2 -> {
                begin(level, Ability.VOLLEY, true);
                end(level, 2);
                final Volley.Run run = (Volley.Run) SpearSkills.running(id, "volley");
                check("10 a combo Volley from a 2-tick click fires all four volleys", run != null && run.volleys() == 4, "volleys " + (run == null ? "none" : run.volleys()));
            }
            case 3 -> {
                begin(level, Ability.RIFT, true);
                end(level, 2);
                final List<ThrownTitanSpear> spears = thrown(level);
                final double speed = spears.isEmpty() ? 0.0 : spears.get(0).getDeltaMovement().length();
                check("10 a combo Rift thrown from a 2-tick click flies at full charge's speed (4 blocks a tick, not 2.5)", spears.size() == 1 && speed > 3.9,
                        "thrown " + spears.size() + ", speed " + speed);
                for (ThrownTitanSpear sp : spears) {
                    sp.setStack(ItemStack.EMPTY);                                      // so the leave handler counts no loss
                    sp.discard();
                }
                stackA = TitanSpears.makeStack(level.getServer(), c1);
                a.getInventory().setItem(3, stackA);
            }
            case 4 -> {
                Dash.lastPlan = null;
                begin(level, Ability.DASH, true);
                end(level, 2);
                final Dash.Plan plan = Dash.lastPlan;
                check("10 with spearComboCharge 0 a combo Dash from a 2-tick click is the shortest one again (8 blocks, f = 0): round 3's rule",
                        plan != null && plan.f() == 0.0F && Math.abs(plan.length() - 8.0) < 0.01, "plan " + (plan == null ? "none" : plan.length() + " blocks, f " + plan.f()));
            }
            case 5 -> {
                begin(level, Ability.CHAIN, true);
                end(level, 2);
                final SpearFx fx = lastFx(SpearFx.CHAIN_THROW);
                check("10 and with spearComboCharge 0 a combo Chain from a 2-tick click is the shortest one (f = 0, 20 blocks)",
                        SpearSkills.running(id, "chain") != null && fx != null && fx.ticks()[1] == 0 && Math.abs(fx.b().distanceTo(fx.a()) - 20.0) < 1.5,
                        "fx " + (fx == null ? "none" : fx.ticks()[1] + ", reach " + fx.b().distanceTo(fx.a())));
            }
            case 6 -> {
                Dash.lastPlan = null;
                begin(level, Ability.DASH, false);
                end(level, 8);
                final Dash.Plan plain = Dash.lastPlan;
                check("10 outside a combo spearComboCharge changes nothing: a plain Dash from an 8-tick hold is short (f below 0.1, under 10 blocks)",
                        plain != null && plain.f() < 0.1F && plain.length() < 10.0, "plan " + (plain == null ? "none" : plain.length() + " blocks, f " + plain.f()));
            }
            case 7, 8, 9 -> {
                // a long hold really takes its ticks: the combo is judged at the use's start, which must lie inside the window
                final int held = t == 7 ? 2 : t == 8 ? overHeld - 1 : overHeld;
                if (!holding) {
                    Dash.lastPlan = null;
                    comboUse = begin(level, Ability.DASH, true);
                    holding = true;
                    t1 = now(level);
                    return false;
                }
                if (now(level) < t1 + held) return false;
                holding = false;
                end(level, held);
                final Dash.Run run = (Dash.Run) SpearSkills.running(id, "dash");
                final boolean over = run != null && run.overcharged();
                check("10 with the Void Sigil bound a combo Dash held " + held + " ticks is " + (t == 9 ? "overcharged (the full hold plus the overcharge ticks)" : "full charge, not overcharged"),
                        run != null && over == (t == 9) && Dash.lastPlan != null && Dash.lastPlan.f() == 1.0F,
                        "overcharged " + over + ", plan f " + (Dash.lastPlan == null ? "none" : Dash.lastPlan.f()) + ", use " + comboUse.getResult() + ", ready " + ready());
            }
            default -> {
            }
        }
        ph++;
        return false;
    }

    private boolean holding;
    private InteractionResultHolder<ItemStack> comboUse;

    /** The shortest hold at which a Dash in a combo is overcharged by the pure rule. */
    private static int firstOvercharged() {
        int held = SpearCharge.COMBO_MIN_CHARGE;
        while (!SpearCharge.overcharged(held, Ability.DASH, true, WakingConfig.spearFullChargeTicks(), WakingConfig.spearOverchargeTicks(), true)) held++;
        return held;
    }

    private SpearFx lastFx(final byte kind) {
        SpearFx found = null;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind && f.entityId() == a.getId()) found = f;
        return found;
    }

    /** Sets {@code spearComboCharge} at run time (the config spec's own value, as a command or a file edit would). */
    private static void setComboCharge(final double v) {
        try {
            final java.lang.reflect.Field f = WakingConfig.class.getDeclaredField("SPEAR_COMBO_CHARGE");
            f.setAccessible(true);
            ((ModConfigSpec.DoubleValue) f.get(null)).set(v);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Binds or unbinds the Void Sigil on A's copy (the ledger is what the server reads) and on the stack in hand. */
    private void setVoid(final boolean on) {
        final MinecraftServer server = a.getServer();
        TitanSpearLedger.get(server).setRelics(c1, on ? TitanSpearLedger.RELIC_VOID : 0);
        if (on) stackA.set(WakingComponents.TITAN_SPEAR_RELICS.get(), TitanSpearLedger.RELIC_VOID);
        else stackA.remove(WakingComponents.TITAN_SPEAR_RELICS.get());
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------

    /** The use as the network brings it: the client's intent first, then the use packet. A refused use is the item's result; nothing is released. */
    private InteractionResultHolder<ItemStack> begin(final ServerLevel level, final Ability ability, final boolean combo) {
        a.stopUsingItem();
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        WakingNet.useIntent(a, ability.index(), combo);
        return item.use(level, a, InteractionHand.MAIN_HAND);
    }

    /** The release with the server's own count of {@code held} ticks. */
    private void end(final ServerLevel level, final int held) {
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - held);
        a.stopUsingItem();
    }

    private SpearReady ready() {
        return stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
    }

    private boolean noFall() {
        return NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F)).isCanceled();
    }

    private int count(final byte kind) {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind && f.entityId() == a.getId()) k++;
        return k;
    }

    private int aborts() {
        return count(SpearFx.ABORT);
    }

    private int slamImpacts() {
        return count(SpearFx.SLAM_IMPACT);
    }

    private int chainThrows() {
        return count(SpearFx.CHAIN_THROW);
    }

    private int chainEnds() {
        return count(SpearFx.CHAIN_END);
    }

    private int dashFx() {
        return count(SpearFx.DASH);
    }

    private List<ThrownTitanSpear> thrown(final ServerLevel level) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(SX - 60, level.getMinBuildHeight(), SZ - 60, SX + 60, level.getMaxBuildHeight(), SZ + 60), sp -> sp.getOwner() == a && !sp.isRemoved());
    }

    /** Sets {@code spearComboSeconds} at run time (the config spec's own value, as a command or a file edit would). */
    private static void setCombo(final double seconds) {
        try {
            final java.lang.reflect.Field f = WakingConfig.class.getDeclaredField("SPEAR_COMBO_SECONDS");
            f.setAccessible(true);
            ((ModConfigSpec.DoubleValue) f.get(null)).set(seconds);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A stone wall 10 blocks east of A, for a chain to hook; the platform is open air otherwise. */
    private static void wall(final ServerLevel level, final boolean up) {
        final BlockState state = up ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        for (int z = SZ - 3; z <= SZ + 3; z++) for (int y = FLOOR + 1; y <= FLOOR + 8; y++) level.setBlock(new BlockPos(SX + 10, y, z), state, 2);
    }

    private void clean() {
        SpearSkills.clear(a.getUUID());
        SpearChargeReports.forget(a.getUUID());
        TitanSpears.INTENTS.remove(a.getUUID());
        TitanSpears.takeUse(a.getUUID());
        TitanSpears.forgetSets(a.getUUID());
        a.stopUsingItem();
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.RIFT.index());
        WakingNet.sentForTest.clear();
        stand();
    }

    private void stand() {
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        a.setDeltaMovement(Vec3.ZERO);
        a.setOnGround(true);
        a.setShiftKeyDown(false);
        a.getAbilities().flying = false;
    }

    /** A mob that stays where it is (no AI), not despawning. */
    private Zombie mob(final ServerLevel level, final double x, final double y, final double z) {
        final Zombie m = EntityType.ZOMBIE.create(level);
        m.moveTo(x, y, z, 0F, 0F);
        m.setPersistenceRequired();
        m.setNoAi(true);
        m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));   // no burning in the sun
        level.addFreshEntity(m);
        scrap.add(m);
        return m;
    }

    private void clearScrap() {
        for (Entity en : scrap) en.discard();
        scrap.clear();
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearcombo:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with 14 blocks of air over it. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 80; x++) {
            for (int z = SZ - 12; z <= SZ + 12; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private void finish(final ServerLevel level) {
        clearScrap();
        SpearSkills.clearAll();
        SpearChargeReports.clear();
        TitanSpears.playersForTest.clear();
        WakingNet.sentForTest = null;
        setCombo(1.5);
        setComboCharge(1.0);
        LOG.info(TAG + "RESULT spearcombo: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
