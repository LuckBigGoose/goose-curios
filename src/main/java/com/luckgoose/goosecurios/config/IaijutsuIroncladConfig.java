package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 寸鞘·明镜见切（iaijutsu_ironclad）配置类
 */
public class IaijutsuIroncladConfig extends BaseGooseConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue PRESSURE_PER_SECOND;
    public static final ForgeConfigSpec.IntValue GUARD_PRESSURE_GAIN;
    public static final ForgeConfigSpec.IntValue MAX_PRESSURE_STACKS;
    public static final ForgeConfigSpec.DoubleValue SHEATHED_SPEED_PER_STACK;

    public static final ForgeConfigSpec.IntValue RANK_POINTS_PER_SECOND;
    public static final ForgeConfigSpec.IntValue PERFECT_GUARD_RANK_GAIN;
    public static final ForgeConfigSpec.IntValue PRECISE_GUARD_RANK_GAIN;

    public static final ForgeConfigSpec.DoubleValue AGGRO_RADIUS;
    public static final ForgeConfigSpec.IntValue AGGRO_INTERVAL_TICKS;

    public static final ForgeConfigSpec.DoubleValue GUARD_MOVE_SPEED_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue GUARD_FACING_ANGLE_DEGREES;
    public static final ForgeConfigSpec.IntValue PERFECT_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue PRECISE_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue FOLLOW_UP_SAFETY_TICKS;
    public static final ForgeConfigSpec.IntValue EMPTY_RELEASE_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue PERFECT_PARRY_STUN_TICKS;
    public static final ForgeConfigSpec.IntValue SAME_SOURCE_PARRY_MIN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue CONTINUOUS_STREAM_SUPPRESS_TICKS;

    public static final ForgeConfigSpec.DoubleValue PRECISE_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.DoubleValue NORMAL_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.IntValue NORMAL_GUARD_MAX_HITS;

    public static final ForgeConfigSpec.IntValue COUNTER_LEFT_CLICK_WINDOW_TICKS;
    public static final ForgeConfigSpec.DoubleValue PERFECT_DAMAGE_BONUS_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue PRECISE_DAMAGE_BONUS_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue CHAIN_DAMAGE_BONUS_PER_SUCCESS;
    public static final ForgeConfigSpec.IntValue MAX_CHAIN_BONUS_COUNT;
    public static final ForgeConfigSpec.IntValue COUNTER_SA_BUFF_TICKS;

    public static final ForgeConfigSpec.IntValue STAGGER_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue STAGGER_EXTRA_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue UNGUARDED_EXTRA_DAMAGE;

    static {
        ForgeConfigSpec.Builder builder = createBuilder("iaijutsu_ironclad");

        addComment(builder,
                "持刀纳鞘期间每秒获得的剑压层数，范围：0.0-20.0，推荐：1.0");
        PRESSURE_PER_SECOND = builder.defineInRange("pressurePerSecond", 1.0D, 0.0D, 20.0D);

        addComment(builder,
                "达成完美或精准格挡时额外获得的剑压层数，范围：0-10，推荐：1");
        GUARD_PRESSURE_GAIN = builder.defineInRange("guardPressureGain", 1, 0, 10);

        addComment(builder,
                "剑压最大层数上限，范围：1-30，推荐：5");
        MAX_PRESSURE_STACKS = builder.defineInRange("maxPressureStacks", 5, 1, 30);

        addComment(builder,
                "每层剑压提供的纳刀移动速度加成比例，范围：0.0-2.0，推荐：0.10",
                "0.10 表示每层剑压提高 10% 移速");
        SHEATHED_SPEED_PER_STACK = builder.defineInRange("sheathedSpeedPerStack", 0.10D, 0.0D, 2.0D);

        addComment(builder,
                "纳刀期间每秒自动提升的拔刀剑连击评分点数，范围：0-3000，推荐：150",
                "拔刀剑每 300 点为一阶评分，纳刀期间锁定评分不衰减并持续升至 SSS");
        RANK_POINTS_PER_SECOND = builder.defineInRange("rankPointsPerSecond", 150, 0, 3000);

        addComment(builder,
                "达成完美格挡时立即增加的连击评分点数，范围：0-3000，推荐：300");
        PERFECT_GUARD_RANK_GAIN = builder.defineInRange("perfectGuardRankGain", 300, 0, 3000);

        addComment(builder,
                "达成精准格挡时立即增加的连击评分点数，范围：0-3000，推荐：150");
        PRECISE_GUARD_RANK_GAIN = builder.defineInRange("preciseGuardRankGain", 150, 0, 3000);

        addComment(builder,
                "手持拔刀剑时持续吸引周围敌对生物仇恨的半径（格），范围：0.0-64.0，推荐：16.0");
        AGGRO_RADIUS = builder.defineInRange("aggroRadius", 16.0D, 0.0D, 64.0D);

        addComment(builder,
                "吸引周围敌对生物仇恨的检测间隔（tick），范围：2-200，推荐：10");
        AGGRO_INTERVAL_TICKS = builder.defineInRange("aggroIntervalTicks", 10, 2, 200);

        addComment(builder,
                "按住右键架刀招架期间的移速倍率，范围：0.10-1.00，推荐：0.55");
        GUARD_MOVE_SPEED_MULTIPLIER = builder.defineInRange("guardMoveSpeedMultiplier", 0.55D, 0.10D, 1.00D);

        addComment(builder,
                "正面可招架扇区总角度（度），范围：60.0-360.0，推荐：180.0");
        GUARD_FACING_ANGLE_DEGREES = builder.defineInRange("guardFacingAngleDegrees", 180.0D, 60.0D, 360.0D);

        addComment(builder,
                "【完美格挡】判定窗口（前 X 秒对应的 tick 数），范围：1-40，推荐：5",
                "5 表示举刀前 0.25 秒内为完美格挡（免除伤害、弹反投射物、左键释放完美 SA）");
        PERFECT_WINDOW_TICKS = builder.defineInRange("perfectWindowTicks", 5, 1, 40);

        addComment(builder,
                "【精准格挡】结束时间（Y 秒对应的 tick 数，需大于 perfectWindowTicks），范围：2-80，推荐：12",
                "12 表示 0.25 ~ 0.6 秒为精准格挡（减免 75% 伤害、左键释放 SA），0.6 秒后转为普通格挡");
        PRECISE_WINDOW_TICKS = builder.defineInRange("preciseWindowTicks", 12, 2, 80);

        addComment(builder,
                "完美或精准格挡成功后的多段连击自动招架保护时长（tick），范围：0-40，推荐：5");
        FOLLOW_UP_SAFETY_TICKS = builder.defineInRange("followUpSafetyTicks", 5, 0, 40);

        addComment(builder,
                "空架抬刀充能冷却（tick，起手预置、松手后开始倒计时），范围：0-60，推荐：10",
                "10 表示空架或普通格挡松手后 0.5 秒内不可再次举刀（完美或精准格挡成功时立即清零冷却）");
        EMPTY_RELEASE_COOLDOWN_TICKS = builder.defineInRange("emptyReleaseCooldownTicks", 10, 0, 60);

        addComment(builder,
                "完美格挡弹开近战攻击者后施加的硬直/失衡时长（tick），范围：0-100，推荐：25",
                "25 表示震晕普通近战目标 1.25 秒（期间无法移动与发起近战攻击，Boss 默认免疫；设为 0 关闭）");
        PERFECT_PARRY_STUN_TICKS = builder.defineInRange("perfectParryStunTicks", 25, 0, 100);

        addComment(builder,
                "同一攻击源两次触发完美/精准格挡之间的最短间隔（tick），范围：0-40，推荐：8",
                "8 表示同一目标 0.40 秒内的极速连击不会重复刷出完美/精准格挡（不影响 0.5 秒及以上的常规连招弹刀）");
        SAME_SOURCE_PARRY_MIN_INTERVAL_TICKS = builder.defineInRange("sameSourceParryMinIntervalTicks", 8, 0, 40);

        addComment(builder,
                "识别为同源高频持续伤害流（0.6 秒内不同 tick 连续命中 >= 3 次）后的降级压制时长（tick），范围：0-100，推荐：20",
                "压制期内同一高频源的后续命中将强制降级为普通格挡，防止站撸激光/荆棘/接触伤触发无限完美；设为 0 关闭");
        CONTINUOUS_STREAM_SUPPRESS_TICKS = builder.defineInRange("continuousStreamSuppressTicks", 20, 0, 100);

        addComment(builder,
                "【精准格挡】减免的伤害比例，范围：0.0-1.0，推荐：0.75");
        PRECISE_DAMAGE_REDUCTION = builder.defineInRange("preciseDamageReduction", 0.75D, 0.0D, 1.0D);

        addComment(builder,
                "【普通格挡】减免的伤害比例，范围：0.0-1.0，推荐：0.50");
        NORMAL_DAMAGE_REDUCTION = builder.defineInRange("normalDamageReduction", 0.50D, 0.0D, 1.0D);

        addComment(builder,
                "单次普通格挡期间累计承受多少次正面攻击后破防失衡（N 次），范围：1-20，推荐：3",
                "松手重新架刀可重置当次计数；一旦累计满 N 次则破防清空剑压并进入失衡状态");
        NORMAL_GUARD_MAX_HITS = builder.defineInRange("normalGuardMaxHits", 3, 1, 20);

        addComment(builder,
                "达成完美或精准格挡后，左键发动反击的有效持续时长（tick），范围：10-200，推荐：60",
                "60 表示 3.0 秒内可按左键消耗全部剑压发动反击");
        COUNTER_LEFT_CLICK_WINDOW_TICKS = builder.defineInRange("counterLeftClickWindowTicks", 60, 10, 200);

        addComment(builder,
                "完美格挡反击时，每层剑压提高的本次伤害比例，范围：0.0-20.0，推荐：1.00",
                "1.00 表示每层剑压使伤害提高 100%（例如 5 层为 1 + 5 * 100% = 6.0 倍）");
        PERFECT_DAMAGE_BONUS_PER_STACK = builder.defineInRange("perfectDamageBonusPerStack", 1.00D, 0.0D, 20.0D);

        addComment(builder,
                "精准格挡反击时，每层剑压提高的本次伤害比例，范围：0.0-20.0，推荐：0.50",
                "0.50 表示每层剑压使伤害提高 50%（例如 5 层为 1 + 5 * 50% = 3.5 倍）");
        PRECISE_DAMAGE_BONUS_PER_STACK = builder.defineInRange("preciseDamageBonusPerStack", 0.50D, 0.0D, 20.0D);

        addComment(builder,
                "反击有效期内再次右键达成完美或精准格挡时，每次使下次反击伤害提高的独立乘区比例，范围：0.0-10.0，推荐：1.00",
                "1.00 表示每次续防成功独立提高 100%（续防 1 次 ×2，续防 2 次 ×3……失手或落入普通格挡则清空）");
        CHAIN_DAMAGE_BONUS_PER_SUCCESS = builder.defineInRange("chainDamageBonusPerSuccess", 1.00D, 0.0D, 10.0D);

        addComment(builder,
                "连续续防加成的最大叠加次数上限，范围：0-20，推荐：10");
        MAX_CHAIN_BONUS_COUNT = builder.defineInRange("maxChainBonusCount", 10, 0, 20);

        addComment(builder,
                "按下左键释放反击 SA 后，该记剑技多段伤害享受加成的持续时长（tick），范围：10-200，推荐：50");
        COUNTER_SA_BUFF_TICKS = builder.defineInRange("counterSaBuffTicks", 50, 10, 200);

        addComment(builder,
                "普通格挡破防后进入【失衡】状态的持续时长（tick），范围：1-200，推荐：40",
                "40 表示失衡持续 2.0 秒，期间无法格挡");
        STAGGER_DURATION_TICKS = builder.defineInRange("staggerDurationTicks", 40, 1, 200);

        addComment(builder,
                "【失衡】状态期间承受伤害提高的比例，范围：0.0-20.0，推荐：2.00",
                "2.00 表示承受伤害提高 200%（即承受 3.0 倍伤害）");
        STAGGER_EXTRA_DAMAGE = builder.defineInRange("staggerExtraDamage", 2.00D, 0.0D, 20.0D);

        addComment(builder,
                "持刀未格挡或架刀期间被从背后击中时，承受伤害提高的比例，范围：0.0-10.0，推荐：0.30",
                "0.30 表示承受伤害提高 30%");
        UNGUARDED_EXTRA_DAMAGE = builder.defineInRange("unguardedExtraDamage", 0.30D, 0.0D, 10.0D);

        SPEC = build(builder);
    }
}
