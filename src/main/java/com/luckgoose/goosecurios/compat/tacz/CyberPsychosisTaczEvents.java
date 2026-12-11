package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.UUID;

/**
 * 赛博精神病物品的TACZ枪械模组兼容事件处理器
 * 
 * <p>实现核心游戏机制：
 * <ul>
 *   <li>暴击触发系统：基于概率随机触发爆头效果</li>
 *   <li>概率递增机制：未触发时增加下次触发概率</li>
 *   <li>概率重置机制：触发后或超时后重置概率</li>
 * </ul>
 * 
 * @author luckgoose
 * @see CyberPsychosisState
 */
public class CyberPsychosisTaczEvents {

    /** 同一次扳机生成的全部弹丸共享此射击ID。 */
    private static final String SHOT_ID_TAG = "goose_curios:cyber_psychosis_shot_id";

    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !CyberPsychosisState.hasAnyEquipped()) {
            return;
        }

        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile projectile)
                || !(projectile.getOwner() instanceof ServerPlayer player)
                || !CyberPsychosisState.isEquipped(player.getUUID())) {
            return;
        }
        net.minecraft.nbt.CompoundTag existing = EntityPersistentDataPeek.peek(entity);
        if (existing != null && existing.contains(SHOT_ID_TAG)) {
            return;
        }
        if (!(entity instanceof EntityKineticBullet) && !isTaczEntity(entity)) {
            return;
        }

        long shotId = IGunOperator.fromLivingEntity(player).getDataHolder().shootTimestamp;
        entity.getPersistentData().putLong(SHOT_ID_TAG, shotId);
    }

    /**
     * 为本次射击建立或复用共享爆头判定，状态只在有效伤害阶段提交。
     * 
     * <p>逻辑流程：
     * <ol>
     *   <li>检查并重置过期的内部累计分数</li>
     *   <li>用本次射击的共享结果覆盖原始爆头判定</li>
     *   <li>同一次射击只随机一次，全部弹丸共享结果</li>
     *   <li>等待LivingDamageEvent确认有效伤害后再提交结果</li>
     * </ol>
     * 
     * <p>优先级说明：使用LOWEST优先级，在其他常规处理器之后执行，
     * 确保本饰品的"累积概率爆头"机制能覆盖其他mod/原版的爆头判定结果。
     * 若与其他爆头mod冲突，可考虑调整优先级或配置开关。
     *
     * @param event 枪械伤害事件
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onGunHurt(EntityHurtByGunEvent.Pre event) {
        if (!CyberPsychosisState.hasAnyEquipped() || !(event.getAttacker() instanceof ServerPlayer player)) {
            return;
        }

        UUID uuid = player.getUUID();
        if (event.getHurtEntity() == player || !CyberPsychosisState.isEquipped(uuid)) {
            return;
        }

        long shotKey = getShotKeyLong(event.getBullet());
        if (shotKey == Long.MIN_VALUE) {
            return;
        }
        int currentTick = player.server.getTickCount();
        CyberPsychosisState.ShotContext context = CyberPsychosisState.getShotContext(
                uuid, shotKey, currentTick);
        if (context == null) {
            double luck = player.getAttributeValue(Attributes.LUCK);
            double initialScore = CyberPsychosisState.getEffectiveInitialChance(luck);
            // 成就：幸运将初始概率压到最低（有效初始分数<=0且确实由幸运削减导致）
            if (initialScore <= 0.0D && CyberPsychosisState.getLuckReduction(luck) > 0.0D) {
                GooseAdvancements.trigger(player, GooseAdvancements.CYBER_FORSAKEN);
            }
            CyberPsychosisState.resetChanceIfExpired(uuid, currentTick, initialScore);
            double score = CyberPsychosisState.getChance(uuid, initialScore);
            double rollChance = CyberPsychosisState.getRollChance(score);
            boolean headshot = player.getRandom().nextDouble() < rollChance;
            boolean atCap = score >= CyberPsychosisConfig.Params.fromConfig().maxChance() - 1.0E-9D;
            context = CyberPsychosisState.putShotContext(
                    uuid, shotKey, headshot, initialScore, atCap, currentTick);
        }

        // 原本不是爆头、被强制转为爆头：“此处即为头颅”
        if (context.headshot() && !event.isHeadShot()) {
            triggerConversionAdvancements(player, event, context);
        }
        event.setHeadshot(context.headshot());
    }

    /** 强制爆头相关成就。 */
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
        // TACZ事件不提供命中点：用子弹本 tick 弹道与目标碰撞箱求交，失败则退化为子弹当前位置。
        Vec3 start = bullet.position();
        Vec3 end = start.add(bullet.getDeltaMovement());
        AABB box = target.getBoundingBox().inflate(0.3D);
        Vec3 hitPos = box.clip(start, end).orElse(box.contains(start) ? start : end);
        if (hitPos.y < target.getY() + target.getBbHeight() * 0.5D) {
            GooseAdvancements.trigger(player, GooseAdvancements.CYBER_FOOT_HEADSHOT);
        }
    }

    /** 首次有效伤害结算本次射击；多段命中只提交一次。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamage(LivingDamageEvent event) {
        if (!CyberPsychosisState.hasAnyEquipped() || event.getAmount() <= 0.0F) {
            return;
        }

        DamageSource source = event.getSource();
        ServerPlayer player = resolveGunPlayer(source);
        if (player == null || event.getEntity() == player || !CyberPsychosisState.isEquipped(player.getUUID())) {
            return;
        }

        long shotKey = getShotKeyLong(source.getDirectEntity());
        if (shotKey == Long.MIN_VALUE) {
            return;
        }

        UUID uuid = player.getUUID();
        int currentTick = player.server.getTickCount();
        CyberPsychosisState.ShotContext context = CyberPsychosisState.commitShotContext(
                uuid, shotKey, currentTick);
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

    /**
     * 处理饰品更换事件，更新装备计数
     * 
     * <p>修复：使用原子操作避免竞态条件
     */
    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        boolean fromCyberPsychosis = event.getFrom().is(ModItems.CYBER_PSYCHOSIS.get());
        boolean toCyberPsychosis = event.getTo().is(ModItems.CYBER_PSYCHOSIS.get());
        if (!fromCyberPsychosis && !toCyberPsychosis) {
            return;
        }

        refreshEquipped(player);
        CyberPsychosisState.requestEquipmentRefresh(player.getUUID());
    }

    /** 处理玩家登录事件，初始化装备状态 */
    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipped(player);
        }
    }

    /** 持续记录在线佩戴者，并消费延后的饰品装备刷新请求。 */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }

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

    /** Static-state cleanup cadence and inactivity threshold. */
    private static final int CLEANUP_INTERVAL_TICKS = 36000;
    private static final int STALE_DATA_THRESHOLD_TICKS = 72000;

    /** 每秒清理一次已经不可能继续命中的射击上下文。 */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        int currentTick = event.getServer().getTickCount();
        if (currentTick % 20 == 0) {
            CyberPsychosisState.cleanupShotContexts(currentTick);
        }
        if (currentTick % CLEANUP_INTERVAL_TICKS == 0) {
            CyberPsychosisState.cleanupStaleData(currentTick, STALE_DATA_THRESHOLD_TICKS);
        }
    }

    /** 处理玩家登出事件，清理所有状态数据 */
    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CyberPsychosisState.clear(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        CyberPsychosisState.clearAll();
    }

    /** A projectile cannot survive a dimension transfer as a valid continuation of the old shot. */
    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CyberPsychosisState.clearShotContexts(player.getUUID());
            refreshEquipped(player);
        }
    }

    /** Respawn invalidates any projectile contexts left by the previous player entity. */
    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CyberPsychosisState.clearShotContexts(player.getUUID());
            refreshEquipped(player);
        }
    }

    /** 重新统计玩家当前实际佩戴的赛博精神病数量并同步状态。 */
    private static void refreshEquipped(ServerPlayer player) {
        UUID uuid = player.getUUID();
        double initialScore = CyberPsychosisState.getEffectiveInitialChance(
                player.getAttributeValue(Attributes.LUCK));
        CyberPsychosisState.setEquippedCount(uuid, countEquipped(player), initialScore);
        if (CyberPsychosisState.isEquipped(uuid)) {
            CyberPsychosisState.markSeen(uuid, player.server.getTickCount());
        } else {
            CyberPsychosisState.clearShotContexts(uuid);
        }
    }

    /** 统计玩家装备的赛博精神病数量 */
    private static int countEquipped(ServerPlayer player) {
        return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player)
                .map(handler -> handler.findCurios(ModItems.CYBER_PSYCHOSIS.get()).size())
                .orElse(0);
    }

    private static long getShotKeyLong(Entity projectile) {
        if (!(projectile instanceof Projectile)) {
            return Long.MIN_VALUE;
        }
        net.minecraft.nbt.CompoundTag tag = EntityPersistentDataPeek.peek(projectile);
        if (tag != null && tag.contains(SHOT_ID_TAG)) {
            long shotId = tag.getLong(SHOT_ID_TAG);
            return shotId == Long.MIN_VALUE ? 0L : shotId;
        }
        UUID entityUuid = projectile.getUUID();
        long fallback = entityUuid.getMostSignificantBits() ^ entityUuid.getLeastSignificantBits();
        return fallback == Long.MIN_VALUE ? 0L : fallback;
    }

    private static ServerPlayer resolveGunPlayer(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer sourcePlayer) {
            return sourcePlayer;
        }
        if (source.getDirectEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer ownerPlayer) {
            return ownerPlayer;
        }
        return null;
    }

    private static boolean isTaczEntity(Entity entity) {
        net.minecraft.resources.ResourceLocation entityTypeId =
                BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return entityTypeId != null && "tacz".equals(entityTypeId.getNamespace());
    }
}

