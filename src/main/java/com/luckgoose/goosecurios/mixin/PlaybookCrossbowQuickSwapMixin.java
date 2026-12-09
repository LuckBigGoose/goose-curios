package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【千面变奏 · 切招无前摇（远矢 - 未装填弩）】：
 * 处于瞬切窗口且弩尚未装填时，单次右键直接瞬时上弦并立刻射出，跳过装填读条与二次按键。
 * 仅主手（或主手为空时的副手）触发，防止副手未装填弩误劫持主手右键操作。
 */
@Mixin(CrossbowItem.class)
public abstract class PlaybookCrossbowQuickSwapMixin {

    @Shadow
    private static boolean tryLoadProjectiles(LivingEntity shooter, ItemStack crossbowStack) {
        throw new AssertionError("Mixin shadow not transformed");
    }

    @Shadow
    private static float getShootingPower(ItemStack crossbowStack) {
        throw new AssertionError("Mixin shadow not transformed");
    }

    @Inject(method = "use", at = @At("HEAD"), cancellable = true)
    private void goose_curios$instantLoadAndShootCrossbow(Level level, Player player, InteractionHand hand,
                                                          CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir) {
        if (player == null) {
            return;
        }
        if (hand == InteractionHand.OFF_HAND && !player.getMainHandItem().isEmpty()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (CrossbowItem.isCharged(stack)) {
            return;
        }
        if (!PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW)) {
            return;
        }
        if (player.getProjectile(stack).isEmpty()) {
            return;
        }
        if (tryLoadProjectiles(player, stack)) {
            PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.VANILLA_ARROW);
            CrossbowItem.setCharged(stack, true);
            CrossbowItem.performShooting(level, player, hand, stack, getShootingPower(stack), 1.0F);
            CrossbowItem.setCharged(stack, false);
            cir.setReturnValue(InteractionResultHolder.consume(stack));
        }
    }
}
