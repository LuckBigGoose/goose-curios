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
 * 寸鞘·明镜见切顿帧与冲击后处理控制器：
 * <ul>
 *   <li>精准/完美格挡顿帧（Hitlag）：通过帧缓冲拷贝定格 2~3 tick，结束瞬间经 {@link #afterFreeze} 释放镜头冲击反馈</li>
 *   <li>径向 RGB 色散与一闪高反差冲击帧（启用第三方光影包时自动安全降级为 2D 闪光暗角）</li>
 *   <li>破防失衡反馈：双心跳音效 + 边缘压迫色散脉冲</li>
 * </ul>
 */
public final class IaijutsuHitlagManager {

    private static TextureTarget frozenTarget;
    private static boolean frameCaptured;
    private static int freezeTicksRemaining;
    private static int freezeTotalTicks;
    private static final Queue<Runnable> AFTER_FREEZE_QUEUE = new ArrayDeque<>();

    private static int chromaticTicks;
    private static int chromaticMaxTicks = 1;
    private static float chromaticStrength;
    private static boolean impactFramePeak;

    private static int strainTicks;
    private static int strainMaxTicks = 1;
    private static int secondHeartbeatDelayTicks;

    private static long screenFlashStartMs;
    private static int screenFlashDurationMs;
    private static float screenFlashPeakAlpha;
    private static int screenFlashRgb = 0xFFFFFF;

    private IaijutsuHitlagManager() {
    }

    public static void clear() {
        flushDeferredCallbacks();
        freezeTicksRemaining = 0;
        freezeTotalTicks = 0;
        frameCaptured = false;
        chromaticTicks = 0;
        strainTicks = 0;
        secondHeartbeatDelayTicks = 0;
        screenFlashStartMs = 0L;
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
        return freezeTicksRemaining > 0;
    }

    public static void afterFreeze(Runnable action) {
        if (freezeTicksRemaining > 0) {
            AFTER_FREEZE_QUEUE.add(action);
        } else {
            action.run();
        }
    }

    public static void triggerParryHitlag(boolean perfect, boolean apexOrFull, boolean azureFull) {
        if (!GooseClientConfig.IAIJUTSU_VFX_ENABLED.get()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }

        if (perfect && GooseClientConfig.IAIJUTSU_HITLAG_ENABLED.get()
                && !BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
            int ticks = apexOrFull ? 3 : 2;
            if (ticks > freezeTicksRemaining) {
                freezeTicksRemaining = ticks;
                freezeTotalTicks = ticks;
                frameCaptured = false;
            }
        }

        if (GooseClientConfig.IAIJUTSU_IMPACT_SHADER_ENABLED.get()) {
            chromaticMaxTicks = apexOrFull ? 8 : (perfect ? 6 : 4);
            chromaticTicks = chromaticMaxTicks;
            chromaticStrength = apexOrFull ? 1.15F : (perfect ? 0.78F : 0.35F);
            impactFramePeak = apexOrFull;
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
            updateImpactUniforms(mc, 0.0F);
        }

        screenFlashStartMs = System.currentTimeMillis();
        screenFlashDurationMs = apexOrFull ? 240 : (perfect ? 175 : 110);
        screenFlashPeakAlpha = apexOrFull ? 0.28F : (perfect ? 0.16F : 0.08F);
        screenFlashRgb = azureFull ? 0xB8F6FF : 0xFFF4D2;
    }

    public static void triggerGuardBrokenFeel(boolean soundEnabled, boolean vfxEnabled) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        // 破防双心跳压迫音（受普通格挡音效开关控制）
        if (soundEnabled) {
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                    SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.95F, 0.92F, false);
            secondHeartbeatDelayTicks = 5;
        }

        if (vfxEnabled && GooseClientConfig.IAIJUTSU_VFX_ENABLED.get() && GooseClientConfig.IAIJUTSU_IMPACT_SHADER_ENABLED.get()) {
            strainMaxTicks = 18;
            strainTicks = strainMaxTicks;
            chromaticMaxTicks = Math.max(chromaticMaxTicks, 8);
            chromaticTicks = Math.max(chromaticTicks, 8);
            chromaticStrength = Math.max(chromaticStrength, 0.65F);
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
            updateImpactUniforms(mc, 0.0F);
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

        if (freezeTicksRemaining > 0) {
            freezeTicksRemaining--;
            if (freezeTicksRemaining <= 0) {
                frameCaptured = false;
                flushDeferredCallbacks();
            }
        }

        if (chromaticTicks > 0) {
            chromaticTicks--;
            if (chromaticTicks <= 0) {
                impactFramePeak = false;
            }
        }
        if (strainTicks > 0) {
            strainTicks--;
        }

        if (chromaticTicks > 0 || strainTicks > 0) {
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT);
            updateImpactUniforms(mc, 0.0F);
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
        if (chromaticTicks > 0 || strainTicks > 0) {
            updateImpactUniforms(Minecraft.getInstance(), event.getPartialTick());
        }
    }

    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.screen != null) {
            if (freezeTicksRemaining > 0) {
                freezeTicksRemaining = 0;
                frameCaptured = false;
                flushDeferredCallbacks();
            }
            return;
        }

        if (freezeTicksRemaining > 0 && !BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
            try {
                RenderTarget main = mc.getMainRenderTarget();
                ensureFrozenTarget(main.width, main.height);
                if (!frameCaptured) {
                    copyRenderTargetColor(event.getGuiGraphics(), main, frozenTarget);
                    frameCaptured = true;
                } else {
                    drawFrozenOverlay(event.getGuiGraphics(), frozenTarget);
                }
            } catch (Exception ignored) {
                freezeTicksRemaining = 0;
                frameCaptured = false;
                flushDeferredCallbacks();
            }
        }

        if (screenFlashStartMs != 0L && !mc.options.hideGui) {
            long elapsed = System.currentTimeMillis() - screenFlashStartMs;
            if (elapsed >= 0L && elapsed < screenFlashDurationMs) {
                float t = Mth.clamp((float) elapsed / screenFlashDurationMs, 0.0F, 1.0F);
                int alpha = Math.round(255.0F * screenFlashPeakAlpha * (1.0F - t) * (1.0F - t));
                if (alpha > 2) {
                    GuiGraphics g = event.getGuiGraphics();
                    g.fill(0, 0, g.guiWidth(), g.guiHeight(), (alpha << 24) | (screenFlashRgb & 0x00FFFFFF));
                }
            } else {
                screenFlashStartMs = 0L;
            }
        }
    }

    private static void ensureFrozenTarget(int w, int h) {
        if (frozenTarget == null || frozenTarget.width != w || frozenTarget.height != h) {
            if (frozenTarget != null) {
                frozenTarget.destroyBuffers();
            }
            frozenTarget = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            frozenTarget.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            frameCaptured = false;
        }
    }

    private static void copyRenderTargetColor(GuiGraphics graphics, RenderTarget src, TextureTarget dst) {
        if (src.frameBufferId > 0 && dst.frameBufferId > 0) {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, src.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.frameBufferId);
            GL30.glBlitFramebuffer(
                    0, 0, src.width, src.height,
                    0, 0, dst.width, dst.height,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            src.bindWrite(true);
            return;
        }
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        Matrix4f mat = graphics.pose().last().pose();
        dst.bindWrite(true);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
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
        RenderSystem.enableDepthTest();
        src.bindWrite(true);
    }

    private static void drawFrozenOverlay(GuiGraphics graphics, TextureTarget frozen) {
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        Matrix4f mat = graphics.pose().last().pose();
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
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
        RenderSystem.enableDepthTest();
    }

    private static void updateImpactUniforms(Minecraft mc, float partialTick) {
        if (!BondWillPostEffectCoordinator.isCurrent(mc, BondWillPostEffectCoordinator.Effect.IAIJUTSU_IMPACT)) {
            return;
        }
        PostChain chain = mc.gameRenderer.currentEffect();
        if (chain == null) {
            return;
        }
        float caVal = 0.0F;
        float contrastVal = 0.0F;
        if (chromaticTicks > 0) {
            float progress = 1.0F - Mth.clamp((chromaticTicks - partialTick) / Math.max(1, chromaticMaxTicks), 0.0F, 1.0F);
            caVal = chromaticStrength * Mth.sin(progress * (float) Math.PI);
            if (impactFramePeak && progress < 0.48F) {
                contrastVal = Mth.sin((progress / 0.48F) * (float) Math.PI);
            }
        }
        float strainVal = 0.0F;
        if (strainTicks > 0) {
            float rem = Mth.clamp((strainTicks - partialTick) / Math.max(1, strainMaxTicks), 0.0F, 1.0F);
            strainVal = rem * rem;
        }

        List<PostPass> passes = ((PostChainAccessor) (Object) chain).goose_curios$getPasses();
        for (PostPass pass : passes) {
            Uniform uCa = pass.getEffect().getUniform("ChromaticIntensity");
            if (uCa != null) {
                uCa.set(caVal);
            }
            Uniform uContrast = pass.getEffect().getUniform("ImpactContrast");
            if (uContrast != null) {
                uContrast.set(contrastVal);
            }
            Uniform uStrain = pass.getEffect().getUniform("StrainIntensity");
            if (uStrain != null) {
                uStrain.set(strainVal);
            }
        }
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
