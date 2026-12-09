package com.luckgoose.goosecurios.compat.playbook;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * TACZ 枪械隔离桥接类（仅在确认加载 {@code tacz} 时类加载）。
 */
final class PlaybookTaczBridge {

    private PlaybookTaczBridge() {
    }

    static boolean isTaczGunItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && IGun.getIGunOrNull(stack) != null;
    }

    static boolean isTaczDamage(DamageSource source, @Nullable String damageNs, @Nullable String directEntityNs) {
        if (source == null) {
            return false;
        }
        if (source.getDirectEntity() instanceof EntityKineticBullet) {
            return true;
        }
        if ("tacz".equals(directEntityNs)) {
            return true;
        }
        return "tacz".equals(damageNs);
    }
}
