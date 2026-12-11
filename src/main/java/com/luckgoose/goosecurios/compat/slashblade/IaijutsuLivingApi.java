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
 * 寸鞘·明镜见切对外活体控制接口（供 TLM Silent Blade 等同伴/女仆 AI 模组调用）。
 */
public final class IaijutsuLivingApi {

    public record StateSnapshot(
            boolean active,
            Phase phase,
            int stacks,
            int maxStacks,
            int autoPressureCap,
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
            int lastBlockedAttackerId,
            GuardGrade primedCounterGrade,
            boolean executingSaAuthorized,
            GuardGrade executingSaGrade,
            boolean penetrationBypassesShielding,
            boolean penetrationImmuneToReflection
    ) {
        public static final StateSnapshot INACTIVE = new StateSnapshot(
                false, Phase.IDLE, 0, 5, 3, 0, 6, 11, 0, 2, 0, 60, 0, 3, 0, -1,
                GuardGrade.NONE, false, GuardGrade.NONE, false, false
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

    public static boolean syncExternalWearer(@Nullable LivingEntity wearer, boolean enabled,
                                             boolean externalSaStepper, boolean requireCurio) {
        return IaijutsuEventHandler.syncExternalWearer(wearer, enabled, externalSaStepper, requireCurio);
    }

    public static void clearExternalWearer(@Nullable LivingEntity wearer) {
        IaijutsuEventHandler.clearExternalWearer(wearer);
    }

    public static boolean isExternalWearerActive(@Nullable LivingEntity wearer) {
        return IaijutsuEventHandler.isExternalWearerActive(wearer);
    }

    public static boolean isTargetStaggered(@Nullable LivingEntity target) {
        if (target == null || target.level() == null || target.level().isClientSide()) {
            return false;
        }
        return IaijutsuIroncladState.isTargetStaggered(target.getUUID(), target.level().getGameTime());
    }

    public static void registerProxyEntity(@Nullable LivingEntity proxy, @Nullable LivingEntity realWearer) {
        IaijutsuEventHandler.registerProxyEntity(proxy, realWearer);
    }

    public static boolean canBladeUseSlashArts(ItemStack stack) {
        return SlashBladeIaijutsuBridge.canBladeUseSlashArts(stack);
    }

    public static boolean startGuard(@Nullable LivingEntity wearer, long inputId) {
        return IaijutsuEventHandler.handleLivingGuardStart(wearer, inputId);
    }

    public static boolean releaseGuard(@Nullable LivingEntity wearer, long inputId) {
        return IaijutsuEventHandler.handleLivingGuardRelease(wearer, inputId);
    }

    public static boolean triggerCounter(
            @Nullable LivingEntity wearer,
            long inputId,
            @Nullable Entity preferredTarget,
            @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        return IaijutsuEventHandler.handleLivingCounterTrigger(wearer, inputId, preferredTarget, customSaLauncher);
    }

    public static int consumePendingExtraSaSteps(@Nullable LivingEntity wearer) {
        return IaijutsuEventHandler.consumePendingExternalSaSteps(wearer);
    }

    public static StateSnapshot getStateSnapshot(@Nullable LivingEntity wearer) {
        if (wearer == null) {
            return StateSnapshot.INACTIVE;
        }
        UUID uuid = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return StateSnapshot.INACTIVE;
        }
        return buildStateSnapshot(
                IaijutsuIroncladState.getOrCreate(uuid),
                Params.fromConfig(),
                IaijutsuPenetrationHandler.PenetrationPolicy.fromConfig()
        );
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
        return new StateSnapshot(
                true,
                data.phase(),
                curStacks,
                params.maxPressureStacks(),
                params.effectiveAutoPressureCap(),
                data.guardElapsedTicks(),
                params.computeEffectivePerfectWindowTicks(curStacks),
                params.computeEffectivePreciseWindowTicks(curStacks),
                data.normalBlockHitsThisStance(),
                params.normalGuardMaxHits(),
                data.counterWindowTicksRemaining(),
                params.counterLeftClickWindowTicks(),
                data.activeChainBonusCount(),
                params.maxChainBonusCount(),
                data.guardCooldownTicks(),
                data.lastBlockedAttackerId(),
                primed,
                data.isExecutingSaAuthorized(),
                data.executingSaGrade(),
                canBypassShielding,
                immuneToReflection
        );
    }
}
