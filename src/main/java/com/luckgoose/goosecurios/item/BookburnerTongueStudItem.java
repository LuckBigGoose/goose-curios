package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.config.BookburnerConfig;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.ComponentUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
import java.util.Locale;

/**
 * 焚书者的舌钉 - 铁之咒语与魔法零吟唱近身过载饰品
 */
public class BookburnerTongueStudItem extends Item implements ICurioItem {

    public BookburnerTongueStudItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withStyle(ChatFormatting.RED);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return true;
    }

    @Override
    public void onEquip(SlotContext context, ItemStack previous, ItemStack stack) {
        requestRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        requestRefresh(context);
    }

    private static void requestRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player) {
            BookburnerState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.lore.2"));
        tooltip.add(Component.empty());

        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.hold_shift"));
        }
    }

    private static boolean isShiftDownClient() {
        return FMLEnvironment.dist.isClient() && ClientUtils.isShiftKeyDown();
    }

    private void addDetailedTooltip(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1"));
        double invertRatio = BookburnerConfig.CAST_TIME_REDUCTION_INVERT_RATIO.get();
        if (Math.abs(invertRatio - 1.0D) <= 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail1"));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail1_ratio",
                    ComponentUtils.percent(invertRatio)));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail2",
                ComponentUtils.percent(BookburnerConfig.CAST_TIME_BONUS_PER_SECOND.get()),
                ComponentUtils.percent(BookburnerConfig.MAX_CAST_TIME_BONUS.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail1",
                ComponentUtils.gold(String.format(Locale.ROOT, "%.0f", BookburnerConfig.PEAK_RANGE_BLOCKS.get())),
                ComponentUtils.percent(BookburnerConfig.POINT_BLANK_PEAK_BONUS.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail2",
                ComponentUtils.percent(BookburnerConfig.EDGE_MIN_MULTIPLIER.get()),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.0f", BookburnerConfig.MAX_EFFECTIVE_RANGE_BLOCKS.get()))));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3"));
        double maxCdr = BookburnerConfig.MAX_ALLOWED_COOLDOWN_REDUCTION.get();
        if (maxCdr <= 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail1"));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail1_cap",
                    ComponentUtils.percent(maxCdr)));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail2",
                ComponentUtils.seconds(BookburnerConfig.OVERHEAT_DURATION_TICKS.get()),
                ComponentUtils.gold(BookburnerConfig.MAX_OVERHEAT_STACKS.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail3",
                ComponentUtils.percent(BookburnerConfig.BASE_HP_BURN_RATIO.get()),
                ComponentUtils.percent(BookburnerConfig.EXTRA_HP_BURN_PER_STACK.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail4",
                ComponentUtils.gold(String.format(Locale.ROOT, "%.1f", BookburnerConfig.SHIELD_CONVERSION_RATIO.get())),
                ComponentUtils.seconds(BookburnerConfig.SHIELD_DURATION_TICKS.get())));
    }
}
