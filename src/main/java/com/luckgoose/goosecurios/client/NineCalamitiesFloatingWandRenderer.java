package com.luckgoose.goosecurios.client;

import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 九魔·九厄：玩家背后悬浮魔杖 3D 扇翼阵列与魔法光环/粒子动效渲染器（支持第三人称与多人可见）。
 */
@OnlyIn(Dist.CLIENT)
public final class NineCalamitiesFloatingWandRenderer {

    private static final Map<UUID, PlayerFloatingState> STATES = new HashMap<>();

    private NineCalamitiesFloatingWandRenderer() {
    }

    private static final class WandAnimSlot {
        ItemStack wandStack;
        int spellColorRgb;
        boolean present;
        float presence;
        float currentIndex;
        float targetIndex;
        float recoil;
        float spinAngle;

        WandAnimSlot(ItemStack wandStack, int spellColorRgb, int initialIndex) {
            this.wandStack = wandStack;
            this.spellColorRgb = spellColorRgb;
            this.present = true;
            this.presence = 0.01F;
            this.currentIndex = initialIndex;
            this.targetIndex = initialIndex;
        }
    }

    private static final class PlayerFloatingState {
        boolean active;
        final Map<Integer, WandAnimSlot> slots = new LinkedHashMap<>();
        float smoothTotalCount = 1.0F;
        float smoothBodyYaw;
        boolean yawInitialized;
        boolean chanting;
        boolean channeling;
        int chantTotalTicks;
        float chantElapsedSmooth;
        float smoothChantProgress;
        float animTime;
        long lastFrameNanos;
        int idleParticleCounter;
        int missingTicks;
        int inactiveTicks;
    }

    public static void acceptSync(NineCalamitiesFloatingWandsSyncPacket packet) {
        if (packet == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc.player != null && mc.player.getUUID().equals(packet.playerUuid());

        PlayerFloatingState state = STATES.computeIfAbsent(packet.playerUuid(), k -> new PlayerFloatingState());
        state.active = packet.active();

        int activeWandCount;
        if (!packet.active()) {
            for (WandAnimSlot slot : state.slots.values()) {
                slot.present = false;
            }
            activeWandCount = 0;
        } else if (packet.wandsIncluded()) {
            for (WandAnimSlot slot : state.slots.values()) {
                slot.present = false;
            }
            List<FloatingWandEntry> incoming = packet.wands() == null ? List.of() : packet.wands();
            for (int i = 0; i < incoming.size(); i++) {
                FloatingWandEntry entry = incoming.get(i);
                WandAnimSlot existing = state.slots.get(entry.hotbarSlot());
                if (existing == null) {
                    WandAnimSlot created = new WandAnimSlot(entry.wandStack(), entry.spellColorRgb(), i);
                    state.slots.put(entry.hotbarSlot(), created);
                } else {
                    existing.wandStack = entry.wandStack();
                    existing.spellColorRgb = entry.spellColorRgb();
                    existing.present = true;
                    existing.targetIndex = i;
                }
            }
            activeWandCount = incoming.size();
        } else {
            activeWandCount = countPresent(state);
        }

        state.chanting = packet.active() && packet.chanting();
        state.channeling = packet.active() && packet.channeling();
        state.chantTotalTicks = Math.max(0, packet.chantTotalTicks());
        if (state.chanting) {
            state.chantElapsedSmooth = Math.max(0, packet.chantElapsedTicks());
        } else {
            state.chantElapsedSmooth = 0.0F;
        }

        if (packet.burstTriggered()) {
            for (WandAnimSlot slot : state.slots.values()) {
                slot.recoil = 1.0F;
            }
            if (isLocal) {
                NineCalamitiesClientDisplay.notifyLocalVolleyBurst(packet.burstCount());
            }
            // P3: 齐射爆发粒子由追踪端本地生成，零服务端 sendParticles 网络洪峰
            emitClientBurstParticles(mc, packet.playerUuid(), state);
        }

        if (isLocal) {
            boolean hasChargingFloating = false;
            for (WandAnimSlot slot : state.slots.values()) {
                if (slot.present && slot.wandStack != null && !slot.wandStack.isEmpty()
                        && slot.wandStack.getItem() instanceof IWand wand
                        && wand.getSpell(slot.wandStack) instanceof IChargingSpell) {
                    hasChargingFloating = true;
                    break;
                }
            }
            NineCalamitiesVolleyManager.setClientLocalChantState(
                    state.chanting,
                    state.channeling,
                    state.chantTotalTicks,
                    hasChargingFloating
            );
            NineCalamitiesClientDisplay.acceptLocalChantSync(
                    state.active,
                    state.chanting,
                    state.channeling,
                    state.chantTotalTicks,
                    packet.chantElapsedTicks(),
                    activeWandCount
            );
        }
    }

    public static void removePlayer(UUID uuid) {
        if (uuid != null) {
            STATES.remove(uuid);
        }
    }

    public static void clear() {
        STATES.clear();
        NineCalamitiesVolleyManager.clearClientState();
    }

    /**
     * 每客户端 tick 推进吟唱计时与流派环境微粒（低开销）。
     */
    public static void tick() {
        if (STATES.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        boolean vfxEnabled = GooseClientConfig.nineCalamitiesVfxEnabled();

        Iterator<Map.Entry<UUID, PlayerFloatingState>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PlayerFloatingState> mapEntry = it.next();
            UUID uuid = mapEntry.getKey();
            PlayerFloatingState state = mapEntry.getValue();
            Player player = mc.level.getPlayerByUUID(uuid);
            if (player == null || !player.isAlive()) {
                state.missingTicks++;
                if ((!state.active && state.slots.isEmpty()) || state.missingTicks > 40) {
                    it.remove();
                }
                continue;
            }
            state.missingTicks = 0;
            if (!state.active) {
                if (state.slots.isEmpty()) {
                    it.remove();
                    continue;
                }
                // 第一人称本地玩家或视锥外远端玩家不触发 onRenderPlayerPost 衰减 presence，超过 1 秒兜底驱逐以恢复 STATES.isEmpty() 快速路径
                if (++state.inactiveTicks > 20) {
                    state.slots.clear();
                    it.remove();
                }
                continue;
            }
            state.inactiveTicks = 0;
            if (state.chanting) {
                state.chantElapsedSmooth = Math.min(Math.max(1, state.chantTotalTicks) + 40.0F, state.chantElapsedSmooth + 1.0F);
                if (!player.isUsingItem() && state.chantElapsedSmooth > 3.0F) {
                    state.chanting = false;
                    state.channeling = false;
                }
            }

            if (!vfxEnabled || !state.active || state.slots.isEmpty()
                    || player.isInvisible() || BondWillCloakRenderState.shouldCloak(player)) {
                continue;
            }
            // 第一人称自己不刷背后粒子以免挡镜，F5 与他人视角正常可见
            if (player == mc.player && mc.options.getCameraType().isFirstPerson()) {
                continue;
            }

            state.idleParticleCounter++;
            int interval = state.chanting ? 2 : 7;
            if (state.idleParticleCounter % interval != 0) {
                continue;
            }

            int presentCount = countPresent(state);
            if (presentCount <= 0) {
                continue;
            }
            for (WandAnimSlot slot : state.slots.values()) {
                if (!slot.present || slot.presence < 0.35F) {
                    continue;
                }
                if (!state.chanting && mc.level.random.nextFloat() > 0.35F) {
                    continue;
                }
                NineCalamitiesFormationMath.FloatingSlotPose pose = NineCalamitiesFormationMath.computeFloatingPose(
                        player.position(),
                        state.yawInitialized ? state.smoothBodyYaw : player.yBodyRot,
                        player.isCrouching(),
                        Math.round(slot.currentIndex),
                        presentCount,
                        state.animTime,
                        state.smoothChantProgress,
                        slot.recoil,
                        player.getLookAngle()
                );
                float r = ((slot.spellColorRgb >> 16) & 0xFF) / 255.0F;
                float g = ((slot.spellColorRgb >> 8) & 0xFF) / 255.0F;
                float b = (slot.spellColorRgb & 0xFF) / 255.0F;
                float scale = state.chanting ? 0.72F : 0.52F;
                mc.level.addParticle(
                        new DustParticleOptions(new Vector3f(r, g, b), scale),
                        pose.worldPos().x + (mc.level.random.nextDouble() - 0.5D) * 0.16D,
                        pose.worldPos().y + 0.18D + (mc.level.random.nextDouble() - 0.5D) * 0.18D,
                        pose.worldPos().z + (mc.level.random.nextDouble() - 0.5D) * 0.16D,
                        0.0D, 0.015D, 0.0D
                );
                if (state.channeling && (state.idleParticleCounter & 3) == 0) {
                    mc.level.addParticle(
                            ParticleTypes.ENCHANTED_HIT,
                            pose.worldPos().x, pose.worldPos().y + 0.12D, pose.worldPos().z,
                            (mc.level.random.nextDouble() - 0.5D) * 0.06D, 0.02D,
                            (mc.level.random.nextDouble() - 0.5D) * 0.06D
                    );
                }
            }
        }
    }

    private static void emitClientBurstParticles(Minecraft mc, UUID playerUuid, PlayerFloatingState state) {
        if (mc.level == null || !GooseClientConfig.nineCalamitiesVfxEnabled() || state.slots.isEmpty()) {
            return;
        }
        Player player = mc.level.getPlayerByUUID(playerUuid);
        if (player == null || !player.isAlive() || player.isInvisible()
                || BondWillCloakRenderState.shouldCloak(player)
                || (player == mc.player && mc.options.getCameraType().isFirstPerson())) {
            return;
        }
        int presentCount = countPresent(state);
        if (presentCount <= 0) {
            return;
        }
        var rnd = mc.level.random;
        for (WandAnimSlot slot : state.slots.values()) {
            if (!slot.present || slot.presence < 0.2F) {
                continue;
            }
            Vec3 pos = NineCalamitiesFormationMath.computeFloatingPose(
                    player.position(), state.yawInitialized ? state.smoothBodyYaw : player.yBodyRot,
                    player.isCrouching(), Math.round(slot.currentIndex), presentCount,
                    state.animTime, 1.0F, 1.0F, player.getLookAngle()).worldPos();
            DustParticleOptions dust = new DustParticleOptions(new Vector3f(
                    ((slot.spellColorRgb >> 16) & 0xFF) / 255.0F,
                    ((slot.spellColorRgb >> 8) & 0xFF) / 255.0F,
                    (slot.spellColorRgb & 0xFF) / 255.0F), 1.05F);
            for (int i = 0; i < 6; i++) {
                mc.level.addParticle(dust,
                        pos.x + (rnd.nextDouble() - 0.5D) * 0.28D,
                        pos.y + (rnd.nextDouble() - 0.5D) * 0.28D,
                        pos.z + (rnd.nextDouble() - 0.5D) * 0.28D,
                        (rnd.nextDouble() - 0.5D) * 0.08D, (rnd.nextDouble() - 0.5D) * 0.08D, (rnd.nextDouble() - 0.5D) * 0.08D);
            }
            for (int i = 0; i < 3; i++) {
                mc.level.addParticle(ParticleTypes.ENCHANTED_HIT,
                        pos.x + (rnd.nextDouble() - 0.5D) * 0.20D,
                        pos.y + (rnd.nextDouble() - 0.5D) * 0.20D,
                        pos.z + (rnd.nextDouble() - 0.5D) * 0.20D,
                        (rnd.nextDouble() - 0.5D) * 0.12D, (rnd.nextDouble() - 0.5D) * 0.12D, (rnd.nextDouble() - 0.5D) * 0.12D);
            }
        }
    }

    /** 玩家背后浮杖扇阵帧坐标系（复用于 3D 魔杖本体渲染与能量环世界绘制，消除双份重复三角计算）。 */
    private record FormationFrame(double sinYaw, double cosYaw, double aimX, double aimY, double aimZ,
                                  float safeTotal, double baseY, double arcRadius, double bobAmp) {
        static FormationFrame of(Player player, PlayerFloatingState state, float bodyYaw, Vec3 lookDir) {
            double yawRad = Math.toRadians(bodyYaw);
            double sinYaw = Math.sin(yawRad);
            double cosYaw = Math.cos(yawRad);
            double lookLenSq = lookDir.lengthSqr();
            double aimX, aimY, aimZ;
            if (lookLenSq > 1.0E-5D) {
                double invLen = 1.0D / Math.sqrt(lookLenSq);
                aimX = lookDir.x * invLen;
                aimY = lookDir.y * invLen;
                aimZ = lookDir.z * invLen;
            } else {
                aimX = -sinYaw;
                aimY = 0.0D;
                aimZ = cosYaw;
            }
            float safeTotal = Math.max(1.0F, state.smoothTotalCount);
            double baseY = player.isCrouching() ? 1.04D : 1.32D;
            double arcRadius = 0.72D + 0.038D * Math.min(NineCalamitiesFormationMath.MAX_FLOATING_SLOTS, safeTotal)
                    + 0.14D * state.smoothChantProgress;
            double bobAmp = 0.052D * (1.0D - 0.45D * state.smoothChantProgress);
            return new FormationFrame(sinYaw, cosYaw, aimX, aimY, aimZ, safeTotal, baseY, arcRadius, bobAmp);
        }

        void slotOffset(WandAnimSlot slot, PlayerFloatingState state, double[] out) {
            double angleRad = Math.toRadians(computeFanAngleDeg(slot.currentIndex, safeTotal));
            double cosA = Math.cos(angleRad);
            double sinA = Math.sin(angleRad);
            double backDist = 0.78D - 0.20D * (1.0D - cosA) - 0.14D * state.smoothChantProgress;
            double lateral = sinA * arcRadius;
            double vertical = cosA * (arcRadius * 0.58D) - 0.06D;
            double bobY = Math.sin(state.animTime * 2.7D + slot.currentIndex * 1.05D) * bobAmp;
            double thrust = Math.sin(Mth.clamp(slot.recoil, 0.0F, 1.0F) * Math.PI) * 0.34D;
            out[0] = sinYaw * backDist - cosYaw * lateral + aimX * thrust;
            out[1] = baseY + vertical + bobY + aimY * thrust;
            out[2] = -cosYaw * backDist - sinYaw * lateral + aimZ * thrust;
        }
    }

    /**
     * 在玩家本体渲染完成后，渲染背后悬浮的 3D 魔杖扇阵。
     */
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (STATES.isEmpty()
                || PlaybookPlayerTransformRenderer.isSlicing()
                || PlaybookOculusCompat.isShadowPass()
                || !GooseClientConfig.nineCalamitiesVfxEnabled()) {
            return;
        }
        Player player = event.getEntity();
        if (player == null || !player.isAlive() || player.isInvisible()
                || BondWillCloakRenderState.shouldCloak(player)) {
            return;
        }
        PlayerFloatingState state = STATES.get(player.getUUID());
        if (state == null || state.slots.isEmpty()) {
            return;
        }

        float partialTick = event.getPartialTick();
        stepFrameAnimation(state, player, partialTick);
        if (state.slots.isEmpty()) {
            return;
        }

        FormationFrame frame = FormationFrame.of(player, state, state.smoothBodyYaw, player.getViewVector(partialTick));
        float playerPitch = player.getViewXRot(partialTick);
        float chantEase = easeInOutCubic(state.smoothChantProgress);
        float aimPitch = 84.0F + Mth.clamp(playerPitch, -65.0F, 65.0F);
        boolean vibrating = state.smoothChantProgress > 0.25F;
        float vib = vibrating ? (state.smoothChantProgress - 0.25F) * 0.018F : 0.0F;
        int totalDrawCount = Math.max(1, Math.round(state.smoothTotalCount));
        double[] rel = new double[3];

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource bufferSource = event.getMultiBufferSource();
        int packedLight = event.getPackedLight();
        Minecraft mc = Minecraft.getInstance();

        for (WandAnimSlot slot : state.slots.values()) {
            if (slot.presence <= 0.01F || slot.wandStack == null || slot.wandStack.isEmpty()) {
                continue;
            }
            float easePresence = easeOutBack(slot.presence);
            float discreteFanDeg = computeFanAngleDeg(Math.round(slot.currentIndex), totalDrawCount);
            frame.slotOffset(slot, state, rel);

            poseStack.pushPose();
            try {
                poseStack.translate(rel[0], rel[1], rel[2]);

                // 对齐玩家身体平滑滞后朝向：本地 +Z = 玩家前方，-X = 玩家右侧
                poseStack.mulPose(Axis.YP.rotationDegrees(-state.smoothBodyYaw));

                // 扇形径向倾角（吟唱时向准星收敛，待机时如光翼放射展开）
                float radialTilt = Mth.lerp(state.smoothChantProgress, discreteFanDeg * 0.54F, discreteFanDeg * 0.14F);
                float idleSway = Mth.sin(state.animTime * 2.1F + slot.currentIndex * 1.3F) * 3.8F * (1.0F - state.smoothChantProgress);
                poseStack.mulPose(Axis.ZP.rotationDegrees(radialTilt + idleSway));

                // 吟唱/引导时杖尖平滑前倾对准玩家准星方向（+90° 使 +Y 杖尖指向 +Z 前方）
                float idlePitch = -10.0F + Mth.cos(state.animTime * 1.8F + slot.currentIndex) * 2.8F;
                float pitchDeg = Mth.lerp(chantEase, idlePitch, aimPitch);
                // 齐射后坐微微上扬回弹
                pitchDeg -= Mth.sin(slot.recoil * Mth.PI) * 14.0F;
                poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));

                // 自身绕杖轴轻缓旋转（蓄力越满旋转越快，并伴随轻微高能震颤）
                poseStack.mulPose(Axis.YP.rotationDegrees(slot.spinAngle));
                if (vibrating) {
                    poseStack.translate(
                            Mth.sin(state.animTime * 58.0F + slot.currentIndex * 3.1F) * vib,
                            0.0F,
                            Mth.cos(state.animTime * 52.0F + slot.currentIndex * 2.3F) * vib
                    );
                }

                // GROUND 展示模式下所有 Goety 魔杖/法杖/无名法杖均为竖直 +Y，基础缩放 0.5，此处放大至 ~1.45 倍视觉比例
                float scale = (1.42F + 0.14F * state.smoothChantProgress + 0.18F * slot.recoil) * easePresence;
                poseStack.scale(scale, scale, scale);
                poseStack.translate(0.0F, -0.18F, 0.0F);

                mc.getItemRenderer().renderStatic(
                        slot.wandStack,
                        ItemDisplayContext.GROUND,
                        packedLight,
                        OverlayTexture.NO_OVERLAY,
                        poseStack,
                        bufferSource,
                        player.level(),
                        player.getId() * 31 + Math.round(slot.currentIndex)
                );
            } finally {
                poseStack.popPose();
            }
        }
    }

    /**
     * 在世界粒子之后绘制每根悬浮魔杖背后的微光符文能量环（与 BookburnerClientDisplay 同风格加法混合）。
     */
    public static void renderWorldHalos(RenderLevelStageEvent event) {
        if (STATES.isEmpty()
                || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES
                || !GooseClientConfig.nineCalamitiesVfxEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        float partialTick = event.getPartialTick();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        PoseStack poseStack = event.getPoseStack();
        boolean batchStarted = false;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        Matrix4f matrix = null;
        try {
            for (Map.Entry<UUID, PlayerFloatingState> e : STATES.entrySet()) {
                PlayerFloatingState st = e.getValue();
                if (st.slots.isEmpty()) {
                    continue;
                }
                Player p = mc.level.getPlayerByUUID(e.getKey());
                if (p == null || !p.isAlive() || p.isInvisible() || BondWillCloakRenderState.shouldCloak(p)) {
                    continue;
                }
                if (firstPerson && p == mc.player) {
                    continue;
                }
                if (mc.cameraEntity != null && mc.cameraEntity.distanceToSqr(p) > 64.0D * 64.0D) {
                    continue;
                }
                if (!batchStarted) {
                    poseStack.pushPose();
                    matrix = poseStack.last().pose();
                    RenderSystem.disableCull();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(false);
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                    buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                    batchStarted = true;
                }
                double px = Mth.lerp(partialTick, p.xo, p.getX());
                double py = Mth.lerp(partialTick, p.yo, p.getY());
                double pz = Mth.lerp(partialTick, p.zo, p.getZ());
                float bodyYaw = st.yawInitialized ? st.smoothBodyYaw : Mth.rotLerp(partialTick, p.yBodyRotO, p.yBodyRot);
                FormationFrame frame = FormationFrame.of(p, st, bodyYaw, p.getViewVector(partialTick));
                float rightX = (float) -frame.cosYaw();
                float rightZ = (float) -frame.sinYaw();
                double[] rel = new double[3];

                for (WandAnimSlot slot : st.slots.values()) {
                    if (slot.presence <= 0.03F) {
                        continue;
                    }
                    float alphaF = (0.28F + 0.42F * st.smoothChantProgress + 0.30F * slot.recoil) * slot.presence;
                    int alpha = Mth.clamp(Math.round(alphaF * 255.0F), 0, 255);
                    if (alpha <= 4) {
                        continue;
                    }
                    frame.slotOffset(slot, st, rel);
                    float cx = (float) (px + rel[0] - camX);
                    float cy = (float) (py + rel[1] - camY);
                    float cz = (float) (pz + rel[2] - camZ);

                    float radius = (0.14F + 0.09F * st.smoothChantProgress + 0.14F * slot.recoil) * slot.presence;
                    float width = 0.022F + 0.015F * st.smoothChantProgress;
                    int r = (slot.spellColorRgb >> 16) & 0xFF;
                    int g = (slot.spellColorRgb >> 8) & 0xFF;
                    int b = slot.spellColorRgb & 0xFF;
                    emitArcaneRing(matrix, buf, cx, cy, cz, rightX, rightZ,
                            radius, width, r, g, b, alpha, st.animTime * (1.8F + 4.5F * st.smoothChantProgress) + slot.currentIndex);
                }
            }
            if (batchStarted) {
                tess.end();
            }
        } finally {
            if (batchStarted) {
                if (buf.building()) {
                    try {
                        buf.discard();
                    } catch (Exception ignored) {
                    }
                }
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
                poseStack.popPose();
            }
        }
    }

    private static void emitArcaneRing(Matrix4f matrix, BufferBuilder buf,
                                       float cx, float cy, float cz,
                                       float rightX, float rightZ,
                                       float radius, float width,
                                       int r, int g, int b, int alpha, float rotOffset) {
        final int segments = 16;
        final float step = Mth.TWO_PI / segments;
        float rIn = Math.max(0.02F, radius - width);
        float rOut = radius + width;
        int innerAlpha = alpha;
        int outerAlpha = alpha / 4;

        float c0 = Mth.cos(rotOffset);
        float s0 = Mth.sin(rotOffset);
        for (int i = 0; i < segments; i++) {
            float a1 = rotOffset + step * (i + 1);
            float c1 = Mth.cos(a1);
            float s1 = Mth.sin(a1);

            float ux0 = rightX * c0;
            float uy0 = s0;
            float uz0 = rightZ * c0;
            float ux1 = rightX * c1;
            float uy1 = s1;
            float uz1 = rightZ * c1;

            buf.vertex(matrix, cx + ux0 * rIn, cy + uy0 * rIn, cz + uz0 * rIn).color(255, 248, 255, innerAlpha).endVertex();
            buf.vertex(matrix, cx + ux0 * rOut, cy + uy0 * rOut, cz + uz0 * rOut).color(r, g, b, outerAlpha).endVertex();
            buf.vertex(matrix, cx + ux1 * rOut, cy + uy1 * rOut, cz + uz1 * rOut).color(r, g, b, outerAlpha).endVertex();
            buf.vertex(matrix, cx + ux1 * rIn, cy + uy1 * rIn, cz + uz1 * rIn).color(255, 248, 255, innerAlpha).endVertex();

            c0 = c1;
            s0 = s1;
        }
    }

    private static void stepFrameAnimation(PlayerFloatingState state, Player player, float partialTick) {
        long now = System.nanoTime();
        float dt = state.lastFrameNanos == 0L
                ? 0.016F
                : Mth.clamp((now - state.lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        state.lastFrameNanos = now;
        state.animTime += dt;

        float targetYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        if (!state.yawInitialized) {
            state.smoothBodyYaw = targetYaw;
            state.yawInitialized = true;
        } else {
            // 弹簧阻尼式惯性滞后跟随转身
            float diff = Mth.wrapDegrees(targetYaw - state.smoothBodyYaw);
            float follow = 1.0F - (float) Math.exp(-dt * 9.5D);
            state.smoothBodyYaw += diff * follow;
        }

        float targetChant = 0.0F;
        if (state.chanting) {
            if (state.channeling || state.chantTotalTicks <= 0) {
                targetChant = 1.0F;
            } else {
                targetChant = Mth.clamp((state.chantElapsedSmooth + partialTick) / state.chantTotalTicks, 0.0F, 1.0F);
            }
        }
        float chantLerp = 1.0F - (float) Math.exp(-dt * (state.chanting ? 14.0D : 11.0D));
        state.smoothChantProgress = Mth.lerp(chantLerp, state.smoothChantProgress, targetChant);

        int presentCount = countPresent(state);
        if (presentCount > 0) {
            float countLerp = 1.0F - (float) Math.exp(-dt * 10.0D);
            state.smoothTotalCount = Mth.lerp(countLerp, state.smoothTotalCount, presentCount);
        }

        float idxLerp = 1.0F - (float) Math.exp(-dt * 11.0D);
        Iterator<WandAnimSlot> it = state.slots.values().iterator();
        while (it.hasNext()) {
            WandAnimSlot slot = it.next();
            if (slot.present) {
                slot.presence = Math.min(1.0F, slot.presence + dt * 5.2F);
            } else {
                slot.presence = Math.max(0.0F, slot.presence - dt * 4.4F);
                if (slot.presence <= 0.005F) {
                    it.remove();
                    continue;
                }
            }
            slot.currentIndex = Mth.lerp(idxLerp, slot.currentIndex, slot.targetIndex);
            slot.recoil = Math.max(0.0F, slot.recoil - dt * 3.8F);
            float spinSpeed = 34.0F + 260.0F * state.smoothChantProgress + 380.0F * slot.recoil;
            slot.spinAngle = (slot.spinAngle + spinSpeed * dt) % 360.0F;
        }
    }

    private static float computeFanAngleDeg(float index, float total) {
        if (total <= 1.05F) {
            return 0.0F;
        }
        float maxSpread = Math.min(74.0F, 20.0F * (total - 1.0F));
        float norm = Mth.clamp((2.0F * index / (total - 1.0F)) - 1.0F, -1.0F, 1.0F);
        return norm * maxSpread;
    }

    private static int countPresent(PlayerFloatingState state) {
        int count = 0;
        for (WandAnimSlot slot : state.slots.values()) {
            if (slot.present) {
                count++;
            }
        }
        return count;
    }

    private static float easeOutBack(float t) {
        float c1 = 1.55F;
        float c3 = c1 + 1.0F;
        float u = Mth.clamp(t, 0.0F, 1.0F) - 1.0F;
        return 1.0F + c3 * u * u * u + c1 * u * u;
    }

    private static float easeInOutCubic(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x < 0.5F ? 4.0F * x * x * x : 1.0F - (float) Math.pow(-2.0F * x + 2.0F, 3.0D) / 2.0F;
    }
}
