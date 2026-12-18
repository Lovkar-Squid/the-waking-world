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
        System.out.println("config: titan spear round 2 keys " + spear2.length + " + 5 client OK");
        System.out.println("config: OK");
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
