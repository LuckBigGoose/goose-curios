package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import com.luckgoose.goosecurios.client.ClientFreezeEntityExt;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 邦德的意志实体客户端冻结Mixin
 * 
 * <p>暂停冻结实体的位置和速度插值，并通过侵入式字段加速每帧冻结快照与锁态帧去重读取。
 * 
 * @author luckgoose
 */
@Mixin(Entity.class)
public abstract class BondWillEntityClientFreezeMixin implements ClientFreezeEntityExt {

    @Unique
    @Nullable
    private Object goose_curios$bondFreezeSnapshot;

    @Unique
    private long goose_curios$bondFreezeLockFrame;

    @Override
    @Nullable
    public Object goose_curios$getFreezeSnapshot() {
        return this.goose_curios$bondFreezeSnapshot;
    }

    @Override
    public void goose_curios$setFreezeSnapshot(@Nullable Object snapshot) {
        this.goose_curios$bondFreezeSnapshot = snapshot;
        if (snapshot == null) {
            this.goose_curios$bondFreezeLockFrame = 0L;
        }
    }

    @Override
    public long goose_curios$getFreezeLockFrame() {
        return this.goose_curios$bondFreezeLockFrame;
    }

    @Override
    public void goose_curios$setFreezeLockFrame(long frameToken) {
        this.goose_curios$bondFreezeLockFrame = frameToken;
    }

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

