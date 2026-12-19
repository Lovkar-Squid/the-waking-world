package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.spear.SpearPoses.Beat;
import me.lovkar.wakingworld.client.spear.SpearPoses.Pose;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.titanspear.Ability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;
import net.neoforged.neoforge.client.IArmPoseTransformer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The spear's custom animations (plan 2 section 5, W9): what each player's hand and arms do while he holds, draws, swings and uses
 * the Titan's Void Spear. {@link SpearPoses} has the numbers; this keeps one live beat per entity ({@code Dash}, {@code Chain}...)
 * with its own clock, and applies a sampled pose in two places:
 * <ul>
 * <li><b>first person</b> - {@code IClientItemExtensions.applyForgeHandTransform} ({@link #firstPerson}) takes over the whole hand
 * transform, so it puts vanilla's base arm position back first and then the pose;</li>
 * <li><b>third person</b> - an {@code ArmPose} extension ({@link #SPEAR_POSE}, linked by {@code META-INF/enumextensions.json} and
 * {@code enumExtensions} in neoforge.mods.toml) whose transformer ({@link #transform}) sets the arm angles, plus the body's lean and turn
 * from {@code RenderPlayerEvent.Pre/Post}.</li>
 * </ul>
 * Order of what a hand shows: the charge, a live beat, a melee swing, the idle pose. Any failure here is logged once and puts the
 * round-1 look back (the pull-back in the hand, vanilla's raised arm with the body motion only); so does the client option
 * {@code spearCustomPoses} turned off. Time is this class's own client-tick counter, which stands still while the game is paused.
 */
public final class SpearAnim {
    private SpearAnim() {
    }

    /**
     * The third-person arm pose (the constant {@code WAKINGWORLD_SPEAR_POSE} added to {@code HumanoidModel.ArmPose}). Its static
     * initialiser touches only its own fields: the enum extension reads this field while ArmPose itself is being initialised.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static final EnumProxy SPEAR_POSE = new EnumProxy(HumanoidModel.ArmPose.class, false, (IArmPoseTransformer) SpearAnim::transform);

    /** The most ticks any entry lives, whatever it waits for. */
    private static final int MAX_TICKS = 160;
    private static final int SWEEP_GAP = 20;

    private static final class Entry {
        Beat beat;
        int variant;
        long start;
        int hook = -1, impact = -1, released = -1;
        /** The pose the hand showed when the beat began (the last charge sample, or the ability's full draw): every beat starts on it. */
        final Pose from = new Pose();
    }

    /** The last charge pose sampled for an entity and the tick it was sampled: what its hand showed when the draw ended. */
    private static final class Drawn {
        final Pose pose = new Pose();
        long at;
    }

    /** How many ticks old a sampled charge pose may be and still be the one a beat that starts now was released from. */
    private static final int DRAWN_FRESH = 10;

    /**
     * The pose the hand showed when a use began while a beat still played (a combo, round 3 plan 3.3): its charge blends from it, not from rest,
     * over {@link SpearPoses#COMBO_BLEND} ticks. Kept for the length of the charge.
     */
    private static final class ComboFrom {
        final Pose pose = new Pose();
        boolean active;
        /** The use's ticks (with the partial) when the snapshot was taken: the blend's clock runs from there. */
        float at;
        /** The use's whole ticks at the last sample: a smaller count is a new use. */
        int lastTicks;
    }

    private static final Map<Integer, Entry> LIVE = new HashMap<>();
    private static final Map<Integer, Drawn> DRAWN = new HashMap<>();
    private static final Map<Integer, ComboFrom> COMBO_FROM = new HashMap<>();
    /** One melee swing in progress per entity: whether it is a sweep, and when the last one began. */
    private static final class Swing {
        boolean active, sweep;
        long began = Long.MIN_VALUE / 2;
    }

    private static final Map<Integer, Swing> SWINGS = new HashMap<>();

    private static long tick;
    /** The tick the local player's last client-side sweep event came, -1 for none (or taken by the swing it marked). */
    private static long sweepAt = -1;
    private static boolean broken, logged;

    // the pose sampled for the player being rendered now (third person), read by transform
    private static final Pose SCRATCH = new Pose();
    private static int scratchId = Integer.MIN_VALUE;
    // the first-person hand's and the camera's own samples (render thread, never nested), and the pose of a player not sampled
    private static final Pose HAND = new Pose(), CAMERA = new Pose();
    private static final Pose REST = SpearPoses.rest();
    private static boolean leaned;
    private static float leanYaw, leanDegrees;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearAnim::onClientTick);
        NeoForge.EVENT_BUS.addListener(SpearAnim::onLoggingOut);
        // after everyone else: the last say about the arm poses and the pose stack
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpearAnim::onRenderPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpearAnim::onRenderPost);
        // the same moment the server judges a sweep (SpearGuard.onSweep): after the other mods have had their say
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SpearAnim::onSweep);
    }

    /**
     * The extension's constant, or null while the extension is not applied. (The proxy is a raw type: the build's classpath has the vanilla
     * {@code ArmPose}, which only the game's own loader makes an extensible enum.)
     */
    public static HumanoidModel.ArmPose armPose() {
        try {
            return (HumanoidModel.ArmPose) SPEAR_POSE.getValue();
        } catch (RuntimeException e) {
            // EnumProxy.getValue throws (a NullPointerException) when the extension was never applied
            failed("the arm pose extension", e);
            return null;
        }
    }

    /** Whether the custom poses are in use: the option, the extension applied, and nothing failed yet. */
    public static boolean enabled() {
        return !broken && WakingConfig.spearCustomPoses() && armPose() != null;
    }

    private static void failed(String where, Throwable t) {
        broken = true;
        if (!logged) {
            logged = true;
            WakingWorld.LOGGER.error("The spear's custom animation failed in {}; the round-1 look is back for this session", where, t);
        }
    }

    // ---- the beats ---------------------------------------------------------------------------------------------

    private static boolean own(int id) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getId() == id;
    }

    /** A beat begins for an entity (replacing the one it had; the same beat again within 3 ticks is the same one). */
    public static void start(int id, Beat beat, int variant) {
        Entry old = LIVE.get(id);
        if (old != null && old.beat == beat && tick - old.start < 3) return;
        Entry e = new Entry();
        e.beat = beat;
        e.variant = variant;
        e.start = tick;
        // the pose at release: the charge the hand was last drawn in (tremble and all), else the ability's full draw
        Drawn d = DRAWN.get(id);
        Ability draw = SpearPoses.drawOf(beat);
        if (d != null && tick - d.at <= DRAWN_FRESH) e.from.set(d.pose);
        else if (draw != null) SpearPoses.settled(draw, e.from);
        else e.from.set(REST);
        LIVE.put(id, e);
        if (own(id)) SpearCamera.began(beat, variant);
    }

    /** The server's CHAIN_THROW told what the ray found: {@code mode} 0 pull, 1 reel, 2 grapple, 3 miss, and the tick the hook lands. */
    public static void chainFound(int id, int mode, int hookTick) {
        Entry e = LIVE.get(id);
        if (e == null || e.beat != Beat.CHAIN) {
            start(id, Beat.CHAIN, mode);
            e = LIVE.get(id);
        }
        e.variant = mode;
        e.hook = Math.max(1, hookTick);
    }

    /** The chain was let go. */
    public static void chainEnd(int id) {
        Entry e = LIVE.get(id);
        if (e != null && e.beat == Beat.CHAIN && e.released < 0) e.released = (int) (tick - e.start);
    }

    /** The slam landed. */
    public static void slamImpact(int id) {
        Entry e = LIVE.get(id);
        if (e != null && e.beat == Beat.SLAM && e.impact < 0) e.impact = (int) (tick - e.start);
    }

    /** The beat is over (a refused use, a new level). */
    public static void end(int id) {
        LIVE.remove(id);
        SWINGS.remove(id);
    }

    /** Whether the entity is in a beat of {@code beat} now. */
    public static boolean in(int id, Beat beat) {
        Entry e = LIVE.get(id);
        return e != null && e.beat == beat;
    }

    /** Forgets everything. */
    public static void clear() {
        LIVE.clear();
        SWINGS.clear();
        DRAWN.clear();
        COMBO_FROM.clear();
        scratchId = Integer.MIN_VALUE;
        leaned = false;
        sweepAt = -1;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (!LIVE.isEmpty() || !SWINGS.isEmpty()) clear();
            return;
        }
        if (mc.isPaused()) return;
        tick++;
        for (Iterator<Map.Entry<Integer, Entry>> it = LIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Entry> m = it.next();
            Entry e = m.getValue();
            long age = tick - e.start;
            Entity who = mc.level.getEntity(m.getKey());
            if (who == null || who.isRemoved() || age > MAX_TICKS || age > SpearPoses.end(e.beat, e.variant, e.hook, e.impact, e.released) + 2) it.remove();
        }
        DRAWN.values().removeIf(d -> tick - d.at > MAX_TICKS);
        // a use that is over (or a player no longer here) forgets its combo snapshot, even when no frame drew him in between
        COMBO_FROM.keySet().removeIf(id -> !(mc.level.getEntity(id) instanceof Player p) || !charging(p));
        SWINGS.keySet().removeIf(id -> {
            Entity who = mc.level.getEntity(id);
            return who == null || who.isRemoved();
        });
    }

    private static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void onSweep(SweepAttackEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.getEntity().level().isClientSide() || event.getEntity() != mc.player) return;
        if (event.isCanceled() || !event.isSweeping() || !(event.getEntity().getMainHandItem().getItem() instanceof TitanSpearItem)) return;
        sweepAt = tick;
    }

    private static float time(Entry e, float partial) {
        return (float) (tick - e.start) + partial;
    }

    // ---- sampling -----------------------------------------------------------------------------------------------

    private static boolean working(ItemStack stack) {
        return stack.getItem() instanceof TitanSpearItem && !TitanSpearItem.hollow(stack);
    }

    /**
     * The ability a use in this hand fires: the Rift in the off hand; in the main hand the local player's is the one his screen shows (the
     * pending pick first, through {@code spearUseAbility}, round 3 plan 3.3 - the use fires it on both sides), another player's the stack's.
     */
    private static Ability abilityIn(Player player, InteractionHand hand, ItemStack stack) {
        if (hand != InteractionHand.MAIN_HAND) return Ability.RIFT;
        return own(player.getId()) ? WakingWorld.hooks.spearUseAbility(player.getMainHandItem()) : TitanSpearItem.selected(stack);
    }

    /** True when the entity is drawing a working spear in its main hand. */
    private static boolean charging(Player player) {
        return player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND && working(player.getUseItem());
    }

    /** The live beat's pose, or false when there is none (or it is over, and is forgotten). */
    private static boolean beat(int id, float partial, Pose out) {
        return beat(id, partial, out, false);
    }

    /** The same; {@code keep} leaves a beat that is over where it is (a combo's snapshot only looks). */
    private static boolean beat(int id, float partial, Pose out, boolean keep) {
        Entry e = LIVE.get(id);
        if (e == null) return false;
        float t = time(e, partial);
        if (t >= SpearPoses.end(e.beat, e.variant, e.hook, e.impact, e.released)) {
            if (!keep) LIVE.remove(id);
            return false;
        }
        SpearPoses.beat(e.beat, e.variant, t, e.hook, e.impact, e.released, e.from, out);
        return true;
    }

    /** A melee swing's beat for this entity at progress {@code p}, deciding on its first sight whether it is a sweep. */
    private static void swing(Player player, float p, Pose out) {
        Swing s = SWINGS.computeIfAbsent(player.getId(), k -> new Swing());
        if (!s.active) {
            s.active = true;
            boolean sweep;
            if (own(player.getId())) {
                // the event came in the attack's tick, the swing shows a tick or more later (SpearPoses.SWEEP_SEEN); one sweep, one swing
                sweep = SpearPoses.ownSweep(tick, sweepAt);
                sweepAt = -1;
            } else {
                // cosmetic: the server's own rule (SpearGuard.takeSweep) is the one that decides the damage
                sweep = player.onGround() && !player.isSprinting() && tick - s.began >= SWEEP_GAP;
            }
            s.sweep = sweep;
            s.began = tick;
        }
        SpearPoses.swing(s.sweep ? Beat.SWEEP : Beat.THRUST, p, out);
    }

    private static void swingOver(Player player) {
        Swing s = SWINGS.get(player.getId());
        if (s != null) s.active = false;
    }

    /**
     * The pose of a player's main arm at {@code partial}: the charge, the live beat, the melee swing, the idle pose. First person
     * (the local player's hand) and third person share this; {@code swingProcess} is vanilla's own 0..1 swing progress.
     */
    private static void sample(Player player, float partial, float swingProcess, Pose out) {
        if (charging(player)) {
            Ability ability = abilityIn(player, InteractionHand.MAIN_HAND, player.getUseItem());
            int using = player.getTicksUsingItem();
            float useTicks = using + partial;
            // a use that begins while a beat still plays (the next ability inside the combo window) charges from the pose the hand shows then,
            // not from rest. The snapshot is taken on the first frame the use is drawn and kept: the local player's use begins in the tick's
            // key handling and his entity tick counts it once before any frame, so that frame is already a tick or so into the use, and the
            // blend's own clock starts there (the hand does not jump on it)
            ComboFrom cf = COMBO_FROM.get(player.getId());
            if (cf == null || using < cf.lastTicks) {
                if (cf == null) {
                    cf = new ComboFrom();
                    COMBO_FROM.put(player.getId(), cf);
                }
                cf.active = beat(player.getId(), partial, cf.pose, true);
                cf.at = useTicks;
            }
            cf.lastTicks = using;
            if (cf.active) SpearPoses.chargeFrom(ability, useTicks, useTicks - cf.at, cf.pose, out);
            else SpearPoses.charge(ability, useTicks, out);
            // remembered for the beat the release starts: it begins on this very pose, so the release does not jump
            Drawn d = DRAWN.computeIfAbsent(player.getId(), k -> new Drawn());
            d.pose.set(out);
            d.at = tick;
            return;
        }
        COMBO_FROM.remove(player.getId());                                    // not charging: the next use takes a new snapshot
        if (beat(player.getId(), partial, out)) return;
        if (swingProcess > 0.0F && swingProcess < 1.0F) {
            swing(player, swingProcess, out);
            return;
        }
        swingOver(player);
        SpearPoses.idle(tick + partial + player.getId() * 7.0F, out);
    }

    /** The camera's pitch kick for the local player now, in degrees (0 when there is none). */
    public static float cameraPitch(float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || LIVE.isEmpty()) return 0.0F;
        Entry e = LIVE.get(mc.player.getId());
        if (e == null) return 0.0F;
        float t = time(e, partial);
        if (t >= SpearPoses.end(e.beat, e.variant, e.hook, e.impact, e.released)) return 0.0F;
        SpearPoses.beat(e.beat, e.variant, t, e.hook, e.impact, e.released, e.from, CAMERA);
        return CAMERA.get(SpearPoses.PITCH);
    }

    /** The local player's live beat of this kind: its tick offsets, for the camera. {@code {since start, hook, released, variant}} or null. */
    public static int[] chainState() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        Entry e = LIVE.get(mc.player.getId());
        if (e == null || e.beat != Beat.CHAIN) return null;
        return new int[]{(int) (tick - e.start), e.hook, e.released, e.variant};
    }

    // ---- first person -------------------------------------------------------------------------------------------

    /**
     * The hand transform of the local player's spear (a hook of {@code applyForgeHandTransform}): vanilla's base arm position, then the
     * sampled pose and the equip roll. Returns false (nothing touched) when it is not for the custom poses: the option is off or
     * failed, the stack is not the main hand's, or an off-hand spear.
     */
    public static boolean firstPerson(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partial, float equip, float swingProcess) {
        if (!enabled() || arm != player.getMainArm() || !(stack.getItem() instanceof TitanSpearItem)) return false;
        try {
            Pose p = HAND;
            sample(player, partial, swingProcess, p);
            float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
            // what vanilla's own transform would have put there before the use pose: applyItemArmTransform
            pose.translate(side * 0.56F, -0.52F - 0.6F * equip, -0.72F);
            pose.translate(side * p.get(SpearPoses.TX), p.get(SpearPoses.TY), p.get(SpearPoses.TZ));
            // the roll of the equip: 25 degrees to 0, ease-out-back
            float roll = 25.0F * (1.0F - SpearPoses.easeOutBack(1.0F - Mth.clamp(equip, 0.0F, 1.0F)));
            pose.mulPose(Axis.XP.rotationDegrees(p.get(SpearPoses.RX)));
            pose.mulPose(Axis.YP.rotationDegrees(side * p.get(SpearPoses.RY)));
            pose.mulPose(Axis.ZP.rotationDegrees(side * (p.get(SpearPoses.RZ) + roll)));
            return true;
        } catch (RuntimeException e) {
            failed("the first-person hand", e);
            return false;
        }
    }

    // ---- third person -------------------------------------------------------------------------------------------

    /** Every player drawn: samples his pose once, puts the spear pose on the arms that need it, and leans the body. */
    private static void onRenderPre(RenderPlayerEvent.Pre event) {
        leaned = false;
        scratchId = Integer.MIN_VALUE;
        try {
            Player player = event.getEntity();
            ItemStack main = player.getMainHandItem();
            boolean holds = main.getItem() instanceof TitanSpearItem;
            boolean live = LIVE.containsKey(player.getId());
            if (!holds && !live) return;
            float partial = event.getPartialTick();
            sample(player, partial, player.getAttackAnim(partial), SCRATCH);
            scratchId = player.getId();
            Pose p = SCRATCH;
            if (enabled()) {
                PlayerModel<?> model = event.getRenderer().getModel();
                HumanoidModel.ArmPose spear = armPose();
                boolean rightMain = player.getMainArm() == HumanoidArm.RIGHT;
                // using the spear is vanilla's raised arm until here; a beat with no spear in the hand has no pose at all
                if (charging(player) || live) {
                    if (rightMain) model.rightArmPose = spear;
                    else model.leftArmPose = spear;
                }
                // the other arm is blended in by its weight (SpearPoses.offArm), so it is ours as soon as the weight is above 0. While an
                // item is in use the game poses only the using arm, so then the main arm's call poses this one too (SpearRig.apply)
                if (p.get(SpearPoses.OFF) > 0.0F) {
                    if (rightMain) model.leftArmPose = spear;
                    else model.rightArmPose = spear;
                }
            }
            float lean = p.get(SpearPoses.LEAN);
            if (Math.abs(lean) > 0.01F) {
                // about the feet, in the body's own frame: forward is where the body faces. A rotation undone in Post rather than a
                // pushPose: if a later listener cancels this event there is no Post, and an unpopped pose would break the frame
                // (the dispatcher's own pop takes a leftover rotation away instead)
                leanYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
                leanDegrees = lean;
                lean(event.getPoseStack(), leanYaw, leanDegrees);
                leaned = true;
            }
        } catch (RuntimeException e) {
            failed("the third-person pose", e);
            scratchId = Integer.MIN_VALUE;
        }
    }

    private static void onRenderPost(RenderPlayerEvent.Post event) {
        if (leaned) {
            leaned = false;
            lean(event.getPoseStack(), leanYaw, -leanDegrees);
        }
        scratchId = Integer.MIN_VALUE;
    }

    /** Tilts the pose stack {@code degrees} forward about the feet for a body facing {@code yaw}; the same with -degrees undoes it. */
    private static void lean(PoseStack stack, float yaw, float degrees) {
        stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        stack.mulPose(Axis.XP.rotationDegrees(degrees));
        stack.mulPose(Axis.YP.rotationDegrees(yaw));
    }

    /**
     * The {@code ArmPose} transformer: sets the arms' angles from the pose sampled for this player (or the rest pose when there is
     * none), and the body's turn and the arms' pivot for a sweep ({@link SpearRig#apply}: while the spear is drawn the main arm's call
     * poses the other arm too). {@code model.attackTime} is zeroed: the swing is ours. Never throws.
     */
    private static void transform(HumanoidModel<?> model, LivingEntity entity, HumanoidArm arm) {
        try {
            Pose p = scratchId == entity.getId() ? SCRATCH : REST;
            SpearRig.apply(model.rightArm, model.leftArm, model.body, arm, entity.getMainArm(), entity.isUsingItem(), entity.getOffhandItem().isEmpty(), p);
            model.attackTime = 0.0F;
        } catch (RuntimeException e) {
            failed("the arm transform", e);
        }
    }
}
