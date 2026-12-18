package me.lovkar.wwspearskills;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.item.Waker;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearMotion;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear round 2, chunks W3 (Void Dash and Shard Volley) and W4 (Void Chain and Sky Slam), on
 * the dedicated rig. FakePlayers neither move nor tick (plan 2 section 12.1), so this asserts timelines, damage, states and the
 * ledger - the holder is put where his client would have taken him, and "on the ground" is set by hand; the feel is checked in
 * the game. The steps (docs/PLAN-TITAN-SPEAR-2.md, 4.2 to 4.5, W3 and W4):
 * <ol start="0">
 *   <li>setup;</li>
 *   <li>a dash along a line: zombies at 3 and 6 blocks 20 -> 12, one 2.5 aside, a villager on the line and one far behind
 *       untouched, a hit mob shoved 0.4 sideways and 0.2 up instead of vanilla's knockback, the cooldown and the lock on the
 *       same stack, the holder's velocity never set, the snap on tick 20 exactly for 4 within 2.5 blocks of the start (and a
 *       tug inward), the fall protection until tick 26;</li>
 *   <li>the refusals: busy, a second release, fall-flying, locked, foreign;</li>
 *   <li>a wall 5.0 blocks out: the plan ends 4.7 out or less (4.5, the last free step), the zombie behind the wall is untouched,
 *       a wall in the face is "no room";</li>
 *   <li>a Titan on the path: its parts are met first, its cores keep their damage, it is hurt through its main entity, not moved;</li>
 *   <li>a volley at three zombies 5, 8 and 12 blocks away: 8, 8 and 4, knockback 0.15, nobody behind or behind a wall;</li>
 *   <li>a target dead before its shard lands is harmless; a volley with no target still costs the cooldown;</li>
 *   <li>a shard leaves the target's hurt-immunity as it found it;</li>
 *   <li>a logout mid-dash and a death mid-volley drop the state;</li>
 *   <li>a player's death inside another player's skill tick (his entry leaves the running skills mid-loop) does not stop the server;</li>
 *   <li>a chain at a zombie 12 blocks out: 4, pulled to within 2.5 of the holder by the hook tick + 12, slowed, the full cooldown, the
 *       fall protection until 40 ticks after the end; a spared villager in front does not stop it; a ravager takes 4 and is not moved
 *       (REEL); a Titan's part is REEL to the part's box and its cores keep their damage; a block is a GRAPPLE at the hook point
 *       and it ends within 2 blocks, on sneak, or when the line is blocked; a miss costs 2 seconds;</li>
 *   <li>a slam: no ground within 40 blocks, in water, riding or flying is refused and costs nothing; an impact at box distance
 *       0, 3, 5.5 and 7 deals 14, 10.5, 7.6 and nothing, throws outward, slows, leaves a villager alone, adds the fall bonus,
 *       is 3 blocks wide in water, hurts a Titan through its main entity only and never below the floor of its cores; a death or a logout mid-slam clears it.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearskills")
public class SpearSkillsProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearskills");
    private static final String TAG = "[spearskills] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 700;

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

    private FakePlayer a, b;
    private TitanSpearLedger.Copy c1, c2;
    private TitanSpearItem item;
    private ItemStack stackA, stackB;
    private final List<Entity> scrap = new ArrayList<>();
    private final List<BlockPos> walls = new ArrayList<>();

    private long t0;
    private Dash.Run run;
    private Volley.Run vrun;
    private Zombie z3, z6, zSide, zBehind, zFar, zFront, zBack, z5, z8, z12, zHidden, zA, zB, zOne, zCold;
    private Villager villager;
    private double behindX;
    private ColossusEntity titan;
    private float coresBefore;
    private float titanHealth;
    private float titanFloor, slamDealt;
    private double nearAtFire;
    private Vec3 titanAt;
    private ItemStack held;
    private Zombie zKill, zOther;
    private boolean bRanAtKill;
    private long killedAt = -1;

    public SpearSkillsProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("dash along a line", this::lineDash);
        add("refusals", this::refusals);
        add("dash at a wall", this::wallDash);
        add("dash through a Titan", this::titanDash);
        add("volley at three", this::volleyThree);
        add("volley: a dead target, no target", this::volleyOdd);
        add("shard and hurt-immunity", this::immunity);
        add("logout and death", this::cleanup);
        add("a death inside a skill's tick", this::deathInTick);
        add("chain: a mob pulled in", this::chainPull);
        add("chain: through a spared villager, and a ravager", this::chainHeavy);
        add("chain: a miss", this::chainMiss);
        add("chain: a grapple", this::chainGrapple);
        add("slam: refusals", this::slamRefusals);
        add("slam: an impact", this::slamImpact);
        add("slam: in water, and the fall bonus", this::slamWater);
        add("a Titan: chain and slam", this::titanChainSlam);
        add("slam: death and logout", this::slamCleanup);
        add("nothing left running", this::nothingLeft);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onDeath);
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
            LOG.info(TAG + "RESULT spearskills: FAIL");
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
        a = fake(level, "SkillA");
        b = fake(level, "SkillB");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        TitanSpears.playersForTest.put(b.getUUID(), b);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "SkillA", 5, 0, 0, 0);
        c2 = ledger.claim(true, b.getUUID(), "SkillB", 5, 0, 0, 0);
        TitanSpears.setLevel(server, true, c1.n(), 2);                                // A: Rift, Dash and Volley; B stays at Awakening I
        stackA = TitanSpears.makeStack(server, c1);
        stackB = TitanSpears.makeStack(server, c2);
        platform(level);
        check("setup: a dedicated server, the cooldown numbers of the plan, A at Awakening II (Rift, Dash, Volley), B at I",
                server.isDedicatedServer() && WakingConfig.spearDashCooldown() == 6 && WakingConfig.spearVolleyCooldown() == 7
                        && c1.unlocked() == 0b00111 && c2.unlocked() == 0b00011 && Ability.DASH.fires() && Ability.VOLLEY.fires()
                        && Ability.CHAIN.fires() && Ability.SLAM.fires(),
                "dash " + WakingConfig.spearDashCooldown() + ", volley " + WakingConfig.spearVolleyCooldown() + ", masks " + c1.unlocked() + "/" + c2.unlocked());
        return true;
    }

    // ---- 1. a dash along a line --------------------------------------------------------------------------------------

    private boolean lineDash(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                z3 = mob(level, EntityType.ZOMBIE, SX + 3.5, FLOOR + 1, SZ + 0.5);
                z6 = mob(level, EntityType.ZOMBIE, SX + 6.5, FLOOR + 1, SZ + 0.5);
                zSide = mob(level, EntityType.ZOMBIE, SX + 4.5, FLOOR + 1, SZ + 3.0);
                villager = mob(level, EntityType.VILLAGER, SX + 5.0, FLOOR + 1, SZ + 0.5);
                zBehind = mob(level, EntityType.ZOMBIE, SX - 1.3, FLOOR + 1, SZ + 0.5);
                zFar = mob(level, EntityType.ZOMBIE, SX - 5.0, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.DASH);
                run = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("1 dash: it runs on the server with a plan of 8.0 blocks along +x (a flat, open line), starting at the middle of the body",
                        run != null && Math.abs(run.plan().length() - 8.0) < 1.0E-9 && run.plan().dir().x > 0.999 && Math.abs(run.plan().start().y - (FLOOR + 1.9)) < 0.01,
                        "run " + (run != null) + ", plan " + (run == null ? "-" : run.plan()));
                check("1 dash: the cooldown is on the very stack in the hand: readyAt[Dash] = now + 120, lockUntil = now + 10, the other abilities untouched, no ItemCooldowns",
                        a.getMainHandItem() == stackA && ready.readyAt(Ability.DASH) == t0 + 120 && ready.lockUntil() == t0 + 10 && ready.readyAt(Ability.RIFT) == 0
                                && ready.readyAt(Ability.VOLLEY) == 0 && !a.getCooldowns().isOnCooldown(item),
                        "same stack " + (a.getMainHandItem() == stackA) + ", readyAt " + ready.readyAt() + ", lock " + ready.lockUntil() + ", now " + t0);
                check("1 dash: the server never sets the holder's velocity (his client predicts it)", a.getDeltaMovement().equals(Vec3.ZERO), "velocity " + vec(a.getDeltaMovement()));
                final var useAgain = item.use(level, a, InteractionHand.MAIN_HAND);
                a.stopUsingItem();
                final String why = TitanSpearItem.refusal(level, a, stackA, Ability.DASH);
                check("1 dash: a second use at once is refused as busy (the 10-tick lock) and starts nothing",
                        useAgain.getResult() == InteractionResult.FAIL && "chat.wakingworld.titan_spear.busy".equals(why), "use " + useAgain.getResult() + ", why " + why);
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 1) return false;
                // tick 1 covers 0.5 -> 2.1, which passes 1.1 from the zombie at 3: it is hit now, and its velocity is the plan's shove
                // (0.4 sideways, 0.2 up on top of what it had) and no more: vanilla's 0.4 knockback away from the holder (+x) is undone
                final Vec3 v = z3.getDeltaMovement();
                check("1 dash: on tick 1 the zombie at 3 blocks is hit and shoved 0.4 sideways and 0.2 up, without vanilla's knockback along the path",
                        run.hit().contains(z3.getUUID()) && Math.abs(Math.abs(v.z) - 0.4) < 0.05 && Math.abs(v.x) < 0.05 && v.y > 0.05 && v.y < 0.3,
                        "hit " + run.hit().contains(z3.getUUID()) + ", velocity " + vec(v));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 8) return false;
                check("1 dash: the zombies on the line at 3 and 6 blocks went 20 -> 12, once each",
                        near(z3.getHealth(), 12F) && near(z6.getHealth(), 12F) && run.hit().contains(z3.getUUID()) && run.hit().contains(z6.getUUID()),
                        "z3 " + z3.getHealth() + ", z6 " + z6.getHealth() + ", hit " + run.hit().size());
                check("1 dash: the zombie 2.5 blocks to the side, the villager on the line and the zombies behind the start are untouched",
                        near(zSide.getHealth(), 20F) && near(villager.getHealth(), villager.getMaxHealth()) && near(zBehind.getHealth(), 20F) && near(zFar.getHealth(), 20F),
                        "side " + zSide.getHealth() + ", villager " + villager.getHealth() + ", behind " + zBehind.getHealth() + ", far " + zFar.getHealth());
                final DamageSource src = z3.getLastDamageSource();
                check("1 dash: the blow is a void_dash with the holder as the causing entity",
                        src != null && src.is(SpearDamage.VOID_DASH) && src.getEntity() == a, "source " + (src == null ? "none" : src.type().msgId() + " by " + src.getEntity()));
                check("1 dash: a hit mob is pushed sideways and up (0.4 / 0.2), away from the path, and was moved only because it was hurt",
                        Math.abs(z3.getZ() - (SZ + 0.5)) > 0.02 || z3.getDeltaMovement().y > 0.0 || Math.abs(z3.getDeltaMovement().z) > 0.01,
                        "z3 at z " + z3.getZ() + ", velocity " + vec(z3.getDeltaMovement()));
                check("1 dash: still running; the holder's velocity is still not set", SpearSkills.running(a.getUUID(), "dash") == run && a.getDeltaMovement().equals(Vec3.ZERO),
                        "running " + SpearSkills.running(a.getUUID(), "dash"));
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 19) return false;
                behindX = zBehind.getX();
                check("1 dash: on tick 19 the zombie 1.8 blocks behind the start (1.5 from it) has taken nothing", near(zBehind.getHealth(), 20F), "health " + zBehind.getHealth());
                ph = 4;
            }
            case 4 -> {
                if (now < t0 + 20) return false;
                final Vec3 v = zBehind.getDeltaMovement();
                check("1 snap: on tick 20 exactly the rift behind snaps shut: the zombie 1.5 from the start took 4 (20 -> 16) and is tugged 0.3 towards it (+x), not knocked away",
                        near(zBehind.getHealth(), 16F) && v.x > 0.2 && v.x < 0.4, "health " + zBehind.getHealth() + ", velocity " + vec(v));
                ph = 5;
            }
            case 5 -> {
                if (now < t0 + 23) return false;
                check("1 snap: the tug moved the zombie towards the start (+x)", zBehind.getX() - behindX > 0.05, "moved x by " + round(zBehind.getX() - behindX));
                check("1 snap: the zombie 5 blocks behind the start is outside the 2.5 blocks and untouched", near(zFar.getHealth(), 20F), "health " + zFar.getHealth());
                check("1 snap: the zombies the dash hurt are not hurt again by it (3 and 6 blocks out, still 12)", near(z3.getHealth(), 12F) && near(z6.getHealth(), 12F),
                        "z3 " + z3.getHealth() + ", z6 " + z6.getHealth());
                final LivingFallEvent fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("1 fall: while the dash has not landed (round 3: the protection runs until he does, not to tick 26) the holder's fall damage is cancelled, and the run stays",
                        fall.isCanceled() && SpearSkills.running(a.getUUID(), "dash") == run, "cancelled " + fall.isCanceled() + " at tick " + (now - t0));
                ph = 6;
            }
            case 6 -> {
                if (now < t0 + 28) return false;
                final LivingFallEvent fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("1 fall: past round 2's tick 26 he has still not touched down: still cancelled, and the run is still there", fall.isCanceled() && SpearSkills.running(a.getUUID(), "dash") == run,
                        "cancelled " + fall.isCanceled() + ", running " + SpearSkills.any(a.getUUID()));
                a.setOnGround(true);
                ph = 7;
            }
            case 7 -> {
                if (now < t0 + 32) return false;
                final LivingFallEvent fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("1 fall: three ticks after he lands the run is gone and a fall hurts as usual", !fall.isCanceled() && !SpearSkills.any(a.getUUID()) && run.landedAt() >= 28,
                        "cancelled " + fall.isCanceled() + ", running " + SpearSkills.any(a.getUUID()) + ", landed at " + run.landedAt());
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 2. the refusals ---------------------------------------------------------------------------------------------

    private boolean refusals(final ServerLevel level) {
        final long now = now(level);
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        stand(a, SX + 0.5, SZ + 0.5, -90F);
        a.startFallFlying();
        final String glide = TitanSpearItem.refusal(level, a, stackA, Ability.DASH);
        a.stopFallFlying();
        check("2 refused: a Dash while fall-flying (or riding) is refused with its own action-bar line, a Volley is not",
                "chat.wakingworld.titan_spear.riding".equals(glide) && TitanSpearItem.refusal(level, a, stackA, Ability.DASH) == null,
                "glide " + glide + ", after " + TitanSpearItem.refusal(level, a, stackA, Ability.DASH));
        final String locked = TitanSpearItem.refusal(level, b, stackB, Ability.VOLLEY);
        final String lockedChain = TitanSpearItem.refusal(level, a, stackA, Ability.CHAIN);
        check("2 refused: the Volley is locked at Awakening I, the Chain is locked at Awakening II (it comes with III)", "chat.wakingworld.titan_spear.locked".equals(locked)
                && "chat.wakingworld.titan_spear.locked".equals(lockedChain), "volley for B " + locked + ", chain for A " + lockedChain);
        final String foreign = TitanSpearItem.refusal(level, a, stackB, Ability.DASH);
        check("2 refused: somebody else's spear does not know the hand", "chat.wakingworld.titan_spear.foreign".equals(foreign), "why " + foreign);
        // a release that is refused starts nothing, writes nothing and tells the holder's client to stop (the ABORT must go through for a FakePlayer too)
        stackB.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.VOLLEY.index());
        stand(b, SX + 0.5, SZ + 0.5, -90F);
        b.getInventory().setItem(3, stackB);
        b.getInventory().selected = 3;
        final Object planBefore = Volley.lastPlan;
        item.releaseUsing(stackB, level, b, TitanSpearItem.USE_DURATION - 20);
        check("2 refused: a locked Volley released starts no volley and writes no cooldown", Volley.lastPlan == planBefore && !SpearSkills.any(b.getUUID())
                && !stackB.has(WakingComponents.TITAN_SPEAR_READY.get()), "plan changed " + (Volley.lastPlan != planBefore) + ", ready " + stackB.get(WakingComponents.TITAN_SPEAR_READY.get()));
        stackB.remove(WakingComponents.TITAN_SPEAR_ABILITY.get());
        b.getInventory().setItem(3, ItemStack.EMPTY);
        // a dash released while the lock runs: refused, one run only, the cooldown not written again
        t0 = now;
        fire(level, a, stackA, Ability.DASH);
        final SpearReady first = stackA.get(WakingComponents.TITAN_SPEAR_READY.get());
        item.releaseUsing(stackA, level, a, TitanSpearItem.USE_DURATION - Ability.DASH.minCharge());
        final SpearReady second = stackA.get(WakingComponents.TITAN_SPEAR_READY.get());
        check("2 refused: a second Dash release while the lock runs is refused: one run, the stack's cooldown as the first release wrote it",
                SpearSkills.of(a.getUUID()).stream().filter(s -> s.name().equals("dash")).count() == 1 && first.equals(second) && first.readyAt(Ability.DASH) == t0 + 120,
                "runs " + SpearSkills.of(a.getUUID()).size() + ", first " + first.readyAt(Ability.DASH) + ", second " + second.readyAt(Ability.DASH));
        SpearSkills.clear(a.getUUID());
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        return true;
    }

    // ---- 3. a dash at a wall -----------------------------------------------------------------------------------------

    private boolean wallDash(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                for (int z = SZ - 3; z <= SZ + 3; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) wall(level, SX + 5, y, z);
                stand(a, SX, SZ + 0.5, -90F);                                       // the wall's face is 5.0 blocks from the start
                zFront = mob(level, EntityType.ZOMBIE, SX + 3.5, FLOOR + 1, SZ + 0.5);
                zBack = mob(level, EntityType.ZOMBIE, SX + 6.5, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.DASH);
                run = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                final double length = run == null ? -1 : run.plan().length();
                // the box (0.3 either side of the middle) may go 4.7, and the 0.25-block sweep stops at the last free step: 4.5
                check("3 wall: a wall whose face is 5.0 blocks out ends the plan 4.7 blocks out or less, at the last free 0.25 step (4.5)",
                        run != null && length <= 4.7 && length >= 4.45, "plan length " + round(length));
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 8) return false;
                check("3 wall: the zombie in front of the wall took the blow (20 -> 12), the zombie behind the wall is untouched",
                        near(zFront.getHealth(), 12F) && near(zBack.getHealth(), 20F), "front " + zFront.getHealth() + ", behind the wall " + zBack.getHealth());
                SpearSkills.clear(a.getUUID());
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                // a wall in the face: no room to dash, nothing spent
                stand(a, SX + 4.5, SZ + 0.5, -90F);
                final Dash.Plan before = Dash.lastPlan;
                fire(level, a, stackA, Ability.DASH);
                check("3 no room: with the wall right in front (plan under 1 block) the release is refused: no dash, no cooldown, no lock",
                        !SpearSkills.any(a.getUUID()) && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()) && Dash.lastPlan == before,
                        "running " + SpearSkills.any(a.getUUID()) + ", ready " + stackA.get(WakingComponents.TITAN_SPEAR_READY.get()) + ", plan " + Dash.plan(level, a));
                clearWalls(level);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4. a dash through a Titan -----------------------------------------------------------------------------------

    private boolean titanDash(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                final BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX + 24, 0, SZ + 8));
                final Vec3 at = new Vec3(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                titan = Waker.wakeAt(level, at.add(-20, 0, 0), Rites.palette("titan"), Rites.height("titan"), at);
                if (titan == null) throw new IllegalStateException("no Titan");
                titan.setWake(0);
                clearGoals(titan);
                scrap.add(titan);
                ph = 1;
            }
            case 1 -> {
                if (n() < 20) return false;
                // the part that stands on the line at chest height, nearest to the -x side of the platform
                PartEntity<?> best = null;
                final double y = FLOOR + 1.9;
                for (PartEntity<?> p : titan.getParts()) {
                    final AABB box = p.getBoundingBox();
                    if (box.minY <= y && box.maxY >= y && box.minX - 6.0 >= SX - 12 && box.maxX <= SX + 44
                            && (best == null || box.minX < best.getBoundingBox().minX)) best = p;
                }
                if (best == null) throw new IllegalStateException("no Titan part stands at chest height on the platform: " + titan.getParts().length + " parts");
                final AABB box = best.getBoundingBox();
                coresBefore = coreSum();
                titanHealth = titan.getHealth();
                titanAt = titan.position();
                titan.invulnerableTime = 0;
                stand(a, box.minX - 5.0, box.getCenter().z, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                final boolean ownBox = titan.getBoundingBox().intersects(new AABB(a.getX() - 0.5, FLOOR + 1.0, a.getZ() - 0.5, a.getX() + 8.5, FLOOR + 2.8, a.getZ() + 0.5));
                fire(level, a, stackA, Ability.DASH);
                run = (Dash.Run) SpearSkills.running(a.getUUID(), "dash");
                check("4 titan: the dash starts 5 blocks short of a part of the Titan that stands on the line (the Titan's own box is not in the way: " + !ownBox + ")",
                        run != null && !ownBox, "plan " + (run == null ? "-" : run.plan()) + ", part " + best.getBoundingBox());
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 8) return false;
                final TitanSpears.Dealt dealt = titan.spearDamage().get(a.getUUID());
                final Vec3 dm = titan.getDeltaMovement();
                check("4 titan: a part on the path counts as its parent: the Titan was hurt once (through the main entity), the damage is credited to the holder",
                        run.hit().contains(titan.getUUID()) && titan.getHealth() < titanHealth && dealt != null && dealt.damage() > 0,
                        "hit " + run.hit().contains(titan.getUUID()) + ", health " + round(titanHealth) + " -> " + round(titan.getHealth()) + ", credit " + (dealt == null ? "none" : round(dealt.damage())));
                check("4 titan: the cores took nothing (a part's path hit leaves coreDamage unchanged), the Titan was not moved",
                        coreSum() == coresBefore && titan.position().distanceTo(titanAt) < 0.05 && Math.abs(dm.x) < 0.05 && Math.abs(dm.z) < 0.05,
                        "cores " + coresBefore + " -> " + coreSum() + ", moved " + round(titan.position().distanceTo(titanAt)) + ", velocity " + vec(dm));
                SpearSkills.clear(a.getUUID());
                titan.discard();
                // the Titan's wake throws rubble that is still falling when the next step starts (a landing stone once took 1 off
                // a volley's zombie): it goes, and the platform is laid again in case some landed on it or the wake dug into it
                for (Entity en : level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class,
                        new AABB(SX - 48, FLOOR - 32, SZ - 48, SX + 96, FLOOR + 96, SZ + 96))) en.discard();
                platform(level);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 5. a volley at three ----------------------------------------------------------------------------------------

    private boolean volleyThree(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                z5 = mob(level, EntityType.ZOMBIE, SX + 5.5, FLOOR + 1, SZ + 0.5);
                z8 = mob(level, EntityType.ZOMBIE, SX + 8.5, FLOOR + 1, SZ + 3.0);
                z12 = mob(level, EntityType.ZOMBIE, SX + 12.5, FLOOR + 1, SZ - 3.5);
                zBehind = mob(level, EntityType.ZOMBIE, SX - 3.5, FLOOR + 1, SZ + 0.5);
                zHidden = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, SZ - 1.0);
                wall(level, SX + 7, FLOOR + 1, SZ - 1);
                wall(level, SX + 7, FLOOR + 2, SZ - 1);
                wall(level, SX + 7, FLOOR + 3, SZ - 1);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                vrun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                final Volley.Plan plan = Volley.lastPlan;
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("5 volley: three targets, nearest first (5, 8 and 12 blocks); the zombie behind the player (outside the cone) and the one behind a wall (no line of sight) are not picked",
                        vrun != null && plan.targets().equals(List.of(z5.getUUID(), z8.getUUID(), z12.getUUID())), "targets " + (plan == null ? "-" : plan.targets().size()));
                final List<UUID> expect = List.of(z5.getUUID(), z8.getUUID(), z12.getUUID(), z5.getUUID(), z8.getUUID());
                final List<UUID> got = new ArrayList<>();
                for (Volley.Shard s : plan.shards()) got.add(s.target());
                final List<Integer> waves = new ArrayList<>();
                for (Volley.Shard s : plan.shards()) waves.add(s.wave());
                check("5 volley: shard s goes to target s mod 3 (5, 8, 12, 5, 8), in waves 0, 0, 4, 4, 8", got.equals(expect) && waves.equals(List.of(0, 0, 4, 4, 8)), "targets " + got.size() + ", waves " + waves);
                check("5 volley: the cooldown is on the very stack in the hand: readyAt[Volley] = now + 140, lockUntil = now + 10, the other abilities untouched",
                        a.getMainHandItem() == stackA && ready.readyAt(Ability.VOLLEY) == t0 + 140 && ready.lockUntil() == t0 + 10 && ready.readyAt(Ability.DASH) == 0 && ready.readyAt(Ability.RIFT) == 0,
                        "readyAt " + ready.readyAt() + ", lock " + ready.lockUntil() + ", now " + t0);
                check("5 volley: nothing lands in the tick of the release (the first shard needs at least 4 ticks)", near(z5.getHealth(), 20F) && near(z8.getHealth(), 20F), "z5 " + z5.getHealth());
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + Volley.lastPlan.shards().get(0).hitTick()) return false;
                final Vec3 v = z5.getDeltaMovement();
                check("5 volley: the first shard lands on its tick (-4) with knockback 0.15 away from the holder (+x), not vanilla's 0.4 and its hop",
                        near(z5.getHealth(), 16F) && v.x > 0.1 && v.x < 0.2 && Math.abs(v.z) < 0.05 && v.y < 0.05,
                        "tick " + (now - t0) + ", z5 " + z5.getHealth() + ", velocity " + vec(v));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 17) return false;
                check("5 volley: the shards dealt 8, 8 and 4 (two to the zombie at 5 blocks, two to the one at 8, one to the one at 12): 20 -> 12, 12, 16",
                        near(z5.getHealth(), 12F) && near(z8.getHealth(), 12F) && near(z12.getHealth(), 16F) && vrun.landed() == 5,
                        "z5 " + z5.getHealth() + ", z8 " + z8.getHealth() + ", z12 " + z12.getHealth() + ", landed " + vrun.landed());
                check("5 volley: the zombie behind the player and the one behind the wall are untouched", near(zBehind.getHealth(), 20F) && near(zHidden.getHealth(), 20F),
                        "behind " + zBehind.getHealth() + ", hidden " + zHidden.getHealth());
                final DamageSource src = z5.getLastDamageSource();
                check("5 volley: the blow is a void_shard with the holder as the causing entity", src != null && src.is(SpearDamage.VOID_SHARD) && src.getEntity() == a,
                        "source " + (src == null ? "none" : src.type().msgId()));
                check("5 volley: the volley is over on its own (its last shard landed on tick 15 or so)", !SpearSkills.any(a.getUUID()), "running " + SpearSkills.of(a.getUUID()).size());
                clearWalls(level);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 6. a dead target, no target ---------------------------------------------------------------------------------

    private boolean volleyOdd(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zA = mob(level, EntityType.ZOMBIE, SX + 5.5, FLOOR + 1, SZ + 0.5);
                zB = mob(level, EntityType.ZOMBIE, SX + 8.5, FLOOR + 1, SZ + 2.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                vrun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                zA.kill();
                check("6 dead target: the nearest zombie is killed after the volley was planned (three of the five shards were its)", zA.isDeadOrDying() && vrun != null, "dead " + zA.isDeadOrDying());
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 17) return false;
                check("6 dead target: its shards are harmless (nothing thrown, nothing else hit); the other zombie took its two (20 -> 12)",
                        vrun.harmless() == 3 && vrun.landed() == 2 && near(zB.getHealth(), 12F), "harmless " + vrun.harmless() + ", landed " + vrun.landed() + ", zB " + zB.getHealth());
                clearScrap();
                SpearSkills.clear(a.getUUID());
                ph = 2;
            }
            case 2 -> {
                // nobody in the cone: a zombie 90 degrees to the side is not a target, and is left alone
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zCold = mob(level, EntityType.ZOMBIE, SX + 0.5, FLOOR + 1, SZ + 5.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                vrun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("6 no target: a volley with nothing in the cone still costs the cooldown (readyAt[Volley] = now + 140, the lock) and plans five fizzling shards",
                        vrun != null && vrun.plan().targets().isEmpty() && ready.readyAt(Ability.VOLLEY) == t0 + 140 && ready.lockUntil() == t0 + 10
                                && vrun.plan().shards().stream().allMatch(s -> s.target() == null),
                        "targets " + (vrun == null ? "-" : vrun.plan().targets().size()) + ", readyAt " + ready.readyAt(Ability.VOLLEY) + ", now " + t0);
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 22) return false;
                check("6 no target: all five shards fizzled, nobody was hurt, the volley ended by itself",
                        vrun.fizzled() == 5 && vrun.landed() == 0 && near(zCold.getHealth(), 20F) && !SpearSkills.any(a.getUUID()),
                        "fizzled " + vrun.fizzled() + ", landed " + vrun.landed() + ", bystander " + zCold.getHealth());
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7. a shard and hurt-immunity --------------------------------------------------------------------------------

    private boolean immunity(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                zOne = mob(level, EntityType.ZOMBIE, SX + 4.5, FLOOR + 1, SZ + 20.5);
                zOne.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                zOne.setHealth(100F);
                final DamageSource shard = SpearDamage.of(level, SpearDamage.VOID_SHARD, a, a);
                // the control: a plain hurt of a bypasses_cooldown type does reset the immunity (which is why the shard puts it back)
                zOne.invulnerableTime = 0;
                zOne.hurt(shard, 4F);
                final int plain = zOne.invulnerableTime;
                // the shard's own hurt: with the target mid-immunity (15 ticks left, 6 held) ...
                zOne.setHealth(100F);
                zOne.invulnerableTime = 15;
                SpearSkills.setLastHurt(zOne, 6F);
                final boolean did = SpearSkills.hurtKeepingImmunity(zOne, shard, 4F);
                check("7 immunity: a shard lands through hurt-immunity (-4) and leaves both invulnerableTime (15) and lastHurt (6) as it found them; a plain hurt of the type would have set 20",
                        plain == 20 && did && near(zOne.getHealth(), 96F) && zOne.invulnerableTime == 15 && SpearSkills.lastHurt(zOne) == 6F,
                        "plain " + plain + ", did " + did + ", health " + zOne.getHealth() + ", invulnerableTime " + zOne.invulnerableTime + ", lastHurt " + SpearSkills.lastHurt(zOne));
                // ... and with none running, none is left running
                zOne.invulnerableTime = 0;
                SpearSkills.setLastHurt(zOne, 0F);
                final boolean did2 = SpearSkills.hurtKeepingImmunity(zOne, shard, 4F);
                check("7 immunity: with no immunity running, none is started (invulnerableTime 0, lastHurt 0 after the shard)",
                        did2 && zOne.invulnerableTime == 0 && SpearSkills.lastHurt(zOne) == 0F, "did " + did2 + ", invulnerableTime " + zOne.invulnerableTime + ", lastHurt " + SpearSkills.lastHurt(zOne));
                // a whole volley at that one zombie: three shards, and it ends with no immunity of the shards' making
                zOne.teleportTo(SX + 5.5, FLOOR + 1, SZ + 0.5);
                zOne.setHealth(100F);
                zOne.invulnerableTime = 0;
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                vrun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 15) return false;
                check("7 immunity: a volley of three shards on one zombie: 100 -> 88, and it is left with no hurt-immunity at all (nothing to refund, nothing stacked)",
                        vrun.landed() == 3 && near(zOne.getHealth(), 88F) && zOne.invulnerableTime == 0 && SpearSkills.lastHurt(zOne) == 0F,
                        "landed " + vrun.landed() + ", health " + zOne.getHealth() + ", invulnerableTime " + zOne.invulnerableTime + ", lastHurt " + SpearSkills.lastHurt(zOne));
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 8. logout and death -----------------------------------------------------------------------------------------

    private boolean cleanup(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                z3 = mob(level, EntityType.ZOMBIE, SX + 3.5, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.DASH);
                final boolean running = SpearSkills.any(a.getUUID());
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(a));
                check("8 logout: a dash running when its holder logs out is dropped at once", running && !SpearSkills.any(a.getUUID()), "running before " + running + ", after " + SpearSkills.any(a.getUUID()));
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 8) return false;
                check("8 logout: and it hurts nobody afterwards (the zombie on the line is still at 20)", near(z3.getHealth(), 20F), "health " + z3.getHealth());
                clearScrap();
                ph = 2;
            }
            case 2 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                z5 = mob(level, EntityType.ZOMBIE, SX + 5.5, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                final boolean running = SpearSkills.any(a.getUUID());
                SpearSkills.onDeath(new LivingDeathEvent(a, level.damageSources().generic()));
                check("8 death: a volley running when its holder dies is dropped at once", running && !SpearSkills.any(a.getUUID()), "running before " + running + ", after " + SpearSkills.any(a.getUUID()));
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 12) return false;
                check("8 death: and its shards hurt nobody afterwards (the zombie in the cone is still at 20)", near(z5.getHealth(), 20F), "health " + z5.getHealth());
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 9. a death inside a skill's tick ----------------------------------------------------------------------------

    /**
     * When the marked zombie dies, B dies with it, as far as the skills know: what a player's death in the middle of somebody
     * else's skill tick does (A's shard killing B in PvP, or thorns killing a holder). His entry leaves the running skills
     * while the server is ticking them; before the review fix that threw a ConcurrentModificationException out of the server
     * tick, which stops the server.
     */
    private void onDeath(final LivingDeathEvent event) {
        if (zKill == null || event.getEntity() != zKill || b == null) return;
        bRanAtKill = SpearSkills.any(b.getUUID());
        killedAt = now((ServerLevel) zKill.level());
        SpearSkills.onDeath(new LivingDeathEvent(b, event.getSource()));
    }

    private boolean deathInTick(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                // B dashes along an empty line far from A, so his dash is still running when A's volley ends
                stand(b, SX + 0.5, SZ + 30.5, -90F);
                stackB.remove(WakingComponents.TITAN_SPEAR_READY.get());
                fire(level, b, stackB, Ability.DASH);
                // A's volley at two zombies: shards 0, 2, 4 to the near one (12 health: the last shard, the volley's last, kills it), 1 and 3 to the other
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zKill = mob(level, EntityType.ZOMBIE, SX + 5.5, FLOOR + 1, SZ + 0.5);
                zKill.setHealth(12F);
                zOther = mob(level, EntityType.ZOMBIE, SX + 8.5, FLOOR + 1, SZ + 3.0);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.VOLLEY);
                vrun = (Volley.Run) SpearSkills.running(a.getUUID(), "volley");
                final Volley.Plan plan = Volley.lastPlan;
                int last = 0;
                for (Volley.Shard sh : plan.shards()) last = Math.max(last, sh.hitTick());
                final Volley.Shard fifth = plan.shards().get(4);
                check("9 setup: B's dash runs; A's volley gives shards 0, 2, 4 to the near zombie, and the fifth shard (its killing one) is the volley's last",
                        SpearSkills.running(b.getUUID(), "dash") != null && vrun != null && zKill.getUUID().equals(fifth.target())
                                && zKill.getUUID().equals(plan.shards().get(0).target()) && zKill.getUUID().equals(plan.shards().get(2).target()) && fifth.hitTick() == last,
                        "b running " + SpearSkills.any(b.getUUID()) + ", fifth to " + fifth.target() + " on " + fifth.hitTick() + ", last " + last);
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 20) return false;
                check("9 death in a tick: the last shard killed the near zombie on the volley's last tick, B's dash was running then and is gone now,"
                                + " A's volley ended, and the server kept ticking",
                        zKill.isDeadOrDying() && bRanAtKill && killedAt == t0 + Volley.lastPlan.shards().get(4).hitTick() && !SpearSkills.any(b.getUUID())
                                && !SpearSkills.any(a.getUUID()) && vrun.landed() == 5,
                        "dead " + zKill.isDeadOrDying() + ", b ran " + bRanAtKill + ", killed on " + (killedAt - t0) + ", b running " + SpearSkills.any(b.getUUID())
                                + ", a running " + SpearSkills.any(a.getUUID()) + ", landed " + vrun.landed());
                zKill = null;
                b.getInventory().setItem(3, ItemStack.EMPTY);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 10. Void Chain: a mob pulled in --------------------------------------------------------------------------------

    private Chain.Run crun;
    private int th;
    private Zombie zD0, zD3, zDneg, zD55, zD7;
    private final double[] dBefore = new double[5];
    private Ravager ravager;
    private Villager bystander;
    private Slam.Run srun;
    private Vec3 observed = Vec3.ZERO;

    private boolean chainPull(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                TitanSpears.setLevel(level.getServer(), true, c1.n(), 4);              // A: all five abilities from here on
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                z12 = mob(level, EntityType.ZOMBIE, SX + 12.5, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                th = crun == null ? 0 : crun.plan().hookTick();
                check("10 chain: the ray finds the zombie 12 blocks out (11.4 to the front of its box): a PULL, hook tick ceil(11.4 / 2.5) = 5",
                        crun != null && crun.state() == Chain.State.PULL && Math.abs(crun.plan().distance() - 11.4) < 0.06 && th == 5 && z12.getUUID().equals(crun.plan().target()),
                        "state " + (crun == null ? "-" : crun.state()) + ", distance " + (crun == null ? "-" : round(crun.plan().distance())) + ", th " + th);
                check("10 chain: a hit costs the full cooldown, on the very stack in the hand: readyAt[Chain] = now + 160, lockUntil = now + 10, the others untouched",
                        a.getMainHandItem() == stackA && ready.readyAt(Ability.CHAIN) == t0 + 160 && ready.lockUntil() == t0 + 10 && ready.readyAt(Ability.DASH) == 0
                                && ready.readyAt(Ability.SLAM) == 0 && !a.getCooldowns().isOnCooldown(item),
                        "readyAt " + ready.readyAt() + ", lock " + ready.lockUntil() + ", now " + t0);
                check("10 chain: the server never sets the holder's velocity, and the chain is moving", a.getDeltaMovement().equals(Vec3.ZERO) && crun.moving(),
                        "velocity " + vec(a.getDeltaMovement()));
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + th - 1) return false;
                check("10 chain: before the hook lands nothing has been hurt or moved", near(z12.getHealth(), 20F) && z12.getDeltaMovement().horizontalDistance() < 0.05,
                        "health " + z12.getHealth() + ", velocity " + vec(z12.getDeltaMovement()));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + th) return false;
                final DamageSource src = z12.getLastDamageSource();
                check("10 chain: on the hook tick the zombie takes 4 (20 -> 16), a void_chain with the holder as the causing entity",
                        near(z12.getHealth(), 16F) && src != null && src.is(SpearDamage.VOID_CHAIN) && src.getEntity() == a && crun.hurtTarget(),
                        "health " + z12.getHealth() + ", source " + (src == null ? "none" : src.type().msgId()));
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + th + 12) return false;
                final double d = a.position().distanceTo(z12.position());
                check("10 chain: by the hook tick + 12 the zombie is within 2.5 blocks of the holder (it was 12 away), and still 16 health (one hit only)",
                        d <= 2.5 && d >= 0.5 && near(z12.getHealth(), 16F), "distance " + round(d) + ", health " + z12.getHealth() + ", pulled " + crun.pulled());
                final var slow = z12.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                check("10 chain: the pull is over (12 ticks at most) and the zombie is Slowness II for 30 ticks", slow != null && slow.getAmplifier() == 1 && slow.getDuration() > 0 && slow.getDuration() <= 30
                        && crun.endedAt() >= 0 && crun.endedAt() <= th + 12 && !crun.moving(), "effect " + slow + ", ended at " + crun.endedAt());
                ph = 4;
            }
            case 4 -> {
                final float before = a.getHealth();
                final boolean hurt = a.causeFallDamage(12F, 1F, level.damageSources().fall());
                final LivingFallEvent fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("10 fall: the state has ended but the protection runs 40 ticks more: causeFallDamage deals nothing and the fall event is cancelled",
                        !hurt && a.getHealth() == before && fall.isCanceled(), "causeFallDamage " + hurt + ", health " + before + " -> " + a.getHealth() + ", cancelled " + fall.isCanceled());
                ph = 5;
            }
            case 5 -> {
                if (now < t0 + crun.endedAt() + 41) return false;
                final LivingFallEvent fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                final boolean hurt = a.causeFallDamage(12F, 1F, level.damageSources().fall());
                check("10 fall: 41 ticks after the end the protection is gone and the skill is dropped: a fall counts again", !fall.isCanceled() && hurt && !SpearSkills.any(a.getUUID()),
                        "cancelled " + fall.isCanceled() + ", causeFallDamage " + hurt + ", running " + SpearSkills.any(a.getUUID()));
                a.setHealth(a.getMaxHealth());
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 11. through a spared villager, and a ravager -----------------------------------------------------------------------------

    private boolean chainHeavy(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                // golems are hit since round 3 (plan 3 section 3.5), so the spared bystander is a villager (AI on, nothing to do: only a pull could move it)
                bystander = mob(level, EntityType.VILLAGER, SX + 5.5, FLOOR + 1, SZ + 0.5);
                bystander.getBrain().removeAllBehaviors();
                z12 = mob(level, EntityType.ZOMBIE, SX + 12.5, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                th = crun == null ? 0 : crun.plan().hookTick();
                check("11 villager: a spared villager 5 blocks in front does not stop the chain: it reaches the zombie behind it (a PULL on the zombie)",
                        crun != null && crun.state() == Chain.State.PULL && z12.getUUID().equals(crun.plan().target()), "state " + (crun == null ? "-" : crun.state() + " on " + crun.plan().targetId()));
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + th) return false;
                check("11 villager: the zombie took 4, the villager nothing", near(z12.getHealth(), 16F) && near(bystander.getHealth(), bystander.getMaxHealth()),
                        "zombie " + z12.getHealth() + ", villager " + bystander.getHealth());
                SpearSkills.clear(a.getUUID());
                bystander.discard();
                z12.discard();
                // a ravager 8 blocks out: 100 health, so it is not pulled: the state is REEL, it takes 4 and stays where it is
                ravager = mob(level, EntityType.RAVAGER, SX + 8.5, FLOOR + 1, SZ + 0.5);
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                titanAt = ravager.position();
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                th = crun == null ? 0 : crun.plan().hookTick();
                check("11 ravager: more than 60 health: the state is REEL (the holder is reeled to it), the target is the ravager, the box is its own",
                        crun != null && crun.state() == Chain.State.REEL && ravager.getUUID().equals(crun.plan().target()) && crun.plan().box() != null && crun.plan().boxIndex() == 0,
                        "state " + (crun == null ? "-" : crun.state()));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + th + 3) return false;
                final Vec3 v = ravager.getDeltaMovement();
                check("11 ravager: it took 4 (100 -> 96) and was not moved: not an inch, not a push",
                        near(ravager.getHealth(), 96F) && ravager.position().distanceTo(titanAt) < 0.05 && Math.abs(v.x) < 0.05 && Math.abs(v.z) < 0.05 && crun.moving(),
                        "health " + ravager.getHealth() + ", moved " + round(ravager.position().distanceTo(titanAt)) + ", velocity " + vec(v));
                // mid-ability: while the reel runs another moving ability is refused as busy, a Volley (which moves nobody) is not
                stackA.set(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                final String dash = TitanSpearItem.refusal(level, a, stackA, Ability.DASH);
                final String chain = TitanSpearItem.refusal(level, a, stackA, Ability.CHAIN);
                final String volley = TitanSpearItem.refusal(level, a, stackA, Ability.VOLLEY);
                check("11 busy: while a reel runs another moving ability is refused (busy), a volley is not", "chat.wakingworld.titan_spear.busy".equals(dash)
                        && "chat.wakingworld.titan_spear.busy".equals(chain) && volley == null, "dash " + dash + ", chain " + chain + ", volley " + volley);
                // the holder gets within 3 blocks of the ravager's box (his client would have carried him): the reel ends
                a.moveTo(SX + 5.0, FLOOR + 1, SZ + 0.5, -90F, 0F);
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + th + 8) return false;
                check("11 ravager: within 3 blocks of its box the reel ended (the 24 ticks were not needed), and the ravager is still where it was",
                        crun.endedAt() > th + 2 && crun.endedAt() <= th + 8 && !crun.moving() && ravager.position().distanceTo(titanAt) < 0.05,
                        "ended at " + crun.endedAt() + ", th " + th);
                // a dash is allowed again (the tail of the fall protection is not a state)
                final String after = TitanSpearItem.refusal(level, a, stackA, Ability.DASH);
                check("11 busy: once the reel is over (its fall-protection tail still runs) a Dash is allowed again", after == null, "dash " + after);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 12. a miss -----------------------------------------------------------------------------------------------------

    private boolean chainMiss(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("12 miss: a chain at nothing (20 blocks of air) is a MISS that retracts in 6 ticks after the hook tick 8",
                        crun != null && crun.state() == Chain.State.MISS && crun.plan().hookTick() == 8 && crun.plan().target() == null, "state " + (crun == null ? "-" : crun.state()));
                check("12 miss: a miss costs 40 ticks (2 seconds), not 160: readyAt[Chain] = now + 40, and the lock is the usual 10",
                        ready.readyAt(Ability.CHAIN) == t0 + 40 && ready.lockUntil() == t0 + 10, "readyAt " + ready.readyAt(Ability.CHAIN) + ", now " + t0);
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 14) return false;
                check("12 miss: the chain is let go on tick 14 and nothing moved", crun.endedAt() == 14 && !crun.moving() && a.getDeltaMovement().equals(Vec3.ZERO), "ended at " + crun.endedAt());
                final var fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("12 miss: the fall protection runs 40 ticks after the end of a miss too", fall.isCanceled(), "cancelled " + fall.isCanceled());
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + 40) return false;
                final String why = TitanSpearItem.refusal(level, a, stackA, Ability.CHAIN);
                check("12 miss: on tick 40 the chain is ready again (the lock is long gone)", why == null, "refusal " + why);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 13. a grapple --------------------------------------------------------------------------------------------------

    private boolean chainGrapple(final ServerLevel level) {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                for (int z = SZ - 1; z <= SZ + 1; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) wall(level, SX + 8, y, z);
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                th = crun == null ? 0 : crun.plan().hookTick();
                final Vec3 want = new Vec3(SX + 8.0, FLOOR + 1 + a.getEyeHeight(), SZ + 0.5);
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("13 grapple: a wall 7.5 blocks out is a GRAPPLE at the hook point on its face, hook tick 3, no target",
                        crun != null && crun.state() == Chain.State.GRAPPLE && crun.plan().hook().distanceTo(want) < 0.05 && th == 3 && crun.plan().target() == null,
                        "state " + (crun == null ? "-" : crun.state()) + ", hook " + (crun == null ? "-" : vec(crun.plan().hook())) + ", want " + vec(want));
                check("13 grapple: it costs the full cooldown (the miss price is for a miss only)", ready.readyAt(Ability.CHAIN) == t0 + 160, "readyAt " + ready.readyAt(Ability.CHAIN) + ", now " + t0);
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + th + 9) return false;
                check("13 grapple: the holder is 7.5 blocks from the hook and the line is clear, so 9 ticks on it still runs, and the server set no velocity",
                        crun.moving() && a.getDeltaMovement().equals(Vec3.ZERO), "ended at " + crun.endedAt());
                // a block lands in the line: the server's look (every 4 ticks) ends the grapple
                wall(level, SX + 4, FLOOR + 2, SZ);
                wall(level, SX + 4, FLOOR + 3, SZ);
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + th + 16) return false;
                check("13 grapple: a blocked line ends it within the next 4 ticks (the check runs every 4)", crun.endedAt() >= th + 9 && crun.endedAt() <= th + 14 && !crun.moving(),
                        "ended at " + crun.endedAt() + ", th " + th);
                clearWalls(level);
                for (int z = SZ - 1; z <= SZ + 1; z++) for (int y = FLOOR + 1; y <= FLOOR + 3; y++) wall(level, SX + 8, y, z);
                SpearSkills.clear(a.getUUID());
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + th + 2) return false;
                // his client carried him to within 2 blocks of the hook: the grapple ends
                a.moveTo(SX + 6.2, FLOOR + 1, SZ + 0.5, -90F, 0F);
                ph = 4;
            }
            case 4 -> {
                if (now < t0 + th + 6) return false;
                check("13 grapple: within 2 blocks of the hook it ends", crun.endedAt() > th + 2 && crun.endedAt() <= th + 6 && !crun.moving(), "ended at " + crun.endedAt() + ", th " + th);
                final var fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 15F, 1F));
                check("13 grapple: and the fall protection runs on after it (he lands anywhere)", fall.isCanceled(), "cancelled " + fall.isCanceled());
                SpearSkills.clear(a.getUUID());
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                ph = 5;
            }
            case 5 -> {
                if (now < t0 + th + 2) return false;
                a.setShiftKeyDown(true);
                ph = 6;
            }
            case 6 -> {
                if (now < t0 + th + 6) return false;
                check("13 grapple: a sneak lets go of the chain", crun.endedAt() > th + 2 && crun.endedAt() <= th + 6 && !crun.moving(), "ended at " + crun.endedAt());
                a.setShiftKeyDown(false);
                SpearSkills.clear(a.getUUID());
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                // never longer than 24 ticks: another grapple with nothing to end it
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                ph = 7;
            }
            case 7 -> {
                if (now < t0 + th + 26) return false;
                check("13 grapple: and at most 24 ticks after the hook tick it ends by itself", crun.endedAt() == th + 24, "ended at " + crun.endedAt() + ", th " + th);
                clearWalls(level);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 14. the slam's refusals ----------------------------------------------------------------------------------------

    private boolean slamRefusals(final ServerLevel level) {
        stand(a, SX + 0.5, SZ + 0.5, -90F);
        stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
        final String ground = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
        check("14 slam: on the ground it is allowed", ground == null && Slam.groundBelow(level, a), "refusal " + ground);
        a.moveTo(SX + 0.5, FLOOR + 1 + 40, SZ + 0.5, -90F, 0F);
        final String at40 = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
        a.moveTo(SX + 0.5, FLOOR + 1 + 41, SZ + 0.5, -90F, 0F);
        final String at41 = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
        check("14 slam: ground 40 blocks below is within reach, 41 is not: refused with its own action-bar line", at40 == null && "chat.wakingworld.titan_spear.no_ground".equals(at41),
                "at 40 " + at40 + ", at 41 " + at41);
        fire(level, a, stackA, Ability.SLAM);
        check("14 slam: a released slam with no ground starts nothing, writes no cooldown and no lock", SpearSkills.running(a.getUUID(), "slam") == null
                && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()), "running " + SpearSkills.any(a.getUUID()) + ", ready " + stackA.get(WakingComponents.TITAN_SPEAR_READY.get()));
        stand(a, SX + 0.5, SZ + 0.5, -90F);
        a.startFallFlying();
        final String glide = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
        final String glideChain = TitanSpearItem.refusal(level, a, stackA, Ability.CHAIN);
        a.stopFallFlying();
        a.getAbilities().flying = true;
        final String flying = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
        a.getAbilities().flying = false;
        check("14 slam: gliding or creative flight refuses the slam, gliding refuses the chain: the riding line", "chat.wakingworld.titan_spear.riding".equals(glide)
                && "chat.wakingworld.titan_spear.riding".equals(glideChain) && "chat.wakingworld.titan_spear.riding".equals(flying), "glide " + glide + ", chain " + glideChain + ", flying " + flying);
        final String locked = TitanSpearItem.refusal(level, b, stackB, Ability.SLAM);
        check("14 slam: Awakening I has not unlocked it: locked", "chat.wakingworld.titan_spear.locked".equals(locked), "refusal " + locked);
        return true;
    }

    // ---- 15. a slam's impact --------------------------------------------------------------------------------------------

    private boolean slamImpact(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zD0 = mob(level, EntityType.ZOMBIE, SX + 0.5, FLOOR + 1, SZ + 0.5);
                zD0.noPhysics = true;
                zD0.setNoGravity(true);                                              // right at the impact point: it must not drift off before the blow
                zD3 = mob(level, EntityType.ZOMBIE, SX + 3.8, FLOOR + 1, SZ + 0.5);
                zDneg = mob(level, EntityType.ZOMBIE, SX - 2.8, FLOOR + 1, SZ + 0.5);
                zD55 = mob(level, EntityType.ZOMBIE, SX + 6.3, FLOOR + 1, SZ + 0.5);
                zD7 = mob(level, EntityType.ZOMBIE, SX + 7.8, FLOOR + 1, SZ + 0.5);
                villager = mob(level, EntityType.VILLAGER, SX + 0.5, FLOOR + 1, SZ + 2.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.SLAM);
                srun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                final SpearReady ready = stackA.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("15 slam: it runs on the server, the cooldown is on the very stack (readyAt[Slam] = now + 240, lock now + 10), and the holder's velocity is never set",
                        srun != null && srun.moving() && a.getMainHandItem() == stackA && ready.readyAt(Ability.SLAM) == t0 + 240 && ready.lockUntil() == t0 + 10
                                && a.getDeltaMovement().equals(Vec3.ZERO), "run " + (srun != null) + ", readyAt " + ready.readyAt(Ability.SLAM) + ", now " + t0);
                final var fall = NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F));
                check("15 slam: no fall damage from the release on (a slam begins with a leap)", fall.isCanceled(), "cancelled " + fall.isCanceled());
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 19) return false;
                check("15 slam: tick 19, the dive has begun but the server has seen no ground: nothing has landed", !srun.impacted() && near(zD3.getHealth(), 20F) && near(zD0.getHealth(), 20F),
                        "impacted " + srun.impacted());
                final Zombie[] zs = {zD0, zD3, zD55, zD7, zDneg};
                for (int i = 0; i < zs.length; i++) dBefore[i] = SpearMotion.distanceToBox(zs[i].getBoundingBox(), a.position());
                check("15 slam: the zombies stand at box distance 0, 3, 5.5, 7 and (behind) 3 from the holder's feet",
                        Math.abs(dBefore[0]) < 0.05 && Math.abs(dBefore[1] - 3.0) < 0.05 && Math.abs(dBefore[2] - 5.5) < 0.05 && Math.abs(dBefore[3] - 7.0) < 0.05 && Math.abs(dBefore[4] - 3.0) < 0.05,
                        "d " + round(dBefore[0]) + ", " + round(dBefore[1]) + ", " + round(dBefore[2]) + ", " + round(dBefore[3]) + ", " + round(dBefore[4]));
                a.setOnGround(true);                                                   // his client has landed
                ph = 2;
            }
            case 2 -> {
                if (!srun.impacted()) {
                    if (now > t0 + 30) check("15 slam: the impact comes once the server sees ground", false, "no impact by tick " + (now - t0));
                    return now > t0 + 30;
                }
                observed = zD3.getDeltaMovement();
                final Vec3 neg = zDneg.getDeltaMovement();
                check("15 slam: it is thrown outward: 1.1 x (1 - 0.5 x 3/6) = 0.825 away from the impact (+x for one, -x for the other) and 0.5 up",
                        observed.x > 0.6 && observed.x < 0.9 && observed.y > 0.3 && observed.y < 0.55 && Math.abs(observed.z) < 0.1 && neg.x < -0.6 && neg.x > -0.9,
                        "velocity " + vec(observed) + " / " + vec(neg));
                ph = 3;
            }
            case 3 -> {
                final float[] hp = {zD0.getHealth(), zD3.getHealth(), zD55.getHealth(), zD7.getHealth(), zDneg.getHealth()};
                boolean ok = true;
                final StringBuilder got = new StringBuilder();
                for (int i = 0; i < 5; i++) {
                    final float want = dBefore[i] > 6.0 ? 20F : 20F - SpearMotion.slamDamage(dBefore[i], 0);
                    ok &= Math.abs(hp[i] - want) < 0.05F;
                    got.append(round(20 - hp[i])).append(' ');
                }
                check("15 slam: at box distance 0, 3, 5.5 the zombies took 14, 10.5, 7.6 (14 - 7 x d/6), the one at 7 nothing, the one behind at 3 took 10.5",
                        ok && Math.abs((20 - hp[0]) - 14.0) < 0.1 && Math.abs((20 - hp[1]) - 10.5) < 0.1 && Math.abs((20 - hp[2]) - 7.58) < 0.1 && hp[3] == 20F && Math.abs((20 - hp[4]) - 10.5) < 0.1,
                        "damage " + got);
                final DamageSource src = zD3.getLastDamageSource();
                check("15 slam: the blow is a void_slam with the holder as the causing entity", src != null && src.is(SpearDamage.VOID_SLAM) && src.getEntity() == a,
                        "source " + (src == null ? "none" : src.type().msgId()));
                check("15 slam: the villager is untouched", near(villager.getHealth(), villager.getMaxHealth()), "health " + villager.getHealth());
                final var s3 = zD3.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                final var s7 = zD7.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                check("15 slam: what was hurt is Slowness II for 40 ticks, what was out of reach is not", s3 != null && s3.getAmplifier() == 1 && s3.getDuration() > 30 && s3.getDuration() <= 40 && s7 == null,
                        "hit " + s3 + ", far " + s7);
                check("15 slam: it is over in the tick it landed (impact at 20 or 21), four were hurt", srun.endedAt() >= 19 && srun.endedAt() <= 21 && !srun.moving() && srun.hurtCount() == 4,
                        "ended at " + srun.endedAt() + ", hurt " + srun.hurtCount());
                final float hpA = a.getHealth();
                final boolean hurt = a.causeFallDamage(20F, 1F, level.damageSources().fall());
                check("15 fall: after the impact the fall damage is still cancelled (40 ticks): causeFallDamage deals nothing", !hurt && a.getHealth() == hpA, "causeFallDamage " + hurt);
                ph = 4;
            }
            case 4 -> {
                if (now < t0 + srun.endedAt() + 41) return false;
                final boolean hurt = a.causeFallDamage(20F, 1F, level.damageSources().fall());
                check("15 fall: and 41 ticks after it a fall counts again; the skill is gone", hurt && !SpearSkills.any(a.getUUID()), "causeFallDamage " + hurt + ", running " + SpearSkills.any(a.getUUID()));
                a.setHealth(a.getMaxHealth());
                clearScrap();
                ph = 5;
            }
            // the fall bonus: a leap 14 blocks above the landing adds floor((14 - 6) / 2) = 4 to the damage
            case 5 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zD3 = mob(level, EntityType.ZOMBIE, SX + 3.8, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.SLAM);
                srun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                ph = 6;
            }
            case 6 -> {
                if (now < t0 + 5) return false;
                a.moveTo(SX + 0.5, FLOOR + 1 + 14, SZ + 0.5, -90F, 0F);                   // the top of a high leap
                ph = 7;
            }
            case 7 -> {
                if (now < t0 + 9) return false;
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                ph = 8;
            }
            case 8 -> {
                if (now < t0 + 17) return false;
                dBefore[1] = SpearMotion.distanceToBox(zD3.getBoundingBox(), a.position());
                a.setOnGround(true);
                ph = 9;
            }
            case 9 -> {
                if (!srun.impacted()) {
                    if (now > t0 + 30) check("15 bonus: the impact comes once the server sees ground", false, "no impact by tick " + (now - t0));
                    return now > t0 + 30;
                }
                check("15 bonus: a leap that peaked 14 blocks up adds 4 to the damage at box distance 3: 10.5 + 4 = 14.5 (20 -> 5.5)",
                        Math.abs(srun.apexY() - (FLOOR + 15)) < 0.01 && Math.abs(zD3.getHealth() - (20F - 14.5F)) < 0.05F,
                        "apex " + round(srun.apexY()) + ", health " + zD3.getHealth() + ", d " + round(dBefore[1]));
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 16. a slam in water --------------------------------------------------------------------------------------------

    private boolean slamWater(final ServerLevel level) throws Exception {
        final long now = now(level);
        final int px = SX + 20, pz = SZ + 20;
        switch (ph) {
            case 0 -> {
                level.setBlock(new BlockPos(px, FLOOR - 1, pz), Blocks.STONE.defaultBlockState(), 2);
                level.setBlock(new BlockPos(px, FLOOR, pz), Blocks.WATER.defaultBlockState(), 2);
                a.moveTo(px + 0.5, FLOOR + 0.5, pz + 0.5, -90F, 0F);
                a.setDeltaMovement(Vec3.ZERO);
                a.setOnGround(false);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                final String wet = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
                fire(level, a, stackA, Ability.SLAM);
                check("16 water: a slam started in water is refused (nothing to land on): no skill, no cooldown", "chat.wakingworld.titan_spear.no_ground".equals(wet)
                        && !SpearSkills.any(a.getUUID()) && !stackA.has(WakingComponents.TITAN_SPEAR_READY.get()), "refusal " + wet + ", running " + SpearSkills.any(a.getUUID()));
                zD3 = mob(level, EntityType.ZOMBIE, px + 0.5 + 2.3, FLOOR + 1, pz + 0.5);            // box distance about 2.06 from the holder in the pool
                zD7 = mob(level, EntityType.ZOMBIE, px + 0.5 + 4.3, FLOOR + 1, pz + 0.5);            // about 4.03: inside 6, outside 3
                stand(a, px - 5.5, pz + 0.5, -90F);
                t0 = now;
                fire(level, a, stackA, Ability.SLAM);
                srun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 10) return false;
                a.moveTo(px + 0.5, FLOOR + 0.5, pz + 0.5, -90F, 0F);                      // his dive took him into the pool
                dBefore[1] = SpearMotion.distanceToBox(zD3.getBoundingBox(), a.position());
                dBefore[3] = SpearMotion.distanceToBox(zD7.getBoundingBox(), a.position());
                ph = 2;
            }
            case 2 -> {
                if (!srun.impacted()) {
                    if (now > t0 + 30) check("16 water: the impact comes when the server sees water", false, "no impact by tick " + (now - t0));
                    return now > t0 + 30;
                }
                final float want = 20F - SpearMotion.slamDamage(dBefore[1], 0);
                check("16 water: in water the radius is 3: the zombie 2.06 away takes 14 - 7 x d/6, the one 4.03 away - which a 6-block radius would reach - nothing",
                        dBefore[1] < 3.0 && dBefore[3] > 3.0 && dBefore[3] < 6.0 && Math.abs(zD3.getHealth() - want) < 0.05F && zD7.getHealth() == 20F && srun.hurtCount() == 1,
                        "d " + round(dBefore[1]) + " / " + round(dBefore[3]) + ", health " + zD3.getHealth() + " / " + zD7.getHealth());
                level.setBlock(new BlockPos(px, FLOOR, pz), Blocks.STONE.defaultBlockState(), 2);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 17. a Titan: chain and slam ------------------------------------------------------------------------------------

    private boolean titanChainSlam(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                final BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX + 24, 0, SZ + 8));
                final Vec3 at = new Vec3(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                titan = Waker.wakeAt(level, at.add(-20, 0, 0), Rites.palette("titan"), Rites.height("titan"), at);
                if (titan == null) throw new IllegalStateException("no Titan");
                titan.setWake(0);
                clearGoals(titan);
                scrap.add(titan);
                ph = 1;
            }
            case 1 -> {
                if (n() < 20) return false;
                PartEntity<?> best = null;
                final double y = FLOOR + 1 + a.getEyeHeight();
                for (PartEntity<?> p : titan.getParts()) {
                    final AABB box = p.getBoundingBox();
                    if (box.minY <= y && box.maxY >= y && box.minX - 6.0 >= SX - 12 && box.maxX <= SX + 44 && (best == null || box.minX < best.getBoundingBox().minX)) best = p;
                }
                if (best == null) throw new IllegalStateException("no Titan part at eye height on the platform: " + titan.getParts().length + " parts");
                final AABB box = best.getBoundingBox();
                titanAt = titan.position();
                titanHealth = titan.getHealth();
                coresBefore = coreSum();
                titan.invulnerableTime = 0;
                stand(a, box.minX - 6.0, box.getCenter().z, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                crun = (Chain.Run) SpearSkills.running(a.getUUID(), "chain");
                th = crun == null ? 0 : crun.plan().hookTick();
                final List<AABB> boxes = crun == null ? List.of() : SpearSkills.hitBoxes(titan);
                check("17 titan chain: the ray meets a part of the Titan: REEL to that part's box (a part counts as its parent, which is never pulled)",
                        crun != null && crun.state() == Chain.State.REEL && titan.getUUID().equals(crun.plan().target()) && crun.plan().boxIndex() >= 1
                                && crun.plan().boxIndex() < boxes.size() && boxes.get(crun.plan().boxIndex()).equals(crun.plan().box()),
                        "state " + (crun == null ? "-" : crun.state() + ", box " + crun.plan().boxIndex() + " of " + boxes.size()));
                ph = 2;
            }
            case 2 -> {
                if (now < t0 + th + 2) return false;
                final TitanSpears.Dealt dealt = titan.spearDamage().get(a.getUUID());
                final Vec3 dm = titan.getDeltaMovement();
                check("17 titan chain: the Titan took the 4 through its main entity (health down, credited to the holder), the cores took nothing (coreDamage unchanged), it was not moved",
                        titan.getHealth() < titanHealth && dealt != null && dealt.damage() > 0 && coreSum() == coresBefore && titan.position().distanceTo(titanAt) < 0.05
                                && Math.abs(dm.x) < 0.05 && Math.abs(dm.z) < 0.05,
                        "health " + round(titanHealth) + " -> " + round(titan.getHealth()) + ", cores " + coresBefore + " -> " + coreSum() + ", moved " + round(titan.position().distanceTo(titanAt)));
                SpearSkills.clear(a.getUUID());
                titanHealth = titan.getHealth();
                titan.invulnerableTime = 0;
                // a slam beside the part: 2 blocks from its box
                final AABB box = crun.plan().box();
                stand(a, box.minX - 2.0, box.getCenter().z, -90F);
                // the Titan's rise took the floor here with it: lay a patch for him to land on
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) level.setBlock(a.blockPosition().offset(dx, -1, dz), Blocks.STONE.defaultBlockState(), 2);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                final String why = TitanSpearItem.refusal(level, a, stackA, Ability.SLAM);
                fire(level, a, stackA, Ability.SLAM);
                srun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                check("17 titan slam: a slam beside the Titan's part starts", srun != null && why == null, "refusal " + why + ", at " + vec(a.position()) + ", block below " + level.getBlockState(a.blockPosition().below()));
                ph = 3;
            }
            case 3 -> {
                if (now < t0 + 17) return false;
                a.setOnGround(true);
                ph = 4;
            }
            case 4 -> {
                if (!srun.impacted()) {
                    if (now > t0 + 30) check("17 titan slam: the impact comes once the server sees ground", false, "no impact by tick " + (now - t0));
                    return now > t0 + 30;
                }
                final Vec3 dm = titan.getDeltaMovement();
                check("17 titan slam: its parts are met (as their parent): the Titan is hurt through its main entity, the cores keep their damage, and it is not moved",
                        titan.getHealth() < titanHealth && titan.getHealth() > 0F && coreSum() == coresBefore && titan.position().distanceTo(titanAt) < 0.05 && Math.abs(dm.x) < 0.05 && srun.hurtCount() >= 1,
                        "health " + round(titanHealth) + " -> " + round(titan.getHealth()) + ", cores " + coresBefore + " -> " + coreSum() + ", moved " + round(titan.position().distanceTo(titanAt)));
                // the floor of the cores (plan 2 section 10.3): the Titan a hair above it, and a second slam may not take it below
                titanFloor = titan.getMaxHealth() * 0.10F * (titan.intactCores() - 2);
                slamDealt = titanHealth - titan.getHealth();
                titan.setHealth(titanFloor + 0.5F);
                titanHealth = titan.getHealth();
                titan.invulnerableTime = 0;
                SpearSkills.clear(a.getUUID());
                stand(a, a.getX(), a.getZ(), -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.SLAM);
                srun = (Slam.Run) SpearSkills.running(a.getUUID(), "slam");
                ph = 5;
            }
            case 5 -> {
                if (now < t0 + 17) return false;
                // its health fell into the next phase and it rears up (its parts move away): his dive lands 1.5 blocks from its nearest part as it is now
                AABB nearest = null;
                double best = Double.MAX_VALUE;
                for (AABB hb : SpearSkills.hitBoxes(titan)) {
                    final double d = SpearMotion.distanceToBox(hb, a.position());
                    if (d < best) {
                        best = d;
                        nearest = hb;
                    }
                }
                final Vec3 p = a.position();
                final Vec3 c = new Vec3(net.minecraft.util.Mth.clamp(p.x, nearest.minX, nearest.maxX), net.minecraft.util.Mth.clamp(p.y, nearest.minY, nearest.maxY),
                        net.minecraft.util.Mth.clamp(p.z, nearest.minZ, nearest.maxZ));
                final Vec3 out = p.subtract(c).lengthSqr() < 1.0E-6 ? new Vec3(-1.0, 0.0, 0.0) : p.subtract(c).normalize();
                final Vec3 land = c.add(out.scale(1.5));
                a.moveTo(land.x, land.y, land.z, -90F, 0F);
                nearAtFire = SpearMotion.distanceToBox(nearest, a.position());
                a.setOnGround(true);
                ph = 6;
            }
            case 6 -> {
                if (srun == null || !srun.impacted()) {
                    if (now > t0 + 30) check("17 titan floor: the second slam lands", false, "run " + (srun != null) + ", no impact by tick " + (now - t0));
                    return now > t0 + 30;
                }
                check("17 titan floor: a slam (it dealt " + round(slamDealt) + " before) on a Titan 0.5 above its core floor stops at the floor, max x 0.10 x (intact cores - 2), and the cores still keep their damage",
                        titan.intactCores() > 2 && slamDealt > 0.5F && Math.abs(titan.getHealth() - titanFloor) < 0.01F && titan.isAlive() && coreSum() == coresBefore && srun.hurtCount() >= 1,
                        "floor " + round(titanFloor) + ", health " + round(titanHealth) + " -> " + round(titan.getHealth()) + ", intact cores " + titan.intactCores() + ", cores " + coresBefore + " -> " + coreSum()
                                + ", hurt " + srun.hurtCount() + ", landed " + round(nearAtFire) + " from a part, now " + round(nearestBox(titan, a.position())) + ", invulnerable " + titan.invulnerableTime + ", alive " + titan.isAlive());
                SpearSkills.clear(a.getUUID());
                titan.discard();
                for (Entity en : level.getEntitiesOfClass(net.minecraft.world.entity.item.FallingBlockEntity.class,
                        new AABB(SX - 48, FLOOR - 32, SZ - 48, SX + 96, FLOOR + 96, SZ + 96))) en.discard();
                platform(level);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 18. a death and a logout mid-slam ------------------------------------------------------------------------------

    private boolean slamCleanup(final ServerLevel level) throws Exception {
        final long now = now(level);
        switch (ph) {
            case 0 -> {
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                zD3 = mob(level, EntityType.ZOMBIE, SX + 2.8, FLOOR + 1, SZ + 0.5);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.SLAM);
                final boolean running = SpearSkills.running(a.getUUID(), "slam") != null;
                SpearSkills.onDeath(new LivingDeathEvent(a, level.damageSources().generic()));
                check("18 death: a slam running when its holder dies is dropped at once, and with it the fall protection",
                        running && !SpearSkills.any(a.getUUID()) && !NeoForge.EVENT_BUS.post(new LivingFallEvent(a, 12F, 1F)).isCanceled(), "running before " + running + ", after " + SpearSkills.any(a.getUUID()));
                a.setOnGround(true);
                ph = 1;
            }
            case 1 -> {
                if (now < t0 + 22) return false;
                check("18 death: and it hurts nobody afterwards, though he is on the ground at its impact tick", near(zD3.getHealth(), 20F), "health " + zD3.getHealth());
                clearScrap();
                stand(a, SX + 0.5, SZ + 0.5, -90F);
                stackA.remove(WakingComponents.TITAN_SPEAR_READY.get());
                t0 = now;
                fire(level, a, stackA, Ability.CHAIN);
                final boolean chain = SpearSkills.running(a.getUUID(), "chain") != null;
                NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(a));
                check("18 logout: a chain running when its holder logs out is dropped at once", chain && !SpearSkills.any(a.getUUID()), "running before " + chain + ", after " + SpearSkills.any(a.getUUID()));
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean nothingLeft(final ServerLevel level) {
        check("end: no skill is left running for anybody", SpearSkills.count() == 0, "running " + SpearSkills.count());
        check("end: the pure numbers the probe relied on are the plan's", SpearMotion.DASH_RANGE == 8.0 && SpearMotion.SNAP_TICK == 20 && SpearMotion.NO_FALL_UNTIL == 26
                && SpearMotion.SHARD_DAMAGE == 4F && SpearMotion.DASH_DAMAGE == 8F && SpearMotion.CHAIN_DAMAGE == 4F && SpearMotion.SLAM_DAMAGE == 14F
                && SpearMotion.GRAPPLE_TICKS == 24 && SpearMotion.SLAM_DIVE_START == 17, "ok");
        return true;
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------

    /** Puts the stack in the player's main hand with the ability selected and releases the use at exactly the minimum held (charge fraction 0: round 2's numbers). */
    private void fire(final ServerLevel level, final FakePlayer p, final ItemStack stack, final Ability ability) {
        p.getInventory().setItem(3, stack);
        p.getInventory().selected = 3;
        stack.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), ability.index());
        item.releaseUsing(stack, level, p, TitanSpearItem.USE_DURATION - ability.minCharge());
    }

    private static void stand(final FakePlayer p, final double x, final double z, final float yaw) {
        p.moveTo(x, FLOOR + 1, z, yaw, 0F);
        p.setDeltaMovement(Vec3.ZERO);
        p.setOnGround(false);
        p.setShiftKeyDown(false);
        p.getAbilities().flying = false;
    }

    private static boolean near(final float a, final float b) {
        return Math.abs(a - b) < 0.02F;
    }

    private static final Field GOALS, TARGETS, CORE;

    static {
        try {
            GOALS = Mob.class.getDeclaredField("goalSelector");
            TARGETS = Mob.class.getDeclaredField("targetSelector");
            CORE = ColossusEntity.class.getDeclaredField("coreDamage");
            GOALS.setAccessible(true);
            TARGETS.setAccessible(true);
            CORE.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    /** The box distance from {@code at} to the nearest of an entity's hit boxes (its own and its parts'). */
    private static double nearestBox(final net.minecraft.world.entity.LivingEntity e, final Vec3 at) {
        double d = Double.MAX_VALUE;
        for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, at));
        return d;
    }

    /** The sum of the Titan's core damage: the one number a part's hit would move. */
    private float coreSum() throws IllegalAccessException {
        float sum = 0;
        for (float f : (float[]) CORE.get(titan)) sum += f;
        return sum;
    }

    private static void clearGoals(final Mob mob) throws ReflectiveOperationException {
        ((net.minecraft.world.entity.ai.goal.GoalSelector) GOALS.get(mob)).removeAllGoals(g -> true);
        ((net.minecraft.world.entity.ai.goal.GoalSelector) TARGETS.get(mob)).removeAllGoals(g -> true);
    }

    /** A measured mob: AI on, both goal selectors cleared, armour 0, here for good. */
    private <T extends Mob> T mob(final ServerLevel level, final EntityType<T> type, final double x, final double y, final double z) throws ReflectiveOperationException {
        final T m = type.create(level);
        m.moveTo(x, y, z, 0F, 0F);
        m.setPersistenceRequired();
        clearGoals(m);
        if (m.getAttribute(Attributes.ARMOR) != null) m.getAttribute(Attributes.ARMOR).setBaseValue(0);
        level.addFreshEntity(m);
        scrap.add(m);
        return m;
    }

    private void clearScrap() {
        for (Entity en : scrap) {
            if (en instanceof ItemEntity ie) ie.setItem(ItemStack.EMPTY);
            en.discard();
        }
        scrap.clear();
        SpearSkills.clear(a.getUUID());
        SpearSkills.clear(b.getUUID());
    }

    private void wall(final ServerLevel level, final int x, final int y, final int z) {
        final BlockPos p = new BlockPos(x, y, z);
        level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        walls.add(p);
    }

    private void clearWalls(final ServerLevel level) {
        for (BlockPos p : walls) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        walls.clear();
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearskills:" + name).getBytes(StandardCharsets.UTF_8));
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

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private static String vec(final Vec3 v) {
        return round(v.x) + "/" + round(v.y) + "/" + round(v.z);
    }

    private void finish(final ServerLevel level) {
        SpearSkills.clearAll();
        TitanSpears.playersForTest.clear();
        LOG.info(TAG + "RESULT spearskills: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
