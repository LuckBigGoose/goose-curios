package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 寸鞘·明镜见切格挡受击静音 Mixin：
 * 精准或普通格挡减伤受击时屏蔽服务端玩家受击惨叫音效，仅保留冷钢招架刀鸣。
 */
@Mixin(LivingEntity.class)
public abstract class IaijutsuHurtSoundMuteMixin {

    @Inject(method = "playHurtSound", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$muteBlockedHitSound(DamageSource source, CallbackInfo ci) {
        if (IaijutsuEventHandler.shouldMuteHurtSound((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
