package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 规避诡厄巫法使徒（{@link Apostle}，含启示录亚波伦）针对 {@code BYPASSES_INVULNERABILITY} 反向施加 20 tick {@code moddedInvul} 的反噬，
 * 并允许完整穿透档位的反击 SA 穿透其无敌帧。
 */
@Pseudo
@Mixin(value = Apostle.class)
public abstract class GoetyApostlePenetrationMixin {

    @Shadow(remap = false)
    public int moddedInvul;

    @Unique
    private int goose_curios$savedModdedInvul = -1;

    @Unique
    private int goose_curios$savedActuallyHurtModdedInvul = -1;

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"), require = 0)
    private void goose_curios$bypassApostleModdedInvulHead(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (IaijutsuPenetrationHandler.shouldBypassGoetyApostleInvul(self, source)) {
            this.goose_curios$savedModdedInvul = this.moddedInvul;
            this.moddedInvul = 0;
            self.invulnerableTime = 0;
        }
    }

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("RETURN"), require = 0)
    private void goose_curios$restoreApostleModdedInvulReturn(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (this.goose_curios$savedModdedInvul >= 0) {
            this.moddedInvul = this.goose_curios$savedModdedInvul;
            this.goose_curios$savedModdedInvul = -1;
        }
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("HEAD"), require = 0)
    private void goose_curios$snapshotApostleActuallyHurtHead(DamageSource source, float amount, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (IaijutsuPenetrationHandler.shouldBypassGoetyApostleInvul(self, source)) {
            this.goose_curios$savedActuallyHurtModdedInvul = this.moddedInvul;
        }
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("RETURN"), require = 0)
    private void goose_curios$preventApostleModdedInvulBackfire(DamageSource source, float amount, CallbackInfo ci) {
        if (this.goose_curios$savedActuallyHurtModdedInvul >= 0) {
            this.moddedInvul = this.goose_curios$savedActuallyHurtModdedInvul;
            this.goose_curios$savedActuallyHurtModdedInvul = -1;
        }
    }
}
