package com.luckgoose.goosecurios.mixin.malum;

import com.luckgoose.goosecurios.compat.malum.UndertakerHooks;
import com.sammy.malum.common.entity.FloatingEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * 战场悬停阶段阻止精魂自动索敌飞向 50 格内最近玩家；一旦玩家进入 2 格解除悬停锁，即完整交还给灵灾原版飞向玩家逻辑。
 */
@Pseudo
@Mixin(value = FloatingEntity.class, remap = false)
public abstract class MalumFloatingEntityMixin {

    @Inject(method = "setOwner", at = @At("HEAD"), cancellable = true)
    private void gooseCurios$preventPrematurePlayerLock(UUID ownerUUID, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (UndertakerHooks.isHoverLockedSpirit(self)) {
            ci.cancel();
        }
    }
}
