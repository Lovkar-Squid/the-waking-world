package me.lovkar.wakingworld;

import me.lovkar.wakingworld.client.WakingWorldClient;
import me.lovkar.wakingworld.command.WakingCommands;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.ThrownMassEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import me.lovkar.wakingworld.advancement.WakingTriggers;
import me.lovkar.wakingworld.cataclysm.BloodMoon;
import me.lovkar.wakingworld.cataclysm.CataclysmBlocks;
import me.lovkar.wakingworld.cataclysm.Cataclysms;
import me.lovkar.wakingworld.cataclysm.MeteorEntity;
import me.lovkar.wakingworld.cataclysm.TornadoEntity;
import me.lovkar.wakingworld.entity.DrownedKeeperEntity;
import me.lovkar.wakingworld.entity.EmberWraithEntity;
import me.lovkar.wakingworld.entity.RubbleEntity;
import me.lovkar.wakingworld.entity.RuneSentinelEntity;
import me.lovkar.wakingworld.entity.StoneThrallEntity;
import me.lovkar.wakingworld.entity.VoidGuard;
import me.lovkar.wakingworld.entity.WakingSpawns;
import me.lovkar.wakingworld.item.HeartOfTheEndItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.kingdom.GuardEntity;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.KingdomBlocks;
import me.lovkar.wakingworld.kingdom.KingdomBuild;
import me.lovkar.wakingworld.kingdom.KingdomDressing;
import me.lovkar.wakingworld.kingdom.KingdomEvents;
import me.lovkar.wakingworld.kingdom.KingdomSiege;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.land.Lands;
import me.lovkar.wakingworld.mage.MageBlocks;
import me.lovkar.wakingworld.mage.MageEntity;
import me.lovkar.wakingworld.mage.WardStoneEntity;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.ritual.DragonEggGuard;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.ruin.RuinLedger;
import me.lovkar.wakingworld.story.Cinematics;
import me.lovkar.wakingworld.story.Welcome;
import me.lovkar.wakingworld.worldgen.Tidy;
import me.lovkar.wakingworld.worldgen.WakingStructures;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType.Builder;
import net.neoforged.fml.config.ModConfig.Type;

@Mod(WakingWorld.MODID)
public class WakingWorld {
    public static final String MODID = "wakingworld";
    public static final Logger LOGGER = LoggerFactory.getLogger("The Waking World");
    /** The client's side of things (camera shake); a no-op on a dedicated server. */
    public static ClientHooks hooks = ClientHooks.NONE;

    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<ColossusEntity>> COLOSSUS = ENTITIES.register("colossus",
            () -> EntityType.Builder.of(ColossusEntity::new, MobCategory.MONSTER)
                    .sized(3.0F, 6.0F)
                    .eyeHeight(5.5F)
                    .clientTrackingRange(24)
                    .updateInterval(2)
                    .fireImmune()
                    .build("colossus"));

    public static final DeferredHolder<EntityType<?>, EntityType<ThrownMassEntity>> THROWN_MASS = ENTITIES.register("thrown_mass",
            () -> EntityType.Builder.<ThrownMassEntity>of(ThrownMassEntity::new, MobCategory.MISC)
                    .sized(2.2F, 2.2F)
                    .clientTrackingRange(16)
                    .updateInterval(1)
                    .fireImmune()
                    .build("thrown_mass"));

    /** The Titan's Void Spear in the air: flight, rift and the way home (plan 2.3). */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.ThrownTitanSpear>> TITAN_SPEAR = ENTITIES.register("titan_spear",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.ThrownTitanSpear>of(me.lovkar.wakingworld.entity.ThrownTitanSpear::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(11)                                  // 176 blocks: a charged rift opens up to 150 blocks out (round 3)
                    .updateInterval(1)
                    .fireImmune()
                    .build("titan_spear"));

    /** The vaults' keeper: a stone-bodied undead (see StoneThrallEntity). */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.StoneThrallEntity>> STONE_THRALL = ENTITIES.register("stone_thrall",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.StoneThrallEntity>of(me.lovkar.wakingworld.entity.StoneThrallEntity::new, MobCategory.MONSTER)
                    .sized(0.7F, 1.95F)
                    .clientTrackingRange(8)
                    .fireImmune()
                    .build("stone_thrall"));

    /** A block a colossus sent flying (vanilla's falling block that remembers its fight - see RubbleEntity). */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.RubbleEntity>> RUBBLE = ENTITIES.register("rubble",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.RubbleEntity>of(me.lovkar.wakingworld.entity.RubbleEntity::new, MobCategory.MISC)
                    .sized(0.98F, 0.98F)
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .build("rubble"));

    /** The dungeons' keepers: the Ember Wraith of the forges, the Rune Sentinel of the deeper vaults, the Drowned Keeper of the cisterns. */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.EmberWraithEntity>> EMBER_WRAITH = ENTITIES.register("ember_wraith",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.EmberWraithEntity>of(me.lovkar.wakingworld.entity.EmberWraithEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.95F).clientTrackingRange(8).fireImmune().build("ember_wraith"));
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.RuneSentinelEntity>> RUNE_SENTINEL = ENTITIES.register("rune_sentinel",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.RuneSentinelEntity>of(me.lovkar.wakingworld.entity.RuneSentinelEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.99F).clientTrackingRange(8).build("rune_sentinel"));
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.entity.DrownedKeeperEntity>> DROWNED_KEEPER = ENTITIES.register("drowned_keeper",
            () -> EntityType.Builder.<me.lovkar.wakingworld.entity.DrownedKeeperEntity>of(me.lovkar.wakingworld.entity.DrownedKeeperEntity::new, MobCategory.MONSTER)
                    .sized(0.6F, 1.95F).clientTrackingRange(8).build("drowned_keeper"));

    /** The kingdom's people: guards (archers, knights, spearmen), the traders, the king. */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.kingdom.GuardEntity>> GUARD = ENTITIES.register("guard",
            () -> EntityType.Builder.<me.lovkar.wakingworld.kingdom.GuardEntity>of(me.lovkar.wakingworld.kingdom.GuardEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .build("guard"));
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.kingdom.TownsfolkEntity>> TOWNSFOLK = ENTITIES.register("townsfolk",
            () -> EntityType.Builder.<me.lovkar.wakingworld.kingdom.TownsfolkEntity>of(me.lovkar.wakingworld.kingdom.TownsfolkEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .build("townsfolk"));
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.kingdom.KingEntity>> KING = ENTITIES.register("king",
            () -> EntityType.Builder.<me.lovkar.wakingworld.kingdom.KingEntity>of(me.lovkar.wakingworld.kingdom.KingEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.62F)
                    .clientTrackingRange(10)
                    .build("king"));

    /** The man in the tower: neutral until struck, a boss after it. */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.mage.MageEntity>> DARK_MAGE = ENTITIES.register("dark_mage",
            () -> EntityType.Builder.of(me.lovkar.wakingworld.mage.MageEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.95F)
                    .eyeHeight(1.72F)
                    .clientTrackingRange(16)
                    .fireImmune()
                    .build("dark_mage"));
    public static final DeferredHolder<EntityType<?>, EntityType<WardStoneEntity>> WARD_STONE = ENTITIES.register(
        "ward_stone",
        () -> Builder.of(WardStoneEntity::new, MobCategory.MISC)
                .sized(0.9F, 0.9F)
                .clientTrackingRange(10)
                .updateInterval(1)
                .fireImmune()
                .noSummon()
                .build("ward_stone")
    );

    /** A falling star: the first of the Cataclysms. */
    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.cataclysm.MeteorEntity>> METEOR = ENTITIES.register("meteor",
            () -> EntityType.Builder.<me.lovkar.wakingworld.cataclysm.MeteorEntity>of(me.lovkar.wakingworld.cataclysm.MeteorEntity::new, MobCategory.MISC)
                    .sized(2.4F, 2.4F)
                    .clientTrackingRange(32)
                    .updateInterval(1)
                    .fireImmune()
                    .noSummon()
                    .build("meteor"));

    public static final DeferredHolder<EntityType<?>, EntityType<me.lovkar.wakingworld.cataclysm.TornadoEntity>> TORNADO = ENTITIES.register("tornado",
            () -> EntityType.Builder.<me.lovkar.wakingworld.cataclysm.TornadoEntity>of(me.lovkar.wakingworld.cataclysm.TornadoEntity::new, MobCategory.MISC)
                    .sized(6.0F, 30.0F)
                    .clientTrackingRange(16)
                    .updateInterval(2)
                    .fireImmune()
                    .noSummon()
                    .build("tornado"));

    public WakingWorld(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, WakingConfig.SPEC);
        ENTITIES.register(modBus);
        me.lovkar.wakingworld.worldgen.WakingStructures.register(modBus);
        WakingSounds.SOUNDS.register(modBus);
        me.lovkar.wakingworld.item.WakingItems.register(modBus);
        me.lovkar.wakingworld.titanspear.WakingComponents.register(modBus);
        me.lovkar.wakingworld.advancement.WakingTriggers.register(modBus);
        me.lovkar.wakingworld.particle.WakingParticles.register(modBus);
        me.lovkar.wakingworld.ritual.WakingRitual.register(modBus);
        me.lovkar.wakingworld.kingdom.KingdomBlocks.register(modBus);
        me.lovkar.wakingworld.cataclysm.CataclysmBlocks.register(modBus);
        me.lovkar.wakingworld.mage.MageBlocks.register(modBus);
        modBus.addListener(WakingWorld::registerAttributes);
        modBus.addListener(me.lovkar.wakingworld.network.WakingNet::register);
        modBus.addListener(me.lovkar.wakingworld.entity.WakingSpawns::register);
        // ahead of NeoForge's own item handlers for the vanilla containers (normal priority), which it then wraps
        modBus.addListener(net.neoforged.bus.api.EventPriority.HIGH, me.lovkar.wakingworld.titanspear.SpearContainers::onRegisterCapabilities);
        NeoForge.EVENT_BUS.addListener(WakingCommands::register);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.command.TitanSpearCommands::register);
        NeoForge.EVENT_BUS.addListener(WakingWorld::onMount);
        // last, so a damage boost another mod adds in the same event cannot carry a blow past the cores' floor
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, me.lovkar.wakingworld.entity.ColossusEntity::holdTheFloor);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.ruin.RuinLedger::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.ruin.RuinLedger::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.entity.VoidGuard::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.item.HeartOfTheEndItem::onClone);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.item.HeartOfTheEndItem::onRespawn);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.item.HeartOfTheEndItem::onJoin);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.ritual.DragonEggGuard::onJoin);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.ritual.DragonEggGuard::onLeave);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.story.Cinematics::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomEvents::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomEvents::onBreak);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomEvents::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.worldgen.Tidy::tick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomDressing::tick);  // the town grows into its tier
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomBuild::tick);     // the mason's queue
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.kingdom.KingdomSiege::tick);     // the engines and their volleys
        if (me.lovkar.wakingworld.supporter.SupporterList.ENABLED) {     // off only while the perks are parked
            NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.supporter.SupporterList::onServerStarted);
            NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.supporter.SupporterList::onServerTick);
        }
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.Cataclysms::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.BloodMoon::onEntityJoin);
        // the shelter: the world spawn and a server's spawn town of Lovkar Hub (compat.Sanctuary)
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.compat.HubZone::onServerAboutToStart);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.compat.HubZone::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.compat.HubZone::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.LavaRim::onNeighborNotify);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.LavaRim::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.LavaRim::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.cataclysm.BloodMoon::onChangeTarget);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.land.Lands::onLevelTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.story.Welcome::onJoin);
        // the Titan's Void Spear: pending copies go to their winners when they can take them
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onLogin);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onRespawn);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onLogout);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.TitanSpears::onDeath);
        // a working copy never lies as an item and never drops at death: first, before any other mod sees the item or the death
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, me.lovkar.wakingworld.titanspear.SpearGuard::onJoin);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, me.lovkar.wakingworld.titanspear.SpearGuard::onDeath);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearGuard::onLeave);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearBinding::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearBinding::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearGuard::onEquipmentChange);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearGuard::onServerTick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, me.lovkar.wakingworld.titanspear.SpearGuard::onSweep);
        // the abilities that run over several ticks (Void Dash, Shard Volley): the timelines, the dash's fall protection, and their cleanup
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearSkills::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearSkills::onLogout);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearSkills::onDeath);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearSkills::onFall);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearSkills::onServerStopped);
        // the Heart of the End's life steal (round 3 plan 3.8): the last listeners of a blow measure the health it took
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                (net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre e) -> me.lovkar.wakingworld.titanspear.SpearLifeSteal.pre(e.getEntity(), e.getSource()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,
                (net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) -> me.lovkar.wakingworld.titanspear.SpearLifeSteal.post(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e) -> me.lovkar.wakingworld.titanspear.SpearLifeSteal.tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) ->
                me.lovkar.wakingworld.titanspear.SpearLifeSteal.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) ->
                me.lovkar.wakingworld.titanspear.SpearLifeSteal.forget(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) me.lovkar.wakingworld.titanspear.SpearLifeSteal.forget(p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> me.lovkar.wakingworld.titanspear.SpearLifeSteal.clearAll());
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearRite::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearRite::onLogout);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.SpearRite::onServerStopped);
        // the sigils and their elements (sigil plan): the altar sessions and rituals, the statuses, the armour piercing
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onDamage);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onDeath);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onLogout);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onDimension);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.SigilSessions::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementStatuses::onServerTick);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementStatuses::onDeath);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementStatuses::onLogout);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementStatuses::onDimension);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementStatuses::onServerStopped);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementHooks::onIncoming);
        NeoForge.EVENT_BUS.addListener(me.lovkar.wakingworld.titanspear.sigil.ElementHooks::onServerStopped);
        if (FMLEnvironment.dist.isClient()) {
            container.registerConfig(ModConfig.Type.CLIENT, WakingConfig.CLIENT_SPEC);
            WakingWorldClient.init(modBus, container);
        }
        LOGGER.info("The Waking World 0.3.0-beta.10 - the world is waking. /wakingworld for the tools.");
    }

    /** Nobody sneaks out of a colossus' fist: a dismount is refused while it holds you (it lets go when it throws). */
    private static void onMount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof ColossusEntity colossus
                && colossus.isHolding(event.getEntityMounting()) && colossus.isAlive()
                && !(event.getEntityMounting() instanceof net.minecraft.server.level.ServerPlayer player && player.hasDisconnected())) {
            event.setCanceled(true);
        }
    }

    private static void registerAttributes(EntityAttributeCreationEvent event) {
        event.put(COLOSSUS.get(), ColossusEntity.createAttributes().build());
        event.put(STONE_THRALL.get(), me.lovkar.wakingworld.entity.StoneThrallEntity.createAttributes().build());
        event.put(EMBER_WRAITH.get(), me.lovkar.wakingworld.entity.EmberWraithEntity.createAttributes().build());
        event.put(RUNE_SENTINEL.get(), me.lovkar.wakingworld.entity.RuneSentinelEntity.createAttributes().build());
        event.put(DROWNED_KEEPER.get(), me.lovkar.wakingworld.entity.DrownedKeeperEntity.createAttributes().build());
        event.put(GUARD.get(), me.lovkar.wakingworld.kingdom.GuardEntity.createAttributes().build());
        event.put(TOWNSFOLK.get(), me.lovkar.wakingworld.kingdom.TownsfolkEntity.createAttributes().build());
        event.put(KING.get(), me.lovkar.wakingworld.kingdom.KingEntity.createAttributes().build());
        event.put(DARK_MAGE.get(), me.lovkar.wakingworld.mage.MageEntity.createAttributes().build());
    }
}
