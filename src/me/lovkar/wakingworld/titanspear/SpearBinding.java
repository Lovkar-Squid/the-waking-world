package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Where the lying spears are (plan 2 section 8.1, 8.2): which loaded entity lies for which copy, when it last ticked, and the
 * ledger's own check for a lying spear nobody can see tick - its chunk unloaded, or loaded but no longer ticking (chunks
 * between simulation and view distance keep their entities but stop ticking them).
 *
 * <ul>
 *   <li>{@link #LIVE}: copy -> the lying entity that holds it and the server tick of its last own tick. Only lying entities
 *       are in it; one that unloads keeps its entry (without the entity) so its last tick is remembered.</li>
 *   <li>The queue: lying spears that must be spawned at the end of the tick, because the item they replace came out of a
 *       chunk that was loading.</li>
 *   <li>The ledger tick, every 20 ticks: a lying copy whose entity has not ticked for more than 40 ticks, while its holder
 *       is online, alive and far away (another dimension, or farther than {@code spearRecallDistance}), is sent home
 *       ({@link TitanSpears#remint}).</li>
 *   <li>{@link #FLIGHT} (round 3 plan 3.1): copy -> the thrown (not lying) spear in the air and the server tick of its last own tick. A
 *       charged rift can open at the edge of the ticking area; if its chunk then drops to loaded-only the entity simply stops ticking and no
 *       leave event fires. The ledger tick sends every copy whose entry is older than {@link #STALE_THROWN} ticks home to its holder (or
 *       parks it as a lying copy where it froze when he is not here). No chunk ticket is added and no chunk loaded.</li>
 * </ul>
 */
public final class SpearBinding {
    private SpearBinding() {
    }

    /** The ledger tick runs this often. */
    public static final int LEDGER_INTERVAL = 20;
    /** A lying entity that has not ticked for longer than this is not there as far as the ledger tick is concerned. */
    public static final int STALE_TICKS = 40;
    /** A thrown spear in the air whose entity has not ticked for longer than this many ticks is sent home by the ledger tick (round 3). */
    public static final int STALE_THROWN = 100;
    /** At most this many queued lying spears are spawned in one tick. */
    public static final int DRAIN_PER_TICK = 16;

    /** The loaded lying entity of a copy and the server tick ({@code getTickCount()}) of its last own tick. */
    public static final class Live {
        /** The entity, or null once it unloaded. */
        public ThrownTitanSpear entity;
        public long lastTick;

        Live(ThrownTitanSpear entity, long lastTick) {
            this.entity = entity;
            this.lastTick = lastTick;
        }
    }

    public static final Map<TitanSpearLedger.Key, Live> LIVE = new HashMap<>();

    /** The thrown spear of a copy that is in the air, and the server tick of its last own tick. */
    public static final Map<TitanSpearLedger.Key, Live> FLIGHT = new HashMap<>();

    /** The key of the copy a stack carries, or null for a stack with no mark (a plain item, a test stack). */
    private static TitanSpearLedger.Key keyOf(ItemStack stack) {
        SpearMark m = stack == null || stack.isEmpty() ? null : stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return m == null ? null : new TitanSpearLedger.Key(m.limited(), m.n());
    }

    /** A thrown spear in the air ticked: its copy's entry holds it, with this tick. */
    public static void touchFlight(ItemStack stack, ThrownTitanSpear entity, long tick) {
        TitanSpearLedger.Key key = keyOf(stack);
        if (key == null) return;
        Live live = FLIGHT.get(key);
        if (live == null) {
            FLIGHT.put(key, new Live(entity, tick));
        } else {
            live.entity = entity;
            live.lastTick = tick;
        }
    }

    /** A thrown spear is caught, lies down, goes home or is dropped: its flight entry goes. */
    public static void forgetFlight(ThrownTitanSpear entity) {
        FLIGHT.values().removeIf(live -> live.entity == entity);
    }

    /** Test seam: ages a flight's last tick, as if its entity had stopped ticking. */
    public static void setFlightLastTickForTest(TitanSpearLedger.Key key, long tick) {
        Live live = FLIGHT.get(key);
        if (live != null) live.lastTick = tick;
    }

    /** A lying spear to spawn at the end of the tick: where, how it moved, its stack and its pickup delay. */
    private record Lay(ResourceKey<Level> dim, Vec3 pos, Vec3 motion, ItemStack stack, int pickupDelay) {
    }

    private static final Deque<Lay> QUEUE = new ArrayDeque<>();

    /**
     * A lying entity ticked: it holds the copy's entry now. False when a different lying entity, still in the world, already
     * holds it - then this one is a clone.
     */
    public static boolean touch(TitanSpearLedger.Key key, ThrownTitanSpear entity, long tick) {
        Live live = LIVE.get(key);
        if (live == null) {
            LIVE.put(key, new Live(entity, tick));
            return true;
        }
        ThrownTitanSpear other = live.entity;
        if (other != null && other != entity && !other.isRemoved() && other.state() == ThrownTitanSpear.State.LYING) return false;
        live.entity = entity;
        live.lastTick = tick;
        return true;
    }

    /** An entity leaves (unloads, is picked up, flies home): its entry keeps the last tick but no longer the entity. */
    public static void forget(ThrownTitanSpear entity) {
        for (Live live : LIVE.values()) if (live.entity == entity) live.entity = null;
    }

    /** A copy no longer lies anywhere (it was sent home): its entry goes. */
    public static void forget(TitanSpearLedger.Key key) {
        LIVE.remove(key);
    }

    /** Test seam: ages a copy's last tick, as if its entity had stopped ticking. */
    public static void setLastTickForTest(TitanSpearLedger.Key key, long tick) {
        Live live = LIVE.get(key);
        if (live == null) LIVE.put(key, new Live(null, tick));
        else live.lastTick = tick;
    }

    /** A lying spear to spawn at the end of this tick (its ledger half is done already). */
    public static void queueLay(ServerLevel level, Vec3 pos, Vec3 motion, ItemStack stack, int pickupDelay) {
        QUEUE.addLast(new Lay(level.dimension(), pos, motion == null ? Vec3.ZERO : motion, stack, pickupDelay));
    }

    /** End of every server tick: spawns what is queued, and every {@link #LEDGER_INTERVAL} ticks runs the ledger tick. */
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        drain(server);
        if (server.getTickCount() % LEDGER_INTERVAL == 0 && server.overworld().tickRateManager().runsNormally()) ledgerTick(server);
    }

    /**
     * Spawns up to {@link #DRAIN_PER_TICK} queued lying spears. One whose stack went stale in the meantime is dropped; one
     * whose chunk is gone again goes home to its holder instead.
     */
    private static void drain(MinecraftServer server) {
        for (int i = 0; i < DRAIN_PER_TICK && !QUEUE.isEmpty(); i++) {
            Lay lay = QUEUE.pollFirst();
            TitanSpearLedger.Copy c = TitanSpears.bound(lay.stack(), server);
            if (c == null) continue;
            ServerLevel level = server.getLevel(lay.dim());
            if (level == null || !level.isLoaded(BlockPos.containing(lay.pos()))) {
                TitanSpears.remint(server, c, lay.stack());
                continue;
            }
            ThrownTitanSpear spear = ThrownTitanSpear.lying(level, TitanSpears.safeGround(level, lay.pos()), lay.stack(), lay.pickupDelay());
            if (lay.motion().lengthSqr() > 0) spear.toss(lay.motion());
        }
    }

    /**
     * The ledger's check of the lying spears (plan 2 section 8.2), run every {@link #LEDGER_INTERVAL} ticks while the game
     * runs normally. A DELIVERED lying copy with no entry gets one now (a grace period); one whose entity has not ticked for
     * more than {@link #STALE_TICKS} ticks, with its holder online, alive, not a spectator and in another dimension or farther
     * than {@code spearRecallDistance} from where it lies, is sent home from its last stack if the entity is still loaded,
     * else from the stored snapshot. Entries of copies that no longer lie are dropped. Returns how many were sent home.
     */
    public static int ledgerTick(MinecraftServer server) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        long now = server.getTickCount();
        int distance = WakingConfig.spearRecallDistance();
        int sent = 0;
        recoverFlights(server, now);
        for (Iterator<Map.Entry<TitanSpearLedger.Key, Live>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            TitanSpearLedger.Key key = it.next().getKey();
            TitanSpearLedger.Copy c = ledger.copy(key.limited(), key.n());
            if (c == null || c.state() != TitanSpearLedger.State.DELIVERED || !c.lying()) it.remove();
        }
        for (TitanSpearLedger.Copy c : ledger.copies()) {
            if (c.state() != TitanSpearLedger.State.DELIVERED || !c.lying()) continue;
            Live live = LIVE.get(c.key());
            if (live == null) {
                LIVE.put(c.key(), new Live(null, now));
                continue;
            }
            if (now - live.lastTick <= STALE_TICKS || distance <= 0) continue;
            ServerPlayer holder = TitanSpears.playerOf(server, c.holder());
            if (holder == null || !holder.isAlive() || holder.hasDisconnected() || holder.isSpectator()) continue;
            boolean far = !holder.level().dimension().location().toString().equals(c.lyingDim())
                    || holder.blockPosition().distSqr(c.lyingPos()) > (double) distance * distance;
            if (!far) continue;
            ItemStack stack = live.entity != null && !live.entity.isRemoved() ? live.entity.getStack() : null;
            WakingWorld.LOGGER.info("titan spear {} lies unseen for {} ticks and {} is far away: it goes back to him", c.label(),
                    now - live.lastTick, holder.getGameProfile().getName());
            TitanSpears.remint(server, c, stack);
            sent++;
        }
        return sent;
    }

    /**
     * The thrown spears in the air that have not ticked for more than {@link #STALE_THROWN} ticks (their chunk stopped being ticked while the
     * entity stayed loaded): the copy goes home to its holder when he is online and alive, else it is parked as a lying copy where it froze. The
     * entity's stack is set to EMPTY first, so that the leave handler counts no loss, and the entity is discarded. An entry whose entity is gone
     * (removed, unloaded - the leave handler has parked it - or lying) is dropped. Returns how many were recovered.
     */
    static int recoverFlights(MinecraftServer server, long now) {
        int recovered = 0;
        for (Iterator<Map.Entry<TitanSpearLedger.Key, Live>> it = FLIGHT.entrySet().iterator(); it.hasNext(); ) {
            Live live = it.next().getValue();
            ThrownTitanSpear e = live.entity;
            if (e == null || e.isRemoved() || e.state() == ThrownTitanSpear.State.LYING || !(e.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            if (now - live.lastTick <= STALE_THROWN) continue;
            it.remove();
            ItemStack stack = e.getStack();
            TitanSpearLedger.Copy c = TitanSpears.bound(stack, server);
            e.setStack(ItemStack.EMPTY);                                          // before the discard: the leave handler must not count it lost
            if (c != null) {
                ServerPlayer holder = TitanSpears.playerOf(server, c.holder());
                WakingWorld.LOGGER.info("titan spear {} froze in the air at {} ({} ticks unseen): it goes back to him", c.label(),
                        e.blockPosition().toShortString(), now - live.lastTick);
                if (holder != null && holder.isAlive() && !holder.hasDisconnected() && !holder.isRemoved()) TitanSpears.remint(server, c, stack);
                else SpearGuard.parkInFlight(level, e, stack);
            } else {
                WakingWorld.LOGGER.info("a titan spear no longer bound in the ledger froze in the air at {} ({} ticks unseen): it is dropped",
                        e.blockPosition().toShortString(), now - live.lastTick);
            }
            e.discard();
            recovered++;
        }
        return recovered;
    }

    /** The server stopped: no entity, level or stack is held on to. */
    public static void onServerStopped(ServerStoppedEvent event) {
        FLIGHT.clear();
        LIVE.clear();
        QUEUE.clear();
    }
}
