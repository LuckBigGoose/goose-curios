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
 * 强敌（Champions）适应词条软依赖兼容：反击 SA 命中时跳过适应减伤且不累加适应次数（精准/完美档位均生效）。
 */
@Pseudo
@Mixin(targets = "top.theillusivec4.champions.common.affix.AdaptableAffix", priority = 500, remap = false)
public abstract class ChampionsAdaptableAffixMixin {

    @Inject(method = "onHurt", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void goose_curios$bypassAdaptableForCounterSa(@Coerce Object champion, DamageSource source,
                                                          float amount, float newAmount,
                                                          CallbackInfoReturnable<Float> cir) {
        if (IaijutsuPenetrationHandler.shouldBypassChampionAdaptable(source)) {
            cir.setReturnValue(newAmount);
        }
    }
}
