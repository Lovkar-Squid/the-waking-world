package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.SpearPrice;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.UUID;

/**
 * The hand-over screen (plan 2 section 9.1 step 3): what the giver is handing over (copy, Awakening, powers, enchantments), the
 * price (prefilled with the game's suggestion; -100, -10, +10, +100, Suggested and Free; 0 to 100,000 Ink) and the offer. Without
 * Ink on the server the price is 0 and the screen says so. It only asks: the offer goes to the server as one payload, and the server
 * runs every check again and takes only a price of 0 to 100,000, whatever this screen let through.
 *
 * <p>It never shows the receiver's balance (the server never sends it). Plain vanilla widgets over a dark panel with a violet edge.</p>
 */
public final class HandoverScreen extends Screen {
    private static final int PANEL_W = 236;
    private static final int PANEL_H = 222;
    /** The room the sigils' line takes between the enchantments and the price (plan 7: six 16-px glyphs and "Sigils: N"). */
    private static final int SIGILS_H = 22;
    private static final int EDGE = 0xFF6B2FD8, FILL = 0xE0100818, TEXT = 0xE6D4FF, DIM = 0x9A8FB5, GOLD = 0xFFD98A;

    private final UUID target;
    private final String targetName;
    private final long suggested;
    private final boolean ink;
    private long price;
    private EditBox box;
    private Button offerButton;
    private boolean syncing;

    public HandoverScreen(UUID target, String targetName, long suggested, boolean inkAvailable) {
        super(Component.translatable("gui.wakingworld.spear_handover.title", targetName));
        this.target = target;
        this.targetName = targetName;
        this.ink = inkAvailable;
        this.suggested = inkAvailable ? SpearPrice.clamp(suggested) : 0L;
        this.price = this.suggested;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int left() {
        return (width - PANEL_W) / 2;
    }

    private int top() {
        return (height - PANEL_H) / 2;
    }

    @Override
    protected void init() {
        int x = left() + 12;
        int y = top() + 76 + SIGILS_H;
        box = new EditBox(font, x, y, PANEL_W - 24, 18, Component.translatable("gui.wakingworld.spear_handover.price"));
        box.setMaxLength(6);
        // digits only, and never above the maximum: a keystroke that would pass 100,000 is not taken, so the box shows what is sent
        box.setFilter(text -> text.isEmpty() || text.chars().allMatch(Character::isDigit) && Long.parseLong(text) <= SpearPrice.MAX);
        box.setValue(Long.toString(price));
        box.setEditable(ink);
        box.setResponder(text -> {
            if (syncing) return;
            price = text.isEmpty() ? 0L : Math.min(SpearPrice.MAX, Long.parseLong(text));
        });
        addRenderableWidget(box);
        setInitialFocus(box);

        int w = (PANEL_W - 24 - 3 * 4) / 4;
        String[] keys = {"minus_100", "minus_10", "plus_10", "plus_100"};
        int[] steps = {-100, -10, 10, 100};
        for (int i = 0; i < 4; i++) {
            int step = steps[i];
            Button b = Button.builder(label(keys[i]), press -> setPrice(price + step)).bounds(x + i * (w + 4), y + 22, w, 18).build();
            b.active = ink;
            addRenderableWidget(b);
        }
        int half = (PANEL_W - 24 - 4) / 2;
        Button sug = Button.builder(Component.translatable("gui.wakingworld.spear_handover.suggested"), press -> setPrice(suggested))
                .bounds(x, y + 44, half, 18).build();
        sug.active = ink;
        addRenderableWidget(sug);
        Button free = Button.builder(Component.translatable("gui.wakingworld.spear_handover.free"), press -> setPrice(0)).bounds(x + half + 4, y + 44, half, 18).build();
        free.active = ink;
        addRenderableWidget(free);

        offerButton = Button.builder(offerLabel(), press -> send()).bounds(x, top() + PANEL_H - 28, half, 20).build();
        addRenderableWidget(offerButton);
        addRenderableWidget(Button.builder(Component.translatable("gui.wakingworld.spear_handover.cancel"), press -> onClose())
                .bounds(x + half + 4, top() + PANEL_H - 28, half, 20).build());
    }

    private static Component label(String key) {
        return switch (key) {
            case "minus_100" -> Component.translatable("gui.wakingworld.spear_handover.minus_100");
            case "minus_10" -> Component.translatable("gui.wakingworld.spear_handover.minus_10");
            case "plus_10" -> Component.translatable("gui.wakingworld.spear_handover.plus_10");
            default -> Component.translatable("gui.wakingworld.spear_handover.plus_100");
        };
    }

    private Component offerLabel() {
        return price > 0 ? Component.translatable("gui.wakingworld.spear_handover.offer") : Component.translatable("gui.wakingworld.spear_handover.offer_free");
    }

    private void setPrice(long value) {
        price = ink ? Math.max(0L, Math.min(SpearPrice.MAX, value)) : 0L;
        syncing = true;
        box.setValue(Long.toString(price));
        syncing = false;
    }

    private void send() {
        WakingNet.sendHandoverOffer(target, ink ? Math.max(0L, Math.min(SpearPrice.MAX, price)) : 0L);
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == 257 || key == 335) && offerButton != null && offerButton.active) {                       // Enter, keypad Enter
            send();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private static ItemStack held() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? ItemStack.EMPTY : player.getMainHandItem();
    }

    @Override
    public void tick() {
        // the spear left his hand (thrown, dropped, taken): there is nothing to hand over
        if (!(held().getItem() instanceof TitanSpearItem) || held().get(WakingComponents.TITAN_SPEAR_MARK.get()) == null) onClose();
        offerButton.setMessage(offerLabel());
    }

    /**
     * The world blurred and dimmed (vanilla), then the panel and every line on it; {@link Screen#render} calls this first and draws the
     * widgets over it. So there is no render override here: a render that called this itself and then super.render would run the blur
     * and the dark gradient a second time, over the panel and its text, and only the buttons would stay sharp.
     */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int l = left(), t = top();
        g.fill(l - 1, t - 1, l + PANEL_W + 1, t + PANEL_H + 1, EDGE);
        g.fill(l, t, l + PANEL_W, t + PANEL_H, FILL);
        g.drawCenteredString(font, title, width / 2, t + 8, TEXT);

        ItemStack stack = held();
        SpearMark mark = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        SpearPower power = TitanSpearItem.mirror(stack);
        int y = t + 22;
        if (mark != null) {
            String copy = mark.limited() ? SpearRules.roman(mark.n()) + "/" + mark.cap() : SpearRules.roman(mark.n());
            g.drawString(font, Component.translatable("gui.wakingworld.spear_handover.copy", copy, SpearRules.roman(power.level())), l + 12, y, GOLD, false);
        }
        y += 11;
        MutableComponent powers = Component.empty();
        for (Ability a : Ability.values()) {
            if (!power.has(a)) continue;
            if (!powers.getSiblings().isEmpty()) powers.append(", ");
            powers.append(Component.translatable(a.nameKey()));
        }
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("gui.wakingworld.spear_handover.abilities", powers).getString(), PANEL_W - 24), l + 12, y, TEXT, false);
        y += 11;
        MutableComponent enchants = Component.empty();
        for (var entry : stack.getEnchantments().entrySet()) {
            if (!enchants.getSiblings().isEmpty()) enchants.append(", ");
            enchants.append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()));
        }
        if (enchants.getSiblings().isEmpty()) enchants.append(Component.translatable("gui.wakingworld.spear_handover.enchantments.none"));
        g.drawString(font, font.plainSubstrByWidth(Component.translatable("gui.wakingworld.spear_handover.enchantments", enchants).getString(), PANEL_W - 24),
                l + 12, y, DIM, false);
        // the sigils the spear carries: how many, and the six lands as glyphs, lit for the ones it has
        SpearSigils sigils = stack.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), SpearSigils.NONE);
        Component count = Component.translatable("gui.wakingworld.spear_handover.sigils", sigils.count());
        g.drawString(font, count, l + 12, t + 61, TEXT, false);
        if (WakingConfig.spearElementGlyphs()) {
            int gx = l + 12 + font.width(count) + 10;
            for (int e = 0; e < 6; e++) {
                g.setColor(1.0F, 1.0F, 1.0F, sigils.has(e) ? 1.0F : 0.2F);
                g.blit(ElementFx.GLYPHS_16, gx + e * 18, t + 57, Math.round(ElementFx.glyphU(e)[0] * 96.0F), 0, 16, 16, 96, 16);
            }
            g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        g.drawString(font, Component.translatable("gui.wakingworld.spear_handover.price"), l + 12, t + 64 + SIGILS_H, TEXT, false);
        g.drawWordWrap(font, Component.translatable(ink ? "gui.wakingworld.spear_handover.rule" : "gui.wakingworld.spear_handover.no_ink"), l + 12, t + 144 + SIGILS_H,
                PANEL_W - 24, ink ? DIM : GOLD);
    }
}
