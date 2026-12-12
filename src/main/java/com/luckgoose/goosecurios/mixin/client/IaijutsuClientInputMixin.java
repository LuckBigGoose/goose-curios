package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuClientDisplay;
import com.luckgoose.goosecurios.client.SkyblockIntroClientController;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 复用 {@link Minecraft} 客户端输入拦截 Mixin：
 * <ul>
 *   <li>寸鞘·明镜见切：拦截常规左键挥砍并转化为反击 SA 释放请求；</li>
 *   <li>空岛入场动画：播片期间屏蔽攻击、交互与单人 ESC 暂停弹窗（长按 ESC/Space 触发跳过）。</li>
 * </ul>
 */
@Mixin(value = Minecraft.class, priority = 900)
public abstract class IaijutsuClientInputMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$handleBladeLeftClick(CallbackInfoReturnable<Boolean> cir) {
        if (SkyblockIntroClientController.isInputLocked() || IaijutsuClientDisplay.onClientStartAttack()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$lockBladeContinueAttack(boolean leftClick, CallbackInfo ci) {
        if (SkyblockIntroClientController.isInputLocked() || IaijutsuClientDisplay.shouldLockActiveBladeAttack()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$lockSkyblockIntroUseItem(CallbackInfo ci) {
        if (SkyblockIntroClientController.isInputLocked()) {
            ci.cancel();
        }
    }

    @Inject(method = "pauseGame", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$blockPauseDuringSkyblockIntro(boolean pauseOnly, CallbackInfo ci) {
        if (SkyblockIntroClientController.isInputLocked()) {
            ci.cancel();
        }
    }
}
