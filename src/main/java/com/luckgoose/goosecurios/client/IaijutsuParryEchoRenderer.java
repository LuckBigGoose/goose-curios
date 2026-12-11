package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 被弹反目标模型的「白影放大再缩小」3D 轮廓残影渲染器：
 * <ul>
 *   <li>纯视觉模型反馈，兼容原版生物、Boss、玩家及 GeckoLib 等自定义模型模组</li>
 *   <li>顿帧冻结期间自动挂起计时，解冻瞬间以目标质心（{@code bbHeight * 0.5}）为枢轴沿三维空间迅疾放大再平滑收缩贴回本体（{@code 1.00 -> peak -> 1.00}）</li>
 *   <li>复用原版 {@link RenderType#entityTranslucentEmissive(ResourceLocation, boolean)} 与白色高亮叠加层
 *       （{@code OverlayTexture.pack(15, 10)}），保留模型贴图精确镂空轮廓且 100% 兼容 Oculus/Iris/Embeddium/OptiFine 光影</li>
 * </ul>
 */
public final class IaijutsuParryEchoRenderer {

    public record Sample(float scale, float alpha) {
    }

    private static final class EchoPulse {
        long startNanos;
        boolean waitingForHitlagRelease;
        final long durationNanos;
        final float peakScale;
        final float peakAlpha;
        final int rgb;

        EchoPulse(long startNanos, boolean waitHitlag, long durationNanos, float peakScale, float peakAlpha, int rgb) {
            this.startNanos = startNanos;
            this.waitingForHitlagRelease = waitHitlag;
            this.durationNanos = durationNanos;
            this.peakScale = peakScale;
            this.peakAlpha = peakAlpha;
            this.rgb = rgb;
        }
    }

    private static final float EXPAND_END = 0.26F;
    private static final float ALPHA_RISE_END = 0.08F;
    private static final int WHITE_OVERLAY_U = OverlayTexture.u(1.0F);
    private static final int WHITE_OVERLAY_V = OverlayTexture.v(false);
    private static final int WHITE_OVERLAY_PACKED = OverlayTexture.pack(WHITE_OVERLAY_U, WHITE_OVERLAY_V);
    private static final int FULL_BRIGHT_U = LightTexture.FULL_BRIGHT & 0xFFFF;
    private static final int FULL_BRIGHT_V = (LightTexture.FULL_BRIGHT >>> 16) & 0xFFFF;

    private static final Map<Integer, EchoPulse> ACTIVE_PULSES = new ConcurrentHashMap<>();
    private static boolean renderingEcho;

    // 按 RenderType 实例引用缓存校验与贴图提取结果，彻底消除每部件 toString().toLowerCase() 与 3 次 Field.get 反射
    private static final int MAX_RT_CACHE = 512;
    private static final Map<RenderType, Boolean> ACCEPT_RT_CACHE = new IdentityHashMap<>();
    private static final Map<RenderType, Optional<ResourceLocation>> TEXTURE_RT_CACHE = new IdentityHashMap<>();

    // SRG-safe 按字段类型一次性缓存提取任意 RenderType 的实体贴图（免疫生产环境混淆名差异）
    private static volatile boolean reflectionInitialized;
    @Nullable
    private static Field compositeStateField;
    @Nullable
    private static Field textureShardField;
    @Nullable
    private static Field textureOptionalField;

    private IaijutsuParryEchoRenderer() {
    }

    public static void clear() {
        ACTIVE_PULSES.clear();
        ACCEPT_RT_CACHE.clear();
        TEXTURE_RT_CACHE.clear();
    }

    public static void removeEntity(int entityId) {
        if (!ACTIVE_PULSES.isEmpty()) {
            ACTIVE_PULSES.remove(entityId);
        }
    }

    public static boolean isRenderingEcho() {
        return renderingEcho;
    }

    public static void triggerEcho(int entityId, boolean perfect, boolean fullAzure, boolean simplified) {
        if (entityId < 0) {
            return;
        }
        long now = System.nanoTime();
        long durationNanos;
        float peakScale;
        float peakAlpha;
        int rgb;
        if (simplified) {
            durationNanos = perfect ? 320_000_000L : 260_000_000L;
            peakScale = perfect ? 1.30F : 1.24F;
            peakAlpha = perfect ? 0.68F : 0.56F;
            rgb = 0xFFFFFF;
        } else {
            boolean azureTint = perfect && fullAzure;
            durationNanos = perfect ? (azureTint ? 390_000_000L : 370_000_000L) : 300_000_000L;
            peakScale = perfect ? (azureTint ? 1.40F : 1.38F) : 1.28F;
            peakAlpha = perfect ? (azureTint ? 0.80F : 0.78F) : 0.64F;
            rgb = azureTint ? 0xE8FCFF : 0xFFFFFF;
        }
        if (ACTIVE_PULSES.size() >= 32 && !ACTIVE_PULSES.containsKey(entityId)) {
            pruneExpired(now);
        }
        ACTIVE_PULSES.put(entityId, new EchoPulse(
                now, IaijutsuHitlagManager.isFreezeActive(), durationNanos, peakScale, peakAlpha, rgb));
    }

    /**
     * 计算白影脉冲在归一化进度 {@code progress ∈ [0, 1]} 时的缩放倍率与透明度（纯数学函数，供渲染与单测共用）：
     * 前 26% 迅疾放大至 {@code peakScale}，后 74% 平滑收缩贴回 {@code 1.00}。
     */
    public static Sample sampleCurve(float progress, float peakScale, float peakAlpha) {
        float t = Mth.clamp(progress, 0.0F, 1.0F);
        float scale;
        if (t <= EXPAND_END) {
            float u = t / EXPAND_END;
            float expandEase = Mth.sin(u * ((float) Math.PI * 0.5F));
            scale = 1.0F + (peakScale - 1.0F) * expandEase;
        } else {
            float u = (t - EXPAND_END) / (1.0F - EXPAND_END);
            float shrinkEase = u * u * (3.0F - 2.0F * u);
            scale = Mth.lerp(shrinkEase, peakScale, 1.0F);
        }

        float alphaEnvelope;
        if (t <= ALPHA_RISE_END) {
            alphaEnvelope = t / ALPHA_RISE_END;
        } else {
            float rem = 1.0F - (t - ALPHA_RISE_END) / (1.0F - ALPHA_RISE_END);
            alphaEnvelope = (float) Math.pow(Mth.clamp(rem, 0.0F, 1.0F), 1.20D);
        }
        return new Sample(scale, peakAlpha * alphaEnvelope);
    }

    /**
     * 判断指定 {@link RenderType} 是否应参与模型白影轮廓渲染（仅放行标准实体几何层，剔除阴影/附魔闪光/拴绳/文字）。
     * 注意：绝不能按 {@code contains("text")} 过滤，因为所有实体 RenderType 的 {@code toString()} 均包含 {@code "texture"}！
     */
    public static boolean shouldAcceptRenderType(@Nullable RenderType requested) {
        if (requested == null || requested.format() != DefaultVertexFormat.NEW_ENTITY) {
            return false;
        }
        Boolean cached = ACCEPT_RT_CACHE.get(requested);
        if (cached != null) {
            return cached;
        }
        String raw = requested.toString().toLowerCase(Locale.ROOT);
        int colonIdx = raw.indexOf(':');
        String typeHead = colonIdx > 0 ? raw.substring(0, colonIdx) : raw;
        boolean accepted = !typeHead.contains("shadow")
                && !typeHead.contains("glint")
                && !typeHead.contains("leash");
        if (ACCEPT_RT_CACHE.size() >= MAX_RT_CACHE) {
            ACCEPT_RT_CACHE.clear();
        }
        ACCEPT_RT_CACHE.put(requested, accepted);
        return accepted;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void renderEchoIfActive(EntityRenderDispatcher dispatcher,
                                          Entity entity,
                                          double x, double y, double z,
                                          float rotationYaw, float partialTick,
                                          PoseStack poseStack, MultiBufferSource buffer) {
        if (ACTIVE_PULSES.isEmpty() || renderingEcho
                || PlaybookOculusCompat.isShadowPass()
                || !(entity instanceof LivingEntity living)) {
            return;
        }
        EchoPulse pulse = ACTIVE_PULSES.get(living.getId());
        if (pulse == null) {
            return;
        }
        if (!living.isAlive()) {
            ACTIVE_PULSES.remove(living.getId(), pulse);
            return;
        }
        if (BondWillCloakRenderState.shouldCloak(living)) {
            return;
        }

        long now = System.nanoTime();
        if (IaijutsuHitlagManager.isFreezeActive()) {
            // 顿帧冻结期间自动挂起，避免整个放大波峰在定格画面背后白白流逝
            pulse.startNanos = now;
            pulse.waitingForHitlagRelease = true;
            return;
        }
        if (pulse.waitingForHitlagRelease) {
            pulse.waitingForHitlagRelease = false;
            pulse.startNanos = now;
        }

        long elapsed = now - pulse.startNanos;
        if (elapsed < 0L) {
            return;
        }
        if (elapsed >= pulse.durationNanos) {
            ACTIVE_PULSES.remove(living.getId(), pulse);
            return;
        }

        float progress = (float) elapsed / pulse.durationNanos;
        Sample sample = sampleCurve(progress, pulse.peakScale, pulse.peakAlpha);
        if (sample.alpha <= 0.015F) {
            return;
        }

        EntityRenderer renderer = dispatcher.getRenderer(entity);
        if (renderer == null) {
            return;
        }
        ResourceLocation fallbackTex = safeGetTexture(renderer, entity);
        Vec3 renderOffset = renderer.getRenderOffset(entity, partialTick);
        double halfHeight = Math.max(0.35D, living.getBbHeight() * 0.5D);
        MultiBufferSource echoBuffer = new WhiteEchoBufferSource(buffer, fallbackTex, pulse.rgb, sample.alpha);

        poseStack.pushPose();
        renderingEcho = true;
        try {
            poseStack.translate(x + renderOffset.x, y + renderOffset.y + halfHeight, z + renderOffset.z);
            poseStack.scale(sample.scale, sample.scale, sample.scale);
            poseStack.translate(0.0D, -halfHeight, 0.0D);
            renderer.render(entity, rotationYaw, partialTick, poseStack, echoBuffer, LightTexture.FULL_BRIGHT);
        } catch (Throwable ignored) {
            // 极端自定义渲染器异常时静默跳过，绝不影响本体渲染与 PoseStack 平衡
        } finally {
            renderingEcho = false;
            poseStack.popPose();
        }
    }

    private static void pruneExpired(long now) {
        ACTIVE_PULSES.entrySet().removeIf(entry ->
                !entry.getValue().waitingForHitlagRelease
                        && (now - entry.getValue().startNanos) >= entry.getValue().durationNanos);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    private static ResourceLocation safeGetTexture(EntityRenderer renderer, Entity entity) {
        try {
            return renderer.getTextureLocation(entity);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static ResourceLocation extractTextureFromRenderType(RenderType type, @Nullable ResourceLocation fallback) {
        Optional<ResourceLocation> cached = TEXTURE_RT_CACHE.get(type);
        if (cached != null) {
            return cached.orElse(fallback);
        }
        ensureReflectionInitialized(type);
        ResourceLocation extracted = null;
        try {
            if (compositeStateField != null && textureShardField != null && textureOptionalField != null
                    && compositeStateField.getDeclaringClass().isInstance(type)) {
                Object state = compositeStateField.get(type);
                if (state != null) {
                    Object shard = textureShardField.get(state);
                    if (shard instanceof RenderStateShard.TextureStateShard) {
                        Object opt = textureOptionalField.get(shard);
                        if (opt instanceof Optional<?> optional && optional.isPresent()
                                && optional.get() instanceof ResourceLocation loc) {
                            extracted = loc;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (TEXTURE_RT_CACHE.size() >= MAX_RT_CACHE) {
            TEXTURE_RT_CACHE.clear();
        }
        TEXTURE_RT_CACHE.put(type, Optional.ofNullable(extracted));
        return extracted != null ? extracted : fallback;
    }

    private static void ensureReflectionInitialized(RenderType sampleType) {
        if (reflectionInitialized) {
            return;
        }
        Class<?> cls = sampleType.getClass();
        Field foundState = findFieldByType(cls, RenderType.CompositeState.class);
        if (foundState == null) {
            return;
        }
        Field foundShard = findFieldByType(RenderType.CompositeState.class, RenderStateShard.EmptyTextureStateShard.class);
        Field foundOpt = findFieldByType(RenderStateShard.TextureStateShard.class, Optional.class);
        if (foundShard != null && foundOpt != null) {
            compositeStateField = foundState;
            textureShardField = foundShard;
            textureOptionalField = foundOpt;
            reflectionInitialized = true;
        }
    }

    @Nullable
    private static Field findFieldByType(Class<?> owner, Class<?> targetType) {
        for (Class<?> cur = owner; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (f.getType() == targetType) {
                    try {
                        f.setAccessible(true);
                        return f;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return null;
    }

    private static final class WhiteEchoBufferSource implements MultiBufferSource {
        private final MultiBufferSource delegate;
        @Nullable
        private final ResourceLocation fallbackTex;
        private final int r;
        private final int g;
        private final int b;
        private final float alphaScale;

        WhiteEchoBufferSource(MultiBufferSource delegate, @Nullable ResourceLocation fallbackTex, int rgb, float alphaScale) {
            this.delegate = delegate;
            this.fallbackTex = fallbackTex;
            this.r = (rgb >> 16) & 255;
            this.g = (rgb >> 8) & 255;
            this.b = rgb & 255;
            this.alphaScale = Mth.clamp(alphaScale, 0.0F, 1.0F);
        }

        @Override
        public VertexConsumer getBuffer(RenderType requested) {
            if (!shouldAcceptRenderType(requested)) {
                return NoopVertexConsumer.INSTANCE;
            }
            ResourceLocation tex = extractTextureFromRenderType(requested, fallbackTex);
            if (tex == null) {
                return NoopVertexConsumer.INSTANCE;
            }
            VertexConsumer inner = delegate.getBuffer(RenderType.entityTranslucentEmissive(tex, false));
            return new WhiteEchoVertexConsumer(inner, r, g, b, alphaScale);
        }
    }

    private static final class WhiteEchoVertexConsumer implements VertexConsumer {
        private final VertexConsumer delegate;
        private final int r;
        private final int g;
        private final int b;
        private final float alphaScale;
        private final float rFloat;
        private final float gFloat;
        private final float bFloat;

        WhiteEchoVertexConsumer(VertexConsumer delegate, int r, int g, int b, float alphaScale) {
            this.delegate = delegate;
            this.r = r;
            this.g = g;
            this.b = b;
            this.alphaScale = alphaScale;
            this.rFloat = r / 255.0F;
            this.gFloat = g / 255.0F;
            this.bFloat = b / 255.0F;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            int outA = Mth.clamp(Math.round(alpha * alphaScale), 0, 255);
            delegate.color(r, g, b, outA);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(WHITE_OVERLAY_U, WHITE_OVERLAY_V);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(FULL_BRIGHT_U, FULL_BRIGHT_V);
            return this;
        }

        @Override
        public VertexConsumer normal(float nx, float ny, float nz) {
            delegate.normal(nx, ny, nz);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void vertex(float x, float y, float z,
                           float red, float green, float blue, float alpha,
                           float u, float v, int packedOverlay, int packedLight,
                           float nx, float ny, float nz) {
            float outA = Mth.clamp(alpha * alphaScale, 0.0F, 1.0F);
            delegate.vertex(x, y, z, rFloat, gFloat, bFloat, outA, u, v,
                    WHITE_OVERLAY_PACKED, LightTexture.FULL_BRIGHT, nx, ny, nz);
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
            int outA = Mth.clamp(Math.round(alpha * alphaScale), 0, 255);
            delegate.defaultColor(r, g, b, outA);
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }

    private static final class NoopVertexConsumer implements VertexConsumer {
        static final NoopVertexConsumer INSTANCE = new NoopVertexConsumer();

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float nx, float ny, float nz) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void vertex(float x, float y, float z,
                           float r, float g, float b, float a,
                           float u, float v, int overlay, int light,
                           float nx, float ny, float nz) {
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }
}
