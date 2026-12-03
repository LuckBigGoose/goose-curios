package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * 枪巫的机匣（gun_witchs_receiver）配置 —— 面向《勇者之章Ⅲ》生态深度定制
 */
public final class GunWitchsReceiverConfig extends BaseGooseConfig {

    private static final String SECTION_OFFHAND = "offhand_attunement_and_infusion";
    private static final String SECTION_GUN_TYPES = "gun_archetypes";
    private static final String SECTION_PRESSURE = "arcane_breech_pressure";

    public static final ForgeConfigSpec SPEC;

    // 副手同调与枪伤融咒
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FOCUS_BLACKLIST;
    public static final ForgeConfigSpec.DoubleValue GUN_DAMAGE_CONVERSION_RATIO;
    public static final ForgeConfigSpec.DoubleValue WAND_BASE_SPELL_BONUS;
    public static final ForgeConfigSpec.DoubleValue MATCHING_STAFF_SPELL_BONUS;
    public static final ForgeConfigSpec.DoubleValue MATCHING_STAFF_CONVERSION_BONUS;

    // 1. 狙击枪 / 精确射手
    public static final ForgeConfigSpec.IntValue SNIPER_MAX_ADS_TICKS;
    public static final ForgeConfigSpec.DoubleValue SNIPER_BASE_SPELL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SNIPER_MAX_ADS_BONUS;
    public static final ForgeConfigSpec.DoubleValue SNIPER_ADS_HEADSHOT_BONUS;
    public static final ForgeConfigSpec.DoubleValue SNIPER_HEADSHOT_CRITICAL_MULT;
    public static final ForgeConfigSpec.DoubleValue SNIPER_HEADSHOT_HEAT_VENT;

    // 2. 步枪 / 冲锋枪 / 机枪
    public static final ForgeConfigSpec.IntValue RIFLE_HITS_PER_SPELL;
    public static final ForgeConfigSpec.IntValue SMG_MG_HITS_PER_SPELL;
    public static final ForgeConfigSpec.IntValue RAPID_SPELL_MIN_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue RAPID_MARK_VULN_PER_STACK;
    public static final ForgeConfigSpec.IntValue RAPID_MARK_MAX_STACKS;
    public static final ForgeConfigSpec.DoubleValue RAPID_ADAPTATION_BREAKER_RATIO;

    // 3. 霰弹枪
    public static final ForgeConfigSpec.IntValue SHOTGUN_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue SHOTGUN_FAN_PROJECTILE_COUNT;
    public static final ForgeConfigSpec.DoubleValue SHOTGUN_SPELL_BONUS_PER_PELLET;
    public static final ForgeConfigSpec.DoubleValue SHOTGUN_CLOSE_RANGE_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue SHOTGUN_CLOSE_ARMOR_PENETRATION;

    // 4. 手枪 / 左轮 & 5. 重武器
    public static final ForgeConfigSpec.IntValue PISTOL_HITS_PER_SPELL;
    public static final ForgeConfigSpec.IntValue PISTOL_MIN_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue PISTOL_QUICKDRAW_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue PISTOL_QUICKDRAW_SPELL_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PISTOL_FOLLOWUP_BULLET_BONUS;
    public static final ForgeConfigSpec.DoubleValue RPG_PULL_RADIUS_BLOCKS;
    public static final ForgeConfigSpec.DoubleValue RPG_SPELL_MULTIPLIER;

    // 魔导膛压：越冷增压、红温燃血、炸膛融毁与杖铳契约
    public static final ForgeConfigSpec.BooleanValue BLOCK_DIRECT_WAND_CAST;
    public static final ForgeConfigSpec.DoubleValue BASE_HEAT_PER_CAST;
    public static final ForgeConfigSpec.DoubleValue SPELL_WEIGHT_HEAT_SCALE;
    public static final ForgeConfigSpec.DoubleValue MAX_HEAT_PER_SINGLE_CAST;
    public static final ForgeConfigSpec.DoubleValue HEAT_COOL_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue REDLINE_HEAT_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue REDLINE_MAX_DAMAGE_BONUS;
    public static final ForgeConfigSpec.DoubleValue REDLINE_MAX_HP_BURN_RATIO;
    public static final ForgeConfigSpec.DoubleValue MELTDOWN_MAX_HP_BURN_RATIO;
    public static final ForgeConfigSpec.IntValue MELTDOWN_LOCK_TICKS;
    public static final ForgeConfigSpec.DoubleValue UNATTUNED_GUN_DAMAGE_PENALTY;
    public static final ForgeConfigSpec.DoubleValue NON_GUN_DIRECT_DAMAGE_PENALTY;

    public static final List<String> DEFAULT_BLACKLIST = List.of(
            "goety:recall_focus",
            "goety:call_focus",
            "goety:troop_focus",
            "goety:command_focus",
            "goety:order_focus",
            "goety:ender_chest_focus",
            "goety:crafting_focus",
            "goety:Illusion_focus",
            "goety:illusion_focus"
    );

    static {
        ForgeConfigSpec.Builder builder = createBuilder(SECTION_OFFHAND);

        addComment(builder,
                "非召唤类聚晶黑名单（填入聚晶物品注册名，例如 goety:ender_chest_focus）。",
                "注：所有召唤类与随从调度类聚晶在底层已固定禁用。");
        FOCUS_BLACKLIST = builder.defineListAllowEmpty(
                List.of("focusBlacklist"),
                () -> DEFAULT_BLACKLIST,
                o -> o instanceof String s && !s.isBlank()
        );

        addComment(builder, "【枪伤融咒】触发法术的那一发实际枪械伤害（含爆头与全弹丸总伤）按多少比例转化为副手法术附加伤害（0.55 = 55%）");
        GUN_DAMAGE_CONVERSION_RATIO = builder.defineInRange("gunDamageConversionRatio", 0.55D, 0.0D, 5.0D);

        addComment(builder, "副手握持任意诡厄魔杖/法杖（而非裸拿聚晶）时提供的法术伤害加成（0.15 = +15%）");
        WAND_BASE_SPELL_BONUS = builder.defineInRange("wandBaseSpellBonus", 0.15D, 0.0D, 3.0D);

        addComment(builder, "副手握持同流派诡厄法杖时，解锁原版进阶形态并额外提供的法术伤害加成（0.35 = +35%）与 20% 膛温减免");
        MATCHING_STAFF_SPELL_BONUS = builder.defineInRange("matchingStaffSpellBonus", 0.35D, 0.0D, 5.0D);

        addComment(builder, "副手握持同流派法杖时额外提升的枪伤融咒转化比例（0.25 = 额外 +25%，合计 80%）");
        MATCHING_STAFF_CONVERSION_BONUS = builder.defineInRange("matchingStaffConversionBonus", 0.25D, 0.0D, 3.0D);

        builder.pop();
        builder.push(SECTION_GUN_TYPES);

        addComment(builder, "【狙击枪】右键开镜魔导充能达到满额所需时间（tick，24 = 1.2 秒；不开镜也可随时瞬发触发）");
        SNIPER_MAX_ADS_TICKS = builder.defineInRange("sniperMaxAdsTicks", 24, 6, 120);

        addComment(builder, "【狙击枪】腰射/瞬狙时的基础法术倍率（1.20 = 120%）");
        SNIPER_BASE_SPELL_MULTIPLIER = builder.defineInRange("sniperBaseSpellMultiplier", 1.20D, 0.5D, 5.0D);

        addComment(builder, "【狙击枪】开镜充能满额时额外平滑叠加的法术倍率（0.90 = 满蓄 210%）");
        SNIPER_MAX_ADS_BONUS = builder.defineInRange("sniperMaxAdsBonus", 0.90D, 0.0D, 5.0D);

        addComment(builder, "【狙击枪】开镜充能满额时，为该发子弹本体额外附加的爆头倍率加成（0.35 = +35% 爆头倍率）");
        SNIPER_ADS_HEADSHOT_BONUS = builder.defineInRange("sniperAdsHeadshotBonus", 0.35D, 0.0D, 3.0D);

        addComment(builder, "【狙击枪】触发爆头（含赛博精神病）时的【颅裂双咏】法术暴击独立乘区（1.45 = 145%）");
        SNIPER_HEADSHOT_CRITICAL_MULT = builder.defineInRange("sniperHeadshotCriticalMult", 1.45D, 1.0D, 4.0D);

        addComment(builder, "【狙击枪】触发爆头时瞬间泄去的膛温点数（30.0 = 立即降低 30% 膛温，并跳过拉栓/返还 50% 充能）");
        SNIPER_HEADSHOT_HEAT_VENT = builder.defineInRange("sniperHeadshotHeatVent", 30.0D, 0.0D, 100.0D);

        addComment(builder, "【步枪】每累计命中多少发引爆蚀魔弹痕并射出高速副手法术（爆头计 2 发）");
        RIFLE_HITS_PER_SPELL = builder.defineInRange("rifleHitsPerSpell", 4, 1, 20);

        addComment(builder, "【冲锋枪/机枪】每累计命中多少发引爆蚀魔弹痕并射出高速副手法术（爆头计 2 发）");
        SMG_MG_HITS_PER_SPELL = builder.defineInRange("smgMgHitsPerSpell", 6, 1, 30);

        addComment(builder, "【步枪/冲锋枪/机枪】触发副手法术的最小防卡顿节流间隔（tick，7 = 0.35 秒）");
        RAPID_SPELL_MIN_COOLDOWN_TICKS = builder.defineInRange("rapidSpellMinCooldownTicks", 7, 2, 60);

        addComment(builder, "【步枪/冲锋枪/机枪】每层【蚀魔弹痕】使目标承受的副手法术伤害加深比例（0.06 = +6%/层）");
        RAPID_MARK_VULN_PER_STACK = builder.defineInRange("rapidMarkVulnPerStack", 0.06D, 0.0D, 0.5D);

        addComment(builder, "【步枪/冲锋枪/机枪】【蚀魔弹痕】最大叠层上限（默认 10 层 = 最高 +60% 法术易伤）");
        RAPID_MARK_MAX_STACKS = builder.defineInRange("rapidMarkMaxStacks", 10, 1, 30);

        addComment(builder, "【步枪/冲锋枪/机枪】引爆弹痕时，按累计枪伤转化异源元素破甲冲击的比例（用于击穿勇3适应词条，0.35 = 35%）");
        RAPID_ADAPTATION_BREAKER_RATIO = builder.defineInRange("rapidAdaptationBreakerRatio", 0.35D, 0.0D, 2.0D);

        addComment(builder, "【霰弹枪】单次聚能爆发的防卡顿节拍间隔（tick，14 = 0.7 秒）");
        SHOTGUN_COOLDOWN_TICKS = builder.defineInRange("shotgunCooldownTicks", 14, 4, 100);

        addComment(builder, "【霰弹枪】副手为投射物类聚晶时，从枪口水平扇形齐射的加速魔弹数量（默认 3 发）");
        SHOTGUN_FAN_PROJECTILE_COUNT = builder.defineInRange("shotgunFanProjectileCount", 3, 1, 5);

        addComment(builder, "【霰弹枪】同一次射击每命中 1 颗弹丸额外提升的法术强度与范围比例（0.16 = +16%/颗）");
        SHOTGUN_SPELL_BONUS_PER_PELLET = builder.defineInRange("shotgunSpellBonusPerPellet", 0.16D, 0.02D, 1.0D);

        addComment(builder, "【霰弹枪】判定为贴脸碎甲轰杀并赋予近身护盾/霸体的最大距离（格）");
        SHOTGUN_CLOSE_RANGE_BLOCKS = builder.defineInRange("shotgunCloseRangeBlocks", 7.0D, 2.0D, 20.0D);

        addComment(builder, "【霰弹枪】贴脸距离内轰中时，副手法术获得的护甲穿透比例（0.50 = 无视 50% 护甲）");
        SHOTGUN_CLOSE_ARMOR_PENETRATION = builder.defineInRange("shotgunCloseArmorPenetration", 0.50D, 0.0D, 0.90D);

        addComment(builder, "【手枪/左轮】常规点射每命中多少发触发 1 次副手法术（爆头 1 发即发）");
        PISTOL_HITS_PER_SPELL = builder.defineInRange("pistolHitsPerSpell", 2, 1, 10);

        addComment(builder, "【手枪/左轮】触发副手法术的最小节拍间隔（tick，6 = 0.3 秒）");
        PISTOL_MIN_COOLDOWN_TICKS = builder.defineInRange("pistolMinCooldownTicks", 6, 2, 40);

        addComment(builder, "【手枪/左轮】【快拔死眼】切枪首击强化效果的内置冷却时间（tick，60 = 3.0 秒）");
        PISTOL_QUICKDRAW_COOLDOWN_TICKS = builder.defineInRange("pistolQuickdrawCooldownTicks", 60, 20, 300);

        addComment(builder, "【手枪/左轮】【快拔死眼】切枪首击必定爆头并零热量释放副手法术的倍率（2.00 = 200%）");
        PISTOL_QUICKDRAW_SPELL_MULTIPLIER = builder.defineInRange("pistolQuickdrawSpellMultiplier", 2.00D, 1.0D, 5.0D);

        addComment(builder, "【手枪/左轮】【双响回环】释放副手法术后，下一发手枪子弹获得的无视护甲魔导增伤比例（0.60 = +60%）");
        PISTOL_FOLLOWUP_BULLET_BONUS = builder.defineInRange("pistolFollowupBulletBonus", 0.60D, 0.0D, 3.0D);

        addComment(builder, "【重武器/爆炸枪】落点【湮灭奇点】向心强聚周围敌人的半径（格，抵消爆炸炸飞）");
        RPG_PULL_RADIUS_BLOCKS = builder.defineInRange("rpgPullRadiusBlocks", 7.0D, 0.0D, 16.0D);

        addComment(builder, "【重武器/爆炸枪】落点奇点中心释放过载法术的倍率（2.40 = 240%）");
        RPG_SPELL_MULTIPLIER = builder.defineInRange("rpgSpellMultiplier", 2.40D, 0.5D, 6.0D);

        builder.pop();
        builder.push(SECTION_PRESSURE);

        addComment(builder, "佩戴期间是否禁止直接右键使用诡厄魔杖或聚晶手动施法");
        BLOCK_DIRECT_WAND_CAST = builder.define("blockDirectWandCast", true);

        addComment(builder, "【越冷增压】每次触发轻型无冷却聚晶的基础膛温增量（满分 100）");
        BASE_HEAT_PER_CAST = builder.defineInRange("baseHeatPerCast", 7.0D, 1.0D, 50.0D);

        addComment(builder, "【越冷增压】跳过聚晶原版读条与冷却所额外折算的膛温系数（原版大招冷却越长，单发升温越高）");
        SPELL_WEIGHT_HEAT_SCALE = builder.defineInRange("spellWeightHeatScale", 0.55D, 0.0D, 3.0D);

        addComment(builder, "【越冷增压】单次触发重型大招聚晶最多叠加的膛温上限（46.0 = 连发 2~3 次终极聚晶即达炸膛线）");
        MAX_HEAT_PER_SINGLE_CAST = builder.defineInRange("maxHeatPerSingleCast", 46.0D, 10.0D, 100.0D);

        addComment(builder, "停火后每秒自然散去的膛温点数（18.0 = 每秒降温 18%）");
        HEAT_COOL_PER_SECOND = builder.defineInRange("heatCoolPerSecond", 18.0D, 2.0D, 100.0D);

        addComment(builder, "进入【红温狂热】高压区的膛温阈值（60.0 = 60% 膛温以上增伤但燃血倍耗魂）");
        REDLINE_HEAT_THRESHOLD = builder.defineInRange("redlineHeatThreshold", 60.0D, 25.0D, 95.0D);

        addComment(builder, "【红温狂热】逼近满温时提供的最高额外总伤加成（0.40 = +40%）");
        REDLINE_MAX_DAMAGE_BONUS = builder.defineInRange("redlineMaxDamageBonus", 0.40D, 0.0D, 2.0D);

        addComment(builder, "【红温狂热】在红温区强行触发法术时，每次直接灼烧最大生命值的比例（0.06 = 6% 最大生命值）");
        REDLINE_MAX_HP_BURN_RATIO = builder.defineInRange("redlineMaxHpBurnRatio", 0.06D, 0.0D, 0.50D);

        addComment(builder, "【炸膛融毁】膛温打爆 100% 时直接反噬最大生命值的比例（0.25 = 25% 最大生命值）");
        MELTDOWN_MAX_HP_BURN_RATIO = builder.defineInRange("meltdownMaxHpBurnRatio", 0.25D, 0.05D, 0.90D);

        addComment(builder, "【炸膛融毁】炸膛后锁死开枪/施法并陷入破绽减伤的持续时间（tick，60 = 3.0 秒）");
        MELTDOWN_LOCK_TICKS = builder.defineInRange("meltdownLockTicks", 60, 10, 240);

        addComment(builder, "【杖铳契约】副手未持有效聚晶/魔杖或灵魂枯竭时，纯枪械伤害降低比例（0.40 = -40%）");
        UNATTUNED_GUN_DAMAGE_PENALTY = builder.defineInRange("unattunedGunDamagePenalty", 0.40D, 0.0D, 0.95D);

        addComment(builder, "【杖铳契约】佩戴期间使用近战刀剑、弓弩等非枪械非诡厄直伤的降低比例（0.50 = -50%）");
        NON_GUN_DIRECT_DAMAGE_PENALTY = builder.defineInRange("nonGunDirectDamagePenalty", 0.50D, 0.0D, 0.95D);

        SPEC = build(builder);
    }

    private GunWitchsReceiverConfig() {
    }
}
