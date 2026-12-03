package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 客户端受击包静音（对应 handleDamageEvent -> getHurtSound），确保本机普通格挡受击不发出受击惨叫。
 */
@Mixin(LivingEntity.class)
public abstract class IaijutsuDamageSoundMixin {

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$muteClientBlockedDamageSound(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) {
        if (IaijutsuPoseController.isLocalBlockHurtMuted((LivingEntity) (Object) this)) {
            cir.setReturnValue(null);
        }
    }
}
