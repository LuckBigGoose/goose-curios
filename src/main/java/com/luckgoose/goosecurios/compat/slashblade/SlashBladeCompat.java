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
import java.util.function.BiFunction;

/**
 * 拔刀剑软依赖安全门面：未安装 {@code slashblade} 或遇到不兼容改版时安全降级，绝不触发类加载崩溃。
 */
public final class SlashBladeCompat {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** -1 = 未探测，0 = 未加载，1 = 已加载（原生 byte 避免高频热路径 Boolean 解箱）。 */
    private static volatile byte loadState = -1;

    private SlashBladeCompat() {
    }

    public static boolean isLoaded() {
        byte state = loadState;
        if (state >= 0) {
            return state == 1;
        }
        ModList modList = ModList.get();
        if (modList == null) {
            return false;
        }
        boolean result = modList.isLoaded("slashblade");
        loadState = (byte) (result ? 1 : 0);
        return result;
    }

    public static void registerIfLoaded() {
        if (!isLoaded()) {
            return;
        }
        try {
            SlashBladeIaijutsuBridge.registerEvents();
        } catch (LinkageError | Exception e) {
            loadState = 0;
            LOGGER.error("[GooseCurios] Failed to initialize SlashBlade compatibility bridge; disabling SlashBlade integration to prevent crash.", e);
        }
    }

    public static boolean isSlashBlade(ItemStack stack) {
        return isLoaded() && SlashBladeIaijutsuBridge.isSlashBlade(stack);
    }

    public static boolean isBladeStandEntity(@Nullable Entity entity) {
        return isLoaded() && SlashBladeIaijutsuBridge.isBladeStandEntity(entity);
    }

    public static boolean canBladeUseSlashArts(ItemStack stack) {
        return isLoaded() && SlashBladeIaijutsuBridge.canBladeUseSlashArts(stack);
    }

    public static boolean isBladeSheathed(LivingEntity entity, ItemStack stack) {
        return !isLoaded() || SlashBladeIaijutsuBridge.isBladeCurrentlySheathed(entity, stack);
    }

    public static boolean isSlashBladeAttack(LivingEntity attacker, DamageSource source) {
        return isLoaded() && SlashBladeIaijutsuBridge.isAuthorizedSlashBladeMeleeSource(attacker, source);
    }

    public static boolean isBladeOnClick(LivingEntity entity) {
        return isLoaded() && SlashBladeIaijutsuBridge.isBladeOnClick(entity);
    }

    public static boolean isAuthorizedCounterAttack(LivingEntity entity, boolean saAuthorized) {
        return isLoaded() && SlashBladeIaijutsuBridge.isAuthorizedCounterAttack(entity, saAuthorized);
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

    public static boolean maintainConcentrationRank(LivingEntity entity, boolean wasFrozen, int pointsToAdd,
                                                    boolean holdActive, boolean heartbeatSync) {
        return isLoaded() && SlashBladeIaijutsuBridge.maintainConcentrationRank(
                entity, wasFrozen, pointsToAdd, holdActive, heartbeatSync);
    }

    public static void elevateConcentrationToTier(LivingEntity entity, RankTarget tier, boolean wasFrozen) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.elevateConcentrationToTier(entity, tier, wasFrozen);
        }
    }

    public static long snapshotConcentrationBase(LivingEntity entity, boolean wasFrozen) {
        return isLoaded() ? SlashBladeIaijutsuBridge.snapshotConcentrationBase(entity, wasFrozen) : -1L;
    }

    public static void restoreAndElevateConcentration(LivingEntity entity, long basePoints, RankTarget tier) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.restoreAndElevateConcentration(entity, basePoints, tier);
        }
    }

    public static boolean tickClientConcentrationFreeze(Player player, boolean shouldFreeze,
                                                        boolean wasClientFrozen, boolean holdActive) {
        return isLoaded() && SlashBladeIaijutsuBridge.tickClientConcentrationFreeze(
                player, shouldFreeze, wasClientFrozen, holdActive);
    }

    public static boolean advanceCounterSaTick(LivingEntity entity, int extraSteps) {
        return isLoaded() && SlashBladeIaijutsuBridge.advanceCounterSaTick(entity, extraSteps);
    }

    public static String triggerCounterSlashArt(LivingEntity entity, boolean perfectSa, @Nullable Entity fallbackTarget) {
        return triggerCounterSlashArt(entity, perfectSa, fallbackTarget, null);
    }

    public static String triggerCounterSlashArt(LivingEntity entity, boolean perfectSa, @Nullable Entity fallbackTarget,
                                                @Nullable BiFunction<LivingEntity, Boolean, String> customSaLauncher) {
        return isLoaded() ? SlashBladeIaijutsuBridge.triggerCounterSlashArt(entity, perfectSa, fallbackTarget, customSaLauncher) : "";
    }

    public static void playPiercingSound(LivingEntity entity) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.playPiercingSound(entity);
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

    public static boolean interruptComboForGuard(LivingEntity entity) {
        return isLoaded() && SlashBladeIaijutsuBridge.interruptComboForGuard(entity);
    }

    public static boolean hasActiveCounterSaEntities() {
        return isLoaded() && SlashBladeIaijutsuBridge.hasActiveCounterSaEntities();
    }

    public static void removeTrackedCounterEntity(Entity entity) {
        if (isLoaded() && entity != null) {
            SlashBladeIaijutsuBridge.removeTrackedCounterEntity(entity);
        }
    }

    public static void removeTrackedCounterEntity(int entityId) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.removeTrackedCounterEntity(entityId);
        }
    }

    public static void interruptClientComboForGuard(Entity entity) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.interruptClientComboForGuard(entity);
        }
    }
}
