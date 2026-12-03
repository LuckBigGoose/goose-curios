package com.luckgoose.goosecurios.compat.malum;

import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.UndertakerFxPacket;
import com.luckgoose.goosecurios.network.UndertakerSweepPacket;
import com.luckgoose.goosecurios.network.UndertakerSyncPacket;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 葬仪师的提灯 Forge 事件处理器：
 * <ul>
 *   <li>【活体剥魂】对任意存活生物每造成一定比例最大生命伤害，剥出该生物对应的悬浮精魂</li>
 *   <li>【群魂送葬】拾取精魂叠加攻速与护甲穿透；镰刀蓄力横扫引爆周围精魂触发九系专属连锁</li>
 *   <li>【饥渴灵枢】维护目标破甲/凝滞、玩家疾风/岩甲护盾及宿主超时吞回后的狂暴属性修正</li>
 * </ul>
 */
public class UndertakerEventHandler {

    private static final UUID CADENCE_ATTACK_SPEED_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e301");
    private static final UUID WICKED_SUNDER_ARMOR_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e302");
    private static final UUID HOST_FRENZY_ATTACK_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e303");
    private static final UUID HOST_FRENZY_SPEED_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e304");
    private static final UUID AERIAL_ZEPHYR_SPEED_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e305");
    private static final UUID AQUEOUS_STASIS_ATTACK_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e306");
    private static final UUID AQUEOUS_STASIS_SPEED_UUID = UUID.fromString("d84c71a2-5b19-4e63-9c14-72a9b105e307");

    private record PreAttackSnapshot(float chargeScale, long gameTime) {
    }

    private static final class TimedDebuffState {
        int stacks;
        int remainingTicks;
    }

    private static final class EarthenShieldState {
        float trackedShield;
        int remainingTicks;
    }

    private static final Map<UUID, PreAttackSnapshot> PRE_ATTACK_CHARGE = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_AIR_SWEEP_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> EQUIPPED_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, TimedDebuffState> WICKED_SUNDER_MAP = new ConcurrentHashMap<>();
    private static final Map<UUID, TimedDebuffState> AQUEOUS_STASIS_MAP = new ConcurrentHashMap<>();
    private static final Map<UUID, TimedDebuffState> HOST_FRENZY_MAP = new ConcurrentHashMap<>();
    private static final Map<UUID, TimedDebuffState> AERIAL_ZEPHYR_MAP = new ConcurrentHashMap<>();
    private static final Map<UUID, EarthenShieldState> EARTHEN_SHIELD_MAP = new ConcurrentHashMap<>();

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onAttackEntity(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (player == null || player.level().isClientSide()) {
            return;
        }
        if (UndertakerHooks.isLanternEquipped(player) && MalumCompat.isHoldingScythe(player)) {
            float charge = player.getAttackStrengthScale(0.5F);
            PRE_ATTACK_CHARGE.put(player.getUUID(), new PreAttackSnapshot(charge, player.level().getGameTime()));
        }
    }

    @SubscribeEvent
    public void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        Player player = event.getEntity();
        if (player == null || !player.level().isClientSide()) {
            return;
        }
        if (!UndertakerHooks.isLanternEquipped(player) || !MalumCompat.isHoldingScythe(player)) {
            return;
        }
        float charge = player.getAttackStrengthScale(0.5F);
        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        if (charge >= (float) params.minChargeForSweep() && MalumCompat.canScytheSweep(player)) {
            ModNetwork.CHANNEL.sendToServer(new UndertakerSweepPacket(charge));
        }
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (!(player instanceof ServerPlayer serverPlayer)
                || !(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!UndertakerHooks.isLanternEquipped(serverPlayer) || !MalumCompat.isHoldingScythe(serverPlayer)) {
            return;
        }
        if (MalumCompat.canScytheSweep(serverPlayer)) {
            UndertakerState.Params params = UndertakerState.Params.fromConfig();
            MalumCompat.detonateNearbySpirits(serverLevel, serverPlayer, serverPlayer.position(), null, params);
        }
    }

    public static void handleAirSweepRequest(ServerPlayer player, float clientChargeScale) {
        if (player == null || !(player.level() instanceof ServerLevel serverLevel) || !player.isAlive()) {
            return;
        }
        if (!UndertakerHooks.isLanternEquipped(player) || !MalumCompat.isHoldingScythe(player)) {
            return;
        }
        if (!MalumCompat.canScytheSweep(player)) {
            return;
        }
        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        if (clientChargeScale < (float) params.minChargeForSweep()) {
            return;
        }
        long now = serverLevel.getGameTime();
        int minInterval = Math.max(8, Math.round(player.getCurrentItemAttackStrengthDelay() * 0.70F));
        Long prev = LAST_AIR_SWEEP_TICK.get(player.getUUID());
        if (prev != null && (now - prev) < minInterval) {
            return;
        }
        LAST_AIR_SWEEP_TICK.put(player.getUUID(), now);
        MalumCompat.detonateNearbySpirits(serverLevel, player, player.position(), null, params);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onLivingHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target == null || !(target.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        UndertakerState.Params params = UndertakerState.Params.fromConfig();

        // 1. 邪恶破甲易伤结算
        TimedDebuffState sunder = WICKED_SUNDER_MAP.get(target.getUUID());
        if (sunder != null && sunder.stacks > 0 && sunder.remainingTicks > 0) {
            double vuln = sunder.stacks * Math.max(0.0D, params.wickedVulnerabilityPerStack());
            if (vuln > 0.0D) {
                event.setAmount((float) (event.getAmount() * (1.0D + vuln)));
            }
        }

        // 攻击者若被碧水凝滞命中但通过非属性途径造成伤害（如投射物/法术），同步削减其伤害
        Entity attackerEntity = event.getSource().getEntity();
        if (attackerEntity instanceof LivingEntity livingAttacker) {
            TimedDebuffState chill = AQUEOUS_STASIS_MAP.get(livingAttacker.getUUID());
            if (chill != null && chill.stacks > 0 && chill.remainingTicks > 0 && !(livingAttacker instanceof Player)) {
                // 近战已受 ATTACK_DAMAGE 削减，法术/远程投射物额外受减伤约束
                if (event.getSource().getDirectEntity() != livingAttacker) {
                    double ratio = Mth.clamp(chill.stacks * Math.max(0.0D, params.aqueousWeakenSlowPerStack()), 0.0D, 0.85D);
                    event.setAmount((float) (event.getAmount() * (1.0D - ratio)));
                }
            }
        }

        if (!(attackerEntity instanceof ServerPlayer attacker) || !UndertakerHooks.isLanternEquipped(attacker)) {
            return;
        }

        UndertakerState.Instance state = UndertakerState.getOrCreate(attacker.getUUID());

        // 2. 送葬奏鸣护甲穿透补偿
        double armorPen = state.currentArmorPenetration(params);
        if (armorPen > 1.0E-4D && !event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR)) {
            float armor = target.getArmorValue();
            float toughness = (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            if (armor > 0.0F) {
                event.setAmount(UndertakerState.applyArmorPenetrationToPreArmorDamage(
                        event.getAmount(), armor, toughness, armorPen));
            }
        }

        // 3. 灵灾镰刀命中处理
        if (!MalumCompat.isScytheDamage(event.getSource(), attacker)) {
            return;
        }

        long now = serverLevel.getGameTime();
        PreAttackSnapshot snap = PRE_ATTACK_CHARGE.get(attacker.getUUID());
        boolean isChargedMelee = snap != null && (now - snap.gameTime) <= 1L
                && snap.chargeScale >= (float) params.minChargeForSweep();

        if (isChargedMelee && MalumCompat.canScytheSweep(attacker)) {
            LAST_AIR_SWEEP_TICK.put(attacker.getUUID(), now);
            MalumCompat.detonateNearbySpirits(serverLevel, attacker, attacker.position(), target, params);
        }

        if (target.isAlive() && target != attacker) {
            UndertakerState.ExtractionResult extraction = state.onScytheHitTarget(
                    target.getUUID(),
                    event.getAmount(),
                    target.getMaxHealth(),
                    now,
                    params
            );
            if (extraction.triggered() && extraction.spiritsToSpawn() > 0) {
                MalumCompat.spawnExtractedSpirits(
                        serverLevel, attacker, target, extraction.spiritsToSpawn(), state, params);
            }
        }
    }

    @SubscribeEvent
    public void onServerLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel serverLevel)) {
            return;
        }
        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        MalumCompat.tickServerLevel(serverLevel, params);
        tickTimedEntityModifiers(serverLevel);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean equipped = UndertakerHooks.isLanternEquipped(player);
        Boolean prevEquipped = EQUIPPED_CACHE.put(uuid, equipped);
        boolean refreshRequested = UndertakerState.consumeEquipmentRefresh(uuid);

        tickPlayerElementalBuffs(player, equipped);

        if (!equipped) {
            if (Boolean.TRUE.equals(prevEquipped) || refreshRequested) {
                UndertakerState.Instance state = UndertakerState.getIfPresent(uuid);
                if (state != null) {
                    state.reset();
                }
                removeAttackSpeedModifier(player);
                MalumCompat.clearPlayerSpirits(player);
                sendSync(player, false, null, UndertakerState.Params.fromConfig());
            }
            return;
        }

        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        UndertakerState.Instance state = UndertakerState.getOrCreate(uuid);
        boolean expired = state.tick(player.level().getGameTime());

        if (Boolean.FALSE.equals(prevEquipped) || prevEquipped == null || refreshRequested || expired) {
            applyAttackSpeedModifier(player, state, params);
            sendSync(player, true, state, params);
        }
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity != null && !entity.level().isClientSide()) {
            UUID id = entity.getUUID();
            WICKED_SUNDER_MAP.remove(id);
            AQUEOUS_STASIS_MAP.remove(id);
            HOST_FRENZY_MAP.remove(id);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Player player = event.getEntity();
        if (player != null) {
            UUID id = player.getUUID();
            PRE_ATTACK_CHARGE.remove(id);
            LAST_AIR_SWEEP_TICK.remove(id);
            EQUIPPED_CACHE.remove(id);
            AERIAL_ZEPHYR_MAP.remove(id);
            EARTHEN_SHIELD_MAP.remove(id);
            MalumCompat.clearPlayerSpirits(player);
            UndertakerState.remove(id);
        }
    }

    public static void grantCadenceFromSpiritPickup(ServerPlayer player, UndertakerState.Params params) {
        UndertakerState.Instance state = UndertakerState.getOrCreate(player.getUUID());
        state.onCollectSpirit(params);
        applyAttackSpeedModifier(player, state, params);
        sendSync(player, true, state, params);
    }

    public static int getWickedSunderStacks(UUID entityId) {
        TimedDebuffState st = WICKED_SUNDER_MAP.get(entityId);
        return (st != null && st.remainingTicks > 0) ? st.stacks : 0;
    }

    public static void applyWickedSunder(LivingEntity enemy, int newStacks, UndertakerState.Params params) {
        TimedDebuffState st = WICKED_SUNDER_MAP.computeIfAbsent(enemy.getUUID(), k -> new TimedDebuffState());
        st.stacks = Math.max(1, Math.min(Math.max(1, params.wickedMaxStacks()), newStacks));
        st.remainingTicks = Math.max(20, params.wickedDurationTicks());

        double reduction = Mth.clamp(st.stacks * Math.max(0.0D, params.wickedArmorReductionPerStack()), 0.0D, 0.95D);
        AttributeInstance armorAttr = enemy.getAttribute(Attributes.ARMOR);
        if (armorAttr != null) {
            armorAttr.removeModifier(WICKED_SUNDER_ARMOR_UUID);
            if (reduction > 0.0D) {
                armorAttr.addTransientModifier(new AttributeModifier(
                        WICKED_SUNDER_ARMOR_UUID,
                        "goose_curios_wicked_sunder",
                        -reduction,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }
    }

    public static int getAqueousStasisStacks(UUID entityId) {
        TimedDebuffState st = AQUEOUS_STASIS_MAP.get(entityId);
        return (st != null && st.remainingTicks > 0) ? st.stacks : 0;
    }

    public static void applyAqueousStasis(LivingEntity enemy, int newStacks, UndertakerState.Params params) {
        TimedDebuffState st = AQUEOUS_STASIS_MAP.computeIfAbsent(enemy.getUUID(), k -> new TimedDebuffState());
        st.stacks = Math.max(1, Math.min(Math.max(1, params.aqueousMaxStacks()), newStacks));
        st.remainingTicks = Math.max(20, params.aqueousDurationTicks());

        double reduction = Mth.clamp(st.stacks * Math.max(0.0D, params.aqueousWeakenSlowPerStack()), 0.0D, 0.85D);
        AttributeInstance atkAttr = enemy.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atkAttr != null) {
            atkAttr.removeModifier(AQUEOUS_STASIS_ATTACK_UUID);
            if (reduction > 0.0D) {
                atkAttr.addTransientModifier(new AttributeModifier(
                        AQUEOUS_STASIS_ATTACK_UUID,
                        "goose_curios_aqueous_weaken",
                        -reduction,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }
        AttributeInstance spdAttr = enemy.getAttribute(Attributes.MOVEMENT_SPEED);
        if (spdAttr != null) {
            spdAttr.removeModifier(AQUEOUS_STASIS_SPEED_UUID);
            if (reduction > 0.0D) {
                spdAttr.addTransientModifier(new AttributeModifier(
                        AQUEOUS_STASIS_SPEED_UUID,
                        "goose_curios_aqueous_slow",
                        -reduction,
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }
    }

    public static void grantAerialZephyrSpeed(ServerPlayer player, int aerialCount, UndertakerState.Params params) {
        TimedDebuffState st = AERIAL_ZEPHYR_MAP.computeIfAbsent(player.getUUID(), k -> new TimedDebuffState());
        int cur = st.remainingTicks > 0 ? st.stacks : 0;
        UndertakerState.AerialChainEval eval = UndertakerState.evaluateAerialChain(aerialCount, cur, 1.0D, params);
        st.stacks = eval.newSpeedStacks();
        st.remainingTicks = Math.max(20, params.aerialDurationTicks());

        AttributeInstance spdAttr = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (spdAttr != null) {
            spdAttr.removeModifier(AERIAL_ZEPHYR_SPEED_UUID);
            if (eval.totalSpeedBonus() > 0.0D) {
                spdAttr.addTransientModifier(new AttributeModifier(
                        AERIAL_ZEPHYR_SPEED_UUID,
                        "goose_curios_aerial_zephyr",
                        eval.totalSpeedBonus(),
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }
    }

    public static void grantEarthenBulwarkShield(ServerPlayer player,
                                                 float shieldGrant,
                                                 float maxShieldCap,
                                                 int durationTicks) {
        if (shieldGrant <= 0.0F) {
            return;
        }
        EarthenShieldState st = EARTHEN_SHIELD_MAP.computeIfAbsent(player.getUUID(), k -> new EarthenShieldState());
        float curAbs = Math.max(0.0F, player.getAbsorptionAmount());
        float activeTracked = st.remainingTicks > 0 ? Math.min(st.trackedShield, curAbs) : 0.0F;
        float externalAbs = Math.max(0.0F, curAbs - activeTracked);
        float newTracked = Math.min(maxShieldCap, activeTracked + shieldGrant);
        st.trackedShield = newTracked;
        st.remainingTicks = Math.max(20, durationTicks);
        player.setAbsorptionAmount(externalAbs + newTracked);
    }

    private static void tickPlayerElementalBuffs(ServerPlayer player, boolean equipped) {
        UUID id = player.getUUID();
        TimedDebuffState zephyr = AERIAL_ZEPHYR_MAP.get(id);
        if (zephyr != null) {
            if (!equipped || --zephyr.remainingTicks <= 0) {
                AttributeInstance spd = player.getAttribute(Attributes.MOVEMENT_SPEED);
                if (spd != null) {
                    spd.removeModifier(AERIAL_ZEPHYR_SPEED_UUID);
                }
                AERIAL_ZEPHYR_MAP.remove(id);
            }
        }

        EarthenShieldState shield = EARTHEN_SHIELD_MAP.get(id);
        if (shield != null) {
            float curAbs = Math.max(0.0F, player.getAbsorptionAmount());
            shield.trackedShield = Math.min(shield.trackedShield, curAbs);
            if (!equipped || shield.trackedShield <= 0.01F || --shield.remainingTicks <= 0) {
                if (shield.trackedShield > 0.0F && curAbs > 0.0F) {
                    player.setAbsorptionAmount(Math.max(0.0F, curAbs - shield.trackedShield));
                }
                EARTHEN_SHIELD_MAP.remove(id);
            }
        }
    }

    public static void applyHostDevour(ServerLevel level,
                                       LivingEntity host,
                                       Vec3 hostChestPos,
                                       UndertakerState.Params params) {
        TimedDebuffState frenzy = HOST_FRENZY_MAP.computeIfAbsent(host.getUUID(), k -> new TimedDebuffState());
        int currentStacks = frenzy.remainingTicks > 0 ? frenzy.stacks : 0;
        UndertakerState.HostDevourEval eval = UndertakerState.evaluateHostDevour(
                host.getMaxHealth(), currentStacks, params);

        if (eval.healAmount() > 0.0F) {
            host.heal(eval.healAmount());
        }

        frenzy.stacks = eval.newFrenzyStacks();
        frenzy.remainingTicks = Math.max(20, params.hostFrenzyDurationTicks());

        AttributeInstance atkAttr = host.getAttribute(Attributes.ATTACK_DAMAGE);
        if (atkAttr != null) {
            atkAttr.removeModifier(HOST_FRENZY_ATTACK_UUID);
            if (eval.attackBonusRatio() > 0.0D) {
                atkAttr.addTransientModifier(new AttributeModifier(
                        HOST_FRENZY_ATTACK_UUID,
                        "goose_curios_soul_gorged_attack",
                        eval.attackBonusRatio(),
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }

        AttributeInstance spdAttr = host.getAttribute(Attributes.MOVEMENT_SPEED);
        if (spdAttr != null) {
            spdAttr.removeModifier(HOST_FRENZY_SPEED_UUID);
            if (eval.speedBonusRatio() > 0.0D) {
                spdAttr.addTransientModifier(new AttributeModifier(
                        HOST_FRENZY_SPEED_UUID,
                        "goose_curios_soul_gorged_speed",
                        eval.speedBonusRatio(),
                        AttributeModifier.Operation.MULTIPLY_TOTAL
                ));
            }
        }

        level.playSound(null, hostChestPos.x, hostChestPos.y, hostChestPos.z,
                SoundEvents.WITHER_HURT, SoundSource.HOSTILE, 0.48F, 0.62F);
        level.playSound(null, hostChestPos.x, hostChestPos.y, hostChestPos.z,
                SoundEvents.GENERIC_EAT, SoundSource.HOSTILE, 0.68F, 0.65F);

        if (MalumCompat.isLoaded()) {
            MalumUndertakerBridge.sendFxAround(level, hostChestPos, new UndertakerFxPacket(
                    UndertakerFxPacket.Kind.HOST_DEVOUR,
                    hostChestPos.x, hostChestPos.y, hostChestPos.z,
                    (float) frenzy.stacks / Math.max(1, params.hostFrenzyMaxStacks()),
                    0xF52638, 0, 0
            ));
        }
    }

    private static void tickTimedEntityModifiers(ServerLevel level) {
        if (!WICKED_SUNDER_MAP.isEmpty()) {
            Iterator<Map.Entry<UUID, TimedDebuffState>> it = WICKED_SUNDER_MAP.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, TimedDebuffState> entry = it.next();
                Entity ent = level.getEntity(entry.getKey());
                if (!(ent instanceof LivingEntity living)) {
                    continue;
                }
                TimedDebuffState st = entry.getValue();
                st.remainingTicks--;
                if (st.remainingTicks <= 0 || !living.isAlive()) {
                    AttributeInstance armorAttr = living.getAttribute(Attributes.ARMOR);
                    if (armorAttr != null) {
                        armorAttr.removeModifier(WICKED_SUNDER_ARMOR_UUID);
                    }
                    it.remove();
                }
            }
        }

        if (!AQUEOUS_STASIS_MAP.isEmpty()) {
            Iterator<Map.Entry<UUID, TimedDebuffState>> it = AQUEOUS_STASIS_MAP.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, TimedDebuffState> entry = it.next();
                Entity ent = level.getEntity(entry.getKey());
                if (!(ent instanceof LivingEntity living)) {
                    continue;
                }
                TimedDebuffState st = entry.getValue();
                st.remainingTicks--;
                if (st.remainingTicks <= 0 || !living.isAlive()) {
                    AttributeInstance atkAttr = living.getAttribute(Attributes.ATTACK_DAMAGE);
                    if (atkAttr != null) {
                        atkAttr.removeModifier(AQUEOUS_STASIS_ATTACK_UUID);
                    }
                    AttributeInstance spdAttr = living.getAttribute(Attributes.MOVEMENT_SPEED);
                    if (spdAttr != null) {
                        spdAttr.removeModifier(AQUEOUS_STASIS_SPEED_UUID);
                    }
                    it.remove();
                }
            }
        }

        if (!HOST_FRENZY_MAP.isEmpty()) {
            Iterator<Map.Entry<UUID, TimedDebuffState>> it = HOST_FRENZY_MAP.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, TimedDebuffState> entry = it.next();
                Entity ent = level.getEntity(entry.getKey());
                if (!(ent instanceof LivingEntity living)) {
                    continue;
                }
                TimedDebuffState st = entry.getValue();
                st.remainingTicks--;
                if (st.remainingTicks <= 0 || !living.isAlive()) {
                    AttributeInstance atkAttr = living.getAttribute(Attributes.ATTACK_DAMAGE);
                    if (atkAttr != null) {
                        atkAttr.removeModifier(HOST_FRENZY_ATTACK_UUID);
                    }
                    AttributeInstance spdAttr = living.getAttribute(Attributes.MOVEMENT_SPEED);
                    if (spdAttr != null) {
                        spdAttr.removeModifier(HOST_FRENZY_SPEED_UUID);
                    }
                    it.remove();
                }
            }
        }
    }

    private static void applyAttackSpeedModifier(ServerPlayer player,
                                                 UndertakerState.Instance state,
                                                 UndertakerState.Params params) {
        AttributeInstance spd = player.getAttribute(Attributes.ATTACK_SPEED);
        if (spd == null) {
            return;
        }
        spd.removeModifier(CADENCE_ATTACK_SPEED_UUID);
        double bonus = state.currentAttackSpeedBonus(params);
        if (bonus > 1.0E-4D) {
            spd.addTransientModifier(new AttributeModifier(
                    CADENCE_ATTACK_SPEED_UUID,
                    "goose_curios_funeral_cadence_speed",
                    bonus,
                    AttributeModifier.Operation.MULTIPLY_TOTAL
            ));
        }
    }

    private static void removeAttackSpeedModifier(ServerPlayer player) {
        AttributeInstance spd = player.getAttribute(Attributes.ATTACK_SPEED);
        if (spd != null) {
            spd.removeModifier(CADENCE_ATTACK_SPEED_UUID);
        }
    }

    private static void sendSync(ServerPlayer player,
                                 boolean equipped,
                                 UndertakerState.Instance state,
                                 UndertakerState.Params params) {
        int stacks = (equipped && state != null) ? state.cadenceStacks() : 0;
        int ticks = (equipped && state != null) ? state.cadenceTicks() : 0;
        int maxTicks = (equipped && state != null) ? Math.max(1, state.maxCadenceTicks()) : Math.max(1, params.cadenceDurationTicks());
        float atkSpd = (equipped && state != null) ? (float) state.currentAttackSpeedBonus(params) : 0.0F;
        float armorPen = (equipped && state != null) ? (float) state.currentArmorPenetration(params) : 0.0F;

        ModNetwork.CHANNEL.send(
                net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                new UndertakerSyncPacket(
                        equipped,
                        stacks,
                        Math.max(1, params.maxCadenceStacks()),
                        ticks,
                        maxTicks,
                        atkSpd,
                        armorPen
                )
        );
    }
}
