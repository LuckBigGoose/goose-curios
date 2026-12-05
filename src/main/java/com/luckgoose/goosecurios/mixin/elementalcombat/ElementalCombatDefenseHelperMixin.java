package com.luckgoose.goosecurios.mixin.elementalcombat;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.HashMap;

/**
 * 元素战斗（ElementalCombat）软依赖兼容：
 * 在反击 SA 伤害结算帧内，阻止负抗性/100% 抗性将反击 SA 取消或转化为给 Boss 回血（完整穿透档位同时消除元素/流派减伤并保留克制增伤）。
 */
@Pseudo
@Mixin(targets = "Tavi007.ElementalCombat.util.DefenseDataHelper", priority = 500, remap = false)
public abstract class ElementalCombatDefenseHelperMixin {

    @Inject(method = "getScaling", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private static void goose_curios$adjustElementalScalingForCounterSa(HashMap<String, Integer> map,
                                                                        String key,
                                                                        boolean isStyle,
                                                                        CallbackInfoReturnable<Float> cir) {
        float original = cir.getReturnValueF();
        float adjusted = IaijutsuPenetrationHandler.adjustElementalCombatScaling(original);
        if (adjusted != original) {
            cir.setReturnValue(adjusted);
        }
    }
}
