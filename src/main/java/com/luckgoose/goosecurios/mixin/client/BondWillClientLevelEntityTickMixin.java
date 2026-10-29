package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pause the whole entity tick, including subclass AI, movement and passenger updates. */
@Mixin(ClientLevel.class)
public abstract class BondWillClientLevelEntityTickMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void goose_curios$freezeEntity(Entity entity, CallbackInfo ci) {
        freeze(entity, ci);
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void goose_curios$freezePassenger(Entity vehicle, Entity passenger, CallbackInfo ci) {
        freeze(passenger, ci);
    }

    @Unique
    private static void freeze(Entity entity, CallbackInfo ci) {
        var snapshot = ClientBondWillFreezeState.snapshot(entity);
        if (snapshot != null && entity.isAlive()) {
            snapshot.lockEntity(entity);
            ci.cancel();
        }
    }
}
