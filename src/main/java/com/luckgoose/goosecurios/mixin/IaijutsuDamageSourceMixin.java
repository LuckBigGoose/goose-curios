package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 为已授权的见切反击 SA 动态注入受控穿透标签（无敌/护盾/冷却/EEEAB 穿透标签）。
 * 绝不注入 {@code BYPASSES_RESISTANCE} 或 {@code BYPASSES_EFFECTS}，以确保整合包常驻星灵之力与星裂防跳级门槛完好无损。
 */
@Mixin(DamageSource.class)
public abstract class IaijutsuDamageSourceMixin {

    @Inject(method = "is(Lnet/minecraft/tags/TagKey;)Z", at = @At("RETURN"), cancellable = true)
    private void goose_curios$injectCounterSaPenetrationTags(TagKey<DamageType> tag, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            return;
        }
        if (IaijutsuPenetrationHandler.shouldInjectDamageTag((DamageSource) (Object) this, tag)) {
            cir.setReturnValue(true);
        }
    }
}
