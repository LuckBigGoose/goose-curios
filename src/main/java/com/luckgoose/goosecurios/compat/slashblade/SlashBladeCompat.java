package com.luckgoose.goosecurios.compat.slashblade;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;

/**
 * 拔刀剑软依赖安全门面：未安装 {@code slashblade} 或遇到不兼容改版时安全降级，绝不触发类加载崩溃。
 */
public final class SlashBladeCompat {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Boolean loaded;

    private SlashBladeCompat() {
    }

    public static boolean isLoaded() {
        Boolean cached = loaded;
        if (cached != null) {
            return cached;
        }
        ModList modList = ModList.get();
        if (modList == null) {
            return false;
        }
        boolean result = modList.isLoaded("slashblade");
        loaded = result;
        return result;
    }

    public static void registerIfLoaded() {
        if (!isLoaded()) {
            return;
        }
        try {
            SlashBladeIaijutsuBridge.registerEvents();
        } catch (LinkageError | Exception e) {
            loaded = false;
            LOGGER.error("[GooseCurios] Failed to initialize SlashBlade compatibility bridge; disabling SlashBlade integration to prevent crash.", e);
        }
    }

    public static boolean isSlashBlade(ItemStack stack) {
        return isLoaded() && SlashBladeIaijutsuBridge.isSlashBlade(stack);
    }

    public static boolean canBladeUseSlashArts(ItemStack stack) {
        return isLoaded() && SlashBladeIaijutsuBridge.canBladeUseSlashArts(stack);
    }

    public static boolean isBladeSheathed(LivingEntity entity, ItemStack stack) {
        return !isLoaded() || SlashBladeIaijutsuBridge.isBladeCurrentlySheathed(entity, stack);
    }

    public static boolean isSlashBladeAttack(ServerPlayer attacker, DamageSource source) {
        return isLoaded() && SlashBladeIaijutsuBridge.isAuthorizedSlashBladeMeleeSource(attacker, source);
    }

    public static boolean isBladeOnClick(ServerPlayer player) {
        return isLoaded() && SlashBladeIaijutsuBridge.isBladeOnClick(player);
    }

    public static boolean isAuthorizedCounterAttack(ServerPlayer player, boolean saAuthorized) {
        return isLoaded() && SlashBladeIaijutsuBridge.isAuthorizedCounterAttack(player, saAuthorized);
    }

    public static boolean isCounterSaEntity(DamageSource source) {
        return isLoaded() && SlashBladeIaijutsuBridge.isCounterSaEntity(source);
    }

    public static IaijutsuIroncladState.GuardGrade resolveCounterSaGrade(DamageSource source) {
        return isLoaded() ? SlashBladeIaijutsuBridge.resolveCounterSaGrade(source) : IaijutsuIroncladState.GuardGrade.NONE;
    }

    public static double getCounterSaEntityMultiplier(DamageSource source) {
        return isLoaded() ? SlashBladeIaijutsuBridge.getCounterSaEntityMultiplier(source) : 1.0D;
    }

    public static void clearPlayer(UUID uuid) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.clearPlayer(uuid);
        }
    }

    public static void clearAll() {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.clearAll();
        }
    }

    public enum RankTarget {
        PRESERVE,
        SS,
        SSS
    }

    public static boolean maintainConcentrationRank(ServerPlayer player, boolean wasFrozen, int pointsToAdd,
                                                    boolean holdActive, boolean heartbeatSync) {
        return isLoaded() && SlashBladeIaijutsuBridge.maintainConcentrationRank(
                player, wasFrozen, pointsToAdd, holdActive, heartbeatSync);
    }

    public static void elevateConcentrationToTier(ServerPlayer player, RankTarget tier, boolean wasFrozen) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.elevateConcentrationToTier(player, tier, wasFrozen);
        }
    }

    public static long snapshotConcentrationBase(ServerPlayer player, boolean wasFrozen) {
        return isLoaded() ? SlashBladeIaijutsuBridge.snapshotConcentrationBase(player, wasFrozen) : -1L;
    }

    public static void restoreAndElevateConcentration(ServerPlayer player, long basePoints, RankTarget tier) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.restoreAndElevateConcentration(player, basePoints, tier);
        }
    }

    public static boolean tickClientConcentrationFreeze(Player player, boolean shouldFreeze,
                                                        boolean wasClientFrozen, boolean holdActive) {
        return isLoaded() && SlashBladeIaijutsuBridge.tickClientConcentrationFreeze(
                player, shouldFreeze, wasClientFrozen, holdActive);
    }

    public static boolean advanceCounterSaTick(ServerPlayer player, int extraSteps) {
        return isLoaded() && SlashBladeIaijutsuBridge.advanceCounterSaTick(player, extraSteps);
    }

    public static String triggerCounterSlashArt(ServerPlayer player, boolean perfectSa, @Nullable Entity fallbackTarget) {
        return isLoaded() ? SlashBladeIaijutsuBridge.triggerCounterSlashArt(player, perfectSa, fallbackTarget) : "";
    }

    public static void playPiercingSound(ServerPlayer player) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.playPiercingSound(player);
        }
    }

    public static void applyClientComboMotion(Entity entity, String comboId) {
        applyClientComboMotion(entity, comboId, 0.0F);
    }

    public static void applyClientComboMotion(Entity entity, String comboId, float saSpeedBonus) {
        if (isLoaded() && comboId != null && !comboId.isEmpty()) {
            SlashBladeIaijutsuBridge.applyClientComboMotion(entity, comboId, saSpeedBonus);
        }
    }

    public static void tickClientCounterSaSpeeds(@Nullable Level level) {
        if (isLoaded() && level != null) {
            SlashBladeIaijutsuBridge.tickClientCounterSaSpeeds(level);
        }
    }

    public static void removeClientSaSpeed(int entityId) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.removeClientSaSpeed(entityId);
        }
    }

    public static void clearClientSaSpeeds() {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.clearClientSaSpeeds();
        }
    }

    public static boolean interruptComboForGuard(ServerPlayer player) {
        return isLoaded() && SlashBladeIaijutsuBridge.interruptComboForGuard(player);
    }

    public static void interruptClientComboForGuard(Entity entity) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.interruptClientComboForGuard(entity);
        }
    }
}
