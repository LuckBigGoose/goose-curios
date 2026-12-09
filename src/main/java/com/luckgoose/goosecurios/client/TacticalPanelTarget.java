package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BiConsumer;

/**
 * Shared offscreen {@link TextureTarget} that renders crisp 2D GUI cards (preserving native scissor
 * clipping and 3D item rendering) and projects them as hardware perspective-correct 3D quads.
 *
 * <p>Supports {@link #beginFrame}/{@link #endFrame} to capture OpenGL FBO/viewport state once per frame
 * (21 -> 3 glGetInteger calls) and scissor-clears only the exact card sub-rect instead of clearing
 * the full window 7 times per frame.
 */
final class TacticalPanelTarget {
    private static final Logger LOGGER = LoggerFactory.getLogger(TacticalPanelTarget.class);
    private TextureTarget target;
    private boolean failed;

    private boolean inFrame;
    private boolean frameTargetReady;
    private boolean lastEnsureMutatedFbo;
    private int framePrevReadFbo;
    private int framePrevDrawFbo;
    private final int[] framePrevViewport = new int[4];
    private final int[] scratchViewport = new int[4];
    private final Matrix4f scratchSavedProj = new Matrix4f();
    private final Matrix4f scratchShadowModel = new Matrix4f();

    void beginFrame(GuiGraphics graphics, Minecraft minecraft, boolean use3D) {
        if (!use3D || minecraft == null) {
            inFrame = false;
            frameTargetReady = false;
            return;
        }
        graphics.flush();
        framePrevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        framePrevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, framePrevViewport);
        frameTargetReady = ensureTarget(minecraft);
        // 仅当 ensureTarget() 创建或 resize 了离屏 FBO（触发 clear 并解绑 FBO）时恢复外层 FBO
        if (lastEnsureMutatedFbo) {
            restoreFramebuffer(minecraft, framePrevReadFbo, framePrevDrawFbo, framePrevViewport);
        }
        inFrame = true;
    }

    void endFrame(Minecraft minecraft) {
        if (inFrame) {
            inFrame = false;
            if (frameTargetReady && minecraft != null) {
                restoreFramebuffer(minecraft, framePrevReadFbo, framePrevDrawFbo, framePrevViewport);
            }
            frameTargetReady = false;
        }
    }

    void renderCard(GuiGraphics graphics, Minecraft minecraft, int guiWidth, int guiHeight,
                    TacticalPanelProjection projection,
                    float shadowOffsetX, float shadowOffsetY, float cardAlpha,
                    boolean use3D, BiConsumer<Integer, Integer> drawAtOrigin) {
        int cardW = Math.round(projection.panelWidth());
        int cardH = Math.round(projection.panelHeight());
        if (cardW <= 0 || cardH <= 0 || cardAlpha <= 0.005F) {
            return;
        }
        if (!use3D) {
            renderFlatFallback(graphics, projection, shadowOffsetX, shadowOffsetY, drawAtOrigin);
            return;
        }

        int prevReadFbo;
        int prevDrawFbo;
        int[] prevViewport;
        if (inFrame) {
            if (!frameTargetReady) {
                renderFlatFallback(graphics, projection, shadowOffsetX, shadowOffsetY, drawAtOrigin);
                return;
            }
            graphics.flush();
            prevReadFbo = framePrevReadFbo;
            prevDrawFbo = framePrevDrawFbo;
            prevViewport = framePrevViewport;
        } else {
            graphics.flush();
            prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, scratchViewport);
            prevViewport = scratchViewport;
            if (!ensureTarget(minecraft)) {
                restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
                renderFlatFallback(graphics, projection, shadowOffsetX, shadowOffsetY, drawAtOrigin);
                return;
            }
        }

        try {
            target.bindWrite(true);
            clearCardSubRect(minecraft, cardW, cardH);

            drawAtOrigin.accept(0, 0);
            graphics.flush();

            // Normalize card alpha inside the offscreen texture so translucent inner rows never punch
            // uneven holes in the card's glass opacity when blitted onto the world backdrop.
            normalizeCardAlpha(cardW, cardH);
        } finally {
            restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
        }
        blitProjectedCard(guiWidth, guiHeight, projection, shadowOffsetX, shadowOffsetY, cardAlpha);
    }

    /** 仅清屏卡片实际占用的左上像素区域（+4px 滤波边距），避免每帧 7 次全屏 1440p/4K 帧缓冲清屏。 */
    private void clearCardSubRect(Minecraft minecraft, int cardW, int cardH) {
        double guiScale = minecraft != null && minecraft.getWindow() != null
                ? Math.max(1.0D, minecraft.getWindow().getGuiScale())
                : 1.0D;
        int pxW = Math.min(target.width, (int) Math.ceil(cardW * guiScale) + 4);
        int pxH = Math.min(target.height, (int) Math.ceil(cardH * guiScale) + 4);
        int scissorY = Math.max(0, target.height - pxH);

        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
        RenderSystem.clearDepth(1.0D);
        RenderSystem.enableScissor(0, scissorY, pxW, pxH);
        try {
            RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        } finally {
            RenderSystem.disableScissor();
        }
    }

    private static void restoreFramebuffer(Minecraft minecraft, int prevReadFbo, int prevDrawFbo, int[] prevViewport) {
        int mainFbo = minecraft.getMainRenderTarget().frameBufferId;
        if (prevDrawFbo <= 0 || prevDrawFbo == mainFbo) {
            minecraft.getMainRenderTarget().bindWrite(true);
        } else {
            // 保留外层 GUI FBO（如 ModernUI / Oculus 自定义帧缓冲）与原视口，避免强行切回 mainTarget 破坏外层管线
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
            if (prevViewport[2] > 0 && prevViewport[3] > 0) {
                RenderSystem.viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
            }
        }
    }

    private void renderFlatFallback(GuiGraphics graphics, TacticalPanelProjection projection,
                                    float shadowOffsetX, float shadowOffsetY,
                                    BiConsumer<Integer, Integer> drawAtOrigin) {
        TacticalPanelProjection.LocalPoint origin = projection.project(0.0F, 0.0F);
        int x = (int) Math.round(origin.x());
        int y = (int) Math.round(origin.y());
        int w = Math.round(projection.panelWidth());
        int h = Math.round(projection.panelHeight());
        graphics.fill(x + Math.round(shadowOffsetX), y + Math.round(shadowOffsetY),
                x + w + Math.round(shadowOffsetX), y + h + Math.round(shadowOffsetY), 0x66000000);
        drawAtOrigin.accept(x, y);
    }

    private boolean ensureTarget(Minecraft minecraft) {
        lastEnsureMutatedFbo = false;
        if (failed || minecraft == null || minecraft.getWindow() == null) {
            return false;
        }
        int width = Math.max(1, minecraft.getWindow().getWidth());
        int height = Math.max(1, minecraft.getWindow().getHeight());
        try {
            if (target == null) {
                lastEnsureMutatedFbo = true;
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
                target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
                target.clear(Minecraft.ON_OSX);
            } else if (target.width != width || target.height != height) {
                lastEnsureMutatedFbo = true;
                target.resize(width, height, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
                target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
                target.clear(Minecraft.ON_OSX);
            }
            return target.frameBufferId > 0 && target.getColorTextureId() > 0;
        } catch (RuntimeException e) {
            LOGGER.warn("Falling back to 2D Lovin's Wrath UI rendering after offscreen target error", e);
            lastEnsureMutatedFbo = true;
            failed = true;
            close();
            return false;
        }
    }

    private static void normalizeCardAlpha(int cardW, int cardH) {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        try {
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            buffer.vertex(0.0F, cardH, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(cardW, cardH, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(cardW, 0.0F, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(0.0F, 0.0F, 0.0F).color(0, 0, 0, 255).endVertex();
            BufferUploader.drawWithShader(buffer.end());
        } finally {
            if (buffer.building()) {
                try {
                    buffer.discard();
                } catch (Exception ignored) {
                }
            }
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
    }

    private void blitProjectedCard(int guiWidth, int guiHeight, TacticalPanelProjection projection,
                                   float shadowOffsetX, float shadowOffsetY, float cardAlpha) {
        Matrix4f savedProj = scratchSavedProj.set(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        BufferBuilder activeBuf = Tesselator.getInstance().getBuilder();
        try {
            modelView.setIdentity();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection.perspectiveMatrixRaw(), VertexSorting.ORTHOGRAPHIC_Z);

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();

            float w = projection.panelWidth();
            float h = projection.panelHeight();
            Matrix4f model = projection.modelMatrixRaw();

            // Grounded 3D drop shadow behind the tilted card (fades with cardAlpha)
            int shadowAlpha = Math.max(0, Math.min(255, Math.round(130.0F * cardAlpha)));
            Matrix4f shadowModel = scratchShadowModel.set(model).translate(shadowOffsetX, shadowOffsetY, -4.0F);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            activeBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            activeBuf.vertex(shadowModel, 0.0F, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, w, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, w, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, 0.0F, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            BufferUploader.drawWithShader(activeBuf.end());

            // Hardware perspective-correct textured quad of the rendered card
            float u1 = w / Math.max(1.0F, (float) guiWidth);
            float vBottom = 1.0F - h / Math.max(1.0F, (float) guiHeight);
            int alpha = Math.max(0, Math.min(255, Math.round(cardAlpha * 255.0F)));

            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            activeBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            activeBuf.vertex(model, 0.0F, h, 0.0F).uv(0.0F, vBottom).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, w, h, 0.0F).uv(u1, vBottom).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, w, 0.0F, 0.0F).uv(u1, 1.0F).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, 0.0F, 0.0F, 0.0F).uv(0.0F, 1.0F).color(255, 255, 255, alpha).endVertex();
            BufferUploader.drawWithShader(activeBuf.end());
        } finally {
            if (activeBuf.building()) {
                try {
                    activeBuf.discard();
                } catch (Exception ignored) {
                }
            }
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.setProjectionMatrix(savedProj, savedSorting);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    void close() {
        inFrame = false;
        frameTargetReady = false;
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
