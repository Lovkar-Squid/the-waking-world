package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/**
 * The holder's own client moves him through a Void Dash, a Void Chain's grapple or reel, and a Sky Slam (plan 2 section 2.4:
 * predicted, like vanilla's Riptide). The server never sets his velocity: it runs the same {@link SpearMotion} timelines for the
 * hits, the fall protection and the cleanup, and sends an ABORT when it refuses, which stops this. Only the local player is ever
 * moved here, and only one of the three at a time.
 *
 * <p>The dash: ticks 1-5 set the velocity to the plan's direction at 1.6 blocks a tick (less when a wall clipped the plan), tick 6
 * a short coast. The chain is moved only once the server's CHAIN_THROW packet says what the ray found (a block: a grapple; a
 * heavy mob or a colossus' part: a reel to 3 blocks from its box); the motion then starts on the hook tick, counted from the
 * release, at 1.2 blocks a tick for at most 24 ticks, and ends within 2 blocks of the hook, on sneak, or on the server's CHAIN_END.
 * The slam is predicted from the release: up, hang, then straight down until he lands. Gravity and the player's own input are
 * overridden for those ticks. The field of view widens by 10 % in a dash, by 6 % in a grapple, and dips 6 % at a slam's impact,
 * scaled by the player's own FOV-effects setting. The speed lines, the camera pitch and the arm poses are the animation and FX
 * chunks' (plan 2 W8, W9).</p>
 *
 * <p>Round 3 (plan 3 section 3.1): a charged dash is planned by its own speed and ticks (up to 40 blocks at 4 blocks a tick for 10 ticks)
 * and a charged chain's grapple by the charge the server's CHAIN_THROW names (up to 2 blocks a tick for 36 ticks). Vanilla kicks a player
 * whose move packets float for more than 80 ticks (airborne, never falling faster than 0.03125 a tick), and a long combo can float that
 * long: this class mirrors vanilla's counter and, while a spear mode or its fall-protection tail is active, lets the player sag a little
 * ({@link SpearMotion#sagCounter}) at the first tick that is not rising from a count of 60 on.</p>
 */
public final class SpearMotionClient {
    private SpearMotionClient() {
    }

    /** The widest the FOV gets in a dash, as a share of the normal one, and the tick it is back to normal. */
    static final float FOV_KICK = 0.10F;
    static final int FOV_TICKS = 12;
    /** The grapple widens the FOV by this much (up over 4 ticks, down over 6 after the end); the slam's impact narrows it by this, back over 8. */
    static final float GRAPPLE_FOV = 0.06F, SLAM_FOV = 0.06F;
    static final int GRAPPLE_FOV_UP = 4, GRAPPLE_FOV_DOWN = 6, SLAM_FOV_TICKS = 8;
    /** A chain release the server never answered is forgotten after this many ticks. */
    private static final int CHAIN_WAIT = 40;

    private enum Mode {
        NONE, DASH, GRAPPLE, SLAM
    }

    private static Mode mode = Mode.NONE;
    /**
     * The player object the motion was started for. A respawn, a change of dimension or a new world gives the client a new
     * {@link LocalPlayer}; the server has dropped the skill by then, so what was running here (or waiting for the chain's packet)
     * is forgotten rather than carried on in another place.
     */
    private static LocalPlayer owner;

    // the dash
    private static Vec3 dir = Vec3.ZERO;
    private static double length;
    /** The charge's own range, speed and ticks (the round-2 numbers at f = 0): the plan's coast is only for a dash that reached its range. */
    private static double dashRange = SpearMotion.DASH_RANGE, dashSpeed = SpearMotion.DASH_SPEED;
    private static int dashTicks = SpearMotion.DASH_TICKS;
    /** Ticks since the release; the dash's tick 1 is the one the release itself ran in. */
    private static int tick;
    private static boolean fov;
    private static int fovTick;

    // the chain: a release waiting for the server's answer, then the motion
    private static boolean chainWaiting;
    private static int sinceRelease;
    /** Ticks to wait before the grapple's motion starts (-1: none planned). */
    private static int grappleDelay = -1;
    private static boolean reel;
    private static Vec3 hook = Vec3.ZERO;
    private static int reelTargetId = -1, reelBox;
    private static int grappleTick;
    /** The charge's grapple: blocks a tick and ticks (the server's f, from CHAIN_THROW); the round-2 numbers when the packet names none. */
    private static double grappleSpeed = SpearMotion.GRAPPLE_SPEED;
    private static int grappleTicks = SpearMotion.GRAPPLE_TICKS;
    private static int grappleFovTick = -1;
    /** Ticks of the grapple's FOV still to ramp down after the end. */
    private static int fovDown;

    // the slam
    private static int slamTick;
    private static int slamFovTick = -1;

    // the sag (anti-cheat): vanilla's floating counter, and how many ticks of fall protection tail are left after a mode ended
    private static int floatCount;
    private static int tail;
    /**
     * The player's y at the previous tick's start. The tick handler runs in PlayerTickEvent.Pre, after the level has set {@code yo} to the
     * current y, so {@code getY() - yo} is always 0 there: the last move is measured against this instead.
     */
    private static double lastY = Double.NaN;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearMotionClient::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(SpearMotionClient::onFov);
    }

    /** Whether the local player is in a dash now. */
    public static boolean dashing() {
        return mode == Mode.DASH;
    }

    /** Whether the local player is grappling or being reeled by a chain now. */
    public static boolean grappling() {
        return mode == Mode.GRAPPLE;
    }

    /** Whether the local player is in a slam now. */
    public static boolean slamming() {
        return mode == Mode.SLAM;
    }

    private static boolean busy() {
        return mode == Mode.GRAPPLE || mode == Mode.SLAM;
    }

    // ---- Void Dash ----------------------------------------------------------------------------------------------

    /** Starts the predicted dash of the local player at the minimum charge (8 blocks, 1.6 a tick, 5 ticks). */
    public static void startDash(Player player, Vec3 start, Vec3 direction, double blocks) {
        startDash(player, start, direction, blocks, SpearMotion.DASH_RANGE, SpearMotion.DASH_SPEED, SpearMotion.DASH_TICKS);
    }

    /**
     * Starts the predicted dash of the local player (a hook call from the item's release; other players are not moved): {@code blocks} of
     * the charge's {@code range} that the world lets it go, {@code speed} blocks a tick for {@code ticks} ticks.
     */
    public static void startDash(Player player, Vec3 start, Vec3 direction, double blocks, double range, double speed, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (!(player instanceof LocalPlayer me) || me != mc.player || busy()) return;
        mode = Mode.DASH;
        owner = me;
        dir = direction;
        length = blocks;
        dashRange = range;
        dashSpeed = speed;
        dashTicks = ticks;
        tick = 0;
        fov = true;
        fovTick = 0;
        SpearFxClient.dash(start, start.add(direction.scale(blocks)), me.getRandom().nextLong(), true, Math.max(0.0F, (float) ((speed - SpearMotion.DASH_SPEED) / (SpearMotion.DASH_SPEED_FULL - SpearMotion.DASH_SPEED))), ticks);
    }

    /** The dash's ticks as the local player planned them (0 before any), for his arm's beat. */
    public static int plannedDashTicks() {
        return dashTicks;
    }

    // ---- Void Chain ---------------------------------------------------------------------------------------------

    /** The local player released a chain: the server's packet will say what the ray found, and the motion's clock counts from now. */
    public static void chainReleased(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (!(player instanceof LocalPlayer me) || me != mc.player || busy()) return;
        chainWaiting = true;
        sinceRelease = 0;
        owner = me;
    }

    /**
     * The server's CHAIN_THROW for the local player: {@code ids} = [what it found (0 pull, 1 reel, 2 grapple, 3 miss), the target's
     * id, the box that was hit], {@code ticks} = [the hook tick, the charge x 1000], {@code b} = the hook. A grapple or a reel is moved from the hook
     * tick on (counted from the release, less the time the packet took); a pull or a miss does not move the holder.
     */
    public static void chainThrown(SpearFx fx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || busy()) return;
        int found = fx.ids().length > 0 ? fx.ids()[0] : 3;
        boolean moves = found == 1 || found == 2;
        if (!moves || fx.ticks().length < 1) {
            chainWaiting = false;
            grappleDelay = -1;
            return;
        }
        reel = found == 1;
        // the grapple goes by the charge the server threw the chain with (ticks[1] = f x 1000), not by the holder's own count
        float f = fx.ticks().length > 1 ? Math.max(0.0F, Math.min(1.0F, fx.ticks()[1] / 1000.0F)) : 0.0F;
        grappleSpeed = SpearMotion.grappleSpeed(f);
        grappleTicks = SpearMotion.grappleTicks(f);
        hook = fx.b();
        reelTargetId = fx.ids().length > 1 ? fx.ids()[1] : -1;
        reelBox = fx.ids().length > 2 ? fx.ids()[2] : 0;
        int elapsed = chainWaiting ? sinceRelease : 0;
        grappleDelay = Math.max(0, fx.ticks()[0] - elapsed);
        chainWaiting = false;
        owner = mc.player;
    }

    /** The server let the chain go (or it ran out): the grapple ends with what is left of its speed, halved. */
    public static void chainEnd() {
        chainWaiting = false;
        grappleDelay = -1;
        if (mode == Mode.GRAPPLE) endGrapple();
    }

    /** Where the grapple or the reel is heading: the hook, or - for a reel to a mob - the middle of the box that was hit, where it is now. */
    private static Vec3 grappleTarget(Minecraft mc) {
        AABB box = reelBox(mc);
        return box != null ? box.getCenter() : hook;
    }

    private static AABB reelBox(Minecraft mc) {
        if (!reel || reelTargetId < 0 || mc.level == null) return null;
        Entity found = mc.level.getEntity(reelTargetId);
        if (!(found instanceof LivingEntity living) || !living.isAlive()) return null;
        List<AABB> boxes = SpearSkills.hitBoxes(living);
        return boxes.get(Math.min(Math.max(reelBox, 0), boxes.size() - 1));
    }

    private static void beginGrapple() {
        mode = Mode.GRAPPLE;
        grappleTick = 0;
        grappleFovTick = 0;
    }

    private static void endGrapple() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me != null) me.setDeltaMovement(SpearMotion.grappleExit(me.getDeltaMovement(), hook.y > me.getEyeY()));
        mode = Mode.NONE;
        grappleDelay = -1;
        grappleFovTick = -1;
        fovDown = GRAPPLE_FOV_DOWN;
        tail = SpearMotion.NO_FALL_CAP;
    }

    // ---- Sky Slam -----------------------------------------------------------------------------------------------

    /** Starts the predicted slam of the local player (a hook call from the item's release; the server refuses with an ABORT). */
    public static void startSlam(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (!(player instanceof LocalPlayer me) || me != mc.player || busy()) return;
        mode = Mode.SLAM;
        owner = me;
        slamTick = 0;
        fov = false;
        SpearFxClient.slam(me.getId(), me.getRandom().nextLong(), true);
    }

    /** The server's SLAM_IMPACT: the slam is over where he stands, and the FOV dips. */
    public static void slamImpact() {
        Minecraft mc = Minecraft.getInstance();
        if (mode == Mode.SLAM && mc.player != null) mc.player.setDeltaMovement(Vec3.ZERO);
        if (mode == Mode.SLAM) mode = Mode.NONE;
        slamFovTick = 0;
    }

    // ---- stopping -----------------------------------------------------------------------------------------------

    /**
     * A combo release of a moving ability (a dash, a chain or a slam) cuts what the local player is doing first (round 3 plan 3.3), as the
     * server cuts its own running moving skills: a grapple is let go (as the server's CHAIN_END would), a dash's travel stops with what is left
     * of its speed cut to the exit speed, a slam's leap ends with no dive and no impact, and a chain released a moment ago that has not
     * hooked yet moves nobody. The fall-protection tail runs while he is in the air. A busy mode does not block a combo release: it is
     * ended here, before the new motion starts, so {@link #startDash}, {@link #chainReleased} and {@link #startSlam} find nothing busy.
     */
    public static void cut(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (!(player instanceof LocalPlayer me) || me != mc.player) return;
        boolean any = mode != Mode.NONE || chainWaiting || grappleDelay >= 0;
        if (!any) return;
        switch (mode) {
            case GRAPPLE -> endGrapple();
            case DASH -> {
                Vec3 v = me.getDeltaMovement();
                double speed = v.length();
                if (speed > SpearMotion.DASH_EXIT_SPEED) me.setDeltaMovement(v.scale(SpearMotion.DASH_EXIT_SPEED / speed));
                fov = false;
            }
            case SLAM -> SpearFxClient.cancelSlam();
            default -> {
            }
        }
        mode = Mode.NONE;
        chainWaiting = false;
        grappleDelay = -1;
        if (!me.onGround()) tail = SpearMotion.NO_FALL_CAP;
        SpearComboClient.cutSound();
    }

    /** The server refused the use (or the holder mounted, died...): the predicted motion stops and the effect with it. */
    public static void abort() {
        Minecraft mc = Minecraft.getInstance();
        if (mode != Mode.NONE && mc.player != null) {
            Vec3 v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
        }
        mode = Mode.NONE;
        fov = false;
        chainWaiting = false;
        grappleDelay = -1;
        tail = 0;
        SpearFxClient.cancelDash();
        SpearFxClient.cancelSlam();
        // the hand and arms of the refused use go back too, and the camera's kick with them
        if (mc.player != null) SpearAnim.end(mc.player.getId());
    }

    private static void onPlayerTick(PlayerTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(event.getEntity() instanceof LocalPlayer me) || me != mc.player) return;
        if (owner != null && owner != me) {
            // a new player object (respawn, another dimension, another world): nothing of the old one's motion carries over
            owner = null;
            mode = Mode.NONE;
            chainWaiting = false;
            grappleDelay = -1;
            grappleFovTick = -1;
            tail = 0;
            floatCount = 0;
            lastY = Double.NaN;
        }
        if (fov && ++fovTick > FOV_TICKS) fov = false;
        if (grappleFovTick >= 0) grappleFovTick++;
        if (fovDown > 0 && mode != Mode.GRAPPLE) fovDown--;
        if (slamFovTick >= 0 && ++slamFovTick > SLAM_FOV_TICKS) slamFovTick = -1;
        if (chainWaiting && ++sinceRelease > CHAIN_WAIT) chainWaiting = false;
        if (grappleDelay >= 0 && mode == Mode.NONE && grappleDelay-- == 0) {
            grappleDelay = -1;
            if (!me.isPassenger() && !me.isFallFlying() && me.isAlive()) beginGrapple();
        }
        if (mode != Mode.NONE && (me.isPassenger() || me.isFallFlying() || !me.isAlive())) {
            if (mode == Mode.GRAPPLE) endGrapple();
            mode = Mode.NONE;
            tail = 0;
        }
        boolean was = mode != Mode.NONE;
        if (mode != Mode.NONE) move(mc, me);
        if (was && mode == Mode.NONE && tail == 0 && !me.onGround()) tail = SpearMotion.NO_FALL_CAP;   // a mode ended in the air: its fall protection tail
        sag(me);
    }

    /** One tick of the running mode: the velocity it sets for the player's next movement. */
    private static void move(Minecraft mc, LocalPlayer me) {
        switch (mode) {
            case DASH -> {
                tick++;
                if (tick > dashTicks + 1) {
                    mode = Mode.NONE;
                    return;
                }
                me.setDeltaMovement(SpearMotion.dashVelocity(dir, tick, length, dashRange, dashSpeed, dashTicks));
                me.fallDistance = 0.0F;
            }
            case GRAPPLE -> {
                grappleTick++;
                Vec3 eye = me.getEyePosition();
                AABB box = reelBox(mc);
                double near = reel ? (box != null ? SpearMotion.distanceToBox(box, eye) : eye.distanceTo(hook)) : eye.distanceTo(hook);
                double stop = reel ? SpearMotion.REEL_DISTANCE : SpearMotion.GRAPPLE_END;
                if (grappleTick > grappleTicks || me.isShiftKeyDown() || near <= stop) {
                    endGrapple();
                    return;
                }
                me.setDeltaMovement(SpearMotion.grappleVelocity(eye, grappleTarget(mc), grappleSpeed));
                me.fallDistance = 0.0F;
            }
            case SLAM -> {
                slamTick++;
                // from the dive on, the first tick he is on the ground (or in water) is the landing: the server decides the impact
                if (slamTick >= SpearMotion.SLAM_DIVE_START && (me.onGround() || me.isInWater() || me.isInLava() || slamTick > SpearMotion.SLAM_DIVE_END)) {
                    me.setDeltaMovement(Vec3.ZERO);
                    me.fallDistance = 0.0F;
                    mode = Mode.NONE;
                    return;
                }
                me.setDeltaMovement(SpearMotion.slamVelocity(slamTick, me.getDeltaMovement(), me.getLookAngle()));
                me.fallDistance = 0.0F;
            }
            default -> {
            }
        }
    }

    /**
     * Mirrors vanilla's floating counter on every client tick and, while a spear mode or its fall-protection tail runs, lets the player sag
     * ({@link SpearMotion#sagCounter}): the previous tick's move is read from his own position, the velocity for the next one from what is
     * about to be used (a mode's plan, or vanilla's own after the mode ended).
     */
    private static void sag(LocalPlayer me) {
        boolean airborne = !me.onGround() && !me.isInWater() && !me.isInLava() && !me.onClimbable() && !me.getAbilities().flying && !me.isFallFlying();
        if (!airborne) tail = 0;
        else if (mode == Mode.NONE && tail > 0) tail--;
        boolean active = mode != Mode.NONE || tail > 0;
        Vec3 v = me.getDeltaMovement();
        // the move the last tick made (vanilla's dy of the packet it sent); none is known on the first tick of a player
        double dy = Double.isNaN(lastY) ? 0.0 : me.getY() - lastY;
        lastY = me.getY();
        SpearMotion.Sag next = SpearMotion.sagCounter(floatCount, airborne, dy, v.y, active);
        floatCount = next.count();
        if (next.sag()) me.setDeltaMovement(v.x, SpearMotion.SAG_VELOCITY, v.z);     // its own move is below -0.03125: vanilla's counter resets
    }

    private static void onFov(ComputeFovModifierEvent event) {
        if (event.getPlayer() != Minecraft.getInstance().player) return;
        double kick = 0.0;
        if (fov) {
            float t = fovTick;
            kick += FOV_KICK * (t <= 3.0F ? t / 3.0F : Math.max(0.0F, 1.0F - (t - 3.0F) / (FOV_TICKS - 3.0F)));
        }
        if (mode == Mode.GRAPPLE) {
            kick += GRAPPLE_FOV * Math.min(1.0F, (grappleFovTick + 1) / (float) GRAPPLE_FOV_UP);
        } else if (fovDown > 0) {
            kick += GRAPPLE_FOV * fovDown / (float) GRAPPLE_FOV_DOWN;
        }
        if (slamFovTick >= 0) kick -= SLAM_FOV * Math.max(0.0F, 1.0F - slamFovTick / (float) SLAM_FOV_TICKS);
        if (kick == 0.0) return;
        double scale = Minecraft.getInstance().options.fovEffectScale().get();
        event.setNewFovModifier(event.getNewFovModifier() * (float) (1.0 + kick * scale));
    }
}
