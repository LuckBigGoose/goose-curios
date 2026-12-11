package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.PlaybookFxOverlay;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 千面戏谱变身/变脸残影与切片撕裂特效的世界渲染帧钩子（兼容 Oculus/Iris 光影管线）。
 */
@Mixin(GameRenderer.class)
public abstract class PlaybookGameRendererFxMixin {

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void goose_curios$openPlaybookFxPass(float partialTick, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        com.luckgoose.goosecurios.client.ClientBondWillFreezeState.beginRenderFrame();
        PlaybookFxOverlay.openWorldPass();
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void goose_curios$flushPlaybookFxPass(float partialTick, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        PlaybookFxOverlay.flushToScreen();
    }
}
