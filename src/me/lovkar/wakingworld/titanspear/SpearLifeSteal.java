package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Heart of the End's life steal (round 3 plan 3.8): a share ({@code spearLifeSteal}) of the health a spear blow really took heals the
 * holder, at most {@code spearLifeStealCap} in a window of {@link #CAP_WINDOW} ticks (0: no cap). The heal comes with the souls: the hits of
 * {@link #BATCH} ticks go out as one {@code SOUL} effect (at most {@link #DRAWN} drawn), and their sum heals the holder {@link #DELAY} ticks
 * later, when the souls arrive.
 *
 * <p>What counts as a spear blow, read from the damage source: the thrown spear's own hit and its rift's burst (direct entity the
 * {@link ThrownTitanSpear}, its relics as it was thrown); the holder's abilities and their element splashes (the relics of his last cast,
 * {@link SpearSkills#relicsFor}); and his melee with a bound spear of his own in the main hand. Only when the Heart works
 * ({@link TitanSpears#heartOn}) and never on himself or on anything the spear spares ({@link SpearTargets#spared}).</p>
 *
 * <p>The health lost is measured, not computed: {@link #pre} notes health plus absorption before the damage (the last listener of
 * {@code LivingDamageEvent.Pre}), {@link #post} reads them after. The pure rules ({@link #allow}, {@link Window}, {@link SoulBatch}) take no
 * config and no game; this class imports no NeoForge type, {@code WakingWorld} wires its events with lambdas. All of it is server memory.</p>
 */
public final class SpearLifeSteal {
    private SpearLifeSteal() {
    }

    /** The cap's window, in ticks: fixed, anchored at its first grant, a new one at anchor + 40. */
    public static final int CAP_WINDOW = 40;
    /** Hits of one holder within this many ticks of the first go out as one {@code SOUL} effect. */
    public static final int BATCH = 4;
    /** Ticks from the {@code SOUL} effect to the heal: the souls' flight. */
    public static final int DELAY = 12;
    /** The most victims one {@code SOUL} effect draws (more still heal). */
    public static final int DRAWN = SpearFx.MAX_LIST;

    // ---- the pure rules ----------------------------------------------------------------------------------------------

    /**
     * How much one blow heals: {@code lost x rate}, and with a cap ({@code cap > 0}) no more than what the window has left
     * ({@code cap - usedInWindow}). 0 for no loss, no rate or anything not a number.
     */
    public static float allow(float lost, double rate, float usedInWindow, double cap) {
        if (!(lost > 0F) || !(rate > 0.0)) return 0F;
        float want = (float) (lost * rate);
        if (!(cap > 0.0)) return want;
        return (float) Math.max(0.0, Math.min(want, cap - usedInWindow));
    }

    /** One holder's cap window: what it has healed since its anchor. Fixed windows of {@link #CAP_WINDOW} ticks from the first grant. */
    public static final class Window {
        private long anchor;
        private boolean open;
        private float used;

        /** What this window has healed at game time {@code now} (0 once it has run out). */
        public float used(long now) {
            roll(now);
            return used;
        }

        /** Grants up to {@code want} within {@code cap} (0: no cap) at {@code now}; returns what it granted and books it. */
        public float take(float want, double cap, long now) {
            roll(now);
            if (!(want > 0F)) return 0F;
            float grant = want;
            boolean full = false;
            if (cap > 0.0) {
                float left = (float) cap - used;
                if (left <= 0F) return 0F;
                if (grant >= left) {
                    grant = left;
                    full = true;
                }
            }
            if (!open) {
                open = true;
                anchor = now;
            }
            used = full ? (float) cap : used + grant;
            return grant;
        }

        /** True when the window holds nothing at {@code now} (never opened, or run out): it is as good as a fresh one. */
        public boolean idle(long now) {
            roll(now);
            return !open;
        }

        private void roll(long now) {
            if (open && now - anchor >= CAP_WINDOW) {
                open = false;
                used = 0F;
            }
        }
    }

    /**
     * One holder's batch of hits for one {@code SOUL} effect: it opens at its first hit and takes hits for {@link #BATCH} ticks; the first
     * {@link #DRAWN} distinct victims are drawn in the order they came (a kill on any hit of a victim makes it a kill), every hit's heal
     * is summed.
     */
    public static final class SoulBatch {
        public final long open;
        private final int[] ids = new int[DRAWN];
        private final int[] kills = new int[DRAWN];
        private int drawn;
        private float sum;

        public SoulBatch(long open) {
            this.open = open;
        }

        /** Adds one hit at {@code now}; false (nothing added) once the batch is {@link #BATCH} ticks old. */
        public boolean join(long now, int victimId, boolean kill, float heal) {
            if (now < open || now - open >= BATCH) return false;
            sum += heal;
            for (int i = 0; i < drawn; i++) {
                if (ids[i] == victimId) {
                    if (kill) kills[i] = 1;
                    return true;
                }
            }
            if (drawn < DRAWN) {
                ids[drawn] = victimId;
                kills[drawn] = kill ? 1 : 0;
                drawn++;
            }
            return true;
        }

        public int[] drawnIds() {
            return Arrays.copyOf(ids, drawn);
        }

        /** 1 for a victim killed, 0 for one only hit, in the order of {@link #drawnIds}. */
        public int[] drawnKills() {
            return Arrays.copyOf(kills, drawn);
        }

        public float sum() {
            return sum;
        }

        /** True once the batch takes no more hits: it is sent. */
        public boolean due(long now) {
            return now - open >= BATCH;
        }
    }

    // ---- the server's side -------------------------------------------------------------------------------------------

    /** A blow between its {@code Pre} and its {@code Post}: whose it is and how much the target had. */
    private record Before(UUID holder, float health) {
    }

    /** A batch being filled, with where its first victim was. */
    private record Open(SoulBatch batch, ServerLevel level, Vec3 firstAt) {
    }

    /** A heal on its way: the souls fly. */
    private record Pending(UUID holder, long due, float heal) {
    }

    /** By target entity id; cleared every tick. */
    private static final Map<Integer, Before> PRE = new HashMap<>();
    private static final Map<UUID, Window> WINDOWS = new HashMap<>();
    private static final Map<UUID, Open> BATCHES = new HashMap<>();
    private static final List<Pending> PENDING = new ArrayList<>();

    /** The last listener of {@code LivingDamageEvent.Pre}: a spear blow of a holder whose Heart works notes what the target had. */
    public static void pre(LivingEntity target, DamageSource src) {
        if (target == null || src == null || target.level().isClientSide()) return;
        if (!PRE.isEmpty()) PRE.remove(target.getId());                            // a note never outlives its own blow into another one
        if (!WakingConfig.spearRelics() || !(WakingConfig.spearLifeSteal() > 0.0)) return;
        ServerPlayer holder = holderOf(src);
        if (holder == null || target == holder || SpearTargets.spared(target, holder)) return;
        PRE.put(target.getId(), new Before(holder.getUUID(), target.getHealth() + target.getAbsorptionAmount()));
    }

    /**
     * Whose spear blow {@code src} is, when it is one and his Heart works: the thrown spear's hit or burst (its own relics), an ability or
     * its element (the relics of his last cast), or his melee with his own bound spear. Null otherwise.
     */
    private static ServerPlayer holderOf(DamageSource src) {
        Entity direct = src.getDirectEntity();
        if (direct instanceof ThrownTitanSpear spear) {
            if (!(spear.getOwner() instanceof ServerPlayer h)) return null;
            if (!src.is(DamageTypes.TRIDENT) && !src.is(SpearDamage.VOID_RIFT)) return null;          // never VOID_RIFT_WILD
            return TitanSpears.heartOn(spear.relics()) ? h : null;
        }
        if (!(src.getEntity() instanceof ServerPlayer h)) return null;
        if (src.is(SpearDamage.VOID_RIFT) || src.is(SpearDamage.VOID_DASH) || src.is(SpearDamage.VOID_SHARD) || src.is(SpearDamage.VOID_CHAIN)
                || src.is(SpearDamage.VOID_SLAM) || src.is(SpearDamage.SPEAR_ELEMENT)) {
            return TitanSpears.heartOn(SpearSkills.relicsFor(h)) ? h : null;
        }
        if (src.is(DamageTypes.PLAYER_ATTACK) && direct == h) {
            ItemStack hand = h.getMainHandItem();
            if (hand.isEmpty() || !hand.is(WakingItems.TITAN_SPEAR.get())) return null;
            TitanSpearLedger.Copy c = TitanSpears.bound(hand, h.server);
            return c != null && h.getUUID().equals(c.holder()) && TitanSpears.heartOn(c.relics()) ? h : null;
        }
        return null;
    }

    /** The last listener of {@code LivingDamageEvent.Post}: the health the noted blow took, a share of it granted and batched. */
    public static void post(LivingEntity target) {
        if (target == null || PRE.isEmpty()) return;
        Before b = PRE.remove(target.getId());
        if (b == null || !(target.level() instanceof ServerLevel level)) return;
        float after = Math.max(0F, target.getHealth()) + target.getAbsorptionAmount();
        float lost = Math.max(0F, b.health() - after);
        long now = TitanSpears.now(level.getServer());
        double cap = WakingConfig.spearLifeStealCap();
        Window w = WINDOWS.computeIfAbsent(b.holder(), k -> new Window());
        float grant = w.take(allow(lost, WakingConfig.spearLifeSteal(), w.used(now), cap), cap, now);
        if (!(grant > 0F)) return;
        boolean kill = target.isDeadOrDying();
        Open open = BATCHES.get(b.holder());
        if (open != null && open.batch().join(now, target.getId(), kill, grant)) return;
        if (open != null) flush(level.getServer(), b.holder(), open);              // too old to take this hit: it goes now
        SoulBatch batch = new SoulBatch(now);
        batch.join(now, target.getId(), kill, grant);
        BATCHES.put(b.holder(), new Open(batch, level, target.getBoundingBox().getCenter()));
    }

    /** Once a server tick: the notes of this tick are dropped, the batches that are due go out, the heals that have arrived land. */
    public static void tick(MinecraftServer server) {
        PRE.clear();
        if (BATCHES.isEmpty() && PENDING.isEmpty() && WINDOWS.isEmpty()) return;
        long now = TitanSpears.now(server);
        if (!WINDOWS.isEmpty()) WINDOWS.values().removeIf(w -> w.idle(now));    // a run-out window is a fresh one: drop it
        for (Iterator<Map.Entry<UUID, Open>> it = BATCHES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Open> e = it.next();
            if (!e.getValue().batch().due(now)) continue;
            it.remove();
            send(server, e.getKey(), e.getValue(), now);
        }
        if (PENDING.isEmpty()) return;
        List<Pending> arrived = new ArrayList<>();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            if (now < p.due()) continue;
            it.remove();
            arrived.add(p);
        }
        for (Pending p : arrived) {
            ServerPlayer h = TitanSpears.playerOf(server, p.holder());
            if (h == null || !h.isAlive() || h.isRemoved() || h.hasDisconnected()) continue;
            h.heal(p.heal());
        }
    }

    private static void flush(MinecraftServer server, UUID holder, Open open) {
        BATCHES.remove(holder, open);
        send(server, holder, open, TitanSpears.now(server));
    }

    /** One batch out: its {@code SOUL} effect for everybody near, and its heal on the way. */
    private static void send(MinecraftServer server, UUID holder, Open open, long now) {
        SoulBatch batch = open.batch();
        ServerPlayer h = TitanSpears.playerOf(server, holder);
        if (h != null && h.level() == open.level()) {
            WakingNet.sendSpearFx(open.level(), new SpearFx(SpearFx.SOUL, h.getId(), h.getEyePosition(), open.firstAt(), batch.drawnIds(),
                    batch.drawnKills(), open.level().random.nextLong()), 0);
        }
        PENDING.add(new Pending(holder, now + DELAY, batch.sum()));
    }

    /**
     * Forgets a holder's souls (he logged out, died or changed dimension): his batch, the heals on their way to him and his notes (plan
     * 3.8: the queue clears). His cap window stays until it runs out ({@link #tick} drops it then), so a portal does not reset the cap.
     */
    public static void forget(UUID holder) {
        BATCHES.remove(holder);
        PENDING.removeIf(p -> p.holder().equals(holder));
        PRE.values().removeIf(b -> b.holder().equals(holder));
    }

    public static void clearAll() {
        PRE.clear();
        WINDOWS.clear();
        BATCHES.clear();
        PENDING.clear();
    }

    /** Test seam: heals on their way (the probe reads it). */
    public static int pendingForTest() {
        return PENDING.size();
    }
}
