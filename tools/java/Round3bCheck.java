import me.lovkar.wakingworld.client.fx.effects.Afterimages;
import me.lovkar.wakingworld.client.spear.SpearPoses;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.WheelMath;
import net.minecraft.world.phys.Vec3;

/**
 * Round 3, chunk R3b (docs/PLAN-TITAN-SPEAR-3.md section 4.1 cases 3, 4, 5, 6, 7 and 17): the charge scales the Dash, the Chain, the Volley and
 * the Rift Throw, with no game: every number at f = 0 is round 2's, at f = 1 the plan's; the throw's gravity lands a level throw where it
 * is meant to; the dash's timeline, the volley's order, the fall protection until landing and the sag that keeps vanilla's floating check quiet
 * through the worst combo. HeadlessCheck's {@code round3b} calls {@link #run}.
 */
final class Round3bCheck {
    private Round3bCheck() {
    }

    private static void expect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("round 3 (R3b): " + what);
    }

    private static boolean near(double a, double b, double eps) {
        return Math.abs(a - b) <= eps;
    }

    static void run() {
        scaling();
        gravity();
        dashTimeline();
        sag();
        volley();
        dashFall();
        clientPure();
        System.out.println("round 3 (R3b): the charge scales the Dash, Chain, Volley and Rift; the gravity, the sag, the volley order and the fall protection hold OK");
    }

    // ---- case 3: the numbers at f = 0 and f = 1 ----------------------------------------------------------------------------------

    private static void scaling() {
        // f = 0 is round 2's numbers
        expect(SpearMotion.dashRange(0.0F, 40.0) == 8.0 && SpearMotion.dashSpeed(0.0F) == 1.6 && SpearMotion.dashTicks(8.0, 1.6) == 5
                && SpearMotion.dashRange(0.0F, 40.0) == SpearMotion.DASH_RANGE && SpearMotion.dashSpeed(0.0F) == SpearMotion.DASH_SPEED, "the dash at f = 0");
        expect(SpearMotion.chainRange(0.0F, 64.0) == 20.0 && SpearMotion.chainSpeed(0.0F) == 2.5 && SpearMotion.pullSpeedCap(0.0F) == 1.1 && SpearMotion.pullTicks(0.0F) == 12
                && SpearMotion.grappleSpeed(0.0F) == 1.2 && SpearMotion.grappleTicks(0.0F) == 24, "the chain at f = 0");
        expect(SpearMotion.volleys(0.0F, 4) == 1 && SpearMotion.volleyRange(0.0F, 60.0) == 20.0 && SpearMotion.shardLiveRange(20.0) == 30.0
                && SpearMotion.shardSpeed(0.0F) == 1.6 && SpearMotion.shardLiveRange(20.0) == SpearMotion.SHARD_LIVE_RANGE, "the volley at f = 0");
        expect(SpearMotion.riftSpeed(0.0F) == 2.5 && SpearMotion.riftGravity(0.0F, 150.0) == 0.05 && SpearMotion.riftMaxFlight(0.0F, 150.0) == 30
                && SpearMotion.riftPath(0.0F, 150.0) == 65.0, "the rift at f = 0");
        // f = 1 is the plan's
        expect(SpearMotion.dashRange(1.0F, 40.0) == 40.0 && SpearMotion.dashSpeed(1.0F) == 4.0 && SpearMotion.dashTicks(40.0, 4.0) == 10, "the dash at f = 1");
        expect(SpearMotion.chainRange(1.0F, 64.0) == 64.0 && SpearMotion.chainSpeed(1.0F) == 4.0 && SpearMotion.pullSpeedCap(1.0F) == 2.0 && SpearMotion.pullTicks(1.0F) == 34
                && SpearMotion.grappleSpeed(1.0F) == 2.0 && SpearMotion.grappleTicks(1.0F) == 36
                && SpearMotion.chainHookTick(64.0, SpearMotion.chainSpeed(1.0F)) == 16, "the chain at f = 1");
        expect(SpearMotion.volleys(1.0F, 4) == 4 && SpearMotion.volleyRange(1.0F, 60.0) == 60.0 && SpearMotion.shardLiveRange(60.0) == 90.0 && SpearMotion.shardSpeed(1.0F) == 3.2,
                "the volley at f = 1");
        expect(SpearMotion.riftSpeed(1.0F) == 4.0 && SpearMotion.riftMaxFlight(1.0F, 150.0) == 47, "the rift at f = 1");
        // the old overloads are the f = 0 ones
        expect(SpearMotion.chainHookTick(20.0) == SpearMotion.chainHookTick(20.0, 2.5) && SpearMotion.hitTick(4, 11.5) == SpearMotion.hitTick(4, 11.5, 1.6), "the old overloads equal the f = 0 ones");
        // the hit tick at both speeds: 44.8 blocks at 3.2 is 14 ticks, 2 for the leave
        expect(SpearMotion.hitTick(0, 44.8, 3.2) == 16 && SpearMotion.hitTick(8, 0.0, 3.2) == 10 && SpearMotion.hitTick(0, 4.4, 1.6) == 5, "hitTick at both speeds");
        // with the key set below 65 a full charge never opens sooner (in blocks) than a tap, and what it flies reaches it
        for (int i = 0; i <= 20; i++) {
            float f = i / 20.0F;
            double path = SpearMotion.riftPath(f, 30.0);
            expect(path >= SpearMotion.riftPath(0.0F, 30.0) && path == 65.0, "the path limit with a range key of 30 at f = " + f);
            int n = SpearMotion.riftMaxFlight(f, 150.0);
            expect(SpearMotion.riftSpeed(f) * (1.0 - Math.pow(0.99, n)) / 0.01 >= SpearMotion.riftPath(f, 150.0) - 1.0E-6, "the flight's ticks reach the path at f = " + f);
        }
        // every f in between is between the two ends
        for (int i = 0; i <= 20; i++) {
            float f = i / 20.0F;
            double r = SpearMotion.dashRange(f, 40.0);
            expect(r >= 8.0 && r <= 40.0 && SpearMotion.chainRange(f, 64.0) >= 20.0 && SpearMotion.chainRange(f, 64.0) <= 64.0, "ranges stay between their ends");
        }
    }

    // ---- case 4: the throw's gravity ----------------------------------------------------------------------------------------------

    private static void gravity() {
        double prev = Double.MAX_VALUE;
        for (int i = 0; i <= 20; i++) {
            float f = i / 20.0F;
            double g = SpearMotion.riftGravity(f, 150.0);
            expect(g < prev, "the gravity strictly decreases: f = " + f + ", " + g + " after " + prev);
            prev = g;
        }
        expect(near(SpearMotion.riftGravity(0.1F, 150.0), 0.0192, 0.0003) && near(SpearMotion.riftGravity(0.5F, 150.0), 0.00377, 0.00005)
                && near(SpearMotion.riftGravity(1.0F, 150.0), 0.00164, 0.00002), "the gravity at f = 0.1, 0.5 and 1 is the plan's");
        for (int i = 0; i <= 10; i++) {
            float f = i / 10.0F;
            double lands = SpearMotion.riftLanding(SpearMotion.riftSpeed(f), SpearMotion.riftGravity(f, 150.0));
            double want = 20.2 + (150.0 - 20.2) * f;
            expect(near(lands, want, 0.5), "a level throw lands within 0.5 of " + want + " at f = " + f + " (" + lands + ")");
        }
        // at f = 1 the path limit is reached within 150 +- 1 blocks in 47 ticks
        int n = SpearMotion.riftMaxFlight(1.0F, 150.0);
        double x = 0.0, v = SpearMotion.riftSpeed(1.0F);
        for (int t = 0; t < n; t++) {
            x += v;
            v *= 0.99;
        }
        expect(n == 47 && near(x, 150.0, 1.0), "at f = 1 the path limit is " + x + " blocks in " + n + " ticks");
        // the range key moves the gravity: a 100-block key lands a level full throw at 100
        double g100 = SpearMotion.riftGravity(1.0F, 100.0);
        expect(near(SpearMotion.riftLanding(4.0, g100), 100.0, 0.5) && g100 > SpearMotion.riftGravity(1.0F, 150.0), "the gravity follows the range key");
    }

    // ---- case 5: the dash's timeline ------------------------------------------------------------------------------------------------

    private static void dashTimeline() {
        for (float f : new float[] {0.0F, 0.5F, 1.0F}) {
            double range = SpearMotion.dashRange(f, 40.0), speed = SpearMotion.dashSpeed(f);
            int ticks = SpearMotion.dashTicks(range, speed);
            double sum = 0.0, peak = 0.0;
            for (int t = 1; t <= ticks; t++) {
                double s = SpearMotion.dashSpeed(t, range, range, speed, ticks);
                sum += s;
                peak = Math.max(peak, s);
            }
            expect(near(sum, range, 0.01) && peak <= 4.0 + 1.0E-9, "the dash's displacements sum to " + sum + " for a range of " + range + " (peak " + peak + ") at f = " + f);
            expect(SpearMotion.dashSpeed(ticks + 1, range, range, speed, ticks) == SpearMotion.DASH_EXIT_SPEED && SpearMotion.dashSpeed(ticks + 2, range, range, speed, ticks) == 0.0
                    && SpearMotion.dashSpeed(0, range, range, speed, ticks) == 0.0, "the exit tick coasts at 0.3 for a full plan at f = " + f);
            // a wall's clip: the sum is the clipped length and nothing is coasted out of
            double clipped = range - 1.0;
            double csum = 0.0;
            for (int t = 1; t <= ticks; t++) csum += SpearMotion.dashSpeed(t, clipped, range, speed, ticks);
            expect(near(csum, clipped, 0.01) && SpearMotion.dashSpeed(ticks + 1, clipped, range, speed, ticks) == 0.0, "a clipped plan sums to its length and does not coast at f = " + f);
            // the velocity is the plan's direction at that speed
            Vec3 dir = new Vec3(0.0, 0.5, Math.sqrt(0.75));
            Vec3 v = SpearMotion.dashVelocity(dir, 1, range, range, speed, ticks);
            expect(near(v.length(), Math.min(speed, range), 1.0E-9), "the velocity has the tick's speed");
        }
        // the f = 0 functions are the old ones
        for (int t = 0; t <= 7; t++) {
            expect(SpearMotion.dashSpeed(t, 8.0, 8.0, 1.6, 5) == SpearMotion.dashSpeed(t, 8.0) && SpearMotion.dashDistance(t, 8.0, 1.6, 5) == SpearMotion.dashDistance(t, 8.0),
                    "the scaled dash at f = 0 is round 2's at tick " + t);
        }
    }

    // ---- case 6: the anti-cheat simulation ------------------------------------------------------------------------------------------

    /** One player's vertical life under vanilla physics, with vanilla's floating counter and the client's sag on top. */
    private static final class Sim {
        double y, vy, lastDy, maxMove;
        boolean ground = true;
        int count, maxCount, ticks;
        int sags, forced, sagOnRising, landedAt = -1;

        /**
         * One client tick. {@code plan} is the y velocity a spear mode sets (null: vanilla's own, left from the last tick), {@code horizontal}
         * the horizontal blocks the same tick moves (for the longest-move check).
         */
        void tick(Double plan, double horizontal) {
            ticks++;
            double planned = plan != null ? plan : vy;
            boolean airborne = !ground;
            SpearMotion.Sag s = SpearMotion.sagCounter(count, airborne, lastDy, planned, true);
            count = s.count();
            maxCount = Math.max(maxCount, count);
            if (s.sag()) {
                sags++;
                if (count >= SpearMotion.SAG_FORCE) forced++;
                if (planned >= SpearMotion.SAG_RISING && count < SpearMotion.SAG_FORCE) sagOnRising++;
                planned = SpearMotion.SAG_VELOCITY;
            }
            maxMove = Math.max(maxMove, Math.sqrt(planned * planned + horizontal * horizontal));
            double dy = planned;
            y += dy;
            if (y <= 0.0) {
                dy = dy - y;                                                    // stopped by the ground
                y = 0.0;
                ground = true;
                if (landedAt < 0 && ticks > 1) landedAt = ticks;
                vy = 0.0;
            } else {
                ground = false;
                vy = (planned - 0.08) * 0.98;                                    // vanilla: the move, then gravity and drag
            }
            lastDy = dy;
        }
    }

    private static void sag() {
        // the pure rule
        expect(SpearMotion.sagCounter(59, true, 0.0, 0.0, true).equals(new SpearMotion.Sag(60, true)), "a count of 60 sags at a tick that is not rising");
        expect(SpearMotion.sagCounter(59, true, 0.0, 0.5, true).equals(new SpearMotion.Sag(60, false)), "a count of 60 does not sag a rising tick");
        expect(SpearMotion.sagCounter(58, true, 0.0, 0.0, true).equals(new SpearMotion.Sag(59, false)), "a count of 59 does not sag yet");
        expect(SpearMotion.sagCounter(75, true, 0.0, 2.0, true).equals(new SpearMotion.Sag(76, true)), "a count of 76 sags whatever the plan");
        expect(SpearMotion.sagCounter(70, true, 0.0, 0.0, false).equals(new SpearMotion.Sag(71, false)), "no sag with no spear mode");
        expect(SpearMotion.sagCounter(70, true, -0.0625, 0.0, true).equals(new SpearMotion.Sag(0, false)), "a dy below -0.03125 resets the counter");
        expect(SpearMotion.sagCounter(70, true, -0.03125, 5.0, true).count() == 71, "a dy of exactly -0.03125 still counts (vanilla's rule is >=)");
        expect(SpearMotion.sagCounter(70, false, 0.0, 0.0, true).equals(new SpearMotion.Sag(0, false)), "the ground resets the counter");

        // the worst combo: Slam lift and hang, a 2-tick charge gap, Dash f = 1 pitched 30 degrees up and its coast, a 2-tick gap, a Chain grapple
        // f = 1 for 36 ticks straight up, then the exit hop and the fall
        Sim s = new Sim();
        for (int t = 1; t <= SpearMotion.SLAM_LIFT_END; t++) s.tick(SpearMotion.SLAM_LIFT_SPEED, 0.2);
        for (int t = SpearMotion.SLAM_LIFT_END + 1; t <= SpearMotion.SLAM_HANG_END; t++) s.tick(0.0, 0.1);
        for (int i = 0; i < 2; i++) s.tick(null, 0.0);                           // the charge gap: vanilla's own motion
        Vec3 dir = SpearMotion.dashDirection(0.0F, -30.0F);
        double range = 40.0, speed = 4.0;
        int ticks = SpearMotion.dashTicks(range, speed);
        for (int t = 1; t <= ticks + 1; t++) {
            Vec3 v = SpearMotion.dashVelocity(dir, t, range, range, speed, ticks);
            s.tick(v.y, Math.sqrt(v.x * v.x + v.z * v.z));
        }
        for (int i = 0; i < 2; i++) s.tick(null, 0.0);
        for (int t = 1; t <= SpearMotion.grappleTicks(1.0F); t++) s.tick(SpearMotion.grappleVelocity(new Vec3(0, 0, 0), new Vec3(0, 200, 0), SpearMotion.grappleSpeed(1.0F)).y, 0.0);
        // the grapple's exit: half its velocity and the hop, then vanilla until he lands
        double hop = SpearMotion.grappleExit(new Vec3(0.0, SpearMotion.grappleSpeed(1.0F), 0.0), true).y;
        s.tick(hop, 0.0);
        for (int i = 0; i < 200 && !s.ground; i++) s.tick(null, 0.0);
        expect(s.ground, "the worst combo lands");
        expect(s.maxCount <= 79, "the floating counter never passes 79 (" + s.maxCount + ")");
        expect(s.forced == 0, "the forced sag (76) never triggers (" + s.forced + ")");
        expect(s.sagOnRising == 0, "no sag lands on a rising tick (" + s.sagOnRising + ")");
        expect(s.maxMove <= 4.0 + 1.0E-9, "no tick moves more than 4.0 blocks (" + s.maxMove + ")");
        // the worst combo stays well under vanilla's 80 on its own: it floats at most as long as the grapple and its hop
        expect(s.maxCount >= 36 && s.maxCount < SpearMotion.SAG_SOFT + 10, "the worst combo's counter reaches " + s.maxCount);

        // the rule does act when something hovers: 100 ticks of a hang sag once the counter reaches 60, and reset at once
        Sim hover = new Sim();
        hover.tick(0.5, 0.0);
        for (int t = 0; t < 100; t++) hover.tick(0.0, 0.0);
        expect(hover.sags >= 1 && hover.maxCount <= SpearMotion.SAG_SOFT && hover.forced == 0 && hover.sagOnRising == 0, "a hang sags at 60: " + hover.sags + " sags, counter up to " + hover.maxCount);
        // 90 rising ticks (never below 0.1, so the soft rule waits) are caught by the forced sag at 76, and never pass 79
        Sim climb = new Sim();
        for (int t = 0; t < 90; t++) climb.tick(0.3, 0.0);
        expect(climb.forced >= 1 && climb.maxCount <= 79 && climb.maxCount == SpearMotion.SAG_FORCE, "the forced sag at 76 catches a long climb: counter up to " + climb.maxCount);
        // and the sag does not touch a mode that is not active: the same hang with no spear mode floats on
        int count = 0;
        for (int t = 0; t < 100; t++) count = SpearMotion.sagCounter(count, true, 0.0, 0.0, false).count();
        expect(count == 100, "with no spear mode the counter is vanilla's alone");
    }

    // ---- case 7: the volley ---------------------------------------------------------------------------------------------------

    private static void volley() {
        float[] fs = {0.0F, 0.34F, 0.67F, 1.0F};
        int[] want = {1, 2, 3, 4};
        for (int i = 0; i < fs.length; i++) expect(SpearMotion.volleys(fs[i], 4) == want[i], "volleys at f = " + fs[i] + ": " + SpearMotion.volleys(fs[i], 4));
        expect(SpearMotion.volleys(1.0F, 6) == 6 && SpearMotion.volleys(1.0F, 1) == 1 && SpearMotion.volleys(0.5F, 1) == 1, "volleys for other keys");
        expect(SpearMotion.volleyStart(0) == 0 && SpearMotion.volleyStart(1) == 12 && SpearMotion.volleyStart(2) == 24 && SpearMotion.volleyStart(3) == 36, "the volleys start at 0, 12, 24, 36");
        // the cap of three to a target holds in every volley
        int[] one = SpearMotion.assign(5, 1), two = SpearMotion.assign(5, 2);
        expect(java.util.Arrays.equals(one, new int[] {0, 0, 0, -1, -1}) && java.util.Arrays.equals(two, new int[] {0, 1, 0, 1, 0}), "assign still caps three to a target");
        // the priority targets (tiers 0 and 1) take the shards first: a zombie in front of four sheep takes three, two sheep one each
        expect(java.util.Arrays.equals(SpearMotion.assign(5, 5, 1), new int[] {0, 0, 0, 1, 2}), "a zombie before four sheep takes the cap of three: "
                + java.util.Arrays.toString(SpearMotion.assign(5, 5, 1)));
        expect(java.util.Arrays.equals(SpearMotion.assign(5, 2, 1), new int[] {0, 0, 0, 1, 1}) && java.util.Arrays.equals(SpearMotion.assign(5, 4, 2), new int[] {0, 1, 0, 1, 0}),
                "two priority targets take all five; one takes three and the rest go round");
        for (int k = 0; k <= 5; k++) {
            expect(java.util.Arrays.equals(SpearMotion.assign(5, k, 0), SpearMotion.assign(5, k)) && java.util.Arrays.equals(SpearMotion.assign(5, k, k), SpearMotion.assign(5, k)),
                    "with no tier-2 target (or none of tiers 0-1) it is round 2's spread, k = " + k);
            for (int p = 0; p <= k; p++) {
                int[] got = SpearMotion.assign(5, k, p);
                int[] per = new int[Math.max(1, k)];
                for (int t : got) if (t >= 0) per[t]++;
                for (int c : per) expect(c <= SpearMotion.MAX_PER_TARGET, "the cap of three holds with a priority, k = " + k + ", p = " + p);
            }
        }
        // the order: the crosshair first, then what is after the holder, then the rest; nearest first inside a tier
        int[] order = SpearMotion.volleyOrder(new int[] {2, 1, 0, 1, 2}, new double[] {1.0, 5.0, 9.0, 3.0, 0.5});
        expect(java.util.Arrays.equals(order, new int[] {2, 3, 1, 4, 0}), "volleyOrder: tier 0 before 1 before 2, nearer first within a tier: " + java.util.Arrays.toString(order));
        int[] same = SpearMotion.volleyOrder(new int[] {2, 2, 2}, new double[] {4.0, 4.0, 4.0});
        expect(java.util.Arrays.equals(same, new int[] {0, 1, 2}) && SpearMotion.volleyOrder(new int[0], new double[0]).length == 0, "equal ones keep their place");
        expect(SpearMotion.LOS_CHECKS == 24 && SpearMotion.VOLLEY_GAP == 12, "the volley's constants");
    }

    // ---- case 17: the fall protection until landing ------------------------------------------------------------------------------------

    private static void dashFall() {
        expect(SpearMotion.noFall(0, 5, -1) && SpearMotion.noFall(5, 5, -1) && SpearMotion.noFall(125, 5, -1) && !SpearMotion.noFall(126, 5, -1), "noFall before a landing runs to the cap");
        expect(SpearMotion.noFall(38, 5, 38) && SpearMotion.noFall(40, 5, 38) && !SpearMotion.noFall(41, 5, 38), "noFall after a landing runs two ticks");
        expect(SpearMotion.NO_FALL_CAP == 120, "the cap is 120");
        // a full dash pitched 30 degrees up from flat ground: 10 ticks of 2.0 up, the 0.3 coast, then gravity 0.08 and drag 0.98
        Vec3 dir = SpearMotion.dashDirection(0.0F, -30.0F);
        double y = 0.0, vy = 0.0;
        int landed = -1;
        for (int t = 1; t <= 200 && landed < 0; t++) {
            double dy = t <= 11 ? SpearMotion.dashVelocity(dir, t, 40.0, 40.0, 4.0, 10).y : vy;
            y += dy;
            vy = (dy - 0.08) * 0.98;
            if (y <= 0.0 && t > 11) landed = t;
        }
        expect(landed > 26 && landed < 10 + SpearMotion.NO_FALL_CAP, "a full upward dash lands at tick " + landed + ", after round 2's tick 26 and before the cap");
        expect(SpearMotion.noFall(landed - 1, 10, -1) && SpearMotion.noFall(landed, 10, -1), "and is protected until it lands");
        // a full upward dash from the Slam's apex (lift 12 ticks at 0.55, the hang)
        y = 12 * SpearMotion.SLAM_LIFT_SPEED;
        vy = 0.0;
        int apexLanded = -1;
        for (int t = 1; t <= 200 && apexLanded < 0; t++) {
            double dy = t <= 11 ? SpearMotion.dashVelocity(dir, t, 40.0, 40.0, 4.0, 10).y : vy;
            y += dy;
            vy = (dy - 0.08) * 0.98;
            if (y <= 0.0 && t > 11) apexLanded = t;
        }
        expect(apexLanded > 0 && apexLanded < 10 + SpearMotion.NO_FALL_CAP, "from the slam's apex the dash lands at tick " + apexLanded + ", before the cap");
    }

    // ---- the client's pure parts -----------------------------------------------------------------------------------------------------------

    private static void clientPure() {
        // the afterimages: round 2's four, 1.6 apart at the minimum charge; up to twelve over a full dash, left as the dasher passes
        expect(Afterimages.ghostCount(8.0) == 5 && Afterimages.ghostCount(40.0) == 12 && Afterimages.ghostCount(3.0) == 4 && Afterimages.ghostCount(100.0) == 12, "the ghost count is clamp(round(length / 1.6), 4, 12)");
        expect(Afterimages.leftTick(1.6, 1.6) == 1 && Afterimages.leftTick(6.4, 1.6) == 4 && Afterimages.leftTick(3.33, 4.0) == 1 && Afterimages.leftTick(36.7, 4.0) == 10, "a ghost is left on the tick the dasher passes it");
        // the pose's beat lasts the dash and 6 ticks
        expect(SpearPoses.dashTicks(0) == 5 && SpearPoses.dashTicks(10) == 10 && SpearPoses.end(SpearPoses.Beat.DASH, 10, -1, -1, -1) == 16.0F
                && SpearPoses.end(SpearPoses.Beat.DASH, 0, -1, -1, -1) == 11.0F, "the dash beat lasts dashTicks + 6");
        // the dash's hit flash lasts the whole sweep and 2 ticks more: round 2's ticks 0-7 at the minimum charge, 0-12 at full
        expect(me.lovkar.wakingworld.client.fx.effects.DashFx.hitWindow(SpearMotion.DASH_TICKS) == 7 && me.lovkar.wakingworld.client.fx.effects.DashFx.hitWindow(0) == 7
                && me.lovkar.wakingworld.client.fx.effects.DashFx.hitWindow(SpearMotion.dashTicks(SpearMotion.dashRange(1.0F, 40.0), SpearMotion.dashSpeed(1.0F))) == 12,
                "the dash's hit flash window is dashTicks + 2, at least 7");
        // the wheel's reach
        int[] dash = WheelMath.reach(Ability.DASH, 40.0, 64.0, 60.0, 150.0), chain = WheelMath.reach(Ability.CHAIN, 40.0, 64.0, 60.0, 150.0);
        int[] volley = WheelMath.reach(Ability.VOLLEY, 40.0, 64.0, 60.0, 150.0), rift = WheelMath.reach(Ability.RIFT, 40.0, 64.0, 60.0, 150.0);
        expect(dash[0] == 8 && dash[1] == 40 && chain[0] == 20 && chain[1] == 64 && volley[0] == 20 && volley[1] == 60 && rift[0] == 20 && rift[1] == 150
                && WheelMath.reach(Ability.SLAM, 40.0, 64.0, 60.0, 150.0) == null, "the wheel's reach lines");
        footer();
    }

    /**
     * The wheel's extra lines stay on the screen and off the ring at the usual GUI sizes (the automatic GUI scale keeps a screen at least 320 x 240):
     * 1920 x 1080 is 480 x 270, 1366 x 768 is 455 x 256, 1280 x 720, 2560 x 1440 and 3840 x 2160 are 426 x 240, 1440 x 900 is 480 x 300,
     * 1920 x 1200 is 384 x 240, 1024 x 768 is 341 x 256, a 4:3 window is 320 x 240; at a GUI scale set lower, 1920 x 1080 is 640 x 360, 960 x 540
     * or itself. Under the ring they started at its middle + 110 whatever the screen: at 480 x 270 the third of four lines was cut at the bottom
     * edge and the fourth was off it.
     */
    private static void footer() {
        int[][] screens = {{480, 270}, {455, 256}, {426, 240}, {480, 300}, {384, 240}, {341, 256}, {320, 240}, {960, 540}, {640, 360}, {1920, 1080}};
        int ring = (int) Math.ceil(WheelMath.RING_OUTER) + 8;                       // the rim's 2 and a hovered slice's 6
        for (int[] s : screens) {
            int w = s[0], h = s[1], cx = w / 2, cy = h / 2;
            for (int lines = 1; lines <= 4; lines++) {
                int[] at = WheelMath.footer(w, h, lines);
                String where = w + " x " + h + " with " + lines + " lines";
                int top = at[1], bottom = at[1] + (lines - 1) * WheelMath.FOOTER_LINE + WheelMath.FOOTER_TEXT;
                expect(top >= 0 && bottom <= h - WheelMath.FOOTER_MARGIN, "the wheel's lines run off the screen at " + where + " (" + top + " to " + bottom + ")");
                expect(at[2] >= 1 && at[0] - at[2] / 2 >= 0 && at[0] + (at[2] + 1) / 2 <= w, "a wheel line is wider than the screen at " + where);
                // over the ring or over the hotbar (182 wide) only on a screen with no room for the column right of the ring
                boolean sideRoom = w - WheelMath.FOOTER_MARGIN - (cx + (int) Math.ceil(WheelMath.RING_OUTER) + WheelMath.FOOTER_GAP) >= WheelMath.FOOTER_SIDE_MIN;
                int lo = at[0] - at[2] / 2, hi = at[0] + (at[2] + 1) / 2;
                boolean overRing = top < cy + ring && bottom > cy - ring && lo < cx + ring && hi > cx - ring;
                boolean overHud = bottom > h - WheelMath.FOOTER_HUD && lo < cx + 91 && hi > cx - 91;
                expect(!overRing || !sideRoom, "the wheel's lines overlap the ring at " + where + " though there is room beside it");
                expect(!overHud || !sideRoom, "the wheel's lines run over the hotbar at " + where + " though there is room beside the ring");
            }
        }
        int[] hd = WheelMath.footer(480, 270, 4), low = WheelMath.footer(960, 540, 4), square = WheelMath.footer(320, 240, 4);
        expect(hd[0] > 240 && low[0] == 480 && low[1] == 270 + 110 && square[0] == 160, "where the wheel's lines go at 480 x 270, 960 x 540 and 320 x 240");
        try {
            String screen = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "spear", "SpearWheelScreen.java"));
            expect(screen.contains("WheelMath.footer(width, height,") && !screen.contains("RING_OUTER + 14"), "the wheel screen does not place its lines with WheelMath.footer");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3 (R3b): cannot read SpearWheelScreen.java", e);
        }
    }
}
