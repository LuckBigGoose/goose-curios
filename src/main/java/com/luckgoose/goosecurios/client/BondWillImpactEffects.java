package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.mixin.client.PostChainAccessor;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import com.mojang.math.Axis;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 邦德的意志射击冲击特效管理器
 * 
 * <p>管理射击命中时的视觉和音效反馈
 * 
 * <p>核心功能：
 * <ul>
 *   <li>后处理特效：镜头冲击扭曲效果</li>
 *   <li>冲击波渲染：3D空间中的圆形冲击波</li>
 *   <li>音效播放：命中音效和去重控制</li>
 *   <li>多实例管理：同时追踪多个冲击波实例</li>
 * </ul>
 * 
 * <p>特效细节：
 * <ul>
 *   <li>持续时间：20 tick（1秒）</li>
 *   <li>去重冷却：2 tick 防止同一实体重复触发</li>
 *   <li>着色器参数：基于时间的动态衰减</li>
 * </ul>
 * 
 * @author luckgoose
 */
public class BondWillImpactEffects {
    /** 活跃的冲击波实例列表 */
    private static final List<PunchInstance> INSTANCES = new ArrayList<>();
    
    /** 本地玩家冲击特效剩余tick */
    private static int localTicks;
    
    /** 上次播放特效的开火者实体ID（用于本地开火与服务端命中包去重） */
    private static int lastPlayedShooterId = -1;
    
    /** 去重冷却tick（防止同一开火者短时间内重复触发） */
    private static int duplicateCooldownTicks;

    // 缓存 PostChain Uniform 句柄，避免每帧 HashMap 查找
    private static PostChain cachedPunchChain;
    private static Uniform uDash;
    private static Uniform uPunch;
    private static Uniform uShake;
    private static Uniform uGrab;
    private static Uniform uLock;
    private static Uniform uTime;

    /**
     * 播放射击冲击特效（兼容旧 2 参调用）
     *
     * @param entityId 命中的实体ID（-1表示本地玩家）
     * @param progress 蓄力进度（0.0-1.0）
     */
    public static void play(int entityId, float progress) {
        play(entityId, -1, progress);
    }

    /**
     * 播放射击冲击特效与音效（视觉与音效独立开关，仅对开火者本人施加镜头冲击着色器；
     * 多人模式下未佩戴邦德的意志的旁观客户端默认仍可看到 3D 冲击波并听到空间音效）。
     *
     * @param targetEntityId  被命中的实体ID（-1表示本地玩家）
     * @param shooterEntityId 开火者实体ID（-1表示本地/旧调用）
     * @param progress        蓄力进度（0.0-1.0）
     */
    public static void play(int targetEntityId, int shooterEntityId, float progress) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        boolean isLocalShooter = shooterEntityId == minecraft.player.getId()
                || (shooterEntityId < 0 && (targetEntityId < 0 || targetEntityId == minecraft.player.getId()));
        boolean effectEnabled = isLocalShooter
                ? BondWillClientDisplay.isShotEffectEnabled()
                : shouldAllowWorldImpactEffect();
        boolean soundEnabled = isLocalShooter
                ? BondWillClientDisplay.isShotSoundEnabled()
                : shouldAllowImpactSound();
        if (!effectEnabled && !soundEnabled) {
            return;
        }
        Entity entity = targetEntityId >= 0 ? minecraft.level.getEntity(targetEntityId) : minecraft.player;
        if (entity == null) {
            entity = minecraft.player;
        }
        int dedupKey = shooterEntityId >= 0 ? shooterEntityId : entity.getId();
        if (duplicateCooldownTicks > 0 && lastPlayedShooterId == dedupKey) {
            return;
        }
        lastPlayedShooterId = dedupKey;
        duplicateCooldownTicks = 2;
        if (effectEnabled) {
            INSTANCES.add(new PunchInstance(entity.getId(), 20));
            if (isLocalShooter) {
                localTicks = 20;
                BondWillPostEffectCoordinator.request(minecraft, BondWillPostEffectCoordinator.Effect.PUNCH);
                updateShader(minecraft, 0.0F);
            }
        }
        if (soundEnabled) {
            float volume = 1.0F;
            float pitch = 1.04F;
            minecraft.level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(), ModSounds.BOND_WILL_BOOM.get(), SoundSource.MASTER, volume, pitch, false);
        }
    }

    private static boolean shouldAllowWorldImpactEffect() {
        return !BondWillClientDisplay.isEquipped() || BondWillClientDisplay.isShotEffectEnabled();
    }

    private static boolean shouldAllowImpactSound() {
        return !BondWillClientDisplay.isEquipped() || BondWillClientDisplay.isShotSoundEnabled();
    }

    public static void clear() {
        clearVisuals(Minecraft.getInstance());
        lastPlayedShooterId = -1;
        duplicateCooldownTicks = 0;
    }

    public static void resetUniformCache() {
        cachedPunchChain = null;
        uDash = uPunch = uShake = uGrab = uLock = uTime = null;
    }

    private static void clearVisuals(Minecraft minecraft) {
        INSTANCES.clear();
        localTicks = 0;
        resetUniformCache();
        BondWillPostEffectCoordinator.release(minecraft, BondWillPostEffectCoordinator.Effect.PUNCH);
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            clear();
            return;
        }
        if (duplicateCooldownTicks > 0) {
            duplicateCooldownTicks--;
        }
        if (!shouldAllowWorldImpactEffect()) {
            clearVisuals(minecraft);
            return;
        }
        if (localTicks > 0) {
            localTicks--;
        }
        if (!INSTANCES.isEmpty()) {
            Iterator<PunchInstance> iterator = INSTANCES.iterator();
            while (iterator.hasNext()) {
                PunchInstance instance = iterator.next();
                instance.ticks--;
                if (instance.ticks <= 0) {
                    iterator.remove();
                }
            }
        }
        if (localTicks > 0) {
            BondWillPostEffectCoordinator.request(minecraft, BondWillPostEffectCoordinator.Effect.PUNCH);
            updateShader(minecraft, 0.0F);
        } else {
            BondWillPostEffectCoordinator.release(minecraft, BondWillPostEffectCoordinator.Effect.PUNCH);
        }
    }

    public static void updateFrame(float partialTick) {
        if (localTicks <= 0) {
            return;
        }
        updateShader(Minecraft.getInstance(), partialTick);
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (INSTANCES.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !shouldAllowWorldImpactEffect()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        float partialTick = event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();

        boolean batchStarted = false;
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        try {
            for (int idx = 0; idx < INSTANCES.size(); idx++) {
                PunchInstance instance = INSTANCES.get(idx);
                float remaining = instance.ticks - partialTick;
                float progress = Mth.clamp((20.0F - remaining) / 20.0F, 0.0F, 1.0F);
                if (progress < 0.05F || progress > 0.65F) {
                    continue;
                }
                float ringProgress = (progress - 0.05F) / 0.4F;
                if (ringProgress > 1.0F) {
                    continue;
                }
                Entity entity = minecraft.level.getEntity(instance.entityId);
                if (entity == null) {
                    continue;
                }
                if (!batchStarted) {
                    batchStarted = true;
                    RenderSystem.enableBlend();
                    RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                    RenderSystem.disableCull();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(false);
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                    buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                }
                emitInstanceVertices(poseStack, buffer, cameraPos, entity, ringProgress, partialTick);
            }
            if (batchStarted) {
                tesselator.end();
            }
        } finally {
            if (batchStarted) {
                if (buffer.building()) {
                    try {
                        buffer.discard();
                    } catch (Exception ignored) {
                    }
                }
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
            }
        }
    }

    private static void emitInstanceVertices(PoseStack poseStack, BufferBuilder buffer, Vec3 cameraPos,
                                             Entity entity, float ringProgress, float partialTick) {
        Vec3 interpolated = entity.getPosition(partialTick);
        double eyeHeight = entity instanceof LivingEntity livingEntity ? livingEntity.getEyeHeight() : entity.getBbHeight() * 0.85D;
        Vec3 view = entity.getViewVector(partialTick);
        double px = interpolated.x + view.x * 1.5D - cameraPos.x;
        double py = interpolated.y + eyeHeight + view.y * 1.5D - cameraPos.y;
        double pz = interpolated.z + view.z * 1.5D - cameraPos.z;
        poseStack.pushPose();
        try {
            poseStack.translate(px, py, pz);
            poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getViewYRot(partialTick)));
            poseStack.mulPose(Axis.XP.rotationDegrees(entity.getViewXRot(partialTick)));
            Matrix4f matrix = poseStack.last().pose();
            int alpha = Mth.clamp((int) (255.0F * (1.0F - ringProgress)), 0, 255);
            float size = Mth.lerp(ringProgress, 0.5F, 6.5F);
            float pixelCount = Math.max(1.0F, Mth.lerp(ringProgress, 4.0F, 32.0F));
            float pixelSize = size / pixelCount;
            float inner = Math.max(0.0F, size - 2.0F);
            float maxDistSq = (size + 0.3F) * (size + 0.3F);
            float minDist = Math.max(0.0F, inner - 0.3F);
            float minDistSq = minDist * minDist;
            int steps = (int) size + 1;
            for (int x = 0; x <= steps; x++) {
                int xSq = x * x;
                for (int y = 0; y <= steps; y++) {
                    float distSq = xSq + y * y;
                    if (distSq <= maxDistSq && distSq >= minDistSq) {
                        drawPaintPixel(matrix, buffer, x, y, pixelSize, 240, 250, 255, alpha);
                        if (x != 0) {
                            drawPaintPixel(matrix, buffer, -x, y, pixelSize, 240, 250, 255, alpha);
                        }
                        if (y != 0) {
                            drawPaintPixel(matrix, buffer, x, -y, pixelSize, 240, 250, 255, alpha);
                        }
                        if (x != 0 && y != 0) {
                            drawPaintPixel(matrix, buffer, -x, -y, pixelSize, 240, 250, 255, alpha);
                        }
                    }
                }
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static void drawPaintPixel(Matrix4f matrix, BufferBuilder buffer, int x, int y, float pixelSize, int r, int g, int b, int a) {
        float px = x * pixelSize;
        float py = y * pixelSize;
        float half = pixelSize * 0.5F;
        buffer.vertex(matrix, px - half, py - half, 0.0F).color(r, g, b, a).endVertex();
        buffer.vertex(matrix, px + half, py - half, 0.0F).color(r, g, b, a).endVertex();
        buffer.vertex(matrix, px + half, py + half, 0.0F).color(r, g, b, a).endVertex();
        buffer.vertex(matrix, px - half, py + half, 0.0F).color(r, g, b, a).endVertex();
    }

    private static void updateShader(Minecraft minecraft, float partialTick) {
        PostChain current = BondWillPostEffectCoordinator.currentChainIfMatches(
                minecraft, BondWillPostEffectCoordinator.Effect.PUNCH);
        if (current == null) {
            return;
        }
        float remaining = localTicks - partialTick;
        float punch = 0.0F;
        float shake = 0.0F;
        if (remaining <= 19.0F && remaining > 4.0F) {
            float t = (remaining - 4.0F) / 15.0F;
            punch = t * t * t;
        }
        if (remaining <= 19.0F) {
            shake = remaining / 19.0F;
        }
        try {
            if (cachedPunchChain != current) {
                resolvePunchUniforms(current);
            }
            if (uDash != null) uDash.set(0.0F);
            if (uPunch != null) uPunch.set(Mth.clamp(punch, 0.0F, 1.0F));
            if (uShake != null) uShake.set(Mth.clamp(shake, 0.0F, 1.0F));
            if (uGrab != null) uGrab.set(0.0F);
            if (uLock != null) uLock.set(0.0F);
            if (uTime != null) uTime.set((System.currentTimeMillis() % 1000000L) / 1000.0F);
        } catch (RuntimeException ignored) {
            resetUniformCache();
            // 降级：禁用效果但不崩溃
            BondWillPostEffectCoordinator.release(Minecraft.getInstance(), BondWillPostEffectCoordinator.Effect.PUNCH);
        }
    }

    private static void resolvePunchUniforms(PostChain chain) {
        cachedPunchChain = chain;
        uDash = uPunch = uShake = uGrab = uLock = uTime = null;
        for (PostPass pass : getPasses(chain)) {
            var eff = pass.getEffect();
            Uniform u;
            if ((u = eff.getUniform("DashIntensity")) != null) uDash = u;
            if ((u = eff.getUniform("PunchIntensity")) != null) uPunch = u;
            if ((u = eff.getUniform("ShakeIntensity")) != null) uShake = u;
            if ((u = eff.getUniform("GrabIntensity")) != null) uGrab = u;
            if ((u = eff.getUniform("LockIntensity")) != null) uLock = u;
            if ((u = eff.getUniform("Time")) != null) uTime = u;
        }
    }

    private static List<PostPass> getPasses(PostChain chain) {
        return ((PostChainAccessor) chain).goose_curios$getPasses();
    }

    private static class PunchInstance {
        private final int entityId;
        private int ticks;

        private PunchInstance(int entityId, int ticks) {
            this.entityId = entityId;
            this.ticks = ticks;
        }
    }

}

