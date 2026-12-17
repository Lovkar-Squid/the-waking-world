package me.lovkar.wwtitanspear;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.ColossusPart;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.Waker;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.advancement.ValueTrigger;
import me.lovkar.wakingworld.advancement.WakingTriggers;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.Criterion;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear, chunk C1 (record and award), on the dedicated rig - so the scope is
 * the limited one. The steps of the plan (docs/PLAN-TITAN-SPEAR.md, C1):
 * <ol start="0">
 *   <li>numbering on a fresh ledger: two free copies and a limited one are Copy I, Copy II and I/5;</li>
 *   <li>the damage map of a real Titan hurt through its parts by FakePlayers: who did more, what went into a core
 *       counted besides the health, no creative player, no FakePlayer with the seam off;</li>
 *   <li>the map through save and load;</li>
 *   <li>a real death: copy I/5 to A, PENDING, decided once, on disk at once;</li>
 *   <li>delivery: not to a dead player, then one marked stack with a rotated token;</li>
 *   <li>pass-down and the cap: five copies, numbers 1-5 once each, the "last" line once;</li>
 *   <li>free copies on their own counter, hollow on this limited rig;</li>
 *   <li>the ledger read back from disk equals the live one;</li>
 *   <li>the hand-off for a throw and the way back, a reissue, and the void fallback;</li>
 *   <li>the ceremony (started at the delivery, the claim sound sent 20 ticks on), the titan_spear_won advancement, and the
 *       operator commands count, list, history, awaken and reissue (also refused below permission 2).</li>
 * </ol>
 * And the awakening (plan 2 section 7.1, chunk W2): a counted player whose copy is below Awakening IV gets one level on it
 * instead of a new copy (the count does not move), a pending level counts toward IV, a round-1 ledger entry migrates, and
 * the level lands at its holder at {@code levelAfter}, not a tick before.
 * Prints CHECK lines and every chat line sent, then RESULT, then stops the server.
 */
@Mod("wwtitanspear")
public class TitanSpear {
    private static final Logger LOG = LoggerFactory.getLogger("wwtitanspear");
    private static final String TAG = "[titanspear] ";
    /** Where the Titan rises: far from the spawn chunks. */
    private static final int SX = 400, SZ = 400;
    /** Chunks kept loaded round the site, in chunks. */
    private static final int FORCE = 5;

    private int tick;
    private int stage;
    private int stageTick;
    private int failures;

    private FakePlayer a, b, c, d, e, f, g;
    private ColossusEntity titan;
    private long deathSeen = -1;
    private int deathTimeSeen;
    private long tokenAtDecision;
    private TitanSpearLedger.Copy copy1;
    private ItemStack oldStack3;
    private TitanSpears.Award free2;
    private long upLevelAfter;
    private int awakeningsBefore, ceremoniesBefore, wonBefore;

    public TitanSpear(final IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void onTick(final ServerTickEvent.Post event) {
        tick++;
        final MinecraftServer server = event.getServer();
        final ServerLevel level = server.overworld();
        try {
            switch (stage) {
                case 0 -> {
                    if (tick < 60) return;
                    setup(level);
                    next();
                }
                case 1 -> {
                    if (tick - stageTick < 40) return;             // the forced chunks come in
                    numbering(level);
                    wake(level);
                    next();
                }
                case 2 -> {
                    if (tick - stageTick < 20) return;
                    damageMap(level);
                    coreFloor(level);
                    saveReload(level);
                    kill(level);
                    next();
                }
                case 3 -> {
                    if (deathSeen < 0 && titan.deathTime >= 1) {
                        deathSeen = level.getGameTime();
                        deathTimeSeen = titan.deathTime;
                    }
                    if (titan.deathTime < 2) {
                        if (tick - stageTick > 200) {
                            check("death: tickDeath runs", false, "deathTime " + titan.deathTime + " after 200 ticks");
                            finish(level);
                        }
                        return;
                    }
                    decision(level);
                    titan.discard();                               // the rest of the long death is not under test
                    next();
                }
                case 4 -> {
                    if (level.getGameTime() < copy1.deliverAfter()) return;
                    delivery(level);
                    passDown(level);
                    unlimitedAwards(level);
                    next();
                }
                case 5 -> {
                    if (level.getGameTime() < free2.copy().deliverAfter()) return;
                    unlimitedDelivery(level);
                    awakenAward(level);
                    restart(level);
                    handOff(level);
                    commands(level);
                    next();
                }
                case 6 -> {
                    if (level.getGameTime() < upLevelAfter - 1) return;
                    notYet(level);
                    next();
                }
                case 7 -> {
                    if (level.getGameTime() < upLevelAfter) return;
                    landing(level);
                    finish(level);
                }
                default -> {
                }
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION", t);
            LOG.info(TAG + "RESULT titanspear: FAIL");
            stage = 99;
            level.getServer().execute(() -> level.getServer().halt(false));
        }
    }

    // ---- setup -------------------------------------------------------------------------------------------

    private void setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        level.setDayTime(18000);
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        TitanSpears.countFakePlayersForTest = true;
        a = fake(level, "SpearA");
        b = fake(level, "SpearB");
        c = fake(level, "SpearC");
        d = fake(level, "SpearD");
        e = fake(level, "SpearE");
        f = fake(level, "SpearF");
        g = fake(level, "SpearG");
        check("setup: a dedicated server, so the limited scope", server.isDedicatedServer() && TitanSpears.limited(server),
                "dedicated " + server.isDedicatedServer() + ", limited " + TitanSpears.limited(server) + ", seven FakePlayers");
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwtitanspear:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    // ---- 0. numbering on a fresh ledger --------------------------------------------------------------------

    private void numbering(final ServerLevel level) {
        final TitanSpearLedger fresh = new TitanSpearLedger();
        final TitanSpears.Award f1 = TitanSpears.award(level, fresh, map(a, 10), false);
        if (f1.copy() != null) fresh.setLevel(f1.copy(), 4);           // "already has one": a copy that cannot awaken further
        final TitanSpears.Award f2 = TitanSpears.award(level, fresh, map(a, 10), false);
        final TitanSpears.Award l1 = TitanSpears.award(level, fresh, map(b, 10), true);
        chat("numbering");
        final boolean ok = f1.copy() != null && f2.copy() != null && l1.copy() != null
                && !f1.copy().limited() && f1.copy().n() == 1 && "I".equals(f1.copy().label())
                && !f2.copy().limited() && f2.copy().n() == 2 && "II".equals(f2.copy().label())
                && l1.copy().limited() && l1.copy().n() == 1 && "I/5".equals(l1.copy().label())
                && fresh.count() == 1 && fresh.freeNext() == 3;
        check("0 numbering: on a fresh ledger two free awards give Copy I and Copy II, then a limited one I/5", ok,
                "free " + label(f1) + ", " + label(f2) + "; limited " + label(l1) + "; count " + fresh.count() + ", next free " + fresh.freeNext());
        if (l1.copy() != null) awakenFresh(level, fresh, l1.copy());
        migration(level);
    }

    /** The awakening on the fresh ledger of step 0: B holds I/5 at Awakening I. */
    private void awakenFresh(final ServerLevel level, final TitanSpearLedger fresh, final TitanSpearLedger.Copy c1) {
        final long now = level.getGameTime();
        final int size = fresh.copies().size();
        final TitanSpears.Award up = TitanSpears.award(level, fresh, map(b, 10), true);
        final List<String> l1 = chat("upgrade on a fresh ledger");
        check("0 awakening: B holds I/5 at Awakening I, so B's next limited Titan queues one level on it for decision + 489 "
                        + "(TOP_UPGRADE); no new copy, no claim line, the count stays 1",
                up.result().reason() == SpearRules.Reason.TOP_UPGRADE && up.result().upgradeN() == 1 && up.copy() == c1
                        && c1.level() == 1 && c1.pendingLevels() == 1 && c1.effectiveLevel() == 2 && c1.levelAfter() == now + 489
                        && fresh.count() == 1 && fresh.copies().size() == size && fresh.limitedNext() == 2
                        && !l1.contains("chat.wakingworld.titan_spear.claimed"),
                up.result().reason() + " copy " + up.result().upgradeN() + ", level " + c1.level() + " +" + c1.pendingLevels() + " at "
                        + c1.levelAfter() + " (now " + now + "), count " + fresh.count() + ", copies " + size + " -> " + fresh.copies().size()
                        + ", chat " + l1);
        fresh.setLevel(c1, 3);                                         // III with one level on its way: IV in effect
        final TitanSpears.Award none = TitanSpears.award(level, fresh, map(b, 10), true);
        chat("at IV with what is pending");
        final boolean refused = !fresh.queueLevel(c1, now);
        check("0 awakening: a level on its way counts toward IV - at III with one pending, B's next Titan gives B nothing "
                        + "(NOBODY: B is alone in the map) and queueLevel refuses a fifth",
                none.result().reason() == SpearRules.Reason.NOBODY && none.copy() == null && c1.pendingLevels() == 1
                        && c1.effectiveLevel() == 4 && refused && fresh.count() == 1,
                none.result().reason() + ", level " + c1.level() + " +" + c1.pendingLevels() + ", queueLevel refused " + refused
                        + ", count " + fresh.count());
    }

    /** A ledger written by round 1 (no level, no holder; a reissue's target in DeliverTo) loads with the W2 defaults. */
    private void migration(final ServerLevel level) {
        final CompoundTag root = new CompoundTag();
        root.putInt("LimitedNext", 3);
        root.putInt("FreeNext", 1);
        final ListTag copies = new ListTag();
        copies.add(r1Copy(1, a, "SpearA", null));
        final CompoundTag second = r1Copy(2, c, "SpearC", d);
        second.putUUID("LastSeen", d.getUUID());
        second.putString("LastSeenName", "SpearD");
        second.putLong("LastSeenTime", 5L);
        copies.add(second);
        root.put("Copies", copies);
        root.put("Decided", new ListTag());
        final TitanSpearLedger old = TitanSpearLedger.FACTORY.deserializer().apply(root, level.registryAccess());
        final TitanSpearLedger.Copy m1 = old.copy(true, 1), m2 = old.copy(true, 2);
        final boolean first = m1 != null && m1.level() == 1 && Ability.has(m1.unlocked(), Ability.RIFT) && Ability.has(m1.unlocked(), Ability.DASH)
                && !Ability.has(m1.unlocked(), Ability.VOLLEY) && m1.holder().equals(a.getUUID()) && "SpearA".equals(m1.holderName())
                && m1.pendingKind() == TitanSpearLedger.PendingKind.CLAIM && m1.pendingLevels() == 0 && m1.snapshot() == null && !m1.lying()
                && m1.transfers().isEmpty();
        final boolean moved = m2 != null && m2.owner().equals(c.getUUID()) && m2.holder().equals(d.getUUID()) && "SpearD".equals(m2.holderName())
                && m2.pendingKind() == TitanSpearLedger.PendingKind.CLAIM;
        CompoundTag again = null;
        final ListTag back = old.save(new CompoundTag(), level.registryAccess()).getList("Copies", Tag.TAG_COMPOUND);
        for (int i = 0; i < back.size(); i++) if (back.getCompound(i).getInt("N") == 2) again = back.getCompound(i);
        final boolean rewritten = again != null && again.hasUUID("Holder") && again.getUUID("Holder").equals(d.getUUID()) && !again.contains("DeliverTo");
        check("0 migration: a round-1 copy loads at Awakening I with Rift Throw and Void Dash, held by its owner and PENDING CLAIM; "
                        + "one reissued to D (DeliverTo) is held by D under the name last seen; written back as Holder",
                first && moved && rewritten,
                (m1 == null ? "no copy 1" : "I/5 level " + m1.level() + " unlocked " + m1.unlocked() + " holder " + m1.holderName() + " "
                        + m1.pendingKind()) + "; " + (m2 == null ? "no copy 2" : "II/5 owner C, holder " + m2.holderName()) + ", saved again "
                        + (again == null ? "-" : again.getAllKeys().toString()));
    }

    /** A copy's tag as round 1 wrote it. */
    private static CompoundTag r1Copy(final int n, final FakePlayer owner, final String name, final FakePlayer deliverTo) {
        final CompoundTag t = new CompoundTag();
        t.putBoolean("Limited", true);
        t.putInt("N", n);
        t.putInt("Cap", 5);
        t.putUUID("Owner", owner.getUUID());
        t.putString("OwnerName", name);
        t.putLong("Token", 1234L + n);
        t.putLong("ClaimedTime", 100L);
        t.putLong("ClaimedDay", 0L);
        t.putString("State", "PENDING");
        t.putLong("DeliverAfter", 589L);
        if (deliverTo != null) t.putUUID("DeliverTo", deliverTo.getUUID());
        t.putString("LastSeenName", "");
        t.putLong("LastSeenTime", 0L);
        t.putString("LostDim", "");
        t.putLong("LostTime", 0L);
        return t;
    }

    private static String label(final TitanSpears.Award w) {
        return w.copy() == null ? "none (" + w.result().reason() + ")"
                : (w.copy().limited() ? "" : "Copy ") + w.copy().label() + " limited=" + w.copy().limited() + " n=" + w.copy().n();
    }

    // ---- 1. the damage map ---------------------------------------------------------------------------------

    private void wake(final ServerLevel level) {
        final BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX, 0, SZ));
        final Vec3 at = new Vec3(SX + 0.5, ground.getY(), SZ + 0.5);
        titan = Waker.wakeAt(level, at.add(0, 0, -20), Rites.palette("titan"), Rites.height("titan"), at);
        if (titan != null) titan.setWake(0);
        check("wake: a Titan rises in the overworld", titan != null && titan.isTitan() && !titan.isWaking(),
                titan == null ? "none" : "at " + titan.blockPosition().toShortString() + ", health " + titan.getHealth()
                        + ", cores " + titan.intactCores() + ", core health " + titan.coreHealth());
    }

    private void damageMap(final ServerLevel level) {
        final ColossusPart core0 = corePart(0), core1 = corePart(1), armour = armourPart();
        if (core0 == null || core1 == null || armour == null) throw new IllegalStateException("no core or armour part on the Titan");
        final Map<UUID, TitanSpears.Dealt> m = titan.spearDamage();

        // A on a core, B on the armour
        final float h0 = titan.getHealth();
        hit(core0, a, 20F);
        final float h1 = titan.getHealth();
        hit(armour, b, 10F);
        final double da = dealt(m, a), db = dealt(m, b);
        check("1 map: A's core hit counts more than B's armour hit, A > B > 0", da > db && db > 0,
                "A " + round(da) + " (core 20 + health " + round(h0 - h1) + "), B " + round(db) + ", order " + names(m));

        // what went into a beating core counts besides the health the hit took: at the cores' floor that is all of it
        final float floor = titan.getMaxHealth() * 0.10F * (titan.intactCores() - 2);
        titan.setHealth(floor);
        final double aBefore = dealt(m, a);
        hit(core0, a, 5F);
        final double gain = dealt(m, a) - aBefore;
        final double took = floor - titan.getHealth();
        check("1 map: a core hit credits the 5 that went into the core on top of the health it took", Math.abs(gain - (5 + took)) < 0.01,
                "A gained " + round(gain) + " (wanted core 5 + health " + round(took) + ")");
        // the floor holds (plan 2 section 10.3): a hit at the floor takes nothing off the health
        check("1 map: a core hit at the cores' floor leaves the health on the floor", titan.getHealth() >= floor - 0.01F && took < 0.01,
                "health " + round(titan.getHealth()) + " after a hit at the floor " + round(floor) + ", took " + round(took));
        titan.setHealth(700F);

        // the brief's own case: the health does not move, the core still takes the hit. A second hit of the same size
        // inside the body's i-frames is refused by hurt(), while hurtPart has already put it into the core.
        hit(core0, a, 5F);
        final float held = titan.getHealth();
        final double aHeld = dealt(m, a);
        titan.hurtPart(core0, titan.level().damageSources().playerAttack(a), 5F);
        final double heldGain = dealt(m, a) - aHeld;
        check("1 map: A's credit includes the core damage when the health did not move", titan.getHealth() == held && Math.abs(heldGain - 5) < 0.01,
                "health " + round(held) + " -> " + round(titan.getHealth()) + ", i-frames " + titan.invulnerableTime + ", A gained " + round(heldGain));

        // a creative player is not counted under the limited scope; the same hit by a survival player is
        c.setGameMode(GameType.CREATIVE);
        final double bBefore = dealt(m, b);
        hit(core1, c, 5F);
        hit(core1, b, 5F);
        final boolean creativeOut = !m.containsKey(c.getUUID()) && c.isCreative();
        check("1 map: a creative player's hit is not counted (limited scope), the same hit by survival B is", creativeOut && dealt(m, b) > bBefore,
                "creative C in the map " + m.containsKey(c.getUUID()) + ", B gained " + round(dealt(m, b) - bBefore));
        c.setGameMode(GameType.SURVIVAL);

        // FakePlayers count only with the test seam on
        TitanSpears.countFakePlayersForTest = false;
        final double aBefore2 = dealt(m, a);
        hit(core1, d, 5F);
        hit(core1, a, 5F);
        final boolean nothing = !m.containsKey(d.getUUID()) && dealt(m, a) == aBefore2;
        TitanSpears.countFakePlayersForTest = true;
        check("1 map: with countFakePlayersForTest off a FakePlayer's hit adds nothing", nothing,
                "D in the map " + m.containsKey(d.getUUID()) + ", A gained " + round(dealt(m, a) - aBefore2));
    }

    // ---- 1b. the cores' floor (plan 2 section 10.3) ---------------------------------------------------------

    /**
     * A 10,000 hit on a Titan with all five cores leaves it at 30 % of its health: through {@code hurt}, through
     * {@code hurtPart} on armour (x0.3) and on a core (x1.5, which also breaks that core, so the floor drops to 20 %). The
     * seam for FakePlayers is off meanwhile, so these blows credit nobody and the damage map stays as the fight made it.
     */
    private void coreFloor(final ServerLevel level) {
        TitanSpears.countFakePlayersForTest = false;
        try {
            final float max = titan.getMaxHealth();
            final int cores = titan.intactCores();
            final float floor5 = max * 0.10F * (cores - 2);
            titan.setHealth(max);
            titan.invulnerableTime = 0;
            titan.hurt(titan.level().damageSources().playerAttack(a), 10000F);
            final float afterHurt = titan.getHealth();
            check("1 floor: a 10,000 hit on a Titan with five intact cores leaves its health at max x 0.30 (not below, and it did take the rest)",
                    cores == 5 && afterHurt >= max * 0.30F - 0.01F && afterHurt <= max * 0.30F + 0.5F,
                    "cores " + cores + ", max " + round(max) + ", health after " + round(afterHurt) + ", floor " + round(floor5));
            titan.invulnerableTime = 0;
            titan.hurt(titan.level().damageSources().playerAttack(a), 10000F);
            check("1 floor: a second 10,000 hit at the floor takes nothing", Math.abs(titan.getHealth() - afterHurt) < 0.01F,
                    "health " + round(afterHurt) + " -> " + round(titan.getHealth()));

            titan.setHealth(max);
            hit(armourPart(), a, 10000F);
            check("1 floor: the floor also holds on the hurtPart path - a 10,000 hit on an armour part (x0.3)",
                    titan.intactCores() == 5 && titan.getHealth() >= max * 0.30F - 0.01F && titan.getHealth() <= max * 0.30F + 0.5F,
                    "cores " + titan.intactCores() + ", health " + round(titan.getHealth()) + " of " + round(max));

            titan.setHealth(max);
            hit(corePart(2), a, 10000F);
            final float coreFloor = max * 0.10F * Math.max(0, titan.intactCores() - 2);
            check("1 floor: ... and on a core part (x1.5): the core breaks, and the health stops at the floor of the cores left",
                    titan.intactCores() == 4 && titan.getHealth() >= coreFloor - 0.01F && titan.getHealth() <= coreFloor + 0.5F,
                    "cores " + titan.intactCores() + ", health " + round(titan.getHealth()) + ", floor " + round(coreFloor));

            // the kill commands still go through the floor
            titan.setHealth(coreFloor);
            titan.invulnerableTime = 0;
            final float kill = titan.getHealth();
            titan.hurt(titan.level().damageSources().genericKill(), 10F);
            check("1 floor: a /kill-type blow goes through the floor (10 off the health that sits on it)", titan.getHealth() < kill - 5F, "health " + round(kill) + " -> " + round(titan.getHealth()));
            titan.setHealth(700F);
        } finally {
            TitanSpears.countFakePlayersForTest = true;
        }
    }

    // ---- 2. save and reload --------------------------------------------------------------------------------

    private void saveReload(final ServerLevel level) {
        final CompoundTag tag = titan.saveWithoutId(new CompoundTag());
        final ColossusEntity back = WakingWorld.COLOSSUS.get().create(level);
        back.load(tag);
        final List<Map.Entry<UUID, TitanSpears.Dealt>> want = new ArrayList<>(titan.spearDamage().entrySet());
        final List<Map.Entry<UUID, TitanSpears.Dealt>> got = new ArrayList<>(back.spearDamage().entrySet());
        boolean same = want.size() == got.size() && !want.isEmpty();
        for (int i = 0; same && i < want.size(); i++) {
            final TitanSpears.Dealt x = want.get(i).getValue(), y = got.get(i).getValue();
            same = want.get(i).getKey().equals(got.get(i).getKey()) && x.name().equals(y.name())
                    && x.damage() == y.damage() && x.firstHit() == y.firstHit();
        }
        check("2 save: the damage map comes back equal from saveWithoutId/load on a fresh entity", same,
                "entries " + want.size() + " -> " + got.size() + ", SpearDamage list " + tag.getList("SpearDamage", Tag.TAG_COMPOUND).size()
                        + ", " + names(back.spearDamage()));
    }

    // ---- 3. a real death ------------------------------------------------------------------------------------

    private void kill(final ServerLevel level) {
        titan.setHealth(titan.getMaxHealth());
        final int cores = titan.body().cores.size();
        for (int i = 0; i < cores && titan.intactCores() > 2; i++) {
            final ColossusPart p = corePart(i);
            if (p == null || titan.isCoreBroken(i)) continue;
            for (int k = 0; k < 6 && !titan.isCoreBroken(i); k++) hit(p, a, titan.coreHealth());
        }
        check("3 death: all but two cores broken (as a real fight gets there)", titan.intactCores() == 2 && titan.isAlive(),
                "intact " + titan.intactCores() + " of " + cores + ", health " + round(titan.getHealth()));
        titan.setHealth(1F);
        hit(armourPart(), a, 40F);
        check("3 death: A's last hit brings it down", titan.isDeadOrDying(), "health " + round(titan.getHealth()) + ", map " + names(titan.spearDamage()));
    }

    private void decision(final ServerLevel level) throws java.io.IOException {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        chat("decision");
        final long decidedAt = deathSeen - (deathTimeSeen - 1);
        copy1 = ledger.copy(true, 1);
        final boolean ok = copy1 != null && copy1.owner().equals(a.getUUID()) && copy1.state() == TitanSpearLedger.State.PENDING
                && copy1.claimedGameTime() == decidedAt && copy1.deliverAfter() == decidedAt + 489 && ledger.count() == 1;
        check("3 decision: copy (limited, 1) to A, PENDING, deliverAfter = decision + 489", ok,
                copy1 == null ? "no copy 1, count " + ledger.count()
                        : "owner " + copy1.ownerName() + ", " + copy1.state() + ", decided at " + decidedAt + " (t == 1 seen at deathTime "
                        + deathTimeSeen + "), claimed " + copy1.claimedGameTime() + ", deliverAfter " + copy1.deliverAfter()
                        + " (+" + (copy1.deliverAfter() - copy1.claimedGameTime()) + ")");
        if (copy1 == null) throw new IllegalStateException("no copy 1");
        tokenAtDecision = copy1.token();

        final CompoundTag disk = readLedgerFile(server);
        boolean copyOnDisk = false;
        final ListTag copies = disk.getList("Copies", Tag.TAG_COMPOUND);
        for (int i = 0; i < copies.size(); i++) {
            final CompoundTag t = copies.getCompound(i);
            if (t.getBoolean("Limited") && t.getInt("N") == 1 && t.hasUUID("Owner") && t.getUUID("Owner").equals(a.getUUID())) copyOnDisk = true;
        }
        boolean titanOnDisk = false;
        final ListTag decided = disk.getList("Decided", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < decided.size(); i++) if (NbtUtils.loadUUID(decided.get(i)).equals(titan.getUUID())) titanOnDisk = true;
        check("3 decision: the Titan is in decidedTitans, and the ledger file on disk already holds both",
                ledger.isDecided(titan.getUUID()) && copyOnDisk && titanOnDisk,
                "in memory " + ledger.isDecided(titan.getUUID()) + ", on disk: copy " + copyOnDisk + ", Titan " + titanOnDisk);

        final int before = ledger.copies().size();
        TitanSpears.decide(level, titan);
        chat("decision again");
        check("3 decision: deciding the same Titan a second time adds nothing", ledger.copies().size() == before && ledger.count() == 1,
                "copies " + before + " -> " + ledger.copies().size() + ", count " + ledger.count());
    }

    // ---- 4. delivery ----------------------------------------------------------------------------------------

    private void delivery(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        a.setHealth(0F);
        final int whileDead = TitanSpears.deliver(server, a);
        check("4 delivery: A dead at deliverAfter gets nothing, the copy stays PENDING",
                whileDead == 0 && copy1.state() == TitanSpearLedger.State.PENDING && spears(a).isEmpty(),
                "given " + whileDead + ", " + copy1.state() + ", spears held " + spears(a).size());
        a.setHealth(a.getMaxHealth());
        final int given = TitanSpears.deliver(server, a);
        chat("delivery");
        final List<ItemStack> held = spears(a);
        final ItemStack s = held.isEmpty() ? ItemStack.EMPTY : held.get(0);
        final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
        final SpearState st = s.get(WakingComponents.TITAN_SPEAR_STATE.get());
        final boolean ok = given == 1 && held.size() == 1 && m != null && m.n() == 1 && m.cap() == 5 && m.limited()
                && m.owner().equals(a.getUUID()) && m.token() == copy1.token() && st == SpearState.OK
                && copy1.state() == TitanSpearLedger.State.DELIVERED && copy1.token() != tokenAtDecision;
        check("4 delivery: A alive gets one spear marked n=1 cap=5 limited, owner A, the ledger's current token, state OK; "
                        + "the copy is DELIVERED and its token was rotated", ok,
                "given " + given + ", held " + held.size() + ", mark " + (m == null ? "none" : m.n() + "/" + m.cap() + " limited=" + m.limited()
                        + " engraved " + m.ownerName() + " token current " + (m.token() == copy1.token())) + ", state " + st + ", copy "
                        + copy1.state() + ", rotated " + (copy1.token() != tokenAtDecision));
        check("4 ceremony: the delivery started one claim ceremony, its sound not yet sent",
                TitanSpears.ceremonies == 1 && TitanSpears.ceremonySounds == 0,
                "started " + TitanSpears.ceremonies + ", sounds " + TitanSpears.ceremonySounds);
        final AdvancementHolder adv = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("wakingworld", "titan_spear"));
        final Criterion<?> won = adv == null ? null : adv.value().criteria().get("won");
        final boolean parsed = won != null && won.trigger() == WakingTriggers.TITAN_SPEAR_WON.get()
                && won.triggerInstance() instanceof ValueTrigger.Instance vi && vi.matches(1) && vi.matches(5)
                && adv.value().parent().isPresent() && "wakingworld:titan".equals(adv.value().parent().get().toString())
                && adv.value().display().isPresent() && !adv.value().display().get().shouldAnnounceChat();
        check("4 advancement: titan_spear loads, hangs under wakingworld:titan, fires on titan_spear_won for any copy number and does not announce in chat",
                parsed, adv == null ? "no such advancement" : "criteria " + adv.value().criteria().keySet());
        // a FakePlayer's PlayerAdvancements is not the player list's, so the criterion cannot complete for it on this rig: the
        // probe checks that the trigger was fired, once, for the winner (the criterion above is what it reaches)
        check("4 trigger: the delivery fired titan_spear_won once, for copy 1",
                TitanSpears.wonFired == 1 && TitanSpears.wonLast == 1, "fired " + TitanSpears.wonFired + ", last copy " + TitanSpears.wonLast);
    }

    // ---- 5. pass-down and the cap ---------------------------------------------------------------------------

    private void passDown(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        chat("before pass-down");
        ledger.setLevel(copy1, 4);                                     // "already has one": A's I/5 cannot awaken further
        final Map<UUID, TitanSpears.Dealt> ac = new LinkedHashMap<>();
        ac.put(a.getUUID(), new TitanSpears.Dealt(a.getScoreboardName(), 70, 1));
        ac.put(c.getUUID(), new TitanSpears.Dealt(c.getScoreboardName(), 30, 2));
        final TitanSpears.Award w2 = TitanSpears.award(level, ac, true);
        final List<String> l2 = chat("award 2");
        check("5 pass-down: top A already has one at Awakening IV, #2 C at 30 % gets copy II/5", w2.result().reason() == SpearRules.Reason.PASSED
                        && w2.copy() != null && w2.copy().owner().equals(c.getUUID()) && w2.copy().n() == 2 && l2.contains("chat.wakingworld.titan_spear.passed"),
                w2.result().reason() + " " + label(w2) + ", chat " + l2);
        final TitanSpears.Award w3 = TitanSpears.award(level, map(d, 50), true);
        oldStack3 = w3.copy() == null ? ItemStack.EMPTY : TitanSpears.makeStack(server, w3.copy());
        final List<String> l3 = chat("award 3");
        final TitanSpears.Award w4 = TitanSpears.award(level, map(e, 50), true);
        final List<String> l4 = chat("award 4");
        final TitanSpears.Award w5 = TitanSpears.award(level, map(f, 50), true);
        final List<String> l5 = chat("award 5");
        final TitanSpears.Award w6 = TitanSpears.award(level, map(g, 50), true);
        final List<String> l6 = chat("award 6");
        check("5 cap: fresh D, E and F win copies III, IV and V; then G gets ALL_CLAIMED",
                owns(w3, d, 3) && owns(w4, e, 4) && owns(w5, f, 5) && w6.result().reason() == SpearRules.Reason.ALL_CLAIMED && w6.copy() == null
                        && l6.contains("chat.wakingworld.titan_spear.all_claimed"),
                label(w3) + ", " + label(w4) + ", " + label(w5) + ", G " + label(w6));
        final int[] used = new int[6];
        for (TitanSpearLedger.Copy cp : ledger.copies()) if (cp.limited() && cp.n() >= 1 && cp.n() <= 5) used[cp.n()]++;
        boolean once = true;
        for (int n = 1; n <= 5; n++) once &= used[n] == 1;
        check("5 cap: the count stays 5 and every number 1-5 is used once", ledger.count() == 5 && once && ledger.copy(true, 6) == null,
                "count " + ledger.count() + ", numbers used " + java.util.Arrays.toString(java.util.Arrays.copyOfRange(used, 1, 6)));
        final int last = count(l2, "last") + count(l3, "last") + count(l4, "last") + count(l5, "last") + count(l6, "last");
        check("5 cap: the 'last' line is sent once, with the claim of copy 5", last == 1 && count(l5, "last") == 1,
                "last lines " + last + ", with copy 5 " + count(l5, "last"));
    }

    private static boolean owns(final TitanSpears.Award w, final FakePlayer p, final int n) {
        return w.result().reason() == SpearRules.Reason.TOP && w.copy() != null && w.copy().limited() && w.copy().n() == n
                && w.copy().owner().equals(p.getUUID());
    }

    // ---- 6. unlimited ----------------------------------------------------------------------------------------

    private void unlimitedAwards(final ServerLevel level) {
        final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
        final TitanSpears.Award w1 = TitanSpears.award(level, map(a, 50), false);
        if (w1.copy() != null) ledger.setLevel(w1.copy(), 4);          // "already has one": a second free award is a new copy
        free2 = TitanSpears.award(level, map(a, 50), false);
        chat("free awards");
        final boolean ok = w1.copy() != null && free2.copy() != null
                && !w1.copy().limited() && w1.copy().n() == 1 && w1.copy().cap() == 0 && w1.copy().mark().cap() == 0 && "I".equals(w1.copy().label())
                && !free2.copy().limited() && free2.copy().n() == 2 && free2.copy().cap() == 0 && "II".equals(free2.copy().label())
                && w1.copy().owner().equals(a.getUUID()) && free2.copy().owner().equals(a.getUUID()) && ledger.count() == 5;
        check("6 unlimited: two awards for A give Copy I and Copy II, limited=false, cap=0; the limited count is still 5", ok,
                label(w1) + " cap " + (w1.copy() == null ? "-" : w1.copy().cap()) + ", " + label(free2) + ", count " + ledger.count());
        if (free2.copy() == null) throw new IllegalStateException("no free copy");
    }

    private void unlimitedDelivery(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final int given = TitanSpears.deliver(server, a);
        chat("free delivery");
        ItemStack free = ItemStack.EMPTY, limited = ItemStack.EMPTY;
        int freeSlot = -1, limitedSlot = -1;
        for (int i = 0; i < a.getInventory().getContainerSize(); i++) {
            final ItemStack s = a.getInventory().getItem(i);
            final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m == null) continue;
            if (!m.limited() && free.isEmpty()) {
                free = s;
                freeSlot = i;
            } else if (m.limited() && limited.isEmpty()) {
                limited = s;
                limitedSlot = i;
            }
        }
        if (free.isEmpty() || limited.isEmpty()) throw new IllegalStateException("A holds no free or no limited copy (given " + given + ")");
        // the state comes from inventoryTick alone: take it off first
        free.remove(WakingComponents.TITAN_SPEAR_STATE.get());
        limited.remove(WakingComponents.TITAN_SPEAR_STATE.get());
        free.getItem().inventoryTick(free, level, a, freeSlot, false);
        limited.getItem().inventoryTick(limited, level, a, limitedSlot, limitedSlot == a.getInventory().selected);
        final SpearState fs = free.get(WakingComponents.TITAN_SPEAR_STATE.get());
        final SpearState ls = limited.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        check("6 ceremony: 489 ticks on, A's ceremony has ended and sent the claim sound once; the free copy's delivery started another",
                TitanSpears.ceremonySounds == 1 && TitanSpears.ceremonies == 2,
                "started " + TitanSpears.ceremonies + ", sounds " + TitanSpears.ceremonySounds);
        check("6 ceremony: the claim sound was sent at volume 3.0 (heard about 48 blocks away, plan 4)",
                TitanSpears.ceremonyVolume == 3.0f, "volume " + TitanSpears.ceremonyVolume);
        check("6 unlimited: a delivered free copy turns HOLLOW_UNWON after one inventoryTick on this limited rig (I/5 stays OK)",
                given == 2 && fs == SpearState.HOLLOW_UNWON && ls == SpearState.OK,
                "given " + given + ", free copy " + fs + ", I/5 " + ls);
    }

    // ---- 7a. the awakening (plan 2 section 7.1) ----------------------------------------------------------------

    /** A's free Copy I is at IV and Copy II at I: a third free Titan for A queues one level on Copy II. */
    private void awakenAward(final ServerLevel level) {
        final TitanSpearLedger ledger = TitanSpearLedger.get(level.getServer());
        final int size = ledger.copies().size(), freeNext = ledger.freeNext(), count = ledger.count();
        final long now = level.getGameTime();
        final TitanSpears.Award up = TitanSpears.award(level, map(a, 50), false);
        final List<String> lines = chat("free upgrade");
        final TitanSpearLedger.Copy f2 = ledger.copy(false, 2);
        check("7a awakening: A's free copies are at IV and I, so a free Titan won by A queues one level on Copy II for decision + 489 "
                        + "instead of a new copy; the copies, the free counter and the count stay, no claim line",
                up.result().reason() == SpearRules.Reason.TOP_UPGRADE && up.result().upgradeN() == 2 && up.copy() == f2 && f2.level() == 1
                        && f2.pendingLevels() == 1 && f2.levelAfter() == now + 489 && ledger.copies().size() == size
                        && ledger.freeNext() == freeNext && ledger.count() == count && !lines.contains("chat.wakingworld.titan_spear.claimed_free"),
                up.result().reason() + " copy " + up.result().upgradeN() + ", level " + f2.level() + " +" + f2.pendingLevels() + " at "
                        + f2.levelAfter() + " (now " + now + "), copies " + size + " -> " + ledger.copies().size() + ", next free " + freeNext
                        + " -> " + ledger.freeNext() + ", chat " + lines);
        upLevelAfter = f2.levelAfter();
    }

    /** One tick before {@code levelAfter} a delivery to the holder lands nothing. */
    private void notYet(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger.Copy f2 = TitanSpearLedger.get(server).copy(false, 2);
        awakeningsBefore = TitanSpears.awakenings;
        ceremoniesBefore = TitanSpears.ceremonies;
        wonBefore = TitanSpears.wonFired;
        chat("before the awakening");
        final long now = level.getGameTime();
        TitanSpears.deliver(server, a);
        final List<String> lines = chat("one tick early");
        check("7a awakening: at levelAfter - 1 a delivery to A lands nothing - Copy II is still at I with one level pending",
                now == upLevelAfter - 1 && f2.level() == 1 && f2.pendingLevels() == 1 && TitanSpears.awakenings == awakeningsBefore
                        && !lines.contains("chat.wakingworld.titan_spear.awakened"),
                "now " + now + ", levelAfter " + upLevelAfter + ", level " + f2.level() + " +" + f2.pendingLevels() + ", awakenings "
                        + (TitanSpears.awakenings - awakeningsBefore) + ", chat " + lines);
    }

    /**
     * At {@code levelAfter} it lands: Awakening II with Shard Volley, the awakened line, no claim ceremony and no advancement.
     * The tick's delivery pass only reaches the server's player list, which holds no FakePlayer, so the probe calls the
     * same {@link TitanSpears#deliver} the pass calls, in the first tick it may land.
     */
    private void landing(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger.Copy f2 = TitanSpearLedger.get(server).copy(false, 2);
        final long now = level.getGameTime();
        TitanSpears.deliver(server, a);
        final List<String> lines = chat("awakening");
        check("7a awakening: at levelAfter it lands at A - Awakening II with Shard Volley unlocked, nothing pending, one awakening, "
                        + "the awakened line; no claim ceremony and no titan_spear_won",
                now - upLevelAfter <= 20 && f2.level() == 2 && Ability.has(f2.unlocked(), Ability.VOLLEY) && f2.pendingLevels() == 0
                        && f2.levelAfter() == 0 && TitanSpears.awakenings == awakeningsBefore + 1 && TitanSpears.ceremonies == ceremoniesBefore
                        && TitanSpears.wonFired == wonBefore && lines.contains("chat.wakingworld.titan_spear.awakened"),
                "now - levelAfter " + (now - upLevelAfter) + ", level " + f2.level() + " unlocked " + f2.unlocked() + " +" + f2.pendingLevels()
                        + ", awakenings +" + (TitanSpears.awakenings - awakeningsBefore) + ", claim ceremonies +"
                        + (TitanSpears.ceremonies - ceremoniesBefore) + ", won +" + (TitanSpears.wonFired - wonBefore) + ", chat " + lines);
    }

    // ---- 7. restart safety -----------------------------------------------------------------------------------

    private void restart(final ServerLevel level) throws java.io.IOException {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger live = TitanSpearLedger.get(server);
        // what W2 adds to a copy: 17 hand-overs on free Copy I (16 are kept), V/5 lying somewhere; free Copy II has a level pending
        final TitanSpearLedger.Copy free1 = live.copy(false, 1), c5 = live.copy(true, 5);
        for (int i = 0; i < 17; i++) {
            live.addTransfer(free1, new TitanSpearLedger.Transfer(a.getUUID(), "SpearA", b.getUUID(), "SpearB", 100 + i, 1000L + i, i));
        }
        live.markLying(c5, new BlockPos(11, 70, -13), "minecraft:overworld", 4321L);
        live.setDirty();
        server.overworld().getDataStorage().save();
        final TitanSpearLedger back = TitanSpearLedger.FACTORY.deserializer().apply(readLedgerFile(server), server.registryAccess());
        final Map<String, Object> want = live.fields(), got = back.fields();
        String diff = "none";
        for (Map.Entry<String, Object> en : want.entrySet()) {
            if (!java.util.Objects.equals(en.getValue(), got.get(en.getKey()))) {
                diff = en.getKey() + ": " + en.getValue() + " -> " + got.get(en.getKey());
                break;
            }
        }
        if (want.size() != got.size() && "none".equals(diff)) diff = "field count " + want.size() + " -> " + got.size();
        check("7 restart: the ledger read back from disk equals the live one field by field", back != live && want.equals(got),
                "limitedNext " + back.limitedNext() + ", freeNext " + back.freeNext() + ", decidedTitans " + back.decidedTitans().size()
                        + ", copies " + back.copies().size() + ", first difference " + diff);
        final TitanSpearLedger.Copy bf1 = back.copy(false, 1), bf2 = back.copy(false, 2), b5 = back.copy(true, 5), b1 = back.copy(true, 1);
        check("7 restart: what W2 adds comes back - the holder, a pending level, the snapshot, where a spear lies, the last 16 of 17 hand-overs",
                bf1 != null && bf1.transfers().size() == 16 && bf1.transfers().get(0).price() == 101 && bf1.lastTransfer() == 1016L
                        && bf2 != null && bf2.pendingLevels() == 1 && bf2.levelAfter() == upLevelAfter
                        && b5 != null && b5.lying() && b5.lyingPos().equals(new BlockPos(11, 70, -13)) && "minecraft:overworld".equals(b5.lyingDim())
                        && b5.lyingSince() == 4321L && b1 != null && b1.snapshot() != null && b1.holder().equals(a.getUUID()) && "SpearA".equals(b1.holderName()),
                "transfers " + (bf1 == null ? "-" : bf1.transfers().size() + " first price " + (bf1.transfers().isEmpty() ? "-" : bf1.transfers().get(0).price())
                        + " last " + bf1.lastTransfer()) + ", Copy II pending " + (bf2 == null ? "-" : bf2.pendingLevels() + " at " + bf2.levelAfter())
                        + ", V/5 lying " + (b5 != null && b5.lying()) + ", I/5 snapshot " + (b1 != null && b1.snapshot() != null)
                        + ", holder " + (b1 == null ? "-" : b1.holderName()));
    }

    // ---- 8. hand-off and reissue -----------------------------------------------------------------------------

    private void handOff(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        // I/5 into A's main hand
        int slot1 = -1;
        for (int i = 0; i < a.getInventory().items.size(); i++) {
            final SpearMark m = a.getInventory().items.get(i).get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && m.limited() && m.n() == 1) slot1 = i;
        }
        if (slot1 < 0 || slot1 > 8) throw new IllegalStateException("I/5 is not on A's hotbar: slot " + slot1);
        a.getInventory().selected = slot1;
        final ItemStack held = a.getMainHandItem();
        final ItemStack before = held.copy();
        final long t0 = copy1.token();

        final ItemStack notIt = TitanSpears.takeForThrow(a, InteractionHand.MAIN_HAND, held.copy());
        final ItemStack offhand = TitanSpears.takeForThrow(a, InteractionHand.OFF_HAND);
        final int slot = TitanSpears.slotOf(a, InteractionHand.MAIN_HAND);
        final ItemStack thrown = TitanSpears.takeForThrow(a, InteractionHand.MAIN_HAND);
        final long t1 = copy1.token();
        final SpearMark tm = thrown == null ? null : thrown.get(WakingComponents.TITAN_SPEAR_MARK.get());
        final ItemStack empty = TitanSpears.takeForThrow(a, InteractionHand.MAIN_HAND);
        check("8 throw: takeForThrow returns the very object from the main hand, empties the slot and rotates the token; "
                        + "another object, the empty offhand and the now empty hand give null",
                thrown == held && a.getInventory().getItem(slot).isEmpty() && t1 != t0 && tm != null && tm.token() == t1
                        && notIt == null && offhand == null && empty == null,
                "same object " + (thrown == held) + ", slot " + slot + " empty " + a.getInventory().getItem(slot).isEmpty()
                        + ", rotated " + (t1 != t0) + ", stack has the new token " + (tm != null && tm.token() == t1)
                        + ", other object " + notIt + ", offhand " + offhand + ", empty hand " + empty);
        if (thrown == null) throw new IllegalStateException("nothing was taken for the throw");

        final boolean back = TitanSpears.giveBack(a, thrown, slot);
        final long t2 = copy1.token();
        final SpearMark bm = thrown.get(WakingComponents.TITAN_SPEAR_MARK.get());
        final SpearState oldState = TitanSpears.stateOf(before, server);
        check("8 catch: giveBack puts the same stack into the remembered slot and rotates again; the stack from before the throw is HOLLOW_STALE",
                back && a.getInventory().getItem(slot) == thrown && t2 != t1 && bm != null && bm.token() == t2
                        && oldState == SpearState.HOLLOW_STALE && TitanSpears.stateOf(thrown, server) == SpearState.OK,
                "in the slot " + (a.getInventory().getItem(slot) == thrown) + ", rotated " + (t2 != t1) + ", old stack " + oldState
                        + ", caught stack " + TitanSpears.stateOf(thrown, server));

        // reissue copy 3 to D: its old stack from step 5 goes stale
        final TitanSpearLedger.Copy copy3 = ledger.copy(true, 3);
        final SpearState oldBefore = TitanSpears.stateOf(oldStack3, server);
        final long r0 = copy3.token();
        TitanSpears.reissue(server, true, 3, d);
        chat("reissue");
        ItemStack dStack = ItemStack.EMPTY;
        for (ItemStack s : spears(d)) {
            final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && m.limited() && m.n() == 3) dStack = s;
        }
        final SpearMark dm = dStack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        check("8 reissue: copy 3's token changed, its old stack is HOLLOW_STALE, and D holds the fresh one",
                copy3.token() != r0 && oldBefore == SpearState.OK && TitanSpears.stateOf(oldStack3, server) == SpearState.HOLLOW_STALE
                        && dm != null && dm.token() == copy3.token() && dm.owner().equals(d.getUUID())
                        && copy3.state() == TitanSpearLedger.State.DELIVERED,
                "rotated " + (copy3.token() != r0) + ", old stack " + oldBefore + " -> " + TitanSpears.stateOf(oldStack3, server)
                        + ", D's stack " + (dm == null ? "none" : dm.label() + " current " + (dm.token() == copy3.token())) + ", " + copy3.state());

        // one limited copy per player: copy 4 does not go to C, who holds II/5
        final TitanSpearLedger.Copy copy4 = ledger.copy(true, 4);
        final long k0 = copy4.token();
        final String refusal = TitanSpears.reissueRefusal(server, true, 4, c);
        final TitanSpearLedger.Copy refused = TitanSpears.reissue(server, true, 4, c);
        check("8 reissue refused: copy 4 does not go to C, who holds II/5 (one limited copy per player); its token and holder stay",
                refusal != null && refusal.contains("II/5") && refused == null && copy4.token() == k0 && copy4.holder().equals(e.getUUID()),
                "refusal '" + refusal + "', returned " + (refused == null ? "null" : refused.label()) + ", token kept " + (copy4.token() == k0)
                        + ", holder " + copy4.holderName());

        // C's own II/5, due since step 5, is a claim: its delivery fires titan_spear_won
        final int firedBefore = TitanSpears.wonFired;
        TitanSpears.deliver(server, c);
        chat("C's claim");
        check("8 trigger: C's own II/5 fires titan_spear_won when it is delivered",
                TitanSpears.wonFired == firedBefore + 1 && TitanSpears.wonLast == 2,
                "fired " + (TitanSpears.wonFired - firedBefore) + " more, last copy " + TitanSpears.wonLast);

        // full hands in creative: vanilla's Inventory.add deletes what a creative player cannot fit; the copy must lie at their
        // feet. G holds no copy, so copy 4 may go to G - as a return: no titan_spear_won
        final BlockPos stand = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX + 30, 0, SZ + 30));
        g.setGameMode(GameType.CREATIVE);
        g.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        for (int i = 0; i < g.getInventory().items.size(); i++) g.getInventory().items.set(i, new ItemStack(Blocks.DIRT));
        final int firedBefore2 = TitanSpears.wonFired;
        final TitanSpearLedger.Copy toG = TitanSpears.reissue(server, true, 4, g);
        chat("reissue to full hands");
        final List<ThrownTitanSpear> lying = level.getEntitiesOfClass(ThrownTitanSpear.class, g.getBoundingBox().inflate(4),
                sp -> sp.state() == ThrownTitanSpear.State.LYING);
        final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, g.getBoundingBox().inflate(4),
                ie -> ie.getItem().is(WakingItems.TITAN_SPEAR.get()));
        final SpearMark fm = lying.size() == 1 ? lying.get(0).getStack().get(WakingComponents.TITAN_SPEAR_MARK.get()) : null;
        check("8 full hands: a reissue to G (who holds no copy), creative with a full inventory, lays copy 4 at G's feet as one lying spear "
                        + "bound to G, not into nothing and not as an item; no titan_spear_won",
                toG == copy4 && copy4.holder().equals(g.getUUID()) && copy4.state() == TitanSpearLedger.State.DELIVERED && copy4.lying()
                        && fm != null && fm.n() == 4 && fm.token() == copy4.token() && items.isEmpty() && spears(g).isEmpty()
                        && TitanSpears.wonFired == firedBefore2,
                copy4.state() + ", holder " + copy4.holderName() + ", lying " + copy4.lying() + ", lying spears near G " + lying.size()
                        + ", current token " + (fm != null && fm.token() == copy4.token()) + ", spear items " + items.size()
                        + ", spears in G's inventory " + spears(g).size() + ", won +" + (TitanSpears.wonFired - firedBefore2));
        g.setGameMode(GameType.SURVIVAL);

        // the void fallback: a point far under the world floor comes up onto the ground of its column
        final BlockPos column = new BlockPos(SX - 40, 0, SZ - 40);
        final BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        level.setBlockAndUpdate(top, Blocks.STONE.defaultBlockState());
        final Vec3 deep = new Vec3(column.getX() + 0.5, level.getMinBuildHeight() - 80, column.getZ() + 0.5);
        final Vec3 safe = TitanSpears.safeGround(level, deep);
        final BlockPos at = BlockPos.containing(safe);
        final boolean onGround = safe.y >= level.getMinBuildHeight()
                && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
                && level.getBlockState(at).getCollisionShape(level, at).isEmpty();
        check("8 void: safeGround for a point 80 blocks under the world floor gives a point on solid ground", onGround,
                "from y " + deep.y + " to " + round(safe.x) + " " + round(safe.y) + " " + round(safe.z) + ", standing on "
                        + level.getBlockState(at.below()).getBlock());

        // and a protected drop there takes the very same stack, for its owner only
        final ItemStack loose = new ItemStack(WakingItems.TITAN_SPEAR.get());
        final ItemEntity item = (ItemEntity) TitanSpears.dropProtected(level, deep, loose, a.getUUID());
        final CompoundTag it = item.saveWithoutId(new CompoundTag());
        final boolean protectedDrop = item.getItem() == loose && item.isInvulnerable() && item.getY() >= level.getMinBuildHeight()
                && it.hasUUID("Owner") && it.getUUID("Owner").equals(a.getUUID()) && it.getShort("Age") == -32768;
        check("8 drop: dropProtected lays the same stack on the ground, invulnerable, never despawning, for its owner only", protectedDrop,
                "same stack " + (item.getItem() == loose) + ", invulnerable " + item.isInvulnerable() + ", y " + round(item.getY())
                        + ", owner " + (it.hasUUID("Owner") && it.getUUID("Owner").equals(a.getUUID())) + ", age " + it.getShort("Age"));
        item.discard();
    }


    // ---- 9. the operator commands ----------------------------------------------------------------------------

    /** A command source that keeps what it is told. */
    private static final class Capture implements CommandSource {
        private final List<String> lines = new ArrayList<>();

        @Override
        public void sendSystemMessage(final Component message) {
            lines.add(message.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }

    /** Runs a command line as the server console (permission 4), or at the given permission, and returns what it printed. */
    private static List<String> run(final MinecraftServer server, final String command, final int permission) {
        final Capture capture = new Capture();
        final CommandSourceStack source = server.createCommandSourceStack().withSource(capture).withPermission(permission);
        server.getCommands().performPrefixedCommand(source, command);
        return capture.lines;
    }

    private void commands(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);

        final List<String> count = run(server, "wakingworld titanspear count", 4);
        check("9 count: prints 5/5 limited (and the two free copies)",
                count.size() == 1 && count.get(0).contains("5/5 limited") && count.get(0).contains("2 free"), String.valueOf(count));

        final List<String> list = run(server, "wakingworld titanspear list", 4);
        int limitedRows = 0, freeRows = 0;
        for (String row : list) {
            if (row.startsWith("limited ")) limitedRows++;
            else if (row.startsWith("free ")) freeRows++;
        }
        check("9 list: five limited rows and two free ones, I/5 first with its owner and DELIVERED",
                limitedRows == 5 && freeRows == 2 && list.get(0).startsWith("limited I/5") && list.get(0).contains("SpearA")
                        && list.get(0).contains("DELIVERED"),
                list.size() + " lines, first: " + (list.isEmpty() ? "-" : list.get(0)));
        String rowI = "", rowIV = "", rowV = "", rowFreeII = "";
        for (String row : list) {
            if (row.startsWith("limited I/5")) rowI = row;
            if (row.startsWith("limited IV/5")) rowIV = row;
            if (row.startsWith("limited V/5")) rowV = row;
            if (row.startsWith("free II")) rowFreeII = row;
        }
        check("9 list: a row shows the Awakening, a holder who is not the owner, levels on their way and where a spear lies",
                rowI.contains("Awakening IV") && !rowI.contains("holder ") && rowIV.contains("holder SpearG") && rowFreeII.contains("+1 pending")
                        && rowV.contains("lying at 11 70 -13 in minecraft:overworld"),
                rowI + " | " + rowIV + " | " + rowV + " | " + rowFreeII);

        final List<String> h1 = run(server, "wakingworld titanspear history free 1", 4);
        final List<String> h3 = run(server, "wakingworld titanspear history 3", 4);
        final List<String> h9 = run(server, "wakingworld titanspear history 9", 4);
        check("9 history: free Copy I shows its claim, Awakening IV, its holder and its 16 kept hand-overs; III/5 has none yet; no copy 9",
                h1.size() == 3 + 16 && h1.get(0).contains("claimed by SpearA") && h1.get(1).contains("Awakening IV") && h1.get(2).contains("holder SpearA")
                        && h1.get(3).contains("SpearA -> SpearB, 101 Ink") && h3.size() == 4 && h3.get(3).contains("no hand-overs yet")
                        && h9.size() == 1 && h9.get(0).contains("no limited copy 9"),
                h1.size() + " lines: " + (h1.size() > 3 ? h1.subList(0, 4) : h1) + " | " + h3 + " | " + h9);

        // a LOST copy and a clone mark show in the list
        final TitanSpearLedger.Copy c5 = ledger.copy(true, 5);
        ledger.markLost(c5, new BlockPos(7, 64, -9), "minecraft:the_end", 12000L * 3);
        ledger.markClone(ledger.copy(true, 2));
        final List<String> list2 = run(server, "wakingworld titanspear list", 4);
        String lostRow = "", cloneRow = "";
        for (String row : list2) {
            if (row.startsWith("limited V/5")) lostRow = row;
            if (row.startsWith("limited II/5")) cloneRow = row;
        }
        check("9 list: a LOST copy shows its position, dimension and time; a clone shows a !",
                lostRow.contains("LOST at 7 64 -9 in minecraft:the_end, world day 2") && cloneRow.endsWith("!"),
                lostRow + " | " + cloneRow);
        ledger.markSeen(c5, e.getUUID(), "SpearE", 0L);                // back to DELIVERED

        // the owner is not on the player list (a FakePlayer), so the reissue waits as PENDING; the delivery pass then gives it
        final long t0 = ledger.copy(true, 3).token();
        final List<String> out3 = run(server, "wakingworld titanspear reissue 3", 4);
        final long t1 = ledger.copy(true, 3).token();
        final TitanSpearLedger.State pending3 = ledger.copy(true, 3).state();
        final int given3 = TitanSpears.deliver(server, d);
        ItemStack fresh3 = ItemStack.EMPTY;
        for (ItemStack s : spears(d)) {
            final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && m.limited() && m.n() == 3 && m.token() == ledger.copy(true, 3).token()) fresh3 = s;
        }
        check("9 reissue 3: copy 3's token changed, the line names its owner D, the copy waits PENDING for D and the next delivery gives D the fresh stack",
                t1 != t0 && out3.size() == 1 && out3.get(0).contains("limited III/5") && out3.get(0).contains("SpearD")
                        && pending3 == TitanSpearLedger.State.PENDING && given3 == 1 && !fresh3.isEmpty()
                        && ledger.copy(true, 3).state() == TitanSpearLedger.State.DELIVERED,
                "token changed " + (t1 != t0) + ", " + pending3 + ", given " + given3 + ", D holds it " + !fresh3.isEmpty() + ", " + out3);

        final long f0 = ledger.copy(false, 1).token();
        final List<String> outF = run(server, "wakingworld titanspear reissue free 1", 4);
        final long f1 = ledger.copy(false, 1).token();
        final int givenF = TitanSpears.deliver(server, a);
        boolean aHasFree = false;
        for (ItemStack s : spears(a)) {
            final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && !m.limited() && m.n() == 1 && m.token() == ledger.copy(false, 1).token()) aHasFree = true;
        }
        check("9 reissue free 1: the free copy's token changed and A holds the fresh stack",
                f1 != f0 && givenF == 1 && aHasFree && outF.size() == 1 && outF.get(0).contains("free I") && outF.get(0).contains("SpearA"),
                "token changed " + (f1 != f0) + ", given " + givenF + ", A holds it " + aHasFree + ", " + outF);

        final long n0 = ledger.copy(true, 3).token();
        final List<String> noPlayer = run(server, "wakingworld titanspear reissue 3 NoSuchPlayer", 4);
        check("9 reissue 3 NoSuchPlayer: the player argument is parsed, nobody is found and the copy is left alone",
                noPlayer.size() == 1 && noPlayer.get(0).contains("No player was found") && ledger.copy(true, 3).token() == n0, String.valueOf(noPlayer));

        final int copiesBefore = ledger.copies().size();
        final List<String> none = run(server, "wakingworld titanspear reissue 9", 4);
        check("9 reissue 9: there is no copy 9, a failure line and nothing is added",
                none.size() == 1 && none.get(0).contains("no limited copy 9") && ledger.copies().size() == copiesBefore, String.valueOf(none));

        // awaken: one level now, at its holder (F is not here, so it waits); refused at IV
        final TitanSpearLedger.Copy c5w = ledger.copy(true, 5);
        final int lvl5 = c5w.level();
        final List<String> aw5 = run(server, "wakingworld titanspear awaken 5", 4);
        final List<String> aw1 = run(server, "wakingworld titanspear awaken 1", 4);
        check("9 awaken: copy 5 gets one level pending from now (its holder F is not here, so it waits); I/5 at IV is refused",
                c5w.level() == lvl5 && c5w.pendingLevels() == 1 && c5w.levelAfter() <= level.getGameTime() && aw5.size() == 1
                        && aw5.get(0).contains("V/5") && aw5.get(0).contains("SpearF") && aw1.size() == 1 && aw1.get(0).contains("Not awakened")
                        && ledger.copy(true, 1).pendingLevels() == 0,
                "copy 5 level " + c5w.level() + " +" + c5w.pendingLevels() + " at " + c5w.levelAfter() + ", " + aw5 + " | " + aw1);

        final List<String> low = run(server, "wakingworld titanspear count", 0);
        final long t2 = ledger.copy(true, 3).token();
        run(server, "wakingworld titanspear reissue 3", 1);
        check("9 permission: below permission 2 the commands are refused and change nothing",
                ledger.copy(true, 3).token() == t2 && (low.isEmpty() || !low.get(0).contains("5/5 limited")),
                "count printed no figure: " + (low.isEmpty() || !low.get(0).contains("5/5 limited")) + ", lines " + low.size());
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private void hit(final ColossusPart part, final FakePlayer who, final float amount) {
        titan.invulnerableTime = 0;
        titan.hurtPart(part, titan.level().damageSources().playerAttack(who), amount);
    }

    private ColossusPart corePart(final int core) {
        for (PartEntity<?> p : titan.getParts()) if (p instanceof ColossusPart cp && cp.core == core) return cp;
        return null;
    }

    private ColossusPart armourPart() {
        for (PartEntity<?> p : titan.getParts()) if (p instanceof ColossusPart cp && cp.core < 0) return cp;
        return null;
    }

    private static double dealt(final Map<UUID, TitanSpears.Dealt> m, final FakePlayer p) {
        final TitanSpears.Dealt x = m.get(p.getUUID());
        return x == null ? 0 : x.damage();
    }

    private static Map<UUID, TitanSpears.Dealt> map(final FakePlayer p, final double damage) {
        final Map<UUID, TitanSpears.Dealt> m = new LinkedHashMap<>();
        m.put(p.getUUID(), new TitanSpears.Dealt(p.getScoreboardName(), damage, 1));
        return m;
    }

    private static String names(final Map<UUID, TitanSpears.Dealt> m) {
        final StringBuilder sb = new StringBuilder("[");
        for (TitanSpears.Dealt x : m.values()) {
            if (sb.length() > 1) sb.append(", ");
            sb.append(x.name()).append(' ').append(round(x.damage()));
        }
        return sb.append(']').toString();
    }

    private static List<ItemStack> spears(final FakePlayer p) {
        final List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            final ItemStack s = p.getInventory().getItem(i);
            if (s.is(WakingItems.TITAN_SPEAR.get())) out.add(s);
        }
        return out;
    }

    private static CompoundTag readLedgerFile(final MinecraftServer server) throws java.io.IOException {
        // NeoForge 21.1 takes the snapshot at once and writes it on its IO worker, in order: wait for that write
        IOUtilities.waitUntilIOWorkerComplete();
        final Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(TitanSpearLedger.NAME + ".dat");
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompound("data");
    }

    /** Logs and returns the chat lines sent since the last call. */
    private static List<String> chat(final String when) {
        final List<String> out = new ArrayList<>();
        while (!TitanSpears.CHAT_LOG.isEmpty()) out.add(TitanSpears.CHAT_LOG.pollFirst());
        for (String k : out) LOG.info(TAG + "CHAT {} ({})", k, when);
        return out;
    }

    private static int count(final List<String> lines, final String last) {
        int n = 0;
        for (String k : lines) if (k.endsWith("." + last)) n++;
        return n;
    }

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private void finish(final ServerLevel level) {
        LOG.info(TAG + "RESULT titanspear: {}", failures == 0 ? "PASS" : "FAIL");
        stage = 99;
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void next() {
        stage++;
        stageTick = tick;
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
