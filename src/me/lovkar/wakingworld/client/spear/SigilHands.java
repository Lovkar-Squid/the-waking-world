package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.ritual.ClientOccupants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The spear lies on the altar (sigil plan 5.4): while a loaded Sigil Altar on this client names a player, his held spear is not drawn - in first
 * person ({@code RenderHandEvent}, which takes the hand with it) and in third person on every client that sees him (the held stack is taken out of
 * his hand for the length of his model's draw and put back at once). The ghost over the altar ({@link SigilAltarRenderer}) is the same spear
 * drawn laid down. The hiding is tied to the block entities' client index ({@link ClientOccupants}) and nothing else: it ends when the altar's
 * update packet says nobody kneels, when the altar is removed or its chunk unloads on this client, when the holder's screen is closed by the
 * server, on a logout, and for altars of another dimension when this client changes level (the old level's chunks are dropped without being
 * unloaded one by one). There is no timer, so an idle screen never shows the hand and the ghost together, and no state of its own that could stick.
 *
 * <p>The stack taken out for a draw is put back in the matching Post, and, should that never come (another listener cancelled the draw), on the
 * next draw, the next client tick and a logout: the player's inventory is never left short.</p>
 */
public final class SigilHands {
    private SigilHands() {
    }

    private static Player held;
    private static ClientLevel lastLevel;
    private static int heldSlot = -1;
    private static ItemStack heldStack = ItemStack.EMPTY;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SigilHands::onHand);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, SigilHands::onPre);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, SigilHands::onPost);
        NeoForge.EVENT_BUS.addListener(SigilHands::onTick);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> restore());
    }

    /** Whether this player's spear lies on an altar, as far as this client knows: a loaded altar names him and he holds a spear. */
    public static boolean hidden(Player player) {
        return player != null && ClientOccupants.kneelsIn(player.getUUID(), player.level().dimension()) && player.getMainHandItem().getItem() instanceof TitanSpearItem;
    }

    private static void onHand(RenderHandEvent event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && hidden(Minecraft.getInstance().player)) event.setCanceled(true);
    }

    private static void onPre(RenderPlayerEvent.Pre event) {
        restore();
        Player player = event.getEntity();
        if (!hidden(player)) return;
        Inventory inv = player.getInventory();
        int slot = inv.selected;
        if (slot < 0 || slot >= inv.items.size()) return;
        held = player;
        heldSlot = slot;
        heldStack = inv.items.get(slot);
        inv.items.set(slot, ItemStack.EMPTY);
    }

    private static void onPost(RenderPlayerEvent.Post event) {
        restore();
    }

    private static void onTick(ClientTickEvent.Pre event) {
        restore();
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            lastLevel = level;
            if (level != null) ClientOccupants.keepDimension(level.dimension());
        }
    }

    /** Puts back the stack taken out of a hand for a draw (nothing when none is out). */
    static void restore() {
        if (held == null) return;
        Inventory inv = held.getInventory();
        if (heldSlot >= 0 && heldSlot < inv.items.size() && inv.items.get(heldSlot).isEmpty()) inv.items.set(heldSlot, heldStack);
        held = null;
        heldSlot = -1;
        heldStack = ItemStack.EMPTY;
    }
}
