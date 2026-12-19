package me.lovkar.wakingworld;

import me.lovkar.wakingworld.titanspear.SpearReady;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config. Giants tear up the ground - server owners get to say how much.
 */
public final class WakingConfig {
    private WakingConfig() {
    }

    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue TERRAIN_DAMAGE;
    private static final ModConfigSpec.BooleanValue TRAMPLE;
    private static final ModConfigSpec.DoubleValue CRATER_SCALE;
    private static final ModConfigSpec.IntValue MAX_FLYING_BLOCKS;
    private static final ModConfigSpec.IntValue COLLAPSE_BLOCKS;
    private static final ModConfigSpec.BooleanValue DEATH_MOUND;
    private static final ModConfigSpec.ConfigValue<String> GEMINI_API_KEY;
    private static final ModConfigSpec.ConfigValue<String> GEMINI_MODEL;
    private static final ModConfigSpec.BooleanValue GEMINI_LETTERS;
    private static final ModConfigSpec.ConfigValue<String> LETTER_LANGUAGE;
    private static final ModConfigSpec.BooleanValue VOICED_LETTERS;
    private static final ModConfigSpec.ConfigValue<String> VOICE_MODEL;
    private static final ModConfigSpec.BooleanValue DRAGON_EGG_INDESTRUCTIBLE;
    private static final ModConfigSpec.BooleanValue DRAGON_EGG_EVERY_DRAGON;
    private static final ModConfigSpec.BooleanValue SPEAR;
    private static final ModConfigSpec.IntValue SPEAR_MAX_COPIES;
    private static final ModConfigSpec.ConfigValue<String> SPEAR_LIMIT_ON;
    private static final ModConfigSpec.BooleanValue SPEAR_PASS_DOWN;
    private static final ModConfigSpec.DoubleValue SPEAR_MIN_SHARE;
    private static final ModConfigSpec.IntValue SPEAR_COOLDOWN;
    private static final ModConfigSpec.BooleanValue SPEAR_RIFT_HITS_PLAYERS;
    private static final ModConfigSpec.IntValue SPEAR_DASH_COOLDOWN;
    private static final ModConfigSpec.IntValue SPEAR_VOLLEY_COOLDOWN;
    private static final ModConfigSpec.IntValue SPEAR_CHAIN_COOLDOWN;
    private static final ModConfigSpec.IntValue SPEAR_FULL_CHARGE_TICKS;
    private static final ModConfigSpec.DoubleValue SPEAR_CHARGE_MOVE_SPEED;
    private static final ModConfigSpec.DoubleValue SPEAR_DASH_RANGE_FULL;
    private static final ModConfigSpec.DoubleValue SPEAR_CHAIN_RANGE_FULL;
    private static final ModConfigSpec.IntValue SPEAR_VOLLEYS_FULL;
    private static final ModConfigSpec.DoubleValue SPEAR_VOLLEY_RANGE_FULL;
    private static final ModConfigSpec.DoubleValue SPEAR_RIFT_RANGE_FULL;
    private static final ModConfigSpec.DoubleValue SPEAR_COMBO_SECONDS;
    private static final ModConfigSpec.DoubleValue SPEAR_COMBO_CHARGE;
    private static final ModConfigSpec.IntValue SPEAR_OVERCHARGE_TICKS;
    private static final ModConfigSpec.DoubleValue SPEAR_OVERCHARGE_COOLDOWN_SCALE;
    private static final ModConfigSpec.DoubleValue SPEAR_HEART_COOLDOWN_CUT;
    private static final ModConfigSpec.DoubleValue SPEAR_LIFE_STEAL;
    private static final ModConfigSpec.DoubleValue SPEAR_LIFE_STEAL_CAP;
    private static final ModConfigSpec.BooleanValue SPEAR_RELICS;
    private static final ModConfigSpec.IntValue SPEAR_SLAM_COOLDOWN;
    private static final ModConfigSpec.DoubleValue SPEAR_PVP_SCALE;
    private static final ModConfigSpec.IntValue SPEAR_RECALL_DISTANCE;
    private static final ModConfigSpec.IntValue SPEAR_PRICE_BASE;
    private static final ModConfigSpec.IntValue SPEAR_TRANSFER_COOLDOWN;
    private static final ModConfigSpec.BooleanValue SIGILS_ENABLED;
    private static final ModConfigSpec.DoubleValue SIGIL_RITE_MAX_MOVE;
    private static final ModConfigSpec.IntValue SIGIL_ALTAR_REACH;
    private static final ModConfigSpec.IntValue SIGIL_CALM_TICKS;
    private static final ModConfigSpec.DoubleValue SIGIL_PRICE_STEP;
    private static final ModConfigSpec.DoubleValue SPEAR_ELEMENT_POWER;
    private static final ModConfigSpec.DoubleValue SPEAR_ELEMENT_PVP_CONTROL_SCALE;
    private static final ModConfigSpec.DoubleValue SPEAR_ELEMENT_STRAIN_SCALE;
    private static final ModConfigSpec.IntValue SPEAR_DUAL_COOLDOWN_SECONDS;
    private static final ModConfigSpec.IntValue SPEAR_ELEMENT_HOLD_IMMUNITY_SECONDS;
    private static final ModConfigSpec.BooleanValue SPEAR_HITS_ALL_MOBS;
    private static final ModConfigSpec.BooleanValue SPEAR_SPARES_NAMED_MOBS;
    private static final ModConfigSpec.BooleanValue TITAN_NEEDS_SIGIL;
    private static final ModConfigSpec.BooleanValue TITAN_NEEDS_EGG;
    private static final ModConfigSpec.IntValue RITE_EMBERS;
    private static final ModConfigSpec.IntValue RITE_RUNES;
    private static final ModConfigSpec.DoubleValue RITE_GIFT_MULTIPLIER;
    private static final ModConfigSpec.IntValue LESSER_ALTAR_RUNES;
    private static final ModConfigSpec.DoubleValue RITE_COST_MULTIPLIER;
    private static final ModConfigSpec.BooleanValue METEOR_SHOWERS;
    private static final ModConfigSpec.DoubleValue METEOR_CHANCE;
    private static final ModConfigSpec.IntValue DAYS_BETWEEN_SHOWERS;
    private static final ModConfigSpec.IntValue METEORS_PER_SHOWER;
    private static final ModConfigSpec.IntValue SHOWER_LENGTH;
    private static final ModConfigSpec.IntValue METEOR_SAFE_RADIUS;
    private static final ModConfigSpec.IntValue SPAWN_SHELTER_RADIUS;
    private static final ModConfigSpec.BooleanValue PROTECT_COLONIES;
    private static final ModConfigSpec.IntValue COLONY_BUFFER;
    private static final ModConfigSpec.BooleanValue NATURAL_SPAWNS;
    private static final ModConfigSpec.BooleanValue SPAWN_THRALLS;
    private static final ModConfigSpec.BooleanValue SPAWN_WRAITHS;
    private static final ModConfigSpec.BooleanValue SPAWN_KEEPERS;
    private static final ModConfigSpec.IntValue SPAWN_COLONY_MARGIN;
    private static final ModConfigSpec.BooleanValue VOLCANOES;
    private static final ModConfigSpec.DoubleValue VOLCANO_CHANCE;
    private static final ModConfigSpec.IntValue DAYS_BETWEEN_VOLCANOES;
    private static final ModConfigSpec.IntValue VOLCANO_HEIGHT;
    private static final ModConfigSpec.IntValue VOLCANO_RADIUS;
    private static final ModConfigSpec.IntValue VOLCANO_MINUTES;
    private static final ModConfigSpec.ConfigValue<String> VOLCANO_SHAPE;
    private static final ModConfigSpec.BooleanValue BLOOD_MOONS;
    private static final ModConfigSpec.DoubleValue BLOOD_MOON_CHANCE;
    private static final ModConfigSpec.IntValue DAYS_BETWEEN_BLOOD_MOONS;
    private static final ModConfigSpec.IntValue BLOOD_MOON_WAVE;
    private static final ModConfigSpec.IntValue BLOOD_MOON_WAVE_SECONDS;
    private static final ModConfigSpec.BooleanValue TORNADOES;
    private static final ModConfigSpec.DoubleValue TORNADO_CHANCE;
    private static final ModConfigSpec.IntValue DAYS_BETWEEN_TORNADOES;
    private static final ModConfigSpec.IntValue TORNADO_SECONDS;
    private static final ModConfigSpec.BooleanValue EARTHQUAKES;
    private static final ModConfigSpec.DoubleValue EARTHQUAKE_CHANCE;
    private static final ModConfigSpec.IntValue DAYS_BETWEEN_EARTHQUAKES;
    private static final ModConfigSpec.IntValue EARTHQUAKE_SECONDS;
    private static final ModConfigSpec.IntValue EARTHQUAKE_SAFE_RADIUS;
    private static final ModConfigSpec.BooleanValue OMENS;
    private static final ModConfigSpec.IntValue OMEN_SECONDS;
    private static final ModConfigSpec.BooleanValue UNREST;
    private static final ModConfigSpec.IntValue UNREST_DAYS;
    private static final ModConfigSpec.DoubleValue UNREST_FACTOR;
    private static final ModConfigSpec.DoubleValue ANSWER_CHANCE;
    private static final ModConfigSpec.BooleanValue MOON_COLOSSI;
    private static final ModConfigSpec.IntValue VOLCANO_COOL_MINUTES;
    private static final ModConfigSpec.BooleanValue LAVA_BOMBS;
    private static final ModConfigSpec.BooleanValue BOMBS_COOL;
    private static final ModConfigSpec.IntValue BOMB_COOL_SECONDS;
    private static final ModConfigSpec.BooleanValue CATACLYSM_RESTORE;
    private static final ModConfigSpec.BooleanValue BLIGHT;
    private static final ModConfigSpec.BooleanValue GREETING;
    private static final ModConfigSpec.BooleanValue NAMED_LANDS;
    private static final ModConfigSpec.BooleanValue F_COLOSSI;
    private static final ModConfigSpec.BooleanValue F_TITAN;
    private static final ModConfigSpec.BooleanValue F_CATACLYSMS;
    private static final ModConfigSpec.BooleanValue F_KINGDOMS;
    private static final ModConfigSpec.BooleanValue F_RUINS;
    private static final ModConfigSpec.BooleanValue F_MAGE;
    private static final ModConfigSpec.IntValue LAND_SIZE;
    private static final ModConfigSpec.IntValue LAND_CELLS;
    private static final ModConfigSpec.IntValue LAND_MIN_CELLS;
    private static final ModConfigSpec.BooleanValue LAND_CHAT;
    private static final ModConfigSpec.BooleanValue GEMINI_LANDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("The parts of the mod. Switch one off and it is not there at all: nothing of it generates,",
                        "nothing of it runs, and the rest of the mod carries on without it. Take only the giants,",
                        "or only the cataclysms, or everything but the kingdoms.",
                        "In a new world a part switched off was never there at all. In a world that has already",
                        "been played, what it built is already standing and stays: nothing new of it is placed,",
                        "nothing of it begins again, and the buildings and people already in the world go on as they were.",
                        "Everything below this section is the finer grain: which of the five cataclysms, how big a crater.")
                .push("features");
        F_COLOSSI = b.comment("The giants: the six shrines that hold them, the Sleeper's Vaults the offerings lie in,",
                        "the rites that wake them, the fight, the hourglass that puts the ground back.",
                        "Off: no shrine and no vault generates, an altar stays quiet, and nothing rises.",
                        "The /wakingworld summon commands still work, so an operator can still show somebody.")
                .translation("wakingworld.configuration.features.colossi")
                .define("colossi", true);
        F_TITAN = b.comment("The seventh and last of them, in the End: the void reliquaries, the arena and the Titan itself.",
                        "Off with colossi on: the six sleepers are still in the world, the ending is not.",
                        "This does nothing with colossi off - there is no rite to finish.")
                .translation("wakingworld.configuration.features.titan")
                .define("titan", true);
        F_CATACLYSMS = b.comment("The five: the Falling Sky, the Rising Mountain, the Blood Moon, the Wandering Column,",
                        "the Turning Ground - with their omens, the unrest a giant leaves behind, and the blight.",
                        "Off: the weather is Minecraft's again. The /wakingworld commands still work.")
                .translation("wakingworld.configuration.features.cataclysms")
                .define("cataclysms", true);
        F_KINGDOMS = b.comment("The living towns: their kings, guards, townsfolk and traders, the permits and the treasury.",
                        "Off: no kingdom generates and none of its people are in the world.")
                .translation("wakingworld.configuration.features.kingdoms")
                .define("kingdoms", true);
        F_RUINS = b.comment("The dead world you walk through: the ruins, the empty hamlets, the ember forges and the",
                        "drowned cisterns, the Dead Letters in them, and the thralls, wraiths and keepers that wander.",
                        "Off: the country is empty of the old people. The vaults stay - they belong to the giants.")
                .translation("wakingworld.configuration.features.ruins")
                .define("ruins", true);
        F_MAGE = b.comment("The dark mage and his tower: the one man in the world who will tell you the price of a",
                        "cataclysm, and hand you the stone to ask for it on. Attack him and he is a boss instead.",
                        "Off: no tower generates, and nobody is selling.")
                .translation("wakingworld.configuration.features.mage")
                .define("mage", true);
        NAMED_LANDS = b.comment("The Named Lands: the world is divided into squares, and each one is named the first time somebody walks into it.",
                        "The name is shown once, as a title card, and then lives in /wakingworld lands and on the Wayfarer's Chart.",
                        "Off: the Chart is blank, and a land is just ground again.")
                .translation("wakingworld.configuration.features.namedLands")
                .define("namedLands", true);
        b.pop();
        b.push("colossi");
        TERRAIN_DAMAGE = b.comment("Stomps, slams, landings and thrown boulders tear craters into the ground and fling the blocks around.",
                "Off: only particles, the world stays as it was.").define("terrainDamage", true);
        TRAMPLE = b.comment("A walking colossus breaks through trees, plants, snow and loose ground instead of walking around them.")
                .define("trample", true);
        CRATER_SCALE = b.comment("Multiplier on crater sizes (0.25 = small dents, 1 = default, 2 = mountains fall).")
                .defineInRange("craterScale", 1.0, 0.0, 3.0);
        MAX_FLYING_BLOCKS = b.comment("Upper bound on falling-block entities one impact may spawn (performance).")
                .defineInRange("maxFlyingBlocks", 80, 0, 400);
        COLLAPSE_BLOCKS = b.comment("How many blocks of a dying colossus come down as real falling blocks (the rest is dust). Performance.")
                .defineInRange("collapseBlocks", 450, 0, 1500);
        DEATH_MOUND = b.comment("A dead colossus leaves a mound of its own blocks where it fell (its rubble lands on top of it).")
                .define("deathMound", true);
        b.pop();
        b.push("letters");
        GEMINI_LETTERS = b.comment("Let Gemini write the Dead Letters for your world (needs geminiApiKey). Off or without a key: the built-in letters.")
                .define("geminiLetters", true);
        GEMINI_API_KEY = b.comment("Your Google AI Studio API key (https://aistudio.google.com/apikey). Stays on the server; never shown to players.")
                .define("geminiApiKey", "");
        GEMINI_MODEL = b.comment("The Gemini model to write with. A retired model's error names its successor; the mod follows",
                        "that by itself, but set it here to keep it.",
                        "The default is a lite model on purpose. A free key's allowance is per model and per day, and on",
                        "the bigger models it is twenty requests - which one evening of walking into new lands spends",
                        "before you have read a single letter, after which everything quietly comes from the templates.",
                        "The lite models have a far larger free allowance, they answer faster, and naming a wood and",
                        "writing four lines from a dead man does not need a frontier model. Point this at a bigger one",
                        "if you have a paid key and want the prose.")
                .define("geminiModel", "gemini-flash-lite-latest");
        LETTER_LANGUAGE = b.comment("The language the AI writes the letters in (item names stay English).").define("letterLanguage", "English");
        VOICED_LETTERS = b.comment("Have Gemini read every Dead Letter aloud in its writer's voice (needs geminiApiKey; the voice is made once,",
                "when the letter is written, and kept with the world). A free key allows only a handful of voices a day; the rest stay silent.").define("voicedLetters", true);
        VOICE_MODEL = b.comment("The Gemini text-to-speech model for the letters' voices.").define("voiceModel", "gemini-2.5-flash-preview-tts");
        b.pop();
        b.push("rites");
        RITE_COST_MULTIPLIER = b.comment("Multiplies every count below (0.5 = half price, 2 = double); each offering still needs at least one.")
                .defineInRange("riteCostMultiplier", 1.0, 0.0, 10.0);
        RITE_EMBERS = b.comment("Sleeper's Embers a shrine's altar wants for its rite.").defineInRange("riteEmbers", 1, 1, 64);
        RITE_RUNES = b.comment("Runes of the shrine's own kind its altar wants.").defineInRange("riteRunes", 1, 1, 64);
        RITE_GIFT_MULTIPLIER = b.comment("Multiplies the land's gift (amethyst, rooted dirt, gold, blue ice, prismarine crystals, glow berries) - the defaults are 4 or 8.")
                .defineInRange("riteGiftMultiplier", 1.0, 0.0, 10.0);
        LESSER_ALTAR_RUNES = b.comment("Runes of its land each of the six lesser altars round the Titan's wants (0 = the lesser altars are not needed).")
                .defineInRange("lesserAltarRunes", 2, 0, 64);
        TITAN_NEEDS_SIGIL = b.comment("The Titan's altar wants the Void Sigil out of a reliquary besides the Key.").define("titanNeedsSigil", true);
        TITAN_NEEDS_EGG = b.comment("The Titan's altar wants the Dragon Egg besides the Key (it is given back when the Titan falls).").define("titanNeedsEgg", true);
        b.pop();
        b.push("titan");
        DRAGON_EGG_INDESTRUCTIBLE = b.comment("The Titan's rite needs the Dragon Egg, and the End has only the one. On: a dropped egg cannot burn, blow up or despawn,",
                "and one that falls into the void is set back on the island it fell from.").define("dragonEggIndestructible", true);
        DRAGON_EGG_EVERY_DRAGON = b.comment("On: every Ender Dragon that dies leaves an egg on the podium if none lies there, not only the first (vanilla) - so a lost egg can be replaced.")
                .define("dragonEggEveryDragon", true);
        SPEAR = b.comment("The Titan's Void Spear: each Titan that falls gives one to the player who did the most damage to it.",
                "Off: no Titan gives one; the copies already won keep working.").define("spear", true);
        SPEAR_MAX_COPIES = b.comment("How many spears may ever be won where the limit applies (see spearLimitOn). Each is numbered (I/5 ...),",
                "one per player, and a lost copy does not give its number back.").defineInRange("spearMaxCopies", 5, 1, 100);
        SPEAR_LIMIT_ON = b.comment("Where spearMaxCopies applies. dedicated: on a dedicated server; singleplayer and LAN worlds give one for",
                        "every Titan. always: everywhere, LAN too. never: nowhere.")
                // an ArrayList, not List.of: a config missing this key is corrected by asking the list about null
                .defineInList("spearLimitOn", "dedicated", new java.util.ArrayList<>(java.util.Arrays.asList("dedicated", "always", "never")));
        SPEAR_PASS_DOWN = b.comment("A top player who already carries a spear passes this one to the next player who did at least",
                "spearMinShare of the damage. Off: only the top player can win it, and a fight whose top player has one gives none.")
                .define("spearPassDown", true);
        SPEAR_MIN_SHARE = b.comment("The share of all the players' damage needed to win a passed-down spear (0.1 = a tenth).")
                .defineInRange("spearMinShare", 0.10, 0.0, 1.0);
        SPEAR_COOLDOWN = b.comment("Seconds before the spear can be thrown again after a throw.")
                .defineInRange("spearCooldown", 8, 2, 60);
        SPEAR_RIFT_HITS_PLAYERS = b.comment("The spear's abilities (the rift, the dash, the shards, the chain, the slam) hurt other players too",
                "(only with PvP on).").define("spearRiftHitsPlayers", false);
        SPEAR_DASH_COOLDOWN = b.comment("Seconds before the Void Dash can be used again.").defineInRange("spearDashCooldown", 6, 1, SpearReady.MAX_ABILITY_COOLDOWN_SECONDS);
        SPEAR_VOLLEY_COOLDOWN = b.comment("Seconds before the Shard Volley can be used again.").defineInRange("spearVolleyCooldown", 7, 1, SpearReady.MAX_ABILITY_COOLDOWN_SECONDS);
        SPEAR_CHAIN_COOLDOWN = b.comment("Seconds before the Void Chain can be used again (it is 2 seconds after a miss).")
                .defineInRange("spearChainCooldown", 8, 1, SpearReady.MAX_ABILITY_COOLDOWN_SECONDS);
        // round 3 (plan 3 section 3.14): the charge, the combos and the two relics
        SPEAR_FULL_CHARGE_TICKS = b.comment("Ticks the spear must be held for a full charge (60 = 3 seconds). Between an ability's minimum and this,",
                "the Dash, the Chain, the Volley and the Rift reach further the longer they are held; at full charge they reach the ...RangeFull keys.")
                .defineInRange("spearFullChargeTicks", 60, 20, 200);
        SPEAR_CHARGE_MOVE_SPEED = b.comment("How fast the holder walks while charging the spear, as a share of walking speed (vanilla's use slows to 0.2).")
                .defineInRange("spearChargeMoveSpeed", 0.5, 0.2, 1.0);
        SPEAR_DASH_RANGE_FULL = b.comment("Blocks the Void Dash carries at full charge.").defineInRange("spearDashRangeFull", 40.0, 8.0, 64.0);
        SPEAR_CHAIN_RANGE_FULL = b.comment("Blocks the Void Chain reaches at full charge.").defineInRange("spearChainRangeFull", 64.0, 20.0, 96.0);
        SPEAR_VOLLEYS_FULL = b.comment("Volleys the Shard Volley fires at full charge (one at its minimum charge).").defineInRange("spearVolleysFull", 4, 1, 6);
        SPEAR_VOLLEY_RANGE_FULL = b.comment("Blocks the Shard Volley's shards fly at full charge.").defineInRange("spearVolleyRangeFull", 60.0, 20.0, 96.0);
        SPEAR_RIFT_RANGE_FULL = b.comment("Blocks the thrown spear flies at full charge before the Rift bursts.").defineInRange("spearRiftRangeFull", 150.0, 25.0, 160.0);
        SPEAR_COMBO_SECONDS = b.comment("Seconds after an ability in which a different ability can follow at once: it skips the half-second lock and fires",
                "from 2 ticks of charge, at least at spearComboCharge (0 = no combos).")
                .defineInRange("spearComboSeconds", 1.5, 0.0, SpearReady.MAX_COMBO_TICKS / 20.0);
        SPEAR_COMBO_CHARGE = b.comment("The charge a combo follow-up fires with at least; 1 = full charge, 0 = round 3's rule (the hold decides).",
                "Never an overcharge: that still needs the hold past full charge.")
                .defineInRange("spearComboCharge", 1.0, 0.0, 1.0);
        SPEAR_OVERCHARGE_TICKS = b.comment("With the Void Sigil bound: ticks the spear must be held past full charge before a release overcharges.")
                .defineInRange("spearOverchargeTicks", 20, 10, 100);
        SPEAR_OVERCHARGE_COOLDOWN_SCALE = b.comment("The factor on the cooldown of an overcharged ability (1.5 = half as long again).")
                .defineInRange("spearOverchargeCooldownScale", 1.5, 1.0, 3.0);
        SPEAR_HEART_COOLDOWN_CUT = b.comment("With the Heart of the End bound: the share taken off every ability's cooldown (0.25 = a quarter).")
                .defineInRange("spearHeartCooldownCut", 0.25, 0.0, 0.5);
        SPEAR_LIFE_STEAL = b.comment("With the Heart of the End bound: the share of the spear's damage that heals its holder (0.1 = a tenth).")
                .defineInRange("spearLifeSteal", 0.10, 0.0, 0.5);
        SPEAR_LIFE_STEAL_CAP = b.comment("The most health life steal heals a holder in 2 seconds, in half-hearts (0 = no cap).")
                .defineInRange("spearLifeStealCap", 0.0, 0.0, 40.0);
        SPEAR_RELICS = b.comment("The spear's two relics, bound for good at a Sigil Altar: the Void Sigil (overcharge) and the Heart of the End",
                "(shorter cooldowns, life steal). Off: neither relic does anything; what is bound stays bound (it is the spear's, in the ledger).")
                .define("spearRelics", true);
        SPEAR_SLAM_COOLDOWN = b.comment("Seconds before the Sky Slam can be used again.").defineInRange("spearSlamCooldown", 12, 1, SpearReady.MAX_ABILITY_COOLDOWN_SECONDS);
        SPEAR_PVP_SCALE = b.comment("The factor on every spear ability's damage against another player (0.7 = 30 percent less).")
                .defineInRange("spearPvpScale", 0.7, 0.0, 2.0);
        SPEAR_RECALL_DISTANCE = b.comment("A spear lying forgotten comes back to its holder once he is this many blocks away (0 = never).")
                .defineInRange("spearRecallDistance", 32, 0, 256);
        SPEAR_PRICE_BASE = b.comment("The Ink the game suggests as the base price when a spear is handed over (the giver may set any price).")
                .defineInRange("spearPriceBase", 800, 0, 100000);
        SPEAR_TRANSFER_COOLDOWN = b.comment("Seconds a copy cannot be handed over again after a hand-over.")
                .defineInRange("spearTransferCooldown", 600, 0, 86400);
        SIGILS_ENABLED = b.comment("The spear's sigils (sigil plan 6): socketing the six colossus sigils into it at a Sigil Altar and the elements they give.",
                "Off: nothing new is socketed or assigned and no element applies; what is socketed stays (it is the spear's, in the ledger).")
                .define("sigilsEnabled", true);
        SIGIL_RITE_MAX_MOVE = b.comment("Blocks the holder may move from where he stood when the binding ritual began before it breaks.")
                .defineInRange("sigilRiteMaxMove", 1.5, 0.5, 4.0);
        SIGIL_ALTAR_REACH = b.comment("Blocks from the Sigil Altar a holder may stand before his session there ends (opening one needs at most 5).")
                .defineInRange("sigilAltarReach", 6, 3, 16);
        SIGIL_CALM_TICKS = b.comment("Ticks after the holder was hurt or used an ability before an element may be moved or bound.")
                .defineInRange("sigilCalmTicks", 100, 0, 600);
        SIGIL_PRICE_STEP = b.comment("Each socketed sigil raises the hand-over price the game suggests by this share (0.20 = 20 percent).")
                .defineInRange("sigilPriceStep", 0.20, 0.0, 1.0);
        SPEAR_ELEMENT_POWER = b.comment("The factor on every element's damage, healing and statuses (0 = the elements are cosmetic).")
                .defineInRange("spearElementPower", 1.0, 0.0, 3.0);
        SPEAR_ELEMENT_PVP_CONTROL_SCALE = b.comment("The factor on how long Earth's root holds another player (half by default; at most one second).")
                .defineInRange("spearElementPvpControlScale", 0.5, 0.0, 1.0);
        SPEAR_ELEMENT_STRAIN_SCALE = b.comment("The factor on the Strain an element adds against bosses, colossi and the Titan.")
                .defineInRange("spearElementStrainScale", 1.0, 0.0, 2.0);
        SPEAR_DUAL_COOLDOWN_SECONDS = b.comment("Seconds added to an ability's cooldown when it carries two elements.")
                .defineInRange("spearDualCooldownSeconds", 2, 0, SpearReady.MAX_DUAL_SURCHARGE_SECONDS);
        SPEAR_ELEMENT_HOLD_IMMUNITY_SECONDS = b.comment("Seconds a target ignores the next root or freeze after one ends.")
                .defineInRange("spearElementHoldImmunitySeconds", 4, 0, 20);
        SPEAR_HITS_ALL_MOBS = b.comment("The spear's abilities hit every mob - animals, neutral mobs and golems too - except the holder's own and tamed pets,",
                "villagers and traders, MineColonies citizens and visitors, the kingdom's people, players without PvP, armour stands and the",
                "wakingworld:spear_safe tag. Off: only hostile mobs and mobs that target the holder, as before round 3.")
                .define("spearHitsAllMobs", true);
        SPEAR_SPARES_NAMED_MOBS = b.comment("On: a mob that is not hostile and has a custom name or is on a lead is left alone by the spear's abilities",
                "(a named pet that is not tamed, a leashed cow). Off: it is hit like any other mob.")
                .define("spearSparesNamedMobs", false);
        b.pop();
        b.push("cataclysms");
        METEOR_SHOWERS = b.comment("The Falling Sky: on a rare night the stars come down around whoever is out in the open.",
                "Off: no meteor showers at all (the /wakingworld meteor commands still work).").define("meteorShowers", true);
        METEOR_CHANCE = b.comment("The chance, rolled once at dusk on any night that is allowed one, that a shower starts (0.1 = one night in ten).")
                .defineInRange("meteorChance", 0.10, 0.0, 1.0);
        DAYS_BETWEEN_SHOWERS = b.comment("Days that must pass after a shower before another may start.")
                .defineInRange("daysBetweenShowers", 8, 0, 1000);
        METEORS_PER_SHOWER = b.comment("How many stars fall in one shower (they come 5-13 seconds apart).")
                .defineInRange("meteorsPerShower", 14, 1, 200);
        SHOWER_LENGTH = b.comment("How long a shower may last, in seconds, however many stars are left.")
                .defineInRange("showerLengthSeconds", 180, 20, 3600);
        METEOR_SAFE_RADIUS = b.comment("No star falls this close to the world spawn or to any player's bed (0 = nowhere is safe).")
                .defineInRange("meteorSafeRadius", 64, 0, 512);
        SPAWN_SHELTER_RADIUS = b.comment("Round the world spawn, in blocks: within it no world event happens at all - no cataclysm is centred so that",
                "it reaches in, tornadoes turn away at its edge, volcano bombs and their lava fall outside, lava does not flow in,",
                "quakes open no ground, the Blood Moon and the colossi hunt nobody, kingdoms do not build (0 = off).",
                "Separate from meteorSafeRadius and earthquakeSafeRadius, which also keep beds safe.",
                "The zone of Lovkar Hub, when that mod is installed, is sheltered by itself.")
                .defineInRange("spawnShelterRadius", 64, 0, 512);
        VOLCANOES = b.comment("The Rising Mountain: a volcano that builds itself in front of you over a few minutes and leaves a real mountain.",
                "Off: no volcanoes (the /wakingworld volcano command still works).").define("volcanoes", true);
        VOLCANO_CHANCE = b.comment("The chance, rolled once in the morning on any day that is allowed one, that a volcano opens.")
                .defineInRange("volcanoChance", 0.06, 0.0, 1.0);
        DAYS_BETWEEN_VOLCANOES = b.comment("Days that must pass after a volcano before another may open.")
                .defineInRange("daysBetweenVolcanoes", 14, 0, 1000);
        VOLCANO_HEIGHT = b.comment("How many courses tall the cone grows - roughly its height in blocks above the ground it stands on.",
                "A shield volcano grows half as tall.")
                .defineInRange("volcanoHeight", 28, 6, 120);
        VOLCANO_RADIUS = b.comment("The radius of the foot of the cone, in blocks. The cone tapers as it climbs.",
                "A shield's foot is not set here: it follows from its height and its gentle slope.")
                .defineInRange("volcanoRadius", 16, 6, 48);
        VOLCANO_SHAPE = b.comment("What a volcano grows into. cone: the Rising Mountain, steep and tall.",
                "shield: a low, broad 'Hawaiian' volcano - half the cone's height, flanks you can walk up (about one block",
                "up for every four out), a wide caldera with a lava lake on top and two or three flows down its sides,",
                "all of which set into black rock you can build on. mixed: about one in three is a shield, decided when it opens.")
                // Arrays.asList, not List.of: a config written before this key existed is corrected by
                // asking the list whether it contains the missing value, null, and List.of answers that
                // by throwing - the server crashed on start with every world from beta.7
                .defineInList("volcanoShape", "mixed", java.util.Arrays.asList("cone", "shield", "mixed"));
        VOLCANO_MINUTES = b.comment("How long the mountain takes to rise, in minutes. Longer is calmer on the server and better to watch.")
                .defineInRange("volcanoMinutes", 1, 1, 60);
        LAVA_BOMBS = b.comment("A volcano throws molten rock as well as cold: one bomb in three arcs out of the throat",
                "and leaves lava where it lands, which then does what lava does. Off: it throws only stone,",
                "so a volcano in a forest does not set the forest alight.")
                .define("volcanoLavaBombs", true);
        BOMBS_COOL = b.comment("The lava a molten bomb leaves sets into rock after a while instead of burning for good,",
                "so a volcano does not leave the country round it alight and a town can stand within sight of one.",
                "Off: the old way, the bombs' lava stays. The crater pool glows for good either way.")
                .define("volcanoBombsCool", true);
        BOMB_COOL_SECONDS = b.comment("How long a bomb's lava stays molten before it sets, in seconds.")
                .defineInRange("volcanoBombCoolSeconds", 90, 10, 3600);
        CATACLYSM_RESTORE = b.comment("Write down what each cataclysm changes, so an Hourglass of Restoration can put the country",
                "back the way it was - the same item and the same gesture that undoes a colossus fight.",
                "Off: what a cataclysm does to your world is permanent, and the world saves a little smaller.")
                .define("cataclysmRestore", true);
        BLOOD_MOONS = b.comment("The Blood Moon: a night that keeps sending monsters at you until the sun comes up.",
                "Off: no blood moons (the /wakingworld bloodmoon command still works).").define("bloodMoons", true);
        BLOOD_MOON_CHANCE = b.comment("The chance, rolled once at nightfall on any night that is allowed one, that the moon turns.")
                .defineInRange("bloodMoonChance", 0.08, 0.0, 1.0);
        DAYS_BETWEEN_BLOOD_MOONS = b.comment("Days that must pass after a blood moon before another may rise.")
                .defineInRange("daysBetweenBloodMoons", 10, 0, 1000);
        BLOOD_MOON_WAVE = b.comment("How many monsters a wave may place around one player (it starts smaller and works up).")
                .defineInRange("bloodMoonWaveSize", 6, 1, 40);
        BLOOD_MOON_WAVE_SECONDS = b.comment("Seconds between waves.")
                .defineInRange("bloodMoonWaveSeconds", 12, 3, 300);
        TORNADOES = b.comment("The Wandering Column: a tornado that walks across the country, lifting what is loose.",
                "It never takes a block that is under a roof, in a lit room, or holds anything.",
                "Off: no tornadoes (the /wakingworld tornado command still works).").define("tornadoes", true);
        TORNADO_CHANCE = b.comment("The chance, rolled once in the afternoon on any day that is allowed one, that a tornado forms.")
                .defineInRange("tornadoChance", 0.07, 0.0, 1.0);
        DAYS_BETWEEN_TORNADOES = b.comment("Days that must pass after a tornado before another may form.")
                .defineInRange("daysBetweenTornadoes", 9, 0, 1000);
        TORNADO_SECONDS = b.comment("How long a tornado lives, in seconds.")
                .defineInRange("tornadoSeconds", 90, 10, 1200);
        EARTHQUAKES = b.comment("The Turning Ground: half a minute of shaking, and a fault opened across the country.",
                "Off: no earthquakes (the /wakingworld earthquake command still works).").define("earthquakes", true);
        EARTHQUAKE_CHANCE = b.comment("The chance, rolled once a day on any day that is allowed one, that the ground turns.")
                .defineInRange("earthquakeChance", 0.07, 0.0, 1.0);
        DAYS_BETWEEN_EARTHQUAKES = b.comment("Days that must pass after an earthquake before another may come.")
                .defineInRange("daysBetweenEarthquakes", 11, 0, 1000);
        EARTHQUAKE_SECONDS = b.comment("How long the shaking lasts, in seconds.")
                .defineInRange("earthquakeSeconds", 26, 5, 300);
        EARTHQUAKE_SAFE_RADIUS = b.comment("Earthquakes leave the ground alone within this many blocks of the world spawn and of every",
                "online player's bed or respawn point: no fault opens there, nothing is thrown up and nobody is shoved,",
                "and no quake is centred there. The shaking is still felt. A colony's land is spared as well (see compat).",
                "0 = off.")
                .defineInRange("earthquakeSafeRadius", 48, 0, 512);
        OMENS = b.comment("Warn the world before a cataclysm: a low note out of the ground, the light going wrong,",
                "the animals leaving, and a line in the chat. Off: they simply begin.").define("omens", true);
        OMEN_SECONDS = b.comment("How long the warning runs before the cataclysm itself, in seconds.")
                .defineInRange("omenSeconds", 40, 5, 600);
        UNREST = b.comment("The ground does not settle where a giant rose. Waking one, and killing one, leave the land",
                "around it unquiet for a while: cataclysms are likelier there, and they aim at it.",
                "Off: the two halves of the mod ignore each other, as they did in 0.1.").define("unrest", true);
        UNREST_DAYS = b.comment("How many days the land stays unquiet after a giant rose or fell there.")
                .defineInRange("unrestDays", 12, 1, 400);
        UNREST_FACTOR = b.comment("How much likelier a cataclysm is over the most unquiet ground (1 = no difference,",
                "2 = up to three times as likely where a giant has just died).")
                .defineInRange("unrestFactor", 2.0, 0.0, 20.0);
        ANSWER_CHANCE = b.comment("The chance that a cataclysm breaking over a sleeping giant's shrine wakes it by itself,",
                "with no rite and nobody's leave. 0 = a shrine is only ever opened by a player.")
                .defineInRange("answerChance", 0.25, 0.0, 1.0);
        MOON_COLOSSI = b.comment("A giant already awake under a blood moon is stronger and faster while it lasts.")
                .define("bloodMoonColossi", true);
        VOLCANO_COOL_MINUTES = b.comment("How long the flow takes to set into rock after the mountain is finished.",
                "It crusts over from the bottom up; the crater pool is left glowing for good.")
                .defineInRange("volcanoCoolMinutes", 8, 1, 240);
        BLIGHT = b.comment("A cataclysm flattens what is growing where it passes: crops, flowers, saplings, and",
                "the farmland under them in patches. It never breaks a block a player laid.",
                "Off: fields are the one thing in the world a cataclysm walks straight over.").define("blight", true);
        b.pop();
        b.push("story");
        GREETING = b.comment("Say once, the first time somebody joins, what this mod is and where to read the rest.",
                "Off: they find out on their own, which for the first few days looks like nothing happening.")
                .define("greeting", true);
        b.pop();
        b.push("lands");
        LAND_SIZE = b.comment("The grain of the map, in blocks: the size of one square a land is built out of.",
                "This is NOT how big a land is - see landCells. Smaller squares make a land's border follow",
                "the coast and the treeline more closely, and cost a little more to work out.")
                .defineInRange("landSize", 160, 32, 4096);
        LAND_CELLS = b.comment("How many squares a land may grow to. A land is grown from the square you walk into,",
                "outwards over country of the same kind, so its border is the shape of the country and not a",
                "rectangle. Larger means bigger countries and rarer title cards: 1 puts back the old behaviour",
                "of one square, one name.")
                .defineInRange("landCells", 24, 1, 64);
        LAND_MIN_CELLS = b.comment("The fewest squares a land is allowed to be. Country of the same kind is what a land grows",
                        "over, and at this square size the kind often changes from one square to the next - a river",
                        "through a wood, a ridge across a plain - which left the map covered in one-square lands whose",
                        "names had to be abbreviated to fit. A land short of this many squares keeps taking the nearest",
                        "unclaimed ones whatever kind they are, so no land is a lonely rectangle. 1 switches it off.")
                .defineInRange("landMinCells", 6, 1, 64);
        LAND_CHAT = b.comment("Write the land's name and lore into the chat as well as showing the card.",
                "Off (the default): only the card. The card says the same thing at the same moment, so the line",
                "under it was two of everything, and it pushed the chat up the screen every time you crossed a",
                "border. What you have walked is kept either way - on the Wayfarer's Chart and in /wakingworld lands.")
                .define("landChat", false);
        GEMINI_LANDS = b.comment("Let Gemini name the lands from what is actually on the ground there (needs geminiApiKey).",
                "Off or without a key: the built-in names, which are chosen by the terrain the same way.").define("geminiLands", true);
        b.pop();
        b.push("spawns");
        NATURAL_SPAWNS = b.comment("The mod's own creatures - Stone Thralls, Ember Wraiths, Drowned Keepers - turning up on their own,",
                        "at night, the way vanilla monsters do. Off: they are only ever found where the world put them -",
                        "spawners in the dungeons, eggs and commands still work, and everything already alive stays alive",
                        "(/kill @e[type=wakingworld:drowned_keeper] clears the ones that are).",
                        "Off is the switch to reach for if they keep turning up somewhere you would rather they did not.")
                .define("naturalSpawns", true);
        SPAWN_THRALLS = b.comment("Stone Thralls, by night, inside a ruin or an empty hamlet. Needs naturalSpawns on.")
                .define("spawnStoneThralls", true);
        SPAWN_WRAITHS = b.comment("Ember Wraiths, by night, under the open sky of the deserts and badlands. Needs naturalSpawns on.")
                .define("spawnEmberWraiths", true);
        SPAWN_KEEPERS = b.comment("Drowned Keepers, by night, in the water of swamps and rivers. Needs naturalSpawns on.",
                        "They are the one that finds its way into a colony's pond, so this is the switch to turn off there.")
                .define("spawnDrownedKeepers", true);
        SPAWN_COLONY_MARGIN = b.comment("Extra blocks round a colony (on top of colonyBuffer below) where none of the three ever spawns on",
                        "its own. A pond inside a colony can sit in a chunk the colony has not claimed, which is how a Keeper",
                        "ends up in the middle of a town; this keeps them that much further out. Round a colony it needs",
                        "MineColonies and protectColonies on; round the spawn shelter and the Lovkar Hub zone it always counts.")
                .defineInRange("spawnColonyMargin", 64, 0, 512);
        b.pop();
        b.push("compat");
        PROTECT_COLONIES = b.comment("MineColonies: leave every colony's land alone. A colony's claimed chunks (and the buffer below) never take",
                        "a falling star, a volcano, a tornado, a quake or a blood-moon spawn; a kingdom sites no work, house, road or",
                        "wall there and its engines will not fire on it; a colossus breaks nothing there and its rubble does not land",
                        "there. Nothing happens without MineColonies installed.")
                .define("protectColonies", true);
        COLONY_BUFFER = b.comment("Blocks of open country kept round every claimed chunk as well (0 = only the claimed chunks themselves).")
                .defineInRange("colonyBuffer", 32, 0, 256);
        b.pop();
        SPEC = b.build();
    }

    // ---- client ----------------------------------------------------------------------------

    public static final ModConfigSpec CLIENT_SPEC;
    private static final ModConfigSpec.DoubleValue CAMERA_SHAKE;
    private static final ModConfigSpec.BooleanValue BOSS_MUSIC;
    private static final ModConfigSpec.BooleanValue READ_LETTERS;
    private static final ModConfigSpec.BooleanValue SHOW_AURAS;
    private static final ModConfigSpec.BooleanValue LAND_WAYPOINTS;
    private static final ModConfigSpec.BooleanValue SPEAR_SCREEN_EFFECTS;
    private static final ModConfigSpec.BooleanValue SPEAR_SCREEN_DISTORTION;
    private static final ModConfigSpec.BooleanValue SPEAR_SNEAK_SCROLL;
    private static final ModConfigSpec.BooleanValue SPEAR_SMOOTH_GLOW;
    private static final ModConfigSpec.BooleanValue SPEAR_CUSTOM_POSES;
    private static final ModConfigSpec.BooleanValue SIGIL_SCREEN_MOTES;
    private static final ModConfigSpec.BooleanValue SPEAR_ELEMENT_GLYPHS;
    private static final ModConfigSpec.BooleanValue SPEAR_ELEMENT_HALOS;
    private static final ModConfigSpec.BooleanValue SIGIL_RITE_CAMERA;
    private static final ModConfigSpec.BooleanValue SPEAR_CHARGE_RING;
    private static final ModConfigSpec.BooleanValue SPEAR_CHARGE_MARKERS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("colossi");
        CAMERA_SHAKE = b.comment("How much the camera shakes when a colossus stomps, lands or walks nearby (0 = off, 1 = default, 2 = double).")
                .defineInRange("cameraShake", 1.0, 0.0, 2.0);
        BOSS_MUSIC = b.comment("Play the colossus battle themes (awakening, one theme per kind, victory). Uses the Music volume slider.")
                .define("bossMusic", true);
        b.pop();
        b.push("letters");
        READ_LETTERS = b.comment("Start reading a Dead Letter aloud the moment it is opened, when the server has made a voice",
                "for it. Off (the default): it waits, and the speaker beside the seal starts it - a letter that",
                "begins talking at you before you have read a word of it is startling rather than atmospheric.",
                "Uses the Voice/Speech volume slider either way.")
                .define("readLettersAloud", false);
        b.pop();
        b.push("lands");
        LAND_WAYPOINTS = b.comment("Drop a waypoint on your map when you walk into a named land (JourneyMap and Xaero's, if you have one).",
                "Nothing happens without a map mod, and this changes nothing on the server.")
                .define("landWaypoints", true);
        b.pop();
        b.push("supporters");
        SHOW_AURAS = b.comment("Draw the supporters' auras (yours and other players'). Off hides them on this client only; it changes nothing about who has one.")
                .define("showAuras", true);
        b.pop();
        b.push("spear");
        SPEAR_SCREEN_EFFECTS = b.comment("The Titan's Void Spear's screen effects: the white flash, the void vignette and the speed lines.")
                .define("spearScreenEffects", true);
        SPEAR_SCREEN_DISTORTION = b.comment("The ripple that runs through the picture where a rift bursts. Off if it makes you unwell or a shader pack fights it.")
                .define("spearScreenDistortion", true);
        SPEAR_SNEAK_SCROLL = b.comment("Sneak and scroll the mouse wheel to change the spear's ability.").define("spearSneakScroll", true);
        SPEAR_SMOOTH_GLOW = b.comment("Draw the spear's flashes and soft glows smooth instead of in pixel steps like the rest of the mod's art.")
                .define("spearSmoothGlow", false);
        SPEAR_CUSTOM_POSES = b.comment("The Titan's Void Spear's own hand and arm animations (first person: idle, equip, both swings, charge, throw,",
                "catch and every ability; third person: the arms and the body). Off puts the round-1 look back: the plain pull-back",
                "in the hand and vanilla's raised arm. Turn it off if another animation mod fights it.")
                .define("spearCustomPoses", true);
        SIGIL_SCREEN_MOTES = b.comment("Motes in the bound elements' colours drifting over the Sigil Altar's screen.")
                .define("sigilScreenMotes", true);
        SPEAR_ELEMENT_GLYPHS = b.comment("Show the elements of the spear's powers as little glyphs: over a target a power's status landed on, on the wheel, in the hotbar and in the hand-over screen.")
                .define("spearElementGlyphs", true);
        SPEAR_ELEMENT_HALOS = b.comment("The extra glows and rings in the elements' colours that flash at a cast's place (at the Rift's burst, the Slam's impact, the Dash's path, the Volley's tip and the Chain's hook),",
                "with Sand's dust cloud and Ice's ring of shards.",
                "Off keeps only the element's rim round the violet effect, the ground decals, the motes and the marks over targets.")
                .define("spearElementHalos", true);
        SIGIL_RITE_CAMERA = b.comment("During the binding ritual at a Sigil Altar, let the camera slowly orbit the altar at 4 blocks instead of staying in your own view",
                "(own view, a slight zoom and a faint rumble). spearScreenEffects also switches the zoom and the rumble off.")
                .define("sigilRiteCamera", false);
        SPEAR_CHARGE_RING = b.comment("The ring round the crosshair that fills while you charge the Titan's Void Spear.")
                .define("spearChargeRing", true);
        SPEAR_CHARGE_MARKERS = b.comment("While you charge the spear: the markers that show where the dash will end, what the chain will hook",
                "and where the rift throw will land or open (the volley and the slam have none).")
                .define("spearChargeMarkers", true);
        b.pop();
        CLIENT_SPEC = b.build();
    }

    // ---- the parts of the mod ---------------------------------------------------------------
    // A part switched off is not there: its structures never find a spot, its ticks return at once,
    // and everything under it answers as though it had been switched off one by one.

    /** The giants: shrines, vaults, rites, the fight, the hourglass. */
    public static boolean colossi() {
        return loaded() && F_COLOSSI.get();
    }

    /** The Titan in the End: reliquaries, arena, the last rite. Needs {@link #colossi()}. */
    public static boolean titan() {
        return colossi() && F_TITAN.get();
    }

    /** The five, their omens, the unrest and the blight. */
    public static boolean cataclysms() {
        return loaded() && F_CATACLYSMS.get();
    }

    /** The living towns and their people. */
    public static boolean kingdoms() {
        return loaded() && F_KINGDOMS.get();
    }

    /** The ruins, the hamlets, the two dungeons, the Dead Letters and the wanderers. */
    public static boolean ruins() {
        return loaded() && F_RUINS.get();
    }

    /** The mage in his tower, and the stone he sells. */
    public static boolean mage() {
        return loaded() && F_MAGE.get();
    }

    public static boolean namedLands() {
        return loaded() && NAMED_LANDS.get();
    }

    public static int landSize() {
        return loaded() ? LAND_SIZE.get() : 160;
    }

    /** Whether a land's name is written into the chat as well as shown on its card. */
    public static boolean landChat() {
        return loaded() && LAND_CHAT.get();
    }

    /** How many squares a land may spread over. */
    public static int landCells() {
        return loaded() ? LAND_CELLS.get() : 24;
    }

    /** The fewest squares a land may be - below this it takes neighbours of any kind. */
    public static int landMinCells() {
        return loaded() ? LAND_MIN_CELLS.get() : 6;
    }

    public static boolean geminiLands() {
        return loaded() && GEMINI_LANDS.get();
    }

    public static boolean tornadoes() {
        return cataclysms() && TORNADOES.get();
    }

    public static double tornadoChance() {
        return loaded() ? TORNADO_CHANCE.get() : 0.07;
    }

    public static int daysBetweenTornadoes() {
        return loaded() ? DAYS_BETWEEN_TORNADOES.get() : 9;
    }

    public static int tornadoSeconds() {
        return loaded() ? TORNADO_SECONDS.get() : 90;
    }

    public static boolean earthquakes() {
        return cataclysms() && EARTHQUAKES.get();
    }

    public static double earthquakeChance() {
        return loaded() ? EARTHQUAKE_CHANCE.get() : 0.07;
    }

    public static int daysBetweenEarthquakes() {
        return loaded() ? DAYS_BETWEEN_EARTHQUAKES.get() : 11;
    }

    public static boolean omens() {
        return cataclysms() && OMENS.get();
    }

    public static int omenSeconds() {
        return loaded() ? OMEN_SECONDS.get() : 40;
    }

    public static int earthquakeSeconds() {
        return loaded() ? EARTHQUAKE_SECONDS.get() : 26;
    }

    /** How far round the world spawn and every online player's bed a quake leaves the ground alone; 0 = nowhere. */
    public static int earthquakeSafeRadius() {
        return loaded() ? EARTHQUAKE_SAFE_RADIUS.get() : 48;
    }

    public static boolean unrest() {
        return cataclysms() && colossi() && UNREST.get();
    }

    public static int unrestDays() {
        return loaded() ? UNREST_DAYS.get() : 12;
    }

    public static double unrestFactor() {
        return loaded() ? UNREST_FACTOR.get() : 2.0;
    }

    public static double answerChance() {
        return cataclysms() && colossi() ? ANSWER_CHANCE.get() : 0.0;
    }

    public static boolean bloodMoonColossi() {
        return cataclysms() && colossi() && MOON_COLOSSI.get();
    }

    /** Whether the five write down what they change, so the hourglass can undo them. */
    public static boolean cataclysmRestore() {
        return loaded() && CATACLYSM_RESTORE.get();
    }

    /** Whether a volcano's bombs may be molten. */
    public static boolean lavaBombs() {
        return volcanoes() && LAVA_BOMBS.get();
    }

    /** Whether the lava a molten bomb leaves sets into rock after {@link #bombCoolSeconds()}. */
    public static boolean bombsCool() {
        return loaded() && BOMBS_COOL.get();
    }

    public static int bombCoolSeconds() {
        return loaded() ? BOMB_COOL_SECONDS.get() : 90;
    }

    public static int volcanoCoolMinutes() {
        return loaded() ? VOLCANO_COOL_MINUTES.get() : 8;
    }

    public static boolean blight() {
        return cataclysms() && BLIGHT.get();
    }

    public static boolean greeting() {
        return loaded() && GREETING.get();
    }

    public static boolean bloodMoons() {
        return cataclysms() && BLOOD_MOONS.get();
    }

    public static double bloodMoonChance() {
        return loaded() ? BLOOD_MOON_CHANCE.get() : 0.08;
    }

    public static int daysBetweenBloodMoons() {
        return loaded() ? DAYS_BETWEEN_BLOOD_MOONS.get() : 10;
    }

    public static int bloodMoonWaveSize() {
        return loaded() ? BLOOD_MOON_WAVE.get() : 6;
    }

    public static int bloodMoonWaveSeconds() {
        return loaded() ? BLOOD_MOON_WAVE_SECONDS.get() : 12;
    }

    public static boolean volcanoes() {
        return cataclysms() && VOLCANOES.get();
    }

    public static double volcanoChance() {
        return loaded() ? VOLCANO_CHANCE.get() : 0.06;
    }

    public static int daysBetweenVolcanoes() {
        return loaded() ? DAYS_BETWEEN_VOLCANOES.get() : 14;
    }

    public static int volcanoHeight() {
        return loaded() ? VOLCANO_HEIGHT.get() : 28;
    }

    public static int volcanoRadius() {
        return loaded() ? VOLCANO_RADIUS.get() : 16;
    }

    public static int volcanoMinutes() {
        return loaded() ? VOLCANO_MINUTES.get() : 4;
    }

    /** cone, shield or mixed: what a new volcano grows into (see Volcano.shapeFor). */
    public static String volcanoShape() {
        return loaded() ? VOLCANO_SHAPE.get() : "mixed";
    }

    public static boolean meteorShowers() {
        return cataclysms() && METEOR_SHOWERS.get();
    }

    public static double meteorChance() {
        return loaded() ? METEOR_CHANCE.get() : 0.10;
    }

    public static int daysBetweenShowers() {
        return loaded() ? DAYS_BETWEEN_SHOWERS.get() : 8;
    }

    public static int meteorsPerShower() {
        return loaded() ? METEORS_PER_SHOWER.get() : 14;
    }

    public static int showerLength() {
        return loaded() ? SHOWER_LENGTH.get() : 180;
    }

    public static int meteorSafeRadius() {
        return loaded() ? METEOR_SAFE_RADIUS.get() : 64;
    }

    /** Round the world spawn nothing of the mod happens (0 = off). See {@link me.lovkar.wakingworld.compat.Sanctuary}. */
    public static int spawnShelterRadius() {
        return loaded() ? SPAWN_SHELTER_RADIUS.get() : 64;
    }

    /** The mod's own creatures turning up on their own at all. */
    public static boolean naturalSpawns() {
        return loaded() && NATURAL_SPAWNS.get();
    }

    /** Stone Thralls on their own (with {@link #naturalSpawns()} and {@link #ruins()}). */
    public static boolean spawnThralls() {
        return loaded() && SPAWN_THRALLS.get();
    }

    /** Ember Wraiths on their own. */
    public static boolean spawnWraiths() {
        return loaded() && SPAWN_WRAITHS.get();
    }

    /** Drowned Keepers on their own. */
    public static boolean spawnKeepers() {
        return loaded() && SPAWN_KEEPERS.get();
    }

    /** Blocks round a colony, on top of the colony buffer, where none of them spawns naturally. */
    public static int spawnColonyMargin() {
        return loaded() ? SPAWN_COLONY_MARGIN.get() : 64;
    }

    public static boolean protectColonies() {
        return loaded() ? PROTECT_COLONIES.get() : true;
    }

    public static int colonyBuffer() {
        return loaded() ? COLONY_BUFFER.get() : 32;
    }

    public static double cameraShake() {
        return CLIENT_SPEC.isLoaded() ? CAMERA_SHAKE.get() : 1.0;
    }

    public static boolean bossMusic() {
        return CLIENT_SPEC.isLoaded() ? BOSS_MUSIC.get() : true;
    }

    public static boolean readLettersAloud() {
        return CLIENT_SPEC.isLoaded() && READ_LETTERS.get();
    }

    public static boolean showAuras() {
        return CLIENT_SPEC.isLoaded() ? SHOW_AURAS.get() : true;
    }

    public static boolean landWaypoints() {
        return CLIENT_SPEC.isLoaded() ? LAND_WAYPOINTS.get() : true;
    }

    /** Client: the spear's flash, vignette and speed lines. */
    public static boolean spearScreenEffects() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_SCREEN_EFFECTS.get() : true;
    }

    /** Client: the ripple through the picture at a rift's burst. */
    public static boolean spearScreenDistortion() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_SCREEN_DISTORTION.get() : true;
    }

    /** Client: sneak and scroll changes the spear's ability. */
    public static boolean spearSneakScroll() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_SNEAK_SCROLL.get() : true;
    }

    /** Motes over the Sigil Altar's screen (default on). */
    public static boolean sigilScreenMotes() {
        return CLIENT_SPEC.isLoaded() ? SIGIL_SCREEN_MOTES.get() : true;
    }

    /** Element glyphs over targets, on the wheel, in the hotbar and in the hand-over screen (default on). */
    public static boolean spearElementGlyphs() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_ELEMENT_GLYPHS.get() : true;
    }

    /** The elements' extra glows and rings at a cast's place, Sand's cloud and Ice's shards (default on; off leaves the rims, decals, motes and marks). */
    public static boolean spearElementHalos() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_ELEMENT_HALOS.get() : true;
    }

    /** The binding ritual's orbiting camera (default off). */
    public static boolean sigilRiteCamera() {
        return CLIENT_SPEC.isLoaded() && SIGIL_RITE_CAMERA.get();
    }

    /** Client: the charge ring round the crosshair (default on). */
    public static boolean spearChargeRing() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_CHARGE_RING.get() : true;
    }

    /** Client: the charge markers (the dash's end, the chain's target, the volley's and the rift's reach; default on). */
    public static boolean spearChargeMarkers() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_CHARGE_MARKERS.get() : true;
    }

    /** Client: the spear's flashes and soft glows drawn smooth (off: in pixel steps, the default). */
    public static boolean spearSmoothGlow() {
        return CLIENT_SPEC.isLoaded() && SPEAR_SMOOTH_GLOW.get();
    }

    /** Client: the spear's custom hand and arm animations (off: the round-1 pull-back and vanilla's raised arm). */
    public static boolean spearCustomPoses() {
        return CLIENT_SPEC.isLoaded() ? SPEAR_CUSTOM_POSES.get() : true;
    }

    public static String geminiApiKey() {
        return loaded() ? GEMINI_API_KEY.get() : "";
    }

    public static String geminiModel() {
        return loaded() ? GEMINI_MODEL.get() : "gemini-flash-lite-latest";
    }

    public static boolean geminiLetters() {
        return loaded() && GEMINI_LETTERS.get();
    }

    public static boolean voicedLetters() {
        return loaded() && VOICED_LETTERS.get();
    }

    public static String voiceModel() {
        return loaded() ? VOICE_MODEL.get() : "gemini-2.5-flash-preview-tts";
    }

    public static String letterLanguage() {
        return loaded() ? LETTER_LANGUAGE.get() : "English";
    }

    /** A rite count after the multiplier: never below one. */
    private static int scaled(int count) {
        double m = loaded() ? RITE_COST_MULTIPLIER.get() : 1.0;
        return Math.max(1, (int) Math.round(count * m));
    }

    public static int riteEmbers() {
        return scaled(loaded() ? RITE_EMBERS.get() : 1);
    }

    public static int riteRunes() {
        return scaled(loaded() ? RITE_RUNES.get() : 1);
    }

    /** The land's gift, from its default count. */
    public static int riteGift(int base) {
        double g = loaded() ? RITE_GIFT_MULTIPLIER.get() : 1.0;
        return scaled(Math.max(1, (int) Math.round(base * g)));
    }

    /** Runes for each lesser altar of the arena; 0 = none wanted. */
    public static int lesserAltarRunes() {
        int n = loaded() ? LESSER_ALTAR_RUNES.get() : 2;
        return n == 0 ? 0 : scaled(n);
    }

    public static boolean titanNeedsSigil() {
        return loaded() ? TITAN_NEEDS_SIGIL.get() : true;
    }

    public static boolean titanNeedsEgg() {
        return loaded() ? TITAN_NEEDS_EGG.get() : true;
    }

    public static boolean dragonEggIndestructible() {
        return loaded() ? DRAGON_EGG_INDESTRUCTIBLE.get() : true;
    }

    public static boolean dragonEggEveryDragon() {
        return loaded() ? DRAGON_EGG_EVERY_DRAGON.get() : true;
    }

    /** The Titan gives spears at all (false with no config loaded, like every switch). */
    public static boolean spear() {
        return loaded() && SPEAR.get();
    }

    public static int spearMaxCopies() {
        return loaded() ? SPEAR_MAX_COPIES.get() : 5;
    }

    /** dedicated, always or never: where spearMaxCopies applies (titanspear.SpearRules.limited). */
    public static String spearLimitOn() {
        return loaded() ? SPEAR_LIMIT_ON.get() : "dedicated";
    }

    public static boolean spearPassDown() {
        return loaded() ? SPEAR_PASS_DOWN.get() : true;
    }

    public static double spearMinShare() {
        return loaded() ? SPEAR_MIN_SHARE.get() : 0.10;
    }

    /** Seconds of item cooldown after a throw. */
    public static int spearCooldown() {
        return loaded() ? SPEAR_COOLDOWN.get() : 8;
    }

    public static boolean spearRiftHitsPlayers() {
        return loaded() ? SPEAR_RIFT_HITS_PLAYERS.get() : false;
    }

    /** Seconds before the Void Dash can be used again. */
    public static int spearDashCooldown() {
        return loaded() ? SPEAR_DASH_COOLDOWN.get() : 6;
    }

    public static int spearVolleyCooldown() {
        return loaded() ? SPEAR_VOLLEY_COOLDOWN.get() : 7;
    }

    public static int spearChainCooldown() {
        return loaded() ? SPEAR_CHAIN_COOLDOWN.get() : 8;
    }

    public static int spearSlamCooldown() {
        return loaded() ? SPEAR_SLAM_COOLDOWN.get() : 12;
    }

    // ---- round 3: the charge, the combos and the relics (plan 3 section 3.14) ----------------------------------------

    /** Ticks held for a full charge. */
    public static int spearFullChargeTicks() {
        return loaded() ? SPEAR_FULL_CHARGE_TICKS.get() : 60;
    }

    /** The holder's walking speed while charging, as a share of walking. */
    public static double spearChargeMoveSpeed() {
        return loaded() ? SPEAR_CHARGE_MOVE_SPEED.get() : 0.5;
    }

    public static double spearDashRangeFull() {
        return loaded() ? SPEAR_DASH_RANGE_FULL.get() : 40.0;
    }

    public static double spearChainRangeFull() {
        return loaded() ? SPEAR_CHAIN_RANGE_FULL.get() : 64.0;
    }

    public static int spearVolleysFull() {
        return loaded() ? SPEAR_VOLLEYS_FULL.get() : 4;
    }

    public static double spearVolleyRangeFull() {
        return loaded() ? SPEAR_VOLLEY_RANGE_FULL.get() : 60.0;
    }

    public static double spearRiftRangeFull() {
        return loaded() ? SPEAR_RIFT_RANGE_FULL.get() : 150.0;
    }

    /** Seconds of the combo window after an ability (0 = none). */
    public static double spearComboSeconds() {
        return loaded() ? SPEAR_COMBO_SECONDS.get() : 1.5;
    }

    /** The charge fraction a combo follow-up fires with at least (1 = full charge, 0 = the hold decides). */
    public static double spearComboCharge() {
        return loaded() ? SPEAR_COMBO_CHARGE.get() : 1.0;
    }

    /** Ticks past full charge an overcharge needs (with the Void Sigil). */
    public static int spearOverchargeTicks() {
        return loaded() ? SPEAR_OVERCHARGE_TICKS.get() : 20;
    }

    public static double spearOverchargeCooldownScale() {
        return loaded() ? SPEAR_OVERCHARGE_COOLDOWN_SCALE.get() : 1.5;
    }

    /** The share the Heart of the End takes off every cooldown. */
    public static double spearHeartCooldownCut() {
        return loaded() ? SPEAR_HEART_COOLDOWN_CUT.get() : 0.25;
    }

    /** The share of the spear's damage the Heart of the End heals its holder. */
    public static double spearLifeSteal() {
        return loaded() ? SPEAR_LIFE_STEAL.get() : 0.10;
    }

    /** The most HP life steal heals in 40 ticks (0 = no cap). */
    public static double spearLifeStealCap() {
        return loaded() ? SPEAR_LIFE_STEAL_CAP.get() : 0.0;
    }

    /** Whether the relics work at all; false with no config loaded, like every switch that turns something on for others. */
    public static boolean spearRelics() {
        return loaded() && SPEAR_RELICS.get();
    }

    /** The factor on the abilities' damage against another player. */
    public static double spearPvpScale() {
        return loaded() ? SPEAR_PVP_SCALE.get() : 0.7;
    }

    /** Blocks from his holder at which a forgotten spear returns (0 = off). */
    public static int spearRecallDistance() {
        return loaded() ? SPEAR_RECALL_DISTANCE.get() : 32;
    }

    public static int spearPriceBase() {
        return loaded() ? SPEAR_PRICE_BASE.get() : 800;
    }

    /** Seconds before a copy can be handed over again. */
    public static int spearTransferCooldown() {
        return loaded() ? SPEAR_TRANSFER_COOLDOWN.get() : 600;
    }

    /** The kill switch of the sigils: false when off (what is socketed stays). */
    public static boolean sigilsEnabled() {
        return loaded() ? SIGILS_ENABLED.get() : true;
    }

    /** Blocks the holder may move during the ritual. */
    public static double sigilRiteMaxMove() {
        return loaded() ? SIGIL_RITE_MAX_MOVE.get() : 1.5;
    }

    /** Blocks from the altar a session lasts (opening takes at most 5). */
    public static int sigilAltarReach() {
        return loaded() ? SIGIL_ALTAR_REACH.get() : 6;
    }

    /** Ticks of calm before an element may be bound or moved. */
    public static int sigilCalmTicks() {
        return loaded() ? SIGIL_CALM_TICKS.get() : 100;
    }

    /** The share each socketed sigil adds to the suggested hand-over price. */
    public static double sigilPriceStep() {
        return loaded() ? SIGIL_PRICE_STEP.get() : 0.20;
    }

    public static double spearElementPower() {
        return loaded() ? SPEAR_ELEMENT_POWER.get() : 1.0;
    }

    public static double spearElementPvpControlScale() {
        return loaded() ? SPEAR_ELEMENT_PVP_CONTROL_SCALE.get() : 0.5;
    }

    public static double spearElementStrainScale() {
        return loaded() ? SPEAR_ELEMENT_STRAIN_SCALE.get() : 1.0;
    }

    /** Seconds added to the cooldown of an ability that carries two elements. */
    public static int spearDualCooldownSeconds() {
        return loaded() ? SPEAR_DUAL_COOLDOWN_SECONDS.get() : 2;
    }

    public static int spearElementHoldImmunitySeconds() {
        return loaded() ? SPEAR_ELEMENT_HOLD_IMMUNITY_SECONDS.get() : 4;
    }

    /**
     * Whether the spear's abilities hit every mob but the spared list (animals, neutral mobs and golems too); false with no config
     * loaded, like every switch that turns something on for others: the old rule (hostile mobs and mobs that target the holder).
     */
    public static boolean spearHitsAllMobs() {
        return loaded() && SPEAR_HITS_ALL_MOBS.get();
    }

    /** Whether a non-hostile mob with a custom name or on a lead is spared by the spear's abilities. */
    public static boolean spearSparesNamedMobs() {
        return loaded() && SPEAR_SPARES_NAMED_MOBS.get();
    }

    public static int collapseBlocks() {
        return loaded() ? COLLAPSE_BLOCKS.get() : 450;
    }

    public static boolean deathMound() {
        return loaded() ? DEATH_MOUND.get() : true;
    }

    public static boolean terrainDamage() {
        return loaded() ? TERRAIN_DAMAGE.get() : true;
    }

    public static boolean trample() {
        return loaded() ? TRAMPLE.get() : true;
    }

    public static double craterScale() {
        return loaded() ? CRATER_SCALE.get() : 1.0;
    }

    public static int maxFlyingBlocks() {
        return loaded() ? MAX_FLYING_BLOCKS.get() : 80;
    }

    private static boolean loaded() {
        return SPEC.isLoaded();
    }
}
