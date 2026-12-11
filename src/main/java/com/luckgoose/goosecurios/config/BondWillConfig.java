package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 邦德的意志配置类。 */
public class BondWillConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue BONUS_PER_SECOND;
    public static final ForgeConfigSpec.DoubleValue MAX_BONUS;
    public static final ForgeConfigSpec.IntValue OUT_OF_COMBAT_TICKS;
    public static final ForgeConfigSpec.DoubleValue AIMING_PROGRESS_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue COOLDOWN_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.DoubleValue TIME_STOP_RADIUS;
    public static final ForgeConfigSpec.IntValue TIME_STOP_SCAN_INTERVAL;
    public static final ForgeConfigSpec.IntValue TIME_STOP_DURATION;

    static {
        ForgeConfigSpec.Builder b = ConfigUtil.builder("bond_will");
        BONUS_PER_SECOND = b.comment("伤害加成增长速率（每秒），范围：0.0-100.0，推荐：0.05-0.20")
                .defineInRange("bonusPerSecond", 0.10D, 0.0D, 100.0D);
        MAX_BONUS = b.comment("最大伤害加成，范围：0.0-100.0，推荐：0.3-1.0（1.0 表示 +100%）")
                .defineInRange("maxBonus", 0.50D, 0.0D, 100.0D);
        OUT_OF_COMBAT_TICKS = b.comment("脱离战斗所需时间（tick），范围：0-6000，推荐：60-200")
                .defineInRange("outOfCombatTicks", 100, 0, 6000);
        AIMING_PROGRESS_THRESHOLD = b.comment("触发隐身所需的瞄准进度，范围：0.0-1.0，推荐：0.8-0.95")
                .defineInRange("aimingProgressThreshold", 0.90D, 0.0D, 1.0D);
        COOLDOWN_DAMAGE_REDUCTION = b.comment("冷却期间的伤害削减比例，范围：0.0-1.0，推荐：0.5-0.9")
                .defineInRange("cooldownDamageReduction", 0.90D, 0.0D, 1.0D);
        TIME_STOP_RADIUS = b.comment("时停效果半径（方块），范围：8.0-128.0，推荐：30.0-64.0")
                .defineInRange("timeStopRadius", 30.0D, 8.0D, 128.0D);
        TIME_STOP_SCAN_INTERVAL = b.comment("时停扫描间隔（tick），范围：1-20，推荐：4-8")
                .defineInRange("timeStopScanInterval", 4, 1, 20);
        TIME_STOP_DURATION = b.comment("时停持续时间（tick），范围：20-1200，推荐：100-400")
                .defineInRange("timeStopDuration", 200, 20, 1200);
        SPEC = ConfigUtil.build(b);
    }

    public record Params(
            double bonusPerSecond,
            double maxBonus,
            int outOfCombatTicks,
            double aimingProgressThreshold,
            double cooldownDamageReduction,
            double timeStopRadius,
            int timeStopDuration
    ) {
        private static final Params DEFAULTS = new Params(0.10D, 0.50D, 100, 0.90D, 0.90D, 30.0D, 200);
        public static Params defaults() { return DEFAULTS; }
        public static Params fromConfig() { return SYNCED.fromConfig(); }
    }

    private static final ConfigUtil.SyncedParams<Params> SYNCED = new ConfigUtil.SyncedParams<>(
            SPEC, Params.DEFAULTS, () -> new Params(
                    BONUS_PER_SECOND.get(), MAX_BONUS.get(), OUT_OF_COMBAT_TICKS.get(),
                    AIMING_PROGRESS_THRESHOLD.get(), COOLDOWN_DAMAGE_REDUCTION.get(),
                    TIME_STOP_RADIUS.get(), TIME_STOP_DURATION.get()));

    public static int timeStopScanInterval() { return ConfigUtil.get(SPEC, TIME_STOP_SCAN_INTERVAL); }
    public static void invalidateCache() { SYNCED.invalidate(); }
    public static void setClientSyncedParams(Params params) { SYNCED.setClientSynced(params); }
    public static void clearClientSyncedParams() { SYNCED.clearClientSynced(); }
    public static Params effective() { return SYNCED.effective(); }
}
