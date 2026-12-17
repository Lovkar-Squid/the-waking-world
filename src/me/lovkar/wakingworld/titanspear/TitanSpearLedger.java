package me.lovkar.wakingworld.titanspear;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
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

    /** A copy's key: which counter, which number. */
    public record Key(boolean limited, int n) {
    }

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
        /** Who a PENDING copy goes to: the claimer, or the player an operator reissued it to. */
        private UUID deliverTo;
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

        Copy(boolean limited, int n, int cap, UUID owner, String ownerName, long claimedGameTime, long claimedDay, long token,
             State state, long deliverAfter, UUID deliverTo) {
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
            this.deliverTo = deliverTo == null ? owner : deliverTo;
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

        public UUID deliverTo() {
            return deliverTo;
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

        /** Sets the Awakening level (clamped 1-4) and its standard unlock mask. */
        void setLevel(int level) {
            this.level = Math.max(1, Math.min(Ability.MAX_LEVEL, level));
            this.unlocked = Ability.maskForLevel(this.level);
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

        void setDeliverTo(UUID deliverTo) {
            this.deliverTo = deliverTo;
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
            m.put("deliverTo", deliverTo);
            m.put("lastSeenHolder", lastSeenHolder);
            m.put("lastSeenName", lastSeenName);
            m.put("lastSeenTime", lastSeenTime);
            m.put("lostPos", lostPos);
            m.put("lostDim", lostDim);
            m.put("lostTime", lostTime);
            m.put("cloneSeen", cloneSeen);
            m.put("level", level);
            m.put("unlocked", unlocked);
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
            t.putUUID("DeliverTo", deliverTo);
            if (lastSeenHolder != null) t.putUUID("LastSeen", lastSeenHolder);
            t.putString("LastSeenName", lastSeenName);
            t.putLong("LastSeenTime", lastSeenTime);
            if (lostPos != null) t.putLong("LostPos", lostPos.asLong());
            t.putString("LostDim", lostDim);
            t.putLong("LostTime", lostTime);
            if (cloneSeen) t.putBoolean("CloneSeen", true);
            t.putInt("Level", level);
            t.putInt("Unlocked", unlocked);
            return t;
        }

        static Copy load(CompoundTag t) {
            if (!t.hasUUID("Owner")) return null;
            UUID owner = t.getUUID("Owner");
            Copy c = new Copy(t.getBoolean("Limited"), t.getInt("N"), t.getInt("Cap"), owner, t.getString("OwnerName"),
                    t.getLong("ClaimedTime"), t.getLong("ClaimedDay"), t.getLong("Token"), State.parse(t.getString("State")),
                    t.getLong("DeliverAfter"), t.hasUUID("DeliverTo") ? t.getUUID("DeliverTo") : owner);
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

    /** Whether a player ever claimed a limited copy (one per player, plan 2.4). Free copies do not count here. */
    public boolean hasLimitedCopy(UUID player) {
        for (Copy c : copies.values()) if (c.limited && c.owner.equals(player)) return true;
        return false;
    }

    public boolean hasPending() {
        for (Copy c : copies.values()) if (c.state == State.PENDING) return true;
        return false;
    }

    /**
     * Records a new copy, PENDING, with the next number on its counter and a fresh token.
     *
     * @param cap {@code spearMaxCopies} now, for a limited copy (0 for a free one)
     */
    public Copy claim(boolean limited, UUID owner, String ownerName, int cap, long gameTime, long day, long deliverAfter) {
        int n = limited ? limitedNext++ : freeNext++;
        Copy c = new Copy(limited, n, limited ? cap : 0, owner, ownerName, gameTime, day, newToken(0L), State.PENDING, deliverAfter, owner);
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
        setDirty();
    }

    /** An operator (or, later, a Titan win) sets a copy's Awakening level: its unlocks follow. Saved by the caller. */
    public void setLevel(Copy c, int level) {
        c.setLevel(level);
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
