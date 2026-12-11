package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.ComponentUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;
import java.util.Locale;

/**
 * 寸鞘·明镜见切饰品物品类
 */
public class IaijutsuIroncladItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.AQUA);

    public IaijutsuIroncladItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(this.getDescriptionId()).setStyle(NAME_STYLE);
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity == null) {
            return true;
        }
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findCurios(this).stream().noneMatch(existing ->
                        !(existing.slotContext().identifier().equals(slotContext.identifier())
                                && existing.slotContext().index() == slotContext.index())))
                .orElse(true);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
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
        LivingEntity entity = context.entity();
        if (entity != null && !entity.level().isClientSide()
                && com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat.isLoaded()) {
            IaijutsuIroncladState.requestEquipmentRefresh(entity.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.lore.2"));
        tooltip.add(Component.empty());

        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.hold_shift"));
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.open_settings"));
        }
    }

    private static boolean isShiftDownClient() {
        return FMLEnvironment.dist.isClient() && ClientUtils.isShiftKeyDown();
    }

    private static String formatCompactNumber(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0E-4D) {
            return String.valueOf(Math.round(value));
        }
        String twoDec = String.format(Locale.ROOT, "%.2f", value);
        return twoDec.endsWith("0") ? twoDec.substring(0, twoDec.length() - 1) : twoDec;
    }

    private static String formatDurationSeconds(int ticks) {
        double sec = ticks / 20.0D;
        if (Math.abs(sec - Math.rint(sec)) < 1.0E-4D) {
            return String.format(Locale.ROOT, "%.1f", sec);
        }
        String twoDec = String.format(Locale.ROOT, "%.2f", sec);
        return twoDec.endsWith("0") ? twoDec.substring(0, twoDec.length() - 1) : twoDec;
    }

    private void addDetailedTooltip(List<Component> tooltip) {
        addDetailedTooltip(tooltip, IaijutsuIroncladState.getClientParams());
    }

    public static void addDetailedTooltip(List<Component> tooltip, IaijutsuIroncladState.Params params) {
        int perfTicks = params.perfectWindowTicks();
        int precTicks = Math.max(perfTicks + 1, params.preciseWindowTicks());

        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail1",
                ComponentUtils.gold(formatCompactNumber(params.pressurePerSecond())),
                ComponentUtils.gold(params.effectiveAutoPressureCap()),
                ComponentUtils.gold(params.guardPressureGain()),
                ComponentUtils.gold(params.effectiveExtraPressureCap())));
        boolean hasNaturalWindowBonus = params.naturalPreciseWindowBonusTicks() > 0 && params.effectiveAutoPressureCap() > 0;
        boolean hasExtraWindowBonus = params.extraPerfectWindowBonusTicks() > 0 && params.effectiveExtraPressureCap() > 0;
        if (hasNaturalWindowBonus && hasExtraWindowBonus) {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail2",
                    ComponentUtils.gold(Math.max(1, params.naturalPreciseWindowStepStacks())),
                    ComponentUtils.gold(formatDurationSeconds(params.naturalPreciseWindowBonusTicks())),
                    ComponentUtils.gold(Math.max(1, params.extraPerfectWindowStepStacks())),
                    ComponentUtils.gold(formatDurationSeconds(params.extraPerfectWindowBonusTicks()))));
        } else if (hasNaturalWindowBonus) {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail2_natural",
                    ComponentUtils.gold(Math.max(1, params.naturalPreciseWindowStepStacks())),
                    ComponentUtils.gold(formatDurationSeconds(params.naturalPreciseWindowBonusTicks()))));
        } else if (hasExtraWindowBonus) {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail2_extra",
                    ComponentUtils.gold(Math.max(1, params.extraPerfectWindowStepStacks())),
                    ComponentUtils.gold(formatDurationSeconds(params.extraPerfectWindowBonusTicks()))));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail3"));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.2.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.2.detail2",
                ComponentUtils.gold(formatCompactNumber(params.aggroRadius()))));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.detail_rule",
                ComponentUtils.gold(formatDurationSeconds(params.counterLeftClickWindowTicks()))));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.perfect",
                ComponentUtils.gold(formatDurationSeconds(perfTicks))));
        String perfectSubKey = IaijutsuIroncladState.resolvePerfectSubTooltipKey(params);
        if (params.perfectCounterSaSpeedBonus() > 1.0E-4D) {
            tooltip.add(Component.translatable(perfectSubKey,
                    ComponentUtils.percent(params.perfectDamageBonusPerStack()),
                    ComponentUtils.percent(params.perfectCounterSaSpeedBonus())));
        } else {
            tooltip.add(Component.translatable(perfectSubKey,
                    ComponentUtils.percent(params.perfectDamageBonusPerStack())));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.precise",
                ComponentUtils.gold(formatDurationSeconds(perfTicks)),
                ComponentUtils.gold(formatDurationSeconds(precTicks)),
                ComponentUtils.percent(params.preciseDamageReduction())));
        String preciseSubKey = IaijutsuIroncladState.resolvePreciseSubTooltipKey(params);
        if (params.preciseCounterSaSpeedBonus() > 1.0E-4D) {
            tooltip.add(Component.translatable(preciseSubKey,
                    ComponentUtils.percent(params.preciseDamageBonusPerStack()),
                    ComponentUtils.percent(params.preciseCounterSaSpeedBonus())));
        } else {
            tooltip.add(Component.translatable(preciseSubKey,
                    ComponentUtils.percent(params.preciseDamageBonusPerStack())));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.normal",
                ComponentUtils.gold(formatDurationSeconds(precTicks)),
                ComponentUtils.percent(params.normalDamageReduction())));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.chain"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.3.chain_sub",
                ComponentUtils.percent(params.chainDamageBonusPerSuccess())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail1",
                ComponentUtils.gold(params.normalGuardMaxHits()),
                ComponentUtils.gold(formatDurationSeconds(params.staggerDurationTicks())),
                ComponentUtils.percent(params.staggerExtraDamage())));
        tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail2",
                ComponentUtils.percent(params.unguardedExtraDamage())));
        if (params.unguardedPressureDamageReductionPerStack() > 1.0E-4D) {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail2_sub",
                    ComponentUtils.percent(params.unguardedPressureDamageReductionPerStack())));
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail2_sub_clear_only"));
        }
    }
}
