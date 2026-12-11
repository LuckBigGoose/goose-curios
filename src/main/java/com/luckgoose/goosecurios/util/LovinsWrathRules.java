package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * lovin的愤怒的通用规则。
 *
 * <p>物品、事件和Mixin统一调用此类，避免契约规则分散。
 */
public class LovinsWrathRules {
    private static final Logger LOGGER = LoggerFactory.getLogger(LovinsWrathRules.class);
    /** 单个实体同一游戏刻内允许强拆装备/饰品的上限，防止第三方模组强制回装引发死循环刷物品或栈溢出。 */
    private static final int MAX_STRIPS_PER_TICK = 64;
    private static final ThreadLocal<Boolean> STRIPPING = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Map<UUID, StripBudget> STRIP_BUDGETS = new ConcurrentHashMap<>();

    private static final class StripBudget {
        long gameTime;
        int count;

        StripBudget(long gameTime, int count) {
            this.gameTime = gameTime;
            this.count = count;
        }
    }

    public static void clearStripBudgets() {
        STRIP_BUDGETS.clear();
    }

    public static void clearStripBudget(UUID entityId) {
        if (entityId != null) {
            STRIP_BUDGETS.remove(entityId);
        }
    }

    private static boolean tryConsumeStripBudget(LivingEntity entity) {
        if (entity == null || entity.level() == null) {
            return false;
        }
        UUID id = entity.getUUID();
        long tick = entity.level().getGameTime();
        if (STRIP_BUDGETS.size() > 1024) {
            STRIP_BUDGETS.entrySet().removeIf(e -> tick - e.getValue().gameTime > 20L);
        }
        StripBudget budget = STRIP_BUDGETS.compute(id, (k, existing) -> {
            if (existing == null || existing.gameTime != tick) {
                return new StripBudget(tick, 1);
            }
            existing.count++;
            return existing;
        });
        if (budget.count > MAX_STRIPS_PER_TICK) {
            if (budget.count == MAX_STRIPS_PER_TICK + 1) {
                LOGGER.warn("Lovin's Wrath hit per-tick strip cap ({}) for entity {}; aborting further strips this tick to prevent re-equip loop.",
                        MAX_STRIPS_PER_TICK, id);
            }
            return false;
        }
        return true;
    }
    public static boolean hasLovinsWrath(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        boolean serverSide = entity.level() == null || !entity.level().isClientSide();
        if (serverSide) {
            if (entity instanceof ServerPlayer serverPlayer) {
                Boolean cached = CurioPresenceIndex.getCachedServerPlayerBit(serverPlayer.getUUID(), CurioPresenceIndex.BIT_LOVINS_WRATH);
                if (cached != null) {
                    return cached;
                }
                if (serverPlayer.connection != null) {
                    return CurioPresenceIndex.isServerPlayerEquipped(serverPlayer, CurioPresenceIndex.BIT_LOVINS_WRATH);
                }
            } else if (CurioPresenceIndex.hasTrackedPlayers()) {
                return CurioPresenceIndex.isNonPlayerLovinsWrathTracked(entity.getUUID());
            }
        }
        return getLovinsWrath(entity).isPresent();
    }

    public static Optional<SlotResult> getLovinsWrath(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .flatMap(handler -> handler.findFirstCurio(ModItems.LOVINS_WRATH.get()));
    }

    /**
     * 实时扫描实体的 Curios 栏位（绕过玩家佩戴掩码缓存），检查除目标槽位外是否已佩戴「罪业怒火」。
     *
     * <p>用于 {@code CurioEquipEvent}：在 {@code PlayerEvent.Clone}（如死亡不掉落重生或返回主世界）期间，
     * Curios 会在 {@code NORMAL} 优先级逐格反序列化并触发 {@code isItemValid -> CurioEquipEvent}；
     * 若读取旧玩家缓存掩码，会误判新玩家已佩戴而将「罪业怒火」错误退回背包。
     */
    public static boolean hasOtherLovinsWrath(LivingEntity entity, @Nullable String excludeIdentifier, int excludeIndex) {
        if (entity == null) {
            return false;
        }
        // 明确缓存为 FALSE（非 Clone 期间的 null，也非 TRUE）时可直接 O(1) 短路，免去非佩戴者全槽扫描
        if (entity instanceof ServerPlayer sp && (sp.level() == null || !sp.level().isClientSide())) {
            if (Boolean.FALSE.equals(CurioPresenceIndex.getCachedServerPlayerBit(
                    sp.getUUID(), CurioPresenceIndex.BIT_LOVINS_WRATH))) {
                return false;
            }
        } else if (entity.level() != null && !entity.level().isClientSide()
                && CurioPresenceIndex.hasTrackedPlayers()
                && !CurioPresenceIndex.isNonPlayerLovinsWrathTracked(entity.getUUID())) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> {
                    for (Map.Entry<String, ICurioStacksHandler> entry : handler.getCurios().entrySet()) {
                        boolean sameType = excludeIdentifier != null && excludeIdentifier.equals(entry.getKey());
                        IDynamicStackHandler stacks = entry.getValue().getStacks();
                        int slots = stacks.getSlots();
                        for (int slot = 0; slot < slots; slot++) {
                            if (sameType && slot == excludeIndex) {
                                continue;
                            }
                            if (LovinsWrathItem.isLovinsWrath(stacks.getStackInSlot(slot))) {
                                return true;
                            }
                        }
                    }
                    return false;
                })
                .orElse(false);
    }

    public static boolean isAllowedCurio(ItemStack stack) {
        return LovinsWrathItem.isLovinsWrath(stack) || LovinsWrathConfig.isAllowedCurio(stack);
    }

    public static boolean isAllowedWeapon(ItemStack stack) {
        return LovinsWrathConfig.isAllowedWeapon(stack);
    }

    public static boolean isAllowedArmor(ItemStack stack) {
        return LovinsWrathConfig.isAllowedArmor(stack);
    }

    public static boolean isArmorSlot(EquipmentSlot slot) {
        return slot == EquipmentSlot.HEAD
                || slot == EquipmentSlot.CHEST
                || slot == EquipmentSlot.LEGS
                || slot == EquipmentSlot.FEET;
    }

    public static boolean blocksArmor(LivingEntity entity, EquipmentSlot slot, ItemStack stack) {
        return isArmorSlot(slot) && hasLovinsWrath(entity) && !isAllowedArmor(stack);
    }

    /** @return 是否有饰品被卸下并掉落 */
    public static boolean dropOtherCurios(LivingEntity entity, String currentIdentifier, int currentIndex) {
        if (entity.level().isClientSide() || STRIPPING.get()) {
            return false;
        }
        STRIPPING.set(Boolean.TRUE);
        try {
            return CuriosApi.getCuriosInventory(entity).resolve()
                    .map(handler -> dropOtherCurios(handler, currentIdentifier, currentIndex))
                    .orElse(false);
        } finally {
            STRIPPING.set(Boolean.FALSE);
        }
    }

    public static void dropInvalidCurioSlot(LivingEntity entity, String identifier, int index) {
        if (entity.level().isClientSide() || STRIPPING.get()) {
            return;
        }
        STRIPPING.set(Boolean.TRUE);
        try {
            CuriosApi.getCuriosInventory(entity).resolve()
                    .flatMap(handler -> handler.getStacksHandler(identifier))
                    .ifPresent(stacksHandler -> dropCurioSlot(entity, stacksHandler, index));
        } finally {
            STRIPPING.set(Boolean.FALSE);
        }
    }

    /** @return 是否有护甲被卸下并掉落 */
    public static boolean dropInvalidArmor(LivingEntity entity) {
        if (entity.level().isClientSide() || STRIPPING.get()) {
            return false;
        }
        STRIPPING.set(Boolean.TRUE);
        try {
            boolean dropped = false;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!isArmorSlot(slot)) {
                    continue;
                }
                ItemStack stack = entity.getItemBySlot(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                if (isAllowedArmor(stack)) {
                    continue;
                }
                if (!tryConsumeStripBudget(entity)) {
                    break;
                }
                entity.setItemSlot(slot, ItemStack.EMPTY);
                drop(entity, stack);
                dropped = true;
            }
            return dropped;
        } finally {
            STRIPPING.set(Boolean.FALSE);
        }
    }

    public static void dropArmorSlot(LivingEntity entity, EquipmentSlot slot) {
        if (entity.level().isClientSide() || !isArmorSlot(slot) || STRIPPING.get()) {
            return;
        }
        ItemStack stack = entity.getItemBySlot(slot);
        if (stack.isEmpty() || isAllowedArmor(stack) || !tryConsumeStripBudget(entity)) {
            return;
        }
        STRIPPING.set(Boolean.TRUE);
        try {
            entity.setItemSlot(slot, ItemStack.EMPTY);
            drop(entity, stack);
        } finally {
            STRIPPING.set(Boolean.FALSE);
        }
    }

    public static void drop(LivingEntity entity, ItemStack stack) {
        if (!stack.isEmpty()) {
            entity.spawnAtLocation(stack.copy());
        }
    }

    private static boolean dropOtherCurios(ICuriosItemHandler handler, String currentIdentifier, int currentIndex) {
        boolean[] dropped = {false};
        handler.getCurios().forEach((identifier, stacksHandler) -> {
            IDynamicStackHandler stacks = stacksHandler.getStacks();
            for (int slot = 0; slot < stacks.getSlots(); slot++) {
                if (identifier.equals(currentIdentifier) && slot == currentIndex) {
                    continue;
                }
                ItemStack stack = stacks.getStackInSlot(slot);
                if (LovinsWrathItem.isLovinsWrath(stack) || !isAllowedCurio(stack)) {
                    if (dropCurioSlot(handler.getWearer(), stacksHandler, slot)) {
                        dropped[0] = true;
                    }
                }
            }
        });
        return dropped[0];
    }

    private static boolean dropCurioSlot(LivingEntity wearer, ICurioStacksHandler stacksHandler, int slot) {
        IDynamicStackHandler stacks = stacksHandler.getStacks();
        if (slot < 0 || slot >= stacks.getSlots()) {
            return false;
        }

        ItemStack stack = stacks.getStackInSlot(slot);
        if (stack.isEmpty() || !tryConsumeStripBudget(wearer)) {
            return false;
        }

        stacks.setStackInSlot(slot, ItemStack.EMPTY);
        // Preserve the previous stack so Curios removes its modifiers and calls onUnequip.
        drop(wearer, stack);
        return true;
    }
}
