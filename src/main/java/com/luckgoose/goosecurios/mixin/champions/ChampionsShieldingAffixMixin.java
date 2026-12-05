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
 * 强敌（Champions）护盾词条软依赖兼容：完整穿透档位（默认完美格挡）的反击 SA 可直接穿透周期性免疫护盾。
 */
@Pseudo
@Mixin(targets = "top.theillusivec4.champions.common.affix.ShieldingAffix", priority = 500, remap = false)
public abstract class ChampionsShieldingAffixMixin {

    @Inject(method = "onAttacked", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void goose_curios$bypassShieldingForCounterSa(@Coerce Object champion, DamageSource source,
                                                          float amount, CallbackInfoReturnable<Boolean> cir) {
        if (IaijutsuPenetrationHandler.shouldBypassChampionShielding(source)) {
            cir.setReturnValue(true);
        }
    }
}
