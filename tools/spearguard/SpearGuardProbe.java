package me.lovkar.wwspearguard;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.entity.VoidGuard;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IItemExtension;
import net.neoforged.neoforge.common.extensions.IItemStackExtension;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Headless check for the Titan's Void Spear, chunk C2 (the spear in hand), on the dedicated rig - so the scope is
 * the limited one. The steps of the plan (docs/PLAN-TITAN-SPEAR.md, C2):
 * <ol>
 *   <li>attributes: a working spear gives reach 4.5, damage 10, speed 1.2, sweep ratio 0.5; a hollow one nothing;</li>
 *   <li>the sweep: after one attack the target lost 10, a zombie 1 block beside it 6, those 3 and 4 blocks away 0;</li>
 *   <li>a dropped spear survives lava, a cactus, TNT, an age of 5999 and the void of the End (three ways) - an unmarked one,
 *       which stays an item; a working copy lies down instead (chunk W2, probe spearbound);</li>
 *   <li>a shulker box refuses it; a zombie that is given one lays it down; no recipe makes it; it is hidden from JEI;</li>
 *   <li>enchanting: the table takes the damage enchantments and never Sweeping Edge;</li>
 *   <li>the scan: a clone is hollowed, a double in one inventory removed; a lost copy is written down, a pickup is not;</li>
 *   <li>the 13 sounds are registered.</li>
 * </ol>
 * The FakePlayer facts of the plan's common rules apply: the modifiers, the attack strength and the ground are set
 * by hand. Prints CHECK lines, then RESULT, then stops the server.
 */
@Mod("wwspearguard")
public class SpearGuardProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearguard");
    private static final String TAG = "[spearguard] ";
    /** Where the site is: far from the spawn chunks, a stone platform high above whatever the terrain is. */
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 3;
    private static final String[] SOUNDS = {"hit", "sweep", "charge", "ready", "throw", "flight", "impact", "rift_open", "rift_hum",
            "burst", "return", "catch", "claim"};

    private int tick;
    private int stage;
    private int stageTick;
    private int failures;

    private FakePlayer a, b, c;
    private TitanSpearLedger.Copy c1, c2, c3, c4, c5;
    private final List<ItemEntity> overworldItems = new ArrayList<>();
    private final List<String> overworldWhat = new ArrayList<>();
    private Zombie holder;
    private net.minecraft.world.entity.decoration.ArmorStand stand;
    private ItemStack mobStack, standStack;
    private ServerLevel end;
    private int edge;
    private final List<ItemEntity> endItems = new ArrayList<>();
    private final List<String> endWhat = new ArrayList<>();

    public SpearGuardProbe(final IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void onTick(final ServerTickEvent.Post event) {
        tick++;
        final MinecraftServer server = event.getServer();
        final ServerLevel level = server.overworld();
        try {
            switch (stage) {
                case 0 -> {
                    if (tick < 60) return;
                    setup(level);
                    next();
                }
                case 1 -> {
                    if (tick - stageTick < 40) return;                       // the forced chunks come in
                    platform(level);
                    attributes(level);
                    sweep(level);
                    shulker();
                    enchanting(level);
                    sounds();
                    noSources(level);
                    scan(level);
                    lost(level);
                    spawnOverworld(level);
                    next();
                }
                case 2 -> {
                    if (tick - stageTick < 120) return;
                    overworldResults(level);
                    mobResult(level);
                    endForce(server);
                    next();
                }
                case 3 -> {
                    if (tick - stageTick < 100) return;                      // the End's chunks are forced, generated and ticking
                    endSpawn();
                    next();
                }
                case 4 -> {
                    if (tick - stageTick < 40) return;
                    endResults();
                    finish(level);
                }
                default -> {
                }
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION", t);
            LOG.info(TAG + "RESULT spearguard: FAIL");
            stage = 99;
            level.getServer().execute(() -> level.getServer().halt(false));
        }
    }

    // ---- setup -------------------------------------------------------------------------------------------

    private void setup(final ServerLevel level) throws ReflectiveOperationException {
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
        a = fake(level, "GuardA");
        b = fake(level, "GuardB");
        c = fake(level, "GuardC");
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = claim(ledger, a, "GuardA");
        c2 = claim(ledger, a, "GuardA");
        c3 = claim(ledger, c, "GuardC");
        c4 = claim(ledger, a, "GuardA");
        c5 = claim(ledger, b, "GuardB");
        check("setup: a dedicated server, so the limited scope, and five copies I/5 to V/5 in the ledger",
                server.isDedicatedServer() && TitanSpears.limited(server) && ledger.count() == 5 && "V/5".equals(c5.label()),
                "dedicated " + server.isDedicatedServer() + ", limited " + TitanSpears.limited(server) + ", count " + ledger.count());
    }

    private static TitanSpearLedger.Copy claim(final TitanSpearLedger ledger, final FakePlayer owner, final String name) {
        return ledger.claim(true, owner.getUUID(), name, 5, 0, 0, 0);
    }

    /** A FakePlayer with its own name and id. GameProfile is not on the probe's compile path, so by reflection. */
    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearguard:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    /** A stone floor with clear air above it, so the terrain under the site does not matter. */
    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 12; x <= SX + 30; x++) {
            for (int z = SZ - 8; z <= SZ + 26; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 8; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    // ---- 1. attributes ---------------------------------------------------------------------------------------

    private void attributes(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        final ItemStack spear = TitanSpears.makeStack(server, c1);
        equip(a, spear);
        final double reach = a.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE), dmg = a.getAttributeValue(Attributes.ATTACK_DAMAGE),
                speed = a.getAttributeValue(Attributes.ATTACK_SPEED), sweep = a.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO);
        check("1 attributes: a marked, OK spear gives reach 4.5, damage 10, speed 1.2 and sweep ratio 0.5",
                near(reach, 4.5) && near(dmg, 10.0) && near(speed, 1.2) && near(sweep, 0.5),
                "reach " + round(reach) + ", damage " + round(dmg) + ", speed " + round(speed) + ", sweep " + round(sweep)
                        + ", state " + spear.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK));

        // a stack that was never won here: its first tick in an inventory makes it hollow, and then it gives nothing
        final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
        bare.getItem().inventoryTick(bare, level, a, 0, true);
        equip(a, bare);
        final double reach2 = a.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE), dmg2 = a.getAttributeValue(Attributes.ATTACK_DAMAGE),
                speed2 = a.getAttributeValue(Attributes.ATTACK_SPEED), sweep2 = a.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO);
        final SpearState state = bare.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        check("1 attributes: a hollow spear (no mark) gives the base values: reach 3, damage 1, speed 4, no sweep",
                state == SpearState.HOLLOW_UNWON && near(reach2, 3.0) && near(dmg2, 1.0) && near(speed2, 4.0) && near(sweep2, 0.0),
                "state " + state + ", reach " + round(reach2) + ", damage " + round(dmg2) + ", speed " + round(speed2) + ", sweep " + round(sweep2));
        equip(a, ItemStack.EMPTY);
    }

    // ---- 2. the sweep ----------------------------------------------------------------------------------------

    private void sweep(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        final double px = SX + 0.5, pz = SZ + 0.5, y = FLOOR + 1;
        final ItemStack spear = TitanSpears.makeStack(server, c1);
        equip(a, spear);
        a.moveTo(px, y, pz, -90F, 0F);                                    // looking along +x, at the target
        final Zombie target = zombie(level, px + 4, y, pz);
        final Zombie z1 = zombie(level, px + 4, y, pz + 1), z3 = zombie(level, px + 4, y, pz + 3), z4 = zombie(level, px + 4, y, pz + 4);
        readyToSwing(a);
        for (Zombie z : List.of(target, z1, z3, z4)) z.invulnerableTime = 0;
        final int hits = TitanSpearItem.effectHits, sweeps = TitanSpearItem.effectSweeps;
        a.attack(target);
        final double lostT = 20 - target.getHealth(), lost1 = 20 - z1.getHealth(), lost3 = 20 - z3.getHealth(), lost4 = 20 - z4.getHealth();
        check("2 sweep: the target loses 10, the zombie 1 block beside it 6, those 3 and 4 blocks beside it nothing",
                near(lostT, 10) && near(lost1, 6) && near(lost3, 0) && near(lost4, 0),
                "target " + round(lostT) + ", 1 block " + round(lost1) + ", 3 blocks " + round(lost3) + ", 4 blocks " + round(lost4)
                        + ", player " + round(a.distanceTo(target)) + " from the target");
        check("2 sweep: the hit effect ran once, as a sweep",
                TitanSpearItem.effectHits == hits + 1 && TitanSpearItem.effectSweeps == sweeps + 1,
                "hits +" + (TitanSpearItem.effectHits - hits) + ", sweeps +" + (TitanSpearItem.effectSweeps - sweeps));
        // the hollow copy hits like a fist: 1 damage to the target, nobody else
        final ItemStack bare = new ItemStack(WakingItems.TITAN_SPEAR.get());
        bare.getItem().inventoryTick(bare, level, a, 0, true);
        equip(a, bare);
        readyToSwing(a);
        for (Zombie z : List.of(target, z1, z3, z4)) {
            z.invulnerableTime = 0;
            z.setHealth(20F);
        }
        final int hits2 = TitanSpearItem.effectHits;
        a.attack(target);
        final double fistT = 20 - target.getHealth(), fist1 = 20 - z1.getHealth();
        check("2 sweep: a hollow spear hits for 1, does not sweep, and has no sparks",
                near(fistT, 1) && near(fist1, 0) && TitanSpearItem.effectHits == hits2,
                "target " + round(fistT) + ", neighbour " + round(fist1) + ", effects +" + (TitanSpearItem.effectHits - hits2));
        equip(a, ItemStack.EMPTY);
        for (Zombie z : List.of(target, z1, z3, z4)) z.discard();
    }

    // ---- 4. shulker box --------------------------------------------------------------------------------------

    private void shulker() {
        final ItemStack spear = new ItemStack(WakingItems.TITAN_SPEAR.get());
        check("4 shulker: the spear cannot go into a container item (a stone block can)",
                !((IItemStackExtension) (Object) spear).canFitInsideContainerItems() && ((IItemStackExtension) (Object) new ItemStack(Items.STONE)).canFitInsideContainerItems(),
                "spear " + ((IItemStackExtension) (Object) spear).canFitInsideContainerItems());
    }

    // ---- 7. enchanting ---------------------------------------------------------------------------------------

    private void enchanting(final ServerLevel level) {
        final ItemStack spear = new ItemStack(WakingItems.TITAN_SPEAR.get());
        final IItemExtension ext = (IItemExtension) spear.getItem();
        final var lookup = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        final Holder<Enchantment> sharp = lookup.getOrThrow(Enchantments.SHARPNESS), loot = lookup.getOrThrow(Enchantments.LOOTING),
                knock = lookup.getOrThrow(Enchantments.KNOCKBACK), sweepEdge = lookup.getOrThrow(Enchantments.SWEEPING_EDGE),
                fire = lookup.getOrThrow(Enchantments.FIRE_ASPECT), smite = lookup.getOrThrow(Enchantments.SMITE),
                bane = lookup.getOrThrow(Enchantments.BANE_OF_ARTHROPODS), unbreaking = lookup.getOrThrow(Enchantments.UNBREAKING),
                mending = lookup.getOrThrow(Enchantments.MENDING), loyalty = lookup.getOrThrow(Enchantments.LOYALTY);
        final boolean takes = ext.supportsEnchantment(spear, sharp) && ext.supportsEnchantment(spear, loot) && ext.supportsEnchantment(spear, knock)
                && ext.supportsEnchantment(spear, fire) && ext.supportsEnchantment(spear, smite) && ext.supportsEnchantment(spear, bane);
        final boolean refuses = !ext.supportsEnchantment(spear, sweepEdge) && !ext.supportsEnchantment(spear, unbreaking)
                && !ext.supportsEnchantment(spear, mending) && !ext.supportsEnchantment(spear, loyalty);
        check("7 enchanting: isEnchantable; Sharpness, Smite, Bane, Fire Aspect, Looting and Knockback are supported; Sweeping Edge, Unbreaking, Mending and Loyalty are not",
                spear.getItem().isEnchantable(spear) && ext.getEnchantmentValue(spear) == 10 && takes && refuses,
                "enchantable " + spear.getItem().isEnchantable(spear) + ", value " + ext.getEnchantmentValue(spear) + ", takes " + takes + ", refuses " + refuses);
        check("7 enchanting: it is in the sharp-weapon and fire-aspect tags, and in neither the durability nor the trident tag",
                spear.is(ItemTags.SHARP_WEAPON_ENCHANTABLE) && spear.is(ItemTags.FIRE_ASPECT_ENCHANTABLE)
                        && !spear.is(ItemTags.DURABILITY_ENCHANTABLE) && !spear.is(ItemTags.TRIDENT_ENCHANTABLE),
                "sharp " + spear.is(ItemTags.SHARP_WEAPON_ENCHANTABLE) + ", fire " + spear.is(ItemTags.FIRE_ASPECT_ENCHANTABLE)
                        + ", durability " + spear.is(ItemTags.DURABILITY_ENCHANTABLE) + ", trident " + spear.is(ItemTags.TRIDENT_ENCHANTABLE));
        // what the table offers at the top level: damage enchantments, never Sweeping Edge
        final Stream<Holder<Enchantment>> all = lookup.listElements().map(h -> (Holder<Enchantment>) h);
        final List<EnchantmentInstance> offered = EnchantmentHelper.getAvailableEnchantmentResults(30, spear, all);
        final StringBuilder names = new StringBuilder();
        boolean sharpOffered = false, sweepOffered = false;
        for (EnchantmentInstance e : offered) {
            names.append(names.length() > 0 ? ", " : "").append(e.enchantment.unwrapKey().map(k -> k.location().getPath()).orElse("?"));
            if (e.enchantment.is(Enchantments.SHARPNESS)) sharpOffered = true;
            if (e.enchantment.is(Enchantments.SWEEPING_EDGE)) sweepOffered = true;
        }
        check("7 enchanting: the table at level 30 offers Sharpness and never Sweeping Edge", sharpOffered && !sweepOffered, "offered: " + names);
    }

    // ---- 10. sounds ------------------------------------------------------------------------------------------

    private void sounds() {
        final List<String> missing = new ArrayList<>();
        for (String id : SOUNDS) {
            if (!BuiltInRegistries.SOUND_EVENT.containsKey(ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "item.titan_spear." + id))) missing.add(id);
        }
        check("10 sounds: all 13 item.titan_spear.<id> sounds are registered", missing.isEmpty() && SOUNDS.length == 13, "missing " + missing);
    }

    // ---- 6. no sources ---------------------------------------------------------------------------------------

    private void noSources(final ServerLevel level) {
        final Item spear = WakingItems.TITAN_SPEAR.get();
        int recipes = 0, makers = 0;
        for (RecipeHolder<?> h : level.getServer().getRecipeManager().getRecipes()) {
            recipes++;
            if (h.value().getResultItem(level.registryAccess()).is(spear)) makers++;
        }
        final TagKey<Item> hidden = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", "hidden_from_recipe_viewers"));
        final boolean hide = new ItemStack(spear).is(hidden);
        check("6 sources: none of the " + recipes + " recipes makes the spear, and it is hidden from the recipe viewers", recipes > 0 && makers == 0 && hide,
                "recipes " + recipes + ", making it " + makers + ", in c:hidden_from_recipe_viewers " + hide);
    }

    // ---- 8. the scan -----------------------------------------------------------------------------------------

    private void scan(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        // a clone: the same copy, the current token, in two inventories; A is the last seen holder
        clearSpears(a);
        clearSpears(b);
        ledger.markSeen(c2, a.getUUID(), "GuardA", 1);
        final ItemStack sa = TitanSpears.makeStack(server, c2), sb = TitanSpears.makeStack(server, c2);
        a.getInventory().setItem(3, sa);
        b.getInventory().setItem(7, sb);
        final long before = c2.token();
        SpearGuard.WARN_LOG.clear();
        SpearGuard.scan(server, List.of(a, b));
        final SpearMark ma = sa.get(WakingComponents.TITAN_SPEAR_MARK.get()), mb = sb.get(WakingComponents.TITAN_SPEAR_MARK.get());
        final SpearState stateA = sa.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK),
                stateB = sb.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        final boolean warned = SpearGuard.WARN_LOG.stream().anyMatch(s -> s.contains("II/5") && s.contains("2 inventories at once"));
        check("8 scan: of two stacks of one copy the last seen holder A keeps theirs, OK with a new token; B's is HOLLOW_STALE; a warning; flagged for list",
                ma.token() != before && ma.token() == c2.token() && stateA == SpearState.OK && mb.token() == before && stateB == SpearState.HOLLOW_STALE
                        && warned && c2.cloneSeen() && a.getUUID().equals(c2.lastSeenHolder()),
                "A token new " + (ma.token() != before) + " = ledger " + (ma.token() == c2.token()) + ", A " + stateA + ", B old token " + (mb.token() == before)
                        + ", B " + stateB + ", warned " + warned + ", flagged " + c2.cloneSeen() + ", last seen " + c2.lastSeenName());
        // a second pass changes nothing: B's stale stack is not a clone any more
        final long after = c2.token();
        SpearGuard.WARN_LOG.clear();
        SpearGuard.scan(server, List.of(a, b));
        check("8 scan: a second pass finds nothing more (no new warning, the token stays)", c2.token() == after && SpearGuard.WARN_LOG.isEmpty(),
                "token kept " + (c2.token() == after) + ", warnings " + SpearGuard.WARN_LOG.size());
        // a hand-over is never flagged: the copy is bound to B first (as a sale does), then it is in B's inventory only
        clearSpears(b);
        a.getInventory().setItem(3, ItemStack.EMPTY);
        ledger.setHolder(c2, b.getUUID(), "GuardB");
        final ItemStack moved = TitanSpears.makeStack(server, c2);
        b.getInventory().setItem(0, moved);
        SpearGuard.WARN_LOG.clear();
        SpearGuard.scan(server, List.of(a, b));
        check("8 scan: a copy handed over from A to B is seen with B, not flagged again",
                b.getUUID().equals(c2.lastSeenHolder()) && moved.get(WakingComponents.TITAN_SPEAR_MARK.get()).token() == c2.token() && SpearGuard.WARN_LOG.isEmpty(),
                "last seen " + c2.lastSeenName() + ", warnings " + SpearGuard.WARN_LOG.size());
        clearSpears(b);

        // two identical stacks in one inventory become one
        clearSpears(c);
        final ItemStack d1 = TitanSpears.makeStack(server, c3), d2 = TitanSpears.makeStack(server, c3);
        c.getInventory().setItem(0, d1);
        c.getInventory().setItem(5, d2);
        SpearGuard.WARN_LOG.clear();
        SpearGuard.scan(server, List.of(c));
        final List<ItemStack> left = spears(c);
        check("8 scan: two identical stacks in one inventory become one, still OK, with a warning",
                left.size() == 1 && left.get(0).getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK) == SpearState.OK
                        && !SpearGuard.WARN_LOG.isEmpty() && c.getUUID().equals(c3.lastSeenHolder()),
                "stacks left " + left.size() + ", warnings " + SpearGuard.WARN_LOG.size() + ", last seen " + c3.lastSeenName());
        clearSpears(c);
    }

    // ---- 9. lost ---------------------------------------------------------------------------------------------

    private void lost(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        final Vec3 at = new Vec3(SX + 10.5, FLOOR + 1, SZ - 4.5);
        // killed: the copy is LOST with its place (a working copy is put down as a lying spear)
        final Entity dropped = TitanSpears.dropProtected(level, at, TitanSpears.makeStack(server, c4), null);
        SpearGuard.WARN_LOG.clear();
        dropped.discard();
        final boolean lostNow = c4.state() == TitanSpearLedger.State.LOST && c4.lostPos() != null && c4.lostPos().distSqr(BlockPos.containing(at)) <= 4
                && "minecraft:overworld".equals(c4.lostDim()) && c4.lostTime() >= 0;
        check("9 lost: a copy put down (a lying spear) that is discarded (as /kill does) is LOST with its position and dimension, and a warning is logged",
                dropped instanceof ThrownTitanSpear && lostNow && !SpearGuard.WARN_LOG.isEmpty(),
                "state " + c4.state() + ", at " + c4.lostPos() + " in " + c4.lostDim() + ", warnings " + SpearGuard.WARN_LOG.size());
        // picked up by its holder, a FakePlayer: the stack is emptied first, so it is not lost
        clearSpears(b);
        final Entity onFloor = TitanSpears.dropProtected(level, at.add(2, 0, 0), TitanSpears.makeStack(server, c5), null);
        b.moveTo(at.x + 2, at.y, at.z);
        onFloor.playerTouch(b);
        check("9 lost: a copy picked up by its holder, a FakePlayer, is not lost (it is in the inventory, the lying spear is gone)",
                c5.state() != TitanSpearLedger.State.LOST && spears(b).size() == 1 && onFloor.isRemoved(),
                "state " + c5.state() + ", spears in B " + spears(b).size() + ", entity removed " + onFloor.isRemoved());
        clearSpears(b);
        // seen again: the scan takes a LOST copy back to DELIVERED
        final ItemStack back = TitanSpears.makeStack(server, c4);
        a.getInventory().setItem(0, back);
        SpearGuard.scan(server, List.of(a));
        check("9 lost: a LOST copy seen again in an inventory is DELIVERED again", c4.state() == TitanSpearLedger.State.DELIVERED && a.getUUID().equals(c4.lastSeenHolder()),
                "state " + c4.state() + ", last seen " + c4.lastSeenName());
        clearSpears(a);
    }

    // ---- 3. indestructible: the overworld ---------------------------------------------------------------------

    private void spawnOverworld(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        // lava, in a little stone cup
        final BlockPos lava = new BlockPos(SX + 10, FLOOR + 1, SZ + 10);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) level.setBlock(lava.offset(dx, 0, dz), Blocks.STONE.defaultBlockState(), 2);
            }
        }
        level.setBlock(lava, Blocks.LAVA.defaultBlockState(), 2);
        add(level, "lava", new Vec3(lava.getX() + 0.5, lava.getY() + 2.5, lava.getZ() + 0.5));
        // a cactus: the spear lies inside the block
        level.setBlock(new BlockPos(SX + 14, FLOOR + 1, SZ + 10), Blocks.SAND.defaultBlockState(), 2);
        level.setBlock(new BlockPos(SX + 14, FLOOR + 2, SZ + 10), Blocks.CACTUS.defaultBlockState(), 2);
        add(level, "cactus", new Vec3(SX + 14.5, FLOOR + 2.2, SZ + 10.5));
        // TNT next to it, a short fuse: tick 120 is well after the blast
        final PrimedTnt tnt = new PrimedTnt(level, SX + 18.5, FLOOR + 1, SZ + 11.5, null);
        tnt.setFuse(10);
        level.addFreshEntity(tnt);
        add(level, "tnt", new Vec3(SX + 18.5, FLOOR + 1, SZ + 10.5));
        // age 5999, set after the join (which made it unlimited): the next ticks would expire any ordinary item
        final ItemEntity old = add(level, "age 5999", new Vec3(SX + 22.5, FLOOR + 1, SZ + 10.5));
        final Field age = ItemEntity.class.getDeclaredField("age");
        age.setAccessible(true);
        age.setInt(old, 5999);
        // a zombie that is given one
        holder = zombie(level, SX - 8.5, FLOOR + 1, SZ + 14.5);
        mobStack = TitanSpears.makeStack(server, c1);
        holder.setItemSlot(EquipmentSlot.MAINHAND, mobStack);
        // an armour stand is no player either: the scan never sees it, and it can be pushed into the void
        stand = EntityType.ARMOR_STAND.create(level);
        stand.moveTo(SX - 8.5, FLOOR + 1, SZ + 24.5, 0F, 0F);
        level.addFreshEntity(stand);
        standStack = TitanSpears.makeStack(server, c2);                // another copy: two lying spears of one copy would be a clone
        stand.setItemSlot(EquipmentSlot.MAINHAND, standStack);
    }

    /** An unmarked spear as an item: what a working copy would be is a lying spear now (chunk W2, probe spearbound). */
    private ItemEntity add(final ServerLevel level, final String what, final Vec3 at) {
        final ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0, 0, 0);
        level.addFreshEntity(item);
        overworldItems.add(item);
        overworldWhat.add(what);
        return item;
    }

    private void overworldResults(final ServerLevel level) {
        for (int i = 0; i < overworldItems.size(); i++) {
            final ItemEntity item = overworldItems.get(i);
            check("3 indestructible: a spear item entity " + overworldWhat.get(i) + " is still there after " + (tick - stageTick) + " ticks",
                    item.isAlive() && !item.isRemoved() && item.getItem().is(WakingItems.TITAN_SPEAR.get()),
                    "alive " + item.isAlive() + ", at " + round(item.getX()) + " " + round(item.getY()) + " " + round(item.getZ())
                            + ", invulnerable " + item.isInvulnerable());
        }
    }

    // ---- 5. a zombie holding one -------------------------------------------------------------------------------

    private void mobResult(final ServerLevel level) {
        final List<ThrownTitanSpear> laid = level.getEntitiesOfClass(ThrownTitanSpear.class, holder.getBoundingBox().inflate(6),
                sp -> sp.state() == ThrownTitanSpear.State.LYING && sp.getStack() == mobStack);
        final List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, holder.getBoundingBox().inflate(6),
                ie -> ie.getItem().is(WakingItems.TITAN_SPEAR.get()) && !overworldItems.contains(ie));
        final boolean empty = holder.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
        check("5 mob: a zombie given a working copy in its main hand lays it down as one lying spear holding that very stack, keeps nothing, drops no item",
                empty && laid.size() == 1 && drops.isEmpty() && c1.lying(),
                "main hand empty " + empty + ", lying spears " + laid.size() + ", spear items " + drops.size() + ", copy lying " + c1.lying()
                        + ", zombie alive " + holder.isAlive() + " ticked " + holder.tickCount + " times, holds " + holder.getMainHandItem());
        holder.discard();
        final List<ThrownTitanSpear> standLaid = level.getEntitiesOfClass(ThrownTitanSpear.class, stand.getBoundingBox().inflate(3),
                sp -> sp.state() == ThrownTitanSpear.State.LYING && sp.getStack() == standStack);
        final List<ItemEntity> standDrops = level.getEntitiesOfClass(ItemEntity.class, stand.getBoundingBox().inflate(3),
                ie -> ie.getItem().is(WakingItems.TITAN_SPEAR.get()) && !overworldItems.contains(ie));
        final boolean standEmpty = stand.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
        check("5 mob: an armour stand given another copy lays it down too, as one lying spear holding that very stack",
                standEmpty && standLaid.size() == 1 && standDrops.isEmpty() && c2.lying(),
                "main hand empty " + standEmpty + ", lying spears " + standLaid.size() + ", spear items " + standDrops.size());
        stand.discard();
    }

    // ---- 3. indestructible: the End ---------------------------------------------------------------------------

    private void endForce(final MinecraftServer server) {
        end = server.getLevel(Level.END);
        if (end == null) throw new IllegalStateException("no End");
        for (int cx = 0; cx <= 10; cx++) end.setChunkForced(cx, 0, true);          // the main island along +x
    }

    private void endSpawn() {
        final int min = end.getMinBuildHeight();
        int seen = -1;
        for (int x = 0; x < 170; x++) {
            final boolean ground = end.getHeight(Heightmap.Types.MOTION_BLOCKING, x, 0) > min + 1;
            if (ground) seen = x;
            else if (seen >= 20) {
                edge = x;
                break;
            }
        }
        check("3 End: the main island has an edge along +x (the first column past it)", edge > 20 && edge < 170 && VoidGuard.groundUnder(end, edge - 1.5, 0.5)
                && !VoidGuard.groundUnder(end, edge + 0.5, 0.5), "edge at x = " + edge + ", min build height " + min);
        final double x = edge + 4.5;
        addEnd("over the void, 4 blocks past the edge", new Vec3(x, 0, 0.5));
        addEnd("at the world floor - 80 (a void-death drop)", new Vec3(x, min - 80, 0.5));
        // 200 blocks out: no ground within 48, so the exit portal island; its chunk is forced here, now
        final int far = edge + 200;
        end.setChunkForced(far >> 4, 0, true);
        end.setChunkForced(0, 0, true);
        end.getChunk(far >> 4, 0);
        addEnd("200 blocks out (the exit portal island)", new Vec3(far + 0.5, 0, 0.5));
    }

    private void addEnd(final String what, final Vec3 at) {
        final ItemEntity item = new ItemEntity(end, at.x, at.y, at.z, new ItemStack(WakingItems.TITAN_SPEAR.get()), 0, 0, 0);
        end.addFreshEntity(item);
        endItems.add(item);
        endWhat.add(what);
    }

    private void endResults() {
        for (int i = 0; i < endItems.size(); i++) {
            final ItemEntity item = endItems.get(i);
            final boolean over = VoidGuard.groundUnder(end, item.getX(), item.getZ());
            final int top = end.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(item.getX()), (int) Math.floor(item.getZ()));
            check("3 End: a spear " + endWhat.get(i) + " ends on an island, at or above its surface",
                    item.isAlive() && over && item.getY() >= top - 0.1,
                    "alive " + item.isAlive() + ", at " + round(item.getX()) + " " + round(item.getY()) + " " + round(item.getZ()) + ", ground under " + over
                            + ", surface y " + top);
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    /** The goal selectors are protected in Mob: by reflection, then no goal moves the mob but its AI is on. */
    private static void clearGoals(final Mob mob) throws ReflectiveOperationException {
        for (String name : new String[]{"goalSelector", "targetSelector"}) {
            final Field f = Mob.class.getDeclaredField(name);
            f.setAccessible(true);
            ((net.minecraft.world.entity.ai.goal.GoalSelector) f.get(mob)).removeAllGoals(g -> true);
        }
    }

    private static Zombie zombie(final ServerLevel level, final double x, final double y, final double z) throws ReflectiveOperationException {
        final Zombie z0 = EntityType.ZOMBIE.create(level);
        z0.moveTo(x, y, z, 0F, 0F);
        z0.setPersistenceRequired();
        clearGoals(z0);
        z0.getAttribute(Attributes.ARMOR).setBaseValue(0);
        level.addFreshEntity(z0);
        return z0;
    }

    private static final List<net.minecraft.core.Holder<Attribute>> SPEAR_ATTRIBUTES = List.of(Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED,
            Attributes.ENTITY_INTERACTION_RANGE, Attributes.SWEEPING_DAMAGE_RATIO);

    /** Puts a stack in the main hand and applies its modifiers by hand, as the player's own tick would (FakePlayer.tick is a no-op). */
    private static void equip(final FakePlayer p, final ItemStack stack) {
        for (var attribute : SPEAR_ATTRIBUTES) {
            final AttributeInstance inst = p.getAttribute(attribute);
            for (var mod : List.copyOf(inst.getModifiers())) inst.removeModifier(mod.id());
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, mod) -> p.getAttribute(attribute).addOrUpdateTransientModifier(mod));
    }

    /** Full attack strength and feet on the ground: FakePlayer.tick never does either. */
    private static void readyToSwing(final FakePlayer p) throws ReflectiveOperationException {
        final Field ticker = net.minecraft.world.entity.LivingEntity.class.getDeclaredField("attackStrengthTicker");
        ticker.setAccessible(true);
        ticker.setInt(p, 1000);
        p.setOnGround(true);
    }

    private static void clearSpears(final FakePlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (p.getInventory().getItem(i).is(WakingItems.TITAN_SPEAR.get())) p.getInventory().setItem(i, ItemStack.EMPTY);
        }
    }

    private static List<ItemStack> spears(final FakePlayer p) {
        final List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            final ItemStack s = p.getInventory().getItem(i);
            if (s.is(WakingItems.TITAN_SPEAR.get())) out.add(s);
        }
        return out;
    }

    private static boolean near(final double v, final double want) {
        return Math.abs(v - want) < 0.01;
    }

    private static String round(final double v) {
        return String.valueOf(Math.round(v * 100) / 100.0);
    }

    private void finish(final ServerLevel level) {
        LOG.info(TAG + "RESULT spearguard: {}", failures == 0 ? "PASS" : "FAIL");
        stage = 99;
        level.getServer().execute(() -> level.getServer().halt(false));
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
