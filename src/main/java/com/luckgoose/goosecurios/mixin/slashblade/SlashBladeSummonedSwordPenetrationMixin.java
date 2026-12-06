package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 拦截拔刀剑幻影剑（{@link EntityAbstractSummonedSword} 及其全部子类）直接调用 {@code target.hurt(source, amount)}，
 * 统一接入 {@link IaijutsuPenetrationHandler#dispatchHurt}，确保目标黑名单、安全边界与诡厄使徒冷却防护全部按真实目标上下文生效。
 */
@Pseudo
@Mixin(EntityAbstractSummonedSword.class)
public abstract class SlashBladeSummonedSwordPenetrationMixin {

    @Redirect(
            method = "onHitEntity(Lnet/minecraft/world/phys/EntityHitResult;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
            ),
            require = 0
    )
    private boolean goose_curios$dispatchCounterSaSummonedSwordHurt(Entity target, DamageSource source, float amount) {
        return IaijutsuPenetrationHandler.dispatchHurt(target, source, amount);
    }
}
