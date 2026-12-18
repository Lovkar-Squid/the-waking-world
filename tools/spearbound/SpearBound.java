package me.lovkar.wwspearbound;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.SpearBinding;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear, chunk W2 (the bound spear, docs/PLAN-TITAN-SPEAR-2.md section 8), on the
 * dedicated rig. A working copy is never an item on the ground: it lies there as an entity only its holder takes.
 * <ol>
 *   <li>a Q drop: no item entity, one lying spear with that copy, its enchantment and its ability;</li>
 *   <li>60 ticks next to a non-holder (touch, right-click, attack), a hopper under it, a hopper minecart and a zombie that
 *       picks up loot: it lies where it lay;</li>
 *   <li>its holder standing on it gets nothing before the 40-tick toss delay, then gets it, with a new token, and the copy
 *       no longer lies anywhere; a right-click by the holder takes it at once;</li>
 *   <li>the holder 40 blocks off: it rises and flies home within 120 ticks; 120 blocks off or in the Nether: straight into
 *       his inventory;</li>
 *   <li>its chunk unloaded while the holder is far: the ledger tick sends it home from the snapshot (Sharpness III and the
 *       ability kept), and the saved entity, loaded again, discards itself; not lost;</li>
 *   <li>5b: a throw in its rift whose chunk really unloads (its ticket let go) while the holder is far: the copy lies where it
 *       stopped, the ledger tick sends it home, and the saved entity, loaded again, turns into a hollow item; 5c: the same with the
 *       holder near, the chunk back before any remint: the spear carries on in its rift and lets go of the lying record;</li>
 *   <li>a death without keepInventory: nothing drops, PENDING RETURN, back after the respawn;</li>
 *   <li>in a non-holder's inventory: back to the holder with a line for the carrier, and the rotation on the way took the
 *       snapshot (a name given just before is in it); the holder away: PENDING RETURN;</li>
 *   <li>the ledger tick finds a lying spear that stopped ticking with its holder far away: home, and the old entity goes;</li>
 *   <li>an enchantment given seconds before a death is in the stack that comes back;</li>
 *   <li>the ender chest is left alone, and so is a death with keepInventory;</li>
 *   <li>an explosion and a real piston do not move it, an attack by a non-holder changes nothing;</li>
 *   <li>the entity type is in c:capturing_not_supported, c:teleporting_not_supported and Ars Nouveau's bubble and rewind
 *       blacklists;</li>
 *   <li>the holder with a full inventory: it stays, one entity, and he gets it once a slot is free;</li>
 *   <li>14: put into a chest by hand (the chest menu's shift-click), a hopper under the chest and a hopper minecart under a
 *       second one take the dirt beside it and never the spear, nor does a pipe through the chest's or a chest minecart's item
 *       handler, nor one another mod's provider asks for on the way (a nested query); a menu built on that handler moves it within
 *       the chest whole; it comes out by hand.</li>
 * </ol>
 * The tick's delivery pass only reaches the server's player list: the probe calls the same {@link TitanSpears#deliver}
 * for its FakePlayers. Prints CHECK lines and every chat line sent, then RESULT, then stops the server; the game rules,
 * the difficulty and the test seams are put back first.
 */
@Mod("wwspearbound")
public class SpearBound {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearbound");
    private static final String TAG = "[spearbound] ";
    /** Where the site is: far from the spawn chunks, a stone platform high above whatever the terrain is. */
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final AABB BIG = new AABB(SX - 60, FLOOR - 30, SZ - 60, SX + 80, FLOOR + 60, SZ + 60);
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

    private FakePlayer a, b, aNether;
    private TitanSpearItem item;
    private TitanSpearLedger.Copy c1;
    private Holder<Enchantment> sharpness, knockback;
    private boolean daylight, mobSpawning, fireTick, keepInventory;
    private Difficulty difficulty;

    // what the steps hand on
    private ThrownTitanSpear lying, reloaded;
    private ItemStack held;
    private Vec3 at;
    private long tokenThen;
    private int mark, seenReturning;
    private double knock;
    private CompoundTag saved;
    private Zombie zombie;
    private MinecartHopper cart;
    private BlockPos hopperPos, pistonPos, redstonePos;
    private ThrownTitanSpear inFlight, resumed;
    private ItemStack thrownStack;
    private BlockPos chestPos, cartChestPos;
    /** 14, another mod's provider: armed with the chest it answers for, it asks for the other chest's handler on the way. */
    private volatile BlockPos nestFrom, nestTo;
    private volatile IItemHandler nested;
    private volatile boolean nestAsked;

    public SpearBound(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> n() >= 40);
        add("deliver", this::deliverFirst);
        add("1 Q drop and 3 the toss delay", this::dropAndWait);
        add("2 nobody else takes it", this::guarded);
        add("4 recall from 40 blocks", this::recallNear);
        add("4 recall from 120 blocks", this::recallFar);
        add("4 recall into the Nether", this::recallNether);
        add("5 unloaded while away", this::unloaded);
        add("5b thrown, its chunk unloaded while away", this::thrownUnloaded);
        add("5c thrown, its chunk back before the remint", this::thrownBack);
        add("6 death", this::death);
        add("9 an enchantment just given survives a death", this::freshEnchantment);
        add("7 wrong hands", this::wrongHands);
        add("8 the ledger tick", this::ledgerTick);
        add("10 ender chest and keepInventory", this::enderChest);
        add("11 explosion, piston, attack", this::unmoved);
        add("12 tags", this::tags);
        add("13 full inventory", this::fullInventory);
        add("14 automation", this::automation);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        // after the mod's own provider (this mod loads after it, same phase) and before NeoForge's (normal priority)
        modBus.addListener(EventPriority.HIGH, this::onCapabilities);
    }

    /**
     * Another mod's item handler provider for chests, the kind that asks for a second container's handler while it works (a chest
     * that links to a neighbour, say). It answers nothing itself. The mod's provider is asked first and asks again for the handler
     * it wraps; inside that query this one is asked, and while armed it asks for the other chest's handler, which must come
     * back wrapped too.
     */
    private void onCapabilities(final RegisterCapabilitiesEvent e) {
        e.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, be, side) -> {
            final BlockPos from = nestFrom;
            if (from != null && from.equals(pos) && level instanceof ServerLevel) {
                nestFrom = null;                                                  // once
                nestAsked = true;
                nested = Capabilities.ItemHandler.BLOCK.getCapability(level, nestTo, null, null, side);
            }
            return null;
        }, Blocks.CHEST);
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
            restore(level);
            LOG.info(TAG + "RESULT spearbound: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    private int n() {
        return tick - stepStart;
    }

    // ---- setup -------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        final GameRules rules = level.getGameRules();
        daylight = rules.getBoolean(GameRules.RULE_DAYLIGHT);
        mobSpawning = rules.getBoolean(GameRules.RULE_DOMOBSPAWNING);
        fireTick = rules.getBoolean(GameRules.RULE_DOFIRETICK);
        keepInventory = rules.getBoolean(GameRules.RULE_KEEPINVENTORY);
        difficulty = server.getWorldData().getDifficulty();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(false, server);
        level.setDayTime(18000);
        server.setDifficulty(Difficulty.NORMAL, true);                         // the rig is peaceful, which removes hostile mobs at once
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        item = WakingItems.TITAN_SPEAR.get();
        a = fake(level, "BoundA");
        b = fake(level, "BoundB");
        final ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) throw new IllegalStateException("no Nether");
        aNether = fake(nether, "BoundA");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        TitanSpears.playersForTest.put(b.getUUID(), b);
        final var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        sharpness = enchantments.getOrThrow(Enchantments.SHARPNESS);
        knockback = enchantments.getOrThrow(Enchantments.KNOCKBACK);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "BoundA", 5, level.getGameTime(), 0, 0);
        check("setup: a dedicated server, one copy for A, A and B behind the test seam, A's Nether self with the same id",
                server.isDedicatedServer() && TitanSpears.limited(server) && c1 != null && c1.holder().equals(a.getUUID())
                        && TitanSpears.playerOf(server, a.getUUID()) == a && aNether != a && aNether.getUUID().equals(a.getUUID())
                        && aNether.level() == nether && WakingConfig.spearRecallDistance() == 32,
                "dedicated " + server.isDedicatedServer() + ", limited " + TitanSpears.limited(server) + ", copy " + (c1 == null ? "-" : c1.label())
                        + ", Nether self in " + aNether.level().dimension().location() + ", recall distance " + WakingConfig.spearRecallDistance());
        platform(level);
        return true;
    }

    /** A FakePlayer with its own name and id in a level. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearbound:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with clear air above it, so the terrain under the site does not matter. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 10; x <= SX + 44; x++) {
            for (int z = SZ - 10; z <= SZ + 20; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 10; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    /** The claim is delivered to A as it would be to a player; then the stack gets Sharpness III and Void Dash selected. */
    private boolean deliverFirst(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        final int given = TitanSpears.deliver(server, a);
        chat("delivery");
        held = find(a, c1);
        if (held.isEmpty()) throw new IllegalStateException("A got no spear (given " + given + ")");
        held.enchant(sharpness, 3);
        held.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), 1);
        moveTo(a, held, 0);
        a.getInventory().selected = 0;
        check("deliver: A holds copy I/5, DELIVERED, with Sharpness III and Void Dash selected",
                given == 1 && c1.state() == TitanSpearLedger.State.DELIVERED && a.getInventory().getItem(0) == held
                        && EnchantmentHelper.getItemEnchantmentLevel(sharpness, held) == 3,
                "given " + given + ", " + c1.state() + ", sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, held));
        return true;
    }

    // ---- 1. a Q drop, 3. the toss delay -------------------------------------------------------------------------

    private boolean dropAndWait(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                final boolean dropped = a.drop(false);
                final List<ThrownTitanSpear> laid = lyingOf(level, c1);
                lying = laid.size() == 1 ? laid.get(0) : null;
                final ItemStack s = lying == null ? ItemStack.EMPTY : lying.getStack();
                final SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
                check("1 Q drop: no item entity; one lying spear with that copy, its current token, Sharpness III and Void Dash; the copy lies there",
                        dropped && spearItems(level) == 0 && lying != null && m != null && m.token() == c1.token()
                                && EnchantmentHelper.getItemEnchantmentLevel(sharpness, s) == 3 && s.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0) == 1
                                && c1.lying() && a.getInventory().getItem(0).isEmpty() && countCopy(level) == 1,
                        "dropped " + dropped + ", spear items " + spearItems(level) + ", lying spears " + laid.size() + ", token current "
                                + (m != null && m.token() == c1.token()) + ", sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, s)
                                + ", ability " + s.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0) + ", copy lying " + c1.lying()
                                + ", stacks of the copy " + countCopy(level));
                if (lying == null) return true;
                held = lying.getStack();                                       // the drop split it off: a new object with the same components
                check("3 toss delay: a spear its holder threw away waits 40 ticks before he can take it",
                        lying.pickupDelay() == TitanSpears.TOSS_DELAY, "pickup delay " + lying.pickupDelay());
                tokenThen = c1.token();
                mark = tick;
                ph = 1;
            }
            case 1 -> {
                // A stands on it all along
                if (!lying.isRemoved()) {
                    a.moveTo(lying.getX(), lying.getY(), lying.getZ());
                    if (tick - mark == 38) {
                        check("3 toss delay: 38 ticks on, A standing on it has not got it", find(a, c1).isEmpty() && lying.state() == ThrownTitanSpear.State.LYING,
                                "A holds it " + !find(a, c1).isEmpty() + ", " + lying.state());
                    }
                    if (tick - mark > 80) throw new IllegalStateException("A never got the spear back");
                    return false;
                }
                final int took = tick - mark;
                final ItemStack back = find(a, c1);
                final SpearMark m = back.get(WakingComponents.TITAN_SPEAR_MARK.get());
                check("3 toss delay: then A gets it (40 ticks after the drop): the same stack, a new token, the copy lies nowhere, no item, one stack",
                        took >= 39 && took <= 42 && !back.isEmpty() && back == held && m.token() == c1.token() && m.token() != tokenThen
                                && !c1.lying() && c1.state() == TitanSpearLedger.State.DELIVERED && spearItems(level) == 0 && countCopy(level) == 1,
                        took + " ticks, holds it " + !back.isEmpty() + ", token rotated " + (m != null && m.token() != tokenThen) + ", copy lying " + c1.lying()
                                + ", spear items " + spearItems(level) + ", stacks of the copy " + countCopy(level));
                held = back;
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 2. nobody else takes it ------------------------------------------------------------------------------

    private boolean guarded(final ServerLevel level) throws ReflectiveOperationException {
        switch (ph) {
            case 0 -> {
                a.moveTo(SX + 0.5, FLOOR + 1, SZ - 6.5, 0F, 0F);                // 13 blocks off: nearer than the recall distance
                hopperPos = new BlockPos(SX + 6, FLOOR + 1, SZ + 6);
                level.setBlock(hopperPos, Blocks.HOPPER.defaultBlockState(), 3);
                lying = TitanSpears.layDown(level, new Vec3(SX + 6.5, FLOOR + 2.2, SZ + 6.5), take(a, held), 0);
                if (lying == null) throw new IllegalStateException("no lying spear");
                cart = EntityType.HOPPER_MINECART.create(level);
                cart.moveTo(SX + 6.5, FLOOR + 1, SZ + 7.5, 0F, 0F);
                level.addFreshEntity(cart);
                zombie = EntityType.ZOMBIE.create(level);
                zombie.moveTo(SX + 7.5, FLOOR + 1, SZ + 6.5, 0F, 0F);
                zombie.setPersistenceRequired();
                zombie.setCanPickUpLoot(true);
                clearGoals(zombie);
                zombie.getAttribute(Attributes.ARMOR).setBaseValue(0);
                level.addFreshEntity(zombie);
                ph = 1;
            }
            case 1 -> {
                if (n() < 10 || !lying.onGround() && n() < 40) return false;
                at = lying.position();                                         // settled in the hopper's bowl
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (lying.isRemoved()) throw new IllegalStateException("the spear went while B tried");
                if ((tick - mark) % 10 == 0) {
                    b.moveTo(lying.getX(), lying.getY(), lying.getZ());
                    lying.playerTouch(b);
                    final InteractionResult r = lying.interact(b, InteractionHand.MAIN_HAND);
                    b.attack(lying);
                    if (r != InteractionResult.PASS) check("2 guarded: a right-click by B is passed on", false, "result " + r);
                }
                if (tick - mark < 60) return false;
                final HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(hopperPos);
                check("2 guarded: 60 ticks with B touching, right-clicking and hitting it, on a hopper, by a hopper minecart and a zombie that picks up loot: "
                                + "it lies where it lay, nobody holds it, the copy still lies there for A",
                        !lying.isRemoved() && lying.state() == ThrownTitanSpear.State.LYING && lying.position().distanceTo(at) < 0.01
                                && hopper != null && hopper.isEmpty() && cart.isEmpty() && zombie.getMainHandItem().isEmpty() && find(b, c1).isEmpty()
                                && find(a, c1).isEmpty() && c1.lying() && c1.holder().equals(a.getUUID()) && spearItems(level) == 0 && countCopy(level) == 1,
                        "moved " + round(lying.position().distanceTo(at)) + ", hopper empty " + (hopper != null && hopper.isEmpty()) + ", cart empty " + cart.isEmpty()
                                + ", zombie holds " + zombie.getMainHandItem() + ", B holds it " + !find(b, c1).isEmpty() + ", copy lying " + c1.lying()
                                + ", stacks of the copy " + countCopy(level));
                // the holder's right-click takes it at once, wherever he is
                final InteractionResult mine = lying.interact(a, InteractionHand.MAIN_HAND);
                check("3 right-click: the holder's right-click takes it at once", mine == InteractionResult.CONSUME && lying.isRemoved() && !find(a, c1).isEmpty() && !c1.lying(),
                        "result " + mine + ", removed " + lying.isRemoved() + ", A holds it " + !find(a, c1).isEmpty());
                held = find(a, c1);
                zombie.discard();
                cart.discard();
                level.setBlock(hopperPos, Blocks.AIR.defaultBlockState(), 3);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4. the recall -----------------------------------------------------------------------------------------

    private static final Vec3 P = new Vec3(SX + 0.5, FLOOR + 1, SZ + 12.5);

    private boolean recallNear(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                lying = TitanSpears.layDown(level, P, take(a, held), 0);
                a.moveTo(P.x + 40, P.y, P.z, 90F, 0F);
                seenReturning = -1;
                ph = 1;
            }
            case 1 -> {
                if (seenReturning < 0 && !lying.isRemoved() && lying.state() == ThrownTitanSpear.State.RETURNING) seenReturning = n();
                final ItemStack back = find(a, c1);
                if (back.isEmpty()) {
                    if (n() > 260) throw new IllegalStateException("the spear never came home from 40 blocks");
                    return false;
                }
                check("4 recall: A 40 blocks off - within 120 ticks the spear rises and flies home (RETURNING), then it is in his inventory, the copy lies nowhere",
                        seenReturning > 0 && seenReturning <= 120 && lying.isRemoved() && back == held && !c1.lying() && countCopy(level) == 1,
                        "RETURNING after " + seenReturning + " ticks, home after " + n() + ", same stack " + (back == held) + ", copy lying " + c1.lying());
                held = back;
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean recallFar(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                lying = TitanSpears.layDown(level, P, take(a, held), 0);
                a.moveTo(P.x + 120, P.y, P.z, 90F, 0F);
                seenReturning = -1;
                ph = 1;
            }
            case 1 -> {
                if (!lying.isRemoved() && lying.state() == ThrownTitanSpear.State.RETURNING) seenReturning = n();
                final ItemStack back = find(a, c1);
                if (back.isEmpty()) {
                    if (n() > 200) throw new IllegalStateException("the spear never came from 120 blocks");
                    return false;
                }
                check("4 recall: A 120 blocks off (beyond 96) - it never flies, it is straight in his inventory after about 100 ticks",
                        seenReturning < 0 && lying.isRemoved() && back == held && n() <= 120 && !c1.lying() && countCopy(level) == 1,
                        "RETURNING seen " + (seenReturning >= 0) + ", after " + n() + " ticks, same stack " + (back == held) + ", copy lying " + c1.lying());
                held = back;
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean recallNether(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                lying = TitanSpears.layDown(level, P, take(a, held), 0);
                TitanSpears.playersForTest.put(a.getUUID(), aNether);           // A walks through a portal
                aNether.moveTo(0.5, 64, 0.5);
                ph = 1;
            }
            case 1 -> {
                final ItemStack back = find(aNether, c1);
                if (back.isEmpty()) {
                    if (n() > 60) throw new IllegalStateException("the spear never followed A into the Nether");
                    return false;
                }
                check("4 recall: A in the Nether - within 20 ticks it is straight in his inventory there, the copy lies nowhere",
                        n() <= 22 && lying.isRemoved() && back == held && !c1.lying() && find(a, c1).isEmpty(),
                        "after " + n() + " ticks, same stack " + (back == held) + ", copy lying " + c1.lying());
                // back from the Nether
                held = take(aNether, back);
                TitanSpears.playersForTest.put(a.getUUID(), a);
                a.getInventory().setItem(0, held);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 5. unloaded while away ---------------------------------------------------------------------------------

    private boolean unloaded(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                a.moveTo(P.x + 10, P.y, P.z, 0F, 0F);                          // near, but out of reach
                lying = TitanSpears.layDown(level, P, take(a, held), 0);
                ph = 1;
            }
            case 1 -> {
                if (n() < 5) return false;
                // the chunk unloads (saved, then the entity leaves) and A walks away
                saved = lying.saveWithoutId(new CompoundTag());
                SpearGuard.WARN_LOG.clear();
                lying.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                a.moveTo(P.x + 60, P.y, P.z, 0F, 0F);
                check("5 unloaded: the entity left with its chunk: the copy still lies there, DELIVERED, not lost",
                        c1.lying() && c1.state() == TitanSpearLedger.State.DELIVERED && SpearGuard.WARN_LOG.isEmpty(),
                        "copy lying " + c1.lying() + ", " + c1.state() + ", warnings " + SpearGuard.WARN_LOG.size());
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                final ItemStack back = find(a, c1);
                if (back.isEmpty()) {
                    if (tick - mark > 120) throw new IllegalStateException("the unloaded spear never came home");
                    return false;
                }
                final List<String> lines = chat("sent home from an unloaded chunk");
                check("5 unloaded: the ledger tick sends it home from the snapshot within 80 ticks - Sharpness III and Void Dash kept, a new stack, the copy lies nowhere",
                        tick - mark <= 80 && back != held && EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) == 3
                                && back.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0) == 1 && !c1.lying()
                                && c1.state() == TitanSpearLedger.State.DELIVERED && lines.contains("chat.wakingworld.titan_spear.returned"),
                        "after " + (tick - mark) + " ticks, sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) + ", ability "
                                + back.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0) + ", copy lying " + c1.lying() + ", " + c1.state() + ", chat " + lines);
                held = back;
                // the chunk comes back with the old entity in it
                reloaded = WakingWorld.TITAN_SPEAR.get().create(level);
                reloaded.load(saved);
                level.addFreshEntity(reloaded);
                mark = tick;
                ph = 3;
            }
            case 3 -> {
                if (tick - mark < 3) return false;
                final boolean quiet = SpearGuard.WARN_LOG.stream().noneMatch(w -> w.contains("is lost"));
                check("5 unloaded: the saved entity, loaded again, finds its token stale and goes without a trace: the copy is not lost, one stack",
                        reloaded.isRemoved() && reloaded.getStack().isEmpty() && c1.state() == TitanSpearLedger.State.DELIVERED && quiet && countCopy(level) == 1,
                        "removed " + reloaded.isRemoved() + ", " + c1.state() + ", warnings " + SpearGuard.WARN_LOG.size() + ", stacks of the copy " + countCopy(level));
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 5b, 5c. a throw whose chunk unloads -------------------------------------------------------------------

    /** A chunk of its own 168 blocks east, forced only while these steps need it, and the block the spear strikes, high over the terrain. */
    private static final BlockPos FAR = new BlockPos(SX + 168, 200, SZ + 8);
    private static final int FAR_CX = FAR.getX() >> 4, FAR_CZ = FAR.getZ() >> 4;
    private static final AABB FAR_BOX = new AABB(FAR).inflate(12);

    /** Phases 0-2 of both steps: the far chunk loaded, the block put, a throw of A's spear onto it, in its rift, then the chunk let go. */
    private boolean throwFar(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                level.setChunkForced(FAR_CX, FAR_CZ, true);
                ph = 1;
            }
            case 1 -> {
                if (!level.isPositionEntityTicking(FAR)) {
                    if (n() > 400) throw new IllegalStateException("the far chunk never loaded");
                    return false;
                }
                level.setBlock(FAR, Blocks.STONE.defaultBlockState(), 3);
                thrownStack = take(a, held);
                inFlight = new ThrownTitanSpear(level, a, thrownStack, -1);
                inFlight.moveTo(FAR.getX() + 0.5, FAR.getY() + 3.5, FAR.getZ() + 0.5, 0F, 90F);
                inFlight.setDeltaMovement(0, -ThrownTitanSpear.SPEED, 0);
                level.addFreshEntity(inFlight);
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (inFlight.state() != ThrownTitanSpear.State.RIFT) {
                    if (tick - mark > 40) throw new IllegalStateException("the throw never struck: " + inFlight.state());
                    return false;
                }
                tokenThen = c1.token();
                SpearGuard.WARN_LOG.clear();
                level.setChunkForced(FAR_CX, FAR_CZ, false);                  // nothing else holds it: the server unloads it, saving the spear
                mark = tick;
                ph = 3;
            }
            default -> {
                return true;
            }
        }
        return false;
    }

    private boolean thrownUnloaded(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        if (ph < 3) {
            if (ph == 0) a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);       // 168 blocks away, and stays there
            throwFar(level);
            return false;
        }
        switch (ph) {
            case 3 -> {
                if (!c1.lying()) {
                    if (tick - mark > 60) throw new IllegalStateException("the throw left with its chunk but the copy was never parked");
                    return false;
                }
                check("5b thrown and unloaded: the spear in its rift left with its chunk - the copy lies where it stopped, DELIVERED, its token kept, nothing lost",
                        c1.state() == TitanSpearLedger.State.DELIVERED && c1.lyingPos().distSqr(FAR) <= 25 && c1.token() == tokenThen
                                && SpearGuard.WARN_LOG.stream().noneMatch(w -> w.contains("is lost")),
                        "lies at " + c1.lyingPos() + ", " + c1.state() + ", token kept " + (c1.token() == tokenThen) + ", warnings " + SpearGuard.WARN_LOG);
                mark = tick;
                ph = 4;
            }
            case 4 -> {
                final ItemStack back = find(a, c1);
                if (back.isEmpty()) {
                    if (tick - mark > 200) throw new IllegalStateException("the parked throw never came home");
                    return false;
                }
                final List<String> lines = chat("a throw sent home from an unloaded chunk");
                check("5b thrown and unloaded: the ledger tick sends it home to A, far away - a new stack with a new token, Sharpness III kept, the copy lies nowhere",
                        back != thrownStack && current(back) && c1.token() != tokenThen && !c1.lying() && c1.state() == TitanSpearLedger.State.DELIVERED
                                && EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) == 3 && lines.contains("chat.wakingworld.titan_spear.returned"),
                        "after " + (tick - mark) + " ticks, token new " + (c1.token() != tokenThen) + ", copy lying " + c1.lying() + ", sharpness "
                                + EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) + ", chat " + lines);
                held = back;
                level.setChunkForced(FAR_CX, FAR_CZ, true);                   // the chunk comes back, with the saved spear in it
                mark = tick;
                ph = 5;
            }
            case 5 -> {
                final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, FAR_BOX, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get()));
                if (items.isEmpty()) {
                    if (tick - mark > 300) throw new IllegalStateException("the saved throw never came back as a hollow item");
                    return false;
                }
                final ItemStack hollow = items.get(0).getItem();
                final List<ThrownTitanSpear> spears = level.getEntitiesOfClass(ThrownTitanSpear.class, FAR_BOX, t -> !t.isRemoved());
                final boolean quiet = SpearGuard.WARN_LOG.stream().noneMatch(w -> w.contains("is lost"));
                check("5b thrown and unloaded: the saved spear, loaded again, finds its token stale and turns into a hollow item - no second working copy, nothing lost",
                        items.size() == 1 && isCopy(hollow, c1) && !current(hollow) && TitanSpears.bound(hollow, server) == null && spears.isEmpty()
                                && find(a, c1) == held && current(held) && c1.state() == TitanSpearLedger.State.DELIVERED && quiet,
                        "items " + items.size() + ", bound " + (TitanSpears.bound(hollow, server) != null) + ", spears there " + spears.size() + ", A holds the copy "
                                + (find(a, c1) == held) + ", " + c1.state() + ", warnings " + SpearGuard.WARN_LOG);
                for (ItemEntity i : items) i.discard();
                level.setBlock(FAR, Blocks.AIR.defaultBlockState(), 3);
                level.setChunkForced(FAR_CX, FAR_CZ, false);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean thrownBack(final ServerLevel level) {
        if (ph < 3) {
            if (ph == 0) a.moveTo(FAR.getX() + 10.5, FAR.getY() + 1, FAR.getZ() + 0.5, 90F, 0F); // 10 blocks off: near, no remint
            throwFar(level);
            return false;
        }
        switch (ph) {
            case 3 -> {
                // parked, then really gone with its chunk (removed as UNLOADED_TO_CHUNK and saved)
                if (!c1.lying() || !inFlight.isRemoved()) {
                    if (tick - mark > 200) throw new IllegalStateException("the throw never left with its chunk: lying " + c1.lying() + ", removed " + inFlight.isRemoved());
                    return false;
                }
                check("5c parked: with A 10 blocks off, the unloaded throw is a lying copy there, its token kept",
                        c1.lying() && c1.token() == tokenThen && inFlight.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK,
                        "copy lying " + c1.lying() + ", token kept " + (c1.token() == tokenThen) + ", removal " + inFlight.getRemovalReason());
                level.setChunkForced(FAR_CX, FAR_CZ, true);                   // back before any remint
                mark = tick;
                ph = 4;
            }
            case 4 -> {
                final List<ThrownTitanSpear> back = level.getEntitiesOfClass(ThrownTitanSpear.class, FAR_BOX, t -> !t.isRemoved() && isCopy(t.getStack(), c1));
                if (back.isEmpty()) {
                    if (tick - mark > 300) throw new IllegalStateException("the saved throw never came back");
                    return false;
                }
                resumed = back.get(0);
                mark = tick;
                ph = 5;
            }
            case 5 -> {
                if (tick - mark < 3) return false;
                check("5c back: the saved spear carries on in its rift with the current token, and has let go of the lying record; no remint, one stack",
                        !resumed.isRemoved() && resumed.state() == ThrownTitanSpear.State.RIFT && current(resumed.getStack()) && c1.token() == tokenThen && !c1.lying()
                                && find(a, c1).isEmpty() && level.getEntitiesOfClass(ItemEntity.class, FAR_BOX, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get())).isEmpty(),
                        "removed " + resumed.isRemoved() + ", state " + resumed.state() + ", current " + current(resumed.getStack()) + ", token kept " + (c1.token() == tokenThen)
                                + ", copy lying " + c1.lying());
                // end the throw early: the stack goes back into A's hand
                final ItemStack stack = resumed.getStack();
                resumed.setStack(ItemStack.EMPTY);
                resumed.discard();
                a.getInventory().add(stack);
                held = find(a, c1);
                level.setBlock(FAR, Blocks.AIR.defaultBlockState(), 3);
                level.setChunkForced(FAR_CX, FAR_CZ, false);
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 6. death --------------------------------------------------------------------------------------------

    private boolean death(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        a.getInventory().setItem(5, new ItemStack(Blocks.DIRT, 3));
        die(level, a);
        a.getInventory().dropAll();
        final List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, a.getBoundingBox().inflate(8));
        int spearDrops = 0;
        for (ItemEntity ie : drops) if (ie.getItem().is(WakingItems.TITAN_SPEAR.get())) spearDrops++;
        check("6 death: without keepInventory nothing of the spear drops (the dirt does), no lying spear; the copy waits PENDING RETURN",
                spearDrops == 0 && drops.size() >= 1 && lyingOf(level, c1).isEmpty() && c1.state() == TitanSpearLedger.State.PENDING
                        && c1.pendingKind() == TitanSpearLedger.PendingKind.RETURN && find(a, c1).isEmpty(),
                "item drops " + drops.size() + ", spear drops " + spearDrops + ", lying " + lyingOf(level, c1).size() + ", " + c1.state() + " " + c1.pendingKind());
        for (ItemEntity ie : drops) ie.discard();
        a.setHealth(a.getMaxHealth());                                      // the respawn
        chat("before the return");
        final int given = TitanSpears.deliver(server, a);
        final List<String> lines = chat("return after death");
        final ItemStack back = find(a, c1);
        check("6 death: after the respawn the delivery gives it back as a return (no claim ceremony), Sharpness III kept",
                given == 1 && !back.isEmpty() && c1.state() == TitanSpearLedger.State.DELIVERED && EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) == 3
                        && lines.contains("chat.wakingworld.titan_spear.returned"),
                "given " + given + ", " + c1.state() + ", sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) + ", chat " + lines);
        held = back;
        return true;
    }

    /** A death as the game posts it: health 0, then the death event (the listeners run at their priorities). */
    private static void die(final ServerLevel level, final FakePlayer p) {
        p.setHealth(0F);
        NeoForge.EVENT_BUS.post(new LivingDeathEvent(p, level.damageSources().generic()));
    }

    // ---- 9. an enchantment just given --------------------------------------------------------------------------

    private boolean freshEnchantment(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                held.enchant(knockback, 2);
                mark = tick;
                ph = 1;
            }
            case 1 -> {
                if (tick - mark < 5) return false;
                die(level, a);
                a.setHealth(a.getMaxHealth());
                TitanSpears.deliver(server, a);
                chat("return with the new enchantment");
                final ItemStack back = find(a, c1);
                check("9 fresh enchantment: Knockback II given 5 ticks before a death is in the stack that comes back",
                        !back.isEmpty() && EnchantmentHelper.getItemEnchantmentLevel(knockback, back) == 2 && EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) == 3,
                        "knockback " + EnchantmentHelper.getItemEnchantmentLevel(knockback, back) + ", sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, back));
                held = back;
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 7. wrong hands --------------------------------------------------------------------------------------

    private boolean wrongHands(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        // B gets it somehow (a theft, PvP loot): its next tick in B's inventory sends it to A; it was renamed just before
        held.set(DataComponents.CUSTOM_NAME, Component.literal("Bound Test"));
        b.getInventory().setItem(2, take(a, held));
        chat("before wrong hands");
        item.inventoryTick(held, level, b, 2, false);
        final List<String> lines = chat("wrong hands");
        final ItemStack back = find(a, c1);
        check("7 wrong hands: in B's inventory it leaves B (with the bound_elsewhere line) and is in A's inventory, the same stack, A still the holder",
                b.getInventory().getItem(2).isEmpty() && back == held && c1.holder().equals(a.getUUID()) && c1.state() == TitanSpearLedger.State.DELIVERED
                        && lines.contains("chat.wakingworld.titan_spear.bound_elsewhere") && countCopy(level) == 1,
                "B's slot empty " + b.getInventory().getItem(2).isEmpty() + ", A holds the same stack " + (back == held) + ", chat " + lines);
        final CompoundTag snap = c1.snapshot();
        check("7 wrong hands: the rotation on the way back took the snapshot (plan 2 section 7), so the name given just before is in the ledger",
                snap != null && snap.equals(TitanSpears.snapshotOf(back, level.registryAccess())) && "Bound Test".equals(back.getHoverName().getString()),
                "snapshot " + snap);
        // the holder is not here: home by remint, PENDING RETURN until he is
        TitanSpears.playersForTest.remove(a.getUUID());
        b.getInventory().setItem(2, take(a, held));
        item.inventoryTick(held, level, b, 2, false);
        chat("wrong hands, holder away");
        final boolean pending = c1.state() == TitanSpearLedger.State.PENDING && c1.pendingKind() == TitanSpearLedger.PendingKind.RETURN;
        check("7 wrong hands: with A away it leaves B and waits PENDING RETURN for A",
                b.getInventory().getItem(2).isEmpty() && pending && find(a, c1).isEmpty() && countCopy(level) == 0,
                "B's slot empty " + b.getInventory().getItem(2).isEmpty() + ", " + c1.state() + " " + c1.pendingKind() + ", stacks of the copy " + countCopy(level));
        TitanSpears.playersForTest.put(a.getUUID(), a);
        final int given = TitanSpears.deliver(server, a);
        chat("back to A");
        held = find(a, c1);
        check("7 wrong hands: A back, the delivery gives it to A", given == 1 && !held.isEmpty() && c1.state() == TitanSpearLedger.State.DELIVERED,
                "given " + given + ", " + c1.state());
        return true;
    }

    // ---- 8. the ledger tick -----------------------------------------------------------------------------------

    private boolean ledgerTick(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                a.moveTo(P.x + 60, P.y, P.z, 0F, 0F);
                lying = TitanSpears.layDown(level, P, take(a, held), 0);
                ph = 1;
            }
            case 1 -> {
                if (n() < 3) return false;
                // the entity stopped ticking long ago, as far as the ledger can tell
                SpearGuard.WARN_LOG.clear();
                SpearBinding.setLastTickForTest(c1.key(), server.getTickCount() - 100);
                final int sent = SpearBinding.ledgerTick(server);
                chat("ledger tick");
                final ItemStack back = find(a, c1);
                check("8 ledger tick: a lying spear unseen for 100 ticks with its holder 60 blocks off is sent home in that pass - A holds a fresh stack, the copy lies nowhere",
                        sent == 1 && !back.isEmpty() && back != lying.getStack() && !c1.lying() && c1.state() == TitanSpearLedger.State.DELIVERED
                                && EnchantmentHelper.getItemEnchantmentLevel(sharpness, back) == 3,
                        "sent " + sent + ", A holds it " + !back.isEmpty() + ", copy lying " + c1.lying() + ", " + c1.state());
                held = back;
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (tick - mark < 2) return false;
                final boolean quiet = SpearGuard.WARN_LOG.stream().noneMatch(w -> w.contains("is lost"));
                check("8 ledger tick: the old entity, its token stale now, is gone by the next tick without a trace; not lost, one stack",
                        lying.isRemoved() && c1.state() == TitanSpearLedger.State.DELIVERED && quiet && countCopy(level) == 1,
                        "removed " + lying.isRemoved() + ", " + c1.state() + ", warnings " + SpearGuard.WARN_LOG.size() + ", stacks of the copy " + countCopy(level));
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 10. the ender chest and keepInventory ---------------------------------------------------------------------

    private boolean enderChest(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                a.getEnderChestInventory().setItem(0, take(a, held));
                a.moveTo(P.x + 100, P.y, P.z, 0F, 0F);
                tokenThen = c1.token();
                mark = tick;
                ph = 1;
            }
            case 1 -> {
                if (tick - mark < 140) return false;
                final ItemStack inChest = a.getEnderChestInventory().getItem(0);
                final SpearMark m = inChest.get(WakingComponents.TITAN_SPEAR_MARK.get());
                check("10 ender chest: 140 ticks in A's ender chest with A far away - left alone: the same stack, the same token, DELIVERED, lying nowhere",
                        inChest == held && m != null && m.token() == tokenThen && c1.token() == tokenThen && c1.state() == TitanSpearLedger.State.DELIVERED && !c1.lying(),
                        "same stack " + (inChest == held) + ", token kept " + (c1.token() == tokenThen) + ", " + c1.state() + ", copy lying " + c1.lying());
                a.getEnderChestInventory().setItem(0, ItemStack.EMPTY);
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                a.getInventory().setItem(4, held);
                level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true, server);
                die(level, a);
                check("10 keepInventory: a death with keepInventory on leaves the spear in its slot, DELIVERED",
                        a.getInventory().getItem(4) == held && c1.state() == TitanSpearLedger.State.DELIVERED && c1.token() == tokenThen,
                        "in the slot " + (a.getInventory().getItem(4) == held) + ", " + c1.state());
                a.setHealth(a.getMaxHealth());
                level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(false, server);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 11. explosion, piston, attack -------------------------------------------------------------------------

    private boolean unmoved(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                a.moveTo(SX + 8.5, FLOOR + 1, SZ + 0.5, -90F, 0F);              // 12 blocks off
                lying = TitanSpears.layDown(level, new Vec3(SX + 20.5, FLOOR + 1, SZ + 0.5), take(a, held), 0);
                ph = 1;
            }
            case 1 -> {
                if (n() < 10) return false;
                at = lying.position();
                level.explode(null, at.x + 1.5, at.y, at.z, 4.0F, Level.ExplosionInteraction.NONE);
                knock = lying.getDeltaMovement().length();                     // a push it kept would throw it once it is no longer settled
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (tick - mark < 5) return false;
                check("11 explosion: a power-4 blast 1.5 blocks away does not move it, push it or hurt it",
                        !lying.isRemoved() && lying.position().distanceTo(at) < 0.01 && knock == 0 && c1.lying(),
                        "moved " + round(lying.position().distanceTo(at)) + ", push " + round(knock));
                // a real piston, facing the spear's block, powered by a redstone block
                final BlockPos spearBlock = lying.blockPosition();
                pistonPos = spearBlock.west();
                redstonePos = pistonPos.west();
                level.setBlock(pistonPos, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST), 3);
                level.setBlock(redstonePos, Blocks.REDSTONE_BLOCK.defaultBlockState(), 3);
                mark = tick;
                ph = 3;
            }
            case 3 -> {
                if (tick - mark < 10) return false;
                final boolean extended = level.getBlockState(pistonPos).getValue(PistonBaseBlock.EXTENDED);
                check("11 piston: a piston that pushes into its block does not move it",
                        extended && !lying.isRemoved() && lying.position().distanceTo(at) < 0.01 && c1.lying(),
                        "piston extended " + extended + ", head in the spear's block " + level.getBlockState(pistonPos.east()).is(Blocks.PISTON_HEAD)
                                + ", moved " + round(lying.position().distanceTo(at)));
                // B hits it
                b.moveTo(at.x - 1.5, at.y, at.z + 1, -90F, 0F);
                b.attack(lying);
                final boolean skipped = lying.skipAttackInteraction(b);
                final boolean hurt = lying.hurt(level.damageSources().playerAttack(b), 10F);
                check("11 attack: B's attack changes nothing - it stays, unhurt, where it was, the copy still lying there for A",
                        skipped && !lying.isRemoved() && lying.position().distanceTo(at) < 0.01 && find(b, c1).isEmpty() && c1.lying()
                                && c1.holder().equals(a.getUUID()),
                        "skipped " + skipped + ", hurt " + hurt + ", removed " + lying.isRemoved() + ", moved " + round(lying.position().distanceTo(at)));
                level.setBlock(redstonePos, Blocks.AIR.defaultBlockState(), 3);
                mark = tick;
                ph = 4;
            }
            case 4 -> {
                if (tick - mark < 5) return false;
                level.setBlock(pistonPos, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(pistonPos.east(), Blocks.AIR.defaultBlockState(), 3);
                lying.interact(a, InteractionHand.MAIN_HAND);
                held = find(a, c1);
                if (held.isEmpty()) throw new IllegalStateException("A could not take the spear back after the piston");
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 12. tags ----------------------------------------------------------------------------------------------

    private boolean tags(final ServerLevel level) {
        final EntityType<ThrownTitanSpear> type = WakingWorld.TITAN_SPEAR.get();
        final List<String> missing = new ArrayList<>();
        for (String id : new String[]{"c:capturing_not_supported", "c:teleporting_not_supported", "ars_nouveau:bubble_blacklist", "ars_nouveau:rewind_blacklist"}) {
            if (!type.is(TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.parse(id)))) missing.add(id);
        }
        check("12 tags: the spear entity is in c:capturing_not_supported, c:teleporting_not_supported and Ars Nouveau's bubble and rewind blacklists",
                missing.isEmpty(), "missing " + missing);
        return true;
    }

    // ---- 13. full inventory --------------------------------------------------------------------------------------

    private boolean fullInventory(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                final Vec3 p13 = new Vec3(SX + 10.5, FLOOR + 1, SZ - 5.5);
                lying = TitanSpears.layDown(level, p13, take(a, held), 0);
                for (int i = 0; i < a.getInventory().items.size(); i++) a.getInventory().items.set(i, new ItemStack(Blocks.DIRT));
                a.moveTo(p13.x, p13.y, p13.z, 0F, 0F);
                mark = tick;
                ph = 1;
            }
            case 1 -> {
                a.moveTo(lying.getX(), lying.getY(), lying.getZ());
                if (lyingOf(level, c1).size() != 1) {
                    check("13 full inventory: exactly one lying spear of the copy all along", false, "lying spears " + lyingOf(level, c1).size() + " after " + (tick - mark));
                    return true;
                }
                if (tick - mark < 60) return false;
                check("13 full inventory: A standing on it with no free slot for 60 ticks - it stays, one entity, nothing in A's inventory, no item",
                        !lying.isRemoved() && find(a, c1).isEmpty() && countCopy(level) == 1 && spearItems(level) == 0 && c1.lying(),
                        "removed " + lying.isRemoved() + ", stacks of the copy " + countCopy(level) + ", spear items " + spearItems(level));
                a.getInventory().items.set(20, ItemStack.EMPTY);
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (tick - mark < 2) return false;
                check("13 full inventory: once a slot is free he takes it", lying.isRemoved() && a.getInventory().items.get(20) == held && !c1.lying(),
                        "removed " + lying.isRemoved() + ", in the free slot " + (a.getInventory().items.get(20) == held));
                for (int i = 0; i < a.getInventory().items.size(); i++) if (a.getInventory().items.get(i).is(Blocks.DIRT.asItem())) a.getInventory().items.set(i, ItemStack.EMPTY);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 14. automation ------------------------------------------------------------------------------------------

    /** The chest menu's slot that holds this very stack in A's inventory. */
    private int menuSlotOf(final ChestMenu menu, final ItemStack stack) {
        for (Slot slot : menu.slots) if (slot.container == a.getInventory() && slot.getItem() == stack) return slot.index;
        throw new IllegalStateException("the stack is not in A's part of the menu");
    }

    /** The chest's slot that holds the copy, or -1. */
    private int spearSlot(final net.minecraft.world.Container chest) {
        for (int i = 0; i < chest.getContainerSize(); i++) if (isCopy(chest.getItem(i), c1)) return i;
        return -1;
    }

    private int countDirt(final net.minecraft.world.Container c) {
        int n = 0;
        for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).is(Blocks.DIRT.asItem())) n += c.getItem(i).getCount();
        return n;
    }

    private boolean automation(final ServerLevel level) {
        switch (ph) {
            case 0 -> {
                // a chest over a hopper; a second chest over a hopper minecart; A puts the spear into the first by hand, with dirt beside it
                a.moveTo(SX - 4.5, FLOOR + 1, SZ + 8.5, 0F, 0F);
                chestPos = new BlockPos(SX - 6, FLOOR + 2, SZ + 6);
                hopperPos = chestPos.below();
                cartChestPos = new BlockPos(SX - 6, FLOOR + 2, SZ + 10);
                level.setBlock(hopperPos, Blocks.HOPPER.defaultBlockState(), 3);
                level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
                level.setBlock(cartChestPos, Blocks.CHEST.defaultBlockState(), 3);
                cart = EntityType.HOPPER_MINECART.create(level);
                cart.moveTo(cartChestPos.getX() + 0.5, FLOOR + 1, cartChestPos.getZ() + 0.5, 0F, 0F);
                level.addFreshEntity(cart);
                final ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestPos);
                final ChestMenu menu = ChestMenu.threeRows(1, a.getInventory(), chest);
                menu.quickMoveStack(a, menuSlotOf(menu, held));
                menu.removed(a);
                final int slot = spearSlot(chest);
                check("14 by hand: A's shift-click in the chest menu puts the spear into the chest, the copy's current stack",
                        slot >= 0 && current(chest.getItem(slot)) && find(a, c1).isEmpty(), "chest slot " + slot + ", A still holds it " + !find(a, c1).isEmpty());
                chest.setItem(slot == 0 ? 1 : 0, new ItemStack(Blocks.DIRT, 2));
                // a pipe: the chest's item handler from below gives nothing of the spear, not even simulated; the dirt it would give
                final IItemHandler pipe = Capabilities.ItemHandler.BLOCK.getCapability(level, chestPos, null, null, Direction.DOWN);
                final boolean pipeOk = pipe != null && pipe.extractItem(slot, 1, true).isEmpty() && pipe.extractItem(slot, 1, false).isEmpty()
                        && isCopy(pipe.getStackInSlot(slot), c1) && pipe.extractItem(slot == 0 ? 1 : 0, 1, true).is(Blocks.DIRT.asItem()) && spearSlot(chest) == slot;
                check("14 a pipe: the chest's item handler from below extracts nothing from the spear's slot (simulated or not) and would give the dirt",
                        pipeOk, "handler " + (pipe == null ? "none" : pipe.getClass().getSimpleName()) + ", spear still in slot " + spearSlot(chest));
                // a menu a mod builds on that handler (SlotItemHandler, a player's own clicks) writes slots directly: the move goes through
                // whole - the spear is in its new slot, once, the current stack - never refused (lost off the cursor) nor left behind (doubled)
                final int to = 5;
                final boolean modifiable = pipe instanceof IItemHandlerModifiable;
                if (modifiable) {
                    final IItemHandlerModifiable slots = (IItemHandlerModifiable) pipe;
                    final ItemStack moving = slots.getStackInSlot(slot);
                    slots.setStackInSlot(to, moving);
                    slots.setStackInSlot(slot, ItemStack.EMPTY);
                }
                int copies = 0;
                for (int i = 0; i < chest.getContainerSize(); i++) if (isCopy(chest.getItem(i), c1)) copies++;
                check("14 a menu on the handler: its direct slot writes move the spear within the chest whole - one stack, the current one, in its new slot",
                        modifiable && copies == 1 && spearSlot(chest) == to && current(chest.getItem(to)) && countDirt(chest) == 2,
                        "modifiable " + modifiable + ", copies " + copies + ", slot " + spearSlot(chest) + ", dirt " + countDirt(chest));
                mark = tick;
                ph = 1;
            }
            case 1 -> {
                if (tick - mark < 60) return false;
                final ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(chestPos);
                final HopperBlockEntity hopper = (HopperBlockEntity) level.getBlockEntity(hopperPos);
                check("14 hopper: 60 ticks under the chest - it took the dirt and not the spear",
                        spearSlot(chest) >= 0 && countDirt(chest) == 0 && countDirt(hopper) == 2 && spearSlot(hopper) < 0,
                        "spear in the chest " + (spearSlot(chest) >= 0) + ", dirt left " + countDirt(chest) + ", dirt in the hopper " + countDirt(hopper)
                                + ", spear in the hopper " + (spearSlot(hopper) >= 0));
                if (spearSlot(chest) < 0) throw new IllegalStateException("the spear left the chest through the hopper");
                // by hand out of the first chest, by hand into the second
                ChestMenu menu = ChestMenu.threeRows(1, a.getInventory(), chest);
                menu.quickMoveStack(a, spearSlot(chest));
                menu.removed(a);
                held = find(a, c1);
                final ChestBlockEntity second = (ChestBlockEntity) level.getBlockEntity(cartChestPos);
                menu = ChestMenu.threeRows(2, a.getInventory(), second);
                menu.quickMoveStack(a, menuSlotOf(menu, held));
                menu.removed(a);
                final int slot = spearSlot(second);
                second.setItem(slot == 0 ? 1 : 0, new ItemStack(Blocks.DIRT, 2));
                check("14 by hand: out of the first chest and into the second, still the current stack",
                        slot >= 0 && current(second.getItem(slot)) && find(a, c1).isEmpty() && spearSlot(chest) < 0, "second chest slot " + slot);
                // another mod's provider asks for the second chest's handler while the first chest's is being looked up
                nestTo = cartChestPos;
                nestAsked = false;
                nested = null;
                nestFrom = chestPos;
                final IItemHandler outer = Capabilities.ItemHandler.BLOCK.getCapability(level, chestPos, null, null, Direction.DOWN);
                nestFrom = null;
                final IItemHandler inner = nested;
                check("14 a nested query: a handler another mod's provider asks for on the way (the second chest's, while the first chest's is looked up) is guarded too - it gives nothing of the spear",
                        nestAsked && outer != null && inner != null && inner.extractItem(slot, 1, true).isEmpty() && isCopy(inner.getStackInSlot(slot), c1)
                                && spearSlot(second) == slot,
                        "asked " + nestAsked + ", handler " + (inner == null ? "none" : inner.getClass().getSimpleName()) + ", it would give "
                                + (inner == null ? "-" : inner.extractItem(slot, 1, true)));
                nested = null;
                mark = tick;
                ph = 2;
            }
            case 2 -> {
                if (tick - mark < 60) return false;
                final ChestBlockEntity second = (ChestBlockEntity) level.getBlockEntity(cartChestPos);
                check("14 hopper minecart: 60 ticks under the second chest - it took the dirt and not the spear",
                        spearSlot(second) >= 0 && countDirt(second) == 0 && countDirt(cart) == 2 && spearSlot(cart) < 0,
                        "spear in the chest " + (spearSlot(second) >= 0) + ", dirt left " + countDirt(second) + ", dirt in the cart " + countDirt(cart)
                                + ", spear in the cart " + (spearSlot(cart) >= 0));
                if (spearSlot(second) < 0) throw new IllegalStateException("the spear left the second chest through the hopper minecart");
                final ChestMenu menu = ChestMenu.threeRows(1, a.getInventory(), second);
                menu.quickMoveStack(a, spearSlot(second));
                menu.removed(a);
                held = find(a, c1);
                // a chest minecart: what a pipe or a hopper sees of it, through either of its item handlers
                final MinecartChest chestCart = EntityType.CHEST_MINECART.create(level);
                chestCart.moveTo(SX - 8.5, FLOOR + 1, SZ + 8.5, 0F, 0F);
                level.addFreshEntity(chestCart);
                chestCart.setItem(0, take(a, held));
                chestCart.setItem(1, new ItemStack(Blocks.DIRT, 2));
                final IItemHandler auto = Capabilities.ItemHandler.ENTITY_AUTOMATION.getCapability(chestCart, Direction.DOWN);
                final IItemHandler whole = Capabilities.ItemHandler.ENTITY.getCapability(chestCart, null);
                final boolean cartOk = auto != null && whole != null && auto.extractItem(0, 1, false).isEmpty() && whole.extractItem(0, 1, false).isEmpty()
                        && auto.extractItem(1, 1, true).is(Blocks.DIRT.asItem()) && isCopy(chestCart.getItem(0), c1);
                a.getInventory().add(chestCart.removeItemNoUpdate(0));               // by hand
                held = find(a, c1);
                check("14 chest minecart: neither of its item handlers gives the spear (the dirt they would); out by hand, still the current stack",
                        cartOk && current(held), "handlers " + (auto != null) + "/" + (whole != null) + ", A holds the copy " + current(held));
                chestCart.clearContent();
                chestCart.discard();
                for (BlockPos p : List.of(chestPos, cartChestPos, hopperPos)) {
                    if (level.getBlockEntity(p) instanceof net.minecraft.world.Container c) c.clearContent();
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                }
                cart.clearContent();
                cart.discard();
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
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

    /** The goal selectors are protected in Mob: by reflection. Then no goal moves the mob, but its AI is on. */
    private static void clearGoals(final Mob mob) throws ReflectiveOperationException {
        ((net.minecraft.world.entity.ai.goal.GoalSelector) GOALS.get(mob)).removeAllGoals(g -> true);
        ((net.minecraft.world.entity.ai.goal.GoalSelector) TARGETS.get(mob)).removeAllGoals(g -> true);
    }

    /** The lying spears of copy 1 anywhere in the site. */
    private List<ThrownTitanSpear> lyingOf(final ServerLevel level, final TitanSpearLedger.Copy copy) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, BIG,
                t -> t.state() == ThrownTitanSpear.State.LYING && !t.isRemoved() && isCopy(t.getStack(), copy));
    }

    private static int spearItems(final ServerLevel level) {
        return level.getEntitiesOfClass(ItemEntity.class, BIG, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get())).size();
    }

    /** Every stack of copy 1 with its current token: in a spear entity, an item, an inventory or the ender chest. */
    private int countCopy(final ServerLevel level) {
        int count = 0;
        for (ThrownTitanSpear t : level.getEntitiesOfClass(ThrownTitanSpear.class, BIG)) if (!t.isRemoved() && current(t.getStack())) count++;
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, BIG)) if (current(i.getItem())) count++;
        for (FakePlayer p : List.of(a, b, aNether)) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (current(p.getInventory().getItem(i))) count++;
            for (int i = 0; i < p.getEnderChestInventory().getContainerSize(); i++) if (current(p.getEnderChestInventory().getItem(i))) count++;
        }
        return count;
    }

    private boolean current(final ItemStack stack) {
        final SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return isCopy(stack, c1) && m.token() == c1.token();
    }

    private static boolean isCopy(final ItemStack stack, final TitanSpearLedger.Copy copy) {
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return false;
        final SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return m != null && m.limited() == copy.limited() && m.n() == copy.n();
    }

    /** The stack of a copy in a player's inventory (main, armour, offhand), or EMPTY. */
    private static ItemStack find(final FakePlayer p, final TitanSpearLedger.Copy copy) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            final ItemStack s = p.getInventory().getItem(i);
            if (isCopy(s, copy)) return s;
        }
        return ItemStack.EMPTY;
    }

    /** Takes this very stack out of a player's inventory and returns it. */
    private static ItemStack take(final FakePlayer p, final ItemStack stack) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (p.getInventory().getItem(i) == stack) {
                p.getInventory().setItem(i, ItemStack.EMPTY);
                return stack;
            }
        }
        throw new IllegalStateException("the stack is not in " + p.getScoreboardName() + "'s inventory");
    }

    /** Moves this very stack to a slot. */
    private static void moveTo(final FakePlayer p, final ItemStack stack, final int slot) {
        take(p, stack);
        p.getInventory().setItem(slot, stack);
    }

    /** Logs and returns the chat lines sent since the last call. */
    private static List<String> chat(final String when) {
        final List<String> out = new ArrayList<>();
        while (!TitanSpears.CHAT_LOG.isEmpty()) out.add(TitanSpears.CHAT_LOG.pollFirst());
        for (String k : out) LOG.info(TAG + "CHAT {} ({})", k, when);
        return out;
    }

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    /** Puts back what the probe changed: the game rules, the difficulty and the test seam. */
    private void restore(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(daylight, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(mobSpawning, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(fireTick, server);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(keepInventory, server);
        if (difficulty != null) server.setDifficulty(difficulty, true);
        TitanSpears.playersForTest.clear();
    }

    private void finish(final ServerLevel level) {
        restore(level);
        LOG.info(TAG + "RESULT spearbound: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
