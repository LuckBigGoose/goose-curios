package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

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

    private static final ThreadLocal<Boolean> IN_PLAYBOOK_BONUS_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Queue<PendingSpotlightStrike> PENDING_STRIKES = new ConcurrentLinkedQueue<>();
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
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST_SENT_SYNC.remove(player.getUUID());
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        if (event.getEntity() instanceof ServerPlayer player) {
            removeVariationSpeedModifier(player);
        }
        PlaybookState.clearPlayer(uuid);
        PlaybookStyleResolver.clearPlayerModState(uuid);
        LAST_SENT_SYNC.remove(uuid);
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PlaybookState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING_STRIKES.isEmpty()) {
            return;
        }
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
     * 处于或踏入【审美疲劳】时，压制近战暴击加成。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onCriticalHit(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (!PlaybookState.isServerEquipped(player.getUUID())) {
            return;
        }
        PlaybookState.PlayerData data = PlaybookState.getIfPresent(player.getUUID());
        if (data == null) {
            return;
        }
        CombatStyle style = PlaybookStyleResolver.resolveMainHandMeleeStyle(player);
        PlaybookState.Params params = currentParams();
        if (PlaybookState.wouldHitBeFatigued(data, style, player.level().getGameTime(), params)) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * 跨流派高速切招首段命中时，在无敌帧拦截前破除目标本次受击保护，防止切招被 10 tick 原版无敌帧吞伤。
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide() || isInPlaybookBonusDamage() || event.getAmount() <= 0.0F) {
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
                player, event.getEntity(), event.getSource(), data, nowTick, params, false);
        if (cls.kind() == PlaybookStyleResolver.Kind.ACTIVE_STYLE
                && PlaybookState.willTriggerVariation(data, cls.style(), nowTick, params)) {
            event.getEntity().invulnerableTime = 0;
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

        if (eval.echoFloorTargetDamage() > 0.0F) {
            data.armPendingEcho(nowTick, target.getId(), eval.echoFloorTargetDamage());
        } else {
            data.clearPendingEcho();
        }

        ServerLevel serverLevel = player.serverLevel();
        if (eval.finaleTriggered()) {
            applyGrandFinaleRewards(player, target, eval, nowTick, params);
        } else if (eval.variationTriggered()) {
            applyVariationRewards(player, target, data, cls.style(), eval, nowTick, params);
        } else if (eval.fatigued() && data.sameStyleActs() > prevSameActs) {
            serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.NOTE_BLOCK_BASS.get(), SoundSource.PLAYERS, 0.55F, 0.60F);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new PlaybookFxPacket(PlaybookFxPacket.Kind.FATIGUE_BUZZ,
                            target.getX(), target.getY(0.5D), target.getZ(),
                            0x8C2A2A, eval.tierAfterHit().ordinal()));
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
        if (echoDamage > 0.0F) {
            CombatStyle style = data.currentStyle();
            int rgb = style != null ? style.colorRgb() : 0xFFE680;
            PENDING_STRIKES.add(new PendingSpotlightStrike(
                    player.getUUID(),
                    player.serverLevel(),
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
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.VARIATION_SPARK,
                        target.getX(), target.getY(0.55D), target.getZ(),
                        style.colorRgb(), tier.ordinal()));
    }

    private static void applyGrandFinaleRewards(ServerPlayer player,
                                                LivingEntity target,
                                                PlaybookState.HitEvaluation eval,
                                                long nowTick,
                                                PlaybookState.Params params) {
        PlaybookState.PlayerData data = PlaybookState.getOrCreate(player.getUUID());
        if (params.variationSpeedTicks() > 0) {
            data.armSpeedBoost(nowTick + params.encoreDurationTicks(), params.variationSpeedSsBonus());
            updateVariationSpeedModifier(player, data.activeSpeedBoost(nowTick));
        }

        // 驱散 1 个负面状态效果
        MobEffect toRemove = null;
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (inst.getEffect().getCategory() == MobEffectCategory.HARMFUL && !inst.isInfiniteDuration()) {
                toRemove = inst.getEffect();
                break;
            }
        }
        if (toRemove != null) {
            player.removeEffect(toRemove);
        }

        // 回复铁魔法法力与法术冷却、诡厄巫法灵魂能量
        PlaybookStyleResolver.applyFinaleModRewards(player, params);

        // 推进原版物品冷却
        if (params.finaleCooldownReductionRatio() > 0.0D) {
            int bonusTicks = Math.max(1, (int) Math.round(60.0D * params.finaleCooldownReductionRatio()));
            for (int i = 0; i < bonusTicks; i++) {
                player.getCooldowns().tick();
            }
        }

        // 排入终幕聚光星芒轰击
        if (eval.finaleBurstDamage() > 0.0F) {
            PENDING_STRIKES.add(new PendingSpotlightStrike(
                    player.getUUID(),
                    player.serverLevel(),
                    target.getId(),
                    eval.finaleBurstDamage(),
                    nowTick + 2L,
                    true,
                    0xFFD966,
                    PlaybookState.Tier.SSS.ordinal()
            ));
        }

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.85F, 1.35F);
        level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 0.80F, 1.20F);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                new PlaybookFxPacket(PlaybookFxPacket.Kind.GRAND_FINALE,
                        target.getX(), target.getY(0.5D), target.getZ(),
                        0xFFD966, PlaybookState.Tier.SSS.ordinal()));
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
            target.invulnerableTime = 0;
            boolean hit = target.hurt(attacker.damageSources().indirectMagic(attacker, attacker), strike.damage());
            if (hit) {
                strike.level().sendParticles(
                        strike.isGrandFinale() ? ParticleTypes.END_ROD : ParticleTypes.ENCHANTED_HIT,
                        target.getX(), target.getY(0.6D), target.getZ(),
                        strike.isGrandFinale() ? 22 : 10,
                        0.32D, 0.42D, 0.32D, 0.12D
                );
                if (!strike.isGrandFinale()) {
                    strike.level().playSound(null, target.getX(), target.getY(), target.getZ(),
                            SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.55F, 1.55F);
                    ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                            new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO,
                                    target.getX(), target.getY(0.55D), target.getZ(),
                                    strike.colorRgb(), strike.tierOrdinal()));
                }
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
        if (packet.equals(prev)) {
            return;
        }
        LAST_SENT_SYNC.put(uuid, packet);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
