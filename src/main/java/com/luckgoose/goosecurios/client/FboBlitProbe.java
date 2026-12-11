package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 共享 OpenGL FBO Blit 首帧探测工具（统一 PlaybookFxOverlay / PlaybookPlayerTransformRenderer / IaijutsuHitlagManager 3 处重复探测逻辑）。
 * 仅在首次使用或光影/源 FBO 切换时调用 glGetError，后续零 GPU 同步停顿。
 */
@OnlyIn(Dist.CLIENT)
final class FboBlitProbe {

    private boolean probed;
    private boolean supported = true;
    private boolean lastShaderState;
    private int lastSrcFbo = -1;

    void reset() {
        probed = false;
        supported = true;
        lastSrcFbo = -1;
    }

    /**
     * 尝试执行一次 FBO Blit；若探测到驱动/光影组合不支持则返回 false，之后快速短路不再尝试。
     */
    boolean tryBlit(int srcFbo, int dstFbo, int srcW, int srcH, int dstW, int dstH,
                    int maskBits, boolean shaderActive, boolean trackSrcFbo) {
        if (shaderActive != lastShaderState || (trackSrcFbo && srcFbo != lastSrcFbo)) {
            lastShaderState = shaderActive;
            lastSrcFbo = srcFbo;
            probed = false;
            supported = true;
        }
        if (!supported || srcFbo <= 0 || dstFbo <= 0 || srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0) {
            return false;
        }
        if (!probed) {
            drainGlErrors();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, srcFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dstFbo);
            GlStateManager._glBlitFrameBuffer(0, 0, srcW, srcH, 0, 0, dstW, dstH, maskBits, GL11.GL_NEAREST);
            probed = true;
            if (GL11.glGetError() != GL11.GL_NO_ERROR) {
                supported = false;
                drainGlErrors();
                return false;
            }
            return true;
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, srcFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dstFbo);
        GlStateManager._glBlitFrameBuffer(0, 0, srcW, srcH, 0, 0, dstW, dstH, maskBits, GL11.GL_NEAREST);
        return true;
    }

    private static void drainGlErrors() {
        for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
            // drain pending GL errors once during probe
        }
    }
}
