package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;

/**
 * The spear's damage types (plan 2 section 10.2): the rift and the four new abilities, each with its own death line, and the
 * ownerless rift. All are copies of {@code void_rift.json} in {@code data/wakingworld/damage_type}, none in
 * {@code is_projectile}. {@link #VOID_SHARD} is also in {@code minecraft:bypasses_cooldown}, so the shards of a volley land
 * through a target's hurt-immunity without ever resetting it.
 */
public final class SpearDamage {
    private SpearDamage() {
    }

    public static final ResourceKey<DamageType> VOID_RIFT = key("void_rift");
    /** The burst of a rift whose thrower is gone (offline, or in another dimension after a load): no name in the death line. */
    public static final ResourceKey<DamageType> VOID_RIFT_WILD = key("void_rift_wild");
    public static final ResourceKey<DamageType> VOID_DASH = key("void_dash");
    public static final ResourceKey<DamageType> VOID_SHARD = key("void_shard");
    public static final ResourceKey<DamageType> VOID_CHAIN = key("void_chain");
    public static final ResourceKey<DamageType> VOID_SLAM = key("void_slam");
    /**
     * What an element does to a target the cast has no base hit on (a Sea splash, Slam's band; sigil plan 2, rule 4): the normal hurt-immunity
     * (not in {@code bypasses_cooldown}) and no knockback ({@code minecraft:no_knockback}).
     */
    public static final ResourceKey<DamageType> SPEAR_ELEMENT = key("spear_element");

    private static ResourceKey<DamageType> key(String path) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, path));
    }

    /**
     * A source of this type: {@code direct} is what did it (the spear), {@code causing} is the holder, the entity the death
     * line names as its second argument. Null {@code causing} gives an ownerless source.
     */
    public static DamageSource of(ServerLevel level, ResourceKey<DamageType> type, Entity direct, Entity causing) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type), direct, causing);
    }
}
