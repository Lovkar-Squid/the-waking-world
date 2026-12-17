package me.lovkar.wakingworld.item;

import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.extensions.IItemExtension;

import java.util.List;

/**
 * The Titan's Void Spear: the Titan's prize, numbered and engraved with its winner's name (plan 2.6). In the
 * hand it is a melee weapon with reach and a wide sweep (plan 2.2), and it cannot be destroyed (plan 2.9): no
 * durability, no fire or lava or void for its item entity, no shulker box. The throw and the rift come later.
 *
 * <p>It names {@link IItemExtension} itself: this mod compiles against the unpatched Minecraft jar, where
 * {@code Item} does not yet carry NeoForge's hooks (at run time it does, and this adds nothing).</p>
 */
public class TitanSpearItem extends Item implements IItemExtension {
    /** Melee: damage 10 (+9 on the fist's 1), speed 1.2 (-2.8 on 4.0), reach 4.5 (+1.5 on 3.0), sweep 1 + 0.5 x 10 = 6. */
    public static final double DAMAGE = 9.0;
    public static final double SPEED = -2.8;
    public static final double REACH = 1.5;
    public static final double SWEEP_RATIO = 0.5;
    public static final net.minecraft.resources.ResourceLocation REACH_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "titan_spear_reach");
    public static final net.minecraft.resources.ResourceLocation SWEEP_ID =
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "titan_spear_sweep");

    /** Test seams: how many hits and sweeps the hit effect ran for (server side). */
    public static int effectHits, effectSweeps;

    public TitanSpearItem(Properties properties) {
        super(properties);
    }

    /** The modifiers of a working spear, built like {@code ColossusHammerItem.attributes()}. */
    public static ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, SPEED, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(REACH_ID, REACH, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.SWEEPING_DAMAGE_RATIO, new AttributeModifier(SWEEP_ID, SWEEP_RATIO, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    /** True for a stack the server has found hollow (plan 2.6): the synced state is all the client and these hooks can read. */
    public static boolean hollow(ItemStack stack) {
        return stack.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK).hollow();
    }

    /** A hollow copy has no modifiers at all and hits like a fist. */
    @Override
    public ItemAttributeModifiers getDefaultAttributeModifiers(ItemStack stack) {
        return hollow(stack) ? ItemAttributeModifiers.EMPTY : attributes();
    }

    /** Vanilla's sweep path, which works natively at this reach; a hollow copy does not sweep. */
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility ability) {
        if (ability == ItemAbilities.SWORD_SWEEP) return !hollow(stack);
        return IItemExtension.super.canPerformAction(stack, ability);
    }

    @Override
    public AABB getSweepHitBox(ItemStack stack, Player player, Entity target) {
        return target.getBoundingBox().inflate(2.0, 0.5, 2.0);
    }

    /** True, so that the game goes on to {@link #postHurtEnemy} (it does only when this says the hit counted). */
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        return true;
    }

    /**
     * Sparks and a sound on every hit that lands (server side; a hollow copy has none): on the target, and on a
     * sweep an arc of them in front of the player. The sweep itself is vanilla's.
     */
    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!(attacker.level() instanceof ServerLevel level) || hollow(stack)) return;
        double tx = target.getX(), ty = target.getY() + target.getBbHeight() * 0.5, tz = target.getZ();
        level.sendParticles(WakingParticles.ember(0xB266FF, 0.6f), tx, ty, tz, 6, 0.3, 0.3, 0.3, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, tx, ty, tz, 4, 0.2, 0.2, 0.2, 0.05);
        effectHits++;
        if (SpearGuard.takeSweep(attacker, level.getGameTime())) {
            effectSweeps++;
            double chest = attacker.getY() + attacker.getBbHeight() * 0.7;
            double yaw = attacker.getYRot();
            for (int i = 0; i < 8; i++) {
                double a = Math.toRadians(yaw - 50.0 + i * (100.0 / 7.0));       // a 100-degree arc across the look direction
                double x = attacker.getX() - Math.sin(a) * 2.2, z = attacker.getZ() + Math.cos(a) * 2.2;
                level.sendParticles(WakingParticles.ember(0x8A3CFF, 0.5f), x, chest, z, 1, 0.05, 0.05, 0.05, 0.0);
            }
            double mid = Math.toRadians(yaw);
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, attacker.getX() - Math.sin(mid) * 2.2, chest, attacker.getZ() + Math.cos(mid) * 2.2, 1, 0, 0, 0, 0);
            level.playSound(null, tx, ty, tz, WakingSounds.SPEAR_SWEEP.get(), SoundSource.PLAYERS, 0.8F, 0.95F + level.random.nextFloat() * 0.1F);
        } else {
            level.playSound(null, tx, ty, tz, WakingSounds.SPEAR_HIT.get(), SoundSource.PLAYERS, 0.9F, 0.9F + level.random.nextFloat() * 0.2F);
        }
    }

    // ---- enchanting (plan 2.2) ----------------------------------------------------------------------------

    /** No durability, so vanilla would refuse the table; the spear takes the damage enchantments below. */
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return true;
    }

    @Override
    public int getEnchantmentValue(ItemStack stack) {
        return 10;
    }

    /** Sharpness, Smite, Bane of Arthropods, Fire Aspect, Looting and Knockback yes; Sweeping Edge never (it would clamp the ratio to 1). */
    private static Boolean takes(Holder<Enchantment> enchantment) {
        if (enchantment.is(Enchantments.SWEEPING_EDGE)) return Boolean.FALSE;
        if (enchantment.is(Enchantments.SHARPNESS) || enchantment.is(Enchantments.SMITE) || enchantment.is(Enchantments.BANE_OF_ARTHROPODS)
                || enchantment.is(Enchantments.FIRE_ASPECT) || enchantment.is(Enchantments.LOOTING) || enchantment.is(Enchantments.KNOCKBACK)) {
            return Boolean.TRUE;
        }
        return null;
    }

    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        Boolean answer = takes(enchantment);
        return answer != null ? answer : IItemExtension.super.isPrimaryItemFor(stack, enchantment);
    }

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        Boolean answer = takes(enchantment);
        return answer != null ? answer : IItemExtension.super.supportsEnchantment(stack, enchantment);
    }

    // ---- indestructible (plan 2.9) ------------------------------------------------------------------------

    /** The second guard behind the invulnerable flag: nothing hurts the dropped spear. */
    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return false;
    }

    /** Never despawns, even if something sets the item entity's age (the first guard is the unlimited lifetime, set on join). */
    @Override
    public int getEntityLifespan(ItemStack stack, Level level) {
        return Integer.MAX_VALUE;
    }

    /** No durability, so no repair either (the interface leaves this one open; NeoForge's own {@code Item} answers it at run time). */
    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }

    /** Never goes into a shulker box or a bundle, where lava, a cactus or the box's own despawn could take it. */
    @Override
    public boolean canFitInsideContainerItems(ItemStack stack) {
        return false;
    }

    /**
     * The void takes nothing: below the world's floor (in any dimension, for any time) the item is set on the
     * nearest ground at once, with a puff and a sound.
     */
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!(entity.level() instanceof ServerLevel level) || entity.getY() >= level.getMinBuildHeight() - 4) return false;
        Vec3 to = TitanSpears.safeGround(level, entity.position());
        entity.teleportTo(to.x, to.y, to.z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
        entity.fallDistance = 0;
        if (!TitanSpears.solidBelow(level, to)) entity.setNoGravity(true);        // over a column with no ground at all: it floats
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + 0.3, to.z, 20, 0.3, 0.3, 0.3, 0.1);
        level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.8F, 1.4F);
        return false;
    }

    /** The server keeps the synced state up to date (written only when it changes): the client reads only that. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level instanceof ServerLevel server) TitanSpears.refreshState(stack, server.getServer());
    }

    /** Copy number, engraving, lore, the hold-to-throw hint, and whether it is hollow - in that order. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        SpearMark mark = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (mark != null) {
            lines.add((mark.limited()
                    ? Component.translatable("item.wakingworld.titan_spear.copy", SpearRules.roman(mark.n()), mark.cap())
                    : Component.translatable("item.wakingworld.titan_spear.copy_free", SpearRules.roman(mark.n())))
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
            lines.add(Component.translatable("item.wakingworld.titan_spear.engraved", mark.ownerName())
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        }
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip2").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip3").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        SpearState state = stack.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        if (state == SpearState.HOLLOW_UNWON) {
            lines.add(Component.translatable("item.wakingworld.titan_spear.hollow_unwon").withStyle(ChatFormatting.DARK_RED));
        } else if (state == SpearState.HOLLOW_STALE) {
            lines.add(Component.translatable("item.wakingworld.titan_spear.hollow_stale").withStyle(ChatFormatting.DARK_RED));
        }
    }
}
