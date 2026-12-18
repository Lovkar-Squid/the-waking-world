package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.kingdom.GuardEntity;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.mage.MageEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.AbstractGolem;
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
 *   <li>{@link Role#PULL}: candidates - {@link Enemy} mobs and mobs that target the holder - which are damaged and may
 *       be moved;</li>
 *   <li>{@link Role#BURST_ONLY}: damaged, never moved - colossi, the Ender Dragon, the Wither, the mage and anything
 *       in {@code c:bosses};</li>
 *   <li>{@link Role#NONE}: never hit - the holder and his pets, villagers and traders, friendly golems, the kingdom's
 *       people, MineColonies citizens and visitors, allays, armour stands, passive animals, players without PvP, team
 *       mates the thrower cannot harm (friendly fire off), and every entity type in the tag {@code wakingworld:spear_safe}
 *       (empty here; another mod or a pack may fill it).</li>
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
        if (e.getType().is(SAFE)) return Role.NONE;
        if (e instanceof ColossusEntity || e instanceof EnderDragon || e instanceof WitherBoss || e instanceof MageEntity
                || e.getType().is(Tags.EntityTypes.BOSSES)) {
            return Role.BURST_ONLY;                                              // they take the burst and are never moved
        }
        // "never" wins over "targets the thrower", so it comes before the candidates
        // a shulker is an AbstractGolem too, but a hostile one: only the friendly golems are left alone
        if (e instanceof AbstractVillager || (e instanceof AbstractGolem && !(e instanceof Enemy)) || e instanceof ArmorStand
                || e instanceof GuardEntity || e instanceof KingEntity || e instanceof TownsfolkEntity || e instanceof Allay) return Role.NONE;
        if (e instanceof TamableAnimal tame && tame.isTame()) return Role.NONE;
        if (e instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return Role.NONE;
        if (!(e instanceof Enemy) && "minecolonies".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace())) return Role.NONE;
        if (e instanceof Player player) {
            if (!WakingConfig.spearRiftHitsPlayers() || player.isCreative() || e.level().getServer() == null
                    || !e.level().getServer().isPvpAllowed()) return Role.NONE;
            // a team mate the thrower cannot harm (friendly fire off) is an ally: never hit, never pulled, and Grove may heal him
            if (thrower instanceof Player tp && !tp.canHarmPlayer(player)) return Role.NONE;
            return Role.PULL;
        }
        if (e instanceof Enemy) return Role.PULL;
        if (e instanceof Mob mob && thrower != null && mob.getTarget() == thrower) return Role.PULL;
        return Role.NONE;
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
