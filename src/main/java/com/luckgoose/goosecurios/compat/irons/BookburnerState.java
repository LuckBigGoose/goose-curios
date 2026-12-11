package com.luckgoose.goosecurios.compat.irons;

import com.luckgoose.goosecurios.config.BookburnerConfig;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 焚书者的舌钉核心状态机与数值计算（纯 Java 实现，支持独立单元测试）。
 */
public final class BookburnerState {

    private static final long CARRIED_COOLDOWN_TTL_TICKS = 1200L;

    public record Params(
            double castTimeBonusStepSeconds,
            double castTimeBonusPerStep,
            double maxCastTimeBonus,
            double castTimeReductionInvertRatio,
            double peakRangeBlocks,
            double pointBlankPeakBonus,
            double maxEffectiveRangeBlocks,
            double edgeMinMultiplier,
            double maxAllowedCooldownReduction,
            double cooldownBorrowStepSeconds,
            double hpCostPerCooldownStep,
            double nonChantedDamagePenalty,
            int maxStackedCooldownTicks
    ) {
        public static Params fromConfig() {
            Params cached = cachedServerParams;
            if (cached != null) {
                return cached;
            }
            try {
                Params loaded = new Params(
                        BookburnerConfig.CAST_TIME_BONUS_STEP_SECONDS.get(),
                        BookburnerConfig.CAST_TIME_BONUS_PER_SECOND.get(),
                        BookburnerConfig.MAX_CAST_TIME_BONUS.get(),
                        BookburnerConfig.CAST_TIME_REDUCTION_INVERT_RATIO.get(),
                        BookburnerConfig.PEAK_RANGE_BLOCKS.get(),
                        BookburnerConfig.POINT_BLANK_PEAK_BONUS.get(),
                        BookburnerConfig.MAX_EFFECTIVE_RANGE_BLOCKS.get(),
                        BookburnerConfig.EDGE_MIN_MULTIPLIER.get(),
                        BookburnerConfig.MAX_ALLOWED_COOLDOWN_REDUCTION.get(),
                        BookburnerConfig.COOLDOWN_BORROW_STEP_SECONDS.get(),
                        BookburnerConfig.HP_COST_PER_COOLDOWN_SECOND.get(),
                        BookburnerConfig.NON_CHANTED_DAMAGE_PENALTY.get(),
                        BookburnerConfig.MAX_STACKED_COOLDOWN_TICKS.get()
                );
                cachedServerParams = loaded;
                return loaded;
            } catch (IllegalStateException ignored) {
                return defaults();
            }
        }

        public static Params defaults() {
            return new Params(
                    1.0D, 0.45D, 2.50D, 1.0D,
                    6.0D, 0.80D, 14.0D, 0.35D,
                    0.0D, 1.0D, 0.10D, 0.60D, 12000
            );
        }
    }

    public record CooldownBorrowOutcome(
            boolean borrowedCooldown,
            int remainingCooldownTicks,
            float hpCost,
            float targetRemainingHealth,
            boolean insufficientHealth
    ) {
        public static final CooldownBorrowOutcome NONE = new CooldownBorrowOutcome(false, 0, 0.0F, 0.0F, false);
    }

    public record DamageEval(
            boolean dissipated,
            double castTimeMultiplier,
            double rangeMultiplier,
            double nonChantedMultiplier,
            double totalMultiplier,
            boolean pointBlankPeak
    ) {
        public static final DamageEval DISSIPATED = new DamageEval(true, 0.0D, 0.0D, 0.0D, 0.0D, false);
    }

    public record CastTimeBonusInfo(double bonusRatio, boolean capped) {
    }

    public record CastSnapshot(int spellLevel, double castTimeReduction) {
    }

    private record CarriedCooldown(int ticks, long recordedGameTime) {
    }

    public static final class PlayerData {
        long lastPointBlankFxTick = Long.MIN_VALUE;
        long lastFizzleFxTick = Long.MIN_VALUE;
        long lastRejectSoundTick = Long.MIN_VALUE;
        /** 最近一次以生命值支付【魔力逆流】的游戏刻（成就：引火自焚） */
        long lastHpBorrowTick = Long.MIN_VALUE;
        final Map<String, CastSnapshot> lastSpellCastSnapshots = new ConcurrentHashMap<>();
        final Map<String, CarriedCooldown> pendingCarriedCooldowns = new ConcurrentHashMap<>();

        public void recordSpellLevel(String spellId, int spellLevel) {
            recordSpellCast(spellId, spellLevel, 1.0D);
        }

        public void recordSpellCast(String spellId, int spellLevel, double castTimeReduction) {
            if (spellId != null && !spellId.isEmpty()) {
                double safeCdr = Double.isFinite(castTimeReduction) ? castTimeReduction : 1.0D;
                lastSpellCastSnapshots.put(spellId, new CastSnapshot(Math.max(1, spellLevel), safeCdr));
            }
        }

        public CastSnapshot getRecordedCastSnapshot(String spellId) {
            return spellId == null ? null : lastSpellCastSnapshots.get(spellId);
        }

        public int getRecordedSpellLevel(String spellId) {
            CastSnapshot snapshot = getRecordedCastSnapshot(spellId);
            return snapshot != null ? snapshot.spellLevel() : 1;
        }

        public void recordCarriedCooldown(String spellId, int remainingTicks, long gameTime) {
            if (spellId == null || spellId.isEmpty() || remainingTicks <= 0) {
                return;
            }
            pendingCarriedCooldowns.compute(spellId, (k, existing) -> {
                int base = (existing != null && gameTime - existing.recordedGameTime() <= CARRIED_COOLDOWN_TTL_TICKS)
                        ? existing.ticks()
                        : 0;
                long sum = (long) base + remainingTicks;
                return new CarriedCooldown((int) Math.min(Integer.MAX_VALUE, sum), gameTime);
            });
        }

        public int consumeCarriedCooldown(String spellId, long gameTime) {
            if (spellId == null || spellId.isEmpty()) {
                return 0;
            }
            CarriedCooldown carried = pendingCarriedCooldowns.remove(spellId);
            if (carried == null || gameTime - carried.recordedGameTime() > CARRIED_COOLDOWN_TTL_TICKS) {
                return 0;
            }
            return Math.max(0, carried.ticks());
        }

        public boolean hasActivePendingCarriedCooldowns(long gameTime) {
            if (pendingCarriedCooldowns.isEmpty()) {
                return false;
            }
            pendingCarriedCooldowns.entrySet().removeIf(
                    e -> gameTime - e.getValue().recordedGameTime() > CARRIED_COOLDOWN_TTL_TICKS);
            return !pendingCarriedCooldowns.isEmpty();
        }

        public boolean hasPendingCarriedCooldowns() {
            return !pendingCarriedCooldowns.isEmpty();
        }

        public boolean tryConsumePointBlankFx(long gameTime, int cooldownTicks) {
            if (lastPointBlankFxTick != Long.MIN_VALUE && gameTime - lastPointBlankFxTick < cooldownTicks) {
                return false;
            }
            lastPointBlankFxTick = gameTime;
            return true;
        }

        public boolean tryConsumeFizzleFx(long gameTime, int cooldownTicks) {
            if (lastFizzleFxTick != Long.MIN_VALUE && gameTime - lastFizzleFxTick < cooldownTicks) {
                return false;
            }
            lastFizzleFxTick = gameTime;
            return true;
        }

        public boolean tryConsumeRejectSound(long gameTime, int cooldownTicks) {
            if (lastRejectSoundTick != Long.MIN_VALUE && gameTime - lastRejectSoundTick < cooldownTicks) {
                return false;
            }
            lastRejectSoundTick = gameTime;
            return true;
        }

        public void recordHpBorrow(long gameTime) {
            lastHpBorrowTick = gameTime;
        }

        public boolean hasRecentHpBorrow(long gameTime, long windowTicks) {
            return lastHpBorrowTick != Long.MIN_VALUE
                    && gameTime >= lastHpBorrowTick
                    && gameTime - lastHpBorrowTick <= windowTicks;
        }

        public void resetTransientOnDeath() {
            pendingCarriedCooldowns.clear();
            lastHpBorrowTick = Long.MIN_VALUE;
            lastPointBlankFxTick = Long.MIN_VALUE;
            lastFizzleFxTick = Long.MIN_VALUE;
            lastRejectSoundTick = Long.MIN_VALUE;
        }
    }

    private static final Map<UUID, Integer> SERVER_EQUIPPED = new ConcurrentHashMap<>();
    private static final Set<UUID> EQUIPMENT_REFRESHES = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, PlayerData> STATES = new ConcurrentHashMap<>();
    private static volatile boolean clientLocalEquipped;
    private static volatile Params cachedServerParams;
    private static volatile Params clientSyncedParams;

    private BookburnerState() {
    }

    public static void invalidateConfigCache() {
        cachedServerParams = null;
    }

    public static void requestEquipmentRefresh(UUID uuid) {
        if (uuid != null) {
            EQUIPMENT_REFRESHES.add(uuid);
        }
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        return uuid != null && !EQUIPMENT_REFRESHES.isEmpty() && EQUIPMENT_REFRESHES.remove(uuid);
    }

    /**
     * 更新服务端佩戴计数。卸下时不清空未消费的 {@code pendingCarriedCooldowns}，防止中途摘下逃避冷却叠加。
     */
    public static void setServerEquippedCount(UUID uuid, int count) {
        if (uuid == null) {
            return;
        }
        if (count <= 0) {
            SERVER_EQUIPPED.remove(uuid);
            PlayerData data = STATES.get(uuid);
            if (data != null && !data.hasPendingCarriedCooldowns()) {
                STATES.remove(uuid);
            }
        } else {
            SERVER_EQUIPPED.put(uuid, count);
        }
    }

    public static boolean isServerEquipped(UUID uuid) {
        return uuid != null && !SERVER_EQUIPPED.isEmpty() && SERVER_EQUIPPED.getOrDefault(uuid, 0) > 0;
    }

    public static boolean hasAnyServerEquipped() {
        return !SERVER_EQUIPPED.isEmpty();
    }

    public static void setClientLocalEquipped(boolean equipped) {
        clientLocalEquipped = equipped;
    }

    public static boolean isClientLocalEquipped() {
        return clientLocalEquipped;
    }

    public static void setClientSyncedParams(Params params) {
        clientSyncedParams = params;
    }

    public static void clearClientSyncedParams() {
        clientSyncedParams = null;
    }

    public static Params getClientParams() {
        Params synced = clientSyncedParams;
        return synced != null ? synced : Params.fromConfig();
    }

    public static PlayerData getOrCreate(UUID uuid) {
        return STATES.computeIfAbsent(uuid, k -> new PlayerData());
    }

    public static PlayerData getIfPresent(UUID uuid) {
        return uuid == null ? null : STATES.get(uuid);
    }

    public static void onPlayerDeath(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) {
            data.resetTransientOnDeath();
            if (!isServerEquipped(uuid)) {
                STATES.remove(uuid);
            }
        }
    }

    public static void clearPlayer(UUID uuid) {
        if (uuid == null) {
            return;
        }
        SERVER_EQUIPPED.remove(uuid);
        EQUIPMENT_REFRESHES.remove(uuid);
        STATES.remove(uuid);
    }

    public static void clearAll() {
        SERVER_EQUIPPED.clear();
        EQUIPMENT_REFRESHES.clear();
        STATES.clear();
        clientLocalEquipped = false;
        cachedServerParams = null;
        clientSyncedParams = null;
    }

    public static void pruneExpiredUnequipped(long gameTime) {
        if (STATES.isEmpty()) {
            return;
        }
        STATES.entrySet().removeIf(entry ->
                !isServerEquipped(entry.getKey())
                        && !entry.getValue().hasActivePendingCarriedCooldowns(gameTime));
    }

    /**
     * 结算【魔力逆流：以命赊法】：每 {@code cooldownBorrowStepSeconds} 秒剩余冷却消耗
     * {@code hpCostPerCooldownStep} 倍最大生命值。当前生命值不足扣除时返回 {@code insufficientHealth = true} 禁止施放。
     */
    public static CooldownBorrowOutcome evaluateCooldownBorrow(int remainingCooldownTicks,
                                                               float currentHealth,
                                                               float maxHealth,
                                                               Params params) {
        if (remainingCooldownTicks <= 0 || maxHealth <= 0.0F) {
            return CooldownBorrowOutcome.NONE;
        }
        double remainingSeconds = remainingCooldownTicks / 20.0D;
        double stepSeconds = Math.max(0.01D, params.cooldownBorrowStepSeconds());
        double units = remainingSeconds / stepSeconds;
        double ratio = Math.max(0.0D, params.hpCostPerCooldownStep());
        double rawCost = units * ratio * maxHealth;
        if (!Double.isFinite(rawCost) || rawCost <= 0.0D) {
            return new CooldownBorrowOutcome(true, remainingCooldownTicks, 0.0F, currentHealth, false);
        }
        float hpCost = (float) Math.min(Float.MAX_VALUE, rawCost);
        if (currentHealth <= hpCost) {
            return new CooldownBorrowOutcome(true, remainingCooldownTicks, hpCost, currentHealth, true);
        }
        return new CooldownBorrowOutcome(true, remainingCooldownTicks, hpCost, Math.max(0.01F, currentHealth - hpCost), false);
    }

    /**
     * 将强行赊法时剩余的冷却时间叠加到本次新触发的冷却上，并施加安全上限防止溢出。
     */
    public static int computeStackedCooldownTicks(int newCooldownTicks, int carriedRemainingTicks, Params params) {
        long total = (long) Math.max(0, newCooldownTicks) + (long) Math.max(0, carriedRemainingTicks);
        int cap = Math.max(20, params.maxStackedCooldownTicks());
        return (int) Math.min(cap, total);
    }

    /**
     * 计算【无声渎神】、【零距殉爆】与【魔力逆流】非吟唱减伤的综合铁魔法倍率：
     * <ul>
     *   <li>仅需吟唱类铁魔法（{@code isChantedLongSpell == true && effectiveCastTimeTicks > 0}）
     *       享受原吟唱时长增伤与贴脸峰值增伤；</li>
     *   <li>非吟唱类铁魔法（瞬发、引导等）不享受任何正面增伤，且受 {@code nonChantedDamagePenalty}（默认 -60%）减伤；</li>
     *   <li>超出最大有效射程（默认 14 格）的铁魔法统一逸散归零。</li>
     * </ul>
     */
    public static DamageEval evaluateSpellDamage(int effectiveCastTimeTicks, boolean isChantedLongSpell,
                                                 double distanceBlocks, Params params) {
        double safeMaxRange = Math.max(0.5D, params.maxEffectiveRangeBlocks());
        double safePeakRange = Math.min(safeMaxRange, Math.max(0.1D, params.peakRangeBlocks()));

        if (distanceBlocks > safeMaxRange) {
            return DamageEval.DISSIPATED;
        }

        if (isChantedLongSpell) {
            double castBonus = evaluateCastTimeBonus(effectiveCastTimeTicks, params).bonusRatio();
            double castMult = 1.0D + castBonus;

            double peakMult = 1.0D + Math.max(0.0D, params.pointBlankPeakBonus());
            boolean isPeak = distanceBlocks <= safePeakRange;
            double rangeMult;
            if (isPeak || safeMaxRange - safePeakRange <= 1.0E-5D) {
                rangeMult = peakMult;
            } else {
                double t = (distanceBlocks - safePeakRange) / (safeMaxRange - safePeakRange);
                t = Math.max(0.0D, Math.min(1.0D, t));
                double edgeMin = Math.max(0.0D, params.edgeMinMultiplier());
                rangeMult = peakMult + (edgeMin - peakMult) * t;
            }
            return new DamageEval(false, castMult, rangeMult, 1.0D, Math.max(0.0D, castMult * rangeMult), isPeak);
        }

        // 非吟唱类铁魔法：不吃吟唱转伤、不吃贴脸增伤，距离倍率封顶 1.0 并随远距衰减，同时施加非吟唱减伤（默认 -60%）
        double edgeMinClamped = Math.max(0.0D, Math.min(1.0D, params.edgeMinMultiplier()));
        double rangeMult;
        if (distanceBlocks <= safePeakRange || safeMaxRange - safePeakRange <= 1.0E-5D) {
            rangeMult = 1.0D;
        } else {
            double t = (distanceBlocks - safePeakRange) / (safeMaxRange - safePeakRange);
            t = Math.max(0.0D, Math.min(1.0D, t));
            rangeMult = 1.0D + (edgeMinClamped - 1.0D) * t;
        }
        double penalty = Math.max(0.0D, Math.min(1.0D, params.nonChantedDamagePenalty()));
        double nonChantedMult = 1.0D - penalty;
        double total = Math.max(0.0D, rangeMult * nonChantedMult);
        return new DamageEval(false, 1.0D, rangeMult, nonChantedMult, total, false);
    }

    /**
     * 计算需吟唱法术按有效吟唱时间（tick）获得的增伤比例，以及是否已触及配置上限。
     */
    public static CastTimeBonusInfo evaluateCastTimeBonus(int effectiveCastTimeTicks, Params params) {
        double seconds = Math.max(0, effectiveCastTimeTicks) / 20.0D;
        double stepSeconds = Math.max(0.01D, params.castTimeBonusStepSeconds());
        double units = seconds / stepSeconds;
        double maxBonus = Math.max(0.0D, params.maxCastTimeBonus());
        double rawBonus = units * Math.max(0.0D, params.castTimeBonusPerStep());
        double castBonus = Math.min(maxBonus, rawBonus);
        boolean capped = maxBonus > 1.0E-5D && rawBonus >= maxBonus - 1.0E-5D;
        return new CastTimeBonusInfo(castBonus, capped);
    }

    /**
     * 将玩家的 {@code irons_spellbooks:cast_time_reduction}（基础值 1.0）逆转为额外延长计入增伤的吟唱时间（tick）。
     */
    public static int computeInvertedCastTimeTicks(int baseCastTicks, double rawCastTimeReductionAttr, Params params) {
        if (baseCastTicks <= 0) {
            return 0;
        }
        double ratio = Math.max(0.0D, params.castTimeReductionInvertRatio());
        double factor = Math.max(0.0D, 1.0D + (rawCastTimeReductionAttr - 1.0D) * ratio);
        return Math.max(0, (int) Math.round(baseCastTicks * factor));
    }

    /**
     * 计算废除常规冷却缩减上限后的有效法术冷却（tick）。
     */
    public static int computeClampedCooldownTicks(int baseCooldownTicks, double rawCdrAttribute,
                                                  double swordMultiplier, Params params) {
        double maxAllowedAttr = 1.0D + Math.max(0.0D, Math.min(1.0D, params.maxAllowedCooldownReduction()));
        double clampedAttr = Math.min(rawCdrAttribute, maxAllowedAttr);
        double softCapped = clampedAttr <= 1.75D
                ? clampedAttr
                : 2.0D + 1.0D / (-16.0D * (clampedAttr - 1.5D));
        double mult = Math.max(0.0D, 2.0D - softCapped) * Math.max(0.0D, swordMultiplier);
        return Math.max(0, (int) (baseCooldownTicks * mult));
    }
}
