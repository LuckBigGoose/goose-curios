package com.luckgoose.goosecurios.compat.slashblade;

import com.mojang.logging.LogUtils;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.inputstate.IInputState;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import mods.flammpfeil.slashblade.entity.IShootable;
import mods.flammpfeil.slashblade.event.BladeMotionEvent;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.item.SwordType;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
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
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 拔刀剑：重锋（SlashBlade: Resharped）跨版本隔离桥接类。
 * <ul>
 *   <li>彻底封锁主动挥砍、右键连段、蓄力 SA、疾跑超 SA 与主动幻影剑</li>
 *   <li>完整保留 {@code SlayerStyleArts} 瞬步位移体系</li>
 *   <li>格挡成功后按下左键触发完美 SA（免消耗且必暴）或普通 SA（正常消耗）</li>
 * </ul>
 */
final class SlashBladeIaijutsuBridge {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String AIR_TRICK_MARKER_TAG = "doForceHit";
    private static final String COUNTER_SA_MULT_TAG = "goose_curios_iaijutsu_sa_mult";
    private static final String COUNTER_SA_CRIT_TAG = "goose_curios_iaijutsu_sa_crit";
    private static final int DEFAULT_PROUD_SOUL_COST = 20;

    private record HomingContext(int targetEntityId, long expireGameTime) {
    }

    private record TrackedProjectile(ServerLevel level, int projectileId, int targetEntityId, long expireGameTime) {
    }

    private static final ThreadLocal<Boolean> AUTHORIZED_COUNTER_CAST = ThreadLocal.withInitial(() -> false);
    private static final Map<UUID, HomingContext> PARRY_HOMING_TARGETS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<TrackedProjectile> TRACKED_PROJECTILES = new ConcurrentLinkedQueue<>();
    @Nullable
    private static final MethodHandle PLAY_PIERCING_SOUND_MH = resolvePlayPiercingSound();
    @Nullable
    private static final MethodHandle GET_PROUD_SOUL_COST_MH = resolveGetProudSoulCost();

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
        eventBus.addListener(EventPriority.HIGH, false,
                EntityJoinLevelEvent.class, SlashBladeIaijutsuBridge::onEntityJoinLevel);
        eventBus.addListener(EventPriority.NORMAL, false,
                TickEvent.ServerTickEvent.class, SlashBladeIaijutsuBridge::onServerTick);
    }

    static boolean isSlashBlade(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof ItemSlashBlade;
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
        return stack.getCapability(ItemSlashBlade.BLADESTATE).map(state -> {
            ResourceLocation resolved = state.resolvCurrentComboState(entity);
            return resolved == null
                    || ComboStateRegistry.NONE.getId().equals(resolved)
                    || ComboStateRegistry.STANDBY.getId().equals(resolved);
        }).orElse(true);
    }

    static boolean isBladeOnClick(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return false;
        }
        return stack.getCapability(ItemSlashBlade.BLADESTATE)
                .map(ISlashBladeState::onClick)
                .orElse(false);
    }

    /**
     * 严格判定本次伤害是否为【拔刀剑 SA 近战结算】（杜绝荆棘、铁魔法、副手、其他饰品触发伤等蹭吃反击倍率）。
     * 拔刀剑所有近战斩击（含 SakuraEnd / CircleSlash / VoidSlash / Piercing / 次元斩子斩击）均经由
     * {@code AttackManager.doMeleeAttack} 在 {@code state.onClick() == true} 临界区内触发 {@code PLAYER_ATTACK}。
     */
    static boolean isAuthorizedSlashBladeMeleeSource(ServerPlayer attacker, DamageSource source) {
        if (attacker == null || source == null || !isSlashBlade(attacker.getMainHandItem())) {
            return false;
        }
        Entity direct = source.getDirectEntity();
        if (direct == attacker && source.is(DamageTypes.PLAYER_ATTACK) && isBladeOnClick(attacker)) {
            return true;
        }
        return source.typeHolder().unwrapKey()
                .map(k -> k.location().getNamespace().startsWith("slashblade"))
                .orElse(false);
    }

    /**
     * 读取反击 SA 生成实体（次元斩、剑气 Drive/WaveEdge、幻影剑及附属 SA 投射物）自带的独立快照倍率；
     * 即使投射物飞行超 50t 或玩家切槽/续防，仍能完整覆盖整个 SA 生命周期，且绝不污染瞬步锚点剑或其他攻击。
     */
    static double getCounterSaEntityMultiplier(DamageSource source) {
        if (source == null) {
            return 1.0D;
        }
        Entity direct = source.getDirectEntity();
        if (direct == null || direct.getPersistentData().getBoolean(AIR_TRICK_MARKER_TAG)) {
            return 1.0D;
        }
        if (direct.getPersistentData().contains(COUNTER_SA_MULT_TAG)) {
            double mult = direct.getPersistentData().getDouble(COUNTER_SA_MULT_TAG);
            return mult > 1.0001D ? mult : 1.0D;
        }
        return 1.0D;
    }

    static void clearPlayer(UUID uuid) {
        if (uuid != null) {
            PARRY_HOMING_TARGETS.remove(uuid);
        }
    }

    static void clearAll() {
        PARRY_HOMING_TARGETS.clear();
        TRACKED_PROJECTILES.clear();
    }

    static void freezeConcentrationDecay(ServerPlayer player) {
        long now = player.level().getGameTime();
        player.getCapability(CapabilityConcentrationRank.RANK_POINT).ifPresent(rank -> rank.setLastUpdte(now));
    }

    static void grantConcentrationPoints(ServerPlayer player, int points) {
        if (points <= 0) {
            return;
        }
        long now = player.level().getGameTime();
        player.getCapability(CapabilityConcentrationRank.RANK_POINT).ifPresent(rank -> {
            if (rank.getRawRankPoint() >= rank.getMaxCapacity()) {
                rank.setLastUpdte(now);
            } else {
                rank.addRankPoint(player, points);
            }
        });
    }

    /**
     * 按下左键释放反击 SA：
     * <ul>
     *   <li>{@code perfectSa == true}：释放完美 SA（{@code ArtsType.Jackpot}），免除耀魂与耐久消耗</li>
     *   <li>{@code perfectSa == false}：释放普通 SA（{@code ArtsType.Success}），正常扣除耀魂或耐久</li>
     * </ul>
     */
    static String triggerCounterSlashArt(ServerPlayer player, boolean perfectSa, @Nullable Entity fallbackTarget) {
        ItemStack stack = player.getMainHandItem();
        if (!isSlashBlade(stack)) {
            return "";
        }
        AtomicReference<String> triggered = new AtomicReference<>("");
        stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent((ISlashBladeState state) -> {
            if (!canStateUseSlashArts(stack, state)) {
                return;
            }
            SlashArts arts = state.getSlashArts();
            if (arts == null || arts == SlashArtsRegistry.NONE.get()) {
                arts = SlashArtsRegistry.JUDGEMENT_CUT.get();
            }

            ResourceLocation noneId = ComboStateRegistry.NONE.getId();
            ResourceLocation saCombo = resolveCounterSaCombo(arts, player, perfectSa, noneId);
            if (saCombo == null || noneId.equals(saCombo)) {
                return;
            }

            if (!perfectSa) {
                consumeNormalSaCost(player, stack, state, arts);
                if (state.isBroken()) {
                    return;
                }
            }

            Entity resolvedTarget = findBestLookTarget(player, 18.0D);
            if (resolvedTarget == null && fallbackTarget != null && fallbackTarget.isAlive()
                    && fallbackTarget.level() == player.level()
                    && player.distanceToSqr(fallbackTarget) <= 18.0D * 18.0D) {
                resolvedTarget = fallbackTarget;
            }
            if (resolvedTarget != null) {
                state.setTargetEntityId(resolvedTarget);
                PARRY_HOMING_TARGETS.put(player.getUUID(),
                        new HomingContext(resolvedTarget.getId(), player.level().getGameTime() + 52L));
            }

            AUTHORIZED_COUNTER_CAST.set(true);
            try {
                state.updateComboSeq(player, saCombo);
                player.swing(InteractionHand.MAIN_HAND, true);
                triggered.set(saCombo.toString());
            } finally {
                AUTHORIZED_COUNTER_CAST.set(false);
            }
        });
        return triggered.get();
    }

    private static ResourceLocation resolveCounterSaCombo(SlashArts arts, ServerPlayer player,
                                                          boolean perfectSa, ResourceLocation noneId) {
        ResourceLocation combo;
        if (perfectSa) {
            combo = arts.doArts(SlashArts.ArtsType.Jackpot, player);
            if (combo == null || noneId.equals(combo)) {
                combo = arts.doArts(SlashArts.ArtsType.Success, player);
            }
            if (combo == null || noneId.equals(combo)) {
                combo = SlashArtsRegistry.JUDGEMENT_CUT.get().doArts(SlashArts.ArtsType.Jackpot, player);
            }
        } else {
            combo = arts.doArts(SlashArts.ArtsType.Success, player);
            if (combo == null || noneId.equals(combo)) {
                combo = SlashArtsRegistry.JUDGEMENT_CUT.get().doArts(SlashArts.ArtsType.Success, player);
            }
        }
        return combo == null ? noneId : combo;
    }

    private static void consumeNormalSaCost(ServerPlayer player, ItemStack stack, ISlashBladeState state, SlashArts arts) {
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
            stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    @Nullable
    private static LivingEntity findBestLookTarget(ServerPlayer player, double maxRange) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        AABB searchBox = player.getBoundingBox().inflate(maxRange);
        List<LivingEntity> candidates = player.level().getEntitiesOfClass(LivingEntity.class, searchBox,
                e -> e != player && e.isAlive() && !e.isSpectator() && e.isPickable() && !e.isAlliedTo(player));
        return candidates.stream()
                .filter(e -> {
                    Vec3 dir = e.getBoundingBox().getCenter().subtract(eye);
                    double dist = dir.length();
                    return dist <= maxRange && (dist < 2.2D || dir.normalize().dot(look) > 0.55D);
                })
                .min(Comparator.comparingDouble(e -> {
                    Vec3 dir = e.getBoundingBox().getCenter().subtract(eye);
                    double dist = Math.max(0.5D, dir.length());
                    double align = Math.max(0.01D, dir.normalize().dot(look));
                    return dist / (align * align);
                }))
                .orElse(null);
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

    static void playPiercingSound(ServerPlayer player) {
        if (PLAY_PIERCING_SOUND_MH != null) {
            try {
                PLAY_PIERCING_SOUND_MH.invokeExact((LivingEntity) player);
                return;
            } catch (Throwable ignored) {
            }
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.9F, 1.35F);
    }

    static void applyClientComboMotion(Entity entity, String comboId) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        ResourceLocation loc = ResourceLocation.tryParse(comboId);
        if (loc == null || !ComboStateRegistry.REGISTRY.get().containsKey(loc)) {
            return;
        }
        long now = living.level().getGameTime();
        ItemStack stack = living.getMainHandItem();
        if (isSlashBlade(stack)) {
            stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent(state -> {
                if (loc.equals(state.getComboSeq()) && Math.abs(now - state.getLastActionTime()) <= 4L) {
                    return;
                }
                state.setComboSeq(loc);
                state.setLastActionTime(now);
            });
        }
        MinecraftForge.EVENT_BUS.post(new BladeMotionEvent(living, loc));
    }

    private static boolean isActiveLockoutTarget(LivingEntity user) {
        return user instanceof ServerPlayer player
                && IaijutsuIroncladState.isEquipped(player.getUUID())
                && isSlashBlade(player.getMainHandItem());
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

    private static <T extends Event> void addDynamicEventListener(
            IEventBus eventBus, Class<T> eventClass, EventPriority priority, Consumer<Event> consumer) {
        eventBus.addListener(priority, false, eventClass, consumer::accept);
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

    private static void registerUpdateListener(IEventBus eventBus) {
        Class<? extends Event> updateCls = findOptionalEventClass(
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$UpdateEvent");
        if (updateCls == null) {
            return;
        }
        MethodHandle isSelectedMh = findZeroArgGetter(updateCls, "isSelected");
        MethodHandle getEntityMh = findZeroArgGetter(updateCls, "getEntity", "getEntityLiving");
        if (isSelectedMh == null || getEntityMh == null) {
            return;
        }
        addDynamicEventListener(eventBus, updateCls, EventPriority.NORMAL, event -> {
            try {
                boolean selected = (boolean) isSelectedMh.invoke(event);
                if (!selected || !(getEntityMh.invoke(event) instanceof ServerPlayer player)) {
                    return;
                }
                if (!IaijutsuIroncladState.isEquipped(player.getUUID())) {
                    return;
                }
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(player.getUUID());
                // 纳刀/架刀/反击窗口期间均冻结评分衰减，避免等待敌方出招或续防时掉评；仅破防失衡期间允许衰减
                if (data.phase() != IaijutsuIroncladState.Phase.VULNERABLE) {
                    freezeConcentrationDecay(player);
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
            MethodHandle getEntityMh = findZeroArgGetter(eventCls, "getEntityLiving", "getUser", "getEntity");
            if (getEntityMh == null) {
                continue;
            }
            MethodHandle setComboStateMh = findSingleArgMethod(eventCls, "setComboState", ResourceLocation.class);
            addDynamicEventListener(eventBus, eventCls, EventPriority.HIGHEST, event -> {
                try {
                    if (!(getEntityMh.invoke(event) instanceof LivingEntity living)) {
                        return;
                    }
                    if (!isActiveLockoutTarget(living) || AUTHORIZED_COUNTER_CAST.get()) {
                        return;
                    }
                    if (setComboStateMh != null) {
                        setComboStateMh.invoke(event, ComboStateRegistry.NONE.getId());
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
        MethodHandle getUserMh = findZeroArgGetter(doSlashCls, "getUser", "getEntityLiving", "getEntity");
        MethodHandle setCriticalMh = findSingleArgMethod(doSlashCls, "setCritical", boolean.class);
        if (getUserMh == null) {
            return;
        }
        addDynamicEventListener(eventBus, doSlashCls, EventPriority.HIGHEST, event -> {
            try {
                if (!(getUserMh.invoke(event) instanceof ServerPlayer player) || player.level().isClientSide()) {
                    return;
                }
                if (!IaijutsuIroncladState.isEquipped(player.getUUID()) || !isSlashBlade(player.getMainHandItem())) {
                    return;
                }
                IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(player.getUUID());
                if (!data.isExecutingSaAuthorized() && !AUTHORIZED_COUNTER_CAST.get()) {
                    if (event.isCancelable()) {
                        event.setCanceled(true);
                    }
                    return;
                }
                if (setCriticalMh != null && data.executingSaGrade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
                    setCriticalMh.invoke(event, true);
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
        MethodHandle getEntityMh = findZeroArgGetter(inputCls, "getEntity");
        MethodHandle getCurrentMh = findZeroArgGetter(inputCls, "getCurrent");
        MethodHandle getStateMh = findZeroArgGetter(inputCls, "getState");
        if (getEntityMh == null || getCurrentMh == null) {
            return;
        }

        addDynamicEventListener(eventBus, inputCls, EventPriority.HIGHEST, event -> {
            try {
                if (!(getEntityMh.invoke(event) instanceof ServerPlayer player) || !isActiveLockoutTarget(player)) {
                    return;
                }
                EnumSet<InputCommand> current = (EnumSet<InputCommand>) getCurrentMh.invoke(event);
                if (current != null) {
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
                try {
                    if (!(getEntityMh.invoke(event) instanceof ServerPlayer player) || !isActiveLockoutTarget(player)) {
                        return;
                    }
                    if (getStateMh.invoke(event) instanceof IInputState state) {
                        long farFuture = player.level().getGameTime() + 100000L;
                        state.getScheduler().schedule("sendPartical", farFuture, (e, q, t) -> {});
                        state.getScheduler().schedule("chargeSuperSA", farFuture, (e, q, t) -> {});
                    }
                } catch (Throwable t) {
                    LOGGER.debug("Failed handling SlashBlade InputCommandEvent (post)", t);
                }
            });
        }
    }

    private static boolean isSlashBladeCombatEntity(Entity entity) {
        if (entity instanceof IShootable) {
            return true;
        }
        return entity instanceof Projectile && entity.getClass().getPackageName().contains("slashblade");
    }

    @Nullable
    private static ServerPlayer resolveCombatEntityOwner(Entity entity) {
        if (entity instanceof IShootable shootable && shootable.getShooter() instanceof ServerPlayer player) {
            return player;
        }
        if (entity instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer player) {
            return player;
        }
        return null;
    }

    private static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity entity = event.getEntity();
        if (!isSlashBladeCombatEntity(entity)) {
            return;
        }
        ServerPlayer player = resolveCombatEntityOwner(entity);
        if (player == null) {
            return;
        }

        // 瞬步（Air Trick）锚点剑完全放行，不封锁、不贴反击增伤标签，也绝不接管其弹道制导
        boolean isAirTrickAnchor = entity instanceof EntityAbstractSummonedSword
                && entity.getPersistentData().getBoolean(AIR_TRICK_MARKER_TAG);
        if (isAirTrickAnchor) {
            return;
        }

        boolean wearingAndHolding = IaijutsuIroncladState.isEquipped(player.getUUID())
                && isSlashBlade(player.getMainHandItem());
        if (!wearingAndHolding) {
            return;
        }

        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(player.getUUID());
        boolean saAuthorized = data.isExecutingSaAuthorized() || AUTHORIZED_COUNTER_CAST.get();
        if (entity instanceof EntityAbstractSummonedSword && !saAuthorized) {
            event.setCanceled(true);
            return;
        }

        if (saAuthorized) {
            double mult = data.executingSaMultiplier();
            if (mult > 1.0001D) {
                entity.getPersistentData().putDouble(COUNTER_SA_MULT_TAG, mult);
            }
            if (data.executingSaGrade() == IaijutsuIroncladState.GuardGrade.PERFECT_GUARD) {
                entity.getPersistentData().putBoolean(COUNTER_SA_CRIT_TAG, true);
                if (entity instanceof EntityAbstractSummonedSword summoned) {
                    summoned.setIsCritical(true);
                } else if (entity instanceof EntityJudgementCut judgementCut) {
                    judgementCut.setIsCritical(true);
                } else if (entity instanceof EntitySlashEffect slashEffect) {
                    slashEffect.setIsCritical(true);
                }
            }
        }

        if (!(entity instanceof EntityAbstractSummonedSword projectile)) {
            return;
        }
        HomingContext ctx = PARRY_HOMING_TARGETS.get(player.getUUID());
        if (ctx == null) {
            return;
        }
        if (level.getGameTime() > ctx.expireGameTime()) {
            PARRY_HOMING_TARGETS.remove(player.getUUID(), ctx);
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
