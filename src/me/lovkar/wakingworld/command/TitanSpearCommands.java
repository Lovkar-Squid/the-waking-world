package me.lovkar.wakingworld.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The operator's side of the Titan's Void Spear (plan 2.8): {@code /wakingworld titanspear count | list |
 * reissue [free] <n> [player]}. A second {@code wakingworld} tree: Brigadier merges literals with the same name, so
 * the long chain in {@link WakingCommands} is left alone. All three are permission 2 and thin wrappers over
 * {@link TitanSpearLedger} and {@link TitanSpears#reissue}.
 */
public final class TitanSpearCommands {
    private TitanSpearCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("wakingworld").requires(s -> s.hasPermission(2))
                .then(Commands.literal("titanspear").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("count").executes(TitanSpearCommands::count))
                        .then(Commands.literal("list").executes(TitanSpearCommands::list))
                        .then(Commands.literal("reissue")
                                .then(Commands.literal("free")
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1))
                                                .executes(c -> reissue(c, false, null))
                                                .then(Commands.argument("player", EntityArgument.player())
                                                        .executes(c -> reissue(c, false, EntityArgument.getPlayer(c, "player"))))))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1))
                                        .executes(c -> reissue(c, true, null))
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(c -> reissue(c, true, EntityArgument.getPlayer(c, "player"))))))));
    }

    /** Claimed / cap for the limited copies, and which scope this world is in. */
    private static int count(CommandContext<CommandSourceStack> c) {
        MinecraftServer server = c.getSource().getServer();
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        int free = 0;
        for (TitanSpearLedger.Copy copy : ledger.copies()) if (!copy.limited()) free++;
        String scope = TitanSpears.limited(server) ? "the limit applies here" : "no limit here: every win gives a free copy";
        say(c.getSource(), ledger.count() + "/" + WakingConfig.spearMaxCopies() + " limited copies claimed (" + scope + "), "
                + free + " free " + (free == 1 ? "copy" : "copies") + " given");
        return ledger.count();
    }

    /** One row per copy, limited ones first: number, owner, state, last seen holder and time, and a "!" for a clone. */
    private static int list(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        TitanSpearLedger ledger = TitanSpearLedger.get(src.getServer());
        List<TitanSpearLedger.Copy> rows = new ArrayList<>();
        for (TitanSpearLedger.Copy copy : ledger.copies()) if (copy.limited()) rows.add(copy);
        for (TitanSpearLedger.Copy copy : ledger.copies()) if (!copy.limited()) rows.add(copy);
        if (rows.isEmpty()) {
            say(src, "No Titan's Void Spear has been claimed yet.");
            return 0;
        }
        for (TitanSpearLedger.Copy copy : rows) say(src, row(copy));
        return rows.size();
    }

    /** The text of one row of {@code list}. */
    static String row(TitanSpearLedger.Copy c) {
        StringBuilder sb = new StringBuilder(c.limited() ? "limited " : "free ").append(c.label());
        sb.append("  owner ").append(c.ownerName().isEmpty() ? c.owner().toString() : c.ownerName());
        sb.append("  ").append(c.state().name());
        if (c.state() == TitanSpearLedger.State.LOST && c.lostPos() != null) {
            sb.append(" at ").append(c.lostPos().getX()).append(' ').append(c.lostPos().getY()).append(' ').append(c.lostPos().getZ())
                    .append(" in ").append(c.lostDim().isEmpty() ? "unknown dimension" : c.lostDim())
                    .append(", ").append(day(c.lostTime()));
        }
        if (c.lastSeenHolder() != null) {
            sb.append("  last seen with ").append(c.lastSeenName().isEmpty() ? c.lastSeenHolder().toString() : c.lastSeenName())
                    .append(", ").append(day(c.lastSeenTime()));
        }
        if (c.cloneSeen()) sb.append("  !");
        return sb.toString();
    }

    private static String day(long gameTime) {
        return "world day " + (gameTime / 24000L + 1);
    }

    /** A fresh stack of a copy with a new token, to {@code target} or to the original owner. */
    private static int reissue(CommandContext<CommandSourceStack> c, boolean limited, ServerPlayer target) {
        CommandSourceStack src = c.getSource();
        int n = IntegerArgumentType.getInteger(c, "n");
        TitanSpearLedger.Copy copy = TitanSpears.reissue(src.getServer(), limited, n, target, src.getTextName());
        if (copy == null) {
            src.sendFailure(Component.literal("There is no " + (limited ? "limited" : "free") + " copy " + n + "."));
            return 0;
        }
        String to = target != null ? target.getGameProfile().getName() : copy.ownerName();
        // a change to a copy is told to the other operators too
        src.sendSuccess(() -> Component.literal("Reissued " + (limited ? "limited " : "free ") + copy.label() + " to " + to
                + ". Every older stack of it is hollow now."
                + (copy.state() == TitanSpearLedger.State.PENDING ? " It waits until " + to + " can take it." : "")), true);
        return 1;
    }

    /** Output for the caller only. */
    private static void say(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }
}
