package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.tacz.CyberPsychosisState;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.util.ClientUtils;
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
import java.util.Locale;

/** 赛博精神病：TACZ 枪械概率累积爆头饰品。 */
public class CyberPsychosisItem extends BaseGooseCurioItem {

    public CyberPsychosisItem(Properties properties) {
        super(properties);
    }

    @Override
    public void onEquip(SlotContext context, ItemStack previous, ItemStack stack) {
        requestEquipmentRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        requestEquipmentRefresh(context);
    }

    private static void requestEquipmentRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player) {
            CyberPsychosisState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.cyber_psychosis.lore.1",
                "tooltip.goose_curios.cyber_psychosis.lore.2",
                "tooltip.goose_curios.cyber_psychosis.lore.3",
                "tooltip.goose_curios.cyber_psychosis.effect.1", "");
        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedEffects(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.cyber_psychosis.hold_shift"));
        }
    }

    private void addDetailedEffects(List<Component> tooltip) {
        CyberPsychosisConfig.Params params = CyberPsychosisConfig.effective();
        tooltip.add(Component.translatable("tooltip.goose_curios.cyber_psychosis.effect.2",
                goldFmt("%.0f", params.initialChance() * 100.0D)));
        tooltip.add(Component.translatable("tooltip.goose_curios.cyber_psychosis.effect.2.detail1",
                goldFmt("%.0f", params.chanceIncrement() * 100.0D),
                goldFmt("%.0f", params.maxChance() * 100.0D)));
        tooltip.add(Component.translatable("tooltip.goose_curios.cyber_psychosis.effect.2.detail2",
                goldFmt("%.0f", params.initialChance() * 100.0D)));
        tooltip.add(Component.translatable("tooltip.goose_curios.cyber_psychosis.effect.3",
                ComponentUtils.seconds(params.resetAfterTicks())));
        double luckReduction = CyberPsychosisState.getLuckReduction(ClientUtils.getCyberPsychosisLuck(), params);
        String key = luckReduction < -1.0E-6D
                ? "tooltip.goose_curios.cyber_psychosis.effect.4.bonus"
                : "tooltip.goose_curios.cyber_psychosis.effect.4";
        tooltip.add(Component.translatable(key,
                goldFmt("%.2f", params.luckPerPenaltyStep()),
                goldFmt("%.2f", params.initialChanceReductionPerStep() * 100.0D),
                goldFmt("%.2f", Math.abs(luckReduction < -1.0E-6D ? luckReduction : Math.max(0.0D, luckReduction)) * 100.0D)));
    }

    private static Component goldFmt(String pattern, double value) {
        return ComponentUtils.gold(String.format(Locale.ROOT, pattern, value));
    }
}
