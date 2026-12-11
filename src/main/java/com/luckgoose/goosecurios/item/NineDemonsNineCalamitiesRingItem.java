package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.ComponentUtils;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;

import java.util.List;
import java.util.Locale;

/** 九魔·九厄：Goety 魔杖共鸣、施法共振与浮杖共释饰品。 */
public class NineDemonsNineCalamitiesRingItem extends BaseGooseCurioItem {

    public NineDemonsNineCalamitiesRingItem(Properties properties) {
        super(properties);
    }

    @Override
    public void onEquip(SlotContext slotContext, ItemStack prevStack, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity != null && !slotContext.cosmetic() && !entity.level().isClientSide) {
            if (entity instanceof ServerPlayer sp) {
                CurioPresenceIndex.refreshServerPlayer(sp);
            }
            GooseAdvancements.trigger(entity, GooseAdvancements.NINE_BLOOD_OATH);
        }
    }

    @Override
    public void onUnequip(SlotContext slotContext, ItemStack newStack, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity != null && !slotContext.cosmetic() && !entity.level().isClientSide && !newStack.is(this)) {
            if (entity instanceof ServerPlayer sp) {
                CurioPresenceIndex.refreshServerPlayerExcluding(sp, slotContext.identifier(), slotContext.index());
            }
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.nine_calamities.lore.1",
                "tooltip.goose_curios.nine_calamities.lore.2",
                "tooltip.goose_curios.nine_calamities.lore.3",
                "tooltip.goose_curios.nine_calamities.oath", "");
        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedEffects(tooltip);
        } else {
            addTranslationLines(tooltip,
                    "tooltip.goose_curios.nine_calamities.ability.1",
                    "tooltip.goose_curios.nine_calamities.ability.2",
                    "tooltip.goose_curios.nine_calamities.ability.3", "",
                    "tooltip.goose_curios.nine_calamities.hold_shift");
        }
    }

    private static Component percentPoint(double value) {
        return ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", value));
    }

    private void addDetailedEffects(List<Component> tooltip) {
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        int maxWands = params.maxWands();

        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.1.detail1",
                ComponentUtils.gold(ClientUtils.getNineCalamitiesWandTypeCount()),
                ComponentUtils.gold(maxWands),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", ClientUtils.getNineCalamitiesBaseBonusPercent()))));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.1.detail2",
                percentPoint(params.firstWandBonusPercent()),
                percentPoint(params.bonusDecayPerWandPercent()),
                percentPoint(params.minWandBonusPercent())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.2.detail1",
                ComponentUtils.seconds(params.castBonusDurationTicks())));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.2.detail2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.2.detail3",
                percentPoint(params.castBonusPerLayerPercent())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.3.detail1",
                ComponentUtils.gold(Math.max(0, maxWands - 1))));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.3.detail2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.ability.3.detail3",
                percentPoint(params.primaryDamageMultiplier() * 100.0D),
                percentPoint(params.secondaryDamageMultiplier() * 100.0D),
                percentPoint(params.secondarySoulCostMultiplier() * 100.0D)));
    }
}
