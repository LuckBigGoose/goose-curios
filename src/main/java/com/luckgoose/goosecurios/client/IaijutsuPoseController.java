package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge;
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
    private static final long DEFLECT_KEEP_SWING_MS = 105L;
    private static final long DEFLECT_KEEP_HOLD_MS = 110L;
    private static final long DEFLECT_KEEP_RETURN_MS = 150L;
    private static final long DEFLECT_HOLD_AUTO_SWING_MS = 75L;
    private static final long DEFLECT_HOLD_AUTO_HOLD_MS = 60L;
    private static final long DEFLECT_HOLD_AUTO_RETURN_MS = 125L;
    private static final long DEFLECT_CHAIN_BLEND_MS = 60L;
    private static final long DEFLECT_INTERRUPT_BLEND_MS = 110L;

    /**
     * 5 套不同方向与节奏的弹刀姿态变体（相对于横刀架势的增量位移与旋转），确保连续格挡不再千篇一律。
     */
    private record ClashVariant(
            float fpDx, float fpDy, float fpDz,
            float fpRotYDeg, float fpRotZDeg, float fpRotXDeg,
            float tpDx, float tpDy, float tpDz,
            float tpRotYDeg, float tpRotZDeg, float tpRotXDeg,
            float armDx, float armDySide, float armDzSide
    ) {
    }

    /** 3 套普通格挡沉刀受震变体（沉刀下压 / 向内偏震 / 向外微挑震颤）。 */
    private record RecoilVariant(
            float fpDx, float fpDy, float fpDz,
            float fpRotYDeg, float fpRotZDeg, float fpRotXDeg,
            float tpDx, float tpDy, float tpDz,
            float tpRotYDeg, float tpRotZDeg, float tpRotXDeg,
            float armDx, float armDySide, float armDzSide
    ) {
    }

    private static final ClashVariant[] CLASH_VARIANTS = {
            // 0. 上挑外拨：经典大幅向右外上方甩开敌刃
            new ClashVariant(
                    0.28F, 0.19F, 0.09F, -64.0F, -52.0F, 40.0F,
                    2.70F, 1.55F, 0.85F, -58.0F, -44.0F, 32.0F,
                    -0.56F, -1.10F, -0.88F
            ),
            // 1. 逆袈裟内切：反方向向胸前对侧斜切偏折
            new ClashVariant(
                    -0.24F, 0.11F, 0.13F, 44.0F, 38.0F, 22.0F,
                    -2.15F, 0.95F, 1.10F, 40.0F, 34.0F, 18.0F,
                    -0.24F, 0.46F, 0.42F
            ),
            // 2. 沉腕下压卸力：紧凑向下外侧压刀泄劲
            new ClashVariant(
                    0.16F, -0.18F, 0.15F, -36.0F, -26.0F, -24.0F,
                    1.55F, -1.45F, 1.20F, -34.0F, -22.0F, -20.0F,
                    0.34F, -0.44F, -0.36F
            ),
            // 3. 紧凑横振截锋：短促俐落的小幅度横向架切
            new ClashVariant(
                    0.11F, 0.05F, 0.17F, -28.0F, -16.0F, 18.0F,
                    1.05F, 0.45F, 1.35F, -24.0F, -14.0F, 14.0F,
                    -0.18F, -0.36F, -0.28F
            ),
            // 4. 高位斜撩反震：举柄上托迎击重劈
            new ClashVariant(
                    -0.08F, 0.23F, 0.06F, 26.0F, -44.0F, 46.0F,
                    -0.75F, 1.85F, 0.55F, 22.0F, -38.0F, 38.0F,
                    -0.62F, 0.18F, -0.52F
            )
    };

    private static final RecoilVariant[] RECOIL_VARIANTS = {
            // 0. 沉刀下压
            new RecoilVariant(
                    0.035F, -0.055F, 0.125F, -6.0F, -7.5F, 14.0F,
                    0.25F, -0.35F, 0.72F, -5.0F, -6.5F, 12.0F,
                    0.26F, 0.10F, 0.00F
            ),
            // 1. 向内偏震
            new RecoilVariant(
                    -0.045F, -0.030F, 0.115F, 11.0F, 9.0F, 10.0F,
                    -0.32F, -0.20F, 0.66F, 9.5F, 8.0F, 8.5F,
                    0.18F, -0.14F, 0.12F
            ),
            // 2. 向外微挑震颤
            new RecoilVariant(
                    0.055F, 0.025F, 0.135F, -13.0F, -12.0F, 18.0F,
                    0.42F, 0.18F, 0.78F, -11.0F, -10.5F, 15.0F,
                    0.12F, 0.16F, -0.14F
            )
    };

    private static final class StanceTracker {
        boolean guarding;
        long transitionStartMs;
        float startWeight;

        // 普通格挡沉刀受震（带变体与幅度差异）
        long blockRecoilStartMs;
        int recoilVariant;
        int lastRecoilVariant = -1;
        float recoilAmp = 1.0F;

        // 精准/完美格挡三段式居合弹刀（爆发弹开 -> 残心定势 -> 归鞘 或 回正横刀架势）
        boolean deflectActive;
        boolean deflectPerfect;
        boolean deflectReturnToGuard;
        boolean deflectHoldAuto;
        boolean waitingForHitlagRelease;
        long deflectStartMs;
        int deflectVariant;
        int lastClashVariant = -1;
        float deflectAmp = 1.0F;
        float deflectJitterDeg;

        // 连续格挡平滑衔接：上一击弹刀尚未完全归位时无缝过渡至下一变体
        float prevDeflectFrom;
        int prevDeflectVariant;
        float prevDeflectAmp = 1.0F;
        float prevDeflectJitterDeg;

        // 续防/松手打断弹刀时的平滑回正插值
        float cancelDeflectFrom;
        int cancelDeflectVariant;
        float cancelDeflectAmp = 1.0F;
        float cancelDeflectJitterDeg;
        long cancelDeflectStartMs;

        int clashCounter;
    }

    /** 零分配复用姿态采样结构，消除每帧多实体/多部位重复构造 {@code new PoseSample} 导致的 GC 抖动。 */
    private static final class PoseSample {
        boolean inactive;
        float activeWeight;
        float deflectFactor;
        int deflectVariant;
        float deflectAmp = 1.0F;
        float deflectJitterDeg;
        float prevDeflectWeight;
        int prevDeflectVariant;
        float prevDeflectAmp = 1.0F;
        float prevDeflectJitterDeg;
        float blockRecoil;
        int recoilVariant;
        float recoilAmp = 1.0F;

        PoseSample setInactive() {
            this.inactive = true;
            this.activeWeight = 0.0F;
            this.deflectFactor = 0.0F;
            this.deflectVariant = 0;
            this.deflectAmp = 1.0F;
            this.deflectJitterDeg = 0.0F;
            this.prevDeflectWeight = 0.0F;
            this.prevDeflectVariant = 0;
            this.prevDeflectAmp = 1.0F;
            this.prevDeflectJitterDeg = 0.0F;
            this.blockRecoil = 0.0F;
            this.recoilVariant = 0;
            this.recoilAmp = 1.0F;
            return this;
        }

        PoseSample set(
                float activeWeight,
                float deflectFactor,
                int deflectVariant,
                float deflectAmp,
                float deflectJitterDeg,
                float prevDeflectWeight,
                int prevDeflectVariant,
                float prevDeflectAmp,
                float prevDeflectJitterDeg,
                float blockRecoil,
                int recoilVariant,
                float recoilAmp
        ) {
            this.inactive = false;
            this.activeWeight = activeWeight;
            this.deflectFactor = deflectFactor;
            this.deflectVariant = deflectVariant;
            this.deflectAmp = deflectAmp;
            this.deflectJitterDeg = deflectJitterDeg;
            this.prevDeflectWeight = prevDeflectWeight;
            this.prevDeflectVariant = prevDeflectVariant;
            this.prevDeflectAmp = prevDeflectAmp;
            this.prevDeflectJitterDeg = prevDeflectJitterDeg;
            this.blockRecoil = blockRecoil;
            this.recoilVariant = recoilVariant;
            this.recoilAmp = recoilAmp;
            return this;
        }
    }

    private static final ThreadLocal<PoseSample> SCRATCH_SAMPLE = ThreadLocal.withInitial(PoseSample::new);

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
    private static final Matrix4f SCRATCH_PREV_DEFLECT = new Matrix4f();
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
        if (!ENTITY_STANCES.isEmpty()) {
            ENTITY_STANCES.remove(entityId);
        }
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
        setEntityGuardingAt(entityId, guarding, System.currentTimeMillis());
    }

    static void setEntityGuardingAt(int entityId, boolean guarding, long now) {
        if (!guarding && ENTITY_STANCES.isEmpty()) {
            return;
        }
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
                tracker.cancelDeflectVariant = cur.deflectVariant;
                tracker.cancelDeflectAmp = cur.deflectAmp;
                tracker.cancelDeflectJitterDeg = cur.deflectJitterDeg;
                tracker.cancelDeflectStartMs = now;
            } else {
                tracker.cancelDeflectFrom = 0.0F;
                tracker.cancelDeflectStartMs = 0L;
            }
            tracker.deflectActive = false;
            tracker.deflectReturnToGuard = false;
            tracker.deflectHoldAuto = false;
            tracker.prevDeflectFrom = 0.0F;
            tracker.waitingForHitlagRelease = false;
            tracker.guarding = true;
            tracker.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
            tracker.transitionStartMs = now;
            return;
        }

        // 若正处于精准/完美弹刀动作中：
        // - 按住续挡态收到松手/反击到期信号：若已进入回正架势阶段则立刻平滑转为归鞘；仍在挥出/定势阶段则改为弹完顺势归鞘
        // - 非按住态的冗余 guardStance(false)：保留完整弹刀演出不被截断
        if (tracker.deflectActive) {
            tracker.guarding = false;
            if (tracker.deflectReturnToGuard) {
                long swingMs = resolveDeflectSwingMs(tracker);
                long holdMs = resolveDeflectHoldMs(tracker);
                long elapsed = Math.max(0L, now - tracker.deflectStartMs);
                tracker.deflectReturnToGuard = false;
                if (elapsed >= swingMs + holdMs) {
                    tracker.deflectActive = false;
                    tracker.deflectHoldAuto = false;
                    tracker.prevDeflectFrom = 0.0F;
                    tracker.waitingForHitlagRelease = false;
                    tracker.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
                    tracker.transitionStartMs = now;
                    if (cur.deflectFactor > 0.01F) {
                        tracker.cancelDeflectFrom = cur.deflectFactor;
                        tracker.cancelDeflectVariant = cur.deflectVariant;
                        tracker.cancelDeflectAmp = cur.deflectAmp;
                        tracker.cancelDeflectJitterDeg = cur.deflectJitterDeg;
                        tracker.cancelDeflectStartMs = now;
                    }
                }
            }
            return;
        }
        if (!tracker.guarding) {
            if (cur.inactive) {
                ENTITY_STANCES.remove(entityId, tracker);
            }
            return;
        }
        tracker.guarding = false;
        tracker.startWeight = Mth.clamp(cur.activeWeight, 0.0F, 1.0F);
        tracker.transitionStartMs = now;
    }

    /**
     * 触发三阶格挡受击动作（便捷 4 参入口，保持历史兼容）。
     */
    public static void triggerClashReaction(int entityId, boolean perfect, boolean precise, boolean keepStance) {
        triggerClashReaction(entityId, perfect, precise, keepStance, false, 8.0F);
    }

    /**
     * 触发三阶格挡受击动作（含连续不重复的多样化变体方向与幅度差异）：
     * <ul>
     *   <li>精准/完美格挡且松手（{@code !keepStance}）：接触顿帧锁刀 → 多样化方向爆发弹开 → 残心定势 → 丝滑归鞘</li>
     *   <li>精准/完美格挡且按住右键续挡（{@code keepStance}）：多样化方向与幅度爆发弹开 → 短促定势 → 平滑回正横刀架势待命</li>
     *   <li>普通格挡（{@code !perfect && !precise && keepStance}）：保持横刀架势并触发 3 种差异化沉刀受震回弹</li>
     * </ul>
     */
    public static void triggerClashReaction(int entityId, boolean perfect, boolean precise,
                                            boolean keepStance, boolean holdAuto, float impactPower) {
        triggerClashReactionAt(entityId, perfect, precise, keepStance, holdAuto, impactPower, System.currentTimeMillis());
    }

    static void triggerClashReactionAt(int entityId, boolean perfect, boolean precise,
                                       boolean keepStance, boolean holdAuto, float impactPower, long now) {
        if (!perfect && !precise && !keepStance) {
            StanceTracker existing = ENTITY_STANCES.get(entityId);
            if (existing == null) {
                return;
            }
            existing.deflectActive = false;
            existing.deflectReturnToGuard = false;
            existing.deflectHoldAuto = false;
            existing.prevDeflectFrom = 0.0F;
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
        PoseSample prevSample = samplePose(entityId, tracker, now, false);
        tracker.clashCounter++;
        long hash = mixClashHash(entityId, tracker.clashCounter, now, Float.floatToRawIntBits(impactPower));

        if (perfect || precise) {
            if (prevSample.deflectFactor > 0.05F) {
                tracker.prevDeflectFrom = prevSample.deflectFactor;
                tracker.prevDeflectVariant = prevSample.deflectVariant;
                tracker.prevDeflectAmp = prevSample.deflectAmp;
                tracker.prevDeflectJitterDeg = prevSample.deflectJitterDeg;
            } else {
                tracker.prevDeflectFrom = 0.0F;
            }
            tracker.guarding = keepStance;
            tracker.blockRecoilStartMs = 0L;
            tracker.cancelDeflectFrom = 0.0F;
            tracker.cancelDeflectStartMs = 0L;
            tracker.deflectActive = true;
            tracker.deflectPerfect = perfect;
            tracker.deflectReturnToGuard = keepStance;
            tracker.deflectHoldAuto = holdAuto;
            tracker.deflectStartMs = now;
            tracker.deflectVariant = selectNonRepeatingVariant(tracker.lastClashVariant, CLASH_VARIANTS.length, hash);
            tracker.lastClashVariant = tracker.deflectVariant;
            tracker.deflectAmp = computeDeflectAmplitude(perfect, holdAuto, impactPower, hash >>> 16);
            tracker.deflectJitterDeg = computeAngleJitterDeg(hash >>> 32, 5.5F);
            Minecraft mc = Minecraft.getInstance();
            tracker.waitingForHitlagRelease = !holdAuto && mc != null && mc.player != null && mc.player.getId() == entityId;
            return;
        }

        // 普通格挡且保留架势：3 种差异化沉刀受震回弹
        tracker.deflectActive = false;
        tracker.deflectReturnToGuard = false;
        tracker.deflectHoldAuto = false;
        tracker.prevDeflectFrom = 0.0F;
        tracker.waitingForHitlagRelease = false;
        tracker.guarding = true;
        tracker.startWeight = 1.0F;
        tracker.transitionStartMs = now - RAISE_DURATION_MS;
        tracker.blockRecoilStartMs = now;
        tracker.recoilVariant = selectNonRepeatingVariant(tracker.lastRecoilVariant, RECOIL_VARIANTS.length, hash);
        tracker.lastRecoilVariant = tracker.recoilVariant;
        tracker.recoilAmp = computeRecoilAmplitude(impactPower, hash >>> 16);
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
        if (!SlashBladeIaijutsuBridge.isSlashBlade(mainHand) || !SlashBladeIaijutsuBridge.isBladeCurrentlySheathed(entity, mainHand)) {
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
        if (!SlashBladeIaijutsuBridge.isSlashBlade(mainHand) || !SlashBladeIaijutsuBridge.isBladeCurrentlySheathed(entity, mainHand)) {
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
        float rec = sample.blockRecoil * sample.recoilAmp;
        RecoilVariant recoilVar = RECOIL_VARIANTS[Mth.clamp(sample.recoilVariant, 0, RECOIL_VARIANTS.length - 1)];

        // 1. 横刀护胸架势（含普通格挡差异化沉刀受震）
        float guardX = -1.28F + model.head.xRot * 0.25F + rec * recoilVar.armDx();
        float guardY = model.body.yRot + side * (0.52F + rec * recoilVar.armDySide());
        float guardZ = side * (0.24F + rec * recoilVar.armDzSide());

        float targetX = guardX;
        float targetY = guardY;
        float targetZ = guardZ;

        // 2. 上一击衔接过渡与当前居合弹刀变体姿态（多方向开锋/内切/下压/上托）
        if (sample.prevDeflectWeight > 0.005F) {
            ClashVariant prevVar = CLASH_VARIANTS[Mth.clamp(sample.prevDeflectVariant, 0, CLASH_VARIANTS.length - 1)];
            float pw = Mth.clamp(sample.prevDeflectWeight, 0.0F, 1.0F);
            float pAmp = sample.prevDeflectAmp;
            targetX = Mth.lerp(pw, targetX, guardX + prevVar.armDx() * pAmp);
            targetY = Mth.lerp(pw, targetY, guardY + side * prevVar.armDySide() * pAmp);
            targetZ = Mth.lerp(pw, targetZ, guardZ + side * prevVar.armDzSide() * pAmp);
        }

        float d = Mth.clamp(sample.deflectFactor, 0.0F, 1.0F);
        if (d > 0.005F) {
            ClashVariant curVar = CLASH_VARIANTS[Mth.clamp(sample.deflectVariant, 0, CLASH_VARIANTS.length - 1)];
            float amp = sample.deflectAmp;
            float deflectX = guardX + curVar.armDx() * amp;
            float deflectY = guardY + side * curVar.armDySide() * amp;
            float deflectZ = guardZ + side * curVar.armDzSide() * amp;
            targetX = Mth.lerp(d, targetX, deflectX);
            targetY = Mth.lerp(d, targetY, deflectY);
            targetZ = Mth.lerp(d, targetZ, deflectZ);
        }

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
        return pushGuardBladeTransformAt(stack, targetPart, poseStack, System.currentTimeMillis());
    }

    static boolean pushGuardBladeTransformAt(ItemStack stack, String targetPart, PoseStack poseStack, long nowMs) {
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
        if (!SlashBladeIaijutsuBridge.isBladeCurrentlySheathed(entity, stack)) {
            return false;
        }
        PoseSample sample = samplePose(entity.getId(), tracker, nowMs);
        if (sample.activeWeight <= 0.004F) {
            return false;
        }

        boolean leftHanded = entity.getMainArm() == HumanoidArm.LEFT;
        poseStack.pushPose();
        Matrix4f sheathedMat = SCRATCH_SHEATHED.set(poseStack.last().pose());
        Matrix4f guardMat = buildGuardMatrix(SCRATCH_GUARD, currentFirstPerson,
                sample.blockRecoil, sample.recoilVariant, sample.recoilAmp, leftHanded);
        Matrix4f targetMat = guardMat;
        if (sample.prevDeflectWeight > 0.002F) {
            Matrix4f prevMat = buildDeflectMatrix(SCRATCH_PREV_DEFLECT, currentFirstPerson,
                    sample.prevDeflectVariant, sample.prevDeflectAmp, sample.prevDeflectJitterDeg, leftHanded);
            targetMat = blendRigidTransform(guardMat, prevMat, Mth.clamp(sample.prevDeflectWeight, 0.0F, 1.0F), SCRATCH_TARGET);
        }
        if (sample.deflectFactor > 0.002F) {
            Matrix4f deflectMat = buildDeflectMatrix(SCRATCH_DEFLECT, currentFirstPerson,
                    sample.deflectVariant, sample.deflectAmp, sample.deflectJitterDeg, leftHanded);
            targetMat = blendRigidTransform(targetMat, deflectMat, Mth.clamp(sample.deflectFactor, 0.0F, 1.0F), SCRATCH_TARGET);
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

    private static Matrix4f buildGuardMatrix(Matrix4f m, boolean firstPerson,
                                             float blockRecoil, int recoilVariantIdx, float recoilAmp,
                                             boolean leftHanded) {
        float side = leftHanded ? -1.0F : 1.0F;
        float rec = blockRecoil * recoilAmp;
        RecoilVariant v = RECOIL_VARIANTS[Mth.clamp(recoilVariantIdx, 0, RECOIL_VARIANTS.length - 1)];
        if (firstPerson) {
            // 第一人称：刀镡位于主手侧下方，刀锋斜向对侧上方 29° 横亘视野正前方；普通格挡按变体差异化卸震
            m.identity()
                    .translate(side * (0.42F + v.fpDx() * rec), -0.22F + v.fpDy() * rec, -0.72F + v.fpDz() * rec)
                    .rotateY((float) Math.toRadians(side * (23.0F + v.fpRotYDeg() * rec)))
                    .rotateZ((float) Math.toRadians(side * (-29.0F + v.fpRotZDeg() * rec)))
                    .rotateX((float) Math.toRadians(-66.0F + v.fpRotXDeg() * rec))
                    .scale(0.0052F);
        } else {
            // 第三人称：主手持刀镡斜护胸前
            m.set(CURRENT_CHEST_SPACE)
                    .translate(side * (2.15F + v.tpDx() * rec), 9.25F + v.tpDy() * rec, -2.95F + v.tpDz() * rec)
                    .rotateY((float) Math.toRadians(side * (20.0F + v.tpRotYDeg() * rec)))
                    .rotateZ((float) Math.toRadians(side * (-30.0F + v.tpRotZDeg() * rec)))
                    .rotateX((float) Math.toRadians(-56.0F + v.tpRotXDeg() * rec))
                    .scale(0.0625F);
        }
        return m;
    }

    private static Matrix4f buildDeflectMatrix(Matrix4f m, boolean firstPerson,
                                               int variantIdx, float amp, float jitterDeg, boolean leftHanded) {
        float side = leftHanded ? -1.0F : 1.0F;
        ClashVariant v = CLASH_VARIANTS[Mth.clamp(variantIdx, 0, CLASH_VARIANTS.length - 1)];
        if (firstPerson) {
            m.identity()
                    .translate(side * (0.42F + v.fpDx() * amp), -0.22F + v.fpDy() * amp, -0.72F + v.fpDz() * amp)
                    .rotateY((float) Math.toRadians(side * (23.0F + v.fpRotYDeg() * amp + jitterDeg * 0.7F)))
                    .rotateZ((float) Math.toRadians(side * (-29.0F + v.fpRotZDeg() * amp + jitterDeg)))
                    .rotateX((float) Math.toRadians(-66.0F + v.fpRotXDeg() * amp - jitterDeg * 0.5F))
                    .scale(0.0052F);
        } else {
            m.set(CURRENT_CHEST_SPACE)
                    .translate(side * (2.15F + v.tpDx() * amp), 9.25F + v.tpDy() * amp, -2.95F + v.tpDz() * amp)
                    .rotateY((float) Math.toRadians(side * (20.0F + v.tpRotYDeg() * amp + jitterDeg * 0.7F)))
                    .rotateZ((float) Math.toRadians(side * (-30.0F + v.tpRotZDeg() * amp + jitterDeg)))
                    .rotateX((float) Math.toRadians(-56.0F + v.tpRotXDeg() * amp - jitterDeg * 0.5F))
                    .scale(0.0625F);
        }
        return m;
    }

    private static long resolveDeflectSwingMs(StanceTracker tracker) {
        if (tracker.deflectHoldAuto) {
            return DEFLECT_HOLD_AUTO_SWING_MS;
        }
        return tracker.deflectReturnToGuard ? DEFLECT_KEEP_SWING_MS : DEFLECT_SWING_MS;
    }

    private static long resolveDeflectHoldMs(StanceTracker tracker) {
        if (tracker.deflectHoldAuto) {
            return DEFLECT_HOLD_AUTO_HOLD_MS;
        }
        if (tracker.deflectReturnToGuard) {
            return DEFLECT_KEEP_HOLD_MS;
        }
        return tracker.deflectPerfect ? DEFLECT_HOLD_PERFECT_MS : DEFLECT_HOLD_PRECISE_MS;
    }

    private static long resolveDeflectReturnMs(StanceTracker tracker) {
        if (tracker.deflectHoldAuto) {
            return DEFLECT_HOLD_AUTO_RETURN_MS;
        }
        return tracker.deflectReturnToGuard ? DEFLECT_KEEP_RETURN_MS : DEFLECT_RETURN_MS;
    }

    private static long mixClashHash(int entityId, int clashCounter, long nowMs, int extraBits) {
        long h = (long) clashCounter * 0x9E3779B97F4A7C15L
                ^ (long) entityId * 0xBF58476D1CE4E5B9L
                ^ nowMs * 0x94D049BB133111EBL
                ^ (long) extraBits * 0xD6E8FEB86659FD93L;
        h ^= (h >>> 30);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 27);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        return h;
    }

    private static int selectNonRepeatingVariant(int prevVariant, int count, long hash) {
        if (count <= 1) {
            return 0;
        }
        int candidate = Math.floorMod((int) hash, count);
        if (prevVariant >= 0 && candidate == prevVariant) {
            candidate = (candidate + 1 + Math.floorMod((int) (hash >>> 8), count - 1)) % count;
        }
        return candidate;
    }

    private static float computeDeflectAmplitude(boolean perfect, boolean holdAuto, float impactPower, long hashBits) {
        float base = perfect ? 1.00F : 0.84F;
        if (holdAuto) {
            base *= 0.92F;
        }
        float powerScale = impactPower > 0.01F
                ? Mth.clamp(0.86F + (impactPower / 24.0F) * 0.28F, 0.84F, 1.16F)
                : 1.0F;
        float unit = Math.floorMod((int) hashBits, 1000) / 999.0F; // [0, 1]
        float variance = 0.84F + unit * 0.32F; // [0.84, 1.16]
        return Mth.clamp(base * powerScale * variance, 0.62F, 1.24F);
    }

    private static float computeRecoilAmplitude(float impactPower, long hashBits) {
        float powerScale = impactPower > 0.01F
                ? Mth.clamp(0.85F + (impactPower / 20.0F) * 0.30F, 0.82F, 1.18F)
                : 1.0F;
        float unit = Math.floorMod((int) hashBits, 1000) / 999.0F;
        float variance = 0.82F + unit * 0.36F; // [0.82, 1.18]
        return Mth.clamp(powerScale * variance, 0.68F, 1.32F);
    }

    private static float computeAngleJitterDeg(long hashBits, float maxAbsDeg) {
        float unit = Math.floorMod((int) hashBits, 1000) / 999.0F; // [0, 1]
        return (unit * 2.0F - 1.0F) * maxAbsDeg;
    }

    static int getLastDeflectVariantForTest(int entityId) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        return tracker != null ? tracker.deflectVariant : -1;
    }

    static float getLastDeflectAmpForTest(int entityId) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        return tracker != null ? tracker.deflectAmp : 0.0F;
    }

    static int getLastRecoilVariantForTest(int entityId) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        return tracker != null ? tracker.recoilVariant : -1;
    }

    static boolean isDeflectReturningToGuardForTest(int entityId) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        return tracker != null && tracker.deflectReturnToGuard;
    }

    static float getActiveWeightAtForTest(int entityId, long nowMs) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        if (tracker == null) {
            return 0.0F;
        }
        return samplePose(entityId, tracker, nowMs, false).activeWeight;
    }

    static float getDeflectFactorAtForTest(int entityId, long nowMs) {
        StanceTracker tracker = ENTITY_STANCES.get(entityId);
        if (tracker == null) {
            return 0.0F;
        }
        return samplePose(entityId, tracker, nowMs, false).deflectFactor;
    }

    private static PoseSample samplePose(int entityId, StanceTracker tracker, long nowMs) {
        return samplePose(entityId, tracker, nowMs, true);
    }

    private static PoseSample samplePose(int entityId, StanceTracker tracker, long nowMs, boolean allowPrune) {
        PoseSample out = SCRATCH_SAMPLE.get();
        // 1. 精准/完美格挡三段式弹刀周期（受击锁刀 -> 多样化方向弹开 -> 残心定势 -> 丝滑归鞘 或 平滑回正横刀架势）
        if (tracker.deflectActive) {
            Minecraft mc = Minecraft.getInstance();
            boolean localActor = mc != null && mc.player != null && mc.player.getId() == entityId;
            if (tracker.waitingForHitlagRelease && localActor && IaijutsuHitlagManager.isFreezeActive()) {
                // 顿帧冻结期间保持定格在架刀碰撞瞬间，解冻毫秒立刻爆发弹刀！
                tracker.deflectStartMs = nowMs;
                return out.set(
                        1.0F, 0.0F, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                        0.0F, 0, 1.0F, 0.0F,
                        0.0F, tracker.recoilVariant, tracker.recoilAmp
                );
            }
            tracker.waitingForHitlagRelease = false;

            long swingMs = resolveDeflectSwingMs(tracker);
            long holdMs = resolveDeflectHoldMs(tracker);
            long returnMs = resolveDeflectReturnMs(tracker);
            long elapsed = Math.max(0L, nowMs - tracker.deflectStartMs);
            long holdEnd = swingMs + holdMs;
            long totalMs = holdEnd + returnMs;

            float prevW = 0.0F;
            if (tracker.prevDeflectFrom > 0.005F && elapsed < DEFLECT_CHAIN_BLEND_MS) {
                float pt = (float) elapsed / DEFLECT_CHAIN_BLEND_MS;
                float pSmooth = pt * pt * (3.0F - 2.0F * pt);
                prevW = tracker.prevDeflectFrom * (1.0F - pSmooth);
            }

            if (elapsed < swingMs) {
                float p = (float) deflectBurstEase((double) elapsed / swingMs);
                return out.set(
                        1.0F, p, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                        prevW, tracker.prevDeflectVariant, tracker.prevDeflectAmp, tracker.prevDeflectJitterDeg,
                        0.0F, tracker.recoilVariant, tracker.recoilAmp
                );
            }
            if (elapsed < holdEnd) {
                float holdProg = (float) (elapsed - swingMs) / Math.max(1L, holdMs);
                // 残心定势期间保留微弱的卸力舒展余韵
                float settle = 1.0F - 0.05F * holdProg;
                return out.set(
                        1.0F, settle, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                        0.0F, 0, 1.0F, 0.0F,
                        0.0F, tracker.recoilVariant, tracker.recoilAmp
                );
            }
            if (elapsed < totalMs) {
                float retProg = (float) (elapsed - holdEnd) / Math.max(1L, returnMs);
                float smooth = retProg * retProg * (3.0F - 2.0F * retProg);
                if (tracker.deflectReturnToGuard) {
                    // 按住右键持续续挡：弹开后平滑回正至横刀架势，待命迎接下一击
                    float deflectW = 0.95F * (1.0F - smooth);
                    return out.set(
                            1.0F, deflectW, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                            0.0F, 0, 1.0F, 0.0F,
                            0.0F, tracker.recoilVariant, tracker.recoilAmp
                    );
                }
                float activeW = 1.0F - smooth;
                float deflectW = Mth.lerp(smooth, 0.95F, 0.40F);
                return out.set(
                        activeW, deflectW, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                        0.0F, 0, 1.0F, 0.0F,
                        0.0F, tracker.recoilVariant, tracker.recoilAmp
                );
            }

            tracker.deflectActive = false;
            tracker.deflectHoldAuto = false;
            tracker.prevDeflectFrom = 0.0F;
            if (tracker.deflectReturnToGuard) {
                tracker.deflectReturnToGuard = false;
                tracker.guarding = true;
                tracker.startWeight = 1.0F;
                tracker.transitionStartMs = nowMs - RAISE_DURATION_MS;
                return out.set(
                        1.0F, 0.0F, tracker.deflectVariant, tracker.deflectAmp, tracker.deflectJitterDeg,
                        0.0F, 0, 1.0F, 0.0F,
                        0.0F, tracker.recoilVariant, tracker.recoilAmp
                );
            }
            tracker.startWeight = 0.0F;
            if (allowPrune) {
                ENTITY_STANCES.remove(entityId, tracker);
            }
            return out.setInactive();
        }

        // 2. 常规举刀架势 / 主动收刀归鞘（含续防或松手打断弹刀时的平滑回正）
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
            return out.setInactive();
        }
        return out.set(
                weight, cancelDeflect, tracker.cancelDeflectVariant, tracker.cancelDeflectAmp, tracker.cancelDeflectJitterDeg,
                0.0F, 0, 1.0F, 0.0F,
                blockRecoil, tracker.recoilVariant, tracker.recoilAmp
        );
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
