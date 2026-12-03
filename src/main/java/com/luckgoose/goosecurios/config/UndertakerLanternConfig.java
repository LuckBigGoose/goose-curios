package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 葬仪师的提灯（Undertaker's Lantern）配置类（灵灾联动饰品）
 *
 * <p>对应配置文件：goose/goose-curios/undertaker-lantern.toml
 */
public final class UndertakerLanternConfig extends BaseGooseConfig {

    public static final ForgeConfigSpec SPEC;

    // ==================== 【活体剥魂】 ====================
    public static final ForgeConfigSpec.DoubleValue HP_RATIO_PER_EXTRACTION;
    public static final ForgeConfigSpec.IntValue EXTRACTION_MIN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue SPIRITS_PER_EXTRACTION;
    public static final ForgeConfigSpec.IntValue MAX_ACTIVE_FIELD_SPIRITS;
    public static final ForgeConfigSpec.DoubleValue SCATTER_MIN_RADIUS;
    public static final ForgeConfigSpec.DoubleValue SCATTER_MAX_RADIUS;
    public static final ForgeConfigSpec.IntValue PICKUP_ARM_DELAY_TICKS;

    // ==================== 【群魂送葬 · 拾取增益】 ====================
    public static final ForgeConfigSpec.DoubleValue PICKUP_ATTRACT_RADIUS;
    public static final ForgeConfigSpec.IntValue MAX_CADENCE_STACKS;
    public static final ForgeConfigSpec.IntValue CADENCE_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue ATTACK_SPEED_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue ARMOR_PENETRATION_PER_STACK;

    // ==================== 【群魂送葬 · 横扫引爆通用】 ====================
    public static final ForgeConfigSpec.DoubleValue MIN_CHARGE_FOR_SWEEP;
    public static final ForgeConfigSpec.DoubleValue SWEEP_DETONATE_RADIUS;
    public static final ForgeConfigSpec.DoubleValue CHAIN_EFFECT_RADIUS;

    // 1. 邪恶精魂（邪恶破甲）
    public static final ForgeConfigSpec.DoubleValue WICKED_BURST_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue WICKED_ARMOR_REDUCTION_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue WICKED_VULNERABILITY_PER_STACK;
    public static final ForgeConfigSpec.IntValue WICKED_MAX_STACKS;
    public static final ForgeConfigSpec.IntValue WICKED_DURATION_TICKS;

    // 2. 神圣精魂（神圣净血）
    public static final ForgeConfigSpec.DoubleValue SACRED_HEAL_MAX_HP_RATIO;
    public static final ForgeConfigSpec.DoubleValue SACRED_FLAT_HEAL;
    public static final ForgeConfigSpec.IntValue SACRED_CLEANSE_COUNT;
    public static final ForgeConfigSpec.DoubleValue SACRED_TARGET_MAX_HP_DAMAGE_RATIO;
    public static final ForgeConfigSpec.DoubleValue SACRED_MAX_DAMAGE_PER_SPIRIT;

    // 3. 奥术精魂（奥术轰炸）
    public static final ForgeConfigSpec.DoubleValue ARCANE_BOMBARD_BASE_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue ARCANE_BOMBARD_ATTACK_MULTIPLIER;

    // 4. 狱火精魂（狱火焚脉）
    public static final ForgeConfigSpec.DoubleValue INFERNAL_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue INFERNAL_BURN_SECONDS;
    public static final ForgeConfigSpec.DoubleValue INFERNAL_MISSING_HP_RATIO;
    public static final ForgeConfigSpec.DoubleValue INFERNAL_MAX_BONUS_DAMAGE_PER_SPIRIT;

    // 5. 大地精魂（大地震垒）
    public static final ForgeConfigSpec.DoubleValue EARTHEN_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue EARTHEN_SHIELD_MAX_HP_RATIO;
    public static final ForgeConfigSpec.DoubleValue EARTHEN_MAX_SHIELD_MAX_HP_RATIO;
    public static final ForgeConfigSpec.IntValue EARTHEN_DURATION_TICKS;

    // 6. 澄空精魂（澄空裂风）
    public static final ForgeConfigSpec.DoubleValue AERIAL_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue AERIAL_PULL_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue AERIAL_SPEED_PER_STACK;
    public static final ForgeConfigSpec.IntValue AERIAL_MAX_STACKS;
    public static final ForgeConfigSpec.IntValue AERIAL_DURATION_TICKS;

    // 7. 碧水精魂（碧水凝滞）
    public static final ForgeConfigSpec.DoubleValue AQUEOUS_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue AQUEOUS_WEAKEN_SLOW_PER_STACK;
    public static final ForgeConfigSpec.IntValue AQUEOUS_MAX_STACKS;
    public static final ForgeConfigSpec.IntValue AQUEOUS_DURATION_TICKS;

    // 8. 邪术精魂（邪术蚀魂）
    public static final ForgeConfigSpec.DoubleValue ELDRITCH_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue ELDRITCH_EFFECT_DURATION_TICKS;

    // 9. 幽影精魂（幽影断命）
    public static final ForgeConfigSpec.DoubleValue UMBRAL_ATTACK_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue UMBRAL_TARGET_MAX_HP_RATIO;
    public static final ForgeConfigSpec.DoubleValue UMBRAL_MAX_HP_DAMAGE_CAP_PER_SPIRIT;
    public static final ForgeConfigSpec.IntValue UMBRAL_EFFECT_DURATION_TICKS;

    // ==================== 【宿命代价：饥渴灵枢】 ====================
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_MATERIAL_SPIRIT_DROPS;
    public static final ForgeConfigSpec.IntValue DEATH_SCATTER_SPIRITS_MAX;
    public static final ForgeConfigSpec.IntValue SPIRIT_EXPIRE_TICKS;
    public static final ForgeConfigSpec.DoubleValue HOST_DEVOUR_HEAL_MAX_HP_RATIO;
    public static final ForgeConfigSpec.DoubleValue HOST_DEVOUR_MAX_FLAT_HEAL;
    public static final ForgeConfigSpec.DoubleValue HOST_FRENZY_ATTACK_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue HOST_FRENZY_SPEED_PER_STACK;
    public static final ForgeConfigSpec.IntValue HOST_FRENZY_MAX_STACKS;
    public static final ForgeConfigSpec.IntValue HOST_FRENZY_DURATION_TICKS;

    static {
        ForgeConfigSpec.Builder builder = createBuilder("undertaker_lantern");

        addComment(builder,
                "【活体剥魂】使用灵灾镰刀对目标累计造成多少最大生命值比例伤害可扯出一次精魂，范围：0.005-1.0，推荐：0.08",
                "0.08 表示每造成目标 8% 最大生命伤害扯出一次精魂，对所有存活生物生效");
        HP_RATIO_PER_EXTRACTION = builder.defineInRange("hpRatioPerExtraction", 0.08D, 0.005D, 1.0D);

        addComment(builder,
                "【活体剥魂】两次活体剥魂之间的最短触发间隔（tick），范围：0-200，推荐：5");
        EXTRACTION_MIN_INTERVAL_TICKS = builder.defineInRange("extractionMinIntervalTicks", 5, 0, 200);

        addComment(builder,
                "【活体剥魂】每次触发扯出的悬浮精魂数量，范围：1-8，推荐：2");
        SPIRITS_PER_EXTRACTION = builder.defineInRange("spiritsPerExtraction", 2, 1, 8);

        addComment(builder,
                "【活体剥魂】单名玩家在战场上同时存在的悬浮精魂上限，范围：1-48，推荐：12");
        MAX_ACTIVE_FIELD_SPIRITS = builder.defineInRange("maxActiveFieldSpirits", 12, 1, 48);

        addComment(builder,
                "【活体剥魂】精魂散布在目标四周的最小水平半径（格），范围：0.8-16.0，推荐：2.8");
        SCATTER_MIN_RADIUS = builder.defineInRange("scatterMinRadius", 2.8D, 0.8D, 16.0D);

        addComment(builder,
                "【活体剥魂】精魂散布在目标四周的最大水平半径（格），范围：1.2-24.0，推荐：5.2");
        SCATTER_MAX_RADIUS = builder.defineInRange("scatterMaxRadius", 5.2D, 1.2D, 24.0D);

        addComment(builder,
                "【活体剥魂】精魂扯出后向外飞散的稳定时间（tick），期间不会被贴身挥砍瞬间误吸，范围：0-80，推荐：12");
        PICKUP_ARM_DELAY_TICKS = builder.defineInRange("pickupArmDelayTicks", 12, 0, 80);

        addComment(builder,
                "【群魂送葬】玩家靠近悬浮精魂多少格以内时触发原版精魂飞向玩家拾取效果，范围：0.5-10.0，推荐：2.0");
        PICKUP_ATTRACT_RADIUS = builder.defineInRange("pickupAttractRadius", 2.0D, 0.5D, 10.0D);

        addComment(builder,
                "【群魂送葬】拾取精魂叠加「送葬奏鸣」的最大层数，范围：1-20，推荐：8");
        MAX_CADENCE_STACKS = builder.defineInRange("maxCadenceStacks", 8, 1, 20);

        addComment(builder,
                "【群魂送葬】「送葬奏鸣」持续时间（tick，20 tick = 1 秒），范围：20-1200，推荐：160");
        CADENCE_DURATION_TICKS = builder.defineInRange("cadenceDurationTicks", 160, 20, 1200);

        addComment(builder,
                "【群魂送葬】每层「送葬奏鸣」提供的攻击速度加成比例，范围：0.0-1.0，推荐：0.08（+8%/层）");
        ATTACK_SPEED_PER_STACK = builder.defineInRange("attackSpeedPerStack", 0.08D, 0.0D, 1.0D);

        addComment(builder,
                "【群魂送葬】每层「送葬奏鸣」提供的护甲与韧性穿透比例，范围：0.0-0.5，推荐：0.075（7.5%/层）");
        ARMOR_PENETRATION_PER_STACK = builder.defineInRange("armorPenetrationPerStack", 0.075D, 0.0D, 0.5D);

        addComment(builder,
                "【群魂送葬】镰刀横扫引爆周围精魂所需的最低攻击蓄力比例，范围：0.1-1.0，推荐：0.85");
        MIN_CHARGE_FOR_SWEEP = builder.defineInRange("minChargeForSweep", 0.85D, 0.1D, 1.0D);

        addComment(builder,
                "【群魂送葬】镰刀蓄力横扫引爆周围悬浮精魂的检索半径（格），范围：1.5-24.0，推荐：7.5");
        SWEEP_DETONATE_RADIUS = builder.defineInRange("sweepDetonateRadius", 7.5D, 1.5D, 24.0D);

        addComment(builder,
                "【群魂送葬】每枚精魂引爆时的属性连锁波及半径（格），范围：1.5-20.0，推荐：6.5");
        CHAIN_EFFECT_RADIUS = builder.defineInRange("chainEffectRadius", 6.5D, 1.5D, 20.0D);

        // --- 1. 邪恶精魂（邪恶破甲） ---
        addComment(builder, "【邪恶精魂·邪恶破甲】单枚引爆造成的攻击力倍率伤害，范围：0.0-10.0，推荐：0.75");
        WICKED_BURST_ATTACK_MULTIPLIER = builder.defineInRange("wickedBurstAttackMultiplier", 0.75D, 0.0D, 10.0D);

        addComment(builder, "【邪恶精魂·邪恶破甲】每层削减目标护甲的比例，范围：0.0-0.5，推荐：0.15（-15%/层）");
        WICKED_ARMOR_REDUCTION_PER_STACK = builder.defineInRange("wickedArmorReductionPerStack", 0.15D, 0.0D, 0.5D);

        addComment(builder, "【邪恶精魂·邪恶破甲】每层使目标受到的伤害提高比例，范围：0.0-1.0，推荐：0.08（+8%/层）");
        WICKED_VULNERABILITY_PER_STACK = builder.defineInRange("wickedVulnerabilityPerStack", 0.08D, 0.0D, 1.0D);

        addComment(builder, "【邪恶精魂·邪恶破甲】最大叠加层数，范围：1-12，推荐：4");
        WICKED_MAX_STACKS = builder.defineInRange("wickedMaxStacks", 4, 1, 12);

        addComment(builder, "【邪恶精魂·邪恶破甲】持续时间（tick），范围：20-1200，推荐：120");
        WICKED_DURATION_TICKS = builder.defineInRange("wickedDurationTicks", 120, 20, 1200);

        // --- 2. 神圣精魂（神圣净血） ---
        addComment(builder, "【神圣精魂·神圣净血】单枚引爆回复玩家最大生命值的比例，范围：0.0-1.0，推荐：0.05");
        SACRED_HEAL_MAX_HP_RATIO = builder.defineInRange("sacredHealMaxHpRatio", 0.05D, 0.0D, 1.0D);

        addComment(builder, "【神圣精魂·神圣净血】单枚引爆额外回复的固定生命值，范围：0.0-200.0，推荐：2.0");
        SACRED_FLAT_HEAL = builder.defineInRange("sacredFlatHeal", 2.0D, 0.0D, 200.0D);

        addComment(builder, "【神圣精魂·神圣净血】单枚引爆驱散玩家负面状态的数量，范围：0-10，推荐：1");
        SACRED_CLEANSE_COUNT = builder.defineInRange("sacredCleanseCount", 1, 0, 10);

        addComment(builder, "【神圣精魂·神圣净血】单枚引爆对周围敌人造成其最大生命值比例伤害，范围：0.0-0.5，推荐：0.025");
        SACRED_TARGET_MAX_HP_DAMAGE_RATIO = builder.defineInRange("sacredTargetMaxHpDamageRatio", 0.025D, 0.0D, 0.5D);

        addComment(builder, "【神圣精魂·神圣净血】单枚引爆的最大生命比例伤害上限，范围：1.0-10000.0，推荐：90.0");
        SACRED_MAX_DAMAGE_PER_SPIRIT = builder.defineInRange("sacredMaxDamagePerSpirit", 90.0D, 1.0D, 10000.0D);

        // --- 3. 奥术精魂（奥术轰炸） ---
        addComment(builder, "【奥术精魂·奥术轰炸】单枚引爆的基础魔法伤害，范围：0.0-500.0，推荐：6.0");
        ARCANE_BOMBARD_BASE_DAMAGE = builder.defineInRange("arcaneBombardBaseDamage", 6.0D, 0.0D, 500.0D);

        addComment(builder, "【奥术精魂·奥术轰炸】单枚引爆附加的玩家攻击力倍率，范围：0.0-10.0，推荐：1.65");
        ARCANE_BOMBARD_ATTACK_MULTIPLIER = builder.defineInRange("arcaneBombardAttackMultiplier", 1.65D, 0.0D, 10.0D);

        // --- 4. 狱火精魂（狱火焚脉） ---
        addComment(builder, "【狱火精魂·狱火焚脉】单枚引爆造成的攻击力倍率伤害，范围：0.0-10.0，推荐：1.10");
        INFERNAL_ATTACK_MULTIPLIER = builder.defineInRange("infernalAttackMultiplier", 1.10D, 0.0D, 10.0D);

        addComment(builder, "【狱火精魂·狱火焚脉】单枚引爆点燃敌人的持续秒数，范围：1-60，推荐：6");
        INFERNAL_BURN_SECONDS = builder.defineInRange("infernalBurnSeconds", 6, 1, 60);

        addComment(builder, "【狱火精魂·狱火焚脉】对处于燃烧状态的目标额外造成其已损失生命值比例伤害，范围：0.0-0.5，推荐：0.03（3%）");
        INFERNAL_MISSING_HP_RATIO = builder.defineInRange("infernalMissingHpRatio", 0.03D, 0.0D, 0.5D);

        addComment(builder, "【狱火精魂·狱火焚脉】单枚已损生命比例附加伤害上限，范围：1.0-10000.0，推荐：120.0");
        INFERNAL_MAX_BONUS_DAMAGE_PER_SPIRIT = builder.defineInRange("infernalMaxBonusDamagePerSpirit", 120.0D, 1.0D, 10000.0D);

        // --- 5. 大地精魂（大地震垒） ---
        addComment(builder, "【大地精魂·大地震垒】单枚引爆造成的攻击力倍率伤害（附带击退与迟缓），范围：0.0-10.0，推荐：0.90");
        EARTHEN_ATTACK_MULTIPLIER = builder.defineInRange("earthenAttackMultiplier", 0.90D, 0.0D, 10.0D);

        addComment(builder, "【大地精魂·大地震垒】单枚引爆为玩家转化的伤害吸收护盾（自身最大生命值比例），范围：0.0-1.0，推荐：0.08（8%）");
        EARTHEN_SHIELD_MAX_HP_RATIO = builder.defineInRange("earthenShieldMaxHpRatio", 0.08D, 0.0D, 1.0D);

        addComment(builder, "【大地精魂·大地震垒】岩甲护盾叠加的最大生命值比例上限，范围：0.05-2.0，推荐：0.40（40%）");
        EARTHEN_MAX_SHIELD_MAX_HP_RATIO = builder.defineInRange("earthenMaxShieldMaxHpRatio", 0.40D, 0.05D, 2.0D);

        addComment(builder, "【大地精魂·大地震垒】岩甲护盾与敌人迟缓持续时间（tick），范围：20-1200，推荐：120");
        EARTHEN_DURATION_TICKS = builder.defineInRange("earthenDurationTicks", 120, 20, 1200);

        // --- 6. 澄空精魂（澄空裂风） ---
        addComment(builder, "【澄空精魂·澄空裂风】单枚引爆造成的攻击力倍率伤害，范围：0.0-10.0，推荐：0.85");
        AERIAL_ATTACK_MULTIPLIER = builder.defineInRange("aerialAttackMultiplier", 0.85D, 0.0D, 10.0D);

        addComment(builder, "【澄空精魂·澄空裂风】风旋将周围敌人向引爆中心聚拢牵引的力度，范围：0.0-3.0，推荐：0.55");
        AERIAL_PULL_STRENGTH = builder.defineInRange("aerialPullStrength", 0.55D, 0.0D, 3.0D);

        addComment(builder, "【澄空精魂·澄空裂风】每层赋予玩家的移动速度加成比例，范围：0.0-1.0，推荐：0.12（+12%/层）");
        AERIAL_SPEED_PER_STACK = builder.defineInRange("aerialSpeedPerStack", 0.12D, 0.0D, 1.0D);

        addComment(builder, "【澄空精魂·澄空裂风】玩家疾风移速最大叠加层数，范围：1-10，推荐：3");
        AERIAL_MAX_STACKS = builder.defineInRange("aerialMaxStacks", 3, 1, 10);

        addComment(builder, "【澄空精魂·澄空裂风】疾风移速持续时间（tick），范围：20-1200，推荐：120");
        AERIAL_DURATION_TICKS = builder.defineInRange("aerialDurationTicks", 120, 20, 1200);

        // --- 7. 碧水精魂（碧水凝滞） ---
        addComment(builder, "【碧水精魂·碧水凝滞】单枚引爆造成的攻击力倍率伤害，范围：0.0-10.0，推荐：0.80");
        AQUEOUS_ATTACK_MULTIPLIER = builder.defineInRange("aqueousAttackMultiplier", 0.80D, 0.0D, 10.0D);

        addComment(builder, "【碧水精魂·碧水凝滞】每层削减敌人攻击力与移动速度的比例，范围：0.0-0.4，推荐：0.15（-15%/层）");
        AQUEOUS_WEAKEN_SLOW_PER_STACK = builder.defineInRange("aqueousWeakenSlowPerStack", 0.15D, 0.0D, 0.4D);

        addComment(builder, "【碧水精魂·碧水凝滞】敌人寒潮凝滞最大叠加层数，范围：1-10，推荐：3");
        AQUEOUS_MAX_STACKS = builder.defineInRange("aqueousMaxStacks", 3, 1, 10);

        addComment(builder, "【碧水精魂·碧水凝滞】敌人寒潮凝滞持续时间（tick），范围：20-1200，推荐：120");
        AQUEOUS_DURATION_TICKS = builder.defineInRange("aqueousDurationTicks", 120, 20, 1200);

        // --- 8. 邪术精魂（邪术蚀魂） ---
        addComment(builder, "【邪术精魂·邪术蚀魂】单枚引爆造成的攻击力倍率伤害（附带灵灾静默、凋零与自身奥术回响），范围：0.0-10.0，推荐：1.25");
        ELDRITCH_ATTACK_MULTIPLIER = builder.defineInRange("eldritchAttackMultiplier", 1.25D, 0.0D, 10.0D);

        addComment(builder, "【邪术精魂·邪术蚀魂】静默、凋零与奥术回响持续时间（tick），范围：20-1200，推荐：100");
        ELDRITCH_EFFECT_DURATION_TICKS = builder.defineInRange("eldritchEffectDurationTicks", 100, 20, 1200);

        // --- 9. 幽影精魂（幽影断命） ---
        addComment(builder, "【幽影精魂·幽影断命】单枚引爆造成的攻击力倍率伤害，范围：0.0-20.0，推荐：2.20");
        UMBRAL_ATTACK_MULTIPLIER = builder.defineInRange("umbralAttackMultiplier", 2.20D, 0.0D, 20.0D);

        addComment(builder, "【幽影精魂·幽影断命】单枚引爆附加的目标最大生命值比例伤害，范围：0.0-0.5，推荐：0.04（4%）");
        UMBRAL_TARGET_MAX_HP_RATIO = builder.defineInRange("umbralTargetMaxHpRatio", 0.04D, 0.0D, 0.5D);

        addComment(builder, "【幽影精魂·幽影断命】单枚最大生命比例伤害上限，范围：1.0-10000.0，推荐：160.0");
        UMBRAL_MAX_HP_DAMAGE_CAP_PER_SPIRIT = builder.defineInRange("umbralMaxHpDamageCapPerSpirit", 160.0D, 1.0D, 10000.0D);

        addComment(builder, "【幽影精魂·幽影断命】对波及敌人施加失明与虚弱的持续时间（tick），范围：20-1200，推荐：100");
        UMBRAL_EFFECT_DURATION_TICKS = builder.defineInRange("umbralEffectDurationTicks", 100, 20, 1200);

        // ==================== 【饥渴灵枢】 ====================
        addComment(builder, "【饥渴灵枢】佩戴期间精魂是否禁止作为物品栏或精魂袋材料掉落");
        SUPPRESS_MATERIAL_SPIRIT_DROPS = builder.define("suppressMaterialSpiritDrops", true);

        addComment(builder, "【饥渴灵枢】击杀生物时在原位置转化为战场悬浮精魂的最大数量（0 表示不转化），范围：0-8，推荐：2");
        DEATH_SCATTER_SPIRITS_MAX = builder.defineInRange("deathScatterSpiritsMax", 2, 0, 8);

        addComment(builder, "【饥渴灵枢】悬浮精魂未被拾取或引爆的存活时限（tick，120 = 6.0 秒），超时将飞回原宿主，范围：20-1200");
        SPIRIT_EXPIRE_TICKS = builder.defineInRange("spiritExpireTicks", 120, 20, 1200);

        addComment(builder, "【饥渴灵枢】原宿主每吞回一枚精魂恢复自身最大生命值的比例，范围：0.0-1.0，推荐：0.025（2.5%）");
        HOST_DEVOUR_HEAL_MAX_HP_RATIO = builder.defineInRange("hostDevourHealMaxHpRatio", 0.025D, 0.0D, 1.0D);

        addComment(builder, "【饥渴灵枢】原宿主单枚精魂吞回的最大固定回血上限，范围：1.0-100000.0，推荐：150.0");
        HOST_DEVOUR_MAX_FLAT_HEAL = builder.defineInRange("hostDevourMaxFlatHeal", 150.0D, 1.0D, 100000.0D);

        addComment(builder, "【饥渴灵枢】原宿主吞回精魂叠加「噬魂狂暴」每层提高的攻击力比例，范围：0.0-2.0，推荐：0.10（+10%/层）");
        HOST_FRENZY_ATTACK_PER_STACK = builder.defineInRange("hostFrenzyAttackPerStack", 0.10D, 0.0D, 2.0D);

        addComment(builder, "【饥渴灵枢】原宿主吞回精魂叠加「噬魂狂暴」每层提高的移动速度比例，范围：0.0-1.0，推荐：0.08（+8%/层）");
        HOST_FRENZY_SPEED_PER_STACK = builder.defineInRange("hostFrenzySpeedPerStack", 0.08D, 0.0D, 1.0D);

        addComment(builder, "【饥渴灵枢】原宿主「噬魂狂暴」最大叠加层数，范围：1-16，推荐：4");
        HOST_FRENZY_MAX_STACKS = builder.defineInRange("hostFrenzyMaxStacks", 4, 1, 16);

        addComment(builder, "【饥渴灵枢】原宿主「噬魂狂暴」持续时间（tick），范围：20-1200，推荐：160");
        HOST_FRENZY_DURATION_TICKS = builder.defineInRange("hostFrenzyDurationTicks", 160, 20, 1200);

        SPEC = build(builder);
    }

    private UndertakerLanternConfig() {
    }
}
