package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.ritual.SigilAltarBlock;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.Element;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.extensions.IBlockEntityRendererExtension;
import org.joml.Vector3f;

import java.util.UUID;

/**
 * The Sigil Altar's occupant on every client that sees the altar (sigil plan 7): with somebody kneeling, the ghost of his spear lying on the
 * cradle along the altar's facing (his own main-hand stack, drawn from the item model at 1x; the hand he lays it down with is hidden,
 * {@link SigilHands}) and the six cups: a bound element's cup is lit by a soft glow and its glyph floats over the cup as a quad of about
 * 4 px turned with the facing, in the element's colour; an empty cup stays dark. A land carried but not bound flickers faintly on the
 * occupant's own client only (other clients have his equipment, not his inventory). If the occupant is not tracked on this client a plain spear
 * and dark cups stand in. During a rite ({@link SigilRiteFx}) the ghost lifts, spins and lowers, the incoming cup pulses and the new cup stays lit.
 * Without an occupant it draws nothing: the idle altar's motes are the block entity's own client ticker.
 *
 * <p>Everything is drawn on {@link SpearRenderTypes} (additive, full-bright), and the soft glow goes through {@link SpearRenderTypes#glow}
 * so {@code spearSmoothGlow} picks its flavour. No vanilla particle types.</p>
 */
public final class SigilAltarRenderer implements BlockEntityRenderer<SigilAltarBlockEntity>, IBlockEntityRendererExtension<SigilAltarBlockEntity> {
    /** The cups' ring radius in model pixels (sigilaltar.py's RING) and how high the lit glyph floats over the cup, in blocks. */
    private static final double RING_PX = 5.5, GLYPH_LIFT = 0.17, GLYPH_HALF = 2.0 / 16.0;
    /** The spear lies on the cradle's prongs: the shaft's middle is at the altar's top centre (plan 5.4's c). */
    private static final double LYING_Y = 1.0;
    /** Half the offset of the spear's middle from the model's pivot (the model's pivot is its 8,8,8; the middle of the spear is 2 px above), in blocks. */
    private static final double PIVOT_TO_MIDDLE = 2.0 / 16.0;
    private static final ResourceLocation GLYPHS = ElementFx.GLYPHS_16;
    private static ItemStack plain;

    private final ItemRenderer items;

    public SigilAltarRenderer(BlockEntityRendererProvider.Context context) {
        this.items = context.getItemRenderer();
    }

    /** The altar's turn in quarter turns clockwise seen from above: north 0, east 1, south 2, west 3 (the blockstate's y / 90). */
    public static int turns(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /** The middle of cup k (0-5, {@code Rites.LANDS} order) of the altar at {@code pos} turned {@code turns} quarter turns, over the cup. */
    public static Vec3 cup(BlockPos pos, int k, int turns) {
        double a = Math.toRadians(30 + 60 * k + 90 * turns);
        return new Vec3(pos.getX() + 0.5 + RING_PX / 16.0 * Math.cos(a), pos.getY() + 14.0 / 16.0, pos.getZ() + 0.5 + RING_PX / 16.0 * Math.sin(a));
    }

    @Override
    public AABB getRenderBoundingBox(SigilAltarBlockEntity altar) {
        BlockPos p = altar.getBlockPos();
        return new AABB(p).inflate(1.6, 0.0, 1.6).expandTowards(0.0, 3.0, 0.0);
    }

    @Override
    public void render(SigilAltarBlockEntity altar, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        Level level = altar.getLevel();
        UUID who = altar.getOccupant();
        if (level == null || who == null) return;
        BlockState state = altar.getBlockState();
        int turns = state.getBlock() instanceof SigilAltarBlock ? turns(state.getValue(SigilAltarBlock.FACING)) : 0;
        Player player = level.getPlayerByUUID(who);
        ItemStack stack = player != null && player.getMainHandItem().getItem() == WakingItems.TITAN_SPEAR.get() ? player.getMainHandItem() : plainSpear();
        SigilRiteFx rite = SigilRiteFx.at(altar.getBlockPos());
        SpearSigils sigils = stack.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), SpearSigils.NONE);
        int bound = sigils.socketed() | (rite != null ? rite.boundMask() : 0);
        float lift = rite != null ? rite.lift(partialTick) : 0.0F;
        float spin = rite != null ? rite.spin(partialTick) : 0.0F;

        // the ghost: the spear laid across the cradle along the facing, lifting and turning during the rite
        pose.pushPose();
        long time = level.getGameTime();
        pose.translate(0.5, LYING_Y + lift + (lift > 0.0F ? 0.04 * Mth.sin((time + partialTick) * 0.12F) : 0.0), 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-90.0F * turns));
        pose.mulPose(Axis.YP.rotationDegrees(-spin));
        pose.mulPose(Axis.ZP.rotationDegrees(-90.0F));
        pose.translate(0.0, -PIVOT_TO_MIDDLE, 0.0);
        items.renderStatic(stack, ItemDisplayContext.NONE, rite != null ? LightTexture.FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, pose, buffer, level,
                (int) altar.getBlockPos().asLong());
        pose.popPose();

        // the cups: bound ones lit with their glyph over them, the incoming one pulsing, carried ones flickering (own client only). Every glow first,
        // then every glyph: one buffer at a time, so a batch of the shared buffer is never left open behind the next
        Minecraft mc = Minecraft.getInstance();
        boolean own = player != null && player == mc.player;
        BlockPos pos = altar.getBlockPos();
        float[] strength = new float[Element.COUNT];
        boolean[] glyphOn = new boolean[Element.COUNT];
        Vec3[] centre = new Vec3[Element.COUNT];
        boolean any = false;
        for (int k = 0; k < Element.COUNT; k++) {
            centre[k] = cup(pos, k, turns).subtract(pos.getX(), pos.getY(), pos.getZ());
            boolean lit = (bound & (1 << k)) != 0;
            float pulse = rite != null && rite.incoming() == k ? rite.pulse(partialTick) : -1.0F;
            float s = lit ? 1.0F : 0.0F;
            if (pulse >= 0.0F) s = Math.max(s, 0.35F + 0.65F * pulse);
            else if (!lit && own && carries(mc, k)) s = 0.16F + 0.12F * Mth.sin((time + partialTick) * 0.4F + k);
            strength[k] = s;
            glyphOn[k] = lit || pulse >= 0.0F;
            any |= s > 0.0F;
        }
        if (!any) return;
        Vector3f left = mc.gameRenderer.getMainCamera().getLeftVector(), up = mc.gameRenderer.getMainCamera().getUpVector();
        VertexConsumer glow = buffer.getBuffer(SpearRenderTypes.additive(SpearRenderTypes.glow("fx/spear/glow_soft")));
        for (int k = 0; k < Element.COUNT; k++) {
            if (strength[k] <= 0.0F) continue;
            int colour = Rites.color(Rites.LANDS[k]);
            billboard(glow, pose.last(), left, up, centre[k].x, centre[k].y + 0.03, centre[k].z, 0.2 + 0.05 * strength[k], ((colour >> 16) & 0xFF) / 255.0F, ((colour >> 8) & 0xFF) / 255.0F,
                    (colour & 0xFF) / 255.0F, 0.55F * strength[k]);
        }
        VertexConsumer glyph = buffer.getBuffer(SpearRenderTypes.additive(GLYPHS));
        for (int k = 0; k < Element.COUNT; k++) {
            if (strength[k] <= 0.0F || !glyphOn[k]) continue;
            int colour = Rites.color(Rites.LANDS[k]);
            float[] u = ElementFx.glyphU(k);
            double a = Math.toRadians(30 + 60 * k + 90 * turns);
            double bob = 0.015 * Mth.sin((time + partialTick) * 0.1F + k);
            float r = ((colour >> 16) & 0xFF) / 255.0F, g = ((colour >> 8) & 0xFF) / 255.0F, b = (colour & 0xFF) / 255.0F;
            flat(glyph, pose.last(), centre[k].x, centre[k].y + GLYPH_LIFT + bob, centre[k].z, GLYPH_HALF, a, u[0], u[1], Math.min(1.0F, 0.55F + 0.45F * strength[k]), r * 0.25F + 0.75F, g * 0.25F + 0.75F, b * 0.25F + 0.75F);
        }
    }

    private static ItemStack plainSpear() {
        if (plain == null) plain = new ItemStack(WakingItems.TITAN_SPEAR.get());
        return plain;
    }

    /** Whether the local player carries the colossus sigil of element k (his own inventory, the off-hand included). */
    private static boolean carries(Minecraft mc, int k) {
        if (mc.player == null) return false;
        net.minecraft.world.item.Item sigil = Element.byIndex(k) == null ? null : Element.byIndex(k).sigilItem();
        if (sigil == null) return false;
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(sigil)) return true;
        return false;
    }

    // ---- quads in the block's own coordinates ---------------------------------------------------------------------------

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, float u, float v, float r, float g, float b, float a) {
        vc.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, Mth.clamp(a, 0.0F, 1.0F)).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /** A square facing the camera (the camera's left and up vectors), {@code half} blocks to a side. */
    private static void billboard(VertexConsumer vc, PoseStack.Pose pose, Vector3f left, Vector3f up, double x, double y, double z, double half, float r, float g, float b, float a) {
        double lx = -left.x * half, ly = -left.y * half, lz = -left.z * half, ux = up.x * half, uy = up.y * half, uz = up.z * half;
        vertex(vc, pose, x - lx + ux, y - ly + uy, z - lz + uz, 0.0F, 0.0F, r, g, b, a);
        vertex(vc, pose, x - lx - ux, y - ly - uy, z - lz - uz, 0.0F, 1.0F, r, g, b, a);
        vertex(vc, pose, x + lx - ux, y + ly - uy, z + lz - uz, 1.0F, 1.0F, r, g, b, a);
        vertex(vc, pose, x + lx + ux, y + ly + uy, z + lz + uz, 1.0F, 0.0F, r, g, b, a);
    }

    /**
     * A level square of half size {@code half} whose top points outward along angle {@code a} (the cup's direction from the middle of the
     * altar, in the plane with x east and z south), showing the glyph between {@code u0} and {@code u1} of the six-glyph sheet.
     */
    private static void flat(VertexConsumer vc, PoseStack.Pose pose, double x, double y, double z, double half, double a, float u0, float u1, float alpha, float r, float g, float b) {
        double tx = Math.cos(a) * half, tz = Math.sin(a) * half;      // the glyph's top
        double rx = -Math.sin(a) * half, rz = Math.cos(a) * half;     // its right, clockwise from the top seen from above
        vertex(vc, pose, x + tx - rx, y, z + tz - rz, u0, 0.0F, r, g, b, alpha);
        vertex(vc, pose, x - tx - rx, y, z - tz - rz, u0, 1.0F, r, g, b, alpha);
        vertex(vc, pose, x - tx + rx, y, z - tz + rz, u1, 1.0F, r, g, b, alpha);
        vertex(vc, pose, x + tx + rx, y, z + tz + rz, u1, 0.0F, r, g, b, alpha);
    }
}
