package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 赛博精神病配置类
 */
public class CyberPsychosisConfig extends BaseGooseConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.DoubleValue INITIAL_CHANCE;
    public static final ForgeConfigSpec.DoubleValue CHANCE_INCREMENT;
    public static final ForgeConfigSpec.DoubleValue MAX_CHANCE;
    public static final ForgeConfigSpec.DoubleValue LUCK_PER_PENALTY_STEP;
    public static final ForgeConfigSpec.DoubleValue INITIAL_CHANCE_REDUCTION_PER_STEP;
    public static final ForgeConfigSpec.IntValue RESET_AFTER_TICKS;

    static {
        ForgeConfigSpec.Builder builder = createBuilder("cyber_psychosis");
        
        addComment(builder,
            "初始爆头概率，范围：0.0-1.0，推荐：0.3-0.6",
            "0.50 表示 50% 的初始爆头率");
        INITIAL_CHANCE = builder.defineInRange("initialChance", 0.50D, 0.0D, 1.0D);
        
        addComment(builder,
            "每次攻击增加的爆头概率（未爆头时），范围：0.0-0.5，推荐：0.05-0.15",
            "0.10 表示每次未爆头的攻击增加 10% 爆头率");
        CHANCE_INCREMENT = builder.defineInRange("chanceIncrement", 0.10D, 0.0D, 0.5D);
        
        addComment(builder,
            "最大爆头概率，范围：0.0-1.0，推荐：0.6-1.0",
            "0.80 表示最高 80% 爆头率");
        MAX_CHANCE = builder.defineInRange("maxChance", 0.80D, 0.0D, 1.0D);

        addComment(builder,
            "每达到多少点幸运值计算一档调整，范围：0.01-1000.00，推荐：1.00",
            "正幸运降低初始累计值，负幸运提高初始累计值");
        LUCK_PER_PENALTY_STEP = builder.defineInRange("luckPerPenaltyStep", 1.00D, 0.01D, 1000.00D);

        addComment(builder,
            "每档调整的初始爆头累计值，范围：0.00-1.00，推荐：0.10",
            "内部累计值允许低于 0，实际爆头概率仍限制在 0 到 maxChance");
        INITIAL_CHANCE_REDUCTION_PER_STEP = builder.defineInRange(
            "initialChanceReductionPerStep", 0.10D, 0.00D, 1.00D);
        
        addComment(builder,
            "累计概率重置时间（tick），范围：0-6000，推荐：100-400（5-20秒）",
            "20 tick = 1 秒，超过此时间未攻击则重置爆头率");
        RESET_AFTER_TICKS = builder.defineInRange("resetAfterTicks", 200, 0, 6000);
        
        SPEC = build(builder);
    }

    /** 服务端向客户端同步的赛博精神病关键配置参数（用于联机提示与服务端 TOML 一致）。 */
    public record Params(
            double initialChance,
            double chanceIncrement,
            double maxChance,
            double luckPerPenaltyStep,
            double initialChanceReductionPerStep,
            int resetAfterTicks
    ) {
        private static final Params DEFAULTS = new Params(0.50D, 0.10D, 0.80D, 1.00D, 0.10D, 200);

        public static Params defaults() {
            return DEFAULTS;
        }

        public static Params fromConfig() {
            Params cached = cachedServerParams;
            if (cached != null) {
                return cached;
            }
            if (!SPEC.isLoaded()) {
                return DEFAULTS;
            }
            Params loaded = new Params(
                    INITIAL_CHANCE.get(),
                    CHANCE_INCREMENT.get(),
                    MAX_CHANCE.get(),
                    LUCK_PER_PENALTY_STEP.get(),
                    INITIAL_CHANCE_REDUCTION_PER_STEP.get(),
                    RESET_AFTER_TICKS.get()
            );
            cachedServerParams = loaded;
            return loaded;
        }
    }

    private static volatile Params cachedServerParams;
    private static volatile Params clientSyncedParams;

    public static void invalidateCache() {
        cachedServerParams = null;
    }

    public static void setClientSyncedParams(Params params) {
        clientSyncedParams = params;
    }

    public static void clearClientSyncedParams() {
        clientSyncedParams = null;
    }

    public static Params effective() {
        Params synced = clientSyncedParams;
        return synced != null ? synced : Params.fromConfig();
    }
}
