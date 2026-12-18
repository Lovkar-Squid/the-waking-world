package me.lovkar.wwspearabilities;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.compat.HubZone;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearPower;
import me.lovkar.wakingworld.titanspear.SpearReady;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.EntityInvulnerabilityCheckEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear round 2, chunk W1 (the ability frame), on the dedicated rig - so the scope is the
 * limited one. The steps (docs/PLAN-TITAN-SPEAR-2.md, W1):
 * <ol start="0">
 *   <li>setup, the config numbers, the damage types, their tags and death lines, the hub's unsellable tag file;</li>
 *   <li>an R1 stack (a mark and a state, nothing else) gets the defaults, through save and load too;</li>
 *   <li>{@code SetSpearAbility} ({@code TitanSpears.setAbility}): refuses a locked index, a hollow spear, a repeat within 4 ticks,
 *       takes the unlocks from the ledger and not from the stack, and sets the very same stack object; the operator commands;</li>
 *   <li>a throw writes {@code readyAt[0] = now + 160} and {@code lockUntil = now + 10} onto the stack, a second use is refused,
 *       the Chain and the Slam answer "locked", an off-hand spear only throws; the burst's death line names the thrower, and a
 *       husk in this probe's own {@code spear_safe} tag is left alone;</li>
 *   <li>an ownerless burst uses {@code void_rift_wild};</li>
 *   <li>the direct hit flies through what no ability may hit (a husk in the probe's {@code spear_safe} tag, a villager) and
 *       lands on the zombie behind them;</li>
 *   <li>4c: it flies through an armour stand and an item frame in the probe's {@code spear_safe} tag (the tag holds for what is not
 *       alive too), and a protection that cancels its {@code ProjectileImpactEvent} keeps a glow frame's item and a zombie's
 *       health: the rift opens there with no blow; then a protection's refusals move nobody: a zombie the burst cannot hurt
 *       ({@code EntityInvulnerabilityCheckEvent}) is neither pulled nor pushed, one whose damage is cancelled
 *       ({@code LivingIncomingDamageEvent}) is not pushed, one Lovkar Hub's safe zone keeps from harm (its rule answers through
 *       {@code HubZone}'s test seam, its listener cancels the blow) is neither pulled, nor hurt, nor pushed, the zombie whose
 *       impact was cancelled is not pulled, and a control is pulled, hurt and pushed;</li>
 *   <li>after 160 ticks the same stack can be used again.</li>
 * </ol>
 * The FakePlayer facts of the plan's common rules apply. Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearabilities")
public class SpearAbilities {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearabilities");
    private static final String TAG = "[spearabilities] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final int STEP_LIMIT = 700;

    private interface Step {
        boolean run(ServerLevel level) throws Exception;
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private int tick;
    private int stepIndex;
    private int stepStart;
    private int ph;
    private int failures;

    private FakePlayer a, b;
    private TitanSpearLedger.Copy c1, c2;
    private TitanSpearItem item;
    private final List<Entity> scrap = new ArrayList<>();

    // the owned burst
    private ItemStack stackT;
    private ThrownTitanSpear spearA;
    private Zombie target, victim, control;
    private Husk husk;
    private Vec3 huskStart;
    private long throwTime;
    private SpearReady readyAtThrow;
    private int lastRt = -1;
    private float controlBefore, targetBefore;

    // the ownerless burst
    private ThrownTitanSpear wild;
    private Zombie victim2, target2;
    private Husk husk2;
    private Vec3 husk2Start;
    private float husk2Before;
    private int lastRt2 = -1;

    // the direct hit through the spared
    private ThrownTitanSpear through;
    private Husk safeHusk;
    private Villager villager;
    private Zombie behind;

    // 4c. the tag on what is not alive, and a protection's refusals
    private ThrownTitanSpear frameThrow, refuseThrow;
    private ArmorStand stand;
    private ItemFrame safeFrame;
    private GlowItemFrame cancelFrame;
    private Zombie cancelled, guarded, refused, pulled, zoned;
    private Vec3 cancelledAt, guardedAt, refusedAt, pulledAt, zonedAt, refusedBefore, pulledBefore;
    private final Set<Integer> cancelIds = new HashSet<>();
    private int impactSeen;
    private int lastRt3 = -1;

    // the frame
    private ItemStack held;
    /** The game time of the last accepted change, the clock the 4-tick gap is kept in. */
    private long setNow;

    public SpearAbilities(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("data", this::data);
        add("defaults", this::defaults);
        add("set ability", this::setAbility);
        add("commands", this::commands);
        add("owned throw and burst", this::ownedBurst);
        add("ownerless burst", this::wildBurst);
        add("direct hit", this::directHit);
        add("4c frames", this::frames);
        add("4c refusals", this::refusals);
        add("cooldown over", this::cooldownOver);
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onImpact);
        NeoForge.EVENT_BUS.addListener(this::onInvulnerable);
        NeoForge.EVENT_BUS.addListener(this::onIncoming);
    }

    /** A protection mod's way with projectiles: the spear's impact on the entities this probe names is cancelled. */
    private void onImpact(final ProjectileImpactEvent e) {
        if (e.getProjectile() instanceof ThrownTitanSpear && e.getRayTraceResult() instanceof EntityHitResult hit && cancelIds.contains(hit.getEntity().getId())) {
            impactSeen++;
            e.setCanceled(true);
        }
    }

    /** A protection that says ahead of any blow that an entity cannot be hurt. */
    private void onInvulnerable(final EntityInvulnerabilityCheckEvent e) {
        if (guarded != null && e.getEntity() == guarded) e.setInvulnerable(true);
    }

    /** A protection that only refuses the blow itself, when it comes; and the hub's listener for the one in its zone. */
    private void onIncoming(final LivingIncomingDamageEvent e) {
        if (refused != null && e.getEntity() == refused) e.setCanceled(true);
        if (zoned != null && e.getEntity() == zoned) e.setCanceled(true);
    }

    private void add(final String name, final Step step) {
        names.add(name);
        steps.add(step);
    }

    private void onTick(final ServerTickEvent.Post event) {
        tick++;
        if (stepIndex >= steps.size()) return;
        final MinecraftServer server = event.getServer();
        final ServerLevel level = server.overworld();
        try {
            if (stepIndex == 0 && tick < 60) return;
            boolean done = steps.get(stepIndex).run(level);
            if (!done && tick - stepStart > STEP_LIMIT) {
                check("step '" + names.get(stepIndex) + "' finishes", false, "abandoned after " + STEP_LIMIT + " ticks in phase " + ph);
                done = true;
            }
            if (done) {
                stepIndex++;
                stepStart = tick;
                ph = 0;
                if (stepIndex >= steps.size()) finish(level);
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION", t);
            LOG.info(TAG + "RESULT spearabilities: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    private int n() {
        return tick - stepStart;
    }

    // ---- setup --------------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        level.setDayTime(18000);
        server.setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);        // the rig is peaceful, which removes hostile mobs at once
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        TitanSpears.countFakePlayersForTest = true;
        item = (TitanSpearItem) WakingItems.TITAN_SPEAR.get();
        a = fake(level, "AbilA");
        b = fake(level, "AbilB");
        TitanSpears.playersForTest.put(a.getUUID(), a);
        TitanSpears.playersForTest.put(b.getUUID(), b);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "AbilA", 5, 0, 0, 0);
        c2 = ledger.claim(true, b.getUUID(), "AbilB", 5, 0, 0, 0);
        check("setup: a dedicated server, so the limited scope, two copies, and the spear's own config numbers",
                server.isDedicatedServer() && TitanSpears.limited(server) && ledger.count() == 2 && WakingConfig.spearCooldown() == 8
                        && WakingConfig.spearDashCooldown() == 6 && WakingConfig.spearVolleyCooldown() == 7 && WakingConfig.spearChainCooldown() == 8
                        && WakingConfig.spearSlamCooldown() == 12 && WakingConfig.spearPvpScale() == 0.7 && !WakingConfig.spearRiftHitsPlayers(),
                "dedicated " + server.isDedicatedServer() + ", limited " + TitanSpears.limited(server) + ", count " + ledger.count()
                        + ", cooldowns " + WakingConfig.spearCooldown() + "/" + WakingConfig.spearDashCooldown() + "/" + WakingConfig.spearVolleyCooldown() + "/"
                        + WakingConfig.spearChainCooldown() + "/" + WakingConfig.spearSlamCooldown() + ", pvp scale " + WakingConfig.spearPvpScale());
        check("setup: the seam finds a FakePlayer that the player list does not",
                TitanSpears.playerOf(server, a.getUUID()) == a && server.getPlayerList().getPlayer(a.getUUID()) == null,
                "seam " + (TitanSpears.playerOf(server, a.getUUID()) == a) + ", player list " + (server.getPlayerList().getPlayer(a.getUUID()) != null));
        platform(level);
        return true;
    }

    // ---- 0. data: damage types, tags, death lines, the hub's file --------------------------------------------------

    private boolean data(final ServerLevel level) throws Exception {
        final String lang;
        try (var in = WakingWorld.class.getResourceAsStream("/assets/wakingworld/lang/en_us.json")) {
            lang = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        final var types = List.of(SpearDamage.VOID_RIFT, SpearDamage.VOID_RIFT_WILD, SpearDamage.VOID_DASH, SpearDamage.VOID_SHARD, SpearDamage.VOID_CHAIN, SpearDamage.VOID_SLAM);
        final Zombie dummy = EntityType.ZOMBIE.create(level);
        final List<String> bad = new ArrayList<>();
        for (var type : types) {
            final DamageSource source = SpearDamage.of(level, type, dummy, a);
            final String id = type.location().getPath();
            final boolean ok = !source.is(DamageTypeTags.IS_PROJECTILE) && source.getEntity() == a
                    && source.getLocalizedDeathMessage((LivingEntity) dummy).getContents() instanceof TranslatableContents t
                    && ("death.attack.wakingworld." + id).equals(t.getKey()) && lang.contains("\"death.attack.wakingworld." + id + "\"");
            if (!ok) bad.add(id);
            if (!id.equals("void_rift_wild") && !lang.contains("\"death.attack.wakingworld." + id + ".item\"")) bad.add(id + ".item");
        }
        check("0 damage types: the rift, the wild rift, dash, shard, chain and slam are registered, no projectile, each has its death line with the holder in it, and its .item line",
                bad.isEmpty(), bad.isEmpty() ? "all " + types.size() : "wrong: " + bad);
        final DamageSource shard = SpearDamage.of(level, SpearDamage.VOID_SHARD, dummy, a);
        final DamageSource rift = SpearDamage.of(level, SpearDamage.VOID_RIFT, dummy, a);
        check("0 tag: only void_shard is in minecraft:bypasses_cooldown (the shards land through hurt-immunity)",
                shard.is(DamageTypeTags.BYPASSES_COOLDOWN) && !rift.is(DamageTypeTags.BYPASSES_COOLDOWN),
                "shard " + shard.is(DamageTypeTags.BYPASSES_COOLDOWN) + ", rift " + rift.is(DamageTypeTags.BYPASSES_COOLDOWN));
        check("0 lang: the rift's .player line is gone, the wild rift has one, the ability names and the refusal lines exist",
                !lang.contains("\"death.attack.wakingworld.void_rift.player\"") && lang.contains("\"death.attack.wakingworld.void_rift_wild.player\"")
                        && lang.contains("\"chat.wakingworld.titan_spear.locked\"") && lang.contains("\"chat.wakingworld.titan_spear.cooling\"")
                        && lang.contains("\"chat.wakingworld.titan_spear.busy\"") && lang.contains("\"chat.wakingworld.titan_spear.foreign\"")
                        && lang.contains("\"item.wakingworld.titan_spear.ability.sky_slam\""),
                "ok");
        String hub = "";
        try (var in = WakingWorld.class.getResourceAsStream("/data/lovkar_hub/tags/item/unsellable.json")) {
            if (in != null) hub = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        check("0 hub: data/lovkar_hub/tags/item/unsellable.json is shipped, replace false, the spear not required",
                hub.contains("\"replace\": false") && hub.contains("wakingworld:titan_spear") && hub.contains("\"required\": false"), hub.replace('\n', ' '));
        return true;
    }

    // ---- 1. an R1 stack gets the defaults -------------------------------------------------------------------------

    private boolean defaults(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        // what round 1 made: a mark and a state, no ability, no cooldown, no power
        final ItemStack r1 = new ItemStack(WakingItems.TITAN_SPEAR.get());
        r1.set(WakingComponents.TITAN_SPEAR_MARK.get(), c1.mark());
        r1.set(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        final var saved = r1.save(level.registryAccess());
        final ItemStack back = ItemStack.parse(level.registryAccess(), saved).orElseThrow();
        final boolean none = !back.has(WakingComponents.TITAN_SPEAR_ABILITY.get()) && !back.has(WakingComponents.TITAN_SPEAR_READY.get())
                && !back.has(WakingComponents.TITAN_SPEAR_POWER.get());
        check("1 defaults: an R1 stack loads with no new component, reads as the Rift, no cooldown, Awakening I with Rift and Dash",
                none && TitanSpearItem.selected(back) == Ability.RIFT && TitanSpearItem.mirror(back).equals(SpearPower.MARKED)
                        && back.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).equals(SpearReady.NONE)
                        && back.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).check(Ability.RIFT, 12345L) == SpearReady.Check.OK,
                "no new components " + none + ", selected " + TitanSpearItem.selected(back) + ", mirror " + TitanSpearItem.mirror(back));
        final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
        check("1 defaults: an unmarked stack reads as Awakening IV with all five", TitanSpearItem.mirror(bare).equals(SpearPower.UNMARKED),
                "mirror " + TitanSpearItem.mirror(bare));
        // the server writes the mirror on the stack's next tick, from the ledger
        item.inventoryTick(back, level, a, 0, true);
        final SpearPower power = back.get(WakingComponents.TITAN_SPEAR_POWER.get());
        check("1 defaults: the stack's tick writes the ledger's mirror (level 1, mask 0b00011, its holder A) onto it",
                power != null && power.level() == 1 && power.unlocked() == 0b00011 && power.holder().equals(java.util.Optional.of(a.getUUID()))
                        && "AbilA".equals(power.holderName()) && power.equals(TitanSpears.powerOf(back, server)),
                "power " + power);
        // an R1 stack can be thrown as it always could
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
        a.getInventory().setItem(3, back);
        a.getInventory().selected = 3;
        final InteractionResultHolder<ItemStack> use = item.use(level, a, InteractionHand.MAIN_HAND);
        a.stopUsingItem();
        check("1 defaults: use() on that stack starts the wind-up as in round 1", use.getResult() == InteractionResult.CONSUME, "result " + use.getResult());
        // the new components survive save and load, equal
        final ItemStack full = TitanSpears.makeStack(server, c1);
        full.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), 1);
        full.set(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE.used(Ability.DASH, 5000L, 120));
        final ItemStack full2 = ItemStack.parse(level.registryAccess(), full.save(level.registryAccess())).orElseThrow();
        check("1 defaults: ability, ready and power persist through save and load",
                ItemStack.isSameItemSameComponents(full, full2) && full2.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 1
                        && full2.get(WakingComponents.TITAN_SPEAR_READY.get()).readyAt(Ability.DASH) == 5120L && full2.has(WakingComponents.TITAN_SPEAR_POWER.get()),
                "same " + ItemStack.isSameItemSameComponents(full, full2));
        a.getInventory().setItem(3, ItemStack.EMPTY);
        return true;
    }

    // ---- 2. SetSpearAbility -----------------------------------------------------------------------------------------

    private boolean setAbility(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                TitanSpears.forgetSets(a.getUUID());
                a.getInventory().selected = 0;
                a.getInventory().setItem(0, ItemStack.EMPTY);
                final var none = TitanSpears.setAbility(a, 1);
                held = TitanSpears.makeStack(server, c1);
                a.getInventory().setItem(3, held);
                a.getInventory().selected = 3;
                final var locked2 = TitanSpears.setAbility(a, Ability.VOLLEY.index());
                final var locked3 = TitanSpears.setAbility(a, Ability.CHAIN.index());
                final var locked4 = TitanSpears.setAbility(a, Ability.SLAM.index());
                final var bad1 = TitanSpears.setAbility(a, 5);
                final var bad2 = TitanSpears.setAbility(a, -1);
                check("2 set: no spear in the main hand, an index outside 0-4, and the three abilities Awakening I has not unlocked are all refused and change nothing",
                        none == TitanSpears.SetResult.NO_SPEAR && locked2 == TitanSpears.SetResult.LOCKED && locked3 == TitanSpears.SetResult.LOCKED
                                && locked4 == TitanSpears.SetResult.LOCKED && bad1 == TitanSpears.SetResult.BAD_INDEX && bad2 == TitanSpears.SetResult.BAD_INDEX
                                && !held.has(WakingComponents.TITAN_SPEAR_ABILITY.get()),
                        "empty hand " + none + ", volley " + locked2 + ", chain " + locked3 + ", slam " + locked4 + ", 5 " + bad1 + ", -1 " + bad2);
                // the server asks the ledger: a stack that claims everything is unlocked still gets the ledger's answer
                held.set(WakingComponents.TITAN_SPEAR_POWER.get(), SpearPower.UNMARKED);
                final var tampered = TitanSpears.setAbility(a, Ability.SLAM.index());
                check("2 set: the unlocks come from the ledger, not from the stack: a stack whose power says IV with all five still cannot select the Slam at Awakening I",
                        tampered == TitanSpears.SetResult.LOCKED && !held.has(WakingComponents.TITAN_SPEAR_ABILITY.get()), "result " + tampered);
                item.inventoryTick(held, level, a, 3, true);
                check("2 set: its next tick writes the ledger's mirror back over the lie", held.get(WakingComponents.TITAN_SPEAR_POWER.get()).level() == 1
                                && held.get(WakingComponents.TITAN_SPEAR_POWER.get()).unlocked() == 0b00011,
                        "power " + held.get(WakingComponents.TITAN_SPEAR_POWER.get()));
                // a hollow spear
                final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
                item.inventoryTick(bare, level, a, 4, false);
                a.getInventory().setItem(4, bare);
                a.getInventory().selected = 4;
                final var hollow = TitanSpears.setAbility(a, Ability.DASH.index());
                check("2 set: a hollow spear (never won here) is refused", hollow == TitanSpears.SetResult.HOLLOW && !bare.has(WakingComponents.TITAN_SPEAR_ABILITY.get()),
                        "state " + bare.get(WakingComponents.TITAN_SPEAR_STATE.get()) + ", result " + hollow);
                a.getInventory().setItem(4, ItemStack.EMPTY);
                a.getInventory().selected = 3;
                // a running lock refuses
                held.set(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE.withLock(TitanSpears.now(server) + 5));
                final var busy = TitanSpears.setAbility(a, Ability.DASH.index());
                held.remove(WakingComponents.TITAN_SPEAR_READY.get());
                check("2 set: while the global lock runs (an ability was just used) nothing can be selected", busy == TitanSpears.SetResult.BUSY, "result " + busy);
                // the good case: the same object is written
                final var ok = TitanSpears.setAbility(a, Ability.DASH.index());
                setNow = TitanSpears.now(server);
                check("2 set: Void Dash (unlocked at Awakening I) is set on the very stack object in the main hand",
                        ok == TitanSpears.SetResult.SET && a.getMainHandItem() == held && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 1
                                && TitanSpearItem.selected(held) == Ability.DASH,
                        "result " + ok + ", same object " + (a.getMainHandItem() == held) + ", component " + held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()));
                final var repeat = TitanSpears.setAbility(a, Ability.RIFT.index());
                check("2 set: a second change in the same tick is refused (one per 4 ticks) and changes nothing",
                        repeat == TitanSpears.SetResult.REPEAT && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 1, "result " + repeat);
                ph = 1;
            }
            case 1 -> {
                // the gap is 4 ticks, not just "not in the same tick": 3 ticks later is still a repeat
                final long gap = TitanSpears.now(server) - setNow;
                if (gap < 3) return false;
                final var early = TitanSpears.setAbility(a, Ability.RIFT.index());
                check("2 set: 3 ticks after a change the next one is still refused as a repeat",
                        gap == 3 && early == TitanSpears.SetResult.REPEAT && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 1,
                        "after " + gap + " ticks: " + early);
                ph = 2;
            }
            case 2 -> {
                final long gap = TitanSpears.now(server) - setNow;
                if (gap < 4) return false;
                final var again = TitanSpears.setAbility(a, Ability.RIFT.index());
                check("2 set: 4 ticks after it the next change goes through (back to the Rift)",
                        gap == 4 && again == TitanSpears.SetResult.SET && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 0,
                        "after " + gap + " ticks: " + again);
                // the level op: Awakening III unlocks the chain, in the ledger; the stack follows on its tick
                TitanSpears.forgetSets(a.getUUID());
                TitanSpears.setLevel(server, true, c1.n(), 3);
                item.inventoryTick(held, level, a, 3, true);
                final var chain = TitanSpears.setAbility(a, Ability.CHAIN.index());
                check("2 set: after the level op to III the ledger says mask 0b01111, the stack mirrors it and the Chain can be selected",
                        c1.level() == 3 && c1.unlocked() == 0b01111 && held.get(WakingComponents.TITAN_SPEAR_POWER.get()).unlocked() == 0b01111
                                && chain == TitanSpears.SetResult.SET && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 3,
                        "level " + c1.level() + ", mask " + c1.unlocked() + ", chain " + chain);
                TitanSpears.forgetSets(a.getUUID());
                final var slam = TitanSpears.setAbility(a, Ability.SLAM.index());
                check("2 set: and the Slam is refused as locked at III", slam == TitanSpears.SetResult.LOCKED && held.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 3,
                        "result " + slam);
                // down again: the Chain is locked at once
                TitanSpears.setLevel(server, true, c1.n(), 1);
                item.inventoryTick(held, level, a, 3, true);
                final var chain2 = TitanSpears.setAbility(a, Ability.CHAIN.index());
                check("2 set: back at Awakening I the Chain is locked again, the stack mirrors mask 0b00011",
                        c1.level() == 1 && chain2 == TitanSpears.SetResult.LOCKED && held.get(WakingComponents.TITAN_SPEAR_POWER.get()).unlocked() == 0b00011,
                        "level " + c1.level() + ", result " + chain2);
                held.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0);
                a.getInventory().setItem(3, ItemStack.EMPTY);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 2b. the operator commands ---------------------------------------------------------------------------------

    private boolean commands(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final ItemStack s = TitanSpears.makeStack(server, c1);
        a.getInventory().setItem(3, s);
        a.getInventory().selected = 3;
        run(server.createCommandSourceStack().withPermission(2), "wakingworld titanspear level 1 2");
        final boolean two = c1.level() == 2 && c1.unlocked() == 0b00111;
        run(server.createCommandSourceStack().withPermission(2), "wakingworld titanspear level 1 9");
        run(server.createCommandSourceStack().withPermission(2), "wakingworld titanspear level 99 3");
        run(server.createCommandSourceStack().withPermission(2), "wakingworld titanspear level free 1 3");
        final boolean untouched = c1.level() == 2 && c2.level() == 1 && TitanSpearLedger.get(server).copy(false, 1) == null;
        check("2 level op: `level 1 2` puts copy I/5 at Awakening II (mask 0b00111); a level of 9, a copy that does not exist and a free copy that does not exist change nothing",
                two && untouched, "level " + c1.level() + ", mask " + c1.unlocked() + ", copy 2 at " + c2.level());
        run(server.createCommandSourceStack().withPermission(0), "wakingworld titanspear level 1 4");
        check("2 level op: below permission 2 it is refused", c1.level() == 2, "level " + c1.level());
        // the ability op works on the main hand of the operator who types it, through the same checks as the wheel
        item.inventoryTick(s, level, a, 3, true);
        run(a.createCommandSourceStack().withPermission(2), "wakingworld titanspear ability 2");
        check("2 ability op: `ability 2` selects the Volley on the spear in the operator's hand (unlocked at II)",
                s.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) != null && s.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 2,
                "component " + s.get(WakingComponents.TITAN_SPEAR_ABILITY.get()));
        run(a.createCommandSourceStack().withPermission(2), "wakingworld titanspear ability 4");
        check("2 ability op: `ability 4` (Slam, locked at II) is refused", s.get(WakingComponents.TITAN_SPEAR_ABILITY.get()) == 2,
                "component " + s.get(WakingComponents.TITAN_SPEAR_ABILITY.get()));
        TitanSpears.setLevel(server, true, c1.n(), 1);
        TitanSpears.forgetSets(a.getUUID());
        a.getInventory().setItem(3, ItemStack.EMPTY);
        return true;
    }

    // ---- 3. an owned throw: cooldown on the stack, the burst's death line, spear_safe --------------------------------

    private boolean ownedBurst(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        switch (ph) {
            case 0 -> {
                stackT = TitanSpears.makeStack(server, c1);
                a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, -90F, 0F);
                a.getInventory().setItem(3, stackT);
                a.getInventory().selected = 3;
                target = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, SZ + 0.5);
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                target.setHealth(100F);
                victim = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, SZ + 3.5);
                victim.setHealth(5F);
                control = mob(level, EntityType.ZOMBIE, SX + 12.5, FLOOR + 1, SZ + 3.5);
                husk = mob(level, EntityType.HUSK, SX + 10.5, FLOOR + 1, SZ - 3.5);
                huskStart = husk.position();
                check("3 spear_safe: a husk is hostile, but this probe's own spear_safe tag makes its role NONE; a zombie is still PULL",
                        husk.getType().is(SpearTargets.SAFE) && SpearTargets.roleOf(husk, a) == SpearTargets.Role.NONE && SpearTargets.roleOf(control, a) == SpearTargets.Role.PULL,
                        "husk in the tag " + husk.getType().is(SpearTargets.SAFE) + ", husk role " + SpearTargets.roleOf(husk, a) + ", zombie role " + SpearTargets.roleOf(control, a));
                // the selected ability is not the Rift and cannot fire yet (the Chain: not unlocked at Awakening I, not built): nothing is thrown
                stackT.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.CHAIN.index());
                item.releaseUsing(stackT, level, a, TitanSpearItem.USE_DURATION - 20);
                final InteractionResultHolder<ItemStack> useDash = item.use(level, a, InteractionHand.MAIN_HAND);
                a.stopUsingItem();
                check("3 locked: with the Chain selected (locked at Awakening I) a release throws nothing and use() is refused; the stack stays and no cooldown is written",
                        spearsOf(level, a).isEmpty() && a.getInventory().getItem(3) == stackT && useDash.getResult() == InteractionResult.FAIL
                                && !stackT.has(WakingComponents.TITAN_SPEAR_READY.get()),
                        "entities " + spearsOf(level, a).size() + ", use " + useDash.getResult() + ", ready " + stackT.get(WakingComponents.TITAN_SPEAR_READY.get()));
                // an off-hand spear only throws, whatever is selected in it
                a.setItemInHand(InteractionHand.OFF_HAND, stackT);
                a.getInventory().setItem(3, ItemStack.EMPTY);
                final InteractionResultHolder<ItemStack> useOff = item.use(level, a, InteractionHand.OFF_HAND);
                a.stopUsingItem();
                a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                a.getInventory().setItem(3, stackT);
                a.startUsingItem(InteractionHand.MAIN_HAND);                       // the used hand is the main one again (stopUsingItem keeps the last)
                a.stopUsingItem();
                check("3 off-hand: a spear in the off-hand with the Chain selected still starts the throw", useOff.getResult() == InteractionResult.CONSUME, "result " + useOff.getResult());
                stackT.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), Ability.RIFT.index());
                // the throw
                throwTime = TitanSpears.now(server);
                item.releaseUsing(stackT, level, a, TitanSpearItem.USE_DURATION - 12);
                final List<ThrownTitanSpear> list = spearsOf(level, a);
                spearA = list.isEmpty() ? null : list.get(0);
                readyAtThrow = stackT.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
                check("3 throw: the stack left the hand, the entity holds the same object, readyAt[0] = now + 160, lockUntil = now + 10, the other abilities untouched",
                        spearA != null && a.getInventory().getItem(3).isEmpty() && spearA.getStack() == stackT
                                && readyAtThrow.readyAt(Ability.RIFT) == throwTime + 160 && readyAtThrow.lockUntil() == throwTime + 10
                                && readyAtThrow.readyAt(Ability.DASH) == 0 && readyAtThrow.readyAt(Ability.VOLLEY) == 0 && readyAtThrow.readyAt(Ability.CHAIN) == 0
                                && readyAtThrow.readyAt(Ability.SLAM) == 0,
                        "entity " + (spearA != null) + ", readyAt " + readyAtThrow.readyAt() + ", lock " + readyAtThrow.lockUntil() + ", now " + throwTime);
                // a second use is refused: first by the lock, then by the cooldown
                a.setItemInHand(InteractionHand.OFF_HAND, stackT);
                final InteractionResultHolder<ItemStack> locked = item.use(level, a, InteractionHand.OFF_HAND);
                final String lockedWhy = TitanSpearItem.refusal(level, a, stackT, Ability.RIFT);
                stackT.set(WakingComponents.TITAN_SPEAR_READY.get(), readyAtThrow.withLock(0));
                final InteractionResultHolder<ItemStack> cooling = item.use(level, a, InteractionHand.OFF_HAND);
                final String coolingWhy = TitanSpearItem.refusal(level, a, stackT, Ability.RIFT);
                stackT.set(WakingComponents.TITAN_SPEAR_READY.get(), readyAtThrow);
                a.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                check("3 throw: a second use of that stack is refused, by the 10-tick lock (busy) and then by the cooldown (cooling)",
                        locked.getResult() == InteractionResult.FAIL && cooling.getResult() == InteractionResult.FAIL
                                && "chat.wakingworld.titan_spear.busy".equals(lockedWhy) && "chat.wakingworld.titan_spear.cooling".equals(coolingWhy),
                        "lock " + locked.getResult() + " (" + lockedWhy + "), cooldown " + cooling.getResult() + " (" + coolingWhy + ")");
                check("3 throw: ItemCooldowns is not used any more", !a.getCooldowns().isOnCooldown(item), "on cooldown " + a.getCooldowns().isOnCooldown(item));
                lastRt = -1;
                ph = 1;
            }
            case 1 -> {
                if (spearA.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (spearA.state() != ThrownTitanSpear.State.RIFT) {
                    if (n() > 100) throw new IllegalStateException("no rift: state " + spearA.state());
                    return false;
                }
                final int rt = spearA.riftTick();
                if (rt == lastRt) return false;
                lastRt = rt;
                if (rt == 49) {
                    // bring the burst's cast to where it can be measured: the victim and the control near the centre
                    final Vec3 c = spearA.centre();
                    victim.teleportTo(c.x + 1.0, FLOOR + 1.0, c.z + 1.0);
                    control.teleportTo(c.x - 2.0, FLOOR + 1.0, c.z + 2.0);
                    for (var z : List.of(victim, control)) {
                        z.setDeltaMovement(Vec3.ZERO);
                        z.invulnerableTime = 0;
                    }
                    victim.setHealth(5F);
                    control.setHealth(20F);
                    controlBefore = control.getHealth();
                    targetBefore = target.getHealth();
                    huskStart = husk.position();
                }
                if (rt == 51) {
                    final DamageSource src = victim.getLastDamageSource();
                    final Component line = src == null ? null : src.getLocalizedDeathMessage(victim);
                    final boolean lineOk = line != null && line.getContents() instanceof TranslatableContents tc && "death.attack.wakingworld.void_rift".equals(tc.getKey())
                            && tc.getArgs().length >= 2 && tc.getArgs()[1] instanceof Component who && who.getString().equals(a.getDisplayName().getString());
                    check("3 burst: the victim died of the burst, damage type void_rift, the thrower as causing entity and as argument 2 of the death line",
                            victim.isDeadOrDying() && src != null && src.is(SpearDamage.VOID_RIFT) && src.getEntity() == a && src.getDirectEntity() == spearA && lineOk,
                            "dead " + victim.isDeadOrDying() + ", source " + (src == null ? "none" : src.type().msgId()) + ", causing " + (src == null ? "-" : String.valueOf(src.getEntity()))
                                    + ", line " + (line == null ? "-" : line.getString()));
                    check("3 burst: the control zombie 2.8 blocks away was hurt (> 5) and the main target took the burst",
                            controlBefore - control.getHealth() > 5F && targetBefore - target.getHealth() > 6F,
                            "control lost " + round(controlBefore - control.getHealth()) + ", target lost " + round(targetBefore - target.getHealth()));
                    check("3 spear_safe: the husk in the probe's own spear_safe tag, 4 blocks from the centre, took nothing and was not moved",
                            husk.getHealth() == husk.getMaxHealth() && husk.position().distanceTo(huskStart) < 0.05 && husk.isAlive(),
                            "health " + round(husk.getHealth()) + "/" + round(husk.getMaxHealth()) + ", moved " + round(husk.position().distanceTo(huskStart)));
                    // end the flight early: the spear lets go of the stack and it goes back to the hand; its cooldown is on it
                    spearA.setStack(ItemStack.EMPTY);
                    spearA.discard();
                    a.getInventory().setItem(3, stackT);
                    final InteractionResultHolder<ItemStack> back = item.use(level, a, InteractionHand.MAIN_HAND);
                    a.stopUsingItem();
                    check("3 return: the same stack back in the hand still carries its cooldown: use() is refused", back.getResult() == InteractionResult.FAIL
                                    && stackT.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).readyAt(Ability.RIFT) == throwTime + 160,
                            "result " + back.getResult());
                    a.getInventory().setItem(3, ItemStack.EMPTY);
                    a.getInventory().setItem(5, stackT);
                    clearScrap();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4. an ownerless burst -------------------------------------------------------------------------------------

    private boolean wildBurst(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                final double z0 = SZ + 20.5;
                target2 = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, z0);
                target2.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                target2.setHealth(100F);
                victim2 = mob(level, EntityType.ZOMBIE, SX + 10.5, FLOOR + 1, z0 + 3.5);
                husk2 = mob(level, EntityType.HUSK, SX + 10.5, FLOOR + 1, z0 - 3.5);
                // a spear nobody threw: no owner at all, flying along +x at the height of a thrower's eye
                wild = new ThrownTitanSpear(WakingWorld.TITAN_SPEAR.get(), level);
                wild.setStack(new ItemStack(WakingItems.TITAN_SPEAR.get()));
                wild.setPos(SX + 0.5, FLOOR + 2.5, z0);
                wild.setDeltaMovement(2.5, 0, 0);
                level.addFreshEntity(wild);
                scrap.add(wild);
                lastRt2 = -1;
                ph = 1;
            }
            case 1 -> {
                if (wild.isRemoved()) throw new IllegalStateException("the ownerless spear vanished");
                if (wild.state() != ThrownTitanSpear.State.RIFT) {
                    if (n() > 100) throw new IllegalStateException("no rift: state " + wild.state());
                    return false;
                }
                final int rt = wild.riftTick();
                if (rt == lastRt2) return false;
                lastRt2 = rt;
                if (rt == 49) {
                    final Vec3 c = wild.centre();
                    victim2.teleportTo(c.x + 1.0, FLOOR + 1.0, c.z + 1.0);
                    victim2.setDeltaMovement(Vec3.ZERO);
                    victim2.invulnerableTime = 0;
                    victim2.setHealth(5F);
                    husk2Start = husk2.position();
                    husk2Before = husk2.getHealth();
                }
                if (rt == 51) {
                    final DamageSource src = victim2.getLastDamageSource();
                    final Component line = src == null ? null : src.getLocalizedDeathMessage(victim2);
                    final boolean lineOk = line != null && line.getContents() instanceof TranslatableContents tc && "death.attack.wakingworld.void_rift_wild".equals(tc.getKey());
                    check("4 wild: an ownerless burst killed the victim with void_rift_wild: no causing entity, the death line without a name",
                            victim2.isDeadOrDying() && src != null && src.is(SpearDamage.VOID_RIFT_WILD) && src.getEntity() == null && lineOk,
                            "dead " + victim2.isDeadOrDying() + ", source " + (src == null ? "none" : src.type().msgId()) + ", causing " + (src == null ? "-" : String.valueOf(src.getEntity()))
                                    + ", line " + (line == null ? "-" : line.getString()));
                    check("4 wild: the husk in the spear_safe tag is untouched by it too", husk2.getHealth() == husk2Before && husk2.position().distanceTo(husk2Start) < 0.05,
                            "health " + round(husk2.getHealth()) + ", moved " + round(husk2.position().distanceTo(husk2Start)));
                    wild.setStack(ItemStack.EMPTY);
                    wild.discard();
                    clearScrap();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4b. the direct hit flies through what no ability may hit ----------------------------------------------------

    private boolean directHit(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                final double z0 = SZ + 32.5;
                // in one line along +x: a husk in this probe's spear_safe tag, a villager, then a zombie
                safeHusk = mob(level, EntityType.HUSK, SX + 5.5, FLOOR + 1, z0);
                villager = mob(level, EntityType.VILLAGER, SX + 8.5, FLOOR + 1, z0);
                behind = mob(level, EntityType.ZOMBIE, SX + 12.5, FLOOR + 1, z0);
                behind.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                behind.setHealth(100F);
                check("4b spared: the husk in spear_safe, the villager and a player while spearRiftHitsPlayers is off are spared; the zombie is not",
                        SpearTargets.spared(safeHusk, a) && SpearTargets.spared(villager, a) && SpearTargets.spared(b, a) && !SpearTargets.spared(behind, a),
                        "husk " + SpearTargets.spared(safeHusk, a) + ", villager " + SpearTargets.spared(villager, a) + ", player " + SpearTargets.spared(b, a)
                                + ", zombie " + SpearTargets.spared(behind, a));
                // thrown by A along +x at the height of a thrower's eye
                through = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
                through.moveTo(SX + 0.5, FLOOR + 2.5, z0, -90F, 0F);
                through.setDeltaMovement(ThrownTitanSpear.SPEED, 0, 0);
                level.addFreshEntity(through);
                scrap.add(through);
                ph = 1;
            }
            case 1 -> {
                if (through.isRemoved()) throw new IllegalStateException("the spear vanished in flight");
                if (through.state() == ThrownTitanSpear.State.FLYING) {
                    if (n() > 60) throw new IllegalStateException("no hit: still flying");
                    return false;
                }
                final Vec3 c = through.centre();
                final float lost = behind.getMaxHealth() - behind.getHealth();
                check("4b direct hit: the spear flew through the husk in spear_safe and the villager, both untouched, and hit the zombie behind them for 9; the rift opened at the zombie",
                        safeHusk.getHealth() == safeHusk.getMaxHealth() && villager.getHealth() == villager.getMaxHealth()
                                && Math.abs(lost - ThrownTitanSpear.HIT_DAMAGE) < 0.5 && Math.abs(c.x - behind.getX()) < 1.0,
                        "husk " + round(safeHusk.getHealth()) + "/" + round(safeHusk.getMaxHealth()) + ", villager " + round(villager.getHealth()) + "/"
                                + round(villager.getMaxHealth()) + ", zombie lost " + round(lost) + ", rift x " + round(c.x) + " (zombie at " + round(behind.getX())
                                + ", husk at " + round(safeHusk.getX()) + ")");
                through.setStack(ItemStack.EMPTY);
                through.discard();
                clearScrap();
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 4c. the tag holds for what is not alive, and a cancelled impact is no blow -------------------------------------

    private boolean frames(final ServerLevel level) throws Exception {
        switch (ph) {
            case 0 -> {
                // in one line along +x at z0: an armour stand, an item frame (in this probe's spear_safe tag), a glow frame (not in it)
                final double z0 = SZ + 8.8;
                final int fz = SZ + 8;                                           // the frames hang on the north faces of blocks at fz + 1, beside the line
                stand = EntityType.ARMOR_STAND.create(level);
                stand.moveTo(SX + 3.5, FLOOR + 1, z0, 0F, 0F);
                level.addFreshEntity(stand);
                scrap.add(stand);
                level.setBlock(new BlockPos(SX + 6, FLOOR + 2, fz + 1), Blocks.STONE.defaultBlockState(), 3);
                level.setBlock(new BlockPos(SX + 10, FLOOR + 2, fz + 1), Blocks.STONE.defaultBlockState(), 3);
                safeFrame = new ItemFrame(level, new BlockPos(SX + 6, FLOOR + 2, fz), Direction.NORTH);
                safeFrame.setItem(new ItemStack(Items.DIAMOND), false);
                level.addFreshEntity(safeFrame);
                scrap.add(safeFrame);
                cancelFrame = new GlowItemFrame(level, new BlockPos(SX + 10, FLOOR + 2, fz), Direction.NORTH);
                cancelFrame.setItem(new ItemStack(Items.EMERALD), false);
                level.addFreshEntity(cancelFrame);
                scrap.add(cancelFrame);
                cancelIds.add(cancelFrame.getId());
                check("4c spared: the armour stand, and the item frame (not alive) in this probe's spear_safe tag; the glow frame is not",
                        SpearTargets.spared(stand, a) && SpearTargets.spared(safeFrame, a) && !SpearTargets.spared(cancelFrame, a),
                        "stand " + SpearTargets.spared(stand, a) + ", frame " + SpearTargets.spared(safeFrame, a) + ", glow frame " + SpearTargets.spared(cancelFrame, a));
                frameThrow = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
                frameThrow.moveTo(SX + 0.5, FLOOR + 2.5, z0, -90F, 0F);
                frameThrow.setDeltaMovement(ThrownTitanSpear.SPEED, 0, 0);
                level.addFreshEntity(frameThrow);
                scrap.add(frameThrow);
                impactSeen = 0;
                ph = 1;
            }
            case 1 -> {
                if (frameThrow.isRemoved()) throw new IllegalStateException("the spear vanished in flight");
                if (frameThrow.state() == ThrownTitanSpear.State.FLYING) {
                    if (n() > 60) throw new IllegalStateException("no hit: still flying");
                    return false;
                }
                final Vec3 c = frameThrow.centre();
                check("4c the direct hit flies through the armour stand and the item frame in spear_safe (the diamond stays); a protection cancels the impact on the glow frame: it saw the spear, the emerald stays, the rift opens there",
                        stand.isAlive() && !stand.isRemoved() && safeFrame.isAlive() && safeFrame.getItem().is(Items.DIAMOND) && cancelFrame.isAlive()
                                && cancelFrame.getItem().is(Items.EMERALD) && impactSeen >= 1 && Math.abs(c.x - cancelFrame.getX()) < 1.0,
                        "stand " + stand.isAlive() + ", frame " + safeFrame.getItem() + ", glow frame " + cancelFrame.getItem() + ", impacts seen " + impactSeen
                                + ", rift x " + round(c.x) + " (glow frame at " + round(cancelFrame.getX()) + ")");
                frameThrow.setStack(ItemStack.EMPTY);
                frameThrow.discard();
                cancelIds.clear();
                clearScrap();
                level.setBlock(new BlockPos(SX + 6, FLOOR + 2, SZ + 9), Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(new BlockPos(SX + 10, FLOOR + 2, SZ + 9), Blocks.AIR.defaultBlockState(), 3);
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private boolean refusals(final ServerLevel level) throws Exception {
        final double zb = SZ + 20.5;
        switch (ph) {
            case 0 -> {
                // the spear's target, whose impact a protection cancels; one the burst cannot hurt (EntityInvulnerabilityCheckEvent),
                // one whose damage is cancelled when it comes (LivingIncomingDamageEvent), one in the hub's safe zone (its rule, asked
                // through the test seam, says so ahead of the blow, and its listener cancels the blow), and a control behind the target
                cancelled = mob(level, EntityType.ZOMBIE, SX + 28.5, FLOOR + 1, zb);
                guarded = mob(level, EntityType.ZOMBIE, SX + 28.5, FLOOR + 1, zb + 4.0);
                refused = mob(level, EntityType.ZOMBIE, SX + 28.5, FLOOR + 1, zb - 3.0);
                zoned = mob(level, EntityType.ZOMBIE, SX + 28.5, FLOOR + 1, zb - 4.5);
                pulled = mob(level, EntityType.ZOMBIE, SX + 34.5, FLOOR + 1, zb);
                final Zombie inZone = zoned;
                HubZone.refusesForTest = (victim, source) -> victim == inZone;
                for (Zombie z : List.of(cancelled, guarded, refused, zoned, pulled)) {
                    z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
                    z.setHealth(100F);
                }
                cancelIds.add(cancelled.getId());
                refuseThrow = new ThrownTitanSpear(level, a, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0);
                refuseThrow.moveTo(SX + 20.5, FLOOR + 2.5, zb, -90F, 0F);
                refuseThrow.setDeltaMovement(ThrownTitanSpear.SPEED, 0, 0);
                level.addFreshEntity(refuseThrow);
                scrap.add(refuseThrow);
                impactSeen = 0;
                lastRt3 = -1;
                cancelledAt = null;
                ph = 1;
            }
            case 1 -> {
                if (refuseThrow.isRemoved()) throw new IllegalStateException("the spear vanished");
                if (refuseThrow.state() != ThrownTitanSpear.State.RIFT) {
                    if (n() > 100) throw new IllegalStateException("no rift: state " + refuseThrow.state());
                    return false;
                }
                final int rt = refuseThrow.riftTick();
                if (rt == lastRt3) return false;
                lastRt3 = rt;
                final Vec3 c = refuseThrow.centre();
                if (cancelledAt == null) {
                    check("4c a protection cancels the impact on a zombie: it saw the spear, the zombie took no blow, and the rift opened at it",
                            impactSeen >= 1 && cancelled.getHealth() == cancelled.getMaxHealth() && Math.abs(c.x - cancelled.getX()) < 1.0,
                            "impacts seen " + impactSeen + ", health " + round(cancelled.getHealth()) + ", rift x " + round(c.x) + " (zombie at " + round(cancelled.getX()) + ")");
                    // the target and the control, 6 blocks either side: in the pull's reach (7), out of the burst's (5)
                    cancelled.teleportTo(c.x - 6.0, FLOOR + 1.0, zb);
                    pulled.teleportTo(c.x + 6.0, FLOOR + 1.0, zb);
                    for (Zombie z : List.of(cancelled, guarded, refused, zoned, pulled)) z.setDeltaMovement(Vec3.ZERO);
                    cancelledAt = cancelled.position();
                    guardedAt = guarded.position();
                    refusedAt = refused.position();
                    zonedAt = zoned.position();
                    pulledAt = pulled.position();
                    return false;
                }
                if (rt == ThrownTitanSpear.RIFT_TICKS - 1) {
                    refusedBefore = refused.position();
                    pulledBefore = pulled.position();
                    check("4c the pull: the control was drawn in; the zombie whose impact was cancelled and the one the burst cannot hurt were not moved",
                            pulledBefore.distanceTo(pulledAt) > 1.0 && cancelled.position().distanceTo(cancelledAt) < 0.05 && guarded.position().distanceTo(guardedAt) < 0.05,
                            "control moved " + round(pulledBefore.distanceTo(pulledAt)) + ", cancelled one " + round(cancelled.position().distanceTo(cancelledAt))
                                    + ", invulnerable one " + round(guarded.position().distanceTo(guardedAt)) + ", damage-refused one (another mod's claim: pulled as in R1) "
                                    + round(refusedBefore.distanceTo(refusedAt)));
                    check("4c the pull: the zombie in the hub's safe zone (its rule says so ahead of any blow) was not moved, though in the pull's reach",
                            zoned.position().distanceTo(zonedAt) < 0.05 && ThrownTitanSpear.distanceToBox(zoned.getBoundingBox(), c) < ThrownTitanSpear.PULL_RADIUS,
                            "moved " + round(zoned.position().distanceTo(zonedAt)) + ", " + round(ThrownTitanSpear.distanceToBox(zoned.getBoundingBox(), c)) + " from the centre");
                }
                if (rt == ThrownTitanSpear.RIFT_TICKS + 2) {
                    ThrownTitanSpear.BurstHit hp = null, hq = null, hr = null, hz = null;
                    for (ThrownTitanSpear.BurstHit h : refuseThrow.burstLog()) {
                        if (h.id().equals(pulled.getUUID())) hp = h;
                        if (h.id().equals(refused.getUUID())) hq = h;
                        if (h.id().equals(guarded.getUUID())) hr = h;
                        if (h.id().equals(zoned.getUUID())) hz = h;
                    }
                    check("4c the burst: the zombie in the hub's safe zone, in its reach, took nothing, was not pushed, and has not moved since the rift opened",
                            hz != null && !hz.pushed() && zoned.getHealth() == zoned.getMaxHealth() && zoned.position().distanceTo(zonedAt) < 0.3,
                            "burst " + hz + ", health " + round(zoned.getHealth()) + ", moved " + round(zoned.position().distanceTo(zonedAt)));
                    check("4c the burst: the control was hurt and pushed; the one whose damage was refused and the one it cannot hurt took nothing and were not pushed; neither of these two moved after it",
                            hp != null && hp.pushed() && pulled.getHealth() < pulled.getMaxHealth() && hq != null && !hq.pushed() && refused.getHealth() == refused.getMaxHealth()
                                    && hr != null && !hr.pushed() && guarded.getHealth() == guarded.getMaxHealth() && guarded.position().distanceTo(guardedAt) < 0.05
                                    && refused.position().distanceTo(refusedBefore) < 0.3,
                            "control " + hp + " health " + round(pulled.getHealth()) + ", damage-refused " + hq + " health " + round(refused.getHealth()) + " moved after "
                                    + round(refused.position().distanceTo(refusedBefore)) + ", invulnerable " + hr + " health " + round(guarded.getHealth())
                                    + " moved " + round(guarded.position().distanceTo(guardedAt)));
                    refuseThrow.setStack(ItemStack.EMPTY);
                    refuseThrow.discard();
                    cancelIds.clear();
                    guarded = null;
                    refused = null;
                    zoned = null;
                    HubZone.refusesForTest = null;
                    clearScrap();
                    return true;
                }
            }
            default -> {
            }
        }
        return false;
    }

    // ---- 5. the cooldown ends ---------------------------------------------------------------------------------------

    private boolean cooldownOver(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final long now = TitanSpears.now(server);
        if (now < throwTime + 160) return false;
        a.getInventory().setItem(3, stackT);
        a.getInventory().selected = 3;
        a.getInventory().setItem(5, ItemStack.EMPTY);
        final InteractionResultHolder<ItemStack> use = item.use(level, a, InteractionHand.MAIN_HAND);
        a.stopUsingItem();
        final SpearReady ready = stackT.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
        check("5 cooldown: 160 ticks after the throw the same stack can be used again", use.getResult() == InteractionResult.CONSUME && ready.remaining(Ability.RIFT, now) == 0,
                "waited " + (now - throwTime) + " ticks, result " + use.getResult());
        // and it was refused one tick before
        stackT.set(WakingComponents.TITAN_SPEAR_READY.get(), ready.withReadyAt(Ability.RIFT, now + 1));
        final InteractionResultHolder<ItemStack> early = item.use(level, a, InteractionHand.MAIN_HAND);
        check("5 cooldown: with one tick left it is still refused", early.getResult() == InteractionResult.FAIL, "result " + early.getResult());
        a.getInventory().setItem(3, ItemStack.EMPTY);
        return true;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearabilities:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 14; x <= SX + 46; x++) {
            for (int z = SZ - 12; z <= SZ + 40; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 14; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    private static List<ThrownTitanSpear> spearsOf(final ServerLevel level, final FakePlayer p) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, new AABB(p.getX() - 400, level.getMinBuildHeight(), p.getZ() - 400, p.getX() + 400, level.getMaxBuildHeight(), p.getZ() + 400),
                s -> s.getOwner() == p && !s.isRemoved());
    }

    private static final Field GOALS, TARGETS;

    static {
        try {
            GOALS = Mob.class.getDeclaredField("goalSelector");
            TARGETS = Mob.class.getDeclaredField("targetSelector");
            GOALS.setAccessible(true);
            TARGETS.setAccessible(true);
        } catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    /** A measured mob: AI on, both goal selectors cleared, armour 0, here for good. */
    private <T extends Mob> T mob(final ServerLevel level, final EntityType<T> type, final double x, final double y, final double z) throws ReflectiveOperationException {
        final T m = type.create(level);
        m.moveTo(x, y, z, 0F, 0F);
        m.setPersistenceRequired();
        ((net.minecraft.world.entity.ai.goal.GoalSelector) GOALS.get(m)).removeAllGoals(g -> true);
        ((net.minecraft.world.entity.ai.goal.GoalSelector) TARGETS.get(m)).removeAllGoals(g -> true);
        if (m.getAttribute(Attributes.ARMOR) != null) m.getAttribute(Attributes.ARMOR).setBaseValue(0);
        level.addFreshEntity(m);
        scrap.add(m);
        return m;
    }

    private void clearScrap() {
        for (Entity en : scrap) {
            if (en instanceof ItemEntity ie) ie.setItem(ItemStack.EMPTY);
            en.discard();
        }
        scrap.clear();
    }

    /** A command source that keeps what it is told. */
    private static final class Capture implements CommandSource {
        private final List<String> lines = new ArrayList<>();

        @Override
        public void sendSystemMessage(final Component message) {
            lines.add(message.getString());
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }

    private static List<String> run(final CommandSourceStack base, final String command) {
        final Capture capture = new Capture();
        base.getServer().getCommands().performPrefixedCommand(base.withSource(capture), command);
        return capture.lines;
    }

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private void finish(final ServerLevel level) {
        TitanSpears.playersForTest.clear();
        LOG.info(TAG + "RESULT spearabilities: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
