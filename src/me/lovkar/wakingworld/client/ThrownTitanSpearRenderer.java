package me.lovkar.wakingworld.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The Titan's Void Spear in the air (plan 3.1 and 3.4): the stack drawn as its 3D base model ({@code ItemDisplayContext.NONE}),
 * never black in the dark End, glint kept. Outbound it points along its flight and rolls about its long axis; in the
 * rift it hangs point down above the centre, turning and bobbing, after dropping into place; on the way home it
 * tumbles end over end and eases to point-first for the last few ticks. On the ground (LYING) it stands planted point down,
 * leaning {@link #LEAN} degrees off vertical (turned by its yaw: the toss direction), its tip {@link #SINK} blocks in the ground, still.
 * Everything animated is a function of the synced state, the rift tick and the entity's own age and positions.
 */
public class ThrownTitanSpearRenderer extends EntityRenderer<ThrownTitanSpear> {
    /** Degrees a tick: the roll in flight, the turn in the rift, the tumble on the way home. */
    private static final float ROLL = 40.0F, TURN = 12.0F, TUMBLE = 30.0F;
    /** The model's long axis runs from y = -12 to y = 32 pixels: its middle is two pixels above the model's own centre. */
    private static final float CENTRE_SHIFT = -2.0F / 16.0F;
    private static final float KICK = 0.3F;
    /** The model's half length in blocks (y = -12 to 32 pixels about its middle). */
    private static final float HALF_LENGTH = 22.0F / 16.0F;
    /** A lying spear: how far it leans off vertical, and how deep its tip stands in the ground. */
    private static final float LEAN = 25.0F, SINK = 0.35F;

    private final ItemRenderer itemRenderer;

    public ThrownTitanSpearRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownTitanSpear entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    /** A 2.75 block spear on a 0.5 block hitbox: the frustum test would drop it too early. */
    @Override
    public boolean shouldRender(ThrownTitanSpear entity, net.minecraft.client.renderer.culling.Frustum frustum, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(ThrownTitanSpear spear, float entityYaw, float partialTick, PoseStack pose, MultiBufferSource buffer, int packedLight) {
        ItemStack stack = spear.getStack();
        if (stack.isEmpty()) return;
        float age = spear.tickCount + partialTick;
        Vec3 here = new Vec3(Mth.lerp(partialTick, spear.xo, spear.getX()), Mth.lerp(partialTick, spear.yo, spear.getY()), Mth.lerp(partialTick, spear.zo, spear.getZ()));
        pose.pushPose();
        switch (spear.state()) {
            case FLYING -> {
                // a projectile's own angles (Projectile.updateRotation): yRot = atan2(x, z), xRot = atan2(y, horizontal).
                // Vec3.directionFromRotation reads them as an entity's look angles and would mirror x and y.
                float yaw = Mth.lerp(partialTick, spear.yRotO, spear.getYRot()) * Mth.DEG_TO_RAD;
                float pitch = Mth.lerp(partialTick, spear.xRotO, spear.getXRot()) * Mth.DEG_TO_RAD;
                Vec3 look = new Vec3(Mth.sin(yaw) * Mth.cos(pitch), Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
                pose.mulPose(pointing(look));
                pose.mulPose(Axis.YP.rotationDegrees(age * ROLL));                 // rolls about its long axis
            }
            case RIFT -> {
                int rt = spear.riftTick();
                Vec3 drop = TitanSpearClient.openingOffset(spear, here, partialTick);
                if (drop != null) pose.translate(drop.x, drop.y, drop.z);
                if (rt >= ThrownTitanSpear.OPEN_TICKS && rt < ThrownTitanSpear.RIFT_TICKS) pose.translate(0.0, 0.1 * Math.sin(age * 0.2), 0.0);
                if (rt >= ThrownTitanSpear.RIFT_TICKS) {
                    // the burst: a kick up, +0.3 blocks over two ticks, and back down into the return rise
                    float k = rt - ThrownTitanSpear.RIFT_TICKS + partialTick;
                    pose.translate(0.0, KICK * (k < 2.0F ? k / 2.0F : Math.max(0.0F, 1.0F - (k - 2.0F) / 2.0F)), 0.0);
                }
                pose.mulPose(Axis.YP.rotationDegrees(age * TURN));                 // turns about the vertical axis
                pose.mulPose(Axis.XP.rotationDegrees(180.0F));                     // point down
            }
            case RETURNING -> {
                Vec3 path = new Vec3(spear.getX() - spear.xo, spear.getY() - spear.yo, spear.getZ() - spear.zo);
                Entity owner = spear.getOwner();
                Vec3 home = owner == null ? null : owner.getEyePosition(partialTick).subtract(0.0, 0.4, 0.0);
                if (path.lengthSqr() < 1.0E-6) path = home == null ? new Vec3(0.0, -1.0, 0.0) : home.subtract(here);
                path = path.normalize();
                // end over end about the axis across the path; for the last few ticks it eases to the nearest whole turn, point-first
                Vector3f across = new Vector3f((float) path.x, (float) path.y, (float) path.z).cross(0.0F, 1.0F, 0.0F);
                if (across.lengthSquared() < 1.0E-6F) across.set(1.0F, 0.0F, 0.0F);
                across.normalize();
                float near = 0.0F;
                if (home != null) {
                    near = Mth.clamp(1.0F - (float) (here.distanceTo(home) - ThrownTitanSpear.CATCH_RADIUS) / (float) (4 * ThrownTitanSpear.RETURN_SPEED), 0.0F, 1.0F);
                    near = near * near * (3.0F - 2.0F * near);
                }
                float angle = TitanSpearClient.tumble(spear, age * TUMBLE, near);
                pose.mulPose(new Quaternionf().rotationAxis((float) Math.toRadians(angle), across));
                pose.mulPose(pointing(path));
            }
            case LYING -> {
                // planted: the middle raised so that the tip, leaning, ends SINK below the ground; facing its yaw; no spin
                pose.translate(0.0F, HALF_LENGTH * Mth.cos(LEAN * Mth.DEG_TO_RAD) - SINK, 0.0F);
                pose.mulPose(Axis.YP.rotationDegrees(spear.getYRot()));
                pose.mulPose(Axis.XP.rotationDegrees(LEAN));
                pose.mulPose(Axis.XP.rotationDegrees(180.0F));                     // point down
            }
        }
        pose.translate(0.0F, CENTRE_SHIFT, 0.0F);
        // never black in the dark End: at least light 10 of both kinds
        int light = LightTexture.pack(Math.max(LightTexture.block(packedLight), 10), Math.max(LightTexture.sky(packedLight), 10));
        this.itemRenderer.renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY, pose, buffer, spear.level(), spear.getId());
        pose.popPose();
        super.render(spear, entityYaw, partialTick, pose, buffer, packedLight);
    }

    /** The turn that takes the model's long axis (+y) to {@code dir}. */
    private static Quaternionf pointing(Vec3 dir) {
        Vector3f d = new Vector3f((float) dir.x, (float) dir.y, (float) dir.z);
        if (d.lengthSquared() < 1.0E-8F) return new Quaternionf();
        return new Quaternionf().rotationTo(new Vector3f(0.0F, 1.0F, 0.0F), d.normalize());
    }
}
