package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 玩家面部 3D 戏剧脸谱渲染层：佩戴千面戏谱时自动戴上对应脸谱，切换战斗流派时实时变脸。
 */
@OnlyIn(Dist.CLIENT)
public class PlaybookMaskHeadLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    private static final float BASE_SCALE = 0.625F;
    private static final float FACE_Z_OFFSET = -0.07F;

    public PlaybookMaskHeadLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack,
                       MultiBufferSource bufferSource,
                       int packedLight,
                       AbstractClientPlayer player,
                       float limbSwing,
                       float limbSwingAmount,
                       float partialTick,
                       float ageInTicks,
                       float netHeadYaw,
                       float headPitch) {
        if (!PlaybookMaskTransformClient.hasAnyState()
                || PlaybookOculusCompat.isShadowPass()
                || !this.getParentModel().head.visible
                || BondWillCloakRenderState.shouldCloak(player)) {
            return;
        }
        PlaybookMaskTransformClient.MaskRenderSample sample =
                PlaybookMaskTransformClient.resolveHeadMask(player.getUUID(), System.currentTimeMillis());
        if (sample == null || sample.alpha() <= 0.01F) {
            return;
        }
        renderMaskOnHeadPart(poseStack, this.getParentModel().head, bufferSource, packedLight,
                sample.styleOrdinal(), 1.0F, 1.0F, 1.0F, sample.alpha(), sample.popScale());
    }

    public static void renderMaskOnHeadPart(PoseStack poseStack,
                                            ModelPart headPart,
                                            MultiBufferSource bufferSource,
                                            int packedLight,
                                            int styleOrdinal,
                                            float r,
                                            float g,
                                            float b,
                                            float alpha,
                                            float popScale) {
        if (alpha <= 0.01F) {
            return;
        }
        BakedModel model = PlaybookMaskModels.getBakedModel(styleOrdinal);
        if (model == null) {
            return;
        }
        poseStack.pushPose();
        headPart.translateAndRotate(poseStack);
        poseStack.translate(0.0F, -0.25F, FACE_Z_OFFSET);
        float s = BASE_SCALE * popScale;
        poseStack.scale(-s, -s, s);

        boolean needsWrap = alpha < 0.99F || r < 0.99F || g < 0.99F || b < 0.99F;
        MultiBufferSource effectiveBufs = needsWrap
                ? new MaskTranslucentBufferSource(bufferSource, r, g, b, alpha)
                : bufferSource;
        try {
            Minecraft.getInstance().getItemRenderer().render(
                    PlaybookMaskTransformClient.dummyStack(),
                    ItemDisplayContext.NONE,
                    false,
                    poseStack,
                    effectiveBufs,
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    model
            );
        } finally {
            poseStack.popPose();
        }
    }

    private record MaskTranslucentBufferSource(MultiBufferSource delegate, float r, float g, float b, float alpha)
            implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType requested) {
            VertexConsumer inner = delegate.getBuffer(Sheets.translucentCullBlockSheet());
            return new MaskAlphaVertexConsumer(inner, r, g, b, alpha);
        }
    }

    private record MaskAlphaVertexConsumer(VertexConsumer delegate, float rMul, float gMul, float bMul, float alpha)
            implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            delegate.color(
                    Mth.clamp(Math.round(r * rMul), 0, 255),
                    Mth.clamp(Math.round(g * gMul), 0, 255),
                    Mth.clamp(Math.round(b * bMul), 0, 255),
                    Mth.clamp(Math.round(a * alpha), 0, 255)
            );
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            delegate.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            delegate.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            delegate.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            delegate.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            delegate.defaultColor(
                    Mth.clamp(Math.round(r * rMul), 0, 255),
                    Mth.clamp(Math.round(g * gMul), 0, 255),
                    Mth.clamp(Math.round(b * bMul), 0, 255),
                    Mth.clamp(Math.round(a * alpha), 0, 255)
            );
        }

        @Override
        public void unsetDefaultColor() {
            delegate.unsetDefaultColor();
        }
    }
}
