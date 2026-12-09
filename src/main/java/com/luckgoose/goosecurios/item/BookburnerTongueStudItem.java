package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.ComponentUtils;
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
import java.util.Locale;

/**
 * 焚书者的舌钉 - 铁之咒语与魔法零吟唱近身过载饰品
 */
public class BookburnerTongueStudItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.RED);

    public BookburnerTongueStudItem(Properties properties) {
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
        requestRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        requestRefresh(context);
    }

    private static void requestRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player
                && com.luckgoose.goosecurios.compat.irons.IronsCompat.isLoaded()) {
            BookburnerState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.lore.2"));
        tooltip.add(Component.empty());

        if ((level == null || level.isClientSide) && isShiftDownClient()) {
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
                ComponentUtils.gold(formatDecimal(Math.max(0.01D, params.castTimeBonusStepSeconds()))),
                coloredPercent(params.castTimeBonusPerStep(), ChatFormatting.GOLD),
                coloredPercent(params.maxCastTimeBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail1",
                ComponentUtils.gold(formatDecimal(peakRange)),
                coloredPercent(params.pointBlankPeakBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.2.detail2",
                coloredPercent(params.edgeMinMultiplier(), ChatFormatting.RED),
                ComponentUtils.gold(formatDecimal(maxRange))));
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
                    ComponentUtils.gold(formatDecimal(borrowStep)),
                    coloredPercent(params.hpCostPerCooldownStep(), ChatFormatting.RED)));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.bookburner.ability.3.detail3",
                coloredPercent(params.nonChantedDamagePenalty(), ChatFormatting.RED)));
    }

    private static Component coloredPercent(double value, ChatFormatting color) {
        return Component.literal(formatDecimal(value * 100.0D) + "%").withStyle(color);
    }

    private static String formatDecimal(double value) {
        if (Math.abs(value - Math.rint(value)) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        double rounded1 = Math.rint(value * 10.0D) / 10.0D;
        if (Math.abs(value - rounded1) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
