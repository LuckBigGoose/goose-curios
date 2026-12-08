package com.luckgoose.goosecurios.mixin.tacz;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.entity.shooter.LivingEntityDrawGun;
import com.tacz.guns.entity.shooter.LivingEntityShoot;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

/**
 * 【千面变奏 · 切招无前摇（火器服务端消耗）】：
 * 仅当本次击发确实跳过了真实的拔枪冷却（{@code rawDrawCoolDown > 0}）且击发返回 {@link ShootResult#SUCCESS} 时，
 * 才消耗本次瞬切资格并清零 {@code drawTimestamp} 防止全自动连射次发反锁；
 * 若已等待拔枪自然结束或原本一直手持该枪，则绝不误耗。
 */
@Pseudo
@Mixin(value = LivingEntityShoot.class, remap = false)
public abstract class TaczLivingEntityShootMixin {

    @Shadow
    @Final
    private LivingEntity shooter;

    @Shadow
    @Final
    private ShooterDataHolder data;

    @Unique
    private static final ThreadLocal<Boolean> GOOSE_CURIOS$SKIPPED_DRAW = new ThreadLocal<>();

    @Inject(method = "shoot", at = @At("HEAD"), require = 0)
    private void goose_curios$resetSkippedDrawFlag(Supplier<Float> pitch, Supplier<Float> yaw, long timestamp,
                                                   CallbackInfoReturnable<ShootResult> cir) {
        GOOSE_CURIOS$SKIPPED_DRAW.remove();
    }

    @Redirect(
            method = "shoot",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/tacz/guns/entity/shooter/LivingEntityDrawGun;getDrawCoolDown()J"
            ),
            require = 0
    )
    private long goose_curios$checkAndBypassRealDrawCooldown(LivingEntityDrawGun drawGun) {
        long realCooldown = PlaybookQuickSwapHooks.readRawTaczDrawCooldown(drawGun::getDrawCoolDown);
        if (realCooldown > 0L && PlaybookQuickSwapHooks.isQuickSwapReady(this.shooter, CombatStyle.TACZ)) {
            GOOSE_CURIOS$SKIPPED_DRAW.set(Boolean.TRUE);
            return 0L;
        }
        return realCooldown;
    }

    @Inject(method = "shoot", at = @At("RETURN"), require = 0)
    private void goose_curios$consumeQuickSwapOnTaczShoot(Supplier<Float> pitch, Supplier<Float> yaw, long timestamp,
                                                          CallbackInfoReturnable<ShootResult> cir) {
        Boolean skippedDraw = GOOSE_CURIOS$SKIPPED_DRAW.get();
        GOOSE_CURIOS$SKIPPED_DRAW.remove();
        if (Boolean.TRUE.equals(skippedDraw)
                && cir.getReturnValue() == ShootResult.SUCCESS
                && PlaybookQuickSwapHooks.consumeQuickSwap(this.shooter, CombatStyle.TACZ)) {
            this.data.drawTimestamp = 0L;
        }
    }
}
