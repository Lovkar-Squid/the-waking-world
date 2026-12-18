package me.lovkar.wwspearcharge;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearChargeReports;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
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
 *   <li>a Rift thrown with relics carries them, and saves and loads them.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearcharge")
public class SpearChargeProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearcharge");
    private static final String TAG = "[spearcharge] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 400;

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
        check("setup: a dedicated server, A at Awakening IV with all five powers, the round-3 defaults loaded (full charge 60, combo 1.5 s, relics on)",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && WakingConfig.spearFullChargeTicks() == 60 && WakingConfig.spearComboSeconds() == 1.5
                        && WakingConfig.spearRelics() && WakingConfig.spearVolleyCooldown() == 7 && SpearChargeReports.size() == 0,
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

    /** A stone floor with 14 blocks of air over it, wide enough that a chain finds nothing within its 20 blocks. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 46; x++) {
            for (int z = SZ - 12; z <= SZ + 12; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private void finish(final ServerLevel level) {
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
