package me.lovkar.wakingworld.client.fx;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.lovkar.wakingworld.client.TitanSpearClient;
import me.lovkar.wakingworld.client.fx.effects.RiftFx;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * {@code /spearfx <rift|dash|volley|chain|slam|awaken|rite|all> [loop]} and {@code /spearfx stop} (plan 2 section 6.2): plays
 * an effect on this client only, nothing is sent. Each is a made-up {@link SpearFx} at the crosshair (the block or entity hit,
 * else 12 blocks ahead) with a fixed seed, played through {@link SpearFxClient#play} as a preview; {@code rift} is a throw, a
 * rift and its burst and the way home with no spear entity at all. {@code all} plays them one after another, 3 seconds
 * apart; {@code loop} repeats every 3 seconds until {@code /spearfx stop}, a change of level or a disconnect. {@code chain} is a
 * grapple to the block under the crosshair, else a miss. No sounds: those are the server's. The hand and arm animations are not played
 * here (they follow the real use of the spear).
 */
public final class SpearFxCommand {
    private SpearFxCommand() {
    }

    static final String[] EFFECTS = {"rift", "dash", "volley", "chain", "slam", "awaken", "rite"};
    private static final int GAP = 60;
    private static final long SEED = 0x5EA4F0L;
    private static final double AHEAD = 12.0, VOLLEY_PICK = 20.0;
    private static final int RITE_TICKS = 60, CHAIN_HOLD = 24;

    /** What is playing: an effect's name or "all", or null. */
    private static String current;
    private static boolean loop;
    private static int step, wait;
    private static final List<Script> SCRIPTS = new ArrayList<>();

    /** Something a preview still does on later ticks; false once it is over. */
    private interface Script {
        boolean tick();
    }

    static void register(RegisterClientCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("spearfx");
        root.then(Commands.literal("stop").executes(ctx -> {
            stop();
            ctx.getSource().sendSuccess(() -> Component.translatable("commands.wakingworld.spearfx.stopped"), false);
            return 1;
        }));
        List<String> names = new ArrayList<>(List.of(EFFECTS));
        names.add("all");
        for (String name : names) {
            root.then(Commands.literal(name)
                    .executes(ctx -> start(ctx.getSource(), name, false))
                    .then(Commands.literal("loop").executes(ctx -> start(ctx.getSource(), name, true))));
        }
        d.register(root);
    }

    private static int start(CommandSourceStack source, String name, boolean repeat) {
        if (Minecraft.getInstance().player == null) return 0;
        stop();
        current = name;
        loop = repeat;
        step = 0;
        wait = GAP;
        play(name.equals("all") ? EFFECTS[0] : name);
        if (!repeat && !name.equals("all")) current = null;
        String key = repeat ? "commands.wakingworld.spearfx.looping" : "commands.wakingworld.spearfx.playing";
        source.sendSuccess(() -> Component.translatable(key, name), false);
        return 1;
    }

    /** Stops whatever is playing or still scripted. */
    static void stop() {
        current = null;
        loop = false;
        SCRIPTS.clear();
    }

    /** One client tick (from the engine, not while paused): the scripts, then the next effect when it is due. */
    static void tick() {
        SCRIPTS.removeIf(s -> !s.tick());
        if (current == null || --wait > 0) return;
        wait = GAP;
        if (current.equals("all")) {
            step++;
            if (step >= EFFECTS.length) {
                if (!loop) {
                    current = null;
                    return;
                }
                step = 0;
            }
            play(EFFECTS[step]);
        } else {
            play(current);
        }
    }

    // ---- the made-up packets ---------------------------------------------------------------------------------------

    private static void play(String name) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        Vec3 target = crosshair(mc, p);
        Vec3 hand = TitanSpearClient.hand(p, 1.0F);
        int id = p.getId();
        switch (name) {
            case "rift" -> rift(p, hand, target);
            case "dash" -> {
                // the plan's start is the middle of the body, as the server sends it
                Vec3 start = p.position().add(0.0, p.getBbHeight() * 0.5, 0.0);
                Vec3 to = new Vec3(target.x, Math.max(target.y, start.y), target.z).subtract(start);
                double len = Math.min(to.length(), SpearMotion.DASH_RANGE);
                Vec3 end = len < 1.0E-3 ? start : start.add(to.normalize().scale(len));
                SpearFxClient.play(SpearFx.of(SpearFx.DASH, id, start, end, SEED), true);
            }
            case "volley" -> SpearFxClient.play(volley(mc, p, hand, target), true);
            case "chain" -> {
                int hookTick = Math.max(1, (int) Math.ceil(hand.distanceTo(target) / SpearMotion.CHAIN_SPEED));
                // a block under the crosshair is grappled to (hold it a second), anything else is a miss
                boolean grapple = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK;
                int mode = grapple ? 2 : 3;
                SpearFxClient.play(new SpearFx(SpearFx.CHAIN_THROW, id, hand, target, new int[]{mode, -1, 0}, new int[]{hookTick}, SEED), true);
                later(hookTick + (grapple ? CHAIN_HOLD : SpearMotion.MISS_RETRACT + 2),
                        () -> SpearFxClient.play(SpearFx.of(SpearFx.CHAIN_END, id, target, target, SEED), true));
            }
            case "slam" -> {
                SpearFxClient.play(SpearFx.of(SpearFx.SLAM_START, id, p.position(), p.position(), SEED), true);
                later(SpearMotion.SLAM_DIVE_START + 3, () -> SpearFxClient.play(SpearFx.of(SpearFx.SLAM_IMPACT, id, target,
                        new Vec3(SpearMotion.SLAM_RADIUS, 3.0, 12.0), SEED), true));
            }
            case "awaken" -> SpearFxClient.play(SpearFx.of(SpearFx.AWAKEN, -1, target, new Vec3(2.0, Ability.RIFT.accent(), 1.0), SEED), true);
            case "rite" -> {
                SpearFxClient.play(new SpearFx(SpearFx.RITE_START, id, p.position(), target, new int[]{-1}, new int[]{RITE_TICKS}, SEED), true);
                later(RITE_TICKS, () -> SpearFxClient.play(new SpearFx(SpearFx.RITE_END, id, target, p.position(), new int[0], new int[]{1}, SEED), true));
            }
            default -> {
            }
        }
    }

    /** The block or entity under the crosshair, else 12 blocks ahead of the eye. */
    private static Vec3 crosshair(Minecraft mc, LocalPlayer p) {
        HitResult hit = mc.hitResult;
        if (hit != null && hit.getType() != HitResult.Type.MISS) return hit.getLocation();
        return p.getEyePosition().add(p.getLookAngle().scale(AHEAD));
    }

    /** A volley at up to five living things within 20 blocks of the crosshair (none: all five fizzle). */
    private static SpearFx volley(Minecraft mc, LocalPlayer p, Vec3 tip, Vec3 target) {
        List<LivingEntity> near = mc.level.getEntitiesOfClass(LivingEntity.class, new AABB(target, target).inflate(VOLLEY_PICK),
                e -> e != p && e.isAlive() && e.distanceToSqr(target) <= VOLLEY_PICK * VOLLEY_PICK);
        near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(target)));
        if (near.size() > SpearMotion.SHARDS) near = near.subList(0, SpearMotion.SHARDS);
        int[] pick = SpearMotion.assign(SpearMotion.SHARDS, near.size());
        int[] ids = new int[SpearMotion.SHARDS], ticks = new int[SpearMotion.SHARDS];
        for (int s = 0; s < SpearMotion.SHARDS; s++) {
            int wave = SpearMotion.waveTick(s);
            if (pick[s] >= 0) {
                LivingEntity e = near.get(pick[s]);
                ids[s] = e.getId();
                ticks[s] = SpearMotion.hitTick(wave, tip.distanceTo(SpearSkills.aimPoint(e, tip)));
            } else {
                ids[s] = -1;
                ticks[s] = SpearMotion.hitTick(wave, SpearMotion.FIZZLE_RANGE);
            }
        }
        return new SpearFx(SpearFx.VOLLEY, p.getId(), tip, tip.add(p.getLookAngle().scale(SpearMotion.VOLLEY_RANGE)), ids, ticks, SEED);
    }

    private static void later(int ticks, Runnable then) {
        int[] left = {ticks};
        SCRIPTS.add(() -> {
            if (--left[0] > 0) return true;
            then.run();
            return false;
        });
    }

    /** A throw from the hand to the crosshair, the rift and its burst, and the way home - with no spear entity. */
    private static void rift(LocalPlayer p, Vec3 from, Vec3 target) {
        RiftFx fx = SpearFxClient.previewRift(SEED, target, from);
        if (fx == null) return;
        int flight = Math.max(1, (int) Math.ceil(from.distanceTo(target) / ThrownTitanSpear.SPEED));
        Vec3 hover = target.add(0.0, ThrownTitanSpear.HOVER, 0.0);
        int riftEnd = ThrownTitanSpear.riftTicks(false) + ThrownTitanSpear.RISE_TICKS;
        int[] t = {0};
        SCRIPTS.add(() -> {
            if (!SpearFxClient.live().contains(fx)) return false;
            int now = t[0]++;
            if (now < flight) {
                fx.observe(ThrownTitanSpear.State.FLYING, 0, target, from.lerp(target, (now + 1) / (double) flight));
                return true;
            }
            int rt = now - flight;
            if (rt < riftEnd) {
                Vec3 at = rt < ThrownTitanSpear.OPEN_TICKS ? target.lerp(hover, (rt + 1) / (double) ThrownTitanSpear.OPEN_TICKS) : hover;
                fx.observe(ThrownTitanSpear.State.RIFT, rt, target, at);
                return true;
            }
            Vec3 home = p.getEyePosition().subtract(0.0, 0.4, 0.0);
            int back = Math.max(4, (int) Math.ceil(hover.distanceTo(home) / ThrownTitanSpear.RETURN_SPEED));
            int k = rt - riftEnd;
            if (k >= back) return false;
            fx.observe(ThrownTitanSpear.State.RETURNING, rt, target, hover.lerp(home, (k + 1) / (double) back));
            return true;
        });
    }
}
