package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.GooseClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * 寸鞘·明镜见切镜头力学反馈控制器：
 * 基于欠阻尼二阶谐振弹簧（\(\zeta = 0.5\)，\(\le 1/240\,\text{s}\) 子步积分）与受击方位侧倾，
 * 在顿帧解冻瞬间呈现干脆利落的先猛挑后弹性回正的镜头震感。
 */
public final class IaijutsuCameraMotion {

    static final float STIFFNESS = 170.0F;
    static final float DAMPING = 1.0F * (float) Math.sqrt(STIFFNESS);
    static final float LIMIT_DEG = 7.5F;

    private static float pitchOffset;
    private static float yawOffset;
    private static float rollOffset;
    private static float pitchVel;
    private static float yawVel;
    private static float rollVel;
    private static long lastNanoTime;

    private static float leanSide;
    private static long shakeStartNanos;
    private static long shakeDurationNanos;
    private static float shakeStrength;
    private static boolean active;

    private IaijutsuCameraMotion() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void reset() {
        pitchOffset = yawOffset = rollOffset = 0.0F;
        pitchVel = yawVel = rollVel = 0.0F;
        lastNanoTime = 0L;
        leanSide = 0.0F;
        shakeStartNanos = 0L;
        shakeDurationNanos = 0L;
        shakeStrength = 0.0F;
        active = false;
    }

    public static void triggerClashKick(double sparkX, double sparkZ, boolean preciseOrPerfect, boolean perfect) {
        triggerClashKick(sparkX, sparkZ, perfect, preciseOrPerfect && !perfect, false);
    }

    public static void triggerClashKick(double sparkX, double sparkZ, boolean perfect, boolean precise, boolean fullAzure) {
        double userScale = GooseClientConfig.iaijutsuCameraMotionStrength();
        if (userScale <= 0.001D) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        Vec3 look = player.getLookAngle();
        double dx = sparkX - player.getX();
        double dz = sparkZ - player.getZ();
        double horiz = Math.hypot(dx, dz);
        if (horiz > 1.0E-4D) {
            dx /= horiz;
            dz /= horiz;
            double cross = look.x * dz - look.z * dx;
            leanSide = (float) Mth.clamp(cross * 1.9D, -1.0D, 1.0D);
            if (Math.abs(leanSide) < 0.28F) {
                leanSide = player.getRandom().nextBoolean() ? 0.58F : -0.58F;
            }
        } else {
            leanSide = player.getRandom().nextBoolean() ? 0.65F : -0.65F;
        }

        float scale = (float) userScale;
        active = true;
        long now = System.nanoTime();
        if (lastNanoTime == 0L) {
            lastNanoTime = now;
        }
        if (perfect) {
            float tier = fullAzure ? 1.24F : 1.0F;
            pitchVel -= scale * 36.0F * tier;
            yawVel += leanSide * scale * 22.0F * tier;
            rollVel += leanSide * scale * 32.0F * tier;
            shakeStartNanos = now;
            shakeDurationNanos = fullAzure ? 235_000_000L : 185_000_000L;
            shakeStrength = scale * (fullAzure ? 1.02F : 0.78F);
        } else if (precise) {
            pitchVel -= scale * 25.0F;
            yawVel += leanSide * scale * 16.0F;
            rollVel += leanSide * scale * 24.0F;
            shakeStartNanos = now;
            shakeDurationNanos = 145_000_000L;
            shakeStrength = scale * 0.48F;
        } else {
            // 普通格挡：沉刀受压下沉微倾，不叠加剧烈高频抖动
            pitchVel += scale * 13.5F;
            yawVel += leanSide * scale * 7.5F;
            rollVel += leanSide * scale * 14.0F;
        }
    }

    public static void triggerBrokenKick() {
        double userScale = GooseClientConfig.iaijutsuCameraMotionStrength();
        if (userScale <= 0.001D) {
            return;
        }
        long now = System.nanoTime();
        active = true;
        if (lastNanoTime == 0L) {
            lastNanoTime = now;
        }
        float s = (float) userScale;
        pitchVel += 46.0F * s;
        rollVel += (leanSide >= 0.0F ? 1.0F : -1.0F) * 42.0F * s;
        shakeStartNanos = now;
        shakeDurationNanos = 250_000_000L;
        shakeStrength = 0.90F * s;
    }

    /**
     * 纯数值欠阻尼二阶弹簧积分步进（供运行时与单元测试共用）：返回 {@code [nextOffset, nextVel]}。
     */
    static float[] integrateSpring(float offset, float vel, float dt) {
        if (dt <= 0.0F) {
            return new float[]{offset, vel};
        }
        int steps = Math.max(1, (int) Math.ceil(dt * 240.0F));
        float h = dt / steps;
        for (int i = 0; i < steps; i++) {
            float acc = -STIFFNESS * offset - DAMPING * vel;
            vel += acc * h;
            offset = Mth.clamp(offset + vel * h, -LIMIT_DEG, LIMIT_DEG);
        }
        return new float[]{offset, vel};
    }

    public static void apply(ViewportEvent.ComputeCameraAngles event) {
        if (!active) {
            return;
        }
        if (pitchOffset == 0.0F && yawOffset == 0.0F && rollOffset == 0.0F
                && pitchVel == 0.0F && yawVel == 0.0F && rollVel == 0.0F
                && shakeDurationNanos == 0L) {
            lastNanoTime = 0L;
            active = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.isPaused()) {
            lastNanoTime = System.nanoTime();
            return;
        }

        long now = System.nanoTime();
        float dt;
        if (lastNanoTime == 0L) {
            dt = 0.0F;
        } else {
            dt = Math.min(0.05F, Math.max(0.0F, (now - lastNanoTime) * 1.0E-9F));
        }
        lastNanoTime = now;

        if (dt > 0.0F) {
            int steps = Math.max(1, (int) Math.ceil(dt * 240.0F));
            float h = dt / steps;
            for (int i = 0; i < steps; i++) {
                float ap = -STIFFNESS * pitchOffset - DAMPING * pitchVel;
                float ay = -STIFFNESS * yawOffset - DAMPING * yawVel;
                float ar = -STIFFNESS * rollOffset - DAMPING * rollVel;
                pitchVel += ap * h;
                yawVel += ay * h;
                rollVel += ar * h;
                pitchOffset = Mth.clamp(pitchOffset + pitchVel * h, -LIMIT_DEG, LIMIT_DEG);
                yawOffset = Mth.clamp(yawOffset + yawVel * h, -LIMIT_DEG, LIMIT_DEG);
                rollOffset = Mth.clamp(rollOffset + rollVel * h, -LIMIT_DEG, LIMIT_DEG);
            }
            if (Math.abs(pitchOffset) < 1.0E-4F && Math.abs(pitchVel) < 1.0E-3F) {
                pitchOffset = 0.0F;
                pitchVel = 0.0F;
            }
            if (Math.abs(yawOffset) < 1.0E-4F && Math.abs(yawVel) < 1.0E-3F) {
                yawOffset = 0.0F;
                yawVel = 0.0F;
            }
            if (Math.abs(rollOffset) < 1.0E-4F && Math.abs(rollVel) < 1.0E-3F) {
                rollOffset = 0.0F;
                rollVel = 0.0F;
            }
        }

        float extraPitch = 0.0F;
        float extraRoll = 0.0F;
        if (shakeDurationNanos > 0L) {
            long elapsedNanos = now - shakeStartNanos;
            if (elapsedNanos >= 0L && elapsedNanos < shakeDurationNanos) {
                float elapsedMs = elapsedNanos * 1.0E-6F;
                float rem = 1.0F - (float) elapsedNanos / shakeDurationNanos;
                float factor = rem * rem * shakeStrength
                        * (mc.options.getCameraType().isFirstPerson() ? 0.50F : 0.95F);
                extraRoll = (float) Math.sin(elapsedMs * 0.105D) * 2.5F * factor;
                extraPitch = (float) Math.sin(elapsedMs * 0.145D) * 1.45F * factor;
            } else {
                shakeDurationNanos = 0L;
            }
        }

        if (Math.abs(pitchOffset) > 1.0E-4F || Math.abs(yawOffset) > 1.0E-4F
                || Math.abs(rollOffset) > 1.0E-4F || Math.abs(extraRoll) > 1.0E-4F) {
            event.setPitch(event.getPitch() + pitchOffset + extraPitch);
            event.setYaw(event.getYaw() + yawOffset);
            event.setRoll(event.getRoll() + rollOffset + extraRoll);
        }
    }
}
