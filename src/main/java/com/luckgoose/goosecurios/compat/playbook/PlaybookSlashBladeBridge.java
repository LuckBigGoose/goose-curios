package com.luckgoose.goosecurios.compat.playbook;

import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 拔刀剑：重锋隔离桥接类（仅在确认加载 {@code slashblade} 时类加载）。
 */
final class PlaybookSlashBladeBridge {

    private PlaybookSlashBladeBridge() {
    }

    static boolean isHoldingSlashBlade(LivingEntity entity) {
        return entity != null && entity.getMainHandItem().getItem() instanceof ItemSlashBlade;
    }

    static boolean isSlashBladeDamage(ServerPlayer player, DamageSource source) {
        if (source == null || player == null) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof EntityAbstractSummonedSword) {
            return true;
        }
        boolean slashbladeNamespace = source.typeHolder().unwrapKey()
                .map(k -> k.location().getNamespace().startsWith("slashblade"))
                .orElse(false);
        if (slashbladeNamespace) {
            return isMainHandBladeIntact(player);
        }
        if (direct == player && isHoldingSlashBlade(player)) {
            return isMainHandBladeIntact(player);
        }
        return false;
    }

    private static boolean isMainHandBladeIntact(LivingEntity player) {
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ItemSlashBlade)) {
            return true;
        }
        return main.getCapability(ItemSlashBlade.BLADESTATE)
                .map(state -> !state.isBroken())
                .orElse(false);
    }
}
