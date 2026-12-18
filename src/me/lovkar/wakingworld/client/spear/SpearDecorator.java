package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.systems.RenderSystem;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.WheelMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;

/**
 * What the spear's slot shows (plan 2 section 3): the glyph of the selected ability, 8x8, in the corner the item art leaves free,
 * and its cooldown as a sweep in the ability's accent that drains from the top like vanilla's own. Drawn wherever the stack is
 * drawn - the hotbar, the inventory, a chest - from the synced components only.
 */
public final class SpearDecorator {
    private SpearDecorator() {
    }

    private static final ResourceLocation[] ICONS = new ResourceLocation[Ability.COUNT];

    static {
        for (int i = 0; i < Ability.COUNT; i++) {
            ICONS[i] = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/spear/icon_" + i + ".png");
        }
    }

    /** The sweep's opacity over the item. */
    private static final int SWEEP_ALPHA = 0x8C;

    public static void register(IEventBus modBus) {
        modBus.addListener(SpearDecorator::onRegister);
    }

    private static void onRegister(RegisterItemDecorationsEvent event) {
        event.register(WakingItems.TITAN_SPEAR.get(), SpearDecorator::render);
    }

    private static boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        if (Minecraft.getInstance().level == null || TitanSpearItem.hollow(stack)) return false;
        Ability a = SpearKeys.displayed(stack);
        SpearPower power = TitanSpearItem.mirror(stack);
        boolean locked = !power.has(a);
        long left = SpearKeys.cooldownLeft(stack, a);
        if (left > 0 && !locked) {
            double share = WheelMath.wipe(left, SpearKeys.cooldownTotal(stack, a));
            int top = y + Mth.floor(16.0 * (1.0 - share)), bottom = y + 16;
            g.fill(RenderType.guiOverlay(), x, top, x + 16, bottom, (SWEEP_ALPHA << 24) | (a.accent() & 0xFFFFFF));
            g.flush();
        }
        // the glyph: 32x32 art drawn at 8x8, so smoothed for the shrink and put back
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        AbstractTexture texture = Minecraft.getInstance().getTextureManager().getTexture(ICONS[a.index()]);
        texture.setFilter(true, false);
        if (locked) g.setColor(0.55F, 0.55F, 0.6F, 0.6F);
        // decorators run at z 0, behind the item (drawn at z 150): lift the glyph over it, as vanilla lifts the stack count
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 200.0F);
        g.blit(ICONS[a.index()], x + 8, y + 8, 8, 8, 0.0F, 0.0F, 32, 32, 32, 32);
        g.pose().popPose();
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        texture.setFilter(false, false);
        if (!locked && WakingConfig.spearElementGlyphs()) {
            // the elements the selected power carries (sigil plan 7): up to two 8x8 glyphs side by side along the top edge, (x, y) and (x + 8, y).
            // The art's lower left is the shaft and its lower right is the ability's glyph (x + 8, y + 8); the upper left is empty, and the
            // upper right holds only the blade's tip
            int[] elements = ElementFx.listOf(ElementFx.maskOn(stack, a.index()));
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 200.0F);
            for (int i = 0; i < elements.length && i < 2; i++) {
                g.blit(ElementFx.GLYPHS_8, x + 8 * i, y, elements[i] * 8, 0, 8, 8, 48, 8);
            }
            g.pose().popPose();
        }
        return false;
    }
}
