package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.item.WakingItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.EntityCapability;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A working copy never leaves a container through automation (the bound spear, plan 2 section 8): a hopper, a hopper minecart, a
 * mod's pipe or anything else that takes items out of a vanilla container through NeoForge's item handler finds a slot that holds
 * a working copy empty-handed. The holder still puts the spear in and takes it out by hand (menus are not touched), and the ender
 * chest, which has no item handler, is left as it is.
 *
 * <p>How: the item handlers of the vanilla containers are wrapped. NeoForge gives every one of them its handler from providers it
 * registers in {@code RegisterCapabilitiesEvent} at the normal priority; this registers its own for the same blocks and entities at
 * a higher priority ({@code WakingWorld} adds the listener at {@code HIGH}), so it is asked first. It asks for the handler again,
 * answering nothing itself for that one query while it does, gets NeoForge's, and hands that back wrapped. No mixin: the mod
 * has no mixin setup, and none is needed.</p>
 *
 * <p>The plain vanilla hopper path ({@code HopperBlockEntity.suckInItems} through {@code getSourceContainer} and
 * {@code canTakeItemFromContainer}) is covered too: NeoForge runs {@code VanillaInventoryCodeHooks.extractHook} first, which takes
 * the handler of the block above (or of a container entity there) and returns its own result whenever there is one - false when
 * nothing moved - so for every container wrapped here the vanilla path never runs. A hopper minecart pulls through the same code.</p>
 *
 * <p>Not covered: the inventories of other mods' containers, whose own providers answer for them; a hopper or dropper that
 * itself holds a spear the holder put in, which pushes it on into the next container (only he can put it there); and the direct
 * slot writes of {@code IItemHandlerModifiable}, which are for menus, not automation ({@link GuardedModifiable}).</p>
 */
public final class SpearContainers {
    private SpearContainers() {
    }

    /** The vanilla blocks with a plain item handler, whose handler NeoForge registers by block. */
    private static final List<Block> CHESTS = List.of(Blocks.CHEST, Blocks.TRAPPED_CHEST);

    /** The vanilla block entities whose item handler NeoForge registers by block entity type, and that can hold any item. */
    private static final List<BlockEntityType<?>> CONTAINERS = List.of(BlockEntityType.BARREL, BlockEntityType.HOPPER, BlockEntityType.DISPENSER,
            BlockEntityType.DROPPER, BlockEntityType.CRAFTER, BlockEntityType.DECORATED_POT, BlockEntityType.FURNACE, BlockEntityType.SMOKER,
            BlockEntityType.BLAST_FURNACE, BlockEntityType.SHULKER_BOX);

    /** The vanilla container entities. */
    private static final List<EntityType<?>> CARTS = List.of(EntityType.CHEST_MINECART, EntityType.HOPPER_MINECART, EntityType.CHEST_BOAT);

    /**
     * The handlers this is asking for right now, each while it asks for it, so that its own provider stays out of that inner query
     * - and only of that one: another mod's provider that asks for the handler of a different container on the way still gets it
     * wrapped.
     */
    private static final ThreadLocal<Set<Query>> ASKING = ThreadLocal.withInitial(HashSet::new);

    /** One query for an item handler: of a block (its level, its position and the side) or of an entity (and the context). */
    private record Query(Object capability, Object holder, BlockPos pos, Object context) {
    }

    public static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        BlockCapability<IItemHandler, Direction> block = Capabilities.ItemHandler.BLOCK;
        event.registerBlock(block, (level, pos, state, be, side) -> wrapBlock(level, pos, state, be, side), CHESTS.toArray(Block[]::new));
        for (BlockEntityType<?> type : CONTAINERS) {
            event.registerBlockEntity(block, type, (be, side) -> be.getLevel() == null ? null
                    : wrapBlock(be.getLevel(), be.getBlockPos(), be.getBlockState(), be, side));
        }
        for (EntityType<?> type : CARTS) {
            event.registerEntity(Capabilities.ItemHandler.ENTITY_AUTOMATION, type, (entity, side) -> wrapEntity(entity, Capabilities.ItemHandler.ENTITY_AUTOMATION, side));
            event.registerEntity(Capabilities.ItemHandler.ENTITY, type, (entity, none) -> wrapEntity(entity, Capabilities.ItemHandler.ENTITY, none));
        }
    }

    private static IItemHandler wrapBlock(Level level, BlockPos pos, BlockState state, BlockEntity be, Direction side) {
        Query query = new Query(Capabilities.ItemHandler.BLOCK, level, pos.immutable(), side);
        Set<Query> asking = ASKING.get();
        if (!asking.add(query)) return null;
        IItemHandler inner;
        try {
            inner = Capabilities.ItemHandler.BLOCK.getCapability(level, pos, state, be, side);
        } finally {
            asking.remove(query);
        }
        return wrap(level, inner);
    }

    private static <C> IItemHandler wrapEntity(Entity entity, EntityCapability<IItemHandler, C> capability, C context) {
        Query query = new Query(capability, entity, null, context);
        Set<Query> asking = ASKING.get();
        if (!asking.add(query)) return null;
        IItemHandler inner;
        try {
            inner = capability.getCapability(entity, context);
        } finally {
            asking.remove(query);
        }
        return wrap(entity.level(), inner);
    }

    private static IItemHandler wrap(Level level, IItemHandler inner) {
        if (inner == null || inner instanceof Guarded) return inner;
        return inner instanceof IItemHandlerModifiable modifiable ? new GuardedModifiable(level, modifiable) : new Guarded(level, inner);
    }

    /** The stack is a working copy, the one the ledger counts as the copy in the world. Only ever true on the server. */
    public static boolean working(Level level, ItemStack stack) {
        return !stack.isEmpty() && stack.is(WakingItems.TITAN_SPEAR.get()) && level instanceof ServerLevel server
                && TitanSpears.bound(stack, server.getServer()) != null;
    }

    /** A handler that lets everything through but a working copy on its way out. */
    private static class Guarded implements IItemHandler {
        final Level level;
        final IItemHandler inner;

        Guarded(Level level, IItemHandler inner) {
            this.level = level;
            this.inner = inner;
        }

        @Override
        public int getSlots() {
            return inner.getSlots();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return inner.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return inner.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (working(level, inner.getStackInSlot(slot))) return ItemStack.EMPTY;
            return inner.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return inner.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return inner.isItemValid(slot, stack);
        }
    }

    /**
     * The same for a handler whose slots can be set directly. Those writes pass through untouched: NeoForge meant them for menus
     * built on the handler ({@code SlotItemHandler}, a player's own clicks) and its helpers, not for automation, and a write is
     * void - one refused in silence leaves the caller sure it happened, so a menu that split the spear off the cursor would lose
     * it, and a slot-by-slot reorder would double or drop the other stacks.
     */
    private static final class GuardedModifiable extends Guarded implements IItemHandlerModifiable {
        GuardedModifiable(Level level, IItemHandlerModifiable inner) {
            super(level, inner);
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            ((IItemHandlerModifiable) inner).setStackInSlot(slot, stack);
        }
    }
}
