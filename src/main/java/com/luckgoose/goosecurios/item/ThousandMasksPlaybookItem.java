package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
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

/** 倦怠剧场的千面戏谱：六幕跨流派变奏连携护符。 */
public class ThousandMasksPlaybookItem extends BaseGooseCurioItem {

    public ThousandMasksPlaybookItem(Properties properties) { super(properties); }

    @Override
    protected ChatFormatting nameColor() { return ChatFormatting.GOLD; }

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
            PlaybookState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        addTranslationLines(tooltip,
                "tooltip.goose_curios.playbook.lore.1",
                "tooltip.goose_curios.playbook.lore.2", "");
        if ((level == null || level.isClientSide) && isShiftDownClient()) {
            addDetailedTooltip(tooltip, PlaybookState.getClientParams());
        } else {
            addTranslationLines(tooltip,
                    "tooltip.goose_curios.playbook.ability.1",
                    "tooltip.goose_curios.playbook.ability.2",
                    "tooltip.goose_curios.playbook.ability.3",
                    "tooltip.goose_curios.playbook.ability.4", "",
                    "tooltip.goose_curios.playbook.hold_shift",
                    "tooltip.goose_curios.playbook.open_settings");
        }
    }

    public static void addDetailedTooltip(List<Component> tooltip, PlaybookState.Params params) {
        int finaleStyles = params.finaleRequiredStyles();

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail1"));
        if (params.quickSwapNoWindupEnabled() && params.quickSwapWindowTicks() > 0) {
            if (params.quickSwapMinTier() == PlaybookState.Tier.NONE) {
                tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail4_any",
                        ComponentUtils.seconds(params.quickSwapWindowTicks())));
            } else {
                tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail4",
                        ComponentUtils.gold(params.quickSwapMinTier().label()),
                        ComponentUtils.seconds(params.quickSwapWindowTicks())));
            }
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail2",
                coloredPercent(params.tierSBonus(), ChatFormatting.GOLD),
                coloredPercent(params.tierSsBonus(), ChatFormatting.GOLD),
                coloredPercent(params.tierSssBonus(), ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail3",
                coloredPercent(params.variationSsMissingHealRatio(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2.detail1",
                ComponentUtils.seconds(params.peakDamageMemoryTicks()),
                coloredPercent(params.echoFloorB(), ChatFormatting.GOLD),
                coloredPercent(params.echoFloorSs(), ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        double manaPerMask = params.finaleManaRestoreRatio() * 0.5D;
        int soulsPerMask = Math.max(1, params.finaleSoulRestoreAmount() / 2);

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail1",
                ComponentUtils.gold(String.valueOf(finaleStyles)),
                coloredPercent(params.finaleBurstRatio(), ChatFormatting.GOLD),
                ComponentUtils.gold(String.valueOf(PlaybookEventHandler.FINALE_MASK_COUNT))));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail2",
                ComponentUtils.seconds(params.encoreDurationTicks()),
                coloredPercent(params.tierSssBonus(), ChatFormatting.GOLD)));
        addTranslationLines(tooltip,
                "tooltip.goose_curios.playbook.ability.3.detail3",
                "tooltip.goose_curios.playbook.ability.3.detail4");
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail5",
                coloredPercent(PlaybookEventHandler.FINALE_SLASHBLADE_INTENT_PER_MASK, ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail6",
                coloredPercent(manaPerMask, ChatFormatting.GOLD)));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail7",
                ComponentUtils.gold(String.valueOf(soulsPerMask))));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail8",
                coloredPercent(PlaybookEventHandler.FINALE_HEAL_RATIO_PER_MASK, ChatFormatting.GOLD)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4.detail1",
                ComponentUtils.seconds(params.actWindowTicks()),
                ComponentUtils.gold(String.valueOf(params.graceSameStyleActs())),
                coloredPercent(params.fatiguePenaltyPerAct(), ChatFormatting.RED),
                coloredPercent(params.minFatigueMultiplier(), ChatFormatting.RED)));
    }
}
