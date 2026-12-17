package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.advancement.WakingTriggers;
import me.lovkar.wakingworld.entity.ColossusEntity;
import me.lovkar.wakingworld.entity.VoidGuard;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.particle.WakingParticles;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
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

    /** The claim ceremony (plan 3.5): a column of void falls for this many ticks, then the ring and the sound. */
    public static final int CEREMONY_TICKS = 20;
    /** The column starts this many blocks above the winner. */
    public static final double CEREMONY_HEIGHT = 12.0;
    /** The claim sound's volume (plan 4): 3.0 carries it about 48 blocks (16 x volume), so the claim is heard as an event. */
    public static final float CLAIM_VOLUME = 3.0f;
    private static final int CEREMONY_VIOLET = 0xB266FF;
    private static final List<Ceremony> CEREMONY_RUNNING = new ArrayList<>();

    /** One running claim ceremony: the winner and how many ticks it has run. */
    private static final class Ceremony {
        private final ServerPlayer player;
        private int age;

        private Ceremony(ServerPlayer player) {
            this.player = player;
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

    /** What one award did: the rules' result, and the copy it created (null when none). */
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
     * Awards one Titan's spear from a damage map, on the given ledger: picks the winner by the rules (plan 2.4),
     * records the copy as PENDING with {@code deliverAfter} = now + {@link #DELIVER_DELAY}, saves, and says so in chat.
     */
    public static Award award(ServerLevel level, TitanSpearLedger ledger, Map<UUID, Dealt> map, boolean limited) {
        MinecraftServer server = level.getServer();
        List<SpearRules.Entry> entries = new ArrayList<>(map.size());
        for (Map.Entry<UUID, Dealt> e : map.entrySet()) {
            Dealt d = e.getValue();
            entries.add(new SpearRules.Entry(e.getKey(), d.name, d.damage, d.firstHit));
        }
        int cap = WakingConfig.spearMaxCopies();
        SpearRules.Result r = SpearRules.pick(entries, ledger::hasLimitedCopy, limited, ledger.count(), cap,
                WakingConfig.spearPassDown(), WakingConfig.spearMinShare());
        ServerLevel home = server.overworld();
        long now = home.getGameTime();
        TitanSpearLedger.Copy copy = null;
        if (r.hasWinner()) {
            copy = ledger.claim(limited, r.winner().id(), r.winner().name(), cap, now, home.getDayTime() / 24000L, now + DELIVER_DELAY);
        }
        saveNow(server);
        announce(server, r, copy, ledger, cap);
        if (copy != null) {
            WakingWorld.LOGGER.info("titan spear {} ({}) claimed by {}: {}", copy.label(), limited ? "limited" : "free",
                    copy.ownerName(), r.reason());
        }
        return new Award(r, copy);
    }

    private static void announce(MinecraftServer server, SpearRules.Result r, TitanSpearLedger.Copy copy, TitanSpearLedger ledger, int cap) {
        switch (r.reason()) {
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

    private static void note(String key) {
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
        if (!ledger.hasPending()) return;
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) deliver(server, p);
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) deliver(p.server, p);
    }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) deliver(p.server, p);
    }

    /**
     * Gives a player every PENDING copy that is theirs and due. Only to a living, connected player who is not a
     * spectator, in any dimension: a winner on the respawn screen waits (items given to a dead player are not
     * carried over when they respawn). The copy becomes DELIVERED with a new token, and the ledger is saved in the
     * same tick, so a crash can never deliver it twice. Returns how many were given.
     */
    public static int deliver(MinecraftServer server, ServerPlayer player) {
        if (!player.isAlive() || player.hasDisconnected() || player.isSpectator()) return 0;
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        long now = server.overworld().getGameTime();
        int given = 0;
        for (TitanSpearLedger.Copy c : ledger.copies()) {
            if (c.state() != TitanSpearLedger.State.PENDING || !player.getUUID().equals(c.deliverTo()) || now < c.deliverAfter()) continue;
            boolean late = now - c.deliverAfter() > LATE_AFTER;
            c.setState(TitanSpearLedger.State.DELIVERED);
            ledger.rotate(c.limited(), c.n());
            ledger.markSeen(c, player.getUUID(), player.getGameProfile().getName(), now);
            ItemStack stack = makeStack(server, c);
            if (!place(player, stack, -1)) {
                dropProtected(player.serverLevel(), player.position(), stack, player.getUUID());
                player.displayClientMessage(Component.translatable("chat.wakingworld.titan_spear.full"), true);
            }
            saveNow(server);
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
            startCeremony(player);
            given++;
        }
        return given;
    }

    // ---- the claim ceremony (plan 3.5) -----------------------------------------------------------------

    /** Forget running ceremonies: the server has stopped, and its players and levels must not be held on to. */
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        CEREMONY_RUNNING.clear();
        LAST_SET.clear();
    }

    /** Starts the ceremony for a player, unless one is already running for them (two copies at once make one). */
    private static void startCeremony(ServerPlayer player) {
        for (Ceremony c : CEREMONY_RUNNING) if (c.player == player) return;
        CEREMONY_RUNNING.add(new Ceremony(player));
        ceremonies++;
    }

    /**
     * Runs every ceremony one tick: for {@link #CEREMONY_TICKS} ticks 6 reverse-portal and 2 end-rod particles fall from
     * {@link #CEREMONY_HEIGHT} blocks above the winner to their feet, then a violet ring, 40 embers and the claim sound.
     * A winner who dies or leaves in the middle ends their ceremony.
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
            if (c.age < CEREMONY_TICKS) {
                double fall = CEREMONY_TICKS > 1 ? c.age / (double) (CEREMONY_TICKS - 1) : 1.0;
                double y = p.getY() + CEREMONY_HEIGHT * (1.0 - fall);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.getX(), y, p.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
                level.sendParticles(ParticleTypes.END_ROD, p.getX(), y, p.getZ(), 2, 0.2, 0.4, 0.2, 0.01);
                c.age++;
                continue;
            }
            level.sendParticles(WakingParticles.ring(CEREMONY_VIOLET, 1.2f), p.getX(), p.getY() + 0.1, p.getZ(), 1, 0, 0, 0, 0);
            level.sendParticles(WakingParticles.ember(CEREMONY_VIOLET, 0.8f), p.getX(), p.getY() + 0.5, p.getZ(), 40, 0.5, 0.6, 0.5, 0.08);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), WakingSounds.SPEAR_CLAIM.get(), SoundSource.PLAYERS, CLAIM_VOLUME, 1.0f);
            ceremonyVolume = CLAIM_VOLUME;
            ceremonySounds++;
            it.remove();
        }
    }

    /** A stack of a copy as the ledger has it now: its mark with the current token, and its state. */
    public static ItemStack makeStack(MinecraftServer server, TitanSpearLedger.Copy c) {
        ItemStack stack = new ItemStack(WakingItems.TITAN_SPEAR.get());
        stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), c.mark());
        stack.set(WakingComponents.TITAN_SPEAR_STATE.get(), stateOf(stack, server));
        stack.set(WakingComponents.TITAN_SPEAR_POWER.get(), powerOf(stack, server));
        return stack;
    }

    /**
     * The ledger to disk now (only changed data is written, and the ledger file is small). On NeoForge 21.1 the
     * snapshot is taken here and then written by its IO worker, one save after another in order.
     */
    public static void saveNow(MinecraftServer server) {
        server.overworld().getDataStorage().save();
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
     * What the ledger says a stack's copy can do (plan 2 section 2.2): the copy's Awakening level and unlock mask. A
     * stack with no copy behind it - creative, the unlimited scope - is Awakening IV with all five abilities; on a
     * limited server such a stack is hollow anyway and reads as a marked one at I. The holder is the ledger's
     * business and stays empty until the ledger keeps one.
     */
    public static SpearPower powerOf(ItemStack stack, MinecraftServer server) {
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        TitanSpearLedger.Copy c = m == null ? null : TitanSpearLedger.get(server).copy(m.limited(), m.n());
        if (c == null) return limited(server) ? SpearPower.MARKED : SpearPower.UNMARKED;
        return new SpearPower(c.level(), c.unlocked(), java.util.Optional.empty(), "");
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
        if (stack.getOrDefault(WakingComponents.TITAN_SPEAR_READY.get(), SpearReady.NONE).lockLeft(now) > 0 || player.isUsingItem()) {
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

    /** Drops what is remembered about a player's ability changes (they left); also used by probes. */
    public static void forgetSets(UUID id) {
        LAST_SET.remove(id);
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
     * The copy behind a stack moves: if the stack carries the copy's current token, a new token is drawn, written
     * into this stack and saved at once. A stale or unmarked stack is left as it is - it never takes the current
     * token from the real one.
     */
    private static void rotateWith(MinecraftServer server, ItemStack stack, ServerPlayer holder) {
        SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = m == null ? null : ledger.copy(m.limited(), m.n());
        if (c != null && c.token() == m.token()) {
            long token = ledger.rotate(m.limited(), m.n());
            stack.set(WakingComponents.TITAN_SPEAR_MARK.get(), m.withToken(token));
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
     * The operator's fix for a lost copy, or for a rightful holder left with a stale stack after a crash (plan 2.8):
     * a fresh stack with the same number and the original engraving, and a new token, which hollows every old stack.
     * It goes to {@code target}, or (null) to the original owner: now when they can take it, else as PENDING.
     * Returns the copy, or null when there is no such copy.
     */
    public static TitanSpearLedger.Copy reissue(MinecraftServer server, boolean limited, int n, ServerPlayer target, String by) {
        TitanSpearLedger ledger = TitanSpearLedger.get(server);
        TitanSpearLedger.Copy c = ledger.copy(limited, n);
        if (c == null) return null;
        ledger.rotate(limited, n);
        UUID to = target != null ? target.getUUID() : c.owner();
        c.setDeliverTo(to);
        c.setState(TitanSpearLedger.State.PENDING);
        c.setDeliverAfter(server.overworld().getGameTime());
        c.cloneSeen(false);
        ledger.setDirty();
        saveNow(server);
        String toName = target != null ? target.getGameProfile().getName() : c.ownerName();
        WakingWorld.LOGGER.info("titan spear {} reissued by {} to {}", c.label(), by, toName);
        ServerPlayer p = target != null ? target : server.getPlayerList().getPlayer(to);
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
     * A thrown spear comes home (plan 2.3): the token is rotated on the way, and the very same stack goes into the
     * remembered slot if that is empty, else into any free slot. Hands full, it drops at the player's feet through
     * {@link #dropProtected}, with the action-bar line. A player who is dead or gone gets it at their feet too:
     * nothing given to a dead player survives the respawn. True when it is in the inventory.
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
     * Drops a spear as a protected item (plan 2.9): it cannot burn, blow up or despawn, only {@code owner} may pick
     * it up (null: anybody), and it lands on {@link #safeGround}. Over a column with no ground at all it floats in
     * place, so it can never fall out of the world in a loop. The item entity takes the very same stack.
     */
    public static ItemEntity dropProtected(ServerLevel level, Vec3 pos, ItemStack stack, UUID owner) {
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
