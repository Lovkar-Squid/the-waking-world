package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.WakingItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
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
 *
 * <p>Round 2 (plan 2 section 8) binds a working copy to its holder: it never lies as an item entity (it becomes a lying
 * spear), a death sends it home instead of dropping it, and it slips out of anybody else's inventory back to him.</p>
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

    /** A warning in the log, remembered for the probes. */
    public static void warn(String text) {
        WakingWorld.LOGGER.warn(text);
        WARN_LOG.addLast(text);
        while (WARN_LOG.size() > WARN_LOG_MAX) WARN_LOG.removeFirst();
    }

    // ---- a dropped spear ---------------------------------------------------------------------------------

    /**
     * A spear that joins the world as an item entity (a Q drop, a broken frame or chest, a dispenser, an overflow, an old
     * chunk). A working copy never does (plan 2 section 8.1): the item is refused and a lying spear lies there instead, with
     * the item's motion, and a 40-tick pickup delay when somebody threw it. From a chunk that is loading only the ledger half
     * runs now; the lying spear is spawned at the end of the tick. Any other spear item (unmarked, stale or hollow) stays an
     * item that cannot be hurt and never despawns. Runs first (HIGHEST), before any mod can take the item.
     */
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ItemEntity item) || !isSpear(item.getItem())) return;
        ItemStack stack = item.getItem();
        if (TitanSpears.bound(stack, level.getServer()) != null) {
            int delay = item.getOwner() != null ? TitanSpears.TOSS_DELAY : 0;
            Vec3 motion = item.getDeltaMovement();
            if (event.loadedFromDisk()) {
                if (TitanSpears.bindLying(level.getServer(), stack, item.blockPosition(), level.dimension().location().toString()) != null) {
                    event.setCanceled(true);
                    SpearBinding.queueLay(level, item.position(), motion, stack, delay);
                    return;
                }
            } else {
                event.setCanceled(true);
                ThrownTitanSpear lying = TitanSpears.layDown(level, item.position(), stack, delay);
                if (lying != null) {
                    lying.toss(motion);
                    return;
                }
                event.setCanceled(false);
            }
        }
        item.setInvulnerable(true);
        item.setUnlimitedLifetime();
    }

    // ---- a mob holding one -------------------------------------------------------------------------------

    /**
     * No non-player can keep a spear (a zombie with an empty hand, a fox: they pick up anything; an armour stand,
     * which the scan never sees and which can be pushed into the void): it is put down at once, as the very same
     * stack - a working copy as a lying spear only its holder takes, anything else as a protected item for the copy's
     * holder, or for anybody when the ledger does not know the stack.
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
            if (c != null) owner = c.holder();
        }
        TitanSpears.dropProtected(level, mob.position(), held, owner);
    }

    // ---- a copy that is gone -----------------------------------------------------------------------------

    /**
     * An item entity, or a thrown spear, with the current copy's stack leaves the world for good (killed, discarded by
     * a command or another mod): the copy is LOST, with where and when, and the operator is told in the log. A chunk
     * unloading, a dimension change, a pickup and every hand-off (which empty the stack first) never count. A thrown spear
     * still in the air that goes with its chunk is parked in the ledger as a lying copy ({@link #parkInFlight}).
     *
     * <p>A chunk that unloads fires this event once, when its entities stop being tracked, and then with no removal reason yet
     * (the UNLOADED_TO_CHUNK removal comes later and fires nothing more); so does an entity that moves into a section that is
     * not loaded. Both are an unload here.</p>
     */
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ItemStack stack;
        Entity.RemovalReason why;
        if (event.getEntity() instanceof ItemEntity item) {
            stack = item.getItem();
            why = item.getRemovalReason();
        } else if (event.getEntity() instanceof ThrownTitanSpear thrown) {
            // a lying spear that unloads keeps its last tick for the ledger tick, but no longer its entity
            SpearBinding.forget(thrown);
            // the thrown spear sets its own stack to EMPTY before every hand-off, so only a removal from outside counts
            stack = thrown.getStack();
            why = thrown.getRemovalReason();
            if (isSpear(stack) && unloads(why) && thrown.state() != ThrownTitanSpear.State.LYING) {
                parkInFlight(level, thrown, stack);
                return;
            }
        } else {
            return;
        }
        if (!isSpear(stack)) return;
        if (unloads(why) || why == Entity.RemovalReason.CHANGED_DIMENSION) return;
        lose(level, stack, event.getEntity().blockPosition(), why);
    }

    /** The entity leaves with its chunk (or into one that is not loaded), and will be back when that chunk is. */
    private static boolean unloads(Entity.RemovalReason why) {
        return why == null || why == Entity.RemovalReason.UNLOADED_TO_CHUNK || why == Entity.RemovalReason.UNLOADED_WITH_PLAYER;
    }

    /**
     * A thrown spear still in the air (flying, in its rift, on its way home) leaves with its chunk: from now on nothing ticks
     * it, so for the ledger it is a lying copy where it stopped - its snapshot taken and the record saved at once, its token
     * left as it is. The ledger tick then sends the copy home to its holder from that snapshot once he is away from the spot
     * (plan 2 section 8.2), which leaves the saved entity stale: loaded again, it turns into a hollow drop. If its chunk comes
     * back first, the spear carries on and lets go of the lying record itself. Nothing for a stack that is not a working copy.
     */
    static void parkInFlight(ServerLevel level, ThrownTitanSpear thrown, ItemStack stack) {
        MinecraftServer server = level.getServer();
        TitanSpearLedger.Copy c = TitanSpears.bound(stack, server);
        if (c == null) return;
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        ledger.setSnapshot(c, TitanSpears.snapshotOf(stack, server.registryAccess()));
        ledger.markLying(c, thrown.blockPosition(), level.dimension().location().toString(), TitanSpears.now(server));
        TitanSpears.saveNow(server);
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

    // ---- death and wrong hands (plan 2 section 8.3, 8.4) ------------------------------------------------------------

    /**
     * A player dies with keepInventory off: every working copy in his inventory is taken out before anything drops and goes
     * home to its holder from that very stack ({@link TitanSpears#remint}) - back after the respawn. Runs first (HIGHEST),
     * before graves and drops; if another mod cancels the death, the delivery tick gives it back within 20 ticks.
     */
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) return;
        if (level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
        MinecraftServer server = level.getServer();
        Inventory inv = player.getInventory();
        for (int slot = 0; slot < inv.getContainerSize(); slot++) {
            ItemStack stack = inv.getItem(slot);
            TitanSpearLedger.Copy c = TitanSpears.bound(stack, server);
            if (c == null) continue;
            inv.setItem(slot, ItemStack.EMPTY);
            WakingWorld.LOGGER.info("titan spear {} leaves {} at death", c.label(), player.getGameProfile().getName());
            TitanSpears.remint(server, c, stack);
        }
    }

    /**
     * A working copy in the inventory of somebody who is not its holder (plan 2 section 8.4: theft, PvP loot, a smuggled
     * sale) leaves it: the carrier is told whose it is, and it goes to the holder - into his inventory with the arrive
     * effect when he is online and alive (at his feet when it is full), else home by remint from this very stack. The stack
     * is found by identity in the carrier's inventory; nothing happens if it is not there. True when it was taken.
     */
    public static boolean wrongHands(ServerPlayer carrier, ItemStack stack) {
        MinecraftServer server = carrier.server;
        TitanSpearLedger.Copy c = TitanSpears.bound(stack, server);
        if (c == null || carrier.getUUID().equals(c.holder())) return false;
        Inventory inv = carrier.getInventory();
        int slot = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i) == stack) {
                slot = i;
                break;
            }
        }
        if (slot < 0) return false;
        inv.setItem(slot, ItemStack.EMPTY);
        String name = c.holderName().isEmpty() ? c.holder().toString() : c.holderName();
        TitanSpears.note("chat.wakingworld.titan_spear.bound_elsewhere");
        carrier.sendSystemMessage(Component.translatable("chat.wakingworld.titan_spear.bound_elsewhere", name).withStyle(ChatFormatting.GRAY));
        WakingWorld.LOGGER.info("titan spear {} was in {}'s inventory: it goes back to {}", c.label(), carrier.getGameProfile().getName(), name);
        ServerPlayer holder = TitanSpears.playerOf(server, c.holder());
        if (holder != null && holder.isAlive() && !holder.hasDisconnected() && !holder.isSpectator()) {
            Vec3 from = holder.level() == carrier.level() ? carrier.position() : null;
            TitanSpears.giveBack(holder, stack, -1);
            TitanSpears.arrive(holder, from);
        } else {
            TitanSpears.remint(server, c, stack);
        }
        return true;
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
     *   <li>in two or more inventories: one is a clone. The copy's holder keeps theirs, else the last seen holder (the
     *       first found if neither has one), the copy's token is rotated for that stack, so the others are stale
     *       and become HOLLOW_STALE, and the copy is flagged for {@code list};</li>
     *   <li>the stack kept is in somebody else's inventory than its holder's: it goes to the holder ({@link #wrongHands});</li>
     *   <li>with its holder: he and the time are written down (a LOST copy is DELIVERED again), the copy no longer lies
     *       anywhere, and its snapshot follows the stack (an enchantment, a new name) - saved when it changed.</li>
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
            for (Found f : found) {
                if (f.holder.getUUID().equals(c.holder())) keep = f;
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
            if (!keep.holder.getUUID().equals(c.holder())) {
                if (wrongHands(keep.holder, keep.stack)) changed = true;
                continue;
            }
            boolean wasLost = c.state() == TitanSpearLedger.State.LOST;
            ledger.markSeen(c, keep.holder.getUUID(), keep.holder.getGameProfile().getName(), now);
            if (wasLost) {
                WakingWorld.LOGGER.info("titan spear {} is back: seen with {}", c.label(), keep.holder.getGameProfile().getName());
                changed = true;
            }
            if (c.lying()) {
                ledger.clearLying(c);
                changed = true;
            }
            net.minecraft.nbt.CompoundTag snapshot = TitanSpears.snapshotOf(keep.stack, server.registryAccess());
            if (!java.util.Objects.equals(snapshot, c.snapshot())) {
                ledger.setSnapshot(c, snapshot);
                changed = true;
            }
        }
        if (changed) TitanSpears.saveNow(server);
    }
}
