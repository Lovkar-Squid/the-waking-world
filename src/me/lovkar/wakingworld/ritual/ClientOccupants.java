package me.lovkar.wakingworld.ritual;

import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What this client knows of who kneels at which Sigil Altar (sigil plan 5.1 and 5.4): occupant -> altar. Updated by the altar block
 * entities as their update tags arrive and forgotten when an altar is removed or its chunk unloads on this client; the hiding of a
 * kneeling player's spear hand ({@code client/spear/SigilHands}) reads only this, so a spear is hidden exactly while a loaded altar on this
 * client names its holder. Pure (no game classes beyond a position), only touched on the client thread, and the unit HeadlessCheck tries.
 */
public final class ClientOccupants {
    private ClientOccupants() {
    }

    private static final Map<UUID, GlobalPos> INDEX = new HashMap<>();

    /** The altar's tag arrived: it names {@code occupant} (null: nobody). Whoever this altar named before is no longer there; an occupant is at one altar only. */
    public static void update(GlobalPos altar, UUID occupant) {
        INDEX.values().removeIf(altar::equals);
        if (occupant != null) {
            INDEX.put(occupant, altar);
        }
    }

    /** The altar is gone from this client (removed, or its chunk unloaded): nobody kneels there any more. */
    public static void forget(GlobalPos altar) {
        INDEX.values().removeIf(altar::equals);
    }

    /** The player no longer kneels anywhere as far as this client is concerned (the holder's own screen closed). */
    public static void forgetPlayer(UUID player) {
        INDEX.remove(player);
    }

    /** Forgets every altar (a new world, a logout). */
    public static void clear() {
        INDEX.clear();
    }

    /**
     * This client changed level (a portal, a respawn in another dimension): the old level's chunks are dropped without their block entities
     * being unloaded one by one, so every altar outside {@code dimension} is forgotten here - otherwise a player whose session ended meanwhile
     * would stay hidden when this client meets him again.
     */
    public static void keepDimension(ResourceKey<Level> dimension) {
        INDEX.values().removeIf(at -> !at.dimension().equals(dimension));
    }

    /** The altar the player kneels at, or null. */
    public static GlobalPos altarOf(UUID player) {
        return player == null ? null : INDEX.get(player);
    }

    /** Whether a loaded altar on this client names the player. */
    public static boolean kneels(UUID player) {
        return player != null && INDEX.containsKey(player);
    }

    /** Whether a loaded altar in {@code dimension} (the level the player is drawn in) names the player. */
    public static boolean kneelsIn(UUID player, ResourceKey<Level> dimension) {
        GlobalPos at = altarOf(player);
        return at != null && at.dimension().equals(dimension);
    }

    /** How many players are known to kneel (test seam). */
    public static int size() {
        return INDEX.size();
    }
}
