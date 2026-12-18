package me.lovkar.wakingworld.titanspear;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The record of every Titan's Void Spear ever claimed in this world (plan 2.5): how "at most 5" and "one per
 * player" are remembered. It lives in the overworld's storage whatever dimension the Titan died in, and it is
 * saved at once on every change that matters (see {@link TitanSpears#saveNow}).
 *
 * <ul>
 *   <li>Two counters: limited copies (I/5 to V/5) and free ones (Copy I, Copy II ...) are numbered apart, so a
 *       singleplayer world moved to a server still numbers its first limited copy I/5. A number is never
 *       reused, and the limited count never goes down - a lost copy keeps its number (plan 2.8).</li>
 *   <li>Each copy has a token that is drawn anew on every move (decision, delivery, reissue, throw, catch); a
 *       stack with an older token is stale.</li>
 *   <li>{@code decidedTitans}: every Titan already decided, by its entity UUID, saved with the copy it gave, so a
 *       Titan is decided once even across a crash or a chunk unload.</li>
 *   <li>Round 2 (plan 2 section 7): each copy also keeps its holder (who it is bound to, which a hand-over changes;
 *       the owner stays the engraving), awakening levels on their way, the last full stack (the snapshot a returning
 *       spear is rebuilt from), where it lies when it lies on the ground, and its last 16 hand-overs.</li>
 * </ul>
 */
public final class TitanSpearLedger extends SavedData {
    public static final String NAME = "wakingworld_titan_spears";
    public static final Factory<TitanSpearLedger> FACTORY = new Factory<>(TitanSpearLedger::new, TitanSpearLedger::load, null);

    private static final SecureRandom TOKENS = new SecureRandom();

    public enum State {
        PENDING, DELIVERED, LOST;

        static State parse(String s) {
            for (State v : values()) if (v.name().equals(s)) return v;
            return DELIVERED;
        }
    }

    /** What a PENDING copy is waiting for: its first delivery after a claim, or a return to its holder (no ceremony). */
    public enum PendingKind {
        CLAIM, RETURN;

        static PendingKind parse(String s) {
            for (PendingKind v : values()) if (v.name().equals(s)) return v;
            return CLAIM;
        }
    }

    /** A copy's key: which counter, which number. */
    public record Key(boolean limited, int n) {
    }

    /** One hand-over of a copy (plan 2 section 9.2): from whom, to whom, for how much Ink, and when (game time and world day). */
    public record Transfer(UUID fromId, String fromName, UUID toId, String toName, long price, long gameTime, long day) {
        public Transfer {
            fromName = fromName == null ? "" : fromName;
            toName = toName == null ? "" : toName;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (fromId != null) t.putUUID("From", fromId);
            t.putString("FromName", fromName);
            if (toId != null) t.putUUID("To", toId);
            t.putString("ToName", toName);
            t.putLong("Price", price);
            t.putLong("Time", gameTime);
            t.putLong("Day", day);
            return t;
        }

        static Transfer load(CompoundTag t) {
            return new Transfer(t.hasUUID("From") ? t.getUUID("From") : null, t.getString("FromName"), t.hasUUID("To") ? t.getUUID("To") : null,
                    t.getString("ToName"), t.getLong("Price"), t.getLong("Time"), t.getLong("Day"));
        }
    }

    /** How many hand-overs a copy remembers. */
    public static final int TRANSFERS_KEPT = 16;

    /**
     * One sigil or relic bound to a copy (sigil plan 6, round 3 plan 3.7): when (game time), what (0-5 an element; 6 the Void Sigil, 7 the
     * Heart of the End) and whose spear it was then.
     */
    public record SigEntry(long time, int element, UUID holder) {
        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("Time", time);
            t.putInt("El", element);
            if (holder != null) t.putUUID("Holder", holder);
            return t;
        }

        static SigEntry load(CompoundTag t) {
            return new SigEntry(t.getLong("Time"), t.getInt("El"), t.hasUUID("Holder") ? t.getUUID("Holder") : null);
        }
    }

    /** How many sigil bindings a copy remembers. */
    public static final int SIG_LOG_KEPT = 16;

    /** The relics a copy can carry (round 3 plan 3.7), one bit each: the Void Sigil (overcharge) and the Heart of the End. */
    public static final int RELIC_VOID = 1, RELIC_HEART = 2, RELIC_MASK = RELIC_VOID | RELIC_HEART;
    /**
     * The codecs of the stack's relic mirror ({@code WakingComponents.TITAN_SPEAR_RELICS}): kept here, where the headless check can load
     * them. A plain int, so a bad value never voids the stack; the ledger masks what it reads.
     */
    public static final Codec<Integer> RELICS_CODEC = Codec.INT;
    public static final StreamCodec<ByteBuf, Integer> RELICS_STREAM_CODEC = ByteBufCodecs.VAR_INT;

    /** One copy of the spear, as the ledger knows it. */
    public static final class Copy {
        private final boolean limited;
        private final int n;
        private final int cap;
        private final UUID owner;
        private final String ownerName;
        private final long claimedGameTime;
        private final long claimedDay;
        private long token;
        private State state;
        private long deliverAfter;
        /**
         * Who the copy is bound to (plan 2 section 7): the claimer at first, then whoever it was handed over or reissued to. A
         * PENDING copy goes to this player, only this player picks it up from the ground, and it slips out of anybody else's
         * inventory back to them.
         */
        private UUID holder;
        private String holderName;
        private PendingKind pendingKind = PendingKind.CLAIM;
        /** Awakening levels a Titan's death has queued: they land at {@link #levelAfter} (game time). */
        private int pendingLevels;
        private long levelAfter;
        /** The last full stack without its mark, state and power (enchantments, name, ability, cooldowns); null until first seen. */
        private CompoundTag snapshot;
        /** Where the spear lies on the ground (a lying entity), or null when it does not. */
        private BlockPos lyingPos;
        private String lyingDim = "";
        private long lyingSince;
        private final List<Transfer> transfers = new ArrayList<>();
        /** The game time of the last hand-over, 0 for none. */
        private long lastTransfer;
        private UUID lastSeenHolder;
        private String lastSeenName = "";
        private long lastSeenTime;
        private BlockPos lostPos;
        private String lostDim = "";
        private long lostTime;
        /** The scan found this number in two places at once (plan 2.10): a clone was made. {@code list} shows a "!". */
        private boolean cloneSeen;
        /** The Awakening level, 1-4 (plan 2 section 2.2): every copy starts at I. A ledger written before round 2 reads as I. */
        private int level = 1;
        /** The unlock mask, one bit per {@link Ability}: the truth the server checks, whatever a stack says. */
        private int unlocked = Ability.maskForLevel(1);
        /** The elements socketed for good (6 bits) and which ability each is on (18 bits): the truth, whatever a stack's mirror says. */
        private int sigSocketed;
        private int sigAssign;
        /** The last {@link #SIG_LOG_KEPT} bindings, oldest first. */
        private final List<SigEntry> sigLog = new ArrayList<>();
        /**
         * The relics bound for good ({@link #RELIC_VOID}, {@link #RELIC_HEART}): kept apart from the sigils, so no sigil change can reset
         * them. Written only by {@link TitanSpearLedger#setRelics}.
         */
        private int relics;

        Copy(boolean limited, int n, int cap, UUID owner, String ownerName, long claimedGameTime, long claimedDay, long token,
             State state, long deliverAfter, UUID holder, String holderName) {
            this.limited = limited;
            this.n = n;
            this.cap = cap;
            this.owner = owner;
            this.ownerName = ownerName == null ? "" : ownerName;
            this.claimedGameTime = claimedGameTime;
            this.claimedDay = claimedDay;
            this.token = token;
            this.state = state;
            this.deliverAfter = deliverAfter;
            this.holder = holder == null ? owner : holder;
            this.holderName = holderName != null ? holderName : this.holder.equals(owner) ? this.ownerName : "";
        }

        public boolean limited() {
            return limited;
        }

        public int n() {
            return n;
        }

        public Key key() {
            return new Key(limited, n);
        }

        /** {@code spearMaxCopies} at the claim for a limited copy, 0 for a free one. */
        public int cap() {
            return cap;
        }

        public UUID owner() {
            return owner;
        }

        public String ownerName() {
            return ownerName;
        }

        public long claimedGameTime() {
            return claimedGameTime;
        }

        public long claimedDay() {
            return claimedDay;
        }

        /** The current token: a stack of this copy works only with this one. */
        public long token() {
            return token;
        }

        public State state() {
            return state;
        }

        public long deliverAfter() {
            return deliverAfter;
        }

        /** Who the copy is bound to. */
        public UUID holder() {
            return holder;
        }

        public String holderName() {
            return holderName;
        }

        /** Who a PENDING copy goes to: its holder (the round-1 name). */
        public UUID deliverTo() {
            return holder;
        }

        public PendingKind pendingKind() {
            return pendingKind;
        }

        public int pendingLevels() {
            return pendingLevels;
        }

        /** The game time the pending levels land at (meaningful while {@link #pendingLevels} is above 0). */
        public long levelAfter() {
            return levelAfter;
        }

        /** The level once the pending ones have landed: {@code min(IV, level + pending)}. */
        public int effectiveLevel() {
            return Math.min(Ability.MAX_LEVEL, level + pendingLevels);
        }

        /** The last full stack (a copy of it, safe to change), or null. */
        public CompoundTag snapshot() {
            return snapshot == null ? null : snapshot.copy();
        }

        public BlockPos lyingPos() {
            return lyingPos;
        }

        public String lyingDim() {
            return lyingDim;
        }

        public long lyingSince() {
            return lyingSince;
        }

        /** Whether the copy lies on the ground as a lying spear (as far as the ledger knows). */
        public boolean lying() {
            return lyingPos != null;
        }

        /** The last {@link #TRANSFERS_KEPT} hand-overs, oldest first. */
        public List<Transfer> transfers() {
            return Collections.unmodifiableList(transfers);
        }

        /** The game time of the last hand-over, 0 for none. */
        public long lastTransfer() {
            return lastTransfer;
        }

        public UUID lastSeenHolder() {
            return lastSeenHolder;
        }

        public String lastSeenName() {
            return lastSeenName;
        }

        public long lastSeenTime() {
            return lastSeenTime;
        }

        public BlockPos lostPos() {
            return lostPos;
        }

        public String lostDim() {
            return lostDim;
        }

        public long lostTime() {
            return lostTime;
        }

        public boolean cloneSeen() {
            return cloneSeen;
        }

        /** The Awakening level, 1-4. */
        public int level() {
            return level;
        }

        /** The unlock mask: bit i is {@code Ability.byIndex(i)}. */
        public int unlocked() {
            return unlocked;
        }

        /** What the copy carries: the socketed elements and where each is assigned. */
        public SpearSigils sigils() {
            return new SpearSigils(sigSocketed, sigAssign);
        }

        /** The socketed mask (6 bits). */
        public int sigSocketed() {
            return sigSocketed;
        }

        /** The assignment (18 bits). */
        public int sigAssign() {
            return sigAssign;
        }

        /** The last bindings, oldest first. */
        public List<SigEntry> sigLog() {
            return Collections.unmodifiableList(sigLog);
        }

        /** The relics bound to the copy: bit 0 the Void Sigil, bit 1 the Heart of the End. */
        public int relics() {
            return relics;
        }

        void setRelics(int relics) {
            this.relics = relics & RELIC_MASK;
        }

        void setSigils(SpearSigils s) {
            this.sigSocketed = s.socketed();
            this.sigAssign = s.assign();
        }

        void logSigil(SigEntry e) {
            sigLog.add(e);
            while (sigLog.size() > SIG_LOG_KEPT) sigLog.remove(0);
        }

        /** Drops assignments the unlock mask no longer allows (an operator lowered the level, or a file was corrupt). */
        private void sanitizeSigils() {
            setSigils(sigils().sanitize(unlocked));
        }

        /** Sets the Awakening level (clamped 1-4) and its standard unlock mask; assignments on abilities now locked are dropped. */
        void setLevel(int level) {
            this.level = Math.max(1, Math.min(Ability.MAX_LEVEL, level));
            this.unlocked = Ability.maskForLevel(this.level);
            sanitizeSigils();
        }

        /** "I/5" or "VII". */
        public String label() {
            return SpearMark.label(n, cap, limited);
        }

        /** The mark a stack of this copy carries now. */
        public SpearMark mark() {
            return new SpearMark(n, cap, limited, owner, ownerName, token);
        }

        void setState(State state) {
            this.state = state;
        }

        void setDeliverAfter(long deliverAfter) {
            this.deliverAfter = deliverAfter;
        }

        void setHolder(UUID holder, String name) {
            this.holder = holder == null ? owner : holder;
            this.holderName = name == null ? "" : name;
        }

        void clearLying() {
            this.lyingPos = null;
            this.lyingDim = "";
            this.lyingSince = 0L;
        }

        void seen(UUID holder, String name, long time) {
            this.lastSeenHolder = holder;
            this.lastSeenName = name == null ? "" : name;
            this.lastSeenTime = time;
        }

        void cloneSeen(boolean cloneSeen) {
            this.cloneSeen = cloneSeen;
        }

        void lost(BlockPos pos, String dim, long time) {
            this.lostPos = pos == null ? null : pos.immutable();
            this.lostDim = dim == null ? "" : dim;
            this.lostTime = time;
        }

        /** Every field by name, in a fixed order: what a restart must bring back unchanged. */
        public Map<String, Object> fields() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("limited", limited);
            m.put("n", n);
            m.put("cap", cap);
            m.put("owner", owner);
            m.put("ownerName", ownerName);
            m.put("token", token);
            m.put("claimedGameTime", claimedGameTime);
            m.put("claimedDay", claimedDay);
            m.put("state", state);
            m.put("deliverAfter", deliverAfter);
            m.put("holder", holder);
            m.put("holderName", holderName);
            m.put("pendingKind", pendingKind);
            m.put("lastSeenHolder", lastSeenHolder);
            m.put("lastSeenName", lastSeenName);
            m.put("lastSeenTime", lastSeenTime);
            m.put("lostPos", lostPos);
            m.put("lostDim", lostDim);
            m.put("lostTime", lostTime);
            m.put("cloneSeen", cloneSeen);
            m.put("level", level);
            m.put("unlocked", unlocked);
            m.put("pendingLevels", pendingLevels);
            m.put("levelAfter", levelAfter);
            m.put("snapshot", snapshot);
            m.put("lyingPos", lyingPos);
            m.put("lyingDim", lyingDim);
            m.put("lyingSince", lyingSince);
            m.put("transfers", List.copyOf(transfers));
            m.put("lastTransfer", lastTransfer);
            m.put("sigSocketed", sigSocketed);
            m.put("sigAssign", sigAssign);
            m.put("sigLog", List.copyOf(sigLog));
            m.put("relics", relics);
            return m;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putBoolean("Limited", limited);
            t.putInt("N", n);
            t.putInt("Cap", cap);
            t.putUUID("Owner", owner);
            t.putString("OwnerName", ownerName);
            t.putLong("Token", token);
            t.putLong("ClaimedTime", claimedGameTime);
            t.putLong("ClaimedDay", claimedDay);
            t.putString("State", state.name());
            t.putLong("DeliverAfter", deliverAfter);
            t.putUUID("Holder", holder);
            t.putString("HolderName", holderName);
            if (pendingKind != PendingKind.CLAIM) t.putString("PendingKind", pendingKind.name());
            if (lastSeenHolder != null) t.putUUID("LastSeen", lastSeenHolder);
            t.putString("LastSeenName", lastSeenName);
            t.putLong("LastSeenTime", lastSeenTime);
            if (lostPos != null) t.putLong("LostPos", lostPos.asLong());
            t.putString("LostDim", lostDim);
            t.putLong("LostTime", lostTime);
            if (cloneSeen) t.putBoolean("CloneSeen", true);
            t.putInt("Level", level);
            t.putInt("Unlocked", unlocked);
            if (pendingLevels > 0) {
                t.putInt("PendingLevels", pendingLevels);
                t.putLong("LevelAfter", levelAfter);
            }
            if (snapshot != null) t.put("Snapshot", snapshot.copy());
            if (lyingPos != null) {
                t.putLong("LyingPos", lyingPos.asLong());
                t.putString("LyingDim", lyingDim);
                t.putLong("LyingSince", lyingSince);
            }
            if (!transfers.isEmpty()) {
                ListTag list = new ListTag();
                for (Transfer x : transfers) list.add(x.save());
                t.put("Transfers", list);
            }
            if (lastTransfer != 0L) t.putLong("LastTransfer", lastTransfer);
            if (sigSocketed != 0) t.putInt("SigMask", sigSocketed);
            if (sigAssign != 0) t.putInt("SigAssign", sigAssign);
            if (!sigLog.isEmpty()) {
                ListTag list = new ListTag();
                for (SigEntry x : sigLog) list.add(x.save());
                t.put("SigLog", list);
            }
            if (relics != 0) t.putInt("Relics", relics);
            return t;
        }

        /**
         * Reads a copy back. A round-1 copy (no {@code Holder}) migrates: its holder is {@code DeliverTo}, else the owner; a
         * PENDING one waits for its claim delivery; it has no snapshot and does not lie anywhere.
         */
        static Copy load(CompoundTag t) {
            if (!t.hasUUID("Owner")) return null;
            UUID owner = t.getUUID("Owner");
            String ownerName = t.getString("OwnerName");
            UUID holder = t.hasUUID("Holder") ? t.getUUID("Holder") : t.hasUUID("DeliverTo") ? t.getUUID("DeliverTo") : owner;
            String holderName = t.contains("HolderName", Tag.TAG_STRING) ? t.getString("HolderName") : null;
            if (holderName == null && !holder.equals(owner)) {
                holderName = t.hasUUID("LastSeen") && holder.equals(t.getUUID("LastSeen")) ? t.getString("LastSeenName") : "";
            }
            Copy c = new Copy(t.getBoolean("Limited"), t.getInt("N"), t.getInt("Cap"), owner, ownerName,
                    t.getLong("ClaimedTime"), t.getLong("ClaimedDay"), t.getLong("Token"), State.parse(t.getString("State")),
                    t.getLong("DeliverAfter"), holder, holderName);
            c.pendingKind = PendingKind.parse(t.getString("PendingKind"));
            if (t.hasUUID("LastSeen")) c.lastSeenHolder = t.getUUID("LastSeen");
            c.lastSeenName = t.getString("LastSeenName");
            c.lastSeenTime = t.getLong("LastSeenTime");
            if (t.contains("LostPos", Tag.TAG_LONG)) c.lostPos = BlockPos.of(t.getLong("LostPos"));
            c.lostDim = t.getString("LostDim");
            c.lostTime = t.getLong("LostTime");
            c.cloneSeen = t.getBoolean("CloneSeen");
            if (t.contains("Level", Tag.TAG_INT)) {
                c.level = Math.max(1, Math.min(Ability.MAX_LEVEL, t.getInt("Level")));
                c.unlocked = t.contains("Unlocked", Tag.TAG_INT) ? t.getInt("Unlocked") & Ability.fullMask() : Ability.maskForLevel(c.level);
            }
            c.pendingLevels = Math.max(0, Math.min(Ability.MAX_LEVEL, t.getInt("PendingLevels")));
            c.levelAfter = t.getLong("LevelAfter");
            if (t.contains("Snapshot", Tag.TAG_COMPOUND)) c.snapshot = t.getCompound("Snapshot").copy();
            if (t.contains("LyingPos", Tag.TAG_LONG)) {
                c.lyingPos = BlockPos.of(t.getLong("LyingPos"));
                c.lyingDim = t.getString("LyingDim");
                c.lyingSince = t.getLong("LyingSince");
            }
            ListTag list = t.getList("Transfers", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) c.transfers.add(Transfer.load(list.getCompound(i)));
            while (c.transfers.size() > TRANSFERS_KEPT) c.transfers.remove(0);
            c.lastTransfer = t.getLong("LastTransfer");
            // sigils (sigil plan 6): tolerant of a file without them (a ledger from before), then brought back to the rules
            c.setSigils(new SpearSigils(t.getInt("SigMask"), t.getInt("SigAssign")));
            ListTag sigs = t.getList("SigLog", Tag.TAG_COMPOUND);
            for (int i = 0; i < sigs.size(); i++) c.sigLog.add(SigEntry.load(sigs.getCompound(i)));
            while (c.sigLog.size() > SIG_LOG_KEPT) c.sigLog.remove(0);
            c.sanitizeSigils();
            c.relics = t.getInt("Relics") & RELIC_MASK;                          // a ledger from before round 3 has none
            return c;
        }
    }

    /** The next limited copy's number (1..cap); the count of limited copies is this minus one. */
    private int limitedNext = 1;
    /** The next free copy's number (1..unbounded). */
    private int freeNext = 1;
    private final Map<Key, Copy> copies = new LinkedHashMap<>();
    private final Set<UUID> decidedTitans = new LinkedHashSet<>();

    /** An empty ledger. The world's own comes from {@link #get}; a new one on its own is only for tests. */
    public TitanSpearLedger() {
    }

    /** The world's ledger, always in the overworld's storage (the Titan dies in the End; storage is per dimension). */
    public static TitanSpearLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** Limited copies ever issued. Never goes down. */
    public int count() {
        return limitedNext - 1;
    }

    public int limitedNext() {
        return limitedNext;
    }

    public int freeNext() {
        return freeNext;
    }

    public Copy copy(boolean limited, int n) {
        return copies.get(new Key(limited, n));
    }

    /** Every copy, in the order they were claimed (a snapshot: safe to change the ledger while walking it). */
    public List<Copy> copies() {
        return List.copyOf(copies.values());
    }

    public Set<UUID> decidedTitans() {
        return Collections.unmodifiableSet(decidedTitans);
    }

    public boolean isDecided(UUID titan) {
        return decidedTitans.contains(titan);
    }

    /** Remembers a Titan as decided. False when it already was (then nothing may be awarded for it again). */
    public boolean markDecided(UUID titan) {
        if (!decidedTitans.add(titan)) return false;
        setDirty();
        return true;
    }

    /** {@link #holdsLimited}: the round-1 name. */
    public boolean hasLimitedCopy(UUID player) {
        return holdsLimited(player);
    }

    /**
     * Whether a player holds a limited copy in any state (pending, delivered or lost): one per player (plan 2.4). Holding
     * is what counts since round 2, not having claimed one: a copy handed over counts for its new holder.
     */
    public boolean holdsLimited(UUID player) {
        for (Copy c : copies.values()) if (c.limited && c.holder.equals(player)) return true;
        return false;
    }

    /** The copies a player holds in one counter, in any state, in claim order. */
    public List<Copy> heldBy(UUID player, boolean limited) {
        List<Copy> out = new ArrayList<>();
        for (Copy c : copies.values()) if (c.limited == limited && c.holder.equals(player)) out.add(c);
        return out;
    }

    public boolean hasPending() {
        for (Copy c : copies.values()) if (c.state == State.PENDING) return true;
        return false;
    }

    /** Whether the delivery pass has anything to do: a PENDING copy or a queued awakening. */
    public boolean hasWork() {
        for (Copy c : copies.values()) if (c.state == State.PENDING || c.pendingLevels > 0) return true;
        return false;
    }

    /**
     * Records a new copy, PENDING, with the next number on its counter and a fresh token.
     *
     * @param cap {@code spearMaxCopies} now, for a limited copy (0 for a free one)
     */
    public Copy claim(boolean limited, UUID owner, String ownerName, int cap, long gameTime, long day, long deliverAfter) {
        int n = limited ? limitedNext++ : freeNext++;
        Copy c = new Copy(limited, n, limited ? cap : 0, owner, ownerName, gameTime, day, newToken(0L), State.PENDING, deliverAfter, owner, ownerName);
        c.pendingKind = PendingKind.CLAIM;
        copies.put(c.key(), c);
        setDirty();
        return c;
    }

    /**
     * Draws a new token for a copy: every stack that still carries the old one is stale from now on. Returns the new
     * token (0 when there is no such copy). The caller writes it into the stack that moves and saves at once.
     */
    public long rotate(boolean limited, int n) {
        Copy c = copy(limited, n);
        if (c == null) return 0L;
        c.token = newToken(c.token);
        c.clearLying();                                                       // whatever lay on the ground is stale now
        setDirty();
        return c.token;
    }

    /** A copy was seen with a holder (delivery, catch, the scan): a LOST copy is back, DELIVERED. */
    public void markSeen(Copy c, UUID holder, String name, long time) {
        c.seen(holder, name, time);
        if (c.state == State.LOST) c.state = State.DELIVERED;
        setDirty();
    }

    /** A copy left the world for good as far as the mod can tell (plan 2.9): LOST, with where and when. */
    public void markLost(Copy c, BlockPos pos, String dim, long time) {
        c.state = State.LOST;
        c.lost(pos, dim, time);
        c.clearLying();
        setDirty();
    }

    /**
     * Queues one Awakening level (a Titan's death, or the operator's {@code awaken}) to land at {@code levelAfter}. False, and
     * nothing changes, when the copy is already at IV with what is pending.
     */
    public boolean queueLevel(Copy c, long levelAfter) {
        if (c.effectiveLevel() >= Ability.MAX_LEVEL) return false;
        c.pendingLevels++;
        c.levelAfter = levelAfter;
        setDirty();
        return true;
    }

    /**
     * Lands the pending levels: the level rises (at most IV), the new abilities unlock (earlier unlocks stay), nothing is
     * pending any more. Returns how many levels it rose.
     */
    public int applyPending(Copy c) {
        int before = c.level;
        c.level = Math.min(Ability.MAX_LEVEL, c.level + c.pendingLevels);
        c.unlocked = (c.unlocked | Ability.maskForLevel(c.level)) & Ability.fullMask();
        c.pendingLevels = 0;
        c.levelAfter = 0L;
        setDirty();
        return c.level - before;
    }

    /** The copy is bound to someone else now (a hand-over, a reissue). */
    public void setHolder(Copy c, UUID holder, String name) {
        c.setHolder(holder, name);
        setDirty();
    }

    /**
     * A PENDING copy waiting for {@code kind}: its claim delivery, or its return to the holder. The caller has rotated the token
     * and saves at once.
     */
    public void setPending(Copy c, PendingKind kind, long deliverAfter) {
        c.state = State.PENDING;
        c.pendingKind = kind;
        c.deliverAfter = deliverAfter;
        setDirty();
    }

    /** The copy lies on the ground here (a lying spear, plan 2 section 8.1). A copy lying in the world is delivered, not lost. */
    public void markLying(Copy c, BlockPos pos, String dim, long since) {
        c.lyingPos = pos.immutable();
        c.lyingDim = dim == null ? "" : dim;
        c.lyingSince = since;
        if (c.state != State.DELIVERED) c.state = State.DELIVERED;
        setDirty();
    }

    /** The copy no longer lies anywhere (it was picked up, it flies home). */
    public void clearLying(Copy c) {
        if (c.lyingPos == null) return;
        c.clearLying();
        setDirty();
    }

    /** Keeps the last full stack (without its mark, state and power). Dirty only when it changed. */
    public void setSnapshot(Copy c, CompoundTag snapshot) {
        if (java.util.Objects.equals(c.snapshot, snapshot)) return;
        c.snapshot = snapshot == null ? null : snapshot.copy();
        setDirty();
    }

    /** Writes a hand-over down: the last {@link #TRANSFERS_KEPT} are kept, and its time is the copy's last transfer. */
    public void addTransfer(Copy c, Transfer t) {
        c.transfers.add(t);
        while (c.transfers.size() > TRANSFERS_KEPT) c.transfers.remove(0);
        c.lastTransfer = t.gameTime();
        setDirty();
    }

    /** An operator (or, later, a Titan win) sets a copy's Awakening level: its unlocks follow. Saved by the caller. */
    public void setLevel(Copy c, int level) {
        c.setLevel(level);
        setDirty();
    }

    /** Writes what a copy carries (a socketed element, a move). Saved by the caller. */
    public void setSigils(Copy c, SpearSigils sigils) {
        c.setSigils(sigils.sanitize(c.unlocked));
        setDirty();
    }

    /**
     * Writes the relics a copy carries (round 3 plan 3.7; {@code TitanSpears.bindRelic} is its one caller). Only the two relic bits are
     * kept. Saved by the caller.
     */
    public void setRelics(Copy c, int relics) {
        c.setRelics(relics);
        setDirty();
    }

    /** Remembers one binding in the copy's log. Saved by the caller. */
    public void logSigil(Copy c, long time, int element, UUID holder) {
        c.logSigil(new SigEntry(time, element, holder));
        setDirty();
    }

    /** Takes the last binding out of the copy's log again (a binding whose ledger write failed did not happen). */
    public void unlogLastSigil(Copy c) {
        if (!c.sigLog.isEmpty()) c.sigLog.remove(c.sigLog.size() - 1);
        setDirty();
    }

    /** The scan found a copy in two places at once (plan 2.10): remembered, for {@code list}. */
    public void markClone(Copy c) {
        c.cloneSeen(true);
        setDirty();
    }

    private static long newToken(long old) {
        long t;
        do {
            t = TOKENS.nextLong();
        } while (t == 0L || t == old);
        return t;
    }

    public static TitanSpearLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        TitanSpearLedger l = new TitanSpearLedger();
        ListTag list = tag.getList("Copies", Tag.TAG_COMPOUND);
        int maxLimited = 0, maxFree = 0;
        for (int i = 0; i < list.size(); i++) {
            Copy c = Copy.load(list.getCompound(i));
            if (c == null) continue;
            l.copies.put(c.key(), c);
            if (c.limited) maxLimited = Math.max(maxLimited, c.n);
            else maxFree = Math.max(maxFree, c.n);
        }
        // a number is never handed out twice, whatever the counters in the file say
        l.limitedNext = Math.max(Math.max(1, tag.getInt("LimitedNext")), maxLimited + 1);
        l.freeNext = Math.max(Math.max(1, tag.getInt("FreeNext")), maxFree + 1);
        ListTag decided = tag.getList("Decided", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < decided.size(); i++) l.decidedTitans.add(NbtUtils.loadUUID(decided.get(i)));
        return l;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("LimitedNext", limitedNext);
        tag.putInt("FreeNext", freeNext);
        ListTag list = new ListTag();
        for (Copy c : copies.values()) list.add(c.save());
        tag.put("Copies", list);
        ListTag decided = new ListTag();
        for (UUID id : decidedTitans) decided.add(NbtUtils.createUUID(id));
        tag.put("Decided", decided);
        return tag;
    }

    /** Both counters, the decided Titans and every copy, for comparing two ledgers field by field. */
    public Map<String, Object> fields() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("limitedNext", limitedNext);
        m.put("freeNext", freeNext);
        m.put("decidedTitans", new ArrayList<>(decidedTitans));
        for (Copy c : copies.values()) m.put("copy " + (c.limited ? "limited " : "free ") + c.n, c.fields());
        return m;
    }
}
