package me.lovkar.wakingworld.network;

import net.minecraft.core.BlockPos;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.kingdom.TownsfolkEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import java.util.Optional;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import me.lovkar.wakingworld.land.Lands;
import me.lovkar.wakingworld.mage.MageEntity;
import me.lovkar.wakingworld.story.Cinematics;
import me.lovkar.wakingworld.story.DeadLetterItem;
import me.lovkar.wakingworld.story.LetterVoices;
import me.lovkar.wakingworld.supporter.SupporterCosmetics;
import me.lovkar.wakingworld.supporter.SupporterList;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

public final class WakingNet {
    private WakingNet() {
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(WakingWorld.MODID, path);
    }

    /** Server -> client: this trader's offers; open the screen. */
    public record OpenTrade(int entityId, MerchantOffers offers) implements CustomPacketPayload {
        public static final Type<OpenTrade> TYPE = new Type<>(id("open_trade"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenTrade> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OpenTrade::entityId, MerchantOffers.STREAM_CODEC, OpenTrade::offers, OpenTrade::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: buy offer {@code index} from trader {@code entityId}. */
    public record Buy(int entityId, int index) implements CustomPacketPayload {
        public static final Type<Buy> TYPE = new Type<>(id("buy"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Buy> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Buy::entityId, ByteBufCodecs.VAR_INT, Buy::index, Buy::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: set whom the Shard Volley of the Titan's Void Spear in the main hand aims at ({@code VolleyTargets} id 0-3). The server checks everything. */
    public record SetVolleyTargets(int mode) implements CustomPacketPayload {
        public static final Type<SetVolleyTargets> TYPE = new Type<>(id("set_volley_targets"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetVolleyTargets> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetVolleyTargets::mode, SetVolleyTargets::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: select ability {@code index} (0-4) on the Titan's Void Spear in the main hand. The server checks everything. */
    public record SetSpearAbility(int index) implements CustomPacketPayload {
        public static final Type<SetSpearAbility> TYPE = new Type<>(id("set_spear_ability"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SetSpearAbility> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SetSpearAbility::index, SetSpearAbility::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: begin the binding ritual for element {@code element} (0-5) at the altar the player kneels at. The server checks everything. */
    public record SigilBegin(int element) implements CustomPacketPayload {
        public static final Type<SigilBegin> TYPE = new Type<>(id("sigil_begin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SigilBegin> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SigilBegin::element, SigilBegin::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: put element {@code element} (0-5) on ability {@code ability} (-1: take it off); {@code bump} (-1 none) is the element a full ability gives up. */
    public record SigilAssign(int element, int ability, int bump) implements CustomPacketPayload {
        public static final Type<SigilAssign> TYPE = new Type<>(id("sigil_assign"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SigilAssign> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SigilAssign::element, ByteBufCodecs.VAR_INT, SigilAssign::ability,
                ByteBufCodecs.VAR_INT, SigilAssign::bump, SigilAssign::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: the screen was closed (outside a ritual): the session ends. */
    public record SigilCancel() implements CustomPacketPayload {
        public static final Type<SigilCancel> TYPE = new Type<>(id("sigil_cancel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SigilCancel> CODEC = StreamCodec.unit(new SigilCancel());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client -> server (round 3 plan 3.1): how many ticks the holder's client held the Titan spear it is about to release. Sent in the client
     * tick before the release, so it reaches the server before vanilla's release packet; the server reconciles it with its own count.
     */
    public record SpearChargeReport(int held) implements CustomPacketPayload {
        public static final Type<SpearChargeReport> TYPE = new Type<>(id("spear_charge_report"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SpearChargeReport> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, SpearChargeReport::held, SpearChargeReport::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client -> server (round 3 plan 3.3): a use of the Titan spear in the main hand fires {@code ability} (0-4, what the client shows), and
     * whether the client claims a combo. Sent before vanilla's use packet; the server checks everything.
     */
    public record SpearUseIntent(byte ability, boolean combo) implements CustomPacketPayload {
        public static final Type<SpearUseIntent> TYPE = new Type<>(id("spear_use_intent"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SpearUseIntent> CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, SpearUseIntent::ability, ByteBufCodecs.BOOL, SpearUseIntent::combo, SpearUseIntent::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server (round 3 plan 3.4): the holder cancelled the charge in his hand (the wheel key while charging). */
    public record SpearChargeCancel() implements CustomPacketPayload {
        public static final Type<SpearChargeCancel> TYPE = new Type<>(id("spear_charge_cancel"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SpearChargeCancel> CODEC = StreamCodec.unit(new SpearChargeCancel());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server (round 3 plan 3.7): begin binding relic {@code relic} (0 the Void Sigil, 1 the Heart of the End) at the Sigil Altar. */
    public record RelicBegin(byte relic) implements CustomPacketPayload {
        public static final Type<RelicBegin> TYPE = new Type<>(id("relic_begin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RelicBegin> CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, RelicBegin::relic, RelicBegin::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server -> client, to the holder alone (sigil plan 5.6): the screen's state. {@code mode} is {@link #SIGIL_OPEN}, {@link #SIGIL_REFRESH}
     * or {@link #SIGIL_CLOSE} (OPEN shows the screen: at the open, after the settle, after a refused Begin and after a broken ritual whose
     * session goes on; REFRESH updates a screen; CLOSE ends the session); {@code socketed} and {@code assign} are the ledger's (the {@code SpearSigils} bits), {@code unlocked} the
     * ability mask, {@code calmLeft} the ticks before elements may be moved, {@code altar} the altar he kneels at, {@code relics} the ledger's
     * relics (round 3 plan 3.7: bit 0 the Void Sigil, bit 1 the Heart of the End).
     */
    public record SigilState(byte mode, int socketed, int assign, int unlocked, int calmLeft, BlockPos altar, int relics) implements CustomPacketPayload {
        public static final Type<SigilState> TYPE = new Type<>(id("sigil_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SigilState> CODEC = net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs.composite(
                ByteBufCodecs.BYTE, SigilState::mode, ByteBufCodecs.VAR_INT, SigilState::socketed, ByteBufCodecs.VAR_INT, SigilState::assign,
                ByteBufCodecs.VAR_INT, SigilState::unlocked, ByteBufCodecs.VAR_INT, SigilState::calmLeft,
                BlockPos.STREAM_CODEC, SigilState::altar, ByteBufCodecs.VAR_INT, SigilState::relics, SigilState::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static final byte SIGIL_OPEN = 0, SIGIL_REFRESH = 1, SIGIL_CLOSE = 2;

    /**
     * Server -> client: open the hand-over screen (plan 2 section 9.1 step 2). {@code suggested} is the game's price for this copy;
     * {@code inkAvailable} says whether Ink exists here (without it the price is 0). The receiver's balance is never in it.
     */
    public record HandoverOpen(java.util.UUID target, String targetName, long suggested, boolean inkAvailable) implements CustomPacketPayload {
        public static final Type<HandoverOpen> TYPE = new Type<>(id("handover_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HandoverOpen> CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, HandoverOpen::target,
                ByteBufCodecs.STRING_UTF8, HandoverOpen::targetName,
                ByteBufCodecs.VAR_LONG, HandoverOpen::suggested,
                ByteBufCodecs.BOOL, HandoverOpen::inkAvailable, HandoverOpen::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: offer the spear to {@code target} for {@code price} Ink. The server runs every check again and takes a price of 0-100,000 only. */
    public record HandoverOffer(java.util.UUID target, long price) implements CustomPacketPayload {
        public static final Type<HandoverOffer> TYPE = new Type<>(id("handover_offer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, HandoverOffer> CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, HandoverOffer::target,
                ByteBufCodecs.VAR_LONG, HandoverOffer::price, HandoverOffer::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: the screen closed. */
    public record Leave(int entityId) implements CustomPacketPayload {
        public static final Type<Leave> TYPE = new Type<>(id("leave_trade"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Leave> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Leave::entityId, Leave::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: the director's camera path; play it. */
    public record CineStart(java.util.List<me.lovkar.wakingworld.story.Cinematics.Key> keys, int fadeIn, int fadeOut,
                            boolean bossBar) implements CustomPacketPayload {
        public static final Type<CineStart> TYPE = new Type<>(id("cine_start"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CineStart> CODEC = StreamCodec.composite(
                me.lovkar.wakingworld.story.Cinematics.Key.CODEC.apply(ByteBufCodecs.list()).cast(), CineStart::keys,
                ByteBufCodecs.VAR_INT, CineStart::fadeIn, ByteBufCodecs.VAR_INT, CineStart::fadeOut,
                ByteBufCodecs.BOOL, CineStart::bossBar, CineStart::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: cut. */
    public record CineStop() implements CustomPacketPayload {
        public static final Type<CineStop> TYPE = new Type<>(id("cine_stop"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CineStop> CODEC = StreamCodec.unit(new CineStop());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: a run begins - draw the world at this render distance until the cut. */
    public record CineSetup(int renderDistance) implements CustomPacketPayload {
        public static final Type<CineSetup> TYPE = new Type<>(id("cine_setup"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CineSetup> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, CineSetup::renderDistance, CineSetup::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: the stage is drawn, the camera rolls now. */
    public record CineReady() implements CustomPacketPayload {
        public static final Type<CineReady> TYPE = new Type<>(id("cine_ready"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CineReady> CODEC = StreamCodec.unit(new CineReady());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: I changed my supporter cosmetics on the service - tell everyone to look again. */
    public record CosmeticsChanged() implements CustomPacketPayload {
        public static final Type<CosmeticsChanged> TYPE = new Type<>(WakingNet.id("cosmetics_changed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CosmeticsChanged> CODEC = StreamCodec.unit(new CosmeticsChanged());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: the moon is red tonight (or it is not any more). */
    public record BloodMoonState(boolean on) implements CustomPacketPayload {
        public static final Type<BloodMoonState> TYPE = new Type<>(WakingNet.id("blood_moon"));
        public static final StreamCodec<RegistryFriendlyByteBuf, BloodMoonState> CODEC = StreamCodec.composite(
                net.minecraft.network.codec.ByteBufCodecs.BOOL, BloodMoonState::on, BloodMoonState::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: you have come into a named land - put its card up. */
    public record LandCard(String name, String lore, String kind, BlockPos at) implements CustomPacketPayload {
        public static final Type<LandCard> TYPE = new Type<>(WakingNet.id("land_card"));
        public static final StreamCodec<RegistryFriendlyByteBuf, LandCard> CODEC = StreamCodec.composite(
                net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, LandCard::name,
                net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, LandCard::lore,
                net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8, LandCard::kind,
                BlockPos.STREAM_CODEC, LandCard::at,
                LandCard::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: I opened the Almanac; what lands have I walked? */
    public record RequestAtlas() implements CustomPacketPayload {
        public static final Type<RequestAtlas> TYPE = new Type<>(WakingNet.id("request_atlas"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestAtlas> CODEC = StreamCodec.unit(new RequestAtlas());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server -> client: the lands, one per line as {@code name\tlore\tkind\tcellX\tcellZ}.
     *
     * <p>One string rather than a list of records on purpose: the atlas is read once when a book is
     * opened, never in a hot path, and a line-separated payload needs no codec of its own and no
     * versioning when a field is added to it.</p>
     */
    public record AtlasData(String lands) implements CustomPacketPayload {
        public static final Type<AtlasData> TYPE = new Type<>(WakingNet.id("atlas"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AtlasData> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, AtlasData::lands, AtlasData::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Client -> server: put a pin down at a spot, or take the nearest one away.
     *
     * <p>The chart is the only place a player ever sees their pins, so it is also where they make
     * them: no command to remember and no key to bind.</p>
     */
    public record PinAt(String name, int x, int z, boolean remove) implements CustomPacketPayload {
        public static final Type<PinAt> TYPE = new Type<>(WakingNet.id("pin"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PinAt> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, PinAt::name,
                ByteBufCodecs.VAR_INT, PinAt::x,
                ByteBufCodecs.VAR_INT, PinAt::z,
                ByteBufCodecs.BOOL, PinAt::remove,
                PinAt::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: something is coming - put the warning light on for this long. */
    public record OmenState(int tint, int ticks) implements CustomPacketPayload {
        public static final Type<OmenState> TYPE = new Type<>(WakingNet.id("omen"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OmenState> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, OmenState::tint, ByteBufCodecs.VAR_INT, OmenState::ticks, OmenState::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Server -> client: a supporter changed their look; fetch the list again. */
    public record RefreshCosmetics() implements CustomPacketPayload {
        public static final Type<RefreshCosmetics> TYPE = new Type<>(WakingNet.id("refresh_cosmetics"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RefreshCosmetics> CODEC = StreamCodec.unit(new RefreshCosmetics());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client -> server: send me this letter's voice. */
    public record RequestVoice(java.util.UUID id) implements CustomPacketPayload {
        public static final Type<RequestVoice> TYPE = new Type<>(WakingNet.id("request_voice"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestVoice> CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, RequestVoice::id, RequestVoice::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * Server -> client: a letter's voice, one piece of it (deflated 16 kHz 16-bit mono PCM, up to
     * {@link #VOICE_CHUNK} bytes a piece), or its status when there is nothing to send yet or ever.
     */
    public record VoiceData(java.util.UUID id, int status, int index, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<VoiceData> TYPE = new Type<>(WakingNet.id("voice_data"));
        public static final StreamCodec<RegistryFriendlyByteBuf, VoiceData> CODEC = StreamCodec.composite(
                net.minecraft.core.UUIDUtil.STREAM_CODEC, VoiceData::id,
                ByteBufCodecs.VAR_INT, VoiceData::status,
                ByteBufCodecs.VAR_INT, VoiceData::index,
                ByteBufCodecs.VAR_INT, VoiceData::total,
                ByteBufCodecs.byteArray(VOICE_CHUNK + 16), VoiceData::data, VoiceData::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static final int VOICE_CHUNK = 700_000;
    public static final int ORDER_MEEK = 3;
    public static final int ORDER_DEFEND = 4;
    public static final int ORDER_GUARD = 5;
    public static final int ORDER_MEND = 6;
    public static final int ORDER_LAMP = 7;
    public static final int ORDER_HAUL = 8;
    public static final int ORDER_JAR = 9;

    /** Server -> client: open the Dead Letter in this hand (0 main, 1 off) - the server has checked its voice is not still being made. */
    public record OpenLetter(int hand) implements CustomPacketPayload {
        public static final Type<OpenLetter> TYPE = new Type<>(WakingNet.id("open_letter"));
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenLetter> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, OpenLetter::hand, OpenLetter::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static void openLetter(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
        PacketDistributor.sendToPlayer(player, new OpenLetter(hand == net.minecraft.world.InteractionHand.OFF_HAND ? 1 : 0));
    }

    /** Client: put a pin down where I am, or take the one near this spot away. */
    public static void pin(String name, int x, int z, boolean remove) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new PinAt(name, x, z, remove));
    }

    private static void handleOrder(WakingNet.MageOrder var0, IPayloadContext var1) {
        if (var1.player() instanceof ServerPlayer var2) {
            if (var2.level().getEntity(var0.entityId()) instanceof MageEntity var5) {
                if (var5.kept() == 1) {
                    if (var5.owner() != null && var5.owner().equals(var2.getUUID())) {
                        if (!(var2.distanceToSqr(var5) > 576.0)) {
                            if (var0.what() >= 0 && var0.what() <= 9) {
                                var5.commanded(var2, var0.what());
                            }
                        }
                    }
                }
            }
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // "2" since round 3 (plan 3.10): a client from before it is refused at login with NeoForge's version message, not halfway in
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToServer(RequestVoice.TYPE, RequestVoice.CODEC, WakingNet::handleRequestVoice);
        registrar.playToClient(VoiceData.TYPE, VoiceData.CODEC, (p, ctx) -> WakingWorld.hooks.voiceData(p.id(), p.status(), p.index(), p.total(), p.data()));
        registrar.playToClient(OpenLetter.TYPE, OpenLetter.CODEC, (p, ctx) -> {
            ItemStack stack = ctx.player().getItemInHand(p.hand() == 1 ? net.minecraft.world.InteractionHand.OFF_HAND : net.minecraft.world.InteractionHand.MAIN_HAND);
            if (stack.getItem() instanceof me.lovkar.wakingworld.story.DeadLetterItem && me.lovkar.wakingworld.story.DeadLetterItem.isWritten(stack)) WakingWorld.hooks.openLetter(stack);
        });
        registrar.playToClient(OpenTrade.TYPE, OpenTrade.CODEC, WakingNet::handleOpen);
        registrar.playToServer(Buy.TYPE, Buy.CODEC, WakingNet::handleBuy);
        registrar.playToServer(Leave.TYPE, Leave.CODEC, WakingNet::handleLeave);
        registrar.playToServer(SetSpearAbility.TYPE, SetSpearAbility.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.titanspear.TitanSpears.setAbility(sp, p.index()); });
        registrar.playToServer(SetVolleyTargets.TYPE, SetVolleyTargets.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.titanspear.TitanSpears.setVolleyTargets(sp, p.mode()); });
        registrar.playToServer(SigilBegin.TYPE, SigilBegin.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.titanspear.sigil.SigilSessions.begin(sp, p.element()); });
        registrar.playToServer(SigilAssign.TYPE, SigilAssign.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.titanspear.sigil.SigilSessions.assign(sp, p.element(), p.ability(), p.bump()); });
        registrar.playToServer(SigilCancel.TYPE, SigilCancel.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.titanspear.sigil.SigilSessions.cancel(sp); });
        registrar.playToClient(SigilState.TYPE, SigilState.CODEC, (p, ctx) -> WakingWorld.hooks.sigilState(p));
        registrar.playToServer(SpearChargeReport.TYPE, SpearChargeReport.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) chargeReport(sp, p.held()); });
        registrar.playToServer(SpearUseIntent.TYPE, SpearUseIntent.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) useIntent(sp, p.ability(), p.combo()); });
        registrar.playToServer(SpearChargeCancel.TYPE, SpearChargeCancel.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) chargeCancel(sp); });
        registrar.playToServer(RelicBegin.TYPE, RelicBegin.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) relicBegin(sp, p.relic()); });
        registrar.playToClient(me.lovkar.wakingworld.titanspear.SpearFx.TYPE, me.lovkar.wakingworld.titanspear.SpearFx.CODEC,
                (p, ctx) -> WakingWorld.hooks.spearFx(p));
        registrar.playToClient(HandoverOpen.TYPE, HandoverOpen.CODEC,
                (p, ctx) -> WakingWorld.hooks.handoverOpen(p.target(), p.targetName(), p.suggested(), p.inkAvailable()));
        registrar.playToServer(HandoverOffer.TYPE, HandoverOffer.CODEC,
                (p, ctx) -> { if (ctx.player() instanceof ServerPlayer sp) handoverOffer(sp, p); });
        registrar.playToServer(MageOrder.TYPE, MageOrder.CODEC, WakingNet::handleOrder);
        registrar.playToClient(CineSetup.TYPE, CineSetup.CODEC, (p, ctx) -> WakingWorld.hooks.cineSetup(p.renderDistance()));
        registrar.playToClient(CineStart.TYPE, CineStart.CODEC, (p, ctx) -> WakingWorld.hooks.cineStart(p.keys(), p.fadeIn(), p.fadeOut(), p.bossBar()));
        registrar.playToClient(CineStop.TYPE, CineStop.CODEC, (p, ctx) -> WakingWorld.hooks.cineStop());
        registrar.playToServer(CineReady.TYPE, CineReady.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) me.lovkar.wakingworld.story.Cinematics.ready(player);
        });
        registrar.playToServer(CosmeticsChanged.TYPE, CosmeticsChanged.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) me.lovkar.wakingworld.supporter.SupporterCosmetics.onChanged(player);
        });
        registrar.playToClient(RefreshCosmetics.TYPE, RefreshCosmetics.CODEC, (p, ctx) -> me.lovkar.wakingworld.supporter.SupporterList.refreshAsync());
        registrar.playToClient(BloodMoonState.TYPE, BloodMoonState.CODEC, (p, ctx) -> WakingWorld.hooks.bloodMoon(p.on()));
        registrar.playToClient(LandCard.TYPE, LandCard.CODEC, (p, ctx) -> WakingWorld.hooks.landCard(p.name(), p.lore(), p.kind(), p.at()));
        registrar.playToClient(OmenState.TYPE, OmenState.CODEC, (p, ctx) -> WakingWorld.hooks.omen(p.tint(), p.ticks()));
        registrar.playToClient(AtlasData.TYPE, AtlasData.CODEC, (p, ctx) -> WakingWorld.hooks.atlas(p.lands()));
        registrar.playToServer(PinAt.TYPE, PinAt.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                me.lovkar.wakingworld.land.Lands lands = me.lovkar.wakingworld.land.Lands.get(sp.serverLevel());
                if (p.remove()) lands.unpin(sp, p.x(), p.z());
                else lands.pin(sp, p.name(), p.x(), p.z());
                me.lovkar.wakingworld.land.Lands.sendAtlas(sp);
            }
        });
        registrar.playToServer(RequestAtlas.TYPE, RequestAtlas.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) me.lovkar.wakingworld.land.Lands.sendAtlas(sp);
        });
    }

    // ---- round 3's client -> server payloads (plan 3.10): the handlers store or only log until their chunks fill them ---------------

    /** Server: a holder's charge report, kept only while he is using a Titan spear (clamped to the use's length) for its release to take. */
    public static void chargeReport(ServerPlayer player, int held) {
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof me.lovkar.wakingworld.item.TitanSpearItem)) return;
        int h = Math.max(0, Math.min(me.lovkar.wakingworld.item.TitanSpearItem.USE_DURATION, held));
        me.lovkar.wakingworld.titanspear.SpearChargeReports.put(player.getUUID(), h, me.lovkar.wakingworld.titanspear.TitanSpears.now(player.server));
    }

    /** Server: a use intent, kept for the combo chunk (R3c) when its ability is 0-4; anything else is dropped. */
    public static void useIntent(ServerPlayer player, int ability, boolean combo) {
        if (ability < 0 || ability >= me.lovkar.wakingworld.titanspear.Ability.COUNT) return;
        me.lovkar.wakingworld.titanspear.TitanSpears.putIntent(player.getUUID(), ability, combo, me.lovkar.wakingworld.titanspear.TitanSpears.now(player.server));
    }

    /**
     * Server: a cancelled charge (plan 3 section 3.4). A player using a Titan spear stops using it, so a release packet that follows finds
     * no use and does nothing: no throw, no cooldown, no lock. His report goes with it, whether he was using a spear or not.
     */
    public static void chargeCancel(ServerPlayer player) {
        me.lovkar.wakingworld.titanspear.SpearChargeReports.forget(player.getUUID());
        me.lovkar.wakingworld.titanspear.TitanSpears.takeUse(player.getUUID());          // the combo claim of the use that was cancelled
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof me.lovkar.wakingworld.item.TitanSpearItem) player.stopUsingItem();
    }

    /** Server: a relic binding asked for at the Sigil Altar (round 3 plan 3.7): 0 the Void Sigil, 1 the Heart of the End; anything else is dropped. */
    public static void relicBegin(ServerPlayer player, int relic) {
        if (relic < 0 || relic > 1) return;
        me.lovkar.wakingworld.titanspear.sigil.SigilSessions.beginRelic(player, relic);
    }

    /** Client: how many ticks I held the Titan spear I am about to release (plan 3 section 3.1). */
    public static void sendChargeReport(int held) {
        PacketDistributor.sendToServer(new SpearChargeReport(held));
    }

    /** Client: the use I am starting fires ability {@code ability} (0-4); {@code combo} is my combo claim (plan 3 section 3.3). */
    public static void sendUseIntent(int ability, boolean combo) {
        PacketDistributor.sendToServer(new SpearUseIntent((byte) ability, combo));
    }

    /** Client: I cancelled the charge in my hand (plan 3 section 3.4). */
    public static void sendChargeCancel() {
        PacketDistributor.sendToServer(new SpearChargeCancel());
    }

    /** Client: bind relic {@code relic} (0 the Void Sigil, 1 the Heart of the End) at the altar I kneel at (plan 3 section 3.7). */
    public static void sendRelicBegin(int relic) {
        PacketDistributor.sendToServer(new RelicBegin((byte) relic));
    }

    /** Client: offer the spear in my hand to {@code target} for {@code price} Ink; the server checks everything. */
    public static void sendHandoverOffer(java.util.UUID target, long price) {
        PacketDistributor.sendToServer(new HandoverOffer(target, price));
    }

    /** Client: ask the altar to bind the sigil of element {@code element} (0-5); the server checks everything (sigil plan 5.6). */
    public static void sendSigilBegin(int element) {
        PacketDistributor.sendToServer(new SigilBegin(element));
    }

    /** Client: put element {@code element} on ability {@code ability} (-1: off); {@code bump} (-1: none) is the element a full ability gives up. */
    public static void sendSigilAssign(int element, int ability, int bump) {
        PacketDistributor.sendToServer(new SigilAssign(element, ability, bump));
    }

    /** Client: the Sigil Altar's screen was closed (outside a rite). */
    public static void sendSigilCancel() {
        PacketDistributor.sendToServer(new SigilCancel());
    }

    /** What a {@link HandoverOffer} from a client comes to: the same {@code SpearRite.offer} {@code /spear offer} calls, which checks everything and the price. */
    public static me.lovkar.wakingworld.titanspear.SpearRite.Outcome handoverOffer(ServerPlayer sender, HandoverOffer offer) {
        return me.lovkar.wakingworld.titanspear.SpearRite.offer(sender, offer.target(), offer.price());
    }

    /** Server: opens the hand-over screen on the giver's client. */
    public static void sendHandoverOpen(ServerPlayer player, HandoverOpen open) {
        PacketDistributor.sendToPlayer(player, open);
    }

    /** Client: ask the server to select ability {@code index} on the spear in my main hand. */
    public static void setSpearAbility(int index) {
        PacketDistributor.sendToServer(new SetSpearAbility(index));
    }

    /** Client: ask the server to set whom the Shard Volley of the spear in my main hand aims at ({@code VolleyTargets} id). */
    public static void setVolleyTargets(int mode) {
        PacketDistributor.sendToServer(new SetVolleyTargets(mode));
    }

    /** Test seam: when not null, every spear effect sent (tagged, as it goes out) is added here; the probes read it. Null in a real game. */
    public static java.util.List<me.lovkar.wakingworld.titanspear.SpearFx> sentForTest;
    /** Test seam: when not null, every {@link SigilState} sent to a player is added here (with who it went to). */
    public static java.util.List<SigilStateSent> stateSentForTest;

    /** A {@link SigilState} and the player it went to, for the probes. */
    public record SigilStateSent(java.util.UUID to, SigilState state) {
    }

    /** How far a spear effect is seen: every player within this many blocks of its place (or of either end of a span). */
    public static final double SPEAR_FX_RANGE = 96.0;

    /**
     * Server: tells every player within 96 blocks of {@code fx.a()} to play a spear effect (plan 2 section 2.4). {@code mask} is the
     * elements of the cast (0 for none): it goes into the top bits of the seed ({@link me.lovkar.wakingworld.titanspear.SpearFx#tag}), so
     * every send says what element it is, and there is no send without one. Not overcharged.
     */
    public static void sendSpearFx(net.minecraft.server.level.ServerLevel level, me.lovkar.wakingworld.titanspear.SpearFx fx, int mask) {
        me.lovkar.wakingworld.titanspear.SpearFx tagged = fx.withSeed(me.lovkar.wakingworld.titanspear.SpearFx.tag(fx.seed(), mask, false));
        near(level, tagged);
    }

    /** Server: {@link #sendSpearFx(net.minecraft.server.level.ServerLevel, me.lovkar.wakingworld.titanspear.SpearFx, int)}, with the overcharge bit when {@code over} (round 3 plan 3.7). */
    public static void sendSpearFx(net.minecraft.server.level.ServerLevel level, me.lovkar.wakingworld.titanspear.SpearFx fx, int mask, boolean over) {
        me.lovkar.wakingworld.titanspear.SpearFx tagged = fx.withSeed(me.lovkar.wakingworld.titanspear.SpearFx.tag(fx.seed(), mask, over));
        near(level, tagged);
    }

    /** Server: one spear effect for one player only (the holder's own ABORT, plan 2 section 2.4), tagged like {@link #sendSpearFx}. */
    public static void sendSpearFxTo(net.minecraft.server.level.ServerPlayer player, me.lovkar.wakingworld.titanspear.SpearFx fx, int mask) {
        me.lovkar.wakingworld.titanspear.SpearFx tagged = fx.withSeed(me.lovkar.wakingworld.titanspear.SpearFx.tag(fx.seed(), mask, false));
        one(player, tagged);
    }

    /** Server: one spear effect for one player only, with the overcharge bit when {@code over}. */
    public static void sendSpearFxTo(net.minecraft.server.level.ServerPlayer player, me.lovkar.wakingworld.titanspear.SpearFx fx, int mask, boolean over) {
        me.lovkar.wakingworld.titanspear.SpearFx tagged = fx.withSeed(me.lovkar.wakingworld.titanspear.SpearFx.tag(fx.seed(), mask, over));
        one(player, tagged);
    }

    /**
     * Server (round 3 plan 3.1): a spear effect that spans from {@code a} to {@code b} (a long dash, a chain, a volley's reach), for every
     * player in the level within 96 blocks of either end, so a 64-block chain is seen from its target's end too. Tagged like the others.
     */
    public static void sendSpearFxSpan(net.minecraft.server.level.ServerLevel level, me.lovkar.wakingworld.titanspear.SpearFx fx,
                                       net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, int mask, boolean over) {
        me.lovkar.wakingworld.titanspear.SpearFx tagged = fx.withSeed(me.lovkar.wakingworld.titanspear.SpearFx.tag(fx.seed(), mask, over));
        span(level, tagged, a, b);
    }

    // the three ways out, each fed an already tagged effect; their names do not start with sendSpearFx, so every public send tags itself

    private static void near(net.minecraft.server.level.ServerLevel level, me.lovkar.wakingworld.titanspear.SpearFx tagged) {
        if (sentForTest != null) sentForTest.add(tagged);
        PacketDistributor.sendToPlayersNear(level, null, tagged.a().x, tagged.a().y, tagged.a().z, SPEAR_FX_RANGE, tagged);
    }

    private static void one(net.minecraft.server.level.ServerPlayer player, me.lovkar.wakingworld.titanspear.SpearFx tagged) {
        if (sentForTest != null) sentForTest.add(tagged);
        PacketDistributor.sendToPlayer(player, tagged);
    }

    private static void span(net.minecraft.server.level.ServerLevel level, me.lovkar.wakingworld.titanspear.SpearFx tagged,
                             net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b) {
        if (sentForTest != null) sentForTest.add(tagged);
        for (ServerPlayer p : level.players()) {
            if (me.lovkar.wakingworld.titanspear.SpearFx.spanReaches(p.position(), a, b, SPEAR_FX_RANGE)) PacketDistributor.sendToPlayer(p, tagged);
        }
    }

    /** Server: the sigil screen's state for the holder alone (sigil plan 5.6). */
    public static void sendSigilState(net.minecraft.server.level.ServerPlayer player, SigilState state) {
        if (stateSentForTest != null) stateSentForTest.add(new SigilStateSent(player.getUUID(), state));
        PacketDistributor.sendToPlayer(player, state);
    }

    /** Client: my cosmetics changed on the service. */
    public static void cosmeticsChanged() {
        PacketDistributor.sendToServer(new CosmeticsChanged());
    }

    /** Server: the moon turns (everyone), or tells one client what it already is. */
    /** Put a land's card up on one player's screen, and a waypoint at its middle on their map. */
    public static void landCard(ServerPlayer player, String name, String lore, String kind, BlockPos at) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new LandCard(name, lore, kind, at));
    }

    /** The lands one player has walked, for their Almanac. */
    public static void atlas(ServerPlayer player, String lands) {
        PacketDistributor.sendToPlayer(player, new AtlasData(lands));
    }

    /** Ask the server for them (client side). */
    public static void requestAtlas() {
        PacketDistributor.sendToServer(new RequestAtlas());
    }

    /** Put the warning light on for one player. */
    public static void omen(ServerPlayer player, int tint, int ticks) {
        PacketDistributor.sendToPlayer(player, new OmenState(tint, ticks));
    }

    public static void bloodMoon(boolean on) {
        PacketDistributor.sendToAllPlayers(new BloodMoonState(on));
    }

    public static void bloodMoon(ServerPlayer player, boolean on) {
        PacketDistributor.sendToPlayer(player, new BloodMoonState(on));
    }

    /** Server: everyone fetch the supporter list again. */
    public static void refreshCosmetics() {
        PacketDistributor.sendToAllPlayers(new RefreshCosmetics());
    }

    public static void cineSetup(ServerPlayer player, int renderDistance) {
        PacketDistributor.sendToPlayer(player, new CineSetup(renderDistance));
    }

    public static void cineStart(ServerPlayer player, java.util.List<me.lovkar.wakingworld.story.Cinematics.Key> keys,
                                 int fadeIn, int fadeOut, boolean bossBar) {
        PacketDistributor.sendToPlayer(player, new CineStart(keys, fadeIn, fadeOut, bossBar));
    }

    public static void cineStop(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new CineStop());
    }

    /** Client: tells the server the stage is drawn. */
    public static void cineReady() {
        PacketDistributor.sendToServer(new CineReady());
    }

    /** Client: asks for a letter's voice. */
    public static void requestVoice(java.util.UUID id) {
        PacketDistributor.sendToServer(new RequestVoice(id));
    }

    /** Server: answers with the voice in pieces, or with its status. */
    private static void handleRequestVoice(RequestVoice payload, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer player)) return;
        java.util.UUID id = payload.id();
        int status = me.lovkar.wakingworld.story.LetterVoices.status(id, player.server);
        byte[] packed = status == me.lovkar.wakingworld.story.LetterVoices.READY ? me.lovkar.wakingworld.story.LetterVoices.packed(id) : null;
        if (packed == null) {
            PacketDistributor.sendToPlayer(player, new VoiceData(id, status == me.lovkar.wakingworld.story.LetterVoices.READY ? me.lovkar.wakingworld.story.LetterVoices.NONE : status, 0, 0, new byte[0]));
            return;
        }
        int total = (packed.length + VOICE_CHUNK - 1) / VOICE_CHUNK;
        for (int i = 0; i < total; i++) {
            int from = i * VOICE_CHUNK, to = Math.min(packed.length, from + VOICE_CHUNK);
            PacketDistributor.sendToPlayer(player, new VoiceData(id, me.lovkar.wakingworld.story.LetterVoices.READY, i, total, java.util.Arrays.copyOfRange(packed, from, to)));
        }
    }

    /** Server: begins the trade - the trader turns to the player and the client gets the offers. */
    public static void openTrade(ServerPlayer player, TownsfolkEntity trader) {
        trader.setTradingPlayer(player);
        PacketDistributor.sendToPlayer(player, new OpenTrade(trader.getId(), trader.getOffers()));
    }

    private static void handleOpen(OpenTrade payload, IPayloadContext ctx) {
        Entity e = ctx.player().level().getEntity(payload.entityId());
        if (e instanceof TownsfolkEntity trader) WakingWorld.hooks.openTrade(trader, payload.offers());
    }

    private static TownsfolkEntity traderFor(IPayloadContext ctx, int entityId) {
        if (!(ctx.player() instanceof ServerPlayer player)) return null;
        Entity e = player.serverLevel().getEntity(entityId);
        if (!(e instanceof TownsfolkEntity trader) || !trader.isAlive() || trader.distanceToSqr(player) > 100) return null;
        return trader;
    }

    private static void handleBuy(Buy payload, IPayloadContext ctx) {
        ServerPlayer player = (ServerPlayer) ctx.player();
        TownsfolkEntity trader = traderFor(ctx, payload.entityId());
        if (trader == null) return;
        MerchantOffers offers = trader.getOffers();
        if (payload.index() < 0 || payload.index() >= offers.size()) return;
        MerchantOffer offer = offers.get(payload.index());
        if (offer.isOutOfStock()) return;
        ItemStack costA = offer.getCostA();
        Optional<ItemCost> costB = offer.getItemCostB();
        if (!has(player, costA) || (costB.isPresent() && !has(player, costB.get().itemStack()))) return;
        take(player, costA);
        costB.ifPresent(c -> take(player, c.itemStack()));
        ItemStack result = offer.assemble();
        if (!player.getInventory().add(result)) player.drop(result, false);
        offer.increaseUses();
        trader.notifyTrade(offer);
        player.awardStat(Stats.TRADED_WITH_VILLAGER);
        // the screen keeps its own copy of the offers: send the fresh ones so the stock and prices follow
        PacketDistributor.sendToPlayer(player, new OpenTrade(trader.getId(), trader.getOffers()));
    }

    private static void handleLeave(Leave payload, IPayloadContext ctx) {
        TownsfolkEntity trader = traderFor(ctx, payload.entityId());
        if (trader != null && trader.getTradingPlayer() == ctx.player()) trader.setTradingPlayer(null);
    }

    /** Whether the inventory holds at least the stack's count of the same item (components included). */
    public static boolean has(net.minecraft.world.entity.player.Player player, ItemStack want) {
        if (want.isEmpty()) return true;
        return count(player, want) >= want.getCount();
    }

    public static int count(net.minecraft.world.entity.player.Player player, ItemStack want) {
        int n = 0;
        for (ItemStack s : player.getInventory().items) if (ItemStack.isSameItemSameComponents(s, want)) n += s.getCount();
        for (ItemStack s : player.getInventory().offhand) if (ItemStack.isSameItemSameComponents(s, want)) n += s.getCount();
        return n;
    }

    private static void take(ServerPlayer player, ItemStack want) {
        int left = want.getCount();
        for (java.util.List<ItemStack> list : java.util.List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack s : list) {
                if (left <= 0) return;
                if (ItemStack.isSameItemSameComponents(s, want)) {
                    int n = Math.min(left, s.getCount());
                    s.shrink(n);
                    left -= n;
                }
            }
        }
    }

    public static record MageOrder(int entityId, int what) implements CustomPacketPayload {
        public static final Type<WakingNet.MageOrder> TYPE = new Type(WakingNet.id("mage_order"));
        public static final StreamCodec<RegistryFriendlyByteBuf, WakingNet.MageOrder> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WakingNet.MageOrder::entityId, ByteBufCodecs.VAR_INT, WakingNet.MageOrder::what, WakingNet.MageOrder::new
        );

        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
