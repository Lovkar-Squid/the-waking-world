package me.lovkar.wakingworld.item;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.List;
import java.util.Map;
import me.lovkar.wakingworld.cataclysm.CataclysmBlocks;
import me.lovkar.wakingworld.kingdom.KingdomBlocks;
import me.lovkar.wakingworld.land.LandAtlasItem;
import me.lovkar.wakingworld.mage.MageBlocks;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.story.AlmanacItem;
import me.lovkar.wakingworld.story.DeadLetterItem;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.CreativeModeTab.Row;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister.Items;

public final class WakingItems {
    private WakingItems() {
    }

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(WakingWorld.MODID);

    public static final DeferredItem<Item> COLOSSUS_HEART = ITEMS.registerItem("colossus_heart",
            p -> new LoreItem(p, "item.wakingworld.colossus_heart.tooltip", true),
            new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    public static final DeferredItem<Item> SIGIL_STONE = sigil("stone");
    public static final DeferredItem<Item> SIGIL_EARTH = sigil("earth");
    public static final DeferredItem<Item> SIGIL_SANDSTONE = sigil("sandstone");
    public static final DeferredItem<Item> SIGIL_ICE = sigil("ice");
    public static final DeferredItem<Item> SIGIL_PRISMARINE = sigil("prismarine");
    public static final DeferredItem<Item> SIGIL_MOSS = sigil("moss");
    /** The seventh sigil, which no colossus drops: kept in the End's reliquaries, needed with the Key to wake the Titan. */
    public static final DeferredItem<Item> VOID_SIGIL = ITEMS.registerItem("void_sigil", p -> new LoreItem(p, "item.wakingworld.void_sigil.tooltip", true),
            new Item.Properties().rarity(Rarity.EPIC).fireResistant().stacksTo(4));
    public static final DeferredItem<ColossusHammerItem> COLOSSUS_HAMMER = ITEMS.registerItem("colossus_hammer", ColossusHammerItem::new,
            new Item.Properties().rarity(Rarity.EPIC).fireResistant().durability(1561).attributes(ColossusHammerItem.attributes()));
    public static final DeferredItem<HornOfWakingItem> HORN_OF_WAKING = ITEMS.registerItem("horn_of_waking", HornOfWakingItem::new,
            new Item.Properties().rarity(Rarity.RARE).stacksTo(1));
    public static final DeferredItem<SignalHornItem> SIGNAL_HORN = ITEMS.registerItem(
        "signal_horn", SignalHornItem::new, new Properties().rarity(Rarity.RARE).stacksTo(1)
    );
    public static final DeferredItem<TitanKeyItem> TITAN_KEY = ITEMS.registerItem("titan_key", TitanKeyItem::new,
            new Item.Properties().rarity(Rarity.EPIC).stacksTo(1).fireResistant());
    /**
     * The Titan's Void Spear: only the Titan gives it, numbered and engraved (titanspear.TitanSpears). On purpose in
     * no creative tab, and no recipe or loot names it - at most five may exist on a server.
     */
    public static final DeferredItem<TitanSpearItem> TITAN_SPEAR = ITEMS.registerItem("titan_spear", TitanSpearItem::new,
            new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC));
    public static final DeferredItem<HourglassItem> HOURGLASS = ITEMS.registerItem("hourglass_of_restoration", HourglassItem::new,
            new Item.Properties().rarity(Rarity.EPIC).stacksTo(4).fireResistant());
    public static final DeferredItem<HeartOfTheEndItem> HEART_OF_THE_END = ITEMS.registerItem("heart_of_the_end", HeartOfTheEndItem::new,
            new Item.Properties().rarity(Rarity.EPIC).stacksTo(1).fireResistant());
    /** The heart of a fallen star, prised out of the Starstone in its crater: the one metal the sky brings. */
    public static final DeferredItem<Item> STAR_IRON = ITEMS.registerItem("star_iron",
            p -> new LoreItem(p, "item.wakingworld.star_iron.tooltip", true), new Item.Properties().rarity(Rarity.RARE).fireResistant());

    /**
     * What star iron becomes at an anvil. A little tougher than diamond and no faster - the reason
     * to make it is the suit: four pieces halve everything the sky and the ground throw at you.
     */
    public static final DeferredItem<net.minecraft.world.item.SwordItem> STAR_IRON_SWORD = ITEMS.registerItem("star_iron_sword",
            p -> new net.minecraft.world.item.SwordItem(StarIron.TIER, p), toolProps()
                    .attributes(net.minecraft.world.item.SwordItem.createAttributes(StarIron.TIER, 3, -2.4F)));
    public static final DeferredItem<net.minecraft.world.item.PickaxeItem> STAR_IRON_PICKAXE = ITEMS.registerItem("star_iron_pickaxe",
            p -> new net.minecraft.world.item.PickaxeItem(StarIron.TIER, p), toolProps()
                    .attributes(net.minecraft.world.item.PickaxeItem.createAttributes(StarIron.TIER, 1.0F, -2.8F)));
    public static final DeferredItem<net.minecraft.world.item.AxeItem> STAR_IRON_AXE = ITEMS.registerItem("star_iron_axe",
            p -> new net.minecraft.world.item.AxeItem(StarIron.TIER, p), toolProps()
                    .attributes(net.minecraft.world.item.AxeItem.createAttributes(StarIron.TIER, 5.0F, -3.0F)));
    public static final DeferredItem<net.minecraft.world.item.ShovelItem> STAR_IRON_SHOVEL = ITEMS.registerItem("star_iron_shovel",
            p -> new net.minecraft.world.item.ShovelItem(StarIron.TIER, p), toolProps()
                    .attributes(net.minecraft.world.item.ShovelItem.createAttributes(StarIron.TIER, 1.5F, -3.0F)));
    public static final DeferredItem<net.minecraft.world.item.HoeItem> STAR_IRON_HOE = ITEMS.registerItem("star_iron_hoe",
            p -> new net.minecraft.world.item.HoeItem(StarIron.TIER, p), toolProps()
                    .attributes(net.minecraft.world.item.HoeItem.createAttributes(StarIron.TIER, -3.0F, 0.0F)));

    public static final DeferredItem<net.minecraft.world.item.ArmorItem> STAR_IRON_HELMET = armour("helmet", net.minecraft.world.item.ArmorItem.Type.HELMET);
    public static final DeferredItem<net.minecraft.world.item.ArmorItem> STAR_IRON_CHESTPLATE = armour("chestplate", net.minecraft.world.item.ArmorItem.Type.CHESTPLATE);
    public static final DeferredItem<net.minecraft.world.item.ArmorItem> STAR_IRON_LEGGINGS = armour("leggings", net.minecraft.world.item.ArmorItem.Type.LEGGINGS);
    public static final DeferredItem<net.minecraft.world.item.ArmorItem> STAR_IRON_BOOTS = armour("boots", net.minecraft.world.item.ArmorItem.Type.BOOTS);

    /** Star iron came through the atmosphere to get here, so none of it burns. */
    private static Item.Properties toolProps() {
        return new Item.Properties().rarity(Rarity.RARE).fireResistant().durability(StarIron.TIER.getUses());
    }

    private static DeferredItem<net.minecraft.world.item.ArmorItem> armour(String piece, net.minecraft.world.item.ArmorItem.Type type) {
        return ITEMS.registerItem("star_iron_" + piece,
                p -> new StarIronArmourItem(StarIron.armour(), type, p),
                new Item.Properties().rarity(Rarity.RARE).fireResistant().durability(type.getDurability(40)));
    }

    public static List<DeferredItem<net.minecraft.world.item.ArmorItem>> starIronArmour() {
        return List.of(STAR_IRON_HELMET, STAR_IRON_CHESTPLATE, STAR_IRON_LEGGINGS, STAR_IRON_BOOTS);
    }

    /** The rite's fuel - only the vaults have them. */
    public static final DeferredItem<StormRodItem> STORM_ROD = ITEMS.registerItem("storm_rod", StormRodItem::new,
            new Item.Properties());
    public static final DeferredItem<MirrorItem> MAGE_MIRROR = ITEMS.registerItem(
        "mage_mirror", MirrorItem::new, new Properties().stacksTo(1).rarity(Rarity.RARE)
    );
    public static final DeferredItem<PocketMageItem> POCKET_MAGE = ITEMS.registerItem(
        "pocket_mage", PocketMageItem::new, new Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()
    );

    public static final DeferredItem<Item> SLEEPERS_EMBER = ITEMS.registerItem("sleepers_ember",
            p -> new LoreItem(p, "item.wakingworld.sleepers_ember.tooltip", true), new Item.Properties().rarity(Rarity.RARE).fireResistant());
    public static final DeferredItem<Item> RUNE_STONE = rune("stone");
    public static final DeferredItem<Item> RUNE_EARTH = rune("earth");
    public static final DeferredItem<Item> RUNE_SANDSTONE = rune("sandstone");
    public static final DeferredItem<Item> RUNE_ICE = rune("ice");
    public static final DeferredItem<Item> RUNE_PRISMARINE = rune("prismarine");
    public static final DeferredItem<Item> RUNE_MOSS = rune("moss");

    /** A colossus' own theme, pressed onto a disc: every giant leaves its music behind when it falls (the Titan its own). */
    public static final DeferredItem<Item> DISC_STONE = disc("stone");
    public static final DeferredItem<Item> DISC_EARTH = disc("earth");
    public static final DeferredItem<Item> DISC_SANDSTONE = disc("sandstone");
    public static final DeferredItem<Item> DISC_ICE = disc("ice");
    public static final DeferredItem<Item> DISC_PRISMARINE = disc("prismarine");
    public static final DeferredItem<Item> DISC_MOSS = disc("moss");
    public static final DeferredItem<Item> DISC_TITAN = disc("titan");

    private static DeferredItem<Item> disc(String kind) {
        net.minecraft.resources.ResourceKey<net.minecraft.world.item.JukeboxSong> song = net.minecraft.resources.ResourceKey.create(
                Registries.JUKEBOX_SONG, ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, "colossus_" + kind));
        return ITEMS.registerItem("music_disc_" + kind, Item::new, new Item.Properties().stacksTo(1).rarity(Rarity.RARE).jukeboxPlayable(song));
    }

    private static final Map<String, DeferredItem<Item>> DISCS = Map.of(
            "stone", DISC_STONE, "earth", DISC_EARTH, "sandstone", DISC_SANDSTONE, "ice", DISC_ICE,
            "prismarine", DISC_PRISMARINE, "moss", DISC_MOSS, "titan", DISC_TITAN);

    /** The music disc a colossus of this kind leaves behind, or null. */
    public static Item discFor(String kind) {
        DeferredItem<Item> d = DISCS.get(kind);
        return d == null ? null : d.get();
    }

    public static List<DeferredItem<Item>> discs() {
        return List.of(DISC_STONE, DISC_EARTH, DISC_SANDSTONE, DISC_ICE, DISC_PRISMARINE, DISC_MOSS, DISC_TITAN);
    }

    private static DeferredItem<Item> rune(String kind) {
        return ITEMS.registerItem("rune_" + kind, p -> new LoreItem(p, "item.wakingworld.rune.tooltip", false), new Item.Properties().rarity(Rarity.UNCOMMON));
    }

    /** The story: letters the people who left wrote (written for the place they are found in), and the guide. */
    public static final DeferredItem<me.lovkar.wakingworld.story.DeadLetterItem> DEAD_LETTER = ITEMS.registerItem("dead_letter", me.lovkar.wakingworld.story.DeadLetterItem::new,
            new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<me.lovkar.wakingworld.story.AlmanacItem> ALMANAC = ITEMS.registerItem("almanac", me.lovkar.wakingworld.story.AlmanacItem::new,
            new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    /** The Wayfarer's Chart: the lands you have walked, drawn where they lie. Its own item, not a page. */
    public static final DeferredItem<me.lovkar.wakingworld.land.LandAtlasItem> LAND_ATLAS = ITEMS.registerItem("land_atlas",
            me.lovkar.wakingworld.land.LandAtlasItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));

    public static final DeferredItem<Item> STONE_THRALL_EGG = ITEMS.registerItem("stone_thrall_spawn_egg",
            p -> new net.neoforged.neoforge.common.DeferredSpawnEggItem(WakingWorld.STONE_THRALL, 0x6E6A70, 0xFF8A2A, p), new Item.Properties());
    public static final DeferredItem<Item> EMBER_WRAITH_EGG = ITEMS.registerItem("ember_wraith_spawn_egg",
            p -> new net.neoforged.neoforge.common.DeferredSpawnEggItem(WakingWorld.EMBER_WRAITH, 0x2A1E1C, 0xFF6A1A, p), new Item.Properties());
    public static final DeferredItem<Item> RUNE_SENTINEL_EGG = ITEMS.registerItem("rune_sentinel_spawn_egg",
            p -> new net.neoforged.neoforge.common.DeferredSpawnEggItem(WakingWorld.RUNE_SENTINEL, 0x5A5A66, 0x66D8FF, p), new Item.Properties());
    public static final DeferredItem<Item> DROWNED_KEEPER_EGG = ITEMS.registerItem("drowned_keeper_spawn_egg",
            p -> new net.neoforged.neoforge.common.DeferredSpawnEggItem(WakingWorld.DROWNED_KEEPER, 0x2C6E68, 0x9AE0D8, p), new Item.Properties());

    public static List<DeferredItem<Item>> runes() {
        return List.of(RUNE_STONE, RUNE_EARTH, RUNE_SANDSTONE, RUNE_ICE, RUNE_PRISMARINE, RUNE_MOSS);
    }

    /** The mod's own creative tab. */
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, WakingWorld.MODID);
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register(
        "wakingworld",
        () -> CreativeModeTab.builder(Row.TOP, 0)
                .title(Component.translatable("itemGroup.wakingworld"))
                .icon(() -> new ItemStack((ItemLike)COLOSSUS_HEART.get()))
                .displayItems((var0, var1) -> {
                    var1.accept((ItemLike)ALMANAC.get());
                    var1.accept((ItemLike)LAND_ATLAS.get());
                    var1.accept((ItemLike)DEAD_LETTER.get());
                    var1.accept((ItemLike)COLOSSUS_HEART.get());

                    for (DeferredItem var3 : sigils()) {
                        var1.accept((ItemLike)var3.get());
                    }

                    var1.accept((ItemLike)VOID_SIGIL.get());
                    var1.accept((ItemLike)COLOSSUS_HAMMER.get());
                    var1.accept((ItemLike)HORN_OF_WAKING.get());
                    var1.accept((ItemLike)SIGNAL_HORN.get());
                    var1.accept((ItemLike)TITAN_KEY.get());
                    var1.accept((ItemLike)HOURGLASS.get());
                    var1.accept((ItemLike)HEART_OF_THE_END.get());
                    var1.accept((ItemLike)SLEEPERS_EMBER.get());
                    var1.accept((ItemLike)STAR_IRON.get());
                    var1.accept((ItemLike)CataclysmBlocks.STARSTONE_ITEM.get());
                    var1.accept((ItemLike)STAR_IRON_SWORD.get());
                    var1.accept((ItemLike)STAR_IRON_PICKAXE.get());
                    var1.accept((ItemLike)STAR_IRON_AXE.get());
                    var1.accept((ItemLike)STAR_IRON_SHOVEL.get());
                    var1.accept((ItemLike)STAR_IRON_HOE.get());

                    for (DeferredItem var7 : starIronArmour()) {
                        var1.accept((ItemLike)var7.get());
                    }

                    for (DeferredItem var8 : runes()) {
                        var1.accept((ItemLike)var8.get());
                    }

                    for (DeferredItem var9 : discs()) {
                        var1.accept((ItemLike)var9.get());
                    }

                    var1.accept((ItemLike)WakingRitual.ALTAR_ITEM.get());
                    var1.accept((ItemLike)WakingRitual.SIGIL_ALTAR_ITEM.get());
                    var1.accept((ItemLike)KingdomBlocks.THRONE_ITEM.get());
                    var1.accept((ItemLike)MageBlocks.RITE_STONE_ITEM.get());
                    var1.accept((ItemLike)STORM_ROD.get());
                    var1.accept((ItemLike)MAGE_MIRROR.get());
                    var1.accept((ItemLike)POCKET_MAGE.get());
                    var1.accept((ItemLike)STONE_THRALL_EGG.get());
                    var1.accept((ItemLike)EMBER_WRAITH_EGG.get());
                    var1.accept((ItemLike)RUNE_SENTINEL_EGG.get());
                    var1.accept((ItemLike)DROWNED_KEEPER_EGG.get());
                })
                .build()
    );

    private static final Map<String, DeferredItem<Item>> SIGILS = Map.of(
            "stone", SIGIL_STONE, "earth", SIGIL_EARTH, "sandstone", SIGIL_SANDSTONE,
            "ice", SIGIL_ICE, "prismarine", SIGIL_PRISMARINE, "moss", SIGIL_MOSS);

    private static DeferredItem<Item> sigil(String kind) {
        return ITEMS.registerItem("sigil_" + kind, p -> new LoreItem(p, "item.wakingworld.sigil.tooltip", false),
                new Item.Properties().rarity(Rarity.RARE).fireResistant());
    }

    /** The sigil a kind drops, or null (the Titan drops none - it is the end of the road). */
    public static Item sigilFor(String kind) {
        DeferredItem<Item> d = SIGILS.get(kind);
        return d == null ? null : d.get();
    }

    public static List<DeferredItem<Item>> sigils() {
        return List.of(SIGIL_STONE, SIGIL_EARTH, SIGIL_SANDSTONE, SIGIL_ICE, SIGIL_PRISMARINE, SIGIL_MOSS);
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        TABS.register(modBus);
        StarIron.register(modBus);
        modBus.addListener(WakingItems::creativeTabs);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ColossusHammerItem::onFall);
    }

    private static ResourceKey<CreativeModeTab> tab(String name) {
        return ResourceKey.create(Registries.CREATIVE_MODE_TAB, ResourceLocation.withDefaultNamespace(name));
    }

    private static void creativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == tab("combat")) {
            event.accept(COLOSSUS_HAMMER);
            event.accept(STAR_IRON_SWORD);
            event.accept(STAR_IRON_AXE);
            for (DeferredItem<net.minecraft.world.item.ArmorItem> a : starIronArmour()) event.accept(a);
        } else if (event.getTabKey() == tab("ingredients")) {
            event.accept(COLOSSUS_HEART);
            for (DeferredItem<Item> s : sigils()) event.accept(s);
            event.accept(SLEEPERS_EMBER);
            event.accept(STAR_IRON);
            for (DeferredItem<Item> r : runes()) event.accept(r);
        } else if (event.getTabKey() == tab("tools_and_utilities")) {
            event.accept(HORN_OF_WAKING);
            event.accept(SIGNAL_HORN);
            event.accept(TITAN_KEY);
            event.accept(HOURGLASS);
            event.accept(HEART_OF_THE_END);
            event.accept(ALMANAC);
            event.accept(LAND_ATLAS);
            event.accept(STAR_IRON_PICKAXE);
            event.accept(STAR_IRON_AXE);
            event.accept(STAR_IRON_SHOVEL);
            event.accept(STAR_IRON_HOE);
        }
    }
}
