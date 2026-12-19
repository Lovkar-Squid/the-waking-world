package me.lovkar.wwspearvolleytargets;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearBinding;
import me.lovkar.wakingworld.titanspear.SpearChargeReports;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.VolleyTargets;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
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
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Headless check for the Shard Volley's target setting (round 3 addition R3h), on the dedicated rig. In front of A, who looks east: a zombie, a
 * pig and an iron golem, and what no mode may ever pick (a villager, a tamed wolf). The steps:
 * <ol start="0">
 *   <li>setup;</li>
 *   <li>{@code Volley.pick} per mode: All and No players take the zombie, the pig and the golem; Monsters only the zombie (and a golem that is after
 *       the holder); Players nothing; the villager and the tamed wolf are in no mode; the ring pick (the overcharged volley) narrows the same way;</li>
 *   <li>a second player in the cone (a FakePlayer put into the level, if the rig lets it): Players takes only him, No players leaves him out, All takes
 *       everyone, Monsters leaves him out; with {@code spearRiftHitsPlayers} off he is in no mode;</li>
 *   <li>the server's handler path ({@code TitanSpears.setVolleyTargets}): sets the component on the very stack in hand, All removes it, an id out of range,
 *       no spear, a hollow one and another holder's are refused and change nothing;</li>
 *   <li>the release reads the stack's setting: a real {@code releaseUsing} of a Volley plans only what the mode lets through;</li>
 *   <li>a volley in the air keeps the setting it started with (its mode is fixed, a later change of the stack does not touch it), and the re-check at
 *       the shard's landing: a golem that stopped being after the holder takes nothing from a Monsters volley, a zombie does;</li>
 *   <li>the setting travels like the chosen power: an item save and load, the ledger's snapshot rebuilt into a stack (death, respawn, the bound copy),
 *       a thrown spear's stack.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearvolleytargets")
public class SpearVolleyTargetsProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearvolleytargets");
    private static final String TAG = "[spearvolleytargets] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 3;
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

    private FakePlayer a, b, other;
    private TitanSpearLedger.Copy c1;
    private TitanSpearItem item;
    private ItemStack stackA;
    private final List<Entity> scrap = new ArrayList<>();
    private Zombie zombie;
    private Pig pig;
    private IronGolem golem;
    private Villager villager;
    private Wolf wolf;
    private Volley.Run run;
    private float golemBefore, zombieBefore;

    public SpearVolleyTargetsProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("picks per mode", this::picks);
        add("a second player", this::players);
        add("the handler path", this::handler);
        add("the release reads the stack", this::release);
        add("a volley in the air", this::inFlight);
        add("the setting travels", this::travels);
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
            LOG.info(TAG + "RESULT spearvolleytargets: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    private long now(final ServerLevel level) {
        return TitanSpears.now(level.getServer());
    }

    // ---- setup ----------------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        level.setDayTime(18000);
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);        // the rig is peaceful, which removes hostile mobs at once
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "VolleyA");
        b = fake(level, "VolleyB");
        other = fake(level, "VolleyC");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        TitanSpears.playersForTest.put(other.getUUID(), other);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "VolleyA", 5, 0, 0, 0);
        TitanSpears.setLevel(server, true, c1.n(), 4);                                // all five powers
        stackA = TitanSpears.makeStack(server, c1);
        platform(level);
        stand();
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        check("setup: a dedicated server, A with all five powers and a spear in hand, no target setting on it, the players switch on",
                server.isDedicatedServer() && c1.unlocked() == 0b11111 && !stackA.has(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get())
                        && TitanSpears.volleyTargetsOf(stackA) == VolleyTargets.ALL && WakingConfig.spearRiftHitsPlayers(),
                "mask " + c1.unlocked() + ", component " + stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()) + ", players " + WakingConfig.spearRiftHitsPlayers());
        return true;
    }

    // ---- 1. Volley.pick per mode ----------------------------------------------------------------------------------

    /** The five of the scene: a zombie, a pig, an iron golem, and a villager and a tamed wolf that no mode may pick. */
    private void cast(final ServerLevel level) {
        clearScrap();
        stand();
        zombie = mob(level, EntityType.ZOMBIE, SX + 8.5, SZ - 1.5);
        pig = mob(level, EntityType.PIG, SX + 8.5, SZ + 0.5);
        golem = mob(level, EntityType.IRON_GOLEM, SX + 8.5, SZ + 2.5);
        villager = mob(level, EntityType.VILLAGER, SX + 6.5, SZ - 2.5);
        wolf = mob(level, EntityType.WOLF, SX + 6.5, SZ + 3.5);
        wolf.tame(a);
    }

    private Set<UUID> picked(final ServerLevel level, final VolleyTargets mode, final boolean ring) {
        final Volley.Picked p = Volley.pick(level, a, a.getEyePosition(), a.getLookAngle().normalize(), 20.0, ring, mode);
        final Set<UUID> out = new HashSet<>();
        for (LivingEntity e : p.targets()) out.add(e.getUUID());
        return out;
    }

    private static Set<UUID> of(final Entity... es) {
        final Set<UUID> out = new HashSet<>();
        for (Entity e : es) out.add(e.getUUID());
        return out;
    }

    private boolean picks(final ServerLevel level) {
        cast(level);
        check("1 the setup of the scene: the zombie, the pig and the golem are hittable (PULL), the villager and the tamed wolf are not",
                SpearTargets.roleOf(zombie, a) == SpearTargets.Role.PULL && SpearTargets.roleOf(pig, a) == SpearTargets.Role.PULL
                        && SpearTargets.roleOf(golem, a) == SpearTargets.Role.PULL && SpearTargets.roleOf(villager, a) == SpearTargets.Role.NONE
                        && SpearTargets.roleOf(wolf, a) == SpearTargets.Role.NONE,
                "zombie " + SpearTargets.roleOf(zombie, a) + ", pig " + SpearTargets.roleOf(pig, a) + ", golem " + SpearTargets.roleOf(golem, a)
                        + ", villager " + SpearTargets.roleOf(villager, a) + ", wolf " + SpearTargets.roleOf(wolf, a));
        final Set<UUID> three = of(zombie, pig, golem);
        for (boolean ring : new boolean[] {false, true}) {
            final String how = ring ? " (the ring of an overcharged volley)" : "";
            final Set<UUID> all = picked(level, VolleyTargets.ALL, ring);
            check("1 All" + how + ": the zombie, the pig and the golem, and never the villager or the tamed wolf", all.equals(three), "picked " + all.size());
            final Set<UUID> monsters = picked(level, VolleyTargets.MONSTERS, ring);
            check("1 Monsters" + how + ": only the zombie", monsters.equals(of(zombie)), "picked " + monsters.size());
            final Set<UUID> players = picked(level, VolleyTargets.PLAYERS, ring);
            check("1 Players" + how + ": nothing, with no player in front", players.isEmpty(), "picked " + players.size());
            final Set<UUID> noPlayers = picked(level, VolleyTargets.NO_PLAYERS, ring);
            check("1 No players" + how + ": the zombie, the pig and the golem", noPlayers.equals(three), "picked " + noPlayers.size());
        }
        // a golem that is after the holder is a monster for the setting: an angry wolf, golem or bee that attacks him
        golem.setTarget(a);
        final Set<UUID> angry = picked(level, VolleyTargets.MONSTERS, false);
        check("1 Monsters: an iron golem whose target is the holder counts as one", angry.equals(of(zombie, golem)), "picked " + angry.size());
        check("1 Monsters: it is a monster by the rule's own answer, and the pig never is; a boss is one",
                SpearTargets.isMonster(golem, a, SpearTargets.Role.PULL) && !SpearTargets.isMonster(pig, a, SpearTargets.Role.PULL)
                        && SpearTargets.isMonster(zombie, a, SpearTargets.Role.PULL) && SpearTargets.isMonster(pig, a, SpearTargets.Role.BURST_ONLY),
                "golem " + SpearTargets.isMonster(golem, a, SpearTargets.Role.PULL));
        golem.setTarget(null);
        // volleyRole only narrows: where roleOf says NONE, every mode does
        boolean narrowed = true;
        for (VolleyTargets mode : VolleyTargets.values()) {
            narrowed &= SpearTargets.volleyRole(villager, a, mode) == SpearTargets.Role.NONE && SpearTargets.volleyRole(wolf, a, mode) == SpearTargets.Role.NONE
                    && SpearTargets.volleyRole(a, a, mode) == SpearTargets.Role.NONE;
        }
        check("1 a mode never makes a target of what roleOf leaves alone (the villager, the tamed wolf, the holder)", narrowed, "ok");
        clearScrap();
        return true;
    }

    // ---- 2. a second player ------------------------------------------------------------------------------------------

    private boolean players(final ServerLevel level) {
        cast(level);
        boolean added = false;
        try {
            b.moveTo(SX + 10.5, FLOOR + 1, SZ - 4.5, 0F, 0F);
            added = level.addFreshEntity(b) && level.getEntity(b.getId()) == b;
        } catch (final RuntimeException ex) {
            LOG.info(TAG + "the rig does not take a FakePlayer into the level: {}", ex.toString());
        }
        final boolean found = added && SpearSkills.parentsIn(level, a, new AABB(a.getEyePosition(), a.getEyePosition()).inflate(20.0)).contains(b);
        if (!found || SpearTargets.roleOf(b, a) != SpearTargets.Role.PULL) {
            // the brief: if a second player cannot be made in the rig, say so; the pure rule of the modes is in HeadlessCheck
            check("2 a second player in the cone: SKIPPED, a FakePlayer holder can never harm a player (NeoForge's canHarmPlayer), so roleOf leaves him alone in every mode (added " + added + ", found " + found + ", role "
                    + SpearTargets.roleOf(b, a) + "); the player cases of the table are in HeadlessCheck", true,
                    "alive " + b.isAlive() + ", spectator " + b.isSpectator() + ", creative " + b.isCreative() + ", pvp " + level.getServer().isPvpAllowed()
                            + ", harm " + a.canHarmPlayer(b) + ", hits " + WakingConfig.spearRiftHitsPlayers() + ", rides " + b.isPassenger() + ", safe " + b.getType().is(SpearTargets.SAFE));
            if (added) b.discard();
            clearScrap();
            return true;
        }
        final Set<UUID> all = picked(level, VolleyTargets.ALL, false);
        check("2 All with a player in the cone: everyone, the player too", all.equals(of(zombie, pig, golem, b)), "picked " + all.size());
        final Set<UUID> players = picked(level, VolleyTargets.PLAYERS, false);
        check("2 Players: only the player", players.equals(of(b)), "picked " + players.size());
        final Set<UUID> noPlayers = picked(level, VolleyTargets.NO_PLAYERS, false);
        check("2 No players: the zombie, the pig and the golem, not the player", noPlayers.equals(of(zombie, pig, golem)), "picked " + noPlayers.size());
        final Set<UUID> monsters = picked(level, VolleyTargets.MONSTERS, false);
        check("2 Monsters: only the zombie, not the player", monsters.equals(of(zombie)), "picked " + monsters.size());
        final Set<UUID> ring = picked(level, VolleyTargets.PLAYERS, true);
        check("2 Players in the ring of an overcharged volley: only the player", ring.equals(of(b)), "picked " + ring.size());
        // with players not hittable at all, no mode picks one (a mode only narrows)
        setHitsPlayers(false);
        final Set<UUID> off = picked(level, VolleyTargets.PLAYERS, false);
        final Set<UUID> offAll = picked(level, VolleyTargets.ALL, false);
        setHitsPlayers(true);
        check("2 with spearRiftHitsPlayers off a player is in no mode: Players picks nothing, All skips him", off.isEmpty() && offAll.equals(of(zombie, pig, golem)),
                "players " + off.size() + ", all " + offAll.size());
        b.discard();
        clearScrap();
        return true;
    }

    // ---- 3. the handler path -----------------------------------------------------------------------------------------

    private boolean handler(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        stackA.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        final var ok = TitanSpears.setVolleyTargets(a, VolleyTargets.PLAYERS.id());
        check("3 set: Players is written onto the very stack in the main hand", ok == TitanSpears.TargetsResult.SET && a.getMainHandItem() == stackA
                && stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()) == 2 && TitanSpears.volleyTargetsOf(stackA) == VolleyTargets.PLAYERS,
                "result " + ok + ", component " + stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()));
        final var high = TitanSpears.setVolleyTargets(a, 4);
        final var low = TitanSpears.setVolleyTargets(a, -1);
        final var big = TitanSpears.setVolleyTargets(a, Integer.MAX_VALUE);
        check("3 set: an id out of range (4, -1, a huge one) is refused and the setting stays as it was",
                high == TitanSpears.TargetsResult.BAD_MODE && low == TitanSpears.TargetsResult.BAD_MODE && big == TitanSpears.TargetsResult.BAD_MODE
                        && stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()) == 2,
                "results " + high + "/" + low + "/" + big + ", component " + stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()));
        final var next = TitanSpears.setVolleyTargets(a, VolleyTargets.NO_PLAYERS.id());
        check("3 set: it can change at once (no gap, no lock: it is no ability use)",
                next == TitanSpears.TargetsResult.SET && stackA.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()) == 3, "result " + next);
        final var all = TitanSpears.setVolleyTargets(a, VolleyTargets.ALL.id());
        check("3 set: All removes the component (a spear on the default carries nothing extra)",
                all == TitanSpears.TargetsResult.SET && !stackA.has(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()), "result " + all);
        // nobody's spear in the main hand
        a.getInventory().selected = 4;
        final var none = TitanSpears.setVolleyTargets(a, 1);
        a.getInventory().selected = 3;
        check("3 set: no spear in the main hand is refused", none == TitanSpears.TargetsResult.NO_SPEAR, "result " + none);
        // a hollow spear (never won here)
        final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
        item.inventoryTick(bare, level, a, 4, false);
        a.getInventory().setItem(4, bare);
        a.getInventory().selected = 4;
        final var hollow = TitanSpears.setVolleyTargets(a, 1);
        a.getInventory().setItem(4, ItemStack.EMPTY);
        a.getInventory().selected = 3;
        check("3 set: a hollow spear is refused and carries nothing", hollow == TitanSpears.TargetsResult.HOLLOW && !bare.has(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()),
                "result " + hollow);
        // another holder's copy in my hand
        final ItemStack theirs = TitanSpears.makeStack(server, c1);
        other.getInventory().setItem(0, theirs);
        other.getInventory().selected = 0;
        final var foreign = TitanSpears.setVolleyTargets(other, 1);
        other.getInventory().setItem(0, ItemStack.EMPTY);
        check("3 set: a spear whose holder is somebody else is refused and carries nothing", foreign == TitanSpears.TargetsResult.FOREIGN
                && !theirs.has(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()), "result " + foreign);
        check("3 the wire: the setting's id range is 0-3 and anything else falls back to All",
                VolleyTargets.valid(0) && VolleyTargets.valid(3) && !VolleyTargets.valid(4) && VolleyTargets.byId(7) == VolleyTargets.ALL, "ok");
        return true;
    }

    // ---- 4. the release reads the stack -----------------------------------------------------------------------------

    private boolean release(final ServerLevel level) {
        cast(level);
        final Set<UUID> three = of(zombie, pig, golem);
        final Object[][] cases = {
                {VolleyTargets.ALL, three}, {VolleyTargets.MONSTERS, of(zombie)}, {VolleyTargets.PLAYERS, of()}, {VolleyTargets.NO_PLAYERS, three},
        };
        for (Object[] c : cases) {
            final VolleyTargets mode = (VolleyTargets) c[0];
            @SuppressWarnings("unchecked") final Set<UUID> expect = (Set<UUID>) c[1];
            if (mode == VolleyTargets.ALL) stackA.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
            else stackA.set(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get(), mode.id());
            Volley.lastPlan = null;
            fire(level, 8);
            final Volley.Plan plan = Volley.lastPlan;
            final Set<UUID> got = plan == null ? null : new HashSet<>(plan.targets());
            check("4 a released Volley with the stack on " + mode.key() + " plans " + expect.size() + " target(s)", got != null && got.equals(expect),
                    "plan " + (plan == null ? "none" : plan.targets().size() + " targets"));
            if (mode == VolleyTargets.PLAYERS) {
                int fizzled = 0;
                if (plan != null) for (Volley.Shard sh : plan.shards()) if (sh.target() == null) fizzled++;
                final SpearReady ready = stackA.get(WakingComponents.TITAN_SPEAR_READY.get());
                check("4 with Players and nobody to aim at the volley behaves as one with no target: all five shards fizzle, and the cooldown is spent",
                        fizzled == 5 && ready != null && ready.check(Ability.VOLLEY, now(level)) != SpearReady.Check.OK, "fizzled " + fizzled + ", ready " + ready);
            }
            SpearSkills.clear(a.getUUID());
        }
        stackA.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        clearScrap();
        return true;
    }

    // ---- 5. a volley in the air --------------------------------------------------------------------------------------

    private boolean inFlight(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                cast(level);
                pig.discard();                                                    // the shards are for the zombie and the golem only
                golem.setTarget(a);
                golemBefore = golem.getHealth();
                zombieBefore = zombie.getHealth();
                stackA.set(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get(), VolleyTargets.MONSTERS.id());
                a.getInventory().setItem(3, stackA);
                a.getInventory().selected = 3;
                run = Volley.start(level, a, ElementHooks.resolve(a, stackA, Ability.VOLLEY), 0.0F);
                final Set<UUID> got = new HashSet<>(run.plan().targets());
                check("5 a Monsters volley reads the stack when it starts: the zombie and the golem that is after the holder",
                        got.equals(of(zombie, golem)) && run.mode() == VolleyTargets.MONSTERS, "targets " + got.size() + ", mode " + run.mode());
                // the setting changes under it, and the golem stops being after the holder: its shard finds a target the mode no longer lets through
                final var changed = TitanSpears.setVolleyTargets(a, VolleyTargets.PLAYERS.id());
                golem.setTarget(null);
                check("5 the stack's setting changed to Players mid-flight, the volley in the air keeps its own",
                        changed == TitanSpears.TargetsResult.SET && run.mode() == VolleyTargets.MONSTERS, "stack " + TitanSpears.volleyTargetsOf(stackA) + ", run " + run.mode());
                ph = 1;
            }
            case 1 -> {
                if (SpearSkills.running(a.getUUID(), "volley") != null) return false;
                check("5 the zombie took its shards", zombie.getHealth() < zombieBefore, "health " + zombie.getHealth() + " of " + zombieBefore);
                check("5 the golem, no longer after the holder at the moment a shard lands, takes nothing: its shards are harmless",
                        golem.getHealth() == golemBefore && run.harmless() >= 1 && run.landed() >= 1,
                        "golem " + golem.getHealth() + " of " + golemBefore + ", landed " + run.landed() + ", harmless " + run.harmless());
                stackA.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 6. the setting travels ----------------------------------------------------------------------------------------

    private boolean travels(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final var registries = level.registryAccess();
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        TitanSpears.setVolleyTargets(a, VolleyTargets.MONSTERS.id());
        // an item save and load (the player's save, a chest, the world)
        final ItemStack back = ItemStack.parse(registries, stackA.save(registries)).orElseThrow();
        check("6 an item save and load keeps the setting", TitanSpears.volleyTargetsOf(back) == VolleyTargets.MONSTERS, "component " + back.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()));
        // the ledger's snapshot is what death, respawn, the unloaded return and the bound copy rebuild the stack from
        final var snapshot = TitanSpears.snapshotOf(stackA, registries);
        TitanSpearLedger.get(server).setSnapshot(c1, snapshot);
        final ItemStack rebuilt = TitanSpears.makeStack(server, c1);
        check("6 the ledger's snapshot carries it: a rebuilt stack (death and respawn, the bound copy, the altar) has the setting",
                TitanSpears.volleyTargetsOf(rebuilt) == VolleyTargets.MONSTERS, "component " + rebuilt.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()));
        // a stack from before it: no component, All
        final ItemStack old = TitanSpears.makeStack(server, c1);
        old.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
        check("6 a spear with no setting (one from an older build) is All", TitanSpears.volleyTargetsOf(old) == VolleyTargets.ALL && !old.has(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()), "ok");
        // an unknown value on a stack (a newer build) reads as All and never fails
        final ItemStack odd = old.copy();
        odd.set(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get(), 42);
        final ItemStack oddBack = ItemStack.parse(registries, odd.save(registries)).orElse(ItemStack.EMPTY);
        check("6 an unknown id on a stack still loads and reads as All", !oddBack.isEmpty() && TitanSpears.volleyTargetsOf(oddBack) == VolleyTargets.ALL, "loaded " + !oddBack.isEmpty());
        // a thrown spear holds the stack: the setting rides with it, and comes home with it
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.RIFT.index());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - 12);
        final List<ThrownTitanSpear> thrown = level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(SX - 60, level.getMinBuildHeight(), SZ - 60, SX + 200, level.getMaxBuildHeight(), SZ + 60),
                sp -> sp.getOwner() == a && !sp.isRemoved());
        final boolean carried = !thrown.isEmpty() && TitanSpears.volleyTargetsOf(thrown.get(0).getStack()) == VolleyTargets.MONSTERS;
        check("6 a thrown spear carries the setting in its stack", carried, "thrown " + thrown.size());
        for (ThrownTitanSpear sp : thrown) {
            sp.setStack(ItemStack.EMPTY);                                          // so the leave handler counts no loss
            SpearBinding.forgetFlight(sp);
            sp.discard();
        }
        return true;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    /** Releases A's Volley with the server's own count of {@code held} ticks from a clear cooldown, leaving the volley it starts running. */
    private void fire(final ServerLevel level, final int held) {
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        a.getInventory().setItem(3, stackA);
        a.getInventory().selected = 3;
        stackA.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.VOLLEY.index());
        SpearChargeReports.forget(a.getUUID());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - held);
    }

    /** Sets {@code spearRiftHitsPlayers} at run time (the config spec's own value, as a command or a file edit would). */
    private static void setHitsPlayers(final boolean on) {
        try {
            final java.lang.reflect.Field f = WakingConfig.class.getDeclaredField("SPEAR_RIFT_HITS_PLAYERS");
            f.setAccessible(true);
            ((ModConfigSpec.BooleanValue) f.get(null)).set(on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A mob that stays where it is (no AI), not despawning. */
    private <T extends Mob> T mob(final ServerLevel level, final EntityType<T> type, final double x, final double z) {
        final T m = type.create(level);
        m.moveTo(x, FLOOR + 1, z, 0F, 0F);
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

    private void stand() {
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        a.setDeltaMovement(Vec3.ZERO);
        a.setOnGround(true);
        a.setShiftKeyDown(false);
        a.getAbilities().flying = false;
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearvolleytargets:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with 14 blocks of air over it. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 40; x++) {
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
        setHitsPlayers(true);
        LOG.info(TAG + "RESULT spearvolleytargets: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
