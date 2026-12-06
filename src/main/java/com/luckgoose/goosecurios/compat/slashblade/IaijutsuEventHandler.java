package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.mixin.LivingEntityLastHurtAccessor;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.IaijutsuGuardInputPacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.ShortStatusMessagePacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.AngerLevel;
import net.minecraft.world.entity.monster.warden.AngerManagement;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownEgg;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * 寸鞘·明镜见切服务端核心事件处理器。
 */
public class IaijutsuEventHandler {

    public static final UUID SHEATHED_SPEED_UUID = UUID.fromString("91c7d412-6e8b-4a3f-9d15-2b8e04c71a93");
    public static final UUID GUARD_SLOW_UUID = UUID.fromString("c4e28b51-3f9a-47d2-8b61-5a19e0f27c84");
    public static final UUID TARGET_STAGGER_SPEED_UUID = UUID.fromString("e6a31d90-7c4b-4f1a-9e28-3b5c8d1f0a62");
    private static final String SHEATHED_SPEED_NAME = "goose_curios:iaijutsu_sheathed_speed";
    private static final String GUARD_SLOW_NAME = "goose_curios:iaijutsu_guard_slow";
    private static final String TARGET_STAGGER_SPEED_NAME = "goose_curios:iaijutsu_target_stagger_slow";
    private static final int SYNC_INTERVAL_TICKS = 3;
    private static final int RANK_SYNC_BATCH_TICKS = 2;
    private static final int RANK_KEEPALIVE_SYNC_TICKS = 10;
    private static final int TARGET_STAGGER_KNOCKBACK_GRACE_TICKS = 2;
    private static final int LEASE_PRUNE_INTERVAL_TICKS = 200;
    private static final int TAUNT_LEASE_GRACE_TICKS = 8;
    private static final double MAX_BLOCKABLE_LIVING_ATTACK_DIST_SQ = 32.0D * 32.0D;
    private static final double MAX_MELEE_PARRY_KNOCKBACK_DIST_SQ = 25.0D;

    /** 延迟初始化注册表标签，避免纯单元测试或早期静态方法调用触发未引导的 {@link Registries} 初始化。 */
    private static final class BossTags {
        static final TagKey<EntityType<?>> FORGE_BOSSES =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "bosses"));
        static final TagKey<EntityType<?>> COMMON_BOSSES =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("c", "bosses"));
    }

    private static final Map<UUID, PendingDamageScale> PENDING_DEFENDER_SCALES = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingRankRestore> PENDING_DEFENDER_RANK_RESTORES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> BUFFERED_RANK_POINTS = new ConcurrentHashMap<>();
    private static final Map<UUID, TauntLease> TAUNT_LEASES = new ConcurrentHashMap<>();
    private static final Set<UUID> STAGGER_SLOW_APPLIED = ConcurrentHashMap.newKeySet();
    /** 成就「一念」：满剑势完美反击释放后的有效截止 gameTime（覆盖 SA 实体延迟结算）。 */
    private static final Map<UUID, Long> ONE_THOUGHT_ARMED_UNTIL = new ConcurrentHashMap<>();
    private static final int ONE_THOUGHT_ARM_TICKS = 200;
    /** 完美格挡弹反投射物时记录原发射者 UUID 的持久化数据键。 */
    private static final String REFLECT_ORIGINAL_OWNER_TAG = "goose_curios_iai_reflect_owner";
    private static final int UNMOVING_REQUIRED_STREAK = 10;
    private static final int PARRY_CHAIN_REQUIRED = 3;
    private static int serverTickPruneCounter;

    private record PendingDamageScale(long gameTime, DamageSource source, double multiplier) {
    }

    private record PendingRankRestore(long gameTime, DamageSource source, long basePoints, SlashBladeCompat.RankTarget targetTier) {
    }

    private record TauntLease(UUID playerUuid, ResourceKey<Level> dimension, long expireGameTime, double radiusSq) {
    }

    public static boolean shouldMuteHurtSound(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return false;
        }
        return IaijutsuIroncladState.getOrCreate(uuid).hurtSoundMuteTicks() > 0;
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
            CurioConfigSyncPacket.sendTo(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
            CurioConfigSyncPacket.sendTo(player);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            boolean wasGuarding = IaijutsuIroncladState.isGuarding(uuid);
            if (IaijutsuIroncladState.isEquipped(uuid)) {
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
                IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
                IaijutsuIroncladState.releaseGuard(data, params);
                data.setLastBlockedAttackerId(-1);
                updateMovementModifiers(player, SlashBladeCompat.isSlashBlade(player.getMainHandItem()), data, params);
            }
            if (wasGuarding) {
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        IaijutsuFxPacket.guardStance(player.getId(), false));
            }
            clearTauntLeasesForPlayer(uuid);
            PENDING_DEFENDER_SCALES.remove(uuid);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            SlashBladeCompat.clearPlayer(uuid);
            refreshEquipment(player);
            CurioConfigSyncPacket.sendTo(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        boolean wasGuarding = IaijutsuIroncladState.isGuarding(uuid);
        IaijutsuIroncladState.clearPlayer(uuid);
        IaijutsuIroncladState.clearTargetStagger(uuid);
        SlashBladeCompat.clearPlayer(uuid);
        PENDING_DEFENDER_SCALES.remove(uuid);
        PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
        BUFFERED_RANK_POINTS.remove(uuid);
        ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
        clearTauntLeasesForPlayer(uuid);
        removeAllMovementModifiers(event.getEntity());
        if (wasGuarding && event.getEntity() instanceof ServerPlayer player) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> player),
                    IaijutsuFxPacket.guardStance(player.getId(), false));
        }
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        IaijutsuIroncladState.clearAll();
        SlashBladeCompat.clearAll();
        PENDING_DEFENDER_SCALES.clear();
        PENDING_DEFENDER_RANK_RESTORES.clear();
        BUFFERED_RANK_POINTS.clear();
        TAUNT_LEASES.clear();
        STAGGER_SLOW_APPLIED.clear();
        ONE_THOUGHT_ARMED_UNTIL.clear();
        serverTickPruneCounter = 0;
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
        if (++serverTickPruneCounter >= LEASE_PRUNE_INTERVAL_TICKS) {
            serverTickPruneCounter = 0;
            MinecraftServer server = event.getServer();
            if (server != null) {
                if (server.overworld() != null) {
                    long overworldTime = server.overworld().getGameTime();
                    IaijutsuIroncladState.pruneExpiredStaggeredTargets(dim -> {
                        ServerLevel sl = server.getLevel(dim);
                        return sl != null ? sl.getGameTime() : null;
                    }, overworldTime);
                }
                pruneExpiredTauntLeases(server);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        UUID deadUuid = event.getEntity().getUUID();
        triggerKillAdvancements(event.getEntity(), event.getSource());
        IaijutsuIroncladState.clearTargetStagger(deadUuid);
        removeTargetStaggerSlow(event.getEntity());
        TAUNT_LEASES.remove(deadUuid);
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            PENDING_DEFENDER_SCALES.remove(uuid);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
            ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
            clearTauntLeasesForPlayer(uuid);
            SlashBladeCompat.clearPlayer(uuid);
            removeAllMovementModifiers(player);
            if (IaijutsuIroncladState.isEquipped(uuid)) {
                boolean wasGuarding = IaijutsuIroncladState.isGuarding(uuid);
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
                IaijutsuIroncladState.resetTransientOnDeath(data);
                if (wasGuarding) {
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            IaijutsuFxPacket.guardStance(player.getId(), false));
                }
                syncToClient(player, false, data, IaijutsuIroncladState.Params.fromConfig());
            }
        }
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            IaijutsuIroncladState.clearTargetStagger(living.getUUID());
            removeTargetStaggerSlow(living);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingUseItemStart(LivingEntityUseItemEvent.Start event) {
        handleStaggeredUseItemStart(event);
    }

    static void handleStaggeredUseItemStart(LivingEntityUseItemEvent.Start event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        if (!IaijutsuIroncladState.isTargetStaggered(entity.getUUID(), entity.level().getGameTime())) {
            return;
        }
        ItemStack stack = event.getItem();
        if (entity instanceof Mob || isRangedAttackUseAnim(stack)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onProjectileSpawnWhileStaggered(EntityJoinLevelEvent event) {
        handleStaggeredProjectileSpawn(event);
    }

    static void handleStaggeredProjectileSpawn(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        if (!(event.getEntity() instanceof Projectile projectile)) {
            return;
        }
        Entity owner = projectile.getOwner();
        if (owner instanceof LivingEntity livingOwner
                && IaijutsuIroncladState.isTargetStaggered(livingOwner.getUUID(), event.getLevel().getGameTime())) {
            event.setCanceled(true);
        }
    }

    private static boolean isRangedAttackUseAnim(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        UseAnim anim = stack.getUseAnimation();
        return anim == UseAnim.BOW || anim == UseAnim.CROSSBOW || anim == UseAnim.SPEAR;
    }

    @SubscribeEvent
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        if (!IaijutsuIroncladState.hasStaggeredTargets() && STAGGER_SLOW_APPLIED.isEmpty()) {
            return;
        }
        UUID uuid = entity.getUUID();
        long now = entity.level().getGameTime();
        if (!IaijutsuIroncladState.isTargetStaggered(uuid, now)) {
            if (STAGGER_SLOW_APPLIED.remove(uuid)) {
                removeTargetStaggerSlow(entity);
            }
            return;
        }
        if (!entity.isAlive()) {
            IaijutsuIroncladState.clearTargetStagger(uuid);
            removeTargetStaggerSlow(entity);
            return;
        }

        applyTargetStaggerSlow(entity);
        if (entity.isUsingItem() && (entity instanceof Mob || isRangedAttackUseAnim(entity.getUseItem()))) {
            entity.stopUsingItem();
        }
        entity.setSprinting(false);
        entity.swinging = false;

        long elapsed = IaijutsuIroncladState.getTargetStaggerElapsed(entity.getUUID(), now);
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
            if (mob.getMoveControl() != null) {
                mob.getMoveControl().strafe(0.0F, 0.0F);
            }
            mob.zza = 0.0F;
            mob.xxa = 0.0F;
            mob.setJumping(false);
        }
        // 保留前 2 tick 轻微击退惯性，随后短暂锁稳水平位移（保留重力防悬空）
        if (elapsed >= TARGET_STAGGER_KNOCKBACK_GRACE_TICKS) {
            Vec3 vel = entity.getDeltaMovement();
            entity.setDeltaMovement(0.0D, Math.min(0.0D, vel.y), 0.0D);
            entity.hurtMarked = true;
        }
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            IaijutsuIroncladState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onAttackEntity(AttackEntityEvent event) {
        handleAttackEntity(event,
                SlashBladeCompat::isSlashBlade,
                (serverPlayer, saAuthorized) -> SlashBladeCompat.isAuthorizedCounterAttack(serverPlayer, saAuthorized));
    }

    static void handleAttackEntity(AttackEntityEvent event,
                                   Predicate<ItemStack> slashBladeCheck,
                                   java.util.function.BiPredicate<ServerPlayer, Boolean> authorizedCounterAttackCheck) {
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        if (IaijutsuIroncladState.isTargetStaggered(player.getUUID(), player.level().getGameTime())) {
            event.setCanceled(true);
            return;
        }
        if (IaijutsuIroncladState.isEquipped(player.getUUID())
                && slashBladeCheck.test(player.getMainHandItem())) {
            // 放行已授权反击 SA 经由拔刀剑 AttackManager.doMeleeAttack（state.onClick() == true）
            // 或受控 SA 施放栈触发的近战斩击结算（旋刃、平突、樱花终结、虚空斩及同类附属 SA）；
            // 玩家主动左键平砍时 onClick 恒为 false，继续严格拦截。
            if (player instanceof ServerPlayer serverPlayer) {
                boolean saAuthorized = IaijutsuIroncladState.getOrCreate(serverPlayer.getUUID()).isExecutingSaAuthorized();
                if (authorizedCounterAttackCheck.test(serverPlayer, saAuthorized)) {
                    return;
                }
            }
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        Player player = event.getEntity();
        if (!player.level().isClientSide()
                && IaijutsuIroncladState.isEquipped(player.getUUID())
                && SlashBladeCompat.isSlashBlade(player.getMainHandItem())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !SlashBladeCompat.isSlashBlade(event.getItemStack())) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer && IaijutsuIroncladState.isEquipped(serverPlayer.getUUID())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    public static void handleGuardInput(ServerPlayer player, IaijutsuGuardInputPacket.Action action, long inputId) {
        UUID uuid = player.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid) || !player.isAlive()) {
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(mainHand);
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);

        switch (action) {
            case GUARD_DOWN -> {
                if (!holdingBlade) {
                    return;
                }
                if (IaijutsuIroncladState.tryStartGuard(data, inputId, params)) {
                    if (player.isUsingItem()) {
                        player.stopUsingItem();
                    }
                    // 允许右键架刀随时打断 SA 挥砍或收刀后摇（保留 activeSaBuffTicksRemaining 以便已生成的 SA 实体正常结算伤害）
                    SlashBladeCompat.interruptComboForGuard(player);
                    updateMovementModifiers(player, true, data, params);
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            IaijutsuFxPacket.guardStance(player.getId(), true));
                }
            }
            case GUARD_UP -> {
                boolean wasGuarding = data.phase() == IaijutsuIroncladState.Phase.GUARDING;
                IaijutsuIroncladState.releaseGuard(data, inputId, params);
                updateMovementModifiers(player, holdingBlade, data, params);
                if (wasGuarding) {
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            IaijutsuFxPacket.guardStance(player.getId(), false));
                }
            }
            case TRIGGER_COUNTER -> {
                if (!holdingBlade || data.phase() != IaijutsuIroncladState.Phase.COUNTER_READY) {
                    return;
                }
                if (!SlashBladeCompat.canBladeUseSlashArts(mainHand)) {
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.45F, 1.35F);
                    ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                            new ShortStatusMessagePacket(
                                    Component.translatable("message.goose_curios.iaijutsu_ironclad.sealed_or_broken"), 30));
                    return;
                }

                Entity fallbackTarget = data.lastBlockedAttackerId() >= 0
                        ? player.level().getEntity(data.lastBlockedAttackerId())
                        : null;
                IaijutsuIroncladState.CounterSnapshot snapshot = IaijutsuIroncladState.snapshotCounter(data);
                IaijutsuIroncladState.LeftClickCounterOutcome leftOut =
                        IaijutsuIroncladState.triggerLeftClickCounter(data, inputId, params);
                if (!leftOut.triggered()) {
                    return;
                }

                String saCombo = SlashBladeCompat.triggerCounterSlashArt(
                        player, leftOut.perfectSaFreeAndCrit(), fallbackTarget);
                if (saCombo.isEmpty()) {
                    IaijutsuIroncladState.rollbackTriggeredSa(data, snapshot);
                } else {
                    if (leftOut.perfectSaFreeAndCrit()
                            && IaijutsuSettings.isPerfectSoundEnabled(getEquippedSettingsMask(player))) {
                        SlashBladeCompat.playPiercingSound(player);
                    }
                    // 成就「一念」：仅满剑势完美格挡反击成功释放时挂起判定
                    if (leftOut.grade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                            && params.maxPressureStacks() > 0
                            && leftOut.consumedStacks() >= params.maxPressureStacks()) {
                        ONE_THOUGHT_ARMED_UNTIL.put(uuid, player.level().getGameTime() + ONE_THOUGHT_ARM_TICKS);
                    } else {
                        ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
                    }
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            IaijutsuFxPacket.syncMotion(player.getId(), saCombo, (float) leftOut.saSpeedBonus()));
                }
                updateMovementModifiers(player, true, data, params);
            }
        }
        syncToClient(player, holdingBlade, data, params);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (IaijutsuIroncladState.consumeEquipmentRefresh(uuid)) {
            refreshEquipment(player);
        }
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            removeWearerMovementModifiers(player);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
            return;
        }

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        if (player.invulnerableTime <= 10) {
            data.setLastIframeDamage(0.0F);
        }
        ItemStack mainHand = player.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(mainHand);
        boolean bladeSheathed = !holdingBlade || SlashBladeCompat.isBladeSheathed(player, mainHand);
        boolean wasGuarding = data.phase() == IaijutsuIroncladState.Phase.GUARDING;
        boolean wasCounterReady = data.phase() == IaijutsuIroncladState.Phase.COUNTER_READY;

        IaijutsuIroncladState.TickOutcome outcome =
                IaijutsuIroncladState.tick(data, holdingBlade, holdingBlade && !bladeSheathed, params);

        if (wasGuarding && data.phase() != IaijutsuIroncladState.Phase.GUARDING) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    IaijutsuFxPacket.guardStance(player.getId(), false));
        }

        // 0. 反击 SA 逐帧步进加速（完美/精准格挡提速奖励，严格 +1 步进防止漏段）
        if (holdingBlade && outcome.extraSaSteps() > 0) {
            SlashBladeCompat.advanceCounterSaTick(player, outcome.extraSaSteps());
            bladeSheathed = SlashBladeCompat.isBladeSheathed(player, mainHand);
        }

        // 1. 持刀非失衡期间维持分级评分（自动攀升与保底均最高至 S；精准 SS / 完美 SSS 在保鲜期满后自然衰减回落至 S 止跌）
        boolean shouldMaintainRank = holdingBlade && data.phase() != IaijutsuIroncladState.Phase.VULNERABLE;
        boolean canAutoGainRank = holdingBlade && data.phase() == IaijutsuIroncladState.Phase.IDLE && bladeSheathed;
        if (shouldMaintainRank) {
            int pointsToApply = 0;
            if (canAutoGainRank) {
                if (outcome.rankPointsToGrant() > 0) {
                    int totalBuffered = BUFFERED_RANK_POINTS.merge(uuid, outcome.rankPointsToGrant(), Integer::sum);
                    if (player.tickCount % RANK_SYNC_BATCH_TICKS == 0 && totalBuffered > 0) {
                        BUFFERED_RANK_POINTS.put(uuid, 0);
                        pointsToApply = totalBuffered;
                    }
                } else {
                    Integer leftover = BUFFERED_RANK_POINTS.remove(uuid);
                    if (leftover != null && leftover > 0) {
                        pointsToApply = leftover;
                    }
                }
            } else {
                Integer leftover = BUFFERED_RANK_POINTS.remove(uuid);
                if (leftover != null && leftover > 0) {
                    pointsToApply = leftover;
                }
            }
            boolean holdActive = data.rankHoldTicksRemaining() > 0;
            boolean heartbeatSync = (player.tickCount % RANK_KEEPALIVE_SYNC_TICKS == 0);
            boolean frozenNow = SlashBladeCompat.maintainConcentrationRank(
                    player, data.isRankFrozen(), pointsToApply, holdActive, heartbeatSync);
            data.setRankFrozen(frozenNow);
        } else {
            data.setRankFrozen(false);
            BUFFERED_RANK_POINTS.remove(uuid);
        }

        // 2. 剑势叠层音阶提示
        if (outcome.newlyGainedStacks() > 0) {
            playAscendingStackChime(player, data.stacks(params.maxPressureStacks()), params.maxPressureStacks());
            triggerFullMomentumIfReached(player, data, params);
        }

        // 3. 持刀期间持续吸引周围敌对生物仇恨
        if (holdingBlade && player.isAlive() && !player.isCreative() && !player.isSpectator()
                && params.aggroRadius() > 0.5D
                && player.tickCount % Math.max(2, params.aggroIntervalTicks()) == 0) {
            attractNearbyHostileAggro(player, params.aggroRadius(), params.aggroIntervalTicks());
        }

        updateMovementModifiers(player, holdingBlade, data, params);

        if (player.tickCount % SYNC_INTERVAL_TICKS == 0
                || outcome.newlyGainedStacks() > 0
                || (wasCounterReady && data.phase() != IaijutsuIroncladState.Phase.COUNTER_READY)) {
            syncToClient(player, holdingBlade, data, params);
        }
    }

    /**
     * 在投射物碰撞结算前（{@link ProjectileImpactEvent}）直接截获完美格挡弹反与连击自动偏折：
     * 彻底避免原版 {@code AbstractArrow.onHitEntity} 的 {@code scale(-0.1)} 反向落地，以及火球/凋灵之首直接引爆销毁。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile == null || projectile.level().isClientSide() || !projectile.isAlive()) {
            return;
        }
        if (!(event.getRayTraceResult() instanceof EntityHitResult entityHit)
                || !(entityHit.getEntity() instanceof ServerPlayer defender)) {
            return;
        }
        if (!defender.isAlive() || isHarmlessOrFriendlyProjectile(defender, projectile)) {
            return;
        }
        UUID uuid = defender.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return;
        }
        if (!SlashBladeCompat.isSlashBlade(defender.getMainHandItem())) {
            return;
        }
        ResourceLocation projTypeId = projectile.getType() != null
                ? BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType())
                : null;
        if (projTypeId != null && isContinuousHazardEntityId(projTypeId.getPath().toLowerCase(Locale.ROOT))) {
            return;
        }

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        boolean candidatePerfect = data.phase() == IaijutsuIroncladState.Phase.GUARDING
                && data.guardElapsedTicks() < params.perfectWindowTicks();
        boolean candidateFollowUp = data.followUpSafetyTicksRemaining() > 0;
        if (!candidatePerfect && !candidateFollowUp) {
            return;
        }

        boolean frontArc = isInFrontGuardArc(defender, projectile.getBoundingBox().getCenter(), params.guardFacingAngleDegrees());
        if (!frontArc) {
            return;
        }

        long now = defender.level().getGameTime();
        String sourceKey = resolveProjectileSourceKey(projectile);
        boolean previewContinuous = IaijutsuIroncladState.wouldRecordAsContinuousStream(data, sourceKey, now, params);
        if (!IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, true, sourceKey, now, previewContinuous, params)) {
            return;
        }

        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, true, true, sourceKey, now, continuousStream, params);
        triggerGuardAdvancements(defender, data, params, outcome);
        if (outcome.grade() != IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
            return;
        }

        event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        updateMovementModifiers(defender, true, data, params);

        Entity owner = projectile.getOwner();
        Entity targetEntity = owner != null ? owner : projectile;
        if (!outcome.followUpAutoParry()) {
            data.setLastBlockedAttackerId(targetEntity.getId());
        }

        float estimatedDamage = estimateProjectileImpactDamage(projectile);
        defender.invulnerableTime = Math.max(defender.invulnerableTime, 14);
        float syncedIframeDamage = Math.max(data.lastIframeDamage(), estimatedDamage);
        data.setLastIframeDamage(syncedIframeDamage);
        syncVanillaLastHurt(defender, syncedIframeDamage);

        Vec3 impactOrigin = projectile.getBoundingBox().getCenter();
        Vec3 impactDir = computeImpactDirectionFromPos(defender, impactOrigin);
        Vec3 sparkPos = computeBladeClashPositionFromPos(defender, impactOrigin);
        float bladeFacingYaw = defender.getYRot();

        reflectProjectile(defender, projectile, true);

        if (!outcome.followUpAutoParry()) {
            SlashBladeCompat.elevateConcentrationToTier(defender, SlashBladeCompat.RankTarget.SSS, data.isRankFrozen());
            data.setRankFrozen(true);
        }
        if (outcome.newlyGainedStacks() > 0) {
            playAscendingStackChime(defender, data.stacks(params.maxPressureStacks()), params.maxPressureStacks());
        }

        int curStacks = data.stacks(params.maxPressureStacks());
        boolean fullAzure = curStacks >= params.maxPressureStacks() || outcome.chainBonusCount() > 0;
        ServerLevel serverLevel = defender.serverLevel();
        boolean clashSoundAllowed = IaijutsuSettings.isSoundEnabledForGrade(getEquippedSettingsMask(defender), true, false);

        if (outcome.followUpAutoParry()) {
            if (data.shouldEmitFollowUpFx(now)) {
                if (clashSoundAllowed) {
                    serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                            ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 0.72F,
                            1.02F + serverLevel.random.nextFloat() * 0.08F);
                }
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                        IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                                bladeFacingYaw, estimatedDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                                fullAzure, true, false));
            }
            syncToClient(defender, true, data, params);
            return;
        }

        if (clashSoundAllowed) {
            serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                    ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 1.05F,
                    1.00F + serverLevel.random.nextFloat() * 0.07F);
        }
        applyClashKnockback(defender, owner, projectile, impactDir, true, false);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, estimatedDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                        fullAzure, false, false));
        syncToClient(defender, true, data, params);
    }

    /**
     * 拦截短暂击昏硬直中的近战目标攻击，以及反击 SA 结算帧内同步反弹回佩戴者的反伤/反射伤害。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingAttackStaggerAndReflectionGuard(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer defender
                && IaijutsuPenetrationHandler.isPlayerInReflectionGuard(defender, event.getSource())) {
            event.setCanceled(true);
            return;
        }
        Entity srcDirect = event.getSource().getDirectEntity();
        Entity srcAttacker = event.getSource().getEntity();
        if (srcDirect instanceof LivingEntity livingSrc && srcDirect == srcAttacker
                && IaijutsuIroncladState.isTargetStaggered(livingSrc.getUUID(), livingSrc.level().getGameTime())) {
            event.setCanceled(true);
        }
    }

    /**
     * 高优先级仅处理 0 伤害取消型【完美格挡】与【连击自动偏折】，优先于其他模组的被动闪避触发；
     * 非完美格挡与易伤惩罚延后至 {@link EventPriority#LOW}，确保被其他模组取消的攻击绝不产生幽灵破防、清链或脏倍率。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttackPerfectGuard(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer defender)) {
            return;
        }
        float rawDamage = event.getAmount();
        if (!defender.isAlive() || rawDamage <= 0.0F || defender.isInvulnerableTo(event.getSource())) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (isFriendlyAttacker(defender, event.getSource().getEntity())) {
            return;
        }

        UUID uuid = defender.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return;
        }
        ItemStack blade = defender.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(blade)) {
            return;
        }
        if (!isBlockableDirectAttack(defender, event.getSource())) {
            return;
        }

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        if (defender.invulnerableTime <= 10) {
            data.setLastIframeDamage(0.0F);
        }

        boolean frontArc = isInFrontGuardArc(defender, event.getSource(), params.guardFacingAngleDegrees());
        if (!frontArc) {
            return;
        }

        long now = defender.level().getGameTime();
        boolean bypassesCooldown = event.getSource().is(DamageTypeTags.BYPASSES_COOLDOWN);
        String sourceKey = resolveSourceKey(event.getSource());

        float vanillaLastHurt = defender.invulnerableTime > 10.0F
                ? ((LivingEntityLastHurtAccessor) defender).goose_curios$getLastHurt()
                : 0.0F;
        float effectiveLastHurt = Math.max(vanillaLastHurt, data.lastIframeDamage());

        if (!bypassesCooldown && defender.invulnerableTime > 10.0F) {
            if (data.followUpSafetyTicksRemaining() > 0) {
                IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
                event.setCanceled(true);
                Entity direct = event.getSource().getDirectEntity();
                if (direct instanceof Projectile proj) {
                    reflectProjectile(defender, proj, true);
                }
                if (data.shouldEmitFollowUpFx(now)) {
                    Vec3 sparkPos = computeBladeClashPosition(defender, event.getSource());
                    ServerLevel serverLevel = defender.serverLevel();
                    if (IaijutsuSettings.isPerfectSoundEnabled(getEquippedSettingsMask(defender))) {
                        serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                                ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 0.72F,
                                1.02F + serverLevel.random.nextFloat() * 0.08F);
                    }
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                            IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                                    defender.getYRot(), rawDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                                    false, true, false));
                }
                return;
            }
            if (rawDamage <= effectiveLastHurt + 1.0E-4F) {
                return;
            }
        }

        boolean wouldBeContinuous = IaijutsuIroncladState.wouldRecordAsContinuousStream(data, sourceKey, now, params);
        if (!IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, true, sourceKey, now, wouldBeContinuous, params)) {
            return;
        }

        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, true, true, sourceKey, now, continuousStream, params);
        triggerGuardAdvancements(defender, data, params, outcome);
        if (outcome.grade() == IaijutsuIroncladState.GuardGrade.NONE) {
            return;
        }
        applyGuardOutcome(event, defender, uuid, data, params, true, now, bypassesCooldown, rawDamage, effectiveLastHurt, outcome);
    }

    /**
     * 低优先级处理精准格挡、普通格挡（及破防）、未格挡/背刺（默认 +50%）与失衡 +200% 易伤，
     * 仅在所有前置模组未取消本次攻击时执行状态变更。
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer defender)) {
            return;
        }
        float rawDamage = event.getAmount();
        if (!defender.isAlive() || rawDamage <= 0.0F || defender.isInvulnerableTo(event.getSource())) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        UUID uuid = defender.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return;
        }

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        if (defender.invulnerableTime <= 10) {
            data.setLastIframeDamage(0.0F);
        }
        float vanillaLastHurt = defender.invulnerableTime > 10.0F
                ? ((LivingEntityLastHurtAccessor) defender).goose_curios$getLastHurt()
                : 0.0F;
        float effectiveLastHurt = Math.max(vanillaLastHurt, data.lastIframeDamage());

        ItemStack blade = defender.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(blade);
        long now = defender.level().getGameTime();
        boolean bypassesCooldown = event.getSource().is(DamageTypeTags.BYPASSES_COOLDOWN);

        // 严格过滤持续伤害、环境伤害与友伤/自伤：不触发格挡，也不触发未格挡惩罚（仅在失衡期内承受失衡易伤）
        if (!isBlockableDirectAttack(defender, event.getSource())) {
            if (!bypassesCooldown && defender.invulnerableTime > 10.0F && rawDamage <= effectiveLastHurt + 1.0E-4F) {
                if (rawDamage > vanillaLastHurt) {
                    syncVanillaLastHurt(defender, effectiveLastHurt);
                    event.setCanceled(true);
                }
                return;
            }
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            if (data.phase() == IaijutsuIroncladState.Phase.VULNERABLE && data.vulnerableTicksRemaining() > 0) {
                double mult = 1.0D + Math.max(0.0D, params.staggerExtraDamage());
                PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(now, event.getSource(), mult));
            } else {
                PENDING_DEFENDER_SCALES.remove(uuid);
            }
            return;
        }

        String sourceKey = resolveSourceKey(event.getSource());
        boolean frontArc = isInFrontGuardArc(defender, event.getSource(), params.guardFacingAngleDegrees());

        if (!bypassesCooldown && defender.invulnerableTime > 10.0F) {
            // 原版无敌帧内未超过上次有效伤害的幽灵受击：直接忽略，若原版 lastHurt 落后于记录值则同步并取消以防差额漏伤
            if (rawDamage <= effectiveLastHurt + 1.0E-4F) {
                if (rawDamage > vanillaLastHurt) {
                    syncVanillaLastHurt(defender, effectiveLastHurt);
                    event.setCanceled(true);
                }
                return;
            }
        }

        // 登记同源受击频率（仅记录穿透无敌帧或真实有效受击，避免史莱姆等被动贴身无敌帧碰撞误判高频流）
        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);

        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, holdingBlade, frontArc, sourceKey, now, continuousStream, params);
        triggerGuardAdvancements(defender, data, params, outcome);

        // 未格挡 / 背后受击 / 失衡期受击
        if (outcome.grade() == IaijutsuIroncladState.GuardGrade.NONE) {
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            if (!bypassesCooldown) {
                data.setLastIframeDamage(Math.max(effectiveLastHurt, rawDamage));
            }
            if (Math.abs(outcome.incomingDamageMultiplier() - 1.0D) > 1.0E-4D) {
                PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(now, event.getSource(), outcome.incomingDamageMultiplier()));
            } else {
                PENDING_DEFENDER_SCALES.remove(uuid);
            }
            syncToClient(defender, holdingBlade, data, params);
            return;
        }

        applyGuardOutcome(event, defender, uuid, data, params, holdingBlade, now, bypassesCooldown, rawDamage, effectiveLastHurt, outcome);
    }

    private static void applyGuardOutcome(LivingAttackEvent event,
                                          ServerPlayer defender,
                                          UUID uuid,
                                          IaijutsuIroncladState.PlayerData data,
                                          IaijutsuIroncladState.Params params,
                                          boolean holdingBlade,
                                          long now,
                                          boolean bypassesCooldown,
                                          float rawDamage,
                                          float effectiveLastHurt,
                                          IaijutsuIroncladState.GuardOutcome outcome) {
        // 三阶格挡命中（完美格挡 / 精准格挡 / 普通格挡）
        IaijutsuIroncladState.GuardGrade grade = outcome.grade();
        boolean isPerfect = grade == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD;
        boolean isPrecise = grade == IaijutsuIroncladState.GuardGrade.PRECISE_GUARD;
        updateMovementModifiers(defender, holdingBlade, data, params);

        Entity direct = event.getSource().getDirectEntity();
        Entity attacker = event.getSource().getEntity();
        Entity targetEntity = attacker != null ? attacker : direct;
        if (targetEntity != null && (isPerfect || isPrecise) && !outcome.followUpAutoParry()) {
            data.setLastBlockedAttackerId(targetEntity.getId());
        }

        Vec3 impactDir = computeImpactDirection(defender, event.getSource());
        Vec3 sparkPos = computeBladeClashPosition(defender, event.getSource());
        float bladeFacingYaw = defender.getYRot();

        if (outcome.incomingDamageMultiplier() <= 1.0E-4D) {
            event.setCanceled(true);
            PENDING_DEFENDER_SCALES.remove(uuid);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            defender.invulnerableTime = Math.max(defender.invulnerableTime, isPerfect ? 14 : 8);
            if (!bypassesCooldown) {
                float syncedDamage = Math.max(effectiveLastHurt, rawDamage);
                data.setLastIframeDamage(syncedDamage);
                syncVanillaLastHurt(defender, syncedDamage);
            }
            if (!outcome.followUpAutoParry() && (isPerfect || isPrecise)) {
                SlashBladeCompat.RankTarget tier = isPerfect
                        ? SlashBladeCompat.RankTarget.SSS
                        : SlashBladeCompat.RankTarget.SS;
                SlashBladeCompat.elevateConcentrationToTier(defender, tier, data.isRankFrozen());
                data.setRankFrozen(true);
            }
        } else {
            if (!bypassesCooldown) {
                data.setLastIframeDamage(Math.max(effectiveLastHurt, rawDamage));
            }
            PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(now, event.getSource(), outcome.incomingDamageMultiplier()));
            // 精准格挡（升至 SS）/ 未破防的普通格挡（保分）仍会触发 LivingHurtEvent，预先记录基准分以抵消拔刀剑原版 -300 受击扣评
            if (!outcome.brokeIntoStagger()) {
                long basePoints = SlashBladeCompat.snapshotConcentrationBase(defender, data.isRankFrozen());
                if (basePoints >= 0L) {
                    SlashBladeCompat.RankTarget tier = isPerfect
                            ? SlashBladeCompat.RankTarget.SSS
                            : (isPrecise ? SlashBladeCompat.RankTarget.SS : SlashBladeCompat.RankTarget.PRESERVE);
                    PENDING_DEFENDER_RANK_RESTORES.put(uuid,
                            new PendingRankRestore(now, event.getSource(), basePoints, tier));
                }
            } else {
                PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            }
        }

        if (outcome.newlyGainedStacks() > 0) {
            playAscendingStackChime(defender, data.stacks(params.maxPressureStacks()), params.maxPressureStacks());
        }

        int curStacks = data.stacks(params.maxPressureStacks());
        boolean fullAzure = isPerfect && (curStacks >= params.maxPressureStacks() || outcome.chainBonusCount() > 0);

        ServerLevel serverLevel = defender.serverLevel();
        SoundEvent clashSound = switch (grade) {
            case PERFECT_GUARD -> ModSounds.IAIJUTSU_GUARD_PERFECT.get();
            case PRECISE_GUARD -> ModSounds.IAIJUTSU_GUARD_PRECISE.get();
            default -> ModSounds.IAIJUTSU_GUARD_NORMAL.get();
        };

        int settingsMask = getEquippedSettingsMask(defender);
        boolean clashSoundAllowed = IaijutsuSettings.isSoundEnabledForGrade(settingsMask, isPerfect, isPrecise);

        if (outcome.followUpAutoParry()) {
            if (direct instanceof Projectile proj) {
                reflectProjectile(defender, proj, true);
            }
            if (data.shouldEmitFollowUpFx(now)) {
                if (clashSoundAllowed) {
                    serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                            clashSound, SoundSource.PLAYERS, 0.72F, 1.02F + serverLevel.random.nextFloat() * 0.08F);
                }
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                        IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                                bladeFacingYaw, rawDamage, grade, fullAzure, true, false));
            }
            syncToClient(defender, true, data, params);
            return;
        }

        if (clashSoundAllowed) {
            float remoteVolume = isPerfect ? 1.05F : (isPrecise ? 0.84F : 0.62F);
            float remotePitch = (isPerfect ? 1.00F : (isPrecise ? 0.96F : 0.90F))
                    + serverLevel.random.nextFloat() * 0.07F;
            serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                    clashSound, SoundSource.PLAYERS, remoteVolume, remotePitch);
        }

        boolean keepStance = grade == IaijutsuIroncladState.GuardGrade.NORMAL_GUARD && !outcome.brokeIntoStagger();

        if (isPerfect && direct instanceof Projectile projectile) {
            reflectProjectile(defender, projectile, true);
        }
        applyClashKnockback(defender, attacker, direct, impactDir, isPerfect, isPrecise);

        // 先发 GUARD_CLASH（先启动本地顿帧），再发 TARGET_ECHO（保证白影放大再缩小完整在顿帧解冻瞬间呈现，不被定格画面吃掉）
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, rawDamage, grade, fullAzure, false, keepStance));

        if ((isPerfect || isPrecise) && direct == attacker && attacker instanceof LivingEntity meleeAttacker
                && meleeAttacker != defender && meleeAttacker.isAlive()) {
            int stunTicks = isPerfect ? params.perfectParryStunTicks() : params.preciseParryStunTicks();
            applyParryTargetStagger(serverLevel, meleeAttacker, stunTicks, now);
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> meleeAttacker),
                    IaijutsuFxPacket.targetEcho(meleeAttacker.getId(), isPerfect, fullAzure));
        }

        // 普通格挡累计承受满 N 次后破防，进入 2.0 秒失衡
        if (outcome.brokeIntoStagger()) {
            notifyStaggerEntered(defender);
        }

        syncToClient(defender, true, data, params);
    }

    private static void syncVanillaLastHurt(LivingEntity entity, float damage) {
        if (entity == null || damage <= 0.0F || entity.invulnerableTime <= 10) {
            return;
        }
        LivingEntityLastHurtAccessor accessor = (LivingEntityLastHurtAccessor) entity;
        if (damage > accessor.goose_curios$getLastHurt()) {
            accessor.goose_curios$setLastHurt(damage);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingAttackCleanup(LivingAttackEvent event) {
        if (event.isCanceled() && !event.getEntity().level().isClientSide()
                && event.getEntity() instanceof ServerPlayer defender) {
            UUID uuid = defender.getUUID();
            PendingDamageScale existing = PENDING_DEFENDER_SCALES.get(uuid);
            if (existing != null && existing.source() == event.getSource()) {
                PENDING_DEFENDER_SCALES.remove(uuid, existing);
            }
            PendingRankRestore pendingRank = PENDING_DEFENDER_RANK_RESTORES.get(uuid);
            if (pendingRank != null && pendingRank.source() == event.getSource()) {
                PENDING_DEFENDER_RANK_RESTORES.remove(uuid, pendingRank);
                if (pendingRank.targetTier() != SlashBladeCompat.RankTarget.PRESERVE) {
                    SlashBladeCompat.restoreAndElevateConcentration(
                            defender, pendingRank.basePoints(), pendingRank.targetTier());
                    IaijutsuIroncladState.getOrCreate(uuid).setRankFrozen(true);
                }
            }
        }
    }

    /**
     * 在拔刀剑原版 {@code RankPointHandler}（NORMAL 优先级）执行完受击扣分之后，恢复精准格挡（升至 SS）与未破防普通格挡（保分）的应得评分。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingHurtRankRestore(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer defender)) {
            return;
        }
        UUID uuid = defender.getUUID();
        PendingRankRestore pending = PENDING_DEFENDER_RANK_RESTORES.get(uuid);
        if (pending == null) {
            return;
        }
        long now = defender.level().getGameTime();
        if (pending.source() == event.getSource() && Math.abs(now - pending.gameTime()) <= 1L) {
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid, pending);
            SlashBladeCompat.restoreAndElevateConcentration(defender, pending.basePoints(), pending.targetTier());
            if (pending.targetTier() != SlashBladeCompat.RankTarget.PRESERVE) {
                IaijutsuIroncladState.getOrCreate(uuid).setRankFrozen(true);
            }
        } else if (Math.abs(now - pending.gameTime()) > 1L) {
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid, pending);
        }
    }

    /**
     * 完美格挡反击的必暴击保障（覆盖地面释放的 SakuraEnd / CircleSlash / VoidSlash / Piercing / 次元斩子斩击等所有近战 SA 段）。
     * 仅在拔刀剑 {@code state.onClick() == true} 临界区内触发，绝不泄露给普通近战或其他模组伤害。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onCriticalHit(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker) || attacker.level().isClientSide()) {
            return;
        }
        UUID attackerId = attacker.getUUID();
        if (!IaijutsuIroncladState.isEquipped(attackerId)) {
            return;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(attackerId);
        if (!data.isExecutingSaAuthorized()
                || data.executingSaGrade() != IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                || !SlashBladeCompat.isAuthorizedCounterAttack(attacker, true)) {
            return;
        }
        event.setResult(Event.Result.ALLOW);
        event.setDamageModifier(Math.max(event.getDamageModifier(), 1.5F));
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }

        triggerEncoreCounterAdvancement(event);

        if (event.getEntity() instanceof ServerPlayer defender) {
            PendingDamageScale scale = PENDING_DEFENDER_SCALES.get(defender.getUUID());
            if (scale != null) {
                boolean sameSource = scale.source() == event.getSource()
                        && Math.abs(defender.level().getGameTime() - scale.gameTime()) <= 1L;
                if (sameSource) {
                    PENDING_DEFENDER_SCALES.remove(defender.getUUID(), scale);
                    event.setAmount((float) Math.max(0.0F, event.getAmount() * scale.multiplier()));
                } else if (Math.abs(defender.level().getGameTime() - scale.gameTime()) > 1L) {
                    PENDING_DEFENDER_SCALES.remove(defender.getUUID(), scale);
                }
            }
        }

        // 路径 A：反击 SA 生成的实体（次元斩、剑气 Drive/WaveEdge、幻影剑及附属 SA 实体）自带快照倍率，完整覆盖其全生命周期
        double entitySaMult = SlashBladeCompat.getCounterSaEntityMultiplier(event.getSource());
        if (entitySaMult > 1.0001D) {
            ServerPlayer entityOwner = resolveSlashBladeAttacker(event.getSource());
            if (entityOwner == null || entityOwner != event.getEntity()) {
                event.setAmount((float) (event.getAmount() * entitySaMult));
            }
            return;
        }

        // 路径 B：反击 SA 近战/斩击结算（严格校验拔刀剑 onClick 临界区或 slashblade 命名空间伤害，绝不泄露给荆棘/法术/其他武器）
        ServerPlayer attacker = resolveSlashBladeAttacker(event.getSource());
        if (attacker == null || attacker == event.getEntity()) {
            return;
        }
        UUID attackerId = attacker.getUUID();
        if (!IaijutsuIroncladState.isEquipped(attackerId)
                || !SlashBladeCompat.isSlashBladeAttack(attacker, event.getSource())) {
            return;
        }

        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(attackerId);
        IaijutsuIroncladState.CounterStrikeMod mod = IaijutsuIroncladState.resolveCounterStrike(data);
        if (Math.abs(mod.multiplier() - 1.0D) <= 1.0E-4D) {
            return;
        }
        event.setAmount((float) (event.getAmount() * mod.multiplier()));
    }

    /**
     * 成就「不动」：佩戴者真实承受任何伤害（未被取消且数值大于 0）即重置无伤连续完美格挡计数。
     * 完美格挡在 LivingAttackEvent 阶段直接取消攻击，不会走到此处。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamageAdvancementReset(LivingDamageEvent event) {
        if (event.getAmount() <= 0.0F || !(event.getEntity() instanceof ServerPlayer player)
                || player.level().isClientSide()) {
            return;
        }
        UUID uuid = player.getUUID();
        if (IaijutsuIroncladState.isEquipped(uuid)) {
            IaijutsuIroncladState.getOrCreate(uuid).resetAdvPerfectNoDamageStreak();
        }
    }

    /** 成就：格挡结算后的统一触发入口（仅服务端调用，连击自动偏折不计入）。 */
    private static void triggerGuardAdvancements(ServerPlayer defender,
                                                 IaijutsuIroncladState.PlayerData data,
                                                 IaijutsuIroncladState.Params params,
                                                 IaijutsuIroncladState.GuardOutcome outcome) {
        if (outcome.followUpAutoParry()) {
            return;
        }
        IaijutsuIroncladState.GuardGrade grade = outcome.grade();
        boolean isPerfect = grade == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD;
        boolean isPrecise = grade == IaijutsuIroncladState.GuardGrade.PRECISE_GUARD;
        if (isPerfect) {
            GooseAdvancements.trigger(defender, GooseAdvancements.IAIJUTSU_PERFECT_PARRY);
            if (data.incrementAdvPerfectNoDamageStreak() >= UNMOVING_REQUIRED_STREAK) {
                GooseAdvancements.trigger(defender, GooseAdvancements.IAIJUTSU_UNMOVING);
            }
        }
        if (isPerfect || isPrecise) {
            if (data.advChainGuardCount() >= PARRY_CHAIN_REQUIRED) {
                GooseAdvancements.trigger(defender, GooseAdvancements.IAIJUTSU_PARRY_CHAIN);
            }
            if (outcome.newlyGainedStacks() > 0) {
                triggerFullMomentumIfReached(defender, data, params);
            }
        }
        if (outcome.brokeIntoStagger()) {
            GooseAdvancements.trigger(defender, GooseAdvancements.IAIJUTSU_GUARD_BROKEN);
        }
    }

    private static void triggerFullMomentumIfReached(ServerPlayer player,
                                                     IaijutsuIroncladState.PlayerData data,
                                                     IaijutsuIroncladState.Params params) {
        int max = params.maxPressureStacks();
        if (max > 0 && data.stacks(max) >= max) {
            GooseAdvancements.trigger(player, GooseAdvancements.IAIJUTSU_FULL_MOMENTUM);
        }
    }

    /**
     * 判定本次伤害是否为反击 SA 命中，并返回其格挡等级：
     * SA 生成实体以其快照等级为准；近战斩击需处于反击 SA 授权期内。
     */
    private static IaijutsuIroncladState.GuardGrade resolveLandedCounterGrade(ServerPlayer attacker, DamageSource source) {
        if (SlashBladeCompat.isCounterSaEntity(source)) {
            return SlashBladeCompat.resolveCounterSaGrade(source);
        }
        UUID attackerId = attacker.getUUID();
        if (!IaijutsuIroncladState.isEquipped(attackerId)) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(attackerId);
        if (!data.isExecutingSaAuthorized() || !SlashBladeCompat.isSlashBladeAttack(attacker, source)) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        return data.executingSaGrade();
    }

    /** 跨饰品成就：返场独奏期间以完美格挡反击 SA 命中目标。 */
    private static void triggerEncoreCounterAdvancement(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        ServerPlayer attacker = resolveSlashBladeAttacker(event.getSource());
        if (attacker == null || attacker == event.getEntity()) {
            return;
        }
        UUID attackerId = attacker.getUUID();
        if (!PlaybookState.isServerEquipped(attackerId)) {
            return;
        }
        PlaybookState.PlayerData playbook = PlaybookState.getIfPresent(attackerId);
        if (playbook == null || !playbook.isEncoreActive(attacker.level().getGameTime())) {
            return;
        }
        if (resolveLandedCounterGrade(attacker, event.getSource()) == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
            GooseAdvancements.trigger(attacker, GooseAdvancements.CROSS_ENCORE_IAI);
        }
    }

    /** 击杀类成就：弹反投射物反杀原发射者 / 满剑势完美反击斩杀强敌。 */
    private static void triggerKillAdvancements(LivingEntity victim, DamageSource source) {
        if (victim == null || source == null) {
            return;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer reflector
                && reflector != victim) {
            net.minecraft.nbt.CompoundTag tag = proj.getPersistentData();
            if (tag.hasUUID(REFLECT_ORIGINAL_OWNER_TAG)
                    && victim.getUUID().equals(tag.getUUID(REFLECT_ORIGINAL_OWNER_TAG))) {
                GooseAdvancements.trigger(reflector, GooseAdvancements.IAIJUTSU_REFLECT_KILL);
            }
        }

        ServerPlayer killer = resolveSlashBladeAttacker(source);
        if (killer == null || killer == victim) {
            return;
        }
        Long armedUntil = ONE_THOUGHT_ARMED_UNTIL.get(killer.getUUID());
        if (armedUntil == null) {
            return;
        }
        if (killer.level().getGameTime() > armedUntil) {
            ONE_THOUGHT_ARMED_UNTIL.remove(killer.getUUID(), armedUntil);
            return;
        }
        if (GooseAdvancements.isStrongEnemy(victim)
                && resolveLandedCounterGrade(killer, source) == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
            GooseAdvancements.trigger(killer, GooseAdvancements.IAIJUTSU_ONE_THOUGHT);
        }
    }

    private static ServerPlayer resolveSlashBladeAttacker(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return player;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        if (direct instanceof TraceableEntity traceable && traceable.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        return null;
    }

    /**
     * 拦截被持刀嘲讽租约锁定的敌对生物在 AI 切换目标或因视线/追击距离/白天衰减而清空目标的行为，
     * 确保只要佩戴者仍持刀留在吸引半径内，仇恨便稳定维持在其身上；离刀或超出范围后立即恢复原版 AI。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        handleLivingChangeTarget(event, IaijutsuEventHandler::isPlayerActivelyTaunting);
    }

    static void handleLivingChangeTarget(LivingChangeTargetEvent event, Predicate<ServerPlayer> activeTaunterCheck) {
        if (!(event.getEntity() instanceof Mob mob) || mob.level().isClientSide()) {
            return;
        }
        TauntLease lease = TAUNT_LEASES.get(mob.getUUID());
        if (lease == null) {
            return;
        }
        if (!(mob.level() instanceof ServerLevel serverLevel)
                || !serverLevel.dimension().equals(lease.dimension())
                || serverLevel.getGameTime() > lease.expireGameTime()) {
            TAUNT_LEASES.remove(mob.getUUID(), lease);
            return;
        }
        MinecraftServer server = serverLevel.getServer();
        ServerPlayer taunter = (server != null && server.getPlayerList() != null)
                ? server.getPlayerList().getPlayer(lease.playerUuid())
                : null;
        if (taunter == null || taunter.level() != serverLevel
                || !activeTaunterCheck.test(taunter)
                || !isHostileAggroCandidate(mob, taunter)
                || mob.distanceToSqr(taunter) > lease.radiusSq()) {
            TAUNT_LEASES.remove(mob.getUUID(), lease);
            return;
        }

        LivingEntity proposed = event.getNewTarget();
        if (proposed == taunter) {
            return;
        }
        if (proposed instanceof ServerPlayer otherTaunter
                && otherTaunter.level() == serverLevel
                && activeTaunterCheck.test(otherTaunter)
                && isHostileAggroCandidate(mob, otherTaunter)
                && mob.distanceToSqr(otherTaunter) <= lease.radiusSq()) {
            return;
        }

        event.setNewTarget(taunter);
    }

    static void clearTauntLeasesForTest() {
        TAUNT_LEASES.clear();
        STAGGER_SLOW_APPLIED.clear();
    }

    static void clearTauntLeasesForPlayer(UUID playerUuid) {
        TAUNT_LEASES.entrySet().removeIf(entry -> entry.getValue().playerUuid().equals(playerUuid));
    }

    private static void pruneExpiredTauntLeases(MinecraftServer server) {
        if (server == null) {
            return;
        }
        TAUNT_LEASES.entrySet().removeIf(entry -> {
            TauntLease lease = entry.getValue();
            ServerLevel level = server.getLevel(lease.dimension());
            return level == null || level.getGameTime() > lease.expireGameTime();
        });
    }

    private static boolean isPlayerActivelyTaunting(ServerPlayer player) {
        return player != null
                && player.isAlive()
                && !player.isCreative()
                && !player.isSpectator()
                && player.canBeSeenAsEnemy()
                && player.level().getDifficulty() != Difficulty.PEACEFUL
                && IaijutsuIroncladState.isEquipped(player.getUUID())
                && SlashBladeCompat.isSlashBlade(player.getMainHandItem());
    }

    static boolean isHostileAggroCandidate(Mob mob, ServerPlayer player) {
        return isHostileAggroCandidate(mob, player, IaijutsuIroncladConfig::isAggroBlacklisted);
    }

    static boolean isHostileAggroCandidate(Mob mob, ServerPlayer player, Predicate<ResourceLocation> blacklistCheck) {
        if (mob == null || player == null || !mob.isAlive() || mob.isRemoved() || mob.isNoAi()) {
            return false;
        }
        if (blacklistCheck != null && mob.getType() != null) {
            ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
            if (typeId != null && blacklistCheck.test(typeId)) {
                return false;
            }
        }
        boolean isHostileType = (mob instanceof Enemy)
                || (mob.getType() != null && mob.getType().getCategory() == MobCategory.MONSTER);
        if (!isHostileType) {
            return false;
        }
        if (mob.isAlliedTo(player)) {
            return false;
        }
        if (mob instanceof TamableAnimal tamable && tamable.isTame()) {
            return false;
        }
        if (mob instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            LivingEntity owner = ownable.getOwner();
            if (!(owner instanceof Enemy)) {
                return false;
            }
        }
        if (mob instanceof NeutralMob neutral && !neutral.isAngry() && mob.getTarget() == null) {
            return false;
        }
        if (mob instanceof Warden warden && !warden.canTargetEntity(player)) {
            return false;
        }
        return mob.canAttack(player);
    }

    private static boolean shouldYieldTauntToCloserHolder(Mob mob, ServerPlayer candidate,
                                                          ServerLevel serverLevel,
                                                          ResourceKey<Level> dimension,
                                                          long gameTime) {
        TauntLease existing = TAUNT_LEASES.get(mob.getUUID());
        if (existing == null || existing.playerUuid().equals(candidate.getUUID())) {
            return false;
        }
        if (!dimension.equals(existing.dimension()) || gameTime > existing.expireGameTime() || serverLevel == null) {
            return false;
        }
        MinecraftServer server = serverLevel.getServer();
        if (server == null || server.getPlayerList() == null) {
            return false;
        }
        ServerPlayer currentHolder = server.getPlayerList().getPlayer(existing.playerUuid());
        if (currentHolder == null || currentHolder.level() != serverLevel
                || !isPlayerActivelyTaunting(currentHolder)
                || !isHostileAggroCandidate(mob, currentHolder)) {
            return false;
        }
        double currentDistSq = mob.distanceToSqr(currentHolder);
        if (currentDistSq > existing.radiusSq()) {
            return false;
        }
        double candidateDistSq = mob.distanceToSqr(candidate);
        // 1 格迟滞容差，避免两名持刀玩家在等距处让怪物来回抽搐切换目标
        return currentDistSq <= candidateDistSq + 1.0D;
    }

    static void attractNearbyHostileAggro(ServerPlayer player, double radius, int intervalTicks) {
        if (player == null || !player.isAlive() || player.isCreative() || player.isSpectator()
                || !player.canBeSeenAsEnemy()
                || player.level().getDifficulty() == Difficulty.PEACEFUL
                || radius <= 0.5D) {
            return;
        }
        AABB area = player.getBoundingBox().inflate(radius);
        double maxDistSq = radius * radius;
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class, area, mob ->
                isHostileAggroCandidate(mob, player) && mob.distanceToSqr(player) <= maxDistSq
        );
        long gameTime = player.level().getGameTime();
        long expireGameTime = gameTime + Math.max(2, intervalTicks) + TAUNT_LEASE_GRACE_TICKS;
        ResourceKey<Level> dimension = player.level().dimension();
        ServerLevel serverLevel = player.level() instanceof ServerLevel sl ? sl : null;

        for (Mob mob : mobs) {
            if (shouldYieldTauntToCloserHolder(mob, player, serverLevel, dimension, gameTime)) {
                continue;
            }
            TAUNT_LEASES.put(mob.getUUID(), new TauntLease(player.getUUID(), dimension, expireGameTime, maxDistSq));
            applyTauntToMob(mob, player, intervalTicks, gameTime);
        }
    }

    static void applyTauntToMob(Mob mob, ServerPlayer player, int intervalTicks, long gameTime) {
        long angerExpiry = Math.max(120L, intervalTicks * 4L);

        // 1. 已激怒的中立敌对生物（如末影人、僵尸猪灵）：同步持久愤怒目标与时间，避免下一刻转回旧目标或熄火
        if (mob instanceof NeutralMob neutral) {
            if (!player.getUUID().equals(neutral.getPersistentAngerTarget())) {
                neutral.setPersistentAngerTarget(player.getUUID());
            }
            if (neutral.getRemainingPersistentAngerTime() < (int) angerExpiry) {
                neutral.setRemainingPersistentAngerTime((int) angerExpiry);
            }
        }

        // 2. 监守者专用愤怒系统（仅在未锁定玩家时调用 setAttackTarget，避免反复重置音爆冷却）
        if (mob instanceof Warden warden) {
            int targetAnger = AngerLevel.ANGRY.getMinimumAnger() + 20;
            AngerManagement angerManagement = warden.getAngerManagement();
            int currentAnger = angerManagement != null ? angerManagement.getActiveAnger(player) : 0;
            if (currentAnger < targetAnger) {
                warden.increaseAngerAt(player, targetAnger - currentAnger, false);
            }
            if (warden.getTarget() != player) {
                warden.setAttackTarget(player);
            }
        }

        // 3. 标准 Goal AI 仇恨目标
        if (mob.getTarget() != player) {
            mob.setTarget(player);
        }

        // 4. 凋灵主头目标同步
        if (mob instanceof WitherBoss wither && wither.getAlternativeTarget(0) != player.getId()) {
            wither.setAlternativeTarget(0, player.getId());
        }

        // 5. Brain AI 生物（猪灵、猪灵蛮兵、疣猪兽、僵尸疣猪兽、监守者及模组 Brain 怪物）：
        // 必须检查 MemoryStatus.REGISTERED（而非 VALUE_PRESENT），才能吸引空闲状态的 Brain 怪物，
        // 并同步刷新 ANGRY_AT 与清除不可达超时记忆。
        Brain<?> brain = mob.getBrain();
        if (brain != null) {
            if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
                LivingEntity brainTarget = brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
                if (brainTarget != player) {
                    brain.setMemory(MemoryModuleType.ATTACK_TARGET, player);
                }
            }
            if (brain.checkMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryStatus.REGISTERED)) {
                brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            }
            if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
                brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, player.getUUID(), angerExpiry);
            }
        }

        // 6. 若目标处于吸引半径内、但超出该生物自身的 FOLLOW_RANGE（例如卫道士仅 12 格或配置调大吸引半径），
        // 原版寻路会因超距直接返回空路径；在非短暂击昏状态下引导其向前推进直至进入原版追击范围。
        if (!IaijutsuIroncladState.isTargetStaggered(mob.getUUID(), gameTime)
                && mob.getAttribute(Attributes.FOLLOW_RANGE) != null
                && mob.getNavigation() != null
                && mob.getNavigation().isDone()) {
            double followRange = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
            double distSq = mob.distanceToSqr(player);
            if (followRange > 2.0D && distSq > (followRange - 0.5D) * (followRange - 0.5D)) {
                double dist = Math.sqrt(distSq);
                double stepDist = Math.max(2.0D, followRange - 1.5D);
                double ratio = Math.min(1.0D, stepDist / Math.max(1.0E-4D, dist));
                double stepX = mob.getX() + (player.getX() - mob.getX()) * ratio;
                double stepY = mob.getY() + (player.getY() - mob.getY()) * ratio;
                double stepZ = mob.getZ() + (player.getZ() - mob.getZ()) * ratio;
                mob.getNavigation().moveTo(stepX, stepY, stepZ, 1.0D);
            }
        }
    }

    static boolean isHarmlessOrFriendlyProjectile(ServerPlayer defender, Projectile projectile) {
        if (projectile == null) {
            return true;
        }
        if (projectile instanceof Snowball
                || projectile instanceof ThrownEgg
                || projectile instanceof FishingHook
                || projectile instanceof ThrownEnderpearl
                || projectile instanceof ThrownExperienceBottle) {
            return true;
        }
        if (projectile instanceof AbstractArrow arrow && arrow.getBaseDamage() <= 0.0D) {
            return true;
        }
        return isFriendlyAttacker(defender, projectile.getOwner());
    }

    static boolean isFriendlyAttacker(ServerPlayer defender, @Nullable Entity attacker) {
        if (defender == null || attacker == null) {
            return false;
        }
        if (attacker == defender) {
            return true;
        }
        if (attacker instanceof Player otherPlayer && !defender.canHarmPlayer(otherPlayer)) {
            return true;
        }
        if (defender.isAlliedTo(attacker)) {
            return true;
        }
        if (attacker instanceof TamableAnimal tamable && tamable.isTame() && tamable.isOwnedBy(defender)) {
            return true;
        }
        if (attacker instanceof OwnableEntity ownable && defender.getUUID().equals(ownable.getOwnerUUID())) {
            return true;
        }
        return false;
    }

    public static boolean isBlockableDirectAttack(ServerPlayer defender, DamageSource source) {
        if (source == null) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(DamageTypeTags.NO_IMPACT)) {
            return false;
        }

        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        if (direct instanceof AreaEffectCloud) {
            return false;
        }
        if (direct != null) {
            ResourceLocation directTypeId = direct.getType() != null
                    ? BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType())
                    : null;
            if (directTypeId != null && isContinuousHazardEntityId(directTypeId.getPath().toLowerCase(Locale.ROOT))) {
                return false;
            }
            // 直击投射物（含烈焰人/恶魂火球、凋灵之首、跨模组元素箭矢与法术弹道）优先放行，不受 IS_FIRE 或 DoT 名称误伤；
            // 但排除雪球/鸡蛋/鱼钩/末影珍珠/附魔之瓶/0 伤害箭与友方投射物，避免刷完美格挡
            if (direct instanceof Projectile projectile) {
                return !isHarmlessOrFriendlyProjectile(defender, projectile);
            }
        }
        if (isFriendlyAttacker(defender, attacker)) {
            return false;
        }

        if (source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_FREEZING)) {
            return false;
        }
        if (source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.DRAGON_BREATH)
                || source.is(DamageTypes.STARVE)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.CRAMMING)
                || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.STALAGMITE)
                || source.is(DamageTypes.FALLING_STALACTITE)
                || source.is(DamageTypes.DRY_OUT)
                || source.is(DamageTypes.THORNS)
                || source.is(DamageTypes.OUTSIDE_BORDER)) {
            return false;
        }

        // 无攻击者归属的 MAGIC（原版中毒等）与 GENERIC（环境/反伤）一律过滤；
        // 带有活体攻击者归属的 Boss 技能/震波/激光（MAGIC / GENERIC / direct == null）在 32 格内允许格挡
        boolean attributedLivingAttack = attacker instanceof LivingEntity && attacker != defender;
        if ((source.is(DamageTypes.MAGIC) || source.is(DamageTypes.GENERIC)) && !attributedLivingAttack) {
            return false;
        }

        String typePath = source.typeHolder().unwrapKey()
                .map(k -> k.location().getPath().toLowerCase(Locale.ROOT))
                .orElse("");
        if (isDotDamageTypeId(typePath)) {
            return false;
        }

        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return true;
        }
        if (direct == null) {
            if (attributedLivingAttack) {
                return defender == null || defender.distanceToSqr(attacker) <= MAX_BLOCKABLE_LIVING_ATTACK_DIST_SQ;
            }
            return false;
        }
        if (direct instanceof LivingEntity livingAttacker) {
            return defender == null || defender.distanceToSqr(livingAttacker) <= MAX_BLOCKABLE_LIVING_ATTACK_DIST_SQ;
        }
        return true;
    }

    private static String resolveProjectileSourceKey(Projectile projectile) {
        Entity owner = projectile.getOwner();
        if (owner != null) {
            return "owner:" + owner.getUUID();
        }
        ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType());
        return "etype:" + (typeId != null ? typeId : projectile.getUUID());
    }

    private static float estimateProjectileImpactDamage(Projectile projectile) {
        if (projectile instanceof AbstractArrow arrow) {
            return (float) Mth.clamp(arrow.getDeltaMovement().length() * arrow.getBaseDamage(), 2.0D, 32.0D);
        }
        if (projectile instanceof AbstractHurtingProjectile) {
            return 8.0F;
        }
        return 6.0F;
    }

    private static String resolveSourceKey(DamageSource source) {
        Entity attacker = source.getEntity();
        if (attacker != null) {
            return "owner:" + attacker.getUUID();
        }
        Entity direct = source.getDirectEntity();
        if (direct != null) {
            ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            return "etype:" + (typeId != null ? typeId : direct.getUUID());
        }
        String typeId = source.typeHolder().unwrapKey()
                .map(k -> k.location().toString())
                .orElse("unknown");
        return "dtype:" + typeId;
    }

    static boolean isDotDamageTypeId(String lowerPath) {
        return IaijutsuIroncladState.isDotDamageTypeId(lowerPath);
    }

    static boolean isContinuousHazardEntityId(String lowerPath) {
        return IaijutsuIroncladState.isContinuousHazardEntityId(lowerPath);
    }

    private static boolean isInFrontGuardArc(ServerPlayer defender, DamageSource source, double facingAngleDegrees) {
        if (facingAngleDegrees >= 359.9D) {
            return true;
        }
        Vec3 eye = defender.getEyePosition();
        Vec3 look = defender.getLookAngle();
        if (look.lengthSqr() < 1.0E-6D) {
            return true;
        }
        look = look.normalize();

        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        Vec3 origin;
        if (direct != null && direct == attacker) {
            origin = nearestBodyPoint(eye, look, direct);
        } else if (direct != null) {
            origin = direct.getBoundingBox().getCenter();
        } else if (source.getSourcePosition() != null) {
            origin = source.getSourcePosition();
        } else if (attacker != null) {
            origin = nearestBodyPoint(eye, look, attacker);
        } else {
            return false;
        }
        return isOriginInFrontGuardArc(eye, look, origin, facingAngleDegrees);
    }

    private static boolean isInFrontGuardArc(ServerPlayer defender, Vec3 origin, double facingAngleDegrees) {
        if (facingAngleDegrees >= 359.9D) {
            return true;
        }
        Vec3 eye = defender.getEyePosition();
        Vec3 look = defender.getLookAngle();
        if (look.lengthSqr() < 1.0E-6D) {
            return true;
        }
        return isOriginInFrontGuardArc(eye, look.normalize(), origin, facingAngleDegrees);
    }

    private static boolean isOriginInFrontGuardArc(Vec3 eye, Vec3 look, Vec3 origin, double facingAngleDegrees) {
        Vec3 toOrigin = origin.subtract(eye);
        double lenSq = toOrigin.lengthSqr();
        if (lenSq < 0.04D) {
            return true;
        }
        double cosHalf = Math.cos(Math.toRadians(Mth.clamp(facingAngleDegrees, 1.0D, 360.0D) * 0.5D));
        if (look.dot(toOrigin.normalize()) >= cosHalf) {
            return true;
        }
        Vec3 horizLook = new Vec3(look.x, 0.0D, look.z);
        Vec3 horizTo = new Vec3(toOrigin.x, 0.0D, toOrigin.z);
        if (horizLook.lengthSqr() > 1.0E-5D && horizTo.lengthSqr() > 1.0E-5D) {
            return horizLook.normalize().dot(horizTo.normalize()) >= cosHalf;
        }
        return false;
    }

    private static Vec3 nearestBodyPoint(Vec3 eye, Vec3 lookNorm, Entity attacker) {
        AABB box = attacker.getBoundingBox();
        Vec3 center = box.getCenter();
        double projDist = Math.max(0.0D, center.subtract(eye).dot(lookNorm));
        Vec3 projected = eye.add(lookNorm.scale(projDist));
        return new Vec3(
                Mth.clamp(projected.x, box.minX, box.maxX),
                Mth.clamp(projected.y, box.minY, box.maxY),
                Mth.clamp(projected.z, box.minZ, box.maxZ)
        );
    }

    private static Vec3 computeBladeClashPosition(ServerPlayer defender, DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        Vec3 incomingOrigin = direct != null ? direct.getBoundingBox().getCenter()
                : (source.getSourcePosition() != null ? source.getSourcePosition()
                : (attacker != null ? attacker.getBoundingBox().getCenter() : null));
        return computeBladeClashPositionFromPos(defender, incomingOrigin);
    }

    private static Vec3 computeBladeClashPositionFromPos(ServerPlayer defender, Vec3 incomingOrigin) {
        Vec3 eye = defender.getEyePosition();
        Vec3 look = defender.getLookAngle();
        look = look.lengthSqr() > 1.0E-6D ? look.normalize() : new Vec3(0.0D, 0.0D, 1.0D);

        Vec3 incoming3D = look;
        if (incomingOrigin != null) {
            Vec3 delta = incomingOrigin.subtract(eye);
            if (delta.lengthSqr() > 1.0E-4D) {
                incoming3D = delta.normalize();
            }
        }
        // 以玩家 3D 视线为主轴、轻微向来袭方向偏移，落在身前胸口横刀刀锋交汇点
        Vec3 bladeDir = look.scale(0.75D).add(incoming3D.scale(0.25D));
        bladeDir = bladeDir.lengthSqr() > 1.0E-6D ? bladeDir.normalize() : look;
        return eye.add(bladeDir.scale(0.84D)).add(0.0D, -0.18D, 0.0D);
    }

    private static boolean isBossEntity(LivingEntity entity) {
        return entity instanceof WitherBoss
                || entity instanceof EnderDragon
                || entity.getType().is(BossTags.FORGE_BOSSES)
                || entity.getType().is(BossTags.COMMON_BOSSES);
    }

    private static void applyParryTargetStagger(ServerLevel level, LivingEntity attacker,
                                                int stunTicks, long currentTick) {
        if (stunTicks <= 0 || isBossEntity(attacker)) {
            return;
        }
        IaijutsuIroncladState.applyTargetStagger(attacker.getUUID(), level.dimension(), currentTick, stunTicks);
        applyTargetStaggerSlow(attacker);
        attacker.stopUsingItem();
        attacker.setSprinting(false);
        attacker.swinging = false;
        if (attacker instanceof Mob mob) {
            mob.getNavigation().stop();
            if (mob.getMoveControl() != null) {
                mob.getMoveControl().strafe(0.0F, 0.0F);
            }
            mob.zza = 0.0F;
            mob.xxa = 0.0F;
            mob.setJumping(false);
        } else if (attacker instanceof ServerPlayer enemyPlayer) {
            enemyPlayer.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, stunTicks, 3, false, false, true));
            if (IaijutsuIroncladState.isEquipped(enemyPlayer.getUUID())) {
                IaijutsuIroncladState.Params enemyParams = IaijutsuIroncladState.Params.fromConfig();
                IaijutsuIroncladState.PlayerData enemyData = IaijutsuIroncladState.getOrCreate(enemyPlayer.getUUID());
                IaijutsuIroncladState.releaseGuard(enemyData, enemyParams);
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> enemyPlayer),
                        IaijutsuFxPacket.guardStance(enemyPlayer.getId(), false));
                syncToClient(enemyPlayer, SlashBladeCompat.isSlashBlade(enemyPlayer.getMainHandItem()), enemyData, enemyParams);
            }
        }
    }

    static void applyTargetStaggerSlow(LivingEntity target) {
        if (target == null) {
            return;
        }
        setTransientMultiplier(target, TARGET_STAGGER_SPEED_UUID, TARGET_STAGGER_SPEED_NAME, -1.0D);
        UUID uuid = target.getUUID();
        if (uuid != null) {
            STAGGER_SLOW_APPLIED.add(uuid);
        }
    }

    static void removeTargetStaggerSlow(LivingEntity target) {
        if (target == null) {
            return;
        }
        UUID uuid = target.getUUID();
        if (uuid != null) {
            STAGGER_SLOW_APPLIED.remove(uuid);
        }
        AttributeInstance inst = target.getAttribute(Attributes.MOVEMENT_SPEED);
        if (inst != null && inst.getModifier(TARGET_STAGGER_SPEED_UUID) != null) {
            inst.removeModifier(TARGET_STAGGER_SPEED_UUID);
        }
    }

    private static Vec3 computeImpactDirection(ServerPlayer defender, DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        Vec3 targetPos = direct != null ? direct.position()
                : (source.getSourcePosition() != null ? source.getSourcePosition()
                : (attacker != null ? attacker.position() : null));
        return computeImpactDirectionFromPos(defender, targetPos);
    }

    private static Vec3 computeImpactDirectionFromPos(ServerPlayer defender, Vec3 targetPos) {
        if (targetPos != null) {
            Vec3 horiz = new Vec3(targetPos.x - defender.getX(), 0.0D, targetPos.z - defender.getZ());
            if (horiz.lengthSqr() > 1.0E-4D) {
                return horiz.normalize();
            }
        }
        Vec3 look = defender.getLookAngle();
        Vec3 horizLook = new Vec3(look.x, 0.0D, look.z);
        return horizLook.lengthSqr() > 1.0E-4D ? horizLook.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
    }

    private static void reflectProjectile(ServerPlayer defender, Projectile projectile, boolean perfectAimBack) {
        if (projectile instanceof ThrownTrident) {
            Vec3 bounce = defender.getLookAngle().normalize().scale(0.65D);
            projectile.setDeltaMovement(bounce);
            projectile.setPos(projectile.position().add(bounce.normalize().scale(0.35D)));
            projectile.hasImpulse = true;
            projectile.hurtMarked = true;
            syncReflectedProjectileMotion(projectile);
            return;
        }
        Entity originalOwner = projectile.getOwner();
        Vec3 dir;
        if (perfectAimBack && originalOwner instanceof LivingEntity livingOwner && livingOwner.isAlive() && livingOwner != defender) {
            Vec3 toShooter = livingOwner.getEyePosition().subtract(projectile.position());
            dir = toShooter.lengthSqr() > 1.0E-4D ? toShooter.normalize() : defender.getLookAngle().normalize();
        } else {
            dir = defender.getLookAngle().normalize();
        }
        double speed = Math.max(1.65D, projectile.getDeltaMovement().length() * 1.25D);
        // 成就「以彼之道」：记录弹反前的原发射者，供死亡结算比对
        if (originalOwner instanceof LivingEntity && originalOwner != defender) {
            projectile.getPersistentData().putUUID(REFLECT_ORIGINAL_OWNER_TAG, originalOwner.getUUID());
        }
        projectile.setOwner(defender);
        if (projectile instanceof AbstractArrow arrow) {
            arrow.setCritArrow(true);
            arrow.shoot(dir.x, dir.y, dir.z, (float) speed, perfectAimBack ? 0.0F : 4.0F);
        } else if (projectile instanceof AbstractHurtingProjectile hurting) {
            // 烈焰人火球、恶魂火球、凋灵之首等每 tick 叠加 xPower/yPower/zPower，必须同步翻转加速度向量
            double powerMag = Math.max(0.10D, Math.sqrt(
                    hurting.xPower * hurting.xPower
                            + hurting.yPower * hurting.yPower
                            + hurting.zPower * hurting.zPower));
            hurting.xPower = dir.x * powerMag;
            hurting.yPower = dir.y * powerMag;
            hurting.zPower = dir.z * powerMag;
            hurting.shoot(dir.x, dir.y, dir.z, (float) speed, perfectAimBack ? 0.0F : 4.0F);
        } else {
            projectile.shoot(dir.x, dir.y, dir.z, (float) speed, perfectAimBack ? 0.0F : 4.0F);
        }
        // 将弹反后的投射物沿反飞方向推出玩家碰撞箱外缘，避免同 tick/次 tick 二次自撞并让弹道从刀锋干脆反弹
        Vec3 bladeRelease = defender.getEyePosition().add(dir.scale(0.82D));
        Vec3 pushedPos = projectile.position().add(dir.scale(0.45D));
        Vec3 finalPos = pushedPos.distanceToSqr(defender.getEyePosition()) < 0.65D ? bladeRelease : pushedPos;
        projectile.setPos(finalPos.x, finalPos.y, finalPos.z);
        projectile.hasImpulse = true;
        projectile.hurtMarked = true;
        syncReflectedProjectileMotion(projectile);
    }

    private static void syncReflectedProjectileMotion(Projectile projectile) {
        if (projectile.level() instanceof ServerLevel serverLevel) {
            serverLevel.getChunkSource().broadcast(projectile, new ClientboundTeleportEntityPacket(projectile));
            serverLevel.getChunkSource().broadcast(projectile, new ClientboundSetEntityMotionPacket(projectile));
        }
    }

    private static void applyClashKnockback(ServerPlayer defender, Entity attacker, Entity direct,
                                             Vec3 impactDir, boolean isPerfect, boolean isPrecise) {
        if (direct == attacker && attacker instanceof LivingEntity meleeAttacker
                && defender.distanceToSqr(meleeAttacker) <= MAX_MELEE_PARRY_KNOCKBACK_DIST_SQ) {
            // 轻微且干脆的近战弹反击退：完美略强、精准更轻，确保目标稳稳留在反击 SA 射程内
            double strength = isPerfect ? 0.36D : (isPrecise ? 0.24D : 0.16D);
            meleeAttacker.knockback(strength, -impactDir.x, -impactDir.z);
            meleeAttacker.hurtMarked = true;
        }
        double selfPush = isPerfect ? 0.10D : (isPrecise ? 0.16D : 0.24D);
        double lift = Math.min(0.06D, selfPush * 0.25D);
        defender.push(-impactDir.x * selfPush, lift, -impactDir.z * selfPush);
        defender.hurtMarked = true;
    }

    private static void notifyStaggerEntered(ServerPlayer player) {
        if (IaijutsuSettings.isNormalSoundEnabled(getEquippedSettingsMask(player))) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.80F, 0.80F);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                IaijutsuFxPacket.guardBroken(player.getId(), player.getX(), player.getY(0.6D), player.getZ()));
    }

    private static void playAscendingStackChime(ServerPlayer player, int currentStacks, int maxStacks) {
        if (!IaijutsuSettings.isStackChimeSoundEnabled(getEquippedSettingsMask(player))) {
            return;
        }
        int clampedMax = Math.max(1, maxStacks);
        int clampedCur = Mth.clamp(currentStacks, 1, clampedMax);
        float stepRatio = clampedMax <= 1 ? 1.0F : (float) (clampedCur - 1) / (clampedMax - 1);
        float pitch = Mth.lerp(stepRatio, 1.15F, 1.92F);
        float volume = Mth.lerp(stepRatio, 0.38F, 0.76F);

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, volume, pitch);
        if (clampedCur >= clampedMax) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.68F, 1.95F);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.80F, 1.80F);
        }
    }

    private static void refreshEquipment(ServerPlayer player) {
        UUID uuid = player.getUUID();
        boolean wasGuarding = IaijutsuIroncladState.isGuarding(uuid);
        int count = CuriosApi.getCuriosInventory(player)
                .map(inv -> inv.findCurios(ModItems.IAIJUTSU_IRONCLAD.get()).size())
                .orElse(0);
        IaijutsuIroncladState.setEquippedCount(uuid, count);
        if (count <= 0) {
            removeWearerMovementModifiers(player);
            PENDING_DEFENDER_SCALES.remove(uuid);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
            ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
            clearTauntLeasesForPlayer(uuid);
            SlashBladeCompat.clearPlayer(uuid);
            if (wasGuarding) {
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        IaijutsuFxPacket.guardStance(player.getId(), false));
            }
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), IaijutsuSyncPacket.inactive());
        } else {
            IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
            IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
            boolean holding = SlashBladeCompat.isSlashBlade(player.getMainHandItem());
            syncToClient(player, holding, data, params);
        }
    }

    public static void updateMovementModifiers(LivingEntity player, boolean holdingBlade,
                                               IaijutsuIroncladState.PlayerData data,
                                               IaijutsuIroncladState.Params params) {
        double sheathedBonus = 0.0D;
        if (holdingBlade
                && data.phase() == IaijutsuIroncladState.Phase.IDLE
                && SlashBladeCompat.isBladeSheathed(player, player.getMainHandItem())) {
            sheathedBonus = IaijutsuIroncladState.computeSheathedSpeedBonus(data, params);
        }
        boolean applyGuardSlow = holdingBlade
                && data.phase() == IaijutsuIroncladState.Phase.GUARDING
                && params.guardMoveSpeedMultiplier() < 0.999D;

        setTransientMultiplier(player, SHEATHED_SPEED_UUID, SHEATHED_SPEED_NAME, sheathedBonus);
        setTransientMultiplier(player, GUARD_SLOW_UUID, GUARD_SLOW_NAME,
                applyGuardSlow ? (params.guardMoveSpeedMultiplier() - 1.0D) : 0.0D);
    }

    public static void setClientPredictedGuardSlow(LivingEntity player, boolean guarding, double guardSpeedMult) {
        setTransientMultiplier(player, GUARD_SLOW_UUID, GUARD_SLOW_NAME,
                guarding && guardSpeedMult < 0.999D ? (guardSpeedMult - 1.0D) : 0.0D);
    }

    private static void setTransientMultiplier(LivingEntity player, UUID uuid, String name, double amount) {
        AttributeInstance inst = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (inst == null) {
            return;
        }
        AttributeModifier existing = inst.getModifier(uuid);
        if (Math.abs(amount) < 1.0E-4D) {
            if (existing != null) {
                inst.removeModifier(uuid);
            }
            return;
        }
        if (existing != null && Math.abs(existing.getAmount() - amount) < 1.0E-4D) {
            return;
        }
        if (existing != null) {
            inst.removeModifier(uuid);
        }
        inst.addTransientModifier(new AttributeModifier(uuid, name, amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    public static void removeWearerMovementModifiers(LivingEntity player) {
        AttributeInstance inst = player != null ? player.getAttribute(Attributes.MOVEMENT_SPEED) : null;
        if (inst == null) {
            return;
        }
        if (inst.getModifier(SHEATHED_SPEED_UUID) != null) {
            inst.removeModifier(SHEATHED_SPEED_UUID);
        }
        if (inst.getModifier(GUARD_SLOW_UUID) != null) {
            inst.removeModifier(GUARD_SLOW_UUID);
        }
    }

    public static void removeAllMovementModifiers(LivingEntity player) {
        removeWearerMovementModifiers(player);
        removeTargetStaggerSlow(player);
    }

    public static void syncEquippedSettings(ServerPlayer player) {
        UUID uuid = player.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return;
        }
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        boolean holding = SlashBladeCompat.isSlashBlade(player.getMainHandItem());
        syncToClient(player, holding, data, params);
    }

    private static int getEquippedSettingsMask(ServerPlayer player) {
        return CuriosApi.getCuriosInventory(player)
                .resolve()
                .flatMap(inv -> inv.findCurios(ModItems.IAIJUTSU_IRONCLAD.get()).stream().findFirst())
                .map(res -> IaijutsuSettings.maskOf(res.stack()))
                .orElse(IaijutsuSettings.DEFAULT_MASK);
    }

    private static void syncToClient(ServerPlayer player, boolean holdingBlade,
                                     IaijutsuIroncladState.PlayerData data,
                                     IaijutsuIroncladState.Params params) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                IaijutsuSyncPacket.fromState(true, holdingBlade, data, params, getEquippedSettingsMask(player)));
    }
}
