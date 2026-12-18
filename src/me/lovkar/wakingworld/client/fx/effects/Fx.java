package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * One live effect of the spear's FX engine (plan 2 section 6.2). It is ticked once a client tick while the game runs (nothing
 * ages while it is paused) and drawn once a frame in each of the renderer's three passes; whatever it does not draw in a pass
 * it simply leaves out ({@link FxRenderer.Draw} drops a shape whose kind is not the pass). Its shapes come from the packet's
 * seed, so every client draws the same thing.
 */
public abstract class Fx {
    /** Ticks an effect tied to an entity waits for it to show up before it falls back to the packet's point. */
    public static final int ENTITY_WAIT = 5;
    /** The palette (plan 2 section 6.1): void, violet, Titan violet, lilac, white, teal (Dash only) and a broken rite's ash. */
    public static final int VOID = 0x0B0612, VIOLET = 0x6B2FD8, TITAN = 0xB266FF, LILAC = 0xE6D4FF, WHITE = 0xFFFFFF, TEAL = 0x5CE1E6,
            DUSK = 0x4A3F5C;

    /** Ticks since it began. */
    protected int age;
    /** The local player's own effect (or a preview): kept before others when the engine is full. */
    private boolean own;

    /** One client tick; false once it is over. */
    public abstract boolean tick();

    /** Draws itself; called once per pass of a frame. */
    public void render(FxRenderer.Draw draw) {
    }

    /** It is taken away before its end (dropped for a closer one, an ABORT, a cleared level): let go of what it holds. */
    public void discard() {
    }

    /** Where it is, for the distance rules and the frustum. */
    public abstract Vec3 centre();

    /** How far from {@link #centre} it reaches, in blocks. */
    public double radius() {
        return 4.0;
    }

    public final boolean own() {
        return own;
    }

    public final void setOwn(boolean own) {
        this.own = own;
    }

    /** An entity by id in the client's level, or null. */
    protected static Entity entity(int id) {
        Minecraft mc = Minecraft.getInstance();
        return id < 0 || mc.level == null ? null : mc.level.getEntity(id);
    }
}
