package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.ritual.SigilAltarBlockEntity;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.sigil.Element;
import me.lovkar.wakingworld.titanspear.sigil.SigilText;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.CommonInputs;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The Sigil Altar's screen (sigil plan 5.3): own, non-pausing, 352x224 and scaled down on a small window. On the left the spear at 4x on a turning
 * plinth (the altar's top) and the six sockets in a hexagon in the altar's cup order - empty, carried (half-lit, pulsing, "x2"), bound (lit),
 * focused; on the right five power rows with two element slots each, locked rows with a padlock and their Awakening; below, a narrated status line;
 * the void vignette behind, motes in the bound colours, a spark thread from each bound element to its slot. Carried counts come from the client's
 * inventory every frame.
 *
 * <ul>
 * <li><b>Bind</b>: click a carried socket; the confirm panel asks "Give the Sigil of Ice to the spear for good? A Titan Key will need a new one." and
 * [Begin the Binding] is <i>held</i> for 20 ticks (mouse or Enter/Space), then {@code SigilBegin}; the screen fades to the world in 8 ticks and the rite
 * plays. After the settle the server sends {@code SigilState(open)} and the screen comes back, so the new land can be given a power at once.</li>
 * <li><b>Assign</b>: click a bound element (or drag it) and then a slot ({@code SigilAssign}); right-click, or Delete, takes it off. Every action is
 * answered by a fresh {@code SigilState}; an optimistic move that is not confirmed in {@link #ROLLBACK} ticks is rolled back. A refusal the screen can
 * foresee is shown in grey with the locked sound, in the words of the server's own lines ({@link SigilText#refusal}).</li>
 * <li><b>Closing</b> sends {@code SigilCancel} (outside a rite; the screen is already closed during one); the server's {@code SigilState(close)} closes it
 * and forgets the kneeling player on this client.</li>
 * <li><b>Relics</b> (round 3 plan 3.7): two more sockets in the stage's top corners, the Void Sigil left and the Heart of the End right, in the
 * same frames with the relic's own glyph. A click on a carried relic sends {@code RelicBegin} and the rite plays, as the plan says (with
 * {@link #RELIC_HOLD_TO_CONFIRM} it goes through the sigil's confirm panel and hold instead); a bound one is only shown; one not carried says
 * so in grey. Relics go on no power.</li>
 * <li><b>Accessibility</b>: the sockets and the slots are real widgets - Tab and the arrow keys move between them, Enter or Space acts, Delete takes
 * a land off its power, each is narrated - and every element has its own glyph and its own place.</li>
 * </ul>
 */
public final class SigilScreen extends Screen {
    // ---- the layout (tools/textures/sigil_fx.py documents the same numbers) --------------------------------------------
    static final int W = 352, H = 224;
    public static final int STAGE_X = 12, STAGE_Y = 12, STAGE_W = 120, STAGE_H = 160;
    public static final double CENTRE_X = 72.0, CENTRE_Y = 92.0, SOCKET_RADIUS = 52.0;
    private static final int ROW_X = 140, ROW_Y = 14, ROW_STEP = 32, ROW_W = 200, ROW_H = 28, SLOT_X0 = 150, SLOT_STEP = 22, SLOT_Y = 5;
    private static final int STATUS_X = 12, STATUS_Y = 180, STATUS_W = 328, STATUS_H = 32;
    private static final int CONFIRM_W = 160, CONFIRM_H = 64, BAR_X = 40, BAR_Y = 51, BAR_W = 80, BAR_H = 6;
    /**
     * The bind panel's question: from x 6 to 154 inside the panel's 3-px frame, three lines above the label. With the vanilla font every
     * element's sentence wraps to three lines at this width (HeadlessCheck splits all six with the real glyph widths); a longer translation
     * gets a fourth line at a tighter spacing rather than losing its end.
     */
    public static final int CONFIRM_TEXT_X = 6, CONFIRM_TEXT_W = CONFIRM_W - 2 * CONFIRM_TEXT_X, CONFIRM_LINES = 3;
    /** Ticks [Begin the Binding] is held (plan Q5: a 1 s hold, then the 5 s rite), the fade to the world, and the wait for the server's word on a move. */
    public static final int HOLD_TICKS = 20, FADE_TICKS = 8, ROLLBACK = 40;
    public static final int SOCKET_SIZE = 24, SLOT_SIZE = 18;
    /** The relic sockets (round 3): socket index 6 the Void Sigil, 7 the Heart of the End, centred in the stage's top corners. */
    public static final int RELIC_VOID = 6, RELIC_HEART = 7, SOCKETS = 8;
    public static final int RELIC_VOID_X = 26, RELIC_HEART_X = 118, RELIC_Y = 26;
    /** A relic glyph's cell in {@code relic_glyphs} (rows Void, Heart; columns empty, filled, carried). */
    public static final int RELIC_CELL_W = 16, RELIC_CELL_H = 12;
    /**
     * Whether a click on a carried relic opens the sigil's confirm panel and its 1 s hold before {@code RelicBegin} (true), or sends
     * {@code RelicBegin} at once (false: the round 3 plan 3.7, "a click sends {@code RelicBegin}"). The tooltip already says it binds for good.
     * An owner choice for the TEST6 look.
     */
    public static final boolean RELIC_HOLD_TO_CONFIRM = false;

    /**
     * What a click on a relic socket does. Pure (no game, no screen), so HeadlessCheck pins it: a bound relic is only shown, one not carried
     * is refused with {@code no_relic}, a restless holder (moving, off the ground or still calming) is refused as for a sigil, and a carried
     * one either begins at once or opens the confirm panel ({@link #RELIC_HOLD_TO_CONFIRM}).
     */
    public enum RelicClick {
        SHOW_BOUND, NOT_CARRIED, RESTLESS, CONFIRM, BEGIN;

        public static RelicClick of(boolean bound, int carried, boolean restless, boolean holdToConfirm) {
            if (bound) return SHOW_BOUND;
            if (carried <= 0) return NOT_CARRIED;
            if (restless) return RESTLESS;
            return holdToConfirm ? CONFIRM : BEGIN;
        }
    }

    private static final ResourceLocation FRAME = gui("frame"), CONFIRM = gui("confirm"), SOCKET = gui("socket"), SLOT = gui("slot"), PLINTH = gui("spear_plinth"),
            THREAD = gui("thread"), HOLD_BAR = gui("hold_bar");
    private static final ResourceLocation VIGNETTE = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/spear/vignette_void.png");
    private static final ResourceLocation LOCK = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/spear/lock.png");
    private static final ResourceLocation MOTES = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/fx/spear/sigil/motes.png");
    private static final ResourceLocation RELIC_GLYPHS = SigilRiteFx.RELIC_GLYPHS;
    private static final ResourceLocation[] ICONS = new ResourceLocation[Ability.COUNT];

    static {
        for (int i = 0; i < Ability.COUNT; i++) {
            ICONS[i] = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/spear/icon_" + i + ".png");
        }
    }

    private static ResourceLocation gui(String name) {
        return ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "textures/gui/sigil/" + name + ".png");
    }

    private static final int TEXT = 0xE6D4FF, DIM = 0x9A8FB5, GREY = 0xA0A0AE, LOCKED_TEXT = 0x9A9AA6;

    // ---- the state ---------------------------------------------------------------------------------------------------
    /** What the server last said. */
    private int socketed, assign, unlocked, calmLeft;
    /** The relics bound to the spear (round 3): bit 0 the Void Sigil, bit 1 the Heart of the End. */
    private int relics;
    private BlockPos altar;
    /** What is shown: the server's, with an optimistic move on top until the server answers. */
    private int shownAssign;
    private int pending;
    /** The bound element picked up to be put on a power, or -1; the carried element (or relic socket, 6 or 7) being confirmed, or -1. */
    private int selected = -1, confirm = -1;
    private boolean holding;
    /** Whether a key press may start the hold: false while the key that opened the bind panel is still down. */
    private boolean keyArmed = true;
    private int hold, age, fade = -1, refusalTicks;
    private boolean riteBegun, serverClosed;
    private Component refusal, notice;
    private int noticeTicks;
    // a drag from a socket; the pick before the press that began it (the press itself picks or drops the land, which a drag let go of
    // anywhere but a slot takes back)
    private int dragElement = -1, pressSelected = -1;
    private double dragX, dragY, pressX, pressY;
    private boolean dragging;
    private float scale = 1.0F;
    private int ox, oy;
    private final int[] carried = new int[SOCKETS];
    private final List<Mote> motes = new ArrayList<>();
    private final SocketWidget[] socketWidgets = new SocketWidget[SOCKETS];
    private final SlotWidget[][] slotWidgets = new SlotWidget[Ability.COUNT][SpearSigils.PER_ABILITY];

    private static final class Mote {
        double x, y, vx, vy;
        int age, life, element, frame;
    }

    public SigilScreen(WakingNet.SigilState state) {
        super(Component.translatable("gui.wakingworld.titan_spear.sigil.title"));
        apply(state);
    }

    // ---- what the server says -----------------------------------------------------------------------------------------

    /** {@code SigilState}: the open, refresh and close of a session, routed here from {@code ClientHooks.sigilState}. */
    public static void onState(WakingNet.SigilState state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (state.mode() == WakingNet.SIGIL_CLOSE) {
            // the server ended the session: the screen goes, and this client no longer shows him kneeling
            if (mc.screen instanceof SigilScreen screen) {
                screen.serverClosed = true;
                screen.onClose();
            }
            SigilAltarBlockEntity.forgetClientOccupant(mc.player.getUUID());
            return;
        }
        if (mc.screen instanceof SigilScreen screen) {
            screen.apply(state);
            if (state.mode() == WakingNet.SIGIL_OPEN) screen.cancelFade();
            return;
        }
        if (state.mode() == WakingNet.SIGIL_OPEN && mc.level != null) WakingWorld.hooks.openSigils(state);
    }

    private void apply(WakingNet.SigilState s) {
        this.socketed = s.socketed() & 0x3F;
        this.assign = s.assign() & 0x3FFFF;
        this.unlocked = s.unlocked();
        this.calmLeft = Math.max(0, s.calmLeft());
        this.altar = s.altar();
        this.relics = s.relics() & 3;
        this.shownAssign = this.assign;
        this.pending = 0;
        if (selected >= 0 && !isBound(selected)) selected = -1;
        if (confirm >= 0 && (isBound(confirm) || relicBound(confirm))) {
            confirm = -1;
            hold = 0;
            holding = false;
        }
    }

    private void cancelFade() {
        fade = -1;
        riteBegun = false;
    }

    private boolean isBound(int e) {
        return e >= 0 && e < Element.COUNT && (socketed & (1 << e)) != 0;
    }

    /** Whether relic socket {@code k} (6 the Void Sigil, 7 the Heart) is bound; false for an element's socket. */
    private boolean relicBound(int k) {
        return isRelic(k) && (relics & (1 << (k - RELIC_VOID))) != 0;
    }

    private static boolean isRelic(int k) {
        return k == RELIC_VOID || k == RELIC_HEART;
    }

    /** A relic socket's name, the altar's own words for it. */
    static Component relicName(int k) {
        return Component.translatable(k == RELIC_VOID ? "gui.wakingworld.sigil_altar.relic.void" : "gui.wakingworld.sigil_altar.relic.heart");
    }

    /** What a relic gives the spear: the wheel's own line for it (the Heart's with the config's numbers). */
    static Component relicGift(int k) {
        if (k == RELIC_VOID) return Component.translatable("gui.wakingworld.spear_wheel.relic.void");
        return Component.translatable("gui.wakingworld.spear_wheel.relic.heart", Math.round(WakingConfig.spearHeartCooldownCut() * 100.0),
                Math.round(WakingConfig.spearLifeSteal() * 100.0));
    }

    /** The confirm panel's and the tooltip's second line for a relic: binds for good, and what it gives. */
    static Component relicHint(int k) {
        return Component.translatable("gui.wakingworld.sigil_altar.relic.hint", relicGift(k));
    }

    /** A socket's centre in panel coordinates: the six elements on the hexagon, the two relics in the stage's top corners. */
    private static int socketCx(int e) {
        if (e == RELIC_VOID) return RELIC_VOID_X;
        if (e == RELIC_HEART) return RELIC_HEART_X;
        return (int) Math.round(CENTRE_X + SOCKET_RADIUS * Math.cos(Math.toRadians(30 + 60 * e)));
    }

    private static int socketCy(int e) {
        if (isRelic(e)) return RELIC_Y;
        return (int) Math.round(CENTRE_Y + SOCKET_RADIUS * Math.sin(Math.toRadians(30 + 60 * e)));
    }

    private SpearSigils shown() {
        return new SpearSigils(socketed, shownAssign);
    }

    private boolean isUnlocked(int ability) {
        return ability >= 0 && ability < Ability.COUNT && (unlocked & (1 << ability)) != 0;
    }

    // ---- screen lifecycle -----------------------------------------------------------------------------------------------

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        scale = Math.min(1.0F, Math.min((width - 8) / (float) W, (height - 8) / (float) H));
        scale = Math.max(0.4F, scale);
        ox = Math.round((width - W * scale) / 2.0F);
        oy = Math.round((height - H * scale) / 2.0F);
        for (int e = 0; e < SOCKETS; e++) {
            int cx = socketCx(e), cy = socketCy(e);
            socketWidgets[e] = addRenderableWidget(new SocketWidget(e, px(cx - SOCKET_SIZE / 2), py(cy - SOCKET_SIZE / 2), Math.round(SOCKET_SIZE * scale)));
        }
        for (int r = 0; r < Ability.COUNT; r++) {
            for (int s = 0; s < SpearSigils.PER_ABILITY; s++) {
                slotWidgets[r][s] = addRenderableWidget(new SlotWidget(r, s, px(slotX(s)), py(slotY(r)), Math.round(SLOT_SIZE * scale)));
            }
        }
    }

    private int px(double panelX) {
        return ox + Math.round((float) (panelX * scale));
    }

    private int py(double panelY) {
        return oy + Math.round((float) (panelY * scale));
    }

    private double panelX(double mouseX) {
        return (mouseX - ox) / scale;
    }

    private double panelY(double mouseY) {
        return (mouseY - oy) / scale;
    }

    private static int slotX(int s) {
        return ROW_X + SLOT_X0 + s * SLOT_STEP;
    }

    private static int slotY(int row) {
        return ROW_Y + row * ROW_STEP + SLOT_Y;
    }

    @Override
    public void tick() {
        age++;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof TitanSpearItem)) {
            onClose();
            return;
        }
        if (calmLeft > 0) calmLeft--;
        if (refusalTicks > 0 && --refusalTicks == 0) refusal = null;
        if (noticeTicks > 0 && --noticeTicks == 0) notice = null;
        if (shownAssign != assign && ++pending > ROLLBACK) {
            shownAssign = assign;
            pending = 0;
        }
        if (fade >= 0) {
            if (++fade >= FADE_TICKS) {
                riteBegun = true;
                super.onClose();
            }
            return;
        }
        if (confirm >= 0) {
            if (holding) {
                if (hold == 0) SpearKeys.play(WakingSounds.SPEAR_SIGIL_HOLD.get(), 1.0F);
                if (++hold >= HOLD_TICKS) begin();
            } else if (hold > 0) {
                hold = Math.max(0, hold - 2);
            }
        }
        tickMotes();
    }

    /** Asks the server to bind the confirmed element (or relic), and starts the fade to the world. */
    private void begin() {
        int e = confirm;
        confirm = -1;
        holding = false;
        hold = 0;
        if (e < 0) return;
        offer(e);
    }

    /**
     * Sends the Begin of element {@code e} (or relic socket 6 or 7) and starts the fade to the world. A refusal that keeps the session
     * brings the screen back ({@code SigilState(open)}).
     */
    private void offer(int e) {
        if (isRelic(e)) WakingNet.sendRelicBegin(e - RELIC_VOID);
        else WakingNet.sendSigilBegin(e);
        fade = 0;
        riteBegun = true;
    }

    /** Back in the world: tell the server unless a rite took the screen (it is already closed then) or the server closed it. */
    @Override
    public void removed() {
        if (!riteBegun && !serverClosed) WakingNet.sendSigilCancel();
        super.removed();
    }

    // ---- actions ---------------------------------------------------------------------------------------------------------

    /** A refusal in grey with the locked sound, in the words of the server's own line; a kind with no line says nothing. */
    private void refuse(String kind) {
        String key = SigilText.refusal(kind);
        if (key == null) return;
        refusal = Component.translatable(key);
        refusalTicks = 80;
        SpearKeys.play(WakingSounds.SPEAR_WHEEL_LOCKED.get(), 1.0F);
    }

    private void say(Component line) {
        notice = line;
        noticeTicks = 100;
        refusal = null;
        refusalTicks = 0;
    }

    private void clickSocket(int e) {
        if (fade >= 0) return;
        if (confirm >= 0) return;
        if (isRelic(e)) {
            clickRelic(e);
            return;
        }
        if (isBound(e)) {
            selected = selected == e ? -1 : e;
            if (selected >= 0) say(Component.translatable("gui.wakingworld.titan_spear.sigil.hint.picked", Component.translatable(SigilText.name(e))));
            return;
        }
        if (carried[e] <= 0) {
            refuse("no_sigil");
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (calmLeft > 0 || player == null || !player.onGround()) {              // the server refuses a binding to one who is restless or off the ground
            refuse("restless");
            return;
        }
        selected = -1;
        confirm = e;
        hold = 0;
        holding = false;
        keyArmed = true;
        refusal = null;
    }

    /**
     * A relic's socket ({@link RelicClick}): a bound relic is only shown (it goes on no power); one not carried says so in grey (the server's
     * own line); a restless holder is refused as for a sigil; else the click sends {@code RelicBegin} at once (plan 3.7), or, with
     * {@link #RELIC_HOLD_TO_CONFIRM}, opens the same confirm panel and hold as a sigil's.
     */
    private void clickRelic(int k) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean restless = calmLeft > 0 || player == null || !player.onGround();
        switch (RelicClick.of(relicBound(k), carried[k], restless, RELIC_HOLD_TO_CONFIRM)) {
            case SHOW_BOUND -> {
                selected = -1;
                say(Component.translatable("gui.wakingworld.titan_spear.sigil.socket.bound", relicName(k)));
            }
            case NOT_CARRIED -> {
                refusal = Component.translatable("chat.wakingworld.sigil.no_relic", relicName(k));
                refusalTicks = 80;
                SpearKeys.play(WakingSounds.SPEAR_WHEEL_LOCKED.get(), 1.0F);
            }
            case RESTLESS -> refuse("restless");
            case CONFIRM -> {
                selected = -1;
                confirm = k;
                hold = 0;
                holding = false;
                keyArmed = true;
                refusal = null;
            }
            case BEGIN -> {
                selected = -1;
                refusal = null;
                offer(k);
            }
        }
    }

    private void clickSlot(int row, int slot) {
        if (fade >= 0 || confirm >= 0) return;
        if (!isUnlocked(row)) {
            refuse("locked");
            return;
        }
        if (selected < 0) {
            int e = elementInSlot(row, slot);
            if (e >= 0) {
                selected = e;
                say(Component.translatable("gui.wakingworld.titan_spear.sigil.hint.picked", Component.translatable(SigilText.name(e))));
            } else {
                say(Component.translatable("gui.wakingworld.titan_spear.sigil.hint.keys"));
            }
            return;
        }
        assignTo(selected, row, slot);
    }

    /** The element in a row's slot: the row's elements in element order, the first in slot 0, the second in slot 1. */
    private int elementInSlot(int row, int slot) {
        int mask = shown().maskOn(row);
        int seen = 0;
        for (int e = 0; e < Element.COUNT; e++) {
            if ((mask & (1 << e)) == 0) continue;
            if (seen++ == slot) return e;
        }
        return -1;
    }

    private void assignTo(int e, int row, int slot) {
        if (calmLeft > 0) {
            refuse("restless");
            return;
        }
        SpearSigils now = shown();
        int bump = -1;
        if (Integer.bitCount(now.maskOn(row) & ~(1 << e)) >= SpearSigils.PER_ABILITY) {
            int there = elementInSlot(row, slot);
            bump = there >= 0 && there != e ? there : lowestOn(now.maskOn(row) & ~(1 << e));
        }
        SpearSigils.Result r = now.assign(e, row, bump, unlocked);
        if (!r.ok()) {
            refuse(r.refusal());
            return;
        }
        shownAssign = r.value().assign();
        pending = 1;
        WakingNet.sendSigilAssign(e, row, bump);
        say(Component.translatable("gui.wakingworld.titan_spear.sigil.hint.moved", Component.translatable(SigilText.name(e)), Component.translatable(Ability.byIndex(row).nameKey())));
        selected = -1;
    }

    private static int lowestOn(int mask) {
        for (int e = 0; e < Element.COUNT; e++) if ((mask & (1 << e)) != 0) return e;
        return -1;
    }

    private void takeOff(int e) {
        if (e < 0 || fade >= 0 || confirm >= 0) return;
        if (!isBound(e) || shown().abilityOf(e) < 0) return;
        if (calmLeft > 0) {
            refuse("restless");
            return;
        }
        SpearSigils.Result r = shown().assign(e, -1, -1, unlocked);
        if (!r.ok()) {
            refuse(r.refusal());
            return;
        }
        shownAssign = r.value().assign();
        pending = 1;
        WakingNet.sendSigilAssign(e, -1, -1);
        say(Component.translatable("gui.wakingworld.titan_spear.sigil.hint.off", Component.translatable(SigilText.name(e))));
        if (selected == e) selected = -1;
    }

    // ---- input -----------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (fade >= 0) return true;
        double mx = panelX(mouseX), my = panelY(mouseY);
        if (confirm >= 0) {
            if (button == 1) {
                cancelConfirm();
            } else if (button == 0) {
                int x = (W - CONFIRM_W) / 2, y = (H - CONFIRM_H) / 2;
                if (mx >= x + BAR_X - 6 && mx <= x + BAR_X + BAR_W + 6 && my >= y + BAR_Y - 14 && my <= y + BAR_Y + BAR_H + 6) holding = true;
                else if (mx < x || mx > x + CONFIRM_W || my < y || my > y + CONFIRM_H) cancelConfirm();
            }
            return true;
        }
        if (button == 1) {
            for (int r = 0; r < Ability.COUNT; r++) {
                for (int s = 0; s < SpearSigils.PER_ABILITY; s++) {
                    if (inside(mx, my, slotX(s), slotY(r), SLOT_SIZE, SLOT_SIZE)) {
                        takeOff(elementInSlot(r, s));
                        return true;
                    }
                }
            }
            for (int e = 0; e < Element.COUNT; e++) {
                if (socketHit(e, mx, my)) {
                    takeOff(e);
                    return true;
                }
            }
            return true;
        }
        if (button == 0) {
            pressX = mouseX;
            pressY = mouseY;
            dragging = false;
            dragElement = -1;
            pressSelected = selected;
            for (int e = 0; e < Element.COUNT; e++) if (socketHit(e, mx, my) && isBound(e)) dragElement = e;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && dragElement >= 0 && confirm < 0 && fade < 0) {
            dragX = mouseX;
            dragY = mouseY;
            if (!dragging && Math.hypot(mouseX - pressX, mouseY - pressY) > 4.0) dragging = true;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (holding) holding = false;
            if (dragging && dragElement >= 0 && confirm < 0 && fade < 0) {
                selected = pressSelected;                       // a drag is not a pick: whatever the press picked or dropped is taken back
                double mx = panelX(mouseX), my = panelY(mouseY);
                for (int r = 0; r < Ability.COUNT; r++) {
                    for (int s = 0; s < SpearSigils.PER_ABILITY; s++) {
                        if (inside(mx, my, slotX(s), slotY(r), SLOT_SIZE, SLOT_SIZE)) {
                            if (isUnlocked(r)) assignTo(dragElement, r, s);
                            else refuse("locked");
                            dragging = false;
                            dragElement = -1;
                            return true;
                        }
                    }
                }
            }
            dragging = false;
            dragElement = -1;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private boolean socketHit(int e, double mx, double my) {
        int cx = socketCx(e), cy = socketCy(e);
        return inside(mx, my, cx - SOCKET_SIZE / 2, cy - SOCKET_SIZE / 2, SOCKET_SIZE, SOCKET_SIZE);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (fade >= 0) return true;
        if (confirm >= 0) {
            if (key == InputConstants.KEY_ESCAPE) {
                cancelConfirm();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE || key == InputConstants.KEY_NUMPADENTER) {
                // a fresh press only: a key still down (and repeating) from opening the panel never binds a sigil on its own
                if (keyArmed) holding = true;
                return true;
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && selected >= 0) {
            selected = -1;
            return true;
        }
        if ((key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) && selected >= 0) {
            takeOff(selected);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        if (confirm >= 0) keyArmed = true;
        if (confirm >= 0 && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_SPACE || key == InputConstants.KEY_NUMPADENTER)) {
            holding = false;
            return true;
        }
        return super.keyReleased(key, scan, modifiers);
    }

    private void cancelConfirm() {
        confirm = -1;
        hold = 0;
        holding = false;
    }

    // ---- the motes ---------------------------------------------------------------------------------------------------------

    private void tickMotes() {
        for (int i = 0; i < motes.size(); i++) {
            Mote m = motes.get(i);
            m.x += m.vx;
            m.y += m.vy;
            m.vy -= 0.004;
            if (++m.age >= m.life) motes.remove(i--);
        }
        if (!WakingConfig.sigilScreenMotes() || socketed == 0 || motes.size() > 36 || age % 3 != 0) return;
        net.minecraft.util.RandomSource r = Minecraft.getInstance().level == null ? net.minecraft.util.RandomSource.create() : Minecraft.getInstance().level.random;
        for (int tries = 0; tries < 6; tries++) {
            int e = r.nextInt(Element.COUNT);
            if (!isBound(e)) continue;
            double a = Math.toRadians(30 + 60 * e);
            Mote m = new Mote();
            m.x = CENTRE_X + SOCKET_RADIUS * Math.cos(a) + (r.nextDouble() - 0.5) * 12.0;
            m.y = CENTRE_Y + SOCKET_RADIUS * Math.sin(a) + (r.nextDouble() - 0.5) * 12.0;
            m.vx = (CENTRE_X - m.x) * 0.012 + (r.nextDouble() - 0.5) * 0.2;
            m.vy = (CENTRE_Y - m.y) * 0.012 - 0.15 - r.nextDouble() * 0.2;
            m.life = 26 + r.nextInt(20);
            m.element = e;
            m.frame = r.nextInt(2);
            motes.add(m);
            return;
        }
    }

    // ---- drawing ---------------------------------------------------------------------------------------------------------

    private float alpha() {
        return fade < 0 ? 1.0F : 1.0F - Mth.clamp(fade / (float) FADE_TICKS, 0.0F, 1.0F);
    }

    private static int argb(float alpha, int rgb) {
        return (Math.max(4, Mth.clamp(Math.round(alpha * 255.0F), 0, 255)) << 24) | (rgb & 0xFFFFFF);
    }

    private void tint(GuiGraphics g, int rgb, float a) {
        g.setColor(((rgb >> 16) & 0xFF) / 255.0F, ((rgb >> 8) & 0xFF) / 255.0F, (rgb & 0xFF) / 255.0F, a * alpha());
    }

    private void countCarried() {
        LocalPlayer player = Minecraft.getInstance().player;
        for (int e = 0; e < SOCKETS; e++) carried[e] = 0;
        if (player == null) return;
        Inventory inv = player.getInventory();
        for (int e = 0; e < SOCKETS; e++) {
            Item sigil = e == RELIC_VOID ? WakingItems.VOID_SIGIL.get() : e == RELIC_HEART ? WakingItems.HEART_OF_THE_END.get() : Element.byIndex(e).sigilItem();
            if (sigil == null) continue;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (stack.is(sigil)) carried[e] += stack.getCount();
            }
        }
    }

    private void panel(GuiGraphics g) {
        g.pose().pushPose();
        g.pose().translate(ox, oy, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
    }

    private void endPanel(GuiGraphics g) {
        g.pose().popPose();
    }

    /** No vanilla blur and no menu background: only the void vignette, then the panel itself. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        countCarried();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        float a = alpha();
        g.setColor(1.0F, 1.0F, 1.0F, 0.45F * a * Math.min(1.0F, (age + partialTick) / 6.0F));
        g.blit(VIGNETTE, 0, 0, width, height, 0.0F, 0.0F, 256, 256, 256, 256);
        g.setColor(1.0F, 1.0F, 1.0F, a);
        panel(g);
        g.blit(FRAME, 0, 0, 0, 0, W, H, W, H);
        drawStage(g, partialTick);
        drawThreads(g, partialTick);
        drawRows(g);
        drawStatus(g);
        drawMotes(g, partialTick);
        endPanel(g);
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void drawStage(GuiGraphics g, float partialTick) {
        // the plinth turns slowly; the spear stands over it at 4x
        g.pose().pushPose();
        g.pose().translate((float) CENTRE_X, (float) CENTRE_Y, 0.0F);
        g.pose().mulPose(Axis.ZP.rotationDegrees((age + partialTick) * 0.5F));
        g.setColor(1.0F, 1.0F, 1.0F, alpha());
        g.blit(PLINTH, -32, -32, 0, 0, 64, 64, 64, 64);
        g.pose().popPose();
        LocalPlayer player = Minecraft.getInstance().player;
        ItemStack stack = player == null ? ItemStack.EMPTY : player.getMainHandItem();
        if (!stack.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate((float) CENTRE_X - 32.0F, (float) CENTRE_Y - 38.0F + 2.0F * Mth.sin((age + partialTick) * 0.07F), 100.0F);
            g.pose().scale(4.0F, 4.0F, 1.0F);
            g.renderItem(stack, 0, 0);
            g.pose().popPose();
        }
    }

    /** A spark thread from each bound element's socket to the slot it sits in. */
    private void drawThreads(GuiGraphics g, float partialTick) {
        SpearSigils s = shown();
        if (confirm >= 0) return;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        Matrix4f m = g.pose().last().pose();
        for (int e = 0; e < Element.COUNT; e++) {
            int row = s.abilityOf(e);
            if (!isBound(e) || row < 0) continue;
            int slot = slotOf(row, e);
            double a = Math.toRadians(30 + 60 * e);
            double x0 = CENTRE_X + SOCKET_RADIUS * Math.cos(a) + 8.0 * Math.cos(a), y0 = CENTRE_Y + SOCKET_RADIUS * Math.sin(a);
            double x1 = slotX(slot) + SLOT_SIZE / 2.0, y1 = slotY(row) + SLOT_SIZE / 2.0;
            thread(m, x0, y0, x1, y1, ElementFx.colour(e), 0.75F * alpha(), (age + partialTick) * 0.4F);
        }
        RenderSystem.defaultBlendFunc();
    }

    private int slotOf(int row, int element) {
        int mask = shown().maskOn(row);
        int seen = 0;
        for (int e = 0; e < Element.COUNT; e++) {
            if ((mask & (1 << e)) == 0) continue;
            if (e == element) return Math.min(seen, SpearSigils.PER_ABILITY - 1);
            seen++;
        }
        return 0;
    }

    /** The thread texture (4x16, tiling in V, grey) along a curve, tinted and added. */
    private static void thread(Matrix4f m, double x0, double y0, double x1, double y1, int rgb, float alpha, float scroll) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, THREAD);
        int n = 18;
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        double mx = (x0 + x1) / 2.0, my = Math.min(y0, y1) - 18.0;
        double px = 0.0, py = 0.0, dist = 0.0;
        int color = argb(alpha, rgb);
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n, u = 1.0 - t;
            double x = u * u * x0 + 2 * u * t * mx + t * t * x1, y = u * u * y0 + 2 * u * t * my + t * t * y1;
            if (i > 0) {
                double dx = x - px, dy = y - py, len = Math.hypot(dx, dy);
                if (len > 1.0E-4) {
                    double nx = -dy / len * 2.0, ny = dx / len * 2.0;
                    float v0 = (float) (dist / 16.0) - scroll / 16.0F, v1 = (float) ((dist + len) / 16.0) - scroll / 16.0F;
                    b.addVertex(m, (float) (px + nx), (float) (py + ny), 0.0F).setUv(0.0F, v0).setColor(color);
                    b.addVertex(m, (float) (px - nx), (float) (py - ny), 0.0F).setUv(1.0F, v0).setColor(color);
                    b.addVertex(m, (float) (x - nx), (float) (y - ny), 0.0F).setUv(1.0F, v1).setColor(color);
                    b.addVertex(m, (float) (x + nx), (float) (y + ny), 0.0F).setUv(0.0F, v1).setColor(color);
                    dist += len;
                }
            }
            px = x;
            py = y;
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private void drawRows(GuiGraphics g) {
        SpearSigils s = shown();
        for (int r = 0; r < Ability.COUNT; r++) {
            Ability ability = Ability.byIndex(r);
            boolean open = isUnlocked(r);
            int x = ROW_X, y = ROW_Y + r * ROW_STEP;
            AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(ICONS[r]);
            tex.setFilter(true, false);
            if (open) g.setColor(1.0F, 1.0F, 1.0F, alpha());
            else g.setColor(0.55F, 0.55F, 0.6F, 0.5F * alpha());
            g.blit(ICONS[r], x + 3, y + 2, 24, 24, 0.0F, 0.0F, 32, 32, 32, 32);
            tex.setFilter(false, false);
            if (!open) {
                g.setColor(1.0F, 1.0F, 1.0F, alpha());
                g.blit(LOCK, x + 11, y + 10, 8, 8, 0.0F, 0.0F, 16, 16, 16, 16);
            }
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            g.drawString(font, Component.translatable(ability.nameKey()), x + 34, y + 5, argb(alpha(), open ? ability.accent() : LOCKED_TEXT), false);
            Component sub;
            if (!open) {
                sub = Component.translatable("title.wakingworld.titan_spear.awaken", SpearRules.roman(ability.awakening()));
            } else {
                MutableComponent names = Component.empty();
                int mask = s.maskOn(r);
                for (int e = 0; e < Element.COUNT; e++) {
                    if ((mask & (1 << e)) == 0) continue;
                    if (!names.getSiblings().isEmpty()) names.append(", ");
                    names.append(Component.translatable(SigilText.name(e)));
                }
                sub = names;
            }
            g.pose().pushPose();
            g.pose().translate(x + 34, y + 17, 0.0F);
            g.pose().scale(0.75F, 0.75F, 1.0F);
            g.drawString(font, sub, 0, 0, argb(alpha(), open ? DIM : LOCKED_TEXT), false);
            g.pose().popPose();
        }
    }

    private Component status() {
        if (refusal != null) return refusal;
        if (confirm >= 0) return Component.translatable("gui.wakingworld.titan_spear.sigil.confirm.hold");
        if (calmLeft > 0 && (selected >= 0 || socketed != 0)) return Component.translatable("gui.wakingworld.titan_spear.sigil.hint.calm", (calmLeft + 19) / 20);
        if (notice != null) return notice;
        if (socketed == 0) return Component.translatable("gui.wakingworld.titan_spear.sigil.hint.none");
        return Component.translatable("gui.wakingworld.titan_spear.sigil.hint.bound", Integer.bitCount(socketed));
    }

    private void drawStatus(GuiGraphics g) {
        Component line = status();
        int color = refusal != null ? GREY : TEXT;
        g.drawWordWrap(font, line, STATUS_X + 8, STATUS_Y + 6, STATUS_W - 16, argb(alpha(), color));
    }

    private void drawMotes(GuiGraphics g, float partialTick) {
        if (motes.isEmpty()) return;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        for (Mote m : motes) {
            float life = 1.0F - (m.age + partialTick) / m.life;
            tint(g, ElementFx.colour(m.element), Mth.clamp(life * 1.5F, 0.0F, 1.0F) * 0.8F);
            g.blit(MOTES, (int) Math.round(m.x + m.vx * partialTick) - 4, (int) Math.round(m.y + m.vy * partialTick) - 4, 8, 8, m.frame * 16, m.element * 16, 16, 16, 64, 96);
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        double mx = panelX(mouseX), my = panelY(mouseY);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // the carried glyph under the pointer while an element is dragged
        if (dragging && dragElement >= 0) {
            g.setColor(1.0F, 1.0F, 1.0F, 0.9F);
            float[] u = ElementFx.glyphU(dragElement);
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 300.0F);
            g.blit(ElementFx.GLYPHS_16, (int) dragX - 8, (int) dragY - 8, Math.round(u[0] * 96.0F), 0, 16, 16, 96, 16);
            g.pose().popPose();
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        if (confirm >= 0) drawConfirm(g, partialTick);
        else if (fade < 0) drawTooltip(g, mx, my, mouseX, mouseY);
    }

    private void drawConfirm(GuiGraphics g, float partialTick) {
        float a = alpha();
        panel(g);
        g.pose().translate(0.0F, 0.0F, 250.0F);
        g.fill(0, 0, W, H, argb(0.55F * a, 0x05030A));
        int x = (W - CONFIRM_W) / 2, y = (H - CONFIRM_H) / 2;
        g.setColor(1.0F, 1.0F, 1.0F, a);
        g.blit(CONFIRM, x, y, 0, 0, CONFIRM_W, CONFIRM_H, CONFIRM_W, CONFIRM_H);
        List<FormattedCharSequence> lines;
        if (isRelic(confirm)) {
            // a relic: its name, then what binding it gives (the same panel, the same hold)
            lines = new ArrayList<>();
            lines.add(relicName(confirm).getVisualOrderText());
            lines.addAll(font.split(relicHint(confirm), CONFIRM_TEXT_W));
        } else {
            Component ask = Component.translatable("gui.wakingworld.titan_spear.sigil.confirm", Component.translatable(SigilText.sigilItem(confirm)));
            lines = font.split(ask, CONFIRM_TEXT_W);
        }
        int n = Math.min(CONFIRM_LINES + 1, lines.size()), step = n > CONFIRM_LINES ? 8 : 10, top = n > CONFIRM_LINES ? 5 : 8;
        for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), x + CONFIRM_TEXT_X, y + top + i * step, argb(a, TEXT), false);
        Component label = Component.translatable("gui.wakingworld.titan_spear.sigil.confirm.begin");
        g.drawString(font, label, x + (CONFIRM_W - font.width(label)) / 2, y + 39, argb(a, holding ? 0xFFFFFF : DIM), false);
        // the hold bar: the track dim, the filled part bright
        g.setColor(0.35F, 0.35F, 0.4F, a);
        g.blit(HOLD_BAR, x + BAR_X, y + BAR_Y, 0, 0, BAR_W, BAR_H, BAR_W, BAR_H);
        float progress = Mth.clamp((hold + (holding ? partialTick : 0.0F)) / HOLD_TICKS, 0.0F, 1.0F);
        int filled = Math.round(BAR_W * progress);
        if (filled > 0) {
            g.setColor(1.0F, 1.0F, 1.0F, a);
            g.blit(HOLD_BAR, x + BAR_X, y + BAR_Y, 0, 0, filled, BAR_H, BAR_W, BAR_H);
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        endPanel(g);
    }

    private void drawTooltip(GuiGraphics g, double mx, double my, int mouseX, int mouseY) {
        List<Component> lines = null;
        for (int e = 0; e < SOCKETS && lines == null; e++) {
            if (socketHit(e, mx, my)) lines = socketTooltip(e);
        }
        for (int r = 0; r < Ability.COUNT && lines == null; r++) {
            for (int s = 0; s < SpearSigils.PER_ABILITY && lines == null; s++) {
                if (inside(mx, my, slotX(s), slotY(r), SLOT_SIZE, SLOT_SIZE)) lines = slotTooltip(r, s);
            }
        }
        if (lines != null) {
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 400.0F);
            g.renderTooltip(font, lines, Optional.empty(), mouseX, mouseY);
            g.pose().popPose();
        }
    }

    private List<Component> socketTooltip(int e) {
        List<Component> lines = new ArrayList<>();
        if (isRelic(e)) {
            lines.add(relicName(e));
            lines.add(relicHint(e).copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            lines.add(socketNarration(e).copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            return lines;
        }
        lines.add(Component.translatable(SigilText.name(e)));
        lines.add(Component.translatable(SigilText.rule(e)).withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(socketNarration(e).copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        return lines;
    }

    private Component socketNarration(int e) {
        if (isRelic(e)) {
            Component name = relicName(e);
            if (relicBound(e)) return Component.translatable("gui.wakingworld.titan_spear.sigil.socket.bound", name);
            if (carried[e] > 0) return Component.translatable("gui.wakingworld.titan_spear.sigil.socket.carried", name, name);
            return Component.translatable("chat.wakingworld.sigil.no_relic", name);
        }
        Component name = Component.translatable(SigilText.name(e));
        if (isBound(e)) return Component.translatable("gui.wakingworld.titan_spear.sigil.socket.bound", name);
        if (carried[e] > 0) return Component.translatable("gui.wakingworld.titan_spear.sigil.socket.carried", name, Component.translatable(SigilText.sigilItem(e)));
        return Component.translatable("gui.wakingworld.titan_spear.sigil.socket.empty", name);
    }

    private List<Component> slotTooltip(int row, int slot) {
        List<Component> lines = new ArrayList<>();
        Ability ability = Ability.byIndex(row);
        lines.add(Component.translatable(ability.nameKey()));
        if (!isUnlocked(row)) {
            lines.add(Component.translatable("title.wakingworld.titan_spear.awaken", SpearRules.roman(ability.awakening())).withStyle(net.minecraft.ChatFormatting.GRAY));
            return lines;
        }
        int e = elementInSlot(row, slot);
        if (e >= 0) {
            lines.add(Component.translatable(SigilText.name(e)).withStyle(net.minecraft.ChatFormatting.WHITE));
            lines.add(Component.translatable(SigilText.fx(e, row)).withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        return lines;
    }

    // ---- the widgets ----------------------------------------------------------------------------------------------------------

    private void drawSocket(GuiGraphics g, int e, boolean focused, float partialTick) {
        double a = Math.toRadians(30 + 60 * e);
        int cx = (int) Math.round(CENTRE_X + SOCKET_RADIUS * Math.cos(a)), cy = (int) Math.round(CENTRE_Y + SOCKET_RADIUS * Math.sin(a));
        int x = cx - SOCKET_SIZE / 2, y = cy - SOCKET_SIZE / 2;
        boolean bound = isBound(e), has = carried[e] > 0;
        int colour = ElementFx.colour(e);
        float pulse = 0.5F + 0.5F * Mth.sin((age + partialTick) * 0.18F + e);
        float al = alpha();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1.0F, 1.0F, 1.0F, al);
        g.blit(SOCKET, x, y, 0, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
        float glyphAlpha = 0.22F;
        if (bound) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            tint(g, colour, selected == e ? 0.75F + 0.25F * pulse : 0.8F);
            g.blit(SOCKET, x, y, SOCKET_SIZE * 2, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
            glyphAlpha = 1.0F;
        } else if (has) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            tint(g, colour, 0.35F + 0.5F * pulse);
            g.blit(SOCKET, x, y, SOCKET_SIZE, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
            glyphAlpha = 0.5F + 0.2F * pulse;
        }
        g.setColor(1.0F, 1.0F, 1.0F, glyphAlpha * al);
        float[] u = ElementFx.glyphU(e);
        g.blit(ElementFx.GLYPHS_16, x + 4, y + 4, Math.round(u[0] * 96.0F), 0, 16, 16, 96, 16);
        if (!bound && carried[e] > 1) {
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            g.drawString(font, "x" + carried[e], x + SOCKET_SIZE - 2 - font.width("x" + carried[e]), y + SOCKET_SIZE - 9, argb(al, TEXT), true);
        }
        if (focused || selected == e || confirm == e) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            g.setColor(1.0F, 1.0F, 1.0F, al * (selected == e ? 0.7F + 0.3F * pulse : 0.85F));
            g.blit(SOCKET, x, y, SOCKET_SIZE * 3, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * A relic's socket: the sockets' own frames (empty, carried pulsing, bound lit, focused) tinted in the relic's colour, and its glyph from
     * {@code relic_glyphs} (the empty, carried or filled cell) in the middle.
     */
    private void drawRelic(GuiGraphics g, int k, boolean focused, float partialTick) {
        int x = socketCx(k) - SOCKET_SIZE / 2, y = socketCy(k) - SOCKET_SIZE / 2;
        boolean bound = relicBound(k), has = carried[k] > 0;
        int colour = ElementFx.colour(k);
        float pulse = 0.5F + 0.5F * Mth.sin((age + partialTick) * 0.18F + k);
        float al = alpha();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1.0F, 1.0F, 1.0F, al);
        g.blit(SOCKET, x, y, 0, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
        int column = 0;
        if (bound) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            tint(g, colour, 0.8F);
            g.blit(SOCKET, x, y, SOCKET_SIZE * 2, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
            column = 1;
        } else if (has) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            tint(g, colour, 0.35F + 0.5F * pulse);
            g.blit(SOCKET, x, y, SOCKET_SIZE, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
            column = 2;
        }
        g.setColor(1.0F, 1.0F, 1.0F, (has && !bound ? 0.75F + 0.25F * pulse : 1.0F) * al);
        int row = k == RELIC_VOID ? 0 : 1;
        g.blit(RELIC_GLYPHS, x + (SOCKET_SIZE - RELIC_CELL_W) / 2, y + (SOCKET_SIZE - RELIC_CELL_H) / 2, column * RELIC_CELL_W, row * RELIC_CELL_H,
                RELIC_CELL_W, RELIC_CELL_H, RELIC_CELL_W * 3, RELIC_CELL_H * 2);
        if (!bound && carried[k] > 1) {
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            g.drawString(font, "x" + carried[k], x + SOCKET_SIZE - 2 - font.width("x" + carried[k]), y + SOCKET_SIZE - 9, argb(al, TEXT), true);
        }
        if (focused || confirm == k) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            g.setColor(1.0F, 1.0F, 1.0F, al * 0.85F);
            g.blit(SOCKET, x, y, SOCKET_SIZE * 3, 0, SOCKET_SIZE, SOCKET_SIZE, 96, 24);
            RenderSystem.defaultBlendFunc();
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void drawSlot(GuiGraphics g, int row, int slot, boolean focused, boolean hovered) {
        int x = slotX(slot), y = slotY(row);
        boolean open = isUnlocked(row);
        int e = open ? elementInSlot(row, slot) : -1;
        float al = alpha();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1.0F, 1.0F, 1.0F, al);
        int cell = !open ? 3 : (focused || hovered || (selected >= 0 && e < 0)) ? 1 : 0;
        g.blit(SLOT, x, y, cell * SLOT_SIZE, 0, SLOT_SIZE, SLOT_SIZE, 72, 18);
        if (e >= 0) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            tint(g, ElementFx.colour(e), 0.8F);
            g.blit(SLOT, x, y, 2 * SLOT_SIZE, 0, SLOT_SIZE, SLOT_SIZE, 72, 18);
            RenderSystem.defaultBlendFunc();
            g.setColor(1.0F, 1.0F, 1.0F, al);
            float[] u = ElementFx.glyphU(e);
            g.blit(ElementFx.GLYPHS_16, x + 1, y + 1, Math.round(u[0] * 96.0F), 0, 16, 16, 96, 16);
        }
        g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** A socket: draws itself in panel space, is activated by click, Enter or Space, and narrates its state. */
    private final class SocketWidget extends AbstractWidget {
        private final int element;

        SocketWidget(int element, int x, int y, int size) {
            super(x, y, size, size, isRelic(element) ? relicName(element) : Component.translatable(SigilText.name(element)));
            this.element = element;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            panel(g);
            if (isRelic(element)) drawRelic(g, element, isFocused() || isHovered(), partialTick);
            else drawSocket(g, element, isFocused() || isHovered(), partialTick);
            endPanel(g);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            clickSocket(element);
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            if ((key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) && isFocused()) {
                takeOff(element);
                return true;
            }
            // AbstractWidget acts on no key of its own (only AbstractButton does): Enter or Space acts like a click
            if (CommonInputs.selected(key) && isFocused()) {
                clickSocket(element);
                if (confirm >= 0) keyArmed = false;            // the key that opened the bind panel does not also start the hold
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            out.add(NarratedElementType.TITLE, socketNarration(element));
            out.add(NarratedElementType.USAGE, isRelic(element) ? relicHint(element) : Component.translatable(SigilText.rule(element)));
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager manager) {
            // the screen's own sounds: a refusal plays the locked sound, a pick none
        }
    }

    /** One of a power's two element slots. */
    private final class SlotWidget extends AbstractWidget {
        private final int row, slot;

        SlotWidget(int row, int slot, int x, int y, int size) {
            super(x, y, size, size, Component.translatable(Ability.byIndex(row).nameKey()));
            this.row = row;
            this.slot = slot;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            panel(g);
            drawSlot(g, row, slot, isFocused(), isHovered());
            endPanel(g);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            clickSlot(row, slot);
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            if ((key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) && isFocused()) {
                takeOff(elementInSlot(row, slot));
                return true;
            }
            if (CommonInputs.selected(key) && isFocused()) {
                clickSlot(row, slot);
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            Component name = Component.translatable(Ability.byIndex(row).nameKey());
            if (!isUnlocked(row)) {
                out.add(NarratedElementType.TITLE, Component.translatable("gui.wakingworld.titan_spear.sigil.slot.locked", name,
                        Component.translatable("title.wakingworld.titan_spear.awaken", SpearRules.roman(Ability.byIndex(row).awakening()))));
                return;
            }
            int e = elementInSlot(row, slot);
            if (e < 0) {
                out.add(NarratedElementType.TITLE, Component.translatable("gui.wakingworld.titan_spear.sigil.slot.empty", name, slot + 1));
            } else {
                out.add(NarratedElementType.TITLE, Component.translatable("gui.wakingworld.titan_spear.sigil.slot.filled", name, slot + 1, Component.translatable(SigilText.name(e))));
                out.add(NarratedElementType.USAGE, Component.translatable(SigilText.fx(e, row)));
            }
        }

        @Override
        public void playDownSound(net.minecraft.client.sounds.SoundManager manager) {
        }
    }

    @Override
    protected void updateNarrationState(NarrationElementOutput out) {
        super.updateNarrationState(out);
        out.add(NarratedElementType.HINT, status());
    }
}
