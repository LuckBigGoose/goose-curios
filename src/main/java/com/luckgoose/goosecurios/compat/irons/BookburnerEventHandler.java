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
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.event.CurioChangeEvent;

import java.util.UUID;

/**
 * 焚书者的舌钉服务端事件处理器
 */
public class BookburnerEventHandler {

    private static final int FX_THROTTLE_TICKS = 3;
    private static final int REJECT_SOUND_THROTTLE_TICKS = 6;
    private static final int UNEQUIPPED_PRUNE_INTERVAL_TICKS = 200;
    private static int serverTickPruneCounter;

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BookburnerState.onPlayerDeath(player.getUUID());
            refreshEquipment(player);
        }
    }

    @SubscribeEvent
    public void onPlayerDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BookburnerState.onPlayerDeath(player.getUUID());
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
        UUID uuid = event.getEntity().getUUID();
        BookburnerState.clearPlayer(uuid);
        IronsCompat.clearPlayerState(uuid);
    }

    @SubscribeEvent
    public void onServerStopped(ServerStoppedEvent event) {
        BookburnerState.clearAll();
        IronsCompat.clearAllRuntimeState();
        serverTickPruneCounter = 0;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (++serverTickPruneCounter >= UNEQUIPPED_PRUNE_INTERVAL_TICKS) {
            serverTickPruneCounter = 0;
            var server = event.getServer();
            if (server != null && server.overworld() != null) {
                BookburnerState.pruneExpiredUnequipped(server.overworld().getGameTime());
            }
        }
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
        if (BookburnerState.consumeEquipmentRefresh(player.getUUID())) {
            refreshEquipment(player);
        }
    }

    /**
     * 生命值不足以支付冷却赊法消耗时播放低沉拒绝音效（不发送任何文字提示）。
     */
    public static void playInsufficientHpRejectSound(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(player.getUUID());
        if (!data.tryConsumeRejectSound(level.getGameTime(), REJECT_SOUND_THROTTLE_TICKS)) {
            return;
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.65F, 0.60F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.60F, 0.75F);
    }

    /**
     * 结算【魔力逆流：以命赊法】—— 强行施放仍在冷却中的法术时按剩余冷却步长扣除最大生命值。
     */
    public static void handleCooldownBorrow(ServerPlayer player, int remainingCooldownTicks) {
        if (remainingCooldownTicks <= 0) {
            return;
        }
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        ServerLevel level = player.serverLevel();
        double units = (remainingCooldownTicks / 20.0D) / Math.max(0.01D, params.cooldownBorrowStepSeconds());
        float intensity = Mth.clamp((float) (units * params.hpCostPerCooldownStep()), 0.20F, 1.0F);
        boolean bypassHpCost = player.isCreative() || player.isSpectator() || player.getAbilities().invulnerable;

        if (!bypassHpCost) {
            BookburnerState.CooldownBorrowOutcome outcome = BookburnerState.evaluateCooldownBorrow(
                    remainingCooldownTicks, player.getHealth(), player.getMaxHealth(), params);
            if (outcome.borrowedCooldown() && !outcome.insufficientHealth()
                    && outcome.hpCost() > 0.001F && Float.isFinite(outcome.targetRemainingHealth())) {
                player.setHealth(Math.max(0.01F, outcome.targetRemainingHealth()));
            }
        }

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.50F, 1.35F + 0.45F * intensity);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.50F, 1.50F + 0.35F * intensity);
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                BookburnerFxPacket.cooldownBorrow(player.getId(),
                        player.getX(), player.getY(0.65D), player.getZ(), intensity));
    }

    public static float applyRangeAndCastScaling(ServerPlayer caster, LivingEntity target,
                                                 float baseDamage, int effectiveCastTicks,
                                                 boolean isChantedLongSpell) {
        if (baseDamage <= 0.0F) {
            return 0.0F;
        }
        // 跨维度命中一律视作超距逸散，避免拿不同维度坐标误判为贴脸
        if (caster.level() != target.level()) {
            if (target.level() instanceof ServerLevel targetLevel) {
                dissipateSpellAt(caster, targetLevel, target.getBoundingBox().getCenter());
            }
            return 0.0F;
        }

        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        double dist = computeSurfaceDistance(caster, target);
        BookburnerState.DamageEval eval = BookburnerState.evaluateSpellDamage(
                effectiveCastTicks, isChantedLongSpell, dist, params);

        if (eval.dissipated()) {
            dissipateSpellAt(caster, caster.serverLevel(), target.getBoundingBox().getCenter());
            return 0.0F;
        }

        if (eval.pointBlankPeak()) {
            ServerLevel level = caster.serverLevel();
            if (data.tryConsumePointBlankFx(level.getGameTime(), FX_THROTTLE_TICKS)) {
                Vec3 hitPos = target.getBoundingBox().getCenter();
                level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                        SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.68F, 1.55F);
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> target),
                        BookburnerFxPacket.pointBlank(caster.getId(), hitPos.x, hitPos.y, hitPos.z,
                                (float) Math.min(2.0D, eval.totalMultiplier() * 0.5D)));
            }
        }

        return (float) (baseDamage * eval.totalMultiplier());
    }

    public static void dissipateSpellAt(ServerPlayer caster, ServerLevel level, Vec3 pos) {
        BookburnerState.PlayerData data = BookburnerState.getOrCreate(caster.getUUID());
        if (data.tryConsumeFizzleFx(level.getGameTime(), FX_THROTTLE_TICKS)) {
            level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y, pos.z, 10, 0.22D, 0.22D, 0.22D, 0.03D);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 5, 0.16D, 0.16D, 0.16D, 0.02D);
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.40F, 1.75F);
            if (caster.level() == level) {
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> caster),
                        BookburnerFxPacket.fizzle(caster.getId(), pos.x, pos.y, pos.z));
            }
        }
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
        BookburnerState.Params params = BookburnerState.Params.fromConfig();
        int count = CuriosApi.getCuriosInventory(player)
                .map(inv -> inv.findCurios(ModItems.BOOKBURNER_TONGUE_STUD.get()).size())
                .orElse(0);
        if (count <= 0) {
            BookburnerState.setServerEquippedCount(player.getUUID(), 0);
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), BookburnerSyncPacket.inactive(params));
        } else {
            BookburnerState.setServerEquippedCount(player.getUUID(), count);
            BookburnerState.getOrCreate(player.getUUID());
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), BookburnerSyncPacket.of(true, params));
        }
    }
}
