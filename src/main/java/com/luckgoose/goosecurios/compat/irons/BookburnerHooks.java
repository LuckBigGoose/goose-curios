package com.luckgoose.goosecurios.compat.irons;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * 供 Mixin 调用的轻量安全钩子门面（双端安全，不直接引用客户端类）。
 */
public final class BookburnerHooks {

    private BookburnerHooks() {
    }

    public static boolean isInstantCastActive(LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() && BookburnerState.isClientLocalEquipped();
        }
        return BookburnerState.isServerEquipped(player.getUUID());
    }

    public static boolean isCooldownBorrowActive(LivingEntity entity) {
        return isInstantCastActive(entity);
    }
}
