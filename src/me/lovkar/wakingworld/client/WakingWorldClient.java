package me.lovkar.wakingworld.client;

import me.lovkar.wakingworld.ClientHooks;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.entity.ColossusPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import java.util.List;
import java.util.UUID;
import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.gui.AlmanacScreen;
import me.lovkar.wakingworld.client.gui.AtlasScreen;
import me.lovkar.wakingworld.client.gui.KingScreen;
import me.lovkar.wakingworld.client.gui.LetterScreen;
import me.lovkar.wakingworld.client.gui.MageScreen;
import me.lovkar.wakingworld.client.gui.TradeScreen;
import me.lovkar.wakingworld.client.particle.EmberParticle;
import me.lovkar.wakingworld.client.particle.RingParticle;
import me.lovkar.wakingworld.client.particle.RuneParticle;
import me.lovkar.wakingworld.kingdom.KingEntity;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import me.lovkar.wakingworld.mage.MageBlocks;
import me.lovkar.wakingworld.mage.MageEntity;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.ritual.WakingRitual;
import me.lovkar.wakingworld.story.Cinematics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.FallingBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterLayerDefinitions;
import net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.event.tick.PlayerTickEvent.Post;
import net.neoforged.neoforge.event.tick.PlayerTickEvent.Pre;

public final class WakingWorldClient {
    private WakingWorldClient() {
    }

    public static void init(IEventBus modBus, net.neoforged.fml.ModContainer container) {
        // the Config button in the mod list: NeoForge's generated screen over both config files
        container.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                (c, parent) -> new net.neoforged.neoforge.client.gui.ConfigurationScreen(c, parent));
        WakingWorld.hooks = new ClientHooks() {
            @Override
            public void spearFlight(net.minecraft.world.entity.Entity spear) {
                if (spear instanceof me.lovkar.wakingworld.entity.ThrownTitanSpear flying) TitanSpearClient.tick(flying);
            }

            @Override
            public void spearFx(me.lovkar.wakingworld.titanspear.SpearFx fx) {
                TitanSpearClient.fx(fx);
            }

            @Override
            public void sigilState(me.lovkar.wakingworld.network.WakingNet.SigilState state) {
                me.lovkar.wakingworld.client.spear.SigilScreen.onState(state);
            }

            @Override
            public void openSigils(me.lovkar.wakingworld.network.WakingNet.SigilState state) {
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.spear.SigilScreen(state));
            }

            @Override
            public void handoverOpen(java.util.UUID target, String targetName, long suggested, boolean inkAvailable) {
                net.minecraft.client.Minecraft.getInstance().setScreen(
                        new me.lovkar.wakingworld.client.spear.HandoverScreen(target, targetName, suggested, inkAvailable));
            }

            @Override
            public void spearDash(net.minecraft.world.entity.player.Player player, Vec3 start, Vec3 dir, double length, double range, double speed, int ticks) {
                me.lovkar.wakingworld.client.spear.SpearMotionClient.startDash(player, start, dir, length, range, speed, ticks);
            }

            @Override
            public void spearChainReleased(net.minecraft.world.entity.player.Player player) {
                me.lovkar.wakingworld.client.spear.SpearMotionClient.chainReleased(player);
            }

            @Override
            public me.lovkar.wakingworld.titanspear.Ability spearUseAbility(net.minecraft.world.item.ItemStack stack) {
                return me.lovkar.wakingworld.client.spear.SpearKeys.displayed(stack);
            }

            @Override
            public void spearUseBegins(net.minecraft.world.item.ItemStack stack) {
                me.lovkar.wakingworld.client.spear.SpearKeys.beforeUse(stack);
            }

            @Override
            public boolean spearComboOpen(me.lovkar.wakingworld.titanspear.Ability ability, long start) {
                return me.lovkar.wakingworld.client.spear.SpearComboClient.open(ability, start);
            }

            @Override
            public void spearComboUsed(me.lovkar.wakingworld.titanspear.Ability ability, long now) {
                me.lovkar.wakingworld.client.spear.SpearComboClient.used(ability, now);
            }

            @Override
            public void spearComboStarted() {
                me.lovkar.wakingworld.client.spear.SpearComboClient.started();
            }

            @Override
            public void spearCut(net.minecraft.world.entity.player.Player player) {
                me.lovkar.wakingworld.client.spear.SpearMotionClient.cut(player);
            }

            @Override
            public void spearSlam(net.minecraft.world.entity.player.Player player) {
                me.lovkar.wakingworld.client.spear.SpearMotionClient.startSlam(player);
            }

            @Override
            public void spearReleased(net.minecraft.world.entity.player.Player player, me.lovkar.wakingworld.titanspear.Ability ability) {
                TitanSpearClient.released(player, ability);
            }

            @Override
            public void shakeAt(Vec3 at, float strength, double range) {
                ScreenShake.impact(at, strength, range);
            }

            @Override
            public void shake(float strength) {
                ScreenShake.add(strength);
            }

            @Override
            public void wave(Vec3 from, double speed, double maxRadius, float strength) {
                ScreenShake.wave(from, speed, maxRadius, strength);
            }

            @Override
            public void bloodMoon(boolean red) {
                RedSky.set(red);
            }

            @Override
            public void omen(int tint, int ticks) {
                OmenSky.begin(tint, ticks);
            }

            @Override
            public void atlas(String lands) {
                LandAtlas.set(lands);
            }

            @Override
            public void landCard(String name, String lore, String kind, net.minecraft.core.BlockPos at) {
                LandCard.show(name, lore, kind);
                if (me.lovkar.wakingworld.WakingConfig.landWaypoints()) {
                    LandWaypoints.place(name, at.getX(), at.getY(), at.getZ());
                }
            }

            @Override
            public void openAtlas() {
                // ask for the lands first: they land while the chart is still unrolling
                me.lovkar.wakingworld.network.WakingNet.requestAtlas();
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.gui.AtlasScreen());
            }

            @Override
            public void openAlmanac() {
                // ask for the atlas first: it arrives while the reader is still on the first page
                me.lovkar.wakingworld.network.WakingNet.requestAtlas();
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.gui.AlmanacScreen());
            }

            @Override
            public void openLetter(net.minecraft.world.item.ItemStack stack) {
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.gui.LetterScreen(stack));
            }

            @Override
            public void openKing(me.lovkar.wakingworld.kingdom.KingEntity king) {
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.gui.KingScreen(king));
            }

            @Override
            public void openMage(me.lovkar.wakingworld.mage.MageEntity mage) {
                net.minecraft.client.Minecraft.getInstance().setScreen(new me.lovkar.wakingworld.client.gui.MageScreen(mage));
            }

            @Override
            public void openTrade(me.lovkar.wakingworld.kingdom.TownsfolkEntity trader, net.minecraft.world.item.trading.MerchantOffers offers) {
                net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                if (mc.screen instanceof me.lovkar.wakingworld.client.gui.TradeScreen open && open.trader() == trader) open.refresh(offers);
                else mc.setScreen(new me.lovkar.wakingworld.client.gui.TradeScreen(trader, offers));
            }

            @Override
            public void cineSetup(int renderDistance) {
                Cinematic.setup(renderDistance);
            }

            @Override
            public void cineStart(java.util.List<me.lovkar.wakingworld.story.Cinematics.Key> keys, int fadeIn, int fadeOut, boolean bossBar) {
                Cinematic.start(keys, fadeIn, fadeOut, bossBar);
            }

            @Override
            public void cineStop() {
                Cinematic.stop();
            }

            @Override
            public void voiceData(java.util.UUID id, int status, int index, int total, byte[] data) {
                LetterVoicePlayer.receive(id, status, index, total, data);
            }

            @Override
            public String voiceState(java.util.UUID id) {
                LetterVoicePlayer.ask(id);
                return switch (LetterVoicePlayer.state(id)) {
                    case READY -> "ready";
                    case PENDING, LOADING, UNKNOWN -> "pending";
                    default -> null;
                };
            }
        };
        modBus.addListener(WakingWorldClient::registerRenderers);
        modBus.addListener(WakingWorldClient::registerLayers);
        modBus.addListener(WakingWorldClient::registerParticles);
        modBus.addListener(WakingWorldClient::registerReloadListeners);
        TitanSpearClient.register(modBus);
        me.lovkar.wakingworld.client.spear.SpearKeys.register(modBus);
        me.lovkar.wakingworld.client.spear.SpearDecorator.register(modBus);
        me.lovkar.wakingworld.client.spear.SigilHands.register();
        me.lovkar.wakingworld.client.spear.SigilRiteFx.register();
        NeoForge.EVENT_BUS.addListener(WakingWorldClient::localPlayerTickStart);
        NeoForge.EVENT_BUS.addListener(WakingWorldClient::localPlayerTickEnd);
        NeoForge.EVENT_BUS.addListener(ScreenShake::clientTick);
        NeoForge.EVENT_BUS.addListener(ScreenShake::onCameraAngles);
        NeoForge.EVENT_BUS.addListener(BossMusic::clientTick);
        NeoForge.EVENT_BUS.addListener(BossMusic::onSelectMusic);
        NeoForge.EVENT_BUS.addListener(ColossusBossBar::onBossBar);
        NeoForge.EVENT_BUS.addListener(MageBar::onBossBar);
        // the tick handler runs before other mods' (HIGHEST) so the crosshair target is gone before Jade & co
        // read it; the letterbox and fades draw after everyone else (LOWEST) so nothing sits on top of them
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Cinematic::tickPre);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Cinematic::clientTick);
        NeoForge.EVENT_BUS.addListener(Cinematic::renderFrame);
        NeoForge.EVENT_BUS.addListener(Cinematic::computeFov);
        NeoForge.EVENT_BUS.addListener(Cinematic::guiLayer);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, Cinematic::guiPre);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, Cinematic::guiPost);
        NeoForge.EVENT_BUS.addListener(LetterVoicePlayer::clientTick);
        NeoForge.EVENT_BUS.addListener(LandMap::clientTick);
        NeoForge.EVENT_BUS.addListener(LandMap::onLeave);
        // a world left without unloading its chunks one by one leaves no stale kneeler in the Sigil Altar's client index
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) ->
                me.lovkar.wakingworld.ritual.SigilAltarBlockEntity.clearClientIndex());
        NeoForge.EVENT_BUS.addListener(LandCard::clientTick);
        NeoForge.EVENT_BUS.addListener(LandCard::render);
        NeoForge.EVENT_BUS.addListener(RedSky::clientTick);          // the blood moon, not a perk
        NeoForge.EVENT_BUS.addListener(RedSky::onFogColour);
        NeoForge.EVENT_BUS.addListener(RedSky::render);
        NeoForge.EVENT_BUS.addListener(OmenSky::clientTick);
        NeoForge.EVENT_BUS.addListener(OmenSky::render);
        // supporter perks (cosmetic): only with SupporterList.ENABLED - otherwise nothing registered, nothing fetched
        if (me.lovkar.wakingworld.supporter.SupporterList.ENABLED) {
            NeoForge.EVENT_BUS.addListener(SupporterAura::clientTick);
            NeoForge.EVENT_BUS.addListener(SupporterLink::registerClientCommands);
            NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn e) ->
                    me.lovkar.wakingworld.supporter.SupporterList.refreshAsync()); // a fresh list for every world or server joined
            me.lovkar.wakingworld.supporter.SupporterList.refreshAsync();
        }
    }

    private static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        for (GarbModel.Kind k : GarbModel.Kind.values()) event.registerLayerDefinition(k.layer, () -> GarbModel.createLayer(k));
        event.registerLayerDefinition(MageModel.LAYER, MageModel::create);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(WakingWorld.COLOSSUS.get(), ColossusRenderer::new);
        event.registerEntityRenderer(WakingWorld.THROWN_MASS.get(), ThrownMassRenderer::new);
        event.registerEntityRenderer(WakingWorld.TITAN_SPEAR.get(), ThrownTitanSpearRenderer::new);
        event.registerEntityRenderer(WakingWorld.METEOR.get(), MeteorRenderer::new);
        event.registerEntityRenderer(WakingWorld.TORNADO.get(), TornadoRenderer::new);
        event.registerEntityRenderer(WakingWorld.RUBBLE.get(), net.minecraft.client.renderer.entity.FallingBlockRenderer::new);
        event.registerBlockEntityRenderer(me.lovkar.wakingworld.ritual.WakingRitual.ALTAR_ENTITY.get(), AltarRenderer::new);
        event.registerBlockEntityRenderer(me.lovkar.wakingworld.mage.MageBlocks.RITE_STONE_ENTITY.get(), RiteStoneRenderer::new);
        event.registerBlockEntityRenderer(me.lovkar.wakingworld.ritual.WakingRitual.SIGIL_ALTAR_ENTITY.get(), me.lovkar.wakingworld.client.spear.SigilAltarRenderer::new);
        event.registerEntityRenderer(WakingWorld.STONE_THRALL.get(), StoneThrallRenderer::new);
        event.registerEntityRenderer(WakingWorld.EMBER_WRAITH.get(), EmberWraithRenderer::new);
        event.registerEntityRenderer(WakingWorld.RUNE_SENTINEL.get(), RuneSentinelRenderer::new);
        event.registerEntityRenderer(WakingWorld.DROWNED_KEEPER.get(), DrownedKeeperRenderer::new);
        event.registerEntityRenderer(WakingWorld.GUARD.get(), ctx -> new KingdomHumanRenderer<>(ctx, false));
        event.registerEntityRenderer(WakingWorld.TOWNSFOLK.get(), ctx -> new KingdomHumanRenderer<>(ctx, false));
        event.registerEntityRenderer(WakingWorld.KING.get(), ctx -> new KingdomHumanRenderer<>(ctx, true));
        event.registerEntityRenderer(WakingWorld.DARK_MAGE.get(), MageRenderer::new);
        event.registerEntityRenderer(WakingWorld.WARD_STONE.get(), WardStoneRenderer::new);
    }

    private static void registerParticles(net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.RUNE.get(), me.lovkar.wakingworld.client.particle.RuneParticle.Provider::new);
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.RING.get(), me.lovkar.wakingworld.client.particle.RingParticle.Provider::new);
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.EMBER.get(), me.lovkar.wakingworld.client.particle.EmberParticle.Provider::new);
        // the Titan's Void Spear's own (plan 2 section 6.2)
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.VOID_MOTE.get(), me.lovkar.wakingworld.client.particle.VoidMoteParticle.Provider::new);
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.SPARK.get(), me.lovkar.wakingworld.client.particle.SparkParticle.Provider::new);
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.FLASH.get(), me.lovkar.wakingworld.client.particle.FlashParticle.Provider::new);
        event.registerSpriteSet(me.lovkar.wakingworld.particle.WakingParticles.SHARD.get(), me.lovkar.wakingworld.client.particle.ShardParticle.Provider::new);
    }

    private static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        // baked quads hold atlas sprites - throw them away when resources reload
        event.registerReloadListener((ResourceManagerReloadListener) (ResourceManager manager) -> BakedBody.clear());
    }

    // The giant's body is solid exactly while the client moves its own player: that player bumps
    // into legs and arms, while the server's movement checks, falling rubble and items never see
    // the boxes (see ColossusPart.solidForLocalPlayer).
    private static void localPlayerTickStart(PlayerTickEvent.Pre event) {
        if (event.getEntity().level().isClientSide && event.getEntity().isLocalPlayer()) {
            ColossusPart.solidForLocalPlayer = true;
            ColossusPart.localPlayerBox = event.getEntity().getBoundingBox();
        }
    }

    private static void localPlayerTickEnd(PlayerTickEvent.Post event) {
        if (event.getEntity().level().isClientSide && event.getEntity().isLocalPlayer()) ColossusPart.solidForLocalPlayer = false;
    }
}
