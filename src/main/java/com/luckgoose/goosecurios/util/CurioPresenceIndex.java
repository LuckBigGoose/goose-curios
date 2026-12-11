package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.PlayerNetworkGuard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;

/**
 * 统一事件驱动饰品佩戴索引（服务端主线程 / 线程安全读取）：
 * <ul>
 *   <li>将 7 件活跃饰品的佩戴状态收敛为一个 7-bit 整型掩码，按玩家 UUID 缓存。</li>
 *   <li>维护全局 {@link #globalServerEquippedMask}，允许所有热路径以单条位运算（~0.3ns）完成“全服无人佩戴”短路。</li>
 *   <li>单测中使用未触发登录事件的 Mock {@link ServerPlayer} 时自动回退到精确检查，100% 兼容既有单测。</li>
 * </ul>
 */
public final class CurioPresenceIndex {

    public static final int BIT_BOND_WILL = 1 << 0;
    public static final int BIT_CYBER_PSYCHOSIS = 1 << 1;
    public static final int BIT_NINE_CALAMITIES = 1 << 2;
    public static final int BIT_LOVINS_WRATH = 1 << 3;
    public static final int BIT_IAIJUTSU_IRONCLAD = 1 << 4;
    public static final int BIT_BOOKBURNER = 1 << 5;
    public static final int BIT_PLAYBOOK = 1 << 6;
    private static final int BIT_COUNT = 7;

    private static final Map<UUID, Integer> SERVER_PLAYER_MASKS = new ConcurrentHashMap<>();
    private static final Set<UUID> NON_PLAYER_LOVINS_WRATH = ConcurrentHashMap.newKeySet();
    private static final AtomicIntegerArray BIT_REF_COUNTS = new AtomicIntegerArray(BIT_COUNT);
    private static final Object WRITE_LOCK = new Object();
    private static volatile int globalServerEquippedMask = 0;

    private CurioPresenceIndex() {
    }

    /** O(1) 全局快速判断：当前服务端是否有至少一名已索引佩戴者装备了指定饰品位。 */
    public static boolean hasAnyTracked(int bit) {
        return (globalServerEquippedMask & bit) != 0;
    }

    public static boolean hasTrackedPlayers() {
        return !SERVER_PLAYER_MASKS.isEmpty();
    }

    /**
     * 查询玩家是否已进入事件驱动缓存；若命中则返回 {@code Boolean.TRUE/FALSE}，未入缓存返回 {@code null}。
     */
    public static Boolean getCachedServerPlayerBit(UUID uuid, int bit) {
        if (uuid == null || SERVER_PLAYER_MASKS.isEmpty()) {
            return null;
        }
        Integer mask = SERVER_PLAYER_MASKS.get(uuid);
        return mask == null ? null : ((mask & bit) != 0);
    }

    private static boolean isTrackableServerPlayer(@Nullable ServerPlayer player) {
        return PlayerNetworkGuard.isRealClientPlayer(player)
                && player.getUUID() != null
                && !player.hasDisconnected()
                && !player.isRemoved();
    }

    public static boolean isServerPlayerEquipped(ServerPlayer player, int bit) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        Integer cached = uuid != null ? SERVER_PLAYER_MASKS.get(uuid) : null;
        if (cached != null) {
            return (cached & bit) != 0;
        }
        // 仅对真实在线且未断连/未移除玩家惰性建缓存，排除 FakePlayer、单测 Mock 与登出尾阶段
        int scanned = scanCurioMask(player);
        if (isTrackableServerPlayer(player)) {
            setServerPlayerMask(uuid, scanned);
        }
        return (scanned & bit) != 0;
    }

    public static void refreshServerPlayer(ServerPlayer player) {
        if (!isTrackableServerPlayer(player)) {
            return;
        }
        setServerPlayerMask(player.getUUID(), scanCurioMask(player));
    }

    /**
     * 在 {@code ICurio.onUnequip} 中刷新玩家掩码，显式排除即将清空的槽位。
     * Curios 槽位缩减（{@code CurioStacksHandler.loseStacks}）会先调用 {@code onUnequip} 再清空槽位，
     * 且不触发 {@code CurioChangeEvent}；若不排除该槽位会导致旧饰品被重复扫入缓存并长期滞留。
     */
    public static void refreshServerPlayerExcluding(ServerPlayer player, @Nullable String excludeSlotId, int excludeSlotIndex) {
        if (!isTrackableServerPlayer(player)) {
            return;
        }
        setServerPlayerMask(player.getUUID(), scanCurioMaskExcluding(player, excludeSlotId, excludeSlotIndex));
    }

    public static void setServerPlayerMask(UUID uuid, int newMask) {
        if (uuid == null) {
            return;
        }
        synchronized (WRITE_LOCK) {
            Integer prevObj = SERVER_PLAYER_MASKS.put(uuid, newMask);
            int oldMask = prevObj == null ? 0 : prevObj;
            updateGlobalCountsLocked(oldMask, newMask);
        }
    }

    public static void setServerPlayerBit(UUID uuid, int bit, boolean equipped) {
        if (uuid == null) {
            return;
        }
        synchronized (WRITE_LOCK) {
            Integer existing = SERVER_PLAYER_MASKS.get(uuid);
            int oldMask = existing == null ? 0 : existing;
            int nextMask = equipped ? (oldMask | bit) : (oldMask & ~bit);
            SERVER_PLAYER_MASKS.put(uuid, nextMask);
            if (nextMask != oldMask) {
                updateGlobalCountsLocked(oldMask, nextMask);
            }
        }
    }

    public static void removeServerPlayer(UUID uuid) {
        if (uuid == null) {
            return;
        }
        synchronized (WRITE_LOCK) {
            Integer prevObj = SERVER_PLAYER_MASKS.remove(uuid);
            if (prevObj != null && prevObj != 0) {
                updateGlobalCountsLocked(prevObj, 0);
            }
        }
    }

    public static void setNonPlayerLovinsWrath(UUID uuid, boolean equipped) {
        if (uuid == null) {
            return;
        }
        synchronized (WRITE_LOCK) {
            if (equipped) {
                if (NON_PLAYER_LOVINS_WRATH.add(uuid)) {
                    updateGlobalCountsLocked(0, BIT_LOVINS_WRATH);
                }
            } else {
                if (NON_PLAYER_LOVINS_WRATH.remove(uuid)) {
                    updateGlobalCountsLocked(BIT_LOVINS_WRATH, 0);
                }
            }
        }
    }

    public static boolean isNonPlayerLovinsWrathTracked(UUID uuid) {
        return uuid != null && !NON_PLAYER_LOVINS_WRATH.isEmpty() && NON_PLAYER_LOVINS_WRATH.contains(uuid);
    }

    public static boolean hasAnyNonPlayerLovinsWrath() {
        return !NON_PLAYER_LOVINS_WRATH.isEmpty();
    }

    public static void clearServer() {
        synchronized (WRITE_LOCK) {
            SERVER_PLAYER_MASKS.clear();
            NON_PLAYER_LOVINS_WRATH.clear();
            for (int i = 0; i < BIT_COUNT; i++) {
                BIT_REF_COUNTS.set(i, 0);
            }
            globalServerEquippedMask = 0;
        }
    }

    public static int bitForItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        return bitForItem(stack.getItem());
    }

    public static int bitForItem(Item item) {
        if (item == null) {
            return 0;
        }
        if (item == ModItems.BOND_WILL.get()) return BIT_BOND_WILL;
        if (item == ModItems.CYBER_PSYCHOSIS.get()) return BIT_CYBER_PSYCHOSIS;
        if (item == ModItems.NINE_DEMONS_NINE_CALAMITIES.get()) return BIT_NINE_CALAMITIES;
        if (item == ModItems.LOVINS_WRATH.get()) return BIT_LOVINS_WRATH;
        if (item == ModItems.IAIJUTSU_IRONCLAD.get()) return BIT_IAIJUTSU_IRONCLAD;
        if (item == ModItems.BOOKBURNER_TONGUE_STUD.get()) return BIT_BOOKBURNER;
        if (item == ModItems.THOUSAND_MASKS_PLAYBOOK.get()) return BIT_PLAYBOOK;
        return 0;
    }

    /** 单次遍历全部 Curios 槽位，一次性计算 7 件饰品的佩戴掩码（避免 7 个饰品各扫 1 次）。 */
    public static int scanCurioMask(LivingEntity entity) {
        return scanCurioMaskExcluding(entity, null, -1);
    }

    /** 单次遍历全部 Curios 槽位并可选排除指定槽位（用于 {@code onUnequip} 槽位尚未清空前的精确重算）。 */
    public static int scanCurioMaskExcluding(LivingEntity entity, @Nullable String excludeSlotId, int excludeSlotIndex) {
        if (entity == null) {
            return 0;
        }
        var opt = CuriosApi.getCuriosInventory(entity);
        if (!opt.isPresent()) {
            return 0;
        }
        ICuriosItemHandler handler = opt.orElse(null);
        if (handler == null) {
            return 0;
        }
        Map<String, ICurioStacksHandler> curiosMap = handler.getCurios();
        if (curiosMap == null || curiosMap.isEmpty()) {
            return 0;
        }
        int mask = 0;
        Item bondWill = ModItems.BOND_WILL.get();
        Item cyber = ModItems.CYBER_PSYCHOSIS.get();
        Item nine = ModItems.NINE_DEMONS_NINE_CALAMITIES.get();
        Item lovin = ModItems.LOVINS_WRATH.get();
        Item iaijutsu = ModItems.IAIJUTSU_IRONCLAD.get();
        Item bookburner = ModItems.BOOKBURNER_TONGUE_STUD.get();
        Item playbook = ModItems.THOUSAND_MASKS_PLAYBOOK.get();

        for (Map.Entry<String, ICurioStacksHandler> entry : curiosMap.entrySet()) {
            boolean matchSlotType = excludeSlotId != null && excludeSlotId.equals(entry.getKey());
            IDynamicStackHandler stacks = entry.getValue().getStacks();
            int slots = stacks.getSlots();
            for (int i = 0; i < slots; i++) {
                if (matchSlotType && i == excludeSlotIndex) {
                    continue;
                }
                ItemStack stack = stacks.getStackInSlot(i);
                if (stack.isEmpty()) {
                    continue;
                }
                Item item = stack.getItem();
                if (item == bondWill) mask |= BIT_BOND_WILL;
                else if (item == cyber) mask |= BIT_CYBER_PSYCHOSIS;
                else if (item == nine) mask |= BIT_NINE_CALAMITIES;
                else if (item == lovin) mask |= BIT_LOVINS_WRATH;
                else if (item == iaijutsu) mask |= BIT_IAIJUTSU_IRONCLAD;
                else if (item == bookburner) mask |= BIT_BOOKBURNER;
                else if (item == playbook) mask |= BIT_PLAYBOOK;
            }
        }
        return mask;
    }

    private static void updateGlobalCountsLocked(int oldMask, int newMask) {
        int diff = oldMask ^ newMask;
        if (diff == 0) {
            return;
        }
        int rebuilt = globalServerEquippedMask;
        for (int i = 0; i < BIT_COUNT; i++) {
            int bit = 1 << i;
            if ((diff & bit) == 0) {
                continue;
            }
            int delta = (newMask & bit) != 0 ? 1 : -1;
            int updated = BIT_REF_COUNTS.addAndGet(i, delta);
            if (updated < 0) {
                BIT_REF_COUNTS.set(i, 0);
                updated = 0;
            }
            if (updated > 0) {
                rebuilt |= bit;
            } else {
                rebuilt &= ~bit;
            }
        }
        globalServerEquippedMask = rebuilt;
    }

    /** Forge 事件监听器：统一维护服务端佩戴索引，事件优先级设为 HIGHEST 以保证先于业务处理器可见最新状态。 */
    public static final class Events {

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                removeServerPlayer(player.getUUID());
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onCurioChange(CurioChangeEvent event) {
            LivingEntity entity = event.getEntity();
            if (entity == null || entity.level() == null || entity.level().isClientSide()) {
                return;
            }
            int fromBit = bitForItem(event.getFrom());
            int toBit = bitForItem(event.getTo());
            if ((fromBit | toBit) == 0) {
                return;
            }
            if (entity instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            } else if (((fromBit | toBit) & BIT_LOVINS_WRATH) != 0) {
                boolean has = (scanCurioMask(entity) & BIT_LOVINS_WRATH) != 0;
                setNonPlayerLovinsWrath(entity.getUUID(), has);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerClonePre(PlayerEvent.Clone event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                // Curios 在 NORMAL 优先级通过 readTag -> isItemValid -> CurioEquipEvent 迁移饰品；
                // 提前清理旧玩家 UUID 的残留掩码，防止克隆过程中其他逻辑读到旧实体状态。
                removeServerPlayer(player.getUUID());
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onPlayerClone(PlayerEvent.Clone event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onLivingDeath(LivingDeathEvent event) {
            LivingEntity entity = event.getEntity();
            if (entity == null || entity.level() == null || entity.level().isClientSide()) {
                return;
            }
            if (entity instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            } else if (!NON_PLAYER_LOVINS_WRATH.isEmpty()) {
                setNonPlayerLovinsWrath(entity.getUUID(), false);
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
        public void onLivingDrops(LivingDropsEvent event) {
            if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide()) {
                refreshServerPlayer(player);
            }
        }

        @SubscribeEvent
        public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
            if (!event.getLevel().isClientSide() && !NON_PLAYER_LOVINS_WRATH.isEmpty()) {
                setNonPlayerLovinsWrath(event.getEntity().getUUID(), false);
            }
        }

        @SubscribeEvent
        public void onServerStopped(ServerStoppedEvent event) {
            clearServer();
        }
    }
}
