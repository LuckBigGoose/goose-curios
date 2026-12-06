package com.luckgoose.goosecurios.mixin.belatedgift;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Function;

/**
 * 拔刀剑渲染优化模组（a_belated_gift）软依赖兼容：
 * 该模组在 {@code BladeRenderState} 7 参数入口处拦截并取消原版 9 参数 {@code renderOverrided}，
 * 转由 {@code BladeRenderOptimizer.renderEventAware} 直接渲染；此处同步挂入寸鞘·明镜见切的刀身架刀/弹刀矩阵变换。
 */
@Pseudo
@Mixin(targets = "cn.star.a_belated_gift.client.render.BladeRenderOptimizer", remap = false)
public abstract class BelatedGiftBladeRenderMixin {

    @Unique
    private static final ThreadLocal<Deque<Boolean>> GOOSE_CURIOS$PUSHED_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "renderEventAware(Lnet/minecraft/world/item/ItemStack;Lmods/flammpfeil/slashblade/client/renderer/model/obj/WavefrontObject;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILjava/util/function/Function;ZLjava/awt/Color;Lcn/star/a_belated_gift/client/render/StaticMeshBufferCache$ShaderKind;Z)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private static void goose_curios$pushGuardPoseOptimized(ItemStack stack, WavefrontObject model, String target,
                                                            ResourceLocation texture, PoseStack matrixStack,
                                                            MultiBufferSource buffer, int packedLightIn,
                                                            Function<ResourceLocation, RenderType> getRenderType,
                                                            boolean enableEffect, Color col,
                                                            @Coerce Object shaderKind, boolean allowShadowProxy,
                                                            CallbackInfo ci) {
        boolean pushed = IaijutsuPoseController.pushGuardBladeTransformIfActive(stack, target, matrixStack);
        GOOSE_CURIOS$PUSHED_STACK.get().push(pushed);
    }

    @Inject(
            method = "renderEventAware(Lnet/minecraft/world/item/ItemStack;Lmods/flammpfeil/slashblade/client/renderer/model/obj/WavefrontObject;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILjava/util/function/Function;ZLjava/awt/Color;Lcn/star/a_belated_gift/client/render/StaticMeshBufferCache$ShaderKind;Z)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void goose_curios$popGuardPoseOptimized(ItemStack stack, WavefrontObject model, String target,
                                                           ResourceLocation texture, PoseStack matrixStack,
                                                           MultiBufferSource buffer, int packedLightIn,
                                                           Function<ResourceLocation, RenderType> getRenderType,
                                                           boolean enableEffect, Color col,
                                                           @Coerce Object shaderKind, boolean allowShadowProxy,
                                                           CallbackInfo ci) {
        Deque<Boolean> stackFlags = GOOSE_CURIOS$PUSHED_STACK.get();
        if (!stackFlags.isEmpty() && Boolean.TRUE.equals(stackFlags.pop())) {
            IaijutsuPoseController.popGuardBladeTransform(matrixStack);
        }
    }
}
