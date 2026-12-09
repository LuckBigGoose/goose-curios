package com.luckgoose.goosecurios.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.List;

public final class LovinsWrathMilestones {
    private LovinsWrathMilestones() {
    }

    public static final class Milestone {
        private final int kills;
        private final int wrath;
        private final String killsKey;

        public Milestone(int kills, int wrath) {
            if (kills <= 0 || wrath <= 0) {
                throw new IllegalArgumentException("Milestone kills and wrath must be positive");
            }
            this.kills = kills;
            this.wrath = wrath;
            this.killsKey = Integer.toString(kills);
        }

        public int kills() {
            return kills;
        }

        public int wrath() {
            return wrath;
        }

        public String killsKey() {
            return killsKey;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof Milestone other && kills == other.kills && wrath == other.wrath);
        }

        @Override
        public int hashCode() {
            return 31 * kills + wrath;
        }

        @Override
        public String toString() {
            return "Milestone[kills=" + kills + ", wrath=" + wrath + "]";
        }
    }

    public static int advance(CompoundTag progress, String target, List<Milestone> milestones) {
        return advanceWithResult(progress, target, milestones).reward();
    }

    public record AdvanceResult(int reward, boolean changed) {
        private static final AdvanceResult UNCHANGED = new AdvanceResult(0, false);
    }

    public static AdvanceResult advanceWithResult(CompoundTag progress, String target, List<Milestone> milestones) {
        CompoundTag state = progress.contains(target, Tag.TAG_COMPOUND)
                ? progress.getCompound(target)
                : new CompoundTag();
        CompoundTag claimed = state.contains("claimed", Tag.TAG_COMPOUND)
                ? state.getCompound("claimed")
                : new CompoundTag();
        int cap = 0;
        boolean pending = false;
        for (int i = 0, n = milestones.size(); i < n; i++) {
            Milestone milestone = milestones.get(i);
            int req = milestone.kills();
            if (req > cap) {
                cap = req;
            }
            if (!pending && !claimed.getBoolean(milestone.killsKey())) {
                pending = true;
            }
        }
        if (!pending) {
            return AdvanceResult.UNCHANGED;
        }
        int previous = Math.max(0, state.getInt("kills"));
        int kills = previous >= cap ? previous : previous + 1;
        state.putInt("kills", kills);

        int reward = 0;
        for (int i = 0, n = milestones.size(); i < n; i++) {
            Milestone milestone = milestones.get(i);
            String key = milestone.killsKey();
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
        if (!progress.contains(target, Tag.TAG_COMPOUND)) {
            return 0;
        }
        return Math.max(0, progress.getCompound(target).getInt("kills"));
    }

    public static boolean isClaimed(CompoundTag progress, String target, int threshold) {
        if (!progress.contains(target, Tag.TAG_COMPOUND)) {
            return false;
        }
        CompoundTag state = progress.getCompound(target);
        return state.contains("claimed", Tag.TAG_COMPOUND)
                && state.getCompound("claimed").getBoolean(Integer.toString(threshold));
    }

    public static boolean isClaimed(CompoundTag progress, String target, String thresholdKey) {
        if (!progress.contains(target, Tag.TAG_COMPOUND)) {
            return false;
        }
        CompoundTag state = progress.getCompound(target);
        return state.contains("claimed", Tag.TAG_COMPOUND)
                && state.getCompound("claimed").getBoolean(thresholdKey);
    }

    public static int saturatingAdd(int value, int addition) {
        return (int) Math.min(Integer.MAX_VALUE, (long) Math.max(0, value) + Math.max(0, addition));
    }
}
