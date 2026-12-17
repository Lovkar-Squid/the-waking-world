package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.WakingItems;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What keeps the Titan's Void Spear single and whole (plan 2.9, 2.10), as {@code ritual.DragonEggGuard} does for the
 * egg: a dropped spear cannot burn, blow up or despawn; a mob that picks one up drops it at once; a copy that
 * leaves the world is written down as LOST; and every 100 ticks a scan of the online players' inventories finds
 * a copy that exists twice (a creative clone, a crash duplicate).
 */
public final class SpearGuard {
    private SpearGuard() {
    }

    /** The scan runs this often, on a limited server. */
    public static final int SCAN_INTERVAL = 100;

    /** Test seam: the warnings this class logged (the text, one per line). Bounded. */
    public static final Deque<String> WARN_LOG = new ArrayDeque<>();
    private static final int WARN_LOG_MAX = 64;

    /** Who swung a sweeping spear, and in which game tick (set by {@link #onSweep}, read once by the item's hit effect). */
    private static final Map<UUID, Long> SWEEPS = new HashMap<>();

    static boolean isSpear(ItemStack stack) {
        return !stack.isEmpty() && stack.is(WakingItems.TITAN_SPEAR.get());
    }

    private static void warn(String text) {
        WakingWorld.LOGGER.warn(text);
        WARN_LOG.addLast(text);
        while (WARN_LOG.size() > WARN_LOG_MAX) WARN_LOG.removeFirst();
    }

    // ---- a dropped spear ---------------------------------------------------------------------------------

    /** A spear that joins the world as an item entity (a drop, a loaded chunk) cannot be hurt and never despawns. */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof ItemEntity item) || !isSpear(item.getItem())) return;
        item.setInvulnerable(true);
        item.setUnlimitedLifetime();
    }

    // ---- a mob holding one -------------------------------------------------------------------------------

    /**
     * No non-player can keep a spear (a zombie with an empty hand, a fox: they pick up anything; an armour stand,
     * which the scan never sees and which can be pushed into the void): it is dropped at once, protected, as the
     * very same stack. The owner is the copy's, or nobody's for a stack the ledger does not know.
     */
    public static void onEquipmentChange(LivingEquipmentChangeEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob instanceof Player || !(mob.level() instanceof ServerLevel level)) return;
        ItemStack held = event.getTo();
        if (!isSpear(held)) return;
        mob.setItemSlot(event.getSlot(), ItemStack.EMPTY);
        UUID owner = null;
        SpearMark m = held.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (m != null) {
            TitanSpearLedger.Copy c = TitanSpearLedger.get(level.getServer()).copy(m.limited(), m.n());
            if (c != null) owner = c.owner();
        }
        TitanSpears.dropProtected(level, mob.position(), held, owner);
    }

    // ---- a copy that is gone -----------------------------------------------------------------------------

    /**
     * An item entity, or a thrown spear, with the current copy's stack leaves the world for good (killed, discarded by
     * a command or another mod): the copy is LOST, with where and when, and the operator is told in the log. A chunk
     * unloading, a dimension change, a pickup and every hand-off (which empty the stack first) never count.
     */
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ItemStack stack;
        Entity.RemovalReason why;
        if (event.getEntity() instanceof ItemEntity item) {
            stack = item.getItem();
            why = item.getRemovalReason();
        } else if (event.getEntity() instanceof ThrownTitanSpear thrown) {
            // the thrown spear sets its own stack to EMPTY before every hand-off, so only a removal from outside counts
            stack = thrown.getStack();
            why = thrown.getRemovalReason();
        } else {
            return;
        }
        if (!isSpear(stack)) return;
        if (why == null || why == Entity.RemovalReason.UNLOADED_TO_CHUNK || why == Entity.RemovalReason.UNLOADED_WITH_PLAYER
                || why == Entity.RemovalReason.CHANGED_DIMENSION) return;
        lose(level, stack, event.getEntity().blockPosition(), why);
    }

    /** Writes a copy down as LOST when this stack is its current one. Shared with the thrown spear. */
    static void lose(ServerLevel level, ItemStack stack, net.minecraft.core.BlockPos pos, Entity.RemovalReason why) {
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (m == null) return;
        MinecraftServer server = level.getServer();
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(m.limited(), m.n());
        if (c == null || c.token() != m.token() || c.state() == TitanSpearLedger.State.LOST) return;
        ledger.markLost(c, pos, level.dimension().location().toString(), server.overworld().getGameTime());
        TitanSpears.saveNow(server);
        warn("titan spear " + c.label() + " is lost at " + pos.toShortString() + " in " + level.dimension().location()
                + " (" + why + "); reissue it with /wakingworld titanspear reissue");
    }

    // ---- the sweep (read by the item's hit effect) -----------------------------------------------------------

    /**
     * Remembers that this player's attack in this tick is a sweep, once the other mods have had their say. Server
     * side only: in singleplayer the client's own attack fires this event too, on the client thread.
     */
    public static void onSweep(SweepAttackEvent event) {
        if (event.getEntity().level().isClientSide() || event.isCanceled() || !event.isSweeping()
                || !isSpear(event.getEntity().getMainHandItem())) return;
        SWEEPS.put(event.getEntity().getUUID(), event.getEntity().level().getGameTime());
    }

    /** True once if this attacker's hit in this tick is a sweep. */
    public static boolean takeSweep(Entity attacker, long gameTime) {
        Long at = SWEEPS.remove(attacker.getUUID());
        return at != null && at == gameTime;
    }

    // ---- the scan (plan 2.10) ----------------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % SCAN_INTERVAL != 0 || !TitanSpears.limited(server)) return;
        scan(server, server.getPlayerList().getPlayers());
    }

    private record Found(ServerPlayer holder, ItemStack stack) {
    }

    /**
     * One pass over these players' inventories (main, armour, offhand), for each limited copy's stacks that carry
     * its current token:
     * <ul>
     *   <li>two or more in one inventory: the extras are removed;</li>
     *   <li>in two or more inventories: one is a clone. The last seen holder keeps theirs (the first found if
     *       neither is the last seen holder), the copy's token is rotated for that stack, so the others are stale
     *       and become HOLLOW_STALE, and the copy is flagged for {@code list};</li>
     *   <li>in one place: that holder and the time are written down (a LOST copy is DELIVERED again).</li>
     * </ul>
     * A hand-over is never flagged: it is never in two places in one pass.
     */
    public static void scan(MinecraftServer server, Collection<ServerPlayer> players) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        long now = server.overworld().getGameTime();
        Map<TitanSpearLedger.Key, List<Found>> byCopy = new LinkedHashMap<>();
        for (ServerPlayer player : players) {
            Inventory inv = player.getInventory();
            Map<TitanSpearLedger.Key, Boolean> mine = new HashMap<>();
            for (int slot = 0; slot < inv.getContainerSize(); slot++) {
                ItemStack stack = inv.getItem(slot);
                if (!isSpear(stack)) continue;
                SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
                if (m == null || !m.limited()) continue;
                TitanSpearLedger.Copy c = ledger.copy(true, m.n());
                if (c == null || c.token() != m.token()) continue;
                if (mine.put(c.key(), Boolean.TRUE) != null) {
                    inv.setItem(slot, ItemStack.EMPTY);
                    warn("titan spear " + c.label() + " was in " + player.getGameProfile().getName() + "'s inventory twice: the extra is removed");
                    continue;
                }
                byCopy.computeIfAbsent(c.key(), k -> new ArrayList<>()).add(new Found(player, stack));
            }
        }
        boolean changed = false;
        for (Map.Entry<TitanSpearLedger.Key, List<Found>> e : byCopy.entrySet()) {
            TitanSpearLedger.Copy c = ledger.copy(e.getKey().limited(), e.getKey().n());
            List<Found> found = e.getValue();
            Found keep = found.get(0);
            for (Found f : found) {
                if (f.holder.getUUID().equals(c.lastSeenHolder())) keep = f;
            }
            if (found.size() > 1) {
                long token = ledger.rotate(c.limited(), c.n());
                SpearMark m = keep.stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
                keep.stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), m.withToken(token));
                ledger.markClone(c);
                StringBuilder names = new StringBuilder();
                for (Found f : found) names.append(names.length() > 0 ? ", " : "").append(f.holder.getGameProfile().getName());
                warn("titan spear " + c.label() + " was found in " + found.size() + " inventories at once (" + names + "): it stays with "
                        + keep.holder.getGameProfile().getName() + ", the others are hollow now");
                for (Found f : found) TitanSpears.refreshState(f.stack, server);
                changed = true;
            }
            boolean wasLost = c.state() == TitanSpearLedger.State.LOST;
            ledger.markSeen(c, keep.holder.getUUID(), keep.holder.getGameProfile().getName(), now);
            if (wasLost) {
                WakingWorld.LOGGER.info("titan spear {} is back: seen with {}", c.label(), keep.holder.getGameProfile().getName());
                changed = true;
            }
        }
        if (changed) TitanSpears.saveNow(server);
    }
}
