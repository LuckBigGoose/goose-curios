package com.luckgoose.goosecurios.mixin.goety;

import com.Polarice3.Goety.common.magic.Spell;
import com.luckgoose.goosecurios.compat.receiver.ReceiverHooks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 使枪巫的机匣以玩家真身施法时，诡厄巫法（含灾厄/启示录附属）的所有索敌与射线碰撞法术
 * 突破原版魔杖施法距离上限，精准锁定子弹命中的远端目标或方块落点，无需伪瞬移玩家坐标。
 */
@Pseudo
@Mixin(value = Spell.class, remap = false)
public abstract class GoetySpellTargetingMixin {

    @Inject(method = "getTarget(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("HEAD"), cancellable = true)
    private void gooseCurios$overrideBulletTargetNoRange(LivingEntity caster, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity override = ReceiverHooks.peekSpellTargetOverride();
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getTarget(Lnet/minecraft/world/entity/LivingEntity;I)Lnet/minecraft/world/entity/LivingEntity;",
            at = @At("HEAD"), cancellable = true)
    private void gooseCurios$overrideBulletTargetWithRange(LivingEntity caster, int range, CallbackInfoReturnable<LivingEntity> cir) {
        LivingEntity override = ReceiverHooks.peekSpellTargetOverride();
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "rayTraceCollide(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/LivingEntity;ID)Lnet/minecraft/world/phys/HitResult;",
            at = @At("HEAD"), cancellable = true)
    private void gooseCurios$overrideRayTraceCollide(Level level,
                                                     LivingEntity caster,
                                                     int range,
                                                     double radius,
                                                     CallbackInfoReturnable<HitResult> cir) {
        LivingEntity target = ReceiverHooks.peekSpellTargetOverride();
        if (target != null) {
            cir.setReturnValue(new EntityHitResult(target, target.getBoundingBox().getCenter()));
            return;
        }
        BlockHitResult blockHit = ReceiverHooks.peekSpellBlockHitOverride();
        if (blockHit != null) {
            cir.setReturnValue(blockHit);
        }
    }
}
