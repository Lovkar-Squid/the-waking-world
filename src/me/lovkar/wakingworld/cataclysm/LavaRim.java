package me.lovkar.wakingworld.cataclysm;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import me.lovkar.wakingworld.compat.Sanctuary;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Lava does not run into the shelter (the world spawn, a server's spawn town).
 *
 * <p>The volcano's foot and its bombs stay outside it, but lava that comes down outside still runs,
 * and a flow is not this mod's to steer once it is vanilla fluid. So the shelter has a rim,
 * {@value #RIM} blocks deep, and flowing lava that turns up in it fed by lava from outside is taken
 * away again at the end of the tick, before it can spread on. It is the same guard a server's spawn
 * town keeps against fire. A source block is never touched, nor lava fed from inside: a player's own
 * lava in the town is theirs.</p>
 *
 * <p>The question is asked on every block update of the server, so it is in the cheapest order there
 * is: is it lava at all, before anything else.</p>
 */
public final class LavaRim {
    private LavaRim() {
    }

    /** How deep the rim is, in blocks. A flow comes in one block a step; two catches a diagonal too. */
    public static final int RIM = 2;
    /** Positions to look at again at the end of this tick, per level. Small: a flow is a few blocks a step. */
    private static final Map<ServerLevel, Set<BlockPos>> PENDING = new HashMap<>();
    private static final int MOST = 4096;

    public static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
        BlockState state = event.getState();
        if (!state.is(Blocks.LAVA)) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (state.getFluidState().isSource()) return;
        BlockPos pos = event.getPos();
        if (!inRim(level, pos)) return;
        Set<BlockPos> set = PENDING.computeIfAbsent(level, k -> new LinkedHashSet<>());
        if (set.size() < MOST) set.add(pos.immutable());
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) return;
        List<Map.Entry<ServerLevel, Set<BlockPos>>> work = new ArrayList<>(PENDING.entrySet());
        PENDING.clear();
        for (Map.Entry<ServerLevel, Set<BlockPos>> e : work) {
            ServerLevel level = e.getKey();
            for (BlockPos pos : e.getValue()) drain(level, pos);
        }
    }

    /** In the shelter, but in its outer {@value #RIM} blocks. */
    public static boolean inRim(ServerLevel level, BlockPos pos) {
        return Sanctuary.sheltered(level, pos, 0) && !Sanctuary.sheltered(level, pos, -RIM);
    }

    /** Takes away the flowing lava here if it is still there and fed from outside. True if it did. */
    public static boolean drain(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.LAVA) || state.getFluidState().isSource()) return false;
        if (!fedFromOutside(level, pos)) return false;
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        return true;
    }

    /**
     * Lava beside it that stands outside the shelter. (Lava over it stands in the same column, which
     * the shelter, being bedrock to build limit, holds as well: a flow only comes in from the side.)
     */
    private static boolean fedFromOutside(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(d);
            if (Sanctuary.sheltered(level, side, 0)) continue;
            if (level.getBlockState(side).is(Blocks.LAVA)) return true;
        }
        return false;
    }

    /** Forget what was waiting: the server has stopped, and its levels must not be held on to. */
    public static void forget() {
        PENDING.clear();
    }

    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        forget();
    }
}
