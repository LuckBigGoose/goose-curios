package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.mixin.PlaybookLivingEntityAccessor;
import com.luckgoose.goosecurios.util.ClientUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * 千面戏谱【切招无攻击前摇】双端安全协调门面。
 * <p>
 * 遵循「仅在实际跳过前摇时消耗」原则，分别隔离服务端与客户端的瞬态状态，避免单机双线程互相覆盖或误耗。
 */
public final class PlaybookQuickSwapHooks {

    private record MeleePrimeState(long primedTick, int delayTicks, int selectedSlot) {
    }

    private static final class RangedBoostState {
        final long startTick;
        final ItemStack stack;
        final int boostTicks;
        long releaseStopTick = -1L;

        RangedBoostState(long startTick, ItemStack stack, int boostTicks) {
            this.startTick = startTick;
            this.stack = stack;
            this.boostTicks = boostTicks;
        }
    }

    public record RangedReleaseDecision(int adjustedTimeLeft, boolean skippedWindup) {
    }

    private record GoetyChargingBypass(long useStartTick, long untilTick, ItemStack stack) {
    }

    /** 每侧独立的瞬态瞬切状态容器：服务端/客户端各自在单线程访问，用普通 HashMap 零锁隔离。 */
    private static final class SideState {
        final Map<UUID, MeleePrimeState> meleePrime = new HashMap<>();
        final Map<UUID, RangedBoostState> rangedBoost = new HashMap<>();
        final Map<UUID, GoetyChargingBypass> goetyChargingBypass = new HashMap<>();

        void clearPlayer(UUID id) {
            meleePrime.remove(id);
            rangedBoost.remove(id);
            goetyChargingBypass.remove(id);
        }

        void clearAll() {
            meleePrime.clear();
            rangedBoost.clear();
            goetyChargingBypass.clear();
        }
    }

    private static final SideState SERVER_STATE = new SideState();
    private static final SideState CLIENT_STATE = new SideState();

    @Nullable
    private static SideState sideFor(@Nullable Player player) {
        if (player == null) {
            return null;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() ? CLIENT_STATE : null;
        }
        return SERVER_STATE;
    }

    // 客户端记录 TACZ 瞬切拔枪时间戳（ms），用于精准判断客户端开火是否真的跳过了拔枪前摇
    private static volatile long clientTaczQuickDrawUntilMs;

    // TACZ 服务端读取真实（未跳过）拔枪冷却时的重入护栏
    private static final ThreadLocal<Boolean> READING_RAW_TACZ_DRAW_CD = new ThreadLocal<>();

    // Iron's Spells 测量真实原始吟唱时间与记录本次 attemptInitiateCast 是否确实跳过前摇（单线程栈标志，零 AtomicInteger CAS）
    private static volatile Thread measuringIronsThread;
    private static int measuringIronsDepth;
    private static volatile Thread skippedIronsThread;
    @Nullable
    private static UUID skippedIronsPlayer;

    private PlaybookQuickSwapHooks() {
    }

    public static boolean isQuickSwapReady(@Nullable LivingEntity entity, @Nullable CombatStyle targetStyle) {
        if (!(entity instanceof Player player) || targetStyle == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() && PlaybookState.isClientLocalQuickSwapReadyFor(targetStyle);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        if (!PlaybookState.isServerEquipped(serverPlayer.getUUID())) {
            return false;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(serverPlayer.getUUID());
        return data != null && data.canQuickSwapTo(targetStyle, serverPlayer.level().getGameTime());
    }

    public static boolean consumeQuickSwap(@Nullable LivingEntity entity, @Nullable CombatStyle targetStyle) {
        if (!(entity instanceof Player player) || targetStyle == null) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() && PlaybookState.consumeClientLocalQuickSwap(targetStyle);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        if (!PlaybookState.isServerEquipped(serverPlayer.getUUID())) {
            return false;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(serverPlayer.getUUID());
        if (data == null) {
            return false;
        }
        long nowTick = serverPlayer.level().getGameTime();
        if (!data.consumeQuickSwap(targetStyle, nowTick)) {
            return false;
        }
        if (PlaybookSettings.isSoundEffectsEnabled(data.equippedSettingsMask())) {
            serverPlayer.serverLevel().playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                    SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.PLAYERS, 0.36F, 1.58F);
            serverPlayer.serverLevel().playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.26F, 1.78F);
        }
        PlaybookEventHandler.forceSyncQuickSwap(serverPlayer);
        return true;
    }

    // ==================== 白刃（VANILLA_MELEE） ====================

    /**
     * 仅对真正带有主手攻击伤害属性的非拔刀/非枪械/非魔杖/非弓弩近战武器生效，过滤食物、方块、纯法书等杂物。
     */
    public static boolean isValidMeleeQuickSwapItem(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof BowItem || item instanceof CrossbowItem) {
            return false;
        }
        if (PlaybookStyleResolver.isSlashBladeItem(stack)) {
            return false;
        }
        if (PlaybookStyleResolver.isTaczGunItem(stack)) {
            return false;
        }
        if (PlaybookStyleResolver.isGoetyWandItem(stack)) {
            return false;
        }
        return stack.getAttributeModifiers(EquipmentSlot.MAINHAND).containsKey(Attributes.ATTACK_DAMAGE);
    }

    public static void onPlayerMainHandSwap(@Nullable Player player) {
        SideState side = sideFor(player);
        if (side == null) {
            return;
        }
        if (!side.meleePrime.isEmpty()) {
            side.meleePrime.remove(player.getUUID());
        }
        if (isQuickSwapReady(player, CombatStyle.VANILLA_MELEE)
                && isValidMeleeQuickSwapItem(player.getMainHandItem())) {
            primeFullMeleeInternal(player, side.meleePrime);
        }
    }

    /**
     * 切招瞬间若手上原本就握着冷却未满的白刃武器（如快捷键释放铁咒后），补满冷却并登记瞬切充能；
     * 若冷却原本就已 100% 满，则不登记也不消耗。
     */
    public static void primeFullMeleeIfHolding(@Nullable Player player) {
        SideState side = sideFor(player);
        if (side == null
                || !isQuickSwapReady(player, CombatStyle.VANILLA_MELEE)
                || !isValidMeleeQuickSwapItem(player.getMainHandItem())) {
            return;
        }
        int delayTicks = Math.max(1, (int) Math.ceil(player.getCurrentItemAttackStrengthDelay()));
        PlaybookLivingEntityAccessor accessor = (PlaybookLivingEntityAccessor) player;
        if (accessor.goose_curios$getAttackStrengthTicker() >= delayTicks) {
            return;
        }
        primeFullMeleeInternal(player, side.meleePrime);
    }

    private static void primeFullMeleeInternal(Player player, Map<UUID, MeleePrimeState> map) {
        int delayTicks = Math.max(1, (int) Math.ceil(player.getCurrentItemAttackStrengthDelay()));
        int requiredTicks = delayTicks + 1;
        PlaybookLivingEntityAccessor accessor = (PlaybookLivingEntityAccessor) player;
        if (accessor.goose_curios$getAttackStrengthTicker() < requiredTicks) {
            accessor.goose_curios$setAttackStrengthTicker(requiredTicks);
        }
        map.put(player.getUUID(), new MeleePrimeState(
                player.level().getGameTime(),
                delayTicks,
                player.getInventory().selected
        ));
    }

    public static boolean hasAnyClientMeleePrime() {
        return !CLIENT_STATE.meleePrime.isEmpty();
    }

    public static boolean hasActiveMeleePrime(@Nullable Player player) {
        SideState side = sideFor(player);
        if (side == null || side.meleePrime.isEmpty()) {
            return false;
        }
        MeleePrimeState state = side.meleePrime.get(player.getUUID());
        if (state == null) {
            return false;
        }
        long elapsed = player.level().getGameTime() - state.primedTick();
        if (state.selectedSlot() != player.getInventory().selected
                || elapsed < 0L
                || elapsed >= state.delayTicks()
                || !isQuickSwapReady(player, CombatStyle.VANILLA_MELEE)) {
            side.meleePrime.remove(player.getUUID());
            return false;
        }
        return true;
    }

    /**
     * 仅当本次近战挥击确实受益于切槽/瞬切免冷却（在原本自然蓄满前出刀）时才消耗白刃瞬切资格；
     * 既避免原本已满冷却时误耗，也封堵空挥后切槽反复白嫖。
     */
    public static boolean consumePrimedMeleeIfActive(@Nullable Player player) {
        SideState side = sideFor(player);
        if (side == null || side.meleePrime.isEmpty()) {
            return false;
        }
        MeleePrimeState state = side.meleePrime.remove(player.getUUID());
        if (state == null) {
            return false;
        }
        long elapsed = player.level().getGameTime() - state.primedTick();
        if (state.selectedSlot() == player.getInventory().selected && elapsed >= 0L && elapsed < state.delayTicks()) {
            return consumeQuickSwap(player, CombatStyle.VANILLA_MELEE);
        }
        return false;
    }

    // ==================== 远矢（VANILLA_ARROW：弓 / 三叉戟） ====================

    public static void advanceUseItemCharge(@Nullable LivingEntity entity, int ticksToAdvance) {
        if (entity == null || ticksToAdvance <= 0 || !entity.isUsingItem()) {
            return;
        }
        PlaybookLivingEntityAccessor accessor = (PlaybookLivingEntityAccessor) entity;
        int remaining = accessor.goose_curios$getUseItemRemaining();
        if (remaining > 1) {
            accessor.goose_curios$setUseItemRemaining(Math.max(1, remaining - ticksToAdvance));
        }
    }

    public static void beginRangedQuickDraw(@Nullable Player player, @Nullable ItemStack stack, int boostTicks) {
        SideState side = sideFor(player);
        if (side == null || stack == null || stack.isEmpty() || boostTicks <= 0 || !player.isUsingItem()
                || player.getUseItem() != stack) {
            return;
        }
        if (!side.rangedBoost.isEmpty()) {
            side.rangedBoost.remove(player.getUUID());
        }
        if (!isQuickSwapReady(player, CombatStyle.VANILLA_ARROW)) {
            return;
        }
        advanceUseItemCharge(player, boostTicks);
        side.rangedBoost.put(player.getUUID(), new RangedBoostState(player.level().getGameTime(), stack, boostTicks));
    }

    /**
     * 结算弓/三叉戟松手蓄力：
     * <ul>
     *   <li>若真实按住时长已达到满蓄（{@code >= fullChargeTicks}），不消耗瞬切资格；</li>
     *   <li>若真实按住不足满蓄且当前瞬切仍有效，保持满蓄并标记待消耗；</li>
     *   <li>若起手被加速但中途瞬切已过期/被他流派消耗，则回退提前推进的 tick，杜绝过期白嫖。</li>
     * </ul>
     */
    public static RangedReleaseDecision prepareRangedRelease(@Nullable Player player,
                                                             @Nullable ItemStack stack,
                                                             int timeLeft,
                                                             int fullChargeTicks,
                                                             int useDuration) {
        SideState side = sideFor(player);
        if (side == null || stack == null || stack.isEmpty()) {
            return new RangedReleaseDecision(timeLeft, false);
        }
        RangedBoostState boost = side.rangedBoost.isEmpty() ? null : side.rangedBoost.remove(player.getUUID());
        boolean boostedThisUse = boost != null && boost.stack == stack;
        int realElapsed = boostedThisUse
                ? (int) Math.max(0L, Math.min(Integer.MAX_VALUE, player.level().getGameTime() - boost.startTick))
                : Math.max(0, useDuration - timeLeft);

        if (realElapsed >= fullChargeTicks) {
            return new RangedReleaseDecision(timeLeft, false);
        }
        if (isQuickSwapReady(player, CombatStyle.VANILLA_ARROW)) {
            int fullTimeLeft = useDuration - fullChargeTicks;
            return new RangedReleaseDecision(Math.min(timeLeft, fullTimeLeft), true);
        }
        if (boostedThisUse) {
            int restored = Math.min(useDuration, timeLeft + boost.boostTicks);
            return new RangedReleaseDecision(restored, false);
        }
        return new RangedReleaseDecision(timeLeft, false);
    }

    public static boolean hasActiveRangedBoost(@Nullable Player player, @Nullable ItemStack stack) {
        SideState side = sideFor(player);
        if (side == null || stack == null || stack.isEmpty() || side.rangedBoost.isEmpty()) {
            return false;
        }
        RangedBoostState boost = side.rangedBoost.get(player.getUUID());
        return boost != null && boost.stack == stack;
    }

    /**
     * 在 {@code LivingEntityUseItemEvent.Stop} 阶段标记释放开始；
     * 若起手曾加速但中途瞬切已失效，则立刻回退提前推进的蓄力时间（覆盖所有重写 {@code releaseUsing} 的自定义弓/三叉戟）。
     */
    public static int onRangedUseStop(@Nullable Player player, @Nullable ItemStack stack, int duration) {
        SideState side = sideFor(player);
        if (side == null || stack == null || stack.isEmpty() || side.rangedBoost.isEmpty()) {
            return duration;
        }
        RangedBoostState boost = side.rangedBoost.get(player.getUUID());
        if (boost == null || boost.stack != stack) {
            return duration;
        }
        long nowTick = player.level().getGameTime();
        long realElapsed = Math.max(0L, nowTick - boost.startTick);
        if (realElapsed < boost.boostTicks && !isQuickSwapReady(player, CombatStyle.VANILLA_ARROW)) {
            side.rangedBoost.remove(player.getUUID(), boost);
            int useDuration = stack.getUseDuration();
            int restored = Math.min(useDuration, duration + boost.boostTicks);
            // Forge 1.20.1 ForgeEventFactory.onUseItemStop 不会把 event.getDuration() 回写到 LivingEntity.useItemRemaining
            if (player instanceof PlaybookLivingEntityAccessor accessor) {
                accessor.goose_curios$setUseItemRemaining(restored);
            }
            return restored;
        }
        boost.releaseStopTick = nowTick;
        return duration;
    }

    /**
     * 兼容不调用 {@code super.releaseUsing} 的自定义弓子类（如勇3 {@code SpellBow}）：
     * 若原版 {@code BowItem.releaseUsing} Mixin 未消费本次拉弓加速，则在 {@code ArrowLooseEvent} 中统一结算并消耗瞬切资格。
     */
    public static int onArrowLoose(@Nullable Player player, @Nullable ItemStack bow, int charge, boolean hasAmmo) {
        if (!hasActiveRangedBoost(player, bow) || player == null || bow == null) {
            return charge;
        }
        int useDuration = bow.getUseDuration();
        int timeLeft = Math.max(0, useDuration - charge);
        RangedReleaseDecision decision = prepareRangedRelease(
                player, bow, timeLeft, BowItem.MAX_DRAW_DURATION, useDuration
        );
        if (decision.skippedWindup() && hasAmmo) {
            consumeQuickSwap(player, CombatStyle.VANILLA_ARROW);
        }
        return Math.max(0, useDuration - decision.adjustedTimeLeft());
    }

    /**
     * 每 tick 清理已中断使用（如滚轮切槽取消拉弓）或未走标准事件链释放的自定义弓/三叉戟残留加速记录，防止内存泄漏与无限白嫖。
     */
    public static void pruneInactiveRangedBoost(@Nullable Player player) {
        SideState side = sideFor(player);
        if (side == null || side.rangedBoost.isEmpty()) {
            return;
        }
        RangedBoostState boost = side.rangedBoost.get(player.getUUID());
        if (boost == null || (player.isUsingItem() && player.getUseItem() == boost.stack)) {
            return;
        }
        if (side.rangedBoost.remove(player.getUUID(), boost) && boost.releaseStopTick >= 0L) {
            long realElapsed = Math.max(0L, boost.releaseStopTick - boost.startTick);
            if (realElapsed < boost.boostTicks) {
                consumeQuickSwap(player, CombatStyle.VANILLA_ARROW);
            }
        }
    }

    // ==================== 火器（TACZ 双端拔枪辅助） ====================

    public static boolean isReadingRawTaczDrawCooldown() {
        return Boolean.TRUE.equals(READING_RAW_TACZ_DRAW_CD.get());
    }

    public static long readRawTaczDrawCooldown(LongSupplier rawCooldownSupplier) {
        Boolean previous = READING_RAW_TACZ_DRAW_CD.get();
        READING_RAW_TACZ_DRAW_CD.set(Boolean.TRUE);
        try {
            return rawCooldownSupplier.getAsLong();
        } finally {
            if (previous == null) {
                READING_RAW_TACZ_DRAW_CD.remove();
            } else {
                READING_RAW_TACZ_DRAW_CD.set(previous);
            }
        }
    }

    public static void markClientTaczQuickDraw(long durationMs) {
        long clamped = Math.max(100L, Math.min(5000L, durationMs));
        clientTaczQuickDrawUntilMs = System.currentTimeMillis() + clamped;
    }

    public static boolean isClientWithinTaczQuickDrawWindow() {
        return System.currentTimeMillis() <= clientTaczQuickDrawUntilMs;
    }

    public static void clearClientTaczQuickDraw() {
        clientTaczQuickDrawUntilMs = 0L;
    }

    // ==================== 铁咒（Iron's Spells 真实读条判定） ====================

    public static boolean isMeasuringIronsOriginalCastTime() {
        return measuringIronsThread == Thread.currentThread() && measuringIronsDepth > 0;
    }

    public static int measureIronsOriginalCastTime(IntSupplier supplier) {
        Thread prev = measuringIronsThread;
        measuringIronsThread = Thread.currentThread();
        measuringIronsDepth++;
        try {
            return supplier.getAsInt();
        } finally {
            if (--measuringIronsDepth <= 0) {
                measuringIronsDepth = 0;
                measuringIronsThread = prev;
            }
        }
    }

    public static void markIronsCastTimeSkipped(@Nullable LivingEntity entity) {
        UUID id = entity != null ? entity.getUUID() : null;
        if (id != null) {
            skippedIronsPlayer = id;
            skippedIronsThread = Thread.currentThread();
        }
    }

    public static boolean consumeIronsCastTimeSkipped(@Nullable LivingEntity entity) {
        if (skippedIronsThread != Thread.currentThread()) {
            return false;
        }
        UUID marked = skippedIronsPlayer;
        skippedIronsPlayer = null;
        skippedIronsThread = null;
        return entity != null && marked != null && marked.equals(entity.getUUID());
    }

    public static void clearIronsCastTimeSkipped() {
        if (skippedIronsThread == Thread.currentThread()) {
            skippedIronsPlayer = null;
            skippedIronsThread = null;
        }
    }

    // ==================== 居合（SLASHBLADE 兼容易冲突护栏） ====================

    public static boolean isIaijutsuBlockingSlashBlade(@Nullable LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return false;
        }
        if (player.level().isClientSide()) {
            return player.isLocalPlayer() && ClientUtils.isIaijutsuEquipped();
        }
        return IaijutsuIroncladState.isEquipped(player.getUUID());
    }

    // ==================== 诡术（GOETY 引导法术起手免前摇） ====================

    public static void armGoetyChargingBypass(@Nullable Player player, @Nullable ItemStack stack, int durationTicks) {
        SideState side = sideFor(player);
        if (side == null || stack == null || stack.isEmpty() || durationTicks <= 0) {
            return;
        }
        long nowTick = player.level().getGameTime();
        long useStartTick = player.isUsingItem() && player.getUseItem() == stack
                ? nowTick - Math.max(0, player.getTicksUsingItem())
                : -1L;
        long graceTicks = Math.max(durationTicks, 10) + 5L;
        side.goetyChargingBypass.put(player.getUUID(), new GoetyChargingBypass(useStartTick, nowTick + graceTicks, stack));
    }

    /**
     * Goety 引导类聚晶（IChargingSpell）跳过 castUp 启动前摇：
     * 绑定当前魔杖实例与本次使用起始 tick，被切槽/击退打断后再次起手绝不残留白嫖。
     */
    public static boolean shouldBypassGoetyChargingCastUp(@Nullable LivingEntity entity,
                                                          @Nullable ItemStack stack,
                                                          int originalCastUp) {
        if (!(entity instanceof Player player) || stack == null || stack.isEmpty() || originalCastUp <= 0) {
            return false;
        }
        SideState side = sideFor(player);
        if (side == null) {
            return false;
        }
        Map<UUID, GoetyChargingBypass> bypassMap = side.goetyChargingBypass;
        UUID uuid = player.getUUID();
        long nowTick = player.level().getGameTime();
        long currentUseStartTick = nowTick - Math.max(0, player.getTicksUsingItem());
        GoetyChargingBypass bypass = bypassMap.isEmpty() ? null : bypassMap.get(uuid);
        if (bypass != null) {
            if (player.isUsingItem()
                    && player.getUseItem() == stack
                    && bypass.stack() == stack
                    && nowTick <= bypass.untilTick()) {
                if (bypass.useStartTick() < 0L) {
                    bypassMap.put(uuid, new GoetyChargingBypass(currentUseStartTick, nowTick + originalCastUp + 1L, stack));
                    return true;
                }
                if (Math.abs(currentUseStartTick - bypass.useStartTick()) <= 1L) {
                    return true;
                }
            }
            bypassMap.remove(uuid);
        }
        if (player.getTicksUsingItem() <= originalCastUp && consumeQuickSwap(player, CombatStyle.GOETY_FOCUS)) {
            bypassMap.put(uuid, new GoetyChargingBypass(currentUseStartTick, nowTick + originalCastUp + 1L, stack));
            return true;
        }
        return false;
    }

    public static void clearGoetyChargingBypass(@Nullable LivingEntity entity) {
        if (entity == null) {
            return;
        }
        Map<UUID, GoetyChargingBypass> bypassMap = entity.level().isClientSide()
                ? CLIENT_STATE.goetyChargingBypass
                : SERVER_STATE.goetyChargingBypass;
        if (!bypassMap.isEmpty()) {
            bypassMap.remove(entity.getUUID());
        }
    }

    // ==================== 生命周期清理 ====================

    public static void clearServerPlayer(@Nullable UUID playerUuid) {
        if (playerUuid != null) {
            SERVER_STATE.clearPlayer(playerUuid);
        }
    }

    public static void clearAllServer() {
        SERVER_STATE.clearAll();
    }

    public static void clearAllClient() {
        CLIENT_STATE.clearAll();
        clientTaczQuickDrawUntilMs = 0L;
    }
}
