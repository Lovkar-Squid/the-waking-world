package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.compat.HubInk;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The hand-over ritual (plan 2 section 9): how a Titan's Void Spear moves from its holder to another player, for Ink or for
 * nothing. The server decides everything; the screen, the chat buttons and {@code /spear} only ask.
 *
 * <ol>
 *   <li>{@link #open}: the holder, sneaking, right-clicks a player with a working spear in the main hand; every check of an offer
 *       runs, and the giver's client gets the screen.</li>
 *   <li>{@link #offer}: the one door an offer comes through (the screen's payload and {@code /spear offer} both call it). It runs the
 *       same checks again, takes a price of 0 to {@link #MAX_PRICE} whatever the client sent, and tells the receiver.</li>
 *   <li>{@link #accept}: only the receiver the offer names; it turns the offer into a {@link Phase#CHANNELING channel} of
 *       {@link #CHANNEL_TICKS} ticks in which both stay within {@link #RANGE} blocks and the giver keeps the spear and uses no power.
 *       {@link #decline} is the receiver's no, {@link #cancel} the giver's.</li>
 *   <li>{@link #commit}: in one tick, the offer is removed first (no second commit can start from it), every check runs again, Ink is
 *       paid (a price above 0), and only behind an OK the very same stack moves: the holder changes, the token rotates, the
 *       snapshot and the ledger are saved, the stack goes into the receiver's inventory or lies at his feet.</li>
 * </ol>
 *
 * <p>Ink only moves through {@link HubInk#pay} and only after every check, and the goods cannot throw, so nobody pays for nothing
 * or gets a spear for nothing. Offer ids are random longs. Every offer, accept, decline, abort and commit is logged
 * ({@link #LOG}); the ledger keeps the last 16 hand-overs of a copy.</p>
 */
public final class SpearRite {
    private SpearRite() {
    }

    /** The dearest price (the hub's stall maximum). */
    public static final long MAX_PRICE = SpearPrice.MAX;
    /** An offer waits this long for an answer: 60 seconds. */
    public static final int OFFER_TICKS = 1200;
    /** The channel after an accept: 3 seconds. */
    public static final int CHANNEL_TICKS = 60;
    /** One giver makes at most one new offer in this many ticks: 10 seconds. */
    public static final int GIVER_GAP_TICKS = 200;
    /** How near the two stay while the rite runs, in blocks. */
    public static final double RANGE = 8.0;

    // the lang keys, written out in full so that a grep finds each of them
    public static final String NO_SPEAR = "chat.wakingworld.titan_spear.rite_no_spear";
    public static final String ABSENT = "chat.wakingworld.titan_spear.rite_absent";
    public static final String RECEIVER_HAS = "chat.wakingworld.titan_spear.rite_receiver_has";
    public static final String PENDING = "chat.wakingworld.titan_spear.rite_pending";
    public static final String COOLDOWN = "chat.wakingworld.titan_spear.rite_cooldown";
    public static final String BUSY = "chat.wakingworld.titan_spear.rite_busy";
    public static final String WAIT = "chat.wakingworld.titan_spear.rite_wait";
    public static final String PRICE = "chat.wakingworld.titan_spear.rite_price";
    public static final String NO_INK = "chat.wakingworld.titan_spear.rite_no_ink";
    public static final String NOT_YOURS = "chat.wakingworld.titan_spear.rite_not_yours";
    public static final String GONE = "chat.wakingworld.titan_spear.rite_gone";
    public static final String SHORT = "chat.wakingworld.titan_spear.rite_short";
    public static final String FAR = "chat.wakingworld.titan_spear.rite_far";
    public static final String BROKEN = "chat.wakingworld.titan_spear.rite_broken";
    public static final String OFFERED = "chat.wakingworld.titan_spear.rite_offered";
    public static final String ASK = "chat.wakingworld.titan_spear.rite_ask";
    public static final String DECLINED = "chat.wakingworld.titan_spear.rite_declined";
    public static final String DECLINED_SELF = "chat.wakingworld.titan_spear.rite_declined_self";
    public static final String CANCELLED = "chat.wakingworld.titan_spear.rite_cancelled";
    public static final String EXPIRED = "chat.wakingworld.titan_spear.rite_expired";
    public static final String STARTED = "chat.wakingworld.titan_spear.rite_started";
    public static final String DONE_GIVER = "chat.wakingworld.titan_spear.rite_done_giver";
    public static final String DONE_RECEIVER = "chat.wakingworld.titan_spear.rite_done_receiver";
    public static final String HANDED = "chat.wakingworld.titan_spear.handed";

    public enum Phase {
        OFFERED, CHANNELING
    }

    /** One open offer. Everything but the phase and the channel's start is fixed when it is made. */
    public static final class Offer {
        private final long id;
        private final UUID giver, receiver;
        private final String giverName, receiverName;
        private final boolean limited;
        private final int n;
        private final String label;
        private final long token;
        private final long price;
        private final long created;
        private Phase phase = Phase.OFFERED;
        private long channelStart;

        private Offer(long id, ServerPlayer giver, ServerPlayer receiver, TitanSpearLedger.Copy copy, long price, long created) {
            this.id = id;
            this.giver = giver.getUUID();
            this.giverName = giver.getGameProfile().getName();
            this.receiver = receiver.getUUID();
            this.receiverName = receiver.getGameProfile().getName();
            this.limited = copy.limited();
            this.n = copy.n();
            this.label = copy.label();
            this.token = copy.token();
            this.price = price;
            this.created = created;
        }

        public long id() {
            return id;
        }

        public UUID giver() {
            return giver;
        }

        public UUID receiver() {
            return receiver;
        }

        public long price() {
            return price;
        }

        public Phase phase() {
            return phase;
        }

        public long channelStart() {
            return channelStart;
        }

        public String label() {
            return label;
        }
    }

    /** What an {@link #offer} or an {@link #accept} came to: the lang key of the refusal (null: it worked) and the offer concerned. */
    public record Outcome(String refusal, Offer offer) {
        public boolean ok() {
            return refusal == null;
        }
    }

    private static final Map<Long, Offer> OFFERS = new LinkedHashMap<>();
    private static final Map<UUID, Long> LAST_OFFER = new HashMap<>();

    /** Test seam: the log lines of this class, one per offer, accept, decline, abort and commit. Bounded. */
    public static final Deque<String> LOG = new ArrayDeque<>();
    private static final int LOG_MAX = 128;
    /** Test seam: how many hand-over screens were opened (sent to a giver) and the last one sent. */
    public static int opened;
    public static WakingNet.HandoverOpen lastOpen;
    /** Test seam: ticks added to the game time every rite check reads, so a probe can let 600 seconds pass at once. */
    public static long clockOffsetForTest;

    // ---- the clock and the books ---------------------------------------------------------------------------------

    private static long now(MinecraftServer server) {
        return TitanSpears.now(server) + clockOffsetForTest;
    }

    /** The open offers, oldest first (a copy). */
    public static List<Offer> offers() {
        return List.copyOf(OFFERS.values());
    }

    public static Offer offerOf(long id) {
        return OFFERS.get(id);
    }

    /** The offer this giver has open, or null. */
    public static Offer offerFrom(UUID giver) {
        for (Offer o : OFFERS.values()) if (o.giver.equals(giver)) return o;
        return null;
    }

    /** Whether this player is the giver or the receiver of an open offer (a sigil ritual may not begin then). */
    public static boolean involves(UUID player) {
        return offerFrom(player) != null || offerTo(player) != null;
    }

    private static Offer offerTo(UUID receiver) {
        for (Offer o : OFFERS.values()) if (o.receiver.equals(receiver)) return o;
        return null;
    }

    /** Forget everything (a server stop, or a probe starting afresh). */
    public static void clear() {
        OFFERS.clear();
        LAST_OFFER.clear();
        clockOffsetForTest = 0L;
    }

    private static void log(Offer o, String result) {
        String line = "titan spear " + o.label + ": " + o.giverName + " -> " + o.receiverName + " for " + o.price + " Ink (offer " + o.id + ", " + result + ")";
        WakingWorld.LOGGER.info(line);
        LOG.addLast(line);
        while (LOG.size() > LOG_MAX) LOG.removeFirst();
    }

    // ---- the suggestion ------------------------------------------------------------------------------------------

    /** The game's price for a copy and the stack that carries it (plan 2 section 9.3). */
    public static int suggest(TitanSpearLedger.Copy copy, ItemStack stack) {
        int levels = 0;
        if (stack != null && !stack.isEmpty()) {
            ItemEnchantments enchantments = stack.getEnchantments();
            for (var entry : enchantments.entrySet()) levels += entry.getIntValue();
        }
        return SpearPrice.suggest(WakingConfig.spearPriceBase(), Integer.bitCount(copy.unlocked()), copy.n(), copy.cap(), copy.limited(), levels,
                Integer.bitCount(copy.sigSocketed()), WakingConfig.sigilPriceStep());
    }

    // ---- the checks ----------------------------------------------------------------------------------------------

    private static boolean here(ServerPlayer p) {
        return p != null && p.isAlive() && !p.hasDisconnected() && !p.isSpectator() && !p.isRemoved();
    }

    /** The stack of a copy with this token in a player's inventory (main, armour, offhand), by object; null when there is none. */
    private static ItemStack findStack(ServerPlayer p, TitanSpearLedger.Copy c, long token) {
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty() || !s.is(WakingItems.TITAN_SPEAR.get())) continue;
            SpearMark m = s.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && m.limited() == c.limited() && m.n() == c.n() && m.token() == token && TitanSpears.bound(s, p.server) == c) return s;
        }
        return null;
    }

    /**
     * Plan 9.1 step 2, the checks every stage shares: the lang key of the first that fails, or null. {@code channel} adds what a
     * running rite needs (the distance, no power in use).
     */
    private static String check(MinecraftServer server, ServerPlayer giver, ServerPlayer receiver, boolean limited, int n, long token,
                                boolean channel, long now) {
        if (!here(giver) || !here(receiver) || giver == receiver || giver.getUUID().equals(receiver.getUUID()) || giver.level() != receiver.level()) {
            return ABSENT;
        }
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null || c.token() != token || !giver.getUUID().equals(c.holder()) || findStack(giver, c, token) == null) return NO_SPEAR;
        if (c.state() != TitanSpearLedger.State.DELIVERED || c.pendingLevels() > 0) return PENDING;
        if (c.limited() && ledger.holdsLimited(receiver.getUUID())) return RECEIVER_HAS;
        int gap = WakingConfig.spearTransferCooldown();
        if (gap > 0 && c.lastTransfer() != 0L && now - c.lastTransfer() < gap * 20L) return COOLDOWN;
        if (channel) {
            if (giver.distanceToSqr(receiver) > RANGE * RANGE) return FAR;
            if (SpearSkills.any(giver.getUUID()) || giver.isUsingItem() && giver.getUseItem().is(WakingItems.TITAN_SPEAR.get())) return BROKEN;
            // a sigil ritual at an altar is running for him: the spear is in the middle of being given the lands
            if (SigilSessions.riteOf(giver.getUUID()) != null) return BROKEN;
        }
        return null;
    }

    /**
     * The checks of making an offer: the giver holds a working copy (the one in {@code preferred}, else the first he holds), the
     * shared checks, and no other offer open for either of them nor a new one within {@link #GIVER_GAP_TICKS} of his last.
     */
    private static String checkOffer(MinecraftServer server, ServerPlayer giver, ServerPlayer receiver, long now,
                                     TitanSpearLedger.Copy preferred, TitanSpearLedger.Copy[] copyOut) {
        if (!here(giver) || !here(receiver)) return ABSENT;
        if (SigilSessions.riteOf(giver.getUUID()) != null) return BUSY;
        TitanSpearLedger.Copy mine = null;
        if (preferred != null) {
            mine = preferred;
        } else {
            for (TitanSpearLedger.Copy c : TitanSpearLedger.get(server).copies()) {
                if (c.holder().equals(giver.getUUID()) && findStack(giver, c, c.token()) != null) {
                    mine = c;
                    break;
                }
            }
        }
        if (mine == null) return NO_SPEAR;
        String why = check(server, giver, receiver, mine.limited(), mine.n(), mine.token(), false, now);
        if (why != null) return why;
        if (offerFrom(giver.getUUID()) != null || offerTo(giver.getUUID()) != null || offerTo(receiver.getUUID()) != null
                || offerFrom(receiver.getUUID()) != null) return BUSY;
        Long last = LAST_OFFER.get(giver.getUUID());
        if (last != null && now - last < GIVER_GAP_TICKS) return WAIT;
        if (copyOut != null) copyOut[0] = mine;
        return null;
    }

    /**
     * The working copy in the giver's main hand if he is its holder (the one the screen showed him), else null: then an offer takes
     * the first copy he holds.
     */
    private static TitanSpearLedger.Copy inHand(ServerPlayer giver) {
        TitanSpearLedger.Copy c = TitanSpears.bound(giver.getMainHandItem(), giver.server);
        return c != null && giver.getUUID().equals(c.holder()) ? c : null;
    }

    /** What {@code /spear offer} without a price asks: the game's suggestion for the copy an offer would take, 0 without Ink. */
    public static long suggestFor(ServerPlayer giver) {
        if (!HubInk.available()) return 0L;
        TitanSpearLedger.Copy copy = inHand(giver);
        if (copy == null) {
            for (TitanSpearLedger.Copy c : TitanSpearLedger.get(giver.server).copies()) {
                if (c.holder().equals(giver.getUUID()) && findStack(giver, c, c.token()) != null) {
                    copy = c;
                    break;
                }
            }
        }
        return copy == null ? 0L : suggest(copy, findStack(giver, copy, copy.token()));
    }

    // ---- 1. the right-click ----------------------------------------------------------------------------------------

    /**
     * The holder, sneaking, right-clicked {@code receiver} with the working copy {@code hand} in his main hand: runs the checks of an
     * offer and, if they hold, opens the hand-over screen on his client. Returns the lang key of the refusal (which it has told
     * him), or null.
     */
    public static String open(ServerPlayer giver, ServerPlayer receiver, ItemStack hand) {
        MinecraftServer server = giver.server;
        TitanSpearLedger.Copy[] copy = new TitanSpearLedger.Copy[1];
        String why = checkOffer(server, giver, receiver, now(server), TitanSpears.bound(hand, server), copy);
        if (why != null) {
            deny(giver, why, receiver);
            return why;
        }
        boolean ink = HubInk.available();
        long suggested = ink ? suggest(copy[0], findStack(giver, copy[0], copy[0].token())) : 0L;
        WakingNet.HandoverOpen screen = new WakingNet.HandoverOpen(receiver.getUUID(), receiver.getGameProfile().getName(), suggested, ink);
        opened++;
        lastOpen = screen;
        WakingNet.sendHandoverOpen(giver, screen);
        return null;
    }

    // ---- 2. the offer ----------------------------------------------------------------------------------------------

    /**
     * The one path an offer takes in (plan 9.1 step 3): the {@code HandoverOffer} payload and {@code /spear offer} both end here.
     * Whatever a client sent, the receiver must be a player here, the price 0 to {@link #MAX_PRICE}, every check of
     * {@link #open} must hold again, and a price above 0 needs Ink. The giver is told why not; the receiver is told of an offer.
     */
    public static Outcome offer(ServerPlayer giver, UUID receiverId, long price) {
        MinecraftServer server = giver.server;
        long now = now(server);
        ServerPlayer receiver = TitanSpears.playerOf(server, receiverId);
        if (receiver == null) return new Outcome(deny(giver, ABSENT, null), null);
        if (!SpearPrice.valid(price)) return new Outcome(deny(giver, PRICE, receiver), null);
        TitanSpearLedger.Copy[] copy = new TitanSpearLedger.Copy[1];
        String why = checkOffer(server, giver, receiver, now, inHand(giver), copy);
        if (why != null) return new Outcome(deny(giver, why, receiver), null);
        if (price > 0 && !HubInk.available()) return new Outcome(deny(giver, NO_INK, receiver), null);
        long id = newId(server);
        Offer o = new Offer(id, giver, receiver, copy[0], price, now);
        OFFERS.put(id, o);
        LAST_OFFER.put(giver.getUUID(), now);
        log(o, "offered");
        String priceText = priceText(price);
        TitanSpears.note(OFFERED);
        giver.sendSystemMessage(Component.translatable(OFFERED, o.receiverName, priceText).withStyle(ChatFormatting.LIGHT_PURPLE));
        tellReceiver(server, o, receiver, copy[0], price, priceText);
        return new Outcome(null, o);
    }

    private static long newId(MinecraftServer server) {
        long id;
        do {
            id = server.overworld().getRandom().nextLong() >>> 1;                 // random, never a counter; positive so the command reads it
        } while (id == 0L || OFFERS.containsKey(id));
        return id;
    }

    /** The title, the chat line and its two buttons for the receiver, with his own balance (shown only to him). */
    private static void tellReceiver(MinecraftServer server, Offer o, ServerPlayer receiver, TitanSpearLedger.Copy copy, long price, String priceText) {
        receiver.connection.send(new ClientboundSetTitlesAnimationPacket(5, 50, 5));
        receiver.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("title.wakingworld.titan_spear.rite", o.giverName)
                .withStyle(ChatFormatting.LIGHT_PURPLE)));
        receiver.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("title.wakingworld.titan_spear.rite.subtitle", priceText)
                .withStyle(ChatFormatting.GRAY)));
        TitanSpears.note(ASK);
        MutableComponent line = Component.translatable(ASK, o.giverName, copy.label(), SpearRules.roman(copy.level()), priceText).withStyle(ChatFormatting.LIGHT_PURPLE);
        long balance = price > 0 ? HubInk.balance(server, receiver.getUUID()) : -1L;
        if (balance >= 0) line.append(Component.translatable("chat.wakingworld.titan_spear.rite_balance", ink(balance)).withStyle(ChatFormatting.GRAY));
        receiver.sendSystemMessage(line);
        MutableComponent buttons = Component.empty();
        buttons.append(Component.translatable("chat.wakingworld.titan_spear.rite_accept", priceText)
                .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/spear accept " + o.id)).withColor(ChatFormatting.GREEN).withBold(true)));
        buttons.append(Component.literal(" "));
        buttons.append(Component.translatable("chat.wakingworld.titan_spear.rite_decline")
                .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/spear decline " + o.id)).withColor(ChatFormatting.RED).withBold(true)));
        receiver.sendSystemMessage(buttons);
    }

    // ---- 3. the answer ---------------------------------------------------------------------------------------------

    /**
     * The receiver takes the offer: it becomes a channel of {@link #CHANNEL_TICKS} ticks. Refused, and nothing changes, for anybody
     * but the receiver the offer names ({@link #NOT_YOURS}), for an offer that is gone, for one already channelling (a double
     * accept), for a receiver short of Ink (when his balance is known) and for one standing too far away. An offer whose giver has
     * since lost the spear is removed.
     */
    public static Outcome accept(ServerPlayer actor, long id) {
        MinecraftServer server = actor.server;
        long now = now(server);
        Offer o = OFFERS.get(id);
        if (o == null) return new Outcome(deny(actor, GONE, null), null);
        if (!o.receiver.equals(actor.getUUID())) return new Outcome(deny(actor, NOT_YOURS, null), o);
        if (o.phase == Phase.CHANNELING) return new Outcome(deny(actor, BUSY, null), o);
        ServerPlayer giver = TitanSpears.playerOf(server, o.giver);
        String why = check(server, giver, actor, o.limited, o.n, o.token, true, now);
        if (FAR.equals(why)) return new Outcome(deny(actor, FAR, null), o);          // he can step closer: the offer stays
        if (why != null) {
            abort(o, giver, actor, why, false);
            return new Outcome(why, o);
        }
        if (o.price > 0) {
            if (!HubInk.available()) {
                abort(o, giver, actor, NO_INK, false);
                return new Outcome(NO_INK, o);
            }
            long balance = HubInk.balance(server, actor.getUUID());
            if (balance >= 0 && balance < o.price) {
                TitanSpears.note(SHORT);
                actor.sendSystemMessage(Component.translatable(SHORT, ink(o.price)).withStyle(ChatFormatting.RED));
                log(o, "refused: short of Ink");
                return new Outcome(SHORT, o);
            }
        }
        o.phase = Phase.CHANNELING;
        o.channelStart = now;
        log(o, "accepted");
        ServerLevel level = giver.serverLevel();
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.RITE_START, giver.getId(), giver.position(), actor.position(), new int[]{actor.getId()},
                new int[]{CHANNEL_TICKS}, level.random.nextLong()), 0);
        level.playSound(null, giver.getX(), giver.getY(), giver.getZ(), WakingSounds.SPEAR_RITE.get(), SoundSource.PLAYERS, 0.8F, 1.0F);
        TitanSpears.note(STARTED);
        giver.displayClientMessage(Component.translatable(STARTED, o.receiverName).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        actor.displayClientMessage(Component.translatable(STARTED, o.giverName).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return new Outcome(null, o);
    }

    /** The receiver's no. Only the named receiver; while it channels this breaks the rite. */
    public static Outcome decline(ServerPlayer actor, long id) {
        MinecraftServer server = actor.server;
        Offer o = OFFERS.get(id);
        if (o == null) return new Outcome(deny(actor, GONE, null), null);
        if (!o.receiver.equals(actor.getUUID())) return new Outcome(deny(actor, NOT_YOURS, null), o);
        ServerPlayer giver = TitanSpears.playerOf(server, o.giver);
        boolean channelling = o.phase == Phase.CHANNELING;
        OFFERS.remove(id);
        log(o, "declined");
        if (channelling) fxEnd(giver, actor, false);
        TitanSpears.note(DECLINED_SELF);
        actor.sendSystemMessage(Component.translatable(DECLINED_SELF).withStyle(ChatFormatting.GRAY));
        if (giver != null) {
            TitanSpears.note(DECLINED);
            giver.sendSystemMessage(Component.translatable(DECLINED, o.receiverName).withStyle(ChatFormatting.GRAY));
        }
        return new Outcome(null, o);
    }

    /** The giver takes his offer back, in either phase. Only its giver; with none open it says so. */
    public static Outcome cancel(ServerPlayer actor) {
        MinecraftServer server = actor.server;
        Offer o = offerFrom(actor.getUUID());
        if (o == null) return new Outcome(deny(actor, GONE, null), null);
        ServerPlayer receiver = TitanSpears.playerOf(server, o.receiver);
        boolean channelling = o.phase == Phase.CHANNELING;
        OFFERS.remove(o.id);
        log(o, "cancelled");
        if (channelling) fxEnd(actor, receiver, false);
        TitanSpears.note(CANCELLED);
        actor.sendSystemMessage(Component.translatable(CANCELLED).withStyle(ChatFormatting.GRAY));
        if (receiver != null) receiver.sendSystemMessage(Component.translatable(CANCELLED).withStyle(ChatFormatting.GRAY));
        return new Outcome(null, o);
    }

    // ---- 4. the channel and the commit ------------------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        if (!OFFERS.isEmpty()) tick(event.getServer());
    }

    /** One server tick of every open offer: an offer nobody answered runs out, a channel is checked and, when it is full, committed. */
    public static void tick(MinecraftServer server) {
        long now = now(server);
        for (Offer o : List.copyOf(OFFERS.values())) {
            if (!OFFERS.containsKey(o.id)) continue;
            ServerPlayer giver = TitanSpears.playerOf(server, o.giver);
            ServerPlayer receiver = TitanSpears.playerOf(server, o.receiver);
            if (o.phase == Phase.OFFERED) {
                if (!here(giver) || !here(receiver)) {
                    OFFERS.remove(o.id);
                    log(o, "dropped: a player is gone");
                } else if (now - o.created >= OFFER_TICKS) {
                    OFFERS.remove(o.id);
                    log(o, "expired");
                    TitanSpears.note(EXPIRED);
                    giver.sendSystemMessage(Component.translatable(EXPIRED).withStyle(ChatFormatting.GRAY));
                    receiver.sendSystemMessage(Component.translatable(EXPIRED).withStyle(ChatFormatting.GRAY));
                }
                continue;
            }
            String why = check(server, giver, receiver, o.limited, o.n, o.token, true, now);
            if (why != null) {
                abort(o, giver, receiver, why, true);
            } else if (now - o.channelStart >= CHANNEL_TICKS) {
                commit(server, o, now);
            }
        }
    }

    /**
     * Plan 9.2, in one tick. The offer is removed first, so no second commit can start from it; every check runs again
     * (including whether the receiver has meanwhile come to hold a limited copy: a Titan claim that landed mid-channel); a price above
     * 0 is paid through {@link HubInk#pay} and any answer but OK aborts with nothing changed; behind an OK the goods follow at once.
     * Returns whether the spear moved.
     */
    public static boolean commit(MinecraftServer server, Offer o, long now) {
        if (OFFERS.remove(o.id) != o) return false;                             // not open (any more): it has committed or broken already
        ServerPlayer giver = TitanSpears.playerOf(server, o.giver);
        ServerPlayer receiver = TitanSpears.playerOf(server, o.receiver);
        String why = check(server, giver, receiver, o.limited, o.n, o.token, true, now);
        if (why != null) {
            abortRemoved(o, giver, receiver, why, true);
            return false;
        }
        if (o.price > 0) {
            HubInk.Pay paid = HubInk.pay(receiver, giver, o.price);
            if (!paid.ok()) {
                String key = paid == HubInk.Pay.NOT_ENOUGH ? SHORT : paid == HubInk.Pay.UNAVAILABLE ? NO_INK : BROKEN;
                abortRemoved(o, giver, receiver, key, true);
                log(o, "not paid: " + paid.name());
                return false;
            }
        }
        goods(server, o, giver, receiver, now);
        return true;
    }

    /** The goods, which cannot throw: every check has held and any Ink is paid. The very same stack moves. */
    private static void goods(MinecraftServer server, Offer o, ServerPlayer giver, ServerPlayer receiver, long now) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(o.limited, o.n);
        ItemStack stack = findStack(giver, c, o.token);
        Inventory inv = giver.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i) == stack) {
                inv.setItem(i, ItemStack.EMPTY);
                break;
            }
        }
        ledger.setHolder(c, receiver.getUUID(), o.receiverName);
        ledger.addTransfer(c, new TitanSpearLedger.Transfer(giver.getUUID(), o.giverName, receiver.getUUID(), o.receiverName, o.price, now,
                server.overworld().getDayTime() / 24000L));
        TitanSpears.giveBack(receiver, stack, -1);                                // a new token in this very stack, its snapshot, saved; at his feet if he is full
        log(o, "committed");
        ServerLevel level = receiver.serverLevel();
        level.playSound(null, receiver.getX(), receiver.getY(), receiver.getZ(), WakingSounds.SPEAR_RITE_SEAL.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
        fxEnd(giver, receiver, true);
        String priceText = priceText(o.price);
        TitanSpears.note(DONE_GIVER);
        giver.sendSystemMessage(Component.translatable(DONE_GIVER, o.receiverName, priceText).withStyle(ChatFormatting.LIGHT_PURPLE));
        TitanSpears.note(DONE_RECEIVER);
        receiver.sendSystemMessage(Component.translatable(DONE_RECEIVER, o.giverName, priceText, c.label()).withStyle(ChatFormatting.LIGHT_PURPLE));
        TitanSpears.note(HANDED);
        server.getPlayerList().broadcastSystemMessage(Component.translatable(HANDED, o.giverName, c.label(), o.receiverName).withStyle(ChatFormatting.LIGHT_PURPLE), false);
    }

    // ---- breaking --------------------------------------------------------------------------------------------------

    /** Removes the offer and tells both that the rite is broken: nothing has changed. */
    private static void abort(Offer o, ServerPlayer giver, ServerPlayer receiver, String why, boolean channelled) {
        OFFERS.remove(o.id);
        abortRemoved(o, giver, receiver, why, channelled);
    }

    private static void abortRemoved(Offer o, ServerPlayer giver, ServerPlayer receiver, String why, boolean channelled) {
        log(o, "aborted: " + why.substring(why.lastIndexOf('.') + 1));
        if (channelled) fxEnd(giver, receiver, false);
        for (ServerPlayer p : new ServerPlayer[]{giver, receiver}) {
            if (p == null) continue;
            boolean isGiver = p.getUUID().equals(o.giver);
            // the reason goes to whom it is about: "you do not have ..." only to the receiver, "you need your own spear" only to the giver
            boolean aboutHim = !(SHORT.equals(why) && isGiver) && !(NO_SPEAR.equals(why) && !isGiver);
            if (!BROKEN.equals(why) && aboutHim) {
                TitanSpears.note(why);
                String arg = SHORT.equals(why) ? ink(o.price) : RECEIVER_HAS.equals(why) ? o.receiverName : isGiver ? o.receiverName : o.giverName;
                p.sendSystemMessage(Component.translatable(why, arg).withStyle(ChatFormatting.GRAY));
            }
            TitanSpears.note(BROKEN);
            p.sendSystemMessage(Component.translatable(BROKEN).withStyle(ChatFormatting.RED));
        }
    }

    /** RITE_END for the clients near: {@code sealed} the flash at the receiver, else the thread just goes out. */
    private static void fxEnd(ServerPlayer giver, ServerPlayer receiver, boolean sealed) {
        if (giver == null || receiver == null) return;
        WakingNet.sendSpearFx(receiver.serverLevel(), new SpearFx(SpearFx.RITE_END, giver.getId(), receiver.position(), giver.position(),
                new int[]{receiver.getId()}, new int[]{sealed ? 1 : 0}, receiver.level().random.nextLong()), 0);
    }

    // ---- events ----------------------------------------------------------------------------------------------------

    /** A player who leaves ends every offer of his: nothing changes. */
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || OFFERS.isEmpty()) return;
        for (Offer o : List.copyOf(OFFERS.values())) {
            if (!o.giver.equals(p.getUUID()) && !o.receiver.equals(p.getUUID())) continue;
            ServerPlayer giver = o.giver.equals(p.getUUID()) ? null : TitanSpears.playerOf(p.server, o.giver);
            ServerPlayer receiver = o.receiver.equals(p.getUUID()) ? null : TitanSpears.playerOf(p.server, o.receiver);
            OFFERS.remove(o.id);
            log(o, "aborted: a player left");
            for (ServerPlayer other : new ServerPlayer[]{giver, receiver}) {
                if (other == null) continue;
                TitanSpears.note(BROKEN);
                other.sendSystemMessage(Component.translatable(BROKEN).withStyle(ChatFormatting.RED));
            }
        }
        // his 10 seconds between offers outlast the logout (else a relog would skip them); an entry that has served its time goes
        Long last = LAST_OFFER.get(p.getUUID());
        if (last != null && now(p.server) - last >= GIVER_GAP_TICKS) LAST_OFFER.remove(p.getUUID());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        clear();
        HubInk.forget();
    }

    // ---- words -----------------------------------------------------------------------------------------------------

    /** Tells the actor why not, in gray; returns the key. {@code other} (may be null) is the player the line may name. */
    private static String deny(ServerPlayer actor, String key, ServerPlayer other) {
        TitanSpears.note(key);
        String name = other == null ? "" : other.getGameProfile().getName();
        actor.sendSystemMessage(Component.translatable(key, name).withStyle(ChatFormatting.GRAY));
        return key;
    }

    /** "1,250 Ink", or "nothing" for a free hand-over. */
    static String priceText(long price) {
        return price <= 0 ? "nothing" : ink(price);
    }

    static String ink(long amount) {
        return String.format(Locale.ROOT, "%,d Ink", amount);
    }

    /** The open offers as one line each, for the probe's printout. */
    public static List<String> describe() {
        List<String> out = new ArrayList<>();
        for (Offer o : OFFERS.values()) out.add(o.id + " " + o.giverName + "->" + o.receiverName + " " + o.price + " " + o.phase);
        return out;
    }
}
