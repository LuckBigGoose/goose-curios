package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.UUID;

/** 赛博精神病 TACZ 枪械概率累积爆头事件处理器。 */
public class CyberPsychosisTaczEvents {

    private static final int CLEANUP_INTERVAL_TICKS = 36000;
    private static final int STALE_DATA_THRESHOLD_TICKS = 72000;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onGunHurt(EntityHurtByGunEvent.Pre event) {
        if (!CyberPsychosisState.hasAnyEquipped() || !(event.getAttacker() instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (event.getHurtEntity() == player || !CyberPsychosisState.isEquipped(uuid)) {
            return;
        }
        long shotKey = TaczShotHelper.getShotKeyLong(event.getBullet(), true);
        if (shotKey == Long.MIN_VALUE) {
            return;
        }
        int currentTick = player.server.getTickCount();
        CyberPsychosisState.ShotContext context = CyberPsychosisState.getShotContext(uuid, shotKey, currentTick);
        if (context == null) {
            double luck = player.getAttributeValue(Attributes.LUCK);
            double initialScore = CyberPsychosisState.getEffectiveInitialChance(luck);
            if (initialScore <= 0.0D && CyberPsychosisState.getLuckReduction(luck) > 0.0D) {
                GooseAdvancements.trigger(player, GooseAdvancements.CYBER_FORSAKEN);
            }
            CyberPsychosisState.resetChanceIfExpired(uuid, currentTick, initialScore);
            double score = CyberPsychosisState.getChance(uuid, initialScore);
            boolean headshot = player.getRandom().nextDouble() < CyberPsychosisState.getRollChance(score);
            boolean atCap = score >= CyberPsychosisConfig.Params.fromConfig().maxChance() - 1.0E-9D;
            context = CyberPsychosisState.putShotContext(uuid, shotKey, headshot, initialScore, atCap, currentTick);
        }
        if (context.headshot() && !event.isHeadShot()) {
            triggerConversionAdvancements(player, event, context);
        }
        event.setHeadshot(context.headshot());
    }

    private static void triggerConversionAdvancements(ServerPlayer player, EntityHurtByGunEvent.Pre event,
                                                      CyberPsychosisState.ShotContext context) {
        GooseAdvancements.trigger(player, GooseAdvancements.CYBER_FIRST_HEADSHOT);
        if (context.atCap()) {
            GooseAdvancements.trigger(player, GooseAdvancements.CYBER_PEAK_PARANOIA);
        }
        if (!GooseAdvancements.hasPendingListener(player, GooseAdvancements.CYBER_FOOT_HEADSHOT)) {
            return;
        }
        Entity target = event.getHurtEntity();
        Entity bullet = event.getBullet();
        if (target == null || bullet == null) {
            return;
        }
        Vec3 start = bullet.position();
        Vec3 end = start.add(bullet.getDeltaMovement());
        AABB box = target.getBoundingBox().inflate(0.3D);
        Vec3 hitPos = box.clip(start, end).orElse(box.contains(start) ? start : end);
        if (hitPos.y < target.getY() + target.getBbHeight() * 0.5D) {
            GooseAdvancements.trigger(player, GooseAdvancements.CYBER_FOOT_HEADSHOT);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamage(LivingDamageEvent event) {
        if (!CyberPsychosisState.hasAnyEquipped() || event.getAmount() <= 0.0F) {
            return;
        }
        DamageSource source = event.getSource();
        ServerPlayer player = TaczShotHelper.resolveGunPlayer(source);
        if (player == null || event.getEntity() == player || !CyberPsychosisState.isEquipped(player.getUUID())) {
            return;
        }
        long shotKey = TaczShotHelper.getShotKeyLong(source.getDirectEntity(), true);
        if (shotKey == Long.MIN_VALUE) {
            return;
        }
        UUID uuid = player.getUUID();
        int currentTick = player.server.getTickCount();
        CyberPsychosisState.ShotContext context = CyberPsychosisState.commitShotContext(uuid, shotKey, currentTick);
        if (context == null) {
            return;
        }
        CyberPsychosisState.updateLastDamageTick(uuid, currentTick);
        if (context.headshot()) {
            CyberPsychosisState.resetChance(uuid, context.initialScore());
        } else {
            CyberPsychosisState.increaseChance(uuid, context.initialScore());
        }
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!event.getFrom().is(ModItems.CYBER_PSYCHOSIS.get()) && !event.getTo().is(ModItems.CYBER_PSYCHOSIS.get())) {
            return;
        }
        refreshEquipped(player);
        CyberPsychosisState.requestEquipmentRefresh(player.getUUID());
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refreshEquipped(player);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        UUID uuid = player.getUUID();
        if (CyberPsychosisState.consumeEquipmentRefresh(uuid)) {
            refreshEquipped(player);
        }
        if (CyberPsychosisState.hasAnyEquipped()) {
            int currentTick = player.server.getTickCount();
            if (currentTick % 200 == 0) {
                CyberPsychosisState.markSeen(uuid, currentTick);
            }
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        int currentTick = event.getServer().getTickCount();
        if (currentTick % 20 == 0) {
            CyberPsychosisState.cleanupShotContexts(currentTick);
        }
        if (currentTick % CLEANUP_INTERVAL_TICKS == 0) {
            CyberPsychosisState.cleanupStaleData(currentTick, STALE_DATA_THRESHOLD_TICKS);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) CyberPsychosisState.clear(player.getUUID());
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        CyberPsychosisState.clearAll();
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CyberPsychosisState.clearShotContexts(player.getUUID());
            refreshEquipped(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CyberPsychosisState.clearShotContexts(player.getUUID());
            refreshEquipped(player);
        }
    }

    private static void refreshEquipped(ServerPlayer player) {
        UUID uuid = player.getUUID();
        double initialScore = CyberPsychosisState.getEffectiveInitialChance(player.getAttributeValue(Attributes.LUCK));
        int count = CuriosApi.getCuriosInventory(player)
                .map(h -> h.findCurios(ModItems.CYBER_PSYCHOSIS.get()).size()).orElse(0);
        CyberPsychosisState.setEquippedCount(uuid, count, initialScore);
        if (CyberPsychosisState.isEquipped(uuid)) {
            CyberPsychosisState.markSeen(uuid, player.server.getTickCount());
        } else {
            CyberPsychosisState.clearShotContexts(uuid);
        }
    }
}
