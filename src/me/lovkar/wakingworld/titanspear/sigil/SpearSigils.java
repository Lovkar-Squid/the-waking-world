package me.lovkar.wakingworld.titanspear.sigil;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a spear carries (sigil plan 4): which elements are socketed and which ability each one is on. Pure data, shared by the server,
 * the screen and the probes, and the type of the data component {@code titan_spear_sigils}.
 *
 * <p>{@code socketed} is 6 bits, one per {@link Element}. {@code assign} is 18 bits, 3 per element (element {@code e} at bits
 * {@code 3e..3e+2}): 0 is none, 1-5 is the ability index plus one. So an element is on at most one ability by construction; the
 * rules {@link #assign} and {@link #sanitize} add are: at most two elements per ability, only socketed elements, only unlocked
 * abilities.</p>
 */
public record SpearSigils(int socketed, int assign) {
    public static final SpearSigils NONE = new SpearSigils(0, 0);
    /** The most elements one ability can carry. */
    public static final int PER_ABILITY = 2;

    public static final Codec<SpearSigils> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("socketed").forGetter(SpearSigils::socketed),
            Codec.INT.fieldOf("assign").forGetter(SpearSigils::assign)
    ).apply(i, SpearSigils::new));

    public static final StreamCodec<ByteBuf, SpearSigils> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SpearSigils::socketed,
            ByteBufCodecs.VAR_INT, SpearSigils::assign,
            SpearSigils::new);

    /** What {@link #assign} came to: the new value, or the key of the refusal (then the value is this one, unchanged). */
    public record Result(SpearSigils value, String refusal) {
        public boolean ok() {
            return refusal == null;
        }
    }

    public SpearSigils {
        socketed &= 0x3F;
        assign &= 0x3FFFF;
    }

    public boolean has(int element) {
        return element >= 0 && element < Element.COUNT && (socketed & (1 << element)) != 0;
    }

    public boolean has(Element element) {
        return has(element.ordinal());
    }

    /** The ability an element is on, 0-4, or -1 for none (also for a slot value above 5, which is corrupt and reads as none). */
    public int abilityOf(int element) {
        if (element < 0 || element >= Element.COUNT) return -1;
        int slot = (assign >> (3 * element)) & 7;
        return slot >= 1 && slot <= 5 ? slot - 1 : -1;
    }

    /** The elements on an ability, as a mask of element bits. */
    public int maskOn(int ability) {
        int mask = 0;
        for (int e = 0; e < Element.COUNT; e++) if (abilityOf(e) == ability) mask |= 1 << e;
        return mask;
    }

    /** How many elements are socketed. */
    public int count() {
        return Integer.bitCount(socketed);
    }

    /** The same with element {@code element} socketed (nothing changes for a number outside 0-5). */
    public SpearSigils socket(int element) {
        return element >= 0 && element < Element.COUNT ? new SpearSigils(socketed | (1 << element), assign) : this;
    }

    private SpearSigils withSlot(int element, int ability) {
        int cleared = assign & ~(7 << (3 * element));
        return new SpearSigils(socketed, cleared | ((ability + 1) << (3 * element)));
    }

    /**
     * Puts element {@code el} on ability {@code ability} (-1: takes it off), as one atomic write. Refused ({@code not_socketed},
     * {@code locked}, {@code element_full}) with the value unchanged. When the ability already holds two other elements, {@code bump}
     * must be one of them: it goes to the dragged element's old ability, or to none if it had none (or that one is locked). A
     * {@code bump} on an ability with room is ignored. Putting an element on the ability it is already on changes nothing.
     */
    public Result assign(int el, int ability, int bump, int unlocked) {
        if (!has(el)) return new Result(this, "not_socketed");
        if (ability == -1) return new Result(withSlot(el, -1), null);
        if (ability < 0 || ability >= 5 || (unlocked & (1 << ability)) == 0) return new Result(this, "locked");
        if (abilityOf(el) == ability) return new Result(this, null);
        int others = maskOn(ability) & ~(1 << el);
        SpearSigils next;
        if (Integer.bitCount(others) >= PER_ABILITY) {
            if (bump < 0 || bump >= Element.COUNT || (others & (1 << bump)) == 0) return new Result(this, "element_full");
            int old = abilityOf(el);
            next = withSlot(bump, old >= 0 && (unlocked & (1 << old)) != 0 ? old : -1);
            next = next.withSlot(el, ability);
        } else {
            next = withSlot(el, ability);
        }
        return new Result(next, null);
    }

    /**
     * Brings corrupt or stale data back to the rules: the masks cut to their bits, a slot above 5 dropped, an assignment with no
     * socket or on a locked ability dropped, and a third element on one ability clipped (the higher bit goes).
     */
    public SpearSigils sanitize(int unlocked) {
        int sock = socketed & 0x3F;
        int out = 0;
        for (int e = 0; e < Element.COUNT; e++) {
            int slot = (assign >> (3 * e)) & 7;
            if (slot < 1 || slot > 5) continue;
            if ((sock & (1 << e)) == 0 || (unlocked & (1 << (slot - 1))) == 0) continue;
            out |= slot << (3 * e);
        }
        SpearSigils s = new SpearSigils(sock, out);
        for (int ability = 0; ability < 5; ability++) {
            int on = 0;
            for (int e = 0; e < Element.COUNT; e++) {
                if (s.abilityOf(e) != ability) continue;
                if (++on > PER_ABILITY) s = s.withSlot(e, -1);
            }
        }
        return s;
    }

    /** Whether the value already follows every rule for an unlock mask. */
    public boolean valid(int unlocked) {
        return equals(sanitize(unlocked));
    }
}
