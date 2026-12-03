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

    public record Params(
            double castTimeBonusPerSecond,
            double maxCastTimeBonus,
            double castTimeReductionInvertRatio,
            double peakRangeBlocks,
            double pointBlankPeakBonus,
            double maxEffectiveRangeBlocks,
            double edgeMinMultiplier,
            double maxAllowedCooldownReduction,
            int overheatDurationTicks,
            int maxOverheatStacks,
            double baseHpBurnRatio,
            double extraHpBurnPerStack,
            double minFlatHpBurn,
            double shieldConversionRatio,
            int shieldDurationTicks,
            double maxOverloadShield,
            boolean allowLethalOverheat,
            int lethalOverheatMinStacks
    ) {
        public static Params fromConfig() {
            try {
                return new Params(
                        BookburnerConfig.CAST_TIME_BONUS_PER_SECOND.get(),
                        BookburnerConfig.MAX_CAST_TIME_BONUS.get(),
                        BookburnerConfig.CAST_TIME_REDUCTION_INVERT_RATIO.get(),
                        BookburnerConfig.PEAK_RANGE_BLOCKS.get(),
                        BookburnerConfig.POINT_BLANK_PEAK_BONUS.get(),
                        BookburnerConfig.MAX_EFFECTIVE_RANGE_BLOCKS.get(),
                        BookburnerConfig.EDGE_MIN_MULTIPLIER.get(),
                        BookburnerConfig.MAX_ALLOWED_COOLDOWN_REDUCTION.get(),
                        BookburnerConfig.OVERHEAT_DURATION_TICKS.get(),
                        BookburnerConfig.MAX_OVERHEAT_STACKS.get(),
                        BookburnerConfig.BASE_HP_BURN_RATIO.get(),
                        BookburnerConfig.EXTRA_HP_BURN_PER_STACK.get(),
                        BookburnerConfig.MIN_FLAT_HP_BURN.get(),
                        BookburnerConfig.SHIELD_CONVERSION_RATIO.get(),
                        BookburnerConfig.SHIELD_DURATION_TICKS.get(),
                        BookburnerConfig.MAX_OVERLOAD_SHIELD.get(),
                        BookburnerConfig.ALLOW_LETHAL_OVERHEAT.get(),
                        BookburnerConfig.LETHAL_OVERHEAT_MIN_STACKS.get()
                );
            } catch (IllegalStateException ignored) {
                return defaults();
            }
        }

        public static Params defaults() {
            return new Params(
                    0.45D, 2.50D, 1.0D,
                    6.0D, 0.80D, 14.0D, 0.35D,
                    0.0D, 100, 6,
                    0.15D, 0.07D, 1.0D,
                    1.60D, 70, 40.0D,
                    true, 3
            );
        }
    }

    public record CastBackflowOutcome(
            boolean burnedHealth,
            float hpBurned,
            float targetRemainingHealth,
            boolean lethalSelfImmolation,
            float shieldGranted,
            int resultingOverheatStacks
    ) {
    }

    public record DamageEval(
            boolean dissipated,
            double castTimeMultiplier,
            double rangeMultiplier,
            double totalMultiplier,
            boolean pointBlankPeak
    ) {
        public static final DamageEval DISSIPATED = new DamageEval(true, 0.0D, 0.0D, 0.0D, false);
    }

    public record TickResult(
            boolean overheatExpired,
            boolean shieldExpired,
            float shieldToRemoveFromAbsorption
    ) {
    }

    public static final class PlayerData {
        int overheatStacks;
        int overheatTicksRemaining;
        float overloadShield;
        int shieldTicksRemaining;
        float lastMultiplier = 1.0F;
        int bonusHoldTicks;
        final Map<String, Integer> lastSpellCastLevels = new ConcurrentHashMap<>();

        public int overheatStacks() { return overheatStacks; }
        public int overheatTicksRemaining() { return overheatTicksRemaining; }
        public float overloadShield() { return overloadShield; }
        public int shieldTicksRemaining() { return shieldTicksRemaining; }
        public float lastMultiplier() { return lastMultiplier; }
        public int bonusHoldTicks() { return bonusHoldTicks; }

        public void recordDamageFeedback(float multiplier, int holdTicks) {
            this.lastMultiplier = Math.max(0.0F, multiplier);
            this.bonusHoldTicks = Math.max(0, holdTicks);
        }

        public void recordSpellLevel(String spellId, int spellLevel) {
            if (spellId != null && !spellId.isEmpty()) {
                lastSpellCastLevels.put(spellId, Math.max(1, spellLevel));
            }
        }

        public int getRecordedSpellLevel(String spellId) {
            return spellId == null ? 1 : lastSpellCastLevels.getOrDefault(spellId, 1);
        }
    }

    private static final Map<UUID, Integer> SERVER_EQUIPPED = new ConcurrentHashMap<>();
    private static final Set<UUID> EQUIPMENT_REFRESHES = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, PlayerData> STATES = new ConcurrentHashMap<>();
    private static volatile boolean clientLocalEquipped;

    private BookburnerState() {
    }

    public static void requestEquipmentRefresh(UUID uuid) {
        EQUIPMENT_REFRESHES.add(uuid);
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        return EQUIPMENT_REFRESHES.remove(uuid);
    }

    public static void setServerEquippedCount(UUID uuid, int count) {
        if (count <= 0) {
            SERVER_EQUIPPED.remove(uuid);
            STATES.remove(uuid);
        } else {
            SERVER_EQUIPPED.put(uuid, count);
        }
    }

    public static boolean isServerEquipped(UUID uuid) {
        return uuid != null && SERVER_EQUIPPED.getOrDefault(uuid, 0) > 0;
    }

    public static void setClientLocalEquipped(boolean equipped) {
        clientLocalEquipped = equipped;
    }

    public static boolean isClientLocalEquipped() {
        return clientLocalEquipped;
    }

    public static PlayerData getOrCreate(UUID uuid) {
        return STATES.computeIfAbsent(uuid, k -> new PlayerData());
    }

    public static void clearPlayer(UUID uuid) {
        SERVER_EQUIPPED.remove(uuid);
        EQUIPMENT_REFRESHES.remove(uuid);
        STATES.remove(uuid);
    }

    public static void clearAll() {
        SERVER_EQUIPPED.clear();
        EQUIPMENT_REFRESHES.clear();
        STATES.clear();
        clientLocalEquipped = false;
    }

    /**
     * 每 tick 演进奥术过热与短暂过载护盾衰减，并与玩家实际剩余伤害吸收量对齐。
     */
    public static TickResult tick(PlayerData data, float currentAbsorption) {
        if (data.bonusHoldTicks > 0) {
            data.bonusHoldTicks--;
        }
        boolean overheatExpired = false;
        if (data.overheatTicksRemaining > 0) {
            data.overheatTicksRemaining--;
            if (data.overheatTicksRemaining <= 0) {
                data.overheatTicksRemaining = 0;
                if (data.overheatStacks > 0) {
                    data.overheatStacks = 0;
                    overheatExpired = true;
                }
            }
        } else if (data.overheatStacks > 0) {
            data.overheatStacks = 0;
        }

        // 若过载护盾已被怪物伤害消耗一部分，同步下调追踪值
        if (data.overloadShield > currentAbsorption) {
            data.overloadShield = Math.max(0.0F, currentAbsorption);
        }
        if (data.overloadShield <= 0.001F) {
            data.overloadShield = 0.0F;
            data.shieldTicksRemaining = 0;
            return new TickResult(overheatExpired, false, 0.0F);
        }

        if (data.shieldTicksRemaining > 0) {
            data.shieldTicksRemaining--;
            if (data.shieldTicksRemaining <= 0) {
                float remove = data.overloadShield;
                data.overloadShield = 0.0F;
                return new TickResult(overheatExpired, true, remove);
            }
        }
        return new TickResult(overheatExpired, false, 0.0F);
    }

    /**
     * 施放法术时结算【魔力逆流】：
     * <ul>
     *   <li>若当前处于「奥术过热」未消退状态，继续强行施法将按比例燃烧当前生命值并转化为短暂过载护盾</li>
     *   <li>若本次施放的是原本需要读条吟唱的法术（{@code wasOriginallyChanted == true}），叠加并刷新「奥术过热」</li>
     * </ul>
     */
    public static CastBackflowOutcome onSpellCast(PlayerData data, boolean wasOriginallyChanted,
                                                  float currentHealth, Params params) {
        boolean burned = false;
        float hpBurned = 0.0F;
        float targetHealth = currentHealth;
        boolean lethal = false;
        float shieldGranted = 0.0F;

        if (data.overheatStacks > 0 && data.overheatTicksRemaining > 0 && currentHealth > 0.0F) {
            double burnRatio = Math.max(0.0D, params.baseHpBurnRatio()
                    + Math.max(0, data.overheatStacks - 1) * params.extraHpBurnPerStack());
            burnRatio = Math.min(1.0D, burnRatio);
            float desiredBurn = (float) Math.max(params.minFlatHpBurn(), currentHealth * burnRatio);

            if (currentHealth - desiredBurn <= 0.5F) {
                if (params.allowLethalOverheat() && data.overheatStacks >= Math.max(1, params.lethalOverheatMinStacks())) {
                    lethal = true;
                    hpBurned = currentHealth;
                    targetHealth = 0.0F;
                } else {
                    targetHealth = Math.min(currentHealth, 1.0F);
                    hpBurned = Math.max(0.0F, currentHealth - targetHealth);
                }
            } else {
                hpBurned = desiredBurn;
                targetHealth = currentHealth - desiredBurn;
            }

            if (hpBurned > 0.001F || lethal) {
                burned = true;
                if (!lethal && hpBurned > 0.001F && params.shieldConversionRatio() > 0.0D) {
                    float rawShield = (float) (hpBurned * params.shieldConversionRatio());
                    float maxCap = (float) Math.max(1.0D, params.maxOverloadShield());
                    float nextTotal = Math.min(maxCap, data.overloadShield + rawShield);
                    shieldGranted = Math.max(0.0F, nextTotal - data.overloadShield);
                    data.overloadShield = nextTotal;
                    data.shieldTicksRemaining = Math.max(1, params.shieldDurationTicks());
                }
            }
        }

        if (wasOriginallyChanted) {
            int maxStacks = Math.max(1, params.maxOverheatStacks());
            data.overheatStacks = Math.min(maxStacks, data.overheatStacks + 1);
            data.overheatTicksRemaining = Math.max(1, params.overheatDurationTicks());
        }

        return new CastBackflowOutcome(burned, hpBurned, targetHealth, lethal, shieldGranted, data.overheatStacks);
    }

    /**
     * 计算【无声渎神】（原吟唱时长转爆发倍率）与【零距殉爆】（6格内峰值、6~14格衰减、>14格逸散）的综合法术倍率。
     */
    public static DamageEval evaluateSpellDamage(int originalCastTimeTicks, boolean wasChantedType,
                                                 double distanceBlocks, Params params) {
        double safeMaxRange = Math.max(0.5D, params.maxEffectiveRangeBlocks());
        double safePeakRange = Math.min(safeMaxRange, Math.max(0.1D, params.peakRangeBlocks()));

        if (distanceBlocks > safeMaxRange) {
            return DamageEval.DISSIPATED;
        }

        double castBonus = 0.0D;
        if (wasChantedType && originalCastTimeTicks > 0) {
            double seconds = originalCastTimeTicks / 20.0D;
            castBonus = Math.min(Math.max(0.0D, params.maxCastTimeBonus()),
                    seconds * Math.max(0.0D, params.castTimeBonusPerSecond()));
        }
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

        return new DamageEval(false, castMult, rangeMult, Math.max(0.0D, castMult * rangeMult), isPeak);
    }

    /**
     * 将玩家的 {@code irons_spellbooks:cast_time_reduction}（基础值 1.0）逆转为额外延长计入增伤的施法时间（tick）。
     * <p>例如基础吟唱 40 tick（2.0 秒）、玩家拥有 +50% 吟唱缩减（属性值 1.50）且逆转比例为 1.0 时，
     * 计入增伤的有效施法时间提升至 60 tick（3.0 秒），同时读条法术仍保持 0 秒瞬发。</p>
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
     *
     * @param baseCooldownTicks 法术原始冷却（tick）
     * @param rawCdrAttribute   玩家当前的 {@code irons_spellbooks:cooldown_reduction} 属性值（基础为 1.0）
     * @param swordMultiplier   剑施法冷却倍率（非剑施法传 1.0）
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
