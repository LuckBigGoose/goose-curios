package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** 赛博精神病配置类。 */
public class CyberPsychosisConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue INITIAL_CHANCE;
    public static final ForgeConfigSpec.DoubleValue CHANCE_INCREMENT;
    public static final ForgeConfigSpec.DoubleValue MAX_CHANCE;
    public static final ForgeConfigSpec.DoubleValue LUCK_PER_PENALTY_STEP;
    public static final ForgeConfigSpec.DoubleValue INITIAL_CHANCE_REDUCTION_PER_STEP;
    public static final ForgeConfigSpec.IntValue RESET_AFTER_TICKS;

    static {
        ForgeConfigSpec.Builder b = ConfigUtil.builder("cyber_psychosis");
        INITIAL_CHANCE = b.comment("初始爆头概率，范围：0.0-1.0，推荐：0.3-0.6")
                .defineInRange("initialChance", 0.50D, 0.0D, 1.0D);
        CHANCE_INCREMENT = b.comment("每次未爆头增加的爆头概率，范围：0.0-0.5，推荐：0.05-0.15")
                .defineInRange("chanceIncrement", 0.10D, 0.0D, 0.5D);
        MAX_CHANCE = b.comment("最大爆头概率，范围：0.0-1.0，推荐：0.6-1.0")
                .defineInRange("maxChance", 0.80D, 0.0D, 1.0D);
        LUCK_PER_PENALTY_STEP = b.comment("每达到多少点幸运值计算一档调整，范围：0.01-1000.00，推荐：1.00")
                .defineInRange("luckPerPenaltyStep", 1.00D, 0.01D, 1000.00D);
        INITIAL_CHANCE_REDUCTION_PER_STEP = b.comment("每档调整的初始爆头累计值，范围：0.00-1.00，推荐：0.10")
                .defineInRange("initialChanceReductionPerStep", 0.10D, 0.00D, 1.00D);
        RESET_AFTER_TICKS = b.comment("累计概率重置时间（tick），范围：0-6000，推荐：100-400")
                .defineInRange("resetAfterTicks", 200, 0, 6000);
        SPEC = ConfigUtil.build(b);
    }

    public record Params(
            double initialChance,
            double chanceIncrement,
            double maxChance,
            double luckPerPenaltyStep,
            double initialChanceReductionPerStep,
            int resetAfterTicks
    ) {
        private static final Params DEFAULTS = new Params(0.50D, 0.10D, 0.80D, 1.00D, 0.10D, 200);
        public static Params defaults() { return DEFAULTS; }
        public static Params fromConfig() { return SYNCED.fromConfig(); }
    }

    private static final ConfigUtil.SyncedParams<Params> SYNCED = new ConfigUtil.SyncedParams<>(
            SPEC, Params.DEFAULTS, () -> new Params(
                    INITIAL_CHANCE.get(), CHANCE_INCREMENT.get(), MAX_CHANCE.get(),
                    LUCK_PER_PENALTY_STEP.get(), INITIAL_CHANCE_REDUCTION_PER_STEP.get(), RESET_AFTER_TICKS.get()));

    public static void invalidateCache() { SYNCED.invalidate(); }
    public static void setClientSyncedParams(Params params) { SYNCED.setClientSynced(params); }
    public static void clearClientSyncedParams() { SYNCED.clearClientSynced(); }
    public static Params effective() { return SYNCED.effective(); }
}
