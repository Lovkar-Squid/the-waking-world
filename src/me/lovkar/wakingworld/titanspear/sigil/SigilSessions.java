package me.lovkar.wakingworld.titanspear.sigil;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.ritual.SigilAltars;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearRite;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.skill.Slam;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The sessions and the ritual of the Sigil Altar (sigil plan 5.2, 5.5, 5.6): who kneels at which altar, what he may ask of it, and the
 * hundred-tick binding that consumes one colossus sigil and writes the element into the spear's ledger copy. Everything is server memory
 * and is never saved; the altar's block entity only shows who kneels.
 *
 * <p><b>Why a sigil is never lost or doubled.</b> The sigil stays in the holder's inventory until {@link SigilRite#COMMIT}. The ledger write,
 * the removal of one sigil and the save happen in that one tick ({@link #commit}), after every guard has been looked at again, so a break
 * handled before the tick aborts it and a break handled after finds the sigil bound. Each break is one {@code end} or {@code abortRite}:
 * idempotent, so two hooks that fire for one break send one {@code SOCKET_ABORT}.</p>
 *
 * <p>Sessions and rites tick from {@code ServerTickEvent.Post}, never from a player tick, and find their players through
 * {@link TitanSpears#playerOf} (a probe's FakePlayers neither tick nor move, so every distance, ground and fluid check reads the player's
 * position fresh each server tick). Every handler reads the ledger copy behind the stack in the main hand, never the stack's mirror.</p>
 */
public final class SigilSessions {
    private SigilSessions() {
    }

    /** A request with a value out of range (a crafted packet): dropped, no line. */
    public static final String BAD = "bad_value";

    /** One kneeling holder: where, at which altar, with which token. The rite is null outside a ritual. */
    public static final class Session {
        private final UUID player;
        private final ResourceKey<Level> dim;
        private final BlockPos altar;
        private final long token;
        private SigilRite.State rite;

        private Session(UUID player, ResourceKey<Level> dim, BlockPos altar, long token) {
            this.player = player;
            this.dim = dim;
            this.altar = altar;
            this.token = token;
        }

        public UUID player() {
            return player;
        }

        public ResourceKey<Level> dim() {
            return dim;
        }

        public BlockPos altar() {
            return altar;
        }

        public long token() {
            return token;
        }

        public SigilRite.State rite() {
            return rite;
        }

        private GlobalPos key() {
            return GlobalPos.of(dim, altar);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new LinkedHashMap<>();
    private static final Map<GlobalPos, UUID> BY_ALTAR = new HashMap<>();
    /** The game time until which a broken rite blocks a new one, per player. */
    private static final Map<UUID, Long> ABORT_UNTIL = new HashMap<>();
    /** The last accepted request of each kind (0 open, 1 begin, 2 assign) per player: at most one in {@link #GAP} ticks. */
    private static final Map<UUID, long[]> LAST_REQUEST = new HashMap<>();
    /** The game time of the last damage and of the last ability use, per player. */
    private static final Map<UUID, long[]> CALM = new HashMap<>();
    public static final int GAP = 4;
    private static final int OPEN = 0, BEGIN = 1, ASSIGN = 2;

    /** Test seam: when not null, replaces {@code sigilAltarReach}. */
    public static Double reachForTest;

    private static double reach() {
        return reachForTest != null ? reachForTest : WakingConfig.sigilAltarReach();
    }

    // ---- the seams and the readers ---------------------------------------------------------------------------

    public static Session sessionOf(UUID player) {
        return SESSIONS.get(player);
    }

    /** The ritual a player's session is running (also while it settles), or null. */
    public static SigilRite.State riteOf(UUID player) {
        Session s = SESSIONS.get(player);
        return s == null ? null : s.rite;
    }

    public static int sessionCount() {
        return SESSIONS.size();
    }

    /** Who kneels at the altar at {@code pos}, as the sessions know it, or null. */
    public static UUID occupantOf(ServerLevel level, BlockPos pos) {
        return BY_ALTAR.get(GlobalPos.of(level.dimension(), pos));
    }

    /** Whether {@code occupant} has a live session at the altar at {@code pos}: the block entity's self-heal asks this. */
    public static boolean hasSession(ServerLevel level, BlockPos pos, UUID occupant) {
        if (occupant == null || !occupant.equals(BY_ALTAR.get(GlobalPos.of(level.dimension(), pos)))) return false;
        Session s = SESSIONS.get(occupant);
        return s != null && s.altar.equals(pos) && s.dim == level.dimension();
    }

    /** Forget everything (a server stop, or a probe starting afresh). */
    public static void clearAll() {
        SESSIONS.clear();
        BY_ALTAR.clear();
        ABORT_UNTIL.clear();
        LAST_REQUEST.clear();
        CALM.clear();
        reachForTest = null;
    }

    /** Test seam: forgets the request gaps and the pause after a broken ritual, so a probe can ask again at once. */
    public static void forgetRequestsForTest() {
        LAST_REQUEST.clear();
        ABORT_UNTIL.clear();
    }

    /** Test seam: every holder is calm again. */
    public static void forgetCalmForTest() {
        CALM.clear();
    }

    // ---- calm --------------------------------------------------------------------------------------------------

    /** Ticks left before the holder is calm enough to bind or move an element: {@code sigilCalmTicks} since he was hurt or used an ability. */
    public static int calmLeft(ServerPlayer p) {
        long[] c = CALM.get(p.getUUID());
        if (c == null) return 0;
        long since = TitanSpears.now(p.server) - Math.max(c[0], c[1]);
        return (int) Math.max(0L, WakingConfig.sigilCalmTicks() - since);
    }

    private static long[] calmOf(UUID id) {
        return CALM.computeIfAbsent(id, k -> new long[]{Long.MIN_VALUE / 2, Long.MIN_VALUE / 2});
    }

    /** The holder was hurt (damage above 0): his session ends and he is restless for a while. Also the probes' seam for damage. */
    public static void noteHurt(ServerPlayer p) {
        calmOf(p.getUUID())[0] = TitanSpears.now(p.server);
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) end(s, p.server, true);
    }

    /** The holder used an ability: his session ends and he is restless for a while. Called by {@code ElementHooks.resolve}. */
    public static void noteUse(ServerPlayer p) {
        calmOf(p.getUUID())[1] = TitanSpears.now(p.server);
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) end(s, p.server, true);
    }

    // ---- the gate ----------------------------------------------------------------------------------------------

    private record Gated(String refusal, TitanSpearLedger.Copy copy, ItemStack stack) {
        static Gated no(String why) {
            return new Gated(why, null, null);
        }
    }

    /** True when this kind of request came again within {@link #GAP} ticks of the last accepted one (it is dropped); else books it. */
    private static boolean tooSoon(ServerPlayer p, int kind) {
        long now = TitanSpears.now(p.server);
        long[] last = LAST_REQUEST.computeIfAbsent(p.getUUID(), k -> new long[]{Long.MIN_VALUE / 2, Long.MIN_VALUE / 2, Long.MIN_VALUE / 2});
        if (now >= last[kind] && now - last[kind] < GAP) return true;
        last[kind] = now;
        return false;
    }

    /**
     * What every handler asks first, in the order of {@code TitanSpears.setAbility}: the switch, the gap, a spear in the main hand, not
     * hollow, a working copy of the ledger, his own (the ledger's holder, never the stack's mirror), delivered, and not busy.
     */
    private static Gated gate(ServerPlayer p, int kind) {
        MinecraftServer server = p.server;
        if (!WakingConfig.sigilsEnabled()) return Gated.no("disabled");
        if (tooSoon(p, kind)) return Gated.no(BAD);
        ItemStack stack = p.getMainHandItem();
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return Gated.no("unbound");
        if (TitanSpears.isHollow(stack, server)) return Gated.no("hollow");
        TitanSpearLedger.Copy copy = TitanSpears.bound(stack, server);
        if (copy == null) return Gated.no("unbound");
        if (copy.holder() == null || !p.getUUID().equals(copy.holder())) return Gated.no("foreign");
        if (copy.state() != TitanSpearLedger.State.DELIVERED) return Gated.no("unbound");
        if (busy(p, stack)) return Gated.no("busy");
        return new Gated(null, copy, stack);
    }

    private static boolean busy(ServerPlayer p, ItemStack stack) {
        long now = TitanSpears.now(p.server);
        return stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).lockLeft(now) > 0 || p.isUsingItem() || SpearSkills.any(p.getUUID());
    }

    /** Tells the player the refusal (a dropped value says nothing) and returns it. */
    private static String refused(ServerPlayer p, String why) {
        if (why != null && !BAD.equals(why)) SigilAltars.say(p, why);
        return why;
    }

    // ---- 1. open: the click on the altar ---------------------------------------------------------------------------

    /**
     * The holder, not sneaking, clicked the altar at {@code pos} with a spear in his main hand ({@code SigilAltars.use}). Returns the
     * refusal key (null: it opened, or he already kneels here), after telling him why. Only after every check has passed does it end his
     * session at another altar and take this one.
     */
    public static String open(ServerPlayer p, ServerLevel level, BlockPos pos) {
        Gated g = gate(p, OPEN);
        if (g.refusal() != null) return refused(p, g.refusal());
        Session mine = SESSIONS.get(p.getUUID());
        if (mine != null && mine.rite != null) return refused(p, "rite_active");
        GlobalPos key = GlobalPos.of(level.dimension(), pos);
        UUID there = BY_ALTAR.get(key);
        if (there != null && !there.equals(p.getUUID())) {
            Session other = SESSIONS.get(there);
            ServerPlayer kneeling = other == null ? null : TitanSpears.playerOf(p.server, there);
            if (other != null && kneeling != null && !kneeling.hasDisconnected()) return refused(p, "altar_busy");
            if (other != null) end(other, p.server, true);                // a ghost of a player who left: its session is cleared now
            else BY_ALTAR.remove(key);
        }
        if (p.distanceToSqr(Vec3.atCenterOf(pos)) > square(Math.min(5.0, reach()))) return refused(p, "too_far");
        if (!(level.getBlockState(pos).getBlock() instanceof SigilAltarBlock) || !(level.getBlockEntity(pos) instanceof SigilAltarBlockEntity altar) || altar.isRemoved()) {
            return refused(p, "altar_gone");
        }
        if (mine != null && mine.dim == level.dimension() && mine.altar.equals(pos) && mine.token == g.copy().token()) {
            sendState(p, WakingNet.SIGIL_REFRESH, g.copy(), pos);
            return null;
        }
        if (mine != null) end(mine, p.server, true);
        Session s = new Session(p.getUUID(), level.dimension(), pos.immutable(), g.copy().token());
        SESSIONS.put(s.player, s);
        BY_ALTAR.put(s.key(), s.player);
        altar.showOccupant(s.player);
        sendState(p, WakingNet.SIGIL_OPEN, g.copy(), pos);
        return null;
    }

    private static double square(double v) {
        return v * v;
    }

    // ---- 2. begin ---------------------------------------------------------------------------------------------------

    /**
     * {@code SigilBegin}: the holder asks to bind the sigil of element {@code el} (0-5). Returns the refusal key, {@link #BAD}, or null (the
     * rite started). The screen fades to the world when it sends this (plan 5.3), so a refusal that leaves the session as it was answers
     * with {@code SigilState(open)}: the screen comes back, and the action bar says why. A refusal whose session is over or ending (the
     * spear, the switch, the altar, the distance) gets the {@code close} of {@link #end} instead; a dropped value answers nothing.
     */
    public static String begin(ServerPlayer p, int el) {
        return answered(p, tryBegin(p, el));
    }

    /**
     * {@code RelicBegin} (round 3 plan 3.7): the holder asks to bind relic {@code relic} (0 the Void Sigil, 1 the Heart of the End) with the
     * same rite, the same guards and the same answers as {@link #begin}; a relic he does not carry is {@code no_relic}. Returns the refusal
     * key, {@link #BAD}, or null (the rite started).
     */
    public static String beginRelic(ServerPlayer p, int relic) {
        return answered(p, tryBeginRelic(p, relic));
    }

    /** A Begin's answer: a refusal that leaves the session as it was sends {@code SigilState(open)} again, so the screen comes back. */
    private static String answered(ServerPlayer p, String why) {
        boolean stays = why != null && switch (why) {
            case "busy", "already_socketed", "no_sigil", "no_relic", "restless", "altar_blocked", "rite_active" -> true;
            default -> false;
        };
        Session s = stays ? SESSIONS.get(p.getUUID()) : null;
        TitanSpearLedger.Copy c = s == null || s.rite != null ? null : copyOf(p, s);
        if (c != null && p.getUUID().equals(c.holder())) sendState(p, WakingNet.SIGIL_OPEN, c, s.altar);
        return why;
    }

    private static String tryBegin(ServerPlayer p, int el) {
        if (el < 0 || el >= Element.COUNT) return BAD;
        return tryOffer(p, el);
    }

    /** {@link #beginRelic} without the answer: the refusal key, {@link #BAD} for a relic outside 0..1, or null (the rite started). */
    static String tryBeginRelic(ServerPlayer p, int relic) {
        if (relic < 0 || relic > 1) return BAD;
        return tryOffer(p, SigilRite.FIRST_RELIC + relic);
    }

    /**
     * The Begin of either kind of rite: {@code offering} 0 to 5 an element's sigil, 6 or 7 a relic ({@link SigilRite#OFFERINGS}). The guards
     * come in the same order for both; only what counts as bound and what is carried differ.
     */
    private static String tryOffer(ServerPlayer p, int offering) {
        boolean relic = offering >= SigilRite.FIRST_RELIC;
        Gated g = gate(p, BEGIN);
        if (g.refusal() != null) return refused(p, g.refusal());
        MinecraftServer server = p.server;
        TitanSpearLedger.Copy copy = g.copy();
        Session s = SESSIONS.get(p.getUUID());
        ServerLevel level = s == null ? null : server.getLevel(s.dim);
        if (s == null || level == null || s.token != copy.token() || altarProblem(level, s, true) != null) return refused(p, "altar_gone");
        if (p.distanceToSqr(Vec3.atCenterOf(s.altar)) > square(reach())) return refused(p, "too_far");
        if (s.rite != null || SpearRite.involves(p.getUUID())) return refused(p, "rite_active");
        if (relic) {
            int r = offering - SigilRite.FIRST_RELIC;
            if ((copy.relics() & SigilRite.relicBit(offering)) != 0) return refused(p, "already_socketed");
            if (findRelic(p, r) == null) {
                SigilAltars.say(p, "no_relic", relicName(r));
                return "no_relic";
            }
        } else {
            Element element = Element.byIndex(offering);
            if (copy.sigils().has(element)) return refused(p, "already_socketed");
            if (findSigil(p, element) == null) return refused(p, "no_sigil");
        }
        if (!p.onGround() || calmLeft(p) > 0) return refused(p, "restless");
        if (blockedAbove(level, s.altar)) return refused(p, "altar_blocked");
        Long until = ABORT_UNTIL.get(p.getUUID());
        if (until != null && TitanSpears.now(server) < until) return refused(p, "rite_active");
        s.rite = new SigilRite.State(offering, p.position());
        Vec3 top = top(s.altar);
        // an element's rite carries its element in the mask (its colour on every client); a relic's carries none and says what it is in ids[0]
        int[] ids = relic ? new int[]{offering, copy.sigSocketed(), copy.relics()} : new int[]{offering, copy.sigSocketed()};
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SOCKET_START, p.getId(), top, p.position(), ids,
                new int[]{SigilRite.TICKS}, level.random.nextLong()), relic ? 0 : 1 << offering);
        sendState(p, WakingNet.SIGIL_REFRESH, copy, s.altar);
        return null;
    }

    /** A relic's name for a line (0 the Void Sigil, 1 the Heart of the End), the altar screen's own words. */
    private static Component relicName(int relic) {
        return Component.translatable(relic == 0 ? "gui.wakingworld.sigil_altar.relic.void" : "gui.wakingworld.sigil_altar.relic.heart");
    }

    /** The altar's top centre: where the ritual's effects are centred. */
    static Vec3 top(BlockPos altar) {
        return new Vec3(altar.getX() + 0.5, altar.getY() + 1.0, altar.getZ() + 0.5);
    }

    private static boolean blockedAbove(ServerLevel level, BlockPos altar) {
        for (int up = 1; up <= 2; up++) {
            BlockState above = level.getBlockState(altar.above(up));
            if (above.blocksMotion()) return true;
        }
        return false;
    }

    /** The first stack of the element's sigil in the inventory or the off-hand (the player's whole container: armour never holds one). */
    private static ItemStack findSigil(ServerPlayer p, Element el) {
        Item sigil = el.sigilItem();
        if (sigil == null) return null;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.is(sigil)) return s;
        }
        return null;
    }

    /** The first stack of relic {@code relic} (0 the Void Sigil, 1 the Heart of the End) in the inventory or the off-hand, as {@link #findSigil}. */
    private static ItemStack findRelic(ServerPlayer p, int relic) {
        Item item = relic == 0 ? WakingItems.VOID_SIGIL.get() : relic == 1 ? WakingItems.HEART_OF_THE_END.get() : null;
        if (item == null) return null;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.is(item)) return s;
        }
        return null;
    }

    // ---- 3. assign --------------------------------------------------------------------------------------------------

    /** {@code SigilAssign}: put element {@code el} on ability {@code ability} (-1: off); {@code bump} (-1: none) the element a full ability gives up. */
    public static String assign(ServerPlayer p, int el, int ability, int bump) {
        if (el < 0 || el >= Element.COUNT || ability < -1 || ability > 4 || bump < -1 || bump >= Element.COUNT) return BAD;
        Gated g = gate(p, ASSIGN);
        if (g.refusal() != null) return refused(p, g.refusal());
        TitanSpearLedger.Copy copy = g.copy();
        Session s = SESSIONS.get(p.getUUID());
        ServerLevel level = s == null ? null : p.server.getLevel(s.dim);
        if (s == null || level == null || s.token != copy.token() || altarProblem(level, s, true) != null) return refused(p, "altar_gone");
        if (p.distanceToSqr(Vec3.atCenterOf(s.altar)) > square(reach())) return refused(p, "too_far");
        if (s.rite != null) return refused(p, "rite_active");
        String why = TitanSpears.assignSigil(p, copy, el, ability, bump);
        if (why != null) SigilAltars.say(p, why);
        TitanSpears.refreshState(g.stack(), p.server);
        sendState(p, WakingNet.SIGIL_REFRESH, copy, s.altar);
        return why;
    }

    // ---- 4. cancel --------------------------------------------------------------------------------------------------

    /** {@code SigilCancel}: the screen was closed. Ignored while a ritual runs (the screen is already closed then). */
    public static void cancel(ServerPlayer p) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || s.rite != null) return;
        end(s, p.server, true);
    }

    // ---- the altar's side ----------------------------------------------------------------------------------------------

    /**
     * The altar at {@code pos} is gone (broken, blown up, pushed away, its block entity removed, its chunk unloaded): whatever kneels there
     * ends. {@code touchAltar} says whether to clear the block entity's occupant too (the altar's own removal hooks pass false: it is going).
     */
    public static void altarGone(ServerLevel level, BlockPos pos, boolean touchAltar) {
        UUID who = BY_ALTAR.get(GlobalPos.of(level.dimension(), pos));
        if (who == null) return;
        Session s = SESSIONS.get(who);
        if (s != null) end(s, level.getServer(), touchAltar);
        else BY_ALTAR.remove(GlobalPos.of(level.dimension(), pos));
    }

    /**
     * Why the session's altar cannot hold a session: null when it is there, loaded and ticking, with its block entity. With
     * {@code needOccupant} (every use after the open) the block entity must also name this player.
     */
    private static String altarProblem(ServerLevel level, Session s, boolean needOccupant) {
        BlockPos pos = s.altar;
        if (!level.isLoaded(pos) || !level.shouldTickBlocksAt(ChunkPos.asLong(pos))) return "altar_gone";
        if (!(level.getBlockState(pos).getBlock() instanceof SigilAltarBlock)) return "altar_gone";
        if (!(level.getBlockEntity(pos) instanceof SigilAltarBlockEntity altar) || altar.isRemoved()) return "altar_gone";
        if (needOccupant && !s.player.equals(altar.getOccupant())) return "altar_gone";
        return null;
    }

    // ---- ending ---------------------------------------------------------------------------------------------------

    /**
     * Ends a session, once (a second call finds nothing to do). A ritual that has not committed sends exactly one {@code SOCKET_ABORT};
     * the altar's occupant is cleared when {@code touchAltar} and the block entity is there, loaded and not removed; the holder, if he
     * is still connected, is told the screen is closed.
     */
    private static void end(Session s, MinecraftServer server, boolean touchAltar) {
        if (!SESSIONS.remove(s.player, s)) return;
        BY_ALTAR.remove(s.key(), s.player);
        ServerLevel level = server.getLevel(s.dim);
        if (s.rite != null && !s.rite.committed()) abortFx(s, server, level, TitanSpears.now(server));
        s.rite = null;
        if (touchAltar && level != null && level.isLoaded(s.altar) && level.getBlockEntity(s.altar) instanceof SigilAltarBlockEntity altar
                && !altar.isRemoved() && s.player.equals(altar.getOccupant())) {
            altar.showOccupant(null);
        }
        ServerPlayer p = TitanSpears.playerOf(server, s.player);
        if (p != null && !p.hasDisconnected()) {
            TitanSpearLedger.Copy copy = copyOf(p, s);
            sendState(p, WakingNet.SIGIL_CLOSE, copy, s.altar);
        }
    }

    /** The ledger copy a session is about (by its token), or null when it is gone. */
    private static TitanSpearLedger.Copy copyOf(ServerPlayer p, Session s) {
        ItemStack hand = p.getMainHandItem();
        TitanSpearLedger.Copy c = hand.isEmpty() ? null : TitanSpears.bound(hand, p.server);
        return c != null && c.token() == s.token ? c : null;
    }

    /** One broken ritual: the effect says so to everybody near the altar, and a new one has to wait. */
    private static void abortFx(Session s, MinecraftServer server, ServerLevel level, long now) {
        ABORT_UNTIL.put(s.player, now + SigilRite.ABORT_GAP);
        if (level == null) return;
        ServerPlayer p = TitanSpears.playerOf(server, s.player);
        int offering = s.rite.offering();
        if (s.rite.isRelic()) {
            TitanSpearLedger.Copy c = p == null ? null : copyOf(p, s);
            WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SOCKET_ABORT, p == null ? -1 : p.getId(), top(s.altar), p == null ? top(s.altar) : p.position(),
                    new int[]{offering, c == null ? 0 : c.sigSocketed(), c == null ? 0 : c.relics()}, new int[0], level.random.nextLong()), 0);
            return;
        }
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SOCKET_ABORT, p == null ? -1 : p.getId(), top(s.altar), p == null ? top(s.altar) : p.position(),
                new int[]{offering}, new int[0], level.random.nextLong()), 1 << offering);
    }

    /**
     * Breaks the running ritual (nothing is consumed); the session goes on, so the screen that faded for the ritual comes back
     * ({@code SigilState(open)}, after the {@code SOCKET_ABORT}). A session that ends instead gets {@link #end}'s {@code close}.
     */
    private static void abortRite(Session s, ServerPlayer p, MinecraftServer server) {
        if (s.rite == null || s.rite.committed()) return;
        ServerLevel level = server.getLevel(s.dim);
        abortFx(s, server, level, TitanSpears.now(server));
        s.rite = null;
        TitanSpearLedger.Copy c = copyOf(p, s);
        if (c != null) sendState(p, WakingNet.SIGIL_OPEN, c, s.altar);
    }

    // ---- the tick -----------------------------------------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        if (SESSIONS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Session s : new ArrayList<>(SESSIONS.values())) {
            try {
                tick(s, server);
            } catch (RuntimeException e) {
                WakingWorld.LOGGER.error("a sigil session failed and was ended", e);
                end(s, server, false);
            }
        }
    }

    private static void tick(Session s, MinecraftServer server) {
        if (SESSIONS.get(s.player) != s) return;
        ServerPlayer p = TitanSpears.playerOf(server, s.player);
        ServerLevel level = server.getLevel(s.dim);
        if (p == null || p.hasDisconnected() || p.isRemoved() || !p.isAlive() || level == null || p.level() != level || !WakingConfig.sigilsEnabled()) {
            end(s, server, true);
            return;
        }
        if (altarProblem(level, s, true) != null) {
            end(s, server, false);
            return;
        }
        // the spear: still in the main hand, still this copy and token, still delivered to him
        ItemStack hand = p.getMainHandItem();
        TitanSpearLedger.Copy copy = hand.isEmpty() || !hand.is(WakingItems.TITAN_SPEAR.get()) ? null : TitanSpears.bound(hand, server);
        if (copy == null || copy.token() != s.token || !p.getUUID().equals(copy.holder()) || copy.state() != TitanSpearLedger.State.DELIVERED) {
            end(s, server, true);
            return;
        }
        if (p.distanceToSqr(Vec3.atCenterOf(s.altar)) > square(reach())) {
            end(s, server, true);
            return;
        }
        SigilRite.State r = s.rite;
        if (r == null) return;
        int age = r.step();
        if (r.committed()) {
            if (age >= SigilRite.TICKS) {
                s.rite = null;
                sendState(p, WakingNet.SIGIL_OPEN, copy, s.altar);
            }
            return;
        }
        if (riteBroken(p, level, s, r, hand)) {
            abortRite(s, p, server);
            return;
        }
        if (age == SigilRite.COMMIT) commit(s, p, level, copy, hand);
    }

    /** The guards of a running ritual: moved too far, left the ground, in a fluid, the sigil gone, an ability running. */
    private static boolean riteBroken(ServerPlayer p, ServerLevel level, Session s, SigilRite.State r, ItemStack hand) {
        if (p.position().distanceTo(r.start()) > WakingConfig.sigilRiteMaxMove()) return true;
        if (!p.onGround() || Slam.inWater(level, p) || Slam.inLava(level, p)) return true;
        if (busy(p, hand)) return true;
        if (r.isRelic()) return findRelic(p, r.offering() - SigilRite.FIRST_RELIC) == null;
        Element el = Element.byIndex(r.offering());
        return el == null || findSigil(p, el) == null;
    }

    /**
     * The commit, in one tick: every guard once more (an abort if any fails), the sigil found again, the ledger written and saved, one
     * sigil taken, the players saved. A failed ledger write consumes nothing. Then the effect for everybody near and the screen state.
     */
    private static void commit(Session s, ServerPlayer p, ServerLevel level, TitanSpearLedger.Copy copy, ItemStack hand) {
        MinecraftServer server = p.server;
        SigilRite.State r = s.rite;
        if (r.isRelic()) {
            commitRelic(s, p, level, copy, hand);
            return;
        }
        Element el = Element.byIndex(r.offering());
        ItemStack sigil = el == null ? null : findSigil(p, el);
        if (sigil == null || copy.sigils().has(el) || blockedAbove(level, s.altar)) {
            abortRite(s, p, server);
            return;
        }
        try {
            TitanSpears.socketSigil(server, copy, el, p);
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.error("the sigil of {} could not be written to the ledger: nothing was consumed", el.land(), e);
            abortRite(s, p, server);
            return;
        }
        r.markCommitted();
        sigil.shrink(1);
        try {
            server.getPlayerList().saveAll();
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.error("the players could not be saved after a sigil was bound", e);
        }
        TitanSpears.refreshState(hand, server);
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SOCKET_END, p.getId(), top(s.altar), p.position(), new int[]{el.ordinal(), copy.sigSocketed()},
                new int[0], level.random.nextLong()), 1 << el.ordinal());
        sendState(p, WakingNet.SIGIL_REFRESH, copy, s.altar);
        award(p);
    }

    /**
     * A relic's commit (round 3 plan 3.7), in the same one tick and the same order as an element's: the relic found again, not bound yet and
     * the altar clear (else an abort); the ledger written and saved ({@link TitanSpears#bindRelic}: a failed write consumes nothing); one
     * relic taken and the players saved; then the effect (no element mask: {@code ids[0]} says which relic) and the screen state.
     */
    private static void commitRelic(Session s, ServerPlayer p, ServerLevel level, TitanSpearLedger.Copy copy, ItemStack hand) {
        MinecraftServer server = p.server;
        SigilRite.State r = s.rite;
        int relic = r.offering() - SigilRite.FIRST_RELIC;
        ItemStack item = findRelic(p, relic);
        if (item == null || (copy.relics() & r.relicBit()) != 0 || blockedAbove(level, s.altar)) {
            abortRite(s, p, server);
            return;
        }
        try {
            TitanSpears.bindRelic(server, copy, relic, p);
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.error("relic {} could not be written to the ledger: nothing was consumed", relic, e);
            abortRite(s, p, server);
            return;
        }
        r.markCommitted();
        item.shrink(1);
        try {
            server.getPlayerList().saveAll();
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.error("the players could not be saved after a relic was bound", e);
        }
        TitanSpears.refreshState(hand, server);
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SOCKET_END, p.getId(), top(s.altar), p.position(),
                new int[]{r.offering(), copy.sigSocketed(), copy.relics()}, new int[0], level.random.nextLong()), 0);
        sendState(p, WakingNet.SIGIL_REFRESH, copy, s.altar);
        award(p);
    }

    /** The advancement {@code titan_spear_sealed}: no chat line (the advancement's own toast is the only sign). */
    private static void award(ServerPlayer p) {
        try {
            AdvancementHolder adv = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "titan_spear_sealed"));
            if (adv != null) p.getAdvancements().award(adv, "sealed");
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.info("the sealed advancement could not be awarded: {}", e.toString());
        }
    }

    // ---- the state to the screen --------------------------------------------------------------------------------------

    private static void sendState(ServerPlayer p, byte mode, TitanSpearLedger.Copy copy, BlockPos altar) {
        int socketed = copy == null ? 0 : copy.sigSocketed();
        int assign = copy == null ? 0 : copy.sigAssign();
        int unlocked = copy == null ? 0 : copy.unlocked();
        int relics = copy == null ? 0 : copy.relics();
        WakingNet.sendSigilState(p, new WakingNet.SigilState(mode, socketed, assign, unlocked, calmLeft(p), altar, relics));
    }

    // ---- events -------------------------------------------------------------------------------------------------------

    /** Damage to a holder: his session ends. */
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getNewDamage() > 0F) noteHurt(p);
    }

    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) end(s, p.server, true);
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) end(s, p.server, true);
        CALM.remove(p.getUUID());
        LAST_REQUEST.remove(p.getUUID());
        ABORT_UNTIL.remove(p.getUUID());
    }

    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s != null) end(s, p.server, true);
    }

    /** A server stop: sessions and rites are only memory, so they are dropped; nothing is sent. */
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }
}
