package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The soul wisps of the Heart of the End's life steal (round 3 plan 3.8, R3f): a {@code SOUL} fx carries the holder and up to five victims (0 a hit, 1 a
 * kill each), and from each victim's chest a wisp flies to the holder's chest over {@link #FLIGHT} ticks, the heal landing as it arrives
 * ({@code SpearLifeSteal.DELAY}). Each is a ribbon along a Bezier curve (the curve of {@code SigilRiteFx.path}: a quadratic with its control point 0.7 up
 * from the midpoint, a swirl either side that dies out towards the end) with a bright head and a tail that fades behind it, lilac and white (teal is
 * the Sea's). A kill's wisp is twice the size and its head carries a pale face-like smear with two dark pixels for eyes ({@code soul_kill}); it also
 * plays {@code soul_steal} where it is torn out. On arrival there is a small flash ring at the holder's chest and {@code soul_take}.
 *
 * <p>The budget of a wisp is one ribbon and at most 8 sprites: the head (a kill's twice: once blended so the eyes are dark, once added), a halo and a
 * white core, and up to five trailing motes, thinned by the particle setting ({@link SpearFxClient#budget}: half at Decreased, none at Minimal, where the
 * ribbon and the head still draw). {@link SpearFxClient#add} keeps the whole thing within {@link SpearFxClient#MAX_FX}.</p>
 */
public final class SoulWispFx extends Fx {
    /** Ticks a wisp takes from its victim to the holder (the heal lands as it arrives), and ticks the arrival's ring lasts. */
    public static final int FLIGHT = 12, ARRIVAL = 4;
    /** The curve: the control point's lift, the swirl's width, its turns, and the head's size (half a side, in blocks); a kill is {@link #KILL} times larger. */
    private static final double LIFT = 0.7, SWIRL = 0.25, TURNS = 2.0, HEAD_HALF = 0.17;
    public static final double KILL = 2.0;
    /** The ribbon's points and how much of the path it trails over, its width (a kill's is {@link #KILL} times it), and the most trailing motes. */
    private static final int POINTS = 10, MOTES = 5;
    private static final double TAIL = 0.36, RIBBON_WIDTH = 0.13;
    private static final ResourceLocation RIBBON = SpearRenderTypes.tex("fx/spear/soul_ribbon");
    private static final ResourceLocation SHOCK = SpearRenderTypes.tex("fx/spear/shock_ring");

    private final int holderId;
    private final boolean[] kills;
    private final Vec3[] from;
    private final int[] victimIds;
    private final int motes;
    private Vec3 to;
    private boolean landed;
    private final double[] px = new double[POINTS], py = new double[POINTS], pz = new double[POINTS];
    private final float[] pu = new float[POINTS], pa = new float[POINTS];

    public SoulWispFx(SpearFx fx) {
        this.holderId = fx.entityId();
        int n = Math.min(fx.ids().length, SpearFx.MAX_LIST);
        this.kills = new boolean[n];
        this.from = new Vec3[n];
        this.victimIds = new int[n];
        for (int i = 0; i < n; i++) {
            victimIds[i] = fx.ids()[i];
            Entity victim = entity(fx.ids()[i]);
            from[i] = victim != null ? chest(victim) : fx.b();
            kills[i] = i < fx.ticks().length && fx.ticks()[i] != 0;
        }
        this.to = fx.a();
        this.motes = SpearFxClient.budget(MOTES);
        this.age = -1;
    }

    /** A creature's chest: the middle of its box, a little high. */
    private static Vec3 chest(Entity e) {
        return new Vec3(e.getX(), e.getY(0.68), e.getZ());
    }

    private void play(SoundEvent sound, Vec3 at, float volume, float pitch) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    @Override
    public boolean tick() {
        Entity holder = entity(holderId);
        if (holder != null) to = holder.getEyePosition().subtract(0.0, 0.32, 0.0);
        // a victim still in the world is followed while its soul leaves it (a kill falls where it stood)
        for (int i = 0; i < from.length; i++) {
            Entity victim = age < FLIGHT / 2 ? entity(victimIds[i]) : null;
            if (victim != null) from[i] = chest(victim);
        }
        age++;
        if (age == 0) {
            // the soul is torn out: a kill's cry where it was, once for the batch
            for (int i = 0; i < kills.length; i++) {
                if (kills[i]) {
                    play(WakingSounds.SPEAR_SOUL_STEAL.get(), from[i], 1.0F, 0.95F + 0.1F * (i % 3));
                    break;
                }
            }
        }
        if (age == FLIGHT && !landed && from.length > 0) {
            landed = true;
            play(WakingSounds.SPEAR_SOUL_TAKE.get(), to, 1.0F, 1.0F);
            SpearFxClient.particle(WakingParticles.flash(LILAC, 0.6F), to.x, to.y, to.z, 0.0, 0.0, 0.0);
        }
        return age <= FLIGHT + ARRIVAL;
    }

    /**
     * The wisp {@code i}'s place at progress {@code u} (0 at the victim, 1 at the holder): the quadratic Bezier of {@code SigilRiteFx.path} (control
     * point at the midpoint 0.7 up), with a swirl across the line that dies out as it nears the holder.
     */
    private Vec3 path(int i, double u) {
        Vec3 p0 = from[i], p1 = to;
        Vec3 ctrl = p0.add(p1).scale(0.5).add(0.0, LIFT, 0.0);
        double a = 1.0 - u;
        double bx = a * a * p0.x + 2 * a * u * ctrl.x + u * u * p1.x;
        double by = a * a * p0.y + 2 * a * u * ctrl.y + u * u * p1.y;
        double bz = a * a * p0.z + 2 * a * u * ctrl.z + u * u * p1.z;
        double dx = p1.x - p0.x, dz = p1.z - p0.z, len = Math.max(1.0E-3, Math.hypot(dx, dz));
        double phase = i * 1.7;
        double swirl = Math.sin(u * Math.PI * TURNS + phase) * SWIRL * (1.0 - u);
        double lift = Math.cos(u * Math.PI * TURNS + phase) * SWIRL * 0.8 * (1.0 - u);
        return new Vec3(bx - dz / len * swirl, by + lift, bz + dx / len * swirl);
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float t = age + draw.partialTick;
        for (int i = 0; i < from.length; i++) {
            if (t < FLIGHT + 0.5F) wisp(draw, i, t);
        }
        // the arrival: a small flash ring at the holder's chest (one shock-ring frame at a time, growing and fading)
        float since = t - FLIGHT;
        if (since >= 0.0F && since < ARRIVAL && from.length > 0) {
            float[] u = SpearFxMath.frameU(Math.min(3, (int) since), 4);
            float fade = 1.0F - since / ARRIVAL;
            draw.billboard(FxRenderer.ADDITIVE, SHOCK, to.x, to.y, to.z, 0.18 + 0.14 * since, 0.0F, u[0], 0.0F, u[1], 1.0F, LILAC, 0.85F * fade);
            if (!draw.far) draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), to.x, to.y, to.z, 0.3, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, 0.5F * fade);
        }
    }

    private void wisp(FxRenderer.Draw draw, int i, float t) {
        boolean kill = kills[i];
        double size = kill ? KILL : 1.0;
        float lin = Mth.clamp(t / FLIGHT, 0.0F, 1.0F);
        double head = lin * lin * (3.0 - 2.0 * lin);                         // a smoothstep: it leaves slowly, races across, and settles in
        float in = Math.min(1.0F, t / 2.0F), out = Math.min(1.0F, (FLIGHT + 0.5F - t) / 2.0F);
        float fade = Math.max(0.0F, Math.min(in, out));
        // the tail: a ribbon along the path behind the head, bright at the head, gone at its end
        for (int j = 0; j < POINTS; j++) {
            double u = Mth.clamp(head - TAIL * j / (POINTS - 1), 0.0, 1.0);
            Vec3 p = path(i, u);
            px[j] = p.x;
            py[j] = p.y;
            pz[j] = p.z;
            pu[j] = (float) (u * 3.0 - t * 0.15);
            float along = 1.0F - j / (float) POINTS;
            pa[j] = along * along * 0.9F * fade * (u <= 0.0 && j > 0 ? 0.0F : 1.0F);
        }
        draw.ribbon(FxRenderer.ADDITIVE, RIBBON, px, py, pz, pu, pa, POINTS, RIBBON_WIDTH * size, 0.0F, 1.0F, LILAC);
        // the head
        Vec3 h = path(i, head);
        double half = HEAD_HALF * size;
        int frame = (age / 2 + i) & 3;
        float v0 = frame / 4.0F, v1 = (frame + 1) / 4.0F;
        ResourceLocation tex = SpearRenderTypes.glow(kill ? "fx/spear/soul_kill" : "fx/spear/soul_wisp");
        if (kill) {
            // blended first, so that the two eyes are dark; the glow goes on top at a third
            draw.billboard(FxRenderer.DARK, tex, h.x, h.y, h.z, half, 0.0F, 0.0F, v0, 1.0F, v1, WHITE, fade);
            draw.billboard(FxRenderer.ADDITIVE, tex, h.x, h.y, h.z, half, 0.0F, 0.0F, v0, 1.0F, v1, WHITE, 0.35F * fade);
        } else {
            draw.billboard(FxRenderer.ADDITIVE, tex, h.x, h.y, h.z, half, 0.0F, 0.0F, v0, 1.0F, v1, WHITE, fade);
        }
        if (!draw.far && motes > 0) {
            ResourceLocation glow = SpearRenderTypes.glow("fx/spear/glow_soft");
            draw.billboard(FxRenderer.ADDITIVE, glow, h.x, h.y, h.z, half * 1.9, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, LILAC, 0.35F * fade);
            if (!kill) draw.billboard(FxRenderer.ADDITIVE, glow, h.x, h.y, h.z, half * 0.55, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, 0.8F * fade);
            // trailing motes: up to five small lilac glows strung along the tail, smaller and fainter the farther back
            for (int m = 1; m <= motes; m++) {
                double u = Mth.clamp(head - TAIL * m / (MOTES + 1.0), 0.0, 1.0);
                Vec3 p = path(i, u);
                float k = 1.0F - m / (MOTES + 1.0F);
                draw.billboard(FxRenderer.ADDITIVE, glow, p.x, p.y, p.z, half * 0.7 * k, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, LILAC, 0.6F * k * fade);
            }
        }
    }

    /** The holder's chest: every wisp ends there, so a sphere round it holds them all (victims on either side of him included). */
    @Override
    public Vec3 centre() {
        return to;
    }

    /** The farthest victim, plus the curve's lift and swirl and a kill head's size. */
    @Override
    public double radius() {
        double r = 2.0;
        for (Vec3 f : from) r = Math.max(r, f.distanceTo(to) + LIFT + SWIRL + 1.0);
        return r;
    }
}
