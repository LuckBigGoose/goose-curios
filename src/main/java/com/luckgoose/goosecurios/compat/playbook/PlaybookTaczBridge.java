package com.luckgoose.goosecurios.compat.playbook;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * TACZ 枪械隔离桥接类（仅在确认加载 {@code tacz} 时类加载）。
 */
final class PlaybookTaczBridge {

    private PlaybookTaczBridge() {
    }

    static boolean isTaczGunItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && IGun.getIGunOrNull(stack) != null;
    }

    static boolean isTaczDamage(DamageSource source) {
        if (source == null) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof EntityKineticBullet) {
            return true;
        }
        if (direct != null) {
            ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (key != null && "tacz".equals(key.getNamespace())) {
                return true;
            }
        }
        return source.typeHolder().unwrapKey()
                .map(k -> "tacz".equals(k.location().getNamespace()))
                .orElse(false);
    }
}
