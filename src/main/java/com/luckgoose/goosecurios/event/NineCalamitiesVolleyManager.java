package com.luckgoose.goosecurios.event;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IBlockSpell;
import com.Polarice3.Goety.api.magic.IBreathingSpell;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ITouchSpell;
import com.Polarice3.Goety.api.magic.SpellType;
import com.Polarice3.Goety.utils.SEHelper;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 九魔·九厄：悬浮副魔杖扫描去重、联合吟唱（取最高吟唱时间）、同步齐射（含持续引导与功能聚晶）、
 * 投射物浮杖起点发射与准星汇聚、多人视觉同步管理器。
 */
public final class NineCalamitiesVolleyManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(NineCalamitiesVolleyManager.class);
    private static final double AIM_RAYCAST_RANGE = 64.0D;
    private static final double TOUCH_RAYCAST_RANGE = 12.0D;
    private static final double BLOCK_RAYCAST_RANGE = 24.0D;

    private static final AtomicLong NEXT_CAST_NONCE = new AtomicLong(1L);

    /** 当前线程中正在代施法的副魔杖上下文（用于 WandUtil 代理与伤害/实体追踪）。 */
    private static final ThreadLocal<SecondaryExecutionContext> ACTIVE_SECONDARY_CTX = new ThreadLocal<>();

    /** 当前正在进行联合施法/引导的玩家会话（仅服务端）。 */
    private static final Map<UUID, CastSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();

    /** 每位玩家上次广播给追踪客户端的浮杖快照指纹，避免状态未变时发包。 */
    private static final Map<UUID, SyncFingerprint> LAST_SYNC_FINGERPRINTS = new ConcurrentHashMap<>();

    /** 客户端同步过来的本地玩家联合吟唱覆盖时长（仅用于本地 getUseDuration 同步）。 */
    private static volatile int clientLocalChantOverrideTicks;
    private static volatile boolean clientLocalChantActive;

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
        /** 本次施法/引导会话中该副魔杖固定批次号，避免持续引导每 tick 刷新批次号清零目标无敌帧。 */
        final long castNonce;
        int coolCounter;
        int shotsFired;
        int everChargeSecondsCounter;
        boolean started;
        boolean finished;

        LockedSecondary(ResolvedFloatingWand resolved, int formationIndex, int formationTotal) {
            this.hotbarSlot = resolved.hotbarSlot();
            this.wandItemId = resolved.wandItemId();
            this.focusItemId = resolved.focusItemId();
            this.formationIndex = formationIndex;
            this.formationTotal = formationTotal;
            this.spellColorRgb = resolved.spellColorRgb();
            this.isCharging = resolved.spell() instanceof IChargingSpell;
            this.castNonce = NEXT_CAST_NONCE.getAndIncrement();
        }
    }

    private static final class CastSession {
        final UUID playerUuid;
        final int mainSlot;
        final ItemStack mainStack;
        final boolean mainIsCharging;
        final int effectiveChantTicks;
        final List<LockedSecondary> secondaries;
        boolean nonChargingFired;
        boolean channelingBroadcasted;
        boolean mainSpellFired;
        @Nullable Vec3 cachedAimPoint;
        int lastAimRaycastTick = Integer.MIN_VALUE;

        CastSession(UUID playerUuid, int mainSlot, ItemStack mainStack, boolean mainIsCharging,
                    int effectiveChantTicks, List<LockedSecondary> secondaries) {
            this.playerUuid = playerUuid;
            this.mainSlot = mainSlot;
            this.mainStack = mainStack;
            this.mainIsCharging = mainIsCharging;
            this.effectiveChantTicks = effectiveChantTicks;
            this.secondaries = secondaries;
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

    public static void setClientLocalChantState(boolean active, int chantTotalTicks) {
        clientLocalChantActive = active && chantTotalTicks > 0;
        clientLocalChantOverrideTicks = active ? Math.max(0, chantTotalTicks) : 0;
    }

    public static void clearClientState() {
        clientLocalChantActive = false;
        clientLocalChantOverrideTicks = 0;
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

        NineCalamitiesConfig.Params params = NineCalamitiesEventHandler.paramsFor(player);
        List<ResolvedFloatingWand> secondaries = collectFloatingWands(player, params);
        boolean mainIsCharging = spell instanceof IChargingSpell;
        int mainEffectiveChant;
        if (mainIsCharging) {
            mainEffectiveChant = Math.max(0, ((IChargingSpell) spell).castUp(player, stack));
        } else {
            mainEffectiveChant = mainNotInstant ? Math.max(0, spell.castDuration(player, stack)) : 0;
        }

        List<Integer> secChants = new ArrayList<>(secondaries.size());
        for (ResolvedFloatingWand sec : secondaries) {
            secChants.add(sec.effectiveChantTicks());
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

        if (!level.isClientSide() && player instanceof ServerPlayer sp) {
            List<LockedSecondary> locked = new ArrayList<>(secondaries.size());
            int total = secondaries.size();
            for (int i = 0; i < total; i++) {
                locked.add(new LockedSecondary(secondaries.get(i), i, total));
            }
            CastSession session = new CastSession(
                    sp.getUUID(), sp.getInventory().selected, stack, mainIsCharging, maxChant, locked
            );
            ACTIVE_SESSIONS.put(sp.getUUID(), session);

            if (mainIsCharging || maxChant > 0) {
                // 在 player.startUsingItem 之前发送吟唱包，确保客户端在同步 USE 标志前已获知 T_max
                broadcastFloatingState(sp, secondaries, true, false, maxChant, 0, false, 0);
            }
        } else if (level.isClientSide() && player.isLocalPlayer()) {
            setClientLocalChantState(maxChant > 0, maxChant);
        }

        return mainIsCharging || maxChant > 0;
    }

    /**
     * 主手 {@code DarkWand.MagicResults} 实际调用 {@code ISpell.SpellResult} 时打标，防止主手因灵魂不足哑火却触发副魔杖。
     */
    public static void markMainSpellFired(LivingEntity entity, ItemStack stack) {
        if (entity == null || entity.level().isClientSide() || isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(entity.getUUID());
        if (session != null && session.mainStack == stack) {
            session.mainSpellFired = true;
        }
    }

    /**
     * 在 {@code DarkWand.use()} 结束时调用：
     * <ul>
     *   <li>若为瞬发联合施法（{@code T_max == 0}），主手 {@code MagicResults} 已执行，立刻齐射副魔杖；</li>
     *   <li>若因灵魂不足等原因未能进入 {@code startUsingItem}，立即清理挂起会话。</li>
     * </ul>
     */
    public static void onDarkWandUseReturn(Level level, Player player, ItemStack stack) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp) || isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(sp.getUUID());
        if (session == null || session.mainStack != stack) {
            return;
        }
        if (!session.mainIsCharging && session.effectiveChantTicks == 0) {
            ACTIVE_SESSIONS.remove(sp.getUUID());
            int fired = session.mainSpellFired ? fireAllSecondariesOnce(sp, session) : 0;
            syncCurrentState(sp, fired > 0, fired);
        } else if (!sp.isUsingItem()) {
            // 灵魂不足等情况导致未成功进入 startUsingItem
            ACTIVE_SESSIONS.remove(sp.getUUID());
            PlaybookQuickSwapHooks.clearGoetyChargingBypass(sp);
            syncCurrentState(sp, false, 0);
        }
    }

    /**
     * 为 {@code DarkWand.getUseDuration(ItemStack)} 提供覆盖后的联合最高吟唱时长（仅非持续引导法术；持续引导法术保持 72000 并通过 {@link #resolveChargingCastUp} 统一前摇）。
     */
    public static int resolveOverriddenUseDuration(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1;
        }
        boolean hasServerSessions = !ACTIVE_SESSIONS.isEmpty();
        boolean hasClientOverride = FMLEnvironment.dist.isClient()
                && clientLocalChantActive
                && clientLocalChantOverrideTicks > 0;
        if (!hasServerSessions && !hasClientOverride) {
            return -1;
        }
        if (stack.getItem() instanceof IWand wand && wand.getSpell(stack) instanceof IChargingSpell) {
            return -1;
        }
        if (hasServerSessions) {
            for (CastSession session : ACTIVE_SESSIONS.values()) {
                if (!session.mainIsCharging && session.mainStack == stack && session.effectiveChantTicks > 0) {
                    return session.effectiveChantTicks;
                }
            }
        }
        if (hasClientOverride && isClientLocalMainHandStack(stack)) {
            return clientLocalChantOverrideTicks;
        }
        return -1;
    }

    /**
     * 在 {@code DarkWand.onUseTick} 中判断 {@code isNotInstant}：若当前处于联合吟唱会话，则强制视为非瞬发。
     */
    public static boolean hasActiveChantSession(LivingEntity entity, ItemStack stack) {
        if (entity == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!entity.level().isClientSide()) {
            CastSession session = ACTIVE_SESSIONS.get(entity.getUUID());
            return session != null && session.mainStack == stack && (session.mainIsCharging || session.effectiveChantTicks > 0);
        }
        if (FMLEnvironment.dist.isClient() && clientLocalChantActive && clientLocalChantOverrideTicks > 0) {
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
            if (session != null && session.mainIsCharging && session.mainStack == stack) {
                return Math.max(originalCastUp, session.effectiveChantTicks);
            }
            return originalCastUp;
        }
        if (FMLEnvironment.dist.isClient() && clientLocalChantActive && clientLocalChantOverrideTicks > 0
                && entity instanceof Player p && p.isLocalPlayer() && p.getMainHandItem() == stack) {
            return Math.max(originalCastUp, clientLocalChantOverrideTicks);
        }
        return originalCastUp;
    }

    /**
     * {@code DarkWand.onUseTick} 尾部驱动：吟唱蓄力粒子 + 持续引导主手到达 {@code T_max} 后的同步齐射/引导。
     */
    public static void onServerUseTick(ServerPlayer player, ItemStack mainStack, int remainingUseDuration) {
        if (isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null || session.mainStack != mainStack) {
            return;
        }
        int castTime = Math.max(0, mainStack.getUseDuration() - remainingUseDuration);

        // 吟唱蓄力阶段：每 4 tick 在每个悬浮魔杖位置散发流派蓄能粒子
        if (castTime < session.effectiveChantTicks && (castTime % 4 == 0)) {
            emitChantParticles(player, session, castTime);
        }

        if (!session.mainIsCharging) {
            return;
        }

        // 主手为持续引导类：达到统一前摇 T_max 后激活副魔杖
        if (castTime >= session.effectiveChantTicks) {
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
        }
    }

    /**
     * {@code DarkWand.finishUsingItem} 完成时触发：主手已释放（100%），同步释放所有副魔杖（50%）。
     */
    public static void onServerFinishUsing(ServerPlayer player, ItemStack mainStack) {
        if (isSecondaryCasting()) {
            return;
        }
        CastSession session = ACTIVE_SESSIONS.remove(player.getUUID());
        if (session == null || session.mainStack != mainStack) {
            return;
        }
        if (session.mainIsCharging) {
            stopStartedChargingSecondaries(player, session, mainStack.getUseDuration());
            syncCurrentState(player, false, 0);
            return;
        }
        int fired = session.mainSpellFired ? fireAllSecondariesOnce(player, session) : 0;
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
        if (session == null || session.mainStack != mainStack) {
            return;
        }
        // 在移除 session 前读取统一吟唱时长，避免提前松手时 getUseDuration() 跌回主杖原值导致 castTime 变负或归零
        int castTime = Math.max(0, mainStack.getUseDuration() - timeLeft);
        ACTIVE_SESSIONS.remove(player.getUUID(), session);
        stopStartedChargingSecondaries(player, session, castTime);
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
        CastSession oneShot = new CastSession(player.getUUID(), player.getInventory().selected, mainStack, false, 0, locked);
        int fired = fireAllSecondariesOnce(player, oneShot);
        if (fired > 0) {
            syncCurrentState(player, true, fired);
        }
    }

    // ==================== 副魔杖执行与投射物汇聚 ====================

    private static int fireAllSecondariesOnce(ServerPlayer player, CastSession session) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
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
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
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

    private static void tickChargingSecondaries(ServerPlayer player, CastSession session, int castTime) {
        if (!player.isAlive() || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            return;
        }
        boolean hasActiveCharging = false;
        for (int i = 0, n = session.secondaries.size(); i < n; i++) {
            LockedSecondary s = session.secondaries.get(i);
            if (s.isCharging && !s.finished) {
                hasActiveCharging = true;
                break;
            }
        }
        if (!hasActiveCharging) {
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
                continue;
            }
            IWand wand = (IWand) wandStack.getItem();
            ISpell spell = wand.getSpell(wandStack);
            if (!(spell instanceof IChargingSpell charging) || wand.cannotCast(player, wandStack, spell)) {
                sec.finished = true;
                continue;
            }

            Vec3 launchPos = computeFloatingLaunchPos(level, player, sec.formationIndex, sec.formationTotal);
            long nonce = sec.castNonce;
            float dmgScale = (float) params.secondaryDamageMultiplier();

            ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                    player.getUUID(), wandStack, dmgScale, launchPos, aimPoint, nonce
            ));
            try {
                if (!sec.started) {
                    sec.started = true;
                    charging.startSpell(level, player, wandStack, spell.defaultStats());
                }
                int secCastTime = Math.max(1, castTime - session.effectiveChantTicks + charging.castUp(player, wandStack));
                spell.useSpell(level, player, wandStack, secCastTime, spell.defaultStats());

                sec.coolCounter++;
                int interval = Math.max(1, charging.Cooldown(player, wandStack, sec.shotsFired));
                if (sec.coolCounter >= interval) {
                    sec.coolCounter = 0;

                    boolean shouldDeductSoul = true;
                    if (charging.everCharge()) {
                        sec.everChargeSecondsCounter++;
                        if (sec.everChargeSecondsCounter >= 20) {
                            sec.everChargeSecondsCounter = 0;
                        } else {
                            shouldDeductSoul = false;
                        }
                    }

                    int scaledCost = computeScaledSoulCost(player, wand, wandStack, params);
                    if (!player.isCreative() && scaledCost > 0 && !SEHelper.getSoulsAmount(player, scaledCost)) {
                        sec.finished = true;
                        ItemStack focus = IWand.getFocus(wandStack);
                        spell.stopSpell(level, player, wandStack, focus, secCastTime, spell.defaultStats());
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
                        spell.SpellResult(level, player, wandStack, spell.defaultStats());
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
                        spell.stopSpell(level, player, wandStack, focus, secCastTime, spell.defaultStats());
                        if (focus != null && !focus.isEmpty() && spell.spellCooldown() > 0) {
                            SEHelper.addCooldown(player, focus.getItem(), spell.spellCooldown());
                        }
                    }
                }
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary charging tick failed for wand {}: {}", sec.wandItemId, t.toString());
                sec.finished = true;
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
        for (LockedSecondary sec : session.secondaries) {
            if (!sec.isCharging || !sec.started || sec.finished) {
                continue;
            }
            sec.finished = true;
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
                    launchPos, player.getEyePosition().add(player.getLookAngle().scale(16.0D)), sec.castNonce
            ));
            try {
                spell.stopSpell(level, player, wandStack, focus, castTime, spell.defaultStats());
                applyChargingStopCooldown(player, wandStack, focus, charging, sec.shotsFired);
            } catch (Throwable t) {
                LOGGER.warn("Nine Calamities secondary charging stop failed for wand {}: {}", sec.wandItemId, t.toString());
            } finally {
                ACTIVE_SECONDARY_CTX.remove();
            }
        }
    }

    private static void applyChargingStopCooldown(ServerPlayer player, ItemStack wandStack, ItemStack focus,
                                                  IChargingSpell charging, int shotsFired) {
        if (focus == null || focus.isEmpty()) {
            return;
        }
        int baseCd = charging.spellCooldown();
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
        if (spell == null || wand.cannotCast(player, wandStack, spell)) {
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
        long nonce = sec.castNonce;
        float dmgScale = (float) params.secondaryDamageMultiplier();

        ACTIVE_SECONDARY_CTX.set(new SecondaryExecutionContext(
                player.getUUID(), wandStack, dmgScale, launchPos, aimPoint, nonce
        ));
        boolean enteredPlaybookScope = com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge
                .enterActiveSpellScope(player, spell);
        try {
            if (spell instanceof IChargingSpell charging) {
                charging.startSpell(level, player, wandStack, spell.defaultStats());
                spell.useSpell(level, player, wandStack, charging.castUp(player, wandStack) + 1, spell.defaultStats());
                spell.SpellResult(level, player, wandStack, spell.defaultStats());
                spell.stopSpell(level, player, wandStack, focus, 1, spell.defaultStats());
                if (spell instanceof IBreathingSpell) {
                    emitBreathParticlesFromLaunch(level, player, spell, launchPos, aimPoint);
                }
            } else if (spell instanceof ITouchSpell touchSpell) {
                touchSpell.touchResult(level, player, touchTarget, wandStack, spell.defaultStats());
            } else if (spell instanceof IBlockSpell blockSpell) {
                blockSpell.blockResult(level, player, wandStack, blockTarget.getBlockPos(), blockTarget.getDirection());
            } else {
                spell.SpellResult(level, player, wandStack, spell.defaultStats());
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
            int cooldown = spell.spellCooldown();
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
        UUID uuid = player.getUUID();
        boolean hasRing = NineCalamitiesEventHandler.hasNineCalamitiesRing(player);
        boolean holdingWand = hasRing && isWandStack(player.getMainHandItem());

        CastSession session = ACTIVE_SESSIONS.get(uuid);
        if (session != null) {
            boolean stillValid = player.isAlive()
                    && holdingWand
                    && player.getInventory().selected == session.mainSlot
                    && player.getMainHandItem() == session.mainStack
                    && player.isUsingItem();
            if (!stillValid) {
                ACTIVE_SESSIONS.remove(uuid);
                stopStartedChargingSecondaries(player, session, 0);
                session = null;
            }
        }

        if (!holdingWand) {
            HOTBAR_STEADY_CACHES.remove(uuid);
            SyncFingerprint prev = LAST_SYNC_FINGERPRINTS.get(uuid);
            if (prev != null && prev.active()) {
                SyncFingerprint inactive = new SyncFingerprint(false, List.of(), false, false, 0);
                LAST_SYNC_FINGERPRINTS.put(uuid, inactive);
                broadcastFloatingState(player, List.of(), false, false, 0, 0, false, 0, true);
            }
            return;
        }

        boolean chanting = session != null && (session.mainIsCharging || session.effectiveChantTicks > 0);
        boolean channeling = session != null && session.mainIsCharging && session.nonChargingFired;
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
                if (s != mainSlot && ((IWand) st.getItem()).isOnCooldown(player, st)) {
                    cdMask |= (1 << s);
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
        boolean chanting = session != null && target.isUsingItem() && (session.mainIsCharging || session.effectiveChantTicks > 0);
        boolean channeling = chanting && session.mainIsCharging && session.nonChargingFired;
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
        boolean chanting = active && session != null && player.isUsingItem()
                && (session.mainIsCharging || session.effectiveChantTicks > 0);
        boolean channeling = chanting && session.mainIsCharging && session.nonChargingFired;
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

    private static boolean isClientLocalMainHandStack(ItemStack stack) {
        try {
            Boolean res = net.minecraftforge.fml.DistExecutor.unsafeCallWhenOn(
                    net.minecraftforge.api.distmarker.Dist.CLIENT,
                    () -> () -> com.luckgoose.goosecurios.client.NineCalamitiesClientDisplay.isLocalMainHandStack(stack)
            );
            return Boolean.TRUE.equals(res);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
