package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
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

/**
 * 统一事件驱动饰品佩戴索引与玩家登录/重生/切维配置同步入口。
 */
public final class CurioPresenceIndex {

    public static final int BIT_BOND_WILL = 1 << 0;
    public static final int BIT_CYBER_PSYCHOSIS = 1 << 1;
    public static final int BIT_NINE_CALAMITIES = 1 << 2;
    public static final int BIT_LOVINS_WRATH = 1 << 3;
    public static final int BIT_IAIJUTSU_IRONCLAD = 1 << 4;
    public static final int BIT_BOOKBURNER = 1 << 5;
    public static final int BIT_PLAYBOOK = 1 << 6;

    private static final Map<UUID, Integer> SERVER_PLAYER_MASKS = new ConcurrentHashMap<>();
    private static final Set<UUID> NON_PLAYER_LOVINS_WRATH = ConcurrentHashMap.newKeySet();
    private static volatile int globalServerEquippedMask = 0;

    private CurioPresenceIndex() {
    }

    public static boolean hasAnyTracked(int bit) {
        return (globalServerEquippedMask & bit) != 0;
    }

    public static boolean hasTrackedPlayers() {
        return !SERVER_PLAYER_MASKS.isEmpty();
    }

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
        int scanned = scanCurioMask(player);
        if (isTrackableServerPlayer(player)) {
            setServerPlayerMask(uuid, scanned);
        }
        return (scanned & bit) != 0;
    }

    public static void refreshServerPlayer(ServerPlayer player) {
        if (isTrackableServerPlayer(player)) {
            setServerPlayerMask(player.getUUID(), scanCurioMask(player));
        }
    }

    public static void refreshServerPlayerExcluding(ServerPlayer player, @Nullable String excludeSlotId, int excludeSlotIndex) {
        if (isTrackableServerPlayer(player)) {
            setServerPlayerMask(player.getUUID(), scanCurioMaskExcluding(player, excludeSlotId, excludeSlotIndex));
        }
    }

    public static void setServerPlayerMask(UUID uuid, int newMask) {
        if (uuid == null) return;
        Integer prev = SERVER_PLAYER_MASKS.put(uuid, newMask);
        if (prev == null || prev != newMask) {
            recomputeGlobalMask();
        }
    }

    public static void setServerPlayerBit(UUID uuid, int bit, boolean equipped) {
        if (uuid == null) return;
        int oldMask = SERVER_PLAYER_MASKS.getOrDefault(uuid, 0);
        int nextMask = equipped ? (oldMask | bit) : (oldMask & ~bit);
        SERVER_PLAYER_MASKS.put(uuid, nextMask);
        if (nextMask != oldMask) {
            recomputeGlobalMask();
        }
    }

    public static void removeServerPlayer(UUID uuid) {
        if (uuid == null) return;
        Integer prev = SERVER_PLAYER_MASKS.remove(uuid);
        if (prev != null && prev != 0) {
            recomputeGlobalMask();
        }
    }

    public static void setNonPlayerLovinsWrath(UUID uuid, boolean equipped) {
        if (uuid == null) return;
        boolean changed = equipped ? NON_PLAYER_LOVINS_WRATH.add(uuid) : NON_PLAYER_LOVINS_WRATH.remove(uuid);
        if (changed) {
            recomputeGlobalMask();
        }
    }

    public static boolean isNonPlayerLovinsWrathTracked(UUID uuid) {
        return uuid != null && !NON_PLAYER_LOVINS_WRATH.isEmpty() && NON_PLAYER_LOVINS_WRATH.contains(uuid);
    }

    public static boolean hasAnyNonPlayerLovinsWrath() {
        return !NON_PLAYER_LOVINS_WRATH.isEmpty();
    }

    public static void clearServer() {
        SERVER_PLAYER_MASKS.clear();
        NON_PLAYER_LOVINS_WRATH.clear();
        globalServerEquippedMask = 0;
    }

    private static void recomputeGlobalMask() {
        int mask = NON_PLAYER_LOVINS_WRATH.isEmpty() ? 0 : BIT_LOVINS_WRATH;
        for (Integer m : SERVER_PLAYER_MASKS.values()) {
            if (m != null) {
                mask |= m;
            }
        }
        globalServerEquippedMask = mask;
    }

    public static int bitForItem(ItemStack stack) {
        return (stack == null || stack.isEmpty()) ? 0 : bitForItem(stack.getItem());
    }

    public static int bitForItem(Item item) {
        if (item == null) return 0;
        if (item == ModItems.BOND_WILL.get()) return BIT_BOND_WILL;
        if (item == ModItems.CYBER_PSYCHOSIS.get()) return BIT_CYBER_PSYCHOSIS;
        if (item == ModItems.NINE_DEMONS_NINE_CALAMITIES.get()) return BIT_NINE_CALAMITIES;
        if (item == ModItems.LOVINS_WRATH.get()) return BIT_LOVINS_WRATH;
        if (item == ModItems.IAIJUTSU_IRONCLAD.get()) return BIT_IAIJUTSU_IRONCLAD;
        if (item == ModItems.BOOKBURNER_TONGUE_STUD.get()) return BIT_BOOKBURNER;
        if (item == ModItems.THOUSAND_MASKS_PLAYBOOK.get()) return BIT_PLAYBOOK;
        return 0;
    }

    public static int scanCurioMask(LivingEntity entity) {
        return scanCurioMaskExcluding(entity, null, -1);
    }

    public static int scanCurioMaskExcluding(LivingEntity entity, @Nullable String excludeSlotId, int excludeSlotIndex) {
        if (entity == null) return 0;
        var opt = CuriosApi.getCuriosInventory(entity);
        ICuriosItemHandler handler = opt.isPresent() ? opt.orElse(null) : null;
        if (handler == null) return 0;
        Map<String, ICurioStacksHandler> curiosMap = handler.getCurios();
        if (curiosMap == null || curiosMap.isEmpty()) return 0;
        int mask = 0;
        for (Map.Entry<String, ICurioStacksHandler> entry : curiosMap.entrySet()) {
            boolean matchSlotType = excludeSlotId != null && excludeSlotId.equals(entry.getKey());
            IDynamicStackHandler stacks = entry.getValue().getStacks();
            for (int i = 0, slots = stacks.getSlots(); i < slots; i++) {
                if (matchSlotType && i == excludeSlotIndex) continue;
                ItemStack stack = stacks.getStackInSlot(i);
                if (!stack.isEmpty()) {
                    mask |= bitForItem(stack.getItem());
                }
            }
        }
        return mask;
    }

    /** Forge 事件监听器：统一维护服务端佩戴索引与配置包下发。 */
    public static final class Events {

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
                CurioConfigSyncPacket.sendTo(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
                CurioConfigSyncPacket.sendTo(player);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
            if (event.getEntity() instanceof ServerPlayer player) {
                refreshServerPlayer(player);
                CurioConfigSyncPacket.sendTo(player);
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
            if (entity == null || entity.level() == null || entity.level().isClientSide()) return;
            int touched = bitForItem(event.getFrom()) | bitForItem(event.getTo());
            if (touched == 0) return;
            if (entity instanceof ServerPlayer player) {
                refreshServerPlayer(player);
            } else if ((touched & BIT_LOVINS_WRATH) != 0) {
                setNonPlayerLovinsWrath(entity.getUUID(), (scanCurioMask(entity) & BIT_LOVINS_WRATH) != 0);
            }
        }

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public void onPlayerClonePre(PlayerEvent.Clone event) {
            if (event.getEntity() instanceof ServerPlayer player) {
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
            if (entity == null || entity.level() == null || entity.level().isClientSide()) return;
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
