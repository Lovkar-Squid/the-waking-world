package me.lovkar.wakingworld.titanspear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * How far the spear's long reach may look (round 3 plan section 3.1): a charged Dash, Chain or Rift never runs into ground that is not
 * there. A position is reachable when its chunk is loaded, and on the server also entity-ticking, so a plan or a clip stops at the edge of
 * the area that is alive and never loads or generates a chunk.
 */
public final class SpearReach {
    private SpearReach() {
    }

    /** Whether {@code pos} is loaded here (both sides) and, on the server, entity-ticking. */
    public static boolean loaded(Level level, BlockPos pos) {
        return level.isLoaded(pos) && (!(level instanceof ServerLevel server) || server.isPositionEntityTicking(pos));
    }
}
