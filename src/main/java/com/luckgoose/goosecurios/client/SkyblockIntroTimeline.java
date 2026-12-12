package com.luckgoose.goosecurios.client;

import net.minecraft.util.Mth;

/** 空岛入场动画时间轴与缓动调度器（总长 {@value #TOTAL_CUTSCENE_SECONDS}s，无 OpenGL 依赖）。 */
public final class SkyblockIntroTimeline {

    // Act I: Book reading & LuckGoose smash
    public static final float BOOK_OPEN_END = 0.55F, CATCHPHRASE_START = 0.55F, CATCHPHRASE_END = 6.20F;
    public static final float GOOSE_ENTER_START = 6.20F, GOOSE_GLARE_START = 6.80F, GOOSE_HONK_TIME = 7.30F;
    public static final float GOOSE_SMASH_IMPACT = 7.78F, ACT1_BOOK_END = 8.20F;

    // Act II-A: Panoramic rift, maggot yank & LuckGoose spin kick
    public static final float PANORAMA_START = ACT1_BOOK_END, PANORAMA_SETTLE = 9.00F;
    public static final float RIFT_PUNCH_WINDUP = 9.05F, RIFT_PUNCH_TIME = 9.48F, RIFT_OPEN_TIME = RIFT_PUNCH_TIME;
    public static final float RIFT_RIP_START = 9.80F, MAGGOT_GRAB_TIME = 10.22F;
    public static final float RIFT_HEAL_START = 10.64F, RIFT_HEAL_END = 11.16F, MAGGOT_TOSS_TIME = 10.96F;
    public static final float GOOSE_KICK_TIME = 11.76F, GOOSE_KICK_HITSTOP_END = 11.90F, COMET_SHOT_START = GOOSE_KICK_HITSTOP_END;

    // Act II-B: Maggot flight, 4-layer planetary shatter & core dive
    public static final float PLANET_SCENE_START = COMET_SHOT_START, MAGGOT_IMPACT_TIME = 12.46F, MAGGOT_EXIT_TIME = 12.68F;
    public static final float BLACK_CRACK_START = 13.38F, WORLD_SHATTER_TIME = 14.00F;
    public static final float SPLASH_OUT_START = 16.85F, CORE_DIVE_START = SPLASH_OUT_START;
    public static final float CENTER_DOT_HOLD = 18.75F, DOT_ZOOM_START = 18.95F, ACT2_END = 20.25F;

    // Act III: Continuous spiral cloud dive into first-person + title card
    public static final float CLOUD_DIVE_START = ACT2_END, CLOUD_CLEAR_TIME = 22.30F, ESTABLISH_END = 23.60F;
    public static final float TOTAL_CUTSCENE_SECONDS = 25.15F, TITLE_START = 24.45F, TITLE_END = 27.85F;

    public enum Stage { ACT1_BOOK_AND_GOOSE, ACT2_PANORAMIC_THROW, ACT2_PLANET_SHATTER, ACT3_CLOUD_AND_LANDING, TITLE_ONLY, FINISHED }
    public record PageWindow(int pageIndex, float startTime, float endTime, float flipDuration, float stampTime) {}
    public record CameraDivePose(double x, double y, double z, float yaw, float pitch, float roll, boolean detached) {}

    private SkyblockIntroTimeline() {}

    public static Stage stageAt(float t) {
        if (t < ACT1_BOOK_END) return Stage.ACT1_BOOK_AND_GOOSE;
        if (t < PLANET_SCENE_START) return Stage.ACT2_PANORAMIC_THROW;
        if (t < ACT2_END) return Stage.ACT2_PLANET_SHATTER;
        if (t < TOTAL_CUTSCENE_SECONDS) return Stage.ACT3_CLOUD_AND_LANDING;
        return t < TITLE_END ? Stage.TITLE_ONLY : Stage.FINISHED;
    }

    public static PageWindow[] computeCatchphraseWindows(int pageCount) {
        int count = Math.max(1, Math.min(12, pageCount));
        PageWindow[] windows = new PageWindow[count];
        float[] weights = new float[count];
        float sum = 0.0F;
        for (int i = 0; i < count; i++) {
            weights[i] = count == 1 ? 1.0F : (i == count - 1 ? 0.56F : (float) Math.pow(0.86D, i));
            sum += weights[i];
        }
        float totalSpan = CATCHPHRASE_END - CATCHPHRASE_START, cursor = CATCHPHRASE_START;
        for (int i = 0; i < count; i++) {
            float dur = totalSpan * (weights[i] / sum);
            boolean climax = i == count - 1 && count > 1;
            float flip = i == 0 ? 0.0F : (climax ? Math.min(0.20F, dur * 0.30F) : Mth.clamp(dur * 0.30F, 0.17F, 0.28F));
            float delay = i == 0 ? Math.min(0.26F, dur * 0.25F) : (climax ? 0.05F : Math.min(0.07F, dur * 0.10F));
            windows[i] = new PageWindow(i, cursor, cursor + dur, flip, Math.min(cursor + dur - 0.04F, cursor + flip + delay));
            cursor += dur;
        }
        return windows;
    }

    public static float span(float t, float a, float b) { return b <= a ? (t >= b ? 1 : 0) : Mth.clamp((t - a) / (b - a), 0.0F, 1.0F); }
    public static float smoothstep(float x) { float c = Mth.clamp(x, 0.0F, 1.0F); return c * c * (3.0F - 2.0F * c); }
    public static float easeOutCubic(float x) { float i = 1.0F - Mth.clamp(x, 0.0F, 1.0F); return 1.0F - i * i * i; }
    public static float easeInOutCubic(float x) { float c = Mth.clamp(x, 0.0F, 1.0F); return c < 0.5F ? 4.0F * c * c * c : 1.0F - (float) Math.pow(-2.0F * c + 2.0F, 3.0D) * 0.5F; }
    public static float easeInQuart(float x) { float c = Mth.clamp(x, 0.0F, 1.0F); float c2 = c * c; return c2 * c2; }
    public static float easeOutQuint(float x) { float i = 1.0F - Mth.clamp(x, 0.0F, 1.0F); float i2 = i * i; return 1.0F - i2 * i2 * i; }

    public static float bookSmashTransitionFlash(float t) { return pulseFlash(t, GOOSE_SMASH_IMPACT + 0.14F, 0.17F, 0.0F, 0.46F, 0.58F); }

    public static float punchOrKickFlash(float t) {
        return Math.max(Math.max(pulseFlash(t, RIFT_PUNCH_TIME, 0.02F, 0.05F, 0.22F, 0.42F),
                pulseFlash(t, RIFT_RIP_START + 0.08F, 0.02F, 0.04F, 0.20F, 0.28F)),
                pulseFlash(t, GOOSE_KICK_TIME, 0.02F, 0.05F, 0.24F, 0.52F));
    }

    public static float planetExplosionFlash(float t) {
        return Math.max(Math.max(pulseFlash(t, MAGGOT_IMPACT_TIME, 0.03F, 0.05F, 0.30F, 0.50F),
                pulseFlash(t, MAGGOT_EXIT_TIME, 0.02F, 0.04F, 0.28F, 0.44F)),
                pulseFlash(t, WORLD_SHATTER_TIME, 0.08F, 0.08F, 0.68F, 0.90F));
    }

    private static float pulseFlash(float t, float center, float pre, float hold, float decay, float peak) {
        float start = center - pre, peakEnd = center + hold, end = peakEnd + decay;
        if (t < start || t > end) return 0.0F;
        if (t < center) return easeOutCubic(span(t, start, center)) * peak;
        return t < peakEnd ? peak : (1.0F - easeOutCubic(span(t, peakEnd, end))) * peak;
    }

    public static float dotToCloudPortalFlashAlpha(float t) {
        if (t < ACT2_END - 0.55F || t > ACT2_END + 0.65F) return 0.0F;
        return t < ACT2_END ? easeInQuart(span(t, ACT2_END - 0.55F, ACT2_END)) : 1.0F - easeOutCubic(span(t, ACT2_END, ACT2_END + 0.65F));
    }

    public static float softCloudLayerAlpha(float t) {
        return (t < CLOUD_DIVE_START || t >= CLOUD_CLEAR_TIME + 0.35F) ? 0.0F
                : Mth.clamp(1.0F - easeInOutCubic(span(t, CLOUD_CLEAR_TIME - 0.75F, CLOUD_CLEAR_TIME + 0.35F)), 0.0F, 1.0F);
    }

    public static float letterboxWeight(float t) {
        if (t < CLOUD_CLEAR_TIME) return smoothstep(span(t, 0.0F, 0.45F));
        return t >= TOTAL_CUTSCENE_SECONDS ? 0.0F : 1.0F - easeOutCubic(span(t, CLOUD_CLEAR_TIME, TOTAL_CUTSCENE_SECONDS));
    }

    /** 第三幕连续螺旋俯冲相机姿态（正面 26 格高空绕转 180° 至背面汇入第一人称）。 */
    public static CameraDivePose computeWorldDivePose(float t, double eyeX, double eyeY, double eyeZ, float targetYaw, float targetPitch) {
        float u = span(t, CLOUD_DIVE_START, TOTAL_CUTSCENE_SECONDS), inv = 1.0F - u;
        double radius = 26.0D * Math.pow(inv, 1.65D), liftY = 36.0D * Math.pow(inv, 1.85D);
        float orbitProg = smoothstep(span(u, 0.04F, 0.88F)), orbitDeg = 180.0F * (1.0F - orbitProg);
        double th = Math.toRadians(targetYaw + orbitDeg);
        double camX = eyeX + Math.sin(th) * radius, camY = eyeY + liftY, camZ = eyeZ - Math.cos(th) * radius;
        float geoPitch = (float) Math.toDegrees(Math.atan2(liftY + 0.45D * inv, Math.max(0.001D, radius)));
        float pitch = Mth.lerp(smoothstep(span(u, 0.56F, 1.0F)), Mth.clamp(geoPitch, 10.0F, 72.0F), Mth.clamp(targetPitch, -30.0F, 65.0F));
        double dx = camX - eyeX, dy = camY - eyeY, dz = camZ - eyeZ;
        return new CameraDivePose(camX, camY, camZ, targetYaw + orbitDeg, pitch, (float) (-Math.sin(orbitProg * Math.PI) * 3.0D),
                dx * dx + dy * dy + dz * dz > 0.42D);
    }
}
