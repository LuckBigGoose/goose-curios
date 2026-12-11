package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 九魔·九厄配置类（含服务端参数缓存与联机客户端同步快照）。 */
public class NineCalamitiesConfig {

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.IntValue MAX_WANDS;
    public static final ForgeConfigSpec.DoubleValue FIRST_WAND_BONUS_PERCENT;
    public static final ForgeConfigSpec.DoubleValue BONUS_DECAY_PER_WAND_PERCENT;
    public static final ForgeConfigSpec.DoubleValue MIN_WAND_BONUS_PERCENT;
    public static final ForgeConfigSpec.DoubleValue CAST_BONUS_PER_LAYER_PERCENT;
    public static final ForgeConfigSpec.IntValue CAST_BONUS_DURATION_TICKS;
    public static final ForgeConfigSpec.DoubleValue PRIMARY_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SECONDARY_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue SECONDARY_SOUL_COST_MULTIPLIER;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> FOCUS_BLACKLIST;

    static {
        ForgeConfigSpec.Builder b = ConfigUtil.builder("nine_demons_nine_calamities");
        MAX_WANDS = b.comment("快捷栏中计算的最大魔杖种类数（含主手，悬浮副魔杖上限为 max_wands - 1），范围：1-9")
                .defineInRange("max_wands", 9, 1, 9);
        FIRST_WAND_BONUS_PERCENT = b.comment("第一根魔杖的基础加成（百分比），范围：0-50")
                .defineInRange("first_wand_bonus_percent", 9.0D, 0.0D, 50.0D);
        BONUS_DECAY_PER_WAND_PERCENT = b.comment("每增加一根魔杖的加成衰减（百分比），范围：0-10")
                .defineInRange("bonus_decay_per_wand_percent", 1.0D, 0.0D, 10.0D);
        MIN_WAND_BONUS_PERCENT = b.comment("单根魔杖的最小加成（百分比），范围：0-10")
                .defineInRange("min_wand_bonus_percent", 1.0D, 0.0D, 10.0D);
        CAST_BONUS_PER_LAYER_PERCENT = b.comment("施法共振：每叠加一层流派提供的额外伤害加成（百分比），范围：0-50")
                .defineInRange("cast_bonus_per_layer_percent", 5.0D, 0.0D, 50.0D);
        CAST_BONUS_DURATION_TICKS = b.comment("施法加成持续时间（tick），范围：1-72000")
                .defineInRange("cast_bonus_duration_ticks", 100, 1, 72000);
        PRIMARY_DAMAGE_MULTIPLIER = b.comment("主手魔杖伤害倍率，范围：0.0-10.0")
                .defineInRange("primary_damage_multiplier", 1.0D, 0.0D, 10.0D);
        SECONDARY_DAMAGE_MULTIPLIER = b.comment("悬浮副魔杖一同释放时的伤害倍率，范围：0.0-10.0")
                .defineInRange("secondary_damage_multiplier", 0.5D, 0.0D, 10.0D);
        SECONDARY_SOUL_COST_MULTIPLIER = b.comment("悬浮副魔杖一同释放时的灵魂能量消耗倍率，范围：0.0-5.0")
                .defineInRange("secondary_soul_cost_multiplier", 1.0D, 0.0D, 5.0D);
        FOCUS_BLACKLIST = b.comment("悬浮副魔杖聚晶黑名单（如 \"goety:recall_focus\"），默认留空")
                .defineListAllowEmpty(List.of("focus_blacklist"), List::of, o -> o instanceof String s && !s.isBlank());
        SPEC = ConfigUtil.build(b);
    }

    public record Params(
            int maxWands,
            double firstWandBonusPercent,
            double bonusDecayPerWandPercent,
            double minWandBonusPercent,
            double castBonusPerLayerPercent,
            int castBonusDurationTicks,
            double primaryDamageMultiplier,
            double secondaryDamageMultiplier,
            double secondarySoulCostMultiplier,
            Set<String> focusBlacklist
    ) {
        private static final Params DEFAULTS = new Params(9, 9.0D, 1.0D, 1.0D, 5.0D, 100, 1.0D, 0.5D, 1.0D, Set.of());

        public Params {
            focusBlacklist = normalizeBlacklist(focusBlacklist);
        }

        public Params(int maxWands, double firstWandBonusPercent, double bonusDecayPerWandPercent,
                      double minWandBonusPercent, double castBonusPerLayerPercent, int castBonusDurationTicks) {
            this(maxWands, firstWandBonusPercent, bonusDecayPerWandPercent, minWandBonusPercent,
                    castBonusPerLayerPercent, castBonusDurationTicks, 1.0D, 0.5D, 1.0D, Set.of());
        }

        public static Params defaults() { return DEFAULTS; }
        public static Params fromConfig() { return SYNCED.fromConfig(); }

        public boolean isFocusBlacklisted(@Nullable String focusId) {
            if (focusId == null || focusId.isBlank() || focusBlacklist.isEmpty()) return false;
            return focusBlacklist.contains(focusId.trim().toLowerCase(Locale.ROOT));
        }

        public static Set<String> normalizeBlacklist(@Nullable Collection<? extends String> raw) {
            if (raw == null || raw.isEmpty()) return Set.of();
            Set<String> out = new LinkedHashSet<>();
            for (String entry : raw) {
                if (entry != null) {
                    String trimmed = entry.trim().toLowerCase(Locale.ROOT);
                    if (!trimmed.isEmpty()) out.add(trimmed);
                }
            }
            return Collections.unmodifiableSet(out);
        }
    }

    private static final ConfigUtil.SyncedParams<Params> SYNCED = new ConfigUtil.SyncedParams<>(
            SPEC, Params.DEFAULTS, () -> new Params(
                    MAX_WANDS.get(), FIRST_WAND_BONUS_PERCENT.get(), BONUS_DECAY_PER_WAND_PERCENT.get(),
                    MIN_WAND_BONUS_PERCENT.get(), CAST_BONUS_PER_LAYER_PERCENT.get(), CAST_BONUS_DURATION_TICKS.get(),
                    PRIMARY_DAMAGE_MULTIPLIER.get(), SECONDARY_DAMAGE_MULTIPLIER.get(),
                    SECONDARY_SOUL_COST_MULTIPLIER.get(), Params.normalizeBlacklist(FOCUS_BLACKLIST.get())));

    public static void invalidateCache() { SYNCED.invalidate(); }
    public static void setClientSyncedParams(@Nullable Params params) { SYNCED.setClientSynced(params); }
    public static void clearClientSyncedParams() { SYNCED.clearClientSynced(); }
    public static Params getClientParams() { return SYNCED.effective(); }
}
