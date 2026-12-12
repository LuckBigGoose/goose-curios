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

/**
 * 「幸运的大鹅（LuckGoose）」3D 模型与第一幕突袭拍书、第二幕回旋飞踢动画控制器，
 * 对齐 {@code blockbench/skyblock_intro/luck_goose.bbmodel} 与 {@code textures/cutscene/luck_goose.png}（128×128）。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroGooseModel {

    public static final ResourceLocation TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/luck_goose.png");

    private static final float FOOT_SLOPE_RAD = (float) Math.toRadians(26.565D);

    private static ModelPart rootPart;
    private static ModelPart body;
    private static ModelPart neck;
    private static ModelPart head;
    private static ModelPart beakUpper;
    private static ModelPart beakLower;
    private static ModelPart browLeft;
    private static ModelPart browRight;
    private static ModelPart wingLeft;
    private static ModelPart wingRight;
    private static ModelPart tail;
    private static ModelPart legLeft;
    private static ModelPart legRight;

    private SkyblockIntroGooseModel() {
    }

    private static void ensureBuilt() {
        if (rootPart != null) {
            return;
        }
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Blockbench (Y-up, 2x grid on 128x128) -> Minecraft ModelPart (Y-down):
        // offset = (ox - pox, -(oy - poy), oz - poz), rot = (-rotX_bb, +rotY_bb, -rotZ_bb)
        PartDefinition gooseRoot = root.addOrReplaceChild("goose_root",
                CubeListBuilder.create(), PartPose.ZERO);

        // body: torso (16x12x24) + plump breast (8x6x8)
        PartDefinition bodyDef = gooseRoot.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-8.0F, -6.0F, -12.0F, 16.0F, 12.0F, 24.0F)
                        .texOffs(80, 0).addBox(-4.0F, -6.0F, -14.0F, 8.0F, 6.0F, 8.0F),
                PartPose.offset(0.0F, -16.0F, 2.0F));

        // neck (8x8x8)
        PartDefinition neckDef = bodyDef.addOrReplaceChild("neck",
                CubeListBuilder.create()
                        .texOffs(80, 16).addBox(-4.0F, -8.0F, -4.0F, 8.0F, 8.0F, 8.0F),
                PartPose.offset(0.0F, -6.0F, -10.0F));

        // head (12x10x12)
        PartDefinition headDef = neckDef.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 36).addBox(-6.0F, -10.0F, -6.0F, 12.0F, 10.0F, 12.0F),
                PartPose.offset(0.0F, -8.0F, 0.0F));

        // 2-tier articulated bill + centered upper knob
        headDef.addOrReplaceChild("beak_upper",
                CubeListBuilder.create()
                        .texOffs(48, 36).addBox(-4.0F, -2.0F, -6.0F, 8.0F, 2.0F, 6.0F)
                        .texOffs(76, 36).addBox(-2.0F, -4.0F, -2.0F, 4.0F, 2.0F, 2.0F),
                PartPose.offset(0.0F, -4.0F, -6.0F));
        headDef.addOrReplaceChild("beak_lower",
                CubeListBuilder.create()
                        .texOffs(48, 46).addBox(-4.0F, 0.0F, -6.0F, 8.0F, 2.0F, 6.0F),
                PartPose.offset(0.0F, -4.0F, -6.0F));

        // Comic angry brows (hidden at rest, tucked flush onto brow ridge during glare -> smash)
        CubeDeformation browShrink = new CubeDeformation(-0.35F);
        headDef.addOrReplaceChild("brow_left",
                CubeListBuilder.create()
                        .texOffs(88, 36).addBox(-2.0F, -0.8F, -0.5F, 4.0F, 2.0F, 2.0F, browShrink),
                PartPose.offset(4.0F, -7.8F, -5.6F));
        headDef.addOrReplaceChild("brow_right",
                CubeListBuilder.create()
                        .texOffs(88, 42).addBox(-2.0F, -0.8F, -0.5F, 4.0F, 2.0F, 2.0F, browShrink),
                PartPose.offset(-4.0F, -7.8F, -5.6F));

        // Folded wings (anchored 0.5u inside torso shoulder)
        bodyDef.addOrReplaceChild("wing_left",
                CubeListBuilder.create()
                        .texOffs(0, 58).addBox(-0.5F, 0.0F, -4.0F, 2.0F, 8.0F, 18.0F),
                PartPose.offset(8.0F, -4.0F, -4.0F));
        bodyDef.addOrReplaceChild("wing_right",
                CubeListBuilder.create()
                        .texOffs(40, 58).addBox(-1.5F, 0.0F, -4.0F, 2.0F, 8.0F, 18.0F),
                PartPose.offset(-8.0F, -4.0F, -4.0F));

        // Zero-gap tucked 2-tier upturned tail
        bodyDef.addOrReplaceChild("tail",
                CubeListBuilder.create()
                        .texOffs(80, 58).addBox(-4.0F, -1.0F, -1.0F, 8.0F, 2.0F, 4.0F)
                        .texOffs(104, 58).addBox(-2.0F, -1.0F, 3.0F, 4.0F, 2.0F, 2.0F),
                PartPose.offsetAndRotation(0.0F, -4.0F, 12.0F, (float) Math.toRadians(24.0D), 0.0F, 0.0F));

        // Legs & unified 3x3 palm + flush toes/heel + ±26.565° diagonal chamfer slopes
        CubeDeformation slopeShrink = new CubeDeformation(-0.015F);

        PartDefinition legLeftDef = bodyDef.addOrReplaceChild("leg_left",
                CubeListBuilder.create()
                        .texOffs(0, 86).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F)
                        .texOffs(16, 86).addBox(-3.0F, 8.0F, -5.0F, 6.0F, 2.0F, 6.0F)
                        .texOffs(42, 86).addBox(-1.0F, 8.0F, -7.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(52, 86).addBox(-1.0F, 8.0F, 1.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(62, 86).addBox(-5.0F, 8.0F, -5.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(72, 86).addBox(3.0F, 8.0F, -5.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(6.0F, 6.0F, 1.0F));
        legLeftDef.addOrReplaceChild("foot_slope_l_left",
                CubeListBuilder.create()
                        .texOffs(82, 86).addBox(0.0F, -2.0F, 0.0F, 2.0F, 2.0F, 4.472F, slopeShrink),
                PartPose.offsetAndRotation(-5.0F, 10.0F, -3.0F, 0.0F, FOOT_SLOPE_RAD, 0.0F));
        legLeftDef.addOrReplaceChild("foot_slope_r_left",
                CubeListBuilder.create()
                        .texOffs(100, 86).addBox(-2.0F, -2.0F, 0.0F, 2.0F, 2.0F, 4.472F, slopeShrink),
                PartPose.offsetAndRotation(5.0F, 10.0F, -3.0F, 0.0F, -FOOT_SLOPE_RAD, 0.0F));

        PartDefinition legRightDef = bodyDef.addOrReplaceChild("leg_right",
                CubeListBuilder.create()
                        .texOffs(8, 86).addBox(-1.0F, 0.0F, -1.0F, 2.0F, 8.0F, 2.0F)
                        .texOffs(16, 100).addBox(-3.0F, 8.0F, -5.0F, 6.0F, 2.0F, 6.0F)
                        .texOffs(42, 100).addBox(-1.0F, 8.0F, -7.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(52, 100).addBox(-1.0F, 8.0F, 1.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(62, 100).addBox(-5.0F, 8.0F, -5.0F, 2.0F, 2.0F, 2.0F)
                        .texOffs(72, 100).addBox(3.0F, 8.0F, -5.0F, 2.0F, 2.0F, 2.0F),
                PartPose.offset(-6.0F, 6.0F, 1.0F));
        legRightDef.addOrReplaceChild("foot_slope_l_right",
                CubeListBuilder.create()
                        .texOffs(82, 100).addBox(0.0F, -2.0F, 0.0F, 2.0F, 2.0F, 4.472F, slopeShrink),
                PartPose.offsetAndRotation(-5.0F, 10.0F, -3.0F, 0.0F, FOOT_SLOPE_RAD, 0.0F));
        legRightDef.addOrReplaceChild("foot_slope_r_right",
                CubeListBuilder.create()
                        .texOffs(100, 100).addBox(-2.0F, -2.0F, 0.0F, 2.0F, 2.0F, 4.472F, slopeShrink),
                PartPose.offsetAndRotation(5.0F, 10.0F, -3.0F, 0.0F, -FOOT_SLOPE_RAD, 0.0F));

        ModelPart built = LayerDefinition.create(mesh, 128, 128).bakeRoot();
        rootPart = built;
        ModelPart gr = built.getChild("goose_root");
        body = gr.getChild("body");
        neck = body.getChild("neck");
        head = neck.getChild("head");
        beakUpper = head.getChild("beak_upper");
        beakLower = head.getChild("beak_lower");
        browLeft = head.getChild("brow_left");
        browRight = head.getChild("brow_right");
        wingLeft = body.getChild("wing_left");
        wingRight = body.getChild("wing_right");
        tail = body.getChild("tail");
        legLeft = body.getChild("leg_left");
        legRight = body.getChild("leg_right");
    }

    /** 渲染第一幕大鹅右侧闯入、怒盯、大叫与拍碎书本动作。 */
    public static void renderGooseRaid(PoseStack poseStack, MultiBufferSource.BufferSource buffers, float timeSec) {
        if (timeSec < SkyblockIntroTimeline.GOOSE_ENTER_START || timeSec > SkyblockIntroTimeline.ACT1_BOOK_END) {
            return;
        }
        ensureBuilt();

        float enterU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_ENTER_START, SkyblockIntroTimeline.GOOSE_GLARE_START));
        float glareU = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_GLARE_START, SkyblockIntroTimeline.GOOSE_HONK_TIME));
        float honkU = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_HONK_TIME, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT - 0.14F));
        float smashU = SkyblockIntroTimeline.easeInQuart(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT - 0.16F, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT));
        float afterSmash = SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT, SkyblockIntroTimeline.ACT1_BOOK_END);

        float gx = Mth.lerp(enterU, 1.68F, 0.72F);
        float gy = Mth.lerp(enterU, -0.58F, -0.46F);
        float gz = Mth.lerp(enterU, -1.60F, -1.52F);
        float yawDeg = Mth.lerp(enterU, 108.0F, 118.0F);

        if (timeSec >= SkyblockIntroTimeline.GOOSE_GLARE_START && timeSec < SkyblockIntroTimeline.GOOSE_SMASH_IMPACT) {
            float rageTremble = glareU * 0.009F;
            gx += (float) Math.sin(timeSec * 82.0F) * rageTremble;
            gy += (float) Math.cos(timeSec * 96.0F) * rageTremble;
        }

        gy += honkU * 0.09F * (1.0F - smashU);
        yawDeg = Mth.lerp(honkU, yawDeg, 124.0F);
        gx = Mth.lerp(smashU, gx, 0.14F);
        gy = Mth.lerp(smashU, gy, -0.34F);
        gz = Mth.lerp(smashU, gz, -1.44F);
        yawDeg = Mth.lerp(smashU, yawDeg, 128.0F);
        float pitchBodyDeg = Mth.lerp(honkU, 0.0F, 4.0F) - smashU * 26.0F;

        if (afterSmash > 0.0F) {
            float burst = SkyblockIntroTimeline.easeOutCubic(afterSmash);
            gy -= burst * 0.28F;
            gz -= burst * 0.45F;
        }

        float neckBend = Mth.lerp(enterU, 4.0F, 10.0F) - honkU * 6.0F + smashU * 20.0F;
        neck.xRot = (float) Math.toRadians(neckBend);
        neck.zRot = 0.0F;

        float headTiltZ = (float) Math.sin(glareU * Math.PI) * 14.0F * (1.0F - honkU);
        float headPitchX = Mth.lerp(glareU, 4.0F, 8.0F) - honkU * 14.0F + smashU * 18.0F;
        head.xRot = (float) Math.toRadians(headPitchX);
        head.yRot = 0.0F;
        head.zRot = (float) Math.toRadians(headTiltZ);

        float browRage = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_GLARE_START + 0.15F, SkyblockIntroTimeline.GOOSE_GLARE_START + 0.36F));
        boolean showBrows = browRage > 0.05F;
        browLeft.visible = showBrows;
        browRight.visible = showBrows;
        if (showBrows) {
            browLeft.zRot = (float) Math.toRadians(browRage * 18.0F);
            browRight.zRot = (float) Math.toRadians(-browRage * 18.0F);
        }

        float mouthOpen = (float) Math.sin(SkyblockIntroTimeline.span(
                timeSec, SkyblockIntroTimeline.GOOSE_HONK_TIME, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT) * Math.PI);
        beakUpper.xRot = (float) Math.toRadians(-mouthOpen * 12.0F);
        beakLower.xRot = (float) Math.toRadians(mouthOpen * 22.0F);

        float wingRaise = honkU * (1.0F - smashU * 0.78F);
        float flapWiggle = honkU > 0.1F ? (float) Math.sin(timeSec * 36.0F) * 10.0F * (1.0F - smashU) : 0.0F;
        float wingZDeg = 4.0F + wingRaise * 46.0F + flapWiggle;
        wingLeft.zRot = (float) Math.toRadians(-wingZDeg);
        wingRight.zRot = (float) Math.toRadians(wingZDeg);
        wingLeft.xRot = (float) Math.toRadians(-smashU * 44.0F);
        wingRight.xRot = (float) Math.toRadians(-smashU * 44.0F);

        tail.xRot = (float) Math.toRadians(24.0F + honkU * 10.0F + Math.sin(timeSec * 24.0F) * 3.5F * glareU);
        legLeft.xRot = (float) Math.toRadians(honkU * 16.0F);
        legLeft.zRot = 0.0F;
        legRight.xRot = (float) Math.toRadians(-honkU * 14.0F);
        legRight.zRot = 0.0F;

        poseStack.pushPose();
        try {
            poseStack.translate(gx, gy, gz);
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchBodyDeg));
            float scale = 0.31F;
            poseStack.scale(-scale, -scale, scale);

            float fadeOut = 1.0F - SkyblockIntroTimeline.span(afterSmash, 0.35F, 1.0F);
            if (fadeOut > 0.02F) {
                VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
                rootPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        1.0F, 1.0F, 1.0F, fadeOut);
                buffers.endBatch();
            }
        } finally {
            poseStack.popPose();
        }
    }

    /** 渲染第二幕全景舞台大鹅围观、下蹲起跳、660° 空中回旋飞踢与落地收势动作。 */
    public static void renderGoosePanoramic(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float timeSec,
            float stageX,
            float stageY,
            float stageZ,
            float scale
    ) {
        ensureBuilt();

        // 飞踢命中顿帧冻结
        float effT = timeSec;
        if (timeSec >= SkyblockIntroTimeline.GOOSE_KICK_TIME
                && timeSec < SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END) {
            effT = SkyblockIntroTimeline.GOOSE_KICK_TIME;
        }

        float watchU = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.RIFT_PUNCH_TIME, SkyblockIntroTimeline.MAGGOT_GRAB_TIME + 0.20F));
        float crouchU = SkyblockIntroTimeline.easeInOutCubic(
                SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.MAGGOT_TOSS_TIME, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.22F));
        float leapSpinU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.22F, SkyblockIntroTimeline.GOOSE_KICK_TIME));
        float followU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END,
                        SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END + 0.45F));

        float hoverY = (float) Math.sin(effT * 4.2F + 1.1F) * 0.045F * (1.0F - crouchU);
        float gx;
        float gy;
        float gz;
        float yawDeg;
        float pitchBodyDeg;
        float rollBodyDeg;

        if (effT < SkyblockIntroTimeline.MAGGOT_TOSS_TIME) {
            gx = stageX - watchU * 0.06F;
            gy = stageY + hoverY;
            gz = stageZ;
            yawDeg = Mth.lerp(watchU, 134.0F, 128.0F);
            pitchBodyDeg = watchU * 4.0F;
            rollBodyDeg = 0.0F;
        } else if (effT < SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.20F) {
            float cU = SkyblockIntroTimeline.easeInOutCubic(
                    SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.MAGGOT_TOSS_TIME, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.20F));
            gx = stageX - 0.06F;
            gy = stageY - cU * 0.18F;
            gz = stageZ;
            yawDeg = 128.0F;
            pitchBodyDeg = Mth.lerp(cU, 4.0F, -12.0F);
            rollBodyDeg = 0.0F;
        } else if (effT <= SkyblockIntroTimeline.GOOSE_KICK_TIME) {
            float spinU = SkyblockIntroTimeline.easeOutCubic(
                    SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.20F, SkyblockIntroTimeline.GOOSE_KICK_TIME));
            float arcLift = (float) Math.sin(spinU * Math.PI * 0.72F);
            gx = Mth.lerp(spinU, stageX - 0.06F, 0.78F);
            gy = Mth.lerp(spinU, stageY - 0.18F, -0.02F) + arcLift * 0.16F;
            gz = Mth.lerp(spinU, stageZ, -4.72F);
            yawDeg = 128.0F + SkyblockIntroTimeline.easeInOutCubic(spinU) * 660.0F;
            pitchBodyDeg = Mth.lerp(spinU, -12.0F, 20.0F);
            rollBodyDeg = Mth.lerp(spinU, 0.0F, -48.0F);
        } else {
            gx = Mth.lerp(followU, 0.78F, 1.08F);
            gy = Mth.lerp(followU, -0.02F, stageY + 0.06F);
            gz = Mth.lerp(followU, -4.72F, stageZ);
            yawDeg = Mth.lerp(followU, 68.0F, 123.0F);
            pitchBodyDeg = Mth.lerp(followU, 20.0F, 4.0F);
            rollBodyDeg = Mth.lerp(followU, -48.0F, 0.0F);
        }

        boolean kicking = effT >= SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.16F;
        browLeft.visible = kicking || watchU < 0.35F;
        browRight.visible = browLeft.visible;
        if (browLeft.visible) {
            float bDeg = kicking ? 20.0F : 14.0F * (1.0F - watchU);
            browLeft.zRot = (float) Math.toRadians(bDeg);
            browRight.zRot = (float) Math.toRadians(-bDeg);
        }

        float kickMouth = kicking ? (1.0F - followU * 0.72F) : 0.0F;
        beakUpper.xRot = (float) Math.toRadians(-kickMouth * 12.0F);
        beakLower.xRot = (float) Math.toRadians(kickMouth * 22.0F);

        float spinPhaseU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(effT, SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.20F, SkyblockIntroTimeline.GOOSE_KICK_TIME));
        float kickPoseWeight = spinPhaseU * (1.0F - followU);
        neck.xRot = (float) Math.toRadians(Mth.lerp(kickPoseWeight, 6.0F + watchU * 6.0F, 10.0F));
        neck.zRot = (float) Math.toRadians(kickPoseWeight * 22.0F);
        head.xRot = (float) Math.toRadians(Mth.lerp(kickPoseWeight, 4.0F, 6.0F));
        head.yRot = (float) Math.toRadians(kicking ? 0.0F : 8.0F * watchU);
        head.zRot = (float) Math.toRadians(kickPoseWeight * 14.0F);

        float wingZ = Mth.lerp(kickPoseWeight, 6.0F + crouchU * 26.0F, 98.0F);
        wingLeft.zRot = (float) Math.toRadians(-wingZ);
        wingRight.zRot = (float) Math.toRadians(wingZ);
        wingLeft.xRot = (float) Math.toRadians(kickPoseWeight * 14.0F);
        wingRight.xRot = (float) Math.toRadians(kickPoseWeight * 14.0F);

        float kickExtend = SkyblockIntroTimeline.easeOutQuint(
                SkyblockIntroTimeline.span(spinPhaseU, 0.28F, 1.0F)) * (1.0F - followU);
        float crouchLeg = crouchU * (1.0F - spinPhaseU) * 28.0F;
        legLeft.xRot = (float) Math.toRadians(-kickExtend * 40.0F + crouchLeg);
        legLeft.zRot = (float) Math.toRadians(-kickExtend * 58.0F);
        legRight.xRot = (float) Math.toRadians(kickExtend * 35.0F + crouchLeg);
        legRight.zRot = (float) Math.toRadians(kickExtend * 18.0F);

        tail.xRot = (float) Math.toRadians(24.0F + kickPoseWeight * 12.0F);

        poseStack.pushPose();
        try {
            poseStack.translate(gx, gy, gz);
            poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchBodyDeg));
            poseStack.mulPose(Axis.ZP.rotationDegrees(rollBodyDeg));
            poseStack.scale(-scale, -scale, scale);

            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            rootPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);
            buffers.endBatch();
        } finally {
            poseStack.popPose();
        }
    }
}
