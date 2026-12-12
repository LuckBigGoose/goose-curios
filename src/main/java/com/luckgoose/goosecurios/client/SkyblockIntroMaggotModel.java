package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 「寰宇星蛆（{@code yuusha:maggot_0}）」8 节链式 3D 模型，
 * 对齐 {@code blockbench/skyblock_intro/cosmic_maggot.bbmodel} 与 {@code textures/cutscene/cosmic_maggot.png}（64×64）。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroMaggotModel {

    public static final ResourceLocation TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/cosmic_maggot.png");

    // Rest-pose X rotations in MC ModelPart (Y-down) coordinates (= -rotX_bb)
    private static final float REST_SEG4_X = (float) Math.toRadians(-4.0D);
    private static final float REST_SEG3_X = (float) Math.toRadians(40.0D);
    private static final float REST_SEG2_X = (float) Math.toRadians(54.0D);
    private static final float REST_SEG1_X = (float) Math.toRadians(46.0D);
    private static final float REST_SEG5_X = (float) Math.toRadians(-44.0D);
    private static final float REST_SEG6_X = (float) Math.toRadians(-40.0D);
    private static final float REST_SEG7_X = (float) Math.toRadians(-42.0D);
    private static final float REST_SEG8_X = (float) Math.toRadians(-24.0D);

    private static ModelPart rootPart;
    private static ModelPart seg4Mid;
    private static ModelPart seg3Cyan;
    private static ModelPart seg2Blue;
    private static ModelPart seg1Head;
    private static ModelPart seg5Gold;
    private static ModelPart seg6Orange;
    private static ModelPart seg7Coral;
    private static ModelPart seg8Tail;

    private SkyblockIntroMaggotModel() {
    }

    private static void ensureBuilt() {
        if (rootPart != null) {
            return;
        }
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Center root at BB (0, 6.0, 0) so mid-air rotation pivots around visual center
        PartDefinition maggotRoot = root.addOrReplaceChild("maggot_root",
                CubeListBuilder.create(), PartPose.ZERO);

        PartDefinition seg4Def = maggotRoot.addOrReplaceChild("seg4_mid",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -3.0F, -2.5F, 8.0F, 6.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, -3.26F, -0.06F, REST_SEG4_X, 0.0F, 0.0F));

        // Headward chain (-Z)
        PartDefinition seg3Def = seg4Def.addOrReplaceChild("seg3_cyan",
                CubeListBuilder.create()
                        .texOffs(28, 0).addBox(-3.5F, -2.5F, -3.0F, 7.0F, 5.0F, 4.0F),
                PartPose.offsetAndRotation(0.0F, 0.10F, -1.90F, REST_SEG3_X, 0.0F, 0.0F));

        PartDefinition seg2Def = seg3Def.addOrReplaceChild("seg2_blue",
                CubeListBuilder.create()
                        .texOffs(26, 12).addBox(-3.0F, -2.5F, -3.0F, 6.0F, 5.0F, 4.0F),
                PartPose.offsetAndRotation(0.0F, 0.10F, -2.10F, REST_SEG2_X, 0.0F, 0.0F));

        seg2Def.addOrReplaceChild("seg1_head",
                CubeListBuilder.create()
                        .texOffs(24, 24).addBox(-2.5F, -2.0F, -3.0F, 5.0F, 4.0F, 4.0F)
                        .texOffs(16, 36).addBox(-1.5F, -1.5F, -3.6F, 3.0F, 3.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 0.20F, -1.90F, REST_SEG1_X, 0.0F, 0.0F));

        // Tailward chain (+Z)
        PartDefinition seg5Def = seg4Def.addOrReplaceChild("seg5_gold",
                CubeListBuilder.create()
                        .texOffs(0, 12).addBox(-3.5F, -2.3F, -1.0F, 7.0F, 5.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, 0.10F, 1.70F, REST_SEG5_X, 0.0F, 0.0F));

        PartDefinition seg6Def = seg5Def.addOrReplaceChild("seg6_orange",
                CubeListBuilder.create()
                        .texOffs(0, 24).addBox(-3.0F, -2.4F, -1.0F, 6.0F, 5.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, 0.10F, 3.00F, REST_SEG6_X, 0.0F, 0.0F));

        PartDefinition seg7Def = seg6Def.addOrReplaceChild("seg7_coral",
                CubeListBuilder.create()
                        .texOffs(44, 24).addBox(-2.5F, -1.9F, -1.0F, 5.0F, 4.0F, 4.0F),
                PartPose.offsetAndRotation(0.0F, 0.10F, 3.00F, REST_SEG7_X, 0.0F, 0.0F));

        seg7Def.addOrReplaceChild("seg8_tail",
                CubeListBuilder.create()
                        .texOffs(0, 36).addBox(-2.0F, -1.5F, -0.9F, 4.0F, 3.0F, 3.0F)
                        .texOffs(26, 36).addBox(-1.0F, -1.0F, 1.7F, 2.0F, 2.0F, 1.0F),
                PartPose.offsetAndRotation(0.0F, 0.20F, 2.10F, REST_SEG8_X, 0.0F, 0.0F));

        ModelPart built = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        rootPart = built;
        ModelPart mr = built.getChild("maggot_root");
        seg4Mid = mr.getChild("seg4_mid");
        seg3Cyan = seg4Mid.getChild("seg3_cyan");
        seg2Blue = seg3Cyan.getChild("seg2_blue");
        seg1Head = seg2Blue.getChild("seg1_head");
        seg5Gold = seg4Mid.getChild("seg5_gold");
        seg6Orange = seg5Gold.getChild("seg6_orange");
        seg7Coral = seg6Orange.getChild("seg7_coral");
        seg8Tail = seg7Coral.getChild("seg8_tail");
    }

    /** 按给定卷曲度与扭动强度渲染 3D 寰宇星蛆。 */
    public static void renderMaggot(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float timeSec,
            float wriggleIntensity,
            float curlFactor,
            float scale,
            boolean glint
    ) {
        ensureBuilt();

        float curl = Mth.clamp(curlFactor, 0.35F, 1.15F);
        float w = Mth.clamp(wriggleIntensity, 0.0F, 1.35F);
        float phase = timeSec * 22.0F;

        float pitchAmp = (float) Math.toRadians(14.0D * w);
        float yawAmp = (float) Math.toRadians(18.0D * w);
        float rollAmp = (float) Math.toRadians(10.0D * w);

        seg4Mid.xRot = REST_SEG4_X * curl + Mth.sin(phase) * pitchAmp * 0.35F;
        seg4Mid.yRot = Mth.sin(phase * 0.85F) * yawAmp * 0.30F;
        seg4Mid.zRot = Mth.cos(phase * 0.90F) * rollAmp * 0.45F;

        seg3Cyan.xRot = REST_SEG3_X * curl + Mth.sin(phase + 0.7F) * pitchAmp * 0.75F;
        seg3Cyan.yRot = Mth.sin(phase * 1.05F + 0.9F) * yawAmp * 0.75F;
        seg2Blue.xRot = REST_SEG2_X * curl + Mth.sin(phase + 1.5F) * pitchAmp * 0.95F;
        seg2Blue.yRot = Mth.sin(phase * 1.05F + 1.7F) * yawAmp * 0.95F;
        seg1Head.xRot = REST_SEG1_X * curl + Mth.sin(phase + 2.3F) * pitchAmp * 1.10F;
        seg1Head.yRot = Mth.sin(phase * 1.05F + 2.5F) * yawAmp * 1.15F;

        seg5Gold.xRot = REST_SEG5_X * curl - Mth.sin(phase + 0.6F) * pitchAmp * 0.75F;
        seg5Gold.yRot = -Mth.sin(phase * 1.05F + 0.8F) * yawAmp * 0.70F;
        seg6Orange.xRot = REST_SEG6_X * curl - Mth.sin(phase + 1.4F) * pitchAmp * 0.95F;
        seg6Orange.yRot = -Mth.sin(phase * 1.05F + 1.6F) * yawAmp * 0.90F;
        seg7Coral.xRot = REST_SEG7_X * curl - Mth.sin(phase + 2.2F) * pitchAmp * 1.05F;
        seg7Coral.yRot = -Mth.sin(phase * 1.05F + 2.4F) * yawAmp * 1.10F;
        seg8Tail.xRot = REST_SEG8_X * curl - Mth.sin(phase + 3.0F) * pitchAmp * 1.20F;
        seg8Tail.yRot = -Mth.sin(phase * 1.05F + 3.2F) * yawAmp * 1.25F;

        poseStack.pushPose();
        try {
            poseStack.scale(-scale, -scale, scale);
            VertexConsumer vc = glint
                    ? ItemRenderer.getFoilBufferDirect(buffers, RenderType.entityCutoutNoCull(TEXTURE), false, true)
                    : buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            rootPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);
            buffers.endBatch();
        } finally {
            poseStack.popPose();
        }
    }
}
