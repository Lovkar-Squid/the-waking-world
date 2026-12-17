package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.WakingWorld;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's item data components: the Titan's Void Spear's mark and state (plan 2.6). Both are saved and synced. */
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

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }
}
