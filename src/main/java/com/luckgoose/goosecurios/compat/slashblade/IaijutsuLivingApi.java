package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Params;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Phase;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.PlayerData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.BiFunction;

/**
 * 寸鞘·明镜见切对外公开活体控制接口（供第三方同伴/女仆 AI 模组以软依赖方式接入）：
 * <ul>
 *   <li>完整复用服务端真实状态机、实时配置（{@link Params#fromConfig()}）、三阶格挡/破防/易伤惩罚、
 *       反击 SA 倍率与分层穿透、投射物弹反、硬直与嘲讽租约，以及三阶火花/残影/横刀姿态广播。</li>
 *   <li>仅当外部模组显式通过 {@link #syncExternalWearer(LivingEntity, boolean, boolean)} 激活某非玩家活体
 *       且该活体 Curios 栏位确实佩戴 {@code goose_curios:iaijutsu_ironclad} 时生效，对世界其余生物零性能开销。</li>
 * </ul>
 */
public final class IaijutsuLivingApi {

    public record CounterTriggerResult(
            boolean triggered,
            GuardGrade grade,
            int consumedStacks,
            int chainBonusCount,
            double multiplier,
            boolean perfectSaFreeAndCrit,
            float saSpeedBonus,
            String triggeredComboId
    ) {
        public static final CounterTriggerResult NONE = new CounterTriggerResult(
                false, GuardGrade.NONE, 0, 0, 1.0D, false, 0.0F, ""
        );
    }

    public record StateSnapshot(
            boolean active,
            Phase phase,
            int stacks,
            int maxStacks,
            int guardElapsedTicks,
            int perfectWindowTicks,
            int preciseWindowTicks,
            int normalBlockHitsThisStance,
            int normalGuardMaxHits,
            int counterWindowTicksRemaining,
            int counterWindowMaxTicks,
            int activeChainBonusCount,
            int maxChainBonusCount,
            int guardCooldownTicks,
            int vulnerableTicksRemaining,
            int lastBlockedAttackerId,
            GuardGrade primedCounterGrade,
            boolean executingSaAuthorized,
            GuardGrade executingSaGrade,
            double executingSaMultiplier,
            float executingSaSpeedBonus,
            boolean penetrationBypassesShielding,
            boolean penetrationImmuneToReflection,
            double aggroRadius
    ) {
        public static final StateSnapshot INACTIVE = new StateSnapshot(
                false, Phase.IDLE, 0, 5, 0, 6, 11, 0, 2, 0, 60, 0, 3, 0, 0, -1,
                GuardGrade.NONE, false, GuardGrade.NONE, 1.0D, 0.0F, false, false, 16.0D
        );

        public int counterWindowPercent() {
            if (phase != Phase.COUNTER_READY || counterWindowTicksRemaining <= 0) {
                return 0;
            }
            int maxWin = Math.max(1, counterWindowMaxTicks);
            return Math.min(100, Math.max(0, (counterWindowTicksRemaining * 100) / maxWin));
        }
    }

    private IaijutsuLivingApi() {
    }

    /**
     * 检查指定活体的 Curios 饰品栏中是否真实佩戴了《寸鞘·明镜见切》。
     */
    public static boolean isWearingIaijutsuIronclad(@Nullable LivingEntity entity) {
        return IaijutsuEventHandler.countEquippedIaijutsu(entity) > 0;
    }

    /**
     * 同步激活或停用非玩家活体的《寸鞘·明镜见切》托管状态（默认要求 Curios 栏位佩戴真饰品）。
     *
     * @param wearer            目标非玩家活体（如女仆）
     * @param enabled           外部控制器是否允许该活体运转明镜见切流派
     * @param externalSaStepper 是否由外部控制器通过 {@link #consumePendingExtraSaSteps} 自行步进反击 SA 加速帧
     * @return 当前是否处于真实激活状态（需同时满足 {@code enabled} 且 Curios 栏佩戴《寸鞘·明镜见切》）
     */
    public static boolean syncExternalWearer(@Nullable LivingEntity wearer, boolean enabled, boolean externalSaStepper) {
        return IaijutsuEventHandler.syncExternalWearer(wearer, enabled, externalSaStepper, true);
    }

    /**
     * 同步激活或停用非玩家活体的《寸鞘·明镜见切》托管状态。
     *
     * @param wearer            目标非玩家活体（如女仆）
     * @param enabled           外部控制器是否允许该活体运转明镜见切流派
     * @param externalSaStepper 是否由外部控制器通过 {@link #consumePendingExtraSaSteps} 自行步进反击 SA 加速帧
     * @param requireCurio      是否要求目标活体 Curios 栏位实际佩戴 {@code goose_curios:iaijutsu_ironclad}；
     *                          传 {@code false} 时允许外部模组免 Curios 栏位直接托管激活（例如整合包未启用女仆 Curios 栏位，由女仆专属信物驱动）
     * @return 当前是否处于真实激活状态
     */
    public static boolean syncExternalWearer(@Nullable LivingEntity wearer, boolean enabled, boolean externalSaStepper,
                                             boolean requireCurio) {
        return IaijutsuEventHandler.syncExternalWearer(wearer, enabled, externalSaStepper, requireCurio);
    }

    /**
     * 立即清理指定非玩家活体的托管状态、移动修饰符、嘲讽租约与架刀姿态。
     */
    public static void clearExternalWearer(@Nullable LivingEntity wearer) {
        IaijutsuEventHandler.clearExternalWearer(wearer);
    }

    /**
     * 查询该非玩家活体当前是否已真实激活《寸鞘·明镜见切》。
     */
    public static boolean isExternalWearerActive(@Nullable LivingEntity wearer) {
        return IaijutsuEventHandler.isExternalWearerActive(wearer);
    }

    /**
     * 查询指定目标是否正处于《寸鞘·明镜见切》弹反后的短暂硬直锁控中。
     */
    public static boolean isTargetStaggered(@Nullable LivingEntity target) {
        if (target == null || target.level() == null || target.level().isClientSide()) {
            return false;
        }
        return IaijutsuIroncladState.isTargetStaggered(target.getUUID(), target.level().getGameTime());
    }

    /**
     * 登记外部同伴 AI 的代理假人（如 FakePlayer）与真实佩戴者活体的归属关系：
     * 使得通过代理触发的 {@code DoSlashEvent} 必暴、近战附属 SA 倍率、必暴击与分层穿透都能准确归属至真实佩戴者。
     * 清理真实佩戴者或停服时自动回收，零内存泄漏。
     */
    public static void registerProxyEntity(@Nullable LivingEntity proxy, @Nullable LivingEntity realWearer) {
        IaijutsuEventHandler.registerProxyEntity(proxy, realWearer);
    }

    /**
     * 检查主手拔刀剑是否满足真饰品释放反击 SA 的前置条件（非断刀、非封刀、已附魔）。
     */
    public static boolean canBladeUseSlashArts(ItemStack stack) {
        return SlashBladeCompat.canBladeUseSlashArts(stack);
    }

    /**
     * 模拟玩家按下右键起手架刀（{@code GUARD_DOWN}）：真实走入 0~X 完美 / X~Y 精准 / >Y 普通窗口并广播横刀姿态。
     */
    public static boolean startGuard(@Nullable LivingEntity wearer, long inputId) {
        return IaijutsuEventHandler.handleLivingGuardStart(wearer, inputId);
    }

    /**
     * 模拟玩家松开右键收刀（{@code GUARD_UP}）：触发空架冷却机制并广播收刀姿态。
     */
    public static boolean releaseGuard(@Nullable LivingEntity wearer, long inputId) {
        return IaijutsuEventHandler.handleLivingGuardRelease(wearer, inputId);
    }

    /**
     * 模拟玩家在 {@link Phase#COUNTER_READY} 窗口内按下左键释放反击 SA（{@code TRIGGER_COUNTER}）。
     *
     * @param wearer           佩戴者活体
     * @param inputId          单调递增输入序号
     * @param preferredTarget  外部 AI 选定的优先反击目标（可为 null，回退至最近格挡来源）
     * @param customSaLauncher 可选的自定义 SA 发射器（接收 {@code (wearer, perfectSa)} 并返回触发的 ComboState ID 字符串，
     *                         返回空串将自动回滚剑势与反击窗口；为 null 时使用拔刀剑原生发射逻辑）
     */
    public static CounterTriggerResult triggerCounter(
            @Nullable LivingEntity wearer,
            long inputId,
            @Nullable Entity preferredTarget,
            @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        return IaijutsuEventHandler.handleLivingCounterTrigger(wearer, inputId, preferredTarget, customSaLauncher);
    }

    /**
     * 取出并清零本 tick 累积的反击 SA 虚拟步进加速帧数（供 {@code externalSaStepper = true} 的外部驱动器调用）。
     */
    public static int consumePendingExtraSaSteps(@Nullable LivingEntity wearer) {
        return IaijutsuEventHandler.consumePendingExternalSaSteps(wearer);
    }

    /**
     * 读取服务端实时配置下的纳刀自然剑势上限（超出部分为额外剑势，仅通过完美/精准格挡叠加）。
     */
    public static int getEffectiveAutoPressureCap() {
        return Params.fromConfig().effectiveAutoPressureCap();
    }

    /**
     * 读取指定佩戴者的实时《寸鞘·明镜见切》状态与服务端实时配置快照。
     * 其中 {@code perfectWindowTicks} / {@code preciseWindowTicks} 为计入当前剑势分段延窗后的实际生效窗口。
     */
    public static StateSnapshot getStateSnapshot(@Nullable LivingEntity wearer) {
        if (wearer == null) {
            return StateSnapshot.INACTIVE;
        }
        UUID uuid = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return StateSnapshot.INACTIVE;
        }
        Params params = Params.fromConfig();
        PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        IaijutsuPenetrationHandler.PenetrationPolicy policy = IaijutsuPenetrationHandler.PenetrationPolicy.fromConfig();
        return buildStateSnapshot(data, params, policy);
    }

    static StateSnapshot buildStateSnapshot(PlayerData data, Params params,
                                            IaijutsuPenetrationHandler.PenetrationPolicy policy) {
        GuardGrade primed = data.primedCounterGrade();
        boolean canBypassShielding = primed != GuardGrade.NONE
                && policy.isFullTier(primed)
                && policy.bypassChampionAffixes()
                && policy.bypassInvulnerability();
        boolean immuneToReflection = primed != GuardGrade.NONE
                && policy.isActiveFor(primed)
                && policy.immuneToCounterReflection();

        int curStacks = data.stacks(params.maxPressureStacks());
        int effectivePerfectWindow = params.computeEffectivePerfectWindowTicks(curStacks);
        int effectivePreciseWindow = params.computeEffectivePreciseWindowTicks(curStacks);

        return new StateSnapshot(
                true,
                data.phase(),
                curStacks,
                params.maxPressureStacks(),
                data.guardElapsedTicks(),
                effectivePerfectWindow,
                effectivePreciseWindow,
                data.normalBlockHitsThisStance(),
                params.normalGuardMaxHits(),
                data.counterWindowTicksRemaining(),
                params.counterLeftClickWindowTicks(),
                data.activeChainBonusCount(),
                params.maxChainBonusCount(),
                data.guardCooldownTicks(),
                data.vulnerableTicksRemaining(),
                data.lastBlockedAttackerId(),
                primed,
                data.isExecutingSaAuthorized(),
                data.executingSaGrade(),
                data.executingSaMultiplier(),
                (float) data.executingSaSpeedBonus(),
                canBypassShielding,
                immuneToReflection,
                params.aggroRadius()
        );
    }
}
