package com.luckgoose.goosecurios.mixin.client;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 寸鞘·明镜见切第三人称手臂位姿 Mixin：
 * 在渲染玩家人形模型前注入横刀架势与弹刀外挑的手臂和衣袖骨骼旋转。
 */
@Mixin(LivingEntityRenderer.class)
public abstract class IaijutsuThirdPersonPoseMixin<T extends LivingEntity, M extends EntityModel<T>> {

    @Shadow
    protected M model;

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"
            ),
            require = 0
    )
    private void goose_curios$applyThirdPersonGuardPose(T entity, float entityYaw, float partialTicks,
                                                        PoseStack poseStack, MultiBufferSource buffer,
                                                        int packedLight, CallbackInfo ci) {
        if (this.model instanceof HumanoidModel<?> humanoidModel) {
            IaijutsuPoseController.applyThirdPersonArmPose(humanoidModel, entity);
        }
    }
}
