package me.lovkar.wakingworld.client.fx.effects;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The Void Dash's afterimages (plan 2 section 4.2): four teal ghosts of the dasher, left where he was at the end of ticks 1 to 4 of the dash
 * (1.6 blocks a tick along the plan), each in a lunge, drawn with his own model and skin as emissive teal ({@code #5CE1E6}) at alpha
 * 0.5, 0.37, 0.23 and 0.1 - the nearest strongest - and fading out over 8 ticks from the moment each is left. Every client draws the
 * same thing from the dash's own start and end points. Not at Minimal particles, not for an invisible player or a spectator, not for a
 * ghost within 1.5 blocks of the camera; the first time drawing one fails it is off for the session (it is the first thing the plan cuts).
 *
 * <p>Round 3 (plan 3 section 3.1): a charged dash is up to 40 blocks long, so the ghosts follow it: {@code clamp(round(length / 1.6), 4, 12)}
 * of them in all, {@code length / that} blocks apart, the last of them not drawn (it would stand where the dasher ends); at the minimum charge that
 * is the four of round 2, 1.6 blocks apart. Each is left on the tick the dasher passes it, at the charge's own speed.</p>
 */
public final class Afterimages extends Fx {
    private static final int MIN_GHOSTS = 4, MAX_GHOSTS = 12, FADE = 8;
    private static final double GHOST_GAP = 1.6;
    /** The nearest ghost's alpha and the farthest one's (0.5 down to 0.1 along the path), the faded shape of round 2's 0.5, 0.37, 0.23, 0.1. */
    private static final float ALPHA_NEAR = 0.5F, ALPHA_FAR = 0.1F;
    private static final double TOO_NEAR = 1.5;
    private static boolean broken;

    private final int playerId;
    private final Vec3 start, dir;
    private final double length, spacing;
    /** The ghosts drawn, the tick the dasher passes each one, and the lifetime of the whole effect. */
    private final int ghosts;
    private final int[] left;
    private final int life;

    /** {@code start} and {@code end} are the plan's, at the middle of the body, as the server sends them; the minimum charge. */
    public Afterimages(int playerId, Vec3 start, Vec3 end) {
        this(playerId, start, end, 0.0F);
    }

    /** A dash at the charge fraction {@code f}: its speed ({@link SpearMotion#dashSpeed(float)}) decides when each ghost is left. */
    public Afterimages(int playerId, Vec3 start, Vec3 end, float f) {
        this.playerId = playerId;
        this.start = start;
        Vec3 d = end.subtract(start);
        this.length = d.length();
        this.dir = length < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : d.scale(1.0 / length);
        int n = ghostCount(length);
        this.spacing = length / n;
        this.ghosts = n - 1;
        this.left = new int[ghosts + 1];
        double speed = SpearMotion.dashSpeed(Math.max(0.0F, Math.min(1.0F, f)));
        for (int k = 1; k <= ghosts; k++) left[k] = leftTick(k * spacing, speed);
        this.life = (ghosts > 0 ? left[ghosts] : 1) + FADE;
        this.age = -1;
    }

    /** How many ghosts a dash of {@code length} blocks is divided into: {@code clamp(round(length / 1.6), 4, 12)}. */
    public static int ghostCount(double length) {
        return Math.max(MIN_GHOSTS, Math.min(MAX_GHOSTS, (int) Math.round(length / GHOST_GAP)));
    }

    /** The tick a ghost {@code distance} blocks along the path is left: the end of the first tick the dasher has gone that far. */
    public static int leftTick(double distance, double speed) {
        return Math.max(1, (int) Math.ceil(distance / Math.max(1.0E-6, speed) - 1.0E-9));
    }

    @Override
    public boolean tick() {
        age++;
        return !broken && age < life;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0 || broken || draw.pass != FxRenderer.ADDITIVE || SpearFxClient.density() <= 0.0F) return;
        Entity who = entity(playerId);
        if (!(who instanceof AbstractClientPlayer player) || player.isInvisible() || player.isSpectator()) return;
        float t = age + draw.partialTick;
        try {
            Minecraft mc = Minecraft.getInstance();
            EntityRenderer<?> found = mc.getEntityRenderDispatcher().getRenderer(player);
            if (!(found instanceof PlayerRenderer renderer)) return;
            PlayerModel<AbstractClientPlayer> model = renderer.getModel();
            ResourceLocation skin = player.getSkin().texture();
            Vec3 cam = new Vec3(draw.camX(), draw.camY(), draw.camZ());
            float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
            double half = player.getBbHeight() * 0.5;
            VertexConsumer vc = null;
            for (int k = 1; k <= ghosts; k++) {
                float fade = 1.0F - (t - left[k]) / FADE;
                if (t < left[k] || fade <= 0.0F) continue;
                Vec3 at = start.add(dir.scale(k * spacing)).subtract(0.0, half, 0.0);
                if (at.add(0.0, half, 0.0).distanceTo(cam) < TOO_NEAR) continue;
                if (vc == null) vc = draw.consumer(SpearRenderTypes.additive(skin));
                float alpha = ghosts > 1 ? ALPHA_NEAR + (ALPHA_FAR - ALPHA_NEAR) * (k - 1) / (ghosts - 1) : ALPHA_NEAR;
                int argb = ((int) (Math.max(0.0F, Math.min(1.0F, alpha * fade)) * 255.0F) << 24) | TEAL;
                ghost(model, vc, at.subtract(cam), yaw, argb);
            }
        } catch (RuntimeException | LinkageError e) {
            broken = true;
            WakingWorld.LOGGER.error("The dash's afterimages failed and are off for this session", e);
        }
    }

    /** One lunging ghost: feet at {@code feet} (relative to the camera), facing {@code yaw}; the model's own parts, put back to their rest. */
    private static void ghost(PlayerModel<AbstractClientPlayer> model, VertexConsumer vc, Vec3 feet, float yaw, int argb) {
        ModelPart[] parts = {model.head, model.body, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (ModelPart p : parts) p.resetPose();
        model.body.xRot = 0.3F;
        model.head.xRot = -0.25F;
        model.rightArm.xRot = -1.55F;
        model.leftArm.xRot = 0.5F;
        model.rightLeg.xRot = -0.7F;
        model.leftLeg.xRot = 0.8F;
        PoseStack ps = new PoseStack();
        ps.translate(feet.x, feet.y, feet.z);
        ps.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
        // what the player renderer does before it draws a model: flipped, and 0.9375 for a player
        ps.scale(-1.0F, -1.0F, 1.0F);
        ps.scale(0.9375F, 0.9375F, 0.9375F);
        ps.translate(0.0F, -1.501F, 0.0F);
        for (ModelPart p : parts) p.render(ps, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb);
        for (ModelPart p : parts) p.resetPose();
    }

    @Override
    public Vec3 centre() {
        return start.add(dir.scale(length * 0.5));
    }

    @Override
    public double radius() {
        return length * 0.5 + 3.0;
    }
}
