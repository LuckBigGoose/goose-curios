package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.SkyblockIntroClientController;
import com.luckgoose.goosecurios.client.SkyblockIntroTimeline;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 第三幕“晨光淡出切入真实空岛”阶段的实景俯冲相机接管：
 * 从空岛高空平滑弧线俯冲至玩家第一人称眼睛，距离较远时开启 detached 使玩家自身模型立于岛上可见。
 */
@Mixin(Camera.class)
public abstract class SkyblockIntroCameraMixin {

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("TAIL"))
    private void goose_curios$applySkyblockIntroCameraDive(
            BlockGetter level,
            Entity entity,
            boolean detachedIn,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci
    ) {
        SkyblockIntroTimeline.CameraDivePose pose = SkyblockIntroClientController.sampleLiveCameraDive(partialTick);
        if (pose == null) {
            return;
        }
        this.detached = pose.detached();
        this.setRotation(pose.yaw(), pose.pitch());
        this.setPosition(pose.x(), pose.y(), pose.z());
    }
}
