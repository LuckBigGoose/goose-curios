package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import com.luckgoose.goosecurios.util.ComponentUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;

import java.util.List;

/** 焚书者的舌钉：铁之咒语与魔法零吟唱近身过载饰品。 */
public class BookburnerTongueStudItem extends BaseGooseCurioItem {

    public BookburnerTongueStudItem(Properties properties) {
        super(properties);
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
        if (context.entity() instanceof ServerPlayer player && IronsCompat.isLoaded()) {
            BookburnerState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.bookburner.lore.1",
                "tooltip.goose_curios.bookburner.lore.2", "");
        if ((level == null || level.isClientSide) && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            addTranslationLines(tooltip,
                    "tooltip.goose_curios.bookburner.ability.1",
                    "tooltip.goose_curios.bookburner.ability.2",
                    "tooltip.goose_curios.bookburner.ability.3", "",
                    "tooltip.goose_curios.bookburner.hold_shift");
        }
    }

    private void addDetailedTooltip(List<Component> tooltip) {
        BookburnerState.Params params = BookburnerState.getClientParams();
        double maxRange = Math.max(0.5D, params.maxEffectiveRangeBlocks());
        double peakRange = Math.min(maxRange, Math.max(0.1D, params.peakRangeBlocks()));

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1"));
        double invertRatio = params.castTimeReductionInvertRatio();
        if (Math.abs(invertRatio - 1.0D) <= 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail1"));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail1_ratio",
                    coloredPercent(invertRatio, ChatFormatting.GOLD)));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.1.detail2",
                ComponentUtils.gold(formatCompactNumber(Math.max(0.01D, params.castTimeBonusStepSeconds()))),
                coloredPercent(params.castTimeBonusPerStep(), ChatFormatting.GOLD),
                coloredPercent(params.maxCastTimeBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail1",
                ComponentUtils.gold(formatCompactNumber(peakRange)),
                coloredPercent(params.pointBlankPeakBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail2",
                coloredPercent(params.edgeMinMultiplier(), ChatFormatting.RED),
                ComponentUtils.gold(formatCompactNumber(maxRange))));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3"));
        double maxCdr = params.maxAllowedCooldownReduction();
        if (maxCdr <= 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail1"));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail1_cap",
                    coloredPercent(maxCdr, ChatFormatting.GOLD)));
        }
        double borrowStep = Math.max(0.01D, params.cooldownBorrowStepSeconds());
        if (Math.abs(borrowStep - 1.0D) <= 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail2",
                    coloredPercent(params.hpCostPerCooldownStep(), ChatFormatting.RED)));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail2_step",
                    ComponentUtils.gold(formatCompactNumber(borrowStep)),
                    coloredPercent(params.hpCostPerCooldownStep(), ChatFormatting.RED)));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail3",
                coloredPercent(params.nonChantedDamagePenalty(), ChatFormatting.RED)));
    }
}
