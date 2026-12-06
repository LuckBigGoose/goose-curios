package com.luckgoose.goosecurios.client;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.GunItemManager;
import com.tacz.guns.client.sound.SoundPlayManager;
import net.minecraft.client.player.LocalPlayer;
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

    static void snapReloadAnimation(LivingEntity entity) {
        if (entity == null) {
            return;
        }
        ItemStack stack = entity.getMainHandItem();
        if (!(stack.getItem() instanceof IGun)) {
            return;
        }
        try {
            if (entity instanceof LocalPlayer lp) {
                var dh = IClientPlayerGunOperator.fromLocalPlayer(lp).getDataHolder();
                if (dh != null) {
                    dh.isBolting = false;
                    dh.clientStateLock = false;
                }
            }
            SoundPlayManager.stopPlayGunSound();
            TimelessAPI.getGunDisplay(stack).ifPresent(display -> {
                var sm = display.getAnimationStateMachine();
                if (sm != null) {
                    sm.trigger("cancel_reload");
                }
            });
        } catch (Throwable ignored) {
        }
    }

    static void clearClientShootCooldown(LivingEntity entity) {
        if (!(entity instanceof LocalPlayer lp)) {
            return;
        }
        try {
            var dh = IClientPlayerGunOperator.fromLocalPlayer(lp).getDataHolder();
            if (dh != null) {
                dh.clientShootTimestamp = 0L;
                dh.isBolting = false;
                dh.clientStateLock = false;
            }
        } catch (Throwable ignored) {
        }
    }

    static void stopGunSound() {
        try {
            SoundPlayManager.stopPlayGunSound();
        } catch (Throwable ignored) {
        }
    }

    static void renderHeadshot(RenderLevelStageEvent event) {
        BondWillHeadshotRenderer.render(event);
    }

    static void clearHeadshotCache() {
        BondWillHeadshotRenderer.clear();
    }

    static boolean isGun(ItemStack stack) {
        return stack.getItem() instanceof IGun;
    }

    static ItemStack representativeGun(ItemStack item) {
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
