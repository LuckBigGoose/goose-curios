package com.luckgoose.goosecurios.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 九魔·九厄配置类（含服务端参数缓存与联机客户端同步快照）
 */
public class NineCalamitiesConfig extends BaseGooseConfig {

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
        public Params {
            focusBlacklist = normalizeBlacklist(focusBlacklist);
        }

        public Params(
                int maxWands,
                double firstWandBonusPercent,
                double bonusDecayPerWandPercent,
                double minWandBonusPercent,
                double castBonusPerLayerPercent,
                int castBonusDurationTicks
        ) {
            this(maxWands, firstWandBonusPercent, bonusDecayPerWandPercent, minWandBonusPercent,
                    castBonusPerLayerPercent, castBonusDurationTicks, 1.0D, 0.5D, 1.0D, Set.of());
        }

        public static Params defaults() {
            return new Params(9, 9.0D, 1.0D, 1.0D, 5.0D, 100, 1.0D, 0.5D, 1.0D, Set.of());
        }

        public boolean isFocusBlacklisted(@Nullable String focusId) {
            if (focusId == null || focusId.isBlank() || focusBlacklist.isEmpty()) {
                return false;
            }
            return focusBlacklist.contains(focusId.trim().toLowerCase(Locale.ROOT));
        }

        public static Set<String> normalizeBlacklist(@Nullable Collection<? extends String> raw) {
            if (raw == null || raw.isEmpty()) {
                return Set.of();
            }
            Set<String> out = new LinkedHashSet<>();
            for (String entry : raw) {
                if (entry != null) {
                    String trimmed = entry.trim().toLowerCase(Locale.ROOT);
                    if (!trimmed.isEmpty()) {
                        out.add(trimmed);
                    }
                }
            }
            return Collections.unmodifiableSet(out);
        }

        public static Params fromConfig() {
            Params cached = cachedServerParams;
            if (cached != null) {
                return cached;
            }
            try {
                Params loaded = new Params(
                        MAX_WANDS.get(),
                        FIRST_WAND_BONUS_PERCENT.get(),
                        BONUS_DECAY_PER_WAND_PERCENT.get(),
                        MIN_WAND_BONUS_PERCENT.get(),
                        CAST_BONUS_PER_LAYER_PERCENT.get(),
                        CAST_BONUS_DURATION_TICKS.get(),
                        PRIMARY_DAMAGE_MULTIPLIER.get(),
                        SECONDARY_DAMAGE_MULTIPLIER.get(),
                        SECONDARY_SOUL_COST_MULTIPLIER.get(),
                        normalizeBlacklist(FOCUS_BLACKLIST.get())
                );
                cachedServerParams = loaded;
                return loaded;
            } catch (IllegalStateException ignored) {
                return defaults();
            }
        }
    }

    private static volatile @Nullable Params cachedServerParams;
    private static volatile @Nullable Params clientSyncedParams;

    public static void invalidateCache() {
        cachedServerParams = null;
    }

    public static void setClientSyncedParams(@Nullable Params params) {
        clientSyncedParams = params;
    }

    public static void clearClientSyncedParams() {
        clientSyncedParams = null;
    }

    /** 客户端优先读取服务端同步参数，未同步或服务端环境则读本地缓存配置。 */
    public static Params getClientParams() {
        Params synced = clientSyncedParams;
        return synced != null ? synced : Params.fromConfig();
    }

    static {
        ForgeConfigSpec.Builder builder = createBuilder("nine_demons_nine_calamities");

        addComment(builder, "快捷栏中计算的最大魔杖种类数（含主手，悬浮副魔杖上限为 max_wands - 1），范围：1-9，推荐：6-9");
        MAX_WANDS = builder.defineInRange("max_wands", 9, 1, 9);

        addComment(builder,
                "第一根魔杖的基础加成（百分比），范围：0-50，推荐：5-15",
                "9.0 表示 9% 伤害加成");
        FIRST_WAND_BONUS_PERCENT = builder.defineInRange("first_wand_bonus_percent", 9.0D, 0.0D, 50.0D);

        addComment(builder,
                "每增加一根魔杖的加成衰减（百分比），范围：0-10，推荐：0.5-2.0",
                "衰减机制防止无限堆叠魔杖");
        BONUS_DECAY_PER_WAND_PERCENT = builder.defineInRange("bonus_decay_per_wand_percent", 1.0D, 0.0D, 10.0D);

        addComment(builder,
                "单根魔杖的最小加成（百分比），范围：0-10，推荐：0.5-2.0",
                "确保即使衰减后每根魔杖仍有最低收益");
        MIN_WAND_BONUS_PERCENT = builder.defineInRange("min_wand_bonus_percent", 1.0D, 0.0D, 10.0D);

        addComment(builder,
                "施法共振：每叠加一层流派提供的额外伤害加成（百分比），范围：0-50，默认：5.0",
                "总施法共振加成 = 每层加成 × 叠加层数，在施放与魔杖同流派法术时触发");
        CAST_BONUS_PER_LAYER_PERCENT = builder.defineInRange("cast_bonus_per_layer_percent", 5.0D, 0.0D, 50.0D);

        addComment(builder,
                "施法加成持续时间（tick），范围：1-72000（1tick-1小时），推荐：60-200（3-10秒）",
                "20 tick = 1 秒");
        CAST_BONUS_DURATION_TICKS = builder.defineInRange("cast_bonus_duration_ticks", 100, 1, 72000);

        addComment(builder,
                "主手魔杖伤害倍率，范围：0.0-10.0，默认：1.0（100%）");
        PRIMARY_DAMAGE_MULTIPLIER = builder.defineInRange("primary_damage_multiplier", 1.0D, 0.0D, 10.0D);

        addComment(builder,
                "悬浮副魔杖一同释放时的伤害倍率，范围：0.0-10.0，默认：0.5（50%）");
        SECONDARY_DAMAGE_MULTIPLIER = builder.defineInRange("secondary_damage_multiplier", 0.5D, 0.0D, 10.0D);

        addComment(builder,
                "悬浮副魔杖一同释放时的灵魂能量消耗倍率，范围：0.0-5.0，默认：1.0（100% 原消耗）");
        SECONDARY_SOUL_COST_MULTIPLIER = builder.defineInRange("secondary_soul_cost_multiplier", 1.0D, 0.0D, 5.0D);

        addComment(builder,
                "悬浮副魔杖聚晶黑名单（填入聚晶物品注册名，例如 \"goety:recall_focus\"、\"goety:blink_focus\"）",
                "黑名单中的聚晶不会悬浮在身后，也不会随主手一同释放；默认留空（功能/交互类聚晶默认生效）");
        FOCUS_BLACKLIST = builder.defineListAllowEmpty(
                List.of("focus_blacklist"),
                List::of,
                o -> o instanceof String s && !s.isBlank()
        );

        SPEC = build(builder);
    }
}
