package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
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
    private static final Map<UUID, PlaybookSyncPacket> LAST_SENT_SYNC = new ConcurrentHashMap<>();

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
        final int[] maskStyles = new int[FINALE_MASK_COUNT];
        long endTick;
        int flippedCount;
        long lastFlipTick = -10000L;
        int lastFlippedStyle = -1;
        boolean retractSoundPlayed;
        boolean retractBroadcasted;
        double lastX;
        double lastY;
        double lastZ;

        ActiveFinaleStage(ServerPlayer player, ServerLevel level, LivingEntity target,
                          long endTick, PlaybookState.Params params) {
            this.playerUuid = player.getUUID();
            this.actorEntityId = player.getId();
            this.level = level;
            this.targetEntityId = target.getId();
            this.endTick = endTick;
            this.params = params;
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
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
            CurioConfigSyncPacket.sendTo(player);
            refreshEquipment(player);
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
            refreshEquipment(player);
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
            if (PlaybookState.isServerEquipped(uuid)) {
                PlaybookState.Params params = currentParams();
                PlaybookState.PlayerData data = PlaybookState.getOrCreate(uuid);
                syncToClient(player, data, player.level().getGameTime(), params, true);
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
        LAST_SENT_SYNC.remove(uuid);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        PENDING_STRIKES.clear();
        ACTIVE_FINALES.clear();
        LAST_SENT_SYNC.clear();
        IN_PLAYBOOK_BONUS_DAMAGE.set(Boolean.FALSE);
        PlaybookState.clearAll();
        PlaybookStyleResolver.clearAllModState();
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlaybookState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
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
                } else if (stage.endTick - nowTick > FINALE_RETRACT_WINDOW_TICKS) {
                    stage.endTick = nowTick + FINALE_RETRACT_WINDOW_TICKS;
                    broadcastFinaleRetract(stage, FINALE_RETRACT_WINDOW_TICKS);
                }

                if (!stage.retractSoundPlayed && nowTick >= stage.endTick - FINALE_RETRACT_SOUND_LEAD_TICKS) {
                    stage.retractSoundPlayed = true;
                    if (stage.flippedCount > 0) {
                        stage.level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.55F, 1.45F);
                    } else {
                        stage.level.playSound(null, stage.lastX, stage.lastY, stage.lastZ,
                                SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.55F, 1.20F);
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
        if (PlaybookState.consumeEquipmentRefresh(uuid)) {
            refreshEquipment(player);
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
        float strength = player.getAttackStrengthScale(0.5F);
        if (strength >= (float) params.minMeleeAttackStrength()) {
            PlaybookState.getOrCreate(player.getUUID())
                    .recordValidMeleeSwing(player.level().getGameTime(), event.getTarget().getId());
        }
    }

    /**
     * 跨流派高速切招首段命中时，在无敌帧拦截前破除目标本次受击保护，防止切招被 10 tick 原版无敌帧吞伤。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public void onLivingAttack(LivingAttackEvent event) {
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
        PlaybookStyleResolver.Classification cls = PlaybookStyleResolver.classify(
                player, target, event.getSource(), data, nowTick, params, true);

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

        int prevSameActs = data.sameStyleActs();
        float rawPreDamage = event.getAmount();
        PlaybookState.HitEvaluation eval = PlaybookState.onActiveHit(
                data, cls.style(), rawPreDamage, target.getMaxHealth(), target.getId(), nowTick, params);

        event.setAmount(rawPreDamage * eval.damageMultiplier());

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
            applyGrandFinaleRewards(player, target, eval, nowTick, params);
        } else {
            tryFlipActiveFinaleMask(player, target, cls.style(), nowTick, params);
            if (eval.variationTriggered()) {
                applyVariationRewards(player, target, data, cls.style(), eval, nowTick, params);
            } else if (eval.fatigued() && data.sameStyleActs() > prevSameActs) {
                serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.55F, 0.60F);
            }
        }

        syncToClient(player, data, nowTick, params, true);
    }

    /**
     * 最终受击伤害确定后，检查是否需要降下【追光回响】补足副流派保底差额。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDamage(LivingDamageEvent event) {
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
                                              PlaybookState.Params params) {
        PlaybookState.Tier tier = eval.tierAfterHit();
        if (tier == PlaybookState.Tier.S && params.variationSpeedTicks() > 0) {
            data.armSpeedBoost(nowTick + params.variationSpeedTicks(), params.variationSpeedSBonus());
            updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));
        } else if ((tier == PlaybookState.Tier.SS || tier == PlaybookState.Tier.SSS) && params.variationSpeedTicks() > 0) {
            data.armSpeedBoost(nowTick + params.variationSpeedTicks(), params.variationSpeedSsBonus());
            updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));
        }

        if (tier == PlaybookState.Tier.SS && params.variationSsMissingHealRatio() > 0.0D && player.isAlive()) {
            float missing = Math.max(0.0F, player.getMaxHealth() - player.getHealth());
            if (missing > 0.1F) {
                player.heal((float) (missing * params.variationSsMissingHealRatio()));
            }
        }

        float pitch = 0.90F + 0.14F * tier.ordinal();
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, pitch);
    }

    private static void applyGrandFinaleRewards(ServerPlayer player,
                                                LivingEntity target,
                                                PlaybookState.HitEvaluation eval,
                                                long nowTick,
                                                PlaybookState.Params params) {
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
                params
        ));

        targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.90F, 0.60F);
        targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.90F, 0.92F);
        targetLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.75F, 0.82F);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.GRAND_FINALE,
                        target.getX(), target.getY(0.5D), target.getZ(),
                        0xFFD966, PlaybookState.Tier.SSS.ordinal(), target.getId(), durationTicks, player.getId()));
    }

    private static void tryFlipActiveFinaleMask(ServerPlayer player,
                                                LivingEntity target,
                                                CombatStyle style,
                                                long nowTick,
                                                PlaybookState.Params params) {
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
        int styleOrd = style.ordinal();
        boolean differentStyle = styleOrd != stage.lastFlippedStyle;
        if (!differentStyle && (nowTick - stage.lastFlipTick) < params.minSwitchTicks()) {
            return;
        }

        int slot = FLIP_ORDER[stage.flippedCount++];
        stage.maskStyles[slot] = styleOrd;
        stage.lastFlipTick = nowTick;
        stage.lastFlippedStyle = styleOrd;
        // 成就：同一终幕内翻开全部空白面具
        if (stage.flippedCount >= FINALE_MASK_COUNT) {
            GooseAdvancements.trigger(player, GooseAdvancements.PLAYBOOK_ALL_MASKS);
        }

        float potPitch = 1.18F + 0.045F * stage.flippedCount;
        float chimePitch = 0.95F + 0.075F * stage.flippedCount;
        stage.level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.DECORATED_POT_PLACE, SoundSource.PLAYERS, 0.95F, potPitch);
        stage.level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.72F, chimePitch);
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

        stage.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.80F, 1.25F);
        stage.level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.65F, 1.15F);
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
                strike.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.55F, 1.55F);
                ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> attacker),
                        new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO,
                                target.getX(), target.getY(0.55D), target.getZ(),
                                strike.colorRgb(), strike.tierOrdinal(), target.getId(), 0, attacker.getId()));
            }
        } finally {
            IN_PLAYBOOK_BONUS_DAMAGE.set(Boolean.FALSE);
        }
    }

    private static void refreshEquipment(ServerPlayer player) {
        UUID uuid = player.getUUID();
        boolean equipped = isPlaybookEquipped(player);
        PlaybookState.setServerEquipped(uuid, equipped);
        if (!equipped) {
            ActiveFinaleStage stage = ACTIVE_FINALES.remove(uuid);
            if (stage != null) {
                broadcastFinaleRetract(stage, 6);
            }
            removeVariationSpeedModifier(player);
            PlaybookStyleResolver.clearPlayerModState(uuid);
            sendSyncIfChanged(player, PlaybookSyncPacket.empty(), true);
        } else {
            PlaybookState.Params params = currentParams();
            PlaybookState.PlayerData data = PlaybookState.getOrCreate(uuid);
            syncToClient(player, data, player.level().getGameTime(), params, true);
        }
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
                mult
        );
        sendSyncIfChanged(player, packet, forceCheck);
    }

    private static void sendSyncIfChanged(ServerPlayer player, PlaybookSyncPacket packet, boolean force) {
        UUID uuid = player.getUUID();
        PlaybookSyncPacket prev = LAST_SENT_SYNC.get(uuid);
        if (!force && packet.equals(prev)) {
            return;
        }
        LAST_SENT_SYNC.put(uuid, packet);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
