package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopState;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.init.ModEffects;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 邦德的意志全局状态管理器（单一玩家状态聚合版）。
 *
 * <p>将原 12 张按 UUID 索引的分散 {@code ConcurrentHashMap} 收敛为单一 {@link PlayerData} 原始字段结构体，
 * 消除每 tick 8–12 次重复 UUID 哈希与 {@code Double}/{@code Integer}/{@code Long} 装箱。
 *
 * @author luckgoose
 * @see BondWillTaczEvents
 */
public class BondWillState {

    /** 默认战斗时间戳，确保新玩家立即处于脱战状态 */
    private static final int DEFAULT_COMBAT_TICK = Integer.MIN_VALUE / 2;

    /** 射击上下文保留30秒，覆盖远距离弹道和延迟爆炸。 */
    private static final int SHOT_CONTEXT_TTL_TICKS = 600;

    /** 隐身效果持续时长与续期阈值：剩余 ≤ 10 tick 时续期到 20 tick，避免每 tick 重发药水同步包与成就触发。 */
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

    private static final class PlayerShotContexts {
        private final Long2ObjectOpenHashMap<ShotContext> map = new Long2ObjectOpenHashMap<>(8);

        synchronized ShotContext getAndTouch(long shotId, int currentTick) {
            ShotContext context = map.get(shotId);
            if (context != null) {
                context.touch(currentTick);
            }
            return context;
        }

        synchronized void put(long shotId, ShotContext context) {
            map.put(shotId, context);
        }

        synchronized boolean isEmpty() {
            return map.isEmpty();
        }

        synchronized boolean pruneExpired(int currentTick) {
            var it = map.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                var entry = it.next();
                if ((long) currentTick - entry.getValue().lastHitTick > SHOT_CONTEXT_TTL_TICKS) {
                    it.remove();
                }
            }
            return map.isEmpty();
        }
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
        @Nullable PlayerShotContexts shotContexts;

        synchronized boolean isCompletelyIdle() {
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

    private static final ConcurrentMap<UUID, PlayerData> PLAYERS = new ConcurrentHashMap<>();
    private static final AtomicInteger EQUIPPED_PLAYER_COUNT = new AtomicInteger();
    private static final AtomicInteger ACTIVE_SHOT_CONTEXT_PLAYERS = new AtomicInteger();

    private static PlayerData getOrCreate(UUID uuid) {
        return PLAYERS.computeIfAbsent(uuid, ignored -> new PlayerData());
    }

    @Nullable
    private static PlayerData getIfPresent(@Nullable UUID uuid) {
        return (uuid == null || PLAYERS.isEmpty()) ? null : PLAYERS.get(uuid);
    }

    public static void requestEquipmentRefresh(UUID uuid) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.equipmentRefreshRequested = true;
        }
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            if (!data.equipmentRefreshRequested) {
                return false;
            }
            data.equipmentRefreshRequested = false;
            return true;
        }
    }

    public static void requestSettingsRefresh(UUID uuid) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.settingsRefreshRequested = true;
        }
    }

    public static boolean consumeSettingsRefresh(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            if (!data.settingsRefreshRequested) {
                return false;
            }
            data.settingsRefreshRequested = false;
            return true;
        }
    }

    public static int getCachedSettingsMask(UUID uuid, int fallback) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return fallback;
        }
        synchronized (data) {
            return data.hasSettingsMask ? data.cachedSettingsMask : fallback;
        }
    }

    public static void setCachedSettingsMask(UUID uuid, int mask) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.hasSettingsMask = true;
            data.cachedSettingsMask = mask;
        }
    }

    public static boolean shouldSendSync(UUID uuid, SyncSnapshot snapshot, boolean force) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            if (force) {
                data.lastSentSync = snapshot;
                return true;
            }
            if (snapshot.equals(data.lastSentSync)) {
                return false;
            }
            data.lastSentSync = snapshot;
            return true;
        }
    }

    public static void clearSyncCache(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) {
            synchronized (data) {
                data.lastSentSync = null;
            }
        }
    }

    public static boolean hasAnyEquipped() {
        return EQUIPPED_PLAYER_COUNT.get() > 0;
    }

    public static boolean hasAnyPendingOrActiveWork() {
        return !PLAYERS.isEmpty() || BondWillTimeStopState.hasAnyTimeStopActive();
    }

    public static boolean hasAnyActiveState(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            return data.cloakSynced || data.hasBonus || data.hasLastBonusTick;
        }
    }

    public static void markCloakSynced(UUID uuid) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.cloakSynced = true;
        }
    }

    public static boolean clearCloakSynced(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            if (!data.cloakSynced) {
                return false;
            }
            data.cloakSynced = false;
            return true;
        }
    }

    public static boolean isCloakSynced(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            return data.cloakSynced;
        }
    }

    public static void schedulePendingExposed(UUID uuid, long combatVersion, int triggerTick) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.pendingExposed = new PendingExposed(combatVersion, triggerTick);
        }
    }

    public static boolean consumeDuePendingExposed(UUID uuid, int currentTick) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            PendingExposed pending = data.pendingExposed;
            if (pending == null || currentTick < pending.triggerTick()) {
                return false;
            }
            data.pendingExposed = null;
            return data.combatVersion == pending.combatVersion() && data.hasLastDamageTick;
        }
    }

    /** 一次扳机内全部弹丸共享的加成快照。 */
    static final class ShotContext {
        private final double bonus;
        private final long combatVersion;
        /** 建立上下文时时停是否生效（成就用）。 */
        private final boolean timeStop;
        /** 本次射击在时停中造成的击杀数（仅服务端主线程访问）。 */
        private int timeStopKills;
        private volatile int lastHitTick;

        private ShotContext(double bonus, long combatVersion, boolean timeStop, int lastHitTick) {
            this.bonus = bonus;
            this.combatVersion = combatVersion;
            this.timeStop = timeStop;
            this.lastHitTick = lastHitTick;
        }

        double bonus() {
            return bonus;
        }

        long combatVersion() {
            return combatVersion;
        }

        boolean timeStop() {
            return timeStop;
        }

        /** 记录一次时停击杀并返回累计值。 */
        int addTimeStopKill() {
            return ++timeStopKills;
        }

        private void touch(int currentTick) {
            lastHitTick = currentTick;
        }
    }

    /** 检查玩家是否装备邦德的意志 */
    public static boolean isEquipped(UUID uuid) {
        if (EQUIPPED_PLAYER_COUNT.get() <= 0) {
            return false;
        }
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return false;
        }
        synchronized (data) {
            return data.equippedCount > 0;
        }
    }

    /**
     * 设置玩家的装备数量
     *
     * @param uuid 玩家UUID
     * @param count 装备数量，小于等于0时移除记录
     */
    public static void setEquippedCount(UUID uuid, int count) {
        int clamped = Math.max(0, count);
        if (clamped <= 0) {
            PlayerData data = getIfPresent(uuid);
            if (data == null) {
                return;
            }
            synchronized (data) {
                if (data.equippedCount > 0) {
                    data.equippedCount = 0;
                    EQUIPPED_PLAYER_COUNT.updateAndGet(v -> v > 0 ? v - 1 : 0);
                }
            }
            return;
        }
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            boolean wasEquipped = data.equippedCount > 0;
            data.equippedCount = clamped;
            if (!wasEquipped) {
                EQUIPPED_PLAYER_COUNT.incrementAndGet();
            }
        }
    }

    /**
     * 判断玩家是否脱离战斗
     *
     * 脱战条件：距离最后一次战斗行为的时间超过配置阈值（默认100tick）
     * 战斗行为只包括玩家造成有效TACZ枪械伤害，受到伤害和暴露不会进入战斗。
     */
    public static boolean isOutOfCombat(UUID uuid, int currentTick) {
        int lastCombat = getLastCombatTick(uuid);
        long elapsed = (long) currentTick - lastCombat;
        return elapsed > BondWillConfig.Params.fromConfig().outOfCombatTicks();
    }

    /**
     * 获取脱战冷却剩余时间
     */
    public static int getCooldownTicks(UUID uuid, int currentTick) {
        int lastCombat = getLastCombatTick(uuid);
        long elapsed = (long) currentTick - lastCombat;
        long remaining = BondWillConfig.Params.fromConfig().outOfCombatTicks() - elapsed + 1;
        return (int) Math.max(0, Math.min(remaining, Integer.MAX_VALUE));
    }

    private static int getLastCombatTick(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return DEFAULT_COMBAT_TICK;
        }
        synchronized (data) {
            return data.hasLastDamageTick ? data.lastDamageDealtTick : DEFAULT_COMBAT_TICK;
        }
    }

    /**
     * 标记玩家造成有效枪械伤害。
     */
    public static long markDamageDealt(UUID uuid, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            data.hasLastDamageTick = true;
            data.lastDamageDealtTick = currentTick;
            return ++data.combatVersion;
        }
    }

    /**
     * 获取当前伤害加成值
     */
    public static double getBonus(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return 0.0D;
        }
        synchronized (data) {
            return data.hasBonus ? data.bonus : 0.0D;
        }
    }

    /**
     * 获取加成进度（0.0到1.0）
     */
    public static double getProgress(UUID uuid) {
        double max = BondWillConfig.Params.fromConfig().maxBonus();
        return max <= 0.0D ? 0.0D : Math.min(1.0D, getBonus(uuid) / max);
    }

    /**
     * 更新伤害加成（每tick调用）
     * 每20tick增加一次，支持跳帧，零 Double/Integer 装箱。
     */
    public static double tickBonus(UUID uuid, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        synchronized (data) {
            if (!data.hasLastBonusTick) {
                data.hasLastBonusTick = true;
                data.lastBonusTick = currentTick;
                return data.hasBonus ? data.bonus : 0.0D;
            }
            int lastTick = data.lastBonusTick;
            if (lastTick == currentTick) {
                return data.hasBonus ? data.bonus : 0.0D;
            }
            if (currentTick - lastTick >= 20) {
                int steps = (currentTick - lastTick) / 20;
                BondWillConfig.Params cfg = BondWillConfig.Params.fromConfig();
                double perSecond = cfg.bonusPerSecond();
                double maxBonus = cfg.maxBonus();
                double current = data.hasBonus ? data.bonus : 0.0D;
                double newBonus = Math.min(current + perSecond * steps, maxBonus);
                data.hasBonus = true;
                data.bonus = newBonus;
                data.lastBonusTick = lastTick + steps * 20;
                return newBonus;
            }
            return data.hasBonus ? data.bonus : 0.0D;
        }
    }

    /**
     * 清除伤害加成
     */
    public static void clearBonus(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data != null) {
            synchronized (data) {
                data.hasBonus = false;
                data.bonus = 0.0D;
                data.hasLastBonusTick = false;
                data.lastBonusTick = 0;
            }
        }
    }

    /**
     * 检查玩家是否处于隐身状态
     */
    public static boolean isStealthActive(ServerPlayer player) {
        return player.hasEffect(ModEffects.BOND_VANISHING.get());
    }

    /**
     * 激活隐身效果
     */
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

    /**
     * 取消隐身效果
     */
    public static boolean cancelStealth(ServerPlayer player) {
        return cancelStealth(player, ModEffects.BOND_VANISHING.get());
    }

    static boolean cancelStealth(ServerPlayer player, MobEffect effect) {
        return player.removeEffect(effect);
    }

    /**
     * 清除玩家的激活状态（清除隐身效果和伤害加成，但保留装备计数和战斗时间戳）
     */
    public static void clearActiveState(ServerPlayer player) {
        UUID uuid = player.getUUID();
        cancelStealth(player);
        clearBonus(uuid);
    }

    /** 获取并续期指定扳机的加成快照。 */
    public static ShotContext getShotContext(UUID uuid, long shotId, int currentTick) {
        if (ACTIVE_SHOT_CONTEXT_PLAYERS.get() <= 0) {
            return null;
        }
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return null;
        }
        PlayerShotContexts contexts;
        synchronized (data) {
            contexts = data.shotContexts;
        }
        return contexts == null ? null : contexts.getAndTouch(shotId, currentTick);
    }

    /** 记录首次有效命中消耗的加成。 */
    public static void putShotContext(UUID uuid, long shotId, double bonus,
                                      long combatVersion, int currentTick) {
        putShotContext(uuid, shotId, bonus, combatVersion, false, currentTick);
    }

    /** 记录首次有效命中消耗的加成，并标记是否在时停中开火。 */
    public static void putShotContext(UUID uuid, long shotId, double bonus,
                                      long combatVersion, boolean timeStop, int currentTick) {
        PlayerData data = getOrCreate(uuid);
        PlayerShotContexts contexts;
        synchronized (data) {
            if (data.shotContexts == null) {
                data.shotContexts = new PlayerShotContexts();
                ACTIVE_SHOT_CONTEXT_PLAYERS.incrementAndGet();
            }
            contexts = data.shotContexts;
        }
        contexts.put(shotId, new ShotContext(bonus, combatVersion, timeStop, currentTick));
    }

    /** 清除玩家尚未结算完的射击。 */
    public static void clearShotContexts(UUID uuid) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return;
        }
        synchronized (data) {
            if (data.shotContexts != null) {
                data.shotContexts = null;
                ACTIVE_SHOT_CONTEXT_PLAYERS.updateAndGet(v -> v > 0 ? v - 1 : 0);
            }
        }
    }

    /** 仅清除该射击建立的战斗状态。 */
    public static void clearCombatHistory(UUID uuid, long combatVersion) {
        PlayerData data = getIfPresent(uuid);
        if (data == null) {
            return;
        }
        synchronized (data) {
            if (data.pendingExposed != null && data.pendingExposed.combatVersion() == combatVersion) {
                data.pendingExposed = null;
            }
            if (data.combatVersion == combatVersion) {
                data.hasLastDamageTick = false;
                data.lastDamageDealtTick = DEFAULT_COMBAT_TICK;
            }
        }
    }

    /**
     * 清除玩家的所有数据（登出时调用）
     */
    public static void clear(ServerPlayer player) {
        UUID uuid = player.getUUID();
        cancelStealth(player);
        PlayerData removed = PLAYERS.remove(uuid);
        if (removed != null) {
            synchronized (removed) {
                if (removed.equippedCount > 0) {
                    removed.equippedCount = 0;
                    EQUIPPED_PLAYER_COUNT.updateAndGet(v -> v > 0 ? v - 1 : 0);
                }
                if (removed.shotContexts != null) {
                    removed.shotContexts = null;
                    ACTIVE_SHOT_CONTEXT_PLAYERS.updateAndGet(v -> v > 0 ? v - 1 : 0);
                }
            }
        }
    }

    /** 服务端停止时清空全部静态状态，避免单人/局域网切换存档残留。 */
    public static void clearAll() {
        PLAYERS.clear();
        EQUIPPED_PLAYER_COUNT.set(0);
        ACTIVE_SHOT_CONTEXT_PLAYERS.set(0);
    }

    /**
     * 定期清理过期状态，避免离线数据长期占用内存。
     */
    public static void cleanupStaleData(int currentTick, int staleThreshold) {
        if (PLAYERS.isEmpty()) {
            return;
        }
        PLAYERS.entrySet().removeIf(entry -> {
            PlayerData data = entry.getValue();
            synchronized (data) {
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
                        ACTIVE_SHOT_CONTEXT_PLAYERS.updateAndGet(v -> v > 0 ? v - 1 : 0);
                    }
                    return true;
                }
                return false;
            }
        });
    }

    /** 清理已经不可能继续命中的射击上下文。 */
    public static void cleanupShotContexts(int currentTick) {
        if (ACTIVE_SHOT_CONTEXT_PLAYERS.get() <= 0 || PLAYERS.isEmpty()) {
            return;
        }
        for (PlayerData data : PLAYERS.values()) {
            synchronized (data) {
                if (data.shotContexts != null && data.shotContexts.pruneExpired(currentTick)) {
                    data.shotContexts = null;
                    ACTIVE_SHOT_CONTEXT_PLAYERS.updateAndGet(v -> v > 0 ? v - 1 : 0);
                }
            }
        }
    }
}
