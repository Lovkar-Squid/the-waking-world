package me.lovkar.wakingworld.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.compat.HubInk;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearRite;
import me.lovkar.wakingworld.titanspear.SpearRules;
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
 * The operator's side of the Titan's Void Spear (plan 2.8): {@code /wakingworld titanspear count | list | history [free] <n> |
 * reissue [free] <n> [player] | ability <i> | level [free] <n> <level> | awaken [free] <n>}. A second {@code wakingworld}
 * tree: Brigadier merges literals with the same name, so the long chain in {@link WakingCommands} is left alone. All are
 * permission 2 and thin wrappers over {@link TitanSpearLedger} and {@link TitanSpears}. The players' own {@code /spear offer |
 * accept | decline | cancel} (plan 2 section 9.1) is a root of its own with no permission level: {@link SpearRite} decides who may.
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
                        .then(Commands.literal("history")
                                .then(Commands.literal("free")
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> history(c, false))))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> history(c, true))))
                        .then(Commands.literal("awaken")
                                .then(Commands.literal("free")
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> awaken(c, false))))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> awaken(c, true))))
                        .then(Commands.literal("ability")
                                .then(Commands.argument("i", IntegerArgumentType.integer(0, Ability.COUNT - 1))
                                        .executes(TitanSpearCommands::ability)))
                        .then(Commands.literal("level")
                                .then(Commands.literal("free")
                                        .then(Commands.argument("n", IntegerArgumentType.integer(1))
                                                .then(Commands.argument("level", IntegerArgumentType.integer(1, Ability.MAX_LEVEL))
                                                        .executes(c -> level(c, false)))))
                                .then(Commands.argument("n", IntegerArgumentType.integer(1))
                                        .then(Commands.argument("level", IntegerArgumentType.integer(1, Ability.MAX_LEVEL))
                                                .executes(c -> level(c, true)))))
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
        // the players' own side of the hand-over (plan 2 section 9.1): a separate root with no permission level, so anyone may use it; the
        // rite checks who may do what, and the chat buttons and the screen run only these
        d.register(Commands.literal("spear")
                .then(Commands.literal("offer")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> offer(c, null))
                                .then(Commands.argument("price", LongArgumentType.longArg())
                                        .executes(c -> offer(c, LongArgumentType.getLong(c, "price"))))))
                .then(Commands.literal("accept")
                        .then(Commands.argument("id", LongArgumentType.longArg()).executes(c -> accept(c))))
                .then(Commands.literal("decline")
                        .then(Commands.argument("id", LongArgumentType.longArg()).executes(c -> decline(c))))
                .then(Commands.literal("cancel").executes(c -> cancel(c))));
    }

    /** {@code /spear offer <player> [price]}: the same {@link SpearRite#offer} the screen's payload calls. Without a price the game's suggestion (0 without Ink). */
    private static int offer(CommandContext<CommandSourceStack> c, Long price) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer giver = c.getSource().getPlayerOrException();
        ServerPlayer target = EntityArgument.getPlayer(c, "player");
        long asked = 0L;
        if (price != null) {
            asked = price;
        } else if (HubInk.available()) {
            for (TitanSpearLedger.Copy copy : TitanSpearLedger.get(giver.server).copies()) {
                if (copy.holder().equals(giver.getUUID())) {
                    asked = SpearRite.suggest(copy, giver.getMainHandItem());
                    break;
                }
            }
        }
        return SpearRite.offer(giver, target.getUUID(), asked).ok() ? 1 : 0;
    }

    private static int accept(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return SpearRite.accept(c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "id")).ok() ? 1 : 0;
    }

    private static int decline(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return SpearRite.decline(c.getSource().getPlayerOrException(), LongArgumentType.getLong(c, "id")).ok() ? 1 : 0;
    }

    private static int cancel(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return SpearRite.cancel(c.getSource().getPlayerOrException()).ok() ? 1 : 0;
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

    /**
     * The text of one row of {@code list}: number, owner, state (and where it was lost), last seen holder and time, then its
     * Awakening, its holder when that is not the owner, levels on their way, where it lies, and a "!" for a clone.
     */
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
        sb.append("  Awakening ").append(SpearRules.roman(c.level()));
        if (!c.holder().equals(c.owner())) sb.append("  holder ").append(c.holderName().isEmpty() ? c.holder().toString() : c.holderName());
        if (c.pendingLevels() > 0) sb.append("  +").append(c.pendingLevels()).append(" pending");
        if (c.lying()) {
            sb.append("  lying at ").append(c.lyingPos().getX()).append(' ').append(c.lyingPos().getY()).append(' ').append(c.lyingPos().getZ())
                    .append(" in ").append(c.lyingDim().isEmpty() ? "unknown dimension" : c.lyingDim());
        }
        if (c.cloneSeen()) sb.append("  !");
        return sb.toString();
    }

    /** One copy's story: its claim, its level and abilities, its holder, and its hand-overs. */
    private static int history(CommandContext<CommandSourceStack> c, boolean limited) {
        CommandSourceStack src = c.getSource();
        int n = IntegerArgumentType.getInteger(c, "n");
        TitanSpearLedger.Copy copy = TitanSpearLedger.get(src.getServer()).copy(limited, n);
        if (copy == null) {
            src.sendFailure(Component.literal("There is no " + (limited ? "limited" : "free") + " copy " + n + "."));
            return 0;
        }
        List<String> lines = history(copy);
        for (String line : lines) say(src, line);
        return lines.size();
    }

    /** The lines of {@code history} for one copy. */
    static List<String> history(TitanSpearLedger.Copy c) {
        List<String> out = new ArrayList<>();
        String owner = c.ownerName().isEmpty() ? c.owner().toString() : c.ownerName();
        out.add((c.limited() ? "limited " : "free ") + c.label() + ": claimed by " + owner + ", world day " + (c.claimedDay() + 1)
                + " (game time " + c.claimedGameTime() + ")");
        StringBuilder abilities = new StringBuilder();
        for (Ability a : Ability.values()) {
            if (Ability.has(c.unlocked(), a)) abilities.append(abilities.length() > 0 ? ", " : "").append(a.id());
        }
        out.add("  Awakening " + SpearRules.roman(c.level()) + " (" + abilities + ")"
                + (c.pendingLevels() > 0 ? ", +" + c.pendingLevels() + " pending at game time " + c.levelAfter() : ""));
        out.add("  holder " + (c.holderName().isEmpty() ? c.holder().toString() : c.holderName()) + ", " + c.state().name());
        if (c.transfers().isEmpty()) {
            out.add("  no hand-overs yet");
        } else {
            for (TitanSpearLedger.Transfer t : c.transfers()) {
                out.add("  " + (t.fromName().isEmpty() ? String.valueOf(t.fromId()) : t.fromName()) + " -> "
                        + (t.toName().isEmpty() ? String.valueOf(t.toId()) : t.toName()) + ", " + t.price() + " Ink, world day " + (t.day() + 1));
            }
        }
        return out;
    }

    private static String day(long gameTime) {
        return "world day " + (gameTime / 24000L + 1);
    }

    /** A fresh stack of a copy with a new token, to {@code target} (who then holds it) or to its holder. */
    private static int reissue(CommandContext<CommandSourceStack> c, boolean limited, ServerPlayer target) {
        CommandSourceStack src = c.getSource();
        int n = IntegerArgumentType.getInteger(c, "n");
        String refused = TitanSpears.reissueRefusal(src.getServer(), limited, n, target);
        if (refused != null) {
            src.sendFailure(Component.literal("Not reissued: " + refused + "."));
            return 0;
        }
        TitanSpearLedger.Copy copy = TitanSpears.reissue(src.getServer(), limited, n, target, src.getTextName());
        if (copy == null) {
            src.sendFailure(Component.literal("There is no " + (limited ? "limited" : "free") + " copy " + n + "."));
            return 0;
        }
        String to = copy.holderName().isEmpty() ? copy.holder().toString() : copy.holderName();
        // a change to a copy is told to the other operators too
        src.sendSuccess(() -> Component.literal("Reissued " + (limited ? "limited " : "free ") + copy.label() + " to " + to
                + ". Every older stack of it is hollow now."
                + (copy.state() == TitanSpearLedger.State.PENDING ? " It waits until " + to + " can take it." : "")), true);
        return 1;
    }

    /**
     * Selects ability {@code i} (0-4) on the spear in the operator's main hand: the same path as the wheel
     * ({@link TitanSpears#setAbility}), so a locked ability is refused here too - raise the copy's level first.
     */
    private static int ability(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("Only a player can hold a spear."));
            return 0;
        }
        int i = IntegerArgumentType.getInteger(c, "i");
        TitanSpears.forgetSets(player.getUUID());
        TitanSpears.SetResult result = TitanSpears.setAbility(player, i);
        if (result != TitanSpears.SetResult.SET) {
            src.sendFailure(Component.literal("Not set: " + result.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                    + (result == TitanSpears.SetResult.NO_SPEAR ? " (hold a Titan's Void Spear in the main hand)" : "")));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("item.wakingworld.titan_spear.ability.set", Component.translatable(Ability.byIndex(i).nameKey())), false);
        return 1;
    }

    /** Sets a copy's Awakening level (1-4) and with it its unlocked abilities; a stack follows on its next tick. */
    private static int level(CommandContext<CommandSourceStack> c, boolean limited) {
        CommandSourceStack src = c.getSource();
        int n = IntegerArgumentType.getInteger(c, "n"), level = IntegerArgumentType.getInteger(c, "level");
        TitanSpearLedger.Copy copy = TitanSpears.setLevel(src.getServer(), limited, n, level);
        if (copy == null) {
            src.sendFailure(Component.literal("There is no " + (limited ? "limited" : "free") + " copy " + n + "."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal((limited ? "Limited " : "Free ") + copy.label() + " is at Awakening " + SpearRules.roman(copy.level()) + "."), true);
        return 1;
    }

    /**
     * Queues one Awakening level on a copy that lands now (at its holder, at once when he is online), as a Titan's death
     * would after its delay. Refused at Awakening IV, counting what is already pending.
     */
    private static int awaken(CommandContext<CommandSourceStack> c, boolean limited) {
        CommandSourceStack src = c.getSource();
        MinecraftServer server = src.getServer();
        int n = IntegerArgumentType.getInteger(c, "n");
        TitanSpearLedger.Copy copy = TitanSpearLedger.get(server).copy(limited, n);
        if (copy == null) {
            src.sendFailure(Component.literal("There is no " + (limited ? "limited" : "free") + " copy " + n + "."));
            return 0;
        }
        if (copy.effectiveLevel() >= Ability.MAX_LEVEL) {
            src.sendFailure(Component.literal("Not awakened: " + copy.label() + " is at Awakening IV already (with what is pending)."));
            return 0;
        }
        int target = copy.effectiveLevel() + 1;
        TitanSpears.queueAwakening(server, limited, n, TitanSpears.now(server));
        String holder = copy.holderName().isEmpty() ? copy.holder().toString() : copy.holderName();
        src.sendSuccess(() -> Component.literal((limited ? "Limited " : "Free ") + copy.label() + " awakens to " + SpearRules.roman(target)
                + (copy.pendingLevels() > 0 ? " when " + holder + " is here." : " at " + holder + ".")), true);
        return 1;
    }

    /** Output for the caller only. */
    private static void say(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }
}
