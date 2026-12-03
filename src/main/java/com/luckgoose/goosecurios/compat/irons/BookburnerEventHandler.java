package com.luckgoose.goosecurios.compat.irons;

import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.BookburnerFxPacket;
import com.luckgoose.goosecurios.network.BookburnerSyncPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.UUID;

/**
 * 焚书者的舌钉服务端事件处理器
 */
public class BookburnerEventHandler {

    private static final int SYNC_INTERVAL_TICKS = 3;
    private static final int BONUS_FEEDBACK_HOLD_TICKS = 45;

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            stripRemainingOverloadShield(player);
        }
        BookburnerState.clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onCurioChange(CurioChangeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BookburnerState.requestEquipmentRefresh(player.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (BookburnerState.consumeEquipmentRefresh(uuid)) {
            refreshEquipment(player);
        }
        if (!BookburnerState.isServerEquipped(uuid)) {
            return;
        }

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(uuid);
        BookburnerState.TickResult tickResult = BookburnerState.tick(data, player.getAbsorptionAmount());

        if (tickResult.shieldExpired() && tickResult.shieldToRemoveFromAbsorption() > 0.0F) {
            float nextAbs = Math.max(0.0F, player.getAbsorptionAmount() - tickResult.shieldToRemoveFromAbsorption());
            player.setAbsorptionAmount(nextAbs);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.35F, 1.75F);
        }
        if (tickResult.overheatExpired()) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.30F, 1.55F);
        }

        if (player.tickCount % SYNC_INTERVAL_TICKS == 0 || tickResult.overheatExpired() || tickResult.shieldExpired()) {
            syncToClient(player, data, params);
        }
    }

    public static void handleSpellCastBackflow(ServerPlayer player, boolean wasOriginallyChanted, int baseCastTicks) {
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(player.getUUID());
        BookburnerState.CastBackflowOutcome outcome = BookburnerState.onSpellCast(
                data, wasOriginallyChanted, player.getHealth(), params);

        ServerLevel level = player.serverLevel();
        if (outcome.burnedHealth()) {
            if (outcome.lethalSelfImmolation()) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.85F, 1.35F);
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
                        player.getX(), player.getY(0.5D), player.getZ(),
                        32, 0.35D, 0.55D, 0.35D, 0.12D);
                player.setAbsorptionAmount(0.0F);
                player.setHealth(0.01F);
                player.invulnerableTime = 0;
                player.hurt(player.damageSources().magic(), 10000.0F);
            } else {
                player.setHealth(Math.max(0.5F, outcome.targetRemainingHealth()));
                if (outcome.shieldGranted() > 0.0F) {
                    player.setAbsorptionAmount(player.getAbsorptionAmount() + outcome.shieldGranted());
                }
                float ratio = Mth.clamp((float) outcome.resultingOverheatStacks()
                        / Math.max(1, params.maxOverheatStacks()), 0.2F, 1.0F);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.55F, 1.35F + 0.45F * ratio);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.55F, 1.50F + 0.35F * ratio);

                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                        BookburnerFxPacket.overheatBurn(player.getId(),
                                player.getX(), player.getY(0.65D), player.getZ(), ratio));
            }
        } else if (wasOriginallyChanted) {
            float pitch = 1.25F + 0.10F * Math.min(6, outcome.resultingOverheatStacks());
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.35F, pitch);
        }

        syncToClient(player, data, params);
    }

    public static float applyRangeAndCastScaling(ServerPlayer caster, LivingEntity target,
                                                 float baseDamage, int baseCastTicks, boolean wasChanted) {
        if (baseDamage <= 0.0F) {
            return 0.0F;
        }
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        double dist = computeSurfaceDistance(caster, target);
        BookburnerState.DamageEval eval = BookburnerState.evaluateSpellDamage(
                baseCastTicks, wasChanted, dist, params);

        if (eval.dissipated()) {
            data.recordDamageFeedback(0.0F, BONUS_FEEDBACK_HOLD_TICKS);
            syncToClient(caster, data, params);
            dissipateSpellAt(caster, caster.serverLevel(), target.getBoundingBox().getCenter());
            return 0.0F;
        }

        data.recordDamageFeedback((float) eval.totalMultiplier(), BONUS_FEEDBACK_HOLD_TICKS);
        syncToClient(caster, data, params);

        if (eval.pointBlankPeak()) {
            ServerLevel level = caster.serverLevel();
            Vec3 hitPos = target.getBoundingBox().getCenter();
            level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                    SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.68F, 1.55F);
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                    BookburnerFxPacket.pointBlank(caster.getId(), hitPos.x, hitPos.y, hitPos.z,
                            (float) Math.min(2.0D, eval.totalMultiplier() * 0.5D)));
        }

        return (float) (baseDamage * eval.totalMultiplier());
    }

    public static void dissipateSpellAt(ServerPlayer caster, ServerLevel level, Vec3 pos) {
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        data.recordDamageFeedback(0.0F, BONUS_FEEDBACK_HOLD_TICKS);
        syncToClient(caster, data, params);

        level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 10, 0.22D, 0.22D, 0.22D, 0.03D);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 5, 0.16D, 0.16D, 0.16D, 0.02D);
        level.playSound(null, pos.x, pos.y, pos.z,
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.40F, 1.75F);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster),
                BookburnerFxPacket.fizzle(caster.getId(), pos.x, pos.y, pos.z));
    }

    public static double computeSurfaceDistance(Entity caster, Entity target) {
        AABB a = caster.getBoundingBox();
        AABB b = target.getBoundingBox();
        double dx = Math.max(0.0D, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0.0D, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0.0D, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static double computeDistanceToCaster(Entity caster, Vec3 point) {
        AABB box = caster.getBoundingBox();
        double cx = Mth.clamp(point.x, box.minX, box.maxX);
        double cy = Mth.clamp(point.y, box.minY, box.maxY);
        double cz = Mth.clamp(point.z, box.minZ, box.maxZ);
        return point.distanceTo(new Vec3(cx, cy, cz));
    }

    public static double computeHorizontalDistanceToCaster(Entity caster, Vec3 point) {
        AABB box = caster.getBoundingBox();
        double dx = point.x - Mth.clamp(point.x, box.minX, box.maxX);
        double dz = point.z - Mth.clamp(point.z, box.minZ, box.maxZ);
        return Math.hypot(dx, dz);
    }

    private static void refreshEquipment(ServerPlayer player) {
        int count = CuriosApi.getCuriosInventory(player)
                .map(inv -> inv.findCurios(ModItems.BOOKBURNER_TONGUE_STUD.get()).size())
                .orElse(0);
        if (count <= 0) {
            stripRemainingOverloadShield(player);
            BookburnerState.setServerEquippedCount(player.getUUID(), 0);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), BookburnerSyncPacket.inactive());
        } else {
            BookburnerState.setServerEquippedCount(player.getUUID(), count);
            BookburnerState.Params params = BookburnerState.Params.fromConfig();
            BookburnerState.PlayerData data = BookburnerState.getOrCreate(player.getUUID());
            syncToClient(player, data, params);
        }
    }

    private static void stripRemainingOverloadShield(ServerPlayer player) {
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(player.getUUID());
        if (data.overloadShield() > 0.0F) {
            player.setAbsorptionAmount(Math.max(0.0F, player.getAbsorptionAmount() - data.overloadShield()));
            data.overloadShield = 0.0F;
            data.shieldTicksRemaining = 0;
        }
    }

    private static void syncToClient(ServerPlayer player, BookburnerState.PlayerData data, BookburnerState.Params params) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                BookburnerSyncPacket.fromState(true, data, params));
    }
}
