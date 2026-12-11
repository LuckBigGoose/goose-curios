package com.luckgoose.goosecurios.config;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 寸鞘·明镜见切（iaijutsu_ironclad）配置类
 */
public class IaijutsuIroncladConfig extends BaseGooseConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue PRESSURE_PER_SECOND;
    public static final ForgeConfigSpec.IntValue AUTO_PRESSURE_MAX_STACKS;
    public static final ForgeConfigSpec.IntValue GUARD_PRESSURE_GAIN;
    public static final ForgeConfigSpec.IntValue MAX_PRESSURE_STACKS;
    public static final ForgeConfigSpec.IntValue NATURAL_PRECISE_WINDOW_STEP_STACKS;
    public static final ForgeConfigSpec.IntValue NATURAL_PRECISE_WINDOW_BONUS_TICKS;
    public static final ForgeConfigSpec.IntValue EXTRA_PERFECT_WINDOW_STEP_STACKS;
    public static final ForgeConfigSpec.IntValue EXTRA_PERFECT_WINDOW_BONUS_TICKS;
    public static final ForgeConfigSpec.DoubleValue UNGUARDED_PRESSURE_DAMAGE_REDUCTION_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue SHEATHED_SPEED_PER_STACK;

    public static final ForgeConfigSpec.IntValue RANK_POINTS_PER_SECOND;
    public static final ForgeConfigSpec.IntValue PERFECT_GUARD_RANK_HOLD_TICKS;
    public static final ForgeConfigSpec.IntValue PRECISE_GUARD_RANK_HOLD_TICKS;

    public static final ForgeConfigSpec.DoubleValue AGGRO_RADIUS;
    public static final ForgeConfigSpec.IntValue AGGRO_INTERVAL_TICKS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> AGGRO_BLACKLIST;

    public static final ForgeConfigSpec.DoubleValue GUARD_MOVE_SPEED_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue GUARD_FACING_ANGLE_DEGREES;
    public static final ForgeConfigSpec.IntValue PERFECT_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue PRECISE_WINDOW_TICKS;
    public static final ForgeConfigSpec.BooleanValue PERFECT_GUARD_CLEARS_HARMFUL_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue PRECISE_GUARD_BLOCKS_ON_HIT_HARMFUL_EFFECTS;
    public static final ForgeConfigSpec.IntValue FOLLOW_UP_SAFETY_TICKS;
    public static final ForgeConfigSpec.IntValue EMPTY_RELEASE_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue PERFECT_PARRY_STUN_TICKS;
    public static final ForgeConfigSpec.IntValue PRECISE_PARRY_STUN_TICKS;
    public static final ForgeConfigSpec.IntValue SAME_SOURCE_PARRY_MIN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue CONTINUOUS_STREAM_SUPPRESS_TICKS;

    public static final ForgeConfigSpec.DoubleValue PRECISE_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.DoubleValue NORMAL_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.IntValue NORMAL_GUARD_MAX_HITS;

    public static final ForgeConfigSpec.IntValue COUNTER_LEFT_CLICK_WINDOW_TICKS;
    public static final ForgeConfigSpec.DoubleValue PERFECT_DAMAGE_BONUS_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue PRECISE_DAMAGE_BONUS_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue PERFECT_COUNTER_SA_SPEED_BONUS;
    public static final ForgeConfigSpec.DoubleValue PRECISE_COUNTER_SA_SPEED_BONUS;
    public static final ForgeConfigSpec.DoubleValue CHAIN_DAMAGE_BONUS_PER_SUCCESS;
    public static final ForgeConfigSpec.IntValue MAX_CHAIN_BONUS_COUNT;
    public static final ForgeConfigSpec.IntValue COUNTER_SA_BUFF_TICKS;

    public static final ForgeConfigSpec.IntValue STAGGER_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue STAGGER_EXTRA_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue UNGUARDED_EXTRA_DAMAGE;

    // 反击 SA 穿透配置
    public static final ForgeConfigSpec.BooleanValue COUNTER_PENETRATION_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PRECISE_COUNTER_PENETRATION_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PRECISE_COUNTER_FULL_PENETRATION;
    public static final ForgeConfigSpec.ConfigValue<String> RESISTANCE_BYPASS_MODE;
    public static final ForgeConfigSpec.IntValue TEMPORARY_RESISTANCE_MAX_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue EXTREME_RESISTANCE_AMPLIFIER_THRESHOLD;
    public static final ForgeConfigSpec.BooleanValue BYPASS_INVULNERABILITY;
    public static final ForgeConfigSpec.BooleanValue BYPASS_HARD_DAMAGE_CAPS;
    public static final ForgeConfigSpec.BooleanValue BYPASS_CHAMPION_AFFIXES;
    public static final ForgeConfigSpec.BooleanValue IMMUNE_TO_COUNTER_REFLECTION;
    public static final ForgeConfigSpec.BooleanValue PREVENT_ELEMENTAL_COMBAT_HEALING;
    public static final ForgeConfigSpec.BooleanValue BYPASS_PURE_RESISTANCE;
    public static final ForgeConfigSpec.BooleanValue BYPASS_OAKSKIN;
    public static final ForgeConfigSpec.BooleanValue RESPECT_PHASE_HEALTH_LOCK;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PENETRATION_BLACKLIST;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FORCE_BYPASS_RESISTANCE_ENTITIES;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PRESERVE_RESISTANCE_ENTITIES;

    public static final List<String> DEFAULT_PENETRATION_BLACKLIST = List.of(
            "dummmmmmy:target_dummy",
            "illageandspillage:magispeller",
            "illageandspillage:freakager",
            "illageandspillage:spiritcaller",
            "illageandspillage:ragno"
    );

    static {
        ForgeConfigSpec.Builder builder = createBuilder("iaijutsu_ironclad");

        addComment(builder,
                "持刀纳鞘期间每秒获得的剑势层数，范围：0.0-20.0，推荐：1.0");
        PRESSURE_PER_SECOND = builder.defineInRange("pressurePerSecond", 1.0D, 0.0D, 20.0D);

        addComment(builder,
                "纳刀自动回复剑势的自然上限层数（超出部分仅可通过完美/精准格挡叠加至 maxPressureStacks），范围：0-30，推荐：3");
        AUTO_PRESSURE_MAX_STACKS = builder.defineInRange("autoPressureMaxStacks", 3, 0, 30);

        addComment(builder,
                "达成完美或精准格挡时额外获得的剑势层数，范围：0-10，推荐：1");
        GUARD_PRESSURE_GAIN = builder.defineInRange("guardPressureGain", 1, 0, 10);

        addComment(builder,
                "剑势最大层数上限（自然上限 + 额外上限），范围：1-30，推荐：5（自然 3 层 + 额外 2 层）");
        MAX_PRESSURE_STACKS = builder.defineInRange("maxPressureStacks", 5, 1, 30);

        addComment(builder,
                "自然剑势（纳刀自动回复段，默认 1~3 层）每累计多少层延长一次【精准格挡】判定窗口，范围：1-30，推荐：1");
        NATURAL_PRECISE_WINDOW_STEP_STACKS = builder.defineInRange("naturalPreciseWindowStepStacks", 1, 1, 30);

        addComment(builder,
                "自然剑势每达标一次延长的【精准格挡】判定窗口时长（tick），范围：0-20，推荐：2（0.10 秒；设为 0 关闭）",
                "例如默认基础 0.30s/0.55s、每 1 层 +2 tick 时：1/2/3 层精准段分别延长至 0.65s / 0.75s / 0.85s");
        NATURAL_PRECISE_WINDOW_BONUS_TICKS = builder.defineInRange("naturalPreciseWindowBonusTicks", 2, 0, 20);

        addComment(builder,
                "额外剑势（格挡超充段，默认超出自然上限的 2 层）每累计多少层延长一次【完美格挡】判定窗口，范围：1-30，推荐：1");
        EXTRA_PERFECT_WINDOW_STEP_STACKS = builder.defineInRange("extraPerfectWindowStepStacks", 1, 1, 30);

        addComment(builder,
                "额外剑势每达标一次延长的【完美格挡】判定窗口时长（tick，精准窗整体顺延），范围：0-20，推荐：2（0.10 秒；设为 0 关闭）",
                "例如默认基础 0.30s、每 1 层额外剑势 +2 tick 时：4 层完美 0.40s，5 层满势完美 0.50s");
        EXTRA_PERFECT_WINDOW_BONUS_TICKS = builder.defineInRange("extraPerfectWindowBonusTicks", 2, 0, 20);

        addComment(builder,
                "持刀未格挡或架刀遭背袭受击清空全部剑势时，每层剑势使本次所受伤害独立降低的比例，范围：0.0-0.50，推荐：0.10（每层 10%；设为 0.0 关闭减伤）",
                "按独立乘区结算：最终倍率 = (1 + unguardedExtraDamage) * (1 - 层数 * 每层减伤)，默认 3 层约 1.05x、5 层约 0.75x");
        UNGUARDED_PRESSURE_DAMAGE_REDUCTION_PER_STACK = builder.defineInRange("unguardedPressureDamageReductionPerStack", 0.10D, 0.0D, 0.50D);

        addComment(builder,
                "每层剑势提供的纳刀移动速度加成比例（默认关闭），范围：0.0-2.0，默认：0.0");
        SHEATHED_SPEED_PER_STACK = builder.defineInRange("sheathedSpeedPerStack", 0.0D, 0.0D, 2.0D);

        addComment(builder,
                "纳刀期间每秒自动提升的拔刀剑连击评分点数，范围：0-3000，推荐：150",
                "拔刀剑每 300 点为一阶评分，纳刀期间自动攀升并保底不衰减的上限均为 S");
        RANK_POINTS_PER_SECOND = builder.defineInRange("rankPointsPerSecond", 150, 0, 3000);

        addComment(builder,
                "达成完美格挡后将评分临时提升至 SSS 并保持不衰减的时长（tick），范围：0-400，推荐：60",
                "60 表示保持 3.0 秒后开始自然衰减（衰减至 S 后止跌）");
        PERFECT_GUARD_RANK_HOLD_TICKS = builder.defineInRange("perfectGuardRankHoldTicks", 60, 0, 400);

        addComment(builder,
                "达成精准格挡后将评分临时提升至 SS 并保持不衰减的时长（tick），范围：0-400，推荐：60",
                "60 表示保持 3.0 秒后开始自然衰减（衰减至 S 后止跌）");
        PRECISE_GUARD_RANK_HOLD_TICKS = builder.defineInRange("preciseGuardRankHoldTicks", 60, 0, 400);

        addComment(builder,
                "手持拔刀剑时持续吸引周围敌对生物仇恨的半径（格），范围：0.0-64.0，推荐：16.0（设为 0 关闭）");
        AGGRO_RADIUS = builder.defineInRange("aggroRadius", 16.0D, 0.0D, 64.0D);

        addComment(builder,
                "吸引周围敌对生物仇恨的检测间隔（tick），范围：2-200，推荐：10");
        AGGRO_INTERVAL_TICKS = builder.defineInRange("aggroIntervalTicks", 10, 2, 200);

        addComment(builder,
                "【敛刃引敌】被动嘲讽黑名单（填入生物实体注册名，例如 faded_conquest_2:faded_king）。",
                "列表中的生物不会被主动吸引或锁定仇恨，适合有特殊脱战机制的 Boss。");
        AGGRO_BLACKLIST = builder.defineListAllowEmpty(
                List.of("aggroBlacklist"),
                List::of,
                o -> o instanceof String s && !s.isBlank()
        );

        addComment(builder,
                "按住右键架刀招架期间的移速倍率，范围：0.10-1.00，推荐：0.55");
        GUARD_MOVE_SPEED_MULTIPLIER = builder.defineInRange("guardMoveSpeedMultiplier", 0.55D, 0.10D, 1.00D);

        addComment(builder,
                "正面可招架扇区总角度（度），范围：60.0-360.0，推荐：180.0");
        GUARD_FACING_ANGLE_DEGREES = builder.defineInRange("guardFacingAngleDegrees", 180.0D, 60.0D, 360.0D);

        addComment(builder,
                "【完美格挡】基础判定窗口（前 X 秒对应的 tick 数），范围：1-40，推荐：6",
                "6 表示基础举刀前 0.30 秒内为完美格挡（随额外剑势延长；免除伤害、弹反投射物、左键释放完美 SA）");
        PERFECT_WINDOW_TICKS = builder.defineInRange("perfectWindowTicks", 6, 1, 40);

        addComment(builder,
                "【精准格挡】基础结束时间（Y 秒对应的 tick 数，需大于 perfectWindowTicks），范围：2-80，推荐：11",
                "11 表示基础 0.30 ~ 0.55 秒为精准格挡（随自然剑势延长；减免 80% 伤害、左键释放 SA），结束后转为普通格挡");
        PRECISE_WINDOW_TICKS = builder.defineInRange("preciseWindowTicks", 11, 2, 80);

        addComment(builder,
                "达成【完美格挡】时是否立即清除自身所有负面状态效果（MobEffectCategory.HARMFUL），推荐：true");
        PERFECT_GUARD_CLEARS_HARMFUL_EFFECTS = builder.define("perfectGuardClearsHarmfulEffects", true);

        addComment(builder,
                "达成【精准格挡】时是否拦截本次受击同步附加的负面状态（例如整合包受击虚空化/流血/迟缓；不清除既有负面状态），推荐：true");
        PRECISE_GUARD_BLOCKS_ON_HIT_HARMFUL_EFFECTS = builder.define("preciseGuardBlocksOnHitHarmfulEffects", true);

        addComment(builder,
                "完美或精准格挡成功后的多段连击自动招架保护时长（tick），范围：0-40，推荐：5");
        FOLLOW_UP_SAFETY_TICKS = builder.defineInRange("followUpSafetyTicks", 5, 0, 40);

        addComment(builder,
                "空架抬刀充能冷却（tick，起手预置、松手后开始倒计时），范围：0-60，推荐：10",
                "10 表示空架或普通格挡松手后 0.5 秒内不可再次举刀（完美或精准格挡成功时立即清零冷却）");
        EMPTY_RELEASE_COOLDOWN_TICKS = builder.defineInRange("emptyReleaseCooldownTicks", 10, 0, 60);

        addComment(builder,
                "完美格挡弹开近战攻击者后施加的短暂击昏时长（tick），范围：0-100，推荐：12",
                "12 表示震晕普通近战目标 0.60 秒（Boss 默认免疫；设为 0 关闭）");
        PERFECT_PARRY_STUN_TICKS = builder.defineInRange("perfectParryStunTicks", 12, 0, 100);

        addComment(builder,
                "精准格挡弹开近战攻击者后施加的极短击昏时长（tick），范围：0-100，推荐：6",
                "6 表示震晕普通近战目标 0.30 秒（短于完美格挡，Boss 默认免疫；设为 0 关闭）");
        PRECISE_PARRY_STUN_TICKS = builder.defineInRange("preciseParryStunTicks", 6, 0, 100);

        addComment(builder,
                "同一攻击源两次触发完美/精准格挡之间的最短间隔（tick），范围：0-40，推荐：8",
                "8 表示同一目标 0.40 秒内的极速连击不会重复刷出完美/精准格挡（不影响 0.5 秒及以上的常规连招弹刀）");
        SAME_SOURCE_PARRY_MIN_INTERVAL_TICKS = builder.defineInRange("sameSourceParryMinIntervalTicks", 8, 0, 40);

        addComment(builder,
                "识别为同源高频持续伤害流（0.6 秒内不同 tick 连续命中 >= 3 次）后的降级压制时长（tick），范围：0-100，推荐：20",
                "压制期内同一高频源的后续命中将强制降级为普通格挡，防止站撸激光/荆棘/接触伤触发无限完美；设为 0 关闭");
        CONTINUOUS_STREAM_SUPPRESS_TICKS = builder.defineInRange("continuousStreamSuppressTicks", 20, 0, 100);

        addComment(builder,
                "【精准格挡】减免的伤害比例，范围：0.0-1.0，推荐：0.80");
        PRECISE_DAMAGE_REDUCTION = builder.defineInRange("preciseDamageReduction", 0.80D, 0.0D, 1.0D);

        addComment(builder,
                "【普通格挡】减免的伤害比例，范围：0.0-1.0，推荐：0.60");
        NORMAL_DAMAGE_REDUCTION = builder.defineInRange("normalDamageReduction", 0.60D, 0.0D, 1.0D);

        addComment(builder,
                "单次普通格挡期间累计承受多少次正面攻击后破防失衡（N 次），范围：1-20，推荐：2",
                "松手重新架刀可重置当次计数；一旦累计满 N 次则破防清空剑势并进入失衡状态");
        NORMAL_GUARD_MAX_HITS = builder.defineInRange("normalGuardMaxHits", 2, 1, 20);

        addComment(builder,
                "达成完美或精准格挡后，左键发动反击的有效持续时长（tick），范围：10-200，推荐：60",
                "60 表示 3.0 秒内可按左键消耗全部剑势发动反击");
        COUNTER_LEFT_CLICK_WINDOW_TICKS = builder.defineInRange("counterLeftClickWindowTicks", 60, 10, 200);

        addComment(builder,
                "完美格挡反击时，每层剑势提高的本次伤害比例，范围：0.0-20.0，推荐：2.00",
                "2.00 表示每层剑势使伤害提高 200%（例如 5 层为 1 + 5 * 200% = 11.0 倍）");
        PERFECT_DAMAGE_BONUS_PER_STACK = builder.defineInRange("perfectDamageBonusPerStack", 2.00D, 0.0D, 20.0D);

        addComment(builder,
                "精准格挡反击时，每层剑势提高的本次伤害比例，范围：0.0-20.0，推荐：1.00",
                "1.00 表示每层剑势使伤害提高 100%（例如 5 层为 1 + 5 * 100% = 6.0 倍）");
        PRECISE_DAMAGE_BONUS_PER_STACK = builder.defineInRange("preciseDamageBonusPerStack", 1.00D, 0.0D, 20.0D);

        addComment(builder,
                "完美格挡反击 SA 的释放速度提升比例，范围：0.0-1.0，推荐：0.60",
                "0.60 表示提高 60% 释放速度（采用逐帧步进兼容本体与附属 SA；设为 0 关闭并隐藏提示文案）");
        PERFECT_COUNTER_SA_SPEED_BONUS = builder.defineInRange("perfectCounterSaSpeedBonus", 0.60D, 0.0D, 1.0D);

        addComment(builder,
                "精准格挡反击 SA 的释放速度提升比例，范围：0.0-1.0，推荐：0.40",
                "0.40 表示提高 40% 释放速度（设为 0 关闭并隐藏提示文案）");
        PRECISE_COUNTER_SA_SPEED_BONUS = builder.defineInRange("preciseCounterSaSpeedBonus", 0.40D, 0.0D, 1.0D);

        addComment(builder,
                "反击有效期内再次右键达成完美或精准格挡时，每次使下次反击伤害提高的独立乘区比例，范围：0.0-10.0，推荐：1.50",
                "1.50 表示每次续防成功独立提高 150%（续防 1 次 ×2.5，续防 2 次 ×4.0……失手或落入普通格挡则清空）");
        CHAIN_DAMAGE_BONUS_PER_SUCCESS = builder.defineInRange("chainDamageBonusPerSuccess", 1.50D, 0.0D, 10.0D);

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
                "持刀未格挡或架刀期间被从背后击中时，承受伤害提高的比例，范围：0.0-10.0，推荐：0.50",
                "0.50 表示承受伤害提高 50%");
        UNGUARDED_EXTRA_DAMAGE = builder.defineInRange("unguardedExtraDamage", 0.50D, 0.0D, 10.0D);

        builder.push("counterPenetration");

        addComment(builder,
                "是否启用弹反后触发的左键反击 SA 穿透体系，默认：true");
        COUNTER_PENETRATION_ENABLED = builder.define("counterPenetrationEnabled", true);

        addComment(builder,
                "精准格挡触发的反击 SA 是否启用穿透，默认：false",
                "false：仅完美格挡触发的反击 SA 具备穿透效果，精准格挡不触发任何穿透",
                "true：精准格挡触发的反击 SA 启用基础防卡死保护（临时星灵剥离、反射免疫、适应/抑制跳过、元素防回血）；若同时开启 preciseCounterFullPenetration 则升级为完整穿透");
        PRECISE_COUNTER_PENETRATION_ENABLED = builder.define("preciseCounterPenetrationEnabled", false);

        addComment(builder,
                "在开启 preciseCounterPenetrationEnabled 的前提下，精准格挡触发的反击 SA 是否享有与完美格挡同等的完整穿透权限，默认：false",
                "false（方案A）：开启精准格挡穿透时，精准格挡仅享基础防卡死保护，完整穿透（无敌/护盾/硬限伤等）仅限完美格挡",
                "true：精准格挡与完美格挡享有同等完整穿透权限（需同时将 preciseCounterPenetrationEnabled 设为 true 才生效）");
        PRECISE_COUNTER_FULL_PENETRATION = builder.define("preciseCounterFullPenetration", false);

        addComment(builder,
                "对原版抗性提升（minecraft:resistance，整合包中为星灵之力）的处理模式，默认：TEMPORARY_ONLY",
                "可选值：TEMPORARY_ONLY（仅剥离临时/战斗触发型星灵如复仇暴君 226 级，完整保留常驻主线星灵之力与星裂抵消机制，严防跳级） / ALL（穿透一切星灵之力） / NONE（不剥离任何星灵之力）");
        RESISTANCE_BYPASS_MODE = builder.define(
                "resistanceBypassMode",
                "TEMPORARY_ONLY",
                o -> o instanceof String s && ("TEMPORARY_ONLY".equalsIgnoreCase(s.trim())
                        || "ALL".equalsIgnoreCase(s.trim())
                        || "NONE".equalsIgnoreCase(s.trim()))
        );

        addComment(builder,
                "TEMPORARY_ONLY 模式下，判定为【临时/战斗触发型星灵之力】的最大剩余时长（tick），范围：0-72000，默认：600（30 秒）",
                "整合包常驻星灵之力时长通常为无限(-1)、6000 或 2000000000+ tick，短于此值的战斗临时抗性将被剥离并自动回落至底层常驻星灵之力");
        TEMPORARY_RESISTANCE_MAX_DURATION_TICKS = builder.defineInRange("temporaryResistanceMaxDurationTicks", 600, 0, 72000);

        addComment(builder,
                "TEMPORARY_ONLY 模式下，直接视为【战斗格挡/无敌级星灵】的 amplifier 下限阈值，范围：5-256，默认：20（对应 21 级及以上）",
                "整合包常驻星灵之力最高为 14 级（amp=13），而复仇暴君格挡为 226 级（amp=225）、杰克为 256 级（amp=255）");
        EXTREME_RESISTANCE_AMPLIFIER_THRESHOLD = builder.defineInRange("extremeResistanceAmplifierThreshold", 20, 5, 256);

        addComment(builder,
                "完整穿透档位是否穿透常规无敌、方向格挡与机制免疫（灾变超距/阶段无敌、以太/BOMD/MYF、钢铁守护者正面、鹿之精魂、诡厄使徒无敌帧等），默认：true");
        BYPASS_INVULNERABILITY = builder.define("bypassInvulnerability", true);

        addComment(builder,
                "完整穿透档位是否穿透单次限伤、对数压缩与高级硬限伤（灾变限伤、帝王云鲸、紫心刚玉影鬼对数压缩、EEEAB 无名守卫者/不朽者限伤与锁 1 伤、诡厄使徒与启示录亚波伦硬限伤等），默认：true",
                "注：即便开启硬限伤兜底，仍严格遵守常驻星灵之力与星裂门槛，绝不击穿主线防跳级保护");
        BYPASS_HARD_DAMAGE_CAPS = builder.define("bypassHardDamageCaps", true);

        addComment(builder,
                "是否穿透强敌（Champions）词条：生效档位跳过适应减伤且不叠计数、跳过抑制远程减伤；完整穿透档位额外穿透护盾，默认：true");
        BYPASS_CHAMPION_AFFIXES = builder.define("bypassChampionAffixes", true);

        addComment(builder,
                "反击 SA 命中带反射词条（Champions Reflective）目标时是否免疫该次反伤，防止高倍率弹反一刀反死自身，默认：true");
        IMMUNE_TO_COUNTER_REFLECTION = builder.define("immuneToCounterReflection", true);

        addComment(builder,
                "是否阻止元素战斗（ElementalCombat）负抗性/100% 抗性将反击 SA 取消或转为给 Boss 回血，默认：true",
                "基础穿透档位保底不回血不取消，完整穿透档位额外无视元素/流派减伤并保留克制增伤");
        PREVENT_ELEMENTAL_COMBAT_HEALING = builder.define("preventElementalCombatHealing", true);

        addComment(builder,
                "【单独配置项】完整穿透档位是否穿透常驻纯化抗性（enigmaticaddons:pure_resistance），默认：false",
                "默认关闭以保留整合包原定的强化发酵菌饰品反制机制；如需穿透可手动设为 true");
        BYPASS_PURE_RESISTANCE = builder.define("bypassPureResistance", false);

        addComment(builder,
                "【单独配置项】完整穿透档位是否穿透常驻树皮（irons_spellbooks:oakskin），默认：false",
                "默认关闭以保留全流派统一承受的常规减伤机制；如需穿透可手动设为 true");
        BYPASS_OAKSKIN = builder.define("bypassOakskin", false);

        addComment(builder,
                "在极端覆写 setHealth() 需要直写血量兜底时，是否保留多阶段 Boss 锁血触发点（首次直写至少留 1 点血以允许下一 tick 触发转阶段），默认：true");
        RESPECT_PHASE_HEALTH_LOCK = builder.define("respectPhaseHealthLock", true);

        addComment(builder,
                "穿透安全黑名单（支持 modid:entity 或 modid:* 通配），列表内目标绝不启用无敌穿透与硬限伤直写兜底",
                "默认排除木桩假人与强杀易崩服的灾厄魔咒 Boss");
        PENETRATION_BLACKLIST = builder.defineListAllowEmpty(
                List.of("penetrationBlacklist"),
                () -> DEFAULT_PENETRATION_BLACKLIST,
                o -> o instanceof String s && !s.isBlank()
        );

        addComment(builder,
                "强制穿透星灵之力的实体白名单（支持 modid:entity 或 modid:*），用于特判个别非标准机制 Boss，默认为空");
        FORCE_BYPASS_RESISTANCE_ENTITIES = builder.defineListAllowEmpty(
                List.of("forceBypassResistanceEntities"),
                List::of,
                o -> o instanceof String s && !s.isBlank()
        );

        addComment(builder,
                "强制保留全部星灵之力的实体黑名单（支持 modid:entity 或 modid:*），优先级高于通用临时抗性剥离，默认为空");
        PRESERVE_RESISTANCE_ENTITIES = builder.defineListAllowEmpty(
                List.of("preserveResistanceEntities"),
                List::of,
                o -> o instanceof String s && !s.isBlank()
        );

        builder.pop();

        SPEC = build(builder);
    }

    /** 预编译实体规则集：O(1) HashSet 查找、零 String.toLowerCase/拼接分配。 */
    public static final class CompiledEntityRuleSet {
        public static final CompiledEntityRuleSet EMPTY = new CompiledEntityRuleSet(false, Set.of(), Set.of());

        private final boolean matchAll;
        private final Set<ResourceLocation> exactIds;
        private final Set<String> wildcardNamespaces;

        private CompiledEntityRuleSet(boolean matchAll, Set<ResourceLocation> exactIds, Set<String> wildcardNamespaces) {
            this.matchAll = matchAll;
            this.exactIds = exactIds;
            this.wildcardNamespaces = wildcardNamespaces;
        }

        public static CompiledEntityRuleSet compile(@Nullable List<? extends String> rules) {
            if (rules == null || rules.isEmpty()) {
                return EMPTY;
            }
            boolean all = false;
            Set<ResourceLocation> exact = null;
            Set<String> wildcards = null;
            for (String raw : rules) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String norm = raw.trim().toLowerCase(Locale.ROOT);
                if ("*".equals(norm)) {
                    all = true;
                    break;
                }
                if (norm.endsWith(":*")) {
                    String ns = norm.substring(0, norm.length() - 2);
                    if (!ns.isEmpty()) {
                        if (wildcards == null) wildcards = new HashSet<>();
                        wildcards.add(ns);
                    }
                } else if (norm.indexOf(':') > 0) {
                    ResourceLocation parsed = ResourceLocation.tryParse(norm);
                    if (parsed != null) {
                        if (exact == null) exact = new HashSet<>();
                        exact.add(parsed);
                    }
                }
            }
            if (!all && exact == null && wildcards == null) {
                return EMPTY;
            }
            return new CompiledEntityRuleSet(
                    all,
                    exact == null ? Set.of() : Set.copyOf(exact),
                    wildcards == null ? Set.of() : Set.copyOf(wildcards)
            );
        }

        public boolean isEmpty() {
            return !matchAll && exactIds.isEmpty() && wildcardNamespaces.isEmpty();
        }

        public boolean matches(@Nullable ResourceLocation entityTypeId) {
            if (entityTypeId == null) {
                return false;
            }
            if (matchAll) {
                return true;
            }
            if (!exactIds.isEmpty() && exactIds.contains(entityTypeId)) {
                return true;
            }
            return !wildcardNamespaces.isEmpty() && wildcardNamespaces.contains(entityTypeId.getNamespace());
        }
    }

    @Nullable
    private static volatile CompiledEntityRuleSet cachedAggroBlacklist;
    @Nullable
    private static volatile Boolean cachedPerfectGuardClearsHarmful;
    @Nullable
    private static volatile Boolean cachedPreciseGuardBlocksHarmful;

    public static void invalidateConfigCache() {
        cachedAggroBlacklist = null;
        cachedPerfectGuardClearsHarmful = null;
        cachedPreciseGuardBlocksHarmful = null;
    }

    public static boolean perfectGuardClearsHarmfulEffects() {
        Boolean cached = cachedPerfectGuardClearsHarmful;
        if (cached != null) {
            return cached;
        }
        try {
            boolean val = PERFECT_GUARD_CLEARS_HARMFUL_EFFECTS.get();
            cachedPerfectGuardClearsHarmful = val;
            return val;
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static boolean preciseGuardBlocksOnHitHarmfulEffects() {
        Boolean cached = cachedPreciseGuardBlocksHarmful;
        if (cached != null) {
            return cached;
        }
        try {
            boolean val = PRECISE_GUARD_BLOCKS_ON_HIT_HARMFUL_EFFECTS.get();
            cachedPreciseGuardBlocksHarmful = val;
            return val;
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public static boolean isAggroBlacklisted(@Nullable ResourceLocation entityTypeId) {
        if (entityTypeId == null) {
            return false;
        }
        CompiledEntityRuleSet blacklist = getCachedAggroBlacklist();
        return !blacklist.isEmpty() && blacklist.matches(entityTypeId);
    }

    private static CompiledEntityRuleSet getCachedAggroBlacklist() {
        CompiledEntityRuleSet cached = cachedAggroBlacklist;
        if (cached != null) {
            return cached;
        }
        try {
            CompiledEntityRuleSet compiled = CompiledEntityRuleSet.compile(AGGRO_BLACKLIST.get());
            cachedAggroBlacklist = compiled;
            return compiled;
        } catch (IllegalStateException ignored) {
            return CompiledEntityRuleSet.EMPTY;
        }
    }

    public static boolean safeGetBool(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        try {
            return value.get();
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    public static int safeGetInt(ForgeConfigSpec.IntValue value, int fallback) {
        try {
            return value.get();
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    public static String safeGetString(ForgeConfigSpec.ConfigValue<String> value, String fallback) {
        try {
            String v = value.get();
            return v != null ? v : fallback;
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    public static List<String> safeGetStringList(ForgeConfigSpec.ConfigValue<List<? extends String>> value, List<String> fallback) {
        try {
            List<? extends String> list = value.get();
            if (list == null) {
                return fallback;
            }
            return list.stream()
                    .filter(s -> s != null && !s.isBlank())
                    .map(s -> s.trim().toLowerCase(Locale.ROOT))
                    .toList();
        } catch (IllegalStateException ignored) {
            return fallback;
        }
    }

    public static boolean matchesEntityRule(@Nullable ResourceLocation entityTypeId, List<String> rules) {
        if (entityTypeId == null || rules == null || rules.isEmpty()) {
            return false;
        }
        String fullId = entityTypeId.toString().toLowerCase(Locale.ROOT);
        String nsWildcard = entityTypeId.getNamespace().toLowerCase(Locale.ROOT) + ":*";
        for (String rule : rules) {
            if (rule == null || rule.isBlank()) {
                continue;
            }
            String norm = rule.trim().toLowerCase(Locale.ROOT);
            if (norm.equals(fullId) || norm.equals(nsWildcard) || norm.equals("*")) {
                return true;
            }
        }
        return false;
    }
}
