package me.lovkar.wakingworld.ritual;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * The server side of the Sigil Altar (sigil plan 5): the two hooks {@link SigilAltarBlock} calls. The block itself holds no spear
 * data and no session; whatever kneels at it is kept here, in server memory, and is never saved. For now (chunk W10a) the hooks are
 * stubs: there are no sessions yet, so the altar answers every click with "lay a spear here" and has nothing to abort when it is
 * broken. W10 fills them in (the session, the screen and the ritual) behind the same two signatures.
 */
public final class SigilAltars {
    private SigilAltars() {
    }

    /** Test seam: the lang key of the last action-bar line an altar sent (the probes read it; nothing else does). */
    public static String lastLineForTest;
    /** Test seam: how many times {@link #removed} was called. */
    public static int removedForTest;

    /**
     * A holder (not sneaking) clicked the altar with {@code stack} in his main hand: a spear, another item or nothing. The block has
     * already consumed the click on both sides, so no throw starts. Stub: the altar is idle and says so.
     */
    public static void use(ServerLevel level, BlockPos pos, ServerPlayer player, ItemStack stack) {
        say(player, "block.wakingworld.sigil_altar.idle");
    }

    /** The altar at {@code pos} is gone (broken, blown up, pushed away): abort whatever kneels there. Stub: nothing yet. */
    public static void removed(ServerLevel level, BlockPos pos) {
        removedForTest++;
    }

    /**
     * Whether {@code occupant} has a live session at the altar at {@code pos}: the block entity's self-heal asks this every 20 ticks
     * and clears an occupant that has none. Stub: nobody does, until W10.
     */
    static boolean hasSession(ServerLevel level, BlockPos pos, UUID occupant) {
        return false;
    }

    /** An action-bar line from the altar; the key is a literal lang key, never built from parts. */
    private static void say(ServerPlayer player, String key) {
        lastLineForTest = key;
        player.displayClientMessage(switch (key) {
            case "block.wakingworld.sigil_altar.busy" -> Component.translatable("block.wakingworld.sigil_altar.busy");
            default -> Component.translatable("block.wakingworld.sigil_altar.idle");
        }, true);
    }
}
