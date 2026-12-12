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

import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.addBoxes;
import static com.luckgoose.goosecurios.client.SkyblockIntroBookModel.rad;
import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;

/** 「幸运的大鹅（LuckGoose）」3D 模型与第一幕拍书、第二幕 660° 空中回旋飞踢动画控制器。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroGooseModel {

    public static final ResourceLocation TEXTURE = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/luck_goose.png");
    private static final float FOOT_SLOPE_RAD = rad(26.565F);

    private static ModelPart rootPart, neck, head, beakUpper, beakLower, browLeft, browRight, wingLeft, wingRight, tail, legLeft, legRight;

    private SkyblockIntroGooseModel() {}

    private static void ensureBuilt() {
        if (rootPart != null) return;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition gr = mesh.getRoot().addOrReplaceChild("goose_root", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition bd = addBoxes(gr, "body", PartPose.offset(0, -16, 2),
                new float[]{0, 0, -8, -6, -12, 16, 12, 24}, new float[]{80, 0, -4, -6, -14, 8, 6, 8});
        PartDefinition nk = addBoxes(bd, "neck", PartPose.offset(0, -6, -10), new float[]{80, 16, -4, -8, -4, 8, 8, 8});
        PartDefinition hd = addBoxes(nk, "head", PartPose.offset(0, -8, 0), new float[]{0, 36, -6, -10, -6, 12, 10, 12});
        addBoxes(hd, "beak_upper", PartPose.offset(0, -4, -6),
                new float[]{48, 36, -4, -2, -6, 8, 2, 6}, new float[]{76, 36, -2, -4, -2, 4, 2, 2});
        addBoxes(hd, "beak_lower", PartPose.offset(0, -4, -6), new float[]{48, 46, -4, 0, -6, 8, 2, 6});
        addBoxes(hd, "brow_left", PartPose.offset(4, -7.8F, -5.6F), new float[]{88, 36, -2, -0.8F, -0.5F, 4, 2, 2, -0.35F});
        addBoxes(hd, "brow_right", PartPose.offset(-4, -7.8F, -5.6F), new float[]{88, 42, -2, -0.8F, -0.5F, 4, 2, 2, -0.35F});
        addBoxes(bd, "wing_left", PartPose.offset(8, -4, -4), new float[]{0, 58, -0.5F, 0, -4, 2, 8, 18});
        addBoxes(bd, "wing_right", PartPose.offset(-8, -4, -4), new float[]{40, 58, -1.5F, 0, -4, 2, 8, 18});
        addBoxes(bd, "tail", PartPose.offsetAndRotation(0, -4, 12, rad(24), 0, 0),
                new float[]{80, 58, -4, -1, -1, 8, 2, 4}, new float[]{104, 58, -2, -1, 3, 4, 2, 2});
        addLeg(bd, "left", 6, 0, 86);
        addLeg(bd, "right", -6, 8, 100);

        rootPart = LayerDefinition.create(mesh, 128, 128).bakeRoot();
        ModelPart b = rootPart.getChild("goose_root").getChild("body");
        neck = b.getChild("neck"); head = neck.getChild("head");
        beakUpper = head.getChild("beak_upper"); beakLower = head.getChild("beak_lower");
        browLeft = head.getChild("brow_left"); browRight = head.getChild("brow_right");
        wingLeft = b.getChild("wing_left"); wingRight = b.getChild("wing_right");
        tail = b.getChild("tail"); legLeft = b.getChild("leg_left"); legRight = b.getChild("leg_right");
    }

    private static void addLeg(PartDefinition bodyDef, String side, float xOff, int shankU, int footV) {
        PartDefinition leg = addBoxes(bodyDef, "leg_" + side, PartPose.offset(xOff, 6, 1),
                new float[]{shankU, 86, -1, 0, -1, 2, 8, 2}, new float[]{16, footV, -3, 8, -5, 6, 2, 6},
                new float[]{42, footV, -1, 8, -7, 2, 2, 2}, new float[]{52, footV, -1, 8, 1, 2, 2, 2},
                new float[]{62, footV, -5, 8, -5, 2, 2, 2}, new float[]{72, footV, 3, 8, -5, 2, 2, 2});
        addBoxes(leg, "foot_slope_l_" + side, PartPose.offsetAndRotation(-5, 10, -3, 0, FOOT_SLOPE_RAD, 0),
                new float[]{82, footV, 0, -2, 0, 2, 2, 4.472F, -0.015F});
        addBoxes(leg, "foot_slope_r_" + side, PartPose.offsetAndRotation(5, 10, -3, 0, -FOOT_SLOPE_RAD, 0),
                new float[]{100, footV, -2, -2, 0, 2, 2, 4.472F, -0.015F});
    }

    public static void renderGooseRaid(PoseStack ps, MultiBufferSource.BufferSource buffers, float t) {
        if (t < GOOSE_ENTER_START || t > ACT1_BOOK_END) return;
        ensureBuilt();

        float enterU = easeOutCubic(span(t, GOOSE_ENTER_START, GOOSE_GLARE_START));
        float glareU = smoothstep(span(t, GOOSE_GLARE_START, GOOSE_HONK_TIME));
        float honkU = smoothstep(span(t, GOOSE_HONK_TIME, GOOSE_SMASH_IMPACT - 0.14F));
        float smashU = easeInQuart(span(t, GOOSE_SMASH_IMPACT - 0.16F, GOOSE_SMASH_IMPACT));
        float after = span(t, GOOSE_SMASH_IMPACT, ACT1_BOOK_END);

        float gx = Mth.lerp(enterU, 1.68F, 0.72F), gy = Mth.lerp(enterU, -0.58F, -0.46F), gz = Mth.lerp(enterU, -1.60F, -1.52F);
        float yaw = Mth.lerp(smashU, Mth.lerp(honkU, Mth.lerp(enterU, 108.0F, 118.0F), 124.0F), 128.0F);
        if (t >= GOOSE_GLARE_START && t < GOOSE_SMASH_IMPACT) {
            gx += (float) Math.sin(t * 82.0F) * glareU * 0.009F;
            gy += (float) Math.cos(t * 96.0F) * glareU * 0.009F;
        }
        gy = Mth.lerp(smashU, gy + honkU * 0.09F * (1.0F - smashU), -0.34F);
        gx = Mth.lerp(smashU, gx, 0.14F);
        gz = Mth.lerp(smashU, gz, -1.44F);
        if (after > 0.0F) { float b = easeOutCubic(after); gy -= b * 0.28F; gz -= b * 0.45F; }

        neck.xRot = rad(Mth.lerp(enterU, 4.0F, 10.0F) - honkU * 6.0F + smashU * 20.0F); neck.zRot = 0;
        head.xRot = rad(Mth.lerp(glareU, 4.0F, 8.0F) - honkU * 14.0F + smashU * 18.0F); head.yRot = 0;
        head.zRot = rad((float) Math.sin(glareU * Math.PI) * 14.0F * (1.0F - honkU));

        float browRage = easeOutCubic(span(t, GOOSE_GLARE_START + 0.15F, GOOSE_GLARE_START + 0.36F));
        setBrows(browRage > 0.05F, browRage * 18.0F);
        float mouth = (float) Math.sin(span(t, GOOSE_HONK_TIME, GOOSE_SMASH_IMPACT) * Math.PI);
        beakUpper.xRot = rad(-mouth * 12.0F); beakLower.xRot = rad(mouth * 22.0F);

        float flap = honkU > 0.1F ? (float) Math.sin(t * 36.0F) * 10.0F * (1.0F - smashU) : 0.0F;
        float wz = 4.0F + honkU * (1.0F - smashU * 0.78F) * 46.0F + flap;
        wingLeft.zRot = rad(-wz); wingRight.zRot = rad(wz);
        wingLeft.xRot = wingRight.xRot = rad(-smashU * 44.0F);
        tail.xRot = rad(24.0F + honkU * 10.0F + (float) Math.sin(t * 24.0F) * 3.5F * glareU);
        legLeft.xRot = rad(honkU * 16.0F); legRight.xRot = rad(-honkU * 14.0F);
        legLeft.zRot = legRight.zRot = 0;

        float fade = 1.0F - span(after, 0.35F, 1.0F);
        if (fade > 0.02F) renderRoot(ps, buffers, gx, gy, gz, yaw, Mth.lerp(honkU, 0.0F, 4.0F) - smashU * 26.0F, 0, 0.31F, fade);
    }

    public static void renderGoosePanoramic(PoseStack ps, MultiBufferSource.BufferSource buffers,
                                            float t, float sx, float sy, float sz, float scale) {
        ensureBuilt();
        float effT = (t >= GOOSE_KICK_TIME && t < GOOSE_KICK_HITSTOP_END) ? GOOSE_KICK_TIME : t;
        float watchU = smoothstep(span(effT, RIFT_PUNCH_TIME, MAGGOT_GRAB_TIME + 0.20F));
        float crouchU = easeInOutCubic(span(effT, MAGGOT_TOSS_TIME, MAGGOT_TOSS_TIME + 0.22F));
        float spinPhaseU = easeOutCubic(span(effT, MAGGOT_TOSS_TIME + 0.20F, GOOSE_KICK_TIME));
        float followU = easeOutCubic(span(effT, GOOSE_KICK_HITSTOP_END, GOOSE_KICK_HITSTOP_END + 0.45F));

        float gx, gy, gz, yaw, pitch, roll;
        if (effT < MAGGOT_TOSS_TIME) {
            gx = sx - watchU * 0.06F; gy = sy + (float) Math.sin(effT * 4.2F + 1.1F) * 0.045F * (1.0F - crouchU); gz = sz;
            yaw = Mth.lerp(watchU, 134.0F, 128.0F); pitch = watchU * 4.0F; roll = 0.0F;
        } else if (effT < MAGGOT_TOSS_TIME + 0.20F) {
            float cU = easeInOutCubic(span(effT, MAGGOT_TOSS_TIME, MAGGOT_TOSS_TIME + 0.20F));
            gx = sx - 0.06F; gy = sy - cU * 0.18F; gz = sz; yaw = 128.0F; pitch = Mth.lerp(cU, 4.0F, -12.0F); roll = 0.0F;
        } else if (effT <= GOOSE_KICK_TIME) {
            gx = Mth.lerp(spinPhaseU, sx - 0.06F, 0.78F);
            gy = Mth.lerp(spinPhaseU, sy - 0.18F, -0.02F) + (float) Math.sin(spinPhaseU * Math.PI * 0.72F) * 0.16F;
            gz = Mth.lerp(spinPhaseU, sz, -4.72F);
            yaw = 128.0F + easeInOutCubic(spinPhaseU) * 660.0F;
            pitch = Mth.lerp(spinPhaseU, -12.0F, 20.0F); roll = Mth.lerp(spinPhaseU, 0.0F, -48.0F);
        } else {
            gx = Mth.lerp(followU, 0.78F, 1.08F); gy = Mth.lerp(followU, -0.02F, sy + 0.06F); gz = Mth.lerp(followU, -4.72F, sz);
            yaw = Mth.lerp(followU, 68.0F, 123.0F); pitch = Mth.lerp(followU, 20.0F, 4.0F); roll = Mth.lerp(followU, -48.0F, 0.0F);
        }

        boolean kicking = effT >= MAGGOT_TOSS_TIME + 0.16F;
        setBrows(kicking || watchU < 0.35F, kicking ? 20.0F : 14.0F * (1.0F - watchU));
        float kickMouth = kicking ? (1.0F - followU * 0.72F) : 0.0F;
        beakUpper.xRot = rad(-kickMouth * 12.0F); beakLower.xRot = rad(kickMouth * 22.0F);

        float kw = spinPhaseU * (1.0F - followU);
        neck.xRot = rad(Mth.lerp(kw, 6.0F + watchU * 6.0F, 10.0F)); neck.zRot = rad(kw * 22.0F);
        head.xRot = rad(Mth.lerp(kw, 4.0F, 6.0F)); head.yRot = rad(kicking ? 0.0F : 8.0F * watchU); head.zRot = rad(kw * 14.0F);
        float wz = Mth.lerp(kw, 6.0F + crouchU * 26.0F, 98.0F);
        wingLeft.zRot = rad(-wz); wingRight.zRot = rad(wz);
        wingLeft.xRot = wingRight.xRot = rad(kw * 14.0F);

        float kExt = easeOutQuint(span(spinPhaseU, 0.28F, 1.0F)) * (1.0F - followU);
        float cLeg = crouchU * (1.0F - spinPhaseU) * 28.0F;
        legLeft.xRot = rad(-kExt * 40.0F + cLeg); legLeft.zRot = rad(-kExt * 58.0F);
        legRight.xRot = rad(kExt * 35.0F + cLeg); legRight.zRot = rad(kExt * 18.0F);
        tail.xRot = rad(24.0F + kw * 12.0F);

        renderRoot(ps, buffers, gx, gy, gz, yaw, pitch, roll, scale, 1.0F);
    }

    private static void setBrows(boolean vis, float deg) {
        browLeft.visible = browRight.visible = vis;
        if (vis) { browLeft.zRot = rad(deg); browRight.zRot = rad(-deg); }
    }

    private static void renderRoot(PoseStack ps, MultiBufferSource.BufferSource buffers,
                                   float x, float y, float z, float yaw, float pitch, float roll, float scale, float alpha) {
        ps.pushPose();
        try {
            ps.translate(x, y, z);
            ps.mulPose(Axis.YP.rotationDegrees(yaw));
            ps.mulPose(Axis.XP.rotationDegrees(pitch));
            if (roll != 0.0F) ps.mulPose(Axis.ZP.rotationDegrees(roll));
            ps.scale(-scale, -scale, scale);
            rootPart.render(ps, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
            buffers.endBatch();
        } finally {
            ps.popPose();
        }
    }
}
