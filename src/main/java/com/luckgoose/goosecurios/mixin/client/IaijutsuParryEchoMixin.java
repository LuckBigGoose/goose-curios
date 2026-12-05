package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuParryEchoRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 寸鞘·明镜见切被弹反目标「白影放大再缩小」实体模型残影渲染钩子。
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class IaijutsuParryEchoMixin {

    @Inject(method = "render", at = @At("TAIL"))
    private <E extends Entity> void goose_curios$renderParryTargetWhiteEcho(
            E entity, double x, double y, double z, float rotationYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        IaijutsuParryEchoRenderer.renderEchoIfActive(
                (EntityRenderDispatcher) (Object) this,
                entity, x, y, z, rotationYaw, partialTick, poseStack, buffer
        );
    }
}
