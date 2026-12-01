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
        if (!records.containsKey(id)) {
            records.put(id, new Entry(LovinsWrathConfig.initialWrath()));
            setDirty();
        }
        if (records.get(id).refreshConfiguration()) {
            setDirty();
        }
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
        ensurePlayer(id);
        Entry entry = records.get(id);
        return entry.completed;
    }

    /** Only active targets and active thresholds are included in network snapshots. */
    public CompoundTag snapshot(UUID id, long sinceVersion, boolean full) {
        ensurePlayer(id);
        Entry entry = records.get(id);
        CompoundTag result = new CompoundTag();
        for (var target : LovinsWrathConfig.growthTargets()) {
            if (!entry.progress.contains(target.key(), Tag.TAG_COMPOUND)
                    || (!full && entry.targetVersions.getOrDefault(target.key(), 0L) <= sinceVersion)) {
                continue;
            }
            CompoundTag state = new CompoundTag();
            state.putInt("kills", LovinsWrathMilestones.kills(entry.progress, target.key()));
            CompoundTag claimed = new CompoundTag();
            for (var milestone : target.milestones()) {
                if (LovinsWrathMilestones.isClaimed(entry.progress, target.key(), milestone.kills())) {
                    claimed.putBoolean(Integer.toString(milestone.kills()), true);
                }
            }
            state.put("claimed", claimed);
            result.put(target.key(), state);
        }
        return result;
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
                String key = Integer.toString(milestone.kills());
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
            for (var target : LovinsWrathConfig.growthTargets()) {
                for (var milestone : target.milestones()) {
                    if (LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills())) {
                        completed++;
                        wrath = LovinsWrathMilestones.saturatingAdd(wrath, milestone.wrath());
                    }
                }
            }
        }
    }
}
