package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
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
 * 倦怠剧场的千面戏谱 - 六幕跨流派变奏连携护符
 */
public class ThousandMasksPlaybookItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.GOLD);

    public ThousandMasksPlaybookItem(Properties properties) {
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
        if (context.entity() instanceof ServerPlayer player) {
            PlaybookState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.lore.2"));
        tooltip.add(Component.empty());

        if ((level == null || level.isClientSide) && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.hold_shift"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.open_settings"));
        }
    }

    private static boolean isShiftDownClient() {
        return FMLEnvironment.dist.isClient() && ClientUtils.isShiftKeyDown();
    }

    private static Component pct(double ratio) {
        double v = ratio * 100.0D;
        if (Math.abs(v - Math.rint(v)) < 1.0E-4D) {
            return ComponentUtils.gold(String.format(Locale.ROOT, "%.0f%%", v));
        }
        return ComponentUtils.gold(String.format(Locale.ROOT, "%.1f%%", v));
    }

    private static Component redPct(double ratio) {
        double v = ratio * 100.0D;
        if (Math.abs(v - Math.rint(v)) < 1.0E-4D) {
            return Component.literal(String.format(Locale.ROOT, "%.0f%%", v)).withStyle(ChatFormatting.RED);
        }
        return Component.literal(String.format(Locale.ROOT, "%.1f%%", v)).withStyle(ChatFormatting.RED);
    }

    private void addDetailedTooltip(List<Component> tooltip) {
        addDetailedTooltip(tooltip, PlaybookState.getClientParams());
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
                pct(params.tierSBonus()),
                pct(params.tierSsBonus()),
                pct(params.tierSssBonus())));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail3",
                pct(params.variationSsMissingHealRatio())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2.detail1",
                ComponentUtils.seconds(params.peakDamageMemoryTicks()),
                pct(params.echoFloorB()),
                pct(params.echoFloorSs())));
        tooltip.add(Component.empty());

        double manaPerMask = params.finaleManaRestoreRatio() * 0.5D;
        int soulsPerMask = Math.max(1, params.finaleSoulRestoreAmount() / 2);

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail1",
                ComponentUtils.gold(String.valueOf(finaleStyles)),
                pct(params.finaleBurstRatio()),
                ComponentUtils.gold(String.valueOf(PlaybookEventHandler.FINALE_MASK_COUNT))));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail2",
                ComponentUtils.seconds(params.encoreDurationTicks()),
                pct(params.tierSssBonus())));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail5",
                pct(PlaybookEventHandler.FINALE_SLASHBLADE_INTENT_PER_MASK)));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail6",
                pct(manaPerMask)));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail7",
                ComponentUtils.gold(String.valueOf(soulsPerMask))));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail8",
                pct(PlaybookEventHandler.FINALE_HEAL_RATIO_PER_MASK)));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4.detail1",
                ComponentUtils.seconds(params.actWindowTicks()),
                ComponentUtils.gold(String.valueOf(params.graceSameStyleActs())),
                redPct(params.fatiguePenaltyPerAct()),
                redPct(params.minFatigueMultiplier())));
    }
}
