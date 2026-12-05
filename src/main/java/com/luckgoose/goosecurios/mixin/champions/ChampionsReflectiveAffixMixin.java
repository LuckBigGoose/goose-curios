package com.luckgoose.goosecurios.mixin.champions;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 强敌（Champions）反射词条软依赖兼容（priority = 500）：
 * 拦截反击 SA 命中带反射词条目标时的反伤触发，杜绝高倍率近战弹反一刀反死自身。
 */
@Pseudo
@Mixin(targets = "top.theillusivec4.champions.common.affix.ReflectiveAffix", priority = 500, remap = false)
public abstract class ChampionsReflectiveAffixMixin {

    @Inject(method = "onDamage", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void goose_curios$blockReflectiveForCounterSa(@Coerce Object champion, DamageSource source,
                                                          float amount, float newAmount,
                                                          CallbackInfoReturnable<Float> cir) {
        if (IaijutsuPenetrationHandler.shouldBlockCounterReflection(source)) {
            cir.setReturnValue(newAmount);
        }
    }
}
