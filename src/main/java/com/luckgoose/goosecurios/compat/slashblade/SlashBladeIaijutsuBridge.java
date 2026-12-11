package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.playbook.PlaybookRoughBladeBridge;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.luckgoose.goosecurios.util.GooseEntityExt;
import com.mojang.logging.LogUtils;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.inputstate.IInputState;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import mods.flammpfeil.slashblade.entity.IShootable;
import mods.flammpfeil.slashblade.event.BladeMotionEvent;
import mods.flammpfeil.slashblade.event.Scheduler;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.item.SwordType;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import mods.flammpfeil.slashblade.util.InputCommand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.timers.TimerQueue;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * 拔刀剑：重锋（SlashBlade: Resharped）跨版本隔离桥接类。
 * <ul>
 *   <li>彻底封锁主动挥砍、右键连段、蓄力 SA、疾跑超 SA 与主动幻影剑</li>
 *   <li>完整保留 {@code SlayerStyleArts} 瞬步位移体系</li>
 *   <li>格挡成功后按下左键触发完美 SA（免消耗且必暴）或普通 SA（正常消耗）</li>
 * </ul>
 */
public final class SlashBladeIaijutsuBridge {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String AIR_TRICK_MARKER_TAG = "doForceHit";
    private static final String COUNTER_SA_TAG = "goose_curios_iaijutsu_sa_counter";
    private static final String COUNTER_SA_MULT_TAG = "goose_curios_iaijutsu_sa_mult";
    private static final String COUNTER_SA_CRIT_TAG = "goose_curios_iaijutsu_sa_crit";
    private static final String COUNTER_SA_CRIT_FALLBACK_TAG = "goose_curios_iaijutsu_sa_crit_fallback";
    private static final double PERFECT_ENTITY_CRIT_FALLBACK_MULT = 1.5D;
    /** 幻影剑/剑气及其附属子类开启原生 {@code setIsCritical(true)} 的安全基础伤害上限，避免 {@code Mth.ceil + nextInt} 整型溢出。 */
    static final double MAX_SAFE_NATIVE_CRIT_DAMAGE = 1.0E9D;
    private static final int DEFAULT_PROUD_SOUL_COST = 20;
    private static final long SA_20_DELAYED_DRIVE_ALLOW_TICKS = 80L;

    private record HomingContext(int targetEntityId, long expireGameTime) {
    }

    private record TrackedProjectile(ServerLevel level, int projectileId, int targetEntityId, long expireGameTime) {
    }

    private static final class ClientSaSpeedTracker {
        final double speedBonus;
        double accumulator;
        int remainingCapTicks = 160;
        boolean sawUnsheathed;

        ClientSaSpeedTracker(double speedBonus) {
            this.speedBonus = speedBonus;
        }
    }

    private record CounterSaEntityMeta(double multiplier, boolean perfectCrit, boolean critFallback, boolean judgementCut, int generation) {
    }

    private static final ThreadLocal<Boolean> AUTHORIZED_COUNTER_CAST = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<UUID> AUTHORIZED_COUNTER_CAST_PLAYER = new ThreadLocal<>();
    private static final Map<UUID, HomingContext> PARRY_HOMING_TARGETS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> SA_20_DELAYED_DRIVE_ALLOW_UNTIL = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<TrackedProjectile> TRACKED_PROJECTILES = new ConcurrentLinkedQueue<>();
    /** 仅无 Mixin 单测回退；实机反击 SA 实体元数据直接附着于 GooseEntityExt 侵入式字段（O(1) 零装箱）。 */
    private static final Map<Integer, CounterSaEntityMeta> COUNTER_SA_ENTITIES = new ConcurrentHashMap<>();
    private static final AtomicInteger ACTIVE_COUNTER_SA_COUNT = new AtomicInteger();
    private static final AtomicInteger ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT = new AtomicInteger();
    private static volatile int counterSaGeneration = 1;
    private static final ClassValue<Boolean> HAS_CUSTOM_DO_ARTS_OVERRIDE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                Method m = type.getMethod("doArts", SlashArts.ArtsType.class, LivingEntity.class);
                return m.getDeclaringClass() != SlashArts.class;
            } catch (Throwable ignored) {
                return false;
            }
        }
    };
    private static final Map<Integer, ClientSaSpeedTracker> CLIENT_SA_SPEEDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> COMBAT_ENTITY_CLASS_CACHE = new ConcurrentHashMap<>();
    private static volatile boolean playerAnimLookedUp;
    @Nullable
    private static MethodHandle playerAnimGetLayerMh;
    @Nullable
    private static MethodHandle playerAnimIsActiveMh;
    @Nullable
    private static MethodHandle playerAnimTickMh;
    @Nullable
    private static MethodHandle playerAnimRemoveLayerMh;
    @Nullable
    private static Class<?> abstractClientPlayerCls;
    @Nullable
    private static final MethodHandle PLAY_PIERCING_SOUND_MH = resolvePlayPiercingSound();
    @Nullable
    private static final MethodHandle GET_PROUD_SOUL_COST_MH = resolveGetProudSoulCost();
    @Nullable
    private static final MethodHandle PEEK_CURRENT_COMBO_STATE_TICKS_MH = resolvePeekCurrentComboStateTicks();
    @Nullable
    private static final Field SCHEDULER_QUEUE_FIELD = resolveSchedulerQueueField();

    private SlashBladeIaijutsuBridge() {
    }

    static void registerEvents() {
        registerEvents(MinecraftForge.EVENT_BUS);
    }

    static void registerEvents(IEventBus eventBus) {
        registerUpdateListener(eventBus);
        registerChargeAndSlashArtListeners(eventBus);
        registerDoSlashListener(eventBus);
        registerInputCommandListeners(eventBus);
        eventBus.register(new SlashBladeForgeAsmListener());
    }

    /** ASM 生成 Forge 原生事件监听器，替代 3 个 Lambda 监听消除 EventBus.doCastFilter 强转。 */
    public static final class SlashBladeForgeAsmListener {
        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.HIGH)
        public void handleEntityJoinLevel(EntityJoinLevelEvent event) {
            onEntityJoinLevel(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
        public void handleEntityJoinCanceled(EntityJoinLevelEvent event) {
            onEntityJoinCanceled(event);
        }

        @net.minecraftforge.eventbus.api.SubscribeEvent(priority = EventPriority.NORMAL)
        public void handleServerTick(TickEvent.ServerTickEvent event) {
            onServerTick(event);
        }
    }

    static boolean isSlashBlade(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ItemSlashBlade;
    }

    static boolean isBladeStandEntity(@Nullable Entity entity) {
        return entity instanceof BladeStandEntity;
    }

    static boolean canBladeUseSlashArts(ItemStack stack) {
        if (!isSlashBlade(stack)) {
            return false;
        }
        return stack.getCapability(ItemSlashBlade.BLADESTATE).map(state -> canStateUseSlashArts(stack, state)).orElse(false);
    }

    private static boolean canStateUseSlashArts(ItemStack stack, ISlashBladeState state) {
        if (state.isBroken() || state.isSealed()) {
            return false;
        }
        EnumSet<SwordType> types = SwordType.from(stack);
        return !types.contains(SwordType.BROKEN)
                && !types.contains(SwordType.SEALED)
                && types.contains(SwordType.ENCHANTED);
    }

    static boolean isBladeCurrentlySheathed(LivingEntity entity, ItemStack stack) {
        if (!isSlashBlade(stack)) {
            return true;
        }
        boolean clientSide = entity != null && entity.level() != null && entity.level().isClientSide();
        return stack.getCapability(ItemSlashBlade.BLADESTATE)
                .map(state -> isSheathedComboId(resolveComboId(state, entity, clientSide), state.getComboRoot()))
                .orElse(true);
    }

    @Nullable
    static ResourceLocation resolveComboId(ISlashBladeState state, @Nullable LivingEntity entity, boolean readOnly) {
        if (readOnly) {
            if (entity != null && PEEK_CURRENT_COMBO_STATE_TICKS_MH != null) {
                try {
                    Map.Entry<?, ?> entry = (Map.Entry<?, ?>) PEEK_CURRENT_COMBO_STATE_TICKS_MH.invokeExact(state, entity);
                    if (entry != null && entry.getValue() instanceof ResourceLocation loc) {
                        return loc;
                    }
                } catch (Throwable ignored) {
                }
            }
            return state.getComboSeq();
        }
        return entity != null ? state.resolvCurrentComboState(entity) : state.getComboSeq();
    }

    private static boolean isSheathedComboId(@Nullable ResourceLocation resolved, @Nullable ResourceLocation comboRoot) {
        return resolved == null
                || ComboStateRegistry.NONE.getId().equals(resolved)
                || ComboStateRegistry.STANDBY.getId().equals(resolved)
                || (comboRoot != null && comboRoot.equals(resolved));
    }

    static boolean isBladeOnClick(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        ItemStack stack = entity.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return false;
        }
        return stack.getCapability(ItemSlashBlade.BLADESTATE)
                .map(ISlashBladeState::onClick)
                .orElse(false);
    }

    /**
     * 判断当前调用栈是否属于已授权反击 SA 的内部近战结算：
     * <ul>
     *   <li>{@code AUTHORIZED_COUNTER_CAST}：受控触发 {@code updateComboSeq} / 步进提速 {@code tickAction} 期间</li>
     *   <li>{@code saAuthorized && isBladeOnClick(entity)}：反击 SA 授权期内，拔刀剑 {@code AttackManager.doMeleeAttack}
     *       主动置位 {@code state.setOnClick(true)} 的近战临界区（覆盖旋刃、平突、樱花终结、虚空斩及同类附属 SA）</li>
     * </ul>
     * 主动左键平砍时二者恒为 {@code false}，绝不会被放行。
     */
    private static boolean isAuthorizedCastFor(@Nullable LivingEntity entity) {
        if (!AUTHORIZED_COUNTER_CAST.get() || entity == null) {
            return false;
        }
        UUID castOwner = AUTHORIZED_COUNTER_CAST_PLAYER.get();
        return castOwner == null || castOwner.equals(entity.getUUID());
    }

    static boolean isAuthorizedCounterAttack(LivingEntity entity, boolean saAuthorized) {
        if (entity == null) {
            return false;
        }
        if (isAuthorizedCastFor(entity)) {
            return true;
        }
        return saAuthorized && isBladeOnClick(entity);
    }

    /**
     * 严格判定本次伤害是否为【拔刀剑 SA 近战结算】（杜绝荆棘、铁魔法、副手、其他饰品触发伤等蹭吃反击倍率）。
     * 拔刀剑所有近战斩击（含 SakuraEnd / CircleSlash / VoidSlash / Piercing / 次元斩子斩击及附属直出 SA）均经由
     * {@code AttackManager.doMeleeAttack}（{@code state.onClick() == true}）或受控反击 SA 施放栈触发。
     */
    static boolean isAuthorizedSlashBladeMeleeSource(LivingEntity attacker, DamageSource source) {
        if (attacker == null || source == null || !isSlashBlade(attacker.getMainHandItem())) {
            return false;
        }
        if (source.is(DamageTypes.THORNS)) {
            return false;
        }
        if (attacker instanceof ServerPlayer sp
                && IaijutsuPenetrationHandler.isInSyntheticPlayerAttackFallback(sp, source)) {
            return true;
        }
        Entity direct = source.getDirectEntity();
        if (isAuthorizedCastFor(attacker) && (direct == attacker || direct == null)) {
            return true;
        }
        if (direct == attacker && isBladeOnClick(attacker)) {
            return true;
        }
        return source.typeHolder().unwrapKey()
                .map(k -> k.location().getNamespace().startsWith("slashblade"))
                .orElse(false);
    }

    static boolean hasActiveCounterSaEntities() {
        return ACTIVE_COUNTER_SA_COUNT.get() > 0 || !COUNTER_SA_ENTITIES.isEmpty();
    }

    private static void putTrackedCounterEntity(Entity entity, CounterSaEntityMeta meta) {
        if (entity instanceof GooseEntityExt ext) {
            CounterSaEntityMeta prev = (CounterSaEntityMeta) ext.goose_curios$getCounterSaMeta();
            boolean prevValid = prev != null && prev.generation() == counterSaGeneration;
            ext.goose_curios$setCounterSaMeta(meta);
            if (!prevValid) {
                ACTIVE_COUNTER_SA_COUNT.incrementAndGet();
            }
            boolean wasJc = prevValid && prev.judgementCut();
            boolean isJc = meta.judgementCut();
            if (!wasJc && isJc) {
                ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.incrementAndGet();
            } else if (wasJc && !isJc) {
                ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.updateAndGet(v -> Math.max(0, v - 1));
            }
            return;
        }
        CounterSaEntityMeta prev = COUNTER_SA_ENTITIES.put(entity.getId(), meta);
        boolean wasJc = prev != null && prev.judgementCut();
        boolean isJc = meta.judgementCut();
        if (!wasJc && isJc) {
            ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.incrementAndGet();
        } else if (wasJc && !isJc) {
            ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.updateAndGet(v -> Math.max(0, v - 1));
        }
    }

    static void removeTrackedCounterEntity(Entity entity) {
        if (entity == null) {
            return;
        }
        if (entity instanceof GooseEntityExt ext) {
            CounterSaEntityMeta removed = (CounterSaEntityMeta) ext.goose_curios$getCounterSaMeta();
            if (removed != null) {
                ext.goose_curios$setCounterSaMeta(null);
                if (removed.generation() == counterSaGeneration) {
                    ACTIVE_COUNTER_SA_COUNT.updateAndGet(v -> Math.max(0, v - 1));
                    if (removed.judgementCut()) {
                        ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.updateAndGet(v -> Math.max(0, v - 1));
                    }
                }
            }
            if (!COUNTER_SA_ENTITIES.isEmpty()) {
                removeTrackedCounterEntity(entity.getId());
            }
            return;
        }
        removeTrackedCounterEntity(entity.getId());
    }

    static void removeTrackedCounterEntity(int entityId) {
        if (COUNTER_SA_ENTITIES.isEmpty()) {
            return;
        }
        CounterSaEntityMeta removed = COUNTER_SA_ENTITIES.remove(entityId);
        if (removed != null && removed.judgementCut()) {
            ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.updateAndGet(v -> Math.max(0, v - 1));
        }
    }

    @Nullable
    private static CounterSaEntityMeta lookupCounterMeta(@Nullable Entity direct) {
        if (direct == null) {
            return null;
        }
        if (direct instanceof GooseEntityExt ext) {
            CounterSaEntityMeta attached = (CounterSaEntityMeta) ext.goose_curios$getCounterSaMeta();
            if (attached != null && attached.generation() == counterSaGeneration) {
                return attached;
            }
        } else if (!COUNTER_SA_ENTITIES.isEmpty()) {
            CounterSaEntityMeta mem = COUNTER_SA_ENTITIES.get(direct.getId());
            if (mem != null) {
                return mem;
            }
        }
        net.minecraft.nbt.CompoundTag tag = EntityPersistentDataPeek.peek(direct);
        if (tag == null || tag.getBoolean(AIR_TRICK_MARKER_TAG)) {
            return null;
        }
        if (tag.getBoolean(COUNTER_SA_TAG) || tag.contains(COUNTER_SA_MULT_TAG)) {
            double mult = tag.contains(COUNTER_SA_MULT_TAG) ? tag.getDouble(COUNTER_SA_MULT_TAG) : 1.0D;
            CounterSaEntityMeta meta = new CounterSaEntityMeta(
                    mult > 1.0001D ? mult : 1.0D,
                    tag.getBoolean(COUNTER_SA_CRIT_TAG),
                    tag.getBoolean(COUNTER_SA_CRIT_FALLBACK_TAG),
                    direct instanceof EntityJudgementCut,
                    counterSaGeneration
            );
            if (direct instanceof GooseEntityExt ext) {
                putTrackedCounterEntity(direct, meta);
            }
            return meta;
        }
        return null;
    }

    /**
     * 判断伤害来源是否来自带反击 SA 标记的实体（不依赖倍率 > 1.0）。
     */
    static boolean isCounterSaEntity(DamageSource source) {
        return source != null && lookupCounterMeta(source.getDirectEntity()) != null;
    }

    /**
     * 解析本次伤害来源对应的反击 SA 弹反阶位（完美格挡 / 精准格挡 / 非反击 SA）。
     * 完整覆盖反击 SA 实体（含附属 SA 实体与次元斩派生子实体）以及近战/同步施放直出斩击。
     */
    static IaijutsuIroncladState.GuardGrade resolveCounterSaGrade(DamageSource source) {
        if (source == null) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        CounterSaEntityMeta meta = lookupCounterMeta(source.getDirectEntity());
        if (meta != null) {
            return meta.perfectCrit()
                    ? IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                    : IaijutsuIroncladState.GuardGrade.PRECISE_GUARD;
        }
        if (!IaijutsuIroncladState.hasAnyEquipped()) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        LivingEntity rawAttacker = resolveDamageAttacker(source);
        LivingEntity attacker = IaijutsuEventHandler.resolveCanonicalWearer(rawAttacker);
        if (rawAttacker == null || attacker == null || !IaijutsuIroncladState.isEquipped(attacker.getUUID())) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(attacker.getUUID());
        if (data == null) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        IaijutsuIroncladState.GuardGrade grade = data.executingSaGrade();
        if (grade != IaijutsuIroncladState.GuardGrade.PERFECT_GUARD
                && grade != IaijutsuIroncladState.GuardGrade.PRECISE_GUARD) {
            return IaijutsuIroncladState.GuardGrade.NONE;
        }
        boolean authorizedMelee = isAuthorizedSlashBladeMeleeSource(rawAttacker, source)
                || (attacker != rawAttacker && isAuthorizedSlashBladeMeleeSource(attacker, source));
        if ((data.isExecutingSaAuthorized() || isAuthorizedCastFor(attacker)) && authorizedMelee) {
            return grade;
        }
        return IaijutsuIroncladState.GuardGrade.NONE;
    }

    @Nullable
    private static LivingEntity resolveDamageAttacker(DamageSource source) {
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

    /**
     * 读取反击 SA 生成实体（次元斩、剑气 Drive/WaveEdge、幻影剑及附属 SA 投射物）自带的独立快照倍率；
     * 若属于不支持原生 {@code setIsCritical} 的完美反击附属 SA 实体，额外补足 1.5x 必暴倍率。
     */
    static double getCounterSaEntityMultiplier(DamageSource source) {
        if (source == null) {
            return 1.0D;
        }
        CounterSaEntityMeta meta = lookupCounterMeta(source.getDirectEntity());
        if (meta == null) {
            return 1.0D;
        }
        double mult = meta.multiplier();
        if (meta.critFallback()) {
            mult *= PERFECT_ENTITY_CRIT_FALLBACK_MULT;
        }
        return mult > 1.0001D ? mult : 1.0D;
    }

    static void clearPlayer(UUID uuid) {
        if (uuid != null) {
            PARRY_HOMING_TARGETS.remove(uuid);
            SA_20_DELAYED_DRIVE_ALLOW_UNTIL.remove(uuid);
        }
    }

    static void clearAll() {
        PARRY_HOMING_TARGETS.clear();
        SA_20_DELAYED_DRIVE_ALLOW_UNTIL.clear();
        TRACKED_PROJECTILES.clear();
        COUNTER_SA_ENTITIES.clear();
        ACTIVE_COUNTER_SA_COUNT.set(0);
        ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.set(0);
        counterSaGeneration++;
    }

    static long sCeilingPoints(IConcentrationRank rank) {
        long unit = Math.max(1L, rank.getUnitCapacity());
        return Math.min(rank.getMaxCapacity(), Math.round(unit * 5.25D) - 1L);
    }

    static long ssTargetPoints(IConcentrationRank rank) {
        long unit = Math.max(1L, rank.getUnitCapacity());
        return Math.min(rank.getMaxCapacity(), Math.round(unit * 5.50D) - 1L);
    }

    static long sssTargetPoints(IConcentrationRank rank) {
        return rank.getMaxCapacity();
    }

    static long readEffectiveConcentrationPoint(IConcentrationRank rank, long now, boolean wasFrozen) {
        long raw = Math.max(0L, rank.getRawRankPoint());
        long base = wasFrozen ? raw : Math.max(0L, rank.getRankPoint(now));
        return Math.min(rank.getMaxCapacity(), base);
    }

    /**
     * 服务端分级评分维持：
     * <ul>
     *   <li>纳刀自动涨分与非衰减保底严格封顶于 {@code S} 满格（1574）</li>
     *   <li>精准/完美格挡临时抬升至 {@code SS}/{@code SSS} 后在保鲜期内锁分，期满后自然衰减回落至 {@code S} 并止跌</li>
     *   <li>通过拔刀剑自身 {@link IConcentrationRank#addRankPoint(LivingEntity, long)} 下发同步包，兼容全版本并防止 6s HUD 提前隐藏</li>
     * </ul>
     */
    static boolean maintainConcentrationRank(LivingEntity entity, boolean wasFrozen, int pointsToAdd,
                                             boolean holdActive, boolean heartbeatSync) {
        IConcentrationRank rank = entity.getCapability(CapabilityConcentrationRank.RANK_POINT).orElse(null);
        if (rank == null) {
            return wasFrozen;
        }
        return maintainConcentrationRank(rank, entity, entity.level().getGameTime(), wasFrozen, pointsToAdd, holdActive, heartbeatSync);
    }

    static boolean maintainConcentrationRank(IConcentrationRank rank, LivingEntity entity, long now,
                                             boolean wasFrozen, int pointsToAdd,
                                             boolean holdActive, boolean heartbeatSync) {
        long maxCap = rank.getMaxCapacity();
        long sCeiling = sCeilingPoints(rank);
        long cur = readEffectiveConcentrationPoint(rank, now, wasFrozen);
        int gain = Math.max(0, pointsToAdd);

        // 1. 保鲜期内，或当前已在 S 阶及以内 → 冻结衰减（纳刀自动涨分最高至 S 满格）
        if (holdActive || cur <= sCeiling) {
            long target = cur < sCeiling ? Math.min(sCeiling, cur + gain) : cur;
            rank.setRawRankPoint(cur);
            rank.setLastUpdte(now);
            boolean needSync = (target != cur) || (!wasFrozen && target > 0L) || (heartbeatSync && target > 0L);
            if (needSync) {
                rank.addRankPoint(entity, target - cur);
            }
            return true;
        }

        // 2. 保鲜期结束且当前高于 S（处于 SS 或 SSS）→ 放行自然衰减，触达 S 满格时托底锁住
        long decayed = Math.max(sCeiling, Math.min(maxCap, rank.getRankPoint(now)));
        if (decayed <= sCeiling) {
            rank.setRawRankPoint(sCeiling);
            if (rank.getRawRankPoint() > sCeiling) {
                // 兼容外部模组（如 yzzz-fix ConcentrationRankMixin）拦截 SSS 降分：勿刷新 lastUpdate 避免衰减时钟被重置而反复弹回满 SSS
                return false;
            }
            rank.setLastUpdte(now);
            rank.addRankPoint(entity, 0L);
            return true;
        }
        if (wasFrozen || heartbeatSync) {
            rank.setRawRankPoint(decayed);
            if (rank.getRawRankPoint() > decayed) {
                return false;
            }
            rank.setLastUpdte(now);
            rank.addRankPoint(entity, 0L);
        }
        return false;
    }

    static void elevateConcentrationToTier(LivingEntity entity, SlashBladeCompat.RankTarget tier, boolean wasFrozen) {
        long now = entity.level().getGameTime();
        entity.getCapability(CapabilityConcentrationRank.RANK_POINT).ifPresent(rank -> {
            long base = readEffectiveConcentrationPoint(rank, now, wasFrozen);
            restoreAndElevateConcentration(rank, entity, now, base, tier);
        });
    }

    static long snapshotConcentrationBase(LivingEntity entity, boolean wasFrozen) {
        long now = entity.level().getGameTime();
        return entity.getCapability(CapabilityConcentrationRank.RANK_POINT)
                .map(rank -> readEffectiveConcentrationPoint(rank, now, wasFrozen))
                .orElse(-1L);
    }

    /**
     * 在拔刀剑 {@code RankPointHandler} 响应 {@code LivingHurtEvent} 扣分之后，恢复基准并按格挡阶位抬升至 SS / SSS（绝不向下覆盖更高评分）。
     */
    static void restoreAndElevateConcentration(LivingEntity entity, long basePoints, SlashBladeCompat.RankTarget tier) {
        if (basePoints < 0L) {
            return;
        }
        long now = entity.level().getGameTime();
        entity.getCapability(CapabilityConcentrationRank.RANK_POINT).ifPresent(rank ->
                restoreAndElevateConcentration(rank, entity, now, basePoints, tier));
    }

    static void restoreAndElevateConcentration(IConcentrationRank rank, LivingEntity entity, long now,
                                               long basePoints, SlashBladeCompat.RankTarget tier) {
        long maxCap = rank.getMaxCapacity();
        long clampedBase = Math.max(0L, Math.min(maxCap, basePoints));
        long target = switch (tier) {
            case SSS -> Math.max(clampedBase, sssTargetPoints(rank));
            case SS -> Math.max(clampedBase, ssTargetPoints(rank));
            case PRESERVE -> clampedBase;
        };
        rank.setRawRankPoint(clampedBase);
        rank.setLastUpdte(now);
        rank.addRankPoint(entity, target - clampedBase);
    }

    /**
     * 客户端每 tick 分级镜像冻结：S 阶及以内与 3 秒 SS/SSS 保鲜期内冻结，超出保鲜期允许自然回落并在 S 止跌。
     */
    static boolean tickClientConcentrationFreeze(Player player, boolean shouldFreeze,
                                                 boolean wasClientFrozen, boolean holdActive) {
        if (!shouldFreeze || player == null) {
            return false;
        }
        IConcentrationRank rank = player.getCapability(CapabilityConcentrationRank.RANK_POINT).orElse(null);
        if (rank == null) {
            return wasClientFrozen;
        }
        return applyClientConcentrationFreeze(rank, player.level().getGameTime(), wasClientFrozen, holdActive);
    }

    static boolean applyClientConcentrationFreeze(IConcentrationRank rank, long now,
                                                  boolean wasClientFrozen, boolean holdActive) {
        long raw = rank.getRawRankPoint();
        if (raw <= 0L) {
            return true;
        }
        long sCeiling = sCeilingPoints(rank);
        long cur = wasClientFrozen ? raw : Math.max(0L, rank.getRankPoint(now));
        if (raw > sCeiling && cur < sCeiling) {
            cur = sCeiling;
        }
        if (holdActive || cur <= sCeiling) {
            if (!wasClientFrozen || rank.getRawRankPoint() != cur) {
                rank.setRawRankPoint(cur);
                if (rank.getRawRankPoint() > cur) {
                    return false;
                }
            }
            rank.setLastUpdte(now);
            return true;
        }
        return false;
    }

    /**
     * 服务端反击 SA 逐帧步进提速（Virtual Tick Stepping）：
     * 每次严格将 {@code lastActionTime} 前移 1 tick 并显式补跑 {@code ComboState.tickAction}，
     * 避免跳帧导致 {@code TimeLineTickAction} 漏触发任何整点斩击，兼容本体与绝大多数附属 SA。
     */
    static boolean advanceCounterSaTick(LivingEntity entity, int extraSteps) {
        if (entity == null || extraSteps <= 0) {
            return false;
        }
        ItemStack stack = entity.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return false;
        }
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (state == null) {
            return false;
        }
        boolean stepped = false;
        for (int i = 0; i < extraSteps; i++) {
            if (isSheathedComboId(state.resolvCurrentComboState(entity), state.getComboRoot())) {
                break;
            }
            state.setLastActionTime(state.getLastActionTime() - 1L);
            AUTHORIZED_COUNTER_CAST.set(true);
            AUTHORIZED_COUNTER_CAST_PLAYER.set(entity.getUUID());
            try {
                ResourceLocation resolved = state.resolvCurrentComboState(entity);
                if (isSheathedComboId(resolved, state.getComboRoot())) {
                    stepped = true;
                    break;
                }
                ComboState combo = ComboStateRegistry.REGISTRY.get().getValue(resolved);
                if (combo == null) {
                    break;
                }
                combo.tickAction(entity);
                stepped = true;
            } finally {
                AUTHORIZED_COUNTER_CAST.set(false);
                AUTHORIZED_COUNTER_CAST_PLAYER.remove();
            }
        }
        return stepped;
    }

    /**
     * 按下左键释放反击 SA：
     * <ul>
     *   <li>{@code perfectSa == true}：释放完美 SA（{@code ArtsType.Jackpot}），免除耀魂与耐久消耗</li>
     *   <li>{@code perfectSa == false}：释放普通 SA（{@code ArtsType.Success}），正常扣除耀魂或耐久</li>
     * </ul>
     */
    static String triggerCounterSlashArt(LivingEntity wearer, boolean perfectSa, @Nullable Entity fallbackTarget) {
        return triggerCounterSlashArt(wearer, perfectSa, fallbackTarget, null);
    }

    record CounterSaResolution(ResourceLocation comboId, boolean usedOwnSa) {
    }

    private static boolean isNoneSlashArt(@Nullable SlashArts arts) {
        if (arts == null) {
            return true;
        }
        try {
            return arts == SlashArtsRegistry.NONE.get();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String triggerCounterSlashArt(LivingEntity wearer, boolean perfectSa, @Nullable Entity fallbackTarget,
                                         @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        ItemStack stack = wearer.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return "";
        }
        AtomicReference<String> triggered = new AtomicReference<>("");
        stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent((ISlashBladeState state) -> {
            boolean canUseOwnSa = canStateUseSlashArts(stack, state);
            SlashArts rawArts = state.getSlashArts();
            boolean hasOwnSa = canUseOwnSa && !isNoneSlashArt(rawArts);

            Entity resolvedTarget;
            if (!(wearer instanceof Player) && fallbackTarget != null && fallbackTarget.isAlive()
                    && fallbackTarget.level() == wearer.level()
                    && wearer.distanceToSqr(fallbackTarget) <= 24.0D * 24.0D) {
                resolvedTarget = fallbackTarget;
            } else {
                resolvedTarget = findBestLookTarget(wearer, 18.0D);
                if (resolvedTarget == null && fallbackTarget != null && fallbackTarget.isAlive()
                        && fallbackTarget.level() == wearer.level()
                        && wearer.distanceToSqr(fallbackTarget) <= 18.0D * 18.0D) {
                    resolvedTarget = fallbackTarget;
                }
            }
            if (resolvedTarget != null) {
                state.setTargetEntityId(resolvedTarget);
                PARRY_HOMING_TARGETS.put(wearer.getUUID(),
                        new HomingContext(resolvedTarget.getId(), wearer.level().getGameTime() + 52L));
            }

            ResourceLocation rapidSlashId = ComboStateRegistry.RAPID_SLASH.getId();
            if (customSaLauncher != null) {
                int savedSwordIntent = perfectSa ? PlaybookRoughBladeBridge.snapshotSwordIntent(wearer) : -1;
                AUTHORIZED_COUNTER_CAST.set(true);
                AUTHORIZED_COUNTER_CAST_PLAYER.set(wearer.getUUID());
                try {
                    String combo = customSaLauncher.apply(wearer, perfectSa);
                    if (combo != null && !combo.isEmpty()) {
                        if (!perfectSa && hasOwnSa && !rapidSlashId.toString().equals(combo)) {
                            consumeNormalSaCost(wearer, stack, state, rawArts);
                        } else if (perfectSa && hasOwnSa && !rapidSlashId.toString().equals(combo)
                                && PlaybookRoughBladeBridge.isPowerModeEnabled()) {
                            markSa20DelayedDriveWindow(wearer.getUUID(), wearer.level().getGameTime());
                        }
                        triggered.set(combo);
                    }
                } finally {
                    if (perfectSa && savedSwordIntent >= 0) {
                        PlaybookRoughBladeBridge.restoreSwordIntentIfDecreased(wearer, savedSwordIntent);
                    }
                    AUTHORIZED_COUNTER_CAST.set(false);
                    AUTHORIZED_COUNTER_CAST_PLAYER.remove();
                }
                return;
            }

            ResourceLocation noneId = ComboStateRegistry.NONE.getId();
            boolean roughBladePowerActive = PlaybookRoughBladeBridge.isPowerModeEnabled();
            if (PlaybookRoughBladeBridge.isAvailable()) {
                // 清理上一次完美反击可能残留的 boost2/boost3，确保精准反击与迅冲斩回退严格回归 SA 1.0
                PlaybookRoughBladeBridge.clearSa20BoostTags(wearer);
            }
            int savedSwordIntent = perfectSa ? PlaybookRoughBladeBridge.snapshotSwordIntent(wearer) : -1;
            try {
                CounterSaResolution resolution = resolveCounterSaCombo(
                        canUseOwnSa, rawArts, wearer, perfectSa, noneId, rapidSlashId);
                ResourceLocation saCombo = resolution.comboId();
                if (saCombo == null || noneId.equals(saCombo)) {
                    return;
                }

                if (!perfectSa && resolution.usedOwnSa() && rawArts != null) {
                    consumeNormalSaCost(wearer, stack, state, rawArts);
                }

                boolean applyRoughBladeSa20 = shouldApplyRoughBladeSa20(roughBladePowerActive, perfectSa, resolution, rawArts);

                AUTHORIZED_COUNTER_CAST.set(true);
                AUTHORIZED_COUNTER_CAST_PLAYER.set(wearer.getUUID());
                try {
                    if (applyRoughBladeSa20) {
                        // 方案 B：在主 SA 释放前写入 boost2/boost3、触发震荡波与深红 2.0 提示并派发 OnCharge2，
                        // 使单次释放的 SA 实体同步继承无锋道 SA 2.0 增幅与变色，不二次重放。
                        markSa20DelayedDriveWindow(wearer.getUUID(), wearer.level().getGameTime());
                        PlaybookRoughBladeBridge.activatePerfectCounterSa20(
                                wearer, state, rawArts, rawArts.getDescription());
                    }
                    state.updateComboSeq(wearer, saCombo);
                    if (wearer instanceof Player) {
                        wearer.swing(InteractionHand.MAIN_HAND, true);
                    }
                    triggered.set(saCombo.toString());
                } finally {
                    AUTHORIZED_COUNTER_CAST.set(false);
                    AUTHORIZED_COUNTER_CAST_PLAYER.remove();
                }
            } finally {
                if (perfectSa && savedSwordIntent >= 0) {
                    PlaybookRoughBladeBridge.restoreSwordIntentIfDecreased(wearer, savedSwordIntent);
                }
            }
        });
        return triggered.get();
    }

    static boolean shouldApplyRoughBladeSa20(boolean roughBladeLoaded,
                                             boolean perfectSa,
                                             @Nullable CounterSaResolution resolution,
                                             @Nullable SlashArts rawArts) {
        return roughBladeLoaded && perfectSa && resolution != null && resolution.usedOwnSa() && rawArts != null;
    }

    static void markSa20DelayedDriveWindow(UUID wearerId, long gameTime) {
        if (wearerId != null) {
            SA_20_DELAYED_DRIVE_ALLOW_UNTIL.put(wearerId, gameTime + SA_20_DELAYED_DRIVE_ALLOW_TICKS);
        }
    }

    static boolean isWithinSa20DelayedDriveWindow(UUID wearerId, long gameTime) {
        Long until = wearerId != null ? SA_20_DELAYED_DRIVE_ALLOW_UNTIL.get(wearerId) : null;
        if (until == null) {
            return false;
        }
        if (gameTime > until) {
            SA_20_DELAYED_DRIVE_ALLOW_UNTIL.remove(wearerId, until);
            return false;
        }
        return true;
    }

    static CounterSaResolution resolveCounterSaCombo(boolean canUseOwnSa,
                                                     @Nullable SlashArts arts,
                                                     LivingEntity wearer,
                                                     boolean perfectSa,
                                                     ResourceLocation noneId,
                                                     ResourceLocation fallbackRapidSlashId) {
        if (!canUseOwnSa || isNoneSlashArt(arts)) {
            return new CounterSaResolution(fallbackRapidSlashId, false);
        }
        ResourceLocation combo;
        if (perfectSa) {
            // 完美格挡反击 SA 免除无锋道（RoughBlade）剑意消耗与剑意不足拦截：
            // 标准 SlashArts#doArts 仅将 Jackpot/Success 分发至 getComboStateJust/getComboState，
            // 直接读取目标 Combo 可完全绕过无锋道 DoSlashAttackMixin#doArts$LS 的扣剑意检查（0 剑意亦可触发）。
            combo = resolveFreePerfectSaCombo(arts, wearer, noneId);
        } else {
            // 精准格挡保留 SlashArts#doArts(Success) 以保留无锋道剑意校验、消耗与剑意不足红字提示；
            // 若剑意不足或返回 NONE，则回退为全拔刀剑通用的迅冲斩（rapid_slash）。
            combo = arts.doArts(SlashArts.ArtsType.Success, wearer);
        }
        if (combo == null || noneId.equals(combo)) {
            return new CounterSaResolution(fallbackRapidSlashId, false);
        }
        return new CounterSaResolution(combo, true);
    }

    private static ResourceLocation resolveFreePerfectSaCombo(@Nullable SlashArts arts, LivingEntity wearer,
                                                              ResourceLocation noneId) {
        if (arts == null) {
            return noneId;
        }
        ResourceLocation combo = arts.getComboStateJust(wearer);
        if (combo == null || noneId.equals(combo)) {
            combo = arts.getComboState(wearer);
        }
        // 仅当第三方拔刀附属覆写了 doArts 且上述标准 getter 未返回有效 Combo 时，才回退调用 doArts
        if ((combo == null || noneId.equals(combo)) && HAS_CUSTOM_DO_ARTS_OVERRIDE.get(arts.getClass())) {
            combo = arts.doArts(SlashArts.ArtsType.Jackpot, wearer);
            if (combo == null || noneId.equals(combo)) {
                combo = arts.doArts(SlashArts.ArtsType.Success, wearer);
            }
        }
        return combo == null ? noneId : combo;
    }

    private static void consumeNormalSaCost(LivingEntity wearer, ItemStack stack, ISlashBladeState state, SlashArts arts) {
        int soulCost = DEFAULT_PROUD_SOUL_COST;
        if (GET_PROUD_SOUL_COST_MH != null) {
            try {
                soulCost = Math.max(0, (int) GET_PROUD_SOUL_COST_MH.invokeExact(arts));
            } catch (Throwable ignored) {
            }
        }
        int currentSoul = state.getProudSoulCount();
        if (soulCost > 0 && currentSoul >= soulCost) {
            state.setProudSoulCount(currentSoul - soulCost);
        } else if (soulCost > 0) {
            stack.hurtAndBreak(1, wearer, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    @Nullable
    private static LivingEntity findBestLookTarget(LivingEntity wearer, double maxRange) {
        Vec3 eye = wearer.getEyePosition();
        Vec3 lookRaw = wearer.getLookAngle();
        double lookLenSq = lookRaw.x * lookRaw.x + lookRaw.y * lookRaw.y + lookRaw.z * lookRaw.z;
        if (lookLenSq < 1.0E-8D) {
            return null;
        }
        double invLook = 1.0D / Math.sqrt(lookLenSq);
        double lx = lookRaw.x * invLook;
        double ly = lookRaw.y * invLook;
        double lz = lookRaw.z * invLook;
        double maxRangeSq = maxRange * maxRange;
        AABB searchBox = wearer.getBoundingBox().inflate(maxRange);
        List<LivingEntity> candidates = wearer.level().getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> e != wearer && e.isAlive() && !e.isSpectator() && e.isPickable() && !e.isAlliedTo(wearer));
        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (int i = 0, n = candidates.size(); i < n; i++) {
            LivingEntity e = candidates.get(i);
            AABB box = e.getBoundingBox();
            double dx = (box.minX + box.maxX) * 0.5D - eye.x;
            double dy = (box.minY + box.maxY) * 0.5D - eye.y;
            double dz = (box.minZ + box.maxZ) * 0.5D - eye.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > maxRangeSq) {
                continue;
            }
            double dist = Math.sqrt(distSq);
            double dot = dist > 1.0E-6D ? (dx * lx + dy * ly + dz * lz) / dist : 1.0D;
            if (dist >= 2.2D && dot <= 0.55D) {
                continue;
            }
            double align = Math.max(0.01D, dot);
            double score = Math.max(0.5D, dist) / (align * align);
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    @Nullable
    private static MethodHandle resolveGetProudSoulCost() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    SlashArts.class, "getProudSoulCost", MethodType.methodType(int.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle resolvePeekCurrentComboStateTicks() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    ISlashBladeState.class,
                    "peekCurrentComboStateTicks",
                    MethodType.methodType(Map.Entry.class, LivingEntity.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Field resolveSchedulerQueueField() {
        try {
            Class<?> cls = Scheduler.class;
            try {
                Field f = cls.getDeclaredField("queue");
                if (TimerQueue.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException ignored) {
            }
            for (Field f : cls.getDeclaredFields()) {
                if (TimerQueue.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static void cancelSuperSaTimers(@Nullable Scheduler scheduler) {
        if (scheduler == null || SCHEDULER_QUEUE_FIELD == null) {
            return;
        }
        try {
            Object raw = SCHEDULER_QUEUE_FIELD.get(scheduler);
            if (raw instanceof TimerQueue<?> queue) {
                queue.remove("sendPartical");
                queue.remove("chargeSuperSA");
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed removing SuperSlashArts timers from Scheduler queue", t);
        }
    }

    @Nullable
    private static MethodHandle resolvePlayPiercingSound() {
        try {
            Class<?> cls = Class.forName("mods.flammpfeil.slashblade.util.AttackManager",
                    false, SlashBladeIaijutsuBridge.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(
                    cls, "playPiercingSoundAction", MethodType.methodType(void.class, LivingEntity.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void playPiercingSound(LivingEntity wearer) {
        if (PLAY_PIERCING_SOUND_MH != null) {
            try {
                PLAY_PIERCING_SOUND_MH.invokeExact(wearer);
                return;
            } catch (Throwable ignored) {
            }
        }
        wearer.level().playSound(null, wearer.getX(), wearer.getY(), wearer.getZ(),
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, 1.35F);
    }

    static void applyClientComboMotion(Entity entity, String comboId, float saSpeedBonus) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        ResourceLocation loc = ResourceLocation.tryParse(comboId);
        if (loc == null || !ComboStateRegistry.REGISTRY.get().containsKey(loc)) {
            return;
        }
        long now = living.level().getGameTime();
        ItemStack stack = living.getMainHandItem();
        boolean alreadyApplied = false;
        if (isSlashBlade(stack)) {
            ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
            if (state != null) {
                if (loc.equals(state.getComboSeq()) && Math.abs(now - state.getLastActionTime()) <= 4L) {
                    alreadyApplied = true;
                } else {
                    state.setComboSeq(loc);
                    state.setLastActionTime(now);
                }
            }
        }
        if (!alreadyApplied) {
            MinecraftForge.EVENT_BUS.post(new BladeMotionEvent(living, loc));
        }
        if (saSpeedBonus > 1.0E-4F) {
            CLIENT_SA_SPEEDS.put(living.getId(), new ClientSaSpeedTracker(Math.min(1.0D, saSpeedBonus)));
        } else {
            CLIENT_SA_SPEEDS.remove(living.getId());
        }
    }

    static void tickClientCounterSaSpeeds(Level level) {
        if (CLIENT_SA_SPEEDS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Integer, ClientSaSpeedTracker>> it = CLIENT_SA_SPEEDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, ClientSaSpeedTracker> entry = it.next();
            ClientSaSpeedTracker tracker = entry.getValue();
            if (--tracker.remainingCapTicks <= 0) {
                it.remove();
                continue;
            }
            Entity entity = level.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                continue;
            }
            ItemStack mainHand = living.getMainHandItem();
            if (!isSlashBlade(mainHand)) {
                it.remove();
                continue;
            }
            boolean sheathed = isBladeCurrentlySheathed(living, mainHand);
            if (sheathed) {
                if (tracker.sawUnsheathed) {
                    it.remove();
                }
                continue;
            }
            tracker.sawUnsheathed = true;
            tracker.accumulator += tracker.speedBonus;
            int extraSteps = Math.min(1, (int) Math.floor(tracker.accumulator + 1.0E-6D));
            if (extraSteps <= 0) {
                continue;
            }
            tracker.accumulator -= extraSteps;
            mainHand.getCapability(ItemSlashBlade.BLADESTATE)
                    .ifPresent(state -> state.setLastActionTime(state.getLastActionTime() - extraSteps));
            stepOptionalPlayerAnimLayer(living);
        }
    }

    static void removeClientSaSpeed(int entityId) {
        if (!CLIENT_SA_SPEEDS.isEmpty()) {
            CLIENT_SA_SPEEDS.remove(entityId);
        }
    }

    static void clearClientSaSpeeds() {
        CLIENT_SA_SPEEDS.clear();
    }

    /**
     * 服务端右键架刀打断正在进行的 SA 或收刀后摇（{@code comboSeq -> NONE}）：
     * <ul>
     *   <li>立即终止当前动作帧与收刀后摇，使架刀姿态可零延迟接管</li>
     *   <li>绝不清空 {@code activeSaBuffTicksRemaining} 与已生成 SA 实体（次元斩/剑气/幻影剑）的快照增伤与必暴标记</li>
     * </ul>
     */
    static boolean interruptComboForGuard(LivingEntity wearer) {
        if (wearer == null) {
            return false;
        }
        ItemStack stack = wearer.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return false;
        }
        resetUserPoseRotationTag(wearer);
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (state == null) {
            return false;
        }
        ResourceLocation current = state.resolvCurrentComboState(wearer);
        if (!isSheathedComboId(current, state.getComboRoot())) {
            state.setComboSeq(ComboStateRegistry.NONE.getId());
            state.setLastActionTime(wearer.level().getGameTime());
            state.setOnClick(false);
            return true;
        }
        return false;
    }

    /**
     * 客户端右键架刀即时打断 SA / 收刀动作：
     * 同步清空客户端连段状态、提速步进跟踪器、{@code UserPoseOverrider} 机身旋转标签与 PlayerAnimator 优先级 0 的拔刀动作层。
     */
    static void interruptClientComboForGuard(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        CLIENT_SA_SPEEDS.remove(living.getId());
        resetUserPoseRotationTag(living);
        ItemStack stack = living.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return;
        }
        ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
        if (state == null) {
            return;
        }
        ResourceLocation current = state.resolvCurrentComboState(living);
        if (!isSheathedComboId(current, state.getComboRoot())) {
            state.setComboSeq(ComboStateRegistry.NONE.getId());
            state.setLastActionTime(living.level().getGameTime());
            state.setOnClick(false);
            // 仅当确实打断了正在执行的拔刀剑连段时才清理 PlayerAnimator 层 0，避免误删其他模组的优先级 0 动画
            stopOptionalPlayerAnimLayer(living);
        }
    }

    private static void resetUserPoseRotationTag(Entity entity) {
        net.minecraft.nbt.CompoundTag tag = EntityPersistentDataPeek.peek(entity);
        if (tag != null && (tag.contains("sb_yrot") || tag.contains("sb_yrot_prev"))) {
            tag.putFloat("sb_yrot_prev", 0.0F);
            tag.putFloat("sb_yrot", 0.0F);
        }
    }

    private static void ensurePlayerAnimHandles() {
        if (playerAnimLookedUp) {
            return;
        }
        playerAnimLookedUp = true;
        try {
            ClassLoader cl = SlashBladeIaijutsuBridge.class.getClassLoader();
            Class<?> acp = Class.forName("net.minecraft.client.player.AbstractClientPlayer", false, cl);
            Class<?> access = Class.forName("dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess", false, cl);
            Class<?> stackCls = Class.forName("dev.kosmx.playerAnim.api.layered.AnimationStack", false, cl);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            playerAnimGetLayerMh = lookup.findStatic(access, "getPlayerAnimLayer", MethodType.methodType(stackCls, acp))
                    .asType(MethodType.methodType(Object.class, Object.class));
            playerAnimIsActiveMh = lookup.findVirtual(stackCls, "isActive", MethodType.methodType(boolean.class))
                    .asType(MethodType.methodType(boolean.class, Object.class));
            playerAnimTickMh = lookup.findVirtual(stackCls, "tick", MethodType.methodType(void.class))
                    .asType(MethodType.methodType(void.class, Object.class));
            playerAnimRemoveLayerMh = lookup.findVirtual(stackCls, "removeLayer", MethodType.methodType(boolean.class, int.class))
                    .asType(MethodType.methodType(boolean.class, Object.class, int.class));
            abstractClientPlayerCls = acp;
        } catch (Throwable ignored) {
            playerAnimGetLayerMh = null;
            playerAnimIsActiveMh = null;
            playerAnimTickMh = null;
            playerAnimRemoveLayerMh = null;
            abstractClientPlayerCls = null;
        }
    }

    private static void stepOptionalPlayerAnimLayer(LivingEntity entity) {
        ensurePlayerAnimHandles();
        if (abstractClientPlayerCls == null || playerAnimGetLayerMh == null
                || playerAnimIsActiveMh == null || playerAnimTickMh == null
                || !abstractClientPlayerCls.isInstance(entity)) {
            return;
        }
        try {
            Object animStack = playerAnimGetLayerMh.invokeExact((Object) entity);
            if (animStack != null && (boolean) playerAnimIsActiveMh.invokeExact(animStack)) {
                playerAnimTickMh.invokeExact(animStack);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void stopOptionalPlayerAnimLayer(LivingEntity entity) {
        ensurePlayerAnimHandles();
        if (abstractClientPlayerCls == null || playerAnimGetLayerMh == null
                || playerAnimRemoveLayerMh == null
                || !abstractClientPlayerCls.isInstance(entity)) {
            return;
        }
        try {
            Object animStack = playerAnimGetLayerMh.invokeExact((Object) entity);
            if (animStack != null) {
                boolean ignoredResult = (boolean) playerAnimRemoveLayerMh.invokeExact(animStack, 0);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isActiveLockoutTarget(LivingEntity user) {
        return user != null
                && !user.level().isClientSide()
                && IaijutsuIroncladState.isEquipped(user.getUUID())
                && isSlashBlade(user.getMainHandItem());
    }

    @SuppressWarnings("unchecked")
    @Nullable
    static Class<? extends Event> findOptionalEventClass(String className) {
        try {
            Class<?> cls = Class.forName(className, false, SlashBladeIaijutsuBridge.class.getClassLoader());
            if (Event.class.isAssignableFrom(cls)) {
                return (Class<? extends Event>) cls;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T extends Event> void addDynamicEventListener(
            IEventBus eventBus, Class<T> eventClass, EventPriority priority, Consumer<Event> consumer) {
        // 直接传递单层 Consumer，消除多余的 consumer::accept 双层嵌套 Lambda 跳转
        eventBus.addListener(priority, false, eventClass, (Consumer) consumer);
    }

    @Nullable
    private static MethodHandle findZeroArgGetter(Class<?> owner, String... candidateNames) {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (String name : candidateNames) {
            try {
                Method method = owner.getMethod(name);
                return lookup.unreflect(method);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    @Nullable
    private static MethodHandle findSingleArgMethod(Class<?> owner, String name, Class<?> paramType) {
        try {
            Method method = owner.getMethod(name, paramType);
            return MethodHandles.publicLookup().unreflect(method);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle safeAsType(@Nullable MethodHandle raw, MethodType targetType) {
        if (raw == null) {
            return null;
        }
        try {
            return raw.asType(targetType);
        } catch (Throwable t) {
            LOGGER.debug("Failed adapting SlashBlade MethodHandle to {}", targetType, t);
            return null;
        }
    }

    private static void registerUpdateListener(IEventBus eventBus) {
        Class<? extends Event> updateCls = findOptionalEventClass(
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$UpdateEvent");
        if (updateCls == null) {
            return;
        }
        MethodHandle isSelectedMh = safeAsType(
                findZeroArgGetter(updateCls, "isSelected"),
                MethodType.methodType(boolean.class, Event.class));
        MethodHandle getEntityMh = safeAsType(
                findZeroArgGetter(updateCls, "getEntity", "getEntityLiving"),
                MethodType.methodType(Object.class, Event.class));
        if (isSelectedMh == null || getEntityMh == null) {
            return;
        }
        addDynamicEventListener(eventBus, updateCls, EventPriority.NORMAL, event -> {
            if (!IaijutsuIroncladState.hasAnyEquipped()) {
                return;
            }
            try {
                if (!(getEntityMh.invokeExact(event) instanceof LivingEntity wearer) || wearer.level().isClientSide()) {
                    return;
                }
                if (!IaijutsuIroncladState.isEquipped(wearer.getUUID())) {
                    return;
                }
                if (!(boolean) isSelectedMh.invokeExact(event)) {
                    return;
                }
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(wearer.getUUID());
                // 仅在服务端已处于冻结态且允许锁定（S 阶及以内或 3 秒 SS/SSS 保鲜期内）时顺延 lastUpdate
                if (data != null && data.isRankFrozen() && data.phase() != IaijutsuIroncladState.Phase.VULNERABLE) {
                    IConcentrationRank rank = wearer.getCapability(CapabilityConcentrationRank.RANK_POINT).orElse(null);
                    if (rank != null && (data.rankHoldTicksRemaining() > 0 || rank.getRawRankPoint() <= sCeilingPoints(rank))) {
                        rank.setLastUpdte(wearer.level().getGameTime());
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("Failed handling SlashBlade UpdateEvent", t);
            }
        });
    }

    private static void registerChargeAndSlashArtListeners(IEventBus eventBus) {
        String[] candidates = {
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$ChargeActionEvent",
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$PerformSlashArtEvent",
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$SlashArtsEvent",
                "mods.flammpfeil.slashblade.event.PerformSlashArtEvent"
        };
        for (String className : candidates) {
            Class<? extends Event> eventCls = findOptionalEventClass(className);
            if (eventCls == null) {
                continue;
            }
            MethodHandle getEntityMh = safeAsType(
                    findZeroArgGetter(eventCls, "getEntityLiving", "getUser", "getEntity"),
                    MethodType.methodType(Object.class, Event.class));
            if (getEntityMh == null) {
                continue;
            }
            MethodHandle setComboStateMh = safeAsType(
                    findSingleArgMethod(eventCls, "setComboState", ResourceLocation.class),
                    MethodType.methodType(void.class, Event.class, ResourceLocation.class));
            addDynamicEventListener(eventBus, eventCls, EventPriority.HIGHEST, event -> {
                if (!IaijutsuIroncladState.hasAnyEquipped()) {
                    return;
                }
                try {
                    if (!(getEntityMh.invokeExact(event) instanceof LivingEntity living)) {
                        return;
                    }
                    if (!isActiveLockoutTarget(living) || AUTHORIZED_COUNTER_CAST.get()) {
                        return;
                    }
                    if (setComboStateMh != null) {
                        setComboStateMh.invokeExact(event, ComboStateRegistry.NONE.getId());
                    }
                    if (event.isCancelable()) {
                        event.setCanceled(true);
                    }
                } catch (Throwable t) {
                    LOGGER.debug("Failed handling SlashBlade charge/slash-art event {}", className, t);
                }
            });
        }
    }

    private static void registerDoSlashListener(IEventBus eventBus) {
        Class<? extends Event> doSlashCls = findOptionalEventClass(
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$DoSlashEvent");
        if (doSlashCls == null) {
            return;
        }
        MethodHandle getUserMh = safeAsType(
                findZeroArgGetter(doSlashCls, "getUser", "getEntityLiving", "getEntity"),
                MethodType.methodType(Object.class, Event.class));
        if (getUserMh == null) {
            return;
        }
        MethodHandle setCriticalMh = safeAsType(
                findSingleArgMethod(doSlashCls, "setCritical", boolean.class),
                MethodType.methodType(void.class, Event.class, boolean.class));
        addDynamicEventListener(eventBus, doSlashCls, EventPriority.HIGHEST, event -> {
            if (!IaijutsuIroncladState.hasAnyEquipped()) {
                return;
            }
            try {
                if (!(getUserMh.invokeExact(event) instanceof LivingEntity rawUser) || rawUser.level().isClientSide()) {
                    return;
                }
                LivingEntity wearer = IaijutsuEventHandler.resolveCanonicalWearer(rawUser);
                if (wearer == null || !IaijutsuIroncladState.isEquipped(wearer.getUUID())
                        || !isSlashBlade(wearer.getMainHandItem())) {
                    return;
                }
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(wearer.getUUID());
                if (!data.isExecutingSaAuthorized() && !AUTHORIZED_COUNTER_CAST.get()) {
                    if (event.isCancelable()) {
                        event.setCanceled(true);
                    }
                    return;
                }
                if (setCriticalMh != null && data.executingSaGrade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
                    setCriticalMh.invokeExact(event, true);
                }
            } catch (Throwable t) {
                LOGGER.debug("Failed handling SlashBlade DoSlashEvent", t);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static void registerInputCommandListeners(IEventBus eventBus) {
        Class<? extends Event> inputCls = findOptionalEventClass(
                "mods.flammpfeil.slashblade.event.handler.InputCommandEvent");
        if (inputCls == null) {
            inputCls = findOptionalEventClass("mods.flammpfeil.slashblade.event.InputCommandEvent");
        }
        if (inputCls == null) {
            return;
        }
        MethodHandle getEntityMh = safeAsType(
                findZeroArgGetter(inputCls, "getEntity"),
                MethodType.methodType(Object.class, Event.class));
        MethodHandle getCurrentMh = safeAsType(
                findZeroArgGetter(inputCls, "getCurrent"),
                MethodType.methodType(Object.class, Event.class));
        if (getEntityMh == null || getCurrentMh == null) {
            return;
        }
        MethodHandle getStateMh = safeAsType(
                findZeroArgGetter(inputCls, "getState"),
                MethodType.methodType(Object.class, Event.class));

        addDynamicEventListener(eventBus, inputCls, EventPriority.HIGHEST, event -> {
            if (!IaijutsuIroncladState.hasAnyEquipped()) {
                return;
            }
            try {
                if (!(getEntityMh.invokeExact(event) instanceof ServerPlayer player) || !isActiveLockoutTarget(player)) {
                    return;
                }
                Object rawCurrent = getCurrentMh.invokeExact(event);
                if (rawCurrent instanceof EnumSet<?> rawSet) {
                    @SuppressWarnings("unchecked")
                    EnumSet<InputCommand> current = (EnumSet<InputCommand>) rawSet;
                    current.remove(InputCommand.L_CLICK);
                    current.remove(InputCommand.L_DOWN);
                    current.remove(InputCommand.R_CLICK);
                    current.remove(InputCommand.R_DOWN);
                    current.remove(InputCommand.M_DOWN);
                }
            } catch (Throwable t) {
                LOGGER.debug("Failed handling SlashBlade InputCommandEvent (pre)", t);
            }
        });

        if (getStateMh != null) {
            addDynamicEventListener(eventBus, inputCls, EventPriority.LOWEST, event -> {
                if (!IaijutsuIroncladState.hasAnyEquipped()) {
                    return;
                }
                try {
                    if (!(getEntityMh.invokeExact(event) instanceof ServerPlayer player) || !isActiveLockoutTarget(player)) {
                        return;
                    }
                    if (getStateMh.invokeExact(event) instanceof IInputState state) {
                        cancelSuperSaTimers(state.getScheduler());
                    }
                } catch (Throwable t) {
                    LOGGER.debug("Failed handling SlashBlade InputCommandEvent (post)", t);
                }
            });
        }
    }

    static boolean isSlashBladeCombatEntity(Entity entity) {
        if (entity == null) {
            return false;
        }
        return COMBAT_ENTITY_CLASS_CACHE.computeIfAbsent(
                entity.getClass(), SlashBladeIaijutsuBridge::computeIsSlashBladeCombatEntity);
    }

    private static boolean computeIsSlashBladeCombatEntity(Class<?> cls) {
        if (IShootable.class.isAssignableFrom(cls)
                || mods.flammpfeil.slashblade.entity.Projectile.class.isAssignableFrom(cls)) {
            return true;
        }
        if (Projectile.class.isAssignableFrom(cls)) {
            String pkg = cls.getPackageName().toLowerCase(Locale.ROOT);
            return pkg.contains("slashblade")
                    || pkg.contains("rough_blade")
                    || pkg.contains("prinegorerouse")
                    || pkg.contains("shizuku")
                    || pkg.startsWith("cn.star.ak.");
        }
        return false;
    }

    @Nullable
    static LivingEntity resolveCombatEntityOwner(Entity entity) {
        if (entity instanceof IShootable shootable && shootable.getShooter() instanceof LivingEntity living) {
            return living;
        }
        if (entity instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity living) {
            return living;
        }
        if (entity instanceof TraceableEntity traceable && traceable.getOwner() instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    private static boolean isEligibleDirectCastSpawn(Entity entity, @Nullable LivingEntity owner) {
        if (owner == null || !isAuthorizedCastFor(owner)) {
            return false;
        }
        if (entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof ExperienceOrb) {
            return false;
        }
        return entity instanceof Projectile || entity instanceof TraceableEntity || entity instanceof IShootable;
    }

    private static boolean tryInheritFromParentJudgementCut(ServerLevel level, EntitySlashEffect slashEffect, LivingEntity owner) {
        if (ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.get() <= 0) {
            return false;
        }
        AABB probe = slashEffect.getBoundingBox().inflate(0.35D);
        List<EntityJudgementCut> parents = level.getEntitiesOfClass(
                EntityJudgementCut.class,
                probe,
                jc -> jc.isAlive()
                        && lookupCounterMeta(jc) != null
                        && (jc.getShooter() == owner
                        || (jc.getShooter() instanceof LivingEntity shooter
                        && IaijutsuEventHandler.resolveCanonicalWearer(shooter) == owner))
        );
        if (parents.isEmpty()) {
            return false;
        }
        CounterSaEntityMeta parentMeta = lookupCounterMeta(parents.get(0));
        if (parentMeta == null) {
            return false;
        }
        putTrackedCounterEntity(slashEffect, new CounterSaEntityMeta(
                parentMeta.multiplier(), parentMeta.perfectCrit(), false, false, counterSaGeneration));
        if (parentMeta.perfectCrit()) {
            slashEffect.setIsCritical(true);
        }
        return true;
    }

    private static void onEntityJoinCanceled(EntityJoinLevelEvent event) {
        if (event.isCanceled() && event.getLevel() instanceof ServerLevel && hasActiveCounterSaEntities()) {
            removeTrackedCounterEntity(event.getEntity());
        }
    }

    /**
     * 判断拔刀剑剑气/幻影剑（含附属覆写 {@code onHitEntity} 的子类，如 {@code EntityDrivePlus}）的基础伤害
     * 是否适合开启原生 {@code setIsCritical(true)}：若为负值、非有限数（NaN/Infinity）或超大数值，
     * 拔刀剑及附属 {@code random.nextInt(Mth.ceil(...) / 2 + 2)} 会因 {@code bound <= 0} 抛异常崩服。
     */
    static boolean isSafeForNativeSummonedSwordCrit(double damage) {
        return Double.isFinite(damage) && damage >= 0.0D && damage < MAX_SAFE_NATIVE_CRIT_DAMAGE;
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.isCanceled() || event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!IaijutsuIroncladState.hasAnyEquipped()
                && ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.get() <= 0
                && !AUTHORIZED_COUNTER_CAST.get()) {
            return;
        }
        Entity entity = event.getEntity();
        LivingEntity rawOwner = resolveCombatEntityOwner(entity);
        LivingEntity owner = IaijutsuEventHandler.resolveCanonicalWearer(rawOwner);
        if (owner == null) {
            return;
        }
        boolean combatEntity = isSlashBladeCombatEntity(entity);
        if (!combatEntity && !isEligibleDirectCastSpawn(entity, owner)) {
            return;
        }

        // 瞬步（Air Trick）锚点剑完全放行，不封锁、不贴反击增伤标签，也绝不接管其弹道制导
        if (entity instanceof EntityAbstractSummonedSword) {
            net.minecraft.nbt.CompoundTag existingTag = EntityPersistentDataPeek.peek(entity);
            if (existingTag != null && existingTag.getBoolean(AIR_TRICK_MARKER_TAG)) {
                return;
            }
        }

        // 次元斩在后续 tick（1~3t）自行派生的暴击子斩击：优先继承母体次元斩的快照倍率与暴击标记，即使增伤窗口已过或佩戴者切槽不断链
        if (ACTIVE_COUNTER_JUDGEMENT_CUT_COUNT.get() > 0
                && entity instanceof EntitySlashEffect slashEffect
                && tryInheritFromParentJudgementCut(level, slashEffect, owner)) {
            return;
        }

        boolean wearingAndHolding = IaijutsuIroncladState.isEquipped(owner.getUUID())
                && isSlashBlade(owner.getMainHandItem());
        if (!wearingAndHolding) {
            return;
        }

        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(owner.getUUID());
        boolean saAuthorized = data.isExecutingSaAuthorized() || isAuthorizedCastFor(owner);
        if (entity instanceof EntityAbstractSummonedSword && !saAuthorized) {
            if (!(entity instanceof EntityDrive && isWithinSa20DelayedDriveWindow(owner.getUUID(), level.getGameTime()))) {
                event.setCanceled(true);
                return;
            }
        }

        if (saAuthorized) {
            double rawMult = data.executingSaMultiplier();
            double mult = rawMult > 1.0001D ? rawMult : 1.0D;
            boolean perfectCrit = data.executingSaGrade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD;
            boolean critFallback = false;
            boolean isJc = entity instanceof EntityJudgementCut;
            if (perfectCrit) {
                if (entity instanceof EntityAbstractSummonedSword summoned) {
                    double baseDmg = summoned.getDamage();
                    if (isSafeForNativeSummonedSwordCrit(baseDmg)) {
                        summoned.setIsCritical(true);
                    } else if (Double.isFinite(baseDmg) && baseDmg > 0.0D) {
                        // 超大基础伤害跳过原生 Mth.ceil + nextInt 暴击分支，改走 1.5x 安全必暴兜底，防止附属覆写子类整型溢出崩溃
                        critFallback = true;
                    }
                    // 负值或 NaN/Infinity 异常伤害不强置暴击，避免未受 Mixin 保护的附属子类触发 nextInt(<= 0) 崩服
                } else if (isJc) {
                    ((EntityJudgementCut) entity).setIsCritical(true);
                } else if (entity instanceof EntitySlashEffect slashEffect) {
                    slashEffect.setIsCritical(true);
                } else {
                    // 附属 SA 实体（如继承 slashblade.entity.Projectile 的自定义剑阵/光束）不支持原生 setIsCritical，结算时补足 1.5x 必暴
                    critFallback = true;
                }
            }
            putTrackedCounterEntity(entity, new CounterSaEntityMeta(mult, perfectCrit, critFallback, isJc, counterSaGeneration));
        }

        if (!(entity instanceof EntityAbstractSummonedSword projectile)) {
            return;
        }
        HomingContext ctx = PARRY_HOMING_TARGETS.get(owner.getUUID());
        if (ctx == null) {
            return;
        }
        if (level.getGameTime() > ctx.expireGameTime()) {
            PARRY_HOMING_TARGETS.remove(owner.getUUID(), ctx);
            return;
        }
        Entity target = level.getEntity(ctx.targetEntityId());
        if (target == null || !target.isAlive()) {
            return;
        }
        steerProjectileToward(projectile, target, 1.0D);
        TRACKED_PROJECTILES.add(new TrackedProjectile(level, projectile.getId(), target.getId(), level.getGameTime() + 45L));
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || TRACKED_PROJECTILES.isEmpty()) {
            return;
        }
        Iterator<TrackedProjectile> it = TRACKED_PROJECTILES.iterator();
        while (it.hasNext()) {
            TrackedProjectile tp = it.next();
            long now = tp.level().getGameTime();
            if (now > tp.expireGameTime()) {
                it.remove();
                continue;
            }
            Entity projEntity = tp.level().getEntity(tp.projectileId());
            Entity target = tp.level().getEntity(tp.targetEntityId());
            if (!(projEntity instanceof EntityAbstractSummonedSword proj) || !proj.isAlive()
                    || target == null || !target.isAlive()) {
                it.remove();
                continue;
            }
            steerProjectileToward(proj, target, 0.40D);
        }
    }

    private static void steerProjectileToward(EntityAbstractSummonedSword projectile, Entity target, double blend) {
        Vec3 toTarget = target.getBoundingBox().getCenter().subtract(projectile.position());
        double dist = toTarget.length();
        if (dist < 1.0E-3D) {
            return;
        }
        Vec3 desiredDir = toTarget.scale(1.0D / dist);
        Vec3 curVel = projectile.getDeltaMovement();
        double speed = Math.max(0.90D, curVel.length());
        Vec3 curDir = curVel.lengthSqr() > 1.0E-4D ? curVel.normalize() : desiredDir;
        Vec3 steered = curDir.scale(1.0D - blend).add(desiredDir.scale(blend));
        if (steered.lengthSqr() > 1.0E-5D) {
            Vec3 norm = steered.normalize();
            projectile.shoot(norm.x, norm.y, norm.z, (float) speed, 0.0F);
        }
    }
}
