package me.lovkar.wakingworld.entity;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearBinding;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.RiftMath;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.EventHooks;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Titan's Void Spear in the air (plan 2.3): it flies like a trident for at most 30 ticks, hits the first thing on
 * its path, hangs point down above the spot as a void rift for 50 ticks, pulls in what is hostile, bursts, and flies
 * home to its thrower along an arc. Three states, each of which saves and loads: FLYING, RIFT and RETURNING.
 *
 * <p>A fourth, LYING (plan 2 section 8.1), is the spear on the ground: a dropped working copy is never an item entity,
 * which hoppers, mobs and collectors would take. It falls, ignores fluids, explosions and pistons, and only its holder
 * takes it - by walking over it after its pickup delay, by right-click or by hitting it. A holder who goes far away gets
 * it back (plan 2 section 8.2): it flies home within 96 blocks, else, and from another dimension, it arrives straight in
 * his inventory.</p>
 *
 * <p>It is a {@link net.minecraft.world.entity.projectile.Projectile} through {@link ThrowableProjectile}, as the
 * mod's thrown mass is: the plain base class has no constructor this code may call.</p>
 *
 * <p>It carries the very stack it was thrown from ({@link TitanSpears#takeForThrow}), and gives that same stack back
 * ({@link TitanSpears#giveBack}) or drops it protected ({@link TitanSpears#dropProtected}); it sets its own stack to
 * EMPTY before it goes, so that the leave handler never counts it as lost. The thrower is found only through
 * {@link #getOwner()}, which caches the object it was given, so that a FakePlayer works too. The server decides
 * everything; the client only draws what the synced stack, state and rift tick say.</p>
 */
public class ThrownTitanSpear extends ThrowableProjectile {
    public enum State {
        FLYING, RIFT, RETURNING, LYING;

        static State of(int ordinal) {
            State[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : FLYING;
        }
    }

    /** One entity the burst hit, for the probe: who, how far (to the nearest point of its box), what it was given. */
    public record BurstHit(UUID id, EntityType<?> type, double distance, float damage, boolean pushed) {
    }

    public static final ResourceKey<DamageType> VOID_RIFT = SpearDamage.VOID_RIFT;

    // ---- the numbers of plan 2.3 ------------------------------------------------------------------------------
    /** Blocks per tick along the look vector. */
    public static final float SPEED = 2.5F;
    public static final double GRAVITY = 0.05;
    public static final double DRAG = 0.99;
    /** The flight's tick limit at the minimum charge (round 3: a charged throw flies longer, see {@link #maxFlight()}). */
    public static final int MAX_FLIGHT = 30;
    public static final float HIT_DAMAGE = 9.0F;
    /** Ticks from the impact to the burst (the normal rift; see {@link #riftTicks(boolean)} for the overcharged one's 60). */
    public static final int RIFT_TICKS = RiftMath.RIFT_TICKS;
    /** Ticks 0-5 are the opening; the pull runs from tick 6 to tick 49. */
    public static final int OPEN_TICKS = 6;
    public static final double HOVER = 1.5;
    public static final double PULL_RADIUS = RiftMath.PULL_RADIUS;
    public static final double HOLD_RADIUS = RiftMath.HOLD_RADIUS;
    public static final double BURST_RADIUS = RiftMath.BURST_RADIUS;
    public static final float BURST_DAMAGE = RiftMath.BURST_DAMAGE;

    /** Ticks from the impact to the burst of a rift that is overcharged (the Void Sigil, round 3 plan 3.7: 60) or not (50). */
    public static int riftTicks(boolean over) {
        return RiftMath.riftTicks(over);
    }

    /** The burst's radius: 5, or 8 overcharged. */
    public static double burstRadius(boolean over) {
        return RiftMath.burstRadius(over);
    }

    /** The pull's radius: 7, or 10 overcharged. */
    public static double pullRadius(boolean over) {
        return RiftMath.pullRadius(over);
    }
    /** The spear rises {@link #HOVER} blocks during these ticks after the burst; the return starts after them. */
    public static final int RISE_TICKS = 4;
    public static final double CATCH_RADIUS = 1.5;
    public static final double RETURN_SPEED = 1.4;
    public static final int RETURN_MIN = 10, RETURN_MAX = 60;
    /** The lying spear's recall distance (round 3 keeps it): beyond it a holder gets it back straight in his inventory. */
    public static final double GONE_DISTANCE = 96.0;
    /** The least a thrown spear (rift or way home) may be from its thrower for the return to start: 96, or the longest throw plus 26 blocks. */
    public static final double THROWN_GONE_MIN = 96.0;

    /** How far the thrower may be from a thrown spear's rift for it to fly home: {@code max(96, spearRiftRangeFull + 26)}. */
    public static double thrownGone() {
        return Math.max(THROWN_GONE_MIN, WakingConfig.spearRiftRangeFull() + 26.0);
    }

    /** The burst is heard through the far cue when it is more than this many blocks from the holder; the cue sits this far from him towards it. */
    public static final double FAR_CUE_DISTANCE = 64.0, FAR_CUE_PLACE = 16.0;
    public static final float FAR_CUE_VOLUME = 0.6F;
    /** The entity event for the burst: the client shakes the camera. */
    public static final byte EVENT_BURST = 80;

    // ---- the lying spear (plan 2 section 8) --------------------------------------------------------------------
    public static final double LYING_GRAVITY = 0.04;
    public static final double LYING_DRAG = 0.98;
    /** The holder takes it when his box, grown by this much, touches the spear's. */
    public static final double PICKUP_REACH = 1.0;
    /** The "hands full" line comes at most this often while he stands on it. */
    public static final int FULL_LINE_GAP = 100;
    /** The holder must be beyond the recall distance this long, and the spear lie this long, before it goes home. */
    public static final int RECALL_AFTER = 100;

    private static final EntityDataAccessor<ItemStack> DATA_ITEM = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_RIFT_TICK = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.INT);
    /** The rift's centre, synced so the client can draw the swirl round the right spot from the first tick (C4). */
    private static final EntityDataAccessor<Vector3f> DATA_CENTRE = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.VECTOR3);
    /** The flight's gravity (round 3: a charged throw falls less), synced so the client's own stepping between updates matches. */
    private static final EntityDataAccessor<Float> DATA_GRAVITY = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.FLOAT);
    /** Whether this throw was overcharged (round 3 plan 3.7): its rift is the big one; the client times its effect by it. */
    private static final EntityDataAccessor<Boolean> DATA_OVER = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.BOOLEAN);

    /** The server's own reference to the stack (the very object that was taken from the hand). */
    private ItemStack held = ItemStack.EMPTY;
    private UUID ownerId;
    private int slot = -1;
    private int age;
    private int riftTick;
    private int returnTicks;
    private Vec3 centre = Vec3.ZERO;
    private Vec3 from = Vec3.ZERO;
    /** The entity this throw's direct hit was refused on (a cancelled impact or a refused hurt): the rift's pull leaves it alone. */
    private int refusedId = -1;
    private final List<BurstHit> burstLog = new ArrayList<>();
    /** LYING: ticks before the holder can take it by walking over it. */
    private int pickupDelay;
    /** LYING: ticks it has lain. */
    private int lyingAge;
    /** LYING: how long its holder has been beyond the recall distance (counted in steps of 20). */
    private int farTicks;
    /** LYING: the lying age of the last "hands full" line, or -1. */
    private int lastFullLine = -1;
    /** LYING: on the ground and not moving; support is checked again every 20 ticks. */
    private boolean settled;
    /** The elements the Rift carries (sigil plan 7), read when it was thrown; saved, so a loaded spear still carries them. */
    private int elements;
    /** This throw's element cast: made at the throw, or again from {@link #elements} after a load (its caps start afresh). */
    private ElementHooks.Cast cast;
    private boolean castTried;
    /** The relics the copy carried when it was thrown (round 3 plan 3.7: bit 0 the Void Sigil, bit 1 the Heart); saved, never synced. */
    private int relics;
    /** The gravity the server steps the flight with (0.05 at the minimum charge) and the flight's tick limit (30); saved. */
    private double gravity = GRAVITY;
    private int maxFlight = MAX_FLIGHT;

    public ThrownTitanSpear(EntityType<? extends ThrownTitanSpear> type, Level level) {
        super(type, level);
    }

    /** A spear thrown by {@code owner} from this stack, which came out of inventory slot {@code slot}. */
    public ThrownTitanSpear(Level level, LivingEntity owner, ItemStack stack, int slot) {
        this(WakingWorld.TITAN_SPEAR.get(), level);
        this.setOwner(owner);
        this.setStack(stack);
        this.slot = slot;
        this.setPos(owner.getX(), owner.getEyeY() - 0.1, owner.getZ());
    }

    /**
     * Spawns a lying spear at {@code at} with this very stack (the caller has done the ledger half, see
     * {@link TitanSpears#layDown}). Over a column with no ground at all it floats in place.
     */
    public static ThrownTitanSpear lying(ServerLevel level, Vec3 at, ItemStack stack, int pickupDelay) {
        ThrownTitanSpear spear = new ThrownTitanSpear(WakingWorld.TITAN_SPEAR.get(), level);
        spear.setStack(stack);
        spear.setState(State.LYING);
        spear.pickupDelay = Math.max(0, pickupDelay);
        spear.moveTo(at.x, at.y, at.z, (spear.getId() * 137.5F) % 360.0F, 0.0F);
        spear.setDeltaMovement(Vec3.ZERO);
        spear.setNoGravity(!TitanSpears.solidBelow(level, at));
        level.addFreshEntity(spear);
        return spear;
    }

    /** The throw's elements, as the item read them from the ledger when it was thrown ({@link ElementHooks#resolve}). */
    public void setCast(ElementHooks.Cast cast) {
        this.cast = cast;
        this.castTried = cast != null;
        this.elements = cast == null ? 0 : cast.mask();
    }

    /** The elements this spear carries (test seam). */
    public int elements() {
        return elements;
    }

    /** The relics this throw carries, as the item read them from the ledger when it was thrown. */
    public int relics() {
        return relics;
    }

    /** Sets the relics this throw carries (the item, at the throw). Not {@code setRelics}: the ledger's {@code setRelics} is the one writer of a copy's relics. */
    public void carryRelics(int relics) {
        this.relics = relics & TitanSpearLedger.RELIC_MASK;
    }

    /**
     * Scales the throw to the charge fraction {@code f} (round 3 plan 3.1): its gravity and its tick limit, for a throw of range
     * {@code spearRiftRangeFull}. The speed is the caller's ({@link SpearMotion#riftSpeed}). 0.05 and 30 at f = 0.
     */
    public void setCharge(float f, double rangeFull) {
        this.gravity = SpearMotion.riftGravity(f, rangeFull);
        this.maxFlight = SpearMotion.riftMaxFlight(f, rangeFull);
        this.entityData.set(DATA_GRAVITY, (float) gravity);
    }

    /** Marks the throw as overcharged (the item, at the throw): its rift pulls and bursts as the big one and lasts 60 ticks. */
    public void setOver(boolean over) {
        this.entityData.set(DATA_OVER, over);
    }

    /** Whether this throw is overcharged (synced: the client reads the same). */
    public boolean over() {
        return this.entityData.get(DATA_OVER);
    }

    /** The ticks this throw's rift runs before the burst: 50, or 60 overcharged. */
    public int riftTicks() {
        return riftTicks(over());
    }

    /** The ticks this flight lasts before the rift opens in mid air. */
    public int maxFlight() {
        return maxFlight;
    }

    /** The gravity of this flight (the synced value on a client). */
    public double flightGravity() {
        return this.level().isClientSide ? this.entityData.get(DATA_GRAVITY) : gravity;
    }

    /** The cast of this throw, or null when its thrower is gone (a burst with no owner gets no riders). */
    public ElementHooks.Cast cast() {
        if (cast == null && !castTried && this.getOwner() != null) {
            castTried = true;
            cast = ElementHooks.rebuild(this.getOwner(), Ability.RIFT, elements);
            if (cast != null) cast.over(over());
        }
        return cast;
    }

    // ---- state ------------------------------------------------------------------------------------------------

    public State state() {
        return State.of(this.entityData.get(DATA_STATE));
    }

    private void setState(State state) {
        this.entityData.set(DATA_STATE, (byte) state.ordinal());
    }

    /** Ticks the rift has run (0 at the impact, 50 at the burst), synced for the client's swirl. */
    public int riftTick() {
        return this.entityData.get(DATA_RIFT_TICK);
    }

    private void setRiftTick(int tick) {
        this.riftTick = tick;
        this.entityData.set(DATA_RIFT_TICK, tick);
    }

    /** The stack the spear carries (on the server, the very object that was taken from the hand). */
    public ItemStack getStack() {
        return this.level().isClientSide ? this.entityData.get(DATA_ITEM) : this.held;
    }

    public void setStack(ItemStack stack) {
        this.held = stack;
        this.entityData.set(DATA_ITEM, stack);
    }

    /** Flight ticks while FLYING, ticks of the way home while RETURNING. */
    public int age() {
        return age;
    }

    /** LYING: ticks before the holder can take it by walking over it. */
    public int pickupDelay() {
        return pickupDelay;
    }

    /** LYING: ticks it has lain. */
    public int lyingAge() {
        return lyingAge;
    }

    /** A lying spear given a push (a toss keeps the dropped item's motion): it moves again, and faces where it goes. */
    public void toss(Vec3 motion) {
        this.setDeltaMovement(motion);
        if (motion.lengthSqr() > 1.0E-6) this.settled = false;
        if (motion.horizontalDistanceSqr() > 1.0E-6) this.setYRot((float) (Mth.atan2(motion.x, motion.z) * (180.0 / Math.PI)));
    }

    public int slot() {
        return slot;
    }

    /** The rift's centre (valid from the impact on; the client reads the synced copy). */
    public Vec3 centre() {
        return this.level().isClientSide ? new Vec3(this.entityData.get(DATA_CENTRE)) : centre;
    }

    private void setCentre(Vec3 at) {
        this.centre = at;
        this.entityData.set(DATA_CENTRE, new Vector3f((float) at.x, (float) at.y, (float) at.z));
    }

    /** How many ticks the way home takes (valid from the start of the return). */
    public int returnTicks() {
        return returnTicks;
    }

    public UUID ownerId() {
        return ownerId;
    }

    /** What the last burst did, for the probe. */
    public List<BurstHit> burstLog() {
        return List.copyOf(burstLog);
    }

    @Override
    public void setOwner(Entity owner) {
        super.setOwner(owner);
        this.ownerId = owner == null ? null : owner.getUUID();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ITEM, ItemStack.EMPTY);
        builder.define(DATA_STATE, (byte) State.FLYING.ordinal());
        builder.define(DATA_RIFT_TICK, 0);
        builder.define(DATA_CENTRE, new Vector3f());
        builder.define(DATA_GRAVITY, (float) GRAVITY);
        builder.define(DATA_OVER, false);
    }

    // ---- closed doors -----------------------------------------------------------------------------------------

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    /** Only a lying spear can be aimed at (to take it up); in the air it is never in the way. */
    @Override
    public boolean isPickable() {
        return state() == State.LYING;
    }

    /** No arrow, trident or other spear stops at it. */
    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    /** A lying spear is not moved by explosions (it takes no damage in any state). */
    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return state() == State.LYING || super.ignoreExplosion(explosion);
    }

    /** Pistons leave a lying spear where it is. */
    @Override
    public PushReaction getPistonPushReaction() {
        return state() == State.LYING ? PushReaction.IGNORE : super.getPistonPushReaction();
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    /** No End gateway and no nether portal takes it. */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    /** No creative pick-block copy of the entity. */
    @Override
    public ItemStack getPickResult() {
        return null;
    }

    /**
     * Thrown down into the void: it is put on the nearest ground instead of vanishing, protected. A lying spear that falls out
     * of the world is moved to the safe ground itself (it floats where there is none).
     */
    @Override
    protected void onBelowWorld() {
        if (state() == State.LYING && this.level() instanceof ServerLevel level && !held.isEmpty()) {
            Vec3 to = TitanSpears.safeGround(level, this.position());
            this.teleportTo(to.x, to.y, to.z);
            this.setDeltaMovement(Vec3.ZERO);
            this.fallDistance = 0;
            this.settled = false;
            this.setNoGravity(!TitanSpears.solidBelow(level, to));
            return;
        }
        if (this.level() instanceof ServerLevel level && !held.isEmpty()) dropHere(level, this.position(), false);
        else this.discard();
    }

    @Override
    protected double getDefaultGravity() {
        return flightGravity();
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!target.canBeHitByProjectile() || target instanceof ThrownTitanSpear) return false;
        Entity owner = this.getOwner();
        if (owner != null) {
            if (target == owner || owner.isPassengerOfSameVehicle(target)) return false;
            if (target instanceof PartEntity<?> part && part.getParent() == owner) return false;
        }
        // the thrower's own tamed pets
        if (target instanceof OwnableEntity pet && ownerId != null && ownerId.equals(pet.getOwnerUUID())) return false;
        // whatever no spear ability may hit (plan 2 section 2.3: villagers, passive animals, spear_safe, players without PvP
        // and spearRiftHitsPlayers...) the spear flies through, as it does through its thrower and his pets
        return !SpearTargets.spared(target, owner);
    }

    // ---- the tick ---------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        // not super.tick(): a ThrowableProjectile would fly and hit by itself; only the entity's own bookkeeping runs
        this.baseTick();
        if (this.isRemoved()) return;                                            // the void took it in baseTick: dropped already, nothing more runs
        if (!(this.level() instanceof ServerLevel level)) {
            clientTick();
            return;
        }
        // a lying spear sorts out its own staleness (it goes silently: what replaced it is elsewhere)
        if (state() != State.LYING && settleInFlight(level)) return;
        // in the air it tells the ledger it is alive: one whose chunk stops ticking it is sent home after SpearBinding.STALE_THROWN ticks
        if (state() != State.LYING) SpearBinding.touchFlight(held, this, level.getServer().getTickCount());
        switch (state()) {
            case FLYING -> tickFlying(level);
            case RIFT -> tickRift(level);
            case RETURNING -> tickReturning(level);
            case LYING -> tickLying(level);
        }
    }

    /** The client only carries a flying spear along between the server's position updates. */
    private void clientTick() {
        WakingWorld.hooks.spearFlight(this);                                     // the trail, the rift swirl and the loops of sound live in client/
        if (state() != State.FLYING) return;
        Vec3 motion = this.getDeltaMovement();
        this.setPos(this.position().add(motion));
        this.setDeltaMovement(motion.scale(DRAG));
        this.applyGravity();
        this.updateRotation();
    }

    // ---- 1. flight --------------------------------------------------------------------------------------------

    private void tickFlying(ServerLevel level) {
        // the loaded area (round 3): a step into ground that is not entity-ticking opens the rift here, as at the path limit; a step is at most
        // 4 blocks, so the clip below never loads or generates a chunk
        if (!level.isPositionEntityTicking(BlockPos.containing(this.position().add(this.getDeltaMovement())))) {
            openRift(level, this.position(), false);
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) {
            this.setPos(hit.getLocation());
            // claim and protection mods see the spear's impact as any projectile's (ProjectileImpactEvent). A cancelled hit on an
            // entity opens the rift there without the direct blow; a cancelled hit on a block changes nothing, as the spear never
            // alters a block and does not fly on through walls
            boolean cancelled = EventHooks.onProjectileImpact(this, hit);
            if (this.isRemoved()) return;                                        // a listener took it: the leave handler has seen to the stack
            if (hit instanceof EntityHitResult entityHit) onHitEntity(level, entityHit, cancelled);
            else if (hit instanceof BlockHitResult blockHit) onHitBlock(level, blockHit);
            return;
        }
        Vec3 motion = this.getDeltaMovement();
        this.setPos(this.position().add(motion));
        this.setDeltaMovement(motion.scale(DRAG));
        this.applyGravity();
        this.updateRotation();
        if (++age >= maxFlight) openRift(level, this.position(), false);          // nothing in reach: the rift opens in mid air
    }

    private void onHitEntity(ServerLevel level, EntityHitResult hit, boolean cancelled) {
        Entity target = hit.getEntity();
        // the centre is read before the blow: an enderman that dodges is gone by the time hurt() returns
        Vec3 spot = target.position().add(0, 0.5, 0);
        LivingEntity living = SpearTargets.livingOf(target);
        if (cancelled) {
            // a protection refused the impact: the rift opens where it struck, with no blow and no element on it, and does not pull it
            if (living != null) refusedId = living.getId();
            openRift(level, spot, true);
            return;
        }
        float base = HIT_DAMAGE * SpearTargets.damageScale(target);
        SpearTargets.Role role = living == null ? SpearTargets.Role.NONE : SpearTargets.roleOf(living, this.getOwner());
        ElementHooks.Cast element = cast();
        boolean did = target.hurt(level.damageSources().trident(this, this.getOwner()), ElementHooks.amount(element, living, role, base));
        ElementHooks.afterHit(element, living, role, ElementTable.Site.RIFT_HIT, base, did, 0.0);
        if (!did && living != null) refusedId = living.getId();
        openRift(level, spot, true);
    }

    private void onHitBlock(ServerLevel level, BlockHitResult hit) {
        // 0.3 blocks back along the face's normal
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        openRift(level, hit.getLocation().add(normal.scale(0.3)), true);
    }

    private void openRift(ServerLevel level, Vec3 at, boolean impact) {
        setCentre(at);
        this.from = this.position();
        this.age = 0;
        this.setDeltaMovement(Vec3.ZERO);
        this.setNoGravity(true);
        this.setState(State.RIFT);
        this.setRiftTick(0);
        this.setXRot(90.0F);
        if (impact) sound(level, this.position(), WakingSounds.SPEAR_IMPACT.get(), 1.0F, 0.9F + level.random.nextFloat() * 0.2F);
        sound(level, at, WakingSounds.SPEAR_RIFT_OPEN.get(), 1.2F, 1.0F);
    }

    // ---- 2. the rift ------------------------------------------------------------------------------------------

    private void tickRift(ServerLevel level) {
        int t = riftTick;
        int burstAt = riftTicks();
        if (t >= burstAt + RISE_TICKS) {
            startReturn(level);
            return;
        }
        Vec3 hover = centre.add(0, HOVER, 0);
        if (t < OPEN_TICKS) this.setPos(from.lerp(hover, (t + 1) / (double) OPEN_TICKS));
        else if (t < burstAt) this.setPos(hover);
        else this.setPos(hover.add(0, HOVER * Math.min(1.0, (t - burstAt + 1) / (double) RISE_TICKS), 0));
        this.setXRot(90.0F);
        Entity owner = this.getOwner();
        if (t >= OPEN_TICKS && t < burstAt) pull(level, owner);
        if (t == burstAt) burst(level, owner);
        if (t == burstAt + 3) {
            level.sendParticles(WakingParticles.ring(0xE6D2FF, 2.0f), centre.x, centre.y, centre.z, 1, 0, 0, 0, 0);
        }
        setRiftTick(t + 1);
    }

    /** The distance from a point to the nearest point of a box (0 when the point is inside it). */
    public static double distanceToBox(AABB box, Vec3 p) {
        double dx = Math.max(Math.max(box.minX - p.x, 0.0), p.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - p.y, 0.0), p.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - p.z, 0.0), p.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The burst's damage source: an ownerless burst has its own type, whose death line names nobody (plan 2 section 10.2). */
    private DamageSource riftSource(ServerLevel level, Entity owner) {
        return SpearDamage.of(level, owner == null ? SpearDamage.VOID_RIFT_WILD : SpearDamage.VOID_RIFT, this, owner);
    }

    /**
     * The R1 pull (plan 2.3 keeps it): every target {@link SpearTargets#pullableBeforeHurt} accepts in reach is drawn in or held -
     * a hostile mob, a mob after the holder or a player (PvP on), but not one this throw's direct hit was refused on, one the burst
     * could not hurt at all ({@code isInvulnerableTo}), or one Lovkar Hub's safe zone would keep from the burst. Any other refusal
     * that only shows when the blow lands ({@code LivingIncomingDamageEvent}, another mod's claims) cannot be asked without firing
     * every mod's damage reactions: such a target is pulled as in R1, but the burst never pushes it. Round 3 adds mobs that are
     * hit but not hostile (animals, golems, neutral mobs): they are never pulled, only pushed by a burst that landed.
     */
    private void pull(ServerLevel level, Entity owner) {
        boolean over = over();
        double radius = RiftMath.pullRadius(over), cap = RiftMath.pullCap(over);
        AABB area = new AABB(centre, centre).inflate(radius);
        DamageSource source = riftSource(level, owner);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, x -> SpearTargets.pullableBeforeHurt(x, owner, source, refusedId))) {
            double d = distanceToBox(e.getBoundingBox(), centre);
            if (d > radius) continue;
            Vec3 v = e.getDeltaMovement();
            if (d <= HOLD_RADIUS) {
                v = v.scale(0.5);                                                // held
            } else {
                double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                double strength = RiftMath.pullStrength(d, radius, resist, e instanceof Player, cap);
                Vec3 dir = centre.subtract(e.getBoundingBox().getCenter()).normalize();
                v = v.add(dir.x * strength, Mth.clamp(dir.y * strength, -0.04, 0.04), dir.z * strength);
                double scale = RiftMath.horizontalCap(v.x, v.z, cap);
                if (scale < 1.0) v = new Vec3(v.x * scale, v.y, v.z * scale);
            }
            e.setDeltaMovement(v);
            e.hurtMarked = true;
        }
    }

    // ---- 3. the burst -----------------------------------------------------------------------------------------

    private void burst(ServerLevel level, Entity owner) {
        burstLog.clear();
        DamageSource source = riftSource(level, owner);
        ElementHooks.Cast element = cast();
        boolean over = over();
        double radius = RiftMath.burstRadius(over);
        float burstBase = RiftMath.burstBase(over);
        AABB area = new AABB(centre, centre).inflate(radius);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area)) {
            SpearTargets.Role role = SpearTargets.roleOf(e, owner);
            if (role == SpearTargets.Role.NONE) continue;
            double d = distanceToBox(e.getBoundingBox(), centre);
            if (d > radius) continue;
            float base = (float) RiftMath.burstDamage(d, burstBase, radius) * SpearTargets.damageScale(e);
            float damage = ElementHooks.amount(element, e, role, base);
            Vec3 before = e.getDeltaMovement();
            boolean did;
            if (e instanceof EnderDragon dragon) did = dragon.hurt(dragon.head, source, damage);
            else did = e.hurt(source, damage);
            ElementHooks.afterHit(element, e, role, ElementTable.Site.RIFT_BURST, base, did, d);
            // the bosses take the burst but are never moved: undo the knockback vanilla's hurt() gave them
            if (role == SpearTargets.Role.BURST_ONLY) e.setDeltaMovement(before);
            // movement follows damage (plan 2.3): only a target the burst really hurt, and that still lives, is thrown outward
            boolean push = role == SpearTargets.Role.PULL && did && e.isAlive();
            if (push) {
                // outward from the centre, flat; vertical +0.45
                Vec3 out = new Vec3(e.getX() - centre.x, 0, e.getZ() - centre.z);
                if (out.lengthSqr() < 1.0E-4) {
                    double a = level.random.nextDouble() * Math.PI * 2;
                    out = new Vec3(Math.cos(a), 0, Math.sin(a));
                }
                out = out.normalize();
                double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                double horizontal = RiftMath.burstPush(d, radius) * (1.0 - resist);
                e.setDeltaMovement(out.x * horizontal, RiftMath.BURST_UP, out.z * horizontal);
                e.hurtMarked = true;
            }
            burstLog.add(new BurstHit(e.getUUID(), e.getType(), d, damage, push));
        }
        double x = centre.x, y = centre.y, z = centre.z;
        level.sendParticles(WakingParticles.ring(0xB266FF, 1.7f), x, y, z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.EXPLOSION, x, y, z, 3, 1.0, 0.5, 1.0, 0);
        level.sendParticles(ParticleTypes.END_ROD, x, y, z, 60, 0.4, 0.4, 0.4, 0.6);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y, z, 80, 0.4, 0.4, 0.4, 0.8);
        level.sendParticles(ParticleTypes.SQUID_INK, x, y, z, 30, 0.4, 0.4, 0.4, 0.3);
        level.sendParticles(ParticleTypes.FLASH, x, y, z, 1, 0, 0, 0, 0);
        sound(level, centre, WakingSounds.SPEAR_BURST.get(), 2.0F, 0.95F + level.random.nextFloat() * 0.1F);
        farCue(level, owner);
        level.broadcastEntityEvent(this, EVENT_BURST);
        ElementHooks.finish(element, level, centre);
    }

    /**
     * A burst more than 64 blocks from its thrower would be silent for him (a sound carries 16 blocks a volume): he is sent the burst's own
     * sound, placed 16 blocks from him towards the rift, at volume 0.6 (round 3 plan 3.1).
     */
    private void farCue(ServerLevel level, Entity owner) {
        if (!(owner instanceof ServerPlayer sp) || sp.level() != level || sp.hasDisconnected()) return;
        Vec3 to = centre.subtract(sp.position());
        double d = to.length();
        if (d <= FAR_CUE_DISTANCE) return;
        Vec3 at = sp.position().add(to.scale(FAR_CUE_PLACE / d));
        sp.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(WakingSounds.SPEAR_BURST.get()), SoundSource.PLAYERS,
                at.x, at.y, at.z, FAR_CUE_VOLUME, 0.95F + level.random.nextFloat() * 0.1F, level.random.nextLong()));
    }

    /** The burst, as the client sees it: the camera shakes for players near the rift. */
    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_BURST) WakingWorld.hooks.shakeAt(this.position().subtract(0, HOVER, 0), 0.8F, 20);
        else super.handleEntityEvent(id);
    }

    // ---- 4. the way home --------------------------------------------------------------------------------------

    /**
     * No return is possible: the thrower is gone (disconnected or removed, and any owner a load could not find),
     * dead, in another dimension, or - at the start only - more than {@link #thrownGone()} blocks away (96, or the longest throw plus 26).
     */
    private boolean canReturn(Entity owner, boolean atStart) {
        if (!(owner instanceof ServerPlayer sp)) return false;
        if (sp.hasDisconnected() || sp.isRemoved() || !sp.isAlive() || sp.level() != this.level()) return false;
        double gone = thrownGone();
        return !atStart || sp.distanceToSqr(this.position()) <= gone * gone;
    }

    private void startReturn(ServerLevel level) {
        Entity owner = this.getOwner();
        if (!canReturn(owner, true)) {
            dropHere(level, centre, true);
            return;
        }
        this.from = this.position();
        Vec3 end = ((ServerPlayer) owner).getEyePosition().subtract(0, 0.4, 0);
        this.returnTicks = Mth.clamp((int) Math.round(from.distanceTo(end) / RETURN_SPEED), RETURN_MIN, RETURN_MAX);
        this.age = 0;
        this.noPhysics = true;
        this.setState(State.RETURNING);
        sound(level, this.position(), WakingSounds.SPEAR_RETURN.get(), 1.0F, 1.0F);
    }

    private void tickReturning(ServerLevel level) {
        Entity owner = this.getOwner();
        if (!canReturn(owner, false)) {
            dropHere(level, this.position(), true);
            return;
        }
        ServerPlayer player = (ServerPlayer) owner;
        this.noPhysics = true;
        Vec3 end = player.getEyePosition().subtract(0, 0.4, 0);
        age++;
        double s = Math.min(1.0, age / (double) returnTicks);
        // a quadratic Bezier: the start of the way home, a control point above the midpoint, the thrower's chest (read every tick)
        Vec3 control = from.add(end).scale(0.5).add(0, Math.min(10.0, 3.0 + 0.15 * from.distanceTo(end)), 0);
        Vec3 next = from.scale((1 - s) * (1 - s)).add(control.scale(2 * (1 - s) * s)).add(end.scale(s * s));
        this.setDeltaMovement(next.subtract(this.position()));
        this.setPos(next);
        this.updateRotation();
        if (next.distanceTo(end) <= CATCH_RADIUS || age >= returnTicks) catchIt(level, player);
    }

    private void catchIt(ServerLevel level, ServerPlayer player) {
        ItemStack stack = held;
        TitanSpears.giveBack(player, stack, slot);
        this.setStack(ItemStack.EMPTY);                                          // before the discard: the leave handler must not count it lost
        SpearBinding.forgetFlight(this);
        player.swing(InteractionHand.MAIN_HAND, true);
        sound(level, player.position(), WakingSounds.SPEAR_CATCH.get(), 0.9F, 1.0F);
        this.discard();
    }

    /** Drops the stack as a protected item on the safe ground near {@code at}, then goes. */
    private void dropHere(ServerLevel level, Vec3 at, boolean tell) {
        ItemStack stack = held;
        this.setStack(ItemStack.EMPTY);
        SpearBinding.forgetFlight(this);
        if (!stack.isEmpty()) TitanSpears.dropProtected(level, at, stack, ownerId);
        if (tell) {
            // getOwner() sees only this level: an owner online in another dimension, after a load, is found by the player list
            ServerPlayer sp = this.getOwner() instanceof ServerPlayer p ? p
                    : TitanSpears.playerOf(level.getServer(), ownerId);
            if (sp != null && !sp.hasDisconnected() && !sp.isRemoved()) {
                sp.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.left_behind"), true);
            }
        }
        this.discard();
    }

    // ---- 5. lying on the ground (plan 2 section 8) --------------------------------------------------------------

    /**
     * The copy this lying spear holds, when its stack is still the copy's current, working one; null otherwise (then the
     * next tick sorts it out).
     */
    private TitanSpearLedger.Copy current(ServerLevel level) {
        return TitanSpears.bound(held, level.getServer());
    }

    /** A holder who can take it now: here, alive, not a spectator. */
    private static boolean canTake(ServerPlayer holder) {
        return holder != null && holder.isAlive() && !holder.hasDisconnected() && !holder.isRemoved() && !holder.isSpectator();
    }

    /**
     * One tick on the ground, in this order: (a) a stale stack (the copy moved on) goes silently, a hollow one becomes a
     * plain hollow item, a stack whose copy the ledger no longer knows too; (b) a second lying entity of the same copy is a
     * clone and goes; (c) the ledger learns where it lies when that changed; (d) it falls; (e) its holder standing by takes
     * it; (f) every 20 ticks it checks whether its holder went far away.
     */
    private void tickLying(ServerLevel level) {
        MinecraftServer server = level.getServer();
        this.noPhysics = false;
        // (a)
        SpearMark mark = held.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (held.isEmpty() || mark == null) {
            becomeHollowDrop(level);
            return;
        }
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy copy = ledger.copy(mark.limited(), mark.n());
        if (copy == null) {
            becomeHollowDrop(level);
            return;
        }
        if (copy.token() != mark.token()) {
            this.setStack(ItemStack.EMPTY);
            this.discard();
            return;
        }
        if (TitanSpears.isHollow(held, server)) {
            becomeHollowDrop(level);
            return;
        }
        // (b)
        if (!SpearBinding.touch(copy.key(), this, server.getTickCount())) {
            this.setStack(ItemStack.EMPTY);
            this.discard();
            ledger.markClone(copy);
            TitanSpears.saveNow(server);
            SpearGuard.warn("titan spear " + copy.label() + " lay in two places at once: the second one at " + this.blockPosition().toShortString()
                    + " in " + level.dimension().location() + " is gone");
            return;
        }
        // (c)
        BlockPos here = this.blockPosition();
        String dim = level.dimension().location().toString();
        if (!here.equals(copy.lyingPos()) || !dim.equals(copy.lyingDim())) {
            ledger.markLying(copy, here, dim, copy.lying() ? copy.lyingSince() : TitanSpears.now(server));
        }
        // (d)
        fall(level);
        if (pickupDelay > 0) pickupDelay--;
        lyingAge++;
        // (e)
        ServerPlayer holder = TitanSpears.playerOf(server, copy.holder());
        if (canTake(holder) && holder.level() == level && pickupDelay == 0
                && holder.getBoundingBox().inflate(PICKUP_REACH).intersects(this.getBoundingBox())) {
            if (tryPickup(level, holder)) return;
        }
        // (f)
        int distance = WakingConfig.spearRecallDistance();
        if (lyingAge % 20 != 0 || distance <= 0 || !canTake(holder)) return;
        if (holder.level() != level) {
            arriveAt(holder);
            return;
        }
        double d = holder.distanceTo(this);
        farTicks = d > distance ? farTicks + 20 : 0;
        if (farTicks < RECALL_AFTER || lyingAge < RECALL_AFTER) return;
        if (d <= GONE_DISTANCE) flyHome(level, holder, copy);
        else arriveAt(holder);
    }

    /** Falls with gravity and collisions until it is on the ground; a settled spear checks its support every 20 ticks. */
    private void fall(ServerLevel level) {
        if (settled) {
            if (lyingAge % 20 == 0 && !this.isNoGravity() && level.noCollision(this, this.getBoundingBox().move(0, -0.05, 0))) settled = false;
            else return;
        }
        Vec3 v = this.getDeltaMovement();
        if (!this.isNoGravity()) v = v.add(0, -LYING_GRAVITY, 0);
        this.setDeltaMovement(v);                                                // kept, so the fall speeds up; a collision trims it
        this.move(MoverType.SELF, v);
        if (this.onGround()) {
            this.setDeltaMovement(Vec3.ZERO);
            this.settled = true;
        } else {
            this.setDeltaMovement(this.getDeltaMovement().scale(LYING_DRAG));
        }
    }

    /**
     * The holder takes it up: the very stack goes into a free slot (with a new token), the pickup is shown and heard, and the
     * entity goes. No free slot: it stays, and he is told at most every {@link #FULL_LINE_GAP} ticks. True when taken.
     */
    private boolean tryPickup(ServerLevel level, ServerPlayer holder) {
        if (this.isRemoved() || held.isEmpty()) return false;
        if (holder.getInventory().getFreeSlot() < 0) {
            if (lastFullLine < 0 || lyingAge - lastFullLine >= FULL_LINE_GAP) {
                holder.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.full"), true);
                lastFullLine = lyingAge;
            }
            return false;
        }
        ItemStack stack = held;
        TitanSpears.giveBack(holder, stack, -1);
        this.setStack(ItemStack.EMPTY);                                          // before the discard: the leave handler must not count it lost
        level.getChunkSource().broadcast(this, new ClientboundTakeItemEntityPacket(this.getId(), holder.getId(), 1));
        sound(level, holder.position(), WakingSounds.SPEAR_CATCH.get(), 0.7F, 1.1F);
        SpearBinding.forget(this);
        this.discard();
        return true;
    }

    /** The holder is far away or in another dimension: it arrives straight in his inventory (at his feet when it is full). */
    private void arriveAt(ServerPlayer holder) {
        ItemStack stack = held;
        Vec3 from = holder.level() == this.level() ? this.position() : null;
        SpearBinding.forget(this);
        this.setStack(ItemStack.EMPTY);
        this.discard();
        TitanSpears.giveBack(holder, stack, -1);
        TitanSpears.arrive(holder, from);
    }

    /** The holder is beyond the recall distance but within 96 blocks: the spear rises and flies home along the R1 arc. */
    private void flyHome(ServerLevel level, ServerPlayer holder, TitanSpearLedger.Copy copy) {
        TitanSpearLedger.get(level.getServer()).clearLying(copy);
        TitanSpears.saveNow(level.getServer());
        SpearBinding.forget(this);
        this.setOwner(holder);
        this.slot = -1;
        this.setNoGravity(true);
        this.settled = false;
        this.setCentre(this.position());
        startReturn(level);
    }

    /** Right-click: its holder takes it at once (whatever the pickup delay); anybody else gets nothing. */
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (state() != State.LYING) return InteractionResult.PASS;
        if (this.level().isClientSide) {
            SpearPower power = this.getStack().get(WakingComponents.TITAN_SPEAR_POWER.get());
            boolean mine = power != null && power.holder().isPresent() && power.holder().get().equals(player.getUUID());
            return mine ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        if (!(this.level() instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        TitanSpearLedger.Copy copy = current(level);
        if (copy == null || !sp.getUUID().equals(copy.holder()) || !canTake(sp)) return InteractionResult.PASS;
        tryPickup(level, sp);
        return InteractionResult.CONSUME;
    }

    /** Nobody can hurt it; a hit from its holder takes it up. */
    @Override
    public boolean skipAttackInteraction(Entity attacker) {
        if (state() == State.LYING && this.level() instanceof ServerLevel level && attacker instanceof ServerPlayer sp && canTake(sp)) {
            TitanSpearLedger.Copy copy = current(level);
            if (copy != null && sp.getUUID().equals(copy.holder())) tryPickup(level, sp);
        }
        return true;
    }

    /** A player walks over it (vanilla calls this for whatever is near a player): only the holder, after the delay, takes it. */
    @Override
    public void playerTouch(Player player) {
        if (state() != State.LYING || pickupDelay > 0 || !(this.level() instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)
                || !canTake(sp)) return;
        TitanSpearLedger.Copy copy = current(level);
        if (copy != null && sp.getUUID().equals(copy.holder())) tryPickup(level, sp);
    }

    // ---- save and load ----------------------------------------------------------------------------------------

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!held.isEmpty()) tag.put("Stack", held.save(this.registryAccess()));
        tag.putInt("Slot", slot);
        tag.putString("State", state().name());
        tag.putInt("Age", age);
        tag.putInt("RiftTick", riftTick);
        tag.put("Centre", vec(centre));
        tag.put("From", vec(from));
        tag.putInt("ReturnTicks", returnTicks);
        if (elements != 0) tag.putInt("Elements", elements);
        if (relics != 0) tag.putInt("Relics", relics);
        tag.putDouble("Gravity", gravity);
        tag.putInt("MaxFlight", maxFlight);
        if (over()) tag.putBoolean("Over", true);
        if (state() == State.LYING) {
            tag.putInt("PickupDelay", pickupDelay);
            tag.putInt("LyingAge", lyingAge);
            tag.putInt("FarTicks", farTicks);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) ownerId = tag.getUUID("Owner");
        if (tag.contains("Stack")) setStack(ItemStack.parse(this.registryAccess(), tag.get("Stack")).orElse(ItemStack.EMPTY));
        slot = tag.getInt("Slot");
        State state = State.FLYING;
        try {
            state = State.valueOf(tag.getString("State"));
        } catch (IllegalArgumentException ignored) {
            // an unknown state reads as FLYING
        }
        setState(state);
        age = tag.getInt("Age");
        setRiftTick(tag.getInt("RiftTick"));
        setCentre(tag.contains("Centre") ? vec(tag.getList("Centre", Tag.TAG_DOUBLE)) : this.position().subtract(0, HOVER, 0));
        from = tag.contains("From") ? vec(tag.getList("From", Tag.TAG_DOUBLE)) : this.position();
        returnTicks = tag.getInt("ReturnTicks");
        elements = tag.getInt("Elements") & 0x3F;
        relics = tag.getInt("Relics") & TitanSpearLedger.RELIC_MASK;              // a spear saved before round 3 carries none
        gravity = tag.contains("Gravity") ? tag.getDouble("Gravity") : GRAVITY;   // a spear saved before round 3 flies as it did
        maxFlight = tag.contains("MaxFlight") ? tag.getInt("MaxFlight") : MAX_FLIGHT;
        this.entityData.set(DATA_GRAVITY, (float) gravity);
        this.entityData.set(DATA_OVER, tag.getBoolean("Over"));                    // a spear saved before the overcharge is a normal one
        pickupDelay = tag.getInt("PickupDelay");
        lyingAge = tag.getInt("LyingAge");
        farTicks = tag.getInt("FarTicks");
        this.noPhysics = state == State.RETURNING;
    }

    private static ListTag vec(Vec3 v) {
        ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(v.x));
        list.add(DoubleTag.valueOf(v.y));
        list.add(DoubleTag.valueOf(v.z));
        return list;
    }

    private static Vec3 vec(ListTag list) {
        return list.size() >= 3 ? new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2)) : Vec3.ZERO;
    }

    /**
     * In the air (flying, in its rift, on its way home), every tick. A stack whose copy has moved on - an old copy of a chunk saved
     * before the spear was caught, or a throw whose chunk unloaded and whose copy the ledger tick sent home meanwhile - turns into a
     * plain hollow drop, so it is never a second working copy. A current one the ledger still has lying where its chunk unloaded
     * mid-throw ({@code SpearGuard.onLeave}) is in the air again: that record goes, before the ledger tick sends the copy home from
     * under it. True when the entity went.
     */
    private boolean settleInFlight(ServerLevel level) {
        SpearMark mark = held.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (mark == null) return false;
        MinecraftServer server = level.getServer();
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy copy = ledger.copy(mark.limited(), mark.n());
        if (copy == null) return false;
        if (copy.token() != mark.token()) {
            becomeHollowDrop(level);
            return true;
        }
        if (copy.lying()) {
            ledger.clearLying(copy);
            SpearBinding.forget(copy.key());
            TitanSpears.saveNow(server);
        }
        return false;
    }

    /** A stale spear turns into a plain hollow item drop at once, and is not reported lost. */
    private void becomeHollowDrop(ServerLevel level) {
        ItemStack stack = held;
        this.setStack(ItemStack.EMPTY);
        SpearBinding.forgetFlight(this);
        if (!stack.isEmpty()) {
            TitanSpears.refreshState(stack, level.getServer());
            level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY(), this.getZ(), stack));
        }
        this.discard();
    }

    // ---- sounds -----------------------------------------------------------------------------------------------

    private static void sound(ServerLevel level, Vec3 at, SoundEvent event, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, event, SoundSource.PLAYERS, volume, pitch);
    }
}
