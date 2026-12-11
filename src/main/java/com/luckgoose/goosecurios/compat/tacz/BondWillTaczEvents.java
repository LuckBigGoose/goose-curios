package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopManager;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopState;
import com.luckgoose.goosecurios.init.ModEffects;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.BondWillCloakSyncPacket;
import com.luckgoose.goosecurios.network.BondWillImpactPacket;
import com.luckgoose.goosecurios.network.BondWillSyncPacket;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.init.ModDamageTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.UUID;

/**
 * 邦德的意志物品的TACZ枪械模组兼容事件处理器
 *
 * <p>实现核心游戏机制：
 * <ul>
 *   <li>隐身蓄力系统：脱战状态下累积伤害加成</li>
 *   <li>伤害加成应用：首次有效命中消耗蓄力，同一次扳机共享快照</li>
 *   <li>时停效果触发：满蓄力时可触发范围时停</li>
 * </ul>
 *
 * @author luckgoose
 * @see BondWillState 状态管理器
 * @see BondWillTimeStopManager 时停管理器
 */
public class BondWillTaczEvents {

    /** 弹丸持久数据中的扳机ID。 */
    private static final String SHOT_ID_TAG = "goose_curios:bond_will_shot_id";

    /** 状态同步间隔：每5个tick同步一次，平衡实时性与带宽 */
    private static final int SYNC_INTERVAL_TICKS = 5;

    /** 过期数据清理间隔：每30分钟清理一次 */
    private static final int CLEANUP_INTERVAL_TICKS = 36000;

    /** 过期数据阈值：1小时未活动则清理 */
    private static final int STALE_DATA_THRESHOLD_TICKS = 72000;

    /**
     * 玩家Tick事件：状态更新、加成累积、时停管理
     *
     * 执行流程：
     * 1. 验证玩家是否装备邦德的意志
     * 2. 判断是否满足隐身条件
     * 3. 更新伤害加成累积值
     * 4. 处理时停效果逻辑
     * 5. 同步状态到客户端
     */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!BondWillState.hasAnyPendingOrActiveWork()) {
            if (!player.getActiveEffectsMap().isEmpty() && BondWillState.isStealthActive(player)) {
                cancel(player, true);
            }
            return;
        }

        UUID uuid = player.getUUID();
        int currentTick = player.server.getTickCount();
        if (BondWillState.consumeDuePendingExposed(uuid, currentTick)) {
            GooseAdvancements.trigger(player, GooseAdvancements.BOND_EXPOSED);
        }
        boolean stealthActive = !player.getActiveEffectsMap().isEmpty() && BondWillState.isStealthActive(player);
        if (!stealthActive && BondWillState.clearCloakSynced(uuid)) {
            syncCloak(player, false);
        }
        boolean settingsRefresh = BondWillState.consumeSettingsRefresh(uuid);
        if (BondWillState.consumeEquipmentRefresh(uuid)) {
            int equippedCount = countEquipped(player);
            BondWillState.setEquippedCount(uuid, equippedCount);
            if (equippedCount <= 0) {
                BondWillState.setCachedSettingsMask(uuid, BondWillSettings.DEFAULT_MASK);
                cancel(player, false);
                BondWillState.clearShotContexts(uuid);
                stealthActive = false;
            } else {
                refreshCachedSettingsMask(player);
            }
            sync(player, stealthActive, true);
        } else if (settingsRefresh) {
            if (BondWillState.isEquipped(uuid)) {
                refreshCachedSettingsMask(player);
                sync(player, stealthActive, true);
            }
        }
        if (!BondWillState.isEquipped(uuid)) {
            if (stealthActive
                    || BondWillState.hasAnyActiveState(uuid)
                    || BondWillTimeStopState.isTimeStopActive(uuid)) {
                cancel(player, true);
            }
            return;
        }

        if (!canStealth(player, uuid, currentTick)) {
            boolean synced = cancel(player, true);
            if (!synced && currentTick % SYNC_INTERVAL_TICKS == 0) {
                sync(player, false);
            }
            return;
        }

        if (BondWillState.activateStealth(player)) {
            syncCloak(player, true);
        }
        BondWillState.tickBonus(uuid, currentTick);
        if (tickTimeStop(player, uuid)) {
            return;
        }

        if (currentTick % SYNC_INTERVAL_TICKS == 0) {
            sync(player, true);
        }
    }

    /** 为一次扳机生成的全部弹丸写入相同ID。 */
    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !BondWillState.hasAnyEquipped()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile projectile)
                || !(projectile.getOwner() instanceof ServerPlayer player)
                || !BondWillState.isEquipped(player.getUUID())) {
            return;
        }
        CompoundTag existingTag = EntityPersistentDataPeek.peek(entity);
        if (existingTag != null && existingTag.contains(SHOT_ID_TAG)) {
            return;
        }
        if (!(entity instanceof EntityKineticBullet) && !isTaczEntity(entity)) {
            return;
        }

        long shotId = IGunOperator.fromLivingEntity(player).getDataHolder().shootTimestamp;
        entity.getPersistentData().putLong(SHOT_ID_TAG, shotId);
    }

    /**
     * 处理生物伤害事件：应用邦德的意志加成或冷却惩罚
     *
     * 此时伤害已经过护甲、抗性等计算，加成为最终独立乘区
     *
     * @param event 生物伤害事件
     */
    @SubscribeEvent
    public void onLivingDamage(LivingDamageEvent event) {
        if (!BondWillState.hasAnyEquipped()) {
            return;
        }
        DamageSource source = event.getSource();
        // 同时供枪械逻辑和冷却惩罚解析攻击者；先过滤非佩戴者与自伤，避免热路径上无谓检查伤害类型。
        ServerPlayer player = resolveGunPlayer(source);
        if (player == null || event.getEntity() == player) {
            return;
        }

        UUID uuid = player.getUUID();
        if (!BondWillState.isEquipped(uuid)) {
            return;
        }

        boolean gunDamage = isGunDamage(source);
        int currentTick = player.server.getTickCount();
        boolean outOfCombat = BondWillState.isOutOfCombat(uuid, currentTick);

        // 冷却惩罚适用于所有可追溯到玩家的伤害。
        if (!gunDamage) {
            if (!outOfCombat) {
                applyCooldownDamageReduction(event);
            }
            return;
        }

        long shotId = getShotId(source);
        BondWillState.ShotContext shotContext = shotId == Long.MIN_VALUE
                ? null
                : BondWillState.getShotContext(uuid, shotId, currentTick);
        if (shotContext != null) {
            if (shotContext.bonus() > 0.0D) {
                applyBonus(event, shotContext.bonus());
            }
            return;
        }

        double bonus = BondWillState.getBonus(uuid);
        if (bonus > 0.0D) {
            applyBonus(event, bonus);
            // 0伤害不消耗蓄力，也不建立射击上下文。
            if (!hasEffectiveDamage(event)) {
                return;
            }

            double progress = BondWillState.getProgress(uuid);
            if (progress >= 0.95 && event.getEntity() != null) {
                ModNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> event.getEntity()),
                    new BondWillImpactPacket(event.getEntity().getId(), player.getId(), (float) progress)
                );
            }

            long combatVersion = BondWillState.markDamageDealt(uuid, currentTick);
            if (shotId != Long.MIN_VALUE) {
                // 在 cancel 清除时停前记录本次射击是否属于时停实例（成就：谢幕）
                BondWillState.putShotContext(uuid, shotId, bonus, combatVersion,
                        BondWillTimeStopState.isTimeStopActive(uuid), currentTick);
            }
            scheduleExposedIfSurvived(uuid, combatVersion, currentTick, event);
            // 只清当前蓄力，保留仍在飞行的旧射击上下文。
            cancel(player, true);
            return;
        }

        if (!outOfCombat) {
            // 冷却期间应用伤害削减
            applyCooldownDamageReduction(event);
        }

        if (!hasEffectiveDamage(event)) {
            return;
        }

        // 标记造成伤害并取消隐身；脱战零蓄力首发同样记录射击上下文，防止同发散弹/穿甲多段命中误受 -90% 惩罚并支持一枪击杀清冷却。
        long combatVersion = BondWillState.markDamageDealt(uuid, currentTick);
        if (outOfCombat) {
            if (shotId != Long.MIN_VALUE) {
                BondWillState.putShotContext(uuid, shotId, 0.0D, combatVersion, false, currentTick);
            }
            scheduleExposedIfSurvived(uuid, combatVersion, currentTick, event);
        }
        cancel(player, true);
    }

    /**
     * 成就：脱战状态下的有效伤害未能击杀，延后 1 tick 判定进入暴露/破绽；
     * 若同发穿甲/多段弹丸在同刻后续伤害中完成击杀，onLivingDeath 会清除该 combatVersion 并取消误判。
     */
    private static void scheduleExposedIfSurvived(UUID uuid, long combatVersion, int currentTick, LivingDamageEvent event) {
        if (event.getEntity() != null && event.getAmount() < event.getEntity().getHealth()) {
            BondWillState.schedulePendingExposed(uuid, combatVersion, currentTick + 1);
        }
    }

    private static void applyCooldownDamageReduction(LivingDamageEvent event) {
        double multiplier = 1.0D - BondWillConfig.Params.fromConfig().cooldownDamageReduction();
        event.setAmount((float) (event.getAmount() * multiplier));
    }

    private static boolean hasEffectiveDamage(LivingDamageEvent event) {
        return event.getAmount() > 0.0F;
    }

    private static void applyBonus(LivingDamageEvent event, double bonus) {
        event.setAmount((float) (event.getAmount() * (1.0D + bonus)));
    }

    /**
     * 判断伤害是否由TACZ枪械造成
     *
     * <p>优化版本：使用 ResourceLocation 比较而非字符串，减少 GC 压力
     *
     * @param source 伤害源
     * @return 是否为枪械伤害
     */
    private static boolean isGunDamage(DamageSource source) {
        // TACZ原生的普通、穿甲和虚空子弹伤害都在此标签中。
        if (source.is(ModDamageTypes.BULLETS_TAG)) {
            return true;
        }

        // RPG等爆炸使用Minecraft爆炸伤害类型，但会保留TACZ子弹为直接来源。
        Entity directEntity = source.getDirectEntity();
        if (directEntity instanceof EntityKineticBullet) {
            return true;
        }

        // 兼容TACZ其他投射物和枪包自定义伤害。
        if (directEntity != null && isTaczEntity(directEntity)) {
            return true;
        }

        // 检查伤害源类型是否包含枪械相关关键字
        String damageType = source.getMsgId();
        return damageType != null && (damageType.contains("bullet") || damageType.contains("gun"));
    }

    /** 解析TACZ伤害的玩家攻击者，兼容子弹作为直接来源的爆炸伤害。 */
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
                net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return entityTypeId != null && "tacz".equals(entityTypeId.getNamespace());
    }

    /**
     * 解析本次射击 ID；若弹丸未在生成阶段写入 SHOT_ID_TAG（例如插件绕过或穿甲子段），
     * 退回基于直接投射物 UUID 派生的稳定 ID，确保同一颗子弹的穿甲/非穿甲拆伤共享 ShotContext。
     */
    static long getShotId(DamageSource source) {
        Entity directEntity = source.getDirectEntity();
        if (directEntity == null) {
            return Long.MIN_VALUE;
        }
        CompoundTag tag = EntityPersistentDataPeek.peek(directEntity);
        if (tag != null && tag.contains(SHOT_ID_TAG)) {
            return tag.getLong(SHOT_ID_TAG);
        }
        UUID entityUuid = directEntity.getUUID();
        long fallback = entityUuid.getLeastSignificantBits() ^ entityUuid.getMostSignificantBits();
        return fallback == Long.MIN_VALUE ? 0L : fallback;
    }

    /** 击杀成功时，仅撤销本次射击建立的战斗状态；佩戴者自身死亡时立即解除隐身与时停。 */
    @SubscribeEvent
    public void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!BondWillState.hasAnyEquipped()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer deadPlayer
                && BondWillState.isEquipped(deadPlayer.getUUID())) {
            cancel(deadPlayer, true);
        }

        DamageSource source = event.getSource();
        ServerPlayer player = resolveGunPlayer(source);
        if (player == null || event.getEntity() == player) {
            return;
        }

        UUID playerUuid = player.getUUID();
        if (!BondWillState.isEquipped(playerUuid) || !isGunDamage(source)) {
            return;
        }

        long shotId = getShotId(source);
        if (shotId == Long.MIN_VALUE) {
            return;
        }
        BondWillState.ShotContext context = BondWillState.getShotContext(
                playerUuid, shotId, player.server.getTickCount());
        if (context != null) {
            // 旧弹丸不能清除它之后的新战斗记录。
            BondWillState.clearCombatHistory(playerUuid, context.combatVersion());
            // 满值加成只可能在隐匿中蓄成，故满值射击击杀即“隐匿中的满值击杀”
            double maxBonus = BondWillConfig.Params.fromConfig().maxBonus();
            if (maxBonus > 0.0D && context.bonus() >= maxBonus - 1.0E-6D) {
                GooseAdvancements.trigger(player, GooseAdvancements.BOND_UNSEEN_KILL);
            }
            if (context.timeStop() && context.addTimeStopKill() >= 3) {
                GooseAdvancements.trigger(player, GooseAdvancements.BOND_CURTAIN_CALL);
            }
        }
    }

    /**
     * 处理饰品更换事件，更新装备计数
     */
    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        boolean fromBondWill = event.getFrom().is(ModItems.BOND_WILL.get());
        boolean toBondWill = event.getTo().is(ModItems.BOND_WILL.get());
        if (!fromBondWill && !toBondWill) {
            return;
        }

        BondWillState.requestEquipmentRefresh(player.getUUID());
    }

    /**
     * 处理玩家切换维度事件，清理旧维度时停/射击上下文并重新统计同步状态
     */
    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            BondWillState.clearShotContexts(uuid);
            BondWillState.clearSyncCache(uuid);
            int count = countEquipped(player);
            BondWillState.setEquippedCount(uuid, count);
            if (count > 0) {
                refreshCachedSettingsMask(player);
            }
            cancel(player, false);
            sync(player, false, true);
        }
    }

    /**
     * 新追踪者开始追踪已处于隐身状态的玩家时补发隐匿同步包，确保多人模式隐身一致。
     */
    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer tracker
                && event.getTarget() instanceof ServerPlayer tracked
                && BondWillState.isStealthActive(tracked)) {
            ModNetwork.sendToPlayer(tracker, new BondWillCloakSyncPacket(tracked.getId(), true));
        }
    }

    /**
     * 处理玩家登录事件，初始化状态并同步到客户端
     */
    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            BondWillState.clearSyncCache(uuid);
            int count = countEquipped(player);
            BondWillState.setEquippedCount(uuid, count);
            if (count > 0) {
                refreshCachedSettingsMask(player);
            }
            sync(player, false, true);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            BondWillState.clearShotContexts(uuid);
            BondWillState.clearSyncCache(uuid);
            int count = countEquipped(player);
            BondWillState.setEquippedCount(uuid, count);
            if (count > 0) {
                refreshCachedSettingsMask(player);
            }
            cancel(player, false);
            sync(player, false, true);
        }
    }

    /** 外部药水驱散（牛奶、Boss 清 Buff、/effect clear）移除隐匿效果时，立刻向多人客户端解除隐身渲染。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onEffectRemove(MobEffectEvent.Remove event) {
        if (event.getEntity() instanceof ServerPlayer player
                && event.getEffect() == ModEffects.BOND_VANISHING.get()
                && BondWillState.clearCloakSynced(player.getUUID())) {
            syncCloak(player, false);
        }
    }

    @SubscribeEvent
    public void onEffectExpired(MobEffectEvent.Expired event) {
        if (event.getEntity() instanceof ServerPlayer player
                && event.getEffectInstance() != null
                && event.getEffectInstance().getEffect() == ModEffects.BOND_VANISHING.get()
                && BondWillState.clearCloakSynced(player.getUUID())) {
            syncCloak(player, false);
        }
    }

    /**
     * 处理玩家登出事件，清理所有状态数据
     */
    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearTimeStop(player);
            if (BondWillState.isStealthActive(player) || BondWillState.clearCloakSynced(player.getUUID())) {
                syncCloak(player, false);
            }
            BondWillState.clear(player);
            CurioConfigSyncPacket.clearSyncCache(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        BondWillState.clearAll();
        BondWillTimeStopState.clearAll();
        CurioConfigSyncPacket.clearAllSyncCache();
    }

    /**
     * 处理服务器Tick事件，定期清理离线玩家的过期数据
     *
     * <p>清理策略：每30分钟清理一次，移除超过1小时未活动的数据
     */
    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        int currentTick = event.getServer().getTickCount();

        if (currentTick % 20 == 0) {
            BondWillState.cleanupShotContexts(currentTick);
        }

        if (currentTick % CLEANUP_INTERVAL_TICKS == 0) {
            BondWillState.cleanupStaleData(currentTick, STALE_DATA_THRESHOLD_TICKS);
        }
    }

    /** 判断玩家是否满足隐身条件：存活、非旁观、持枪、瞄准、脱战 */
    private static boolean canStealth(ServerPlayer player, UUID uuid, int currentTick) {
        return player.isAlive()
                && !player.isSpectator()
                && IGun.mainhandHoldGun(player)
                && IGunOperator.fromLivingEntity(player).getSynAimingProgress() >= BondWillConfig.Params.fromConfig().aimingProgressThreshold()
                && BondWillState.isOutOfCombat(uuid, currentTick);
    }

    /** 取消隐身、清空加成、清除时停，并同步到客户端；若本次已发送状态同步包则返回 {@code true}。 */
    private static boolean cancel(ServerPlayer player, boolean sync) {
        UUID uuid = player.getUUID();
        boolean shouldSync = BondWillState.isStealthActive(player)
                          || BondWillState.isCloakSynced(uuid)
                          || BondWillState.getBonus(uuid) > 0.0D
                          || BondWillTimeStopState.isTimeStopActive(uuid);
        boolean removedEffect = BondWillState.cancelStealth(player);
        if (removedEffect || BondWillState.clearCloakSynced(uuid)) {
            syncCloak(player, false);
        }
        BondWillState.clearBonus(uuid);
        clearTimeStop(player);
        if (sync && shouldSync) {
            sync(player, false);
            return true;
        }
        return false;
    }

    /** 向所有追踪者与玩家本人广播邦德隐匿状态的切换。 */
    private static void syncCloak(ServerPlayer player, boolean cloaked) {
        if (cloaked) {
            BondWillState.markCloakSynced(player.getUUID());
        } else {
            BondWillState.clearCloakSynced(player.getUUID());
        }
        ModNetwork.CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new BondWillCloakSyncPacket(player.getId(), cloaked)
        );
    }

    /** 处理时停效果的每Tick更新逻辑；若时停到期并取消了隐身/时停则返回 {@code true}。 */
    private static boolean tickTimeStop(ServerPlayer player, UUID uuid) {
        if (BondWillState.getProgress(uuid) < 1.0D) {
            return false;
        }
        if (BondWillTimeStopState.start(uuid)) {
            BondWillTimeStopManager.addOrUpdateInstance(player);
            GooseAdvancements.trigger(player, GooseAdvancements.BOND_TIME_STOP);
            sync(player, true);
            return false;
        }
        BondWillTimeStopManager.addOrUpdateInstance(player);
        if (BondWillTimeStopState.tick(uuid)) {
            cancel(player, true);
            return true;
        }
        return false;
    }

    /** 清除玩家的时停效果 */
    private static void clearTimeStop(ServerPlayer player) {
        BondWillTimeStopState.clear(player.getUUID());
        BondWillTimeStopManager.removeInstance(player);
    }

    /** 向客户端同步当前状态（带变更抑制与零 NBT 分配）。 */
    private static void sync(ServerPlayer player, boolean active) {
        sync(player, active, false);
    }

    private static void sync(ServerPlayer player, boolean active, boolean force) {
        UUID uuid = player.getUUID();
        boolean equipped = BondWillState.isEquipped(uuid);
        int cooldownTicks = equipped ? BondWillState.getCooldownTicks(uuid, player.server.getTickCount()) : 0;
        boolean timeStopActive = BondWillTimeStopState.isTimeStopActive(uuid);
        float countdownProgress = timeStopActive ? BondWillTimeStopState.getCountdownProgress(uuid) : 0.0F;
        float progress = (float) BondWillState.getProgress(uuid);
        float bonus = (float) BondWillState.getBonus(uuid);
        float maxBonus = (float) BondWillConfig.Params.fromConfig().maxBonus();
        int settingsMask = equipped
                ? BondWillState.getCachedSettingsMask(uuid, BondWillSettings.DEFAULT_MASK)
                : BondWillSettings.DEFAULT_MASK;

        int packedFlags = (active ? 1 : 0)
                | (equipped ? 2 : 0)
                | (timeStopActive ? 4 : 0)
                | ((settingsMask & BondWillSettings.VALID_MASK) << 3);
        BondWillState.SyncSnapshot snapshot = new BondWillState.SyncSnapshot(
                Float.floatToRawIntBits(progress),
                Float.floatToRawIntBits(bonus),
                Float.floatToRawIntBits(maxBonus),
                packedFlags,
                cooldownTicks,
                timeStopActive ? Float.floatToRawIntBits(countdownProgress) : 0
        );
        if (!BondWillState.shouldSendSync(uuid, snapshot, force)) {
            return;
        }
        ModNetwork.sendToPlayer(player,
            new BondWillSyncPacket(
                progress,
                bonus,
                maxBonus,
                active,
                equipped,
                cooldownTicks,
                timeStopActive,
                countdownProgress,
                settingsMask
            )
        );
    }

    /** 刷新并缓存玩家装备的邦德的意志设置掩码（仅在装备/设置变更或登录时扫描 Curios）。 */
    private static int refreshCachedSettingsMask(ServerPlayer player) {
        int mask = CuriosApi.getCuriosInventory(player)
            .resolve()
            .flatMap(handler -> handler.findCurios(ModItems.BOND_WILL.get()).stream().findFirst())
            .map(result -> BondWillSettings.maskOf(result.stack()))
            .orElse(BondWillSettings.DEFAULT_MASK);
        BondWillState.setCachedSettingsMask(player.getUUID(), mask);
        return mask;
    }

    private static int countEquipped(ServerPlayer player) {
        return CuriosApi.getCuriosInventory(player)
                .map(handler -> handler.findCurios(ModItems.BOND_WILL.get()).size())
                .orElse(0);
    }
}
