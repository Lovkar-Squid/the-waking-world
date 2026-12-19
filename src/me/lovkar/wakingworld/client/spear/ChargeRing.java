package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.systems.RenderSystem;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.TitanSpearClient;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearCharge;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * The HUD of a charge (round 3 plan 3.2, R3f): the ring round the crosshair that fills while the spear is drawn, the outer ring that fills over
 * the overcharge ticks when the Void Sigil is bound, and the combo arc under the crosshair. One GUI layer, {@code wakingworld:spear_charge},
 * registered above vanilla's crosshair.
 *
 * <p><b>No rotated sprites.</b> A sprite turned by anything but a quarter turn breaks the pixel grid the art is made on. So
 * {@code tools/textures/relic_fx.py} bakes the rings as axis-aligned frames, {@code charge_ring.png} (25 frames of 20x20: 0 to 24 of 24
 * segments lit, the three pips baked in) and {@code charge_ring_over.png} (14 frames of 26x26: 0 to 12 of 12 lit, then a "ready" frame), and this
 * layer draws one frame, unrotated, at integer GUI pixels, tinted with the ability's colour. The arc is drawn from whole pixels as well.</p>
 *
 * <p>The frame choice is pure ({@link #lit}, {@link #overLit}, {@link #arcHalfWidth}) and so are the numbers the rest of the charge feedback reads
 * ({@link Charge}, {@link #stageOf}, {@link #humPitch}, {@link #emberScale}, {@link #veinHz}, {@link #fovPush}), so that the headless check runs them.
 * The ring is hidden with F1, in spectator, and when the client key {@code spearChargeRing} is off.</p>
 */
public final class ChargeRing {
    private ChargeRing() {
    }

    /** Segments of the inner ring, and its frames (0 to 24 lit), each 20 px square. */
    public static final int SEGMENTS = 24, FRAMES = SEGMENTS + 1, FRAME = 20;
    /** Segments of the outer (overcharge) ring, its frames (0 to 12 lit, then ready), each 26 px square. */
    public static final int OVER_SEGMENTS = 12, OVER_FRAMES = OVER_SEGMENTS + 2, OVER_FRAME = 26;
    /** The ready frame of the outer ring. */
    public static final int OVER_READY = OVER_SEGMENTS + 1;
    /** The thirds of the charge the pips and the stage sounds sit at: 1/3, 2/3 and 1. */
    public static final int STAGES = 3;

    public static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath("wakingworld", "spear_charge");
    private static final ResourceLocation RING = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/spear/charge_ring.png");
    private static final ResourceLocation OVER = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/spear/charge_ring_over.png");

    /** The outer ring's tint: the Void Sigil's violet, and white-violet once the overcharge is ready. */
    private static final int OVER_COLOUR = 0xB266FF, OVER_READY_COLOUR = 0xE6D4FF;
    /** The arc's tint when the selected ability is the one used last (no combo is possible with it): a quiet grey. */
    private static final int ARC_SAME = 0x8C8C99;
    /** The arc: a shallow curve of this many pixel columns under the crosshair, on a circle of this radius, 2 px thick. */
    public static final int ARC_COLUMNS = 17, ARC_RADIUS = 16, ARC_THICK = 2;

    // ---- the pure part ------------------------------------------------------------------------------------------------

    /** The frame of the inner ring for the charge fraction {@code f}: {@code round(24 f)} segments lit, 0 below the minimum charge (f below 0), 24 from full. */
    public static int lit(float f) {
        if (!(f > 0.0F)) return 0;
        return Math.min(SEGMENTS, Math.round(SEGMENTS * f));
    }

    /**
     * The frame of the outer ring {@code ticksPastFull} ticks after full charge, for an overcharge of {@code over} ticks: 0 to 12 segments lit as the
     * overcharge fills, and {@link #OVER_READY} once it is ready (also for an overcharge of no length).
     */
    public static int overLit(int ticksPastFull, int over) {
        if (over <= 0 || ticksPastFull >= over) return OVER_READY;
        if (ticksPastFull <= 0) return 0;
        return Math.min(OVER_SEGMENTS, Math.round(OVER_SEGMENTS * (float) ticksPastFull / over));
    }

    /** The stage a fraction is in: 0 below a third, 1 from a third, 2 from two thirds, 3 at full (f = 1); the stage sounds play when it rises. */
    public static int stageOf(float f) {
        if (f >= 1.0F) return STAGES;
        if (f >= 2.0F / 3.0F) return 2;
        if (f >= 1.0F / 3.0F) return 1;
        return 0;
    }

    /** The charge hum's pitch: 0.8 at the minimum charge to 1.3 at full. */
    public static float humPitch(float f) {
        return 0.8F + 0.5F * clamp01(f);
    }

    /** The factor on the charge embers: 1 at the minimum charge, 2.5 at full. */
    public static float emberScale(float f) {
        return 1.0F + 1.5F * clamp01(f);
    }

    /** The vein's pulse in hertz: 1 at the minimum charge, 3 at full. */
    public static float veinHz(float f) {
        return 1.0F + 2.0F * clamp01(f);
    }

    /** The share the field of view narrows by: 8 % at the minimum charge to 14 % at full (before the player's own FOV-effects slider). */
    public static float fovPush(float f) {
        return 0.08F + 0.06F * clamp01(f);
    }

    /**
     * The half width, in columns either side of the middle, of the combo arc when {@code left} (0 to 1) of the window remains: the whole
     * {@link #ARC_COLUMNS} at 1, shrinking to the middle column and then nothing; -1 for nothing at all (the window is closed).
     */
    public static int arcHalfWidth(float left) {
        if (!(left > 0.0F)) return -1;
        int cols = Math.max(1, Math.min(ARC_COLUMNS, Math.round(ARC_COLUMNS * left)));
        return (cols - 1) / 2;
    }

    /** How many pixels the arc's column {@code x} (-8 to 8 from the middle) is below its middle one: the circle of radius {@link #ARC_RADIUS}. */
    public static int arcDrop(int x) {
        return ARC_RADIUS - (int) Math.round(Math.sqrt((double) ARC_RADIUS * ARC_RADIUS - (double) x * x));
    }

    private static float clamp01(float f) {
        return f < 0.0F ? 0.0F : Math.min(1.0F, f);
    }

    /**
     * A hold of the spear, as the feedback reads it: which ability and whether it is a combo, the ticks held, the charge fraction {@code f} (-1
     * below the minimum, 0 at it, 1 at full and after), the held count full charge is reached at, whether the Void Sigil is bound, whether the
     * hold is overcharged and how many ticks it is past full. Built from the same {@link SpearCharge} rules the item releases by.
     */
    public record Charge(Ability ability, boolean combo, int held, float f, int min, int fullHeld, boolean voidBound, boolean over, int pastFull) {
        public static Charge of(Ability ability, boolean combo, int held, int full, int over, boolean voidBound) {
            return of(ability, combo, held, full, over, voidBound, 0.0);
        }

        /** {@link #of(Ability, boolean, int, int, int, boolean)} with the combo's floor ({@code spearComboCharge}): in a combo the ring starts there. */
        public static Charge of(Ability ability, boolean combo, int held, int full, int over, boolean voidBound, double comboFloor) {
            int min = SpearCharge.minCharge(ability, combo);
            int fullHeld = SpearCharge.fullPrime(ability, full) - (ability.minCharge() - min);
            return new Charge(ability, combo, held, SpearCharge.fraction(held, ability, combo, full, comboFloor), min, fullHeld, voidBound,
                    SpearCharge.overcharged(held, ability, combo, full, over, voidBound), Math.max(0, held - fullHeld));
        }

        /** The charge fraction for the effects (never below 0). */
        public float f0() {
            return clamp01(f);
        }

        /** Whether full charge has been reached. */
        public boolean full() {
            return held >= fullHeld;
        }
    }

    // ---- the layer -----------------------------------------------------------------------------------------------------

    /** The mod bus's {@code RegisterGuiLayersEvent}: the layer goes above vanilla's crosshair. */
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, ChargeRing::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer me = mc.player;
        if (me == null || mc.options.hideGui || me.isSpectator() || mc.screen != null) return;
        try {
            // vanilla's crosshair is 15 px square at ((w - 15) / 2, (h - 15) / 2): the 20 and 26 px frames are centred on the same pixel
            int left = (g.guiWidth() - 15) / 2, top = (g.guiHeight() - 15) / 2;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            if (WakingConfig.spearChargeRing()) {
                Charge c = TitanSpearClient.charge();
                if (c != null) ring(g, left, top, c);
            }
            arc(g, left, top, me, delta.getGameTimeDeltaPartialTick(true));
        } finally {
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static void tint(GuiGraphics g, int rgb, float alpha) {
        g.setColor(((rgb >> 16) & 0xFF) / 255.0F, ((rgb >> 8) & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F, alpha);
    }

    private static void ring(GuiGraphics g, int left, int top, Charge c) {
        // the inner ring's centre is 8 px in from the crosshair's left and top edge (its 20 px frame starts 2 px before)
        tint(g, c.ability().accent(), 0.95F);
        g.blit(RING, left - 2, top - 2, lit(c.f()) * FRAME, 0, FRAME, FRAME, FRAME * FRAMES, FRAME);
        if (c.voidBound() && c.full()) {
            int frame = overLit(c.pastFull(), WakingConfig.spearOverchargeTicks());
            tint(g, frame == OVER_READY ? OVER_READY_COLOUR : OVER_COLOUR, 0.95F);
            g.blit(OVER, left - 5, top - 5, frame * OVER_FRAME, 0, OVER_FRAME, OVER_FRAME, OVER_FRAME * OVER_FRAMES, OVER_FRAME);
        }
        // the shader colour multiplies everything drawn after it, the combo arc's fills too: back to white before the arc
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** The combo arc: under the crosshair, shrinking over the window; the selected ability's colour when it differs from the last one used. */
    private static void arc(GuiGraphics g, int left, int top, LocalPlayer me, float partial) {
        ItemStack hand = me.getMainHandItem();
        if (!SpearKeys.working(hand)) return;
        long now = me.level().getGameTime();
        int half = arcHalfWidth(SpearComboClient.windowLeft(now, partial));
        if (half < 0) return;
        Ability shown = SpearKeys.displayed(hand);
        int colour = shown.index() == SpearComboClient.lastAbilityIndex() ? ARC_SAME : shown.accent();
        int cx = left + 7, cy = top + 7 + 16 + 3;                       // the crosshair's middle pixel, then below the ring and the outer ring's edge
        int argb = 0xE0000000 | colour;
        for (int x = -half; x <= half; x++) {
            int y = cy + arcDrop(x);
            g.fill(cx + x, y, cx + x + 1, y + ARC_THICK, argb);
        }
    }

    /** Whether the Void Sigil is bound on this stack and on (the synced relics component and {@code spearRelics}), as the server reads it at the release. */
    public static boolean voidBound(ItemStack stack) {
        return TitanSpears.voidOn(stack.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0));
    }
}
