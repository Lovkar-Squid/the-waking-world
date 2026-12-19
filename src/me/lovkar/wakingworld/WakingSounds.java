package me.lovkar.wakingworld;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.Map;

public final class WakingSounds {
    private WakingSounds() {
    }

    public static DeferredHolder<SoundEvent, SoundEvent> mageMusic(int var0) {
        return switch (Math.max(1, Math.min(4, var0))) {
            case 2 -> MUSIC_MAGE_2;
            case 3 -> MUSIC_MAGE_3;
            case 4 -> MUSIC_MAGE_4;
            default -> MUSIC_MAGE_1;
        };
    }

    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, WakingWorld.MODID);

    /** The cataclysms' own voices. The four that run under an event are seamless loops. */
    public static final DeferredHolder<SoundEvent, SoundEvent> VOLCANO_RUMBLE = sound("cataclysm.volcano.rumble");
    public static final DeferredHolder<SoundEvent, SoundEvent> TORNADO_ROAR = sound("cataclysm.tornado.roar");
    public static final DeferredHolder<SoundEvent, SoundEvent> QUAKE_RUMBLE = sound("cataclysm.quake.rumble");
    public static final DeferredHolder<SoundEvent, SoundEvent> METEOR_SCREAM = sound("cataclysm.meteor.scream");
    public static final DeferredHolder<SoundEvent, SoundEvent> OMEN = sound("cataclysm.omen");

    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_STONE = music("stone");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_EARTH = music("earth");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_SANDSTONE = music("sandstone");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_ICE = music("ice");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_PRISMARINE = music("prismarine");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MOSS = music("moss");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_AWAKENING = music("awakening");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_VICTORY = music("victory");
    // the Titan has its own three: only used when the client actually has the files (see BossMusic)
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_TITAN = music("titan");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_TITAN_AWAKENING = music("titan_awakening");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_TITAN_VICTORY = music("titan_victory");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MAGE_1 = music("dark_mage_1");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MAGE_2 = music("dark_mage_2");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MAGE_3 = music("dark_mage_3");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_MAGE_4 = music("dark_mage_4");

    /** The same themes as the music discs play them: registered in the "record" category, so the jukebox slider applies. */
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_STONE = record("stone");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_EARTH = record("earth");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_SANDSTONE = record("sandstone");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_ICE = record("ice");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_PRISMARINE = record("prismarine");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_MOSS = record("moss");
    public static final DeferredHolder<SoundEvent, SoundEvent> RECORD_TITAN = record("titan");

    /** The Horn of Waking's own voice, and the answer from under the altar when the rite begins. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HORN_BLOW = sound("item.horn_of_waking.blow");
    public static final DeferredHolder<SoundEvent, SoundEvent> HORN_ANSWER = sound("item.horn_of_waking.answer");

    // ---- the creatures' own voices (tools/sfx/mobs.py) ----
    public static final DeferredHolder<SoundEvent, SoundEvent> EMBER_WRAITH_AMBIENT = sound("entity.ember_wraith.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> EMBER_WRAITH_HURT = sound("entity.ember_wraith.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> EMBER_WRAITH_DEATH = sound("entity.ember_wraith.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> EMBER_WRAITH_STEP = sound("entity.ember_wraith.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> EMBER_WRAITH_FLARE = sound("entity.ember_wraith.flare");
    public static final DeferredHolder<SoundEvent, SoundEvent> RUNE_SENTINEL_AMBIENT = sound("entity.rune_sentinel.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> RUNE_SENTINEL_HURT = sound("entity.rune_sentinel.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> RUNE_SENTINEL_DEATH = sound("entity.rune_sentinel.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> RUNE_SENTINEL_STEP = sound("entity.rune_sentinel.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> RUNE_SENTINEL_SHOOT = sound("entity.rune_sentinel.shoot");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_AMBIENT = sound("entity.drowned_keeper.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_AMBIENT_WATER = sound("entity.drowned_keeper.ambient_water");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_HURT = sound("entity.drowned_keeper.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_DEATH = sound("entity.drowned_keeper.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_STEP = sound("entity.drowned_keeper.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_SWIM = sound("entity.drowned_keeper.swim");
    public static final DeferredHolder<SoundEvent, SoundEvent> DROWNED_KEEPER_ATTACK = sound("entity.drowned_keeper.attack");
    public static final DeferredHolder<SoundEvent, SoundEvent> STONE_THRALL_AMBIENT = sound("entity.stone_thrall.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> STONE_THRALL_HURT = sound("entity.stone_thrall.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> STONE_THRALL_DEATH = sound("entity.stone_thrall.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> STONE_THRALL_STEP = sound("entity.stone_thrall.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_THRALL_AMBIENT = sound("entity.stone_thrall.hollow_ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_THRALL_HURT = sound("entity.stone_thrall.hollow_hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_THRALL_DEATH = sound("entity.stone_thrall.hollow_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD_HURT = sound("entity.guard.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD_DEATH = sound("entity.guard.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD_ATTACK = sound("entity.guard.attack");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD_SHOOT = sound("entity.guard.shoot");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUARD_STEP = sound("entity.guard.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_AMBIENT = sound("entity.townsfolk.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_HURT = sound("entity.townsfolk.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_DEATH = sound("entity.townsfolk.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_YES = sound("entity.townsfolk.yes");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_NO = sound("entity.townsfolk.no");
    public static final DeferredHolder<SoundEvent, SoundEvent> TOWNSFOLK_GREET = sound("entity.townsfolk.greet");
    public static final DeferredHolder<SoundEvent, SoundEvent> KING_AMBIENT = sound("entity.king.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> KING_HURT = sound("entity.king.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> KING_DEATH = sound("entity.king.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> KING_GREET = sound("entity.king.greet");
    public static final DeferredHolder<SoundEvent, SoundEvent> KING_ANGRY = sound("entity.king.angry");
    // the Titan's Gate: the frame rising out of the arena floor, the sheet of void closing, and its breathing
    public static final DeferredHolder<SoundEvent, SoundEvent> GATE_OPEN = sound("block.titan_gate.open");
    public static final DeferredHolder<SoundEvent, SoundEvent> GATE_CLOSE = sound("block.titan_gate.close");
    public static final DeferredHolder<SoundEvent, SoundEvent> GATE_AMBIENT = sound("block.titan_gate.ambient");

    // ---- the Titan's Void Spear (tools/sfx/titan_spear.py; the volumes and pitches each is played with are in plan section 4) ----
    /** A melee hit that lands: two variants (hit1, hit2). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_HIT = sound("item.titan_spear.hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SWEEP = sound("item.titan_spear.sweep");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHARGE = sound("item.titan_spear.charge");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_READY = sound("item.titan_spear.ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_THROW = sound("item.titan_spear.throw");
    /** The seamless loop of the spear in flight (flight_loop). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_FLIGHT = sound("item.titan_spear.flight");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_IMPACT = sound("item.titan_spear.impact");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_RIFT_OPEN = sound("item.titan_spear.rift_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_RIFT_HUM = sound("item.titan_spear.rift_hum");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_BURST = sound("item.titan_spear.burst");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_RETURN = sound("item.titan_spear.return");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CATCH = sound("item.titan_spear.catch");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CLAIM = sound("item.titan_spear.claim");
    // round 2 (tools/sfx/titan_spear.py --round2; sounds.json carries the base volume of each, the call sites the rest)
    /** The wheel opens (soft whoosh). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_WHEEL_OPEN = sound("item.titan_spear.wheel_open");
    /** Hovering a slice. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_WHEEL_TICK = sound("item.titan_spear.wheel_tick");
    /** A power is picked. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_WHEEL_SELECT = sound("item.titan_spear.wheel_select");
    /** A locked slice is tried. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_WHEEL_LOCKED = sound("item.titan_spear.wheel_locked");
    /** Void Dash release. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_DASH = sound("item.titan_spear.dash");
    /** The rift left behind at the start point. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_DASH_RIFT = sound("item.titan_spear.dash_rift");
    /** That rift snapping shut. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_DASH_SNAP = sound("item.titan_spear.dash_snap");
    /** A Shard Volley wave: three variants. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SHARD_FIRE = sound("item.titan_spear.shard_fire");
    /** A shard lands. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SHARD_HIT = sound("item.titan_spear.shard_hit");
    /** Void Chain thrown. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHAIN_THROW = sound("item.titan_spear.chain_throw");
    /** The hook bites. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHAIN_HOOK = sound("item.titan_spear.chain_hook");
    /** Seamless loop while pulling (chain_pull, a WAV). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHAIN_PULL = sound("item.titan_spear.chain_pull");
    /** The chain lets go. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHAIN_RELEASE = sound("item.titan_spear.chain_release");
    /** Sky Slam rising. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SLAM_LIFT = sound("item.titan_spear.slam_lift");
    /** Sky Slam landing, long tail. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SLAM_IMPACT = sound("item.titan_spear.slam_impact");
    /** The awakening ceremony. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_AWAKEN = sound("item.titan_spear.awaken");
    /** The hand-over rite, rising hum. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_RITE = sound("item.titan_spear.rite");
    /** The rite sealed. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_RITE_SEAL = sound("item.titan_spear.rite_seal");

    // the sigil augments (tools/sfx/titan_spear.py --sigil; sounds.json carries the base volume of each, every one plays at the altar)
    /** The spear is laid on the altar. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_OPEN = sound("item.titan_spear.sigil_open");
    /** The screen's hold on [Begin the Binding] (the holder only). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_HOLD = sound("item.titan_spear.sigil_hold");
    /** The ritual's Call: the circle fades in. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_CALL = sound("item.titan_spear.sigil_call");
    /** The Draw: the sigil leaves the holder's chest. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_DRAW = sound("item.titan_spear.sigil_draw");
    /** The commit: the element is bound. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_BIND = sound("item.titan_spear.sigil_bind");
    /** A broken ritual: the circle shatters. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SIGIL_BREAK = sound("item.titan_spear.sigil_break");
    /** The six elements' accents (the bind and the combat stinger), in {@code Rites.LANDS} order. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_STONE = sound("item.titan_spear.element_stone");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_EARTH = sound("item.titan_spear.element_earth");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_SAND = sound("item.titan_spear.element_sand");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_ICE = sound("item.titan_spear.element_ice");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_SEA = sound("item.titan_spear.element_sea");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_ELEMENT_GROVE = sound("item.titan_spear.element_grove");

    // round 3 (tools/sfx/titan_spear.py --round3; sounds.json carries the base volume of each, the call sites the rest)
    /** The charge hum: a seamless 2 s loop from the minimum charge, pitched 0.8 + 0.5 f. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHARGE_HUM = sound("item.titan_spear.charge_hum");
    /** The charge reaches a third and two thirds of full. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHARGE_STAGE = sound("item.titan_spear.charge_stage");
    /** The charge is full. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_CHARGE_FULL = sound("item.titan_spear.charge_full");
    /** The overcharge hum: a seamless loop that replaces the charge hum after full (Void Sigil bound). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_OVERCHARGE_HUM = sound("item.titan_spear.overcharge_hum");
    /** The overcharge is ready. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_OVERCHARGE_READY = sound("item.titan_spear.overcharge_ready");
    /** An overcharged release. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_OVERCHARGE_RELEASE = sound("item.titan_spear.overcharge_release");
    /** A soul torn from a kill (the Heart of the End's life steal). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SOUL_STEAL = sound("item.titan_spear.soul_steal");
    /** A soul arrives in its holder's chest. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_SOUL_TAKE = sound("item.titan_spear.soul_take");
    /** The Heart of the End binds to the spear at the altar. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_HEART_BIND = sound("item.titan_spear.heart_bind");
    /** The Void Sigil binds to the spear at the altar. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_VOID_BIND = sound("item.titan_spear.void_bind");
    /** A combo use starts. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_COMBO_CHIME = sound("item.titan_spear.combo_chime");
    /** A move is cut short by the next ability. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SPEAR_COMBO_CUT = sound("item.titan_spear.combo_cut");

    /** The accent of an element by its index 0-5 (the {@code Element} ordinal), stone for anything else. */
    public static SoundEvent elementSound(int element) {
        return switch (element) {
            case 1 -> SPEAR_ELEMENT_EARTH.get();
            case 2 -> SPEAR_ELEMENT_SAND.get();
            case 3 -> SPEAR_ELEMENT_ICE.get();
            case 4 -> SPEAR_ELEMENT_SEA.get();
            case 5 -> SPEAR_ELEMENT_GROVE.get();
            default -> SPEAR_ELEMENT_STONE.get();
        };
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, name);
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    private static final Map<String, DeferredHolder<SoundEvent, SoundEvent>> BY_KIND = Map.of(
            "stone", MUSIC_STONE, "earth", MUSIC_EARTH, "sandstone", MUSIC_SANDSTONE,
            "ice", MUSIC_ICE, "prismarine", MUSIC_PRISMARINE, "moss", MUSIC_MOSS, "titan", MUSIC_TITAN);

    /** The battle theme for a palette kind (stone for anything unknown). */
    public static SoundEvent battleTheme(String kind) {
        return BY_KIND.getOrDefault(kind, MUSIC_STONE).get();
    }

    private static DeferredHolder<SoundEvent, SoundEvent> record(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "record.colossus." + name);
        return SOUNDS.register("record.colossus." + name, () -> SoundEvent.createVariableRangeEvent(id));
    }

    private static DeferredHolder<SoundEvent, SoundEvent> music(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "music.colossus." + name);
        return SOUNDS.register("music.colossus." + name, () -> SoundEvent.createVariableRangeEvent(id));
    }
}
