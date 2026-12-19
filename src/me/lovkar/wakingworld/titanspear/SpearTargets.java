package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.compat.HubZone;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.kingdom.GuardEntity;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.mage.MageEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * Who the spear's abilities may touch (plan 2 section 2.3), extracted from {@code ThrownTitanSpear.roleOf} so that the rift
 * and every later ability read one rule. The roles are R1's, unchanged:
 *
 * <ul>
 *   <li>{@link Role#PULL}: candidates - every mob (round 3: animals, neutral mobs and golems too; with
 *       {@code spearHitsAllMobs} off only {@link Enemy} mobs and mobs that target the holder) - which are damaged and may be
 *       moved;</li>
 *   <li>{@link Role#BURST_ONLY}: damaged, never moved - colossi, the Ender Dragon, the Wither, the mage and anything
 *       in {@code c:bosses};</li>
 *   <li>{@link Role#NONE}: never hit - the holder, his mount and his passengers, his own and tamed pets (an allay that
 *       likes a player is one), villagers and traders, the kingdom's people, MineColonies citizens and visitors, armour
 *       stands, players without PvP and a mount that carries one, team mates the thrower cannot harm (friendly fire off),
 *       named or leashed non-hostile mobs when {@code spearSparesNamedMobs} is on, and every entity type in the tag
 *       {@code wakingworld:spear_safe} (empty here; another mod or a pack may fill it).</li>
 * </ul>
 */
public final class SpearTargets {
    private SpearTargets() {
    }

    /** What an ability makes of a living entity: pulled and damaged, damaged only (bosses), or left alone. */
    public enum Role {
        NONE, PULL, BURST_ONLY
    }

    /** The entity types the spear never touches: an empty tag that packs, other mods and the hub fill. */
    public static final TagKey<EntityType<?>> SAFE =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "spear_safe"));

    /** The rift's whole cast of characters: who is pulled and burst, who is only burst, who it leaves alone. */
    public static Role roleOf(LivingEntity e, Entity thrower) {
        if (e == thrower || !e.isAlive() || e.isSpectator()) return Role.NONE;
        if (thrower != null && ridesWith(e, thrower)) return Role.NONE;           // the holder's mount (and its mount) and his passengers
        if (e.getType().is(SAFE)) return Role.NONE;
        if (e instanceof ColossusEntity || e instanceof EnderDragon || e instanceof WitherBoss || e instanceof MageEntity
                || e.getType().is(Tags.EntityTypes.BOSSES)) {
            return Role.BURST_ONLY;                                              // they take the burst and are never moved
        }
        // "never" wins over "targets the thrower", so it comes before the candidates
        if (e instanceof AbstractVillager || e instanceof ArmorStand
                || e instanceof GuardEntity || e instanceof KingEntity || e instanceof TownsfolkEntity) return Role.NONE;
        // an allay that likes a player is someone's pet (a wild one is hit)
        if (e instanceof Allay allay && allay.getBrain().hasMemoryValue(MemoryModuleType.LIKED_PLAYER)) return Role.NONE;
        // the kill switch back to the old rule (a shulker is an AbstractGolem too, but a hostile one): friendly golems and every allay are left alone
        if (!WakingConfig.spearHitsAllMobs() && ((e instanceof AbstractGolem && !(e instanceof Enemy)) || e instanceof Allay)) return Role.NONE;
        if (e instanceof TamableAnimal tame && tame.isTame()) return Role.NONE;
        if (e instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return Role.NONE;
        if (!(e instanceof Enemy) && "minecolonies".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace())) return Role.NONE;
        // a mount carrying a player takes that rider's role when it is NONE (no hitting a PvP-off player's pig)
        if (!(e instanceof Player)) {
            for (Entity rider : e.getPassengers()) {
                if (rider instanceof Player player && roleOf(player, thrower) == Role.NONE) return Role.NONE;
            }
        }
        // behind spearSparesNamedMobs: a named or leashed mob that is not hostile is someone's animal
        if (WakingConfig.spearSparesNamedMobs() && e instanceof Mob named && !(e instanceof Enemy) && (named.hasCustomName() || named.isLeashed())) {
            return Role.NONE;
        }
        if (e instanceof Player player) {
            if (!WakingConfig.spearRiftHitsPlayers() || player.isCreative() || e.level().getServer() == null
                    || !e.level().getServer().isPvpAllowed()) return Role.NONE;
            // a team mate the thrower cannot harm (friendly fire off) is an ally: never hit, never pulled, and Grove may heal him
            if (thrower instanceof Player tp && !tp.canHarmPlayer(player)) return Role.NONE;
            return Role.PULL;
        }
        if (e instanceof Mob mob) {
            return WakingConfig.spearHitsAllMobs() || e instanceof Enemy || (thrower != null && mob.getTarget() == thrower) ? Role.PULL : Role.NONE;
        }
        return Role.NONE;
    }

    /**
     * Whether {@code e} counts as a monster for the Shard Volley's target setting ({@link VolleyTargets#MONSTERS}): an {@link Enemy}, a boss
     * ({@code role} is {@link Role#BURST_ONLY}), or a mob whose current target is {@code holder} (an angry wolf, golem or bee). A player is not.
     */
    public static boolean isMonster(LivingEntity e, Entity holder, Role role) {
        if (e instanceof Player) return false;
        return role == Role.BURST_ONLY || e instanceof Enemy || (holder != null && e instanceof Mob m && m.getTarget() == holder);
    }

    /**
     * {@link #roleOf} narrowed by the Shard Volley's target setting: the mode only ever takes targets away, so it is {@link Role#NONE} wherever
     * {@code roleOf} is, and wherever the mode does not let the entity through.
     */
    public static Role volleyRole(LivingEntity e, Entity holder, VolleyTargets mode) {
        Role role = roleOf(e, holder);
        if (role == Role.NONE || mode == VolleyTargets.ALL) return role;
        return mode.allows(e instanceof Player, isMonster(e, holder, role)) ? role : Role.NONE;
    }

    /**
     * Whether {@code e} is a first-tier target of the multi-target abilities (the Volley, the overcharged Chain's group): an {@link Enemy},
     * a player, or a mob that is after {@code holder}. Everything else the spear may hit is second tier.
     */
    public static boolean firstTier(LivingEntity e, Entity holder) {
        return e instanceof Enemy || e instanceof Player || (holder != null && e instanceof Mob m && m.getTarget() == holder);
    }

    /** True when {@code e} is a vehicle the holder rides (at any depth) or rides the holder. */
    private static boolean ridesWith(Entity e, Entity holder) {
        for (Entity v = holder.getVehicle(); v != null; v = v.getVehicle()) {
            if (v == e) return true;
        }
        for (Entity v = e.getVehicle(); v != null; v = v.getVehicle()) {
            if (v == holder) return true;
        }
        return false;
    }

    /**
     * The one filter for every pull that happens before damage (the rift's pull, the overcharged Dash's rift): the target's role
     * is {@link Role#PULL}, it is not the one entity this throw's direct hit was refused on ({@code refusedId}), the burst could
     * not hurt it at all ({@code isInvulnerableTo}, NeoForge's side-effect-free check, so a protection can say so ahead of any
     * blow), Lovkar Hub's safe zone would not keep it from the damage, and it is a player (PvP on), an {@link Enemy} or a mob
     * that targets the holder. Claim and colony protections often refuse damage only in {@code LivingIncomingDamageEvent}, which
     * a pull cannot see, so an animal, a golem or a neutral mob that is not after the holder is never moved before a hurt on it
     * has landed: it takes the burst and is pushed by that.
     */
    public static boolean pullableBeforeHurt(LivingEntity e, Entity owner, DamageSource source, int refusedId) {
        if (roleOf(e, owner) != Role.PULL || e.getId() == refusedId || e.isInvulnerableTo(source) || HubZone.refusesDamage(e, source)) {
            return false;
        }
        return e instanceof Player || e instanceof Enemy || (e instanceof Mob mob && owner != null && mob.getTarget() == owner);
    }

    /**
     * True when a hit on this entity must not land: its type (or, for a part, its parent's type) is in {@link #SAFE}, whatever kind
     * of entity it is, or it is (or is a part of) a living entity whose {@link #roleOf role} is {@link Role#NONE}. The thrown
     * spear's direct hit flies through such an entity, so the "never hit" list holds for the whole Rift Throw and not only for its
     * pull and burst. Anything else that is not alive (a boat, an end crystal) is not on the list and may still be hit, as in
     * round 1.
     */
    public static boolean spared(Entity hit, Entity holder) {
        if (hit.getType().is(SAFE)) return true;
        if (hit instanceof PartEntity<?> part && part.getParent() != null && part.getParent().getType().is(SAFE)) return true;
        LivingEntity living = livingOf(hit);
        return living != null && roleOf(living, holder) == Role.NONE;
    }

    /** The factor on an ability's damage for this target: {@code spearPvpScale} (0.7) against a player, 1 against anything else. */
    public static float damageScale(Entity target) {
        return target instanceof Player ? (float) WakingConfig.spearPvpScale() : 1.0F;
    }

    /**
     * What a hit entity counts as: a {@code PartEntity} (a colossus' part) is its parent, a living entity is itself, and
     * anything else (an item, an arrow) is nothing. Damage goes only through {@code parent.hurt}, never through
     * {@code part.hurt}, which would feed the core damage (plan 2.3).
     */
    public static LivingEntity livingOf(Entity hit) {
        if (hit instanceof PartEntity<?> part) return part.getParent() instanceof LivingEntity parent ? parent : null;
        return hit instanceof LivingEntity living ? living : null;
    }
}
