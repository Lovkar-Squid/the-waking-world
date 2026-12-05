package me.lovkar.wwspawnshelter;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.cataclysm.BloodMoon;
import me.lovkar.wakingworld.cataclysm.BombLava;
import me.lovkar.wakingworld.cataclysm.Cataclysms;
import me.lovkar.wakingworld.cataclysm.MeteorEntity;
import me.lovkar.wakingworld.cataclysm.Scars;
import me.lovkar.wakingworld.cataclysm.TornadoEntity;
import me.lovkar.wakingworld.cataclysm.Volcano;
import me.lovkar.wakingworld.cataclysm.Weather;
import me.lovkar.wakingworld.compat.Colonies;
import me.lovkar.wakingworld.compat.HubZone;
import me.lovkar.wakingworld.compat.Sanctuary;
import me.lovkar.wakingworld.entity.Crater;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Headless check for the spawn shelter of 0.3.0-beta.9 (compat.Sanctuary): no world event of the mod
 * happens round the world spawn, nor in Lovkar Hub's zone when that mod is on the server.
 *
 * <p>The world spawn is moved to S, far from the generator's own and from Lovkar Hub's zone, with
 * {@code spawnShelterRadius} 64 and the older safe radii off, so that only the shelter keeps anything
 * out. Then every kind of event is asked for, or run for real, at and round S, and the same just
 * outside the radius must still happen:</p>
 * <ul>
 *   <li>predicates: the colony-shaped doors (keepOff, keepOffLoading, claimed) answer for the shelter
 *       without MineColonies; the margins the kingdoms ask with reach as far as they should;</li>
 *   <li>sites: where a star, a cone, a shield, a quake and a tornado would be centred - never so that
 *       its reach comes in;</li>
 *   <li>crater: Crater.breakable and Scars.set refuse inside and work outside;</li>
 *   <li>tornado: a real one headed straight at S turns away at the edge, changes no block in the
 *       shelter and moves nobody inside, while it still takes a villager beside it; one called up
 *       inside the shelter blows out and does not take a villager standing in it;</li>
 *   <li>bombs: a throw across S is refused by the volcano's filter; real molten bombs aimed into the
 *       shelter burst short of it, with no lava and no hurt inside; one thrown away from it pours;</li>
 *   <li>flow: lava from a source just outside the edge, and down a ramp into the shelter, does not
 *       run in; a source far off spreads;</li>
 *   <li>quake: a real one centred just outside the edge opens no ground inside and shoves nobody
 *       inside, and still does both outside;</li>
 *   <li>bloodmoon: no siege round or of somebody in the shelter, one further out puts nobody inside,
 *       a night's mob cannot take somebody inside for a target, and one walked inside is swept;</li>
 *   <li>hub: without Lovkar Hub nothing is read and nothing fails; with it (run-rigtest.ps1
 *       -ExtraMods with its jar) its zone is the box it says, sheltered with the colony buffer round
 *       it, out to its far corners.</li>
 * </ul>
 * Prints CHECK lines and RESULT, then stops the server.
 */
@Mod("wwspawnshelter")
public class SpawnShelter {
    private static final Logger LOG = LoggerFactory.getLogger("wwspawnshelter");
    private static final String TAG = "[spawnshelter] ";
    /** The world spawn the test sets: far from the generator's spawn and over 700 blocks from Lovkar Hub's zone. */
    private static final int SX = 320, SZ = 320;
    /** Chunks kept loaded round S, in chunks. */
    private static final int FORCE = 10;
    private static final int PICKS = 40;
    /** Lovkar Hub 0.1.8's own zone. */
    private static final int[] HUB = {-542, -50, -426, 72};

    private int tick;
    private int stage;
    private int stageTick;
    private int failures;
    private int r;
    private int y0;
    private FakePlayer fake;

    // sites
    private int picked;
    private final int[] found = new int[7];
    private final int[] inside = new int[7];
    private final double[] closest = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
            Double.MAX_VALUE, Double.MAX_VALUE};

    // tornado
    private TornadoEntity tornado;
    private Villager inVillager;
    private Villager outVillager;
    private Vec3 inStart;
    private Vec3 outStart;
    private double inMoved;
    private double outMoved;
    private double nearest;
    private boolean turned;
    private List<long[]> band;
    private BlockState[] bandBefore;

    // quake
    private List<long[]> quakeIn;
    private BlockState[] quakeInBefore;
    private List<long[]> quakeOut;
    private BlockState[] quakeOutBefore;
    private final List<Villager> folk = new ArrayList<>();
    private final List<Vec3> starts = new ArrayList<>();
    private final boolean[] shoved = new boolean[7];

    // bombs
    private final List<Villager> targets = new ArrayList<>();
    private int waitingBefore;
    private BlockPos controlLanding;

    // blood moon
    private Zombie night;
    private Zombie stayer;

    public SpawnShelter(final IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void onTick(final ServerTickEvent.Post e) {
        tick++;
        final ServerLevel level = e.getServer().overworld();
        try {
            switch (stage) {
                case 0 -> {
                    if (tick < 60) return;
                    final MinecraftServer server = level.getServer();
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                    level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
                    level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                    level.setDayTime(1000);
                    for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
                        for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) {
                            level.setChunkForced(cx, cz, true);
                        }
                    }
                    y0 = Cataclysms.surface(level, SX, SZ).getY();
                    level.setDefaultSpawnPos(new BlockPos(SX, y0, SZ), 0.0F);
                    r = WakingConfig.spawnShelterRadius();
                    fake = FakePlayerFactory.getMinecraft(level);
                    LOG.info(TAG + "world spawn {} {} {}, spawnShelterRadius {}, colonyBuffer {}, MineColonies {}, Lovkar Hub {}",
                            SX, y0, SZ, r, WakingConfig.colonyBuffer(), Colonies.present(), HubZone.present());
                    next();
                }
                case 1 -> {
                    if (tick - stageTick < 100) return;            // the forced chunks come in
                    check("setup", r == 64 && level.getSharedSpawnPos().equals(new BlockPos(SX, y0, SZ)),
                            "spawnShelterRadius " + r + " (64 wanted), spawn " + level.getSharedSpawnPos());
                    predicates(level);
                    kingdoms(level);
                    crater(level);
                    throwFilter(level);
                    hub(level);
                    picked = 0;
                    next();
                }
                case 2 -> {
                    sitePick(level, picked++);
                    if (picked < PICKS) return;
                    sitesDone();
                    next();
                }
                case 3 -> {
                    // the tornado's villagers: one inside on the side it comes from, one beside where it forms
                    inVillager = villagerAt(level, SX + r - 2, SZ);
                    outVillager = villagerAt(level, SX + r + TornadoEntity.KEEP + 3, SZ + 3);
                    next();
                }
                case 4 -> {
                    if (tick - stageTick < 40) return;
                    band = new ArrayList<>();
                    for (int x = SX + r - 16; x < SX + r; x++) {
                        for (int z = SZ - 30; z <= SZ + 30; z++) {
                            if (!inside(x, z)) continue;
                            for (int y = y0 - 3; y <= y0 + 3; y++) band.add(new long[]{x, y, z});
                        }
                    }
                    bandBefore = states(level, band);
                    inStart = inVillager.position();
                    outStart = outVillager.position();
                    inMoved = outMoved = 0;
                    nearest = Double.MAX_VALUE;
                    tornado = TornadoEntity.spawn(level, new Vec3(SX + r + TornadoEntity.KEEP + 3.5, y0, SZ + 0.5), 30, -1, 0);
                    LOG.info(TAG + "a tornado forms {} blocks east of S, headed at it", r + TornadoEntity.KEEP + 3);
                    next();
                }
                case 5 -> {
                    if (tornado.isAlive()) nearest = Math.min(nearest, Math.hypot(tornado.getX() - (SX + 0.5), tornado.getZ() - (SZ + 0.5)));
                    inMoved = Math.max(inMoved, moved(inVillager, inStart));
                    outMoved = Math.max(outMoved, moved(outVillager, outStart));
                    if (tick - stageTick < 300) return;
                    turned = tornado.isAlive();                    // it turned away and went on, rather than blowing out
                    if (tornado.isAlive()) tornado.discard();
                    next();
                }
                case 6 -> {
                    if (tick - stageTick < 60) return;              // what it threw has come down
                    final int changed = changed(level, band, bandBefore);
                    check("tornado: its centre stays out of the shelter, and it turns away at the edge", nearest >= r + 26 && turned,
                            "closest to S " + round(nearest) + " (" + (r + 26) + " at least wanted), still blowing after 15 s " + turned);
                    check("tornado: no block in the shelter on its side changes", changed == 0,
                            changed + " of " + band.size() + " blocks changed");
                    check("tornado: a villager inside is not moved, one beside it is", inMoved <= 0.5 && outMoved > 0.5,
                            "inside moved " + round(inMoved) + ", beside it " + round(outMoved));
                    inVillager.discard();
                    outVillager.discard();
                    // the second one is called up inside the shelter: it blows out, and takes nobody standing in it
                    inVillager = villagerAt(level, SX + 40, SZ + 40);
                    outVillager = villagerAt(level, SX + 46, SZ + 45);
                    next();
                }
                case 7 -> {
                    if (tick - stageTick < 40) return;
                    inStart = inVillager.position();
                    outStart = outVillager.position();
                    inMoved = outMoved = 0;
                    tornado = TornadoEntity.spawn(level, new Vec3(SX + 43.5, y0, SZ + 42.5), 4, 1, 0);
                    next();
                }
                case 8 -> {
                    inMoved = Math.max(inMoved, moved(inVillager, inStart));
                    outMoved = Math.max(outMoved, moved(outVillager, outStart));
                    if (tick - stageTick < 80) return;
                    final boolean out = !tornado.isAlive();
                    if (!out) tornado.discard();
                    check("tornado inside the shelter: it blows out where it stands, takes nobody inside, still pulls outside",
                            out && inMoved <= 0.5 && outMoved > 0.5,
                            "blown out " + out + ", villager inside moved " + round(inMoved) + ", outside " + round(outMoved));
                    inVillager.discard();
                    outVillager.discard();
                    // the quake's villagers: three inside near the edge, four outside round the centre
                    folk.clear();
                    for (final int[] at : new int[][]{{3, -4}, {-8, -5}, {12, -6}, {-3, 12}, {10, 14}, {-12, 18}, {6, 24}}) {
                        folk.add(villagerAt(level, SX + at[0], SZ + r + at[1]));
                    }
                    next();
                }
                case 9 -> {
                    if (tick - stageTick < 40) return;
                    quakeIn = new ArrayList<>();
                    quakeOut = new ArrayList<>();
                    for (int x = SX - 60; x <= SX + 60; x++) {
                        for (int z = SZ + r - 24; z <= SZ + r + 60; z++) {
                            final boolean in = inside(x, z);
                            if (in && Math.abs(x - SX) > 30) continue;
                            for (int y = y0 - 6; y <= y0 + 4; y++) (in ? quakeIn : quakeOut).add(new long[]{x, y, z});
                        }
                    }
                    quakeInBefore = states(level, quakeIn);
                    quakeOutBefore = states(level, quakeOut);
                    starts.clear();
                    for (final Villager v : folk) starts.add(v.position());
                    java.util.Arrays.fill(shoved, false);
                    Weather.forceQuake(level, new Vec3(SX + 0.5, y0, SZ + r + 4.5));
                    LOG.info(TAG + "a quake {} blocks south of S, {} s", r + 4, WakingConfig.earthquakeSeconds());
                    next();
                }
                case 10 -> {
                    for (int i = 0; i < folk.size(); i++) {
                        final Villager v = folk.get(i);
                        if (v.getDeltaMovement().y > 0.05 || v.getY() - starts.get(i).y > 0.1 || moved(v, starts.get(i)) > 0.5) shoved[i] = true;
                    }
                    if (tick - stageTick < WakingConfig.earthquakeSeconds() * 20 + 140) return;
                    final int changedIn = changed(level, quakeIn, quakeInBefore);
                    final int changedOut = changed(level, quakeOut, quakeOutBefore);
                    check("quake: no ground opens inside the shelter, and it does outside", changedIn == 0 && changedOut > 0,
                            "changed inside " + changedIn + " of " + quakeIn.size() + ", outside " + changedOut + " of " + quakeOut.size());
                    int shovedIn = 0, shovedOut = 0;
                    for (int i = 0; i < folk.size(); i++) {
                        if (!shoved[i]) continue;
                        if (i < 3) shovedIn++;
                        else shovedOut++;
                    }
                    check("quake: nobody inside is shoved, somebody outside is", shovedIn == 0 && shovedOut > 0,
                            "shoved inside " + shovedIn + " of 3, outside " + shovedOut + " of 4");
                    for (final Villager v : folk) v.discard();
                    flowSetUp(level);
                    next();
                }
                case 11 -> {
                    if (tick - stageTick < 200) return;               // ten seconds: several steps of lava
                    flowCheck(level);
                    bombSetUp(level);
                    next();
                }
                case 12 -> {
                    if (tick - stageTick < 40) return;
                    bombThrow(level);
                    next();
                }
                case 13 -> {
                    final boolean flying = !level.getEntities(WakingWorld.METEOR.get(), m -> true).isEmpty();
                    if (flying && tick - stageTick < 400) return;
                    if (tick - stageTick < 60) return;
                    bombCheck(level);
                    bloodMoon(level);
                    next();
                }
                case 14 -> {
                    if (night.isRemoved() || tick - stageTick >= 60) {
                        check("bloodmoon: a night's mob walked into the shelter is gone within 3 s, one outside stays",
                                night.isRemoved() && !stayer.isRemoved(),
                                "inside gone " + night.isRemoved() + " after " + (tick - stageTick) + " ticks; outside still there " + !stayer.isRemoved());
                        BloodMoon.force(level, false);
                        next();
                    }
                }
                case 15 -> {
                    LOG.info(TAG + "RESULT spawnshelter: {}", failures == 0 ? "PASS" : "FAIL");
                    stage = 99;
                    level.getServer().execute(() -> level.getServer().halt(false));
                }
                default -> {
                }
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION", t);
            LOG.info(TAG + "RESULT spawnshelter: FAIL");
            stage = 99;
            level.getServer().execute(() -> level.getServer().halt(false));
        }
    }

    // ---- the doors ---------------------------------------------------------------------

    private void predicates(final ServerLevel level) {
        final BlockPos s = new BlockPos(SX, y0, SZ);
        final BlockPos near = s.offset(r - 2, 0, 0);
        final BlockPos edge = s.offset(0, 0, -(r - 1));
        final BlockPos out = s.offset(r + 1, 0, 0);
        final boolean in = Sanctuary.keepOff(level, s) && Sanctuary.keepOff(level, near) && Sanctuary.keepOff(level, edge)
                && Sanctuary.keepOffLoading(level, s, 0) && Sanctuary.keepOffLoading(level, near, 0)
                && Sanctuary.claimed(level, s) && Sanctuary.claimed(level, near);
        final boolean outside = !Sanctuary.keepOff(level, out) && !Sanctuary.keepOffLoading(level, out, 0) && !Sanctuary.claimed(level, out)
                && !Sanctuary.keepOff(level, s.offset(r, 0, 0));
        final boolean margins = Sanctuary.keepOff(level, s.offset(r + 47, 0, 0), 48) && !Sanctuary.keepOff(level, s.offset(r + 49, 0, 0), 48)
                && Sanctuary.keepOffLoading(level, s.offset(-(r + 7), 0, 0), 8) && !Sanctuary.keepOffLoading(level, s.offset(-(r + 9), 0, 0), 8)
                && !Sanctuary.claimed(level, s.offset(r + 10, 0, 0));
        final boolean noColonies = !Colonies.present() && !Colonies.active() && !Colonies.keepOff(level, s);
        check("predicates", in && outside && margins && noColonies,
                "inside " + in + ", outside free " + outside + ", margins " + margins + ", without MineColonies " + noColonies);
    }

    /** The kingdoms' guards, each with the margin its call site asks with. */
    private void kingdoms(final ServerLevel level) {
        final BlockPos s = new BlockPos(SX, y0, SZ);
        final StringBuilder detail = new StringBuilder();
        boolean ok = true;
        // masons and repairs (no margin), expansion 16, a siege's volley 24, a house plot of the deepest kind about 30
        for (final int m : new int[]{0, 16, 24, 30}) {
            final BlockPos in = s.offset(0, 0, r + m - 1);
            final BlockPos out = s.offset(0, 0, r + m + 1);
            final boolean refused = m == 0 ? Sanctuary.keepOff(level, in) : Sanctuary.keepOff(level, in, m);
            final boolean allowed = !(m == 0 ? Sanctuary.keepOff(level, out) : Sanctuary.keepOff(level, out, m));
            ok &= refused && allowed;
            detail.append("margin ").append(m).append(": refused inside ").append(refused).append(", allowed outside ").append(allowed).append("; ");
        }
        check("kingdoms", ok, detail.toString());
    }

    private void crater(final ServerLevel level) {
        final BlockPos in = new BlockPos(SX + 5, y0 - 1, SZ - 5);
        final BlockPos out = new BlockPos(SX - r - 5, y0 - 1, SZ - 40);
        final BlockState inBefore = level.getBlockState(in);
        final BlockState outBefore = level.getBlockState(out);
        final boolean breakIn = Crater.breakable(level, in, inBefore);
        final boolean breakOut = Crater.breakable(level, out, outBefore);
        final boolean setIn = Scars.set(level, in, Blocks.STONE.defaultBlockState());
        final boolean setOut = Scars.set(level, out, Blocks.STONE.defaultBlockState());
        final boolean inSame = level.getBlockState(in) == inBefore;
        final boolean outSet = level.getBlockState(out).is(Blocks.STONE);
        level.setBlock(out, outBefore, 2);
        check("crater", !breakIn && breakOut && !setIn && setOut && inSame && outSet,
                "breakable inside " + breakIn + ", outside " + breakOut + "; Scars.set inside " + setIn + " (block unchanged " + inSame
                        + "), outside " + setOut + " (set " + outSet + ")");
    }

    /** The volcano's bomb filter: a throw over S is refused, the same throw the other way is not. */
    private void throwFilter(final ServerLevel level) {
        final Vec3 from = new Vec3(SX + 0.5, y0 + 30, SZ - (r + 40) + 0.5);
        final int floor = y0 - 32;
        final boolean moltenAcross = Volcano.throwClear(level, from, new Vec3(0, 1.5, 1.0), true, floor);
        final boolean moltenAway = Volcano.throwClear(level, from, new Vec3(0, 1.5, -1.0), true, floor);
        final boolean blockAcross = Volcano.throwClear(level, from, new Vec3(0, 1.6, 1.0), false, floor);
        final boolean blockAway = Volcano.throwClear(level, from, new Vec3(0, 1.6, -1.0), false, floor);
        check("bombs: the volcano does not throw across the shelter", !moltenAcross && moltenAway && !blockAcross && blockAway,
                "molten across " + moltenAcross + ", away " + moltenAway + "; block across " + blockAcross + ", away " + blockAway);
    }

    // ---- Lovkar Hub ----------------------------------------------------------------------

    private void hub(final ServerLevel level) {
        if (!HubZone.present()) {
            final boolean quiet = !HubZone.failed() && HubZone.box() == null && !HubZone.in(level, HUB[0], HUB[1], 0);
            check("hub", quiet, quiet ? "(absent)" : "absent, but failed " + HubZone.failed() + ", box " + java.util.Arrays.toString(HubZone.box()));
            return;
        }
        final int[] box = HubZone.box();
        final boolean same = box != null && box[0] == HUB[0] && box[1] == HUB[1] && box[2] == HUB[2] && box[3] == HUB[3]
                && Level.OVERWORLD.equals(HubZone.dimension()) && !HubZone.failed();
        check("hub: its zone is read", same, "box " + java.util.Arrays.toString(box) + " in " + HubZone.dimension() + ", failed " + HubZone.failed());
        final int buffer = WakingConfig.colonyBuffer();
        boolean corners = true;
        final StringBuilder detail = new StringBuilder();
        for (final int[] c : new int[][]{{HUB[0], HUB[1], -1, -1}, {HUB[0], HUB[3], -1, 1}, {HUB[2], HUB[1], 1, -1}, {HUB[2], HUB[3], 1, 1}}) {
            final boolean at = Sanctuary.sheltered(level, c[0], c[1], 0);
            final boolean buffered = Sanctuary.sheltered(level, c[0] + c[2] * (buffer - 1), c[1] + c[3] * (buffer - 1), 0);
            final boolean pastX = Sanctuary.sheltered(level, c[0] + c[2] * (buffer + 1), c[1], 0);
            final boolean pastZ = Sanctuary.sheltered(level, c[0], c[1] + c[3] * (buffer + 1), 0);
            corners &= at && buffered && !pastX && !pastZ;
            detail.append(c[0]).append(' ').append(c[1]).append(": ").append(at).append('/').append(buffered).append('/')
                    .append(pastX).append('/').append(pastZ).append("; ");
        }
        check("hub: its far corners and the colony buffer round them are sheltered, and no further", corners,
                "corner / corner+(buffer-1) / past the buffer on x / on z: " + detail);
        final BlockPos corner = Cataclysms.surface(level, HUB[0], HUB[1]).below();
        final BlockState before = level.getBlockState(corner);
        final boolean breakable = Crater.breakable(level, corner, before);
        final boolean set = Scars.set(level, corner, Blocks.STONE.defaultBlockState());
        check("hub: a crater and a scar stop at its far corner", !breakable && !set && level.getBlockState(corner) == before,
                "breakable " + breakable + ", Scars.set " + set + " at " + corner.toShortString());
    }

    // ---- where things are centred ----------------------------------------------------------

    private static final String[] KINDS = {"star (Cataclysms.away)", "cone", "shield", "quake", "tornado", "hub quake", "hub tornado"};

    private void sitePick(final ServerLevel level, final int i) {
        final RandomSource rnd = RandomSource.create(4242L + i);
        // a star: any spot round S that away() lets through is outside the shelter and the 48 it keeps
        final double a = rnd.nextDouble() * Math.PI * 2, d = rnd.nextDouble() * 220;
        final BlockPos ground = Cataclysms.surface(level, SX + Math.cos(a) * d, SZ + Math.sin(a) * d);
        if (Cataclysms.away(level, ground)) note(0, ground.getX(), ground.getZ(), r + 48);
        fake.setPos(SX + 0.5, y0, SZ + 0.5);
        final Volcano v = Volcano.get(level);
        final BlockPos cone = v.siteFor(level, fake, RandomSource.create(7000L + i), Volcano.Shape.CONE);
        if (cone != null) note(1, cone.getX(), cone.getZ(), r + Volcano.footReach(Volcano.Shape.CONE, 0, 0));
        final BlockPos shield = v.siteFor(level, fake, RandomSource.create(8000L + i), Volcano.Shape.SHIELD);
        if (shield != null) note(2, shield.getX(), shield.getZ(), r + Volcano.footReach(Volcano.Shape.SHIELD, 0, 0));
        final Vec3 quake = Weather.quakeSite(level, fake, RandomSource.create(9000L + i));
        if (quake != null) note(3, (int) Math.floor(quake.x), (int) Math.floor(quake.z), r + Weather.SITE_KEEP);
        final Vec3 storm = Weather.tornadoSite(level, fake, RandomSource.create(10000L + i));
        if (storm != null) note(4, (int) Math.floor(storm.x), (int) Math.floor(storm.z), r + Weather.SITE_KEEP);
        if (HubZone.present() && i % 2 == 0) {
            // and from Lovkar Hub's far corners: nothing comes into its buffered box
            final int[] c = new int[][]{{HUB[0], HUB[1]}, {HUB[2], HUB[3]}, {HUB[0], HUB[3]}, {HUB[2], HUB[1]}}[(i / 2) % 4];
            fake.setPos(c[0] + 0.5, y0, c[1] + 0.5);
            final Vec3 hq = Weather.quakeSite(level, fake, RandomSource.create(11000L + i));
            if (hq != null) hubNote(level, 5, hq);
            final Vec3 ht = Weather.tornadoSite(level, fake, RandomSource.create(12000L + i));
            if (ht != null) hubNote(level, 6, ht);
            fake.setPos(SX + 0.5, y0, SZ + 0.5);
        }
    }

    private void note(final int kind, final int x, final int z, final int keep) {
        found[kind]++;
        final double dist = Math.sqrt((double) (x - SX) * (x - SX) + (double) (z - SZ) * (z - SZ));
        closest[kind] = Math.min(closest[kind], dist);
        if ((long) (x - SX) * (x - SX) + (long) (z - SZ) * (z - SZ) < (long) keep * keep) inside[kind]++;
    }

    private void hubNote(final ServerLevel level, final int kind, final Vec3 at) {
        found[kind]++;
        final int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
        final int b = WakingConfig.colonyBuffer();
        final double dx = Math.max(0, Math.max(HUB[0] - b - x, x - HUB[2] - b));
        final double dz = Math.max(0, Math.max(HUB[1] - b - z, z - HUB[3] - b));
        closest[kind] = Math.min(closest[kind], Math.hypot(dx, dz));
        if (Sanctuary.sheltered(level, x, z, 0)) inside[kind]++;
    }

    private void sitesDone() {
        final int[] keep = {r + 48, r + Volcano.footReach(Volcano.Shape.CONE, 0, 0), r + Volcano.footReach(Volcano.Shape.SHIELD, 0, 0),
                r + Weather.SITE_KEEP, r + Weather.SITE_KEEP};
        for (int k = 0; k < 5; k++) {
            check("sites: " + KINDS[k] + " is never centred so that its reach comes in", inside[k] == 0 && found[k] >= 1,
                    PICKS + " asked: " + found[k] + " sites, " + inside[k] + " within " + keep[k] + " of S, closest " + round(closest[k]));
        }
        if (HubZone.present()) {
            for (int k = 5; k < 7; k++) {
                check("hub: " + KINDS[k] + " sites near its corners stay out of its buffered box", inside[k] == 0,
                        found[k] + " sites, " + inside[k] + " inside, closest " + round(closest[k]) + " from the buffered box");
            }
        }
    }

    // ---- lava --------------------------------------------------------------------------------

    private BlockPos flatSource;
    private BlockPos rampSource;
    private BlockPos farSource;

    private void flowSetUp(final ServerLevel level) {
        // on flat ground, two blocks outside the edge due west: a flow of three would reach one block in
        flatSource = new BlockPos(SX - (r + 2), y0, SZ);
        level.setBlock(flatSource, Blocks.LAVA.defaultBlockState(), 3);
        // a stone stair falling east, into the shelter, its last step inside; a source on its top
        final int z = SZ - 20;
        for (int k = 0; k <= 6; k++) {
            final int x = SX - 66 + k;
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = y0; y <= y0 + 5 - k; y++) level.setBlock(new BlockPos(x, y, z + dz), Blocks.STONE.defaultBlockState(), 3);
            }
        }
        rampSource = new BlockPos(SX - 66, y0 + 6, z);
        level.setBlock(rampSource, Blocks.LAVA.defaultBlockState(), 3);
        farSource = new BlockPos(SX - (r + 60), y0, SZ + 30);
        level.setBlock(farSource, Blocks.LAVA.defaultBlockState(), 3);
        LOG.info(TAG + "lava: a source at {}, one on a stair into the shelter at {}, a control at {}",
                flatSource.toShortString(), rampSource.toShortString(), farSource.toShortString());
    }

    private void flowCheck(final ServerLevel level) {
        int in = 0, outside = 0;
        for (int x = SX - r - 8; x <= SX - r + 20; x++) {
            for (int z = SZ - 40; z <= SZ + 20; z++) {
                for (int y = y0 - 1; y <= y0 + 8; y++) {
                    if (!level.getBlockState(new BlockPos(x, y, z)).is(Blocks.LAVA)) continue;
                    if (inside(x, z)) in++;
                    else outside++;
                }
            }
        }
        int far = 0;
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (level.getBlockState(farSource.offset(dx, 0, dz)).is(Blocks.LAVA)) far++;
            }
        }
        check("flow: lava from outside does not run into the shelter, on the flat or down a stair", in == 0 && outside > 2,
                "lava inside " + in + ", outside the edge " + outside);
        check("flow: a source far off spreads", far > 1, far + " lava blocks round it");
    }

    // ---- bombs ---------------------------------------------------------------------------------

    private void bombSetUp(final ServerLevel level) {
        for (int k = -1; k <= 1; k++) targets.add(villagerAt(level, SX + 4 * k, SZ - (r - 12)));
    }

    private void bombThrow(final ServerLevel level) {
        waitingBefore = BombLava.get(level).waiting();
        final double startZ = SZ - (r + 30) + 0.5;
        final double vz = aim(startZ, SZ - (r - 12) + 0.5, y0 + 20);
        for (int k = -1; k <= 1; k++) {
            final MeteorEntity bomb = WakingWorld.METEOR.get().create(level);
            bomb.hurl(new Vec3(SX + 4 * k + 0.5, y0 + 20, startZ), new Vec3(0, 0.6, vz));
            level.addFreshEntity(bomb);
        }
        // the control: the same throw away from the shelter
        final MeteorEntity control = WakingWorld.METEOR.get().create(level);
        control.hurl(new Vec3(SX + 40.5, y0 + 20, startZ), new Vec3(0, 0.6, -vz));
        level.addFreshEntity(control);
        controlLanding = new BlockPos(SX + 40, y0, (int) Math.floor(startZ - (SZ - (r - 12) + 0.5 - startZ)));
        LOG.info(TAG + "four molten bombs: three aimed {} blocks into the shelter (speed {}), one away from it", 12, round(vz));
    }

    /** The forward speed that brings a molten bomb thrown at 0.6 up from {@code fromY} down to the ground at {@code toZ}. */
    private double aim(final double fromZ, final double toZ, final double fromY) {
        double best = 0.5, err = Double.MAX_VALUE;
        for (double vz = 0.05; vz < 3.0; vz += 0.01) {
            double z = fromZ, y = fromY, vy = 0.6, v = vz;
            for (int t = 0; t < 600 && y > y0; t++) {
                z += v;
                y += vy;
                v *= 0.99;
                vy = vy * 0.99 - 0.055;
            }
            final double e = Math.abs(z - toZ);
            if (e < err) {
                err = e;
                best = vz;
            }
        }
        return best;
    }

    private void bombCheck(final ServerLevel level) {
        int in = 0;
        for (int x = SX - 20; x <= SX + 20; x++) {
            for (int z = SZ - r - 4; z <= SZ - r + 30; z++) {
                if (!inside(x, z)) continue;
                for (int y = y0 - 2; y <= y0 + 4; y++) if (level.getBlockState(new BlockPos(x, y, z)).is(Blocks.LAVA)) in++;
            }
        }
        int hurt = 0;
        for (final Villager v : targets) {
            if (!v.isAlive() || v.getHealth() < v.getMaxHealth() || v.getRemainingFireTicks() > 0) hurt++;
        }
        int controlLava = 0;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -12; dz <= 12; dz++) {
                for (int y = y0 - 2; y <= y0 + 3; y++) {
                    if (level.getBlockState(controlLanding.offset(dx, y - y0, dz)).is(Blocks.LAVA)) controlLava++;
                }
            }
        }
        final int remembered = BombLava.get(level).waiting() - waitingBefore;
        check("bombs: molten bombs aimed into the shelter leave no lava and hurt nobody there", in == 0 && hurt == 0,
                "lava inside " + in + ", villagers under them hurt " + hurt + " of " + targets.size());
        check("bombs: the same bomb thrown away from it pours lava, and it is remembered to cool", controlLava > 0 && remembered > 0,
                "lava round " + controlLanding.toShortString() + ": " + controlLava + ", newly remembered " + remembered);
        for (final Villager v : targets) v.discard();
    }

    // ---- the Blood Moon ----------------------------------------------------------------------

    private void bloodMoon(final ServerLevel level) {
        level.setDayTime(18000);                                       // the night's mobs do not burn while they are watched
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);   // nor go out as a peaceful world's monsters do
        final Vec3 s = new Vec3(SX + 0.5, y0, SZ + 0.5);
        fake.setPos(s.x, s.y, s.z);
        final int atS = BloodMoon.siege(level, s, fake, 6, RandomSource.create(1));
        // the two refusals on their own: somebody standing just inside, besieged from just outside; and a
        // siege round a point just inside, whose ring of spots reaches well outside
        fake.setPos(SX + r - 5 + 0.5, y0, SZ + 0.5);
        final int ofInside = BloodMoon.siege(level, new Vec3(SX + r + 30.5, y0, SZ + 0.5), fake, 6, RandomSource.create(3));
        final int roundInside = BloodMoon.siege(level, new Vec3(SX + r - 5 + 0.5, y0, SZ + 0.5), null, 6, RandomSource.create(4));
        fake.setPos(s.x, s.y, s.z);
        final Vec3 far = new Vec3(SX + 88.5, y0, SZ + 88.5);           // r + 60 out, on the diagonal
        final int farMade = BloodMoon.siege(level, far, null, 6, RandomSource.create(2));
        int tagged = 0, taggedInside = 0;
        for (final Mob m : level.getEntitiesOfClass(Mob.class, new AABB(s, s).inflate(220), m -> m.getTags().contains(BloodMoon.TAG))) {
            tagged++;
            if (inside(m.getBlockX(), m.getBlockZ())) taggedInside++;
        }
        check("bloodmoon: no siege of somebody in the shelter, one further out puts nobody inside",
                atS == 0 && ofInside == 0 && roundInside == 0 && farMade > 0 && taggedInside == 0,
                "siege at S " + atS + ", of somebody just inside " + ofInside + ", round a point just inside " + roundInside + ", " + (r + 60) + " out " + farMade + "; the night's mobs " + tagged + ", inside " + taggedInside);

        // a mob of the night may not take somebody in the shelter for its target
        night = EntityType.ZOMBIE.create(level);
        night.moveTo(far.x + 4, y0, far.z, 0, 0);
        night.setPersistenceRequired();
        level.addFreshEntity(night);
        BloodMoon.enlist(night);
        stayer = EntityType.ZOMBIE.create(level);
        stayer.moveTo(far.x - 4, y0, far.z, 0, 0);
        stayer.setPersistenceRequired();
        stayer.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
        level.addFreshEntity(stayer);
        BloodMoon.enlist(stayer);
        night.setTarget(fake);
        final boolean refused = night.getTarget() != fake;
        fake.setPos(far.x, far.y, far.z);
        night.setTarget(fake);
        final boolean taken = night.getTarget() == fake;
        night.setTarget(null);
        fake.setPos(s.x, s.y, s.z);
        check("bloodmoon: a night's mob cannot take somebody inside for its target, outside it can", refused && taken,
                "inside refused " + refused + ", outside taken " + taken);

        // and one that walks in while the moon is up goes out
        BloodMoon.force(level, true);
        night.teleportTo(SX + 5.5, y0, SZ + 5.5);
    }

    // ---- helpers -------------------------------------------------------------------------------

    /** Inside the spawn shelter, measured as the mod measures it: block to block across the ground. */
    private boolean inside(final int x, final int z) {
        final long dx = x - SX, dz = z - SZ;
        return dx * dx + dz * dz < (long) r * r;
    }

    /** A villager that stays where it is put, as tools/quakeguard has them: not NoAI, which has no physics. */
    private Villager villagerAt(final ServerLevel level, final int x, final int z) {
        final Villager c = EntityType.VILLAGER.create(level);
        c.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
        c.setPersistenceRequired();
        c.setPos(x + 0.5, y0 + 0.2, z + 0.5);
        level.addFreshEntity(c);
        return c;
    }

    private static double moved(final Villager v, final Vec3 from) {
        if (v.isRemoved()) return 999;
        return Math.hypot(v.getX() - from.x, v.getZ() - from.z);
    }

    private static BlockState[] states(final ServerLevel level, final List<long[]> where) {
        final BlockState[] out = new BlockState[where.size()];
        for (int i = 0; i < out.length; i++) {
            final long[] p = where.get(i);
            out[i] = level.getBlockState(new BlockPos((int) p[0], (int) p[1], (int) p[2]));
        }
        return out;
    }

    private static int changed(final ServerLevel level, final List<long[]> where, final BlockState[] before) {
        final BlockState[] now = states(level, where);
        int n = 0;
        for (int i = 0; i < now.length; i++) if (now[i] != before[i]) n++;
        return n;
    }

    private static String round(final double d) {
        return d == Double.MAX_VALUE ? "none" : String.valueOf(Math.round(d * 10) / 10.0);
    }

    private void next() {
        stage++;
        stageTick = tick;
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
