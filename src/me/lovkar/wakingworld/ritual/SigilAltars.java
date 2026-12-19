package me.lovkar.wakingworld.ritual;

import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * The server side of the Sigil Altar (sigil plan 5): the hooks {@link SigilAltarBlock} calls, answered by {@link SigilSessions}. The block
 * itself holds no spear data and no session; whatever kneels at it is kept there, in server memory, and is never saved.
 */
public final class SigilAltars {
    private SigilAltars() {
    }

    /** Test seam: the lang key of the last action-bar line an altar or a sigil handler sent (the probes read it; nothing else does). */
    public static String lastLineForTest;
    /** Test seam: how many times {@link #removed} was called (block removals only). */
    public static int removedForTest;

    /**
     * A holder (not sneaking) clicked the altar with {@code stack} in his main hand: a spear, another item or nothing. The block has
     * already consumed the click on both sides, so no throw starts. A spear opens a session ({@link SigilSessions#open}, which tells him
     * why when it refuses); anything else gets the altar's own line: lay a spear here, or who kneels here.
     */
    public static void use(ServerLevel level, BlockPos pos, ServerPlayer player, ItemStack stack) {
        if (!stack.isEmpty() && stack.is(WakingItems.TITAN_SPEAR.get())) {
            SigilSessions.open(player, level, pos);
            return;
        }
        UUID who = SigilSessions.occupantOf(level, pos);
        if (who != null && !who.equals(player.getUUID())) {
            ServerPlayer kneeling = TitanSpears.playerOf(level.getServer(), who);
            say(player, "block.wakingworld.sigil_altar.busy", kneeling == null ? "?" : kneeling.getGameProfile().getName());
        } else {
            say(player, "block.wakingworld.sigil_altar.idle");
        }
    }

    /** The altar at {@code pos} is gone (broken, blown up, pushed away): abort whatever kneels there. */
    public static void removed(ServerLevel level, BlockPos pos) {
        removedForTest++;
        SigilSessions.altarGone(level, pos, false);
    }

    /**
     * Whether {@code occupant} has a live session at the altar at {@code pos}: the block entity's self-heal asks this every 20 ticks
     * and clears an occupant that has none.
     */
    static boolean hasSession(ServerLevel level, BlockPos pos, UUID occupant) {
        return SigilSessions.hasSession(level, pos, occupant);
    }

    /** An action-bar line from the altar; the key is a literal lang key, never built from parts. */
    public static void say(ServerPlayer player, String key, Object... args) {
        Component line = switch (key) {
            case "block.wakingworld.sigil_altar.busy" -> Component.translatable("block.wakingworld.sigil_altar.busy", args);
            case "block.wakingworld.sigil_altar.idle" -> Component.translatable("block.wakingworld.sigil_altar.idle");
            // the refusals of the sigil handlers, by their short names (sigil plan 5.6)
            case "hollow" -> Component.translatable("chat.wakingworld.titan_spear.sigil.hollow");
            case "foreign" -> Component.translatable("chat.wakingworld.titan_spear.sigil.foreign");
            case "unbound" -> Component.translatable("chat.wakingworld.titan_spear.sigil.unbound");
            case "busy" -> Component.translatable("chat.wakingworld.titan_spear.sigil.busy");
            case "no_sigil" -> Component.translatable("chat.wakingworld.titan_spear.sigil.no_sigil");
            case "already_socketed" -> Component.translatable("chat.wakingworld.titan_spear.sigil.already_socketed");
            case "element_full" -> Component.translatable("chat.wakingworld.titan_spear.sigil.element_full");
            case "not_socketed" -> Component.translatable("chat.wakingworld.titan_spear.sigil.not_socketed");
            case "locked" -> Component.translatable("chat.wakingworld.titan_spear.sigil.locked");
            case "restless" -> Component.translatable("chat.wakingworld.titan_spear.sigil.restless");
            case "rite_active" -> Component.translatable("chat.wakingworld.titan_spear.sigil.rite_active");
            case "disabled" -> Component.translatable("chat.wakingworld.titan_spear.sigil.disabled");
            case "too_far" -> Component.translatable("chat.wakingworld.titan_spear.sigil.too_far");
            case "altar_busy" -> Component.translatable("chat.wakingworld.titan_spear.sigil.altar_busy");
            case "altar_blocked" -> Component.translatable("chat.wakingworld.titan_spear.sigil.altar_blocked");
            case "altar_gone" -> Component.translatable("chat.wakingworld.titan_spear.sigil.altar_gone");
            // a relic the holder does not carry (round 3 plan 3.7): args[0] is the relic's name
            case "no_relic" -> Component.translatable("chat.wakingworld.sigil.no_relic", args);
            default -> Component.translatable("block.wakingworld.sigil_altar.idle");
        };
        lastLineForTest = switch (key) {
            case "hollow" -> "chat.wakingworld.titan_spear.sigil.hollow";
            case "foreign" -> "chat.wakingworld.titan_spear.sigil.foreign";
            case "unbound" -> "chat.wakingworld.titan_spear.sigil.unbound";
            case "busy" -> "chat.wakingworld.titan_spear.sigil.busy";
            case "no_sigil" -> "chat.wakingworld.titan_spear.sigil.no_sigil";
            case "already_socketed" -> "chat.wakingworld.titan_spear.sigil.already_socketed";
            case "element_full" -> "chat.wakingworld.titan_spear.sigil.element_full";
            case "not_socketed" -> "chat.wakingworld.titan_spear.sigil.not_socketed";
            case "locked" -> "chat.wakingworld.titan_spear.sigil.locked";
            case "restless" -> "chat.wakingworld.titan_spear.sigil.restless";
            case "rite_active" -> "chat.wakingworld.titan_spear.sigil.rite_active";
            case "disabled" -> "chat.wakingworld.titan_spear.sigil.disabled";
            case "too_far" -> "chat.wakingworld.titan_spear.sigil.too_far";
            case "altar_busy" -> "chat.wakingworld.titan_spear.sigil.altar_busy";
            case "altar_blocked" -> "chat.wakingworld.titan_spear.sigil.altar_blocked";
            case "altar_gone" -> "chat.wakingworld.titan_spear.sigil.altar_gone";
            case "no_relic" -> "chat.wakingworld.sigil.no_relic";
            default -> key;
        };
        player.displayClientMessage(line, true);
    }
}
