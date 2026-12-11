package com.luckgoose.goosecurios.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;

/**
 * 葬仪师的提灯（未实装占位饰品，保留物品 ID 防止旧存档丢物）。
 */
public class UndertakerLanternItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.LIGHT_PURPLE);

    public UndertakerLanternItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(this.getDescriptionId()).setStyle(NAME_STYLE);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.wip"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.lore.2"));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3"));
    }
}
