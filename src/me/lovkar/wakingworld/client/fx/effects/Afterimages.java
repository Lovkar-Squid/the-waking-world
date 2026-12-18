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
 */
public final class Afterimages extends Fx {
    private static final int GHOSTS = 4, FADE = 8;
    private static final float[] ALPHA = {0.5F, 0.37F, 0.23F, 0.1F};
    private static final double TOO_NEAR = 1.5;
    private static boolean broken;

    private final int playerId;
    private final Vec3 start, dir;
    private final double length;

    /** {@code start} and {@code end} are the plan's, at the middle of the body, as the server sends them. */
    public Afterimages(int playerId, Vec3 start, Vec3 end) {
        this.playerId = playerId;
        this.start = start;
        Vec3 d = end.subtract(start);
        this.length = d.length();
        this.dir = length < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : d.scale(1.0 / length);
        this.age = -1;
    }

    @Override
    public boolean tick() {
        age++;
        return !broken && age < GHOSTS + FADE;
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
            for (int k = 1; k <= GHOSTS; k++) {
                float fade = 1.0F - (t - k) / FADE;
                if (t < k || fade <= 0.0F) continue;
                Vec3 at = start.add(dir.scale(SpearMotion.dashDistance(k, length))).subtract(0.0, half, 0.0);
                if (at.add(0.0, half, 0.0).distanceTo(cam) < TOO_NEAR) continue;
                if (vc == null) vc = draw.consumer(SpearRenderTypes.additive(skin));
                int argb = ((int) (Math.max(0.0F, Math.min(1.0F, ALPHA[k - 1] * fade)) * 255.0F) << 24) | TEAL;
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
        return start.add(dir.scale(Math.min(length, SpearMotion.DASH_SPEED * GHOSTS) * 0.5));
    }

    @Override
    public double radius() {
        return SpearMotion.DASH_SPEED * GHOSTS * 0.5 + 3.0;
    }
}
