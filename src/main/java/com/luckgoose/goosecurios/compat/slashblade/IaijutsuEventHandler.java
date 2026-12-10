package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.command.GooseIaijutsuCommands;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
import net.minecraftforge.event.RegisterCommandsEvent;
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

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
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
    /** 被弹反硬直的活跃实体弱引用索引：由 ServerTickEvent 直接驱动（O(K_stagger) 替代全服 O(E_world) LivingTickEvent）。 */
    private static final Map<UUID, WeakReference<LivingEntity>> ACTIVE_STAGGERED_ENTITIES = new ConcurrentHashMap<>();
    /** 经由 {@link IaijutsuLivingApi} 托管激活的非玩家活体佩戴者弱引用索引（O(K_ext)）。 */
    private static final Map<UUID, WeakReference<LivingEntity>> EXTERNAL_WEARERS = new ConcurrentHashMap<>();
    /** 存在寸鞘移速修饰符的玩家/活体集合：非佩戴者每 tick 零属性表访问。 */
    private static final Set<UUID> WEARER_MODIFIER_ACTIVE = ConcurrentHashMap.newKeySet();
    /** 由外部驱动器自行步进反击 SA 提速的托管活体集合（避免绕过外部代理直接执行附属 SA tickAction）。 */
    private static final Set<UUID> EXTERNAL_SA_STEPPER_WEARERS = ConcurrentHashMap.newKeySet();
    /** 经由 {@link IaijutsuLivingApi#syncExternalWearer(LivingEntity, boolean, boolean, boolean)} 免 Curios 栏位托管激活的活体集合。 */
    private static final Set<UUID> EXTERNAL_VIRTUAL_WEARERS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Integer> PENDING_EXTERNAL_SA_STEPS = new ConcurrentHashMap<>();
    /** 外部同伴 AI 代理假人 UUID -> 真实佩戴者弱引用，用于将代理打出的 DoSlash / 近战 SA / 实体准确归属到真实佩戴者。 */
    private static final Map<UUID, WeakReference<LivingEntity>> PROXY_TO_WEARER = new ConcurrentHashMap<>();
    /** 成就「一念」：满剑势完美反击释放后的有效截止 gameTime（覆盖 SA 实体延迟结算）。 */
    private static final Map<UUID, Long> ONE_THOUGHT_ARMED_UNTIL = new ConcurrentHashMap<>();
    /** 最近一次向玩家客户端发送的寸鞘状态包快照（变更抑制：稳态空闲零发包）。 */
    private static final Map<UUID, IaijutsuSyncPacket> LAST_SENT_SYNC = new ConcurrentHashMap<>();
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

    /**
     * 追踪佩戴者正处于“可格挡外层 LivingAttackEvent（精准/普通格挡待 LOW 结算）”的调用栈帧，
     * 用于拦截 Champions「熔融（MoltenAffix）」在 NORMAL 阶段重入打出的无归属 {@code in_fire} 同额火伤
     * （否则该重入火伤会直接绕过格挡并占满 {@code invulnerableTime/lastHurt}，导致 LOW 阶段的精准/普通格挡被吞掉）。
     */
    private record ActiveGuardAttackFrame(UUID defenderUuid, DamageSource outerSource, float rawAmount, long gameTime) {
    }

    private static final ThreadLocal<ArrayDeque<ActiveGuardAttackFrame>> ACTIVE_GUARD_ATTACK_FRAMES =
            ThreadLocal.withInitial(() -> new ArrayDeque<>(2));

    static void pushActiveGuardAttackFrame(UUID defenderUuid, DamageSource outerSource, float rawAmount, long gameTime) {
        if (defenderUuid == null || outerSource == null) {
            return;
        }
        ArrayDeque<ActiveGuardAttackFrame> stack = ACTIVE_GUARD_ATTACK_FRAMES.get();
        if (stack.size() >= 8) {
            stack.clear();
        }
        stack.push(new ActiveGuardAttackFrame(defenderUuid, outerSource, rawAmount, gameTime));
    }

    static boolean shouldCancelReentrantMoltenFire(LivingEntity defender, DamageSource source, float amount, long now) {
        if (defender == null || source == null) {
            return false;
        }
        ArrayDeque<ActiveGuardAttackFrame> stack = ACTIVE_GUARD_ATTACK_FRAMES.get();
        if (stack.isEmpty()) {
            return false;
        }
        ActiveGuardAttackFrame top = stack.peek();
        if (top == null || top.outerSource() == source) {
            return false;
        }
        if (!top.defenderUuid().equals(defender.getUUID()) || Math.abs(now - top.gameTime()) > 1L) {
            return false;
        }
        return source.is(DamageTypes.IN_FIRE)
                && source.getEntity() == null
                && source.getDirectEntity() == null
                && Math.abs(amount - top.rawAmount()) <= 1.0E-3F;
    }

    static void popActiveGuardAttackFrame(@Nullable LivingEntity defender, @Nullable DamageSource source) {
        if (defender == null || source == null) {
            return;
        }
        ArrayDeque<ActiveGuardAttackFrame> stack = ACTIVE_GUARD_ATTACK_FRAMES.get();
        if (stack.isEmpty()) {
            return;
        }
        UUID uuid = defender.getUUID();
        ActiveGuardAttackFrame top = stack.peek();
        if (top != null && top.outerSource() == source && top.defenderUuid().equals(uuid)) {
            stack.pop();
            return;
        }
        stack.removeIf(frame -> frame.outerSource() == source && frame.defenderUuid().equals(uuid));
    }

    static void clearActiveGuardAttackFrames() {
        ACTIVE_GUARD_ATTACK_FRAMES.get().clear();
    }

    public static boolean shouldMuteHurtSound(LivingEntity entity) {
        if (!IaijutsuIroncladState.hasAnyEquipped() || entity == null || entity.level().isClientSide()) {
            return false;
        }
        UUID uuid = entity.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return false;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(uuid);
        return data != null && data.hurtSoundMuteTicks() > 0;
    }

    private static boolean isSupportedWearer(@Nullable Entity entity) {
        if (!(entity instanceof LivingEntity living) || living.level().isClientSide()) {
            return false;
        }
        return living instanceof ServerPlayer
                || (!EXTERNAL_WEARERS.isEmpty() && EXTERNAL_WEARERS.containsKey(living.getUUID()));
    }

    private static void sendToTrackingAndOptionalSelf(LivingEntity entity, Object packet) {
        if (entity instanceof ServerPlayer sp) {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> sp), packet);
        } else {
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity), packet);
        }
    }

    @Nullable
    private static ServerPlayer exceptPlayer(LivingEntity entity) {
        return entity instanceof ServerPlayer sp ? sp : null;
    }

    private static void syncToClientIfPlayer(LivingEntity entity, boolean holdingBlade,
                                             IaijutsuIroncladState.PlayerData data,
                                             IaijutsuIroncladState.Params params) {
        if (entity instanceof ServerPlayer sp) {
            syncToClient(sp, holdingBlade, data, params);
        }
    }

    static boolean syncExternalWearer(LivingEntity wearer, boolean enabled, boolean externalSaStepper) {
        return syncExternalWearer(wearer, enabled, externalSaStepper, true);
    }

    static boolean syncExternalWearer(LivingEntity wearer, boolean enabled, boolean externalSaStepper, boolean requireCurio) {
        if (wearer == null || wearer.level().isClientSide() || wearer instanceof ServerPlayer) {
            return false;
        }
        UUID uuid = wearer.getUUID();
        if (!enabled || !wearer.isAlive()) {
            clearExternalWearer(wearer);
            return false;
        }
        int effectiveCount;
        if (requireCurio) {
            int count = countEquippedIaijutsu(wearer);
            if (count <= 0) {
                clearExternalWearer(wearer);
                return false;
            }
            effectiveCount = count;
            EXTERNAL_VIRTUAL_WEARERS.remove(uuid);
        } else {
            effectiveCount = 1;
            EXTERNAL_VIRTUAL_WEARERS.add(uuid);
        }
        EXTERNAL_WEARERS.put(uuid, new WeakReference<>(wearer));
        if (externalSaStepper) {
            EXTERNAL_SA_STEPPER_WEARERS.add(uuid);
        } else {
            EXTERNAL_SA_STEPPER_WEARERS.remove(uuid);
            PENDING_EXTERNAL_SA_STEPS.remove(uuid);
        }
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            IaijutsuIroncladState.setEquippedCount(uuid, effectiveCount);
        }
        IaijutsuIroncladState.getOrCreate(uuid).setEquippedSettingsMask(readEquippedSettingsMask(wearer));
        return true;
    }

    static void registerProxyEntity(@Nullable LivingEntity proxy, @Nullable LivingEntity realWearer) {
        if (proxy == null || realWearer == null || proxy == realWearer) {
            return;
        }
        UUID proxyId = proxy.getUUID();
        if (proxyId != null) {
            PROXY_TO_WEARER.put(proxyId, new WeakReference<>(realWearer));
        }
    }

    @Nullable
    static LivingEntity resolveCanonicalWearer(@Nullable LivingEntity entity) {
        if (entity == null || PROXY_TO_WEARER.isEmpty()) {
            return entity;
        }
        UUID id = entity.getUUID();
        if (id == null) {
            return entity;
        }
        WeakReference<LivingEntity> ref = PROXY_TO_WEARER.get(id);
        if (ref == null) {
            return entity;
        }
        LivingEntity resolved = ref.get();
        if (resolved == null || !resolved.isAlive()) {
            PROXY_TO_WEARER.remove(id, ref);
            return entity;
        }
        return resolved;
    }

    static void clearExternalWearer(@Nullable LivingEntity wearer) {
        if (wearer == null || wearer instanceof ServerPlayer) {
            return;
        }
        UUID uuid = wearer.getUUID();
        boolean wasActive = EXTERNAL_WEARERS.remove(uuid) != null || IaijutsuIroncladState.isEquipped(uuid);
        EXTERNAL_VIRTUAL_WEARERS.remove(uuid);
        EXTERNAL_SA_STEPPER_WEARERS.remove(uuid);
        PENDING_EXTERNAL_SA_STEPS.remove(uuid);
        if (!PROXY_TO_WEARER.isEmpty()) {
            PROXY_TO_WEARER.entrySet().removeIf(entry -> {
                LivingEntity bound = entry.getValue().get();
                return bound == null || uuid.equals(bound.getUUID());
            });
        }
        if (!wasActive) {
            return;
        }
        boolean wasGuarding = IaijutsuIroncladState.isGuarding(uuid);
        IaijutsuIroncladState.clearPlayer(uuid);
        PENDING_DEFENDER_SCALES.remove(uuid);
        PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
        BUFFERED_RANK_POINTS.remove(uuid);
        ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
        LAST_SENT_SYNC.remove(uuid);
        clearTauntLeasesForPlayer(uuid);
        SlashBladeCompat.clearPlayer(uuid);
        removeWearerMovementModifiers(wearer);
        if (wasGuarding && !wearer.level().isClientSide()) {
            sendToTrackingAndOptionalSelf(wearer, IaijutsuFxPacket.guardStance(wearer.getId(), false));
        }
    }

    static boolean isExternalWearerActive(@Nullable LivingEntity wearer) {
        return wearer != null
                && !(wearer instanceof ServerPlayer)
                && !EXTERNAL_WEARERS.isEmpty()
                && EXTERNAL_WEARERS.containsKey(wearer.getUUID())
                && IaijutsuIroncladState.isEquipped(wearer.getUUID());
    }

    static int consumePendingExternalSaSteps(@Nullable LivingEntity wearer) {
        if (wearer == null) {
            return 0;
        }
        Integer steps = PENDING_EXTERNAL_SA_STEPS.remove(wearer.getUUID());
        return steps != null ? Math.max(0, steps) : 0;
    }

    static int countEquippedIaijutsu(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0;
        }
        var invOpt = CuriosApi.getCuriosInventory(entity);
        if (invOpt == null) {
            return 0;
        }
        return invOpt.map(inv -> inv.findCurios(ModItems.IAIJUTSU_IRONCLAD.get()).size())
                .orElse(0);
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        GooseIaijutsuCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
            refreshEquipment(player);
            CurioConfigSyncPacket.sendTo(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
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
                IaijutsuIroncladState.releaseGuard(data, 0L, params);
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
            LAST_SENT_SYNC.remove(uuid);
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
        LAST_SENT_SYNC.remove(uuid);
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
        ACTIVE_STAGGERED_ENTITIES.clear();
        EXTERNAL_WEARERS.clear();
        EXTERNAL_VIRTUAL_WEARERS.clear();
        WEARER_MODIFIER_ACTIVE.clear();
        EXTERNAL_SA_STEPPER_WEARERS.clear();
        PENDING_EXTERNAL_SA_STEPS.clear();
        PROXY_TO_WEARER.clear();
        ONE_THOUGHT_ARMED_UNTIL.clear();
        LAST_SENT_SYNC.clear();
        serverTickPruneCounter = 0;
        clearActiveGuardAttackFrames();
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
    }

    private static void cleanupRemovedExternalWearerState(UUID uuid) {
        IaijutsuIroncladState.clearPlayer(uuid);
        EXTERNAL_VIRTUAL_WEARERS.remove(uuid);
        EXTERNAL_SA_STEPPER_WEARERS.remove(uuid);
        PENDING_EXTERNAL_SA_STEPS.remove(uuid);
        WEARER_MODIFIER_ACTIVE.remove(uuid);
        if (!PROXY_TO_WEARER.isEmpty()) {
            PROXY_TO_WEARER.entrySet().removeIf(entry -> {
                LivingEntity bound = entry.getValue().get();
                return bound == null || uuid.equals(bound.getUUID());
            });
        }
        PENDING_DEFENDER_SCALES.remove(uuid);
        PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
        BUFFERED_RANK_POINTS.remove(uuid);
        ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
        LAST_SENT_SYNC.remove(uuid);
        clearTauntLeasesForPlayer(uuid);
        SlashBladeCompat.clearPlayer(uuid);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            // O(K_stagger) 在 Mob.aiStep() / move() 之前锁住被弹反硬直目标，防止突进/跳跃提前执行 1 tick
            if (!ACTIVE_STAGGERED_ENTITIES.isEmpty()) {
                var it = ACTIVE_STAGGERED_ENTITIES.entrySet().iterator();
                while (it.hasNext()) {
                    var entry = it.next();
                    UUID uuid = entry.getKey();
                    LivingEntity entity = entry.getValue().get();
                    if (entity == null || entity.isRemoved() || entity.level().isClientSide()) {
                        it.remove();
                        IaijutsuIroncladState.clearTargetStagger(uuid);
                        STAGGER_SLOW_APPLIED.remove(uuid);
                        continue;
                    }
                    long now = entity.level().getGameTime();
                    if (!IaijutsuIroncladState.isTargetStaggered(uuid, now)) {
                        it.remove();
                        if (STAGGER_SLOW_APPLIED.remove(uuid)) {
                            removeTargetStaggerSlow(entity);
                        }
                        continue;
                    }
                    if (!entity.isAlive()) {
                        it.remove();
                        IaijutsuIroncladState.clearTargetStagger(uuid);
                        removeTargetStaggerSlow(entity);
                        continue;
                    }
                    tickStaggeredTarget(entity, uuid, now);
                }
            }
            return;
        }
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        clearActiveGuardAttackFrames();
        IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();

        // 1. O(K_ext) 驱动外部托管非玩家佩戴者（替代全服 O(E_world) LivingTickEvent）
        if (!EXTERNAL_WEARERS.isEmpty()) {
            var it = EXTERNAL_WEARERS.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                LivingEntity wearer = entry.getValue().get();
                if (wearer == null || wearer.isRemoved() || wearer.level().isClientSide()) {
                    it.remove();
                    cleanupRemovedExternalWearerState(entry.getKey());
                    continue;
                }
                tickExternalLivingWearer(wearer);
            }
        }

        if (++serverTickPruneCounter >= LEASE_PRUNE_INTERVAL_TICKS) {
            serverTickPruneCounter = 0;
            MinecraftServer server = event.getServer();
            if (server != null) {
                if (IaijutsuIroncladState.hasStaggeredTargets() && server.overworld() != null) {
                    long overworldTime = server.overworld().getGameTime();
                    IaijutsuIroncladState.pruneExpiredStaggeredTargets(dim -> {
                        ServerLevel sl = server.getLevel(dim);
                        return sl != null ? sl.getGameTime() : null;
                    }, overworldTime);
                }
                if (!TAUNT_LEASES.isEmpty()) {
                    pruneExpiredTauntLeases(server);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        LivingEntity deadEntity = event.getEntity();
        UUID deadUuid = deadEntity.getUUID();
        triggerKillAdvancements(deadEntity, event.getSource());
        IaijutsuIroncladState.clearTargetStagger(deadUuid);
        ACTIVE_STAGGERED_ENTITIES.remove(deadUuid);
        if (!STAGGER_SLOW_APPLIED.isEmpty() && STAGGER_SLOW_APPLIED.remove(deadUuid)) {
            removeTargetStaggerSlow(deadEntity);
        }
        if (!TAUNT_LEASES.isEmpty()) {
            TAUNT_LEASES.remove(deadUuid);
        }
        if (deadEntity instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            PENDING_DEFENDER_SCALES.remove(uuid);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
            ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
            clearTauntLeasesForPlayer(uuid);
            SlashBladeCompat.clearPlayer(uuid);
            if (WEARER_MODIFIER_ACTIVE.remove(uuid)) {
                removeAllMovementModifiers(player);
            }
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
        } else if ((!EXTERNAL_WEARERS.isEmpty() && EXTERNAL_WEARERS.containsKey(deadUuid))
                || IaijutsuIroncladState.isEquipped(deadUuid)) {
            clearExternalWearer(deadEntity);
        }
    }

    @SubscribeEvent
    public void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        Entity entity = event.getEntity();
        SlashBladeCompat.removeTrackedCounterEntity(entity.getId());
        if (entity instanceof LivingEntity living) {
            UUID uuid = living.getUUID();
            if (IaijutsuIroncladState.hasStaggeredTargets()) {
                IaijutsuIroncladState.clearTargetStagger(uuid);
            }
            if (!ACTIVE_STAGGERED_ENTITIES.isEmpty()) {
                ACTIVE_STAGGERED_ENTITIES.remove(uuid);
            }
            if (!STAGGER_SLOW_APPLIED.isEmpty() && STAGGER_SLOW_APPLIED.remove(uuid)) {
                removeTargetStaggerSlow(living);
            }
            if (!(living instanceof ServerPlayer)
                    && ((!EXTERNAL_WEARERS.isEmpty() && EXTERNAL_WEARERS.containsKey(uuid))
                    || IaijutsuIroncladState.isEquipped(uuid))) {
                clearExternalWearer(living);
            }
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

    private static void tickStaggeredTarget(LivingEntity entity, UUID uuid, long now) {
        applyTargetStaggerSlow(entity);
        if (entity.isUsingItem() && (entity instanceof Mob || isRangedAttackUseAnim(entity.getUseItem()))) {
            entity.stopUsingItem();
        }
        entity.setSprinting(false);
        entity.swinging = false;
        entity.swingTime = 0;
        entity.attackAnim = 0.0F;
        entity.oAttackAnim = 0.0F;

        long elapsed = IaijutsuIroncladState.getTargetStaggerElapsed(uuid, now);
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

    private static void tickExternalLivingWearer(LivingEntity wearer) {
        UUID uuid = wearer.getUUID();
        if (!wearer.isAlive()) {
            clearExternalWearer(wearer);
            return;
        }
        if (IaijutsuIroncladState.consumeEquipmentRefresh(uuid) || (wearer.tickCount & 31) == 0) {
            if (!EXTERNAL_VIRTUAL_WEARERS.contains(uuid) && countEquippedIaijutsu(wearer) <= 0) {
                clearExternalWearer(wearer);
                return;
            }
        }
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            removeWearerMovementModifiers(wearer);
            PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            BUFFERED_RANK_POINTS.remove(uuid);
            return;
        }

        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        if (wearer.invulnerableTime <= 10) {
            data.setLastIframeDamage(0.0F);
        }
        ItemStack mainHand = wearer.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(mainHand);
        boolean bladeSheathed = !holdingBlade || SlashBladeCompat.isBladeSheathed(wearer, mainHand);
        boolean wasGuarding = data.phase() == IaijutsuIroncladState.Phase.GUARDING;

        IaijutsuIroncladState.TickOutcome outcome =
                IaijutsuIroncladState.tick(data, holdingBlade, holdingBlade && !bladeSheathed, params);

        if (wasGuarding && data.phase() != IaijutsuIroncladState.Phase.GUARDING) {
            sendToTrackingAndOptionalSelf(wearer, IaijutsuFxPacket.guardStance(wearer.getId(), false));
        }

        if (holdingBlade && outcome.extraSaSteps() > 0) {
            if (EXTERNAL_SA_STEPPER_WEARERS.contains(uuid)) {
                PENDING_EXTERNAL_SA_STEPS.merge(uuid, outcome.extraSaSteps(), (a, b) -> Math.min(4, a + b));
            } else {
                SlashBladeCompat.advanceCounterSaTick(wearer, outcome.extraSaSteps());
                bladeSheathed = SlashBladeCompat.isBladeSheathed(wearer, mainHand);
            }
        }

        boolean shouldMaintainRank = holdingBlade && data.phase() != IaijutsuIroncladState.Phase.VULNERABLE;
        boolean canAutoGainRank = holdingBlade && data.phase() == IaijutsuIroncladState.Phase.IDLE && bladeSheathed;
        if (shouldMaintainRank) {
            int pointsToApply = 0;
            if (canAutoGainRank) {
                if (outcome.rankPointsToGrant() > 0) {
                    int totalBuffered = BUFFERED_RANK_POINTS.merge(uuid, outcome.rankPointsToGrant(), Integer::sum);
                    if (wearer.tickCount % RANK_SYNC_BATCH_TICKS == 0 && totalBuffered > 0) {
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
            boolean heartbeatSync = (wearer.tickCount % RANK_KEEPALIVE_SYNC_TICKS == 0);
            boolean frozenNow = SlashBladeCompat.maintainConcentrationRank(
                    wearer, data.isRankFrozen(), pointsToApply, holdActive, heartbeatSync);
            data.setRankFrozen(frozenNow);
        } else {
            data.setRankFrozen(false);
            BUFFERED_RANK_POINTS.remove(uuid);
        }

        if (outcome.newlyGainedStacks() > 0) {
            playAscendingStackChime(wearer, data.stacks(params.maxPressureStacks()), params.maxPressureStacks());
        }

        if (holdingBlade && wearer.isAlive()
                && params.aggroRadius() > 0.5D
                && wearer.tickCount % Math.max(2, params.aggroIntervalTicks()) == 0) {
            attractNearbyHostileAggro(wearer, params.aggroRadius(), params.aggroIntervalTicks());
        }

        updateMovementModifiers(wearer, holdingBlade, bladeSheathed, data, params);
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity == null || entity.level().isClientSide()) {
            return;
        }
        var item = ModItems.IAIJUTSU_IRONCLAD.get();
        if (!event.getFrom().is(item) && !event.getTo().is(item)) {
            return;
        }
        if (entity instanceof ServerPlayer
                || (!EXTERNAL_WEARERS.isEmpty() && EXTERNAL_WEARERS.containsKey(entity.getUUID()))
                || IaijutsuIroncladState.isEquipped(entity.getUUID())) {
            IaijutsuIroncladState.requestEquipmentRefresh(entity.getUUID());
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
        LivingEntity wearer = resolveCanonicalWearer(player);
        if (wearer != null && IaijutsuIroncladState.isEquipped(wearer.getUUID())
                && slashBladeCheck.test(player.getMainHandItem())) {
            // 放行已授权反击 SA 经由拔刀剑 AttackManager.doMeleeAttack（state.onClick() == true）
            // 或受控 SA 施放栈触发的近战斩击结算（旋刃、平突、樱花终结、虚空斩及同类附属 SA）；
            // 玩家主动左键平砍时 onClick 恒为 false，继续严格拦截。
            boolean saAuthorized = IaijutsuIroncladState.getOrCreate(wearer.getUUID()).isExecutingSaAuthorized();
            if (wearer != player) {
                if (SlashBladeCompat.isAuthorizedCounterAttack(wearer, saAuthorized)
                        || SlashBladeCompat.isAuthorizedCounterAttack(player, saAuthorized)) {
                    return;
                }
            } else if (player instanceof ServerPlayer serverPlayer
                    && authorizedCounterAttackCheck.test(serverPlayer, saAuthorized)) {
                return;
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
        if (!(player instanceof ServerPlayer serverPlayer)
                || !IaijutsuIroncladState.isEquipped(serverPlayer.getUUID())) {
            return;
        }
        if (event.getHand() == InteractionHand.MAIN_HAND && SlashBladeCompat.isSlashBlade(event.getItemStack())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            return;
        }
        // 主手持拔刀剑时拦截副手盾牌（如 ShieldExpansion）或副手物品右键抢占见切架刀
        if (event.getHand() == InteractionHand.OFF_HAND
                && SlashBladeCompat.isSlashBlade(serverPlayer.getMainHandItem())) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (player.isShiftKeyDown()
                || !(player instanceof ServerPlayer serverPlayer)
                || !IaijutsuIroncladState.isEquipped(serverPlayer.getUUID())
                || !SlashBladeCompat.isSlashBlade(serverPlayer.getMainHandItem())) {
            return;
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        Player player = event.getEntity();
        if (player.isShiftKeyDown()
                || !(player instanceof ServerPlayer serverPlayer)
                || SlashBladeCompat.isBladeStandEntity(event.getTarget())
                || !IaijutsuIroncladState.isEquipped(serverPlayer.getUUID())
                || !SlashBladeCompat.isSlashBlade(serverPlayer.getMainHandItem())) {
            return;
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    public static void handleGuardInput(ServerPlayer player, IaijutsuGuardInputPacket.Action action, long inputId) {
        handleLivingGuardInput(player, action, inputId, null, null);
    }

    static boolean handleLivingGuardStart(LivingEntity wearer, long inputId) {
        if (wearer == null || wearer.level().isClientSide() || !wearer.isAlive()) {
            return false;
        }
        UUID uuid = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return false;
        }
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        ItemStack mainHand = wearer.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(mainHand)) {
            data.setActiveInputId(inputId);
            syncToClientIfPlayer(wearer, false, data, params, true);
            return false;
        }
        boolean wasGuarding = data.phase() == IaijutsuIroncladState.Phase.GUARDING;
        boolean started = IaijutsuIroncladState.tryStartGuard(data, inputId, params);
        if (started && !wasGuarding) {
            if (wearer.isUsingItem()) {
                wearer.stopUsingItem();
            }
            SlashBladeCompat.interruptComboForGuard(wearer);
            updateMovementModifiers(wearer, true, data, params);
            sendToTrackingAndOptionalSelf(wearer, IaijutsuFxPacket.guardStance(wearer.getId(), true));
        }
        syncToClientIfPlayer(wearer, true, data, params, true);
        return started;
    }

    static boolean handleLivingGuardRelease(LivingEntity wearer, long inputId) {
        if (wearer == null || wearer.level().isClientSide()) {
            return false;
        }
        UUID uuid = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return false;
        }
        ItemStack mainHand = wearer.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(mainHand);
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        boolean wasGuarding = data.phase() == IaijutsuIroncladState.Phase.GUARDING;
        IaijutsuIroncladState.releaseGuard(data, inputId, params);
        updateMovementModifiers(wearer, holdingBlade, data, params);
        if (wasGuarding) {
            sendToTrackingAndOptionalSelf(wearer, IaijutsuFxPacket.guardStance(wearer.getId(), false));
        }
        syncToClientIfPlayer(wearer, holdingBlade, data, params, true);
        return wasGuarding;
    }

    static IaijutsuLivingApi.CounterTriggerResult handleLivingCounterTrigger(
            LivingEntity wearer,
            long inputId,
            @Nullable Entity preferredTarget,
            @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        if (wearer == null || wearer.level().isClientSide() || !wearer.isAlive()) {
            return IaijutsuLivingApi.CounterTriggerResult.NONE;
        }
        UUID uuid = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            return IaijutsuLivingApi.CounterTriggerResult.NONE;
        }
        ItemStack mainHand = wearer.getMainHandItem();
        boolean holdingBlade = SlashBladeCompat.isSlashBlade(mainHand);
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        if (!holdingBlade || data.phase() != IaijutsuIroncladState.Phase.COUNTER_READY) {
            data.setActiveInputId(inputId);
            syncToClientIfPlayer(wearer, holdingBlade, data, params, true);
            return IaijutsuLivingApi.CounterTriggerResult.NONE;
        }

        Entity fallbackTarget = preferredTarget != null && preferredTarget.isAlive()
                ? preferredTarget
                : (data.lastBlockedAttackerId() >= 0 ? wearer.level().getEntity(data.lastBlockedAttackerId()) : null);
        IaijutsuIroncladState.CounterSnapshot snapshot = IaijutsuIroncladState.snapshotCounter(data);
        IaijutsuIroncladState.LeftClickCounterOutcome leftOut =
                IaijutsuIroncladState.triggerLeftClickCounter(data, inputId, params);
        if (!leftOut.triggered()) {
            syncToClientIfPlayer(wearer, true, data, params, true);
            return IaijutsuLivingApi.CounterTriggerResult.NONE;
        }

        String saCombo = SlashBladeCompat.triggerCounterSlashArt(
                wearer, leftOut.perfectSaFreeAndCrit(), fallbackTarget, customSaLauncher);
        IaijutsuLivingApi.CounterTriggerResult result;
        if (saCombo.isEmpty()) {
            IaijutsuIroncladState.rollbackTriggeredSa(data, snapshot);
            result = IaijutsuLivingApi.CounterTriggerResult.NONE;
        } else {
            if (leftOut.perfectSaFreeAndCrit()
                    && IaijutsuSettings.isPerfectSoundEnabled(data.equippedSettingsMask())) {
                SlashBladeCompat.playPiercingSound(wearer);
            }
            if (wearer instanceof ServerPlayer) {
                if (leftOut.grade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                        && params.maxPressureStacks() > 0
                        && leftOut.consumedStacks() >= params.maxPressureStacks()) {
                    ONE_THOUGHT_ARMED_UNTIL.put(uuid, wearer.level().getGameTime() + ONE_THOUGHT_ARM_TICKS);
                } else {
                    ONE_THOUGHT_ARMED_UNTIL.remove(uuid);
                }
            }
            sendToTrackingAndOptionalSelf(wearer,
                    IaijutsuFxPacket.syncMotion(wearer.getId(), saCombo, (float) leftOut.saSpeedBonus()));
            result = new IaijutsuLivingApi.CounterTriggerResult(
                    true,
                    leftOut.grade(),
                    leftOut.consumedStacks(),
                    leftOut.chainBonusCount(),
                    leftOut.multiplier(),
                    leftOut.perfectSaFreeAndCrit(),
                    (float) leftOut.saSpeedBonus(),
                    saCombo
            );
        }
        updateMovementModifiers(wearer, true, data, params);
        syncToClientIfPlayer(wearer, true, data, params, true);
        return result;
    }

    static void handleLivingGuardInput(LivingEntity wearer,
                                       IaijutsuGuardInputPacket.Action action,
                                       long inputId,
                                       @Nullable Entity preferredTarget,
                                       @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        switch (action) {
            case GUARD_DOWN -> handleLivingGuardStart(wearer, inputId);
            case GUARD_UP -> handleLivingGuardRelease(wearer, inputId);
            case TRIGGER_COUNTER -> handleLivingCounterTrigger(wearer, inputId, preferredTarget, customSaLauncher);
        }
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
            if (IaijutsuIroncladState.hasAnyStates()) {
                IaijutsuIroncladState.tickUnequippedVulnerable(uuid);
            }
            if (!WEARER_MODIFIER_ACTIVE.isEmpty() && WEARER_MODIFIER_ACTIVE.remove(uuid)) {
                removeWearerMovementModifiers(player);
            }
            if (!PENDING_DEFENDER_RANK_RESTORES.isEmpty()) {
                PENDING_DEFENDER_RANK_RESTORES.remove(uuid);
            }
            if (!BUFFERED_RANK_POINTS.isEmpty()) {
                BUFFERED_RANK_POINTS.remove(uuid);
            }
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

        updateMovementModifiers(player, holdingBlade, bladeSheathed, data, params);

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
                || !isSupportedWearer(entityHit.getEntity())) {
            return;
        }
        LivingEntity defender = (LivingEntity) entityHit.getEntity();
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

        IaijutsuIroncladState.AutoGuardMode autoGuardMode = IaijutsuIroncladState.getAutoGuardMode(uuid);
        if (autoGuardMode == IaijutsuIroncladState.AutoGuardMode.PRECISE) {
            return;
        }
        boolean autoPerfect = autoGuardMode == IaijutsuIroncladState.AutoGuardMode.PERFECT;
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        boolean candidatePerfect = autoPerfect
                || (data.phase() == IaijutsuIroncladState.Phase.GUARDING
                && data.guardElapsedTicks() < params.perfectWindowTicks());
        boolean candidateFollowUp = data.followUpSafetyTicksRemaining() > 0;
        if (!candidatePerfect && !candidateFollowUp) {
            return;
        }

        boolean frontArc = autoPerfect
                || isInFrontGuardArc(defender, projectile.getBoundingBox().getCenter(), params.guardFacingAngleDegrees());
        if (!frontArc) {
            return;
        }

        long now = defender.level().getGameTime();
        String sourceKey = resolveProjectileSourceKey(projectile);
        boolean previewContinuous = IaijutsuIroncladState.wouldRecordAsContinuousStream(data, sourceKey, now, params);
        if (!IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, frontArc, sourceKey, now, previewContinuous, autoGuardMode, params)) {
            return;
        }

        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, true, frontArc, sourceKey, now, continuousStream, autoGuardMode, params);
        triggerGuardAdvancementsIfPlayer(defender, data, params, outcome);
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
        ServerLevel serverLevel = (ServerLevel) defender.level();
        boolean clashSoundAllowed = IaijutsuSettings.isSoundEnabledForGrade(data.equippedSettingsMask(), true, false);

        if (outcome.followUpAutoParry()) {
            if (data.shouldEmitFollowUpFx(now)) {
                if (clashSoundAllowed) {
                    serverLevel.playSound(exceptPlayer(defender), sparkPos.x, sparkPos.y, sparkPos.z,
                            ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 0.72F,
                            1.02F + serverLevel.random.nextFloat() * 0.08F);
                }
                sendToTrackingAndOptionalSelf(defender,
                        IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                                bladeFacingYaw, estimatedDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                                fullAzure, true, false));
            }
            syncToClientIfPlayer(defender, true, data, params);
            return;
        }

        if (clashSoundAllowed) {
            serverLevel.playSound(exceptPlayer(defender), sparkPos.x, sparkPos.y, sparkPos.z,
                    ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 1.05F,
                    1.00F + serverLevel.random.nextFloat() * 0.07F);
        }
        applyClashKnockback(defender, owner, projectile, impactDir, true, false);
        sendToTrackingAndOptionalSelf(defender,
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, estimatedDamage, IaijutsuIroncladState.GuardGrade.PERFECT_GUARD,
                        fullAzure, false, false));
        syncToClientIfPlayer(defender, true, data, params);
    }

    /**
     * 拦截短暂击昏硬直中的近战目标攻击，以及反击 SA 结算帧内同步反弹回佩戴者的反伤/反射伤害。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingAttackStaggerAndReflectionGuard(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (shouldCancelReentrantMoltenFire(event.getEntity(), event.getSource(), event.getAmount(),
                event.getEntity().level().getGameTime())) {
            event.setCanceled(true);
            return;
        }
        if (IaijutsuPenetrationHandler.isLivingInReflectionGuard(event.getEntity(), event.getSource())) {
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
        if (!isSupportedWearer(event.getEntity())) {
            return;
        }
        LivingEntity defender = event.getEntity();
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
            // 若玩家在破防失衡期间摘下饰品，仍维持失衡易伤惩罚直至自然到期
            if (IaijutsuIroncladState.isUnequippedVulnerable(uuid)) {
                IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
                double mult = 1.0D + Math.max(0.0D, params.staggerExtraDamage());
                PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(defender.level().getGameTime(), event.getSource(), mult));
            }
            return;
        }
        ItemStack blade = defender.getMainHandItem();
        if (!SlashBladeCompat.isSlashBlade(blade)) {
            return;
        }

        IaijutsuIroncladState.AutoGuardMode autoGuardMode = IaijutsuIroncladState.getAutoGuardMode(uuid);
        boolean autoPerfect = autoGuardMode == IaijutsuIroncladState.AutoGuardMode.PERFECT;
        boolean autoPrecise = autoGuardMode == IaijutsuIroncladState.AutoGuardMode.PRECISE;
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
        boolean inGuardingPhase = data.phase() == IaijutsuIroncladState.Phase.GUARDING;
        boolean candidatePerfect = !autoPrecise && (autoPerfect
                || (inGuardingPhase && data.guardElapsedTicks() < params.perfectWindowTicks()));
        boolean candidateFollowUp = !autoPrecise && data.followUpSafetyTicksRemaining() > 0;
        boolean candidateNonPerfectGuard = autoPrecise || inGuardingPhase;
        if (!candidatePerfect && !candidateFollowUp && !candidateNonPerfectGuard) {
            return;
        }
        if (!isBlockableDirectAttack(defender, event.getSource())) {
            return;
        }
        if (defender.invulnerableTime <= 10) {
            data.setLastIframeDamage(0.0F);
        }

        boolean frontArc = autoPerfect || autoPrecise
                || isInFrontGuardArc(defender, event.getSource(), params.guardFacingAngleDegrees());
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

        if (!candidatePerfect && !candidateFollowUp) {
            if (bypassesCooldown || defender.invulnerableTime <= 10.0F || rawDamage > effectiveLastHurt + 1.0E-4F) {
                pushActiveGuardAttackFrame(uuid, event.getSource(), rawDamage, now);
            }
            return;
        }

        if (!bypassesCooldown && defender.invulnerableTime > 10.0F) {
            if (data.followUpSafetyTicksRemaining() > 0
                    && (!autoPerfect || (data.phase() == IaijutsuIroncladState.Phase.COUNTER_READY
                    && data.primedCounterGrade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD))) {
                IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
                event.setCanceled(true);
                Entity direct = event.getSource().getDirectEntity();
                if (direct instanceof Projectile proj) {
                    reflectProjectile(defender, proj, true);
                }
                if (data.shouldEmitFollowUpFx(now)) {
                    Vec3 sparkPos = computeBladeClashPosition(defender, event.getSource());
                    ServerLevel serverLevel = (ServerLevel) defender.level();
                    if (IaijutsuSettings.isPerfectSoundEnabled(data.equippedSettingsMask())) {
                        serverLevel.playSound(exceptPlayer(defender), sparkPos.x, sparkPos.y, sparkPos.z,
                                ModSounds.IAIJUTSU_GUARD_PERFECT.get(), SoundSource.PLAYERS, 0.72F,
                                1.02F + serverLevel.random.nextFloat() * 0.08F);
                    }
                    sendToTrackingAndOptionalSelf(defender,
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
                data, true, frontArc, sourceKey, now, wouldBeContinuous, autoGuardMode, params)) {
            if (candidateNonPerfectGuard) {
                pushActiveGuardAttackFrame(uuid, event.getSource(), rawDamage, now);
            }
            return;
        }

        boolean continuousStream = IaijutsuIroncladState.recordIncomingSourceHit(data, sourceKey, now, params);
        IaijutsuIroncladState.GuardOutcome outcome =
                IaijutsuIroncladState.evaluateIncomingHit(data, true, frontArc, sourceKey, now, continuousStream, autoGuardMode, params);
        triggerGuardAdvancementsIfPlayer(defender, data, params, outcome);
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
        if (!isSupportedWearer(event.getEntity())) {
            return;
        }
        LivingEntity defender = event.getEntity();
        float rawDamage = event.getAmount();
        if (!defender.isAlive() || rawDamage <= 0.0F || defender.isInvulnerableTo(event.getSource())) {
            return;
        }
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }

        UUID uuid = defender.getUUID();
        if (!IaijutsuIroncladState.isEquipped(uuid)) {
            // 若玩家在破防失衡期间摘下饰品，仍维持失衡易伤惩罚直至自然到期
            if (IaijutsuIroncladState.isUnequippedVulnerable(uuid)) {
                IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
                double mult = 1.0D + Math.max(0.0D, params.staggerExtraDamage());
                PENDING_DEFENDER_SCALES.put(uuid, new PendingDamageScale(defender.level().getGameTime(), event.getSource(), mult));
            }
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
        IaijutsuIroncladState.AutoGuardMode autoGuardMode = holdingBlade
                ? IaijutsuIroncladState.getAutoGuardMode(uuid)
                : IaijutsuIroncladState.AutoGuardMode.NONE;
        boolean frontArc = autoGuardMode != IaijutsuIroncladState.AutoGuardMode.NONE
                || isInFrontGuardArc(defender, event.getSource(), params.guardFacingAngleDegrees());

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
                IaijutsuIroncladState.evaluateIncomingHit(data, holdingBlade, frontArc, sourceKey, now, continuousStream, autoGuardMode, params);
        triggerGuardAdvancementsIfPlayer(defender, data, params, outcome);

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
            syncToClientIfPlayer(defender, holdingBlade, data, params);
            return;
        }

        applyGuardOutcome(event, defender, uuid, data, params, holdingBlade, now, bypassesCooldown, rawDamage, effectiveLastHurt, outcome);
    }

    private static void applyGuardOutcome(LivingAttackEvent event,
                                          LivingEntity defender,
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

        ServerLevel serverLevel = (ServerLevel) defender.level();
        SoundEvent clashSound = switch (grade) {
            case PERFECT_GUARD -> ModSounds.IAIJUTSU_GUARD_PERFECT.get();
            case PRECISE_GUARD -> ModSounds.IAIJUTSU_GUARD_PRECISE.get();
            default -> ModSounds.IAIJUTSU_GUARD_NORMAL.get();
        };

        int settingsMask = data.equippedSettingsMask();
        boolean clashSoundAllowed = IaijutsuSettings.isSoundEnabledForGrade(settingsMask, isPerfect, isPrecise);

        if (outcome.followUpAutoParry()) {
            if (isPerfect && direct instanceof Projectile proj) {
                reflectProjectile(defender, proj, true);
            }
            if (data.shouldEmitFollowUpFx(now)) {
                if (clashSoundAllowed) {
                    serverLevel.playSound(exceptPlayer(defender), sparkPos.x, sparkPos.y, sparkPos.z,
                            clashSound, SoundSource.PLAYERS, 0.72F, 1.02F + serverLevel.random.nextFloat() * 0.08F);
                }
                sendToTrackingAndOptionalSelf(defender,
                        IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                                bladeFacingYaw, rawDamage, grade, fullAzure, true, false));
            }
            syncToClientIfPlayer(defender, true, data, params);
            return;
        }

        if (clashSoundAllowed) {
            float remoteVolume = isPerfect ? 1.05F : (isPrecise ? 0.84F : 0.62F);
            float remotePitch = (isPerfect ? 1.00F : (isPrecise ? 0.96F : 0.90F))
                    + serverLevel.random.nextFloat() * 0.07F;
            serverLevel.playSound(exceptPlayer(defender), sparkPos.x, sparkPos.y, sparkPos.z,
                    clashSound, SoundSource.PLAYERS, remoteVolume, remotePitch);
        }

        boolean keepStance = grade == IaijutsuIroncladState.GuardGrade.NORMAL_GUARD && !outcome.brokeIntoStagger();

        if (isPerfect && direct instanceof Projectile projectile) {
            reflectProjectile(defender, projectile, true);
        }
        applyClashKnockback(defender, attacker, direct, impactDir, isPerfect, isPrecise);

        // 先发 GUARD_CLASH（先启动本地顿帧），再发 TARGET_ECHO（保证白影放大再缩小完整在顿帧解冻瞬间呈现，不被定格画面吃掉）
        sendToTrackingAndOptionalSelf(defender,
                IaijutsuFxPacket.guardClash(defender.getId(), sparkPos.x, sparkPos.y, sparkPos.z,
                        bladeFacingYaw, rawDamage, grade, fullAzure, false, keepStance));

        if ((isPerfect || isPrecise) && direct == attacker && attacker instanceof LivingEntity meleeAttacker
                && meleeAttacker != defender && meleeAttacker.isAlive()) {
            int stunTicks = isPerfect ? params.perfectParryStunTicks() : params.preciseParryStunTicks();
            applyParryTargetStagger(serverLevel, meleeAttacker, stunTicks, now);
            sendToTrackingAndOptionalSelf(meleeAttacker,
                    IaijutsuFxPacket.targetEcho(meleeAttacker.getId(), isPerfect, fullAzure));
        }

        // 普通格挡累计承受满 N 次后破防，进入 2.0 秒失衡
        if (outcome.brokeIntoStagger()) {
            notifyStaggerEntered(defender);
        }

        syncToClientIfPlayer(defender, true, data, params);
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
        popActiveGuardAttackFrame(event.getEntity(), event.getSource());
        if (event.isCanceled() && isSupportedWearer(event.getEntity())) {
            LivingEntity defender = event.getEntity();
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
        if (!isSupportedWearer(event.getEntity())) {
            return;
        }
        LivingEntity defender = event.getEntity();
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
        LivingEntity wearer = resolveCanonicalWearer(attacker);
        if (wearer == null) {
            return;
        }
        UUID wearerId = wearer.getUUID();
        if (!IaijutsuIroncladState.isEquipped(wearerId)) {
            return;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(wearerId);
        boolean authorized = SlashBladeCompat.isAuthorizedCounterAttack(wearer, true)
                || (wearer != attacker && SlashBladeCompat.isAuthorizedCounterAttack(attacker, true));
        if (!data.isExecutingSaAuthorized()
                || data.executingSaGrade() != IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                || !authorized) {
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

        if (isSupportedWearer(event.getEntity())) {
            LivingEntity defender = event.getEntity();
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

        // 路径 A：反击 SA 生成的实体（次元斩、剑气 Drive/WaveEdge、幻影剑及附属 SA 实体）自带快照倍率，完整覆盖其全生命周期；
        // 即使 0 层剑势倍率为 1.0x 也必须在此返回，防止落入路径 B 误吃后续另一记反击 SA 的倍率。
        if (SlashBladeCompat.isCounterSaEntity(event.getSource())) {
            double entitySaMult = SlashBladeCompat.getCounterSaEntityMultiplier(event.getSource());
            if (entitySaMult > 1.0001D) {
                LivingEntity rawEntityOwner = resolveSlashBladeLivingAttacker(event.getSource());
                LivingEntity entityOwner = resolveCanonicalWearer(rawEntityOwner);
                if (rawEntityOwner != event.getEntity() && entityOwner != event.getEntity()) {
                    event.setAmount((float) (event.getAmount() * entitySaMult));
                }
            }
            return;
        }

        // 路径 B：反击 SA 近战/斩击结算（严格校验拔刀剑 onClick 临界区或 slashblade 命名空间伤害，绝不泄露给荆棘/法术/其他武器）
        LivingEntity rawAttacker = resolveSlashBladeLivingAttacker(event.getSource());
        LivingEntity attacker = resolveCanonicalWearer(rawAttacker);
        if (rawAttacker == null || attacker == null || attacker == event.getEntity() || rawAttacker == event.getEntity()) {
            return;
        }
        UUID attackerId = attacker.getUUID();
        if (!IaijutsuIroncladState.isEquipped(attackerId)) {
            return;
        }
        boolean isBladeAtk = SlashBladeCompat.isSlashBladeAttack(rawAttacker, event.getSource())
                || (attacker != rawAttacker && SlashBladeCompat.isSlashBladeAttack(attacker, event.getSource()));
        if (!isBladeAtk) {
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

    private static void triggerGuardAdvancementsIfPlayer(LivingEntity defender,
                                                         IaijutsuIroncladState.PlayerData data,
                                                         IaijutsuIroncladState.Params params,
                                                         IaijutsuIroncladState.GuardOutcome outcome) {
        if (defender instanceof ServerPlayer sp) {
            triggerGuardAdvancements(sp, data, params, outcome);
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

    @Nullable
    private static LivingEntity resolveSlashBladeLivingAttacker(DamageSource source) {
        if (source.getEntity() instanceof LivingEntity living) {
            return living;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile proj && proj.getOwner() instanceof LivingEntity living) {
            return living;
        }
        if (direct instanceof TraceableEntity traceable && traceable.getOwner() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    @Nullable
    private static ServerPlayer resolveSlashBladeAttacker(DamageSource source) {
        LivingEntity living = resolveSlashBladeLivingAttacker(source);
        return living instanceof ServerPlayer sp ? sp : null;
    }

    /**
     * 拦截被持刀嘲讽租约锁定的敌对生物在 AI 切换目标或因视线/追击距离/白天衰减而清空目标的行为，
     * 确保只要佩戴者仍持刀留在吸引半径内，仇恨便稳定维持在其身上；离刀或超出范围后立即恢复原版 AI。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        handleLivingChangeTarget(event, IaijutsuEventHandler::isLivingActivelyTaunting);
    }

    @Nullable
    private static LivingEntity resolveTaunter(ServerLevel serverLevel, UUID taunterUuid) {
        MinecraftServer server = serverLevel.getServer();
        if (server != null && server.getPlayerList() != null) {
            ServerPlayer sp = server.getPlayerList().getPlayer(taunterUuid);
            if (sp != null) {
                return sp;
            }
        }
        Entity ent = serverLevel.getEntity(taunterUuid);
        return ent instanceof LivingEntity living ? living : null;
    }

    static void handleLivingChangeTarget(LivingChangeTargetEvent event, Predicate<LivingEntity> activeTaunterCheck) {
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
        LivingEntity taunter = resolveTaunter(serverLevel, lease.playerUuid());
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
        if (proposed != null
                && proposed.level() == serverLevel
                && activeTaunterCheck.test(proposed)
                && isHostileAggroCandidate(mob, proposed)
                && mob.distanceToSqr(proposed) <= lease.radiusSq()) {
            return;
        }

        event.setNewTarget(taunter);
    }

    static void clearTauntLeasesForTest() {
        TAUNT_LEASES.clear();
        STAGGER_SLOW_APPLIED.clear();
        ACTIVE_STAGGERED_ENTITIES.clear();
        EXTERNAL_WEARERS.clear();
        EXTERNAL_VIRTUAL_WEARERS.clear();
        WEARER_MODIFIER_ACTIVE.clear();
        EXTERNAL_SA_STEPPER_WEARERS.clear();
        PENDING_EXTERNAL_SA_STEPS.clear();
        PROXY_TO_WEARER.clear();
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

    private static boolean isLivingActivelyTaunting(LivingEntity taunter) {
        if (taunter == null || !taunter.isAlive() || !taunter.canBeSeenAsEnemy()
                || taunter.level().getDifficulty() == Difficulty.PEACEFUL) {
            return false;
        }
        if (taunter instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        return IaijutsuIroncladState.isEquipped(taunter.getUUID())
                && SlashBladeCompat.isSlashBlade(taunter.getMainHandItem());
    }

    static boolean isHostileAggroCandidate(Mob mob, LivingEntity taunter) {
        return isHostileAggroCandidate(mob, taunter, IaijutsuIroncladConfig::isAggroBlacklisted);
    }

    static boolean isHostileAggroCandidate(Mob mob, LivingEntity taunter, Predicate<ResourceLocation> blacklistCheck) {
        if (mob == null || taunter == null || mob == taunter || !mob.isAlive() || mob.isRemoved() || mob.isNoAi()) {
            return false;
        }
        boolean isHostileType = (mob instanceof Enemy)
                || (mob.getType() != null && mob.getType().getCategory() == MobCategory.MONSTER);
        if (!isHostileType) {
            return false;
        }
        if (blacklistCheck != null && mob.getType() != null) {
            ResourceLocation typeId = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
            if (typeId != null && blacklistCheck.test(typeId)) {
                return false;
            }
        }
        if (mob.isAlliedTo(taunter)) {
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
        if (mob instanceof Warden warden && !warden.canTargetEntity(taunter)) {
            return false;
        }
        return mob.canAttack(taunter);
    }

    private static boolean shouldYieldTauntToCloserHolder(Mob mob, LivingEntity candidate,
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
        LivingEntity currentHolder = resolveTaunter(serverLevel, existing.playerUuid());
        if (currentHolder == null || currentHolder.level() != serverLevel
                || !isLivingActivelyTaunting(currentHolder)
                || !isHostileAggroCandidate(mob, currentHolder)) {
            return false;
        }
        double currentDistSq = mob.distanceToSqr(currentHolder);
        if (currentDistSq > existing.radiusSq()) {
            return false;
        }
        double candidateDistSq = mob.distanceToSqr(candidate);
        // 1 格迟滞容差，避免两名持刀者（玩家或女仆）在等距处让怪物来回抽搐切换目标
        return currentDistSq <= candidateDistSq + 1.0D;
    }

    static void attractNearbyHostileAggro(LivingEntity taunter, double radius, int intervalTicks) {
        if (taunter == null || !taunter.isAlive()
                || (taunter instanceof Player p && (p.isCreative() || p.isSpectator()))
                || !taunter.canBeSeenAsEnemy()
                || taunter.level().getDifficulty() == Difficulty.PEACEFUL
                || radius <= 0.5D) {
            return;
        }
        AABB area = taunter.getBoundingBox().inflate(radius);
        double maxDistSq = radius * radius;
        List<Mob> mobs = taunter.level().getEntitiesOfClass(Mob.class, area, mob ->
                mob.distanceToSqr(taunter) <= maxDistSq && isHostileAggroCandidate(mob, taunter)
        );
        long gameTime = taunter.level().getGameTime();
        long expireGameTime = gameTime + Math.max(2, intervalTicks) + TAUNT_LEASE_GRACE_TICKS;
        ResourceKey<Level> dimension = taunter.level().dimension();
        ServerLevel serverLevel = taunter.level() instanceof ServerLevel sl ? sl : null;

        for (Mob mob : mobs) {
            if (shouldYieldTauntToCloserHolder(mob, taunter, serverLevel, dimension, gameTime)) {
                continue;
            }
            TAUNT_LEASES.put(mob.getUUID(), new TauntLease(taunter.getUUID(), dimension, expireGameTime, maxDistSq));
            applyTauntToMob(mob, taunter, intervalTicks, gameTime);
        }
    }

    static void applyTauntToMob(Mob mob, LivingEntity taunter, int intervalTicks, long gameTime) {
        long angerExpiry = Math.max(120L, intervalTicks * 4L);

        // 1. 已激怒的中立敌对生物（如末影人、僵尸猪灵）：同步持久愤怒目标与时间，避免下一刻转回旧目标或熄火
        if (mob instanceof NeutralMob neutral) {
            if (!taunter.getUUID().equals(neutral.getPersistentAngerTarget())) {
                neutral.setPersistentAngerTarget(taunter.getUUID());
            }
            if (neutral.getRemainingPersistentAngerTime() < (int) angerExpiry) {
                neutral.setRemainingPersistentAngerTime((int) angerExpiry);
            }
        }

        // 2. 监守者专用愤怒系统（仅在未锁定目标时调用 setAttackTarget，避免反复重置音爆冷却）
        if (mob instanceof Warden warden) {
            int targetAnger = AngerLevel.ANGRY.getMinimumAnger() + 20;
            AngerManagement angerManagement = warden.getAngerManagement();
            int currentAnger = angerManagement != null ? angerManagement.getActiveAnger(taunter) : 0;
            if (currentAnger < targetAnger) {
                warden.increaseAngerAt(taunter, targetAnger - currentAnger, false);
            }
            if (warden.getTarget() != taunter) {
                warden.setAttackTarget(taunter);
            }
        }

        // 3. 标准 Goal AI 仇恨目标
        if (mob.getTarget() != taunter) {
            mob.setTarget(taunter);
        }

        // 4. 凋灵主头目标同步
        if (mob instanceof WitherBoss wither && wither.getAlternativeTarget(0) != taunter.getId()) {
            wither.setAlternativeTarget(0, taunter.getId());
        }

        // 5. Brain AI 生物（猪灵、猪灵蛮兵、疣猪兽、僵尸疣猪兽、监守者及模组 Brain 怪物）：
        // 必须检查 MemoryStatus.REGISTERED（而非 VALUE_PRESENT），才能吸引空闲状态的 Brain 怪物，
        // 并同步刷新 ANGRY_AT 与清除不可达超时记忆。
        Brain<?> brain = mob.getBrain();
        if (brain != null) {
            if (brain.checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
                LivingEntity brainTarget = brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
                if (brainTarget != taunter) {
                    brain.setMemory(MemoryModuleType.ATTACK_TARGET, taunter);
                }
            }
            if (brain.checkMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE, MemoryStatus.REGISTERED)) {
                brain.eraseMemory(MemoryModuleType.CANT_REACH_WALK_TARGET_SINCE);
            }
            if (brain.checkMemory(MemoryModuleType.ANGRY_AT, MemoryStatus.REGISTERED)) {
                brain.setMemoryWithExpiry(MemoryModuleType.ANGRY_AT, taunter.getUUID(), angerExpiry);
            }
        }

        // 6. 若目标处于吸引半径内、但超出该生物自身的 FOLLOW_RANGE（例如卫道士仅 12 格或配置调大吸引半径），
        // 原版寻路会因超距直接返回空路径；在非短暂击昏状态下引导其向前推进直至进入原版追击范围。
        if (!IaijutsuIroncladState.isTargetStaggered(mob.getUUID(), gameTime)
                && mob.getAttribute(Attributes.FOLLOW_RANGE) != null
                && mob.getNavigation() != null
                && mob.getNavigation().isDone()) {
            double followRange = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
            double distSq = mob.distanceToSqr(taunter);
            if (followRange > 2.0D && distSq > (followRange - 0.5D) * (followRange - 0.5D)) {
                double dist = Math.sqrt(distSq);
                double stepDist = Math.max(2.0D, followRange - 1.5D);
                double ratio = Math.min(1.0D, stepDist / Math.max(1.0E-4D, dist));
                double stepX = mob.getX() + (taunter.getX() - mob.getX()) * ratio;
                double stepY = mob.getY() + (taunter.getY() - mob.getY()) * ratio;
                double stepZ = mob.getZ() + (taunter.getZ() - mob.getZ()) * ratio;
                mob.getNavigation().moveTo(stepX, stepY, stepZ, 1.0D);
            }
        }
    }

    static boolean isHarmlessOrFriendlyProjectile(LivingEntity defender, Projectile projectile) {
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

    static boolean isFriendlyAttacker(LivingEntity defender, @Nullable Entity attacker) {
        if (defender == null || attacker == null) {
            return false;
        }
        if (attacker == defender) {
            return true;
        }
        if (defender instanceof Player defPlayer && attacker instanceof Player otherPlayer && !defPlayer.canHarmPlayer(otherPlayer)) {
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
        if (defender instanceof OwnableEntity defOwnable) {
            UUID defOwner = defOwnable.getOwnerUUID();
            if (defOwner != null) {
                if (defOwner.equals(attacker.getUUID())) {
                    return true;
                }
                if (attacker instanceof OwnableEntity atkOwnable && defOwner.equals(atkOwnable.getOwnerUUID())) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isBlockableDirectAttack(LivingEntity defender, DamageSource source) {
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

        boolean attributedLivingAttack = attacker instanceof LivingEntity && attacker != defender;
        if (source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.IS_DROWNING)) {
            return false;
        }
        // 环境火焰/冰冻（岩浆、燃烧、细雪）不可格挡；归属于活体 Boss/怪物的火/冰直击与技能允许格挡（燃烧 DoT 仍由下方 isDotDamageTypeId 过滤）
        if ((source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FREEZING)) && !attributedLivingAttack) {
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

    private static boolean isInFrontGuardArc(LivingEntity defender, DamageSource source, double facingAngleDegrees) {
        if (facingAngleDegrees >= 359.9D) {
            return true;
        }
        Vec3 eye = defender.getEyePosition();
        Vec3 look = defender.getLookAngle();
        double lookLenSq = look.x * look.x + look.y * look.y + look.z * look.z;
        if (lookLenSq < 1.0E-6D) {
            return true;
        }
        double invLook = 1.0D / Math.sqrt(lookLenSq);
        double lx = look.x * invLook;
        double ly = look.y * invLook;
        double lz = look.z * invLook;

        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        double ox, oy, oz;
        if (direct != null && direct == attacker) {
            AABB box = direct.getBoundingBox();
            double cx = (box.minX + box.maxX) * 0.5D;
            double cy = (box.minY + box.maxY) * 0.5D;
            double cz = (box.minZ + box.maxZ) * 0.5D;
            double projDist = Math.max(0.0D, (cx - eye.x) * lx + (cy - eye.y) * ly + (cz - eye.z) * lz);
            ox = Mth.clamp(eye.x + lx * projDist, box.minX, box.maxX);
            oy = Mth.clamp(eye.y + ly * projDist, box.minY, box.maxY);
            oz = Mth.clamp(eye.z + lz * projDist, box.minZ, box.maxZ);
        } else if (direct != null) {
            AABB box = direct.getBoundingBox();
            ox = (box.minX + box.maxX) * 0.5D;
            oy = (box.minY + box.maxY) * 0.5D;
            oz = (box.minZ + box.maxZ) * 0.5D;
        } else if (source.getSourcePosition() != null) {
            Vec3 sp = source.getSourcePosition();
            ox = sp.x;
            oy = sp.y;
            oz = sp.z;
        } else if (attacker != null) {
            AABB box = attacker.getBoundingBox();
            double cx = (box.minX + box.maxX) * 0.5D;
            double cy = (box.minY + box.maxY) * 0.5D;
            double cz = (box.minZ + box.maxZ) * 0.5D;
            double projDist = Math.max(0.0D, (cx - eye.x) * lx + (cy - eye.y) * ly + (cz - eye.z) * lz);
            ox = Mth.clamp(eye.x + lx * projDist, box.minX, box.maxX);
            oy = Mth.clamp(eye.y + ly * projDist, box.minY, box.maxY);
            oz = Mth.clamp(eye.z + lz * projDist, box.minZ, box.maxZ);
        } else {
            return false;
        }
        return isOriginInFrontGuardArcScalar(eye.x, eye.y, eye.z, lx, ly, lz, ox, oy, oz, facingAngleDegrees);
    }

    private static boolean isInFrontGuardArc(LivingEntity defender, Vec3 origin, double facingAngleDegrees) {
        if (facingAngleDegrees >= 359.9D) {
            return true;
        }
        Vec3 eye = defender.getEyePosition();
        Vec3 look = defender.getLookAngle();
        double lookLenSq = look.x * look.x + look.y * look.y + look.z * look.z;
        if (lookLenSq < 1.0E-6D) {
            return true;
        }
        double invLook = 1.0D / Math.sqrt(lookLenSq);
        return isOriginInFrontGuardArcScalar(eye.x, eye.y, eye.z,
                look.x * invLook, look.y * invLook, look.z * invLook,
                origin.x, origin.y, origin.z, facingAngleDegrees);
    }

    private static boolean isOriginInFrontGuardArcScalar(double ex, double ey, double ez,
                                                         double lx, double ly, double lz,
                                                         double ox, double oy, double oz,
                                                         double facingAngleDegrees) {
        double dx = ox - ex;
        double dy = oy - ey;
        double dz = oz - ez;
        double lenSq = dx * dx + dy * dy + dz * dz;
        if (lenSq < 0.04D) {
            return true;
        }
        double cosHalf = Math.cos(Math.toRadians(Mth.clamp(facingAngleDegrees, 1.0D, 360.0D) * 0.5D));
        double dot3 = (lx * dx + ly * dy + lz * dz) / Math.sqrt(lenSq);
        if (dot3 >= cosHalf) {
            return true;
        }
        double hLookSq = lx * lx + lz * lz;
        double hToSq = dx * dx + dz * dz;
        if (hLookSq > 1.0E-5D && hToSq > 1.0E-5D) {
            return (lx * dx + lz * dz) / Math.sqrt(hLookSq * hToSq) >= cosHalf;
        }
        return false;
    }

    private static Vec3 computeBladeClashPosition(LivingEntity defender, DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        Vec3 incomingOrigin = direct != null ? direct.getBoundingBox().getCenter()
                : (source.getSourcePosition() != null ? source.getSourcePosition()
                : (attacker != null ? attacker.getBoundingBox().getCenter() : null));
        return computeBladeClashPositionFromPos(defender, incomingOrigin);
    }

    private static Vec3 computeBladeClashPositionFromPos(LivingEntity defender, Vec3 incomingOrigin) {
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
        UUID uuid = attacker.getUUID();
        IaijutsuIroncladState.applyTargetStagger(uuid, level.dimension(), currentTick, stunTicks);
        if (uuid != null) {
            ACTIVE_STAGGERED_ENTITIES.put(uuid, new WeakReference<>(attacker));
        }
        applyTargetStaggerSlow(attacker);
        attacker.stopUsingItem();
        attacker.setSprinting(false);
        attacker.swinging = false;
        attacker.swingTime = 0;
        attacker.attackAnim = 0.0F;
        attacker.oAttackAnim = 0.0F;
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

    private static Vec3 computeImpactDirection(LivingEntity defender, DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        Vec3 targetPos = direct != null ? direct.position()
                : (source.getSourcePosition() != null ? source.getSourcePosition()
                : (attacker != null ? attacker.position() : null));
        return computeImpactDirectionFromPos(defender, targetPos);
    }

    private static Vec3 computeImpactDirectionFromPos(LivingEntity defender, Vec3 targetPos) {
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

    private static void reflectProjectile(LivingEntity defender, Projectile projectile, boolean perfectAimBack) {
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

    private static void applyClashKnockback(LivingEntity defender, Entity attacker, Entity direct,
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

    private static void notifyStaggerEntered(LivingEntity wearer) {
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(wearer.getUUID());
        int settingsMask = data != null ? data.equippedSettingsMask() : IaijutsuSettings.DEFAULT_MASK;
        if (IaijutsuSettings.isNormalSoundEnabled(settingsMask)) {
            wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(),
                    SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, 0.80F, 0.80F);
        }
        sendToTrackingAndOptionalSelf(wearer,
                IaijutsuFxPacket.guardBroken(wearer.getId(), wearer.getX(), wearer.getY(0.6D), wearer.getZ()));
    }

    private static void playAscendingStackChime(LivingEntity wearer, int currentStacks, int maxStacks) {
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(wearer.getUUID());
        int settingsMask = data != null ? data.equippedSettingsMask() : IaijutsuSettings.DEFAULT_MASK;
        if (!IaijutsuSettings.isStackChimeSoundEnabled(settingsMask)) {
            return;
        }
        int clampedMax = Math.max(1, maxStacks);
        int clampedCur = Mth.clamp(currentStacks, 1, clampedMax);
        float stepRatio = clampedMax <= 1 ? 1.0F : (float) (clampedCur - 1) / (clampedMax - 1);
        float pitch = Mth.lerp(stepRatio, 1.15F, 1.92F);
        float volume = Mth.lerp(stepRatio, 0.38F, 0.76F);

        wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(),
                SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, volume, pitch);
        if (clampedCur >= clampedMax) {
            wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(),
                    SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.68F, 1.95F);
            wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(),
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
            LAST_SENT_SYNC.remove(uuid);
            ModNetwork.sendToPlayer(player, IaijutsuSyncPacket.inactive());
        } else {
            IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.fromConfig();
            IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(uuid);
            data.setEquippedSettingsMask(readEquippedSettingsMask(player));
            boolean holding = SlashBladeCompat.isSlashBlade(player.getMainHandItem());
            syncToClient(player, holding, data, params, true);
        }
    }

    public static void updateMovementModifiers(LivingEntity player, boolean holdingBlade,
                                               IaijutsuIroncladState.PlayerData data,
                                               IaijutsuIroncladState.Params params) {
        boolean bladeSheathed = !holdingBlade
                || (data.phase() == IaijutsuIroncladState.Phase.IDLE
                && SlashBladeCompat.isBladeSheathed(player, player.getMainHandItem()));
        updateMovementModifiers(player, holdingBlade, bladeSheathed, data, params);
    }

    public static void updateMovementModifiers(LivingEntity player, boolean holdingBlade,
                                               boolean bladeSheathed,
                                               IaijutsuIroncladState.PlayerData data,
                                               IaijutsuIroncladState.Params params) {
        double sheathedBonus = 0.0D;
        if (holdingBlade
                && data.phase() == IaijutsuIroncladState.Phase.IDLE
                && bladeSheathed) {
            sheathedBonus = IaijutsuIroncladState.computeSheathedSpeedBonus(data, params);
        }
        boolean applyGuardSlow = holdingBlade
                && data.phase() == IaijutsuIroncladState.Phase.GUARDING
                && params.guardMoveSpeedMultiplier() < 0.999D;

        boolean hasAnyMod = Math.abs(sheathedBonus) >= 1.0E-4D || applyGuardSlow;
        UUID uuid = player.getUUID();
        if (uuid != null) {
            if (hasAnyMod) {
                WEARER_MODIFIER_ACTIVE.add(uuid);
            } else if (!WEARER_MODIFIER_ACTIVE.remove(uuid)) {
                return;
            }
        }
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
        if (player == null) {
            return;
        }
        WEARER_MODIFIER_ACTIVE.remove(player.getUUID());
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
        data.setEquippedSettingsMask(readEquippedSettingsMask(player));
        boolean holding = SlashBladeCompat.isSlashBlade(player.getMainHandItem());
        syncToClient(player, holding, data, params, true);
    }

    private static int readEquippedSettingsMask(LivingEntity wearer) {
        var invOpt = CuriosApi.getCuriosInventory(wearer);
        if (invOpt == null) {
            return IaijutsuSettings.DEFAULT_MASK;
        }
        return invOpt.resolve()
                .flatMap(inv -> inv.findCurios(ModItems.IAIJUTSU_IRONCLAD.get()).stream().findFirst())
                .map(res -> IaijutsuSettings.maskOf(res.stack()))
                .orElse(IaijutsuSettings.DEFAULT_MASK);
    }

    private static void syncToClientIfPlayer(LivingEntity entity, boolean holdingBlade,
                                             IaijutsuIroncladState.PlayerData data,
                                             IaijutsuIroncladState.Params params,
                                             boolean force) {
        if (entity instanceof ServerPlayer sp) {
            syncToClient(sp, holdingBlade, data, params, force);
        }
    }

    private static void syncToClient(ServerPlayer player, boolean holdingBlade,
                                     IaijutsuIroncladState.PlayerData data,
                                     IaijutsuIroncladState.Params params) {
        syncToClient(player, holdingBlade, data, params, false);
    }

    private static void syncToClient(ServerPlayer player, boolean holdingBlade,
                                     IaijutsuIroncladState.PlayerData data,
                                     IaijutsuIroncladState.Params params,
                                     boolean force) {
        if (!ModNetwork.isRealClientPlayer(player)) {
            return;
        }
        IaijutsuSyncPacket packet = IaijutsuSyncPacket.fromState(true, holdingBlade, data, params, data.equippedSettingsMask());
        UUID uuid = player.getUUID();
        if (!force && packet.equals(LAST_SENT_SYNC.get(uuid))) {
            return;
        }
        LAST_SENT_SYNC.put(uuid, packet);
        ModNetwork.sendToPlayer(player, packet);
    }
}
