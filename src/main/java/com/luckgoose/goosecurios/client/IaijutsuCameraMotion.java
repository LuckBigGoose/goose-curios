package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.GooseClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * 寸鞘·明镜见切镜头力学反馈控制器：
 * 基于临界阻尼二阶弹簧（≤ 1/240s 子步积分）与受击方位侧倾实现格挡与破防镜头冲击回弹。
 */
public final class IaijutsuCameraMotion {

    private static final float STIFFNESS = 170.0F;
    private static final float DAMPING = 2.0F * (float) Math.sqrt(STIFFNESS);
    private static final float LIMIT_DEG = 6.0F;

    private static float pitchOffset;
    private static float yawOffset;
    private static float rollOffset;
    private static float pitchVel;
    private static float yawVel;
    private static float rollVel;
    private static long lastNanoTime;

    private static float leanSide;
    private static long shakeStartMs;
    private static int shakeDurationMs;
    private static float shakeStrength;

    private IaijutsuCameraMotion() {
    }

    public static void reset() {
        pitchOffset = yawOffset = rollOffset = 0.0F;
        pitchVel = yawVel = rollVel = 0.0F;
        lastNanoTime = 0L;
        leanSide = 0.0F;
        shakeStartMs = 0L;
        shakeDurationMs = 0;
        shakeStrength = 0.0F;
    }

    public static void triggerClashKick(double sparkX, double sparkZ, boolean perfect, boolean apexOrFull) {
        double userScale = GooseClientConfig.IAIJUTSU_CAMERA_MOTION_STRENGTH.get();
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
            // 右叉乘分量决定镜头左右侧倾方向
            double cross = look.x * dz - look.z * dx;
            leanSide = (float) Mth.clamp(cross * 1.8D, -1.0D, 1.0D);
            if (Math.abs(leanSide) < 0.25F) {
                leanSide = player.getRandom().nextBoolean() ? 0.55F : -0.55F;
            }
        } else {
            leanSide = player.getRandom().nextBoolean() ? 0.65F : -0.65F;
        }

        float strength = (float) userScale * (apexOrFull ? 4.5F : (perfect ? 3.1F : 1.75F));
        // 初速度脉冲驱动二阶弹簧产生先猛偏转后平滑回弹的真实力学响应
        pitchVel -= strength * 19.5F;
        yawVel += leanSide * strength * 14.0F;
        rollVel += leanSide * strength * 24.0F;

        if (perfect) {
            shakeStartMs = System.currentTimeMillis();
            shakeDurationMs = apexOrFull ? 210 : 140;
            shakeStrength = (float) userScale * (apexOrFull ? 1.0F : 0.62F);
        }
    }

    public static void triggerBrokenKick() {
        double userScale = GooseClientConfig.IAIJUTSU_CAMERA_MOTION_STRENGTH.get();
        if (userScale <= 0.001D) {
            return;
        }
        float s = (float) userScale;
        pitchVel += 42.0F * s;
        rollVel += (leanSide >= 0.0F ? 1.0F : -1.0F) * 38.0F * s;
        shakeStartMs = System.currentTimeMillis();
        shakeDurationMs = 240;
        shakeStrength = 0.85F * s;
    }

    public static void apply(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.isPaused()) {
            lastNanoTime = System.nanoTime();
            return;
        }

        long now = System.nanoTime();
        if (lastNanoTime == 0L) {
            lastNanoTime = now;
            return;
        }
        float dt = Math.min(0.05F, Math.max(0.0F, (now - lastNanoTime) * 1.0E-9F));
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
        }

        float extraPitch = 0.0F;
        float extraRoll = 0.0F;
        if (shakeDurationMs > 0) {
            long elapsed = System.currentTimeMillis() - shakeStartMs;
            if (elapsed >= 0L && elapsed < shakeDurationMs) {
                float factor = (1.0F - (float) elapsed / shakeDurationMs) * shakeStrength
                        * (mc.options.getCameraType().isFirstPerson() ? 0.42F : 0.90F);
                extraRoll = (float) Math.sin(elapsed * 0.095D) * 2.4F * factor;
                extraPitch = (float) Math.sin(elapsed * 0.135D) * 1.35F * factor;
            } else {
                shakeDurationMs = 0;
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
