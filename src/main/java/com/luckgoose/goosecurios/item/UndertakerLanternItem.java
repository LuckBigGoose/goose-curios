package com.luckgoose.goosecurios.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** 葬仪师的提灯（未实装占位饰品，保留物品 ID 防止旧存档丢物）。 */
public class UndertakerLanternItem extends BaseGooseCurioItem {

    public UndertakerLanternItem(Properties properties) { super(properties); }

    @Override
    protected ChatFormatting nameColor() { return ChatFormatting.LIGHT_PURPLE; }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.wip",
                "tooltip.goose_curios.undertaker.lore.1",
                "tooltip.goose_curios.undertaker.lore.2", "",
                "tooltip.goose_curios.undertaker.ability.1",
                "tooltip.goose_curios.undertaker.ability.2",
                "tooltip.goose_curios.undertaker.ability.3");
    }
}
