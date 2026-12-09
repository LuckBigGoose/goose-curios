package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 赛博精神病全局状态管理器
 * 
 * <p>职责：
 * <ul>
 *   <li>装备状态：记录玩家装备数量</li>
 *   <li>累计分数：记录允许低于0的当前爆头累计值</li>
 *   <li>射击上下文：同一次扳机产生的全部弹丸共享判定并只结算一次</li>
 *   <li>伤害时间：追踪最后一次有效伤害的时间点</li>
 * </ul>
 * 
 * <p>概率机制：每次有效射击未触发时增加累计分数，超时后重置
 * 
 * <p>线程安全：使用ConcurrentHashMap保证多线程环境下的数据安全
 * 
 * @author luckgoose
 * @see CyberPsychosisTaczEvents
 */
public class CyberPsychosisState {

    /** 装备计数：玩家UUID → 装备数量 */
    private static final ConcurrentMap<UUID, Integer> EQUIPPED_COUNTS = new ConcurrentHashMap<>();

    /** 延后装备刷新队列：统一在玩家 Tick 结束时重算真实佩戴数，避免死亡掉落/栏位缩减残留。 */
    private static final Set<UUID> EQUIPMENT_REFRESHES = ConcurrentHashMap.newKeySet();

    public static void requestEquipmentRefresh(UUID uuid) {
        EQUIPMENT_REFRESHES.add(uuid);
    }

    public static boolean consumeEquipmentRefresh(UUID uuid) {
        return !EQUIPMENT_REFRESHES.isEmpty() && EQUIPMENT_REFRESHES.remove(uuid);
    }

    public static boolean hasAnyEquipped() {
        return !EQUIPPED_COUNTS.isEmpty();
    }
    
    /** 内部累计分数：允许低于0，但不会高于配置的最大概率。 */
    private static final ConcurrentMap<UUID, Double> CHANCES = new ConcurrentHashMap<>();
    
    /** 最后造成伤害时间：玩家UUID → 游戏刻 */
    private static final ConcurrentMap<UUID, Integer> LAST_DAMAGE_TICKS = new ConcurrentHashMap<>();

    /** 玩家最后一次仍在线且佩戴饰品的时间。 */
    private static final ConcurrentMap<UUID, Integer> LAST_SEEN_TICKS = new ConcurrentHashMap<>();

    /** 玩家UUID → 原始 long 射击键 → 本次射击共享判定（fastutil 零 String 拼接与 Long 装箱）。 */
    private static final ConcurrentMap<UUID, PlayerShotContexts> SHOT_CONTEXTS =
            new ConcurrentHashMap<>();

    private static final class PlayerShotContexts {
        private final Long2ObjectOpenHashMap<ShotContext> map = new Long2ObjectOpenHashMap<>(8);

        synchronized ShotContext get(long shotKey, int currentTick) {
            ShotContext context = map.get(shotKey);
            if (context != null) {
                context.touch(currentTick);
            }
            return context;
        }

        synchronized ShotContext putIfAbsent(long shotKey, ShotContext proposed) {
            ShotContext existing = map.get(shotKey);
            if (existing != null) {
                return existing;
            }
            map.put(shotKey, proposed);
            return proposed;
        }

        synchronized ShotContext commit(long shotKey, int currentTick) {
            ShotContext context = map.get(shotKey);
            if (context != null && context.tryCommit(currentTick)) {
                return context;
            }
            return null;
        }

        synchronized boolean pruneExpired(int currentTick) {
            if (map.isEmpty()) {
                return true;
            }
            ObjectIterator<Long2ObjectMap.Entry<ShotContext>> it = map.long2ObjectEntrySet().fastIterator();
            while (it.hasNext()) {
                Long2ObjectMap.Entry<ShotContext> entry = it.next();
                if ((long) currentTick - entry.getValue().lastAccessTick > SHOT_CONTEXT_TTL_TICKS) {
                    it.remove();
                }
            }
            return map.isEmpty();
        }
    }

    /** 将旧版 String 射击键映射为稳定 64-bit FNV-1a 键（保留测试/外部调用兼容性）。 */
    static long hashLegacyShotKey(String shotKey) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0, n = shotKey.length(); i < n; i++) {
            h ^= shotKey.charAt(i);
            h *= 0x100000001b3L;
        }
        return h == Long.MIN_VALUE ? 0L : h;
    }

    private static final int SHOT_CONTEXT_TTL_TICKS = 600;

    static final class ShotContext {
        private final boolean headshot;
        private final double initialScore;
        /** 判定时累计分数是否已处于最大概率上限（成就用）。 */
        private final boolean atCap;
        private final AtomicBoolean committed = new AtomicBoolean();
        private volatile int lastAccessTick;

        private ShotContext(boolean headshot, double initialScore, boolean atCap, int currentTick) {
            this.headshot = headshot;
            this.initialScore = initialScore;
            this.atCap = atCap;
            this.lastAccessTick = currentTick;
        }

        boolean atCap() {
            return atCap;
        }

        boolean headshot() {
            return headshot;
        }

        double initialScore() {
            return initialScore;
        }

        private void touch(int currentTick) {
            lastAccessTick = currentTick;
        }

        private boolean tryCommit(int currentTick) {
            touch(currentTick);
            return committed.compareAndSet(false, true);
        }
    }

    /** 检查玩家是否装备赛博精神病 */
    public static boolean isEquipped(UUID uuid) {
        return EQUIPPED_COUNTS.getOrDefault(uuid, 0) > 0;
    }

    /**
     * 设置玩家的装备数量，并初始化触发概率
     * 
     * @param uuid 玩家UUID
     * @param count 装备数量，小于等于0时移除记录
     */
    public static void setEquippedCount(UUID uuid, int count) {
        setEquippedCount(uuid, count, getInitialChance());
    }

    /** 设置装备数量，并使用指定的有效初始概率初始化状态。 */
    public static void setEquippedCount(UUID uuid, int count, double initialChance) {
        if (count > 0) {
            EQUIPPED_COUNTS.put(uuid, count);
            initChance(uuid, initialChance);
        } else {
            clearEquippedState(uuid);
        }
    }

    /** 增加装备计数并初始化触发概率 */
    public static void addEquipped(UUID uuid) {
        addEquipped(uuid, getInitialChance());
    }

    /** 增加装备计数并使用指定的有效初始概率初始化触发概率。 */
    public static void addEquipped(UUID uuid, double initialChance) {
        EQUIPPED_COUNTS.merge(uuid, 1, Integer::sum);
        initChance(uuid, initialChance);
    }

    /** 减少装备计数，使用原子操作保证线程安全 */
    public static void removeEquipped(UUID uuid) {
        EQUIPPED_COUNTS.compute(uuid, (id, count) -> count == null || count <= 1 ? null : count - 1);
        if (!EQUIPPED_COUNTS.containsKey(uuid)) {
            CHANCES.remove(uuid);
            LAST_DAMAGE_TICKS.remove(uuid);
            LAST_SEEN_TICKS.remove(uuid);
            SHOT_CONTEXTS.remove(uuid);
        }
    }

    /** 初始化玩家的触发概率为配置的初始值 */
    public static void initChance(UUID uuid) {
        initChance(uuid, getInitialChance());
    }

    /** 初始化玩家的触发概率为指定的有效初始值。 */
    public static void initChance(UUID uuid, double initialChance) {
        CHANCES.putIfAbsent(uuid, initialChance);
    }

    /** 获取玩家当前的触发概率 */
    public static double getChance(UUID uuid) {
        return getChance(uuid, getInitialChance());
    }

    /** 获取玩家当前的触发概率，缺少状态时使用指定的有效初始值。 */
    public static double getChance(UUID uuid, double initialChance) {
        Double chance = CHANCES.get(uuid);
        if (chance != null) {
            return chance;
        }

        Double previous = CHANCES.putIfAbsent(uuid, initialChance);
        return previous == null ? initialChance : previous;
    }

    /**
     * 检查并重置过期的触发概率
     * 
     * <p>如果距离最后造成伤害的时间超过阈值，重置概率为初始值
     * 
     * @param uuid 玩家UUID
     * @param currentTick 当前游戏刻
     */
    public static void resetChanceIfExpired(UUID uuid, int currentTick) {
        resetChanceIfExpired(uuid, currentTick, getInitialChance());
    }

    /** 检查并使用指定的有效初始概率重置过期状态；首枪前随当前幸运值实时同步初始累计分数。 */
    public static void resetChanceIfExpired(UUID uuid, int currentTick, double initialChance) {
        Integer lastTick = LAST_DAMAGE_TICKS.get(uuid);
        if (lastTick == null) {
            resetChance(uuid, initialChance);
            return;
        }
        int resetAfterTicks = CyberPsychosisConfig.Params.fromConfig().resetAfterTicks();
        if (CyberPsychosisMath.isExpired(lastTick, currentTick, resetAfterTicks)) {
            resetChance(uuid, initialChance);
        }
    }

    /** 更新玩家最后造成伤害的时间 */
    public static void updateLastDamageTick(UUID uuid, int currentTick) {
        LAST_DAMAGE_TICKS.put(uuid, currentTick);
    }

    /** 重置玩家的触发概率为初始值 */
    public static void resetChance(UUID uuid) {
        resetChance(uuid, getInitialChance());
    }

    /** 重置玩家的触发概率为指定的有效初始值。 */
    public static void resetChance(UUID uuid, double initialChance) {
        CHANCES.put(uuid, initialChance);
    }

    /** 增加玩家的触发概率，不超过最大值 */
    public static void increaseChance(UUID uuid) {
        increaseChance(uuid, getInitialChance());
    }

    /** 增加玩家的触发概率，不超过最大值。 */
    public static void increaseChance(UUID uuid, double initialChance) {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        double chanceIncrement = cfg.chanceIncrement();
        double maxChance = cfg.maxChance();
        while (true) {
            Double chance = CHANCES.get(uuid);
            double nextChance = CyberPsychosisMath.increaseScore(
                    chance == null ? Double.NaN : chance,
                    initialChance,
                    chanceIncrement,
                    maxChance);
            if (chance == null) {
                if (CHANCES.putIfAbsent(uuid, nextChance) == null) {
                    return;
                }
            } else if (CHANCES.replace(uuid, chance, nextChance)) {
                return;
            }
        }
    }

    /** 清除玩家的所有状态数据 */
    public static void clear(UUID uuid) {
        clearEquippedState(uuid);
        EQUIPMENT_REFRESHES.remove(uuid);
    }

    /** 服务端停止时清空全部静态状态，避免切换存档残留。 */
    public static void clearAll() {
        EQUIPPED_COUNTS.clear();
        EQUIPMENT_REFRESHES.clear();
        CHANCES.clear();
        LAST_DAMAGE_TICKS.clear();
        LAST_SEEN_TICKS.clear();
        SHOT_CONTEXTS.clear();
    }

    private static void clearEquippedState(UUID uuid) {
        EQUIPPED_COUNTS.remove(uuid);
        CHANCES.remove(uuid);
        LAST_DAMAGE_TICKS.remove(uuid);
        LAST_SEEN_TICKS.remove(uuid);
        SHOT_CONTEXTS.remove(uuid);
    }

    /** 记录玩家仍在线且佩戴饰品，用于清理异常遗留的静态状态。 */
    public static void markSeen(UUID uuid, int currentTick) {
        if (isEquipped(uuid)) {
            LAST_SEEN_TICKS.put(uuid, currentTick);
        }
    }

    /** 获取并续期指定射击的判定上下文（原始 long 键热路径，零分配）。 */
    public static ShotContext getShotContext(UUID uuid, long shotKey, int currentTick) {
        if (SHOT_CONTEXTS.isEmpty()) {
            return null;
        }
        PlayerShotContexts contexts = SHOT_CONTEXTS.get(uuid);
        return contexts == null ? null : contexts.get(shotKey, currentTick);
    }

    /** 创建共享判定（原始 long 键热路径，零 String 拼接）。 */
    public static ShotContext putShotContext(UUID uuid, long shotKey, boolean headshot,
                                             double initialScore, boolean atCap, int currentTick) {
        PlayerShotContexts contexts = SHOT_CONTEXTS.computeIfAbsent(uuid, ignored -> new PlayerShotContexts());
        ShotContext proposed = new ShotContext(headshot, initialScore, atCap, currentTick);
        return contexts.putIfAbsent(shotKey, proposed);
    }

    /** 单次查找并原子提交首次有效伤害，合并原 getShotContext + tryCommitShot 双次查找。 */
    public static ShotContext commitShotContext(UUID uuid, long shotKey, int currentTick) {
        if (SHOT_CONTEXTS.isEmpty()) {
            return null;
        }
        PlayerShotContexts contexts = SHOT_CONTEXTS.get(uuid);
        return contexts == null ? null : contexts.commit(shotKey, currentTick);
    }

    /** 获取并续期指定射击的判定上下文。 */
    public static ShotContext getShotContext(UUID uuid, String shotKey, int currentTick) {
        return shotKey == null ? null : getShotContext(uuid, hashLegacyShotKey(shotKey), currentTick);
    }

    /** 创建指定射击的共享判定；并发重复创建时返回已存在的上下文。 */
    public static ShotContext putShotContext(UUID uuid, String shotKey, boolean headshot,
                                             double initialScore, int currentTick) {
        return putShotContext(uuid, shotKey, headshot, initialScore, false, currentTick);
    }

    /** 创建共享判定，并记录判定时是否处于概率上限。 */
    public static ShotContext putShotContext(UUID uuid, String shotKey, boolean headshot,
                                             double initialScore, boolean atCap, int currentTick) {
        return putShotContext(uuid, hashLegacyShotKey(shotKey), headshot, initialScore, atCap, currentTick);
    }

    /** 首次有效伤害提交成功时返回true，同一射击的后续命中返回false。 */
    public static boolean tryCommitShot(UUID uuid, String shotKey, int currentTick) {
        return shotKey != null && commitShotContext(uuid, hashLegacyShotKey(shotKey), currentTick) != null;
    }

    public static void clearShotContexts(UUID uuid) {
        SHOT_CONTEXTS.remove(uuid);
    }

    /** 清理已不可能继续产生有效命中的射击上下文。 */
    public static void cleanupShotContexts(int currentTick) {
        if (SHOT_CONTEXTS.isEmpty()) {
            return;
        }
        SHOT_CONTEXTS.entrySet().removeIf(playerEntry -> playerEntry.getValue().pruneExpired(currentTick));
    }

    /**
     * 清理过期数据（定期清理机制）
     * 
     * 清理超过指定时间未活动的玩家数据，防止长期运行的服务器内存泄漏
     * 
     * @param currentTick 当前游戏刻
     * @param staleThreshold 过期阈值（tick）
     */
    public static void cleanupStaleData(int currentTick, int staleThreshold) {
        EQUIPPED_COUNTS.keySet().removeIf(uuid -> {
            Integer lastSeenTick = LAST_SEEN_TICKS.get(uuid);
            boolean stale = lastSeenTick == null
                    || (long) currentTick - lastSeenTick > staleThreshold;
            if (stale) {
                CHANCES.remove(uuid);
                LAST_DAMAGE_TICKS.remove(uuid);
                LAST_SEEN_TICKS.remove(uuid);
                SHOT_CONTEXTS.remove(uuid);
            }
            return stale;
        });

        LAST_DAMAGE_TICKS.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        CHANCES.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        LAST_SEEN_TICKS.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
        SHOT_CONTEXTS.keySet().removeIf(uuid -> !EQUIPPED_COUNTS.containsKey(uuid));
    }

    /** 计算幸运值造成的有符号初始分数调整量；负值表示负幸运带来的提升。 */
    public static double getLuckReduction(double luck) {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        return CyberPsychosisMath.getLuckAdjustment(
                luck,
                cfg.luckPerPenaltyStep(),
                cfg.initialChanceReductionPerStep());
    }

    /** 客户端悬浮提示用：按服务端同步参数计算幸运调整量。 */
    public static double getLuckReduction(double luck, CyberPsychosisConfig.Params params) {
        CyberPsychosisConfig.Params p = params != null ? params : CyberPsychosisConfig.effective();
        return CyberPsychosisMath.getLuckAdjustment(
                luck,
                p.luckPerPenaltyStep(),
                p.initialChanceReductionPerStep());
    }

    /** 计算幸运值影响后的内部初始分数，允许低于0但不会超过最大爆头概率。 */
    public static double getEffectiveInitialChance(double luck) {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        return CyberPsychosisMath.getInitialScore(
                cfg.initialChance(),
                cfg.maxChance(),
                luck,
                cfg.luckPerPenaltyStep(),
                cfg.initialChanceReductionPerStep());
    }

    /** 将内部累计分数转换为真正参与随机判定的概率。 */
    public static double getRollChance(double score) {
        return CyberPsychosisMath.getRollChance(score, CyberPsychosisConfig.Params.fromConfig().maxChance());
    }

    private static double getInitialChance() {
        CyberPsychosisConfig.Params cfg = CyberPsychosisConfig.Params.fromConfig();
        return Math.min(cfg.initialChance(), cfg.maxChance());
    }

}
