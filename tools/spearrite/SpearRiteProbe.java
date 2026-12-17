package me.lovkar.wwspearrite;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.compat.HubInk;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.item.TitanSpearItem;
import me.lovkar.wakingworld.item.WakingItems;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.SpearGuard;
import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearPrice;
import me.lovkar.wakingworld.titanspear.SpearRite;
import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless check for the Titan's Void Spear, chunk W7 (the hand-over ritual and Ink, docs/PLAN-TITAN-SPEAR-2.md section 9), on the
 * dedicated rig. A spear changes hands only through {@link SpearRite}, and neither Ink nor the spear ever moves alone.
 *
 * <p>FakePlayers neither move nor tick, so the rite is driven by calling the same methods the screen, the chat buttons and the server
 * tick call, with {@link SpearRite#clockOffsetForTest} standing in for the seconds that would pass. Ink goes through
 * {@link HubInk}'s test seam (a stub of {@code Ink.pay}); when the real Lovkar Hub is on the rig ({@code -ExtraMods}, its
 * {@code settings.json} seeded with {@code "enabled": true}) the last step pays for real by reflection and the seam is put away.</p>
 * <ol>
 *   <li>a free hand-over A to B: the holder moves, the very same stack moves with a new token, A's stack is gone, level, power and
 *       enchantments stay, it is logged and written down in the ledger; a third player accepting is refused, a double accept gives one
 *       commit;</li>
 *   <li>a repeat within 600 seconds and a pending awakening are refused; a price of -1 or 100,001 is refused, and so is a priced offer
 *       without Ink;</li>
 *   <li>a price whose payment comes back NOT_ENOUGH changes nothing; one that is paid moves the Ink first and the spear right behind it;</li>
 *   <li>a receiver who holds a limited copy, or comes to hold one in the middle of the channel, is refused; a receiver 9 blocks away at
 *       tick 30 aborts; a giver who drops the spear mid-channel aborts;</li>
 *   <li>a full inventory: the spear lies at the receiver's feet; the sneak right-click; the open offer's life; a logout; another
 *       dimension; the command tree; the ledger through a save and a load; the scan does not undo a hand-over.</li>
 * </ol>
 * Prints CHECK lines, then RESULT, then stops the server; the game rules, the difficulty and the test seams are put back first.
 */
@Mod("wwspearrite")
public class SpearRiteProbe {
    private static final Logger LOG = LoggerFactory.getLogger("wwspearrite");
    private static final String TAG = "[spearrite] ";
    private static final int SX = 400, SZ = 400, FLOOR = 149;
    private static final int FORCE = 4;
    private static final AABB BIG = new AABB(SX - 60, FLOOR - 30, SZ - 60, SX + 80, FLOOR + 60, SZ + 60);
    private static final int STEP_LIMIT = 700;

    private interface Step {
        boolean run(ServerLevel level) throws Exception;
    }

    private final List<Step> steps = new ArrayList<>();
    private final List<String> names = new ArrayList<>();
    private int tick;
    private int stepIndex;
    private int stepStart;
    private int failures;

    private FakePlayer a, b, c, d, aNether;
    private TitanSpearItem item;
    private TitanSpearLedger.Copy c1;
    private Holder<Enchantment> sharpness;
    private boolean daylight, mobSpawning, fireTick, keepInventory;
    private Difficulty difficulty;

    /** What the stubbed {@code Ink.pay} was asked: who paid whom how much, in order. */
    private final List<String> payCalls = new ArrayList<>();
    private HubInk.Pay payAnswer = HubInk.Pay.OK;

    public SpearRiteProbe(final IEventBus modBus) {
        add("setup", this::setup);
        add("chunks", l -> tick - stepStart >= 40);
        add("deliver", this::deliverFirst);
        add("1 a free hand-over A to B", this::freeHandOver);
        add("2 refusals", this::refusals);
        add("3 Ink: not enough, then paid", this::inkPaid);
        add("4 B holds a copy, and walks away", this::receiverCases);
        add("5 A drops the spear in the channel", this::dropMidChannel);
        add("6 a Titan claim lands in the channel", this::claimMidChannel);
        add("7 a full inventory", this::fullInventory);
        add("8 the sneak right-click", this::sneakClick);
        add("9 expiry, logout, dimension, commands, ledger, scan", this::bookkeeping);
        add("10 the real hub", this::realHub);
        NeoForge.EVENT_BUS.addListener(this::onTick);
    }

    private void add(final String name, final Step step) {
        names.add(name);
        steps.add(step);
    }

    private void onTick(final ServerTickEvent.Post event) {
        tick++;
        if (stepIndex >= steps.size()) return;
        final MinecraftServer server = event.getServer();
        final ServerLevel level = server.overworld();
        try {
            if (stepIndex == 0 && tick < 60) return;
            boolean done = steps.get(stepIndex).run(level);
            if (!done && tick - stepStart > STEP_LIMIT) {
                check("step '" + names.get(stepIndex) + "' finishes", false, "abandoned after " + STEP_LIMIT + " ticks");
                done = true;
            }
            if (done) {
                stepIndex++;
                stepStart = tick;
                if (stepIndex >= steps.size()) finish(level);
            }
        } catch (final Throwable t) {
            LOG.error(TAG + "EXCEPTION in step '" + names.get(stepIndex) + "'", t);
            restore(level);
            LOG.info(TAG + "RESULT spearrite: FAIL");
            stepIndex = steps.size();
            server.execute(() -> server.halt(false));
        }
    }

    // ---- setup -------------------------------------------------------------------------------------------

    private boolean setup(final ServerLevel level) throws ReflectiveOperationException {
        final MinecraftServer server = level.getServer();
        final GameRules rules = level.getGameRules();
        daylight = rules.getBoolean(GameRules.RULE_DAYLIGHT);
        mobSpawning = rules.getBoolean(GameRules.RULE_DOMOBSPAWNING);
        fireTick = rules.getBoolean(GameRules.RULE_DOFIRETICK);
        keepInventory = rules.getBoolean(GameRules.RULE_KEEPINVENTORY);
        difficulty = server.getWorldData().getDifficulty();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(false, server);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(false, server);
        level.setDayTime(18000);
        server.setDifficulty(Difficulty.NORMAL, true);
        for (int cx = (SX >> 4) - FORCE; cx <= (SX >> 4) + FORCE; cx++) {
            for (int cz = (SZ >> 4) - FORCE; cz <= (SZ >> 4) + FORCE; cz++) level.setChunkForced(cx, cz, true);
        }
        SpearRite.clear();
        item = WakingItems.TITAN_SPEAR.get();
        a = fake(level, "RiteA");
        b = fake(level, "RiteB");
        c = fake(level, "RiteC");
        d = fake(level, "RiteD");
        final ServerLevel nether = server.getLevel(Level.NETHER);
        if (nether == null) throw new IllegalStateException("no Nether");
        aNether = fake(nether, "RiteA");
        for (FakePlayer p : List.of(a, b, c, d)) TitanSpears.playersForTest.put(p.getUUID(), p);
        sharpness = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        c1 = ledger.claim(true, a.getUUID(), "RiteA", 5, level.getGameTime(), 0, 0);
        // D already holds limited copy II (still PENDING: a copy waiting to be delivered counts as held)
        ledger.claim(true, d.getUUID(), "RiteD", 5, level.getGameTime(), 0, level.getGameTime() + 1_000_000);
        // no Ink here unless a step says so: the seams start at "the real thing", which on a rig with no hub is no Ink
        HubInk.availableForTest = null;
        HubInk.payForTest = null;
        HubInk.balanceForTest = null;
        check("setup: a dedicated server, copy I/5 for A, copy II/5 for D (pending), four players behind the test seam, A's Nether self, transfer cooldown 600 s, base 800",
                server.isDedicatedServer() && TitanSpears.limited(server) && c1 != null && c1.n() == 1 && ledger.holdsLimited(d.getUUID())
                        && TitanSpears.playerOf(server, a.getUUID()) == a && aNether.getUUID().equals(a.getUUID()) && aNether.level() == nether
                        && me.lovkar.wakingworld.WakingConfig.spearTransferCooldown() == 600 && me.lovkar.wakingworld.WakingConfig.spearPriceBase() == 800,
                "dedicated " + server.isDedicatedServer() + ", copy " + (c1 == null ? "-" : c1.label()) + ", cooldown " + me.lovkar.wakingworld.WakingConfig.spearTransferCooldown()
                        + " s, base " + me.lovkar.wakingworld.WakingConfig.spearPriceBase());
        platform(level);
        return true;
    }

    private static FakePlayer fake(final ServerLevel level, final String name) throws ReflectiveOperationException {
        final Class<?> profileClass = Class.forName("com.mojang.authlib.GameProfile");
        final UUID id = UUID.nameUUIDFromBytes(("wwspearrite:" + name).getBytes(StandardCharsets.UTF_8));
        final Object profile = profileClass.getConstructor(UUID.class, String.class).newInstance(id, name);
        return (FakePlayer) FakePlayerFactory.class.getMethod("get", ServerLevel.class, profileClass).invoke(null, level, profile);
    }

    private static void platform(final ServerLevel level) {
        final BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
        for (int x = SX - 10; x <= SX + 30; x++) {
            for (int z = SZ - 10; z <= SZ + 20; z++) {
                level.setBlock(new BlockPos(x, FLOOR, z), stone, 2);
                for (int y = FLOOR + 1; y <= FLOOR + 10; y++) level.setBlock(new BlockPos(x, y, z), air, 2);
            }
        }
    }

    /** A holds copy I/5 at Awakening II with Sharpness III and Void Dash selected; the four stand within reach of each other. */
    private boolean deliverFirst(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        stand();
        final int given = TitanSpears.deliver(server, a);
        chat();
        final ItemStack held = find(a, c1);
        if (held.isEmpty()) throw new IllegalStateException("A got no spear (given " + given + ")");
        held.enchant(sharpness, 3);
        held.set(WakingComponents.TITAN_SPEAR_ABILITY.get(), 1);
        TitanSpears.setLevel(server, true, 1, 2);
        TitanSpears.refreshState(held, server);
        moveTo(a, held, 0);
        a.getInventory().selected = 0;
        check("deliver: A holds copy I/5, DELIVERED, Awakening II (three powers), Sharpness III, Void Dash selected, nobody else has one",
                given == 1 && c1.state() == TitanSpearLedger.State.DELIVERED && c1.level() == 2 && Integer.bitCount(c1.unlocked()) == 3
                        && EnchantmentHelper.getItemEnchantmentLevel(sharpness, held) == 3 && countCopy(level) == 1 && find(b, c1).isEmpty(),
                "given " + given + ", " + c1.state() + ", level " + c1.level() + ", stacks of the copy " + countCopy(level));
        return true;
    }

    /** The four players side by side on the platform, two blocks apart. */
    private void stand() {
        a.moveTo(SX + 0.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        b.moveTo(SX + 2.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        c.moveTo(SX + 4.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        d.moveTo(SX + 6.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
    }

    // ---- 1. a free hand-over ------------------------------------------------------------------------------------

    private boolean freeHandOver(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final ItemStack stack = find(a, c1);
        final long tokenThen = c1.token();
        final SpearRite.Outcome offered = SpearRite.offer(a, b.getUUID(), 0);
        final SpearRite.Offer o = offered.offer();
        check("1 free: A's offer to B is made - an offer with a random positive id, waiting for B, free; B is told with the two buttons",
                offered.ok() && o != null && o.id() > 0 && o.phase() == SpearRite.Phase.OFFERED && o.price() == 0 && SpearRite.offers().size() == 1
                        && chat().contains(SpearRite.ASK) && find(a, c1) == stack,
                "refusal " + offered.refusal() + ", offers " + SpearRite.offers().size());
        if (o == null) return true;
        final long id = o.id();
        // a third player answering: refused, nothing changes - by the command a chat button runs, and by the call
        final SpearRite.Outcome third = SpearRite.accept(c, id);
        server.getCommands().performPrefixedCommand(c.createCommandSourceStack(), "spear accept " + id);
        check("1 free: C accepting A's offer to B is refused (rite_not_yours), by call and by /spear accept, and the offer still waits for B",
                SpearRite.NOT_YOURS.equals(third.refusal()) && o.phase() == SpearRite.Phase.OFFERED && SpearRite.offerOf(id) == o
                        && c1.holder().equals(a.getUUID()) && find(a, c1) == stack && chat().contains(SpearRite.NOT_YOURS),
                "refusal " + third.refusal() + ", phase " + o.phase() + ", holder A " + c1.holder().equals(a.getUUID()));
        final SpearRite.Outcome declineByC = SpearRite.decline(c, id);
        final SpearRite.Outcome cancelByC = SpearRite.cancel(c);
        check("1 free: C declining it, or cancelling, changes nothing either (only the receiver declines, only the giver cancels)",
                SpearRite.NOT_YOURS.equals(declineByC.refusal()) && SpearRite.GONE.equals(cancelByC.refusal()) && SpearRite.offerOf(id) == o && o.phase() == SpearRite.Phase.OFFERED,
                "decline " + declineByC.refusal() + ", cancel " + cancelByC.refusal());
        server.getCommands().performPrefixedCommand(b.createCommandSourceStack(), "spear accept " + id);       // the chat button B would click
        final boolean channelling = o.phase() == SpearRite.Phase.CHANNELING;
        final SpearRite.Outcome second = SpearRite.accept(b, id);
        final SpearRite.Outcome another = SpearRite.offer(a, b.getUUID(), 0);
        check("1 free: B's accept (by the chat command) starts the 60-tick channel; a second accept and a new offer from A are refused while it channels",
                channelling && SpearRite.BUSY.equals(second.refusal()) && SpearRite.BUSY.equals(another.refusal()) && SpearRite.offers().size() == 1
                        && o.channelStart() > 0,
                "channelling " + channelling + ", second " + second.refusal() + ", new offer " + another.refusal());
        pass(30);
        SpearRite.tick(server);
        check("1 free: 30 ticks into the channel nothing has moved yet", o.phase() == SpearRite.Phase.CHANNELING && c1.holder().equals(a.getUUID())
                && find(a, c1) == stack && c1.token() == tokenThen, "phase " + o.phase());
        pass(31);
        SpearRite.tick(server);
        final ItemStack now = find(b, c1);
        final SpearMark mark = now.get(WakingComponents.TITAN_SPEAR_MARK.get());
        final List<TitanSpearLedger.Transfer> moves = c1.transfers();
        check("1 free: the channel ends and the rite commits - B holds the very same stack, the holder is B, A has none, one stack of the copy exists",
                now == stack && c1.holder().equals(b.getUUID()) && find(a, c1).isEmpty() && countCopy(level) == 1 && SpearRite.offers().isEmpty()
                        && c1.holderName().equals("RiteB"),
                "same stack " + (now == stack) + ", holder B " + c1.holder().equals(b.getUUID()) + ", A holds " + !find(a, c1).isEmpty() + ", stacks " + countCopy(level));
        check("1 free: the token was rotated into that stack (the old one is stale), the engraving stays with A, the stack is a working copy for B",
                mark != null && mark.token() == c1.token() && c1.token() != tokenThen && mark.owner().equals(a.getUUID()) && mark.ownerName().equals("RiteA")
                        && TitanSpears.bound(now, server) == c1 && c1.owner().equals(a.getUUID()),
                "token rotated " + (c1.token() != tokenThen) + ", engraved " + (mark == null ? "-" : mark.ownerName()));
        check("1 free: level II, its three powers, Sharpness III and Void Dash are all still on it",
                c1.level() == 2 && Integer.bitCount(c1.unlocked()) == 3 && EnchantmentHelper.getItemEnchantmentLevel(sharpness, now) == 3
                        && now.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0) == 1
                        && now.get(WakingComponents.TITAN_SPEAR_POWER.get()).holder().equals(java.util.Optional.of(b.getUUID())),
                "level " + c1.level() + ", sharpness " + EnchantmentHelper.getItemEnchantmentLevel(sharpness, now) + ", ability "
                        + now.getOrDefault(WakingComponents.TITAN_SPEAR_ABILITY.get(), 0));
        final TitanSpearLedger.Transfer t = moves.isEmpty() ? null : moves.get(moves.size() - 1);
        final String logged = lastLog();
        check("1 free: the hand-over is written in the ledger (A to B, 0 Ink, the time) and logged as 'titan spear I/5: RiteA -> RiteB for 0 Ink (offer ..., committed)'",
                moves.size() == 1 && t != null && t.fromId().equals(a.getUUID()) && t.toId().equals(b.getUUID()) && t.price() == 0 && t.gameTime() > 0
                        && c1.lastTransfer() == t.gameTime() && logged.startsWith("titan spear I/5: RiteA -> RiteB for 0 Ink (offer " + id + ", committed)"),
                "transfers " + moves.size() + ", log '" + logged + "'");
        final List<String> said = chat();
        check("1 free: the broadcast has no price, both are told in private", said.contains(SpearRite.HANDED) && said.contains(SpearRite.DONE_GIVER) && said.contains(SpearRite.DONE_RECEIVER),
                said.toString());
        // a double accept: the same offer again, and the removed offer object committed again
        final SpearRite.Outcome late = SpearRite.accept(b, id);
        final boolean replay = SpearRite.commit(server, o, TitanSpears.now(server) + SpearRite.clockOffsetForTest);
        check("1 free: a late accept finds nothing, and replaying the commit of the removed offer moves nothing - one commit in all",
                SpearRite.GONE.equals(late.refusal()) && !replay && c1.transfers().size() == 1 && c1.holder().equals(b.getUUID()) && find(b, c1) == stack
                        && countCopy(level) == 1,
                "late " + late.refusal() + ", replay " + replay + ", transfers " + c1.transfers().size());
        return true;
    }

    // ---- 2. refusals ------------------------------------------------------------------------------------------

    private boolean refusals(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(100);
        final SpearRite.Outcome soon = SpearRite.offer(b, a.getUUID(), 0);
        check("2 refusals: B giving it back 5 seconds after - inside the 600-second rest - is refused (rite_cooldown)",
                SpearRite.COOLDOWN.equals(soon.refusal()) && SpearRite.offers().isEmpty() && c1.holder().equals(b.getUUID()), "refusal " + soon.refusal());
        pass(12100);
        // a pending awakening
        final long levelThen = c1.level();
        final boolean queued = TitanSpearLedger.get(server).queueLevel(c1, TitanSpears.now(server) + 1_000_000);
        final SpearRite.Outcome pending = SpearRite.offer(b, a.getUUID(), 0);
        check("2 refusals: with an awakening on its way the spear is not handed over (rite_pending)",
                queued && SpearRite.PENDING.equals(pending.refusal()) && SpearRite.offers().isEmpty(), "queued " + queued + ", refusal " + pending.refusal());
        TitanSpearLedger.get(server).applyPending(c1);
        TitanSpears.refreshState(find(b, c1), server);
        check("2 refusals: the awakening lands (level III, four powers): the offer is possible again", c1.level() == levelThen + 1 && Integer.bitCount(c1.unlocked()) == 4,
                "level " + c1.level());
        // forged prices, through the payload's own handler
        HubInk.availableForTest = true;
        final SpearRite.Outcome minus = WakingNet.handoverOffer(b, new WakingNet.HandoverOffer(a.getUUID(), -1));
        final SpearRite.Outcome over = WakingNet.handoverOffer(b, new WakingNet.HandoverOffer(a.getUUID(), 100_001));
        final SpearRite.Outcome far = WakingNet.handoverOffer(b, new WakingNet.HandoverOffer(a.getUUID(), Long.MAX_VALUE));
        check("2 refusals: a HandoverOffer with price -1, 100,001 or the largest long is refused by the server (rite_price) and makes no offer",
                SpearRite.PRICE.equals(minus.refusal()) && SpearRite.PRICE.equals(over.refusal()) && SpearRite.PRICE.equals(far.refusal()) && SpearRite.offers().isEmpty(),
                minus.refusal() + ", " + over.refusal() + ", " + far.refusal());
        final SpearRite.Outcome top = WakingNet.handoverOffer(b, new WakingNet.HandoverOffer(a.getUUID(), 100_000));
        check("2 refusals: 100,000 - the stall maximum - is taken; the giver takes it back at once (cancel)",
                top.ok() && top.offer().price() == 100_000 && SpearRite.cancel(b).ok() && SpearRite.offers().isEmpty(), "refusal " + top.refusal());
        pass(300);
        final SpearRite.Outcome noReceiver = SpearRite.offer(b, UUID.nameUUIDFromBytes("nobody".getBytes(StandardCharsets.UTF_8)), 0);
        check("2 refusals: an offer to somebody who is not here is refused (rite_absent)", SpearRite.ABSENT.equals(noReceiver.refusal()), "refusal " + noReceiver.refusal());
        // a priced offer with no Ink: refused, free is not
        HubInk.availableForTest = false;
        final SpearRite.Outcome noInk = SpearRite.offer(b, a.getUUID(), 1250);
        final SpearRite.Outcome free = SpearRite.offer(b, a.getUUID(), 0);
        check("2 refusals: with no Ink here a priced offer is refused (rite_no_ink: 'Ink is not available here') and a free one is made",
                SpearRite.NO_INK.equals(noInk.refusal()) && free.ok() && SpearRite.offers().size() == 1, "priced " + noInk.refusal() + ", free " + free.refusal());
        SpearRite.cancel(b);
        HubInk.availableForTest = null;
        check("2 refusals: asked without a seam HubInk never says there is Ink unless the hub is loaded", ModList.get().isLoaded(HubInk.MODID) || !HubInk.available(),
                "available " + HubInk.available());
        chat();
        return true;
    }

    // ---- 3. Ink ----------------------------------------------------------------------------------------------------

    private boolean inkPaid(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(300);
        HubInk.availableForTest = true;
        HubInk.balanceForTest = id -> -1L;                       // not known: the check at the accept does not apply, the payment decides
        payCalls.clear();
        payAnswer = HubInk.Pay.NOT_ENOUGH;
        HubInk.payForTest = (from, to, n) -> {
            payCalls.add(from.getScoreboardName() + ">" + to.getScoreboardName() + ":" + n);
            return payAnswer;
        };
        final ItemStack stack = find(b, c1);
        final long tokenThen = c1.token();
        final int movesThen = c1.transfers().size();
        final SpearRite.Outcome offered = SpearRite.offer(b, a.getUUID(), 1250);
        check("3 Ink: B offers the spear to A for 1,250 Ink - a priced offer is made now that there is Ink", offered.ok() && offered.offer().price() == 1250, "refusal " + offered.refusal());
        SpearRite.accept(a, offered.offer().id());
        pass(61);
        SpearRite.tick(server);
        final List<String> said = chat();
        check("3 Ink: the payment comes back NOT_ENOUGH - nothing changed: B still holds the same stack with the same token, A has none, no hand-over written, no offer left",
                payCalls.equals(List.of("RiteA>RiteB:1250")) && c1.holder().equals(b.getUUID()) && find(b, c1) == stack && find(a, c1).isEmpty()
                        && c1.token() == tokenThen && c1.transfers().size() == movesThen && SpearRite.offers().isEmpty() && countCopy(level) == 1,
                "pay calls " + payCalls + ", holder B " + c1.holder().equals(b.getUUID()) + ", token same " + (c1.token() == tokenThen));
        check("3 Ink: the payer paid A to B - the receiver pays the giver - and both are told (rite_broken), only the receiver that he is short (rite_short once); the log says 'not paid: NOT_ENOUGH'",
                said.stream().filter(SpearRite.SHORT::equals).count() == 1 && said.stream().filter(SpearRite.BROKEN::equals).count() == 2
                        && SpearRite.LOG.stream().anyMatch(l -> l.contains("not paid: NOT_ENOUGH")),
                said.toString());
        // the broken offer committed again, now that a payment would go through: it is not open any more, so nothing starts from it
        payAnswer = HubInk.Pay.OK;
        final boolean replay = SpearRite.commit(server, offered.offer(), TitanSpears.now(server) + SpearRite.clockOffsetForTest);
        check("3 Ink: replaying the commit of the broken offer (with Ink that would now be paid) does nothing - no payment, B keeps the same stack and token",
                !replay && payCalls.size() == 1 && c1.holder().equals(b.getUUID()) && find(b, c1) == stack && c1.token() == tokenThen
                        && c1.transfers().size() == movesThen && chat().isEmpty(),
                "replay " + replay + ", pay calls " + payCalls + ", holder B " + c1.holder().equals(b.getUUID()));
        payAnswer = HubInk.Pay.NOT_ENOUGH;
        // the balance is known to be low: the accept itself refuses, and the offer waits
        pass(300);
        HubInk.balanceForTest = id -> id.equals(a.getUUID()) ? 100L : -1L;
        final SpearRite.Outcome shortOffer = SpearRite.offer(b, a.getUUID(), 1250);
        final SpearRite.Outcome shortAccept = SpearRite.accept(a, shortOffer.offer().id());
        check("3 Ink: a receiver whose known balance (100) is below the price is refused at the accept (rite_short) and the offer stays; no payment was tried",
                SpearRite.SHORT.equals(shortAccept.refusal()) && shortOffer.offer().phase() == SpearRite.Phase.OFFERED && payCalls.size() == 1, "refusal " + shortAccept.refusal());
        SpearRite.cancel(b);
        // paid for real: the Ink moves first, the spear right behind it
        pass(300);
        HubInk.balanceForTest = id -> 5000L;
        payAnswer = HubInk.Pay.OK;
        payCalls.clear();
        final SpearRite.Outcome paid = SpearRite.offer(b, a.getUUID(), 1250);
        SpearRite.accept(a, paid.offer().id());
        pass(61);
        SpearRite.tick(server);
        final ItemStack now = find(a, c1);
        final TitanSpearLedger.Transfer t = c1.transfers().get(c1.transfers().size() - 1);
        check("3 Ink: a paid hand-over - one payment of 1,250 from A (receiver) to B (giver), then the same stack is A's, the holder is A, a new token, one stack",
                payCalls.equals(List.of("RiteA>RiteB:1250")) && now == stack && c1.holder().equals(a.getUUID()) && find(b, c1).isEmpty() && c1.token() != tokenThen
                        && countCopy(level) == 1 && SpearRite.offers().isEmpty(),
                "pay calls " + payCalls + ", same stack " + (now == stack) + ", holder A " + c1.holder().equals(a.getUUID()));
        check("3 Ink: the ledger keeps the price (1,250 Ink, B to A) and the log says so; the broadcast names no price",
                c1.transfers().size() == movesThen + 1 && t.price() == 1250 && t.fromId().equals(b.getUUID()) && t.toId().equals(a.getUUID())
                        && lastLog().startsWith("titan spear I/5: RiteB -> RiteA for 1250 Ink (offer " + paid.offer().id() + ", committed)")
                        && chat().contains(SpearRite.HANDED),
                "price " + t.price() + ", log '" + lastLog() + "'");
        // the suggestion the screen is given: level III, copy I/5, Sharpness III
        pass(12100);
        final SpearRite.Outcome noOp = SpearRite.offer(a, b.getUUID(), 0);
        SpearRite.cancel(a);
        final int levels = EnchantmentHelper.getItemEnchantmentLevel(sharpness, now);
        final int expected = SpearPrice.suggest(800, Integer.bitCount(c1.unlocked()), 1, 5, true, levels);
        check("3 Ink: the game suggests round50(800 x (1 + 0.5 x (4 - 2)) x 1.25 x 1.12) = 2250 for copy I/5 at Awakening III with Sharpness III",
                noOp.ok() && SpearRite.suggest(c1, now) == expected && expected == 2250, "suggested " + SpearRite.suggest(c1, now) + ", formula " + expected);
        return true;
    }

    // ---- 4. a receiver who holds one, a receiver who walks away -----------------------------------------------

    private boolean receiverCases(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(300);
        final ItemStack stack = find(a, c1);
        final long tokenThen = c1.token();
        final int movesThen = c1.transfers().size();
        final SpearRite.Outcome toD = SpearRite.offer(a, d.getUUID(), 0);
        check("4 receivers: D holds limited copy II (still pending) - A's offer to D is refused (rite_receiver_has), PENDING and LOST copies count",
                SpearRite.RECEIVER_HAS.equals(toD.refusal()) && SpearRite.offers().isEmpty(), "refusal " + toD.refusal());
        // time has passed since the last hand-over (12,100 ticks plus): the rest is over, B is a fine receiver
        final SpearRite.Outcome o = SpearRite.offer(a, b.getUUID(), 0);
        b.moveTo(SX + 9.5, FLOOR + 1, SZ + 0.5, 0F, 0F);                        // 9 blocks from A
        final SpearRite.Outcome farAccept = SpearRite.accept(b, o.offer().id());
        check("4 receivers: B 9 blocks away cannot accept (rite_far), and the offer waits for him to step closer", o.ok() && SpearRite.FAR.equals(farAccept.refusal())
                && o.offer().phase() == SpearRite.Phase.OFFERED, "refusal " + farAccept.refusal());
        b.moveTo(SX + 2.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        final SpearRite.Outcome near = SpearRite.accept(b, o.offer().id());
        pass(30);
        SpearRite.tick(server);
        final boolean running = o.offer().phase() == SpearRite.Phase.CHANNELING;
        b.moveTo(SX + 9.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        chat();
        SpearRite.tick(server);                                                  // tick 30 of the channel: B is 9 blocks off
        final List<String> said = chat();
        check("4 receivers: B 9 blocks away at tick 30 of the channel - the rite aborts: both are told, the offer is gone, nothing changed",
                near.ok() && running && SpearRite.offers().isEmpty() && said.contains(SpearRite.BROKEN) && c1.holder().equals(a.getUUID()) && find(a, c1) == stack
                        && c1.token() == tokenThen && c1.transfers().size() == movesThen && countCopy(level) == 1
                        && SpearRite.LOG.stream().anyMatch(l -> l.contains("aborted: rite_far")),
                "running " + running + ", offers " + SpearRite.offers().size() + ", chat " + said);
        b.moveTo(SX + 2.5, FLOOR + 1, SZ + 0.5, 0F, 0F);
        return true;
    }

    // ---- 5. a Q drop mid-channel ---------------------------------------------------------------------------------

    private boolean dropMidChannel(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(300);
        final ItemStack stack = find(a, c1);
        moveTo(a, stack, 0);
        a.getInventory().selected = 0;
        final int movesThen = c1.transfers().size();
        final SpearRite.Outcome o = SpearRite.offer(a, b.getUUID(), 0);
        SpearRite.accept(b, o.offer().id());
        pass(30);
        SpearRite.tick(server);
        final boolean running = o.offer().phase() == SpearRite.Phase.CHANNELING;
        final boolean dropped = a.drop(false);
        pass(1);
        chat();
        SpearRite.tick(server);
        final List<String> said = chat();
        final List<ThrownTitanSpear> lying = lyingOf(level);
        check("5 Q drop: A drops the spear 30 ticks into the channel - it lies on the ground as his spear, the rite aborts with nothing changed (no hand-over, A still the holder)",
                o.ok() && running && dropped && lying.size() == 1 && c1.lying() && c1.holder().equals(a.getUUID()) && SpearRite.offers().isEmpty()
                        && c1.transfers().size() == movesThen && find(b, c1).isEmpty() && said.contains(SpearRite.BROKEN)
                        && said.stream().filter(SpearRite.NO_SPEAR::equals).count() == 1,
                "running " + running + ", dropped " + dropped + ", lying " + lying.size() + ", offers " + SpearRite.offers().size());
        if (lying.size() == 1) lying.get(0).interact(a, InteractionHand.MAIN_HAND);
        check("5 Q drop: A takes it up again, still his copy", !find(a, c1).isEmpty() && !c1.lying() && countCopy(level) == 1, "A holds it " + !find(a, c1).isEmpty());
        return true;
    }

    // ---- 6. a Titan claim lands in the channel ------------------------------------------------------------------

    private boolean claimMidChannel(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(300);
        final ItemStack stack = find(a, c1);
        final int movesThen = c1.transfers().size();
        final SpearRite.Outcome o = SpearRite.offer(a, c.getUUID(), 0);
        SpearRite.accept(c, o.offer().id());
        pass(30);
        SpearRite.tick(server);
        // the Titan dies in the middle of it and C wins copy III: C holds a limited copy now
        final TitanSpearLedger.Copy won = TitanSpearLedger.get(server).claim(true, c.getUUID(), "RiteC", 5, level.getGameTime(), 0, level.getGameTime() + 1_000_000);
        pass(31);
        chat();
        SpearRite.tick(server);
        final List<String> said = chat();
        check("6 claim mid-channel: C comes to hold a limited copy during the channel - the commit refuses (rite_receiver_has): nothing changed, no offer left",
                o.ok() && won != null && SpearRite.offers().isEmpty() && c1.holder().equals(a.getUUID()) && find(a, c1) == stack && c1.transfers().size() == movesThen
                        && find(c, c1).isEmpty() && said.contains(SpearRite.RECEIVER_HAS) && said.contains(SpearRite.BROKEN),
                "offers " + SpearRite.offers().size() + ", chat " + said);
        return true;
    }

    // ---- 7. a full inventory --------------------------------------------------------------------------------------

    private boolean fullInventory(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        pass(12100);
        final ItemStack stack = find(a, c1);
        for (int i = 0; i < b.getInventory().items.size(); i++) b.getInventory().items.set(i, new ItemStack(Blocks.DIRT));
        final SpearRite.Outcome o = SpearRite.offer(a, b.getUUID(), 0);
        SpearRite.accept(b, o.offer().id());
        pass(61);
        SpearRite.tick(server);
        final List<ThrownTitanSpear> lying = lyingOf(level);
        check("7 full inventory: B has no free slot - the commit still goes through: the spear lies at B's feet as his spear, the holder is B, A has none",
                o.ok() && c1.holder().equals(b.getUUID()) && find(a, c1).isEmpty() && find(b, c1).isEmpty() && lying.size() == 1 && c1.lying()
                        && current(lying.get(0).getStack()) && countCopy(level) == 1 && spearItems(level) == 0 && lying.get(0).position().distanceTo(b.position()) < 3.0,
                "holder B " + c1.holder().equals(b.getUUID()) + ", lying " + lying.size() + ", spear items " + spearItems(level) + ", stacks " + countCopy(level));
        b.getInventory().items.set(20, ItemStack.EMPTY);
        if (lying.size() == 1) lying.get(0).interact(b, InteractionHand.MAIN_HAND);
        check("7 full inventory: with a slot free B takes it up, and it is one working stack again", !find(b, c1).isEmpty() && !c1.lying() && countCopy(level) == 1,
                "B holds it " + !find(b, c1).isEmpty());
        for (int i = 0; i < b.getInventory().items.size(); i++) if (b.getInventory().items.get(i).is(Blocks.DIRT.asItem())) b.getInventory().items.set(i, ItemStack.EMPTY);
        return true;
    }

    // ---- 8. the sneak right-click ---------------------------------------------------------------------------------

    private boolean sneakClick(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final ItemStack stack = find(b, c1);
        moveTo(b, stack, 0);
        b.getInventory().selected = 0;
        HubInk.availableForTest = true;
        HubInk.payForTest = null;
        HubInk.balanceForTest = null;
        final InteractionResult plain = item.interactLivingEntity(stack, b, a, InteractionHand.MAIN_HAND);
        b.setShiftKeyDown(true);
        final InteractionResult offhand = item.interactLivingEntity(stack, b, a, InteractionHand.OFF_HAND);
        a.setShiftKeyDown(true);
        final InteractionResult notHolder = item.interactLivingEntity(stack, a, b, InteractionHand.MAIN_HAND);
        a.setShiftKeyDown(false);
        final InteractionResult atMob = item.interactLivingEntity(stack, b, new net.minecraft.world.entity.animal.Cow(net.minecraft.world.entity.EntityType.COW, level), InteractionHand.MAIN_HAND);
        check("8 sneak click: not sneaking, with the off hand, a click by somebody who is not the holder and a click on a cow all fall through (PASS) - no screen, no offer",
                plain == InteractionResult.PASS && offhand == InteractionResult.PASS && notHolder == InteractionResult.PASS && atMob == InteractionResult.PASS
                        && SpearRite.opened == 0 && SpearRite.offers().isEmpty(),
                plain + ", " + offhand + ", " + notHolder + ", " + atMob + ", opened " + SpearRite.opened);
        // inside the rest after B got it: the click is consumed (no power fires) and B is told why, no screen
        chat();
        final InteractionResult resting = item.interactLivingEntity(stack, b, a, InteractionHand.MAIN_HAND);
        check("8 sneak click: just after a hand-over the click is consumed (no power fires) and refused with rite_cooldown - no screen",
                resting == InteractionResult.SUCCESS && chat().contains(SpearRite.COOLDOWN) && SpearRite.opened == 0 && !b.isUsingItem(), resting + ", opened " + SpearRite.opened);
        pass(12100);
        final InteractionResult ok = item.interactLivingEntity(stack, b, a, InteractionHand.MAIN_HAND);
        final WakingNet.HandoverOpen open = SpearRite.lastOpen;
        final int levels = EnchantmentHelper.getItemEnchantmentLevel(sharpness, stack);
        final int expected = SpearPrice.suggest(800, Integer.bitCount(c1.unlocked()), 1, 5, true, levels);
        check("8 sneak click: later the sneaking holder's click is consumed and opens the screen for A - the suggestion 2250, Ink here - with no balance in what is sent",
                ok == InteractionResult.SUCCESS && SpearRite.opened == 1 && open != null && open.target().equals(a.getUUID()) && open.suggested() == expected && expected == 2250
                        && open.inkAvailable() && open.targetName().equals("RiteA"),
                ok + ", opened " + SpearRite.opened + ", suggested " + (open == null ? "-" : open.suggested()));
        HubInk.availableForTest = false;
        pass(300);
        item.interactLivingEntity(stack, b, a, InteractionHand.MAIN_HAND);
        check("8 sneak click: with no Ink the screen opens with price 0 and 'no Ink'", SpearRite.opened == 2 && SpearRite.lastOpen.suggested() == 0 && !SpearRite.lastOpen.inkAvailable(),
                "opened " + SpearRite.opened + ", suggested " + SpearRite.lastOpen.suggested());
        b.setShiftKeyDown(false);
        HubInk.availableForTest = null;
        return true;
    }

    // ---- 9. the rest of the bookkeeping --------------------------------------------------------------------------

    private boolean bookkeeping(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        pass(300);
        final ItemStack stack = find(b, c1);
        // an offer nobody answers runs out after 60 seconds
        final SpearRite.Outcome o = SpearRite.offer(b, a.getUUID(), 0);
        pass(SpearRite.OFFER_TICKS - 10);
        SpearRite.tick(server);
        final boolean stillThere = SpearRite.offerOf(o.offer().id()) != null;
        pass(20);
        SpearRite.tick(server);
        final SpearRite.Outcome late = SpearRite.accept(a, o.offer().id());
        check("9 expiry: an unanswered offer is still open after 59 seconds and gone after 61; a late accept finds nothing",
                stillThere && SpearRite.offers().isEmpty() && SpearRite.GONE.equals(late.refusal()), "still " + stillThere + ", late " + late.refusal());
        // a second offer inside 10 seconds of the first
        pass(300);
        final SpearRite.Outcome one = SpearRite.offer(b, a.getUUID(), 0);
        SpearRite.cancel(b);
        final SpearRite.Outcome quick = SpearRite.offer(b, a.getUUID(), 0);
        check("9 gap: a new offer from the same giver within 10 seconds of his last is refused (rite_wait)", one.ok() && SpearRite.WAIT.equals(quick.refusal()), "refusal " + quick.refusal());
        pass(250);
        // a logout with his offer open ends it; back at once, the 10 seconds still hold (a relog does not skip them)
        final SpearRite.Outcome again = SpearRite.offer(b, a.getUUID(), 0);
        SpearRite.onLogout(new PlayerEvent.PlayerLoggedOutEvent(b));
        final boolean ended = SpearRite.offers().isEmpty();
        final SpearRite.Outcome relog = SpearRite.offer(b, a.getUUID(), 0);
        check("9 gap: the giver logging out with his offer open ends it, and logging in again inside 10 seconds he is still refused (rite_wait)",
                again.ok() && ended && SpearRite.WAIT.equals(relog.refusal()), "again " + again.refusal() + ", ended " + ended + ", relog " + relog.refusal());
        pass(250);
        // one open offer at a time
        final SpearRite.Outcome first = SpearRite.offer(b, a.getUUID(), 0);
        final SpearRite.Outcome twice = SpearRite.offer(b, a.getUUID(), 0);
        check("9 busy: with an offer open the giver cannot make a second (rite_busy)", first.ok() && SpearRite.BUSY.equals(twice.refusal()) && SpearRite.offers().size() == 1,
                "second " + twice.refusal());
        // a logout ends it
        SpearRite.onLogout(new PlayerEvent.PlayerLoggedOutEvent(a));
        check("9 logout: the receiver leaving ends the offer, nothing changes", SpearRite.offers().isEmpty() && find(b, c1) == stack && c1.holder().equals(b.getUUID()),
                "offers " + SpearRite.offers().size());
        pass(300);
        // another dimension, and somebody who does not hold it
        TitanSpears.playersForTest.put(a.getUUID(), aNether);
        final SpearRite.Outcome nether = SpearRite.offer(b, a.getUUID(), 0);
        TitanSpears.playersForTest.put(a.getUUID(), a);
        final SpearRite.Outcome notMine = SpearRite.offer(a, b.getUUID(), 0);
        check("9 dimension: a receiver in another dimension is refused (rite_absent); A, who does not hold the spear, cannot offer it (rite_no_spear)",
                SpearRite.ABSENT.equals(nether.refusal()) && SpearRite.NO_SPEAR.equals(notMine.refusal()), nether.refusal() + ", " + notMine.refusal());
        // the commands: a root of its own that anyone may use, next to the operators' tree that not everyone may
        final var root = server.getCommands().getDispatcher().getRoot();
        final var source = a.createCommandSourceStack();
        final var spear = root.getChild("spear");
        final var ops = root.getChild("wakingworld");
        check("9 commands: /spear offer, accept, decline and cancel exist for anybody (no permission level), the operators' /wakingworld tree still wants permission 2",
                spear != null && spear.canUse(source) && spear.getChild("offer") != null && spear.getChild("accept") != null && spear.getChild("decline") != null
                        && spear.getChild("cancel") != null && ops != null && !ops.canUse(source),
                "spear " + (spear != null) + ", ops usable by a player with no permission " + (ops != null && ops.canUse(source)));
        // the ledger through a save and a load
        final TitanSpearLedger ledger = TitanSpearLedger.get(server);
        final var registries = level.registryAccess();
        final TitanSpearLedger loaded = TitanSpearLedger.load(ledger.save(new CompoundTag(), registries), registries);
        check("9 ledger: holder, level, unlocks, snapshot, the hand-overs (names, price, time) and the rest come back from a save and a load unchanged",
                loaded.fields().equals(ledger.fields()) && loaded.copy(true, 1).transfers().size() == c1.transfers().size() && !c1.transfers().isEmpty()
                        && loaded.copy(true, 1).holder().equals(b.getUUID()),
                "equal " + loaded.fields().equals(ledger.fields()));
        // the scan does not undo a hand-over
        SpearGuard.scan(server, List.of(a, b, c, d));
        check("9 scan: the 100-tick scan leaves the stack with its new holder (it is not 'wrong hands')", find(b, c1) == stack && find(a, c1).isEmpty() && c1.holder().equals(b.getUUID())
                && countCopy(level) == 1, "B holds it " + (find(b, c1) == stack));
        // A takes the spear a second way: wrong hands still send a stolen one back to B
        final ItemStack stolen = take(b, stack);
        a.getInventory().setItem(5, stolen);
        SpearGuard.wrongHands(a, stolen);
        check("9 scan: and a stack that is not its holder's still slips back to its holder (the old rule stands)", find(b, c1) == stolen && find(a, c1).isEmpty(), "B holds it " + (find(b, c1) == stolen));
        chat();
        SpearRite.clear();
        return true;
    }

    // ---- 10. the real hub ------------------------------------------------------------------------------------------

    private boolean realHub(final ServerLevel level) throws Exception {
        final MinecraftServer server = level.getServer();
        HubInk.availableForTest = null;
        HubInk.payForTest = null;
        HubInk.balanceForTest = null;
        SpearRite.clear();                                   // which also puts the rite's clock back: let the days since the last hand-over pass again
        pass(60_000);
        if (!ModList.get().isLoaded(HubInk.MODID)) {
            check("10 hub: not on the rig - the stub run only (give -ExtraMods the hub jar for the real one); with no hub a priced offer is refused",
                    !HubInk.available() && SpearRite.offer(b, a.getUUID(), 100).refusal().equals(SpearRite.NO_INK), "available " + HubInk.available());
            SpearRite.clear();
            return true;
        }
        final Class<?> ink = hubClass("me.lovkar.hub.Ink");
        final Class<?> result = hubClass("me.lovkar.hub.Ink$Result");
        final Class<?> profile = Class.forName("com.mojang.authlib.GameProfile");
        check("10 hub: the real Lovkar Hub is loaded and active (settings.json with enabled: true), through the same reflection the mod uses; Ink.pay(ServerPlayer, ServerPlayer, long) is public",
                HubInk.available() && ink.getMethod("pay", ServerPlayer.class, ServerPlayer.class, long.class) != null && result.getEnumConstants().length >= 4,
                "available " + HubInk.available() + ", Result " + java.util.Arrays.toString(result.getEnumConstants()));
        if (!HubInk.available()) return true;
        final Method give = ink.getMethod("give", MinecraftServer.class, profile, long.class, String.class);
        final Method balance = ink.getMethod("balance", MinecraftServer.class, UUID.class);
        final Method gameProfile = ServerPlayer.class.getMethod("getGameProfile");
        // B holds the spear; A will pay. Give A Ink.
        final Object paid = give.invoke(null, server, gameProfile.invoke(a), 3000L, "spearrite probe");
        final long aThen = (Long) balance.invoke(null, server, a.getUUID()), bThen = (Long) balance.invoke(null, server, b.getUUID());
        check("10 hub: A is given 3,000 Ink through Ink.give; B has none", "OK".equals(String.valueOf(paid)) && aThen == 3000L && bThen == 0L, "give " + paid + ", A " + aThen + ", B " + bThen);
        pass(12100);
        final ItemStack stack = find(b, c1);
        final long tokenThen = c1.token();
        final SpearRite.Outcome o = SpearRite.offer(b, a.getUUID(), 1250);
        final long shown = HubInk.balance(server, a.getUUID());
        SpearRite.accept(a, o.offer().id());
        pass(61);
        SpearRite.tick(server);
        final long aNow = (Long) balance.invoke(null, server, a.getUUID()), bNow = (Long) balance.invoke(null, server, b.getUUID());
        check("10 hub: a paid hand-over through the real Ink.pay: A's balance falls by 1,250 (3,000 to 1,750), B's rises by it (0 to 1,250), and the same stack is A's",
                o.ok() && shown == 3000L && aNow == 1750L && bNow == 1250L && find(a, c1) == stack && c1.holder().equals(a.getUUID()) && c1.token() != tokenThen
                        && SpearRite.offers().isEmpty() && countCopy(level) == 1,
                "offer " + o.refusal() + ", balance seen " + shown + ", A " + aNow + ", B " + bNow + ", holder A " + c1.holder().equals(a.getUUID()));
        // short of Ink for real: B (now with 1,250) is asked 5,000 by A and cannot pay
        pass(12100);
        final long tokenA = c1.token();
        final SpearRite.Outcome dear = SpearRite.offer(a, b.getUUID(), 5000);
        final SpearRite.Outcome refused = SpearRite.accept(b, dear.offer().id());
        check("10 hub: B, who has 1,250 Ink, is refused at the accept of a 5,000-Ink offer by the real balance; the offer waits; nothing was paid",
                SpearRite.SHORT.equals(refused.refusal()) && dear.offer().phase() == SpearRite.Phase.OFFERED && (Long) balance.invoke(null, server, b.getUUID()) == 1250L
                        && (Long) balance.invoke(null, server, a.getUUID()) == 1750L && c1.token() == tokenA,
                "refusal " + refused.refusal());
        SpearRite.cancel(a);
        // the hub off: priced offers are refused with 'Ink is not available here', a free one still works
        pass(300);
        HubInk.availableForTest = false;
        final SpearRite.Outcome off = SpearRite.offer(a, b.getUUID(), 100);
        final SpearRite.Outcome offFree = SpearRite.offer(a, b.getUUID(), 0);
        HubInk.availableForTest = null;
        check("10 hub: with the hub off a priced offer is refused (rite_no_ink: 'Ink is not available here') and a free one is made",
                SpearRite.NO_INK.equals(off.refusal()) && offFree.ok(), "priced " + off.refusal() + ", free " + offFree.refusal());
        SpearRite.clear();
        return true;
    }

    /** A class of the hub, through the class loaders the mod itself tries. */
    private static Class<?> hubClass(final String name) throws ClassNotFoundException {
        try {
            return Class.forName(name, true, HubInk.class.getClassLoader());
        } catch (final ClassNotFoundException e) {
            return Class.forName(name, true, Thread.currentThread().getContextClassLoader());
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    /** Lets the rite's clock run on: the seconds that would pass. */
    private static void pass(final long ticks) {
        SpearRite.clockOffsetForTest += ticks;
    }

    private static String lastLog() {
        return SpearRite.LOG.isEmpty() ? "" : SpearRite.LOG.peekLast();
    }

    private List<ThrownTitanSpear> lyingOf(final ServerLevel level) {
        return level.getEntitiesOfClass(ThrownTitanSpear.class, BIG, t -> t.state() == ThrownTitanSpear.State.LYING && !t.isRemoved() && isCopy(t.getStack(), c1));
    }

    private static int spearItems(final ServerLevel level) {
        return level.getEntitiesOfClass(ItemEntity.class, BIG, i -> i.getItem().is(WakingItems.TITAN_SPEAR.get())).size();
    }

    /** Every stack of copy I/5 with its current token: in a lying spear, an item or any player's inventory. */
    private int countCopy(final ServerLevel level) {
        int count = 0;
        for (ThrownTitanSpear t : level.getEntitiesOfClass(ThrownTitanSpear.class, BIG)) if (!t.isRemoved() && current(t.getStack())) count++;
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, BIG)) if (current(i.getItem())) count++;
        for (FakePlayer p : List.of(a, b, c, d)) {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (current(p.getInventory().getItem(i))) count++;
        }
        return count;
    }

    private boolean current(final ItemStack stack) {
        final SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return isCopy(stack, c1) && m.token() == c1.token();
    }

    private static boolean isCopy(final ItemStack stack, final TitanSpearLedger.Copy copy) {
        if (stack.isEmpty() || !stack.is(WakingItems.TITAN_SPEAR.get())) return false;
        final SpearMark m = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        return m != null && m.limited() == copy.limited() && m.n() == copy.n();
    }

    private static ItemStack find(final FakePlayer p, final TitanSpearLedger.Copy copy) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            final ItemStack s = p.getInventory().getItem(i);
            if (isCopy(s, copy)) return s;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack take(final FakePlayer p, final ItemStack stack) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (p.getInventory().getItem(i) == stack) {
                p.getInventory().setItem(i, ItemStack.EMPTY);
                return stack;
            }
        }
        throw new IllegalStateException("the stack is not in " + p.getScoreboardName() + "'s inventory");
    }

    private static void moveTo(final FakePlayer p, final ItemStack stack, final int slot) {
        take(p, stack);
        p.getInventory().setItem(slot, stack);
    }

    /** Logs and returns the chat lines sent since the last call. */
    private static List<String> chat() {
        final List<String> out = new ArrayList<>();
        while (!TitanSpears.CHAT_LOG.isEmpty()) out.add(TitanSpears.CHAT_LOG.pollFirst());
        for (String k : out) LOG.info(TAG + "CHAT {}", k);
        return out;
    }

    private void restore(final ServerLevel level) {
        final MinecraftServer server = level.getServer();
        final GameRules rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(daylight, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(mobSpawning, server);
        rules.getRule(GameRules.RULE_DOFIRETICK).set(fireTick, server);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(keepInventory, server);
        if (difficulty != null) server.setDifficulty(difficulty, true);
        TitanSpears.playersForTest.clear();
        HubInk.availableForTest = null;
        HubInk.payForTest = null;
        HubInk.balanceForTest = null;
        SpearRite.clear();
    }

    private void finish(final ServerLevel level) {
        restore(level);
        LOG.info(TAG + "RESULT spearrite: {}", failures == 0 ? "PASS" : "FAIL");
        level.getServer().execute(() -> level.getServer().halt(false));
    }

    private void check(final String name, final boolean ok, final String detail) {
        if (!ok) failures++;
        LOG.info(TAG + "CHECK {}: {} {}", name, ok ? "OK" : "FAIL", detail);
    }
}
