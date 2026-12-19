package me.lovkar.wwspearthrow;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.entity.VoidGuard;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.Waker;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear, chunk C3 (throw, rift and return), on the dedicated rig - so the scope is
 * the limited one. The steps of the plan (docs/PLAN-TITAN-SPEAR.md, C3), on flat stone in the overworld at night with the
 * daylight cycle off; measured mobs keep their AI with both goal selectors cleared and armour 0 (never setNoAi):
 * <ol>
 *   <li>throw: the stack leaves the inventory, the entity holds the same object, speed 2.5, readyAt[0] = now + 160 and the 10-tick lock on that stack;</li>
 *   <li>short hold: a release at 9 ticks throws nothing;</li>
 *   <li>direct hit: a zombie 10 blocks ahead loses 9, the rift opens at it; an enderman that dodges still gets one;</li>
 *   <li>pull: four zombies 6 blocks out end within 2.5 of the centre, a villager and a tamed wolf do not move;</li>
 *   <li>burst: 14 at the centre, 14 * (1 - 0.5 * d / 5) at 4.0, pulled zombies pushed out, a Titan hurt but not moved;</li>
 *   <li>return: back in the remembered slot within 4 + T + 2 ticks of the burst, one spear in the world;</li>
 *   <li>owner gone, owner dead on the way back: the spear lies down where it is, bound to its holder (chunk W2: a working
 *       copy is never an item on the ground);</li>
 *   <li>save in each state, and a stale RIFT entity turns into a hollow drop that is not lost;</li>
 *   <li>creative: the throw also takes the stack; hollow: refused;</li>
 *   <li>the void of the End, portals, pick-block, the death message, and who the rift leaves alone.</li>
 * </ol>
 * The FakePlayer facts of the plan's common rules apply. Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearthrow")
public class SpearThrow {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearthrow");
    private static final String TAG = "[spearthrow] ";
    /** Where the site is: far from the spawn chunks, a stone platform high above whatever the terrain is. */
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final AABB BIG = new AABB(SX - 70, FLOOR - 30, SZ - 70, SX + 100, FLOOR + 260, SZ + 100);
    /** A step that runs longer than this is abandoned and reported. */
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

    private FakePlayer a, c, d, e, f, h;
    private final List<FakePlayer> fakes = new ArrayList<>();
    private TitanSpearLedger.Copy c1, c2, c3, c4, c5;
    private final List<Entity> scrap = new ArrayList<>();
    private ServerLevel end;
    private TitanSpearItem item;

    // scene 1
    private ItemStack stack1;
    private ThrownTitanSpear s1;
    private Zombie target, z0, z4;
    private final Zombie[] ring = new Zombie[4];
    private Villager vil;
    private Wolf wolf, pet;
    private EnderMan ender;
    private net.minecraft.world.entity.animal.Pig pig;
    private float pigBefore;
    private Vec3 vilStart, wolfStart, pigStart, centre;
    private CompoundTag tagFly, tagRift, tagRet;
    private long tokenInFlight;
    private int lastRt = -1;
    private final double[] dBurst = new double[4];
    private float enderBefore;
    private float z0Before, z4Before;
    private int tBurst;
    private int expectT = -1;
    private Vec3 titanAt49;
    private float titanHealth49;

    // other scenes
    private ThrownTitanSpear s2;
    private ThrownTitanSpear stale;
    private EnderMan end2;
    private Vec3 end2Start;
    private ItemStack stackD, stackE, stackF, stackH;
    private ThrownTitanSpear sd, se, sf;
    private Vec3 dropFrom;
    private ColossusEntity titan;
    private ThrownTitanSpear st;
    private double titanCredit49;
    private int edge;

    public SpearThrow(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> waited(40));
        add("prepare", this::prepare);
        add("scene 1 (throw, hit, rift, burst, return)", this::sceneMain);
        add("stale load", this::sceneStale);
        add("enderman", this::sceneEnderman);
        add("owner gone", this::sceneGone);
        add("owner dies", this::sceneDies);
        add("owner left without a trace after a load", this::sceneReload);
        add("owner too far", this::sceneTooFar);
        add("owner in another dimension", this::sceneOtherDimension);
        add("long way home", this::sceneLongReturn);
        add("creative", this::sceneCreative);
        add("killed in flight", this::sceneKilled);
        add("titan", this::sceneTitan);
        add("void", this::sceneVoid);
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
            LOG.info(TAG + "RESULT spearthrow: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    private boolean waited(final int ticks) {
        return tick - stepStart >= ticks;
    }

    private int n() {
        return tick - stepStart;
    }

    // ---- setup -------------------------------------------------------------------------------------------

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
        allowAnimals(server);
        end = server.getLevel(Level.END);
        if (end == null) throw new IllegalStateException("no End");
        for (int cx = 0; cx <= 10; cx++) end.setChunkForced(cx, 0, true);          // the main island along +x
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "ThrowA");
        c = fake(level, "ThrowC");
        d = fake(level, "ThrowD");
        e = fake(level, "ThrowE");
        f = fake(level, "ThrowF");
        h = fake(end, "ThrowEnd");
        fakes.addAll(List.of(a, c, d, e, f, h));
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "ThrowA", 5, 0, 0, 0);
        c2 = ledger.claim(true, d.getUUID(), "ThrowD", 5, 0, 0, 0);
        c3 = ledger.claim(true, e.getUUID(), "ThrowE", 5, 0, 0, 0);
        c4 = ledger.claim(true, h.getUUID(), "ThrowEnd", 5, 0, 0, 0);
        c5 = ledger.claim(true, f.getUUID(), "ThrowF", 5, 0, 0, 0);
        check("setup: a dedicated server, so the limited scope, five copies, and the spear's own config numbers",
                server.isDedicatedServer() && TitanSpears.limited(server) && ledger.count() == 5
                        && me.lovkar.wakingworld.WakingConfig.spearCooldown() == 8 && !me.lovkar.wakingworld.WakingConfig.spearRiftHitsPlayers(),
                "dedicated " + server.isDedicatedServer() + ", limited " + TitanSpears.limited(server) + ", count " + ledger.count()
                        + ", cooldown " + me.lovkar.wakingworld.WakingConfig.spearCooldown() + " s");
        return true;
    }

    /**
     * Puts a passenger on a vehicle: the game's own startRiding where it accepts, by reflection on the two links where it does not
     * (a FakePlayer is refused as a passenger before the mount event even fires). SpearTargets only reads getVehicle and getPassengers.
     */
    private static boolean seat(final Entity passenger, final Entity vehicle) throws ReflectiveOperationException {
        if (passenger.startRiding(vehicle, true)) return true;
        final Field v = Entity.class.getDeclaredField("vehicle");
        final Field p = Entity.class.getDeclaredField("passengers");
        v.setAccessible(true);
        p.setAccessible(true);
        v.set(passenger, vehicle);
        p.set(vehicle, com.google.common.collect.ImmutableList.of(passenger));
        return passenger.getVehicle() == vehicle && vehicle.getPassengers().contains(passenger);
    }

    private static void unseat(final Entity passenger, final Entity vehicle) throws ReflectiveOperationException {
        final Field v = Entity.class.getDeclaredField("vehicle");
        final Field p = Entity.class.getDeclaredField("passengers");
        v.setAccessible(true);
        p.setAccessible(true);
        v.set(passenger, null);
        p.set(vehicle, com.google.common.collect.ImmutableList.of());
    }

    /**
     * The rig runs with spawn-animals off, and a server like that discards every animal on its first tick (ServerLevel.shouldDiscardEntity).
     * The round 3 scenes need pigs: the property is flipped in memory (its field is final, so by reflection), here for this probe's server only.
     */
    private static void allowAnimals(final MinecraftServer server) throws ReflectiveOperationException {
        final Object props = server.getClass().getMethod("getProperties").invoke(server);
        final Field spawn = props.getClass().getDeclaredField("spawnAnimals");
        spawn.setAccessible(true);
        spawn.setBoolean(props, true);
        if (!server.isSpawningAnimals()) throw new IllegalStateException("animals are still discarded");
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearthrow:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with clear air above it, so the terrain under the site does not matter. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 46; x++) {
            for (int z = SZ - 12; z <= SZ + 40; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    // ---- the things that need no flight ----------------------------------------------------------------------

    private boolean prepare(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        platform(level);
        roles(level);

        // the damage type: registered, not a projectile, and with its death lines (plan 2 section 10.2): the thrower is argument 2
        final Zombie dummy = mob(level, EntityType.ZOMBIE, SX + 30.5, FLOOR + 1, SZ + 30.5);
        final DamageSource rift = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ThrownTitanSpear.VOID_RIFT), dummy, a);
        final Component msg = rift.getLocalizedDeathMessage(dummy);
        final String key = msg.getContents() instanceof TranslatableContents t ? t.getKey() : "?";
        final boolean namesThrower = msg.getContents() instanceof TranslatableContents t && t.getArgs().length >= 2 && t.getArgs()[1] instanceof Component c2
                && c2.getString().equals(a.getDisplayName().getString());
        // a thrower with a renamed item in the main hand: vanilla picks the .item line
        final ItemStack named = new ItemStack(Items.STICK);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named stick"));
        a.setItemInHand(InteractionHand.MAIN_HAND, named);
        final String key3 = rift.getLocalizedDeathMessage(dummy).getContents() instanceof TranslatableContents t ? t.getKey() : "?";
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        String lang = "";
        try (var in = WakingWorld.class.getResourceAsStream("/assets/wakingworld/lang/en_us.json")) {
            if (in != null) lang = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        check("0 damage type: wakingworld:void_rift is registered, not in the is_projectile tag, names the thrower as argument 2, has its .item line and no .player line",
                !rift.is(DamageTypeTags.IS_PROJECTILE) && !rift.is(DamageTypes.TRIDENT) && "death.attack.wakingworld.void_rift".equals(key) && namesThrower
                        && "death.attack.wakingworld.void_rift.item".equals(key3)
                        && lang.contains("\"death.attack.wakingworld.void_rift\"") && lang.contains("\"death.attack.wakingworld.void_rift.item\"")
                        && !lang.contains("\"death.attack.wakingworld.void_rift.player\""),
                "key (with an attacker) " + key + ", names the thrower " + namesThrower + ", (attacker with a named item) " + key3 + ", projectile "
                        + rift.is(DamageTypeTags.IS_PROJECTILE) + ", lang .item line " + lang.contains("\"death.attack.wakingworld.void_rift.item\"")
                        + ", lang .player line " + lang.contains("\"death.attack.wakingworld.void_rift.player\""));
        dummy.discard();

        // a release at 9 ticks held throws nothing
        final ItemStack shortHold = TitanSpears.makeStack(server, c1);
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        a.getInventory().setItem(3, shortHold);
        a.getInventory().selected = 3;
        item.releaseUsing(shortHold, level, a, TitanSpearItem.USE_DURATION - 9);
        check("2 short hold: a release after 9 ticks throws nothing: the stack stays, no entity, no cooldown",
                a.getInventory().getItem(3) == shortHold && spearsOf(level, a).isEmpty() && readyAt0(shortHold) == 0 && !shortHold.has(WakingComponents.TITAN_SPEAR_READY.get()),
                "stack still there " + (a.getInventory().getItem(3) == shortHold) + ", spear entities " + spearsOf(level, a).size()
                        + ", readyAt[0] " + readyAt0(shortHold));
        // 10 is enough: the same stack is thrown at once and called back
        final ThrownTitanSpear ten = throwIt(level, a, shortHold, 3, SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, -80F, 10);
        check("2 short hold: a release after exactly 10 ticks does throw", ten != null && a.getInventory().getItem(3).isEmpty(),
                "entity " + (ten != null) + ", slot empty " + a.getInventory().getItem(3).isEmpty());
        if (ten != null) recall(ten, a, shortHold, 3);

        // right-click: a good copy starts the wind-up
        final ItemStack good = TitanSpears.makeStack(server, c1);
        a.getInventory().setItem(3, good);
        final InteractionResultHolder<ItemStack> useOk = item.use(level, a, InteractionHand.MAIN_HAND);
        final boolean using = a.isUsingItem();
        a.stopUsingItem();
        check("1 charge: use() on a good spear starts the wind-up (consume, using the item), the animation is the spear pose and 72000 ticks",
                useOk.getResult() == InteractionResult.CONSUME && using && item.getUseAnimation(good) == net.minecraft.world.item.UseAnim.SPEAR
                        && item.getUseDuration(good, a) == 72000,
                "result " + useOk.getResult() + ", using " + using + ", anim " + item.getUseAnimation(good) + ", duration " + item.getUseDuration(good, a));
        a.getInventory().setItem(3, ItemStack.EMPTY);

        // a hollow copy is refused, both by use() and by a release
        final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
        bare.getItem().inventoryTick(bare, level, c, 0, true);
        c.moveTo(SX + 0.5, FLOOR + 1, SZ + 8.5, -90F, 0F);
        c.getInventory().setItem(0, bare);
        c.getInventory().selected = 0;
        final InteractionResultHolder<ItemStack> useHollow = item.use(level, c, InteractionHand.MAIN_HAND);
        item.releaseUsing(bare, level, c, TitanSpearItem.USE_DURATION - 20);
        final SpearState state = bare.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        check("11 hollow: a hollow stack is refused (use() fails, a release throws nothing, no cooldown, the stack stays)",
                state == SpearState.HOLLOW_UNWON && useHollow.getResult() == InteractionResult.FAIL && c.getInventory().getItem(0) == bare
                        && spearsOf(level, c).isEmpty() && !bare.has(WakingComponents.TITAN_SPEAR_READY.get()),
                "state " + state + ", use " + useHollow.getResult() + ", stack kept " + (c.getInventory().getItem(0) == bare)
                        + ", entities " + spearsOf(level, c).size() + ", readyAt[0] " + readyAt0(bare));
        c.getInventory().setItem(0, ItemStack.EMPTY);

        // a stale copy (its token is not the ledger's) reads as hollow too
        final ItemStack old = TitanSpears.makeStack(server, c1);
        TitanSpearLedger.get(server).rotate(true, c1.n());
        old.getItem().inventoryTick(old, level, c, 0, true);
        final SpearState staleState = old.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        c.getInventory().setItem(0, old);
        final InteractionResultHolder<ItemStack> useStale = item.use(level, c, InteractionHand.MAIN_HAND);
        check("11 hollow: a stale stack (the copy was reissued) is refused as well", staleState == SpearState.HOLLOW_STALE && useStale.getResult() == InteractionResult.FAIL,
                "state " + staleState + ", use " + useStale.getResult());
        c.getInventory().setItem(0, ItemStack.EMPTY);
        return true;
    }

    /** Who the rift pulls, who it only bursts, who it leaves alone (plan 2.3), without a single flight. */
    private void roles(final ServerLevel level) throws ReflectiveOperationException {
        final List<String> bad = new ArrayList<>();
        expect(bad, "zombie", role(level, EntityType.ZOMBIE), SpearTargets.Role.PULL);
        expect(bad, "creeper", role(level, EntityType.CREEPER), SpearTargets.Role.PULL);
        expect(bad, "slime", role(level, EntityType.SLIME), SpearTargets.Role.PULL);
        expect(bad, "phantom", role(level, EntityType.PHANTOM), SpearTargets.Role.PULL);
        expect(bad, "enderman", role(level, EntityType.ENDERMAN), SpearTargets.Role.PULL);
        expect(bad, "shulker (a golem by class, but hostile)", role(level, EntityType.SHULKER), SpearTargets.Role.PULL);
        expect(bad, "villager", role(level, EntityType.VILLAGER), SpearTargets.Role.NONE);
        expect(bad, "wandering trader", role(level, EntityType.WANDERING_TRADER), SpearTargets.Role.NONE);
        // round 3 (plan 3 section 3.5): everything that is a mob is hit but the owner's list - animals, neutral mobs, golems, a wild allay
        expect(bad, "iron golem", role(level, EntityType.IRON_GOLEM), SpearTargets.Role.PULL);
        final var madeGolem = EntityType.IRON_GOLEM.create(level);
        madeGolem.setPlayerCreated(true);
        expect(bad, "iron golem built by a player", SpearTargets.roleOf(madeGolem, a), SpearTargets.Role.PULL);
        expect(bad, "snow golem", role(level, EntityType.SNOW_GOLEM), SpearTargets.Role.PULL);
        expect(bad, "armour stand", role(level, EntityType.ARMOR_STAND), SpearTargets.Role.NONE);
        expect(bad, "pig", role(level, EntityType.PIG), SpearTargets.Role.PULL);
        expect(bad, "cow", role(level, EntityType.COW), SpearTargets.Role.PULL);
        expect(bad, "cod", role(level, EntityType.COD), SpearTargets.Role.PULL);
        expect(bad, "bat", role(level, EntityType.BAT), SpearTargets.Role.PULL);
        expect(bad, "piglin", role(level, EntityType.PIGLIN), SpearTargets.Role.PULL);
        expect(bad, "wild allay", role(level, EntityType.ALLAY), SpearTargets.Role.PULL);
        final var likedAllay = EntityType.ALLAY.create(level);
        likedAllay.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LIKED_PLAYER, c.getUUID());
        expect(bad, "allay that likes a player", SpearTargets.roleOf(likedAllay, a), SpearTargets.Role.NONE);
        final var ownedHorse = EntityType.HORSE.create(level);
        ownedHorse.setOwnerUUID(c.getUUID());
        expect(bad, "horse with an owner", SpearTargets.roleOf(ownedHorse, a), SpearTargets.Role.NONE);
        expect(bad, "wild horse", role(level, EntityType.HORSE), SpearTargets.Role.PULL);
        final var angryPig = EntityType.PIG.create(level);
        angryPig.setTarget(a);
        expect(bad, "pig that targets the thrower", SpearTargets.roleOf(angryPig, a), SpearTargets.Role.PULL);
        final Wolf tame = EntityType.WOLF.create(level);
        tame.tame(a);
        expect(bad, "tamed wolf", SpearTargets.roleOf(tame, a), SpearTargets.Role.NONE);
        tame.setTarget(a);
        expect(bad, "tamed wolf that targets the thrower", SpearTargets.roleOf(tame, a), SpearTargets.Role.NONE);
        final Wolf wild = EntityType.WOLF.create(level);
        expect(bad, "wild wolf", SpearTargets.roleOf(wild, a), SpearTargets.Role.PULL);
        wild.setTarget(a);
        expect(bad, "wild wolf that targets the thrower", SpearTargets.roleOf(wild, a), SpearTargets.Role.PULL);
        final var guard = WakingWorld.GUARD.get().create(level);
        guard.setTarget(a);
        expect(bad, "kingdom guard that targets the thrower", SpearTargets.roleOf(guard, a), SpearTargets.Role.NONE);
        expect(bad, "kingdom townsfolk", role(level, WakingWorld.TOWNSFOLK.get()), SpearTargets.Role.NONE);
        expect(bad, "kingdom king", role(level, WakingWorld.KING.get()), SpearTargets.Role.NONE);
        expect(bad, "dark mage", role(level, WakingWorld.DARK_MAGE.get()), SpearTargets.Role.BURST_ONLY);
        expect(bad, "colossus", role(level, WakingWorld.COLOSSUS.get()), SpearTargets.Role.BURST_ONLY);
        expect(bad, "wither", role(level, EntityType.WITHER), SpearTargets.Role.BURST_ONLY);
        expect(bad, "ender dragon", role(level, EntityType.ENDER_DRAGON), SpearTargets.Role.BURST_ONLY);
        final Zombie self = EntityType.ZOMBIE.create(level);
        expect(bad, "the thrower itself", SpearTargets.roleOf(self, self), SpearTargets.Role.NONE);
        // a player with PvP off (spearRiftHitsPlayers is off on the rig), the pig that carries him, and the holder's own mount and passenger
        expect(bad, "a player with PvP off", SpearTargets.roleOf(f, a), SpearTargets.Role.NONE);
        final var rideA = mob(level, EntityType.PIG, SX + 0.5, FLOOR + 1, SZ + 20.5);
        expect(bad, "a pig with no rider", SpearTargets.roleOf(rideA, a), SpearTargets.Role.PULL);
        f.moveTo(SX + 0.5, FLOOR + 1, SZ + 20.5);
        final boolean riding = seat(f, rideA);
        expect(bad, "a pig carrying a player with PvP off (it did take the rider)", riding ? SpearTargets.roleOf(rideA, a) : SpearTargets.Role.PULL, SpearTargets.Role.NONE);
        unseat(f, rideA);
        expect(bad, "the same pig once the rider is off", SpearTargets.roleOf(rideA, a), SpearTargets.Role.PULL);
        final var mount = mob(level, EntityType.HORSE, SX + 4.5, FLOOR + 1, SZ + 20.5);
        final boolean mounted = seat(a, mount);
        expect(bad, "the holder's own mount (it did take him)", mounted ? SpearTargets.roleOf(mount, a) : SpearTargets.Role.PULL, SpearTargets.Role.NONE);
        unseat(a, mount);
        final var rider = mob(level, EntityType.PIG, SX + 8.5, FLOOR + 1, SZ + 20.5);
        final boolean carried = rider.startRiding(a, true);
        expect(bad, "a mob riding the holder (it did get on)", carried ? SpearTargets.roleOf(rider, a) : SpearTargets.Role.PULL, SpearTargets.Role.NONE);
        rider.stopRiding();
        final String rideNote = "; rider on pig " + riding + ", holder on horse " + mounted + ", pig on holder " + carried;
        check("4 who: every mob is pulled - zombies, creepers, slimes, phantoms, endermen, shulkers, piglins, pigs, cows, fish, bats, wild wolves and horses, iron golems "
                        + "(player-built too), snow golems and wild allays; the owner's list is left alone (villagers, traders, armour stands, tamed and owned pets, an allay that likes a player, "
                        + "the kingdom's people, a player with PvP off, the pig that carries him, the holder's mount and rider); the mage, colossi, the Wither and the Dragon are only burst "
                        + "(" + roleCases + " cases)",
                bad.isEmpty() && riding && mounted && carried, bad.isEmpty() ? "all " + roleCases + " as expected" + rideNote : "wrong: " + bad + " of " + roleCases + rideNote);

        // the two switches: spearSparesNamedMobs (named or leashed, not hostile) and the kill switch spearHitsAllMobs, restored after
        final List<String> bad2 = new ArrayList<>();
        final var named = EntityType.PIG.create(level);
        named.setCustomName(Component.literal("Bacon"));
        final var leashed = EntityType.COW.create(level);
        leashed.setLeashedTo(a, false);
        final var namedZombie = EntityType.ZOMBIE.create(level);
        namedZombie.setCustomName(Component.literal("Brains"));
        final var angryNamed = EntityType.PIG.create(level);
        angryNamed.setCustomName(Component.literal("Rasher"));
        angryNamed.setTarget(a);
        expect(bad2, "named pig (default: hit)", SpearTargets.roleOf(named, a), SpearTargets.Role.PULL);
        expect(bad2, "leashed cow (default: hit)", SpearTargets.roleOf(leashed, a), SpearTargets.Role.PULL);
        setConfig("SPEAR_SPARES_NAMED_MOBS", true);
        try {
            expect(bad2, "named pig, spearSparesNamedMobs on", SpearTargets.roleOf(named, a), SpearTargets.Role.NONE);
            expect(bad2, "leashed cow, spearSparesNamedMobs on", SpearTargets.roleOf(leashed, a), SpearTargets.Role.NONE);
            expect(bad2, "named zombie, spearSparesNamedMobs on (hostile)", SpearTargets.roleOf(namedZombie, a), SpearTargets.Role.PULL);
            expect(bad2, "unnamed pig, spearSparesNamedMobs on", SpearTargets.roleOf(rideA, a), SpearTargets.Role.PULL);
        } finally {
            setConfig("SPEAR_SPARES_NAMED_MOBS", false);
        }
        expect(bad2, "named pig, switch back off", SpearTargets.roleOf(named, a), SpearTargets.Role.PULL);
        setConfig("SPEAR_HITS_ALL_MOBS", false);
        try {
            expect(bad2, "pig, spearHitsAllMobs off", SpearTargets.roleOf(rideA, a), SpearTargets.Role.NONE);
            expect(bad2, "iron golem, spearHitsAllMobs off", SpearTargets.roleOf(madeGolem, a), SpearTargets.Role.NONE);
            expect(bad2, "wild allay, spearHitsAllMobs off", SpearTargets.roleOf(EntityType.ALLAY.create(level), a), SpearTargets.Role.NONE);
            expect(bad2, "pig that targets the thrower, spearHitsAllMobs off", SpearTargets.roleOf(angryNamed, a), SpearTargets.Role.PULL);
            expect(bad2, "zombie, spearHitsAllMobs off", role(level, EntityType.ZOMBIE), SpearTargets.Role.PULL);
        } finally {
            setConfig("SPEAR_HITS_ALL_MOBS", true);
        }
        expect(bad2, "pig, kill switch back on", SpearTargets.roleOf(rideA, a), SpearTargets.Role.PULL);
        check("4 who: spearSparesNamedMobs makes a named or leashed non-hostile mob NONE (a named zombie stays PULL); spearHitsAllMobs off brings the old rule back "
                        + "(pigs, golems and allays NONE, a mob that targets the thrower and zombies still PULL); both are put back",
                bad2.isEmpty(), bad2.isEmpty() ? "all as expected" : "wrong: " + bad2);

        rideA.discard();
        mount.discard();
        rider.discard();

        // the one filter for every pull before a hurt (plan 3 section 3.5): hostile mobs, mobs after the holder and players only
        final DamageSource anyBlow = level.damageSources().generic();
        final Zombie pz = EntityType.ZOMBIE.create(level);
        final var pPig = EntityType.PIG.create(level);
        final var pGolem = EntityType.IRON_GOLEM.create(level);
        final Wolf pWolf = EntityType.WOLF.create(level);
        pWolf.setTarget(a);
        final var pWolfIdle = EntityType.WOLF.create(level);
        final var pVillager = EntityType.VILLAGER.create(level);
        final boolean zombieYes = SpearTargets.pullableBeforeHurt(pz, a, anyBlow, -1);
        final boolean pigNo = !SpearTargets.pullableBeforeHurt(pPig, a, anyBlow, -1);
        final boolean golemNo = !SpearTargets.pullableBeforeHurt(pGolem, a, anyBlow, -1);
        final boolean wolfYes = SpearTargets.pullableBeforeHurt(pWolf, a, anyBlow, -1);
        final boolean idleWolfNo = !SpearTargets.pullableBeforeHurt(pWolfIdle, a, anyBlow, -1);
        final boolean villagerNo = !SpearTargets.pullableBeforeHurt(pVillager, a, anyBlow, -1);
        final boolean refusedNo = !SpearTargets.pullableBeforeHurt(pz, a, anyBlow, pz.getId());
        check("4 who: pullableBeforeHurt - a zombie yes, a wolf that targets the holder yes; a pig, an iron golem, a wolf that does not target him and a villager no; "
                        + "the entity the direct hit was refused on no",
                zombieYes && pigNo && golemNo && wolfYes && idleWolfNo && villagerNo && refusedNo,
                "zombie " + zombieYes + ", pig no " + pigNo + ", golem no " + golemNo + ", angry wolf " + wolfYes + ", idle wolf no " + idleWolfNo + ", villager no " + villagerNo + ", refused no " + refusedNo);
        // the entity itself
        final ThrownTitanSpear probe = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
        check("12 closed doors: canUsePortal(true) is false, no pick-block copy, fire immune, not pickable",
                !probe.canUsePortal(true) && !probe.canUsePortal(false) && probe.getPickResult() == null && probe.fireImmune() && !probe.isPickable(),
                "portal " + probe.canUsePortal(true) + ", pick " + probe.getPickResult() + ", fireImmune " + probe.fireImmune() + ", pickable " + probe.isPickable());
    }

    private static <T extends LivingEntity> SpearTargets.Role role(final ServerLevel level, final EntityType<T> type) {
        final T e0 = type.create(level);
        return SpearTargets.roleOf(e0, null);
    }

    private int roleCases;

    private void expect(final List<String> bad, final String what, final SpearTargets.Role got, final SpearTargets.Role want) {
        roleCases++;
        if (got != want) bad.add(what + " " + got + " (wanted " + want + ")");
    }

    // ---- scene 1: one throw that covers throw, hit, pull, burst and return -----------------------------------

    private boolean sceneMain(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                stack1 = TitanSpears.makeStack(server, c1);
                final long before = c1.token();
                target = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, SZ + 0.5);
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                target.setHealth(100F);
                // a tamed wolf of the thrower stands in the line of fire: the spear flies through it
                pet = mob(level, EntityType.WOLF, SX + 5.5, FLOOR + 1, SZ + 0.5);
                pet.tame(a);
                // the zombies for the burst wait in a far corner until the pull is nearly over
                z0 = mob(level, EntityType.ZOMBIE, SX + 40.5, FLOOR + 1, SZ + 34.5);
                z4 = mob(level, EntityType.ZOMBIE, SX + 40.5, FLOOR + 1, SZ + 30.5);
                s1 = throwIt(level, a, stack1, 3, SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F, 20);
                tokenInFlight = c1.token();
                final long throwTime = TitanSpears.now(server);
                final SpearReady ready = stack1.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                final double speed = s1 == null ? -1 : s1.getDeltaMovement().length();
                final SpearMark mark = stack1.get(WakingComponents.TITAN_SPEAR_MARK.get());
                // the stack in the throw's hand-off, not a copy; a new token on it and in the ledger
                check("1 throw: the stack left the inventory, one entity holds the same stack object, its speed is 2.5, readyAt[0] = now + 160 and lockUntil = now + 10 on it, the token rotated",
                        s1 != null && a.getInventory().getItem(3).isEmpty() && spearsOf(level, a).size() == 1 && s1.getStack() == stack1
                                && Math.abs(speed - 2.5) <= 0.05 && ready.readyAt(Ability.RIFT) == throwTime + 160 && ready.lockUntil() == throwTime + 10
                                && ready.readyAt(Ability.DASH) == 0 && mark != null && mark.token() == c1.token() && before != c1.token(),
                        "slot empty " + a.getInventory().getItem(3).isEmpty() + ", entities " + spearsOf(level, a).size() + ", same object "
                                + (s1 != null && s1.getStack() == stack1) + ", speed " + round(speed) + ", readyAt[0] - now " + (ready.readyAt(Ability.RIFT) - throwTime) + ", lock - now " + (ready.lockUntil() - throwTime) + ", token rotated "
                                + (before != c1.token()) + ", slot " + (s1 == null ? -1 : s1.slot()) + ", state " + (s1 == null ? "-" : s1.state()));
                // on cooldown now: the very same stack, back in a hand, is refused (the cooldown is on the stack), also with its lock gone
                a.setItemInHand(InteractionHand.OFF_HAND, stack1);
                final InteractionResultHolder<ItemStack> useCool = item.use(level, a, InteractionHand.OFF_HAND);
                stack1.set(WakingComponents.TITAN_SPEAR_READY.get(), ready.withLock(0));
                final InteractionResultHolder<ItemStack> useCool2 = item.use(level, a, InteractionHand.OFF_HAND);
                stack1.set(WakingComponents.TITAN_SPEAR_READY.get(), ready);
                a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                check("1 throw: while the lock and then the cooldown run, use() of that stack is refused",
                        useCool.getResult() == InteractionResult.FAIL && useCool2.getResult() == InteractionResult.FAIL,
                        "locked " + useCool.getResult() + ", cooling " + useCool2.getResult());
                ph = 1;
            }
            case 1 -> {
                if (s1.isRemoved()) throw new IllegalStateException("the spear vanished in flight");
                if (s1.state() == ThrownTitanSpear.State.FLYING) {
                    if (tagFly == null && s1.age() >= 1) {
                        tagFly = s1.saveWithoutId(new CompoundTag());
                        same("9 save: FLYING", s1, reload(level, tagFly), true);
                    }
                    return false;
                }
                // the impact tick has run: state RIFT, rift tick 0
                final float lost = 100F - target.getHealth();
                final DamageSource last = target.getLastDamageSource();
                final Vec3 want = targetStart().add(0, 0.5, 0);
                centre = s1.centre();
                check("3 direct hit: the zombie 10 blocks ahead lost 9 to the trident damage, thrown by the spear and credited to the thrower; the thrower's own wolf in the way was not hit",
                        Math.abs(lost - 9.0) < 0.01 && pet.getHealth() == pet.getMaxHealth() && last != null && last.is(DamageTypes.TRIDENT) && last.getDirectEntity() == s1 && last.getEntity() == a,
                        "lost " + round(lost) + ", source " + (last == null ? "none" : last.type().msgId()) + ", wolf in the way " + round(pet.getHealth()) + "/" + round(pet.getMaxHealth()));
                check("3 direct hit: the rift opens at the zombie's position + 0.5 y, and the spear is RIFT with its tick at 0",
                        s1.state() == ThrownTitanSpear.State.RIFT && centre.distanceTo(want) < 0.05 && s1.riftTick() == 0,
                        "centre " + vec(centre) + ", wanted " + vec(want) + ", state " + s1.state() + ", tick " + s1.riftTick());
                // the pull's cast: four zombies 6 blocks out, a villager and a tamed wolf 4 blocks out on the diagonals, an enderman for the burst
                final double[][] offsets = {{0, -6}, {6, 0}, {0, 6}, {-6, 0}};
                for (int i = 0; i < 4; i++) ring[i] = mob(level, EntityType.ZOMBIE, centre.x + offsets[i][0], FLOOR + 1, centre.z + offsets[i][1]);
                final double q = 4.0 / Math.sqrt(2.0);
                vil = mob(level, EntityType.VILLAGER, centre.x + q, FLOOR + 1, centre.z - q);
                vil.getBrain().removeAllBehaviors();                              // AI on, but nothing to do: only a pull could move it
                wolf = mob(level, EntityType.WOLF, centre.x - q, FLOOR + 1, centre.z - q);
                wolf.tame(a);
                ender = mob(level, EntityType.ENDERMAN, centre.x - 3.0, FLOOR + 1, centre.z + 3.0);
                // a pig 4 blocks out (plan 3 section 3.5): hit by the burst like any mob, but it is no hostile mob and not after the thrower, so no pull moves it first
                pig = mob(level, EntityType.PIG, centre.x + 3.7, FLOOR + 1, centre.z - 1.5);
                pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                pig.setHealth(100F);
                vilStart = vil.position();
                wolfStart = wolf.position();
                pigStart = pig.position();
                lastRt = -1;
                ph = 2;
            }
            case 2 -> {
                if (s1.isRemoved()) throw new IllegalStateException("the spear vanished in the rift");
                final int rt = s1.riftTick();
                if (rt == lastRt) return false;
                lastRt = rt;
                if (rt == 20) {
                    tagRift = s1.saveWithoutId(new CompoundTag());
                    same("9 save: RIFT", s1, reload(level, tagRift), true);
                    check("5 rift: the spear hangs 1.5 blocks over the centre, point down, and has not moved off it",
                            Math.abs(s1.getX() - centre.x) < 0.01 && Math.abs(s1.getY() - (centre.y + 1.5)) < 0.01 && Math.abs(s1.getZ() - centre.z) < 0.01 && s1.getXRot() == 90F,
                            "at " + vec(s1.position()) + ", over " + vec(centre) + ", pitch " + s1.getXRot());
                }
                if (rt == 49) {
                    final double[] dd = new double[4];
                    boolean all = true;
                    final StringBuilder sb = new StringBuilder();
                    final String[] where = {"N", "E", "S", "W"};
                    for (int i = 0; i < 4; i++) {
                        dd[i] = ThrownTitanSpear.distanceToBox(ring[i].getBoundingBox(), centre);
                        all &= dd[i] <= 2.5;
                        sb.append(where[i]).append(' ').append(round(dd[i])).append(i < 3 ? ", " : "");
                    }
                    check("4 pull: at rift tick 49 the zombies that stood 6 blocks out on N, E, S and W are each within 2.5 blocks of the centre (d to the box)",
                            all, "rift tick " + rt + ": " + sb);
                    final double vMoved = vil.position().distanceTo(vilStart), wMoved = wolf.position().distanceTo(wolfStart);
                    check("4 pull: a villager and a wolf owned by the thrower, both 4 blocks out and able to move, did not move more than 0.3",
                            vMoved <= 0.3 && wMoved <= 0.3, "villager moved " + round(vMoved) + ", wolf moved " + round(wMoved));
                    final double pMoved = pig.position().distanceTo(pigStart);
                    check("4 pull: a pig 4 blocks out (hit by the burst later, but not hostile and not after the thrower) was not pulled before the burst: it did not move more than 0.3",
                            pMoved <= 0.3 && pig.isAlive() && pig.getHealth() == pig.getMaxHealth(), "pig alive " + pig.isAlive() + " (" + pig.getRemovalReason() + "), in world " + (level.getEntity(pig.getUUID()) == pig) + ", moved " + round(pMoved) + ", health " + round(pig.getHealth()) + "/" + round(pig.getMaxHealth()));
                    pigBefore = pig.getHealth();
                    // the burst's two measured zombies: one onto the centre, one with its nearest box point exactly 4.0 away
                    z0.teleportTo(centre.x, FLOOR + 1.0, centre.z);
                    final double off = 4.0 / Math.sqrt(2.0) + 0.3;
                    z4.teleportTo(centre.x + off, FLOOR + 1.0, centre.z + off);
                    for (Zombie z : List.of(z0, z4)) {
                        z.setDeltaMovement(Vec3.ZERO);
                        z.invulnerableTime = 0;
                        z.setHealth(20F);
                    }
                    z0Before = z0.getHealth();
                    z4Before = z4.getHealth();
                    enderBefore = ender.getHealth();
                    check("5 burst: the probe put one zombie onto the centre and one 4.0 blocks (d to the box) away",
                            ThrownTitanSpear.distanceToBox(z0.getBoundingBox(), centre) < 1e-6
                                    && Math.abs(ThrownTitanSpear.distanceToBox(z4.getBoundingBox(), centre) - 4.0) < 1e-6,
                            "d " + round(ThrownTitanSpear.distanceToBox(z0.getBoundingBox(), centre)) + " and "
                                    + round(ThrownTitanSpear.distanceToBox(z4.getBoundingBox(), centre)));
                }
                if (rt == 51) {
                    tBurst = tick;
                    final Map<UUID, ThrownTitanSpear.BurstHit> hits = new java.util.HashMap<>();
                    for (ThrownTitanSpear.BurstHit b : s1.burstLog()) hits.put(b.id(), b);
                    final ThrownTitanSpear.BurstHit b0 = hits.get(z0.getUUID()), b4 = hits.get(z4.getUUID());
                    final double lost0 = z0Before - z0.getHealth(), lost4 = z4Before - z4.getHealth();
                    final double want0 = 14.0, want4 = 14.0 * (1 - 0.5 * 4.0 / 5.0);
                    check("5 burst: at tick 50 the zombie on the centre lost 14 +/- 0.5",
                            b0 != null && Math.abs(lost0 - want0) <= 0.5,
                            "d " + (b0 == null ? "-" : round(b0.distance())) + ", expected 14 * max(0.5, 1 - 0.5 * d / 5) = " + (b0 == null ? "-" : round(14 * Math.max(0.5, 1 - 0.5 * b0.distance() / 5)))
                                    + ", lost " + round(lost0));
                    check("5 burst: the zombie whose nearest box point was 4.0 away lost 8.4 +/- 0.5 (14 * (1 - 0.5 * 4 / 5))",
                            b4 != null && Math.abs(lost4 - want4) <= 0.5 && Math.abs(b4.distance() - 4.0) <= 0.3,
                            "d " + (b4 == null ? "-" : round(b4.distance())) + ", expected " + (b4 == null ? "-" : round(14 * Math.max(0.5, 1 - 0.5 * b4.distance() / 5)))
                                    + " (the plan's " + round(want4) + "), lost " + round(lost4));
                    // the burst's damage source: void_rift, the thrower as the causing entity and as argument 2 of the death line
                    final DamageSource burstSource = z0.getLastDamageSource();
                    final Component burstLine = burstSource == null ? null : burstSource.getLocalizedDeathMessage(z0);
                    final boolean lineOk = burstLine != null && burstLine.getContents() instanceof TranslatableContents tc
                            && "death.attack.wakingworld.void_rift".equals(tc.getKey()) && tc.getArgs().length >= 2
                            && tc.getArgs()[1] instanceof Component who && who.getString().equals(a.getDisplayName().getString());
                    check("5 burst: the burst hurt with void_rift, the thrower as causing entity and as argument 2 of the death line",
                            burstSource != null && burstSource.is(ThrownTitanSpear.VOID_RIFT) && burstSource.getEntity() == a && burstSource.getDirectEntity() == s1 && lineOk,
                            "source " + (burstSource == null ? "none" : burstSource.type().msgId()) + ", causing " + (burstSource == null ? "-" : String.valueOf(burstSource.getEntity()))
                                    + ", line " + (burstLine == null ? "-" : burstLine.getString()));
                    // the pulled zombies: pushed outward
                    boolean outward = true;
                    final StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < 4; i++) {
                        final Vec3 out = new Vec3(ring[i].getX() - centre.x, 0, ring[i].getZ() - centre.z);
                        final double radial = out.lengthSqr() < 1e-6 ? 0 : ring[i].getDeltaMovement().dot(out.normalize());
                        dBurst[i] = ThrownTitanSpear.distanceToBox(ring[i].getBoundingBox(), centre);
                        outward &= radial > 0.1 && ring[i].isAlive() && hits.containsKey(ring[i].getUUID()) && hits.get(ring[i].getUUID()).pushed();
                        sb.append(i > 0 ? ", " : "").append("d ").append(round(dBurst[i])).append(" v-out ").append(round(radial));
                    }
                    check("5 burst: each pulled zombie got horizontal velocity away from the centre", outward, sb.toString());
                    check("5 burst: an enderman 3 blocks out is hurt by the burst (the damage type is no projectile, so it does not dodge) and was pushed",
                            hits.containsKey(ender.getUUID()) && enderBefore - ender.getHealth() >= 6.5 && enderBefore - ender.getHealth() <= 14.5
                                    && Math.abs((enderBefore - ender.getHealth()) - hits.get(ender.getUUID()).damage()) < 0.6,
                            "lost " + round(enderBefore - ender.getHealth()) + ", burst gave " + (hits.containsKey(ender.getUUID()) ? round(hits.get(ender.getUUID()).damage()) : "-")
                                    + " at d " + (hits.containsKey(ender.getUUID()) ? round(hits.get(ender.getUUID()).distance()) : "-"));
                    check("5 burst: the pig 4 blocks out is hurt by the burst (pigs are hit since round 3) and, since the hurt landed, pushed",
                            hits.containsKey(pig.getUUID()) && pigBefore - pig.getHealth() >= 6.0 && pigBefore - pig.getHealth() <= 14.5 && hits.get(pig.getUUID()).pushed(),
                            "role " + SpearTargets.roleOf(pig, a) + ", alive " + pig.isAlive() + ", removed " + pig.getRemovalReason() + ", health " + pig.getHealth() + ", d " + round(ThrownTitanSpear.distanceToBox(pig.getBoundingBox(), centre)) + ", lost " + round(pigBefore - pig.getHealth()) + ", logged " + hits.containsKey(pig.getUUID()) + ", pushed " + (hits.containsKey(pig.getUUID()) && hits.get(pig.getUUID()).pushed()));
                    check("5 burst: the villager and the thrower's wolf took nothing",
                            vil.getHealth() == vil.getMaxHealth() && wolf.getHealth() == wolf.getMaxHealth() && !hits.containsKey(vil.getUUID()) && !hits.containsKey(wolf.getUUID()),
                            "villager " + round(vil.getHealth()) + "/" + round(vil.getMaxHealth()) + ", wolf " + round(wolf.getHealth()) + "/" + round(wolf.getMaxHealth()));
                }
                if (rt == 53) {
                    boolean moved = true;
                    final StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < 4; i++) {
                        final double now = ThrownTitanSpear.distanceToBox(ring[i].getBoundingBox(), centre);
                        moved &= now > dBurst[i];
                        sb.append(i > 0 ? ", " : "").append("d ").append(round(dBurst[i])).append(" -> ").append(round(now));
                    }
                    check("5 burst: 2 ticks later each pulled zombie has moved outward", moved, sb.toString());
                }
                if (rt >= 54) ph = 3;
            }
            case 3 -> {
                if (s1.isRemoved()) {
                    if (expectT < 0) throw new IllegalStateException("the spear vanished before its return started");
                } else if (s1.state() == ThrownTitanSpear.State.RETURNING) {
                    if (expectT < 0) {
                        final Vec3 end = a.getEyePosition().subtract(0, 0.4, 0);
                        expectT = Math.max(10, Math.min(36, (int) Math.round(s1.position().distanceTo(end) / 1.4)));
                        check("6 return: the way home takes T = clamp(round(distance / 1.4), 10, 36) ticks", s1.returnTicks() == expectT,
                                "distance " + round(s1.position().distanceTo(end)) + " from " + vec(s1.position()) + ", T from the formula " + expectT + ", the spear's T " + s1.returnTicks());
                    }
                    if (tagRet == null && s1.age() >= 3) {
                        tagRet = s1.saveWithoutId(new CompoundTag());
                        same("9 save: RETURNING", s1, reload(level, tagRet), true);
                    }
                    if (s1.age() == 3) {
                        // the quadratic Bezier from the start: after 3 ticks the spear is already off the hover point and arcs up first
                        check("6 return: the spear flies home without physics (noPhysics), through blocks", s1.noPhysics,
                                "noPhysics " + s1.noPhysics + ", at " + vec(s1.position()));
                    }
                }
                if (a.getInventory().getItem(3) == stack1) {
                    final int elapsed = tick - tBurst;
                    final int bound = 4 + expectT + 2;
                    final SpearMark mark = stack1.get(WakingComponents.TITAN_SPEAR_MARK.get());
                    check("6 return: the spear is back in the remembered slot within 4 + T + 2 ticks of the burst, the very same stack, with a rotated token",
                            expectT > 0 && elapsed <= bound && s1.isRemoved() && s1.getStack().isEmpty() && mark != null && mark.token() == c1.token()
                                    && mark.token() != tokenInFlight && TitanSpears.stateOf(stack1, server) == SpearState.OK,
                            elapsed + " ticks after the burst, bound 4 + " + expectT + " + 2 = " + bound + ", entity removed " + s1.isRemoved()
                                    + ", token rotated " + (mark != null && mark.token() != tokenInFlight) + ", state " + TitanSpears.stateOf(stack1, server));
                    final int total = countCopy(level, c1);
                    check("6 return: exactly one spear of that copy in the world (the inventory's)", total == 1, "stacks of the copy: " + total);
                    clearScrap();
                    return true;
                }
                if (s1.isRemoved()) {
                    check("6 return: the spear went home", false, "the entity is gone but the stack is not in slot 3");
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    private Vec3 targetStart() {
        return new Vec3(SX + 10.5, FLOOR + 1, SZ + 0.5);
    }

    // ---- the stale copy ----------------------------------------------------------------------------------------

    private boolean sceneStale(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                // the RIFT entity saved at tick 20 comes back after the copy was caught (and its token rotated)
                stale = reload(level, tagRift);
                final SpearMark was = stale.getStack().get(WakingComponents.TITAN_SPEAR_MARK.get());
                SpearGuard.WARN_LOG.clear();
                level.addFreshEntity(stale);
                check("9 save: the saved RIFT entity carries an old token, so it is stale against the ledger now",
                        was != null && was.token() != c1.token() && was.token() == tokenInFlight, "saved token " + (was == null ? "-" : was.token() == tokenInFlight ? "the throw's" : "other")
                                + ", ledger token moved on " + (was != null && was.token() != c1.token()));
                ph = 1;
            }
            case 1 -> {
                if (n() < 3) return false;
                final List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, BIG, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get()));
                final ItemEntity drop = drops.size() == 1 ? drops.get(0) : null;
                final SpearState st0 = drop == null ? null : drop.getItem().getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
                final boolean quiet = SpearGuard.WARN_LOG.stream().noneMatch(s -> s.contains("is lost"));
                check("9 save: the stale entity turned into one hollow item drop and discarded itself, and the copy is not reported lost",
                        stale.isRemoved() && stale.getStack().isEmpty() && drop != null && st0 == SpearState.HOLLOW_STALE && c1.state() != TitanSpearLedger.State.LOST && quiet,
                        "entity removed " + stale.isRemoved() + ", drops " + drops.size() + ", state " + st0 + ", copy " + c1.state() + ", warnings " + SpearGuard.WARN_LOG.size());
                check("9 save: and only the caught stack in the inventory is a working copy", a.getInventory().getItem(3) == stack1 && TitanSpears.stateOf(stack1, server) == SpearState.OK,
                        "inventory " + (a.getInventory().getItem(3) == stack1) + ", state " + TitanSpears.stateOf(stack1, server));
                if (drop != null) drop.discard();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- an enderman that dodges --------------------------------------------------------------------------------

    private boolean sceneEnderman(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                end2 = mob(level, EntityType.ENDERMAN, SX + 10.5, FLOOR + 1, SZ + 0.5);
                end2Start = end2.position();
                s2 = throwIt(level, a, stack1, 3, SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F, 20);
                ph = 1;
            }
            case 1 -> {
                if (s2.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (s2.state() == ThrownTitanSpear.State.FLYING) return false;
                final double moved = end2.position().distanceTo(end2Start);
                check("3 direct hit: an enderman hit the same way dodges (health untouched, it teleported) and the rift still opens at the hit point",
                        end2.getHealth() == end2.getMaxHealth() && moved > 0.5 && s2.state() == ThrownTitanSpear.State.RIFT
                                && s2.centre().distanceTo(end2Start.add(0, 0.5, 0)) < 0.05,
                        "health " + round(end2.getHealth()) + "/" + round(end2.getMaxHealth()) + ", it moved " + round(moved) + ", rift at " + vec(s2.centre())
                                + ", hit point " + vec(end2Start.add(0, 0.5, 0)));
                recall(s2, a, stack1, 3);
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- the owner is gone during the rift ------------------------------------------------------------------------

    private boolean sceneGone(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                stackD = TitanSpears.makeStack(server, c2);
                sd = throwIt(level, d, stackD, 0, SX + 0.5, FLOOR + 1, SZ + 14.5, -90F, 5F, 20);
                ph = 1;
            }
            case 1 -> {
                if (sd.isRemoved()) throw new IllegalStateException("the spear vanished before the owner left");
                if (sd.state() == ThrownTitanSpear.State.RIFT && sd.riftTick() >= 10) {
                    centre = sd.centre();
                    d.discard();
                    ph = 2;
                }
            }
            case 2 -> {
                if (!sd.isRemoved()) return false;
                final List<ThrownTitanSpear> laid = lyingOf(level, BIG, c2);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(level, BIG);
                check("7 owner gone: the owner removed during the rift, the spear lay down at the centre as one lying spear (the same stack, no item), "
                                + "bound to its holder, the copy written down as lying there, not lost",
                        drop != null && drop.getStack() == stackD && items == 0 && drop.position().distanceTo(centre) < 1.0 && c2.lying()
                                && c2.holder().equals(d.getUUID()) && c2.state() != TitanSpearLedger.State.LOST,
                        "lying spears " + laid.size() + ", same stack " + (drop != null && drop.getStack() == stackD) + ", spear items " + items + ", "
                                + (drop == null ? "-" : round(drop.position().distanceTo(centre))) + " from the centre, copy lying " + c2.lying() + ", " + c2.state());
                final int total = countCopy(level, c2);
                check("7 owner gone: still exactly one spear of that copy in the world (the lying one)", total == 1, "stacks of the copy: " + total);
                if (drop != null) takeAway(level, drop, c2);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- the owner dies on the way back ----------------------------------------------------------------------------

    private boolean sceneDies(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                stackE = TitanSpears.makeStack(server, c3);
                se = throwIt(level, e, stackE, 0, SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 5F, 20);
                ph = 1;
            }
            case 1 -> {
                if (se.isRemoved()) throw new IllegalStateException("the spear vanished before the way home");
                if (se.state() == ThrownTitanSpear.State.RETURNING && se.age() >= Math.max(2, se.returnTicks() / 2)) {
                    dropFrom = se.position();
                    e.setHealth(0F);
                    check("8 owner dies: halfway through RETURNING the owner's health is 0 (the spear is " + se.age() + " of " + se.returnTicks() + " ticks on its way)", !e.isAlive(),
                            "alive " + e.isAlive() + ", spear at " + vec(dropFrom));
                    ph = 2;
                }
            }
            case 2 -> {
                if (!se.isRemoved()) {
                    if (n() > 200) throw new IllegalStateException("the spear did not drop");
                    return false;
                }
                final List<ThrownTitanSpear> laid = lyingOf(level, BIG, c3);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(level, BIG);
                check("8 owner dies: the spear lay down where it was that tick, as one lying spear bound to its holder (the very stack, no item, not in the inventory)",
                        drop != null && drop.getStack() == stackE && items == 0 && drop.position().distanceTo(dropFrom) < 1.5 && e.getInventory().getItem(0).isEmpty()
                                && c3.lying() && c3.holder().equals(e.getUUID()),
                        "lying spears " + laid.size() + ", spear items " + items + ", " + (drop == null ? "-" : round(drop.position().distanceTo(dropFrom)))
                                + " blocks from where it was, copy lying " + c3.lying() + ", " + c3.state());
                if (drop != null) takeAway(level, drop, c3);
                e.setHealth(e.getMaxHealth());
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- creative ---------------------------------------------------------------------------------------------------

    private boolean sceneCreative(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        stackF = TitanSpears.makeStack(server, c5);
        f.setGameMode(GameType.CREATIVE);
        sf = throwIt(level, f, stackF, 0, SX + 0.5, FLOOR + 1, SZ + 34.5, -90F, 5F, 20);
        final int total = countCopy(level, c5);
        check("10 creative: a creative-mode throw also takes the stack out of the inventory: one spear in the world, held by the entity",
                f.isCreative() && sf != null && f.getInventory().getItem(0).isEmpty() && sf.getStack() == stackF && total == 1,
                "creative " + f.isCreative() + ", slot empty " + f.getInventory().getItem(0).isEmpty() + ", same stack " + (sf != null && sf.getStack() == stackF) + ", stacks of the copy " + total);
        if (sf != null) recall(sf, f, stackF, 0);
        f.setGameMode(GameType.SURVIVAL);
        return true;
    }

    // ---- a load while the owner is not there ----------------------------------------------------------------------------

    private ItemStack stackL;
    private ThrownTitanSpear sl, sl2;
    private CompoundTag tagL;
    private long tickL;

    /**
     * A server restart in the middle of a rift, with the owner offline: the saved entity is loaded again with no owner to
     * be found. It carries on with the rift, and when the way home would start it drops, protected for the owner.
     */
    private boolean sceneReload(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                e.getInventory().clearContent();
                stackL = TitanSpears.makeStack(server, c3);
                sl = throwIt(level, e, stackL, 1, SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 5F, 20);
                ph = 1;
            }
            case 1 -> {
                if (sl.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (sl.state() == ThrownTitanSpear.State.RIFT && sl.riftTick() >= 20) {
                    tagL = sl.saveWithoutId(new CompoundTag());
                    centre = sl.centre();
                    // the old entity goes without a trace (the chunk is saved and the world restarts), the saved one is loaded
                    sl.setStack(ItemStack.EMPTY);
                    sl.discard();
                    sl2 = reload(level, tagL);
                    level.addFreshEntity(sl2);
                    check("9 save: a RIFT entity loaded with no owner to be found carries on in RIFT (it is not stale: nothing was caught)",
                            sl2.getOwner() == null && sl2.state() == ThrownTitanSpear.State.RIFT && sl2.riftTick() == 20 && !sl2.isRemoved(),
                            "owner found " + (sl2.getOwner() != null) + ", state " + sl2.state() + ", rift tick " + sl2.riftTick());
                    ph = 2;
                }
            }
            case 2 -> {
                if (!sl2.isRemoved()) {
                    if (sl2.state() != ThrownTitanSpear.State.RIFT) throw new IllegalStateException("left the rift as " + sl2.state());
                    return false;
                }
                final List<ThrownTitanSpear> laid = lyingOf(level, BIG, c3);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(level, BIG);
                final SpearMark mark = drop == null ? null : drop.getStack().get(WakingComponents.TITAN_SPEAR_MARK.get());
                check("9 save: the loaded spear finished its rift (the burst came) and lay down at the centre, bound to its holder, still the current token, copy not lost",
                        drop != null && items == 0 && c3.holder().equals(e.getUUID()) && mark != null && mark.token() == c3.token()
                                && drop.position().distanceTo(centre) < 1.0 && c3.lying() && c3.state() != TitanSpearLedger.State.LOST,
                        "lying spears " + laid.size() + ", spear items " + items + ", " + (drop == null ? "-" : round(drop.position().distanceTo(centre)))
                                + " from the centre, token current " + (mark != null && mark.token() == c3.token()) + ", copy lying " + c3.lying() + ", " + c3.state());
                if (drop != null) takeAway(level, drop, c3);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- the owner is more than 96 blocks away when the way home starts ---------------------------------------------------

    private boolean sceneTooFar(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                e.getInventory().clearContent();
                stackL = TitanSpears.makeStack(server, c3);
                sl = throwIt(level, e, stackL, 1, SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 5F, 20);
                ph = 1;
            }
            case 1 -> {
                if (sl.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (sl.state() == ThrownTitanSpear.State.RIFT && sl.riftTick() >= 10) {
                    centre = sl.centre();
                    e.moveTo(SX + 210.5, FLOOR + 1, SZ + 24.5, 0F, 0F);          // round 3: a thrown spear flies home from up to max(96, 150 + 26) = 176 blocks
                    ph = 2;
                }
            }
            case 2 -> {
                if (!sl.isRemoved()) return false;
                final List<ThrownTitanSpear> laid = lyingOf(level, BIG, c3);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(level, BIG);
                check("8 too far: an owner more than 176 blocks away when the way home starts: the spear lay down at the rift centre, bound to him, and is in nobody's inventory",
                        drop != null && drop.getStack() == stackL && items == 0 && drop.position().distanceTo(centre) < 1.0 && e.getInventory().getItem(1).isEmpty() && c3.lying(),
                        "lying spears " + laid.size() + ", spear items " + items + ", " + (drop == null ? "-" : round(drop.position().distanceTo(centre))) + " from the centre, owner "
                                + round(e.distanceToSqr(centre) > 0 ? Math.sqrt(e.distanceToSqr(centre)) : 0) + " blocks off");
                if (drop != null) takeAway(level, drop, c3);
                e.moveTo(SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- the owner is in another dimension when the way home starts -------------------------------------------------

    private ItemStack stackX;
    private ThrownTitanSpear sx;
    private Vec3 centreX;

    /** The End's thrower owns a spear that flies in the overworld: no way home crosses dimensions, so it drops at the centre. */
    private boolean sceneOtherDimension(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                h.getInventory().clearContent();
                stackX = TitanSpears.makeStack(server, c4);
                sx = new ThrownTitanSpear(level, h, stackX, 0);
                sx.moveTo(SX + 0.5, FLOOR + 2.5, SZ + 19.5, 0F, 0F);
                sx.shoot(1.0, -0.2, 0.0, ThrownTitanSpear.SPEED, 0.0F);
                level.addFreshEntity(sx);
                centreX = null;
                ph = 1;
            }
            case 1 -> {
                if (!sx.isRemoved()) {
                    if (centreX == null && sx.state() == ThrownTitanSpear.State.RIFT) centreX = sx.centre();
                    if (n() > 200) throw new IllegalStateException("the spear never left: state " + sx.state());
                    return false;
                }
                final List<ThrownTitanSpear> laid = lyingOf(level, BIG, c4);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(level, BIG);
                check("7 owner elsewhere: an owner in another dimension when the way home starts: the spear lay down at the rift centre, in nobody's inventory, not lost",
                        centreX != null && drop != null && drop.getStack() == stackX && items == 0 && drop.position().distanceTo(centreX) < 1.0
                                && h.getInventory().getItem(0).isEmpty() && h.level() != level && c4.lying() && c4.state() != TitanSpearLedger.State.LOST,
                        "lying spears " + laid.size() + ", spear items " + items + ", " + (drop == null || centreX == null ? "-" : round(drop.position().distanceTo(centreX)))
                                + " from the centre, owner in " + h.level().dimension().location() + ", copy lying " + c4.lying() + ", " + c4.state());
                if (drop != null) takeAway(level, drop, c4);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- a long way home (T near its top) ------------------------------------------------------------------------------------

    private boolean sceneLongReturn(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                e.getInventory().clearContent();
                stackL = TitanSpears.makeStack(server, c3);
                sl = throwIt(level, e, stackL, 1, SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 5F, 20);
                expectT = -1;
                ph = 1;
            }
            case 1 -> {
                if (sl.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (sl.state() == ThrownTitanSpear.State.RIFT && sl.riftTick() >= 5) {
                    e.moveTo(SX + 50.5, FLOOR + 1, SZ + 24.5, 90F, 0F);           // about 34 blocks from the rift
                    ph = 2;
                }
            }
            case 2 -> {
                if (sl.state() == ThrownTitanSpear.State.RETURNING && expectT < 0) {
                    final Vec3 end = e.getEyePosition().subtract(0, 0.4, 0);
                    expectT = Math.max(10, Math.min(36, (int) Math.round(sl.position().distanceTo(end) / 1.4)));
                    check("6 return: from 34 blocks away T is much longer (clamped to 36 at most) and is the formula's", sl.returnTicks() == expectT && expectT > 20 && expectT <= 36,
                            "distance " + round(sl.position().distanceTo(end)) + ", T " + sl.returnTicks() + ", formula " + expectT);
                    tickL = tick;
                }
                if (e.getInventory().getItem(1) == stackL) {
                    final long took = tick - tickL;
                    check("6 return: the spear came home to the remembered slot within T ticks of the start of the way, the very stack, and the entity is gone",
                            took <= expectT && sl.isRemoved() && sl.getStack().isEmpty() && countCopy(level, c3) == 1 && TitanSpears.stateOf(stackL, server) == SpearState.OK,
                            took + " ticks, T " + expectT + ", copies " + countCopy(level, c3) + ", state " + TitanSpears.stateOf(stackL, server));
                    e.getInventory().clearContent();
                    e.moveTo(SX + 0.5, FLOOR + 1, SZ + 24.5, -90F, 0F);
                    return true;
                }
                if (sl.isRemoved()) {
                    check("6 return: the spear came home from far away", false, "the entity is gone but the stack is not in slot 1");
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    // ---- /kill and lag-clearing mods ------------------------------------------------------------------------------------------

    private boolean sceneKilled(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                f.getInventory().clearContent();
                stackF = TitanSpears.makeStack(server, c5);
                sf = throwIt(level, f, stackF, 0, SX + 0.5, FLOOR + 1, SZ + 34.5, -90F, 0F, 20);
                ph = 1;
            }
            case 1 -> {
                if (sf.age() < 1) return false;
                SpearGuard.WARN_LOG.clear();
                sf.kill();
                final boolean warned = SpearGuard.WARN_LOG.stream().anyMatch(w -> w.contains(c5.label()) && w.contains("is lost"));
                check("2 lost: a thrown spear removed from outside (as /kill does) marks its copy LOST with the place, and logs a warning",
                        c5.state() == TitanSpearLedger.State.LOST && c5.lostPos() != null && "minecraft:overworld".equals(c5.lostDim()) && warned,
                        "state " + c5.state() + ", at " + c5.lostPos() + ", warned " + warned);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- a Titan: credit, hurt, not moved ---------------------------------------------------------------------------

    private boolean sceneTitan(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                final BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(SX + 24, 0, SZ + 8));
                final Vec3 at = new Vec3(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
                titan = Waker.wakeAt(level, at.add(-20, 0, 0), Rites.palette("titan"), Rites.height("titan"), at);
                if (titan == null) throw new IllegalStateException("no Titan");
                titan.setWake(0);
                clearGoals(titan);
                ph = 1;
            }
            case 1 -> {
                if (n() < 20) return false;
                // aim at the Titan's own box (its feet), a little high for the spear's fall
                final Vec3 aim = titan.getBoundingBox().getCenter().add(0, 0.8, 0);
                final Vec3 from = new Vec3(SX + 0.5, FLOOR + 1, SZ + 8.5);
                final Vec3 eye = from.add(0, 1.62, 0);
                final double dx = aim.x - eye.x, dy = aim.y - eye.y, dz = aim.z - eye.z;
                final float yaw = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
                final float pitch = (float) (-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                st = throwIt(level, a, stack1, 3, from.x, from.y, from.z, yaw, pitch, 20);
                ph = 2;
            }
            case 2 -> {
                if (st.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (st.state() == ThrownTitanSpear.State.FLYING) return false;
                final TitanSpears.Dealt dealt = titan.spearDamage().get(a.getUUID());
                final double dTitan = ThrownTitanSpear.distanceToBox(titan.getBoundingBox(), st.centre());
                check("3 direct hit: a throw at the Titan is credited to the thrower in the damage map (colossus parts count)",
                        dealt != null && dealt.damage() > 0, "credited " + (dealt == null ? "nothing" : round(dealt.damage())) + ", rift centre " + vec(st.centre())
                                + ", " + round(dTitan) + " blocks from the Titan's own box, hit a " + (st.centre().y > titan.getY() + 6 ? "high" : "low") + " part");
                titanCredit49 = dealt == null ? 0 : dealt.damage();
                ph = 3;
            }
            case 3 -> {
                if (st.isRemoved()) throw new IllegalStateException("the spear vanished in the rift");
                if (st.riftTick() == 49) {
                    titanAt49 = titan.position();
                    titanHealth49 = titan.getHealth();
                    final TitanSpears.Dealt dealt = titan.spearDamage().get(a.getUUID());
                    titanCredit49 = dealt == null ? 0 : dealt.damage();
                    titan.invulnerableTime = 0;
                    // knockback resistance 0: vanilla's hurt() would push it now, so "not moved" tests the rift, not the attribute
                    titan.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0);
                    ph = 4;
                }
            }
            case 4 -> {
                if (st.riftTick() < 51) return false;
                final double dBox = ThrownTitanSpear.distanceToBox(titan.getBoundingBox(), st.centre());
                final TitanSpears.Dealt dealt = titan.spearDamage().get(a.getUUID());
                final double credit = dealt == null ? 0 : dealt.damage();
                final boolean hit = st.burstLog().stream().anyMatch(b -> b.type() == WakingWorld.COLOSSUS.get());
                final Vec3 dm = titan.getDeltaMovement();
                final double push = Math.sqrt(dm.x * dm.x + dm.z * dm.z);
                check("5 burst: a Titan (knockback resistance set to 0) within 5 blocks of the rift (to its box) loses health, is not moved or pushed, and the burst is credited to the thrower",
                        dBox <= 5.0 && hit && titan.getHealth() < titanHealth49 && titan.position().distanceTo(titanAt49) < 0.05 && push < 0.05 && credit > titanCredit49,
                        "d " + round(dBox) + ", burst hit it " + hit + ", health " + round(titanHealth49) + " -> " + round(titan.getHealth()) + ", moved "
                                + round(titan.position().distanceTo(titanAt49)) + ", horizontal speed " + round(push) + ", credit " + round(titanCredit49) + " -> " + round(credit));
                recall(st, a, stack1, 3);
                titan.discard();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- the void of the End -----------------------------------------------------------------------------------------

    private boolean sceneVoid(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                final int min = end.getMinBuildHeight();
                int seen = -1;
                for (int x = 0; x < 170; x++) {
                    final boolean ground = end.getHeight(Heightmap.Types.MOTION_BLOCKING, x, 0) > min + 1;
                    if (ground) seen = x;
                    else if (seen >= 20) {
                        edge = x;
                        break;
                    }
                }
                check("12 void: the End's main island has an edge along +x", edge > 20 && edge < 170 && VoidGuard.groundUnder(end, edge - 1.5, 0.5) && !VoidGuard.groundUnder(end, edge + 0.5, 0.5),
                        "edge at x = " + edge + ", min build height " + min);
                final ItemStack stackHeld = TitanSpears.makeStack(server, c4);
                // the thrower hangs over the void just past the edge and throws straight down: the spear falls out of the world
                st = throwIt(end, h, stackHeld, 0, edge + 2.5, 2.0, 0.5, 0F, 90F, 20);
                ph = 1;
                stackH = stackHeld;
            }
            case 1 -> {
                if (!st.isRemoved()) {
                    if (n() > 100) throw new IllegalStateException("the spear never left: state " + st.state() + " at " + vec(st.position()));
                    return false;
                }
                final AABB endBox = new AABB(edge - 60, -80, -40, edge + 60, 320, 40);
                final List<ThrownTitanSpear> laid = lyingOf(end, endBox, c4);
                final ThrownTitanSpear drop = laid.size() == 1 ? laid.get(0) : null;
                final int items = spearItems(end, endBox);
                final int top = drop == null ? 0 : end.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(drop.getX()), (int) Math.floor(drop.getZ()));
                check("12 void: a spear thrown straight down off the edge of an End island ended as one lying spear on ground (onBelowWorld), the very stack, no item, not lost",
                        drop != null && drop.getStack() == stackH && items == 0 && drop.isAlive() && VoidGuard.groundUnder(end, drop.getX(), drop.getZ())
                                && drop.getY() >= top - 0.1 && c4.state() != TitanSpearLedger.State.LOST,
                        "lying spears " + laid.size() + ", spear items " + items + ", at " + (drop == null ? "-" : vec(drop.position())) + ", surface y " + top
                                + ", copy " + c4.state() + ", thrown from y 3.6 down to below " + (end.getMinBuildHeight() - 64));
                check("12 void: canUsePortal(true) is false for the thrown spear", !st.canUsePortal(true), "canUsePortal " + st.canUsePortal(true));
                if (drop != null) takeAway(end, drop, c4);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private static final Field GOALS, TARGETS;

    static {
        try {
            GOALS = Mob.class.getDeclaredField("goalSelector");
            TARGETS = Mob.class.getDeclaredField("targetSelector");
            GOALS.setAccessible(true);
            TARGETS.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    /** Sets a private static config value (a ModConfigSpec value) by name, as an operator editing the file would. */
    private static void setConfig(final String name, final Object value) {
        try {
            final Field field = me.lovkar.wakingworld.WakingConfig.class.getDeclaredField(name);
            field.setAccessible(true);
            final Object v = field.get(null);
            v.getClass().getMethod("set", Object.class).invoke(v, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(name, e);
        }
    }

    /** The goal selectors are protected in Mob: by reflection. Then no goal moves the mob, but its AI is on. */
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
        for (Entity en : scrap) if (!(en instanceof ThrownTitanSpear)) en.discard();
        scrap.clear();
    }

    /** Puts the stack in a slot, stands the player there and releases the use with {@code used} ticks held. */
    private ThrownTitanSpear throwIt(final ServerLevel level, final FakePlayer p, final ItemStack stack, final int slot, final double x, final double y, final double z,
                                     final float yaw, final float pitch, final int used) {
        p.moveTo(x, y, z, yaw, pitch);
        p.getInventory().setItem(slot, stack);
        p.getInventory().selected = slot;
        stack.remove(WakingComponents.TITAN_SPEAR_READY.get());
        // round 3: a hold past the minimum is a charged throw (faster, farther, less gravity); these scenes are round 2's numbers, so the throw is released at the minimum
        item.releaseUsing(stack, level, p, TitanSpearItem.USE_DURATION - Math.min(used, Ability.RIFT.minCharge()));
        final List<ThrownTitanSpear> list = spearsOf(level, p);
        return list.isEmpty() ? null : list.get(0);
    }

    private static List<ThrownTitanSpear> spearsOf(final ServerLevel level, final FakePlayer p) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(p.getX() - 400, level.getMinBuildHeight(), p.getZ() - 400, p.getX() + 400, level.getMaxBuildHeight(), p.getZ() + 400),
                s -> s.getOwner() == p && !s.isRemoved());
    }

    /** Ends a flight early for the next test: the entity lets go of the stack (so it is not lost) and the stack goes back. */
    private void recall(final ThrownTitanSpear spear, final FakePlayer p, final ItemStack stack, final int slot) {
        spear.setStack(ItemStack.EMPTY);
        spear.discard();
        p.getInventory().setItem(slot, stack);
        stack.remove(WakingComponents.TITAN_SPEAR_READY.get());
    }

    private static ThrownTitanSpear reload(final ServerLevel level, final CompoundTag tag) {
        final ThrownTitanSpear loaded = WakingWorld.TITAN_SPEAR.get().create(level);
        loaded.load(tag);
        return loaded;
    }

    /** What a save must keep: state, ticks, centre, slot, owner, and the stack with its mark. */
    private void same(final String what, final ThrownTitanSpear x, final ThrownTitanSpear y, final boolean sameStack) {
        final SpearMark mx = x.getStack().get(WakingComponents.TITAN_SPEAR_MARK.get()), my = y.getStack().get(WakingComponents.TITAN_SPEAR_MARK.get());
        final boolean ok = x.state() == y.state() && x.riftTick() == y.riftTick() && x.age() == y.age() && x.slot() == y.slot() && x.returnTicks() == y.returnTicks()
                && x.centre().distanceTo(y.centre()) < 1e-9 && x.position().distanceTo(y.position()) < 1e-9 && x.noPhysics == y.noPhysics
                && java.util.Objects.equals(x.ownerId(), y.ownerId()) && mx != null && mx.equals(my) && ItemStack.isSameItemSameComponents(x.getStack(), y.getStack());
        check(what + ": saveWithoutId then load gives an equal entity (state, rift tick, age, slot, centre, owner, and the stack with its mark)", ok,
                "state " + x.state() + "/" + y.state() + ", rift tick " + x.riftTick() + "/" + y.riftTick() + ", age " + x.age() + "/" + y.age() + ", slot " + x.slot() + "/" + y.slot()
                        + ", return ticks " + x.returnTicks() + "/" + y.returnTicks() + ", mark equal " + (mx != null && mx.equals(my)) + ", noPhysics " + x.noPhysics + "/" + y.noPhysics);
    }

    /** The lying spears (plan 2 section 8) of one copy in a box: what a drop of a working copy is now. */
    private static List<ThrownTitanSpear> lyingOf(final ServerLevel level, final AABB box, final TitanSpearLedger.Copy copy) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, box,
                t -> t.state() == ThrownTitanSpear.State.LYING && !t.isRemoved() && isCopy(t.getStack(), copy));
    }

    /** Spear item entities in a box, of any copy or none. */
    private static int spearItems(final ServerLevel level, final AABB box) {
        return level.getEntitiesOfClass(ItemEntity.class, box, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get())).size();
    }

    /** Takes a lying spear away for the next test: it lets go of its stack first (so it is not lost) and the copy lies nowhere. */
    private static void takeAway(final ServerLevel level, final ThrownTitanSpear lying, final TitanSpearLedger.Copy copy) {
        lying.setStack(ItemStack.EMPTY);
        lying.discard();
        TitanSpearLedger.get(level.getServer()).clearLying(copy);
    }

    /** Every stack of one copy: held by a thrown or lying spear, lying as an item, or in a FakePlayer's inventory. */
    private int countCopy(final ServerLevel level, final TitanSpearLedger.Copy copy) {
        int count = 0;
        for (ThrownTitanSpear t : level.getEntitiesOfClass(ThrownTitanSpear.class, BIG)) if (isCopy(t.getStack(), copy) && !t.isRemoved()) count++;
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, BIG)) if (isCopy(i.getItem(), copy)) count++;
        for (FakePlayer p : fakes) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (isCopy(p.getInventory().getItem(i), copy)) count++;
        }
        return count;
    }

    private static boolean isCopy(final ItemStack stack, final TitanSpearLedger.Copy copy) {
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return false;
        final SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return m != null && m.limited() == copy.limited() && m.n() == copy.n();
    }

    /** The stack's readyAt for the Rift (0 when it carries no cooldown yet). */
    private static long readyAt0(final ItemStack stack) {
        return stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).readyAt(Ability.RIFT);
    }

    private static String vec(final Vec3 v) {
        return round(v.x) + " " + round(v.y) + " " + round(v.z);
    }

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private void finish(final ServerLevel level) {
        LOG.info(TAG + "RESULT spearthrow: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
