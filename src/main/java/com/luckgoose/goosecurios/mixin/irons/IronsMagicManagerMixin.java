package com.luckgoose.goosecurios.mixin.irons;

import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 【魔力逆流】：废除常规冷却缩减属性上限收益。
 */
@Pseudo
@Mixin(value = MagicManager.class, remap = false)
public abstract class IronsMagicManagerMixin {

    @Inject(method = "getEffectiveSpellCooldown", at = @At("HEAD"), cancellable = true)
    private static void goose_curios$abolishCooldownReduction(AbstractSpell spell, Player player,
                                                              CastSource castSource,
                                                              CallbackInfoReturnable<Integer> cir) {
        int overridden = IronsCompat.computeOverriddenCooldown(spell, player, castSource);
        if (overridden >= 0) {
            cir.setReturnValue(overridden);
        }
    }
}
