package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.util.AttackManager;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截拔刀剑实体系 SA（幻影剑、剑气 Drive、次元斩、子斩击及调用 {@link AttackManager#doAttackWith} 的附属 SA）伤害派发，
 * 在目标子类 {@code hurt()} 之前压入见切反击 SA 穿透上下文。
 */
@Pseudo
@Mixin(value = AttackManager.class, remap = false)
public abstract class SlashBladeAttackManagerMixin {

    @Inject(
            method = "doAttackWith(Lnet/minecraft/world/damagesource/DamageSource;FLnet/minecraft/world/entity/Entity;ZZ)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0,
            remap = false
    )
    private static void goose_curios$dispatchCounterSaAttackWith(
            DamageSource src, float amount, Entity target, boolean forceHit, boolean resetHit, CallbackInfo ci) {
        if (target instanceof EntityAbstractSummonedSword) {
            return;
        }
        GuardGrade grade = IaijutsuPenetrationHandler.resolveActiveCounterGrade(target, src);
        if (grade != GuardGrade.NONE) {
            AttackManager.doManagedAttack(
                    e -> IaijutsuPenetrationHandler.dispatchHurtWithGrade(e, src, amount, grade),
                    target, forceHit, resetHit);
            ci.cancel();
        }
    }
}
