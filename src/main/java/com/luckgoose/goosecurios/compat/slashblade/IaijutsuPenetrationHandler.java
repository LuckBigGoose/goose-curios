package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.mixin.LivingEntityPenetrationAccessor;
import com.luckgoose.goosecurios.mixin.MobEffectInstanceHiddenAccessor;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
            return new PenetrationPolicy(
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
        boolean postLivingDamageCaptured;
        float postLivingDamageAmount;
        float preSetHealth;
        boolean inFallbackApply;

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
            this.targetProtected = isTargetProtected(target, policy);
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
        final MobEffectInstance original;

        MagicAbsorbSwap(LivingEntity entity, MobEffectInstance original) {
            this.entity = entity;
            this.original = original;
        }
    }

    private static final class PlayerAttackFrame {
        final ServerPlayer attacker;
        final LivingEntity target;
        final GuardGrade grade;
        final PenetrationPolicy policy;
        final boolean fullTier;
        final boolean targetProtected;
        final float preHealth;
        boolean sawCounterHurt;

        PlayerAttackFrame(ServerPlayer attacker, LivingEntity target, GuardGrade grade, PenetrationPolicy policy) {
            this.attacker = attacker;
            this.target = target;
            this.grade = grade;
            this.policy = policy;
            this.fullTier = policy.isFullTier(grade);
            this.targetProtected = isTargetProtected(target, policy);
            this.preHealth = target.getHealth();
        }
    }

    private static final ThreadLocal<ArrayDeque<HurtFrame>> ACTIVE_FRAMES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<ArrayDeque<MagicAbsorbSwap>> MAGIC_SWAPS = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<ArrayDeque<PlayerAttackFrame>> PLAYER_ATTACK_FRAMES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Boolean> IN_TAG_CHECK = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<ArrayDeque<Player>> PROTECTED_PLAYER_HURT_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    @Nullable
    private static volatile PenetrationPolicy testPolicyOverride;
    @Nullable
    private static volatile Function<DamageSource, GuardGrade> testGradeResolver;
    @Nullable
    private static volatile Function<ResourceLocation, @Nullable MobEffect> testEffectLookupOverride;

    private static volatile boolean youkaiLookedUp;
    @Nullable
    private static Class<?> youkaiEntityClass;
    @Nullable
    private static Field youkaiCombatProgressField;
    @Nullable
    private static MethodHandle youkaiCombatProgressSetMh;

    private IaijutsuPenetrationHandler() {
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
        ACTIVE_FRAMES.get().clear();
        MAGIC_SWAPS.get().clear();
        PLAYER_ATTACK_FRAMES.get().clear();
        IN_TAG_CHECK.set(Boolean.FALSE);
        PROTECTED_PLAYER_HURT_STACK.get().clear();
    }

    /**
     * 服务端每个 tick 末尾及关服时的防御性兜底：若某次 hurt/attack 中途被外部模组抛异常打断，
     * Mixin 的 {@code @At("RETURN")} 不会执行，此处恢复残留的抗性/效果并清空 ThreadLocal，防止永久泄漏。
     */
    public static void cleanupLeakedThreadLocals() {
        ArrayDeque<MagicAbsorbSwap> swaps = MAGIC_SWAPS.get();
        if (!swaps.isEmpty()) {
            while (!swaps.isEmpty()) {
                MagicAbsorbSwap swap = swaps.pop();
                if (swap != null && swap.entity != null && swap.original != null) {
                    swap.entity.getActiveEffectsMap().put(MobEffects.DAMAGE_RESISTANCE, swap.original);
                }
            }
        }
        ArrayDeque<HurtFrame> frames = ACTIVE_FRAMES.get();
        if (!frames.isEmpty()) {
            while (!frames.isEmpty()) {
                HurtFrame frame = frames.pop();
                if (frame != null) {
                    restoreFrameEffects(frame);
                }
            }
        }
        ArrayDeque<PlayerAttackFrame> attackFrames = PLAYER_ATTACK_FRAMES.get();
        if (!attackFrames.isEmpty()) {
            attackFrames.clear();
        }
        ArrayDeque<Player> protectedStack = PROTECTED_PLAYER_HURT_STACK.get();
        if (!protectedStack.isEmpty()) {
            protectedStack.clear();
        }
        if (Boolean.TRUE.equals(IN_TAG_CHECK.get())) {
            IN_TAG_CHECK.set(Boolean.FALSE);
        }
    }

    /**
     * 判断当前伤害是否处于 {@link #onPlayerAttackReturn} 的受控反击兜底上下文中，
     * 避免 {@code Player.attack} 返回后 {@code state.onClick()} 已复位导致漏吃反击倍率。
     */
    public static boolean isInSyntheticPlayerAttackFallback(@Nullable ServerPlayer attacker, @Nullable DamageSource source) {
        if (attacker == null || source == null) {
            return false;
        }
        HurtFrame top = ACTIVE_FRAMES.get().peek();
        return top != null
                && top.ownedByDispatch
                && top.inFallbackApply
                && top.source == source
                && source.getEntity() == attacker;
    }

    private static void restoreLeakedMagicSwapsFor(@Nullable LivingEntity target) {
        if (target == null) {
            return;
        }
        ArrayDeque<MagicAbsorbSwap> swaps = MAGIC_SWAPS.get();
        if (swaps.isEmpty()) {
            return;
        }
        var it = swaps.iterator();
        while (it.hasNext()) {
            MagicAbsorbSwap swap = it.next();
            if (swap != null && swap.entity == target) {
                it.remove();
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
        if (target == null) {
            return true;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return true;
        }
        ResourceLocation typeId = resolveEntityTypeId(target);
        if (typeId == null) {
            return false;
        }
        if (typeId.getPath().toLowerCase(Locale.ROOT).contains("dummy")) {
            return true;
        }
        return IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.penetrationBlacklist());
    }

    private static boolean isGoetyApostleEntity(@Nullable LivingEntity target) {
        ResourceLocation id = resolveEntityTypeId(target);
        return GOETY_APOSTLE_ID.equals(id);
    }

    @Nullable
    private static ResourceLocation resolveEntityTypeId(@Nullable Entity entity) {
        if (entity == null || entity.getType() == null) {
            return null;
        }
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
    }

    public static boolean shouldWrapCounterHurt(@Nullable Entity target, @Nullable DamageSource source) {
        if (target == null || source == null || target.level() == null || target.level().isClientSide()) {
            return false;
        }
        LivingEntity living = resolveLivingTarget(target);
        if (living == null || !living.isAlive() || source.getEntity() == living) {
            return false;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.enabled()) {
            return false;
        }
        return policy.isActiveFor(resolveGrade(source));
    }

    /**
     * 统一包裹拔刀剑反击 SA 发起的 {@code target.hurt(source, amount)} 调用：
     * 在子类 {@code hurt()} 覆写运行之前压入 {@link HurtFrame}，以便：
     * <ol>
     *   <li>子类 {@code hurt()} 入口读取 {@code DamageSource.is(TagKey)} 时立即可见穿透标签；</li>
     *   <li>若子类在 {@code super.hurt()} 前强行对数压缩/压伤（如紫心刚玉影鬼、羽蛇神），在 {@code LivingEntity.hurt} 恢复原伤害；</li>
     *   <li>若子类完全短路 {@code hurt()} 拒不进入 {@code actuallyHurt()}（如钢铁守护者正面、鹿之精魂白天），受控直入真实 {@code actuallyHurt()} 管线（完整保留常驻星灵+星裂+默认树皮/纯化抗性）；</li>
     *   <li>若 {@code onLivingDamage} 之后又被硬限伤（如亚波伦、覆写 {@code setHealth}）截断，仅补齐已通过全部常驻防御后的差额。</li>
     * </ol>
     */
    public static boolean dispatchHurt(Entity rawTarget, DamageSource source, float rawAmount) {
        if (rawTarget == null || source == null || rawTarget.level() == null || rawTarget.level().isClientSide()) {
            return rawTarget != null && rawTarget.hurt(source, rawAmount);
        }
        LivingEntity living = resolveLivingTarget(rawTarget);
        if (living == null || !living.isAlive() || source.getEntity() == living || rawAmount <= 0.0F) {
            return rawTarget.hurt(source, rawAmount);
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        GuardGrade grade = resolveGrade(source);
        if (!policy.isActiveFor(grade)) {
            return rawTarget.hurt(source, rawAmount);
        }

        // 若已在更外层为同一目标与来源建帧，避免重复套娃
        HurtFrame existing = findMatchingFrame(living, source);
        if (existing != null) {
            return rawTarget.hurt(source, rawAmount);
        }

        markPlayerAttackSawHurt(living);

        HurtFrame frame = new HurtFrame(living, source, grade, policy, true, rawAmount);
        ArrayDeque<HurtFrame> stack = ACTIVE_FRAMES.get();
        stack.push(frame);
        try {
            boolean result = rawTarget.hurt(source, rawAmount);
            if (!frame.inFallbackApply && frame.fullTier && !frame.targetProtected && living.isAlive()) {
                // 子类 hurt() 完全短路未进入 actuallyHurt()（如钢铁守护者正面 220°、鹿之精魂白天、事件取消闪避）
                if (!frame.reachedActuallyHurt && !frame.postLivingDamageCaptured && policy.bypassInvulnerability()) {
                    if (runControlledActuallyHurtFallback(frame, living, source, rawAmount)) {
                        result = true;
                    }
                }
                // 已走完真实 actuallyHurt + onLivingDamage（已遵守常驻星灵/星裂/树皮/纯化抗性），但仍被亚波伦或 setHealth 覆写硬截断
                if (policy.bypassHardDamageCaps() && frame.postLivingDamageCaptured && living.isAlive()) {
                    if (applyPostCapResidualIfNeeded(frame, living, source)) {
                        result = true;
                    }
                }
            }
            return result;
        } finally {
            restoreLeakedMagicSwapsFor(living);
            restoreFrameEffects(frame);
            popFrame(stack, frame);
        }
    }

    private static boolean runControlledActuallyHurtFallback(HurtFrame frame, LivingEntity living,
                                                             DamageSource source, float rawAmount) {
        if (rawAmount <= 0.0F || !living.isAlive()) {
            return false;
        }
        frame.inFallbackApply = true;
        try {
            living.invulnerableTime = 0;
            float beforeHp = living.getHealth();
            float beforeAbsorb = living.getAbsorptionAmount();
            ((LivingEntityPenetrationAccessor) living).goose_curios$invokeActuallyHurt(source, rawAmount);
            boolean dealt = (living.getHealth() + living.getAbsorptionAmount()) < (beforeHp + beforeAbsorb - 1.0E-4F);
            if (dealt) {
                living.hurtDuration = 10;
                living.hurtTime = 10;
                if (source.getEntity() instanceof Player attackerPlayer) {
                    living.setLastHurtByPlayer(attackerPlayer);
                }
                if (living.isDeadOrDying()) {
                    living.die(source);
                }
            }
            return dealt;
        } finally {
            frame.inFallbackApply = false;
        }
    }

    private static boolean applyPostCapResidualIfNeeded(HurtFrame frame, LivingEntity living, DamageSource source) {
        float expectedPostDefenseLoss = frame.postLivingDamageAmount;
        if (expectedPostDefenseLoss <= RESIDUAL_LOSS_TOLERANCE) {
            // 常驻星灵之力 / 纯化抗性 / 0 伤事件取消后期望为 0：严格放手，严防跳级！
            return false;
        }
        float actualLoss = Math.max(0.0F, frame.preSetHealth - living.getHealth());
        float missing = expectedPostDefenseLoss - actualLoss;
        if (missing <= RESIDUAL_LOSS_TOLERANCE) {
            return false;
        }
        return applyResidualHealthDelta(living, source, missing, frame.policy.respectPhaseHealthLock());
    }

    /**
     * 将已通过全部常驻防御（常驻星灵之力 + 星裂 + 护甲 + 默认树皮/纯化抗性）校验的缺失扣血补齐到目标生命值：
     * 优先调用常规 {@code setHealth}，若子类覆写 {@code setHealth} 拒绝扣血，则回退至 {@code YoukaiEntity.combatProgress} 或 {@code DATA_HEALTH_ID}。
     */
    static boolean applyResidualHealthDelta(LivingEntity living, DamageSource source,
                                            float missingDamage, boolean respectPhaseHealthLock) {
        if (living == null || !living.isAlive() || missingDamage <= 0.0F) {
            return false;
        }
        float curHp = living.getHealth();
        if (curHp <= 0.0F) {
            return false;
        }
        float desiredHp = Math.max(0.0F, curHp - missingDamage);

        // 1. 先走常规 setHealth（亚波伦等仅在 onLivingDamage 截断的 Boss 在此即直接生效且正常触发转阶段）
        living.setHealth(desiredHp);
        float afterNormalSet = living.getHealth();
        if (afterNormalSet <= desiredHp + 0.05F) {
            finalizeKillIfZero(living, source);
            return true;
        }

        // 2. 子类覆写 setHealth() 强行拦截/截断：改走安全底层直写
        float forcedHp = desiredHp;
        if (respectPhaseHealthLock && curHp > 1.0F && forcedHp <= 0.0F) {
            // 首次硬穿直写保留 1 点血，允许依赖 tick 检测血量阈值的多阶段 Boss 正常触发转阶段动画
            forcedHp = 1.0F;
        }
        if (forcedHp >= afterNormalSet - 0.05F) {
            return afterNormalSet < curHp - 0.05F;
        }
        if (!trySetYoukaiCombatProgress(living, forcedHp)) {
            living.getEntityData().set(LivingEntityPenetrationAccessor.goose_curios$getDataHealthId(), forcedHp);
        }
        finalizeKillIfZero(living, source);
        return living.getHealth() < curHp - 0.05F;
    }

    private static void finalizeKillIfZero(LivingEntity living, DamageSource source) {
        if (source.getEntity() instanceof Player attackerPlayer) {
            living.setLastHurtByPlayer(attackerPlayer);
        }
        if (living.getHealth() <= 0.0F && !living.isRemoved()) {
            living.die(source);
        }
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
        if (target == null || source == null || target.level().isClientSide()
                || !target.isAlive() || source.getEntity() == target || amount <= 0.0F) {
            return;
        }
        HurtFrame existing = findMatchingFrame(target, source);
        if (existing != null) {
            existing.reachedLivingHurt = true;
            return;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        GuardGrade grade = resolveGrade(source);
        if (!policy.isActiveFor(grade)) {
            return;
        }
        markPlayerAttackSawHurt(target);
        HurtFrame frame = new HurtFrame(target, source, grade, policy, false, amount);
        frame.reachedLivingHurt = true;
        ACTIVE_FRAMES.get().push(frame);
    }

    /**
     * 恢复被子类 {@code hurt()} 在调用 {@code super.hurt()} 之前强行对数压缩或按比例压低的伤害（如紫心刚玉影鬼、羽蛇神）。
     */
    public static float restorePreHurtCompressedAmount(LivingEntity target, DamageSource source, float currentAmount) {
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
        ArrayDeque<HurtFrame> stack = ACTIVE_FRAMES.get();
        HurtFrame top = stack.peek();
        if (top == null || top.target != target || top.source != source || top.ownedByDispatch) {
            return;
        }
        try {
            if (!top.inFallbackApply && top.fullTier && !top.targetProtected
                    && top.policy.bypassHardDamageCaps() && top.postLivingDamageCaptured && target.isAlive()) {
                applyPostCapResidualIfNeeded(top, target, source);
            }
        } finally {
            restoreLeakedMagicSwapsFor(target);
            restoreFrameEffects(top);
            popFrame(stack, top);
        }
    }

    public static void onActuallyHurtHead(LivingEntity target, DamageSource source) {
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame != null) {
            frame.reachedActuallyHurt = true;
        }
    }

    /**
     * 恢复在子类 {@code actuallyHurt()} 入口被限伤截断（例如诡厄使徒 {@code ApostleDamageCap}）前的原始伤害。
     */
    public static float restorePreActuallyHurtCappedAmount(LivingEntity target, DamageSource source, float currentAmount) {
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
        HurtFrame frame = findMatchingFrame(target, source);
        if (frame != null) {
            restoreFrameEffects(frame);
        }
    }

    // ==================== 原版星灵之力（minecraft:resistance）精准临时剥离 ====================

    public static void onMagicAbsorbHead(LivingEntity target, DamageSource source) {
        if (target == null || source == null || target.level().isClientSide()) {
            return;
        }
        HurtFrame frame = findMatchingFrame(target, source);
        PenetrationPolicy policy;
        GuardGrade grade;
        if (frame != null) {
            policy = frame.policy;
            grade = frame.grade;
        } else {
            policy = PenetrationPolicy.fromConfig();
            grade = resolveGrade(source);
            if (!policy.isActiveFor(grade)) {
                return;
            }
        }
        if (frame != null ? frame.targetProtected : isTargetProtected(target, policy)) {
            return;
        }
        Map<MobEffect, MobEffectInstance> effectsMap = target.getActiveEffectsMap();
        MobEffectInstance current = effectsMap.get(MobEffects.DAMAGE_RESISTANCE);
        if (current == null) {
            return;
        }
        MobEffectInstance baseline = resolveEffectiveResistance(
                target, current, policy, IaijutsuPenetrationHandler::readHiddenEffect);
        if (baseline == current) {
            return;
        }
        MAGIC_SWAPS.get().push(new MagicAbsorbSwap(target, current));
        if (baseline == null) {
            effectsMap.remove(MobEffects.DAMAGE_RESISTANCE);
        } else {
            effectsMap.put(MobEffects.DAMAGE_RESISTANCE, baseline);
        }
    }

    public static void onMagicAbsorbReturn(LivingEntity target) {
        ArrayDeque<MagicAbsorbSwap> swaps = MAGIC_SWAPS.get();
        MagicAbsorbSwap top = swaps.peek();
        if (top == null || top.entity != target) {
            return;
        }
        swaps.pop();
        target.getActiveEffectsMap().put(MobEffects.DAMAGE_RESISTANCE, top.original);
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
        if (typeId != null && IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.preserveResistanceEntities())) {
            return top;
        }
        if (typeId != null && IaijutsuIroncladConfig.matchesEntityRule(typeId, policy.forceBypassResistanceEntities())) {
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
        HurtFrame frame = findMatchingFrame(entity, source);
        if (frame == null) {
            return;
        }
        restoreFrameEffects(frame);
        frame.postLivingDamageCaptured = true;
        frame.postLivingDamageAmount = Math.max(0.0F, returnedAmount);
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
        if (source == null || tag == null) {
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

        HurtFrame frame = findMatchingFrameBySource(source);
        if (frame != null) {
            if (!frame.fullTier || frame.targetProtected) {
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

        // 未通过 dispatchHurt / LivingEntity.hurt 建帧时（例如附属实体直调子类 hurt 入口检查标签）
        if (!PROTECTED_PLAYER_HURT_STACK.get().isEmpty() || Boolean.TRUE.equals(IN_TAG_CHECK.get())) {
            return false;
        }
        IN_TAG_CHECK.set(Boolean.TRUE);
        try {
            PenetrationPolicy policy = PenetrationPolicy.fromConfig();
            GuardGrade grade = resolveGrade(source);
            if (!policy.isFullTier(grade)) {
                return false;
            }
            if (isEeeabTag) {
                return policy.bypassHardDamageCaps();
            }
            return policy.bypassInvulnerability();
        } finally {
            IN_TAG_CHECK.set(Boolean.FALSE);
        }
    }

    // ==================== Player.hurt & Player.attack 辅助（无 @Redirect 零冲突） ====================

    public static void onPlayerHurtHead(Player player) {
        if (player != null && !player.level().isClientSide() && (player.isCreative() || player.isSpectator())) {
            PROTECTED_PLAYER_HURT_STACK.get().push(player);
        }
    }

    public static void onPlayerHurtReturn(Player player) {
        if (player != null && !player.level().isClientSide()) {
            ArrayDeque<Player> stack = PROTECTED_PLAYER_HURT_STACK.get();
            if (stack.peek() == player) {
                stack.pop();
            } else {
                stack.remove(player);
            }
        }
    }

    public static void onPlayerAttackHead(Player player, Entity rawTarget) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide()) {
            return;
        }
        LivingEntity living = resolveLivingTarget(rawTarget);
        if (living == null || !living.isAlive() || living == serverPlayer) {
            return;
        }
        if (!IaijutsuIroncladState.isEquipped(serverPlayer.getUUID())) {
            return;
        }
        IaijutsuIroncladState.PlayerData data = IaijutsuIroncladState.getOrCreate(serverPlayer.getUUID());
        boolean saAuth = data.isExecutingSaAuthorized();
        if (!SlashBladeCompat.isAuthorizedCounterAttack(serverPlayer, saAuth)) {
            return;
        }
        GuardGrade grade = data.executingSaGrade();
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.isActiveFor(grade)) {
            return;
        }
        PLAYER_ATTACK_FRAMES.get().push(new PlayerAttackFrame(serverPlayer, living, grade, policy));
    }

    public static void onPlayerAttackReturn(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || player.level().isClientSide()) {
            return;
        }
        ArrayDeque<PlayerAttackFrame> frames = PLAYER_ATTACK_FRAMES.get();
        PlayerAttackFrame top = frames.peek();
        if (top == null || top.attacker != serverPlayer) {
            return;
        }
        frames.pop();
        if (!top.sawCounterHurt && top.fullTier && !top.targetProtected
                && top.policy.bypassInvulnerability() && top.target.isAlive()
                && top.target.getHealth() >= top.preHealth - 0.01F) {
            float baseDmg = (float) Math.max(1.0D, serverPlayer.getAttributeValue(Attributes.ATTACK_DAMAGE));
            if (top.grade == GuardGrade.PERFECT_GUARD) {
                baseDmg *= 1.5F;
            }
            DamageSource src = serverPlayer.damageSources().playerAttack(serverPlayer);
            HurtFrame synthetic = new HurtFrame(top.target, src, top.grade, top.policy, true, baseDmg);
            ArrayDeque<HurtFrame> stack = ACTIVE_FRAMES.get();
            stack.push(synthetic);
            try {
                runControlledActuallyHurtFallback(synthetic, top.target, src, baseDmg);
                if (top.policy.bypassHardDamageCaps() && synthetic.postLivingDamageCaptured && top.target.isAlive()) {
                    applyPostCapResidualIfNeeded(synthetic, top.target, src);
                }
            } finally {
                restoreLeakedMagicSwapsFor(top.target);
                restoreFrameEffects(synthetic);
                popFrame(stack, synthetic);
            }
        }
    }

    private static void markPlayerAttackSawHurt(LivingEntity target) {
        PlayerAttackFrame top = PLAYER_ATTACK_FRAMES.get().peek();
        if (top != null && top.target == target) {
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
        if (defender == null || incomingSource == null) {
            return false;
        }
        ArrayDeque<HurtFrame> stack = ACTIVE_FRAMES.get();
        if (stack.isEmpty()) {
            return false;
        }
        for (HurtFrame frame : stack) {
            if (!frame.policy.immuneToCounterReflection() || frame.source == incomingSource) {
                continue;
            }
            ServerPlayer counterAttacker = resolveSourcePlayer(frame.source);
            if (counterAttacker == defender && frame.target != defender) {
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
        HurtFrame frame = ACTIVE_FRAMES.get().peek();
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
        HurtFrame frame = findMatchingFrame(apostle, source);
        if (frame != null) {
            return frame.fullTier && !frame.targetProtected && frame.policy.bypassInvulnerability();
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.enabled() || !policy.bypassInvulnerability() || isTargetProtected(apostle, policy)) {
            return false;
        }
        return policy.isFullTier(resolveGrade(source));
    }

    // ==================== 内部工具 ====================

    private static boolean evaluateTieredFlag(@Nullable DamageSource source,
                                              boolean requireFullTier,
                                              java.util.function.Predicate<PenetrationPolicy> featureCheck) {
        if (source == null) {
            return false;
        }
        HurtFrame frame = findMatchingFrameBySource(source);
        if (frame != null) {
            if (frame.targetProtected || !featureCheck.test(frame.policy)) {
                return false;
            }
            return !requireFullTier || frame.fullTier;
        }
        PenetrationPolicy policy = PenetrationPolicy.fromConfig();
        if (!policy.enabled() || !featureCheck.test(policy)) {
            return false;
        }
        GuardGrade grade = resolveGrade(source);
        return requireFullTier ? policy.isFullTier(grade) : policy.isActiveFor(grade);
    }

    @Nullable
    private static HurtFrame findMatchingFrame(LivingEntity target, DamageSource source) {
        for (HurtFrame frame : ACTIVE_FRAMES.get()) {
            if (frame.target == target && frame.source == source) {
                return frame;
            }
        }
        return null;
    }

    @Nullable
    private static HurtFrame findMatchingFrameBySource(DamageSource source) {
        for (HurtFrame frame : ACTIVE_FRAMES.get()) {
            if (frame.source == source) {
                return frame;
            }
        }
        return null;
    }

    private static void popFrame(ArrayDeque<HurtFrame> stack, HurtFrame frame) {
        if (stack.peek() == frame) {
            stack.pop();
        } else {
            stack.remove(frame);
        }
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
    private static ServerPlayer resolveSourcePlayer(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer sp) {
            return sp;
        }
        Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile proj && proj.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }
        if (direct instanceof TraceableEntity traceable && traceable.getOwner() instanceof ServerPlayer sp) {
            return sp;
        }
        return null;
    }
}
