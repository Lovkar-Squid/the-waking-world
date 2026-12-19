package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.skill.Skill;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The server's half of the spear's abilities that run over several ticks (plan 2 section 2.4): the running skills of each
 * holder, ticked once a server tick, and what they all share - hurting through the one door ({@link #hurt}), keeping a
 * shard from touching the target's hurt-immunity ({@link #hurtKeepingImmunity}), moving only what a hit moved
 * ({@link #push}), and where a target is aimed at ({@link #aimPoint}).
 *
 * <p>A holder's skills are dropped the moment he logs out, dies, changes dimension or mounts something, and a skill that
 * outlives its plan by {@link SpearMotion#STATE_GRACE} ticks is dropped too. Nothing here ever sets the holder's velocity:
 * his own client predicts that ({@code client/spear/SpearMotionClient}).</p>
 */
public final class SpearSkills {
    private SpearSkills() {
    }

    private static final Map<UUID, List<Skill>> RUNNING = new HashMap<>();

    // ---- the running skills -------------------------------------------------------------------------------------

    /** Starts tracking a skill: its first tick runs at once (the events of tick 0), the rest on the server ticks. */
    public static void add(Skill skill) {
        RUNNING.computeIfAbsent(skill.player().getUUID(), k -> new ArrayList<>()).add(skill);
        MinecraftServer server = skill.level().getServer();
        if (skill.tick(TitanSpears.now(server))) remove(skill);
    }

    private static void remove(Skill skill) {
        List<Skill> list = RUNNING.get(skill.player().getUUID());
        if (list == null) return;
        list.remove(skill);
        if (list.isEmpty()) RUNNING.remove(skill.player().getUUID());
    }

    /** The skills running for this player now (a copy). */
    public static List<Skill> of(UUID id) {
        List<Skill> list = RUNNING.get(id);
        return list == null ? List.of() : List.copyOf(list);
    }

    /** The running skill of that name for this player, or null. */
    public static Skill running(UUID id, String name) {
        for (Skill s : of(id)) if (s.name().equals(name)) return s;
        return null;
    }

    /**
     * The one cut rule of the combo window (round 3 plan 3.3): every running skill of this player that is still moving him (a slam, a chain's
     * grapple or pull, a dash's travel) is cut short at {@code now}. A skill that does not move him (a volley) is left alone. Returns how many
     * were cut. Fall protection stays with each until the holder lands ({@link Skill#cut}).
     */
    public static int cut(ServerPlayer player, long now) {
        int n = 0;
        for (Skill s : of(player.getUUID())) if (s.moving() && s.cut(now)) n++;
        return n;
    }

    public static boolean any(UUID id) {
        return RUNNING.containsKey(id);
    }

    public static int count() {
        int n = 0;
        for (List<Skill> list : RUNNING.values()) n += list.size();
        return n;
    }

    /** Drops everything running for this player, and the relics of his last cast. */
    public static void clear(UUID id) {
        RUNNING.remove(id);
        RELIC_NOTES.remove(id);
    }

    public static void clearAll() {
        RUNNING.clear();
        RELIC_NOTES.clear();
    }

    // ---- the relics of a holder's last cast (round 3 plan 3.7) ---------------------------------------------------------

    /**
     * Ticks the relics of a holder's last cast stay his after the note when nothing of his runs any more: a shard still flying or a splash
     * that lands a moment after its skill ended. While any skill of his runs they stay without a limit.
     */
    public static final int RELIC_MEMORY = 60;
    /** Per holder: the relics his last cast carried and the game time it was noted. */
    private static final Map<UUID, long[]> RELIC_NOTES = new HashMap<>();

    /**
     * Notes the relics of the cast {@code holder} is making (every cast notes, 0 included, so a later cast with another spear replaces it).
     * Life steal reads it back for the blows of his abilities, whose damage source names only him ({@link #relicsFor}).
     */
    public static void noteCast(ServerPlayer holder, int relics) {
        RELIC_NOTES.put(holder.getUUID(), new long[]{relics, TitanSpears.now(holder.server)});
    }

    /**
     * The relics of {@code holder}'s last cast while it can still be hurting something: while any skill of his runs, or up to
     * {@link #RELIC_MEMORY} ticks after the note; else 0.
     */
    public static int relicsFor(ServerPlayer holder) {
        long[] n = RELIC_NOTES.get(holder.getUUID());
        if (n == null) return 0;
        boolean live = any(holder.getUUID()) || TitanSpears.now(holder.server) - n[1] <= RELIC_MEMORY;
        return live ? (int) n[0] : 0;
    }

    private static boolean gone(Skill s) {
        ServerPlayer p = s.player();
        return !p.isAlive() || p.hasDisconnected() || p.isRemoved() || p.level() != s.level() || p.isPassenger();
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (RUNNING.isEmpty()) return;
        long now = TitanSpears.now(event.getServer());
        // over a copy of the holders: a skill's hit can kill a player (PvP, or thorns on the holder himself), and his death
        // clears his entry from RUNNING in the middle of this loop
        for (UUID id : List.copyOf(RUNNING.keySet())) {
            List<Skill> list = RUNNING.get(id);
            if (list == null) continue;
            for (Skill s : List.copyOf(list)) {
                try {
                    if (gone(s) || s.tick(now)) list.remove(s);
                } catch (RuntimeException e) {
                    WakingWorld.LOGGER.error("a spear skill ({}) failed and was dropped", s.name(), e);
                    list.remove(s);
                }
            }
            if (list.isEmpty()) RUNNING.remove(id, list);
        }
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        clear(event.getEntity().getUUID());
    }

    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) clear(p.getUUID());
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }

    /** No fall damage for a holder whose dash is still running (until tick 26): he may land anywhere. */
    public static void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || RUNNING.isEmpty()) return;
        long now = TitanSpears.now(p.server);
        for (Skill s : of(p.getUUID())) {
            if (s.noFall(now)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    // ---- damage ---------------------------------------------------------------------------------------------------

    /** A source of one of the spear's damage types, the holder as both the direct and the causing entity. */
    public static DamageSource source(ServerLevel level, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type, ServerPlayer holder) {
        return SpearDamage.of(level, type, holder, holder);
    }

    /**
     * Hurts a living entity through its main entity only, never through a part: a colossus' part would feed the core damage
     * (plan 2.3), so its parent takes the blow; the Ender Dragon alone is hurt through its head, as R1's burst does. Returns
     * whether the hurt counted.
     */
    public static boolean hurt(LivingEntity target, DamageSource source, float amount) {
        if (target instanceof EnderDragon dragon) return dragon.hurt(dragon.head, source, amount);
        return target.hurt(source, amount);
    }

    private static final Field LAST_HURT = lastHurtField();
    private static boolean warnedNoField;

    private static Field lastHurtField() {
        try {
            Field f = LivingEntity.class.getDeclaredField("lastHurt");
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** The damage the target's hurt-immunity is holding at the moment ({@code lastHurt}); 0 when it cannot be read. */
    public static float lastHurt(LivingEntity e) {
        if (LAST_HURT == null) return 0F;
        try {
            return LAST_HURT.getFloat(e);
        } catch (IllegalAccessException | RuntimeException ex) {
            return 0F;
        }
    }

    public static void setLastHurt(LivingEntity e, float value) {
        if (LAST_HURT == null) return;
        try {
            LAST_HURT.setFloat(e, value);
        } catch (IllegalAccessException | RuntimeException ex) {
            // nothing to restore: the field is only a courtesy of the shard (see hurtKeepingImmunity)
        }
    }

    /**
     * A shard's hurt (plan 2 section 4.3 and the sigil hand-off): {@code void_shard} is in {@code minecraft:bypasses_cooldown},
     * so it lands through the target's hurt-immunity - and vanilla then resets {@code invulnerableTime} to 20 and {@code lastHurt}
     * to the shard's damage. Both are put back exactly as they were, so a volley neither refunds nor stacks the immunity that
     * other damage gave the target (it would otherwise open a Titan or the Wither to everyone else's hits).
     */
    public static boolean hurtKeepingImmunity(LivingEntity target, DamageSource source, float amount) {
        if (LAST_HURT == null && !warnedNoField) {
            warnedNoField = true;
            WakingWorld.LOGGER.warn("LivingEntity.lastHurt could not be reached: a shard keeps the target's invulnerableTime but not its lastHurt");
        }
        int invulnerable = target.invulnerableTime;
        float last = lastHurt(target);
        boolean did = hurt(target, source, amount);
        target.invulnerableTime = invulnerable;
        setLastHurt(target, last);
        return did;
    }

    /**
     * Moves an entity a hit has just hurt: adds {@code by} to its motion, less by its knockback resistance, and marks it for the
     * client. The caller moves only what its {@code hurt} returned true for (plan 2.3: "movement follows damage").
     */
    public static void push(LivingEntity e, Vec3 by) {
        double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
        e.setDeltaMovement(e.getDeltaMovement().add(by.scale(1.0 - resist)));
        e.hurtMarked = true;
    }

    // ---- targets -------------------------------------------------------------------------------------------------

    /**
     * Where a volley aims at a target from {@code from}: the middle of its box, or - for a multipart colossus, whose own box is
     * a small one at its feet - the middle of the part nearest to {@code from}. The same rule on both sides, so the client's
     * shards fly to the point the server measured.
     */
    public static Vec3 aimPoint(LivingEntity target, Vec3 from) {
        if (target instanceof me.lovkar.wakingworld.entity.ColossusEntity colossus && colossus.getParts() != null) {
            Vec3 best = null;
            double bestDistance = Double.MAX_VALUE;
            for (net.neoforged.neoforge.entity.PartEntity<?> part : colossus.getParts()) {
                if (part == null) continue;
                AABB box = part.getBoundingBox();
                double d = SpearMotion.distanceToBox(box, from);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = box.getCenter();
                }
            }
            if (best != null) return best;
        }
        return target.getBoundingBox().getCenter();
    }

    /** The living entities in an area as what the abilities hit: a part is its parent, each parent once, the holder never. */
    public static List<LivingEntity> parentsIn(ServerLevel level, ServerPlayer holder, AABB area) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : level.getEntities(holder, area, x -> true)) {
            LivingEntity living = SpearTargets.livingOf(e);
            if (living != null && living != holder && !out.contains(living)) out.add(living);
        }
        return out;
    }

    /** The boxes an entity can be hit in: its own and, for a multipart colossus, each of its parts' (plan 2.3). */
    public static List<AABB> hitBoxes(LivingEntity e) {
        List<AABB> boxes = new ArrayList<>();
        boxes.add(e.getBoundingBox());
        if (e instanceof me.lovkar.wakingworld.entity.ColossusEntity colossus && colossus.getParts() != null) {
            for (net.neoforged.neoforge.entity.PartEntity<?> part : colossus.getParts()) if (part != null) boxes.add(part.getBoundingBox());
        } else if (e instanceof EnderDragon dragon) {
            for (net.minecraft.world.entity.boss.EnderDragonPart part : dragon.getSubEntities()) if (part != null) boxes.add(part.getBoundingBox());
        }
        return boxes;
    }

    /** The hit effect on a target every ability shares: a pale flash and motes in the ability's colour (R1 particles; the FX engine replaces them). */
    public static void hitFx(ServerLevel level, Vec3 at, int colour) {
        level.sendParticles(WakingParticles.ember(colour, 0.5F), at.x, at.y, at.z, 6, 0.25, 0.25, 0.25, 0.04);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 3, 0.15, 0.15, 0.15, 0.03);
    }

    // ---- the wire -------------------------------------------------------------------------------------------------

    /** Tells the holder's own client to cancel what it predicted: the server refused the use (plan 2.4). */
    public static void abort(ServerPlayer player) {
        WakingNet.sendSpearFxTo(player, SpearFx.of(SpearFx.ABORT, player.getId(), player.position(), Vec3.ZERO, 0L), 0);
    }
}
