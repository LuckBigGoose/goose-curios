package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.mixin.IaijutsuServerPlayerAccessor;
import com.luckgoose.goosecurios.mixin.LivingEntityPenetrationAccessor;
import com.luckgoose.goosecurios.mixin.MobEffectInstanceHiddenAccessor;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * 寸鞘·明镜见切——反击 SA 分层穿透协调器。
 * <ul>
 *   <li>方案 A 分级：默认仅完美格挡（{@link GuardGrade#PERFECT_GUARD}）反击 SA 触发穿透，精准格挡（{@link GuardGrade#PRECISE_GUARD}）默认不穿透（可通过配置开启基础防卡死保护或升级为完整穿透）</li>
 *   <li>常驻星灵之力保护：默认模式 {@link ResistanceBypassMode#TEMPORARY_ONLY} 沿原版 {@code MobEffectInstance.hiddenEffect} 链表仅剥离临时/战斗触发型抗性
 *       （复仇暴君 226 级、杰克 256 级、迷离之眼小怪盾、墨污灵魂形态、巫王、溺亡者等），100% 保留底层常驻星灵之力与星裂抵消门槛，绝不跳级刷 Boss</li>
 *   <li>常驻纯化抗性（{@code enigmaticaddons:pure_resistance}）与树皮（{@code irons_spellbooks:oakskin}）默认关闭不穿透，保留独立配置项按需开启</li>
 *   <li>高危目标安全边界：严禁穿透创造/旁观玩家、假人木桩与配置黑名单（默认含灾厄魔咒高危崩服 Boss）</li>
 * </ul>
 */
public final class IaijutsuPenetrationHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ResourceLocation EEEAB_GENERAL_UNRESISTANT_ID = new ResourceLocation("eeeabsmobs", "general_unresistant_to");
    private static final ResourceLocation EEEAB_MAGIC_UNRESISTANT_ID = new ResourceLocation("eeeabsmobs", "magic_unresistant_to");
    private static final ResourceLocation GOETY_APOSTLE_ID = new ResourceLocation("goety", "apostle");
    private static final ResourceLocation REVELATIONFIX_APOSTLE_SERVANT_ID = new ResourceLocation("revelationfix", "apostle_servant");
    private static final String GOETY_APOSTLE_CLASS = "com.Polarice3.Goety.common.entities.boss.Apostle";
    private static final ResourceLocation PURE_RESISTANCE_EFFECT_ID = new ResourceLocation("enigmaticaddons", "pure_resistance");
    private static final ResourceLocation OAKSKIN_EFFECT_ID = new ResourceLocation("irons_spellbooks", "oakskin");
    private static final float RESIDUAL_LOSS_TOLERANCE = 0.25F;
    private static final float PRECISE_ELEMENTAL_MIN_FACTOR = 0.25F;

    public enum ResistanceBypassMode {
        TEMPORARY_ONLY,
        ALL,
        NONE;

        public static ResistanceBypassMode parse(@Nullable String raw) {
            if (raw == null || raw.isBlank()) {
                return TEMPORARY_ONLY;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "ALL" -> ALL;
                case "NONE" -> NONE;
                default -> TEMPORARY_ONLY;
            };
        }
    }

    public record PenetrationPolicy(
            boolean enabled,
            boolean preciseCounterPenetrationEnabled,
            boolean preciseCounterFullPenetration,
            ResistanceBypassMode resistanceBypassMode,
            int temporaryResistanceMaxDurationTicks,
            int extremeResistanceAmplifierThreshold,
            boolean bypassInvulnerability,
            boolean bypassHardDamageCaps,
            boolean bypassChampionAffixes,
            boolean immuneToCounterReflection,
            boolean preventElementalCombatHealing,
            boolean bypassPureResistance,
            boolean bypassOakskin,
            boolean respectPhaseHealthLock,
            List<String> penetrationBlacklist,
            List<String> forceBypassResistanceEntities,
            List<String> preserveResistanceEntities
    ) {
        public static PenetrationPolicy defaults() {
            return new PenetrationPolicy(
                    true,
                    false,
                    false,
                    ResistanceBypassMode.TEMPORARY_ONLY,
                    600,
                    20,
                    true,
                    true,
                    true,
                    true,
                    true,
                    false,
                    false,
                    true,
                    IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST,
                    List.of(),
                    List.of()
            );
        }

        public static PenetrationPolicy fromConfig() {
            PenetrationPolicy override = testPolicyOverride;
            if (override != null) {
                return override;
            }
            PenetrationPolicy cached = cachedPolicy;
            if (cached != null) {
                return cached;
            }
            PenetrationPolicy loaded = new PenetrationPolicy(
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.COUNTER_PENETRATION_ENABLED, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.PRECISE_COUNTER_PENETRATION_ENABLED, false),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.PRECISE_COUNTER_FULL_PENETRATION, false),
                    ResistanceBypassMode.parse(IaijutsuIroncladConfig.safeGetString(
                            IaijutsuIroncladConfig.RESISTANCE_BYPASS_MODE, "TEMPORARY_ONLY")),
                    IaijutsuIroncladConfig.safeGetInt(IaijutsuIroncladConfig.TEMPORARY_RESISTANCE_MAX_DURATION_TICKS, 600),
                    IaijutsuIroncladConfig.safeGetInt(IaijutsuIroncladConfig.EXTREME_RESISTANCE_AMPLIFIER_THRESHOLD, 20),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.BYPASS_INVULNERABILITY, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.BYPASS_HARD_DAMAGE_CAPS, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.BYPASS_CHAMPION_AFFIXES, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.IMMUNE_TO_COUNTER_REFLECTION, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.PREVENT_ELEMENTAL_COMBAT_HEALING, true),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.BYPASS_PURE_RESISTANCE, false),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.BYPASS_OAKSKIN, false),
                    IaijutsuIroncladConfig.safeGetBool(IaijutsuIroncladConfig.RESPECT_PHASE_HEALTH_LOCK, true),
                    IaijutsuIroncladConfig.safeGetStringList(
                            IaijutsuIroncladConfig.PENETRATION_BLACKLIST, IaijutsuIroncladConfig.DEFAULT_PENETRATION_BLACKLIST),
                    IaijutsuIroncladConfig.safeGetStringList(
                            IaijutsuIroncladConfig.FORCE_BYPASS_RESISTANCE_ENTITIES, List.of()),
                    IaijutsuIroncladConfig.safeGetStringList(
                            IaijutsuIroncladConfig.PRESERVE_RESISTANCE_ENTITIES, List.of())
            );
            if (IaijutsuIroncladConfig.SPEC.isLoaded()) {
                cachedPenetrationBlacklistSet = IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(loaded.penetrationBlacklist());
                cachedForceBypassSet = IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(loaded.forceBypassResistanceEntities());
                cachedPreserveResistanceSet = IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(loaded.preserveResistanceEntities());
                cachedPolicy = loaded;
            }
            return loaded;
        }

        public boolean isActiveFor(GuardGrade grade) {
            if (!enabled) {
                return false;
            }
            return grade == GuardGrade.PERFECT_GUARD
                    || (grade == GuardGrade.PRECISE_GUARD && preciseCounterPenetrationEnabled);
        }

        public boolean isFullTier(GuardGrade grade) {
            if (!enabled) {
                return false;
            }
            return grade == GuardGrade.PERFECT_GUARD
                    || (grade == GuardGrade.PRECISE_GUARD
                        && preciseCounterPenetrationEnabled
                        && preciseCounterFullPenetration);
        }
    }

    static final class HurtFrame {
        final LivingEntity target;
        final DamageSource source;
        final GuardGrade grade;
        final PenetrationPolicy policy;
        final boolean fullTier;
        final boolean targetProtected;
        final boolean isGoetyApostle;
        final boolean ownedByDispatch;
        final float rawInputAmount;
        final float preHurtHealth;
        final float preHurtAbsorption;

        boolean reachedLivingHurt;
        boolean reachedActuallyHurt;
        int reentrantDepth;
        boolean postLivingDamageCaptured;
        float postLivingDamageAmount;
        float preSetHealth;
        boolean inFallbackApply;
        boolean residualApplied;

        boolean pureResistanceHidden;
        @Nullable MobEffect pureResistanceEffectKey;
        @Nullable MobEffectInstance stashedPureResistance;

        boolean oakskinHidden;
        @Nullable MobEffect oakskinEffectKey;
        @Nullable MobEffectInstance stashedOakskin;

        HurtFrame(LivingEntity target, DamageSource source, GuardGrade grade, PenetrationPolicy policy,
                  boolean ownedByDispatch, float rawInputAmount) {
            this.target = target;
            this.source = source;
            this.grade = grade;
            this.policy = policy;
            this.fullTier = policy.isFullTier(grade);
            this.targetProtected = isTargetProtected(target, source, policy);
            this.isGoetyApostle = isGoetyApostleEntity(target);
            this.ownedByDispatch = ownedByDispatch;
            this.rawInputAmount = rawInputAmount;
            this.preHurtHealth = target.getHealth();
            this.preHurtAbsorption = target.getAbsorptionAmount();
            this.preSetHealth = this.preHurtHealth;
        }
    }

    private static final class MagicAbsorbSwap {
        final LivingEntity entity;
        @Nullable final MobEffectInstance original;

        MagicAbsorbSwap(LivingEntity entity, @Nullable MobEffectInstance original) {
            this.entity = entity;
            this.original = original;
        }
    }

    private static final class PlayerAttackFrame {
        final ServerPlayer attacker;
        @Nullable final Entity rawTarget;
        @Nullable final LivingEntity target;
        @Nullable final GuardGrade grade;
        @Nullable final PenetrationPolicy policy;
        final boolean active;
        final boolean fullTier;
        final boolean targetProtected;
        final float preHealth;
        boolean sawCounterHurt;

        PlayerAttackFrame(ServerPlayer attacker, @Nullable Entity rawTarget, LivingEntity target,
                          @Nullable Entity canonicalAttacker, GuardGrade grade, PenetrationPolicy policy) {
            this.attacker = attacker;
            this.rawTarget = rawTarget;
            this.target = target;
            this.grade = grade;
            this.policy = policy;
            this.active = true;
            this.fullTier = policy.isFullTier(grade);
            this.targetProtected = isTargetProtectedForAttacker(target, canonicalAttacker != null ? canonicalAttacker : attacker, policy);
            this.preHealth = target.getHealth();
        }

        PlayerAttackFrame(ServerPlayer attacker, @Nullable Entity rawTarget) {
            this.attacker = attacker;
            this.rawTarget = rawTarget;
            this.target = null;
            this.grade = null;
            this.policy = null;
            this.active = false;
            this.fullTier = false;
            this.targetProtected = true;
            this.preHealth = 0.0F;
        }
    }

    private record ProtectedPlayerFrame(Player player, boolean protectedHurt) {
    }

    private record ApostleInvulFrame(
            LivingEntity apostle,
            boolean bypassed,
            int savedModdedInvul,
            int savedObsidianInvul) {
    }

    private static final class ThreadContext {
        final ArrayDeque<HurtFrame> activeFrames = new ArrayDeque<>(4);
        final ArrayDeque<MagicAbsorbSwap> magicSwaps = new ArrayDeque<>(4);
        final ArrayDeque<PlayerAttackFrame> playerAttackFrames = new ArrayDeque<>(2);
        final ArrayDeque<ProtectedPlayerFrame> protectedPlayerHurtStack = new ArrayDeque<>(2);
        final ArrayDeque<ApostleInvulFrame> apostleHurtInvulStack = new ArrayDeque<>(2);
        final ArrayDeque<ApostleInvulFrame> apostleActuallyHurtInvulStack = new ArrayDeque<>(2);
        int totemCheckDepth;
    }

    private static final ThreadLocal<ThreadContext> CONTEXT = ThreadLocal.withInitial(ThreadContext::new);

    /** 全局活跃帧计数：所有全局热路径 Mixin 首行以 1 次无锁原子整型读取实现 O(1) 零分配短路，跨线程增减原子安全。 */
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_HURT_FRAME_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_MAGIC_SWAP_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_PLAYER_ATTACK_FRAME_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_PROTECTED_PLAYER_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_APOSTLE_FRAME_COUNT = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_TOTEM_CHECK_COUNT = new java.util.concurrent.atomic.AtomicInteger();

    private static void decClamped(java.util.concurrent.atomic.AtomicInteger counter) {
        counter.updateAndGet(v -> Math.max(0, v - 1));
    }

    private static void pushHurtFrame(ArrayDeque<HurtFrame> stack, HurtFrame frame) {
        stack.push(frame);
        ACTIVE_HURT_FRAME_COUNT.incrementAndGet();
    }

    private static void popHurtFrame(ArrayDeque<HurtFrame> stack, HurtFrame frame) {
        boolean removed;
        if (stack.peek() == frame) {
            stack.pop();
            removed = true;
        } else {
            removed = stack.remove(frame);
        }
        if (removed) {
            decClamped(ACTIVE_HURT_FRAME_COUNT);
        }
    }

    private static boolean canPossiblyBeCounterSource(@Nullable DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() != 0
                || testGradeResolver != null
                || IaijutsuIroncladState.hasAnyActiveExecutingSa()
                || SlashBladeCompat.hasActiveCounterSaEntities()) {
            return true;
        }
        return testPolicyOverride != null && source != null && EntityPersistentDataPeek.peek(source.getDirectEntity()) != null;
    }

    @Nullable
    private static volatile PenetrationPolicy cachedPolicy;
    @Nullable
    private static volatile IaijutsuIroncladConfig.CompiledEntityRuleSet cachedPenetrationBlacklistSet;
    @Nullable
    private static volatile IaijutsuIroncladConfig.CompiledEntityRuleSet cachedForceBypassSet;
    @Nullable
    private static volatile IaijutsuIroncladConfig.CompiledEntityRuleSet cachedPreserveResistanceSet;
    @Nullable
    private static volatile PenetrationPolicy testPolicyOverride;
    @Nullable
    private static volatile Function<DamageSource, GuardGrade> testGradeResolver;
    @Nullable
    private static volatile Function<ResourceLocation, @Nullable MobEffect> testEffectLookupOverride;

    private static volatile boolean goetyApostleClassLookedUp;
    @Nullable
    private static Class<?> goetyApostleClass;

    private static volatile boolean spawnInvulFieldLookedUp;
    @Nullable
    private static Field spawnInvulField;

    private static volatile boolean youkaiLookedUp;
    @Nullable
    private static Class<?> youkaiEntityClass;
    @Nullable
    private static Field youkaiCombatProgressField;
    @Nullable
    private static MethodHandle youkaiCombatProgressSetMh;

    private IaijutsuPenetrationHandler() {
    }

    public static void invalidateConfigCache() {
        cachedPolicy = null;
        cachedPenetrationBlacklistSet = null;
        cachedForceBypassSet = null;
        cachedPreserveResistanceSet = null;
    }

    private static boolean matchesPenetrationBlacklist(ResourceLocation typeId, PenetrationPolicy policy) {
        IaijutsuIroncladConfig.CompiledEntityRuleSet compiled = cachedPenetrationBlacklistSet;
        if (policy == cachedPolicy && compiled != null) {
            return compiled.matches(typeId);
        }
        return IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.penetrationBlacklist());
    }

    private static boolean matchesForceBypassResistance(ResourceLocation typeId, PenetrationPolicy policy) {
        IaijutsuIroncladConfig.CompiledEntityRuleSet compiled = cachedForceBypassSet;
        if (policy == cachedPolicy && compiled != null) {
            return compiled.matches(typeId);
        }
        return IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.forceBypassResistanceEntities());
    }

    private static boolean matchesPreserveResistance(ResourceLocation typeId, PenetrationPolicy policy) {
        IaijutsuIroncladConfig.CompiledEntityRuleSet compiled = cachedPreserveResistanceSet;
        if (policy == cachedPolicy && compiled != null) {
            return compiled.matches(typeId);
        }
        return IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.preserveResistanceEntities());
    }

    private static boolean isBackendActive() {
        return testGradeResolver != null || SlashBladeCompat.isLoaded();
    }

    public static void onTotemCheckHead() {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0 && ACTIVE_TOTEM_CHECK_COUNT.get() == 0) {
            return;
        }
        CONTEXT.get().totemCheckDepth++;
        ACTIVE_TOTEM_CHECK_COUNT.incrementAndGet();
    }

    public static void onTotemCheckReturn() {
        if (ACTIVE_TOTEM_CHECK_COUNT.get() == 0) {
            return;
        }
        ThreadContext ctx = CONTEXT.get();
        if (ctx.totemCheckDepth > 0) {
            ctx.totemCheckDepth--;
            decClamped(ACTIVE_TOTEM_CHECK_COUNT);
        }
    }

    static void setTestPolicyOverride(@Nullable PenetrationPolicy override) {
        testPolicyOverride = override;
    }

    static void setTestGradeResolver(@Nullable Function<DamageSource, GuardGrade> resolver) {
        testGradeResolver = resolver;
    }

    static void setTestEffectLookupOverride(@Nullable Function<ResourceLocation, @Nullable MobEffect> lookup) {
        testEffectLookupOverride = lookup;
    }

    static void clearThreadLocalsForTest() {
        ThreadContext ctx = CONTEXT.get();
        ctx.activeFrames.clear();
        ctx.magicSwaps.clear();
        ctx.playerAttackFrames.clear();
        ctx.protectedPlayerHurtStack.clear();
        ctx.apostleHurtInvulStack.clear();
        ctx.apostleActuallyHurtInvulStack.clear();
        ctx.totemCheckDepth = 0;
        ACTIVE_HURT_FRAME_COUNT.set(0);
        ACTIVE_MAGIC_SWAP_COUNT.set(0);
        ACTIVE_PLAYER_ATTACK_FRAME_COUNT.set(0);
        ACTIVE_PROTECTED_PLAYER_COUNT.set(0);
        ACTIVE_APOSTLE_FRAME_COUNT.set(0);
        ACTIVE_TOTEM_CHECK_COUNT.set(0);
    }

    /**
     * 服务端每个 tick 末尾及关服时的防御性兜底：若某次 hurt/attack 中途被外部模组抛异常打断，
     * Mixin 的 {@code @At("RETURN")} 不会执行，此处恢复残留的抗性/效果并清空 ThreadLocal，防止永久泄漏。
     */
    public static void cleanupLeakedThreadLocals() {
        if ((ACTIVE_HURT_FRAME_COUNT.get() | ACTIVE_MAGIC_SWAP_COUNT.get() | ACTIVE_PLAYER_ATTACK_FRAME_COUNT.get()
                | ACTIVE_PROTECTED_PLAYER_COUNT.get() | ACTIVE_APOSTLE_FRAME_COUNT.get() | ACTIVE_TOTEM_CHECK_COUNT.get()) == 0) {
            return;
        }
        ThreadContext ctx = CONTEXT.get();
        ArrayDeque<MagicAbsorbSwap> swaps = ctx.magicSwaps;
        if (!swaps.isEmpty()) {
            while (!swaps.isEmpty()) {
                MagicAbsorbSwap swap = swaps.pop();
                if (swap != null && swap.entity != null && swap.original != null) {
                    swap.entity.getActiveEffectsMap().put(MobEffects.DAMAGE_RESISTANCE, swap.original);
                }
            }
        }
        ArrayDeque<HurtFrame> frames = ctx.activeFrames;
        if (!frames.isEmpty()) {
            while (!frames.isEmpty()) {
                HurtFrame frame = frames.pop();
                if (frame != null) {
                    restoreFrameEffects(frame);
                }
            }
        }
        ctx.playerAttackFrames.clear();
        ctx.protectedPlayerHurtStack.clear();
        ctx.apostleHurtInvulStack.clear();
        ctx.apostleActuallyHurtInvulStack.clear();
        ctx.totemCheckDepth = 0;
        ACTIVE_HURT_FRAME_COUNT.set(0);
        ACTIVE_MAGIC_SWAP_COUNT.set(0);
        ACTIVE_PLAYER_ATTACK_FRAME_COUNT.set(0);
        ACTIVE_PROTECTED_PLAYER_COUNT.set(0);
        ACTIVE_APOSTLE_FRAME_COUNT.set(0);
        ACTIVE_TOTEM_CHECK_COUNT.set(0);
    }

    /**
     * 判断当前伤害是否处于 {@link #onPlayerAttackReturn} 的受控反击兜底上下文中，
     * 避免 {@code Player.attack} 返回后 {@code state.onClick()} 已复位导致漏吃反击倍率。
     */
    public static boolean isInSyntheticPlayerAttackFallback(@Nullable ServerPlayer attacker, @Nullable DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0 || attacker == null || source == null) {
            return false;
        }
        HurtFrame top = CONTEXT.get().activeFrames.peek();
        return top != null
                && top.ownedByDispatch
                && top.inFallbackApply
                && top.source == source
                && source.getEntity() == attacker;
    }

    private static void restoreLeakedMagicSwapsFor(@Nullable LivingEntity target) {
        if (ACTIVE_MAGIC_SWAP_COUNT.get() == 0 || target == null) {
            return;
        }
        ArrayDeque<MagicAbsorbSwap> swaps = CONTEXT.get().magicSwaps;
        if (swaps.isEmpty()) {
            return;
        }
        var it = swaps.iterator();
        while (it.hasNext()) {
            MagicAbsorbSwap swap = it.next();
            if (swap != null && swap.entity == target) {
                it.remove();
                decClamped(ACTIVE_MAGIC_SWAP_COUNT);
                if (swap.original != null) {
                    target.getActiveEffectsMap().put(MobEffects.DAMAGE_RESISTANCE, swap.original);
                }
            }
        }
    }

    private static GuardGrade resolveGrade(@Nullable DamageSource source) {
        if (source == null) {
            return GuardGrade.NONE;
        }
        Function<DamageSource, GuardGrade> override = testGradeResolver;
        if (override != null) {
            GuardGrade g = override.apply(source);
            return g != null ? g : GuardGrade.NONE;
        }
        return SlashBladeCompat.resolveCounterSaGrade(source);
    }

    @Nullable
    public static LivingEntity resolveLivingTarget(@Nullable Entity entity) {
        Entity cur = entity;
        for (int depth = 0; depth < 10 && cur != null; depth++) {
            if (cur instanceof LivingEntity living) {
                return living;
            }
            if (cur instanceof PartEntity<?> part) {
                cur = part.getParent();
            } else {
                return null;
            }
        }
        return null;
    }

    public static boolean isTargetProtected(@Nullable LivingEntity target, PenetrationPolicy policy) {
        return isTargetProtected(target, null, policy);
    }

    public static boolean isTargetProtected(@Nullable LivingEntity target,
                                            @Nullable DamageSource source,
                                            PenetrationPolicy policy) {
        return isTargetProtectedForAttacker(target, resolveAttackerEntity(source), policy);
    }

    static boolean isTargetProtectedForAttacker(@Nullable LivingEntity target,
                                                @Nullable Entity attacker,
                                                PenetrationPolicy policy) {
        if (target == null) {
            return true;
        }
        if (attacker != null && target == attacker) {
            return true;
        }
        if (target instanceof Player targetPlayer && isPlayerProtected(targetPlayer, attacker)) {
            return true;
        }
        if (attacker != null) {
            if (target.isAlliedTo(attacker)) {
                return true;
            }
            if (target instanceof OwnableEntity own) {
                UUID ownerUuid = own.getOwnerUUID();
                if (ownerUuid != null && ownerUuid.equals(attacker.getUUID())) {
                    return true;
                }
            }
            if (attacker instanceof OwnableEntity ownAttacker) {
                UUID attackerOwnerUuid = ownAttacker.getOwnerUUID();
                if (attackerOwnerUuid != null) {
                    if (attackerOwnerUuid.equals(target.getUUID())) {
                        return true;
                    }
                    if (target instanceof OwnableEntity ownTarget
                            && attackerOwnerUuid.equals(ownTarget.getOwnerUUID())) {
                        return true;
                    }
                }
            }
        }
        ResourceLocation typeId = resolveEntityTypeId(target);
        if (typeId == null) {
            return false;
        }
        if (typeId.getPath().contains("dummy") || typeId.getPath().toLowerCase(Locale.ROOT).contains("dummy")) {
            return true;
        }
        return matchesPenetrationBlacklist(typeId, policy);
    }

    private static boolean isPlayerProtected(Player targetPlayer, @Nullable Entity attacker) {
        if (targetPlayer.isCreative() || targetPlayer.isSpectator()) {
            return true;
        }
        Abilities abilities = targetPlayer.getAbilities();
        if (abilities != null && abilities.invulnerable) {
            return true;
        }
        if (targetPlayer instanceof ServerPlayer sp && getServerPlayerSpawnInvulnerableTime(sp) > 0) {
            return true;
        }
        return attacker instanceof Player pAttacker && !targetPlayer.canHarmPlayer(pAttacker);
    }

    private static int getServerPlayerSpawnInvulnerableTime(ServerPlayer sp) {
        if (sp instanceof IaijutsuServerPlayerAccessor accessor) {
            return accessor.goose_curios$getSpawnInvulnerableTime();
        }
        if (!spawnInvulFieldLookedUp) {
            spawnInvulFieldLookedUp = true;
            Field f = null;
            try {
                f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            } catch (NoSuchFieldException ignored) {
                try {
                    f = ServerPlayer.class.getDeclaredField("f_8921_");
                } catch (NoSuchFieldException ignored2) {
                }
            }
            if (f != null) {
                try {
                    f.setAccessible(true);
                    spawnInvulField = f;
                } catch (Throwable ignored) {
                }
            }
        }
        Field f = spawnInvulField;
        if (f != null) {
            try {
                return f.getInt(sp);
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    @Nullable
    private static Entity resolveAttackerEntity(@Nullable DamageSource source) {
        if (source == null) {
            return null;
        }
        Entity resolved = null;
        Entity attacker = source.getEntity();
        if (attacker instanceof Projectile proj && proj.getOwner() != null) {
            resolved = proj.getOwner();
        } else if (attacker instanceof TraceableEntity traceable && traceable.getOwner() != null) {
            resolved = traceable.getOwner();
        } else if (attacker != null) {
            resolved = attacker;
        } else {
            Entity direct = source.getDirectEntity();
            if (direct instanceof Projectile proj && proj.getOwner() != null) {
                resolved = proj.getOwner();
            } else if (direct instanceof TraceableEntity traceable && traceable.getOwner() != null) {
                resolved = traceable.getOwner();
            } else {
                resolved = direct;
            }
        }
        if (resolved instanceof LivingEntity living) {
            LivingEntity canonical = IaijutsuEventHandler.resolveCanonicalWearer(living);
            if (canonical != null) {
                return canonical;
            }
        }
        return resolved;
    }

    static boolean isGoetyApostleEntity(@Nullable LivingEntity target) {
        if (target == null) {
            return false;
        }
        ResourceLocation id = resolveEntityTypeId(target);
        if (GOETY_APOSTLE_ID.equals(id) || REVELATIONFIX_APOSTLE_SERVANT_ID.equals(id)) {
            return true;
        }
        if (!goetyApostleClassLookedUp) {
            try {
                goetyApostleClass = Class.forName(GOETY_APOSTLE_CLASS, false, IaijutsuPenetrationHandler.class.getClassLoader());
            } catch (Throwable ignored) {
                goetyApostleClass = null;
            }
            goetyApostleClassLookedUp = true;
        }
        Class<?> apostleCls = goetyApostleClass;
        return apostleCls != null && apostleCls.isInstance(target);
    }

    @Nullable
    private static ResourceLocation resolveEntityTypeId(@Nullable Entity entity) {
        if (entity == null || entity.getType() == null) {
            return null;
        }
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }

    public static boolean shouldWrapCounterHurt(@Nullable Entity target, @Nullable DamageSource source) {
        return resolveActiveCounterGrade(target, source) != GuardGrade.NONE;
    }

    /** 合并 Mixin 入口的阶位解析与策略判定，避免 AttackManager 路径重复调用 resolveGrade()。 */
    public static GuardGrade resolveActiveCounterGrade(@Nullable Entity target, @Nullable DamageSource source) {
        if (!isBackendActive() || !canPossiblyBeCounterSource(source) || target == null || source == null
                || target.level() == null || target.level().isClientSide()) {
            return GuardGrade.NONE;
        }
        LivingEntity living = resolveLivingTarget(target);
        if (living == null || !living.isAlive() || source.getEntity() == living || resolveAttackerEntity(source) == living) {
            return GuardGrade.NONE;
        }
        GuardGrade grade = resolveGrade(source);
        if (grade == GuardGrade.NONE) {
            return GuardGrade.NONE;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        return policy.isActiveFor(grade) ? grade : GuardGrade.NONE;
    }

    public static boolean dispatchHurtWithGrade(Entity rawTarget, DamageSource source, float rawAmount, GuardGrade preResolvedGrade) {
        if (preResolvedGrade == null || preResolvedGrade == GuardGrade.NONE
                || rawTarget == null || source == null || !Float.isFinite(rawAmount) || rawAmount <= 0.0F) {
            return rawTarget != null && rawTarget.hurt(source, rawAmount);
        }
        LivingEntity living = resolveLivingTarget(rawTarget);
        if (living == null || !living.isAlive() || source.getEntity() == living
                || resolveAttackerEntity(source) == living) {
            return rawTarget.hurt(source, rawAmount);
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.isActiveFor(preResolvedGrade)) {
            return rawTarget.hurt(source, rawAmount);
        }
        return dispatchHurtInternal(rawTarget, living, source, rawAmount, preResolvedGrade, policy);
    }

    /**
     * 统一包裹拔刀剑反击 SA 发起的 {@code target.hurt(source, amount)} 调用：
     * 在子类 {@code hurt()} 覆写运行之前压入 {@link HurtFrame}，以便：
     * <ol>
     *   <li>子类 {@code hurt()} 入口读取 {@code DamageSource.is(TagKey)} 时立即可见穿透标签；</li>
     *   <li>若子类在 {@code super.hurt()} 前强行对数压缩/压伤（如紫心刚玉影鬼、羽蛇神），在 {@code LivingEntity.hurt} 恢复原伤害；</li>
     *   <li>若子类完全短路 {@code hurt()} 拒不进入 {@code actuallyHurt()}（如钢铁守护者正面、鹿之精魂白天），受控直入真实 {@code actuallyHurt()} 管线（完整保留常驻星灵+星裂+默认树皮/纯化抗性）；</li>
     *   <li>若 {@code onLivingDamage} 之后又被硬限伤（如亚波伦、覆写 {@code setHealth}）截断，在 {@code actuallyHurt} 返回瞬间（不死图腾与死亡结算之前）补齐已通过全部常驻防御后的差额。</li>
     * </ol>
     */
    public static boolean dispatchHurt(Entity rawTarget, DamageSource source, float rawAmount) {
        if (!isBackendActive() || !canPossiblyBeCounterSource(source) || rawTarget == null || source == null
                || rawTarget.level() == null || rawTarget.level().isClientSide()) {
            return rawTarget != null && rawTarget.hurt(source, rawAmount);
        }
        LivingEntity living = resolveLivingTarget(rawTarget);
        if (living == null || !living.isAlive() || source.getEntity() == living
                || resolveAttackerEntity(source) == living || !Float.isFinite(rawAmount) || rawAmount <= 0.0F) {
            return rawTarget.hurt(source, rawAmount);
        }
        GuardGrade grade = resolveGrade(source);
        if (grade == GuardGrade.NONE) {
            return rawTarget.hurt(source, rawAmount);
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.isActiveFor(grade)) {
            return rawTarget.hurt(source, rawAmount);
        }
        return dispatchHurtInternal(rawTarget, living, source, rawAmount, grade, policy);
    }

    private static boolean dispatchHurtInternal(Entity rawTarget, LivingEntity living, DamageSource source,
                                                float rawAmount, GuardGrade grade, PenetrationPolicy policy) {

        // 若已在更外层为同一目标与来源建帧，避免重复套娃
        HurtFrame existing = findMatchingFrame(living, source);
        if (existing != null) {
            return rawTarget.hurt(source, rawAmount);
        }

        markPlayerAttackSawHurt(living);

        HurtFrame frame = new HurtFrame(living, source, grade, policy, true, rawAmount);
        ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
        pushHurtFrame(stack, frame);
        try {
            boolean result = rawTarget.hurt(source, rawAmount);
            if (!frame.inFallbackApply && frame.fullTier && !frame.targetProtected && living.isAlive()) {
                // 子类 hurt() 完全短路未进入 actuallyHurt()（如钢铁守护者正面 220°、鹿之精魂白天、事件取消闪避）
                if (!frame.reachedActuallyHurt && !frame.postLivingDamageCaptured && policy.bypassInvulnerability()) {
                    if (runControlledActuallyHurtFallback(frame, living, source, rawAmount)) {
                        result = true;
                    }
                }
            }
            return result;
        } finally {
            restoreLeakedMagicSwapsFor(living);
            restoreFrameEffects(frame);
            popHurtFrame(stack, frame);
        }
    }

    private static boolean runControlledActuallyHurtFallback(HurtFrame frame, LivingEntity living,
                                                             DamageSource source, float rawAmount) {
        if (!Float.isFinite(rawAmount) || rawAmount <= 0.0F || !living.isAlive()) {
            return false;
        }
        frame.inFallbackApply = true;
        try {
            living.invulnerableTime = 0;
            float beforeHp = living.getHealth();
            float beforeAbsorb = living.getAbsorptionAmount();
            ((LivingEntityPenetrationAccessor) living).goose_curios$invokeActuallyHurt(source, rawAmount);
            if (frame.policy.bypassHardDamageCaps() && frame.postLivingDamageCaptured
                    && !frame.residualApplied && living.isAlive()) {
                frame.residualApplied = true;
                applyPostCapResidualIfNeeded(frame, living, source, false);
            }
            boolean dealt = (living.getHealth() + living.getAbsorptionAmount()) < (beforeHp + beforeAbsorb - 1.0E-4F);
            if (dealt) {
                living.hurtDuration = 10;
                living.hurtTime = 10;
                if (source.getEntity() instanceof Player attackerPlayer) {
                    living.setLastHurtByPlayer(attackerPlayer);
                } else if (source.getEntity() instanceof LivingEntity attackerLiving) {
                    living.setLastHurtByMob(attackerLiving);
                }
                if (living.isDeadOrDying()) {
                    if (!tryTotemDeathProtection(living, source)) {
                        living.die(source);
                    }
                }
            }
            return dealt;
        } finally {
            frame.inFallbackApply = false;
        }
    }

    private static boolean applyPostCapResidualIfNeeded(HurtFrame frame, LivingEntity living,
                                                        DamageSource source, boolean finalizeDeath) {
        float curHp = living.getHealth();
        // 若 Boss 在本次受伤过程中触发转阶段回血（当前血量反超受击前），严禁二次补伤破坏阶段转换
        if (curHp > frame.preSetHealth + RESIDUAL_LOSS_TOLERANCE) {
            return false;
        }
        float expectedPostDefenseLoss = Math.min(frame.preSetHealth, frame.postLivingDamageAmount);
        if (expectedPostDefenseLoss <= RESIDUAL_LOSS_TOLERANCE) {
            // 常驻星灵之力 / 纯化抗性 / 0 伤事件取消后期望为 0：严格放手，严防跳级！
            return false;
        }
        float actualLoss = Math.max(0.0F, frame.preSetHealth - curHp);
        float missing = expectedPostDefenseLoss - actualLoss;
        if (missing <= RESIDUAL_LOSS_TOLERANCE) {
            return false;
        }
        return applyResidualHealthDelta(living, source, frame.preSetHealth, missing,
                frame.policy.respectPhaseHealthLock(), finalizeDeath);
    }

    /**
     * 将已通过全部常驻防御（常驻星灵之力 + 星裂 + 护甲 + 默认树皮/纯化抗性）校验的缺失扣血补齐到目标生命值：
     * 优先调用常规 {@code setHealth}，若子类覆写 {@code setHealth} 拒绝扣血，则回退至 {@code YoukaiEntity.combatProgress} 或 {@code DATA_HEALTH_ID}。
     */
    static boolean applyResidualHealthDelta(LivingEntity living, DamageSource source,
                                            float missingDamage, boolean respectPhaseHealthLock) {
        float preHp = living != null ? living.getHealth() : 0.0F;
        return applyResidualHealthDelta(living, source, preHp, missingDamage, respectPhaseHealthLock, true);
    }

    static boolean applyResidualHealthDelta(LivingEntity living, DamageSource source,
                                            float preSetHealth, float missingDamage,
                                            boolean respectPhaseHealthLock, boolean finalizeDeath) {
        if (living == null || !living.isAlive()
                || !Float.isFinite(preSetHealth) || !Float.isFinite(missingDamage) || missingDamage <= 0.0F) {
            return false;
        }
        float curHp = living.getHealth();
        if (!Float.isFinite(curHp) || curHp <= 0.0F || curHp > preSetHealth + RESIDUAL_LOSS_TOLERANCE) {
            return false;
        }
        float desiredHp = Math.max(0.0F, curHp - missingDamage);

        // 1. 先走常规 setHealth（亚波伦等仅在 onLivingDamage 截断的 Boss 在此即直接生效且正常触发转阶段）
        living.setHealth(desiredHp);
        float afterNormalSet = living.getHealth();
        if (afterNormalSet > curHp + RESIDUAL_LOSS_TOLERANCE) {
            // 常规 setHealth 自身触发了阶段切换与回血，立刻尊重阶段转换
            return false;
        }
        if (afterNormalSet <= desiredHp + 0.05F) {
            if (finalizeDeath) {
                finalizeKillIfZero(living, source);
            }
            return true;
        }

        // 2. 子类覆写 setHealth() 强行拦截/截断：改走安全底层直写
        float forcedHp = desiredHp;
        if (respectPhaseHealthLock && forcedHp <= 0.0F && (curHp > 1.0F || preSetHealth > 1.0F)) {
            // 首次硬穿直写（或本击已被 Boss setHealth 锁在 1 血等待转阶段）保留 1 点血，允许依赖 tick 检测血量阈值的多阶段 Boss 正常触发转阶段动画
            forcedHp = 1.0F;
        }
        if (forcedHp >= afterNormalSet - 0.05F) {
            return afterNormalSet < curHp - 0.05F;
        }
        if (!trySetYoukaiCombatProgress(living, forcedHp)) {
            living.getEntityData().set(LivingEntityPenetrationAccessor.goose_curios$getDataHealthId(), forcedHp);
        }
        if (finalizeDeath) {
            finalizeKillIfZero(living, source);
        }
        return living.getHealth() < curHp - 0.05F;
    }

    private static void finalizeKillIfZero(LivingEntity living, DamageSource source) {
        if (source.getEntity() instanceof Player attackerPlayer) {
            living.setLastHurtByPlayer(attackerPlayer);
        } else if (source.getEntity() instanceof LivingEntity attackerLiving) {
            living.setLastHurtByMob(attackerLiving);
        }
        if (living.getHealth() <= 0.0F && !living.isRemoved()) {
            if (!tryTotemDeathProtection(living, source)) {
                living.die(source);
            }
        }
    }

    private static boolean tryTotemDeathProtection(LivingEntity living, DamageSource source) {
        if (living instanceof LivingEntityPenetrationAccessor accessor) {
            onTotemCheckHead();
            try {
                return accessor.goose_curios$invokeCheckTotemDeathProtection(source);
            } finally {
                onTotemCheckReturn();
            }
        }
        return false;
    }

    private static boolean trySetYoukaiCombatProgress(LivingEntity living, float targetHealth) {
        if (!youkaiLookedUp) {
            youkaiLookedUp = true;
            try {
                Class<?> cls = Class.forName("dev.xkmc.youkaishomecoming.content.entity.youkai.YoukaiEntity");
                Field cpField = cls.getField("combatProgress");
                MethodHandle setMh = MethodHandles.publicLookup().findVirtual(
                        cpField.getType(),
                        "set",
                        MethodType.methodType(void.class, LivingEntity.class, float.class)
                );
                youkaiEntityClass = cls;
                youkaiCombatProgressField = cpField;
                youkaiCombatProgressSetMh = setMh;
            } catch (Throwable ignored) {
                youkaiEntityClass = null;
            }
        }
        if (youkaiEntityClass != null && youkaiEntityClass.isInstance(living)
                && youkaiCombatProgressField != null && youkaiCombatProgressSetMh != null) {
            try {
                Object progress = youkaiCombatProgressField.get(living);
                if (progress != null) {
                    youkaiCombatProgressSetMh.invoke(progress, living, targetHealth);
                    return true;
                }
            } catch (Throwable t) {
                LOGGER.debug("Failed updating YoukaiEntity.combatProgress during counter SA residual apply", t);
            }
        }
        return false;
    }

    // ==================== LivingEntity.hurt / actuallyHurt 生命周期钩子 ====================

    public static void onLivingHurtHead(LivingEntity target, DamageSource source, float amount) {
        if (!canPossiblyBeCounterSource(source) || !isBackendActive() || target == null || source == null
                || target.level().isClientSide()
                || !target.isAlive() || source.getEntity() == target
                || resolveAttackerEntity(source) == target || !Float.isFinite(amount) || amount <= 0.0F) {
            return;
        }
        HurtFrame existing = findMatchingFrame(target, source);
        if (existing != null) {
            existing.reachedLivingHurt = true;
            if (!existing.ownedByDispatch) {
                existing.reentrantDepth++;
            }
            return;
        }
        GuardGrade grade = resolveGrade(source);
        if (grade == GuardGrade.NONE) {
            return;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.isActiveFor(grade)) {
            return;
        }
        markPlayerAttackSawHurt(target);
        HurtFrame frame = new HurtFrame(target, source, grade, policy, false, amount);
        frame.reachedLivingHurt = true;
        pushHurtFrame(CONTEXT.get().activeFrames, frame);
    }

    /**
     * 恢复被子类 {@code hurt()} 在调用 {@code super.hurt()} 之前强行对数压缩或按比例压低的伤害（如紫心刚玉影鬼、羽蛇神）。
     */
    public static float restorePreHurtCompressedAmount(LivingEntity target, DamageSource source, float currentAmount) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return currentAmount;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame == null || !frame.ownedByDispatch || !frame.fullTier || frame.targetProtected
                || !frame.policy.bypassHardDamageCaps()) {
            return currentAmount;
        }
        if (currentAmount < frame.rawInputAmount - 0.01F) {
            return frame.rawInputAmount;
        }
        return currentAmount;
    }

    public static void onLivingHurtReturn(LivingEntity target, DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return;
        }
        ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
        HurtFrame top = stack.peek();
        if (top == null || top.target != target || top.source != source || top.ownedByDispatch) {
            return;
        }
        if (top.reentrantDepth > 0) {
            top.reentrantDepth--;
            return;
        }
        restoreLeakedMagicSwapsFor(target);
        restoreFrameEffects(top);
        popHurtFrame(stack, top);
    }

    public static void onActuallyHurtHead(LivingEntity target, DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame != null) {
            frame.reachedActuallyHurt = true;
        }
    }

    /**
     * 恢复在子类 {@code actuallyHurt()} 入口被限伤截断（例如诡厄使徒 {@code ApostleDamageCap}）前的原始伤害。
     */
    public static float restorePreActuallyHurtCappedAmount(LivingEntity target, DamageSource source, float currentAmount) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return currentAmount;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame == null || !frame.fullTier || frame.targetProtected || !frame.policy.bypassHardDamageCaps()) {
            return currentAmount;
        }
        if (!frame.policy.bypassInvulnerability() && !frame.isGoetyApostle && target.invulnerableTime > 10) {
            return currentAmount;
        }
        if (currentAmount < frame.rawInputAmount - 0.01F) {
            return frame.rawInputAmount;
        }
        return currentAmount;
    }

    public static void onActuallyHurtReturn(LivingEntity target, DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame == null) {
            return;
        }
        restoreFrameEffects(frame);
        // 在 actuallyHurt() 返回瞬间（LivingEntity.hurt() 执行 checkTotemDeathProtection 与 die() 之前）补齐硬限伤残余，
        // 确保不死图腾与多阶段 Boss 二阶段复活绝不被 hurt() 返回后的二次补伤误杀
        if (frame.fullTier && !frame.targetProtected
                && frame.policy.bypassHardDamageCaps()
                && frame.postLivingDamageCaptured
                && !frame.residualApplied
                && target.isAlive()) {
            frame.residualApplied = true;
            boolean finalizeDeath = !frame.reachedLivingHurt && !frame.inFallbackApply;
            applyPostCapResidualIfNeeded(frame, target, source, finalizeDeath);
        }
    }

    // ==================== 原版星灵之力（minecraft:resistance）精准临时剥离 ====================

    public static void onMagicAbsorbHead(LivingEntity target, DamageSource source) {
        if (ACTIVE_MAGIC_SWAP_COUNT.get() == 0 && !canPossiblyBeCounterSource(source)) {
            return;
        }
        if (target == null || target.level() == null || target.level().isClientSide()) {
            return;
        }
        ArrayDeque<MagicAbsorbSwap> swaps = CONTEXT.get().magicSwaps;
        if (!isBackendActive() || source == null) {
            pushNoOpMagicSwapIfNested(swaps, target);
            return;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        PenetrationPolicy policy;
        GuardGrade grade;
        if (frame != null) {
            policy = frame.policy;
            grade = frame.grade;
        } else {
            grade = resolveGrade(source);
            if (grade == GuardGrade.NONE) {
                pushNoOpMagicSwapIfNested(swaps, target);
                return;
            }
            policy = PenetrationPolicy.fromConfig();
            if (!policy.isActiveFor(grade)) {
                pushNoOpMagicSwapIfNested(swaps, target);
                return;
            }
        }
        if (frame != null ? frame.targetProtected : isTargetProtected(target, source, policy)) {
            pushNoOpMagicSwapIfNested(swaps, target);
            return;
        }
        Map<MobEffect, MobEffectInstance> effectsMap = target.getActiveEffectsMap();
        MobEffectInstance current = effectsMap.get(MobEffects.DAMAGE_RESISTANCE);
        if (current == null) {
            pushNoOpMagicSwapIfNested(swaps, target);
            return;
        }
        MobEffectInstance baseline = resolveEffectiveResistance(
                target, current, policy, IaijutsuPenetrationHandler::readHiddenEffect);
        if (baseline == current) {
            pushNoOpMagicSwapIfNested(swaps, target);
            return;
        }
        swaps.push(new MagicAbsorbSwap(target, current));
        ACTIVE_MAGIC_SWAP_COUNT.incrementAndGet();
        if (baseline == null) {
            effectsMap.remove(MobEffects.DAMAGE_RESISTANCE);
        } else {
            effectsMap.put(MobEffects.DAMAGE_RESISTANCE, baseline);
        }
    }

    private static void pushNoOpMagicSwapIfNested(ArrayDeque<MagicAbsorbSwap> swaps, LivingEntity target) {
        if (swaps.isEmpty()) {
            return;
        }
        for (MagicAbsorbSwap swap : swaps) {
            if (swap.entity == target) {
                swaps.push(new MagicAbsorbSwap(target, null));
                ACTIVE_MAGIC_SWAP_COUNT.incrementAndGet();
                return;
            }
        }
    }

    public static void onMagicAbsorbReturn(LivingEntity target) {
        if (ACTIVE_MAGIC_SWAP_COUNT.get() == 0) {
            return;
        }
        ArrayDeque<MagicAbsorbSwap> swaps = CONTEXT.get().magicSwaps;
        MagicAbsorbSwap top = swaps.peek();
        if (top == null || top.entity != target) {
            return;
        }
        swaps.pop();
        decClamped(ACTIVE_MAGIC_SWAP_COUNT);
        if (top.original != null) {
            target.getActiveEffectsMap().put(MobEffects.DAMAGE_RESISTANCE, top.original);
        }
    }

    @Nullable
    static MobEffectInstance resolveEffectiveResistance(
            @Nullable LivingEntity target,
            @Nullable MobEffectInstance top,
            PenetrationPolicy policy,
            Function<MobEffectInstance, @Nullable MobEffectInstance> hiddenGetter) {
        if (top == null || !policy.enabled()) {
            return top;
        }
        ResourceLocation typeId = resolveEntityTypeId(target);
        if (typeId != null && matchesPreserveResistance(typeId, policy)) {
            return top;
        }
        if (typeId != null && matchesForceBypassResistance(typeId, policy)) {
            return null;
        }
        return switch (policy.resistanceBypassMode()) {
            case NONE -> top;
            case ALL -> null;
            case TEMPORARY_ONLY -> peelTemporaryResistanceLayers(
                    top,
                    policy.temporaryResistanceMaxDurationTicks(),
                    policy.extremeResistanceAmplifierThreshold(),
                    hiddenGetter);
        };
    }

    /**
     * 沿原版 {@link MobEffectInstance#hiddenEffect} 链表剥离所有临时/战斗触发型抗性，回落至底层常驻星灵之力。
     */
    @Nullable
    static MobEffectInstance peelTemporaryResistanceLayers(
            @Nullable MobEffectInstance top,
            int temporaryMaxDurationTicks,
            int extremeCombatAmpThreshold,
            Function<MobEffectInstance, @Nullable MobEffectInstance> hiddenGetter) {
        MobEffectInstance cur = top;
        int guard = 0;
        while (cur != null && guard++ < 16) {
            boolean isInfinite = cur.isInfiniteDuration();
            int duration = cur.getDuration();
            int amplifier = cur.getAmplifier();
            boolean isTemporaryOrCombatSpike =
                    (!isInfinite && duration <= temporaryMaxDurationTicks)
                    || amplifier >= extremeCombatAmpThreshold;
            if (!isTemporaryOrCombatSpike) {
                return cur;
            }
            cur = hiddenGetter.apply(cur);
        }
        return null;
    }

    @Nullable
    private static MobEffectInstance readHiddenEffect(@Nullable MobEffectInstance instance) {
        if (instance instanceof MobEffectInstanceHiddenAccessor accessor) {
            return accessor.goose_curios$getHiddenEffect();
        }
        return null;
    }

    // ==================== ForgeHooks.onLivingDamage 钩子（可选隐藏纯化抗性/树皮 + 精准采集终伤） ====================

    public static void onForgeLivingDamageHead(LivingEntity entity, DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return;
        }
        HurtFrame frame = findMatchingFrame(entity, source);
        if (frame == null || !frame.fullTier || frame.targetProtected) {
            return;
        }
        Map<MobEffect, MobEffectInstance> effectsMap = entity.getActiveEffectsMap();
        if (frame.policy.bypassPureResistance() && !frame.pureResistanceHidden) {
            MobEffect pureEff = lookupMobEffect(PURE_RESISTANCE_EFFECT_ID);
            if (pureEff != null) {
                MobEffectInstance inst = effectsMap.remove(pureEff);
                if (inst != null) {
                    frame.pureResistanceHidden = true;
                    frame.pureResistanceEffectKey = pureEff;
                    frame.stashedPureResistance = inst;
                }
            }
        }
        if (frame.policy.bypassOakskin() && !frame.oakskinHidden) {
            MobEffect oakEff = lookupMobEffect(OAKSKIN_EFFECT_ID);
            if (oakEff != null) {
                MobEffectInstance inst = effectsMap.remove(oakEff);
                if (inst != null) {
                    frame.oakskinHidden = true;
                    frame.oakskinEffectKey = oakEff;
                    frame.stashedOakskin = inst;
                }
            }
        }
    }

    public static void onForgeLivingDamageReturn(LivingEntity entity, DamageSource source, float returnedAmount) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return;
        }
        HurtFrame frame = findMatchingFrame(entity, source);
        if (frame == null) {
            return;
        }
        restoreFrameEffects(frame);
        frame.postLivingDamageCaptured = true;
        frame.postLivingDamageAmount = Float.isFinite(returnedAmount) ? Math.max(0.0F, returnedAmount) : 0.0F;
        frame.preSetHealth = entity.getHealth();
    }

    private static void restoreFrameEffects(HurtFrame frame) {
        if (frame.pureResistanceHidden && frame.pureResistanceEffectKey != null && frame.stashedPureResistance != null) {
            frame.target.getActiveEffectsMap().put(frame.pureResistanceEffectKey, frame.stashedPureResistance);
            frame.pureResistanceHidden = false;
            frame.stashedPureResistance = null;
        }
        if (frame.oakskinHidden && frame.oakskinEffectKey != null && frame.stashedOakskin != null) {
            frame.target.getActiveEffectsMap().put(frame.oakskinEffectKey, frame.stashedOakskin);
            frame.oakskinHidden = false;
            frame.stashedOakskin = null;
        }
    }

    // ==================== DamageSource.is(TagKey) 动态标签注入 ====================

    /**
     * 仅为已认证的反击 SA 完整穿透档位注入无敌/护盾/冷却/EEEAB 穿透标签；
     * 绝不注入 {@link DamageTypeTags#BYPASSES_RESISTANCE} 或 {@link DamageTypeTags#BYPASSES_EFFECTS}，以免绕过常驻星灵之力与星裂！
     */
    public static boolean shouldInjectDamageTag(DamageSource source, @Nullable TagKey<DamageType> tag) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0 || !isBackendActive() || source == null || tag == null) {
            return false;
        }
        ThreadContext ctx = CONTEXT.get();
        if (ctx.totemCheckDepth > 0 || ctx.activeFrames.isEmpty()) {
            return false;
        }
        Entity srcEntity = source.getEntity();
        if (srcEntity != null && srcEntity.level() != null && srcEntity.level().isClientSide()) {
            return false;
        }
        Entity directEntity = source.getDirectEntity();
        if (directEntity != null && directEntity.level() != null && directEntity.level().isClientSide()) {
            return false;
        }

        boolean isInvulTag = tag.equals(DamageTypeTags.BYPASSES_INVULNERABILITY);
        boolean isShieldTag = tag.equals(DamageTypeTags.BYPASSES_SHIELD);
        boolean isCooldownTag = tag.equals(DamageTypeTags.BYPASSES_COOLDOWN);
        ResourceLocation tagId = tag.location();
        boolean isEeeabTag = EEEAB_GENERAL_UNRESISTANT_ID.equals(tagId) || EEEAB_MAGIC_UNRESISTANT_ID.equals(tagId);
        if (!isInvulTag && !isShieldTag && !isCooldownTag && !isEeeabTag) {
            return false;
        }

        if (ACTIVE_PROTECTED_PLAYER_COUNT.get() != 0 && hasActiveProtectedPlayer(ctx.protectedPlayerHurtStack)) {
            return false;
        }

        // 仅在拥有明确目标上下文的 HurtFrame 内注入穿透标签，绝不盲注（防止绕过黑名单、PvP/友军保护或诡厄使徒冷却防护）
        HurtFrame frame = findMatchingFrameBySource(source);
        if (frame == null || !frame.fullTier || frame.targetProtected) {
            return false;
        }
        if (isEeeabTag) {
            return frame.policy.bypassHardDamageCaps();
        }
        if (isCooldownTag && frame.isGoetyApostle) {
            // 避免触发诡厄使徒 actuallyHurt 中的 20t moddedInvul 反噬
            return false;
        }
        return frame.policy.bypassInvulnerability();
    }

    // ==================== Player.hurt & Player.attack 辅助（无 @Redirect 零冲突） ====================

    public static void onPlayerHurtHead(Player player) {
        onPlayerHurtHead(player, null);
    }

    public static void onPlayerHurtHead(Player player, @Nullable DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0 && ACTIVE_PROTECTED_PLAYER_COUNT.get() == 0 && !canPossiblyBeCounterSource(source)) {
            return;
        }
        if (player == null || player.level() == null || player.level().isClientSide()) {
            return;
        }
        ArrayDeque<ProtectedPlayerFrame> stack = CONTEXT.get().protectedPlayerHurtStack;
        if (isPlayerProtected(player, resolveAttackerEntity(source))) {
            stack.push(new ProtectedPlayerFrame(player, true));
            ACTIVE_PROTECTED_PLAYER_COUNT.incrementAndGet();
        } else if (hasProtectedPlayerEntry(stack, player)) {
            stack.push(new ProtectedPlayerFrame(player, false));
            ACTIVE_PROTECTED_PLAYER_COUNT.incrementAndGet();
        }
    }

    public static void onPlayerHurtReturn(Player player) {
        if (ACTIVE_PROTECTED_PLAYER_COUNT.get() == 0 || player == null || player.level() == null || player.level().isClientSide()) {
            return;
        }
        ArrayDeque<ProtectedPlayerFrame> stack = CONTEXT.get().protectedPlayerHurtStack;
        if (stack.isEmpty()) {
            return;
        }
        var it = stack.iterator();
        while (it.hasNext()) {
            if (it.next().player == player) {
                it.remove();
                decClamped(ACTIVE_PROTECTED_PLAYER_COUNT);
                return;
            }
        }
    }

    private static boolean hasActiveProtectedPlayer(ArrayDeque<ProtectedPlayerFrame> stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (ProtectedPlayerFrame frame : stack) {
            if (frame.protectedHurt) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasProtectedPlayerEntry(ArrayDeque<ProtectedPlayerFrame> stack, Player player) {
        if (stack.isEmpty()) {
            return false;
        }
        for (ProtectedPlayerFrame frame : stack) {
            if (frame.player == player) {
                return true;
            }
        }
        return false;
    }

    public static void onPlayerAttackHead(Player player, Entity rawTarget) {
        if (ACTIVE_PLAYER_ATTACK_FRAME_COUNT.get() == 0 && !IaijutsuIroncladState.hasAnyEquipped()) {
            return;
        }
        if (!(player instanceof ServerPlayer serverPlayer)
                || player.level() == null || player.level().isClientSide()) {
            return;
        }
        ArrayDeque<PlayerAttackFrame> frames = CONTEXT.get().playerAttackFrames;
        if (!isBackendActive() || rawTarget == null || !rawTarget.isAttackable()) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        LivingEntity living = resolveLivingTarget(rawTarget);
        LivingEntity canonical = IaijutsuEventHandler.resolveCanonicalWearer(serverPlayer);
        LivingEntity wearer = canonical != null ? canonical : serverPlayer;
        if (living == null || !living.isAlive() || living == serverPlayer || living == wearer) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        if (!IaijutsuIroncladState.isEquipped(wearer.getUUID())) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getIfPresent(wearer.getUUID());
        if (data == null) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        boolean saAuth = data.isExecutingSaAuthorized();
        if (!SlashBladeCompat.isAuthorizedCounterAttack(serverPlayer, saAuth)
                && (wearer == serverPlayer || !SlashBladeCompat.isAuthorizedCounterAttack(wearer, saAuth))) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        GuardGrade grade = data.executingSaGrade();
        if (grade == GuardGrade.NONE) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.isActiveFor(grade)) {
            pushNoOpPlayerAttackIfNested(frames, serverPlayer, rawTarget);
            return;
        }
        frames.push(new PlayerAttackFrame(serverPlayer, rawTarget, living, wearer, grade, policy));
        ACTIVE_PLAYER_ATTACK_FRAME_COUNT.incrementAndGet();
    }

    private static void pushNoOpPlayerAttackIfNested(ArrayDeque<PlayerAttackFrame> frames,
                                                     ServerPlayer attacker,
                                                     @Nullable Entity rawTarget) {
        if (frames.isEmpty()) {
            return;
        }
        for (PlayerAttackFrame frame : frames) {
            if (frame.attacker == attacker) {
                frames.push(new PlayerAttackFrame(attacker, rawTarget));
                ACTIVE_PLAYER_ATTACK_FRAME_COUNT.incrementAndGet();
                return;
            }
        }
    }

    public static void onPlayerAttackReturn(Player player) {
        onPlayerAttackReturn(player, null);
    }

    public static void onPlayerAttackReturn(Player player, @Nullable Entity rawTarget) {
        if (ACTIVE_PLAYER_ATTACK_FRAME_COUNT.get() == 0
                || !(player instanceof ServerPlayer serverPlayer)
                || player.level() == null || player.level().isClientSide()) {
            return;
        }
        ArrayDeque<PlayerAttackFrame> frames = CONTEXT.get().playerAttackFrames;
        PlayerAttackFrame top = frames.peek();
        if (top == null || top.attacker != serverPlayer) {
            return;
        }
        if (rawTarget != null && top.rawTarget != rawTarget) {
            return;
        }
        frames.pop();
        decClamped(ACTIVE_PLAYER_ATTACK_FRAME_COUNT);
        if (!top.active || top.target == null || top.grade == null || top.policy == null) {
            return;
        }
        if (!top.sawCounterHurt && top.fullTier && !top.targetProtected
                && top.policy.bypassInvulnerability() && top.target.isAlive()
                && top.target.getHealth() >= top.preHealth - 0.01F) {
            float baseDmg = (float) Math.max(1.0D, serverPlayer.getAttributeValue(Attributes.ATTACK_DAMAGE));
            if (top.grade == GuardGrade.PERFECT_GUARD) {
                baseDmg *= 1.5F;
            }
            DamageSource src = serverPlayer.damageSources().playerAttack(serverPlayer);
            HurtFrame synthetic = new HurtFrame(top.target, src, top.grade, top.policy, true, baseDmg);
            ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
            pushHurtFrame(stack, synthetic);
            try {
                runControlledActuallyHurtFallback(synthetic, top.target, src, baseDmg);
            } finally {
                restoreLeakedMagicSwapsFor(top.target);
                restoreFrameEffects(synthetic);
                popHurtFrame(stack, synthetic);
            }
        }
    }

    private static void markPlayerAttackSawHurt(LivingEntity target) {
        if (ACTIVE_PLAYER_ATTACK_FRAME_COUNT.get() == 0) {
            return;
        }
        PlayerAttackFrame top = CONTEXT.get().playerAttackFrames.peek();
        if (top != null && top.active && top.target == target) {
            top.sawCounterHurt = true;
        }
    }

    // ==================== Champions 强敌词条 & ElementalCombat 元素战斗 ====================

    public static boolean shouldBypassChampionAdaptable(@Nullable DamageSource source) {
        return evaluateTieredFlag(source, false, PenetrationPolicy::bypassChampionAffixes);
    }

    public static boolean shouldBypassChampionDampening(@Nullable DamageSource source) {
        return evaluateTieredFlag(source, false, PenetrationPolicy::bypassChampionAffixes);
    }

    public static boolean shouldBypassChampionShielding(@Nullable DamageSource source) {
        return evaluateTieredFlag(source, true, p -> p.bypassChampionAffixes() && p.bypassInvulnerability());
    }

    public static boolean shouldBlockCounterReflection(@Nullable DamageSource source) {
        return evaluateTieredFlag(source, false, PenetrationPolicy::immuneToCounterReflection);
    }

    /**
     * 兜底反伤保命：当佩戴者正处于反击 SA 结算帧内，拦截任意 Mod 同步反弹回佩戴者的反伤/荆棘/反射伤害。
     */
    public static boolean isPlayerInReflectionGuard(ServerPlayer defender, @Nullable DamageSource incomingSource) {
        return isLivingInReflectionGuard(defender, incomingSource);
    }

    /**
     * 通用活体版反伤保命：覆盖玩家与外部托管的 {@link LivingEntity}（如女仆）在反击 SA 结算帧内免疫同步反伤。
     */
    public static boolean isLivingInReflectionGuard(LivingEntity defender, @Nullable DamageSource incomingSource) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0 || defender == null || incomingSource == null) {
            return false;
        }
        ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
        if (stack.isEmpty()) {
            return false;
        }
        LivingEntity canonicalDefender = IaijutsuEventHandler.resolveCanonicalWearer(defender);
        for (HurtFrame frame : stack) {
            if (!frame.policy.immuneToCounterReflection() || frame.source == incomingSource) {
                continue;
            }
            LivingEntity rawCounterAttacker = resolveSourceLiving(frame.source);
            LivingEntity canonicalAttacker = IaijutsuEventHandler.resolveCanonicalWearer(rawCounterAttacker);
            boolean sameAttacker = rawCounterAttacker == defender
                    || canonicalAttacker == defender
                    || (canonicalDefender != null && (rawCounterAttacker == canonicalDefender || canonicalAttacker == canonicalDefender));
            if (sameAttacker && frame.target != defender && frame.target != canonicalDefender) {
                return true;
            }
        }
        return false;
    }

    /**
     * 元素战斗（ElementalCombat）流派/元素防御倍率修正：
     * <ul>
     *   <li>完整穿透档位（默认完美格挡）：消除减伤、免疫取消与负抗性回血（{@code max(1.0F, factor)}），同时保留 {@code > 1.0F} 的弱点克制增伤</li>
     *   <li>基础档位（精准格挡）：仅防止 {@code <= 0} 的免疫取消与负抗性回血（抬至 {@code 0.25F}），保留正常部分抗性</li>
     * </ul>
     */
    public static float adjustElementalCombatScaling(float factor) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return factor;
        }
        HurtFrame frame = CONTEXT.get().activeFrames.peek();
        if (frame == null || frame.targetProtected || !frame.policy.preventElementalCombatHealing()) {
            return factor;
        }
        if (frame.fullTier) {
            return Math.max(1.0F, factor);
        }
        if (factor <= 0.0F) {
            return PRECISE_ELEMENTAL_MIN_FACTOR;
        }
        return factor;
    }

    // ==================== Goety 使徒（Apostle）moddedInvul 协调 ====================

    public static boolean shouldBypassGoetyApostleInvul(LivingEntity apostle, DamageSource source) {
        if (!canPossiblyBeCounterSource(source) || !isBackendActive() || apostle == null || source == null
                || (apostle.level() != null && apostle.level().isClientSide())) {
            return false;
        }
        HurtFrame frame = findMatchingFrame(apostle, source);
        if (frame != null) {
            return frame.fullTier && !frame.targetProtected && frame.policy.bypassInvulnerability();
        }
        GuardGrade grade = resolveGrade(source);
        if (grade == GuardGrade.NONE) {
            return false;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.enabled() || !policy.bypassInvulnerability() || isTargetProtected(apostle, source, policy)) {
            return false;
        }
        return policy.isFullTier(grade);
    }

    public static boolean onGoetyApostleHurtHead(LivingEntity apostle, DamageSource source,
                                                 int currentModdedInvul, int currentObsidianInvul) {
        if (ACTIVE_APOSTLE_FRAME_COUNT.get() == 0 && !canPossiblyBeCounterSource(source)) {
            return false;
        }
        return pushApostleInvulFrame(
                CONTEXT.get().apostleHurtInvulStack, apostle, source, currentModdedInvul, currentObsidianInvul);
    }

    @Nullable
    public static int[] onGoetyApostleHurtReturn(LivingEntity apostle) {
        if (ACTIVE_APOSTLE_FRAME_COUNT.get() == 0) {
            return null;
        }
        return popApostleInvulFrame(CONTEXT.get().apostleHurtInvulStack, apostle);
    }

    public static void onGoetyApostleActuallyHurtHead(LivingEntity apostle, DamageSource source,
                                                      int currentModdedInvul, int currentObsidianInvul) {
        if (ACTIVE_APOSTLE_FRAME_COUNT.get() == 0 && !canPossiblyBeCounterSource(source)) {
            return;
        }
        pushApostleInvulFrame(
                CONTEXT.get().apostleActuallyHurtInvulStack, apostle, source, currentModdedInvul, currentObsidianInvul);
    }

    @Nullable
    public static int[] onGoetyApostleActuallyHurtReturn(LivingEntity apostle) {
        if (ACTIVE_APOSTLE_FRAME_COUNT.get() == 0) {
            return null;
        }
        return popApostleInvulFrame(CONTEXT.get().apostleActuallyHurtInvulStack, apostle);
    }

    private static boolean pushApostleInvulFrame(ArrayDeque<ApostleInvulFrame> stack,
                                                 @Nullable LivingEntity apostle,
                                                 @Nullable DamageSource source,
                                                 int currentModdedInvul,
                                                 int currentObsidianInvul) {
        if (apostle == null) {
            return false;
        }
        if (shouldBypassGoetyApostleInvul(apostle, source)) {
            stack.push(new ApostleInvulFrame(apostle, true, currentModdedInvul, currentObsidianInvul));
            ACTIVE_APOSTLE_FRAME_COUNT.incrementAndGet();
            return true;
        }
        if (hasApostleInvulFrame(stack, apostle)) {
            // 仅在同一使徒已存在外层穿透帧时压入非 null 占位帧，避免嵌套普通受击的 RETURN 误弹外层快照
            stack.push(new ApostleInvulFrame(apostle, false, 0, 0));
            ACTIVE_APOSTLE_FRAME_COUNT.incrementAndGet();
        }
        return false;
    }

    @Nullable
    private static int[] popApostleInvulFrame(ArrayDeque<ApostleInvulFrame> stack, @Nullable LivingEntity apostle) {
        if (apostle == null || stack.isEmpty()) {
            return null;
        }
        var it = stack.iterator();
        while (it.hasNext()) {
            ApostleInvulFrame frame = it.next();
            if (frame.apostle == apostle) {
                it.remove();
                decClamped(ACTIVE_APOSTLE_FRAME_COUNT);
                return frame.bypassed
                        ? new int[]{frame.savedModdedInvul, frame.savedObsidianInvul}
                        : null;
            }
        }
        return null;
    }

    private static boolean hasApostleInvulFrame(ArrayDeque<ApostleInvulFrame> stack, LivingEntity apostle) {
        if (stack.isEmpty()) {
            return false;
        }
        for (ApostleInvulFrame frame : stack) {
            if (frame.apostle == apostle) {
                return true;
            }
        }
        return false;
    }

    // ==================== 内部工具 ====================

    private static boolean evaluateTieredFlag(@Nullable DamageSource source,
                                              boolean requireFullTier,
                                              java.util.function.Predicate<PenetrationPolicy> featureCheck) {
        if (!canPossiblyBeCounterSource(source) || !isBackendActive() || source == null) {
            return false;
        }
        HurtFrame frame = findMatchingFrameBySource(source);
        if (frame != null) {
            if (frame.targetProtected || !featureCheck.test(frame.policy)) {
                return false;
            }
            return !requireFullTier || frame.fullTier;
        }
        GuardGrade grade = resolveGrade(source);
        if (grade == GuardGrade.NONE) {
            return false;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.enabled() || !featureCheck.test(policy)) {
            return false;
        }
        return requireFullTier ? policy.isFullTier(grade) : policy.isActiveFor(grade);
    }

    @Nullable
    private static HurtFrame findMatchingFrame(LivingEntity target, DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return null;
        }
        ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
        if (stack.isEmpty()) {
            return null;
        }
        for (HurtFrame frame : stack) {
            if (frame.target == target && frame.source == source) {
                return frame;
            }
        }
        return null;
    }

    @Nullable
    private static HurtFrame findMatchingFrameBySource(DamageSource source) {
        if (ACTIVE_HURT_FRAME_COUNT.get() == 0) {
            return null;
        }
        ArrayDeque<HurtFrame> stack = CONTEXT.get().activeFrames;
        if (stack.isEmpty()) {
            return null;
        }
        for (HurtFrame frame : stack) {
            if (frame.source == source) {
                return frame;
            }
        }
        return null;
    }

    @Nullable
    private static MobEffect lookupMobEffect(ResourceLocation id) {
        Function<ResourceLocation, @Nullable MobEffect> override = testEffectLookupOverride;
        if (override != null) {
            return override.apply(id);
        }
        return BuiltInRegistries.MOB_EFFECT.getOptional(id).orElse(null);
    }

    @Nullable
    private static LivingEntity resolveSourceLiving(DamageSource source) {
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
}
