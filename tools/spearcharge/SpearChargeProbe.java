package me.lovkar.wwspearcharge;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCharge;
import me.lovkar.wakingworld.titanspear.SpearChargeReports;
import me.lovkar.wakingworld.titanspear.SpearBinding;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import me.lovkar.wakingworld.titanspear.skill.Chain;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear round 3, chunk R3a1 (docs/PLAN-TITAN-SPEAR-3.md, 4.3 spearcharge), on the dedicated rig.
 * FakePlayers neither move nor tick, so every release is made by hand with the held count the server would see, and the client's charge
 * report is put where its payload handler would put it. One method per scene; R3b and R3g add theirs:
 * <ol start="0">
 *   <li>setup;</li>
 *   <li>reports: a report of 50 against the server's 49 fires at 50, 58 against 49 at 52, one older than 5 ticks is ignored, each
 *       release empties the store, a new use clears a leftover report; the payload handlers keep a report only while a spear is used
 *       (clamped), an intent only for 0-4; a logout and a death drop both;</li>
 *   <li>the gate: a Volley held 7 with a report of 8 fires (with its round-3 cooldown fields), held 7 with no report does not; a Dash held 2
 *       with a report of 6 sends one ABORT and does not fire; a Volley held 2 with a report of 9 sends none;</li>
 *   <li>a chain at nothing: the miss costs 40 ticks, and its span says 40;</li>
 *   <li>persistence: SpearReady's new fields, the relic mirror and the ledger's Relics through a player save and load, an item save and
 *       parse and a ledger save; a sigil change keeps the relics; a snapshot carries none; makeStack carries them;</li>
 *   <li>the over bit: every spear fx send records its payload tagged, with bit 57 exactly when asked;</li>
 *   <li>a Rift thrown with relics carries them, and saves and loads them;</li>
 *   <li>R3b: a Dash at full charge plans 40 blocks, sweeps three zombies, stops at a wall and at ground that is not entity-ticking, and
 *       is fall-protected until it lands; a Chain at full charge hooks at 60 and misses at 66; a Volley at full charge fires four volleys
 *       12 ticks apart, hits at 55 and not at 65, tells the far end, and puts the zombie before the sheep; a Rift at full charge opens 150 blocks
 *       out, stops at the edge of the ticking area without loading a chunk, and a spear frozen in a chunk that stopped ticking is sent home;
 *       a release at the minimum plays as in round 2.</li>
 *   <li>R3g: a charge, the cancel, then the release that follows: nothing fires, no cooldown, no lock, the report store is empty; a cancel
 *       with nothing in use, or with another item in use, changes nothing.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearcharge")
public class SpearChargeProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearcharge");
    private static final String TAG = "[spearcharge] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 700;
    /** The strips of round 3's long reach: chunk rows far from the platform (flat ground), forced for the scene and let go of after it. */
    private static final int STRIP_X = 25, STRIP_Z = 37, FROZEN_Z = 43;

    private interface Step {
        boolean run(ServerLevel level) throws Exception;
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private int tick;
    private int stepIndex;
    private int stepStart;
    private int ph;
    private int failures;

    private FakePlayer a;
    private TitanSpearLedger.Copy c1;
    private TitanSpearItem item;
    private ItemStack stackA;

    public SpearChargeProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("reports", this::reportScene);
        add("the release gate", this::gateScene);
        add("a chain miss's span", this::missScene);
        add("persistence", this::persistScene);
        add("the over bit", this::overScene);
        add("a Rift with relics", this::throwScene);
        add("R3b: a full Dash", this::fullDashScene);
        add("R3b: a full Dash that climbs, and its fall", this::dashFallScene);
        add("R3b: a Dash at a wall and at ground that is not ticking", this::dashEdgeScene);
        add("R3b: a full Chain", this::fullChainScene);
        add("R3b: a full Volley", this::fullVolleyScene);
        add("R3b: the volley's priority and cap", this::volleyOrderScene);
        add("R3b: the strip", this::stripLoadScene);
        add("R3b: a full Rift", this::fullRiftScene);
        add("R3b: a Rift at the edge of the ticking area", this::riftEdgeScene);
        add("R3b: a spear frozen in the air", this::frozenScene);
        add("R3b: the minimum charge", this::minimumScene);
        add("R3g: a cancelled charge", this::cancelScene);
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
            LOG.info(TAG + "RESULT spearcharge: FAIL");
            stepIndex = steps.size();
            WakingNet.sentForTest = null;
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
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);        // the rig is peaceful, which removes hostile mobs at once
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "ChargeA");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "ChargeA", 5, 0, 0, 0);
        TitanSpears.setLevel(server, true, c1.n(), 4);                                // all five powers
        stackA = TitanSpears.makeStack(server, c1);
        platform(level);
        stand(a);
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        check("setup: a dedicated server, A at Awakening IV with all five powers, the round-3 defaults loaded (full charge 60, combo 1.5 s, relics on, a combo follow-up at full charge from a 2-tick click, a plain hold unchanged)",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && WakingConfig.spearFullChargeTicks() == 60 && WakingConfig.spearComboSeconds() == 1.5
                        && WakingConfig.spearRelics() && WakingConfig.spearVolleyCooldown() == 7 && SpearChargeReports.size() == 0
                        && WakingConfig.spearComboCharge() == 1.0
                        && SpearCharge.fraction(SpearCharge.COMBO_MIN_CHARGE, Ability.DASH, true, WakingConfig.spearFullChargeTicks(), WakingConfig.spearComboCharge()) == 1.0F
                        && SpearCharge.fraction(10, Ability.RIFT, false, WakingConfig.spearFullChargeTicks(), WakingConfig.spearComboCharge()) == 0.0F,
                "mask " + c1.unlocked() + ", full " + WakingConfig.spearFullChargeTicks() + ", combo " + WakingConfig.spearComboSeconds() + ", relics " + WakingConfig.spearRelics());
        return true;
    }

    // ---- 1. reports ----------------------------------------------------------------------------------------------------

    private boolean reportScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        // a report within 3 ticks of the server's count is the count; one further off is clamped; one older than 5 ticks is not used
        long now = now(level);
        SpearChargeReports.put(id, 50, now);
        release(level, Ability.VOLLEY, 49);
        check("1 a report of 50 against the server's 49 releases at 50 (the report is used as it is)",
                new SpearChargeReports.Held(50, 50).equals(SpearChargeReports.lastForTest) && SpearChargeReports.size() == 0, "went by " + SpearChargeReports.lastForTest);
        SpearChargeReports.put(id, 58, now);
        release(level, Ability.VOLLEY, 49);
        check("1 a report of 58 against 49 releases at 52 (clamped to 3 ticks)",
                new SpearChargeReports.Held(58, 52).equals(SpearChargeReports.lastForTest) && SpearChargeReports.size() == 0, "went by " + SpearChargeReports.lastForTest);
        SpearChargeReports.put(id, 58, now - 6);
        release(level, Ability.VOLLEY, 49);
        check("1 a report 6 ticks old is ignored: the release goes by the server's 49, and the store is empty",
                new SpearChargeReports.Held(null, 49).equals(SpearChargeReports.lastForTest) && SpearChargeReports.size() == 0, "went by " + SpearChargeReports.lastForTest);
        SpearChargeReports.put(id, 58, now - 5);
        release(level, Ability.VOLLEY, 49);
        check("1 a report exactly 5 ticks old is still used", new SpearChargeReports.Held(58, 52).equals(SpearChargeReports.lastForTest), "went by " + SpearChargeReports.lastForTest);

        // the payload handler keeps a report only while a spear is used; a new use clears a leftover one
        WakingNet.chargeReport(a, 50);
        check("1 a report from a player who is not using a spear is not kept", SpearChargeReports.size() == 0, "kept " + SpearChargeReports.size());
        SpearChargeReports.put(id, 50, now);
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        final InteractionResultHolder<ItemStack> used = item.use(level, a, InteractionHand.MAIN_HAND);
        check("1 a new use on the server clears a report left over from the last one, and starts using the spear",
                used.getResult().consumesAction() && a.isUsingItem() && a.getUseItem() == stackA && SpearChargeReports.size() == 0,
                "result " + used.getResult() + ", using " + a.isUsingItem() + ", reports " + SpearChargeReports.size());
        WakingNet.chargeReport(a, 999_999);
        final Integer big = SpearChargeReports.take(id, now);
        WakingNet.chargeReport(a, -5);
        final Integer small = SpearChargeReports.take(id, now);
        check("1 while the spear is used the handler keeps the report, clamped to 0..USE_DURATION",
                big != null && big == TitanSpearItem.USE_DURATION && small != null && small == 0, "big " + big + ", small " + small);
        a.stopUsingItem();

        // intents: only 0-4, fresh for 5 ticks, not consumed
        WakingNet.useIntent(a, 7, true);
        WakingNet.useIntent(a, -1, true);
        final boolean noneBad = TitanSpears.freshIntent(id, now) == null;
        WakingNet.useIntent(a, 2, true);
        final TitanSpears.Intent in = TitanSpears.freshIntent(id, now);
        check("1 a use intent is kept only for abilities 0-4, fresh for 5 ticks, and reading it does not consume it",
                noneBad && in != null && in.ability() == 2 && in.combo() && in.at() == now && TitanSpears.freshIntent(id, now + 5) != null
                        && TitanSpears.freshIntent(id, now + 6) == null && TitanSpears.freshIntent(id, now) != null, "intent " + in);
        // a logout and a death drop the report and the intent
        SpearChargeReports.put(id, 50, now);
        TitanSpears.onLogout(new PlayerEvent.PlayerLoggedOutEvent(a));
        final boolean outClear = SpearChargeReports.size() == 0 && !TitanSpears.INTENTS.containsKey(id);
        WakingNet.useIntent(a, 1, false);
        SpearChargeReports.put(id, 50, now);
        TitanSpears.onDeath(new LivingDeathEvent(a, level.damageSources().generic()));
        final boolean deathClear = SpearChargeReports.size() == 0 && !TitanSpears.INTENTS.containsKey(id);
        check("1 a logout and a death drop the player's report and intent", outClear && deathClear, "logout " + outClear + ", death " + deathClear);
        clean();
        return true;
    }

    // ---- 2. the release gate ------------------------------------------------------------------------------------------------

    private boolean gateScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        final long now = now(level);
        WakingNet.sentForTest = new ArrayList<>();
        // held 7 (one short of the Volley's 8) with a report of 8: it fires, and spends the round-3 fields
        SpearChargeReports.put(id, 8, now);
        release(level, Ability.VOLLEY, 7);
        final SpearReady fired = stackA.get(WakingComponents.TITAN_SPEAR_READY.get());
        check("2 a Volley held 7 with a report of 8 fires: readyAt now + 140, the lock, the last ability, a 30-tick combo window and a span of 140",
                fired != null && fired.readyAt(Ability.VOLLEY) == now + 140 && fired.lockUntil() == now + 10 && fired.lastAbility() == Ability.VOLLEY.index()
                        && fired.comboUntil() == now + 30 && fired.spans(Ability.VOLLEY) == 140 && fired.spans(Ability.RIFT) == 0,
                "ready " + fired + ", now " + now);
        // held 7 with no report: nothing
        release(level, Ability.VOLLEY, 7);
        check("2 a Volley held 7 with no report does nothing", !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()), "ready " + stackA.get(WakingComponents.TITAN_SPEAR_READY.get()));
        // a Dash the client fired by its own 6, but the server's 2 reconciles to 5: one ABORT, no dash, no cooldown
        WakingNet.sentForTest.clear();
        SpearChargeReports.put(id, 6, now);
        release(level, Ability.DASH, 2);
        check("2 a Dash held 2 with a report of 6 (reconciled 5, short of 6): one ABORT to the holder, no dash runs, no cooldown",
                aborts() == 1 && WakingNet.sentForTest.size() == 1 && SpearSkills.running(id, "dash") == null && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()),
                "aborts " + aborts() + ", sent " + WakingNet.sentForTest.size() + ", ready " + stackA.get(WakingComponents.TITAN_SPEAR_READY.get()));
        // a Dash held 2 with no report: the client did not fire either, so nothing is sent
        WakingNet.sentForTest.clear();
        release(level, Ability.DASH, 2);
        check("2 a Dash held 2 with no report sends nothing", WakingNet.sentForTest.isEmpty(), "sent " + WakingNet.sentForTest.size());
        // a Volley does not move its holder: a short one sends no ABORT
        SpearChargeReports.put(id, 9, now);
        release(level, Ability.VOLLEY, 2);
        check("2 a Volley held 2 with a report of 9 sends no ABORT and does not fire",
                WakingNet.sentForTest.isEmpty() && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()), "sent " + WakingNet.sentForTest.size());
        WakingNet.sentForTest = null;
        clean();
        return true;
    }

    // ---- 3. a chain miss's span ---------------------------------------------------------------------------------------------

    private boolean missScene(final ServerLevel level) {
        final long now = now(level);
        stand(a);
        release(level, Ability.CHAIN, Ability.CHAIN.minCharge() + 1);
        final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
        check("3 a chain at nothing costs 40 ticks, its span says 40, the combo window opens",
                ready.readyAt(Ability.CHAIN) == now + 40 && ready.spans(Ability.CHAIN) == 40 && ready.comboUntil() == now + 30 && ready.lastAbility() == Ability.CHAIN.index(),
                "ready " + ready + ", now " + now);
        clean();
        return true;
    }

    // ---- 4. persistence --------------------------------------------------------------------------------------------------

    private boolean persistScene(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final HolderLookup.Provider regs = level.registryAccess();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        final long now = now(level);
        // the relics on the ledger, mirrored onto the stack by its tick
        ledger.setRelics(c1, TitanSpearLedger.RELIC_VOID | TitanSpearLedger.RELIC_HEART);
        item.inventoryTick(stackA, level, a, 3, true);
        check("4 the stack's tick mirrors the ledger's relics (3) onto the stack, and relicsOf reads them",
                stackA.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0) == 3 && TitanSpears.relicsOf(stackA, server) == 3,
                "component " + stackA.get(WakingComponents.TITAN_SPEAR_RELICS.get()));
        final SpearReady ready = SpearReady.NONE.used(Ability.DASH, now, 125, 30).used(Ability.CHAIN, now + 3, 40, 30);
        stackA.set(WakingComponents.TITAN_SPEAR_READY.get(), ready);
        // through the player's own save and load
        final CompoundTag player = a.saveWithoutId(new CompoundTag());
        a.getInventory().clearContent();
        a.load(player);
        final ItemStack back = a.getInventory().getItem(3);
        check("4 a player save and load keeps SpearReady's round-3 fields and the relic mirror",
                ready.equals(back.get(WakingComponents.TITAN_SPEAR_READY.get())) && back.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0) == 3
                        && ready.lastAbility() == Ability.CHAIN.index() && ready.spans(Ability.DASH) == 125 && ready.comboUntil() == now + 33,
                "ready " + back.get(WakingComponents.TITAN_SPEAR_READY.get()) + ", relics " + back.get(WakingComponents.TITAN_SPEAR_RELICS.get()));
        stackA = back;
        // through an item save and parse
        final ItemStack parsed = ItemStack.parse(regs, stackA.save(regs)).orElseThrow();
        check("4 an item save and parse keeps them too",
                ready.equals(parsed.get(WakingComponents.TITAN_SPEAR_READY.get())) && parsed.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0) == 3, "parsed " + parsed.getComponents());
        // through a ledger save
        final TitanSpearLedger loaded = TitanSpearLedger.load(ledger.save(new CompoundTag(), regs), regs);
        final TitanSpearLedger.Copy lc = loaded.copy(true, c1.n());
        check("4 a ledger save and load keeps Relics and every other field",
                lc != null && lc.relics() == 3 && loaded.fields().equals(ledger.fields()), lc == null ? "no copy" : "relics " + lc.relics());
        // a sigil change never touches the relics
        final SpearSigils before = c1.sigils();
        ledger.setSigils(c1, new SpearSigils(0b000001, 0));
        final boolean kept = c1.relics() == 3;
        ledger.setSigils(c1, before);
        check("4 a sigil change keeps the relics", kept && c1.relics() == 3, "relics " + c1.relics());
        // a snapshot never carries them; a stack made from the ledger does
        final ItemStack fromSnapshot = ItemStack.parse(regs, TitanSpears.snapshotOf(stackA, regs)).orElse(ItemStack.EMPTY);
        final ItemStack made = TitanSpears.makeStack(server, c1);
        check("4 a snapshot carries no relic mirror; makeStack writes 3",
                !fromSnapshot.isEmpty() && !fromSnapshot.has(WakingComponents.TITAN_SPEAR_RELICS.get()) && made.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0) == 3,
                "snapshot has " + fromSnapshot.has(WakingComponents.TITAN_SPEAR_RELICS.get()) + ", made " + made.get(WakingComponents.TITAN_SPEAR_RELICS.get()));
        // none is no component
        ledger.setRelics(c1, 0);
        item.inventoryTick(stackA, level, a, 3, true);
        final boolean removed = !stackA.has(WakingComponents.TITAN_SPEAR_RELICS.get()) && !TitanSpears.makeStack(server, c1).has(WakingComponents.TITAN_SPEAR_RELICS.get());
        check("4 with no relics the stack's tick removes the mirror and makeStack writes none", removed, "has " + stackA.has(WakingComponents.TITAN_SPEAR_RELICS.get()));
        clean();
        return true;
    }

    // ---- 5. the over bit -------------------------------------------------------------------------------------------------

    private boolean overScene(final ServerLevel level) {
        WakingNet.sentForTest = new ArrayList<>();
        final long seed = 0x0123_4567_89AB_CDEFL;
        final Vec3 from = a.position(), to = from.add(60, 0, 0);
        final SpearFx fx = SpearFx.of(SpearFx.DASH, a.getId(), from, to, seed);
        WakingNet.sendSpearFx(level, fx, 5);
        WakingNet.sendSpearFx(level, fx, 5, false);
        WakingNet.sendSpearFx(level, fx, 5, true);
        WakingNet.sendSpearFxTo(a, fx, 5);
        WakingNet.sendSpearFxTo(a, fx, 5, false);
        WakingNet.sendSpearFxTo(a, fx, 5, true);
        WakingNet.sendSpearFxSpan(level, fx, from, to, 5, false);
        WakingNet.sendSpearFxSpan(level, fx, from, to, 5, true);
        final boolean[] over = {false, false, true, false, false, true, false, true};
        final List<SpearFx> sent = WakingNet.sentForTest;
        boolean ok = sent.size() == over.length;
        final StringBuilder seen = new StringBuilder();
        for (int i = 0; ok && i < over.length; i++) {
            final long s = sent.get(i).seed();
            seen.append(SpearFx.isOver(s) ? 'o' : '-');
            ok = SpearFx.isOver(s) == over[i] && SpearFx.elementsOf(s) == 5 && (s & ((1L << 57) - 1)) == (seed & ((1L << 57) - 1)) && sent.get(i).kind() == SpearFx.DASH;
        }
        check("5 every send records its payload once, tagged with the elements, the low 57 bits of the seed kept, bit 57 exactly when over",
                ok, "sent " + sent.size() + ", over " + seen);
        WakingNet.sentForTest = null;
        return true;
    }

    // ---- 6. a Rift thrown with relics ---------------------------------------------------------------------------------------

    private boolean throwScene(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        ledger.setRelics(c1, TitanSpearLedger.RELIC_HEART);
        stand(a);
        item.inventoryTick(stackA, level, a, 3, true);
        release(level, Ability.RIFT, Ability.RIFT.minCharge() + 1);
        final List<ThrownTitanSpear> spears = level.getEntitiesOfClass(ThrownTitanSpear.class,
                new AABB(SX - 100, level.getMinBuildHeight(), SZ - 100, SX + 200, level.getMaxBuildHeight(), SZ + 200), s -> s.getOwner() == a && !s.isRemoved());
        final ThrownTitanSpear thrown = spears.isEmpty() ? null : spears.get(0);
        if (thrown == null) {
            check("6 a Rift thrown with the Heart bound carries the relics", false, "no thrown spear");
            return true;
        }
        final CompoundTag saved = thrown.saveWithoutId(new CompoundTag());
        final ThrownTitanSpear reloaded = WakingWorld.TITAN_SPEAR.get().create(level);
        reloaded.load(saved);
        final int reloadedRelics = reloaded.relics();
        reloaded.setStack(ItemStack.EMPTY);
        reloaded.discard();
        check("6 a Rift thrown with the Heart bound carries relics 2 from the ledger, saves them as Relics and loads them back",
                thrown.relics() == 2 && saved.getInt("Relics") == 2 && reloadedRelics == 2, "thrown " + thrown.relics() + ", saved " + saved.getInt("Relics") + ", reloaded " + reloadedRelics);
        return true;
    }

    // ---- 7. R3b: a full Dash ---------------------------------------------------------------------------------------------------

    private Dash.Run run;
    private long t0;
    private LivingEntity z1, z2, z3;
    private final List<Entity> scrap = new ArrayList<>();
    private final List<int[]> forced = new ArrayList<>();
    private ThrownTitanSpear thrownSpear;
    private int loadedBefore;
    private final List<Long> volleyAt = new ArrayList<>();
    private final List<SpearFx> volleyFx = new ArrayList<>();
    private int seen;

    private boolean fullDashScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                z1 = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, SZ + 0.5);
                z2 = mob(level, EntityType.ZOMBIE, SX + 25.5, FLOOR + 1, SZ + 0.5);
                z3 = mob(level, EntityType.ZOMBIE, SX + 38.5, FLOOR + 1, SZ + 0.5);
                WakingNet.sentForTest = new ArrayList<>();
                t0 = now;
                fire(level, Ability.DASH, 60);                                  // held 60 of full 60: f = 1
                run = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                final Dash.Plan plan = run == null ? null : run.plan();
                check("7 a Dash at full charge on a clear floor plans 40 blocks along +x at 4.0 a tick for 10 ticks",
                        plan != null && Math.abs(plan.length() - 40.0) < 1.0E-9 && plan.ticks() == 10 && Math.abs(plan.speed() - 4.0) < 1.0E-9 && plan.f() == 1.0F && plan.dir().x > 0.999,
                        "plan " + plan);
                SpearFx dashFx = null;
                for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.DASH) dashFx = f;
                check("7 its DASH fx carries ticks {10, 1000} and ends where the plan does (b is the end), and its span reaches a point 120 blocks out but not 150",
                        dashFx != null && dashFx.ticks().length == 2 && dashFx.ticks()[0] == 10 && dashFx.ticks()[1] == 1000 && plan != null && dashFx.b().distanceTo(plan.end()) < 1.0E-9
                                && !SpearFx.spanReaches(a.position().add(150.0, 0.0, 0.0), dashFx.a(), dashFx.b(), 96.0)
                                && SpearFx.spanReaches(a.position().add(120.0, 0.0, 0.0), dashFx.a(), dashFx.b(), 96.0),
                        "fx " + (dashFx == null ? "none" : java.util.Arrays.toString(dashFx.ticks())));
                WakingNet.sentForTest = null;
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 13) return false;
                check("7 the full dash swept zombies at 10, 25 and 38 blocks: each took the blow (20 -> 12), once", health(z1) <= 12.5F && health(z2) <= 12.5F && health(z3) <= 12.5F
                        && run != null && run.hit().size() == 3, "z1 " + describe(z1) + "; z2 " + describe(z2) + "; z3 " + describe(z3) + ", hit " + (run == null ? -1 : run.hit().size()));
                check("7 the run waits for the landing and the snap: it is still there on tick 13 (a FakePlayer on the ground lands on tick 11, the snap is on 20)",
                        SpearSkills.running(a.getUUID(), "dash") == run && run.landedAt() == 11, "landed at " + (run == null ? -1 : run.landedAt()));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 21) return false;
                check("7 after the snap (tick 20), the landing's two ticks long over, the run is gone by tick 21", SpearSkills.running(a.getUUID(), "dash") == null, "running " + SpearSkills.any(a.getUUID()));
                clearScrap();
                SpearSkills.clear(a.getUUID());
                clean();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 8. a full Dash that climbs, and its fall ------------------------------------------------------------------------------------

    private boolean dashFallScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, -30F);             // looking 30 degrees up
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(false);
                t0 = now;
                fire(level, Ability.DASH, 60);
                run = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                check("8 a full dash pitched 30 degrees up plans the whole 40 blocks, climbing about 20", run != null && Math.abs(run.plan().length() - 40.0) < 1.0E-9
                        && Math.abs(run.plan().dir().y - 0.5) < 0.01, "plan " + (run == null ? "-" : run.plan()));
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 37) return false;
                final boolean hurt = a.causeFallDamage(17F, 1F, level.damageSources().fall());
                check("8 on tick 37, still in the air, a fall of 17 blocks is cancelled and the run is still there (round 2's tick 26 is long past)",
                        !hurt && SpearSkills.running(a.getUUID(), "dash") == run && run.landedAt() < 0, "hurt " + hurt + ", landed at " + (run == null ? -1 : run.landedAt()));
                a.setOnGround(true);                                             // he lands
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 39) return false;
                final boolean hurt = a.causeFallDamage(17F, 1F, level.damageSources().fall());
                check("8 he touched down on tick 37 or 38: on tick 39, inside the landing's two ticks, the fall is still cancelled and the run is still there",
                        !hurt && SpearSkills.running(a.getUUID(), "dash") == run && run.landedAt() >= 37 && run.landedAt() <= 38,
                        "hurt " + hurt + ", landed at " + (run == null ? -1 : run.landedAt()));
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 41) return false;
                final float before = a.getHealth();
                final boolean hurt = a.causeFallDamage(17F, 1F, level.damageSources().fall());
                check("8 by tick 41 the run has left (landing + 2 ticks) and the same fall now counts (causeFallDamage answers true)",
                        SpearSkills.running(a.getUUID(), "dash") == null && hurt, "hurt " + hurt + ", health " + before + " -> " + a.getHealth()
                                + ", landed at " + (run == null ? -1 : run.landedAt()));
                a.setHealth(a.getMaxHealth());
                clean();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 9. a dash at a wall and at ground that is not ticking ------------------------------------------------------------------------------

    private boolean dashEdgeScene(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                // a wall at 20 blocks stops the full dash at the wall
                clean();
                for (int z = SZ - 3; z <= SZ + 3; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) level.setBlock(new BlockPos(SX + 20, y, z), Blocks.STONE.defaultBlockState(), 2);
                release(level, Ability.DASH, 60);
                final Dash.Plan wall = Dash.lastPlan;
                check("9 a wall whose face is 19.5 blocks out stops a full dash at the wall (about 19 blocks), not at 40", wall != null && wall.length() > 18.5 && wall.length() < 19.6, "plan " + wall);
                for (int z = SZ - 3; z <= SZ + 3; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) level.setBlock(new BlockPos(SX + 20, y, z), Blocks.AIR.defaultBlockState(), 2);
                // the strip forced only to chunk 2: the plan towards chunk 3 (loaded, level 32, not entity-ticking) stops at its edge
                unforce(level);
                force(level, STRIP_X, FROZEN_Z, 3);
                ph = 1;
            }
            case 1 -> {
                if (!stripReady(level, STRIP_X, FROZEN_Z, 3)) return false;
                final int top = (int) groundAt(level, STRIP_X * 16, FROZEN_Z * 16 + 8) + 20;
                // a floor to stand on, high enough that nothing of the ground is in the way, along the strip and one chunk past
                for (int x = STRIP_X * 16; x < (STRIP_X + 4) * 16; x++) level.setBlock(new BlockPos(x, top, FROZEN_Z * 16 + 8), Blocks.STONE.defaultBlockState(), 2);
                final double startX = (STRIP_X + 2) * 16 + 4.5;
                a.moveTo(startX, top + 1, FROZEN_Z * 16 + 8.5, -90F, 0F);
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(true);
                final boolean ticking2 = level.isPositionEntityTicking(new BlockPos((STRIP_X + 2) * 16 + 8, top, FROZEN_Z * 16 + 8));
                final boolean ticking3 = level.isPositionEntityTicking(new BlockPos((STRIP_X + 3) * 16 + 2, top, FROZEN_Z * 16 + 8));
                final boolean loaded3 = level.isLoaded(new BlockPos((STRIP_X + 3) * 16 + 2, top, FROZEN_Z * 16 + 8));
                release(level, Ability.DASH, 60);
                final Dash.Plan edge = Dash.lastPlan;
                // it starts 11.5 blocks from the end of chunk 2: the last free step is 11.0 or 11.25 (chunk 3 starts at 11.5)
                check("9 with the strip forced only to chunk 2 (chunk 3 loaded, not entity-ticking) a full dash towards it stops at the edge: 11 blocks, not 40",
                        ticking2 && !ticking3 && loaded3 && edge != null && edge.length() > 10.9 && edge.length() < 11.5,
                        "ticking2 " + ticking2 + ", ticking3 " + ticking3 + ", loaded3 " + loaded3 + ", plan " + edge);
                unforce(level);
                clean();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 10. a full Chain ------------------------------------------------------------------------------------------------------------

    private boolean fullChainScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                z1 = mob(level, EntityType.ZOMBIE, SX + 60.5, FLOOR + 1, SZ + 0.5);
                WakingNet.sentForTest = new ArrayList<>();
                fire(level, Ability.CHAIN, 60);
                final Chain.Plan hit = Chain.lastPlan;
                SpearFx throwFx = null;
                for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.CHAIN_THROW) throwFx = f;
                check("10 a Chain at full charge hooks a zombie 60 blocks out: a PULL on it, the hook on tick 15, f = 1",
                        hit != null && hit.state() == Chain.State.PULL && z1.getUUID().equals(hit.target()) && hit.hookTick() == 15 && hit.f() == 1.0F, "plan " + hit);
                check("10 its CHAIN_THROW carries ticks {15, 1000} (the holder's client grapples by the server's charge) and ends at the hook",
                        throwFx != null && throwFx.ticks().length == 2 && throwFx.ticks()[0] == 15 && throwFx.ticks()[1] == 1000 && hit != null && throwFx.b().distanceTo(hit.hook()) < 1.0E-9,
                        "fx " + (throwFx == null ? "none" : java.util.Arrays.toString(throwFx.ticks())));
                WakingNet.sentForTest = null;
                t0 = now;
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 18) return false;
                check("10 the hook lands on tick 15: the zombie took 4 (20 -> 16)", health(z1) <= 16.5F && health(z1) > 15.0F, describe(z1));
                clearScrap();
                SpearSkills.clear(a.getUUID());
                clean();
                // out of reach: 66 blocks
                z2 = mob(level, EntityType.ZOMBIE, SX + 66.5, FLOOR + 1, SZ + 0.5);
                fire(level, Ability.CHAIN, 60);
                final Chain.Plan miss = Chain.lastPlan;
                check("10 a zombie 66 blocks out is out of the 64-block reach: a MISS that goes 64 blocks", miss != null && miss.state() == Chain.State.MISS && Math.abs(miss.distance() - 64.0) < 1.0E-6,
                        "plan " + miss);
                clearScrap();
                SpearSkills.clear(a.getUUID());
                clean();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 11. a full Volley ------------------------------------------------------------------------------------------------------------

    private boolean fullVolleyScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                z1 = mob(level, EntityType.ZOMBIE, SX + 55.5, FLOOR + 1, SZ + 0.5);
                z2 = mob(level, EntityType.ZOMBIE, SX + 65.5, FLOOR + 1, SZ + 4.5);
                WakingNet.sentForTest = new ArrayList<>();
                seen = 0;
                volleyAt.clear();
                volleyFx.clear();
                t0 = now;
                fire(level, Ability.VOLLEY, 60);
                trackVolleys(now);
                ph = 1;
            }
            case 1 -> {
                trackVolleys(now);
                if (now < t0 + 60) return false;
                WakingNet.sentForTest = null;
                final StringBuilder at = new StringBuilder();
                boolean timed = volleyFx.size() == 4;
                for (int i = 0; i < volleyAt.size(); i++) {
                    at.append(volleyAt.get(i)).append(' ');
                    timed &= i < 4 && volleyAt.get(i) >= 12L * i && volleyAt.get(i) <= 12L * i + 1;       // the probe's tick may run before or after the skill's
                }
                check("11 a Volley at full charge sends four VOLLEY fx, on ticks 0, 12, 24 and 36", timed, "ticks " + at + ", fx " + volleyFx.size());
                boolean far = !volleyFx.isEmpty();
                for (SpearFx f : volleyFx) far &= Math.abs(f.b().subtract(f.a()).length() - 60.0) < 0.01 && Math.abs(f.b().subtract(f.a()).normalize().x - 1.0) < 1.0E-6;
                check("11 each VOLLEY fx's b is the far end of its 60-block reach, along the look", far, "fx " + volleyFx.size());
                final SpearFx first = volleyFx.isEmpty() ? null : volleyFx.get(0);
                final Vec3 dir = first == null ? Vec3.ZERO : first.b().subtract(first.a()).normalize();
                final Vec3 beyond = a.position().add(dir.scale(110.0)), behind = a.position().subtract(dir.scale(110.0));
                check("11 a point on the line 110 blocks from the holder (50 past the far end) is reached by the span, which the tip alone (96) would miss; a point 110 blocks behind is not",
                        first != null && SpearFx.spanReaches(beyond, first.a(), first.b(), 96.0) && !SpearFx.spanReaches(beyond, first.a(), first.a(), 96.0) && !SpearFx.spanReaches(behind, first.a(), first.b(), 96.0),
                        "first " + (first != null));
                check("11 the zombie 55 blocks out was hit (three shards of each of four volleys), the one 65 blocks out (past the 60) was not", health(z1) < 15.0F && health(z2) > 19.5F,
                        "z55 " + describe(z1) + "; z65 " + describe(z2));
                clearScrap();
                SpearSkills.clear(a.getUUID());
                clean();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private void trackVolleys(final long now) {
        final List<SpearFx> sent = WakingNet.sentForTest;
        if (sent == null) return;
        for (; seen < sent.size(); seen++) {
            final SpearFx f = sent.get(seen);
            if (f.kind() == SpearFx.VOLLEY) {
                volleyAt.add(now - t0);
                volleyFx.add(f);
            }
        }
    }

    // ---- 12. the volley's priority and cap -----------------------------------------------------------------------------------------------

    private boolean volleyOrderScene(final ServerLevel level) {
        // five sheep to the sides at 5 blocks (none on the line) and a zombie on the line at 15, a Volley at full charge: in the first volley the
        // zombie is first in the plan and takes 3 shards (the per-target cap); the two shards it cannot take go to two of the sheep
        clean();
        final double[] offsets = {-3.0, -1.5, 1.5, 3.0, 4.5};
        final List<LivingEntity> sheep = new ArrayList<>();
        for (double o : offsets) sheep.add(mob(level, EntityType.SHEEP, SX + 5.5, FLOOR + 1, SZ + 0.5 + o));
        z1 = mob(level, EntityType.ZOMBIE, SX + 15.5, FLOOR + 1, SZ + 0.5);
        fire(level, Ability.VOLLEY, 60);                                         // full charge: Volley.lastPlan is the first of four volleys
        final Volley.Plan crowd = Volley.lastPlan;
        int crowdZombie = 0, crowdSheep = 0, crowdFizzled = 0;
        if (crowd != null) {
            for (Volley.Shard sh : crowd.shards()) {
                if (sh.target() == null) crowdFizzled++;
                else if (sh.target().equals(z1.getUUID())) crowdZombie++;
                else crowdSheep++;
            }
        }
        check("12 five sheep at 5 blocks and a zombie at 15 in the cone, a full Volley: in the first volley the zombie is first and gets 3 shards (the per-target cap), two sheep 1 each",
                crowd != null && crowd.targets().size() == 3 && z1.getUUID().equals(crowd.targets().get(0)) && crowdZombie == 3 && crowdSheep == 2 && crowdFizzled == 0
                        && !crowd.targets().contains(sheep.get(4).getUUID()),
                "targets " + (crowd == null ? "-" : crowd.targets().size()) + ", zombie " + crowdZombie + ", sheep " + crowdSheep + ", fizzled " + crowdFizzled);
        SpearSkills.clear(a.getUUID());
        clearScrap();
        clean();
        // a zombie and one sheep: the zombie is first and takes three of the five shards, the cap of three to a target
        final LivingEntity lamb = mob(level, EntityType.SHEEP, SX + 5.5, FLOOR + 1, SZ + 2.5);
        z1 = mob(level, EntityType.ZOMBIE, SX + 15.5, FLOOR + 1, SZ + 0.5);
        fire(level, Ability.VOLLEY, 8);
        final Volley.Plan two = Volley.lastPlan;
        int zombieShards = 0, lambShards = 0, fizzled = 0;
        if (two != null) {
            for (Volley.Shard sh : two.shards()) {
                if (sh.target() == null) fizzled++;
                else if (sh.target().equals(z1.getUUID())) zombieShards++;
                else if (sh.target().equals(lamb.getUUID())) lambShards++;
            }
        }
        check("12 a zombie at 15 and a sheep at 5: the zombie comes first and takes 3 shards (the per-target cap), the sheep 2",
                two != null && two.targets().size() == 2 && z1.getUUID().equals(two.targets().get(0)) && zombieShards == 3 && lambShards == 2 && fizzled == 0,
                "zombie " + zombieShards + ", sheep " + lambShards + ", fizzled " + fizzled);
        SpearSkills.clear(a.getUUID());
        clearScrap();
        clean();
        return true;
    }

    // ---- 13. the strip ------------------------------------------------------------------------------------------------------------------------

    private boolean stripLoadScene(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                unforce(level);
                force(level, STRIP_X, STRIP_Z, 12);
                ph = 1;
            }
            case 1 -> {
                return stripReady(level, STRIP_X, STRIP_Z, 12);
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 14. a full Rift ----------------------------------------------------------------------------------------------------------------------

    private int groundAt(final ServerLevel level, final int x, final int z) {
        return level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
    }

    private boolean fullRiftScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                final int x = STRIP_X * 16, z = STRIP_Z * 16 + 8;
                final int gy = groundAt(level, x, z);
                for (int i = 0; i < 3; i++) level.setBlock(new BlockPos(x, gy + i, z), Blocks.STONE.defaultBlockState(), 2);     // a 3-block tower
                a.moveTo(x + 0.5, gy + 3, z + 0.5, -90F, 0F);
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(true);
                loadedBefore = level.getChunkSource().getLoadedChunksCount();
                release(level, Ability.RIFT, 60);                                // full charge: f = 1
                thrownSpear = thrownOf(level, x, z);
                check("14 a Rift thrown at full charge flies on gravity 0.00164, for 47 ticks, at 4.0 a tick",
                        thrownSpear != null && Math.abs(thrownSpear.flightGravity() - 0.00164) < 0.00003 && thrownSpear.maxFlight() == 47
                                && Math.abs(thrownSpear.getDeltaMovement().length() - 4.0) < 0.05,
                        "spear " + (thrownSpear == null ? "none" : thrownSpear.flightGravity() + ", " + thrownSpear.maxFlight() + ", " + thrownSpear.getDeltaMovement().length()));
                t0 = now;
                ph = 1;
            }
            case 1 -> {
                if (thrownSpear == null) return true;
                if (thrownSpear.state() == ThrownTitanSpear.State.FLYING && now < t0 + 80) return false;
                final double opened = thrownSpear.centre().x - (STRIP_X * 16 + 0.5);
                check("14 a level full throw from a 3-block tower opens its rift 150 blocks out (within 3), seen as RIFT", thrownSpear.state() == ThrownTitanSpear.State.RIFT && Math.abs(opened - 150.0) <= 3.0,
                        "state " + thrownSpear.state() + ", opened " + opened + " blocks out after " + (now - t0) + " ticks");
                final double limit = ThrownTitanSpear.thrownGone();
                check("14 the spear may fly home from there: the recall of a thrown spear is max(96, 150 + 26) = 176 blocks, its way home up to 60 ticks, the lying recall still 96",
                        Math.abs(limit - 176.0) < 1.0E-9 && ThrownTitanSpear.RETURN_MAX == 60 && ThrownTitanSpear.GONE_DISTANCE == 96.0, "limit " + limit);
                discardThrown();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 15. a Rift at the edge of the ticking area ---------------------------------------------------------------------------------------------

    private boolean riftEdgeScene(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                clean();
                // the strip is forced only to chunk 4: chunk 5 is loaded (level 32) but not entity-ticking
                unforce(level);
                force(level, STRIP_X, STRIP_Z, 5);
                ph = 1;
            }
            case 1 -> {
                if (!stripReady(level, STRIP_X, STRIP_Z, 5) || tick - stepStart < 120) return false;       // the chunks of the longer strip have unloaded by then
                final int x = STRIP_X * 16, z = STRIP_Z * 16 + 8;
                final int gy = groundAt(level, x, z);
                a.moveTo(x + 0.5, gy + 3, z + 0.5, -90F, 0F);
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(true);
                final boolean ticking5 = level.isPositionEntityTicking(new BlockPos(x + 5 * 16 + 2, gy, z));
                final boolean loaded5 = level.isLoaded(new BlockPos(x + 5 * 16 + 2, gy, z));
                loadedBefore = level.getChunkSource().getLoadedChunksCount();
                check("15 with chunks 0-4 forced chunk 5 is loaded but not entity-ticking", !ticking5 && loaded5, "ticking " + ticking5 + ", loaded " + loaded5);
                release(level, Ability.RIFT, 60);
                thrownSpear = thrownOf(level, x, z);
                t0 = now;
                ph = 2;
            }
            case 2 -> {
                if (thrownSpear == null) return true;
                if (thrownSpear.state() == ThrownTitanSpear.State.FLYING && now < t0 + 80) return false;
                final double edge = (STRIP_X + 5) * 16;
                final double x = thrownSpear.centre().x;
                check("15 a full throw towards chunk 5 opens at the edge of chunk 4 (within one 4-block step of its end), not 150 blocks out",
                        thrownSpear.state() == ThrownTitanSpear.State.RIFT && x < edge && x >= edge - 4.5, "state " + thrownSpear.state() + ", opened at x " + x + ", the edge is " + edge);
                final int loadedAfter = level.getChunkSource().getLoadedChunksCount();
                check("15 and no chunk was loaded or generated by the flight", loadedAfter == loadedBefore, "loaded " + loadedBefore + " -> " + loadedAfter);
                discardThrown();
                unforce(level);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 16. a spear frozen in the air ------------------------------------------------------------------------------------------------------------

    private boolean frozenScene(final ServerLevel level) {
        final long now = now(level);
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                clean();
                unforce(level);
                force(level, STRIP_X, FROZEN_Z, 3);
                ph = 1;
            }
            case 1 -> {
                if (!stripReady(level, STRIP_X, FROZEN_Z, 3)) return false;
                final int x = STRIP_X * 16, z = FROZEN_Z * 16 + 8;
                final int gy = groundAt(level, x, z);
                a.moveTo(x + 0.5, gy, z + 0.5, -90F, 0F);
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(true);
                release(level, Ability.RIFT, 10);                                // the minimum: f = 0
                thrownSpear = thrownOf(level, x, z);
                t0 = now;
                ph = 2;
            }
            case 2 -> {
                if (thrownSpear == null) return true;
                if (thrownSpear.state() == ThrownTitanSpear.State.FLYING && now < t0 + 60) return false;
                final int chunkX = ((int) Math.floor(thrownSpear.centre().x)) >> 4;
                check("16 a throw at the minimum charge opens its rift in chunk 1 of the strip", thrownSpear.state() == ThrownTitanSpear.State.RIFT && chunkX == STRIP_X + 1,
                        "state " + thrownSpear.state() + ", chunk " + (chunkX - STRIP_X));
                // chunk 1 stops being ticked: chunks 0 and 2 stay forced, so it drops to level 32 (loaded, not ticking)
                level.setChunkForced(STRIP_X + 1, FROZEN_Z, false);
                forced.removeIf(c -> c[0] == STRIP_X + 1 && c[1] == FROZEN_Z);
                t0 = now;
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 3) return false;
                final boolean frozen = !level.isPositionEntityTicking(thrownSpear.blockPosition()) && level.isLoaded(thrownSpear.blockPosition()) && !thrownSpear.isRemoved();
                check("16 the chunk of the rift is loaded and no longer entity-ticking, and the spear is still there, frozen in it", frozen, "frozen " + frozen);
                ph = 4;
                t0 = now;
            }
            case 4 -> {
                final ItemStack back = findSpear();
                if (back == null && now < t0 + SpearBinding.STALE_THROWN + 2 * SpearBinding.LEDGER_INTERVAL) return false;
                final TitanSpearLedger.Copy copy = TitanSpearLedger.get(server).copy(true, c1.n());
                check("16 within 100 + 2 x 20 ticks the copy is back in the holder's inventory, the frozen entity is gone and the ledger names no loss",
                        back != null && thrownSpear.isRemoved() && copy != null && copy.state() != TitanSpearLedger.State.LOST && TitanSpears.bound(back, server) != null,
                        "back " + (back != null) + ", entity removed " + thrownSpear.isRemoved() + ", state " + (copy == null ? "-" : copy.state()) + ", after " + (now - t0) + " ticks");
                check("16 the flight's entry is gone from the ledger's book", SpearBinding.FLIGHT.isEmpty(), "entries " + SpearBinding.FLIGHT.size());
                if (back != null) {
                    stackA = back;
                    a.getInventory().setItem(3, stackA);
                }
                unforce(level);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 17. the minimum charge ---------------------------------------------------------------------------------------------------------------------

    private boolean minimumScene(final ServerLevel level) {
        clean();
        stand(a);
        fire(level, Ability.DASH, Ability.DASH.minCharge());
        final Dash.Plan d = Dash.lastPlan;
        check("17 a Dash released at its minimum plays round 2's numbers: 8 blocks at 1.6 a tick for 5 ticks, f = 0",
                d != null && Math.abs(d.length() - 8.0) < 1.0E-9 && d.ticks() == 5 && d.speed() == 1.6 && d.f() == 0.0F, "plan " + d);
        SpearSkills.clear(a.getUUID());
        clean();
        fire(level, Ability.CHAIN, Ability.CHAIN.minCharge());
        final Chain.Plan c = Chain.lastPlan;
        check("17 a Chain at its minimum reaches 20 blocks, its head flies 2.5 a tick (a miss's hook tick is 8)", c != null && c.state() == Chain.State.MISS && Math.abs(c.distance() - 20.0) < 1.0E-6
                && c.hookTick() == 8 && c.f() == 0.0F, "plan " + c);
        SpearSkills.clear(a.getUUID());
        clean();
        fire(level, Ability.VOLLEY, Ability.VOLLEY.minCharge());
        final Volley.Plan v = Volley.lastPlan;
        final Volley.Run vr = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
        check("17 a Volley at its minimum is one volley of five fizzling shards (nobody in the cone), 16 blocks at 1.6 a tick: the last one lands on tick 20 (wave 8 + 2 + 10)",
                v != null && vr != null && vr.volleys() == 1 && v.shards().size() == 5 && v.shards().get(4).hitTick() == SpearMotion.hitTick(8, 16.0), "volleys " + (vr == null ? -1 : vr.volleys())
                        + ", last " + (v == null ? -1 : v.shards().get(4).hitTick()));
        SpearSkills.clear(a.getUUID());
        clean();
        release(level, Ability.RIFT, Ability.RIFT.minCharge());
        final ThrownTitanSpear t = thrownOf(level, SX, SZ);
        check("17 a Rift at its minimum flies at 2.5 a tick on gravity 0.05 for 30 ticks, as in round 2",
                t != null && t.flightGravity() == 0.05 && t.maxFlight() == 30 && Math.abs(t.getDeltaMovement().length() - 2.5) < 0.05,
                "spear " + (t == null ? "none" : t.flightGravity() + ", " + t.maxFlight() + ", " + t.getDeltaMovement().length()));
        thrownSpear = t;
        discardThrown();
        clean();
        // above the build limit the column is just as loaded (round 2 let a dash out of the End's void and a chain from high above): a Dash
        // there still has its 8 blocks and a Chain its 20
        a.moveTo(SX + 0.5, level.getMaxBuildHeight() + 6, SZ + 0.5, -90F, 0F);
        a.setDeltaMovement(Vec3.ZERO);
        a.setOnGround(false);
        Dash.lastPlan = null;
        fire(level, Ability.DASH, Ability.DASH.minCharge());
        final Dash.Plan high = Dash.lastPlan;
        SpearSkills.clear(a.getUUID());
        Chain.lastPlan = null;
        fire(level, Ability.CHAIN, Ability.CHAIN.minCharge());
        final Chain.Plan highChain = Chain.lastPlan;
        check("17 above the build limit a Dash still goes its 8 blocks and a Chain reaches its 20 (the reach checks the chunk column, not the height)",
                high != null && Math.abs(high.length() - 8.0) < 1.0E-9 && highChain != null && Math.abs(highChain.distance() - 20.0) < 1.0E-6,
                "dash " + high + ", chain " + highChain);
        SpearSkills.clear(a.getUUID());
        stand(a);
        clean();
        return true;
    }

    // ---- 18. R3g: a cancelled charge ----------------------------------------------------------------------------------------------------------

    private boolean cancelScene(final ServerLevel level) {
        final UUID id = a.getUUID();
        clean();
        WakingNet.sentForTest = new ArrayList<>();
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.DASH.index());
        final InteractionResultHolder<ItemStack> used = item.use(level, a, InteractionHand.MAIN_HAND);
        WakingNet.chargeReport(a, 60);
        check("18 a charge is under way with a report held for its release", used.getResult().consumesAction() && a.isUsingItem() && SpearChargeReports.size() == 1,
                "using " + a.isUsingItem() + ", reports " + SpearChargeReports.size());
        WakingNet.chargeCancel(a);
        check("18 the cancel stops the use and drops the report", !a.isUsingItem() && SpearChargeReports.size() == 0, "using " + a.isUsingItem() + ", reports " + SpearChargeReports.size());
        // the release packet that follows is vanilla's releaseUsingItem: with no use left it finds nothing to release
        a.releaseUsingItem();
        check("18 the release that follows fires nothing: no dash, no cooldown, no lock, no effect sent, the store still empty",
                SpearSkills.running(id, "dash") == null && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()) && WakingNet.sentForTest.isEmpty()
                        && SpearChargeReports.size() == 0,
                "ready " + stackA.get(WakingComponents.TITAN_SPEAR_READY.get()) + ", sent " + WakingNet.sentForTest.size() + ", reports " + SpearChargeReports.size());
        // a cancel from a player who is not using anything changes nothing and leaves no report behind
        SpearChargeReports.put(id, 30, now(level));
        WakingNet.chargeCancel(a);
        check("18 a cancel with nothing in use is harmless and drops a stray report", !a.isUsingItem() && SpearChargeReports.size() == 0, "reports " + SpearChargeReports.size());
        // a cancel does not stop another item in use
        a.getInventory().setItem(4, new ItemStack(net.minecraft.world.item.Items.BOW));
        a.getInventory().selected = 4;
        a.startUsingItem(InteractionHand.MAIN_HAND);
        WakingNet.chargeCancel(a);
        check("18 a cancel leaves a player using something that is not a Titan spear alone", a.isUsingItem(), "using " + a.isUsingItem());
        a.stopUsingItem();
        a.getInventory().setItem(4, ItemStack.EMPTY);
        a.getInventory().selected = 3;
        WakingNet.sentForTest = null;
        clean();
        return true;
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------

    /** Releases A's spear with {@code ability} selected and the server's own count of {@code held} ticks, from a clear cooldown. */
    private void release(final ServerLevel level, final Ability ability, final int held) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - held);
        SpearSkills.clear(a.getUUID());
    }

    /** Releases A's spear with the server's count of {@code held} ticks and leaves the skill it starts running. */
    private void fire(final ServerLevel level, final Ability ability, final int held) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - held);
    }

    private static float health(final LivingEntity e) {
        return e.isAlive() ? e.getHealth() : 0.0F;
    }

    private static String describe(final LivingEntity e) {
        return e.isAlive() ? "alive " + e.getHealth() : "gone: removed " + e.isRemoved() + " (" + e.getRemovalReason() + "), health " + e.getHealth() + ", last damage "
                + (e.getLastDamageSource() == null ? "none" : e.getLastDamageSource().type().msgId());
    }

    /** A mob that stays where it is (no AI), not despawning. */
    private <T extends Mob> T mob(final ServerLevel level, final EntityType<T> type, final double x, final double y, final double z) {
        final T m = type.create(level);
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

    /** The thrown spear A just threw, looked up in the strip around ({@code x}, {@code z}), or null. */
    private ThrownTitanSpear thrownOf(final ServerLevel level, final double x, final double z) {
        final List<ThrownTitanSpear> found = level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(x - 50, level.getMinBuildHeight(), z - 40, x + 400, level.getMaxBuildHeight(), z + 40),
                sp -> sp.getOwner() == a && !sp.isRemoved());
        return found.isEmpty() ? null : found.get(0);
    }

    private void discardThrown() {
        if (thrownSpear != null && !thrownSpear.isRemoved()) {
            thrownSpear.setStack(ItemStack.EMPTY);                               // so the leave handler counts no loss
            SpearBinding.forgetFlight(thrownSpear);
            thrownSpear.discard();
        }
        // the copy is not in A's hands any more: a fresh stack of the ledger's current one goes in
        stackA = TitanSpears.makeStack(a.getServer(), c1);
        a.getInventory().setItem(3, stackA);
    }

    /** The spear in A's inventory that is the copy's current one, or null. */
    private ItemStack findSpear() {
        for (int i = 0; i < a.getInventory().getContainerSize(); i++) {
            final ItemStack st = a.getInventory().getItem(i);
            if (st.is(WakingItems.TITAN_SPEAR.get()) && TitanSpears.bound(st, a.getServer()) != null) return st;
        }
        return null;
    }

    /** Forces {@code count} chunks along +x from ({@code cx}, {@code cz}); {@link #unforce} lets them go. */
    private void force(final ServerLevel level, final int cx, final int cz, final int count) {
        for (int i = 0; i < count; i++) {
            level.setChunkForced(cx + i, cz, true);
            forced.add(new int[] {cx + i, cz});
        }
    }

    private void unforce(final ServerLevel level) {
        for (int[] c : forced) level.setChunkForced(c[0], c[1], false);
        forced.clear();
    }

    /** Whether the whole strip is loaded and entity-ticking (a forced chunk is, a tick or two after it is loaded). */
    private boolean stripReady(final ServerLevel level, final int cx, final int cz, final int count) {
        for (int i = 0; i < count; i++) {
            if (!level.isPositionEntityTicking(new BlockPos((cx + i) * 16 + 8, 0, cz * 16 + 8))) return false;
        }
        return true;
    }

    private int aborts() {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.ABORT && f.entityId() == a.getId()) k++;
        return k;
    }

    private void clean() {
        SpearSkills.clear(a.getUUID());
        SpearChargeReports.forget(a.getUUID());
        TitanSpears.INTENTS.remove(a.getUUID());
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        stand(a);
    }

    private static void stand(final FakePlayer p) {
        p.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.setOnGround(true);
        p.setShiftKeyDown(false);
        p.getAbilities().flying = false;
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearcharge:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with 14 blocks of air over it, wide enough that a chain finds nothing within its 20 blocks (and for the full charge's 60). */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 76; x++) {
            for (int z = SZ - 12; z <= SZ + 12; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private void finish(final ServerLevel level) {
        unforce(level);
        SpearSkills.clearAll();
        SpearChargeReports.clear();
        TitanSpears.playersForTest.clear();
        WakingNet.sentForTest = null;
        LOG.info(TAG + "RESULT spearcharge: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
