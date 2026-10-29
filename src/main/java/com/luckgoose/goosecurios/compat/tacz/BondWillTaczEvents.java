package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopManager;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopState;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.BondWillImpactPacket;
import com.luckgoose.goosecurios.network.BondWillSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.config.BondWillConfig;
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
import net.minecraftforge.event.entity.player.PlayerEvent;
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

        UUID uuid = player.getUUID();
        if (BondWillState.consumeEquipmentRefresh(uuid)) {
            BondWillState.setEquippedCount(uuid, countEquipped(player));
            if (!BondWillState.isEquipped(uuid)) {
                cancel(player, false);
                BondWillState.clearShotContexts(uuid);
            }
            sync(player, BondWillState.isStealthActive(player));
        }
        if (!BondWillState.isEquipped(uuid)) {
            cancel(player, true);
            return;
        }

        int currentTick = player.server.getTickCount();

        if (!canStealth(player, uuid, currentTick)) {
            cancel(player, false);
            if (currentTick % SYNC_INTERVAL_TICKS == 0) {
                sync(player, false);
            }
            return;
        }

        BondWillState.activateStealth(player);
        BondWillState.tickBonus(uuid, currentTick);
        tickTimeStop(player, uuid);

        if (currentTick % SYNC_INTERVAL_TICKS == 0) {
            sync(player, true);
        }
    }

    /** 为一次扳机生成的全部弹丸写入相同ID。 */
    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile projectile)
                || !(projectile.getOwner() instanceof ServerPlayer player)
                || !BondWillState.isEquipped(player.getUUID())
                || entity.getPersistentData().contains(SHOT_ID_TAG)) {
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
        DamageSource source = event.getSource();
        boolean gunDamage = isGunDamage(source);

        // 同时供枪械逻辑和冷却惩罚解析攻击者。
        ServerPlayer player = resolveGunPlayer(source);
        if (player == null) {
            return;
        }

        UUID uuid = player.getUUID();
        if (!BondWillState.isEquipped(uuid)) {
            return;
        }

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
            applyBonus(event, shotContext.bonus());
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
                    new BondWillImpactPacket(event.getEntity().getId(), (float) progress)
                );
            }

            long combatVersion = BondWillState.markDamageDealt(uuid, currentTick);
            if (shotId != Long.MIN_VALUE) {
                BondWillState.putShotContext(uuid, shotId, bonus, combatVersion, currentTick);
            }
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

        // 标记造成伤害并取消隐身
        BondWillState.markDamageDealt(uuid, currentTick);
        cancel(player, true);
    }

    private static void applyCooldownDamageReduction(LivingDamageEvent event) {
        double multiplier = 1.0D - BondWillConfig.COOLDOWN_DAMAGE_REDUCTION.get();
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

    /** 无标记的自定义伤害按单次命中处理，不猜测归组。 */
    private static long getShotId(DamageSource source) {
        Entity directEntity = source.getDirectEntity();
        if (directEntity == null || !directEntity.getPersistentData().contains(SHOT_ID_TAG)) {
            return Long.MIN_VALUE;
        }
        return directEntity.getPersistentData().getLong(SHOT_ID_TAG);
    }

    /** 击杀成功时，仅撤销本次射击建立的战斗状态。 */
    @SubscribeEvent
    public void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        DamageSource source = event.getSource();
        if (!isGunDamage(source)) {
            return;
        }

        ServerPlayer player = resolveGunPlayer(source);
        if (player == null) {
            return;
        }

        UUID playerUuid = player.getUUID();
        if (!BondWillState.isEquipped(playerUuid)) {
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
     * 处理玩家切换维度事件，重新统计装备数量
     */
    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BondWillState.clearShotContexts(player.getUUID());
            BondWillState.setEquippedCount(player.getUUID(), countEquipped(player));
            if (!BondWillState.isEquipped(player.getUUID())) {
                cancel(player, true);
            }
        }
    }

    /**
     * 处理玩家登录事件，初始化状态并同步到客户端
     */
    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BondWillState.setEquippedCount(player.getUUID(), countEquipped(player));
            sync(player, false);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BondWillState.clearShotContexts(player.getUUID());
            BondWillState.setEquippedCount(player.getUUID(), countEquipped(player));
            cancel(player, false);
            sync(player, false);
        }
    }

    /**
     * 处理玩家登出事件，清理所有状态数据
     */
    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearTimeStop(player);
            BondWillState.clear(player);
        }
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

    /** 判断玩家是否满足隐身条件：持枪、瞄准、脱战 */
    private static boolean canStealth(ServerPlayer player, UUID uuid, int currentTick) {
        return IGun.mainhandHoldGun(player)
                && IGunOperator.fromLivingEntity(player).getSynAimingProgress() >= BondWillConfig.AIMING_PROGRESS_THRESHOLD.get()
                && BondWillState.isOutOfCombat(uuid, currentTick);
    }

    /** 取消隐身、清空加成、清除时停，并同步到客户端 */
    private static void cancel(ServerPlayer player, boolean sync) {
        UUID uuid = player.getUUID();
        boolean shouldSync = BondWillState.isStealthActive(player)
                          || BondWillState.getBonus(uuid) > 0.0D
                          || BondWillTimeStopState.isTimeStopActive(uuid);
        BondWillState.cancelStealth(player);
        BondWillState.clearBonus(uuid);
        clearTimeStop(player);
        if (sync && shouldSync) {
            sync(player, false);
        }
    }

    /** 处理时停效果的每Tick更新逻辑 */
    private static void tickTimeStop(ServerPlayer player, UUID uuid) {
        if (BondWillState.getProgress(uuid) < 1.0D) {
            return;
        }
        if (BondWillTimeStopState.start(uuid)) {
            BondWillTimeStopManager.addOrUpdateInstance(player);
            sync(player, true);
            return;
        }
        BondWillTimeStopManager.addOrUpdateInstance(player);
        if (BondWillTimeStopState.tick(uuid)) {
            cancel(player, true);
        }
    }

    /** 清除玩家的时停效果 */
    private static void clearTimeStop(ServerPlayer player) {
        BondWillTimeStopState.clear(player.getUUID());
        BondWillTimeStopManager.removeInstance(player);
    }

    /** 向客户端同步当前状态 */
    private static void sync(ServerPlayer player, boolean active) {
        UUID uuid = player.getUUID();
        boolean equipped = BondWillState.isEquipped(uuid);
        int cooldownTicks = equipped ? BondWillState.getCooldownTicks(uuid, player.server.getTickCount()) : 0;
        boolean timeStopActive = BondWillTimeStopState.isTimeStopActive(uuid);
        float countdownProgress = timeStopActive ? BondWillTimeStopState.getCountdownProgress(uuid) : 0.0F;
        ModNetwork.CHANNEL.send(
            PacketDistributor.PLAYER.with(() -> player),
            new BondWillSyncPacket(
                (float) BondWillState.getProgress(uuid),
                (float) BondWillState.getBonus(uuid),
                BondWillConfig.MAX_BONUS.get().floatValue(),
                active,
                equipped,
                cooldownTicks,
                timeStopActive,
                countdownProgress,
                getEquippedSettings(player)
            )
        );
    }

    /** 获取玩家装备的邦德的意志物品的设置 */
    private static CompoundTag getEquippedSettings(ServerPlayer player) {
        return CuriosApi.getCuriosInventory(player)
            .resolve()
            .flatMap(handler -> handler.findCurios(ModItems.BOND_WILL.get()).stream().findFirst())
            .map(result -> BondWillSettings.copySettings(result.stack()))
            .orElse(new CompoundTag());
    }

    /** 统计玩家装备的邦德的意志数量 */
    private static int countEquipped(ServerPlayer player) {
        return com.luckgoose.goosecurios.util.CuriosUtils.countEquippedCurios(player, ModItems.BOND_WILL.get());
    }
}
