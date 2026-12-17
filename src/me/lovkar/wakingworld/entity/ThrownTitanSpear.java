package me.lovkar.wakingworld.entity;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.kingdom.GuardEntity;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.mage.MageEntity;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.entity.PartEntity;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Titan's Void Spear in the air (plan 2.3): it flies like a trident for at most 30 ticks, hits the first thing on
 * its path, hangs point down above the spot as a void rift for 50 ticks, pulls in what is hostile, bursts, and flies
 * home to its thrower along an arc. Three states, each of which saves and loads: FLYING, RIFT and RETURNING.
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
        FLYING, RIFT, RETURNING;

        static State of(int ordinal) {
            State[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : FLYING;
        }
    }

    /** What the rift makes of a living entity: pulled and burst, burst only (bosses), or left alone. */
    public enum Role {
        NONE, PULL, BURST_ONLY
    }

    /** One entity the burst hit, for the probe: who, how far (to the nearest point of its box), what it was given. */
    public record BurstHit(UUID id, EntityType<?> type, double distance, float damage, boolean pushed) {
    }

    public static final ResourceKey<DamageType> VOID_RIFT =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "void_rift"));

    // ---- the numbers of plan 2.3 ------------------------------------------------------------------------------
    /** Blocks per tick along the look vector. */
    public static final float SPEED = 2.5F;
    public static final double GRAVITY = 0.05;
    public static final double DRAG = 0.99;
    public static final int MAX_FLIGHT = 30;
    public static final float HIT_DAMAGE = 9.0F;
    /** Ticks from the impact to the burst. */
    public static final int RIFT_TICKS = 50;
    /** Ticks 0-5 are the opening; the pull runs from tick 6 to tick 49. */
    public static final int OPEN_TICKS = 6;
    public static final double HOVER = 1.5;
    public static final double PULL_RADIUS = 7.0;
    public static final double HOLD_RADIUS = 1.2;
    public static final double BURST_RADIUS = 5.0;
    public static final float BURST_DAMAGE = 14.0F;
    /** The spear rises {@link #HOVER} blocks during these ticks after the burst; the return starts after them. */
    public static final int RISE_TICKS = 4;
    public static final double CATCH_RADIUS = 1.5;
    public static final double RETURN_SPEED = 1.4;
    public static final int RETURN_MIN = 10, RETURN_MAX = 36;
    public static final double GONE_DISTANCE = 96.0;
    /** The entity event for the burst: the client shakes the camera. */
    public static final byte EVENT_BURST = 80;

    private static final EntityDataAccessor<ItemStack> DATA_ITEM = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Byte> DATA_STATE = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_RIFT_TICK = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.INT);
    /** The rift's centre, synced so the client can draw the swirl round the right spot from the first tick (C4). */
    private static final EntityDataAccessor<Vector3f> DATA_CENTRE = SynchedEntityData.defineId(ThrownTitanSpear.class, EntityDataSerializers.VECTOR3);

    /** The server's own reference to the stack (the very object that was taken from the hand). */
    private ItemStack held = ItemStack.EMPTY;
    private UUID ownerId;
    private int slot = -1;
    private int age;
    private int riftTick;
    private int returnTicks;
    private Vec3 centre = Vec3.ZERO;
    private Vec3 from = Vec3.ZERO;
    private boolean loadedFromDisk;
    private final List<BurstHit> burstLog = new ArrayList<>();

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

    @Override
    public boolean isPickable() {
        return false;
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

    /** Thrown down into the void: it is put on the nearest ground instead of vanishing, protected. */
    @Override
    protected void onBelowWorld() {
        if (this.level() instanceof ServerLevel level && !held.isEmpty()) dropHere(level, this.position(), false);
        else this.discard();
    }

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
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
        return !(target instanceof OwnableEntity pet && ownerId != null && ownerId.equals(pet.getOwnerUUID()));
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
        if (loadedFromDisk) {
            loadedFromDisk = false;
            if (isStale(level)) {
                becomeHollowDrop(level);
                return;
            }
        }
        switch (state()) {
            case FLYING -> tickFlying(level);
            case RIFT -> tickRift(level);
            case RETURNING -> tickReturning(level);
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
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) {
            this.setPos(hit.getLocation());
            if (hit instanceof EntityHitResult entityHit) onHitEntity(level, entityHit);
            else if (hit instanceof BlockHitResult blockHit) onHitBlock(level, blockHit);
            return;
        }
        Vec3 motion = this.getDeltaMovement();
        this.setPos(this.position().add(motion));
        this.setDeltaMovement(motion.scale(DRAG));
        this.applyGravity();
        this.updateRotation();
        if (++age >= MAX_FLIGHT) openRift(level, this.position(), false);          // nothing in reach: the rift opens in mid air
    }

    private void onHitEntity(ServerLevel level, EntityHitResult hit) {
        Entity target = hit.getEntity();
        // the centre is read before the blow: an enderman that dodges is gone by the time hurt() returns
        Vec3 spot = target.position().add(0, 0.5, 0);
        target.hurt(level.damageSources().trident(this, this.getOwner()), HIT_DAMAGE);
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
        if (t >= RIFT_TICKS + RISE_TICKS) {
            startReturn(level);
            return;
        }
        Vec3 hover = centre.add(0, HOVER, 0);
        if (t < OPEN_TICKS) this.setPos(from.lerp(hover, (t + 1) / (double) OPEN_TICKS));
        else if (t < RIFT_TICKS) this.setPos(hover);
        else this.setPos(hover.add(0, HOVER * Math.min(1.0, (t - RIFT_TICKS + 1) / (double) RISE_TICKS), 0));
        this.setXRot(90.0F);
        Entity owner = this.getOwner();
        if (t >= OPEN_TICKS && t < RIFT_TICKS) pull(level, owner);
        if (t == RIFT_TICKS) burst(level, owner);
        if (t == RIFT_TICKS + 3) {
            level.sendParticles(WakingParticles.ring(0xE6D2FF, 2.0f), centre.x, centre.y, centre.z, 1, 0, 0, 0, 0);
        }
        setRiftTick(t + 1);
    }

    /** The rift's whole cast of characters: who is pulled and burst, who is only burst, who it leaves alone. */
    public static Role roleOf(LivingEntity e, Entity thrower) {
        if (e == thrower || !e.isAlive() || e.isSpectator()) return Role.NONE;
        if (e instanceof ColossusEntity || e instanceof EnderDragon || e instanceof WitherBoss || e instanceof MageEntity
                || e.getType().is(Tags.EntityTypes.BOSSES)) {
            return Role.BURST_ONLY;                                              // they take the burst and are never moved
        }
        // "never" wins over "targets the thrower", so it comes before the candidates
        // a shulker is an AbstractGolem too, but a hostile one: only the friendly golems are left alone
        if (e instanceof AbstractVillager || (e instanceof AbstractGolem && !(e instanceof Enemy)) || e instanceof ArmorStand
                || e instanceof GuardEntity || e instanceof KingEntity || e instanceof TownsfolkEntity) return Role.NONE;
        if (e instanceof TamableAnimal tame && tame.isTame()) return Role.NONE;
        if (e instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return Role.NONE;
        if (!(e instanceof Enemy) && "minecolonies".equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace())) return Role.NONE;
        if (e instanceof Player player) {
            if (!WakingConfig.spearRiftHitsPlayers() || player.isCreative() || e.level().getServer() == null
                    || !e.level().getServer().isPvpAllowed()) return Role.NONE;
            return Role.PULL;
        }
        if (e instanceof Enemy) return Role.PULL;
        if (e instanceof Mob mob && thrower != null && mob.getTarget() == thrower) return Role.PULL;
        return Role.NONE;
    }

    /** The distance from a point to the nearest point of a box (0 when the point is inside it). */
    public static double distanceToBox(AABB box, Vec3 p) {
        double dx = Math.max(Math.max(box.minX - p.x, 0.0), p.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - p.y, 0.0), p.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - p.z, 0.0), p.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void pull(ServerLevel level, Entity owner) {
        AABB area = new AABB(centre, centre).inflate(PULL_RADIUS);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, x -> roleOf(x, owner) == Role.PULL)) {
            double d = distanceToBox(e.getBoundingBox(), centre);
            if (d > PULL_RADIUS) continue;
            Vec3 v = e.getDeltaMovement();
            if (d <= HOLD_RADIUS) {
                v = v.scale(0.5);                                                // held
            } else {
                double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                double strength = (0.06 + 0.10 * (1.0 - d / PULL_RADIUS)) * (1.0 - resist) * (e instanceof Player ? 0.5 : 1.0);
                Vec3 dir = centre.subtract(e.getBoundingBox().getCenter()).normalize();
                v = v.add(dir.x * strength, Mth.clamp(dir.y * strength, -0.04, 0.04), dir.z * strength);
                double horizontal = Math.sqrt(v.x * v.x + v.z * v.z);
                if (horizontal > 0.6) v = new Vec3(v.x * 0.6 / horizontal, v.y, v.z * 0.6 / horizontal);
            }
            e.setDeltaMovement(v);
            e.hurtMarked = true;
        }
    }

    // ---- 3. the burst -----------------------------------------------------------------------------------------

    private void burst(ServerLevel level, Entity owner) {
        burstLog.clear();
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(VOID_RIFT), this, owner);
        AABB area = new AABB(centre, centre).inflate(BURST_RADIUS);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area)) {
            Role role = roleOf(e, owner);
            if (role == Role.NONE) continue;
            double d = distanceToBox(e.getBoundingBox(), centre);
            if (d > BURST_RADIUS) continue;
            float damage = (float) (BURST_DAMAGE * Math.max(0.5, 1.0 - 0.5 * d / BURST_RADIUS));
            Vec3 before = e.getDeltaMovement();
            if (e instanceof EnderDragon dragon) dragon.hurt(dragon.head, source, damage);
            else e.hurt(source, damage);
            // the bosses take the burst but are never moved: undo the knockback vanilla's hurt() gave them
            if (role == Role.BURST_ONLY) e.setDeltaMovement(before);
            boolean push = role == Role.PULL && e.isAlive();
            if (push) {
                // outward from the centre, flat; vertical +0.45
                Vec3 out = new Vec3(e.getX() - centre.x, 0, e.getZ() - centre.z);
                if (out.lengthSqr() < 1.0E-4) {
                    double a = level.random.nextDouble() * Math.PI * 2;
                    out = new Vec3(Math.cos(a), 0, Math.sin(a));
                }
                out = out.normalize();
                double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                double horizontal = 1.3 * (0.6 + 0.4 * (1.0 - d / BURST_RADIUS)) * (1.0 - resist);
                e.setDeltaMovement(out.x * horizontal, 0.45, out.z * horizontal);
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
        level.broadcastEntityEvent(this, EVENT_BURST);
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
     * dead, in another dimension, or - at the start only - more than 96 blocks away.
     */
    private boolean canReturn(Entity owner, boolean atStart) {
        if (!(owner instanceof ServerPlayer sp)) return false;
        if (sp.hasDisconnected() || sp.isRemoved() || !sp.isAlive() || sp.level() != this.level()) return false;
        return !atStart || sp.distanceToSqr(this.position()) <= GONE_DISTANCE * GONE_DISTANCE;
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
        player.swing(InteractionHand.MAIN_HAND, true);
        sound(level, player.position(), WakingSounds.SPEAR_CATCH.get(), 0.9F, 1.0F);
        this.discard();
    }

    /** Drops the stack as a protected item on the safe ground near {@code at}, then goes. */
    private void dropHere(ServerLevel level, Vec3 at, boolean tell) {
        ItemStack stack = held;
        this.setStack(ItemStack.EMPTY);
        if (!stack.isEmpty()) TitanSpears.dropProtected(level, at, stack, ownerId);
        if (tell) {
            // getOwner() sees only this level: an owner online in another dimension, after a load, is found by the player list
            ServerPlayer sp = this.getOwner() instanceof ServerPlayer p ? p
                    : ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
            if (sp != null && !sp.hasDisconnected() && !sp.isRemoved()) {
                sp.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.left_behind"), true);
            }
        }
        this.discard();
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
        this.noPhysics = state == State.RETURNING;
        this.loadedFromDisk = true;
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

    /** An old copy of a chunk, saved before the spear was caught: its token is no longer the copy's current one. */
    private boolean isStale(ServerLevel level) {
        SpearMark mark = held.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (mark == null) return false;
        TitanSpearLedger.Copy copy = TitanSpearLedger.get(level.getServer()).copy(mark.limited(), mark.n());
        return copy != null && copy.token() != mark.token();
    }

    /** A stale spear turns into a plain hollow item drop at once, and is not reported lost. */
    private void becomeHollowDrop(ServerLevel level) {
        ItemStack stack = held;
        this.setStack(ItemStack.EMPTY);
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
