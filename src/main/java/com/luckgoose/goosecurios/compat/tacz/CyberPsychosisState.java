package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 赛博精神病服务端主线程状态管理器（单一 HashMap 聚合，零并发锁、零装箱）。
 */
public class CyberPsychosisState {

    private static final int SHOT_CONTEXT_TTL_TICKS = 600;

    static final class ShotContext {
        private final boolean headshot;
        private final double initialScore;
        private final boolean atCap;
        private boolean committed;
        private int lastAccessTick;

        private ShotContext(boolean headshot, double initialScore, boolean atCap, int currentTick) {
            this.headshot = headshot;
            this.initialScore = initialScore;
            this.atCap = atCap;
            this.lastAccessTick = currentTick;
        }

        boolean atCap() { return atCap; }
        boolean headshot() { return headshot; }
        double initialScore() { return initialScore; }
    }

    private static final class PlayerData {
        int equippedCount;
        boolean equipmentRefreshRequested;
        boolean hasChance;
        double chance;
        boolean hasLastDamageTick;
        int lastDamageTick;
        boolean hasLastSeenTick;
        int lastSeenTick;
        @Nullable Long2ObjectOpenHashMap<ShotContext> shotContexts;
    }

    private static final Map<UUID, PlayerData> PLAYERS = new HashMap<>();
    private static int equippedPlayerCount;

    private static PlayerData getOrCreate(UUID uuid) {
        return PLAYERS.computeIfAbsent(uuid, ignored -> new PlayerData());
    }

    @Nullable
    private static PlayerData getIfPresent(@Nullable UUID uuid) {
        return (uuid == null || PLAYERS.isEmpty()) ? null : PLAYERS.get(uuid);
    }

    public static void requestEquipmentRefresh(UUID uuid) {
        getOrCreate(uuid).equipmentRefreshRequested = true;
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || !data.equipmentRefreshRequested) return false;
        data.equipmentRefreshRequested = false;
        return true;
    }

    public static boolean hasAnyEquipped() { return equippedPlayerCount > 0; }

    public static boolean isEquipped(UUID uuid) {
        if (equippedPlayerCount <= 0) return false;
        PlayerData data = getIfPresent(uuid);
        return data != null && data.equippedCount > 0;
    }

    public static void setEquippedCount(UUID uuid, int count) {
        setEquippedCount(uuid, count, getInitialChance());
    }

    public static void setEquippedCount(UUID uuid, int count, double initialChance) {
        if (count > 0) {
            PlayerData data = getOrCreate(uuid);
            if (data.equippedCount <= 0) equippedPlayerCount++;
            data.equippedCount = count;
            if (!data.hasChance) {
                data.chance = initialChance;
                data.hasChance = true;
            }
        } else {
            clearEquippedState(uuid);
        }
    }

    public static double getChance(UUID uuid, double initialChance) {
        PlayerData data = getOrCreate(uuid);
        if (!data.hasChance) {
            data.chance = initialChance;
            data.hasChance = true;
        }
        return data.chance;
    }

    public static void resetChanceIfExpired(UUID uuid, int currentTick, double initialChance) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || !data.hasLastDamageTick
                || CyberPsychosisMath.isExpired(data.lastDamageTick, currentTick,
                        CyberPsychosisConfig.Params.fromConfig().resetAfterTicks())) {
            resetChance(uuid, initialChance);
        }
    }

    public static void updateLastDamageTick(UUID uuid, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        data.lastDamageTick = currentTick;
        data.hasLastDamageTick = true;
    }

    public static void resetChance(UUID uuid, double initialChance) {
        PlayerData data = getOrCreate(uuid);
        data.chance = initialChance;
        data.hasChance = true;
    }

    public static void increaseChance(UUID uuid, double initialChance) {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        PlayerData data = getOrCreate(uuid);
        data.chance = CyberPsychosisMath.increaseScore(
                data.hasChance ? data.chance : Double.NaN, initialChance, cfg.chanceIncrement(), cfg.maxChance());
        data.hasChance = true;
    }

    public static void clear(UUID uuid) {
        PlayerData removed = PLAYERS.remove(uuid);
        if (removed != null && removed.equippedCount > 0 && equippedPlayerCount > 0) {
            equippedPlayerCount--;
        }
    }

    public static void clearAll() {
        PLAYERS.clear();
        equippedPlayerCount = 0;
    }

    private static void clearEquippedState(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) return;
        if (data.equippedCount > 0 && equippedPlayerCount > 0) equippedPlayerCount--;
        data.equippedCount = 0;
        data.hasChance = false;
        data.hasLastDamageTick = false;
        data.hasLastSeenTick = false;
        data.shotContexts = null;
        if (!data.equipmentRefreshRequested) {
            PLAYERS.remove(uuid);
        }
    }

    public static void markSeen(UUID uuid, int currentTick) {
        PlayerData data = getIfPresent(uuid);
        if (data != null && data.equippedCount > 0) {
            data.lastSeenTick = currentTick;
            data.hasLastSeenTick = true;
        }
    }

    public static ShotContext getShotContext(UUID uuid, long shotKey, int currentTick) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || data.shotContexts == null) return null;
        ShotContext ctx = data.shotContexts.get(shotKey);
        if (ctx != null) ctx.lastAccessTick = currentTick;
        return ctx;
    }

    public static ShotContext putShotContext(UUID uuid, long shotKey, boolean headshot,
                                             double initialScore, boolean atCap, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        if (data.shotContexts == null) {
            data.shotContexts = new Long2ObjectOpenHashMap<>(8);
        }
        ShotContext existing = data.shotContexts.get(shotKey);
        if (existing != null) return existing;
        ShotContext created = new ShotContext(headshot, initialScore, atCap, currentTick);
        data.shotContexts.put(shotKey, created);
        return created;
    }

    public static ShotContext commitShotContext(UUID uuid, long shotKey, int currentTick) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || data.shotContexts == null) return null;
        ShotContext ctx = data.shotContexts.get(shotKey);
        if (ctx != null && !ctx.committed) {
            ctx.committed = true;
            ctx.lastAccessTick = currentTick;
            return ctx;
        }
        return null;
    }

    public static void clearShotContexts(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) data.shotContexts = null;
    }

    public static void cleanupShotContexts(int currentTick) {
        if (PLAYERS.isEmpty()) return;
        for (PlayerData data : PLAYERS.values()) {
            if (data.shotContexts == null) continue;
            var it = data.shotContexts.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                if ((long) currentTick - it.next().getValue().lastAccessTick > SHOT_CONTEXT_TTL_TICKS) {
                    it.remove();
                }
            }
            if (data.shotContexts.isEmpty()) {
                data.shotContexts = null;
            }
        }
    }

    public static void cleanupStaleData(int currentTick, int staleThreshold) {
        if (PLAYERS.isEmpty()) return;
        PLAYERS.entrySet().removeIf(entry -> {
            PlayerData data = entry.getValue();
            if (data.equippedCount > 0) {
                boolean stale = !data.hasLastSeenTick || (long) currentTick - data.lastSeenTick > staleThreshold;
                if (stale) {
                    if (equippedPlayerCount > 0) equippedPlayerCount--;
                    return true;
                }
                return false;
            }
            return !data.equipmentRefreshRequested;
        });
    }

    public static double getLuckReduction(double luck) {
        return getLuckReduction(luck, CyberPsychosisConfig.Params.fromConfig());
    }

    public static double getLuckReduction(double luck, CyberPsychosisConfig.Params params) {
        CyberPsychosisConfig.Params p = params != null ? params : CyberPsychosisConfig.effective();
        return CyberPsychosisMath.getLuckAdjustment(luck, p.luckPerPenaltyStep(), p.initialChanceReductionPerStep());
    }

    public static double getEffectiveInitialChance(double luck) {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        return CyberPsychosisMath.getInitialScore(
                cfg.initialChance(), cfg.maxChance(), luck,
                cfg.luckPerPenaltyStep(), cfg.initialChanceReductionPerStep());
    }

    public static double getRollChance(double score) {
        return CyberPsychosisMath.getRollChance(score, CyberPsychosisConfig.Params.fromConfig().maxChance());
    }

    private static double getInitialChance() {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        return Math.min(cfg.initialChance(), cfg.maxChance());
    }
}
