import com.electronwill.nightconfig.core.UnmodifiableConfig;
import me.lovkar.wakingworld.WakingConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The config spec, without a game. Building it is where an unbalanced push/pop, a duplicate key or a
 * default outside its own range blows up, and none of those show themselves until a world is loaded.
 * Prints every path in both specs so a section that moved is visible in the diff.
 */
public final class ConfigCheck {
    public static void main(String[] args) {
        List<String> server = walk(WakingConfig.SPEC.getSpec());
        List<String> client = walk(WakingConfig.CLIENT_SPEC.getSpec());
        System.out.println("server config: " + server.size() + " settings");
        for (String s : server) System.out.println("  " + s);
        System.out.println("client config: " + client.size() + " settings");
        for (String s : client) System.out.println("  " + s);

        // the parts of the mod must all be there, and under [features]
        String[] parts = {"features.colossi", "features.titan", "features.cataclysms",
                "features.kingdoms", "features.ruins", "features.namedLands"};
        for (String p : parts) {
            if (!server.contains(p)) throw new AssertionError("missing: " + p);
        }
        if (server.contains("lands.namedLands")) throw new AssertionError("namedLands is in two places");
        if (server.contains("cataclysms.greeting")) throw new AssertionError("the greeting is not a cataclysm");
        if (!server.contains("story.greeting")) throw new AssertionError("missing: story.greeting");
        // the shape sits with the other volcano settings, and with no config loaded it is the default
        if (!server.contains("cataclysms.volcanoShape")) throw new AssertionError("missing: cataclysms.volcanoShape");
        if (!"mixed".equals(WakingConfig.volcanoShape())) throw new AssertionError("volcanoShape with no config loaded");
        // A world's config file written before a key existed is corrected on load, every missing key
        // to its default - an empty file is the far end of that. A list of allowed values that cannot
        // be asked about null (List.of) threw right here, and the server would not start.
        com.electronwill.nightconfig.core.CommentedConfig empty = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        WakingConfig.SPEC.correct(empty);
        if (!"mixed".equals(empty.get("cataclysms.volcanoShape"))) {
            throw new AssertionError("an empty config was corrected to volcanoShape " + empty.get("cataclysms.volcanoShape"));
        }
        // nothing is unloaded-safe by accident: with no config loaded every part answers false, and
        // every switch under a part answers false with it
        if (WakingConfig.colossi() || WakingConfig.cataclysms() || WakingConfig.kingdoms()
                || WakingConfig.ruins() || WakingConfig.titan() || WakingConfig.namedLands()) {
            throw new AssertionError("a part answered true with no config loaded");
        }
        if (WakingConfig.tornadoes() || WakingConfig.volcanoes() || WakingConfig.bloodMoons()
                || WakingConfig.earthquakes() || WakingConfig.meteorShowers() || WakingConfig.unrest()
                || WakingConfig.blight() || WakingConfig.omens() || WakingConfig.bloodMoonColossi()) {
            throw new AssertionError("a cataclysm answered true with no config loaded");
        }
        if (WakingConfig.answerChance() != 0.0) throw new AssertionError("answerChance with no config loaded");
        // the spawn shelter sits with the other safe radii, and is on (64) for every server by default
        if (!server.contains("cataclysms.spawnShelterRadius")) throw new AssertionError("missing: cataclysms.spawnShelterRadius");
        if (WakingConfig.spawnShelterRadius() != 64) throw new AssertionError("spawnShelterRadius with no config loaded: " + WakingConfig.spawnShelterRadius());
        if (!Integer.valueOf(64).equals(empty.get("cataclysms.spawnShelterRadius"))) {
            throw new AssertionError("an empty config was corrected to spawnShelterRadius " + empty.get("cataclysms.spawnShelterRadius"));
        }
        // the Titan's Void Spear: seven keys in [titan], their defaults on a corrected empty file, and off unloaded
        Object[][] spear = {
                {"titan.spear", Boolean.TRUE},
                {"titan.spearMaxCopies", 5},
                {"titan.spearLimitOn", "dedicated"},
                {"titan.spearPassDown", Boolean.TRUE},
                {"titan.spearMinShare", 0.10},
                {"titan.spearCooldown", 8},
                {"titan.spearRiftHitsPlayers", Boolean.FALSE},
        };
        for (Object[] k : spear) {
            String path = (String) k[0];
            if (!server.contains(path)) throw new AssertionError("missing: " + path);
            if (!k[1].equals(empty.get(path))) throw new AssertionError("an empty config was corrected to " + path + " = " + empty.get(path) + ", not " + k[1]);
        }
        if (WakingConfig.spear()) throw new AssertionError("spear answered true with no config loaded");
        if (WakingConfig.spearMaxCopies() != 5 || !"dedicated".equals(WakingConfig.spearLimitOn()) || !WakingConfig.spearPassDown()
                || WakingConfig.spearMinShare() != 0.10 || WakingConfig.spearCooldown() != 8 || WakingConfig.spearRiftHitsPlayers()) {
            throw new AssertionError("a spear setting with no config loaded is not its default");
        }
        System.out.println("config: titan spear keys " + spear.length + " OK");
        // round 2 (plan 2 section 2.5): the four cooldowns, the PvP scale, recall, price and transfer, in [titan]; their defaults on a
        // corrected empty file, and the same with no config loaded
        Object[][] spear2 = {
                {"titan.spearDashCooldown", 6},
                {"titan.spearVolleyCooldown", 7},
                {"titan.spearChainCooldown", 8},
                {"titan.spearSlamCooldown", 12},
                {"titan.spearPvpScale", 0.7},
                {"titan.spearRecallDistance", 32},
                {"titan.spearPriceBase", 800},
                {"titan.spearTransferCooldown", 600},
        };
        for (Object[] k : spear2) {
            String path = (String) k[0];
            if (!server.contains(path)) throw new AssertionError("missing: " + path);
            if (!k[1].equals(empty.get(path))) throw new AssertionError("an empty config was corrected to " + path + " = " + empty.get(path) + ", not " + k[1]);
        }
        if (WakingConfig.spearDashCooldown() != 6 || WakingConfig.spearVolleyCooldown() != 7 || WakingConfig.spearChainCooldown() != 8
                || WakingConfig.spearSlamCooldown() != 12 || WakingConfig.spearPvpScale() != 0.7 || WakingConfig.spearRecallDistance() != 32
                || WakingConfig.spearPriceBase() != 800 || WakingConfig.spearTransferCooldown() != 600) {
            throw new AssertionError("a round 2 spear setting with no config loaded is not its default");
        }
        // the ability table's own default seconds are the config's defaults (one source of truth to keep in step)
        int[] table = {WakingConfig.spearCooldown(), WakingConfig.spearDashCooldown(), WakingConfig.spearVolleyCooldown(),
                WakingConfig.spearChainCooldown(), WakingConfig.spearSlamCooldown()};
        for (me.lovkar.wakingworld.titanspear.Ability a : me.lovkar.wakingworld.titanspear.Ability.values()) {
            if (a.defaultCooldownSeconds() != table[a.index()]) throw new AssertionError(a + " table cooldown " + a.defaultCooldownSeconds() + " is not the config's " + table[a.index()]);
            if (a.cooldownTicks() != a.defaultCooldownTicks()) throw new AssertionError(a + " cooldownTicks with no config loaded");
        }
        // the cooldown stamp's clock guard covers the largest legal cooldown: each cooldown key and the dual surcharge pushed far above
        // their range are corrected to their maxima, and the longest of them plus the surcharge fits SpearReady.MAX_COOLDOWN_TICKS
        int longestSeconds = 0;
        for (String path : new String[]{"titan.spearCooldown", "titan.spearDashCooldown", "titan.spearVolleyCooldown", "titan.spearChainCooldown",
                "titan.spearSlamCooldown", "titan.spearDualCooldownSeconds"}) {
            com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
            WakingConfig.SPEC.correct(c);
            c.set(path, 1_000_000);
            WakingConfig.SPEC.correct(c);
            int max = ((Number) c.get(path)).intValue();
            if (path.endsWith("DualCooldownSeconds")) {
                if (max != me.lovkar.wakingworld.titanspear.SpearReady.MAX_DUAL_SURCHARGE_SECONDS) throw new AssertionError(path + " max " + max + " is not SpearReady's");
            } else {
                longestSeconds = Math.max(longestSeconds, max);
            }
        }
        if (longestSeconds != me.lovkar.wakingworld.titanspear.SpearReady.MAX_ABILITY_COOLDOWN_SECONDS
                || (longestSeconds + me.lovkar.wakingworld.titanspear.SpearReady.MAX_DUAL_SURCHARGE_SECONDS) * 20L > me.lovkar.wakingworld.titanspear.SpearReady.MAX_COOLDOWN_TICKS) {
            throw new AssertionError("the longest legal cooldown " + longestSeconds + " s + the dual surcharge is beyond SpearReady.MAX_COOLDOWN_TICKS "
                    + me.lovkar.wakingworld.titanspear.SpearReady.MAX_COOLDOWN_TICKS);
        }
        // the client keys, in [spear], all on
        com.electronwill.nightconfig.core.CommentedConfig emptyClient = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
        WakingConfig.CLIENT_SPEC.correct(emptyClient);
        for (String path : new String[]{"spear.spearScreenEffects", "spear.spearScreenDistortion", "spear.spearSneakScroll", "spear.spearCustomPoses"}) {
            if (!client.contains(path)) throw new AssertionError("missing: " + path);
            if (!Boolean.TRUE.equals(emptyClient.get(path))) throw new AssertionError("an empty client config was corrected to " + path + " = " + emptyClient.get(path));
        }
        if (!WakingConfig.spearScreenEffects() || !WakingConfig.spearScreenDistortion() || !WakingConfig.spearSneakScroll() || !WakingConfig.spearCustomPoses()) {
            throw new AssertionError("a spear client setting with no config loaded is not on");
        }
        // the glow switch (W8): there, off in an empty client config, and off with no config loaded (pixel glows by default)
        if (!client.contains("spear.spearSmoothGlow")) throw new AssertionError("missing: spear.spearSmoothGlow");
        if (!Boolean.FALSE.equals(emptyClient.get("spear.spearSmoothGlow"))) {
            throw new AssertionError("an empty client config was corrected to spear.spearSmoothGlow = " + emptyClient.get("spear.spearSmoothGlow"));
        }
        if (WakingConfig.spearSmoothGlow()) throw new AssertionError("spearSmoothGlow with no config loaded is not off");
        // the sigil client keys (W11, W11R): the screen's motes, the element glyphs and the element halos on by default, the orbiting rite camera off, with and without a loaded config
        for (String path : new String[]{"spear.sigilScreenMotes", "spear.spearElementGlyphs", "spear.spearElementHalos"}) {
            if (!client.contains(path)) throw new AssertionError("missing: " + path);
            if (!Boolean.TRUE.equals(emptyClient.get(path))) throw new AssertionError("an empty client config was corrected to " + path + " = " + emptyClient.get(path));
        }
        if (!client.contains("spear.sigilRiteCamera")) throw new AssertionError("missing: spear.sigilRiteCamera");
        if (!Boolean.FALSE.equals(emptyClient.get("spear.sigilRiteCamera"))) {
            throw new AssertionError("an empty client config was corrected to spear.sigilRiteCamera = " + emptyClient.get("spear.sigilRiteCamera"));
        }
        if (!WakingConfig.sigilScreenMotes() || !WakingConfig.spearElementGlyphs() || !WakingConfig.spearElementHalos() || WakingConfig.sigilRiteCamera()) {
            throw new AssertionError("a sigil client setting with no config loaded is not at its default (motes on, glyphs on, halos on, camera off)");
        }
        System.out.println("config: titan spear round 2 keys " + spear2.length + " + 6 client OK");
        // the sigils (W10, sigil plan 6): ten keys in [titan] - each with its default on a corrected empty file, its range held (a value just
        // outside is corrected into the range, the two ends are kept), and the same default with no config loaded
        Object[][] sigils = {
                // path, default, min, max
                {"titan.sigilsEnabled", Boolean.TRUE, null, null},
                {"titan.sigilRiteMaxMove", 1.5, 0.5, 4.0},
                {"titan.sigilAltarReach", 6, 3, 16},
                {"titan.sigilCalmTicks", 100, 0, 600},
                {"titan.sigilPriceStep", 0.20, 0.0, 1.0},
                {"titan.spearElementPower", 1.0, 0.0, 3.0},
                {"titan.spearElementPvpControlScale", 0.5, 0.0, 1.0},
                {"titan.spearElementStrainScale", 1.0, 0.0, 2.0},
                {"titan.spearDualCooldownSeconds", 2, 0, 10},
                {"titan.spearElementHoldImmunitySeconds", 4, 0, 20},
        };
        for (Object[] k : sigils) {
            String path = (String) k[0];
            if (!server.contains(path)) throw new AssertionError("missing: " + path);
            if (!k[1].equals(empty.get(path))) throw new AssertionError("an empty config was corrected to " + path + " = " + empty.get(path) + ", not " + k[1]);
            if (k[2] == null) continue;
            for (Object end : new Object[]{k[2], k[3]}) {
                com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
                WakingConfig.SPEC.correct(c);
                c.set(path, end);
                WakingConfig.SPEC.correct(c);
                if (!end.equals(c.get(path))) throw new AssertionError(path + " does not keep its own end " + end + ": " + c.get(path));
            }
            Object below = k[2] instanceof Integer i ? (Object) (i - 1) : (Object) ((Double) k[2] - 0.5);
            Object above = k[3] instanceof Integer i ? (Object) (i + 1) : (Object) ((Double) k[3] + 0.5);
            for (Object out : new Object[]{below, above}) {
                com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
                WakingConfig.SPEC.correct(c);
                c.set(path, out);
                WakingConfig.SPEC.correct(c);
                double got = ((Number) c.get(path)).doubleValue();
                if (got < ((Number) k[2]).doubleValue() || got > ((Number) k[3]).doubleValue() || got == ((Number) out).doubleValue()) {
                    throw new AssertionError(path + " took " + out + " (outside its range): " + c.get(path));
                }
            }
        }
        if (!WakingConfig.sigilsEnabled() || WakingConfig.sigilRiteMaxMove() != 1.5 || WakingConfig.sigilAltarReach() != 6 || WakingConfig.sigilCalmTicks() != 100
                || WakingConfig.sigilPriceStep() != 0.20 || WakingConfig.spearElementPower() != 1.0 || WakingConfig.spearElementPvpControlScale() != 0.5
                || WakingConfig.spearElementStrainScale() != 1.0 || WakingConfig.spearDualCooldownSeconds() != 2 || WakingConfig.spearElementHoldImmunitySeconds() != 4) {
            throw new AssertionError("a sigil setting with no config loaded is not its default");
        }
        System.out.println("config: sigil keys " + sigils.length + " OK");
        round3a1(server, client, empty, emptyClient);
        round3a2(server, empty);
        System.out.println("config: OK");
    }

    /**
     * Round 3, R3a2 (plan 3 sections 3.14 and 4.2): the two target switches in [titan], spearHitsAllMobs on and spearSparesNamedMobs off
     * on a corrected empty file; with no config loaded the first answers false (a switch, like spearRelics) and the second false; every key
     * has its two lang lines; the language file has the V wheel's new key line and no longer the old one.
     */
    private static void round3a2(List<String> server, com.electronwill.nightconfig.core.CommentedConfig empty) {
        Object[][] keys = {{"titan.spearHitsAllMobs", Boolean.TRUE}, {"titan.spearSparesNamedMobs", Boolean.FALSE}};
        for (Object[] k : keys) {
            String path = (String) k[0];
            if (!server.contains(path)) throw new AssertionError("missing: " + path);
            if (!k[1].equals(empty.get(path))) throw new AssertionError("an empty config was corrected to " + path + " = " + empty.get(path) + ", not " + k[1]);
            // a boolean keeps both values through a correction
            for (Object v : new Object[]{Boolean.TRUE, Boolean.FALSE}) {
                com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
                WakingConfig.SPEC.correct(c);
                c.set(path, v);
                WakingConfig.SPEC.correct(c);
                if (!v.equals(c.get(path))) throw new AssertionError(path + " does not keep " + v + ": " + c.get(path));
            }
        }
        if (WakingConfig.spearHitsAllMobs()) throw new AssertionError("spearHitsAllMobs answered true with no config loaded (a switch answers false)");
        if (WakingConfig.spearSparesNamedMobs()) throw new AssertionError("spearSparesNamedMobs answered true with no config loaded");
        com.google.gson.JsonObject lang;
        try (java.io.Reader r = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("resources/assets/wakingworld/lang/en_us.json"))) {
            lang = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new AssertionError("en_us.json: " + e);
        }
        for (Object[] k : keys) {
            String name = ((String) k[0]).substring("titan.".length());
            for (String key : new String[]{"wakingworld.configuration." + name, "wakingworld.configuration." + name + ".tooltip"}) {
                if (!lang.has(key) || lang.get(key).getAsString().isBlank()) throw new AssertionError("en_us.json has no " + key);
            }
        }
        if (lang.has("key.wakingworld.spear_wheel") || !lang.has("key.wakingworld.spear_power_wheel")) {
            throw new AssertionError("en_us.json must have key.wakingworld.spear_power_wheel and no key.wakingworld.spear_wheel");
        }
        System.out.println("config: round 3 target keys OK");
    }

    /**
     * Round 3, R3a1 (plan 3 sections 3.14 and 4.2): the charge, combo and relic keys in [titan] and the two charge display keys in the
     * client's [spear]; each default on a corrected empty file, each range kept at both ends and enforced just outside, the defaults with no
     * config loaded (spearRelics off), the cooldown rule on those defaults, and every key's two lang lines.
     */
    private static void round3a1(List<String> server, List<String> client, com.electronwill.nightconfig.core.CommentedConfig empty,
                                 com.electronwill.nightconfig.core.CommentedConfig emptyClient) {
        Object[][] keys = {
                // path, default, min, max
                {"titan.spearFullChargeTicks", 60, 20, 200},
                {"titan.spearChargeMoveSpeed", 0.5, 0.2, 1.0},
                {"titan.spearDashRangeFull", 40.0, 8.0, 64.0},
                {"titan.spearChainRangeFull", 64.0, 20.0, 96.0},
                {"titan.spearVolleysFull", 4, 1, 6},
                {"titan.spearVolleyRangeFull", 60.0, 20.0, 96.0},
                {"titan.spearRiftRangeFull", 150.0, 25.0, 160.0},
                {"titan.spearComboSeconds", 1.5, 0.0, 5.0},
                {"titan.spearOverchargeTicks", 20, 10, 100},
                {"titan.spearOverchargeCooldownScale", 1.5, 1.0, 3.0},
                {"titan.spearHeartCooldownCut", 0.25, 0.0, 0.5},
                {"titan.spearLifeSteal", 0.10, 0.0, 0.5},
                {"titan.spearLifeStealCap", 0.0, 0.0, 40.0},
                {"titan.spearRelics", Boolean.TRUE, null, null},
                {"titan.spearComboCharge", 1.0, 0.0, 1.0},                       // R3h: the combo follow-up's charge floor
        };
        for (Object[] k : keys) {
            String path = (String) k[0];
            if (!server.contains(path)) throw new AssertionError("missing: " + path);
            if (!k[1].equals(empty.get(path))) throw new AssertionError("an empty config was corrected to " + path + " = " + empty.get(path) + ", not " + k[1]);
            if (k[2] == null) continue;
            for (Object end : new Object[]{k[2], k[3]}) {
                com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
                WakingConfig.SPEC.correct(c);
                c.set(path, end);
                WakingConfig.SPEC.correct(c);
                if (!end.equals(c.get(path))) throw new AssertionError(path + " does not keep its own end " + end + ": " + c.get(path));
            }
            Object below = k[2] instanceof Integer i ? (Object) (i - 1) : (Object) ((Double) k[2] - 0.05);
            Object above = k[3] instanceof Integer i ? (Object) (i + 1) : (Object) ((Double) k[3] + 0.05);
            for (Object out : new Object[]{below, above}) {
                com.electronwill.nightconfig.core.CommentedConfig c = com.electronwill.nightconfig.core.CommentedConfig.inMemory();
                WakingConfig.SPEC.correct(c);
                c.set(path, out);
                WakingConfig.SPEC.correct(c);
                double got = ((Number) c.get(path)).doubleValue();
                if (got < ((Number) k[2]).doubleValue() || got > ((Number) k[3]).doubleValue() || got == ((Number) out).doubleValue()) {
                    throw new AssertionError(path + " took " + out + " (outside its range): " + c.get(path));
                }
            }
        }
        // the largest minimum charge is 12 (the Slam): a full charge at or below it would leave no span to charge across
        int largestMin = 0;
        for (me.lovkar.wakingworld.titanspear.Ability a : me.lovkar.wakingworld.titanspear.Ability.values()) largestMin = Math.max(largestMin, a.minCharge());
        if (largestMin != 12 || (Integer) keys[0][1] <= largestMin || (Integer) keys[0][2] <= largestMin) {
            throw new AssertionError("spearFullChargeTicks' default and minimum must be above the largest min charge " + largestMin);
        }
        // the combo window's maximum is SpearReady's
        if (Math.round((Double) keys[7][3] * 20) != me.lovkar.wakingworld.titanspear.SpearReady.MAX_COMBO_TICKS) {
            throw new AssertionError("spearComboSeconds' maximum is not SpearReady.MAX_COMBO_TICKS");
        }
        if ((Double) keys[12][1] != 0.0) throw new AssertionError("spearLifeStealCap's default must be 0 (no cap)");
        // with no config loaded: the defaults, and the relics off
        if (WakingConfig.spearFullChargeTicks() != 60 || WakingConfig.spearChargeMoveSpeed() != 0.5 || WakingConfig.spearDashRangeFull() != 40.0
                || WakingConfig.spearChainRangeFull() != 64.0 || WakingConfig.spearVolleysFull() != 4 || WakingConfig.spearVolleyRangeFull() != 60.0
                || WakingConfig.spearRiftRangeFull() != 150.0 || WakingConfig.spearComboSeconds() != 1.5 || WakingConfig.spearOverchargeTicks() != 20
                || WakingConfig.spearOverchargeCooldownScale() != 1.5 || WakingConfig.spearHeartCooldownCut() != 0.25 || WakingConfig.spearLifeSteal() != 0.10
                || WakingConfig.spearLifeStealCap() != 0.0 || WakingConfig.spearComboCharge() != 1.0) {
            throw new AssertionError("a round 3 setting with no config loaded is not its default");
        }
        if (WakingConfig.spearRelics()) throw new AssertionError("spearRelics answered true with no config loaded");
        // the cooldown rule on the unloaded defaults: Rift 8 s over + Heart = 180, a two-element Rift 200, a Chain miss 40, the combo 30 ticks
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        if (me.lovkar.wakingworld.titanspear.SpearCooldowns.total(rift, 0, true, true, false) != 180
                || me.lovkar.wakingworld.titanspear.SpearCooldowns.total(rift, 0b11, false, false, false) != 200
                || me.lovkar.wakingworld.titanspear.SpearCooldowns.total(rift, 0, false, false, false) != 160
                || me.lovkar.wakingworld.titanspear.SpearCooldowns.total(me.lovkar.wakingworld.titanspear.Ability.CHAIN, 0, false, false, true) != 40
                || me.lovkar.wakingworld.titanspear.SpearCooldowns.comboTicks(WakingConfig.spearComboSeconds()) != 30) {
            throw new AssertionError("SpearCooldowns.total on the defaults: over + Heart " + me.lovkar.wakingworld.titanspear.SpearCooldowns.total(rift, 0, true, true, false)
                    + ", dual " + me.lovkar.wakingworld.titanspear.SpearCooldowns.total(rift, 0b11, false, false, false));
        }
        // the client's two charge display keys, on
        for (String path : new String[]{"spear.spearChargeRing", "spear.spearChargeMarkers"}) {
            if (!client.contains(path)) throw new AssertionError("missing: " + path);
            if (!Boolean.TRUE.equals(emptyClient.get(path))) throw new AssertionError("an empty client config was corrected to " + path + " = " + emptyClient.get(path));
        }
        if (!WakingConfig.spearChargeRing() || !WakingConfig.spearChargeMarkers()) throw new AssertionError("a charge display setting with no config loaded is not on");
        // every key has its configuration line and its tooltip in en_us.json
        com.google.gson.JsonObject lang;
        try (java.io.Reader r = java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("resources/assets/wakingworld/lang/en_us.json"))) {
            lang = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new AssertionError("en_us.json: " + e);
        }
        List<String> names = new ArrayList<>();
        for (Object[] k : keys) names.add(((String) k[0]).substring("titan.".length()));
        names.add("spearChargeRing");
        names.add("spearChargeMarkers");
        for (String name : names) {
            for (String key : new String[]{"wakingworld.configuration." + name, "wakingworld.configuration." + name + ".tooltip"}) {
                if (!lang.has(key) || lang.get(key).getAsString().isBlank()) throw new AssertionError("en_us.json has no " + key);
            }
        }
        System.out.println("config: round 3 keys " + keys.length + " + 2 client, unloaded defaults, cooldown rule and lang OK");
    }

    private static List<String> walk(UnmodifiableConfig config) {
        List<String> out = new ArrayList<>();
        walk(config, "", out);
        return out;
    }

    private static void walk(UnmodifiableConfig config, String prefix, List<String> out) {
        for (Map.Entry<String, Object> e : config.valueMap().entrySet()) {
            String path = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue() instanceof UnmodifiableConfig sub) walk(sub, path, out);
            else out.add(path);
        }
    }
}
