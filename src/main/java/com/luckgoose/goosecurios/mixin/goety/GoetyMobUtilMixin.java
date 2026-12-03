package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.utils.MobUtil;
import com.luckgoose.goosecurios.compat.receiver.ReceiverHooks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 补齐诡厄 MobUtil 索敌覆盖（雷霆、电击等法术走 MobUtil.getNearbyTarget）
 * 以及玩家真身发射持续光束（腐化光束、死亡激光）时的 MobUtil.isSpellCasting 保活。
 */
@Pseudo
@Mixin(value = MobUtil.class, remap = false)
public abstract class GoetyMobUtilMixin {

    @Inject(method = "getNearbyTarget(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;DD)Lnet/minecraft/world/entity/Entity;",
            at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$overrideNearbyTarget(Level level,
                                                         LivingEntity caster,
                                                         double range,
                                                         double radius,
                                                         CallbackInfoReturnable<Entity> cir) {
        LivingEntity override = ReceiverHooks.peekSpellTargetOverride();
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getSingleTarget(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;DD)Lnet/minecraft/world/entity/Entity;",
            at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$overrideSingleTarget(Level level,
                                                         LivingEntity caster,
                                                         double range,
                                                         double radius,
                                                         CallbackInfoReturnable<Entity> cir) {
        LivingEntity override = ReceiverHooks.peekSpellTargetOverride();
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "isSpellCasting(Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$keepGunBeamAlive(LivingEntity caster, CallbackInfoReturnable<Boolean> cir) {
        if (ReceiverHooks.isGunBeamChanneling(caster)) {
            cir.setReturnValue(true);
        }
    }
}
