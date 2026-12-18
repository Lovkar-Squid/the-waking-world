package me.lovkar.wakingworld.titanspear;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The server's store of the holders' charge reports (round 3 plan section 3.1). The client and the server count the ticks of a use apart,
 * so on a long charge they can be a tick or two off, and a 40-block dash would end in two different places. The client therefore says,
 * just before its release, how long it held ({@code SpearChargeReport}); the payload handler puts that here, and the item's release takes it
 * once and reconciles it with its own count ({@link SpearCharge#reconcile}).
 *
 * <p>One report per player, the newest; a report is used once and never older than {@link SpearCharge#REPORT_MAX_AGE} ticks. Cleared on a
 * new use, a logout, a death and when the server stops. Only the server thread touches it (the payload handlers run on the main thread).</p>
 */
public final class SpearChargeReports {
    private SpearChargeReports() {
    }

    private record Report(int held, long at) {
    }

    private static final Map<UUID, Report> REPORTS = new HashMap<>();

    /** What a release went by: the client's report (null when there was none fit to use) and the reconciled count. */
    public record Held(Integer report, int held) {
    }

    /** Test seam: the last {@link #reconcile} result, so a probe can see what a real release went by. */
    public static Held lastForTest;

    /** Keeps a report of {@code held} ticks made at game time {@code now}; it replaces any earlier one of this player. */
    public static void put(UUID id, int held, long now) {
        REPORTS.put(id, new Report(held, now));
    }

    /** Takes this player's report out of the store; returns it when it is at most {@link SpearCharge#REPORT_MAX_AGE} ticks old, else null. */
    public static Integer take(UUID id, long now) {
        Report r = REPORTS.remove(id);
        if (r == null || now < r.at() || now - r.at() > SpearCharge.REPORT_MAX_AGE) return null;
        return r.held();
    }

    /** The count a release goes by: the report taken now (if fit) reconciled with the server's own count. */
    public static Held reconcile(UUID id, int serverHeld, long now) {
        Integer report = take(id, now);
        Held h = new Held(report, SpearCharge.reconcile(report, 0, serverHeld));    // take has applied the age rule
        lastForTest = h;
        return h;
    }

    /** Drops this player's report (a new use, a logout, a death). */
    public static void forget(UUID id) {
        REPORTS.remove(id);
    }

    public static void clear() {
        REPORTS.clear();
        lastForTest = null;
    }

    /** How many reports are kept (test seam). */
    public static int size() {
        return REPORTS.size();
    }
}
