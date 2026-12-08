package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 【千面变奏 · 切招无前摇（白刃）】：
 * <ul>
 *   <li>主手切槽触发的 {@code resetAttackStrengthTicker}：若满足白刃瞬切且手持真实近战武器，直接补满冷却并登记充能；</li>
 *   <li>非切槽触发的 {@code resetAttackStrengthTicker}（左键空挥或攻击）：若当前持有未自然蓄满的瞬切充能，立刻消耗，防止空挥切槽反复白嫖。</li>
 * </ul>
 */
@Mixin(Player.class)
public abstract class PlaybookPlayerMeleeSwapMixin {

    @Unique
    private static final ThreadLocal<Boolean> GOOSE_CURIOS$IN_MAIN_HAND_SWAP = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;resetAttackStrengthTicker()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void goose_curios$markMainHandSwapStart(CallbackInfo ci) {
        GOOSE_CURIOS$IN_MAIN_HAND_SWAP.set(Boolean.TRUE);
    }

    @Inject(
            method = "tick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;resetAttackStrengthTicker()V",
                    shift = At.Shift.AFTER
            )
    )
    private void goose_curios$preserveMeleeChargeOnQuickSwap(CallbackInfo ci) {
        GOOSE_CURIOS$IN_MAIN_HAND_SWAP.set(Boolean.FALSE);
        PlaybookQuickSwapHooks.onPlayerMainHandSwap((Player) (Object) this);
    }

    @Inject(method = "resetAttackStrengthTicker", at = @At("HEAD"))
    private void goose_curios$consumeMeleePrimeOnNonSwapReset(CallbackInfo ci) {
        if (!Boolean.TRUE.equals(GOOSE_CURIOS$IN_MAIN_HAND_SWAP.get())) {
            PlaybookQuickSwapHooks.consumePrimedMeleeIfActive((Player) (Object) this);
        }
    }
}
