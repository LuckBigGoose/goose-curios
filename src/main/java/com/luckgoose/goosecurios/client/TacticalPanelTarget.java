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
 * 共享离屏 {@link TextureTarget}：将 2D 卡片（保留原生 scissor 与 3D 物品渲染）渲染后透视投影为 3D 战术面板。
 */
final class TacticalPanelTarget {
    private static final Logger LOGGER = LoggerFactory.getLogger(TacticalPanelTarget.class);

    private TextureTarget target;
    private boolean failed;

    private boolean inFrame;
    private boolean frameTargetReady;
    private boolean lastEnsureMutatedFbo;
    private boolean frameBoundTarget;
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
            frameBoundTarget = false;
            return;
        }
        graphics.flush();
        framePrevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        framePrevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, framePrevViewport);
        frameTargetReady = ensureTarget(minecraft);
        if (lastEnsureMutatedFbo) {
            restoreFramebuffer(minecraft, framePrevReadFbo, framePrevDrawFbo, framePrevViewport);
        }
        frameBoundTarget = false;
        inFrame = true;
    }

    void endFrame(Minecraft minecraft) {
        if (inFrame) {
            inFrame = false;
            if (frameTargetReady && frameBoundTarget && minecraft != null) {
                restoreFramebuffer(minecraft, framePrevReadFbo, framePrevDrawFbo, framePrevViewport);
            }
            frameTargetReady = false;
            frameBoundTarget = false;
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
            prevReadFbo = framePrevReadFbo;
            prevDrawFbo = framePrevDrawFbo;
            prevViewport = framePrevViewport;
            graphics.flush();
            frameBoundTarget = true;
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
            normalizeCardAlpha(cardW, cardH);
        } finally {
            restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
        }
        blitProjectedCard(minecraft, guiWidth, guiHeight, projection, shadowOffsetX, shadowOffsetY, cardAlpha);
    }

    private void clearCardSubRect(Minecraft minecraft, int cardW, int cardH) {
        double guiScale = minecraft != null && minecraft.getWindow() != null
                ? Math.max(1.0D, minecraft.getWindow().getGuiScale())
                : 1.0D;
        int pxRight = Math.min(target.width, (int) Math.ceil(cardW * guiScale) + 2);
        int pxBottom = Math.min(target.height, (int) Math.ceil(cardH * guiScale) + 2);
        int scissorY = Math.max(0, target.height - pxBottom);

        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
        RenderSystem.clearDepth(1.0D);
        RenderSystem.enableScissor(0, scissorY, Math.max(0, pxRight), Math.max(0, pxBottom));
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
            LOGGER.warn("Falling back to 2D tactical UI rendering after offscreen target error", e);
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
                try { buffer.discard(); } catch (Exception ignored) {}
            }
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableCull();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
        }
    }

    private void blitProjectedCard(Minecraft minecraft, int guiWidth, int guiHeight,
                                   TacticalPanelProjection projection,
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

            int shadowAlpha = Math.max(0, Math.min(255, Math.round(130.0F * cardAlpha)));
            Matrix4f shadowModel = scratchShadowModel.set(model).translate(shadowOffsetX, shadowOffsetY, -4.0F);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            activeBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            activeBuf.vertex(shadowModel, 0.0F, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, w, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, w, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            activeBuf.vertex(shadowModel, 0.0F, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
            BufferUploader.drawWithShader(activeBuf.end());

            float orthoW;
            float orthoH;
            if (minecraft != null && minecraft.getWindow() != null && target != null) {
                double guiScale = Math.max(1.0D, minecraft.getWindow().getGuiScale());
                orthoW = Math.max(1.0F, (float) (target.width / guiScale));
                orthoH = Math.max(1.0F, (float) (target.height / guiScale));
            } else {
                orthoW = Math.max(1.0F, (float) guiWidth);
                orthoH = Math.max(1.0F, (float) guiHeight);
            }
            float u1 = w / orthoW;
            float vBottom = 1.0F - h / orthoH;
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
                try { activeBuf.discard(); } catch (Exception ignored) {}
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
        frameBoundTarget = false;
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
