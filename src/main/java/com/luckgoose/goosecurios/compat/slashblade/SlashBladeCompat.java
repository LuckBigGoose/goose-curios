package com.luckgoose.goosecurios.compat.slashblade;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.UUID;

/**
 * 拔刀剑软依赖安全门面：未安装 {@code slashblade} 或遇到不兼容改版时安全降级，绝不触发类加载崩溃。
 */
public final class SlashBladeCompat {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static Boolean loaded;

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

    public static void freezeConcentrationDecay(ServerPlayer player) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.freezeConcentrationDecay(player);
        }
    }

    public static void grantConcentrationPoints(ServerPlayer player, int points) {
        if (isLoaded()) {
            SlashBladeIaijutsuBridge.grantConcentrationPoints(player, points);
        }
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
        if (isLoaded() && comboId != null && !comboId.isEmpty()) {
            SlashBladeIaijutsuBridge.applyClientComboMotion(entity, comboId);
        }
    }
}
