import me.lovkar.wakingworld.body.ColossusBody;
import me.lovkar.wakingworld.client.spear.SpearPoses;
import me.lovkar.wakingworld.body.Palette;
import me.lovkar.wakingworld.body.PartDef;
import me.lovkar.wakingworld.titanspear.SpearRules.Held;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Boots the vanilla registries (no game) and builds bodies with real BlockStates - catches static-init and palette bugs. */
public class HeadlessCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (String name : Palette.presetNames()) {
            Palette p = Palette.preset(name);
            String wire = p.serialize();
            Palette back = Palette.parse(wire);
            if (!back.serialize().equals(wire)) throw new IllegalStateException("round trip failed for " + name);
            ColossusBody body = ColossusBody.build(p, 7, 40);
            int cores = 0;
            for (PartDef part : body.parts)
                for (int x = 0; x < part.sx; x++) for (int y = 0; y < part.sy; y++) for (int z = 0; z < part.sz; z++) {
                    var s = part.get(x, y, z);
                    if (s != null && s.getLightEmission() > 0) cores++;
                }
            System.out.println(name + ": kind=" + p.kind + " bar=" + p.barColor() + " parts=" + body.parts.size()
                    + " cells=" + body.totalCells() + " glowing=" + cores + " key=" + Long.toHexString(body.key()));
        }
        // hit boxes: sliced boxes should be much tighter than one box per part
        ColossusBody body = ColossusBody.build(Palette.STONE, 7, 40);
        double whole = 0, sliced = 0;
        for (PartDef part : body.parts) { var b = part.box(); whole += b.getXsize() * b.getYsize() * b.getZsize(); }
        for (ColossusBody.HitBox hb : body.hitBoxes()) { var b = hb.box(); sliced += b.getXsize() * b.getYsize() * b.getZsize(); }
        System.out.println("hit boxes: " + body.hitBoxes().size() + " boxes, volume " + (int) sliced + " vs " + (int) whole
                + " for whole parts (" + Math.round(100 * sliced / whole) + "%), cells " + body.totalCells());
        // a sampled-style palette through the wire format
        Palette custom = Palette.parse("terrain|minecraft:magma_block|minecraft:magma_block|minecraft:stone*50,minecraft:dirt*30,minecraft:grass_block*10");
        System.out.println("terrain: kind=" + custom.kind + " bar=" + custom.barColor() + " -> " + custom.serialize());
        checkPoseTransform(body);
        checkPosedBody(body);
        checkShelter();
        checkSpearRules();
        checkSpearAbilities();
        checkSpearMotion();
        checkSpearChainSlam();
        checkWheelMath();
        checkPendingPick();
        checkSpearPrice();
        checkScreenBackgrounds();
        checkSpearFxMath();
        checkSpearFxAssets();
        checkSpearFxPreview();
        checkSpearPoses();
        checkSpearFeel();
        checkSigilAltar();
        checkSigils();
        checkSigilClient();
        round3a1();
        round3a2();
        round3p();
        round3b();
        round3c();
        round3d();
        round3e();
        round3f();
        round3g();
        round3h();
        System.out.println("OK");
    }

    /**
     * The FX engine's numbers (plan 2 W8, SpearFxMath): the tear frames of the rift and of the dash, a sheet's frame range, the
     * quadratic curve's ends, the bolt's jitter, the ripple's size and strength, and the particle budget at each density.
     */
    private static void checkSpearFxMath() {
        int open = me.lovkar.wakingworld.entity.ThrownTitanSpear.OPEN_TICKS, burst = me.lovkar.wakingworld.entity.ThrownTitanSpear.RIFT_TICKS;
        int snap = me.lovkar.wakingworld.titanspear.SpearMotion.SNAP_TICK;
        // the rift's tear: 0-2 across the opening, 3-5 looping while it holds, 6 and then 7 from the burst
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(0, burst) == 0, "rift tear at rt 0 is not frame 0");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(open - 1, burst) == 2, "rift tear at the last opening tick is not frame 2");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(open, burst) == 3, "rift tear at OPEN_TICKS is not frame 3");
        java.util.Set<Integer> held = new java.util.TreeSet<>();
        for (int rt = open; rt < burst; rt++) {
            int f = me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(rt, burst);
            fxExpect(f >= 3 && f <= 5, "rift tear at rt " + rt + " is frame " + f + ", outside the hold loop 3-5");
            held.add(f);
        }
        fxExpect(held.size() == 3, "the rift tear's hold does not loop through 3-5: " + held);
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(burst, burst) == 6, "rift tear at the burst is not frame 6");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(burst + 2, burst) == 7, "rift tear two ticks after the burst is not frame 7");
        // the dash's tear: opens over ticks 0-3, holds, snaps 6 at the snap and 7 two ticks later
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(0) == 0, "dash tear at t0 is not frame 0");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(3) == 3, "dash tear at t3 is not frame 3");
        for (int t = 3; t < snap; t++) {
            int f = me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(t);
            fxExpect(f >= 3 && f <= 5, "dash tear at t" + t + " is frame " + f + ", outside the hold loop 3-5");
        }
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(snap) == 6, "dash tear at the snap is not frame 6");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(snap + 2) == 7, "dash tear two ticks after the snap is not frame 7");
        // a sheet's frame range
        float[] first = me.lovkar.wakingworld.titanspear.SpearFxMath.frameU(0, 8), last = me.lovkar.wakingworld.titanspear.SpearFxMath.frameU(7, 8);
        fxExpect(first[0] == 0.0F && first[1] == 0.125F, "frameU(0, 8) is " + java.util.Arrays.toString(first));
        fxExpect(last[0] == 0.875F && last[1] == 1.0F, "frameU(7, 8) is " + java.util.Arrays.toString(last));
        // the quadratic curve: its ends exactly, its middle the weighted mean
        double a = 1.5, c = 9.0, b = -4.25;
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.quadratic(a, c, b, 0.0) == a, "quadratic at 0 is not its start");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.quadratic(a, c, b, 1.0) == b, "quadratic at 1 is not its end");
        fxExpect(Math.abs(me.lovkar.wakingworld.titanspear.SpearFxMath.quadratic(a, c, b, 0.5) - (0.25 * a + 0.5 * c + 0.25 * b)) < 1.0E-12, "quadratic at 0.5 is off");
        // the bolt: ends still, at most 0.25 out, one shape per 2 ticks, the same for the same seed, another for another seed
        int segments = me.lovkar.wakingworld.titanspear.SpearFxMath.BOLT_SEGMENTS;
        boolean differ = false;
        for (long seed : new long[]{1L, 42L, -7L, 0x5EA4F0L}) {
            for (int age = 0; age < 40; age++) {
                for (int i = 0; i <= segments; i++) {
                    double o = me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(seed, age, i);
                    if (i == 0 || i == segments) fxExpect(o == 0.0, "bolt end " + i + " moves (" + o + ")");
                    fxExpect(Math.abs(o) <= 0.25, "bolt point " + i + " strays " + o);
                    fxExpect(o == me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(seed, age, i), "bolt offset is not the same for the same seed");
                    if (age % 2 == 0) {
                        fxExpect(o == me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(seed, age + 1, i), "bolt shape changes within its 2 ticks");
                    }
                    if (o != me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(seed + 1, age, i)) differ = true;
                }
            }
        }
        fxExpect(differ, "bolt offsets do not depend on the seed");
        // the ripple: from nothing to 0.6 of the screen in 10 ticks, at most 0.012 strong, and nothing after
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.rippleRadius(0.0) == 0.0, "ripple radius at age 0 is not 0");
        fxExpect(Math.abs(me.lovkar.wakingworld.titanspear.SpearFxMath.rippleRadius(10.0) - 0.6) < 1.0E-9, "ripple radius at age 10 is not 0.6");
        for (double age = 0.0; age <= 20.0; age += 0.25) {
            double amp = me.lovkar.wakingworld.titanspear.SpearFxMath.rippleAmp(age);
            fxExpect(amp >= 0.0 && amp <= 0.012, "ripple strength " + amp + " at age " + age);
            if (age >= me.lovkar.wakingworld.titanspear.SpearFxMath.RIPPLE_TICKS) fxExpect(amp == 0.0, "ripple still runs at age " + age);
        }
        // the budget at All, Decreased and Minimal
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.scaled(40, 1.0F) == 40, "budget at All is not 40");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.scaled(40, 0.5F) == 20, "budget at Decreased is not 20");
        fxExpect(me.lovkar.wakingworld.titanspear.SpearFxMath.scaled(40, 0.0F) == 0, "budget at Minimal is not 0");
        System.out.println("spear fx math: rift tear 0-2/3-5/6-7, dash tear snaps at " + snap + ", frames, quadratic, bolt jitter, ripple, budgets OK");
    }

    /**
     * The {@code /spearfx rift} preview (plan 2 W8, gate R2's way to look at Rift Throw). A loop or "all" makes the rift during a
     * client tick, after that tick's preview scripts have run, and the engine then ticks every live effect, the new one too: the
     * rift has to be seen already when it is made, or that tick drops it and every repeat shows nothing. Its flight then keeps it
     * alive tick by tick, its head where the script put it. RiftFx is a client class, but nothing it does in flight touches the client.
     */
    private static void checkSpearFxPreview() {
        net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(0.5, 65.6, 0.5), target = new net.minecraft.world.phys.Vec3(3.5, 64.0, 12.5);
        me.lovkar.wakingworld.client.fx.effects.RiftFx fx = me.lovkar.wakingworld.client.fx.effects.RiftFx.preview(0x5EA4F0L, target, from);
        fxExpect(fx.tick(), "a /spearfx rift made during a client tick is dropped by that same tick (a loop or 'all' shows no rift after the first)");
        int flight = Math.max(1, (int) Math.ceil(from.distanceTo(target) / me.lovkar.wakingworld.entity.ThrownTitanSpear.SPEED));
        for (int now = 0; now < flight; now++) {
            net.minecraft.world.phys.Vec3 at = from.lerp(target, (now + 1) / (double) flight);
            fx.observe(me.lovkar.wakingworld.entity.ThrownTitanSpear.State.FLYING, 0, target, at);
            fxExpect(fx.tick(), "the /spearfx rift is dropped in flight, " + now + " ticks after the throw");
            fxExpect(fx.centre().distanceTo(at) < 1.0E-9, "the /spearfx rift's head is not where its script put it");
        }
        System.out.println("spear fx preview: a rift made inside a client tick lives through that tick and its " + flight + " flight ticks OK");
    }

    /**
     * The FX engine's assets (plan 2 W8), read from resources/ as the game would: the four particle definitions list sprites that
     * exist (8, 4, 12 and 3), every smooth glow is the size of its pixel twin, the ripple shader names a vertex and a fragment
     * program that exist and declares Sampler0 and every uniform the client sets, and every lang key /spearfx answers with is there.
     */
    private static void checkSpearFxAssets() {
        java.nio.file.Path res = java.nio.file.Paths.get("resources", "assets", "wakingworld");
        try {
            String[][] particles = {{"void_mote", "8"}, {"spark", "4"}, {"flash", "12"}, {"shard", "3"}};
            for (String[] p : particles) {
                com.google.gson.JsonArray textures = fxJson(res.resolve("particles/" + p[0] + ".json")).getAsJsonArray("textures");
                fxExpect(textures != null && textures.size() == Integer.parseInt(p[1]), "particles/" + p[0] + ".json lists " + (textures == null ? 0 : textures.size())
                        + " sprites, not " + p[1]);
                // the particles pick a frame by its place in the list: frames in order, the flash's six pixel ones before its six smooth ones
                for (int i = 0; i < textures.size(); i++) {
                    String want = "wakingworld:" + (p[0].equals("flash") && i >= 6 ? "flash_smooth_" + (i - 6) : p[0] + "_" + i);
                    fxExpect(want.equals(textures.get(i).getAsString()), "particles/" + p[0] + ".json sprite " + i + " is " + textures.get(i).getAsString() + ", not " + want);
                }
                for (com.google.gson.JsonElement t : textures) {
                    String[] id = t.getAsString().split(":", 2);
                    java.nio.file.Path png = java.nio.file.Paths.get("resources", "assets", id[0], "textures", "particle", id[1] + ".png");
                    fxExpect(java.nio.file.Files.isRegularFile(png), "particles/" + p[0] + ".json lists " + t.getAsString() + ", which has no " + png);
                }
            }
            String[][] twins = {{"fx/spear/ribbon_void", "fx/spear/ribbon_void_smooth"}, {"fx/spear/glow_soft", "fx/spear/glow_soft_smooth"},
                    {"particle/flash_0", "particle/flash_smooth_0"}, {"particle/flash_1", "particle/flash_smooth_1"}, {"particle/flash_2", "particle/flash_smooth_2"},
                    {"particle/flash_3", "particle/flash_smooth_3"}, {"particle/flash_4", "particle/flash_smooth_4"}, {"particle/flash_5", "particle/flash_smooth_5"}};
            for (String[] t : twins) {
                int[] pixel = pngSize(res.resolve("textures/" + t[0] + ".png")), smooth = pngSize(res.resolve("textures/" + t[1] + ".png"));
                fxExpect(java.util.Arrays.equals(pixel, smooth), t[1] + " is " + java.util.Arrays.toString(smooth) + ", its pixel twin " + java.util.Arrays.toString(pixel));
            }
            com.google.gson.JsonObject shader = fxJson(res.resolve("shaders/core/spear_ripple.json"));
            for (String[] stage : new String[][]{{"vertex", ".vsh"}, {"fragment", ".fsh"}}) {
                String[] id = shader.get(stage[0]).getAsString().split(":", 2);
                fxExpect(id.length == 2, "spear_ripple.json's " + stage[0] + " has no namespace (vanilla would look for it in minecraft)");
                java.nio.file.Path program = java.nio.file.Paths.get("resources", "assets", id[0], "shaders", "core", id[1] + stage[1]);
                fxExpect(java.nio.file.Files.isRegularFile(program), "spear_ripple.json names " + program + ", which is not there");
            }
            java.util.Set<String> samplers = new java.util.HashSet<>(), uniforms = new java.util.HashSet<>();
            for (com.google.gson.JsonElement e : shader.getAsJsonArray("samplers")) samplers.add(e.getAsJsonObject().get("name").getAsString());
            for (com.google.gson.JsonElement e : shader.getAsJsonArray("uniforms")) uniforms.add(e.getAsJsonObject().get("name").getAsString());
            fxExpect(samplers.contains("Sampler0"), "spear_ripple.json declares no Sampler0");
            String fragment = java.nio.file.Files.readString(res.resolve("shaders/core/spear_ripple.fsh"));
            for (String u : me.lovkar.wakingworld.titanspear.SpearFxMath.RIPPLE_UNIFORMS) {
                fxExpect(uniforms.contains(u), "spear_ripple.json does not declare the uniform " + u + " the client sets");
                fxExpect(java.util.regex.Pattern.compile("uniform\\s+\\w+\\s+" + u + "\\s*;").matcher(fragment).find(), "spear_ripple.fsh does not declare " + u);
            }
            com.google.gson.JsonObject lang = fxJson(res.resolve("lang/en_us.json"));
            String command = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "fx", "SpearFxCommand.java"));
            java.util.regex.Matcher keys = java.util.regex.Pattern.compile("\"(commands\\.wakingworld\\.spearfx\\.[a-z_]+)\"").matcher(command);
            int found = 0;
            while (keys.find()) {
                found++;
                fxExpect(lang.has(keys.group(1)), "en_us.json has no " + keys.group(1) + " (a /spearfx line)");
            }
            fxExpect(found >= 3, "SpearFxCommand answers with only " + found + " lang keys");
            System.out.println("spear fx assets: 4 particle lists (8/4/12/3), " + twins.length + " smooth twins, ripple shader with "
                    + uniforms.size() + " uniforms, " + found + " /spearfx lang lines OK");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("spear fx assets: " + e, e);
        }
    }

    private static void fxExpect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("spear fx: " + what);
    }

    private static com.google.gson.JsonObject fxJson(java.nio.file.Path file) throws java.io.IOException {
        return com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file)).getAsJsonObject();
    }

    /** A PNG's width and height from its IHDR chunk. */
    private static int[] pngSize(java.nio.file.Path file) throws java.io.IOException {
        byte[] head = new byte[24];
        try (var in = java.nio.file.Files.newInputStream(file)) {
            if (in.readNBytes(head, 0, 24) != 24) throw new IllegalStateException("spear fx: " + file + " is not a PNG");
        }
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(head);
        if (b.getLong(0) != 0x89504E470D0A1A0AL) throw new IllegalStateException("spear fx: " + file + " is not a PNG");
        return new int[]{b.getInt(16), b.getInt(20)};
    }

    // ---- the spear's animation poses (plan 2 W9) ----------------------------------------------------------------------

    private static void poseExpect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("spear poses: " + what);
    }

    private static String poseDiff(SpearPoses.Pose a, SpearPoses.Pose b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < SpearPoses.CHANNELS; i++) {
            if (Math.abs(a.v[i] - b.v[i]) > 1.0E-3F) sb.append(" ch").append(i).append('=').append(a.v[i]).append(" vs ").append(b.v[i]);
        }
        return sb.toString();
    }

    /**
     * The pure pose tables of the animation chunk (SpearPoses): an ability's beat begins on its full charge pose and every beat ends on
     * the rest pose, nothing jumps (translation under 0.03 blocks and every angle under 4 degrees per step), the Slam's wind-back and chop
     * and the Dash's hold and the Volley's three thrusts are where the plan puts them, the camera's pitch kicks die away, and the charge
     * ramps from rest to its full pose; then the files the third-person pose needs: the enum extension, its link in neoforge.mods.toml,
     * the compiled class that holds the extension's field, and the model variants and their item-property overrides.
     */
    private static void checkSpearPoses() {
        SpearPoses.Pose rest = SpearPoses.rest();
        SpearPoses.Pose a = new SpearPoses.Pose(), b = new SpearPoses.Pose();
        SpearPoses.Pose fromSlam = new SpearPoses.Pose(), fromDash = new SpearPoses.Pose(), fromVolley = new SpearPoses.Pose(), fromChain = new SpearPoses.Pose();
        SpearPoses.settled(me.lovkar.wakingworld.titanspear.Ability.SLAM, fromSlam);
        SpearPoses.settled(me.lovkar.wakingworld.titanspear.Ability.DASH, fromDash);
        SpearPoses.settled(me.lovkar.wakingworld.titanspear.Ability.VOLLEY, fromVolley);
        SpearPoses.settled(me.lovkar.wakingworld.titanspear.Ability.CHAIN, fromChain);
        // the beats with their timings: {beat, variant, hook, impact, released}
        record Case(SpearPoses.Beat beat, int variant, float hook, float impact, float released,
                    me.lovkar.wakingworld.titanspear.Ability ability) {
        }
        var B = SpearPoses.Beat.values();
        var Ab = me.lovkar.wakingworld.titanspear.Ability.values();
        java.util.List<Case> cases = new java.util.ArrayList<>();
        cases.add(new Case(B[2], 0, -1, -1, -1, Ab[0]));                       // THROW
        cases.add(new Case(B[4], 0, -1, -1, -1, Ab[1]));                       // DASH
        cases.add(new Case(B[5], 0, -1, -1, -1, Ab[2]));                       // VOLLEY
        for (int mode = 0; mode < 3; mode++) cases.add(new Case(B[6], mode, 4, -1, 20, Ab[3]));   // CHAIN: pull, reel, grapple, then let go
        cases.add(new Case(B[6], 3, 4, -1, -1, Ab[3]));                        // CHAIN: a miss, back by itself
        cases.add(new Case(B[6], 3, 4, -1, 12, Ab[3]));                        // CHAIN: a miss let go early
        cases.add(new Case(B[7], 0, -1, 30, -1, Ab[4]));                       // SLAM: lands at 30
        cases.add(new Case(B[7], 0, -1, 19, -1, Ab[4]));                       // SLAM: lands the moment the chop ends
        int checked = 0;
        for (Case c : cases) {
            SpearPoses.Pose from = new SpearPoses.Pose();
            SpearPoses.settled(c.ability(), from);
            a.set(from);
            SpearPoses.beat(c.beat(), c.variant(), 0.0F, c.hook(), c.impact(), c.released(), from, b);
            poseExpect(a.near(b, 1.0E-3F), c.beat() + " " + c.variant() + " does not begin on the " + c.ability() + " charge pose:" + poseDiff(a, b));
            float end = SpearPoses.end(c.beat(), c.variant(), c.hook(), c.impact(), c.released());
            poseExpect(!Float.isInfinite(end) && end > 1.0F, c.beat() + " " + c.variant() + " has no end (" + end + ")");
            SpearPoses.beat(c.beat(), c.variant(), end, c.hook(), c.impact(), c.released(), from, b);
            poseExpect(rest.near(b, 1.0E-3F), c.beat() + " " + c.variant() + " is not at rest at its end (" + end + "):" + poseDiff(rest, b));
            // nothing jumps
            SpearPoses.beat(c.beat(), c.variant(), 0.0F, c.hook(), c.impact(), c.released(), from, a);
            for (float t = 0.05F; t <= end + 0.001F; t += 0.05F) {
                SpearPoses.beat(c.beat(), c.variant(), t, c.hook(), c.impact(), c.released(), from, b);
                poseJump(a, b, c.beat() + " " + c.variant() + " at " + t);
                a.set(b);
            }
            checked++;
        }
        // the catch begins low and ends at rest; the melee swings begin and end at rest and are smooth in their own progress
        SpearPoses.beat(B[3], 0, 8.0F, -1, -1, -1, rest, b);
        poseExpect(rest.near(b, 1.0E-3F), "the catch is not at rest at 8:" + poseDiff(rest, b));
        SpearPoses.beat(B[3], 0, 0.0F, -1, -1, -1, rest, a);
        for (float t = 0.05F; t <= 8.0F; t += 0.05F) {
            SpearPoses.beat(B[3], 0, t, -1, -1, -1, rest, b);
            poseJump(a, b, "CATCH at " + t);
            a.set(b);
        }
        for (int swing = 0; swing < 2; swing++) {
            var beat = B[swing];
            SpearPoses.swing(beat, 0.0F, a);
            poseExpect(rest.near(a, 1.0E-3F), beat + " does not begin at rest:" + poseDiff(rest, a));
            for (float p = 0.01F; p <= 1.0F + 1.0E-4F; p += 0.01F) {
                SpearPoses.swing(beat, p, b);
                poseJump(a, b, beat + " at p=" + p, 6.0F);
                a.set(b);
            }
            SpearPoses.swing(beat, 1.0F, b);
            poseExpect(rest.near(b, 1.0E-3F), beat + " does not end at rest:" + poseDiff(rest, b));
        }
        // the sweep is the one with the arm across the body and the body turned; the thrust is not
        SpearPoses.swing(B[1], 0.15F, a);
        SpearPoses.swing(B[0], 0.15F, b);
        poseExpect(Math.abs(a.v[SpearPoses.BODY_YAW]) > 0.05F && b.v[SpearPoses.BODY_YAW] == 0.0F,
                "a sweep turns the body and a thrust does not");
        // and the arm goes with the body (one sign, vanilla's: out to the right in the wind-up, across to the left in the slash)
        poseExpect(a.v[SpearPoses.ARM_Y] > 0.0F && a.v[SpearPoses.BODY_YAW] > 0.0F, "the sweep's wind-up does not turn the arm and the body the same way");
        SpearPoses.swing(B[1], 0.55F, a);
        poseExpect(a.v[SpearPoses.ARM_Y] < 0.0F && a.v[SpearPoses.BODY_YAW] < 0.0F, "the sweep's slash does not turn the arm and the body the same way");
        // a chain that is never let go and a slam that never lands still end (the server sends neither when the holder dies or mounts)
        float late = SpearPoses.end(B[6], 0, 4, -1, -1);
        poseExpect(!Float.isInfinite(late) && late <= 4 + me.lovkar.wakingworld.titanspear.SpearMotion.GRAPPLE_TICKS + SpearPoses.LATE,
                "a chain that is never let go has no end (" + late + ")");
        poseExpect(Float.isInfinite(SpearPoses.end(B[6], 0, -1, -1, -1)), "a chain ends before its hook tick is known");
        late = SpearPoses.end(B[7], 0, -1, -1, -1);
        poseExpect(!Float.isInfinite(late) && late <= me.lovkar.wakingworld.titanspear.SpearMotion.SLAM_DIVE_END + SpearPoses.LATE,
                "a slam that never lands has no end (" + late + ")");

        // Sky Slam: wound back to X -80 at the end of the hang, chopped to +30 two ticks into the dive
        SpearPoses.beat(B[7], 0, me.lovkar.wakingworld.titanspear.SpearMotion.SLAM_HANG_END, -1, -1, -1, fromSlam, a);
        poseExpect(Math.abs(a.v[SpearPoses.RX] + 80.0F) <= 1.0F, "the slam is not wound back to -80 at the end of the hang: " + a.v[SpearPoses.RX]);
        SpearPoses.beat(B[7], 0, me.lovkar.wakingworld.titanspear.SpearMotion.SLAM_DIVE_START + 2, -1, -1, -1, fromSlam, a);
        poseExpect(Math.abs(a.v[SpearPoses.RX] - 30.0F) <= 1.0F, "the slam's chop is not +30 two ticks into the dive: " + a.v[SpearPoses.RX]);
        // and its camera: nothing before the impact, a 6 degree kick a tick in, gone ten ticks later
        SpearPoses.beat(B[7], 0, 29.0F, -1, 30, -1, fromSlam, a);
        SpearPoses.beat(B[7], 0, 31.0F, -1, 30, -1, fromSlam, b);
        poseExpect(a.v[SpearPoses.PITCH] == 0.0F && Math.abs(b.v[SpearPoses.PITCH] - 6.0F) < 0.01F, "the slam's pitch kick is wrong");
        SpearPoses.beat(B[7], 0, 40.0F, -1, 30, -1, fromSlam, a);
        poseExpect(a.v[SpearPoses.PITCH] == 0.0F, "the slam's pitch kick is not gone 10 ticks after the impact");
        // Void Dash: the stab is held to the end of the dash, the camera is up 2 and comes back
        SpearPoses.beat(B[4], 0, me.lovkar.wakingworld.titanspear.SpearMotion.DASH_TICKS, -1, -1, -1, fromDash, a);
        poseExpect(a.v[SpearPoses.TZ] < -0.45F, "the dash's stab is not held to the end of the dash: tz " + a.v[SpearPoses.TZ]);
        SpearPoses.beat(B[4], 0, 1.0F, -1, -1, -1, fromDash, a);
        poseExpect(Math.abs(a.v[SpearPoses.PITCH] + 2.0F) < 0.01F && Math.abs(a.v[SpearPoses.LEAN] - 25.0F) < 0.01F,
                "the dash's camera kick or body lean at tick 1 is wrong");
        // Shard Volley: a thrust (a dip of z) right after each of the three waves
        for (int wave = 0; wave < 3; wave++) {
            int at = me.lovkar.wakingworld.titanspear.SpearMotion.waveTick(wave * 2);
            SpearPoses.beat(B[5], 0, at + 1.0F, -1, -1, -1, fromVolley, a);
            SpearPoses.beat(B[5], 0, at + 0.5F, -1, -1, -1, fromVolley, b);
            float before = b.v[SpearPoses.TZ];
            SpearPoses.beat(B[5], 0, at + 1.5F, -1, -1, -1, fromVolley, b);
            poseExpect(a.v[SpearPoses.TZ] < before && a.v[SpearPoses.TZ] < b.v[SpearPoses.TZ],
                    "the volley has no thrust after wave " + wave);
            poseExpect(a.v[SpearPoses.PITCH] < -0.7F, "the volley's camera kick after wave " + wave + " is " + a.v[SpearPoses.PITCH]);
        }
        SpearPoses.beat(B[5], 0, 14.0F, -1, -1, -1, fromVolley, a);
        poseExpect(a.v[SpearPoses.PITCH] == 0.0F, "the volley's camera kick is not gone 6 ticks after the last wave");
        // the chain: braced from the hook, forward-leaning for a grapple and back-leaning for a pull
        SpearPoses.beat(B[6], 0, 12.0F, 4, -1, -1, fromChain, a);
        SpearPoses.beat(B[6], 2, 12.0F, 4, -1, -1, fromChain, b);
        poseExpect(a.v[SpearPoses.LEAN] < 0.0F && b.v[SpearPoses.LEAN] > 0.0F
                && Math.abs(b.v[SpearPoses.RX] + 20.0F) < 1.0F, "the chain's pull and grapple do not brace and lean as the plan says");

        // the charge: rest at 0, the full pose from the ability's minimum on (a tremble of at most 0.012 blocks and 1 degree)
        for (me.lovkar.wakingworld.titanspear.Ability ability : Ab) {
            SpearPoses.charge(ability, 0.0F, a);
            poseExpect(rest.near(a, 1.0E-3F), ability + "'s charge does not begin at rest");
            for (float t = 0.05F; t <= 40.0F; t += 0.05F) {
                SpearPoses.charge(ability, t, b);
                poseJump(a, b, ability + "'s charge at " + t);
                a.set(b);
            }
            SpearPoses.charge(ability, 0.0F, a);
            SpearPoses.settled(ability, b);
            float last = 0.0F;
            for (float t = 0.0F; t <= 40.0F; t += 0.25F) {
                SpearPoses.charge(ability, t, a);
                for (int i = 0; t >= ability.minCharge() + 1 && i < SpearPoses.CHANNELS; i++) {
                    float tol = SpearPoses.BLOCKS[i] ? 0.0121F : SpearPoses.DEGREES[i] ? 1.0F : 1.0E-3F;
                    poseExpect(Math.abs(a.v[i] - b.v[i]) <= tol, ability + "'s charge is not at its full pose at " + t + " (channel " + i + ")");
                }
                // it never runs back before it is full (the pull-back only grows)
                float depth = a.v[SpearPoses.TZ];
                poseExpect(t > ability.minCharge() || depth >= last - 1.0E-4F || ability == me.lovkar.wakingworld.titanspear.Ability.DASH, ability + "'s charge steps back at " + t);
                last = depth;
            }
        }

        // the files: the enum extension, its link, the class that holds its field, the model variants
        try {
            com.google.gson.JsonObject ext = fxJson(java.nio.file.Paths.get("resources", "META-INF", "enumextensions.json"));
            com.google.gson.JsonArray entries = ext.getAsJsonArray("entries");
            poseExpect(entries != null && entries.size() == 1, "enumextensions.json has not exactly one entry");
            com.google.gson.JsonObject e = entries.get(0).getAsJsonObject();
            poseExpect("net/minecraft/client/model/HumanoidModel$ArmPose".equals(e.get("enum").getAsString()), "the extension is not for HumanoidModel$ArmPose");
            poseExpect("WAKINGWORLD_SPEAR_POSE".equals(e.get("name").getAsString()), "the extension's name is not WAKINGWORLD_SPEAR_POSE");
            poseExpect("(ZLnet/neoforged/neoforge/client/IArmPoseTransformer;)V".equals(e.get("constructor").getAsString()), "the extension's constructor is wrong");
            com.google.gson.JsonObject params = e.getAsJsonObject("parameters");
            poseExpect("me/lovkar/wakingworld/client/spear/SpearAnim".equals(params.get("class").getAsString()) && "SPEAR_POSE".equals(params.get("field").getAsString()),
                    "the extension's parameters do not name SpearAnim.SPEAR_POSE");
            java.nio.file.Path cls = java.nio.file.Paths.get("build", "me", "lovkar", "wakingworld", "client", "spear", "SpearAnim.class");
            poseExpect(java.nio.file.Files.isRegularFile(cls), "build/.../SpearAnim.class is missing (build first)");
            poseExpect(new String(java.nio.file.Files.readAllBytes(cls), java.nio.charset.StandardCharsets.ISO_8859_1).contains("SPEAR_POSE"), "SpearAnim.class has no SPEAR_POSE field");
            // the link sits in the [[mods]] table, before the first [[dependencies
            java.util.List<String> toml = java.nio.file.Files.readAllLines(java.nio.file.Paths.get("resources", "META-INF", "neoforge.mods.toml"));
            int mods = -1, deps = -1, link = -1;
            for (int i = 0; i < toml.size(); i++) {
                String line = toml.get(i).trim();
                if (line.equals("[[mods]]") && mods < 0) mods = i;
                if (line.startsWith("[[dependencies") && deps < 0) deps = i;
                if (line.equals("enumExtensions=\"META-INF/enumextensions.json\"")) link = i;
            }
            poseExpect(mods >= 0 && deps > mods && link > mods && link < deps, "neoforge.mods.toml does not link enumextensions.json inside [[mods]] (mods " + mods + ", link " + link + ", deps " + deps + ")");
            // the model variants: overrides ascend, are 0.25 x level, and every model and texture they reach is there
            com.google.gson.JsonObject model = fxJson(java.nio.file.Paths.get("resources", "assets", "wakingworld", "models", "item", "titan_spear.json"));
            com.google.gson.JsonArray overrides = model.getAsJsonArray("overrides");
            poseExpect(overrides != null && overrides.size() == 3, "titan_spear.json has not exactly three overrides (Awakening II to IV)");
            double previous = 0.25;
            for (int i = 0; i < overrides.size(); i++) {
                com.google.gson.JsonObject o = overrides.get(i).getAsJsonObject();
                double value = o.getAsJsonObject("predicate").get("wakingworld:awakening").getAsDouble();
                int level = i + 2;
                poseExpect(value > previous && Math.abs(value - 0.25 * level) < 1.0E-9, "override " + i + " is " + value + ", not " + 0.25 * level + " in ascending order");
                previous = value;
                String target = o.get("model").getAsString();
                poseExpect(target.equals("wakingworld:item/titan_spear_a" + level), "override " + i + " reaches " + target);
                com.google.gson.JsonObject variant = fxJson(java.nio.file.Paths.get("resources", "assets", "wakingworld", "models", "item", "titan_spear_a" + level + ".json"));
                String base = variant.getAsJsonObject("base").get("parent").getAsString();
                poseExpect(base.equals("wakingworld:item/titan_spear_3d_a" + level), "titan_spear_a" + level + ".json has the base " + base);
                com.google.gson.JsonObject solid = fxJson(java.nio.file.Paths.get("resources", "assets", "wakingworld", "models", "item", "titan_spear_3d_a" + level + ".json"));
                String tex = solid.getAsJsonObject("textures").get("0").getAsString();
                poseExpect(tex.equals("wakingworld:item/titan_spear_model_a" + level), "the model of level " + level + " paints with " + tex);
                java.nio.file.Path png = java.nio.file.Paths.get("resources", "assets", "wakingworld", "textures", "item", "titan_spear_model_a" + level + ".png");
                poseExpect(java.nio.file.Files.isRegularFile(png) && java.util.Arrays.equals(pngSize(png), new int[]{64, 64}), "the atlas of level " + level + " is missing or not 64x64");
            }
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("spear poses: " + ex, ex);
        }
        System.out.println("spear poses: " + checked + " timelines begin on their charge pose, end at rest and do not jump; slam, dash, volley, chain, charge, enum extension and model variants OK");
    }

    /**
     * Three things the pose tables alone do not show (W9 verify): the local player's sweep is still known when his swing first shows, in
     * the game's own tick order; the other arm is posed while the spear is drawn, though the game then calls only the using arm's pose;
     * and the vein's tint breathes at idle and pulses fast once a draw is full, on the held models' vein and nowhere else.
     */
    private static void checkSpearFeel() {
        // 1. Minecraft.tick (21.1.249): the keys (startAttack: Player.attack fires SweepAttackEvent, then swing() sets swingTime -1),
        // then the entities (baseTick: oAttackAnim = attackAnim; aiStep: updateSwingTime), then ClientTickEvent.Post, where SpearAnim's
        // counter goes up. A frame between ticks sees getAttackAnim(partial). The first frame with a progress above 0 decides.
        final int duration = 6;                                                      // getCurrentSwingDuration without Haste or Fatigue
        int frames = 0;
        for (float step : new float[]{1.0F / 6.0F, 0.5F, 1.0F, 2.5F, 4.0F}) {    // 120, 40, 20, 8 and 5 frames a second
            for (float phase = 0.0F; phase < 1.0F; phase += 0.125F) {
                long counter = 1000L, sweepAt = -1L;
                int swingTime = 0, ticksRun = 0;
                boolean swinging = false;
                float anim = 0.0F, oAnim = 0.0F;
                Boolean decided = null;
                for (float f = phase; f < 12.0F && decided == null; f += step) {
                    while (ticksRun <= (int) f) {
                        if (ticksRun == 0) {
                            sweepAt = counter;
                            swingTime = -1;
                            swinging = true;
                        }
                        oAnim = anim;
                        if (swinging) {
                            if (++swingTime >= duration) {
                                swingTime = 0;
                                swinging = false;
                            }
                        } else {
                            swingTime = 0;
                        }
                        anim = swingTime / (float) duration;
                        counter++;
                        ticksRun++;
                    }
                    float d = anim - oAnim;
                    if (d < 0.0F) d++;
                    float progress = oAnim + d * (f - (int) f);
                    if (progress > 0.0F && progress < 1.0F) decided = SpearPoses.ownSweep(counter, sweepAt);
                }
                poseExpect(Boolean.TRUE.equals(decided), "the local player's sweep is not known when his swing first shows (a frame every "
                        + step + " ticks, from " + phase + "): " + decided);
                frames++;
            }
        }
        poseExpect(!SpearPoses.ownSweep(1000L + SpearPoses.SWEEP_SEEN + 1, 1000L) && !SpearPoses.ownSweep(1000L, -1L) && !SpearPoses.ownSweep(999L, 1000L),
                "a swing long after the sweep, with no sweep, or before it counts as the sweep");

        // 2. The third-person arms as HumanoidModel.setupAnim (21.1.249) calls the transformer: an item in use, only the using arm;
        // otherwise both, the other arm first
        SpearPoses.Pose a = new SpearPoses.Pose();
        for (net.minecraft.world.entity.HumanoidArm main : net.minecraft.world.entity.HumanoidArm.values()) {
            for (me.lovkar.wakingworld.titanspear.Ability ability : new me.lovkar.wakingworld.titanspear.Ability[]{
                    me.lovkar.wakingworld.titanspear.Ability.RIFT, me.lovkar.wakingworld.titanspear.Ability.SLAM}) {
                SpearPoses.charge(ability, 30.0F, a);
                net.minecraft.client.model.geom.ModelPart[] drawn = arms();
                me.lovkar.wakingworld.client.spear.SpearRig.apply(drawn[0], drawn[1], drawn[2], main, main, true, true, a);
                int o = main == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : 0, m = 1 - o;
                float otherSide = o == 0 ? 1.0F : -1.0F;
                poseExpect(Math.abs(drawn[o].xRot - a.v[SpearPoses.OFF_X]) < 1.0E-4F && Math.abs(drawn[o].yRot + otherSide * a.v[SpearPoses.OFF_Y]) < 1.0E-4F,
                        ability + " drawn with the " + main + " hand: the other arm is not posed (xRot " + drawn[o].xRot + ", yRot " + drawn[o].yRot + ")");
                poseExpect(Math.abs(drawn[m].xRot - ((m == 0 ? 0.3F : -0.3F) * a.v[SpearPoses.WALK] + a.v[SpearPoses.ARM_X])) < 1.0E-4F,
                        ability + " drawn with the " + main + " hand: the main arm is not posed (xRot " + drawn[m].xRot + ")");
                // after the release the game calls both, the other arm first: the same angles, and the other arm posed once
                net.minecraft.client.model.geom.ModelPart[] free = arms();
                me.lovkar.wakingworld.client.spear.SpearRig.apply(free[0], free[1], free[2], main.getOpposite(), main, false, true, a);
                me.lovkar.wakingworld.client.spear.SpearRig.apply(free[0], free[1], free[2], main, main, false, true, a);
                for (int i = 0; i < 2; i++) {
                    poseExpect(Math.abs(free[i].xRot - drawn[i].xRot) < 1.0E-4F && Math.abs(free[i].yRot - drawn[i].yRot) < 1.0E-4F
                            && Math.abs(free[i].zRot - drawn[i].zRot) < 1.0E-4F, ability + " with the " + main + " hand: arm " + i + " differs in use and out of it");
                }
            }
            // the first instant of a draw (the other arm's weight 0) leaves the other arm as the game had it
            SpearPoses.charge(me.lovkar.wakingworld.titanspear.Ability.RIFT, 0.0F, a);
            net.minecraft.client.model.geom.ModelPart[] start = arms();
            me.lovkar.wakingworld.client.spear.SpearRig.apply(start[0], start[1], start[2], main, main, true, true, a);
            int o = main == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1 : 0;
            poseExpect(start[o].xRot == (o == 0 ? 0.3F : -0.3F) && start[o].yRot == 0.0F, "a draw's first instant moves the other arm");
        }

        // 3. The vein: opaque; idle as painted at the top of its breath and in the accent's hue at its depth, every 40 ticks; drawn, the
        // accent rises with the draw and then pulses, at 1 Hz at the minimum charge to 3 Hz at full (round 3 plan 3.2); never a jump
        final int white = 0xFFFFFFFF;
        poseExpect(SpearPoses.VEIN_IDLE_PERIOD == 40.0F && SpearPoses.VEIN_HZ_MIN == 1.0F && SpearPoses.VEIN_HZ_MAX == 3.0F,
                "the vein's idle period is not 40 ticks or its charged pulse not 1 to 3 Hz");
        int teal = 0x5CE1E6;
        poseExpect(SpearPoses.veinTint(teal, 0.0F, -1.0F, 0, 1) == white, "the idle vein is not as painted at the top of its breath");
        int deep = SpearPoses.veinTint(teal, 20.0F, -1.0F, 0, 1);
        poseExpect((deep >>> 24) == 0xFF && ((deep >> 8) & 0xFF) > ((deep >> 16) & 0xFF) + 40, "the idle vein does not take Void Dash's teal at its depth: " + Integer.toHexString(deep));
        for (me.lovkar.wakingworld.titanspear.Ability ability : me.lovkar.wakingworld.titanspear.Ability.values()) {
            int accent = ability.accent(), min = ability.minCharge(), span = 60 - min;
            poseExpect(SpearPoses.veinTint(accent, 0.0F, 0.0F, min, span) == white, ability + ": a draw does not begin on the painted vein");
            int full = SpearPoses.veinTint(accent, 0.0F, min, min, span);
            // the pulse swings from the full accent (at the minimum) back towards the painted vein within the first 1 Hz period (20 ticks)
            int brightest = full;
            for (float t = 0.0F; t <= 20.0F; t += 0.05F) {
                int v = SpearPoses.veinTint(accent, 0.0F, min + t, min, span);
                if (brightness(v) > brightness(brightest)) brightest = v;
            }
            poseExpect(full != white && brightness(brightest) > brightness(full) + 30, ability + ": no pulse once the draw is at its minimum ("
                    + Integer.toHexString(full) + ", " + Integer.toHexString(brightest) + ")");
            int prev = SpearPoses.veinTint(accent, 0.0F, -1.0F, 0, 1);
            for (float t = 0.0F; t <= 80.0F; t += 0.05F) {
                int idle = SpearPoses.veinTint(accent, t, -1.0F, 0, 1);
                poseExpect((idle >>> 24) == 0xFF && near(idle, SpearPoses.veinTint(accent, t + SpearPoses.VEIN_IDLE_PERIOD, -1.0F, 0, 1), 1),
                        ability + ": the idle vein is not opaque or does not repeat every 40 ticks at " + t);
                poseExpect(near(idle, prev, 8), ability + ": the idle vein jumps at " + t);
                prev = idle;
            }
            prev = white;
            for (float t = 0.0F; t <= 120.0F; t += 0.05F) {
                int drawn = SpearPoses.veinTint(accent, 0.0F, t, min, span);
                poseExpect(near(drawn, prev, 8), ability + ": the drawn vein jumps at " + t);
                prev = drawn;
            }
        }
        // the pulse's phase is the integral of its frequency: 1 Hz (2 pi / 20 a tick) at the minimum charge, 3 Hz from full charge on, continuous between
        for (int span : new int[]{14, 54, 100}) {
            final double slope = Math.PI * 2.0 / 20.0;
            poseExpect(SpearPoses.veinPhase(0.0F, span) == 0.0F, "the vein's phase is not 0 at the minimum charge");
            poseExpect(Math.abs((SpearPoses.veinPhase(0.001F, span) - SpearPoses.veinPhase(0.0F, span)) / 0.001F - slope) < 1.0E-3, "the vein does not pulse at 1 Hz at the minimum charge (span " + span + ")");
            poseExpect(Math.abs((SpearPoses.veinPhase(span + 10.001F, span) - SpearPoses.veinPhase(span + 10.0F, span)) / 0.001F - 3.0 * slope) < 2.0E-2,
                    "the vein does not pulse at 3 Hz from full charge on (span " + span + ")");
            float last = 0.0F;
            for (float t = 0.0F; t <= span + 30.0F; t += 0.25F) {
                float ph = SpearPoses.veinPhase(t, span);
                poseExpect(ph >= last && ph - last <= 0.25F * 3.0F * slope + 1.0E-3F, "the vein's phase jumps or runs backwards at " + t + " (span " + span + ")");
                last = ph;
            }
        }
        // the held models tint the vein's faces and nothing else; the inventory icon has one layer (item/generated tints layer N with N)
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("resources", "assets", "wakingworld", "models", "item");
            for (String name : new String[]{"titan_spear_3d", "titan_spear_3d_a2", "titan_spear_3d_a3", "titan_spear_3d_a4"}) {
                int veins = 0, inlays = 0;
                for (com.google.gson.JsonElement el : fxJson(dir.resolve(name + ".json")).getAsJsonArray("elements")) {
                    com.google.gson.JsonObject e = el.getAsJsonObject();
                    String part = e.get("name").getAsString();
                    boolean vein = "vein".equals(part);
                    // the six element inlays of the sigils (W11): inlay_<element> takes the tint index 2 + the element's place in Rites.LANDS
                    int land = part.startsWith("inlay_") ? java.util.Arrays.asList("stone", "earth", "sand", "ice", "sea", "grove").indexOf(part.substring(6)) : -1;
                    boolean inlay = land >= 0;
                    if (vein) veins++;
                    if (inlay) inlays++;
                    for (var face : e.getAsJsonObject("faces").entrySet()) {
                        com.google.gson.JsonObject f = face.getValue().getAsJsonObject();
                        int tint = f.has("tintindex") ? f.get("tintindex").getAsInt() : -1;
                        int want = vein ? SpearPoses.VEIN_TINT : inlay ? me.lovkar.wakingworld.client.TitanSpearClient.INLAY_TINT + land : -1;
                        poseExpect(tint == want, name + ": " + part + " " + face.getKey() + " has the tint index " + tint + ", not " + want);
                    }
                }
                poseExpect(veins == 1, name + " has " + veins + " vein elements");
                poseExpect(inlays == 6, name + " has " + inlays + " inlay elements");
            }
            com.google.gson.JsonObject gui = fxJson(dir.resolve("titan_spear_gui.json"));
            poseExpect(gui.getAsJsonObject("textures").keySet().equals(java.util.Set.of("layer0")), "the inventory icon has layers beyond layer0: " + gui.getAsJsonObject("textures").keySet());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("spear feel: " + ex, ex);
        }
        System.out.println("spear feel: own sweep known at its first frame (" + frames + " frame timings), the other arm posed while drawn, the vein breathes and pulses on the held models only");
    }

    /** A right arm, a left arm and a body as setupAnim leaves them before the arm poses: the walking swing on the arms (+0.3, -0.3). */
    private static net.minecraft.client.model.geom.ModelPart[] arms() {
        net.minecraft.client.model.geom.ModelPart[] parts = new net.minecraft.client.model.geom.ModelPart[3];
        for (int i = 0; i < 3; i++) parts[i] = new net.minecraft.client.model.geom.ModelPart(java.util.List.of(), java.util.Map.of());
        parts[0].xRot = 0.3F;
        parts[1].xRot = -0.3F;
        return parts;
    }

    private static int brightness(int argb) {
        return ((argb >> 16) & 0xFF) + ((argb >> 8) & 0xFF) + (argb & 0xFF);
    }

    private static boolean near(int x, int y, int tolerance) {
        for (int shift = 0; shift <= 24; shift += 8) if (Math.abs(((x >>> shift) & 0xFF) - ((y >>> shift) & 0xFF)) > tolerance) return false;
        return true;
    }

    /** Between two samples a step: translation under 0.03 blocks and every angle under 4 degrees. */
    private static void poseJump(SpearPoses.Pose a, SpearPoses.Pose b, String where) {
        poseJump(a, b, where, 4.0F);
    }

    /** The same with another limit for the angles: a melee swing is 6 ticks long, so a step of 0.01 of it is 0.06 ticks and gets 6 degrees. */
    private static void poseJump(SpearPoses.Pose a, SpearPoses.Pose b, String where, float maxDegrees) {
        for (int i = 0; i < SpearPoses.CHANNELS; i++) {
            float d = Math.abs(a.v[i] - b.v[i]);
            if (SpearPoses.BLOCKS[i]) poseExpect(d < 0.03F, where + ": channel " + i + " jumps " + d + " blocks");
            else if (SpearPoses.DEGREES[i]) poseExpect(d < maxDegrees, where + ": channel " + i + " jumps " + d + " degrees");
            else if (SpearPoses.RADIANS[i]) poseExpect(Math.toDegrees(d) < maxDegrees, where + ": channel " + i + " jumps " + Math.toDegrees(d) + " degrees");
        }
        // the other arm as the third-person transform draws it (SpearPoses.offArm): weighted by OFF, so it never snaps when the weight
        // lets it go, and the weight itself glides
        float w = Math.abs(a.v[SpearPoses.OFF] - b.v[SpearPoses.OFF]);
        poseExpect(w < 0.1F, where + ": the other arm's weight jumps " + w);
        for (int ch : new int[]{SpearPoses.OFF_X, SpearPoses.OFF_Y}) {
            double d = Math.toDegrees(Math.abs(SpearPoses.offArm(a, ch, 0.0F) - SpearPoses.offArm(b, ch, 0.0F)));
            poseExpect(d < maxDegrees, where + ": the other arm (channel " + ch + ") jumps " + d + " degrees");
        }
    }

    private static final String RENDER_DESC = "(Lnet/minecraft/client/gui/GuiGraphics;IIF)V";

    /**
     * Every screen of the mod blurs and dims the world once a frame. Screen.render (1.21.1) calls renderBackground and then draws the
     * widgets, so a render override that calls renderBackground itself and then super.render runs the blur and the dark gradient a second
     * time, over everything it drew in between: the hand-over screen's panel and lines (plan 2 section 9.1 step 3) came out dimmed and
     * blurred under sharp buttons. Read from the class files in the build, without loading them (no client classes in a headless run).
     */
    private static void checkScreenBackgrounds() {
        String anchor = "me/lovkar/wakingworld/client/spear/HandoverScreen.class";
        java.net.URL url = HeadlessCheck.class.getClassLoader().getResource(anchor);
        if (url == null || !"file".equals(url.getProtocol())) throw new IllegalStateException("screen backgrounds: " + anchor + " is not in a build folder: " + url);
        int screens = 0;
        java.util.List<String> twice = new java.util.ArrayList<>();
        try {
            java.nio.file.Path root = java.nio.file.Paths.get(url.toURI()).getParent().getParent().getParent();      // .../me/lovkar/wakingworld
            java.util.List<java.nio.file.Path> files;
            try (var walk = java.nio.file.Files.walk(root)) {
                files = walk.filter(p -> p.toString().endsWith(".class")).sorted().toList();
            }
            for (java.nio.file.Path file : files) {
                int calls = renderCalls(java.nio.file.Files.readAllBytes(file), file.getFileName().toString());
                if (calls < 0) continue;                                                     // no render(GuiGraphics, int, int, float) of its own
                screens++;
                if (calls == 3) twice.add(file.getFileName().toString());
            }
        } catch (java.io.IOException | java.net.URISyntaxException e) {
            throw new IllegalStateException("screen backgrounds: " + e, e);
        }
        if (!twice.isEmpty()) throw new IllegalStateException("screen backgrounds: render calls renderBackground and then super.render (a second blur over the screen) in " + twice);
        if (screens < 2) throw new IllegalStateException("screen backgrounds: only " + screens + " render methods found");
        System.out.println("screen backgrounds: " + screens + " render methods, none blurs and dims the world twice");
    }

    /**
     * What render(GuiGraphics, int, int, float) in one class file calls: -1 when the class has none, else bit 1 for renderBackground
     * with the same arguments (on this or on super) and bit 2 for super.render (invokespecial).
     */
    private static int renderCalls(byte[] bytes, String name) {
        java.nio.ByteBuffer in = java.nio.ByteBuffer.wrap(bytes);
        if (in.getInt() != 0xCAFEBABE) throw new IllegalStateException(name + ": not a class file");
        in.getInt();                                                                         // minor and major version
        int count = in.getShort() & 0xFFFF;
        String[] utf = new String[count];
        int[][] ref = new int[count][];
        for (int i = 1; i < count; i++) {
            int tag = in.get() & 0xFF;
            switch (tag) {
                case 1 -> {
                    byte[] s = new byte[in.getShort() & 0xFFFF];
                    in.get(s);
                    utf[i] = new String(s, java.nio.charset.StandardCharsets.UTF_8);
                }
                case 3, 4 -> in.getInt();
                case 5, 6 -> {
                    in.getLong();
                    i++;
                }
                case 7, 8, 16, 19, 20 -> in.getShort();
                case 9, 10, 11, 12, 17, 18 -> ref[i] = new int[]{in.getShort() & 0xFFFF, in.getShort() & 0xFFFF};
                case 15 -> {
                    in.get();
                    in.getShort();
                }
                default -> throw new IllegalStateException(name + ": constant pool tag " + tag);
            }
        }
        in.getShort();
        in.getShort();
        in.getShort();                                                                       // access, this, super
        int interfaces = in.getShort() & 0xFFFF;
        in.position(in.position() + 2 * interfaces);
        int fields = in.getShort() & 0xFFFF;
        for (int f = 0; f < fields; f++) {
            in.position(in.position() + 6);
            skipAttributes(in);
        }
        int methods = in.getShort() & 0xFFFF;
        for (int m = 0; m < methods; m++) {
            in.getShort();
            String method = utf[in.getShort() & 0xFFFF] + utf[in.getShort() & 0xFFFF];
            int attributes = in.getShort() & 0xFFFF;
            for (int a = 0; a < attributes; a++) {
                String attribute = utf[in.getShort() & 0xFFFF];
                int length = in.getInt();
                int end = in.position() + length;
                if (attribute.equals("Code") && method.equals("render" + RENDER_DESC)) {
                    in.getInt();                                                             // max stack, max locals
                    int start = in.position() + 4;
                    int stop = start + in.getInt();
                    int calls = 0;
                    for (int pc = start; pc < stop; ) {
                        int op = bytes[pc] & 0xFF;
                        if (op == 0xB6 || op == 0xB7) {                                      // invokevirtual, invokespecial
                            int[] nat = ref[ref[((bytes[pc + 1] & 0xFF) << 8) | (bytes[pc + 2] & 0xFF)][1]];
                            String called = utf[nat[0]] + utf[nat[1]];
                            if (called.equals("renderBackground" + RENDER_DESC)) calls |= 1;
                            if (op == 0xB7 && called.equals("render" + RENDER_DESC)) calls |= 2;
                        }
                        pc += opLength(bytes, pc, start);
                    }
                    return calls;
                }
                in.position(end);
            }
        }
        return -1;
    }

    private static void skipAttributes(java.nio.ByteBuffer in) {
        int attributes = in.getShort() & 0xFFFF;
        for (int a = 0; a < attributes; a++) {
            in.getShort();
            int length = in.getInt();
            in.position(in.position() + length);
        }
    }

    /** The length of the JVM instruction at {@code pc} (JVMS 6.5), {@code start} being the first byte of the code. */
    private static int opLength(byte[] code, int pc, int start) {
        int op = code[pc] & 0xFF;
        if (op == 0xAA || op == 0xAB) {                                                      // tableswitch, lookupswitch: padded to 4
            int p = pc + 1 + ((4 - (pc + 1 - start) % 4) % 4);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(code);
            if (op == 0xAA) {
                int low = b.getInt(p + 4), high = b.getInt(p + 8);
                return p - pc + 12 + 4 * (high - low + 1);
            }
            return p - pc + 8 + 8 * b.getInt(p + 4);
        }
        if (op == 0xC4) return (code[pc + 1] & 0xFF) == 0x84 ? 6 : 4;                         // wide
        if (op == 0x10 || op == 0x12 || op >= 0x15 && op <= 0x19 || op >= 0x36 && op <= 0x3A || op == 0xA9 || op == 0xBC) return 2;
        if (op == 0x11 || op == 0x13 || op == 0x14 || op == 0x84 || op >= 0x99 && op <= 0xA8 || op >= 0xB2 && op <= 0xB8
                || op == 0xBB || op == 0xBD || op == 0xC0 || op == 0xC1 || op == 0xC6 || op == 0xC7) return 3;
        if (op == 0xC5) return 4;
        if (op == 0xB9 || op == 0xBA || op == 0xC8 || op == 0xC9) return 5;
        return 1;
    }

    /**
     * The Titan's Void Spear without a game (titanspear.SpearRules): the Roman numerals on the copies, where the cap
     * applies (plan 2.7), and who wins (plan 2.4). The probe tools/titanspear covers the same on a server.
     */
    private static void checkSpearRules() {
        // numerals: every number 1-3999 goes out and comes back through a parser of our own, and no two look alike
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int n = 1; n <= 3999; n++) {
            String r = me.lovkar.wakingworld.titanspear.SpearRules.roman(n);
            if (parseRoman(r) != n) throw new IllegalStateException("roman(" + n + ") = " + r + " reads back as " + parseRoman(r));
            if (!seen.add(r)) throw new IllegalStateException("roman(" + n + ") = " + r + " twice");
        }
        String[] fixed = {"I", "II", "III", "IV", "V", "IX", "XIV", "XL", "XCIX", "CDXLIV", "MCMXCIX", "MMMCMXCIX"};
        int[] fixedN = {1, 2, 3, 4, 5, 9, 14, 40, 99, 444, 1999, 3999};
        for (int i = 0; i < fixed.length; i++) {
            String r = me.lovkar.wakingworld.titanspear.SpearRules.roman(fixedN[i]);
            if (!fixed[i].equals(r)) throw new IllegalStateException("roman(" + fixedN[i] + ") = " + r + ", not " + fixed[i]);
        }
        System.out.println("spear rules: roman 1-3999 round trip, roman(4) = " + me.lovkar.wakingworld.titanspear.SpearRules.roman(4));

        // where the cap applies: the table in plan 2.7
        String[] limitOn = {"dedicated", "dedicated", "always", "always", "never", "never"};
        boolean[] dedicated = {true, false, true, false, true, false};
        boolean[] want = {true, false, true, true, false, false};
        for (int i = 0; i < limitOn.length; i++) {
            boolean got = me.lovkar.wakingworld.titanspear.SpearRules.limited(dedicated[i], limitOn[i]);
            if (got != want[i]) {
                throw new IllegalStateException("limited(" + (dedicated[i] ? "dedicated" : "integrated") + ", " + limitOn[i] + ") = " + got);
            }
        }
        System.out.println("spear rules: limited table dedicated/integrated x dedicated/always/never OK");

        // who wins (a copy held at Awakening IV is "has one": it cannot awaken further)
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), c = new java.util.UUID(0, 3);
        java.util.Map<java.util.UUID, java.util.List<Held>> none = java.util.Map.of();
        java.util.Map<java.util.UUID, java.util.List<Held>> aIV = java.util.Map.of(a, java.util.List.of(held(1, 4)));
        spearCase("top wins", java.util.List.of(spear(a, 30, 5), spear(b, 50, 9), spear(c, 20, 1)), none, true, 0, 5, true, 0.10,
                "TOP", b, 0);
        spearCase("tie goes to the earlier first hit", java.util.List.of(spear(a, 40, 9), spear(b, 40, 3)), none, true, 0, 5, true, 0.10,
                "TOP", b, 0);
        spearCase("top has one: passes to #2 at a 10% share", java.util.List.of(spear(a, 90, 1), spear(b, 10, 2)), aIV,
                true, 1, 5, true, 0.10, "PASSED", b, 0);
        spearCase("top has one: #2 at 5% is not enough", java.util.List.of(spear(a, 95, 1), spear(b, 5, 2)), aIV,
                true, 1, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("top has one: passes over #2 who has one too, to #3", java.util.List.of(spear(a, 60, 1), spear(b, 25, 2), spear(c, 15, 3)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 4))), true, 2, 5, true, 0.10, "PASSED", c, 0);
        spearCase("top has one, pass-down off", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 1, 5, false, 0.10, "NOBODY", null, 0);
        spearCase("cap reached", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), none, true, 5, 5, true, 0.10,
                "ALL_CLAIMED", null, 0);
        spearCase("unlimited: top wins although top has one at IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                false, 5, 5, true, 0.10, "TOP", a, 0);
        spearCase("no damage at all", java.util.List.of(), none, true, 0, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("no damage, but a player in the map with 0", java.util.List.of(spear(a, 0, 1)), none, true, 0, 5, true, 0.10,
                "NOBODY", null, 0);

        // the awakening (plan 2 section 7.1): a counted player's copy below IV rises instead of a new copy
        spearCase("top below IV: his copy awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(2, 1))), true, 2, 5, true, 0.10, "TOP_UPGRADE", a, 2);
        spearCase("top at IV, #2 holds none: a new copy passes to #2", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 1, 5, true, 0.10, "PASSED", b, 0);
        spearCase("top at IV, #2 below IV: #2's copy awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(3, 2))), true, 3, 5, true, 0.10, "PASSED_UPGRADE", b, 3);
        spearCase("cap reached, #2 below IV: #2's copy still awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(5, 3))), true, 5, 5, true, 0.10, "PASSED_UPGRADE", b, 5);
        spearCase("cap reached, nobody below IV and #2 holds none", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 5, 5, true, 0.10, "ALL_CLAIMED", null, 0);
        spearCase("pass-down off, top at IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 1))), true, 2, 5, false, 0.10, "NOBODY", null, 0);
        spearCase("pass-down off, top below IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 3))), true, 1, 5, false, 0.10, "TOP_UPGRADE", a, 1);
        spearCase("top at IV, #2 below IV but under the minimum share", java.util.List.of(spear(a, 95, 1), spear(b, 5, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 1))), true, 2, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("unlimited: the lowest copy below IV awakens, a tie to the lowest number", java.util.List.of(spear(a, 70, 1)),
                java.util.Map.of(a, java.util.List.of(held(1, 3), held(2, 1), held(3, 1), held(4, 4))), false, 0, 5, true, 0.10, "TOP_UPGRADE", a, 2);
        spearCase("unlimited: every copy at IV, a new one", java.util.List.of(spear(a, 70, 1)),
                java.util.Map.of(a, java.util.List.of(held(1, 4), held(2, 4))), false, 0, 5, true, 0.10, "TOP", a, 0);
        Held target = me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of(held(4, 2), held(7, 1), held(3, 1)));
        if (target == null || target.n() != 3 || me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of(held(1, 4))) != null
                || me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of()) != null) {
            throw new IllegalStateException("spear rules: upgradeTarget picked " + target);
        }
        System.out.println("spear rules: upgradeTarget picks copy " + target.n() + " (lowest level, then lowest number), none at IV or empty");
    }

    /**
     * The spear's ability frame without a game (plan 2 sections 2.1, 2.2, 2.4): the ability table, the unlock masks of the four
     * Awakening levels, {@code SpearReady}'s cooldowns and lock through NBT and the wire, {@code SpearPower}'s defaults, and the
     * size of the largest {@code SpearFx} (a volley: five ids, five ticks).
     */
    private static void checkSpearAbilities() {
        me.lovkar.wakingworld.titanspear.Ability[] all = me.lovkar.wakingworld.titanspear.Ability.values();
        String[] ids = {"rift_throw", "void_dash", "shard_volley", "void_chain", "sky_slam"};
        int[] charge = {10, 6, 8, 6, 12}, seconds = {8, 6, 7, 8, 12}, awakening = {1, 1, 2, 3, 4}, accent = {0xB266FF, 0x5CE1E6, 0xE6D4FF, 0x6B2FD8, 0xB266FF};
        if (all.length != 5 || me.lovkar.wakingworld.titanspear.Ability.COUNT != 5) throw new IllegalStateException("five abilities, not " + all.length);
        for (int i = 0; i < 5; i++) {
            me.lovkar.wakingworld.titanspear.Ability a = all[i];
            if (a.index() != i || !ids[i].equals(a.id()) || a.minCharge() != charge[i] || a.defaultCooldownSeconds() != seconds[i]
                    || a.defaultCooldownTicks() != seconds[i] * 20 || a.awakening() != awakening[i] || a.accent() != accent[i]
                    || a.bit() != (1 << i) || me.lovkar.wakingworld.titanspear.Ability.byIndex(i) != a) {
                throw new IllegalStateException("ability " + i + " is not the plan's row: " + a);
            }
        }
        if (me.lovkar.wakingworld.titanspear.Ability.byIndex(-1) != null || me.lovkar.wakingworld.titanspear.Ability.byIndex(5) != null) {
            throw new IllegalStateException("byIndex answered for a number outside 0-4");
        }
        // the unlock order the owner chose: I = Rift + Dash, II + Volley, III + Chain, IV + Slam; levels outside 1-4 clamp
        int[] mask = {0b00011, 0b00111, 0b01111, 0b11111};
        for (int level = 1; level <= 4; level++) {
            if (me.lovkar.wakingworld.titanspear.Ability.maskForLevel(level) != mask[level - 1]) {
                throw new IllegalStateException("mask of Awakening " + level + " is " + me.lovkar.wakingworld.titanspear.Ability.maskForLevel(level));
            }
        }
        if (me.lovkar.wakingworld.titanspear.Ability.maskForLevel(0) != 0b00011 || me.lovkar.wakingworld.titanspear.Ability.maskForLevel(9) != 0b11111
                || me.lovkar.wakingworld.titanspear.Ability.fullMask() != 0b11111) {
            throw new IllegalStateException("the unlock masks do not clamp or the full mask is wrong");
        }
        // the next unlocked ability, wheel order, wrapping round
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        if (me.lovkar.wakingworld.titanspear.Ability.next(0b00011, rift) != dash || me.lovkar.wakingworld.titanspear.Ability.next(0b00011, dash) != rift
                || me.lovkar.wakingworld.titanspear.Ability.next(0b11111, me.lovkar.wakingworld.titanspear.Ability.SLAM) != rift
                || me.lovkar.wakingworld.titanspear.Ability.next(0b00001, rift) != rift) {
            throw new IllegalStateException("Ability.next goes the wrong way round");
        }
        System.out.println("spear abilities: table, unlock masks I-IV, next OK");

        // SpearReady: a use writes readyAt + cooldown and the 10-tick lock, and nothing else
        var ready = me.lovkar.wakingworld.titanspear.SpearReady.NONE;
        if (ready.readyAt().size() != 5 || ready.lockUntil() != 0) throw new IllegalStateException("NONE is not five zeros");
        long now = 1_000_000L;
        var used = ready.used(rift, now, 160);
        if (used.readyAt(rift) != now + 160 || used.lockUntil() != now + 10 || used.readyAt(dash) != 0) throw new IllegalStateException("used() wrote " + used);
        if (used.check(rift, now + 5) != me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY || used.check(dash, now + 5) != me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY) {
            throw new IllegalStateException("every ability waits out the global lock");
        }
        if (used.check(dash, now + 10) != me.lovkar.wakingworld.titanspear.SpearReady.Check.OK || used.check(rift, now + 10) != me.lovkar.wakingworld.titanspear.SpearReady.Check.COOLING) {
            throw new IllegalStateException("after the lock only the used ability cools");
        }
        if (used.check(rift, now + 160) != me.lovkar.wakingworld.titanspear.SpearReady.Check.OK || used.remaining(rift, now + 100) != 60 || used.remaining(rift, now + 200) != 0) {
            throw new IllegalStateException("remaining() or the end of the cooldown is wrong");
        }
        // a stamp from a clock far ahead (a spear carried from another world) is expired, not a cooldown of days
        if (ready.withReadyAt(rift, now + 1_000_000L).remaining(rift, now) != 0 || ready.withLock(now + 1_000L).lockLeft(now) != 0) {
            throw new IllegalStateException("a stamp from another clock must count as expired");
        }
        // the edge: the largest legal cooldown (a two-element Slam at both config maxima, 120 + 10 s) still cools to its last tick;
        // one tick beyond it is from another clock
        var slam = me.lovkar.wakingworld.titanspear.Ability.SLAM;
        long maxTicks = me.lovkar.wakingworld.titanspear.SpearReady.MAX_COOLDOWN_TICKS;
        int longest = me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0b11,
                me.lovkar.wakingworld.titanspear.SpearReady.MAX_ABILITY_COOLDOWN_SECONDS * 20, me.lovkar.wakingworld.titanspear.SpearReady.MAX_DUAL_SURCHARGE_SECONDS);
        var atMax = ready.used(slam, now, longest);
        if (longest != 2600 || maxTicks != 2600 || atMax.remaining(slam, now) != 2600 || atMax.remaining(slam, now + 11) != 2589
                || atMax.check(slam, now + 11) != me.lovkar.wakingworld.titanspear.SpearReady.Check.COOLING
                || atMax.remaining(slam, now + 2599) != 1 || atMax.check(slam, now + 2600) != me.lovkar.wakingworld.titanspear.SpearReady.Check.OK) {
            throw new IllegalStateException("the longest legal cooldown (" + longest + " ticks) must cool to its end, MAX_COOLDOWN_TICKS " + maxTicks
                    + ", left after 11 ticks " + atMax.remaining(slam, now + 11));
        }
        if (ready.withReadyAt(slam, now + maxTicks + 1).remaining(slam, now) != 0) {
            throw new IllegalStateException("a stamp one tick beyond the longest legal cooldown must count as expired");
        }
        if (new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(5L, 6L, 7L, 8L, 9L, 10L, 11L), 3L).readyAt().size() != 5
                || new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(5L), 3L).readyAt(me.lovkar.wakingworld.titanspear.Ability.SLAM) != 0) {
            throw new IllegalStateException("a list of the wrong length must be made five long");
        }
        // through NBT and through the wire
        var nbt = me.lovkar.wakingworld.titanspear.SpearReady.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, used).getOrThrow();
        var fromNbt = me.lovkar.wakingworld.titanspear.SpearReady.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow();
        if (!used.equals(fromNbt)) throw new IllegalStateException("SpearReady lost something through NBT: " + fromNbt);
        io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.encode(wire, used);
        if (!used.equals(me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.decode(wire)) || wire.isReadable()) {
            throw new IllegalStateException("SpearReady lost something on the wire");
        }
        System.out.println("spear abilities: SpearReady use, lock, clock guard, NBT and wire OK");

        // SpearPower: the two defaults of plan 2.2, and a round trip with a holder
        var marked = me.lovkar.wakingworld.titanspear.SpearPower.MARKED;
        var unmarked = me.lovkar.wakingworld.titanspear.SpearPower.UNMARKED;
        if (marked.level() != 1 || marked.unlocked() != 0b00011 || !marked.has(rift) || !marked.has(dash)
                || marked.has(me.lovkar.wakingworld.titanspear.Ability.VOLLEY)) throw new IllegalStateException("a marked spear starts at I with Rift and Dash");
        if (unmarked.level() != 4 || unmarked.unlocked() != 0b11111) throw new IllegalStateException("an unmarked spear is IV with all five");
        var holder = new me.lovkar.wakingworld.titanspear.SpearPower(3, 0b01111, java.util.Optional.of(new java.util.UUID(1, 2)), "Holder");
        var holderNbt = me.lovkar.wakingworld.titanspear.SpearPower.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, holder).getOrThrow();
        io.netty.buffer.ByteBuf powerWire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearPower.STREAM_CODEC.encode(powerWire, holder);
        if (!holder.equals(me.lovkar.wakingworld.titanspear.SpearPower.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, holderNbt).getOrThrow())
                || !holder.equals(me.lovkar.wakingworld.titanspear.SpearPower.STREAM_CODEC.decode(powerWire))) {
            throw new IllegalStateException("SpearPower lost something through NBT or the wire");
        }
        System.out.println("spear abilities: SpearPower defaults and round trips OK");

        // SpearFx: the largest volley (five target ids with the biggest entity ids, five ticks) is under 100 bytes, and reads back
        var volley = new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.VOLLEY, Integer.MAX_VALUE,
                new net.minecraft.world.phys.Vec3(-29999999.5, 319.25, 29999999.5), new net.minecraft.world.phys.Vec3(-29999990.25, 64.0, 29999990.75),
                new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE - 2, Integer.MAX_VALUE - 3, Integer.MAX_VALUE - 4},
                new int[]{0, 4, 8, 12, 16}, Long.MIN_VALUE + 12345L);
        io.netty.buffer.ByteBuf fxWire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearFx.CODEC.encode(fxWire, volley);
        int size = fxWire.readableBytes();
        var back = me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(fxWire);
        if (size >= 100) throw new IllegalStateException("the largest SpearFx is " + size + " bytes, the plan allows under 100");
        if (back.kind() != volley.kind() || back.entityId() != volley.entityId() || !back.a().equals(volley.a()) || !back.b().equals(volley.b())
                || !java.util.Arrays.equals(back.ids(), volley.ids()) || !java.util.Arrays.equals(back.ticks(), volley.ticks()) || back.seed() != volley.seed()
                || fxWire.isReadable()) {
            throw new IllegalStateException("SpearFx lost something on the wire");
        }
        // a forged list longer than five is refused, and an encoder never writes one
        io.netty.buffer.ByteBuf forged = io.netty.buffer.Unpooled.buffer();
        forged.writeByte(0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(forged, 1);
        for (int i = 0; i < 6; i++) forged.writeDouble(0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(forged, 6);
        boolean refused = false;
        try {
            me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(forged);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        if (!refused) throw new IllegalStateException("a SpearFx with six ids must be refused");
        System.out.println("spear abilities: the largest SpearFx is " + size + " bytes (limit 100), round trip and forged list OK");
    }

    /**
     * Void Dash and Shard Volley without a game (titanspear.SpearMotion, plan 2 sections 4.2 and 4.3): the dash covers 8.0 blocks in
     * 5 ticks (less when clipped), the pitch of its look is clamped to 30 degrees, the volley gives its five shards to k = 0..5
     * targets with at most three to one, the waves and landing ticks, and the geometry of the hit tests.
     */
    private static void checkSpearMotion() {
        // 8.0 blocks in 5 ticks, 1.6 each, then the 0.3 coast on tick 6
        double sum = 0;
        for (int t = 1; t <= 5; t++) {
            double v = me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(t, 8.0);
            if (Math.abs(v - 1.6) > 1.0E-9) throw new IllegalStateException("dash tick " + t + " moves " + v + ", not 1.6");
            sum += v;
        }
        if (Math.abs(sum - 8.0) > 1.0E-9 || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.dashDistance(5, 8.0) - 8.0) > 1.0E-9
                || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(6, 8.0) - 0.3) > 1.0E-9
                || me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(7, 8.0) != 0.0 || me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(0, 8.0) != 0.0) {
            throw new IllegalStateException("the dash is not 8.0 blocks in 5 ticks and a 0.3 coast: " + sum);
        }
        // a clipped plan of 4.7 blocks: 1.6, 1.6, 1.5, then nothing, and no coast into the wall
        double clipped = 0;
        for (int t = 1; t <= 6; t++) clipped += me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(t, 4.7);
        if (Math.abs(clipped - 4.7) > 1.0E-9 || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(3, 4.7) - 1.5) > 1.0E-9
                || me.lovkar.wakingworld.titanspear.SpearMotion.dashSpeed(4, 4.7) != 0.0) {
            throw new IllegalStateException("a clipped dash does not stop where the plan does: " + clipped);
        }
        var v3 = me.lovkar.wakingworld.titanspear.SpearMotion.dashVelocity(new net.minecraft.world.phys.Vec3(1, 0, 0), 2, 8.0);
        if (Math.abs(v3.x - 1.6) > 1.0E-9 || v3.y != 0.0 || v3.z != 0.0) throw new IllegalStateException("dash velocity " + v3);
        // the pitch clamp: 30 either way, and the direction is a unit vector that leans no further than that
        float[] pitches = {-90F, -45F, -30F, -10F, 0F, 10F, 30F, 45F, 90F};
        float[] clamped = {-30F, -30F, -30F, -10F, 0F, 10F, 30F, 30F, 30F};
        for (int i = 0; i < pitches.length; i++) {
            if (me.lovkar.wakingworld.titanspear.SpearMotion.clampPitch(pitches[i]) != clamped[i]) {
                throw new IllegalStateException("pitch " + pitches[i] + " clamps to " + me.lovkar.wakingworld.titanspear.SpearMotion.clampPitch(pitches[i]));
            }
            var d = me.lovkar.wakingworld.titanspear.SpearMotion.dashDirection(-90F, pitches[i]);
            double lean = Math.toDegrees(Math.asin(-d.y));
            if (Math.abs(d.length() - 1.0) > 1.0E-4 || Math.abs(lean) > 30.0 + 1.0E-3 || d.x <= 0.0) {
                throw new IllegalStateException("dash direction for pitch " + pitches[i] + " is " + d + " (leans " + lean + ")");
            }
        }
        var straight = me.lovkar.wakingworld.titanspear.SpearMotion.dashDirection(-90F, 0F);
        var south = me.lovkar.wakingworld.titanspear.SpearMotion.dashDirection(0F, 0F);
        if (Math.abs(straight.x - 1.0) > 1.0E-4 || Math.abs(south.z - 1.0) > 1.0E-4) throw new IllegalStateException("yaw -90 is +x and yaw 0 is +z: " + straight + " " + south);
        // the hit test: a segment and a box
        var box = new net.minecraft.world.phys.AABB(3.0, 0.0, -0.3, 3.6, 1.9, 0.3);
        double onLine = me.lovkar.wakingworld.titanspear.SpearMotion.segmentBoxDistance(new net.minecraft.world.phys.Vec3(0, 0.9, 0), new net.minecraft.world.phys.Vec3(8, 0.9, 0), box);
        double aside = me.lovkar.wakingworld.titanspear.SpearMotion.segmentBoxDistance(new net.minecraft.world.phys.Vec3(0, 0.9, 2.5), new net.minecraft.world.phys.Vec3(8, 0.9, 2.5), box);
        double behind = me.lovkar.wakingworld.titanspear.SpearMotion.segmentBoxDistance(new net.minecraft.world.phys.Vec3(0, 0.9, 0), new net.minecraft.world.phys.Vec3(1.5, 0.9, 0), box);
        if (onLine != 0.0 || Math.abs(aside - 2.2) > 0.11 || Math.abs(behind - 1.5) > 0.11) {
            throw new IllegalStateException("segment-box distances: on the line " + onLine + ", aside " + aside + ", short of it " + behind);
        }
        var right = me.lovkar.wakingworld.titanspear.SpearMotion.sideAway(new net.minecraft.world.phys.Vec3(1, 0, 0), net.minecraft.world.phys.Vec3.ZERO, new net.minecraft.world.phys.Vec3(3, 0, 2), 1);
        var left = me.lovkar.wakingworld.titanspear.SpearMotion.sideAway(new net.minecraft.world.phys.Vec3(1, 0, 0), net.minecraft.world.phys.Vec3.ZERO, new net.minecraft.world.phys.Vec3(3, 0, -2), 1);
        if (right.z <= 0.99 || left.z >= -0.99 || Math.abs(right.x) > 1.0E-9) throw new IllegalStateException("sideAway: " + right + " " + left);
        System.out.println("spear motion: dash 8.0 blocks in 5 ticks, clipped plans, pitch clamp 30, hit geometry OK");

        // the volley: shard s goes to target s mod k, at most three to one, the rest fizzle (-1)
        int[][] expect = {
                {-1, -1, -1, -1, -1},          // k = 0
                {0, 0, 0, -1, -1},             // k = 1
                {0, 1, 0, 1, 0},               // k = 2
                {0, 1, 2, 0, 1},               // k = 3
                {0, 1, 2, 3, 0},               // k = 4
                {0, 1, 2, 3, 4}                // k = 5
        };
        for (int k = 0; k <= 5; k++) {
            int[] got = me.lovkar.wakingworld.titanspear.SpearMotion.assign(5, k);
            if (!java.util.Arrays.equals(got, expect[k])) throw new IllegalStateException("volley assignment for k = " + k + ": " + java.util.Arrays.toString(got));
        }
        int[] waves = {0, 0, 4, 4, 8};
        for (int s = 0; s < 5; s++) {
            if (me.lovkar.wakingworld.titanspear.SpearMotion.waveTick(s) != waves[s]) throw new IllegalStateException("shard " + s + " leaves on tick " + me.lovkar.wakingworld.titanspear.SpearMotion.waveTick(s));
        }
        // landing tick = wave + 2 + ceil(distance / 1.6)
        if (me.lovkar.wakingworld.titanspear.SpearMotion.hitTick(0, 4.4) != 5 || me.lovkar.wakingworld.titanspear.SpearMotion.hitTick(4, 11.5) != 4 + 2 + 8
                || me.lovkar.wakingworld.titanspear.SpearMotion.hitTick(0, 3.2) != 4 || me.lovkar.wakingworld.titanspear.SpearMotion.hitTick(8, 0.0) != 10
                || me.lovkar.wakingworld.titanspear.SpearMotion.hitTick(0, 16.0) != 12) {
            throw new IllegalStateException("landing ticks are not wave + 2 + ceil(distance / 1.6)");
        }
        double[] fan = {-25, 25, -25, 25, 0};
        for (int s = 0; s < 5; s++) {
            if (me.lovkar.wakingworld.titanspear.SpearMotion.fanDegrees(s) != fan[s]) throw new IllegalStateException("shard " + s + " fans at " + me.lovkar.wakingworld.titanspear.SpearMotion.fanDegrees(s));
        }
        var look = new net.minecraft.world.phys.Vec3(1, 0, 0);
        if (Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.angleDegrees(look, new net.minecraft.world.phys.Vec3(1, 1, 0)) - 45.0) > 1.0E-6
                || me.lovkar.wakingworld.titanspear.SpearMotion.angleDegrees(look, net.minecraft.world.phys.Vec3.ZERO) != 180.0
                || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.angleDegrees(look, new net.minecraft.world.phys.Vec3(-1, 0, 0)) - 180.0) > 1.0E-6
                || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.turnedAboutY(look, 90.0).length() - 1.0) > 1.0E-9) {
            throw new IllegalStateException("angleDegrees or turnedAboutY is off");
        }
        System.out.println("spear motion: volley assignment for k = 0..5, waves 0/4/8, landing ticks, fan OK");
    }

    /**
     * The hand-over's suggested price without a game (titanspear.SpearPrice, plan 2 section 9.3): the plan's own examples, the rounding to
     * 50, the clamp to 0..100,000, a free copy's missing copy factor and the cap on the enchantment factor.
     */
    private static void checkSpearPrice() {
        // base 800, cap 5: {abilities, number, enchantment levels, wanted}
        int[][] cases = {{2, 5, 0, 800}, {2, 1, 0, 1000}, {3, 3, 0, 1350}, {5, 1, 0, 2500}, {5, 1, 10, 3500}};
        for (int[] c : cases) {
            int got = me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, c[0], c[1], 5, true, c[2]);
            if (got != c[3]) throw new IllegalStateException("spear price a=" + c[0] + " n=" + c[1] + " e=" + c[2] + " is " + got + ", wanted " + c[3]);
        }
        // the enchantment factor stops at 40 % (10 levels): 40 levels cost no more
        if (me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 5, 1, 5, true, 40) != 3500) throw new IllegalStateException("spear price: enchantment factor not capped");
        // a free copy has no number factor: its price is the same whatever its number
        int free = me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 7, 0, false, 0);
        if (free != 800 || me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 1, 0, false, 0) != 800) throw new IllegalStateException("spear price: free copy " + free);
        // rounding to the nearest 50 (a half goes up) and the clamp
        long[] rounded = {0, 24, 25, 26, 74, 75, 1349, 1375};
        long[] wanted = {0, 0, 50, 50, 50, 100, 1350, 1400};
        for (int i = 0; i < rounded.length; i++) {
            if (me.lovkar.wakingworld.titanspear.SpearPrice.round50(rounded[i]) != wanted[i]) {
                throw new IllegalStateException("spear price: round50(" + rounded[i] + ") is " + me.lovkar.wakingworld.titanspear.SpearPrice.round50(rounded[i]));
            }
        }
        if (me.lovkar.wakingworld.titanspear.SpearPrice.suggest(100000, 5, 1, 5, true, 10) != 100000
                || me.lovkar.wakingworld.titanspear.SpearPrice.suggest(0, 5, 1, 5, true, 10) != 0
                || me.lovkar.wakingworld.titanspear.SpearPrice.clamp(-5) != 0 || me.lovkar.wakingworld.titanspear.SpearPrice.clamp(1_000_000L) != 100000) {
            throw new IllegalStateException("spear price: clamp");
        }
        // what a client may send: 0 to 100,000 and nothing else
        if (!me.lovkar.wakingworld.titanspear.SpearPrice.valid(0) || !me.lovkar.wakingworld.titanspear.SpearPrice.valid(100000)
                || me.lovkar.wakingworld.titanspear.SpearPrice.valid(-1) || me.lovkar.wakingworld.titanspear.SpearPrice.valid(100001)) {
            throw new IllegalStateException("spear price: valid() range");
        }
        // cap 1 must not divide by zero
        if (me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 1, 1, true, 0) != 800) throw new IllegalStateException("spear price: cap 1");
        System.out.println("spear price: 800 / 1000 / 1350 / 2500 / 3500 as planned, round50, clamp, free copy, cap 1, valid() 0..100000");
    }

    /**
     * Void Chain and Sky Slam without a game (titanspear.SpearMotion, plan 2 sections 4.4 and 4.5): the hook tick, the pull's
     * speed and its caps, the grapple's speed and exit, the slam's timeline, the damage at the box distance, the fall bonus and the
     * knockback.
     */
    private static void checkSpearChainSlam() {
        int[] hooks = {1, 1, 1, 2, 4, 5, 8};
        double[] dist = {0.0, 1.0, 2.5, 2.6, 10.0, 12.0, 20.0};
        for (int i = 0; i < dist.length; i++) {
            int got = me.lovkar.wakingworld.titanspear.SpearMotion.chainHookTick(dist[i]);
            if (got != hooks[i]) throw new IllegalStateException("chain hook tick for " + dist[i] + " is " + got + ", wanted " + hooks[i]);
        }
        var zero = net.minecraft.world.phys.Vec3.ZERO;
        // a pull from 10 blocks away: the cap of 1.1; from 1.2 away: half the distance; knockback resistance takes its share; up is capped
        var far = me.lovkar.wakingworld.titanspear.SpearMotion.pullVelocity(zero, new net.minecraft.world.phys.Vec3(10, 0, 0), 0.0);
        var near = me.lovkar.wakingworld.titanspear.SpearMotion.pullVelocity(zero, new net.minecraft.world.phys.Vec3(1.2, 0, 0), 0.0);
        var heavy = me.lovkar.wakingworld.titanspear.SpearMotion.pullVelocity(zero, new net.minecraft.world.phys.Vec3(10, 0, 0), 0.5);
        var up = me.lovkar.wakingworld.titanspear.SpearMotion.pullVelocity(zero, new net.minecraft.world.phys.Vec3(0, 10, 0), 0.0);
        if (Math.abs(far.x - 1.1) > 1.0E-9 || Math.abs(near.x - 0.6) > 1.0E-9 || Math.abs(heavy.x - 0.55) > 1.0E-9 || Math.abs(up.y - 0.6) > 1.0E-9
                || me.lovkar.wakingworld.titanspear.SpearMotion.pullVelocity(zero, zero, 0.0).lengthSqr() != 0.0) {
            throw new IllegalStateException("pull velocity is off: " + far + " " + near + " " + heavy + " " + up);
        }
        var point = me.lovkar.wakingworld.titanspear.SpearMotion.pullPoint(new net.minecraft.world.phys.Vec3(5, 70, 5), new net.minecraft.world.phys.Vec3(15, 72, 5));
        if (Math.abs(point.x - 7.0) > 1.0E-9 || point.y != 70.0 || Math.abs(point.z - 5.0) > 1.0E-9) throw new IllegalStateException("pull point is " + point);
        // the grapple goes 1.2 a tick and never past the hook; its exit is half the speed, with a hop when the hook is above the eyes
        var g = me.lovkar.wakingworld.titanspear.SpearMotion.grappleVelocity(zero, new net.minecraft.world.phys.Vec3(0, 6, 8));
        var g2 = me.lovkar.wakingworld.titanspear.SpearMotion.grappleVelocity(zero, new net.minecraft.world.phys.Vec3(0.5, 0, 0));
        var exitUp = me.lovkar.wakingworld.titanspear.SpearMotion.grappleExit(new net.minecraft.world.phys.Vec3(0, 1.2, 0), true);
        var exitFlat = me.lovkar.wakingworld.titanspear.SpearMotion.grappleExit(new net.minecraft.world.phys.Vec3(1.2, 0, 0), false);
        if (Math.abs(g.length() - 1.2) > 1.0E-9 || Math.abs(g2.x - 0.5) > 1.0E-9 || Math.abs(exitUp.y - 0.85) > 1.0E-9 || Math.abs(exitFlat.x - 0.6) > 1.0E-9 || exitFlat.y != 0.0) {
            throw new IllegalStateException("grapple velocity or exit is off: " + g + " " + g2 + " " + exitUp + " " + exitFlat);
        }
        // the slam: up 0.55 and the horizontal x 0.6 for 12 ticks, still with x 0.5 for 4, then straight down 2.2 with the look at 0.4
        var cur = new net.minecraft.world.phys.Vec3(1.0, -0.4, 0.5);
        var lift = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(1, cur, zero);
        var lift12 = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(12, cur, zero);
        var hang = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(13, cur, zero);
        var hang16 = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(16, cur, zero);
        var dive = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(17, cur, new net.minecraft.world.phys.Vec3(0.0, -0.9, 0.3));
        var plunge = me.lovkar.wakingworld.titanspear.SpearMotion.slamVelocity(30, cur, new net.minecraft.world.phys.Vec3(0.0, -1.0, 0.0));
        if (Math.abs(lift.x - 0.6) > 1.0E-9 || lift.y != 0.55 || Math.abs(lift.z - 0.3) > 1.0E-9 || lift12.y != 0.55 || hang.y != 0.0 || Math.abs(hang.x - 0.5) > 1.0E-9
                || hang16.y != 0.0 || dive.y != -2.2 || Math.abs(dive.x) > 1.0E-9 || Math.abs(dive.z - 0.4) > 1.0E-9 || plunge.y != -2.2 || plunge.x != 0.0 || plunge.z != 0.0) {
            throw new IllegalStateException("slam velocity is off: " + lift + " " + hang + " " + dive + " " + plunge);
        }
        // the damage 14 - 7 x d/6 (plus the bonus), nothing changes beyond 6 (the caller stops there), the knockback 1.1 x (1 - 0.5 x d/6)
        double[] ds = {0.0, 3.0, 5.5, 6.0};
        float[] want = {14.0F, 10.5F, 7.5833F, 7.0F};
        for (int i = 0; i < ds.length; i++) {
            float got = me.lovkar.wakingworld.titanspear.SpearMotion.slamDamage(ds[i], 0);
            if (Math.abs(got - want[i]) > 0.001F) throw new IllegalStateException("slam damage at " + ds[i] + " is " + got + ", wanted " + want[i]);
        }
        if (me.lovkar.wakingworld.titanspear.SpearMotion.slamDamage(0.0, 3) != 17.0F
                || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.slamKnockback(0.0) - 1.1) > 1.0E-9
                || Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.slamKnockback(6.0) - 0.55) > 1.0E-9
                || me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(false) != 6.0 || me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(true) != 3.0) {
            throw new IllegalStateException("slam bonus damage, knockback or radius is off");
        }
        // the fall bonus: nothing up to 6 blocks, 1 per 2 blocks beyond, at most 6
        double[] heights = {0.0, 6.0, 7.9, 8.0, 10.0, 13.9, 18.0, 100.0};
        int[] bonus = {0, 0, 0, 1, 2, 3, 6, 6};
        for (int i = 0; i < heights.length; i++) {
            int got = me.lovkar.wakingworld.titanspear.SpearMotion.slamBonus(heights[i], 0.0);
            if (got != bonus[i]) throw new IllegalStateException("slam bonus for a leap of " + heights[i] + " is " + got + ", wanted " + bonus[i]);
        }
        if (me.lovkar.wakingworld.titanspear.SpearMotion.slamBonus(5.0, 20.0) != 0) throw new IllegalStateException("a slam bonus from a rise is not 0");
        System.out.println("spear motion: chain hook tick, pull and grapple speeds, slam timeline, damage 14/10.5/7.6, bonus and knockback OK");
    }

    private static me.lovkar.wakingworld.titanspear.SpearRules.Entry spear(java.util.UUID id, double damage, long first) {
        return new me.lovkar.wakingworld.titanspear.SpearRules.Entry(id, "p" + id.getLeastSignificantBits(), damage, first);
    }

    private static Held held(int n, int level) {
        return new Held(n, level);
    }

    private static void spearCase(String name, java.util.List<me.lovkar.wakingworld.titanspear.SpearRules.Entry> entries,
                                  java.util.Map<java.util.UUID, java.util.List<Held>> held, boolean limited, int claimed, int cap, boolean passDown,
                                  double minShare, String wantReason, java.util.UUID wantWinner, int wantN) {
        me.lovkar.wakingworld.titanspear.SpearRules.Result r = me.lovkar.wakingworld.titanspear.SpearRules.pick(
                entries, id -> held.getOrDefault(id, java.util.List.of()), limited, claimed, cap, passDown, minShare);
        java.util.UUID winner = r.winner() == null ? null : r.winner().id();
        boolean ok = r.reason().name().equals(wantReason) && java.util.Objects.equals(winner, wantWinner) && r.upgradeN() == wantN;
        String got = r.reason() + (r.winner() == null ? "" : " " + r.winner().name()) + (r.upgradeN() > 0 ? " copy " + r.upgradeN() : "");
        System.out.println("spear rules: pick " + name + ": " + got + (ok ? "" : " (wanted " + wantReason + ")"));
        if (!ok) throw new IllegalStateException("spear rules: pick " + name + " gave " + got + ", wanted " + wantReason + " " + wantWinner);
    }

    /** Reads a Roman numeral (the test's own parser, independent of SpearRules). */
    private static int parseRoman(String s) {
        int total = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = romanValue(s.charAt(i));
            int next = i + 1 < s.length() ? romanValue(s.charAt(i + 1)) : 0;
            total += v < next ? -v : v;
        }
        return total;
    }

    private static int romanValue(char ch) {
        return switch (ch) {
            case 'I' -> 1;
            case 'V' -> 5;
            case 'X' -> 10;
            case 'L' -> 50;
            case 'C' -> 100;
            case 'D' -> 500;
            case 'M' -> 1000;
            default -> throw new IllegalStateException("not a Roman numeral: " + ch);
        };
    }

    /**
     * The shelter (compat.Sanctuary): every world-changing thing asks it and not Colonies directly,
     * and its arithmetic is what the config says - 0 is off, the edge is where it should be.
     */
    private static void checkShelter() {
        java.util.regex.Pattern direct = java.util.regex.Pattern.compile("Colonies[.](keepOff|keepOffLoading|claimed)[(]");
        java.util.List<String> bad = new java.util.ArrayList<>();
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(java.nio.file.Path.of("src"))) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String path = f.toString().replace(java.io.File.separatorChar, '/');
                if (path.contains("/compat/") || path.endsWith("command/WakingCommands.java")) continue;
                java.util.List<String> lines = java.nio.file.Files.readAllLines(f);
                for (int i = 0; i < lines.size(); i++) {
                    if (direct.matcher(lines.get(i)).find()) bad.add(path + ":" + (i + 1));
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot read src/: " + e);
        }
        if (!bad.isEmpty()) throw new IllegalStateException("asks Colonies directly instead of Sanctuary: " + bad);

        // the circle round the spawn: 0 is off whatever the margin, r-1 in and r out, a margin grows it, -2 shrinks it
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 0, 0)) throw new IllegalStateException("radius 0 shelters");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 0, 100)) throw new IllegalStateException("radius 0 shelters with a margin");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(63, 0, 64, 0)) throw new IllegalStateException("r-1 is not inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(64, 0, 64, 0)) throw new IllegalStateException("r is inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, -64, 64, 0)) throw new IllegalStateException("r is inside (z)");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(70, 0, 64, 8)) throw new IllegalStateException("a margin does not grow it");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(62, 0, 64, -2)) throw new IllegalStateException("-2 does not shrink it");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(61, 0, 64, -2)) throw new IllegalStateException("-2 shrinks it too far");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 2, -2)) throw new IllegalStateException("shrunk to nothing still shelters");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(45, 45, 64, 0)) throw new IllegalStateException("a diagonal inside is out");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(46, 46, 64, 0)) throw new IllegalStateException("a diagonal outside is in");
        // the hub's box: edges inclusive, inflate -1 drops them, +n grows it
        int[] b = {-542, -50, -426, 72};
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-542, -50, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("box corner not inside");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-426, 72, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("far box corner not inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-543, 0, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("past the edge is inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-542, 0, b[0], b[1], b[2], b[3], -1)) throw new IllegalStateException("inflate -1 keeps the edge");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-541, 0, b[0], b[1], b[2], b[3], -1)) throw new IllegalStateException("inflate -1 drops too much");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-574, 104, b[0], b[1], b[2], b[3], 32)) throw new IllegalStateException("inflate 32 does not reach");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-575, 0, b[0], b[1], b[2], b[3], 32)) throw new IllegalStateException("inflate 32 reaches too far");
        System.out.println("shelter: no direct colony checks, arithmetic right");
    }

    /** PosedBody (matrix per part) must agree with ColossusPose.transform, and a whole-body sweep must be cheap. */
    private static void checkPosedBody(ColossusBody body) {
        java.util.Random rnd = new java.util.Random(5);
        PartDef torso = body.part(PartDef.Kind.TORSO);
        double worst = 0;
        int cells = 0;
        long best = Long.MAX_VALUE;
        for (int n = 0; n < 30; n++) {
            me.lovkar.wakingworld.body.ColossusPose pose = me.lovkar.wakingworld.body.ColossusPose.walking(rnd.nextFloat() * 40f, rnd.nextFloat(), rnd.nextFloat() * 60f, rnd.nextFloat() * 30f, body.height);
            pose.attack(1 + rnd.nextInt(10), rnd.nextFloat(), 0.4f, true);
            long t0 = System.nanoTime();
            me.lovkar.wakingworld.body.PosedBody posed = new me.lovkar.wakingworld.body.PosedBody(body, pose);
            cells = 0;
            double[] v = new double[3];
            for (PartDef part : body.parts) {
                for (int x = 0; x < part.sx; x++) for (int y = 0; y < part.sy; y++) for (int z = 0; z < part.sz; z++) {
                    if (part.get(x, y, z) == null || !part.isSurface(x, y, z)) continue;
                    v[0] = part.ox + x + 0.5; v[1] = part.oy + y + 0.5; v[2] = part.oz + z + 0.5;
                    posed.apply(part, v);
                    cells++;
                    if (n == 0) {
                        double[] w = {part.ox + x + 0.5, part.oy + y + 0.5, part.oz + z + 0.5};
                        pose.transform(w, part, torso);
                        worst = Math.max(worst, Math.abs(v[0] - w[0]) + Math.abs(v[1] - w[1]) + Math.abs(v[2] - w[2]));
                    }
                }
            }
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.println("posed body: " + cells + " surface cells swept in " + String.format("%.3f", best / 1e6) + " ms (best of 30), matrix vs transform worst difference " + String.format("%.6f", worst));
        if (worst > 1e-6) throw new IllegalStateException("PosedBody disagrees with ColossusPose.transform");
    }

    /**
     * The hit boxes follow the animation with ColossusPose.transform; the renderer follows it with a
     * PoseStack. Replay the renderer's exact matrix chain with JOML for random poses and make sure
     * both put every part's corner in the same place.
     */
    private static void checkPoseTransform(ColossusBody body) {
        java.util.Random rnd = new java.util.Random(11);
        PartDef torso = body.part(PartDef.Kind.TORSO);
        double worst = 0;
        int checked = 0;
        for (int n = 0; n < 200; n++) {
            me.lovkar.wakingworld.body.ColossusPose pose = me.lovkar.wakingworld.body.ColossusPose.walking(
                    rnd.nextFloat() * 40f, rnd.nextFloat(), rnd.nextFloat() * 120f - 60f, rnd.nextFloat() * 60f - 20f, body.height);
            pose.attack(1 + rnd.nextInt(9), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 0.3f, rnd.nextBoolean());
            for (ColossusBody.HitBox hb : body.hitBoxes()) {
                PartDef def = body.part(hb.kind());
                // the renderer's PoseStack chain (ColossusRenderer.render), body yaw left out on both sides
                org.joml.Matrix4f m = new org.joml.Matrix4f();
                boolean onTorso = def.kind != PartDef.Kind.TORSO && !def.isLeg();
                float bob = def.isLeg() ? 0f : pose.bob;
                if (torso != null && (def.kind == PartDef.Kind.TORSO || onTorso)) {
                    m.translate(torso.px, torso.py + bob, torso.pz);
                    m.rotate(new org.joml.Quaternionf().rotationY(pose.torsoYaw));
                    m.rotate(new org.joml.Quaternionf().rotationX(-pose.torsoPitch));
                    m.translate(def.px - torso.px, def.py - torso.py, def.pz - torso.pz);
                } else {
                    m.translate(def.px, def.py + bob, def.pz);
                }
                switch (def.kind) {
                    case HEAD -> {
                        m.rotate(new org.joml.Quaternionf().rotationY(-pose.headYaw));
                        m.rotate(new org.joml.Quaternionf().rotationX(-pose.headPitch));
                    }
                    case TORSO -> { }
                    case LEFT_ARM, RIGHT_ARM -> {
                        float spread = def.kind == PartDef.Kind.RIGHT_ARM ? pose.armSpread : -pose.armSpread;
                        m.rotate(new org.joml.Quaternionf().rotationZ(spread));
                        m.rotate(new org.joml.Quaternionf().rotationX(pose.limbAngle(def.kind)));
                    }
                    default -> m.rotate(new org.joml.Quaternionf().rotationX(pose.limbAngle(def.kind)));
                }
                var box = hb.box();
                for (int i = 0; i < 8; i++) {
                    double x = (i & 1) == 0 ? box.minX : box.maxX, y = (i & 2) == 0 ? box.minY : box.maxY, z = (i & 4) == 0 ? box.minZ : box.maxZ;
                    // renderer vertices are pre-translated into pivot space
                    org.joml.Vector4f r = m.transform(new org.joml.Vector4f((float) (x - def.px), (float) (y - def.py), (float) (z - def.pz), 1f));
                    double[] v = {x, y, z};
                    pose.transform(v, def, torso);
                    worst = Math.max(worst, Math.abs(v[0] - r.x) + Math.abs(v[1] - r.y) + Math.abs(v[2] - r.z));
                    checked++;
                }
            }
        }
        System.out.println("pose transform vs renderer matrices: " + checked + " corners, worst difference " + String.format("%.5f", worst));
        if (worst > 0.01) throw new IllegalStateException("hit boxes and renderer disagree about the pose");
    }

    /**
     * The ability wheel's geometry (titanspear.WheelMath, plan 2 section 3): which slice a point is in, slice 0 on top, the
     * order clockwise, the dead zone in the middle, the gaps, the next and the previous unlocked power, and the tap-or-hold rule.
     */
    private static void checkWheelMath() {
        int n = me.lovkar.wakingworld.titanspear.WheelMath.SLICES;
        if (n != 5 || me.lovkar.wakingworld.titanspear.WheelMath.SLICE_DEGREES != 72.0) throw new IllegalStateException("the wheel is five slices of 72 degrees");
        // slice 0 is on top, and the slices run clockwise: right of the middle is slice 1, left of it slice 4
        int top = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(0, -50);
        int right = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(50, 0);
        int left = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(-50, 0);
        int belowRight = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(1, 50);
        int belowLeft = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(-1, 50);
        if (top != 0 || right != 1 || belowRight != 2 || belowLeft != 3 || left != 4) {
            throw new IllegalStateException("wheel order: top " + top + " right " + right + " below-right " + belowRight + " below-left " + belowLeft + " left " + left);
        }
        // every slice is centred on its own angle, 72 degrees apart, and holds 36 degrees to each side
        for (int i = 0; i < n; i++) {
            double c = me.lovkar.wakingworld.titanspear.WheelMath.centre(i);
            if (c != i * 72.0) throw new IllegalStateException("slice " + i + " is centred on " + c);
            for (double off : new double[] {-35.5, -20, 0, 20, 35.5}) {
                double[] p = me.lovkar.wakingworld.titanspear.WheelMath.point(c + off, 60);
                int got = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(p[0], p[1]);
                if (got != i) throw new IllegalStateException("slice " + i + " at " + off + " degrees off its centre read as " + got);
            }
        }
        // a sweep round the circle: every half degree (off the slice edges) reads as the nearest slice centre, and every slice turns up
        boolean[] seen = new boolean[n];
        for (double deg = 0.25; deg < 360.0; deg += 0.5) {
            double[] p = me.lovkar.wakingworld.titanspear.WheelMath.point(deg, 70);
            int got = me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(p[0], p[1]);
            int near = (int) Math.round(deg / 72.0) % n;
            if (got != near) throw new IllegalStateException("at " + deg + " degrees the wheel read slice " + got + ", the nearest centre is " + near);
            seen[got] = true;
        }
        for (boolean s : seen) if (!s) throw new IllegalStateException("a slice was never hit in the sweep");
        // the angle itself: up 0, right 90, down 180, left 270
        double[] expect = {0, 90, 180, 270};
        double[][] at = {{0, -5}, {5, 0}, {0, 5}, {-5, 0}};
        for (int i = 0; i < 4; i++) {
            double a = me.lovkar.wakingworld.titanspear.WheelMath.angle(at[i][0], at[i][1]);
            if (Math.abs(a - expect[i]) > 1e-9) throw new IllegalStateException("angle of " + at[i][0] + "," + at[i][1] + " is " + a);
        }
        // the dead zone: 14 GUI pixels round the centre hover nothing, and a point just outside does
        if (me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(0, 0) != -1 || me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(0, -13.9) != -1
                || me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(9.8, 9.8) != -1) throw new IllegalStateException("a point inside the dead zone hovered a slice");
        if (me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(0, -14.1) != 0 || me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(14.1, 0) != 1) {
            throw new IllegalStateException("a point just outside the dead zone hovered nothing");
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.sliceAt(0, -20, 25) != -1) throw new IllegalStateException("the dead zone argument is ignored");
        // the drawn arcs: 69 degrees each, a 3 degree gap between neighbours, slice 0 round the top
        for (int i = 0; i < n; i++) {
            double w = me.lovkar.wakingworld.titanspear.WheelMath.end(i) - me.lovkar.wakingworld.titanspear.WheelMath.start(i);
            double gap = me.lovkar.wakingworld.titanspear.WheelMath.start(i + 1) - me.lovkar.wakingworld.titanspear.WheelMath.end(i);
            if (Math.abs(w - 69.0) > 1e-9 || Math.abs(gap - 3.0) > 1e-9) throw new IllegalStateException("slice " + i + " is " + w + " wide with a gap of " + gap);
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.start(0) >= 0 || me.lovkar.wakingworld.titanspear.WheelMath.end(0) <= 0) throw new IllegalStateException("slice 0 does not span the top");
        // next and previous unlocked power: the wheel's tap and the sneak-scroll
        int one = me.lovkar.wakingworld.titanspear.Ability.maskForLevel(1), three = me.lovkar.wakingworld.titanspear.Ability.maskForLevel(3);
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var volley = me.lovkar.wakingworld.titanspear.Ability.VOLLEY;
        var chain = me.lovkar.wakingworld.titanspear.Ability.CHAIN;
        var slam = me.lovkar.wakingworld.titanspear.Ability.SLAM;
        if (me.lovkar.wakingworld.titanspear.WheelMath.cycle(one, rift, 1) != dash || me.lovkar.wakingworld.titanspear.WheelMath.cycle(one, dash, 1) != rift
                || me.lovkar.wakingworld.titanspear.WheelMath.cycle(one, rift, -1) != dash || me.lovkar.wakingworld.titanspear.WheelMath.cycle(one, dash, -1) != rift) {
            throw new IllegalStateException("cycling two powers does not swap them");
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, chain, 1) != rift || me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, rift, -1) != chain
                || me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, volley, -1) != dash || me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, dash, 1) != volley) {
            throw new IllegalStateException("cycling Awakening III does not wrap or run in wheel order");
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, slam, 1) == slam || me.lovkar.wakingworld.titanspear.WheelMath.cycle(three, slam, -1) == slam) {
            throw new IllegalStateException("a stale selection did not move on to an unlocked power");
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.cycle(rift.bit(), rift, 1) != rift || me.lovkar.wakingworld.titanspear.WheelMath.cycle(rift.bit(), rift, -1) != rift
                || me.lovkar.wakingworld.titanspear.WheelMath.cycle(0, dash, 1) != dash) throw new IllegalStateException("a lone power must stay selected");
        // tap or hold
        if (!me.lovkar.wakingworld.titanspear.WheelMath.isTap(0) || !me.lovkar.wakingworld.titanspear.WheelMath.isTap(4) || me.lovkar.wakingworld.titanspear.WheelMath.isTap(5)) {
            throw new IllegalStateException("a press under 5 ticks is a tap, 5 and more a hold");
        }
        // the clock-wipe and the opening
        if (me.lovkar.wakingworld.titanspear.WheelMath.wipe(0, 160) != 0.0 || me.lovkar.wakingworld.titanspear.WheelMath.wipe(80, 160) != 0.5
                || me.lovkar.wakingworld.titanspear.WheelMath.wipe(200, 160) != 1.0 || me.lovkar.wakingworld.titanspear.WheelMath.wipe(40, 0) != 1.0) {
            throw new IllegalStateException("the cooldown wipe is not remaining / total, clamped to 0-1");
        }
        if (me.lovkar.wakingworld.titanspear.WheelMath.openProgress(0) != 0.0 || me.lovkar.wakingworld.titanspear.WheelMath.openProgress(4) != 1.0
                || me.lovkar.wakingworld.titanspear.WheelMath.openProgress(9) != 1.0 || Math.abs(me.lovkar.wakingworld.titanspear.WheelMath.openScale(0) - 0.85) > 1e-9
                || Math.abs(me.lovkar.wakingworld.titanspear.WheelMath.openScale(1) - 1.0) > 1e-9) throw new IllegalStateException("the opening runs 0.85 -> 1 over 4 ticks");
        System.out.println("wheel math: 5 slices, slice 0 on top, clockwise, dead zone 14, " + (360 * 2) + " sweep points ok");
    }

    /**
     * The client's pick on its way to the server (titanspear.WheelMath.PendingPick): sent at once or when the server's gap
     * allows, sent again while the stack says otherwise, dropped when the stack agrees; and a quick pick back to the stack's
     * own ability while another pick is still on its way is sent, not taken as already done.
     */
    private static void checkPendingPick() {
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var volley = me.lovkar.wakingworld.titanspear.Ability.VOLLEY;
        int gap = me.lovkar.wakingworld.titanspear.WheelMath.PendingPick.SEND_GAP;
        int again = me.lovkar.wakingworld.titanspear.WheelMath.PendingPick.RESEND_AFTER;
        int life = me.lovkar.wakingworld.titanspear.WheelMath.PendingPick.LIFE;

        // a plain pick goes out at once and is let go when the stack shows it
        var p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        if (!p.pick(dash, rift, 0)) throw new IllegalStateException("a first pick was not sent at once");
        if (p.follow(rift, true, 1) != null || p.wanted() != dash) throw new IllegalStateException("a pick was dropped or resent before the stack answered");
        if (p.follow(dash, true, 2) != null || p.wanted() != null) throw new IllegalStateException("a pick the stack shows was kept");

        // a second pick inside the gap waits for it, then goes out; unanswered it is sent twice more, then dropped
        p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        p.pick(dash, rift, 0);
        if (p.pick(volley, rift, 2)) throw new IllegalStateException("a pick inside the server's gap was sent at once");
        for (int t = 3; t < gap; t++) if (p.follow(rift, true, t) != null) throw new IllegalStateException("a pick went out inside the gap at " + t);
        if (p.follow(rift, true, gap) != volley) throw new IllegalStateException("a waiting pick did not go out when the gap allowed");
        int sends = 1;
        for (int t = gap + 1; t <= 2 + life; t++) if (p.follow(rift, true, t) == volley) sends++;
        if (sends != me.lovkar.wakingworld.titanspear.WheelMath.PendingPick.MAX_SENDS) throw new IllegalStateException("an unanswered pick went out " + sends + " times");
        if (p.wanted() != volley) throw new IllegalStateException("a pick was dropped before its life ran out");
        p.follow(rift, true, 3 + life);
        if (p.wanted() != null) throw new IllegalStateException("a pick the stack never showed outlived its life");

        // the spear leaving the hand drops the pick
        p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        p.pick(dash, rift, 0);
        if (p.follow(null, false, 1) != null || p.wanted() != null) throw new IllegalStateException("a pick outlived the spear in hand");

        // a quick double tap, Rift -> Dash -> Rift: the stack still says Rift from before the Dash, which is about to land.
        // The Rift is wanted, waits for the gap, goes out, and is let go only when the stack shows Rift after the Dash.
        p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        if (!p.pick(dash, rift, 100)) throw new IllegalStateException("the first tap was not sent");
        p.pick(rift, rift, 101);
        if (p.follow(rift, true, 102) != null || p.wanted() != rift) {
            throw new IllegalStateException("a pick back to the stack's old ability was taken as done while the Dash was still on its way: the player ends on the Dash");
        }
        if (p.follow(dash, true, 103) != null || p.wanted() != rift) throw new IllegalStateException("the Dash landing dropped the Rift pick");
        Object out = null;
        for (int t = 104; t <= 100 + gap && out == null; t++) out = p.follow(dash, true, t);
        if (out != rift) throw new IllegalStateException("the Rift pick never went out after the Dash");
        if (p.follow(rift, true, 100 + gap + 2) != null || p.wanted() != null) throw new IllegalStateException("the Rift on the stack after the Dash did not settle the pick");

        // the same double tap with the Dash landing only after the Rift went out: still wanted until the stack has moved and come back
        p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        p.pick(dash, rift, 200);
        p.pick(rift, rift, 201);
        out = null;
        for (int t = 202; t <= 200 + gap && out == null; t++) out = p.follow(rift, true, t);
        if (out != rift) throw new IllegalStateException("the Rift pick did not go out while the stack still showed the old Rift");
        if (p.follow(rift, true, 200 + gap + 1) != null || p.wanted() != rift) throw new IllegalStateException("the stale Rift settled the pick before the Dash landed");
        p.follow(dash, true, 200 + gap + 2);
        if (p.wanted() != rift) throw new IllegalStateException("the Dash landing dropped the Rift pick");
        p.follow(rift, true, 200 + gap + 3);
        if (p.wanted() != null) throw new IllegalStateException("the Rift landing after the Dash did not settle the pick");
        // and when the Dash never lands, the Rift is still sent again and dropped at the end of its life like any other
        p = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        p.pick(dash, rift, 300);
        p.pick(rift, rift, 301);
        sends = 0;
        for (int t = 302; t <= 301 + life; t++) if (p.follow(rift, true, t) == rift) sends++;
        if (sends != me.lovkar.wakingworld.titanspear.WheelMath.PendingPick.MAX_SENDS || p.wanted() != rift) throw new IllegalStateException("a stale pick went out " + sends + " times");
        p.follow(rift, true, 302 + life);
        if (p.wanted() != null) throw new IllegalStateException("a stale pick outlived its life");
        if (again <= gap) throw new IllegalStateException("a resend must wait longer than the gap");
        System.out.println("pending pick: send gap " + gap + ", resend " + again + ", life " + life + ", double tap back to the old power kept");
    }

    /**
     * The Sigil Altar's data (sigil plan 5.1, chunk W10a): the recipe is the six runes in Rites.LANDS order round a Void Sigil over two
     * obsidian and every id in it exists; the recipe advancement unlocks the recipe on the Void Sigil or any rune; the loot table drops
     * the altar and nothing else; the altar is in the pickaxe, iron, Dragon-immune and Wither-immune block tags; the block and its item
     * have a blockstate for each facing, a model, an item model and a name.
     */
    private static void checkSigilAltar() {
        java.nio.file.Path data = java.nio.file.Paths.get("resources", "data");
        java.nio.file.Path assets = java.nio.file.Paths.get("resources", "assets", "wakingworld");
        final String altar = "wakingworld:sigil_altar";
        try {
            com.google.gson.JsonObject lang = fxJson(assets.resolve("lang/en_us.json"));
            // the recipe: S E A / I V P / O M O
            com.google.gson.JsonObject recipe = fxJson(data.resolve("wakingworld/recipe/sigil_altar.json"));
            altarExpect("minecraft:crafting_shaped".equals(recipe.get("type").getAsString()), "the recipe is not shaped");
            com.google.gson.JsonArray rows = recipe.getAsJsonArray("pattern");
            altarExpect(rows.size() == 3 && rows.get(0).getAsString().length() == 3 && rows.get(1).getAsString().length() == 3 && rows.get(2).getAsString().length() == 3,
                    "the recipe is not a 3x3 pattern");
            com.google.gson.JsonObject key = recipe.getAsJsonObject("key");
            java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            java.util.List<String> ring = new java.util.ArrayList<>(); // the runes in reading order
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    String ch = String.valueOf(rows.get(r).getAsString().charAt(c));
                    altarExpect(key.has(ch), "the pattern uses " + ch + ", which the key does not define");
                    String id = key.getAsJsonObject(ch).get("item").getAsString();
                    counts.merge(id, 1, Integer::sum);
                    if (id.startsWith("wakingworld:rune_")) ring.add(id.substring("wakingworld:rune_".length()));
                }
            }
            altarExpect(counts.size() == 8 && counts.values().stream().mapToInt(Integer::intValue).sum() == 9, "the recipe names " + counts + ", not six runes, a Void Sigil and obsidian");
            altarExpect(counts.getOrDefault("wakingworld:void_sigil", 0) == 1 && "wakingworld:void_sigil".equals(key.getAsJsonObject(String.valueOf(rows.get(1).getAsString().charAt(1))).get("item").getAsString()),
                    "the Void Sigil is not alone in the middle");
            altarExpect(counts.getOrDefault("minecraft:obsidian", 0) == 2 && "minecraft:obsidian".equals(key.getAsJsonObject(String.valueOf(rows.get(2).getAsString().charAt(0))).get("item").getAsString())
                    && "minecraft:obsidian".equals(key.getAsJsonObject(String.valueOf(rows.get(2).getAsString().charAt(2))).get("item").getAsString()), "the two obsidian are not the bottom corners");
            altarExpect(ring.equals(java.util.Arrays.asList(me.lovkar.wakingworld.ritual.Rites.LANDS)), "the runes read " + ring + " round the sigil, not " + java.util.Arrays.toString(me.lovkar.wakingworld.ritual.Rites.LANDS));
            altarExpect(altar.equals(recipe.getAsJsonObject("result").get("id").getAsString()) && recipe.getAsJsonObject("result").get("count").getAsInt() == 1, "the recipe does not make one " + altar);
            // every id exists: vanilla's in the registry; ours have a name and an item model
            for (String id : counts.keySet()) {
                String[] parts = id.split(":", 2);
                if (parts[0].equals("minecraft")) {
                    altarExpect(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(id)), id + " is not an item");
                } else {
                    altarExpect(lang.has("item.wakingworld." + parts[1]), id + " has no name in the lang file (an id that does not exist)");
                    altarExpect(java.nio.file.Files.isRegularFile(assets.resolve("models/item/" + parts[1] + ".json")), id + " has no item model");
                }
            }
            // the recipe advancement: any of the seven pieces unlocks it
            com.google.gson.JsonObject adv = fxJson(data.resolve("wakingworld/advancement/recipes/sigil_altar.json"));
            altarExpect("minecraft:recipes/root".equals(adv.get("parent").getAsString()), "the recipe advancement has the wrong parent");
            altarExpect(adv.getAsJsonObject("rewards").getAsJsonArray("recipes").size() == 1 && altar.equals(adv.getAsJsonObject("rewards").getAsJsonArray("recipes").get(0).getAsString()),
                    "the recipe advancement does not reward " + altar);
            com.google.gson.JsonArray reqs = adv.getAsJsonArray("requirements");
            altarExpect(reqs.size() == 1, "the criteria are not one 'any of' group (several groups would need all of them)");
            java.util.Set<String> group = new java.util.HashSet<>();
            for (com.google.gson.JsonElement e : reqs.get(0).getAsJsonArray()) group.add(e.getAsString());
            java.util.List<String> unlockers = new java.util.ArrayList<>(java.util.List.of("wakingworld:void_sigil"));
            for (String land : me.lovkar.wakingworld.ritual.Rites.LANDS) unlockers.add("wakingworld:rune_" + land);
            com.google.gson.JsonObject criteria = adv.getAsJsonObject("criteria");
            for (String id : unlockers) {
                boolean found = false;
                for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : criteria.entrySet()) {
                    com.google.gson.JsonObject cond = e.getValue().getAsJsonObject().getAsJsonObject("conditions");
                    if (cond.has("items") && id.equals(cond.getAsJsonArray("items").get(0).getAsJsonObject().get("items").getAsString())
                            && "minecraft:inventory_changed".equals(e.getValue().getAsJsonObject().get("trigger").getAsString()) && group.contains(e.getKey())) found = true;
                }
                altarExpect(found, "picking up " + id + " does not unlock the recipe");
            }
            altarExpect(criteria.has("has_the_recipe") && group.contains("has_the_recipe") && altar.equals(criteria.getAsJsonObject("has_the_recipe").getAsJsonObject("conditions").get("recipe").getAsString()),
                    "the recipe advancement lacks the recipe_unlocked criterion (the titan_key pattern)");
            for (String c : group) altarExpect(criteria.has(c), "the requirement names " + c + ", which is no criterion");
            // the loot table drops the altar, once, and nothing else
            com.google.gson.JsonObject loot = fxJson(data.resolve("wakingworld/loot_table/blocks/sigil_altar.json"));
            com.google.gson.JsonArray pools = loot.getAsJsonArray("pools");
            altarExpect("minecraft:block".equals(loot.get("type").getAsString()) && pools.size() == 1, "the loot table is not one block pool");
            com.google.gson.JsonArray entries = pools.get(0).getAsJsonObject().getAsJsonArray("entries");
            altarExpect(entries.size() == 1 && altar.equals(entries.get(0).getAsJsonObject().get("name").getAsString()) && pools.get(0).getAsJsonObject().get("rolls").getAsInt() == 1,
                    "the loot table drops something other than exactly one " + altar);
            // the tags
            for (String tag : new String[]{"mineable/pickaxe", "needs_iron_tool", "dragon_immune", "wither_immune"}) {
                com.google.gson.JsonObject t = fxJson(data.resolve("minecraft/tags/block/" + tag + ".json"));
                boolean listed = false;
                for (com.google.gson.JsonElement v : t.getAsJsonArray("values")) listed |= altar.equals(v.getAsString());
                altarExpect(listed, altar + " is not in minecraft:" + tag);
                altarExpect(!t.has("replace") || !t.get("replace").getAsBoolean(), "minecraft:" + tag + " replaces the vanilla tag");
            }
            // the block: a blockstate for every facing, the model, the item model, the name and the Almanac line
            com.google.gson.JsonObject variants = fxJson(assets.resolve("blockstates/sigil_altar.json")).getAsJsonObject("variants");
            String[] facings = {"north", "east", "south", "west"};
            for (int i = 0; i < 4; i++) {
                com.google.gson.JsonObject v = variants.getAsJsonObject("facing=" + facings[i]);
                altarExpect(v != null && "wakingworld:block/sigil_altar".equals(v.get("model").getAsString()) && (v.has("y") ? v.get("y").getAsInt() : 0) == 90 * i,
                        "the blockstate for facing " + facings[i] + " is missing or turned wrong");
            }
            altarExpect(java.nio.file.Files.isRegularFile(assets.resolve("models/block/sigil_altar.json")) && java.nio.file.Files.isRegularFile(assets.resolve("models/item/sigil_altar.json")), "the model or the item model is missing");
            for (String t : new String[]{"top", "side_n", "side_e", "side_s", "side_w", "base", "cup"}) {
                java.nio.file.Path png = assets.resolve("textures/block/sigil_altar_" + t + ".png");
                altarExpect(java.nio.file.Files.isRegularFile(png), "no texture " + png);
                int[] size = pngSize(png);
                altarExpect(size[0] == 16 && size[1] == 16, png + " is " + size[0] + "x" + size[1]);
            }
            for (String k : new String[]{"block.wakingworld.sigil_altar", "block.wakingworld.sigil_altar.tooltip", "block.wakingworld.sigil_altar.idle", "block.wakingworld.sigil_altar.busy",
                    "almanac.wakingworld.shrines.sigil_altar"}) {
                altarExpect(lang.has(k), "the lang file has no " + k);
            }
            altarExpect(lang.get("block.wakingworld.sigil_altar.busy").getAsString().contains("%1$s"), "the 'busy' line has no player name slot");
            System.out.println("sigil altar: recipe " + counts.keySet() + ", advancement on " + unlockers.size() + " pieces, loot, four tags, four facings, seven textures");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("sigil altar: " + e, e);
        }
    }

    private static void altarExpect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sigil altar: " + what);
    }

    // ---- the sigils and their elements (W10, sigil plan 2-7) ---------------------------------------------------------

    private static void sigExpect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sigils: " + what);
    }

    /**
     * The pure part of the sigils: the six elements, the rules of {@code SpearSigils} (10,000 seeded random sequences keep every invariant),
     * the codecs, the rider caps of {@code ElementTable} (per element 40 % of H, the pair 60 %, a splash 40 %, Chill 2 a cast), the dual
     * cooldown and the hold immunity arithmetic, the price's sigil term, the size of kinds 11-14 and of the element tag, the ritual's
     * phase constants, and the data files (damage type, tags, advancement, lang).
     */
    private static void checkSigils() {
        // the elements: the bit order is Rites.LANDS, the colours are Rites.color
        int[] colours = {0xD8CFC0, 0xB8843C, 0xF2D27A, 0xA6E6FF, 0x62D8C8, 0x8CE664};
        me.lovkar.wakingworld.titanspear.sigil.Element[] els = me.lovkar.wakingworld.titanspear.sigil.Element.values();
        sigExpect(els.length == 6 && me.lovkar.wakingworld.titanspear.sigil.Element.COUNT == 6, "not six elements");
        for (int i = 0; i < 6; i++) {
            sigExpect(els[i].bit() == 1 << i && els[i].land().equals(me.lovkar.wakingworld.ritual.Rites.LANDS[i]), "element " + i + " is not land " + i);
            sigExpect(els[i].color() == colours[i] && els[i].color() == me.lovkar.wakingworld.ritual.Rites.color(me.lovkar.wakingworld.ritual.Rites.LANDS[i]), "element " + i + " colour " + Integer.toHexString(els[i].color()));
            sigExpect(me.lovkar.wakingworld.titanspear.sigil.Element.byIndex(i) == els[i], "byIndex " + i);
        }
        sigExpect(me.lovkar.wakingworld.titanspear.sigil.Element.byIndex(-1) == null && me.lovkar.wakingworld.titanspear.sigil.Element.byIndex(6) == null, "byIndex out of range");

        // SpearSigils: the rules
        me.lovkar.wakingworld.titanspear.sigil.SpearSigils none = me.lovkar.wakingworld.titanspear.sigil.SpearSigils.NONE;
        int all = 0b11111;
        var s6 = none;
        for (int i = 0; i < 6; i++) s6 = s6.socket(i);
        sigExpect(s6.socketed() == 0x3F && s6.count() == 6 && none.count() == 0 && none.socket(6).equals(none) && none.socket(-1).equals(none), "socket");
        sigExpect(!none.assign(0, 0, -1, all).ok() && "not_socketed".equals(none.assign(0, 0, -1, all).refusal()), "an unsocketed element was assigned");
        sigExpect("locked".equals(s6.assign(0, 3, -1, 0b00111).refusal()) && "locked".equals(s6.assign(0, 5, -1, all).refusal()) && "locked".equals(s6.assign(0, -2, -1, all).refusal()), "a locked ability took an element");
        var a = s6.assign(0, 1, -1, all).value().assign(1, 1, -1, all).value();          // Stone and Earth on the Dash
        sigExpect(a.maskOn(1) == 0b000011 && a.abilityOf(0) == 1 && a.abilityOf(1) == 1 && a.abilityOf(2) == -1, "two on one ability");
        var third = a.assign(2, 1, -1, all);
        sigExpect("element_full".equals(third.refusal()) && third.value().equals(a), "a third element on a full ability, no bump");
        sigExpect("element_full".equals(a.assign(2, 1, 2, all).refusal()) && "element_full".equals(a.assign(2, 1, 7, all).refusal()), "a bump that is not on the ability");
        // a swap: Sand (on the Rift) takes the Dash's place for Earth, which goes to the Rift
        var withSand = a.assign(2, 0, -1, all).value();
        var swapped = withSand.assign(2, 1, 1, all);
        sigExpect(swapped.ok() && swapped.value().abilityOf(2) == 1 && swapped.value().abilityOf(1) == 0 && swapped.value().abilityOf(0) == 1
                && swapped.value().maskOn(1) == 0b000101 && swapped.value().maskOn(0) == 0b000010, "a bump swap: " + swapped);
        // a bump from an element that has no ability before goes to none
        var toNone = a.assign(3, 1, 0, all);
        sigExpect(toNone.ok() && toNone.value().abilityOf(0) == -1 && toNone.value().abilityOf(3) == 1 && toNone.value().maskOn(1) == 0b001010, "a bump with nowhere to go: " + toNone);
        // a bump on an ability with room is ignored; the same ability again changes nothing; unassign
        sigExpect(s6.assign(3, 2, 1, all).value().abilityOf(1) == -1 && s6.assign(3, 2, 1, all).value().abilityOf(3) == 2, "a needless bump was used");
        sigExpect(a.assign(0, 1, -1, all).value().equals(a) && a.assign(0, -1, -1, all).value().abilityOf(0) == -1 && a.assign(5, -1, -1, all).ok(), "same ability, unassign");
        // the old ability of a swapped element may be locked now: the bumped one goes to none
        var lockedOld = s6.assign(0, 3, -1, all).value().assign(1, 1, -1, all).value().assign(2, 1, -1, all).value();
        var viaLock = lockedOld.assign(0, 1, 1, 0b00111);
        sigExpect(viaLock.ok() && viaLock.value().abilityOf(1) == -1 && viaLock.value().abilityOf(0) == 1, "a swap into a locked ability: " + viaLock);
        // sanitize: no socket, locked, a third on one ability, a bad slot, extra bits
        var junk = new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(0b000111, (2) | (2 << 3) | (2 << 6) | (4 << 9) | (6 << 12) | (7 << 15));
        var clean = junk.sanitize(0b00111);
        sigExpect(clean.abilityOf(0) == 1 && clean.abilityOf(1) == 1 && clean.abilityOf(2) == -1 && clean.abilityOf(3) == -1 && clean.abilityOf(4) == -1 && clean.abilityOf(5) == -1
                && clean.socketed() == 0b000111 && clean.valid(0b00111) && !junk.valid(0b00111), "sanitize: " + clean);
        sigExpect(new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(0xFFFF, -1).socketed() == 0x3F && new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(0, -1).assign() == 0x3FFFF, "the masks are cut to their bits");

        // 10,000 seeded random sequences keep every invariant
        java.util.Random rnd = new java.util.Random(0x51611L);
        for (int run = 0; run < 10000; run++) {
            var v = none;
            int unlocked = 1 << rnd.nextInt(2) | rnd.nextInt(32);
            for (int step = 0; step < 24; step++) {
                int op = rnd.nextInt(5);
                var before = v;
                if (op == 0) {
                    v = v.socket(rnd.nextInt(6));
                } else if (op == 1) {
                    unlocked = rnd.nextInt(32);
                    v = v.sanitize(unlocked);                                              // the operator lowered the level
                } else {
                    int el = rnd.nextInt(6), ab = rnd.nextInt(7) - 1, bump = rnd.nextInt(7) - 1;
                    var r = v.assign(el, ab, bump, unlocked);
                    if (!r.ok()) sigExpect(r.value().equals(before), "a refused assign changed the value");
                    else sigExpect(ab == -1 ? r.value().abilityOf(el) == -1 : r.value().abilityOf(el) == ab, "assign did not put the element where asked");
                    v = r.value();
                }
                sigExpect(v.valid(unlocked), "run " + run + " step " + step + ": invariants broken by " + op);
                int seen = 0;
                for (int ability = 0; ability < 5; ability++) {
                    int on = v.maskOn(ability);
                    sigExpect(Integer.bitCount(on) <= 2 && (on & ~v.socketed()) == 0 && (on == 0 || (unlocked & (1 << ability)) != 0) && (seen & on) == 0, "an ability breaks a rule: " + v);
                    seen |= on;
                }
            }
        }
        // sanitize of arbitrary garbage always gives a valid value
        for (int i = 0; i < 2000; i++) {
            int unlocked = rnd.nextInt(32);
            var g = new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(rnd.nextInt(), rnd.nextInt()).sanitize(unlocked);
            sigExpect(g.valid(unlocked) && g.sanitize(unlocked).equals(g), "sanitize is not idempotent or not valid");
        }
        // the codecs round trip (a disk copy, the wire)
        for (int i = 0; i < 500; i++) {
            var v = new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(rnd.nextInt(64), rnd.nextInt(1 << 18));
            var back = me.lovkar.wakingworld.titanspear.sigil.SpearSigils.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE,
                    me.lovkar.wakingworld.titanspear.sigil.SpearSigils.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, v).getOrThrow()).getOrThrow();
            sigExpect(back.equals(v), "the codec round trip");
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            me.lovkar.wakingworld.titanspear.sigil.SpearSigils.STREAM_CODEC.encode(buf, v);
            sigExpect(me.lovkar.wakingworld.titanspear.sigil.SpearSigils.STREAM_CODEC.decode(buf).equals(v) && buf.readableBytes() == 0 && buf.capacity() > 0, "the stream codec round trip");
        }

        // the rider rule: per element at most 40 % of H, both together 60 %, a splash 40 %, Chill 2 a cast (one more when Soaked)
        sigRiders(rnd);
        // Strain is at most 30 % of a hit, Stone the most; Grove adds none; the Titan's is halved
        float strainMax = 0F;
        for (int e = 0; e < 6; e++) strainMax = Math.max(strainMax, me.lovkar.wakingworld.titanspear.sigil.ElementTable.strainShare(e));
        sigExpect(Math.abs(strainMax - 0.30F) < 1.0E-6 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.strainShare(5) == 0F
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.strainShare(0) == 0.30F && me.lovkar.wakingworld.titanspear.sigil.ElementTable.strainShare(2) == 0.10F
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.TITAN_STRAIN == 0.5F && me.lovkar.wakingworld.titanspear.sigil.ElementTable.TITAN_GAP == 20, "Strain shares");
        for (me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site site : me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site.values()) {
            sigExpect(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashShare(site) <= me.lovkar.wakingworld.titanspear.sigil.ElementTable.SPLASH_CAP, "a splash is worth more than 40 % at " + site);
            // the element power (config 0-3) never lifts a splash past 40 % of its source hit
            for (double power = 0.0; power <= 3.0 + 1.0E-9; power += 0.25) {
                float splash = me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashShare(site), 9F, power);
                sigExpect(splash >= 0F && splash <= 0.40F * 9F + 1.0E-5F, "a splash at power " + power + " is worth " + splash + " of a 9 at " + site);
            }
        }
        sigExpect(Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(0.40F, 9F, 1.0) - 3.6F) < 1.0E-5F
                && Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(0.30F, 4F, 1.0) - 1.2F) < 1.0E-5F
                && Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(0.30F, 4F, 3.0) - 1.6F) < 1.0E-5F
                && Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(0.40F, 9F, 0.5) - 1.8F) < 1.0E-5F
                && Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(me.lovkar.wakingworld.titanspear.sigil.ElementTable.SLAM_BAND_SHARE, 7F, 1.0) - 2.8F) < 1.0E-5F
                && Math.abs(me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(me.lovkar.wakingworld.titanspear.sigil.ElementTable.SLAM_BAND_SHARE, 7F, 3.0) - 2.8F) < 1.0E-5F
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.splashAmount(0.40F, 9F, 0.0) == 0F, "the splash amount: 40 % of 9 = 3.6, 30 % of 4 = 1.2 (1.6 at power 3, the cap), half at power 0.5, the Slam band 2.8 of a 7 at any power above 1");
        // the table's headline numbers (sigil plan 3)
        sigExpect(me.lovkar.wakingworld.titanspear.sigil.ElementTable.rootSeconds(me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site.RIFT_HIT, 0) == 2.0
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.rootSeconds(me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site.SLAM, 2.0) == 2.5
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.rootSeconds(me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site.SLAM, 5.0) == 1.5
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.chillStacks(me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site.CHAIN, 0) == 2
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.healCap(2) == 2.0F && me.lovkar.wakingworld.titanspear.sigil.ElementTable.healCap(4) == 4.0F
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.crackedSeconds(4) == 6.0 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.regenTicks(0) == 60
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.regenTicks(4) == 80 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.regenTicks(1) == 0, "the table's numbers");

        // the dual cooldown: +2 s for two elements, nothing for none or one (Rift 10, Dash 8, Volley 9, Chain 10, Slam 14)
        int[] seconds = {8, 6, 7, 8, 12};
        int[] dual = {10, 8, 9, 10, 14};
        for (me.lovkar.wakingworld.titanspear.Ability ab : me.lovkar.wakingworld.titanspear.Ability.values()) {
            int base = seconds[ab.index()] * 20;
            sigExpect(me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0b000011, base, 2) == dual[ab.index()] * 20
                    && me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0b100000, base, 2) == base
                    && me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0, base, 2) == base
                    && me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0b101000, base, 0) == base, "dual cooldown of " + ab);
        }
        // the hold immunity and the soft rules against players
        sigExpect(me.lovkar.wakingworld.titanspear.sigil.ElementTable.holdImmuneUntil(100, 80) == 180
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.pvpRootTicks(2.0, 0.5) == 20 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.pvpRootTicks(1.0, 0.5) == 10
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.pvpRootTicks(5.0, 1.0) == 20 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.pvpRootTicks(2.0, 0.0) == 0
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.PVP_FREEZE_TICKS == 15 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.FREEZE_TICKS == 30
                && me.lovkar.wakingworld.titanspear.sigil.ElementTable.BLIND_TICKS == 10 && me.lovkar.wakingworld.titanspear.sigil.ElementTable.BLIND_GAP == 160, "hold immunity and PvP arithmetic");

        // the price's sigil term: 1,280 -> 1,300 with three, 1,760 -> 1,750 with six; the round-2 prices hold
        sigExpect(me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0, 3, 0.20) == 1300 && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0, 6, 0.20) == 1750
                && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0, 0, 0.20) == 800 && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0, 6, 0.0) == 800
                && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0) == 800 && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 5, 1, 5, true, 10) == 3500
                && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(100000, 5, 1, 5, true, 10, 6, 0.20) == 100000 && me.lovkar.wakingworld.titanspear.SpearPrice.suggest(800, 2, 5, 5, true, 0, 99, 1.0) == 5600,
                "the sigil term of the price");

        // the wire: kinds 11-14 under 100 bytes, and the element tag
        int[] big = {1_000_000, 1_000_001, 1_000_002, 1_000_003, 1_000_004};
        int[] longs = {2_000_000_000, 100, 100, 100, 100};
        net.minecraft.world.phys.Vec3 far = new net.minecraft.world.phys.Vec3(-29_999_000.5, 319.5, 29_999_000.5);
        for (byte kind : new byte[]{me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_START, me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_END,
                me.lovkar.wakingworld.titanspear.SpearFx.ELEMENT_APPLY, me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_ABORT}) {
            var fx = new me.lovkar.wakingworld.titanspear.SpearFx(kind, 1_000_000, far, far, big, longs, me.lovkar.wakingworld.titanspear.SpearFx.tag(rnd.nextLong(), 63));
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            me.lovkar.wakingworld.titanspear.SpearFx.CODEC.encode(buf, fx);
            sigExpect(buf.readableBytes() < 100, "kind " + kind + " is " + buf.readableBytes() + " bytes");
            var back = me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(buf);
            sigExpect(back.kind() == kind && back.seed() == fx.seed() && java.util.Arrays.equals(back.ids(), big), "kind " + kind + " does not round trip");
        }
        sigExpect(me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_START == 11 && me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_END == 12
                && me.lovkar.wakingworld.titanspear.SpearFx.ELEMENT_APPLY == 13 && me.lovkar.wakingworld.titanspear.SpearFx.SOCKET_ABORT == 14, "the kind numbers");
        for (int i = 0; i < 2000; i++) {
            long seed = rnd.nextLong();
            sigExpect(me.lovkar.wakingworld.titanspear.SpearFx.elementsOf(me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, 0)) == 0
                    && (me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, 0) & ((1L << 57) - 1)) == (seed & ((1L << 57) - 1))
                    && me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, 0) >= 0L, "tag with mask 0");
            int mask = rnd.nextInt(256);
            long t = me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, mask);
            sigExpect(me.lovkar.wakingworld.titanspear.SpearFx.elementsOf(t) == (mask & 63) && (t & ((1L << 57) - 1)) == (seed & ((1L << 57) - 1)), "tag with a mask");
        }

        // the ritual: phase starts in order, the commit twenty ticks before the end, the commit is its own phase
        sigExpect(0 < me.lovkar.wakingworld.titanspear.sigil.SigilRite.RISE && me.lovkar.wakingworld.titanspear.sigil.SigilRite.RISE < me.lovkar.wakingworld.titanspear.sigil.SigilRite.DRAW
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.DRAW < me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT < me.lovkar.wakingworld.titanspear.sigil.SigilRite.TICKS
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT == me.lovkar.wakingworld.titanspear.sigil.SigilRite.TICKS - 20
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.TICKS == 100 && me.lovkar.wakingworld.titanspear.sigil.SigilRite.RISE == 12
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.DRAW == 40 && me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT == 80, "the rite's constants");
        int[] firstOf = new int[5];
        java.util.Arrays.fill(firstOf, -1);
        int lastOrdinal = 0;
        for (int t = 0; t < me.lovkar.wakingworld.titanspear.sigil.SigilRite.TICKS; t++) {
            int o = me.lovkar.wakingworld.titanspear.sigil.SigilRite.phaseAt(t).ordinal();
            sigExpect(o >= lastOrdinal, "the phases go backwards at " + t);
            lastOrdinal = o;
            if (firstOf[o] < 0) firstOf[o] = t;
        }
        sigExpect(firstOf[0] == 0 && firstOf[1] == 12 && firstOf[2] == 40 && firstOf[3] == 80 && firstOf[4] == 81
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.phaseAt(me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT) == me.lovkar.wakingworld.titanspear.sigil.SigilRite.Phase.BIND
                && me.lovkar.wakingworld.titanspear.sigil.SigilRite.phaseAt(me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT - 1) == me.lovkar.wakingworld.titanspear.sigil.SigilRite.Phase.DRAW, "the phase starts " + java.util.Arrays.toString(firstOf));

        sigilData();
        System.out.println("sigils: elements, rules (10,000 random runs), codecs, rider caps, dual cooldown, price, wire kinds 11-14, tag, rite phases, data");
    }

    /** 10,000 seeded random casts against one target: the caps of sigil plan 2, rule 3, and the Chill rule. */
    private static void sigRiders(java.util.Random rnd) {
        for (int run = 0; run < 10000; run++) {
            var tally = new me.lovkar.wakingworld.titanspear.sigil.ElementTable.Tally();
            boolean soaked = rnd.nextBoolean();
            int hits = 1 + rnd.nextInt(8);
            for (int h = 0; h < hits; h++) {
                float base = 0.5F + rnd.nextFloat() * 20F;
                var plan = tally.plan(base);
                var fold = new me.lovkar.wakingworld.titanspear.sigil.ElementTable.Fold();
                fold.base = base;
                for (int e = 0; e < 6; e++) if (rnd.nextInt(3) == 0) fold.rider[e] = plan.give(e, rnd.nextFloat() * 0.8F * base);
                tally.commit(fold);
                float pair = 0F;
                for (int e = 0; e < 6; e++) {
                    sigExpect(tally.paid[e] <= 0.40F * tally.h + 1.0E-3F, "an element paid more than 40 % of H");
                    pair += tally.paid[e];
                }
                sigExpect(pair <= 0.60F * tally.h + 1.0E-3F && Math.abs(pair - tally.pairPaid) < 1.0E-3F, "the elements paid more than 60 % of H together");
                int given = tally.giveChill(1 + rnd.nextInt(3), soaked);
                sigExpect(given >= 0 && tally.chill <= (soaked ? 3 : 2), "more than 2 Chill stacks a cast (3 when Soaked)");
            }
        }
        // the plan's own pair: Stone (30 %) and a Shatter (30 %) together are exactly the 60 % cap, then nothing more
        var t = new me.lovkar.wakingworld.titanspear.sigil.ElementTable.Tally();
        var p = t.plan(10F);
        float stone = p.give(0, 3F), shatter = p.give(3, 3F), more = p.give(2, 3F);
        sigExpect(Math.abs(stone - 3F) < 1.0E-5F && Math.abs(shatter - 3F) < 1.0E-5F && more < 1.0E-5F, "Stone + Ice at the pair cap: " + stone + " " + shatter + " " + more);
        // one element alone is held at 40 %
        var q = new me.lovkar.wakingworld.titanspear.sigil.ElementTable.Tally().plan(10F);
        sigExpect(Math.abs(q.give(1, 9F) - 4F) < 1.0E-5F, "one element above 40 % of H");
        // Ice alone never freezes in one cast; Sea (Soaked) is the one coupling
        var c = new me.lovkar.wakingworld.titanspear.sigil.ElementTable.Tally();
        sigExpect(c.giveChill(2, false) == 2 && c.giveChill(1, false) == 0 && c.chill == 2 && c.chillRoom(true) == 1 && c.giveChill(1, true) == 1 && c.chill == 3, "the Chill rule");
    }

    /** The data files of the sigils: the damage type, the two tags, the advancement and the lines of the lang file. */
    private static void sigilData() {
        java.nio.file.Path data = java.nio.file.Paths.get("resources", "data");
        java.nio.file.Path assets = java.nio.file.Paths.get("resources", "assets", "wakingworld");
        try {
            com.google.gson.JsonObject type = fxJson(data.resolve("wakingworld/damage_type/spear_element.json"));
            sigExpect("wakingworld.spear_element".equals(type.get("message_id").getAsString()), "the damage type's message id");
            java.util.function.Function<String, java.util.List<String>> values = f -> {
                try {
                    java.util.List<String> out = new java.util.ArrayList<>();
                    for (com.google.gson.JsonElement e : fxJson(data.resolve(f)).getAsJsonArray("values")) out.add(e.getAsString());
                    return out;
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
            };
            sigExpect(values.apply("minecraft/tags/damage_type/bypasses_cooldown.json").equals(java.util.List.of("wakingworld:void_shard")), "bypasses_cooldown is not exactly [void_shard]");
            sigExpect(values.apply("minecraft/tags/damage_type/no_knockback.json").contains("wakingworld:spear_element")
                    && !fxJson(data.resolve("minecraft/tags/damage_type/no_knockback.json")).get("replace").getAsBoolean(), "no_knockback does not hold spear_element, or replaces the vanilla tag");
            com.google.gson.JsonObject adv = fxJson(data.resolve("wakingworld/advancement/titan_spear_sealed.json"));
            sigExpect("wakingworld:titan_spear".equals(adv.get("parent").getAsString()) && !adv.getAsJsonObject("display").get("announce_to_chat").getAsBoolean()
                    && "minecraft:impossible".equals(adv.getAsJsonObject("criteria").getAsJsonObject("sealed").get("trigger").getAsString()), "the sealed advancement");
            com.google.gson.JsonObject lang = fxJson(assets.resolve("lang/en_us.json"));
            String[] keys = {"hollow", "foreign", "unbound", "busy", "no_sigil", "already_socketed", "element_full", "not_socketed", "locked", "restless",
                    "rite_active", "disabled", "too_far", "altar_busy", "altar_blocked", "altar_gone"};
            for (String k : keys) sigExpect(lang.has("chat.wakingworld.titan_spear.sigil." + k), "no lang line for the refusal " + k);
            for (String k : new String[]{"death.attack.wakingworld.spear_element", "death.attack.wakingworld.spear_element.item", "advancement.wakingworld.titan_spear_sealed.title",
                    "advancement.wakingworld.titan_spear_sealed.description"}) sigExpect(lang.has(k), "no lang line " + k);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("sigils: " + e, e);
        }
    }

    // ---- the sigil screen, the ritual and the element effects (W11, sigil plan 5.3, 5.4 and 7) ------------------------------------------

    private static void cliExpect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sigil client: " + what);
    }

    /**
     * The vanilla font's advance for each character of its ascii sheet, the way BitmapProvider measures a glyph: the rightmost column with
     * any alpha, + 1, scaled to the provider's height and rounded, + 1; a space is the space provider's 4. Read from the game's own font
     * files (assets/minecraft/font/include/default.json and textures/font/ascii.png, in libs/mc-extra.jar on this classpath).
     */
    private static java.util.Map<Integer, Float> vanillaAdvances() throws java.io.IOException {
        ClassLoader cl = HeadlessCheck.class.getClassLoader();
        com.google.gson.JsonObject def;
        try (java.io.InputStream in = cl.getResourceAsStream("assets/minecraft/font/include/default.json")) {
            cliExpect(in != null, "the vanilla font definition is not on the classpath (libs/mc-extra.jar)");
            def = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        com.google.gson.JsonObject ascii = null;
        for (com.google.gson.JsonElement p : def.getAsJsonArray("providers")) {
            if ("minecraft:font/ascii.png".equals(p.getAsJsonObject().has("file") ? p.getAsJsonObject().get("file").getAsString() : null)) ascii = p.getAsJsonObject();
        }
        cliExpect(ascii != null, "the vanilla font has no ascii sheet");
        java.awt.image.BufferedImage img;
        try (java.io.InputStream in = cl.getResourceAsStream("assets/minecraft/textures/font/ascii.png")) {
            cliExpect(in != null, "the vanilla ascii font sheet is not on the classpath (libs/mc-extra.jar)");
            img = javax.imageio.ImageIO.read(in);
        }
        com.google.gson.JsonArray rows = ascii.getAsJsonArray("chars");
        int cols = rows.get(0).getAsString().codePointCount(0, rows.get(0).getAsString().length());
        int gw = img.getWidth() / cols, gh = img.getHeight() / rows.size();
        float scale = (ascii.has("height") ? ascii.get("height").getAsInt() : 8) / (float) gh;
        java.util.Map<Integer, Float> adv = new java.util.HashMap<>();
        for (int r = 0; r < rows.size(); r++) {
            int[] cps = rows.get(r).getAsString().codePoints().toArray();
            for (int c = 0; c < cps.length; c++) {
                if (cps[c] == 0) continue;
                int width = 0;
                columns:
                for (int x = gw - 1; x >= 0; x--) {
                    for (int y = 0; y < gh; y++) {
                        if ((img.getRGB(c * gw + x, r * gh + y) >>> 24) != 0) {
                            width = x + 1;
                            break columns;
                        }
                    }
                }
                adv.putIfAbsent(cps[c], (float) ((int) (0.5 + width * scale) + 1));
            }
        }
        adv.put((int) ' ', 4.0F);
        return adv;
    }

    /**
     * What the client of the sigils stands on, without a game: the sounds (twelve ids, each with its OGG, its volume, its subtitle and its
     * {@code WakingSounds} entry), the lang keys the screen can show (a literal table, 30 effect lines among them, and every key the sources use),
     * the screen's refusal mapping (every refusal kind the server's handlers can answer with has a line; a dropped value has none), the client's
     * index of who kneels at which altar (set, replaced, cleared with the altar and with the screen), the ghost's timeline against the server's
     * phase starts, the element tags of a seed, the six inlays of the models, and the textures of tools/textures/sigil_fx.py by size.
     */
    private static void checkSigilClient() {
        java.nio.file.Path assets = java.nio.file.Paths.get("resources", "assets", "wakingworld");
        java.nio.file.Path src = java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld");
        String[] ids = {"sigil_open", "sigil_hold", "sigil_call", "sigil_draw", "sigil_bind", "sigil_break", "element_stone", "element_earth", "element_sand",
                "element_ice", "element_sea", "element_grove"};
        try {
            com.google.gson.JsonObject lang = fxJson(assets.resolve("lang/en_us.json"));
            // 1. sounds: sounds.json parses, every id has its OGG (named in the entry), a volume, a subtitle that exists, and a WakingSounds registration
            com.google.gson.JsonObject sounds = fxJson(assets.resolve("sounds.json"));
            String soundsJava = java.nio.file.Files.readString(src.resolve("WakingSounds.java"));
            for (String id : ids) {
                com.google.gson.JsonObject e = sounds.getAsJsonObject("item.titan_spear." + id);
                cliExpect(e != null, "sounds.json has no item.titan_spear." + id);
                com.google.gson.JsonObject entry = e.getAsJsonArray("sounds").get(0).getAsJsonObject();
                cliExpect(("wakingworld:item/titan_spear/" + id).equals(entry.get("name").getAsString()), id + " names the sound " + entry.get("name").getAsString());
                double volume = entry.get("volume").getAsDouble();
                cliExpect(volume >= 0.05 && volume <= 1.0, id + " has the volume " + volume);
                cliExpect(java.nio.file.Files.isRegularFile(assets.resolve("sounds/item/titan_spear/" + id + ".ogg")), id + ".ogg is missing");
                String sub = e.get("subtitle").getAsString();
                cliExpect(("subtitles.wakingworld.item.titan_spear." + id).equals(sub) && lang.has(sub), id + " has no subtitle line");
                cliExpect(soundsJava.contains("sound(\"item.titan_spear." + id + "\")"), id + " is not registered in WakingSounds");
            }
            // 2. the lang keys of the screen: the literal tables, 16 refusals, 30 effect lines, and every key the sources name
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int e = 0; e < 6; e++) {
                for (String k : new String[]{me.lovkar.wakingworld.titanspear.sigil.SigilText.name(e), me.lovkar.wakingworld.titanspear.sigil.SigilText.rule(e),
                        me.lovkar.wakingworld.titanspear.sigil.SigilText.sigilItem(e)}) {
                    cliExpect(k != null && lang.has(k), "no lang line " + k + " (element " + e + ")");
                    cliExpect(seen.add(k), k + " is shared between two elements");
                }
                for (int a = 0; a < 5; a++) {
                    String k = me.lovkar.wakingworld.titanspear.sigil.SigilText.fx(e, a);
                    cliExpect(k != null && lang.has(k) && seen.add(k), "the effect line of element " + e + " on ability " + a + " is " + k);
                }
            }
            cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilText.fx(6, 0) == null && me.lovkar.wakingworld.titanspear.sigil.SigilText.fx(0, 5) == null && me.lovkar.wakingworld.titanspear.sigil.SigilText.name(-1) == null,
                    "a table answers for an index outside it");
            java.util.regex.Pattern keyUse = java.util.regex.Pattern.compile("\"((?:gui|chat)\\.wakingworld\\.(?:titan_spear\\.sigil|spear_handover)[a-z_0-9.]*)\"");
            int used = 0;
            try (var walk = java.nio.file.Files.walk(src)) {
                for (java.nio.file.Path p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                    java.util.regex.Matcher m = keyUse.matcher(java.nio.file.Files.readString(p));
                    while (m.find()) {
                        used++;
                        cliExpect(lang.has(m.group(1)), p.getFileName() + " uses the key " + m.group(1) + ", which en_us.json does not have");
                    }
                }
            }
            cliExpect(used >= 40, "only " + used + " sigil or hand-over lang keys are used in the sources");
            // 3. the refusal mapping: every kind the server's handlers can answer with has a line, a dropped value has none
            String[] kinds = me.lovkar.wakingworld.titanspear.sigil.SigilText.REFUSALS;
            cliExpect(kinds.length == 16, "the screen knows " + kinds.length + " refusal kinds");
            for (String k : kinds) {
                String line = me.lovkar.wakingworld.titanspear.sigil.SigilText.refusal(k);
                cliExpect(line != null && ("chat.wakingworld.titan_spear.sigil." + k).equals(line) && lang.has(line), "the refusal " + k + " maps to " + line);
            }
            cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilText.refusal(me.lovkar.wakingworld.titanspear.sigil.SigilSessions.BAD) == null
                    && me.lovkar.wakingworld.titanspear.sigil.SigilText.refusal(null) == null && me.lovkar.wakingworld.titanspear.sigil.SigilText.refusal("no_such_kind") == null,
                    "a dropped or unknown value got a line");
            java.util.Set<String> asked = new java.util.TreeSet<>();
            java.util.regex.Pattern kind = java.util.regex.Pattern.compile("(?:refused\\(p, |Gated\\.no\\(|new Result\\(this, |return refused\\(p, )\"([a-z_]+)\"");
            for (String file : new String[]{"titanspear/sigil/SigilSessions.java", "titanspear/sigil/SpearSigils.java", "titanspear/TitanSpears.java"}) {
                java.util.regex.Matcher m = kind.matcher(java.nio.file.Files.readString(src.resolve(file)));
                while (m.find()) asked.add(m.group(1));
            }
            java.util.regex.Matcher say = java.util.regex.Pattern.compile("case \"([a-z_]+)\" -> Component\\.translatable\\(\"chat\\.wakingworld\\.titan_spear\\.sigil\\.").matcher(
                    java.nio.file.Files.readString(src.resolve("ritual/SigilAltars.java")));
            while (say.find()) asked.add(say.group(1));
            cliExpect(asked.size() >= 14, "found only " + asked + " refusal kinds in the server's handlers");
            for (String k : asked) cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilText.refusal(k) != null, "the server can refuse with " + k + " and the screen has no line for it");
            // 4. the client's index of who kneels at which altar: set, replaced, cleared with the altar, with the screen and with the session
            net.minecraft.core.GlobalPos a = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new net.minecraft.core.BlockPos(10, 64, 10));
            net.minecraft.core.GlobalPos b = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, new net.minecraft.core.BlockPos(20, 64, 20));
            java.util.UUID p1 = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"), p2 = java.util.UUID.fromString("00000000-0000-0000-0000-000000000002");
            me.lovkar.wakingworld.ritual.ClientOccupants.clear();
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1) && me.lovkar.wakingworld.ritual.ClientOccupants.size() == 0, "the index starts with somebody in it");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p1);
            cliExpect(me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1) && a.equals(me.lovkar.wakingworld.ritual.ClientOccupants.altarOf(p1)), "an update that names a player did not hide his hand");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p2);                                          // the altar now names somebody else: the first is no longer shown kneeling
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1) && me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p2), "an altar that changes occupant kept the old one hidden");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, null);                                        // the update packet says nobody
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p2) && me.lovkar.wakingworld.ritual.ClientOccupants.size() == 0, "an update with no occupant did not show the hand again");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p1);
            me.lovkar.wakingworld.ritual.ClientOccupants.update(b, p1);                                          // he kneels at one altar only: the first one let go of him
            cliExpect(b.equals(me.lovkar.wakingworld.ritual.ClientOccupants.altarOf(p1)) && me.lovkar.wakingworld.ritual.ClientOccupants.size() == 1, "a player is indexed at two altars");
            me.lovkar.wakingworld.ritual.ClientOccupants.forget(a);
            cliExpect(me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1), "forgetting another altar let go of him");
            me.lovkar.wakingworld.ritual.ClientOccupants.forget(b);                                              // his altar was broken or unloaded on this client
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1), "a broken altar kept its occupant's hand hidden");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p1);
            me.lovkar.wakingworld.ritual.SigilAltarBlockEntity.forgetClientOccupant(p1);                         // SigilState(close) on the holder's own client
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1) && me.lovkar.wakingworld.ritual.SigilAltarBlockEntity.clientAltarOf(p1) == null, "the close of the session left him kneeling");
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p1);
            me.lovkar.wakingworld.ritual.ClientOccupants.update(b, p2);
            me.lovkar.wakingworld.ritual.SigilAltarBlockEntity.clearClientIndex();                               // a logout or a new world
            cliExpect(me.lovkar.wakingworld.ritual.ClientOccupants.size() == 0, "a logout left somebody in the index");
            // a change of level drops the old level's chunks without unloading them one by one: an altar of another dimension is forgotten,
            // and one that is not is never read for a player drawn in another dimension
            net.minecraft.core.GlobalPos n = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.NETHER, new net.minecraft.core.BlockPos(10, 64, 10));
            me.lovkar.wakingworld.ritual.ClientOccupants.update(a, p1);
            me.lovkar.wakingworld.ritual.ClientOccupants.update(n, p2);
            cliExpect(me.lovkar.wakingworld.ritual.ClientOccupants.kneelsIn(p1, net.minecraft.world.level.Level.OVERWORLD)
                    && !me.lovkar.wakingworld.ritual.ClientOccupants.kneelsIn(p1, net.minecraft.world.level.Level.NETHER), "an altar is read for a player in another dimension");
            me.lovkar.wakingworld.ritual.ClientOccupants.keepDimension(net.minecraft.world.level.Level.NETHER);   // this client went through a portal
            cliExpect(!me.lovkar.wakingworld.ritual.ClientOccupants.kneels(p1) && me.lovkar.wakingworld.ritual.ClientOccupants.kneelsIn(p2, net.minecraft.world.level.Level.NETHER),
                    "a change of level kept the old dimension's kneeler hidden, or forgot the new one's");
            me.lovkar.wakingworld.ritual.SigilAltarBlockEntity.clearClientIndex();
            // the places that call them: the block entity forgets in setRemoved and onChunkUnloaded, the client clears on logout, the screen forgets on close
            String be = java.nio.file.Files.readString(src.resolve("ritual/SigilAltarBlockEntity.java")).replace("\r\n", "\n");
            cliExpect(java.util.regex.Pattern.compile("public void setRemoved\\(\\) \\{\\s*forget\\(\\);").matcher(be).find(), "setRemoved does not forget the altar on the client");
            cliExpect(java.util.regex.Pattern.compile("public void onChunkUnloaded\\(\\) \\{\\s*forget\\(\\);").matcher(be).find(), "onChunkUnloaded does not forget the altar on the client");
            cliExpect(java.util.regex.Pattern.compile("private void reindex\\(\\)[^}]*ClientOccupants\\.update").matcher(be).find(), "the block entity's update tag does not reach the client index");
            cliExpect(java.nio.file.Files.readString(src.resolve("client/WakingWorldClient.java")).contains("SigilAltarBlockEntity.clearClientIndex()"), "the client does not clear the index on a logout");
            String screen = java.nio.file.Files.readString(src.resolve("client/spear/SigilScreen.java"));
            cliExpect(screen.contains("SigilAltarBlockEntity.forgetClientOccupant(mc.player.getUUID())") && screen.contains("WakingNet.SIGIL_CLOSE"), "the screen does not forget the kneeling holder on SigilState(close)");
            String hands = java.nio.file.Files.readString(src.resolve("client/spear/SigilHands.java"));
            cliExpect(hands.contains("ClientOccupants.kneelsIn(") && !hands.contains("getGameTime") && !hands.toLowerCase().contains("timeout"), "the hand hiding reads something besides the altar's index, or has a timer");
            cliExpect(hands.contains("ClientOccupants.keepDimension("), "the hand hiding does not forget the altars of a level this client left");
            // 5. the ghost's timeline against the server's phase starts, and the tags of the elements in a seed
            float lift = me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.GHOST_LIFT;
            int rise = me.lovkar.wakingworld.titanspear.sigil.SigilRite.RISE, draw = me.lovkar.wakingworld.titanspear.sigil.SigilRite.DRAW, commit = me.lovkar.wakingworld.titanspear.sigil.SigilRite.COMMIT,
                    total = me.lovkar.wakingworld.titanspear.sigil.SigilRite.TICKS;
            cliExpect(0 < rise && rise < draw && draw < commit && commit < total && commit == total - 20, "the rite's phase starts are out of order");
            cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(0) == 0.0F && me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(rise) == 0.0F
                    && Math.abs(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(draw) - lift) < 1.0E-4F && Math.abs(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(commit) - lift) < 1.0E-4F
                    && me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(total) == 0.0F && me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(total - 2) < 1.0E-3F, "the ghost does not rise over the Rise, stay for the Draw and come down after the commit");
            float last = 0.0F;
            for (float t = rise; t <= draw; t += 0.25F) {
                cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(t) >= last - 1.0E-6F, "the ghost sinks during the Rise at " + t);
                last = me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.lift(t);
            }
            cliExpect(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.spin(rise) == 0.0F && Math.abs(me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.spin(rise + 10) - 40.0F) < 1.0E-4F
                    && me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.spin(total) == me.lovkar.wakingworld.titanspear.sigil.SigilTimeline.spin(commit), "the ghost's spin is not 4 degrees a tick from the Rise to the commit");
            for (int mask = 0; mask < 64; mask++) {
                for (long seed : new long[]{0L, 123456789L, (1L << 57) - 1L, Long.MIN_VALUE >>> 6}) {
                    me.lovkar.wakingworld.titanspear.SpearFx fx = me.lovkar.wakingworld.titanspear.SpearFx.of((byte) 0, -1, net.minecraft.world.phys.Vec3.ZERO, net.minecraft.world.phys.Vec3.ZERO,
                            me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, mask));
                    cliExpect(me.lovkar.wakingworld.client.fx.SpearFxClient.elementsOf(fx) == mask && me.lovkar.wakingworld.client.spear.ElementFx.elementsOf(fx) == mask, "a seed tagged " + mask + " reads back as " + me.lovkar.wakingworld.client.fx.SpearFxClient.elementsOf(fx));
                    cliExpect(me.lovkar.wakingworld.client.spear.ElementFx.listOf(mask).length == Integer.bitCount(mask), "the element list of " + mask);
                }
            }
            for (int e = 0; e < 6; e++) {
                cliExpect(me.lovkar.wakingworld.client.spear.ElementFx.colour(e) == me.lovkar.wakingworld.ritual.Rites.color(me.lovkar.wakingworld.ritual.Rites.LANDS[e]), "the colour of element " + e);
                cliExpect(Math.abs(me.lovkar.wakingworld.client.spear.ElementFx.glyphU(e)[0] - e / 6.0F) < 1.0E-6F, "the glyph sheet's place of element " + e);
            }
            cliExpect(me.lovkar.wakingworld.client.spear.ElementFx.tone(0b001010, 0) == me.lovkar.wakingworld.client.spear.ElementFx.colour(1) && me.lovkar.wakingworld.client.spear.ElementFx.tone(0b001010, 1) == me.lovkar.wakingworld.client.spear.ElementFx.colour(3)
                    && me.lovkar.wakingworld.client.spear.ElementFx.tone(0b001010, 2) == me.lovkar.wakingworld.client.spear.ElementFx.colour(1), "two elements do not alternate in turn");
            // the targets the marks go over: the server sends ElementHooks.Cast.ids() and ticks() as they are in CHAIN_END, SLAM_IMPACT and ELEMENT_APPLY
            // (Chain.java, Slam.java, ElementHooks.finish), so all three read them from index 0; CHAIN_THROW's ids are the hook's state, target and box
            net.minecraft.world.phys.Vec3 o = net.minecraft.world.phys.Vec3.ZERO;
            long tagged = me.lovkar.wakingworld.titanspear.SpearFx.tag(77L, 0b001001);
            for (byte fxKind : new byte[]{me.lovkar.wakingworld.titanspear.SpearFx.CHAIN_END, me.lovkar.wakingworld.titanspear.SpearFx.SLAM_IMPACT,
                    me.lovkar.wakingworld.titanspear.SpearFx.ELEMENT_APPLY}) {
                for (int[] targets : new int[][]{{41}, {41, 42}, {41, 42, 43, 44, 45}}) {
                    int[] durations = new int[targets.length];
                    java.util.Arrays.fill(durations, 60);
                    me.lovkar.wakingworld.titanspear.SpearFx fx = new me.lovkar.wakingworld.titanspear.SpearFx(fxKind, 7, o, o, targets, durations, tagged);
                    cliExpect(java.util.Arrays.equals(me.lovkar.wakingworld.client.spear.ElementFx.statusTargets(fx), targets),
                            "the marks of kind " + fxKind + " go over " + java.util.Arrays.toString(me.lovkar.wakingworld.client.spear.ElementFx.statusTargets(fx)) + ", not the status targets " + java.util.Arrays.toString(targets));
                }
            }
            cliExpect(me.lovkar.wakingworld.client.spear.ElementFx.statusTargets(new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.CHAIN_THROW, 7, o, o,
                    new int[]{0, 41, 2}, new int[]{3}, tagged)).length == 0, "a chain's throw is read as status targets");
            String elementFx = java.nio.file.Files.readString(src.resolve("client/spear/ElementFx.java"));
            cliExpect(elementFx.split("marks\\(mask, statusTargets\\(fx\\), fx\\.ticks\\(\\), preview\\)", -1).length - 1 == 3 && !elementFx.contains("fx.ids()[1]"),
                    "the marks of the Chain, the Slam and ELEMENT_APPLY do not all read the status targets the server sends");
            // the bind panel's question (plan 5.3) fits the panel: each element's sentence, wrapped with the vanilla font's own glyph widths at the
            // screen's text width (Font.split is StringSplitter.splitLines), is at most the lines the panel draws above its label
            int confirmW = pngSize(assets.resolve("textures/gui/sigil/confirm.png"))[0];
            cliExpect(me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_TEXT_X >= 4
                    && 2 * me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_TEXT_X + me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_TEXT_W == confirmW,
                    "the bind panel's text is not centred inside its frame");
            java.util.Map<Integer, Float> advances = vanillaAdvances();
            net.minecraft.client.StringSplitter splitter = new net.minecraft.client.StringSplitter((cp, style) -> advances.getOrDefault(cp, 6.0F));
            String ask = lang.get("gui.wakingworld.titan_spear.sigil.confirm").getAsString();
            for (int e = 0; e < 6; e++) {
                String text = String.format(java.util.Locale.ROOT, ask, lang.get(me.lovkar.wakingworld.titanspear.sigil.SigilText.sigilItem(e)).getAsString());
                java.util.List<net.minecraft.network.chat.FormattedText> lines = splitter.splitLines(net.minecraft.network.chat.FormattedText.of(text),
                        me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_TEXT_W, net.minecraft.network.chat.Style.EMPTY);
                cliExpect(lines.size() <= me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_LINES, "the bind panel shows only "
                        + me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_LINES + " of the " + lines.size() + " lines of '" + text + "' at "
                        + me.lovkar.wakingworld.client.spear.SigilScreen.CONFIRM_TEXT_W + " px");
            }
            // 6. the textures of sigil_fx.py: sizes (the generator asserts the rest), and the smooth twins the glow switch picks
            Object[][] sizes = {{"gui/sigil/frame", 352, 224}, {"gui/sigil/confirm", 160, 64}, {"gui/sigil/socket", 96, 24}, {"gui/sigil/slot", 72, 18}, {"gui/sigil/spear_plinth", 64, 64},
                    {"gui/sigil/thread", 4, 16}, {"gui/sigil/hold_bar", 80, 6}, {"gui/sigil/glyphs_8", 48, 8}, {"gui/sigil/glyphs_16", 96, 16}, {"gui/sigil/glyphs_32", 192, 32},
                    {"fx/spear/sigil/sigil_ring", 256, 256}, {"fx/spear/sigil/spiral_ribbon", 64, 16}, {"fx/spear/sigil/motes", 64, 96}, {"fx/spear/sigil/decals", 192, 32},
                    {"fx/spear/sigil/dust_sheet", 64, 32}, {"fx/spear/sigil/shatter_ring", 64, 64}, {"item/titan_spear_inlay", 8, 8},
                    {"fx/spear/sigil/spiral_ribbon_smooth", 64, 16}, {"fx/spear/sigil/dust_sheet_smooth", 64, 32},
                    // the element rims on round 2's violet cores (W11R) and their smooth twins: the canvases are the round-2 frames plus the pad of ElementRim's scales
                    {"fx/spear/sigil/rim_ribbon", 32, 16}, {"fx/spear/sigil/rim_tear", 640, 144}, {"fx/spear/sigil/rim_ring", 608, 152}, {"fx/spear/sigil/rim_hook", 40, 40},
                    {"fx/spear/sigil/rim_ribbon_smooth", 32, 16}, {"fx/spear/sigil/rim_tear_smooth", 640, 144}, {"fx/spear/sigil/rim_ring_smooth", 608, 152},
                    {"fx/spear/sigil/rim_hook_smooth", 40, 40}};
            for (Object[] s : sizes) {
                int[] size = pngSize(assets.resolve("textures/" + s[0] + ".png"));
                cliExpect(size[0] == (Integer) s[1] && size[1] == (Integer) s[2], s[0] + " is " + size[0] + "x" + size[1] + ", not " + s[1] + "x" + s[2]);
            }
            // 7. the client keys the effects follow: the glow switch is the round-2 one, and nothing of the sigil effects calls the vanilla particle types
            for (String file : new String[]{"client/spear/SigilScreen.java", "client/spear/SigilRiteFx.java", "client/spear/SigilAltarRenderer.java", "client/spear/SigilHands.java",
                    "client/spear/ElementFx.java", "client/spear/ElementRim.java", "ritual/SigilAltarBlockEntity.java", "ritual/SigilAltarBlock.java", "ritual/SigilAltars.java"}) {
                cliExpect(!java.nio.file.Files.readString(src.resolve(file)).contains("ParticleTypes."), file + " uses the vanilla particle types");
            }
            cliExpect(java.nio.file.Files.readString(src.resolve("client/spear/SigilRiteFx.java")).contains("SpearRenderTypes.glow(\"fx/spear/sigil/spiral_ribbon\")")
                    && java.nio.file.Files.readString(src.resolve("client/spear/ElementFx.java")).contains("SpearRenderTypes.glow(\"fx/spear/sigil/dust_sheet\")"), "the new glows do not go through the glow switch");
            // 8. the element rims on round 2's violet cores (W11R): what a mask draws, that mask 0 draws no rim layer at all, and the five effects read the mask
            checkElementRims(src);
            System.out.println("sigil client: 12 sounds, " + used + " lang keys, 16 refusals mapped (" + asked + "), kneeling index, ghost timeline, element tags, status targets, the bind question in 3 lines of the vanilla font, 27 textures, element rims OK");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("sigil client: " + e, e);
        }
    }

    /**
     * The element rims (sigil plan 7, "element as the outer rim of the violet core, two-tone for two"): the colours {@code ElementRim.colours} picks
     * for a mask (none for 0, the element's {@code Rites.color} for one, both for two, lower element first), that every draw call of the rim
     * returns before touching the renderer when the mask is 0 (a null renderer is never used) and does use it when there are elements, that the
     * Dash, Volley, Chain and Slam effects take the mask from the seed's top bits (the holder's own predicted dash from the stack), and that
     * all five effects call the rim and every rim texture goes through the glow switch.
     */
    private static void checkElementRims(java.nio.file.Path src) throws java.io.IOException {
        int[] colours = {0xD8CFC0, 0xB8843C, 0xF2D27A, 0xA6E6FF, 0x62D8C8, 0x8CE664};
        cliExpect(me.lovkar.wakingworld.client.spear.ElementRim.colours(0).length == 0 && me.lovkar.wakingworld.client.spear.ElementRim.layers(0) == 0, "a spear with no elements has a rim");
        for (int e = 0; e < 6; e++) {
            int[] one = me.lovkar.wakingworld.client.spear.ElementRim.colours(1 << e);
            cliExpect(one.length == 1 && one[0] == colours[e] && me.lovkar.wakingworld.client.spear.ElementRim.layers(1 << e) == 1, "the rim of element " + e + " is " + java.util.Arrays.toString(one));
            for (int f = e + 1; f < 6; f++) {
                int[] two = me.lovkar.wakingworld.client.spear.ElementRim.colours((1 << e) | (1 << f));
                cliExpect(two.length == 2 && two[0] == colours[e] && two[1] == colours[f] && two[0] != two[1], "the two-tone rim of " + e + " and " + f + " is " + java.util.Arrays.toString(two));
            }
        }
        int[] three = me.lovkar.wakingworld.client.spear.ElementRim.colours(0b010101);
        cliExpect(three.length == 2 && three[0] == colours[0] && three[1] == colours[2], "a mask of three draws more than two colours");
        cliExpect(me.lovkar.wakingworld.client.spear.ElementRim.colours(0b1000000).length == 0, "a bit above the six is a rim");
        // mask 0: not one draw call reaches the renderer (a null one is never touched); a mask with elements does reach it
        double[] p = new double[4];
        float[] f = new float[4];
        me.lovkar.wakingworld.client.spear.ElementRim.ribbon(null, 0, p, p, p, f, f, 4, 0.3, 0.9F);
        me.lovkar.wakingworld.client.spear.ElementRim.tear(null, 0, 0, 0, 0, 1, 1, 0.0F, 0.125F, 0.9F);
        me.lovkar.wakingworld.client.spear.ElementRim.ring(null, 0, 0, 0, 0, 3, 0.5, 0.0F, 0.25F, 0.9F);
        me.lovkar.wakingworld.client.spear.ElementRim.hook(null, 0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0.3, 0.25, 0.9F);
        me.lovkar.wakingworld.client.spear.ElementRim.quad(null, 2, "fx/spear/sigil/rim_tear", 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0.0F, 0.0F, 1.0F, 1.0F, 0.9F);
        int reached = 0;
        for (int mask : new int[]{1 << 3, (1 << 2) | (1 << 5)}) {
            try {
                // the tear takes the camera's place from the renderer before it looks up a texture (which would read the client config)
                me.lovkar.wakingworld.client.spear.ElementRim.tear(null, mask, 0, 0, 0, 1, 1, 0.0F, 0.125F, 0.9F);
            } catch (NullPointerException expected) {
                reached++;
            }
        }
        cliExpect(reached == 2, "a rim with elements did not draw (" + reached + " of 2)");
        // the effects read their mask: the top bits of the packet's seed, or the stack for the holder's own dash
        net.minecraft.world.phys.Vec3 a = net.minecraft.world.phys.Vec3.ZERO, b = new net.minecraft.world.phys.Vec3(4.0, 0.0, 0.0);
        long tagged = me.lovkar.wakingworld.titanspear.SpearFx.tag(0x1234L, 0b100100), plain = me.lovkar.wakingworld.titanspear.SpearFx.tag(0x1234L, 0);
        cliExpect(rimMask(new me.lovkar.wakingworld.client.fx.effects.DashFx(a, b, tagged), "elements") == 0b100100 && rimMask(new me.lovkar.wakingworld.client.fx.effects.DashFx(a, b, plain), "elements") == 0
                && rimMask(new me.lovkar.wakingworld.client.fx.effects.DashFx(a, b, 0x7FFFFFFFFFFFFFFFL, 0b001001), "elements") == 0b001001, "the Dash's rim mask");
        me.lovkar.wakingworld.titanspear.SpearFx volley = new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.VOLLEY, 1, a, b, new int[]{-1, -1}, new int[]{4, 6}, tagged);
        cliExpect(rimMask(new me.lovkar.wakingworld.client.fx.effects.VolleyFx(volley), "mask") == 0b100100 && rimMask(new me.lovkar.wakingworld.client.fx.effects.VolleyFx(volley.withSeed(plain)), "mask") == 0, "the Volley's rim mask");
        me.lovkar.wakingworld.titanspear.SpearFx chain = new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.CHAIN_THROW, 1, a, b, new int[]{0, 2, 0}, new int[]{3}, tagged);
        cliExpect(rimMask(new me.lovkar.wakingworld.client.fx.effects.ChainFx(chain), "mask") == 0b100100 && rimMask(new me.lovkar.wakingworld.client.fx.effects.ChainFx(chain.withSeed(plain)), "mask") == 0, "the Chain's rim mask");
        // a Slam in water (radius under 4.5) lays no fissures, so it reads no world
        me.lovkar.wakingworld.titanspear.SpearFx slam = new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.SLAM_IMPACT, 1, a, new net.minecraft.world.phys.Vec3(3.0, 0.0, 0.0), new int[0], new int[0], tagged);
        cliExpect(rimMask(new me.lovkar.wakingworld.client.fx.effects.SlamImpactFx(slam), "mask") == 0b100100 && rimMask(new me.lovkar.wakingworld.client.fx.effects.SlamImpactFx(slam.withSeed(plain)), "mask") == 0, "the Slam's rim mask");
        String rift = java.nio.file.Files.readString(src.resolve("client/fx/effects/RiftFx.java"));
        cliExpect(rift.contains("ElementRim.ribbon(") && rift.contains("ElementRim.tear(") && rift.contains("ElementRim.ring(") && rift.contains("ElementFx.maskOn(spear.getStack(), 0)"), "the Rift does not draw the rim");
        cliExpect(java.nio.file.Files.readString(src.resolve("client/fx/effects/DashFx.java")).contains("ElementRim.ribbon(") && java.nio.file.Files.readString(src.resolve("client/fx/effects/DashFx.java")).contains("ElementRim.tear("), "the Dash does not draw the rim");
        cliExpect(java.nio.file.Files.readString(src.resolve("client/fx/effects/VolleyFx.java")).contains("ElementRim.ribbon("), "the Volley does not draw the rim");
        String chainSrc = java.nio.file.Files.readString(src.resolve("client/fx/effects/ChainFx.java"));
        cliExpect(chainSrc.contains("ElementRim.hook(") && chainSrc.contains("ElementRim.tear("), "the Chain does not draw the rim");
        cliExpect(java.nio.file.Files.readString(src.resolve("client/fx/effects/SlamImpactFx.java")).contains("ElementRim.ring("), "the Slam does not draw the rim");
        String rim = java.nio.file.Files.readString(src.resolve("client/spear/ElementRim.java"));
        cliExpect(rim.contains("SpearRenderTypes.glow(RIBBON)") && rim.contains("SpearRenderTypes.glow(texture)") && !rim.contains("SpearRenderTypes.tex("), "the rim textures do not go through the glow switch");
        String fxSrc = java.nio.file.Files.readString(src.resolve("client/spear/ElementFx.java"));
        cliExpect(fxSrc.contains("WakingConfig.spearElementHalos()") && fxSrc.contains("halos && t < 6.0F") && fxSrc.contains("halos && ring")
                && fxSrc.contains("e == 2 && cloud && halos") && fxSrc.contains("halos && e == 3 && ring"), "the extra halo, ring, Sand cloud and Ice shards are not behind spearElementHalos");
    }

    /** A private int field of a rim-carrying effect, by reflection. */
    private static int rimMask(Object effect, String field) {
        try {
            java.lang.reflect.Field fld = effect.getClass().getDeclaredField(field);
            fld.setAccessible(true);
            return fld.getInt(effect);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("sigil client: " + effect.getClass().getSimpleName() + "." + field + ": " + e, e);
        }
    }

    // ---- round 3 (docs/PLAN-TITAN-SPEAR-3.md section 4.1); each chunk fills only its own method ----------------------------------

    private static void r3Expect(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("round 3: " + what);
    }

    /** R3a1: the charge's rules, the report, SpearReady's new fields, the cooldowns, the relic codecs and the over bit (cases 1, 2, 8, 9, 10, 11). */
    private static void round3a1() {
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var slam = me.lovkar.wakingworld.titanspear.Ability.SLAM;

        // case 1: SpearCharge
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.COMBO_MIN_CHARGE == 2 && me.lovkar.wakingworld.titanspear.SpearCharge.CHARGE_TOLERANCE == 3
                && me.lovkar.wakingworld.titanspear.SpearCharge.REPORT_MAX_AGE == 5, "the charge constants");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.minCharge(rift, false) == 10 && me.lovkar.wakingworld.titanspear.SpearCharge.minCharge(rift, true) == 2
                && me.lovkar.wakingworld.titanspear.SpearCharge.minCharge(slam, false) == 12, "minCharge");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(9, rift, false, 60) == -1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(10, rift, false, 60) == 0.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(35, rift, false, 60) == 0.5F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(60, rift, false, 60) == 1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(200, rift, false, 60) == 1.0F, "fraction: -1 below the minimum, 0 at it, 1 at full and beyond");
        // in a combo the minimum is 2 and full comes as many ticks sooner as the minimum moved
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(1, rift, true, 60) == -1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(2, rift, true, 60) == 0.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(27, rift, true, 60) == 0.5F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(52, rift, true, 60) == 1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(51, rift, true, 60) < 1.0F, "fraction in a combo");
        // a full charge at or below the minimum never divides by zero or runs backwards
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fullPrime(slam, 5) == 13 && me.lovkar.wakingworld.titanspear.SpearCharge.fullPrime(slam, 60) == 60
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(12, slam, false, 12) == 0.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(13, slam, false, 5) == 1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(12, slam, false, 0) == 0.0F, "a full charge at or below the minimum is guarded");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(80, rift, false, 60, 20, true)
                && !me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(79, rift, false, 60, 20, true)
                && !me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(2000, rift, false, 60, 20, false)
                && me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(72, rift, true, 60, 20, true)
                && !me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(71, rift, true, 60, 20, true), "overcharged only with the Void Sigil and full + over held");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(0.5) == 2.5F && me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(0.2) == 1.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(0.0) == 1.0F && me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(1.0) == 5.0F
                && me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(3.0) == 5.0F, "moveScale 0.5 -> 2.5, clamped to 0.2-1.0");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.lerp(4.0, 40.0, 0.5F) == 22.0 && me.lovkar.wakingworld.titanspear.SpearCharge.lerp(4.0, 40.0, 0.0F) == 4.0, "lerp");
        System.out.println("round 3: SpearCharge OK");

        // case 2: reconcile, and the store a release takes its report from
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(50, 0, 49) == 50 && me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(52, 5, 49) == 52
                && me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(46, 0, 49) == 46, "a report within 3 ticks is used");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(58, 0, 49) == 52 && me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(30, 0, 49) == 46,
                "a report further off is clamped to 3 ticks of the server's count");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(null, 0, 49) == 49 && me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(58, 6, 49) == 49
                && me.lovkar.wakingworld.titanspear.SpearCharge.reconcile(58, -1, 49) == 49, "no report, or one older than 5 ticks: the server's count");
        java.util.UUID who = new java.util.UUID(3L, 4L);
        me.lovkar.wakingworld.titanspear.SpearChargeReports.clear();
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 50, 100L);
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 51, 100L);
        r3Expect(Integer.valueOf(51).equals(me.lovkar.wakingworld.titanspear.SpearChargeReports.take(who, 105L))
                && me.lovkar.wakingworld.titanspear.SpearChargeReports.take(who, 105L) == null, "a report is the newest, taken once, at age 5");
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 50, 100L);
        r3Expect(me.lovkar.wakingworld.titanspear.SpearChargeReports.take(who, 106L) == null && me.lovkar.wakingworld.titanspear.SpearChargeReports.size() == 0,
                "a report 6 ticks old is not used, and is gone");
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 50, 100L);
        r3Expect(me.lovkar.wakingworld.titanspear.SpearChargeReports.take(who, 99L) == null, "a report from the future is not used");
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 58, 98L);
        var held = me.lovkar.wakingworld.titanspear.SpearChargeReports.reconcile(who, 49, 100L);
        r3Expect(held.report() == 58 && held.held() == 52 && held.equals(me.lovkar.wakingworld.titanspear.SpearChargeReports.lastForTest)
                && me.lovkar.wakingworld.titanspear.SpearChargeReports.reconcile(who, 49, 100L).equals(new me.lovkar.wakingworld.titanspear.SpearChargeReports.Held(null, 49)),
                "reconcile takes the report once: 58 against 49 is 52, then the server's 49");
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(who, 50, 100L);
        me.lovkar.wakingworld.titanspear.SpearChargeReports.forget(who);
        r3Expect(me.lovkar.wakingworld.titanspear.SpearChargeReports.size() == 0, "forget drops the report");
        me.lovkar.wakingworld.titanspear.SpearChargeReports.clear();
        System.out.println("round 3: reconcile and the report store OK");

        // case 8 (R3a1's part): SpearReady's round-3 fields
        long now = 2_000_000L;
        var noSpans = me.lovkar.wakingworld.titanspear.SpearReady.NO_SPANS;
        var twoArg = new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(1L, 2L, 3L, 4L, 5L), 7L);
        r3Expect(twoArg.lastAbility() == -1 && twoArg.comboUntil() == 0L && twoArg.spans().equals(noSpans) && noSpans.equals(java.util.List.of(0, 0, 0, 0, 0))
                && twoArg.equals(new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(1L, 2L, 3L, 4L, 5L), 7L, -1, 0L, noSpans)), "the 2-argument constructor gives -1, 0 and five zeros");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearReady.COMBO_GRACE == 4 && me.lovkar.wakingworld.titanspear.SpearReady.MAX_COMBO_TICKS == 100, "the combo constants");
        var combo = me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(rift, now, 160, 30);
        r3Expect(combo.readyAt(rift) == now + 160 && combo.lockUntil() == now + 10 && combo.lastAbility() == 0 && combo.comboUntil() == now + 30
                && combo.spans(rift) == 160 && combo.spans(dash) == 0, "used(.., 30) writes the cooldown, the lock, the last ability, the window and the span: " + combo);
        var plain = me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(rift, now, 160, 0);
        r3Expect(plain.comboUntil() == 0L && plain.lastAbility() == 0 && plain.spans(rift) == 160
                && plain.equals(me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(rift, now, 160)), "a window of 0 writes 0, and the 3-argument used is that");
        // the lock and the combo
        r3Expect(combo.check(dash, now + 5) == me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY
                && combo.check(dash, now + 5, false) == me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY
                && combo.check(dash, now + 5, true) == me.lovkar.wakingworld.titanspear.SpearReady.Check.OK
                && combo.check(rift, now + 5, true) == me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY
                && combo.check(rift, now + 12, true) == me.lovkar.wakingworld.titanspear.SpearReady.Check.COOLING, "a combo skips the lock, not for the same ability, never the cooldown");
        r3Expect(combo.comboWindow(dash, now + 30, 4) && combo.comboWindow(dash, now + 34, 4) && !combo.comboWindow(dash, now + 35, 4)
                && !combo.comboWindow(rift, now + 5, 4) && !plain.comboWindow(dash, now + 5, 4)
                && !me.lovkar.wakingworld.titanspear.SpearReady.NONE.comboWindow(dash, now, 4)
                && !me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(rift, now + 500, 160, 30).comboWindow(dash, now, 4), "the combo window: grace 4, another ability, no window from another clock");
        // with... keep every field; the constructor holds bad values in range
        r3Expect(combo.withLock(0L).comboUntil() == now + 30 && combo.withLock(0L).spans(rift) == 160 && combo.withReadyAt(dash, 9L).lastAbility() == 0
                && combo.withReadyAt(dash, 9L).comboUntil() == now + 30, "withLock and withReadyAt keep the round-3 fields");
        var bad = new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(), 0L, 7, -3L, java.util.List.of(-5, 99_999));
        r3Expect(bad.lastAbility() == -1 && bad.comboUntil() == 0L && bad.spans().equals(java.util.List.of(0, 2600, 0, 0, 0)), "bad values are held in range: " + bad);
        // through NBT and the wire, with the new fields
        var nbt = me.lovkar.wakingworld.titanspear.SpearReady.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, combo).getOrThrow();
        r3Expect(combo.equals(me.lovkar.wakingworld.titanspear.SpearReady.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow()), "SpearReady's new fields through NBT");
        for (var r : java.util.List.of(combo, twoArg, me.lovkar.wakingworld.titanspear.SpearReady.NONE, bad)) {
            io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
            me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.encode(wire, r);
            r3Expect(r.equals(me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.decode(wire)) && !wire.isReadable(), "SpearReady through the wire: " + r);
        }
        // a tag written before round 3 (only ready_at and lock_until) reads as -1 / 0 / five zeros; a broken new field reads as its default
        var oldTag = (net.minecraft.nbt.CompoundTag) me.lovkar.wakingworld.titanspear.SpearReady.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, twoArg).getOrThrow();
        oldTag.remove("last_ability");
        oldTag.remove("combo_until");
        oldTag.remove("spans");
        r3Expect(oldTag.getAllKeys().equals(java.util.Set.of("ready_at", "lock_until")), "the old shape has only two keys: " + oldTag);
        r3Expect(twoArg.equals(me.lovkar.wakingworld.titanspear.SpearReady.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, oldTag).getOrThrow()), "an old-shape tag decodes to -1 / 0 / empty");
        oldTag.putString("spans", "broken");
        oldTag.putString("last_ability", "broken");
        r3Expect(twoArg.equals(me.lovkar.wakingworld.titanspear.SpearReady.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, oldTag).getOrThrow()), "a broken new field reads as its default");
        System.out.println("round 3: SpearReady's fields, combo check and window, NBT, wire and old tags OK");

        // case 9: SpearCooldowns, in the plan's order (base + dual, x over, x (1 - cut), the chain miss, the clamp)
        int dual = me.lovkar.wakingworld.titanspear.sigil.ElementTable.dualCooldownTicks(0b11, 160, 2);
        r3Expect(dual == 200, "the dual surcharge on 160 is 200, not " + dual);
        int[][] table = {
                // base, over, heart, miss, expected
                {160, 0, 0, 0, 160}, {dual, 0, 0, 0, 200}, {160, 1, 0, 0, 240}, {160, 0, 1, 0, 120}, {160, 1, 1, 0, 180},
                {160, 0, 0, 1, 40}, {160, 0, 1, 1, 40}, {20, 0, 0, 1, 20}, {20, 1, 1, 1, 23}, {0, 1, 1, 0, 0}};
        for (int[] row : table) {
            int got = me.lovkar.wakingworld.titanspear.SpearCooldowns.ticks(row[0], row[1] == 1, 1.5, row[2] == 1, 0.25, row[3] == 1);
            r3Expect(got == row[4], "cooldown of " + java.util.Arrays.toString(row) + " is " + got);
        }
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCooldowns.ticks(2600, true, 3.0, false, 0.0, false) == 2600
                && me.lovkar.wakingworld.titanspear.SpearCooldowns.ticks(2000, true, 3.0, false, 0.0, false) == 2600, "the cooldown is clamped to MAX_COOLDOWN_TICKS");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(1.5) == 30 && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(0.0) == 0
                && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(9.0) == 100 && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(-1.0) == 0
                && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(0.024) == 0, "comboTicks");
        System.out.println("round 3: SpearCooldowns table OK");

        // case 10: the relics' codecs and the ledger's field ("Relics", kept apart from the sigils)
        for (int v : new int[]{0, 1, 2, 3}) {
            var tag = me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELICS_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, v).getOrThrow();
            r3Expect(me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELICS_CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, tag).getOrThrow() == v, "relics " + v + " through NBT");
            io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
            me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELICS_STREAM_CODEC.encode(wire, v);
            r3Expect(me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELICS_STREAM_CODEC.decode(wire) == v && !wire.isReadable(), "relics " + v + " through the wire");
        }
        r3Expect(me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELIC_VOID == 1 && me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELIC_HEART == 2
                && me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELIC_MASK == 3, "the relic bits");
        var ledger = new me.lovkar.wakingworld.titanspear.TitanSpearLedger();
        var copy = ledger.claim(true, who, "A", 5, 0L, 0L, 0L);
        r3Expect(copy.relics() == 0, "a new copy has no relics");
        ledger.setSigils(copy, new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(0b000011, 0));
        ledger.setRelics(copy, 7);
        r3Expect(copy.relics() == 3, "setRelics keeps the two relic bits only");
        var sigilsBefore = copy.sigils();
        ledger.setSigils(copy, new me.lovkar.wakingworld.titanspear.sigil.SpearSigils(0b000111, 0));
        r3Expect(copy.relics() == 3 && !copy.sigils().equals(sigilsBefore), "a sigil change keeps the relics");
        ledger.setRelics(copy, me.lovkar.wakingworld.titanspear.TitanSpearLedger.RELIC_HEART);
        var saved = ledger.save(new net.minecraft.nbt.CompoundTag(), null);
        var copyTag = saved.getList("Copies", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        r3Expect(copyTag.getInt("Relics") == 2, "the copy saves Relics: " + copyTag);
        var back = me.lovkar.wakingworld.titanspear.TitanSpearLedger.load(saved, null);
        r3Expect(back.fields().equals(ledger.fields()) && back.copy(true, copy.n()).relics() == 2, "the ledger keeps the relics through a save");
        ledger.setRelics(copy, 0);
        var none = ledger.save(new net.minecraft.nbt.CompoundTag(), null).getList("Copies", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
        r3Expect(!none.contains("Relics"), "no relics write no key");
        copyTag.putInt("Relics", 0xFF);
        r3Expect(me.lovkar.wakingworld.titanspear.TitanSpearLedger.load(saved, null).copy(true, copy.n()).relics() == 3, "a loaded Relics is masked to the two bits");
        System.out.println("round 3: relic codecs and the ledger's Relics OK");

        // case 11: SpearFx's over bit, the new kinds and the span rule
        java.util.Random rnd = new java.util.Random(31);
        long low57 = (1L << 57) - 1L;
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFx.OVER_BIT == 57 && me.lovkar.wakingworld.titanspear.SpearFx.MASK_SHIFT == 58, "the seed layout constants");
        for (int i = 0; i < 2000; i++) {
            long seed = rnd.nextLong();
            int mask = rnd.nextInt(256);
            long over = me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, mask, true);
            long notOver = me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, mask);
            r3Expect(me.lovkar.wakingworld.titanspear.SpearFx.isOver(over) && ((over >>> 57) & 1L) == 1L, "tag with over sets bit 57");
            r3Expect(!me.lovkar.wakingworld.titanspear.SpearFx.isOver(notOver) && notOver == me.lovkar.wakingworld.titanspear.SpearFx.tag(seed, mask, false), "tag(seed, mask) leaves bit 57 clear");
            r3Expect((over & low57) == (seed & low57) && (notOver & low57) == (seed & low57), "the low 57 bits are kept");
            r3Expect(me.lovkar.wakingworld.titanspear.SpearFx.elementsOf(over) == (mask & 63) && me.lovkar.wakingworld.titanspear.SpearFx.elementsOf(notOver) == (mask & 63), "elementsOf ignores the over bit");
        }
        r3Expect(!me.lovkar.wakingworld.titanspear.SpearFx.isOver(me.lovkar.wakingworld.titanspear.SpearFx.tag(-1L, 63, false)), "all mask bits and a full seed still read as not over");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFx.SOUL == 15 && me.lovkar.wakingworld.titanspear.SpearFx.CHAIN_GROUP == 16
                && me.lovkar.wakingworld.titanspear.SpearFx.MAX_LIST == 5, "the new kind numbers");
        net.minecraft.world.phys.Vec3 a = new net.minecraft.world.phys.Vec3(10.5, 64.0, -20.5);
        net.minecraft.world.phys.Vec3 b = new net.minecraft.world.phys.Vec3(74.5, 70.0, -20.5);
        for (byte kind : new byte[]{me.lovkar.wakingworld.titanspear.SpearFx.SOUL, me.lovkar.wakingworld.titanspear.SpearFx.CHAIN_GROUP}) {
            var fx = new me.lovkar.wakingworld.titanspear.SpearFx(kind, 4242, a, b, new int[]{1, 2, 3, 4, 5}, new int[]{0, 1, 0, 1, 1},
                    me.lovkar.wakingworld.titanspear.SpearFx.tag(rnd.nextLong(), 5, true));
            io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
            me.lovkar.wakingworld.titanspear.SpearFx.CODEC.encode(buf, fx);
            var fxBack = me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(buf);
            r3Expect(fxBack.kind() == kind && fxBack.seed() == fx.seed() && java.util.Arrays.equals(fxBack.ids(), fx.ids()) && java.util.Arrays.equals(fxBack.ticks(), fx.ticks())
                    && fxBack.a().equals(a) && fxBack.b().equals(b) && me.lovkar.wakingworld.titanspear.SpearFx.isOver(fxBack.seed()) && !buf.isReadable(), "kind " + kind + " round trips");
        }
        io.netty.buffer.ByteBuf six = io.netty.buffer.Unpooled.buffer();
        six.writeByte(me.lovkar.wakingworld.titanspear.SpearFx.SOUL);
        net.minecraft.network.VarInt.write(six, 1);
        for (int i = 0; i < 6; i++) six.writeDouble(0.0);
        net.minecraft.network.VarInt.write(six, 6);
        boolean threw = false;
        try {
            me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(six);
        } catch (RuntimeException e) {
            threw = true;
        }
        r3Expect(threw, "a list of 6 still throws");
        net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(0, 64, 0), to = new net.minecraft.world.phys.Vec3(200, 64, 0);
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(0, 64, 96), from, to, 96.0)
                && me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(200, 64, 95), from, to, 96.0)
                && me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(290, 64, 0), from, to, 96.0)
                && !me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(100, 64, 0), from, to, 96.0)
                && !me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(-97, 64, 0), from, to, 96.0)
                && !me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(new net.minecraft.world.phys.Vec3(200, 64, 97), from, to, 96.0), "spanReaches: within 96 of either end, not beyond both");
        System.out.println("round 3: SpearFx over bit, kinds 15/16, list limit and spanReaches OK");

        // the client's side (no game here, so its sources): the charge report goes out in the tick's Pre, with the use key up, so it reaches
        // the server before the release packet that tick's key handling sends (plan 3.1); the wheel's wipe starts from the stack's span
        try {
            java.nio.file.Path cl = java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client");
            String spearClient = java.nio.file.Files.readString(cl.resolve("TitanSpearClient.java"));
            int at = spearClient.indexOf("void reportCharge(");
            String body = at < 0 ? "" : spearClient.substring(at, spearClient.indexOf("\n    }", at));
            r3Expect(spearClient.contains("addListener(TitanSpearClient::reportCharge)") && body.startsWith("void reportCharge(ClientTickEvent.Pre ")
                    && body.contains("keyUse.isDown()") && body.contains("sendChargeReport(holder.getTicksUsingItem())"), "the charge report is not sent from ClientTickEvent.Pre with the use key up");
            r3Expect(java.nio.file.Files.readString(cl.resolve("spear").resolve("SpearKeys.java")).contains(".spans(ability)"), "SpearKeys.cooldownTotal does not read the stack's span");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3: client sources: " + e, e);
        }
        System.out.println("round 3: the charge report in the client tick's Pre, the wipe from the span OK");
    }

    /**
     * R3a2: the wheel key. The client classes cannot load here, so the source and the language file are read: the mapping has the new
     * id on the V key (the old id with the grave accent is gone, from the code and the language file), and its conflict context
     * clashes with itself only, so the Controls screen shows no red against another mod's V in the general in-game context.
     */
    private static void round3a2() {
        String keys;
        com.google.gson.JsonObject lang;
        try {
            keys = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "spear", "SpearKeys.java"));
            lang = fxJson(java.nio.file.Paths.get("resources", "assets", "wakingworld", "lang", "en_us.json"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3 (R3a2): " + e);
        }
        r3Expect(keys.contains("new KeyMapping(\"key.wakingworld.spear_power_wheel\", InputConstants.Type.KEYSYM, InputConstants.KEY_V, CATEGORY)"),
                "the wheel key is key.wakingworld.spear_power_wheel on V");
        r3Expect(!keys.contains("key.wakingworld.spear_wheel\"") && !keys.contains("KEY_GRAVE"), "the old wheel id and the grave accent are gone from SpearKeys");
        r3Expect(!lang.has("key.wakingworld.spear_wheel") && lang.has("key.wakingworld.spear_power_wheel")
                && lang.get("key.wakingworld.spear_power_wheel").getAsString().equals("Spear power wheel (tap: next, hold: wheel, while charging: cancel)"),
                "the language file has the new wheel line only");
        int at = keys.indexOf("public boolean conflicts(IKeyConflictContext other)");
        r3Expect(at > 0 && keys.substring(at, keys.indexOf('}', at)).replaceAll("\\s+", " ").contains("return other == this; "),
                "the spear-in-hand context clashes with itself only");
        System.out.println("round 3 (R3a2): the wheel key V, its own id and the narrowed conflict context OK");
    }

    /**
     * R3p: the charge pose's blade (plan 3 section 3.6 and 4.1 case 14, the normal part). The arm is raised by abduction, so the item's
     * long axis (the blade) stays forward: at rest, through every ability's charge blend and its settled pose, through every release beat
     * (which starts exactly on the pose at release and never turns the blade more than 60 degrees in a tick), and through the Slam's lift,
     * hang and leap (the arm held up and out until the dive). {@code SpearPoses.bladeDir} applies the rig's own rotation order, so this is
     * the headless stand-in for looking at the screenshot.
     */
    private static void round3p() {
        var Ab = me.lovkar.wakingworld.titanspear.Ability.values();
        var B = SpearPoses.Beat.values();
        SpearPoses.Pose a = new SpearPoses.Pose(), b = new SpearPoses.Pose(), c = new SpearPoses.Pose();
        float cos35 = (float) Math.cos(Math.toRadians(35.0));
        // the helper itself: Rx first (the arm over the shoulder turns the blade over), then Rz about the forward axis (it does not)
        float[] over = SpearPoses.bladeDir(-2.9F, 0.0F, 0.0F);
        r3Expect(over[2] > 0.9F && over[1] < 0.0F, "bladeDir: an arm raised over the shoulder (X -2.9) points the blade back and a little up: " + java.util.Arrays.toString(over));
        float[] abduct = SpearPoses.bladeDir(0.0F, 0.0F, 2.4F);
        r3Expect(abduct[2] < -0.9999F, "bladeDir: abduction (Rz) alone turns the blade about its own forward axis: " + java.util.Arrays.toString(abduct));
        float[] yawed = SpearPoses.bladeDir(0.0F, (float) Math.PI / 2.0F, 0.0F);
        r3Expect(Math.abs(yawed[0] + 1.0F) < 1.0E-5F && Math.abs(yawed[2]) < 1.0E-5F, "bladeDir: Ry of a quarter turn takes the blade out to the right arm's side: " + java.util.Arrays.toString(yawed));
        float[] both = SpearPoses.bladeDir(0.35F, 0.0F, 2.4F);
        r3Expect(Math.abs(both[0] + 0.2317F) < 0.01F && Math.abs(both[1] + 0.2529F) < 0.01F && Math.abs(both[2] + 0.9394F) < 0.01F,
                "bladeDir: X first, then Z (the rig's order): " + java.util.Arrays.toString(both));
        // at rest the blade points forward by at least 0.9
        float[] rest = SpearPoses.bladeDir(SpearPoses.rest());
        r3Expect(-rest[2] >= 0.9F, "the rest blade does not point forward (" + -rest[2] + ")");
        // every ability's charge: forward all the way and within 35 degrees of straight ahead from the end of the blend on
        for (me.lovkar.wakingworld.titanspear.Ability ability : Ab) {
            int min = Math.max(4, ability.minCharge());
            SpearPoses.settled(ability, a);
            float[] set = SpearPoses.bladeDir(a);
            r3Expect(-set[2] >= cos35 && set[1] < 0.0F, ability + "'s settled blade is not forward and up: " + java.util.Arrays.toString(set));
            boolean slam = ability == me.lovkar.wakingworld.titanspear.Ability.SLAM;
            r3Expect(a.v[SpearPoses.ARM_Z] >= (slam ? 2.4F : 2.2F) && a.v[SpearPoses.ARM_Z] <= 2.6F + 1.0E-6F && a.v[SpearPoses.ARM_X] >= 0.2F && a.v[SpearPoses.ARM_X] <= 0.5F,
                    ability + "'s arm is not raised by abduction within the plan's range: x " + a.v[SpearPoses.ARM_X] + " z " + a.v[SpearPoses.ARM_Z]);
            r3Expect(a.v[SpearPoses.ARM_Y] == 0.0F, ability + "'s settled ARM_Y is not 0");
            for (float t = 0.0F; t <= min + 40.0F; t += 0.25F) {
                SpearPoses.charge(ability, t, b);
                float[] d = SpearPoses.bladeDir(b);
                r3Expect(-d[2] > 0.0F, ability + "'s charge points the blade back at " + t + ": " + java.util.Arrays.toString(d));
                if (t >= min) r3Expect(-d[2] >= cos35, ability + "'s charge blade is more than 35 degrees off forward at " + t + " (" + -d[2] + ")");
            }
        }
        // the release beats: one case per beat and mode, begun on the settled pose and on a trembling charge pose
        record Case(SpearPoses.Beat beat, int variant, float hook, float impact, float released, me.lovkar.wakingworld.titanspear.Ability ability) {
        }
        java.util.List<Case> cases = new java.util.ArrayList<>();
        cases.add(new Case(B[2], 0, -1, -1, -1, Ab[0]));
        cases.add(new Case(B[4], 0, -1, -1, -1, Ab[1]));
        cases.add(new Case(B[5], 0, -1, -1, -1, Ab[2]));
        for (int mode = 0; mode < 3; mode++) cases.add(new Case(B[6], mode, 4, -1, 20, Ab[3]));
        cases.add(new Case(B[6], 3, 4, -1, -1, Ab[3]));
        cases.add(new Case(B[7], 0, -1, 30, -1, Ab[4]));
        int dive = me.lovkar.wakingworld.titanspear.SpearMotion.SLAM_DIVE_START;
        for (Case k : cases) {
            // a half-drawn hand too (the snapshot is whatever the hand showed): every t = 0 key reads from, none a constant
            for (int source = 0; source < 3; source++) {
                SpearPoses.Pose from = new SpearPoses.Pose();
                int full = Math.max(4, k.ability().minCharge());
                if (source == 0) SpearPoses.settled(k.ability(), from);
                else if (source == 1) SpearPoses.charge(k.ability(), full + 7.3F, from);
                else SpearPoses.charge(k.ability(), full * 0.5F, from);
                String what = k.beat() + " " + k.variant() + (source == 0 ? " from the settled pose" : source == 1 ? " from a trembling charge" : " from a half-drawn charge");
                SpearPoses.beat(k.beat(), k.variant(), 0.0F, k.hook(), k.impact(), k.released(), from, a);
                r3Expect(a.near(from, 1.0E-5F), what + " does not begin exactly on its from pose:" + poseDiff(from, a));
                float end = SpearPoses.end(k.beat(), k.variant(), k.hook(), k.impact(), k.released());
                float[] before = SpearPoses.bladeDir(a);
                for (int t = 1; t <= end; t++) {
                    SpearPoses.beat(k.beat(), k.variant(), t, k.hook(), k.impact(), k.released(), from, b);
                    float[] now = SpearPoses.bladeDir(b);
                    double dot = Math.max(-1.0, Math.min(1.0, before[0] * now[0] + before[1] * now[1] + before[2] * now[2]));
                    double degrees = Math.toDegrees(Math.acos(dot));
                    // the slam's chop is its own look (plan 3.6); every other release is held to 60 degrees a tick
                    if (k.beat() != SpearPoses.Beat.SLAM) r3Expect(degrees <= 60.0, what + " turns the blade " + degrees + " degrees in the tick to " + t);
                    before = now;
                }
                // nothing jumps in a beat that begins on a charge pose with its tremble either
                a.set(from);
                for (float t = 0.05F; t <= end + 0.001F; t += 0.05F) {
                    SpearPoses.beat(k.beat(), k.variant(), t, k.hook(), k.impact(), k.released(), from, b);
                    poseJump(a, b, what + " at " + t);
                    a.set(b);
                }
                if (k.beat() == SpearPoses.Beat.SLAM) {
                    // the spear stays overhead until the dive, and the blade never points back from the start to the impact
                    for (float t = 0.0F; t <= k.impact(); t += 0.05F) {
                        SpearPoses.beat(k.beat(), k.variant(), t, k.hook(), k.impact(), k.released(), from, b);
                        if (t <= dive) r3Expect(b.v[SpearPoses.ARM_Z] >= 2.0F, what + ": ARM_Z drops to " + b.v[SpearPoses.ARM_Z] + " at " + t + ", before the dive");
                        r3Expect(-SpearPoses.bladeDir(b)[2] > 0.0F, what + ": the blade points back at " + t);
                    }
                    SpearPoses.beat(k.beat(), k.variant(), dive + 3.0F, k.hook(), k.impact(), k.released(), from, b);
                    r3Expect(Math.abs(b.v[SpearPoses.ARM_Z]) < 1.0E-5F && Math.abs(b.v[SpearPoses.ARM_X] + 1.0F) < 1.0E-5F, what + ": the chop is not X -1.0 and Z 0 by the dive + 3");
                } else {
                    // the raised arm is down by tick 3, and the blade is never turned over
                    SpearPoses.beat(k.beat(), k.variant(), 3.0F, k.hook(), k.impact(), k.released(), from, b);
                    r3Expect(Math.abs(b.v[SpearPoses.ARM_Z]) < 1.0E-5F, what + ": ARM_Z is not 0 by tick 3 (" + b.v[SpearPoses.ARM_Z] + ")");
                    for (float t = 0.0F; t <= end; t += 0.05F) {
                        SpearPoses.beat(k.beat(), k.variant(), t, k.hook(), k.impact(), k.released(), from, b);
                        // with the arm out level the blade is up; the volley's recoil lifts the arm a little above level (blade up and 8 degrees
                        // back), which is no flip: the flip is -0.97 (X -2.9)
                        r3Expect(-SpearPoses.bladeDir(b)[2] >= -0.2F, what + ": the blade points back at " + t + " (" + -SpearPoses.bladeDir(b)[2] + ")");
                    }
                }
            }
        }
        // the animation takes the pose at release from the hand: every call of the beat in SpearAnim passes the entry's own snapshot
        String anim;
        try {
            anim = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "spear", "SpearAnim.java"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3 (R3p): " + e);
        }
        int calls = 0;
        for (int at = anim.indexOf("SpearPoses.beat("); at >= 0; at = anim.indexOf("SpearPoses.beat(", at + 1)) {
            calls++;
            r3Expect(anim.substring(at, anim.indexOf(';', at)).contains("e.from"), "SpearAnim begins a beat on a pose other than the one at release");
        }
        r3Expect(calls == 2 && anim.contains("DRAWN.computeIfAbsent"), "SpearAnim does not snapshot the charge pose for the beat");
        System.out.println("round 3 (R3p): the blade forward at rest, in every charge, release beat and the Slam's overhead hold OK");
    }

    /**
     * R3h: the Shard Volley's target setting and the combo follow-up's charge floor. The entity rules ({@code roleOf} narrowed by the mode) run
     * in the spearvolleytargets probe; here the pure parts: the modes, their ids and cycle, the chip's place, and {@code SpearCharge.fraction}'s floor.
     */
    private static void round3h() {
        var T = me.lovkar.wakingworld.titanspear.VolleyTargets.class;
        var all = me.lovkar.wakingworld.titanspear.VolleyTargets.ALL;
        var monsters = me.lovkar.wakingworld.titanspear.VolleyTargets.MONSTERS;
        var players = me.lovkar.wakingworld.titanspear.VolleyTargets.PLAYERS;
        var noPlayers = me.lovkar.wakingworld.titanspear.VolleyTargets.NO_PLAYERS;
        // the four modes against a player, a monster and anything else (a pig, an iron golem that is not after the holder)
        r3Expect(all.allows(true, false) && all.allows(false, true) && all.allows(false, false), "All lets every kind through");
        r3Expect(!monsters.allows(true, false) && monsters.allows(false, true) && !monsters.allows(false, false), "Monsters lets only monsters through");
        r3Expect(!monsters.allows(true, true), "a player is never a monster, even if flagged as one");
        r3Expect(players.allows(true, false) && !players.allows(false, true) && !players.allows(false, false), "Players lets only players through");
        r3Expect(!noPlayers.allows(true, false) && noPlayers.allows(false, true) && noPlayers.allows(false, false), "No players lets everyone but players through");
        // ids, the cycle and the fallback of an unknown id
        r3Expect(all.id() == 0 && monsters.id() == 1 && players.id() == 2 && noPlayers.id() == 3 && T.getEnumConstants().length == 4, "the ids are 0-3 in the wheel's order");
        r3Expect(all.next() == monsters && monsters.next() == players && players.next() == noPlayers && noPlayers.next() == all, "the chip cycles All, Monsters, Players, No players, All");
        r3Expect(me.lovkar.wakingworld.titanspear.VolleyTargets.byId(2) == players && me.lovkar.wakingworld.titanspear.VolleyTargets.byId(-1) == all
                && me.lovkar.wakingworld.titanspear.VolleyTargets.byId(4) == all && me.lovkar.wakingworld.titanspear.VolleyTargets.byId(Integer.MAX_VALUE) == all,
                "an unknown id falls back to All");
        r3Expect(me.lovkar.wakingworld.titanspear.VolleyTargets.ofStored(null) == all && me.lovkar.wakingworld.titanspear.VolleyTargets.ofStored(3) == noPlayers
                && me.lovkar.wakingworld.titanspear.VolleyTargets.ofStored(99) == all, "no stored value is All");
        r3Expect(me.lovkar.wakingworld.titanspear.VolleyTargets.valid(0) && me.lovkar.wakingworld.titanspear.VolleyTargets.valid(3)
                && !me.lovkar.wakingworld.titanspear.VolleyTargets.valid(4) && !me.lovkar.wakingworld.titanspear.VolleyTargets.valid(-1), "the server's range check");
        r3Expect("all".equals(all.key()) && "monsters".equals(monsters.key()) && "players".equals(players.key()) && "no_players".equals(noPlayers.key()), "the keys of the lang lines");

        // the chip: above the ring, on the screen, centred, and a click inside it is a hit and one just outside is not
        for (int[] screen : new int[][] {{480, 270}, {640, 360}, {427, 240}, {320, 180}}) {
            int[] chip = me.lovkar.wakingworld.titanspear.WheelMath.chip(screen[0], screen[1], 60);
            int cy = screen[1] / 2;
            r3Expect(chip[2] == 60 + 2 * me.lovkar.wakingworld.titanspear.WheelMath.CHIP_PAD && chip[3] == me.lovkar.wakingworld.titanspear.WheelMath.CHIP_HEIGHT
                    && chip[0] >= 0 && chip[0] + chip[2] <= screen[0] && chip[1] >= 0 && chip[1] + chip[3] <= screen[1]
                    && Math.abs(chip[0] + chip[2] / 2 - screen[0] / 2) <= 1, "the chip is on the screen and centred on " + screen[0] + "x" + screen[1]);
            if (screen[1] >= 240) {
                r3Expect(chip[1] + chip[3] <= cy - me.lovkar.wakingworld.titanspear.WheelMath.RING_OUTER - 8, "the chip clears the ring and a hovered slice on " + screen[0] + "x" + screen[1]);
            }
            r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, chip[0], chip[1])
                    && me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, chip[0] + chip[2] - 1, chip[1] + chip[3] - 1)
                    && !me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, chip[0] - 1, chip[1])
                    && !me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, chip[0] + chip[2], chip[1])
                    && !me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, chip[0], chip[1] + chip[3])
                    && !me.lovkar.wakingworld.titanspear.WheelMath.chipHit(chip, screen[0] / 2.0, cy), "the chip's hit box is its own, not the ring's middle");
        }

        // part 2, the combo floor: a combo follow-up fires with at least spearComboCharge of the charge
        for (var a : me.lovkar.wakingworld.titanspear.Ability.values()) {
            int cmin = me.lovkar.wakingworld.titanspear.SpearCharge.COMBO_MIN_CHARGE;
            r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin, a, true, 60, 1.0) == 1.0F, "a combo " + a + " at the 2-tick minimum fires at full charge with floor 1");
            r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin - 1, a, true, 60, 1.0) == -1.0F, "a combo " + a + " below its minimum still fires nothing, floor or not");
            r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin, a, true, 60, 0.0) == me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin, a, true, 60)
                    && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin + 7, a, true, 60, 0.0) == me.lovkar.wakingworld.titanspear.SpearCharge.fraction(cmin + 7, a, true, 60),
                    "floor 0 is round 3's rule for " + a);
            for (int held : new int[] {0, 1, 2, 5, 12, 30, 52, 60, 200}) {
                for (boolean combo : new boolean[] {false}) {
                    r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(held, a, combo, 60, 1.0) == me.lovkar.wakingworld.titanspear.SpearCharge.fraction(held, a, combo, 60),
                            "outside a combo the floor changes nothing (" + a + ", held " + held + ")");
                }
            }
        }
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(2, rift, true, 60, 0.5) == 0.5F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(27, rift, true, 60, 0.4) == 0.5F
                && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(52, rift, true, 60, 0.5) == 1.0F,
                "a floor only lifts: a longer hold still counts for more than a small floor");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(2, rift, true, 60, 7.0) == 1.0F && me.lovkar.wakingworld.titanspear.SpearCharge.fraction(2, rift, true, 60, -3.0) == 0.0F,
                "a floor outside 0-1 is clamped");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCharge.fraction(10, rift, false, 60, 1.0) == 0.0F, "a plain hold at the minimum is still 0 with floor 1");
        // overcharge is untouched: a combo at full charge from a quick click is not overcharged; it needs the hold past full + over
        r3Expect(!me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(2, rift, true, 60, 20, true) && !me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(71, rift, true, 60, 20, true)
                && me.lovkar.wakingworld.titanspear.SpearCharge.overcharged(72, rift, true, 60, 20, true), "a combo overcharges only with the hold past full + over, floor or not");
        // the ring and markers of the holder's HUD read the same rule
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var quick = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, true, 2, 60, 20, true, 1.0);
        var plain = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, true, 2, 60, 20, true);
        r3Expect(quick.f() == 1.0F && quick.f0() == 1.0F && !quick.full() && !quick.over() && plain.f() == 0.0F, "the ring of a combo starts at the floor, and is not full or overcharged by it");
        var notCombo = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 5, 60, 20, true, 1.0);
        r3Expect(notCombo.f() == -1.0F, "the ring outside a combo does not use the floor");
        System.out.println("round 3 (R3h): the four volley target modes, the chip's place, and the combo floor of the charge OK");
    }

    /** R3b: the charge scales the abilities (cases 3, 4, 5, 6, 7, 17), in Round3bCheck. */
    private static void round3b() {
        Round3bCheck.run();
    }

    /**
     * R3c: the combo window (plan 3.3), cases 8 (the combo part), 14 (the combo blend) and 16 (the use intent), and the shape of the code that
     * carries them. The server's side of a combo (the lock, the cuts, the intent) is run by the spearcombo probe.
     */
    private static void round3c() {
        var Ab = me.lovkar.wakingworld.titanspear.Ability.values();
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var volley = me.lovkar.wakingworld.titanspear.Ability.VOLLEY;
        var chain = me.lovkar.wakingworld.titanspear.Ability.CHAIN;
        var slam = me.lovkar.wakingworld.titanspear.Ability.SLAM;
        final long now = 3_000_000L;

        // case 8, the combo part: the window is judged at the use's start, for a different ability, with 4 ticks of grace
        var afterDash = me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(dash, now, 120, 30);
        r3Expect(afterDash.comboWindow(chain, now + 4, 4) && afterDash.comboWindow(chain, now + 30, 4) && afterDash.comboWindow(chain, now + 34, 4),
                "a different ability whose use began inside the window or within the grace is in the combo window");
        r3Expect(!afterDash.comboWindow(chain, now + 35, 4) && !afterDash.comboWindow(chain, now + 300, 4), "a use that began after window + grace is not");
        r3Expect(!afterDash.comboWindow(dash, now + 5, 4) && !afterDash.comboWindow(dash, now + 30, 4), "the same ability as the last is never in the window");
        r3Expect(!me.lovkar.wakingworld.titanspear.SpearReady.NONE.comboWindow(chain, now, 4)
                && !me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(dash, now, 120, 0).comboWindow(chain, now + 5, 4)
                && !me.lovkar.wakingworld.titanspear.SpearReady.NONE.used(dash, now, 120).comboWindow(chain, now + 5, 4),
                "no window (comboUntil 0) is no combo, whatever the ability");
        var C = me.lovkar.wakingworld.titanspear.SpearReady.Check.class;
        var OK = C.getEnumConstants()[0];
        var BUSY = C.getEnumConstants()[1];
        var COOLING = C.getEnumConstants()[2];
        r3Expect(OK.name().equals("OK") && BUSY.name().equals("BUSY") && COOLING.name().equals("COOLING"), "the check results");
        r3Expect(afterDash.check(chain, now + 4, true) == OK && afterDash.check(chain, now + 4, false) == BUSY,
                "check(.., true) is not busy for a different ability inside the lock; without the claim it is busy");
        r3Expect(afterDash.check(dash, now + 4, true) == BUSY, "check(.., true) is busy for the same ability inside the lock");
        var chainCooling = afterDash.used(chain, now + 2, 160, 30);
        r3Expect(chainCooling.check(chain, now + 14, true) == COOLING && chainCooling.check(volley, now + 4, true) == OK
                && chainCooling.check(dash, now + 14, true) == COOLING, "check(.., true) is cooling when the ability is cooling, lock or no lock");
        // the config's window length: seconds to ticks, 0 off, at most 100
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(1.5) == 30 && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(0.0) == 0
                && me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(9.0) == 100, "comboTicks: 1.5 s is 30, 0 is off, the longest is 100");

        // the client's own window (the record of its last accepted release, SpearComboClient)
        r3Expect(me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 30, chain.index(), now + 4)
                && me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 30, chain.index(), now + 30)
                && !me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 30, chain.index(), now + 31)
                && !me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 30, dash.index(), now + 4)
                && !me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 0, chain.index(), now + 4)
                && !me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(-1, now, 30, chain.index(), now + 4)
                && !me.lovkar.wakingworld.client.spear.SpearComboClient.windowOpen(dash.index(), now, 30, chain.index(), now - 1),
                "the client's window: a different ability, at or after the release, within the window; off with 0 ticks, no last use, or from an earlier clock");

        // case 16: the use intent: the pending pick wins, null falls back to the selection
        r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.useAbility(dash, rift) == dash && me.lovkar.wakingworld.titanspear.WheelMath.useAbility(null, rift) == rift
                && me.lovkar.wakingworld.titanspear.WheelMath.useAbility(rift, slam) == rift && me.lovkar.wakingworld.titanspear.WheelMath.useAbility(null, slam) == slam,
                "WheelMath.useAbility: the pending pick, else the selection");
        // "Slam, V, V": the pending pick is what fires, even when the stack still shows the first one (the server dropped the second pick)
        var pending = new me.lovkar.wakingworld.titanspear.WheelMath.PendingPick();
        pending.pick(dash, slam, 100);
        pending.pick(chain, slam, 101);
        r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.useAbility(pending.wanted(), slam) == chain, "after two quick picks the second is what the use fires");
        // "V and right-click pressed together": a V press made with the click (same tick) or just before it (still down, not yet a hold) is the
        // tap of that very use, so the use fires the next ability; a swallowed press, a hold, no press, or one that has not counted yet is not
        r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(true, true, 0, false), "V pressed in the click's own tick is the use's tap");
        r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, true, 1, false) && me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, true, 4, false),
                "V pressed a tick or more before the click and still down (not yet a hold) is the use's tap");
        r3Expect(me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(true, false, 0, false), "V pressed and let go between two ticks, with the click, is the use's tap");
        r3Expect(!me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, true, 0, true) && !me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(true, true, 2, true),
                "a swallowed V (it opened the wheel, or went down during a charge) is never a tap");
        r3Expect(!me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, false, 0, false) && !me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, true, 0, false)
                && !me.lovkar.wakingworld.titanspear.WheelMath.tapAtUse(false, true, me.lovkar.wakingworld.titanspear.WheelMath.HOLD_TICKS, false),
                "no V, a V that has not counted yet (pressed in a screen) or a hold is not a tap");

        // case 14, the combo part: the charge blends from the pose the hand shows when the use begins, with no snap and the blade never back
        r3Expect(SpearPoses.COMBO_BLEND == 6, "COMBO_BLEND is 6 ticks");
        SpearPoses.Pose a = new SpearPoses.Pose(), b = new SpearPoses.Pose(), from = new SpearPoses.Pose(), settled = new SpearPoses.Pose();
        record Live(String what, SpearPoses.Beat beat, int variant, float t, float hook, me.lovkar.wakingworld.titanspear.Ability draw) {
        }
        java.util.List<Live> lives = java.util.List.of(
                new Live("mid-Slam lift", SpearPoses.Beat.SLAM, 0, 6.0F, -1, slam), new Live("late Slam hang", SpearPoses.Beat.SLAM, 0, 15.0F, -1, slam),
                new Live("early Dash", SpearPoses.Beat.DASH, 0, 1.0F, -1, dash), new Live("mid-Dash", SpearPoses.Beat.DASH, 0, 3.0F, -1, dash),
                new Live("a full Dash's stab", SpearPoses.Beat.DASH, 10, 7.0F, -1, dash),
                new Live("mid-Chain whip", SpearPoses.Beat.CHAIN, 3, 2.0F, 8, chain), new Live("a grapple braced", SpearPoses.Beat.CHAIN, 2, 9.0F, 4, chain),
                new Live("a pull braced", SpearPoses.Beat.CHAIN, 0, 7.0F, 4, chain), new Live("mid-Volley", SpearPoses.Beat.VOLLEY, 0, 5.0F, -1, volley));
        int blended = 0;
        for (Live l : lives) {
            SpearPoses.settled(l.draw(), settled);
            SpearPoses.beat(l.beat(), l.variant(), l.t(), l.hook(), -1, -1, settled, from);
            // the chain's whip lifts the arm a little past level (the blade 2 degrees back at X -1.6): R3p's own tolerance of -0.2 for a beat; the blend
            // then may be no further back than the pose it starts from
            float fromFwd = -SpearPoses.bladeDir(from)[2];
            r3Expect(fromFwd >= -0.2F, l.what() + ": the pose the combo starts from points the blade back (" + fromFwd + ")");
            float floor = Math.min(fromFwd, 0.0F) - 0.01F;
            for (me.lovkar.wakingworld.titanspear.Ability target : Ab) {
                // the hand is first drawn charging a tick or so into the use (the local player's entity tick counts the use once before any
                // frame): the snapshot is taken there and the blend's clock starts there, so every start from 0 to 2 ticks is sampled
                for (float at : new float[] {0.0F, 0.5F, 1.0F, 1.5F, 1.95F}) {
                    String what = "a " + target + " charge from the " + l.what() + " (snapshot " + at + " ticks in)";
                    SpearPoses.chargeFrom(target, at, 0.0F, from, a);
                    r3Expect(a.near(from, 1.0E-5F), what + " does not begin exactly on the pose the hand showed:" + poseDiff(from, a));
                    int min = Math.max(4, target.minCharge());
                    for (float s = 0.05F; at + s <= min + 40.0F; s += 0.05F) {
                        SpearPoses.chargeFrom(target, at + s, s, from, b);
                        poseJump(a, b, what + " at " + s);
                        r3Expect(-SpearPoses.bladeDir(b)[2] >= floor, what + ": the blade points back at " + s + " (" + -SpearPoses.bladeDir(b)[2] + ", from " + fromFwd + ")");
                        a.set(b);
                        blended++;
                    }
                    // by the end of the blend it is the normal charge pose (so the release at 2 ticks starts from the pose the blend reached, and a long one the usual charge)
                    SpearPoses.chargeFrom(target, at + SpearPoses.COMBO_BLEND, SpearPoses.COMBO_BLEND, from, a);
                    SpearPoses.charge(target, at + SpearPoses.COMBO_BLEND, b);
                    r3Expect(a.near(b, 1.0E-4F), what + " is not the normal charge once the blend is over:" + poseDiff(a, b));
                }
                // the four-argument form is the blend whose clock is the use's own
                SpearPoses.chargeFrom(target, 3.0F, from, a);
                SpearPoses.chargeFrom(target, 3.0F, 3.0F, from, b);
                r3Expect(a.near(b, 1.0E-6F), "chargeFrom(" + target + ", 3, from) is the blend on the use's own clock");
            }
        }
        // the animation carries it: a charge on a use that begins during a beat snapshots the live pose (once, on the first frame the use is
        // drawn, which for the local player is never at 0 ticks) and blends from it on the snapshot's clock; an ended use forgets its snapshot
        String anim, keys, item, hooks;
        try {
            anim = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "spear", "SpearAnim.java"));
            keys = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "spear", "SpearKeys.java"));
            item = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "item", "TitanSpearItem.java"));
            hooks = java.nio.file.Files.readString(java.nio.file.Paths.get("src", "me", "lovkar", "wakingworld", "client", "WakingWorldClient.java"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3 (R3c): " + e);
        }
        r3Expect(anim.contains("SpearPoses.chargeFrom(ability, useTicks, useTicks - cf.at, cf.pose, out)") && !anim.contains("getTicksUsingItem() == 0")
                        && anim.contains("COMBO_FROM.keySet().removeIf(") && anim.contains("spearUseAbility"),
                "SpearAnim does not blend a combo's charge from the live pose on the snapshot's clock, waits for a 0-tick frame the local player never has,"
                        + " keeps an ended use's snapshot, or does not charge the ability the screen shows");
        r3Expect(item.contains("spearComboStarted()") && item.indexOf("spearComboStarted()") < item.indexOf("public void releaseUsing("),
                "the combo chime does not play when a combo use starts (TitanSpearItem.use)");
        r3Expect(keys.contains("SpearComboClient.windowOpenNow(") && item.contains("spearComboOpen(") && item.contains("sendUseIntent(") && item.contains("spearCut(")
                && hooks.contains("spearUseAbility") && hooks.contains("SpearKeys.displayed"), "the use intent, the client's combo record or the cut is not wired");
        // the intent goes out of use() before anything that can refuse the use, so the server has it when the use packet comes
        int use = item.indexOf("public InteractionResultHolder<ItemStack> use("), intent = item.indexOf("sendUseIntent(", use), refused = item.indexOf("refusal(level, player, stack, ability, combo)", use);
        r3Expect(use > 0 && intent > use && refused > intent, "TitanSpearItem.use does not send the intent before its own refusal check");
        // V with the click: the client's use takes a pending V press as its tap before it asks what it fires (and so before the intent goes out)
        int begins = item.indexOf("WakingWorld.hooks.spearUseBegins(stack)", use), fires = item.indexOf("Ability fired = abilityIn(level, hand, stack)", begins);
        r3Expect(begins > use && fires > begins && fires < intent && hooks.contains("SpearKeys.beforeUse(stack)")
                        && keys.contains("WheelMath.tapAtUse(clicked, down, held, swallow)") && keys.indexOf("public static void beforeUse(") > 0 && keys.indexOf("WHEEL.consumeClick()", keys.indexOf("public static void beforeUse(")) > 0,
                "a V pressed with the click is not taken as that use's pick before the client's use decides what it fires");
        System.out.println("round 3 (R3c): the combo window, the client's record, the use intent and " + blended + " combo-blend samples (" + lives.size() + " live poses x 5 abilities) OK");
    }

    /** R3d: the relics (case 13), in Round3dCheck. */
    private static void round3d() {
        try {
            Round3dCheck.run();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("round 3 (R3d): a file could not be read", e);
        }
    }

    /**
     * R3e (case 12, plan 4.1): the rift's maths extracted into RiftMath (a regression against the old inline formulas of the thrown spear at
     * R 7 / 5 / 14 and cap 0.6, then the overcharged numbers at the same samples), the rift's ticks, the frame index at 50 and 60, and the
     * overcharge's other pure numbers (the Dash's small rift, the Slam, the ring volley, the water flag).
     */
    private static void round3e() {
        final double[] samples = {0.0, 2.0, 4.9, 6.9};
        // the normal rift, against the formulas the thrown spear had inline (ThrownTitanSpear.pull and burst before R3e)
        for (double d : samples) {
            for (double resist : new double[] {0.0, 0.5}) {
                for (boolean player : new boolean[] {false, true}) {
                    double old = (0.06 + 0.10 * (1.0 - d / 7.0)) * (1.0 - resist) * (player ? 0.5 : 1.0);
                    double now = me.lovkar.wakingworld.titanspear.RiftMath.pullStrength(d, 7.0, resist, player, 0.6);
                    r3Expect(old == now, "12 pullStrength at R 7: d " + d + " resist " + resist + " player " + player + ": " + now + " vs the old " + old);
                }
            }
            if (d <= 5.0) {
                double oldDamage = 14.0 * Math.max(0.5, 1.0 - 0.5 * d / 5.0);
                double oldPush = 1.3 * (0.6 + 0.4 * (1.0 - d / 5.0));
                r3Expect(oldDamage == me.lovkar.wakingworld.titanspear.RiftMath.burstDamage(d, 14.0, 5.0), "12 burstDamage at R 5, d " + d);
                r3Expect(oldPush == me.lovkar.wakingworld.titanspear.RiftMath.burstPush(d, 5.0), "12 burstPush at R 5, d " + d);
            }
        }
        r3Expect(me.lovkar.wakingworld.titanspear.RiftMath.PULL_RADIUS == 7.0 && me.lovkar.wakingworld.titanspear.RiftMath.BURST_RADIUS == 5.0
                && me.lovkar.wakingworld.titanspear.RiftMath.BURST_DAMAGE == 14.0F && me.lovkar.wakingworld.titanspear.RiftMath.PULL_CAP == 0.6
                && me.lovkar.wakingworld.titanspear.RiftMath.BURST_UP == 0.45, "12 the normal rift's numbers");
        // the overcharged rift: pull r 10, burst r 8 for 18, cap 0.8, 60 ticks
        for (double d : samples) {
            double over = (0.06 + 0.10 * (1.0 - d / 10.0)) * (1.0 - 0.25);
            r3Expect(Math.abs(over - me.lovkar.wakingworld.titanspear.RiftMath.pullStrength(d, me.lovkar.wakingworld.titanspear.RiftMath.pullRadius(true), 0.25, false,
                    me.lovkar.wakingworld.titanspear.RiftMath.pullCap(true))) < 1.0E-12, "12 overcharged pullStrength at d " + d);
            double damage = 18.0 * Math.max(0.5, 1.0 - 0.5 * d / 8.0);
            r3Expect(damage == me.lovkar.wakingworld.titanspear.RiftMath.burstDamage(d, me.lovkar.wakingworld.titanspear.RiftMath.burstBase(true),
                    me.lovkar.wakingworld.titanspear.RiftMath.burstRadius(true)), "12 overcharged burstDamage at d " + d);
        }
        r3Expect(me.lovkar.wakingworld.titanspear.RiftMath.pullRadius(true) == 10.0 && me.lovkar.wakingworld.titanspear.RiftMath.burstRadius(true) == 8.0
                && me.lovkar.wakingworld.titanspear.RiftMath.burstBase(true) == 18.0F && me.lovkar.wakingworld.titanspear.RiftMath.pullCap(true) == 0.8
                && me.lovkar.wakingworld.titanspear.RiftMath.pullRadius(false) == 7.0 && me.lovkar.wakingworld.titanspear.RiftMath.burstRadius(false) == 5.0
                && me.lovkar.wakingworld.titanspear.RiftMath.burstBase(false) == 14.0F && me.lovkar.wakingworld.titanspear.RiftMath.pullCap(false) == 0.6, "12 the radii, the damage and the cap by the flag");
        // a strength never passes the cap; the horizontal cap brings a fast target back to it and leaves a slow one
        r3Expect(me.lovkar.wakingworld.titanspear.RiftMath.pullStrength(0.0, 7.0, 0.0, false, 0.05) == 0.05, "12 pullStrength is capped");
        double scale = me.lovkar.wakingworld.titanspear.RiftMath.horizontalCap(0.5, 0.5, 0.6);
        r3Expect(Math.abs(Math.hypot(0.5 * scale, 0.5 * scale) - 0.6) < 1.0E-12 && me.lovkar.wakingworld.titanspear.RiftMath.horizontalCap(0.2, 0.1, 0.6) == 1.0,
                "12 horizontalCap");
        r3Expect(me.lovkar.wakingworld.titanspear.RiftMath.riftTicks(false) == 50 && me.lovkar.wakingworld.titanspear.RiftMath.riftTicks(true) == 60, "12 riftTicks 50 and 60");
        // the frame index of the tear: the burst frame 6 at 50 (normal) or 60 (overcharged), 7 two ticks later, still holding the tick before
        for (int ticks : new int[] {50, 60}) {
            int f = me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(ticks - 1, ticks);
            r3Expect(f >= 3 && f <= 5, "12 the tear holds the tick before the burst at " + ticks + ", frame " + f);
            r3Expect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(ticks, ticks) == 6 && me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(ticks + 2, ticks) == 7
                    && me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(ticks + 4, ticks) == -1, "12 the tear closes 6, 7, gone from the burst at " + ticks);
        }
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(50, 60) >= 3 && me.lovkar.wakingworld.titanspear.SpearFxMath.riftTearFrame(50, 60) <= 5,
                "12 an overcharged tear is still held at tick 50");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(20) == 6 && me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(20, 20) == 6
                && me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(39, 40) >= 3 && me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(40, 40) == 6
                && me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(42, 40) == 7 && me.lovkar.wakingworld.titanspear.SpearFxMath.dashTearFrame(44, 40) == -1,
                "12 an overcharged dash's tear holds to tick 40 and shuts there");
        // the overcharged Dash's small rift: pull from tick 4 to 39 within 6, burst at 40 in 4.5: 12 at the centre, 6 at the edge
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.DASH_RIFT_FROM == 4 && me.lovkar.wakingworld.titanspear.SpearMotion.DASH_RIFT_BURST_TICK == 40
                && me.lovkar.wakingworld.titanspear.SpearMotion.DASH_RIFT_PULL_RADIUS == 6.0 && me.lovkar.wakingworld.titanspear.SpearMotion.DASH_RIFT_BLAST_RADIUS == 4.5
                && me.lovkar.wakingworld.titanspear.SpearMotion.DASH_RIFT_BURST_DAMAGE == 12.0F, "12 the Dash rift's constants");
        r3Expect(me.lovkar.wakingworld.titanspear.RiftMath.burstDamage(0.0, 12.0, 4.5) == 12.0 && me.lovkar.wakingworld.titanspear.RiftMath.burstDamage(4.5, 12.0, 4.5) == 6.0
                && me.lovkar.wakingworld.titanspear.RiftMath.burstDamage(9.0, 12.0, 4.5) == 6.0, "12 the Dash rift's burst is 12 at the centre and 6 at the edge");
        // the overcharged Slam: radius 9 (water 4.5), 18 - 9 d/9 + bonus, knockback x1.2
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(false, true) == 9.0 && me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(true, true) == 4.5
                && me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(false, false) == 6.0 && me.lovkar.wakingworld.titanspear.SpearMotion.slamRadius(true, false) == 3.0, "12 the slam's radii");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.slamDamageOver(0.0, 0) == 18.0F && me.lovkar.wakingworld.titanspear.SpearMotion.slamDamageOver(9.0, 0) == 9.0F
                && me.lovkar.wakingworld.titanspear.SpearMotion.slamDamageOver(4.5, 2) == 15.5F && me.lovkar.wakingworld.titanspear.SpearMotion.slamDamageOver(20.0, 0) == 9.0F
                && me.lovkar.wakingworld.titanspear.SpearMotion.slamDamage(0.0, 3, true) == 21.0F && me.lovkar.wakingworld.titanspear.SpearMotion.slamDamage(0.0, 3, false) == 17.0F,
                "12 slamDamageOver");
        r3Expect(Math.abs(me.lovkar.wakingworld.titanspear.SpearMotion.slamKnockback(0.0, true) - 1.32) < 1.0E-12
                && me.lovkar.wakingworld.titanspear.SpearMotion.slamKnockback(0.0, false) == me.lovkar.wakingworld.titanspear.SpearMotion.slamKnockback(0.0), "12 the overcharged slam's knockback is x1.2");
        // the water flag: an overcharged water slam (4.5) is water, not a land slam's smaller ring; the old rule holds for a normal one
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.slamWater(4.5, true) && !me.lovkar.wakingworld.titanspear.SpearMotion.slamWater(9.0, true)
                && me.lovkar.wakingworld.titanspear.SpearMotion.slamWater(3.0, false) && !me.lovkar.wakingworld.titanspear.SpearMotion.slamWater(6.0, false)
                && !me.lovkar.wakingworld.titanspear.SpearMotion.slamWater(4.5, false), "12 slamWater");
        // the ring volley: 72 degrees apart, five shards all the way round
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.ringDegrees(0) == 0.0 && me.lovkar.wakingworld.titanspear.SpearMotion.ringDegrees(1) == 72.0
                && me.lovkar.wakingworld.titanspear.SpearMotion.ringDegrees(4) == 288.0, "12 the ring's angles");
        r3Expect(me.lovkar.wakingworld.titanspear.SpearMotion.CHAIN_GROUP_MAX == 4 && me.lovkar.wakingworld.titanspear.SpearMotion.CHAIN_GROUP_RADIUS == 4.0, "12 the chain group's size and reach");
        // the example of plan section 2: Rift 8 s, overcharged, with the Heart = 160 x 1.5 x 0.75 = 180
        r3Expect(me.lovkar.wakingworld.titanspear.SpearCooldowns.ticks(160, true, 1.5, true, 0.25, false) == 180, "12 the cooldown example");
        System.out.println("round 3 (R3e): RiftMath against the old inline rift, the overcharged rift, Dash rift, Slam, ring and water flag OK");
    }

    /**
     * R3f: case 15, the charge ring's frames (plan 3.2), and the numbers the rest of the charge feedback reads, the textures' sizes against them, the
     * soul wisp's flight against the heal's delay, and the twelve sounds' entries (json, files, subtitles).
     */
    private static void round3f() {
        // 15. lit(f) = round(24 f), the pips at 8 / 16 / 24 (the thirds), frames inside 0-24
        for (int k = 0; k <= 96; k++) {
            float f = k / 96.0F;
            int want = Math.round(24.0F * f);
            r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.lit(f) == want, "15 lit(" + f + ") is " + me.lovkar.wakingworld.client.spear.ChargeRing.lit(f) + ", not round(24 f) = " + want);
        }
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.lit(1.0F / 3.0F) == 8 && me.lovkar.wakingworld.client.spear.ChargeRing.lit(2.0F / 3.0F) == 16
                && me.lovkar.wakingworld.client.spear.ChargeRing.lit(1.0F) == 24 && me.lovkar.wakingworld.client.spear.ChargeRing.lit(0.0F) == 0, "15 the pips are not at 8, 16 and 24");
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.lit(-1.0F) == 0 && me.lovkar.wakingworld.client.spear.ChargeRing.lit(Float.NaN) == 0
                && me.lovkar.wakingworld.client.spear.ChargeRing.lit(5.0F) == 24, "15 lit does not clamp below the minimum (f = -1) and above full");
        for (float f = -3.0F; f <= 4.0F; f += 0.01F) {
            int l = me.lovkar.wakingworld.client.spear.ChargeRing.lit(f);
            r3Expect(l >= 0 && l < me.lovkar.wakingworld.client.spear.ChargeRing.FRAMES, "15 lit(" + f + ") = " + l + " is outside the 25 frames");
        }
        // overLit: empty at the start, ready from `over` ticks on, never backwards, frames inside 0-13 (12 lit, then the ready frame)
        for (int over : new int[]{0, 1, 5, 10, 20, 100}) {
            int last = 0;
            for (int t = -3; t <= over + 50; t++) {
                int fr = me.lovkar.wakingworld.client.spear.ChargeRing.overLit(t, over);
                r3Expect(fr >= 0 && fr < me.lovkar.wakingworld.client.spear.ChargeRing.OVER_FRAMES, "15 overLit(" + t + ", " + over + ") = " + fr + " is outside the 14 frames");
                r3Expect(fr >= last, "15 overLit runs backwards at " + t + " of " + over);
                // an overcharge of no length is ready at once; any other is ready exactly from its last tick on
                r3Expect((fr == me.lovkar.wakingworld.client.spear.ChargeRing.OVER_READY) == (over <= 0 || t >= over), "15 overLit is ready at the wrong tick: " + t + " of " + over);
                last = fr;
            }
            if (over > 0) r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.overLit(0, over) == 0 && me.lovkar.wakingworld.client.spear.ChargeRing.overLit(over - 1, over) <= 12
                    && me.lovkar.wakingworld.client.spear.ChargeRing.overLit(over, over) == 13, "15 overLit's ends, over " + over);
        }
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.overLit(10, 20) == 6, "15 half the overcharge is 6 of 12 segments");
        // the textures hold exactly those frames
        try {
            java.nio.file.Path gui = java.nio.file.Paths.get("resources", "assets", "wakingworld", "textures", "gui", "spear");
            java.awt.image.BufferedImage a = javax.imageio.ImageIO.read(gui.resolve("charge_ring.png").toFile());
            java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(gui.resolve("charge_ring_over.png").toFile());
            r3Expect(a.getWidth() == me.lovkar.wakingworld.client.spear.ChargeRing.FRAME * me.lovkar.wakingworld.client.spear.ChargeRing.FRAMES
                    && a.getHeight() == me.lovkar.wakingworld.client.spear.ChargeRing.FRAME, "15 charge_ring.png is " + a.getWidth() + "x" + a.getHeight() + ", not 25 frames of 20x20");
            r3Expect(b.getWidth() == me.lovkar.wakingworld.client.spear.ChargeRing.OVER_FRAME * me.lovkar.wakingworld.client.spear.ChargeRing.OVER_FRAMES
                    && b.getHeight() == me.lovkar.wakingworld.client.spear.ChargeRing.OVER_FRAME, "15 charge_ring_over.png is " + b.getWidth() + "x" + b.getHeight() + ", not 14 frames of 26x26");
            // frame k of the inner ring has the lit segments of k: the count of fully opaque pixels never falls with k, and frame 0 has none but the pips
            int prevOpaque = -1;
            for (int k = 0; k < 25; k++) {
                int opaque = 0;
                for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) if ((a.getRGB(k * 20 + x, y) >>> 24) == 255) opaque++;
                r3Expect(opaque >= prevOpaque, "15 charge_ring frame " + k + " has fewer lit pixels than the one before");
                prevOpaque = opaque;
            }
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("round 3: 15 the ring textures: " + ex, ex);
        }
        // the hold as the feedback reads it (SpearCharge's rules): Dash, minimum 6, full 60, overcharge 20 with the Void Sigil
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        var c0 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 5, 60, 20, true);
        var c1 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 6, 60, 20, true);
        var c2 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 60, 60, 20, true);
        var c3 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 79, 60, 20, true);
        var c4 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 80, 60, 20, true);
        var c5 = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 80, 60, 20, false);
        r3Expect(c0.f() == -1.0F && c0.f0() == 0.0F && c1.f() == 0.0F && c2.f() == 1.0F && c2.full() && !c1.full() && c2.fullHeld() == 60 && c2.min() == 6,
                "15 a hold's fraction is -1 below the minimum, 0 at it and 1 at full");
        r3Expect(!c2.over() && !c3.over() && c4.over() && c4.pastFull() == 20 && c3.pastFull() == 19 && !c5.over(), "15 a hold is overcharged 20 ticks past full, with the Void Sigil only");
        var combo = me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, true, 56, 60, 20, true);
        r3Expect(combo.min() == 2 && combo.fullHeld() == 56 && combo.f() == 1.0F && combo.full(), "15 a combo hold has its minimum at 2 and reaches full 4 ticks sooner");
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.Charge.of(dash, false, 5, 5, 20, true).fullHeld() == 7, "15 a full charge below the minimum is guarded");
        // the stages, the hum, the embers, the vein, the FOV
        float[][] stages = {{-1.0F, 0}, {0.0F, 0}, {0.33F, 0}, {1.0F / 3.0F, 1}, {0.6F, 1}, {2.0F / 3.0F, 2}, {0.99F, 2}, {1.0F, 3}};
        for (float[] st : stages) r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.stageOf(st[0]) == (int) st[1], "15 stageOf(" + st[0] + ")");
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.humPitch(0.0F) == 0.8F && Math.abs(me.lovkar.wakingworld.client.spear.ChargeRing.humPitch(1.0F) - 1.3F) < 1.0E-6F
                && me.lovkar.wakingworld.client.spear.ChargeRing.humPitch(-1.0F) == 0.8F && Math.abs(me.lovkar.wakingworld.client.spear.ChargeRing.humPitch(0.5F) - 1.05F) < 1.0E-6F, "15 the hum's pitch is 0.8 + 0.5 f");
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.emberScale(0.0F) == 1.0F && me.lovkar.wakingworld.client.spear.ChargeRing.emberScale(1.0F) == 2.5F
                && me.lovkar.wakingworld.client.spear.ChargeRing.emberScale(2.0F) == 2.5F, "15 the embers grow from x1 to x2.5");
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.veinHz(0.0F) == 1.0F && me.lovkar.wakingworld.client.spear.ChargeRing.veinHz(1.0F) == 3.0F
                && me.lovkar.wakingworld.client.spear.ChargeRing.veinHz(0.5F) == 2.0F, "15 the vein pulses at 1 + 2 f Hz");
        r3Expect(Math.abs(me.lovkar.wakingworld.client.spear.ChargeRing.fovPush(0.0F) - 0.08F) < 1.0E-6F && Math.abs(me.lovkar.wakingworld.client.spear.ChargeRing.fovPush(1.0F) - 0.14F) < 1.0E-6F,
                "15 the field of view narrows by 8 % to 14 %");
        // the combo arc: the whole 17 columns at the start of the window, shrinking about the middle, gone when it closes; a circle's drop
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(1.0F) == 8 && me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(0.5F) == 4
                && me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(0.01F) == 0 && me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(0.0F) == -1
                && me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(-1.0F) == -1, "15 the combo arc's width");
        int lastHalf = 9;
        for (float left = 1.0F; left > 0.0F; left -= 0.01F) {
            int half = me.lovkar.wakingworld.client.spear.ChargeRing.arcHalfWidth(left);
            r3Expect(half <= lastHalf && half >= 0 && half <= 8, "15 the combo arc grows again as the window runs out at " + left);
            lastHalf = half;
        }
        r3Expect(me.lovkar.wakingworld.client.spear.ChargeRing.arcDrop(0) == 0 && me.lovkar.wakingworld.client.spear.ChargeRing.arcDrop(8) == 2
                && me.lovkar.wakingworld.client.spear.ChargeRing.arcDrop(-8) == me.lovkar.wakingworld.client.spear.ChargeRing.arcDrop(8), "15 the arc's curve");
        // the window's share left (SpearComboClient.windowLeft): a release of ability 2 at game time 100 with a 60-tick window: full at the release, half
        // 30 ticks on, nothing from tick 160, nothing for no window, no release yet or a clock from before it
        r3Expect(me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 60, 100L, 0.0F) == 1.0F
                && Math.abs(me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 60, 130L, 0.0F) - 0.5F) < 1.0E-6F
                && Math.abs(me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 60, 129L, 0.5F) - 30.5F / 60.0F) < 1.0E-5F
                && me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 60, 160L, 0.0F) == -1.0F
                && me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 0, 100L, 0.0F) == -1.0F
                && me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(-1, 100L, 60, 100L, 0.0F) == -1.0F
                && me.lovkar.wakingworld.client.spear.SpearComboClient.windowLeft(2, 100L, 60, 99L, 0.0F) == -1.0F, "15 the combo window's share left");
        me.lovkar.wakingworld.client.spear.SpearComboClient.clear();
        r3Expect(me.lovkar.wakingworld.client.spear.SpearComboClient.lastAbilityIndex() == -1, "15 no last ability before the first release");
        // the soul wisp flies exactly as long as the heal is held back, and a kill's is twice the size
        r3Expect(me.lovkar.wakingworld.client.fx.effects.SoulWispFx.FLIGHT == me.lovkar.wakingworld.titanspear.SpearLifeSteal.DELAY
                && me.lovkar.wakingworld.client.fx.effects.SoulWispFx.KILL == 2.0, "15 a soul's flight is the heal's delay, and a kill's wisp is twice the size");
        // the twelve sounds: each is in sounds.json with its file, its subtitle line and the player category
        try {
            java.nio.file.Path res = java.nio.file.Paths.get("resources", "assets", "wakingworld");
            com.google.gson.JsonObject sounds = fxJson(res.resolve("sounds.json"));
            com.google.gson.JsonObject lang = fxJson(res.resolve("lang/en_us.json"));
            String[] names = {"charge_hum", "charge_stage", "charge_full", "overcharge_hum", "overcharge_ready", "overcharge_release", "soul_steal", "soul_take",
                    "heart_bind", "void_bind", "combo_chime", "combo_cut"};
            for (String n : names) {
                com.google.gson.JsonObject e = sounds.getAsJsonObject("item.titan_spear." + n);
                r3Expect(e != null, "15 sounds.json has no item.titan_spear." + n);
                r3Expect("player".equals(e.get("category").getAsString()) && e.getAsJsonArray("sounds").size() == 1, "15 " + n + ": category or sound list");
                String file = e.getAsJsonArray("sounds").get(0).getAsJsonObject().get("name").getAsString();
                r3Expect(file.equals("wakingworld:item/titan_spear/" + n) && java.nio.file.Files.size(res.resolve("sounds/item/titan_spear/" + n + ".ogg")) > 1000, "15 " + n + ": the OGG is missing or tiny");
                String sub = e.get("subtitle").getAsString();
                r3Expect(sub.equals("subtitles.wakingworld.item.titan_spear." + n) && lang.has(sub), "15 " + n + ": the subtitle line");
            }
            // the loops are 2.000 s of mono 44.1 kHz in the OGG (88200 samples): read from the Ogg's last page, its granule position
            for (String n : new String[]{"charge_hum", "overcharge_hum"}) {
                byte[] ogg = java.nio.file.Files.readAllBytes(res.resolve("sounds/item/titan_spear/" + n + ".ogg"));
                long granule = -1;
                for (int i = ogg.length - 27; i >= 0; i--) {
                    if (ogg[i] == 'O' && ogg[i + 1] == 'g' && ogg[i + 2] == 'g' && ogg[i + 3] == 'S') {
                        granule = 0;
                        for (int b = 7; b >= 0; b--) granule = (granule << 8) | (ogg[i + 6 + b] & 0xFF);
                        break;
                    }
                }
                r3Expect(granule == 88200L, "15 " + n + " is " + granule + " samples long, not 88200 (2.000 s)");
            }
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("round 3: 15 the sounds: " + ex, ex);
        }
        // R3b's polish: a long dash's bolt has more segments (about one a block, 8 to 24), and the short bolt is as it was
        r3Expect(me.lovkar.wakingworld.titanspear.SpearFxMath.boltSegments(0.0) == 8 && me.lovkar.wakingworld.titanspear.SpearFxMath.boltSegments(8.0) == 8
                && me.lovkar.wakingworld.titanspear.SpearFxMath.boltSegments(9.0) == 9 && me.lovkar.wakingworld.titanspear.SpearFxMath.boltSegments(40.0) == 24
                && me.lovkar.wakingworld.titanspear.SpearFxMath.boltSegments(200.0) == me.lovkar.wakingworld.titanspear.SpearFxMath.BOLT_SEGMENTS_MAX, "15 a bolt's segments grow with its length");
        for (int i = 0; i <= 8; i++) {
            r3Expect(me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(7L, 4, i) == me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(7L, 4, i, 8), "15 the short bolt changed");
        }
        for (int i = 0; i <= 24; i++) {
            double o = me.lovkar.wakingworld.titanspear.SpearFxMath.boltOffset(11L, 6, i, 24);
            r3Expect(Math.abs(o) <= me.lovkar.wakingworld.titanspear.SpearFxMath.BOLT_JITTER && (i != 0 && i != 24 || o == 0.0), "15 a 24-segment bolt strays too far or is not pinned at its ends");
        }
        System.out.println("round 3 (R3f): ring frames, charge numbers, combo arc, the textures' sizes, the wisp's flight and the twelve sounds OK");
    }

    /** R3g: case 18, the charge move speed (plan 3.4). */
    private static void round3g() {
        final float[] speeds = {0.2F, 0.5F, 1.0F};
        final float[] scales = {1.0F, 2.5F, 5.0F};
        final float[] nets = {0.2F, 0.5F, 1.0F};
        for (int i = 0; i < speeds.length; i++) {
            final float scale = me.lovkar.wakingworld.titanspear.SpearCharge.moveScale(speeds[i]);
            final float net = 1.0F * scale * 0.2F;          // impulse 1, the charge scaler, then vanilla's x0.2 for using an item
            r3Expect(scale == scales[i] && Math.abs(net - nets[i]) < 1.0E-6F, "18 charge move: speed " + speeds[i] + " scales by " + scale + ", net " + net);
        }
        System.out.println("round 3: charge move OK");
    }
}
