package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig.GrowthTarget;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.PinyinUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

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
        boolean filterMods = selectedMods != null && !selectedMods.isEmpty();

        List<GrowthTarget> matched = new ArrayList<>(Math.min(configured.size(), 64));
        for (int i = 0, n = configured.size(); i < n; i++) {
            GrowthTarget target = configured.get(i);
            if (filterMods && !selectedMods.contains(namespace(target))) {
                continue;
            }
            if (!hasMatchingMilestone(target, progress, filter)) {
                continue;
            }
            if (terms.length > 0 && !matchesTerms(target, terms, modNameResolver, labelResolver)) {
                continue;
            }
            matched.add(target);
        }
        if (filter == 1 && matched.size() > 1) {
            record ScoredTarget(GrowthTarget target, double score) {}
            List<ScoredTarget> scored = new ArrayList<>(matched.size());
            for (int i = 0, n = matched.size(); i < n; i++) {
                GrowthTarget t = matched.get(i);
                scored.add(new ScoredTarget(t, nextCompletion(t, progress)));
            }
            scored.sort(Comparator.comparingDouble(ScoredTarget::score).reversed());
            List<GrowthTarget> sorted = new ArrayList<>(scored.size());
            for (int i = 0, n = scored.size(); i < n; i++) {
                sorted.add(scored.get(i).target());
            }
            return sorted;
        }
        return matched;
    }

    /** 零分配判断目标是否存在满足筛选条件的里程碑，避免为每个目标构造临时 List。 */
    private static boolean hasMatchingMilestone(GrowthTarget target, CompoundTag progress, int filter) {
        List<LovinsWrathMilestones.Milestone> list = target.milestones();
        int n = list.size();
        if (n == 0) {
            return false;
        }
        if (filter != 1 && filter != 2) {
            return true;
        }
        CompoundTag claimed = claimedTagOrNull(progress, target.key());
        if (claimed == null) {
            return filter == 1;
        }
        for (int i = 0; i < n; i++) {
            boolean isClaimed = claimed.getBoolean(list.get(i).killsKey());
            if (filter == 1 ? !isClaimed : isClaimed) {
                return true;
            }
        }
        return false;
    }

    private static CompoundTag claimedTagOrNull(CompoundTag progress, String targetKey) {
        if (progress == null || !progress.contains(targetKey, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag state = progress.getCompound(targetKey);
        return state.contains("claimed", Tag.TAG_COMPOUND) ? state.getCompound("claimed") : null;
    }

    public static List<ModOption> modOptions(List<GrowthTarget> configured, Function<String, String> modNameResolver) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int i = 0, n = configured.size(); i < n; i++) {
            counts.merge(namespace(configured.get(i)), 1, Integer::sum);
        }
        List<ModOption> result = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            result.add(new ModOption(entry.getKey(),
                    resolveModName(entry.getKey(), modNameResolver), entry.getValue()));
        }
        return result;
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

        PinyinUtil.SearchForms labelForms = null;
        PinyinUtil.SearchForms modForms = null;
        boolean labelCheckedHan = false;
        boolean labelHasHan = false;
        boolean modCheckedHan = false;
        boolean modHasHan = false;

        for (String term : terms) {
            if (term.isEmpty()) {
                continue;
            }
            if (label.contains(term) || key.contains(term) || ns.contains(term) || modName.contains(term)) {
                continue;
            }
            boolean matchedPinyin = false;
            if (!labelCheckedHan) {
                labelCheckedHan = true;
                labelHasHan = PinyinUtil.containsHan(label);
            }
            if (labelHasHan) {
                if (labelForms == null) {
                    labelForms = PinyinUtil.searchForms(label);
                }
                matchedPinyin = labelForms.full().contains(term) || labelForms.initials().contains(term);
            }
            if (!matchedPinyin) {
                if (!modCheckedHan) {
                    modCheckedHan = true;
                    modHasHan = PinyinUtil.containsHan(modName);
                }
                if (modHasHan) {
                    if (modForms == null) {
                        modForms = PinyinUtil.searchForms(modName);
                    }
                    matchedPinyin = modForms.full().contains(term) || modForms.initials().contains(term);
                }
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
        List<LovinsWrathMilestones.Milestone> list = target.milestones();
        if (list.isEmpty()) {
            return 1.0D;
        }
        String key = target.key();
        if (progress == null || !progress.contains(key, Tag.TAG_COMPOUND)) {
            return 0.0D;
        }
        CompoundTag state = progress.getCompound(key);
        int kills = Math.max(0, state.getInt("kills"));
        CompoundTag claimed = state.contains("claimed", Tag.TAG_COMPOUND) ? state.getCompound("claimed") : null;
        for (int i = 0, n = list.size(); i < n; i++) {
            LovinsWrathMilestones.Milestone m = list.get(i);
            if (claimed == null || !claimed.getBoolean(m.killsKey())) {
                return Math.min(1.0D, (double) kills / m.kills());
            }
        }
        return 1.0D;
    }

    public static double completedRatio(GrowthTarget target, CompoundTag progress) {
        List<LovinsWrathMilestones.Milestone> list = target.milestones();
        int n = list.size();
        if (n == 0) {
            return 1.0D;
        }
        CompoundTag claimed = claimedTagOrNull(progress, target.key());
        if (claimed == null) {
            return 0.0D;
        }
        int done = 0;
        for (int i = 0; i < n; i++) {
            if (claimed.getBoolean(list.get(i).killsKey())) {
                done++;
            }
        }
        return (double) done / n;
    }

    public static List<LovinsWrathMilestones.Milestone> milestones(GrowthTarget target, CompoundTag progress, int filter) {
        List<LovinsWrathMilestones.Milestone> list = target.milestones();
        int n = list.size();
        if (n == 0 || (filter != 1 && filter != 2)) {
            return list;
        }
        CompoundTag claimed = claimedTagOrNull(progress, target.key());
        if (claimed == null) {
            return filter == 1 ? list : List.of();
        }
        List<LovinsWrathMilestones.Milestone> result = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            LovinsWrathMilestones.Milestone m = list.get(i);
            boolean isClaimed = claimed.getBoolean(m.killsKey());
            if (filter == 1 ? !isClaimed : isClaimed) {
                result.add(m);
            }
        }
        return result;
    }
}
