package me.lovkar.wakingworld.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.fx.effects.ChargeMarkersFx;
import me.lovkar.wakingworld.client.spear.ChargeRing;
import me.lovkar.wakingworld.client.spear.ElementFx;
import me.lovkar.wakingworld.client.spear.SpearAnim;
import me.lovkar.wakingworld.client.spear.SpearCamera;
import me.lovkar.wakingworld.client.spear.SpearComboClient;
import me.lovkar.wakingworld.client.spear.SpearKeys;
import me.lovkar.wakingworld.client.spear.SpearPoses;
import me.lovkar.wakingworld.client.spear.SpearPoses.Beat;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCharge;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The client's half of the Titan's Void Spear (plan 3.4 and 3.5, and the looping sounds of section 4): the first-person
 * wind-up and the FOV tightening, the idle and charge particles, the charge and ready sounds, and, once a tick for every
 * spear in the air, the two sound instances bound to the entity - the flight loop and the rift hum - before it hands the
 * spear to the FX engine for its ribbon, its rift and the burst ({@code SpearFxClient.spear}); and the router of the
 * server's spear effects ({@link #fx}). All of it only reads the synced stack, state and rift tick: a hollow copy never gets a wind-up, a
 * charge sound or charge particles, because the server will refuse that throw (plan 2.3).
 *
 * <p>Client-only effects skip spawning when the particle setting is Minimal.</p>
 */
public final class TitanSpearClient {
    private TitanSpearClient() {
    }

    /** Ticks held before the throw counts (the item's own {@link TitanSpearItem#MIN_CHARGE}). */
    private static final int FULL = TitanSpearItem.MIN_CHARGE;
    /** The hum fades over this many ticks, and starts to fade this many ticks before the burst. */
    static final int HUM_FADE = 3;

    private static final int VIOLET = 0xB266FF;

    public static void register(IEventBus modBus) {
        modBus.addListener(TitanSpearClient::registerExtensions);
        modBus.addListener(TitanSpearClient::registerColors);
        modBus.addListener(TitanSpearClient::clientSetup);
        modBus.addListener(ChargeRing::registerLayers);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::clientTick);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::reportCharge);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::chargeMove);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::computeFov);
        me.lovkar.wakingworld.client.spear.SpearMotionClient.register();
        SpearAnim.register();
        me.lovkar.wakingworld.client.spear.SpearComboClient.register();
        SpearCamera.register();
        me.lovkar.wakingworld.client.fx.SpearFxClient.register(modBus);
    }

    /**
     * A spear effect from the server (plan 2 section 2.4), routed here from {@code ClientHooks.spearFx}. The holder's own client
     * played his Dash and his Slam at once, so it ignores their start packets; a volley and a chain are played for everyone, the
     * holder too (only the server knows who the shards are for and what the ray found); a slam's impact is felt by everyone within
     * 16 blocks. An ABORT only ever comes to the holder. The hand-over rite, an awakening and an arrival are seen by everyone near, the
     * players they are about too. The effects themselves are the FX engine's ({@code SpearFxClient.play}).
     */
    public static void fx(SpearFx fx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        boolean own = fx.entityId() == mc.player.getId();
        switch (fx.kind()) {
            case SpearFx.DASH -> {
                if (!own) {
                    me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                    SpearAnim.start(fx.entityId(), Beat.DASH, fx.ticks().length > 0 ? fx.ticks()[0] : 0);
                } else if (SpearFx.isOver(fx.seed())) {
                    // he predicted the dash at the release; an overcharged one also leaves a rift at its start, which only the server's packet knows of
                    me.lovkar.wakingworld.client.fx.SpearFxClient.ownOverRift(fx);
                }
            }
            case SpearFx.SLAM_START -> {
                if (!own) {
                    me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                    SpearAnim.start(fx.entityId(), Beat.SLAM, 0);
                }
            }
            case SpearFx.VOLLEY -> {
                me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                if (!own) SpearAnim.start(fx.entityId(), Beat.VOLLEY, 0);
            }
            // the chain's packet is for the holder too: it says what the ray found, so that he is moved at the hook tick
            case SpearFx.CHAIN_THROW -> {
                me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                SpearAnim.chainFound(fx.entityId(), fx.ids().length > 0 ? fx.ids()[0] : 3, fx.ticks().length > 0 ? fx.ticks()[0] : 1);
                if (own) me.lovkar.wakingworld.client.spear.SpearMotionClient.chainThrown(fx);
            }
            case SpearFx.CHAIN_END -> {
                me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                SpearAnim.chainEnd(fx.entityId());
                if (own) me.lovkar.wakingworld.client.spear.SpearMotionClient.chainEnd();
            }
            case SpearFx.SLAM_IMPACT -> {
                me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                SpearAnim.slamImpact(fx.entityId());
                if (own) {
                    me.lovkar.wakingworld.client.spear.SpearMotionClient.slamImpact();
                    SpearCamera.slamImpact(fx.a());
                } else {
                    SpearCamera.slamImpactSeen(fx.a());
                }
                ScreenShake.impact(fx.a(), 4.0F, 16.0);
            }
            case SpearFx.ARRIVE -> {
                me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
                if (mc.level.getEntity(fx.entityId()) instanceof Player) SpearAnim.start(fx.entityId(), Beat.CATCH, 0);
            }
            case SpearFx.ABORT -> me.lovkar.wakingworld.client.spear.SpearMotionClient.abort();
            // the sigil ritual at an altar (SOCKET_START/END/ABORT) and the statuses a cast landed (ELEMENT_APPLY): for everyone near, the holder too
            case SpearFx.SOCKET_START, SpearFx.SOCKET_END, SpearFx.SOCKET_ABORT, SpearFx.ELEMENT_APPLY ->
                    me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
            // AWAKEN, RITE_START, RITE_END: for everyone
            default -> me.lovkar.wakingworld.client.fx.SpearFxClient.play(fx, false);
        }
    }

    /**
     * The local player released the spear's ability (the item's client-side release, after the checks the server will make too:
     * charged, working, not refused): his hand and arms go into the ability's beat at once. Everyone else's beat starts from what the
     * server sends (the Dash, the Volley, the Chain and the Slam) or from what is seen (the throw and the catch).
     */
    public static void released(Player player, Ability ability) {
        int id = player.getId();
        overRelease(player);
        switch (ability) {
            case RIFT -> SpearAnim.start(id, Beat.THROW, 0);
            case DASH -> SpearAnim.start(id, Beat.DASH, me.lovkar.wakingworld.client.spear.SpearMotionClient.plannedDashTicks());
            case VOLLEY -> SpearAnim.start(id, Beat.VOLLEY, 0);
            case CHAIN -> SpearAnim.start(id, Beat.CHAIN, 0);
            case SLAM -> SpearAnim.start(id, Beat.SLAM, 0);
        }
    }

    /**
     * An overcharged release of the local player's own (the hold was past full charge by the overcharge ticks, by the count the release goes by:
     * the one the item reads, not last tick's): {@code overcharge_release} at his ear. The hold's ability and combo are the ones captured when it began
     * (the combo record is already rewritten by the release).
     */
    private static void overRelease(Player player) {
        Minecraft mc = Minecraft.getInstance();
        ChargeRing.Charge last = charge;
        if (player != mc.player || last == null || !last.voidBound() || mc.level == null) return;
        ChargeRing.Charge at = ChargeRing.Charge.of(last.ability(), last.combo(), player.getTicksUsingItem(), WakingConfig.spearFullChargeTicks(),
                WakingConfig.spearOverchargeTicks(), true);
        if (at.over()) playOwn(WakingSounds.SPEAR_OVERCHARGE_RELEASE.get(), 1.0F, 1.0F);
    }

    /** The spear came back into this player's hand: the catch (his own, a flash at the hand). */
    private static void caught(Player player) {
        SpearAnim.start(player.getId(), Beat.CATCH, 0);
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player && particlesOn() && mc.level != null) {
            Vec3 at = hand(player, 1.0F);
            me.lovkar.wakingworld.client.fx.SpearFxClient.particle(WakingParticles.flash(0xE6D4FF, 1.0F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
        }
    }

    /** A working spear (the client judges "hollow" only from the synced state component). */
    private static boolean working(ItemStack stack) {
        return stack.getItem() instanceof TitanSpearItem && !TitanSpearItem.hollow(stack);
    }

    private static boolean winding(Player player) {
        return player.isUsingItem() && working(player.getUseItem());
    }

    private static boolean particlesOn() {
        return Minecraft.getInstance().options.particles().get() != ParticleStatus.MINIMAL;
    }

    private static float easeOutCubic(float t) {
        float u = 1.0F - t;
        return 1.0F - u * u * u;
    }

    /** The item property of the model variants: {@code wakingworld:awakening} = the Awakening level x 0.25 (1 at level IV; 0.25 with no mirror yet). */
    public static final ResourceLocation AWAKENING = ResourceLocation.fromNamespaceAndPath("wakingworld", "awakening");

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(TitanSpearClient::registerAwakeningProperty);
    }

    /**
     * Registers {@link #AWAKENING} on the spear. NeoForge's own {@code ItemProperties.register(Item, ResourceLocation,
     * ItemPropertyFunction)} is the public one - vanilla's clamped overload is private there - but the build compiles against vanilla's
     * jar first, which only has the other, so it is called by reflection. Without it the spear keeps the Awakening I look.
     */
    private static void registerAwakeningProperty() {
        ItemPropertyFunction level = (stack, world, entity, seed) -> {
            SpearPower power = stack.get(WakingComponents.TITAN_SPEAR_POWER.get());
            return power == null ? 0.25F : Math.min(Ability.MAX_LEVEL, Math.max(1, power.level())) * 0.25F;
        };
        try {
            ItemProperties.class.getMethod("register", net.minecraft.world.item.Item.class, ResourceLocation.class, ItemPropertyFunction.class)
                    .invoke(null, WakingItems.TITAN_SPEAR.get(), AWAKENING, level);
        } catch (ReflectiveOperationException | RuntimeException e) {
            me.lovkar.wakingworld.WakingWorld.LOGGER.warn("The spear's Awakening item property did not register; it keeps the Awakening I model", e);
        }
    }

    // ---- the vein's glow in hand (plan 2 section 5: idle and charge) ----------------------------------------------

    private static void registerColors(RegisterColorHandlersEvent.Item event) {
        event.register(TitanSpearClient::veinColor, WakingItems.TITAN_SPEAR.get());
    }

    /**
     * The tint of the held model's glowing vein ({@link SpearPoses#veinTint}, tint index {@link SpearPoses#VEIN_TINT}): in a player's
     * main hand it breathes in the selected power's colour every 40 ticks, and while it is drawn it takes the colour of the power being
     * drawn and, once the charge is full, pulses fast. Any other spear - a hollow copy, one in the off hand at rest, thrown, lying,
     * dropped, framed - keeps the vein as painted (and the flat inventory icon has no tinted face at all).
     */
    private static int veinColor(ItemStack stack, int tintIndex) {
        if (tintIndex >= INLAY_TINT && tintIndex < INLAY_TINT + 6) return inlayColour(stack, tintIndex - INLAY_TINT);
        if (tintIndex != SpearPoses.VEIN_TINT) return -1;
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientLevel level = mc.level;
            if (level == null || !working(stack)) return -1;
            float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
            for (Player player : level.players()) {
                if (player.isUsingItem() && player.getUseItem() == stack) {
                    Ability ability = player.getUsedItemHand() == InteractionHand.MAIN_HAND ? TitanSpearItem.selected(stack) : Ability.RIFT;
                    // the pulse speeds up with the charge (1 + 2 f Hz): over the span from the minimum to full charge, the local player's own (a combo's too)
                    ChargeRing.Charge own = player == mc.player ? charge : null;
                    int min = own != null ? own.min() : ability.minCharge();
                    int span = own != null ? own.fullHeld() - own.min() : SpearCharge.fullPrime(ability, WakingConfig.spearFullChargeTicks()) - ability.minCharge();
                    return SpearPoses.veinTint(ability.accent(), 0.0F, player.getTicksUsingItem() + partial, min, span);
                }
                if (player.getMainHandItem() == stack) {
                    // the game time modulo 400 (ten breaths) keeps the partial tick exact in a float on an old world
                    float time = (level.getGameTime() + player.getId()) % 400L + partial;
                    return SpearPoses.veinTint(TitanSpearItem.selected(stack).accent(), time, -1.0F, 0, 1);
                }
            }
        } catch (RuntimeException e) {
            // never break the frame for a colour
        }
        return -1;
    }

    /** The tint index of the first of the six element inlays of the held models (Stone; the rest follow in {@code Rites.LANDS} order). */
    public static final int INLAY_TINT = 2;

    /**
     * The tint of one of the six inlays set into the spear's shaft (sigil plan 7): the element's colour when the spear carries it, else the same colour
     * at a fifth of its value (an unlit mark), read from the synced sigils component; a spear without sigils has six dark marks. The inlay texture is
     * grey, so the multiply gives exactly this colour.
     */
    private static int inlayColour(ItemStack stack, int element) {
        int colour = ElementFx.colour(element);
        me.lovkar.wakingworld.titanspear.sigil.SpearSigils sigils = stack.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), me.lovkar.wakingworld.titanspear.sigil.SpearSigils.NONE);
        if (sigils.has(element) && WakingConfig.spearElementGlyphs()) return 0xFF000000 | colour;
        int r = ((colour >> 16) & 0xFF) / 5, g = ((colour >> 8) & 0xFF) / 5, b = (colour & 0xFF) / 5;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    // ---- first person: the pull-back (plan 3.4) -------------------------------------------------------------

    private static void registerExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            /**
             * The hand's whole transform: with the custom poses ({@link SpearAnim#firstPerson}) it puts vanilla's base arm position back
             * and the sampled pose on it, and returns true; otherwise (the option off, a failure, an off-hand spear) it pushes the round-1
             * pull-back and returns false, so vanilla's own transform (the spear pose, equip, swing) runs on top.
             */
            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partialTick, float equipProcess, float swingProcess) {
                if (SpearAnim.firstPerson(pose, player, arm, stack, partialTick, equipProcess, swingProcess)) return true;
                if (winding(player) && player.getUseItem().getItem() == stack.getItem()) windUp(pose, player.getTicksUsingItem() + partialTick);
                return false;
            }

            /** The main hand's spear has its own third-person arm pose (the vanilla raised arm is put back by the animation when it is off). */
            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                return hand == InteractionHand.MAIN_HAND && SpearAnim.enabled() ? SpearAnim.armPose() : null;
            }
        }, WakingItems.TITAN_SPEAR.get());
    }

    /** Over the first 10 ticks the spear is pulled back (z +0.15, y +0.05, 6 degrees of X), eased out; once charged it trembles. */
    static void windUp(PoseStack pose, float useTicks) {
        float e = easeOutCubic(Math.min(1.0F, useTicks / FULL));
        pose.translate(0.0F, 0.05F * e, 0.15F * e);
        pose.mulPose(Axis.XP.rotationDegrees(-6.0F * e));
        if (useTicks > FULL) {
            double phase = (useTicks - FULL) / 20.0 * Math.PI * 2.0 * 2.0;           // 2 Hz
            pose.translate((float) (0.008 * Math.sin(phase)), (float) (0.008 * Math.sin(phase + 1.3)), 0.0F);
        }
    }

    /** The field of view tightens as the spear is drawn, by as much as the player's own FOV-effects setting allows. */
    private static void computeFov(ComputeFovModifierEvent event) {
        Player player = event.getPlayer();
        if (!winding(player) || !WakingConfig.spearScreenEffects()) return;
        double scale = Minecraft.getInstance().options.fovEffectScale().get();
        float t = Math.min(1.0F, player.getTicksUsingItem() / (float) FULL);
        // 8 % at the start of the draw, growing to 14 % at full charge (round 3 plan 3.2)
        float push = ChargeRing.fovPush(charge != null && player == Minecraft.getInstance().player ? charge.f0() : 0.0F);
        event.setNewFovModifier(event.getNewFovModifier() * (float) (1.0 - push * t * scale));
    }

    // ---- the charge report (round 3 plan 3.1) ----------------------------------------------------------------------

    /**
     * Before the tick's key handling: when the local player is using a Titan spear and the use key is up, this tick's key handling will
     * release it, and vanilla sends the release packet before the item's own {@code releaseUsing}. So the held count goes to the server now,
     * on the same connection ahead of it, and the server goes by the same count this client fires with. Only when the key handling runs
     * (no screen, no overlay), so a release that does not happen this tick sends nothing.
     */
    private static void reportCharge(ClientTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer holder = mc.player;
        if (holder == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        if (!holder.isUsingItem() || !(holder.getUseItem().getItem() instanceof TitanSpearItem) || mc.options.keyUse.isDown()) return;
        me.lovkar.wakingworld.network.WakingNet.sendChargeReport(holder.getTicksUsingItem());
    }

    // ---- walking while charging (round 3 plan 3.4) -----------------------------------------------------------------

    /**
     * While the local player charges a Titan spear (and rides nothing) his movement input is multiplied so that vanilla's x0.2 for using
     * an item leaves {@code spearChargeMoveSpeed} of walking (0.5 by default). The event fires before that x0.2 in {@code LocalPlayer.aiStep}.
     * Movement is the client's: the server checks nothing new, and sprinting stays off while using, as in vanilla.
     */
    private static void chargeMove(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(event.getEntity() instanceof LocalPlayer p) || p != mc.player) return;
        if (!p.isUsingItem() || p.isPassenger() || !(p.getUseItem().getItem() instanceof TitanSpearItem)) return;
        float scale = me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(me.lovkar.wakingworld.WakingConfig.spearChargeMoveSpeed());
        var in = event.getInput();
        in.leftImpulse *= scale;
        in.forwardImpulse *= scale;
    }

    // ---- in hand: idle and charge (plan 3.5), the charge and ready sounds --------------------------------------

    private static boolean wasWinding, readyDone;

    // the local player's own hold (round 3 plan 3.2): what the ring, the stage sounds, the hum, the vein, the FOV and the markers read
    /** His hold this tick (null when he is not drawing a spear): {@link #charge()}. */
    private static ChargeRing.Charge charge;
    /** The ability and combo flag of the hold, captured when it began (the pending pick and the combo record move on at the release), and the stage sounds played. */
    private static Ability chargeAbility;
    private static boolean chargeCombo, overReadyDone;
    private static int stageDone;
    private static ChargeLoop hum, overHum;

    /** The local player's hold of the spear this tick, or null: the HUD ring ({@link ChargeRing}) draws it. */
    public static ChargeRing.Charge charge() {
        return charge;
    }

    /** The loops of a hold end with it: the next tick finds {@link #charge} null. */
    private static void endCharge() {
        charge = null;
        chargeAbility = null;
        stageDone = 0;
        overReadyDone = false;
        ChargeMarkersFx.stop();
    }

    /** A sound at the local player's own ear (the charge cues). */
    private static void playOwn(SoundEvent sound, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    /**
     * The charge fraction of another player's hold, for his embers: from his ability (the selected one in the main hand, the throw in the off hand), no
     * combo (it is the holder's own record), 0 at or before the minimum.
     */
    private static float fractionOf(Player player) {
        Ability ability = player.getUsedItemHand() == InteractionHand.MAIN_HAND ? TitanSpearItem.selected(player.getUseItem()) : Ability.RIFT;
        return Math.max(0.0F, SpearCharge.fraction(player.getTicksUsingItem(), ability, false, WakingConfig.spearFullChargeTicks()));
    }

    /** The local player's hold this tick: the ability and combo captured at its start, the count the item will release by, the relics on the stack. */
    private static ChargeRing.Charge holdOf(LocalPlayer me, ClientLevel level) {
        ItemStack stack = me.getUseItem();
        boolean main = me.getUsedItemHand() == InteractionHand.MAIN_HAND;
        if (chargeAbility == null) {
            chargeAbility = main ? SpearKeys.displayed(stack) : Ability.RIFT;
            chargeCombo = main && SpearComboClient.open(chargeAbility, level.getGameTime() - me.getTicksUsingItem());
        }
        return ChargeRing.Charge.of(chargeAbility, chargeCombo, me.getTicksUsingItem(), WakingConfig.spearFullChargeTicks(),
                WakingConfig.spearOverchargeTicks(), ChargeRing.voidBound(stack), WakingConfig.spearComboCharge());
    }

    /**
     * The charge's own sounds, at the local player's ear: {@code charge_hum} from the minimum charge (a loop, pitched 0.8 + 0.5 f), {@code charge_stage}
     * at a third and two thirds, {@code charge_full} at full; with the Void Sigil bound {@code overcharge_hum} replaces the hum after full and
     * {@code overcharge_ready} plays when the overcharge is ready. The existing {@code charge} and {@code ready} cues stay (in {@link #clientTick}).
     */
    private static void chargeSounds(ChargeRing.Charge c) {
        Minecraft mc = Minecraft.getInstance();
        int stage = ChargeRing.stageOf(c.f());
        if (stage > stageDone) {
            stageDone = stage;
            if (stage == ChargeRing.STAGES) playOwn(WakingSounds.SPEAR_CHARGE_FULL.get(), 1.0F, 1.0F);
            else playOwn(WakingSounds.SPEAR_CHARGE_STAGE.get(), 1.0F, stage == 1 ? 1.0F : 1.15F);
        }
        if (c.over() && !overReadyDone) {
            overReadyDone = true;
            playOwn(WakingSounds.SPEAR_OVERCHARGE_READY.get(), 1.0F, 1.0F);
        }
        boolean overHumNow = c.voidBound() && c.full();
        if (c.f() >= 0.0F && !overHumNow && silent(mc, hum)) {
            hum = new ChargeLoop(WakingSounds.SPEAR_CHARGE_HUM.get(), false);
            mc.getSoundManager().play(hum);
        }
        if (overHumNow && silent(mc, overHum)) {
            overHum = new ChargeLoop(WakingSounds.SPEAR_OVERCHARGE_HUM.get(), true);
            mc.getSoundManager().play(overHum);
        }
    }

    /**
     * Whether a loop of the hold has to be (re)started: none yet, it ended, or the sound engine is not playing it (a start skipped at zero
     * volume or for want of a channel, or a sound reload that dropped it): such an instance is never ticked, so it would never end by itself.
     */
    private static boolean silent(Minecraft mc, ChargeLoop loop) {
        return loop == null || loop.isStopped() || !mc.getSoundManager().isActive(loop);
    }

    /**
     * A loop of the hold, heard at the player's own ear (relative, no distance): it ends itself the first tick the hold is no longer in the state it
     * is for. The charge hum's pitch follows the charge, 0.8 + 0.5 f.
     */
    private static final class ChargeLoop extends AbstractTickableSoundInstance {
        private final boolean over;

        ChargeLoop(SoundEvent event, boolean over) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.over = over;
            this.looping = true;
            this.delay = 0;
            this.volume = 1.0F;
            this.pitch = over ? 1.0F : ChargeRing.humPitch(0.0F);
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
        }

        @Override
        public void tick() {
            ChargeRing.Charge c = charge;
            boolean overNow = c != null && c.voidBound() && c.full();
            boolean on = c != null && (over ? overNow : c.f() >= 0.0F && !overNow);
            if (!on) {
                this.stop();
                return;
            }
            if (!over) this.pitch = ChargeRing.humPitch(c.f0());
        }
    }

    private static void clientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer me = mc.player;
        if (level == null || me == null) {
            wasWinding = false;
            readyDone = false;
            endCharge();
            FX.clear();
            return;
        }
        // the sounds in an entry hold its spear, so the weak keys alone would never let go (and a spear holds its level)
        FX.keySet().removeIf(e -> {
            boolean gone = e.isRemoved() || e.level() != level;
            // a spear on its way home that goes out within 4 blocks of its owner is caught
            if (gone && e.level() == level && e instanceof ThrownTitanSpear s && s.state() == ThrownTitanSpear.State.RETURNING
                    && s.getOwner() instanceof Player owner && owner.distanceTo(s) < 4.0F) caught(owner);
            return gone;
        });
        if (mc.isPaused()) return;                                               // the game time stands still: nothing would stop the idle embers piling up
        // the sounds are the local player's own: the charge at the start of the hold, the chime at full charge
        if (winding(me)) {
            if (!wasWinding) {
                level.playLocalSound(me.getX(), me.getY(), me.getZ(), WakingSounds.SPEAR_CHARGE.get(), SoundSource.PLAYERS, 0.9F, 1.0F, false);
                readyDone = false;
                endCharge();                                                     // a new hold: the ability and the stages are captured afresh
            }
            ChargeRing.Charge c = charge = holdOf(me, level);
            chargeSounds(c);
            if (WakingConfig.spearChargeMarkers() && !me.isSpectator()) ChargeMarkersFx.update(level, me, c);
            else ChargeMarkersFx.stop();
            if (!readyDone && me.getTicksUsingItem() >= FULL) {
                readyDone = true;
                level.playLocalSound(me.getX(), me.getY(), me.getZ(), WakingSounds.SPEAR_READY.get(), SoundSource.PLAYERS, 0.6F, 1.0F, false);
                if (particlesOn()) {
                    Vec3 at = hand(me, 1.0F);
                    level.addParticle(WakingParticles.ring(VIOLET, 0.25F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
                }
            }
            wasWinding = true;
        } else {
            wasWinding = false;
            readyDone = false;
            endCharge();
        }
        if (!particlesOn()) return;
        RandomSource rand = level.random;
        for (Player player : level.players()) {
            if (player.isSpectator() || player.isInvisible()) continue;
            if (winding(player)) {
                // two embers spiralling the blade, 0.25 out, half a radian a tick, in the colour of the power being drawn
                Vec3 base = hand(player, 1.0F).add(0.0, 0.55, 0.0);
                float t = player.getTicksUsingItem();
                int accent = player.getUsedItemHand() == InteractionHand.MAIN_HAND ? TitanSpearItem.selected(player.getUseItem()).accent() : VIOLET;
                // the embers grow from x1 at the minimum charge to x2.5 at full, for every viewer (his own count: the local player's hold, else the synced use ticks)
                float grow = ChargeRing.emberScale(player == me && charge != null ? charge.f0() : fractionOf(player));
                for (int i = 0; i < 2; i++) {
                    double a = t * 0.5 + i * Math.PI;
                    double h = ((t * 0.08 + i * 0.5) % 1.0 - 0.5) * 0.9;
                    level.addParticle(WakingParticles.ember(accent, 0.35F * grow), base.x + Math.cos(a) * 0.25, base.y + h, base.z + Math.sin(a) * 0.25, 0.0, 0.01, 0.0);
                }
            } else if (!player.isUsingItem() && working(player.getMainHandItem()) && (level.getGameTime() + player.getId()) % 10 == 0) {
                // idle: one ember every ten ticks at a random point along the blade, the selected power's colour, its size breathing over 40 ticks
                Vec3 at = hand(player, 1.0F).add(0.0, 0.2 + rand.nextDouble() * 0.9, 0.0);
                int accent = TitanSpearItem.selected(player.getMainHandItem()).accent();
                float size = 0.35F * (0.8F + 0.2F * Mth.sin((level.getGameTime() + player.getId()) * Mth.TWO_PI / 40.0F));
                level.addParticle(WakingParticles.ember(accent, size), at.x, at.y, at.z, 0.0, 0.01, 0.0);
            }
        }
    }

    /** Where the spear is held: in first person a point 0.6 forward and 0.3 right of the eye, otherwise by the hand. */
    public static Vec3 hand(Player player, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Vec3 look = player.getViewVector(partialTick);
            Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
            right = right.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
            return player.getEyePosition(partialTick).add(look.scale(0.6)).add(right.scale(0.3)).add(0.0, -0.3, 0.0);
        }
        double yaw = Math.toRadians(player.yBodyRot);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        return player.position().add(0.0, 0.95, 0.0).add(forward.scale(0.3)).add(right.scale(0.4));
    }

    // ---- the spear in the air --------------------------------------------------------------------------------

    /** What the client remembers of one spear: its sounds and where the rift's opening drop began. */
    private static final class Fx {
        FlightLoop loop;
        RiftHum hum;
        boolean humStarted;
        Vec3 from;
        boolean fromChecked;
        /** The tumble angle at which the return's ease to point-first began, or -1 before it. */
        float easeFrom = -1.0F;
    }

    private static final Map<Entity, Fx> FX = new WeakHashMap<>();

    /** Once a client tick per spear (through {@code ClientHooks.spearFlight}): the sound loops, then its effects. */
    public static void tick(ThrownTitanSpear spear) {
        Minecraft mc = Minecraft.getInstance();
        if (!(spear.level() instanceof ClientLevel)) return;
        Fx fx = FX.computeIfAbsent(spear, k -> new Fx());
        ThrownTitanSpear.State state = spear.state();
        // another player's throw: his arm goes into the throw on the spear's first ticks (his own began at his release). Only when
        // the throw can have come from the main hand: it is empty now, or the spear's leaving has not reached this client yet; a
        // main hand holding something else threw nothing (an off-hand spear keeps vanilla's look, as the holder's own does)
        if (state == ThrownTitanSpear.State.FLYING && spear.tickCount < 3 && spear.getOwner() instanceof Player thrower && thrower != mc.player
                && (thrower.getMainHandItem().isEmpty() || thrower.getMainHandItem().getItem() instanceof TitanSpearItem)) {
            SpearAnim.start(thrower.getId(), Beat.THROW, 0);
        }
        int rt = spear.riftTick();

        // the flight loop plays out and back, not while it hangs in the rift or lies on the ground
        if (state != ThrownTitanSpear.State.RIFT && state != ThrownTitanSpear.State.LYING && (fx.loop == null || fx.loop.isStopped())) {
            fx.loop = new FlightLoop(spear);
            mc.getSoundManager().play(fx.loop);
        }
        // the hum covers the pull (from tick 6) and is gone before the burst
        if (state == ThrownTitanSpear.State.RIFT && !fx.humStarted && rt >= ThrownTitanSpear.OPEN_TICKS && rt < spear.riftTicks() - HUM_FADE) {
            fx.humStarted = true;
            fx.hum = new RiftHum(spear);
            mc.getSoundManager().play(fx.hum);
        }
        // where the opening drop began: the impact point itself when the client saw the rift open (rift tick 0, the usual
        // case), else worked out from the first position seen while it is still dropping
        if (state == ThrownTitanSpear.State.RIFT && !fx.fromChecked) {
            fx.fromChecked = true;
            if (rt == 0) {
                fx.from = spear.position();
            } else if (rt < ThrownTitanSpear.OPEN_TICKS) {
                double s = rt / (double) ThrownTitanSpear.OPEN_TICKS;
                Vec3 hover = spear.centre().add(0.0, ThrownTitanSpear.HOVER, 0.0);
                Vec3 from = spear.position().subtract(hover.scale(s)).scale(1.0 / (1.0 - s));
                if (from.distanceToSqr(hover) < 100.0 * 100.0) fx.from = from;
            }
        }
        // the ribbon, the rift's tear and arms, and the burst: the FX engine's (plan 2 section 4.1)
        me.lovkar.wakingworld.client.fx.SpearFxClient.spear(spear);
    }

    /**
     * How far the renderer shifts the spear to ease its opening drop (ticks 0-5) out, relative to where the entity is
     * drawn, or null when there is nothing to do (the drop is over, or its start was never seen).
     */
    static Vec3 openingOffset(ThrownTitanSpear spear, Vec3 drawnAt, float partialTick) {
        Fx fx = FX.get(spear);
        int rt = spear.riftTick();
        // rift tick 0 is the flight's last stretch into the impact point, drawn as it is
        if (fx == null || fx.from == null || rt < 1 || rt > ThrownTitanSpear.OPEN_TICKS) return null;
        Vec3 hover = spear.centre().add(0.0, ThrownTitanSpear.HOVER, 0.0);
        float linear = Mth.clamp((rt - 1 + partialTick) / ThrownTitanSpear.OPEN_TICKS, 0.0F, 1.0F);
        Vec3 eased = fx.from.add(hover.subtract(fx.from).scale(easeOutCubic(linear)));
        return eased.subtract(drawnAt);
    }

    /**
     * The return's tumble angle in degrees: {@code free} (30 a tick) until {@code near} (0 far, 1 in the hand) rises, then
     * an ease forward from where it was to the next whole turn, so it lands point-first. Never a jump: a blend towards the
     * nearest whole turn would flip by up to 180 degrees whenever the tumble passed the half turn during the ease.
     */
    static float tumble(ThrownTitanSpear spear, float free, float near) {
        Fx fx = FX.get(spear);
        if (fx == null || (fx.easeFrom < 0.0F && near <= 0.0F)) return free % 360.0F;
        if (fx.easeFrom < 0.0F) fx.easeFrom = free;
        float target = (float) Math.ceil(fx.easeFrom / 360.0F) * 360.0F;
        return (fx.easeFrom + (target - fx.easeFrom) * near) % 360.0F;
    }

    // ---- the sounds bound to the entity ---------------------------------------------------------------------

    private abstract static class Bound extends AbstractTickableSoundInstance {
        final ThrownTitanSpear spear;

        Bound(SoundEvent event, ThrownTitanSpear spear, float volume, float pitch, boolean loop) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.spear = spear;
            this.volume = volume;
            this.pitch = pitch;
            this.looping = loop;
            this.delay = 0;
            this.x = spear.getX();
            this.y = spear.getY();
            this.z = spear.getZ();
        }

        void follow(Vec3 at) {
            this.x = at.x;
            this.y = at.y;
            this.z = at.z;
        }
    }

    /** The flight loop: follows the spear, ends when it is removed, opens its rift or lies down, pitch 0.9 + 0.3 * min(1, speed / 2.5). */
    private static final class FlightLoop extends Bound {
        FlightLoop(ThrownTitanSpear spear) {
            super(WakingSounds.SPEAR_FLIGHT.get(), spear, 0.7F, 0.9F, true);
        }

        @Override
        public void tick() {
            if (spear.isRemoved() || spear.state() == ThrownTitanSpear.State.RIFT || spear.state() == ThrownTitanSpear.State.LYING) {
                this.stop();
                return;
            }
            follow(spear.position());
            double speed = Math.sqrt(Mth.square(spear.getX() - spear.xo) + Mth.square(spear.getY() - spear.yo) + Mth.square(spear.getZ() - spear.zo));
            this.pitch = 0.9F + 0.3F * (float) Math.min(1.0, speed / ThrownTitanSpear.SPEED);
        }
    }

    /**
     * The rift hum: it stops with a three-tick fade when the spear leaves the RIFT state, and starts that fade
     * {@link #HUM_FADE} ticks before the burst, so that it never runs into it.
     */
    private static final class RiftHum extends Bound {
        private int fade = -1;

        RiftHum(ThrownTitanSpear spear) {
            super(WakingSounds.SPEAR_RIFT_HUM.get(), spear, 1.0F, 1.0F, false);
        }

        @Override
        public void tick() {
            if (spear.isRemoved()) {
                this.stop();
                return;
            }
            follow(spear.centre());
            boolean leaving = spear.state() != ThrownTitanSpear.State.RIFT || spear.riftTick() >= spear.riftTicks() - HUM_FADE;
            if (leaving && fade < 0) fade = 0;
            if (fade >= 0) {
                fade++;
                this.volume = Math.max(0.0F, 1.0F - fade / (float) HUM_FADE);
                if (fade >= HUM_FADE) this.stop();
            }
        }
    }
}
