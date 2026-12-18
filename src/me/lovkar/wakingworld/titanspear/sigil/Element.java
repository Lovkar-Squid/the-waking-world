package me.lovkar.wakingworld.titanspear.sigil;

import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.ritual.Rites;
import net.minecraft.world.item.Item;

/**
 * The six elements a Titan's Void Spear can carry (sigil plan 2): one for each colossus sigil, in the order of
 * {@link Rites#LANDS} (the bit order of the ledger and of the wire). The ordinal is the bit.
 */
public enum Element {
    STONE, EARTH, SAND, ICE, SEA, GROVE;

    /** How many elements there are. */
    public static final int COUNT = 6;

    /** Its bit in a socketed or applied mask. */
    public int bit() {
        return 1 << ordinal();
    }

    /** The land it speaks for: the {@link Rites#LANDS} entry of the same index. */
    public String land() {
        return Rites.LANDS[ordinal()];
    }

    /** Its colour (0xRRGGBB), the land's {@link Rites#color}. */
    public int color() {
        return Rites.color(land());
    }

    /** The colossus sigil that gives it. Looked up on use, never in a static initialiser: the items are not registered then. */
    public Item sigilItem() {
        return WakingItems.sigilFor(land());
    }

    /** The element at an index 0-5, or null. */
    public static Element byIndex(int index) {
        Element[] all = values();
        return index >= 0 && index < all.length ? all[index] : null;
    }
}
