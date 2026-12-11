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

import java.util.Arrays;
import java.util.function.BiConsumer;

/**
 * Shared offscreen {@link TextureTarget} that renders crisp 2D GUI cards (preserving native scissor
 * clipping and 3D item rendering) and projects them as hardware perspective-correct 3D quads.
 *
 * <p>Supports {@link #beginFrame}/{@link #endFrame} to capture OpenGL FBO/viewport state once per frame
 * (21 -&gt; 3 glGetInteger calls), scissor-clears only the exact card sub-rect, and reuses the existing
 * single full-window {@link TextureTarget} as a zero-extra-VRAM screen-space atlas so static cards
 * ({@code CoreCard}, {@code NavCard}, and static {@code MainCard}) skip 2D re-rasterization and FBO
 * round-trips when their content key has not changed.
 */
final class TacticalPanelTarget {
    private static final Logger LOGGER = LoggerFactory.getLogger(TacticalPanelTarget.class);
    static final int MAX_SLOTS = 8;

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

    // 零额外显存屏幕图集脏卡片缓存（每个槽位占用其原有不重叠的屏幕子矩形）
    private final long[] slotKeys = new long[MAX_SLOTS];
    private final boolean[] slotValid = new boolean[MAX_SLOTS];
    private final boolean[] slotOccupied = new boolean[MAX_SLOTS];
    private final int[] slotXArr = new int[MAX_SLOTS];
    private final int[] slotYArr = new int[MAX_SLOTS];
    private final int[] slotWArr = new int[MAX_SLOTS];
    private final int[] slotHArr = new int[MAX_SLOTS];
    private int lastAtlasGuiW;
    private int lastAtlasGuiH;
    private double lastAtlasGuiScale;

    static long mixKey(long hash, int value) {
        long h = hash ^ (value * 0x9E3779B97F4A7C15L);
        h = Long.rotateLeft(h, 27) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    static long mixBool(long hash, boolean value) {
        return mixKey(hash, value ? 1 : 0);
    }

    static long mixQuantized(long hash, float value, float scale) {
        return mixKey(hash, Math.round(value * scale));
    }

    void invalidateCache() {
        Arrays.fill(slotValid, false);
        Arrays.fill(slotOccupied, false);
    }

    /** 校验指定槽位子矩形是否严格落于屏幕边界内且与其他已占槽位保留至少 1 GUI 像素隔离，防止双线性滤波渗色。 */
    boolean canUseAtlasSlot(int slotId, int slotX, int slotY, int cardW, int cardH, int guiWidth, int guiHeight) {
        if (slotId < 0 || slotId >= MAX_SLOTS || cardW <= 0 || cardH <= 0) {
            return false;
        }
        if (slotX < 0 || slotY < 0 || slotX + cardW > guiWidth || slotY + cardH > guiHeight) {
            return false;
        }
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (i == slotId || !slotOccupied[i]) {
                continue;
            }
            // 保留 1 GUI px 透明保护间隙
            boolean disjoint = (slotX + cardW + 1 <= slotXArr[i])
                    || (slotXArr[i] + slotWArr[i] + 1 <= slotX)
                    || (slotY + cardH + 1 <= slotYArr[i])
                    || (slotYArr[i] + slotHArr[i] + 1 <= slotY);
            if (!disjoint) {
                return false;
            }
        }
        return true;
    }

    boolean isSlotCacheHit(int slotId, int slotX, int slotY, int cardW, int cardH, long contentKey) {
        return slotId >= 0 && slotId < MAX_SLOTS
                && slotValid[slotId]
                && slotKeys[slotId] == contentKey
                && slotXArr[slotId] == slotX
                && slotYArr[slotId] == slotY
                && slotWArr[slotId] == cardW
                && slotHArr[slotId] == cardH;
    }

    void recordSlotState(int slotId, int slotX, int slotY, int cardW, int cardH, long contentKey, boolean cacheable) {
        if (slotId < 0 || slotId >= MAX_SLOTS) {
            return;
        }
        slotOccupied[slotId] = true;
        slotXArr[slotId] = slotX;
        slotYArr[slotId] = slotY;
        slotWArr[slotId] = cardW;
        slotHArr[slotId] = cardH;
        slotKeys[slotId] = contentKey;
        slotValid[slotId] = cacheable;
    }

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
        int guiW = minecraft.getWindow() != null ? minecraft.getWindow().getGuiScaledWidth() : 0;
        int guiH = minecraft.getWindow() != null ? minecraft.getWindow().getGuiScaledHeight() : 0;
        double guiScale = minecraft.getWindow() != null ? minecraft.getWindow().getGuiScale() : 1.0D;
        if (lastEnsureMutatedFbo || guiW != lastAtlasGuiW || guiH != lastAtlasGuiH
                || Math.abs(guiScale - lastAtlasGuiScale) > 1.0E-6D) {
            invalidateCache();
            lastAtlasGuiW = guiW;
            lastAtlasGuiH = guiH;
            lastAtlasGuiScale = guiScale;
        }
        // 仅当 ensureTarget() 创建或 resize 了离屏 FBO（触发 clear 并解绑 FBO）时恢复外层 FBO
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
        renderCachedCard(graphics, minecraft, guiWidth, guiHeight,
                -1, 0, 0, 0L, false,
                projection, shadowOffsetX, shadowOffsetY, cardAlpha, use3D, drawAtOrigin);
    }

    void renderCachedCard(GuiGraphics graphics, Minecraft minecraft, int guiWidth, int guiHeight,
                          int slotId, int slotX, int slotY, long contentKey, boolean cacheable,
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
            if (lastEnsureMutatedFbo) {
                invalidateCache();
            }
        }

        boolean useAtlas = canUseAtlasSlot(slotId, slotX, slotY, cardW, cardH, guiWidth, guiHeight);
        int drawX;
        int drawY;
        if (useAtlas) {
            drawX = slotX;
            drawY = slotY;
            if (cacheable && isSlotCacheHit(slotId, drawX, drawY, cardW, cardH, contentKey)) {
                // 静态卡片命中离屏图集缓存：完全跳过 FBO 绑定、清屏、2D 文本/裁剪光栅化、flush 与 Alpha 归一化！
                blitProjectedCard(minecraft, guiWidth, guiHeight, drawX, drawY, projection, shadowOffsetX, shadowOffsetY, cardAlpha);
                return;
            }
        } else {
            // 极小/异常窗口重叠回退：退回 (0, 0) 重绘并清空图集缓存避免相互覆盖
            if (slotId >= 0) {
                invalidateCache();
            }
            drawX = 0;
            drawY = 0;
        }

        if (inFrame) {
            graphics.flush();
            frameBoundTarget = true;
        }
        try {
            target.bindWrite(true);
            clearCardSubRect(minecraft, drawX, drawY, cardW, cardH);

            drawAtOrigin.accept(drawX, drawY);
            graphics.flush();

            // Normalize card alpha inside the offscreen texture so translucent inner rows never punch
            // uneven holes in the card's glass opacity when blitted onto the world backdrop.
            normalizeCardAlpha(drawX, drawY, cardW, cardH);
            if (useAtlas) {
                recordSlotState(slotId, drawX, drawY, cardW, cardH, contentKey, cacheable);
            }
        } finally {
            restoreFramebuffer(minecraft, prevReadFbo, prevDrawFbo, prevViewport);
        }
        blitProjectedCard(minecraft, guiWidth, guiHeight, drawX, drawY, projection, shadowOffsetX, shadowOffsetY, cardAlpha);
    }

    /** 仅清屏卡片实际占用的像素子矩形（+1px 滤波防渗边距），避免清屏污染相邻缓存卡片或清屏全窗口。 */
    private void clearCardSubRect(Minecraft minecraft, int slotX, int slotY, int cardW, int cardH) {
        double guiScale = minecraft != null && minecraft.getWindow() != null
                ? Math.max(1.0D, minecraft.getWindow().getGuiScale())
                : 1.0D;
        int pxLeft = Math.max(0, (int) Math.floor(slotX * guiScale) - 1);
        int pxRight = Math.min(target.width, (int) Math.ceil((slotX + cardW) * guiScale) + 1);
        int pxTop = Math.max(0, (int) Math.floor(slotY * guiScale) - 1);
        int pxBottom = Math.min(target.height, (int) Math.ceil((slotY + cardH) * guiScale) + 1);
        int scissorW = Math.max(0, pxRight - pxLeft);
        int scissorH = Math.max(0, pxBottom - pxTop);
        int scissorY = Math.max(0, target.height - pxBottom);

        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
        RenderSystem.clearDepth(1.0D);
        RenderSystem.enableScissor(pxLeft, scissorY, scissorW, scissorH);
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

    private static void normalizeCardAlpha(int slotX, int slotY, int cardW, int cardH) {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        try {
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.colorMask(false, false, false, true);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            buffer.vertex(slotX, slotY + cardH, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(slotX + cardW, slotY + cardH, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(slotX + cardW, slotY, 0.0F).color(0, 0, 0, 255).endVertex();
            buffer.vertex(slotX, slotY, 0.0F).color(0, 0, 0, 255).endVertex();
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

    private void blitProjectedCard(Minecraft minecraft, int guiWidth, int guiHeight, int slotX, int slotY,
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

            // Hardware perspective-correct textured quad of the rendered card sub-rect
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
            float u0 = slotX / orthoW;
            float u1 = (slotX + w) / orthoW;
            float vTop = 1.0F - slotY / orthoH;
            float vBottom = 1.0F - (slotY + h) / orthoH;
            int alpha = Math.max(0, Math.min(255, Math.round(cardAlpha * 255.0F)));

            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            activeBuf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            activeBuf.vertex(model, 0.0F, h, 0.0F).uv(u0, vBottom).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, w, h, 0.0F).uv(u1, vBottom).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, w, 0.0F, 0.0F).uv(u1, vTop).color(255, 255, 255, alpha).endVertex();
            activeBuf.vertex(model, 0.0F, 0.0F, 0.0F).uv(u0, vTop).color(255, 255, 255, alpha).endVertex();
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
        frameBoundTarget = false;
        invalidateCache();
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
