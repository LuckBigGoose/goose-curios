package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig.GrowthTarget;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.Comparator;
import java.util.stream.Stream;

/** Filter tiers and rank pending targets by progress toward their next reward. */
public final class LovinsWrathHuntRows {
    private LovinsWrathHuntRows() {
    }

    public static List<GrowthTarget> targets(List<GrowthTarget> configured, CompoundTag progress, int filter) {
        Stream<GrowthTarget> targets = configured.stream()
                .filter(target -> !milestones(target, progress, filter).isEmpty());
        if (filter == 1) {
            targets = targets.sorted(Comparator.comparingDouble(
                    (GrowthTarget target) -> nextCompletion(target, progress)).reversed());
        }
        return targets.toList();
    }

    public static double nextCompletion(GrowthTarget target, CompoundTag progress) {
        int kills = LovinsWrathMilestones.kills(progress, target.key());
        return target.milestones().stream()
                .filter(value -> !LovinsWrathMilestones.isClaimed(progress, target.key(), value.kills()))
                .findFirst().map(value -> Math.min(1.0D, (double) kills / value.kills())).orElse(1.0D);
    }

    public static List<LovinsWrathMilestones.Milestone> milestones(GrowthTarget target, CompoundTag progress, int filter) {
        return target.milestones().stream().filter(milestone -> {
            boolean claimed = LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills());
            return filter == 1 ? !claimed : filter != 2 || claimed;
        }).toList();
    }
}
