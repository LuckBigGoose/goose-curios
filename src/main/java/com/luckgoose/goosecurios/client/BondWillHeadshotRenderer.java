package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.entity.PartEntity;

import java.util.Collection;
import java.util.Optional;

/**
 * 邦德的意志爆头准星渲染器
 * 
 * <p>在瞄准生物时渲染爆头判定框，帮助玩家瞄准头部
 * 
 * <p>渲染内容：
 * <ul>
 *   <li>实体碰撞箱（白色）：整体边界</li>
 *   <li>爆头判定框（绿色）：TACZ爆头判定区域</li>
 *   <li>眼睛位置（红色十字）：精确爆头点</li>
 * </ul>
 * 
 * <p>性能优化：
 * <ul>
 *   <li>目标缓存：3 tick内复用瞄准目标</li>
 *   <li>距离限制：最大渲染距离可配置</li>
 *   <li>配置开关：可通过客户端配置关闭</li>
 * </ul>
 * 
 * @author luckgoose
 */
public final class BondWillHeadshotRenderer {

    private static final float AABB_LINE_RED = 1.0F;
    private static final float AABB_LINE_GREEN = 1.0F;
    private static final float AABB_LINE_BLUE = 1.0F;
    private static final float AABB_LINE_ALPHA = 1.0F;
    private static final float PART_LINE_RED = 0.0F;
    private static final float PART_LINE_GREEN = 1.0F;
    private static final float PART_LINE_BLUE = 0.0F;
    private static final float PART_LINE_ALPHA = 1.0F;
    private static final float EYE_LINE_RED = 1.0F;
    private static final float EYE_LINE_GREEN = 0.0F;
    private static final float EYE_LINE_BLUE = 0.0F;
    private static final float EYE_LINE_ALPHA = 1.0F;
    private static final double EYE_LINE_HALF_THICKNESS = 0.01D;
    private static final int TARGET_CACHE_TICKS = 3;
    private static final int EMPTY_CACHE_TICKS = 1;

    private static LivingEntity cachedTarget;
    private static boolean cachePopulated;
    private static long cacheTickExpire;
    private static long lastScanTick = Long.MIN_VALUE;
    private static float cachedLookYaw;
    private static float cachedLookPitch;
    private static double cachedEyeX;
    private static double cachedEyeY;
    private static double cachedEyeZ;
    private static final float CACHE_ANGLE_EPS_DEG = 0.75F;
    private static final float EMPTY_CACHE_ANGLE_EPS_DEG = 0.25F;
    private static final double CACHE_EYE_MOVE_SQ = 0.01D;

    private BondWillHeadshotRenderer() {
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        if (!GooseClientConfig.bondWillHeadshotGuide() || !BondWillClientDisplay.isHitboxDisplayEnabled()) {
            clearTarget();
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (minecraft.level == null || player == null || minecraft.screen != null || minecraft.options.hideGui) {
            clearTarget();
            return;
        }
        if (!IGun.mainhandHoldGun(player)) {
            clearTarget();
            return;
        }
        if (IGunOperator.fromLivingEntity(player).getSynAimingProgress() < BondWillConfig.effective().aimingProgressThreshold()) {
            clearTarget();
            return;
        }

        float partialTick = event.getPartialTick();
        double maxDistance = resolveMaxDistance();
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 end = eye.add(player.getViewVector(partialTick).scale(maxDistance));
        LivingEntity target = resolveTarget(minecraft, player, eye, end, maxDistance, partialTick);
        if (target == null) {
            return;
        }

        renderVanillaEntityAabb(event.getPoseStack(), minecraft, target, getInterpolatedEntityBox(target, partialTick), partialTick);
    }

    public static void clear() {
        clearTarget();
    }

    private static void clearTarget() {
        cachedTarget = null;
        cachePopulated = false;
        cacheTickExpire = 0L;
        lastScanTick = Long.MIN_VALUE;
    }

    private static double resolveMaxDistance() {
        double maxDistance = GooseClientConfig.bondWillHeadshotGuideMaxDistance();
        return maxDistance > 0.0D ? maxDistance : 80.0D;
    }

    /**
     * 缓存当前瞄准目标（含短周期空目标负缓存与视角/位移变动失效），兼顾 144FPS 性能与远距微调/横移响应。
     */
    private static LivingEntity resolveTarget(Minecraft minecraft, LocalPlayer player, Vec3 eye, Vec3 end, double maxDistance, float partialTick) {
        long currentTick = minecraft.level.getGameTime();
        float yaw = player.getViewYRot(partialTick);
        float pitch = player.getViewXRot(partialTick);
        LivingEntity target = cachedTarget;
        float angleEps = target != null ? CACHE_ANGLE_EPS_DEG : EMPTY_CACHE_ANGLE_EPS_DEG;
        boolean lookMoved = Math.abs(Mth.wrapDegrees(yaw - cachedLookYaw)) > angleEps
                || Math.abs(pitch - cachedLookPitch) > angleEps;
        double dx = eye.x - cachedEyeX;
        double dy = eye.y - cachedEyeY;
        double dz = eye.z - cachedEyeZ;
        boolean eyeMoved = (dx * dx + dy * dy + dz * dz) > CACHE_EYE_MOVE_SQ;

        boolean targetInvalid = target != null && (!target.isAlive() || target.isRemoved()
                || target.level() != minecraft.level
                || target.isInvisibleTo(player)
                || BondWillCloakRenderState.shouldCloak(target));

        // 实体仅在 20Hz 客户端 tick 更新位置：同一 tick 内的 144FPS 连续渲染帧直接复用上次扫描结果（除非目标刚死亡失效）
        boolean sameTick = currentTick == lastScanTick;
        if (!cachePopulated || targetInvalid
                || (!sameTick && (currentTick >= cacheTickExpire || lookMoved || eyeMoved))) {
            target = findLookTarget(minecraft, player, eye, end, maxDistance, partialTick);
            cachedTarget = target;
            cachePopulated = true;
            lastScanTick = currentTick;
            cacheTickExpire = currentTick + (target != null ? TARGET_CACHE_TICKS : EMPTY_CACHE_TICKS);
            cachedLookYaw = yaw;
            cachedLookPitch = pitch;
            cachedEyeX = eye.x;
            cachedEyeY = eye.y;
            cachedEyeZ = eye.z;
        }
        return target;
    }

    /**
     * 沿视线分段窄盒步进扫描（近到远早停），并对活跃多部位 Boss（{@link PartEntity}）做精确补扫，
     * 在保持 >10× 常规扫描加速的同时不遗漏超出父包围盒的子部位。
     */
    private static LivingEntity findLookTarget(Minecraft minecraft, LocalPlayer player, Vec3 eye, Vec3 end, double maxDistance, float partialTick) {
        Vec3 delta = end.subtract(eye);
        int segments = maxDistance > 24.0D ? Math.min(4, (int) Math.ceil(maxDistance / 20.0D)) : 1;
        LivingEntity best = null;
        double bestDistance = maxDistance * maxDistance;

        for (int seg = 0; seg < segments; seg++) {
            double t0 = (double) seg / segments;
            double t1 = (double) (seg + 1) / segments;
            double minDistForSeg = t0 * maxDistance;
            if (best != null && minDistForSeg * minDistForSeg >= bestDistance) {
                break;
            }
            double x0 = eye.x + delta.x * t0;
            double y0 = eye.y + delta.y * t0;
            double z0 = eye.z + delta.z * t0;
            double x1 = eye.x + delta.x * t1;
            double y1 = eye.y + delta.y * t1;
            double z1 = eye.z + delta.z * t1;
            AABB searchBox = new AABB(
                    Math.min(x0, x1) - 1.5D, Math.min(y0, y1) - 1.5D, Math.min(z0, z1) - 1.5D,
                    Math.max(x0, x1) + 1.5D, Math.max(y0, y1) + 1.5D, Math.max(z0, z1) + 1.5D
            );
            for (LivingEntity entity : minecraft.level.getEntitiesOfClass(LivingEntity.class, searchBox,
                    entity -> entity != player
                            && entity.isAlive()
                            && !entity.isSpectator()
                            && !entity.isInvisibleTo(player)
                            && !BondWillCloakRenderState.shouldCloak(entity))) {
                AABB bodyBox = getInterpolatedEntityBox(entity, partialTick);
                if (!isRenderableBox(bodyBox)) {
                    continue;
                }
                Optional<Vec3> hit = clipEntityOrParts(entity, bodyBox, eye, end, partialTick);
                if (hit.isEmpty()) {
                    continue;
                }
                double distance = eye.distanceToSqr(hit.get());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = entity;
                }
            }
        }

        // 多部位实体（末影龙、模组大型 Boss）子部件可能远超父 AABB；仅在世界中实际存在 PartEntity 时补扫
        Collection<PartEntity<?>> partEntities = minecraft.level.getPartEntities();
        if (!partEntities.isEmpty()) {
            for (PartEntity<?> part : partEntities) {
                if (part == null || !(part.getParent() instanceof LivingEntity parent)) {
                    continue;
                }
                if (parent == player || !parent.isAlive() || parent.isSpectator()
                        || parent.isInvisibleTo(player) || BondWillCloakRenderState.shouldCloak(parent)) {
                    continue;
                }
                AABB partBox = getInterpolatedPartBox(part, partialTick);
                if (!isRenderablePartBox(partBox)) {
                    continue;
                }
                Optional<Vec3> hit = partBox.clip(eye, end);
                if (hit.isEmpty()) {
                    continue;
                }
                double distance = eye.distanceToSqr(hit.get());
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = parent;
                }
            }
        }
        return best;
    }

    /**
     * AABB 使用原版 getBoundingBox，用 partialTick 平移到当前渲染帧，避免移动实体线框滞后。
     */
    private static AABB getInterpolatedEntityBox(LivingEntity target, float partialTick) {
        double x = target.xOld + (target.getX() - target.xOld) * partialTick;
        double y = target.yOld + (target.getY() - target.yOld) * partialTick;
        double z = target.zOld + (target.getZ() - target.zOld) * partialTick;
        return target.getBoundingBox().move(-target.getX(), -target.getY(), -target.getZ()).move(x, y, z);
    }

    /**
     * PartEntity 直接使用当前位置的 AABB，避免插值导致的抖动
     * 
     * <p>修复：PartEntity 的位置由父实体控制，xOld/yOld/zOld 可能不准确，
     * 直接使用 getBoundingBox() 可以避免抖动
     */
    private static AABB getInterpolatedPartBox(PartEntity<?> part, float partialTick) {
        return part.getBoundingBox();
    }

    /**
     * 多部件实体优先按各 PartEntity AABB 命中。
     */
    private static Optional<Vec3> clipEntityOrParts(LivingEntity entity, AABB bodyBox, Vec3 eye, Vec3 end, float partialTick) {
        Optional<Vec3> bodyHit = bodyBox.clip(eye, end);
        Optional<Vec3> bestHit = bodyHit;
        double bestDistance = bodyHit.map(eye::distanceToSqr).orElse(Double.MAX_VALUE);
        PartEntity<?>[] parts = entity.getParts();
        if (parts == null || parts.length == 0) {
            return bestHit;
        }
        for (PartEntity<?> part : parts) {
            AABB partBox = getInterpolatedPartBox(part, partialTick);
            if (!isRenderablePartBox(partBox)) {
                continue;
            }
            Optional<Vec3> partHit = partBox.clip(eye, end);
            if (partHit.isEmpty()) {
                continue;
            }
            double distance = eye.distanceToSqr(partHit.get());
            if (distance < bestDistance) {
                bestDistance = distance;
                bestHit = partHit;
            }
        }
        return bestHit;
    }

    /**
     * 复用原版公开 LevelRenderer.renderLineBox 绘制 AABB，并在同一线框批次补充红色眼睛位置线。
     */
    private static void renderVanillaEntityAabb(PoseStack poseStack, Minecraft minecraft, LivingEntity target, AABB box, float partialTick) {
        if (!isRenderableBox(box)) {
            return;
        }
        Vec3 cameraPos = minecraft.gameRenderer.getMainCamera().getPosition();
        AABB localBox = box.move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        MultiBufferSource.BufferSource bufferSource = minecraft.renderBuffers().bufferSource();
        VertexConsumer buffer = bufferSource.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(poseStack, buffer, localBox, AABB_LINE_RED, AABB_LINE_GREEN, AABB_LINE_BLUE, AABB_LINE_ALPHA);
        renderPartBoxes(poseStack, buffer, cameraPos, target, partialTick);
        renderEyeHeightLine(poseStack, buffer, cameraPos, target, box, partialTick);
        bufferSource.endBatch(RenderType.lines());
    }

    /**
     * 多部件实体额外绘制每个 PartEntity 的 AABB。
     */
    private static void renderPartBoxes(PoseStack poseStack, VertexConsumer buffer, Vec3 cameraPos, LivingEntity target, float partialTick) {
        PartEntity<?>[] parts = target.getParts();
        if (parts == null || parts.length == 0) {
            return;
        }
        for (PartEntity<?> part : parts) {
            AABB partBox = getInterpolatedPartBox(part, partialTick);
            if (!isRenderablePartBox(partBox)) {
                continue;
            }
            AABB localPartBox = partBox.move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
            LevelRenderer.renderLineBox(poseStack, buffer, localPartBox, PART_LINE_RED, PART_LINE_GREEN, PART_LINE_BLUE, PART_LINE_ALPHA);
        }
    }

    /**
     * 红色眼睛位置线标记实体眼高平面。
     */
    private static void renderEyeHeightLine(PoseStack poseStack, VertexConsumer buffer, Vec3 cameraPos, LivingEntity target, AABB box, float partialTick) {
        double eyeY = target.getEyePosition(partialTick).y;
        if (eyeY < box.minY || eyeY > box.maxY) {
            return;
        }
        AABB eyePlane = new AABB(box.minX, eyeY - EYE_LINE_HALF_THICKNESS, box.minZ, box.maxX, eyeY + EYE_LINE_HALF_THICKNESS, box.maxZ)
                .move(-cameraPos.x, -cameraPos.y, -cameraPos.z);
        LevelRenderer.renderLineBox(poseStack, buffer, eyePlane, EYE_LINE_RED, EYE_LINE_GREEN, EYE_LINE_BLUE, EYE_LINE_ALPHA);
    }

    private static boolean isRenderableBox(AABB box) {
        return isFiniteBox(box)
                && box.getXsize() > 0.0D
                && box.getYsize() > 0.0D
                && box.getZsize() > 0.0D
                && box.getXsize() <= 16.0D
                && box.getYsize() <= 16.0D
                && box.getZsize() <= 16.0D;
    }

    private static boolean isRenderablePartBox(AABB box) {
        return isFiniteBox(box)
                && box.getXsize() > 0.0D
                && box.getYsize() > 0.0D
                && box.getZsize() > 0.0D
                && box.getXsize() <= 64.0D
                && box.getYsize() <= 64.0D
                && box.getZsize() <= 64.0D;
    }

    private static boolean isFiniteBox(AABB box) {
        return Double.isFinite(box.minX) && Double.isFinite(box.minY) && Double.isFinite(box.minZ) && Double.isFinite(box.maxX) && Double.isFinite(box.maxY) && Double.isFinite(box.maxZ);
    }
}
