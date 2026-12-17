package me.lovkar.wakingworld.item;

import me.lovkar.wakingworld.titanspear.SpearMark;
import me.lovkar.wakingworld.titanspear.SpearRules;
import me.lovkar.wakingworld.titanspear.SpearState;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The Titan's Void Spear: the Titan's prize, numbered and engraved with its winner's name (plan 2.6). For now
 * it is a plain item with its record: the state the server keeps on it, and the tooltip. The weapon itself
 * (melee, throw, rift) comes later.
 */
public class TitanSpearItem extends Item {
    public TitanSpearItem(Properties properties) {
        super(properties);
    }

    /** The server keeps the synced state up to date (written only when it changes): the client reads only that. */
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level instanceof ServerLevel server) TitanSpears.refreshState(stack, server.getServer());
    }

    /** Copy number, engraving, lore, the hold-to-throw hint, and whether it is hollow - in that order. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        SpearMark mark = stack.get(WakingComponents.TITAN_SPEAR_MARK.get());
        if (mark != null) {
            lines.add((mark.limited()
                    ? Component.translatable("item.wakingworld.titan_spear.copy", SpearRules.roman(mark.n()), mark.cap())
                    : Component.translatable("item.wakingworld.titan_spear.copy_free", SpearRules.roman(mark.n())))
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD));
            lines.add(Component.translatable("item.wakingworld.titan_spear.engraved", mark.ownerName())
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        }
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip2").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.wakingworld.titan_spear.tooltip3").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        SpearState state = stack.getOrDefault(WakingComponents.TITAN_SPEAR_STATE.get(), SpearState.OK);
        if (state == SpearState.HOLLOW_UNWON) {
            lines.add(Component.translatable("item.wakingworld.titan_spear.hollow_unwon").withStyle(ChatFormatting.DARK_RED));
        } else if (state == SpearState.HOLLOW_STALE) {
            lines.add(Component.translatable("item.wakingworld.titan_spear.hollow_stale").withStyle(ChatFormatting.DARK_RED));
        }
    }
}
