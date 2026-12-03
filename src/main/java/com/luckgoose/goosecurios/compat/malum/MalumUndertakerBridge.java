package com.luckgoose.goosecurios.compat.malum;

import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.UndertakerFxPacket;
import com.sammy.malum.common.capability.MalumPlayerDataCapability;
import com.sammy.malum.common.entity.FloatingEntity;
import com.sammy.malum.common.entity.scythe.AbstractScytheProjectileEntity;
import com.sammy.malum.common.entity.spirit.SpiritItemEntity;
import com.sammy.malum.common.item.IMalumEventResponderItem;
import com.sammy.malum.common.item.curiosities.weapons.scythe.MalumScytheItem;
import com.sammy.malum.common.item.spirit.SpiritShardItem;
import com.sammy.malum.core.handlers.SoulDataHandler;
import com.sammy.malum.core.handlers.SpiritHarvestHandler;
import com.sammy.malum.registry.common.AttributeRegistry;
import com.sammy.malum.registry.common.DamageTypeRegistry;
import com.sammy.malum.registry.common.DamageTypeTagRegistry;
import com.sammy.malum.registry.common.MobEffectRegistry;
import com.sammy.malum.registry.common.SoundRegistry;
import com.sammy.malum.registry.common.item.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import team.lodestar.lodestone.helpers.DamageTypeHelper;
import team.lodestar.lodestone.helpers.ItemHelper;

import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 灵灾（Malum）专有桥接层：仅在确认已加载 Malum 后由 {@link MalumCompat} 调用。
 */
public final class MalumUndertakerBridge {

    private static final ThreadLocal<Boolean> IN_CHAIN_DAMAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final float INITIAL_ATTRACT_WINDUP = 0.28F;

    private enum Phase {
        HOVERING,
        ATTRACTING_TO_PLAYER,
        DEVOURING_BY_HOST
    }

    private static final class BattlefieldSpirit {
        final UUID spiritEntityUuid;
        final ResourceKey<Level> dimension;
        final UUID ownerPlayerUuid;
        @Nullable
        final UUID hostEntityUuid;
        final UndertakerState.SpiritChainKind chainKind;
        final int primaryRgb;
        final Vec3 anchorPos;
        Phase phase = Phase.HOVERING;
        int age;
        int subTicks;

        BattlefieldSpirit(UUID spiritEntityUuid,
                          ResourceKey<Level> dimension,
                          UUID ownerPlayerUuid,
                          @Nullable UUID hostEntityUuid,
                          UndertakerState.SpiritChainKind chainKind,
                          int primaryRgb,
                          Vec3 anchorPos) {
            this.spiritEntityUuid = spiritEntityUuid;
            this.dimension = dimension;
            this.ownerPlayerUuid = ownerPlayerUuid;
            this.hostEntityUuid = hostEntityUuid;
            this.chainKind = chainKind;
            this.primaryRgb = primaryRgb;
            this.anchorPos = anchorPos;
        }
    }

    private static final Map<UUID, BattlefieldSpirit> ACTIVE_SPIRITS = new ConcurrentHashMap<>();

    private MalumUndertakerBridge() {
    }

    public static void init() {
    }

    public static boolean isInChainDamage() {
        return Boolean.TRUE.equals(IN_CHAIN_DAMAGE.get());
    }

    public static boolean isScytheProjectile(@Nullable Entity entity) {
        return entity instanceof AbstractScytheProjectileEntity;
    }

    public static boolean isHoldingMalumScythe(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return entity.getMainHandItem().getItem() instanceof MalumScytheItem
                || entity.getOffhandItem().getItem() instanceof MalumScytheItem;
    }

    public static boolean canScytheSweep(LivingEntity entity) {
        return entity != null && MalumScytheItem.canSweep(entity);
    }

    public static boolean isScytheAttack(DamageSource source, LivingEntity attacker) {
        if (source == null || attacker == null || Boolean.TRUE.equals(IN_CHAIN_DAMAGE.get())) {
            return false;
        }
        if (source.is(DamageTypeTagRegistry.IS_SCYTHE)) {
            return true;
        }
        if (source.getDirectEntity() instanceof AbstractScytheProjectileEntity) {
            return true;
        }
        ItemStack scythe = SoulDataHandler.getScytheWeapon(source, attacker);
        if (!scythe.isEmpty()) {
            return true;
        }
        return source.getDirectEntity() == attacker && attacker.getMainHandItem().getItem() instanceof MalumScytheItem;
    }

    public static boolean onInterceptPickupSpirit(LivingEntity collector, ItemStack stack) {
        if (!(collector instanceof Player player) || !UndertakerHooks.isLanternEquipped(player)) {
            return false;
        }
        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        if (!params.suppressMaterialSpiritDrops()) {
            return false;
        }
        if (stack != null && !(stack.getItem() instanceof SpiritShardItem)) {
            return false;
        }
        triggerMalumSpiritResponders(player);
        if (player instanceof ServerPlayer serverPlayer) {
            UndertakerEventHandler.grantCadenceFromSpiritPickup(serverPlayer, params);
        }
        return true;
    }

    public static boolean onInterceptSpawnSpiritsOnDeath(LivingDeathEvent event) {
        if (event == null || event.isCanceled()) {
            return false;
        }
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide() || victim instanceof Player) {
            return false;
        }
        Entity killerEntity = event.getSource().getEntity();
        LivingEntity attacker = killerEntity instanceof LivingEntity living ? living : victim.getLastHurtByMob();
        if (!(attacker instanceof ServerPlayer serverPlayer) || !UndertakerHooks.isLanternEquipped(serverPlayer)) {
            return false;
        }
        UndertakerState.Params params = UndertakerState.Params.fromConfig();
        if (!params.suppressMaterialSpiritDrops()) {
            return false;
        }
        if (victim.level() instanceof ServerLevel serverLevel) {
            UndertakerState.Instance state = UndertakerState.getOrCreate(serverPlayer.getUUID());
            int scatterCount = Math.max(0, params.deathScatterSpiritsMax());
            if (scatterCount > 0 && !state.didExtractFromTargetOnTick(victim.getUUID(), serverLevel.getGameTime())) {
                spawnBattlefieldSpirits(serverLevel, serverPlayer, victim, victim.position(), scatterCount, state, params);
            }
        }
        return true;
    }

    public static void triggerMalumSpiritResponders(Player player) {
        AttributeInstance resonanceAttr = player.getAttribute(AttributeRegistry.ARCANE_RESONANCE.get());
        double resonance = resonanceAttr != null ? resonanceAttr.getValue() : 0.0D;
        ArrayList<ItemStack> responders = ItemHelper.getEventResponders(player);
        for (ItemStack responderStack : responders) {
            if (responderStack.getItem() instanceof IMalumEventResponderItem responder) {
                try {
                    responder.pickupSpirit(player, resonance);
                } catch (Throwable ignored) {
                    // 兜底防御第三方附属模组的过时联动 API（如 LinkageError / NoClassDefFoundError），防止炸穿实体 tick
                }
            }
        }
    }

    /**
     * 读取灵灾针对该生物配置的真实精魂掉落池；若目标无精魂定义（如训练假人），则覆盖全九系精魂轮转。
     */
    private static List<SpiritShardItem> extractNativeSpiritPool(@Nullable LivingEntity target) {
        List<SpiritShardItem> pool = new ArrayList<>();
        if (target != null) {
            try {
                List<ItemStack> rawDrops = SpiritHarvestHandler.getSpiritDropsRaw(target);
                if (rawDrops != null) {
                    for (ItemStack drop : rawDrops) {
                        if (drop != null && !drop.isEmpty() && drop.getItem() instanceof SpiritShardItem shard) {
                            int copies = Mth.clamp(drop.getCount(), 1, 12);
                            for (int c = 0; c < copies; c++) {
                                pool.add(shard);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (pool.isEmpty()) {
            pool.add(ItemRegistry.SACRED_SPIRIT.get());
            pool.add(ItemRegistry.WICKED_SPIRIT.get());
            pool.add(ItemRegistry.ARCANE_SPIRIT.get());
            pool.add(ItemRegistry.INFERNAL_SPIRIT.get());
            pool.add(ItemRegistry.EARTHEN_SPIRIT.get());
            pool.add(ItemRegistry.AERIAL_SPIRIT.get());
            pool.add(ItemRegistry.AQUEOUS_SPIRIT.get());
            pool.add(ItemRegistry.ELDRITCH_SPIRIT.get());
            pool.add(ItemRegistry.UMBRAL_SPIRIT.get());
        }
        return pool;
    }

    public static void spawnBattlefieldSpirits(ServerLevel level,
                                               ServerPlayer owner,
                                               @Nullable LivingEntity hostEntity,
                                               Vec3 originPos,
                                               int count,
                                               UndertakerState.Instance state,
                                               UndertakerState.Params params) {
        if (count <= 0) {
            return;
        }
        UUID ownerUuid = owner.getUUID();
        enforcePlayerSpiritCap(level, ownerUuid, Math.max(1, params.maxActiveFieldSpirits()) - count);

        List<SpiritShardItem> nativePool = extractNativeSpiritPool(hostEntity);
        RandomSource random = level.getRandom();
        double baseAngle = random.nextDouble() * (Math.PI * 2.0D);
        double startY = originPos.y + (hostEntity != null ? hostEntity.getBbHeight() * 0.52D : 0.85D);
        UUID hostUuid = (hostEntity != null && hostEntity.isAlive()) ? hostEntity.getUUID() : null;

        for (int i = 0; i < count; i++) {
            int idx = Math.floorMod(state.nextSpiritCycleIndex(), nativePool.size());
            SpiritShardItem shardItem = nativePool.get(idx);
            ItemStack spiritStack = new ItemStack(shardItem);
            String spiritId = shardItem.type != null ? shardItem.type.identifier : "";
            UndertakerState.SpiritChainKind chainKind = UndertakerState.SpiritChainKind.fromSpiritIdentifier(spiritId);
            int rgb = extractSpiritPrimaryRgb(shardItem, chainKind);

            double angle = baseAngle + (Math.PI * 2.0D * i / Math.max(1, count)) + (random.nextDouble() - 0.5D) * 0.45D;
            double radius = Mth.lerp(random.nextDouble(), params.scatterMinRadius(), params.scatterMaxRadius());
            double anchorX = originPos.x + Math.cos(angle) * radius;
            double anchorZ = originPos.z + Math.sin(angle) * radius;
            double anchorY = resolveHoverHeight(level, anchorX, originPos.y, anchorZ);
            Vec3 anchor = new Vec3(anchorX, anchorY, anchorZ);

            SpiritItemEntity spiritEntity = new SpiritItemEntity(level);
            spiritEntity.getPersistentData().putBoolean(UndertakerHooks.TAG_LANTERN_HOVER_LOCK, true);
            spiritEntity.setItem(spiritStack);
            if (shardItem.type != null) {
                spiritEntity.setSpirit(shardItem.type);
            }
            spiritEntity.setPos(originPos.x, startY, originPos.z);
            Vec3 initialVel = anchor.subtract(originPos.x, startY, originPos.z).scale(0.22D);
            spiritEntity.setDeltaMovement(initialVel.x, initialVel.y + 0.08D, initialVel.z);
            spiritEntity.maxAge = Math.max(240, params.spiritExpireTicks() + 140);

            if (level.addFreshEntity(spiritEntity)) {
                ACTIVE_SPIRITS.put(spiritEntity.getUUID(), new BattlefieldSpirit(
                        spiritEntity.getUUID(),
                        level.dimension(),
                        ownerUuid,
                        hostUuid,
                        chainKind,
                        rgb,
                        anchor
                ));
            }
        }

        level.playSound(null, originPos.x, startY, originPos.z,
                SoundEvents.SOUL_ESCAPE, SoundSource.PLAYERS, 0.85F, 0.88F + random.nextFloat() * 0.22F);
        level.playSound(null, originPos.x, startY, originPos.z,
                SoundRegistry.SPIRIT_PICKUP.get(), SoundSource.PLAYERS, 0.42F, 0.72F + random.nextFloat() * 0.18F);
    }

    private static int extractSpiritPrimaryRgb(SpiritShardItem shardItem, UndertakerState.SpiritChainKind fallbackKind) {
        if (shardItem.type != null) {
            Color c = shardItem.type.getPrimaryColor();
            if (c != null) {
                int rgb = c.getRGB() & 0xFFFFFF;
                if (rgb != 0) {
                    return rgb;
                }
            }
        }
        return switch (fallbackKind) {
            case WICKED -> 0xB038FF;
            case SACRED -> 0xFFD260;
            case ARCANE -> 0x48E8FF;
            case INFERNAL -> 0xFF7A28;
            case EARTHEN -> 0x58D66D;
            case AERIAL -> 0xD8F2FF;
            case AQUEOUS -> 0x3898FF;
            case ELDRITCH -> 0x8E2BFF;
            case UMBRAL -> 0x6E4BA8;
        };
    }

    private static void enforcePlayerSpiritCap(ServerLevel level, UUID ownerUuid, int keepAtMost) {
        List<BattlefieldSpirit> owned = new ArrayList<>();
        for (BattlefieldSpirit bs : ACTIVE_SPIRITS.values()) {
            if (ownerUuid.equals(bs.ownerPlayerUuid) && bs.phase == Phase.HOVERING) {
                owned.add(bs);
            }
        }
        int allow = Math.max(0, keepAtMost);
        if (owned.size() <= allow) {
            return;
        }
        owned.sort((a, b) -> Integer.compare(b.age, a.age));
        int toRemove = owned.size() - allow;
        for (int i = 0; i < toRemove; i++) {
            BattlefieldSpirit oldest = owned.get(i);
            ACTIVE_SPIRITS.remove(oldest.spiritEntityUuid);
            if (oldest.dimension.equals(level.dimension())) {
                Entity ent = level.getEntity(oldest.spiritEntityUuid);
                if (ent != null) {
                    ent.discard();
                }
            }
        }
    }

    private static double resolveHoverHeight(ServerLevel level, double x, double refY, double z) {
        BlockPos base = BlockPos.containing(x, refY + 0.5D, z);
        for (int dy = 1; dy >= -4; dy--) {
            BlockPos check = base.offset(0, dy, 0);
            BlockState below = level.getBlockState(check.below());
            BlockState at = level.getBlockState(check);
            if (!below.getCollisionShape(level, check.below()).isEmpty()
                    && at.getCollisionShape(level, check).isEmpty()) {
                return check.getY() + 0.95D;
            }
        }
        return refY + 0.95D;
    }

    public static void tickServerLevel(ServerLevel level, UndertakerState.Params params) {
        if (ACTIVE_SPIRITS.isEmpty()) {
            return;
        }
        ResourceKey<Level> dim = level.dimension();
        int armDelay = Math.max(0, params.pickupArmDelayTicks());
        int expireTicks = Math.max(20, params.spiritExpireTicks());
        double attractR = Math.max(0.5D, params.pickupAttractRadius());
        double attractRSqr = attractR * attractR;

        List<UUID> boomerangTriggeredOwners = null;
        List<Vec3> boomerangTriggerOrigins = null;

        Iterator<Map.Entry<UUID, BattlefieldSpirit>> it = ACTIVE_SPIRITS.entrySet().iterator();
        while (it.hasNext()) {
            BattlefieldSpirit bs = it.next().getValue();
            if (!bs.dimension.equals(dim)) {
                continue;
            }
            Entity raw = level.getEntity(bs.spiritEntityUuid);
            if (!(raw instanceof SpiritItemEntity spirit) || !spirit.isAlive()) {
                it.remove();
                continue;
            }

            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(bs.ownerPlayerUuid);
            if (owner == null || !owner.isAlive() || owner.level() != level || !UndertakerHooks.isLanternEquipped(owner)) {
                spirit.discard();
                it.remove();
                continue;
            }

            bs.age++;

            if (bs.phase == Phase.HOVERING) {
                if (bs.age <= 14) {
                    Vec3 diff = bs.anchorPos.subtract(spirit.position());
                    spirit.setDeltaMovement(diff.scale(0.24D));
                } else {
                    double bob = Math.sin((bs.age + (spirit.getId() % 11) * 3) * 0.14D) * 0.12D;
                    Vec3 target = bs.anchorPos.add(0.0D, bob, 0.0D);
                    Vec3 diff = target.subtract(spirit.position());
                    spirit.setDeltaMovement(diff.scale(0.18D));
                }

                if (bs.age >= Math.min(4, armDelay)) {
                    AABB projCheck = spirit.getBoundingBox().inflate(2.25D);
                    List<AbstractScytheProjectileEntity> scytheProjectiles = level.getEntitiesOfClass(
                            AbstractScytheProjectileEntity.class, projCheck,
                            p -> p.isAlive() && p.getOwner() == owner);
                    if (!scytheProjectiles.isEmpty()) {
                        if (boomerangTriggeredOwners == null) {
                            boomerangTriggeredOwners = new ArrayList<>();
                            boomerangTriggerOrigins = new ArrayList<>();
                        }
                        boomerangTriggeredOwners.add(owner.getUUID());
                        boomerangTriggerOrigins.add(scytheProjectiles.get(0).position());
                        continue;
                    }
                }

                // 玩家进入 2 格范围 -> 解除悬停锁，激活灵灾原版精魂飞向玩家效果
                if (bs.age >= armDelay) {
                    AABB playerBox = owner.getBoundingBox();
                    double cx = Mth.clamp(spirit.getX(), playerBox.minX, playerBox.maxX);
                    double cy = Mth.clamp(spirit.getY(), playerBox.minY, playerBox.maxY);
                    double cz = Mth.clamp(spirit.getZ(), playerBox.minZ, playerBox.maxZ);
                    if (spirit.distanceToSqr(cx, cy, cz) <= attractRSqr) {
                        bs.phase = Phase.ATTRACTING_TO_PLAYER;
                        bs.subTicks = 0;
                        spirit.getPersistentData().putBoolean(UndertakerHooks.TAG_LANTERN_HOVER_LOCK, false);
                        spirit.setOwner(owner.getUUID());
                        spirit.windUp = INITIAL_ATTRACT_WINDUP;
                        spirit.hasImpulse = true;
                        sendFxAround(level, spirit.position(), new UndertakerFxPacket(
                                UndertakerFxPacket.Kind.SPIRIT_ATTRACT,
                                spirit.getX(), spirit.getY(), spirit.getZ(),
                                1.0F, bs.primaryRgb, spirit.getId(), owner.getId()
                        ));
                        continue;
                    }
                }

                // 超过 6 秒未收割 -> 飞回原宿主恢复生命并叠加狂暴
                if (bs.age >= expireTicks) {
                    Entity hostEnt = bs.hostEntityUuid != null ? level.getEntity(bs.hostEntityUuid) : null;
                    if (hostEnt instanceof LivingEntity host && host.isAlive()
                            && host.distanceToSqr(spirit) <= (56.0D * 56.0D)) {
                        bs.phase = Phase.DEVOURING_BY_HOST;
                        bs.subTicks = 0;
                        spirit.noPhysics = true;
                    } else {
                        spirit.discard();
                        it.remove();
                    }
                }
            } else if (bs.phase == Phase.ATTRACTING_TO_PLAYER) {
                bs.subTicks++;
                if (bs.subTicks > 100) {
                    spirit.discard();
                    it.remove();
                }
            } else if (bs.phase == Phase.DEVOURING_BY_HOST) {
                bs.subTicks++;
                Entity hostEnt = bs.hostEntityUuid != null ? level.getEntity(bs.hostEntityUuid) : null;
                if (!(hostEnt instanceof LivingEntity host) || !host.isAlive()) {
                    spirit.discard();
                    it.remove();
                    continue;
                }
                Vec3 hostChest = host.position().add(0.0D, host.getBbHeight() * 0.55D, 0.0D);
                Vec3 toHost = hostChest.subtract(spirit.position());
                double distSqr = toHost.lengthSqr();
                if (distSqr <= 1.44D || bs.subTicks >= 12) {
                    UndertakerEventHandler.applyHostDevour(level, host, hostChest, params);
                    spirit.discard();
                    it.remove();
                } else {
                    double step = Math.min(1.20D, Math.max(0.55D, Math.sqrt(distSqr) * 0.40D));
                    spirit.setDeltaMovement(toHost.normalize().scale(step));
                }
            }
        }

        if (boomerangTriggeredOwners != null) {
            for (int i = 0; i < boomerangTriggeredOwners.size(); i++) {
                ServerPlayer owner = level.getServer().getPlayerList().getPlayer(boomerangTriggeredOwners.get(i));
                if (owner != null) {
                    detonateNearbySpirits(level, owner, boomerangTriggerOrigins.get(i), null, params);
                }
            }
        }
    }

    public static void activateClientNativeAttract(Level clientLevel, int spiritEntityId, int ownerEntityId) {
        if (clientLevel == null) {
            return;
        }
        Entity sEnt = clientLevel.getEntity(spiritEntityId);
        Entity oEnt = clientLevel.getEntity(ownerEntityId);
        if (sEnt instanceof FloatingEntity floating && oEnt instanceof LivingEntity livingOwner) {
            floating.getPersistentData().putBoolean(UndertakerHooks.TAG_LANTERN_HOVER_LOCK, false);
            floating.ownerUUID = livingOwner.getUUID();
            floating.owner = livingOwner;
            floating.windUp = Math.max(floating.windUp, INITIAL_ATTRACT_WINDUP);
        }
    }

    /**
     * 镰刀蓄力横扫引爆周围所有悬停精魂，完整结算全部 9 种灵灾精魂的专属属性连锁！
     */
    public static int detonateNearbySpirits(ServerLevel level,
                                            ServerPlayer owner,
                                            Vec3 originPos,
                                            @Nullable LivingEntity primaryHitTarget,
                                            UndertakerState.Params params) {
        if (ACTIVE_SPIRITS.isEmpty()) {
            return 0;
        }
        UUID ownerUuid = owner.getUUID();
        ResourceKey<Level> dim = level.dimension();
        double detonateR = Math.max(1.5D, params.sweepDetonateRadius());
        double detonateRSqr = detonateR * detonateR;
        int minDetonateAge = Math.min(4, Math.max(0, params.pickupArmDelayTicks()));

        List<BattlefieldSpirit> toDetonate = new ArrayList<>();
        List<Vec3> spiritPositions = new ArrayList<>();

        Iterator<Map.Entry<UUID, BattlefieldSpirit>> it = ACTIVE_SPIRITS.entrySet().iterator();
        while (it.hasNext()) {
            BattlefieldSpirit bs = it.next().getValue();
            if (!bs.dimension.equals(dim)
                    || !ownerUuid.equals(bs.ownerPlayerUuid)
                    || bs.phase != Phase.HOVERING
                    || bs.age < minDetonateAge) {
                continue;
            }
            Entity raw = level.getEntity(bs.spiritEntityUuid);
            if (!(raw instanceof SpiritItemEntity spirit) || !spirit.isAlive()) {
                it.remove();
                continue;
            }
            Vec3 spPos = spirit.position();
            boolean inRange = spPos.distanceToSqr(originPos) <= detonateRSqr
                    || spPos.distanceToSqr(owner.position()) <= detonateRSqr
                    || (primaryHitTarget != null && spPos.distanceToSqr(primaryHitTarget.position()) <= detonateRSqr);
            if (inRange) {
                toDetonate.add(bs);
                spiritPositions.add(spPos);
                spirit.discard();
                it.remove();
            }
        }

        if (toDetonate.isEmpty()) {
            return 0;
        }

        EnumMap<UndertakerState.SpiritChainKind, Integer> counts = new EnumMap<>(UndertakerState.SpiritChainKind.class);
        Vec3 aerialSumPos = Vec3.ZERO;
        int aerialPosCount = 0;

        Set<LivingEntity> affectedEnemies = new HashSet<>();
        if (primaryHitTarget != null && primaryHitTarget.isAlive() && isHostileTarget(owner, primaryHitTarget)) {
            affectedEnemies.add(primaryHitTarget);
        }

        double chainR = Math.max(1.5D, params.chainEffectRadius());
        for (int i = 0; i < toDetonate.size(); i++) {
            BattlefieldSpirit bs = toDetonate.get(i);
            Vec3 pos = spiritPositions.get(i);
            counts.merge(bs.chainKind, 1, Integer::sum);
            if (bs.chainKind == UndertakerState.SpiritChainKind.AERIAL) {
                aerialSumPos = aerialSumPos.add(pos);
                aerialPosCount++;
            }

            sendFxAround(level, pos, new UndertakerFxPacket(
                    UndertakerFxPacket.Kind.SPIRIT_DETONATE,
                    pos.x, pos.y, pos.z,
                    (float) chainR, bs.primaryRgb, 0, 0
            ));

            AABB area = new AABB(pos.x - chainR, pos.y - chainR, pos.z - chainR,
                    pos.x + chainR, pos.y + chainR, pos.z + chainR);
            for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, area,
                    e -> isHostileTarget(owner, e) && e.position().distanceToSqr(pos) <= chainR * chainR)) {
                affectedEnemies.add(candidate);
            }
            if (bs.hostEntityUuid != null && level.getEntity(bs.hostEntityUuid) instanceof LivingEntity host
                    && host.isAlive() && isHostileTarget(owner, host)
                    && host.position().distanceToSqr(pos) <= (chainR + 2.5D) * (chainR + 2.5D)) {
                affectedEnemies.add(host);
            }
        }

        int wickedCount = counts.getOrDefault(UndertakerState.SpiritChainKind.WICKED, 0);
        int sacredCount = counts.getOrDefault(UndertakerState.SpiritChainKind.SACRED, 0);
        int arcaneCount = counts.getOrDefault(UndertakerState.SpiritChainKind.ARCANE, 0);
        int infernalCount = counts.getOrDefault(UndertakerState.SpiritChainKind.INFERNAL, 0);
        int earthenCount = counts.getOrDefault(UndertakerState.SpiritChainKind.EARTHEN, 0);
        int aerialCount = counts.getOrDefault(UndertakerState.SpiritChainKind.AERIAL, 0);
        int aqueousCount = counts.getOrDefault(UndertakerState.SpiritChainKind.AQUEOUS, 0);
        int eldritchCount = counts.getOrDefault(UndertakerState.SpiritChainKind.ELDRITCH, 0);
        int umbralCount = counts.getOrDefault(UndertakerState.SpiritChainKind.UMBRAL, 0);

        Vec3 aerialPullCenter = aerialPosCount > 0
                ? aerialSumPos.scale(1.0D / aerialPosCount)
                : owner.position();

        double playerAttack = Math.max(1.0D, owner.getAttributeValue(Attributes.ATTACK_DAMAGE));
        DamageSource voodooSource = DamageTypeHelper.create(level, DamageTypeRegistry.VOODOO, owner);

        IN_CHAIN_DAMAGE.set(Boolean.TRUE);
        try {
            // --- 自身增益部分 ---
            // 神圣净血：驱散负面 + 回血 + 恢复灵灾灵魂护盾
            if (sacredCount > 0) {
                cleanseHarmfulEffects(owner, sacredCount * Math.max(0, params.sacredCleanseCount()));
                UndertakerState.SacredChainEval playerSacred = UndertakerState.evaluateSacredChain(
                        sacredCount, owner.getMaxHealth(), 0.0D, params);
                if (playerSacred.playerHeal() > 0.0F) {
                    owner.heal(playerSacred.playerHeal());
                }
                recoverMalumSoulWard(owner, sacredCount);
            }

            // 狱火焚脉：扑灭玩家身上的火焰
            if (infernalCount > 0 && owner.isOnFire()) {
                owner.clearFire();
            }

            // 大地震垒：为玩家凝聚按最大生命值比例计算的伤害吸收岩甲护盾
            if (earthenCount > 0) {
                UndertakerState.EarthenChainEval earthenEval = UndertakerState.evaluateEarthenChain(
                        earthenCount, playerAttack, owner.getMaxHealth(), params);
                UndertakerEventHandler.grantEarthenBulwarkShield(
                        owner, earthenEval.shieldGrant(), earthenEval.maxShieldCap(), params.earthenDurationTicks());
            }

            // 澄空裂风：重置摔落高度并叠加疾风移速加成
            if (aerialCount > 0) {
                owner.fallDistance = 0.0F;
                UndertakerEventHandler.grantAerialZephyrSpeed(owner, aerialCount, params);
            }

            // 邪术蚀魂：赋予玩家灵灾原版「奥术回响」
            if (eldritchCount > 0) {
                grantMalumEchoingArcana(owner, eldritchCount, params.eldritchEffectDurationTicks() * 2);
            }

            // --- 对波及敌人的九系连锁结算 ---
            for (LivingEntity enemy : affectedEnemies) {
                if (!enemy.isAlive()) {
                    continue;
                }
                float totalChainDamage = 0.0F;

                // 1. 邪恶破甲
                if (wickedCount > 0) {
                    int curStacks = UndertakerEventHandler.getWickedSunderStacks(enemy.getUUID());
                    UndertakerState.WickedChainEval wickedEval = UndertakerState.evaluateWickedChain(
                            wickedCount, curStacks, playerAttack, params);
                    UndertakerEventHandler.applyWickedSunder(enemy, wickedEval.stacksAdded(), params);
                    totalChainDamage += wickedEval.burstDamage();
                }

                // 2. 神圣净血
                if (sacredCount > 0) {
                    UndertakerState.SacredChainEval sacredEval = UndertakerState.evaluateSacredChain(
                            sacredCount, owner.getMaxHealth(), enemy.getMaxHealth(), params);
                    totalChainDamage += sacredEval.targetRadiantDamage();
                }

                // 3. 奥术轰炸
                if (arcaneCount > 0) {
                    UndertakerState.ArcaneChainEval arcaneEval = UndertakerState.evaluateArcaneChain(
                            arcaneCount, playerAttack, params);
                    totalChainDamage += arcaneEval.bombardDamage();
                }

                // 4. 狱火焚脉
                if (infernalCount > 0) {
                    boolean wasBurning = enemy.isOnFire();
                    UndertakerState.InfernalChainEval infernalEval = UndertakerState.evaluateInfernalChain(
                            infernalCount, playerAttack, enemy.getHealth(), enemy.getMaxHealth(), wasBurning, params);
                    totalChainDamage += infernalEval.totalDamage();
                    enemy.setSecondsOnFire(infernalEval.burnSeconds());
                }

                // 5. 大地震垒
                if (earthenCount > 0) {
                    UndertakerState.EarthenChainEval earthenEval = UndertakerState.evaluateEarthenChain(
                            earthenCount, playerAttack, owner.getMaxHealth(), params);
                    totalChainDamage += earthenEval.quakeDamage();
                    double dx = owner.getX() - enemy.getX();
                    double dz = owner.getZ() - enemy.getZ();
                    if (dx * dx + dz * dz > 1.0E-4D) {
                        enemy.knockback(0.55D * Math.min(2, earthenCount), dx, dz);
                    }
                    enemy.addEffect(new MobEffectInstance(
                            MobEffects.MOVEMENT_SLOWDOWN, Math.max(20, params.earthenDurationTicks()), 1));
                }

                // 6. 澄空裂风
                if (aerialCount > 0) {
                    UndertakerState.AerialChainEval aerialEval = UndertakerState.evaluateAerialChain(
                            aerialCount, 0, playerAttack, params);
                    totalChainDamage += aerialEval.galeDamage();
                    Vec3 toCenter = aerialPullCenter.subtract(enemy.position());
                    double horiz = Math.sqrt(toCenter.x * toCenter.x + toCenter.z * toCenter.z);
                    if (horiz > 0.25D) {
                        double pull = Math.min(1.35D, params.aerialPullStrength() * Math.min(2, aerialCount));
                        Vec3 addVel = new Vec3(toCenter.x / horiz * pull, 0.16D, toCenter.z / horiz * pull);
                        enemy.setDeltaMovement(enemy.getDeltaMovement().add(addVel));
                        enemy.hurtMarked = true;
                    }
                }

                // 7. 碧水凝滞
                if (aqueousCount > 0) {
                    int curChill = UndertakerEventHandler.getAqueousStasisStacks(enemy.getUUID());
                    UndertakerState.AqueousChainEval aqueousEval = UndertakerState.evaluateAqueousChain(
                            aqueousCount, curChill, playerAttack, params);
                    totalChainDamage += aqueousEval.tideDamage();
                    UndertakerEventHandler.applyAqueousStasis(enemy, aqueousEval.newChillStacks(), params);
                    int freezeAdd = 60 * aqueousCount;
                    enemy.setTicksFrozen(Math.min(enemy.getTicksRequiredToFreeze() + 60, enemy.getTicksFrozen() + freezeAdd));
                }

                // 8. 邪术蚀魂
                if (eldritchCount > 0) {
                    UndertakerState.EldritchChainEval eldritchEval = UndertakerState.evaluateEldritchChain(
                            eldritchCount, playerAttack, params);
                    totalChainDamage += eldritchEval.eldritchDamage();
                    inflictMalumSilenceAndWither(enemy, eldritchEval.effectDurationTicks(), Math.min(3, eldritchCount - 1));
                }

                // 9. 幽影断命
                if (umbralCount > 0) {
                    UndertakerState.UmbralChainEval umbralEval = UndertakerState.evaluateUmbralChain(
                            umbralCount, playerAttack, enemy.getMaxHealth(), params);
                    totalChainDamage += umbralEval.umbralDamage();
                    int dur = umbralEval.effectDurationTicks();
                    enemy.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, dur, 0));
                    enemy.addEffect(new MobEffectInstance(MobEffects.DARKNESS, dur, 0));
                    enemy.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, dur, 1));
                }

                if (totalChainDamage > 0.01F) {
                    int prevInvuln = enemy.invulnerableTime;
                    enemy.invulnerableTime = 0;
                    enemy.hurt(voodooSource, totalChainDamage);
                    enemy.invulnerableTime = Math.min(prevInvuln, 4);
                }
            }
        } finally {
            IN_CHAIN_DAMAGE.set(Boolean.FALSE);
        }

        float pitch = Mth.clamp(0.88F + toDetonate.size() * 0.05F, 0.85F, 1.35F);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.72F, pitch);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundRegistry.SPIRIT_PICKUP.get(), SoundSource.PLAYERS, 0.68F, pitch + 0.25F);
        if (arcaneCount > 0 || eldritchCount > 0) {
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.90F, 1.15F);
        }
        if (infernalCount > 0) {
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.65F, 0.95F);
        }
        if (earthenCount > 0) {
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.38F, 0.72F);
        }
        if (umbralCount > 0) {
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.50F, 0.75F);
        }
        return toDetonate.size();
    }

    private static void grantMalumEchoingArcana(ServerPlayer player, int count, int durationTicks) {
        try {
            MobEffect echoing = MobEffectRegistry.ECHOING_ARCANA.get();
            if (echoing != null) {
                MobEffectInstance cur = player.getEffect(echoing);
                int amp = Math.min(4, (cur != null ? cur.getAmplifier() + 1 : 0) + count - 1);
                player.addEffect(new MobEffectInstance(echoing, Math.max(40, durationTicks), amp));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void inflictMalumSilenceAndWither(LivingEntity enemy, int durationTicks, int amp) {
        enemy.addEffect(new MobEffectInstance(MobEffects.WITHER, durationTicks, Math.min(2, amp + 1)));
        try {
            MobEffect silenced = MobEffectRegistry.SILENCED.get();
            if (silenced != null) {
                enemy.addEffect(new MobEffectInstance(silenced, durationTicks, amp));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void cleanseHarmfulEffects(ServerPlayer player, int maxToRemove) {
        if (maxToRemove <= 0) {
            return;
        }
        List<MobEffect> harmful = new ArrayList<>();
        for (MobEffectInstance inst : player.getActiveEffects()) {
            if (inst.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                harmful.add(inst.getEffect());
            }
        }
        int removed = 0;
        for (MobEffect effect : harmful) {
            if (removed >= maxToRemove) {
                break;
            }
            if (player.removeEffect(effect)) {
                removed++;
            }
        }
    }

    private static void recoverMalumSoulWard(ServerPlayer player, int sacredCount) {
        try {
            MalumPlayerDataCapability.getCapabilityOptional(player).ifPresent(cap -> {
                if (cap.soulWardHandler != null) {
                    for (int i = 0; i < sacredCount; i++) {
                        cap.soulWardHandler.recoverSoulWard(player);
                    }
                    MalumPlayerDataCapability.syncSelf(player);
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean isHostileTarget(ServerPlayer owner, LivingEntity candidate) {
        if (candidate == null || candidate == owner || !candidate.isAlive() || candidate.isSpectator()) {
            return false;
        }
        if (candidate.isAlliedTo(owner)) {
            return false;
        }
        if (candidate instanceof OwnableEntity ownable && owner.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        if (candidate instanceof Player otherPlayer) {
            return owner.canHarmPlayer(otherPlayer);
        }
        return true;
    }

    public static void clearPlayerSpirits(Player player) {
        if (player == null) {
            return;
        }
        UUID ownerUuid = player.getUUID();
        ServerLevel serverLevel = player.level() instanceof ServerLevel sl ? sl : null;
        Iterator<Map.Entry<UUID, BattlefieldSpirit>> it = ACTIVE_SPIRITS.entrySet().iterator();
        while (it.hasNext()) {
            BattlefieldSpirit bs = it.next().getValue();
            if (ownerUuid.equals(bs.ownerPlayerUuid)) {
                if (serverLevel != null && bs.dimension.equals(serverLevel.dimension())) {
                    Entity ent = serverLevel.getEntity(bs.spiritEntityUuid);
                    if (ent != null) {
                        ent.discard();
                    }
                }
                it.remove();
            }
        }
    }

    public static void sendFxAround(ServerLevel level, Vec3 pos, UndertakerFxPacket packet) {
        ModNetwork.CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        pos.x, pos.y, pos.z, 64.0D, level.dimension())),
                packet
        );
    }
}
