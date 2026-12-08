package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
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

    @Shadow(remap = false)
    public int obsidianInvul;

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"), require = 0)
    private void goose_curios$bypassApostleModdedInvulHead(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (IaijutsuPenetrationHandler.onGoetyApostleHurtHead(self, source, this.moddedInvul, this.obsidianInvul)) {
            this.moddedInvul = 0;
            this.obsidianInvul = 0;
            self.invulnerableTime = 0;
        }
    }

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("RETURN"), require = 0)
    private void goose_curios$restoreApostleModdedInvulReturn(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        int[] saved = IaijutsuPenetrationHandler.onGoetyApostleHurtReturn((LivingEntity) (Object) this);
        if (saved != null) {
            this.moddedInvul = saved[0];
            this.obsidianInvul = saved[1];
        }
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("HEAD"), require = 0)
    private void goose_curios$snapshotApostleActuallyHurtHead(DamageSource source, float amount, CallbackInfo ci) {
        IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtHead(
                (LivingEntity) (Object) this, source, this.moddedInvul, this.obsidianInvul);
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("RETURN"), require = 0)
    private void goose_curios$preventApostleModdedInvulBackfire(DamageSource source, float amount, CallbackInfo ci) {
        int[] saved = IaijutsuPenetrationHandler.onGoetyApostleActuallyHurtReturn((LivingEntity) (Object) this);
        if (saved != null) {
            this.moddedInvul = saved[0];
            this.obsidianInvul = saved[1];
        }
    }
}
