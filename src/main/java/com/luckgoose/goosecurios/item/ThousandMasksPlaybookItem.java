package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.config.ThousandMasksConfig;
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
 * 倦怠剧场的千面戏谱 - 六幕跨流派变奏连携护符
 */
public class ThousandMasksPlaybookItem extends Item implements ICurioItem {

    public ThousandMasksPlaybookItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withStyle(ChatFormatting.GOLD);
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

        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.playbook.hold_shift"));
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
        int finaleStyles = CombatStyleAvailability.resolveEffectiveFinaleTarget(
                ThousandMasksConfig.FINALE_REQUIRED_STYLES.get(),
                CombatStyleAvailability.activeCount()
        );

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.1.detail2",
                pct(ThousandMasksConfig.TIER_S_BONUS.get()),
                pct(ThousandMasksConfig.TIER_SS_BONUS.get()),
                pct(ThousandMasksConfig.TIER_SSS_BONUS.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.2.detail1",
                ComponentUtils.seconds(ThousandMasksConfig.PEAK_DAMAGE_MEMORY_TICKS.get()),
                pct(ThousandMasksConfig.ECHO_FLOOR_B.get()),
                pct(ThousandMasksConfig.ECHO_FLOOR_SS.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail1",
                ComponentUtils.gold(String.valueOf(finaleStyles)),
                pct(ThousandMasksConfig.FINALE_BURST_RATIO.get()),
                pct(ThousandMasksConfig.FINALE_MANA_RESTORE_RATIO.get()),
                ComponentUtils.gold(String.valueOf(ThousandMasksConfig.FINALE_SOUL_RESTORE_AMOUNT.get()))));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.3.detail2",
                ComponentUtils.seconds(ThousandMasksConfig.ENCORE_DURATION_TICKS.get()),
                pct(ThousandMasksConfig.TIER_SSS_BONUS.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.ability.4.detail1",
                ComponentUtils.seconds(ThousandMasksConfig.ACT_WINDOW_TICKS.get()),
                ComponentUtils.gold(String.valueOf(ThousandMasksConfig.GRACE_SAME_STYLE_ACTS.get())),
                redPct(ThousandMasksConfig.FATIGUE_PENALTY_PER_ACT.get()),
                redPct(ThousandMasksConfig.MIN_FATIGUE_MULTIPLIER.get())));
    }
}
