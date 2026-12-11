package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopState;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.init.ModEffects;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 邦德的意志服务端主线程状态管理器（单一 HashMap + 原始字段结构体，零锁零装箱）。
 */
public class BondWillState {

    private static final int DEFAULT_COMBAT_TICK = Integer.MIN_VALUE / 2;
    private static final int SHOT_CONTEXT_TTL_TICKS = 600;
    private static final int STEALTH_DURATION_TICKS = 20;
    private static final int STEALTH_REFRESH_THRESHOLD_TICKS = 10;

    public record SyncSnapshot(
            int progressBits,
            int bonusBits,
            int maxBonusBits,
            int packedFlagsAndSettings,
            int cooldownTicks,
            int timeStopProgressBits
    ) {}

    private record PendingExposed(long combatVersion, int triggerTick) {}

    static final class ShotContext {
        private final double bonus;
        private final long combatVersion;
        private final boolean timeStop;
        private int timeStopKills;
        private int lastHitTick;

        private ShotContext(double bonus, long combatVersion, boolean timeStop, int lastHitTick) {
            this.bonus = bonus;
            this.combatVersion = combatVersion;
            this.timeStop = timeStop;
            this.lastHitTick = lastHitTick;
        }

        double bonus() { return bonus; }
        long combatVersion() { return combatVersion; }
        boolean timeStop() { return timeStop; }
        int addTimeStopKill() { return ++timeStopKills; }
    }

    private static final class PlayerData {
        int equippedCount;
        boolean equipmentRefreshRequested;
        boolean settingsRefreshRequested;
        boolean hasSettingsMask;
        int cachedSettingsMask;
        @Nullable SyncSnapshot lastSentSync;
        double bonus;
        boolean hasBonus;
        boolean hasLastBonusTick;
        int lastBonusTick;
        boolean hasLastDamageTick;
        int lastDamageDealtTick = DEFAULT_COMBAT_TICK;
        long combatVersion;
        boolean cloakSynced;
        @Nullable PendingExposed pendingExposed;
        @Nullable Long2ObjectOpenHashMap<ShotContext> shotContexts;

        boolean isCompletelyIdle() {
            return equippedCount <= 0
                    && !equipmentRefreshRequested
                    && !settingsRefreshRequested
                    && !hasBonus
                    && !hasLastBonusTick
                    && !hasLastDamageTick
                    && !cloakSynced
                    && pendingExposed == null
                    && (shotContexts == null || shotContexts.isEmpty());
        }
    }

    private static final Map<UUID, PlayerData> PLAYERS = new HashMap<>();
    private static int equippedPlayerCount;
    private static int activeShotContextPlayers;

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

    public static void requestSettingsRefresh(UUID uuid) {
        getOrCreate(uuid).settingsRefreshRequested = true;
    }

    public static boolean consumeSettingsRefresh(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || !data.settingsRefreshRequested) return false;
        data.settingsRefreshRequested = false;
        return true;
    }

    public static int getCachedSettingsMask(UUID uuid, int fallback) {
        PlayerData data = getIfPresent(uuid);
        return (data != null && data.hasSettingsMask) ? data.cachedSettingsMask : fallback;
    }

    public static void setCachedSettingsMask(UUID uuid, int mask) {
        PlayerData data = getOrCreate(uuid);
        data.hasSettingsMask = true;
        data.cachedSettingsMask = mask;
    }

    public static boolean shouldSendSync(UUID uuid, SyncSnapshot snapshot, boolean force) {
        PlayerData data = getOrCreate(uuid);
        if (!force && snapshot.equals(data.lastSentSync)) {
            return false;
        }
        data.lastSentSync = snapshot;
        return true;
    }

    public static void clearSyncCache(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) data.lastSentSync = null;
    }

    public static boolean hasAnyEquipped() { return equippedPlayerCount > 0; }

    public static boolean hasAnyPendingOrActiveWork() {
        return !PLAYERS.isEmpty() || BondWillTimeStopState.hasAnyTimeStopActive();
    }

    public static boolean hasAnyActiveState(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        return data != null && (data.cloakSynced || data.hasBonus || data.hasLastBonusTick);
    }

    public static void markCloakSynced(UUID uuid) { getOrCreate(uuid).cloakSynced = true; }

    public static boolean clearCloakSynced(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || !data.cloakSynced) return false;
        data.cloakSynced = false;
        return true;
    }

    public static boolean isCloakSynced(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        return data != null && data.cloakSynced;
    }

    public static void schedulePendingExposed(UUID uuid, long combatVersion, int triggerTick) {
        getOrCreate(uuid).pendingExposed = new PendingExposed(combatVersion, triggerTick);
    }

    public static boolean consumeDuePendingExposed(UUID uuid, int currentTick) {
        PlayerData data = getIfPresent(uuid);
        if (data == null || data.pendingExposed == null || currentTick < data.pendingExposed.triggerTick()) {
            return false;
        }
        PendingExposed pending = data.pendingExposed;
        data.pendingExposed = null;
        return data.combatVersion == pending.combatVersion() && data.hasLastDamageTick;
    }

    public static boolean isEquipped(UUID uuid) {
        if (equippedPlayerCount <= 0) return false;
        PlayerData data = getIfPresent(uuid);
        return data != null && data.equippedCount > 0;
    }

    public static void setEquippedCount(UUID uuid, int count) {
        int clamped = Math.max(0, count);
        if (clamped <= 0) {
            PlayerData data = getIfPresent(uuid);
            if (data != null && data.equippedCount > 0) {
                data.equippedCount = 0;
                if (equippedPlayerCount > 0) equippedPlayerCount--;
            }
            return;
        }
        PlayerData data = getOrCreate(uuid);
        if (data.equippedCount <= 0) {
            equippedPlayerCount++;
        }
        data.equippedCount = clamped;
    }

    public static boolean isOutOfCombat(UUID uuid, int currentTick) {
        return (long) currentTick - getLastCombatTick(uuid) > BondWillConfig.Params.fromConfig().outOfCombatTicks();
    }

    public static int getCooldownTicks(UUID uuid, int currentTick) {
        long remaining = BondWillConfig.Params.fromConfig().outOfCombatTicks() - ((long) currentTick - getLastCombatTick(uuid)) + 1L;
        return (int) Math.max(0L, Math.min(remaining, Integer.MAX_VALUE));
    }

    private static int getLastCombatTick(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        return (data != null && data.hasLastDamageTick) ? data.lastDamageDealtTick : DEFAULT_COMBAT_TICK;
    }

    public static long markDamageDealt(UUID uuid, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        data.hasLastDamageTick = true;
        data.lastDamageDealtTick = currentTick;
        return ++data.combatVersion;
    }

    public static double getBonus(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        return (data != null && data.hasBonus) ? data.bonus : 0.0D;
    }

    public static double getProgress(UUID uuid) {
        double max = BondWillConfig.Params.fromConfig().maxBonus();
        return max <= 0.0D ? 0.0D : Math.min(1.0D, getBonus(uuid) / max);
    }

    public static double tickBonus(UUID uuid, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        if (!data.hasLastBonusTick) {
            data.hasLastBonusTick = true;
            data.lastBonusTick = currentTick;
            return data.hasBonus ? data.bonus : 0.0D;
        }
        int lastTick = data.lastBonusTick;
        if (currentTick - lastTick >= 20) {
            int steps = (currentTick - lastTick) / 20;
            BondWillConfig.Params cfg = BondWillConfig.Params.fromConfig();
            double current = data.hasBonus ? data.bonus : 0.0D;
            double newBonus = Math.min(current + cfg.bonusPerSecond() * steps, cfg.maxBonus());
            data.hasBonus = true;
            data.bonus = newBonus;
            data.lastBonusTick = lastTick + steps * 20;
            return newBonus;
        }
        return data.hasBonus ? data.bonus : 0.0D;
    }

    public static void clearBonus(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) {
            data.hasBonus = false;
            data.bonus = 0.0D;
            data.hasLastBonusTick = false;
            data.lastBonusTick = 0;
        }
    }

    public static boolean isStealthActive(ServerPlayer player) {
        return player.hasEffect(ModEffects.BOND_VANISHING.get());
    }

    public static boolean activateStealth(ServerPlayer player) {
        return activateStealth(player, ModEffects.BOND_VANISHING.get());
    }

    static boolean activateStealth(ServerPlayer player, MobEffect effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null) {
            return player.addEffect(new MobEffectInstance(effect, STEALTH_DURATION_TICKS, 0, false, false, true));
        }
        if (current.getDuration() <= STEALTH_REFRESH_THRESHOLD_TICKS) {
            player.addEffect(new MobEffectInstance(effect, STEALTH_DURATION_TICKS, 0, false, false, true));
        }
        return false;
    }

    public static boolean cancelStealth(ServerPlayer player) {
        return cancelStealth(player, ModEffects.BOND_VANISHING.get());
    }

    static boolean cancelStealth(ServerPlayer player, MobEffect effect) {
        return player.removeEffect(effect);
    }

    public static void clearActiveState(ServerPlayer player) {
        cancelStealth(player);
        clearBonus(player.getUUID());
    }

    public static ShotContext getShotContext(UUID uuid, long shotId, int currentTick) {
        if (activeShotContextPlayers <= 0) return null;
        PlayerData data = getIfPresent(uuid);
        if (data == null || data.shotContexts == null) return null;
        ShotContext ctx = data.shotContexts.get(shotId);
        if (ctx != null) ctx.lastHitTick = currentTick;
        return ctx;
    }

    public static void putShotContext(UUID uuid, long shotId, double bonus, long combatVersion, int currentTick) {
        putShotContext(uuid, shotId, bonus, combatVersion, false, currentTick);
    }

    public static void putShotContext(UUID uuid, long shotId, double bonus, long combatVersion,
                                      boolean timeStop, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        if (data.shotContexts == null) {
            data.shotContexts = new Long2ObjectOpenHashMap<>(8);
            activeShotContextPlayers++;
        }
        data.shotContexts.put(shotId, new ShotContext(bonus, combatVersion, timeStop, currentTick));
    }

    public static void clearShotContexts(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null && data.shotContexts != null) {
            data.shotContexts = null;
            if (activeShotContextPlayers > 0) activeShotContextPlayers--;
        }
    }

    public static void clearCombatHistory(UUID uuid, long combatVersion) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) return;
        if (data.pendingExposed != null && data.pendingExposed.combatVersion() == combatVersion) {
            data.pendingExposed = null;
        }
        if (data.combatVersion == combatVersion) {
            data.hasLastDamageTick = false;
            data.lastDamageDealtTick = DEFAULT_COMBAT_TICK;
        }
    }

    public static void clear(ServerPlayer player) {
        cancelStealth(player);
        PlayerData removed = PLAYERS.remove(player.getUUID());
        if (removed != null) {
            if (removed.equippedCount > 0 && equippedPlayerCount > 0) equippedPlayerCount--;
            if (removed.shotContexts != null && activeShotContextPlayers > 0) activeShotContextPlayers--;
        }
    }

    public static void clearAll() {
        PLAYERS.clear();
        equippedPlayerCount = 0;
        activeShotContextPlayers = 0;
    }

    public static void cleanupStaleData(int currentTick, int staleThreshold) {
        if (PLAYERS.isEmpty()) return;
        PLAYERS.entrySet().removeIf(entry -> {
            PlayerData data = entry.getValue();
            if (data.hasLastDamageTick && currentTick - data.lastDamageDealtTick > staleThreshold) {
                data.hasLastDamageTick = false;
                data.lastDamageDealtTick = DEFAULT_COMBAT_TICK;
            }
            if (data.hasLastBonusTick && currentTick - data.lastBonusTick > staleThreshold) {
                data.hasLastBonusTick = false;
                data.lastBonusTick = 0;
            }
            if (!data.hasLastDamageTick && (data.shotContexts == null || data.shotContexts.isEmpty())) {
                data.combatVersion = 0L;
            }
            if (data.equippedCount <= 0) {
                data.hasBonus = false;
                data.bonus = 0.0D;
                data.hasSettingsMask = false;
                data.lastSentSync = null;
                data.settingsRefreshRequested = false;
            }
            if (data.isCompletelyIdle()) {
                if (data.shotContexts != null) {
                    data.shotContexts = null;
                    if (activeShotContextPlayers > 0) activeShotContextPlayers--;
                }
                return true;
            }
            return false;
        });
    }

    public static void cleanupShotContexts(int currentTick) {
        if (activeShotContextPlayers <= 0 || PLAYERS.isEmpty()) return;
        for (PlayerData data : PLAYERS.values()) {
            if (data.shotContexts == null) continue;
            var it = data.shotContexts.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                if ((long) currentTick - it.next().getValue().lastHitTick > SHOT_CONTEXT_TTL_TICKS) {
                    it.remove();
                }
            }
            if (data.shotContexts.isEmpty()) {
                data.shotContexts = null;
                if (activeShotContextPlayers > 0) activeShotContextPlayers--;
            }
        }
    }
}
