package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector4f;

import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.addBoxes;
import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.rad;
import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;

/** 开发者「晃晃（{@code huang_dev}）」Slim Alex 人物模型与成对背负小鞘翅。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroHuangModel {

    public static final ResourceLocation TEXTURE = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/huang_dev.png");
    private static final float WING_X = rad(8), WING_Y = rad(24), WING_Z = rad(4);
    private static final Vector4f SCRATCH_HAND = new Vector4f();

    private static ModelPart rootPart, huangRoot, body, head, rightArm, leftArm, wingLeft, wingRight, rightLeg, leftLeg;

    private SkyblockIntroHuangModel() {}

    private static void ensureBuilt() {
        if (rootPart != null) return;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition hr = mesh.getRoot().addOrReplaceChild("huang_root", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition bd = addBoxes(hr, "body", PartPose.offset(0, -12, 0),
                new float[]{16, 16, -4, -12, -2, 8, 12, 4}, new float[]{16, 32, -4, -12, -2, 8, 12, 4, 0.30F});
        addBoxes(bd, "head", PartPose.offset(0, -12, 0),
                new float[]{0, 0, -4, -8, -4, 8, 8, 8}, new float[]{32, 0, -4, -8, -4, 8, 8, 8, 0.50F});
        addBoxes(bd, "right_arm", PartPose.offset(-5, -10, 0),
                new float[]{40, 16, -2, -2, -2, 3, 12, 4, -0.02F}, new float[]{40, 32, -2, -2, -2, 3, 12, 4, 0.24F});
        addBoxes(bd, "left_arm", PartPose.offset(5, -10, 0),
                new float[]{32, 48, -1, -2, -2, 3, 12, 4, -0.02F}, new float[]{48, 48, -1, -2, -2, 3, 12, 4, 0.24F});
        addBoxes(bd, "wing_left", PartPose.offsetAndRotation(1.4F, -9, 2.4F, WING_X, -WING_Y, -WING_Z),
                new float[]{24, 64, 0, -2, 0, 11, 9, 0});
        addBoxes(bd, "wing_right", PartPose.offsetAndRotation(-1.4F, -9, 2.4F, WING_X, WING_Y, WING_Z),
                new float[]{0, 64, -11, -2, 0, 11, 9, 0});
        addBoxes(hr, "right_leg", PartPose.offset(-1.9F, -12, 0),
                new float[]{0, 16, -2.1F, 0, -2, 4, 12, 4, -0.03F}, new float[]{0, 32, -2.1F, 0, -2, 4, 12, 4, 0.16F});
        addBoxes(hr, "left_leg", PartPose.offset(1.9F, -12, 0),
                new float[]{16, 48, -1.9F, 0, -2, 4, 12, 4, -0.015F}, new float[]{0, 48, -1.9F, 0, -2, 4, 12, 4, 0.20F});

        rootPart = LayerDefinition.create(mesh, 64, 80).bakeRoot();
        huangRoot = rootPart.getChild("huang_root");
        body = huangRoot.getChild("body"); head = body.getChild("head");
        rightArm = body.getChild("right_arm"); leftArm = body.getChild("left_arm");
        wingLeft = body.getChild("wing_left"); wingRight = body.getChild("wing_right");
        rightLeg = huangRoot.getChild("right_leg"); leftLeg = huangRoot.getChild("left_leg");
    }

    /** 渲染第二幕晃晃本体；若 {@code outHandPos} 非空则输出右手手心坐标。 */
    public static void renderHuangPanoramic(PoseStack ps, MultiBufferSource.BufferSource buffers, float t,
                                            float stageX, float stageY, float stageZ, float baseYawDeg, float scale,
                                            float[] outHandPos) {
        ensureBuilt();
        float seetheU = smoothstep(span(t, PANORAMA_START, RIFT_PUNCH_WINDUP));
        float pWindU = easeInOutCubic(span(t, RIFT_PUNCH_WINDUP, RIFT_PUNCH_TIME - 0.09F));
        float pStrikeU = easeOutQuint(span(t, RIFT_PUNCH_TIME - 0.09F, RIFT_PUNCH_TIME));
        float rHookU = easeInOutCubic(span(t, RIFT_RIP_START, RIFT_RIP_START + 0.14F));
        float rTearU = easeOutCubic(span(t, RIFT_RIP_START + 0.14F, MAGGOT_GRAB_TIME));
        float yankU = easeOutCubic(span(t, MAGGOT_GRAB_TIME, MAGGOT_TOSS_TIME - 0.24F));
        float tPrepU = easeInOutCubic(span(t, MAGGOT_TOSS_TIME - 0.24F, MAGGOT_TOSS_TIME - 0.06F));
        float tFlickU = easeOutCubic(span(t, MAGGOT_TOSS_TIME - 0.06F, MAGGOT_TOSS_TIME + 0.26F));

        float ripBrace = rTearU * (1.0F - yankU);
        float rageShake = (t < MAGGOT_TOSS_TIME) ? ((t >= RIFT_RIP_START && t < RIFT_HEAL_START) ? 0.014F : 0.008F) : 0.0F;
        float sx = stageX - pStrikeU * (1.0F - yankU * 0.85F) * 0.14F + ripBrace * 0.075F + pWindU * (1.0F - pStrikeU) * 0.09F + (float) Math.sin(t * 72.0F) * rageShake;
        float sy = stageY + (float) Math.sin(t * 3.8F) * 0.045F + ripBrace * 0.03F + tFlickU * 0.05F;

        float bYaw, bPitch, bRoll;
        if (t < RIFT_PUNCH_TIME - 0.09F) { bYaw = Mth.lerp(pWindU, -8, -24); bPitch = Mth.lerp(pWindU, 4 * seetheU, -7); bRoll = Mth.lerp(pWindU, 0, 5); }
        else if (t < RIFT_RIP_START) { bYaw = Mth.lerp(pStrikeU, -24, 28); bPitch = Mth.lerp(pStrikeU, -7, 8); bRoll = Mth.lerp(pStrikeU, 5, -5); }
        else if (t < MAGGOT_GRAB_TIME) { bYaw = Mth.lerp(rHookU, 28, 34) - rTearU * 14; bPitch = Mth.lerp(rHookU, 8, 3) - rTearU * 10; bRoll = Mth.lerp(rTearU, -5, 6); }
        else if (t < MAGGOT_TOSS_TIME - 0.24F) { bYaw = Mth.lerp(yankU, 20, -10); bPitch = Mth.lerp(yankU, -7, 2); bRoll = Mth.lerp(yankU, 6, 0); }
        else if (t < MAGGOT_TOSS_TIME - 0.06F) { bYaw = Mth.lerp(tPrepU, -10, 12); bPitch = Mth.lerp(tPrepU, 2, -6); bRoll = Mth.lerp(tPrepU, 0, 3); }
        else { bYaw = Mth.lerp(tFlickU, 12, -36); bPitch = Mth.lerp(tFlickU, -6, 5); bRoll = Mth.lerp(tFlickU, 3, -3); }
        huangRoot.yRot = rad(bYaw * 0.70F); body.yRot = rad(bYaw * 0.30F); body.xRot = rad(bPitch); body.zRot = rad(bRoll);

        head.yRot = rad(t < MAGGOT_GRAB_TIME ? Mth.lerp(pWindU, -12, 34) - rTearU * 6 : (t < MAGGOT_TOSS_TIME ? Mth.lerp(yankU, 28, -10) : Mth.lerp(tFlickU, -10, -24)));
        head.xRot = rad(t >= MAGGOT_TOSS_TIME ? -12 * tFlickU : (4 - rTearU * 10));
        head.zRot = rad((float) Math.sin(t * 28.0F) * (rTearU > 0.05F && yankU < 0.8F ? 4 : 2) * (1 - tFlickU));

        float rX, rY = 0, rZ;
        if (t < RIFT_PUNCH_WINDUP) { rX = Mth.lerp(seetheU, -14, -26) + (float) Math.sin(t * 42) * 4; rZ = Mth.lerp(seetheU, 8, 18); }
        else if (t < RIFT_PUNCH_TIME - 0.09F) { rX = Mth.lerp(pWindU, -26, -52); rZ = Mth.lerp(pWindU, 18, -28); rY = Mth.lerp(pWindU, 0, -36); }
        else if (t < RIFT_RIP_START) { rX = Mth.lerp(pStrikeU, -52, -18); rZ = Mth.lerp(pStrikeU, -28, 92); rY = Mth.lerp(pStrikeU, -36, 0); }
        else if (t < RIFT_RIP_START + 0.14F) { rX = Mth.lerp(rHookU, -18, -52); rZ = Mth.lerp(rHookU, 92, 72); rY = Mth.lerp(rHookU, 0, 16); }
        else if (t < MAGGOT_GRAB_TIME) { float st = (float) Math.sin(t * 64) * 3.5F; rX = Mth.lerp(rTearU, -52, -26) + st; rZ = Mth.lerp(rTearU, 72, 84) - st * 0.5F; rY = Mth.lerp(rTearU, 16, -8); }
        else if (t < MAGGOT_TOSS_TIME - 0.24F) { float tj = (float) Math.sin(t * 58) * (1 - yankU) * 4.5F; rX = Mth.lerp(yankU, -26, -95) + tj; rZ = Mth.lerp(yankU, 84, -6) - tj * 0.6F; rY = Mth.lerp(yankU, -8, -22); }
        else if (t < MAGGOT_TOSS_TIME - 0.06F) { rX = Mth.lerp(tPrepU, -95, -48); rZ = Mth.lerp(tPrepU, -6, 12); rY = Mth.lerp(tPrepU, -22, 6); }
        else { rX = Mth.lerp(tFlickU, -48, -118); rZ = Mth.lerp(tFlickU, 12, -24); rY = Mth.lerp(tFlickU, 6, -32); }
        rightArm.xRot = rad(rX); rightArm.yRot = rad(rY); rightArm.zRot = rad(rZ);

        float lX, lY = 0, lZ;
        if (t < RIFT_RIP_START) { lX = Mth.lerp(pStrikeU, -32 * pWindU, 36); lZ = Mth.lerp(pStrikeU, -14, -32); }
        else if (t < RIFT_RIP_START + 0.14F) { lX = Mth.lerp(rHookU, 36, -78); lZ = Mth.lerp(rHookU, -32, 34); lY = Mth.lerp(rHookU, 0, 26); }
        else if (t < MAGGOT_GRAB_TIME) { lX = Mth.lerp(rTearU, -78, -118); lZ = Mth.lerp(rTearU, 34, -36); lY = Mth.lerp(rTearU, 26, -14); }
        else if (t < MAGGOT_TOSS_TIME) { lX = Mth.lerp(yankU, -118, -16); lZ = Mth.lerp(yankU, -36, -20); lY = Mth.lerp(yankU, -14, 0); }
        else { lX = Mth.lerp(tFlickU, -16, -22); lZ = Mth.lerp(tFlickU, -20, -26); }
        leftArm.xRot = rad(lX); leftArm.yRot = rad(lY); leftArm.zRot = rad(lZ);

        float legIdle = (float) Math.sin(t * 4.2F) * 5.0F, pStance = pStrikeU * (1.0F - yankU);
        rightLeg.xRot = rad(6 + legIdle - pStance * 22 + ripBrace * 12 + tFlickU * 14);
        leftLeg.xRot = rad(-6 - legIdle + pStance * 24 - ripBrace * 10 - tFlickU * 10);
        rightLeg.zRot = rad(4 + ripBrace * 8); leftLeg.zRot = -rightLeg.zRot;

        float wFlap = (float) Math.sin(t * 14.0F) * rad(11);
        float wSpread = rad(18 * pStrikeU * (1 - yankU * 0.5F) + 14 * ripBrace + 10 * tFlickU);
        wingLeft.xRot = wingRight.xRot = WING_X;
        wingLeft.yRot = -WING_Y + wFlap - wSpread * 0.45F; wingLeft.zRot = -WING_Z - wSpread * 0.45F;
        wingRight.yRot = WING_Y - wFlap + wSpread * 0.45F; wingRight.zRot = WING_Z + wSpread * 0.45F;

        ps.pushPose();
        try {
            ps.translate(sx, sy, stageZ);
            ps.mulPose(Axis.YP.rotationDegrees(baseYawDeg));
            ps.scale(-scale, -scale, scale);
            rootPart.render(ps, buffers.getBuffer(RenderType.entityCutout(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            buffers.endBatch();

            if (outHandPos != null && outHandPos.length >= 3) {
                ps.pushPose();
                huangRoot.translateAndRotate(ps);
                body.translateAndRotate(ps);
                rightArm.translateAndRotate(ps);
                ps.translate(-0.5F / 16.0F, 10.2F / 16.0F, -1.8F / 16.0F);
                SCRATCH_HAND.set(0, 0, 0, 1).mul(ps.last().pose());
                outHandPos[0] = SCRATCH_HAND.x(); outHandPos[1] = SCRATCH_HAND.y(); outHandPos[2] = SCRATCH_HAND.z();
                ps.popPose();
            }
        } finally {
            ps.popPose();
        }
    }
}
