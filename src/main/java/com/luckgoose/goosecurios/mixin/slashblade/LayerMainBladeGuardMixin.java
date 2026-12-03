package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.layers.LayerMainBlade;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拔刀剑软依赖客户端姿态 Mixin（仅在安装 slashblade 时由 GooseCuriosMixinPlugin 启用）：
 * 捕获 LayerMainBlade 当前渲染实体与胸腔空间矩阵，同时覆盖第一人称 BladeFirstPersonRender 与第三人称刀模。
 */
@Mixin(value = LayerMainBlade.class, remap = false)
public abstract class LayerMainBladeGuardMixin<T extends LivingEntity, M extends EntityModel<T>> {

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void goose_curios$beginBladeRender(PoseStack poseStack, MultiBufferSource buffer, int light,
                                               T entity, float limbSwing, float limbSwingAmount,
                                               float partialTicks, float ageInTicks,
                                               float netHeadYaw, float headPitch, CallbackInfo ci) {
        IaijutsuPoseController.beginBladeLayerRender(entity, partialTicks);
    }

    @Inject(
            method = "setUserPose(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/LivingEntity;F)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void goose_curios$captureChestSpace(PoseStack poseStack, T entity, float partialTicks, CallbackInfo ci) {
        IaijutsuPoseController.captureChestSpaceAfterSetUserPose(poseStack);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void goose_curios$endBladeRender(PoseStack poseStack, MultiBufferSource buffer, int light,
                                             T entity, float limbSwing, float limbSwingAmount,
                                             float partialTicks, float ageInTicks,
                                             float netHeadYaw, float headPitch, CallbackInfo ci) {
        IaijutsuPoseController.endBladeLayerRender();
    }
}
