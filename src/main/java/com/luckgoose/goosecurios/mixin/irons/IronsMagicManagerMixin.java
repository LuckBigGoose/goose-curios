package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.BookburnerHooks;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerBridge;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【魔力逆流】：
 * <ul>
 *   <li>废除常规冷却缩减属性上限收益；</li>
 *   <li>强行施放冷却中的法术时，将本次赊法前的剩余冷却叠加到新触发的冷却上。</li>
 * </ul>
 */
@Pseudo
@Mixin(value = MagicManager.class, remap = false)
public abstract class IronsMagicManagerMixin {

    @Inject(method = "getEffectiveSpellCooldown", at = @At("HEAD"), cancellable = true, require = 0)
    private static void goose_curios$abolishCooldownReduction(AbstractSpell spell, Player player,
                                                              CastSource castSource,
                                                              CallbackInfoReturnable<Integer> cir) {
        if (player != null && BookburnerHooks.isInstantCastActive(player)) {
            int overridden = IronsBookburnerBridge.computeOverriddenCooldown(spell, player, castSource);
            if (overridden >= 0) {
                cir.setReturnValue(overridden);
            }
        }
    }

    @Redirect(
            method = "addCooldown",
            at = @At(
                    value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/capabilities/magic/MagicManager;getEffectiveSpellCooldown(Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;Lnet/minecraft/world/entity/player/Player;Lio/redspace/ironsspellbooks/api/spells/CastSource;)I"
            ),
            require = 0
    )
    private int goose_curios$stackBorrowedCooldown(AbstractSpell spell, Player player, CastSource castSource) {
        int baseEffective = MagicManager.getEffectiveSpellCooldown(spell, player, castSource);
        return player instanceof ServerPlayer sp
                ? IronsBookburnerBridge.applyCarriedCooldownStack(spell, sp, baseEffective)
                : baseEffective;
    }
}
