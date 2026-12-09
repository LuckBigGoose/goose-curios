package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.config.BondWillConfig;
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
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;
import java.util.Locale;

/**
 * 邦德的意志 - 核心物品类
 * 
 * 【设计理念】
 * 这是一个基于TACZ枪械模组的时间操控类饰品。
 * 核心机制是通过"脱离战斗 + 瞄准状态"触发隐身并积累伤害加成，达到满值后触发短暂的"时间停止"效果。
 * 
 * 【核心机制】
 * 1. 潜行隐身：脱战状态下使用枪械瞄准可进入隐身状态（BondVanishing效果）
 * 2. 伤害累积：隐身期间每秒增加伤害加成（默认5%/秒，上限100%）
 * 3. 时停效果：伤害加成达到100%时进入时停状态，周围 timeStopRadius（配置项，默认30格）内的非玩家实体被冻结
 * 4. 冷却惩罚：造成有效枪械伤害且未完成击杀后进入冷却期，期间造成的伤害降低90%
 * 
 * 【状态流转】
 * 正常 -> 脱战+瞄准 -> 隐身+蓄力 -> 伤害加成100% -> 时停 -> 造成有效枪械伤害 -> 冷却惩罚 -> 正常
 * 
 * 【与TACZ枪械模组的集成】
 * - 检测玩家的瞄准进度（getSynAimingProgress）
 * - 在最终伤害事件中处理TACZ枪械伤害，只有最终伤害大于0才进入战斗
 * - 在时停状态下允许玩家继续开火
 * 
 * @author luckgoose
 * @see BondWillState 状态管理器
 * @see BondWillTaczEvents 事件处理器
 * @see BondWillTimeStopManager 时停效果管理器
 */
public class BondWillItem extends Item implements ICurioItem {

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.RED);

    public BondWillItem(Properties properties) {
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
        requestEquipmentRefresh(context);
    }

    @Override
    public void onUnequip(SlotContext context, ItemStack next, ItemStack stack) {
        requestEquipmentRefresh(context);
    }

    private static void requestEquipmentRefresh(SlotContext context) {
        if (context.entity() instanceof ServerPlayer player) {
            // Curios also calls this while shrinking slots, before removing the stack.
            // Recount once after all callbacks have finished instead of incrementing/decrementing.
            BondWillState.requestEquipmentRefresh(player.getUUID());
        }
    }

    /**
     * 添加物品提示信息
     * 
     * 【显示逻辑】
     * - 普通状态：显示简略效果描述 + "按住Shift查看详情"提示
     * - 按住Shift：显示详细效果描述，包含配置文件中的具体数值
     * 
     * 【提示内容】
     * 1. 阴影中的幽灵：瞄准时获得隐匿
     * 2. 耐心者的馈赠：静候时获得增伤
     * 3. 谢幕前的完美：蓄满时获得屏息
     * 4. 失手后的代价：有效伤害未击杀后获得破绽
     */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        // Lore 装饰文字
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.lore.2"));
        tooltip.add(Component.empty()); // 空行 (原 lore.2a)
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.lore.3"));
        tooltip.add(Component.empty()); // 空行 (原 lore.4)
        
        // 如果按住Shift，显示详细信息
        if (level != null && level.isClientSide && isShiftKeyDownClient()) {
            addDetailedEffects(tooltip);
        } else {
            // 简略版本 - 只显示能力名称
            tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.2"));
            tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.4"));
            tooltip.add(Component.empty());
            // 提示信息 - 仅在未按 Shift 时显示
            tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.hold_shift"));
        }
    }
    
    /**
     * 检测Shift键是否按下（客户端专用）
     * 
     * @return Shift键是否按下
     */
    private static boolean isShiftKeyDownClient() {
        return net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient() 
            && ClientUtils.isShiftKeyDown();
    }

    /**
     * 添加详细效果描述（按住Shift时显示）
     * 
     * 【数值来源】
     * 所有数值从BondWillConfig配置文件读取，方便服务器管理员调整平衡性：
     * - OUT_OF_COMBAT_TICKS: 脱战判定时间
     * - BONUS_PER_SECOND: 每秒伤害加成增长率
     * - MAX_BONUS: 最大伤害加成
     * - TIME_STOP_RADIUS: 时停范围
     * - TIME_STOP_DURATION: 时停持续时间
     * - COOLDOWN_DAMAGE_REDUCTION: 冷却期间的伤害削减
     */
    private void addDetailedEffects(List<Component> tooltip) {
        BondWillConfig.Params params = BondWillConfig.effective();
        // 能力1：阴影中的幽灵
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.1.detail"));
        tooltip.add(Component.empty());
        
        // 能力2：耐心者的馈赠
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.2.detail",
                ComponentUtils.percent(params.bonusPerSecond()),
                ComponentUtils.percent(params.maxBonus())));
        tooltip.add(Component.empty());
        
        // 能力3：谢幕前的完美
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.3.detail",
                ComponentUtils.gold((int) params.timeStopRadius()),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", params.timeStopDuration() / 20.0))));
        tooltip.add(Component.empty());
        
        // 能力4：失手后的代价
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.bond_will.ability.4.detail",
                ComponentUtils.percent(params.cooldownDamageReduction()),
                ComponentUtils.gold(String.format(Locale.ROOT, "%.2f", params.outOfCombatTicks() / 20.0))));
    }

}
