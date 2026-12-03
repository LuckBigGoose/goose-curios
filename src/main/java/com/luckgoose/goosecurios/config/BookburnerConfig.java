package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 焚书者的舌钉配置类（铁之咒语与魔法联动饰品）
 */
public class BookburnerConfig extends BaseGooseConfig {

    public static final ForgeConfigSpec SPEC;

    // 【无声渎神】零吟唱瞬发 & 吟唱缩减逆转为增伤时长 & 施法时间转爆发倍率
    public static final ForgeConfigSpec.DoubleValue CAST_TIME_BONUS_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue MAX_CAST_TIME_BONUS;
    public static final ForgeConfigSpec.DoubleValue CAST_TIME_REDUCTION_INVERT_RATIO;

    // 【零距殉爆】贴脸增伤与超距逸散
    public static final ForgeConfigSpec.DoubleValue PEAK_RANGE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue POINT_BLANK_PEAK_BONUS;
    public static final ForgeConfigSpec.DoubleValue MAX_EFFECTIVE_RANGE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue EDGE_MIN_MULTIPLIER;

    // 【魔力逆流】废除冷却缩减上限 + 奥术过热燃血护盾
    public static final ForgeConfigSpec.DoubleValue MAX_ALLOWED_COOLDOWN_REDUCTION;
    public static final ForgeConfigSpec.IntValue OVERHEAT_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue MAX_OVERHEAT_STACKS;
    public static final ForgeConfigSpec.DoubleValue BASE_HP_BURN_RATIO;
    public static final ForgeConfigSpec.DoubleValue EXTRA_HP_BURN_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue MIN_FLAT_HP_BURN;
    public static final ForgeConfigSpec.DoubleValue SHIELD_CONVERSION_RATIO;
    public static final ForgeConfigSpec.IntValue SHIELD_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue MAX_OVERLOAD_SHIELD;
    public static final ForgeConfigSpec.BooleanValue ALLOW_LETHAL_OVERHEAT;
    public static final ForgeConfigSpec.IntValue LETHAL_OVERHEAT_MIN_STACKS;

    static {
        ForgeConfigSpec.Builder builder = createBuilder("bookburner_tongue_stud");

        addComment(builder,
                "【无声渎神】原本需要读条的铁魔法强制变为 0 秒瞬发后，每 1 秒原吟唱时长转化的额外爆发增伤比例，范围：0.0-10.0，推荐：0.35-0.60",
                "0.45 表示原本吟唱 2 秒的法术瞬发时额外获得 +90% 爆发增伤");
        CAST_TIME_BONUS_PER_SECOND = builder.defineInRange("castTimeBonusPerSecond", 0.45D, 0.0D, 10.0D);

        addComment(builder,
                "【无声渎神】原施法时长转化爆发增伤的最大上限，范围：0.0-20.0，推荐：2.0-3.0",
                "2.50 表示最多通过原施法时长获得 +250% 增伤");
        MAX_CAST_TIME_BONUS = builder.defineInRange("maxCastTimeBonus", 2.50D, 0.0D, 20.0D);

        addComment(builder,
                "【无声渎神】法术吟唱缩减属性逆转为延长施法时间的比例，范围：0.0-5.0，推荐：1.0",
                "1.0 表示每 +10% 法术吟唱缩减将反向使计入增伤的施法时间 +10%，从而转化出更高的爆发增伤");
        CAST_TIME_REDUCTION_INVERT_RATIO = builder.defineInRange("castTimeReductionInvertRatio", 1.0D, 0.0D, 5.0D);

        addComment(builder,
                "【零距殉爆】达到峰值贴脸爆发的距离阈值（格），范围：0.5-64.0，推荐：5.0-7.0",
                "6.0 表示距离目标 6 格以内享受完整峰值贴脸增伤");
        PEAK_RANGE_BLOCKS = builder.defineInRange("peakRangeBlocks", 6.0D, 0.5D, 64.0D);

        addComment(builder,
                "【零距殉爆】在峰值贴脸距离内额外获得的独立乘区伤害加成比例，范围：0.0-10.0，推荐：0.60-1.00",
                "0.80 表示 6 格内贴脸法术伤害独立乘算 1.80 倍");
        POINT_BLANK_PEAK_BONUS = builder.defineInRange("pointBlankPeakBonus", 0.80D, 0.0D, 10.0D);

        addComment(builder,
                "【零距殉爆】法术最大有效射程上限（格），超过该距离法术与弹道直接逸散失效，范围：1.0-128.0，推荐：12.0-16.0",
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
                "【魔力逆流】每次瞬发原长读条法术后叠加「奥术过热」的持续消退时间（tick），范围：10-1200，推荐：80-120",
                "100 表示过热持续 5.0 秒未继续施放读条法术方可自然消退（20 tick = 1 秒）");
        OVERHEAT_DURATION_TICKS = builder.defineInRange("overheatDurationTicks", 100, 10, 1200);

        addComment(builder,
                "【魔力逆流】「奥术过热」最大叠加层数上限，范围：1-30，推荐：5-8");
        MAX_OVERHEAT_STACKS = builder.defineInRange("maxOverheatStacks", 6, 1, 30);

        addComment(builder,
                "【魔力逆流】处于 1 层过热时继续强行施法，燃烧自身当前生命值的基础比例，范围：0.0-1.0，推荐：0.12-0.20",
                "0.15 表示 1 层过热下强行施法燃烧当前生命值的 15%");
        BASE_HP_BURN_RATIO = builder.defineInRange("baseHpBurnRatio", 0.15D, 0.0D, 1.0D);

        addComment(builder,
                "【魔力逆流】每额外多 1 层奥术过热，强行施法时追加燃烧当前生命值的比例，范围：0.0-1.0，推荐：0.05-0.10",
                "0.07 表示每多 1 层过热额外多烧 7% 当前生命值");
        EXTRA_HP_BURN_PER_STACK = builder.defineInRange("extraHpBurnPerStack", 0.07D, 0.0D, 1.0D);

        addComment(builder,
                "【魔力逆流】过热强行施法时的最低保底燃血点数，范围：0.0-100.0，推荐：1.0-2.0",
                "1.0 表示每次过热强行施法至少燃烧 1 点生命值（半颗心），防止残血无消耗刷盾");
        MIN_FLAT_HP_BURN = builder.defineInRange("minFlatHpBurn", 1.0D, 0.0D, 100.0D);

        addComment(builder,
                "【魔力逆流】燃烧的生命值转化为短暂过载护盾的倍率，范围：0.0-10.0，推荐：1.40-2.00",
                "1.60 表示每燃烧 1 点生命值转化为 1.6 点短暂过载护盾");
        SHIELD_CONVERSION_RATIO = builder.defineInRange("shieldConversionRatio", 1.60D, 0.0D, 10.0D);

        addComment(builder,
                "【魔力逆流】短暂过载护盾的存续时长（tick），到期后未消耗的过载护盾自动消散，范围：10-600，推荐：60-90",
                "70 表示过载护盾持续 3.5 秒（20 tick = 1 秒）");
        SHIELD_DURATION_TICKS = builder.defineInRange("shieldDurationTicks", 70, 10, 600);

        addComment(builder,
                "【魔力逆流】短暂过载护盾可叠加的最大数值上限，范围：1.0-500.0，推荐：30.0-60.0");
        MAX_OVERLOAD_SHIELD = builder.defineInRange("maxOverloadShield", 40.0D, 1.0D, 500.0D);

        addComment(builder,
                "【魔力逆流】残血高过热下继续强行施法是否允许直接触发致命【过热自焚】，默认：true");
        ALLOW_LETHAL_OVERHEAT = builder.define("allowLethalOverheat", true);

        addComment(builder,
                "【魔力逆流】残血强行施法触发致命【过热自焚】所需的最低过热层数，范围：1-30，推荐：3-4",
                "低于该层数时燃血最低保留 1 点生命值；达到该层数且生命不足支付燃血时直接自焚身亡");
        LETHAL_OVERHEAT_MIN_STACKS = builder.defineInRange("lethalOverheatMinStacks", 3, 1, 30);

        SPEC = build(builder);
    }
}
