package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IBlockSpell;
import com.Polarice3.Goety.api.magic.IBreathingSpell;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ITouchSpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.common.entities.projectiles.AbstractBeam;
import com.Polarice3.Goety.common.events.spell.GoetyEventFactory;
import com.Polarice3.Goety.common.items.magic.DarkWand;
import com.Polarice3.Goety.common.magic.Spell;
import com.Polarice3.Goety.common.magic.SpellStat;
import com.Polarice3.Goety.utils.SEHelper;
import com.Polarice3.Goety.utils.WandUtil;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 九魔·九厄：悬浮副魔杖扫描去重、联合吟唱（取最高吟唱时间）、同步齐射（含持续引导与功能聚晶）、
 * 投射物浮杖起点发射与准星汇聚、多人视觉同步管理器。
 */
public final class NineCalamitiesVolleyManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(NineCalamitiesVolleyManager.class);
    private static final double AIM_RAYCAST_RANGE = 64.0D;
    private static final double TOUCH_RAYCAST_RANGE = 12.0D;
    private static final double BLOCK_RAYCAST_RANGE = 24.0D;
    private static final int CHARGING_USE_DURATION_TICKS = 72000;

    /** Goety 版本兼容句柄（2.5.36.1 无 WandUtil.getStats 与 ISpell.spellCooldown(LivingEntity)，高版本具备）。 */
    @Nullable
    private static final MethodHandle WAND_UTIL_GET_STATS_HANDLE = findWandUtilGetStatsHandle();
    @Nullable
    private static final MethodHandle SPELL_COOLDOWN_ENTITY_HANDLE = findSpellCooldownEntityHandle();

    /**
     * Goety-Revelation / RevelationFix 兼容句柄（{@code GoetyClassNodeProcessor} 在 {@code Phase.BEFORE} 将
     * {@code ISpell.SpellResult} 改写为 {@code EventUtil.redirectSpellResult}，并注入 {@code LivingEntityEC} 禁魔状态）。
     */
    @Nullable
    private static final MethodHandle REVELATIONFIX_REDIRECT_SPELL_RESULT_HANDLE = findRevelationFixRedirectSpellResultHandle();
    @Nullable
    private static final Class<?> REVELATIONFIX_LIVING_EC_CLASS = findRevelationFixLivingEcClass();
    @Nullable
    private static final MethodHandle REVELATIONFIX_LIVING_EC_DATA_HANDLE = findRevelationFixLivingEcDataHandle();
    @Nullable
    private static final MethodHandle REVELATIONFIX_BAN_SPELLING_GETTER = findRevelationFixBanSpellingGetter();

    /** 记录是否已有精准的 {@code SpellResult / EventUtil.redirectSpellResult} {@code @Redirect} 接管过主手施法。 */
    private static volatile boolean mainSpellResultRedirectObserved;

    /** 兜底防线：当其他未知字节码处理器改写 {@code ISpell.SpellResult} 时，在 {@code MagicResults} 头/尾安全补标主手已释放。 */
    private static final ThreadLocal<Boolean> MAGIC_RESULTS_FALLBACK_ELIGIBLE = new ThreadLocal<>();

    /** 缓存每个法术类是否重写了 {@code useSpell}，避免 95% 普通法术在吟唱期产生额外开销。 */
    private static final ClassValue<Boolean> OVERRIDES_USE_SPELL = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                Method m = type.getMethod("useSpell",
                        ServerLevel.class, LivingEntity.class, ItemStack.class, int.class, SpellStat.class);
                Class<?> decl = m.getDeclaringClass();
                return decl != Spell.class && decl != ISpell.class;
            } catch (Throwable ignored) {
                return Boolean.FALSE;
            }
        }
    };

    /** 当前线程中正在代施法的副魔杖上下文（用于 WandUtil 代理与伤害/实体追踪）。 */
    private static final ThreadLocal<SecondaryExecutionContext> ACTIVE_SECONDARY_CTX = new ThreadLocal<>();

    /** 当前正在进行联合施法/引导的玩家会话（仅服务端）。 */
    private static final Map<UUID, CastSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();

    /** 每位玩家上次广播给追踪客户端的浮杖快照指纹，避免状态未变时发包。 */
    private static final Map<UUID, SyncFingerprint> LAST_SYNC_FINGERPRINTS = new ConcurrentHashMap<>();

    /** 客户端同步过来的本地玩家联合吟唱/副杖引导覆盖态（仅用于本地 getUseDuration 与 onUseTick 同步）。 */
    private static volatile int clientLocalChantOverrideTicks;
    private static volatile boolean clientLocalChantActive;
    private static volatile boolean clientLocalHasCharging;
    private static volatile boolean clientLocalSecondaryChanneling;

    private NineCalamitiesVolleyManager() {
    }

    public record SecondaryExecutionContext(
            UUID casterUuid,
            ItemStack wandStack,
            float damageScale,
            Vec3 launchPos,
            Vec3 aimPoint,
            long castNonce
    ) {
    }

    public record ResolvedFloatingWand(
            int hotbarSlot,
            ItemStack wandStack,
            IWand wand,
            ItemStack focusStack,
            ISpell spell,
            String wandItemId,
            String focusItemId,
            int effectiveChantTicks,
            int spellColorRgb
    ) {
    }

    private static final class LockedSecondary {
        final int hotbarSlot;
        final String wandItemId;
        final String focusItemId;
        final int formationIndex;
        final int formationTotal;
        final int spellColorRgb;
        final boolean isCharging;
        /** 按魔杖注册 ID 派生的稳定无敌帧通道键（同一副杖多次连击/多段实体共享同一 10-tick 通道，不同魔杖彼此独立）。 */
        final long channelKey;
        int coolCounter;
        int shotsFired;
        int everChargeSecondsCounter;
        boolean started;
        boolean useSpellTicked;
        boolean finished;

        LockedSecondary(ResolvedFloatingWand resolved, int formationIndex, int formationTotal) {
            this.hotbarSlot = resolved.hotbarSlot();
            this.wandItemId = resolved.wandItemId();
            this.focusItemId = resolved.focusItemId();
            this.formationIndex = formationIndex;
            this.formationTotal = formationTotal;
            this.spellColorRgb = resolved.spellColorRgb();
            this.isCharging = resolved.spell() instanceof IChargingSpell;
            this.channelKey = stableWandChannelKey(resolved.wandItemId());
        }
    }

    private static final class CastSession {
        final UUID playerUuid;
        final int mainSlot;
        final String mainWandItemId;
        @Nullable
        final String mainFocusItemId;
        ItemStack mainStack;
        final boolean mainIsCharging;
        final boolean hasChargingSecondary;
        final int effectiveChantTicks;
        final List<LockedSecondary> secondaries;
        boolean nonChargingFired;
        boolean channelingBroadcasted;
        boolean mainTriggerAttempted;
        boolean mainSpellFired;
        @Nullable Vec3 cachedAimPoint;
        int lastAimRaycastTick = Integer.MIN_VALUE;

        CastSession(UUID playerUuid, int mainSlot, ItemStack mainStack, boolean mainIsCharging,
                    boolean hasChargingSecondary, int effectiveChantTicks, List<LockedSecondary> secondaries) {
            this.playerUuid = playerUuid;
            this.mainSlot = mainSlot;
            this.mainStack = mainStack;
            this.mainWandItemId = getItemId(mainStack);
            this.mainFocusItemId = getFocusIdOrNull(mainStack);
            this.mainIsCharging = mainIsCharging;
            this.hasChargingSecondary = hasChargingSecondary;
            this.effectiveChantTicks = effectiveChantTicks;
            this.secondaries = secondaries;
        }

        boolean hasAnyCharging() {
            return mainIsCharging || hasChargingSecondary;
        }

        boolean needsHoldUsing() {
            return mainIsCharging || hasChargingSecondary || effectiveChantTicks > 0;
        }

        boolean matchesMainWand(@Nullable Player player, @Nullable ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            if (this.mainStack == stack) {
                return true;
            }
            if (player != null && player.getInventory().selected != this.mainSlot) {
                return false;
            }
            if (!this.mainWandItemId.isEmpty()
                    && this.mainWandItemId.equals(getItemId(stack))
                    && Objects.equals(this.mainFocusItemId, getFocusIdOrNull(stack))) {
                this.mainStack = stack;
                return true;
            }
            return false;
        }

        boolean matchesStackLoose(@Nullable ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return false;
            }
            if (this.mainStack == stack) {
                return true;
            }
            return !this.mainWandItemId.isEmpty()
                    && this.mainWandItemId.equals(getItemId(stack))
                    && Objects.equals(this.mainFocusItemId, getFocusIdOrNull(stack));
        }
    }

    private record SyncFingerprint(
            boolean active,
            List<String> keys,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks
    ) {
    }

    /** 快捷栏热路径零分配稳定性快照：主槽/9 格魔杖引用与 NBT 引用/冷却位掩码未变时直接跳过全量扫描。 */
    private static final class HotbarSteadyCache {
        int mainSlot = -1;
        final ItemStack[] stacks = new ItemStack[NineCalamitiesFormationMath.HOTBAR_SIZE];
        final net.minecraft.nbt.CompoundTag[] tags = new net.minecraft.nbt.CompoundTag[NineCalamitiesFormationMath.HOTBAR_SIZE];
        final net.minecraft.world.item.Item[] focusItems = new net.minecraft.world.item.Item[NineCalamitiesFormationMath.HOTBAR_SIZE];
        int foilMask;
        int cooldownMask;
        boolean chanting;
        boolean channeling;
        int chantTotalTicks;
        boolean populated;
    }

    private static final Map<UUID, HotbarSteadyCache> HOTBAR_STEADY_CACHES = new ConcurrentHashMap<>();

    // ==================== 线程上下文查询（供 Mixin 与事件使用） ====================

    @Nullable
    public static SecondaryExecutionContext getActiveSecondaryContext() {
        return ACTIVE_SECONDARY_CTX.get();
    }

    public static boolean isSecondaryCasting() {
        return ACTIVE_SECONDARY_CTX.get() != null;
    }

    public static ItemStack getOverriddenWand(@Nullable LivingEntity entity) {
        SecondaryExecutionContext ctx = ACTIVE_SECONDARY_CTX.get();
        if (ctx != null && entity != null && ctx.casterUuid().equals(entity.getUUID())) {
            return ctx.wandStack();
        }
        return ItemStack.EMPTY;
    }

    /**
     * 基于魔杖注册 ID 生成稳定的非零无敌帧通道键（FNV-1a 64-bit）。
     * 同一魔杖在快捷栏中连续施放或产生多段/多实体伤害时共享同一通道，不同种类魔杖彼此完全独立。
     */
    static long stableWandChannelKey(@Nullable String wandItemId) {
        if (wandItemId == null || wandItemId.isEmpty()) {
            return 1L;
        }
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < wandItemId.length(); i++) {
            hash ^= wandItemId.charAt(i);
            hash *= 0x100000001b3L;
        }
        return hash == 0L ? 1L : hash;
    }

    /**
     * 供 {@code GoetyAbstractBeamSecondaryMixin} 在副光束结算 {@code damageEntities} 期间临时压入副魔杖上下文，
     * 使其读取副魔杖自身附魔并携带 50% 副杖伤害倍率与独立无敌帧通道。
     */
    public static boolean enterSecondaryBeamDamageContext(@Nullable AbstractBeam beam) {
        if (beam == null || beam.level().isClientSide() || ACTIVE_SECONDARY_CTX.get() != null) {
            return false;
        }
        NineCalamitiesEventHandler.SecondaryEntityTag tag = NineCalamitiesEventHandler.peekSecondaryEntityTag(beam);
        if (tag == null || tag.casterUuid() == null) {
            return false;
        }
        ItemStack wandStack = ItemStack.EMPTY;
        LivingEntity owner = beam.getOwner();
        if (owner instanceof Player player) {
            wandStack = findHotbarWandByChannelKey(player, tag.castNonce());
        }
        Vec3 pos = beam.position();
        Vec3 aim = pos.add(beam.getLookAngle().scale(16.0D));
        ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                tag.casterUuid(), wandStack, tag.damageScale(), pos, aim, tag.castNonce()
        ));
        return true;
    }

    public static void exitSecondaryBeamDamageContext() {
        ACTIVE_SECONDARY_CTX.remove();
    }

    public static void setClientLocalChantState(boolean chanting, boolean channeling,
                                                int chantTotalTicks, boolean hasChargingFloating) {
        if (!chanting) {
            clearClientState();
            return;
        }
        clientLocalChantActive = true;
        clientLocalChantOverrideTicks = Math.max(0, chantTotalTicks);
        clientLocalSecondaryChanneling = channeling;
        if (channeling || hasChargingFloating) {
            clientLocalHasCharging = true;
        }
    }

    public static void setClientLocalChantState(boolean active, int chantTotalTicks) {
        setClientLocalChantState(active, false, chantTotalTicks, false);
    }

    public static void clearClientState() {
        clientLocalChantActive = false;
        clientLocalChantOverrideTicks = 0;
        clientLocalHasCharging = false;
        clientLocalSecondaryChanneling = false;
    }

    // ==================== 快捷栏扫描与双维度去重 ====================

    public static boolean isWandStack(@Nullable ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IWand;
    }

    public static int computeEffectiveChantTicks(LivingEntity caster, ItemStack wandStack, ISpell spell) {
        if (spell == null) {
            return 0;
        }
        if (spell instanceof IChargingSpell charging) {
            return Math.max(0, charging.castUp(caster, wandStack));
        }
        return Math.max(0, spell.castDuration(caster, wandStack));
    }

    public static int colorForWandAndSpell(@Nullable IWand wand, @Nullable ISpell spell) {
        SpellType spellType = spell != null ? spell.getSpellType() : null;
        if (spellType == null || spellType == SpellType.NONE) {
            spellType = wand != null ? wand.getSpellType() : SpellType.NONE;
        }
        return NineCalamitiesFormationMath.colorForSpellTypeName(spellType != null ? spellType.name() : null);
    }

    /**
     * 扫描玩家快捷栏（仅 0..8 槽，不看副手与背包 9..35），筛选唯一且有聚晶且不在冷却中的悬浮副魔杖。
     */
    public static List<ResolvedFloatingWand> collectFloatingWands(Player player, NineCalamitiesConfig.Params params) {
        if (player == null || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return List.of();
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!isWandStack(mainHand)) {
            return List.of();
        }
        int mainSlot = player.getInventory().selected;
        String mainWandId = getItemId(mainHand);
        ItemStack mainFocus = IWand.getFocus(mainHand);
        String mainFocusId = (mainFocus != null && !mainFocus.isEmpty()) ? getItemId(mainFocus) : null;

        List<NineCalamitiesFormationMath.HotbarWandCandidate> rawCandidates = new ArrayList<>(8);
        ResolvedFloatingWand[] bySlot = new ResolvedFloatingWand[NineCalamitiesFormationMath.HOTBAR_SIZE];

        for (int slot = 0; slot < NineCalamitiesFormationMath.HOTBAR_SIZE; slot++) {
            if (slot == mainSlot) {
                continue;
            }
            ItemStack stack = player.getInventory().items.get(slot);
            if (!isWandStack(stack)) {
                continue;
            }
            IWand wand = (IWand) stack.getItem();
            ItemStack focus = IWand.getFocus(stack);
            if (focus == null || focus.isEmpty() || !(focus.getItem() instanceof IFocus)) {
                continue;
            }
            ISpell spell = wand.getSpell(stack);
            if (spell == null) {
                continue;
            }
            String wandId = getItemId(stack);
            String focusId = getItemId(focus);
            boolean onCooldown = wand.isOnCooldown(player, stack);
            int effectiveChant = computeEffectiveChantTicks(player, stack, spell);

            rawCandidates.add(new NineCalamitiesFormationMath.HotbarWandCandidate(
                    slot, wandId, focusId, true, onCooldown, effectiveChant
            ));
            bySlot[slot] = new ResolvedFloatingWand(
                    slot, stack, wand, focus, spell, wandId, focusId,
                    effectiveChant, colorForWandAndSpell(wand, spell)
            );
        }

        List<NineCalamitiesFormationMath.HotbarWandCandidate> selected =
                NineCalamitiesFormationMath.selectUniqueSecondaryWands(
                        mainSlot, mainWandId, mainFocusId, rawCandidates,
                        params.maxWands(), params.focusBlacklist()
                );

        List<ResolvedFloatingWand> result = new ArrayList<>(selected.size());
        for (NineCalamitiesFormationMath.HotbarWandCandidate c : selected) {
            ResolvedFloatingWand resolved = bySlot[c.hotbarSlot()];
            if (resolved != null) {
                result.add(resolved);
            }
        }
        return result;
    }

    /**
     * 计算当前快捷栏中（含主手）联合施法预计的最高吟唱时间（tick）。
     */
    public static int computePreviewMaxChantTicks(Player player, NineCalamitiesConfig.Params params) {
        if (player == null || !isWandStack(player.getMainHandItem())) {
            return 0;
        }
        ItemStack mainHand = player.getMainHandItem();
        IWand mainWand = (IWand) mainHand.getItem();
        ISpell mainSpell = mainWand.getSpell(mainHand);
        int mainChant = mainSpell != null ? computeEffectiveChantTicks(player, mainHand, mainSpell) : 0;
        List<ResolvedFloatingWand> secondaries = collectFloatingWands(player, params);
        List<Integer> secChants = new ArrayList<>(secondaries.size());
        for (ResolvedFloatingWand sec : secondaries) {
            secChants.add(sec.effectiveChantTicks());
        }
        return NineCalamitiesFormationMath.computeMaxChantTicks(mainChant, secChants);
    }

    // ==================== DarkWand Mixin 钩子 ====================

    public static boolean isVolleyEligible(@Nullable Player player) {
        return player != null && NineCalamitiesEventHandler.hasNineCalamitiesRing(player);
    }

    /**
     * 在 {@code DarkWand.use()} 判断 {@code isNotInstant} 时接入：
     * <ul>
     *   <li>仅在主手施法且佩戴九魔·九厄时生效；</li>
     *   <li>计算含主手在内的本次最高吟唱时间 {@code T_max}；</li>
     *   <li>若同时触发千面戏谱【切招无前摇】且 {@code T_max > 0} 且灵魂充足，一次性跳过整组联合吟唱/引导前摇（非引导齐射直接瞬发，引导类主副杖齐开零前摇）；</li>
     *   <li>若 {@code T_max > 0} 未跳过，强制走读条分支（即使主手原本为瞬发）；</li>
     *   <li>服务端锁定本次 {@link CastSession} 并在 {@code startUsingItem} 前同步吟唱总时长至客户端。</li>
     * </ul>
     */
    public static boolean handleDarkWandUseIsNotInstant(
            IWand wand, ISpell spell, LivingEntity entity, ItemStack stack,
            Level level, Player player, boolean mainNotInstant
    ) {
        if (isSecondaryCasting() || spell == null || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return mainNotInstant;
        }
        if (player.getMainHandItem() != stack) {
            return mainNotInstant;
        }
        if (!wand.notTouch(spell)) {
            return mainNotInstant;
        }

        // 防御重复 ServerboundUseItemPacket 覆盖正在进行的联合吟唱/副引导会话
        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            CastSession existing = ACTIVE_SESSIONS.get(sp.getUUID());
            if (existing != null && sp.isUsingItem() && existing.matchesMainWand(sp, stack)) {
                return existing.needsHoldUsing();
            }
        }

        NineCalamitiesConfig.Params params = NineCalamitiesEventHandler.paramsFor(player);
        List<ResolvedFloatingWand> secondaries = collectFloatingWands(player, params);
        boolean mainIsCharging = spell instanceof IChargingSpell;
        boolean hasChargingSecondary = false;
        int mainEffectiveChant;
        if (mainIsCharging) {
            mainEffectiveChant = Math.max(0, ((IChargingSpell) spell).castUp(player, stack));
        } else {
            mainEffectiveChant = mainNotInstant ? Math.max(0, spell.castDuration(player, stack)) : 0;
        }

        List<Integer> secChants = new ArrayList<>(secondaries.size());
        for (ResolvedFloatingWand sec : secondaries) {
            secChants.add(sec.effectiveChantTicks());
            if (sec.spell() instanceof IChargingSpell) {
                hasChargingSecondary = true;
            }
        }
        int rawMaxChant = NineCalamitiesFormationMath.computeMaxChantTicks(mainEffectiveChant, secChants);
        int maxChant = rawMaxChant;

        // 联动千面戏谱：仅当联合最高前摇 > 0 且主魔杖灵魂足够起手时，才消耗一次诡术瞬切跳过整组联合前摇
        if (maxChant > 0 && PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.GOETY_FOCUS)) {
            int requiredSouls = Math.max(0, wand.SoulUse(player, stack));
            boolean hasSouls = player.getAbilities().instabuild
                    || requiredSouls <= 0
                    || SEHelper.getSoulsAmount(player, requiredSouls);
            if (hasSouls && PlaybookQuickSwapHooks.consumeQuickSwap(player, CombatStyle.GOETY_FOCUS)) {
                maxChant = 0;
                if (mainIsCharging) {
                    PlaybookQuickSwapHooks.armGoetyChargingBypass(player, stack, rawMaxChant);
                }
            }
        }

        boolean needsHoldUsing = mainIsCharging || hasChargingSecondary || maxChant > 0;

        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            List<LockedSecondary> locked = new ArrayList<>(secondaries.size());
            int total = secondaries.size();
            for (int i = 0; i < total; i++) {
                locked.add(new LockedSecondary(secondaries.get(i), i, total));
            }
            CastSession session = new CastSession(
                    sp.getUUID(), sp.getInventory().selected, stack, mainIsCharging, hasChargingSecondary, maxChant, locked
            );
            ACTIVE_SESSIONS.put(sp.getUUID(), session);

            if (needsHoldUsing) {
                // 在 player.startUsingItem 之前发送吟唱包，确保客户端在同步 USE 标志前已获知 T_max 与引导态
                broadcastFloatingState(sp, secondaries, true, false, maxChant, 0, false, 0);
            }
        } else if (level.isClientSide() && player.isLocalPlayer()) {
            setClientLocalChantState(needsHoldUsing, false, maxChant, hasChargingSecondary);
        }

        return needsHoldUsing;
    }

    /**
     * 主手 {@code DarkWand.MagicResults} 实际调用 {@code ISpell.SpellResult}（或 RevelationFix 改写后的
     * {@code EventUtil.redirectSpellResult}）时打标，防止主手因灵魂不足或禁魔哑火却触发副魔杖。
     */
    public static void markMainSpellFired(LivingEntity entity, ItemStack stack) {
        if (entity == null || entity.level().isClientSide() || isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(entity.getUUID());
        Player player = entity instanceof Player p ? p : null;
        if (session != null && session.matchesMainWand(player, stack)) {
            session.mainSpellFired = true;
        }
    }

    /** 标记已观察到精准的 {@code @Redirect} 接管主手 {@code SpellResult}，关闭兜底路径以免重复开销。 */
    public static void markMainSpellResultRedirectObserved() {
        if (!mainSpellResultRedirectObserved) {
            mainSpellResultRedirectObserved = true;
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
        }
    }

    /**
     * 兜底入口（仅在尚未观察到任何 {@code SpellResult @Redirect} 生效且存在活跃联合会话时执行）：
     * 在 {@code DarkWand.MagicResults} 扣除灵魂前检查主手是否具备释放条件，供 {@link #onMagicResultsReturn} 补标。
     */
    public static void onMagicResultsHead(IWand wand, ItemStack stack, Level level,
                                          LivingEntity entity, @Nullable ISpell spell) {
        if (mainSpellResultRedirectObserved || level == null || level.isClientSide()
                || isSecondaryCasting() || ACTIVE_SESSIONS.isEmpty()) {
            return;
        }
        if (!(entity instanceof ServerPlayer sp) || spell == null || stack == null || stack.getTag() == null) {
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(sp.getUUID());
        if (session == null || session.mainSpellFired || !session.matchesMainWand(sp, stack)) {
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
            return;
        }
        boolean canFire = !isSilencedByRevelationFix(sp)
                && (sp.isCreative() || SEHelper.getSoulsAmount(sp, wand.SoulUse(sp, stack)));
        if (canFire) {
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.set(Boolean.TRUE);
        } else {
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
        }
    }

    /** 兜底出口：若未知字节码处理器改写了 {@code ISpell.SpellResult} 导致 {@code @Redirect} 未命中，则在正常返回时补标主手已施法。 */
    public static void onMagicResultsReturn(ItemStack stack, Level level, LivingEntity entity) {
        if (mainSpellResultRedirectObserved || isSecondaryCasting()) {
            return;
        }
        Boolean eligible = MAGIC_RESULTS_FALLBACK_ELIGIBLE.get();
        if (eligible != null) {
            MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
            if (eligible && level != null && !level.isClientSide()) {
                markMainSpellFired(entity, stack);
            }
        }
    }

    /** 检查施法者是否处于 RevelationFix 的禁魔状态（{@code EntityExpandedContext.banAnySpelling > 0}）。 */
    public static boolean isSilencedByRevelationFix(@Nullable LivingEntity caster) {
        if (caster == null || REVELATIONFIX_LIVING_EC_CLASS == null
                || REVELATIONFIX_LIVING_EC_DATA_HANDLE == null
                || REVELATIONFIX_BAN_SPELLING_GETTER == null
                || !REVELATIONFIX_LIVING_EC_CLASS.isInstance(caster)) {
            return false;
        }
        try {
            Object ecData = REVELATIONFIX_LIVING_EC_DATA_HANDLE.invokeExact((Object) caster);
            return ecData != null && (int) REVELATIONFIX_BAN_SPELLING_GETTER.invokeExact(ecData) > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 委托调用 RevelationFix 的 {@code EventUtil.redirectSpellResult}（完整保留禁魔提示与符文反应堆修正）。 */
    public static void invokeRevelationFixRedirectSpellResult(
            ISpell targetSpell, ServerLevel serverLevel,
            LivingEntity caster, ItemStack wandStack, SpellStat stat) {
        MethodHandle handle = REVELATIONFIX_REDIRECT_SPELL_RESULT_HANDLE;
        if (handle != null) {
            try {
                handle.invokeExact(targetSpell, serverLevel, caster, wandStack, stat);
                return;
            } catch (Throwable t) {
                if (t instanceof RuntimeException re) {
                    throw re;
                }
                if (t instanceof Error err) {
                    throw err;
                }
                throw new RuntimeException(t);
            }
        }
        targetSpell.SpellResult(serverLevel, caster, wandStack, stat);
    }

    /**
     * 在 {@code DarkWand.use()} 结束时调用：
     * <ul>
     *   <li>若为纯瞬发联合施法（无引导副杖且 {@code T_max == 0}），主手 {@code MagicResults} 已执行，立刻齐射副魔杖；</li>
     *   <li>若主手非引导但存在引导/光束副杖且 {@code T_max == 0}，立即在按住当 tick 释放主手与非引导副杖，并无缝转入按住持续引导态；</li>
     *   <li>若因灵魂不足等原因未能进入 {@code startUsingItem}，立即清理挂起会话。</li>
     * </ul>
     */
    public static void onDarkWandUseReturn(Level level, Player player, ItemStack stack) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp) || isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(sp.getUUID());
        if (session == null || !session.matchesMainWand(sp, stack)) {
            return;
        }
        if (!session.needsHoldUsing()) {
            ACTIVE_SESSIONS.remove(sp.getUUID(), session);
            int fired = session.mainSpellFired ? fireAllSecondariesOnce(sp, session) : 0;
            syncCurrentState(sp, fired > 0, fired);
            return;
        }
        if (!sp.isUsingItem()) {
            // 灵魂不足等情况导致未成功进入 startUsingItem
            ACTIVE_SESSIONS.remove(sp.getUUID(), session);
            PlaybookQuickSwapHooks.clearGoetyChargingBypass(sp);
            syncCurrentState(sp, false, 0);
            return;
        }
        // 主手瞬发/无前摇 + 副魔杖含引导/光束：零延迟在点击当 tick 立即发射主手并启动副光束持续引导
        if (!session.mainIsCharging
                && session.hasChargingSecondary
                && session.effectiveChantTicks == 0
                && !session.mainTriggerAttempted) {
            activateSecondaryChannelingAfterMainCast(sp, session, stack, 0);
        }
    }

    /**
     * 为 {@code DarkWand.getUseDuration(ItemStack)} 提供覆盖后的联合最高吟唱时长：
     * <ul>
     *   <li>若主手自身为持续引导法术，保持原版 72000；</li>
     *   <li>若主手非引导但存在持续引导/光束副魔杖，返回 72000，使按住右键期间持续驱动副光束/引导法术；</li>
     *   <li>否则返回本次联合吟唱最高时长 {@code T_max}。</li>
     * </ul>
     */
    public static int resolveOverriddenUseDuration(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1;
        }
        boolean hasServerSessions = !ACTIVE_SESSIONS.isEmpty();
        boolean hasClientOverride = isClientDist()
                && (clientLocalHasCharging || clientLocalSecondaryChanneling
                || (clientLocalChantActive && clientLocalChantOverrideTicks > 0));
        if (!hasServerSessions && !hasClientOverride) {
            return -1;
        }
        if (stack.getItem() instanceof IWand wand && wand.getSpell(stack) instanceof IChargingSpell) {
            return -1;
        }
        if (hasServerSessions) {
            CastSession matched = null;
            for (CastSession session : ACTIVE_SESSIONS.values()) {
                if (!session.mainIsCharging && session.mainStack == stack) {
                    matched = session;
                    break;
                }
            }
            if (matched == null) {
                for (CastSession session : ACTIVE_SESSIONS.values()) {
                    if (!session.mainIsCharging && session.matchesStackLoose(stack)) {
                        matched = session;
                        break;
                    }
                }
            }
            if (matched != null) {
                if (matched.hasChargingSecondary) {
                    return CHARGING_USE_DURATION_TICKS;
                }
                if (matched.effectiveChantTicks > 0) {
                    return matched.effectiveChantTicks;
                }
            }
        }
        if (hasClientOverride && isClientLocalMainHandStack(stack)) {
            if (clientLocalHasCharging || clientLocalSecondaryChanneling) {
                return CHARGING_USE_DURATION_TICKS;
            }
            if (clientLocalChantActive && clientLocalChantOverrideTicks > 0) {
                return clientLocalChantOverrideTicks;
            }
        }
        return -1;
    }

    /**
     * 在 {@code DarkWand.onUseTick} 入口拦截：当非引导主手已经触发完毕并进入“仅副魔杖持续引导/光束”阶段时，
     * 接管每 tick 副引导驱动并取消原版 {@code DarkWand.onUseTick}，防止主手聚晶进入冷却触发 {@code cannotCast -> stopUsingItem} 强行中断副光束。
     */
    public static boolean handleOnUseTickHead(Level level, LivingEntity entity, ItemStack stack, int remainingUseDuration) {
        if (entity == null || stack == null || stack.isEmpty() || isSecondaryCasting()) {
            return false;
        }
        if (level.isClientSide()) {
            if (isClientDist()
                    && clientLocalSecondaryChanneling
                    && entity instanceof Player p
                    && p.isLocalPlayer()
                    && p.getMainHandItem() == stack
                    && stack.getItem() instanceof IWand wand
                    && !(wand.getSpell(stack) instanceof IChargingSpell)) {
                return true;
            }
            return false;
        }
        if (!(entity instanceof ServerPlayer sp)) {
            return false;
        }
        CastSession session = ACTIVE_SESSIONS.get(sp.getUUID());
        if (session == null || session.mainIsCharging || !session.hasChargingSecondary || !session.mainTriggerAttempted) {
            return false;
        }
        if (!sp.isAlive()
                || !NineCalamitiesEventHandler.hasNineCalamitiesRing(sp)
                || !session.matchesMainWand(sp, stack)) {
            ACTIVE_SESSIONS.remove(sp.getUUID(), session);
            stopStartedChargingSecondaries(sp, session, 0);
            sp.stopUsingItem();
            syncCurrentState(sp, false, 0);
            return true;
        }
        int castTime = Math.max(0, stack.getUseDuration() - remainingUseDuration);
        tickChargingSecondaries(sp, session, castTime);
        if (!hasRemainingActiveChargingSecondaries(session)) {
            ACTIVE_SESSIONS.remove(sp.getUUID(), session);
            syncCurrentState(sp, false, 0);
            sp.stopUsingItem();
        }
        return true;
    }

    /**
     * 在 {@code DarkWand.onUseTick} 中判断 {@code isNotInstant}：若当前处于联合吟唱或副引导会话，则强制视为非瞬发。
     */
    public static boolean hasActiveChantSession(LivingEntity entity, ItemStack stack) {
        if (entity == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!entity.level().isClientSide()) {
            CastSession session = ACTIVE_SESSIONS.get(entity.getUUID());
            Player player = entity instanceof Player p ? p : null;
            return session != null && session.matchesMainWand(player, stack) && session.needsHoldUsing();
        }
        if (isClientDist()
                && (clientLocalHasCharging || clientLocalSecondaryChanneling
                || (clientLocalChantActive && clientLocalChantOverrideTicks > 0))) {
            return entity instanceof Player p && p.isLocalPlayer() && p.getMainHandItem() == stack;
        }
        return false;
    }

    /**
     * 在 {@code DarkWand.onUseTick} 中覆写持续引导主手法术的 {@code castUp} 前摇为联合最高吟唱时间（双端一致）。
     */
    public static int resolveChargingCastUp(LivingEntity entity, ItemStack stack, int originalCastUp) {
        if (entity == null || entity.level() == null) {
            return originalCastUp;
        }
        if (!entity.level().isClientSide()) {
            UUID uuid = entity.getUUID();
            if (uuid == null) {
                return originalCastUp;
            }
            CastSession session = ACTIVE_SESSIONS.get(uuid);
            Player player = entity instanceof Player p ? p : null;
            if (session != null && session.mainIsCharging && session.matchesMainWand(player, stack)) {
                return Math.max(originalCastUp, session.effectiveChantTicks);
            }
            return originalCastUp;
        }
        if (isClientDist() && clientLocalChantActive && clientLocalChantOverrideTicks > 0
                && entity instanceof Player p && p.isLocalPlayer() && p.getMainHandItem() == stack) {
            return Math.max(originalCastUp, clientLocalChantOverrideTicks);
        }
        return originalCastUp;
    }

    /**
     * {@code DarkWand.onUseTick} 尾部驱动：吟唱蓄力粒子 + 依赖 {@code useSpell} 的非引导副杖驱动 + 到达 {@code T_max} 后的同步齐射/副引导激活。
     */
    public static void onServerUseTick(ServerPlayer player, ItemStack mainStack, int remainingUseDuration) {
        if (isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null || !session.matchesMainWand(player, mainStack)) {
            return;
        }
        int castTime = Math.max(0, mainStack.getUseDuration() - remainingUseDuration);

        // 吟唱蓄力阶段：每 4 tick 在悬浮魔杖位置散发蓄能粒子，并同步驱动依赖 useSpell 的非引导副杖（如地震/散射法杖/照明等）
        if (castTime < session.effectiveChantTicks) {
            if (castTime % 4 == 0) {
                emitChantParticles(player, session, castTime);
            }
            if (castTime > 0) {
                tickNonChargingUseSpells(player, session, castTime);
            }
            return;
        }

        if (session.mainIsCharging) {
            // 主手为持续引导类：达到统一前摇 T_max 后激活副魔杖
            if (!session.nonChargingFired) {
                session.nonChargingFired = true;
                int firedNonCharging = fireNonChargingSecondaries(player, session);
                if (!session.channelingBroadcasted) {
                    session.channelingBroadcasted = true;
                    List<ResolvedFloatingWand> liveWands = collectFloatingWands(player, NineCalamitiesConfig.Params.fromConfig());
                    broadcastFloatingState(player, liveWands, true, true,
                            session.effectiveChantTicks, castTime, firedNonCharging > 0, firedNonCharging);
                }
            }
            tickChargingSecondaries(player, session, castTime);
        } else if (session.hasChargingSecondary && !session.mainTriggerAttempted) {
            // 主手非引导但副魔杖含引导/光束：联合吟唱已满 T_max，立刻释放主手与非引导副杖，并切入副引导持续态
            activateSecondaryChannelingAfterMainCast(player, session, mainStack, castTime);
        }
    }

    /**
     * {@code DarkWand.finishUsingItem} 完成时触发：主手已释放（100%），同步释放所有副魔杖（50%）。
     */
    public static void onServerFinishUsing(ServerPlayer player, ItemStack mainStack) {
        if (isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null || !session.matchesMainWand(player, mainStack)) {
            return;
        }
        ACTIVE_SESSIONS.remove(player.getUUID(), session);
        if (session.hasAnyCharging()) {
            stopStartedChargingSecondaries(player, session, mainStack.getUseDuration());
            stopTickedNonChargingSecondaries(player, session, mainStack.getUseDuration());
            syncCurrentState(player, false, 0);
            return;
        }
        int fired = session.mainSpellFired ? fireAllSecondariesOnce(player, session) : 0;
        if (!session.mainSpellFired) {
            stopTickedNonChargingSecondaries(player, session, mainStack.getUseDuration());
        }
        syncCurrentState(player, fired > 0, fired);
    }

    /**
     * {@code DarkWand.releaseUsing} 松手打断/结束引导时调用：收尾所有已启动的副引导法术并结算冷却。
     */
    public static void onServerReleaseUsing(ServerPlayer player, ItemStack mainStack, int timeLeft) {
        if (isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null || !session.matchesMainWand(player, mainStack)) {
            return;
        }
        // 在移除 session 前读取统一吟唱时长，避免提前松手时 getUseDuration() 跌回主杖原值导致 castTime 变负或归零
        int castTime = Math.max(0, mainStack.getUseDuration() - timeLeft);
        ACTIVE_SESSIONS.remove(player.getUUID(), session);
        stopStartedChargingSecondaries(player, session, castTime);
        stopTickedNonChargingSecondaries(player, session, castTime);
        syncCurrentState(player, false, 0);
    }

    /**
     * 主手为触摸类（{@link ITouchSpell}）或方块类（{@link IBlockSpell}）成功施法后，同步触发瞬发副魔杖齐射。
     * 仅允许同样无需吟唱（{@code effectiveChantTicks == 0} 且非引导类）的副魔杖参与，防止借零前摇触摸/方块法术白嫖长吟唱法术。
     */
    public static void onServerTouchOrBlockMainCast(ServerPlayer player, ItemStack mainStack) {
        if (isSecondaryCasting() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return;
        }
        if (player.getMainHandItem() != mainStack) {
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        List<ResolvedFloatingWand> secondaries = collectFloatingWands(player, params);
        if (secondaries.isEmpty()) {
            return;
        }
        List<ResolvedFloatingWand> instantSecondaries = new ArrayList<>(secondaries.size());
        for (ResolvedFloatingWand sec : secondaries) {
            if (!(sec.spell() instanceof IChargingSpell) && sec.effectiveChantTicks() == 0) {
                instantSecondaries.add(sec);
            }
        }
        if (instantSecondaries.isEmpty()) {
            return;
        }
        List<LockedSecondary> locked = new ArrayList<>(instantSecondaries.size());
        for (int i = 0; i < instantSecondaries.size(); i++) {
            locked.add(new LockedSecondary(instantSecondaries.get(i), i, instantSecondaries.size()));
        }
        CastSession oneShot = new CastSession(player.getUUID(), player.getInventory().selected, mainStack, false, false, 0, locked);
        int fired = fireAllSecondariesOnce(player, oneShot);
        if (fired > 0) {
            syncCurrentState(player, true, fired);
        }
    }

    // ==================== 副魔杖执行与投射物汇聚 ====================

    private static int fireAllSecondariesOnce(ServerPlayer player, CastSession session) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)
                || isSilencedByRevelationFix(player)) {
            return 0;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        Vec3 aimPoint = raycastAimPoint(player.serverLevel(), player, AIM_RAYCAST_RANGE);
        int fired = 0;
        boolean[] soulsChanged = {false};
        for (LockedSecondary sec : session.secondaries) {
            if (sec.finished) {
                continue;
            }
            if (executeSingleSecondary(player, sec, params, aimPoint, true, soulsChanged)) {
                sec.finished = true;
                fired++;
            }
        }
        if (soulsChanged[0]) {
            SEHelper.sendSEUpdatePacket(player);
        }
        NineCalamitiesEventHandler.flushCastBonusSyncIfDirty(player);
        return fired;
    }

    private static int fireNonChargingSecondaries(ServerPlayer player, CastSession session) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)
                || isSilencedByRevelationFix(player)) {
            return 0;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        Vec3 aimPoint = raycastAimPoint(player.serverLevel(), player, AIM_RAYCAST_RANGE);
        int fired = 0;
        boolean[] soulsChanged = {false};
        for (LockedSecondary sec : session.secondaries) {
            if (sec.isCharging || sec.finished) {
                continue;
            }
            if (executeSingleSecondary(player, sec, params, aimPoint, false, soulsChanged)) {
                sec.finished = true;
                fired++;
            }
        }
        if (soulsChanged[0]) {
            SEHelper.sendSEUpdatePacket(player);
        }
        NineCalamitiesEventHandler.flushCastBonusSyncIfDirty(player);
        return fired;
    }

    /**
     * 非引导主手完成联合前摇后，触发一次主手施法并无缝进入副魔杖持续引导/光束阶段。
     */
    private static void activateSecondaryChannelingAfterMainCast(ServerPlayer player, CastSession session,
                                                                 ItemStack mainStack, int castTime) {
        session.mainTriggerAttempted = true;
        triggerMainHandSpellForSecondaryChannel(player, mainStack, castTime);
        if (!session.mainSpellFired) {
            // 主手未成功释放（例如灵魂不足或被事件取消），终止本次副魔杖引导会话
            ACTIVE_SESSIONS.remove(player.getUUID(), session);
            stopTickedNonChargingSecondaries(player, session, castTime);
            player.stopUsingItem();
            syncCurrentState(player, false, 0);
            return;
        }
        int firedNonCharging = 0;
        if (!session.nonChargingFired) {
            session.nonChargingFired = true;
            firedNonCharging = fireNonChargingSecondaries(player, session);
        }
        if (!session.channelingBroadcasted) {
            session.channelingBroadcasted = true;
            List<ResolvedFloatingWand> liveWands = collectFloatingWands(player, NineCalamitiesConfig.Params.fromConfig());
            broadcastFloatingState(player, liveWands, true, true,
                    session.effectiveChantTicks, castTime, firedNonCharging > 0 || session.hasChargingSecondary,
                    Math.max(1, firedNonCharging));
        }
        tickChargingSecondaries(player, session, castTime);
        if (!hasRemainingActiveChargingSecondaries(session)) {
            ACTIVE_SESSIONS.remove(player.getUUID(), session);
            syncCurrentState(player, false, 0);
            player.stopUsingItem();
        }
    }

    private static void triggerMainHandSpellForSecondaryChannel(ServerPlayer player, ItemStack mainStack, int castTime) {
        if (!(mainStack.getItem() instanceof DarkWand darkWand)) {
            return;
        }
        ISpell spell = GoetyEventFactory.onCastSpell(player, darkWand.getSpell(mainStack));
        if (spell == null || (spell instanceof IChargingSpell) || !darkWand.notTouch(spell)) {
            return;
        }
        if (darkWand.cannotCast(player, mainStack, spell)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (castTime == 0) {
            // 瞬发或无前摇跳过吟唱时补调一次 startSpell（对未重写的普通法术为空操作，使火焰风暴/虚空裂隙等生效）
            spell.startSpell(level, player, mainStack, resolveSpellStats(player, spell));
        }
        darkWand.MagicResults(mainStack, level, player, spell);
    }

    private static boolean hasRemainingActiveChargingSecondaries(CastSession session) {
        for (int i = 0, n = session.secondaries.size(); i < n; i++) {
            LockedSecondary s = session.secondaries.get(i);
            if (s.isCharging && !s.finished) {
                return true;
            }
        }
        return false;
    }

    private static void tickNonChargingUseSpells(ServerPlayer player, CastSession session, int castTime) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        ServerLevel level = player.serverLevel();
        Vec3 aimPoint = null;
        for (LockedSecondary sec : session.secondaries) {
            if (sec.isCharging || sec.finished) {
                continue;
            }
            ItemStack wandStack = resolveLockedWandStack(player, sec);
            if (wandStack.isEmpty()) {
                continue;
            }
            IWand wand = (IWand) wandStack.getItem();
            ISpell spell = wand.getSpell(wandStack);
            if (spell == null || (spell instanceof IChargingSpell) || !overridesUseSpell(spell)) {
                continue;
            }
            int secDuration = Math.max(1, spell.castDuration(player, wandStack));
            int startOffset = Math.max(0, session.effectiveChantTicks - secDuration);
            if (castTime <= startOffset) {
                continue;
            }
            int scaledCost = computeScaledSoulCost(player, wand, wandStack, params);
            if (!player.isCreative() && scaledCost > 0 && !SEHelper.getSoulsAmount(player, scaledCost)) {
                continue;
            }
            if (aimPoint == null) {
                aimPoint = raycastAimPoint(level, player, AIM_RAYCAST_RANGE);
            }
            Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
            float dmgScale = (float) params.secondaryDamageMultiplier();
            ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                    player.getUUID(), wandStack, dmgScale, launchPos, aimPoint, sec.channelKey
            ));
            try {
                if (wand.cannotCast(player, wandStack, spell)) {
                    continue;
                }
                int secCastTime = Math.max(1, castTime - startOffset);
                SpellStat stats = resolveSpellStats(player, spell);
                spell.useSpell(level, player, wandStack, secCastTime, stats);
                sec.useSpellTicked = true;
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary useSpell tick failed for wand {}: {}", sec.wandItemId, t.toString());
            } finally {
                ACTIVE_SECONDARY_CTX.remove();
            }
        }
    }

    private static void stopTickedNonChargingSecondaries(ServerPlayer player, CastSession session, int castTime) {
        ServerLevel level = player.serverLevel();
        for (LockedSecondary sec : session.secondaries) {
            if (sec.isCharging || sec.finished || !sec.useSpellTicked) {
                continue;
            }
            sec.useSpellTicked = false;
            ItemStack wandStack = resolveLockedWandStack(player, sec);
            if (wandStack.isEmpty()) {
                continue;
            }
            IWand wand = (IWand) wandStack.getItem();
            ISpell spell = wand.getSpell(wandStack);
            if (spell == null) {
                continue;
            }
            ItemStack focus = IWand.getFocus(wandStack);
            Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
            ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                    player.getUUID(), wandStack, (float) NineCalamitiesConfig.Params.fromConfig().secondaryDamageMultiplier(),
                    launchPos, player.getEyePosition().add(player.getLookAngle().scale(16.0D)), sec.channelKey
            ));
            try {
                spell.stopSpell(level, player, wandStack, focus, castTime, resolveSpellStats(player, spell));
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary non-charging stop failed for wand {}: {}", sec.wandItemId, t.toString());
            } finally {
                ACTIVE_SECONDARY_CTX.remove();
            }
        }
    }

    private static void tickChargingSecondaries(ServerPlayer player, CastSession session, int castTime) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return;
        }
        if (isSilencedByRevelationFix(player)) {
            stopStartedChargingSecondaries(player, session, castTime);
            return;
        }
        if (!hasRemainingActiveChargingSecondaries(session)) {
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        ServerLevel level = player.serverLevel();
        Vec3 aimPoint = session.cachedAimPoint;
        if (aimPoint == null || (castTime - session.lastAimRaycastTick) >= 2 || castTime < session.lastAimRaycastTick) {
            aimPoint = raycastAimPoint(level, player, AIM_RAYCAST_RANGE);
            session.cachedAimPoint = aimPoint;
            session.lastAimRaycastTick = castTime;
        }
        boolean soulsChanged = false;

        for (LockedSecondary sec : session.secondaries) {
            if (!sec.isCharging || sec.finished) {
                continue;
            }
            ItemStack wandStack = resolveLockedWandStack(player, sec);
            if (wandStack.isEmpty()) {
                sec.finished = true;
                discardOwnedSecondaryBeams(level, player, sec.channelKey);
                continue;
            }
            IWand wand = (IWand) wandStack.getItem();
            ISpell spell = wand.getSpell(wandStack);
            if (!(spell instanceof IChargingSpell charging)) {
                sec.finished = true;
                discardOwnedSecondaryBeams(level, player, sec.channelKey);
                continue;
            }

            Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
            float dmgScale = (float) params.secondaryDamageMultiplier();

            ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                    player.getUUID(), wandStack, dmgScale, launchPos, aimPoint, sec.channelKey
            ));
            try {
                // 在副魔杖上下文内判定 cannotCast，确保 conditionsMet 通过 WandUtil.findFocus 读取副魔杖聚晶而非主手
                if (wand.cannotCast(player, wandStack, spell)) {
                    sec.finished = true;
                    discardOwnedSecondaryBeams(level, player, sec.channelKey);
                    continue;
                }
                SpellStat stats = resolveSpellStats(player, spell);
                if (!sec.started) {
                    sec.started = true;
                    charging.startSpell(level, player, wandStack, stats);
                    SoundEvent castSound = spell.CastingSound(player);
                    if (castSound != null) {
                        level.playSound(null, launchPos.x, launchPos.y, launchPos.z,
                                castSound, SoundSource.PLAYERS, Math.min(0.45F, spell.castingVolume() * 0.65F),
                                Mth.clamp(spell.castingPitch() + 0.06F, 0.5F, 2.0F));
                    }
                }
                int secCastTime = Math.max(1, castTime - session.effectiveChantTicks + charging.castUp(player, wandStack));
                spell.useSpell(level, player, wandStack, secCastTime, stats);

                sec.coolCounter++;
                int interval = Math.max(1, charging.Cooldown(player, wandStack, sec.shotsFired));
                if (sec.coolCounter >= interval) {
                    sec.coolCounter = 0;

                    boolean shouldDeductSoul = true;
                    if (charging.everCharge()) {
                        shouldDeductSoul = (sec.everChargeSecondsCounter == 0);
                        sec.everChargeSecondsCounter = (sec.everChargeSecondsCounter + 1) % 20;
                    }

                    int scaledCost = computeScaledSoulCost(player, wand, wandStack, params);
                    if (!player.isCreative() && scaledCost > 0 && !SEHelper.getSoulsAmount(player, scaledCost)) {
                        sec.finished = true;
                        ItemStack focus = IWand.getFocus(wandStack);
                        spell.stopSpell(level, player, wandStack, focus, secCastTime, stats);
                        discardOwnedSecondaryBeams(level, player, sec.channelKey);
                        applyChargingStopCooldown(player, wandStack, focus, charging, sec.shotsFired);
                        continue;
                    }
                    if (shouldDeductSoul && !player.isCreative() && scaledCost > 0) {
                        SEHelper.decreaseSouls(player, scaledCost);
                        soulsChanged = true;
                    }

                    int maxShots = charging.shotsNumber(player, wandStack);
                    if (maxShots > 0) {
                        sec.shotsFired++;
                    }
                    boolean enteredScope = com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge
                            .enterActiveSpellScope(player, spell);
                    try {
                        spell.SpellResult(level, player, wandStack, stats);
                    } finally {
                        if (enteredScope) {
                            com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge.exitActiveSpellScope();
                        }
                    }
                    if (spell instanceof IBreathingSpell) {
                        emitBreathParticlesFromLaunch(level, player, spell, launchPos, aimPoint);
                    }
                    NineCalamitiesEventHandler.recordSpellCastFromVolley(player, spell, wandStack, false);
                    emitBurstParticles(level, launchPos, sec.spellColorRgb, 3);

                    if (maxShots > 0 && sec.shotsFired >= maxShots) {
                        sec.finished = true;
                        ItemStack focus = IWand.getFocus(wandStack);
                        spell.stopSpell(level, player, wandStack, focus, secCastTime, stats);
                        discardOwnedSecondaryBeams(level, player, sec.channelKey);
                        int fullCd = resolveSpellCooldown(player, spell);
                        if (focus != null && !focus.isEmpty() && fullCd > 0) {
                            SEHelper.addCooldown(player, focus.getItem(), fullCd);
                        }
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary charging tick failed for wand {}: {}", sec.wandItemId, t.toString());
                sec.finished = true;
                discardOwnedSecondaryBeams(level, player, sec.channelKey);
            } finally {
                ACTIVE_SECONDARY_CTX.remove();
            }
        }
        if (soulsChanged) {
            SEHelper.sendSEUpdatePacket(player);
        }
        NineCalamitiesEventHandler.flushCastBonusSyncIfDirty(player);
    }

    private static void stopStartedChargingSecondaries(ServerPlayer player, CastSession session, int castTime) {
        ServerLevel level = player.serverLevel();
        boolean anyStarted = false;
        for (LockedSecondary sec : session.secondaries) {
            if (!sec.isCharging || !sec.started || sec.finished) {
                continue;
            }
            sec.finished = true;
            anyStarted = true;
            ItemStack wandStack = resolveLockedWandStack(player, sec);
            if (wandStack.isEmpty()) {
                continue;
            }
            IWand wand = (IWand) wandStack.getItem();
            ISpell spell = wand.getSpell(wandStack);
            if (!(spell instanceof IChargingSpell charging)) {
                continue;
            }
            ItemStack focus = IWand.getFocus(wandStack);
            Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
            ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                    player.getUUID(), wandStack, (float) NineCalamitiesConfig.Params.fromConfig().secondaryDamageMultiplier(),
                    launchPos, player.getEyePosition().add(player.getLookAngle().scale(16.0D)), sec.channelKey
            ));
            try {
                spell.stopSpell(level, player, wandStack, focus, castTime, resolveSpellStats(player, spell));
                applyChargingStopCooldown(player, wandStack, focus, charging, sec.shotsFired);
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary charging stop failed for wand {}: {}", sec.wandItemId, t.toString());
            } finally {
                ACTIVE_SECONDARY_CTX.remove();
            }
        }
        if (anyStarted) {
            discardAllOwnedSecondaryBeams(level, player, session.secondaries);
        }
    }

    private static void applyChargingStopCooldown(ServerPlayer player, ItemStack wandStack, ItemStack focus,
                                                  IChargingSpell charging, int shotsFired) {
        if (focus == null || focus.isEmpty()) {
            return;
        }
        int baseCd = resolveSpellCooldown(player, charging);
        if (baseCd <= 0) {
            return;
        }
        int maxShots = charging.shotsNumber(player, wandStack);
        if (maxShots > 0) {
            if (shotsFired > 0) {
                float ratio = Math.min(1.0F, (float) shotsFired / (float) maxShots);
                int cd = Mth.floor(baseCd * ratio);
                if (cd > 0) {
                    SEHelper.addCooldown(player, focus.getItem(), cd);
                }
            }
        } else {
            SEHelper.addCooldown(player, focus.getItem(), baseCd);
        }
    }

    private static boolean executeSingleSecondary(
            ServerPlayer player,
            LockedSecondary sec,
            NineCalamitiesConfig.Params params,
            Vec3 aimPoint,
            boolean allowChargingSingleBurst,
            boolean[] soulsChanged
    ) {
        ItemStack wandStack = resolveLockedWandStack(player, sec);
        if (wandStack.isEmpty()) {
            return false;
        }
        IWand wand = (IWand) wandStack.getItem();
        ItemStack focus = IWand.getFocus(wandStack);
        if (focus == null || focus.isEmpty() || !(focus.getItem() instanceof IFocus)) {
            return false;
        }
        ISpell spell = wand.getSpell(wandStack);
        if (spell == null || wand.isOnCooldown(player, wandStack)) {
            return false;
        }
        if (params.isFocusBlacklisted(getItemId(focus))) {
            return false;
        }
        if (spell instanceof IChargingSpell && !allowChargingSingleBurst) {
            return false;
        }

        int scaledCost = computeScaledSoulCost(player, wand, wandStack, params);
        if (!player.isCreative() && scaledCost > 0 && !SEHelper.getSoulsAmount(player, scaledCost)) {
            return false;
        }

        ServerLevel level = player.serverLevel();
        LivingEntity touchTarget = null;
        BlockHitResult blockTarget = null;
        if (spell instanceof ITouchSpell) {
            touchTarget = raycastLivingEntity(level, player, TOUCH_RAYCAST_RANGE);
            if (touchTarget == null) {
                return false;
            }
        } else if (spell instanceof IBlockSpell blockSpell) {
            blockTarget = raycastBlock(level, player, BLOCK_RAYCAST_RANGE);
            if (blockTarget.getType() != HitResult.Type.BLOCK
                    || !blockSpell.rightBlock(level, player, blockTarget.getBlockPos(), blockTarget.getDirection())) {
                return false;
            }
        }

        Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
        float dmgScale = (float) params.secondaryDamageMultiplier();

        ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                player.getUUID(), wandStack, dmgScale, launchPos, aimPoint, sec.channelKey
        ));
        boolean enteredPlaybookScope = false;
        try {
            // 在副魔杖上下文内检查 cannotCast，使 Call/Recall/Troop/Killing 等法术的 conditionsMet 读取副魔杖聚晶与附魔
            if (wand.cannotCast(player, wandStack, spell)) {
                return false;
            }
            SpellStat stats = resolveSpellStats(player, spell);
            enteredPlaybookScope = com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge
                    .enterActiveSpellScope(player, spell);
            if (spell instanceof IChargingSpell charging) {
                charging.startSpell(level, player, wandStack, stats);
                spell.useSpell(level, player, wandStack, charging.castUp(player, wandStack) + 1, stats);
                spell.SpellResult(level, player, wandStack, stats);
                spell.stopSpell(level, player, wandStack, focus, 1, stats);
                if (spell instanceof IBreathingSpell) {
                    emitBreathParticlesFromLaunch(level, player, spell, launchPos, aimPoint);
                }
            } else if (spell instanceof ITouchSpell touchSpell) {
                touchSpell.touchResult(level, player, touchTarget, wandStack, stats);
            } else if (spell instanceof IBlockSpell blockSpell) {
                blockSpell.blockResult(level, player, wandStack, blockTarget.getBlockPos(), blockTarget.getDirection());
            } else {
                // 补齐非引导法术完整生命周期：支持将效果写在 startSpell（三叉戟风暴/烈焰冲击/虚空裂隙）或 useSpell（地震/散射法杖/照明）的法术
                spell.startSpell(level, player, wandStack, stats);
                if (overridesUseSpell(spell) && !sec.useSpellTicked) {
                    int secDur = Math.max(1, Math.min(spell.castDuration(player, wandStack), 80));
                    for (int t = 1; t <= secDur; t++) {
                        spell.useSpell(level, player, wandStack, t, stats);
                    }
                    sec.useSpellTicked = true;
                }
                spell.SpellResult(level, player, wandStack, stats);
                if (sec.useSpellTicked) {
                    spell.stopSpell(level, player, wandStack, focus, Math.max(1, spell.castDuration(player, wandStack)), stats);
                    sec.useSpellTicked = false;
                }
            }

            if (!player.isCreative() && scaledCost > 0) {
                SEHelper.decreaseSouls(player, scaledCost);
                if (soulsChanged != null && soulsChanged.length > 0) {
                    soulsChanged[0] = true;
                }
            }
            SoundEvent castSound = spell.CastingSound(player);
            if (castSound != null) {
                level.playSound(null, launchPos.x, launchPos.y, launchPos.z,
                        castSound, SoundSource.PLAYERS, Math.min(0.45F, spell.castingVolume() * 0.65F),
                        Mth.clamp(spell.castingPitch() + 0.08F, 0.5F, 2.0F));
            }
            int cooldown = resolveSpellCooldown(player, spell);
            if (cooldown > 0) {
                SEHelper.addCooldown(player, focus.getItem(), cooldown);
            }
            NineCalamitiesEventHandler.recordSpellCastFromVolley(player, spell, wandStack, true);
            emitBurstParticles(level, launchPos, sec.spellColorRgb, 8);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Nine Calamities secondary cast failed for wand {}: {}", sec.wandItemId, t.toString());
            return false;
        } finally {
            if (enteredPlaybookScope) {
                com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge.exitActiveSpellScope();
            }
            ACTIVE_SECONDARY_CTX.remove();
        }
    }

    /**
     * 将副魔杖在玩家附近生成的投射物重定位到背后悬浮魔杖的实际位置，并重定向弹道汇聚到准星目标点。
     */
    public static void relocateProjectileToFloatingWand(Projectile projectile, Player caster, SecondaryExecutionContext ctx) {
        if (projectile == null || caster == null || ctx == null) {
            return;
        }
        // 只重定位从玩家附近发射的投射物（不影响在远端目标头顶直接生成的天降类/领域类实体）
        if (projectile.position().distanceToSqr(caster.getEyePosition()) > 3.8D * 3.8D) {
            return;
        }
        Vec3 curVel = projectile.getDeltaMovement();
        double velSpeed = curVel.length();
        double powerMag = 0.0D;
        if (projectile instanceof AbstractHurtingProjectile ahp) {
            powerMag = Math.sqrt(ahp.xPower * ahp.xPower + ahp.yPower * ahp.yPower + ahp.zPower * ahp.zPower);
        }
        if (velSpeed <= 1.0E-4D && powerMag <= 1.0E-6D) {
            return;
        }

        Vec3 launchPos = ctx.launchPos();
        Vec3 toTarget = ctx.aimPoint().subtract(launchPos);
        Vec3 dir = toTarget.lengthSqr() > 1.0E-4D ? toTarget.normalize() : caster.getLookAngle().normalize();

        projectile.setPos(launchPos.x, launchPos.y, launchPos.z);
        projectile.xo = launchPos.x;
        projectile.yo = launchPos.y;
        projectile.zo = launchPos.z;

        if (velSpeed > 1.0E-4D) {
            projectile.setDeltaMovement(dir.scale(velSpeed));
        }
        if (projectile instanceof AbstractHurtingProjectile ahp && powerMag > 1.0E-6D) {
            ahp.xPower = dir.x * powerMag;
            ahp.yPower = dir.y * powerMag;
            ahp.zPower = dir.z * powerMag;
        }

        double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        float yaw = (float) (Mth.atan2(dir.x, dir.z) * (180.0D / Math.PI));
        float pitch = (float) (Mth.atan2(dir.y, horiz) * (180.0D / Math.PI));
        projectile.setYRot(yaw);
        projectile.setXRot(pitch);
        projectile.yRotO = yaw;
        projectile.xRotO = pitch;
        projectile.hurtMarked = true;
    }

    // ==================== 服务端周期同步与生命周期维护 ====================

    public static void tickServerPlayer(ServerPlayer player) {
        if (player == null || player.connection == null) {
            return;
        }
        boolean hasRing = NineCalamitiesEventHandler.hasNineCalamitiesRing(player);
        if (!hasRing && ACTIVE_SESSIONS.isEmpty() && HOTBAR_STEADY_CACHES.isEmpty() && LAST_SYNC_FINGERPRINTS.isEmpty()) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean holdingWand = hasRing && isWandStack(player.getMainHandItem());

        CastSession session = ACTIVE_SESSIONS.isEmpty() ? null : ACTIVE_SESSIONS.get(uuid);
        if (session != null) {
            boolean stillValid = player.isAlive()
                    && holdingWand
                    && session.matchesMainWand(player, player.getMainHandItem())
                    && player.isUsingItem();
            if (!stillValid) {
                ACTIVE_SESSIONS.remove(uuid, session);
                stopStartedChargingSecondaries(player, session, 0);
                stopTickedNonChargingSecondaries(player, session, 0);
                session = null;
            }
        }

        if (!holdingWand) {
            if (!HOTBAR_STEADY_CACHES.isEmpty()) {
                HOTBAR_STEADY_CACHES.remove(uuid);
            }
            SyncFingerprint prev = LAST_SYNC_FINGERPRINTS.isEmpty() ? null : LAST_SYNC_FINGERPRINTS.get(uuid);
            if (prev != null && prev.active()) {
                SyncFingerprint inactive = new SyncFingerprint(false, List.of(), false, false, 0);
                LAST_SYNC_FINGERPRINTS.put(uuid, inactive);
                broadcastFloatingState(player, List.of(), false, false, 0, 0, false, 0, true);
            }
            return;
        }

        boolean chanting = session != null && session.needsHoldUsing();
        boolean channeling = session != null && session.hasAnyCharging()
                && (session.nonChargingFired || session.mainTriggerAttempted);
        int chantTotal = session != null ? session.effectiveChantTicks : 0;

        // 零分配稳态校验：快捷栏 9 格引用、NBT 引用、冷却位掩码与吟唱态均未变化时直接跳过全量扫描
        HotbarSteadyCache steady = HOTBAR_STEADY_CACHES.computeIfAbsent(uuid, k -> new HotbarSteadyCache());
        int mainSlot = player.getInventory().selected;
        int cdMask = 0;
        int foilMask = 0;
        boolean same = steady.populated
                && steady.mainSlot == mainSlot
                && steady.chanting == chanting
                && steady.channeling == channeling
                && steady.chantTotalTicks == chantTotal;
        com.Polarice3.Goety.common.capabilities.soulenergy.FocusCooldown focusCooldown = null;
        boolean focusCooldownResolved = false;
        for (int s = 0; s < NineCalamitiesFormationMath.HOTBAR_SIZE; s++) {
            ItemStack st = player.getInventory().items.get(s);
            net.minecraft.nbt.CompoundTag tag = st.isEmpty() ? null : st.getTag();
            net.minecraft.world.item.Item focusItem = null;
            if (isWandStack(st)) {
                ItemStack focus = IWand.getFocus(st);
                if (focus != null && !focus.isEmpty()) {
                    focusItem = focus.getItem();
                }
                if (st.hasFoil()) {
                    foilMask |= (1 << s);
                }
                if (s != mainSlot && focusItem != null) {
                    if (!focusCooldownResolved) {
                        focusCooldownResolved = true;
                        focusCooldown = SEHelper.getFocusCoolDown(player);
                    }
                    if (focusCooldown != null && focusCooldown.isOnCooldown(focusItem)) {
                        cdMask |= (1 << s);
                    }
                }
            }
            if (same && (steady.stacks[s] != st || steady.tags[s] != tag || steady.focusItems[s] != focusItem)) {
                same = false;
            }
            steady.stacks[s] = st;
            steady.tags[s] = tag;
            steady.focusItems[s] = focusItem;
        }
        if (same && steady.cooldownMask == cdMask && steady.foilMask == foilMask && LAST_SYNC_FINGERPRINTS.containsKey(uuid)) {
            return;
        }
        steady.mainSlot = mainSlot;
        steady.foilMask = foilMask;
        steady.cooldownMask = cdMask;
        steady.chanting = chanting;
        steady.channeling = channeling;
        steady.chantTotalTicks = chantTotal;
        steady.populated = true;

        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        List<ResolvedFloatingWand> floating = collectFloatingWands(player, params);

        SyncFingerprint fp = buildFingerprint(true, floating, chanting, channeling, chantTotal);
        SyncFingerprint prev = LAST_SYNC_FINGERPRINTS.get(uuid);
        if (!Objects.equals(prev, fp)) {
            boolean includeWands = prev == null || !prev.active() || !prev.keys().equals(fp.keys());
            LAST_SYNC_FINGERPRINTS.put(uuid, fp);
            int elapsed = (chanting && player.isUsingItem())
                    ? Math.max(0, player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks())
                    : 0;
            broadcastFloatingState(player, floating, chanting, channeling, chantTotal, elapsed, false, 0, includeWands);
        }
    }

    public static void syncToTrackingViewer(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null || viewer.connection == null) {
            return;
        }
        boolean active = NineCalamitiesEventHandler.hasNineCalamitiesRing(target) && isWandStack(target.getMainHandItem());
        if (!active) {
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.Params.fromConfig();
        List<ResolvedFloatingWand> floating = collectFloatingWands(target, params);
        CastSession session = ACTIVE_SESSIONS.get(target.getUUID());
        boolean chanting = session != null && target.isUsingItem() && session.needsHoldUsing();
        boolean channeling = chanting && session.hasAnyCharging()
                && (session.nonChargingFired || session.mainTriggerAttempted);
        int chantTotal = session != null ? session.effectiveChantTicks : 0;
        int elapsed = chanting
                ? Math.max(0, target.getUseItem().getUseDuration() - target.getUseItemRemainingTicks())
                : 0;

        NineCalamitiesFloatingWandsSyncPacket packet = buildPacket(
                target.getUUID(), true, floating, chanting, channeling, chantTotal, elapsed, false, 0
        );
        ModNetwork.sendToPlayer(viewer, packet);
    }

    public static void invalidateHotbarCaches() {
        HOTBAR_STEADY_CACHES.clear();
    }

    public static void clearPlayer(UUID playerUuid) {
        ACTIVE_SESSIONS.remove(playerUuid);
        LAST_SYNC_FINGERPRINTS.remove(playerUuid);
        HOTBAR_STEADY_CACHES.remove(playerUuid);
    }

    public static void clearAll() {
        ACTIVE_SESSIONS.clear();
        LAST_SYNC_FINGERPRINTS.clear();
        HOTBAR_STEADY_CACHES.clear();
    }

    // ==================== 内部工具方法 ====================

    private static void syncCurrentState(ServerPlayer player, boolean burstTriggered, int burstCount) {
        boolean active = NineCalamitiesEventHandler.hasNineCalamitiesRing(player) && isWandStack(player.getMainHandItem());
        List<ResolvedFloatingWand> floating = active
                ? collectFloatingWands(player, NineCalamitiesConfig.Params.fromConfig())
                : List.of();
        CastSession session = ACTIVE_SESSIONS.get(player.getUUID());
        boolean chanting = active && session != null && player.isUsingItem() && session.needsHoldUsing();
        boolean channeling = chanting && session.hasAnyCharging()
                && (session.nonChargingFired || session.mainTriggerAttempted);
        int chantTotal = chanting ? session.effectiveChantTicks : 0;
        int elapsed = chanting
                ? Math.max(0, player.getUseItem().getUseDuration() - player.getUseItemRemainingTicks())
                : 0;

        SyncFingerprint prev = LAST_SYNC_FINGERPRINTS.get(player.getUUID());
        SyncFingerprint fp = buildFingerprint(active, floating, chanting, channeling, chantTotal);
        boolean includeWands = !active || prev == null || !prev.active() || !prev.keys().equals(fp.keys());
        LAST_SYNC_FINGERPRINTS.put(player.getUUID(), fp);
        broadcastFloatingState(player, floating, chanting, channeling, chantTotal, elapsed, burstTriggered, burstCount, includeWands);
    }

    private static void broadcastFloatingState(
            ServerPlayer player,
            List<ResolvedFloatingWand> floating,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks,
            int chantElapsedTicks,
            boolean burstTriggered,
            int burstCount
    ) {
        SyncFingerprint prev = LAST_SYNC_FINGERPRINTS.get(player.getUUID());
        boolean active = NineCalamitiesEventHandler.hasNineCalamitiesRing(player) && isWandStack(player.getMainHandItem());
        SyncFingerprint fp = buildFingerprint(active, active ? floating : List.of(),
                active && chanting, active && channeling, active ? chantTotalTicks : 0);
        boolean includeWands = !active || prev == null || !prev.active() || !prev.keys().equals(fp.keys());
        LAST_SYNC_FINGERPRINTS.put(player.getUUID(), fp);
        broadcastFloatingState(player, floating, chanting, channeling, chantTotalTicks, chantElapsedTicks,
                burstTriggered, burstCount, includeWands);
    }

    private static void broadcastFloatingState(
            ServerPlayer player,
            List<ResolvedFloatingWand> floating,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks,
            int chantElapsedTicks,
            boolean burstTriggered,
            int burstCount,
            boolean includeWands
    ) {
        if (player == null || player.connection == null) {
            return;
        }
        boolean active = NineCalamitiesEventHandler.hasNineCalamitiesRing(player) && isWandStack(player.getMainHandItem());
        NineCalamitiesFloatingWandsSyncPacket packet = buildPacket(
                player.getUUID(), active, (active && includeWands) ? floating : List.of(),
                active && chanting, active && channeling,
                active ? chantTotalTicks : 0, active ? chantElapsedTicks : 0,
                burstTriggered, burstCount, includeWands
        );
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet);
    }

    private static NineCalamitiesFloatingWandsSyncPacket buildPacket(
            UUID uuid,
            boolean active,
            List<ResolvedFloatingWand> floating,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks,
            int chantElapsedTicks,
            boolean burstTriggered,
            int burstCount
    ) {
        return buildPacket(uuid, active, floating, chanting, channeling, chantTotalTicks, chantElapsedTicks,
                burstTriggered, burstCount, true);
    }

    private static NineCalamitiesFloatingWandsSyncPacket buildPacket(
            UUID uuid,
            boolean active,
            List<ResolvedFloatingWand> floating,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks,
            int chantElapsedTicks,
            boolean burstTriggered,
            int burstCount,
            boolean includeWands
    ) {
        List<FloatingWandEntry> entries;
        if (includeWands && active && !floating.isEmpty()) {
            entries = new ArrayList<>(floating.size());
            for (ResolvedFloatingWand wand : floating) {
                entries.add(new FloatingWandEntry(wand.hotbarSlot(), wand.wandStack().copy(), wand.spellColorRgb()));
            }
        } else {
            entries = List.of();
        }
        return new NineCalamitiesFloatingWandsSyncPacket(
                uuid, active, entries, chanting, channeling, chantTotalTicks, chantElapsedTicks,
                burstTriggered, burstCount, includeWands
        );
    }

    private static SyncFingerprint buildFingerprint(
            boolean active,
            List<ResolvedFloatingWand> floating,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks
    ) {
        if (!active) {
            return new SyncFingerprint(false, List.of(), false, false, 0);
        }
        List<String> keys = new ArrayList<>(floating.size());
        for (ResolvedFloatingWand w : floating) {
            keys.add(w.hotbarSlot() + ":" + w.wandItemId() + ":" + w.focusItemId()
                    + ":" + w.spellColorRgb() + ":" + (w.wandStack().hasFoil() ? 1 : 0));
        }
        return new SyncFingerprint(true, List.copyOf(keys), chanting, channeling, chantTotalTicks);
    }

    private static ItemStack resolveLockedWandStack(ServerPlayer player, LockedSecondary sec) {
        if (sec.hotbarSlot < 0 || sec.hotbarSlot >= NineCalamitiesFormationMath.HOTBAR_SIZE) {
            return ItemStack.EMPTY;
        }
        if (sec.hotbarSlot == player.getInventory().selected) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = player.getInventory().items.get(sec.hotbarSlot);
        if (!isWandStack(stack)) {
            return ItemStack.EMPTY;
        }
        if (!sec.wandItemId.equals(getItemId(stack))) {
            return ItemStack.EMPTY;
        }
        ItemStack focus = IWand.getFocus(stack);
        if (focus == null || focus.isEmpty() || !sec.focusItemId.equals(getItemId(focus))) {
            return ItemStack.EMPTY;
        }
        return stack;
    }

    private static int computeScaledSoulCost(ServerPlayer player, IWand wand, ItemStack wandStack, NineCalamitiesConfig.Params params) {
        int raw = Math.max(0, wand.SoulUse(player, wandStack));
        return Math.max(0, (int) Math.round(raw * params.secondarySoulCostMultiplier()));
    }

    private static Vec3 computeFloatingLaunchPos(ServerLevel level, ServerPlayer player, int index, int total) {
        NineCalamitiesFormationMath.FloatingSlotPose pose = NineCalamitiesFormationMath.computeFloatingPose(
                player.position(), player.yBodyRot, player.isCrouching(),
                index, Math.max(1, total), 0.0F, 1.0F, 0.0F, player.getLookAngle()
        );
        return NineCalamitiesFormationMath.computeSafeLaunchPosition(
                level, player.getEyePosition(), pose.worldPos(), player.getLookAngle()
        );
    }

    public static Vec3 raycastAimPoint(Level level, Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(range));

        BlockHitResult blockHit = level.clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        Vec3 bestPoint = blockHit.getType() != HitResult.Type.MISS ? blockHit.getLocation() : end;
        double maxDistSqr = eye.distanceToSqr(bestPoint);

        AABB searchBox = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.25D);
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                level, player, eye, bestPoint, searchBox,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isPickable() && e != player && !e.isAlliedTo(player),
                0.35F
        );
        if (entityHit != null && eye.distanceToSqr(entityHit.getLocation()) < maxDistSqr) {
            Entity hit = entityHit.getEntity();
            return hit.getBoundingBox().getCenter();
        }
        return bestPoint;
    }

    @Nullable
    private static LivingEntity raycastLivingEntity(Level level, Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(
                level, player, eye, end, box,
                e -> e instanceof LivingEntity && !e.isSpectator() && e.isPickable() && e != player,
                0.35F
        );
        return (hit != null && hit.getEntity() instanceof LivingEntity living) ? living : null;
    }

    private static BlockHitResult raycastBlock(Level level, Player player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getLookAngle().scale(range));
        return level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
    }

    private static void emitChantParticles(ServerPlayer player, CastSession session, int castTime) {
        ServerLevel level = player.serverLevel();
        float progress = session.effectiveChantTicks > 0
                ? Mth.clamp((float) castTime / session.effectiveChantTicks, 0.0F, 1.0F)
                : 1.0F;
        for (LockedSecondary sec : session.secondaries) {
            NineCalamitiesFormationMath.FloatingSlotPose pose = NineCalamitiesFormationMath.computeFloatingPose(
                    player.position(), player.yBodyRot, player.isCrouching(),
                    sec.formationIndex, sec.formationTotal,
                    player.tickCount * 0.05F, progress, 0.0F, player.getLookAngle()
            );
            DustParticleOptions dust = dustForColor(sec.spellColorRgb, 0.65F + 0.35F * progress);
            level.sendParticles(dust, pose.worldPos().x, pose.worldPos().y, pose.worldPos().z,
                    2, 0.09D, 0.09D, 0.09D, 0.01D);
        }
    }

    private static void emitBurstParticles(ServerLevel level, Vec3 pos, int colorRgb, int count) {
        DustParticleOptions dust = dustForColor(colorRgb, 1.05F);
        level.sendParticles(dust, pos.x, pos.y, pos.z, count, 0.14D, 0.14D, 0.14D, 0.04D);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, pos.x, pos.y, pos.z, Math.max(2, count / 2),
                0.10D, 0.10D, 0.10D, 0.06D);
    }

    private static void emitBreathParticlesFromLaunch(ServerLevel level, ServerPlayer player, ISpell spell, Vec3 launchPos, Vec3 aimPoint) {
        ParticleOptions particle = null;
        try {
            particle = spell.getParticle(player);
        } catch (Throwable ignored) {
        }
        if (particle == null) {
            particle = ParticleTypes.SOUL_FIRE_FLAME;
        }
        Vec3 dir = aimPoint.subtract(launchPos);
        if (dir.lengthSqr() < 1.0E-4D) {
            dir = player.getLookAngle();
        }
        dir = dir.normalize();
        for (int step = 1; step <= 4; step++) {
            Vec3 pt = launchPos.add(dir.scale(step * 1.1D));
            level.sendParticles(particle, pt.x, pt.y, pt.z, 2, 0.12D, 0.10D, 0.12D, 0.02D);
        }
    }

    private static DustParticleOptions dustForColor(int rgb, float scale) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        return new DustParticleOptions(new Vector3f(r, g, b), scale);
    }

    private static String getItemId(ItemStack stack) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null ? key.toString() : "";
    }

    @Nullable
    private static String getFocusIdOrNull(ItemStack wandStack) {
        if (!isWandStack(wandStack)) {
            return null;
        }
        ItemStack focus = IWand.getFocus(wandStack);
        if (focus == null || focus.isEmpty()) {
            return null;
        }
        String id = getItemId(focus);
        return id.isEmpty() ? null : id;
    }

    private static ItemStack findHotbarWandByChannelKey(Player player, long channelKey) {
        if (player == null || player.getInventory() == null) {
            return ItemStack.EMPTY;
        }
        for (int s = 0; s < NineCalamitiesFormationMath.HOTBAR_SIZE; s++) {
            ItemStack st = player.getInventory().items.get(s);
            if (isWandStack(st) && NineCalamitiesEventHandler.cachedWandChannelKey(st.getItem()) == channelKey) {
                return st;
            }
        }
        return ItemStack.EMPTY;
    }

    private static void discardOwnedSecondaryBeams(ServerLevel level, ServerPlayer player, long channelKey) {
        if (level == null || player == null) {
            return;
        }
        try {
            List<AbstractBeam> beams = level.getEntitiesOfClass(
                    AbstractBeam.class,
                    player.getBoundingBox().inflate(6.0D),
                    beam -> beam.getOwner() == player
            );
            for (AbstractBeam beam : beams) {
                NineCalamitiesEventHandler.SecondaryEntityTag tag = NineCalamitiesEventHandler.peekSecondaryEntityTag(beam);
                if (tag != null && tag.castNonce() == channelKey) {
                    beam.discard();
                }
            }
        } catch (Throwable ignored) {
            // 兼容 Goety 旧版（2.5.36.1 无 AbstractBeam 基类）
        }
    }

    private static void discardAllOwnedSecondaryBeams(ServerLevel level, ServerPlayer player, List<LockedSecondary> secondaries) {
        if (level == null || player == null || secondaries.isEmpty()) {
            return;
        }
        try {
            List<AbstractBeam> beams = level.getEntitiesOfClass(
                    AbstractBeam.class,
                    player.getBoundingBox().inflate(6.0D),
                    beam -> beam.getOwner() == player
            );
            if (beams.isEmpty()) {
                return;
            }
            for (AbstractBeam beam : beams) {
                NineCalamitiesEventHandler.SecondaryEntityTag tag = NineCalamitiesEventHandler.peekSecondaryEntityTag(beam);
                if (tag == null) {
                    continue;
                }
                long beamChannel = tag.castNonce();
                for (int i = 0, n = secondaries.size(); i < n; i++) {
                    LockedSecondary sec = secondaries.get(i);
                    if (sec.isCharging && sec.channelKey == beamChannel) {
                        beam.discard();
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 兼容 Goety 旧版（2.5.36.1 无 AbstractBeam 基类）
        }
    }

    private static boolean overridesUseSpell(ISpell spell) {
        return spell != null && OVERRIDES_USE_SPELL.get(spell.getClass());
    }

    static SpellStat resolveSpellStats(LivingEntity caster, ISpell spell) {
        if (WAND_UTIL_GET_STATS_HANDLE != null && caster != null && spell != null) {
            try {
                SpellStat stat = (SpellStat) WAND_UTIL_GET_STATS_HANDLE.invokeExact(caster, spell);
                if (stat != null) {
                    return stat;
                }
            } catch (Throwable ignored) {
            }
        }
        return spell.defaultStats();
    }

    static int resolveSpellCooldown(LivingEntity caster, ISpell spell) {
        if (SPELL_COOLDOWN_ENTITY_HANDLE != null && caster != null && spell != null) {
            try {
                return (int) SPELL_COOLDOWN_ENTITY_HANDLE.invokeExact(spell, caster);
            } catch (Throwable ignored) {
            }
        }
        return spell.spellCooldown();
    }

    @Nullable
    private static MethodHandle findWandUtilGetStatsHandle() {
        try {
            return MethodHandles.publicLookup().findStatic(
                    WandUtil.class,
                    "getStats",
                    MethodType.methodType(SpellStat.class, LivingEntity.class, ISpell.class)
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle findSpellCooldownEntityHandle() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    ISpell.class,
                    "spellCooldown",
                    MethodType.methodType(int.class, LivingEntity.class)
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle findRevelationFixRedirectSpellResultHandle() {
        try {
            Class<?> eventUtil = Class.forName(
                    "com.mega.revelationfix.util.EventUtil",
                    false,
                    NineCalamitiesVolleyManager.class.getClassLoader()
            );
            return MethodHandles.publicLookup().findStatic(
                    eventUtil,
                    "redirectSpellResult",
                    MethodType.methodType(void.class, ISpell.class, ServerLevel.class,
                            LivingEntity.class, ItemStack.class, SpellStat.class)
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Class<?> findRevelationFixLivingEcClass() {
        try {
            return Class.forName(
                    "com.mega.revelationfix.util.LivingEntityEC",
                    false,
                    NineCalamitiesVolleyManager.class.getClassLoader()
            );
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle findRevelationFixLivingEcDataHandle() {
        if (REVELATIONFIX_LIVING_EC_CLASS == null) {
            return null;
        }
        try {
            Class<?> ctxClass = Class.forName(
                    "com.mega.revelationfix.safe.entity.EntityExpandedContext",
                    false,
                    NineCalamitiesVolleyManager.class.getClassLoader()
            );
            return MethodHandles.publicLookup().findVirtual(
                    REVELATIONFIX_LIVING_EC_CLASS,
                    "revelationfix$livingECData",
                    MethodType.methodType(ctxClass)
            ).asType(MethodType.methodType(Object.class, Object.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle findRevelationFixBanSpellingGetter() {
        if (REVELATIONFIX_LIVING_EC_CLASS == null) {
            return null;
        }
        try {
            Class<?> ctxClass = Class.forName(
                    "com.mega.revelationfix.safe.entity.EntityExpandedContext",
                    false,
                    NineCalamitiesVolleyManager.class.getClassLoader()
            );
            return MethodHandles.publicLookup().findGetter(ctxClass, "banAnySpelling", int.class)
                    .asType(MethodType.methodType(int.class, Object.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 仅测试用：重置主手 {@code SpellResult} 重定向观察标志与兜底线程态。 */
    static void resetMainSpellRedirectObservationForTest() {
        mainSpellResultRedirectObserved = false;
        MAGIC_RESULTS_FALLBACK_ELIGIBLE.remove();
    }

    private static boolean isClientDist() {
        return FMLEnvironment.dist != null && FMLEnvironment.dist.isClient();
    }

    private static boolean isClientLocalMainHandStack(ItemStack stack) {
        return com.luckgoose.goosecurios.util.ClientUtils.isNineCalamitiesLocalMainHandStack(stack);
    }
}
