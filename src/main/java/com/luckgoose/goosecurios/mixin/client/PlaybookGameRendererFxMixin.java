package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import com.luckgoose.goosecurios.client.PlaybookFxOverlay;
import com.luckgoose.goosecurios.client.SkyblockIntroClientController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 复用 {@link GameRenderer} 世界渲染钩子：
 * <ul>
 *   <li>空岛入场动画不透明阶段跳过被完全遮挡的世界与 Oculus 光影渲染；</li>
 *   <li>千面戏谱变身/变脸特效帧收尾。</li>
 * </ul>
 */
@Mixin(value = GameRenderer.class, priority = 1500)
public abstract class PlaybookGameRendererFxMixin {

    @Inject(method = "renderLevel", at = @At("HEAD"), cancellable = true)
    private void goose_curios$openPlaybookFxPass(float partialTick, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        if (SkyblockIntroClientController.shouldSuppressWorldRender()) {
            ci.cancel();
            return;
        }
        ClientBondWillFreezeState.beginRenderFrame();
        PlaybookFxOverlay.openWorldPass();
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void goose_curios$flushPlaybookFxPass(float partialTick, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        PlaybookFxOverlay.flushToScreen();
    }
}
