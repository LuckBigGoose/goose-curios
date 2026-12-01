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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BiConsumer;

/**
 * Shared offscreen {@link TextureTarget} that renders crisp 2D GUI cards (preserving native scissor
 * clipping and 3D item rendering) and projects them as hardware perspective-correct 3D quads.
 */
final class TacticalPanelTarget {
    private static final Logger LOGGER = LoggerFactory.getLogger(TacticalPanelTarget.class);
    private TextureTarget target;
    private boolean failed;

    void renderCard(GuiGraphics graphics, Minecraft minecraft, int guiWidth, int guiHeight,
                    TacticalPanelProjection projection,
                    float shadowOffsetX, float shadowOffsetY, float cardAlpha,
                    boolean use3D, BiConsumer<Integer, Integer> drawAtOrigin) {
        int cardW = Math.round(projection.panelWidth());
        int cardH = Math.round(projection.panelHeight());
        if (cardW <= 0 || cardH <= 0 || cardAlpha <= 0.005F) {
            return;
        }
        if (!use3D || !ensureTarget(minecraft)) {
            renderFlatFallback(graphics, projection, shadowOffsetX, shadowOffsetY, drawAtOrigin);
            return;
        }

        graphics.flush();
        target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);

        drawAtOrigin.accept(0, 0);
        graphics.flush();

        // Normalize card alpha inside the offscreen texture so translucent inner rows never punch
        // uneven holes in the card's glass opacity when blitted onto the world backdrop.
        normalizeCardAlpha(cardW, cardH);

        minecraft.getMainRenderTarget().bindWrite(true);
        blitProjectedCard(guiWidth, guiHeight, projection, shadowOffsetX, shadowOffsetY, cardAlpha);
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
        if (failed || minecraft == null || minecraft.getWindow() == null) {
            return false;
        }
        int width = Math.max(1, minecraft.getWindow().getWidth());
        int height = Math.max(1, minecraft.getWindow().getHeight());
        try {
            if (target == null) {
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
            } else if (target.width != width || target.height != height) {
                target.resize(width, height, Minecraft.ON_OSX);
                target.setFilterMode(GL11.GL_LINEAR);
            }
            return target.frameBufferId > 0 && target.getColorTextureId() > 0;
        } catch (RuntimeException e) {
            LOGGER.warn("Falling back to 2D Lovin's Wrath UI rendering after offscreen target error", e);
            failed = true;
            close();
            return false;
        }
    }

    private static void normalizeCardAlpha(int cardW, int cardH) {
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.colorMask(false, false, false, true);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.vertex(0.0F, cardH, 0.0F).color(0, 0, 0, 255).endVertex();
        buffer.vertex(cardW, cardH, 0.0F).color(0, 0, 0, 255).endVertex();
        buffer.vertex(cardW, 0.0F, 0.0F).color(0, 0, 0, 255).endVertex();
        buffer.vertex(0.0F, 0.0F, 0.0F).color(0, 0, 0, 255).endVertex();
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.enableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    private void blitProjectedCard(int guiWidth, int guiHeight, TacticalPanelProjection projection,
                                   float shadowOffsetX, float shadowOffsetY, float cardAlpha) {
        Matrix4f savedProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        PoseStack modelView = RenderSystem.getModelViewStack();
        modelView.pushPose();
        modelView.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection.perspectiveMatrix(), VertexSorting.ORTHOGRAPHIC_Z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();

        float w = projection.panelWidth();
        float h = projection.panelHeight();
        Matrix4f model = projection.modelMatrix();

        // Grounded 3D drop shadow behind the tilted card (fades with cardAlpha)
        int shadowAlpha = Math.max(0, Math.min(255, Math.round(130.0F * cardAlpha)));
        Matrix4f shadowModel = new Matrix4f(model).translate(shadowOffsetX, shadowOffsetY, -4.0F);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder shadow = Tesselator.getInstance().getBuilder();
        shadow.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        shadow.vertex(shadowModel, 0.0F, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
        shadow.vertex(shadowModel, w, h, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
        shadow.vertex(shadowModel, w, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
        shadow.vertex(shadowModel, 0.0F, 0.0F, 0.0F).color(0, 0, 0, shadowAlpha).endVertex();
        BufferUploader.drawWithShader(shadow.end());

        // Hardware perspective-correct textured quad of the rendered card
        float u1 = w / Math.max(1.0F, (float) guiWidth);
        float vBottom = 1.0F - h / Math.max(1.0F, (float) guiHeight);
        int alpha = Math.max(0, Math.min(255, Math.round(cardAlpha * 255.0F)));

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        BufferBuilder quad = Tesselator.getInstance().getBuilder();
        quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        quad.vertex(model, 0.0F, h, 0.0F).uv(0.0F, vBottom).color(255, 255, 255, alpha).endVertex();
        quad.vertex(model, w, h, 0.0F).uv(u1, vBottom).color(255, 255, 255, alpha).endVertex();
        quad.vertex(model, w, 0.0F, 0.0F).uv(u1, 1.0F).color(255, 255, 255, alpha).endVertex();
        quad.vertex(model, 0.0F, 0.0F, 0.0F).uv(0.0F, 1.0F).color(255, 255, 255, alpha).endVertex();
        BufferUploader.drawWithShader(quad.end());

        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.setProjectionMatrix(savedProj, savedSorting);
        modelView.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    void close() {
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
