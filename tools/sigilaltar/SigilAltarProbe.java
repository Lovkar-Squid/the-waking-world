package me.lovkar.wwsigilaltar;

import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.ritual.SigilAltars;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Sigil Altar block, chunk W10a (docs/PLAN-SPEAR-SIGILS.md section 5.1 and 8), on the dedicated rig - so the scope is
 * the limited one: the server's answers, not the client's (a client's SUCCESS, the recipe book and the look are the in-game check).
 * <ol>
 *   <li>storage: {@code saveWithoutMetadata} has no key after {@code showOccupant(uuid)}, the update tag has {@code Occupant}, an
 *       update tag and packet applied to a fresh block entity sets it and a vacant one clears it, a save-and-load round trip has none;</li>
 *   <li>the self-heal: an occupant with no session is cleared within 30 ticks, and is still there after 5;</li>
 *   <li>clicks: a non-sneaking click with a spear, with another item and with an empty main hand each returns a consuming result, in
 *       the block's own call and through the server's game mode, leaves the stack (its {@code readyAt}) as it was, starts no use, and
 *       is answered "idle"; a spear in the off-hand with an empty main hand is swallowed the same; a sneaking click is not;</li>
 *   <li>breaking: the loot table gives exactly one altar and nothing else, {@code destroyBlock} drops one item, the block needs an iron
 *       pickaxe (a fist and a stone pickaxe do not, an iron and a diamond one do), the removal hook is called;</li>
 *   <li>a hopper above and below moves nothing; it is not a Container and has no item capability; a piston cannot push it (and can push
 *       a stone block placed the same way); its state is in the Dragon- and Wither-immune tags; its render shape is MODEL; it
 *       faces the player who placed it; hardness, blast resistance and light; the recipe and its advancement are in the data pack.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwsigilaltar")
public class SigilAltarProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwsigilaltar");
    private static final String TAG = "[sigilaltar] ";
    /** Far from the spawn chunks; the altar floats at FLOOR + 4 so that a hopper fits under and over it. */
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
    private int failures;

    private FakePlayer a;
    private BlockPos pos;
    private int healStart = -1;
    private final UUID kneeler = UUID.nameUUIDFromBytes("wwsigilaltar:kneeler".getBytes(StandardCharsets.UTF_8));

    public SigilAltarProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("place", this::place);
        add("1 storage and the update tag", this::storage);
        add("2 the self-heal", this::selfHeal);
        add("3 clicks", this::clicks);
        add("4 breaking", this::breaking);
        add("5 hoppers", this::hoppers);
        add("6 pistons, tags, shape, placement, recipe", this::rest);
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
                check("step '" + names.get(stepIndex) + "' finishes", false, "abandoned after " + STEP_LIMIT + " ticks");
                done = true;
            }
            if (done) {
                stepIndex++;
                stepStart = tick;
                if (stepIndex >= steps.size()) finish(level);
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION in step '" + names.get(stepIndex) + "'", t);
            LOG.info(TAG + "RESULT sigilaltar: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    // ---- setup -------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 12; x <= SX + 12; x++) {
            for (int z = SZ - 6; z <= SZ + 6; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 10; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
        a = fake(level, "AltarA");
        a.setPos(SX + 0.5, FLOOR + 1, SZ + 3.5);
        pos = new BlockPos(SX, FLOOR + 4, SZ);
        return true;
    }

    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwsigilaltar:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    private BlockState altarState() {
        return WakingRitual.SIGIL_ALTAR.get().defaultBlockState().setValue(SigilAltarBlock.FACING, Direction.NORTH);
    }

    private boolean place(final ServerLevel level) {
        level.setBlock(pos, altarState(), 3);
        final BlockEntity be = level.getBlockEntity(pos);
        check("an altar placed has its block entity", be instanceof SigilAltarBlockEntity altar && altar.getOccupant() == null,
                be == null ? "none" : be.getClass().getSimpleName());
        return true;
    }

    /** NeoForge's extension methods of BlockEntity are not in the jar the probe compiles against; at run time they are there. */
    private static void invoke(final BlockEntity be, final String method, final Class<?>[] types, final Object... args) {
        try {
            BlockEntity.class.getMethod(method, types).invoke(be, args);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException(method, e);
        }
    }

    /** {@code level.getCapability(ItemHandler.BLOCK, pos, side)}: NeoForge's extension method, found by reflection like the others. */
    private static Object itemHandler(final ServerLevel level, final BlockPos at, final Direction side) {
        try {
            return Level.class.getMethod("getCapability", net.neoforged.neoforge.capabilities.BlockCapability.class, BlockPos.class, Object.class)
                    .invoke(level, Capabilities.ItemHandler.BLOCK, at, side);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("getCapability", e);
        }
    }

    private SigilAltarBlockEntity altar(final ServerLevel level) {
        return (SigilAltarBlockEntity) level.getBlockEntity(pos);
    }

    // ---- 1 storage ---------------------------------------------------------------------------------------

    private boolean storage(final ServerLevel level) {
        final HolderLookup.Provider regs = level.registryAccess();
        final SigilAltarBlockEntity be = altar(level);
        be.showOccupant(kneeler);
        final CompoundTag saved = be.saveWithoutMetadata(regs);
        check("saveWithoutMetadata has no key after showOccupant(uuid)", saved.getAllKeys().isEmpty(), "keys " + saved.getAllKeys());
        final CompoundTag full = be.saveWithFullMetadata(regs);
        check("saveWithFullMetadata carries no occupant either", !full.contains("Occupant") && !full.toString().contains(kneeler.toString()), full.getAllKeys().toString());
        final CompoundTag update = be.getUpdateTag(regs);
        check("the update tag has Occupant", update.hasUUID("Occupant") && update.getUUID("Occupant").equals(kneeler), update.getAllKeys().toString());
        final ClientboundBlockEntityDataPacket packet = (ClientboundBlockEntityDataPacket) be.getUpdatePacket();
        check("the update packet carries the same tag", packet != null && packet.getTag().hasUUID("Occupant"), String.valueOf(packet));
        // a client's side of it: a fresh block entity that is handed the tag, then a vacant packet
        final SigilAltarBlockEntity client = new SigilAltarBlockEntity(pos, altarState());
        invoke(client, "handleUpdateTag", new Class<?>[]{CompoundTag.class, HolderLookup.Provider.class}, update, regs);
        check("an update tag handed to a fresh block entity sets the occupant", kneeler.equals(client.getOccupant()), String.valueOf(client.getOccupant()));
        be.showOccupant(null);
        final ClientboundBlockEntityDataPacket vacant = (ClientboundBlockEntityDataPacket) be.getUpdatePacket();
        invoke(client, "onDataPacket", new Class<?>[]{net.minecraft.network.Connection.class, ClientboundBlockEntityDataPacket.class, HolderLookup.Provider.class}, null, vacant, regs);
        check("a vacant update packet is not empty and clears the occupant", !vacant.getTag().isEmpty() && !vacant.getTag().hasUUID("Occupant") && client.getOccupant() == null,
                vacant.getTag().getAllKeys().toString());
        // a save-and-load round trip: the occupant is gone
        be.showOccupant(kneeler);
        final SigilAltarBlockEntity loaded = new SigilAltarBlockEntity(pos, altarState());
        loaded.loadWithComponents(be.saveWithFullMetadata(regs), regs);
        check("a save-and-load round trip has no occupant", loaded.getOccupant() == null, String.valueOf(loaded.getOccupant()));
        check("the block entity is not a Container", !(be instanceof Container), be.getClass().getInterfaces().length + " interfaces");
        be.showOccupant(null);
        return true;
    }

    // ---- 2 the self-heal ---------------------------------------------------------------------------------

    private boolean selfHeal(final ServerLevel level) {
        final SigilAltarBlockEntity be = altar(level);
        if (healStart < 0) {
            be.showOccupant(kneeler);
            healStart = tick;
            return false;
        }
        final int age = tick - healStart;
        if (age == 5) check("an occupant is still shown after 5 ticks", kneeler.equals(be.getOccupant()), String.valueOf(be.getOccupant()));
        if (be.getOccupant() == null) {
            check("an occupant with no session is cleared within 30 ticks", age <= 30 && age >= 10, "cleared after " + age + " ticks");
            return true;
        }
        return false;
    }

    // ---- 3 clicks ----------------------------------------------------------------------------------------

    private BlockHitResult hit() {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
    }

    private static ItemStack spear() {
        final ItemStack stack = new ItemStack(WakingItems.TITAN_SPEAR.get());
        stack.set(WakingComponents.TITAN_SPEAR_READY.get(), new SpearReady(List.of(500L, 600L, 700L, 800L, 900L), 1234L));
        return stack;
    }

    private boolean clicks(final ServerLevel level) {
        final BlockState state = level.getBlockState(pos);
        a.setShiftKeyDown(false);
        final ItemStack[] stacks = {spear(), new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY};
        final String[] labels = {"a spear", "another item", "an empty main hand"};
        for (int i = 0; i < stacks.length; i++) {
            final ItemStack stack = stacks[i];
            final ItemStack before = stack.copy();
            SigilAltars.lastLineForTest = null;
            a.setItemInHand(InteractionHand.MAIN_HAND, stack);          // the sessions read the main hand, as the game's own click has the stack in it
            final ItemInteractionResult direct = state.useItemOn(stack, level, a, InteractionHand.MAIN_HAND, hit());
            check("a non-sneaking click with " + labels[i] + " is consumed (the block's own answer)", direct.consumesAction() && direct != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION, String.valueOf(direct));
            // a spear opens a session (W10): this one is unmarked, so on the dedicated rig it is hollow and the answer is its refusal; the click is still consumed
            final String want = i == 0 ? "chat.wakingworld.titan_spear.sigil.hollow" : "block.wakingworld.sigil_altar.idle";
            check("... and the altar answers " + (i == 0 ? "hollow (an unmarked spear)" : "idle"), want.equals(SigilAltars.lastLineForTest), String.valueOf(SigilAltars.lastLineForTest));
            check("... and leaves " + labels[i] + " as it was (readyAt and every component)", ItemStack.matches(before, stack) && !a.isUsingItem(),
                    "using " + a.isUsingItem() + ", ready " + stack.get(WakingComponents.TITAN_SPEAR_READY.get()));
            // the server's whole path: the game mode asks the block first and a consumed click never reaches the item's use
            a.setItemInHand(InteractionHand.MAIN_HAND, stack);
            final InteractionResult viaMode = a.gameMode.useItemOn(a, level, stack, InteractionHand.MAIN_HAND, hit());
            check("through the game mode: " + labels[i] + " is consumed and starts no use", viaMode.consumesAction() && !a.isUsingItem(), viaMode + " using " + a.isUsingItem());
            a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        // the spear in the off-hand, nothing in the main hand: the main hand is asked first and consumes the click
        final ItemStack off = spear();
        final ItemStack offBefore = off.copy();
        a.setItemInHand(InteractionHand.OFF_HAND, off);
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        final InteractionResult offResult = a.gameMode.useItemOn(a, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit());
        check("an off-hand spear with an empty main hand: the click is consumed, no use starts, the spear is as it was",
                offResult.consumesAction() && !a.isUsingItem() && ItemStack.matches(offBefore, off), offResult + " using " + a.isUsingItem());
        a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        // sneaking: the block steps aside (vanilla skips it with an item in hand), so a spear throws as anywhere else
        a.setShiftKeyDown(true);
        final ItemStack held = spear();
        final ItemInteractionResult sneakItem = state.useItemOn(held, level, a, InteractionHand.MAIN_HAND, hit());
        final InteractionResult sneakBare = state.useWithoutItem(level, a, hit());
        a.setItemInHand(InteractionHand.MAIN_HAND, held);
        final InteractionResult sneakMode = a.gameMode.useItemOn(a, level, held, InteractionHand.MAIN_HAND, hit());
        check("a sneaking click is not swallowed (a spear in hand goes on to throw)",
                sneakItem == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && sneakBare == InteractionResult.PASS && !sneakMode.consumesAction(),
                sneakItem + " / " + sneakBare + " / " + sneakMode);
        a.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        a.setShiftKeyDown(false);
        // and the bare-hand call a mod might make
        final InteractionResult bare = state.useWithoutItem(level, a, hit());
        check("useWithoutItem, not sneaking, is consumed too", bare.consumesAction(), String.valueOf(bare));
        return true;
    }

    // ---- 4 breaking --------------------------------------------------------------------------------------

    private boolean breaking(final ServerLevel level) {
        final BlockState state = level.getBlockState(pos);
        final BlockEntity be = level.getBlockEntity(pos);
        final ItemStack iron = new ItemStack(Items.IRON_PICKAXE);
        final List<ItemStack> drops = Block.getDrops(state, level, pos, be, a, iron);
        check("the loot table gives exactly one sigil_altar and nothing else",
                drops.size() == 1 && drops.get(0).is(WakingRitual.SIGIL_ALTAR_ITEM.get()) && drops.get(0).getCount() == 1, drops.toString());
        check("the block requires the right tool for drops", state.requiresCorrectToolForDrops(), "");
        check("a fist and a stone pickaxe are not enough, an iron and a diamond pickaxe are",
                !ItemStack.EMPTY.isCorrectToolForDrops(state) && !new ItemStack(Items.STONE_PICKAXE).isCorrectToolForDrops(state)
                        && iron.isCorrectToolForDrops(state) && new ItemStack(Items.DIAMOND_PICKAXE).isCorrectToolForDrops(state), "");
        final AABB box = new AABB(pos).inflate(3);
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, box)) e.discard();
        final int removedBefore = SigilAltars.removedForTest;
        level.destroyBlock(pos, true);
        final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, box);
        int total = 0;
        boolean onlyAltar = true;
        for (ItemEntity e : items) {
            total += e.getItem().getCount();
            onlyAltar &= e.getItem().is(WakingRitual.SIGIL_ALTAR_ITEM.get());
        }
        check("breaking it drops exactly one sigil_altar item and nothing else", total == 1 && onlyAltar, items.toString());
        check("the removal hook was called", SigilAltars.removedForTest == removedBefore + 1, "calls " + (SigilAltars.removedForTest - removedBefore));
        for (ItemEntity e : items) e.discard();
        level.setBlock(pos, altarState(), 3);
        return true;
    }

    // ---- 5 hoppers ---------------------------------------------------------------------------------------

    private int hopperStart = -1;
    private BlockPos below, above;

    private boolean hoppers(final ServerLevel level) {
        final BlockEntity be = level.getBlockEntity(pos);
        if (hopperStart < 0) {
            check("no item capability on any side", itemHandler(level, pos, Direction.DOWN) == null && itemHandler(level, pos, Direction.UP) == null && itemHandler(level, pos, null) == null, "");
            // control: a chest does have one, so a null above is not a broken query
            level.setBlock(pos.east(8), Blocks.CHEST.defaultBlockState(), 3);
            check("control: a chest has an item capability", itemHandler(level, pos.east(8), Direction.UP) != null, "");
            level.setBlock(pos.east(8), Blocks.AIR.defaultBlockState(), 3);
            check("it is not a Container and not a world container holder", !(be instanceof Container) && !(level.getBlockState(pos).getBlock() instanceof net.minecraft.world.WorldlyContainerHolder), "");
            below = pos.below();
            above = pos.above();
            level.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
            level.setBlock(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
            ((HopperBlockEntity) level.getBlockEntity(above)).setItem(0, new ItemStack(Items.COBBLESTONE, 5));
            hopperStart = tick;
            return false;
        }
        if (tick - hopperStart < 40) return false;
        final HopperBlockEntity lower = (HopperBlockEntity) level.getBlockEntity(below), upper = (HopperBlockEntity) level.getBlockEntity(above);
        check("a hopper under it pulls nothing out and a hopper over it pushes nothing in (40 ticks)", lower.isEmpty() && upper.getItem(0).getCount() == 5,
                "under empty " + lower.isEmpty() + ", over holds " + upper.getItem(0).getCount());
        // control: the same hopper over a chest does move its items, so 'nothing moved' is not a hopper that never runs
        final BlockPos chest = new BlockPos(SX + 6, FLOOR + 4, SZ), hop = chest.above();
        level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
        level.setBlock(hop, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN), 3);
        ((HopperBlockEntity) level.getBlockEntity(hop)).setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        controlStart = tick;
        level.setBlock(below, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(above, Blocks.AIR.defaultBlockState(), 3);
        return true;
    }

    private int controlStart;

    // ---- 6 the rest --------------------------------------------------------------------------------------

    private boolean rest(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        if (tick - controlStart < 40) return false;
        final BlockPos hop = new BlockPos(SX + 6, FLOOR + 5, SZ);
        final HopperBlockEntity control = (HopperBlockEntity) level.getBlockEntity(hop);
        check("control: a hopper over a chest does move its items", control.getItem(0).getCount() < 5, "left " + control.getItem(0).getCount());
        level.setBlock(hop, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(hop.below(), Blocks.AIR.defaultBlockState(), 3);

        final BlockState state = level.getBlockState(pos);
        // a piston facing the altar cannot push it; the same piston facing a stone block can
        final BlockPos pistonPos = pos.west();
        level.setBlock(pistonPos, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST), 3);
        final boolean pushesAltar = new PistonStructureResolver(level, pistonPos, Direction.EAST, true).resolve();
        final BlockPos stonePos = new BlockPos(SX + 10, FLOOR + 4, SZ), stonePiston = stonePos.west();
        level.setBlock(stonePos, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(stonePiston, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST), 3);
        final boolean pushesStone = new PistonStructureResolver(level, stonePiston, Direction.EAST, true).resolve();
        check("a piston cannot push the altar (and can push a stone block the same way)", !pushesAltar && pushesStone, "altar " + pushesAltar + ", stone " + pushesStone);
        check("PushReaction is BLOCK (a block entity is never pushed either, but the reaction says it outright)",
                state.getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.BLOCK && !PistonBaseBlock.isPushable(state, level, pos, Direction.EAST, false, Direction.EAST),
                String.valueOf(state.getPistonPushReaction()));
        level.setBlock(pistonPos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(stonePos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(stonePiston, Blocks.AIR.defaultBlockState(), 3);

        check("it is in the Dragon-immune and the Wither-immune tags", state.is(BlockTags.DRAGON_IMMUNE) && state.is(BlockTags.WITHER_IMMUNE),
                "dragon " + state.is(BlockTags.DRAGON_IMMUNE) + ", wither " + state.is(BlockTags.WITHER_IMMUNE));
        check("it is in the pickaxe and the iron-tool tags", state.is(BlockTags.MINEABLE_WITH_PICKAXE) && state.is(BlockTags.NEEDS_IRON_TOOL), "");
        check("its render shape is MODEL", state.getRenderShape() == RenderShape.MODEL, String.valueOf(state.getRenderShape()));
        check("hardness 25, blast resistance 1,200, light 4",
                state.getDestroySpeed(level, pos) == 25.0F && state.getBlock().getExplosionResistance() == 1200.0F && state.getLightEmission() == 4,
                state.getDestroySpeed(level, pos) + " / " + state.getBlock().getExplosionResistance() + " / " + state.getLightEmission());
        // it faces the player who placed it: a placer looking west (yaw 90) gets an altar facing east, back at him
        a.setYRot(90.0F);
        final BlockPlaceContext ctx = new BlockPlaceContext(a, InteractionHand.MAIN_HAND, new ItemStack(WakingRitual.SIGIL_ALTAR_ITEM.get()),
                new BlockHitResult(Vec3.atCenterOf(pos.east(5)), Direction.UP, pos.east(5).below(), false));
        final BlockState placed = WakingRitual.SIGIL_ALTAR.get().getStateForPlacement(ctx);
        check("a placer looking west gets an altar facing east", placed != null && placed.getValue(SigilAltarBlock.FACING) == Direction.EAST, String.valueOf(placed));
        // the data pack: the recipe and its advancement are known to the server
        final var recipe = server.getRecipeManager().byKey(ResourceLocation.parse("wakingworld:sigil_altar"));
        check("the recipe is in the data pack and makes one sigil_altar", recipe.isPresent() && recipe.get().value().getResultItem(level.registryAccess()).is(WakingRitual.SIGIL_ALTAR_ITEM.get())
                && recipe.get().value().getIngredients().size() == 9, recipe.map(r -> r.value().getIngredients().size() + " ingredients").orElse("none"));
        check("the recipe advancement is in the data pack", server.getAdvancements().get(ResourceLocation.parse("wakingworld:recipes/sigil_altar")) != null, "");
        return true;
    }

    private void finish(final ServerLevel level) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        LOG.info(TAG + "RESULT sigilaltar: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
