package me.lovkar.wwspearrelics;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.ritual.SigilAltars;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.RiftMath;
import me.lovkar.wakingworld.titanspear.SpearBinding;
import me.lovkar.wakingworld.titanspear.SpearCooldowns;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearLifeSteal;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.Element;
import me.lovkar.wakingworld.titanspear.sigil.SigilRite;
import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import me.lovkar.wakingworld.titanspear.skill.Chain;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import me.lovkar.wakingworld.titanspear.skill.Slam;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;

/**
 * Round 3, chunk R3d (docs/PLAN-TITAN-SPEAR-3.md section 4.3 "spearrelics"): the Void Sigil and the Heart of the End on a dedicated server.
 *
 * <ol>
 *   <li>the Void Sigil binds with the altar's rite: SOCKET_START names it (ids[0] = 6, no element mask), the relic stays in the inventory
 *   until the commit tick and one is taken there, the copy's relics read 1 and survive a ledger save and load, the spear in hand mirrors
 *   them, the log names the binding (6), SOCKET_END names it and the screen's state carries it;</li>
 *   <li>the sigil maths (a socket, an assignment, a level lowered and raised) leave the relics as they are;</li>
 *   <li>the refusals: the Void Sigil again is {@code already_socketed}, a Heart not carried is {@code no_relic} (its own line), a relic
 *   outside 0..1 is dropped;</li>
 *   <li>a Heart rite broken by a move past {@code sigilRiteMaxMove}: SOCKET_ABORT names the Heart, nothing is taken, nothing is bound;</li>
 *   <li>a Heart rite whose ledger save fails: an abort, nothing taken, nothing bound, nothing logged; the next rite binds it (relics 3);</li>
 *   <li>the Heart's cooldowns: the Volley's and the Dash's spans are a quarter shorter than with {@code spearRelics} off;</li>
 *   <li>life steal: a tenth of what the blow took, in one SOUL effect per 4 ticks, 12 ticks after it; the cap per 2 seconds; at most five
 *   souls drawn while every victim heals; the melee, the thrown spear's hit and burst do too; a Void-only spear, a spared target,
 *   {@code spearRelics} off, a stale cast note, the wild burst and a holder gone at the landing tick do not; a kill is flagged.</li>
 * </ol>
 * Every health is checked as a difference, to 0.001.
 */
@Mod("wwspearrelics")
public final class SpearRelicsProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearrelics");
    private static final String TAG = "[spearrelics] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 1600;
    private static final double EPS = 1.0E-3;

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
    private ItemStack stackA;
    private TitanSpearItem item;
    private final BlockPos altar = new BlockPos(SX, FLOOR + 1, SZ);
    private final List<Entity> scrap = new ArrayList<>();

    public SpearRelicsProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("1 the Void Sigil binds", this::voidBinds);
        add("2 the sigil maths keep the relics", this::sigilMaths);
        add("3 refusals", this::refusals);
        add("4 a Heart rite broken by a move", this::brokenByMove);
        add("5 a failed save, then the Heart binds", this::failedSave);
        add("6 the Heart's cooldowns", this::cooldowns);
        add("7 life steal", this::lifeSteal);
        // R3e: the overcharge, each ability held to full + 20 with the Void Sigil bound, then the same hold without it
        add("9 R3e: the Void Sigil alone, no elements", this::overSetup);
        add("9a overcharged Rift", l -> riftScene(l, true));
        add("9b overcharged Dash", l -> dashScene(l, true));
        add("9c overcharged Chain", l -> chainScene(l, true, false));
        add("9c2 overcharged Chain on a heavy primary (a reel)", l -> chainScene(l, true, true));
        add("9c3 overcharged Chain whose hit kills the primary", this::chainKilled);
        add("9d overcharged Chain, protection", this::chainProtection);
        add("9e overcharged Volley", l -> volleyScene(l, true));
        add("9f overcharged Slam", l -> slamScene(l, true));
        add("9g the same hold without the Void Sigil: Rift", l -> riftScene(l, false));
        add("9h without the Void Sigil: Dash", l -> dashScene(l, false));
        add("9i without the Void Sigil: Chain", l -> chainScene(l, false, false));
        add("9j without the Void Sigil: Volley", l -> volleyScene(l, false));
        add("9k without the Void Sigil: Slam", l -> slamScene(l, false));
        add("9z R3e: the relics and sigils back", this::overTeardown);
        add("8 the end", this::theEnd);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onIncoming);
    }

    /** Entities whose incoming damage a protection (another mod's claim, here a listener) cancels. */
    private final Set<Integer> cancelIds = new HashSet<>();

    private void onIncoming(final LivingIncomingDamageEvent event) {
        if (cancelIds.contains(event.getEntity().getId())) event.setCanceled(true);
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
            LOG.error(TAG + "EXCEPTION in step '" + names.get(stepIndex) + "'", t);
            LOG.info(TAG + "RESULT spearrelics: FAIL");
            stepIndex = steps.size();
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
        level.setDayTime(18000);
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);        // the rig is peaceful, which removes hostile mobs at once
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "RelicA");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "RelicA", 5, 0, 0, 0);
        TitanSpears.setLevel(server, true, c1.n(), 4);
        // a claimed copy is PENDING until it is delivered: as a return (no ceremony) it becomes a working copy
        ledger.setPending(c1, TitanSpearLedger.PendingKind.RETURN, now(level));
        TitanSpears.deliver(server, a);
        platform(level);
        level.setBlock(altar, altarState(), 3);
        stackA = held(a, c1);
        WakingNet.sentForTest = new ArrayList<>();
        WakingNet.stateSentForTest = new ArrayList<>();
        SigilSessions.clearAll();
        SpearSkills.clearAll();
        SpearLifeSteal.clearAll();
        check("setup: a dedicated server, one copy at Awakening IV, an altar, the relic keys at their defaults (relics on, steal 0.1, no cap, cut 0.25)",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && c1.relics() == 0 && WakingConfig.spearRelics() && near(WakingConfig.spearLifeSteal(), 0.1)
                        && WakingConfig.spearLifeStealCap() == 0.0 && near(WakingConfig.spearHeartCooldownCut(), 0.25) && WakingConfig.sigilRiteMaxMove() == 1.5
                        && WakingConfig.spearVolleyCooldown() == 7 && WakingConfig.spearDashCooldown() == 6 && level.getBlockEntity(altar) instanceof SigilAltarBlockEntity,
                "mask " + c1.unlocked() + ", relics " + c1.relics() + ", steal " + WakingConfig.spearLifeSteal() + ", cap " + WakingConfig.spearLifeStealCap());
        return true;
    }

    // ---- 1. the Void Sigil binds ---------------------------------------------------------------------------------------

    private int commitAge = -1;
    private boolean takenEarly;

    private boolean voidBinds(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                stackA = held(a, c1);
                give(a, WakingItems.VOID_SIGIL.get(), 2);
                stand(a, SX + 0.5, SZ + 2.5);
                WakingNet.sentForTest.clear();
                WakingNet.stateSentForTest.clear();
                SigilSessions.forgetRequestsForTest();
                SigilSessions.forgetCalmForTest();
                final String open = SigilSessions.open(a, level, altar);
                SigilSessions.forgetRequestsForTest();
                final String begin = SigilSessions.beginRelic(a, 0);
                final SigilRite.State r = SigilSessions.riteOf(a.getUUID());
                check("1 the holder at the altar begins the Void Sigil's rite (RelicBegin 0): a relic rite of offering 6",
                        open == null && begin == null && r != null && r.isRelic() && r.offering() == 6 && r.relicBit() == TitanSpearLedger.RELIC_VOID, open + " / " + begin + " / " + r);
                final SpearFx start = first(SpearFx.SOCKET_START);
                check("1 SOCKET_START names the relic in ids[0] (6) with the socket and relic masks after it, and carries no element mask",
                        count(SpearFx.SOCKET_START) == 1 && start.ids().length == 3 && start.ids()[0] == 6 && start.ids()[1] == 0 && start.ids()[2] == 0
                                && SpearFx.elementsOf(start.seed()) == 0 && start.ticks()[0] == SigilRite.TICKS && start.entityId() == a.getId(), String.valueOf(start));
                commitAge = -1;
                takenEarly = false;
                ph = 1;
            }
            case 1 -> {
                final SigilRite.State r = SigilSessions.riteOf(a.getUUID());
                if (r != null) {
                    final int left = itemCount(a, WakingItems.VOID_SIGIL.get());
                    if (r.committed() && commitAge < 0) commitAge = r.age();
                    if (!r.committed() && left != 2 || r.committed() && left != 1) takenEarly = true;
                    return false;
                }
                final TitanSpearLedger.Copy back = reload(level).copy(true, c1.n());
                check("1 the relic is taken at the commit tick (80, or the one after by listener order) and not one tick before",
                        !takenEarly && (commitAge == SigilRite.COMMIT || commitAge == SigilRite.COMMIT + 1), "committed at age " + commitAge + ", taken early " + takenEarly);
                check("1 one Void Sigil is gone, the copy's relics read 1 and survive a ledger save and load, the spear in hand mirrors them",
                        itemCount(a, WakingItems.VOID_SIGIL.get()) == 1 && c1.relics() == TitanSpearLedger.RELIC_VOID && back != null && back.relics() == TitanSpearLedger.RELIC_VOID
                                && Integer.valueOf(TitanSpearLedger.RELIC_VOID).equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_RELICS.get()))
                                && c1.sigSocketed() == 0,
                        "count " + itemCount(a, WakingItems.VOID_SIGIL.get()) + ", relics " + c1.relics() + ", reloaded " + (back == null ? null : back.relics())
                                + ", mirror " + a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_RELICS.get()));
                final List<TitanSpearLedger.SigEntry> log = c1.sigLog();
                check("1 the log names the binding: offering 6, by A", log.size() == 1 && log.get(0).element() == 6 && a.getUUID().equals(log.get(0).holder()), String.valueOf(log));
                final SpearFx end = first(SpearFx.SOCKET_END);
                check("1 exactly SOCKET_START then SOCKET_END; the end names the Void Sigil (6), the socket mask 0 and the relics 1, with no element mask",
                        WakingNet.sentForTest.size() == 2 && WakingNet.sentForTest.get(0).kind() == SpearFx.SOCKET_START && end != null && end.ids().length == 3
                                && end.ids()[0] == 6 && end.ids()[1] == 0 && end.ids()[2] == TitanSpearLedger.RELIC_VOID && SpearFx.elementsOf(end.seed()) == 0,
                        WakingNet.sentForTest.toString());
                boolean refresh = false;
                for (WakingNet.SigilStateSent s : WakingNet.stateSentForTest) refresh |= s.state().mode() == WakingNet.SIGIL_REFRESH && s.state().relics() == TitanSpearLedger.RELIC_VOID;
                final WakingNet.SigilStateSent last = lastState();
                check("1 the screen's state carries the relic: a REFRESH with relics 1 at the commit, OPEN with relics 1 when the rite has settled",
                        refresh && last != null && last.state().mode() == WakingNet.SIGIL_OPEN && last.state().relics() == TitanSpearLedger.RELIC_VOID
                                && SigilSessions.sessionOf(a.getUUID()) != null, "last " + last);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 2. the sigil maths keep the relics -------------------------------------------------------------------------------------

    private boolean sigilMaths(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final Element ice = Element.ICE;
        TitanSpears.socketSigil(server, c1, ice, a);
        final boolean afterSocket = c1.relics() == TitanSpearLedger.RELIC_VOID && c1.sigils().has(ice);
        SigilSessions.forgetCalmForTest();
        // assigned and then moved through the one entry point (assignSigil), as the screen's SigilAssign does
        final String assigned = TitanSpears.assignSigil(a, c1, ice.ordinal(), Ability.RIFT.index(), -1);
        final boolean onRift = assigned == null && c1.relics() == TitanSpearLedger.RELIC_VOID && c1.sigils().abilityOf(ice.ordinal()) == Ability.RIFT.index();
        final String moved = TitanSpears.assignSigil(a, c1, ice.ordinal(), Ability.CHAIN.index(), -1);
        final boolean afterAssign = onRift && moved == null && c1.relics() == TitanSpearLedger.RELIC_VOID
                && c1.sigils().abilityOf(ice.ordinal()) == Ability.CHAIN.index();
        TitanSpears.setLevel(server, true, c1.n(), 2);
        TitanSpears.setLevel(server, true, c1.n(), 4);                           // the level's sanitize runs on both writes
        final boolean afterLevels = c1.relics() == TitanSpearLedger.RELIC_VOID && c1.sigils().has(ice) && c1.unlocked() == 0b11111;
        TitanSpears.refreshState(stackA, server);
        final TitanSpearLedger.Copy back = reload(level).copy(true, c1.n());
        check("2 a socket, an assignment, a move to another ability and a level lowered and raised (sanitize) leave the relics at 1, in the ledger, after a reload and on the spear",
                afterSocket && afterAssign && afterLevels && back != null && back.relics() == TitanSpearLedger.RELIC_VOID && back.sigils().equals(c1.sigils())
                        && Integer.valueOf(TitanSpearLedger.RELIC_VOID).equals(stackA.get(WakingComponents.TITAN_SPEAR_RELICS.get())),
                "socket " + afterSocket + ", assign " + afterAssign + ", levels " + afterLevels + ", reloaded " + (back == null ? null : back.relics()));
        check("2 the log has the Ice binding after the relic's (6, then Ice)", c1.sigLog().size() == 2 && c1.sigLog().get(0).element() == 6
                && c1.sigLog().get(1).element() == ice.ordinal(), String.valueOf(c1.sigLog()));
        return true;
    }

    // ---- 3. refusals ---------------------------------------------------------------------------------------------------------

    private boolean refusals(final ServerLevel level) {
        final List<String> before = inventory(a);
        WakingNet.sentForTest.clear();
        WakingNet.stateSentForTest.clear();
        SigilAltars.lastLineForTest = null;
        SigilSessions.forgetRequestsForTest();
        final String again = SigilSessions.beginRelic(a, 0);
        check("3 the Void Sigil a second time is refused already_socketed, with the sigil's own line, and no rite starts",
                "already_socketed".equals(again) && "chat.wakingworld.titan_spear.sigil.already_socketed".equals(SigilAltars.lastLineForTest)
                        && SigilSessions.riteOf(a.getUUID()) == null, again + " / " + SigilAltars.lastLineForTest);
        SigilAltars.lastLineForTest = null;
        WakingNet.stateSentForTest.clear();
        SigilSessions.forgetRequestsForTest();
        final String none = SigilSessions.beginRelic(a, 1);
        final WakingNet.SigilStateSent back = lastState();
        check("3 a Heart of the End not carried is refused no_relic with chat.wakingworld.sigil.no_relic, and the screen comes back (OPEN)",
                "no_relic".equals(none) && "chat.wakingworld.sigil.no_relic".equals(SigilAltars.lastLineForTest) && SigilSessions.riteOf(a.getUUID()) == null
                        && back != null && back.state().mode() == WakingNet.SIGIL_OPEN, none + " / " + SigilAltars.lastLineForTest + " / " + back);
        SigilAltars.lastLineForTest = null;
        SigilSessions.forgetRequestsForTest();
        final String five = SigilSessions.beginRelic(a, 5);
        SigilSessions.forgetRequestsForTest();
        final String minus = SigilSessions.beginRelic(a, -1);
        check("3 a relic outside 0..1 is dropped: BAD, no line, no rite",
                SigilSessions.BAD.equals(five) && SigilSessions.BAD.equals(minus) && SigilAltars.lastLineForTest == null && SigilSessions.riteOf(a.getUUID()) == null,
                five + " / " + minus + " / " + SigilAltars.lastLineForTest);
        check("3 no refusal sent an effect, took anything or bound anything",
                WakingNet.sentForTest.isEmpty() && inventory(a).equals(before) && c1.relics() == TitanSpearLedger.RELIC_VOID, "sent " + WakingNet.sentForTest);
        return true;
    }

    // ---- 4. a Heart rite broken by a move ------------------------------------------------------------------------------------------

    private boolean brokenByMove(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                give(a, WakingItems.HEART_OF_THE_END.get(), 1);
                stand(a, SX + 0.5, SZ + 2.5);
                WakingNet.sentForTest.clear();
                SigilSessions.forgetRequestsForTest();
                final String begin = SigilSessions.beginRelic(a, 1);
                final SpearFx start = first(SpearFx.SOCKET_START);
                check("4 the Heart's rite begins (RelicBegin 1): SOCKET_START ids {7, the Ice bit, relics 1}",
                        begin == null && start != null && start.ids().length == 3 && start.ids()[0] == 7 && start.ids()[1] == Element.ICE.bit()
                                && start.ids()[2] == TitanSpearLedger.RELIC_VOID, begin + " / " + start);
                ph = 1;
            }
            case 1 -> {
                final SigilRite.State r = SigilSessions.riteOf(a.getUUID());
                if (r != null && r.age() < 20) return false;
                stand(a, SX + 0.5 + WakingConfig.sigilRiteMaxMove() + 0.5, SZ + 2.5);   // 2 blocks: past the 1.5 a rite allows, still in reach
                ph = 2;
            }
            case 2 -> {
                if (SigilSessions.riteOf(a.getUUID()) != null && tick - stepStart < 200) return false;
                final SpearFx abort = first(SpearFx.SOCKET_ABORT);
                check("4 the move breaks the rite: one SOCKET_ABORT naming the Heart (7) with the relics 1, no SOCKET_END",
                        SigilSessions.riteOf(a.getUUID()) == null && count(SpearFx.SOCKET_ABORT) == 1 && abort.ids().length == 3 && abort.ids()[0] == 7
                                && abort.ids()[2] == TitanSpearLedger.RELIC_VOID && SpearFx.elementsOf(abort.seed()) == 0 && count(SpearFx.SOCKET_END) == 0,
                        WakingNet.sentForTest.toString());
                check("4 nothing is taken and nothing bound: the Heart is still carried, relics 1",
                        itemCount(a, WakingItems.HEART_OF_THE_END.get()) == 1 && c1.relics() == TitanSpearLedger.RELIC_VOID && c1.sigLog().size() == 2,
                        "hearts " + itemCount(a, WakingItems.HEART_OF_THE_END.get()) + ", relics " + c1.relics());
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 5. a failed save, then the Heart binds ----------------------------------------------------------------------------------

    private boolean failedSave(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 2.5);
                WakingNet.sentForTest.clear();
                SigilSessions.forgetRequestsForTest();                           // the pause after a broken rite
                TitanSpears.failNextSaveForTest();
                final String begin = SigilSessions.beginRelic(a, 1);
                check("5 the Heart's rite begins again, with the next ledger save set to fail", begin == null && SigilSessions.riteOf(a.getUUID()) != null, begin);
                ph = 1;
            }
            case 1 -> {
                if (SigilSessions.riteOf(a.getUUID()) != null) return false;
                final TitanSpearLedger.Copy back = reload(level).copy(true, c1.n());
                check("5 the failed save aborts the commit: SOCKET_ABORT (7), no SOCKET_END",
                        count(SpearFx.SOCKET_ABORT) == 1 && first(SpearFx.SOCKET_ABORT).ids()[0] == 7 && count(SpearFx.SOCKET_END) == 0, WakingNet.sentForTest.toString());
                check("5 a failed save consumes nothing and binds nothing: the Heart still carried, relics 1, the log unchanged, the same after a reload",
                        itemCount(a, WakingItems.HEART_OF_THE_END.get()) == 1 && c1.relics() == TitanSpearLedger.RELIC_VOID && c1.sigLog().size() == 2
                                && back != null && back.relics() == TitanSpearLedger.RELIC_VOID && back.sigLog().size() == 2
                                && Integer.valueOf(TitanSpearLedger.RELIC_VOID).equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_RELICS.get())),
                        "hearts " + itemCount(a, WakingItems.HEART_OF_THE_END.get()) + ", relics " + c1.relics() + ", log " + c1.sigLog().size());
                WakingNet.sentForTest.clear();
                WakingNet.stateSentForTest.clear();
                SigilSessions.forgetRequestsForTest();
                final String begin = SigilSessions.beginRelic(a, 1);
                check("5 the next Heart rite begins", begin == null, begin);
                ph = 2;
            }
            case 2 -> {
                if (SigilSessions.riteOf(a.getUUID()) != null) return false;
                final TitanSpearLedger.Copy back = reload(level).copy(true, c1.n());
                final SpearFx end = first(SpearFx.SOCKET_END);
                check("5 the Heart binds: relics 3 in the ledger, after a reload and on the spear, the Heart taken, the log names 7",
                        c1.relics() == 3 && back != null && back.relics() == 3 && itemCount(a, WakingItems.HEART_OF_THE_END.get()) == 0
                                && Integer.valueOf(3).equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_RELICS.get()))
                                && c1.sigLog().size() == 3 && c1.sigLog().get(2).element() == 7 && itemCount(a, WakingItems.VOID_SIGIL.get()) == 1,
                        "relics " + c1.relics() + ", log " + c1.sigLog());
                check("5 SOCKET_END names the Heart (7) with the relics 3", end != null && end.ids()[0] == 7 && end.ids()[2] == 3 && count(SpearFx.SOCKET_ABORT) == 0,
                        WakingNet.sentForTest.toString());
                boolean refresh = false;
                for (WakingNet.SigilStateSent s : WakingNet.stateSentForTest) refresh |= s.state().relics() == 3;
                check("5 the screen's state carries relics 3", refresh, String.valueOf(WakingNet.stateSentForTest));
                SigilSessions.cancel(a);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 6. the Heart's cooldowns -------------------------------------------------------------------------------------------------

    private boolean cooldowns(final ServerLevel level) {
        stand(a, SX + 20.5, SZ + 20.5);
        final int volleyOn = span(level, Ability.VOLLEY), dashOn = span(level, Ability.DASH);
        setConfig("SPEAR_RELICS", false);
        final int volleyOff = span(level, Ability.VOLLEY), dashOff = span(level, Ability.DASH);
        setConfig("SPEAR_RELICS", true);
        check("6 with spearRelics off the spans are round 2's (Volley 140, Dash 120)", volleyOff == 140 && dashOff == 120, "volley " + volleyOff + ", dash " + dashOff);
        check("6 with the Heart bound the Volley's and the Dash's spans are a quarter shorter (round(0.75 x span))",
                volleyOn == Math.round(volleyOff * 0.75) && dashOn == Math.round(dashOff * 0.75), "volley " + volleyOn + " vs " + volleyOff + ", dash " + dashOn + " vs " + dashOff);
        check("6 the switch only gates the effect: the relics stay 3", c1.relics() == 3 && WakingConfig.spearRelics(), "relics " + c1.relics());
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        stand(a, SX + 0.5, SZ + 2.5);
        return true;
    }

    /** A's spear released with {@code ability} at a full charge from a clear cooldown; the span it wrote. The skill is stopped at once. */
    private int span(final ServerLevel level, final Ability ability) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - 60);
        SpearSkills.clear(a.getUUID());
        stand(a, SX + 20.5, SZ + 20.5);
        final SpearReady ready = stackA.get(WakingComponents.TITAN_SPEAR_READY.get());
        return ready == null ? -1 : ready.spans(ability);
    }

    // ---- 7. life steal -------------------------------------------------------------------------------------------------------------

    /** Hits made by a case at tick {@code n} of its hitting (from 0); true when it has made its last. */
    private interface Hits {
        boolean at(ServerLevel level, int n) throws Exception;
    }

    /**
     * One life-steal case: {@code prep} once, then {@code delay} ticks, then {@code hits} every tick until done; after the last hit the
     * heal has {@code BATCH + DELAY + 2} ticks to land. {@code heal} is what A must have gained (the case knows the health its hits took),
     * {@code souls} the number of SOUL effects, {@code soul} a test on them; {@code mid} runs once a tick after the first batch went out.
     */
    private record Case(String name, Consumer<ServerLevel> prep, int delay, Hits hits, DoubleSupplier heal, int souls, Predicate<List<SpearFx>> soul,
                        Consumer<ServerLevel> mid, Consumer<ServerLevel> after) {
    }

    private List<Case> cases;
    private int caseIndex;
    private int caseStart;
    private int hitStart;
    private int hitsDone;
    private float health0;
    private float lostSum;
    private boolean earlyHeal;
    private boolean midRan;
    /** The tick the case's first SOUL went out and the tick A's health first rose (-1: not yet). */
    private int soulTick;
    private int healTick;
    private final List<LivingEntity> victims = new ArrayList<>();

    private boolean lifeSteal(final ServerLevel level) throws Exception {
        if (cases == null) {
            cases = buildCases();
            caseIndex = 0;
            caseStart = -1;
        }
        if (caseIndex >= cases.size()) return true;
        final Case c = cases.get(caseIndex);
        if (caseStart < 0) {
            clearScrap();
            victims.clear();
            SpearSkills.clear(a.getUUID());
            SpearLifeSteal.clearAll();
            WakingNet.sentForTest.clear();
            a.setHealth(1.0F);
            health0 = a.getHealth();
            lostSum = 0F;
            earlyHeal = false;
            midRan = false;
            soulTick = -1;
            healTick = -1;
            hitStart = -1;
            hitsDone = -1;
            c.prep().accept(level);
            caseStart = tick;
            return false;
        }
        if (hitStart < 0) {
            if (tick - caseStart < c.delay()) return false;
            hitStart = tick;
        }
        final int n = tick - hitStart;
        if (soulTick < 0 && count(SpearFx.SOUL) > 0) soulTick = tick;
        if (healTick < 0 && a.getHealth() > health0 + EPS) healTick = tick;
        if (hitsDone < 0) {
            if (c.hits().at(level, n)) hitsDone = tick;
            return false;
        }
        final int after = tick - hitsDone;
        if (!midRan && after == SpearLifeSteal.BATCH + 1) {
            midRan = true;
            if (c.mid() != null) c.mid().accept(level);
        }
        // a heal must not land before the souls have flown: BATCH ticks to the send, DELAY ticks of flight
        if (n < SpearLifeSteal.BATCH + SpearLifeSteal.DELAY && a.getHealth() > health0 + EPS) earlyHeal = true;
        if (after < SpearLifeSteal.BATCH + SpearLifeSteal.DELAY + 2) return false;
        final float got = a.getHealth() - health0;
        final double want = c.heal().getAsDouble();
        final List<SpearFx> souls = new ArrayList<>();
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.SOUL) souls.add(f);
        // one SOUL that heals: the heal lands exactly DELAY ticks after it went out (the souls' flight)
        final boolean timed = c.souls() != 1 || want <= EPS || healTick - soulTick == SpearLifeSteal.DELAY;
        // every case's blows really took health, so a case that heals nothing cannot pass on a blow that missed
        check("7 " + c.name(), Math.abs(got - want) <= EPS && souls.size() == c.souls() && (c.soul() == null || c.soul().test(souls)) && !earlyHeal
                        && SpearLifeSteal.pendingForTest() == 0 && timed && lostSum > EPS,
                "healed " + got + " (want " + want + ", the hits took " + lostSum + "), souls " + souls.size() + " " + describe(souls) + ", early " + earlyHeal
                        + ", pending " + SpearLifeSteal.pendingForTest() + ", SOUL at " + soulTick + ", heal at " + healTick);
        if (c.after() != null) c.after().accept(level);
        caseIndex++;
        caseStart = -1;
        return caseIndex >= cases.size();
    }

    private List<Case> buildCases() {
        final List<Case> out = new ArrayList<>();
        final Consumer<ServerLevel> heartCast = l -> SpearSkills.noteCast(a, 3);
        // one Shard hit: a tenth of 14 at send + 12, one SOUL from the victim to A, no kill
        out.add(new Case("one Shard hit with the Heart heals a tenth of what it took (1.4), 12 ticks after its one SOUL, and not before",
                heartCast, 0, (l, n) -> {
                    hitOne(l, newZombie(l, 0, 40), shard(l), 14F);
                    return true;
                }, () -> lostSum * 0.1, 1, s -> s.get(0).entityId() == a.getId() && Arrays.equals(s.get(0).ids(), ids(0)) && Arrays.equals(s.get(0).ticks(), new int[]{0})
                        && near(lostSum, 14.0), null, null));
        // ten hits within 40 ticks, no cap: all of it
        out.add(new Case("ten hits of 14 within 40 ticks with no cap heal 14", heartCast, 0, tenHits(), () -> 14.0, 10, null, null, null));
        // the same with a cap of 6
        out.add(new Case("ten hits of 14 within 40 ticks under spearLifeStealCap 6 heal 6", l -> {
            setConfig("SPEAR_LIFE_STEAL_CAP", 6.0);
            SpearSkills.noteCast(a, 3);
        }, 0, tenHits(), () -> 6.0, 5, null, null, l -> setConfig("SPEAR_LIFE_STEAL_CAP", 0.0)));
        // five victims in one tick: one SOUL with all five
        out.add(new Case("five victims in one tick heal 7 in one SOUL that draws all five", heartCast, 0, (l, n) -> {
            for (int i = 0; i < 5; i++) hitOne(l, newZombie(l, i, 40), shard(l), 14F);
            return true;
        }, () -> 7.0, 1, s -> Arrays.equals(s.get(0).ids(), ids(0, 1, 2, 3, 4)), null, null));
        // seven victims in one tick: five drawn, every one heals
        out.add(new Case("seven victims in one tick heal 9.8 (7 x 1.4) in one SOUL that draws five", heartCast, 0, (l, n) -> {
            for (int i = 0; i < 7; i++) hitOne(l, newZombie(l, i, 40), shard(l), 14F);
            return true;
        }, () -> 9.8, 1, s -> s.get(0).ids().length == SpearLifeSteal.DRAWN && Arrays.equals(s.get(0).ids(), ids(0, 1, 2, 3, 4)), null, null));
        // a kill: the blow took the 5 the zombie had, and the soul is flagged
        out.add(new Case("a killing blow heals a tenth of what the victim had (0.5) and flags the kill", heartCast, 0, (l, n) -> {
            final Zombie z = newZombie(l, 0, 40);
            z.setHealth(5F);
            hitOne(l, z, shard(l), 14F);
            return true;
        }, () -> 0.5, 1, s -> Arrays.equals(s.get(0).ticks(), new int[]{1}) && near(lostSum, 5.0), null, null));
        // melee with the Heart spear in the main hand, with no cast noted
        out.add(new Case("a melee blow with the bound Heart spear in the main hand heals (1.4)", l -> {
        }, 0, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), l.damageSources().playerAttack(a), 14F);
            return true;
        }, () -> lostSum * 0.1, 1, null, null, null));
        // a thrown spear with the Heart: its direct hit and its burst heal, the wild burst does not
        out.add(new Case("a thrown Heart spear's direct hit and burst heal (2 x 1.4), the wild burst does not", l -> {
        }, 0, (l, n) -> {
            final ThrownTitanSpear spear = new ThrownTitanSpear(l, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
            spear.carryRelics(3);
            try {
                hitOne(l, newZombie(l, 0, 40), l.damageSources().trident(spear, a), 14F);
                hitOne(l, newZombie(l, 1, 40), SpearDamage.of(l, SpearDamage.VOID_RIFT, spear, a), 14F);
                final Zombie wild = newZombie(l, 2, 40);
                reset(wild);
                wild.hurt(SpearDamage.of(l, SpearDamage.VOID_RIFT_WILD, spear, a), 14F);
            } finally {
                spear.setStack(ItemStack.EMPTY);
                spear.discard();
            }
            return true;
        }, () -> lostSum * 0.1, 1, s -> Arrays.equals(s.get(0).ids(), ids(0, 1)) && near(lostSum, 28.0), null, null));
        // without the Heart (the copy carries only the Void Sigil): the melee with the spear in hand, a thrown spear's hit and its burst heal nothing
        out.add(new Case("without the Heart a melee blow and a thrown spear's hit and burst heal nothing", l -> {
            TitanSpearLedger.get(l.getServer()).setRelics(c1, TitanSpearLedger.RELIC_VOID);
            TitanSpears.refreshState(stackA, l.getServer());
        }, 0, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), l.damageSources().playerAttack(a), 14F);
            final ThrownTitanSpear spear = new ThrownTitanSpear(l, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
            spear.carryRelics(TitanSpearLedger.RELIC_VOID);
            try {
                hitOne(l, newZombie(l, 1, 40), l.damageSources().trident(spear, a), 14F);
                hitOne(l, newZombie(l, 2, 40), SpearDamage.of(l, SpearDamage.VOID_RIFT, spear, a), 14F);
            } finally {
                spear.setStack(ItemStack.EMPTY);
                spear.discard();
            }
            return true;
        }, () -> 0.0, 0, null, null, l -> {
            TitanSpearLedger.get(l.getServer()).setRelics(c1, 3);
            TitanSpears.refreshState(stackA, l.getServer());
        }));
        // and the blows that must heal nothing
        out.add(new Case("a Void-only cast heals nothing", l -> SpearSkills.noteCast(a, TitanSpearLedger.RELIC_VOID), 0, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), shard(l), 14F);
            return true;
        }, () -> 0.0, 0, null, null, null));
        out.add(new Case("a spared target (a villager) heals nothing", heartCast, 0, (l, n) -> {
            final Villager v = EntityType.VILLAGER.create(l);
            v.moveTo(SX - 6.5, FLOOR + 1, SZ + 10.5, 0F, 0F);
            v.setNoAi(true);
            v.setPersistenceRequired();
            l.addFreshEntity(v);
            scrap.add(v);
            hitOne(l, v, shard(l), 5F);
            return true;
        }, () -> 0.0, 0, null, null, null));
        out.add(new Case("with spearRelics off a Heart cast heals nothing", l -> {
            setConfig("SPEAR_RELICS", false);
            SpearSkills.noteCast(a, 3);
        }, 0, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), shard(l), 14F);
            return true;
        }, () -> 0.0, 0, null, null, l -> setConfig("SPEAR_RELICS", true)));
        out.add(new Case("a cast note older than 60 ticks with nothing running heals nothing", heartCast, SpearSkills.RELIC_MEMORY + 1, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), shard(l), 14F);
            return true;
        }, () -> 0.0, 0, null, null, null));
        out.add(new Case("a holder gone from the server when the souls land is not healed (the SOUL went out while he was there)", heartCast, 0, (l, n) -> {
            hitOne(l, newZombie(l, 0, 40), shard(l), 14F);
            return true;
        }, () -> 0.0, 1, null, l -> TitanSpears.playersForTest.remove(a.getUUID()), l -> TitanSpears.playersForTest.put(a.getUUID(), a)));
        return out;
    }

    /** Ten hits of 14 on one zombie, one every 4 ticks (the last at tick 36 of 40). */
    private Hits tenHits() {
        return (l, n) -> {
            if (n == 0) newZombie(l, 0, 200);
            if (n % 4 != 0) return false;
            hitOne(l, victims.get(0), shard(l), 14F);
            return n >= 36;
        };
    }

    private DamageSource shard(final ServerLevel level) {
        return SpearSkills.source(level, SpearDamage.VOID_SHARD, a);
    }

    /** A zombie that stays put (no AI, no armour) behind A, the {@code i}-th of a row; a victim of this case. */
    private Zombie newZombie(final ServerLevel level, final int i, final double maxHealth) {
        final Zombie z = EntityType.ZOMBIE.create(level);
        z.moveTo(SX - 6.5 - 2 * i, FLOOR + 1, SZ + 14.5, 0F, 0F);
        z.setPersistenceRequired();
        z.setNoAi(true);
        z.getAttribute(Attributes.ARMOR).setBaseValue(0);
        z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        z.setHealth((float) maxHealth);
        level.addFreshEntity(z);
        scrap.add(z);
        victims.add(z);
        return z;
    }

    /** One blow; what it took from the target is added to the case's sum. */
    private void hitOne(final ServerLevel level, final LivingEntity target, final DamageSource src, final float amount) {
        reset(target);
        final float before = target.getHealth() + target.getAbsorptionAmount();
        target.hurt(src, amount);
        lostSum += before - (Math.max(0F, target.getHealth()) + target.getAbsorptionAmount());
    }

    /** The entity ids of this case's victims {@code which}, in that order. */
    private int[] ids(final int... which) {
        final int[] out = new int[which.length];
        for (int i = 0; i < which.length; i++) out[i] = victims.get(which[i]).getId();
        return out;
    }

    private static String describe(final List<SpearFx> souls) {
        final StringBuilder b = new StringBuilder("[");
        for (SpearFx f : souls) b.append(Arrays.toString(f.ids())).append('/').append(Arrays.toString(f.ticks())).append(' ');
        return b.append(']').toString();
    }

    private void reset(final LivingEntity e) {
        e.invulnerableTime = 0;
        SpearSkills.setLastHurt(e, 0F);
    }


    // ---- 9. R3e: the overcharge ------------------------------------------------------------------------------------------------------

    /** Full charge (60) and spearOverchargeTicks (20): the hold at which the Void Sigil's stronger version comes. */
    private static final int OVER_HELD = 80;
    private SpearSigils savedSigils;
    private int savedRelics;

    private boolean overSetup(final ServerLevel level) {
        final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
        savedSigils = c1.sigils();
        savedRelics = c1.relics();
        ledger.setSigils(c1, SpearSigils.NONE);                                  // no element rides on these casts
        check("9 setup: the Void Sigil is the only relic, no sigil is socketed, the defaults hold (full 60 ticks, over 20, x1.5)",
                WakingConfig.spearFullChargeTicks() == 60 && WakingConfig.spearOverchargeTicks() == 20 && near(WakingConfig.spearOverchargeCooldownScale(), 1.5) && WakingConfig.spearRelics()
                        && c1.sigils().equals(SpearSigils.NONE), "sigils " + c1.sigils());
        bind(level, true);
        return true;
    }

    private boolean overTeardown(final ServerLevel level) {
        final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
        ledger.setRelics(c1, savedRelics);
        ledger.setSigils(c1, savedSigils);
        clearScrap();
        cancelIds.clear();
        SpearSkills.clearAll();
        stackA = TitanSpears.makeStack(level.getServer(), c1);
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stand(a, SX + 0.5, SZ + 2.5);
        check("9 the relics and the sigils are put back as they were (relics 3)", c1.relics() == 3 && c1.sigils().equals(savedSigils), "relics " + c1.relics());
        return true;
    }

    /** The Void Sigil bound alone ({@code over}) or no relic: the ledger is what the release reads. */
    private void bind(final ServerLevel level, final boolean over) {
        TitanSpearLedger.get(level.getServer()).setRelics(c1, over ? TitanSpearLedger.RELIC_VOID : 0);
    }

    /** Releases A's spear with {@code ability} at {@code OVER_HELD} ticks from a clear cooldown; the skill it starts keeps running. */
    private void fire(final ServerLevel level, final Ability ability) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - OVER_HELD);
    }

    private int spanOn(final ItemStack stack, final Ability ability) {
        final SpearReady ready = stack.get(WakingComponents.TITAN_SPEAR_READY.get());
        return ready == null ? -1 : ready.spans(ability);
    }

    /** What the cooldown of {@code ability} should be: the plain one, or x1.5 when overcharged (no Heart, no element, no miss here). */
    private static int wantSpan(final Ability ability, final boolean over) {
        return SpearCooldowns.total(ability, 0, over, false, false);
    }

    private static final Field GOALS, TARGETS;

    static {
        try {
            GOALS = net.minecraft.world.entity.Mob.class.getDeclaredField("goalSelector");
            TARGETS = net.minecraft.world.entity.Mob.class.getDeclaredField("targetSelector");
            GOALS.setAccessible(true);
            TARGETS.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    /**
     * A mob that stays where it stands of its own accord (no goals, no targets: a NoAI mob would not move under a pull either), with the health
     * given, on the platform at ({@code x}, {@code z}).
     */
    private <T extends net.minecraft.world.entity.Mob> T still(final ServerLevel level, final EntityType<T> type, final double x, final double z, final double hp) {
        final T m = type.create(level);
        m.moveTo(x, FLOOR + 1, z, 0F, 0F);
        m.setPersistenceRequired();
        try {
            ((net.minecraft.world.entity.ai.goal.GoalSelector) GOALS.get(m)).removeAllGoals(g -> true);
            ((net.minecraft.world.entity.ai.goal.GoalSelector) TARGETS.get(m)).removeAllGoals(g -> true);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        m.setHealth((float) hp);
        if (type == EntityType.ZOMBIE) m.getAttribute(Attributes.ARMOR).setBaseValue(0);
        level.addFreshEntity(m);
        scrap.add(m);
        return m;
    }

    private static boolean hurt(final LivingEntity e) {
        return e.getHealth() < e.getMaxHealth() - 1.0E-4F;
    }

    private static double lost(final LivingEntity e) {
        return e.getMaxHealth() - e.getHealth();
    }

    private SpearFx firstOf(final byte kind) {
        return first(kind);
    }

    private int overBits(final byte kind) {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind && SpearFx.isOver(f.seed())) k++;
        return k;
    }

    /** A thrown spear of A's in the strip round the platform, or null. */
    private ThrownTitanSpear thrownSpear(final ServerLevel level) {
        final List<ThrownTitanSpear> found = level.getEntitiesOfClass(ThrownTitanSpear.class,
                new net.minecraft.world.phys.AABB(SX - 60, level.getMinBuildHeight(), SZ - 40, SX + 60, level.getMaxBuildHeight(), SZ + 60), s -> s.getOwner() == a && !s.isRemoved());
        return found.isEmpty() ? null : found.get(0);
    }

    /** Puts the thrown spear away and a fresh stack of the ledger's copy into A's hand. */
    private void putAway(final ServerLevel level, final ThrownTitanSpear thrown) {
        if (thrown != null && !thrown.isRemoved()) {
            thrown.setStack(ItemStack.EMPTY);                                        // so the leave handler counts no loss
            SpearBinding.forgetFlight(thrown);
            thrown.discard();
        }
        stackA = TitanSpears.makeStack(level.getServer(), c1);
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
    }

    // 9a / 9g: the Rift Throw

    private ThrownTitanSpear thrown;
    private Zombie zPull, zIn, zOut;
    private Vec3 pullAt, centreAt;
    private double dIn;

    private boolean riftScene(final ServerLevel level, final boolean over) {
        final String tag = over ? "9a " : "9g ";
        final int burstAt = over ? 60 : 50;
        final double burstR = over ? 8.0 : 5.0, pullR = over ? 10.0 : 7.0;
        switch (ph) {
            case 0 -> {
                bind(level, over);
                clearScrap();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, SX + 0.5, SZ + 28.5);
                a.setXRot(90F);                                                      // straight down: the rift opens under A, on the platform
                fire(level, Ability.RIFT);
                thrown = thrownSpear(level);
                check(tag + "a Rift held to full + 20" + (over ? " with the Void Sigil" : " without it") + " is thrown with DATA_OVER " + over + ", and its rift is " + (over ? 60 : 50) + " ticks",
                        thrown != null && thrown.over() == over && thrown.riftTicks() == burstAt && ThrownTitanSpear.riftTicks(thrown.over()) == burstAt,
                        "thrown " + thrown + (thrown == null ? "" : ", over " + thrown.over()));
                final int span = thrown == null ? -2 : spanOn(thrown.getStack(), Ability.RIFT);
                final int plain = wantSpan(Ability.RIFT, false);
                check(tag + "its cooldown is " + (over ? "x1.5 (" + Math.round(plain * 1.5) + ")" : "the plain " + plain),
                        span == wantSpan(Ability.RIFT, over) && (over ? span == Math.round(plain * 1.5) : span == plain), "span " + span + ", plain " + plain);
                check(tag + "the thrown spear saves 'Over' " + over + " and loads it back",
                        thrown != null && thrown.saveWithoutId(new CompoundTag()).getBoolean("Over") == over && reloadOver(level, thrown) == over, "");
                ph = 1;
            }
            case 1 -> {
                if (thrown == null || thrown.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (thrown.state() != ThrownTitanSpear.State.RIFT) {
                    if (tick - stepStart > 100) throw new IllegalStateException("no rift: state " + thrown.state());
                    return false;
                }
                centreAt = thrown.centre();
                // the burst's own distance is read at the burst; the one to pull is at 9.5 from the box, beyond the normal pull's 7
                zPull = still(level, EntityType.ZOMBIE, centreAt.x + 9.5 + 0.3, centreAt.z, 100);
                zPull.setDeltaMovement(Vec3.ZERO);
                pullAt = zPull.position();
                ph = 2;
            }
            case 2 -> {
                if (thrown.isRemoved()) throw new IllegalStateException("the spear vanished in its rift");
                if (thrown.riftTick() < burstAt - 1) return false;
                final double moved = pullAt.distanceTo(zPull.position());
                check(tag + "the zombie at 9.5 from the rift was " + (over ? "drawn in (the pull reaches 10)" : "not moved (the pull reaches 7)"),
                        over ? moved > 1.0 : moved < 0.05, "moved " + round(moved));
                // the burst's reach: one inside, one just outside, placed the tick before it
                zIn = still(level, EntityType.ZOMBIE, centreAt.x, centreAt.z - (burstR - 0.3) - 0.3, 100);
                zOut = still(level, EntityType.ZOMBIE, centreAt.x, centreAt.z + (burstR + 0.7) + 0.3, 100);
                for (Zombie z : List.of(zIn, zOut)) z.setDeltaMovement(Vec3.ZERO);
                ph = 3;
            }
            case 3 -> {
                if (thrown.riftTick() <= burstAt) return false;
                ThrownTitanSpear.BurstHit in = null, out = null;
                for (ThrownTitanSpear.BurstHit h : thrown.burstLog()) {
                    if (h.id().equals(zIn.getUUID())) in = h;
                    if (h.id().equals(zOut.getUUID())) out = h;
                }
                final float want = in == null ? -1F : (float) RiftMath.burstDamage(in.distance(), over ? 18.0 : 14.0, burstR);
                check(tag + "the burst reaches " + (int) burstR + ": the zombie 0.3 inside it took " + (over ? "18" : "14") + " scaled by its distance and was pushed, the one 0.7 outside took nothing",
                        in != null && in.pushed() && Math.abs(in.damage() - want) < 1.0E-3F && hurt(zIn) && out == null && !hurt(zOut),
                        "in " + in + " (want " + want + "), out " + out + ", health " + zIn.getHealth() + " / " + zOut.getHealth());
                putAway(level, thrown);
                thrown = null;
                clearScrap();
                a.setXRot(0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean reloadOver(final ServerLevel level, final ThrownTitanSpear from) {
        final ThrownTitanSpear again = me.lovkar.wakingworld.WakingWorld.TITAN_SPEAR.get().create(level);
        again.load(from.saveWithoutId(new CompoundTag()));
        final boolean over = again.over();
        again.setStack(ItemStack.EMPTY);
        again.discard();
        return over;
    }

    // 9b / 9h: the Void Dash

    private Dash.Run dashRun;
    private Zombie dzA, dzB;
    private SnowGolem dpCancelled, dpControl;
    private Vec3 dA0, dB0, dpC0, dpK0;
    private double dBHealthAt39, dpCancelHealth;
    private boolean dashSnapSeen;

    private boolean dashScene(final ServerLevel level, final boolean over) {
        final String tag = over ? "9b " : "9h ";
        final double sx = SX - 20.5, sz = SZ + 10.5;
        final int n = tick - stepStart;
        switch (ph) {
            case 0 -> {
                bind(level, over);
                clearScrap();
                cancelIds.clear();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, sx, sz);
                dzA = still(level, EntityType.ZOMBIE, sx, sz + 5.0 + 0.3, 100);               // 5 from the start point (box distance), in the rift's reach (6), off the path
                dzB = still(level, EntityType.ZOMBIE, sx, sz + 2.0 + 0.3, 100);               // 2 from it: inside the snap's 2.5
                dpCancelled = still(level, EntityType.SNOW_GOLEM, sx - 3.0, sz, 100);               // an animal whose damage a protection cancels
                dpControl = still(level, EntityType.SNOW_GOLEM, sx - 3.5, sz - 1.5, 100);           // an animal nobody protects
                cancelIds.add(dpCancelled.getId());
                fire(level, Ability.DASH);
                dashRun = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                final Dash.Plan plan = dashRun == null ? null : dashRun.plan();
                final SpearFx dashFx = firstOf(SpearFx.DASH);
                check(tag + "a Dash held to full + 20" + (over ? " with the Void Sigil" : " without it") + " plans 40 blocks; the run is " + (over ? "the overcharged one" : "the normal one")
                                + " and its DASH fx " + (over ? "carries" : "does not carry") + " bit 57",
                        plan != null && Math.abs(plan.length() - 40.0) < 1.0E-9 && dashRun.overcharged() == over && dashFx != null && SpearFx.isOver(dashFx.seed()) == over
                                && (dashFx.seed() >>> 57 & 1L) == (over ? 1L : 0L), "plan " + plan + ", fx " + dashFx);
                final int span = spanOn(stackA, Ability.DASH);
                check(tag + "its cooldown is " + wantSpan(Ability.DASH, over) + (over ? " (x1.5 of " + wantSpan(Ability.DASH, false) + ")" : ""),
                        span == wantSpan(Ability.DASH, over) && (!over || span == Math.round(wantSpan(Ability.DASH, false) * 1.5)), "span " + span);
                dA0 = dzA.position();
                dB0 = dzB.position();
                dpC0 = dpCancelled.position();
                dpK0 = dpControl.position();
                dashSnapSeen = false;
                dBHealthAt39 = -1;
                ph = 1;
            }
            case 1 -> {
                if (n == 3) {
                    dA0 = dzA.position();
                    dB0 = dzB.position();
                    dpC0 = dpCancelled.position();
                    dpK0 = dpControl.position();
                }
                // the snap (tick 20) is what a normal dash does to a zombie within 2.5 of the start: 4
                if (n == 24) dashSnapSeen = hurt(dzB);
                if (n == 39) {
                    final double movedA = dA0.distanceTo(dzA.position());
                    final double golemsMoved = dpC0.distanceTo(dpCancelled.position()) + dpK0.distanceTo(dpControl.position());
                    dBHealthAt39 = lost(dzB);
                    check(tag + "by tick 39 the zombie at 5 from the start " + (over ? "was pulled towards it" : "was not moved") + ", and the snap at tick 20 "
                                    + (over ? "never came (the zombie inside 2.5 took nothing)" : "came (the zombie inside 2.5 took its 4)"),
                            over ? movedA > 1.5 && !dashSnapSeen && dBHealthAt39 < 1.0E-4 : movedA < 0.05 && dashSnapSeen && Math.abs(dBHealthAt39 - 4.0) < 1.0E-3,
                            "moved " + round(movedA) + ", inside-2.5 zombie lost " + round(dBHealthAt39) + ", hurt at tick 24: " + dashSnapSeen);
                    check(tag + "no animal was pulled before a hurt: the protected golem and the free one both stand where they were", golemsMoved < 0.05, "moved " + round(golemsMoved));
                }
                if (n >= 46) {
                    if (over) {
                        final double aLost = lost(dzA), bLost = lost(dzB);
                        check(tag + "at tick 40 the rift burst: both zombies took between 6 and 12 (12 at the centre, 6 at the edge of 4.5), each was pushed outward",
                                aLost >= 6.0 - 1.0E-3 && aLost <= 12.0 + 1.0E-3 && bLost >= 6.0 - 1.0E-3 && bLost <= 12.0 + 1.0E-3,
                                "A lost " + round(aLost) + ", B lost " + round(bLost));
                        dpCancelHealth = lost(dpCancelled);
                        check(tag + "the golem whose damage a protection cancels was not hurt and not moved by the burst; the free golem was hurt and thrown outward (only a hurt that landed moves)",
                                dpCancelHealth < 1.0E-4 && dpC0.distanceTo(dpCancelled.position()) < 0.05 && hurt(dpControl) && dpK0.distanceTo(dpControl.position()) > 0.3,
                                "protected lost " + round(dpCancelHealth) + " moved " + round(dpC0.distanceTo(dpCancelled.position())) + ", free lost " + round(lost(dpControl))
                                        + " moved " + round(dpK0.distanceTo(dpControl.position())) + ", roles " + SpearTargets.roleOf(dpCancelled, a) + "/" + SpearTargets.roleOf(dpControl, a)
                                        + ", alive " + dpCancelled.isAlive() + "/" + dpControl.isAlive() + " removal " + dpCancelled.getRemovalReason() + "/" + dpControl.getRemovalReason() + ", hitsAll " + WakingConfig.spearHitsAllMobs());
                    } else {
                        check(tag + "a normal dash's far zombie was never hurt and nothing burst at 40", lost(dzA) < 1.0E-4 && !hurt(dpControl), "A lost " + round(lost(dzA)));
                    }
                    cancelIds.clear();
                    SpearSkills.clearAll();
                    clearScrap();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    private static double round(final double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }

    // 9c / 9i: the Void Chain, 9d its protection

    private Chain.Run chainRun;
    private final List<Zombie> extras = new ArrayList<>();
    private Zombie chainPrimary, chainFar;
    private final List<Vec3> extraAt = new ArrayList<>();
    private Vec3 primaryAt;

    private boolean chainScene(final ServerLevel level, final boolean over, final boolean heavy) {
        final String tag = !over ? "9i " : heavy ? "9c2 " : "9c ";
        final double hx = SX - 10.5, hz = SZ + 10.5, px = SX + 5.5;
        switch (ph) {
            case 0 -> {
                bind(level, over);
                clearScrap();
                extras.clear();
                extraAt.clear();
                cancelIds.clear();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, hx, hz);
                chainPrimary = still(level, EntityType.ZOMBIE, px, hz, heavy ? 100 : 50);      // over 60 health the chain reels instead of pulling
                // within 4 of the hook (on the primary's near face): the four nearest are taken, the two farther are not; one is 5+ away
                final double[][] at = {{0, 1.5}, {0, -2.0}, {-1.0, 2.5}, {-1.0, -2.5}, {1.5, 3.0}, {1.5, -3.0}, {0, 5.5}};
                for (double[] d : at) {
                    final Zombie z = still(level, EntityType.ZOMBIE, px + d[0], hz + d[1], 100);
                    extras.add(z);
                    extraAt.add(z.position());
                }
                chainFar = extras.get(6);
                primaryAt = chainPrimary.position();
                fire(level, Ability.CHAIN);
                chainRun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                final Chain.Plan plan = chainRun == null ? null : chainRun.plan();
                check(tag + "a Chain held to full + 20" + (over ? " with the Void Sigil" : " without it") + " finds the primary zombie as a " + (heavy ? "REEL" : "PULL") + "; its CHAIN_THROW " + (over ? "carries" : "does not carry") + " bit 57",
                        plan != null && plan.state() == (heavy ? Chain.State.REEL : Chain.State.PULL) && plan.targetId() == chainPrimary.getId() && firstOf(SpearFx.CHAIN_THROW) != null
                                && SpearFx.isOver(firstOf(SpearFx.CHAIN_THROW).seed()) == over, "plan " + plan);
                final int span = spanOn(stackA, Ability.CHAIN);
                check(tag + "its cooldown is " + wantSpan(Ability.CHAIN, over), span == wantSpan(Ability.CHAIN, over), "span " + span);
                ph = 1;
            }
            case 1 -> {
                if (tick - stepStart < (heavy ? 50 : 30)) return false;                   // the hook at tick 4; a pull is over by about 14, a reel by 40
                boolean allPulled = true, farHurt = false;
                double reelStart = 0.0, reelEnd = 0.0;
                final Vec3 hook = chainRun.plan().hook();
                final StringBuilder hurtMask = new StringBuilder();
                final List<Integer> pulledIds = new ArrayList<>();
                for (int i = 0; i < extras.size(); i++) {
                    final Zombie z = extras.get(i);
                    hurtMask.append(hurt(z) ? '1' : '0');
                    // pulled to the holder (x falls by more than 2), or to the hook point of a reel (each ends nearer to it than it began, the four on the whole by a fifth)
                    if (i < 4) {
                        final double d0 = Math.hypot(extraAt.get(i).x - hook.x, extraAt.get(i).z - hook.z), d1 = Math.hypot(z.getX() - hook.x, z.getZ() - hook.z);
                        reelStart += d0;
                        reelEnd += d1;
                        if (!(heavy ? d1 < d0 + 0.05 : extraAt.get(i).x - z.getX() > 2.0)) allPulled = false;
                    }
                    if (i < 4 && hurt(z)) pulledIds.add(z.getId());
                }
                farHurt = hurt(extras.get(4)) || hurt(extras.get(5)) || hurt(chainFar);
                final SpearFx group = firstOf(SpearFx.CHAIN_GROUP);
                final boolean ids = group != null && group.ids().length == 4 && group.ticks().length == 1 && group.ticks()[0] == chainRun.plan().hookTick()
                        && SpearFx.isOver(group.seed()) && java.util.stream.IntStream.of(group.ids()).boxed().toList().containsAll(pulledIds) && pulledIds.size() == 4;
                if (heavy && reelEnd > reelStart * 0.8) allPulled = false;
                if (over) {
                    check(tag + "the primary and the 4 nearest of the 6 zombies within 4 blocks of the hook are hurt and pulled to the " + (heavy ? "hook (a reel: the holder arrives in the group)" : "holder") + "; the 2 farther ones and the one at 5 are untouched",
                            hurt(chainPrimary) && hurtMask.substring(0, 4).equals("1111") && !farHurt && allPulled && chainRun.groupHurt() == 4 && chainRun.groupMoved() == 4,
                            "hurt " + hurtMask + ", at " + positions() + ", hook " + round(hook.x) + "," + round(hook.z) + ", pulled all four " + allPulled + " (distance to the hook " + round(reelStart) + " -> " + round(reelEnd) + "), group hurt " + chainRun.groupHurt() + " moved " + chainRun.groupMoved());
                    check(tag + "CHAIN_GROUP names exactly those four, with ticks {hookTick} and bit 57; the CHAIN_END after it carries bit 57 too",
                            ids && SpearFx.isOver(firstOf(SpearFx.CHAIN_END).seed()), "group " + group);
                    check(tag + "the group's extras took the chain's own 4 (VOID_CHAIN), none more", extras.stream().limit(4).allMatch(z -> Math.abs(lost(z) - 4.0) < 1.0E-3), hurtMask.toString());
                } else {
                    check(tag + "without the Void Sigil only the primary is hurt, none of the six extras is touched or moved, and no CHAIN_GROUP is sent",
                            hurt(chainPrimary) && hurtMask.indexOf("1") < 0 && group == null && chainRun.groupHurt() == 0 && chainRun.groupMoved() == 0
                                    && extras.stream().allMatch(z -> extraAt.get(extras.indexOf(z)).distanceTo(z.position()) < 0.05), "hurt " + hurtMask);
                }
                clearScrap();
                SpearSkills.clearAll();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    /** 9c3: the chain's own hit kills the primary; the hook landed, so the group is still hurt and brought to the holder on the pull's timeline. */
    private boolean chainKilled(final ServerLevel level) {
        final double hx = SX - 10.5, hz = SZ + 10.5, px = SX + 5.5;
        switch (ph) {
            case 0 -> {
                bind(level, true);
                clearScrap();
                extras.clear();
                extraAt.clear();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, hx, hz);
                chainPrimary = still(level, EntityType.ZOMBIE, px, hz, 2);                 // the chain's 4 kills it
                for (double dz : new double[] {1.5, -2.0}) {
                    final Zombie z = still(level, EntityType.ZOMBIE, px, hz + dz, 100);
                    extras.add(z);
                    extraAt.add(z.position());
                }
                fire(level, Ability.CHAIN);
                chainRun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                check("9c3 an overcharged Chain finds a 2-health primary as a PULL", chainRun != null && chainRun.plan().state() == Chain.State.PULL
                        && chainRun.plan().targetId() == chainPrimary.getId(), "plan " + (chainRun == null ? null : chainRun.plan()));
                ph = 1;
            }
            case 1 -> {
                if (tick - stepStart < 30) return false;
                final boolean pulled = extras.get(0).getX() < extraAt.get(0).x - 2.0 && extras.get(1).getX() < extraAt.get(1).x - 2.0;
                final SpearFx group = firstOf(SpearFx.CHAIN_GROUP);
                check("9c3 the hit killed the primary, and the two zombies within 4 of the hook were still hurt (4 each), pulled to the holder and named in CHAIN_GROUP; the chain was let go after",
                        !chainPrimary.isAlive() && extras.stream().allMatch(z -> Math.abs(lost(z) - 4.0) < 1.0E-3) && pulled && chainRun.groupMoved() == 2
                                && group != null && group.ids().length == 2 && chainRun.endedAt() > chainRun.plan().hookTick() && firstOf(SpearFx.CHAIN_END) != null,
                        "primary alive " + chainPrimary.isAlive() + ", at " + positions() + ", group moved " + chainRun.groupMoved() + ", ended " + chainRun.endedAt() + ", group " + group);
                clearScrap();
                SpearSkills.clearAll();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private String positions() {
        final StringBuilder b = new StringBuilder();
        for (Zombie z : extras) b.append('(').append(round(z.getX())).append(',').append(round(z.getY())).append(',').append(round(z.getZ())).append(')');
        return b.toString();
    }

    private SnowGolem golemFree, golemCancelled;
    private Vec3 golemFreeAt, golemCancelledAt;

    private boolean chainProtection(final ServerLevel level) {
        final double hx = SX - 10.5, hz = SZ + 10.5, px = SX + 5.5;
        switch (ph) {
            case 0 -> {
                bind(level, true);
                clearScrap();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, hx, hz);
                chainPrimary = still(level, EntityType.ZOMBIE, px, hz, 50);                 // 60 health or less: a pull, not a reel
                golemCancelled = still(level, EntityType.SNOW_GOLEM, px - 1.0, hz + 2.0, 100);        // within 4 of the hook, its damage cancelled by a protection
                golemFree = still(level, EntityType.SNOW_GOLEM, px - 1.0, hz - 2.0, 100);
                cancelIds.add(golemCancelled.getId());
                golemCancelledAt = golemCancelled.position();
                golemFreeAt = golemFree.position();
                fire(level, Ability.CHAIN);
                chainRun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                ph = 1;
            }
            case 1 -> {
                if (tick - stepStart < 30) return false;
                final SpearFx group = firstOf(SpearFx.CHAIN_GROUP);
                final boolean named = group != null && java.util.stream.IntStream.of(group.ids()).anyMatch(i -> i == golemFree.getId());
                check("9d a golem within 4 of the hook whose damage a protection cancels is neither hurt nor moved by the chain group and is not named in CHAIN_GROUP; a golem next to it nobody protects is hurt, pulled and named",
                        !hurt(golemCancelled) && golemCancelledAt.distanceTo(golemCancelled.position()) < 0.05
                                && (group == null || java.util.stream.IntStream.of(group.ids()).noneMatch(i -> i == golemCancelled.getId()))
                                && hurt(golemFree) && golemFreeAt.x - golemFree.getX() > 2.0 && named && chainRun.groupHurt() == 1,
                        "protected lost " + round(lost(golemCancelled)) + " moved " + round(golemCancelledAt.distanceTo(golemCancelled.position())) + ", free lost " + round(lost(golemFree))
                                + " moved " + round(golemFreeAt.distanceTo(golemFree.position())) + " (x " + round(golemFreeAt.x - golemFree.getX()) + "), named " + named + ", group hurt " + chainRun.groupHurt() + ", group " + group);
                cancelIds.clear();
                clearScrap();
                SpearSkills.clearAll();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // 9e / 9j: the Shard Volley

    private Volley.Run volleyRun;
    private Zombie behind;

    private boolean volleyScene(final ServerLevel level, final boolean over) {
        final String tag = over ? "9e " : "9j ";
        switch (ph) {
            case 0 -> {
                bind(level, over);
                clearScrap();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, SX + 0.5, SZ + 10.5);                                       // looking east
                behind = still(level, EntityType.ZOMBIE, SX - 9.5, SZ + 10.5, 400);        // 10 blocks behind him
                fire(level, Ability.VOLLEY);
                volleyRun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                final int span = spanOn(stackA, Ability.VOLLEY);
                check(tag + "a Volley held to full + 20" + (over ? " with the Void Sigil" : " without it") + " fires 4 volleys; its cooldown is " + wantSpan(Ability.VOLLEY, over),
                        volleyRun != null && volleyRun.volleys() == 4 && span == wantSpan(Ability.VOLLEY, over), "volleys " + (volleyRun == null ? -1 : volleyRun.volleys()) + ", span " + span);
                ph = 1;
            }
            case 1 -> {
                if (tick - stepStart < 90) return false;                               // 4 volleys 12 ticks apart (the last at 36) and the flight of a shard at 3.2 a tick
                final int fx = count(SpearFx.VOLLEY);
                check(tag + "all 4 VOLLEY fx " + (over ? "carry" : "do not carry") + " bit 57", fx == 4 && overBits(SpearFx.VOLLEY) == (over ? 4 : 0), "fx " + fx + ", over " + overBits(SpearFx.VOLLEY));
                check(tag + "the zombie 10 blocks behind the holder " + (over ? "is hit (a ring: no cone)" : "is not (the cone is 60 degrees)"),
                        over ? hurt(behind) && volleyRun.landed() > 0 : !hurt(behind) && volleyRun.landed() == 0, "lost " + round(lost(behind)) + ", landed " + volleyRun.landed());
                clearScrap();
                SpearSkills.clearAll();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // 9f / 9k: the Sky Slam

    private Slam.Run slamRun;
    private Zombie szNear, szMid, szOut;
    private double dNear, dMid, dOut;

    private boolean slamScene(final ServerLevel level, final boolean over) {
        final String tag = over ? "9f " : "9k ";
        switch (ph) {
            case 0 -> {
                bind(level, over);
                clearScrap();
                SpearSkills.clearAll();
                WakingNet.sentForTest.clear();
                stand(a, SX + 0.5, SZ + 10.5);
                // 5.5 east, 8.5 west and 9.5 south of the holder, measured to the nearest face of each box
                szNear = still(level, EntityType.ZOMBIE, SX + 0.5 + 5.5 + 0.3, SZ + 10.5, 100);
                szMid = still(level, EntityType.ZOMBIE, SX + 0.5 - 8.5 - 0.3, SZ + 10.5, 100);
                szOut = still(level, EntityType.ZOMBIE, SX + 0.5, SZ + 10.5 + 9.5 + 0.3, 100);
                dNear = SpearMotion.distanceToBox(szNear.getBoundingBox(), a.position());
                dMid = SpearMotion.distanceToBox(szMid.getBoundingBox(), a.position());
                dOut = SpearMotion.distanceToBox(szOut.getBoundingBox(), a.position());
                fire(level, Ability.SLAM);
                slamRun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                final int span = spanOn(stackA, Ability.SLAM);
                check(tag + "a Slam held to full + 20" + (over ? " with the Void Sigil" : " without it") + " starts; its cooldown is " + wantSpan(Ability.SLAM, over) + " and its SLAM_START " + (over ? "carries" : "does not carry") + " bit 57",
                        slamRun != null && span == wantSpan(Ability.SLAM, over) && firstOf(SpearFx.SLAM_START) != null && SpearFx.isOver(firstOf(SpearFx.SLAM_START).seed()) == over,
                        "span " + span);
                ph = 1;
            }
            case 1 -> {
                if (!slamRun.impacted() && tick - stepStart < 80) return false;
                final SpearFx impact = firstOf(SpearFx.SLAM_IMPACT);
                final double radius = SpearMotion.slamRadius(false, over);
                check(tag + "the impact has radius " + (int) radius + " (b.x), bit 57 " + (over ? "set" : "clear") + ", and the water flag reads land",
                        impact != null && Math.abs(impact.b().x - radius) < 1.0E-9 && SpearFx.isOver(impact.seed()) == over && !SpearMotion.slamWater(impact.b().x, SpearFx.isOver(impact.seed())),
                        "impact " + impact);
                final double wantNear = SpearMotion.slamDamage(dNear, 0, over), wantMid = SpearMotion.slamDamage(dMid, 0, over);
                check(tag + "the zombie at 5.5 took " + round(wantNear) + (over ? " (slamDamageOver)" : " (the normal curve)") + "; the one at 8.5 " + (over ? "took " + round(wantMid) + " (slamDamageOver)" : "took nothing (radius 6)")
                                + "; the one at 9.5 took nothing (outside both)",
                        Math.abs(lost(szNear) - wantNear) < 1.0E-3 && (over ? Math.abs(lost(szMid) - wantMid) < 1.0E-3 : !hurt(szMid)) && !hurt(szOut),
                        "near " + round(lost(szNear)) + " (want " + round(wantNear) + ", d " + round(dNear) + "), mid " + round(lost(szMid)) + " (want " + (over ? round(wantMid) : 0)
                                + ", d " + round(dMid) + "), out " + round(lost(szOut)) + " (d " + round(dOut) + ")");
                clearScrap();
                SpearSkills.clearAll();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 8. the end ----------------------------------------------------------------------------------------------------------------

    private boolean theEnd(final ServerLevel level) {
        SigilSessions.clearAll();
        SpearSkills.clearAll();
        SpearLifeSteal.clearAll();
        clearScrap();
        check("8 end: nothing left running, no session, no heal on its way, the relics still 3",
                SpearSkills.count() == 0 && SigilSessions.sessionCount() == 0 && SpearLifeSteal.pendingForTest() == 0 && c1.relics() == 3, "");
        return true;
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------------

    private TitanSpearLedger reload(final ServerLevel level) {
        final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
        final var regs = level.registryAccess();
        return TitanSpearLedger.load(ledger.save(new CompoundTag(), regs), regs);
    }

    private ItemStack held(final FakePlayer p, final TitanSpearLedger.Copy copy) {
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(WakingItems.TITAN_SPEAR.get())) inv.setItem(i, ItemStack.EMPTY);
        final ItemStack stack = TitanSpears.makeStack(p.server, copy);
        inv.setItem(3, stack);
        inv.selected = 3;
        return stack;
    }

    private void give(final FakePlayer p, final Item relic, final int count) {
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(relic)) inv.setItem(i, ItemStack.EMPTY);
        if (count > 0) inv.setItem(relic == WakingItems.VOID_SIGIL.get() ? 20 : 21, new ItemStack(relic, count));
    }

    private int itemCount(final FakePlayer p, final Item relic) {
        int k = 0;
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(relic)) k += inv.getItem(i).getCount();
        return k;
    }

    private List<String> inventory(final FakePlayer p) {
        final List<String> out = new ArrayList<>();
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            final ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) out.add(i + ":" + s.getItem() + "x" + s.getCount() + ":" + s.getComponents().hashCode());
        }
        return out;
    }

    private WakingNet.SigilStateSent lastState() {
        for (int i = WakingNet.stateSentForTest.size() - 1; i >= 0; i--) if (WakingNet.stateSentForTest.get(i).to().equals(a.getUUID())) return WakingNet.stateSentForTest.get(i);
        return null;
    }

    private int count(final byte kind) {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind) k++;
        return k;
    }

    private SpearFx first(final byte kind) {
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind) return f;
        return null;
    }

    private void stand(final FakePlayer p, final double x, final double z) {
        p.moveTo(x, FLOOR + 1, z, -90F, 0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.setOnGround(true);
        p.setShiftKeyDown(false);
        p.getAbilities().flying = false;
    }

    private BlockState altarState() {
        return WakingRitual.SIGIL_ALTAR.get().defaultBlockState().setValue(SigilAltarBlock.FACING, Direction.NORTH);
    }

    /** Sets a private static config value (a ModConfigSpec value) by name, as an operator editing the file would. */
    private void setConfig(final String name, final Object value) {
        try {
            final Field f = WakingConfig.class.getDeclaredField(name);
            f.setAccessible(true);
            final Object v = f.get(null);
            v.getClass().getMethod("set", Object.class).invoke(v, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(name, e);
        }
    }

    private void clearScrap() {
        for (Entity en : scrap) en.discard();
        scrap.clear();
    }

    private static boolean near(final double got, final double want) {
        return Math.abs(got - want) <= EPS;
    }

    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearrelics:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 30; x <= SX + 46; x++) {
            for (int z = SZ - 12; z <= SZ + 40; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private void finish(final ServerLevel level) {
        SpearSkills.clearAll();
        SigilSessions.clearAll();
        SpearLifeSteal.clearAll();
        TitanSpears.playersForTest.clear();
        WakingNet.sentForTest = null;
        WakingNet.stateSentForTest = null;
        LOG.info(TAG + "RESULT spearrelics: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
