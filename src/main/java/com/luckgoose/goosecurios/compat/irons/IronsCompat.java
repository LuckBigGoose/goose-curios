package com.luckgoose.goosecurios.compat.irons;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;

/**
 * 铁之咒语与魔法（Iron's Spells 'n Spellbooks）软依赖安全门面。
 */
public final class IronsCompat {

    private static Boolean loaded;

    private IronsCompat() {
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
        boolean result = modList.isLoaded("irons_spellbooks");
        loaded = result;
        return result;
    }

    public static void registerIfLoaded() {
        if (isLoaded()) {
            IronsBookburnerBridge.registerEvents();
        }
    }

    public static int computeOverriddenCooldown(Object spell, Player player, Object castSource) {
        if (!isLoaded() || player == null || !BookburnerHooks.isInstantCastActive(player)) {
            return -1;
        }
        return IronsBookburnerBridge.computeOverriddenCooldown(spell, player, castSource);
    }

    public static boolean shouldCancelOutOfRangeTargetCast(Object spell, Level level,
                                                           LivingEntity entity, Object magicData) {
        if (!isLoaded() || level == null || level.isClientSide() || entity == null) {
            return false;
        }
        return IronsBookburnerBridge.shouldCancelOutOfRangeTargetCast(spell, level, entity, magicData);
    }

    /**
     * 跨版本安全恢复玩家法力并同步客户端（修复 Malum 1.6.7 在高版本 Iron's Spells 3.15+ 下找不到 UpdateClient 导致闪退的问题）
     */
    public static void restoreManaSafely(ServerPlayer player, float amount) {
        if (!isLoaded() || player == null || amount == 0.0F) {
            return;
        }
        IronsBookburnerBridge.restoreManaCrossVersion(player, amount);
    }
}
