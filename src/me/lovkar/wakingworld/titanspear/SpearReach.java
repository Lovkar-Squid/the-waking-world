package me.lovkar.wakingworld.titanspear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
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

    /**
     * Whether the chunk column of {@code pos} is loaded here (both sides) and, on the server, entity-ticking. The height does not count:
     * vanilla's {@code isLoaded} is false above and below the build limits, where a dash out of the End's void or a chain from high above
     * still has room (round 2 let them).
     */
    public static boolean loaded(Level level, BlockPos pos) {
        return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))
                && (!(level instanceof ServerLevel server) || server.isPositionEntityTicking(pos));
    }
}
