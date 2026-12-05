package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.ForgeHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 挂钩 {@link ForgeHooks#onLivingDamage}（零 {@code @Redirect} 冲突，兼容启示录亚波伦对调用点的重定向）：
 * <ul>
 *   <li>当配置显式开启 {@code bypassPureResistance} / {@code bypassOakskin}（默认均关闭）时，在事件期内短暂隐藏对应效果并于返回前立即还原；</li>
 *   <li>在事件全部监听器（含 LOWEST 纯化抗性/树皮）执行完毕后、外部硬限伤截断前，精准采集最终合法伤害值供硬限伤兜底校验。</li>
 * </ul>
 */
@Mixin(value = ForgeHooks.class, remap = false)
public abstract class IaijutsuForgeHooksMixin {

    @Inject(method = "onLivingDamage", at = @At("HEAD"), remap = false)
    private static void goose_curios$onLivingDamageHead(LivingEntity entity, DamageSource src, float amount,
                                                        CallbackInfoReturnable<Float> cir) {
        IaijutsuPenetrationHandler.onForgeLivingDamageHead(entity, src);
    }

    @Inject(method = "onLivingDamage", at = @At("RETURN"), remap = false)
    private static void goose_curios$onLivingDamageReturn(LivingEntity entity, DamageSource src, float amount,
                                                          CallbackInfoReturnable<Float> cir) {
        IaijutsuPenetrationHandler.onForgeLivingDamageReturn(entity, src, cir.getReturnValueF());
    }
}
