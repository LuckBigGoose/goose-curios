package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.Arrays;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 倦怠剧场的千面戏谱服务端事件处理器
 */
public class PlaybookEventHandler {

    private static final UUID VARIATION_SPEED_UUID = UUID.fromString("4e8a9c15-72b4-4d30-a916-c35f18e02b47");
    private static final String VARIATION_SPEED_NAME = "goose_curios:playbook_variation_speed";
    private static final int SYNC_INTERVAL_TICKS = 3;
    private static final int SYNC_DRIFT_RESYNC_TICKS = 40;
    private static final long FINALE_DAMAGE_DELAY_TICKS = 1L;
    public static final int FINALE_MASK_COUNT = 8;
    public static final double FINALE_SLASHBLADE_INTENT_PER_MASK = 0.125D;
    public static final double FINALE_HEAL_RATIO_PER_MASK = 0.06D;
    private static final int FINALE_RETRACT_WINDOW_TICKS = 10;
    private static final int FINALE_RETRACT_SOUND_LEAD_TICKS = 7;
    private static final int[] FLIP_ORDER = {0, 4, 2, 6, 1, 5, 3, 7};

    private static final ThreadLocal<Boolean> IN_PLAYBOOK_BONUS_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Queue<PendingSpotlightStrike> PENDING_STRIKES = new ConcurrentLinkedQueue<>();
    private static final Map<UUID, ActiveFinaleStage> ACTIVE_FINALES = new ConcurrentHashMap<>();
    record SentSyncState(PlaybookSyncPacket packet, long sentTick) {
    }

    private static final Map<UUID, SentSyncState> LAST_SENT_SYNC = new ConcurrentHashMap<>();
    /** 同 tick 内由 onLivingHurt 标记的待合批同步玩家集合，防止 AoE 命中 50 怪单 tick 狂发 50 个同步包。 */
    private static final java.util.Set<UUID> DIRTY_HURT_SYNC = ConcurrentHashMap.newKeySet();

    private record PendingSpotlightStrike(
            UUID attackerUuid,
            ServerLevel level,
            int targetEntityId,
            float damage,
            long executeTick,
            boolean isGrandFinale,
            int colorRgb,
            int tierOrdinal
    ) {
    }

    private static final class ActiveFinaleStage {
        final UUID playerUuid;
        final int actorEntityId;
        final ServerLevel level;
        final int targetEntityId;
        final PlaybookState.Params params;
        final int triggerStyleOrdinal;
        final int[] maskStyles = new int[FINALE_MASK_COUNT];
        long endTick;
        int flippedCount;
        long lastFlipTick = -10000L;
        int lastFlippedStyle = -1;
        boolean targetDiedBeforeFlip;
        boolean retractSoundPlayed;
        boolean retractBroadcasted;
        double lastX;
        double lastY;
        double lastZ;

        ActiveFinaleStage(ServerPlayer player, ServerLevel level, LivingEntity target,
                          long endTick, PlaybookState.Params params, int triggerStyleOrdinal) {
            this.playerUuid = player.getUUID();
            this.actorEntityId = player.getId();
            this.level = level;
            this.targetEntityId = target.getId();
            this.endTick = endTick;
            this.params = params;
            this.triggerStyleOrdinal = triggerStyleOrdinal;
            this.lastX = target.getX();
            this.lastY = target.getY(0.5D);
            this.lastZ = target.getZ();
            Arrays.fill(this.maskStyles, -1);
        }
    }

    public static boolean isInPlaybookBonusDamage() {
        return Boolean.TRUE.equals(IN_PLAYBOOK_BONUS_DAMAGE.get());
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
            refreshEquipment(player, true);
        }
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer
                && event.getTarget() instanceof ServerPlayer target) {
            UUID targetUuid = target.getUUID();
            boolean targetEquipped = PlaybookState.isServerEquipped(targetUuid);
            if (!targetEquipped && !Boolean.FALSE.equals(
                    com.luckgoose.goosecurios.util.CurioPresenceIndex.getCachedServerPlayerBit(
                            targetUuid, com.luckgoose.goosecurios.util.CurioPresenceIndex.BIT_PLAYBOOK))) {
                targetEquipped = isPlaybookEquipped(target);
            }
            PlaybookState.PlayerData data = PlaybookState.getIfPresent(targetUuid);
            int styleOrd = (targetEquipped && data != null) ? data.wornMaskStyleOrdinal() : -1;
            int settingsMask = targetEquipped
                    ? (data != null ? data.equippedSettingsMask() : getEquippedSettingsMask(target))
                    : PlaybookSettings.DEFAULT_MASK;
            ModNetwork.sendToPlayer(viewer,
                    new PlaybookMaskSyncPacket(targetUuid, targetEquipped, styleOrd, styleOrd,
                            PlaybookMaskSyncPacket.Action.SYNC, settingsMask));
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
            CurioConfigSyncPacket.sendTo(player);
            refreshEquipment(player, true);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            ActiveFinaleStage stage = ACTIVE_FINALES.get(uuid);
            if (stage != null && stage.level != player.serverLevel()) {
                ACTIVE_FINALES.remove(uuid, stage);
                broadcastFinaleRetract(stage, 6);
            }
            LAST_SENT_SYNC.remove(uuid);
            CurioConfigSyncPacket.sendTo(player);
            refreshEquipment(player, true);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            ActiveFinaleStage stage = ACTIVE_FINALES.remove(uuid);
            if (stage != null) {
                broadcastFinaleRetract(stage, 6);
            }
            removeVariationSpeedModifier(player);
            PlaybookState.resetCombatState(uuid);
            PlaybookState.PlayerData data = PlaybookState.getIfPresent(uuid);
            if (data != null) {
                data.resetWornMask();
            }
            if (PlaybookState.isServerEquipped(uuid)) {
                PlaybookState.Params params = currentParams();
                PlaybookState.PlayerData live = PlaybookState.getOrCreate(uuid);
                int settingsMask = getEquippedSettingsMask(player);
                live.setEquippedSettingsMask(settingsMask);
                syncToClient(player, live, player.level().getGameTime(), params, true);
                broadcastMaskState(player, true, -1, -1, PlaybookMaskSyncPacket.Action.SYNC, settingsMask);
            }
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        if (event.getEntity() instanceof ServerPlayer player) {
            removeVariationSpeedModifier(player);
        }
        ActiveFinaleStage stage = ACTIVE_FINALES.remove(uuid);
        if (stage != null) {
            broadcastFinaleRetract(stage, 6);
        }
        PlaybookState.clearPlayer(uuid);
        PlaybookStyleResolver.clearPlayerModState(uuid);
        PlaybookQuickSwapHooks.clearServerPlayer(uuid);
        LAST_SENT_SYNC.remove(uuid);
        DIRTY_HURT_SYNC.remove(uuid);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        PENDING_STRIKES.clear();
        ACTIVE_FINALES.clear();
        LAST_SENT_SYNC.clear();
        DIRTY_HURT_SYNC.clear();
        IN_PLAYBOOK_BONUS_DAMAGE.set(Boolean.FALSE);
        PlaybookState.clearAll();
        PlaybookStyleResolver.clearAllModState();
        PlaybookQuickSwapHooks.clearAllServer();
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var item = ModItems.THOUSAND_MASKS_PLAYBOOK.get();
            if (event.getFrom().is(item) || event.getTo().is(item)) {
                PlaybookState.requestEquipmentRefresh(player.getUUID());
            }
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!DIRTY_HURT_SYNC.isEmpty() && event.getServer() != null) {
            PlaybookState.Params params = currentParams();
            Iterator<UUID> syncIt = DIRTY_HURT_SYNC.iterator();
            while (syncIt.hasNext()) {
                UUID playerId = syncIt.next();
                syncIt.remove();
                if (!PlaybookState.isServerEquipped(playerId)) {
                    continue;
                }
                ServerPlayer player = event.getServer().getPlayerList().getPlayer(playerId);
                if (player == null) {
                    continue;
                }
                PlaybookState.PlayerData data = PlaybookState.getIfPresent(playerId);
                if (data != null) {
                    syncToClient(player, data, player.level().getGameTime(), params, false);
                }
            }
        }
        if (!PENDING_STRIKES.isEmpty()) {
            Iterator<PendingSpotlightStrike> it = PENDING_STRIKES.iterator();
            while (it.hasNext()) {
                PendingSpotlightStrike strike = it.next();
                if (strike.level().getGameTime() < strike.executeTick()) {
                    continue;
                }
                it.remove();
                executeSpotlightStrike(strike);
            }
        }
        if (!ACTIVE_FINALES.isEmpty()) {
            Iterator<Map.Entry<UUID, ActiveFinaleStage>> it = ACTIVE_FINALES.entrySet().iterator();
            while (it.hasNext()) {
                ActiveFinaleStage stage = it.next().getValue();
                if (stage.level == null || stage.level.getServer() == null || !stage.level.getServer().isRunning()) {
                    it.remove();
                    continue;
                }
                ServerPlayer owner = stage.level.getServer().getPlayerList().getPlayer(stage.playerUuid);
                if (owner == null || !owner.isAlive() || owner.level() != stage.level
                        || !PlaybookState.isServerEquipped(stage.playerUuid)) {
                    it.remove();
                    broadcastFinaleRetract(stage, 6);
                    continue;
                }
                long nowTick = stage.level.getGameTime();
                Entity target = stage.level.getEntity(stage.targetEntityId);
                if (target instanceof LivingEntity living && living.isAlive()) {
                    stage.lastX = living.getX();
                    stage.lastY = living.getY(0.5D);
                    stage.lastZ = living.getZ();
                } else {
                    if (stage.flippedCount == 0 && !stage.targetDiedBeforeFlip && stage.triggerStyleOrdinal >= 0) {
                        stage.targetDiedBeforeFlip = true;
                        int slot = FLIP_ORDER[stage.flippedCount++];
                        stage.maskStyles[slot] = stage.triggerStyleOrdinal;
                        stage.lastFlippedStyle = stage.triggerStyleOrdinal;
                        CombatStyle trig = CombatStyle.byOrdinal(stage.triggerStyleOrdinal);
                        if (trig != null) {
                            ModNetwork.CHANNEL.send(
                                    PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                                            stage.lastX, stage.lastY, stage.lastZ, 96.0D, stage.level.dimension())),
                                    new PlaybookFxPacket(PlaybookFxPacket.Kind.FINALE_MASK_FLIP,
                                            stage.lastX, stage.lastY, stage.lastZ,
                                            trig.colorRgb(), stage.triggerStyleOrdinal,
                                            stage.targetEntityId, slot, stage.actorEntityId));
                        }
                    }
                    if (stage.endTick - nowTick > FINALE_RETRACT_WINDOW_TICKS) {
                        stage.endTick = nowTick + FINALE_RETRACT_WINDOW_TICKS;
                        broadcastFinaleRetract(stage, FINALE_RETRACT_WINDOW_TICKS);
                    }
                }

                if (!stage.retractSoundPlayed && nowTick >= stage.endTick - FINALE_RETRACT_SOUND_LEAD_TICKS) {
                    stage.retractSoundPlayed = true;
                    PlaybookState.PlayerData ownerData = PlaybookState.getIfPresent(stage.playerUuid);
                    int ownerMask = ownerData != null ? ownerData.equippedSettingsMask() : PlaybookSettings.DEFAULT_MASK;
                    if (PlaybookSettings.isSoundEffectsEnabled(ownerMask)) {
                        if (stage.flippedCount > 0) {
                            stage.level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                    SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.55F, 1.45F);
                        } else {
                            stage.level.playSound(null, stage.lastX, stage.lastY, stage.lastZ,
                                    SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.55F, 1.20F);
                        }
                    }
                }

                if (nowTick >= stage.endTick) {
                    it.remove();
                    settleFinaleStageRecovery(stage);
                }
            }
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        PlaybookQuickSwapHooks.pruneInactiveRangedBoost(player);
        if (PlaybookState.consumeEquipmentRefresh(uuid)) {
            refreshEquipment(player, false);
        }
        if (!PlaybookState.isServerEquipped(uuid)) {
            return;
        }

        long nowTick = player.level().getGameTime();
        PlaybookState.Params params = currentParams();
        PlaybookState.PlayerData data = PlaybookState.getOrCreate(uuid);
        boolean stateJumped = PlaybookState.tick(data, nowTick, params);
        updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));

        if (stateJumped || player.tickCount % SYNC_INTERVAL_TICKS == 0) {
            syncToClient(player, data, nowTick, params, stateJumped);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingEntityUseItemStop(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() instanceof Player player) {
            int adjusted = PlaybookQuickSwapHooks.onRangedUseStop(player, event.getItem(), event.getDuration());
            if (adjusted != event.getDuration()) {
                event.setDuration(adjusted);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onArrowLoose(ArrowLooseEvent event) {
        Player player = event.getEntity();
        if (player == null) {
            return;
        }
        int adjustedCharge = PlaybookQuickSwapHooks.onArrowLoose(
                player, event.getBow(), event.getCharge(), event.hasAmmo());
        if (adjustedCharge != event.getCharge()) {
            event.setCharge(adjustedCharge);
        }
    }

    /**
     * 采集玩家真实的满蓄力近战挥击令牌（原生兼容 BetterCombat 双持与连段，并隔离月之石/星月遗物等后台被动追伤）。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (!PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.Params params = currentParams();
        long nowTick = player.level().getGameTime();
        PlaybookState.PlayerData data = PlaybookState.getOrCreate(player.getUUID());
        data.recordAnyMeleeAttackTick(nowTick);
        float strength = player.getAttackStrengthScale(0.5F);
        if (strength >= (float) params.minMeleeAttackStrength()) {
            data.recordValidMeleeSwing(nowTick, event.getTarget().getId());
            if (PlaybookQuickSwapHooks.hasActiveMeleePrime(player)
                    && PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(player.getMainHandItem())) {
                PlaybookQuickSwapHooks.consumePrimedMeleeIfActive(player);
            }
        }
    }

    /**
     * 跨流派高速切招首段命中时，在无敌帧拦截前破除目标本次受击保护，防止切招被 10 tick 原版无敌帧吞伤。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public void onLivingAttack(LivingAttackEvent event) {
        if (!PlaybookState.hasAnyServerEquipped()) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || isInPlaybookBonusDamage() || event.getAmount() <= 0.0F) {
            return;
        }
        if (target.isInvulnerableTo(event.getSource()) || target.isDeadOrDying()) {
            return;
        }
        ServerPlayer player = PlaybookStyleResolver.resolveAttackingPlayer(event.getSource());
        if (player == null || !PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(player.getUUID());
        if (data == null || data.currentStyle() == null) {
            return;
        }
        long nowTick = player.level().getGameTime();
        PlaybookState.Params params = currentParams();
        PlaybookStyleResolver.Classification cls = PlaybookStyleResolver.classify(
                player, target, event.getSource(), data, nowTick, params, false);
        data.cacheClassification(nowTick, event.getSource(), target.getId(), cls);
        if (cls.kind() == PlaybookStyleResolver.Kind.ACTIVE_STYLE
                && PlaybookState.willTriggerVariation(data, cls.style(), nowTick, params)) {
            target.invulnerableTime = 0;
        }
    }

    /**
     * 核心伤害倍率结算与剧目推进。
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onLivingHurt(LivingHurtEvent event) {
        if (!PlaybookState.hasAnyServerEquipped()) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || isInPlaybookBonusDamage() || event.getAmount() <= 0.0F) {
            return;
        }
        ServerPlayer player = PlaybookStyleResolver.resolveAttackingPlayer(event.getSource());
        if (player == null || !PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }

        long nowTick = player.level().getGameTime();
        PlaybookState.Params params = currentParams();
        PlaybookState.PlayerData data = PlaybookState.getOrCreate(player.getUUID());
        PlaybookStyleResolver.Classification cls = data.consumeCachedClassification(nowTick, event.getSource(), target.getId());
        if (cls != null) {
            if (cls.kind() == PlaybookStyleResolver.Kind.ACTIVE_STYLE) {
                if (cls.style() == CombatStyle.VANILLA_MELEE
                        && PlaybookStyleResolver.requiresMeleeSwingToken(event.getSource())
                        && !data.consumeValidMeleeSwing(nowTick, target.getId())) {
                    cls = PlaybookStyleResolver.Classification.PASSIVE;
                } else if (cls.style() == CombatStyle.SLASHBLADE
                        && event.getSource().getDirectEntity() == player) {
                    data.consumeValidMeleeSwing(nowTick, target.getId());
                }
            }
        } else {
            cls = PlaybookStyleResolver.classify(
                    player, target, event.getSource(), data, nowTick, params, true);
        }

        if (cls.kind() == PlaybookStyleResolver.Kind.EXCLUDED) {
            return;
        }
        if (cls.kind() == PlaybookStyleResolver.Kind.PASSIVE_PROC || cls.style() == null) {
            float mult = PlaybookState.currentPassiveMultiplier(data, nowTick, params);
            if (Math.abs(mult - 1.0F) > 1.0E-4F) {
                event.setAmount(event.getAmount() * mult);
            }
            return;
        }

        int settingsMask = data.equippedSettingsMask();
        boolean soundEnabled = PlaybookSettings.isSoundEffectsEnabled(settingsMask);

        int prevSameActs = data.sameStyleActs();
        int prevWornMask = data.wornMaskStyleOrdinal();
        int newWornMask = cls.style().ordinal();
        if (newWornMask != prevWornMask) {
            data.setWornMaskStyleOrdinal(newWornMask);
            broadcastMaskState(player, true, newWornMask, prevWornMask,
                    PlaybookMaskSyncPacket.Action.FACE_CHANGE, settingsMask);
            if (soundEnabled) {
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.52F, 1.35F);
            }
        }

        float rawPreDamage = event.getAmount();
        PlaybookState.HitEvaluation eval = PlaybookState.onActiveHit(
                data, cls.style(), rawPreDamage, target.getMaxHealth(), target.getId(), nowTick, params);

        event.setAmount(rawPreDamage * eval.damageMultiplier());

        // 若命中后刷新了切招无前摇且玩家手上正握着白刃武器（如快捷键释放铁咒后），立即补满白刃冷却条
        if (data.canQuickSwapTo(CombatStyle.VANILLA_MELEE, nowTick)) {
            PlaybookQuickSwapHooks.primeFullMeleeIfHolding(player);
        }

        // 成就：开幕（首次切招）/ 看客之倦减伤触及下限
        if (eval.variationTriggered()) {
            GooseAdvancements.trigger(player, GooseAdvancements.PLAYBOOK_CURTAIN_UP);
        }
        if (eval.fatigued() && eval.damageMultiplier() <= (float) params.minFatigueMultiplier() + 1.0E-4F) {
            GooseAdvancements.trigger(player, GooseAdvancements.PLAYBOOK_BORED);
        }

        if (eval.echoFloorTargetDamage() > 0.0F) {
            data.armPendingEcho(nowTick, target.getId(), eval.echoFloorTargetDamage());
        } else {
            data.clearPendingEcho();
        }

        ServerLevel serverLevel = player.serverLevel();
        if (eval.finaleTriggered()) {
            applyGrandFinaleRewards(player, target, cls.style(), eval, nowTick, params, soundEnabled);
        } else {
            tryFlipActiveFinaleMask(player, target, cls.style(), nowTick, params, soundEnabled);
            if (eval.variationTriggered()) {
                applyVariationRewards(player, target, data, cls.style(), eval, nowTick, params, soundEnabled);
            } else if (eval.fatigued() && data.sameStyleActs() > prevSameActs && soundEnabled) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.55F, 0.60F);
            }
        }

        DIRTY_HURT_SYNC.add(player.getUUID());
    }

    /**
     * 最终受击伤害确定后，检查是否需要降下【追光回响】补足副流派保底差额。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamage(LivingDamageEvent event) {
        if (!PlaybookState.hasAnyServerEquipped()) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide() || isInPlaybookBonusDamage() || event.getAmount() < 0.0F) {
            return;
        }
        ServerPlayer player = PlaybookStyleResolver.resolveAttackingPlayer(event.getSource());
        if (player == null || !PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(player.getUUID());
        if (data == null) {
            return;
        }
        long nowTick = player.level().getGameTime();
        float echoFloor = data.consumePendingEchoFloor(nowTick, target.getId());
        if (echoFloor <= 0.0F) {
            return;
        }

        PlaybookState.Params params = currentParams();
        float echoDamage = PlaybookState.computeSpotlightEchoDamage(
                echoFloor, event.getAmount(), target.getMaxHealth(), params);
        if (echoDamage > 0.0F
                && target.level() instanceof ServerLevel targetLevel
                && targetLevel == player.serverLevel()) {
            CombatStyle style = data.currentStyle();
            int rgb = style != null ? style.colorRgb() : 0xFFE680;
            PENDING_STRIKES.add(new PendingSpotlightStrike(
                    player.getUUID(),
                    targetLevel,
                    target.getId(),
                    echoDamage,
                    nowTick + 2L,
                    false,
                    rgb,
                    data.tier().ordinal()
            ));
        }
    }

    private static void applyVariationRewards(ServerPlayer player,
                                              LivingEntity target,
                                              PlaybookState.PlayerData data,
                                              CombatStyle style,
                                              PlaybookState.HitEvaluation eval,
                                              long nowTick,
                                              PlaybookState.Params params,
                                              boolean soundEnabled) {
        PlaybookState.Tier tier = eval.tierAfterHit();
        if (tier == PlaybookState.Tier.S && params.variationSpeedTicks() > 0) {
            data.armSpeedBoost(nowTick + params.variationSpeedTicks(), params.variationSpeedSBonus());
            updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));
        } else if ((tier == PlaybookState.Tier.SS || tier == PlaybookState.Tier.SSS) && params.variationSpeedTicks() > 0) {
            data.armSpeedBoost(nowTick + params.variationSpeedTicks(), params.variationSpeedSsBonus());
            updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));
        }

        if ((tier == PlaybookState.Tier.SS || tier == PlaybookState.Tier.SSS)
                && params.variationSsMissingHealRatio() > 0.0D && player.isAlive()) {
            float missing = Math.max(0.0F, player.getMaxHealth() - player.getHealth());
            if (missing > 0.1F) {
                player.heal((float) (missing * params.variationSsMissingHealRatio()));
            }
        }

        if (soundEnabled) {
            float pitch = 0.90F + 0.14F * tier.ordinal();
            ServerLevel level = player.serverLevel();
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, pitch);
        }
    }

    private static void applyGrandFinaleRewards(ServerPlayer player,
                                                LivingEntity target,
                                                CombatStyle triggerStyle,
                                                PlaybookState.HitEvaluation eval,
                                                long nowTick,
                                                PlaybookState.Params params,
                                                boolean soundEnabled) {
        int durationTicks = Math.max(20, params.encoreDurationTicks());
        // 成就：终幕谢礼触发
        GooseAdvancements.trigger(player, GooseAdvancements.PLAYBOOK_OVATION);

        if (!(target.level() instanceof ServerLevel targetLevel) || targetLevel != player.serverLevel()) {
            return;
        }

        if (eval.finaleBurstDamage() > 0.0F) {
            PENDING_STRIKES.add(new PendingSpotlightStrike(
                    player.getUUID(),
                    targetLevel,
                    target.getId(),
                    eval.finaleBurstDamage(),
                    nowTick + FINALE_DAMAGE_DELAY_TICKS,
                    true,
                    0xFFD966,
                    PlaybookState.Tier.SSS.ordinal()
            ));
        }

        ActiveFinaleStage previous = ACTIVE_FINALES.remove(player.getUUID());
        if (previous != null) {
            broadcastFinaleRetract(previous, 4);
            settleFinaleStageRecovery(previous);
        }

        ACTIVE_FINALES.put(player.getUUID(), new ActiveFinaleStage(
                player,
                targetLevel,
                target,
                nowTick + durationTicks,
                params,
                triggerStyle != null ? triggerStyle.ordinal() : -1
        ));

        if (soundEnabled) {
            targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.90F, 0.60F);
            targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.90F, 0.92F);
            targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.75F, 0.82F);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.GRAND_FINALE,
                        target.getX(), target.getY(0.5D), target.getZ(),
                        0xFFD966, PlaybookState.Tier.SSS.ordinal(), target.getId(), durationTicks, player.getId()));
    }

    /**
     * 空白面具翻开判定：禁止同一流派连续翻开（不允许 A→A→A→A），允许不同流派交替翻开（如 A→B→A→B）；首张面具不限流派。
     */
    static boolean canFlipFinaleMask(int lastFlippedStyleOrdinal, CombatStyle incomingStyle) {
        if (incomingStyle == null) {
            return false;
        }
        return lastFlippedStyleOrdinal < 0 || incomingStyle.ordinal() != lastFlippedStyleOrdinal;
    }

    private static void tryFlipActiveFinaleMask(ServerPlayer player,
                                                LivingEntity target,
                                                CombatStyle style,
                                                long nowTick,
                                                PlaybookState.Params params,
                                                boolean soundEnabled) {
        if (style == null) {
            return;
        }
        ActiveFinaleStage stage = ACTIVE_FINALES.get(player.getUUID());
        if (stage == null || stage.level != target.level() || stage.targetEntityId != target.getId()) {
            return;
        }
        if (stage.flippedCount >= FINALE_MASK_COUNT || nowTick >= stage.endTick - FINALE_RETRACT_WINDOW_TICKS) {
            return;
        }
        if (!canFlipFinaleMask(stage.lastFlippedStyle, style)) {
            return;
        }
        int styleOrd = style.ordinal();

        int slot = FLIP_ORDER[stage.flippedCount++];
        stage.maskStyles[slot] = styleOrd;
        stage.lastFlipTick = nowTick;
        stage.lastFlippedStyle = styleOrd;
        // 成就：同一终幕内翻开全部空白面具
        if (stage.flippedCount >= FINALE_MASK_COUNT) {
            GooseAdvancements.trigger(player, GooseAdvancements.PLAYBOOK_ALL_MASKS);
        }

        if (soundEnabled) {
            float potPitch = 1.18F + 0.045F * stage.flippedCount;
            float chimePitch = 0.95F + 0.075F * stage.flippedCount;
            stage.level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.DECORATED_POT_PLACE, SoundSource.PLAYERS, 0.95F, potPitch);
            stage.level.playSound(null, target.getX(), target.getY(), target.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.72F, chimePitch);
        }
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.FINALE_MASK_FLIP,
                        target.getX(), target.getY(0.5D), target.getZ(),
                        style.colorRgb(), styleOrd, target.getId(), slot, stage.actorEntityId));
    }

    private static void settleFinaleStageRecovery(ActiveFinaleStage stage) {
        ServerPlayer player = stage.level.getServer().getPlayerList().getPlayer(stage.playerUuid);
        if (player == null || !player.isAlive() || player.level() != stage.level) {
            return;
        }
        if (stage.flippedCount <= 0) {
            return;
        }

        int slashBladeCount = 0;
        int ironsCount = 0;
        int goetyCount = 0;
        int healCount = 0;
        for (int ord : stage.maskStyles) {
            CombatStyle st = CombatStyle.byOrdinal(ord);
            if (st == null) {
                continue;
            }
            switch (st) {
                case SLASHBLADE -> slashBladeCount++;
                case IRONS_SPELLS -> ironsCount++;
                case GOETY_FOCUS -> goetyCount++;
                case TACZ, VANILLA_MELEE, VANILLA_ARROW -> healCount++;
            }
        }

        PlaybookState.Params params = stage.params;
        if (slashBladeCount > 0) {
            PlaybookStyleResolver.restoreRoughBladeIntent(player, Math.min(1.0D, slashBladeCount * FINALE_SLASHBLADE_INTENT_PER_MASK));
        }
        if (ironsCount > 0) {
            double manaRatio = Math.min(1.0D, ironsCount * (params.finaleManaRestoreRatio() * 0.5D));
            PlaybookStyleResolver.restoreIronsFinaleMana(player, manaRatio);
        }
        if (goetyCount > 0) {
            int perMaskSouls = Math.max(1, params.finaleSoulRestoreAmount() / 2);
            PlaybookStyleResolver.restoreGoetySouls(player, perMaskSouls * goetyCount);
        }
        if (healCount > 0) {
            float healAmount = (float) (player.getMaxHealth() * FINALE_HEAL_RATIO_PER_MASK * healCount);
            if (healAmount > 0.0F) {
                player.heal(healAmount);
            }
        }

        if (PlaybookSettings.isSoundEffectsEnabled(getEquippedSettingsMask(player))) {
            stage.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.80F, 1.25F);
            stage.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.65F, 1.15F);
        }
    }

    private static void broadcastFinaleRetract(ActiveFinaleStage stage, int remainTicks) {
        if (stage == null || stage.retractBroadcasted || stage.level == null) {
            return;
        }
        stage.retractBroadcasted = true;
        ModNetwork.CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        stage.lastX, stage.lastY, stage.lastZ, 96.0D, stage.level.dimension())),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.FINALE_RETRACT,
                        stage.lastX, stage.lastY, stage.lastZ,
                        0xFFD966, PlaybookState.Tier.SSS.ordinal(),
                        stage.targetEntityId, Math.max(1, remainTicks), stage.actorEntityId));
    }

    private static void executeSpotlightStrike(PendingSpotlightStrike strike) {
        Entity entity = strike.level().getEntity(strike.targetEntityId());
        if (!(entity instanceof LivingEntity target) || !target.isAlive()) {
            return;
        }
        ServerPlayer attacker = strike.level().getServer().getPlayerList().getPlayer(strike.attackerUuid());
        if (attacker == null || !attacker.isAlive() || attacker.level() != strike.level()) {
            return;
        }

        IN_PLAYBOOK_BONUS_DAMAGE.set(Boolean.TRUE);
        try {
            int prevInvul = target.invulnerableTime;
            target.invulnerableTime = 0;
            boolean hit = target.hurt(attacker.damageSources().indirectMagic(attacker, attacker), strike.damage());
            if (!hit) {
                target.invulnerableTime = prevInvul;
            } else if (!strike.isGrandFinale()) {
                strike.level().sendParticles(
                        ParticleTypes.ENCHANTED_HIT,
                        target.getX(), target.getY(0.6D), target.getZ(),
                        10,
                        0.32D, 0.42D, 0.32D, 0.12D
                );
                PlaybookState.PlayerData attackerData = PlaybookState.getIfPresent(strike.attackerUuid());
                int attackerMask = attackerData != null ? attackerData.equippedSettingsMask() : PlaybookSettings.DEFAULT_MASK;
                if (PlaybookSettings.isSoundEffectsEnabled(attackerMask)) {
                    strike.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                            SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.55F, 1.55F);
                }
                ModNetwork.sendToPlayer(attacker,
                        new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO,
                                target.getX(), target.getY(0.55D), target.getZ(),
                                strike.colorRgb(), strike.tierOrdinal(), target.getId(), 0, attacker.getId()));
            }
        } finally {
            IN_PLAYBOOK_BONUS_DAMAGE.set(Boolean.FALSE);
        }
    }

    private static void refreshEquipment(ServerPlayer player, boolean silent) {
        UUID uuid = player.getUUID();
        boolean wasEquipped = PlaybookState.isServerEquipped(uuid);
        PlaybookState.PlayerData prevData = PlaybookState.getIfPresent(uuid);
        int prevWornMask = prevData != null ? prevData.wornMaskStyleOrdinal() : -1;
        int prevSettingsMask = prevData != null ? prevData.equippedSettingsMask() : PlaybookSettings.DEFAULT_MASK;

        boolean equipped = isPlaybookEquipped(player);
        PlaybookState.setServerEquipped(uuid, equipped);
        if (!equipped) {
            ActiveFinaleStage stage = ACTIVE_FINALES.remove(uuid);
            if (stage != null) {
                broadcastFinaleRetract(stage, 6);
            }
            removeVariationSpeedModifier(player);
            PlaybookStyleResolver.clearPlayerModState(uuid);
            sendSyncIfChanged(player, PlaybookSyncPacket.empty(), player.level().getGameTime(), true);
            PlaybookMaskSyncPacket.Action action = (!silent && wasEquipped)
                    ? PlaybookMaskSyncPacket.Action.UNEQUIP
                    : PlaybookMaskSyncPacket.Action.SYNC;
            broadcastMaskState(player, false, -1, prevWornMask, action, prevSettingsMask);
            if (action == PlaybookMaskSyncPacket.Action.UNEQUIP
                    && PlaybookSettings.isSoundEffectsEnabled(prevSettingsMask)) {
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.85F, 0.78F);
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 0.72F);
            }
        } else {
            PlaybookState.Params params = currentParams();
            PlaybookState.PlayerData data = PlaybookState.getOrCreate(uuid);
            int curSettingsMask = getEquippedSettingsMask(player);
            data.setEquippedSettingsMask(curSettingsMask);
            syncToClient(player, data, player.level().getGameTime(), params, true);
            PlaybookMaskSyncPacket.Action action = (!silent && !wasEquipped)
                    ? PlaybookMaskSyncPacket.Action.EQUIP
                    : PlaybookMaskSyncPacket.Action.SYNC;
            int curMask = data.wornMaskStyleOrdinal();
            broadcastMaskState(player, true, curMask, curMask, action, curSettingsMask);
            if (action == PlaybookMaskSyncPacket.Action.EQUIP
                    && PlaybookSettings.isSoundEffectsEnabled(curSettingsMask)) {
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ARMOR_EQUIP_GENERIC, SoundSource.PLAYERS, 0.80F, 1.05F);
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.90F, 0.96F);
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.45F, 1.45F);
            }
        }
    }

    public static void syncEquippedSettings(ServerPlayer player) {
        UUID uuid = player.getUUID();
        if (!PlaybookState.isServerEquipped(uuid)) {
            return;
        }
        PlaybookState.Params params = currentParams();
        PlaybookState.PlayerData data = PlaybookState.getOrCreate(uuid);
        int settingsMask = getEquippedSettingsMask(player);
        data.setEquippedSettingsMask(settingsMask);
        syncToClient(player, data, player.level().getGameTime(), params, true);
        int curMask = data.wornMaskStyleOrdinal();
        broadcastMaskState(player, true, curMask, curMask, PlaybookMaskSyncPacket.Action.SYNC, settingsMask);
    }

    static void forceSyncQuickSwap(ServerPlayer player) {
        if (player == null || !PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(player.getUUID());
        if (data == null) {
            return;
        }
        syncToClient(player, data, player.level().getGameTime(), currentParams(), true);
    }

    private static int getEquippedSettingsMask(ServerPlayer player) {
        if (player == null || !ModItems.THOUSAND_MASKS_PLAYBOOK.isPresent()) {
            return PlaybookSettings.DEFAULT_MASK;
        }
        return CuriosApi.getCuriosInventory(player)
                .resolve()
                .flatMap(inv -> inv.findCurios(ModItems.THOUSAND_MASKS_PLAYBOOK.get()).stream().findFirst())
                .map(res -> PlaybookSettings.maskOf(res.stack()))
                .orElse(PlaybookSettings.DEFAULT_MASK);
    }

    private static void broadcastMaskState(ServerPlayer player,
                                           boolean equipped,
                                           int styleOrdinal,
                                           int previousStyleOrdinal,
                                           PlaybookMaskSyncPacket.Action action,
                                           int settingsMask) {
        ModNetwork.CHANNEL.send(
                PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new PlaybookMaskSyncPacket(player.getUUID(), equipped, styleOrdinal, previousStyleOrdinal, action, settingsMask)
        );
    }

    private static boolean isPlaybookEquipped(LivingEntity entity) {
        if (entity == null || !ModItems.THOUSAND_MASKS_PLAYBOOK.isPresent()) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> !handler.findCurios(ModItems.THOUSAND_MASKS_PLAYBOOK.get()).isEmpty())
                .orElse(false);
    }

    private static void updateVariationSpeedModifier(ServerPlayer player, double bonusRatio) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(VARIATION_SPEED_UUID);
        if (bonusRatio <= 1.0E-4D) {
            if (existing != null) {
                attr.removeModifier(VARIATION_SPEED_UUID);
            }
            return;
        }
        if (existing != null && Math.abs(existing.getAmount() - bonusRatio) < 1.0E-4D) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(VARIATION_SPEED_UUID);
        }
        attr.addTransientModifier(new AttributeModifier(
                VARIATION_SPEED_UUID,
                VARIATION_SPEED_NAME,
                bonusRatio,
                AttributeModifier.Operation.MULTIPLY_TOTAL
        ));
    }

    private static void removeVariationSpeedModifier(ServerPlayer player) {
        AttributeInstance attr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null && attr.getModifier(VARIATION_SPEED_UUID) != null) {
            attr.removeModifier(VARIATION_SPEED_UUID);
        }
    }

    private static PlaybookState.Params currentParams() {
        return PlaybookState.Params.fromConfig(CombatStyleAvailability.activeCount());
    }

    private static void syncToClient(ServerPlayer player,
                                     PlaybookState.PlayerData data,
                                     long nowTick,
                                     PlaybookState.Params params,
                                     boolean forceCheck) {
        boolean encore = data.isEncoreActive(nowTick);
        int maxPatience = Math.max(1, params.graceSameStyleActs() * params.actWindowTicks());
        int patienceTicks = data.remainingPatienceTicks(nowTick, params);
        int maxEncore = Math.max(1, params.encoreDurationTicks());
        int encoreTicks = encore ? data.remainingEncoreTicks(nowTick) : 0;

        CombatStyle curStyle = data.currentStyle();
        int packedMasks = PlaybookSyncPacket.packLitStyles(data.litCount(), data::litStyleOrdinalAt);
        float mult = PlaybookState.currentPassiveMultiplier(data, nowTick, params);
        int settingsMask = data.equippedSettingsMask();

        PlaybookSyncPacket packet = new PlaybookSyncPacket(
                true,
                data.tier().ordinal(),
                curStyle != null ? curStyle.ordinal() : -1,
                data.litCount(),
                packedMasks,
                params.finaleRequiredStyles(),
                data.sameStyleActs(),
                params.graceSameStyleActs(),
                patienceTicks,
                maxPatience,
                encoreTicks,
                maxEncore,
                mult,
                settingsMask,
                data.isQuickSwapReady(nowTick),
                data.remainingQuickSwapTicks(nowTick)
        );
        sendSyncIfChanged(player, packet, nowTick, forceCheck);
    }

    static boolean shouldSendPlaybookSync(@Nullable SentSyncState prev, PlaybookSyncPacket current,
                                          long nowTick, boolean force) {
        if (force || prev == null) {
            return true;
        }
        PlaybookSyncPacket last = prev.packet();
        if (current.equipped() != last.equipped()
                || current.tierOrdinal() != last.tierOrdinal()
                || current.currentStyleOrdinal() != last.currentStyleOrdinal()
                || current.litCount() != last.litCount()
                || current.packedLitStyles() != last.packedLitStyles()
                || current.finaleRequiredStyles() != last.finaleRequiredStyles()
                || current.sameStyleActs() != last.sameStyleActs()
                || current.graceActs() != last.graceActs()
                || current.maxPatienceTicks() != last.maxPatienceTicks()
                || current.maxEncoreTicks() != last.maxEncoreTicks()
                || Float.floatToIntBits(current.currentMultiplier()) != Float.floatToIntBits(last.currentMultiplier())
                || current.settingsMask() != last.settingsMask()
                || current.quickSwapReady() != last.quickSwapReady()) {
            return true;
        }
        long elapsed = Math.max(0L, nowTick - prev.sentTick());
        int predPatience = (int) Math.max(0L, last.patienceTicks() - elapsed);
        int predEncore = (int) Math.max(0L, last.encoreTicks() - elapsed);
        int predQuickSwap = last.quickSwapReady() ? (int) Math.max(0L, last.quickSwapTicks() - elapsed) : 0;
        if ((current.patienceTicks() == 0) != (predPatience == 0)
                || Math.abs(current.patienceTicks() - predPatience) >= 2
                || (current.encoreTicks() == 0) != (predEncore == 0)
                || Math.abs(current.encoreTicks() - predEncore) >= 2
                || (current.quickSwapTicks() == 0) != (predQuickSwap == 0)
                || Math.abs(current.quickSwapTicks() - predQuickSwap) >= 2) {
            return true;
        }
        boolean anyActiveCountdown = current.patienceTicks() > 0
                || current.encoreTicks() > 0
                || current.quickSwapTicks() > 0;
        return anyActiveCountdown && elapsed >= SYNC_DRIFT_RESYNC_TICKS;
    }

    private static void sendSyncIfChanged(ServerPlayer player, PlaybookSyncPacket packet, long nowTick, boolean force) {
        if (!ModNetwork.isRealClientPlayer(player)) {
            return;
        }
        UUID uuid = player.getUUID();
        SentSyncState prev = LAST_SENT_SYNC.get(uuid);
        if (!shouldSendPlaybookSync(prev, packet, nowTick, force)) {
            return;
        }
        LAST_SENT_SYNC.put(uuid, new SentSyncState(packet, nowTick));
        ModNetwork.sendToPlayer(player, packet);
    }
}
