package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 邦德的意志实体客户端冻结Mixin
 * 
 * <p>暂停冻结实体的位置和速度插值，完整tick由ClientLevel Mixin暂停。
 * 
 * @author luckgoose
 */
@Mixin(Entity.class)
public abstract class BondWillEntityClientFreezeMixin {
    @Inject(method = "lerpTo", at = @At("HEAD"), cancellable = true)
    private void goose_curios$cancelBondWillFrozenLerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport, CallbackInfo ci) {
        if (ClientBondWillFreezeState.isFrozen((Entity) (Object) this)) {
            ci.cancel();
        }
    }

    @Inject(method = "lerpMotion", at = @At("HEAD"), cancellable = true)
    private void goose_curios$cancelBondWillFrozenLerpMotion(double x, double y, double z, CallbackInfo ci) {
        if (ClientBondWillFreezeState.isFrozen((Entity) (Object) this)) {
            ci.cancel();
        }
    }
}

