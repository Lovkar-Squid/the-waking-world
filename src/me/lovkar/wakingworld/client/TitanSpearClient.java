package me.lovkar.wakingworld.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The client's half of the Titan's Void Spear (plan 3.4 and 3.5, and the looping sounds of section 4): the first-person
 * wind-up and the FOV tightening, the idle and charge particles, the charge and ready sounds, and, once a tick for every
 * spear in the air, its trail, the rift's swirl and the two sound instances bound to the entity - the flight loop and
 * the rift hum. All of it only reads the synced stack, state and rift tick: a hollow copy never gets a wind-up, a
 * charge sound or charge particles, because the server will refuse that throw (plan 2.3).
 *
 * <p>Client-only effects skip spawning when the particle setting is Minimal.</p>
 */
public final class TitanSpearClient {
    private TitanSpearClient() {
    }

    /** Ticks held before the throw counts (the item's own {@link TitanSpearItem#MIN_CHARGE}). */
    private static final int FULL = TitanSpearItem.MIN_CHARGE;
    /** The hum fades over this many ticks, and starts to fade this many ticks before the burst. */
    static final int HUM_FADE = 3;

    private static final int VIOLET = 0xB266FF;
    private static final int TRAIL = 0x8A3CFF;
    private static final int SWIRL = 0x6A2BD9;

    public static void register(IEventBus modBus) {
        modBus.addListener(TitanSpearClient::registerExtensions);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::clientTick);
        NeoForge.EVENT_BUS.addListener(TitanSpearClient::computeFov);
        me.lovkar.wakingworld.client.spear.SpearMotionClient.register();
        me.lovkar.wakingworld.client.spear.SpearFallbackFx.register();
    }

    /**
     * A spear effect from the server (plan 2 section 2.4), routed here from {@code ClientHooks.spearFx}. The holder's own client
     * played his Dash and his Slam at once, so it ignores their start packets; a volley and a chain are played for everyone, the
     * holder too (only the server knows who the shards are for and what the ray found); a slam's impact is felt by everyone within
     * 16 blocks. An ABORT only ever comes to the holder. The hand-over rite is seen by everyone near, both players too. The kinds of the
     * other abilities are theirs to add.
     */
    public static void fx(SpearFx fx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        switch (fx.kind()) {
            case SpearFx.DASH -> {
                if (fx.entityId() != mc.player.getId()) me.lovkar.wakingworld.client.spear.SpearFallbackFx.dash(fx.a(), fx.b(), fx.seed(), false);
            }
            case SpearFx.VOLLEY -> me.lovkar.wakingworld.client.spear.SpearFallbackFx.volley(fx);
            // the chain's packet is for the holder too: it says what the ray found, so that he is moved at the hook tick
            case SpearFx.CHAIN_THROW -> {
                me.lovkar.wakingworld.client.spear.SpearFallbackFx.chain(fx);
                if (fx.entityId() == mc.player.getId()) me.lovkar.wakingworld.client.spear.SpearMotionClient.chainThrown(fx);
            }
            case SpearFx.CHAIN_END -> {
                me.lovkar.wakingworld.client.spear.SpearFallbackFx.chainEnd(fx);
                if (fx.entityId() == mc.player.getId()) me.lovkar.wakingworld.client.spear.SpearMotionClient.chainEnd();
            }
            case SpearFx.SLAM_START -> {
                if (fx.entityId() != mc.player.getId()) me.lovkar.wakingworld.client.spear.SpearFallbackFx.slam(fx.entityId(), fx.seed(), false);
            }
            case SpearFx.SLAM_IMPACT -> {
                me.lovkar.wakingworld.client.spear.SpearFallbackFx.slamImpact(fx);
                if (fx.entityId() == mc.player.getId()) me.lovkar.wakingworld.client.spear.SpearMotionClient.slamImpact();
                ScreenShake.impact(fx.a(), 4.0F, 16.0);
            }
            case SpearFx.RITE_START -> me.lovkar.wakingworld.client.spear.SpearFallbackFx.rite(fx);
            case SpearFx.RITE_END -> me.lovkar.wakingworld.client.spear.SpearFallbackFx.riteEnd(fx);
            case SpearFx.ABORT -> me.lovkar.wakingworld.client.spear.SpearMotionClient.abort();
            default -> {
            }
        }
    }

    /** A working spear (the client judges "hollow" only from the synced state component). */
    private static boolean working(ItemStack stack) {
        return stack.getItem() instanceof TitanSpearItem && !TitanSpearItem.hollow(stack);
    }

    private static boolean winding(Player player) {
        return player.isUsingItem() && working(player.getUseItem());
    }

    private static boolean particlesOn() {
        return Minecraft.getInstance().options.particles().get() != ParticleStatus.MINIMAL;
    }

    private static float easeOutCubic(float t) {
        float u = 1.0F - t;
        return 1.0F - u * u * u;
    }

    // ---- first person: the pull-back (plan 3.4) -------------------------------------------------------------

    private static void registerExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            /** Pushes the pull-back on the pose stack and returns false, so vanilla's own hand transform (the spear pose, equip, swing) runs on top. */
            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm, ItemStack stack, float partialTick, float equipProcess, float swingProcess) {
                if (winding(player) && player.getUseItem().getItem() == stack.getItem()) windUp(pose, player.getTicksUsingItem() + partialTick);
                return false;
            }
        }, WakingItems.TITAN_SPEAR.get());
    }

    /** Over the first 10 ticks the spear is pulled back (z +0.15, y +0.05, 6 degrees of X), eased out; once charged it trembles. */
    static void windUp(PoseStack pose, float useTicks) {
        float e = easeOutCubic(Math.min(1.0F, useTicks / FULL));
        pose.translate(0.0F, 0.05F * e, 0.15F * e);
        pose.mulPose(Axis.XP.rotationDegrees(-6.0F * e));
        if (useTicks > FULL) {
            double phase = (useTicks - FULL) / 20.0 * Math.PI * 2.0 * 2.0;           // 2 Hz
            pose.translate((float) (0.008 * Math.sin(phase)), (float) (0.008 * Math.sin(phase + 1.3)), 0.0F);
        }
    }

    /** The field of view tightens as the spear is drawn, by as much as the player's own FOV-effects setting allows. */
    private static void computeFov(ComputeFovModifierEvent event) {
        Player player = event.getPlayer();
        if (!winding(player)) return;
        double scale = Minecraft.getInstance().options.fovEffectScale().get();
        float t = Math.min(1.0F, player.getTicksUsingItem() / (float) FULL);
        event.setNewFovModifier(event.getNewFovModifier() * (float) (1.0 - 0.08 * t * scale));
    }

    // ---- in hand: idle and charge (plan 3.5), the charge and ready sounds --------------------------------------

    private static boolean wasWinding, readyDone;

    private static void clientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer me = mc.player;
        if (level == null || me == null) {
            wasWinding = false;
            readyDone = false;
            FX.clear();
            return;
        }
        // the sounds in an entry hold its spear, so the weak keys alone would never let go (and a spear holds its level)
        FX.keySet().removeIf(e -> e.isRemoved() || e.level() != level);
        if (mc.isPaused()) return;                                               // the game time stands still: nothing would stop the idle embers piling up
        // the sounds are the local player's own: the charge at the start of the hold, the chime at full charge
        if (winding(me)) {
            if (!wasWinding) {
                level.playLocalSound(me.getX(), me.getY(), me.getZ(), WakingSounds.SPEAR_CHARGE.get(), SoundSource.PLAYERS, 0.9F, 1.0F, false);
                readyDone = false;
            }
            if (!readyDone && me.getTicksUsingItem() >= FULL) {
                readyDone = true;
                level.playLocalSound(me.getX(), me.getY(), me.getZ(), WakingSounds.SPEAR_READY.get(), SoundSource.PLAYERS, 0.6F, 1.0F, false);
                if (particlesOn()) {
                    Vec3 at = hand(me, 1.0F);
                    level.addParticle(WakingParticles.ring(VIOLET, 0.25F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
                }
            }
            wasWinding = true;
        } else {
            wasWinding = false;
            readyDone = false;
        }
        if (!particlesOn()) return;
        RandomSource rand = level.random;
        for (Player player : level.players()) {
            if (player.isSpectator() || player.isInvisible()) continue;
            if (winding(player)) {
                // two embers spiralling the blade, 0.25 out, half a radian a tick
                Vec3 base = hand(player, 1.0F).add(0.0, 0.55, 0.0);
                float t = player.getTicksUsingItem();
                for (int i = 0; i < 2; i++) {
                    double a = t * 0.5 + i * Math.PI;
                    double h = ((t * 0.08 + i * 0.5) % 1.0 - 0.5) * 0.9;
                    level.addParticle(WakingParticles.ember(VIOLET, 0.35F), base.x + Math.cos(a) * 0.25, base.y + h, base.z + Math.sin(a) * 0.25, 0.0, 0.01, 0.0);
                }
            } else if (!player.isUsingItem() && working(player.getMainHandItem()) && (level.getGameTime() + player.getId()) % 10 == 0) {
                // idle: one ember every ten ticks at a random point along the blade
                Vec3 at = hand(player, 1.0F).add(0.0, 0.2 + rand.nextDouble() * 0.9, 0.0);
                level.addParticle(WakingParticles.ember(VIOLET, 0.35F), at.x, at.y, at.z, 0.0, 0.01, 0.0);
            }
        }
    }

    /** Where the spear is held: in first person a point 0.6 forward and 0.3 right of the eye, otherwise by the hand. */
    private static Vec3 hand(Player player, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.player && mc.options.getCameraType().isFirstPerson()) {
            Vec3 look = player.getViewVector(partialTick);
            Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
            right = right.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
            return player.getEyePosition(partialTick).add(look.scale(0.6)).add(right.scale(0.3)).add(0.0, -0.3, 0.0);
        }
        double yaw = Math.toRadians(player.yBodyRot);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        return player.position().add(0.0, 0.95, 0.0).add(forward.scale(0.3)).add(right.scale(0.4));
    }

    // ---- the spear in the air --------------------------------------------------------------------------------

    /** What the client remembers of one spear: its sounds, the last rim it drew, where the rift's opening drop began. */
    private static final class Fx {
        FlightLoop loop;
        RiftHum hum;
        boolean humStarted;
        int lastRing = -1;
        Vec3 from;
        boolean fromChecked;
        /** The tumble angle at which the return's ease to point-first began, or -1 before it. */
        float easeFrom = -1.0F;
    }

    private static final Map<Entity, Fx> FX = new WeakHashMap<>();

    /** Once a client tick per spear (through {@code ClientHooks.spearFlight}): the sound loops, the trail and the rift swirl. */
    public static void tick(ThrownTitanSpear spear) {
        Minecraft mc = Minecraft.getInstance();
        if (!(spear.level() instanceof ClientLevel level)) return;
        Fx fx = FX.computeIfAbsent(spear, k -> new Fx());
        ThrownTitanSpear.State state = spear.state();
        int rt = spear.riftTick();

        // the flight loop plays out and back, not while it hangs in the rift or lies on the ground
        if (state != ThrownTitanSpear.State.RIFT && state != ThrownTitanSpear.State.LYING && (fx.loop == null || fx.loop.isStopped())) {
            fx.loop = new FlightLoop(spear);
            mc.getSoundManager().play(fx.loop);
        }
        // the hum covers the pull (from tick 6) and is gone before the burst
        if (state == ThrownTitanSpear.State.RIFT && !fx.humStarted && rt >= ThrownTitanSpear.OPEN_TICKS && rt < ThrownTitanSpear.RIFT_TICKS - HUM_FADE) {
            fx.humStarted = true;
            fx.hum = new RiftHum(spear);
            mc.getSoundManager().play(fx.hum);
        }
        // where the opening drop began: the impact point itself when the client saw the rift open (rift tick 0, the usual
        // case), else worked out from the first position seen while it is still dropping
        if (state == ThrownTitanSpear.State.RIFT && !fx.fromChecked) {
            fx.fromChecked = true;
            if (rt == 0) {
                fx.from = spear.position();
            } else if (rt < ThrownTitanSpear.OPEN_TICKS) {
                double s = rt / (double) ThrownTitanSpear.OPEN_TICKS;
                Vec3 hover = spear.centre().add(0.0, ThrownTitanSpear.HOVER, 0.0);
                Vec3 from = spear.position().subtract(hover.scale(s)).scale(1.0 / (1.0 - s));
                if (from.distanceToSqr(hover) < 100.0 * 100.0) fx.from = from;
            }
        }
        if (!particlesOn()) return;
        RandomSource rand = level.random;
        switch (state) {
            case FLYING, RETURNING -> trail(level, spear, rand, state == ThrownTitanSpear.State.RETURNING);
            case RIFT -> {
                if (rt < ThrownTitanSpear.RIFT_TICKS) swirl(level, spear, fx, rt, rand);
            }
            case LYING -> {
                // a spear on the ground is still: no trail and no swirl
            }
        }
    }

    /** The dark smear that makes it void: ink, violet embers and a little reverse portal at the tail, half as much on the way home. */
    private static void trail(ClientLevel level, ThrownTitanSpear spear, RandomSource rand, boolean returning) {
        Vec3 motion = returning ? new Vec3(spear.getX() - spear.xo, spear.getY() - spear.yo, spear.getZ() - spear.zo) : spear.getDeltaMovement();
        if (motion.lengthSqr() < 1.0E-4) return;
        Vec3 tail = spear.position().subtract(motion.normalize().scale(1.2));
        int tick = spear.tickCount;
        if (!returning || tick % 2 == 0) level.addParticle(ParticleTypes.SQUID_INK, tail.x, tail.y, tail.z, jitter(rand, 0.01), jitter(rand, 0.01), jitter(rand, 0.01));
        for (int i = 0; i < (returning ? 1 : 2); i++) {
            level.addParticle(WakingParticles.ember(TRAIL, 0.5F), tail.x, tail.y, tail.z, jitter(rand, 0.03), jitter(rand, 0.03), jitter(rand, 0.03));
        }
        if (tick % (returning ? 4 : 2) == 0) level.addParticle(ParticleTypes.REVERSE_PORTAL, tail.x, tail.y, tail.z, jitter(rand, 0.05), jitter(rand, 0.05), jitter(rand, 0.05));
    }

    /**
     * The rift: three spiral arms of ink and violet ember thrown in from 6.5 blocks (tangent 0.18, inward 0.12, the angle
     * turning 0.35 a tick), a dark core rising from the centre, and every 10 ticks a ring for its rim.
     */
    private static void swirl(ClientLevel level, ThrownTitanSpear spear, Fx fx, int rt, RandomSource rand) {
        Vec3 c = spear.centre();
        for (int arm = 0; arm < 3; arm++) {
            double base = arm * Math.PI * 2.0 / 3.0 + 0.35 * spear.tickCount;
            for (int i = 0; i < 4; i++) {
                double a = base + jitter(rand, 0.12);
                double r = 6.5 + jitter(rand, 0.5);
                double cos = Math.cos(a), sin = Math.sin(a);
                double vx = -sin * 0.18 - cos * 0.12, vz = cos * 0.18 - sin * 0.12;
                ParticleOptions p = i % 2 == 0 ? ParticleTypes.SQUID_INK : WakingParticles.ember(SWIRL, 0.6F);
                level.addParticle(p, c.x + cos * r, c.y + jitter(rand, 0.4), c.z + sin * r, vx, jitter(rand, 0.01), vz);
            }
        }
        for (int i = 0; i < 2; i++) level.addParticle(ParticleTypes.SQUID_INK, c.x + jitter(rand, 0.15), c.y, c.z + jitter(rand, 0.15), 0.0, 0.04 + rand.nextDouble() * 0.04, 0.0);
        level.addParticle(ParticleTypes.REVERSE_PORTAL, c.x + jitter(rand, 0.15), c.y, c.z + jitter(rand, 0.15), 0.0, 0.05 + rand.nextDouble() * 0.05, 0.0);
        if (rt % 10 == 0 && rt != fx.lastRing) {
            fx.lastRing = rt;
            level.addParticle(WakingParticles.ring(SWIRL, 2.2F), c.x, c.y, c.z, 0.0, 0.0, 0.0);
        }
    }

    private static double jitter(RandomSource rand, double amount) {
        return (rand.nextDouble() * 2.0 - 1.0) * amount;
    }

    /**
     * How far the renderer shifts the spear to ease its opening drop (ticks 0-5) out, relative to where the entity is
     * drawn, or null when there is nothing to do (the drop is over, or its start was never seen).
     */
    static Vec3 openingOffset(ThrownTitanSpear spear, Vec3 drawnAt, float partialTick) {
        Fx fx = FX.get(spear);
        int rt = spear.riftTick();
        // rift tick 0 is the flight's last stretch into the impact point, drawn as it is
        if (fx == null || fx.from == null || rt < 1 || rt > ThrownTitanSpear.OPEN_TICKS) return null;
        Vec3 hover = spear.centre().add(0.0, ThrownTitanSpear.HOVER, 0.0);
        float linear = Mth.clamp((rt - 1 + partialTick) / ThrownTitanSpear.OPEN_TICKS, 0.0F, 1.0F);
        Vec3 eased = fx.from.add(hover.subtract(fx.from).scale(easeOutCubic(linear)));
        return eased.subtract(drawnAt);
    }

    /**
     * The return's tumble angle in degrees: {@code free} (30 a tick) until {@code near} (0 far, 1 in the hand) rises, then
     * an ease forward from where it was to the next whole turn, so it lands point-first. Never a jump: a blend towards the
     * nearest whole turn would flip by up to 180 degrees whenever the tumble passed the half turn during the ease.
     */
    static float tumble(ThrownTitanSpear spear, float free, float near) {
        Fx fx = FX.get(spear);
        if (fx == null || (fx.easeFrom < 0.0F && near <= 0.0F)) return free % 360.0F;
        if (fx.easeFrom < 0.0F) fx.easeFrom = free;
        float target = (float) Math.ceil(fx.easeFrom / 360.0F) * 360.0F;
        return (fx.easeFrom + (target - fx.easeFrom) * near) % 360.0F;
    }

    // ---- the sounds bound to the entity ---------------------------------------------------------------------

    private abstract static class Bound extends AbstractTickableSoundInstance {
        final ThrownTitanSpear spear;

        Bound(SoundEvent event, ThrownTitanSpear spear, float volume, float pitch, boolean loop) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.spear = spear;
            this.volume = volume;
            this.pitch = pitch;
            this.looping = loop;
            this.delay = 0;
            this.x = spear.getX();
            this.y = spear.getY();
            this.z = spear.getZ();
        }

        void follow(Vec3 at) {
            this.x = at.x;
            this.y = at.y;
            this.z = at.z;
        }
    }

    /** The flight loop: follows the spear, ends when it is removed, opens its rift or lies down, pitch 0.9 + 0.3 * min(1, speed / 2.5). */
    private static final class FlightLoop extends Bound {
        FlightLoop(ThrownTitanSpear spear) {
            super(WakingSounds.SPEAR_FLIGHT.get(), spear, 0.7F, 0.9F, true);
        }

        @Override
        public void tick() {
            if (spear.isRemoved() || spear.state() == ThrownTitanSpear.State.RIFT || spear.state() == ThrownTitanSpear.State.LYING) {
                this.stop();
                return;
            }
            follow(spear.position());
            double speed = Math.sqrt(Mth.square(spear.getX() - spear.xo) + Mth.square(spear.getY() - spear.yo) + Mth.square(spear.getZ() - spear.zo));
            this.pitch = 0.9F + 0.3F * (float) Math.min(1.0, speed / ThrownTitanSpear.SPEED);
        }
    }

    /**
     * The rift hum: it stops with a three-tick fade when the spear leaves the RIFT state, and starts that fade
     * {@link #HUM_FADE} ticks before the burst, so that it never runs into it.
     */
    private static final class RiftHum extends Bound {
        private int fade = -1;

        RiftHum(ThrownTitanSpear spear) {
            super(WakingSounds.SPEAR_RIFT_HUM.get(), spear, 1.0F, 1.0F, false);
        }

        @Override
        public void tick() {
            if (spear.isRemoved()) {
                this.stop();
                return;
            }
            follow(spear.centre());
            boolean leaving = spear.state() != ThrownTitanSpear.State.RIFT || spear.riftTick() >= ThrownTitanSpear.RIFT_TICKS - HUM_FADE;
            if (leaving && fade < 0) fade = 0;
            if (fade >= 0) {
                fade++;
                this.volume = Math.max(0.0F, 1.0F - fade / (float) HUM_FADE);
                if (fade >= HUM_FADE) this.stop();
            }
        }
    }
}
