package me.lovkar.wakingworld.item;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCharge;
import me.lovkar.wakingworld.titanspear.SpearChargeReports;
import me.lovkar.wakingworld.titanspear.SpearCooldowns;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearRite;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.skill.Chain;
import me.lovkar.wakingworld.titanspear.skill.Dash;
import me.lovkar.wakingworld.titanspear.skill.Skill;
import me.lovkar.wakingworld.titanspear.skill.Slam;
import me.lovkar.wakingworld.titanspear.skill.Volley;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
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
import net.minecraft.world.item.UseAnim;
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
 * durability, no fire or lava or void for its item entity, no shulker box. Held right-click it is thrown
 * ({@link ThrownTitanSpear}, plan 2.3): a trident's wind-up, then the rift and the way home.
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

    /** A release with fewer ticks held than this does nothing, as for a trident (the Rift Throw's own minimum, {@link Ability#minCharge()}). */
    public static final int MIN_CHARGE = 10;
    /** Held this long at most, as a trident (the player is released long before). */
    public static final int USE_DURATION = 72000;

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

    // ---- the throw (plan 2.3) -------------------------------------------------------------------------------

    /** The vanilla raised-arm pose, in first and third person. */
    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return USE_DURATION;
    }

    /** The selected ability of a stack: the component, or the Rift when there is none (an R1 stack) or it is out of range. */
    public static Ability selected(ItemStack stack) {
        Ability a = Ability.byIndex(stack.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0));
        return a == null ? Ability.RIFT : a;
    }

    /**
     * What the stack says it can do: the synced mirror of the ledger, or - for an R1 stack that has none yet - the defaults
     * of plan 2 section 2.2 (a marked stack Awakening I, an unmarked one IV). The server never uses this to decide; it
     * asks the ledger ({@link TitanSpears#powerOf}).
     */
    public static SpearPower mirror(ItemStack stack) {
        SpearPower p = stack.get(WakingComponents.TITAN_SPEAR_POWER.get());
        if (p != null) return p;
        return stack.has(WakingComponents.TITAN_SPEAR_MARK.get()) ? SpearPower.MARKED : SpearPower.UNMARKED;
    }

    /**
     * Why this stack cannot use {@code ability} now, as the lang key of its action-bar line, or null when it can. Locked,
     * foreign, busy (the global lock) or cooling - in that order. The server asks the ledger for what is unlocked; the client
     * reads the synced mirror, so it plays no wind-up for a use the server will refuse.
     */
    public static String refusal(Level level, Player player, ItemStack stack, Ability ability) {
        return refusal(level, player, stack, ability, false);
    }

    /**
     * {@link #refusal(Level, Player, ItemStack, Ability)} for a use that is, or is not, a combo (round 3 plan 3.3): a combo skips the global
     * lock (not for the ability used last, and never the cooldown), and a moving ability is not refused for another one still moving - the
     * release cuts it. The slam still needs ground.
     */
    public static String refusal(Level level, Player player, ItemStack stack, Ability ability, boolean combo) {
        SpearPower power = level instanceof ServerLevel server ? TitanSpears.powerOf(stack, server.getServer()) : mirror(stack);
        if (power.holder().isPresent() && !power.holder().get().equals(player.getUUID())) return "chat.wakingworld.titan_spear.foreign";
        if (!power.has(ability) || !ability.fires()) return "chat.wakingworld.titan_spear.locked";
        // the dash, the chain and the slam move the holder; a saddle or an elytra would only fight them (plan 2 sections 4.2, 4.4, 4.5)
        if (movesHolder(ability) && (player.isPassenger() || player.isFallFlying())) return "chat.wakingworld.titan_spear.riding";
        if (ability == Ability.SLAM && player.getAbilities().flying) return "chat.wakingworld.titan_spear.riding";
        long now = level instanceof ServerLevel server ? TitanSpears.now(server.getServer()) : level.getGameTime();
        String cooling = switch (stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).check(ability, now, combo)) {
            case BUSY -> "chat.wakingworld.titan_spear.busy";
            case COOLING -> "chat.wakingworld.titan_spear.cooling";
            case OK -> null;
        };
        if (cooling != null) return cooling;
        // mid-ability: a grapple or a slam still going on on the server holds back the next moving ability (its fall-protection tail does not);
        // inside a combo the release cuts it instead
        if (movesHolder(ability) && !combo && level instanceof ServerLevel) {
            for (Skill running : SpearSkills.of(player.getUUID())) if (running.moving()) return "chat.wakingworld.titan_spear.busy";
        }
        // the slam needs something to land on: ground (or water) within 40 blocks below, and neither water nor lava round the feet
        if (ability == Ability.SLAM && (Slam.inWater(level, player) || Slam.inLava(level, player) || !Slam.groundBelow(level, player))) {
            return "chat.wakingworld.titan_spear.no_ground";
        }
        return null;
    }

    /** The abilities that move the holder: the dash, the chain (a grapple or a reel) and the slam. */
    public static boolean movesHolder(Ability ability) {
        return ability == Ability.DASH || ability == Ability.CHAIN || ability == Ability.SLAM;
    }

    /**
     * The ability a use in this hand fires: in the main hand, on the client the one the player's screen shows (the pending pick first, round 3
     * plan 3.3, through {@code spearUseAbility}), on the server the stack's selection (which the use intent has just written); an off-hand
     * spear only throws.
     */
    private static Ability abilityIn(Level level, InteractionHand hand, ItemStack stack) {
        if (hand != InteractionHand.MAIN_HAND) return Ability.RIFT;
        return level.isClientSide ? WakingWorld.hooks.spearUseAbility(stack) : selected(stack);
    }

    /**
     * Starts the wind-up, unless the spear is hollow, the selected ability is locked, foreign or cooling. The client judges
     * from the synced components only, so it never plays the wind-up for a use the server will refuse; the server tells the
     * player why, in the action bar.
     *
     * <p>Round 3 (plan 3.3): the client decides which ability it fires and whether it is a combo, and tells the server in a
     * {@code SpearUseIntent} sent from here. {@code MultiPlayerGameMode.useItem} (1.21.1, read from the class file) builds the use packet,
     * runs {@code ItemStack.use} - this method - and only then sends the packet, so the intent goes out first on the same ordered connection
     * and the server has it when the use packet arrives. The server writes the ability onto the stack in hand and judges the combo claim
     * ({@code comboWindow}, with 4 ticks of grace); a claim it does not accept makes the use busy.</p>
     */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hollow(stack)) {
            refuseHollow(level, player);
            return InteractionResultHolder.fail(stack);
        }
        boolean main = hand == InteractionHand.MAIN_HAND;
        boolean claimed = false;
        boolean combo = false;
        if (level instanceof ServerLevel server && main && player instanceof ServerPlayer sp) {
            long now = TitanSpears.now(server.getServer());
            TitanSpears.Intent intent = TitanSpears.takeIntent(sp.getUUID(), now);
            if (intent != null) {
                TitanSpears.applyUseIntent(sp, stack, intent.ability());
                claimed = intent.combo();
            }
            Ability fired = selected(stack);
            combo = claimed && WakingConfig.spearComboSeconds() > 0.0
                    && stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).comboWindow(fired, now, SpearReady.COMBO_GRACE);
        } else if (level.isClientSide && main) {
            // V pressed with this click or just before it picks for this very use (its tap would otherwise wait for V's release)
            WakingWorld.hooks.spearUseBegins(stack);
            Ability fired = abilityIn(level, hand, stack);
            combo = WakingWorld.hooks.spearComboOpen(fired, level.getGameTime());
            WakingNet.sendUseIntent(fired.index(), combo);
        }
        Ability ability = abilityIn(level, hand, stack);
        String refused = refusal(level, player, stack, ability, combo);
        // a claim the server does not accept is busy, whatever the lock says
        if (refused == null && claimed && !combo) refused = "chat.wakingworld.titan_spear.busy";
        if (refused != null) {
            if (!level.isClientSide) refuse(player, refused);
            return InteractionResultHolder.fail(stack);
        }
        if (!level.isClientSide) {
            SpearChargeReports.forget(player.getUUID());                          // a new use: a report left over from the last one is void
            if (main) TitanSpears.putUse(player.getUUID(), claimed, TitanSpears.now(((ServerLevel) level).getServer()));
        } else if (combo) {
            WakingWorld.hooks.spearComboStarted();                                // plan 3.3: the chime plays when a combo use starts
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    /**
     * The hand-over (plan 2 section 9.1 step 1): its holder, sneaking, right-clicks another player with the working spear in his main
     * hand. No power fires; the server runs the checks of an offer and opens the screen on his client. The client answers from the
     * synced power mirror alone (it is the holder's own copy and not hollow), so that it does not wind up for a use the server
     * consumed. Anyone else, an off-hand spear, a hollow one or a stack that is not a holder's own falls through to the ordinary use.
     */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !(target instanceof Player other) || other == player || hollow(stack)) {
            return InteractionResult.PASS;
        }
        if (player.level().isClientSide) {
            SpearPower power = stack.get(WakingComponents.TITAN_SPEAR_POWER.get());
            boolean mine = power != null && power.holder().isPresent() && power.holder().get().equals(player.getUUID());
            return mine ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer giver) || !(other instanceof ServerPlayer receiver)) return InteractionResult.PASS;
        var copy = TitanSpears.bound(stack, giver.server);
        if (copy == null || !giver.getUUID().equals(copy.holder())) return InteractionResult.PASS;
        SpearRite.open(giver, receiver, stack);
        return InteractionResult.SUCCESS;
    }

    private static void refuseHollow(Level level, Player player) {
        if (!level.isClientSide) player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.hollow"), true);
    }

    /** The action-bar line of a refused use. The keys are listed here in full so that a grep finds each of them. */
    private static void refuse(Player player, String key) {
        Component line = switch (key) {
            case "chat.wakingworld.titan_spear.foreign" -> Component.translatable("chat.wakingworld.titan_spear.foreign");
            case "chat.wakingworld.titan_spear.locked" -> Component.translatable("chat.wakingworld.titan_spear.locked");
            case "chat.wakingworld.titan_spear.busy" -> Component.translatable("chat.wakingworld.titan_spear.busy");
            case "chat.wakingworld.titan_spear.riding" -> Component.translatable("chat.wakingworld.titan_spear.riding");
            case "chat.wakingworld.titan_spear.no_room" -> Component.translatable("chat.wakingworld.titan_spear.no_room");
            case "chat.wakingworld.titan_spear.no_ground" -> Component.translatable("chat.wakingworld.titan_spear.no_ground");
            default -> Component.translatable("chat.wakingworld.titan_spear.cooling");
        };
        player.displayClientMessage(line, true);
    }

    /**
     * The release, after the ability's minimum of ticks held. The Rift's stack leaves the inventory (in creative too, through
     * {@link TitanSpears#takeForThrow}, so a throw can never duplicate it) and flies out at 2.5 blocks a tick; the cooldown is
     * written onto that very stack ({@code readyAt} for the ability, the global lock), so it follows the spear home. The Dash
     * and the Volley keep the spear in the hand and write the cooldown onto the stack in it. On a client the Dash starts the
     * holder's predicted motion; the server decides whether it counts and sends an ABORT when it does not (plan 2.4).
     *
     * <p>The server goes by the held count its holder's client reported just before (round 3 plan 3.1), reconciled with its own
     * ({@link SpearChargeReports#reconcile}): within 3 ticks the report is the count. When the client fired a moving ability by its count
     * but the reconciled one is short, the server answers with an ABORT, so the client's predicted motion stops.</p>
     */
    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (level.isClientSide) {
            clientRelease(stack, level, entity, timeLeft);
            return;
        }
        if (!(level instanceof ServerLevel server) || !(entity instanceof ServerPlayer player)) return;
        InteractionHand hand = player.getUsedItemHand();
        long now = TitanSpears.now(server.getServer());
        SpearChargeReports.Held held = SpearChargeReports.reconcile(player.getUUID(), getUseDuration(stack, entity) - timeLeft, now);
        // the combo claim of the use (round 3 plan 3.3): noted at its start; a release that no use began (a probe, an old path) takes a fresh intent
        boolean claimed = false;
        if (hand == InteractionHand.MAIN_HAND) {
            TitanSpears.Use began = TitanSpears.takeUse(player.getUUID());
            if (began != null) {
                claimed = began.combo();
            } else {
                TitanSpears.Intent intent = TitanSpears.takeIntent(player.getUUID(), now);
                if (intent != null) {
                    TitanSpears.applyUseIntent(player, inHand(player, hand, stack), intent.ability());
                    claimed = intent.combo();
                }
            }
        }
        ItemStack live = inHand(player, hand, stack);
        Ability ability = abilityIn(level, hand, live);
        // judged at the use's start, so that a combo ability may still be charged to full; the grace takes the clients' jitter
        boolean combo = claimed && WakingConfig.spearComboSeconds() > 0.0
                && live.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).comboWindow(ability, now - held.held(), SpearReady.COMBO_GRACE);
        if (claimed && !combo) {
            // a claim the server does not accept: busy. The client already cut its own motion and may have started the new one: cut ours
            // the same, and tell it to stop
            if (held.held() >= SpearCharge.minCharge(ability, true)) {
                if (movesHolder(ability)) {
                    SpearSkills.cut(player, now);
                    SpearSkills.abort(player);
                }
                refuse(player, "chat.wakingworld.titan_spear.busy");
            }
            return;
        }
        int min = SpearCharge.minCharge(ability, combo);
        if (held.held() < min) {
            // the client fired by its own count (it reported at least the minimum), the server's is short: stop the predicted motion
            if (held.report() != null && held.report() >= min && movesHolder(ability)) SpearSkills.abort(player);
            return;
        }
        if (hollow(stack)) {
            refuseHollow(level, player);
            if (movesHolder(ability)) SpearSkills.abort(player);
            return;
        }
        String refused = refusal(level, player, live, ability, combo);
        if (refused != null) {
            refuse(player, refused);
            if (movesHolder(ability)) SpearSkills.abort(player);
            return;
        }
        // the charge fraction of the reconciled count (round 3): 0 at the ability's minimum, 1 at full charge; a combo fires with at least spearComboCharge of it
        float f = SpearCharge.fraction(held.held(), ability, combo, WakingConfig.spearFullChargeTicks(), WakingConfig.spearComboCharge());
        // the overcharge (R3e, plan 3.7): the Void Sigil bound and spearRelics on, held past full charge by spearOverchargeTicks, by the reconciled count;
        // it is at full scale (f = 1) by definition, and rides in every effect of the use and in the cooldown
        boolean over = SpearCharge.overcharged(held.held(), ability, combo, WakingConfig.spearFullChargeTicks(), WakingConfig.spearOverchargeTicks(),
                TitanSpears.voidOn(TitanSpears.relicsOf(live, server.getServer())));
        if (over) f = 1.0F;
        switch (ability) {
            case DASH -> releaseDash(server, player, hand, stack, f, combo, over);
            case VOLLEY -> releaseVolley(server, player, hand, stack, f, over);
            case CHAIN -> releaseChain(server, player, hand, stack, f, combo, over);
            case SLAM -> releaseSlam(server, player, hand, stack, combo, over);
            default -> releaseThrow(server, player, hand, stack, ability, f, over);
        }
    }

    private void releaseThrow(ServerLevel server, ServerPlayer player, InteractionHand hand, ItemStack stack, Ability ability, float f, boolean over) {
        int slot = TitanSpears.slotOf(player, hand);
        ItemStack taken = TitanSpears.takeForThrow(player, hand, stack);
        if (taken == null) return;                                               // nothing is thrown: no use, so no session ends and no calm is lost
        // the elements are read from the very stack that is thrown (its token was rotated with the ledger's, so it is still bound)
        ElementHooks.Cast cast = ElementHooks.resolve(player, taken, ability).over(over);
        spend(server, taken, ability, cooldown(ability, cast, false));
        ThrownTitanSpear spear = new ThrownTitanSpear(server, player, taken, slot);
        spear.setCast(cast);
        spear.setOver(over);                                                         // its rift is the big one (R3e): the burst, the pull and the ticks follow it
        spear.carryRelics(TitanSpears.relicsOf(taken, server.getServer()));          // its own, for the life steal of its blows (R3d)
        // a charged throw flies faster and farther on less gravity (round 3); f = 0 is the round-2 throw, 2.5 blocks a tick at 0.05
        spear.setCharge(f, WakingConfig.spearRiftRangeFull());
        spear.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, f <= 0.0F ? ThrownTitanSpear.SPEED : (float) SpearMotion.riftSpeed(f), 0.0F);
        server.addFreshEntity(spear);
        server.playSound(null, player.getX(), player.getY(), player.getZ(), WakingSounds.SPEAR_THROW.get(), SoundSource.PLAYERS, 1.0F,
                0.95F + server.random.nextFloat() * 0.1F);
    }

    /** The stack in the hand that used the ability (the same object the use started on, by the identity rule), else the one handed in. */
    private ItemStack inHand(ServerPlayer player, InteractionHand hand, ItemStack fallback) {
        ItemStack live = player.getItemInHand(hand);
        return live.is(this) ? live : fallback;
    }

    /**
     * The cooldown of a use (round 3 plan section 2, {@link SpearCooldowns}): the config's, the dual surcharge for two elements, the
     * Heart of the End's cut when it is bound and on ({@code cast.heart()}, plan 3.7), the overcharge's longer one ({@code cast.over()}), and a
     * chain's miss at most 2 seconds.
     */
    private static int cooldown(Ability ability, ElementHooks.Cast cast, boolean miss) {
        return SpearCooldowns.total(ability, cast.mask(), cast.over(), cast.heart(), miss);
    }

    /** Writes the ability's cooldown and the global lock onto the stack that fired it. */
    private static void spend(ServerLevel server, ItemStack onStack, Ability ability, ElementHooks.Cast cast) {
        spend(server, onStack, ability, cooldown(ability, cast, false));
    }

    /** Writes the cooldown, the lock, the last ability, its combo window ({@code spearComboSeconds}) and the cooldown's span onto the stack. */
    private static void spend(ServerLevel server, ItemStack onStack, Ability ability, int cooldownTicks) {
        onStack.set(WakingComponents.TITAN_SPEAR_READY.get(), onStack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE)
                .used(ability, TitanSpears.now(server.getServer()), cooldownTicks, SpearCooldowns.comboTicks(WakingConfig.spearComboSeconds())));
    }

    /**
     * Inside a combo, a release of a moving ability first cuts every running moving skill of its holder (round 3 plan 3.3): the one rule, known
     * at the release on both sides, whatever the new ability then hooks.
     */
    private static void cutForCombo(ServerLevel server, ServerPlayer player, boolean combo) {
        if (combo) SpearSkills.cut(player, TitanSpears.now(server.getServer()));
    }

    private void releaseDash(ServerLevel server, ServerPlayer player, InteractionHand hand, ItemStack stack, float f, boolean combo, boolean over) {
        if (Dash.plan(server, player, f).length() < SpearMotion.MIN_DASH) {
            refuse(player, "chat.wakingworld.titan_spear.no_room");
            SpearSkills.abort(player);
            return;
        }
        cutForCombo(server, player, combo);
        ElementHooks.Cast cast = ElementHooks.resolve(player, inHand(player, hand, stack), Ability.DASH).over(over);
        spend(server, inHand(player, hand, stack), Ability.DASH, cast);
        Dash.start(server, player, cast, f);
    }

    private void releaseVolley(ServerLevel server, ServerPlayer player, InteractionHand hand, ItemStack stack, float f, boolean over) {
        ElementHooks.Cast cast = ElementHooks.resolve(player, inHand(player, hand, stack), Ability.VOLLEY).over(over);
        spend(server, inHand(player, hand, stack), Ability.VOLLEY, cast);
        Volley.start(server, player, cast, f, TitanSpears.volleyTargetsOf(inHand(player, hand, stack)));
    }

    /** The chain flies at once; what the ray found decides the cooldown: the full one, or 2 seconds for a miss (plan 2.1). */
    private void releaseChain(ServerLevel server, ServerPlayer player, InteractionHand hand, ItemStack stack, float f, boolean combo, boolean over) {
        cutForCombo(server, player, combo);
        ElementHooks.Cast cast = ElementHooks.resolve(player, inHand(player, hand, stack), Ability.CHAIN).over(over);
        Chain.Run run = Chain.start(server, player, cast, f);
        // a miss is never dearer than a hit, even with spearChainCooldown set below 2 seconds (SpearCooldowns takes the smaller)
        spend(server, inHand(player, hand, stack), Ability.CHAIN, cooldown(Ability.CHAIN, cast, run.state() == Chain.State.MISS));
    }

    /** The slam (the refusals, ground included, are in {@link #refusal}); the holder's own client does the leaping. */
    private void releaseSlam(ServerLevel server, ServerPlayer player, InteractionHand hand, ItemStack stack, boolean combo, boolean over) {
        cutForCombo(server, player, combo);
        ElementHooks.Cast cast = ElementHooks.resolve(player, inHand(player, hand, stack), Ability.SLAM).over(over);
        spend(server, inHand(player, hand, stack), Ability.SLAM, cast);
        Slam.start(server, player, cast);
    }

    /**
     * Client side of a release: the abilities that move the holder start his predicted motion, and every ability tells the client's
     * animation that the beat begins ({@code spearReleased}). The holder's own client moves him (the server never sets his velocity), so
     * it runs the same plan from the same synced components; if the server then refuses, it sends an ABORT. The Dash and the Slam start
     * at once; the Chain only notes the release, and is moved when the server's packet says what the ray found.
     */
    private void clientRelease(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (!(entity instanceof Player player) || hollow(stack)) return;
        InteractionHand hand = player.getUsedItemHand();
        boolean main = hand == InteractionHand.MAIN_HAND;
        Ability ability = abilityIn(level, hand, stack);
        // the client's own count (the server reconciles it with the report this client sent the tick before)
        int held = getUseDuration(stack, entity) - timeLeft;
        long now = level.getGameTime();
        // the client decides the combo: by its own record of its last release, judged at the use's start (round 3 plan 3.3)
        boolean combo = main && WakingWorld.hooks.spearComboOpen(ability, now - held);
        float f = SpearCharge.fraction(held, ability, combo, WakingConfig.spearFullChargeTicks(), WakingConfig.spearComboCharge());
        if (f < 0.0F) return;
        if (refusal(level, player, stack, ability, combo) != null) return;
        switch (ability) {
            case DASH -> {
                Dash.Plan plan = Dash.plan(level, player, f);
                if (plan.length() < SpearMotion.MIN_DASH) return;
                if (combo) WakingWorld.hooks.spearCut(player);
                WakingWorld.hooks.spearDash(player, plan.start(), plan.dir(), plan.length(), plan.range(), plan.speed(), plan.ticks());
            }
            case CHAIN -> {
                if (combo) WakingWorld.hooks.spearCut(player);
                WakingWorld.hooks.spearChainReleased(player);
            }
            case SLAM -> {
                if (combo) WakingWorld.hooks.spearCut(player);
                WakingWorld.hooks.spearSlam(player);
            }
            default -> {
            }
        }
        // the beats are the main arm's: an off-hand spear's throw keeps vanilla's look (the main arm may hold anything)
        if (main) {
            WakingWorld.hooks.spearComboUsed(ability, now);
            WakingWorld.hooks.spearReleased(player, ability);
        }
    }

    /**
     * No re-equip bob between two stacks of one copy: the spear's components change under the player's hand (a cooldown, the
     * selected ability, the mirror, the token) and none of that is a new item.
     */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        if (!slotChanged && oldStack.is(this) && newStack.is(this) && sameCopy(oldStack, newStack)) return false;
        return IItemExtension.super.shouldCauseReequipAnimation(oldStack, newStack, slotChanged);
    }

    private static boolean sameCopy(ItemStack a, ItemStack b) {
        SpearMark x = a.get(WakingComponents.TITAN_SPEAR_MARK.get()), y = b.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (x == null || y == null) return x == y;
        return x.n() == y.n() && x.limited() == y.limited();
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

    /**
     * The server keeps the synced state up to date (written only when it changes): the client reads only that. A working
     * copy in a player's inventory who is not its holder leaves it at once (plan 2 section 8.4).
     */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!(level instanceof ServerLevel server)) return;
        TitanSpears.refreshState(stack, server.getServer());
        if (entity instanceof ServerPlayer player) SpearGuard.wrongHands(player, stack);
    }

    /**
     * Copy number and Awakening, engraving, whom it is bound to (when that is not the engraved owner), the abilities it has
     * and the next one, lore, the hold-to-throw hint, and whether it is hollow - in that order. Level, abilities and holder
     * come from the power mirror the server writes.
     */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        SpearMark mark = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (mark != null) {
            SpearPower power = stack.getOrDefault(WakingComponents.TITAN_SPEAR_POWER.get(), SpearPower.MARKED);
            String level = SpearRules.roman(power.level());
            lines.add((mark.limited()
                    ? Component.translatable("item.wakingworld.titan_spear.copy_awakening", SpearRules.roman(mark.n()), mark.cap(), level)
                    : Component.translatable("item.wakingworld.titan_spear.copy_free_awakening", SpearRules.roman(mark.n()), level))
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
            lines.add(Component.translatable("item.wakingworld.titan_spear.engraved", mark.ownerName())
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
            if (power.holder().isPresent() && !power.holder().get().equals(mark.owner())) {
                lines.add(Component.translatable("item.wakingworld.titan_spear.bound_to", power.holderName())
                        .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
            }
            net.minecraft.network.chat.MutableComponent has = Component.empty();
            Ability next = null;
            for (Ability a : Ability.values()) {
                if (power.has(a)) {
                    if (!has.getSiblings().isEmpty()) has.append(", ");
                    has.append(Component.translatable(a.nameKey()));
                } else if (next == null || a.awakening() < next.awakening()) {
                    next = a;
                }
            }
            if (!has.getSiblings().isEmpty()) {
                lines.add(Component.translatable("item.wakingworld.titan_spear.abilities", has).withStyle(ChatFormatting.AQUA));
            }
            if (next != null) {
                lines.add(Component.translatable("item.wakingworld.titan_spear.next", Component.translatable(next.nameKey()),
                        SpearRules.roman(next.awakening())).withStyle(ChatFormatting.DARK_AQUA));
            }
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
