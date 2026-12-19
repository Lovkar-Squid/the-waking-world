package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.advancement.WakingTriggers;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.VoidGuard;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.sigil.Element;
import me.lovkar.wakingworld.titanspear.sigil.SigilRite;
import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Titan's Void Spear, server side: who earned it (the damage map), the once-only decision when a Titan
 * dies, the delivery, the chat lines, and every move of a copy's stack (plan 2.3-2.8).
 *
 * <p>Every move of a copy goes through here so that a copy can never be duplicated: the hand-off for a throw
 * ({@link #takeForThrow}), the way back ({@link #giveBack}, {@link #dropProtected}), and the void fallback
 * ({@link #safeGround}). On every state change the copy's token is rotated in the ledger, the stack that moves
 * takes the new one, and the ledger is saved at once ({@link #saveNow}); any other stack of the same copy is
 * stale from then on.</p>
 */
public final class TitanSpears {
    private TitanSpears() {
    }

    /** From the decision to the delivery: {@code DEATH_FINAL - 1 + 20} ticks, when the pillar of light rises. */
    public static final int DELIVER_DELAY = 489;
    /** A delivery this long after {@code deliverAfter} is a late one: the winner was away, and is told so. */
    public static final int LATE_AFTER = 40;
    /** The delivery pass runs this often (and on every login and respawn). */
    public static final int DELIVERY_INTERVAL = 20;

    /**
     * Test seam: FakePlayers (machines of other mods) never earn a spear - one could top the map and its copy would
     * wait for ever as PENDING while counting toward the cap. The probes set this to use FakePlayers as fighters.
     */
    public static boolean countFakePlayersForTest = false;

    /**
     * Test seam (UUID -> player): the server's player list never finds a FakePlayer, so a probe registers its FakePlayers here
     * and every lookup that goes through {@link #playerOf} finds them first. Empty in a real game.
     */
    public static final Map<UUID, ServerPlayer> playersForTest = new java.util.HashMap<>();

    /** Test seam: the keys of the last chat lines this class sent (one per line, whoever saw it). Bounded. */
    public static final Deque<String> CHAT_LOG = new ArrayDeque<>();
    private static final int CHAT_LOG_MAX = 64;

    /** Test seam: claim ceremonies started (one per delivery that had none running for that player). */
    public static int ceremonies;
    /** Test seam: claim ceremonies that finished and sent the {@code claim} sound. */
    public static int ceremonySounds;
    /** Test seam: the volume the last claim sound was sent at. */
    public static float ceremonyVolume;

    /** Test seam: how often {@code titan_spear_won} was fired, and for which copy number last. */
    public static int wonFired;
    public static int wonLast;

    /** Test seam: awakenings that landed (a copy rose at least one level at its holder). */
    public static int awakenings;

    /** A Q drop lies this many ticks before its holder can take it back by walking over it (a right-click takes it at once). */
    public static final int TOSS_DELAY = 40;

    /** The claim ceremony (plan 3.5): a column of void falls for this many ticks, then the ring and the sound. */
    public static final int CEREMONY_TICKS = 20;
    /** The awakening (plan 2 section 7.1): a shorter column in the accent of the highest new ability. */
    public static final int AWAKEN_TICKS = 10;
    /** The awakening sound's volume: the claim sound stands in for it until the awakening has its own. */
    public static final float AWAKEN_VOLUME = 2.0f;
    /** The column starts this many blocks above the winner. */
    public static final double CEREMONY_HEIGHT = 12.0;
    /** The claim sound's volume (plan 4): 3.0 carries it about 48 blocks (16 x volume), so the claim is heard as an event. */
    public static final float CLAIM_VOLUME = 3.0f;
    private static final int CEREMONY_VIOLET = 0xB266FF;
    private static final List<Ceremony> CEREMONY_RUNNING = new ArrayList<>();

    /** Which ceremony runs: the claim of a new copy, or an awakening. */
    private enum CeremonyKind {
        CLAIM, AWAKEN
    }

    /** One running ceremony: for whom, which, how long its column falls, its colour, and how many ticks it has run. */
    private static final class Ceremony {
        private final ServerPlayer player;
        private final CeremonyKind kind;
        private final int ticks;
        private final int colour;
        private int age;

        private Ceremony(ServerPlayer player, CeremonyKind kind, int ticks, int colour) {
            this.player = player;
            this.kind = kind;
            this.ticks = ticks;
            this.colour = colour;
        }
    }

    // ---- the damage map ---------------------------------------------------------------------------------

    /** One player's part in a fight with a colossus (plan 2.4): their name, the damage they did, their first hit. */
    public static final class Dealt {
        private String name;
        private double damage;
        private final long firstHit;

        public Dealt(String name, double damage, long firstHit) {
            this.name = name == null ? "" : name;
            this.damage = damage;
            this.firstHit = firstHit;
        }

        public String name() {
            return name;
        }

        public double damage() {
            return damage;
        }

        /** The game time of their first hit that counted (the tie-break). */
        public long firstHit() {
            return firstHit;
        }

        void add(double amount, String latestName) {
            this.damage += amount;
            if (latestName != null && !latestName.isEmpty()) this.name = latestName;
        }
    }

    /**
     * Credits damage to the player behind a hit, in a colossus' damage map. Arrows, a thrown spear, a rift's burst
     * and the hammer's slam all count: whoever {@code source.getEntity()} is. Not counted: FakePlayers (unless the
     * test seam says so), and under the limited scope creative and spectator players, so an operator trying the
     * Titan out on a live server does not take I/5. Damage by tamed pets is not credited to their owner - a known
     * small gap, and moot while a colossus is immune to every mob.
     */
    public static void credit(Map<UUID, Dealt> map, ServerLevel level, DamageSource source, float amount) {
        if (!(amount > 0F) || !(source.getEntity() instanceof ServerPlayer player)) return;
        if (player instanceof FakePlayer && !countFakePlayersForTest) return;
        if ((player.isCreative() || player.isSpectator()) && limited(level.getServer())) return;
        String name = player.getGameProfile().getName();
        Dealt d = map.get(player.getUUID());
        if (d == null) map.put(player.getUUID(), new Dealt(name, amount, level.getGameTime()));
        else d.add(amount, name);
    }

    /** The damage map as the list {@code SpearDamage} in the colossus' NBT: Id, Name, Damage, First. */
    public static ListTag saveDamage(Map<UUID, Dealt> map) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Dealt> e : map.entrySet()) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Id", e.getKey());
            t.putString("Name", e.getValue().name);
            t.putDouble("Damage", e.getValue().damage);
            t.putLong("First", e.getValue().firstHit);
            list.add(t);
        }
        return list;
    }

    /** Reads {@link #saveDamage}'s list back into {@code map}, in its order. */
    public static void loadDamage(ListTag list, Map<UUID, Dealt> map) {
        map.clear();
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            if (!t.hasUUID("Id")) continue;
            map.put(t.getUUID("Id"), new Dealt(t.getString("Name"), t.getDouble("Damage"), t.getLong("First")));
        }
    }

    /** The online player with this id: a test seam entry first ({@link #playersForTest}), else the server's player list. */
    public static ServerPlayer playerOf(MinecraftServer server, UUID id) {
        if (id == null) return null;
        ServerPlayer seam = playersForTest.get(id);
        return seam != null ? seam : server.getPlayerList().getPlayer(id);
    }

    /** The game time the cooldowns and locks are written in: the overworld's, which every dimension shares. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    // ---- scope -----------------------------------------------------------------------------------------

    /** The limited scope (at most {@code spearMaxCopies}, one per player) or the unlimited one (plan 2.7). */
    public static boolean limited(MinecraftServer server) {
        return SpearRules.limited(server.isDedicatedServer(), WakingConfig.spearLimitOn());
    }

    // ---- the decision ----------------------------------------------------------------------------------

    /** What one award did: the rules' result, and the copy it created or awakened (null when none). */
    public record Award(SpearRules.Result result, TitanSpearLedger.Copy copy) {
    }

    /**
     * A Titan has died (its {@code tickDeath} at {@code t == 1}): decides who gets a spear, once per Titan. The
     * Titan's UUID goes into the ledger in the same save as the copy it gives, so neither a chunk unload nor a
     * crash can lose the copy or decide twice.
     */
    public static void decide(ServerLevel level, ColossusEntity titan) {
        if (!titan.isTitan() || !WakingConfig.spear()) return;
        MinecraftServer server = level.getServer();
        try {
            TitanSpearLedger ledger = TitanSpearLedger.get(server);
            if (!ledger.markDecided(titan.getUUID())) return;
            award(level, ledger, titan.spearDamage(), limited(server));
        } catch (RuntimeException e) {
            WakingWorld.LOGGER.error("the Titan's spear could not be decided", e);
        }
    }

    /** Awards one Titan's spear from a damage map, on the world's ledger. */
    public static Award award(ServerLevel level, Map<UUID, Dealt> map, boolean limited) {
        return award(level, TitanSpearLedger.get(level.getServer()), map, limited);
    }

    /**
     * Awards one Titan's spear from a damage map, on the given ledger: picks the winner by the rules (plan 2.4, 7.1),
     * records a new copy as PENDING with {@code deliverAfter} = now + {@link #DELIVER_DELAY}, or queues one Awakening level
     * on the winner's copy to land at the same time (never a claim: the count does not move), saves, and says so in chat.
     * The copies a player holds are those of this scope's counter (limited ones on a limited server, free ones else).
     */
    public static Award award(ServerLevel level, TitanSpearLedger ledger, Map<UUID, Dealt> map, boolean limited) {
        MinecraftServer server = level.getServer();
        List<SpearRules.Entry> entries = new ArrayList<>(map.size());
        for (Map.Entry<UUID, Dealt> e : map.entrySet()) {
            Dealt d = e.getValue();
            entries.add(new SpearRules.Entry(e.getKey(), d.name, d.damage, d.firstHit));
        }
        int cap = WakingConfig.spearMaxCopies();
        Function<UUID, List<SpearRules.Held>> held = id -> {
            List<SpearRules.Held> out = new ArrayList<>();
            for (TitanSpearLedger.Copy c : ledger.heldBy(id, limited)) out.add(new SpearRules.Held(c.n(), c.effectiveLevel()));
            return out;
        };
        SpearRules.Result r = SpearRules.pick(entries, held, limited, ledger.count(), cap,
                WakingConfig.spearPassDown(), WakingConfig.spearMinShare());
        ServerLevel home = server.overworld();
        long now = home.getGameTime();
        TitanSpearLedger.Copy copy = null;
        if (r.reason().upgrade()) {
            copy = ledger.copy(limited, r.upgradeN());
            if (copy != null && !ledger.queueLevel(copy, now + DELIVER_DELAY)) copy = null;
        } else if (r.hasWinner()) {
            copy = ledger.claim(limited, r.winner().id(), r.winner().name(), cap, now, home.getDayTime() / 24000L, now + DELIVER_DELAY);
        }
        saveNow(server);
        announce(server, r, copy, ledger, cap);
        if (copy != null && r.reason().upgrade()) {
            WakingWorld.LOGGER.info("titan spear {} ({}) of {} awakens to {} at game time {}: {}", copy.label(), limited ? "limited" : "free",
                    copy.holderName(), SpearRules.roman(copy.effectiveLevel()), copy.levelAfter(), r.reason());
        } else if (copy != null) {
            WakingWorld.LOGGER.info("titan spear {} ({}) claimed by {}: {}", copy.label(), limited ? "limited" : "free",
                    copy.ownerName(), r.reason());
        }
        return new Award(r, copy);
    }

    private static void announce(MinecraftServer server, SpearRules.Result r, TitanSpearLedger.Copy copy, TitanSpearLedger ledger, int cap) {
        switch (r.reason()) {
            case TOP_UPGRADE -> {
                // no line now: the awakening itself is announced when it lands
            }
            case PASSED_UPGRADE -> tell(server, List.of(r.top().id()), "chat.wakingworld.titan_spear.passed",
                    Component.translatable("chat.wakingworld.titan_spear.passed", r.winner().name())
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
            case TOP, PASSED -> {
                if (copy.limited()) {
                    broadcast(server, "chat.wakingworld.titan_spear.claimed",
                            Component.translatable("chat.wakingworld.titan_spear.claimed", copy.ownerName(), SpearRules.roman(copy.n()), cap)
                                    .withStyle(ChatFormatting.LIGHT_PURPLE));
                } else {
                    broadcast(server, "chat.wakingworld.titan_spear.claimed_free",
                            Component.translatable("chat.wakingworld.titan_spear.claimed_free", copy.ownerName(), SpearRules.roman(copy.n()))
                                    .withStyle(ChatFormatting.LIGHT_PURPLE));
                }
                if (r.reason() == SpearRules.Reason.PASSED) {
                    tell(server, List.of(r.top().id()), "chat.wakingworld.titan_spear.passed",
                            Component.translatable("chat.wakingworld.titan_spear.passed", copy.ownerName())
                                    .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
                }
                if (copy.limited() && ledger.count() >= cap) {
                    broadcast(server, "chat.wakingworld.titan_spear.last",
                            Component.translatable("chat.wakingworld.titan_spear.last", cap).withStyle(ChatFormatting.DARK_PURPLE));
                }
            }
            case ALL_CLAIMED -> tell(server, ids(r), "chat.wakingworld.titan_spear.all_claimed",
                    Component.translatable("chat.wakingworld.titan_spear.all_claimed", cap).withStyle(ChatFormatting.GRAY));
            case NOBODY -> {
                // nobody did any damage at all (a /kill, mobs): no line
                if (!r.ranking().isEmpty()) {
                    tell(server, ids(r), "chat.wakingworld.titan_spear.nobody",
                            Component.translatable("chat.wakingworld.titan_spear.nobody").withStyle(ChatFormatting.GRAY));
                }
            }
        }
    }

    private static List<UUID> ids(SpearRules.Result r) {
        List<UUID> out = new ArrayList<>();
        for (SpearRules.Entry e : r.ranking()) out.add(e.id());
        return out;
    }

    private static void broadcast(MinecraftServer server, String key, Component line) {
        note(key);
        server.getPlayerList().broadcastSystemMessage(line, false);
    }

    /** A line to each of these players who is online. */
    private static void tell(MinecraftServer server, List<UUID> who, String key, Component line) {
        note(key);
        for (UUID id : who) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) p.sendSystemMessage(line);
        }
    }

    /** Remembers a chat line's key for the probes ({@link #CHAT_LOG}). */
    static void note(String key) {
        CHAT_LOG.addLast(key);
        while (CHAT_LOG.size() > CHAT_LOG_MAX) CHAT_LOG.removeFirst();
    }

    // ---- delivery --------------------------------------------------------------------------------------

    /** Every {@link #DELIVERY_INTERVAL} ticks: pending copies whose time has come go to their online winners. */
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        tickCeremonies();
        if (server.getTickCount() % DELIVERY_INTERVAL != 0) return;
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        if (!ledger.hasWork()) return;
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) deliver(server, p);
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) deliver(p.server, p);
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) deliver(p.server, p);
    }

    /**
     * Gives a player every PENDING copy bound to them that is due, and lands their due awakenings. Only to a living,
     * connected player who is not a spectator, in any dimension: a holder on the respawn screen waits (items given to a
     * dead player are not carried over when they respawn). The copy becomes DELIVERED with a new token, and the ledger is
     * saved in the same tick, so a crash can never deliver it twice.
     * <ul>
     *   <li>A claim (PENDING CLAIM): the round-1 delivery with its ceremony, {@code found_you} when late, and
     *       {@code titan_spear_won} for the winner.</li>
     *   <li>A return (PENDING RETURN: a death, wrong hands, a forgotten spear, a reissue): rebuilt from the copy's
     *       snapshot, no ceremony and no advancement; the action bar says {@code returned}.</li>
     * </ul>
     * Hands full, the spear lies at their feet. Returns how many copies were given (awakenings do not count).
     */
    public static int deliver(MinecraftServer server, ServerPlayer player) {
        if (!player.isAlive() || player.hasDisconnected() || player.isSpectator()) return 0;
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        long now = server.overworld().getGameTime();
        int given = 0;
        for (TitanSpearLedger.Copy c : ledger.copies()) {
            if (!player.getUUID().equals(c.holder())) continue;
            if (c.state() == TitanSpearLedger.State.PENDING && now >= c.deliverAfter()) {
                boolean claim = c.pendingKind() == TitanSpearLedger.PendingKind.CLAIM;
                boolean late = claim && now - c.deliverAfter() > LATE_AFTER;
                c.setState(TitanSpearLedger.State.DELIVERED);
                ledger.rotate(c.limited(), c.n());
                ledger.markSeen(c, player.getUUID(), player.getGameProfile().getName(), now);
                ItemStack stack = makeStack(server, c);
                ledger.setSnapshot(c, snapshotOf(stack, server.registryAccess()));
                saveNow(server);
                if (!place(player, stack, -1)) {
                    player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.full"), true);
                    dropProtected(player.serverLevel(), player.position(), stack, player.getUUID());
                }
                if (claim) {
                    if (late) {
                        note("chat.wakingworld.titan_spear.found_you");
                        player.sendSystemMessage(Component.translatable("chat.wakingworld.titan_spear.found_you", c.label())
                                .withStyle(ChatFormatting.LIGHT_PURPLE));
                    }
                    WakingWorld.LOGGER.info("titan spear {} delivered to {}", c.label(), player.getGameProfile().getName());
                    // the advancement is for the winner: a copy an operator reissued to somebody else is not "won"
                    if (player.getUUID().equals(c.owner())) {
                        WakingTriggers.TITAN_SPEAR_WON.get().trigger(player, c.n());
                        wonFired++;
                        wonLast = c.n();
                    }
                    startCeremony(player, CeremonyKind.CLAIM, CEREMONY_TICKS, CEREMONY_VIOLET);
                } else {
                    note("chat.wakingworld.titan_spear.returned");
                    player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.returned", c.label())
                            .withStyle(ChatFormatting.LIGHT_PURPLE), true);
                    arrive(player, null);
                    WakingWorld.LOGGER.info("titan spear {} returned to {}", c.label(), player.getGameProfile().getName());
                }
                given++;
            }
            if (c.pendingLevels() > 0 && now >= c.levelAfter()) awaken(server, ledger, c, player);
        }
        return given;
    }

    /**
     * An awakening lands at its holder (plan 2 section 7.1): the copy rises, its new abilities unlock, the ledger is saved,
     * and a short column in the accent of the highest new ability falls on the holder, with a title for him and a line for
     * the server. No claim ceremony and no advancement.
     */
    private static void awaken(MinecraftServer server, TitanSpearLedger ledger, TitanSpearLedger.Copy c, ServerPlayer player) {
        int from = c.level();
        int gained = ledger.applyPending(c);
        saveNow(server);
        if (gained <= 0) return;
        int to = c.level();
        Ability top = null;
        List<Component> names = new ArrayList<>();
        for (Ability a : Ability.values()) {
            if (a.awakening() <= from || a.awakening() > to) continue;
            names.add(Component.translatable(a.nameKey()));
            if (top == null || a.awakening() >= top.awakening()) top = a;
        }
        int accent = top != null ? top.accent() : CEREMONY_VIOLET;
        Component abilities = names.isEmpty() ? Component.literal("-") : joined(names);
        startCeremony(player, CeremonyKind.AWAKEN, AWAKEN_TICKS, accent);
        ServerLevel level = player.serverLevel();
        WakingNet.sendSpearFx(level, SpearFx.of(SpearFx.AWAKEN, player.getId(), player.position(), new Vec3(to, accent, gained), level.random.nextLong()), 0);
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 60, 20));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("title.wakingworld.titan_spear.awaken", SpearRules.roman(to))
                .withStyle(ChatFormatting.LIGHT_PURPLE)));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("title.wakingworld.titan_spear.awaken.subtitle", abilities)
                .withStyle(ChatFormatting.GRAY)));
        String holder = c.holderName().isEmpty() ? player.getGameProfile().getName() : c.holderName();
        broadcast(server, "chat.wakingworld.titan_spear.awakened",
                Component.translatable("chat.wakingworld.titan_spear.awakened", holder, c.label(), SpearRules.roman(to), abilities)
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
        awakenings++;
        WakingWorld.LOGGER.info("titan spear {} awakened to {} at {}", c.label(), SpearRules.roman(to), player.getGameProfile().getName());
    }

    /** "a, b, c" of several components. */
    private static Component joined(List<Component> parts) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) out.append(", ");
            out.append(parts.get(i));
        }
        return out;
    }

    /**
     * A spear arrives at its holder out of nowhere (a return, a recall from far away, wrong hands): the catch sound, the
     * {@code ARRIVE} effect for the clients near him, and a puff of void he sees without it. {@code source}: where it came
     * from in his dimension, or null.
     */
    public static void arrive(ServerPlayer holder, Vec3 source) {
        ServerLevel level = holder.serverLevel();
        double x = holder.getX(), y = holder.getY(), z = holder.getZ();
        level.playSound(null, x, y, z, WakingSounds.SPEAR_CATCH.get(), SoundSource.PLAYERS, 0.9F, 1.0F);
        WakingNet.sendSpearFx(level, SpearFx.of(SpearFx.ARRIVE, holder.getId(), holder.position(), source == null ? holder.position() : source,
                level.random.nextLong()), 0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, x, y + 1.0, z, 30, 0.4, 0.6, 0.4, 0.05);
        level.sendParticles(WakingParticles.ring(CEREMONY_VIOLET, 1.0f), x, y + 0.1, z, 1, 0, 0, 0, 0);
    }

    // ---- the claim ceremony (plan 3.5) -----------------------------------------------------------------

    /** Forget running ceremonies: the server has stopped, and its players and levels must not be held on to. */
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        CEREMONY_RUNNING.clear();
        LAST_SET.clear();
        INTENTS.clear();
        USES.clear();
        SpearChargeReports.clear();
    }

    /**
     * Starts a ceremony for a player, unless one of the same kind is already running for them (two copies at once make one).
     * Only claim ceremonies count in {@link #ceremonies}.
     */
    private static void startCeremony(ServerPlayer player, CeremonyKind kind, int ticks, int colour) {
        for (Ceremony c : CEREMONY_RUNNING) if (c.player == player && c.kind == kind) return;
        CEREMONY_RUNNING.add(new Ceremony(player, kind, ticks, colour));
        if (kind == CeremonyKind.CLAIM) ceremonies++;
    }

    /**
     * Runs every ceremony one tick: for its ticks ({@link #CEREMONY_TICKS} for a claim, {@link #AWAKEN_TICKS} for an
     * awakening) particles fall from {@link #CEREMONY_HEIGHT} blocks above the player to their feet - reverse-portal and
     * end-rod for a claim, embers in the ability's accent for an awakening - then a ring and 40 embers in its colour and the
     * sound. A player who dies or leaves in the middle ends their ceremony.
     */
    private static void tickCeremonies() {
        if (CEREMONY_RUNNING.isEmpty()) return;
        for (Iterator<Ceremony> it = CEREMONY_RUNNING.iterator(); it.hasNext(); ) {
            Ceremony c = it.next();
            ServerPlayer p = c.player;
            if (p.hasDisconnected() || !p.isAlive()) {
                it.remove();
                continue;
            }
            ServerLevel level = p.serverLevel();
            if (c.age < c.ticks) {
                double fall = c.ticks > 1 ? c.age / (double) (c.ticks - 1) : 1.0;
                double y = p.getY() + CEREMONY_HEIGHT * (1.0 - fall);
                if (c.kind == CeremonyKind.CLAIM) {
                    level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), y, p.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
                } else {
                    level.sendParticles(WakingParticles.ember(c.colour, 0.7f), p.getX(), y, p.getZ(), 8, 0.25, 0.5, 0.25, 0.02);
                }
                level.sendParticles(ParticleTypes.END_ROD, p.getX(), y, p.getZ(), 2, 0.2, 0.4, 0.2, 0.01);
                c.age++;
                continue;
            }
            level.sendParticles(WakingParticles.ring(c.colour, 1.2f), p.getX(), p.getY() + 0.1, p.getZ(), 1, 0, 0, 0, 0);
            level.sendParticles(WakingParticles.ember(c.colour, 0.8f), p.getX(), p.getY() + 0.5, p.getZ(), 40, 0.5, 0.6, 0.5, 0.08);
            if (c.kind == CeremonyKind.CLAIM) {
                level.playSound(null, p.getX(), p.getY(), p.getZ(), WakingSounds.SPEAR_CLAIM.get(), SoundSource.PLAYERS, CLAIM_VOLUME, 1.0f);
                ceremonyVolume = CLAIM_VOLUME;
                ceremonySounds++;
            } else {
                // the awakening's own sound, as the client's ring and flash go off (plan 2 W8)
                level.playSound(null, p.getX(), p.getY(), p.getZ(), WakingSounds.SPEAR_AWAKEN.get(), SoundSource.PLAYERS, AWAKEN_VOLUME, 1.0f);
            }
            it.remove();
        }
    }

    /**
     * A stack of a copy as the ledger has it now: rebuilt from its snapshot when it has one (enchantments, name, the selected
     * ability, cooldowns), else a plain spear; then its mark with the current token, its state and its power.
     */
    public static ItemStack makeStack(MinecraftServer server, TitanSpearLedger.Copy c) {
        ItemStack stack = null;
        CompoundTag snapshot = c.snapshot();
        if (snapshot != null) {
            stack = ItemStack.parse(server.registryAccess(), snapshot).filter(x -> x.is(WakingItems.TITAN_SPEAR.get())).orElse(null);
            if (stack != null) stack.setCount(1);
        }
        if (stack == null) stack = new ItemStack(WakingItems.TITAN_SPEAR.get());
        stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), c.mark());
        stack.set(WakingComponents.TITAN_SPEAR_STATE.get(), stateOf(stack, server));
        stack.set(WakingComponents.TITAN_SPEAR_POWER.get(), powerOf(stack, server));
        SpearSigils sigils = c.sigils();
        if (!sigils.equals(SpearSigils.NONE)) stack.set(WakingComponents.TITAN_SPEAR_SIGILS.get(), sigils);
        else stack.remove(WakingComponents.TITAN_SPEAR_SIGILS.get());
        if (c.relics() != 0) stack.set(WakingComponents.TITAN_SPEAR_RELICS.get(), c.relics());
        else stack.remove(WakingComponents.TITAN_SPEAR_RELICS.get());
        return stack;
    }

    /**
     * The snapshot of a stack (plan 2 section 7): the whole stack without its mark, state and power - what the ledger gives
     * back when it rebuilds the spear. Null for an empty stack.
     */
    public static CompoundTag snapshotOf(ItemStack stack, HolderLookup.Provider registries) {
        if (stack == null || stack.isEmpty()) return null;
        ItemStack plain = stack.copy();
        plain.remove(WakingComponents.TITAN_SPEAR_MARK.get());
        plain.remove(WakingComponents.TITAN_SPEAR_STATE.get());
        plain.remove(WakingComponents.TITAN_SPEAR_POWER.get());
        plain.remove(WakingComponents.TITAN_SPEAR_SIGILS.get());           // the ledger holds the sigils; a snapshot never does
        plain.remove(WakingComponents.TITAN_SPEAR_RELICS.get());           // nor the relics
        plain.setCount(1);
        Tag tag = plain.save(registries);
        return tag instanceof CompoundTag compound ? compound : null;
    }

    /**
     * The ledger to disk now (only changed data is written, and the ledger file is small). On NeoForge 21.1 the
     * snapshot is taken here and then written by its IO worker, one save after another in order.
     */
    public static void saveNow(MinecraftServer server) {
        if (failNextSave) {
            failNextSave = false;
            throw new IllegalStateException("test: save failed");
        }
        server.overworld().getDataStorage().save();
    }

    /** Test seam (round 3 R3d): the next {@link #saveNow} throws once instead of saving, as a full disk would. */
    private static boolean failNextSave;

    /** Test seam: makes the next {@link #saveNow} fail once (the relic probe's failed write). */
    public static void failNextSaveForTest() {
        failNextSave = true;
    }

    // ---- hollow or not ---------------------------------------------------------------------------------

    /**
     * What a stack is here (plan 2.6). Unlimited scope: always OK. Limited scope: HOLLOW_UNWON without a mark, for
     * a free copy, or for a number the ledger never issued; HOLLOW_STALE when its token is not the ledger's current
     * one; else OK.
     */
    public static SpearState stateOf(ItemStack stack, MinecraftServer server) {
        if (!limited(server)) return SpearState.OK;
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (m == null || !m.limited()) return SpearState.HOLLOW_UNWON;
        TitanSpearLedger.Copy c = TitanSpearLedger.get(server).copy(true, m.n());
        if (c == null) return SpearState.HOLLOW_UNWON;
        return c.token() == m.token() ? SpearState.OK : SpearState.HOLLOW_STALE;
    }

    public static boolean isHollow(ItemStack stack, MinecraftServer server) {
        return stateOf(stack, server).hollow();
    }

    /**
     * The copy a stack is a working copy of (plan 2 section 7): a marked spear of a copy the ledger knows, with its current
     * token, and not hollow here. Null for anything else - an unmarked, stale or hollow stack stays a plain item.
     */
    public static TitanSpearLedger.Copy bound(ItemStack stack, MinecraftServer server) {
        if (stack == null || stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return null;
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (m == null) return null;
        TitanSpearLedger.Copy c = TitanSpearLedger.get(server).copy(m.limited(), m.n());
        if (c == null || c.token() != m.token() || isHollow(stack, server)) return null;
        return c;
    }

    /**
     * What the ledger says a stack's copy can do (plan 2 section 2.2): the copy's Awakening level and unlock mask. A
     * stack with no copy behind it - creative, the unlimited scope - is Awakening IV with all five abilities; on a
     * limited server such a stack is hollow anyway and reads as a marked one at I. The holder is the ledger's: who
     * the copy is bound to, with his name, for the tooltip and the client's checks.
     */
    public static SpearPower powerOf(ItemStack stack, MinecraftServer server) {
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        TitanSpearLedger.Copy c = m == null ? null : TitanSpearLedger.get(server).copy(m.limited(), m.n());
        if (c == null) return limited(server) ? SpearPower.MARKED : SpearPower.UNMARKED;
        return new SpearPower(c.level(), c.unlocked(), java.util.Optional.of(c.holder()), c.holderName());
    }

    /**
     * Writes the stack's state component and its power mirror when they changed (no state component counts as OK). The
     * only place that writes either: the client reads them, the server's own checks read the ledger.
     */
    public static void refreshState(ItemStack stack, MinecraftServer server) {
        SpearState now = stateOf(stack, server);
        if (stack.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK) != now) {
            stack.set(WakingComponents.TITAN_SPEAR_STATE.get(), now);
        }
        SpearPower power = powerOf(stack, server);
        if (!power.equals(stack.get(WakingComponents.TITAN_SPEAR_POWER.get()))) {
            stack.set(WakingComponents.TITAN_SPEAR_POWER.get(), power);
        }
        // the sigils' mirror (sigil plan 6): only written when it differs, and a stack with no copy behind it has none
        SpearMark mark = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        TitanSpearLedger.Copy copy = mark == null ? null : TitanSpearLedger.get(server).copy(mark.limited(), mark.n());
        SpearSigils sigils = copy == null ? SpearSigils.NONE : copy.sigils();
        if (!sigils.equals(stack.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), SpearSigils.NONE))) {
            if (sigils.equals(SpearSigils.NONE)) stack.remove(WakingComponents.TITAN_SPEAR_SIGILS.get());
            else stack.set(WakingComponents.TITAN_SPEAR_SIGILS.get(), sigils);
        }
        // the relics' mirror (round 3 plan 3.7), the same way: only on a change, and none is no component
        int relics = copy == null ? 0 : copy.relics();
        if (relics != stack.getOrDefault(WakingComponents.TITAN_SPEAR_RELICS.get(), 0)) {
            if (relics == 0) stack.remove(WakingComponents.TITAN_SPEAR_RELICS.get());
            else stack.set(WakingComponents.TITAN_SPEAR_RELICS.get(), relics);
        }
    }

    /** The relics the ledger says a working copy carries (bit 0 the Void Sigil, bit 1 the Heart of the End); 0 for a stack with no copy. */
    public static int relicsOf(ItemStack stack, MinecraftServer server) {
        TitanSpearLedger.Copy c = bound(stack, server);
        return c == null ? 0 : c.relics();
    }

    // ---- the sigils (sigil plan 4, 5.6, 6) ----------------------------------------------------------------------

    /**
     * The only writer of a socket bit (sigil plan 5.5): element {@code el} is socketed on the copy for good, the binding goes into its log,
     * and the ledger is saved at once. Called from the one commit tick of the ritual, which takes the sigil from the inventory right
     * after. A failed write (an exception from the save) puts the bit and the log back and rethrows, so nothing is consumed on a failure.
     */
    public static void socketSigil(MinecraftServer server, TitanSpearLedger.Copy c, Element el, ServerPlayer holder) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        SpearSigils before = c.sigils();
        ledger.setSigils(c, before.socket(el.ordinal()));
        ledger.logSigil(c, now(server), el.ordinal(), holder == null ? null : holder.getUUID());
        try {
            saveNow(server);
        } catch (RuntimeException e) {
            ledger.setSigils(c, before);
            ledger.unlogLastSigil(c);                                            // the log names no binding that did not happen
            throw e;
        }
        WakingWorld.LOGGER.info("titan spear {} carries the sigil of {} now", c.label(), el.land());
    }

    /**
     * The only writer of a relic bit (round 3 plan 3.7), the way {@link #socketSigil} writes a socket bit: relic {@code relic} (0 the Void
     * Sigil, 1 the Heart of the End) is bound to the copy for good, the binding goes into its log (6 or 7) and the ledger is saved at once.
     * Called from the one commit tick of the relic's rite, which takes the relic from the inventory right after. A failed write puts the
     * bit and the log back and rethrows, so nothing is consumed on a failure.
     */
    public static void bindRelic(MinecraftServer server, TitanSpearLedger.Copy c, int relic, ServerPlayer holder) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        int before = c.relics();
        int offering = SigilRite.FIRST_RELIC + relic;
        ledger.setRelics(c, before | SigilRite.relicBit(offering));
        ledger.logSigil(c, now(server), offering, holder == null ? null : holder.getUUID());
        try {
            saveNow(server);
        } catch (RuntimeException e) {
            ledger.setRelics(c, before);
            ledger.unlogLastSigil(c);                                            // the log names no binding that did not happen
            throw e;
        }
        WakingWorld.LOGGER.info("titan spear {} carries the {} now", c.label(), relic == 0 ? "Void Sigil" : "Heart of the End");
    }

    /**
     * The one Heart gate (round 3 plan 3.7): true when {@code relics} has the Heart of the End and {@code spearRelics} is on. Its
     * shorter cooldowns and its life steal both ask this; what is bound stays bound when the switch is off.
     */
    public static boolean heartOn(int relics) {
        return WakingConfig.spearRelics() && (relics & TitanSpearLedger.RELIC_HEART) != 0;
    }

    /**
     * The one Void Sigil gate (round 3 plan 3.7): true when {@code relics} has the Void Sigil and {@code spearRelics} is on. The overcharge
     * asks this at the release; what is bound stays bound when the switch is off.
     */
    public static boolean voidOn(int relics) {
        return WakingConfig.spearRelics() && (relics & TitanSpearLedger.RELIC_VOID) != 0;
    }

    /**
     * The one entry point for moving an element: puts element {@code el} on ability {@code ability} (-1: off), with {@code bump} the
     * element a full ability gives up. Only when the holder is calm (not busy, {@code sigilCalmTicks} since he was hurt or used an
     * ability). Returns the lang key part of the refusal ({@code restless}, {@code not_socketed}, {@code locked}, {@code element_full}),
     * or null when it was done; saved at once.
     */
    public static String assignSigil(ServerPlayer player, TitanSpearLedger.Copy c, int el, int ability, int bump) {
        if (SigilSessions.calmLeft(player) > 0) return "restless";
        SpearSigils.Result r = c.sigils().assign(el, ability, bump, c.unlocked());
        if (!r.ok()) return r.refusal();
        if (!r.value().equals(c.sigils())) setSigils(player.server, c, r.value());
        return null;
    }

    /** Writes what a copy carries and saves at once, as {@link #setLevel} does. */
    public static void setSigils(MinecraftServer server, TitanSpearLedger.Copy c, SpearSigils sigils) {
        TitanSpearLedger.get(server).setSigils(c, sigils);
        saveNow(server);
    }

    // ---- the ability frame (plan 2 section 2.1, 3) -------------------------------------------------------------

    /** Why {@link #setAbility} did or did not change the selection. */
    public enum SetResult {
        SET, BAD_INDEX, NO_SPEAR, REPEAT, HOLLOW, FOREIGN, BUSY, LOCKED
    }

    /** The game time of each player's last accepted {@code SetSpearAbility}: at most one per {@link #SET_GAP} ticks. */
    private static final Map<UUID, Long> LAST_SET = new java.util.HashMap<>();
    public static final int SET_GAP = 4;

    /**
     * The server side of {@code SetSpearAbility} (and of the operator command): selects ability {@code index} on the spear in
     * the player's main hand. It needs a working spear of its holder in the main hand, no ability running (the global lock,
     * or the player is mid-use), an index the ledger has unlocked - never what the stack says - and at most one change per
     * {@link #SET_GAP} ticks. The component is written to the very stack object in hand. A refusal that the player should
     * see is an action-bar line.
     */
    public static SetResult setAbility(ServerPlayer player, int index) {
        Ability ability = Ability.byIndex(index);
        if (ability == null) return SetResult.BAD_INDEX;
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return SetResult.NO_SPEAR;
        MinecraftServer server = player.server;
        long now = now(server);
        Long last = LAST_SET.get(player.getUUID());
        if (last != null && now >= last && now - last < SET_GAP) return SetResult.REPEAT;
        if (isHollow(stack, server)) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.hollow"), true);
            return SetResult.HOLLOW;
        }
        SpearPower power = powerOf(stack, server);
        if (power.holder().isPresent() && !power.holder().get().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.foreign"), true);
            return SetResult.FOREIGN;
        }
        // the global lock holds a pick back, except inside a combo window (round 3 plan 3.3): the next ability may be picked at once
        SpearReady ready = stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE);
        boolean comboOpen = WakingConfig.spearComboSeconds() > 0.0 && ready.comboUntil() > now;
        if ((ready.lockLeft(now) > 0 && !comboOpen) || player.isUsingItem()) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.busy"), true);
            return SetResult.BUSY;
        }
        if (!power.has(ability)) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.locked"), true);
            return SetResult.LOCKED;
        }
        stack.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), index);
        LAST_SET.put(player.getUUID(), now);
        return SetResult.SET;
    }

    // ---- the Shard Volley's target setting -----------------------------------------------------------------------------

    /** Why {@link #setVolleyTargets} did or did not change the setting. */
    public enum TargetsResult {
        SET, BAD_MODE, NO_SPEAR, HOLLOW, FOREIGN
    }

    /** Whom the Shard Volley of this stack may aim at: its component, {@link VolleyTargets#ALL} when there is none or it is unknown. */
    public static VolleyTargets volleyTargetsOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return VolleyTargets.ALL;
        return VolleyTargets.ofStored(stack.get(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get()));
    }

    /**
     * The server side of {@code SetVolleyTargets}: sets whom the Shard Volley aims at on the spear in the player's main hand. It needs a mode
     * id in range and a working spear of this holder in the main hand (the checks {@link #setAbility} makes, bar the ones about picking a
     * power: the setting is no ability use, so neither the lock nor a charge in progress holds it back; a volley already in the air keeps
     * the setting it started with). The component is written to the very stack object in hand; {@link VolleyTargets#ALL} removes it, so a
     * spear on the default has nothing extra. Anything refused leaves the stack as it was.
     */
    public static TargetsResult setVolleyTargets(ServerPlayer player, int mode) {
        if (!VolleyTargets.valid(mode)) return TargetsResult.BAD_MODE;
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return TargetsResult.NO_SPEAR;
        MinecraftServer server = player.server;
        if (isHollow(stack, server)) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.hollow"), true);
            return TargetsResult.HOLLOW;
        }
        SpearPower power = powerOf(stack, server);
        if (power.holder().isPresent() && !power.holder().get().equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.foreign"), true);
            return TargetsResult.FOREIGN;
        }
        if (mode == VolleyTargets.ALL.id()) stack.remove(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get());
        else stack.set(WakingComponents.TITAN_SPEAR_VOLLEY_TARGETS.get(), mode);
        return TargetsResult.SET;
    }

    /** Drops what is remembered about a player's ability changes (they left); also used by probes. */
    public static void forgetSets(UUID id) {
        LAST_SET.remove(id);
    }

    // ---- the use intent (round 3 plan 3.3) ---------------------------------------------------------------------------

    /**
     * What the holder's client said a use of the spear in his main hand fires ({@code SpearUseIntent}): the ability it shows, whether it
     * claims a combo, and the game time it came. The combo chunk reads it at the use and at the release; until then it is only kept.
     */
    public record Intent(int ability, boolean combo, long at) {
    }

    /** The newest intent of each player. Only the server thread touches it. */
    public static final Map<UUID, Intent> INTENTS = new java.util.HashMap<>();
    /** An intent older than this many ticks counts as none. */
    public static final int INTENT_MAX_AGE = 5;

    /** Keeps a player's intent (the payload handler checked {@code ability} is 0-4); it replaces any earlier one. */
    public static void putIntent(UUID id, int ability, boolean combo, long now) {
        INTENTS.put(id, new Intent(ability, combo, now));
    }

    /** This player's intent when it is at most {@link #INTENT_MAX_AGE} ticks old, else null. It is not consumed. */
    public static Intent freshIntent(UUID id, long now) {
        Intent i = INTENTS.get(id);
        return i == null || now < i.at() || now - i.at() > INTENT_MAX_AGE ? null : i;
    }

    /** The same intent, taken out of the store: a use reads it once (a later use needs its own). Null when there is none fresh. */
    public static Intent takeIntent(UUID id, long now) {
        Intent i = freshIntent(id, now);
        if (i != null) INTENTS.remove(id);
        return i;
    }

    /**
     * Writes the ability a use's intent names onto the spear in the player's main hand (round 3 plan 3.3), after {@link #setAbility}'s own
     * checks - a working spear of this holder, not hollow, unlocked by the ledger - but without the {@link #SET_GAP} and without the lock check
     * (the use's own refusal looks at the lock): the client fires the ability it shows, and the server drops a quick second pick, so the intent
     * is what makes both sides fire the same one. False, and the selection untouched, when a check fails. It writes the very stack it is given
     * (the one in the hand), and does not count as a pick for the gap.
     */
    public static boolean applyUseIntent(ServerPlayer player, ItemStack stack, int ability) {
        Ability wanted = Ability.byIndex(ability);
        if (wanted == null || stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return false;
        if (TitanSpearItem.selected(stack) == wanted && stack.has(WakingComponents.TITAN_SPEAR_ABILITY.get())) return true;
        MinecraftServer server = player.server;
        if (isHollow(stack, server)) return false;
        SpearPower power = powerOf(stack, server);
        if (power.holder().isPresent() && !power.holder().get().equals(player.getUUID())) return false;
        if (!power.has(wanted)) return false;
        stack.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), wanted.index());
        return true;
    }

    /** What a use of the spear began with: whether its intent claimed a combo, and the game time it began. Kept from {@code use} to the release. */
    public record Use(boolean combo, long at) {
    }

    /** The use each player has under way (only the main hand's has an intent). Only the server thread touches it. */
    private static final Map<UUID, Use> USES = new java.util.HashMap<>();

    /** Notes the use this player just began. */
    public static void putUse(UUID id, boolean combo, long now) {
        USES.put(id, new Use(combo, now));
    }

    /** Takes the use this player began (null when none was noted: a release with no use before it); it is used once. */
    public static Use takeUse(UUID id) {
        return USES.remove(id);
    }

    /** A player who leaves takes his charge report and his intent with him. */
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forgetUse(event.getEntity().getUUID());
    }

    /** So does one who dies. */
    public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) forgetUse(p.getUUID());
    }

    private static void forgetUse(UUID id) {
        SpearChargeReports.forget(id);
        INTENTS.remove(id);
        USES.remove(id);
    }

    /**
     * The operator's {@code level}: sets a copy's Awakening level (1-4) and with it the unlocks, saved at once. The stacks
     * follow on their next tick. Null when there is no such copy.
     */
    public static TitanSpearLedger.Copy setLevel(MinecraftServer server, boolean limited, int n, int level) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null) return null;
        ledger.setLevel(c, level);
        saveNow(server);
        WakingWorld.LOGGER.info("titan spear {} set to Awakening {}", c.label(), SpearRules.roman(c.level()));
        return c;
    }

    /**
     * Queues one Awakening level on a copy to land at {@code levelAfter} (the operator's {@code awaken} passes now), saved at
     * once; when it is due and the holder is here it lands at once. False when there is no such copy or it is already at IV
     * with what is pending.
     */
    public static boolean queueAwakening(MinecraftServer server, boolean limited, int n, long levelAfter) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null || !ledger.queueLevel(c, levelAfter)) return false;
        saveNow(server);
        WakingWorld.LOGGER.info("titan spear {} will awaken to {} at game time {}", c.label(), SpearRules.roman(c.effectiveLevel()), levelAfter);
        ServerPlayer holder = playerOf(server, c.holder());
        if (holder != null && levelAfter <= now(server)) deliver(server, holder);
        return true;
    }

    // ---- the bound spear (plan 2 section 7, 8) ----------------------------------------------------------------

    /**
     * Sends a copy home to its holder (plan 2 section 7, "remint"): when {@code live} is a stack of the copy with its current
     * token (a death, wrong hands, a lying spear's own stack) the snapshot is first taken from it, so an enchantment or a name
     * given seconds before is kept; then a new token (every older stack and entity is stale from now on), PENDING RETURN due
     * now, saved, and delivered at once when the holder can take it (else on his login or respawn). {@code live} may be
     * null. The caller has already taken {@code live} out of its place; this never touches the old entity.
     */
    public static void remint(MinecraftServer server, TitanSpearLedger.Copy c, ItemStack live) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        if (live != null && !live.isEmpty()) {
            SpearMark m = live.get(WakingComponents.TITAN_SPEAR_MARK.get());
            if (m != null && m.limited() == c.limited() && m.n() == c.n() && m.token() == c.token()) {
                ledger.setSnapshot(c, snapshotOf(live, server.registryAccess()));
            }
        }
        ledger.rotate(c.limited(), c.n());
        ledger.setPending(c, TitanSpearLedger.PendingKind.RETURN, now(server));
        saveNow(server);
        SpearBinding.forget(c.key());
        WakingWorld.LOGGER.info("titan spear {} goes back to {}", c.label(), c.holderName().isEmpty() ? c.holder() : c.holderName());
        ServerPlayer holder = playerOf(server, c.holder());
        if (holder != null) deliver(server, holder);
    }

    /**
     * The ledger half of laying a spear down: a new token written into this very stack, its snapshot, and where it lies -
     * saved at once. Touches nothing in the world, so it may run while a chunk loads. Null (and nothing changes) for a
     * stack that is not a working copy.
     */
    public static TitanSpearLedger.Copy bindLying(MinecraftServer server, ItemStack stack, BlockPos pos, String dim) {
        TitanSpearLedger.Copy c = bound(stack, server);
        if (c == null) return null;
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        long token = ledger.rotate(c.limited(), c.n());
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), m.withToken(token));
        refreshState(stack, server);
        ledger.setSnapshot(c, snapshotOf(stack, server.registryAccess()));
        ledger.markLying(c, pos, dim, now(server));
        saveNow(server);
        return c;
    }

    /**
     * Lays a working copy down as a lying spear (plan 2 section 8.1) on the safe ground near {@code at}: the ledger half
     * ({@link #bindLying}), then the entity, which takes this very stack. Only its holder can take it, and not before
     * {@code pickupDelay} ticks unless he right-clicks it. Null, and nothing happens, for a stack that is not a working copy.
     */
    public static ThrownTitanSpear layDown(ServerLevel level, Vec3 at, ItemStack stack, int pickupDelay) {
        Vec3 ground = safeGround(level, at);
        if (bindLying(level.getServer(), stack, BlockPos.containing(ground), level.dimension().location().toString()) == null) return null;
        return ThrownTitanSpear.lying(level, ground, stack, pickupDelay);
    }

    /**
     * The copy behind a stack moves: if the stack carries the copy's current token, a new token is drawn, written
     * into this stack, its snapshot taken (plan 2 section 7: refreshed at each rotation) and saved at once. A stale or
     * unmarked stack is left as it is - it never takes the current token from the real one.
     */
    private static void rotateWith(MinecraftServer server, ItemStack stack, ServerPlayer holder) {
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = m == null ? null : ledger.copy(m.limited(), m.n());
        if (c != null && c.token() == m.token()) {
            long token = ledger.rotate(m.limited(), m.n());
            stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), m.withToken(token));
            ledger.setSnapshot(c, snapshotOf(stack, server.registryAccess()));
            if (holder != null) ledger.markSeen(c, holder.getUUID(), holder.getGameProfile().getName(), server.overworld().getGameTime());
            saveNow(server);
        }
        refreshState(stack, server);
    }

    // ---- reissue ---------------------------------------------------------------------------------------

    /** {@link #reissue(MinecraftServer, boolean, int, ServerPlayer, String)} with no named operator. */
    public static TitanSpearLedger.Copy reissue(MinecraftServer server, boolean limited, int n, ServerPlayer target) {
        return reissue(server, limited, n, target, "the server");
    }

    /**
     * Why a reissue to {@code target} (null: the holder) cannot be done, or null when it can: a limited copy never goes to a
     * player who holds another limited copy (one per player).
     */
    public static String reissueRefusal(MinecraftServer server, boolean limited, int n, ServerPlayer target) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null || target == null || !limited) return null;
        for (TitanSpearLedger.Copy other : ledger.heldBy(target.getUUID(), true)) {
            if (other != c) return target.getGameProfile().getName() + " already holds limited copy " + other.label() + ": one per player";
        }
        return null;
    }

    /**
     * The operator's fix for a lost copy, or for a rightful holder left with a stale stack after a crash (plan 2.8): a fresh
     * stack with the same number, the original engraving, its level, unlocks, pending awakening and snapshot, and a new token,
     * which hollows every old stack. It is bound to {@code target}, or (null) stays with its holder, and comes as a return
     * (no ceremony): now when they can take it, else as PENDING. Returns the copy, or null when there is no such copy or the
     * target holds another limited copy ({@link #reissueRefusal}), in which case nothing changes.
     */
    public static TitanSpearLedger.Copy reissue(MinecraftServer server, boolean limited, int n, ServerPlayer target, String by) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null || reissueRefusal(server, limited, n, target) != null) return null;
        ledger.rotate(limited, n);
        if (target != null) ledger.setHolder(c, target.getUUID(), target.getGameProfile().getName());
        ledger.setPending(c, TitanSpearLedger.PendingKind.RETURN, now(server));
        c.cloneSeen(false);
        ledger.setDirty();
        saveNow(server);
        SpearBinding.forget(c.key());
        WakingWorld.LOGGER.info("titan spear {} reissued by {} to {}", c.label(), by, c.holderName().isEmpty() ? c.holder() : c.holderName());
        ServerPlayer p = target != null ? target : playerOf(server, c.holder());
        if (p != null) deliver(server, p);
        return c;
    }

    // ---- the hand-off (plan 2.3) -----------------------------------------------------------------------

    /** The inventory slot behind a hand: the selected hotbar slot, or the offhand. */
    public static int slotOf(ServerPlayer player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : Inventory.SLOT_OFFHAND;
    }

    /** {@link #takeForThrow(ServerPlayer, InteractionHand, ItemStack)} for whatever spear is in that hand now. */
    public static ItemStack takeForThrow(ServerPlayer player, InteractionHand hand) {
        return takeForThrow(player, hand, player.getItemInHand(hand));
    }

    /**
     * Takes a spear out of a hand for a throw, so a throw can never duplicate it (in creative too). Finds
     * {@code expected} by identity in that hand: returns null if the hand is empty, holds another object, or holds
     * no spear. Else the slot is emptied first, the copy's token is rotated and written into the stack, and the very
     * same object is returned - never a copy - for the thrown entity to carry. Remember {@link #slotOf} before.
     */
    public static ItemStack takeForThrow(ServerPlayer player, InteractionHand hand, ItemStack expected) {
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty() || held != expected || !held.is(WakingItems.TITAN_SPEAR.get())) return null;
        player.setItemInHand(hand, ItemStack.EMPTY);
        rotateWith(player.server, held, player);
        return held;
    }

    /**
     * A thrown spear comes home (plan 2.3), or a lying one is taken up: the token is rotated on the way (and the copy no
     * longer lies anywhere), and the very same stack goes into the remembered slot if that is empty, else into any free
     * slot. Hands full, it is laid at the player's feet through {@link #dropProtected}, with the action-bar line. A player
     * who is dead or gone gets it at their feet too: nothing given to a dead player survives the respawn. True when it is
     * in the inventory.
     */
    public static boolean giveBack(ServerPlayer player, ItemStack stack, int slot) {
        if (stack == null || stack.isEmpty()) return false;
        rotateWith(player.server, stack, player);
        if (player.isAlive() && !player.hasDisconnected()) {
            if (place(player, stack, slot)) return true;
            player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.full"), true);
        }
        dropProtected(player.serverLevel(), player.position(), stack, player.getUUID());
        return false;
    }

    /**
     * Puts the very same stack into the inventory: into {@code slot} if that is empty, else into any free slot. Never
     * through {@code Inventory.add}, which deletes a stack it cannot fit when the player is in creative mode.
     */
    private static boolean place(ServerPlayer player, ItemStack stack, int slot) {
        Inventory inv = player.getInventory();
        boolean slotOk = (slot >= 0 && slot < inv.items.size()) || slot == Inventory.SLOT_OFFHAND;
        if (!slotOk || !inv.getItem(slot).isEmpty()) slot = inv.getFreeSlot();
        if (slot < 0) return false;
        inv.setItem(slot, stack);
        return true;
    }

    /**
     * Puts a spear down where nobody but its holder can take it. A working copy ({@link #bound}) becomes a lying spear
     * ({@link #layDown}, plan 2 section 8.1). Anything else stays a protected item (plan 2.9): it cannot burn, blow up or
     * despawn, only {@code owner} may pick it up (null: anybody), and it lands on {@link #safeGround}. Over a column with
     * no ground at all either floats in place, so it can never fall out of the world in a loop. The entity takes the very
     * same stack.
     */
    public static Entity dropProtected(ServerLevel level, Vec3 pos, ItemStack stack, UUID owner) {
        if (bound(stack, level.getServer()) != null) {
            ThrownTitanSpear lying = layDown(level, pos, stack, 0);
            if (lying != null) return lying;
        }
        Vec3 at = safeGround(level, pos);
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack, 0, 0, 0);
        item.setDeltaMovement(Vec3.ZERO);
        item.setDefaultPickUpDelay();
        item.setInvulnerable(true);
        item.setUnlimitedLifetime();
        if (owner != null) item.setTarget(owner);
        if (!solidBelow(level, at)) item.setNoGravity(true);
        level.addFreshEntity(item);
        return item;
    }

    /**
     * The one void fallback used everywhere (plan 2.3): where a spear may safely lie near {@code pos}.
     * <ol>
     *   <li>In the world with ground under it (not only somewhere in its column: under an End island is the void):
     *       the point itself.</li>
     *   <li>Else the nearest ground within 48 blocks ({@link VoidGuard#nearestGround}) - for a point under the world
     *       floor that is the surface of its own column.</li>
     *   <li>Else in the End the exit portal island (it always exists; the End's spawn point is over the void until
     *       somebody has come through a portal), elsewhere the world spawn, on top of the ground there.</li>
     *   <li>If even that column has no solid block, that point anyway: the caller makes the item float.</li>
     * </ol>
     */
    public static Vec3 safeGround(ServerLevel level, Vec3 pos) {
        if (solidBelow(level, pos)) return pos;
        Vec3 near = VoidGuard.nearestGround(level, pos, 48, null);
        if (near != null) return near;
        BlockPos column = level.dimension() == Level.END ? EndPodiumFeature.getLocation(BlockPos.ZERO) : level.getSharedSpawnPos();
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
        return new Vec3(top.getX() + 0.5, Math.max(top.getY(), level.getMinBuildHeight()) + 1, top.getZ() + 0.5);
    }

    /**
     * True when something to land on lies at or under {@code pos} in its column. Above the column's top that is the
     * top; below it (a cave, or under a floating End island) the blocks under the point are looked at.
     */
    public static boolean solidBelow(ServerLevel level, Vec3 pos) {
        int min = level.getMinBuildHeight();
        if (pos.y < min || !VoidGuard.groundUnder(level, pos.x, pos.z)) return false;
        BlockPos.MutableBlockPos p = BlockPos.containing(pos).mutable();
        if (p.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ())) return true;
        for (int y = p.getY(); y >= min; y--) {
            if (!level.getBlockState(p.setY(y)).getCollisionShape(level, p).isEmpty()) return true;
        }
        return false;
    }
}
