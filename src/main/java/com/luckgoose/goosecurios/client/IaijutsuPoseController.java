package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 寸鞘·明镜见切 拔刀剑第一人称 / 第三人称居合架刀与弹刀动作控制器：
 * <ul>
 *   <li>仅驱动刀身（{@code blade*}）从左腰刀鞘以欠阻尼弹簧曲线（120ms）拔出横架于胸前，刀鞘（{@code sheath*}）固定留在腰间</li>
 *   <li>普通格挡：沉刀受震回弹（220ms），稳固保持横刀架势</li>
 *   <li>精准 / 完美格挡：顿帧锁定接触姿态，解冻瞬间以陡峭立方根曲线爆发向外斜挑弹开敌刃（115ms）→ 残心定势滞留（180~220ms）→ 丝滑归鞘（280ms），全程零跳变</li>
 *   <li>反击窗口内再次右键续防：从当前弹开/归鞘位姿平滑过渡回横刀架势；左键触发 SA 时立即交还拔刀剑原生动作</li>
 * </ul>
 */
public final class IaijutsuPoseController {

    private static final long RAISE_DURATION_MS = 120L;
    private static final long SHEATHE_DURATION_MS = 280L;
    private static final long BLOCK_RECOIL_MS = 220L;

    private static final long DEFLECT_SWING_MS = 115L;
    private static final long DEFLECT_HOLD_PRECISE_MS = 180L;
    private static final long DEFLECT_HOLD_PERFECT_MS = 225L;
    private static final long DEFLECT_RETURN_MS = 280L;
    private static final long DEFLECT_INTERRUPT_BLEND_MS = 110L;

    private static final class StanceTracker {
        boolean guarding;
        long transitionStartMs;
        float startWeight;

        // 普通格挡沉刀受震
        long blockRecoilStartMs;

        // 精准/完美格挡三段式居合弹刀（爆发弹开 -> 残心定势 -> 丝滑归鞘）
        boolean deflectActive;
        boolean deflectPerfect;
        boolean waitingForHitlagRelease;
        long deflectStartMs;

        // 续防打断弹刀时的平滑回正插值
        float cancelDeflectFrom;
        boolean cancelDeflectPerfect;
        long cancelDeflectStartMs;
    }

    private record PoseSample(float activeWeight, float deflectFactor, boolean deflectPerfect, float blockRecoil) {
        static final PoseSample INACTIVE = new PoseSample(0.0F, 0.0F, false, 0.0F);
    }

    private static final double SPRING_ZETA = 0.6D;
    private static final double SPRING_OMEGA = 7.0D;
    private static final double SPRING_A = SPRING_ZETA * SPRING_OMEGA;
    private static final double SPRING_WD = SPRING_OMEGA * Math.sqrt(1.0D - SPRING_ZETA * SPRING_ZETA);
    private static final double SPRING_A_OVER_WD = SPRING_A / SPRING_WD;
    private static final double SPRING_END_VAL = 1.0D - Math.exp(-SPRING_A) * (Math.cos(SPRING_WD) + SPRING_A_OVER_WD * Math.sin(SPRING_WD));
    private static final double SPRING_END_VEL = (SPRING_OMEGA * SPRING_OMEGA / SPRING_WD) * Math.exp(-SPRING_A) * Math.sin(SPRING_WD);

    private static final Map<Integer, StanceTracker> ENTITY_STANCES = new ConcurrentHashMap<>();
    private static long localHurtMuteUntilTick = Long.MIN_VALUE;

    // 渲染线程单帧上下文与零分配复用矩阵/向量缓冲（仅渲染线程访问）
    private static LivingEntity currentRenderEntity;
    private static boolean currentFirstPerson;
    private static final Matrix4f CURRENT_CHEST_SPACE = new Matrix4f();
    private static boolean chestSpaceValid;
    private static int guardTransformDepth;

    private static final Matrix4f SCRATCH_SHEATHED = new Matrix4f();
    private static final Matrix4f SCRATCH_GUARD = new Matrix4f();
    private static final Matrix4f SCRATCH_DEFLECT = new Matrix4f();
    private static final Matrix4f SCRATCH_TARGET = new Matrix4f();
    private static final Matrix4f SCRATCH_BLENDED = new Matrix4f();
    private static final Vector3f SCRATCH_POS_A = new Vector3f();
    private static final Vector3f SCRATCH_POS_B = new Vector3f();
    private static final Vector3f SCRATCH_SCALE_A = new Vector3f();
    private static final Vector3f SCRATCH_SCALE_B = new Vector3f();
    private static final Quaternionf SCRATCH_ROT_A = new Quaternionf();
    private static final Quaternionf SCRATCH_ROT_B = new Quaternionf();

    private static int bladeRenderPushDepth;
    private static int bladeRenderPushMask;

    private IaijutsuPoseController() {
    }

    public static boolean hasActiveStances() {
        return !ENTITY_STANCES.isEmpty();
    }

    public static void clear() {
        ENTITY_STANCES.clear();
        localHurtMuteUntilTick = Long.MIN_VALUE;
        endBladeLayerRender();
    }

    /** 客户端 tick 周期剪枝：清理未处于渲染视野、已切物品栏或死亡的过期架势条目，确保 {@link #hasActiveStances()} 及时归零。 */
    public static void tickPrune() {
        if (ENTITY_STANCES.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<Integer, StanceTracker> entry : ENTITY_STANCES.entrySet()) {
            samplePose(entry.getKey(), entry.getValue(), now, true);
        }
    }

    public static void removeEntity(int entityId) {
        ENTITY_STANCES.remove(entityId);
    }

    public static void muteLocalBlockHurtSound(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            localHurtMuteUntilTick = Math.max(localHurtMuteUntilTick, mc.level.getGameTime() + ticks);
        }
    }

    public static boolean isLocalBlockHurtMuted(LivingEntity entity) {
        if (entity == null || !entity.level().isClientSide()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null
                && entity == mc.player
                && mc.level != null
                && mc.level.getGameTime() <= localHurtMuteUntilTick;
    }

    public static void setEntityGuarding(int entityId, boolean guarding) {
        if (!guarding && ENTITY_STANCES.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        StanceTracker tracker = guarding
                ? ENTITY_STANCES.computeIfAbsent(entityId, id -> new StanceTracker())
                : ENTITY_STANCES.get(entityId);
        if (tracker == null) {
            return;
        }
        PoseSample cur = samplePose(entityId, tracker, now, false);

        if (guarding) {
            if (tracker.guarding && !tracker.deflectActive) {
                return;
            }
            if (cur.deflectFactor > 0.01F) {
                tracker.cancelDeflectFrom = cur.deflectFactor;
                tracker.cancelDeflectPerfect = cur.deflectPerfect;
                tracker.cancelDeflectStartMs = now;
            } else {
                tracker.cancelDeflectFrom = 0.0F;
                tracker.cancelDeflectStartMs = 0L;
            }
            tracker.deflectActive = false;
            tracker.waitingForHitlagRelease = false;
            tracker.guarding = true;
            tracker.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
            tracker.transitionStartMs = now;
            return;
        }

        // 若正处于精准/完美弹刀动作中，不让冗余的 guardStance(false) 强行截断弹刀演出
        if (tracker.deflectActive) {
            tracker.guarding = false;
            return;
        }
        if (!tracker.guarding) {
            if (cur == PoseSample.INACTIVE) {
                ENTITY_STANCES.remove(entityId, tracker);
            }
            return;
        }
        tracker.guarding = false;
        tracker.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
        tracker.transitionStartMs = now;
    }

    /**
     * 触发三阶格挡受击动作：
     * <ul>
     *   <li>精准/完美格挡：进入三段式居合弹刀（接触顿帧锁刀 → 爆发向外斜挑弹开 → 残心定势 → 丝滑归鞘）</li>
     *   <li>普通格挡：保持横刀架势并触发沉刀受震回弹</li>
     * </ul>
     */
    public static void triggerClashReaction(int entityId, boolean perfect, boolean precise, boolean keepStance) {
        long now = System.currentTimeMillis();
        if (!perfect && !precise && !keepStance) {
            StanceTracker existing = ENTITY_STANCES.get(entityId);
            if (existing == null) {
                return;
            }
            existing.deflectActive = false;
            existing.waitingForHitlagRelease = false;
            PoseSample cur = samplePose(entityId, existing, now, false);
            existing.guarding = false;
            existing.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
            existing.transitionStartMs = now;
            existing.blockRecoilStartMs = 0L;
            if (existing.startWeight <= 0.001F && cur.deflectFactor <= 0.001F) {
                ENTITY_STANCES.remove(entityId, existing);
            }
            return;
        }
        StanceTracker tracker = ENTITY_STANCES.computeIfAbsent(entityId, id -> new StanceTracker());
        if (perfect || precise) {
            tracker.guarding = false;
            tracker.blockRecoilStartMs = 0L;
            tracker.cancelDeflectFrom = 0.0F;
            tracker.cancelDeflectStartMs = 0L;
            tracker.deflectActive = true;
            tracker.deflectPerfect = perfect;
            tracker.deflectStartMs = now;
            Minecraft mc = Minecraft.getInstance();
            tracker.waitingForHitlagRelease = mc.player != null && mc.player.getId() == entityId;
            return;
        }

        // 普通格挡且保留架势：沉刀受震回弹
        tracker.deflectActive = false;
        tracker.waitingForHitlagRelease = false;
        tracker.guarding = true;
        tracker.startWeight = 1.0F;
        tracker.transitionStartMs = now - RAISE_DURATION_MS;
        tracker.blockRecoilStartMs = now;
    }

    public static void triggerParriedRecoil(int entityId, boolean perfect) {
        triggerClashReaction(entityId, perfect, !perfect, false);
    }

    public static boolean isEntityVisiblyGuarding(LivingEntity entity) {
        if (entity == null || ENTITY_STANCES.isEmpty()) {
            return false;
        }
        StanceTracker tracker = ENTITY_STANCES.get(entity.getId());
        if (tracker == null || !entity.isAlive()) {
            return false;
        }
        ItemStack mainHand = entity.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(mainHand) || !SlashBladeCompat.isBladeSheathed(entity, mainHand)) {
            return false;
        }
        PoseSample sample = samplePose(entity.getId(), tracker, System.currentTimeMillis());
        return sample.activeWeight > 0.02F;
    }

    /**
     * 第三人称玩家手臂与衣袖骨骼招架 / 居合弹刀姿态同步。
     */
    public static void applyThirdPersonArmPose(HumanoidModel<?> model, LivingEntity entity) {
        if (entity == null || ENTITY_STANCES.isEmpty()) {
            return;
        }
        StanceTracker tracker = ENTITY_STANCES.get(entity.getId());
        if (tracker == null || !entity.isAlive()) {
            return;
        }
        ItemStack mainHand = entity.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(mainHand) || !SlashBladeCompat.isBladeSheathed(entity, mainHand)) {
            return;
        }
        PoseSample sample = samplePose(entity.getId(), tracker, System.currentTimeMillis());
        float blend = Mth.clamp(sample.activeWeight, 0.0F, 1.0F);
        if (blend <= 0.02F) {
            return;
        }

        boolean rightHanded = entity.getMainArm() == HumanoidArm.RIGHT;
        ModelPart mainArm = rightHanded ? model.rightArm : model.leftArm;
        float side = rightHanded ? -1.0F : 1.0F;
        float rec = sample.blockRecoil;

        // 1. 横刀护胸架势（含普通格挡沉刀受震）
        float guardX = -1.28F + model.head.xRot * 0.25F + rec * 0.26F;
        float guardY = model.body.yRot + side * (0.52F + rec * 0.10F);
        float guardZ = side * 0.24F;

        // 2. 居合弹刀外挑开锋姿态（手臂果断向外上方甩开，清晰展现弹开敌刃的动作张力）
        float openScale = sample.deflectPerfect ? 1.0F : 0.80F;
        float deflectX = -1.74F + model.head.xRot * 0.25F - 0.10F * openScale;
        float deflectY = model.body.yRot - side * (0.58F * openScale);
        float deflectZ = -side * (0.64F * openScale);

        float d = Mth.clamp(sample.deflectFactor, 0.0F, 1.0F);
        float targetX = Mth.lerp(d, guardX, deflectX);
        float targetY = Mth.lerp(d, guardY, deflectY);
        float targetZ = Mth.lerp(d, guardZ, deflectZ);

        mainArm.xRot = Mth.lerp(blend, mainArm.xRot, targetX);
        mainArm.yRot = Mth.lerp(blend, mainArm.yRot, targetY);
        mainArm.zRot = Mth.lerp(blend, mainArm.zRot, targetZ);

        if (model instanceof PlayerModel<?> playerModel) {
            ModelPart sleeve = rightHanded ? playerModel.rightSleeve : playerModel.leftSleeve;
            sleeve.copyFrom(mainArm);
        }
    }

    public static void beginBladeLayerRender(LivingEntity entity, float partialTick) {
        if (ENTITY_STANCES.isEmpty()) {
            currentRenderEntity = null;
            chestSpaceValid = false;
            guardTransformDepth = 0;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean firstPerson = mc.player != null
                && entity == mc.player
                && mc.options.getCameraType().isFirstPerson();
        beginBladeLayerRenderContext(entity, firstPerson);
    }

    static void beginBladeLayerRenderContext(LivingEntity entity, boolean firstPerson) {
        currentRenderEntity = entity;
        chestSpaceValid = false;
        guardTransformDepth = 0;
        currentFirstPerson = firstPerson;
    }

    public static void captureChestSpaceAfterSetUserPose(PoseStack poseStack) {
        if (currentRenderEntity == null || ENTITY_STANCES.isEmpty()) {
            return;
        }
        CURRENT_CHEST_SPACE.set(poseStack.last().pose())
                .translate(0.0F, 1.5F, 0.0F)
                .scale(0.125F, 0.125F, 0.125F)
                .rotateZ((float) Math.PI);
        chestSpaceValid = true;
    }

    /**
     * 供外部非人形/女仆拔刀剑渲染层直接传入已归一化至 Y-UP 脚底原点 × 0.125 动作空间的胸腔基准矩阵，
     * 使第三方渲染层也能零跳变复用弹簧横刀架势与三段式居合弹刀动画。
     */
    public static void captureDirectYUpMotionSpace(Matrix4f motionSpace) {
        if (currentRenderEntity == null || motionSpace == null) {
            return;
        }
        CURRENT_CHEST_SPACE.set(motionSpace);
        chestSpaceValid = true;
    }

    /**
     * 外部第三人称拔刀剑渲染层便捷入口：一次完成实体绑定与胸腔动作空间捕获（成对调用 {@link #endBladeLayerRender()}）。
     */
    public static void beginExternalBladeLayerRender(LivingEntity entity, Matrix4f motionSpace) {
        beginBladeLayerRenderContext(entity, false);
        captureDirectYUpMotionSpace(motionSpace);
    }

    public static void endBladeLayerRender() {
        currentRenderEntity = null;
        chestSpaceValid = false;
        guardTransformDepth = 0;
        bladeRenderPushDepth = 0;
        bladeRenderPushMask = 0;
        currentFirstPerson = false;
    }

    /** 供拔刀剑刀身绘制 Mixin 成对调用：集中维护递归深度位掩码并在 {@link #endBladeLayerRender()} 自动兜底复位。 */
    public static void pushBladeRenderGuard(ItemStack stack, String targetPart, PoseStack poseStack) {
        if (!hasActiveStances() && bladeRenderPushDepth == 0) {
            return;
        }
        int depth = bladeRenderPushDepth++;
        boolean pushed = depth < 31 && pushGuardBladeTransformIfActive(stack, targetPart, poseStack);
        if (depth < 31) {
            if (pushed) {
                bladeRenderPushMask |= (1 << depth);
            } else {
                bladeRenderPushMask &= ~(1 << depth);
            }
        }
    }

    public static void popBladeRenderGuard(PoseStack poseStack) {
        if (bladeRenderPushDepth <= 0) {
            return;
        }
        int depth = --bladeRenderPushDepth;
        if (depth < 31 && (bladeRenderPushMask & (1 << depth)) != 0) {
            bladeRenderPushMask &= ~(1 << depth);
            popGuardBladeTransform(poseStack);
        }
    }

    /**
     * 在拔刀剑刀身绘制入口（{@code target.startsWith("blade")}）前推入弹簧横刀格挡 / 弹刀插值矩阵。
     * 内置重入保护，防止兼容多个渲染优化路径时重复叠加变换。
     *
     * @return 是否推入了新的 PoseStack 层（需在 RETURN 调用 {@link #popGuardBladeTransform(PoseStack)} 成对出栈）
     */
    public static boolean pushGuardBladeTransformIfActive(ItemStack stack, String targetPart, PoseStack poseStack) {
        LivingEntity entity = currentRenderEntity;
        if (guardTransformDepth > 0 || entity == null || !chestSpaceValid
                || targetPart == null || !targetPart.startsWith("blade")
                || ENTITY_STANCES.isEmpty()) {
            return false;
        }
        StanceTracker tracker = ENTITY_STANCES.get(entity.getId());
        if (tracker == null) {
            return false;
        }
        // 仅对主手拔刀剑应用横刀架势，防止副手或装饰槽拔刀剑被误变形
        ItemStack mainHand = entity.getMainHandItem();
        if (mainHand != null && !mainHand.isEmpty() && stack != null && stack != mainHand) {
            return false;
        }
        // 一旦进入 SA 等真实拔刀动作（comboSeq != NONE / STANDBY），立即 100% 交还拔刀剑原生 MMD 骨骼动画
        if (!SlashBladeCompat.isBladeSheathed(entity, stack)) {
            return false;
        }
        PoseSample sample = samplePose(entity.getId(), tracker, System.currentTimeMillis());
        if (sample.activeWeight <= 0.004F) {
            return false;
        }

        boolean leftHanded = entity.getMainArm() == HumanoidArm.LEFT;
        poseStack.pushPose();
        Matrix4f sheathedMat = SCRATCH_SHEATHED.set(poseStack.last().pose());
        Matrix4f guardMat = buildGuardMatrix(SCRATCH_GUARD, currentFirstPerson, sample.blockRecoil, leftHanded);
        Matrix4f targetMat = guardMat;
        if (sample.deflectFactor > 0.002F) {
            Matrix4f deflectMat = buildDeflectMatrix(SCRATCH_DEFLECT, currentFirstPerson, sample.deflectPerfect, leftHanded);
            targetMat = blendRigidTransform(guardMat, deflectMat, Mth.clamp(sample.deflectFactor, 0.0F, 1.0F), SCRATCH_TARGET);
        }

        float clampedW = Mth.clamp(sample.activeWeight, 0.0F, 1.0F);
        Matrix4f blended = blendRigidTransform(sheathedMat, targetMat, clampedW, SCRATCH_BLENDED);

        // 举刀起手欠阻尼弹簧过冲区间（activeWeight > 1.0）叠加轻微刀尖弹簧张力
        float overshoot = sample.activeWeight - 1.0F;
        if (overshoot > 1.0E-4F && sample.deflectFactor <= 0.01F) {
            Vector3f p = blended.getTranslation(SCRATCH_POS_A);
            Vector3f s = blended.getScale(SCRATCH_SCALE_A);
            Quaternionf q = blended.getUnnormalizedRotation(SCRATCH_ROT_A).normalize();
            q.rotateZ((float) Math.toRadians(-6.5D * overshoot));
            p.add(0.0F, 0.04F * overshoot, -0.02F * overshoot);
            blended.translationRotateScale(p, q, s);
        }

        Matrix4f outPose = poseStack.last().pose();
        outPose.set(blended);

        Matrix3f outNormal = poseStack.last().normal();
        outNormal.set(outPose);
        if (Math.abs(outNormal.determinant()) > 1.0E-8F) {
            outNormal.invert().transpose();
        }
        guardTransformDepth++;
        return true;
    }

    public static void popGuardBladeTransform(PoseStack poseStack) {
        if (guardTransformDepth > 0) {
            guardTransformDepth--;
        }
        poseStack.popPose();
    }

    private static Matrix4f blendRigidTransform(Matrix4f a, Matrix4f b, float t, Matrix4f out) {
        Vector3f posA = a.getTranslation(SCRATCH_POS_A);
        Vector3f posB = b.getTranslation(SCRATCH_POS_B);
        Vector3f scaleA = a.getScale(SCRATCH_SCALE_A);
        Vector3f scaleB = b.getScale(SCRATCH_SCALE_B);
        Quaternionf rotA = a.getUnnormalizedRotation(SCRATCH_ROT_A).normalize();
        Quaternionf rotB = b.getUnnormalizedRotation(SCRATCH_ROT_B).normalize();

        out.translationRotateScale(posA.lerp(posB, t), rotA.slerp(rotB, t).normalize(), scaleA.lerp(scaleB, t));
        return out;
    }

    private static Matrix4f buildGuardMatrix(Matrix4f m, boolean firstPerson, float blockRecoil, boolean leftHanded) {
        float side = leftHanded ? -1.0F : 1.0F;
        if (firstPerson) {
            // 第一人称：刀镡位于主手侧下方，刀锋斜向对侧上方 29° 横亘视野正前方；普通格挡受击时向后沉刀卸震
            m.identity()
                    .translate(side * (0.42F + 0.035F * blockRecoil), -0.22F - 0.055F * blockRecoil, -0.72F + 0.125F * blockRecoil)
                    .rotateY((float) Math.toRadians(side * (23.0F - 6.0F * blockRecoil)))
                    .rotateZ((float) Math.toRadians(side * (-29.0F - 7.5F * blockRecoil)))
                    .rotateX((float) Math.toRadians(-66.0F + 14.0F * blockRecoil))
                    .scale(0.0052F);
        } else {
            // 第三人称：主手持刀镡斜护胸前
            m.set(CURRENT_CHEST_SPACE)
                    .translate(side * (2.15F + 0.25F * blockRecoil), 9.25F - 0.35F * blockRecoil, -2.95F + 0.72F * blockRecoil)
                    .rotateY((float) Math.toRadians(side * (20.0F - 5.0F * blockRecoil)))
                    .rotateZ((float) Math.toRadians(side * (-30.0F - 6.5F * blockRecoil)))
                    .rotateX((float) Math.toRadians(-56.0F + 12.0F * blockRecoil))
                    .scale(0.0625F);
        }
        return m;
    }

    private static Matrix4f buildDeflectMatrix(Matrix4f m, boolean firstPerson, boolean perfect, boolean leftHanded) {
        float side = leftHanded ? -1.0F : 1.0F;
        float amp = perfect ? 1.0F : 0.80F;
        if (firstPerson) {
            // 第一人称居合弹刀极限位：手腕爆发向主手外侧挑开敌刃，刀锋大幅敞开呈残心之势
            m.identity()
                    .translate(side * (0.42F + 0.27F * amp), -0.22F + 0.18F * amp, -0.72F + 0.10F * amp)
                    .rotateY((float) Math.toRadians(side * (23.0F - 64.0F * amp)))
                    .rotateZ((float) Math.toRadians(side * (-29.0F - 52.0F * amp)))
                    .rotateX((float) Math.toRadians(-66.0F + 40.0F * amp))
                    .scale(0.0052F);
        } else {
            // 第三人称居合弹刀极限位：刀身连同主手果断向外上方甩开，极具弹刀威势
            m.set(CURRENT_CHEST_SPACE)
                    .translate(side * (2.15F + 2.65F * amp), 9.25F + 1.45F * amp, -2.95F + 0.90F * amp)
                    .rotateY((float) Math.toRadians(side * (20.0F - 58.0F * amp)))
                    .rotateZ((float) Math.toRadians(side * (-30.0F - 44.0F * amp)))
                    .rotateX((float) Math.toRadians(-56.0F + 32.0F * amp))
                    .scale(0.0625F);
        }
        return m;
    }

    private static PoseSample samplePose(int entityId, StanceTracker tracker, long nowMs) {
        return samplePose(entityId, tracker, nowMs, true);
    }

    private static PoseSample samplePose(int entityId, StanceTracker tracker, long nowMs, boolean allowPrune) {
        // 1. 精准/完美格挡三段式弹刀周期（受击锁刀 -> 爆发外挑弹开 -> 残心定势 -> 丝滑归鞘）
        if (tracker.deflectActive) {
            Minecraft mc = Minecraft.getInstance();
            boolean localActor = mc != null && mc.player != null && mc.player.getId() == entityId;
            if (tracker.waitingForHitlagRelease && localActor && IaijutsuHitlagManager.isFreezeActive()) {
                // 顿帧冻结期间保持定格在架刀碰撞瞬间，解冻毫秒立刻爆发弹刀！
                tracker.deflectStartMs = nowMs;
                return new PoseSample(1.0F, 0.0F, tracker.deflectPerfect, 0.0F);
            }
            tracker.waitingForHitlagRelease = false;

            long holdMs = tracker.deflectPerfect ? DEFLECT_HOLD_PERFECT_MS : DEFLECT_HOLD_PRECISE_MS;
            long elapsed = Math.max(0L, nowMs - tracker.deflectStartMs);
            long holdEnd = DEFLECT_SWING_MS + holdMs;
            long totalMs = holdEnd + DEFLECT_RETURN_MS;

            if (elapsed < DEFLECT_SWING_MS) {
                float p = (float) deflectBurstEase((double) elapsed / DEFLECT_SWING_MS);
                return new PoseSample(1.0F, p, tracker.deflectPerfect, 0.0F);
            }
            if (elapsed < holdEnd) {
                float holdProg = (float) (elapsed - DEFLECT_SWING_MS) / Math.max(1L, holdMs);
                // 残心定势期间保留微弱的卸力舒展余韵
                float settle = 1.0F - 0.05F * holdProg;
                return new PoseSample(1.0F, settle, tracker.deflectPerfect, 0.0F);
            }
            if (elapsed < totalMs) {
                float retProg = (float) (elapsed - holdEnd) / DEFLECT_RETURN_MS;
                float smooth = retProg * retProg * (3.0F - 2.0F * retProg);
                float activeW = 1.0F - smooth;
                float deflectW = Mth.lerp(smooth, 0.95F, 0.40F);
                return new PoseSample(activeW, deflectW, tracker.deflectPerfect, 0.0F);
            }

            tracker.deflectActive = false;
            tracker.startWeight = 0.0F;
            if (allowPrune) {
                ENTITY_STANCES.remove(entityId, tracker);
            }
            return PoseSample.INACTIVE;
        }

        // 2. 常规举刀架势 / 主动收刀归鞘（含续防打断弹刀时的平滑回正）
        float weight = computeStanceWeight(tracker, nowMs);
        float blockRecoil = computeBlockRecoil(tracker, nowMs);
        float cancelDeflect = 0.0F;
        if (tracker.cancelDeflectFrom > 0.005F && tracker.cancelDeflectStartMs > 0L) {
            long cElapsed = Math.max(0L, nowMs - tracker.cancelDeflectStartMs);
            if (cElapsed < DEFLECT_INTERRUPT_BLEND_MS) {
                float t = (float) cElapsed / DEFLECT_INTERRUPT_BLEND_MS;
                float smooth = t * t * (3.0F - 2.0F * t);
                cancelDeflect = tracker.cancelDeflectFrom * (1.0F - smooth);
            } else {
                tracker.cancelDeflectFrom = 0.0F;
                tracker.cancelDeflectStartMs = 0L;
            }
        }
        if (!tracker.guarding && weight <= 0.001F && blockRecoil <= 0.001F && cancelDeflect <= 0.001F) {
            tracker.startWeight = 0.0F;
            if (allowPrune) {
                ENTITY_STANCES.remove(entityId, tracker);
            }
            return PoseSample.INACTIVE;
        }
        return new PoseSample(weight, cancelDeflect, tracker.cancelDeflectPerfect, blockRecoil);
    }

    private static float computeStanceWeight(StanceTracker tracker, long nowMs) {
        long elapsed = Math.max(0L, nowMs - tracker.transitionStartMs);
        if (tracker.guarding) {
            double t = Math.min(1.0D, (double) elapsed / RAISE_DURATION_MS);
            double eased = underdampedSpring(t);
            return (float) (tracker.startWeight + (1.0D - tracker.startWeight) * eased);
        }
        if (tracker.startWeight <= 0.001F) {
            return 0.0F;
        }
        float t = Math.min(1.0F, (float) elapsed / SHEATHE_DURATION_MS);
        float smooth = t * t * (3.0F - 2.0F * t);
        return tracker.startWeight * (1.0F - smooth);
    }

    private static float computeBlockRecoil(StanceTracker tracker, long nowMs) {
        if (tracker.blockRecoilStartMs == 0L) {
            return 0.0F;
        }
        long elapsed = nowMs - tracker.blockRecoilStartMs;
        if (elapsed < 0L || elapsed >= BLOCK_RECOIL_MS) {
            tracker.blockRecoilStartMs = 0L;
            return 0.0F;
        }
        double p = (double) elapsed / BLOCK_RECOIL_MS;
        if (p < 0.30D) {
            return (float) deflectBurstEase(p / 0.30D);
        }
        double rem = 1.0D - (p - 0.30D) / 0.70D;
        return (float) (rem * rem * (3.0D - 2.0D * rem));
    }

    /**
     * 欠阻尼二阶弹簧曲线（用于 120ms 迅疾拔刀横架的轻微过冲张力）。
     */
    private static double underdampedSpring(double t) {
        if (t <= 0.0D || t >= 1.0D) {
            return t;
        }
        double resp = 1.0D - Math.exp(-SPRING_A * t) * (Math.cos(SPRING_WD * t) + SPRING_A_OVER_WD * Math.sin(SPRING_WD * t));
        return resp - (SPRING_END_VAL - 1.0D) * t * t * (3.0D - 2.0D * t) - SPRING_END_VEL * t * t * (t - 1.0D);
    }

    /**
     * 分段立方根陡峭爆发曲线（弹刀瞬间前 40% 极速外挑，后 60% 沉稳刹停）。
     */
    private static double deflectBurstEase(double progress) {
        double p = Math.max(0.0D, progress);
        double split = 0.4D;
        double slope = 1.5D;
        if (p <= split) {
            return slope * p;
        }
        double rem = 1.0D - slope * split;
        double x = (p - split) * slope / rem;
        return 1.0D - rem / Math.cbrt(1.0D + 3.0D * x + 6.0D * x * x);
    }
}
