package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.mixin.client.PostChainAccessor;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

/**
 * 千面戏谱【终幕谢礼】镜头震动、微幅视野推拉与屏幕色散涟漪反馈控制器。
 */
public final class PlaybookFinaleFeedback {

    private enum PostMode {
        NONE,
        UNFURL,
        RETRACT_SNAP
    }

    private static float trauma;
    private static float traumaDecayPerSec = 2.6F;
    private static float shakeClock;
    private static long lastCameraNanos;

    private static float fovOffset;
    private static float fovTarget;
    private static long fovHoldUntilNanos;
    private static float fovBlendRate = 18.0F;
    private static float fovRecoverRate = 9.0F;
    private static long lastFovNanos;

    private static PostMode postMode = PostMode.NONE;
    private static long postStartNanos;
    private static long postDurationNanos;
    private static float postScale;
    private static Vec3 postWorldCenter = Vec3.ZERO;
    private static float screenCenterX = 0.5F;
    private static float screenCenterY = 0.5F;
    private static float tintR = 0.55F;
    private static float tintG = 0.35F;
    private static float tintB = 1.00F;

    private static long fallbackPulseStartNanos;
    private static long fallbackPulseDurationNanos;
    private static float fallbackPulsePeak;
    private static int fallbackPulseRgb = 0x8C58FF;

    // 缓存 PostChain Uniform 句柄与 scratch Vector4f，避免每帧 HashMap 查找与堆分配
    private static PostChain cachedFinaleChain;
    private static Uniform uCenter, uAspect, uRadius, uDist, uCa, uZoom, uVig, uTint;
    private static final Vector4f SCRATCH_CLIP = new Vector4f();

    private PlaybookFinaleFeedback() {
    }

    public static void resetUniformCache() {
        cachedFinaleChain = null;
        uCenter = uAspect = uRadius = uDist = uCa = uZoom = uVig = uTint = null;
    }

    public static void clear() {
        trauma = 0.0F;
        shakeClock = 0.0F;
        lastCameraNanos = 0L;
        fovOffset = 0.0F;
        fovTarget = 0.0F;
        fovHoldUntilNanos = 0L;
        lastFovNanos = 0L;
        postMode = PostMode.NONE;
        postStartNanos = 0L;
        postDurationNanos = 0L;
        postScale = 0.0F;
        fallbackPulseStartNanos = 0L;
        fallbackPulseDurationNanos = 0L;
        fallbackPulsePeak = 0.0F;
        resetUniformCache();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            BondWillPostEffectCoordinator.release(mc, BondWillPostEffectCoordinator.Effect.PLAYBOOK_FINALE);
        }
    }

    public static float distanceFactor(double distance) {
        return (float) Mth.clamp(1.0D - (distance - 8.0D) / 28.0D, 0.0D, 1.0D);
    }

    public static float evaluateChromaticCurve(float progress, boolean isRetract) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p <= 0.0F || p >= 1.0F) {
            return 0.0F;
        }
        float peak = isRetract ? 0.0155F : 0.0125F;
        float attack = isRetract ? 0.14F : 0.16F;
        float env = p < attack
                ? Mth.sin((p / attack) * Mth.HALF_PI)
                : (1.0F - (p - attack) / (1.0F - attack)) * (1.0F - (p - attack) / (1.0F - attack));
        return peak * env;
    }

    public static float evaluateShockwaveRadius(float progress, boolean isRetract) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (isRetract) {
            float ease = 1.0F - (1.0F - p) * (1.0F - p);
            return Mth.lerp(ease, 0.62F, 0.02F);
        }
        return (float) Math.pow(p, 0.62D) * 1.18F;
    }

    public static void triggerUnfurl(Vec3 center) {
        if (!PlaybookClientDisplay.isFinaleScreenFeedbackEnabled()) {
            return;
        }
        float dist = resolveDistanceFactor(center);
        if (dist <= 0.02F) {
            return;
        }
        long now = System.nanoTime();
        addTrauma(0.46F * dist, 0.34F);
        pushFov(0.042F * dist, 75_000_000L, 30.0F, 8.5F, now);
        startPost(PostMode.UNFURL, center, 360_000_000L, dist, 0.56F, 0.36F, 1.00F, 0x8F5CFF, 0.16F, now);
    }

    public static void triggerMaskFlip(Vec3 center) {
        if (!PlaybookClientDisplay.isFinaleScreenFeedbackEnabled()) {
            return;
        }
        float dist = resolveDistanceFactor(center);
        if (dist <= 0.05F) {
            return;
        }
        addTrauma(0.15F * dist, 0.12F);
    }

    public static void triggerRetractAnticipation(Vec3 center, int flippedCount) {
        if (!PlaybookClientDisplay.isFinaleScreenFeedbackEnabled() || flippedCount <= 0) {
            return;
        }
        float dist = resolveDistanceFactor(center);
        if (dist <= 0.02F) {
            return;
        }
        long now = System.nanoTime();
        float weight = 0.72F + 0.28F * Mth.clamp(flippedCount / 6.0F, 0.0F, 1.0F);
        addTrauma(0.18F * dist * weight, 0.18F);
        pushFov(-0.028F * dist * weight, 160_000_000L, 18.0F, 10.0F, now);
    }

    public static void triggerRetractSnap(Vec3 center, int flippedCount) {
        if (!PlaybookClientDisplay.isFinaleScreenFeedbackEnabled() || flippedCount <= 0) {
            return;
        }
        float dist = resolveDistanceFactor(center);
        if (dist <= 0.02F) {
            return;
        }
        long now = System.nanoTime();
        float weight = 0.78F + 0.22F * Mth.clamp(flippedCount / 6.0F, 0.0F, 1.0F);
        addTrauma(0.52F * dist * weight, 0.30F);
        pushFov(0.034F * dist * weight, 65_000_000L, 34.0F, 9.5F, now);
        startPost(PostMode.RETRACT_SNAP, center, 300_000_000L, dist * weight, 0.96F, 0.78F, 0.42F, 0xF5C86A, 0.17F, now);
    }

    private static void addTrauma(float amount, float durationSeconds) {
        trauma = Mth.clamp(Math.max(trauma, amount), 0.0F, 0.85F);
        if (durationSeconds > 0.01F) {
            traumaDecayPerSec = Mth.clamp(trauma / durationSeconds, 1.4F, 6.5F);
        }
    }

    private static void pushFov(float targetDelta, long holdNanos, float blendRate, float recoverRate, long now) {
        fovTarget = Mth.clamp(targetDelta, -0.055F, 0.065F);
        fovHoldUntilNanos = now + holdNanos;
        fovBlendRate = blendRate;
        fovRecoverRate = recoverRate;
    }

    private static void startPost(PostMode mode, Vec3 center, long durationNanos, float scale,
                                  float r, float g, float b, int fallbackRgb, float fallbackAlpha, long now) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.screen != null) {
            return;
        }
        postMode = mode;
        postStartNanos = now;
        postDurationNanos = durationNanos;
        postScale = Mth.clamp(scale, 0.0F, 1.2F);
        postWorldCenter = center;
        tintR = r;
        tintG = g;
        tintB = b;

        if (BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
            fallbackPulseStartNanos = now;
            fallbackPulseDurationNanos = durationNanos;
            fallbackPulsePeak = fallbackAlpha * postScale;
            fallbackPulseRgb = fallbackRgb;
        } else {
            BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.PLAYBOOK_FINALE);
            updatePostUniforms(mc, now);
        }
    }

    private static float resolveDistanceFactor(Vec3 center) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return 0.0F;
        }
        return distanceFactor(mc.player.position().distanceTo(center));
    }

    private static boolean isPostActive(long now) {
        return postMode != PostMode.NONE
                && postStartNanos > 0L
                && postDurationNanos > 0L
                && now >= postStartNanos
                && (now - postStartNanos) < postDurationNanos;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !mc.player.isAlive()) {
            clear();
            return;
        }
        long now = System.nanoTime();
        if (isPostActive(now)) {
            if (!BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
                BondWillPostEffectCoordinator.request(mc, BondWillPostEffectCoordinator.Effect.PLAYBOOK_FINALE);
                updatePostUniforms(mc, now);
            }
        } else if (postMode != PostMode.NONE) {
            postMode = PostMode.NONE;
            postStartNanos = 0L;
            postDurationNanos = 0L;
            BondWillPostEffectCoordinator.release(mc, BondWillPostEffectCoordinator.Effect.PLAYBOOK_FINALE);
        }
    }

    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (postMode == PostMode.NONE) {
            return;
        }
        long now = System.nanoTime();
        if (!isPostActive(now)) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            projectWorldCenter(event.getCamera(), event.getPoseStack().last().pose(), event.getProjectionMatrix());
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && !BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
                updatePostUniforms(mc, now);
            }
        }
    }

    private static void projectWorldCenter(Camera camera, Matrix4f modelView, Matrix4f projection) {
        Vec3 camPos = camera.getPosition();
        Vector4f clip = SCRATCH_CLIP.set(
                (float) (postWorldCenter.x - camPos.x),
                (float) (postWorldCenter.y - camPos.y),
                (float) (postWorldCenter.z - camPos.z),
                1.0F
        );
        clip.mul(modelView).mul(projection);
        if (clip.w > 0.001F) {
            float sx = clip.x / clip.w * 0.5F + 0.5F;
            float sy = clip.y / clip.w * 0.5F + 0.5F;
            screenCenterX = Mth.clamp(sx, 0.08F, 0.92F);
            screenCenterY = Mth.clamp(sy, 0.08F, 0.92F);
        } else {
            screenCenterX = 0.5F;
            screenCenterY = 0.5F;
        }
    }

    private static void updatePostUniforms(Minecraft mc, long now) {
        PostChain chain = BondWillPostEffectCoordinator.currentChainIfMatches(
                mc, BondWillPostEffectCoordinator.Effect.PLAYBOOK_FINALE);
        if (chain == null) {
            return;
        }
        float progress = Mth.clamp((float) (now - postStartNanos) / Math.max(1L, postDurationNanos), 0.0F, 1.0F);
        boolean retract = postMode == PostMode.RETRACT_SNAP;
        float shockRadius = evaluateShockwaveRadius(progress, retract);
        float waveEnv = Mth.sin(progress * Mth.PI);
        float distPower = (retract ? -0.011F : 0.0135F) * postScale * waveEnv;
        float caVal = evaluateChromaticCurve(progress, retract) * postScale;
        float zoomFade = (1.0F - progress) * (1.0F - progress);
        float zoomVal = (retract ? -0.022F : 0.024F) * postScale * zoomFade;
        float vigVal = (retract ? 0.42F : 0.36F) * postScale * waveEnv;

        int fbW = Math.max(1, mc.getWindow().getWidth());
        int fbH = Math.max(1, mc.getWindow().getHeight());
        float aspect = (float) fbW / (float) fbH;

        if (cachedFinaleChain != chain) {
            cachedFinaleChain = chain;
            uCenter = uAspect = uRadius = uDist = uCa = uZoom = uVig = uTint = null;
            List<PostPass> passes = ((PostChainAccessor) (Object) chain).goose_curios$getPasses();
            for (PostPass pass : passes) {
                var eff = pass.getEffect();
                Uniform u;
                if ((u = eff.getUniform("Center")) != null) uCenter = u;
                if ((u = eff.getUniform("Aspect")) != null) uAspect = u;
                if ((u = eff.getUniform("ShockwaveRadius")) != null) uRadius = u;
                if ((u = eff.getUniform("DistortionPower")) != null) uDist = u;
                if ((u = eff.getUniform("ChromaticAmount")) != null) uCa = u;
                if ((u = eff.getUniform("ZoomBlur")) != null) uZoom = u;
                if ((u = eff.getUniform("VignetteAmount")) != null) uVig = u;
                if ((u = eff.getUniform("RingTint")) != null) uTint = u;
            }
        }
        if (uCenter != null) uCenter.set(screenCenterX, screenCenterY);
        if (uAspect != null) uAspect.set(aspect);
        if (uRadius != null) uRadius.set(shockRadius);
        if (uDist != null) uDist.set(distPower);
        if (uCa != null) uCa.set(caVal);
        if (uZoom != null) uZoom.set(zoomVal);
        if (uVig != null) uVig.set(vigVal);
        if (uTint != null) uTint.set(tintR, tintG, tintB);
    }

    public static void applyCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (trauma <= 0.001F) {
            trauma = 0.0F;
            lastCameraNanos = 0L;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !mc.player.isAlive() || mc.isPaused()) {
            lastCameraNanos = System.nanoTime();
            return;
        }
        long now = System.nanoTime();
        if (lastCameraNanos == 0L) {
            lastCameraNanos = now;
            return;
        }
        float dt = Mth.clamp((now - lastCameraNanos) * 1.0E-9F, 0.0F, 0.05F);
        lastCameraNanos = now;

        trauma = Math.max(0.0F, trauma - traumaDecayPerSec * dt);
        shakeClock += dt * 18.0F;

        float intensity = trauma * trauma * (mc.options.getCameraType().isFirstPerson() ? 0.68F : 1.0F);
        float t = shakeClock;
        float pitch = (float) (Math.sin(t * 1.7D) * Math.cos(t * 0.75D) * 2.1D) * intensity;
        float yaw = (float) (Math.cos(t * 1.35D) * Math.sin(t * 0.95D) * 1.85D) * intensity;
        float roll = (float) (Math.sin(t * 2.15D) * 1.65D) * intensity;

        event.setPitch(event.getPitch() + pitch);
        event.setYaw(event.getYaw() + yaw);
        event.setRoll(event.getRoll() + roll);
    }

    public static void applyFovModifier(ComputeFovModifierEvent event) {
        if (fovOffset == 0.0F && fovTarget == 0.0F && fovHoldUntilNanos == 0L) {
            lastFovNanos = 0L;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !mc.player.isAlive() || mc.isPaused()) {
            lastFovNanos = System.nanoTime();
            return;
        }
        long now = System.nanoTime();
        if (lastFovNanos == 0L) {
            lastFovNanos = now;
            return;
        }
        float dt = Mth.clamp((now - lastFovNanos) * 1.0E-9F, 0.0F, 0.05F);
        lastFovNanos = now;

        if (now < fovHoldUntilNanos) {
            float k = 1.0F - (float) Math.exp(-fovBlendRate * dt);
            fovOffset = Mth.lerp(k, fovOffset, fovTarget);
        } else {
            fovHoldUntilNanos = 0L;
            float k = 1.0F - (float) Math.exp(-fovRecoverRate * dt);
            fovOffset = Mth.lerp(k, fovOffset, 0.0F);
            if (Math.abs(fovOffset) < 0.0005F) {
                fovOffset = 0.0F;
                fovTarget = 0.0F;
            }
        }
        if (Math.abs(fovOffset) > 0.0005F) {
            event.setNewFovModifier(Mth.clamp(event.getNewFovModifier() * (1.0F + fovOffset), 0.65F, 1.35F));
        }
    }

    public static void renderFallbackOverlay(GuiGraphics graphics) {
        if (fallbackPulseStartNanos <= 0L || fallbackPulseDurationNanos <= 0L) {
            return;
        }
        long now = System.nanoTime();
        long elapsed = now - fallbackPulseStartNanos;
        if (elapsed < 0L || elapsed >= fallbackPulseDurationNanos) {
            fallbackPulseStartNanos = 0L;
            fallbackPulseDurationNanos = 0L;
            return;
        }
        float progress = (float) elapsed / fallbackPulseDurationNanos;
        float alpha = fallbackPulsePeak * Mth.sin(progress * Mth.PI);
        if (alpha <= 0.004F) {
            return;
        }

        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        int edge = Math.max(18, Math.min(w, h) / 7);
        int r = (fallbackPulseRgb >> 16) & 0xFF;
        int g = (fallbackPulseRgb >> 8) & 0xFF;
        int b = fallbackPulseRgb & 0xFF;
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 120);
        Matrix4f mat = graphics.pose().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // Top
        buf.vertex(mat, 0, 0, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, 0, edge, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, w, edge, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, w, 0, 0).color(r, g, b, a).endVertex();
        // Bottom
        buf.vertex(mat, 0, h - edge, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, 0, h, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, w, h, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, w, h - edge, 0).color(r, g, b, 0).endVertex();
        // Left
        buf.vertex(mat, 0, 0, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, 0, h, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, edge, h, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, edge, 0, 0).color(r, g, b, 0).endVertex();
        // Right
        buf.vertex(mat, w - edge, 0, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, w - edge, h, 0).color(r, g, b, 0).endVertex();
        buf.vertex(mat, w, h, 0).color(r, g, b, a).endVertex();
        buf.vertex(mat, w, 0, 0).color(r, g, b, a).endVertex();
        tess.end();
        RenderSystem.disableBlend();
    }
}
