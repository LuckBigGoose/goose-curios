package com.luckgoose.goosecurios.compat.irons;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.fml.ModList;

import java.util.UUID;

/**
 * 铁之咒语与魔法（Iron's Spells 'n Spellbooks）软依赖安全门面。
 */
public final class IronsCompat {

    /** -1 = 未探测，0 = 未加载，1 = 已加载（原生 byte 避免高频热路径 Boolean 解箱与竞态）。 */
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

    /**
     * 在 {@code MagicManager#addCooldown} 中消费本次赊法暂存的剩余冷却并叠加到新冷却上。
     * 即使玩家在多段重施/引导中途摘下舌钉，仍会照常叠加，防止中途摘戴逃避惩罚。
     */
    public static int applyCarriedCooldownStack(Object spell, Player player, int baseEffectiveCooldown) {
        if (!isLoaded() || !(player instanceof ServerPlayer serverPlayer)) {
            return baseEffectiveCooldown;
        }
        return IronsBookburnerBridge.applyCarriedCooldownStack(spell, serverPlayer, baseEffectiveCooldown);
    }

    public static boolean shouldRejectInsufficientHpBorrow(Object spell, Object castSource,
                                                           Object magicData, Player player) {
        if (!isLoaded() || !(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        return IronsBookburnerBridge.shouldRejectInsufficientHpBorrow(spell, castSource, magicData, serverPlayer);
    }

    public static boolean shouldRejectClientCooldownBorrow(Object cooldowns, Object spell, Player player) {
        return shouldRejectClientCooldownBorrow(cooldowns, null, null, spell, player);
    }

    public static boolean shouldRejectClientCooldownBorrow(Object cooldowns, Object recasts,
                                                           Object castSource, Object spell, Player player) {
        if (!isLoaded() || player == null) {
            return false;
        }
        return IronsBookburnerBridge.shouldRejectClientCooldownBorrow(cooldowns, recasts, castSource, spell, player);
    }

    public static boolean shouldRejectCastForInsufficientHp(Object spell, ServerPlayer player, Object castSource) {
        if (!isLoaded() || player == null) {
            return false;
        }
        return IronsBookburnerBridge.shouldRejectCastForInsufficientHp(spell, player, castSource);
    }

    public static void cancelCastWithoutCooldown(ServerPlayer player) {
        if (isLoaded() && player != null) {
            IronsBookburnerBridge.cancelCastWithoutCooldown(player);
        }
    }

    public static void cancelOutOfRangeCast(Object spell, ServerPlayer player) {
        if (isLoaded() && player != null) {
            IronsBookburnerBridge.cancelOutOfRangeCast(spell, player);
        }
    }

    public static boolean shouldCancelOutOfRangeTargetCast(Object spell, Level level,
                                                           LivingEntity entity, Object magicData) {
        if (!isLoaded() || level == null || level.isClientSide() || entity == null) {
            return false;
        }
        return IronsBookburnerBridge.shouldCancelOutOfRangeTargetCast(spell, level, entity, magicData);
    }

    public static boolean enterOnCastScope(Object spell, int spellLevel, LivingEntity entity) {
        return isLoaded() && IronsBookburnerBridge.enterOnCastScope(spell, spellLevel, entity);
    }

    public static void exitOnCastScope() {
        if (isLoaded()) {
            IronsBookburnerBridge.exitOnCastScope();
        }
    }

    public static void clearPlayerState(UUID uuid) {
        if (isLoaded() && uuid != null) {
            IronsBookburnerBridge.clearPlayerState(uuid);
        }
    }

    public static void clearAllRuntimeState() {
        if (isLoaded()) {
            IronsBookburnerBridge.clearAllRuntimeState();
        }
    }

    public static boolean isIronsSpellDamage(net.minecraft.world.damagesource.DamageSource source) {
        return isLoaded() && source != null && IronsBookburnerBridge.isIronsSpellDamage(source);
    }

    /**
     * 客户端法术物品 Tooltip 兜底：补充原生瞬发法术减伤标签，并兼容不同版本 Iron's Spells 施法时间行。
     */
    public static void appendBookburnerSpellTooltip(ItemTooltipEvent event) {
        appendBookburnerSpellTooltip(event, event != null ? event.getEntity() : null);
    }

    public static void appendBookburnerSpellTooltip(ItemTooltipEvent event, LivingEntity fallbackViewer) {
        if (!BookburnerState.isClientLocalEquipped() || !isLoaded()) {
            return;
        }
        IronsBookburnerTooltipHelper.onItemTooltip(event, fallbackViewer);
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
