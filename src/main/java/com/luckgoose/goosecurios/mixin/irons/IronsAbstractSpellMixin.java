package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerBridge;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastResult;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.capabilities.magic.PlayerCooldowns;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【无声渎神 / 零距殉爆 / 魔力逆流】：
 * <ul>
 *   <li>强制将 {@link CastType#LONG} 需吟唱铁魔法的有效施法时间归零（含重写 {@code getEffectiveCastTime} 的子类）；</li>
 *   <li>在 {@code canBeCastedBy} 内校验冷却赊法所需生命值：不足时静默拒绝并播放音效提示，足够时仅放行冷却判定，保留法力校验（完整兼容 {@code goety_iron}）与冒险模式限制；</li>
 *   <li>在 {@code castSpell} 入口兜底校验生命值，并在调用 {@code onCast} 前拦截超距目标/区域锁定类法术及维护调用栈作用域。</li>
 * </ul>
 */
@Pseudo
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class IronsAbstractSpellMixin {

    @Shadow
    public abstract CastType getCastType();

    @Inject(method = "getEffectiveCastTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$forceInstantCast(int spellLevel, LivingEntity entity, CallbackInfoReturnable<Integer> cir) {
        if (this.getCastType() == CastType.LONG) {
            if (BookburnerHooks.isInstantCastActive(entity)) {
                cir.setReturnValue(0);
            } else if (!PlaybookQuickSwapHooks.isMeasuringIronsOriginalCastTime()
                    && PlaybookQuickSwapHooks.isQuickSwapReady(entity, CombatStyle.IRONS_SPELLS)) {
                cir.setReturnValue(0);
            }
        }
    }

    @Redirect(
            method = "attemptInitiateCast",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;getEffectiveCastTime(ILnet/minecraft/world/entity/LivingEntity;)I"
            ),
            require = 0
    )
    private int goose_curios$redirectSubclassEffectiveCastTime(AbstractSpell spell, int spellLevel, LivingEntity entity) {
        if (spell.getCastType() == CastType.LONG) {
            if (BookburnerHooks.isInstantCastActive(entity)) {
                return 0;
            }
            if (PlaybookQuickSwapHooks.isQuickSwapReady(entity, CombatStyle.IRONS_SPELLS)) {
                int originalCastTime = PlaybookQuickSwapHooks.measureIronsOriginalCastTime(
                        () -> spell.getEffectiveCastTime(spellLevel, entity));
                if (originalCastTime > 0) {
                    PlaybookQuickSwapHooks.markIronsCastTimeSkipped(entity);
                    return 0;
                }
                return originalCastTime;
            }
        }
        return spell.getEffectiveCastTime(spellLevel, entity);
    }

    @Inject(method = "attemptInitiateCast", at = @At("RETURN"), require = 0)
    private void goose_curios$clearSkippedCastTimeFlag(ItemStack stack, int spellLevel, Level level, Player player,
                                                       CastSource castSource, boolean triggerCooldown,
                                                       String castingEquipmentSlot,
                                                       CallbackInfoReturnable<Boolean> cir) {
        PlaybookQuickSwapHooks.clearIronsCastTimeSkipped();
    }

    @Inject(method = "canBeCastedBy", at = @At("RETURN"), cancellable = true, require = 0)
    private void goose_curios$rejectInsufficientHpCooldownBorrow(int spellLevel, CastSource castSource,
                                                                 MagicData playerMagicData, Player player,
                                                                 CallbackInfoReturnable<CastResult> cir) {
        CastResult result = cir.getReturnValue();
        if (result != null && result.isSuccess()
                && player instanceof ServerPlayer sp
                && IronsBookburnerBridge.shouldRejectInsufficientHpBorrow((AbstractSpell) (Object) this, castSource, playerMagicData, sp)) {
            cir.setReturnValue(new CastResult(CastResult.Type.FAILURE));
        }
    }

    @Redirect(
            method = "canBeCastedBy",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/capabilities/magic/PlayerCooldowns;isOnCooldown(Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;)Z"
            ),
            require = 0
    )
    private boolean goose_curios$allowCooldownBorrowCast(PlayerCooldowns cooldowns, AbstractSpell spell,
                                                         int spellLevel, CastSource castSource,
                                                         MagicData playerMagicData, Player player) {
        if (BookburnerHooks.isInstantCastActive(player)) {
            if (player.level().isClientSide() && IronsBookburnerBridge.shouldRejectClientCooldownBorrow(
                    cooldowns,
                    playerMagicData != null ? playerMagicData.getPlayerRecasts() : null,
                    castSource,
                    spell,
                    player)) {
                return true;
            }
            return false;
        }
        return cooldowns.isOnCooldown(spell);
    }

    @Inject(method = "castSpell", at = @At("HEAD"), cancellable = true, require = 0)
    private void goose_curios$guardCastSpellInsufficientHp(Level level, int spellLevel, ServerPlayer serverPlayer,
                                                           CastSource castSource, boolean triggerCooldown,
                                                           CallbackInfo ci) {
        if (serverPlayer == null || !BookburnerState.isServerEquipped(serverPlayer.getUUID())) {
            return;
        }
        AbstractSpell self = (AbstractSpell) (Object) this;
        if (IronsBookburnerBridge.shouldRejectCastForInsufficientHp(self, serverPlayer, castSource)) {
            IronsBookburnerBridge.cancelCastWithoutCooldown(serverPlayer);
            ci.cancel();
            return;
        }
        MagicData magicData = MagicData.getPlayerMagicData(serverPlayer);
        if (IronsBookburnerBridge.shouldCancelOutOfRangeTargetCast(self, level, serverPlayer, magicData)) {
            IronsBookburnerBridge.cancelOutOfRangeCast(self, serverPlayer);
            ci.cancel();
        }
    }

    @Redirect(
            method = "castSpell",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V"
            ),
            require = 0
    )
    private void goose_curios$guardAndScopeOnCast(AbstractSpell spell, Level level, int spellLevel,
                                                  LivingEntity entity, CastSource castSource,
                                                  MagicData playerMagicData) {
        if (!(entity instanceof ServerPlayer sp) || !BookburnerState.isServerEquipped(sp.getUUID())) {
            spell.onCast(level, spellLevel, entity, castSource, playerMagicData);
            return;
        }
        boolean entered = IronsBookburnerBridge.enterOnCastScope(spell, spellLevel, entity);
        try {
            spell.onCast(level, spellLevel, entity, castSource, playerMagicData);
        } finally {
            if (entered) {
                IronsBookburnerBridge.exitOnCastScope();
            }
        }
    }
}
