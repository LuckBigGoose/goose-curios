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

import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.addBoxes;
import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.rad;

/** 「寰宇星蛆（{@code yuusha:maggot_0}）」8 节链式 3D 模型。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroMaggotModel {

    public static final ResourceLocation TEXTURE = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/cosmic_maggot.png");

    // {parentIdx(-1=root), u, v, bx, by, bz, bw, bh, bd, px, py, pz, restDeg, sign, phaseOff, pWeight, yWeight}
    private static final float[][] SEG_SPECS = {
            {-1,  0,  0, -4.0F, -3.0F, -2.5F, 8, 6, 5, 0, -3.26F, -0.06F,  -4,  1, 0.0F, 0.35F, 0.30F},
            { 0, 28,  0, -3.5F, -2.5F, -3.0F, 7, 5, 4, 0,  0.10F, -1.90F,  40,  1, 0.7F, 0.75F, 0.75F},
            { 1, 26, 12, -3.0F, -2.5F, -3.0F, 6, 5, 4, 0,  0.10F, -2.10F,  54,  1, 1.5F, 0.95F, 0.95F},
            { 2, 24, 24, -2.5F, -2.0F, -3.0F, 5, 4, 4, 0,  0.20F, -1.90F,  46,  1, 2.3F, 1.10F, 1.15F},
            { 0,  0, 12, -3.5F, -2.3F, -1.0F, 7, 5, 5, 0,  0.10F,  1.70F, -44, -1, 0.6F, 0.75F, 0.70F},
            { 4,  0, 24, -3.0F, -2.4F, -1.0F, 6, 5, 5, 0,  0.10F,  3.00F, -40, -1, 1.4F, 0.95F, 0.90F},
            { 5, 44, 24, -2.5F, -1.9F, -1.0F, 5, 4, 4, 0,  0.10F,  3.00F, -42, -1, 2.2F, 1.05F, 1.10F},
            { 6,  0, 36, -2.0F, -1.5F, -0.9F, 4, 3, 3, 0,  0.20F,  2.10F, -24, -1, 3.0F, 1.20F, 1.25F}
    };
    private static final float[] TIP_HEAD = {16, 36, -1.5F, -1.5F, -3.6F, 3, 3, 1};
    private static final float[] TIP_TAIL = {26, 36, -1.0F, -1.0F,  1.7F, 2, 2, 1};
    private static final float[] REST_RAD = new float[SEG_SPECS.length];
    static { for (int i = 0; i < SEG_SPECS.length; i++) REST_RAD[i] = rad(SEG_SPECS[i][12]); }

    private static ModelPart rootPart;
    private static final ModelPart[] SEGS = new ModelPart[SEG_SPECS.length];

    private SkyblockIntroMaggotModel() {}

    private static void ensureBuilt() {
        if (rootPart != null) return;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition mr = mesh.getRoot().addOrReplaceChild("maggot_root", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition[] defs = new PartDefinition[SEG_SPECS.length];
        for (int i = 0; i < SEG_SPECS.length; i++) {
            float[] s = SEG_SPECS[i];
            PartDefinition parent = s[0] < 0 ? mr : defs[(int) s[0]];
            PartPose pose = PartPose.offsetAndRotation(s[9], s[10], s[11], REST_RAD[i], 0, 0);
            float[] main = {s[1], s[2], s[3], s[4], s[5], s[6], s[7], s[8]};
            defs[i] = (i == 3) ? addBoxes(parent, "s" + i, pose, main, TIP_HEAD)
                    : (i == 7 ? addBoxes(parent, "s" + i, pose, main, TIP_TAIL) : addBoxes(parent, "s" + i, pose, main));
        }
        rootPart = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        ModelPart mRoot = rootPart.getChild("maggot_root");
        for (int i = 0; i < SEG_SPECS.length; i++) {
            int p = (int) SEG_SPECS[i][0];
            SEGS[i] = (p < 0 ? mRoot : SEGS[p]).getChild("s" + i);
        }
    }

    public static void renderMaggot(PoseStack ps, MultiBufferSource.BufferSource buffers,
                                    float t, float wriggleIntensity, float curlFactor, float scale, boolean glint) {
        ensureBuilt();
        float curl = Mth.clamp(curlFactor, 0.35F, 1.15F), w = Mth.clamp(wriggleIntensity, 0.0F, 1.35F);
        float phase = t * 22.0F, pAmp = rad(14.0F * w), yAmp = rad(18.0F * w), rAmp = rad(10.0F * w);

        SEGS[0].xRot = REST_RAD[0] * curl + Mth.sin(phase) * pAmp * 0.35F;
        SEGS[0].yRot = Mth.sin(phase * 0.85F) * yAmp * 0.30F;
        SEGS[0].zRot = Mth.cos(phase * 0.90F) * rAmp * 0.45F;
        for (int i = 1; i < SEG_SPECS.length; i++) {
            float[] s = SEG_SPECS[i];
            SEGS[i].xRot = REST_RAD[i] * curl + s[13] * Mth.sin(phase + s[14]) * pAmp * s[15];
            SEGS[i].yRot = s[13] * Mth.sin(phase * 1.05F + s[14] + 0.2F) * yAmp * s[16];
        }

        ps.pushPose();
        try {
            ps.scale(-scale, -scale, scale);
            VertexConsumer vc = glint
                    ? ItemRenderer.getFoilBufferDirect(buffers, RenderType.entityCutoutNoCull(TEXTURE), false, true)
                    : buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            rootPart.render(ps, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            buffers.endBatch();
        } finally {
            ps.popPose();
        }
    }
}
