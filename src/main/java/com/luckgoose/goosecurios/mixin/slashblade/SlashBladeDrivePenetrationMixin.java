package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 拔刀剑剑气（{@link EntityDrive}）命中兼容与稳定性防护：
 * <ul>
 *   <li>拦截 {@code target.hurt(source, amount)} 统一接入 {@link IaijutsuPenetrationHandler#dispatchHurt}，
 *       确保目标黑名单、安全边界与诡厄使徒冷却防护全部按真实目标上下文生效；</li>
 *   <li>防护原版 {@code EntityDrive#onHitEntity} 暴击随机增伤 {@code random.nextInt(Mth.ceil(damageValue) / 2 + 2)}：
 *       当基础伤害为负（如附属事件偏移扣减）或高数值导致 {@code Mth.ceil(damageValue)} 突破 {@link Integer#MAX_VALUE}
 *       整型溢出为 {@link Integer#MIN_VALUE} 时，将非正上界钳位至 {@code 1}（{@code nextInt(1) == 0}），杜绝 {@code Bound must be positive} 崩服。</li>
 * </ul>
 */
@Pseudo
@Mixin(EntityDrive.class)
public abstract class SlashBladeDrivePenetrationMixin {

    @ModifyArg(
            method = "onHitEntity(Lnet/minecraft/world/phys/EntityHitResult;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/RandomSource;nextInt(I)I"
            ),
            index = 0,
            require = 0
    )
    private int goose_curios$clampDriveCriticalRandomBound(int bound) {
        return bound > 0 ? bound : 1;
    }

    @Redirect(
            method = "onHitEntity(Lnet/minecraft/world/phys/EntityHitResult;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
            ),
            require = 0
    )
    private boolean goose_curios$dispatchCounterSaDriveHurt(Entity target, DamageSource source, float amount) {
        return IaijutsuPenetrationHandler.dispatchHurt(target, source, amount);
    }
}
