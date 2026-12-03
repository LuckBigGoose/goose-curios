package com.luckgoose.goosecurios.mixin.malum;

import com.luckgoose.goosecurios.compat.irons.IronsCompat;
import com.sammy.malum.compability.irons_spellbooks.IronsSpellsCompat;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 修复 Malum 1.6.7 在高版本 Iron's Spells (如 3.15.6) 中因调用已删除的 UpdateClient#SendManaUpdate
 * 导致精魂拾取回蓝（如织魔戒指 CurioManaweavingRing）直接崩溃游戏的问题。
 */
@Pseudo
@Mixin(value = IronsSpellsCompat.class, remap = false)
public abstract class MalumIronsSpellsCompatMixin {

    @Inject(method = "generateMana(Lnet/minecraft/server/level/ServerPlayer;F)V", at = @At("HEAD"), cancellable = true)
    private static void gooseCurios$safeCrossVersionGenerateMana(ServerPlayer player, float amount, CallbackInfo ci) {
        if (IronsCompat.isLoaded()) {
            IronsCompat.restoreManaSafely(player, amount);
        }
        ci.cancel();
    }
}
