package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's item data components: the Titan's Void Spear's mark and state (plan 2.6), the ability, cooldowns and power
 * of round 2, the sigils' mirror and round 3's relic mirror. All are saved and synced. */
public final class WakingComponents {
    private WakingComponents() {
    }

    public static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, WakingWorld.MODID);

    /** Which copy a spear is: number, cap, scope, the claimer's engraving and the ledger token. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpearMark>> TITAN_SPEAR_MARK =
            COMPONENTS.registerComponentType("titan_spear_mark",
                    b -> b.persistent(SpearMark.CODEC).networkSynchronized(SpearMark.STREAM_CODEC));

    /** OK or hollow, set by the server; the client reads only this. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpearState>> TITAN_SPEAR_STATE =
            COMPONENTS.registerComponentType("titan_spear_state",
                    b -> b.persistent(SpearState.CODEC).networkSynchronized(SpearState.STREAM_CODEC));

    /** The selected ability, 0-4 ({@link Ability#index()}); no component means the Rift. Written by {@code SetSpearAbility}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TITAN_SPEAR_ABILITY =
            COMPONENTS.registerComponentType("titan_spear_ability",
                    b -> b.persistent(Codec.intRange(0, Ability.COUNT - 1)).networkSynchronized(ByteBufCodecs.VAR_INT));

    /**
     * Whom the Shard Volley aims at ({@link VolleyTargets#id()}, 0-3); no component means {@link VolleyTargets#ALL}. Written by
     * {@code SetVolleyTargets}. It is a plain stack component like {@link #TITAN_SPEAR_ABILITY}, so it rides every copy of the stack: the throw
     * and the recall, the ledger's snapshot (death and respawn, the bound copy) and the altar. The codec reads any integer and
     * {@link VolleyTargets#byId} turns an unknown one into All, so a spear from a newer build never fails to load.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TITAN_SPEAR_VOLLEY_TARGETS =
            COMPONENTS.registerComponentType("titan_spear_volley_targets",
                    b -> b.persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT));

    /** When each ability can be used again, and the global lock (plan 2 section 2.2). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpearReady>> TITAN_SPEAR_READY =
            COMPONENTS.registerComponentType("titan_spear_ready",
                    b -> b.persistent(SpearReady.CODEC).networkSynchronized(SpearReady.STREAM_CODEC));

    /** The ledger's mirror: Awakening level, unlocked abilities and holder; written only by {@code TitanSpears.refreshState}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpearPower>> TITAN_SPEAR_POWER =
            COMPONENTS.registerComponentType("titan_spear_power",
                    b -> b.persistent(SpearPower.CODEC).networkSynchronized(SpearPower.STREAM_CODEC));

    /**
     * The ledger's mirror of what the copy carries: the socketed elements and where each is assigned (sigil plan 6). Written only by
     * {@code TitanSpears.refreshState} (and only on a change) and {@code makeStack}; missing reads {@link SpearSigils#NONE}, so a spear
     * from before the sigils needs no migration. The server's own checks read the ledger, never this.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SpearSigils>> TITAN_SPEAR_SIGILS =
            COMPONENTS.registerComponentType("titan_spear_sigils",
                    b -> b.persistent(SpearSigils.CODEC).networkSynchronized(SpearSigils.STREAM_CODEC));

    /**
     * The ledger's mirror of the relics bound to the copy (round 3 plan 3.7): bit 0 the Void Sigil, bit 1 the Heart of the End. Written only
     * by {@code TitanSpears.refreshState} (and only on a change) and {@code makeStack}, and absent when there are none; the ledger is the
     * truth. Kept apart from {@link #TITAN_SPEAR_SIGILS}, whose derived values would reset a third field.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Integer>> TITAN_SPEAR_RELICS =
            COMPONENTS.registerComponentType("titan_spear_relics",
                    b -> b.persistent(TitanSpearLedger.RELICS_CODEC).networkSynchronized(TitanSpearLedger.RELICS_STREAM_CODEC));

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }
}
