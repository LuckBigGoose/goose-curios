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
 * 强敌（Champions）适应与抑制词条软依赖合并兼容（priority = 500，先于整合包 CY3 DampeningAffixMixin 执行）：
 * 反击 SA 命中时跳过适应/抑制减伤（精准/完美档位均生效）。
 */
@Pseudo
@Mixin(targets = {
        "top.theillusivec4.champions.common.affix.AdaptableAffix",
        "top.theillusivec4.champions.common.affix.DampeningAffix"
}, priority = 500, remap = false)
public abstract class ChampionsHurtAffixMixin {

    @Inject(method = "onHurt", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void goose_curios$bypassHurtAffixForCounterSa(@Coerce Object champion, DamageSource source,
                                                          float amount, float newAmount,
                                                          CallbackInfoReturnable<Float> cir) {
        if (IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(source)) {
            cir.setReturnValue(newAmount);
        }
    }
}
