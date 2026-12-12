package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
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
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 开发者「晃晃（{@code huang_dev}）」Slim Alex 人物模型与成对背负小鞘翅，
 * 对齐 {@code blockbench/skyblock_intro/huang_dev.bbmodel} 与 {@code textures/cutscene/huang_dev.png}（64×80）。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroHuangModel {

    public static final ResourceLocation TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/huang_dev.png");

    private static final float WING_BASE_X_RAD = (float) Math.toRadians(8.0D);
    private static final float WING_BASE_Y_RAD = (float) Math.toRadians(24.0D);
    private static final float WING_BASE_Z_RAD = (float) Math.toRadians(4.0D);

    private static final Vector4f SCRATCH_HAND_POS = new Vector4f();

    private static ModelPart rootPart;
    private static ModelPart huangRoot;
    private static ModelPart body;
    private static ModelPart head;
    private static ModelPart rightArm;
    private static ModelPart leftArm;
    private static ModelPart wingLeft;
    private static ModelPart wingRight;
    private static ModelPart rightLeg;
    private static ModelPart leftLeg;

    private SkyblockIntroHuangModel() {
    }

    private static void ensureBuilt() {
        if (rootPart != null) {
            return;
        }
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // 内外层皮肤微错开深度，避免共面 Z-fighting
        CubeDeformation armInner = new CubeDeformation(-0.02F);
        CubeDeformation rightLegInner = new CubeDeformation(-0.03F);
        CubeDeformation leftLegInner = new CubeDeformation(-0.015F);
        CubeDeformation hatInflate = new CubeDeformation(0.50F);
        CubeDeformation jacketInflate = new CubeDeformation(0.30F);
        CubeDeformation sleeveInflate = new CubeDeformation(0.24F);
        CubeDeformation leftPantsInflate = new CubeDeformation(0.20F);
        CubeDeformation rightPantsInflate = new CubeDeformation(0.16F);

        PartDefinition huangRootDef = root.addOrReplaceChild("huang_root",
                CubeListBuilder.create(), PartPose.ZERO);

        // body 轴心设在腰胯 (0, -12, 0)，与双腿髋关节同高，防止弯腰/拧身脱节
        PartDefinition bodyDef = huangRootDef.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(16, 16).addBox(-4.0F, -12.0F, -2.0F, 8.0F, 12.0F, 4.0F)
                        .texOffs(16, 32).addBox(-4.0F, -12.0F, -2.0F, 8.0F, 12.0F, 4.0F, jacketInflate),
                PartPose.offset(0.0F, -12.0F, 0.0F));

        bodyDef.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F)
                        .texOffs(32, 0).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F, hatInflate),
                PartPose.offset(0.0F, -12.0F, 0.0F));

        bodyDef.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                        .texOffs(40, 16).addBox(-2.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, armInner)
                        .texOffs(40, 32).addBox(-2.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, sleeveInflate),
                PartPose.offset(-5.0F, -10.0F, 0.0F));

        bodyDef.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                        .texOffs(32, 48).addBox(-1.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, armInner)
                        .texOffs(48, 48).addBox(-1.0F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, sleeveInflate),
                PartPose.offset(5.0F, -10.0F, 0.0F));

        bodyDef.addOrReplaceChild("wing_left",
                CubeListBuilder.create()
                        .texOffs(24, 64).addBox(0.0F, -2.0F, 0.0F, 11.0F, 9.0F, 0.0F),
                PartPose.offsetAndRotation(1.4F, -9.0F, 2.4F, WING_BASE_X_RAD, -WING_BASE_Y_RAD, -WING_BASE_Z_RAD));

        bodyDef.addOrReplaceChild("wing_right",
                CubeListBuilder.create()
                        .texOffs(0, 64).addBox(-11.0F, -2.0F, 0.0F, 11.0F, 9.0F, 0.0F),
                PartPose.offsetAndRotation(-1.4F, -9.0F, 2.4F, WING_BASE_X_RAD, WING_BASE_Y_RAD, WING_BASE_Z_RAD));

        huangRootDef.addOrReplaceChild("right_leg",
                CubeListBuilder.create()
                        .texOffs(0, 16).addBox(-2.1F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, rightLegInner)
                        .texOffs(0, 32).addBox(-2.1F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, rightPantsInflate),
                PartPose.offset(-1.9F, -12.0F, 0.0F));

        huangRootDef.addOrReplaceChild("left_leg",
                CubeListBuilder.create()
                        .texOffs(16, 48).addBox(-1.9F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, leftLegInner)
                        .texOffs(0, 48).addBox(-1.9F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F, leftPantsInflate),
                PartPose.offset(1.9F, -12.0F, 0.0F));

        ModelPart built = LayerDefinition.create(mesh, 64, 80).bakeRoot();
        rootPart = built;
        huangRoot = built.getChild("huang_root");
        body = huangRoot.getChild("body");
        head = body.getChild("head");
        rightArm = body.getChild("right_arm");
        leftArm = body.getChild("left_arm");
        wingLeft = body.getChild("wing_left");
        wingRight = body.getChild("wing_right");
        rightLeg = huangRoot.getChild("right_leg");
        leftLeg = huangRoot.getChild("left_leg");
    }

    /**
     * 在第二幕全景舞台渲染晃晃本体与手中所抓星蛆；若 {@code outHandPos} 非空则输出右手手心坐标。
     */
    public static void renderHuangPanoramic(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float t,
            float stageX,
            float stageY,
            float stageZ,
            float baseYawDeg,
            float scale,
            boolean renderHeldMaggot,
            float[] outHandPos
    ) {
        ensureBuilt();

        // 动作节拍：1. 蓄拳砸裂空间 -> 2. 双手掰开裂口 -> 3. 拽出星蛆 -> 4. 高抛给大鹅
        float seetheU = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.PANORAMA_START, SkyblockIntroTimeline.RIFT_PUNCH_WINDUP));
        float punchWindU = SkyblockIntroTimeline.easeInOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_WINDUP, SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.09F));
        float punchStrikeU = SkyblockIntroTimeline.easeOutQuint(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.09F, SkyblockIntroTimeline.RIFT_PUNCH_TIME));
        float ripHookU = SkyblockIntroTimeline.easeInOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START, SkyblockIntroTimeline.RIFT_RIP_START + 0.14F));
        float ripTearU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START + 0.14F, SkyblockIntroTimeline.MAGGOT_GRAB_TIME));
        float yankOutU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_GRAB_TIME, SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.24F));
        float tossPrepU = SkyblockIntroTimeline.easeInOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.24F, SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.06F));
        float tossFlickU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.06F, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.26F));

        float hoverY = (float) Math.sin(t * 3.8F) * 0.045F;
        float ripStrainBack = ripTearU * (1.0F - yankOutU) * 0.075F;
        float punchRecoilX = -punchStrikeU * (1.0F - yankOutU * 0.85F) * 0.14F
                + ripStrainBack
                + punchWindU * (1.0F - punchStrikeU) * 0.09F;
        float strainVib = (t >= SkyblockIntroTimeline.RIFT_RIP_START && t < SkyblockIntroTimeline.RIFT_HEAL_START) ? 0.014F : 0.008F;
        float rageShake = (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME) ? strainVib : 0.0F;
        float sx = stageX + punchRecoilX + (float) Math.sin(t * 72.0F) * rageShake;
        float sy = stageY + hoverY + ripTearU * (1.0F - yankOutU) * 0.03F + tossFlickU * 0.05F;

        // 70% 转向分配给全身胯部，30% 分配给上半身拧腰，保持腰部衔接连续
        float bodyYawDeg;
        float bodyPitchDeg;
        float bodyRollDeg;
        if (t < SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.09F) {
            bodyYawDeg = Mth.lerp(punchWindU, -8.0F, -24.0F);
            bodyPitchDeg = Mth.lerp(punchWindU, 4.0F * seetheU, -7.0F);
            bodyRollDeg = Mth.lerp(punchWindU, 0.0F, 5.0F);
        } else if (t < SkyblockIntroTimeline.RIFT_RIP_START) {
            bodyYawDeg = Mth.lerp(punchStrikeU, -24.0F, 28.0F);
            bodyPitchDeg = Mth.lerp(punchStrikeU, -7.0F, 8.0F);
            bodyRollDeg = Mth.lerp(punchStrikeU, 5.0F, -5.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_GRAB_TIME) {
            bodyYawDeg = Mth.lerp(ripHookU, 28.0F, 34.0F) - ripTearU * 14.0F;
            bodyPitchDeg = Mth.lerp(ripHookU, 8.0F, 3.0F) - ripTearU * 10.0F;
            bodyRollDeg = Mth.lerp(ripTearU, -5.0F, 6.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.24F) {
            bodyYawDeg = Mth.lerp(yankOutU, 20.0F, -10.0F);
            bodyPitchDeg = Mth.lerp(yankOutU, -7.0F, 2.0F);
            bodyRollDeg = Mth.lerp(yankOutU, 6.0F, 0.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.06F) {
            bodyYawDeg = Mth.lerp(tossPrepU, -10.0F, 12.0F);
            bodyPitchDeg = Mth.lerp(tossPrepU, 2.0F, -6.0F);
            bodyRollDeg = Mth.lerp(tossPrepU, 0.0F, 3.0F);
        } else {
            bodyYawDeg = Mth.lerp(tossFlickU, 12.0F, -36.0F);
            bodyPitchDeg = Mth.lerp(tossFlickU, -6.0F, 5.0F);
            bodyRollDeg = Mth.lerp(tossFlickU, 3.0F, -3.0F);
        }

        huangRoot.yRot = (float) Math.toRadians(bodyYawDeg * 0.70F);
        body.yRot = (float) Math.toRadians(bodyYawDeg * 0.30F);
        body.xRot = (float) Math.toRadians(bodyPitchDeg);
        body.zRot = (float) Math.toRadians(bodyRollDeg);

        float headYawDeg = 0.0F;
        if (t < SkyblockIntroTimeline.MAGGOT_GRAB_TIME) {
            headYawDeg = Mth.lerp(punchWindU, -12.0F, 34.0F) - ripTearU * 6.0F;
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME) {
            headYawDeg = Mth.lerp(yankOutU, 28.0F, -10.0F);
        } else {
            headYawDeg = Mth.lerp(tossFlickU, -10.0F, -24.0F);
        }
        head.yRot = (float) Math.toRadians(headYawDeg);
        head.xRot = (float) Math.toRadians(t >= SkyblockIntroTimeline.MAGGOT_TOSS_TIME ? -12.0F * tossFlickU : (4.0F - ripTearU * 10.0F));
        head.zRot = (float) Math.toRadians((float) Math.sin(t * 28.0F) * (ripTearU > 0.05F && yankOutU < 0.8F ? 4.0F : 2.0F) * (1.0F - tossFlickU));

        float rArmX;
        float rArmY = 0.0F;
        float rArmZ;
        if (t < SkyblockIntroTimeline.RIFT_PUNCH_WINDUP) {
            rArmX = Mth.lerp(seetheU, -14.0F, -26.0F) + (float) Math.sin(t * 42.0F) * 4.0F;
            rArmZ = Mth.lerp(seetheU, 8.0F, 18.0F);
        } else if (t < SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.09F) {
            rArmX = Mth.lerp(punchWindU, -26.0F, -52.0F);
            rArmZ = Mth.lerp(punchWindU, 18.0F, -28.0F);
            rArmY = Mth.lerp(punchWindU, 0.0F, -36.0F);
        } else if (t < SkyblockIntroTimeline.RIFT_RIP_START) {
            rArmX = Mth.lerp(punchStrikeU, -52.0F, -18.0F);
            rArmZ = Mth.lerp(punchStrikeU, -28.0F, 92.0F);
            rArmY = Mth.lerp(punchStrikeU, -36.0F, 0.0F);
        } else if (t < SkyblockIntroTimeline.RIFT_RIP_START + 0.14F) {
            rArmX = Mth.lerp(ripHookU, -18.0F, -52.0F);
            rArmZ = Mth.lerp(ripHookU, 92.0F, 72.0F);
            rArmY = Mth.lerp(ripHookU, 0.0F, 16.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_GRAB_TIME) {
            float strain = (float) Math.sin(t * 64.0F) * 3.5F;
            rArmX = Mth.lerp(ripTearU, -52.0F, -26.0F) + strain;
            rArmZ = Mth.lerp(ripTearU, 72.0F, 84.0F) - strain * 0.5F;
            rArmY = Mth.lerp(ripTearU, 16.0F, -8.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.24F) {
            float tugJitter = (float) Math.sin(t * 58.0F) * (1.0F - yankOutU) * 4.5F;
            rArmX = Mth.lerp(yankOutU, -26.0F, -95.0F) + tugJitter;
            rArmZ = Mth.lerp(yankOutU, 84.0F, -6.0F) - tugJitter * 0.6F;
            rArmY = Mth.lerp(yankOutU, -8.0F, -22.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.06F) {
            rArmX = Mth.lerp(tossPrepU, -95.0F, -48.0F);
            rArmZ = Mth.lerp(tossPrepU, -6.0F, 12.0F);
            rArmY = Mth.lerp(tossPrepU, -22.0F, 6.0F);
        } else {
            rArmX = Mth.lerp(tossFlickU, -48.0F, -118.0F);
            rArmZ = Mth.lerp(tossFlickU, 12.0F, -24.0F);
            rArmY = Mth.lerp(tossFlickU, 6.0F, -32.0F);
        }
        rightArm.xRot = (float) Math.toRadians(rArmX);
        rightArm.yRot = (float) Math.toRadians(rArmY);
        rightArm.zRot = (float) Math.toRadians(rArmZ);

        float lArmX;
        float lArmY = 0.0F;
        float lArmZ;
        if (t < SkyblockIntroTimeline.RIFT_RIP_START) {
            lArmX = Mth.lerp(punchStrikeU, -32.0F * punchWindU, 36.0F);
            lArmZ = Mth.lerp(punchStrikeU, -14.0F, -32.0F);
        } else if (t < SkyblockIntroTimeline.RIFT_RIP_START + 0.14F) {
            lArmX = Mth.lerp(ripHookU, 36.0F, -78.0F);
            lArmZ = Mth.lerp(ripHookU, -32.0F, 34.0F);
            lArmY = Mth.lerp(ripHookU, 0.0F, 26.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_GRAB_TIME) {
            lArmX = Mth.lerp(ripTearU, -78.0F, -118.0F);
            lArmZ = Mth.lerp(ripTearU, 34.0F, -36.0F);
            lArmY = Mth.lerp(ripTearU, 26.0F, -14.0F);
        } else if (t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME) {
            lArmX = Mth.lerp(yankOutU, -118.0F, -16.0F);
            lArmZ = Mth.lerp(yankOutU, -36.0F, -20.0F);
            lArmY = Mth.lerp(yankOutU, -14.0F, 0.0F);
        } else {
            lArmX = Mth.lerp(tossFlickU, -16.0F, -22.0F);
            lArmZ = Mth.lerp(tossFlickU, -20.0F, -26.0F);
        }
        leftArm.xRot = (float) Math.toRadians(lArmX);
        leftArm.yRot = (float) Math.toRadians(lArmY);
        leftArm.zRot = (float) Math.toRadians(lArmZ);

        float legIdle = (float) Math.sin(t * 4.2F) * 5.0F;
        float punchStance = punchStrikeU * (1.0F - yankOutU);
        float ripBrace = ripTearU * (1.0F - yankOutU);
        rightLeg.xRot = (float) Math.toRadians(6.0F + legIdle - punchStance * 22.0F + ripBrace * 12.0F + tossFlickU * 14.0F);
        leftLeg.xRot = (float) Math.toRadians(-6.0F - legIdle + punchStance * 24.0F - ripBrace * 10.0F - tossFlickU * 10.0F);
        rightLeg.zRot = (float) Math.toRadians(4.0F + ripBrace * 8.0F);
        leftLeg.zRot = (float) Math.toRadians(-4.0F - ripBrace * 8.0F);

        float wingFlap = (float) Math.sin(t * 14.0F) * (float) Math.toRadians(11.0D);
        float wingSpread = (float) Math.toRadians(18.0D * punchStrikeU * (1.0F - yankOutU * 0.5F) + 14.0D * ripBrace + 10.0D * tossFlickU);
        wingLeft.xRot = WING_BASE_X_RAD;
        wingLeft.yRot = -WING_BASE_Y_RAD + wingFlap - wingSpread * 0.45F;
        wingLeft.zRot = -WING_BASE_Z_RAD - wingSpread * 0.45F;
        wingRight.xRot = WING_BASE_X_RAD;
        wingRight.yRot = WING_BASE_Y_RAD - wingFlap + wingSpread * 0.45F;
        wingRight.zRot = WING_BASE_Z_RAD + wingSpread * 0.45F;

        poseStack.pushPose();
        try {
            poseStack.translate(sx, sy, stageZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(baseYawDeg));
            poseStack.scale(-scale, -scale, scale);

            // 必须用带背面剔除的 entityCutout，防止零厚度双面小鞘翅正反面 Z-fighting
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(TEXTURE));
            rootPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);
            buffers.endBatch();

            if (renderHeldMaggot || outHandPos != null) {
                poseStack.pushPose();
                try {
                    huangRoot.translateAndRotate(poseStack);
                    body.translateAndRotate(poseStack);
                    rightArm.translateAndRotate(poseStack);
                    poseStack.translate(-0.5F / 16.0F, 10.2F / 16.0F, -1.8F / 16.0F);

                    if (outHandPos != null && outHandPos.length >= 3) {
                        Matrix4f handMat = poseStack.last().pose();
                        SCRATCH_HAND_POS.set(0.0F, 0.0F, 0.0F, 1.0F).mul(handMat);
                        outHandPos[0] = SCRATCH_HAND_POS.x();
                        outHandPos[1] = SCRATCH_HAND_POS.y();
                        outHandPos[2] = SCRATCH_HAND_POS.z();
                    }

                    if (renderHeldMaggot) {
                        float inv = 1.0F / scale;
                        poseStack.scale(-inv, -inv, inv);
                        float grabPop = SkyblockIntroTimeline.easeOutCubic(
                                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_GRAB_TIME, SkyblockIntroTimeline.MAGGOT_GRAB_TIME + 0.22F));
                        float magScale = 0.54F * grabPop;
                        if (magScale > 0.02F) {
                            poseStack.mulPose(Axis.YP.rotationDegrees(72.0F + (float) Math.sin(t * 16.0F) * 18.0F));
                            poseStack.mulPose(Axis.ZP.rotationDegrees(-24.0F + (float) Math.cos(t * 20.0F) * 16.0F));
                            SkyblockIntroMaggotModel.renderMaggot(
                                    poseStack, buffers, t, 1.05F, 0.86F, magScale, true);
                        }
                    }
                } finally {
                    poseStack.popPose();
                }
            }
        } finally {
            poseStack.popPose();
        }
    }
}
