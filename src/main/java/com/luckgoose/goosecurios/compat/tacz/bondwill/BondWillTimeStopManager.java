package com.luckgoose.goosecurios.compat.tacz.bondwill;

import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.network.BondWillFreezeSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 邦德的意志服务端时停管理器（P1：按距离上限最多冻结 128 个实体，并按活跃维度 O(1) 门控实体 tick Mixin）。
 */
public final class BondWillTimeStopManager {

    public static final int MAX_FROZEN_ENTITIES = 128;

    private static final Map<UUID, BondWillTimeStopInstance> INSTANCES = new HashMap<>();
    private static final Map<UUID, BondWillFrozenEntityState> FROZEN = new HashMap<>();
    private static final Set<ResourceKey<Level>> FROZEN_DIMENSIONS = new HashSet<>();

    private static volatile boolean touhouMaidTypeResolved;
    private static EntityType<?> touhouMaidType;

    private BondWillTimeStopManager() {
    }

    public static void addOrUpdateInstance(ServerPlayer player) {
        UUID uuid = player.getUUID();
        ResourceKey<Level> dimension = player.serverLevel().dimension();
        Vec3 position = player.position();
        BondWillTimeStopInstance existing = INSTANCES.get(uuid);
        if (existing != null) {
            existing.update(dimension, position);
        } else {
            INSTANCES.put(uuid, new BondWillTimeStopInstance(uuid, dimension, position,
                    BondWillConfig.Params.fromConfig().timeStopRadius()));
        }
    }

    public static void removeInstance(ServerPlayer player) {
        if (INSTANCES.remove(player.getUUID()) == null) {
            return;
        }
        Iterator<Map.Entry<UUID, BondWillFrozenEntityState>> iterator = FROZEN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, BondWillFrozenEntityState> entry = iterator.next();
            Entity entity = findEntity(player.server, entry.getValue());
            if (entity != null && isAffected(entity)) {
                continue;
            }
            if (entity != null && entity.isAlive()) {
                unfreezeEntity(entity, entry.getValue());
            }
            iterator.remove();
        }
        if (FROZEN.isEmpty()) {
            FROZEN_DIMENSIONS.clear();
        }
    }

    private static boolean isAffected(Entity entity) {
        for (BondWillTimeStopInstance instance : INSTANCES.values()) {
            if (instance.contains(entity) && canFreeze(entity, instance)) {
                return true;
            }
        }
        return false;
    }

    public static void onEntityLeave(Entity entity) {
        if (FROZEN.isEmpty() || entity == null) return;
        BondWillFrozenEntityState state = FROZEN.remove(entity.getUUID());
        if (state != null) {
            entity.setDeltaMovement(state.motion());
            syncFreeze(entity, false);
            if (FROZEN.isEmpty()) FROZEN_DIMENSIONS.clear();
        }
    }

    public static void syncToTracker(ServerPlayer player, Entity entity) {
        if (!FROZEN.isEmpty() && shouldCancelEntityTick(entity)) {
            ModNetwork.sendToPlayer(player, freezePacket(entity, true));
        }
    }

    public static void serverTick(MinecraftServer server) {
        if (INSTANCES.isEmpty() && FROZEN.isEmpty()) return;
        lockFrozenEntities(server);
        int scanInterval = BondWillConfig.timeStopScanInterval();
        if (server.getTickCount() % scanInterval == 0) {
            updateFrozenEntities(server);
        }
    }

    public static boolean hasFrozenInDimension(ResourceKey<Level> dimension) {
        return !FROZEN.isEmpty() && (FROZEN_DIMENSIONS.isEmpty() || FROZEN_DIMENSIONS.contains(dimension));
    }

    public static boolean shouldCancelEntityTick(Entity entity) {
        return !FROZEN.isEmpty()
                && entity instanceof LivingEntity
                && !(entity instanceof Player)
                && entity.isAlive()
                && FROZEN.containsKey(entity.getUUID());
    }

    public static void clear(MinecraftServer server) {
        for (BondWillFrozenEntityState state : FROZEN.values()) {
            Entity entity = findEntity(server, state);
            if (entity != null && entity.isAlive()) {
                unfreezeEntity(entity, state);
            }
        }
        FROZEN.clear();
        FROZEN_DIMENSIONS.clear();
        INSTANCES.clear();
    }

    private static void updateFrozenEntities(MinecraftServer server) {
        List<Entity> candidates = new ArrayList<>();
        Map<UUID, Double> candidateDistSq = new HashMap<>();
        Predicate<Entity> filter = e -> e instanceof LivingEntity && !(e instanceof Player) && e.isAlive();

        for (BondWillTimeStopInstance instance : INSTANCES.values()) {
            ServerLevel level = server.getLevel(instance.dimension());
            if (level == null) continue;
            Vec3 c = instance.center();
            double r = instance.radius();
            AABB area = new AABB(c.x - r, c.y - r, c.z - r, c.x + r, c.y + r, c.z + r);
            for (Entity entity : level.getEntities((Entity) null, area, filter)) {
                Entity target = entity instanceof PartEntity<?> part ? part.getParent() : entity;
                if (!instance.contains(target) || !canFreeze(target, instance)) continue;
                double distSq = target.position().distanceToSqr(c);
                UUID id = target.getUUID();
                Double prev = candidateDistSq.get(id);
                if (prev == null) {
                    candidateDistSq.put(id, distSq);
                    candidates.add(target);
                } else if (distSq < prev) {
                    candidateDistSq.put(id, distSq);
                }
            }
        }
        if (candidates.size() > MAX_FROZEN_ENTITIES) {
            candidates.sort(Comparator.comparingDouble(e -> candidateDistSq.getOrDefault(e.getUUID(), Double.MAX_VALUE)));
            candidates = candidates.subList(0, MAX_FROZEN_ENTITIES);
        }
        Set<UUID> shouldRemainFrozen = new HashSet<>(candidates.size() * 2);
        FROZEN_DIMENSIONS.clear();
        for (Entity target : candidates) {
            shouldRemainFrozen.add(target.getUUID());
            freezeEntity(target);
            FROZEN_DIMENSIONS.add(target.level().dimension());
        }
        unfreezeEntitiesNoLongerAffected(server, shouldRemainFrozen);
    }

    private static boolean canFreeze(Entity entity, BondWillTimeStopInstance instance) {
        return entity != null && entity.isAlive()
                && !entity.getUUID().equals(instance.owner())
                && !(entity instanceof Player)
                && !(entity instanceof PartEntity<?>)
                && !isTouhouMaid(entity)
                && !hasExcludedPassenger(entity);
    }

    private static boolean hasExcludedPassenger(Entity entity) {
        for (Entity passenger : entity.getPassengers()) {
            if (passenger instanceof Player || isTouhouMaid(passenger) || hasExcludedPassenger(passenger)) return true;
        }
        return false;
    }

    private static boolean isTouhouMaid(Entity entity) {
        if (!touhouMaidTypeResolved) {
            ResourceLocation maidId = new ResourceLocation("touhou_little_maid", "maid");
            touhouMaidType = ForgeRegistries.ENTITY_TYPES.containsKey(maidId)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(maidId) : null;
            touhouMaidTypeResolved = true;
        }
        EntityType<?> maidType = touhouMaidType;
        return maidType != null && entity.getType() == maidType;
    }

    static void freezeEntity(Entity entity) {
        if (FROZEN.containsKey(entity.getUUID())) return;
        FROZEN.put(entity.getUUID(), new BondWillFrozenEntityState(entity));
        if (entity.level() != null) FROZEN_DIMENSIONS.add(entity.level().dimension());
        entity.setDeltaMovement(Vec3.ZERO);
        entity.hurtMarked = true;
        syncFreeze(entity, true);
    }

    private static void lockFrozenEntities(MinecraftServer server) {
        if (FROZEN.isEmpty()) return;
        for (BondWillFrozenEntityState state : FROZEN.values()) {
            Entity entity = findEntity(server, state);
            if (entity != null && entity.isAlive()) {
                state.pose().lock(entity);
                entity.invulnerableTime = 0;
                if (entity instanceof LivingEntity living) {
                    living.hurtTime = 0;
                }
                PartEntity<?>[] parts = entity.getParts();
                if (parts != null && parts.length > 0) {
                    List<BondWillFrozenEntityState.EntityPoseState> poses = state.partPoses();
                    for (int i = 0, n = Math.min(parts.length, poses.size()); i < n; i++) {
                        if (parts[i] != null && poses.get(i) != null) {
                            poses.get(i).lock(parts[i]);
                        }
                    }
                }
            }
        }
    }

    private static void unfreezeEntitiesNoLongerAffected(MinecraftServer server, Set<UUID> shouldRemainFrozen) {
        Iterator<Map.Entry<UUID, BondWillFrozenEntityState>> iterator = FROZEN.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, BondWillFrozenEntityState> entry = iterator.next();
            if (shouldRemainFrozen.contains(entry.getKey())) continue;
            Entity entity = findEntity(server, entry.getValue());
            if (entity != null && entity.isAlive()) {
                unfreezeEntity(entity, entry.getValue());
            }
            iterator.remove();
        }
    }

    private static Entity findEntity(MinecraftServer server, BondWillFrozenEntityState state) {
        ServerLevel level = server.getLevel(state.dimension());
        return level == null ? null : state.resolve(level);
    }

    private static void unfreezeEntity(Entity entity, BondWillFrozenEntityState state) {
        entity.setDeltaMovement(state.motion());
        entity.hurtMarked = true;
        syncFreeze(entity, false);
    }

    private static void syncFreeze(Entity entity, boolean frozen) {
        if (!(entity.level() instanceof ServerLevel)) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity), freezePacket(entity, frozen));
    }

    private static BondWillFreezeSyncPacket freezePacket(Entity entity, boolean frozen) {
        return new BondWillFreezeSyncPacket(entity.getId(), entity.getUUID(), frozen,
                entity.getX(), entity.getY(), entity.getZ(), entity.getXRot(), entity.getYRot());
    }
}
