package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 焚书者的舌钉配置类（铁之咒语与魔法联动饰品）
 */
public class BookburnerConfig extends BaseGooseConfig {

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
        ForgeConfigSpec.Builder builder = createBuilder("bookburner_tongue_stud");

        addComment(builder,
                "【无声渎神】原吟唱时长换算增伤的计价时间单位（秒），范围：0.05-60.0，推荐：1.0 或 0.1",
                "1.0 表示按每 1 秒计算增伤；设为 0.1 则按每 0.1 秒计算增伤（配合 castTimeBonusPerSecond 调整）");
        CAST_TIME_BONUS_STEP_SECONDS = builder.defineInRange("castTimeBonusStepSeconds", 1.0D, 0.05D, 60.0D);

        addComment(builder,
                "【无声渎神】原本需要吟唱读条的铁魔法强制变为 0 秒瞬发后，每 1 个计价时间单位（castTimeBonusStepSeconds）转化的额外爆发增伤比例，范围：0.0-10.0，推荐：0.35-0.60（步长 1.0 秒时）",
                "默认步长 1.0 秒、比例 0.45 表示原本吟唱 2 秒的法术瞬发时额外获得 +90% 爆发增伤（仅需吟唱类铁魔法生效）");
        CAST_TIME_BONUS_PER_SECOND = builder.defineInRange("castTimeBonusPerSecond", 0.45D, 0.0D, 10.0D);

        addComment(builder,
                "【无声渎神】原吟唱时长转化爆发增伤的最大上限，范围：0.0-20.0，推荐：2.0-3.0",
                "2.50 表示最多通过原吟唱时长获得 +250% 增伤");
        MAX_CAST_TIME_BONUS = builder.defineInRange("maxCastTimeBonus", 2.50D, 0.0D, 20.0D);

        addComment(builder,
                "【无声渎神】法术吟唱缩减属性逆转为延长计入增伤的吟唱时间的比例，范围：0.0-5.0，推荐：1.0",
                "1.0 表示每 +10% 法术吟唱缩减将反向使计入增伤的吟唱时间 +10%，从而转化出更高的爆发增伤");
        CAST_TIME_REDUCTION_INVERT_RATIO = builder.defineInRange("castTimeReductionInvertRatio", 1.0D, 0.0D, 5.0D);

        addComment(builder,
                "【零距殉爆】达到峰值贴脸爆发的距离阈值（格），范围：0.5-64.0，推荐：5.0-7.0",
                "6.0 表示距离目标 6 格以内享受完整峰值贴脸增伤（仅需吟唱类铁魔法生效）");
        PEAK_RANGE_BLOCKS = builder.defineInRange("peakRangeBlocks", 6.0D, 0.5D, 64.0D);

        addComment(builder,
                "【零距殉爆】在峰值贴脸距离内额外获得的独立乘区伤害加成比例（仅需吟唱类铁魔法生效），范围：0.0-10.0，推荐：0.60-1.00",
                "0.80 表示 6 格内贴脸需吟唱铁魔法伤害独立乘算 1.80 倍");
        POINT_BLANK_PEAK_BONUS = builder.defineInRange("pointBlankPeakBonus", 0.80D, 0.0D, 10.0D);

        addComment(builder,
                "【零距殉爆】铁魔法最大有效射程上限（格），超过该距离法术与弹道直接逸散失效，范围：1.0-128.0，推荐：12.0-16.0",
                "峰值距离至最大有效射程之间伤害线性衰减，超出 14 格直接归零逸散");
        MAX_EFFECTIVE_RANGE_BLOCKS = builder.defineInRange("maxEffectiveRangeBlocks", 14.0D, 1.0D, 128.0D);

        addComment(builder,
                "【零距殉爆】在最大有效射程边缘处保留的最低距离伤害倍率，范围：0.0-2.0，推荐：0.25-0.50",
                "0.35 表示在 14 格边缘处距离倍率为 0.35 倍，超过 14 格则完全逸散（0 倍）");
        EDGE_MIN_MULTIPLIER = builder.defineInRange("edgeMinMultiplier", 0.35D, 0.0D, 2.0D);

        addComment(builder,
                "【魔力逆流】允许生效的常规冷却缩减属性上限比例，范围：0.0-1.0，推荐：0.0",
                "0.0 表示彻底废除所有常规冷却缩减收益，强制按法术原始冷却结算");
        MAX_ALLOWED_COOLDOWN_REDUCTION = builder.defineInRange("maxAllowedCooldownReduction", 0.0D, 0.0D, 1.0D);

        addComment(builder,
                "【魔力逆流】强行施放冷却中法术时，剩余冷却换算生命消耗的计价时间单位（秒），范围：0.05-60.0，推荐：1.0 或 0.1",
                "1.0 表示按每 1 秒剩余冷却计费；设为 0.1 则按每 0.1 秒剩余冷却计费（配合 hpCostPerCooldownSecond 调整）");
        COOLDOWN_BORROW_STEP_SECONDS = builder.defineInRange("cooldownBorrowStepSeconds", 1.0D, 0.05D, 60.0D);

        addComment(builder,
                "【魔力逆流】强行施放仍在冷却中的法术时，每 1 个计价时间单位（cooldownBorrowStepSeconds）剩余冷却消耗的自身最大生命值比例，范围：0.0-2.0，推荐：0.10（步长 1.0 秒时）",
                "默认步长 1.0 秒、比例 0.10 表示剩余 3.0 秒冷却时强行施放将消耗 30% 最大生命值，并将该剩余冷却叠加至新冷却；当前生命不足扣除时禁止施放");
        HP_COST_PER_COOLDOWN_SECOND = builder.defineInRange("hpCostPerCooldownSecond", 0.10D, 0.0D, 2.0D);

        addComment(builder,
                "【魔力逆流】所有非吟唱类铁魔法（瞬发、持续引导等）的伤害降低比例，范围：0.0-1.0，推荐：0.60",
                "0.60 表示非吟唱类铁魔法伤害减少 60%（仅造成 40% 伤害），且无法享受吟唱转伤与贴脸增伤");
        NON_CHANTED_DAMAGE_PENALTY = builder.defineInRange("nonChantedDamagePenalty", 0.60D, 0.0D, 1.0D);

        addComment(builder,
                "【魔力逆流】强行赊法叠加剩余冷却后的单法术最大冷却上限（tick），范围：200-72000，推荐：12000",
                "12000 表示最高叠加至 600 秒（10 分钟），防止异常刷法术导致冷却溢出");
        MAX_STACKED_COOLDOWN_TICKS = builder.defineInRange("maxStackedCooldownTicks", 12000, 200, 72000);

        SPEC = build(builder);
    }
}
