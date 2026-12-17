import me.lovkar.wakingworld.body.ColossusBody;
import me.lovkar.wakingworld.body.Palette;
import me.lovkar.wakingworld.body.PartDef;
import me.lovkar.wakingworld.titanspear.SpearRules.Held;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Boots the vanilla registries (no game) and builds bodies with real BlockStates - catches static-init and palette bugs. */
public class HeadlessCheck {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (String name : Palette.presetNames()) {
            Palette p = Palette.preset(name);
            String wire = p.serialize();
            Palette back = Palette.parse(wire);
            if (!back.serialize().equals(wire)) throw new IllegalStateException("round trip failed for " + name);
            ColossusBody body = ColossusBody.build(p, 7, 40);
            int cores = 0;
            for (PartDef part : body.parts)
                for (int x = 0; x < part.sx; x++) for (int y = 0; y < part.sy; y++) for (int z = 0; z < part.sz; z++) {
                    var s = part.get(x, y, z);
                    if (s != null && s.getLightEmission() > 0) cores++;
                }
            System.out.println(name + ": kind=" + p.kind + " bar=" + p.barColor() + " parts=" + body.parts.size()
                    + " cells=" + body.totalCells() + " glowing=" + cores + " key=" + Long.toHexString(body.key()));
        }
        // hit boxes: sliced boxes should be much tighter than one box per part
        ColossusBody body = ColossusBody.build(Palette.STONE, 7, 40);
        double whole = 0, sliced = 0;
        for (PartDef part : body.parts) { var b = part.box(); whole += b.getXsize() * b.getYsize() * b.getZsize(); }
        for (ColossusBody.HitBox hb : body.hitBoxes()) { var b = hb.box(); sliced += b.getXsize() * b.getYsize() * b.getZsize(); }
        System.out.println("hit boxes: " + body.hitBoxes().size() + " boxes, volume " + (int) sliced + " vs " + (int) whole
                + " for whole parts (" + Math.round(100 * sliced / whole) + "%), cells " + body.totalCells());
        // a sampled-style palette through the wire format
        Palette custom = Palette.parse("terrain|minecraft:magma_block|minecraft:magma_block|minecraft:stone*50,minecraft:dirt*30,minecraft:grass_block*10");
        System.out.println("terrain: kind=" + custom.kind + " bar=" + custom.barColor() + " -> " + custom.serialize());
        checkPoseTransform(body);
        checkPosedBody(body);
        checkShelter();
        checkSpearRules();
        checkSpearAbilities();
        System.out.println("OK");
    }

    /**
     * The Titan's Void Spear without a game (titanspear.SpearRules): the Roman numerals on the copies, where the cap
     * applies (plan 2.7), and who wins (plan 2.4). The probe tools/titanspear covers the same on a server.
     */
    private static void checkSpearRules() {
        // numerals: every number 1-3999 goes out and comes back through a parser of our own, and no two look alike
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int n = 1; n <= 3999; n++) {
            String r = me.lovkar.wakingworld.titanspear.SpearRules.roman(n);
            if (parseRoman(r) != n) throw new IllegalStateException("roman(" + n + ") = " + r + " reads back as " + parseRoman(r));
            if (!seen.add(r)) throw new IllegalStateException("roman(" + n + ") = " + r + " twice");
        }
        String[] fixed = {"I", "II", "III", "IV", "V", "IX", "XIV", "XL", "XCIX", "CDXLIV", "MCMXCIX", "MMMCMXCIX"};
        int[] fixedN = {1, 2, 3, 4, 5, 9, 14, 40, 99, 444, 1999, 3999};
        for (int i = 0; i < fixed.length; i++) {
            String r = me.lovkar.wakingworld.titanspear.SpearRules.roman(fixedN[i]);
            if (!fixed[i].equals(r)) throw new IllegalStateException("roman(" + fixedN[i] + ") = " + r + ", not " + fixed[i]);
        }
        System.out.println("spear rules: roman 1-3999 round trip, roman(4) = " + me.lovkar.wakingworld.titanspear.SpearRules.roman(4));

        // where the cap applies: the table in plan 2.7
        String[] limitOn = {"dedicated", "dedicated", "always", "always", "never", "never"};
        boolean[] dedicated = {true, false, true, false, true, false};
        boolean[] want = {true, false, true, true, false, false};
        for (int i = 0; i < limitOn.length; i++) {
            boolean got = me.lovkar.wakingworld.titanspear.SpearRules.limited(dedicated[i], limitOn[i]);
            if (got != want[i]) {
                throw new IllegalStateException("limited(" + (dedicated[i] ? "dedicated" : "integrated") + ", " + limitOn[i] + ") = " + got);
            }
        }
        System.out.println("spear rules: limited table dedicated/integrated x dedicated/always/never OK");

        // who wins (a copy held at Awakening IV is "has one": it cannot awaken further)
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), c = new java.util.UUID(0, 3);
        java.util.Map<java.util.UUID, java.util.List<Held>> none = java.util.Map.of();
        java.util.Map<java.util.UUID, java.util.List<Held>> aIV = java.util.Map.of(a, java.util.List.of(held(1, 4)));
        spearCase("top wins", java.util.List.of(spear(a, 30, 5), spear(b, 50, 9), spear(c, 20, 1)), none, true, 0, 5, true, 0.10,
                "TOP", b, 0);
        spearCase("tie goes to the earlier first hit", java.util.List.of(spear(a, 40, 9), spear(b, 40, 3)), none, true, 0, 5, true, 0.10,
                "TOP", b, 0);
        spearCase("top has one: passes to #2 at a 10% share", java.util.List.of(spear(a, 90, 1), spear(b, 10, 2)), aIV,
                true, 1, 5, true, 0.10, "PASSED", b, 0);
        spearCase("top has one: #2 at 5% is not enough", java.util.List.of(spear(a, 95, 1), spear(b, 5, 2)), aIV,
                true, 1, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("top has one: passes over #2 who has one too, to #3", java.util.List.of(spear(a, 60, 1), spear(b, 25, 2), spear(c, 15, 3)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 4))), true, 2, 5, true, 0.10, "PASSED", c, 0);
        spearCase("top has one, pass-down off", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 1, 5, false, 0.10, "NOBODY", null, 0);
        spearCase("cap reached", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), none, true, 5, 5, true, 0.10,
                "ALL_CLAIMED", null, 0);
        spearCase("unlimited: top wins although top has one at IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                false, 5, 5, true, 0.10, "TOP", a, 0);
        spearCase("no damage at all", java.util.List.of(), none, true, 0, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("no damage, but a player in the map with 0", java.util.List.of(spear(a, 0, 1)), none, true, 0, 5, true, 0.10,
                "NOBODY", null, 0);

        // the awakening (plan 2 section 7.1): a counted player's copy below IV rises instead of a new copy
        spearCase("top below IV: his copy awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(2, 1))), true, 2, 5, true, 0.10, "TOP_UPGRADE", a, 2);
        spearCase("top at IV, #2 holds none: a new copy passes to #2", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 1, 5, true, 0.10, "PASSED", b, 0);
        spearCase("top at IV, #2 below IV: #2's copy awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(3, 2))), true, 3, 5, true, 0.10, "PASSED_UPGRADE", b, 3);
        spearCase("cap reached, #2 below IV: #2's copy still awakens", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(5, 3))), true, 5, 5, true, 0.10, "PASSED_UPGRADE", b, 5);
        spearCase("cap reached, nobody below IV and #2 holds none", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)), aIV,
                true, 5, 5, true, 0.10, "ALL_CLAIMED", null, 0);
        spearCase("pass-down off, top at IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 1))), true, 2, 5, false, 0.10, "NOBODY", null, 0);
        spearCase("pass-down off, top below IV", java.util.List.of(spear(a, 70, 1), spear(b, 30, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 3))), true, 1, 5, false, 0.10, "TOP_UPGRADE", a, 1);
        spearCase("top at IV, #2 below IV but under the minimum share", java.util.List.of(spear(a, 95, 1), spear(b, 5, 2)),
                java.util.Map.of(a, java.util.List.of(held(1, 4)), b, java.util.List.of(held(2, 1))), true, 2, 5, true, 0.10, "NOBODY", null, 0);
        spearCase("unlimited: the lowest copy below IV awakens, a tie to the lowest number", java.util.List.of(spear(a, 70, 1)),
                java.util.Map.of(a, java.util.List.of(held(1, 3), held(2, 1), held(3, 1), held(4, 4))), false, 0, 5, true, 0.10, "TOP_UPGRADE", a, 2);
        spearCase("unlimited: every copy at IV, a new one", java.util.List.of(spear(a, 70, 1)),
                java.util.Map.of(a, java.util.List.of(held(1, 4), held(2, 4))), false, 0, 5, true, 0.10, "TOP", a, 0);
        Held target = me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of(held(4, 2), held(7, 1), held(3, 1)));
        if (target == null || target.n() != 3 || me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of(held(1, 4))) != null
                || me.lovkar.wakingworld.titanspear.SpearRules.upgradeTarget(java.util.List.of()) != null) {
            throw new IllegalStateException("spear rules: upgradeTarget picked " + target);
        }
        System.out.println("spear rules: upgradeTarget picks copy " + target.n() + " (lowest level, then lowest number), none at IV or empty");
    }

    /**
     * The spear's ability frame without a game (plan 2 sections 2.1, 2.2, 2.4): the ability table, the unlock masks of the four
     * Awakening levels, {@code SpearReady}'s cooldowns and lock through NBT and the wire, {@code SpearPower}'s defaults, and the
     * size of the largest {@code SpearFx} (a volley: five ids, five ticks).
     */
    private static void checkSpearAbilities() {
        me.lovkar.wakingworld.titanspear.Ability[] all = me.lovkar.wakingworld.titanspear.Ability.values();
        String[] ids = {"rift_throw", "void_dash", "shard_volley", "void_chain", "sky_slam"};
        int[] charge = {10, 6, 8, 6, 12}, seconds = {8, 6, 7, 8, 12}, awakening = {1, 1, 2, 3, 4}, accent = {0xB266FF, 0x5CE1E6, 0xE6D4FF, 0x6B2FD8, 0xB266FF};
        if (all.length != 5 || me.lovkar.wakingworld.titanspear.Ability.COUNT != 5) throw new IllegalStateException("five abilities, not " + all.length);
        for (int i = 0; i < 5; i++) {
            me.lovkar.wakingworld.titanspear.Ability a = all[i];
            if (a.index() != i || !ids[i].equals(a.id()) || a.minCharge() != charge[i] || a.defaultCooldownSeconds() != seconds[i]
                    || a.defaultCooldownTicks() != seconds[i] * 20 || a.awakening() != awakening[i] || a.accent() != accent[i]
                    || a.bit() != (1 << i) || me.lovkar.wakingworld.titanspear.Ability.byIndex(i) != a) {
                throw new IllegalStateException("ability " + i + " is not the plan's row: " + a);
            }
        }
        if (me.lovkar.wakingworld.titanspear.Ability.byIndex(-1) != null || me.lovkar.wakingworld.titanspear.Ability.byIndex(5) != null) {
            throw new IllegalStateException("byIndex answered for a number outside 0-4");
        }
        // the unlock order the owner chose: I = Rift + Dash, II + Volley, III + Chain, IV + Slam; levels outside 1-4 clamp
        int[] mask = {0b00011, 0b00111, 0b01111, 0b11111};
        for (int level = 1; level <= 4; level++) {
            if (me.lovkar.wakingworld.titanspear.Ability.maskForLevel(level) != mask[level - 1]) {
                throw new IllegalStateException("mask of Awakening " + level + " is " + me.lovkar.wakingworld.titanspear.Ability.maskForLevel(level));
            }
        }
        if (me.lovkar.wakingworld.titanspear.Ability.maskForLevel(0) != 0b00011 || me.lovkar.wakingworld.titanspear.Ability.maskForLevel(9) != 0b11111
                || me.lovkar.wakingworld.titanspear.Ability.fullMask() != 0b11111) {
            throw new IllegalStateException("the unlock masks do not clamp or the full mask is wrong");
        }
        // the next unlocked ability, wheel order, wrapping round
        var rift = me.lovkar.wakingworld.titanspear.Ability.RIFT;
        var dash = me.lovkar.wakingworld.titanspear.Ability.DASH;
        if (me.lovkar.wakingworld.titanspear.Ability.next(0b00011, rift) != dash || me.lovkar.wakingworld.titanspear.Ability.next(0b00011, dash) != rift
                || me.lovkar.wakingworld.titanspear.Ability.next(0b11111, me.lovkar.wakingworld.titanspear.Ability.SLAM) != rift
                || me.lovkar.wakingworld.titanspear.Ability.next(0b00001, rift) != rift) {
            throw new IllegalStateException("Ability.next goes the wrong way round");
        }
        System.out.println("spear abilities: table, unlock masks I-IV, next OK");

        // SpearReady: a use writes readyAt + cooldown and the 10-tick lock, and nothing else
        var ready = me.lovkar.wakingworld.titanspear.SpearReady.NONE;
        if (ready.readyAt().size() != 5 || ready.lockUntil() != 0) throw new IllegalStateException("NONE is not five zeros");
        long now = 1_000_000L;
        var used = ready.used(rift, now, 160);
        if (used.readyAt(rift) != now + 160 || used.lockUntil() != now + 10 || used.readyAt(dash) != 0) throw new IllegalStateException("used() wrote " + used);
        if (used.check(rift, now + 5) != me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY || used.check(dash, now + 5) != me.lovkar.wakingworld.titanspear.SpearReady.Check.BUSY) {
            throw new IllegalStateException("every ability waits out the global lock");
        }
        if (used.check(dash, now + 10) != me.lovkar.wakingworld.titanspear.SpearReady.Check.OK || used.check(rift, now + 10) != me.lovkar.wakingworld.titanspear.SpearReady.Check.COOLING) {
            throw new IllegalStateException("after the lock only the used ability cools");
        }
        if (used.check(rift, now + 160) != me.lovkar.wakingworld.titanspear.SpearReady.Check.OK || used.remaining(rift, now + 100) != 60 || used.remaining(rift, now + 200) != 0) {
            throw new IllegalStateException("remaining() or the end of the cooldown is wrong");
        }
        // a stamp from a clock far ahead (a spear carried from another world) is expired, not a cooldown of days
        if (ready.withReadyAt(rift, now + 1_000_000L).remaining(rift, now) != 0 || ready.withLock(now + 1_000L).lockLeft(now) != 0) {
            throw new IllegalStateException("a stamp from another clock must count as expired");
        }
        if (new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(5L, 6L, 7L, 8L, 9L, 10L, 11L), 3L).readyAt().size() != 5
                || new me.lovkar.wakingworld.titanspear.SpearReady(java.util.List.of(5L), 3L).readyAt(me.lovkar.wakingworld.titanspear.Ability.SLAM) != 0) {
            throw new IllegalStateException("a list of the wrong length must be made five long");
        }
        // through NBT and through the wire
        var nbt = me.lovkar.wakingworld.titanspear.SpearReady.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, used).getOrThrow();
        var fromNbt = me.lovkar.wakingworld.titanspear.SpearReady.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow();
        if (!used.equals(fromNbt)) throw new IllegalStateException("SpearReady lost something through NBT: " + fromNbt);
        io.netty.buffer.ByteBuf wire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.encode(wire, used);
        if (!used.equals(me.lovkar.wakingworld.titanspear.SpearReady.STREAM_CODEC.decode(wire)) || wire.isReadable()) {
            throw new IllegalStateException("SpearReady lost something on the wire");
        }
        System.out.println("spear abilities: SpearReady use, lock, clock guard, NBT and wire OK");

        // SpearPower: the two defaults of plan 2.2, and a round trip with a holder
        var marked = me.lovkar.wakingworld.titanspear.SpearPower.MARKED;
        var unmarked = me.lovkar.wakingworld.titanspear.SpearPower.UNMARKED;
        if (marked.level() != 1 || marked.unlocked() != 0b00011 || !marked.has(rift) || !marked.has(dash)
                || marked.has(me.lovkar.wakingworld.titanspear.Ability.VOLLEY)) throw new IllegalStateException("a marked spear starts at I with Rift and Dash");
        if (unmarked.level() != 4 || unmarked.unlocked() != 0b11111) throw new IllegalStateException("an unmarked spear is IV with all five");
        var holder = new me.lovkar.wakingworld.titanspear.SpearPower(3, 0b01111, java.util.Optional.of(new java.util.UUID(1, 2)), "Holder");
        var holderNbt = me.lovkar.wakingworld.titanspear.SpearPower.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, holder).getOrThrow();
        io.netty.buffer.ByteBuf powerWire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearPower.STREAM_CODEC.encode(powerWire, holder);
        if (!holder.equals(me.lovkar.wakingworld.titanspear.SpearPower.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, holderNbt).getOrThrow())
                || !holder.equals(me.lovkar.wakingworld.titanspear.SpearPower.STREAM_CODEC.decode(powerWire))) {
            throw new IllegalStateException("SpearPower lost something through NBT or the wire");
        }
        System.out.println("spear abilities: SpearPower defaults and round trips OK");

        // SpearFx: the largest volley (five target ids with the biggest entity ids, five ticks) is under 100 bytes, and reads back
        var volley = new me.lovkar.wakingworld.titanspear.SpearFx(me.lovkar.wakingworld.titanspear.SpearFx.VOLLEY, Integer.MAX_VALUE,
                new net.minecraft.world.phys.Vec3(-29999999.5, 319.25, 29999999.5), new net.minecraft.world.phys.Vec3(-29999990.25, 64.0, 29999990.75),
                new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE - 1, Integer.MAX_VALUE - 2, Integer.MAX_VALUE - 3, Integer.MAX_VALUE - 4},
                new int[]{0, 4, 8, 12, 16}, Long.MIN_VALUE + 12345L);
        io.netty.buffer.ByteBuf fxWire = io.netty.buffer.Unpooled.buffer();
        me.lovkar.wakingworld.titanspear.SpearFx.CODEC.encode(fxWire, volley);
        int size = fxWire.readableBytes();
        var back = me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(fxWire);
        if (size >= 100) throw new IllegalStateException("the largest SpearFx is " + size + " bytes, the plan allows under 100");
        if (back.kind() != volley.kind() || back.entityId() != volley.entityId() || !back.a().equals(volley.a()) || !back.b().equals(volley.b())
                || !java.util.Arrays.equals(back.ids(), volley.ids()) || !java.util.Arrays.equals(back.ticks(), volley.ticks()) || back.seed() != volley.seed()
                || fxWire.isReadable()) {
            throw new IllegalStateException("SpearFx lost something on the wire");
        }
        // a forged list longer than five is refused, and an encoder never writes one
        io.netty.buffer.ByteBuf forged = io.netty.buffer.Unpooled.buffer();
        forged.writeByte(0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(forged, 1);
        for (int i = 0; i < 6; i++) forged.writeDouble(0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(forged, 6);
        boolean refused = false;
        try {
            me.lovkar.wakingworld.titanspear.SpearFx.CODEC.decode(forged);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        if (!refused) throw new IllegalStateException("a SpearFx with six ids must be refused");
        System.out.println("spear abilities: the largest SpearFx is " + size + " bytes (limit 100), round trip and forged list OK");
    }

    private static me.lovkar.wakingworld.titanspear.SpearRules.Entry spear(java.util.UUID id, double damage, long first) {
        return new me.lovkar.wakingworld.titanspear.SpearRules.Entry(id, "p" + id.getLeastSignificantBits(), damage, first);
    }

    private static Held held(int n, int level) {
        return new Held(n, level);
    }

    private static void spearCase(String name, java.util.List<me.lovkar.wakingworld.titanspear.SpearRules.Entry> entries,
                                  java.util.Map<java.util.UUID, java.util.List<Held>> held, boolean limited, int claimed, int cap, boolean passDown,
                                  double minShare, String wantReason, java.util.UUID wantWinner, int wantN) {
        me.lovkar.wakingworld.titanspear.SpearRules.Result r = me.lovkar.wakingworld.titanspear.SpearRules.pick(
                entries, id -> held.getOrDefault(id, java.util.List.of()), limited, claimed, cap, passDown, minShare);
        java.util.UUID winner = r.winner() == null ? null : r.winner().id();
        boolean ok = r.reason().name().equals(wantReason) && java.util.Objects.equals(winner, wantWinner) && r.upgradeN() == wantN;
        String got = r.reason() + (r.winner() == null ? "" : " " + r.winner().name()) + (r.upgradeN() > 0 ? " copy " + r.upgradeN() : "");
        System.out.println("spear rules: pick " + name + ": " + got + (ok ? "" : " (wanted " + wantReason + ")"));
        if (!ok) throw new IllegalStateException("spear rules: pick " + name + " gave " + got + ", wanted " + wantReason + " " + wantWinner);
    }

    /** Reads a Roman numeral (the test's own parser, independent of SpearRules). */
    private static int parseRoman(String s) {
        int total = 0;
        for (int i = 0; i < s.length(); i++) {
            int v = romanValue(s.charAt(i));
            int next = i + 1 < s.length() ? romanValue(s.charAt(i + 1)) : 0;
            total += v < next ? -v : v;
        }
        return total;
    }

    private static int romanValue(char ch) {
        return switch (ch) {
            case 'I' -> 1;
            case 'V' -> 5;
            case 'X' -> 10;
            case 'L' -> 50;
            case 'C' -> 100;
            case 'D' -> 500;
            case 'M' -> 1000;
            default -> throw new IllegalStateException("not a Roman numeral: " + ch);
        };
    }

    /**
     * The shelter (compat.Sanctuary): every world-changing thing asks it and not Colonies directly,
     * and its arithmetic is what the config says - 0 is off, the edge is where it should be.
     */
    private static void checkShelter() {
        java.util.regex.Pattern direct = java.util.regex.Pattern.compile("Colonies[.](keepOff|keepOffLoading|claimed)[(]");
        java.util.List<String> bad = new java.util.ArrayList<>();
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(java.nio.file.Path.of("src"))) {
            for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                String path = f.toString().replace(java.io.File.separatorChar, '/');
                if (path.contains("/compat/") || path.endsWith("command/WakingCommands.java")) continue;
                java.util.List<String> lines = java.nio.file.Files.readAllLines(f);
                for (int i = 0; i < lines.size(); i++) {
                    if (direct.matcher(lines.get(i)).find()) bad.add(path + ":" + (i + 1));
                }
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("cannot read src/: " + e);
        }
        if (!bad.isEmpty()) throw new IllegalStateException("asks Colonies directly instead of Sanctuary: " + bad);

        // the circle round the spawn: 0 is off whatever the margin, r-1 in and r out, a margin grows it, -2 shrinks it
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 0, 0)) throw new IllegalStateException("radius 0 shelters");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 0, 100)) throw new IllegalStateException("radius 0 shelters with a margin");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(63, 0, 64, 0)) throw new IllegalStateException("r-1 is not inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(64, 0, 64, 0)) throw new IllegalStateException("r is inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, -64, 64, 0)) throw new IllegalStateException("r is inside (z)");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(70, 0, 64, 8)) throw new IllegalStateException("a margin does not grow it");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(62, 0, 64, -2)) throw new IllegalStateException("-2 does not shrink it");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(61, 0, 64, -2)) throw new IllegalStateException("-2 shrinks it too far");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(0, 0, 2, -2)) throw new IllegalStateException("shrunk to nothing still shelters");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inCircle(45, 45, 64, 0)) throw new IllegalStateException("a diagonal inside is out");
        if (me.lovkar.wakingworld.compat.Sanctuary.inCircle(46, 46, 64, 0)) throw new IllegalStateException("a diagonal outside is in");
        // the hub's box: edges inclusive, inflate -1 drops them, +n grows it
        int[] b = {-542, -50, -426, 72};
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-542, -50, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("box corner not inside");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-426, 72, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("far box corner not inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-543, 0, b[0], b[1], b[2], b[3], 0)) throw new IllegalStateException("past the edge is inside");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-542, 0, b[0], b[1], b[2], b[3], -1)) throw new IllegalStateException("inflate -1 keeps the edge");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-541, 0, b[0], b[1], b[2], b[3], -1)) throw new IllegalStateException("inflate -1 drops too much");
        if (!me.lovkar.wakingworld.compat.Sanctuary.inBox(-574, 104, b[0], b[1], b[2], b[3], 32)) throw new IllegalStateException("inflate 32 does not reach");
        if (me.lovkar.wakingworld.compat.Sanctuary.inBox(-575, 0, b[0], b[1], b[2], b[3], 32)) throw new IllegalStateException("inflate 32 reaches too far");
        System.out.println("shelter: no direct colony checks, arithmetic right");
    }

    /** PosedBody (matrix per part) must agree with ColossusPose.transform, and a whole-body sweep must be cheap. */
    private static void checkPosedBody(ColossusBody body) {
        java.util.Random rnd = new java.util.Random(5);
        PartDef torso = body.part(PartDef.Kind.TORSO);
        double worst = 0;
        int cells = 0;
        long best = Long.MAX_VALUE;
        for (int n = 0; n < 30; n++) {
            me.lovkar.wakingworld.body.ColossusPose pose = me.lovkar.wakingworld.body.ColossusPose.walking(rnd.nextFloat() * 40f, rnd.nextFloat(), rnd.nextFloat() * 60f, rnd.nextFloat() * 30f, body.height);
            pose.attack(1 + rnd.nextInt(10), rnd.nextFloat(), 0.4f, true);
            long t0 = System.nanoTime();
            me.lovkar.wakingworld.body.PosedBody posed = new me.lovkar.wakingworld.body.PosedBody(body, pose);
            cells = 0;
            double[] v = new double[3];
            for (PartDef part : body.parts) {
                for (int x = 0; x < part.sx; x++) for (int y = 0; y < part.sy; y++) for (int z = 0; z < part.sz; z++) {
                    if (part.get(x, y, z) == null || !part.isSurface(x, y, z)) continue;
                    v[0] = part.ox + x + 0.5; v[1] = part.oy + y + 0.5; v[2] = part.oz + z + 0.5;
                    posed.apply(part, v);
                    cells++;
                    if (n == 0) {
                        double[] w = {part.ox + x + 0.5, part.oy + y + 0.5, part.oz + z + 0.5};
                        pose.transform(w, part, torso);
                        worst = Math.max(worst, Math.abs(v[0] - w[0]) + Math.abs(v[1] - w[1]) + Math.abs(v[2] - w[2]));
                    }
                }
            }
            best = Math.min(best, System.nanoTime() - t0);
        }
        System.out.println("posed body: " + cells + " surface cells swept in " + String.format("%.3f", best / 1e6) + " ms (best of 30), matrix vs transform worst difference " + String.format("%.6f", worst));
        if (worst > 1e-6) throw new IllegalStateException("PosedBody disagrees with ColossusPose.transform");
    }

    /**
     * The hit boxes follow the animation with ColossusPose.transform; the renderer follows it with a
     * PoseStack. Replay the renderer's exact matrix chain with JOML for random poses and make sure
     * both put every part's corner in the same place.
     */
    private static void checkPoseTransform(ColossusBody body) {
        java.util.Random rnd = new java.util.Random(11);
        PartDef torso = body.part(PartDef.Kind.TORSO);
        double worst = 0;
        int checked = 0;
        for (int n = 0; n < 200; n++) {
            me.lovkar.wakingworld.body.ColossusPose pose = me.lovkar.wakingworld.body.ColossusPose.walking(
                    rnd.nextFloat() * 40f, rnd.nextFloat(), rnd.nextFloat() * 120f - 60f, rnd.nextFloat() * 60f - 20f, body.height);
            pose.attack(1 + rnd.nextInt(9), rnd.nextFloat(), 0.4f + rnd.nextFloat() * 0.3f, rnd.nextBoolean());
            for (ColossusBody.HitBox hb : body.hitBoxes()) {
                PartDef def = body.part(hb.kind());
                // the renderer's PoseStack chain (ColossusRenderer.render), body yaw left out on both sides
                org.joml.Matrix4f m = new org.joml.Matrix4f();
                boolean onTorso = def.kind != PartDef.Kind.TORSO && !def.isLeg();
                float bob = def.isLeg() ? 0f : pose.bob;
                if (torso != null && (def.kind == PartDef.Kind.TORSO || onTorso)) {
                    m.translate(torso.px, torso.py + bob, torso.pz);
                    m.rotate(new org.joml.Quaternionf().rotationY(pose.torsoYaw));
                    m.rotate(new org.joml.Quaternionf().rotationX(-pose.torsoPitch));
                    m.translate(def.px - torso.px, def.py - torso.py, def.pz - torso.pz);
                } else {
                    m.translate(def.px, def.py + bob, def.pz);
                }
                switch (def.kind) {
                    case HEAD -> {
                        m.rotate(new org.joml.Quaternionf().rotationY(-pose.headYaw));
                        m.rotate(new org.joml.Quaternionf().rotationX(-pose.headPitch));
                    }
                    case TORSO -> { }
                    case LEFT_ARM, RIGHT_ARM -> {
                        float spread = def.kind == PartDef.Kind.RIGHT_ARM ? pose.armSpread : -pose.armSpread;
                        m.rotate(new org.joml.Quaternionf().rotationZ(spread));
                        m.rotate(new org.joml.Quaternionf().rotationX(pose.limbAngle(def.kind)));
                    }
                    default -> m.rotate(new org.joml.Quaternionf().rotationX(pose.limbAngle(def.kind)));
                }
                var box = hb.box();
                for (int i = 0; i < 8; i++) {
                    double x = (i & 1) == 0 ? box.minX : box.maxX, y = (i & 2) == 0 ? box.minY : box.maxY, z = (i & 4) == 0 ? box.minZ : box.maxZ;
                    // renderer vertices are pre-translated into pivot space
                    org.joml.Vector4f r = m.transform(new org.joml.Vector4f((float) (x - def.px), (float) (y - def.py), (float) (z - def.pz), 1f));
                    double[] v = {x, y, z};
                    pose.transform(v, def, torso);
                    worst = Math.max(worst, Math.abs(v[0] - r.x) + Math.abs(v[1] - r.y) + Math.abs(v[2] - r.z));
                    checked++;
                }
            }
        }
        System.out.println("pose transform vs renderer matrices: " + checked + " corners, worst difference " + String.format("%.5f", worst));
        if (worst > 0.01) throw new IllegalStateException("hit boxes and renderer disagree about the pose");
    }
}
