package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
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
        IaijutsuParryEchoRenderer.clear();
        IaijutsuHitlagManager.clear();
        IaijutsuCameraMotion.reset();
        IaijutsuPoseController.clear();
        SlashBladeIaijutsuBridge.clearClientSaSpeeds();
    }

    public static void acceptFx(IaijutsuFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        boolean isLocalActor = packet.actorEntityId() == mc.player.getId();

        // 1. 架刀姿态广播同步（联机第三人称 + 本机校验；举刀瞬间同步打断残余 SA / 收刀动作）
        if (packet.kind() == IaijutsuFxPacket.Kind.GUARD_STANCE) {
            boolean enteringGuard = packet.flags() != 0;
            if (enteringGuard) {
                Entity actor = mc.level.getEntity(packet.actorEntityId());
                if (actor != null) {
                    SlashBladeIaijutsuBridge.interruptClientComboForGuard(actor);
                }
            }
            IaijutsuPoseController.setEntityGuarding(packet.actorEntityId(), enteringGuard);
            return;
        }

        // 1b. 被弹反目标模型的「白影放大再缩小」残影脉冲（若顿帧活跃，渲染器自动挂起直至解冻瞬间才起播）
        if (packet.kind() == IaijutsuFxPacket.Kind.TARGET_ECHO) {
            boolean perfect = packet.isPerfect();
            boolean fullAzure = packet.isFullStackAzure();
            boolean vfxAllowed = IaijutsuClientDisplay.isEquipped()
                    ? IaijutsuClientDisplay.isTargetEchoVfxEnabled()
                    : (GooseClientConfig.iaijutsuVfxEnabled()
                    && GooseClientConfig.iaijutsuTargetEchoEnabled());
            if (vfxAllowed) {
                int targetId = packet.actorEntityId();
                boolean simplified = IaijutsuClientDisplay.isEquipped() && IaijutsuClientDisplay.isSimplifiedVfxEnabled();
                IaijutsuParryEchoRenderer.triggerEcho(targetId, perfect, fullAzure, simplified);
            }
            return;
        }

        // 2. 三阶格挡碰撞爆发（完美格挡 / 精准格挡 / 普通格挡）
        if (packet.kind() == IaijutsuFxPacket.Kind.GUARD_CLASH) {
            boolean perfect = packet.isPerfect();
            boolean precise = packet.isPrecise();
            boolean fullAzure = packet.isFullStackAzure();
            boolean followUp = packet.isFollowUpAuto();
            boolean keepStance = packet.keepGuardStance();

            boolean holdAuto = followUp && keepStance && (perfect || precise);
            if (!followUp || holdAuto) {
                IaijutsuPoseController.triggerClashReaction(
                        packet.actorEntityId(), perfect, precise, keepStance, holdAuto, packet.impactPower());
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
                } else if (holdAuto) {
                    IaijutsuClientDisplay.notifyLocalHoldAutoGuard(perfect);
                }
                boolean vfxEnabled = IaijutsuClientDisplay.isVfxEnabledForGrade(perfect, precise);
                boolean simplified = IaijutsuClientDisplay.isSimplifiedVfxEnabled();
                boolean soundEnabled = IaijutsuClientDisplay.isSoundEnabledForGrade(perfect, precise);
                // 碰撞瞬间以分层响度零延迟播放对应刀鸣，并在刀锋接触点生成火花（供顿帧锁定碰撞闪光瞬间）
                if (soundEnabled) {
                    playLocalClashSound(mc, clashPos.x, clashPos.y, clashPos.z, perfect, precise, fullAzure, holdAuto);
                }
                if (vfxEnabled) {
                    IaijutsuParryParticleEngine.spawnClashBurst(
                            packet.actorEntityId(), clashPos.x, clashPos.y, clashPos.z,
                            bladeFacingYaw, packet.impactPower(), perfect || precise, perfect, fullAzure, simplified);
                    if (!followUp && (perfect || precise)) {
                        IaijutsuHitlagManager.triggerParryHitlag(perfect, precise, fullAzure, simplified);
                    }
                    if (!followUp && !perfect && !precise && keepStance) {
                        int hitsLeft = IaijutsuClientDisplay.getNormalBlockHitsRemaining();
                        triggerScreenPulse(
                                hitsLeft <= 1 ? 10 : 7,
                                simplified ? (hitsLeft <= 1 ? 0.14F : 0.08F) : (hitsLeft <= 1 ? 0.24F : 0.12F),
                                hitsLeft <= 1 ? 0xB8461C : 0x263442
                        );
                    }
                }
                // 顿帧解冻瞬间同步爆发：径向 RGB 色散（光影下自动切为无白雾边缘光晕）+ 欠阻尼镜头回弹 + FOV 冲击
                final double kickX = clashPos.x;
                final double kickZ = clashPos.z;
                IaijutsuHitlagManager.afterFreeze(() -> {
                    if (vfxEnabled && (perfect || precise) && !holdAuto) {
                        IaijutsuHitlagManager.triggerImpactChromatic(perfect, precise, fullAzure, simplified);
                        if (BondWillPostEffectCoordinator.isExternalShaderModLoaded()) {
                            boolean azureEdge = !simplified && perfect && fullAzure;
                            triggerScreenPulse(
                                    perfect ? 5 : 4,
                                    simplified ? (perfect ? 0.11F : 0.07F) : (perfect ? 0.16F : 0.10F),
                                    azureEdge ? 0x64E8FF : 0xFFE38A
                            );
                        }
                    }
                    IaijutsuCameraMotion.triggerClashKick(kickX, kickZ, perfect, precise, fullAzure);
                    triggerFovKick(
                            holdAuto ? 4 : (perfect ? 7 : (precise ? 5 : 4)),
                            holdAuto
                                    ? (perfect ? -0.020F : -0.014F)
                                    : (perfect ? (fullAzure ? -0.044F : -0.036F) : (precise ? -0.022F : -0.012F))
                    );
                });
            } else {
                boolean remoteVfx = GooseClientConfig.iaijutsuVfxEnabled()
                        && (!IaijutsuClientDisplay.isEquipped() || IaijutsuClientDisplay.isVfxEnabledForGrade(perfect, precise));
                if (remoteVfx) {
                    boolean simplified = IaijutsuClientDisplay.isEquipped() && IaijutsuClientDisplay.isSimplifiedVfxEnabled();
                    IaijutsuParryParticleEngine.spawnClashBurst(
                            packet.actorEntityId(), clashPos.x, clashPos.y, clashPos.z,
                            bladeFacingYaw, packet.impactPower(), perfect || precise, perfect, fullAzure, simplified);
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
                boolean simplified = IaijutsuClientDisplay.isSimplifiedVfxEnabled();
                IaijutsuHitlagManager.triggerGuardBrokenFeel(soundEnabled, vfxEnabled, simplified);
                IaijutsuCameraMotion.triggerBrokenKick();
                triggerFovKick(10, 0.045F);
                if (vfxEnabled) {
                    triggerScreenPulse(simplified ? 12 : 20, simplified ? 0.18F : 0.38F, 0x9E1422);
                }
            }
            return;
        }

        // 4. 拔刀剑反击 SA 动作与客户端释放提速同步
        if (!packet.comboId().isEmpty()) {
            Entity actor = mc.level.getEntity(packet.actorEntityId());
            if (actor != null) {
                SlashBladeIaijutsuBridge.applyClientComboMotion(actor, packet.comboId(), packet.impactPower());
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

    private static void playLocalClashSound(Minecraft mc, double x, double y, double z,
                                            boolean perfect, boolean precise, boolean fullAzure, boolean holdAuto) {
        if (mc.level == null) {
            return;
        }
        SoundEvent sound = perfect
                ? ModSounds.IAIJUTSU_GUARD_PERFECT.get()
                : (precise ? ModSounds.IAIJUTSU_GUARD_PRECISE.get() : ModSounds.IAIJUTSU_GUARD_NORMAL.get());
        float volume = holdAuto
                ? (perfect ? 0.94F : 0.80F)
                : (perfect ? (fullAzure ? 1.20F : 1.12F) : (precise ? 0.88F : 0.66F));
        float basePitch = holdAuto
                ? (perfect ? 0.98F : 0.95F)
                : (perfect ? (fullAzure ? 1.05F : 1.01F) : (precise ? 0.98F : 0.90F));
        float pitchRange = holdAuto ? 0.14F : 0.06F;
        float pitch = basePitch + mc.level.random.nextFloat() * pitchRange;
        mc.level.playLocalSound(x, y, z, sound, SoundSource.PLAYERS, volume, pitch, false);
    }

    public static void tick() {
        IaijutsuHitlagManager.tick();
        IaijutsuPoseController.tickPrune();
        if (fovKickTicks > 0) {
            fovKickTicks--;
        }
        if (!GooseClientConfig.iaijutsuVfxEnabled()) {
            IaijutsuParryParticleEngine.clear();
            IaijutsuParryEchoRenderer.clear();
            vignetteTicks = 0;
            return;
        }
        if (!GooseClientConfig.iaijutsuTargetEchoEnabled()
                || (IaijutsuClientDisplay.isEquipped() && !IaijutsuClientDisplay.isTargetEchoVfxEnabled())) {
            IaijutsuParryEchoRenderer.clear();
        }
        IaijutsuParryParticleEngine.tick();

        if (vignetteTicks > 0) {
            vignetteTicks--;
        }
    }

    public static void onComputeFov(ComputeFovModifierEvent event) {
        float mod = event.getNewFovModifier();
        boolean changed = false;
        // 抵消按住右键横刀格挡减速修饰符对原版 FOV 的缩放拉扯（替代 IaijutsuMovementFovMixin）
        if (IaijutsuClientDisplay.isEquipped() && event.getPlayer() != null) {
            var player = event.getPlayer();
            var inst = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
            var guardMod = inst != null
                    ? inst.getModifier(com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler.GUARD_SLOW_UUID)
                    : null;
            if (guardMod != null && Math.abs(guardMod.getAmount()) >= 1.0E-4D) {
                double mult = 1.0D + guardMod.getAmount();
                float walkSpeed = player.getAbilities().getWalkingSpeed();
                if (mult > 0.05D && walkSpeed > 1.0E-4F) {
                    double curSpeed = inst.getValue();
                    double unguardedSpeed = curSpeed / mult;
                    float fovScale = Minecraft.getInstance().options.fovEffectScale().get().floatValue();
                    float flyingFactor = player.getAbilities().flying ? 1.1F : 1.0F;
                    mod += (float) ((unguardedSpeed - curSpeed) / (2.0D * walkSpeed)) * flyingFactor * fovScale;
                    changed = true;
                }
            }
        }
        if (fovKickTicks > 0 && Math.abs(fovKickPeak) >= 1.0E-4F) {
            float t = (float) fovKickTicks / fovKickMaxTicks;
            mod = Math.max(0.1F, mod + fovKickPeak * Mth.sin(t * (float) Math.PI));
            changed = true;
        }
        if (changed) {
            event.setNewFovModifier(mod);
        }
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        IaijutsuCameraMotion.apply(event);
    }

    public static void renderHudPre(RenderGuiEvent.Pre event) {
        IaijutsuHitlagManager.onRenderGuiPre(event);
    }

    public static void renderHudOverlay(RenderGuiEvent.Post event) {
        if (vignetteTicks <= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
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

        int r = (vignetteRgb >>> 16) & 0xFF;
        int g = (vignetteRgb >>> 8) & 0xFF;
        int b = vignetteRgb & 0xFF;

        Matrix4f pose = event.getGuiGraphics().pose().last().pose();
        com.mojang.blaze3d.vertex.VertexConsumer buffer = event.getGuiGraphics().bufferSource()
                .getBuffer(net.minecraft.client.renderer.RenderType.gui());
        // Top band
        buffer.vertex(pose, 0, 0, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, 0, bandH, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, width, bandH, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, width, 0, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        // Bottom band
        buffer.vertex(pose, 0, height - bandH, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, 0, height, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, width, height, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, width, height - bandH, 0.0F).color(r, g, b, 0).endVertex();
        // Left band
        buffer.vertex(pose, 0, 0, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, 0, height, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, bandW, height, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, bandW, 0, 0.0F).color(r, g, b, 0).endVertex();
        // Right band
        buffer.vertex(pose, width - bandW, 0, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, width - bandW, height, 0.0F).color(r, g, b, 0).endVertex();
        buffer.vertex(pose, width, height, 0.0F).color(r, g, b, edgeAlpha).endVertex();
        buffer.vertex(pose, width, 0, 0.0F).color(r, g, b, edgeAlpha).endVertex();
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || IaijutsuParryParticleEngine.isEmpty()) {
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
}
