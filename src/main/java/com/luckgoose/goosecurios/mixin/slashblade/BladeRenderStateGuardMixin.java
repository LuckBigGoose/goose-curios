package com.luckgoose.goosecurios.mixin.slashblade;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Function;

/**
 * 拔刀剑软依赖刀身变换 Mixin：
 * 仅对 {@code blade*} 网格组应用弹簧拔刀横架与弹刀回震插值，使 {@code sheath*} 刀鞘稳固留在左腰不动。
 */
@Mixin(value = BladeRenderState.class, remap = false)
public abstract class BladeRenderStateGuardMixin {

    @Unique
    private static final ThreadLocal<Deque<Boolean>> GOOSE_CURIOS$PUSHED_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "renderOverrided(Lnet/minecraft/world/item/ItemStack;Lmods/flammpfeil/slashblade/client/renderer/model/obj/WavefrontObject;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILjava/util/function/Function;Z)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private static void goose_curios$pushGuardPose(ItemStack stack, WavefrontObject model, String target,
                                                   ResourceLocation texture, PoseStack matrixStack,
                                                   MultiBufferSource buffer, int packedLightIn,
                                                   Function<ResourceLocation, RenderType> getRenderType,
                                                   boolean enableEffect, CallbackInfo ci) {
        boolean pushed = IaijutsuPoseController.pushGuardBladeTransformIfActive(stack, target, matrixStack);
        GOOSE_CURIOS$PUSHED_STACK.get().push(pushed);
    }

    @Inject(
            method = "renderOverrided(Lnet/minecraft/world/item/ItemStack;Lmods/flammpfeil/slashblade/client/renderer/model/obj/WavefrontObject;Ljava/lang/String;Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILjava/util/function/Function;Z)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void goose_curios$popGuardPose(ItemStack stack, WavefrontObject model, String target,
                                                  ResourceLocation texture, PoseStack matrixStack,
                                                  MultiBufferSource buffer, int packedLightIn,
                                                  Function<ResourceLocation, RenderType> getRenderType,
                                                  boolean enableEffect, CallbackInfo ci) {
        Deque<Boolean> stackFlags = GOOSE_CURIOS$PUSHED_STACK.get();
        if (!stackFlags.isEmpty() && Boolean.TRUE.equals(stackFlags.pop())) {
            IaijutsuPoseController.popGuardBladeTransform(matrixStack);
        }
    }
}
