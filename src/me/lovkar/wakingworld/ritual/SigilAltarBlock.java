package me.lovkar.wakingworld.ritual;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import java.util.List;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Sigil Altar (sigil plan 5.1): where a Titan's Void Spear is laid down and given the lands. It lives beside the shrine
 * {@link AltarBlock} and speaks its language: six cups on a ring in {@link Rites#LANDS} order, a cradle for the spear in the middle.
 * The block holds no item and no spear data; this chunk only makes it a block that can be crafted, placed, broken and clicked.
 *
 * <p>A click never starts a throw: vanilla asks the block first and a client PASS would send a use packet, so every non-sneaking
 * click answers "handled" on both sides, whatever is in the main hand (an empty main hand reaches {@code useItemOn} with an empty
 * stack in 1.21.1). Sneaking skips the block, as in vanilla, and the spear works as anywhere else.</p>
 */
public class SigilAltarBlock extends BaseEntityBlock {
    public static final MapCodec<SigilAltarBlock> CODEC = simpleCodec(SigilAltarBlock::new);
    /** The altar faces the player who placed it, so the spear lies across his view. */
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    /** The base, the waist and the top slab (cups and prongs are too small to matter); the same under every facing. */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), Block.box(3, 3, 3, 13, 10, 13), Block.box(1, 10, 1, 15, 13, 15));

    public SigilAltarBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected MapCodec<SigilAltarBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL; // a BaseEntityBlock is invisible by default
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("block.wakingworld.sigil_altar.tooltip").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SigilAltarBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return createTickerHelper(type, WakingRitual.SIGIL_ALTAR_ENTITY.get(), level.isClientSide ? SigilAltarBlockEntity::clientTick : SigilAltarBlockEntity::serverTick);
    }

    /** Every non-sneaking click, with a spear, another item or an empty main hand: handled (the client SUCCESS, the server CONSUME). */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer holder) SigilAltars.use(server, pos, holder, stack);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** The same for a call that comes without the item step (nothing in vanilla 1.21.1 does, but a mod's might). */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer holder) SigilAltars.use(server, pos, holder, player.getMainHandItem());
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server) SigilAltars.removed(server, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
