package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在原版 {@link LivingEntity} 伤害管线上接入见切反击 SA 穿透生命周期：
 * <ul>
 *   <li>{@code hurt}：建帧、恢复子类 {@code hurt()} 入口压缩（如紫心刚玉影鬼对数压缩）、并在返回时执行硬限伤残余补伤</li>
 *   <li>{@code actuallyHurt}：恢复子类 {@code actuallyHurt()} 入口限伤（如诡厄使徒限伤）并兜底还原临时隐藏效果</li>
 *   <li>{@code getDamageAfterMagicAbsorb}：在内存中短暂剥离临时/战斗触发型星灵之力并回落至 {@code hiddenEffect} 常驻星灵，零冲突兼容 ApothicAttributes 星裂公式</li>
 * </ul>
 */
@Mixin(LivingEntity.class)
public abstract class IaijutsuLivingEntityPenetrationMixin {

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"))
    private void goose_curios$onLivingHurtHead(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        IaijutsuPenetrationHandler.onLivingHurtHead((LivingEntity) (Object) this, source, amount);
    }

    @ModifyVariable(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float goose_curios$restorePreHurtCompressedAmount(float amount, DamageSource source) {
        return IaijutsuPenetrationHandler.restorePreHurtCompressedAmount((LivingEntity) (Object) this, source, amount);
    }

    @Inject(method = "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z", at = @At("RETURN"))
    private void goose_curios$onLivingHurtReturn(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        IaijutsuPenetrationHandler.onLivingHurtReturn((LivingEntity) (Object) this, source);
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("HEAD"))
    private void goose_curios$onActuallyHurtHead(DamageSource source, float amount, CallbackInfo ci) {
        IaijutsuPenetrationHandler.onActuallyHurtHead((LivingEntity) (Object) this, source);
    }

    @ModifyVariable(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float goose_curios$restorePreActuallyHurtCappedAmount(float amount, DamageSource source) {
        return IaijutsuPenetrationHandler.restorePreActuallyHurtCappedAmount((LivingEntity) (Object) this, source, amount);
    }

    @Inject(method = "actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V", at = @At("RETURN"))
    private void goose_curios$onActuallyHurtReturn(DamageSource source, float amount, CallbackInfo ci) {
        IaijutsuPenetrationHandler.onActuallyHurtReturn((LivingEntity) (Object) this, source);
    }

    @Inject(method = "getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F", at = @At("HEAD"))
    private void goose_curios$peelTemporaryResistanceHead(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        IaijutsuPenetrationHandler.onMagicAbsorbHead((LivingEntity) (Object) this, source);
    }

    @Inject(method = "getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F", at = @At("RETURN"))
    private void goose_curios$restoreTemporaryResistanceReturn(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
        IaijutsuPenetrationHandler.onMagicAbsorbReturn((LivingEntity) (Object) this);
    }

    @Inject(method = "checkTotemDeathProtection(Lnet/minecraft/world/damagesource/DamageSource;)Z", at = @At("HEAD"))
    private void goose_curios$onCheckTotemHead(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide()) {
            IaijutsuPenetrationHandler.onTotemCheckHead();
        }
    }

    @Inject(method = "checkTotemDeathProtection(Lnet/minecraft/world/damagesource/DamageSource;)Z", at = @At("RETURN"))
    private void goose_curios$onCheckTotemReturn(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide()) {
            IaijutsuPenetrationHandler.onTotemCheckReturn();
        }
    }
}
