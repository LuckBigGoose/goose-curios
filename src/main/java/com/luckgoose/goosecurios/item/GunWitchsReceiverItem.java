package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState;
import com.luckgoose.goosecurios.compat.receiver.GunWitchsReceiverState.Params;
import com.luckgoose.goosecurios.util.ClientUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;

/**
 * 枪巫的机匣 - TACZ 枪械 × 诡厄巫法副手魔杖/聚晶全枪系质变联动饰品
 */
public class GunWitchsReceiverItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.GOLD);

    public GunWitchsReceiverItem(Properties properties) {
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
    public void onEquip(SlotContext context, ItemStack previous, ItemStack stack) {
        // 枪巫的机匣暂未完成，功能代码先注释停用（仅保留显示与佩戴）
        // requestRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        // 枪巫的机匣暂未完成，功能代码先注释停用（仅保留显示与佩戴）
        // requestRefresh(context);
    }

    private static void requestRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player) {
            GunWitchsReceiverState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.wip"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.receiver.lore.2"));
        tooltip.add(Component.empty());

        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.receiver.ability.3"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.receiver.hold_shift"));
        }
    }

    private static boolean isShiftDownClient() {
        return FMLEnvironment.dist.isClient() && ClientUtils.isShiftKeyDown();
    }

    private void addDetailedTooltip(List<Component> tooltip) {
        GunWitchsReceiverState.appendDetailedTooltip(tooltip, Params.fromConfig());
    }
}
