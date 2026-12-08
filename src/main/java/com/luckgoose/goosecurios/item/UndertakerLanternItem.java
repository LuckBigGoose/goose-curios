package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.malum.UndertakerState;
import com.luckgoose.goosecurios.config.UndertakerLanternConfig;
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
 * 葬仪师的提灯 - 灵灾（Malum）活体剥魂与九系魂阵送葬饰品
 */
public class UndertakerLanternItem extends Item implements ICurioItem {

    public UndertakerLanternItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withStyle(ChatFormatting.LIGHT_PURPLE);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return true;
    }

    @Override
    public void onEquip(SlotContext context, ItemStack previous, ItemStack stack) {
        // 葬仪师的提灯暂未完成，功能代码先注释停用（仅保留显示与佩戴）
        // requestRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        // 葬仪师的提灯暂未完成，功能代码先注释停用（仅保留显示与佩戴）
        // requestRefresh(context);
    }

    private static void requestRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player) {
            UndertakerState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.wip"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.lore.2"));
        tooltip.add(Component.empty());

        if (level != null && level.isClientSide && isShiftDownClient()) {
            addDetailedTooltip(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3"));
            tooltip.add(Component.empty());
            tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.hold_shift"));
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

    private void addDetailedTooltip(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1.detail1",
                pct(UndertakerLanternConfig.HP_RATIO_PER_EXTRACTION.get()),
                ComponentUtils.gold(UndertakerLanternConfig.SPIRITS_PER_EXTRACTION.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1.detail2",
                ComponentUtils.gold(UndertakerLanternConfig.MAX_ACTIVE_FIELD_SPIRITS.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2.detail1",
                pct(UndertakerLanternConfig.ATTACK_SPEED_PER_STACK.get()),
                pct(UndertakerLanternConfig.ARMOR_PENETRATION_PER_STACK.get()),
                ComponentUtils.gold(UndertakerLanternConfig.MAX_CADENCE_STACKS.get()),
                ComponentUtils.seconds(UndertakerLanternConfig.CADENCE_DURATION_TICKS.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2.detail2",
                ComponentUtils.gold(String.format(Locale.ROOT, "%.1f", UndertakerLanternConfig.SWEEP_DETONATE_RADIUS.get()))));
        // 九大灵灾精魂专属横扫引爆效果
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.wicked",
                pct(UndertakerLanternConfig.WICKED_BURST_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.WICKED_ARMOR_REDUCTION_PER_STACK.get()),
                pct(UndertakerLanternConfig.WICKED_VULNERABILITY_PER_STACK.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.sacred",
                pct(UndertakerLanternConfig.SACRED_HEAL_MAX_HP_RATIO.get()),
                pct(UndertakerLanternConfig.SACRED_TARGET_MAX_HP_DAMAGE_RATIO.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.arcane",
                pct(UndertakerLanternConfig.ARCANE_BOMBARD_ATTACK_MULTIPLIER.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.infernal",
                pct(UndertakerLanternConfig.INFERNAL_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.INFERNAL_MISSING_HP_RATIO.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.earthen",
                pct(UndertakerLanternConfig.EARTHEN_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.EARTHEN_SHIELD_MAX_HP_RATIO.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.aerial",
                pct(UndertakerLanternConfig.AERIAL_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.AERIAL_SPEED_PER_STACK.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.aqueous",
                pct(UndertakerLanternConfig.AQUEOUS_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.AQUEOUS_WEAKEN_SLOW_PER_STACK.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.eldritch",
                pct(UndertakerLanternConfig.ELDRITCH_ATTACK_MULTIPLIER.get())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.umbral",
                pct(UndertakerLanternConfig.UMBRAL_ATTACK_MULTIPLIER.get()),
                pct(UndertakerLanternConfig.UMBRAL_TARGET_MAX_HP_RATIO.get())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3.detail2",
                ComponentUtils.seconds(UndertakerLanternConfig.SPIRIT_EXPIRE_TICKS.get()),
                pct(UndertakerLanternConfig.HOST_DEVOUR_HEAL_MAX_HP_RATIO.get()),
                pct(UndertakerLanternConfig.HOST_FRENZY_ATTACK_PER_STACK.get()),
                pct(UndertakerLanternConfig.HOST_FRENZY_SPEED_PER_STACK.get())));
    }
}
