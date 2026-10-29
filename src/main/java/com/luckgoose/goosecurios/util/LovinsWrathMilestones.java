package com.luckgoose.goosecurios.util;

import net.minecraft.nbt.CompoundTag;

import java.util.List;

public final class LovinsWrathMilestones {
    private LovinsWrathMilestones() {
    }

    public record Milestone(int kills, int wrath) {
        public Milestone {
            if (kills <= 0 || wrath <= 0) {
                throw new IllegalArgumentException("Milestone kills and wrath must be positive");
            }
        }
    }

    public static int advance(CompoundTag progress, String target, List<Milestone> milestones) {
        return advanceWithResult(progress, target, milestones).reward();
    }

    public record AdvanceResult(int reward, boolean changed) {
        private static final AdvanceResult UNCHANGED = new AdvanceResult(0, false);
    }

    public static AdvanceResult advanceWithResult(CompoundTag progress, String target, List<Milestone> milestones) {
        CompoundTag state = progress.getCompound(target);
        CompoundTag claimed = state.getCompound("claimed");
        int cap = 0;
        boolean pending = false;
        for (Milestone milestone : milestones) {
            cap = Math.max(cap, milestone.kills());
            pending |= !claimed.getBoolean(Integer.toString(milestone.kills()));
        }
        if (!pending) {
            return AdvanceResult.UNCHANGED;
        }
        int previous = Math.max(0, state.getInt("kills"));
        int kills = previous >= cap ? previous : previous + 1;
        state.putInt("kills", kills);

        int reward = 0;
        for (Milestone milestone : milestones) {
            String key = Integer.toString(milestone.kills());
            if (kills >= milestone.kills() && !claimed.getBoolean(key)) {
                claimed.putBoolean(key, true);
                reward = saturatingAdd(reward, milestone.wrath());
            }
        }
        state.put("claimed", claimed);
        progress.put(target, state);
        return new AdvanceResult(reward, true);
    }

    public static int kills(CompoundTag progress, String target) {
        return Math.max(0, progress.getCompound(target).getInt("kills"));
    }

    public static boolean isClaimed(CompoundTag progress, String target, int threshold) {
        return progress.getCompound(target).getCompound("claimed").getBoolean(Integer.toString(threshold));
    }

    public static int saturatingAdd(int value, int addition) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, value) + Math.max(0, addition));
    }
}
