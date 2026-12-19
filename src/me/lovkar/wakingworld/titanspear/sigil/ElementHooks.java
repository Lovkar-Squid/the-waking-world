package me.lovkar.wakingworld.titanspear.sigil;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.SpearTargets.Role;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable.Fold;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable.Plan;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable.Site;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable.Tally;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The element layer of the abilities (sigil plan 2, 3, 7): the one-line calls each ability's hurt site makes. {@link #resolve} reads the
 * elements an ability carries once, when it starts; {@link #amount} gives a hit's folded damage (before its one {@code hurt}); {@link #afterHit}
 * applies the statuses, the splash and the healing of a hit that landed; {@link #finish} closes the cast (the packet, Speed, the allies'
 * Regeneration). Nothing here makes a second {@code hurt} on a target a cast hit: Stone's share, Shatter and Strain are folded into the ability's own
 * single {@code hurt}, so the target's hurt-immunity and knockback behave as without elements. Only a target with no base hit (a Sea splash, Slam's
 * band) takes one {@code spear_element} hurt, once per cast.
 */
public final class ElementHooks {
    private ElementHooks() {
    }

    /** One use of an ability, with the elements it carries and what it has done so far. The caps start again with every cast. */
    public static final class Cast {
        private final ServerPlayer holder;
        private final Ability ability;
        private final int mask;
        /** The relics of the copy it was cast with (round 3 plan 3.7): bit 0 the Void Sigil, bit 1 the Heart of the End. */
        private final int relics;
        /** Whether this use is overcharged (round 3 plan 3.7: the Void Sigil bound, held past full charge): set once by the item at the release. */
        private boolean over;
        private final boolean enabled;
        private final double power;
        private final double strainScale;
        private final Map<Integer, Tally> tallies = new HashMap<>();
        private final Map<Integer, Fold> pending = new HashMap<>();
        private final Set<Integer> excluded = new HashSet<>();
        private Predicate<LivingEntity> avoid;
        private int splashes;
        private float healed, healedBoss;
        private boolean sandAny, anyHit, sent;
        private boolean deferControl;
        private final List<Integer> statusIds = new ArrayList<>();
        private final List<Integer> statusTicks = new ArrayList<>();

        private Cast(ServerPlayer holder, Ability ability, int mask, int relics) {
            this.holder = holder;
            this.ability = ability;
            this.relics = relics & TitanSpearLedger.RELIC_MASK;
            this.enabled = WakingConfig.sigilsEnabled() && WakingConfig.spearElementPower() > 0.0;
            this.mask = WakingConfig.sigilsEnabled() ? mask & 0x3F : 0;
            this.power = WakingConfig.spearElementPower();
            this.strainScale = WakingConfig.spearElementStrainScale();
        }

        /** The elements this use carries (bit per {@link Element}). */
        public int mask() {
            return mask;
        }

        public Ability ability() {
            return ability;
        }

        /** The relics of the copy this use was cast with (whatever {@code spearRelics} says: {@link #heart} applies the switch). */
        public int relics() {
            return relics;
        }

        /** Whether the Heart of the End works for this use: bound to the copy and {@code spearRelics} on (its shorter cooldown). */
        public boolean heart() {
            return TitanSpears.heartOn(relics);
        }

        /** Whether this use is overcharged: it rides in the tag of every effect the use sends ({@code WakingNet.sendSpearFx*}'s {@code over}). */
        public boolean over() {
            return over;
        }

        /** Marks this use as overcharged (or not); the item's release is the only caller, before the ability starts. Returns this. */
        public Cast over(boolean over) {
            this.over = over;
            return this;
        }

        public ServerPlayer holder() {
            return holder;
        }

        private boolean has(Element e) {
            return (mask & e.bit()) != 0;
        }

        /** Whether the elements do anything: some are carried, the layer is on, and the holder is still here. */
        private boolean live() {
            return enabled && mask != 0 && holder != null && !holder.isRemoved() && !holder.hasDisconnected();
        }

        Tally tally(LivingEntity target) {
            return tallies.computeIfAbsent(target.getId(), k -> new Tally());
        }

        /** Targets that must not be splashed (a Volley's planned targets), by entity id. */
        public void exclude(Iterable<Integer> ids) {
            for (int id : ids) excluded.add(id);
        }

        /** Targets that must not be splashed (a Dash's path: they take their own hit later). */
        public void avoid(Predicate<LivingEntity> predicate) {
            this.avoid = predicate;
        }

        /** Holds the control statuses (Earth, Ice, Sand) back from {@link #afterHit} until {@link #applyControl}: a pulled mob gets them when the pull ends. */
        public void deferControl(boolean defer) {
            this.deferControl = defer;
        }

        /** The ids of the targets a status landed on, at most five. */
        public int[] ids() {
            int[] out = new int[Math.min(statusIds.size(), SpearFx.MAX_LIST)];
            for (int i = 0; i < out.length; i++) out[i] = statusIds.get(i);
            return out;
        }

        /** The durations of those statuses in ticks, the same order. */
        public int[] ticks() {
            int[] out = new int[Math.min(statusTicks.size(), SpearFx.MAX_LIST)];
            for (int i = 0; i < out.length; i++) out[i] = statusTicks.get(i);
            return out;
        }

        public int statusCount() {
            return statusIds.size();
        }

        /** How many splash hurts this cast has made (test seam). */
        public int splashes() {
            return splashes;
        }

        /** HP this cast has healed its holder (test seam). */
        public float healed() {
            return healed;
        }

        /** The book of one target, or null (test seam). */
        public Tally tallyOf(int entityId) {
            return tallies.get(entityId);
        }

        private void note(LivingEntity target, int ticks) {
            int at = statusIds.indexOf(target.getId());
            if (at >= 0) {
                statusTicks.set(at, Math.max(statusTicks.get(at), ticks));
            } else if (statusIds.size() < SpearFx.MAX_LIST) {
                statusIds.add(target.getId());
                statusTicks.add(ticks);
            }
        }
    }

    // ---- 1. resolve --------------------------------------------------------------------------------------------

    /**
     * Reads once, when an ability starts, which elements it carries: the mask of the elements assigned to it in the ledger copy behind
     * {@code used} (0 when there is no copy or the switch is off), and the relics of that copy (round 3), which it notes for the holder's
     * life steal ({@link SpearSkills#noteCast}). The use also ends the holder's sigil session and starts his restlessness.
     */
    public static Cast resolve(ServerPlayer holder, ItemStack used, Ability ability) {
        SigilSessions.noteUse(holder);
        int mask = 0, relics = 0;
        if (used != null && !used.isEmpty()) {
            TitanSpearLedger.Copy copy = TitanSpears.bound(used, holder.server);
            if (copy != null) {
                if (WakingConfig.sigilsEnabled()) mask = copy.sigils().maskOn(ability.index()) & copy.sigSocketed();
                relics = copy.relics();
            }
        }
        SpearSkills.noteCast(holder, relics);
        return new Cast(holder, ability, mask, relics);
    }

    /**
     * A cast again for a thrown spear that was saved and loaded (its caps start afresh); null when its thrower is not here. It knows no
     * relics: the spear's own blows read them from the entity, its element splashes then steal no life.
     */
    public static Cast rebuild(Entity owner, Ability ability, int mask) {
        if (!(owner instanceof ServerPlayer holder) || holder.isRemoved() || holder.hasDisconnected()) return null;
        return new Cast(holder, ability, mask, 0);
    }

    /** The cooldown of an ability with the elements of {@code mask}: the config's, and the dual surcharge for two. */
    public static int cooldownTicks(Ability ability, int mask) {
        return ElementTable.dualCooldownTicks(mask, ability.cooldownTicks(), WakingConfig.spearDualCooldownSeconds());
    }

    // ---- 2. amount ----------------------------------------------------------------------------------------------

    private static boolean isTitan(LivingEntity e) {
        return e instanceof ColossusEntity c && c.isTitan();
    }

    /**
     * What one hit asks of its {@code hurt}: {@code base} plus Stone's share, a Shatter or the bosses' Strain, times Cracked's factor.
     * Only reads and plans; {@link #afterHit} books it once the hit has landed. Stone's share ignores armour: it arms the one-tick slot the
     * incoming-damage listener reads. A cast with no elements still returns {@code base} times Cracked, which an earlier cast of this
     * holder may have left on the target.
     */
    public static float amount(Cast cast, LivingEntity target, Role role, float base) {
        clearPierce();
        if (cast == null || target == null || role == Role.NONE || cast.holder == null || !cast.enabled) return base;
        float crack = ElementStatuses.crackFactor(target, cast.holder.getUUID());
        if (!cast.live()) return base * crack;
        boolean boss = role == Role.BURST_ONLY;
        Tally tally = cast.tally(target);
        Plan plan = tally.plan(base);
        Fold fold = new Fold();
        fold.base = base;
        float power = (float) cast.power;
        if (!boss) {
            if (cast.has(Element.STONE)) {
                fold.rider[Element.STONE.ordinal()] = plan.give(Element.STONE.ordinal(), ElementTable.STONE_SHARE * base * power);
                fold.pierce += fold.rider[Element.STONE.ordinal()];
            }
            if (cast.has(Element.ICE) && !tally.frozeHere && ElementStatuses.isFrozen(target)) {
                fold.rider[Element.ICE.ordinal()] = plan.give(Element.ICE.ordinal(), ElementTable.SHATTER_SHARE * base * power);
                fold.shatter = true;                                         // the freeze breaks even when the caps leave nothing for it
            }
        } else {
            boolean titan = isTitan(target);
            long now = TitanSpears.now(target.level().getServer());
            Long last = TITAN_LAST.get(target.getUUID());
            boolean gated = titan && last != null && now >= last && now - last < ElementTable.TITAN_GAP;
            if (!gated) {
                float scale = (float) cast.strainScale * power * (titan ? ElementTable.TITAN_STRAIN : 1F);
                for (Element e : Element.values()) {
                    if (!cast.has(e)) continue;
                    float give = plan.give(e.ordinal(), ElementTable.strainShare(e.ordinal()) * base * scale);
                    fold.rider[e.ordinal()] = give;
                    if (e == Element.STONE) fold.pierce += give;
                }
                fold.titanStrain = titan;
            }
        }
        fold.crack = crack;
        cast.pending.put(target.getId(), fold);
        float sum = fold.sum();
        if (fold.pierce > 0F && sum > 0F) armPierce(target, (sum - fold.pierce) / sum);
        return fold.total();
    }

    // the one-tick pierce slot: (target, tick, factor on the armour reduction)
    private static LivingEntity pierceTarget;
    private static long pierceTick;
    private static float pierceFactor = 1F;

    private static void armPierce(LivingEntity target, float factor) {
        pierceTarget = target;
        pierceTick = target.level().getGameTime();
        pierceFactor = factor;
    }

    private static void clearPierce() {
        pierceTarget = null;
    }

    /**
     * The armour reduction of the hit the slot was armed for is scaled by {@code base / (base + pierce)}: the unarmoured part (Stone's share)
     * is paid in full, the rest by armour as always. One tick, one target; anything else is left alone.
     */
    public static void onIncoming(LivingIncomingDamageEvent event) {
        LivingEntity target = pierceTarget;
        if (target == null || event.getEntity() != target) return;
        float factor = pierceFactor;
        boolean fresh = pierceTick == target.level().getGameTime();
        pierceTarget = null;
        if (!fresh || !(factor >= 0F && factor < 1F)) return;
        event.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reduction) -> reduction * factor);
    }

    // ---- 3. afterHit ----------------------------------------------------------------------------------------------

    private static final Map<UUID, Long> TITAN_LAST = new HashMap<>();

    /**
     * A hit of {@code site} was made on {@code target} ({@code hurt} says whether it landed). Books the hit in the cast's tally, breaks a
     * freeze a Shatter used, and applies what the elements do on a landed hit: Sea soaks, Ice chills (at most two stacks a cast, one more
     * on a Soaked target), Earth roots, Sand dusts, Stone cracks (after the hit), Grove heals and Sea splashes. A boss, colossus or the
     * Titan gets no status and no splash, only Sand's Speed for the holder and Grove's small healing. {@code dist} is the box distance
     * from the centre of the effect (Slam's two zones).
     */
    public static void afterHit(Cast cast, LivingEntity target, Role role, Site site, float base, boolean hurt, double dist) {
        clearPierce();
        if (cast == null || target == null) return;
        Fold fold = cast.pending.remove(target.getId());
        if (!hurt || fold == null || role == Role.NONE) return;
        Tally tally = cast.tally(target);
        tally.commit(fold);
        cast.anyHit = true;
        if (fold.titanStrain) TITAN_LAST.put(target.getUUID(), TitanSpears.now(target.level().getServer()));
        if (fold.shatter) ElementStatuses.consumeFreeze(target);
        if (!cast.live()) return;
        boolean boss = role == Role.BURST_ONLY;
        if (boss) {
            if (cast.has(Element.SAND)) cast.sandAny = true;
        } else {
            if (cast.has(Element.SEA)) {
                ElementStatuses.soak(target);
                cast.note(target, ElementTable.SOAKED_TICKS);
            }
            if (!cast.deferControl) applyControl(cast, target, role, site, dist);
            if (cast.has(Element.STONE)) {
                ElementStatuses.crack(target, cast.holder.getUUID(), ElementTable.crackedSeconds(cast.ability.index()));
                cast.note(target, (int) Math.round(ElementTable.crackedSeconds(cast.ability.index()) * 20.0));
            }
        }
        if (cast.has(Element.GROVE)) heal(cast, target, boss, site, tally);
        if (cast.has(Element.SEA) && !boss) splash(cast, target, site, base);
    }

    /**
     * Earth's root, Ice's Chill and Sand's dust on one target at one site: the control statuses. {@link #afterHit} runs it at once, a
     * pulled mob at the end of its pull. Returns whether a root landed (the chain then needs no Slowness).
     */
    public static boolean applyControl(Cast cast, LivingEntity target, Role role, Site site, double dist) {
        if (cast == null || !cast.live() || role != Role.PULL) return false;
        Tally tally = cast.tally(target);
        boolean rooted = false;
        if (cast.has(Element.EARTH)) {
            double seconds = ElementTable.rootSeconds(site, dist) * cast.power;
            if (site == Site.VOLLEY) {
                tally.rootSeconds = Math.min(ElementTable.VOLLEY_ROOT_MAX, tally.rootSeconds + seconds);
                seconds = tally.rootSeconds;
            }
            if (ElementStatuses.root(target, seconds)) {
                rooted = true;
                cast.note(target, (int) Math.round(seconds * 20.0));
            }
        }
        if (cast.has(Element.ICE)) {
            boolean soaked = ElementStatuses.isSoaked(target);
            int give = tally.giveChill(ElementTable.chillStacks(site, dist), soaked);
            if (give > 0) {
                ElementStatuses.ChillResult r = ElementStatuses.chill(target, give);
                if (r.froze()) tally.frozeHere = true;
                cast.note(target, r.froze() ? ElementTable.FREEZE_TICKS : ElementTable.CHILL_TICKS);
            }
        }
        if (cast.has(Element.SAND) && (site != Site.VOLLEY || tally.landed == 1)) {
            if (ElementStatuses.dust(target, ElementTable.dustSeconds(site) * cast.power)) {
                cast.sandAny = true;
                cast.note(target, (int) Math.round(ElementTable.dustSeconds(site) * 20.0));
            }
        }
        return rooted;
    }

    private static void heal(Cast cast, LivingEntity target, boolean boss, Site site, Tally tally) {
        float hp = ElementTable.healHp(site) * (float) cast.power;
        if (hp <= 0F) return;
        if (tally.healed && cast.ability != Ability.VOLLEY) return;              // once per target, but a Volley heals per shard
        if (target instanceof Player) hp *= 0.5F;
        float room = ElementTable.healCap(cast.ability.index()) - cast.healed;
        if (boss) room = Math.min(room, (isTitan(target) ? ElementTable.GROVE_TITAN_CAP : ElementTable.GROVE_BOSS_CAP) - cast.healedBoss);
        float give = Math.min(hp, room);
        if (!(give > 0F)) return;
        cast.holder.heal(give);
        cast.healed += give;
        if (boss) cast.healedBoss += give;
        tally.healed = true;
    }

    // ---- splash (Sea) -------------------------------------------------------------------------------------------

    private static double segmentDistance(Vec3 a, Vec3 b, Vec3 p) {
        Vec3 ab = b.subtract(a);
        double len2 = ab.lengthSqr();
        double t = len2 < 1.0E-9 ? 0.0 : Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / len2));
        return p.distanceTo(a.add(ab.scale(t)));
    }

    /** Sea's splash: a share of the source hit to up to a few other enemies near it, one {@code spear_element} hurt each, once per cast. */
    private static void splash(Cast cast, LivingEntity source, Site site, float base) {
        float share = ElementTable.splashShare(site);
        int count = ElementTable.splashTargets(site);
        int cap = ElementTable.splashCap(cast.ability.index());
        if (share <= 0F || count <= 0 || cast.splashes >= cap || !(source.level() instanceof ServerLevel level)) return;
        Vec3 centre = source.getBoundingBox().getCenter();
        Vec3 from = cast.holder.getEyePosition();
        AABB area = source.getBoundingBox().inflate(ElementTable.SPLASH_RADIUS);
        if (site == Site.CHAIN) area = area.minmax(new AABB(from, from).inflate(0.1)).inflate(0.5);
        List<LivingEntity> candidates = new ArrayList<>();
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (l == source || l == cast.holder || SpearTargets.roleOf(l, cast.holder) != Role.PULL) continue;
            Tally t = cast.tallies.get(l.getId());
            if (t != null && (t.hit || t.splashed)) continue;
            if (cast.excluded.contains(l.getId()) || cast.avoid != null && cast.avoid.test(l)) continue;
            Vec3 at = l.getBoundingBox().getCenter();
            double d = site == Site.CHAIN ? segmentDistance(from, centre, at) : at.distanceTo(centre);
            if (d > ElementTable.SPLASH_RADIUS) continue;
            candidates.add(l);
        }
        candidates.sort(Comparator.comparingDouble(l -> l.distanceToSqr(source)));
        DamageSource src = SpearSkills.source(level, SpearDamage.SPEAR_ELEMENT, cast.holder);
        if (cast.relics != 0) SpearSkills.noteCast(cast.holder, cast.relics);   // a splash long after the cast still knows its relics
        int done = 0;
        for (LivingEntity l : candidates) {
            if (done >= count || cast.splashes >= cap) break;
            float amount = ElementTable.splashAmount(share, base, cast.power) * SpearTargets.damageScale(l);
            if (!SpearSkills.hurt(l, src, amount)) continue;
            cast.tally(l).splashed = true;
            cast.splashes++;
            done++;
            ElementStatuses.soak(l);
            cast.note(l, ElementTable.SOAKED_TICKS);
        }
    }

    /**
     * Sea's Slam band: everything the slam's own radius did not reach, out to two blocks further, takes {@link ElementTable#SLAM_BAND_SHARE}
     * of the edge hit and a 0.6 push outward by hand (never a rooted target, never a boss). One {@code spear_element} hurt each, once per cast.
     * Returns how many it hurt.
     */
    public static int slamBand(Cast cast, ServerLevel level, Vec3 at, double radius, float edgeHit) {
        if (cast == null || !cast.live() || !cast.has(Element.SEA)) return 0;
        AABB area = new AABB(at, at).inflate(radius + 2.5);
        DamageSource src = SpearSkills.source(level, SpearDamage.SPEAR_ELEMENT, cast.holder);
        if (cast.relics != 0) SpearSkills.noteCast(cast.holder, cast.relics);
        int hurt = 0;
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (l == cast.holder || SpearTargets.roleOf(l, cast.holder) != Role.PULL) continue;
            Tally t = cast.tallies.get(l.getId());
            if (t != null && (t.hit || t.splashed)) continue;
            double d = SpearMotion.distanceToBox(l.getBoundingBox(), at);
            if (d <= radius || d > radius + 2.0) continue;
            float amount = ElementTable.splashAmount(ElementTable.SLAM_BAND_SHARE, edgeHit, cast.power) * SpearTargets.damageScale(l);
            Vec3 before = l.getDeltaMovement();
            if (!SpearSkills.hurt(l, src, amount)) continue;
            l.setDeltaMovement(before);
            cast.tally(l).splashed = true;
            hurt++;
            ElementStatuses.soak(l);
            cast.note(l, ElementTable.SOAKED_TICKS);
            if (l.isAlive() && !ElementStatuses.isHeld(l)) {
                Vec3 out = new Vec3(l.getX() - at.x, 0.0, l.getZ() - at.z);
                if (out.lengthSqr() > 1.0E-6) {
                    double resist = Math.max(0.0, Math.min(1.0, l.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
                    Vec3 push = out.normalize().scale(0.6 * (1.0 - resist));
                    l.setDeltaMovement(l.getDeltaMovement().add(push));
                    l.hurtMarked = true;
                }
            }
        }
        cast.splashes += hurt;
        return hurt;
    }

    // ---- 4. finish ---------------------------------------------------------------------------------------------------

    /**
     * Closes a cast at {@code at}: Sand's Speed I for the holder if it dusted anyone (or hit a boss), the allies' Regeneration after a Rift or a
     * Slam, and - for the Rift, the Dash and the Volley - the one {@code ELEMENT_APPLY} that tells the clients which statuses landed. The Chain
     * and the Slam carry their targets in their own packets ({@link Cast#ids}). Safe to call twice.
     */
    public static void finish(Cast cast, ServerLevel level, Vec3 at) {
        if (cast == null || cast.sent) return;
        cast.sent = true;
        if (!cast.live()) return;
        ServerPlayer holder = cast.holder;
        if (cast.anyHit && cast.has(Element.SAND) && cast.sandAny) {
            holder.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ElementTable.SAND_SPEED_TICKS, 0, true, true));
        }
        int regen = ElementTable.regenTicks(cast.ability.index());
        if (cast.anyHit && cast.has(Element.GROVE) && regen > 0) regenAllies(cast, level, at, regen);
        if (cast.ability.index() <= 2 && cast.statusCount() > 0) {
            WakingNet.sendSpearFx(level, new SpearFx(SpearFx.ELEMENT_APPLY, holder.getId(), at, holder.position(), cast.ids(), cast.ticks(),
                    level.random.nextLong()), cast.mask, cast.over);
        }
    }

    private static void regenAllies(Cast cast, ServerLevel level, Vec3 at, int ticks) {
        ServerPlayer holder = cast.holder;
        AABB area = new AABB(at, at).inflate(6.0);
        for (LivingEntity l : level.getEntitiesOfClass(LivingEntity.class, area)) {
            if (cast.tallies.containsKey(l.getId()) || !isAlly(holder, l)) continue;
            l.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ticks, 0, true, true));
        }
    }

    /**
     * Whom Grove helps (sigil plan 2, rule 8): a player on the holder's scoreboard team, or any player he cannot hurt (PvP off), and his tamed
     * animals; never an entity the spear would hit (a {@code PULL} role), and never the holder himself.
     */
    public static boolean isAlly(ServerPlayer holder, LivingEntity other) {
        if (other == holder) return false;
        boolean ally = other instanceof Player p ? holder.isAlliedTo(p) || !holder.server.isPvpAllowed()
                : other instanceof TamableAnimal pet && holder.getUUID().equals(pet.getOwnerUUID());
        return ally && SpearTargets.roleOf(other, holder) != Role.PULL;
    }

    // ---- housekeeping ------------------------------------------------------------------------------------------------

    public static void onServerStopped(ServerStoppedEvent event) {
        TITAN_LAST.clear();
        clearPierce();
    }

    /** Forget what the layer remembers (a probe starting afresh). */
    public static void clearAll() {
        TITAN_LAST.clear();
        clearPierce();
    }
}
