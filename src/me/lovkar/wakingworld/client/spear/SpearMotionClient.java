package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The holder's own client moves him through a Void Dash (plan 2 section 2.4: predicted, like vanilla's Riptide). The server
 * never sets his velocity: it runs the same {@link SpearMotion} timeline for the hits and the fall protection, and sends an
 * ABORT when it refuses, which stops this. Only the local player is ever moved here.
 *
 * <p>Ticks 1-5 set the velocity to the plan's direction at 1.6 blocks a tick (less when a wall clipped the plan), tick 6 a short
 * coast; gravity and the player's own input are overridden for those ticks. The field of view widens by 10 % over the first
 * 3 ticks and comes back by tick 12, scaled by the player's own FOV-effects setting. The speed lines, the camera pitch and
 * the arm poses are the animation and FX chunks' (plan 2 W8, W9).</p>
 */
public final class SpearMotionClient {
    private SpearMotionClient() {
    }

    /** The widest the FOV gets, as a share of the normal one. */
    static final float FOV_KICK = 0.10F;
    /** The FOV is back to normal this many ticks after the release. */
    static final int FOV_TICKS = 12;

    private static boolean moving;
    private static Vec3 dir = Vec3.ZERO;
    private static double length;
    /** Ticks since the release; the dash's tick 1 is the one the release itself ran in. */
    private static int tick;
    private static boolean fov;
    private static int fovTick;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearMotionClient::onPlayerTick);
        NeoForge.EVENT_BUS.addListener(SpearMotionClient::onFov);
    }

    /** Whether the local player is in a dash now. */
    public static boolean dashing() {
        return moving;
    }

    /** Starts the predicted dash of the local player (a hook call from the item's release; other players are not moved). */
    public static void startDash(Player player, Vec3 start, Vec3 direction, double blocks) {
        Minecraft mc = Minecraft.getInstance();
        if (!(player instanceof LocalPlayer me) || me != mc.player) return;
        moving = true;
        dir = direction;
        length = blocks;
        tick = 0;
        fov = true;
        fovTick = 0;
        SpearFallbackFx.dash(start, start.add(direction.scale(blocks)), me.getRandom().nextLong(), true);
    }

    /** The server refused the use (or the holder mounted, died...): the predicted motion stops and the effect with it. */
    public static void abort() {
        Minecraft mc = Minecraft.getInstance();
        if (moving && mc.player != null) {
            Vec3 v = mc.player.getDeltaMovement();
            mc.player.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
        }
        moving = false;
        fov = false;
        SpearFallbackFx.cancelDash();
    }

    private static void onPlayerTick(PlayerTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(event.getEntity() instanceof LocalPlayer me) || me != mc.player) return;
        if (fov && ++fovTick > FOV_TICKS) fov = false;
        if (!moving) return;
        if (me.isPassenger() || me.isFallFlying() || !me.isAlive()) {
            moving = false;
            return;
        }
        tick++;
        if (tick > SpearMotion.DASH_TICKS + 1) {
            moving = false;
            return;
        }
        me.setDeltaMovement(SpearMotion.dashVelocity(dir, tick, length));
        me.fallDistance = 0.0F;
    }

    private static void onFov(ComputeFovModifierEvent event) {
        if (!fov || event.getPlayer() != Minecraft.getInstance().player) return;
        float t = fovTick;
        float kick = t <= 3.0F ? t / 3.0F : Math.max(0.0F, 1.0F - (t - 3.0F) / (FOV_TICKS - 3.0F));
        double scale = Minecraft.getInstance().options.fovEffectScale().get();
        event.setNewFovModifier(event.getNewFovModifier() * (float) (1.0 + FOV_KICK * kick * scale));
    }
}
