package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【千面变奏 · 切招无前摇（远矢 - 弓）】：
 * <ul>
 *   <li>起手拉弓时推进满蓄视觉并记录真实开始 tick；</li>
 *   <li>松手时仅在实际不足满蓄且通过 {@code ForgeEventFactory.onArrowLoose} 与弹药校验后才消耗瞬切资格；</li>
 *   <li>若手动拉满 20 tick 则不浪费资格；若中途瞬切过期则回退提前推进的蓄力值，杜绝白嫖。</li>
 * </ul>
 */
@Mixin(BowItem.class)
public abstract class PlaybookBowQuickSwapMixin {

    @Unique
    private static final ThreadLocal<Boolean> GOOSE_CURIOS$BOW_PENDING_CONSUME = new ThreadLocal<>();

    @Inject(method = "use", at = @At("RETURN"))
    private void goose_curios$instantFullDrawOnUse(Level level, Player player, InteractionHand hand,
                                                   CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (player == null || !player.isUsingItem()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, stack, BowItem.MAX_DRAW_DURATION);
    }

    @ModifyVariable(method = "releaseUsing", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int goose_curios$instantFullDrawOnRelease(int timeLeft, ItemStack stack, Level level,
                                                      LivingEntity entity, int originalTimeLeft) {
        GOOSE_CURIOS$BOW_PENDING_CONSUME.remove();
        if (!(entity instanceof Player player)) {
            return timeLeft;
        }
        int useDuration = ((BowItem) (Object) this).getUseDuration(stack);
        PlaybookQuickSwapHooks.RangedReleaseDecision decision = PlaybookQuickSwapHooks.prepareRangedRelease(
                player, stack, timeLeft, BowItem.MAX_DRAW_DURATION, useDuration
        );
        if (decision.skippedWindup()) {
            GOOSE_CURIOS$BOW_PENDING_CONSUME.set(Boolean.TRUE);
        }
        return decision.adjustedTimeLeft();
    }

    @Inject(
            method = "releaseUsing",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/item/BowItem;getPowerForTime(I)F"
            )
    )
    private void goose_curios$consumeBowQuickSwapWhenFiring(ItemStack stack, Level level, LivingEntity entity,
                                                            int timeLeft, CallbackInfo ci) {
        if (Boolean.TRUE.equals(GOOSE_CURIOS$BOW_PENDING_CONSUME.get())) {
            GOOSE_CURIOS$BOW_PENDING_CONSUME.remove();
            PlaybookQuickSwapHooks.consumeQuickSwap(entity, CombatStyle.VANILLA_ARROW);
        }
    }

    @Inject(method = "releaseUsing", at = @At("RETURN"))
    private void goose_curios$cleanupBowPendingConsume(ItemStack stack, Level level, LivingEntity entity,
                                                       int timeLeft, CallbackInfo ci) {
        GOOSE_CURIOS$BOW_PENDING_CONSUME.remove();
    }
}
