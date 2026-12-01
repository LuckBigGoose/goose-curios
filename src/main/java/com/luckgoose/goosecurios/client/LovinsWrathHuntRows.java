package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig.GrowthTarget;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.PinyinUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

/** Filter tiers, namespaces, and search queries, and rank pending targets by next-reward progress. */
public final class LovinsWrathHuntRows {
    public record ModOption(String id, String displayName, int count) {
    }

    private LovinsWrathHuntRows() {
    }

    public static List<GrowthTarget> targets(List<GrowthTarget> configured, CompoundTag progress, int filter) {
        return targets(configured, progress, filter, Set.of(), "", Function.identity());
    }

    public static List<GrowthTarget> targets(List<GrowthTarget> configured, CompoundTag progress, int filter,
                                             Set<String> selectedMods, String searchQuery,
                                             Function<String, String> modNameResolver) {
        return targets(configured, progress, filter, selectedMods, searchQuery,
                modNameResolver, target -> target.label().getString());
    }

    static List<GrowthTarget> targets(List<GrowthTarget> configured, CompoundTag progress, int filter,
                                      Set<String> selectedMods, String searchQuery,
                                      Function<String, String> modNameResolver,
                                      Function<GrowthTarget, String> labelResolver) {
        String normalizedQuery = normalizeText(searchQuery);
        String[] terms = normalizedQuery.isEmpty() ? new String[0] : normalizedQuery.split("\\s+");
        Stream<GrowthTarget> targets = configured.stream()
                .filter(target -> !milestones(target, progress, filter).isEmpty())
                .filter(target -> selectedMods == null || selectedMods.isEmpty() || selectedMods.contains(namespace(target)))
                .filter(target -> matchesTerms(target, terms, modNameResolver, labelResolver));
        if (filter == 1) {
            targets = targets.sorted(Comparator.comparingDouble(
                    (GrowthTarget target) -> nextCompletion(target, progress)).reversed());
        }
        return targets.toList();
    }

    public static List<ModOption> modOptions(List<GrowthTarget> configured, Function<String, String> modNameResolver) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (GrowthTarget target : configured) {
            counts.merge(namespace(target), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .map(entry -> new ModOption(entry.getKey(),
                        resolveModName(entry.getKey(), modNameResolver), entry.getValue()))
                .toList();
    }

    public static String namespace(GrowthTarget target) {
        return target.id().getNamespace();
    }

    private static boolean matchesTerms(GrowthTarget target, String[] terms,
                                        Function<String, String> modNameResolver,
                                        Function<GrowthTarget, String> labelResolver) {
        if (terms.length == 0) {
            return true;
        }
        String label = normalizeText(labelResolver == null ? target.label().getString() : labelResolver.apply(target));
        String key = normalizeText(target.key());
        String ns = normalizeText(namespace(target));
        String modName = normalizeText(resolveModName(namespace(target), modNameResolver));

        String labelPinyin = null;
        String labelInitials = null;
        String modPinyin = null;
        String modInitials = null;

        for (String term : terms) {
            if (term.isEmpty()) {
                continue;
            }
            if (label.contains(term) || key.contains(term) || ns.contains(term) || modName.contains(term)) {
                continue;
            }
            boolean matchedPinyin = false;
            if (PinyinUtil.containsHan(label)) {
                if (labelPinyin == null) {
                    labelPinyin = PinyinUtil.toPinyin(label);
                    labelInitials = PinyinUtil.toPinyinInitials(label);
                }
                matchedPinyin = labelPinyin.contains(term) || labelInitials.contains(term);
            }
            if (!matchedPinyin && PinyinUtil.containsHan(modName)) {
                if (modPinyin == null) {
                    modPinyin = PinyinUtil.toPinyin(modName);
                    modInitials = PinyinUtil.toPinyinInitials(modName);
                }
                matchedPinyin = modPinyin.contains(term) || modInitials.contains(term);
            }
            if (!matchedPinyin) {
                return false;
            }
        }
        return true;
    }

    private static String normalizeText(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String stripped = ChatFormatting.stripFormatting(text);
        return stripped == null ? "" : stripped.trim().toLowerCase(Locale.ROOT);
    }

    private static String resolveModName(String namespace, Function<String, String> modNameResolver) {
        if (modNameResolver == null) {
            return namespace;
        }
        String resolved = modNameResolver.apply(namespace);
        return resolved == null || resolved.isBlank() ? namespace : resolved;
    }

    public static double nextCompletion(GrowthTarget target, CompoundTag progress) {
        int kills = LovinsWrathMilestones.kills(progress, target.key());
        return target.milestones().stream()
                .filter(value -> !LovinsWrathMilestones.isClaimed(progress, target.key(), value.kills()))
                .findFirst().map(value -> Math.min(1.0D, (double) kills / value.kills())).orElse(1.0D);
    }

    public static double completedRatio(GrowthTarget target, CompoundTag progress) {
        if (target.milestones().isEmpty()) {
            return 1.0D;
        }
        return (double) milestones(target, progress, 2).size() / target.milestones().size();
    }

    public static List<LovinsWrathMilestones.Milestone> milestones(GrowthTarget target, CompoundTag progress, int filter) {
        return target.milestones().stream().filter(milestone -> {
            boolean claimed = LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills());
            return filter == 1 ? !claimed : filter != 2 || claimed;
        }).toList();
    }
}
