package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.config.ThousandMasksConfig;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 倦怠剧场的千面戏谱核心纯内存状态机与数值计算层（无服务端硬依赖，支持独立单元测试）。
 */
public final class PlaybookState {

    public enum Tier {
        NONE(""),
        B("B"),
        A("A"),
        S("S"),
        SS("SS"),
        SSS("SSS");

        public static final Tier[] VALUES = values();
        private final String label;

        Tier(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public Tier stepDown() {
            return switch (this) {
                case SSS -> S;
                case SS -> S;
                case S -> A;
                case A -> B;
                case B, NONE -> NONE;
            };
        }
    }

    public record Params(
            int actWindowTicks,
            int minSwitchTicks,
            int graceSameStyleActs,
            int decayIdleTicks,
            int decayStepTicks,
            int finaleRequiredStyles,
            int encoreDurationTicks,
            double tierBBonus,
            double tierABonus,
            double tierSBonus,
            double tierSsBonus,
            double tierSssBonus,
            double fatiguePenaltyPerAct,
            double minFatigueMultiplier,
            double variationSpeedSBonus,
            double variationSpeedSsBonus,
            int variationSpeedTicks,
            double variationSsMissingHealRatio,
            int peakDamageMemoryTicks,
            double peakSampleOverkillCapRatio,
            double echoTargetMaxHpCapRatio,
            double echoFloorB,
            double echoFloorA,
            double echoFloorS,
            double echoFloorSs,
            double finaleBurstRatio,
            int finaleCooldownTicks,
            double finaleManaRestoreRatio,
            int finaleSoulRestoreAmount,
            double minMeleeAttackStrength,
            double minArrowSpeed,
            boolean quickSwapNoWindupEnabled,
            Tier quickSwapMinTier,
            int quickSwapWindowTicks
    ) {
        public static Params defaults() {
            return new Params(
                    24, 6, 2, 160, 40, 4, 120,
                    0.15D, 0.25D, 0.40D, 0.70D, 1.00D,
                    0.25D, 0.25D,
                    0.10D, 0.15D, 30, 0.03D,
                    120, 2.0D, 0.25D,
                    0.25D, 0.30D, 0.40D, 0.55D,
                    1.20D, 160, 0.25D, 250,
                    0.80D, 1.20D,
                    true, Tier.A, 120
            );
        }

        public static Params fromConfig(int availableStyles) {
            CachedConfigParams cached = cachedServerParams;
            if (cached != null && cached.availableStyles() == availableStyles) {
                return cached.params();
            }
            try {
                int effectiveFinale = CombatStyleAvailability.resolveEffectiveFinaleTarget(
                        ThousandMasksConfig.FINALE_REQUIRED_STYLES.get(), availableStyles);
                Params loaded = new Params(
                        ThousandMasksConfig.ACT_WINDOW_TICKS.get(),
                        ThousandMasksConfig.MIN_SWITCH_TICKS.get(),
                        ThousandMasksConfig.GRACE_SAME_STYLE_ACTS.get(),
                        ThousandMasksConfig.DECAY_IDLE_TICKS.get(),
                        ThousandMasksConfig.DECAY_STEP_TICKS.get(),
                        effectiveFinale,
                        ThousandMasksConfig.ENCORE_DURATION_TICKS.get(),
                        ThousandMasksConfig.TIER_B_BONUS.get(),
                        ThousandMasksConfig.TIER_A_BONUS.get(),
                        ThousandMasksConfig.TIER_S_BONUS.get(),
                        ThousandMasksConfig.TIER_SS_BONUS.get(),
                        ThousandMasksConfig.TIER_SSS_BONUS.get(),
                        ThousandMasksConfig.FATIGUE_PENALTY_PER_ACT.get(),
                        ThousandMasksConfig.MIN_FATIGUE_MULTIPLIER.get(),
                        ThousandMasksConfig.VARIATION_SPEED_S_BONUS.get(),
                        ThousandMasksConfig.VARIATION_SPEED_SS_BONUS.get(),
                        ThousandMasksConfig.VARIATION_SPEED_TICKS.get(),
                        ThousandMasksConfig.VARIATION_SS_MISSING_HEAL_RATIO.get(),
                        ThousandMasksConfig.PEAK_DAMAGE_MEMORY_TICKS.get(),
                        ThousandMasksConfig.PEAK_SAMPLE_OVERKILL_CAP_RATIO.get(),
                        ThousandMasksConfig.ECHO_TARGET_MAX_HP_CAP_RATIO.get(),
                        ThousandMasksConfig.ECHO_FLOOR_B.get(),
                        ThousandMasksConfig.ECHO_FLOOR_A.get(),
                        ThousandMasksConfig.ECHO_FLOOR_S.get(),
                        ThousandMasksConfig.ECHO_FLOOR_SS.get(),
                        ThousandMasksConfig.FINALE_BURST_RATIO.get(),
                        ThousandMasksConfig.FINALE_COOLDOWN_TICKS.get(),
                        ThousandMasksConfig.FINALE_MANA_RESTORE_RATIO.get(),
                        ThousandMasksConfig.FINALE_SOUL_RESTORE_AMOUNT.get(),
                        ThousandMasksConfig.MIN_MELEE_ATTACK_STRENGTH.get(),
                        ThousandMasksConfig.MIN_ARROW_SPEED.get(),
                        ThousandMasksConfig.QUICK_SWAP_NO_WINDUP_ENABLED.get(),
                        ThousandMasksConfig.QUICK_SWAP_MIN_TIER.get(),
                        ThousandMasksConfig.QUICK_SWAP_WINDOW_TICKS.get()
                );
                cachedServerParams = new CachedConfigParams(availableStyles, loaded);
                return loaded;
            } catch (IllegalStateException ignored) {
                return defaults();
            }
        }

        public double bonusForTier(Tier tier) {
            return switch (tier) {
                case NONE -> 0.0D;
                case B -> tierBBonus;
                case A -> tierABonus;
                case S -> tierSBonus;
                case SS -> tierSsBonus;
                case SSS -> tierSssBonus;
            };
        }

        public double echoFloorRatioForTier(Tier tier) {
            return switch (tier) {
                case NONE, SSS -> 0.0D;
                case B -> echoFloorB;
                case A -> echoFloorA;
                case S -> echoFloorS;
                case SS -> echoFloorSs;
            };
        }
    }

    /**
     * 每次有效主动命中推进剧目后的判定结果
     */
    public record HitEvaluation(
            float damageMultiplier,
            boolean fatigued,
            boolean variationTriggered,
            boolean finaleTriggered,
            Tier tierAfterHit,
            float echoFloorTargetDamage,
            float finaleBurstDamage,
            int targetEntityId
    ) {
    }

    /**
     * 单名玩家的千面戏谱运行时状态
     */
    public static final class PlayerData {
        @Nullable
        private CombatStyle currentStyle;
        @Nullable
        private CombatStyle previousStyle;
        @Nullable
        private CombatStyle twoActsAgoStyle;

        private long currentActStartTick = -10000L;
        private long styleEnteredTick = -10000L;
        private long lastActionTick = -10000L;
        private long lastDecayStepTick = -10000L;
        private int sameStyleActs;

        private Tier tier = Tier.NONE;
        private long encoreUntilTick;
        private long finaleReadyTick;

        private int litMaskBits;
        private final int[] litStyleOrder = new int[CombatStyle.VALUES.length];
        private int litCount;

        // 主力原始伤害基准记忆
        private float peakRawDamage;
        private long peakExpireTick;

        // 近战真实满蓄挥砍令牌（AttackEntityEvent 写入，防止饰品被动追伤误推进白刃剧目）
        private long validMeleeSwingTick = -10000L;
        private int validMeleeTargetId = -1;
        // 任意一次近战左键出手刻（含未满蓄），用于区分灵灾镰刀左键附带横扫与右键升天战技
        private long lastMeleeAttackTick = -10000L;

        // 待在 LivingDamageEvent 结算的本次命中追光补正快照
        private long pendingEchoTick = -10000L;
        private int pendingEchoTargetId = -1;
        private float pendingEchoFloorDamage;

        // 变奏移速持续到期 tick
        private long speedBoostUntilTick;
        private double speedBoostAmount;

        // 切招无攻击前摇充能（单次消耗，仅对不同于 currentStyle 的流派生效）
        private boolean quickSwapReady;
        private long quickSwapExpireTick;
        // 刚刚消耗无前摇出手的目标流派令牌（放行 1~5 tick 极速瞬切免受 6 tick 防抖吞伤，仅拦截同帧双伤）
        @Nullable
        private CombatStyle pendingQuickSwapStyle;
        private long pendingQuickSwapUntilTick;

        // 玩家面部当前展示的 3D 戏剧脸谱流派（-1 为素面；保留至卸下或切换流派，避免脱战衰减瞬间切回）
        private int wornMaskStyleOrdinal = -1;
        // 缓存当前佩戴千面戏谱的设置位掩码（用于卸下瞬间仍遵守原饰品的变身/音效开关）
        private int equippedSettingsMask = PlaybookSettings.DEFAULT_MASK;
        // 缓存同一 tick 同一 DamageSource 在 LivingAttack -> LivingHurt 之间的归类结果，避免双次全桥接判定
        private long cachedClassifyTick = Long.MIN_VALUE;
        @Nullable
        private net.minecraft.world.damagesource.DamageSource cachedClassifySource;
        private int cachedClassifyTargetId = -1;
        @Nullable
        private PlaybookStyleResolver.Classification cachedClassifyResult;

        public void cacheClassification(long tick, net.minecraft.world.damagesource.DamageSource source,
                                        int targetId, PlaybookStyleResolver.Classification result) {
            this.cachedClassifyTick = tick;
            this.cachedClassifySource = source;
            this.cachedClassifyTargetId = targetId;
            this.cachedClassifyResult = result;
        }

        @Nullable
        public PlaybookStyleResolver.Classification consumeCachedClassification(
                long tick, net.minecraft.world.damagesource.DamageSource source, int targetId) {
            if (this.cachedClassifyResult != null
                    && this.cachedClassifyTick == tick
                    && this.cachedClassifySource == source
                    && this.cachedClassifyTargetId == targetId) {
                PlaybookStyleResolver.Classification result = this.cachedClassifyResult;
                this.cachedClassifySource = null;
                this.cachedClassifyResult = null;
                return result;
            }
            return null;
        }

        public PlayerData() {
            Arrays.fill(litStyleOrder, -1);
        }

        public void resetAll() {
            currentStyle = null;
            previousStyle = null;
            twoActsAgoStyle = null;
            currentActStartTick = -10000L;
            styleEnteredTick = -10000L;
            lastActionTick = -10000L;
            lastDecayStepTick = -10000L;
            sameStyleActs = 0;
            tier = Tier.NONE;
            encoreUntilTick = 0L;
            litMaskBits = 0;
            Arrays.fill(litStyleOrder, -1);
            litCount = 0;
            peakRawDamage = 0.0F;
            peakExpireTick = 0L;
            validMeleeSwingTick = -10000L;
            validMeleeTargetId = -1;
            lastMeleeAttackTick = -10000L;
            clearPendingEcho();
            speedBoostUntilTick = 0L;
            speedBoostAmount = 0.0D;
            clearQuickSwap();
            clearPendingQuickSwap();
            cachedClassifyTick = Long.MIN_VALUE;
            cachedClassifySource = null;
            cachedClassifyTargetId = -1;
            cachedClassifyResult = null;
        }

        public void recordValidMeleeSwing(long tick, int targetEntityId) {
            this.validMeleeSwingTick = tick;
            this.validMeleeTargetId = targetEntityId;
            this.lastMeleeAttackTick = tick;
        }

        public void recordAnyMeleeAttackTick(long tick) {
            this.lastMeleeAttackTick = tick;
        }

        public boolean isRecentMeleeAttack(long tick) {
            return tick >= this.lastMeleeAttackTick && (tick - this.lastMeleeAttackTick) <= 1L;
        }

        public boolean hasValidMeleeSwing(long tick) {
            return tick >= this.validMeleeSwingTick && (tick - this.validMeleeSwingTick) <= 2L;
        }

        public boolean consumeValidMeleeSwing(long tick, int targetEntityId) {
            if (hasValidMeleeSwing(tick)) {
                this.validMeleeSwingTick = -10000L;
                this.validMeleeTargetId = -1;
                return true;
            }
            return false;
        }

        public void armPendingEcho(long tick, int targetEntityId, float echoFloorDamage) {
            this.pendingEchoTick = tick;
            this.pendingEchoTargetId = targetEntityId;
            this.pendingEchoFloorDamage = echoFloorDamage;
        }

        public float consumePendingEchoFloor(long tick, int targetEntityId) {
            if (this.pendingEchoTick == tick && this.pendingEchoTargetId == targetEntityId) {
                float floor = this.pendingEchoFloorDamage;
                clearPendingEcho();
                return floor;
            }
            return 0.0F;
        }

        public void clearPendingEcho() {
            this.pendingEchoTick = -10000L;
            this.pendingEchoTargetId = -1;
            this.pendingEchoFloorDamage = 0.0F;
        }

        public void armSpeedBoost(long untilTick, double bonus) {
            if (bonus <= 0.0D) {
                return;
            }
            this.speedBoostUntilTick = Math.max(this.speedBoostUntilTick, untilTick);
            this.speedBoostAmount = Math.max(this.speedBoostAmount, bonus);
        }

        public int wornMaskStyleOrdinal() {
            return wornMaskStyleOrdinal;
        }

        public void setWornMaskStyleOrdinal(int styleOrdinal) {
            this.wornMaskStyleOrdinal = styleOrdinal;
        }

        public void resetWornMask() {
            this.wornMaskStyleOrdinal = -1;
        }

        public int equippedSettingsMask() {
            return equippedSettingsMask;
        }

        public void setEquippedSettingsMask(int mask) {
            this.equippedSettingsMask = mask & PlaybookSettings.VALID_MASK;
        }

        public double activeSpeedBoost(long nowTick) {
            if (nowTick < this.speedBoostUntilTick) {
                return this.speedBoostAmount;
            }
            this.speedBoostAmount = 0.0D;
            return 0.0D;
        }

        public void armQuickSwap(long nowTick, Params params) {
            if (params.quickSwapNoWindupEnabled()
                    && params.quickSwapWindowTicks() > 0
                    && this.currentStyle != null
                    && this.tier.ordinal() >= params.quickSwapMinTier().ordinal()) {
                this.quickSwapReady = true;
                this.quickSwapExpireTick = nowTick + params.quickSwapWindowTicks();
            } else {
                clearQuickSwap();
            }
        }

        public boolean isQuickSwapReady(long nowTick) {
            return this.quickSwapReady && this.currentStyle != null && nowTick < this.quickSwapExpireTick;
        }

        public boolean canQuickSwapTo(@Nullable CombatStyle targetStyle, long nowTick) {
            return targetStyle != null && isQuickSwapReady(nowTick) && targetStyle != this.currentStyle;
        }

        public int remainingQuickSwapTicks(long nowTick) {
            if (!isQuickSwapReady(nowTick)) {
                return 0;
            }
            return (int) Math.max(0L, this.quickSwapExpireTick - nowTick);
        }

        public boolean consumeQuickSwap(@Nullable CombatStyle targetStyle, long nowTick) {
            if (!canQuickSwapTo(targetStyle, nowTick)) {
                return false;
            }
            clearQuickSwap();
            this.pendingQuickSwapStyle = targetStyle;
            this.pendingQuickSwapUntilTick = nowTick + 20L;
            return true;
        }

        public boolean isPendingQuickSwapHit(@Nullable CombatStyle incomingStyle, long nowTick) {
            return incomingStyle != null
                    && this.pendingQuickSwapStyle == incomingStyle
                    && nowTick <= this.pendingQuickSwapUntilTick;
        }

        public void clearPendingQuickSwap() {
            this.pendingQuickSwapStyle = null;
            this.pendingQuickSwapUntilTick = 0L;
        }

        public void clearQuickSwap() {
            this.quickSwapReady = false;
            this.quickSwapExpireTick = 0L;
        }

        private void lightMask(CombatStyle style) {
            int bit = style.bit();
            if ((litMaskBits & bit) == 0) {
                litMaskBits |= bit;
                if (litCount < litStyleOrder.length) {
                    litStyleOrder[litCount++] = style.ordinal();
                }
            }
        }

        private void resetMasksKeep(@Nullable CombatStyle keep) {
            litMaskBits = 0;
            Arrays.fill(litStyleOrder, -1);
            litCount = 0;
            if (keep != null) {
                lightMask(keep);
            }
        }

        @Nullable
        public CombatStyle currentStyle() {
            return currentStyle;
        }

        public Tier tier() {
            return tier;
        }

        public int sameStyleActs() {
            return sameStyleActs;
        }

        public int litCount() {
            return litCount;
        }

        public int litMaskBits() {
            return litMaskBits;
        }

        public int litStyleOrdinalAt(int index) {
            if (index < 0 || index >= litCount) {
                return -1;
            }
            return litStyleOrder[index];
        }

        public boolean isEncoreActive(long nowTick) {
            return tier == Tier.SSS && nowTick < encoreUntilTick;
        }

        public int remainingEncoreTicks(long nowTick) {
            if (!isEncoreActive(nowTick)) {
                return 0;
            }
            return (int) Math.max(0L, encoreUntilTick - nowTick);
        }

        public int remainingActWindowTicks(long nowTick, Params params) {
            if (currentStyle == null || isEncoreActive(nowTick)) {
                return 0;
            }
            long elapsed = nowTick - currentActStartTick;
            if (elapsed < 0L || elapsed >= params.actWindowTicks()) {
                return 0;
            }
            return (int) (params.actWindowTicks() - elapsed);
        }

        /**
         * 当前流派踏入【审美疲劳】前剩余的安全耐看度时长（tick）。
         * 满值为 {@code graceSameStyleActs * actWindowTicks}（默认 48 tick = 2.4 秒）。
         */
        public int remainingPatienceTicks(long nowTick, Params params) {
            if (currentStyle == null || isEncoreActive(nowTick) || sameStyleActs > params.graceSameStyleActs()) {
                return 0;
            }
            long elapsedInCurrentAct = Math.max(0L, nowTick - currentActStartTick);
            long usedTicks = (long) (Math.max(1, sameStyleActs) - 1) * params.actWindowTicks() + elapsedInCurrentAct;
            long maxTicks = (long) params.graceSameStyleActs() * params.actWindowTicks();
            return (int) Math.max(0L, maxTicks - usedTicks);
        }

        public float currentPeakRawDamage(long nowTick) {
            if (nowTick >= peakExpireTick) {
                return 0.0F;
            }
            return peakRawDamage;
        }
    }

    private record CachedConfigParams(int availableStyles, Params params) {
    }

    private static final Map<UUID, PlayerData> PLAYER_DATA = new ConcurrentHashMap<>();
    private static final Set<UUID> SERVER_EQUIPPED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> PENDING_REFRESH = ConcurrentHashMap.newKeySet();
    private static volatile boolean anyServerEquipped;
    @Nullable
    private static volatile CachedConfigParams cachedServerParams;
    @Nullable
    private static volatile Params clientParams;

    // 客户端本地玩家切招无前摇状态镜像（由 PlaybookClientDisplay 同步与每 tick 维护，供双端通用 Mixin 无反射读取）
    private static volatile boolean clientLocalEquipped;
    private static volatile int clientLocalCurrentStyleOrdinal = -1;
    private static volatile boolean clientLocalQuickSwapReady;
    private static volatile int clientLocalQuickSwapTicks;

    public static void syncClientLocalQuickSwap(boolean equipped, int currentStyleOrdinal,
                                                boolean quickSwapReady, int quickSwapTicks) {
        clientLocalEquipped = equipped;
        clientLocalCurrentStyleOrdinal = equipped ? currentStyleOrdinal : -1;
        boolean active = equipped && quickSwapReady && quickSwapTicks > 0 && currentStyleOrdinal >= 0;
        clientLocalQuickSwapReady = active;
        clientLocalQuickSwapTicks = active ? quickSwapTicks : 0;
    }

    public static void tickClientLocalQuickSwap() {
        if (clientLocalQuickSwapTicks > 0) {
            clientLocalQuickSwapTicks--;
            if (clientLocalQuickSwapTicks <= 0) {
                clientLocalQuickSwapTicks = 0;
                clientLocalQuickSwapReady = false;
            }
        }
    }

    public static void clearClientLocalQuickSwap() {
        clientLocalEquipped = false;
        clientLocalCurrentStyleOrdinal = -1;
        clientLocalQuickSwapReady = false;
        clientLocalQuickSwapTicks = 0;
    }

    public static boolean isClientLocalQuickSwapReadyFor(@Nullable CombatStyle targetStyle) {
        if (!clientLocalEquipped || !clientLocalQuickSwapReady || clientLocalQuickSwapTicks <= 0 || targetStyle == null) {
            return false;
        }
        int curOrd = clientLocalCurrentStyleOrdinal;
        return curOrd >= 0 && curOrd != targetStyle.ordinal();
    }

    public static boolean consumeClientLocalQuickSwap(@Nullable CombatStyle targetStyle) {
        if (!isClientLocalQuickSwapReadyFor(targetStyle)) {
            return false;
        }
        clientLocalQuickSwapReady = false;
        clientLocalQuickSwapTicks = 0;
        return true;
    }

    public static void invalidateConfigCache() {
        cachedServerParams = null;
    }

    public static void setClientParams(@Nullable Params params) {
        clientParams = params;
    }

    public static Params getClientParams() {
        Params synced = clientParams;
        return synced != null ? synced : Params.fromConfig(CombatStyleAvailability.activeCount());
    }

    public static void clearClientParams() {
        clientParams = null;
    }

    private PlaybookState() {
    }

    public static PlayerData getOrCreate(UUID playerUuid) {
        return PLAYER_DATA.computeIfAbsent(playerUuid, k -> new PlayerData());
    }

    @Nullable
    public static PlayerData getIfPresent(UUID playerUuid) {
        return PLAYER_DATA.get(playerUuid);
    }

    public static void clearPlayer(UUID playerUuid) {
        PLAYER_DATA.remove(playerUuid);
        SERVER_EQUIPPED.remove(playerUuid);
        anyServerEquipped = !SERVER_EQUIPPED.isEmpty();
        PENDING_REFRESH.remove(playerUuid);
    }

    public static void resetCombatState(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        PlayerData data = PLAYER_DATA.get(playerUuid);
        if (data != null) {
            data.resetAll();
        }
    }

    public static void clearAll() {
        PLAYER_DATA.clear();
        SERVER_EQUIPPED.clear();
        anyServerEquipped = false;
        PENDING_REFRESH.clear();
        cachedServerParams = null;
    }

    public static void setServerEquipped(UUID playerUuid, boolean equipped) {
        if (equipped) {
            SERVER_EQUIPPED.add(playerUuid);
            anyServerEquipped = true;
        } else {
            SERVER_EQUIPPED.remove(playerUuid);
            anyServerEquipped = !SERVER_EQUIPPED.isEmpty();
            PlayerData data = PLAYER_DATA.get(playerUuid);
            if (data != null) {
                data.resetAll();
                data.resetWornMask();
                data.setEquippedSettingsMask(PlaybookSettings.DEFAULT_MASK);
            }
        }
    }

    public static boolean hasAnyServerEquipped() {
        return anyServerEquipped;
    }

    public static boolean isServerEquipped(UUID playerUuid) {
        return anyServerEquipped && SERVER_EQUIPPED.contains(playerUuid);
    }

    public static void requestEquipmentRefresh(UUID playerUuid) {
        PENDING_REFRESH.add(playerUuid);
    }

    public static boolean consumeEquipmentRefresh(UUID playerUuid) {
        return !PENDING_REFRESH.isEmpty() && PENDING_REFRESH.remove(playerUuid);
    }

    /**
     * 每 tick 推进返场独奏结束交接与脱战热度衰减。
     *
     * @return 状态是否发生需要立刻向客户端同步的跳变
     */
    public static boolean tick(PlayerData data, long nowTick, Params params) {
        boolean changed = false;

        if (data.peakRawDamage > 0.0F && nowTick >= data.peakExpireTick) {
            data.peakRawDamage = 0.0F;
        }

        // SSS 返场独奏到期：温和回落至 S 阶，重置四幕灯槽
        if (data.tier == Tier.SSS && nowTick >= data.encoreUntilTick) {
            data.tier = Tier.S;
            data.encoreUntilTick = 0L;
            data.sameStyleActs = 1;
            data.currentActStartTick = nowTick;
            data.lastActionTick = nowTick;
            data.lastDecayStepTick = nowTick;
            data.resetMasksKeep(data.currentStyle);
            changed = true;
        }

        // 脱战衰减
        if (data.currentStyle != null && !data.isEncoreActive(nowTick)) {
            long idleTicks = nowTick - data.lastActionTick;
            if (idleTicks >= params.decayIdleTicks()) {
                long sinceLastStep = nowTick - Math.max(data.lastActionTick + params.decayIdleTicks() - params.decayStepTicks(), data.lastDecayStepTick);
                if (sinceLastStep >= params.decayStepTicks()) {
                    data.lastDecayStepTick = nowTick;
                    if (data.tier != Tier.NONE) {
                        data.tier = data.tier.stepDown();
                        changed = true;
                    }
                    if (data.tier == Tier.NONE) {
                        data.resetAll();
                        changed = true;
                    }
                }
            }
        }

        // 切招无前摇超时或阶位跌破配置门槛时主动失效（客户端本地同步递减倒计时，无需自然过期时强制跳变同步）
        if (data.quickSwapReady && (!params.quickSwapNoWindupEnabled()
                || data.currentStyle == null
                || nowTick >= data.quickSwapExpireTick
                || data.tier.ordinal() < params.quickSwapMinTier().ordinal())) {
            data.clearQuickSwap();
        }
        if (data.pendingQuickSwapStyle != null && nowTick > data.pendingQuickSwapUntilTick) {
            data.clearPendingQuickSwap();
        }

        return changed;
    }

    /**
     * 查询被动/派生伤害应继承的当前全局乘区（不推进剧目状态机）。
     */
    public static float currentPassiveMultiplier(PlayerData data, long nowTick, Params params) {
        if (data.isEncoreActive(nowTick)) {
            return (float) (1.0D + params.tierSssBonus());
        }
        if (data.sameStyleActs > params.graceSameStyleActs()) {
            int overstay = data.sameStyleActs - params.graceSameStyleActs();
            return (float) Math.max(params.minFatigueMultiplier(), 1.0D - overstay * params.fatiguePenaltyPerAct());
        }
        return (float) (1.0D + params.bonusForTier(data.tier));
    }

    /**
     * 预判若在当前 tick 以指定流派命中，是否会处于或踏入【审美疲劳】状态。
     */
    public static boolean wouldHitBeFatigued(PlayerData data, CombatStyle incomingStyle, long nowTick, Params params) {
        if (incomingStyle == null || data.currentStyle == null || data.isEncoreActive(nowTick)) {
            return false;
        }
        if (incomingStyle != data.currentStyle) {
            if ((nowTick - data.styleEnteredTick) >= params.minSwitchTicks()
                    || (nowTick > data.styleEnteredTick && data.isPendingQuickSwapHit(incomingStyle, nowTick))) {
                return false;
            }
            return data.sameStyleActs > params.graceSameStyleActs();
        }
        long elapsed = Math.max(0L, nowTick - data.currentActStartTick);
        long projectedActs = data.sameStyleActs + (elapsed / params.actWindowTicks());
        return projectedActs > params.graceSameStyleActs();
    }

    /**
     * 即将发生有效跨流派切换时，在 LivingAttackEvent 阶段预判是否应当破除目标本次无敌帧。
     */
    public static boolean willTriggerVariation(PlayerData data, CombatStyle incomingStyle, long nowTick, Params params) {
        if (incomingStyle == null || data.currentStyle == null) {
            return false;
        }
        if (incomingStyle == data.currentStyle) {
            return false;
        }
        if ((nowTick - data.styleEnteredTick) >= params.minSwitchTicks()) {
            return true;
        }
        return nowTick > data.styleEnteredTick && data.isPendingQuickSwapHit(incomingStyle, nowTick);
    }

    /**
     * 核心：处理一次通过了主动凭证校验的有效流派命中。
     *
     * @param rawPrePlaybookDamage 乘算本饰品倍率之前的原始伤害
     * @param targetMaxHealth      受击目标最大生命值
     */
    public static HitEvaluation onActiveHit(PlayerData data,
                                            CombatStyle style,
                                            float rawPrePlaybookDamage,
                                            float targetMaxHealth,
                                            int targetEntityId,
                                            long nowTick,
                                            Params params) {
        // 先确保已到期的返场独奏按时结算交接
        if (data.tier == Tier.SSS && nowTick >= data.encoreUntilTick) {
            tick(data, nowTick, params);
        }

        data.lastActionTick = nowTick;
        data.lastDecayStepTick = nowTick;

        // 1. 处于 SSS 返场独奏期间：免疫审美疲劳，全流派锁定 SSS 乘区
        if (data.isEncoreActive(nowTick)) {
            boolean passedDebounce = (nowTick - data.styleEnteredTick) >= params.minSwitchTicks()
                    || (nowTick > data.styleEnteredTick && data.isPendingQuickSwapHit(style, nowTick));
            boolean switchedInEncore = data.currentStyle != null
                    && style != data.currentStyle
                    && passedDebounce;
            if (data.currentStyle == null || switchedInEncore) {
                data.twoActsAgoStyle = data.previousStyle;
                data.previousStyle = data.currentStyle;
                data.currentStyle = style;
                data.currentActStartTick = nowTick;
                data.styleEnteredTick = nowTick;
                data.clearPendingQuickSwap();
            }
            recordPeakSample(data, rawPrePlaybookDamage, targetMaxHealth, nowTick, params);
            data.armQuickSwap(nowTick, params);
            float mult = (float) (1.0D + params.tierSssBonus());
            return new HitEvaluation(mult, false, switchedInEncore, false, Tier.SSS, 0.0F, 0.0F, targetEntityId);
        }

        // 2. 起手第一幕（尚未有任何激活流派）
        if (data.currentStyle == null) {
            data.currentStyle = style;
            data.currentActStartTick = nowTick;
            data.styleEnteredTick = nowTick;
            data.sameStyleActs = 1;
            data.lightMask(style);
            recordPeakSample(data, rawPrePlaybookDamage, targetMaxHealth, nowTick, params);
            data.armQuickSwap(nowTick, params);
            float mult = (float) (1.0D + params.bonusForTier(data.tier));
            return new HitEvaluation(mult, false, false, false, data.tier, 0.0F, 0.0F, targetEntityId);
        }

        // 3. 同一流派继续命中
        if (style == data.currentStyle) {
            long elapsed = nowTick - data.currentActStartTick;
            if (elapsed >= params.actWindowTicks()) {
                long extraActs = elapsed / params.actWindowTicks();
                data.currentActStartTick += extraActs * params.actWindowTicks();
                int prevActs = data.sameStyleActs;
                data.sameStyleActs = Math.min(20, data.sameStyleActs + (int) extraActs);

                // 每新增一幕超期赖场，阶位滑落 1 阶
                for (int a = prevActs + 1; a <= data.sameStyleActs; a++) {
                    if (a > params.graceSameStyleActs() && data.tier != Tier.NONE) {
                        data.tier = data.tier.stepDown();
                    }
                }
            }

            if (data.sameStyleActs > params.graceSameStyleActs()) {
                // 审美疲劳下复读不再刷新瞬切窗；若阶位已跌破门槛则立刻失效
                if (data.tier.ordinal() < params.quickSwapMinTier().ordinal()) {
                    data.clearQuickSwap();
                }
                int overstay = data.sameStyleActs - params.graceSameStyleActs();
                float fatigueMult = (float) Math.max(
                        params.minFatigueMultiplier(),
                        1.0D - overstay * params.fatiguePenaltyPerAct()
                );
                return new HitEvaluation(fatigueMult, true, false, false, data.tier, 0.0F, 0.0F, targetEntityId);
            }

            recordPeakSample(data, rawPrePlaybookDamage, targetMaxHealth, nowTick, params);
            data.armQuickSwap(nowTick, params);
            float mult = (float) (1.0D + params.bonusForTier(data.tier));
            return new HitEvaluation(mult, false, false, false, data.tier, 0.0F, 0.0F, targetEntityId);
        }

        // 4. 不同流派命中：若处于极短防抖间隔内（同帧双伤），仅继承当前乘区而不切幕（显式瞬切首招仅防同帧）
        boolean bypassDebounce = nowTick > data.styleEnteredTick && data.isPendingQuickSwapHit(style, nowTick);
        if (!bypassDebounce && (nowTick - data.styleEnteredTick) < params.minSwitchTicks()) {
            float mult = currentPassiveMultiplier(data, nowTick, params);
            boolean fatigued = data.sameStyleActs > params.graceSameStyleActs();
            return new HitEvaluation(mult, fatigued, false, false, data.tier, 0.0F, 0.0F, targetEntityId);
        }

        // 5. 正式触发【千面变奏】切幕！
        data.clearPendingQuickSwap();
        CombatStyle oldPrevious = data.previousStyle;
        CombatStyle oldCurrent = data.currentStyle;
        data.twoActsAgoStyle = oldPrevious;
        data.previousStyle = oldCurrent;
        data.currentStyle = style;
        data.currentActStartTick = nowTick;
        data.styleEnteredTick = nowTick;
        data.sameStyleActs = 1;

        // 先读取切招前的主力峰值（用于计算本次副流派的追光补正保底），再把本次原始伤害也纳入峰值采样
        float priorPeak = data.currentPeakRawDamage(nowTick);
        recordPeakSample(data, rawPrePlaybookDamage, targetMaxHealth, nowTick, params);
        float effectivePeak = Math.max(priorPeak, data.currentPeakRawDamage(nowTick));

        data.lightMask(style);

        // 检查是否集齐所需不重复流派数触发 SSS【终幕返场】
        if (data.litCount >= params.finaleRequiredStyles()) {
            data.tier = Tier.SSS;
            data.encoreUntilTick = nowTick + params.encoreDurationTicks();
            boolean canTriggerFinaleReward = nowTick >= data.finaleReadyTick;
            float finaleBurst = 0.0F;
            if (canTriggerFinaleReward) {
                data.finaleReadyTick = nowTick + params.finaleCooldownTicks();
                finaleBurst = computeClampedDamage(
                        (float) (effectivePeak * params.finaleBurstRatio()),
                        targetMaxHealth,
                        params.echoTargetMaxHpCapRatio()
                );
            }
            float sssMult = (float) (1.0D + params.tierSssBonus());
            data.armQuickSwap(nowTick, params);
            return new HitEvaluation(
                    sssMult, false, true, canTriggerFinaleReward,
                    Tier.SSS, 0.0F, finaleBurst, targetEntityId
            );
        }

        // 未满终幕：按近期三幕流派丰富度推进 B / A / S / SS
        boolean threeDistinctRecent = oldCurrent != null
                && oldPrevious != null
                && style != oldCurrent
                && style != oldPrevious
                && oldCurrent != oldPrevious;

        if (threeDistinctRecent) {
            // 近 3 幕互不重复（三修轮转）：加速升阶，最高可达 SS
            data.tier = switch (data.tier) {
                case NONE, B -> Tier.S;
                case A, S, SS, SSS -> Tier.SS;
            };
        } else {
            // 仅 2 种流派来回交替：封顶于 S 阶（若原先在 SS 则回落至 S）
            data.tier = switch (data.tier) {
                case NONE -> Tier.B;
                case B -> Tier.A;
                case A, S, SS, SSS -> Tier.S;
            };
        }

        data.armQuickSwap(nowTick, params);

        float mult = (float) (1.0D + params.bonusForTier(data.tier));
        float echoFloor = 0.0F;
        if (priorPeak > 0.0F) {
            echoFloor = (float) (priorPeak * params.echoFloorRatioForTier(data.tier));
        }

        return new HitEvaluation(
                mult, false, true, false,
                data.tier, echoFloor, 0.0F, targetEntityId
        );
    }

    /**
     * 计算本次变奏命中在最终结算后需要补足的【追光回响】差额伤害。
     */
    public static float computeSpotlightEchoDamage(float echoFloorTargetDamage,
                                                   float actualDealtDamage,
                                                   float targetMaxHealth,
                                                   Params params) {
        if (echoFloorTargetDamage <= 0.0F) {
            return 0.0F;
        }
        float deficit = echoFloorTargetDamage - Math.max(0.0F, actualDealtDamage);
        if (deficit <= 0.05F) {
            return 0.0F;
        }
        return computeClampedDamage(deficit, targetMaxHealth, params.echoTargetMaxHpCapRatio());
    }

    private static void recordPeakSample(PlayerData data,
                                         float rawPrePlaybookDamage,
                                         float targetMaxHealth,
                                         long nowTick,
                                         Params params) {
        if (rawPrePlaybookDamage <= 0.0F || Float.isNaN(rawPrePlaybookDamage) || Float.isInfinite(rawPrePlaybookDamage)) {
            return;
        }
        float sample = rawPrePlaybookDamage;
        if (targetMaxHealth > 0.0F && !Float.isInfinite(targetMaxHealth)) {
            sample = Math.min(sample, (float) (targetMaxHealth * params.peakSampleOverkillCapRatio()));
        }
        if (nowTick >= data.peakExpireTick || sample >= data.peakRawDamage) {
            data.peakRawDamage = sample;
            data.peakExpireTick = nowTick + params.peakDamageMemoryTicks();
        } else {
            // 仍在有效期内的较低副修采样不覆盖主力高基准，但刷新少许记忆寿命保持连段衔接
            data.peakExpireTick = Math.max(data.peakExpireTick, nowTick + (params.peakDamageMemoryTicks() / 2L));
        }
    }

    private static float computeClampedDamage(float rawAmount, float targetMaxHealth, double maxHpCapRatio) {
        if (rawAmount <= 0.0F || Float.isNaN(rawAmount) || Float.isInfinite(rawAmount)) {
            return 0.0F;
        }
        if (targetMaxHealth > 0.0F && !Float.isInfinite(targetMaxHealth) && maxHpCapRatio > 0.0D) {
            return Math.min(rawAmount, (float) (targetMaxHealth * maxHpCapRatio));
        }
        return rawAmount;
    }
}
