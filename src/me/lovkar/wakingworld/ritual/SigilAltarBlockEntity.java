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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the Sigil Altar remembers: who kneels at it, and nothing else (sigil plan 5.1). It is a block entity only so that the renderer
 * and the hand hiding of a later chunk have somewhere to look. It <b>stores nothing on disk</b>: {@link #saveAdditional} writes no key,
 * so a reloaded or freshly loaded altar is always empty. The one field, {@code occupant}, is set and cleared only through
 * {@link #showOccupant} (the session code of W10, and the probes as a test seam) and travels only in the update tag and the update
 * packet. It is not a container and has no item capability: hoppers and pipes see nothing. The spear's ledger stays the only truth.
 *
 * <p>On a client the block entity keeps an index occupant -> altar, updated as the tag arrives and cleared when the altar is removed
 * or its chunk unloads; the hand hiding of the client reads only that index.</p>
 */
public class SigilAltarBlockEntity extends BlockEntity {
    /** How often the server asks whether the occupant still has a session here. */
    public static final int HEAL_INTERVAL = 20;
    private static final String OCCUPANT = "Occupant";
    private static final String VACANT = "Vacant";

    /** The client's index: the player kneeling at an altar -> that altar. Only touched on the client thread. */
    private static final Map<UUID, GlobalPos> CLIENT_INDEX = new HashMap<>();

    /** Transient on purpose: never in {@link #saveAdditional}. */
    private UUID occupant;
    private int healTimer;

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
        return CLIENT_INDEX.get(player);
    }

    /** Forgets every altar this client knew (a new world, a logout). */
    public static void clearClientIndex() {
        CLIENT_INDEX.clear();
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

    /** Client only: keeps {@link #CLIENT_INDEX} in step with this altar's occupant. */
    private void reindex() {
        if (level == null || !level.isClientSide) return;
        GlobalPos here = GlobalPos.of(level.dimension(), worldPosition);
        CLIENT_INDEX.values().removeIf(here::equals);
        if (occupant != null) CLIENT_INDEX.put(occupant, here);
    }

    private void forget() {
        if (level == null || !level.isClientSide) return;
        GlobalPos here = GlobalPos.of(level.dimension(), worldPosition);
        CLIENT_INDEX.values().removeIf(here::equals);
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
