package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuClientDisplay;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 佩戴寸鞘·明镜见切且手持拔刀剑时：
 * 拦截常规左键挥砍，并在格挡成功后的 3 秒反击窗口内将左键点击转化为反击 SA 释放请求。
 */
@Mixin(value = Minecraft.class, priority = 1100)
public abstract class IaijutsuClientInputMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$handleBladeLeftClick(CallbackInfoReturnable<Boolean> cir) {
        if (IaijutsuClientDisplay.onClientStartAttack()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$lockBladeContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (IaijutsuClientDisplay.shouldLockActiveBladeAttack()) {
            ci.cancel();
        }
    }
}
