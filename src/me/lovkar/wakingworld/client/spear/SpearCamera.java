package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.ScreenShake;
import me.lovkar.wakingworld.client.fx.ScreenFx;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import me.lovkar.wakingworld.client.spear.SpearPoses.Beat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * What the spear does to the local player's camera and screen (plan 2 sections 4.2-4.5), beyond the field of view, which is
 * already {@code TitanSpearClient.computeFov} (the charge) and {@code SpearMotionClient.onFov} (dash, grapple, slam) - nothing here
 * touches the FOV, so a kick is never made twice:
 * <ul>
 * <li>the pitch kicks of the beats ({@link SpearPoses#PITCH}: dash up 2, volley up 0.8 a wave, catch down 1.5, slam down 6), added to
 * the camera's angle only, never to where he looks, scaled by the mod's own {@code cameraShake} option;</li>
 * <li>the speed lines of a dash (6 ticks) and of a grapple, and the white flash, the violet vignette and the ripple at a slam's
 * impact ({@link ScreenFx}, which keeps to its own options and to vanilla's screen-effect scale);</li>
 * <li>the shake of a taut chain: {@code 0.0375} a tick into {@link ScreenShake}, which decays by 0.8 a tick, so it settles at 0.15.</li>
 * </ul>
 * Only ever the local player's own.
 */
public final class SpearCamera {
    private SpearCamera() {
    }

    /** Degrees of shake added each tick the chain is taut: 0.8 decay a tick settles it at 0.15. */
    static final float TAUT_SHAKE = 0.0375F;
    static final int DASH_LINES = 6, GRAPPLE_LINES = 2, VIGNETTE_TICKS = 12, FLASH_TICKS = 2;
    static final float FLASH_ALPHA = 0.55F, VIGNETTE_ALPHA = 0.7F;
    /** Others' slam impacts are felt (a ripple) within this many blocks. */
    public static final double FELT_RANGE = 16.0;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearCamera::onAngles);
        NeoForge.EVENT_BUS.addListener(SpearCamera::onTick);
    }

    private static void onAngles(ViewportEvent.ComputeCameraAngles event) {
        float scale = (float) WakingConfig.cameraShake();
        if (scale <= 0.0F) return;
        float kick = SpearAnim.cameraPitch((float) event.getPartialTick());
        if (kick != 0.0F) event.setPitch(event.getPitch() + kick * scale);
    }

    /** The local player's own beat has begun. */
    static void began(Beat beat, int variant) {
        // a dash's lines last as long as it flies (10 ticks at full charge), never fewer than round 2's 6
        if (beat == Beat.DASH) ScreenFx.speedLines(Math.max(DASH_LINES, variant));
    }

    /** The local player's slam landed at {@code at}: a white flash, the violet vignette, and the ripple. */
    public static void slamImpact(Vec3 at) {
        ScreenFx.flash(FLASH_ALPHA, FLASH_TICKS);
        ScreenFx.vignette(Fx.VIOLET, VIGNETTE_ALPHA, VIGNETTE_TICKS);
        ScreenFx.ripple(at);
    }

    /** Another player's slam landed at {@code at}: the ripple if it is near enough. */
    public static void slamImpactSeen(Vec3 at) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.position().distanceTo(at) <= FELT_RANGE) ScreenFx.ripple(at);
    }

    /** Once a client tick (the game running): the taut chain's shake and a grapple's speed lines. */
    private static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        int[] chain = SpearAnim.chainState();
        if (chain == null) return;
        // {ticks since start, hook tick, released, mode}: taut from the hook until the chain is let go; a miss never is
        boolean taut = chain[1] >= 0 && chain[0] >= chain[1] && chain[2] < 0 && chain[3] != 3;
        if (!taut) return;
        ScreenShake.add(TAUT_SHAKE);
        if (SpearMotionClient.grappling()) ScreenFx.speedLines(GRAPPLE_LINES);
    }
}
