package com.luckgoose.goosecurios.data;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One persistent record per player, shared across dimensions, lives and rings. */
public final class LovinsWrathSavedData extends SavedData {
    public static final String NAME = "goose_curios_lovins_wrath";
    private final Map<UUID, Entry> records = new HashMap<>();

    public static LovinsWrathSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                LovinsWrathSavedData::load, LovinsWrathSavedData::new, NAME);
    }

    public static LovinsWrathSavedData load(CompoundTag tag) {
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        for (Tag value : tag.getList("records", Tag.TAG_COMPOUND)) {
            CompoundTag record = (CompoundTag) value;
            if (record.hasUUID("id")) {
                Entry entry = new Entry(0);
                entry.progress = record.getCompound("progress").copy();
                data.records.put(record.getUUID("id"), entry);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag saved = new ListTag();
        records.forEach((id, entry) -> {
            entry.refreshConfiguration();
            CompoundTag record = new CompoundTag();
            record.putUUID("id", id);
            record.putInt("wrath", entry.wrath);
            record.put("progress", entry.progress.copy());
            saved.add(record);
        });
        tag.putInt("version", 1);
        tag.put("records", saved);
        return tag;
    }

    public void ensurePlayer(UUID id) {
        ensureAndGetEntry(id);
    }

    private Entry ensureAndGetEntry(UUID id) {
        Entry entry = records.get(id);
        if (entry == null) {
            entry = new Entry(LovinsWrathConfig.initialWrath());
            records.put(id, entry);
            setDirty();
        }
        if (entry.refreshConfiguration()) {
            setDirty();
        }
        return entry;
    }

    /** 单次确保玩家记录并返回视图同步所需的全部字段，避免进度同步每次重复 4 次 ensurePlayer + refreshConfiguration。 */
    record ViewSyncData(long version, int wrath, int completed, CompoundTag snapshot) {
    }

    long ensuredVersion(UUID id) {
        return ensureAndGetEntry(id).version;
    }

    ViewSyncData buildSyncSnapshot(UUID id, long sinceVersion, boolean full) {
        Entry entry = ensureAndGetEntry(id);
        return new ViewSyncData(entry.version, entry.wrath, entry.completed, entry.buildSnapshot(sinceVersion, full));
    }

    int[] peekSummary(UUID id) {
        Entry entry = records.get(id);
        if (entry == null) {
            return new int[]{LovinsWrathConfig.initialWrath(), 0};
        }
        if (entry.refreshConfiguration()) {
            setDirty();
        }
        return new int[]{entry.wrath, entry.completed};
    }

    int[] ensuredSummary(UUID id) {
        Entry entry = ensureAndGetEntry(id);
        return new int[]{entry.wrath, entry.completed};
    }

    public boolean updateSummary(ItemStack stack, UUID id) {
        ensurePlayer(id);
        Entry entry = records.get(id);
        // Previous item-owned progress is intentionally not imported.
        stack.getOrCreateTag().remove("LovinsWrathMilestones");
        stack.getOrCreateTag().remove("LovinsWrathKills");
        boolean changed = LovinsWrathItem.getKillPoints(stack) != entry.wrath
                || LovinsWrathItem.getCompletedMilestones(stack) != entry.completed;
        LovinsWrathItem.setSummary(stack, entry.wrath, entry.completed);
        LovinsWrathItem.refreshAttributes(stack);
        return changed;
    }

    public record KillResult(int reward, boolean claimed) {
        public static final KillResult NONE = new KillResult(0, false);
    }

    public int recordKill(UUID id, EntityType<?> type) {
        return recordKillWithResult(id, type).reward();
    }

    public KillResult recordKillWithResult(UUID id, EntityType<?> type) {
        List<LovinsWrathConfig.GrowthTarget> targets = LovinsWrathConfig.matchingGrowthTargets(type);
        if (targets.isEmpty()) {
            return KillResult.NONE;
        }
        ensurePlayer(id);
        Entry entry = records.get(id);
        boolean changed = false;
        boolean claimed = false;
        int claimedReward = 0;
        for (var target : targets) {
            var result = LovinsWrathMilestones.advanceWithResult(entry.progress, target.key(), target.milestones());
            if (result.changed()) {
                if (!changed) {
                    entry.version++;
                }
                changed = true;
                entry.targetVersions.put(target.key(), entry.version);
                if (result.reward() > 0) {
                    claimed = true;
                    claimedReward = LovinsWrathMilestones.saturatingAdd(claimedReward, result.reward());
                }
            }
        }
        if (changed) {
            setDirty();
        }
        if (claimed) {
            entry.recalculate();
        }
        return new KillResult(claimedReward, claimed);
    }

    public long version(UUID id) {
        ensurePlayer(id);
        return records.get(id).version;
    }

    public int wrath(UUID id) {
        ensurePlayer(id);
        return records.get(id).wrath;
    }

    public int completed(UUID id) {
        Entry entry = records.get(id);
        if (entry == null) {
            return 0;
        }
        if (entry.refreshConfiguration()) {
            setDirty();
        }
        return entry.completed;
    }

    /** Only active targets and active thresholds are included in network snapshots. */
    public CompoundTag snapshot(UUID id, long sinceVersion, boolean full) {
        Entry entry = ensureAndGetEntry(id);
        return entry.buildSnapshot(sinceVersion, full);
    }

    /** Changes completion flags rather than adding/subtracting an accumulated reward. */
    public int setMilestones(UUID playerId, List<LovinsWrathConfig.GrowthTarget> targets,
                             Integer threshold, boolean complete) {
        if (!complete && !records.containsKey(playerId)) {
            // Nothing to cancel; do not create a record just to leave it empty.
            return 0;
        }
        ensurePlayer(playerId);
        Entry entry = records.get(playerId);
        int changedMilestones = 0;
        boolean changed = false;
        for (var target : targets) {
            if (!complete && !entry.progress.contains(target.key(), Tag.TAG_COMPOUND)) {
                continue;
            }
            CompoundTag state = entry.progress.getCompound(target.key());
            CompoundTag before = state.copy();
            CompoundTag claimed = state.getCompound("claimed");
            int kills = Math.max(0, state.getInt("kills"));
            for (var milestone : target.milestones()) {
                if (threshold != null && milestone.kills() != threshold) {
                    continue;
                }
                String key = milestone.killsKey();
                if (claimed.getBoolean(key) != complete) {
                    changedMilestones++;
                }
                if (complete) {
                    claimed.putBoolean(key, true);
                    kills = Math.max(kills, milestone.kills());
                } else {
                    claimed.remove(key);
                    kills = Math.min(kills, milestone.kills() - 1);
                }
            }
            if (!complete && threshold == null) {
                kills = 0;
                claimed = new CompoundTag();
            }
            state.putInt("kills", kills);
            state.put("claimed", claimed);
            if (!state.equals(before)) {
                if (!changed) {
                    entry.version++;
                }
                changed = true;
                entry.progress.put(target.key(), state);
                entry.targetVersions.put(target.key(), entry.version);
            }
        }
        if (changed) {
            entry.recalculate();
            setDirty();
        }
        return changedMilestones;
    }

    public void refreshAllRecords() {
        for (UUID id : records.keySet()) {
            ensurePlayer(id);
        }
    }

    private static final class Entry {
        private CompoundTag progress = new CompoundTag();
        private final Map<String, Long> targetVersions = new HashMap<>();
        private long version;
        private int wrath;
        private int completed;
        private String configRevision = "";

        private Entry(int wrath) {
            this.wrath = wrath;
        }

        private boolean refreshConfiguration() {
            if (!configRevision.equals(LovinsWrathConfig.revision())) {
                configRevision = LovinsWrathConfig.revision();
                recalculate();
                return true;
            }
            return false;
        }

        private void recalculate() {
            completed = 0;
            wrath = LovinsWrathConfig.initialWrath();
            if (progress.isEmpty()) {
                return;
            }
            List<LovinsWrathConfig.GrowthTarget> targets = LovinsWrathConfig.growthTargets();
            for (int t = 0, tn = targets.size(); t < tn; t++) {
                LovinsWrathConfig.GrowthTarget target = targets.get(t);
                String targetKey = target.key();
                if (!progress.contains(targetKey, Tag.TAG_COMPOUND)) {
                    continue;
                }
                CompoundTag state = progress.getCompound(targetKey);
                if (!state.contains("claimed", Tag.TAG_COMPOUND)) {
                    continue;
                }
                CompoundTag claimed = state.getCompound("claimed");
                List<LovinsWrathMilestones.Milestone> milestones = target.milestones();
                for (int m = 0, mn = milestones.size(); m < mn; m++) {
                    LovinsWrathMilestones.Milestone milestone = milestones.get(m);
                    if (claimed.getBoolean(milestone.killsKey())) {
                        completed++;
                        wrath = LovinsWrathMilestones.saturatingAdd(wrath, milestone.wrath());
                    }
                }
            }
        }

        private CompoundTag buildSnapshot(long sinceVersion, boolean full) {
            CompoundTag result = new CompoundTag();
            if (progress.isEmpty()) {
                return result;
            }
            if (!full) {
                if (targetVersions.isEmpty()) {
                    return result;
                }
                for (Map.Entry<String, Long> verEntry : targetVersions.entrySet()) {
                    if (verEntry.getValue() <= sinceVersion) {
                        continue;
                    }
                    String targetKey = verEntry.getKey();
                    LovinsWrathConfig.GrowthTarget target = LovinsWrathConfig.growthTargetByKey(targetKey);
                    if (target == null || !progress.contains(targetKey, Tag.TAG_COMPOUND)) {
                        continue;
                    }
                    appendTargetSnapshot(result, target, targetKey);
                }
                return result;
            }
            List<LovinsWrathConfig.GrowthTarget> targets = LovinsWrathConfig.growthTargets();
            for (int t = 0, tn = targets.size(); t < tn; t++) {
                LovinsWrathConfig.GrowthTarget target = targets.get(t);
                String targetKey = target.key();
                if (!progress.contains(targetKey, Tag.TAG_COMPOUND)) {
                    continue;
                }
                appendTargetSnapshot(result, target, targetKey);
            }
            return result;
        }

        private void appendTargetSnapshot(CompoundTag result, LovinsWrathConfig.GrowthTarget target, String targetKey) {
            CompoundTag srcState = progress.getCompound(targetKey);
            CompoundTag state = new CompoundTag();
            state.putInt("kills", Math.max(0, srcState.getInt("kills")));
            CompoundTag claimed = new CompoundTag();
            if (srcState.contains("claimed", Tag.TAG_COMPOUND)) {
                CompoundTag srcClaimed = srcState.getCompound("claimed");
                List<LovinsWrathMilestones.Milestone> milestones = target.milestones();
                for (int m = 0, mn = milestones.size(); m < mn; m++) {
                    String killsKey = milestones.get(m).killsKey();
                    if (srcClaimed.getBoolean(killsKey)) {
                        claimed.putBoolean(killsKey, true);
                    }
                }
            }
            state.put("claimed", claimed);
            result.put(targetKey, state);
        }
    }
}
