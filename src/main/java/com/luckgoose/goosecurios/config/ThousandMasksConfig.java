package com.luckgoose.goosecurios.config;

import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 倦怠剧场的千面戏谱（thousand_masks_playbook）配置
 */
public final class ThousandMasksConfig extends BaseGooseConfig {

    private static final String SECTION_RHYTHM = "theatre_rhythm";
    private static final String SECTION_APPLAUSE = "applause_and_fatigue";
    private static final String SECTION_SPOTLIGHT = "spotlight_and_finale";

    public static final ForgeConfigSpec SPEC;

    // 节奏与幕窗口
    public static final ForgeConfigSpec.IntValue ACT_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue MIN_SWITCH_TICKS;
    public static final ForgeConfigSpec.IntValue GRACE_SAME_STYLE_ACTS;
    public static final ForgeConfigSpec.IntValue DECAY_IDLE_TICKS;
    public static final ForgeConfigSpec.IntValue DECAY_STEP_TICKS;
    public static final ForgeConfigSpec.IntValue FINALE_REQUIRED_STYLES;
    public static final ForgeConfigSpec.IntValue ENCORE_DURATION_TICKS;
    public static final ForgeConfigSpec.BooleanValue QUICK_SWAP_NO_WINDUP_ENABLED;
    public static final ForgeConfigSpec.EnumValue<PlaybookState.Tier> QUICK_SWAP_MIN_TIER;
    public static final ForgeConfigSpec.IntValue QUICK_SWAP_WINDOW_TICKS;

    // 喝彩阶位与倦怠惩罚
    public static final ForgeConfigSpec.DoubleValue TIER_B_BONUS;
    public static final ForgeConfigSpec.DoubleValue TIER_A_BONUS;
    public static final ForgeConfigSpec.DoubleValue TIER_S_BONUS;
    public static final ForgeConfigSpec.DoubleValue TIER_SS_BONUS;
    public static final ForgeConfigSpec.DoubleValue TIER_SSS_BONUS;
    public static final ForgeConfigSpec.DoubleValue FATIGUE_PENALTY_PER_ACT;
    public static final ForgeConfigSpec.DoubleValue MIN_FATIGUE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue VARIATION_SPEED_S_BONUS;
    public static final ForgeConfigSpec.DoubleValue VARIATION_SPEED_SS_BONUS;
    public static final ForgeConfigSpec.IntValue VARIATION_SPEED_TICKS;
    public static final ForgeConfigSpec.DoubleValue VARIATION_SS_MISSING_HEAL_RATIO;

    // 追光借景与终幕谢礼
    public static final ForgeConfigSpec.IntValue PEAK_DAMAGE_MEMORY_TICKS;
    public static final ForgeConfigSpec.DoubleValue PEAK_SAMPLE_OVERKILL_CAP_RATIO;
    public static final ForgeConfigSpec.DoubleValue ECHO_TARGET_MAX_HP_CAP_RATIO;
    public static final ForgeConfigSpec.DoubleValue ECHO_FLOOR_B;
    public static final ForgeConfigSpec.DoubleValue ECHO_FLOOR_A;
    public static final ForgeConfigSpec.DoubleValue ECHO_FLOOR_S;
    public static final ForgeConfigSpec.DoubleValue ECHO_FLOOR_SS;
    public static final ForgeConfigSpec.DoubleValue FINALE_BURST_RATIO;
    public static final ForgeConfigSpec.IntValue FINALE_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue FINALE_MANA_RESTORE_RATIO;
    public static final ForgeConfigSpec.IntValue FINALE_SOUL_RESTORE_AMOUNT;
    public static final ForgeConfigSpec.DoubleValue MIN_MELEE_ATTACK_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue MIN_ARROW_SPEED;

    static {
        ForgeConfigSpec.Builder builder = createBuilder(SECTION_RHYTHM);

        addComment(builder, "同一流派单幕归并时间窗（tick，20 tick = 1 秒）。窗口内的连射、多段斩击或持续法术视为同一幕。");
        ACT_WINDOW_TICKS = builder.defineInRange("act_window_ticks", 24, 4, 200);

        addComment(builder, "切换至不同流派时的最小防抖间隔（tick），避免同帧双伤乱序。");
        MIN_SWITCH_TICKS = builder.defineInRange("min_switch_ticks", 6, 1, 60);

        addComment(builder, "触发审美疲劳前允许同一流派连续上演的幕数（默认 2 幕，第 3 幕起进入倦怠减伤）。");
        GRACE_SAME_STYLE_ACTS = builder.defineInRange("grace_same_style_acts", 2, 1, 10);

        addComment(builder, "脱战多久后开始逐阶回落喝彩阶位（tick）。");
        DECAY_IDLE_TICKS = builder.defineInRange("decay_idle_ticks", 160, 20, 2400);

        addComment(builder, "脱战回落阶段每降一阶的间隔（tick）。");
        DECAY_STEP_TICKS = builder.defineInRange("decay_step_ticks", 40, 10, 600);

        addComment(builder, "触发 SSS 终幕谢礼与返场独奏所需的不重复流派数（若环境可用流派不足会自动降级）。");
        FINALE_REQUIRED_STYLES = builder.defineInRange("finale_required_styles", 4, 2, 6);

        addComment(builder, "SSS【返场独奏】持续时间（tick），期间锁定 SSS 增伤并暂时免疫审美疲劳。");
        ENCORE_DURATION_TICKS = builder.defineInRange("encore_duration_ticks", 120, 20, 600);

        addComment(builder, "是否启用切招无攻击前摇机制：达到最低喝彩阶位起，命中后时间窗内切换至其他流派首招免除攻击/蓄力/拔枪/吟唱前摇。");
        QUICK_SWAP_NO_WINDUP_ENABLED = builder.define("quick_swap_no_windup_enabled", true);

        addComment(builder, "激活切招无攻击前摇所需的最低喝彩阶位（默认 A，即至少完成一次切招升至 A 阶起生效；可选 NONE / B / A / S / SS / SSS）。");
        QUICK_SWAP_MIN_TIER = builder.defineEnum("quick_swap_min_tier", PlaybookState.Tier.A);

        addComment(builder, "命中后保留【切招无攻击前摇】资格的有效时间窗（tick，20 tick = 1 秒，默认 120 tick = 6 秒）。");
        QUICK_SWAP_WINDOW_TICKS = builder.defineInRange("quick_swap_window_ticks", 120, 10, 1200);

        builder.pop();
        builder.push(SECTION_APPLAUSE);

        addComment(builder, "各喝彩阶位提供的全流派独立伤害加成（0.40 表示 +40%）。");
        TIER_B_BONUS = builder.defineInRange("tier_b_bonus", 0.15D, 0.0D, 10.0D);
        TIER_A_BONUS = builder.defineInRange("tier_a_bonus", 0.25D, 0.0D, 10.0D);
        TIER_S_BONUS = builder.defineInRange("tier_s_bonus", 0.40D, 0.0D, 10.0D);
        TIER_SS_BONUS = builder.defineInRange("tier_ss_bonus", 0.70D, 0.0D, 10.0D);
        TIER_SSS_BONUS = builder.defineInRange("tier_sss_bonus", 1.00D, 0.0D, 10.0D);

        addComment(builder, "超出宽限幕后，每多贪一幕同流派扣除的伤害乘数（0.25 表示 -25%）。");
        FATIGUE_PENALTY_PER_ACT = builder.defineInRange("fatigue_penalty_per_act", 0.25D, 0.05D, 0.95D);

        addComment(builder, "审美疲劳状态下最低保留的伤害乘数（0.25 表示最低降至 25%）。");
        MIN_FATIGUE_MULTIPLIER = builder.defineInRange("min_fatigue_multiplier", 0.25D, 0.05D, 1.0D);

        addComment(builder, "S / SS 阶成功切招变奏时赋予的临时移速加成比例与持续时间（tick）。");
        VARIATION_SPEED_S_BONUS = builder.defineInRange("variation_speed_s_bonus", 0.10D, 0.0D, 2.0D);
        VARIATION_SPEED_SS_BONUS = builder.defineInRange("variation_speed_ss_bonus", 0.15D, 0.0D, 2.0D);
        VARIATION_SPEED_TICKS = builder.defineInRange("variation_speed_ticks", 30, 0, 400);

        addComment(builder, "SS 阶及以上切招变奏时按已损失生命值回复的比例（0.03 表示回复 3% 已损生命）。");
        VARIATION_SS_MISSING_HEAL_RATIO = builder.defineInRange("variation_ss_missing_heal_ratio", 0.03D, 0.0D, 1.0D);

        builder.pop();
        builder.push(SECTION_SPOTLIGHT);

        addComment(builder, "主力单次最高原始伤害基准的记忆时长（tick）。");
        PEAK_DAMAGE_MEMORY_TICKS = builder.defineInRange("peak_damage_memory_ticks", 120, 20, 1200);

        addComment(builder, "记录原始伤害基准时，单次采样相对受击目标最大生命值的封顶倍率（防止对低血杂兵溢出百倍伤害污染基准）。");
        PEAK_SAMPLE_OVERKILL_CAP_RATIO = builder.defineInRange("peak_sample_overkill_cap_ratio", 2.0D, 0.1D, 100.0D);

        addComment(builder, "单次【追光回响】或【终幕轰击】对当前受击目标最大生命值的伤害封顶比例（0.25 表示单次不超过目标 25% 最大生命）。");
        ECHO_TARGET_MAX_HP_CAP_RATIO = builder.defineInRange("echo_target_max_hp_cap_ratio", 0.25D, 0.01D, 5.0D);

        addComment(builder, "B / A / S / SS 阶切招变奏时，【追光回响】相对主力原始伤害基准的保底补齐比例。");
        ECHO_FLOOR_B = builder.defineInRange("echo_floor_b", 0.25D, 0.0D, 5.0D);
        ECHO_FLOOR_A = builder.defineInRange("echo_floor_a", 0.30D, 0.0D, 5.0D);
        ECHO_FLOOR_S = builder.defineInRange("echo_floor_s", 0.40D, 0.0D, 5.0D);
        ECHO_FLOOR_SS = builder.defineInRange("echo_floor_ss", 0.55D, 0.0D, 5.0D);

        addComment(builder, "触发 SSS【终幕谢礼】时，聚光轰击相对主力原始伤害基准的倍率。");
        FINALE_BURST_RATIO = builder.defineInRange("finale_burst_ratio", 1.20D, 0.0D, 10.0D);

        addComment(builder, "【终幕谢礼】资源回流与聚光轰击的最小冷却时间（tick）。");
        FINALE_COOLDOWN_TICKS = builder.defineInRange("finale_cooldown_ticks", 160, 0, 2400);

        addComment(builder, "【终幕谢礼】收丝时每枚翻面为【铁咒】的面具回复该比例一半的最大法力值（0.25 表示每枚回复 12.5%）。");
        FINALE_MANA_RESTORE_RATIO = builder.defineInRange("finale_mana_restore_ratio", 0.25D, 0.0D, 1.0D);

        addComment(builder, "【终幕谢礼】收丝时每枚翻面为【诡术】的面具回复该点数一半的灵魂能量（250 表示每枚回复 125 点）。");
        FINALE_SOUL_RESTORE_AMOUNT = builder.defineInRange("finale_soul_restore_amount", 250, 0, 100000);

        addComment(builder, "【白刃】流派判定有效主动挥砍所需的最低蓄力比例（0.80 表示 80% 满蓄）。");
        MIN_MELEE_ATTACK_STRENGTH = builder.defineInRange("min_melee_attack_strength", 0.80D, 0.0D, 1.0D);

        addComment(builder, "【远矢】流派中箭矢判定有效出手所需的最低初速模长（过滤秒松弦废箭）。");
        MIN_ARROW_SPEED = builder.defineInRange("min_arrow_speed", 1.20D, 0.0D, 5.0D);

        SPEC = build(builder);
    }

    private ThousandMasksConfig() {
    }
}
