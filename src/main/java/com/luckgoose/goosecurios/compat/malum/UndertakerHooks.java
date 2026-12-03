package com.luckgoose.goosecurios.compat.malum;

import com.luckgoose.goosecurios.init.ModItems;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * 面向 Mixin 的轻量静态桥接钩子（不直接暴露 Malum 专有类型签名，确保类加载安全）
 */
public final class UndertakerHooks {

    /** 标记该精魂处于战场悬停锁定阶段（禁止原版 50 格自动索敌飞向玩家；进入 2 格后解除此标记交由原版飞向玩家） */
    public static final String TAG_LANTERN_HOVER_LOCK = "goose_curios_lantern_hover_lock";

    private UndertakerHooks() {
    }

    public static boolean isLanternEquipped(LivingEntity entity) {
        if (entity == null || !ModItems.UNDERTAKER_LANTERN.isPresent()) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> !handler.findCurios(ModItems.UNDERTAKER_LANTERN.get()).isEmpty())
                .orElse(false);
    }

    public static boolean isHoverLockedSpirit(Entity entity) {
        return entity != null && entity.getPersistentData().getBoolean(TAG_LANTERN_HOVER_LOCK);
    }

    public static boolean isInChainDamage() {
        return MalumCompat.isLoaded() && MalumUndertakerBridge.isInChainDamage();
    }

    public static boolean isScytheProjectile(Entity entity) {
        return entity != null && MalumCompat.isLoaded() && MalumUndertakerBridge.isScytheProjectile(entity);
    }

    public static boolean onMalumPickupSpirit(LivingEntity collector, ItemStack stack) {
        if (!MalumCompat.isLoaded()) {
            return false;
        }
        return MalumUndertakerBridge.onInterceptPickupSpirit(collector, stack);
    }

    public static boolean onMalumSpawnSpiritsOnDeath(LivingDeathEvent event) {
        if (!MalumCompat.isLoaded()) {
            return false;
        }
        return MalumUndertakerBridge.onInterceptSpawnSpiritsOnDeath(event);
    }
}
