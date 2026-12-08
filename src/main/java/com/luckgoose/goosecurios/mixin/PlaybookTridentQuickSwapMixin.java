package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【千面变奏 · 切招无前摇（远矢 - 三叉戟）】：
 * 起手推进满蓄视觉并记录真实开始 tick；松手时仅在实际不足 10 tick 且满足投掷/激流条件时消耗瞬切资格，
 * 手动蓄满不误耗，瞬切过期或旱地激流时回退提前推进的蓄力值。
 */
@Mixin(TridentItem.class)
public abstract class PlaybookTridentQuickSwapMixin {

    @Inject(method = "use", at = @At("RETURN"))
    private void goose_curios$instantTridentChargeOnUse(Level level, Player player, InteractionHand hand,
                                                        CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (player == null || !player.isUsingItem()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, stack, TridentItem.THROW_THRESHOLD_TIME);
    }

    @ModifyVariable(method = "releaseUsing", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int goose_curios$instantTridentRelease(int timeLeft, ItemStack stack, Level level,
                                                   LivingEntity entity, int originalTimeLeft) {
        if (!(entity instanceof Player player)) {
            return timeLeft;
        }
        int useDuration = ((TridentItem) (Object) this).getUseDuration(stack);
        PlaybookQuickSwapHooks.RangedReleaseDecision decision = PlaybookQuickSwapHooks.prepareRangedRelease(
                player, stack, timeLeft, TridentItem.THROW_THRESHOLD_TIME, useDuration
        );
        if (!decision.skippedWindup()) {
            return decision.adjustedTimeLeft();
        }
        int riptide = EnchantmentHelper.getRiptide(stack);
        if (riptide > 0 && !player.isInWaterOrRain()) {
            return Math.min(useDuration, timeLeft + TridentItem.THROW_THRESHOLD_TIME);
        }
        if (PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.VANILLA_ARROW)) {
            return decision.adjustedTimeLeft();
        }
        return Math.min(useDuration, timeLeft + TridentItem.THROW_THRESHOLD_TIME);
    }
}
