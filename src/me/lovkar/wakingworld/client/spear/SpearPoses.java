package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.util.Mth;

/**
 * The poses of the Titan's Void Spear (plan 2 sections 4.2-4.5 and 5), as pure functions of a time: no client class, no world,
 * so the headless check pins them (plan 2 W9). {@link SpearAnim} samples them for the first-person hand and the third-person
 * arms, and {@link SpearCamera} reads the camera's {@code PITCH} channel.
 *
 * <p>Every function writes a whole {@link Pose}. The pose is absolute, and {@link #rest()} (the idle pose without its breathing)
 * is where every beat begins or ends: an ability's beat begins on that ability's full charge pose ({@link #settled}), so the release
 * is no jump, and a beat that is over is {@code rest()} again. The times are ticks (the swings take the game's own 0..1 swing
 * progress); the tick edges of the abilities come from {@link SpearMotion}, never a second copy of them.</p>
 */
public final class SpearPoses {
    private SpearPoses() {
    }

    /** What is animated. THRUST and SWEEP are the melee swings (their time is the swing's 0..1 progress), the rest are timelines in ticks. */
    public enum Beat {
        THRUST, SWEEP, THROW, CATCH, DASH, VOLLEY, CHAIN, SLAM
    }

    /** First person: hand translation in blocks (TX..TZ) and rotation in degrees (RX..RZ), about the grip, on top of vanilla's base arm position. */
    public static final int TX = 0, TY = 1, TZ = 2, RX = 3, RY = 4, RZ = 5;
    /**
     * Third person, radians: the main arm's angles, how much of the walking swing it keeps (0..1), and how much (OFF, a 0..1 weight, see
     * {@link #offArm}) and how the other arm is posed. Signs as vanilla's for a right-handed player, mirrored for a left-handed one: ARM_Y
     * and BODY_YAW positive turn out to the main arm's side, OFF_Y positive turns the other arm in across the body.
     */
    public static final int ARM_X = 6, ARM_Y = 7, ARM_Z = 8, WALK = 9, OFF = 10, OFF_X = 11, OFF_Y = 12;
    /** Third person body: lean in degrees (positive: forward) and a turn in radians (the body's yRot). */
    public static final int LEAN = 13, BODY_YAW = 14;
    /** The camera's pitch kick in degrees (positive: down). */
    public static final int PITCH = 15;
    public static final int CHANNELS = 16;

    /**
     * The raised arm of the charge (plan 3 section 3.6): the arm goes up by abduction ({@code ARM_Z}, a turn about the forward axis), never by
     * swinging it over the shoulder ({@code ARM_X} near -pi), which turns the item's whole frame over and points the blade back. The javelin
     * keeps the hand a little behind the shoulder and the arm up and out; Sky Slam's is higher and straighter (the spear overhead).
     */
    public static final float RAISE_X = 0.35F, RAISE_Z = 2.4F, SLAM_RAISE_X = 0.2F, SLAM_RAISE_Z = 2.6F;

    /** Channels that are angles in radians (TP), in degrees (FP, lean, pitch), and blocks: for the headless check's jump rule. */
    public static final boolean[] BLOCKS = {true, true, true, false, false, false, false, false, false, false, false, false, false, false, false, false};
    public static final boolean[] DEGREES = {false, false, false, true, true, true, false, false, false, false, false, false, false, true, false, true};
    public static final boolean[] RADIANS = {false, false, false, false, false, false, true, true, true, false, false, true, true, false, true, false};

    /** One sampled pose: all channels. */
    public static final class Pose {
        public final float[] v = new float[CHANNELS];

        public Pose() {
            set(REST);
        }

        /** An all-zero pose, for the rest pose itself. */
        private Pose(boolean raw) {
        }

        public Pose set(Pose o) {
            System.arraycopy(o.v, 0, v, 0, CHANNELS);
            return this;
        }

        public float get(int channel) {
            return v[channel];
        }

        /** True when every channel is within {@code tolerance} of the other pose's. */
        public boolean near(Pose o, float tolerance) {
            for (int i = 0; i < CHANNELS; i++) if (Math.abs(v[i] - o.v[i]) > tolerance) return false;
            return true;
        }
    }

    private static final Pose REST = new Pose(true);

    static {
        float[] r = REST.v;
        r[TX] = 0.02F;
        r[TY] = -0.03F;
        r[RX] = -8.0F;
        r[RZ] = 4.0F;
        r[ARM_X] = -0.35F;
        r[WALK] = 0.5F;
    }

    /** The idle pose without its breathing: where every beat begins and ends. A copy. */
    public static Pose rest() {
        return new Pose().set(REST);
    }

    /**
     * Where the item's long axis (the blade is its far end) points for a main arm turned by {@code armX}, {@code armY} and {@code armZ}
     * (the channels' radians, for a right arm), in the model's space (forward is -Z, down is +Y, the right arm's outside is -X): the rest
     * blade vector (0, 0, -1) turned by Rx, then Ry, then Rz, which is how a ModelPart applies them (Z * Y * X, X first). Pure, so that the
     * headless check can say "the blade points forward" ({@code -z} above 0) without the game.
     */
    public static float[] bladeDir(float armX, float armY, float armZ) {
        double x = 0.0, y = 0.0, z = -1.0;
        double c = Math.cos(armX), s = Math.sin(armX);
        double y1 = y * c - z * s, z1 = y * s + z * c;
        y = y1;
        z = z1;
        c = Math.cos(armY);
        s = Math.sin(armY);
        double x2 = x * c + z * s, z2 = -x * s + z * c;
        x = x2;
        z = z2;
        c = Math.cos(armZ);
        s = Math.sin(armZ);
        double x3 = x * c - y * s, y3 = x * s + y * c;
        return new float[]{(float) x3, (float) y3, (float) z};
    }

    /** {@link #bladeDir} of a sampled pose. */
    public static float[] bladeDir(Pose p) {
        return bladeDir(p.v[ARM_X], p.v[ARM_Y], p.v[ARM_Z]);
    }

    /** The ability whose full draw a beat begins on, or null for a beat that does not begin on one (the melee swings, the catch). */
    public static Ability drawOf(Beat beat) {
        return switch (beat) {
            case THROW -> Ability.RIFT;
            case DASH -> Ability.DASH;
            case VOLLEY -> Ability.VOLLEY;
            case CHAIN -> Ability.CHAIN;
            case SLAM -> Ability.SLAM;
            default -> null;
        };
    }

    // ---- the small tools ------------------------------------------------------------------------------------------

    private static float clamp01(float t) {
        return Mth.clamp(t, 0.0F, 1.0F);
    }

    /** 0 to 1 with a soft start and end. */
    static float smooth(float t) {
        float u = clamp01(t);
        return u * u * (3.0F - 2.0F * u);
    }

    /** Starts slowly and ends fast (u to the power 1.5: no step of the throw's 0.73 blocks in 2 ticks is more than 0.03). */
    static float easeIn(float t) {
        float u = clamp01(t);
        return u * (float) Math.sqrt(u);
    }

    static float easeOutCubic(float t) {
        float u = 1.0F - clamp01(t);
        return 1.0F - u * u * u;
    }

    /** Overshoots 1 a little before it settles (c1 = 1.70158). */
    static float easeOutBack(float t) {
        float u = clamp01(t) - 1.0F;
        return 1.0F + 2.70158F * u * u * u + 1.70158F * u * u;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** {@code out = a + (b - a) * t} on every channel. */
    static void blend(Pose out, Pose a, Pose b, float t) {
        for (int i = 0; i < CHANNELS; i++) out.v[i] = lerp(a.v[i], b.v[i], t);
    }

    /**
     * A track through {@code (time, value)} pairs: before the first time the first value, after the last the last, between two a
     * soft (smoothstep) ease - or a straight line when {@code linear}.
     */
    private static float key(float t, boolean linear, float... tv) {
        if (t <= tv[0]) return tv[1];
        for (int i = 2; i < tv.length; i += 2) {
            if (t <= tv[i]) {
                float span = tv[i] - tv[i - 2];
                float u = span <= 0.0F ? 1.0F : (t - tv[i - 2]) / span;
                return lerp(tv[i - 1], tv[i + 1], linear ? u : smooth(u));
            }
        }
        return tv[tv.length - 1];
    }

    private static float key(float t, float... tv) {
        return key(t, false, tv);
    }

    // ---- idle and charge (plan 2 section 5) -------------------------------------------------------------------------

    /** Idle: the rest pose with a breath (0.006 blocks up and down over 80 ticks) and a sway (1.2 degrees over 120 ticks). */
    public static void idle(float time, Pose out) {
        out.set(REST);
        out.v[TY] += 0.006F * Mth.sin(time * Mth.TWO_PI / 80.0F);
        out.v[RZ] += 1.2F * Mth.sin(time * Mth.TWO_PI / 120.0F);
    }

    /**
     * The fully drawn pose of an ability, the one its beat begins on: the javelin draw of section 5 (Rift Throw and Shard Volley),
     * Void Dash's crouch-coil, Void Chain's draw-back and Sky Slam's spear overhead with both arms up.
     */
    public static void settled(Ability ability, Pose out) {
        out.set(REST);
        float[] v = out.v;
        // the javelin: arm raised up and out behind the head (by abduction: the blade stays forward), the other arm pointing, the body back 6 degrees
        v[TY] = 0.14F;
        v[TZ] = 0.28F;
        v[RX] = -14.0F;
        v[RY] = -8.0F;
        v[RZ] = 0.0F;
        v[ARM_X] = RAISE_X;
        v[ARM_Y] = 0.0F;
        v[ARM_Z] = RAISE_Z;
        v[WALK] = 0.0F;
        v[OFF] = 1.0F;
        v[OFF_X] = -1.2F;
        v[OFF_Y] = 0.55F;
        v[LEAN] = -6.0F;
        switch (ability) {
            case DASH -> {
                v[TY] = -0.06F;
                v[TZ] = 0.12F;
                v[RX] = -10.0F;
                v[RY] = 0.0F;
            }
            case CHAIN -> {
                v[TY] = 0.02F;
                v[TZ] = 0.18F;
                v[RX] = -12.0F;
                v[RY] = -4.0F;
            }
            case SLAM -> {
                v[TY] = 0.25F;
                v[TZ] = 0.05F;
                v[RX] = -60.0F;
                v[RY] = 0.0F;
                v[ARM_X] = SLAM_RAISE_X;
                v[ARM_Z] = SLAM_RAISE_Z;
                v[OFF_X] = -3.05F;
                v[OFF_Y] = 0.0F;
                v[LEAN] = -4.0F;
            }
            default -> {
            }
        }
    }

    /**
     * Holding right-click: from rest to {@link #settled} over the ability's minimum charge (eased out), then a tremble. The tremble
     * is 2 Hz and at most 0.01 blocks and a degree; Sky Slam's grows over the first second.
     */
    public static void charge(Ability ability, float useTicks, Pose out) {
        Pose full = new Pose();
        settled(ability, full);
        int min = Math.max(4, ability.minCharge());
        blend(out, REST, full, easeOutCubic(useTicks / min));
        if (useTicks > min) {
            float grow = ability == Ability.SLAM ? 0.4F + 0.6F * clamp01((useTicks - min) / 20.0F) : 0.8F;
            float phase = (useTicks - min) / 20.0F * Mth.TWO_PI * 2.0F;
            out.v[TX] += 0.01F * grow * Mth.sin(phase);
            out.v[TY] += 0.01F * grow * Mth.sin(phase + 1.3F);
            out.v[RZ] += 0.8F * grow * Mth.sin(phase + 2.1F);
        }
    }

    /** The ticks a combo's charge pose takes to blend from the pose the hand showed when the use began to the normal charge pose (round 3 plan 3.3). */
    public static final int COMBO_BLEND = 6;

    /**
     * The charge of a use that begins while a beat still plays (a combo: the next ability right after the last, plan 3.3): the hand does not
     * start from rest but from {@code from}, the pose it showed when the use began, and glides onto the normal charge of {@code ability} over
     * {@link #COMBO_BLEND} ticks (a soft start and end: the other arm may have to come down from the Slam's -3.05, and the jump rule holds). The release gate stays at the combo's 2 ticks; a release before the blend ends begins its beat
     * from the pose reached here (SpearAnim snapshots the sampled pose). {@code from} is read only and must not be {@code out}.
     */
    public static void chargeFrom(Ability ability, float useTicks, Pose from, Pose out) {
        chargeFrom(ability, useTicks, useTicks, from, out);
    }

    /**
     * The same, with the blend's own clock: {@code blendTicks} since the snapshot of {@code from} was taken. The hand is first drawn a tick
     * or so into the use (SpearAnim), so its blend starts there, exactly on {@code from}, and is the normal charge at {@code useTicks}
     * {@link #COMBO_BLEND} ticks later.
     */
    public static void chargeFrom(Ability ability, float useTicks, float blendTicks, Pose from, Pose out) {
        Pose normal = new Pose();
        charge(ability, useTicks, normal);
        blend(out, from, normal, smooth(blendTicks / COMBO_BLEND));
    }

    // ---- the vein's glow (plan 2 section 5: idle "tip glow in the selected accent, pulse 40 t"; charge "fast vein pulse") ------

    /** The tint index of the glowing vein's faces in the held models ({@code models/item/titan_spear_3d*.json}); no other face is tinted. */
    public static final int VEIN_TINT = 1;
    /** The vein's slow breath in hand, in ticks. */
    public static final float VEIN_IDLE_PERIOD = 40.0F;
    /** The vein's pulse once the draw has reached its minimum, in hertz (20 ticks a second): 1 Hz there, speeding up to 3 Hz at full charge (round 3 plan 3.2, {@code ChargeRing.veinHz}). */
    public static final float VEIN_HZ_MIN = 1.0F, VEIN_HZ_MAX = 3.0F;
    /** How far towards the accent the idle breath goes; the charged pulse swings between {@code VEIN_DRAWN_LOW} and the full accent. */
    public static final float VEIN_IDLE_DEPTH = 0.6F, VEIN_DRAWN_LOW = 0.35F;
    /** At the full accent the vein is also this much darker, so that a pale accent (the Volley's lilac) still pulses. */
    public static final float VEIN_DIM = 0.2F;

    /**
     * The tint (0xAARRGGBB, opaque) the item renderer multiplies the glowing vein by. White is the vein as painted; towards 1 of the
     * pulse it takes the hue of {@code accent} (the selected power's colour, scaled to full brightness: a multiply can only darken)
     * and is {@link #VEIN_DIM} darker. Idle ({@code useTicks < 0}): a breath from the painted vein to {@link #VEIN_IDLE_DEPTH} of the
     * accent and back every {@link #VEIN_IDLE_PERIOD} ticks of {@code time}. Drawn: the accent rises with the draw to the full accent
     * at {@code minCharge}, then pulses between it and {@link #VEIN_DRAWN_LOW}, at {@link #VEIN_HZ_MIN} hertz at first and faster as the charge
     * fills (the frequency is {@code 1 + 2 f}, {@code f} running from 0 at the minimum to 1 {@code span} ticks later: see {@link #veinPhase}).
     */
    public static int veinTint(int accent, float time, float useTicks, int minCharge, int span) {
        float w;
        if (useTicks < 0.0F) {
            w = VEIN_IDLE_DEPTH * (0.5F - 0.5F * Mth.cos(time * Mth.TWO_PI / VEIN_IDLE_PERIOD));
        } else {
            int min = Math.max(1, minCharge);
            w = useTicks <= min ? useTicks / min
                    : 1.0F - (1.0F - VEIN_DRAWN_LOW) * (0.5F - 0.5F * Mth.cos(veinPhase(useTicks - min, span)));
        }
        w = clamp01(w);
        float r = (accent >> 16) & 0xFF, g = (accent >> 8) & 0xFF, b = accent & 0xFF;
        float max = Math.max(1.0F, Math.max(r, Math.max(g, b)));
        float dim = 1.0F - VEIN_DIM * w;
        return 0xFF000000 | channel(r / max, w, dim) << 16 | channel(g / max, w, dim) << 8 | channel(b / max, w, dim);
    }

    /**
     * The pulse's phase, in radians, {@code tau} ticks after the minimum charge, for a charge that fills over {@code span} ticks. The frequency is
     * {@code VEIN_HZ_MIN + (VEIN_HZ_MAX - VEIN_HZ_MIN) f} with {@code f = tau / span} up to 1, so the phase is that frequency's integral (a
     * frequency that changed under a plain {@code cos(2 pi hz t)} would jump the colour): continuous, 0 at {@code tau} 0, and with the slope
     * {@code 2 pi hz / 20} at every tick.
     */
    public static float veinPhase(float tau, int span) {
        float s = Math.max(1, span);
        float t = Math.max(0.0F, tau);
        float integral = t <= s ? t * t / (2.0F * s) : s * 0.5F + (t - s);                // the integral of f
        return Mth.TWO_PI / 20.0F * (VEIN_HZ_MIN * t + (VEIN_HZ_MAX - VEIN_HZ_MIN) * integral);
    }

    private static int channel(float hue, float w, float dim) {
        return Math.round(255.0F * lerp(1.0F, hue, w) * dim) & 0xFF;
    }

    // ---- the local player's own sweep (plan 2 section 5, "Melee sweep") ---------------------------------------------------

    /**
     * How many client ticks after the local player's own sweep event the first frame of his swing may come and still be that sweep. The
     * event comes in the tick's key handling ({@code Minecraft.tick}: the keys, then the entities, then {@code ClientTickEvent.Post}),
     * the swing's progress stays 0 for the rest of that tick and first shows above 0 a tick later, so at 20 frames a second the first
     * frame is 2 ticks on, later when the frames lag. One swing (6 ticks) is the most: a swing first seen later is another one.
     */
    public static final int SWEEP_SEEN = 6;

    /** Whether the swing the local player is first seen making at client tick {@code now} is the sweep his event marked at {@code sweepAt} (below 0: none). */
    public static boolean ownSweep(long now, long sweepAt) {
        return sweepAt >= 0L && now >= sweepAt && now - sweepAt <= SWEEP_SEEN;
    }

    // ---- the melee swings (plan 2 section 5; p is vanilla's own 0..1 swing progress) --------------------------------------

    /** A melee swing: THRUST (a partial charge) or SWEEP (full charge, on the ground, not sprinting). Rest at p = 0 and p = 1. */
    public static void swing(Beat beat, float p, Pose out) {
        out.set(REST);
        float[] v = out.v;
        if (beat == Beat.SWEEP) {
            v[TX] = key(p, 0.0F, REST.v[TX], 0.15F, 0.15F, 0.55F, -0.25F, 1.0F, REST.v[TX]);
            v[RY] = key(p, 0.0F, 0.0F, 0.15F, 40.0F, 0.55F, -55.0F, 1.0F, 0.0F);
            v[RZ] = key(p, 0.0F, REST.v[RZ], 0.15F, REST.v[RZ], 0.55F, 25.0F, 1.0F, REST.v[RZ]);
            v[ARM_X] = key(p, 0.0F, REST.v[ARM_X], 0.2F, -1.5F, 0.6F, -1.5F, 1.0F, REST.v[ARM_X]);
            v[ARM_Y] = key(p, 0.0F, 0.0F, 0.2F, 0.9F, 0.55F, -0.9F, 1.0F, 0.0F);
            v[BODY_YAW] = key(p, 0.0F, 0.0F, 0.15F, 0.25F, 0.55F, -0.35F, 1.0F, 0.0F);
            v[WALK] = key(p, 0.0F, REST.v[WALK], 0.2F, 0.0F, 0.6F, 0.0F, 1.0F, REST.v[WALK]);
        } else {
            v[TZ] = key(p, 0.0F, 0.0F, 0.2F, 0.10F, 0.5F, -0.38F, 1.0F, 0.0F);
            v[TY] = key(p, 0.0F, REST.v[TY], 0.2F, REST.v[TY], 0.5F, REST.v[TY] + 0.07F, 1.0F, REST.v[TY]);
            v[RY] = key(p, 0.0F, 0.0F, 0.2F, 0.0F, 0.5F, -6.0F, 1.0F, 0.0F);
            v[ARM_X] = key(p, 0.0F, REST.v[ARM_X], 0.2F, -1.4F, 0.5F, -1.9F, 1.0F, REST.v[ARM_X]);
            v[WALK] = key(p, 0.0F, REST.v[WALK], 0.2F, 0.0F, 0.5F, 0.0F, 1.0F, REST.v[WALK]);
        }
    }

    // ---- the beats ------------------------------------------------------------------------------------------------------

    /**
     * How long past the server's own last tick a beat still waits for the packet that ends it (a chain let go, a slam landed). The
     * server sends neither when the holder dies, mounts or changes dimension in the middle of the use; then the beat ends here, and with it
     * the braced arm and a taut chain's camera shake.
     */
    public static final float LATE = 20.0F;

    /**
     * The tick a beat is over (the pose is {@link #rest()} again), or {@link Float#POSITIVE_INFINITY} while it still waits for
     * something (a chain whose hook tick is not known yet). {@code hook}, {@code impact} and {@code released} are tick offsets
     * from the beat's start, -1 for "not yet"; {@code variant} is the chain's mode (0 pull, 1 reel, 2 grapple, 3 miss) and a Dash's ticks (0: 5). A chain that is
     * never let go ends {@link #LATE} ticks after the longest hold the server allows, a slam that never lands as long after the dive's last
     * tick.
     */
    public static float end(Beat beat, int variant, float hook, float impact, float released) {
        return switch (beat) {
            case THRUST, SWEEP -> 1.0F;
            case THROW -> 12.0F;
            case CATCH -> 8.0F;
            case DASH -> dashTicks(variant) + 6.0F;
            case VOLLEY -> SpearMotion.waveTick(4) + 8.0F;
            case CHAIN -> released >= 0.0F ? released + 4.0F
                    : hook < 0.0F ? Float.POSITIVE_INFINITY
                    : variant == 3 ? hook + SpearMotion.MISS_RETRACT : hook + SpearMotion.GRAPPLE_TICKS + LATE;
            case SLAM -> impact >= 0.0F ? impact + 10.0F : SpearMotion.SLAM_DIVE_END + LATE;
        };
    }

    /**
     * The other arm's angle in third person ({@code channel} {@link #OFF_X} or {@link #OFF_Y}): {@code vanilla}, what the game's own pose
     * gives that arm, moved towards the beat's by {@link #OFF} (0 untouched, 1 the beat's). A weight, never a switch, so that the arm
     * does not snap when the beat lets it go.
     */
    public static float offArm(Pose p, int channel, float vanilla) {
        return lerp(vanilla, p.v[channel], clamp01(p.v[OFF]));
    }

    /**
     * Samples a beat {@code t} ticks after it began ({@code t} is the swing's 0..1 progress for THRUST and SWEEP). At {@code t = 0} it is
     * {@code from}, the pose the hand showed when the beat began (a normal release: the ability's charge pose with its tremble, see
     * {@link #drawOf}), so a release never jumps; after its end {@link #rest()}. {@code from} is read only and must not be {@code out}.
     */
    public static void beat(Beat beat, int variant, float t, float hook, float impact, float released, Pose from, Pose out) {
        switch (beat) {
            case THRUST, SWEEP -> swing(beat, t, out);
            case THROW -> throwBeat(t, from, out);
            case CATCH -> catchBeat(t, out);
            case DASH -> dash(t, variant, from, out);
            case VOLLEY -> volley(t, from, out);
            case CHAIN -> chain(variant, t, hook, released, from, out);
            case SLAM -> slam(t, impact, from, out);
        }
    }

    /** Everything towards rest: the pose of {@code from} moved by {@code u} (0 untouched, 1 rest). */
    private static void fade(Pose out, Pose from, float u) {
        blend(out, from, REST, smooth(u));
    }

    /** The tick a release has brought the raised arm ({@code ARM_Z}) down to rest by: the throw, the dash, the volley and the chain all key it from the pose at release to 0 by here. */
    static final float ARM_DOWN_TICKS = 3.0F;

    /**
     * The raised arm comes down to the forward arm of a release: {@code ARM_Y} and {@code ARM_Z} from the pose at release to rest in
     * {@link #ARM_DOWN_TICKS}, in a straight line (a soft start would bunch the turn into the middle ticks, and the blade, which the
     * throw's own arm swing turns as well, would move more than 60 degrees in one of them).
     */
    private static void armDown(float t, Pose from, float[] v) {
        v[ARM_Y] = key(t, true, 0.0F, from.v[ARM_Y], ARM_DOWN_TICKS, REST.v[ARM_Y]);
        v[ARM_Z] = key(t, true, 0.0F, from.v[ARM_Z], ARM_DOWN_TICKS, REST.v[ARM_Z]);
    }

    /** Rift Throw: the arm goes forward in 2 ticks (z to -0.45 ease-in, X to +10, a roll kick of 2 degrees), the body 10 forward in 3 and back by 11, rest by 12. */
    private static void throwBeat(float t, Pose from, Pose out) {
        out.set(REST);
        float[] v = out.v;
        float fwd = easeIn(t / 2.0F), back = smooth((t - 2.0F) / 10.0F);
        v[TX] = lerp(from.v[TX], REST.v[TX], smooth(t / 12.0F));
        v[TZ] = lerp(lerp(from.v[TZ], -0.45F, fwd), REST.v[TZ], back);
        v[TY] = lerp(from.v[TY], REST.v[TY], smooth(t / 12.0F));
        v[RX] = lerp(lerp(from.v[RX], 10.0F, fwd), REST.v[RX], back);
        v[RY] = lerp(from.v[RY], REST.v[RY], smooth(t / 12.0F));
        v[RZ] = lerp(from.v[RZ], REST.v[RZ], smooth(t / 12.0F)) + 2.0F * clamp01(t) * (1.0F - clamp01(t / 6.0F));
        v[ARM_X] = key(t, 0.0F, from.v[ARM_X], 2.0F, -1.2F, 10.0F, REST.v[ARM_X]);
        // the raised arm comes down in the swing: an overarm throw from up-and-out to forward, the blade forward all the way
        armDown(t, from, v);
        v[WALK] = key(t, 0.0F, from.v[WALK], 10.0F, REST.v[WALK]);
        float off = key(t, 0.0F, 1.0F, 4.0F, 0.0F);
        v[OFF] = from.v[OFF] * off;
        v[OFF_X] = from.v[OFF_X] * off;
        v[OFF_Y] = from.v[OFF_Y] * off;
        v[LEAN] = key(t, 0.0F, from.v[LEAN], 3.0F, 10.0F, 11.0F, 0.0F);
        if (t >= 12.0F) out.set(REST);
    }

    /** The spear comes home to the hand: it rises from y -0.25 (ease-out-back) over 4 ticks, the roll from -25, a dip of the camera of 1.5, the arm at -1.7 until it is idle by 8. */
    private static void catchBeat(float t, Pose out) {
        out.set(REST);
        float[] v = out.v;
        float u = easeOutBack(t / 4.0F);
        v[TY] = lerp(-0.25F, REST.v[TY], u);
        v[RZ] = lerp(-25.0F, REST.v[RZ], u);
        v[ARM_X] = key(t, 0.0F, -1.7F, 4.0F, -1.7F, 8.0F, REST.v[ARM_X]);
        v[WALK] = key(t, 0.0F, 0.0F, 4.0F, 0.0F, 8.0F, REST.v[WALK]);
        v[PITCH] = key(t, 0.0F, 0.0F, 1.0F, 1.5F, 5.0F, 0.0F);
        if (t >= 8.0F) out.set(REST);
    }

    /**
     * Void Dash: the crouch-coil of the charge, a stab at ticks 0-2 (z to -0.5) held with a tremble to the end of the dash, back to rest
     * 6 ticks later; the arm straight out (-1.5), the body 25 degrees forward by tick 1 and upright by 9, the camera up 2 degrees.
     */
    private static void dash(float t, int variant, Pose from, Pose out) {
        int dt = dashTicks(variant);
        fade(out, from, (t - dt) / 6.0F);
        float[] v = out.v;
        float hold = 1.0F - smooth((t - dt) / 6.0F);
        float stab = key(t, true, 0.0F, 0.0F, 2.0F, 1.0F);
        float shake = (t > 2.0F && t < dt + 1.0F ? 0.012F * Mth.sin(t * 5.0F) : 0.0F) * hold;
        v[TZ] = (lerp(from.v[TZ], -0.5F, stab) + shake) * hold + REST.v[TZ] * (1.0F - hold);
        v[TY] = lerp(from.v[TY], -0.02F, stab) * hold + REST.v[TY] * (1.0F - hold);
        v[RX] = lerp(from.v[RX], 4.0F, stab) * hold + REST.v[RX] * (1.0F - hold);
        // the arm goes out in as long as the raised arm comes down (3 ticks, not the stab's 2): from the raised arm's 0.35 the swing to -1.5
        // is 1.85 radians, and with the arm coming down at the same time 2 ticks would turn the blade over 60 degrees in a tick
        v[ARM_X] = key(t, true, 0.0F, from.v[ARM_X], ARM_DOWN_TICKS, -1.5F, dt + 0.0F, -1.5F, dt + 4.0F, REST.v[ARM_X]);
        armDown(t, from, v);
        v[WALK] = key(t, 0.0F, from.v[WALK], dt, 0.0F, dt + 4.0F, REST.v[WALK]);
        v[OFF] = key(t, 0.0F, from.v[OFF], 6.0F, 0.0F);
        v[LEAN] = key(t, 0.0F, from.v[LEAN], 1.0F, 25.0F, 9.0F, 0.0F);
        v[PITCH] = key(t, 0.0F, 0.0F, 1.0F, -2.0F, 10.0F, 0.0F);
    }

    /**
     * The ticks of a dash's beat: a Dash's {@code variant} is the ticks of its plan (round 3: a charged dash flies up to 10, the beat holds its
     * stab to the end of the dash and lets go 6 ticks later); 0 or less is the minimum charge's 5.
     */
    public static int dashTicks(int variant) {
        return variant > 0 ? variant : SpearMotion.DASH_TICKS;
    }

    /** A volley's thrust: 0 before it, 1 a tick in, back to 0 over the next three. */
    private static float pulse(float dt) {
        if (dt <= 0.0F) return 0.0F;
        if (dt <= 1.0F) return dt;
        return Math.max(0.0F, 1.0F - (dt - 1.0F) / 3.0F);
    }

    /**
     * Shard Volley: a thrust on each wave (z -0.25 in one tick and back over three, a recoil of X +4, the arm and the body pulsing, the
     * camera kicked up 0.8) on top of a slow return from the full draw to rest over 16 ticks.
     */
    private static void volley(float t, Pose from, Pose out) {
        float total = SpearMotion.waveTick(4) + 8.0F;
        fade(out, from, t / total);
        float sum = 0.0F;
        for (int s = 0; s <= 4; s += 2) sum += pulse(t - SpearMotion.waveTick(s));
        float[] v = out.v;
        v[TZ] += -0.25F * sum;
        v[RX] += 4.0F * sum;
        // 3 ticks to the thrust's arm, as the raised arm takes 3 to come down: from the raised arm's 0.35 the move to -1.5 is 1.85 radians
        v[ARM_X] = key(t, 0.0F, from.v[ARM_X], ARM_DOWN_TICKS, -1.5F, total - 4.0F, -1.5F, total, REST.v[ARM_X]) - 0.2F * sum;
        armDown(t, from, v);
        v[WALK] = key(t, 0.0F, from.v[WALK], total - 4.0F, 0.0F, total, REST.v[WALK]);
        v[OFF] = key(t, 0.0F, from.v[OFF], 6.0F, 0.0F);
        v[LEAN] += -3.0F * sum;
        v[PITCH] = -0.8F * sum;
        if (t >= total) out.set(REST);
    }

    /**
     * Void Chain: the draw-back of the charge, a whip thrust at ticks 0-2 (z to -0.3), held out while the chain flies; from the hook
     * tick on a pull is braced (X -20 with a 4 Hz tremble, the body 10 back), a reel or a grapple the same with the body 15 forward, and
     * a miss comes back in {@link SpearMotion#MISS_RETRACT} ticks. On release it snaps back to rest in 4. {@code hook} and
     * {@code released} are tick offsets, -1 for "not yet".
     */
    private static void chain(int variant, float t, float hook, float released, Pose from, Pose out) {
        // the pose the chain is in at tick s, before any release
        Pose held = new Pose();
        float s = released >= 0.0F ? Math.min(t, released) : t;
        chainHeld(variant, s, hook, from, held);
        if (released >= 0.0F && t > released) fadeFrom(out, held, (t - released) / 4.0F);
        else out.set(held);
    }

    private static void fadeFrom(Pose out, Pose from, float u) {
        blend(out, from, REST, smooth(u));
    }

    private static void chainHeld(int variant, float t, float hook, Pose from, Pose out) {
        out.set(from);
        float[] v = out.v;
        float whip = key(t, true, 0.0F, 0.0F, 2.0F, 1.0F);
        v[TZ] = lerp(from.v[TZ], -0.3F, whip);
        v[TY] = lerp(from.v[TY], 0.0F, whip);
        v[RX] = lerp(from.v[RX], -4.0F, whip);
        v[RY] = lerp(from.v[RY], 0.0F, whip);
        // out to the whip in the 3 ticks the raised arm comes down (not 2: see the dash)
        v[ARM_X] = lerp(from.v[ARM_X], -1.6F, key(t, true, 0.0F, 0.0F, ARM_DOWN_TICKS, 1.0F));
        armDown(t, from, v);
        float off = key(t, 0.0F, 1.0F, 3.0F, 0.0F);
        v[OFF] = from.v[OFF] * off;
        v[OFF_X] = from.v[OFF_X] * off;
        v[OFF_Y] = from.v[OFF_Y] * off;
        v[LEAN] = lerp(from.v[LEAN], 0.0F, whip);
        if (hook < 0.0F || t < hook) return;
        float since = t - hook;
        if (variant == 3) {
            // a miss: back to rest in the retract
            Pose whipped = new Pose().set(out);
            blend(out, whipped, REST, smooth(since / SpearMotion.MISS_RETRACT));
            return;
        }
        float brace = smooth(since / 2.0F);
        v[RX] = lerp(v[RX], -20.0F, brace);
        v[TZ] = lerp(v[TZ], -0.2F, brace);
        v[TX] += 0.012F * Mth.sin(since * Mth.TWO_PI * 4.0F / 20.0F) * brace;
        v[LEAN] = lerp(v[LEAN], variant == 0 ? -10.0F : 15.0F, smooth(since / 4.0F));
    }

    /**
     * Sky Slam: the overhead of the charge wound back to X -80 over the lift and the hang (ticks 0 to {@link SpearMotion#SLAM_HANG_END}),
     * a chop to X +30 over {@link SpearMotion#SLAM_DIVE_START} to +2 held point-down, and at the impact a dip of y -0.12 over 2 ticks and
     * a recovery over 8. The body leans back 15 in the hang and pitches forward 35 in the chop, a crouch at the impact; the camera is
     * kicked down 6 degrees at the impact and it is gone 10 ticks later. {@code impact} is a tick offset, -1 for "not yet".
     */
    private static void slam(float t, float impact, Pose from, Pose out) {
        float s = impact >= 0.0F ? Math.min(t, impact) : t;
        Pose held = new Pose();
        slamHeld(s, from, held);
        if (impact < 0.0F || t <= impact) {
            out.set(held);
            return;
        }
        float u = t - impact;
        Pose dip = new Pose().set(held);
        dip.v[TY] = -0.12F;
        dip.v[LEAN] = 20.0F;
        dip.v[PITCH] = held.v[PITCH];
        if (u < 2.0F) {
            blend(out, held, dip, smooth(u / 2.0F));
        } else {
            fadeFrom(out, dip, (u - 2.0F) / 8.0F);
            if (u >= 10.0F) out.set(REST);
        }
        // the camera kick: up in a tick, gone in ten
        out.v[PITCH] = u >= 10.0F ? 0.0F : u < 1.0F ? 6.0F * u : 6.0F * (float) Math.pow(1.0F - (u - 1.0F) / 9.0F, 2.0);
    }

    private static void slamHeld(float t, Pose from, Pose out) {
        out.set(from);
        float[] v = out.v;
        int hang = SpearMotion.SLAM_HANG_END, dive = SpearMotion.SLAM_DIVE_START;
        v[RX] = key(t, true, 0.0F, from.v[RX], hang, -80.0F, dive, -80.0F, dive + 2.0F, 30.0F);
        v[TY] = key(t, 0.0F, from.v[TY], dive, from.v[TY], dive + 2.0F, 0.05F);
        v[TZ] = key(t, 0.0F, from.v[TZ], dive, from.v[TZ], dive + 2.0F, -0.1F);
        v[ARM_X] = key(t, 0.0F, from.v[ARM_X], dive, from.v[ARM_X], dive + 3.0F, -1.0F);
        // the spear stays overhead through the lift, the hang and the leap (the arm held up and out), and comes down with the chop
        v[ARM_Z] = key(t, 0.0F, from.v[ARM_Z], dive, from.v[ARM_Z], dive + 3.0F, REST.v[ARM_Z]);
        v[OFF_X] = key(t, 0.0F, from.v[OFF_X], dive, from.v[OFF_X], dive + 3.0F, -1.0F);
        v[LEAN] = key(t, 0.0F, from.v[LEAN], hang, -15.0F, dive, -15.0F, dive + 2.0F, 35.0F);
        v[PITCH] = 0.0F;
    }
}
