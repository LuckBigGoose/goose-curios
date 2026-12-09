package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.mixin.client.PostChainAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;

/**
 * 寸鞘·明镜见切纳秒级顿帧与冲击后处理控制器：
 * <ul>
 *   <li>精准/完美格挡顿帧（Hitlag）：采用 {@link System#nanoTime()} 逐帧高精度计时（精准 55ms / 完美 120ms / 满势续防 145ms），
 *       在保留完整 OpenGL FBO 状态的前提下拷贝定格主帧缓冲（启用第三方光影包时亦可稳定呈现顿帧），解冻瞬间经 {@link #afterFreeze} 同步释放色散、弹刀与镜头回弹</li>
 *   <li>径向 RGB 色散与一闪高反差冲击帧：解冻帧才触发全强度脉冲，采用纳秒级高刷平滑插值，无全屏白雾洗白问题</li>
 *   <li>破防失衡反馈：双心跳音效 + 边缘压迫色散脉冲</li>
 * </ul>
 */
public final class IaijutsuHitlagManager {

    private static final long PRECISE_FREEZE_NANOS = 55_000_000L;
    private static final long PERFECT_FREEZE_NANOS = 120_000_000L;
    private static final long APEX_FREEZE_NANOS = 140_000_000L;
    private static final long SIMPLIFIED_PRECISE_FREEZE_NANOS = 45_000_000L;
    private static final long SIMPLIFIED_PERFECT_FREEZE_NANOS = 95_000_000L;

    private static TextureTarget frozenTarget;
    private static boolean frameCaptured;
    private static boolean blitProbed;
    private static boolean blitFallbackOnly;
    private static boolean lastShaderPackState;
    private static long freezeUntilNanos;
    private static final Queue<Runnable> AFTER_FREEZE_QUEUE = new ArrayDeque<>();

    private static long chromaticStartNanos;
    private static long chromaticDurationNanos;
    private static float chromaticStrength;

    private static long strainStartNanos;
    private static long strainDurationNanos;
    private static int secondHeartbeatDelayTicks;

    // 缓存 PostChain Uniform 句柄，避免每帧 HashMap 查找
    private static PostChain cachedImpactChain;
    private static Uniform uChromatic;
    private static Uniform uContrast;
    private static Uniform uStrain;

    private IaijutsuHitlagManager() {
    }

    public static void resetBlitProbe() {
        blitProbed = false;
        blitFallbackOnly = false;
        cachedImpactChain = null;
        uChromatic = uContrast = uStrain = null;
    }

    public static void clear() {
        freezeUntilNanos = 0L;
        frameCaptured = false;
        AFTER_FREEZE_QUEUE.clear();
        chromaticStartNanos = 0L;
        chromaticDurationNanos = 0L;
        chromaticStrength = 0.0F;
        strainStartNanos = 0L;
        strainDurationNanos = 0L;
        secondHeartbeatDelayTicks = 0;
        cachedImpactChain = null;
        uChromatic = uContrast = uStrain = null;
        blitProbed = false;
        blitFallbackOnly = false;
        TextureTarget toDestroy = frozenTarget;
        frozenTarget = null;
        if (toDestroy != null) {
            if (RenderSystem.isOnRenderThread()) {
                toDestroy.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            BondWillPostEffectCoordinator.release(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
        }
    }

    public static boolean isFreezeActive() {
        updateFreezeExpiry();
        return freezeUntilNanos > 0L;
    }

    public static void afterFreeze(Runnable action) {
        if (isFreezeActive()) {
            AFTER_FREEZE_QUEUE.add(action);
        } else {
            action.run();
        }
    }

    /**
     * 计算给定弹反等级对应的纳秒级顿帧时长（纯数值计算，便于单元测试）。
     */
    public static long resolveFreezeDurationNanos(boolean perfect, boolean precise, boolean fullAzure, boolean simplified) {
        if (simplified) {
            if (perfect) {
                return SIMPLIFIED_PERFECT_FREEZE_NANOS;
            }
            return precise ? SIMPLIFIED_PRECISE_FREEZE_NANOS : 0L;
        }
        if (perfect) {
            return fullAzure ? APEX_FREEZE_NANOS : PERFECT_FREEZE_NANOS;
        }
        if (precise) {
            return PRECISE_FREEZE_NANOS;
        }
        return 0L;
    }

    public static void triggerParryHitlag(boolean perfect, boolean precise, boolean fullAzure, boolean simplified) {
        if (!GooseClientConfig.iaijutsuVfxEnabled() || !GooseClientConfig.iaijutsuHitlagEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        long durationNanos = resolveFreezeDurationNanos(perfect, precise, fullAzure, simplified);
        if (durationNanos <= 0L) {
            return;
        }
        long targetEnd = System.nanoTime() + durationNanos;
        if (targetEnd > freezeUntilNanos) {
            freezeUntilNanos = targetEnd;
            frameCaptured = false;
        }
    }

    /**
     * 在顿帧解冻瞬间触发全强度径向 RGB 色散与高反差冲击帧（零帧浪费于冻结画面背后）。
     */
    public static void triggerImpactChromatic(boolean perfect, boolean precise, boolean fullAzure, boolean simplified) {
        if (!GooseClientConfig.iaijutsuVfxEnabled() || !GooseClientConfig.iaijutsuImpactShaderEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        long now = System.nanoTime();
        chromaticStartNanos = now;
        if (simplified) {
            chromaticDurationNanos = perfect ? 155_000_000L : 110_000_000L;
            chromaticStrength = perfect ? 0.36F : 0.20F;
        } else {
            chromaticDurationNanos = perfect ? (fullAzure ? 235_000_000L : 205_000_000L) : 155_000_000L;
            chromaticStrength = perfect ? (fullAzure ? 0.72F : 0.56F) : 0.32F;
        }
        BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
        updateImpactUniforms(mc);
    }

    public static void triggerGuardBrokenFeel(boolean soundEnabled, boolean vfxEnabled) {
        triggerGuardBrokenFeel(soundEnabled, vfxEnabled, false);
    }

    public static void triggerGuardBrokenFeel(boolean soundEnabled, boolean vfxEnabled, boolean simplified) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (soundEnabled) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.95F, 0.92F, false);
            secondHeartbeatDelayTicks = 5;
        }

        if (vfxEnabled && GooseClientConfig.iaijutsuVfxEnabled() && GooseClientConfig.iaijutsuImpactShaderEnabled()) {
            long now = System.nanoTime();
            strainStartNanos = now;
            strainDurationNanos = simplified ? 500_000_000L : 900_000_000L;
            long targetChromaticDur = simplified ? 200_000_000L : 380_000_000L;
            float targetChromaticStrength = simplified ? 0.32F : 0.65F;
            if (!isChromaticActive(now) || targetChromaticStrength >= chromaticStrength) {
                chromaticStartNanos = now;
                chromaticDurationNanos = targetChromaticDur;
                chromaticStrength = targetChromaticStrength;
            }
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
            updateImpactUniforms(mc);
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive()) {
            clear();
            return;
        }

        if (secondHeartbeatDelayTicks > 0) {
            secondHeartbeatDelayTicks--;
            if (secondHeartbeatDelayTicks == 0 && mc.level != null) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.78F, 1.08F, false);
            }
        }

        updateFreezeExpiry();

        // 佩戴期间预编译冲击着色器链：把首次编译开销移出格挡瞬间（已缓存时为 O(1) 判断）
        if (IaijutsuClientDisplay.isEquipped()
                && GooseClientConfig.iaijutsuVfxEnabled()
                && GooseClientConfig.iaijutsuImpactShaderEnabled()) {
            BondWillPostEffectCoordinator.prewarm(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
        }

        long now = System.nanoTime();
        boolean hasChromatic = isChromaticActive(now);
        boolean hasStrain = isStrainActive(now);
        if (!hasChromatic) {
            chromaticStartNanos = 0L;
            chromaticDurationNanos = 0L;
        }
        if (!hasStrain) {
            strainStartNanos = 0L;
            strainDurationNanos = 0L;
        }

        if (hasChromatic || hasStrain) {
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
            updateImpactUniforms(mc);
        } else {
            BondWillPostEffectCoordinator.release(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
        }
    }

    /**
     * 在世界渲染结束、{@code GameRenderer.postEffect.process()} 执行之前刷新当帧着色器 Uniform，消除 1 帧滞后。
     */
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        if (freezeUntilNanos == 0L && chromaticStartNanos == 0L && strainStartNanos == 0L) {
            return;
        }
        updateFreezeExpiry();
        long now = System.nanoTime();
        if (isChromaticActive(now) || isStrainActive(now)) {
            updateImpactUniforms(Minecraft.getInstance());
        }
    }

    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        if (freezeUntilNanos == 0L) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.screen != null) {
            if (freezeUntilNanos > 0L) {
                freezeUntilNanos = 0L;
                frameCaptured = false;
                flushDeferredCallbacks();
            }
            return;
        }

        updateFreezeExpiry();
        if (freezeUntilNanos > 0L) {
            try {
                RenderTarget main = mc.getMainRenderTarget();
                if (main == null || main.width <= 0 || main.height <= 0) {
                    return;
                }
                ensureFrozenTarget(main.width, main.height);
                if (!frameCaptured) {
                    copyRenderTargetColor(event.getGuiGraphics(), main, frozenTarget);
                    frameCaptured = true;
                } else {
                    drawFrozenOverlay(event.getGuiGraphics(), frozenTarget);
                }
            } catch (Exception ignored) {
                freezeUntilNanos = 0L;
                frameCaptured = false;
                flushDeferredCallbacks();
            }
        }
    }

    private static void updateFreezeExpiry() {
        if (freezeUntilNanos > 0L && System.nanoTime() >= freezeUntilNanos) {
            freezeUntilNanos = 0L;
            frameCaptured = false;
            flushDeferredCallbacks();
        }
    }

    private static boolean isChromaticActive(long now) {
        return chromaticStartNanos > 0L
                && chromaticDurationNanos > 0L
                && now >= chromaticStartNanos
                && (now - chromaticStartNanos) < chromaticDurationNanos;
    }

    private static boolean isStrainActive(long now) {
        return strainStartNanos > 0L
                && strainDurationNanos > 0L
                && now >= strainStartNanos
                && (now - strainStartNanos) < strainDurationNanos;
    }

    private static void ensureFrozenTarget(int w, int h) {
        if (frozenTarget == null || frozenTarget.width != w || frozenTarget.height != h) {
            int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int[] prevViewport = new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);
            try {
                if (frozenTarget != null) {
                    frozenTarget.destroyBuffers();
                }
                frozenTarget = new TextureTarget(w, h, false, Minecraft.ON_OSX);
                frozenTarget.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
                frameCaptured = false;
            } finally {
                Minecraft mc = Minecraft.getInstance();
                RenderTarget main = mc != null ? mc.getMainRenderTarget() : null;
                if (main != null && (prevDrawFbo <= 0 || prevDrawFbo == main.frameBufferId)) {
                    main.bindWrite(true);
                } else {
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
                    if (prevViewport[2] > 0 && prevViewport[3] > 0) {
                        RenderSystem.viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
                    }
                }
            }
        }
    }

    private static void copyRenderTargetColor(GuiGraphics graphics, RenderTarget src, TextureTarget dst) {
        int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] prevViewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, prevViewport);
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            if (scissorWasEnabled) {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            boolean shaderActive = BondWillPostEffectCoordinator.isExternalShaderModLoaded();
            if (shaderActive != lastShaderPackState) {
                lastShaderPackState = shaderActive;
                blitProbed = false;
                blitFallbackOnly = false;
            }
            if (!blitFallbackOnly && src.frameBufferId > 0 && dst.frameBufferId > 0) {
                if (!blitProbed) {
                    // 仅首帧/光影切换后探测显卡管线是否支持直接 FBO Blit，避免后续每次顿帧调用 glGetError 触发 GPU 同步停顿
                    for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                        // drain
                    }
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
                    GL30.glBlitFramebuffer(
                            0, 0, src.width, src.height,
                            0, 0, dst.width, dst.height,
                            GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                    blitProbed = true;
                    if (GL11.glGetError() == GL11.GL_NO_ERROR) {
                        return;
                    }
                    blitFallbackOnly = true;
                    for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                        // drain
                    }
                } else {
                    GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
                    GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
                    GL30.glBlitFramebuffer(
                            0, 0, src.width, src.height,
                            0, 0, dst.width, dst.height,
                            GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                    return;
                }
            }
            int guiW = graphics.guiWidth();
            int guiH = graphics.guiHeight();
            Matrix4f mat = graphics.pose().last().pose();
            dst.bindWrite(true);
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, src.getColorTextureId());
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buf.vertex(mat, 0.0F, guiH, 0.0F).uv(0.0F, 0.0F).endVertex();
            buf.vertex(mat, guiW, guiH, 0.0F).uv(1.0F, 0.0F).endVertex();
            buf.vertex(mat, guiW, 0.0F, 0.0F).uv(1.0F, 1.0F).endVertex();
            buf.vertex(mat, 0.0F, 0.0F, 0.0F).uv(0.0F, 1.0F).endVertex();
            tess.end();
        } finally {
            BufferBuilder fbBuf = Tesselator.getInstance().getBuilder();
            if (fbBuf.building()) {
                fbBuf.discard();
            }
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (prevDrawFbo == src.frameBufferId) {
                src.bindWrite(true);
            } else {
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
                if (prevViewport[2] > 0 && prevViewport[3] > 0) {
                    RenderSystem.viewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
                }
            }
            if (scissorWasEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
        }
    }

    private static void drawFrozenOverlay(GuiGraphics graphics, TextureTarget frozen) {
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        Matrix4f mat = graphics.pose().last().pose();
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            if (scissorWasEnabled) {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            RenderSystem.disableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, frozen.getColorTextureId());
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buf.vertex(mat, 0.0F, guiH, 0.0F).uv(0.0F, 0.0F).endVertex();
            buf.vertex(mat, guiW, guiH, 0.0F).uv(1.0F, 0.0F).endVertex();
            buf.vertex(mat, guiW, 0.0F, 0.0F).uv(1.0F, 1.0F).endVertex();
            buf.vertex(mat, 0.0F, 0.0F, 0.0F).uv(0.0F, 1.0F).endVertex();
            tess.end();
        } finally {
            BufferBuilder ovBuf = Tesselator.getInstance().getBuilder();
            if (ovBuf.building()) {
                ovBuf.discard();
            }
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (scissorWasEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
        }
    }

    private static void updateImpactUniforms(Minecraft mc) {
        PostChain chain = BondWillPostEffectCoordinator.currentChainIfMatches(
                mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
        if (chain == null) {
            return;
        }
        long now = System.nanoTime();
        float caVal = 0.0F;
        if (isChromaticActive(now)) {
            float progress = Mth.clamp((float) (now - chromaticStartNanos) / chromaticDurationNanos, 0.0F, 1.0F);
            // 解冻瞬间极速冲顶（前 15% 急升至峰值），随后以平滑二次曲线干脆消退
            float envelope = progress < 0.15F
                    ? Mth.sin((progress / 0.15F) * ((float) Math.PI * 0.5F))
                    : (1.0F - (progress - 0.15F) / 0.85F) * (1.0F - (progress - 0.15F) / 0.85F);
            caVal = chromaticStrength * envelope;
        }
        float strainVal = 0.0F;
        if (isStrainActive(now)) {
            float rem = 1.0F - Mth.clamp((float) (now - strainStartNanos) / strainDurationNanos, 0.0F, 1.0F);
            strainVal = rem * rem;
        }

        if (cachedImpactChain != chain) {
            cachedImpactChain = chain;
            uChromatic = uContrast = uStrain = null;
            List<PostPass> passes = ((PostChainAccessor) (Object) chain).goose_curios$getPasses();
            for (PostPass pass : passes) {
                var eff = pass.getEffect();
                Uniform u;
                if ((u = eff.getUniform("ChromaticIntensity")) != null) uChromatic = u;
                if ((u = eff.getUniform("ImpactContrast")) != null) uContrast = u;
                if ((u = eff.getUniform("StrainIntensity")) != null) uStrain = u;
            }
        }
        if (uChromatic != null) uChromatic.set(caVal);
        if (uContrast != null) uContrast.set(0.0F);
        if (uStrain != null) uStrain.set(strainVal);
    }

    private static void flushDeferredCallbacks() {
        while (!AFTER_FREEZE_QUEUE.isEmpty()) {
            Runnable task = AFTER_FREEZE_QUEUE.poll();
            if (task != null) {
                task.run();
            }
        }
    }
}
