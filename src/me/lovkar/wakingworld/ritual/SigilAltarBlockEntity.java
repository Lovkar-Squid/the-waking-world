package me.lovkar.wakingworld.ritual;

import me.lovkar.wakingworld.titanspear.sigil.SigilSessions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

/**
 * What the Sigil Altar remembers: who kneels at it, and nothing else (sigil plan 5.1). It is a block entity only so that the renderer
 * and the hand hiding of a later chunk have somewhere to look. It <b>stores nothing on disk</b>: {@link #saveAdditional} writes no key,
 * so a reloaded or freshly loaded altar is always empty. The one field, {@code occupant}, is set and cleared only through
 * {@link #showOccupant} (the session code of W10, and the probes as a test seam) and travels only in the update tag and the update
 * packet. It is not a container and has no item capability: hoppers and pipes see nothing. The spear's ledger stays the only truth.
 *
 * <p>On a client the block entity keeps an index occupant -> altar ({@link ClientOccupants}), updated as the tag arrives and cleared when
 * the altar is removed or its chunk unloads; the hand hiding of the client reads only that index. A client ticker breathes the idle altar
 * (a rune mote every few seconds, the shrine altars' pattern) and plays {@code sigil_open} when somebody kneels down.</p>
 */
public class SigilAltarBlockEntity extends BlockEntity {
    /** How often the server asks whether the occupant still has a session here. */
    public static final int HEAL_INTERVAL = 20;
    private static final String OCCUPANT = "Occupant";
    private static final String VACANT = "Vacant";

    /** Transient on purpose: never in {@link #saveAdditional}. */
    private UUID occupant;
    private int healTimer;
    /** Client only: the occupant the ticker last saw (to play the laying-down sound once), and whether it has looked at all yet. */
    private UUID seenOccupant;
    private boolean seen;

    public SigilAltarBlockEntity(BlockPos pos, BlockState state) {
        super(WakingRitual.SIGIL_ALTAR_ENTITY.get(), pos, state);
    }

    /** Who kneels here, or null. Server: the last {@link #showOccupant}; client: the last update that arrived. */
    public UUID getOccupant() {
        return occupant;
    }

    /** Sets or clears ({@code null}) the occupant and tells every client tracking the chunk. Only the session code calls this. */
    public void showOccupant(UUID who) {
        if (java.util.Objects.equals(occupant, who)) return;
        occupant = who;
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    /** The altar the player kneels at, as this client knows it, or null. */
    public static GlobalPos clientAltarOf(UUID player) {
        return ClientOccupants.altarOf(player);
    }

    /** Forgets every altar this client knew (a new world, a logout). */
    public static void clearClientIndex() {
        ClientOccupants.clear();
    }

    /** The holder's own screen was closed by the server ({@code SigilState(close)}): this client no longer shows him kneeling. */
    public static void forgetClientOccupant(UUID player) {
        ClientOccupants.forgetPlayer(player);
    }

    // ---- the server's self-heal --------------------------------------------------------------------------

    /** Every {@link #HEAL_INTERVAL} ticks: an occupant without a live session at this altar is cleared (a crash, a missed hook). */
    public static void serverTick(Level level, BlockPos pos, BlockState state, SigilAltarBlockEntity altar) {
        if (altar.occupant == null || !(level instanceof ServerLevel server)) {
            altar.healTimer = 0;
            return;
        }
        if (++altar.healTimer < HEAL_INTERVAL) return;
        altar.healTimer = 0;
        if (!SigilAltars.hasSession(server, pos, altar.occupant)) altar.showOccupant(null);
    }

    // ---- the client's ticker: the idle altar breathes ------------------------------------------------------

    /** Seconds' worth of ticks between the motes of an idle altar (a rune mote every few seconds, one in this many ticks on average). */
    private static final int IDLE_MOTE_ODDS = 70;

    /**
     * Client side, every tick: with nobody kneeling the altar breathes like the shrine altars ({@code AltarBlockEntity.clientTick}'s idle
     * pattern): a rune mote now and then, in the colour of one of the six lands, drifting up off the top. When somebody kneels down the
     * laying-down sound plays once, here at the altar (not for an altar that was already occupied when it loaded). No vanilla particle types.
     */
    public static void clientTick(Level level, BlockPos pos, BlockState state, SigilAltarBlockEntity altar) {
        if (!altar.seen) {
            altar.seen = true;
            altar.seenOccupant = altar.occupant;
        } else if (!java.util.Objects.equals(altar.seenOccupant, altar.occupant)) {
            if (altar.occupant != null) {
                level.playLocalSound(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, me.lovkar.wakingworld.WakingSounds.SPEAR_SIGIL_OPEN.get(),
                        net.minecraft.sounds.SoundSource.BLOCKS, 0.8F, 1.0F, false);
            }
            altar.seenOccupant = altar.occupant;
        }
        if (altar.occupant != null) return;
        net.minecraft.util.RandomSource r = level.getRandom();
        if (r.nextInt(IDLE_MOTE_ODDS) != 0) return;
        int color = Rites.color(Rites.LANDS[r.nextInt(Rites.LANDS.length)]);
        level.addParticle(me.lovkar.wakingworld.particle.WakingParticles.rune(color, 0.4F + r.nextFloat() * 0.4F),
                pos.getX() + 0.5 + (r.nextDouble() - 0.5) * 0.9, pos.getY() + 1.05 + r.nextDouble() * 0.15, pos.getZ() + 0.5 + (r.nextDouble() - 0.5) * 0.9,
                0.0, 0.015 + r.nextDouble() * 0.02, 0.0);
    }

    // ---- sync: update tag and packet only, never the disk --------------------------------------------------

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries); // no key of ours: the occupant is not saved
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveWithoutMetadata(registries);
        if (occupant != null) tag.putUUID(OCCUPANT, occupant);
        else tag.putBoolean(VACANT, true); // an empty tag is not applied by the client: say "nobody" in words
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /**
     * The only way a tag reaches this block entity, on the client (NeoForge's {@code handleUpdateTag} and {@code onDataPacket} both end
     * here) and on the server (a chunk load, whose tag never has the key because {@link #saveAdditional} never writes it; a hand-edited
     * one is cleared by the self-heal). The tag says who kneels, or nothing.
     */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        occupant = tag.hasUUID(OCCUPANT) ? tag.getUUID(OCCUPANT) : null;
        reindex();
    }

    /** Client only: keeps {@link ClientOccupants} in step with this altar's occupant. */
    private void reindex() {
        if (level == null || !level.isClientSide) return;
        ClientOccupants.update(GlobalPos.of(level.dimension(), worldPosition), occupant);
    }

    private void forget() {
        if (level == null || !level.isClientSide) return;
        ClientOccupants.forget(GlobalPos.of(level.dimension(), worldPosition));
    }

    @Override
    public void setRemoved() {
        forget();
        // a block entity removed from a server level (the block broken, the chunk unloading, a probe's removeBlockEntity): its session is over.
        // SigilSessions.altarGone, not SigilAltars.removed: that one counts block removals only
        if (level instanceof ServerLevel server) SigilSessions.altarGone(server, worldPosition, false);
        super.setRemoved();
    }

    /** NeoForge calls this when the chunk unloads (an extension method of BlockEntity, not in the vanilla jar the build compiles against). */
    public void onChunkUnloaded() {
        forget();
        if (level instanceof ServerLevel server) SigilSessions.altarGone(server, worldPosition, false);
    }
}
