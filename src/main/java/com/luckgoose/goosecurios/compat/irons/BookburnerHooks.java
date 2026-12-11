package com.luckgoose.goosecurios.compat.irons;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** 供 Mixin 调用的双端安全钩子门面。 */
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
}
