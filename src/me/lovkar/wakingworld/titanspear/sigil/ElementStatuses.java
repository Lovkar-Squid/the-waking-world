package me.lovkar.wakingworld.titanspear.sigil;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The statuses the elements put on a target (sigil plan 2, 7): Root and Freeze (one hold), Chill, Soaked, Dusted and Cracked. They are
 * held here, in server memory, and ticked once a server tick. Root and Chill are transient attribute modifiers with fixed ids, so they
 * are never saved and never stack; they are taken off when they run out, when the target dies, changes dimension or logs out, and when
 * the server stops. Nothing here ever puts a status on a colossus part or on a {@code BURST_ONLY} target: the callers decide who gets one.
 *
 * <p>Against players the same statuses are the soft versions: a hold is a speed cut of 60 % (no zeroed velocity), a root is half as
 * long and at most a second, a freeze is 0.75 seconds, a Chill stack is 10 %, and Dusted is a short Blindness at most once in 8 seconds.</p>
 */
public final class ElementStatuses {
    private ElementStatuses() {
    }

    private static final ResourceLocation ROOT_ID = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "spear_root");
    private static final ResourceLocation CHILL_ID = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "spear_chill");
    private static final ResourceLocation DUST_ID = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "spear_dusted");

    /** What one target carries. All times are overworld game time. */
    private static final class Status {
        final LivingEntity entity;
        boolean freeze;
        long holdEnd;
        long holdImmuneUntil;
        int chill;
        long chillEnd;
        long soakedEnd;
        long dustedEnd;
        long blindNext;

        Status(LivingEntity entity) {
            this.entity = entity;
        }

        boolean holding(long now) {
            return holdEnd > now;
        }

        boolean idle(long now) {
            return !holding(now) && chill == 0 && soakedEnd <= now && dustedEnd <= now && holdImmuneUntil <= now && blindNext <= now;
        }
    }

    private static final Map<UUID, Status> ACTIVE = new HashMap<>();

    /** Cracked: who is cracked by whom, until when. The key is target then holder. */
    private record CrackKey(UUID target, UUID holder) {
    }

    private static final Map<CrackKey, Long> CRACKED = new HashMap<>();

    private static Status status(LivingEntity e) {
        return ACTIVE.computeIfAbsent(e.getUUID(), k -> new Status(e));
    }

    private static long now(LivingEntity e) {
        return e.level().getServer() == null ? 0L : TitanSpears.now(e.level().getServer());
    }

    // ---- applying --------------------------------------------------------------------------------------------

    /**
     * Earth's root: holds {@code e} for {@code seconds} (refreshing, never stacking). False when the target is still ignoring holds after
     * one ended. A player is held softer and shorter.
     */
    public static boolean root(LivingEntity e, double seconds) {
        long now = now(e);
        Status st = status(e);
        if (st.holdImmuneUntil > now) return false;
        int ticks = e instanceof Player ? ElementTable.pvpRootTicks(seconds, WakingConfig.spearElementPvpControlScale()) : (int) Math.round(seconds * 20.0);
        if (ticks <= 0) return false;
        hold(e, st, now, ticks, false);
        return true;
    }

    private static void hold(LivingEntity e, Status st, long now, int ticks, boolean freeze) {
        if (!st.holding(now)) st.freeze = false;
        st.freeze |= freeze;
        st.holdEnd = Math.max(st.holdEnd, now + ticks);
        double amount = e instanceof Player ? ElementTable.PVP_HOLD_SLOW : -1.0;
        setModifier(e, Attributes.MOVEMENT_SPEED, ROOT_ID, amount);
    }

    /** What a Chill application came to: the stacks the target has now and whether they froze it. */
    public record ChillResult(int stacks, boolean froze) {
    }

    /**
     * Ice's Chill: {@code stacks} more (each slows 15 %, 10 % for a player, for 5 seconds, refreshed by each). Three freeze the target
     * for 1.5 seconds (0.75 for a player) and clear the stacks. While the target ignores holds, Chill waits at 2.
     */
    public static ChillResult chill(LivingEntity e, int stacks) {
        long now = now(e);
        Status st = status(e);
        if (st.chillEnd <= now) st.chill = 0;
        int cap = st.holdImmuneUntil > now ? ElementTable.FREEZE_AT - 1 : ElementTable.FREEZE_AT;
        st.chill = Math.min(cap, st.chill + Math.max(0, stacks));
        st.chillEnd = now + ElementTable.CHILL_TICKS;
        if (st.chill >= ElementTable.FREEZE_AT && st.holdImmuneUntil <= now) {
            st.chill = 0;
            removeModifier(e, Attributes.MOVEMENT_SPEED, CHILL_ID);
            hold(e, st, now, e instanceof Player ? ElementTable.PVP_FREEZE_TICKS : ElementTable.FREEZE_TICKS, true);
            return new ChillResult(0, true);
        }
        double per = e instanceof Player ? ElementTable.CHILL_SLOW_PLAYER : ElementTable.CHILL_SLOW;
        setModifier(e, Attributes.MOVEMENT_SPEED, CHILL_ID, -per * st.chill);
        return new ChillResult(st.chill, false);
    }

    /** Sea's Soaked: for 5 seconds. */
    public static void soak(LivingEntity e) {
        status(e).soakedEnd = now(e) + ElementTable.SOAKED_TICKS;
    }

    /**
     * Sand's Dusted for {@code seconds}: a mob's follow range drops to 3 blocks; a player is blinded for half a second, at most once in 8.
     * Returns whether it landed (a player blinded too recently takes none).
     */
    public static boolean dust(LivingEntity e, double seconds) {
        long now = now(e);
        Status st = status(e);
        if (e instanceof Player) {
            if (st.blindNext > now) return false;
            st.blindNext = now + ElementTable.BLIND_GAP;
            e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ElementTable.BLIND_TICKS, 0, true, false));
            st.dustedEnd = now + ElementTable.BLIND_TICKS;
            return true;
        }
        AttributeInstance follow = e.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) {
            double delta = 3.0 - follow.getBaseValue();
            if (delta < 0) {
                follow.removeModifier(DUST_ID);
                follow.addTransientModifier(new AttributeModifier(DUST_ID, delta, AttributeModifier.Operation.ADD_VALUE));
            }
        }
        st.dustedEnd = Math.max(st.dustedEnd, now + Math.round(seconds * 20.0));
        return true;
    }

    /**
     * Stone's Cracked: {@code holder}'s spear hits take more on {@code target} for {@code seconds}. Never on a target that is dead or
     * gone: the hit that killed it has already cleared its statuses on death, and a player keeps his id through a respawn, so a crack
     * put on afterwards would wait for him.
     */
    public static void crack(LivingEntity target, UUID holder, double seconds) {
        if (target.isRemoved() || !target.isAlive()) return;
        CRACKED.put(new CrackKey(target.getUUID(), holder), now(target) + Math.round(seconds * 20.0));
    }

    /** The factor Cracked puts on {@code holder}'s next hit on {@code target}: 1.12 (1.08 on a player), or 1. */
    public static float crackFactor(LivingEntity target, UUID holder) {
        Long end = CRACKED.get(new CrackKey(target.getUUID(), holder));
        if (end == null || end <= now(target)) return 1F;
        return target instanceof Player ? ElementTable.CRACK_PLAYER : ElementTable.CRACK;
    }

    /** Shatter: breaks the freeze (it ends now, and the target ignores the next hold for a while). */
    public static void consumeFreeze(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        if (st == null || !isFrozen(e)) return;
        endHold(st, now(e));
    }

    // ---- reading ---------------------------------------------------------------------------------------------

    public static boolean isHeld(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.holding(now(e));
    }

    public static boolean isRooted(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.holding(now(e)) && !st.freeze;
    }

    public static boolean isFrozen(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.holding(now(e)) && st.freeze;
    }

    public static int chillStacks(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st == null || st.chillEnd <= now(e) ? 0 : st.chill;
    }

    public static boolean isSoaked(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.soakedEnd > now(e);
    }

    public static boolean isDusted(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.dustedEnd > now(e);
    }

    /** Whether the target is ignoring the next hold (after one ended). */
    public static boolean holdImmune(LivingEntity e) {
        Status st = ACTIVE.get(e.getUUID());
        return st != null && st.holdImmuneUntil > now(e);
    }

    /** How many targets carry any status now (test seam). */
    public static int activeCount() {
        return ACTIVE.size();
    }

    /** Whether a root or chill modifier of ours is on the entity's speed (test seam: the transient modifiers must go with the status). */
    public static boolean hasSpeedModifier(LivingEntity e) {
        AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && (speed.getModifier(ROOT_ID) != null || speed.getModifier(CHILL_ID) != null);
    }

    public static boolean hasFollowModifier(LivingEntity e) {
        AttributeInstance follow = e.getAttribute(Attributes.FOLLOW_RANGE);
        return follow != null && follow.getModifier(DUST_ID) != null;
    }

    // ---- the tick --------------------------------------------------------------------------------------------

    public static void onServerTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty() && CRACKED.isEmpty()) return;
        long now = TitanSpears.now(event.getServer());
        for (Iterator<Status> it = new ArrayList<>(ACTIVE.values()).iterator(); it.hasNext(); ) {
            Status st = it.next();
            LivingEntity e = st.entity;
            if (e.isRemoved() || !e.isAlive()) {
                clearModifiers(e);
                ACTIVE.remove(e.getUUID());
                continue;
            }
            if (st.holding(now)) {
                if (!(e instanceof Player)) {
                    Vec3 v = e.getDeltaMovement();
                    if (v.x != 0.0 || v.z != 0.0) e.setDeltaMovement(0.0, v.y, 0.0);        // knockback cannot move it, flyers included
                }
            } else if (st.holdEnd != 0L) {
                endHold(st, now);
            }
            if (st.chill > 0 && st.chillEnd <= now) {
                st.chill = 0;
                removeModifier(e, Attributes.MOVEMENT_SPEED, CHILL_ID);
            }
            if (st.dustedEnd <= now && st.dustedEnd != 0L) {
                st.dustedEnd = 0L;
                AttributeInstance follow = e.getAttribute(Attributes.FOLLOW_RANGE);
                if (follow != null) follow.removeModifier(DUST_ID);
            }
            if (st.idle(now)) ACTIVE.remove(e.getUUID());
        }
        if (!CRACKED.isEmpty()) CRACKED.values().removeIf(end -> end <= now);
    }

    private static void endHold(Status st, long now) {
        st.holdEnd = 0L;
        st.freeze = false;
        st.holdImmuneUntil = ElementTable.holdImmuneUntil(now, WakingConfig.spearElementHoldImmunitySeconds() * 20);
        removeModifier(st.entity, Attributes.MOVEMENT_SPEED, ROOT_ID);
    }

    // ---- clearing --------------------------------------------------------------------------------------------

    private static void setModifier(LivingEntity e, Holder<Attribute> attribute, ResourceLocation id, double amount) {
        AttributeInstance a = e.getAttribute(attribute);
        if (a == null) return;
        a.removeModifier(id);
        a.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void removeModifier(LivingEntity e, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance a = e.getAttribute(attribute);
        if (a != null) a.removeModifier(id);
    }

    private static void clearModifiers(LivingEntity e) {
        removeModifier(e, Attributes.MOVEMENT_SPEED, ROOT_ID);
        removeModifier(e, Attributes.MOVEMENT_SPEED, CHILL_ID);
        AttributeInstance follow = e.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.removeModifier(DUST_ID);
    }

    /** Takes every status off one entity (and every Cracked on it or by it). */
    public static void clear(LivingEntity e) {
        Status st = ACTIVE.remove(e.getUUID());
        if (st != null) clearModifiers(e);
        CRACKED.keySet().removeIf(k -> k.target().equals(e.getUUID()));
    }

    public static void onDeath(LivingDeathEvent event) {
        clear(event.getEntity());
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        clear(event.getEntity());
    }

    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        clear(event.getEntity());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }

    /** Forget everything (a server stop, or a probe starting afresh). */
    public static void clearAll() {
        List<Status> all = new ArrayList<>(ACTIVE.values());
        ACTIVE.clear();
        CRACKED.clear();
        for (Status st : all) if (!st.entity.isRemoved()) clearModifiers(st.entity);
    }
}
