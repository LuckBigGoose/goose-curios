package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.mixin.LivingEntityLastHurtAccessor;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.IaijutsuGuardInputPacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.ShortStatusMessagePacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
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
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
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
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 寸鞘·明镜见切服务端核心事件处理器。
 */
public class IaijutsuEventHandler {

    public static final UUID SHEATHED_SPEED_UUID = UUID.fromString("91c7d412-6e8b-4a3f-9d15-2b8e04c71a93");
    public static final UUID GUARD_SLOW_UUID = UUID.fromString("c4e28b51-3f9a-47d2-8b61-5a19e0f27c84");
    private static final String SHEATHED_SPEED_NAME = "goose_curios:iaijutsu_sheathed_speed";
    private static final String GUARD_SLOW_NAME = "goose_curios:iaijutsu_guard_slow";
    private static final int SYNC_INTERVAL_TICKS = 3;
    private static final int RANK_SYNC_BATCH_TICKS = 4;
    private static final int TARGET_STAGGER_KNOCKBACK_GRACE_TICKS = 4;
    private static final int STAGGER_PRUNE_INTERVAL_TICKS = 200;

    /** 延迟初始化注册表标签，避免纯单元测试或早期静态方法调用触发未引导的 {@link Registries} 初始化。 */
    private static final class BossTags {
        static final TagKey<EntityType<?>> FORGE_BOSSES =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "bosses"));
        static final TagKey<EntityType<?>> COMMON_BOSSES =
                TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("c", "bosses"));
    }

    private static final Map<UUID, PendingDamageScale> PENDING_DEFENDER_SCALES = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> BUFFERED_RANK_POINTS = new ConcurrentHashMap<>();
    private static int serverTickPruneCounter;

    private record PendingDamageScale(long gameTime, DamageSource source, double multiplier) {
    }

    public static boolean isInAfterimage() {
        return false;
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
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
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
        BUFFERED_RANK_POINTS.remove(uuid);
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
        BUFFERED_RANK_POINTS.clear();
        serverTickPruneCounter = 0;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++serverTickPruneCounter >= STAGGER_PRUNE_INTERVAL_TICKS) {
            serverTickPruneCounter = 0;
            if (event.getServer() != null && event.getServer().overworld() != null) {
                IaijutsuIroncladState.pruneExpiredStaggeredTargets(event.getServer().overworld().getGameTime());
            }
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        IaijutsuIroncladState.clearTargetStagger(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            PENDING_DEFENDER_SCALES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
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
    public void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide()) {
            return;
        }
        long now = entity.level().getGameTime();
        if (!IaijutsuIroncladState.isTargetStaggered(entity.getUUID(), now)) {
            return;
        }
        if (!entity.isAlive()) {
            IaijutsuIroncladState.clearTargetStagger(entity.getUUID());
            return;
        }

        if (entity.isUsingItem()) {
            entity.stopUsingItem();
        }
        long elapsed = IaijutsuIroncladState.getTargetStaggerElapsed(entity.getUUID(), now);
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.zza = 0.0F;
            mob.xxa = 0.0F;
            mob.setJumping(false);
            // 保留前 4 tick 击退后滑惯性，随后锁稳水平位移形成明显失衡硬直（保留重力防止悬空）
            if (elapsed >= TARGET_STAGGER_KNOCKBACK_GRACE_TICKS) {
                Vec3 vel = mob.getDeltaMovement();
                mob.setDeltaMovement(vel.x * 0.20D, vel.y, vel.z * 0.20D);
            }
        }
        if (elapsed % 4L == 0L && entity.level() instanceof ServerLevel serverLevel) {
            double angle = elapsed * 0.65D;
            double rad = Math.max(0.32D, entity.getBbWidth() * 0.55D);
            double px = entity.getX() + Math.cos(angle) * rad;
            double py = entity.getY() + entity.getBbHeight() + 0.16D;
            double pz = entity.getZ() + Math.sin(angle) * rad;
            serverLevel.sendParticles(ParticleTypes.CRIT, px, py, pz, 2, 0.10D, 0.06D, 0.10D, 0.02D);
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
        Player player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        if (IaijutsuIroncladState.isEquipped(player.getUUID())
                && SlashBladeCompat.isSlashBlade(player.getMainHandItem())) {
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
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                            IaijutsuFxPacket.syncMotion(player.getId(), saCombo));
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
            removeAllMovementModifiers(player);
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

        // 1. 纳刀期间锁定评分不衰减并随时间自动攀升至 SSS
        if (holdingBlade && data.phase() == IaijutsuIroncladState.Phase.IDLE && bladeSheathed) {
            SlashBladeCompat.freezeConcentrationDecay(player);
            if (outcome.rankPointsToGrant() > 0) {
                int totalBuffered = BUFFERED_RANK_POINTS.merge(uuid, outcome.rankPointsToGrant(), Integer::sum);
                if (player.tickCount % RANK_SYNC_BATCH_TICKS == 0 && totalBuffered > 0) {
                    BUFFERED_RANK_POINTS.put(uuid, 0);
                    SlashBladeCompat.grantConcentrationPoints(player, totalBuffered);
                }
            }
        } else {
            BUFFERED_RANK_POINTS.remove(uuid);
        }

        // 2. 剑压叠层音阶提示
        if (outcome.newlyGainedStacks() > 0) {
            playAscendingStackChime(player, data.stacks(params.maxPressureStacks()), params.maxPressureStacks());
        }

        // 3. 持刀期间持续吸引周围敌对生物仇恨
        if (holdingBlade && player.isAlive() && !player.isCreative() && !player.isSpectator()
                && params.aggroRadius() > 0.5D
                && player.tickCount % Math.max(2, params.aggroIntervalTicks()) == 0) {
            attractNearbyHostileAggro(player, params.aggroRadius());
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
        if (!defender.isAlive() || projectile.getOwner() == defender) {
            return;
        }
        UUID uuid = defender.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return;
        }
        if (!SlashBladeCompat.isSlashBlade(defender.getMainHandItem())) {
            return;
        }
        ResourceLocation projTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType());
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
        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
        if (!IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, true, sourceKey, now, continuousStream, params)) {
            return;
        }

        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, true, true, sourceKey, now, continuousStream, params);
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
        data.setLastIframeDamage(Math.max(data.lastIframeDamage(), estimatedDamage));

        Vec3 impactOrigin = projectile.getBoundingBox().getCenter();
        Vec3 impactDir = computeImpactDirectionFromPos(defender, impactOrigin);
        Vec3 sparkPos = computeBladeClashPositionFromPos(defender, impactOrigin);
        float bladeFacingYaw = defender.getYRot();

        reflectProjectile(defender, projectile, true);

        if (outcome.rankPointsToGrant() > 0) {
            SlashBladeCompat.grantConcentrationPoints(defender, outcome.rankPointsToGrant());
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
                    ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 0.92F,
                    0.96F + serverLevel.random.nextFloat() * 0.08F);
        }
        applyClashKnockback(defender, owner, projectile, impactDir, true, false);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, estimatedDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                        fullAzure, false, false));
        syncToClient(defender, true, data, params);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        // 完美格挡震晕硬直中的近战目标无法发起近战攻击
        Entity srcDirect = event.getSource().getDirectEntity();
        Entity srcAttacker = event.getSource().getEntity();
        if (srcDirect instanceof LivingEntity livingSrc && srcDirect == srcAttacker
                && IaijutsuIroncladState.isTargetStaggered(livingSrc.getUUID(), livingSrc.level().getGameTime())) {
            event.setCanceled(true);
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

        // 严格过滤持续伤害与环境伤害：不触发格挡，也不触发未格挡 +30% 惩罚（仅在失衡期内承受失衡易伤）
        if (!isBlockableDirectAttack(defender, event.getSource())) {
            if (!bypassesCooldown && defender.invulnerableTime > 10.0F && rawDamage <= effectiveLastHurt + 1.0E-4F) {
                return;
            }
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
            if (frontArc && data.followUpSafetyTicksRemaining() > 0) {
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
            // 原版无敌帧内未超过上次有效伤害的幽灵受击：直接忽略，不计入高频流也不允许借此刷完美格挡或写入脏倍率
            if (rawDamage <= effectiveLastHurt + 1.0E-4F) {
                return;
            }
        }

        // 登记同源受击频率（仅记录穿透无敌帧或真实有效受击，避免史莱姆等被动贴身无敌帧碰撞误判高频流）
        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);

        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, holdingBlade, frontArc, sourceKey, now, continuousStream, params);

        // 未格挡 / 背后受击 / 失衡期受击
        if (outcome.grade() == IaijutsuIroncladState.GuardGrade.NONE) {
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
            defender.invulnerableTime = Math.max(defender.invulnerableTime, isPerfect ? 14 : 8);
            if (!bypassesCooldown) {
                data.setLastIframeDamage(Math.max(effectiveLastHurt, rawDamage));
            }
        } else {
            if (!bypassesCooldown) {
                data.setLastIframeDamage(Math.max(effectiveLastHurt, rawDamage));
            }
            PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(now, event.getSource(), outcome.incomingDamageMultiplier()));
        }

        // 完美或精准格挡：额外提高评分 + 叠满剑压音阶提示
        if (outcome.rankPointsToGrant() > 0) {
            SlashBladeCompat.grantConcentrationPoints(defender, outcome.rankPointsToGrant());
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
            serverLevel.playSound(defender, sparkPos.x, sparkPos.y, sparkPos.z,
                    clashSound, SoundSource.PLAYERS, 0.92F, 0.96F + serverLevel.random.nextFloat() * 0.08F);
        }

        boolean keepStance = grade == IaijutsuIroncladState.GuardGrade.NORMAL_GUARD && !outcome.brokeIntoStagger();

        if (isPerfect && direct instanceof Projectile projectile) {
            reflectProjectile(defender, projectile, true);
        }
        applyClashKnockback(defender, attacker, direct, impactDir, isPerfect, isPrecise);
        if (isPerfect && direct == attacker && attacker instanceof LivingEntity meleeAttacker
                && meleeAttacker != defender && meleeAttacker.isAlive()) {
            applyPerfectParryTargetStagger(serverLevel, meleeAttacker, params.perfectParryStunTicks(), now);
        }

        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> defender),
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, rawDamage, grade, fullAzure, false, keepStance));

        // 普通格挡累计承受满 N 次后破防，进入 2.0 秒失衡
        if (outcome.brokeIntoStagger()) {
            notifyStaggerEntered(defender);
        }

        syncToClient(defender, true, data, params);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void onLivingAttackCleanup(LivingAttackEvent event) {
        if (event.isCanceled() && !event.getEntity().level().isClientSide()
                && event.getEntity() instanceof ServerPlayer defender) {
            PendingDamageScale existing = PENDING_DEFENDER_SCALES.get(defender.getUUID());
            if (existing != null && existing.source() == event.getSource()) {
                PENDING_DEFENDER_SCALES.remove(defender.getUUID(), existing);
            }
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
                || !SlashBladeCompat.isBladeOnClick(attacker)) {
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

    private static ServerPlayer resolveSlashBladeAttacker(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return player;
        }
        if (source.getDirectEntity() instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        return null;
    }

    private static void attractNearbyHostileAggro(ServerPlayer player, double radius) {
        AABB area = player.getBoundingBox().inflate(radius, Math.min(radius, 8.0D), radius);
        double maxDistSq = radius * radius;
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class, area, mob ->
                mob.isAlive()
                        && !mob.isNoAi()
                        && mob instanceof Enemy
                        && !mob.isAlliedTo(player)
                        && !(mob instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null)
                        && (!(mob instanceof NeutralMob neutral) || neutral.isAngry() || mob.getTarget() != null)
                        && mob.distanceToSqr(player) <= maxDistSq
        );
        for (Mob mob : mobs) {
            if (mob.getTarget() != player && player.canBeSeenAsEnemy()) {
                mob.setTarget(player);
                if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
                    mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, player);
                }
            }
        }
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
        if (direct instanceof AreaEffectCloud) {
            return false;
        }
        if (direct != null) {
            ResourceLocation directTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
            if (directTypeId != null && isContinuousHazardEntityId(directTypeId.getPath().toLowerCase(Locale.ROOT))) {
                return false;
            }
            // 直击投射物（含烈焰人/恶魂火球、凋灵之首、跨模组元素箭矢与法术弹道）优先放行，不受 IS_FIRE 或 DoT 名称误伤
            if (direct instanceof Projectile) {
                return true;
            }
        }

        if (source.is(DamageTypeTags.IS_FIRE)
                || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_DROWNING)
                || source.is(DamageTypeTags.IS_FREEZING)) {
            return false;
        }
        if (source.is(DamageTypes.WITHER)
                || source.is(DamageTypes.MAGIC)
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
                || source.is(DamageTypes.GENERIC)
                || source.is(DamageTypes.OUTSIDE_BORDER)) {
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
            return false;
        }
        if (direct instanceof LivingEntity livingAttacker) {
            if (source.is(DamageTypes.INDIRECT_MAGIC) && defender.distanceToSqr(livingAttacker) > 64.0D) {
                return false;
            }
            return defender.distanceToSqr(livingAttacker) <= 144.0D;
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

    private static void applyPerfectParryTargetStagger(ServerLevel level, LivingEntity attacker,
                                                       int stunTicks, long currentTick) {
        if (stunTicks <= 0 || isBossEntity(attacker)) {
            return;
        }
        IaijutsuIroncladState.applyTargetStagger(attacker.getUUID(), currentTick, stunTicks);
        attacker.stopUsingItem();
        attacker.swinging = false;
        if (attacker instanceof Mob mob) {
            mob.getNavigation().stop();
            mob.zza = 0.0F;
            mob.xxa = 0.0F;
            mob.setJumping(false);
        } else if (attacker instanceof ServerPlayer enemyPlayer) {
            enemyPlayer.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, stunTicks, 4, false, false, true));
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
        level.sendParticles(ParticleTypes.CRIT,
                attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.72D, attacker.getZ(),
                10, 0.32D, 0.22D, 0.32D, 0.14D);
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
        // 将弹反后的投射物沿反飞方向推出玩家碰撞箱，避免同 tick 或次 tick 二次自撞
        projectile.setPos(projectile.position().add(dir.scale(0.35D)));
        projectile.hasImpulse = true;
        projectile.hurtMarked = true;
    }

    private static void applyClashKnockback(ServerPlayer defender, Entity attacker, Entity direct,
                                             Vec3 impactDir, boolean isPerfect, boolean isPrecise) {
        if (direct == attacker && attacker instanceof LivingEntity meleeAttacker) {
            double strength = isPerfect ? 0.68D : (isPrecise ? 0.45D : 0.25D);
            meleeAttacker.knockback(strength, -impactDir.x, -impactDir.z);
            meleeAttacker.hurtMarked = true;
        }
        double selfPush = isPerfect ? 0.08D : (isPrecise ? 0.14D : 0.22D);
        defender.push(-impactDir.x * selfPush, 0.02D, -impactDir.z * selfPush);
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
            removeAllMovementModifiers(player);
            PENDING_DEFENDER_SCALES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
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

    public static void removeAllMovementModifiers(LivingEntity player) {
        AttributeInstance inst = player.getAttribute(Attributes.MOVEMENT_SPEED);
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
