package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 独立可控透明度与颜色染色缓冲源（用于千面戏谱变身/变脸残影、面具淡入淡出及离屏切片渲染，兼容 Oculus/Iris 光影）。
 *
 * <p>按 {@link RenderType} 分配独立 {@link BufferBuilder}，避免附魔光效等 {@code VertexMultiConsumer}
 * 同时写入两个 {@link RenderType} 时复用同一 {@link BufferBuilder} 导致 {@code endVertex()} 双计数崩溃。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookAlphaBufferSource implements MultiBufferSource {

    private static final int MAX_CACHED_BUILDERS = 64;
    private static final int MAX_TRANSLUCENT_TYPES = 256;
    private static final Map<RenderType, BufferBuilder> BUILDER_CACHE = new LinkedHashMap<>();
    private static final Map<RenderType, Boolean> PENDING_TYPES = new LinkedHashMap<>();
    private static final List<RenderType> SCRATCH_FLUSH_TYPES = new ArrayList<>();
    private static final List<Boolean> SCRATCH_FLUSH_PINS = new ArrayList<>();
    private static final Set<RenderType> TRANSLUCENT_TYPES = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final float SHADER_OVERLAY_GAIN = 1.4F;

    private static int drawnVertices;
    private static boolean fillingScratch;

    private final float rMul;
    private final float gMul;
    private final float bMul;
    private final float alphaMul;
    private final boolean offscreen;

    private PlaybookAlphaBufferSource(float rMul, float gMul, float bMul, float alphaMul, boolean offscreen) {
        this.rMul = rMul;
        this.gMul = gMul;
        this.bMul = bMul;
        this.alphaMul = alphaMul;
        this.offscreen = offscreen;
    }

    public static PlaybookAlphaBufferSource tinted(float r, float g, float b, float alpha) {
        return new PlaybookAlphaBufferSource(r, g, b, alpha, false);
    }

    public static PlaybookAlphaBufferSource plain(float alpha) {
        return new PlaybookAlphaBufferSource(1.0F, 1.0F, 1.0F, alpha, false);
    }

    public static PlaybookAlphaBufferSource mask() {
        return new PlaybookAlphaBufferSource(1.0F, 1.0F, 1.0F, 1.0F, true);
    }

    public static PlaybookAlphaBufferSource offscreen() {
        return new PlaybookAlphaBufferSource(1.0F, 1.0F, 1.0F, 1.0F, true);
    }

    public static RenderType ghostType(ResourceLocation tex) {
        RenderType type = RenderType.entityTranslucent(tex);
        if (TRANSLUCENT_TYPES.size() >= MAX_TRANSLUCENT_TYPES && !TRANSLUCENT_TYPES.contains(type)) {
            TRANSLUCENT_TYPES.clear();
        }
        TRANSLUCENT_TYPES.add(type);
        return type;
    }

    public static void clear() {
        for (BufferBuilder buf : BUILDER_CACHE.values()) {
            if (buf.building()) {
                try {
                    buf.discard();
                } catch (Exception ignored) {
                }
            }
        }
        PENDING_TYPES.clear();
        SCRATCH_FLUSH_TYPES.clear();
        SCRATCH_FLUSH_PINS.clear();
        BUILDER_CACHE.clear();
        TRANSLUCENT_TYPES.clear();
        fillingScratch = false;
    }

    public static void fillingScratch(boolean filling) {
        fillingScratch = filling;
    }

    public static int drawnVertices() {
        return drawnVertices;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        boolean pin = this.offscreen || PlaybookFxOverlay.isOpen();
        BufferBuilder buf = BUILDER_CACHE.get(type);
        if (buf == null) {
            if (BUILDER_CACHE.size() >= MAX_CACHED_BUILDERS && PENDING_TYPES.isEmpty()) {
                BUILDER_CACHE.clear();
            }
            buf = new BufferBuilder(256);
            BUILDER_CACHE.put(type, buf);
        }
        if (!buf.building()) {
            buf.begin(type.mode(), type.format());
        }
        Boolean prevPin = PENDING_TYPES.get(type);
        PENDING_TYPES.put(type, (prevPin != null && prevPin) || pin);
        return new TintedAlphaVC(buf, rMul, gMul, bMul, alphaMul);
    }

    public void flush() {
        flushPending();
    }

    public static void flushPending() {
        if (PENDING_TYPES.isEmpty()) {
            return;
        }
        SCRATCH_FLUSH_TYPES.clear();
        SCRATCH_FLUSH_PINS.clear();
        boolean anyPinned = false;
        for (Map.Entry<RenderType, Boolean> entry : PENDING_TYPES.entrySet()) {
            SCRATCH_FLUSH_TYPES.add(entry.getKey());
            boolean pin = Boolean.TRUE.equals(entry.getValue());
            SCRATCH_FLUSH_PINS.add(pin);
            if (pin) {
                anyPinned = true;
            }
        }
        PENDING_TYPES.clear();
        int batchBoundFbo = anyPinned ? GL11.glGetInteger(36006) : 0;
        int idx = 0;
        try {
            for (; idx < SCRATCH_FLUSH_TYPES.size(); idx++) {
                RenderType type = SCRATCH_FLUSH_TYPES.get(idx);
                boolean pinnedNow = SCRATCH_FLUSH_PINS.get(idx);
                BufferBuilder buf = BUILDER_CACHE.get(type);
                if (buf == null || !buf.building()) {
                    continue;
                }
                flushBuffer(type, buf, pinnedNow, batchBoundFbo);
            }
        } finally {
            // 若中途抛异常，丢弃剩余仍处于 building() 状态的缓冲，防止后续帧崩溃或残留引用
            for (int j = idx; j < SCRATCH_FLUSH_TYPES.size(); j++) {
                BufferBuilder leftover = BUILDER_CACHE.get(SCRATCH_FLUSH_TYPES.get(j));
                if (leftover != null && leftover.building()) {
                    try {
                        leftover.discard();
                    } catch (Exception ignored) {
                    }
                }
            }
            SCRATCH_FLUSH_TYPES.clear();
            SCRATCH_FLUSH_PINS.clear();
        }
    }

    private static void flushBuffer(RenderType type, BufferBuilder buf, boolean pinnedNow, int bound) {
        BufferBuilder.RenderedBuffer rendered;
        try {
            if (!type.canConsolidateConsecutiveGeometry()) {
                buf.setQuadSorting(RenderSystem.getVertexSorting());
            }
            rendered = buf.end();
        } catch (Throwable t) {
            if (buf.building()) {
                try {
                    buf.discard();
                } catch (Exception ignored) {
                }
            }
            throw t;
        }
        if (rendered.isEmpty()) {
            rendered.release();
            return;
        }

        boolean stateSet = false;
        boolean lifted = false;
        try {
            type.setupRenderState();
            stateSet = true;
            if (pinnedNow && bound > 0) {
                GlStateManager._glBindFramebuffer(36160, bound);
            }

            if (PlaybookOculusCompat.isShaderPackActive()) {
                if (TRANSLUCENT_TYPES.contains(type)) {
                    ShaderInstance ghost = Minecraft.getInstance().gameRenderer.getShader("rendertype_entity_translucent");
                    if (ghost != null && ghost.getClass() == ShaderInstance.class) {
                        RenderSystem.setShader(() -> ghost);
                    }
                    if (PlaybookFxOverlay.isOpen()) {
                        RenderSystem.enableBlend();
                        RenderSystem.defaultBlendFunc();
                        if (!fillingScratch) {
                            lifted = true;
                            RenderSystem.setShaderColor(SHADER_OVERLAY_GAIN, SHADER_OVERLAY_GAIN, SHADER_OVERLAY_GAIN, 1.0F);
                        }
                    }
                } else if (pinnedNow) {
                    // 避免 Oculus ExtendedShader.apply() 将离屏 scratch / overlay FBO 重定向回 G-Buffer
                    ShaderInstance current = RenderSystem.getShader();
                    if (current != null && current.getClass() != ShaderInstance.class) {
                        ShaderInstance fallback = findVanillaFallbackShader(type.format());
                        if (fallback != null) {
                            RenderSystem.setShader(() -> fallback);
                        } else {
                            rendered.release();
                            return;
                        }
                    }
                }
            }

            BufferUploader.drawWithShader(rendered);
        } finally {
            if (stateSet) {
                try {
                    type.clearRenderState();
                } catch (Exception ignored) {
                }
            }
            if (lifted) {
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (pinnedNow && bound > 0) {
                GlStateManager._glBindFramebuffer(36160, bound);
            }
        }
    }

    private static ShaderInstance findVanillaFallbackShader(VertexFormat format) {
        Minecraft mc = Minecraft.getInstance();
        String candidateName;
        if (format == DefaultVertexFormat.NEW_ENTITY) {
            candidateName = "rendertype_entity_translucent";
        } else if (format == DefaultVertexFormat.POSITION_TEX) {
            candidateName = "position_tex";
        } else if (format == DefaultVertexFormat.POSITION_COLOR_TEX) {
            candidateName = "position_color_tex";
        } else if (format == DefaultVertexFormat.POSITION_COLOR) {
            candidateName = "position_color";
        } else if (format == DefaultVertexFormat.BLOCK) {
            candidateName = "rendertype_translucent";
        } else {
            return null;
        }
        ShaderInstance shader = mc.gameRenderer.getShader(candidateName);
        if (shader != null && shader.getClass() == ShaderInstance.class && format.equals(shader.getVertexFormat())) {
            return shader;
        }
        return null;
    }

    private static final class TintedAlphaVC implements VertexConsumer {
        private final VertexConsumer delegate;
        private final float rMul;
        private final float gMul;
        private final float bMul;
        private final float alphaMul;

        TintedAlphaVC(VertexConsumer delegate, float rMul, float gMul, float bMul, float alphaMul) {
            this.delegate = delegate;
            this.rMul = rMul;
            this.gMul = gMul;
            this.bMul = bMul;
            this.alphaMul = alphaMul;
        }

        private static int clampByte(float v) {
            int i = Math.round(v);
            return i < 0 ? 0 : Math.min(255, i);
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            delegate.color(clampByte(r * rMul), clampByte(g * gMul), clampByte(b * bMul), clampByte(a * alphaMul));
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            drawnVertices++;
            delegate.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            delegate.defaultColor(clampByte(r * rMul), clampByte(g * gMul), clampByte(b * bMul), clampByte(a * alphaMul));
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
