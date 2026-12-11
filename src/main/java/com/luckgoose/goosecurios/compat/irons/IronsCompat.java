package com.luckgoose.goosecurios.compat.irons;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.ModList;

import java.util.UUID;

/** 铁之咒语与魔法（Iron's Spells 'n Spellbooks）软依赖安全门面（跨模块调用入口）。 */
public final class IronsCompat {

    private static volatile byte loadState = -1;

    private IronsCompat() {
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
        boolean result = modList.isLoaded("irons_spellbooks");
        loadState = (byte) (result ? 1 : 0);
        return result;
    }

    public static void registerIfLoaded() {
        if (isLoaded()) IronsBookburnerBridge.registerEvents();
    }

    public static void clearPlayerState(UUID uuid) {
        if (isLoaded() && uuid != null) IronsBookburnerBridge.clearPlayerState(uuid);
    }

    public static void clearAllRuntimeState() {
        if (isLoaded()) IronsBookburnerBridge.clearAllRuntimeState();
    }

    public static boolean isIronsSpellDamage(DamageSource source) {
        return isLoaded() && source != null && IronsBookburnerBridge.isIronsSpellDamage(source);
    }

    public static void appendBookburnerSpellTooltip(ItemTooltipEvent event, LivingEntity fallbackViewer) {
        if (BookburnerState.isClientLocalEquipped() && isLoaded()) {
            IronsBookburnerTooltipHelper.onItemTooltip(event, fallbackViewer);
        }
    }

    public static void restoreManaSafely(ServerPlayer player, float amount) {
        if (isLoaded() && player != null && amount != 0.0F) {
            IronsBookburnerBridge.restoreMana(player, amount);
        }
    }
}
