package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * 寸鞘·明镜见切核心状态机（三阶格挡：完美格挡 / 精准格挡 / 普通格挡 + 独立乘区续防叠势 + 久架破防失衡）。
 */
public final class IaijutsuIroncladState {

    public enum Phase {
        /** 纳刀静候：积蓄剑势、按层提高移速、自动攀升评分 */
        IDLE,
        /** 按住右键招架：0~X 完美格挡 -> X~Y 精准格挡 -> Y 后持续普通格挡 */
        GUARDING,
        /** 达成完美或精准格挡后的 3.0 秒左键反击有效期（准星下方蓝色时间条） */
        COUNTER_READY,
        /** 普通格挡累计承受 N 次攻击破防后的 2.0 秒失衡状态（禁格挡 + 高额易伤） */
        VULNERABLE;
        public static final Phase[] VALUES = values();
    }

    public enum GuardGrade {
        NONE,
        /** 普通格挡（Y 秒后）：默认减免 60% 伤害，累计 N 次破防失衡 */
        NORMAL_GUARD,
        /** 精准格挡（X ~ Y 秒）：默认减免 80% 伤害，+1 剑势与评分，左键释放普通 SA */
        PRECISE_GUARD,
        /** 完美格挡（前 X 秒）：免除伤害并弹反投射物，+1 剑势与评分，左键释放免消耗必暴完美 SA */
        PERFECT_GUARD;
        public static final GuardGrade[] VALUES = values();
    }

    public enum AutoGuardMode {
        NONE,
        /** 测试指令 /goose i am luckgoose：佩戴寸鞘·明镜见切且手持拔刀剑时自动完美格挡 */
        PERFECT,
        /** 测试指令 /goose i am huanghuang：佩戴寸鞘·明镜见切且手持拔刀剑时自动精准格挡 */
        PRECISE
    }

    public record Params(
            double pressurePerSecond,
            int guardPressureGain,
            int maxPressureStacks,
            double sheathedSpeedPerStack,
            int rankPointsPerSecond,
            int perfectGuardRankHoldTicks,
            int preciseGuardRankHoldTicks,
            double aggroRadius,
            int aggroIntervalTicks,
            double guardMoveSpeedMultiplier,
            double guardFacingAngleDegrees,
            int perfectWindowTicks,
            int preciseWindowTicks,
            int followUpSafetyTicks,
            int emptyReleaseCooldownTicks,
            int perfectParryStunTicks,
            int preciseParryStunTicks,
            int sameSourceParryMinIntervalTicks,
            int continuousStreamSuppressTicks,
            double preciseDamageReduction,
            double normalDamageReduction,
            int normalGuardMaxHits,
            int counterLeftClickWindowTicks,
            double perfectDamageBonusPerStack,
            double preciseDamageBonusPerStack,
            double perfectCounterSaSpeedBonus,
            double preciseCounterSaSpeedBonus,
            double chainDamageBonusPerSuccess,
            int maxChainBonusCount,
            int counterSaBuffTicks,
            int staggerDurationTicks,
            double staggerExtraDamage,
            double unguardedExtraDamage,
            int autoPressureMaxStacks,
            int naturalPreciseWindowStepStacks,
            int naturalPreciseWindowBonusTicks,
            int extraPerfectWindowStepStacks,
            int extraPerfectWindowBonusTicks,
            double unguardedPressureDamageReductionPerStack
    ) {
        public Params(
                double pressurePerSecond,
                int guardPressureGain,
                int maxPressureStacks,
                double sheathedSpeedPerStack,
                int rankPointsPerSecond,
                int perfectGuardRankHoldTicks,
                int preciseGuardRankHoldTicks,
                double aggroRadius,
                int aggroIntervalTicks,
                double guardMoveSpeedMultiplier,
                double guardFacingAngleDegrees,
                int perfectWindowTicks,
                int preciseWindowTicks,
                int followUpSafetyTicks,
                int emptyReleaseCooldownTicks,
                int perfectParryStunTicks,
                int preciseParryStunTicks,
                int sameSourceParryMinIntervalTicks,
                int continuousStreamSuppressTicks,
                double preciseDamageReduction,
                double normalDamageReduction,
                int normalGuardMaxHits,
                int counterLeftClickWindowTicks,
                double perfectDamageBonusPerStack,
                double preciseDamageBonusPerStack,
                double perfectCounterSaSpeedBonus,
                double preciseCounterSaSpeedBonus,
                double chainDamageBonusPerSuccess,
                int maxChainBonusCount,
                int counterSaBuffTicks,
                int staggerDurationTicks,
                double staggerExtraDamage,
                double unguardedExtraDamage
        ) {
            this(pressurePerSecond, guardPressureGain, maxPressureStacks, sheathedSpeedPerStack,
                    rankPointsPerSecond, perfectGuardRankHoldTicks, preciseGuardRankHoldTicks,
                    aggroRadius, aggroIntervalTicks, guardMoveSpeedMultiplier, guardFacingAngleDegrees,
                    perfectWindowTicks, preciseWindowTicks, followUpSafetyTicks, emptyReleaseCooldownTicks,
                    perfectParryStunTicks, preciseParryStunTicks, sameSourceParryMinIntervalTicks,
                    continuousStreamSuppressTicks, preciseDamageReduction, normalDamageReduction,
                    normalGuardMaxHits, counterLeftClickWindowTicks, perfectDamageBonusPerStack,
                    preciseDamageBonusPerStack, perfectCounterSaSpeedBonus, preciseCounterSaSpeedBonus,
                    chainDamageBonusPerSuccess, maxChainBonusCount, counterSaBuffTicks,
                    staggerDurationTicks, staggerExtraDamage, unguardedExtraDamage,
                    3, 1, 2, 1, 2, 0.10D);
        }

        public int effectiveAutoPressureCap() {
            return Math.max(0, Math.min(maxPressureStacks, autoPressureMaxStacks));
        }

        public int effectiveExtraPressureCap() {
            return Math.max(0, maxPressureStacks - effectiveAutoPressureCap());
        }

        /**
         * 计算当前剑势层数下的实际【完美格挡】窗口时长（tick）：仅额外剑势（超出自然上限段）可延长完美窗。
         */
        public int computeEffectivePerfectWindowTicks(int currentStacks) {
            int basePerfect = Math.max(1, perfectWindowTicks);
            int clamped = Math.max(0, Math.min(maxPressureStacks, currentStacks));
            int extraStacks = Math.max(0, clamped - effectiveAutoPressureCap());
            int step = Math.max(1, extraPerfectWindowStepStacks);
            int bonus = extraPerfectWindowBonusTicks > 0 ? (extraStacks / step) * extraPerfectWindowBonusTicks : 0;
            return basePerfect + bonus;
        }

        /**
         * 计算当前剑势层数下的实际【精准格挡】结束时间（tick）：自然剑势延长精准窗时长，额外剑势延长完美窗时精准窗整体顺延。
         */
        public int computeEffectivePreciseWindowTicks(int currentStacks) {
            int basePerfect = Math.max(1, perfectWindowTicks);
            int basePreciseEnd = Math.max(basePerfect + 1, preciseWindowTicks);
            int basePreciseSpan = basePreciseEnd - basePerfect;

            int clamped = Math.max(0, Math.min(maxPressureStacks, currentStacks));
            int naturalStacks = Math.min(clamped, effectiveAutoPressureCap());
            int step = Math.max(1, naturalPreciseWindowStepStacks);
            int preciseBonus = naturalPreciseWindowBonusTicks > 0 ? (naturalStacks / step) * naturalPreciseWindowBonusTicks : 0;

            return computeEffectivePerfectWindowTicks(clamped) + basePreciseSpan + preciseBonus;
        }

        public static Params fromConfig() {
            Params cached = cachedServerParams;
            if (cached != null) {
                return cached;
            }
            try {
                int perfTicks = IaijutsuIroncladConfig.PERFECT_WINDOW_TICKS.get();
                int precTicks = Math.max(perfTicks + 1, IaijutsuIroncladConfig.PRECISE_WINDOW_TICKS.get());
                Params loaded = new Params(
                        IaijutsuIroncladConfig.PRESSURE_PER_SECOND.get(),
                        IaijutsuIroncladConfig.GUARD_PRESSURE_GAIN.get(),
                        IaijutsuIroncladConfig.MAX_PRESSURE_STACKS.get(),
                        IaijutsuIroncladConfig.SHEATHED_SPEED_PER_STACK.get(),
                        IaijutsuIroncladConfig.RANK_POINTS_PER_SECOND.get(),
                        IaijutsuIroncladConfig.PERFECT_GUARD_RANK_HOLD_TICKS.get(),
                        IaijutsuIroncladConfig.PRECISE_GUARD_RANK_HOLD_TICKS.get(),
                        IaijutsuIroncladConfig.AGGRO_RADIUS.get(),
                        IaijutsuIroncladConfig.AGGRO_INTERVAL_TICKS.get(),
                        IaijutsuIroncladConfig.GUARD_MOVE_SPEED_MULTIPLIER.get(),
                        IaijutsuIroncladConfig.GUARD_FACING_ANGLE_DEGREES.get(),
                        perfTicks,
                        precTicks,
                        IaijutsuIroncladConfig.FOLLOW_UP_SAFETY_TICKS.get(),
                        IaijutsuIroncladConfig.EMPTY_RELEASE_COOLDOWN_TICKS.get(),
                        IaijutsuIroncladConfig.PERFECT_PARRY_STUN_TICKS.get(),
                        IaijutsuIroncladConfig.PRECISE_PARRY_STUN_TICKS.get(),
                        IaijutsuIroncladConfig.SAME_SOURCE_PARRY_MIN_INTERVAL_TICKS.get(),
                        IaijutsuIroncladConfig.CONTINUOUS_STREAM_SUPPRESS_TICKS.get(),
                        IaijutsuIroncladConfig.PRECISE_DAMAGE_REDUCTION.get(),
                        IaijutsuIroncladConfig.NORMAL_DAMAGE_REDUCTION.get(),
                        IaijutsuIroncladConfig.NORMAL_GUARD_MAX_HITS.get(),
                        IaijutsuIroncladConfig.COUNTER_LEFT_CLICK_WINDOW_TICKS.get(),
                        IaijutsuIroncladConfig.PERFECT_DAMAGE_BONUS_PER_STACK.get(),
                        IaijutsuIroncladConfig.PRECISE_DAMAGE_BONUS_PER_STACK.get(),
                        IaijutsuIroncladConfig.PERFECT_COUNTER_SA_SPEED_BONUS.get(),
                        IaijutsuIroncladConfig.PRECISE_COUNTER_SA_SPEED_BONUS.get(),
                        IaijutsuIroncladConfig.CHAIN_DAMAGE_BONUS_PER_SUCCESS.get(),
                        IaijutsuIroncladConfig.MAX_CHAIN_BONUS_COUNT.get(),
                        IaijutsuIroncladConfig.COUNTER_SA_BUFF_TICKS.get(),
                        IaijutsuIroncladConfig.STAGGER_DURATION_TICKS.get(),
                        IaijutsuIroncladConfig.STAGGER_EXTRA_DAMAGE.get(),
                        IaijutsuIroncladConfig.UNGUARDED_EXTRA_DAMAGE.get(),
                        IaijutsuIroncladConfig.AUTO_PRESSURE_MAX_STACKS.get(),
                        IaijutsuIroncladConfig.NATURAL_PRECISE_WINDOW_STEP_STACKS.get(),
                        IaijutsuIroncladConfig.NATURAL_PRECISE_WINDOW_BONUS_TICKS.get(),
                        IaijutsuIroncladConfig.EXTRA_PERFECT_WINDOW_STEP_STACKS.get(),
                        IaijutsuIroncladConfig.EXTRA_PERFECT_WINDOW_BONUS_TICKS.get(),
                        IaijutsuIroncladConfig.UNGUARDED_PRESSURE_DAMAGE_REDUCTION_PER_STACK.get()
                );
                cachedServerParams = loaded;
                return loaded;
            } catch (IllegalStateException ignored) {
                return defaults();
            }
        }

        public static Params defaults() {
            return new Params(
                    1.0D, 1, 5, 0.0D,
                    150, 60, 60,
                    16.0D, 10,
                    0.55D, 180.0D, 6, 11, 5, 10, 12, 6, 8, 20,
                    0.80D, 0.60D, 2,
                    60, 2.00D, 1.00D, 0.60D, 0.40D, 1.50D, 10, 50,
                    40, 2.00D, 0.50D,
                    3, 1, 2, 1, 2, 0.10D
            );
        }
    }

    public record TickOutcome(int newlyGainedStacks, int rankPointsToGrant, int extraSaSteps) {
    }

    public record GuardOutcome(
            GuardGrade grade,
            boolean followUpAutoParry,
            int newlyGainedStacks,
            int rankHoldTicksGranted,
            int chainBonusCount,
            double previewCounterMultiplier,
            double incomingDamageMultiplier,
            boolean brokeIntoStagger,
            boolean holdAutoGuard,
            int clearedPressureStacks
    ) {
        public GuardOutcome(GuardGrade grade,
                            boolean followUpAutoParry,
                            int newlyGainedStacks,
                            int rankHoldTicksGranted,
                            int chainBonusCount,
                            double previewCounterMultiplier,
                            double incomingDamageMultiplier,
                            boolean brokeIntoStagger) {
            this(grade, followUpAutoParry, newlyGainedStacks, rankHoldTicksGranted,
                    chainBonusCount, previewCounterMultiplier, incomingDamageMultiplier, brokeIntoStagger, false, 0);
        }

        public GuardOutcome(GuardGrade grade,
                            boolean followUpAutoParry,
                            int newlyGainedStacks,
                            int rankHoldTicksGranted,
                            int chainBonusCount,
                            double previewCounterMultiplier,
                            double incomingDamageMultiplier,
                            boolean brokeIntoStagger,
                            boolean holdAutoGuard) {
            this(grade, followUpAutoParry, newlyGainedStacks, rankHoldTicksGranted,
                    chainBonusCount, previewCounterMultiplier, incomingDamageMultiplier, brokeIntoStagger, holdAutoGuard, 0);
        }
    }

    public record LeftClickCounterOutcome(
            boolean triggered,
            GuardGrade grade,
            int consumedStacks,
            int chainBonusCount,
            double multiplier,
            boolean perfectSaFreeAndCrit,
            double saSpeedBonus
    ) {
        public static final LeftClickCounterOutcome NONE =
                new LeftClickCounterOutcome(false, GuardGrade.NONE, 0, 0, 1.0D, false, 0.0D);
    }

    public record CounterStrikeMod(double multiplier, boolean critical) {
        public static final CounterStrikeMod NONE = new CounterStrikeMod(1.0D, false);
    }

    public static final class PlayerData {
        Phase phase = Phase.IDLE;
        double pressure;
        double rankPointRemainder;
        int guardElapsedTicks;
        int normalBlockHitsThisStance;
        int vulnerableTicksRemaining;
        int counterWindowTicksRemaining;
        int activeSaBuffTicksRemaining;
        boolean countedInActiveExecutingSa;
        int followUpSafetyTicksRemaining;
        int guardCooldownTicks;
        int hurtSoundMuteTicks;
        int rankHoldTicksRemaining;

        boolean guardInputHeld;
        boolean wasHoldingBlade;
        boolean rankFrozen;
        long activeInputId;
        int lastBlockedAttackerId = -1;

        GuardGrade primedCounterGrade = GuardGrade.NONE;
        int activeChainBonusCount;
        int pendingChainBonusCount;

        GuardGrade executingSaGrade = GuardGrade.NONE;
        double executingSaMultiplier = 1.0D;
        boolean executingSaCritical;
        double executingSaSpeedBonus;
        double executingSaSpeedAccumulator;
        int executingSaMaxTicksRemaining;

        float lastIframeDamage;
        long lastFollowUpFxTick = Long.MIN_VALUE;
        @Nullable
        Object lastParrySourceKey;
        long lastParrySuccessTick = Long.MIN_VALUE;
        final Map<Object, SourceHitHistory> sourceHitHistories = new HashMap<>();

        // 成就追踪：本次架刀是否由反击有效期内续防发起、当前连续续防成功次数（含首次）、无伤连续完美格挡次数
        boolean advChainFromCounterWindow;
        int advChainGuardCount;
        int advPerfectNoDamageStreak;
        int equippedSettingsMask = IaijutsuSettings.DEFAULT_MASK;

        public Phase phase() { return phase; }
        public double pressure() { return pressure; }
        public int stacks(int maxStacks) { return Math.min(maxStacks, (int) Math.floor(pressure + 1.0E-6D)); }
        public int guardElapsedTicks() { return guardElapsedTicks; }
        public int normalBlockHitsThisStance() { return normalBlockHitsThisStance; }
        public int vulnerableTicksRemaining() { return vulnerableTicksRemaining; }
        public int counterWindowTicksRemaining() { return counterWindowTicksRemaining; }
        public int activeSaBuffTicksRemaining() { return activeSaBuffTicksRemaining; }
        public int followUpSafetyTicksRemaining() { return followUpSafetyTicksRemaining; }
        public int guardCooldownTicks() { return guardCooldownTicks; }
        public int hurtSoundMuteTicks() { return hurtSoundMuteTicks; }
        public int rankHoldTicksRemaining() { return rankHoldTicksRemaining; }
        public void setRankHoldTicksRemaining(int ticks) { this.rankHoldTicksRemaining = Math.max(0, ticks); }
        public boolean guardInputHeld() { return guardInputHeld; }
        /** 完美/精准格挡后未松开右键，且反击有效期尚未结束时处于持续自动续挡状态。 */
        public boolean isHoldAutoGuardActive() {
            return phase == Phase.COUNTER_READY
                    && guardInputHeld
                    && counterWindowTicksRemaining > 0
                    && (primedCounterGrade == GuardGrade.PERFECT_GUARD
                    || primedCounterGrade == GuardGrade.PRECISE_GUARD);
        }
        /** 是否处于持刀架势（正常举刀架势 或 完美/精准后的按住右键持续续挡架势）。 */
        public boolean isInGuardStance() {
            return phase == Phase.GUARDING || isHoldAutoGuardActive();
        }
        public boolean isRankFrozen() { return rankFrozen; }
        public void setRankFrozen(boolean rankFrozen) { this.rankFrozen = rankFrozen; }
        public long activeInputId() { return activeInputId; }
        public void setActiveInputId(long inputId) { this.activeInputId = inputId; }
        public int lastBlockedAttackerId() { return lastBlockedAttackerId; }
        public void setLastBlockedAttackerId(int id) { this.lastBlockedAttackerId = id; }
        public GuardGrade primedCounterGrade() { return primedCounterGrade; }
        public int activeChainBonusCount() { return activeChainBonusCount; }
        public int pendingChainBonusCount() { return pendingChainBonusCount; }
        public GuardGrade executingSaGrade() { return executingSaGrade; }
        public double executingSaMultiplier() { return executingSaMultiplier; }
        public double executingSaSpeedBonus() { return executingSaSpeedBonus; }
        public boolean isExecutingSaAuthorized() { return activeSaBuffTicksRemaining > 0; }
        public float lastIframeDamage() { return lastIframeDamage; }
        public void setLastIframeDamage(float dmg) { this.lastIframeDamage = Math.max(0.0F, dmg); }
        public int advChainGuardCount() { return advChainGuardCount; }
        public int advPerfectNoDamageStreak() { return advPerfectNoDamageStreak; }
        public int incrementAdvPerfectNoDamageStreak() { return ++advPerfectNoDamageStreak; }
        public void resetAdvPerfectNoDamageStreak() { this.advPerfectNoDamageStreak = 0; }
        public int equippedSettingsMask() { return equippedSettingsMask; }
        public void setEquippedSettingsMask(int mask) { this.equippedSettingsMask = mask & IaijutsuSettings.VALID_MASK; }

        public boolean shouldEmitFollowUpFx(long gameTime) {
            if (lastFollowUpFxTick != Long.MIN_VALUE && gameTime >= lastFollowUpFxTick && (gameTime - lastFollowUpFxTick) < 4L) {
                return false;
            }
            lastFollowUpFxTick = gameTime;
            return true;
        }

        public boolean shouldEmitHoldAutoFx(long gameTime) {
            if (lastFollowUpFxTick != Long.MIN_VALUE && gameTime >= lastFollowUpFxTick && (gameTime - lastFollowUpFxTick) < 2L) {
                return false;
            }
            lastFollowUpFxTick = gameTime;
            return true;
        }
    }

    static final class SourceHitHistory {
        private static final int CAP = 6;
        private final long[] ticks = new long[CAP];
        private int count;
        private int cursor;
        long suppressedUntilTick = Long.MIN_VALUE;
        long lastSeenTick = Long.MIN_VALUE;

        boolean recordAndCheckContinuous(long gameTime, int windowTicks, int threshold, int suppressTicks) {
            boolean alreadySuppressed = suppressedUntilTick != Long.MIN_VALUE && gameTime < suppressedUntilTick;
            // 同 tick 内的多段附带伤害（如物理+魔法）只记为 1 次独立判定，避免误判常规单次攻击
            if (lastSeenTick == gameTime) {
                if (alreadySuppressed) {
                    suppressedUntilTick = Math.max(suppressedUntilTick, gameTime + Math.max(1, suppressTicks));
                }
                return alreadySuppressed;
            }
            lastSeenTick = gameTime;
            ticks[cursor] = gameTime;
            cursor = (cursor + 1) % CAP;
            if (count < CAP) {
                count++;
            }
            int recentDistinctTicks = 0;
            for (int i = 0; i < count; i++) {
                long dt = gameTime - ticks[i];
                if (dt >= 0L && dt <= windowTicks) {
                    recentDistinctTicks++;
                }
            }
            if (alreadySuppressed || recentDistinctTicks >= threshold) {
                suppressedUntilTick = Math.max(suppressedUntilTick, gameTime + Math.max(1, suppressTicks));
                return true;
            }
            return false;
        }

        boolean previewContinuous(long gameTime, int windowTicks, int threshold) {
            boolean alreadySuppressed = suppressedUntilTick != Long.MIN_VALUE && gameTime < suppressedUntilTick;
            if (alreadySuppressed) {
                return true;
            }
            if (lastSeenTick == gameTime) {
                return false;
            }
            int recentDistinctTicks = 1; // 包含本次尚未登记的新 tick
            for (int i = 0; i < count; i++) {
                long dt = gameTime - ticks[i];
                if (dt >= 0L && dt <= windowTicks) {
                    recentDistinctTicks++;
                }
            }
            return recentDistinctTicks >= threshold;
        }
    }

    private static final int CONTINUOUS_HIT_WINDOW_TICKS = 12;
    private static final int CONTINUOUS_HIT_THRESHOLD = 3;
    private static final int MAX_TRACKED_SOURCES = 16;
    private static final int MAX_EXECUTING_SA_COMBO_CAP_TICKS = 160;

    public record CounterSnapshot(
            Phase phase,
            double pressure,
            GuardGrade primedCounterGrade,
            int counterWindowTicksRemaining,
            int activeChainBonusCount,
            int pendingChainBonusCount,
            long activeInputId,
            boolean guardInputHeld
    ) {
    }

    public record StaggeredTarget(@Nullable ResourceKey<Level> dimension, long startTick, long endTick) {
    }

    private static final Map<UUID, Integer> EQUIPPED_COUNTS = new ConcurrentHashMap<>();
    private static final Set<UUID> EQUIPMENT_REFRESHES = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, PlayerData> STATES = new ConcurrentHashMap<>();
    private static final Map<UUID, StaggeredTarget> STAGGERED_TARGETS = new ConcurrentHashMap<>();
    private static final Map<UUID, AutoGuardMode> AUTO_GUARD_MODES = new ConcurrentHashMap<>();
    private static volatile boolean anyEquipped;
    @Nullable
    private static volatile Params cachedServerParams;
    @Nullable
    private static volatile Params clientParams;

    private IaijutsuIroncladState() {
    }

    public static void invalidateConfigCache() {
        cachedServerParams = null;
    }

    public static void setClientParams(@Nullable Params params) {
        clientParams = params;
    }

    public static Params getClientParams() {
        Params synced = clientParams;
        return synced != null ? synced : Params.fromConfig();
    }

    public static void clearClientParams() {
        clientParams = null;
    }

    public static void requestEquipmentRefresh(UUID uuid) {
        EQUIPMENT_REFRESHES.add(uuid);
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        return !EQUIPMENT_REFRESHES.isEmpty() && EQUIPMENT_REFRESHES.remove(uuid);
    }

    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_EXECUTING_SA_COUNT =
            new java.util.concurrent.atomic.AtomicInteger();

    public static boolean hasAnyEquipped() {
        return anyEquipped;
    }

    /** 服务端当前是否有至少一名佩戴者处于反击 SA 授权窗口（{@code activeSaBuffTicksRemaining > 0}）。 */
    public static boolean hasAnyActiveExecutingSa() {
        return ACTIVE_EXECUTING_SA_COUNT.get() > 0;
    }

    private static void setActiveSaBuffTicks(PlayerData data, int ticks) {
        int clamped = Math.max(0, ticks);
        data.activeSaBuffTicksRemaining = clamped;
        if (clamped > 0) {
            if (!data.countedInActiveExecutingSa) {
                data.countedInActiveExecutingSa = true;
                ACTIVE_EXECUTING_SA_COUNT.incrementAndGet();
            }
        } else if (data.countedInActiveExecutingSa) {
            data.countedInActiveExecutingSa = false;
            ACTIVE_EXECUTING_SA_COUNT.updateAndGet(v -> v > 0 ? v - 1 : 0);
        }
    }

    private static void releaseActiveExecutingSaCount(@Nullable PlayerData data) {
        if (data != null && data.countedInActiveExecutingSa) {
            data.countedInActiveExecutingSa = false;
            ACTIVE_EXECUTING_SA_COUNT.updateAndGet(v -> v > 0 ? v - 1 : 0);
        }
    }

    public static boolean hasAnyStates() {
        return !STATES.isEmpty();
    }

    public static void setEquippedCount(UUID uuid, int count) {
        if (count <= 0) {
            EQUIPPED_COUNTS.remove(uuid);
            anyEquipped = !EQUIPPED_COUNTS.isEmpty();
            PlayerData existing = STATES.get(uuid);
            // 若玩家正处于破防失衡（VULNERABLE）惩罚期，摘下饰品绝不抹除失衡计时，防止切饰品逃避 +200% 易伤惩罚
            if (existing != null && existing.phase == Phase.VULNERABLE && existing.vulnerableTicksRemaining > 0) {
                existing.guardInputHeld = false;
                existing.guardElapsedTicks = 0;
                existing.normalBlockHitsThisStance = 0;
                existing.pressure = 0.0D;
                existing.rankFrozen = false;
                existing.rankHoldTicksRemaining = 0;
                existing.followUpSafetyTicksRemaining = 0;
                setActiveSaBuffTicks(existing, 0);
                clearPrimedCounterAndChain(existing);
                clearExecutingSaModifiers(existing);
            } else {
                releaseActiveExecutingSaCount(STATES.remove(uuid));
            }
        } else {
            EQUIPPED_COUNTS.put(uuid, count);
            anyEquipped = true;
        }
    }

    /** 玩家摘下饰品后仍残留破防失衡计时时，每 tick 递减直至到期自动清除。 */
    public static void tickUnequippedVulnerable(UUID uuid) {
        if (STATES.isEmpty()) {
            return;
        }
        PlayerData data = STATES.get(uuid);
        if (data == null) {
            return;
        }
        if (data.phase == Phase.VULNERABLE && data.vulnerableTicksRemaining > 0) {
            data.vulnerableTicksRemaining--;
            if (data.vulnerableTicksRemaining <= 0) {
                STATES.remove(uuid, data);
            }
        } else {
            STATES.remove(uuid, data);
        }
    }

    /** 查询指定玩家当前是否处于未佩戴但仍在生效的破防失衡期。 */
    public static boolean isUnequippedVulnerable(UUID uuid) {
        if (STATES.isEmpty() || isEquipped(uuid)) {
            return false;
        }
        PlayerData data = STATES.get(uuid);
        return data != null && data.phase == Phase.VULNERABLE && data.vulnerableTicksRemaining > 0;
    }

    public static boolean isEquipped(UUID uuid) {
        if (!anyEquipped || uuid == null) {
            return false;
        }
        return EQUIPPED_COUNTS.getOrDefault(uuid, 0) > 0;
    }

    @Nullable
    public static PlayerData getIfPresent(UUID uuid) {
        return (uuid == null || STATES.isEmpty()) ? null : STATES.get(uuid);
    }

    public static PlayerData getOrCreate(UUID uuid) {
        PlayerData existing = STATES.get(uuid);
        if (existing != null) {
            return existing;
        }
        return STATES.computeIfAbsent(uuid, k -> new PlayerData());
    }

    public static AutoGuardMode getAutoGuardMode(@Nullable UUID uuid) {
        if (uuid == null || AUTO_GUARD_MODES.isEmpty()) {
            return AutoGuardMode.NONE;
        }
        return AUTO_GUARD_MODES.getOrDefault(uuid, AutoGuardMode.NONE);
    }

    public static void setAutoGuardMode(@Nullable UUID uuid, @Nullable AutoGuardMode mode) {
        if (uuid == null) {
            return;
        }
        if (mode == null || mode == AutoGuardMode.NONE) {
            AUTO_GUARD_MODES.remove(uuid);
        } else {
            AUTO_GUARD_MODES.put(uuid, mode);
        }
    }

    public static void clearAutoGuardMode(@Nullable UUID uuid) {
        if (uuid != null) {
            AUTO_GUARD_MODES.remove(uuid);
        }
    }

    public static void clearPlayer(UUID uuid) {
        EQUIPPED_COUNTS.remove(uuid);
        anyEquipped = !EQUIPPED_COUNTS.isEmpty();
        EQUIPMENT_REFRESHES.remove(uuid);
        releaseActiveExecutingSaCount(STATES.remove(uuid));
        AUTO_GUARD_MODES.remove(uuid);
    }

    public static void clearAll() {
        EQUIPPED_COUNTS.clear();
        anyEquipped = false;
        ACTIVE_EXECUTING_SA_COUNT.set(0);
        EQUIPMENT_REFRESHES.clear();
        STATES.clear();
        STAGGERED_TARGETS.clear();
        AUTO_GUARD_MODES.clear();
    }

    public static void applyTargetStagger(UUID targetUuid, long currentTick, int durationTicks) {
        applyTargetStagger(targetUuid, null, currentTick, durationTicks);
    }

    public static void applyTargetStagger(UUID targetUuid, @Nullable ResourceKey<Level> dimension,
                                          long currentTick, int durationTicks) {
        if (targetUuid == null || durationTicks <= 0) {
            return;
        }
        long newEnd = currentTick + durationTicks;
        STAGGERED_TARGETS.compute(targetUuid, (id, existing) -> {
            if (existing == null || currentTick >= existing.endTick()
                    || (dimension != null && existing.dimension() != null && !dimension.equals(existing.dimension()))) {
                return new StaggeredTarget(dimension, currentTick, newEnd);
            }
            ResourceKey<Level> resolvedDim = dimension != null ? dimension : existing.dimension();
            return new StaggeredTarget(resolvedDim, existing.startTick(), Math.max(existing.endTick(), newEnd));
        });
    }

    public static boolean hasStaggeredTargets() {
        return !STAGGERED_TARGETS.isEmpty();
    }

    public static boolean isTargetStaggered(UUID targetUuid, long currentTick) {
        if (targetUuid == null || STAGGERED_TARGETS.isEmpty()) {
            return false;
        }
        StaggeredTarget entry = STAGGERED_TARGETS.get(targetUuid);
        if (entry == null) {
            return false;
        }
        if (currentTick >= entry.endTick()) {
            STAGGERED_TARGETS.remove(targetUuid, entry);
            return false;
        }
        return true;
    }

    public static long getTargetStaggerElapsed(UUID targetUuid, long currentTick) {
        if (targetUuid == null || STAGGERED_TARGETS.isEmpty()) {
            return -1L;
        }
        StaggeredTarget entry = STAGGERED_TARGETS.get(targetUuid);
        if (entry == null || currentTick >= entry.endTick()) {
            return -1L;
        }
        return Math.max(0L, currentTick - entry.startTick());
    }

    public static void clearTargetStagger(UUID targetUuid) {
        if (targetUuid != null && !STAGGERED_TARGETS.isEmpty()) {
            STAGGERED_TARGETS.remove(targetUuid);
        }
    }

    public static void pruneExpiredStaggeredTargets(long currentTick) {
        pruneExpiredStaggeredTargets(dim -> currentTick, currentTick);
    }

    public static void pruneExpiredStaggeredTargets(Function<ResourceKey<Level>, Long> dimensionTimeLookup, long fallbackTick) {
        STAGGERED_TARGETS.entrySet().removeIf(entry -> {
            StaggeredTarget target = entry.getValue();
            Long dimTick = target.dimension() != null ? dimensionTimeLookup.apply(target.dimension()) : null;
            long now = dimTick != null ? dimTick : fallbackTick;
            return now >= target.endTick();
        });
    }

    public static boolean isGuarding(UUID uuid) {
        PlayerData data = STATES.get(uuid);
        return data != null && data.isInGuardStance();
    }

    /**
     * 方案 B 独立乘区计算反击 SA 总倍率：
     * {@code (1.0 + 剑势层数 * 每层增伤) * (1.0 + 连续完美/精准次数 * 每次提高比例)}。
     */
    public static double computeCounterMultiplier(GuardGrade grade, int stacks, int chainBonusCount, Params params) {
        int clampedStacks = Math.max(0, Math.min(params.maxPressureStacks(), stacks));
        double perStackBonus = switch (grade) {
            case PERFECT_GUARD -> Math.max(0.0D, params.perfectDamageBonusPerStack());
            case PRECISE_GUARD -> Math.max(0.0D, params.preciseDamageBonusPerStack());
            default -> 0.0D;
        };
        if (grade != GuardGrade.PERFECT_GUARD && grade != GuardGrade.PRECISE_GUARD) {
            return 1.0D;
        }
        int clampedChain = Math.max(0, Math.min(params.maxChainBonusCount(), chainBonusCount));
        double pressureFactor = 1.0D + clampedStacks * perStackBonus;
        double chainFactor = 1.0D + clampedChain * Math.max(0.0D, params.chainDamageBonusPerSuccess());
        return pressureFactor * chainFactor;
    }

    public static String resolvePerfectSubTooltipKey(Params params) {
        return params.perfectCounterSaSpeedBonus() > 1.0E-4D
                ? "tooltip.goose_curios.iaijutsu_ironclad.ability.3.perfect_sub_speed"
                : "tooltip.goose_curios.iaijutsu_ironclad.ability.3.perfect_sub";
    }

    public static String resolvePreciseSubTooltipKey(Params params) {
        return params.preciseCounterSaSpeedBonus() > 1.0E-4D
                ? "tooltip.goose_curios.iaijutsu_ironclad.ability.3.precise_sub_speed"
                : "tooltip.goose_curios.iaijutsu_ironclad.ability.3.precise_sub";
    }

    /**
     * 计算持刀未格挡或架刀遭背袭受击时的最终承伤倍率：
     * {@code (1 + unguardedExtraDamage) * (1 - min(0.95, 清空剑势层数 * 每层减伤))}。
     */
    public static double computeUnguardedIncomingMultiplier(int clearedStacks, Params params) {
        double baseMult = 1.0D + Math.max(0.0D, params.unguardedExtraDamage());
        int clampedStacks = Math.max(0, Math.min(params.maxPressureStacks(), clearedStacks));
        double perStackRed = Math.max(0.0D, params.unguardedPressureDamageReductionPerStack());
        if (clampedStacks <= 0 || perStackRed <= 0.0D) {
            return baseMult;
        }
        double reduction = Math.min(0.95D, clampedStacks * perStackRed);
        return baseMult * (1.0D - reduction);
    }

    /**
     * 纳刀期间每层剑势提高的移动速度加成比例。
     */
    public static double computeSheathedSpeedBonus(PlayerData data, Params params) {
        int stacks = data.stacks(params.maxPressureStacks());
        if (stacks <= 0 || params.sheathedSpeedPerStack() <= 0.0D) {
            return 0.0D;
        }
        return stacks * params.sheathedSpeedPerStack();
    }

    /**
     * 按下右键开始架刀：
     * <ul>
     *   <li>若处于失衡期或空架充能冷却期内，拒绝举刀</li>
     *   <li>起手瞬间即预置空架冷却（架刀按住期间不倒计时，松手后才开始倒计时；完美或精准格挡成功则立即清零）</li>
     *   <li>若处于 3.0 秒反击有效期内，立即消耗当前反击机会并转化为待兑现的续防加成筹码</li>
     * </ul>
     */
    public static boolean tryStartGuard(PlayerData data, long inputId, Params params) {
        data.activeInputId = inputId;
        if (data.phase == Phase.GUARDING) {
            data.guardInputHeld = true;
            return true;
        }
        if (data.phase == Phase.VULNERABLE || data.guardCooldownTicks > 0) {
            data.guardInputHeld = false;
            return false;
        }
        if (data.phase == Phase.COUNTER_READY && data.counterWindowTicksRemaining > 0) {
            data.pendingChainBonusCount = Math.min(params.maxChainBonusCount(), data.activeChainBonusCount + 1);
            data.activeChainBonusCount = 0;
            data.counterWindowTicksRemaining = 0;
            data.primedCounterGrade = GuardGrade.NONE;
            data.advChainFromCounterWindow = true;
        } else {
            data.pendingChainBonusCount = 0;
            data.advChainFromCounterWindow = false;
        }

        data.phase = Phase.GUARDING;
        data.guardInputHeld = true;
        data.guardElapsedTicks = 0;
        data.normalBlockHitsThisStance = 0;
        data.guardCooldownTicks = Math.max(0, params.emptyReleaseCooldownTicks());
        return true;
    }

    /**
     * 玩家主动松开右键收刀：
     * <ul>
     *   <li>重置本次普通格挡受击计数（允许在未满 N 次破防前主动松手重架刷新次数）</li>
     *   <li>若此前消耗了反击机会但本次未达成完美/精准格挡便松手，则清空累计加成</li>
     *   <li>保留起手预置的空架冷却，自松手起开始倒计时（防连点右键刷完美帧）</li>
     * </ul>
     */
    public static void releaseGuard(PlayerData data, Params params) {
        releaseGuard(data, data.activeInputId, params);
    }

    public static void releaseGuard(PlayerData data, long inputId, Params params) {
        data.activeInputId = inputId;
        data.guardInputHeld = false;
        if (data.phase == Phase.GUARDING) {
            data.phase = Phase.IDLE;
            data.guardElapsedTicks = 0;
            data.normalBlockHitsThisStance = 0;
            clearPrimedCounterAndChain(data);
            data.guardCooldownTicks = Math.max(data.guardCooldownTicks, Math.max(0, params.emptyReleaseCooldownTicks()));
        }
    }

    public static CounterSnapshot snapshotCounter(PlayerData data) {
        return new CounterSnapshot(
                data.phase,
                data.pressure,
                data.primedCounterGrade,
                data.counterWindowTicksRemaining,
                data.activeChainBonusCount,
                data.pendingChainBonusCount,
                data.activeInputId,
                data.guardInputHeld
        );
    }

    /**
     * 在完美或精准格挡后的 3.0 秒有效期内按下左键：消耗全部剑势发动反击。
     */
    public static LeftClickCounterOutcome triggerLeftClickCounter(PlayerData data, Params params) {
        return triggerLeftClickCounter(data, data.activeInputId, params);
    }

    public static LeftClickCounterOutcome triggerLeftClickCounter(PlayerData data, long inputId, Params params) {
        data.activeInputId = inputId;
        if (data.phase != Phase.COUNTER_READY
                || data.counterWindowTicksRemaining <= 0
                || (data.primedCounterGrade != GuardGrade.PERFECT_GUARD
                && data.primedCounterGrade != GuardGrade.PRECISE_GUARD)) {
            return LeftClickCounterOutcome.NONE;
        }

        GuardGrade grade = data.primedCounterGrade;
        boolean isPerfect = grade == GuardGrade.PERFECT_GUARD;
        int consumedStacks = data.stacks(params.maxPressureStacks());
        int chainCount = data.activeChainBonusCount;
        double mult = computeCounterMultiplier(grade, consumedStacks, chainCount, params);

        data.pressure = 0.0D;
        data.phase = Phase.IDLE;
        data.guardInputHeld = false;
        clearPrimedCounterAndChain(data);

        setActiveSaBuffTicks(data, Math.max(1, params.counterSaBuffTicks()));
        data.executingSaMaxTicksRemaining = Math.max(data.activeSaBuffTicksRemaining, MAX_EXECUTING_SA_COMBO_CAP_TICKS);
        data.executingSaGrade = grade;
        data.executingSaMultiplier = mult;
        data.executingSaCritical = isPerfect;
        double speedBonus = isPerfect
                ? MthClamp01(params.perfectCounterSaSpeedBonus())
                : MthClamp01(params.preciseCounterSaSpeedBonus());
        data.executingSaSpeedBonus = speedBonus;
        data.executingSaSpeedAccumulator = 0.0D;

        return new LeftClickCounterOutcome(true, grade, consumedStacks, chainCount, mult, isPerfect, speedBonus);
    }

    public static void rollbackTriggeredSa(PlayerData data, CounterSnapshot snapshot) {
        setActiveSaBuffTicks(data, 0);
        clearExecutingSaModifiers(data);
        if (snapshot != null) {
            data.phase = snapshot.phase();
            data.pressure = snapshot.pressure();
            data.primedCounterGrade = snapshot.primedCounterGrade();
            data.counterWindowTicksRemaining = snapshot.counterWindowTicksRemaining();
            data.activeChainBonusCount = snapshot.activeChainBonusCount();
            data.pendingChainBonusCount = snapshot.pendingChainBonusCount();
            data.guardInputHeld = snapshot.guardInputHeld();
            // 保留已处理的最新 activeInputId（单调序列确认），避免后续 COUNTER_READY 自然过期同步被客户端误判为过期旧包
            data.activeInputId = Math.max(data.activeInputId, snapshot.activeInputId());
        }
    }

    public static void resetTransientOnDeath(PlayerData data) {
        data.phase = Phase.IDLE;
        data.guardInputHeld = false;
        data.guardElapsedTicks = 0;
        data.normalBlockHitsThisStance = 0;
        data.vulnerableTicksRemaining = 0;
        data.followUpSafetyTicksRemaining = 0;
        data.guardCooldownTicks = 0;
        data.hurtSoundMuteTicks = 0;
        data.rankHoldTicksRemaining = 0;
        setActiveSaBuffTicks(data, 0);
        data.pressure = 0.0D;
        data.rankPointRemainder = 0.0D;
        data.rankFrozen = false;
        data.lastIframeDamage = 0.0F;
        data.lastBlockedAttackerId = -1;
        data.lastParrySourceKey = null;
        data.lastParrySuccessTick = Long.MIN_VALUE;
        data.sourceHitHistories.clear();
        data.advPerfectNoDamageStreak = 0;
        data.activeInputId = 0L;
        clearPrimedCounterAndChain(data);
        clearExecutingSaModifiers(data);
    }

    /**
     * 每服务端 tick 演进状态机。
     */
    public static TickOutcome tick(PlayerData data, boolean holdingBlade, Params params) {
        return tick(data, holdingBlade, false, params);
    }

    public static TickOutcome tick(PlayerData data, boolean holdingBlade, boolean bladeInSaCombo, Params params) {
        if (data.followUpSafetyTicksRemaining > 0) {
            data.followUpSafetyTicksRemaining--;
        }
        // 起手预置的空架充能冷却：架刀按住期间不倒计时，松手/离架后才开始逐 tick 倒计时
        if (data.guardCooldownTicks > 0 && (data.phase != Phase.GUARDING || !holdingBlade || !data.guardInputHeld)) {
            data.guardCooldownTicks--;
        }
        if (data.hurtSoundMuteTicks > 0) {
            data.hurtSoundMuteTicks--;
        }
        int extraSaSteps = 0;
        if (data.activeSaBuffTicksRemaining > 0) {
            if (holdingBlade && bladeInSaCombo && data.executingSaSpeedBonus > 1.0E-4D) {
                data.executingSaSpeedAccumulator += data.executingSaSpeedBonus;
                int rawSteps = (int) Math.floor(data.executingSaSpeedAccumulator + 1.0E-6D);
                if (rawSteps > 0) {
                    extraSaSteps = Math.min(1, rawSteps);
                    data.executingSaSpeedAccumulator -= extraSaSteps;
                }
            }
            if (data.executingSaMaxTicksRemaining > 0) {
                data.executingSaMaxTicksRemaining--;
            }
            int nextSaTicks = data.activeSaBuffTicksRemaining - 1;
            // 若反击释放的 SA 连段动作仍在进行（例如高段数/附属模组长 SA），在安全上限内维持近战增伤授权，避免腰斩尾段
            if (nextSaTicks <= 1
                    && holdingBlade
                    && bladeInSaCombo
                    && data.executingSaMaxTicksRemaining > 0) {
                setActiveSaBuffTicks(data, 2);
            } else {
                setActiveSaBuffTicks(data, nextSaTicks);
                if (nextSaTicks <= 0) {
                    clearExecutingSaModifiers(data);
                }
            }
        }

        if (!holdingBlade) {
            data.wasHoldingBlade = false;
            data.rankFrozen = false;
            data.rankHoldTicksRemaining = 0;
            data.guardInputHeld = false;
            data.guardElapsedTicks = 0;
            data.normalBlockHitsThisStance = 0;
            data.pressure = 0.0D;
            data.rankPointRemainder = 0.0D;
            data.followUpSafetyTicksRemaining = 0;
            setActiveSaBuffTicks(data, 0);
            clearPrimedCounterAndChain(data);
            clearExecutingSaModifiers(data);

            if (data.phase == Phase.VULNERABLE) {
                if (data.vulnerableTicksRemaining > 0) {
                    data.vulnerableTicksRemaining--;
                }
                if (data.vulnerableTicksRemaining <= 0) {
                    data.phase = Phase.IDLE;
                }
            } else {
                data.phase = Phase.IDLE;
            }
            return new TickOutcome(0, 0, 0);
        }

        data.wasHoldingBlade = true;

        if (data.phase == Phase.VULNERABLE) {
            data.rankFrozen = false;
            data.rankHoldTicksRemaining = 0;
            data.guardInputHeld = false;
            if (data.vulnerableTicksRemaining > 0) {
                data.vulnerableTicksRemaining--;
            }
            if (data.vulnerableTicksRemaining <= 0) {
                data.phase = Phase.IDLE;
            }
            return new TickOutcome(0, 0, 0);
        }

        if (data.rankHoldTicksRemaining > 0) {
            data.rankHoldTicksRemaining--;
        }

        if (data.phase == Phase.GUARDING) {
            if (!data.guardInputHeld) {
                releaseGuard(data, params);
                return new TickOutcome(0, 0, extraSaSteps);
            }
            data.guardElapsedTicks++;
            int effectivePreciseWindow = params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks()));
            if (data.guardElapsedTicks == effectivePreciseWindow) {
                data.guardCooldownTicks = Math.max(data.guardCooldownTicks, Math.max(0, params.emptyReleaseCooldownTicks()));
            }
            return new TickOutcome(0, 0, extraSaSteps);
        }

        if (data.phase == Phase.COUNTER_READY) {
            if (data.counterWindowTicksRemaining > 0) {
                data.counterWindowTicksRemaining--;
            }
            if (data.counterWindowTicksRemaining <= 0) {
                data.phase = Phase.IDLE;
                data.guardInputHeld = false;
                clearPrimedCounterAndChain(data);
            }
            return new TickOutcome(0, 0, extraSaSteps);
        }

        // Phase.IDLE：仅真正纳刀时蓄剑势并自动涨评分（释放反击 SA 出鞘挥砍期间不叠加纳刀收益）
        if (bladeInSaCombo) {
            return new TickOutcome(0, 0, extraSaSteps);
        }

        int gainedRank = 0;
        if (params.rankPointsPerSecond() > 0) {
            data.rankPointRemainder += params.rankPointsPerSecond() / 20.0D;
            gainedRank = (int) Math.floor(data.rankPointRemainder);
            if (gainedRank > 0) {
                data.rankPointRemainder -= gainedRank;
            }
        }

        if (data.guardCooldownTicks > 0) {
            return new TickOutcome(0, gainedRank, extraSaSteps);
        }

        int autoCap = params.effectiveAutoPressureCap();
        int beforeStacks = data.stacks(params.maxPressureStacks());
        double gain = Math.max(0.0D, params.pressurePerSecond()) / 20.0D;
        if (gain > 0.0D && data.pressure < autoCap) {
            data.pressure = Math.min(autoCap, data.pressure + gain);
        }
        int afterStacks = data.stacks(params.maxPressureStacks());
        return new TickOutcome(Math.max(0, afterStacks - beforeStacks), gainedRank, extraSaSteps);
    }

    private static boolean isEmptySourceKey(@Nullable Object sourceKey) {
        return sourceKey == null || (sourceKey instanceof String s && s.isEmpty());
    }

    /**
     * 登记来自指定攻击源的受击节拍，并判断其是否构成【同源高频持续伤害流】：
     * 若同一来源在 0.6 秒（12 tick）内于至少 3 个不同 tick 连续命中，则进入高频流压制期（停火后持续 {@code continuousStreamSuppressTicks}）。
     */
    public static boolean recordIncomingSourceHit(PlayerData data, @Nullable Object sourceKey, long gameTime, Params params) {
        if (isEmptySourceKey(sourceKey) || params.continuousStreamSuppressTicks() <= 0) {
            return false;
        }
        if (data.sourceHitHistories.size() >= MAX_TRACKED_SOURCES && !data.sourceHitHistories.containsKey(sourceKey)) {
            pruneOldSourceHistories(data, gameTime);
        }
        SourceHitHistory history = data.sourceHitHistories.computeIfAbsent(sourceKey, k -> new SourceHitHistory());
        return history.recordAndCheckContinuous(
                gameTime,
                CONTINUOUS_HIT_WINDOW_TICKS,
                CONTINUOUS_HIT_THRESHOLD,
                params.continuousStreamSuppressTicks());
    }

    /**
     * 无副作用预判：若本次受击按 {@link #recordIncomingSourceHit} 登记，是否会被判定为同源高频持续流。
     */
    public static boolean wouldRecordAsContinuousStream(PlayerData data, @Nullable Object sourceKey, long gameTime, Params params) {
        if (isEmptySourceKey(sourceKey) || params.continuousStreamSuppressTicks() <= 0) {
            return false;
        }
        SourceHitHistory history = data.sourceHitHistories.get(sourceKey);
        if (history == null) {
            return false;
        }
        return history.previewContinuous(gameTime, CONTINUOUS_HIT_WINDOW_TICKS, CONTINUOUS_HIT_THRESHOLD);
    }

    private static void pruneOldSourceHistories(PlayerData data, long gameTime) {
        Iterator<Map.Entry<Object, SourceHitHistory>> it = data.sourceHitHistories.entrySet().iterator();
        while (it.hasNext()) {
            SourceHitHistory h = it.next().getValue();
            boolean staleSeen = h.lastSeenTick == Long.MIN_VALUE || (gameTime - h.lastSeenTick) > 60L;
            boolean staleSuppress = h.suppressedUntilTick == Long.MIN_VALUE || gameTime >= h.suppressedUntilTick;
            if (staleSeen && staleSuppress) {
                it.remove();
            }
        }
        if (data.sourceHitHistories.size() >= MAX_TRACKED_SOURCES) {
            data.sourceHitHistories.clear();
        }
    }

    /**
     * 结算一次对佩戴者造成的【直接攻击】受击（离散单次攻击便捷入口）。
     */
    public static GuardOutcome evaluateIncomingHit(PlayerData data, boolean holdingBlade, boolean frontArc, Params params) {
        return evaluateIncomingHit(data, holdingBlade, frontArc, null, Long.MIN_VALUE, false, params);
    }

    /**
     * 结算一次对佩戴者造成的【直接攻击】受击：
     * <ul>
     *   <li>前 X 秒（{@code elapsed < perfectWindowTicks}）：完美格挡（免伤、弹反投射物、+1 剑势、+评分、3s 完美 SA）</li>
     *   <li>X ~ Y 秒（{@code elapsed < preciseWindowTicks}）：精准格挡（默认减免 80%、+1 剑势、+评分、3s 普通 SA）</li>
     *   <li>Y 秒后（或同源高频持续流压制期内）：普通格挡（默认减免 60%、清空续防加成；累计承受 N 次后破防清空剑势并进入 2.0s 失衡 +200% 易伤）</li>
     *   <li>持刀未格挡 或 架刀期间被从背后击中：清空续防加成，承受伤害默认提高 50%</li>
     * </ul>
     */
    public static GuardOutcome evaluateIncomingHit(PlayerData data, boolean holdingBlade, boolean frontArc,
                                                   @Nullable Object sourceKey, long gameTime,
                                                   boolean continuousStreamSuppressed, Params params) {
        return evaluateIncomingHit(data, holdingBlade, frontArc, sourceKey, gameTime,
                continuousStreamSuppressed, AutoGuardMode.NONE, params);
    }

    public static GuardOutcome evaluateIncomingHit(PlayerData data, boolean holdingBlade, boolean frontArc,
                                                   @Nullable Object sourceKey, long gameTime,
                                                   boolean continuousStreamSuppressed,
                                                   AutoGuardMode autoGuardMode, Params params) {
        return evaluateIncomingHit(data, holdingBlade, frontArc, sourceKey, gameTime,
                continuousStreamSuppressed, autoGuardMode, false, params);
    }

    public static GuardOutcome evaluateIncomingHit(PlayerData data, boolean holdingBlade, boolean frontArc,
                                                   @Nullable Object sourceKey, long gameTime,
                                                   boolean continuousStreamSuppressed,
                                                   AutoGuardMode autoGuardMode,
                                                   boolean allowHoldAutoGuard, Params params) {
        if (!holdingBlade) {
            if (data.phase == Phase.VULNERABLE && data.vulnerableTicksRemaining > 0) {
                return new GuardOutcome(GuardGrade.NONE, false, 0, 0, 0, 1.0D,
                        1.0D + Math.max(0.0D, params.staggerExtraDamage()), false);
            }
            return new GuardOutcome(GuardGrade.NONE, false, 0, 0, 0, 1.0D, 1.0D, false);
        }

        AutoGuardMode effectiveAutoMode = autoGuardMode != null ? autoGuardMode : AutoGuardMode.NONE;
        if (effectiveAutoMode != AutoGuardMode.NONE) {
            return evaluateAutoGuardHit(data, effectiveAutoMode, sourceKey, gameTime, params);
        }

        // 1. 失衡期间受击：承受 +200%（staggerExtraDamage）额外伤害
        if (data.phase == Phase.VULNERABLE && data.vulnerableTicksRemaining > 0) {
            clearPrimedCounterAndChain(data);
            double extra = Math.max(params.staggerExtraDamage(), params.unguardedExtraDamage());
            return new GuardOutcome(GuardGrade.NONE, false, 0, 0, 0, 1.0D,
                    1.0D + Math.max(0.0D, extra), false);
        }

        // 2. 架刀态且来自正面可格挡扇区
        if (data.phase == Phase.GUARDING && frontArc) {
            int curStacks = data.stacks(params.maxPressureStacks());
            int effectivePerfectWindow = params.computeEffectivePerfectWindowTicks(curStacks);
            int effectivePreciseWindow = params.computeEffectivePreciseWindowTicks(curStacks);
            boolean sameSourceTooFast = isSameSourceTooFast(data, sourceKey, gameTime, params);

            if (continuousStreamSuppressed || sameSourceTooFast) {
                // 1) 仍在首击保护窗口内，或属于离散快速二连击（未触发高频持续流）落入 [followUpSafetyTicks, sameSourceParryMinIntervalTicks) 间隙：
                //    仅做无收益自动偏折，既杜绝刷剑势/续防倍率，也消除 5t~8t 死区误判破防。
                if (data.followUpSafetyTicksRemaining > 0 || (!continuousStreamSuppressed && sameSourceTooFast)) {
                    double preview = computeCounterMultiplier(
                            data.primedCounterGrade, curStacks, data.activeChainBonusCount, params);
                    return new GuardOutcome(
                            GuardGrade.PERFECT_GUARD, true, 0, 0, data.activeChainBonusCount, preview, 0.0D, false
                    );
                }
                // 2) 已判定为同源高频持续伤害流且超出首击保护期仍硬顶：强制落入普通格挡，杜绝无限完美与刷续防倍率
                data.guardElapsedTicks = Math.max(data.guardElapsedTicks, effectivePreciseWindow);
            }

            int elapsed = data.guardElapsedTicks;

            // 2a. 完美格挡（0 ~ effectivePerfect）或 精准格挡（effectivePerfect ~ effectivePrecise）
            if (elapsed < effectivePreciseWindow) {
                boolean isPerfect = elapsed < effectivePerfectWindow;
                return resolveTimedGuardSuccess(data, isPerfect, sourceKey, gameTime, allowHoldAutoGuard, params);
            }

            // 2b. 普通格挡（Y 秒后 / 高频流降级）：按配置减免伤害（默认 60%），未达成完美/精准则清空累计续防加成；累计承受 N 次后破防失衡
            clearPrimedCounterAndChain(data);
            data.normalBlockHitsThisStance++;
            double normalIncomingMult = Math.max(0.0D, 1.0D - MthClamp01(params.normalDamageReduction()));
            data.hurtSoundMuteTicks = 3;

            if (data.normalBlockHitsThisStance >= Math.max(1, params.normalGuardMaxHits())) {
                enterStaggered(data, params);
                return new GuardOutcome(GuardGrade.NORMAL_GUARD, false, 0, 0, 0, 1.0D, normalIncomingMult, true);
            }
            return new GuardOutcome(GuardGrade.NORMAL_GUARD, false, 0, 0, 0, 1.0D, normalIncomingMult, false);
        }

        // 2.5 按住右键持续自动续挡（完美/精准格挡后未松开右键，在反击有效期内按当前格挡等级续挡后续正面攻击）：
        //     每次自动续挡重置反击时间与评分保鲜，不额外给剑势、不提升续防倍率，且不受同源高频流降级限制。
        if (frontArc && data.isHoldAutoGuardActive()) {
            GuardGrade heldGrade = data.primedCounterGrade;
            boolean isPerfect = heldGrade == GuardGrade.PERFECT_GUARD;
            data.counterWindowTicksRemaining = Math.max(1, params.counterLeftClickWindowTicks());
            int rankHoldTicks = isPerfect
                    ? Math.max(0, params.perfectGuardRankHoldTicks())
                    : Math.max(0, params.preciseGuardRankHoldTicks());
            data.rankHoldTicksRemaining = Math.max(data.rankHoldTicksRemaining, rankHoldTicks);
            if (isPerfect) {
                data.followUpSafetyTicksRemaining = Math.max(data.followUpSafetyTicksRemaining, Math.max(0, params.followUpSafetyTicks()));
            } else {
                data.hurtSoundMuteTicks = 3;
            }
            double incomingMult = isPerfect
                    ? 0.0D
                    : Math.max(0.0D, 1.0D - MthClamp01(params.preciseDamageReduction()));
            double preview = computeCounterMultiplier(
                    heldGrade, data.stacks(params.maxPressureStacks()), data.activeChainBonusCount, params);
            return new GuardOutcome(
                    heldGrade, true, 0, rankHoldTicks, data.activeChainBonusCount, preview, incomingMult, false, true
            );
        }

        // 3. 达成完美/精准格挡后的短暂多段连击自动招架保护
        if (frontArc && data.followUpSafetyTicksRemaining > 0) {
            double preview = computeCounterMultiplier(
                    data.primedCounterGrade, data.stacks(params.maxPressureStacks()), data.activeChainBonusCount, params);
            return new GuardOutcome(
                    GuardGrade.PERFECT_GUARD, true, 0, 0, data.activeChainBonusCount, preview, 0.0D, false
            );
        }

        // 4. 持刀未格挡，或架刀期间被从背后击中：清空累计续防加成、临时高评分保鲜与全部剑势；
        //    按配置提高当次承受伤害（默认 +50%），并按清空的剑势层数独立降低本次所受伤害（默认每层 5%）
        int clearedStacks = data.stacks(params.maxPressureStacks());
        data.pressure = 0.0D;
        data.rankHoldTicksRemaining = 0;
        clearPrimedCounterAndChain(data);
        if (data.phase == Phase.COUNTER_READY) {
            data.phase = Phase.IDLE;
            data.guardInputHeld = false;
        }
        double unguardedMult = computeUnguardedIncomingMultiplier(clearedStacks, params);
        return new GuardOutcome(GuardGrade.NONE, false, 0, 0, 0, 1.0D, unguardedMult, false, false, clearedStacks);
    }

    private static boolean isSameSourceTooFast(PlayerData data, @Nullable Object sourceKey, long gameTime, Params params) {
        return params.sameSourceParryMinIntervalTicks() > 0
                && !isEmptySourceKey(sourceKey)
                && gameTime != Long.MIN_VALUE
                && sourceKey.equals(data.lastParrySourceKey)
                && data.lastParrySuccessTick != Long.MIN_VALUE
                && gameTime >= data.lastParrySuccessTick
                && (gameTime - data.lastParrySuccessTick) < params.sameSourceParryMinIntervalTicks();
    }

    private static GuardOutcome evaluateAutoGuardHit(PlayerData data, AutoGuardMode mode,
                                                     @Nullable Object sourceKey, long gameTime, Params params) {
        boolean sameSourceTooFast = isSameSourceTooFast(data, sourceKey, gameTime, params);
        boolean isPerfectMode = mode == AutoGuardMode.PERFECT;

        if (isPerfectMode) {
            if (data.phase == Phase.COUNTER_READY
                    && data.primedCounterGrade == GuardGrade.PERFECT_GUARD
                    && (data.followUpSafetyTicksRemaining > 0 || sameSourceTooFast)) {
                double preview = computeCounterMultiplier(
                        data.primedCounterGrade, data.stacks(params.maxPressureStacks()), data.activeChainBonusCount, params);
                return new GuardOutcome(
                        GuardGrade.PERFECT_GUARD, true, 0, 0, data.activeChainBonusCount, preview, 0.0D, false
                );
            }
        } else {
            if (data.phase == Phase.COUNTER_READY
                    && data.primedCounterGrade == GuardGrade.PRECISE_GUARD
                    && (data.followUpSafetyTicksRemaining > 0 || sameSourceTooFast)) {
                data.hurtSoundMuteTicks = 3;
                data.counterWindowTicksRemaining = Math.max(
                        data.counterWindowTicksRemaining, Math.max(1, params.counterLeftClickWindowTicks()));
                double preview = computeCounterMultiplier(
                        GuardGrade.PRECISE_GUARD, data.stacks(params.maxPressureStacks()), data.activeChainBonusCount, params);
                double incomingMult = Math.max(0.0D, 1.0D - MthClamp01(params.preciseDamageReduction()));
                return new GuardOutcome(
                        GuardGrade.PRECISE_GUARD, false, 0, 0, data.activeChainBonusCount, preview, incomingMult, false
                );
            }
        }

        if (data.phase == Phase.COUNTER_READY && data.counterWindowTicksRemaining > 0) {
            data.pendingChainBonusCount = Math.min(params.maxChainBonusCount(), data.activeChainBonusCount + 1);
            data.activeChainBonusCount = 0;
            data.advChainFromCounterWindow = true;
        } else if (data.phase != Phase.GUARDING) {
            data.pendingChainBonusCount = 0;
            data.advChainFromCounterWindow = false;
        }
        data.vulnerableTicksRemaining = 0;
        return resolveTimedGuardSuccess(data, isPerfectMode, sourceKey, gameTime, false, params);
    }

    private static GuardOutcome resolveTimedGuardSuccess(PlayerData data, boolean isPerfect,
                                                         @Nullable Object sourceKey, long gameTime,
                                                         boolean allowHoldAutoGuard, Params params) {
        GuardGrade grade = isPerfect ? GuardGrade.PERFECT_GUARD : GuardGrade.PRECISE_GUARD;

        // 完美/精准格挡立即额外获得剑势与评分
        int beforeStacks = data.stacks(params.maxPressureStacks());
        if (params.guardPressureGain() > 0) {
            data.pressure = Math.min(params.maxPressureStacks(), data.pressure + params.guardPressureGain());
        }
        int afterStacks = data.stacks(params.maxPressureStacks());
        int gainedStacks = Math.max(0, afterStacks - beforeStacks);
        int rankHoldTicks = isPerfect
                ? Math.max(0, params.perfectGuardRankHoldTicks())
                : Math.max(0, params.preciseGuardRankHoldTicks());
        data.rankHoldTicksRemaining = Math.max(data.rankHoldTicksRemaining, rankHoldTicks);

        // 兑现续防累计加成
        int chain = Math.max(0, Math.min(params.maxChainBonusCount(), data.pendingChainBonusCount));
        data.pendingChainBonusCount = 0;
        data.activeChainBonusCount = chain;
        // 成就追踪：续防成功则连段 +1，否则从本次（第 1 次）重新计数
        data.advChainGuardCount = data.advChainFromCounterWindow ? data.advChainGuardCount + 1 : 1;
        data.advChainFromCounterWindow = false;

        data.guardInputHeld = allowHoldAutoGuard && data.guardInputHeld;
        data.guardElapsedTicks = 0;
        data.normalBlockHitsThisStance = 0;
        data.phase = Phase.COUNTER_READY;
        data.primedCounterGrade = grade;
        data.counterWindowTicksRemaining = Math.max(1, params.counterLeftClickWindowTicks());
        data.followUpSafetyTicksRemaining = Math.max(0, params.followUpSafetyTicks());
        data.guardCooldownTicks = 0;
        if (!isEmptySourceKey(sourceKey) && gameTime != Long.MIN_VALUE) {
            data.lastParrySourceKey = sourceKey;
            data.lastParrySuccessTick = gameTime;
        }

        double previewMult = computeCounterMultiplier(grade, afterStacks, chain, params);
        double incomingMult;
        if (isPerfect) {
            incomingMult = 0.0D;
        } else {
            incomingMult = Math.max(0.0D, 1.0D - MthClamp01(params.preciseDamageReduction()));
            data.hurtSoundMuteTicks = 3;
        }

        return new GuardOutcome(grade, false, gainedStacks, rankHoldTicks, chain, previewMult, incomingMult, false);
    }

    /**
     * 预测本次正面来袭投射物是否会触发【完美格挡弹反】或【连击自动偏折】，用于提前在 {@code ProjectileImpactEvent}
     * 截断碰撞，避免原版箭矢 {@code scale(-0.1)} 反转落地或火球 {@code explode/discard}。
     */
    public static boolean willReflectIncomingProjectile(PlayerData data, boolean holdingBlade, boolean frontArc,
                                                        @Nullable Object sourceKey, long gameTime,
                                                        boolean continuousStreamSuppressed, Params params) {
        return willReflectIncomingProjectile(data, holdingBlade, frontArc, sourceKey, gameTime,
                continuousStreamSuppressed, AutoGuardMode.NONE, params);
    }

    public static boolean willReflectIncomingProjectile(PlayerData data, boolean holdingBlade, boolean frontArc,
                                                        @Nullable Object sourceKey, long gameTime,
                                                        boolean continuousStreamSuppressed,
                                                        AutoGuardMode autoGuardMode, Params params) {
        if (!holdingBlade) {
            return false;
        }
        AutoGuardMode effectiveAutoMode = autoGuardMode != null ? autoGuardMode : AutoGuardMode.NONE;
        if (effectiveAutoMode == AutoGuardMode.PERFECT) {
            return true;
        }
        if (effectiveAutoMode == AutoGuardMode.PRECISE) {
            return false;
        }
        if (!frontArc) {
            return false;
        }
        if (data.phase == Phase.VULNERABLE && data.vulnerableTicksRemaining > 0) {
            return false;
        }
        if (data.phase == Phase.GUARDING) {
            boolean sameSourceTooFast = isSameSourceTooFast(data, sourceKey, gameTime, params);
            if (continuousStreamSuppressed) {
                return data.followUpSafetyTicksRemaining > 0;
            }
            if (sameSourceTooFast) {
                return true;
            }
            int effectivePerfectWindow = params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks()));
            return data.guardElapsedTicks < effectivePerfectWindow;
        }
        if (data.isHoldAutoGuardActive()) {
            return data.primedCounterGrade == GuardGrade.PERFECT_GUARD;
        }
        return data.followUpSafetyTicksRemaining > 0;
    }

    public static CounterStrikeMod resolveCounterStrike(PlayerData data) {
        if (data.activeSaBuffTicksRemaining <= 0) {
            return CounterStrikeMod.NONE;
        }
        return new CounterStrikeMod(data.executingSaMultiplier, data.executingSaCritical);
    }

    private static final Map<String, Boolean> DOT_DAMAGE_TYPE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> CONTINUOUS_HAZARD_CACHE = new ConcurrentHashMap<>();
    private static final int PATH_CACHE_MAX = 512;

    /**
     * 判断伤害类型路径是否属于持续性 DoT / 环境扣血（不触发格挡也不触发未格挡易伤）。
     * 采用词元/边界感知匹配，避免误伤 {@code wither_skull}、{@code pyrotechnic} 等直击类型。
     */
    public static boolean isDotDamageTypeId(String lowerPath) {
        if (lowerPath == null || lowerPath.isEmpty()) {
            return false;
        }
        Boolean cached = DOT_DAMAGE_TYPE_CACHE.get(lowerPath);
        if (cached != null) {
            return cached;
        }
        boolean result = computeIsDotDamageTypeId(lowerPath);
        if (DOT_DAMAGE_TYPE_CACHE.size() < PATH_CACHE_MAX) {
            DOT_DAMAGE_TYPE_CACHE.putIfAbsent(lowerPath, result);
        }
        return result;
    }

    private static boolean computeIsDotDamageTypeId(String lowerPath) {
        if (lowerPath.contains("skull") || lowerPath.contains("arrow")
                || lowerPath.contains("bolt") || lowerPath.contains("fireball")
                || lowerPath.contains("crystal") || lowerPath.contains("bomb")
                || lowerPath.contains("shot") || lowerPath.contains("ball")
                || lowerPath.contains("dart") || lowerPath.contains("needle")
                || lowerPath.contains("bullet") || lowerPath.contains("missile")) {
            return false;
        }
        return lowerPath.contains("poison")
                || hasWordToken(lowerPath, "wither")
                || lowerPath.contains("bleed")
                || lowerPath.contains("hemorrhage")
                || lowerPath.contains("burn")
                || lowerPath.contains("on_fire")
                || lowerPath.contains("in_fire")
                || lowerPath.contains("plague")
                || lowerPath.contains("blight")
                || lowerPath.contains("decay")
                || hasWordToken(lowerPath, "rot")
                || lowerPath.contains("acid")
                || lowerPath.contains("corros")
                || lowerPath.contains("spore")
                || lowerPath.contains("thorn")
                || lowerPath.contains("bramble")
                || lowerPath.contains("breath")
                || lowerPath.contains("miasma")
                || hasWordToken(lowerPath, "gas")
                || lowerPath.contains("cloud")
                || lowerPath.contains("aura")
                || lowerPath.contains("radiation")
                || lowerPath.contains("frostbite")
                || lowerPath.contains("scorch")
                || lowerPath.contains("curse")
                || lowerPath.contains("siphon")
                || lowerPath.contains("drain")
                || lowerPath.contains("leech")
                || lowerPath.contains("suffocat")
                || hasWordToken(lowerPath, "dot");
    }

    public static boolean isContinuousHazardEntityId(String lowerPath) {
        if (lowerPath == null || lowerPath.isEmpty()) {
            return false;
        }
        Boolean cached = CONTINUOUS_HAZARD_CACHE.get(lowerPath);
        if (cached != null) {
            return cached;
        }
        boolean result = computeIsContinuousHazardEntityId(lowerPath);
        if (CONTINUOUS_HAZARD_CACHE.size() < PATH_CACHE_MAX) {
            CONTINUOUS_HAZARD_CACHE.putIfAbsent(lowerPath, result);
        }
        return result;
    }

    private static boolean computeIsContinuousHazardEntityId(String lowerPath) {
        // 离散飞行投射物（如古之天境 spore_bomb、失落以太 cloud_shot、以太 cloud_crystal、BOMD spore_ball 等）
        // 绝不可被 "spore"/"cloud" 等宽泛子串误杀为持续区域毒雾；但仍保留 *breath_projectile（如铁之咒语持续吐息）的过滤。
        if (lowerPath.contains("bomb")
                || lowerPath.contains("shot")
                || lowerPath.contains("ball")
                || lowerPath.contains("crystal")
                || lowerPath.contains("arrow")
                || lowerPath.contains("dart")
                || lowerPath.contains("needle")
                || lowerPath.contains("bolt")
                || lowerPath.contains("orb")
                || lowerPath.contains("bullet")
                || lowerPath.contains("missile")
                || lowerPath.contains("bottle")
                || lowerPath.contains("fireball")
                || lowerPath.contains("skull")
                || (lowerPath.contains("projectile") && !lowerPath.contains("breath"))) {
            return false;
        }
        return lowerPath.contains("cloud")
                || lowerPath.contains("spore")
                || lowerPath.contains("aura")
                || lowerPath.contains("zone")
                || lowerPath.contains("field")
                || lowerPath.contains("pool")
                || lowerPath.contains("mist")
                || hasWordToken(lowerPath, "gas")
                || lowerPath.contains("fog")
                || lowerPath.contains("puddle")
                || lowerPath.contains("breath")
                || lowerPath.contains("bramble");
    }

    private static boolean hasWordToken(String text, String token) {
        int idx = text.indexOf(token);
        while (idx >= 0) {
            boolean leftBoundary = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            int end = idx + token.length();
            boolean rightBoundary = end == text.length() || !Character.isLetterOrDigit(text.charAt(end));
            if (leftBoundary && rightBoundary) {
                return true;
            }
            idx = text.indexOf(token, idx + 1);
        }
        return false;
    }

    private static void enterStaggered(PlayerData data, Params params) {
        data.phase = Phase.VULNERABLE;
        data.rankFrozen = false;
        data.rankHoldTicksRemaining = 0;
        data.guardInputHeld = false;
        data.guardElapsedTicks = 0;
        data.normalBlockHitsThisStance = 0;
        data.followUpSafetyTicksRemaining = 0;
        data.guardCooldownTicks = 0;
        data.pressure = 0.0D; // 破防失衡时清空全部剑势
        clearPrimedCounterAndChain(data);
        data.vulnerableTicksRemaining = Math.max(1, params.staggerDurationTicks());
    }

    private static void clearPrimedCounterAndChain(PlayerData data) {
        data.counterWindowTicksRemaining = 0;
        data.primedCounterGrade = GuardGrade.NONE;
        data.activeChainBonusCount = 0;
        data.pendingChainBonusCount = 0;
        data.advChainFromCounterWindow = false;
        data.advChainGuardCount = 0;
    }

    private static void clearExecutingSaModifiers(PlayerData data) {
        data.executingSaGrade = GuardGrade.NONE;
        data.executingSaMultiplier = 1.0D;
        data.executingSaCritical = false;
        data.executingSaSpeedBonus = 0.0D;
        data.executingSaSpeedAccumulator = 0.0D;
        data.executingSaMaxTicksRemaining = 0;
    }

    private static double MthClamp01(double v) {
        return Math.max(0.0D, Math.min(1.0D, v));
    }
}
