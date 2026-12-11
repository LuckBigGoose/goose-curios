package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.entity.EntityKineticBullet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;

import java.util.UUID;

/**
 * 邦德的意志与赛博精神病共享 TACZ 弹丸射击键与归属解析工具（单次监听、单个 NBT 键）。
 */
final class TaczShotHelper {

    static final String SHOT_ID_TAG = "goose_curios:tacz_shot_id";

    private TaczShotHelper() {
    }

    static void tagBulletOnJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()) {
            return;
        }
        if (!BondWillState.hasAnyEquipped() && !CyberPsychosisState.hasAnyEquipped()) {
            return;
        }
        Entity entity = event.getEntity();
        if (!(entity instanceof Projectile projectile)
                || !(projectile.getOwner() instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (!BondWillState.isEquipped(uuid) && !CyberPsychosisState.isEquipped(uuid)) {
            return;
        }
        CompoundTag existing = EntityPersistentDataPeek.peek(entity);
        if (existing != null && existing.contains(SHOT_ID_TAG)) {
            return;
        }
        if (!(entity instanceof EntityKineticBullet) && !isTaczEntity(entity)) {
            return;
        }
        long shotId = IGunOperator.fromLivingEntity(player).getDataHolder().shootTimestamp;
        entity.getPersistentData().putLong(SHOT_ID_TAG, shotId);
    }

    static long getShotKeyLong(Entity directEntity, boolean requireProjectile) {
        if (directEntity == null || (requireProjectile && !(directEntity instanceof Projectile))) {
            return Long.MIN_VALUE;
        }
        CompoundTag tag = EntityPersistentDataPeek.peek(directEntity);
        if (tag != null && tag.contains(SHOT_ID_TAG)) {
            long shotId = tag.getLong(SHOT_ID_TAG);
            return shotId == Long.MIN_VALUE ? 0L : shotId;
        }
        UUID entityUuid = directEntity.getUUID();
        long fallback = entityUuid.getMostSignificantBits() ^ entityUuid.getLeastSignificantBits();
        return fallback == Long.MIN_VALUE ? 0L : fallback;
    }

    static ServerPlayer resolveGunPlayer(DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer sourcePlayer) {
            return sourcePlayer;
        }
        if (source.getDirectEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof ServerPlayer ownerPlayer) {
            return ownerPlayer;
        }
        return null;
    }

    static boolean isTaczEntity(Entity entity) {
        ResourceLocation entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return entityTypeId != null && "tacz".equals(entityTypeId.getNamespace());
    }
}
