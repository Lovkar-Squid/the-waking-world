package me.lovkar.wwspearsigils;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.Waker;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.ritual.SigilAltars;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.Element;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.sigil.ElementStatuses;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable;
import me.lovkar.wakingworld.titanspear.sigil.SigilRite;
import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import me.lovkar.wakingworld.titanspear.skill.Chain;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import me.lovkar.wakingworld.titanspear.skill.Slam;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Headless check for the sigils, chunk W10 (docs/PLAN-SPEAR-SIGILS.md sections 2-7 and 8), on the dedicated rig. FakePlayers neither move nor
 * tick, so the sessions and the ritual run from the server tick and read the player's position fresh every tick, and this asserts sends
 * ({@code WakingNet.sentForTest}), the inventory, the ledger and saved NBT; the look and the feel are checked in the game. The steps:
 * <ol start="0">
 *   <li>setup;</li>
 *   <li>the component reads NONE when missing, the ledger and its mirror, a reload, a snapshot, remint and reissue, an op lowering the level;</li>
 *   <li>the gate: every refusal leaves the inventory as it was;</li>
 *   <li>the altar sessions: who may open, the reach, a busy altar, a second altar, walking away, logout, a block over the altar;</li>
 *   <li>fifteen ways a ritual breaks at t40 or t79: exactly one SOCKET_ABORT, the sigil kept, the ledger as it was;</li>
 *   <li>a full ritual: one sigil taken at the commit tick and not before, the bit set, mirrored, reloaded, two effects sent, the altar's NBT empty;</li>
 *   <li>the assignments: 2+2+2, a third refused, a bump swap, a move, crafted values, no session, wrong hands, a level lowered;</li>
 *   <li>the riders of every element on every ability: the numbers, the caps, one hurt, armour, immunity, bosses and the Titan, statuses.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearsigils")
public class SpearSigilsProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearsigils");
    private static final String TAG = "[spearsigils] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 2600;
    private static final Element ST = Element.STONE, EA = Element.EARTH, SA = Element.SAND, IC = Element.ICE, SE = Element.SEA, GR = Element.GROVE;

    private interface Step {
        boolean run(ServerLevel level) throws Exception;
    }

    private record Dmg(int entity, float amount, String type, long tick) {
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private int tick;
    private int stepIndex;
    private int stepStart;
    private int ph;
    private int failures;

    private FakePlayer a, b, c, d;
    private TitanSpearLedger.Copy c1, c2, c3, c4;
    private ItemStack stackA, stackB, stackD;
    private final BlockPos altar1 = new BlockPos(SX, FLOOR + 1, SZ);
    private final BlockPos altar2 = new BlockPos(SX + 8, FLOOR + 1, SZ);
    private final List<Entity> scrap = new ArrayList<>();
    private final List<Dmg> dmg = new ArrayList<>();
    private TitanSpearItem item;
    private PlayerTeam team;

    // scenario state of the breaks and the flows
    private int scn;
    private Map<String, Object> ledgerBefore;
    private int iceBefore;
    private int startFx, abortFx;
    private long t0;

    public SpearSigilsProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("1 component, ledger, mirror", this::ledgerStep);
        add("2 the gate", this::gate);
        add("3 altar sessions", this::altarSessions);
        add("4 breaks mid-rite", this::breaks);
        add("5 a full rite", this::fullRite);
        add("6 assignments", this::assignments);
        add("7a riders at the hooks", this::riderHooks);
        add("7b statuses over time", this::statusesOverTime);
        add("7c bosses and the Titan", this::bosses);
        add("7d a Rift with Stone", this::riftStone);
        add("7e a Dash with Stone and a Wither", this::dashFlow);
        add("7f a Volley with Earth and Ice", this::volleyFlow);
        add("7g a Chain with Earth", this::chainFlow);
        add("7h a Slam with Sea and Earth", this::slamFlow);
        add("8 the end", this::theEnd);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onDamagePost);
    }

    private void add(final String name, final Step step) {
        names.add(name);
        steps.add(step);
    }

    private void onDamagePost(final LivingDamageEvent.Post e) {
        dmg.add(new Dmg(e.getEntity().getId(), e.getNewDamage(), e.getSource().typeHolder().unwrapKey().map(k -> k.location().getPath()).orElse("?"), tick));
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
                check("step '" + names.get(stepIndex) + "' finishes", false, "abandoned after " + STEP_LIMIT + " ticks in phase " + ph + ", scenario " + scn);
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
            LOG.info(TAG + "RESULT spearsigils: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    private int n() {
        return tick - stepStart;
    }

    private long now(final ServerLevel level) {
        return TitanSpears.now(level.getServer());
    }

    private static String round(final double v) {
        return String.format(java.util.Locale.ROOT, "%.3f", v);
    }

    private static String vec(final Vec3 v) {
        return round(v.x) + "," + round(v.y) + "," + round(v.z);
    }

    // ---- setup ---------------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        level.setDayTime(18000);
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        server.setPvpAllowed(true);
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE + 3; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE + 2; cz++) level.setChunkForced(cx, cz, true);
        }
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "SigA");
        b = fake(level, "SigB");
        c = fake(level, "SigC");
        d = fake(level, "SigD");
        for (FakePlayer p : List.of(a, b, c, d)) TitanSpears.playersForTest.put(p.getUUID(), p);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "SigA", 5, 0, 0, 0);
        c2 = ledger.claim(true, b.getUUID(), "SigB", 5, 0, 0, 0);
        c3 = ledger.claim(true, UUID.nameUUIDFromBytes("wwspearsigils:ghost".getBytes(StandardCharsets.UTF_8)), "Ghost", 5, 0, 0, 0);
        c4 = ledger.claim(true, d.getUUID(), "SigD", 5, 0, 0, 0);
        for (TitanSpearLedger.Copy cp : List.of(c1, c2, c3, c4)) TitanSpears.setLevel(server, true, cp.n(), 4);
        // a claimed copy is PENDING until it is delivered: three of them are, as a return (no ceremony), so they are working copies
        for (TitanSpearLedger.Copy cp : List.of(c1, c2, c4)) ledger.setPending(cp, TitanSpearLedger.PendingKind.RETURN, now(level));
        TitanSpears.deliver(server, a);
        TitanSpears.deliver(server, b);
        TitanSpears.deliver(server, d);
        platform(level);
        level.setBlock(altar1, altarState(), 3);
        level.setBlock(altar2, altarState(), 3);
        stackA = held(a, c1);
        stackB = held(b, c2);
        stackD = held(d, c4);
        WakingNet.sentForTest = new ArrayList<>();
        WakingNet.stateSentForTest = new ArrayList<>();
        SigilSessions.clearAll();
        ElementHooks.clearAll();
        ElementStatuses.clearAll();
        check("setup: a dedicated server, four limited copies at Awakening IV, two altars, the sigil config at its defaults",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && c4.unlocked() == 0b11111 && WakingConfig.sigilsEnabled() && WakingConfig.sigilAltarReach() == 6
                        && WakingConfig.sigilCalmTicks() == 100 && WakingConfig.sigilRiteMaxMove() == 1.5 && WakingConfig.spearDualCooldownSeconds() == 2
                        && level.getBlockEntity(altar1) instanceof SigilAltarBlockEntity && level.getBlockEntity(altar2) instanceof SigilAltarBlockEntity,
                "masks " + c1.unlocked() + " " + c4.unlocked());
        return true;
    }

    // ---- 1. component, ledger, mirror ------------------------------------------------------------------------------------

    private boolean ledgerStep(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        final ItemStack plain = new ItemStack(WakingItems.TITAN_SPEAR.get());
        check("1 a missing component reads NONE (a spear from before the sigils needs no migration), and a fresh copy carries none",
                plain.get(WakingComponents.TITAN_SPEAR_SIGILS.get()) == null && plain.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), SpearSigils.NONE).equals(SpearSigils.NONE)
                        && stackA.get(WakingComponents.TITAN_SPEAR_SIGILS.get()) == null && c1.sigils().equals(SpearSigils.NONE) && c1.sigLog().isEmpty(),
                "stack " + stackA.get(WakingComponents.TITAN_SPEAR_SIGILS.get()) + ", copy " + c1.sigils());
        TitanSpears.socketSigil(server, c3, SE, null);
        check("1 socketSigil sets the bit and logs the binding (element, time) - the only writer of a socket",
                c3.sigSocketed() == SE.bit() && c3.sigLog().size() == 1 && c3.sigLog().get(0).element() == SE.ordinal() && c3.sigAssign() == 0, "bit " + c3.sigSocketed() + ", log " + c3.sigLog());
        final SpearSigils assigned = c3.sigils().assign(SE.ordinal(), 4, -1, c3.unlocked()).value();
        TitanSpears.setSigils(server, c3, assigned);
        final var regs = level.registryAccess();
        final TitanSpearLedger reloaded = TitanSpearLedger.load(ledger.save(new CompoundTag(), regs), regs);
        final TitanSpearLedger.Copy back = reloaded.copy(true, c3.n());
        check("1 a ledger save and load brings every field back, the sigil fields too (SigMask, SigAssign, SigLog)",
                back != null && back.fields().equals(c3.fields()) && back.sigils().equals(assigned) && back.sigLog().equals(c3.sigLog()), back == null ? "no copy" : back.sigils() + " vs " + assigned);
        final ItemStack s3 = TitanSpears.makeStack(server, c3);
        final CompoundTag snap = TitanSpears.snapshotOf(s3, regs);
        check("1 makeStack mirrors the ledger into the component; the snapshot never holds it",
                assigned.equals(s3.get(WakingComponents.TITAN_SPEAR_SIGILS.get())) && snap != null && !snap.toString().contains("titan_spear_sigils"), String.valueOf(s3.get(WakingComponents.TITAN_SPEAR_SIGILS.get())));
        final SpearSigils moved = assigned.assign(SE.ordinal(), 0, -1, c3.unlocked()).value();
        TitanSpears.setSigils(server, c3, moved);
        TitanSpears.refreshState(s3, server);
        check("1 refreshState brings a changed ledger into the mirror", moved.equals(s3.get(WakingComponents.TITAN_SPEAR_SIGILS.get())), String.valueOf(s3.get(WakingComponents.TITAN_SPEAR_SIGILS.get())));
        final ItemStack unmarked = new ItemStack(WakingItems.TITAN_SPEAR.get());
        TitanSpears.refreshState(unmarked, server);
        check("1 a stack with no copy behind it gets no mirror", unmarked.get(WakingComponents.TITAN_SPEAR_SIGILS.get()) == null, String.valueOf(unmarked.get(WakingComponents.TITAN_SPEAR_SIGILS.get())));
        final SpearSigils kept = c3.sigils();
        TitanSpears.remint(server, c3, null);
        final boolean afterRemint = c3.sigils().equals(kept) && kept.equals(TitanSpears.makeStack(server, c3).get(WakingComponents.TITAN_SPEAR_SIGILS.get()));
        TitanSpears.reissue(server, true, c3.n(), null);
        check("1 remint and reissue keep the sigils (a new stack is made from the ledger with them)", afterRemint && c3.sigils().equals(kept), c3.sigils() + " vs " + kept);
        TitanSpears.socketSigil(server, c3, ST, null);
        TitanSpears.setSigils(server, c3, c3.sigils().assign(ST.ordinal(), 3, -1, c3.unlocked()).value().assign(SE.ordinal(), 4, -1, c3.unlocked()).value());
        final boolean high = c3.sigils().abilityOf(ST.ordinal()) == 3 && c3.sigils().abilityOf(SE.ordinal()) == 4;
        TitanSpears.setLevel(server, true, c3.n(), 2);
        final SpearSigils low = c3.sigils();
        TitanSpears.setLevel(server, true, c3.n(), 4);
        check("1 an operator's level lowered to II drops the assignments on the Chain and the Slam, keeps both sockets; raised again they do not come back",
                high && low.abilityOf(ST.ordinal()) == -1 && low.abilityOf(SE.ordinal()) == -1 && low.has(ST) && low.has(SE) && c3.sigils().equals(low), low + " then " + c3.sigils());
        return true;
    }

    // ---- 2. the gate ------------------------------------------------------------------------------------------------------

    private boolean gate(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        SigilSessions.clearAll();
        stand(d, SX + 8.5, SZ + 2.5);
        stackD = held(d, c4);
        giveSigils(d, IC, 2);
        final List<String> inv = inventory(d);
        check("2 SigilBegin with element -1 or 6 is dropped as a bad value, and so is a crafted SigilAssign (element 6, ability 5, bump 7)",
                SigilSessions.BAD.equals(SigilSessions.begin(d, -1)) && SigilSessions.BAD.equals(SigilSessions.begin(d, 6)) && SigilSessions.BAD.equals(SigilSessions.assign(d, 6, 5, 7))
                        && SigilSessions.BAD.equals(SigilSessions.assign(d, 0, 9, -1)) && SigilSessions.BAD.equals(SigilSessions.assign(d, 0, 0, 6)) && inv.equals(inventory(d)), "");
        expectRefused("2 Begin with a working spear but no session", () -> SigilSessions.begin(d, IC.ordinal()), "altar_gone", inv);
        expectRefused("2 an assign with no altar session", () -> SigilSessions.assign(d, 3, 0, -1), "altar_gone", inv);
        ledger.setPending(c4, TitanSpearLedger.PendingKind.RETURN, now(level) + 100000);
        expectRefused("2 an open on a PENDING copy", () -> SigilSessions.open(d, level, altar2), "unbound", inv);
        expectRefused("2 Begin on a PENDING copy", () -> SigilSessions.begin(d, IC.ordinal()), "unbound", inv);
        ledger.setPending(c4, TitanSpearLedger.PendingKind.RETURN, now(level));
        TitanSpears.deliver(server, d);                                          // back to DELIVERED, with a new token
        stackD = held(d, c4);
        giveSigils(d, IC, 2);
        ledger.markLost(c4, BlockPos.ZERO, "minecraft:overworld", now(level));
        final List<String> inv2 = inventory(d);
        expectRefused("2 Begin on a LOST copy", () -> SigilSessions.begin(d, IC.ordinal()), "unbound", inv2);
        expectRefused("2 an open on a LOST copy", () -> SigilSessions.open(d, level, altar2), "unbound", inv2);
        ledger.markSeen(c4, d.getUUID(), "SigD", now(level));
        final ItemStack mainBefore = d.getMainHandItem();
        d.getInventory().setItem(3, new ItemStack(WakingItems.TITAN_SPEAR.get()));
        final List<String> inv3 = inventory(d);
        expectRefused("2 an unmarked spear (a creative stack)", () -> SigilSessions.open(d, level, altar2), "hollow", inv3);
        final ItemStack ghost = new ItemStack(WakingItems.TITAN_SPEAR.get());
        ghost.set(WakingComponents.TITAN_SPEAR_MARK.get(), new SpearMark(99, 5, true, d.getUUID(), "SigD", 7L));
        d.getInventory().setItem(3, ghost);
        final List<String> inv4 = inventory(d);
        expectRefused("2 a marked spear of a number the ledger never issued", () -> SigilSessions.begin(d, IC.ordinal()), "hollow", inv4);
        d.getInventory().setItem(3, mainBefore);
        ledger.setHolder(c4, a.getUUID(), "SigA");
        final List<String> inv5 = inventory(d);
        expectRefused("2 Begin from a copy whose ledger holder is not the one in hand", () -> SigilSessions.begin(d, IC.ordinal()), "foreign", inv5);
        ledger.setHolder(c4, d.getUUID(), "SigD");
        stackD.set(WakingComponents.TITAN_SPEAR_READY.get(), new SpearReady(List.of(0L, 0L, 0L, 0L, 0L), now(level) + 8));
        final List<String> inv6 = inventory(d);
        expectRefused("2 a spear busy with the global lock", () -> SigilSessions.open(d, level, altar2), "busy", inv6);
        stackD.remove(WakingComponents.TITAN_SPEAR_READY.get());
        setConfig("SIGILS_ENABLED", false);
        final List<String> inv7 = inventory(d);
        expectRefused("2 with sigilsEnabled off", () -> SigilSessions.open(d, level, altar2), "disabled", inv7);
        setConfig("SIGILS_ENABLED", true);
        SigilSessions.forgetRequestsForTest();
        SigilAltars.lastLineForTest = null;
        final String first = SigilSessions.open(d, level, altar2);
        final String second = SigilSessions.open(d, level, altar2);
        check("2 a second request of the same kind within 4 ticks is dropped (no line); the first opened", first == null && SigilSessions.BAD.equals(second) && SigilSessions.sessionCount() == 1,
                first + " / " + second + " / " + SigilSessions.sessionCount());
        SigilSessions.clearAll();
        ((SigilAltarBlockEntity) level.getBlockEntity(altar2)).showOccupant(null);
        return true;
    }

    private void expectRefused(final String what, final java.util.function.Supplier<String> call, final String key, final List<String> inventoryBefore) {
        SigilSessions.forgetRequestsForTest();
        SigilAltars.lastLineForTest = null;
        final String got = call.get();
        final boolean same = inventoryBefore.equals(inventory(d));
        check(what + " is refused (" + key + "), tells the player, and leaves the inventory as it was", key.equals(got)
                && ("chat.wakingworld.titan_spear.sigil." + key).equals(SigilAltars.lastLineForTest) && same, "got " + got + ", line " + SigilAltars.lastLineForTest + ", inventory same " + same);
    }

    // ---- 3. altar sessions ---------------------------------------------------------------------------------------------------

    private boolean altarSessions(final ServerLevel level) {
        final SigilAltarBlockEntity be1 = (SigilAltarBlockEntity) level.getBlockEntity(altar1), be2 = (SigilAltarBlockEntity) level.getBlockEntity(altar2);
        switch (ph) {
            case 0 -> {
                SigilSessions.clearAll();
                be1.showOccupant(null);
                be2.showOccupant(null);
                stackA = held(a, c1);
                stackB = held(b, c2);
                giveSigils(a, IC, 5);
                stand(a, SX + 0.5, SZ + 2.5);
                SigilSessions.forgetRequestsForTest();
                WakingNet.stateSentForTest.clear();
                final String r = SigilSessions.open(a, level, altar1);
                final WakingNet.SigilStateSent last = lastState(a);
                check("3 the holder's click opens a session, shows him at the altar and sends the screen OPEN",
                        r == null && SigilSessions.sessionOf(a.getUUID()) != null && a.getUUID().equals(be1.getOccupant()) && last != null && last.state().mode() == WakingNet.SIGIL_OPEN
                                && last.state().altar().equals(altar1) && SigilSessions.hasSession(level, altar1, a.getUUID()), r + " " + last);
                b.getInventory().setItem(3, stackA.copy());                      // a non-holder: B with a copy of A's spear in hand
                stand(b, SX + 8.5, SZ + 2.5);
                SigilSessions.forgetRequestsForTest();
                final List<String> invB = inventory(b);
                final String foreign = SigilSessions.open(b, level, altar2);
                check("3 a non-holder's click is refused (foreign): no session, no occupant, his inventory as it was", "foreign".equals(foreign) && SigilSessions.sessionOf(b.getUUID()) == null
                        && be2.getOccupant() == null && invB.equals(inventory(b)), String.valueOf(foreign));
                b.getInventory().setItem(3, stackB);
                stand(b, SX + 8.5, SZ + 6.5);
                SigilSessions.forgetRequestsForTest();
                final String far = SigilSessions.open(b, level, altar2);
                check("3 a click from 6 blocks is refused (too_far)", "too_far".equals(far) && SigilSessions.sessionOf(b.getUUID()) == null && be2.getOccupant() == null, String.valueOf(far));
                SigilSessions.reachForTest = 3.0;
                stand(b, SX + 8.5, SZ + 4.5);
                SigilSessions.forgetRequestsForTest();
                final String r4 = SigilSessions.open(b, level, altar2);
                stand(b, SX + 8.5, SZ + 3.0);
                SigilSessions.forgetRequestsForTest();
                final String r25 = SigilSessions.open(b, level, altar2);
                check("3 with sigilAltarReach 3 a click from 4 blocks is refused and one from 2.5 opens", "too_far".equals(r4) && r25 == null && SigilSessions.sessionOf(b.getUUID()) != null
                        && b.getUUID().equals(be2.getOccupant()), r4 + " / " + r25);
                SigilSessions.reachForTest = null;
                SigilSessions.cancel(b);
                check("3 the screen closed (SigilCancel) ends B's session and clears the occupant", SigilSessions.sessionOf(b.getUUID()) == null && be2.getOccupant() == null, String.valueOf(be2.getOccupant()));
                stand(b, SX + 0.5, SZ + 2.5);
                final SigilSessions.Session mine = SigilSessions.sessionOf(a.getUUID());
                final List<String> invA = inventory(a), invB2 = inventory(b);
                SigilSessions.forgetRequestsForTest();
                SigilAltars.lastLineForTest = null;
                final String busy = SigilSessions.open(b, level, altar1);
                check("3 a second holder at an occupied altar gets altar_busy: both inventories and the first session unchanged",
                        "altar_busy".equals(busy) && "chat.wakingworld.titan_spear.sigil.altar_busy".equals(SigilAltars.lastLineForTest) && SigilSessions.sessionOf(a.getUUID()) == mine
                                && a.getUUID().equals(be1.getOccupant()) && SigilSessions.sessionOf(b.getUUID()) == null && invA.equals(inventory(a)) && invB2.equals(inventory(b)), String.valueOf(busy));
                SigilAltars.lastLineForTest = null;
                SigilAltars.use(level, altar1, b, ItemStack.EMPTY);
                final String busyLine = SigilAltars.lastLineForTest;
                SigilAltars.use(level, altar2, b, ItemStack.EMPTY);
                check("3 an empty hand on an occupied altar is told who kneels there; on a free one, to lay a spear", "block.wakingworld.sigil_altar.busy".equals(busyLine)
                        && "block.wakingworld.sigil_altar.idle".equals(SigilAltars.lastLineForTest), busyLine + " / " + SigilAltars.lastLineForTest);
                stand(a, SX + 4.5, SZ + 0.5);
                SigilSessions.forgetRequestsForTest();
                final String second = SigilSessions.open(a, level, altar2);
                final SigilSessions.Session s2 = SigilSessions.sessionOf(a.getUUID());
                check("3 opening at altar B closes the session at altar A and clears A's occupant",
                        second == null && s2 != null && s2.altar().equals(altar2) && be1.getOccupant() == null && a.getUUID().equals(be2.getOccupant())
                                && SigilSessions.occupantOf(level, altar1) == null && a.getUUID().equals(SigilSessions.occupantOf(level, altar2)), second + " " + be1.getOccupant());
                stand(a, SX + 8.5, SZ + 7.6);                                    // walks away: 7 blocks
                ph = 1;
            }
            case 1 -> {
                if (n() < 3) return false;
                check("3 a FakePlayer teleported 7 blocks away loses the session on the next server tick (state CLOSE sent, occupant cleared)",
                        SigilSessions.sessionOf(a.getUUID()) == null && be2.getOccupant() == null && lastState(a).state().mode() == WakingNet.SIGIL_CLOSE, "last " + lastState(a));
                stand(a, SX + 8.5, SZ + 2.5);
                SigilSessions.forgetRequestsForTest();
                final String r = SigilSessions.open(a, level, altar2);
                check("3 and he may open again when he is back", r == null && SigilSessions.sessionOf(a.getUUID()) != null, String.valueOf(r));
                // a Rift release whose stack is no longer the one in his hand throws nothing (takeForThrow refuses it): no use, so the session
                // goes on and he stays calm
                SigilSessions.forgetCalmForTest();
                final SigilSessions.Session kneeling = SigilSessions.sessionOf(a.getUUID());
                final ItemStack gone = stackA.copy();
                gone.remove(WakingComponents.TITAN_SPEAR_READY.get());
                gone.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.RIFT.index());
                item.releaseUsing(gone, level, a, TitanSpearItem.USE_DURATION - Ability.RIFT.minCharge() - 1);
                check("3 a Rift release whose stack has left the hand throws nothing, so it ends no session and costs no calm",
                        SigilSessions.sessionOf(a.getUUID()) == kneeling && SigilSessions.calmLeft(a) == 0 && a.getMainHandItem() == stackA && spearsOf(level).isEmpty(),
                        "session " + SigilSessions.sessionOf(a.getUUID()) + ", calm left " + SigilSessions.calmLeft(a) + ", spears " + spearsOf(level).size());
                TitanSpears.playersForTest.remove(a.getUUID());
                ph = 2;
            }
            case 2 -> {
                if (n() < 3) return false;
                TitanSpears.playersForTest.put(a.getUUID(), a);
                check("3 removing the FakePlayer from the seam (a logout) mid-session ends it and clears the occupant", SigilSessions.sessionOf(a.getUUID()) == null && be2.getOccupant() == null,
                        String.valueOf(be2.getOccupant()));
                stand(a, SX + 0.5, SZ + 2.5);
                SigilSessions.forgetRequestsForTest();
                SigilSessions.forgetCalmForTest();
                SigilSessions.open(a, level, altar1);
                level.setBlock(altar1.above(2), Blocks.STONE.defaultBlockState(), 3);
                SigilSessions.forgetRequestsForTest();
                final List<String> invA = inventory(a);
                WakingNet.stateSentForTest.clear();
                final String blocked = SigilSessions.begin(a, IC.ordinal());
                check("3 a solid block over the altar refuses Begin with altar_blocked; nothing starts, nothing is taken", "altar_blocked".equals(blocked) && SigilSessions.riteOf(a.getUUID()) == null
                        && invA.equals(inventory(a)), String.valueOf(blocked));
                check("3 ... and the refused Begin answers SigilState(open), so the faded screen comes back; the session goes on",
                        lastState(a) != null && lastState(a).state().mode() == WakingNet.SIGIL_OPEN && SigilSessions.sessionOf(a.getUUID()) != null, "last " + lastState(a));
                level.setBlock(altar1.above(2), Blocks.AIR.defaultBlockState(), 3);
                SigilSessions.cancel(a);
                SigilSessions.forgetRequestsForTest();
                SigilAltars.lastLineForTest = null;
                final String none = SigilSessions.assign(a, IC.ordinal(), 0, -1);
                check("3 SigilAssign with no altar session is refused (altar_gone)", "altar_gone".equals(none) && "chat.wakingworld.titan_spear.sigil.altar_gone".equals(SigilAltars.lastLineForTest), String.valueOf(none));
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4. breaks mid-rite ------------------------------------------------------------------------------------------------------

    /** One way a ritual breaks: when, what happens, and what must come of it. */
    private record Scn(String name, int age, int waitTicks, int aborts, boolean sessionEnds, boolean fullFields, int iceAfter, Consumer<ServerLevel> action,
                       java.util.function.Predicate<ServerLevel> extra) {
    }

    private List<Scn> scns;
    private long mark;
    private boolean twoBegins;

    private List<Scn> buildScns() {
        final List<Scn> out = new ArrayList<>();
        out.add(new Scn("4 the altar broken at t40", 40, 4, 1, true, true, -1, l -> l.destroyBlock(altar1, true), l -> {
            final List<ItemEntity> items = l.getEntitiesOfClass(ItemEntity.class, new AABB(altar1).inflate(3));
            final boolean one = items.size() == 1 && items.get(0).getItem().is(WakingRitual.SIGIL_ALTAR_ITEM.get()) && items.get(0).getItem().getCount() == 1;
            for (ItemEntity e : items) e.discard();
            return one;
        }));
        out.add(new Scn("4 SigilAltars.removed at t40", 40, 4, 1, true, true, -1, l -> SigilAltars.removed(l, altar1), l -> true));
        out.add(new Scn("4 onChunkUnloaded at t40", 40, 4, 1, true, true, -1, l -> ((SigilAltarBlockEntity) l.getBlockEntity(altar1)).onChunkUnloaded(), l -> true));
        out.add(new Scn("4 a removed block entity at t40", 40, 4, 1, true, true, -1, l -> l.removeBlockEntity(altar1), l -> true));
        out.add(new Scn("4 the altar removed at t79 (it never commits at t80)", 79, 8, 1, true, true, -1, l -> l.setBlock(altar1, Blocks.AIR.defaultBlockState(), 3), l -> fxCount(SpearFx.SOCKET_END) == 0));
        out.add(new Scn("4 the holder's death at t40", 40, 4, 1, true, true, -1, l -> SigilSessions.onDeath(new LivingDeathEvent(a, a.damageSources().generic())), l -> true));
        out.add(new Scn("4 a remint at t40", 40, 4, 1, true, false, -1, l -> {
            a.getInventory().setItem(3, ItemStack.EMPTY);
            TitanSpears.remint(l.getServer(), c1, stackA);
        }, l -> c1.sigils().equals(SpearSigils.NONE)));
        // the rite tick's own guards on the spear (sigil plan 5.5): it leaves the main hand, or the global lock falls on it
        out.add(new Scn("4 the spear leaving the main hand at t40", 40, 4, 1, true, true, -1, l -> a.getInventory().selected = 4, l -> true));
        out.add(new Scn("4 the global lock at t40 (the session goes on)", 40, 4, 1, false, true, -1,
                l -> stackA.set(WakingComponents.TITAN_SPEAR_READY.get(), new SpearReady(List.of(0L, 0L, 0L, 0L, 0L), now(l) + 8)), l -> true));
        out.add(new Scn("4 damage at t40", 40, 4, 1, true, true, -1, l -> SigilSessions.noteHurt(a), l -> SigilSessions.calmLeft(a) > 0));
        out.add(new Scn("4 an ability use at t40", 40, 4, 1, true, true, -1, l -> ElementHooks.resolve(a, a.getMainHandItem(), Ability.DASH), l -> SigilSessions.calmLeft(a) > 0));
        out.add(new Scn("4 moving 2 blocks at t40 (the session goes on)", 40, 4, 1, false, true, -1, l -> {
            a.moveTo(SX + 0.5, FLOOR + 1, SZ + 4.5, 0F, 0F);
            a.setOnGround(true);
        }, l -> lastState(a).state().mode() == WakingNet.SIGIL_OPEN));          // the faded screen comes back
        out.add(new Scn("4 leaving the ground at t40 (the session goes on)", 40, 4, 1, false, true, -1, l -> a.setOnGround(false), l -> true));
        out.add(new Scn("4 water at his feet at t40 (the session goes on)", 40, 4, 1, false, true, -1, l -> l.setBlock(new BlockPos(SX, FLOOR + 1, SZ + 2), Blocks.WATER.defaultBlockState(), 3), l -> true));
        out.add(new Scn("4 the sigil leaving the inventory at t40 (the session goes on)", 40, 4, 1, false, true, 0, l -> giveSigils(a, IC, 0), l -> true));
        out.add(new Scn("4 a server stop at t40 (the ritual is dropped, nothing is sent; the occupant heals itself)", 40, 35, 0, true, true, -1, l -> SigilSessions.onServerStopped(null), l ->
                ((SigilAltarBlockEntity) l.getBlockEntity(altar1)).getOccupant() == null));
        out.add(new Scn("4 two Begins in one tick, then damage at t10", 10, 4, 1, true, true, -1, l -> SigilSessions.noteHurt(a), l -> startFx == 1));
        return out;
    }

    private boolean breaks(final ServerLevel level) {
        if (scns == null) scns = buildScns();
        if (scn >= scns.size()) return true;
        final Scn s = scns.get(scn);
        switch (ph) {
            case 0 -> {
                SigilSessions.clearAll();
                level.setBlock(new BlockPos(SX, FLOOR + 1, SZ + 2), Blocks.AIR.defaultBlockState(), 3);
                ensureAltar(level);
                stackA = held(a, c1);
                giveSigils(a, IC, 5);
                stand(a, SX + 0.5, SZ + 2.5);
                WakingNet.sentForTest.clear();
                SigilSessions.forgetRequestsForTest();
                SigilSessions.forgetCalmForTest();
                final String open = SigilSessions.open(a, level, altar1);
                SigilSessions.forgetRequestsForTest();
                final String begin = SigilSessions.begin(a, IC.ordinal());
                String again = null;
                if (s.name().contains("two Begins")) again = SigilSessions.begin(a, IC.ordinal());
                startFx = fxCount(SpearFx.SOCKET_START);
                ledgerBefore = c1.fields();
                iceBefore = count(a, IC);
                check(s.name() + ": the ritual begins (one SOCKET_START)" + (again == null ? "" : ", and the second Begin of the same tick is refused (" + again + ")"),
                        open == null && begin == null && startFx == 1 && SigilSessions.riteOf(a.getUUID()) != null && (again != null || !s.name().contains("two Begins")), open + " / " + begin + " / " + again);
                ph = 1;
            }
            case 1 -> {
                final SigilRite.State r = SigilSessions.riteOf(a.getUUID());
                if (r == null) {
                    check(s.name() + ": the ritual runs to its break", false, "no ritual");
                    scn++;
                    ph = 0;
                    return false;
                }
                if (r.age() < s.age()) return false;
                check(s.name() + ": the sigil is still in the inventory when it breaks", count(a, IC) == iceBefore, "ice " + count(a, IC));
                s.action().accept(level);
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (tick - mark < s.waitTicks()) return false;
                final int aborts = fxCount(SpearFx.SOCKET_ABORT);
                final int ice = count(a, IC);
                final boolean ended = SigilSessions.sessionOf(a.getUUID()) == null;
                final boolean ledgerSame = s.fullFields() ? c1.fields().equals(ledgerBefore) : c1.sigils().equals(SpearSigils.NONE);
                final boolean riteGone = SigilSessions.riteOf(a.getUUID()) == null;
                final boolean extra = s.extra() == null || s.extra().test(level);
                check(s.name() + ": exactly " + s.aborts() + " SOCKET_ABORT, no SOCKET_END, the count and the ledger unchanged, the session " + (s.sessionEnds() ? "gone" : "still there") + ", the ritual dropped",
                        aborts == s.aborts() && fxCount(SpearFx.SOCKET_END) == 0 && ice == (s.iceAfter() < 0 ? iceBefore : s.iceAfter()) && ledgerSame && ended == s.sessionEnds() && riteGone && extra,
                        "aborts " + aborts + ", ice " + ice + "/" + iceBefore + ", ledger same " + ledgerSame + ", ended " + ended + ", rite gone " + riteGone + ", extra " + extra);
                scn++;
                ph = 0;
            }
            default -> {
            }
        }
        return false;
    }

    private void ensureAltar(final ServerLevel level) {
        if (!(level.getBlockState(altar1).getBlock() instanceof SigilAltarBlock) || !(level.getBlockEntity(altar1) instanceof SigilAltarBlockEntity)) {
            level.setBlock(altar1, Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(altar1, altarState(), 3);
        }
        ((SigilAltarBlockEntity) level.getBlockEntity(altar1)).showOccupant(null);
    }

    // ---- 5. a full rite --------------------------------------------------------------------------------------------------------

    private int commitAge = -1;

    private boolean fullRite(final ServerLevel level) {
        final SigilAltarBlockEntity be1 = (SigilAltarBlockEntity) level.getBlockEntity(altar1);
        switch (ph) {
            case 0 -> {
                SigilSessions.clearAll();
                ensureAltar(level);
                stackA = held(a, c1);
                giveSigils(a, IC, 5);
                stand(a, SX + 0.5, SZ + 2.5);
                WakingNet.sentForTest.clear();
                WakingNet.stateSentForTest.clear();
                SigilSessions.forgetRequestsForTest();
                SigilSessions.forgetCalmForTest();
                final String open = SigilSessions.open(a, level, altar1);
                SigilSessions.forgetRequestsForTest();
                final String begin = SigilSessions.begin(a, IC.ordinal());
                commitAge = -1;
                check("5 the holder at the altar begins the Ice ritual", open == null && begin == null && SigilSessions.riteOf(a.getUUID()) != null && fxCount(SpearFx.SOCKET_START) == 1, open + " / " + begin);
                final SpearFx start = firstFx(SpearFx.SOCKET_START);
                check("5 SOCKET_START: the altar's top centre, the element, the socketed mask, the length (100), the Ice tag in the seed",
                        start != null && start.a().equals(new Vec3(SX + 0.5, FLOOR + 2.0, SZ + 0.5)) && start.ids().length == 2 && start.ids()[0] == IC.ordinal() && start.ids()[1] == 0
                                && start.ticks().length == 1 && start.ticks()[0] == SigilRite.TICKS && SpearFx.elementsOf(start.seed()) == IC.bit() && start.entityId() == a.getId(), String.valueOf(start));
                ph = 1;
            }
            case 1 -> {
                final SigilRite.State r = SigilSessions.riteOf(a.getUUID());
                if (r != null) {
                    final int ice = count(a, IC);
                    final boolean committed = r.committed();
                    if (committed && commitAge < 0) commitAge = r.age();
                    if (!committed && ice != 5 || committed && ice != 4) check("5 the sigil is taken at the commit tick and not before (a rite that is " + (committed ? "committed" : "running") + " at age " + r.age() + ")", false, "ice " + ice);
                    return false;
                }
                final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
                final var regs = level.registryAccess();
                final TitanSpearLedger reloaded = TitanSpearLedger.load(ledger.save(new CompoundTag(), regs), regs);
                final TitanSpearLedger.Copy back = reloaded.copy(true, c1.n());
                check("5 the commit came at tick 80 (or the one after, by listener order)", commitAge == SigilRite.COMMIT || commitAge == SigilRite.COMMIT + 1, "committed seen at age " + commitAge);
                check("5 a full rite drops the count by 1, sets the Ice bit, mirrors it on the spear in hand, and it survives a ledger reload",
                        count(a, IC) == 4 && c1.sigSocketed() == IC.bit() && c1.sigAssign() == 0 && SpearSigils.NONE.socket(IC.ordinal()).equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_SIGILS.get()))
                                && back != null && back.sigSocketed() == IC.bit() && back.fields().equals(c1.fields()),
                        "count " + count(a, IC) + ", bits " + c1.sigSocketed() + ", mirror " + a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_SIGILS.get()));
                check("5 the binding is in the log (Ice, by A)", c1.sigLog().size() == 1 && c1.sigLog().get(0).element() == IC.ordinal() && a.getUUID().equals(c1.sigLog().get(0).holder()), String.valueOf(c1.sigLog()));
                final net.minecraft.advancements.AdvancementHolder sealed = level.getServer().getAdvancements()
                        .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("wakingworld", "titan_spear_sealed"));
                // a FakePlayer's advancements are NeoForge's no-op stand-in, so the award itself is a live check; here: the server has the
                // advancement, its one criterion is the key the commit awards, and it shows a toast and says nothing in chat
                check("5 the advancement titan_spear_sealed is loaded, with the one criterion 'sealed' the commit awards, a toast and no chat line",
                        sealed != null && sealed.value().criteria().size() == 1 && sealed.value().criteria().containsKey("sealed")
                                && sealed.value().display().map(dsp -> dsp.shouldShowToast() && !dsp.shouldAnnounceChat()).orElse(false),
                        String.valueOf(sealed == null ? null : sealed.value().criteria().keySet()));
                final List<SpearFx> sent = new ArrayList<>(WakingNet.sentForTest);
                check("5 sentForTest holds exactly 2 effects, SOCKET_START then SOCKET_END, both tagged Ice",
                        sent.size() == 2 && sent.get(0).kind() == SpearFx.SOCKET_START && sent.get(1).kind() == SpearFx.SOCKET_END && SpearFx.elementsOf(sent.get(1).seed()) == IC.bit()
                                && sent.get(1).ids()[0] == IC.ordinal() && sent.get(1).ids()[1] == IC.bit(), sent.toString());
                final WakingNet.SigilStateSent last = lastState(a);
                boolean refreshWithBit = false;
                for (WakingNet.SigilStateSent s : WakingNet.stateSentForTest) refreshWithBit |= s.state().mode() == WakingNet.SIGIL_REFRESH && (s.state().socketed() & IC.bit()) != 0;
                check("5 the screen state: REFRESH with the new bit at the commit, OPEN when the rite has settled", refreshWithBit && last.state().mode() == WakingNet.SIGIL_OPEN && (last.state().socketed() & IC.bit()) != 0
                        && SigilSessions.sessionOf(a.getUUID()) != null, "last " + last);
                check("5 after a full rite the altar's saved NBT is still empty and it names no occupant on disk",
                        be1.saveWithoutMetadata(regs).getAllKeys().isEmpty() && !be1.saveWithFullMetadata(regs).toString().contains(a.getUUID().toString()), be1.saveWithFullMetadata(regs).toString());
                check("5 a second Ice ritual is refused (already_socketed)", refuseNow(() -> SigilSessions.begin(a, IC.ordinal())).equals("already_socketed"), "");
                SigilSessions.cancel(a);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private String refuseNow(final java.util.function.Supplier<String> call) {
        SigilSessions.forgetRequestsForTest();
        return String.valueOf(call.get());
    }

    // ---- 6. assignments --------------------------------------------------------------------------------------------------------

    private String asg(final Element el, final int ability, final int bump) {
        SigilSessions.forgetRequestsForTest();
        return SigilSessions.assign(a, el.ordinal(), ability, bump);
    }

    private boolean assignments(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        SigilSessions.clearAll();
        SigilSessions.forgetCalmForTest();
        ensureAltar(level);
        stackA = held(a, c1);
        for (Element e : List.of(ST, EA, SA, SE, GR)) TitanSpears.socketSigil(server, c1, e, a);
        stand(a, SX + 0.5, SZ + 2.5);
        SigilSessions.forgetRequestsForTest();
        WakingNet.stateSentForTest.clear();
        final String open = SigilSessions.open(a, level, altar1);
        final int states0 = WakingNet.stateSentForTest.size();
        final boolean laid = asg(ST, 0, -1) == null && asg(EA, 0, -1) == null && asg(SA, 1, -1) == null && asg(IC, 1, -1) == null && asg(SE, 2, -1) == null && asg(GR, 2, -1) == null;
        final SpearSigils s = c1.sigils();
        check("6 a 2+2+2 layout is accepted: Stone and Earth on the Rift, Sand and Ice on the Dash, Sea and Grove on the Volley (each answer is a REFRESH, each stored in the ledger and mirrored)",
                open == null && laid && s.maskOn(0) == (ST.bit() | EA.bit()) && s.maskOn(1) == (SA.bit() | IC.bit()) && s.maskOn(2) == (SE.bit() | GR.bit()) && s.count() == 6
                        && WakingNet.stateSentForTest.size() == states0 + 6 && lastState(a).state().mode() == WakingNet.SIGIL_REFRESH && s.equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_SIGILS.get())),
                open + " " + s);
        final SpearSigils full = c1.sigils();
        final String third = asg(SE, 0, -1);
        check("6 a third element on a full ability is refused (element_full), the ledger as it was, and he is told", "element_full".equals(third) && c1.sigils().equals(full)
                && "chat.wakingworld.titan_spear.sigil.element_full".equals(SigilAltars.lastLineForTest), String.valueOf(third));
        final String swap = asg(SE, 0, ST.ordinal());
        final SpearSigils sw = c1.sigils();
        check("6 a bump swap: Sea takes Stone's place on the Rift and Stone goes to the Volley, Sea's old ability, in one write", swap == null && sw.maskOn(0) == (EA.bit() | SE.bit())
                && sw.maskOn(2) == (ST.bit() | GR.bit()), swap + " " + sw);
        final String move = asg(ST, 3, -1);
        check("6 a move: Stone to the Chain", move == null && c1.sigils().abilityOf(ST.ordinal()) == 3 && c1.sigils().maskOn(2) == GR.bit(), move + " " + c1.sigils());
        final SpearSigils beforeBad = c1.sigils();
        check("6 crafted values (element 6, ability 5, bump 7) are dropped; the ledger as it was",
                SigilSessions.BAD.equals(refuseNow(() -> SigilSessions.assign(a, 6, 5, 7))) && c1.sigils().equals(beforeBad), "");
        final SpearSigils withSlam = c1.sigils().assign(GR.ordinal(), 4, -1, c1.unlocked()).value();
        TitanSpears.setSigils(server, c1, withSlam);
        TitanSpears.setLevel(server, true, c1.n(), 2);
        TitanSpears.refreshState(a.getMainHandItem(), server);
        check("6 an op's level lowered to II drops now-locked assignments on the live copy (Stone on the Chain, Grove on the Slam), keeps the sockets, and the mirror follows",
                c1.sigils().abilityOf(ST.ordinal()) == -1 && c1.sigils().abilityOf(GR.ordinal()) == -1 && c1.sigils().count() == 6 && c1.sigils().equals(a.getMainHandItem().get(WakingComponents.TITAN_SPEAR_SIGILS.get()))
                        && "locked".equals(asg(EA, 4, -1)), c1.sigils().toString());
        TitanSpears.setLevel(server, true, c1.n(), 4);
        // wrong hands: B holds a copy of A's spear
        final ItemStack bMain = b.getMainHandItem();
        b.getInventory().setItem(3, a.getMainHandItem().copy());
        final String wrong = refuseNow(() -> SigilSessions.assign(b, 0, 1, -1));
        b.getInventory().setItem(3, bMain);
        check("6 SigilAssign from a non-holder holding the spear is refused (foreign), A's session and ledger untouched", "foreign".equals(wrong) && SigilSessions.sessionOf(a.getUUID()) != null, wrong);
        // restless: hurt, then open again and ask
        SigilSessions.noteHurt(a);
        SigilSessions.forgetRequestsForTest();
        SigilSessions.open(a, level, altar1);
        final String restless = asg(EA, 1, -1);
        check("6 a holder who was hurt lately is restless: the open works, an assign is refused (restless) and says how long is left", "restless".equals(restless) && SigilSessions.calmLeft(a) > 0
                && lastState(a).state().calmLeft() > 0, restless + " left " + SigilSessions.calmLeft(a));
        SigilSessions.forgetCalmForTest();
        // a hand-over with the old session: the copy goes to B with a new token
        ledger.setHolder(c1, b.getUUID(), "SigB");
        ledger.rotate(true, c1.n());
        final String old = asg(EA, 0, -1);
        check("6 after a hand-over the old session's assign is refused (hollow: his stack is stale) and the ledger's sigils are untouched", "hollow".equals(old) && c1.sigils().count() == 6, String.valueOf(old));
        ledger.setHolder(c1, a.getUUID(), "SigA");
        stackA = held(a, c1);
        return true;
    }

    // ---- 7a. riders at the hooks -------------------------------------------------------------------------------------------------

    /** Makes the copy carry exactly these elements on this ability (all six socketed, nothing else assigned). */
    private void carry(final TitanSpearLedger.Copy cp, final Ability ability, final Element... els) {
        int assign = 0;
        for (Element e : els) assign |= (ability.index() + 1) << (3 * e.ordinal());
        TitanSpears.setSigils(a.server, cp, new SpearSigils(0x3F, assign));
    }

    private ElementHooks.Cast cast(final Ability ability, final Element... els) {
        carry(c1, ability, els);
        return ElementHooks.resolve(a, a.getMainHandItem(), ability);
    }

    private Zombie zombie(final ServerLevel level, final double x, final double z) throws ReflectiveOperationException {
        final Zombie m = EntityType.ZOMBIE.create(level);
        m.moveTo(x, FLOOR + 1, z, 0F, 0F);
        m.setPersistenceRequired();
        m.setNoAi(true);
        m.getAttribute(Attributes.ARMOR).setBaseValue(0);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        m.setHealth(200F);
        level.addFreshEntity(m);
        scrap.add(m);
        return m;
    }

    private Zombie zombie(final ServerLevel level, final double x, final double z, final double maxHealth) throws ReflectiveOperationException {
        final Zombie m = zombie(level, x, z);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        m.setHealth((float) maxHealth);
        return m;
    }

    private void reset(final LivingEntity e) {
        e.invulnerableTime = 0;
        SpearSkills.setLastHurt(e, 0F);
    }

    /** One hit through the hooks as an ability makes it: amount, its one hurt, afterHit. Returns the amount asked of the hurt. */
    private float hit(final ServerLevel level, final ElementHooks.Cast cast, final LivingEntity target, final ElementTable.Site site, final float base, final double dist) {
        reset(target);
        final SpearTargets.Role role = SpearTargets.roleOf(target, a);
        final float amount = ElementHooks.amount(cast, target, role, base);
        final boolean did = SpearSkills.hurt(target, SpearSkills.source(level, SpearDamage.VOID_DASH, a), amount);
        ElementHooks.afterHit(cast, target, role, site, base, did, dist);
        return amount;
    }

    private Dmg last(final Entity e) {
        for (int i = dmg.size() - 1; i >= 0; i--) if (dmg.get(i).entity() == e.getId()) return dmg.get(i);
        return null;
    }

    private int hurtsOf(final Entity e) {
        int k = 0;
        for (Dmg x : dmg) if (x.entity() == e.getId()) k++;
        return k;
    }

    private static boolean near(final double got, final double want, final double eps) {
        return Math.abs(got - want) <= eps;
    }

    /** Vanilla's armour on a hit of {@code t} with {@code armor} and no toughness: what is left of it. */
    private static float afterArmor(final float t, final float armor) {
        final float g = net.minecraft.util.Mth.clamp(armor - t / 2.0F, armor * 0.2F, 20.0F);
        return t * (1.0F - g / 25.0F);
    }

    private boolean riderHooks(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        a.setHealth(20F);
        a.getInventory().selected = 3;
        stackA = held(a, c1);
        stand(a, SX + 0.5, SZ + 20.5);
        SigilSessions.clearAll();
        ElementStatuses.clearAll();
        dmg.clear();
        WakingNet.sentForTest.clear();
        final double X = SX + 12.5, Z = SZ + 20.5;
        // 1 unassigned: nothing applies
        final Zombie z0 = zombie(level, X, Z);
        final ElementHooks.Cast none = cast(Ability.RIFT);
        final float amt0 = hit(level, none, z0, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a unassigned: the hit is its base (9), the target takes exactly 9, nothing is applied, nothing booked as cracked",
                none.mask() == 0 && amt0 == 9F && near(last(z0).amount(), 9.0, 1.0E-4) && ElementStatuses.activeCount() == 0 && ElementStatuses.crackFactor(z0, a.getUUID()) == 1F, "amount " + amt0 + ", took " + last(z0));
        // 2 Stone: +30 % of the hit, Cracked set after it; the burst on the cracked target x1.12
        final Zombie z1 = zombie(level, X + 3.0, Z);
        final ElementHooks.Cast stone = cast(Ability.RIFT, ST);
        final float hitAmt = hit(level, stone, z1, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        final double hitTook = last(z1).amount();
        final float crackAfter = ElementStatuses.crackFactor(z1, a.getUUID());
        final float burstAmt = hit(level, stone, z1, ElementTable.Site.RIFT_BURST, 14F, 0.0);
        final double burstTook = last(z1).amount();
        check("7a Stone on the Rift: the hit is exactly 1.3 x 9 = 11.7 (Cracked is set after it, not before), the burst on the cracked target 1.3 x 14 x 1.12 = 20.384, one hurt each",
                near(hitAmt, 11.7, 1.0E-3) && near(hitTook, 11.7, 1.0E-3) && crackAfter == ElementTable.CRACK && near(burstAmt, 20.384, 1.0E-3) && near(burstTook, 20.384, 1.0E-3) && hurtsOf(z1) == 2,
                "hit " + hitAmt + "/" + hitTook + ", cracked " + crackAfter + ", burst " + burstAmt + "/" + burstTook + ", hurts " + hurtsOf(z1));
        final ElementTable.Tally book = stone.tallyOf(z1.getId());
        check("7a the tally: H = 9 + 14, Stone paid 2.7 + 4.2 = 6.9, which is within 40 % of H (9.2)", book != null && near(book.h, 23.0, 1.0E-3) && near(book.paid[ST.ordinal()], 6.9, 1.0E-3) && book.paid[ST.ordinal()] <= 0.4F * book.h,
                String.valueOf(book == null ? null : book.h + " / " + book.paid[0]));
        final ElementHooks.Cast plain = cast(Ability.VOLLEY);
        final float cracked = hit(level, plain, z1, ElementTable.Site.VOLLEY, 4F, 0.0);
        check("7a a cast with no elements still hits a Cracked target x1.12 (4 -> 4.48), outside the caps", near(cracked, 4.48, 1.0E-4), String.valueOf(cracked));
        // Cracked never lands on a target the hit killed: its statuses went with its death, and none may wait for its id afterwards
        final Zombie zk = zombie(level, X + 4.5, Z + 3.0, 5.0);
        final ElementHooks.Cast killing = cast(Ability.RIFT, ST);
        hit(level, killing, zk, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a Stone on a hit that kills: the target died of that one hurt and carries no Cracked (x1 for the holder's next hit)",
                zk.isDeadOrDying() && hurtsOf(zk) == 1 && ElementStatuses.crackFactor(zk, a.getUUID()) == 1F,
                "dead " + zk.isDeadOrDying() + ", hurts " + hurtsOf(zk) + ", crack " + ElementStatuses.crackFactor(zk, a.getUUID()));
        // 3 an armoured dummy: the Stone share is unreduced
        final Zombie za = zombie(level, X + 6.0, Z);
        za.getAttribute(Attributes.ARMOR).setBaseValue(6.0);
        final Zombie zp = zombie(level, X + 9.0, Z);
        zp.getAttribute(Attributes.ARMOR).setBaseValue(6.0);
        final ElementHooks.Cast stone2 = cast(Ability.RIFT, ST);
        hit(level, stone2, za, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        final float t = 11.7F, rho = 1F - afterArmor(t, 6F) / t;
        final double wantArmoured = t - rho * 9.0;
        hit(level, plain, zp, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a on an armoured dummy (armour 6) the Stone share is unreduced: damage taken = T - rho(T) x base = " + round(wantArmoured) + " (a plain 9 takes " + round(afterArmor(9F, 6F)) + ")",
                near(last(za).amount(), wantArmoured, 1.0E-3) && near(last(zp).amount(), afterArmor(9F, 6F), 1.0E-3), "stone " + last(za) + ", plain " + last(zp));
        // 4 hurt-immunity and lastHurt
        final Zombie zi1 = zombie(level, X, Z + 3.0), zi2 = zombie(level, X + 3.0, Z + 3.0), zi3 = zombie(level, X + 6.0, Z + 3.0);
        hit(level, plain, zi1, ElementTable.Site.DASH_PATH, 8F, 0.0);
        hit(level, cast(Ability.DASH, EA, IC), zi2, ElementTable.Site.DASH_PATH, 8F, 0.0);
        hit(level, cast(Ability.DASH, ST), zi3, ElementTable.Site.DASH_PATH, 8F, 0.0);
        check("7a invulnerableTime and lastHurt after an element hit equal those without elements (Earth + Ice: both; Stone: the time, and lastHurt is the one folded amount, 10.4)",
                zi2.invulnerableTime == zi1.invulnerableTime && near(SpearSkills.lastHurt(zi2), SpearSkills.lastHurt(zi1), 1.0E-4) && zi3.invulnerableTime == zi1.invulnerableTime
                        && near(SpearSkills.lastHurt(zi3), 10.4, 1.0E-3) && hurtsOf(zi2) == 1 && hurtsOf(zi3) == 1,
                zi1.invulnerableTime + "/" + SpearSkills.lastHurt(zi1) + " " + zi2.invulnerableTime + "/" + SpearSkills.lastHurt(zi2) + " " + zi3.invulnerableTime + "/" + SpearSkills.lastHurt(zi3));
        // 5 Earth: a root on a landed hit; a player is held softer
        final Zombie ze = zombie(level, X, Z + 6.0);
        final ElementHooks.Cast earth = cast(Ability.DASH, EA);
        hit(level, earth, ze, ElementTable.Site.DASH_PATH, 8F, 0.0);
        check("7a Earth: the target is rooted (a speed modifier is on it), once, with its damage unchanged (8)", ElementStatuses.isRooted(ze) && ElementStatuses.hasSpeedModifier(ze) && near(last(ze).amount(), 8.0, 1.0E-4), String.valueOf(last(ze)));
        // 6 Sand: dusted, follow range cut, Speed for the holder at the end of the cast
        final Zombie zs = zombie(level, X + 3.0, Z + 6.0);
        final ElementHooks.Cast sand = cast(Ability.DASH, SA);
        hit(level, sand, zs, ElementTable.Site.DASH_PATH, 8F, 0.0);
        ElementHooks.finish(sand, level, zs.position());
        check("7a Sand: the target is Dusted (follow range cut to 3), the holder has Speed I", ElementStatuses.isDusted(zs) && ElementStatuses.hasFollowModifier(zs) && near(zs.getAttributeValue(Attributes.FOLLOW_RANGE), 3.0, 1.0E-6)
                && a.hasEffect(MobEffects.MOVEMENT_SPEED), "follow " + zs.getAttributeValue(Attributes.FOLLOW_RANGE));
        a.removeEffect(MobEffects.MOVEMENT_SPEED);
        // 7 Ice: two stacks a cast; Sea soaks and lifts the cap to three, which freezes; the cast cannot shatter its own freeze; the next cast does
        final Zombie zc = zombie(level, X + 6.0, Z + 6.0);
        final ElementHooks.Cast ice = cast(Ability.VOLLEY, IC);
        for (int i = 0; i < 3; i++) hit(level, ice, zc, ElementTable.Site.VOLLEY, 4F, 0.0);
        check("7a Ice alone: three shards give two Chill stacks and no freeze", ElementStatuses.chillStacks(zc) == 2 && !ElementStatuses.isFrozen(zc), "stacks " + ElementStatuses.chillStacks(zc));
        final Zombie zf = zombie(level, X + 9.0, Z + 6.0);
        final ElementHooks.Cast seaIce = cast(Ability.VOLLEY, IC, SE);
        for (int i = 0; i < 3; i++) hit(level, seaIce, zf, ElementTable.Site.VOLLEY, 4F, 0.0);
        final float fourth = hit(level, seaIce, zf, ElementTable.Site.VOLLEY, 4F, 0.0);
        check("7a Sea + Ice: three shards on a Soaked target freeze it in one cast; the cast cannot Shatter its own freeze (a fourth shard is its plain 4)",
                ElementStatuses.isFrozen(zf) && ElementStatuses.isSoaked(zf) && fourth == 4F && ElementStatuses.isFrozen(zf), "frozen " + ElementStatuses.isFrozen(zf) + ", fourth " + fourth);
        final ElementHooks.Cast shatter = cast(Ability.RIFT, IC);
        final float shat = hit(level, shatter, zf, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a a later cast Shatters it: +30 % of the hit (9 -> 11.7), the freeze is consumed, and the target ignores the next hold", near(shat, 11.7, 1.0E-3) && !ElementStatuses.isFrozen(zf) && ElementStatuses.holdImmune(zf),
                "shatter " + shat + ", frozen " + ElementStatuses.isFrozen(zf));
        final ElementHooks.Cast waits = cast(Ability.VOLLEY, IC, SE);
        for (int i = 0; i < 4; i++) hit(level, waits, zf, ElementTable.Site.VOLLEY, 4F, 0.0);
        check("7a Chill waits at 2 while the target ignores holds (no new freeze)", ElementStatuses.chillStacks(zf) <= 2 && !ElementStatuses.isFrozen(zf), "stacks " + ElementStatuses.chillStacks(zf));
        // Stone + Ice on a frozen target: the pair cap, 1.6 x 9 = 14.4
        final Zombie zg = zombie(level, X, Z + 9.0);
        final ElementHooks.Cast freezer = cast(Ability.VOLLEY, IC, SE);
        for (int i = 0; i < 3; i++) hit(level, freezer, zg, ElementTable.Site.VOLLEY, 4F, 0.0);
        final ElementHooks.Cast pair = cast(Ability.RIFT, ST, IC);
        final float pairAmt = hit(level, pair, zg, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a Stone + Ice on a frozen target reaches the 60 % pair cap exactly: 9 + 2.7 + 2.7 = 14.4", near(pairAmt, 14.4, 1.0E-3) && near(pair.tallyOf(zg.getId()).pairPaid, 5.4, 1.0E-3), String.valueOf(pairAmt));
        // 8 Sea: Soaked and a splash of 40 % to the two nearest others, once; never a target this cast hit; never a planned Volley target
        final Zombie s1 = zombie(level, X + 20.0, Z), s2 = zombie(level, X + 21.5, Z), s3 = zombie(level, X + 22.5, Z), s4 = zombie(level, X + 22.8, Z);
        final ElementHooks.Cast sea = cast(Ability.RIFT, SE);
        hit(level, sea, s2, ElementTable.Site.RIFT_BURST, 14F, 0.0);                         // a target the cast already hit (a burst has no splash)
        final Vec3 v3 = s3.getDeltaMovement();
        hit(level, sea, s1, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        final Dmg d3 = last(s3), d4 = last(s4);
        check("7a Sea: the hit target is Soaked; the splash (40 % of 9 = 3.6) goes to the two nearest others that the cast did not hit (s3 and s4), as spear_element, once each, with no knockback",
                ElementStatuses.isSoaked(s1) && d3 != null && d3.type().equals("spear_element") && near(d3.amount(), 3.6, 1.0E-3) && d4 != null && d4.type().equals("spear_element") && near(d4.amount(), 3.6, 1.0E-3)
                        && s3.getDeltaMovement().equals(v3) && last(s2).type().equals("void_dash") && hurtsOf(s2) == 1 && sea.splashes() == 2,
                "s3 " + d3 + ", s4 " + d4 + ", splashes " + sea.splashes());
        final int before = hurtsOf(s3);
        hit(level, sea, s1, ElementTable.Site.RIFT_BURST, 14F, 0.0);
        check("7a ... and no second splash in the same cast (the cap, and the burst has none)", hurtsOf(s3) == before && sea.splashes() == 2, "s3 hurts " + hurtsOf(s3));
        final Zombie v1 = zombie(level, X + 30.0, Z), v2 = zombie(level, X + 31.5, Z), v3z = zombie(level, X + 32.5, Z);
        final ElementHooks.Cast vol = cast(Ability.VOLLEY, SE);
        vol.exclude(List.of(v2.getId()));
        hit(level, vol, v1, ElementTable.Site.VOLLEY, 4F, 0.0);
        check("7a a Volley's planned target is never splashed (the other near one is: 30 % of 4 = 1.2)", hurtsOf(v2) == 0 && hurtsOf(v3z) == 1 && near(last(v3z).amount(), 1.2, 1.0E-3), "v2 " + hurtsOf(v2) + ", v3 " + last(v3z));
        final Villager vil = EntityType.VILLAGER.create(level);
        vil.moveTo(X + 30.5, FLOOR + 1, Z + 1.5, 0F, 0F);
        vil.setNoAi(true);
        level.addFreshEntity(vil);
        scrap.add(vil);
        final ElementHooks.Cast vol2 = cast(Ability.VOLLEY, SE, ST);
        final float safe = ElementHooks.amount(vol2, vil, SpearTargets.roleOf(vil, a), 4F);
        ElementHooks.afterHit(vol2, vil, SpearTargets.roleOf(vil, a), ElementTable.Site.VOLLEY, 4F, true, 0.0);
        check("7a a target the spear spares (a villager, as a spear_safe entity is) gets no rider, no status, and is never a splash's target", safe == 4F && !ElementStatuses.isSoaked(vil) && hurtsOf(vil) == 0, "amount " + safe);
        // 9 Grove: heals the holder (1 HP per target, cap 3), Regeneration for his allies after a Rift, never an enemy player or a hostile mob
        a.setHealth(10F);
        final ElementHooks.Cast grove = cast(Ability.RIFT, GR);
        final Zombie[] gs = {zombie(level, X + 40.0, Z), zombie(level, X + 41.0, Z), zombie(level, X + 42.0, Z), zombie(level, X + 43.0, Z)};
        for (Zombie g : gs) hit(level, grove, g, ElementTable.Site.RIFT_HIT, 9F, 0.0);
        check("7a Grove: four hits heal 1 HP each up to the cap of 3 (10 -> 13), a target heals only once", near(a.getHealth(), 13.0, 1.0E-3) && near(grove.healed(), 3.0, 1.0E-3), "health " + a.getHealth());
        final net.minecraft.world.scores.Scoreboard board = server.getScoreboard();
        team = board.getPlayerTeam("wwsigteam") != null ? board.getPlayerTeam("wwsigteam") : board.addPlayerTeam("wwsigteam");
        board.addPlayerToTeam(a.getScoreboardName(), team);
        board.addPlayerToTeam(c.getScoreboardName(), team);
        final net.minecraft.world.entity.animal.Wolf mine = EntityType.WOLF.create(level), theirs = EntityType.WOLF.create(level);
        for (net.minecraft.world.entity.animal.Wolf w : List.of(mine, theirs)) {
            w.moveTo(X + 40.5 + (w == mine ? -2.0 : 2.0), FLOOR + 1, Z + 1.0, 0F, 0F);
            w.setNoAi(true);
            level.addFreshEntity(w);
            scrap.add(w);
        }
        mine.setOwnerUUID(a.getUUID());
        mine.setTame(true, false);
        theirs.setOwnerUUID(b.getUUID());
        theirs.setTame(true, false);
        final Zombie bystander = zombie(level, X + 44.0, Z + 2.0);
        ElementHooks.finish(grove, level, new Vec3(X + 40.5, FLOOR + 1, Z));
        check("7a Grove after a Rift: his tamed animal within 6 gets Regeneration; another player's pet, a hostile mob and the targets of the cast do not",
                mine.hasEffect(MobEffects.REGENERATION) && !theirs.hasEffect(MobEffects.REGENERATION) && !bystander.hasEffect(MobEffects.REGENERATION) && !gs[0].hasEffect(MobEffects.REGENERATION),
                "own pet " + mine.hasEffect(MobEffects.REGENERATION) + ", other pet " + theirs.hasEffect(MobEffects.REGENERATION));
        server.setPvpAllowed(false);
        final boolean pvpOff = ElementHooks.isAlly(a, d);
        server.setPvpAllowed(true);
        check("7a allies are a team mate, or any player he cannot hurt (PvP off); an enemy player with PvP on, a hostile mob and the holder himself are not (FakePlayers are not in the world, so this is the rule itself)",
                ElementHooks.isAlly(a, c) && !ElementHooks.isAlly(a, d) && pvpOff && !ElementHooks.isAlly(a, a) && !ElementHooks.isAlly(a, bystander) && ElementHooks.isAlly(a, mine) && !ElementHooks.isAlly(a, theirs),
                "mate " + ElementHooks.isAlly(a, c) + ", enemy " + ElementHooks.isAlly(a, d) + ", pvp off " + pvpOff);
        // with spearRiftHitsPlayers and PvP on, a team mate the holder cannot harm (friendly fire off) is an ally: never a target, so
        // never hit (the direct hit flies through him), pulled or pushed, and Grove reaches him; with friendly fire on he is a target again
        // (a FakePlayer can harm no player at all, so the thrower here is a plain ServerPlayer, made as FakePlayerFactory makes one and
        // never added to the world)
        final ServerPlayer e = plainPlayer(level, "SigE");
        board.addPlayerToTeam(e.getScoreboardName(), team);
        setConfig("SPEAR_RIFT_HITS_PLAYERS", true);
        team.setAllowFriendlyFire(false);
        final boolean mateSpared = SpearTargets.roleOf(c, e) == SpearTargets.Role.NONE && SpearTargets.spared(c, e) && ElementHooks.isAlly(e, c);
        final boolean enemyHit = SpearTargets.roleOf(d, e) == SpearTargets.Role.PULL && !SpearTargets.spared(d, e) && !ElementHooks.isAlly(e, d);
        team.setAllowFriendlyFire(true);
        final boolean mateFair = SpearTargets.roleOf(c, e) == SpearTargets.Role.PULL && !ElementHooks.isAlly(e, c);
        setConfig("SPEAR_RIFT_HITS_PLAYERS", false);
        board.removePlayerFromTeam(e.getScoreboardName(), team);
        check("7a spearRiftHitsPlayers on: a team mate with friendly fire off is no target (role NONE, spared) and an ally Grove heals; an enemy player is a target; friendly fire on, the mate is a target too",
                mateSpared && enemyHit && mateFair, "mate spared " + mateSpared + ", enemy a target " + enemyHit + ", mate with friendly fire " + mateFair);
        board.removePlayerFromTeam(a.getScoreboardName(), team);
        board.removePlayerFromTeam(c.getScoreboardName(), team);
        // 10 no landed hit, no rider; disabled; power 0
        final Zombie zh = zombie(level, X, Z + 12.0);
        final ElementHooks.Cast nohit = cast(Ability.DASH, ST, EA);
        final int activeBefore = ElementStatuses.activeCount();
        final float noAmt = ElementHooks.amount(nohit, zh, SpearTargets.Role.PULL, 8F);
        ElementHooks.afterHit(nohit, zh, SpearTargets.Role.PULL, ElementTable.Site.DASH_PATH, 8F, false, 0.0);
        check("7a a hit whose hurt did not land books nothing and applies nothing (no root, no Cracked, nothing in the tally)", near(noAmt, 10.4, 1.0E-3) && ElementStatuses.activeCount() == activeBefore && !ElementStatuses.isRooted(zh)
                && ElementStatuses.crackFactor(zh, a.getUUID()) == 1F && (nohit.tallyOf(zh.getId()) == null || nohit.tallyOf(zh.getId()).h == 0F), String.valueOf(noAmt));
        setConfig("SIGILS_ENABLED", false);
        final ElementHooks.Cast off = ElementHooks.resolve(a, a.getMainHandItem(), Ability.DASH);
        final float offAmt = hit(level, off, z1, ElementTable.Site.DASH_PATH, 8F, 0.0);                  // z1 is still Cracked
        setConfig("SIGILS_ENABLED", true);
        check("7a with sigilsEnabled off nothing applies, not even a Cracked target's x1.12 (mask 0, the base)", off.mask() == 0 && offAmt == 8F, "mask " + off.mask() + ", " + offAmt);
        setConfig("SPEAR_ELEMENT_POWER", 0.0);
        final ElementHooks.Cast cosmetic = cast(Ability.DASH, ST, EA);
        final float cosAmt = hit(level, cosmetic, zi1, ElementTable.Site.DASH_PATH, 8F, 0.0);
        setConfig("SPEAR_ELEMENT_POWER", 1.0);
        check("7a spearElementPower 0 makes the elements cosmetic: the mask is read (the effects still show), the damage is the base, no root", cosmetic.mask() == (ST.bit() | EA.bit()) && cosAmt == 8F && !ElementStatuses.isRooted(zi1),
                "mask " + cosmetic.mask() + ", " + cosAmt);
        check("7a two elements on one ability cost +2 s of cooldown, one or none do not (Rift 8 -> 10 s)",
                ElementHooks.cooldownTicks(Ability.RIFT, ST.bit() | EA.bit()) == 200 && ElementHooks.cooldownTicks(Ability.RIFT, ST.bit()) == 160 && ElementHooks.cooldownTicks(Ability.RIFT, 0) == 160, "");
        clearScrap();
        return true;
    }

    // ---- 7b. statuses over time --------------------------------------------------------------------------------------------------

    private Zombie zRoot, zShort, zDie;

    private boolean statusesOverTime(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                ElementStatuses.clearAll();
                final double X = SX + 12.5, Z = SZ + 20.5;
                zRoot = zombie(level, X, Z);
                zShort = zombie(level, X + 3.0, Z);
                zDie = zombie(level, X + 6.0, Z);
                zRoot.setDeltaMovement(0.8, 0.0, 0.8);
                ElementStatuses.root(zRoot, 2.0);
                ElementStatuses.root(zShort, 0.5);
                ElementStatuses.chill(zDie, 2);
                ElementStatuses.root(zDie, 5.0);
                d.removeEffect(MobEffects.BLINDNESS);
                ElementStatuses.root(d, 2.0);
                final boolean dust1 = ElementStatuses.dust(d, 3.0), dust2 = ElementStatuses.dust(d, 3.0);
                check("7b against a player Dusted is Blindness for 10 ticks, at most once in 8 seconds", dust1 && !dust2 && d.hasEffect(MobEffects.BLINDNESS) && d.getEffect(MobEffects.BLINDNESS).getDuration() <= 10, dust1 + "/" + dust2);
                check("7b a root puts a speed modifier on the target (the player's is a softer one)", ElementStatuses.hasSpeedModifier(zRoot) && ElementStatuses.hasSpeedModifier(d) && ElementStatuses.isRooted(d), "");
                ph = 1;
            }
            case 1 -> {
                if (n() < 3) return false;
                final Vec3 v = zRoot.getDeltaMovement();
                check("7b a rooted target's horizontal velocity is zeroed every tick (knockback cannot move it)", v.x == 0.0 && v.z == 0.0, vec(v));
                ph = 2;
            }
            case 2 -> {
                if (n() < 14) return false;
                check("7b a root of 0.5 s ends by itself: the modifier is gone and the target ignores the next hold for a while; the long root goes on",
                        !ElementStatuses.isHeld(zShort) && !ElementStatuses.hasSpeedModifier(zShort) && ElementStatuses.holdImmune(zShort) && !ElementStatuses.root(zShort, 1.0) && ElementStatuses.isRooted(zRoot), "");
                ph = 3;
            }
            case 3 -> {
                if (n() < 24) return false;
                check("7b a root on a player is at most one second (20 ticks): it has ended, and so has its modifier", !ElementStatuses.isHeld(d) && !ElementStatuses.hasSpeedModifier(d), "");
                // death and logout clear Chill and Root
                ElementStatuses.onDeath(new LivingDeathEvent(zDie, zDie.damageSources().generic()));
                check("7b Chill and Root clear on death (the modifiers are off, nothing is tracked)", !ElementStatuses.hasSpeedModifier(zDie) && ElementStatuses.chillStacks(zDie) == 0 && !ElementStatuses.isHeld(zDie), "");
                ElementStatuses.chill(d, 2);
                ElementStatuses.root(d, 1.0);
                check("7b ... and the same on a player: modifiers on", ElementStatuses.hasSpeedModifier(d) || ElementStatuses.chillStacks(d) > 0, "");
                ElementStatuses.onLogout(new PlayerEvent.PlayerLoggedOutEvent(d));
                check("7b Chill and Root clear on logout", !ElementStatuses.hasSpeedModifier(d) && ElementStatuses.chillStacks(d) == 0 && !ElementStatuses.isHeld(d), "");
                ElementStatuses.clearAll();
                check("7b a server stop clears every status (nothing is tracked after it)", ElementStatuses.activeCount() == 0 && !ElementStatuses.hasSpeedModifier(zRoot), "");
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7c. bosses and the Titan ---------------------------------------------------------------------------------------------------

    private static final Field GOALS = field(Mob.class, "goalSelector"), TARGETS = field(Mob.class, "targetSelector");
    private ColossusEntity titan;
    private net.minecraft.world.entity.boss.wither.WitherBoss wither;

    private static Field field(final Class<?> type, final String name) {
        try {
            final Field f = type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(name, e);
        }
    }

    private static void clearGoals(final Mob mob) throws ReflectiveOperationException {
        ((net.minecraft.world.entity.ai.goal.GoalSelector) GOALS.get(mob)).removeAllGoals(g -> true);
        ((net.minecraft.world.entity.ai.goal.GoalSelector) TARGETS.get(mob)).removeAllGoals(g -> true);
    }

    private boolean bosses(final ServerLevel level) throws Exception {
        final double X = SX + 12.5, Z = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                ElementStatuses.clearAll();
                dmg.clear();
                stand(a, SX + 0.5, Z);
                wither = EntityType.WITHER.create(level);
                wither.moveTo(X, FLOOR + 1, Z + 8.0, 0F, 0F);
                wither.setInvulnerableTicks(0);
                wither.setNoAi(true);
                level.addFreshEntity(wither);
                scrap.add(wither);
                final Zombie nearWither = zombie(level, X + 1.5, Z + 8.0);
                final ElementHooks.Cast strain = cast(Ability.DASH, ST, IC);
                final float amt = hit(level, strain, wither, ElementTable.Site.DASH_PATH, 8F, 0.0);
                final float armour = (float) wither.getAttributeValue(Attributes.ARMOR);
                final float pierce = 2.4F, sum = 12.0F;
                final double want = sum - (1F - afterArmor(sum, armour) / sum) * (sum - pierce);
                check("7c bosses take Strain inside the one hurt: Stone 30 % + Ice 20 % of 8 = +4 (12), at most 30 % each; the Stone part ignores armour (" + round(want) + " taken at armour " + round(armour) + "); one hurt",
                        near(amt, 12.0, 1.0E-3) && near(last(wither).amount(), want, 1.0E-3) && hurtsOf(wither) == 1, "amount " + amt + ", took " + last(wither));
                final ElementHooks.Cast status = cast(Ability.RIFT, EA, IC);
                hit(level, status, wither, ElementTable.Site.RIFT_HIT, 9F, 0.0);
                final ElementHooks.Cast seas = cast(Ability.VOLLEY, SE);
                hit(level, seas, wither, ElementTable.Site.VOLLEY, 4F, 0.0);
                check("7c bosses get no status (no root, no Chill, not Soaked) and no splash round them", !ElementStatuses.isRooted(wither) && ElementStatuses.chillStacks(wither) == 0 && !ElementStatuses.isSoaked(wither)
                        && !ElementStatuses.hasSpeedModifier(wither) && hurtsOf(nearWither) == 0 && seas.splashes() == 0, "");
                final ElementHooks.Cast sandy = cast(Ability.DASH, SA);
                a.removeEffect(MobEffects.MOVEMENT_SPEED);
                hit(level, sandy, wither, ElementTable.Site.DASH_PATH, 8F, 0.0);
                ElementHooks.finish(sandy, level, wither.position());
                check("7c Sand still gives the holder Speed I when it hit a boss, and dusts nothing", a.hasEffect(MobEffects.MOVEMENT_SPEED) && !ElementStatuses.isDusted(wither), "");
                a.removeEffect(MobEffects.MOVEMENT_SPEED);
                a.setHealth(10F);
                final ElementHooks.Cast gro = cast(Ability.RIFT, GR);
                for (int i = 0; i < 4; i++) hit(level, gro, wither, ElementTable.Site.RIFT_HIT, 9F, 0.0);
                check("7c Grove still heals from a boss, at most 2 HP (10 -> 12)", a.getHealth() > 10.0F && a.getHealth() <= 12.0F + 1.0E-3F && gro.healed() <= 2.0F + 1.0E-4F, "health " + a.getHealth() + ", healed " + gro.healed());
                scrap.remove(wither);
                wither.discard();
                // the Titan
                final var ground = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX + 24, 0, SZ + 8));
                final Vec3 at = new Vec3(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                titan = Waker.wakeAt(level, at.add(-20, 0, 0), Rites.palette("titan"), Rites.height("titan"), at);
                if (titan == null) throw new IllegalStateException("no Titan");
                titan.setWake(0);
                clearGoals(titan);
                scrap.add(titan);
                ph = 1;
            }
            case 1 -> {
                if (n() < 25) return false;
                titan.invulnerableTime = 0;
                titan.setHealth(titan.getMaxHealth());
                final float floor = titan.getMaxHealth() * 0.10F * (titan.intactCores() - 2);
                final ElementHooks.Cast big = cast(Ability.RIFT, ST, IC);
                final float amt = ElementHooks.amount(big, titan, SpearTargets.Role.BURST_ONLY, 10000F);
                final boolean did = SpearSkills.hurt(titan, SpearSkills.source(level, SpearDamage.VOID_RIFT, a), amt);
                ElementHooks.afterHit(big, titan, SpearTargets.Role.BURST_ONLY, ElementTable.Site.RIFT_HIT, 10000F, did, 0.0);
                check("7c the Titan's Strain is halved: Stone 15 % + Ice 10 % of 10,000 (12,500); the core floor holds a 10,000 hit with Stone + Ice (health " + round(titan.getHealth()) + " >= floor " + round(floor) + ")",
                        near(amt, 12500.0, 0.5) && titan.getHealth() >= floor - 0.01F && titan.isAlive(), "amount " + amt + ", health " + titan.getHealth() + ", floor " + floor);
                titan.invulnerableTime = 0;
                final float again = ElementHooks.amount(big, titan, SpearTargets.Role.BURST_ONLY, 100F);
                check("7c the Titan's Strain lands once per 20 ticks (a second hit at once is its plain base)", again == 100F, String.valueOf(again));
                check("7c the Titan gets no status and no splash", !ElementStatuses.isRooted(titan) && ElementStatuses.chillStacks(titan) == 0 && !ElementStatuses.hasSpeedModifier(titan), "");
                titan.setHealth(titan.getMaxHealth());
                a.setHealth(10F);
                final ElementHooks.Cast gro = cast(Ability.RIFT, GR);
                for (int i = 0; i < 3; i++) {
                    titan.invulnerableTime = 0;
                    final float x = ElementHooks.amount(gro, titan, SpearTargets.Role.BURST_ONLY, 9F);
                    final boolean ok = SpearSkills.hurt(titan, SpearSkills.source(level, SpearDamage.VOID_RIFT, a), x);
                    ElementHooks.afterHit(gro, titan, SpearTargets.Role.BURST_ONLY, ElementTable.Site.RIFT_HIT, 9F, ok, 0.0);
                }
                check("7c Grove heals from the Titan at most 1 HP", a.getHealth() <= 11.0F + 1.0E-3F && a.getHealth() > 10.0F, "health " + a.getHealth());
                titanParts(level, floor);
                SpearSkills.clearAll();
                scrap.remove(titan);
                titan.discard();
                for (Entity en : level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class, new AABB(SX - 48, FLOOR - 32, SZ - 48, SX + 96, FLOOR + 96, SZ + 96))) en.discard();
                platform(level);
                level.setBlock(altar1, altarState(), 3);
                level.setBlock(altar2, altarState(), 3);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private static final java.lang.reflect.Method ON_HIT_ENTITY = method(ThrownTitanSpear.class, "onHitEntity", ServerLevel.class, EntityHitResult.class, boolean.class);

    private static java.lang.reflect.Method method(final Class<?> type, final String name, final Class<?>... args) {
        try {
            final java.lang.reflect.Method m = type.getDeclaredMethod(name, args);
            m.setAccessible(true);
            return m;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(name, e);
        }
    }

    /**
     * The Rift's direct hit on {@code target} exactly as a thrown spear makes it ({@code ThrownTitanSpear.onHitEntity}: livingOf, roleOf,
     * amount, the one {@code hurt} on the entity that was hit, afterHit), by a spear of A carrying {@code cast}. The spear is never added to
     * the world, so its rift never ticks; it is thrown away after the hit.
     */
    private void directHit(final ServerLevel level, final ElementHooks.Cast cast, final Entity target) throws ReflectiveOperationException {
        final ThrownTitanSpear spear = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
        spear.setCast(cast);
        try {
            ON_HIT_ENTITY.invoke(spear, level, new EntityHitResult(target), false);                // an impact no protection cancelled
        } finally {
            spear.setStack(ItemStack.EMPTY);
            spear.discard();
        }
    }

    /**
     * A colossus part (plan 2 section 2.3: a part counts as its parent, BURST_ONLY): the Rift's direct hit on a core part and on an armour
     * part of the Titan, through the real {@code onHitEntity}, with every element that puts a status on a target, lands no status anywhere
     * and splashes nothing; and the core floor holds a hit through a part with Stone + Ice's Strain folded in.
     */
    private void titanParts(final ServerLevel level, final float floor) throws Exception {
        me.lovkar.wakingworld.entity.ColossusPart armour = null, core = null;
        for (PartEntity<?> p : titan.getParts()) {
            if (!(p instanceof me.lovkar.wakingworld.entity.ColossusPart part)) continue;
            if (part.core < 0 && armour == null) armour = part;
            if (part.core >= 0 && core == null && !titan.isCoreBroken(part.core)) core = part;
        }
        check("7c the Titan has an armour part and an intact core part, and each counts as the Titan itself, BURST_ONLY",
                armour != null && core != null && SpearTargets.livingOf(armour) == titan && SpearTargets.livingOf(core) == titan
                        && SpearTargets.roleOf(SpearTargets.livingOf(armour), a) == SpearTargets.Role.BURST_ONLY, "armour " + armour + ", core " + core);
        if (armour == null || core == null) return;
        final int cores = titan.intactCores();
        ElementHooks.clearAll();                                                     // the Titan's Strain may land again at once
        ElementStatuses.clearAll();
        dmg.clear();
        titan.setHealth(titan.getMaxHealth());
        final Zombie byTitan = zombie(level, titan.getX() + 2.0, titan.getZ());
        final List<ElementHooks.Cast> casts = List.of(cast(Ability.RIFT, EA, IC), cast(Ability.RIFT, SA, SE), cast(Ability.RIFT, ST, IC));
        final Entity[] onto = {core, armour, core};
        for (int i = 0; i < casts.size(); i++) {
            titan.invulnerableTime = 0;
            directHit(level, casts.get(i), onto[i]);
        }
        int noted = 0, splashed = 0;
        for (ElementHooks.Cast c : casts) noted += c.statusCount() + c.splashes();
        for (Dmg x : dmg) if (x.entity() == byTitan.getId() && x.type().equals("spear_element")) splashed++;
        check("7c no status on a colossus part: three direct hits on a core part and an armour part with Earth + Ice, Sand + Sea and Stone + Ice all landed on the Titan, "
                        + "and nothing is rooted, chilled, frozen, Soaked, Dusted or Cracked, no status is tracked at all (the part's own id included), none is noted for the effect packet, nothing is splashed",
                hurtsOf(titan) == 3 && !ElementStatuses.isHeld(titan) && ElementStatuses.chillStacks(titan) == 0 && !ElementStatuses.isSoaked(titan)
                        && !ElementStatuses.isDusted(titan) && ElementStatuses.crackFactor(titan, a.getUUID()) == 1F && !ElementStatuses.hasSpeedModifier(titan)
                        && !ElementStatuses.hasFollowModifier(titan) && ElementStatuses.activeCount() == 0 && noted == 0 && splashed == 0,
                "titan hurts " + hurtsOf(titan) + ", tracked " + ElementStatuses.activeCount() + ", noted " + noted + ", splashed " + splashed);
        // the core floor through a part: the Rift's own hurt on the part (hurtPart), with Stone + Ice's Strain folded into it
        ElementHooks.clearAll();
        titan.setHealth(titan.getMaxHealth());
        titan.invulnerableTime = 0;
        final ElementHooks.Cast big = cast(Ability.RIFT, ST, IC);
        final LivingEntity parent = SpearTargets.livingOf(armour);
        final SpearTargets.Role role = SpearTargets.roleOf(parent, a);
        final float amt = ElementHooks.amount(big, parent, role, 10000F);
        final ThrownTitanSpear src = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
        final boolean did = armour.hurt(level.damageSources().trident(src, a), amt);
        ElementHooks.afterHit(big, parent, role, ElementTable.Site.RIFT_HIT, 10000F, did, 0.0);
        src.setStack(ItemStack.EMPTY);
        src.discard();
        check("7c the core floor holds a 10,000 hit with Stone + Ice through a part (the Rift's direct hit on the part, Strain folded in: 12,500; health "
                        + round(titan.getHealth()) + " >= floor " + round(floor) + ")",
                near(amt, 12500.0, 0.5) && titan.getHealth() >= floor - 0.01F && titan.isAlive() && titan.intactCores() == cores, "amount " + amt + ", health " + titan.getHealth());
        // and the real direct hit on a part one HP above the floor: it lands and stops at the floor
        ElementHooks.clearAll();
        titan.setHealth(floor + 1F);
        titan.invulnerableTime = 0;
        final int before = hurtsOf(titan);
        directHit(level, cast(Ability.RIFT, ST, IC), armour);
        check("7c a real direct hit with Stone + Ice on a part one HP above the floor lands and stops at the floor (health " + round(titan.getHealth()) + ", floor " + round(floor) + ")",
                hurtsOf(titan) == before + 1 && near(titan.getHealth(), floor, 0.01) && titan.isAlive() && titan.intactCores() == cores, "hurts " + (hurtsOf(titan) - before) + ", health " + titan.getHealth());
        titan.setHealth(titan.getMaxHealth());
    }

    // ---- 7d. a Rift with Stone ---------------------------------------------------------------------------------------------------

    private Zombie zr;
    private ThrownTitanSpear thrown;

    private List<ThrownTitanSpear> spearsOf(final ServerLevel level) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(SX - 100, level.getMinBuildHeight(), SZ - 100, SX + 200, level.getMaxBuildHeight(), SZ + 200), s -> s.getOwner() == a && !s.isRemoved());
    }

    private int fxOfUse() {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.entityId() == a.getId()) k++;
        return k;
    }

    private void fire(final ServerLevel level, final Ability ability) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - ability.minCharge() - 1);
    }

    private void freshFlow(final ServerLevel level, final double z) {
        SigilSessions.clearAll();
        ElementStatuses.clearAll();
        SpearSkills.clearAll();
        dmg.clear();
        WakingNet.sentForTest.clear();
        stackA = held(a, c1);
        stand(a, SX + 0.5, z);
        a.setHealth(20F);
    }

    private boolean riftStone(final ServerLevel level) throws Exception {
        final double Z = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                freshFlow(level, Z);
                carry(c1, Ability.RIFT, ST);
                zr = zombie(level, SX + 6.5, Z);
                t0 = now(level);
                fire(level, Ability.RIFT);
                final List<ThrownTitanSpear> list = spearsOf(level);
                thrown = list.isEmpty() ? null : list.get(0);
                check("7d a Rift thrown with Stone reads its elements once, at the throw: the spear carries Stone (and saves it), and the cooldown is the single-element 8 s",
                        thrown != null && thrown.elements() == ST.bit() && thrown.saveWithoutId(new CompoundTag()).getInt("Elements") == ST.bit()
                                && thrown.getStack().getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).readyAt(Ability.RIFT) == t0 + 160, thrown == null ? "no spear" : "elements " + thrown.elements());
                ph = 1;
            }
            case 1 -> {
                if (hurtsOf(zr) < 2 && n() < 100) return false;
                final List<Dmg> mine = new ArrayList<>();
                for (Dmg x : dmg) if (x.entity() == zr.getId()) mine.add(x);
                check("7d the direct hit through the real throw is exactly 1.3 x 9 = 11.7 and the burst 1.3 x 14 x 1.12 = 20.384 (Cracked, set after the first)",
                        mine.size() == 2 && near(mine.get(0).amount(), 11.7, 1.0E-3) && near(mine.get(1).amount(), 20.384, 1.0E-3), mine.toString());
                final List<SpearFx> applies = new ArrayList<>();
                for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.ELEMENT_APPLY) applies.add(f);
                check("7d the use sent at most 2 effects: one ELEMENT_APPLY after the burst, naming the target, tagged Stone", fxOfUse() <= 2 && applies.size() == 1 && SpearFx.elementsOf(applies.get(0).seed()) == ST.bit()
                        && applies.get(0).ids().length >= 1 && applies.get(0).ids()[0] == zr.getId(), WakingNet.sentForTest.toString());
                thrown.discard();
                TitanSpears.remint(level.getServer(), c1, null);
                SpearSkills.clearAll();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7e. a Dash with Stone and Earth, then a Wither -----------------------------------------------------------------------------

    private Zombie zp, zBack;
    private Villager villager;
    private Dash.Run dashRun;
    private Vec3 witherBefore;

    private boolean dashFlow(final ServerLevel level) throws Exception {
        final double Z = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                freshFlow(level, Z);
                carry(c1, Ability.DASH, ST, EA);
                zp = zombie(level, SX + 3.5, Z);
                zBack = zombie(level, SX - 1.8, Z);
                villager = EntityType.VILLAGER.create(level);
                villager.moveTo(SX + 5.5, FLOOR + 1, Z + 0.4, 0F, 0F);
                villager.setNoAi(true);
                level.addFreshEntity(villager);
                scrap.add(villager);
                t0 = now(level);
                fire(level, Ability.DASH);
                dashRun = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("7e a Dash with two elements: it runs, and its cooldown is 6 + 2 = 8 s (readyAt = now + 160), the lock as without elements",
                        dashRun != null && ready.readyAt(Ability.DASH) == t0 + 160 && dashRun.cast().mask() == (ST.bit() | EA.bit()), "ready " + ready.readyAt(Ability.DASH) + ", now " + t0);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 7) return false;
                check("7e the path mob took exactly 1.3 x 8 = 10.4 in one hurt, is rooted, and a villager on the path is left alone",
                        hurtsOf(zp) == 1 && near(last(zp).amount(), 10.4, 1.0E-3) && ElementStatuses.isRooted(zp) && hurtsOf(villager) == 0 && !ElementStatuses.isRooted(villager), String.valueOf(last(zp)));
                ph = 2;
            }
            case 2 -> {
                if (now(level) < t0 + 23) return false;
                final List<SpearFx> mine = new ArrayList<>();
                for (SpearFx f : WakingNet.sentForTest) if (f.entityId() == a.getId()) mine.add(f);
                SpearFx apply = null;
                for (SpearFx f : mine) if (f.kind() == SpearFx.ELEMENT_APPLY) apply = f;
                check("7e the snap at tick 20 hit the mob behind for 1.3 x 4 = 5.2 and rooted it", hurtsOf(zBack) == 1 && near(last(zBack).amount(), 5.2, 1.0E-3) && ElementStatuses.isRooted(zBack), String.valueOf(last(zBack)));
                check("7e the use sent exactly 2 effects, DASH and one ELEMENT_APPLY that names both mobs, both tagged Stone + Earth",
                        mine.size() == 2 && mine.get(0).kind() == SpearFx.DASH && apply != null && SpearFx.elementsOf(apply.seed()) == (ST.bit() | EA.bit()) && SpearFx.elementsOf(mine.get(0).seed()) == (ST.bit() | EA.bit())
                                && java.util.Arrays.stream(apply.ids()).anyMatch(i -> i == zp.getId()) && java.util.Arrays.stream(apply.ids()).anyMatch(i -> i == zBack.getId()), mine.toString());
                ph = 3;
            }
            case 3 -> {
                if (now(level) < t0 + 28) return false;
                SpearSkills.clearAll();
                clearScrap();
                ElementStatuses.clearAll();
                dmg.clear();
                carry(c1, Ability.DASH, ST);
                stand(a, SX + 0.5, Z);
                wither = EntityType.WITHER.create(level);
                wither.moveTo(SX + 4.5, FLOOR + 1, Z, 0F, 0F);
                wither.setInvulnerableTicks(0);
                wither.setNoAi(true);
                level.addFreshEntity(wither);
                scrap.add(wither);
                witherBefore = wither.getDeltaMovement();
                t0 = now(level);
                fire(level, Ability.DASH);
                ph = 4;
            }
            case 4 -> {
                if (now(level) < t0 + 8) return false;
                final float armour = (float) wither.getAttributeValue(Attributes.ARMOR);
                final double want = 10.4 - (1F - afterArmor(10.4F, armour) / 10.4F) * (10.4 - 2.4);
                check("7e a boss in the Dash's path: its velocity is unchanged by Strain (the dash's own rule), it took the one hurt of 8 + Stone's 2.4 with the Stone part past its armour (" + round(want) + ")",
                        hurtsOf(wither) >= 1 && near(dmg.stream().filter(x -> x.entity() == wither.getId()).findFirst().get().amount(), want, 1.0E-3) && wither.getDeltaMovement().equals(witherBefore),
                        dmg + " velocity " + vec(wither.getDeltaMovement()) + " vs " + vec(witherBefore));
                SpearSkills.clearAll();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7f. a Volley with Earth and Ice ---------------------------------------------------------------------------------------------

    private Zombie z5, z8;
    private Volley.Run volleyRun;

    private boolean volleyFlow(final ServerLevel level) throws Exception {
        final double Z = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                freshFlow(level, Z);
                carry(c1, Ability.VOLLEY, EA, IC);
                z5 = zombie(level, SX + 5.5, Z);
                z8 = zombie(level, SX + 8.5, Z);
                t0 = now(level);
                fire(level, Ability.VOLLEY);
                volleyRun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("7f a Volley with two elements costs 7 + 2 = 9 s", volleyRun != null && ready.readyAt(Ability.VOLLEY) == t0 + 180, "ready " + ready.readyAt(Ability.VOLLEY) + ", now " + t0);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 30) return false;
                double sum5 = 0, sum8 = 0;
                for (Dmg x : dmg) {
                    if (x.entity() == z5.getId()) sum5 += x.amount();
                    if (x.entity() == z8.getId()) sum8 += x.amount();
                }
                check("7f no damage rider: three shards on the near mob are 3 x 4 = 12 and two on the far one 8, and the Earth + Ice cast made no second hurt",
                        near(sum5, 12.0, 0.01) && near(sum8, 8.0, 0.01) && hurtsOf(z5) == 3 && hurtsOf(z8) == 2, "z5 " + sum5 + " (" + hurtsOf(z5) + "), z8 " + sum8 + " (" + hurtsOf(z8) + ")");
                final ElementTable.Tally t5 = volleyRun.cast().tallyOf(z5.getId());
                check("7f Ice: at most 2 Chill stacks a cast (three shards on one mob give two, no freeze); Earth: at most 1.0 s of root a target per cast (3 shards x 0.5 s)",
                        ElementStatuses.chillStacks(z5) == 2 && ElementStatuses.chillStacks(z8) == 2 && !ElementStatuses.isFrozen(z5) && t5 != null && t5.rootSeconds <= 1.0 + 1.0E-6 && ElementStatuses.isRooted(z5),
                        "chill " + ElementStatuses.chillStacks(z5) + "/" + ElementStatuses.chillStacks(z8) + ", root " + (t5 == null ? "-" : t5.rootSeconds));
                int applies = 0;
                for (SpearFx f : WakingNet.sentForTest) if (f.kind() == SpearFx.ELEMENT_APPLY) applies++;
                check("7f the use sent at most 2 effects: the VOLLEY and one ELEMENT_APPLY", fxOfUse() <= 2 && applies == 1, WakingNet.sentForTest.toString());
                SpearSkills.clearAll();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7g. a Chain with Earth -----------------------------------------------------------------------------------------------------

    private Zombie zc;
    private Chain.Run chainRun;

    private boolean chainFlow(final ServerLevel level) throws Exception {
        final double Z = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                freshFlow(level, Z);
                carry(c1, Ability.CHAIN, EA);
                zc = zombie(level, SX + 12.5, Z, 40.0);
                t0 = now(level);
                fire(level, Ability.CHAIN);
                chainRun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                check("7g a Chain at a mob of 40 health is a PULL", chainRun != null && chainRun.state() == Chain.State.PULL, chainRun == null ? "no run" : chainRun.state().toString());
                ph = 1;
            }
            case 1 -> {
                if (chainRun.endedAt() < 0 && n() < 80) return false;
                check("7g the pulled target took the chain's 4 (no rider), and Earth's root replaced the Slowness II of the pull (rooted, no Slowness)",
                        chainRun.hurtTarget() && hurtsOf(zc) == 1 && near(last(zc).amount(), 4.0, 1.0E-3) && ElementStatuses.isRooted(zc) && !zc.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),
                        "hurt " + chainRun.hurtTarget() + ", " + last(zc) + ", rooted " + ElementStatuses.isRooted(zc) + ", slow " + zc.hasEffect(MobEffects.MOVEMENT_SLOWDOWN));
                SpearFx end = null;
                int mine = 0;
                for (SpearFx f : WakingNet.sentForTest) if (f.entityId() == a.getId()) {
                    mine++;
                    if (f.kind() == SpearFx.CHAIN_END) end = f;
                }
                check("7g the use sent exactly 2 effects; CHAIN_END carries the rooted target and the Earth tag", mine == 2 && end != null && end.ids().length == 1 && end.ids()[0] == zc.getId() && SpearFx.elementsOf(end.seed()) == EA.bit(),
                        String.valueOf(end));
                SpearSkills.clearAll();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7h. a Slam with Sea and Earth -----------------------------------------------------------------------------------------------

    private Zombie zn, zb, zfar;
    private Slam.Run slamRun;

    private boolean slamFlow(final ServerLevel level) throws Exception {
        final double Z = SZ + 30.5;
        switch (ph) {
            case 0 -> {
                freshFlow(level, Z);
                carry(c1, Ability.SLAM, SE, EA);
                zn = zombie(level, SX + 3.5, Z);
                zb = zombie(level, SX + 7.8, Z);
                zfar = zombie(level, SX + 10.8, Z);
                t0 = now(level);
                fire(level, Ability.SLAM);
                slamRun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("7h a Slam with Sea and Earth starts, at 12 + 2 = 14 s", slamRun != null && ready.readyAt(Ability.SLAM) == t0 + 280, "ready " + ready.readyAt(Ability.SLAM) + ", now " + t0);
                ph = 1;
            }
            case 1 -> {
                if (now(level) < t0 + 17) return false;
                a.setOnGround(true);
                ph = 2;
            }
            case 2 -> {
                if (!slamRun.impacted()) return n() > 60;
                mark = tick;
                ph = 3;
            }
            case 3 -> {
                if (tick - mark < 3) return false;
                final double dn = SpearMotion.distanceToBox(zn.getBoundingBox(), a.position());
                final double want = SpearMotion.slamDamage(dn, 0);
                final Dmg band = last(zb);
                check("7h the ring's mob took the slam's damage in one hurt, is rooted for 2.5 s (within 3 blocks) and Soaked", hurtsOf(zn) == 1 && near(last(zn).amount(), want, 1.0E-3) && ElementStatuses.isRooted(zn) && ElementStatuses.isSoaked(zn),
                        "d " + round(dn) + ", took " + last(zn) + ", wanted " + round(want));
                check("7h Sea's band: a mob 7 blocks out (6-8) took 40 % of the edge hit (2.8) as spear_element, is Soaked, was pushed 0.6 outward by hand and is not rooted; one 10 blocks out was left alone",
                        band != null && band.type().equals("spear_element") && near(band.amount(), 2.8, 1.0E-3) && hurtsOf(zb) == 1 && ElementStatuses.isSoaked(zb) && !ElementStatuses.isRooted(zb)
                                && zb.getDeltaMovement().x > 0.4 && zb.getDeltaMovement().x < 0.7 && hurtsOf(zfar) == 0, "band " + band + ", velocity " + vec(zb.getDeltaMovement()));
                SpearFx impact = null;
                int mine = 0;
                for (SpearFx f : WakingNet.sentForTest) if (f.entityId() == a.getId()) {
                    mine++;
                    if (f.kind() == SpearFx.SLAM_IMPACT) impact = f;
                }
                check("7h the use sent exactly 2 effects; SLAM_IMPACT carries the targets (ring and band) and the tag Sea + Earth", mine == 2 && impact != null && impact.ids().length >= 2
                        && java.util.Arrays.stream(impact.ids()).anyMatch(i -> i == zn.getId()) && java.util.Arrays.stream(impact.ids()).anyMatch(i -> i == zb.getId()) && SpearFx.elementsOf(impact.seed()) == (SE.bit() | EA.bit()), String.valueOf(impact));
                SpearSkills.clearAll();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 8. the end ----------------------------------------------------------------------------------------------------------------------

    private boolean theEnd(final ServerLevel level) {
        SigilSessions.clearAll();
        ElementStatuses.clearAll();
        SpearSkills.clearAll();
        clearScrap();
        check("8 end: nothing is left running, no session, no status", SpearSkills.count() == 0 && SigilSessions.sessionCount() == 0 && ElementStatuses.activeCount() == 0, "");
        return true;
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------------------

    private ItemStack held(final FakePlayer p, final TitanSpearLedger.Copy copy) {
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(WakingItems.TITAN_SPEAR.get())) inv.setItem(i, ItemStack.EMPTY);
        final ItemStack stack = TitanSpears.makeStack(p.server, copy);
        inv.setItem(3, stack);
        inv.selected = 3;
        return stack;
    }

    private void giveSigils(final FakePlayer p, final Element el, final int count) {
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(el.sigilItem())) inv.setItem(i, ItemStack.EMPTY);
        if (count > 0) inv.setItem(10 + el.ordinal(), new ItemStack(el.sigilItem(), count));
    }

    private int count(final FakePlayer p, final Element el) {
        int k = 0;
        final var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(el.sigilItem())) k += inv.getItem(i).getCount();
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

    private WakingNet.SigilStateSent lastState(final FakePlayer p) {
        for (int i = WakingNet.stateSentForTest.size() - 1; i >= 0; i--) if (WakingNet.stateSentForTest.get(i).to().equals(p.getUUID())) return WakingNet.stateSentForTest.get(i);
        return null;
    }

    private int fxCount(final byte kind) {
        int k = 0;
        for (SpearFx f : WakingNet.sentForTest) if (f.kind() == kind) k++;
        return k;
    }

    private SpearFx firstFx(final byte kind) {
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
        for (Entity en : scrap) if (!(en instanceof ColossusEntity)) en.discard();
        scrap.clear();
    }

    /** A ServerPlayer that is not a FakePlayer (whose canHarmPlayer is always false), built as FakePlayerFactory builds one, never in the world. */
    private static ServerPlayer plainPlayer(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearsigils:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return ServerPlayer.class.getConstructor(MinecraftServer.class, ServerLevel.class, profileClass, net.minecraft.server.level.ClientInformation.class)
                .newInstance(level.getServer(), level, profile, net.minecraft.server.level.ClientInformation.createDefault());
    }

    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearsigils:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 46; x++) {
            for (int z = SZ - 12; z <= SZ + 40; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private void finish(final ServerLevel level) {
        SpearSkills.clearAll();
        SigilSessions.clearAll();
        ElementStatuses.clearAll();
        TitanSpears.playersForTest.clear();
        WakingNet.sentForTest = null;
        WakingNet.stateSentForTest = null;
        LOG.info(TAG + "RESULT spearsigils: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
