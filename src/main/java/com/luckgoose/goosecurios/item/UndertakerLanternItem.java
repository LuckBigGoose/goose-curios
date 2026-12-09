package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.malum.UndertakerState;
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
 * 葬仪师的提灯 - 灵灾（Malum）活体剥魂与九系魂阵送葬饰品
 */
public class UndertakerLanternItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.LIGHT_PURPLE);

    public UndertakerLanternItem(Properties properties) {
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
        UndertakerState.Params p = UndertakerState.Params.fromConfig();
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1.detail1",
                pct(p.hpRatioPerExtraction()),
                ComponentUtils.gold(p.spiritsPerExtraction())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.1.detail2",
                ComponentUtils.gold(p.maxActiveFieldSpirits())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2.detail1",
                pct(p.attackSpeedPerStack()),
                pct(p.armorPenetrationPerStack()),
                ComponentUtils.gold(p.maxCadenceStacks()),
                ComponentUtils.seconds(p.cadenceDurationTicks())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.2.detail2",
                ComponentUtils.gold(String.format(Locale.ROOT, "%.1f", p.sweepDetonateRadius()))));
        // 九大灵灾精魂专属横扫引爆效果
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.wicked",
                pct(p.wickedBurstAttackMultiplier()),
                pct(p.wickedArmorReductionPerStack()),
                pct(p.wickedVulnerabilityPerStack())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.sacred",
                pct(p.sacredHealMaxHpRatio()),
                pct(p.sacredTargetMaxHpDamageRatio())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.arcane",
                pct(p.arcaneBombardAttackMultiplier())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.infernal",
                pct(p.infernalAttackMultiplier()),
                pct(p.infernalMissingHpRatio())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.earthen",
                pct(p.earthenAttackMultiplier()),
                pct(p.earthenShieldMaxHpRatio())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.aerial",
                pct(p.aerialAttackMultiplier()),
                pct(p.aerialSpeedPerStack())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.aqueous",
                pct(p.aqueousAttackMultiplier()),
                pct(p.aqueousWeakenSlowPerStack())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.eldritch",
                pct(p.eldritchAttackMultiplier())));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.spirit.umbral",
                pct(p.umbralAttackMultiplier()),
                pct(p.umbralTargetMaxHpRatio())));
        tooltip.add(Component.empty());

        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.undertaker.ability.3.detail2",
                ComponentUtils.seconds(p.spiritExpireTicks()),
                pct(p.hostDevourHealMaxHpRatio()),
                pct(p.hostFrenzyAttackPerStack()),
                pct(p.hostFrenzySpeedPerStack())));
    }
}
