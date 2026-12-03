package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * TACZ 枪械隔离桥接类（仅在确认加载 {@code tacz} 时类加载）。
 */
final class PlaybookTaczBridge {

    private PlaybookTaczBridge() {
    }

    static void registerEvents() {
        // LOWEST 优先级且晚于赛博精神病注册：当处于倦怠状态时，强制压制爆头倍率
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                EntityHurtByGunEvent.Pre.class, PlaybookTaczBridge::onGunHurtPre);
    }

    private static void onGunHurtPre(EntityHurtByGunEvent.Pre event) {
        if (!(event.getAttacker() instanceof ServerPlayer player)) {
            return;
        }
        if (!PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(player.getUUID());
        if (data == null) {
            return;
        }
        PlaybookState.Params params = PlaybookState.Params.fromConfig(
                com.luckgoose.goosecurios.combat.CombatStyleAvailability.activeCount());
        long nowTick = player.level().getGameTime();
        if (PlaybookState.wouldHitBeFatigued(data, CombatStyle.TACZ, nowTick, params)) {
            event.setHeadshot(false);
        }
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
