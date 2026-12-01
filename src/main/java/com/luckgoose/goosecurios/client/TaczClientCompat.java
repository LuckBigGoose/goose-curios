package com.luckgoose.goosecurios.client;

import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.GunItemManager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import java.util.Map;

final class TaczClientCompat {

    private TaczClientCompat() {
    }

    static boolean mainhandHoldGun(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return IGun.mainhandHoldGun(entity);
    }

    static void renderHeadshot(RenderLevelStageEvent event) {
        BondWillHeadshotRenderer.render(event);
    }

    static boolean isGun(ItemStack stack) {
        return stack.getItem() instanceof IGun;
    }

    static ItemStack representativeGun(ItemStack item) {
        // A bare gun item has no GunId and cannot resolve TACZ's model or name.
        return TimelessAPI.getAllClientGunIndex().stream()
                .sorted(Map.Entry.comparingByKey())
                .filter(entry -> {
                    var registered = GunItemManager.getGunItemRegistryObject(entry.getValue().getItemType());
                    return registered != null && registered.isPresent() && registered.get() == item.getItem()
                            && TimelessAPI.getCommonGunIndex(entry.getKey()).isPresent();
                })
                .findFirst().map(entry -> GunItemBuilder.create().setId(entry.getKey()).build())
                .orElse(ItemStack.EMPTY);
    }
}
