package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

/**
 * 寸鞘·明镜见切客户端综合演出调度器：
 * 协同 {@link IaijutsuParryParticleEngine}（四层物理火花与 42 帧冲击星环）、
 * {@link IaijutsuHitlagManager}（顿帧与冲击色散）、{@link IaijutsuCameraMotion}（临界阻尼镜头弹簧）
 * 及 {@link IaijutsuPoseController}（弹簧架刀与受击弹刀回震）。
 */
public final class IaijutsuVfxRenderer {

    private static int vignetteTicks;
    private static int vignetteMaxTicks = 1;
    private static float vignettePeakAlpha;
    private static int vignetteRgb = 0xDC143C;

    private static int fovKickTicks;
    private static int fovKickMaxTicks = 1;
    private static float fovKickPeak;

    private IaijutsuVfxRenderer() {
    }

    public static void clear() {
        vignetteTicks = 0;
        fovKickTicks = 0;
        IaijutsuParryParticleEngine.clear();
        IaijutsuHitlagManager.clear();
        IaijutsuCameraMotion.reset();
        IaijutsuPoseController.clear();
    }

    public static void acceptFx(IaijutsuFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        boolean isLocalActor = packet.actorEntityId() == mc.player.getId();

        // 1. 架刀姿态广播同步（联机第三人称 + 本机校验）
        if (packet.kind() == IaijutsuFxPacket.Kind.GUARD_STANCE) {
            IaijutsuPoseController.setEntityGuarding(packet.actorEntityId(), packet.flags() != 0);
            return;
        }

        // 2. 三阶格挡碰撞爆发（完美格挡 / 精准格挡 / 普通格挡）
        if (packet.kind() == IaijutsuFxPacket.Kind.GUARD_CLASH) {
            boolean perfect = packet.isPerfect();
            boolean precise = packet.isPrecise();
            boolean fullAzure = packet.isFullStackAzure();
            boolean followUp = packet.isFollowUpAuto();
            boolean keepStance = packet.keepGuardStance();

            if (!followUp) {
                IaijutsuPoseController.triggerClashReaction(packet.actorEntityId(), perfect, precise, keepStance);
            }

            Entity actor = mc.level.getEntity(packet.actorEntityId());
            Vec3 clashPos = resolveClientBladeClashPoint(mc, actor, packet);
            float bladeFacingYaw = actor != null ? actor.getYRot() : packet.yaw();

            if (isLocalActor) {
                if (!perfect) {
                    IaijutsuPoseController.muteLocalBlockHurtSound(3);
                }
                if (!followUp) {
                    IaijutsuClientDisplay.notifyLocalGuardResult(perfect, precise, keepStance);
                }
                boolean vfxEnabled = IaijutsuClientDisplay.isVfxEnabledForGrade(perfect, precise);
                boolean soundEnabled = IaijutsuClientDisplay.isSoundEnabledForGrade(perfect, precise);
                // 碰撞瞬间播放对应等级刀鸣（受音效开关控制）并生成绑定刀锋锚点的火花星芒（受特效总开关与分等级开关控制）
                if (soundEnabled) {
                    playLocalClashSound(mc, clashPos.x, clashPos.y, clashPos.z, perfect, precise);
                }
                if (vfxEnabled) {
                    IaijutsuParryParticleEngine.spawnClashBurst(
                            packet.actorEntityId(), clashPos.x, clashPos.y, clashPos.z,
                            bladeFacingYaw, packet.impactPower(), perfect || precise, perfect, fullAzure);
                    if (!followUp && (perfect || precise)) {
                        IaijutsuHitlagManager.triggerParryHitlag(true, perfect, fullAzure);
                    }
                }
                // 关闭弹反特效仅关闭火花/星环/顿帧/色散，弹刀动作与镜头回弹始终保留
                final double kickX = clashPos.x;
                final double kickZ = clashPos.z;
                IaijutsuHitlagManager.afterFreeze(() -> {
                    IaijutsuCameraMotion.triggerClashKick(kickX, kickZ, perfect || precise, perfect);
                    triggerFovKick(perfect ? 7 : 5, perfect ? -0.038F : (precise ? -0.024F : -0.014F));
                });
            } else {
                boolean remoteVfx = GooseClientConfig.IAIJUTSU_VFX_ENABLED.get()
                        && (!IaijutsuClientDisplay.isEquipped() || IaijutsuClientDisplay.isVfxEnabledForGrade(perfect, precise));
                if (remoteVfx) {
                    IaijutsuParryParticleEngine.spawnClashBurst(
                            packet.actorEntityId(), clashPos.x, clashPos.y, clashPos.z,
                            bladeFacingYaw, packet.impactPower(), perfect || precise, perfect, fullAzure);
                }
            }
            return;
        }

        // 3. 普通格挡累计 N 次破防进入 2.0 秒失衡（双心跳 + 红条震颤 + 暗红压迫边缘）
        if (packet.kind() == IaijutsuFxPacket.Kind.GUARD_BROKEN) {
            IaijutsuPoseController.setEntityGuarding(packet.actorEntityId(), false);
            if (isLocalActor) {
                IaijutsuClientDisplay.notifyLocalGuardBroken();
                boolean soundEnabled = IaijutsuClientDisplay.isNormalSoundEnabled();
                boolean vfxEnabled = IaijutsuClientDisplay.isVfxEnabledForGrade(false, false);
                IaijutsuHitlagManager.triggerGuardBrokenFeel(soundEnabled, vfxEnabled);
                IaijutsuCameraMotion.triggerBrokenKick();
                triggerFovKick(10, 0.045F);
                if (vfxEnabled) {
                    triggerScreenPulse(20, 0.38F, 0x9E1422);
                }
            }
            return;
        }

        // 4. 拔刀剑反击 SA 动作同步
        if (!packet.comboId().isEmpty()) {
            Entity actor = mc.level.getEntity(packet.actorEntityId());
            if (actor != null) {
                SlashBladeCompat.applyClientComboMotion(actor, packet.comboId());
            }
        }
    }

    private static Vec3 resolveClientBladeClashPoint(Minecraft mc, Entity actor, IaijutsuFxPacket packet) {
        if (actor == null) {
            return new Vec3(packet.x(), packet.y(), packet.z());
        }
        Vec3 actorEye = actor.getEyePosition(1.0F);
        Vec3 look = actor.getLookAngle();
        if (look.lengthSqr() < 1.0E-6D) {
            look = computeForward(actor.getYRot());
        } else {
            look = look.normalize();
        }
        Vec3 serverRel = new Vec3(packet.x() - actorEye.x, packet.y() - actorEye.y, packet.z() - actorEye.z);
        Vec3 incomingDir = serverRel.lengthSqr() > 1.0E-4D ? serverRel.normalize() : look;

        boolean localFirstPerson = actor == mc.player && mc.options.getCameraType().isFirstPerson();
        if (localFirstPerson) {
            Vec3 right = look.cross(new Vec3(0.0D, 1.0D, 0.0D));
            if (right.lengthSqr() < 1.0E-5D) {
                float yawRad = actor.getYRot() * Mth.DEG_TO_RAD;
                right = new Vec3(-Mth.cos(yawRad), 0.0D, -Mth.sin(yawRad));
            } else {
                right = right.normalize();
            }
            Vec3 camUp = right.cross(look).normalize();
            double lateralShift = Mth.clamp(incomingDir.dot(right), -0.8D, 0.8D) * 0.16D;
            // 对齐第一人称横刀刀刃交汇点（无视仰俯角始终精准落在视野前方的刀锋上）
            return actorEye
                    .add(look.scale(0.84D))
                    .add(camUp.scale(-0.14D))
                    .add(right.scale(0.04D + lateralShift));
        }

        // 第三人称与联机他视角：落在角色胸前横刀刀锋交汇点
        Vec3 bladeDir = look.scale(0.76D).add(incomingDir.scale(0.24D));
        bladeDir = bladeDir.lengthSqr() > 1.0E-6D ? bladeDir.normalize() : look;
        return actorEye.add(bladeDir.scale(0.78D)).add(0.0D, -0.20D, 0.0D);
    }

    private static void playLocalClashSound(Minecraft mc, double x, double y, double z, boolean perfect, boolean precise) {
        if (mc.level == null) {
            return;
        }
        SoundEvent sound = perfect
                ? ModSounds.IAIJUTSU_GUARD_PERFECT.get()
                : (precise ? ModSounds.IAIJUTSU_GUARD_PRECISE.get() : ModSounds.IAIJUTSU_GUARD_NORMAL.get());
        float pitch = 0.96F + mc.level.random.nextFloat() * 0.08F;
        mc.level.playLocalSound(x, y, z, sound, SoundSource.PLAYERS, 1.0F, pitch, false);
    }

    public static void tick() {
        IaijutsuHitlagManager.tick();
        if (fovKickTicks > 0) {
            fovKickTicks--;
        }
        if (!GooseClientConfig.IAIJUTSU_VFX_ENABLED.get()) {
            IaijutsuParryParticleEngine.clear();
            vignetteTicks = 0;
            return;
        }
        IaijutsuParryParticleEngine.tick();

        if (vignetteTicks > 0) {
            vignetteTicks--;
        }
    }

    public static void onComputeFov(ComputeFovModifierEvent event) {
        if (fovKickTicks <= 0 || Math.abs(fovKickPeak) < 1.0E-4F) {
            return;
        }
        float t = (float) fovKickTicks / fovKickMaxTicks;
        float curve = Mth.sin(t * (float) Math.PI);
        event.setNewFovModifier(Math.max(0.1F, event.getNewFovModifier() + fovKickPeak * curve));
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        IaijutsuCameraMotion.apply(event);
    }

    public static void renderHudPre(RenderGuiEvent.Pre event) {
        IaijutsuHitlagManager.onRenderGuiPre(event);
    }

    public static void renderHudOverlay(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || vignetteTicks <= 0) {
            return;
        }
        float remaining = Math.max(0.0F, vignetteTicks - event.getPartialTick());
        float ratio = Mth.clamp(remaining / vignetteMaxTicks, 0.0F, 1.0F);
        float alphaFactor = ratio * ratio * vignettePeakAlpha;
        int edgeAlpha = Mth.clamp(Math.round(alphaFactor * 255.0F), 0, 220);
        if (edgeAlpha <= 2) {
            return;
        }

        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        int bandH = Math.max(24, Math.round(height * 0.24F));
        int bandW = Math.max(28, Math.round(width * 0.18F));

        int rgb = vignetteRgb & 0x00FFFFFF;
        int solid = (edgeAlpha << 24) | rgb;
        int trans = rgb;

        GuiGraphics g = event.getGuiGraphics();
        g.fillGradient(0, 0, width, bandH, solid, trans);
        g.fillGradient(0, height - bandH, width, height, trans, solid);
        renderHorizontalGradient(g, 0, 0, bandW, height, solid, trans);
        renderHorizontalGradient(g, width - bandW, 0, width, height, trans, solid);
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        float partialTick = event.getPartialTick();
        Camera camera = event.getCamera();
        PoseStack poseStack = event.getPoseStack();

        // 渲染寸鞘·明镜见切四层刀锋物理火花与 42 帧斩风星环
        IaijutsuParryParticleEngine.render(poseStack, camera, partialTick);
    }

    private static void triggerScreenPulse(int ticks, float peakAlpha, int rgb) {
        vignetteTicks = Math.max(vignetteTicks, ticks);
        vignetteMaxTicks = Math.max(1, vignetteTicks);
        vignettePeakAlpha = Math.max(vignettePeakAlpha * 0.5F, peakAlpha);
        vignetteRgb = rgb;
    }

    private static void triggerFovKick(int ticks, float fovDelta) {
        fovKickTicks = ticks;
        fovKickMaxTicks = Math.max(1, ticks);
        fovKickPeak = fovDelta;
    }

    private static Vec3 computeForward(float yawDeg) {
        float rad = yawDeg * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
    }

    private static void renderHorizontalGradient(GuiGraphics graphics, int x1, int y1, int x2, int y2, int colLeft, int colRight) {
        Matrix4f pose = graphics.pose().last().pose();
        float aL = ((colLeft >>> 24) & 0xFF) / 255.0F;
        float rL = ((colLeft >>> 16) & 0xFF) / 255.0F;
        float gL = ((colLeft >>> 8) & 0xFF) / 255.0F;
        float bL = (colLeft & 0xFF) / 255.0F;

        float aR = ((colRight >>> 24) & 0xFF) / 255.0F;
        float rR = ((colRight >>> 16) & 0xFF) / 255.0F;
        float gR = ((colRight >>> 8) & 0xFF) / 255.0F;
        float bR = (colRight & 0xFF) / 255.0F;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        buffer.vertex(pose, x1, y2, 0.0F).color(rL, gL, bL, aL).endVertex();
        buffer.vertex(pose, x2, y2, 0.0F).color(rR, gR, bR, aR).endVertex();
        buffer.vertex(pose, x2, y1, 0.0F).color(rR, gR, bR, aR).endVertex();
        buffer.vertex(pose, x1, y1, 0.0F).color(rL, gL, bL, aL).endVertex();
        tesselator.end();
        RenderSystem.disableBlend();
    }
}
