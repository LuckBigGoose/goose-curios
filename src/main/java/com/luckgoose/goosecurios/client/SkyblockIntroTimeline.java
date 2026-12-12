package com.luckgoose.goosecurios.client;

import net.minecraft.util.Mth;

/**
 * 空岛入场动画时间轴与缓动数学调度器（无 OpenGL 依赖，总长 {@value #TOTAL_CUTSCENE_SECONDS} 秒）。
 * <ul>
 *   <li>{@code 0.00s ~ 8.20s} 第一幕（{@link Stage#ACT1_BOOK_AND_GOOSE}）：第一人称翻书批复，大鹅突袭拍碎书本；</li>
 *   <li>{@code 8.20s ~ 11.90s} 第二幕上（{@link Stage#ACT2_PANORAMIC_THROW}）：切至深空全景，晃晃打碎并撕开空间裂隙揪出寰宇星蛆，抛给大鹅回旋飞踢；</li>
 *   <li>{@code 11.90s ~ 20.25s} 第二幕下（{@link Stage#ACT2_PLANET_SHATTER}）：星蛆高速击穿地球，四层地质崩解并推进内核光点；</li>
 *   <li>{@code 20.25s ~ 25.15s} 第三幕（{@link Stage#ACT3_CLOUD_AND_LANDING}）：单一连续螺旋穿云俯冲，从正面绕至背面接入第一人称。</li>
 * </ul>
 */
public final class SkyblockIntroTimeline {

    // Act I: Book reading & LuckGoose smash
    public static final float BOOK_OPEN_END = 0.55F;
    public static final float CATCHPHRASE_START = 0.55F;
    public static final float CATCHPHRASE_END = 6.20F;

    public static final float GOOSE_ENTER_START = 6.20F;
    public static final float GOOSE_GLARE_START = 6.80F;
    public static final float GOOSE_HONK_TIME = 7.30F;
    public static final float GOOSE_SMASH_IMPACT = 7.78F;
    public static final float ACT1_BOOK_END = 8.20F;

    // Act II-A: Panoramic space rift, maggot yank & LuckGoose spin kick
    public static final float PANORAMA_START = ACT1_BOOK_END;
    public static final float PANORAMA_SETTLE = 9.00F;
    public static final float RIFT_PUNCH_WINDUP = 9.05F;
    public static final float RIFT_PUNCH_TIME = 9.48F;
    public static final float RIFT_OPEN_TIME = RIFT_PUNCH_TIME;
    public static final float RIFT_RIP_START = 9.80F;
    public static final float MAGGOT_GRAB_TIME = 10.22F;
    public static final float RIFT_HEAL_START = 10.64F;
    public static final float RIFT_HEAL_END = 11.16F;
    public static final float MAGGOT_TOSS_TIME = 10.96F;
    public static final float GOOSE_KICK_TIME = 11.76F;
    public static final float GOOSE_KICK_HITSTOP_END = 11.90F;
    public static final float COMET_SHOT_START = GOOSE_KICK_HITSTOP_END;

    // Act II-B: Maggot flight, 4-layer planetary shatter & core dive
    public static final float PLANET_SCENE_START = COMET_SHOT_START;
    public static final float MAGGOT_IMPACT_TIME = 12.46F;
    public static final float MAGGOT_EXIT_TIME = 12.68F;
    public static final float BLACK_CRACK_START = 13.38F;
    public static final float WORLD_SHATTER_TIME = 14.00F;
    public static final float SPLASH_OUT_START = 16.85F;
    public static final float CORE_DIVE_START = SPLASH_OUT_START;
    public static final float CENTER_DOT_HOLD = 18.75F;
    public static final float DOT_ZOOM_START = 18.95F;
    public static final float ACT2_END = 20.25F;

    // Act III: Continuous spiral cloud dive into first-person
    public static final float CLOUD_DIVE_START = ACT2_END;
    public static final float CLOUD_CLEAR_TIME = 22.30F;
    public static final float ESTABLISH_END = 23.60F;
    public static final float TOTAL_CUTSCENE_SECONDS = 25.15F;

    // Non-blocking closing title card after handoff
    public static final float TITLE_START = 24.45F;
    public static final float TITLE_END = 27.85F;

    public enum Stage {
        ACT1_BOOK_AND_GOOSE,
        ACT2_PANORAMIC_THROW,
        ACT2_PLANET_SHATTER,
        ACT3_CLOUD_AND_LANDING,
        TITLE_ONLY,
        FINISHED
    }

    public record PageWindow(int pageIndex, float startTime, float endTime, float flipDuration, float stampTime) {}

    public record CameraDivePose(
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            float roll,
            boolean detached
    ) {}

    private SkyblockIntroTimeline() {
    }

    public static Stage stageAt(float t) {
        if (t < ACT1_BOOK_END) {
            return Stage.ACT1_BOOK_AND_GOOSE;
        }
        if (t < PLANET_SCENE_START) {
            return Stage.ACT2_PANORAMIC_THROW;
        }
        if (t < ACT2_END) {
            return Stage.ACT2_PLANET_SHATTER;
        }
        if (t < TOTAL_CUTSCENE_SECONDS) {
            return Stage.ACT3_CLOUD_AND_LANDING;
        }
        if (t < TITLE_END) {
            return Stage.TITLE_ONLY;
        }
        return Stage.FINISHED;
    }

    /** 为 N 页口头禅分配翻页与落印时间窗口（首页预留阅读延迟，末页收束承接大鹅突袭）。 */
    public static PageWindow[] computeCatchphraseWindows(int pageCount) {
        int count = Math.max(1, Math.min(12, pageCount));
        PageWindow[] windows = new PageWindow[count];
        float totalSpan = CATCHPHRASE_END - CATCHPHRASE_START;
        float weightSum = 0.0F;
        float[] weights = new float[count];
        for (int i = 0; i < count; i++) {
            float w;
            if (count == 1) {
                w = 1.0F;
            } else if (i == count - 1) {
                w = 0.56F;
            } else {
                w = (float) Math.pow(0.86D, i);
            }
            weights[i] = w;
            weightSum += w;
        }
        float cursor = CATCHPHRASE_START;
        for (int i = 0; i < count; i++) {
            float dur = totalSpan * (weights[i] / weightSum);
            boolean isClimax = (i == count - 1) && count > 1;
            float effectiveFlip;
            if (i == 0) {
                effectiveFlip = 0.0F;
            } else if (isClimax) {
                effectiveFlip = Math.min(0.20F, dur * 0.30F);
            } else {
                effectiveFlip = Mth.clamp(dur * 0.30F, 0.17F, 0.28F);
            }
            float stampDelay;
            if (i == 0) {
                stampDelay = Math.min(0.26F, dur * 0.25F);
            } else if (isClimax) {
                stampDelay = 0.05F;
            } else {
                stampDelay = Math.min(0.07F, dur * 0.10F);
            }
            float stampAt = Math.min(cursor + dur - 0.04F, cursor + effectiveFlip + stampDelay);
            windows[i] = new PageWindow(i, cursor, cursor + dur, effectiveFlip, stampAt);
            cursor += dur;
        }
        return windows;
    }

    public static float span(float t, float start, float end) {
        if (end <= start) {
            return t >= end ? 1.0F : 0.0F;
        }
        return Mth.clamp((t - start) / (end - start), 0.0F, 1.0F);
    }

    public static float smoothstep(float x) {
        float c = Mth.clamp(x, 0.0F, 1.0F);
        return c * c * (3.0F - 2.0F * c);
    }

    public static float easeOutCubic(float x) {
        float c = Mth.clamp(x, 0.0F, 1.0F);
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv;
    }

    public static float easeInOutCubic(float x) {
        float c = Mth.clamp(x, 0.0F, 1.0F);
        return c < 0.5F
                ? 4.0F * c * c * c
                : 1.0F - (float) Math.pow(-2.0F * c + 2.0F, 3.0D) * 0.5F;
    }

    public static float easeInQuart(float x) {
        float c = Mth.clamp(x, 0.0F, 1.0F);
        return c * c * c * c;
    }

    public static float easeOutQuint(float x) {
        float c = Mth.clamp(x, 0.0F, 1.0F);
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv * inv * inv;
    }

    /** 书本拍碎切入全景时的暖金闪光。 */
    public static float bookSmashTransitionFlash(float t) {
        float flashStart = GOOSE_SMASH_IMPACT - 0.03F;
        float flashPeak = GOOSE_SMASH_IMPACT + 0.14F;
        float flashEnd = GOOSE_SMASH_IMPACT + 0.60F;
        if (t < flashStart || t > flashEnd) {
            return 0.0F;
        }
        if (t < flashPeak) {
            return easeOutCubic(span(t, flashStart, flashPeak)) * 0.58F;
        }
        return (1.0F - easeOutCubic(span(t, flashPeak, flashEnd))) * 0.58F;
    }

    /** 击裂空间、撕开裂隙与飞踢命中的短促打击闪白。 */
    public static float punchOrKickFlash(float t) {
        float punch = pulseFlash(t, RIFT_PUNCH_TIME, 0.02F, 0.05F, 0.22F, 0.42F);
        float rip = pulseFlash(t, RIFT_RIP_START + 0.08F, 0.02F, 0.04F, 0.20F, 0.28F);
        float kick = pulseFlash(t, GOOSE_KICK_TIME, 0.02F, 0.05F, 0.24F, 0.52F);
        return Math.max(Math.max(punch, rip), kick);
    }

    /** 星蛆击穿地球与星球核爆时的过曝闪光。 */
    public static float planetExplosionFlash(float t) {
        float hit = pulseFlash(t, MAGGOT_IMPACT_TIME, 0.03F, 0.05F, 0.30F, 0.50F);
        float exit = pulseFlash(t, MAGGOT_EXIT_TIME, 0.02F, 0.04F, 0.28F, 0.44F);
        float blast = pulseFlash(t, WORLD_SHATTER_TIME, 0.08F, 0.08F, 0.68F, 0.90F);
        return Math.max(Math.max(hit, exit), blast);
    }

    private static float pulseFlash(float t, float center, float pre, float hold, float decay, float peak) {
        float start = center - pre;
        float peakEnd = center + hold;
        float end = peakEnd + decay;
        if (t < start || t > end) {
            return 0.0F;
        }
        if (t < center) {
            return easeOutCubic(span(t, start, center)) * peak;
        }
        if (t < peakEnd) {
            return peak;
        }
        return (1.0F - easeOutCubic(span(t, peakEnd, end))) * peak;
    }

    /** 内核光点拉进至高空穿云的白光转场。 */
    public static float dotToCloudPortalFlashAlpha(float t) {
        float start = ACT2_END - 0.55F;
        float end = ACT2_END + 0.65F;
        if (t < start || t > end) {
            return 0.0F;
        }
        if (t < ACT2_END) {
            return easeInQuart(span(t, start, ACT2_END));
        }
        return 1.0F - easeOutCubic(span(t, ACT2_END, end));
    }

    /** 第三幕柔边云层不透明度。 */
    public static float softCloudLayerAlpha(float t) {
        if (t < CLOUD_DIVE_START || t >= CLOUD_CLEAR_TIME + 0.35F) {
            return 0.0F;
        }
        float fadeOut = 1.0F - easeInOutCubic(span(t, CLOUD_CLEAR_TIME - 0.75F, CLOUD_CLEAR_TIME + 0.35F));
        return Mth.clamp(fadeOut, 0.0F, 1.0F);
    }

    /** 电影宽银幕黑边系数（落地时归零）。 */
    public static float letterboxWeight(float t) {
        if (t < CLOUD_CLEAR_TIME) {
            return smoothstep(span(t, 0.0F, 0.45F));
        }
        if (t >= TOTAL_CUTSCENE_SECONDS) {
            return 0.0F;
        }
        return 1.0F - easeOutCubic(span(t, CLOUD_CLEAR_TIME, TOTAL_CUTSCENE_SECONDS));
    }

    /**
     * 第三幕连续螺旋俯冲相机姿态：自水平半径 26 格、高度 +36 格正面俯视空岛出发，
     * 沿单条平滑曲线绕转 180° 至玩家背面并汇入第一人称视角。
     */
    public static CameraDivePose computeWorldDivePose(
            float t,
            double eyeX,
            double eyeY,
            double eyeZ,
            float targetYaw,
            float targetPitch
    ) {
        float u = span(t, CLOUD_DIVE_START, TOTAL_CUTSCENE_SECONDS);
        float oneMinus = 1.0F - u;
        float safeTargetPitch = Mth.clamp(targetPitch, -30.0F, 65.0F);

        double radius = 26.0D * Math.pow(oneMinus, 1.65D);
        double liftY = 36.0D * Math.pow(oneMinus, 1.85D);

        float orbitProg = smoothstep(span(u, 0.04F, 0.88F));
        float orbitDeg = 180.0F * (1.0F - orbitProg);

        double thetaRad = Math.toRadians(targetYaw + orbitDeg);
        double camX = eyeX + Math.sin(thetaRad) * radius;
        double camY = eyeY + liftY;
        double camZ = eyeZ - Math.cos(thetaRad) * radius;

        float yaw = targetYaw + orbitDeg;
        double lookDrop = liftY + 0.45D * oneMinus;
        float geoPitch = (float) Math.toDegrees(Math.atan2(lookDrop, Math.max(0.001D, radius)));
        float pitchBlend = smoothstep(span(u, 0.56F, 1.0F));
        float pitch = Mth.lerp(pitchBlend, Mth.clamp(geoPitch, 10.0F, 72.0F), safeTargetPitch);

        float roll = (float) (-Math.sin(orbitProg * Math.PI) * 3.0D);

        double distSq = (camX - eyeX) * (camX - eyeX) + (camY - eyeY) * (camY - eyeY) + (camZ - eyeZ) * (camZ - eyeZ);
        boolean detached = distSq > 0.42D;
        return new CameraDivePose(camX, camY, camZ, yaw, pitch, roll, detached);
    }
}
