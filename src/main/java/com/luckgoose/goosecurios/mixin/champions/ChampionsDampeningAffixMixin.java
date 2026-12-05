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
 * 强敌（Champions）抑制词条软依赖兼容（priority = 500，先于整合包 CY3 DampeningAffixMixin 执行）：
 * 防止拔刀剑反击 SA 的剑气/幻影剑/次元斩因 {@code isIndirect()} 被砍掉 50%~100% 伤害。
 */
@Pseudo
@Mixin(targets = "top.theillusivec4.champions.common.affix.DampeningAffix", priority = 500, remap = false)
public abstract class ChampionsDampeningAffixMixin {

    @Inject(method = "onHurt", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void goose_curios$bypassDampeningForCounterSa(@Coerce Object champion, DamageSource source,
                                                          float amount, float newAmount,
                                                          CallbackInfoReturnable<Float> cir) {
        if (IaijutsuPenetrationHandler.shouldBypassChampionDampening(source)) {
            cir.setReturnValue(newAmount);
        }
    }
}
