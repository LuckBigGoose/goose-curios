package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.config.BondWillConfig;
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

/** 邦德的意志：脱战瞄准隐匿蓄力、满值时停、未击杀冷却惩罚（TACZ 联动饰品）。 */
public class BondWillItem extends BaseGooseCurioItem {

    public BondWillItem(Properties properties) {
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
            BondWillState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.bond_will.lore.1",
                "tooltip.goose_curios.bond_will.lore.2", "",
                "tooltip.goose_curios.bond_will.lore.3", "");
        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedEffects(tooltip);
        } else {
            addTranslationLines(tooltip,
                    "tooltip.goose_curios.bond_will.ability.1",
                    "tooltip.goose_curios.bond_will.ability.2",
                    "tooltip.goose_curios.bond_will.ability.3",
                    "tooltip.goose_curios.bond_will.ability.4", "",
                    "tooltip.goose_curios.bond_will.hold_shift");
        }
    }

    private void addDetailedEffects(List<Component> tooltip) {
        BondWillConfig.Params params = BondWillConfig.effective();
        addTranslationLines(tooltip,
                "tooltip.goose_curios.bond_will.ability.1",
                "tooltip.goose_curios.bond_will.ability.1.detail", "",
                "tooltip.goose_curios.bond_will.ability.2");
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.2.detail",
                ComponentUtils.percent(params.bonusPerSecond()),
                ComponentUtils.percent(params.maxBonus())));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.3.detail",
                ComponentUtils.gold((int) params.timeStopRadius()),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", params.timeStopDuration() / 20.0))));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.4.detail",
                ComponentUtils.percent(params.cooldownDamageReduction()),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", params.outOfCombatTicks() / 20.0))));
    }
}
