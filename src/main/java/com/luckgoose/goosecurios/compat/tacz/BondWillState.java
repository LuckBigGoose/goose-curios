package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.init.ModEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 邦德的意志全局状态管理器
 * 
 * <p>职责：
 * <ul>
 *   <li>装备状态：记录玩家装备数量</li>
 *   <li>伤害加成：记录当前累积的加成百分比</li>
 *   <li>战斗状态：追踪造成有效枪械伤害的时间点</li>
 * </ul>
 * 
 * <p>脱战判定：当前时间 - 最后造成有效枪械伤害时间 &gt; 脱战阈值
 * 
 * <p>线程安全：使用ConcurrentHashMap保证多线程环境下的数据安全
 * 
 * @author luckgoose
 * @see BondWillTaczEvents
 */
public class BondWillState {

    /** 装备计数：玩家UUID → 装备数量 */
    private static final ConcurrentMap<UUID, Integer> EQUIPPED_COUNTS = new ConcurrentHashMap<>();

    private static final Set<UUID> EQUIPMENT_REFRESHES = ConcurrentHashMap.newKeySet();

    public static void requestEquipmentRefresh(UUID uuid) {
        EQUIPMENT_REFRESHES.add(uuid);
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        return !EQUIPMENT_REFRESHES.isEmpty() && EQUIPMENT_REFRESHES.remove(uuid);
    }

    private static final Set<UUID> SETTINGS_REFRESHES = ConcurrentHashMap.newKeySet();
    private static final ConcurrentMap<UUID, Integer> CACHED_SETTINGS_MASK = new ConcurrentHashMap<>();
    private static final ConcurrentMap<UUID, SyncSnapshot> LAST_SENT_SYNC = new ConcurrentHashMap<>();

    public record SyncSnapshot(
            int progressBits,
            int bonusBits,
            int maxBonusBits,
            int packedFlagsAndSettings,
            int cooldownTicks,
            int timeStopProgressBits
    ) {}

    public static void requestSettingsRefresh(UUID uuid) {
        SETTINGS_REFRESHES.add(uuid);
    }

    public static boolean consumeSettingsRefresh(UUID uuid) {
        return !SETTINGS_REFRESHES.isEmpty() && SETTINGS_REFRESHES.remove(uuid);
    }

    public static int getCachedSettingsMask(UUID uuid, int fallback) {
        Integer mask = CACHED_SETTINGS_MASK.get(uuid);
        return mask != null ? mask : fallback;
    }

    public static void setCachedSettingsMask(UUID uuid, int mask) {
        CACHED_SETTINGS_MASK.put(uuid, mask);
    }

    public static boolean shouldSendSync(UUID uuid, SyncSnapshot snapshot, boolean force) {
        if (force) {
            LAST_SENT_SYNC.put(uuid, snapshot);
            return true;
        }
        SyncSnapshot prev = LAST_SENT_SYNC.get(uuid);
        if (snapshot.equals(prev)) {
            return false;
        }
        LAST_SENT_SYNC.put(uuid, snapshot);
        return true;
    }

    public static void clearSyncCache(UUID uuid) {
        LAST_SENT_SYNC.remove(uuid);
    }

    public static boolean hasAnyEquipped() {
        return !EQUIPPED_COUNTS.isEmpty();
    }

    public static boolean hasAnyActiveState(UUID uuid) {
        return (!CLOAKED_SYNCED.isEmpty() && CLOAKED_SYNCED.contains(uuid))
                || (!BONUSES.isEmpty() && BONUSES.containsKey(uuid))
                || (!LAST_BONUS_TICKS.isEmpty() && LAST_BONUS_TICKS.containsKey(uuid));
    }
    
    /** 伤害加成：玩家UUID → 加成百分比(0.0-1.0) */
    private static final ConcurrentMap<UUID, Double> BONUSES = new ConcurrentHashMap<>();
    
    /** 加成更新时间：玩家UUID → 游戏刻 */
    private static final ConcurrentMap<UUID, Integer> LAST_BONUS_TICKS = new ConcurrentHashMap<>();
    
    /** 最后造成有效枪械伤害时间：玩家UUID → 游戏刻 */
    private static final ConcurrentMap<UUID, Integer> LAST_DAMAGE_DEALT_TICKS = new ConcurrentHashMap<>();

    /** 战斗版本：区分乱序命中的不同射击。 */
    private static final ConcurrentMap<UUID, Long> COMBAT_VERSIONS = new ConcurrentHashMap<>();
    
    /** 已消耗加成的射击：玩家UUID → 扳机ID → 加成快照 */
    private static final ConcurrentMap<UUID, ConcurrentMap<Long, ShotContext>> SHOT_CONTEXTS = new ConcurrentHashMap<>();

    /** 射击上下文保留30秒，覆盖远距离弹道和延迟爆炸。 */
    private static final int SHOT_CONTEXT_TTL_TICKS = 600;

    /** 已向客户端同步为隐匿状态的玩家集合，避免外部移除药水效果后多人端永久隐身。 */
    private static final Set<UUID> CLOAKED_SYNCED = ConcurrentHashMap.newKeySet();

    /** 延后 1 tick 结算的“破绽/暴露”成就判定，避免穿甲多段拆伤首段误判目标存活。 */
    private static final ConcurrentMap<UUID, PendingExposed> PENDING_EXPOSED = new ConcurrentHashMap<>();

    private record PendingExposed(long combatVersion, int triggerTick) {}

    public static void markCloakSynced(UUID uuid) {
        CLOAKED_SYNCED.add(uuid);
    }

    public static boolean clearCloakSynced(UUID uuid) {
        return !CLOAKED_SYNCED.isEmpty() && CLOAKED_SYNCED.remove(uuid);
    }

    public static boolean isCloakSynced(UUID uuid) {
        return !CLOAKED_SYNCED.isEmpty() && CLOAKED_SYNCED.contains(uuid);
    }

    public static void schedulePendingExposed(UUID uuid, long combatVersion, int triggerTick) {
        PENDING_EXPOSED.put(uuid, new PendingExposed(combatVersion, triggerTick));
    }

    public static boolean consumeDuePendingExposed(UUID uuid, int currentTick) {
        if (PENDING_EXPOSED.isEmpty()) {
            return false;
        }
        PendingExposed pending = PENDING_EXPOSED.get(uuid);
        if (pending == null || currentTick < pending.triggerTick()) {
            return false;
        }
        if (!PENDING_EXPOSED.remove(uuid, pending)) {
            return false;
        }
        return COMBAT_VERSIONS.getOrDefault(uuid, 0L) == pending.combatVersion()
                && LAST_DAMAGE_DEALT_TICKS.containsKey(uuid);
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
        return EQUIPPED_COUNTS.getOrDefault(uuid, 0) > 0;
    }

    /**
     * 设置玩家的装备数量
     * 
     * @param uuid 玩家UUID
     * @param count 装备数量，小于等于0时移除记录
     */
    public static void setEquippedCount(UUID uuid, int count) {
        if (count > 0) {
            EQUIPPED_COUNTS.put(uuid, count);
        } else {
            EQUIPPED_COUNTS.remove(uuid);
        }
    }

    /**
     * 判断玩家是否脱离战斗
     * 
     * 脱战条件：距离最后一次战斗行为的时间超过配置阈值（默认100tick）
     * 战斗行为只包括玩家造成有效TACZ枪械伤害，受到伤害和暴露不会进入战斗。
     * 
     * 使用long类型计算避免tick溢出问题（服务器运行约50天后tick会溢出）
     * 
     * @param uuid 玩家UUID
     * @param currentTick 当前游戏刻
     * @return 是否脱战
     */
    public static boolean isOutOfCombat(UUID uuid, int currentTick) {
        int lastCombat = getLastCombatTick(uuid);
        long elapsed = (long) currentTick - lastCombat;
        return elapsed > BondWillConfig.Params.fromConfig().outOfCombatTicks();
    }

    /**
     * 获取脱战冷却剩余时间
     * 
     * 用于客户端HUD显示冷却进度条
     * 使用long类型避免tick溢出
     * 
     * @param uuid 玩家UUID
     * @param currentTick 当前游戏刻
     * @return 剩余冷却时间（tick），最小为0
     */
    public static int getCooldownTicks(UUID uuid, int currentTick) {
        int lastCombat = getLastCombatTick(uuid);
        long elapsed = (long) currentTick - lastCombat;
        long remaining = BondWillConfig.Params.fromConfig().outOfCombatTicks() - elapsed + 1;
        return (int) Math.max(0, Math.min(remaining, Integer.MAX_VALUE));
    }

    /** 默认战斗时间戳，确保新玩家立即处于脱战状态 */
    private static final int DEFAULT_COMBAT_TICK = Integer.MIN_VALUE / 2;

    /**
     * 获取最后一次战斗行为的时间
     * 
     * 只取最后一次造成有效枪械伤害的时间戳。
     * 
     * @param uuid 玩家UUID
     * @return 最后战斗时间戳
     */
    private static int getLastCombatTick(UUID uuid) {
        return LAST_DAMAGE_DEALT_TICKS.getOrDefault(uuid, DEFAULT_COMBAT_TICK);
    }

    /**
     * 标记玩家造成有效枪械伤害。
     * 
     * @param uuid 玩家UUID
     * @param currentTick 当前游戏刻
     */
    public static long markDamageDealt(UUID uuid, int currentTick) {
        LAST_DAMAGE_DEALT_TICKS.put(uuid, currentTick);
        return COMBAT_VERSIONS.merge(uuid, 1L, Long::sum);
    }

    /**
     * 获取当前伤害加成值
     * 
     * @param uuid 玩家UUID
     * @return 伤害加成值（0.0到MAX_BONUS）
     */
    public static double getBonus(UUID uuid) {
        return BONUSES.getOrDefault(uuid, 0.0D);
    }

    /**
     * 获取加成进度（0.0到1.0）
     * 
     * <p>
     * 进度 = 当前加成 / 最大加成
     * 用于判断是否达到时停条件和客户端进度条显示。
     * </p>
     * 
     * @param uuid 玩家UUID
     * @return 加成进度（0.0到1.0）
     */
    public static double getProgress(UUID uuid) {
        double max = BondWillConfig.Params.fromConfig().maxBonus();
        return max <= 0.0D ? 0.0D : Math.min(1.0D, getBonus(uuid) / max);
    }

    /**
     * 更新伤害加成（每tick调用）
     * 每20tick增加一次，支持跳帧，使用原子操作保证线程安全
     */
    public static double tickBonus(UUID uuid, int currentTick) {
        Integer existingTick = LAST_BONUS_TICKS.get(uuid);
        if (existingTick == null) {
            LAST_BONUS_TICKS.put(uuid, currentTick);
            return getBonus(uuid);
        }
        int lastTick = existingTick;
        if (lastTick == currentTick) {
            return getBonus(uuid);
        }
        if (currentTick - lastTick >= 20) {
            int steps = (currentTick - lastTick) / 20;
            BondWillConfig.Params cfg = BondWillConfig.Params.fromConfig();
            double perSecond = cfg.bonusPerSecond();
            double maxBonus = cfg.maxBonus();
            Double prev = BONUSES.get(uuid);
            double current = prev != null ? prev : 0.0D;
            double newBonus = Math.min(current + perSecond * steps, maxBonus);
            BONUSES.put(uuid, newBonus);
            LAST_BONUS_TICKS.put(uuid, lastTick + steps * 20);
            return newBonus;
        }
        return getBonus(uuid);
    }

    /**
     * 清除伤害加成
     * 
     * <p>
     * 清除加成值和加成更新时间戳。
     * 在取消隐身、卸下装备时调用。
     * </p>
     * 
     * @param uuid 玩家UUID
     */
    public static void clearBonus(UUID uuid) {
        BONUSES.remove(uuid);
        LAST_BONUS_TICKS.remove(uuid);
    }

    /**
     * 检查玩家是否处于隐身状态
     * 
     * @param player 服务器玩家
     * @return 是否有BondVanishing效果
     */
    public static boolean isStealthActive(ServerPlayer player) {
        return player.hasEffect(ModEffects.BOND_VANISHING.get());
    }

    /** 隐身效果持续时长与续期阈值：剩余 ≤ 10 tick 时续期到 20 tick，避免每 tick 重发药水同步包与成就触发。 */
    private static final int STEALTH_DURATION_TICKS = 20;
    private static final int STEALTH_REFRESH_THRESHOLD_TICKS = 10;

    /**
     * 激活隐身效果
     *
     * <p>
     * 施加BondVanishing效果，持续 STEALTH_DURATION_TICKS（20tick = 1秒），仅在剩余 ≤ 10tick 时续期。
     * 效果会在每tick刷新，因此实际持续时间取决于隐身条件是否满足。
     * </p>
     *
     * @param player 服务器玩家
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
     * 
     * @param player 服务器玩家
     */
    public static boolean cancelStealth(ServerPlayer player) {
        return cancelStealth(player, ModEffects.BOND_VANISHING.get());
    }

    static boolean cancelStealth(ServerPlayer player, MobEffect effect) {
        return player.removeEffect(effect);
    }

    /**
     * 清除玩家的激活状态
     * 
     * 清除隐身效果和伤害加成，但保留装备计数和战斗时间戳
     * 在卸下装备时调用
     * 
     * @param player 服务器玩家
     */
    public static void clearActiveState(ServerPlayer player) {
        UUID uuid = player.getUUID();
        cancelStealth(player);
        BONUSES.remove(uuid);
        LAST_BONUS_TICKS.remove(uuid);
    }

    /** 获取并续期指定扳机的加成快照。 */
    public static ShotContext getShotContext(UUID uuid, long shotId, int currentTick) {
        ConcurrentMap<Long, ShotContext> contexts = SHOT_CONTEXTS.get(uuid);
        if (contexts == null) {
            return null;
        }
        ShotContext context = contexts.get(shotId);
        if (context != null) {
            context.touch(currentTick);
        }
        return context;
    }

    /** 记录首次有效命中消耗的加成。 */
    public static void putShotContext(UUID uuid, long shotId, double bonus,
                                      long combatVersion, int currentTick) {
        putShotContext(uuid, shotId, bonus, combatVersion, false, currentTick);
    }

    /** 记录首次有效命中消耗的加成，并标记是否在时停中开火。 */
    public static void putShotContext(UUID uuid, long shotId, double bonus,
                                      long combatVersion, boolean timeStop, int currentTick) {
        SHOT_CONTEXTS.computeIfAbsent(uuid, ignored -> new ConcurrentHashMap<>())
                .put(shotId, new ShotContext(bonus, combatVersion, timeStop, currentTick));
    }

    /** 清除玩家尚未结算完的射击。 */
    public static void clearShotContexts(UUID uuid) {
        SHOT_CONTEXTS.remove(uuid);
    }

    /** 仅清除该射击建立的战斗状态。 */
    public static void clearCombatHistory(UUID uuid, long combatVersion) {
        PENDING_EXPOSED.computeIfPresent(uuid, (id, pending) ->
                pending.combatVersion() == combatVersion ? null : pending);
        if (COMBAT_VERSIONS.getOrDefault(uuid, 0L) == combatVersion) {
            LAST_DAMAGE_DEALT_TICKS.remove(uuid);
        }
    }

    /**
     * 清除玩家的所有数据
     * 
     * <p>
     * 清除装备计数、激活状态、战斗时间戳。
     * 在玩家登出时调用，完全移除该玩家的数据。
     * </p>
     * 
     * @param player 服务器玩家
     */
    public static void clear(ServerPlayer player) {
        UUID uuid = player.getUUID();
        clearActiveState(player);
        EQUIPPED_COUNTS.remove(uuid);
        LAST_DAMAGE_DEALT_TICKS.remove(uuid);
        EQUIPMENT_REFRESHES.remove(uuid);
        COMBAT_VERSIONS.remove(uuid);
        SETTINGS_REFRESHES.remove(uuid);
        CACHED_SETTINGS_MASK.remove(uuid);
        LAST_SENT_SYNC.remove(uuid);
        SHOT_CONTEXTS.remove(uuid);
        CLOAKED_SYNCED.remove(uuid);
        PENDING_EXPOSED.remove(uuid);
    }

    /** 服务端停止时清空全部静态状态，避免单人/局域网切换存档残留。 */
    public static void clearAll() {
        EQUIPPED_COUNTS.clear();
        EQUIPMENT_REFRESHES.clear();
        SETTINGS_REFRESHES.clear();
        CACHED_SETTINGS_MASK.clear();
        LAST_SENT_SYNC.clear();
        BONUSES.clear();
        LAST_BONUS_TICKS.clear();
        LAST_DAMAGE_DEALT_TICKS.clear();
        COMBAT_VERSIONS.clear();
        SHOT_CONTEXTS.clear();
        CLOAKED_SYNCED.clear();
        PENDING_EXPOSED.clear();
    }
    
    /**
     * 定期清理过期状态，避免离线数据长期占用内存。
     *
     * @param currentTick 当前游戏刻
     * @param staleThreshold 过期阈值（tick）
     */
    public static void cleanupStaleData(int currentTick, int staleThreshold) {
        // 清理过期的战斗时间戳
        LAST_DAMAGE_DEALT_TICKS.entrySet().removeIf(
            entry -> currentTick - entry.getValue() > staleThreshold
        );
        LAST_BONUS_TICKS.entrySet().removeIf(
            entry -> currentTick - entry.getValue() > staleThreshold
        );
        COMBAT_VERSIONS.keySet().removeIf(uuid ->
                !LAST_DAMAGE_DEALT_TICKS.containsKey(uuid) && !SHOT_CONTEXTS.containsKey(uuid));
        
        // 清理没有装备但仍有数据的UUID（玩家已卸下装备或假人未触发登出）
        BONUSES.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        CACHED_SETTINGS_MASK.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        LAST_SENT_SYNC.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        SETTINGS_REFRESHES.removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
    }

    /** 清理已经不可能继续命中的射击上下文。 */
    public static void cleanupShotContexts(int currentTick) {
        SHOT_CONTEXTS.entrySet().removeIf(playerEntry -> {
            ConcurrentMap<Long, ShotContext> contexts = playerEntry.getValue();
            contexts.entrySet().removeIf(entry ->
                    (long) currentTick - entry.getValue().lastHitTick > SHOT_CONTEXT_TTL_TICKS);
            return contexts.isEmpty();
        });
    }
}

