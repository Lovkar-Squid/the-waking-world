import me.lovkar.wakingworld.client.spear.ElementFx;
import me.lovkar.wakingworld.client.spear.SigilScreen;
import me.lovkar.wakingworld.titanspear.SpearCooldowns;
import me.lovkar.wakingworld.titanspear.SpearLifeSteal;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.sigil.SigilRite;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Round 3, chunk R3d (docs/PLAN-TITAN-SPEAR-3.md section 4.1 case 13): the relics with no game. Life steal's pure rules (the share, the cap's
 * window, the soul batches), the rite's offerings and relic bits, the Heart's cooldown cut, the relic colours, the relic glyph strip, the relic
 * sockets' place on the altar screen, and the source rules that keep the relics' writes and the Heart's gate in one place each.
 * HeadlessCheck's {@code round3d} calls {@link #run}.
 */
final class Round3dCheck {
    private Round3dCheck() {
    }

    private static void expect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("round 3 (R3d): " + what);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) <= 1.0E-4;
    }

    static void run() throws java.io.IOException {
        allow();
        window();
        forgetKeepsCap();
        batch();
        offerings();
        heartCut();
        colours();
        glyphs();
        sockets();
        relicClick();
        sources();
        System.out.println("round 3 (R3d): life steal's share, cap window and soul batches, the relic rites, the Heart's cut, the relic glyphs and sockets OK");
    }

    // ---- life steal: the share of one blow ---------------------------------------------------------------------------------

    private static void allow() {
        expect(near(SpearLifeSteal.allow(14F, 0.10, 0F, 0.0), 1.4), "14 lost at 0.10 with no cap heals 1.4");
        expect(near(SpearLifeSteal.allow(400F, 0.10, 1000F, 0.0), 40.0), "a cap of 0 is no cap, whatever the window used");
        expect(near(SpearLifeSteal.allow(20F, 0.1, 5.5F, 6.0), 0.5), "a cap of 6 with 5.5 used leaves 0.5");
        expect(SpearLifeSteal.allow(20F, 0.1, 6F, 6.0) == 0F && SpearLifeSteal.allow(20F, 0.1, 7F, 6.0) == 0F, "a full window heals nothing");
        expect(SpearLifeSteal.allow(Float.NaN, 0.1, 0F, 0.0) == 0F && SpearLifeSteal.allow(-3F, 0.1, 0F, 0.0) == 0F && SpearLifeSteal.allow(0F, 0.1, 0F, 0.0) == 0F,
                "no loss (NaN, negative, none) heals nothing");
        expect(SpearLifeSteal.allow(14F, 0.0, 0F, 0.0) == 0F && SpearLifeSteal.allow(14F, Double.NaN, 0F, 0.0) == 0F && SpearLifeSteal.allow(14F, -0.1, 0F, 0.0) == 0F,
                "no rate heals nothing");
    }

    // ---- life steal: the cap's fixed window ----------------------------------------------------------------------------------

    private static void window() {
        SpearLifeSteal.Window w = new SpearLifeSteal.Window();
        long t = 1000L;
        float total = 0F;
        for (int i = 0; i < 10; i++) total += w.take(SpearLifeSteal.allow(14F, 0.10, w.used(t + 4 * i), 6.0), 6.0, t + 4 * i);
        expect(near(total, 6.0) && near(w.used(t + 36), 6.0), "ten 1.4 grants in 40 ticks under a cap of 6 heal 6 in all, not " + total);
        expect(w.take(1.4F, 6.0, t + 39) == 0F, "the window is still full at anchor + 39");
        expect(near(w.take(1.4F, 6.0, t + SpearLifeSteal.CAP_WINDOW), 1.4) && near(w.used(t + 40), 1.4), "a fresh window at anchor + 40 grants 1.4 again");
        // the new window is anchored at its own first grant, not at the old window's end
        expect(w.take(5F, 6.0, t + 70) > 0F && w.take(1F, 6.0, t + 79) == 0F && near(w.take(1F, 6.0, t + 80), 1.0), "the next window starts at its own first grant");
        SpearLifeSteal.Window free = new SpearLifeSteal.Window();
        float all = 0F;
        for (int i = 0; i < 10; i++) all += free.take(1.4F, 0.0, t + i);
        expect(near(all, 14.0), "no cap: ten grants of 1.4 heal 14");
        expect(SpearLifeSteal.CAP_WINDOW == 40, "the cap's window is 40 ticks (2 seconds, the config's words)");
    }

    // ---- life steal: a portal, a death or a logout clears the souls, not the cap ----------------------------------------------

    @SuppressWarnings("unchecked")
    private static void forgetKeepsCap() {
        Map<UUID, SpearLifeSteal.Window> windows;
        try {
            Field f = SpearLifeSteal.class.getDeclaredField("WINDOWS");
            f.setAccessible(true);
            windows = (Map<UUID, SpearLifeSteal.Window>) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("round 3 (R3d): SpearLifeSteal keeps its cap windows in WINDOWS", e);
        }
        UUID holder = UUID.randomUUID();
        SpearLifeSteal.Window w = new SpearLifeSteal.Window();
        long t = 2000L;
        expect(near(w.take(6F, 6.0, t), 6.0), "a cap of 6 grants 6 at once");
        windows.put(holder, w);
        try {
            SpearLifeSteal.forget(holder);                     // what a dimension change (or a death, or a logout) calls
            expect(windows.get(holder) == w && near(w.used(t + 1), 6.0) && w.take(1.4F, 6.0, t + 1) == 0F,
                    "forget clears the souls and heals on their way, not the cap's window: a portal does not reset the cap");
            expect(!w.idle(t + SpearLifeSteal.CAP_WINDOW - 1) && w.idle(t + SpearLifeSteal.CAP_WINDOW), "the window idles (and tick drops it) once it has run out");
            expect(new SpearLifeSteal.Window().idle(t), "a window that never granted is idle");
        } finally {
            windows.remove(holder);
        }
    }

    // ---- life steal: one SOUL effect per batch ------------------------------------------------------------------------------

    private static void batch() {
        long t = 500L;
        SpearLifeSteal.SoulBatch b = new SpearLifeSteal.SoulBatch(t);
        for (int i = 0; i < 5; i++) expect(b.join(t + Math.min(i, 3), 100 + i, false, 1.4F), "hit " + i + " joins the batch opened at t");
        expect(b.drawnIds().length == 5 && b.drawnIds()[0] == 100 && b.drawnIds()[4] == 104, "five victims are drawn in the order they came");
        expect(b.join(t + 3, 105, false, 1.4F), "a sixth victim at t + 3 still joins");
        expect(b.drawnIds().length == SpearLifeSteal.DRAWN && near(b.sum(), 6 * 1.4), "the sixth heals but is not drawn");
        expect(!b.due(t + 3) && b.due(t + SpearLifeSteal.BATCH), "the batch is due BATCH ticks after it opened");
        expect(!b.join(t + 4, 106, true, 1.4F) && near(b.sum(), 6 * 1.4), "a hit at t + 4 opens a new batch");
        SpearLifeSteal.SoulBatch d = new SpearLifeSteal.SoulBatch(t);
        d.join(t, 7, false, 1.0F);
        d.join(t + 1, 8, false, 0.5F);
        d.join(t + 2, 7, true, 2.0F);
        expect(d.drawnIds().length == 2 && d.drawnKills()[0] == 1 && d.drawnKills()[1] == 0 && near(d.sum(), 3.5),
                "a victim hit twice is drawn once, its kill kept, both heals summed");
        expect(!new SpearLifeSteal.SoulBatch(t).join(t - 1, 1, false, 1F), "a hit before the batch opened does not join it");
        expect(SpearLifeSteal.BATCH == 4 && SpearLifeSteal.DELAY == 12 && SpearLifeSteal.DRAWN == 5 && SpearSkills.RELIC_MEMORY == 60,
                "the batch (4), the flight (12), the drawn souls (5) and the relic memory (60) are the plan's");
    }

    // ---- the rite's offerings ----------------------------------------------------------------------------------------------

    private static void offerings() {
        expect(SigilRite.OFFERINGS == 8 && SigilRite.FIRST_RELIC == 6, "eight offerings, the relics from 6");
        for (int o = 0; o < 6; o++) {
            SigilRite.State s = new SigilRite.State(o, Vec3.ZERO);
            expect(!s.isRelic() && s.relicBit() == 0 && s.offering() == o, "element " + o + " is no relic");
        }
        SigilRite.State v = new SigilRite.State(6, Vec3.ZERO), h = new SigilRite.State(7, Vec3.ZERO);
        expect(v.isRelic() && v.relicBit() == TitanSpearLedger.RELIC_VOID && h.isRelic() && h.relicBit() == TitanSpearLedger.RELIC_HEART,
                "6 binds the Void Sigil's bit, 7 the Heart's");
        expect(SigilRite.relicBit(8) == 0 && SigilRite.relicBit(-1) == 0, "no bit outside the offerings");
    }

    // ---- the Heart's cooldown cut, at the config's defaults ------------------------------------------------------------------

    private static void heartCut() throws java.io.IOException {
        String cfg = Files.readString(Paths.get("src", "me", "lovkar", "wakingworld", "WakingConfig.java"));
        int dual = defaultOf(cfg, "spearDualCooldownSeconds");
        for (String key : new String[]{"spearCooldown", "spearDashCooldown", "spearVolleyCooldown", "spearChainCooldown", "spearSlamCooldown"}) {
            int seconds = defaultOf(cfg, key);
            for (int base : new int[]{20 * seconds, 20 * (seconds + dual)}) {
                int plain = SpearCooldowns.ticks(base, false, 1.5, false, 0.25, false);
                int heart = SpearCooldowns.ticks(base, false, 1.5, true, 0.25, false);
                expect(plain == base && heart == (int) Math.round(base * 0.75), key + ": the Heart takes a quarter off " + base + " ticks (got " + heart + ")");
                expect(SpearCooldowns.ticks(base, false, 1.5, true, 0.0, false) == base, key + ": a cut of 0 takes nothing");
            }
        }
    }

    private static int defaultOf(String cfg, String key) {
        Matcher m = Pattern.compile("defineInRange\\(\"" + key + "\", (\\d+)").matcher(cfg);
        expect(m.find(), "WakingConfig defines " + key);
        return Integer.parseInt(m.group(1));
    }

    // ---- the relic colours ----------------------------------------------------------------------------------------------------

    private static void colours() {
        expect(ElementFx.colour(6) == 0x7A3CFF && ElementFx.colour(7) == 0xF0DCFF, "the Void Sigil is #7A3CFF, the Heart #F0DCFF");
        expect(ElementFx.whiteCore(7) && !ElementFx.whiteCore(6), "only the Heart has the white core");
        for (int e = 0; e < 6; e++) expect(!ElementFx.whiteCore(e) && ElementFx.colour(e) != 0xFFFFFF, "element " + e + " keeps its colour and no core");
        expect(ElementFx.COUNT == 6 && ElementFx.colour(8) == 0xFFFFFF && ElementFx.colour(-1) == 0xFFFFFF, "six elements; white outside the offerings");
    }

    // ---- the relic glyph strip ------------------------------------------------------------------------------------------------

    private static void glyphs() throws java.io.IOException {
        Path png = Paths.get("resources", "assets", "wakingworld", "textures", "gui", "spear", "relic_glyphs.png");
        expect(Files.isRegularFile(png), "gui/spear/relic_glyphs.png is there");
        java.awt.image.BufferedImage img;
        try (var in = Files.newInputStream(png)) {
            img = javax.imageio.ImageIO.read(in);
        }
        expect(img.getWidth() == 48 && img.getHeight() == 24 && img.getColorModel().hasAlpha(), "relic_glyphs is 48x24 with alpha");
        int cw = SigilScreen.RELIC_CELL_W, ch = SigilScreen.RELIC_CELL_H;
        expect(cw * 3 == 48 && ch * 2 == 24, "the screen's cell is a sixth of the strip");
        int[][] cells = new int[6][];
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 3; c++) {
                int[] px = img.getRGB(c * cw, r * ch, cw, ch, null, 0, cw);
                int seen = 0;
                for (int p : px) if ((p >>> 24) != 0) seen++;
                expect(seen > 0, "cell row " + r + " column " + c + " has pixels");
                cells[r * 3 + c] = px;
            }
        }
        for (int i = 0; i < 6; i++) {
            for (int j = i + 1; j < 6; j++) expect(!java.util.Arrays.equals(cells[i], cells[j]), "cells " + i + " and " + j + " differ");
        }
        String doc = Files.readString(Paths.get("docs", "FX-LOOK.md"));
        expect(doc.contains("`gui/spear/relic_glyphs`"), "docs/FX-LOOK.md lists gui/spear/relic_glyphs");
    }

    // ---- the relic sockets on the altar screen ----------------------------------------------------------------------------------

    private static void sockets() {
        int s = SigilScreen.SOCKET_SIZE;
        expect(SigilScreen.RELIC_VOID == 6 && SigilScreen.RELIC_HEART == 7 && SigilScreen.SOCKETS == 8, "socket 6 the Void Sigil, 7 the Heart");
        int[][] relic = {{SigilScreen.RELIC_VOID_X, SigilScreen.RELIC_Y}, {SigilScreen.RELIC_HEART_X, SigilScreen.RELIC_Y}};
        for (int[] r : relic) {
            int x0 = r[0] - s / 2, y0 = r[1] - s / 2;
            expect(x0 >= SigilScreen.STAGE_X + 2 && x0 + s <= SigilScreen.STAGE_X + SigilScreen.STAGE_W - 2 && y0 >= SigilScreen.STAGE_Y + 2,
                    "a relic socket at " + r[0] + "," + r[1] + " sits inside the stage's well");
            for (int e = 0; e < 6; e++) {
                double a = Math.toRadians(30 + 60 * e);
                int cx = (int) Math.round(SigilScreen.CENTRE_X + SigilScreen.SOCKET_RADIUS * Math.cos(a));
                int cy = (int) Math.round(SigilScreen.CENTRE_Y + SigilScreen.SOCKET_RADIUS * Math.sin(a));
                boolean apart = Math.abs(cx - r[0]) >= s || Math.abs(cy - r[1]) >= s;
                expect(apart, "the relic socket at " + r[0] + "," + r[1] + " overlaps element socket " + e);
            }
            // clear of the spear drawn at 4x over the plinth (64x64 from (CENTRE - 32, CENTRE - 38))
            expect(y0 + s <= SigilScreen.CENTRE_Y - 38.0 || x0 + s <= SigilScreen.CENTRE_X - 32.0 || x0 >= SigilScreen.CENTRE_X + 32.0,
                    "the relic socket at " + r[0] + "," + r[1] + " is clear of the spear");
        }
    }

    // ---- a click on a relic socket ------------------------------------------------------------------------------------------------

    private static void relicClick() throws java.io.IOException {
        // plan 3.7: "a click sends RelicBegin" - no confirm hold by default (the switch keeps the sigil's panel for the owner's look)
        expect(!SigilScreen.RELIC_HOLD_TO_CONFIRM, "a click on a carried relic sends RelicBegin at once, as plan 3.7 says");
        expect(SigilScreen.RelicClick.of(false, 1, false, SigilScreen.RELIC_HOLD_TO_CONFIRM) == SigilScreen.RelicClick.BEGIN,
                "a carried relic, a calm holder: the click begins the rite");
        expect(SigilScreen.RelicClick.of(false, 1, false, true) == SigilScreen.RelicClick.CONFIRM, "with the switch on, the click opens the confirm panel");
        expect(SigilScreen.RelicClick.of(true, 1, false, false) == SigilScreen.RelicClick.SHOW_BOUND
                && SigilScreen.RelicClick.of(true, 0, true, true) == SigilScreen.RelicClick.SHOW_BOUND, "a bound relic is only shown");
        expect(SigilScreen.RelicClick.of(false, 0, false, false) == SigilScreen.RelicClick.NOT_CARRIED
                && SigilScreen.RelicClick.of(false, 0, true, false) == SigilScreen.RelicClick.NOT_CARRIED, "a relic not carried says no_relic first");
        expect(SigilScreen.RelicClick.of(false, 2, true, false) == SigilScreen.RelicClick.RESTLESS, "a restless holder is refused, as for a sigil");
        String screen = src("client", "spear", "SigilScreen.java");
        int start = screen.indexOf("private void clickRelic(");
        int end = start < 0 ? -1 : screen.indexOf("\n    }\n", start);
        expect(start >= 0 && end > start, "SigilScreen.clickRelic is there");
        String body = screen.substring(start, end);
        expect(body.contains("RelicClick.of(") && body.contains("RELIC_HOLD_TO_CONFIRM") && body.contains("case BEGIN") && body.contains("offer(k)"),
                "clickRelic acts on RelicClick and its BEGIN offers the relic (RelicBegin)");
        expect(screen.contains("if (isRelic(e)) WakingNet.sendRelicBegin(e - RELIC_VOID);"), "offer sends RelicBegin for a relic socket");
    }

    // ---- the source rules ---------------------------------------------------------------------------------------------------------

    private static String src(String... parts) throws java.io.IOException {
        Path p = Paths.get("src", "me", "lovkar", "wakingworld");
        for (String part : parts) p = p.resolve(part);
        return Files.readString(p);
    }

    private static void sources() throws java.io.IOException {
        String steal = src("titanspear", "SpearLifeSteal.java");
        expect(!steal.contains("net.neoforged"), "SpearLifeSteal imports no NeoForge type (WakingWorld wires its events)");
        expect(steal.contains("TitanSpears.heartOn("), "life steal asks the one Heart gate");
        String item = src("item", "TitanSpearItem.java");
        expect(item.contains("SpearCooldowns.total(ability, cast.mask(), cast.over(), cast.heart(), miss)"), "the item's cooldown passes cast.over() (R3e) and cast.heart()");
        String altars = src("ritual", "SigilAltars.java");
        expect(altars.contains("case \"no_relic\" -> Component.translatable(\"chat.wakingworld.sigil.no_relic\", args)")
                && altars.contains("case \"no_relic\" -> \"chat.wakingworld.sigil.no_relic\""), "the altar says no_relic with chat.wakingworld.sigil.no_relic");
        String sessions = src("titanspear", "sigil", "SigilSessions.java");
        expect(sessions.contains("static String tryBeginRelic(") && sessions.contains("public static String beginRelic(")
                && sessions.contains("TitanSpears.bindRelic(server, copy, relic, p)"), "the sessions begin and commit relic rites");
        expect(!Pattern.compile("Element\\.byIndex\\((?:6|7|SigilRite\\.FIRST_RELIC)").matcher(sessions).find(), "no relic is read as an element");
        String spears = src("titanspear", "TitanSpears.java");
        int start = spears.indexOf("public static void bindRelic(");
        expect(start >= 0, "TitanSpears.bindRelic is there");
        int end = spears.indexOf("\n    }\n", start);
        expect(end > start, "bindRelic's body ends");
        int calls = 0;
        for (int i = spears.indexOf("setRelics("); i >= 0; i = spears.indexOf("setRelics(", i + 1)) {
            expect(i > start && i < end, "TitanSpears writes the relics only in bindRelic");
            calls++;
        }
        expect(calls >= 1, "bindRelic writes the relics");
        expect(spears.contains("public static boolean heartOn(int relics)"), "TitanSpears.heartOn is the Heart's gate");
        // elsewhere: no file but the ledger itself names setRelics( (the brief's own grep; the thrown spear's setter is carryRelics)
        try (var files = Files.walk(Paths.get("src"))) {
            for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String name = f.getFileName().toString();
                if (name.equals("TitanSpearLedger.java") || name.equals("TitanSpears.java")) continue;
                expect(!Files.readString(f).contains("setRelics("), name + " writes relics outside the ledger's one door");
            }
        }
        expect(src("item", "TitanSpearItem.java").contains("spear.carryRelics(TitanSpears.relicsOf(taken, "), "the throw hands the copy's relics to the thrown spear");
        String wiring = src("WakingWorld.java");
        expect(wiring.contains("SpearLifeSteal.pre(e.getEntity(), e.getSource())") && wiring.contains("SpearLifeSteal.post(e.getEntity())")
                && wiring.contains("SpearLifeSteal.tick(e.getServer())") && wiring.contains("SpearLifeSteal.clearAll()"), "WakingWorld wires life steal");
        String net = src("network", "WakingNet.java");
        expect(net.contains("SigilSessions.beginRelic(player, relic)"), "RelicBegin reaches the sessions");
    }
}
