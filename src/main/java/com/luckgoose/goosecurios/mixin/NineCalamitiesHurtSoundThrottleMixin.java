package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 九魔·九厄受击音效防爆音 Mixin：
 * 全程无视原版受伤无敌帧时，同一 tick 或短间隔内抑制目标重复播放受击音效。
 */
@Mixin(LivingEntity.class)
public abstract class NineCalamitiesHurtSoundThrottleMixin {

    @Inject(method = "playHurtSound", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$throttleNineCalamitiesHurtSound(DamageSource source, CallbackInfo ci) {
        if (NineCalamitiesEventHandler.shouldThrottleHurtSound((LivingEntity) (Object) this, source)) {
            ci.cancel();
        }
    }
}
