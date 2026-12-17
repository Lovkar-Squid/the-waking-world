package me.lovkar.wakingworld.client.spear;

import com.mojang.blaze3d.platform.InputConstants;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.WheelMath;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.player.Input;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.extensions.IKeyMappingExtension;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The wheel's key, its tap-or-hold rule, the sneak-scroll and the one way a pick reaches the server (plan 2 section 3).
 *
 * <p>The key is the grave accent (left of the 1 - GLFW keys are positional, so the same key on a Slovenian layout) and is
 * rebindable; its conflict context is active only with a working spear in the main hand, and still reports a clash with every
 * in-game key, so Controls shows a real one. A <b>tap</b> (fewer than {@link WheelMath#HOLD_TICKS} ticks) selects the next unlocked
 * ability; a <b>hold</b> opens {@link SpearWheelScreen}. There is also a "Next spear ability" key, unbound by default. Sneak and
 * the mouse wheel cycle too, unless {@code spearSneakScroll} is off.</p>
 *
 * <p>A pick goes out as one {@code SetSpearAbility}. The server takes one change per {@code TitanSpears.SET_GAP} ticks and drops
 * a faster one without a word, so this keeps the wanted ability as <i>pending</i> (what the wheel, the hotbar and the next tap
 * show), sends it at once or as soon as the gap allows, resends it if the stack still says otherwise, and lets go of it when the
 * server's component agrees.</p>
 */
public final class SpearKeys {
    private SpearKeys() {
    }

    public static final String CATEGORY = "key.categories.wakingworld";
    /** Open the wheel (hold) or cycle (tap). Grave accent, GLFW key 96. */
    public static final KeyMapping WHEEL = new KeyMapping("key.wakingworld.spear_wheel", InputConstants.Type.KEYSYM, InputConstants.KEY_GRAVE, CATEGORY);
    /** The next unlocked ability. Unbound until the player binds it. */
    public static final KeyMapping NEXT = new KeyMapping("key.wakingworld.spear_next", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

    /** Active only in the world with a working spear in the main hand; clashes with itself and with every in-game key. */
    private static final IKeyConflictContext SPEAR_IN_HAND = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.screen == null && mc.player != null && working(mc.player.getMainHandItem());
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME;
        }
    };

    /** Client ticks counted here (the game clock is the server's; this one only measures gaps between our own sends). */
    private static int clientTicks;
    /** Ticks the wheel key has been down towards a hold. */
    private static int held;
    /** The press already opened the wheel: the next tap waits for the key to come up. */
    private static boolean swallow;

    /** The ability asked for and not yet in the stack's component, with the tick it was asked at, the last send and the sends so far. */
    private static Ability pending;
    private static int pendingSince, lastSent = -1000, sends;

    /** Ticks between two {@code SetSpearAbility}: the server's gap (4) with room for a slow tick. */
    private static final int SEND_GAP = 6;
    /** Ticks after which a pick the server still has not confirmed is sent again, and how many times. */
    private static final int RESEND_AFTER = 10, MAX_SENDS = 3;
    /** Ticks after which an unconfirmed pick is dropped and the stack's own component shows again. */
    private static final int PENDING_LIFE = 60;

    public static void register(IEventBus modBus) {
        modBus.addListener(SpearKeys::registerKeys);
        NeoForge.EVENT_BUS.addListener(SpearKeys::onClientTick);
        NeoForge.EVENT_BUS.addListener(SpearKeys::onScroll);
        NeoForge.EVENT_BUS.addListener(SpearKeys::onMovementInput);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        // the context is NeoForge's addition to KeyMapping, which the compile classpath's vanilla class does not have: it is there at run time
        ((IKeyMappingExtension) (Object) WHEEL).setKeyConflictContext(SPEAR_IN_HAND);
        ((IKeyMappingExtension) (Object) NEXT).setKeyConflictContext(SPEAR_IN_HAND);
        event.register(WHEEL);
        event.register(NEXT);
    }

    // ---- what the player holds --------------------------------------------------------------------------------

    /** A working spear: ours, and not hollow (the client reads only the synced state). */
    static boolean working(ItemStack stack) {
        return stack.getItem() instanceof TitanSpearItem && !TitanSpearItem.hollow(stack);
    }

    /** The ability the wheel, the hotbar and a tap take as current: the one just asked for, else the stack's component. */
    public static Ability displayed(ItemStack stack) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean inHand = player != null && stack == player.getMainHandItem();
        return pending != null && inHand && stack.getItem() instanceof TitanSpearItem ? pending : TitanSpearItem.selected(stack);
    }

    /** Ticks left of an ability's cooldown on this stack, by the client's game clock (all dimensions share the overworld's time). */
    public static long cooldownLeft(ItemStack stack, Ability ability) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0L;
        return stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).remaining(ability, mc.level.getGameTime());
    }

    /** The whole cooldown of an ability, in ticks, as far as this client knows the server's setting. */
    public static long cooldownTotal(ItemStack stack, Ability ability) {
        return Math.max(ability.cooldownTicks(), cooldownLeft(stack, ability));
    }

    // ---- the tick ---------------------------------------------------------------------------------------------

    private static void onClientTick(ClientTickEvent.Post event) {
        clientTicks++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean clicked = false, nextClicked = false;
        while (WHEEL.consumeClick()) clicked = true;
        while (NEXT.consumeClick()) nextClicked = true;
        if (player == null || mc.level == null) {
            held = 0;
            swallow = false;
            pending = null;
            return;
        }
        ItemStack stack = player.getMainHandItem();
        boolean spear = working(stack);
        followPending(stack, spear);
        boolean down = WHEEL.isDown();
        if (mc.screen != null) {
            // the wheel (or another screen) has the keyboard; a press that began there never counts as a tap
            held = 0;
            return;
        }
        if (!spear) {
            held = 0;
            if (!down) swallow = false;
            return;
        }
        if (nextClicked) cycle(player, stack, 1);
        if (down && !swallow) {
            held++;
            if (!WheelMath.isTap(held)) {
                held = 0;
                swallow = true;
                openWheel(player, stack);
            }
        } else if (!down) {
            boolean tap = !swallow && (held > 0 || clicked);
            held = 0;
            swallow = false;
            if (tap) cycle(player, stack, 1);
        }
    }

    /** Sneak and scroll cycles the power, in place of the hotbar; only with a working spear, no screen open and the option on. */
    private static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (!WakingConfig.spearSneakScroll()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null || !player.isShiftKeyDown()) return;
        ItemStack stack = player.getMainHandItem();
        if (!working(stack)) return;
        double delta = event.getScrollDeltaY();
        if (delta == 0.0) return;
        event.setCanceled(true);
        cycle(player, stack, delta > 0 ? -1 : 1);
    }

    /** Opens the wheel, unless the spear is another's or the player is winding up (releasing right-click would throw it early). */
    private static void openWheel(LocalPlayer player, ItemStack stack) {
        if (foreign(player, stack)) {
            say(Component.translatable("chat.wakingworld.titan_spear.foreign"));
            return;
        }
        if (player.isUsingItem()) {
            say(Component.translatable("chat.wakingworld.titan_spear.busy"));
            return;
        }
        Minecraft.getInstance().setScreen(new SpearWheelScreen());
    }

    private static boolean foreign(LocalPlayer player, ItemStack stack) {
        SpearPower power = TitanSpearItem.mirror(stack);
        return power.holder().isPresent() && !power.holder().get().equals(player.getUUID());
    }

    // ---- picking ----------------------------------------------------------------------------------------------

    /** What came of a pick. */
    public enum Pick {
        /** Asked for; the name is on the action bar. */
        PICKED,
        /** It is the current one already. */
        SAME,
        /** Not awakened in this spear yet: nothing was sent. */
        LOCKED,
        /** The spear is another's, or busy: a line says why, nothing was sent. */
        REFUSED
    }

    /** Moves to the next ({@code direction} above 0) or the previous unlocked ability. */
    static void cycle(LocalPlayer player, ItemStack stack, int direction) {
        if (foreign(player, stack)) {
            say(Component.translatable("chat.wakingworld.titan_spear.foreign"));
            return;
        }
        Ability current = displayed(stack);
        Ability next = WheelMath.cycle(TitanSpearItem.mirror(stack).unlocked(), current, direction);
        if (next != current) pick(player, stack, next);
    }

    /**
     * Selects {@code ability} on the spear in hand: the client-side check of what the server will say (another's spear, locked,
     * busy), so the player sees one line and hears the right sound and nothing is sent that is bound to be refused. The server
     * still decides from its ledger.
     */
    static Pick pick(LocalPlayer player, ItemStack stack, Ability ability) {
        if (foreign(player, stack)) {
            say(Component.translatable("chat.wakingworld.titan_spear.foreign"));
            return Pick.REFUSED;
        }
        if (ability == displayed(stack)) return Pick.SAME;
        if (!TitanSpearItem.mirror(stack).has(ability)) {
            say(Component.translatable("chat.wakingworld.titan_spear.locked"));
            play(WakingSounds.SPEAR_WHEEL_LOCKED.get(), 1.0F);
            return Pick.LOCKED;
        }
        long now = Minecraft.getInstance().level == null ? 0L : Minecraft.getInstance().level.getGameTime();
        if (player.isUsingItem() || stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).lockLeft(now) > 0) {
            say(Component.translatable("chat.wakingworld.titan_spear.busy"));
            play(WakingSounds.SPEAR_WHEEL_LOCKED.get(), 1.0F);
            return Pick.REFUSED;
        }
        pending = ability;
        pendingSince = clientTicks;
        sends = 0;
        say(Component.translatable(ability.nameKey()).withStyle(s -> s.withColor(ability.accent())));
        play(WakingSounds.SPEAR_WHEEL_SELECT.get(), 1.0F);
        if (clientTicks - lastSent >= SEND_GAP) send(ability);
        return Pick.PICKED;
    }

    private static void send(Ability ability) {
        WakingNet.setSpearAbility(ability.index());
        lastSent = clientTicks;
        sends++;
    }

    /** Lets go of the pending pick once the stack agrees, sends it as soon as the server's gap allows, resends one that did not arrive. */
    private static void followPending(ItemStack stack, boolean spear) {
        if (pending == null) return;
        if (!spear || TitanSpearItem.selected(stack) == pending || clientTicks - pendingSince > PENDING_LIFE) {
            pending = null;
            return;
        }
        if (clientTicks - lastSent >= SEND_GAP && (sends == 0 || (sends < MAX_SENDS && clientTicks - lastSent >= RESEND_AFTER))) send(pending);
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    static void say(Component line) {
        Minecraft.getInstance().gui.setOverlayMessage(line, false);
    }

    static void play(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    /**
     * WASD, jump and sneak while the wheel is open. NeoForge's {@code KeyMapping.isDown()} also asks the key's conflict context,
     * and the in-game context is inactive while any screen is open, so {@link KeyMapping#setAll()} alone leaves the player
     * standing still: the movement input is filled here from the keyboard as it is, after vanilla's own (empty) read.
     */
    private static void onMovementInput(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof SpearWheelScreen) || event.getEntity() != mc.player || mc.player == null) return;
        Input in = event.getInput();
        in.up = physicallyDown(mc.options.keyUp);
        in.down = physicallyDown(mc.options.keyDown);
        in.left = physicallyDown(mc.options.keyLeft);
        in.right = physicallyDown(mc.options.keyRight);
        in.jumping = physicallyDown(mc.options.keyJump);
        in.shiftKeyDown = physicallyDown(mc.options.keyShift);
        float forward = in.up == in.down ? 0.0F : in.up ? 1.0F : -1.0F;
        float left = in.left == in.right ? 0.0F : in.left ? 1.0F : -1.0F;
        if (mc.player.isMovingSlowly()) {
            float slow = Mth.clamp((float) mc.player.getAttributeValue(Attributes.SNEAKING_SPEED), 0.0F, 1.0F);
            forward *= slow;
            left *= slow;
        }
        in.forwardImpulse = forward;
        in.leftImpulse = left;
    }

    /** Whether a key mapping's key is physically down now, whatever screen is open (keyboard and the three common mouse buttons). */
    static boolean physicallyDown(KeyMapping mapping) {
        InputConstants.Key bound = ((IKeyMappingExtension) (Object) mapping).getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (bound.getType()) {
            case KEYSYM -> bound.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(window, bound.getValue());
            case MOUSE -> switch (bound.getValue()) {
                case 0 -> Minecraft.getInstance().mouseHandler.isLeftPressed();
                case 1 -> Minecraft.getInstance().mouseHandler.isRightPressed();
                case 2 -> Minecraft.getInstance().mouseHandler.isMiddlePressed();
                default -> false;
            };
            default -> false;
        };
    }

    /** Whether the wheel key is physically down now (the wheel screen polls this every frame, so a release is never missed). */
    static boolean physicallyDown() {
        InputConstants.Key bound = ((IKeyMappingExtension) (Object) WHEEL).getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (bound.getType()) {
            case KEYSYM -> bound.getValue() != InputConstants.UNKNOWN.getValue() && InputConstants.isKeyDown(window, bound.getValue());
            // the mouse buttons vanilla can poll; any other button counts as down until the screen sees its release (mouseReleased)
            case MOUSE -> switch (bound.getValue()) {
                case 0 -> Minecraft.getInstance().mouseHandler.isLeftPressed();
                case 1 -> Minecraft.getInstance().mouseHandler.isRightPressed();
                case 2 -> Minecraft.getInstance().mouseHandler.isMiddlePressed();
                default -> true;
            };
            default -> false;
        };
    }

    /** Whether a mouse button is the one the wheel key is bound to (the screen ends on its release). */
    static boolean boundToMouse(int button) {
        InputConstants.Key bound = ((IKeyMappingExtension) (Object) WHEEL).getKey();
        return bound.getType() == InputConstants.Type.MOUSE && bound.getValue() == button;
    }
}
