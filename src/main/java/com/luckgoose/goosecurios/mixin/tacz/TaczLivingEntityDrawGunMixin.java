package com.luckgoose.goosecurios.mixin.tacz;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.tacz.guns.entity.shooter.LivingEntityDrawGun;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【千面变奏 · 切招无前摇（火器服务端拔枪冷却判定）】：
 * 保留真实的 {@code drawTimestamp}，仅在具备瞬切资格且非原始冷却查询时对外报告拔枪冷却为 0，
 * 以便 {@link TaczLivingEntityShootMixin} 在真正跳过拔枪前摇并成功击发时才消耗瞬切资格并清零时间戳。
 */
@Pseudo
@Mixin(value = LivingEntityDrawGun.class, remap = false)
public abstract class TaczLivingEntityDrawGunMixin {

    @Shadow
    @Final
    private LivingEntity shooter;

    @Inject(method = "getDrawCoolDown", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$zeroDrawCooldownOnQuickSwap(CallbackInfoReturnable<Long> cir) {
        if (!PlaybookQuickSwapHooks.isReadingRawTaczDrawCooldown()
                && PlaybookQuickSwapHooks.isQuickSwapReady(this.shooter, CombatStyle.TACZ)) {
            cir.setReturnValue(0L);
        }
    }
}
