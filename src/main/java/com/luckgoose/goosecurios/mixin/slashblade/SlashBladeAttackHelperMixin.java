package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import mods.flammpfeil.slashblade.util.AttackHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 在拔刀剑近战攻击核心 {@link AttackHelper#attack} 调用 {@code target.hurt} 之前接入见切反击 SA 穿透调度，
 * 确保钢铁守护者正面免疫、紫心刚玉影鬼对数压缩、鹿之精魂白天无敌等子类 {@code hurt()} 覆写均在入口前被完整接管。
 */
@Pseudo
@Mixin(value = AttackHelper.class, remap = false)
public abstract class SlashBladeAttackHelperMixin {

    @Redirect(
            method = {
                    "attack(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;F)V",
                    "attack(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/Entity;FLnet/minecraft/world/damagesource/DamageSource;)V"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
                    remap = true
            ),
            require = 0,
            remap = false
    )
    private static boolean goose_curios$dispatchCounterSaAttackHelperHurt(Entity target, DamageSource source, float amount) {
        return IaijutsuPenetrationHandler.dispatchHurt(target, source, amount);
    }
}
