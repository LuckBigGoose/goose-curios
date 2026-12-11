package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 焚书者的舌钉配置类（铁之咒语与魔法联动饰品）
 */
public class BookburnerConfig {

    public static final ForgeConfigSpec SPEC;

    // 【无声渎神】零吟唱瞬发 & 吟唱缩减逆转为增伤时长 & 施法时间转爆发倍率（仅需吟唱的铁魔法）
    public static final ForgeConfigSpec.DoubleValue CAST_TIME_BONUS_STEP_SECONDS;
    public static final ForgeConfigSpec.DoubleValue CAST_TIME_BONUS_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue MAX_CAST_TIME_BONUS;
    public static final ForgeConfigSpec.DoubleValue CAST_TIME_REDUCTION_INVERT_RATIO;

    // 【零距殉爆】贴脸增伤（仅需吟唱的铁魔法）与超距衰减/逸散
    public static final ForgeConfigSpec.DoubleValue PEAK_RANGE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue POINT_BLANK_PEAK_BONUS;
    public static final ForgeConfigSpec.DoubleValue MAX_EFFECTIVE_RANGE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue EDGE_MIN_MULTIPLIER;

    // 【魔力逆流】逆转时序，以命赊法
    public static final ForgeConfigSpec.DoubleValue MAX_ALLOWED_COOLDOWN_REDUCTION;
    public static final ForgeConfigSpec.DoubleValue COOLDOWN_BORROW_STEP_SECONDS;
    public static final ForgeConfigSpec.DoubleValue HP_COST_PER_COOLDOWN_SECOND;
    public static final ForgeConfigSpec.DoubleValue NON_CHANTED_DAMAGE_PENALTY;
    public static final ForgeConfigSpec.IntValue MAX_STACKED_COOLDOWN_TICKS;

    static {
        ForgeConfigSpec.Builder builder = ConfigUtil.builder("bookburner_tongue_stud");

        builder.comment(
                "【无声渎神】原吟唱时长换算增伤的计价时间单位（秒），范围：0.05-60.0，推荐：1.0 或 0.1");
        CAST_TIME_BONUS_STEP_SECONDS = builder.defineInRange("castTimeBonusStepSeconds", 1.0D, 0.05D, 60.0D);

        builder.comment("【无声渎神】原本需要吟唱读条的铁魔法强制变为 0 秒瞬发后，每 1 个计价时间单位转化的额外爆发增伤比例");
        CAST_TIME_BONUS_PER_SECOND = builder.defineInRange("castTimeBonusPerSecond", 0.45D, 0.0D, 10.0D);

        builder.comment("【无声渎神】原吟唱时长转化爆发增伤的最大上限，范围：0.0-20.0");
        MAX_CAST_TIME_BONUS = builder.defineInRange("maxCastTimeBonus", 2.50D, 0.0D, 20.0D);

        builder.comment("【无声渎神】法术吟唱缩减属性逆转为延长计入增伤的吟唱时间的比例，范围：0.0-5.0");
        CAST_TIME_REDUCTION_INVERT_RATIO = builder.defineInRange("castTimeReductionInvertRatio", 1.0D, 0.0D, 5.0D);

        builder.comment("【零距殉爆】达到峰值贴脸爆发的距离阈值（格），范围：0.5-64.0");
        PEAK_RANGE_BLOCKS = builder.defineInRange("peakRangeBlocks", 6.0D, 0.5D, 64.0D);

        builder.comment("【零距殉爆】在峰值贴脸距离内额外获得的独立乘区伤害加成比例，范围：0.0-10.0");
        POINT_BLANK_PEAK_BONUS = builder.defineInRange("pointBlankPeakBonus", 0.80D, 0.0D, 10.0D);

        builder.comment("【零距殉爆】铁魔法最大有效射程上限（格），超出该距离法术逸散失效，范围：1.0-128.0");
        MAX_EFFECTIVE_RANGE_BLOCKS = builder.defineInRange("maxEffectiveRangeBlocks", 14.0D, 1.0D, 128.0D);

        builder.comment("【零距殉爆】在最大有效射程边缘处保留的最低距离伤害倍率，范围：0.0-2.0");
        EDGE_MIN_MULTIPLIER = builder.defineInRange("edgeMinMultiplier", 0.35D, 0.0D, 2.0D);

        builder.comment("【魔力逆流】允许生效的常规冷却缩减属性上限比例，范围：0.0-1.0");
        MAX_ALLOWED_COOLDOWN_REDUCTION = builder.defineInRange("maxAllowedCooldownReduction", 0.0D, 0.0D, 1.0D);

        builder.comment("【魔力逆流】强行施放冷却中法术时，剩余冷却换算生命消耗的计价时间单位（秒），范围：0.05-60.0");
        COOLDOWN_BORROW_STEP_SECONDS = builder.defineInRange("cooldownBorrowStepSeconds", 1.0D, 0.05D, 60.0D);

        builder.comment("【魔力逆流】强行施放冷却中法术时，每 1 个计价时间单位消耗的自身最大生命值比例，范围：0.0-2.0");
        HP_COST_PER_COOLDOWN_SECOND = builder.defineInRange("hpCostPerCooldownSecond", 0.10D, 0.0D, 2.0D);

        builder.comment("【魔力逆流】所有非吟唱类铁魔法的伤害降低比例，范围：0.0-1.0");
        NON_CHANTED_DAMAGE_PENALTY = builder.defineInRange("nonChantedDamagePenalty", 0.60D, 0.0D, 1.0D);

        builder.comment("【魔力逆流】强行赊法叠加剩余冷却后的单法术最大冷却上限（tick），范围：200-72000");
        MAX_STACKED_COOLDOWN_TICKS = builder.defineInRange("maxStackedCooldownTicks", 12000, 200, 72000);

        SPEC = ConfigUtil.build(builder);
    }
}
