package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拔刀剑：重锋新版（抽离 {@code LayerSlashBlade} 基类的版本，如 1.9.65+/1.9.67）客户端姿态 Mixin：
 * 在 {@code LayerSlashBlade.render} 与 5 参 {@code setUserPose} 捕获渲染实体与胸腔空间矩阵，
 * 同时覆盖第一人称 {@code BladeFirstPersonRender} 与第三人称刀模（含所有 {@code LayerSlashBlade} 子类与绑定层）。
 */
@Pseudo
@Mixin(targets = "mods.flammpfeil.slashblade.client.renderer.layers.LayerSlashBlade", remap = false)
public abstract class LayerSlashBladeGuardMixin {

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private void goose_curios$beginBladeRender(PoseStack poseStack, MultiBufferSource buffer, int light,
                                               LivingEntity entity, float limbSwing, float limbSwingAmount,
                                               float partialTicks, float ageInTicks,
                                               float netHeadYaw, float headPitch, CallbackInfo ci) {
        IaijutsuPoseController.beginBladeLayerRender(entity, partialTicks);
    }

    @Inject(
            method = "setUserPose(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/entity/LivingEntity;FLmods/flammpfeil/slashblade/capability/slashblade/ISlashBladeState;Lmods/flammpfeil/slashblade/registry/combo/BladePoseSpace;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void goose_curios$captureChestSpace(PoseStack poseStack, LivingEntity entity, float partialTicks,
                                                ISlashBladeState bladeState, @Coerce Object poseSpace,
                                                CallbackInfo ci) {
        IaijutsuPoseController.captureChestSpaceAfterSetUserPose(poseStack);
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void goose_curios$endBladeRender(PoseStack poseStack, MultiBufferSource buffer, int light,
                                             LivingEntity entity, float limbSwing, float limbSwingAmount,
                                             float partialTicks, float ageInTicks,
                                             float netHeadYaw, float headPitch, CallbackInfo ci) {
        IaijutsuPoseController.endBladeLayerRender();
    }
}
