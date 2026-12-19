package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.VolleyTargets;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.WheelMath;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * The ability wheel (plan 2 section 3): held open with the wheel key, one slice per power in wheel order, slice 0 on top and
 * the rest clockwise. It does not pause the game and takes no vanilla blur; it draws our own art ({@code textures/gui/spear}) as
 * textured arcs of {@code wheel_ring.png}, so a slice can move out, dim, grey or be wiped by its cooldown on its own.
 *
 * <p>Release of the key selects the hovered slice (nothing hovered in the dead zone keeps the current power); a left click
 * selects too and closes; Esc or a right click closes without a change; a locked slice plays {@code wheel_locked}. WASD keeps
 * working: a screen opening releases every key, so each tick re-reads the keyboard with {@link KeyMapping#setAll()}, and as
 * NeoForge still reports movement keys up under any screen, {@code SpearKeys} fills the movement input itself (WASD, jump and
 * sneak; not the sprint key, so a sprint can carry on in the wheel but that key does not start one there). The key is
 * polled from the keyboard every frame, never through the key events a screen no longer gets.</p>
 *
 * <p>Everything about the look is in this file and in the pure {@link WheelMath}; the drawing is plain GUI geometry on vanilla's
 * position-texture-colour and position-colour shaders, so it works under any shader pack.</p>
 */
public final class SpearWheelScreen extends Screen {
    private static final ResourceLocation RING = tex("wheel_ring");
    private static final ResourceLocation GLOW = tex("slice_glow");
    private static final ResourceLocation VIGNETTE = tex("vignette_void");
    private static final ResourceLocation LOCK = tex("lock");
    private static final ResourceLocation[] ICONS = {tex("icon_0"), tex("icon_1"), tex("icon_2"), tex("icon_3"), tex("icon_4")};

    private static ResourceLocation tex(String name) {
        return ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/spear/" + name + ".png");
    }

    /** GUI pixels the texture covers: the art is 256 pixels with the ring's outer edge 126 from the middle, drawn to 96. */
    private static final double RING_TEXTURE_SIZE = 256.0 * WheelMath.RING_OUTER / 126.0;
    /** Where the icons sit: the middle of the ring's dark band. */
    private static final double ICON_RADIUS = 62.0;
    /** Where the element glyphs of a power sit on the ring's outer band, from the middle (sigil plan 7). */
    private static final double GLYPH_RADIUS = 85.0;
    /** How far a hovered slice moves out, and how far the glow reaches, in GUI pixels. */
    private static final double HOVER_OUT = 6.0;
    private static final double GLOW_SIZE = 128.0;
    /** The vignette's strength behind the wheel. */
    private static final float VIGNETTE_ALPHA = 0.35F;
    /** Colours (0xRRGGBB): a locked slice's grey, the text of a locked power. */
    private static final int LOCKED_TINT = 0x8C8C96, LOCKED_TEXT = 0x9A9AA6, TEXT = 0xE6D4FF;

    private int age;
    private boolean soundPlayed;
    /** The slice under the cursor at the last frame, or -1. */
    private int hovered = -1;
    private final float[] hoverPrev = new float[WheelMath.SLICES], hoverNow = new float[WheelMath.SLICES];
    private boolean released, finished;
    /** The target setting the player just asked for, until the stack's own component says the same (or {@code TARGETS_WAIT} ticks pass): shown at once. */
    private VolleyTargets pendingTargets;
    /** The widest chip label in the current language, in GUI pixels; -1 until measured ({@link #chipTextWidth}). */
    private int chipTextWidth = -1;
    private int pendingAge;
    private static final int TARGETS_WAIT = 20;

    public SpearWheelScreen() {
        super(Component.translatable("gui.wakingworld.spear_wheel.title"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        if (!soundPlayed) {
            soundPlayed = true;
            SpearKeys.play(WakingSounds.SPEAR_WHEEL_OPEN.get(), 1.0F);
        }
    }

    // ---- what the wheel shows -----------------------------------------------------------------------------------

    private static ItemStack held() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? ItemStack.EMPTY : player.getMainHandItem();
    }

    private int centreX() {
        return width / 2;
    }

    private int centreY() {
        return height / 2;
    }

    private int sliceAt(double mouseX, double mouseY) {
        return WheelMath.sliceAt(mouseX - centreX(), mouseY - centreY());
    }

    /** Whom the Shard Volley aims at, as the wheel shows it: what the player just clicked, until the server's component catches up. */
    private VolleyTargets shownTargets(ItemStack stack) {
        return pendingTargets != null ? pendingTargets : TitanSpears.volleyTargetsOf(stack);
    }

    /** The target chip: shown with the Shard Volley unlocked on a spear that works. */
    private boolean chipShown(ItemStack stack) {
        return SpearKeys.working(stack) && TitanSpearItem.mirror(stack).has(Ability.VOLLEY);
    }

    private Component chipLabel(VolleyTargets mode) {
        return Component.translatable("gui.wakingworld.spear_wheel.targets", Component.translatable("gui.wakingworld.spear_wheel.targets." + mode.key()));
    }

    /** The widest of the four labels, measured once: the chip is sized to it for every mode, so it never changes width under the cursor. */
    private int chipTextWidth() {
        if (chipTextWidth < 0) {
            int widest = 0;
            for (VolleyTargets mode : VolleyTargets.values()) widest = Math.max(widest, font.width(chipLabel(mode)));
            chipTextWidth = widest;
        }
        return chipTextWidth;
    }

    private int[] chipRect() {
        return WheelMath.chip(width, height, chipTextWidth());
    }

    /** A click on the chip: the next mode, shown at once, sent to the server, which decides. The wheel stays open. */
    private void cycleTargets() {
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack stack = held();
        if (player == null || !SpearKeys.working(stack)) {
            onClose();
            return;
        }
        if (SpearKeys.foreign(player, stack)) {
            SpearKeys.say(Component.translatable("chat.wakingworld.titan_spear.foreign"));
            SpearKeys.play(WakingSounds.SPEAR_WHEEL_LOCKED.get(), 1.0F);
            return;
        }
        VolleyTargets next = shownTargets(stack).next();
        pendingTargets = next;
        pendingAge = 0;
        SpearKeys.play(WakingSounds.SPEAR_WHEEL_SELECT.get(), 1.0F);
        WakingNet.setVolleyTargets(next.id());
    }

    // ---- the tick and the key -----------------------------------------------------------------------------------

    @Override
    public void tick() {
        age++;
        // a screen opening released every key: keep their states in step with the keyboard. The walking itself (WASD, jump,
        // sneak) comes from SpearKeys' movement input, as NeoForge reports in-game keys up under any screen; the sprint key is
        // not fed, so a sprint already running carries on while forward is held, but that key does not start one in the wheel
        KeyMapping.setAll();
        if (!SpearKeys.working(held())) {
            onClose();
            return;
        }
        for (int i = 0; i < WheelMath.SLICES; i++) {
            hoverPrev[i] = hoverNow[i];
            hoverNow[i] += Mth.clamp((i == hovered ? 1.0F : 0.0F) - hoverNow[i], -0.34F, 0.34F);
        }
        if (pendingTargets != null && (pendingTargets == TitanSpears.volleyTargetsOf(held()) || ++pendingAge > TARGETS_WAIT)) pendingTargets = null;
        if (!SpearKeys.physicallyDown()) release();
    }

    /** The key came up: take the hovered slice (nothing in the dead zone) and close. Runs once, on the next frame's task. */
    private void release() {
        if (released) return;
        released = true;
        Minecraft.getInstance().tell(() -> {
            if (finished || Minecraft.getInstance().screen != this) return;
            if (hovered >= 0) choose(hovered, true);
            else onClose();
        });
    }

    /**
     * Selects a slice. A locked slice plays its sound and says why; {@code closeOnRefusal} says whether that closes the wheel (a
     * release does, a click leaves it open). Anything the client can already tell the server would refuse is not sent.
     */
    private void choose(int slice, boolean closeOnRefusal) {
        LocalPlayer player = Minecraft.getInstance().player;
        Ability ability = Ability.byIndex(slice);
        ItemStack stack = held();
        if (player == null || ability == null || !SpearKeys.working(stack)) {
            onClose();
            return;
        }
        SpearKeys.Pick result = SpearKeys.pick(player, stack, ability);
        if (result == SpearKeys.Pick.PICKED || result == SpearKeys.Pick.SAME || closeOnRefusal) onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // the chip first: sliceAt has no outer edge, so a click on the chip would otherwise pick the power in that direction
            ItemStack stack = held();
            if (chipShown(stack) && WheelMath.chipHit(chipRect(), mouseX, mouseY)) {
                cycleTargets();
                return true;
            }
            int slice = sliceAt(mouseX, mouseY);
            if (slice >= 0) choose(slice, false);
            return true;
        }
        if (button == 1) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** A key bound to a mouse button has no key event to poll: its release ends the wheel here. */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (SpearKeys.boundToMouse(button)) release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        finished = true;
        super.onClose();
    }

    /** Back in the world: the wheel key and the movement keys are put right with the keyboard as it is now. */
    @Override
    public void removed() {
        KeyMapping.setAll();
        if (!SpearKeys.physicallyDown()) SpearKeys.WHEEL.setDown(false);
        super.removed();
    }

    // ---- drawing ------------------------------------------------------------------------------------------------

    /** No vanilla blur and no menu background: only our void vignette at 35 %. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float open = (float) WheelMath.openProgress(age + partialTick);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1.0F, 1.0F, 1.0F, VIGNETTE_ALPHA * open);
        g.blit(VIGNETTE, 0, 0, width, height, 0.0F, 0.0F, 256, 256, 256, 256);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!SpearKeys.physicallyDown()) release();
        renderBackground(g, mouseX, mouseY, partialTick);
        ItemStack stack = held();
        if (!SpearKeys.working(stack)) return;
        SpearPower power = TitanSpearItem.mirror(stack);
        Ability current = SpearKeys.displayed(stack);

        int before = hovered;
        boolean onChip = chipShown(stack) && WheelMath.chipHit(chipRect(), mouseX, mouseY);
        hovered = onChip ? -1 : sliceAt(mouseX, mouseY);           // the chip is no slice: releasing V over it picks nothing
        if (hovered >= 0 && hovered != before) SpearKeys.play(WakingSounds.SPEAR_WHEEL_TICK.get(), 1.0F);

        float open = (float) WheelMath.openProgress(age + partialTick);
        float scale = (float) WheelMath.openScale(open);
        int cx = centreX(), cy = centreY();
        double runes = Math.toRadians((age + partialTick) * WheelMath.RUNE_DEGREES_PER_TICK);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.pose().translate(-cx, -cy, 0.0F);
        Matrix4f m = g.pose().last().pose();

        for (int i = 0; i < WheelMath.SLICES; i++) {
            Ability a = Ability.byIndex(i);
            boolean locked = !power.has(a);
            float hover = Mth.lerp(partialTick, hoverPrev[i], hoverNow[i]);
            double[] out = WheelMath.point(WheelMath.centre(i), HOVER_OUT * hover);
            double a0 = WheelMath.start(i), a1 = WheelMath.end(i);
            double[] mid = WheelMath.point(WheelMath.centre(i), (WheelMath.RING_INNER + WheelMath.RING_OUTER) / 2.0);
            int accent = a.accent();

            // the slice's own piece of the ring: grey and 45 % when locked
            int base = locked ? argb(0.45F * open, LOCKED_TINT) : argb(open, 0xFFFFFF);
            strip(m, cx, cy, a0, a1, WheelMath.RING_INNER, WheelMath.RING_OUTER, out, true, ringUv(runes), RING, base);

            if (!locked) {
                // hovered: +35 % brightness (the same art again, added) and an accent glow; the current one keeps a fainter glow
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                if (hover > 0.001F) strip(m, cx, cy, a0, a1, WheelMath.RING_INNER, WheelMath.RING_OUTER, out, true, ringUv(runes), RING, argb(0.35F * hover * open, 0xFFFFFF));
                float glow = Math.max(0.55F * hover, a == current ? 0.22F : 0.0F);
                if (glow > 0.001F) strip(m, cx, cy, a0, a1, WheelMath.RING_INNER, WheelMath.RING_OUTER, out, true, glowUv(mid[0], mid[1]), GLOW, argb(glow * open, accent));
                RenderSystem.defaultBlendFunc();
            }

            // the cooldown: the not-yet-run part of the slice is dimmed, a clock hand sweeping clockwise from the slice's start
            long left = SpearKeys.cooldownLeft(stack, a);
            if (left > 0 && !locked) {
                double share = WheelMath.wipe(left, SpearKeys.cooldownTotal(stack, a));
                strip(m, cx, cy, a1 - (a1 - a0) * share, a1, WheelMath.RING_INNER, WheelMath.RING_OUTER, out, false, null, null, argb(0.62F * open, 0x05030A));
            }

            // the elements on this power (sigil plan 7): an inner arc in their colours, split in two for two
            if (!locked && WakingConfig.spearElementGlyphs()) {
                int[] on = ElementFx.listOf(ElementFx.maskOn(stack, i));
                for (int k = 0; k < on.length; k++) {
                    double s0 = a0 + (a1 - a0) * k / on.length, s1 = a0 + (a1 - a0) * (k + 1) / on.length;
                    strip(m, cx, cy, s0 + (k > 0 ? 1.0 : 0.0), s1 - (k < on.length - 1 ? 1.0 : 0.0), WheelMath.RING_INNER - 6.0, WheelMath.RING_INNER - 3.0, out, false, null, null,
                            argb(open, ElementFx.colour(on[k])));
                }
            }

            // the current power: a 2 px rim in its accent, on the outer and the inner edge
            if (a == current && !locked) {
                strip(m, cx, cy, a0, a1, WheelMath.RING_OUTER, WheelMath.RING_OUTER + 2.0, out, false, null, null, argb(open, accent));
                strip(m, cx, cy, a0, a1, WheelMath.RING_INNER - 2.0, WheelMath.RING_INNER, out, false, null, null, argb(open, accent));
            }
        }
        RenderSystem.enableCull();

        // icons, padlocks and seconds left, over the arcs
        for (int i = 0; i < WheelMath.SLICES; i++) {
            Ability a = Ability.byIndex(i);
            boolean locked = !power.has(a);
            float hover = Mth.lerp(partialTick, hoverPrev[i], hoverNow[i]);
            double[] at = WheelMath.point(WheelMath.centre(i), ICON_RADIUS);
            double[] out = WheelMath.point(WheelMath.centre(i), HOVER_OUT * hover);
            int ix = Math.round((float) (cx + at[0] + out[0])), iy = Math.round((float) (cy + at[1] + out[1]));
            if (locked) g.setColor(0.55F, 0.55F, 0.6F, 0.45F * open);
            else g.setColor(1.0F, 1.0F, 1.0F, open);
            g.blit(ICONS[i], ix - 16, iy - 16, 0, 0, 32, 32, 32, 32);
            if (locked) {
                g.setColor(1.0F, 1.0F, 1.0F, open);
                g.blit(LOCK, ix - 8, iy - 8, 0, 0, 16, 16, 16, 16);
            }
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (!locked && WakingConfig.spearElementGlyphs()) {
                // the same elements as 16 px glyphs on the ring's outer band, either side of the slice's middle
                int[] on = ElementFx.listOf(ElementFx.maskOn(stack, i));
                for (int k = 0; k < on.length; k++) {
                    double[] gp = WheelMath.point(WheelMath.centre(i) + (on.length == 1 ? 0.0 : (k == 0 ? -9.0 : 9.0)), GLYPH_RADIUS);
                    int gx = Math.round((float) (cx + gp[0] + out[0])), gy = Math.round((float) (cy + gp[1] + out[1]));
                    g.setColor(1.0F, 1.0F, 1.0F, open);
                    g.blit(ElementFx.GLYPHS_16, gx - 8, gy - 8, Math.round(ElementFx.glyphU(on[k])[0] * 96.0F), 0, 16, 16, 96, 16);
                }
                g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            long left = SpearKeys.cooldownLeft(stack, a);
            if (left > 0 && !locked) {
                String secs = (left + 19) / 20 + "s";
                g.drawCenteredString(font, secs, ix, iy - 4, withAlpha(open, 0xFFFFFF));
            }
        }
        g.pose().popPose();
        Ability shown = hovered >= 0 ? Ability.byIndex(hovered) : current;
        drawCentre(g, power, shown, open);
        drawFooter(g, stack, power, shown, open);
        if (chipShown(stack)) drawChip(g, stack, onChip, open, mouseX, mouseY);
    }

    /**
     * The target chip above the ring: a dark pill with a rim in the Shard Volley's accent and the label centred in it. For All the rim is
     * dim and brightens under the cursor; a mode other than All lights the rim at full brightness and sets a small dot at either end, which
     * stays whether or not the cursor is over it (the Volley's accent is the label's own colour, so the text itself cannot carry the cue).
     */
    private void drawChip(GuiGraphics g, ItemStack stack, boolean over, float open, int mouseX, int mouseY) {
        VolleyTargets mode = shownTargets(stack);
        int[] c = chipRect();
        int accent = Ability.VOLLEY.accent();
        g.fill(c[0], c[1], c[0] + c[2], c[1] + c[3], argb(0.72F * open, 0x0B0714));
        boolean set = mode != VolleyTargets.ALL;
        int rim = argb((over || set ? 1.0F : 0.55F) * open, accent);
        g.fill(c[0], c[1], c[0] + c[2], c[1] + 1, rim);
        g.fill(c[0], c[1] + c[3] - 1, c[0] + c[2], c[1] + c[3], rim);
        g.fill(c[0], c[1], c[0] + 1, c[1] + c[3], rim);
        g.fill(c[0] + c[2] - 1, c[1], c[0] + c[2], c[1] + c[3], rim);
        Component label = chipLabel(mode);
        g.drawString(font, label, c[0] + (c[2] - font.width(label)) / 2, c[1] + (c[3] - 8) / 2 + 1, withAlpha(open, TEXT), true);
        if (set) {
            int dot = argb(open, 0xFFFFFF), dy = c[1] + c[3] / 2 - 1;
            g.fill(c[0] + 3, dy, c[0] + 5, dy + 2, dot);
            g.fill(c[0] + c[2] - 5, dy, c[0] + c[2] - 3, dy + 2, dot);
        }
        if (over && open >= 1.0F) g.renderTooltip(font, Component.translatable("gui.wakingworld.spear_wheel.targets.tooltip"), mouseX, mouseY);
    }

    /**
     * Beside the ring (round 3): how far the shown ability reaches from the minimum charge to full, how many volleys a full charge fires, and
     * the relics bound to this spear, one line each. Nothing for a locked power; the lines of a relic the spear has not got are not there.
     * {@link WheelMath#footer} places them (under the ring when there is room above the HUD, else right of it) for the most lines any slice of
     * this spear shows, so they stay put while the cursor moves between slices.
     */
    private void drawFooter(GuiGraphics g, ItemStack stack, SpearPower power, Ability a, float open) {
        int relics = stack.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0);
        boolean voidBound = (relics & TitanSpearLedger.RELIC_VOID) != 0, heartBound = (relics & TitanSpearLedger.RELIC_HEART) != 0;
        int[] at = WheelMath.footer(width, height, 3 + (voidBound ? 1 : 0) + (heartBound ? 1 : 0));
        int cx = at[0], y = at[1];
        float maxWidth = at[2];
        if (power.has(a)) {
            int[] reach = WheelMath.reach(a, WakingConfig.spearDashRangeFull(), WakingConfig.spearChainRangeFull(), WakingConfig.spearVolleyRangeFull(),
                    WakingConfig.spearRiftRangeFull());
            if (reach != null) {
                fit(g, Component.translatable("gui.wakingworld.spear_wheel.reach", reach[0], reach[1]), cx, y, TEXT, maxWidth, 0.8F, open);
                y += WheelMath.FOOTER_LINE;
            }
            if (a == Ability.VOLLEY) {
                fit(g, Component.translatable("gui.wakingworld.spear_wheel.volleys", WakingConfig.spearVolleysFull()), cx, y, TEXT, maxWidth, 0.8F, open);
                y += WheelMath.FOOTER_LINE;
                fit(g, Component.translatable("gui.wakingworld.spear_wheel.volley_targets",
                        Component.translatable("gui.wakingworld.spear_wheel.targets." + shownTargets(stack).key())), cx, y, TEXT, maxWidth, 0.8F, open);
                y += WheelMath.FOOTER_LINE;
            }
        }
        if (voidBound) {
            fit(g, Component.translatable("gui.wakingworld.spear_wheel.relic.void"), cx, y, a.accent(), maxWidth, 0.8F, open);
            y += WheelMath.FOOTER_LINE;
        }
        if (heartBound) {
            fit(g, Component.translatable("gui.wakingworld.spear_wheel.relic.heart", Math.round(WakingConfig.spearHeartCooldownCut() * 100.0),
                    Math.round(WakingConfig.spearLifeSteal() * 100.0)), cx, y, 0xFF8FA3, maxWidth, 0.8F, open);
        }
    }

    /** The middle of the wheel: the name in its accent, one line, the damage and the cooldown; a locked power names its Awakening. */
    private void drawCentre(GuiGraphics g, SpearPower power, Ability a, float open) {
        int cx = centreX(), cy = centreY();
        float maxWidth = 62.0F;
        boolean locked = !power.has(a);
        fit(g, Component.translatable(a.nameKey()), cx, cy - 19, locked ? LOCKED_TEXT : a.accent(), maxWidth, 0.85F, open);
        if (locked) {
            fit(g, Component.translatable("title.wakingworld.titan_spear.awaken", me.lovkar.wakingworld.titanspear.SpearRules.roman(a.awakening())), cx, cy - 6, TEXT, maxWidth, 0.8F, open);
            fit(g, Component.translatable(infoKey(a)), cx, cy + 6, LOCKED_TEXT, maxWidth, 0.7F, open);
        } else {
            fit(g, Component.translatable(infoKey(a)), cx, cy - 7, TEXT, maxWidth, 0.7F, open);
            fit(g, Component.translatable(damageKey(a)), cx, cy + 4, 0xFFFFFF, maxWidth, 0.7F, open);
            fit(g, Component.translatable("gui.wakingworld.spear_wheel.cooldown", String.format(Locale.ROOT, "%d", a.cooldownTicks() / 20)), cx, cy + 14, LOCKED_TEXT, maxWidth, 0.7F, open);
        }
    }

    /** One line of text centred on {@code x}, shrunk to fit {@code maxWidth} but never above {@code scale}. */
    private void fit(GuiGraphics g, Component text, int x, int y, int rgb, float maxWidth, float scale, float open) {
        int w = Math.max(1, font.width(text));
        float s = Math.min(scale, maxWidth / w);
        g.pose().pushPose();
        g.pose().translate(x, y, 0.0F);
        g.pose().scale(s, s, 1.0F);
        g.drawString(font, text, -w / 2, 0, withAlpha(open, rgb), true);
        g.pose().popPose();
    }

    private static String infoKey(Ability a) {
        return switch (a) {
            case RIFT -> "gui.wakingworld.spear_wheel.info.rift_throw";
            case DASH -> "gui.wakingworld.spear_wheel.info.void_dash";
            case VOLLEY -> "gui.wakingworld.spear_wheel.info.shard_volley";
            case CHAIN -> "gui.wakingworld.spear_wheel.info.void_chain";
            case SLAM -> "gui.wakingworld.spear_wheel.info.sky_slam";
        };
    }

    private static String damageKey(Ability a) {
        return switch (a) {
            case RIFT -> "gui.wakingworld.spear_wheel.damage.rift_throw";
            case DASH -> "gui.wakingworld.spear_wheel.damage.void_dash";
            case VOLLEY -> "gui.wakingworld.spear_wheel.damage.shard_volley";
            case CHAIN -> "gui.wakingworld.spear_wheel.damage.void_chain";
            case SLAM -> "gui.wakingworld.spear_wheel.damage.sky_slam";
        };
    }

    // ---- geometry -----------------------------------------------------------------------------------------------

    /** Maps a point (GUI pixels from the wheel's centre) to a texture coordinate. */
    private interface Uv {
        float u(double dx, double dy);

        float v(double dx, double dy);
    }

    /** The ring art centred on the wheel and turned by {@code turn} radians, so the runes of the rim creep round. */
    private static Uv ringUv(double turn) {
        double cos = Math.cos(turn), sin = Math.sin(turn);
        return new Uv() {
            @Override
            public float u(double dx, double dy) {
                return (float) (0.5 + (dx * cos - dy * sin) / RING_TEXTURE_SIZE);
            }

            @Override
            public float v(double dx, double dy) {
                return (float) (0.5 + (dx * sin + dy * cos) / RING_TEXTURE_SIZE);
            }
        };
    }

    /** The glow blob centred on a point of the slice, so the slice's own edges cut it to the wedge. */
    private static Uv glowUv(double mx, double my) {
        return new Uv() {
            @Override
            public float u(double dx, double dy) {
                return (float) (0.5 + (dx - mx) / GLOW_SIZE);
            }

            @Override
            public float v(double dx, double dy) {
                return (float) (0.5 + (dy - my) / GLOW_SIZE);
            }
        };
    }

    /**
     * Draws an arc of the ring - from angle {@code a0} to {@code a1}, radius {@code r0} to {@code r1} - as a triangle strip, moved by
     * {@code move}. The texture coordinates come from where the point would be unmoved, so a slice that moves out takes its art with it.
     */
    private static void strip(Matrix4f m, int cx, int cy, double a0, double a1, double r0, double r1, double[] move, boolean textured, Uv uv, ResourceLocation texture, int argb) {
        RenderSystem.setShader(textured ? GameRenderer::getPositionTexColorShader : GameRenderer::getPositionColorShader);
        if (textured) RenderSystem.setShaderTexture(0, texture);
        int segments = Math.max(2, (int) Math.ceil((a1 - a0) / 3.0));
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLE_STRIP,
                textured ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        for (int s = 0; s <= segments; s++) {
            double angle = a0 + (a1 - a0) * s / segments;
            for (int edge = 0; edge < 2; edge++) {
                double[] p = WheelMath.point(angle, edge == 0 ? r1 : r0);
                b.addVertex(m, (float) (cx + p[0] + move[0]), (float) (cy + p[1] + move[1]), 0.0F);
                if (textured) b.setUv(uv.u(p[0], p[1]), uv.v(p[0], p[1]));
                b.setColor(argb);
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static int argb(float alpha, int rgb) {
        return (Mth.clamp(Math.round(alpha * 255.0F), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    /** A colour for text: vanilla draws an alpha below 4 as opaque, so a fading wheel keeps at least 4. */
    private static int withAlpha(float alpha, int rgb) {
        return (Math.max(4, Mth.clamp(Math.round(alpha * 255.0F), 0, 255)) << 24) | (rgb & 0xFFFFFF);
    }
}
