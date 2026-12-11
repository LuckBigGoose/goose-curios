package com.luckgoose.goosecurios.mixin.bondwill;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 邦德的意志服务端世界实体 tick Mixin（带 O(1) 活跃维度门控）。 */
@Mixin(ServerLevel.class)
public abstract class BondWillServerLevelEntityTickMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void goose_curios$cancelBondWillFrozenEntityTick(Entity entity, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (BondWillTimeStopManager.hasFrozenInDimension(self.dimension())
                && BondWillTimeStopManager.shouldCancelEntityTick(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void goose_curios$cancelBondWillFrozenPassengerTick(Entity vehicle, Entity passenger, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (BondWillTimeStopManager.hasFrozenInDimension(self.dimension())
                && BondWillTimeStopManager.shouldCancelEntityTick(passenger)) {
            ci.cancel();
        }
    }
}
