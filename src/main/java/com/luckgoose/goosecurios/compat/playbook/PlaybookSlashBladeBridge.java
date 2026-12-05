package com.luckgoose.goosecurios.compat.playbook;

import mods.flammpfeil.slashblade.entity.Projectile;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 拔刀剑：重锋及整合包拔刀附属（RoughBlade / 尼格洛兹 / SJAP 等）隔离桥接类（仅在确认加载 {@code slashblade} 时类加载）。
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
        // 覆盖幻影剑、剑气 Drive、次元斩 JudgementCut、斩击特效 SlashEffect 及所有附属继承实体
        if (direct instanceof Projectile) {
            return true;
        }
        if (direct != null && direct != player) {
            ResourceLocation entityKey = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (entityKey != null && isSlashBladeAddonNamespace(entityKey.getNamespace())) {
                return true;
            }
        }
        boolean slashbladeNamespace = source.typeHolder().unwrapKey()
                .map(k -> isSlashBladeAddonNamespace(k.location().getNamespace()))
                .orElse(false);
        if (slashbladeNamespace) {
            return isMainHandBladeIntact(player);
        }
        if (direct == player && isHoldingSlashBlade(player)) {
            return isMainHandBladeIntact(player);
        }
        return false;
    }

    private static boolean isSlashBladeAddonNamespace(String ns) {
        return ns.startsWith("slashblade")
                || "rough_blade".equals(ns)
                || "legendary_slash".equals(ns)
                || "prinegorerouse".equals(ns)
                || "cialloblade".equals(ns)
                || "shizuku".equals(ns)
                || "endless_slash_curse".equals(ns);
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
