package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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

/**
 * 第一幕第一人称双手托书翻阅渲染器（精装典籍 + 左右页排版 + Slim Alex 双臂），
 * 几何对齐 {@code blockbench/skyblock_intro/author_book.bbmodel} 与 {@code textures/cutscene/author_book.png}（256×256）。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroBookModel {

    public static final ResourceLocation TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/author_book.png");

    public static final ResourceLocation AUTHOR_SKIN =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/author_skin.png");

    // 4x4 pure white swatch at (250..254, 250..254) of 256x256 author_book.png for crisp depth-tested ink lines & stamps
    private static final float WHITE_U = 252.0F / 256.0F;
    private static final float WHITE_V = 252.0F / 256.0F;

    private static final float PAGE_ARCH_RAD = (float) Math.toRadians(11.0D);
    private static final float PAGE_ARCH_TAN = (float) Math.tan(PAGE_ARCH_RAD);
    // 160 virtual units across 16 ModelPart units; 11° arch hinge sits at canvas x = ±65.5
    private static final float PAGE_CANVAS_SCALE = 1.0F / 160.0F;
    private static final float PAGE_CENTER_X_UNITS = 10.55F;
    private static final float PAGE_HINGE_CANVAS_X = 65.5F;

    private static final String[] LEFT_HEADERS = {
            "玩家反馈 #01",
            "BUG 报告 #42",
            "平衡性建议 #88",
            "性能报告 #114",
            "联机报错 #514",
            "玩家联名 #777",
            "崩溃日志 #999"
    };

    private static final String[][] LEFT_NOTES = {
            {"这个空岛数值", "是不是太离谱了？", "能不能调一下？"},
            {"主线任务卡死了", "物品配方对不上", "进图直接虚空..."},
            {"这个饰品伤害", "怎么把BOSS秒了", "不是说削了吗？"},
            {"主城帧数掉到5", "内存占用飙红了", "显卡在冒烟..."},
            {"好友根本进不来", "存档回档两小时", "求求修一下吧"},
            {"全群都在催更了", "差评已经刷屏", "看看聊天栏吧!"},
            {"Unhandled Error", "NullPointerEx...", "世界已损坏..."}
    };

    private static ModelPart bookRootPart;
    private static ModelPart leftCover;
    private static ModelPart rightCover;
    private static ModelPart turningPageInner;
    private static ModelPart turningPageMid;
    private static ModelPart turningPageOuter;
    private static ModelPart ribbonUpper;
    private static ModelPart ribbonTip;

    private static ModelPart leftArmPart;
    private static ModelPart rightArmPart;

    private SkyblockIntroBookModel() {
    }

    private static void ensureBuilt() {
        if (bookRootPart != null) {
            return;
        }
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Blockbench (Y-up, 2x grid on 256x256) -> Minecraft ModelPart (Y-down):
        // offset = (ox - pox, -(oy - poy), oz - poz), rot = (-rotX_bb, +rotY_bb, -rotZ_bb)
        PartDefinition bookRoot = root.addOrReplaceChild("book_root",
                CubeListBuilder.create(), PartPose.ZERO);

        CubeDeformation ribInf = new CubeDeformation(0.15F);
        CubeDeformation cornerHInf = new CubeDeformation(0.18F);
        CubeDeformation cornerVInf = new CubeDeformation(0.16F);
        CubeDeformation claspPlateInf = new CubeDeformation(0.20F);
        CubeDeformation claspTongueInf = new CubeDeformation(0.08F);
        CubeDeformation gemInf = new CubeDeformation(0.24F);
        // growX seals x=±4.0u seam; negative growY/Z keeps tucked edge beneath flat page without z-fighting
        CubeDeformation pageCurveShrink = new CubeDeformation(0.03F, -0.015F, -0.02F);
        CubeDeformation pageUnderShrink = new CubeDeformation(-0.05F);
        CubeDeformation tabShrink = new CubeDeformation(-0.15F);
        CubeDeformation ribbonShrink = new CubeDeformation(-0.25F);
        CubeDeformation tasselShrink = new CubeDeformation(-0.15F);

        // spine origin [0, 0, 0] (spine_valley_crease top at y=3.7 sits cleanly under 20° V-open curved page tips at y=3.99)
        PartDefinition spineDef = bookRoot.addOrReplaceChild("spine",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-2.0F, -2.0F, -15.0F, 4.0F, 2.0F, 30.0F)
                        .texOffs(70, 0).addBox(-2.0F, -3.7F, -13.0F, 4.0F, 2.7F, 26.0F)
                        .texOffs(134, 0).addBox(-2.0F, -1.5F, -10.0F, 4.0F, 2.0F, 2.0F, ribInf)
                        .texOffs(134, 6).addBox(-2.0F, -1.5F, -4.0F, 4.0F, 2.0F, 2.0F, ribInf)
                        .texOffs(134, 12).addBox(-2.0F, -1.5F, 2.0F, 4.0F, 2.0F, 2.0F, ribInf)
                        .texOffs(134, 18).addBox(-2.0F, -1.5F, 8.0F, 4.0F, 2.0F, 2.0F, ribInf)
                        .texOffs(150, 0).addBox(-2.0F, -3.0F, -14.0F, 4.0F, 1.0F, 2.0F)
                        .texOffs(150, 6).addBox(-2.0F, -3.0F, 12.0F, 4.0F, 1.0F, 2.0F),
                PartPose.ZERO);

        // left_cover origin [-2, 1, 0] -> screen RIGHT under scale(-s, -s, s)
        PartDefinition leftCoverDef = spineDef.addOrReplaceChild("left_cover",
                CubeListBuilder.create()
                        .texOffs(0, 34).addBox(-22.0F, -1.0F, -15.0F, 22.0F, 2.0F, 30.0F)
                        .texOffs(108, 34).addBox(-22.0F, -1.0F, -15.0F, 5.0F, 2.0F, 2.0F, cornerHInf)
                        .texOffs(126, 34).addBox(-22.0F, -1.0F, -13.0F, 2.0F, 2.0F, 3.0F, cornerVInf)
                        .texOffs(108, 40).addBox(-22.0F, -1.0F, 13.0F, 5.0F, 2.0F, 2.0F, cornerHInf)
                        .texOffs(126, 42).addBox(-22.0F, -1.0F, 10.0F, 2.0F, 2.0F, 3.0F, cornerVInf)
                        .texOffs(140, 34).addBox(-22.0F, -1.0F, -3.0F, 2.0F, 2.0F, 6.0F, claspPlateInf)
                        .texOffs(160, 34).addBox(-23.0F, -1.0F, -2.0F, 1.0F, 2.0F, 4.0F, claspTongueInf)
                        .texOffs(174, 34).addBox(-23.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F, gemInf),
                PartPose.offset(-2.0F, -1.0F, 0.0F));

        // left_pages: flat reading plane (16x4x26) + curved inner slope (5x2x26 @ 11° dipping into spine valley)
        PartDefinition leftPagesDef = leftCoverDef.addOrReplaceChild("left_pages",
                CubeListBuilder.create()
                        .texOffs(0, 104).addBox(-20.0F, -4.0F, -13.0F, 16.0F, 4.0F, 26.0F)
                        .texOffs(154, 104).addBox(-4.0F, -2.0F, -13.0F, 4.0F, 2.0F, 26.0F, pageUnderShrink)
                        .texOffs(184, 34).addBox(-20.8F, -2.0F, -7.0F, 2.0F, 1.0F, 4.0F, tabShrink),
                PartPose.offset(0.0F, -1.0F, 0.0F));
        leftPagesDef.addOrReplaceChild("left_page_arch_inner",
                CubeListBuilder.create()
                        .texOffs(88, 104).addBox(0.0F, 0.0F, -13.0F, 5.0F, 2.0F, 26.0F, pageCurveShrink),
                PartPose.offsetAndRotation(-4.0F, -4.0F, 0.0F, 0.0F, 0.0F, PAGE_ARCH_RAD));

        // right_cover origin [2, 1, 0] -> screen LEFT under scale(-s, -s, s)
        PartDefinition rightCoverDef = spineDef.addOrReplaceChild("right_cover",
                CubeListBuilder.create()
                        .texOffs(0, 68).addBox(0.0F, -1.0F, -15.0F, 22.0F, 2.0F, 30.0F)
                        .texOffs(108, 68).addBox(17.0F, -1.0F, -15.0F, 5.0F, 2.0F, 2.0F, cornerHInf)
                        .texOffs(126, 68).addBox(20.0F, -1.0F, -13.0F, 2.0F, 2.0F, 3.0F, cornerVInf)
                        .texOffs(108, 74).addBox(17.0F, -1.0F, 13.0F, 5.0F, 2.0F, 2.0F, cornerHInf)
                        .texOffs(126, 76).addBox(20.0F, -1.0F, 10.0F, 2.0F, 2.0F, 3.0F, cornerVInf)
                        .texOffs(140, 68).addBox(20.0F, -1.0F, -3.0F, 2.0F, 2.0F, 6.0F, claspPlateInf)
                        .texOffs(160, 68).addBox(22.0F, -1.0F, -2.0F, 1.0F, 2.0F, 4.0F, claspTongueInf)
                        .texOffs(174, 68).addBox(22.0F, -1.0F, -1.0F, 1.0F, 2.0F, 2.0F, gemInf),
                PartPose.offset(2.0F, -1.0F, 0.0F));

        PartDefinition rightPagesDef = rightCoverDef.addOrReplaceChild("right_pages",
                CubeListBuilder.create()
                        .texOffs(0, 138).addBox(4.0F, -4.0F, -13.0F, 16.0F, 4.0F, 26.0F)
                        .texOffs(154, 138).addBox(0.0F, -2.0F, -13.0F, 4.0F, 2.0F, 26.0F, pageUnderShrink)
                        .texOffs(184, 68).addBox(18.8F, -2.0F, 3.0F, 2.0F, 1.0F, 4.0F, tabShrink),
                PartPose.offset(0.0F, -1.0F, 0.0F));
        rightPagesDef.addOrReplaceChild("right_page_arch_inner",
                CubeListBuilder.create()
                        .texOffs(88, 138).addBox(-5.0F, 0.0F, -13.0F, 5.0F, 2.0F, 26.0F, pageCurveShrink),
                PartPose.offsetAndRotation(4.0F, -4.0F, 0.0F, 0.0F, 0.0F, -PAGE_ARCH_RAD));

        // 3-panel curved turning page; pivot y=-4.90 keeps clearance above resting pages
        PartDefinition turningInnerDef = spineDef.addOrReplaceChild("turning_page_inner",
                CubeListBuilder.create()
                        .texOffs(0, 174).addBox(0.0F, -0.1F, -13.0F, 5.0F, 0.2F, 26.0F),
                PartPose.offset(0.0F, -4.90F, 0.0F));
        PartDefinition turningMidDef = turningInnerDef.addOrReplaceChild("turning_page_mid",
                CubeListBuilder.create()
                        .texOffs(68, 174).addBox(0.0F, -0.1F, -13.0F, 7.0F, 0.2F, 26.0F),
                PartPose.offset(5.0F, 0.0F, 0.0F));
        turningMidDef.addOrReplaceChild("turning_page_outer",
                CubeListBuilder.create()
                        .texOffs(136, 174).addBox(0.0F, -0.1F, -13.0F, 8.0F, 0.2F, 26.0F),
                PartPose.offset(7.0F, 0.0F, 0.0F));

        // 2-joint crimson silk bookmark ribbon + golden braided tassel
        PartDefinition ribbonUpperDef = spineDef.addOrReplaceChild("ribbon_upper",
                CubeListBuilder.create()
                        .texOffs(166, 0).addBox(-1.0F, -0.5F, 0.0F, 2.0F, 1.0F, 6.0F, ribbonShrink),
                PartPose.offset(0.0F, -3.5F, 13.0F));
        ribbonUpperDef.addOrReplaceChild("ribbon_tip",
                CubeListBuilder.create()
                        .texOffs(186, 0).addBox(-1.0F, -0.5F, -0.6F, 2.0F, 1.0F, 5.6F, ribbonShrink)
                        .texOffs(204, 0).addBox(-1.0F, -0.5F, 4.5F, 2.0F, 1.0F, 2.0F, tasselShrink),
                PartPose.offset(0.0F, 0.0F, 6.0F));

        ModelPart built = LayerDefinition.create(mesh, 256, 256).bakeRoot();
        bookRootPart = built;
        ModelPart spine = built.getChild("book_root").getChild("spine");
        leftCover = spine.getChild("left_cover");
        rightCover = spine.getChild("right_cover");
        turningPageInner = spine.getChild("turning_page_inner");
        turningPageMid = turningPageInner.getChild("turning_page_mid");
        turningPageOuter = turningPageMid.getChild("turning_page_outer");
        ribbonUpper = spine.getChild("ribbon_upper");
        ribbonTip = ribbonUpper.getChild("ribbon_tip");

        // Slim Alex 3x12x4 arms + outer sleeve layer
        MeshDefinition armMesh = new MeshDefinition();
        PartDefinition armRoot = armMesh.getRoot();
        CubeDeformation sleeveOut = new CubeDeformation(0.25F);
        armRoot.addOrReplaceChild("left_arm",
                CubeListBuilder.create()
                        .texOffs(32, 48).addBox(-1.5F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F)
                        .texOffs(48, 48).addBox(-1.5F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, sleeveOut),
                PartPose.ZERO);
        armRoot.addOrReplaceChild("right_arm",
                CubeListBuilder.create()
                        .texOffs(40, 16).addBox(-1.5F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F)
                        .texOffs(40, 32).addBox(-1.5F, -2.0F, -2.0F, 3.0F, 12.0F, 4.0F, sleeveOut),
                PartPose.ZERO);
        ModelPart armsBuilt = LayerDefinition.create(armMesh, 64, 64).bakeRoot();
        leftArmPart = armsBuilt.getChild("left_arm");
        rightArmPart = armsBuilt.getChild("right_arm");
    }

    /** 渲染第一人称托起的精装典籍与左右页内容，直至大鹅拍碎瞬间。 */
    public static void renderHeldBook(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float timeSec,
            String[] catchphrases,
            SkyblockIntroTimeline.PageWindow[] windows
    ) {
        if (timeSec > SkyblockIntroTimeline.GOOSE_SMASH_IMPACT + 0.05F) {
            return;
        }
        ensureBuilt();

        float openProgress = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(timeSec, 0.05F, SkyblockIntroTimeline.BOOK_OPEN_END));

        int activePageIdx = 0;
        int totalPages = Math.max(1, windows.length);
        float flipProgress = 0.0F;
        // 开书及首页落印前保持负值，避免右页批复提前显示
        float stampAge = -1.0F;
        String currentPhrase = catchphrases.length > 0 ? catchphrases[0] : "有空再改";

        if (timeSec >= SkyblockIntroTimeline.CATCHPHRASE_START && windows.length > 0) {
            for (int i = 0; i < windows.length; i++) {
                SkyblockIntroTimeline.PageWindow w = windows[i];
                if (timeSec >= w.startTime() && (timeSec < w.endTime() || i == windows.length - 1)) {
                    activePageIdx = i;
                    currentPhrase = catchphrases[Math.min(i, catchphrases.length - 1)];
                    if (w.flipDuration() > 0.001F) {
                        float fp = SkyblockIntroTimeline.span(timeSec, w.startTime(), w.startTime() + w.flipDuration());
                        if (fp > 0.001F && fp < 0.999F) {
                            flipProgress = fp;
                        }
                    }
                    stampAge = timeSec - w.stampTime();
                    break;
                }
            }
        }
        boolean isClimaxPage = (totalPages > 1) && (activePageIdx == totalPages - 1);
        int prevPageIdx = Math.max(0, activePageIdx - 1);
        String prevPhrase = catchphrases.length > 0
                ? catchphrases[Math.min(prevPageIdx, catchphrases.length - 1)]
                : currentPhrase;

        float gooseReact = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_ENTER_START, SkyblockIntroTimeline.GOOSE_GLARE_START));
        float smashRecoil = SkyblockIntroTimeline.easeInQuart(
                SkyblockIntroTimeline.span(timeSec, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT - 0.06F, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT + 0.04F));

        float coverAngleDeg = Mth.lerp(openProgress, 78.0F, 18.0F);
        float coverRad = (float) Math.toRadians(coverAngleDeg);
        leftCover.zRot = coverRad;
        rightCover.zRot = -coverRad;

        float sway = (float) Math.sin(timeSec * 2.4F) * 3.5F;
        ribbonUpper.xRot = (float) Math.toRadians(-26.0F + sway);
        ribbonTip.xRot = (float) Math.toRadians(-16.0F + (float) Math.sin(timeSec * 2.4F - 0.8F) * 5.0F);

        // 翻页单独走半透明通道并做首尾淡入淡出，主书本通道保持隐藏
        boolean showTurningPage = flipProgress > 0.005F && flipProgress < 0.992F && openProgress > 0.85F;
        float turnAlpha = 0.0F;
        turningPageInner.visible = false;
        if (showTurningPage) {
            float easedFlip = SkyblockIntroTimeline.easeInOutCubic(flipProgress);
            float arch = (float) Math.sin(easedFlip * Math.PI);
            turningPageInner.zRot = (float) Math.toRadians(Mth.lerp(easedFlip, -151.0F, -29.0F));
            turningPageMid.zRot = (float) Math.toRadians(Mth.lerp(easedFlip, -11.0F, 11.0F) - arch * 12.0F);
            turningPageOuter.zRot = (float) Math.toRadians(-arch * 10.0F);
            float fadeIn = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(flipProgress, 0.005F, 0.10F));
            float fadeOut = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(flipProgress, 0.78F, 0.99F));
            turnAlpha = fadeIn * fadeOut;
        }

        poseStack.pushPose();
        try {
            float riseY = Mth.lerp(openProgress, -0.78F, -0.06F);
            float breathY = (float) Math.sin(timeSec * 2.0F) * 0.010F;
            float breathRoll = (float) Math.cos(timeSec * 1.3F) * 0.70F;
            float bx = Mth.lerp(gooseReact, 0.0F, -0.36F);
            float by = riseY + breathY - smashRecoil * 0.36F;
            float bz = Mth.lerp(gooseReact, -1.64F, -1.80F) - smashRecoil * 0.24F;
            float bookYaw = Mth.lerp(gooseReact, 0.0F, 7.5F);

            poseStack.translate(bx, by, bz);
            poseStack.mulPose(Axis.YP.rotationDegrees(bookYaw));

            renderAuthorHolderArms(poseStack, buffers, openProgress, flipProgress);

            poseStack.pushPose();
            float tiltX = Mth.lerp(openProgress, 34.0F, 64.0F) - smashRecoil * 24.0F;
            poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
            poseStack.mulPose(Axis.ZP.rotationDegrees(breathRoll));

            float bookScale = 0.46F;
            poseStack.scale(-bookScale, -bookScale, bookScale);

            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
            bookRootPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    1.0F, 1.0F, 1.0F, 1.0F);
            buffers.endBatch();

            // 翻页未过中缝前左页保持上一页；起页初段旧右页批复淡出，落页后于 stampTime 拍下新批复
            if (openProgress > 0.55F) {
                float textAlpha = SkyblockIntroTimeline.smoothstep(
                        SkyblockIntroTimeline.span(openProgress, 0.55F, 0.90F));
                boolean activelyFlipping = flipProgress > 0.001F && activePageIdx > 0;
                int leftDisplayIdx = (activelyFlipping && flipProgress < 0.56F) ? prevPageIdx : activePageIdx;
                boolean leftDisplayClimax = (totalPages > 1) && (leftDisplayIdx == totalPages - 1);
                renderLeftFeedbackPage(poseStack, buffers, coverAngleDeg, leftDisplayIdx, leftDisplayClimax, textAlpha);

                if (activelyFlipping && flipProgress < 0.15F) {
                    float oldFade = 1.0F - SkyblockIntroTimeline.smoothstep(
                            SkyblockIntroTimeline.span(flipProgress, 0.02F, 0.14F));
                    renderRightCatchphrasePage(poseStack, buffers, coverAngleDeg, prevPageIdx, false,
                            prevPhrase, 99.0F, textAlpha, textAlpha * oldFade);
                } else {
                    renderRightCatchphrasePage(poseStack, buffers, coverAngleDeg, activePageIdx, isClimaxPage,
                            currentPhrase, stampAge, textAlpha, textAlpha);
                }
                buffers.endBatch();
            }

            if (turnAlpha > 0.01F) {
                turningPageInner.visible = true;
                VertexConsumer turnVc = buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
                turningPageInner.render(poseStack, turnVc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                        1.0F, 1.0F, 1.0F, turnAlpha);
                turningPageInner.visible = false;
                buffers.endBatch();
            }
            poseStack.popPose();
        } finally {
            poseStack.popPose();
        }
    }

    /** 渲染托住书本左右下角的 Slim Alex 双臂，翻页时右臂抬手拨页。 */
    private static void renderAuthorHolderArms(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float openProgress,
            float flipProgress
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(AUTHOR_SKIN));
        float armScale = 0.90F;
        float dropY = (1.0F - openProgress) * 0.16F;
        float spreadX = Mth.lerp(openProgress, 0.56F, 0.926F);

        // 左手
        poseStack.pushPose();
        poseStack.translate(-spreadX, -0.452F - dropY, 0.703F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-24.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(122.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(18.0F));
        poseStack.scale(-armScale, -armScale, armScale);
        leftArmPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();

        // 右手（翻页时轻抬拨页）
        float flipArc = (flipProgress > 0.01F && flipProgress < 0.99F)
                ? (float) Math.sin(flipProgress * Math.PI)
                : 0.0F;
        float flipSweep = (flipProgress > 0.01F && flipProgress < 0.99F)
                ? (float) Math.sin(SkyblockIntroTimeline.easeInOutCubic(flipProgress) * Math.PI)
                : 0.0F;
        poseStack.pushPose();
        poseStack.translate(
                spreadX - flipSweep * 0.16F,
                -0.452F - dropY + flipArc * 0.11F,
                0.703F - flipArc * 0.07F
        );
        poseStack.mulPose(Axis.YP.rotationDegrees(24.0F + flipSweep * 15.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(122.0F + flipArc * 7.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-18.0F - flipSweep * 6.0F));
        poseStack.scale(-armScale, -armScale, armScale);
        rightArmPart.render(poseStack, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
        buffers.endBatch();
    }

    /** 左页渲染（屏幕左侧 = ModelPart {@code right_pages}）：边框、标题与手账横线反馈。 */
    private static void renderLeftFeedbackPage(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float coverAngleDeg,
            int activePageIdx,
            boolean isClimaxPage,
            float alpha
    ) {
        int headA = Mth.clamp((int) (alpha * 232.0F), 0, 255);
        int bodyA = Mth.clamp((int) (alpha * 224.0F), 0, 255);
        int frameA = Mth.clamp((int) (alpha * 155.0F), 0, 255);
        int ruleA = Mth.clamp((int) (alpha * 168.0F), 0, 255);
        int numA = Mth.clamp((int) (alpha * 175.0F), 0, 255);
        if (headA <= 4) {
            return;
        }
        int idx = isClimaxPage ? (LEFT_HEADERS.length - 1) : Mth.clamp(activePageIdx, 0, LEFT_HEADERS.length - 2);
        String header = LEFT_HEADERS[idx];
        String[] notes = LEFT_NOTES[idx];

        Font font = Minecraft.getInstance().font;
        poseStack.pushPose();
        poseStack.translate(2.0F / 16.0F, -1.0F / 16.0F, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-coverAngleDeg));
        poseStack.translate(PAGE_CENTER_X_UNITS / 16.0F, -5.02F / 16.0F, 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.scale(PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE);

        Matrix4f baseMat = poseStack.last().pose();
        VertexConsumer inkVc = buffers.getBuffer(RenderType.text(TEXTURE));
        drawPageInkFrame(inkVc, baseMat, 1, frameA);

        drawInkRect(inkVc, baseMat, -60.0F, -70.0F, -9.5F, -68.6F, 0.0F, frameA, 182, 152, 108);
        drawInkRect(inkVc, baseMat, 9.5F, -70.0F, 60.0F, -68.6F, 0.0F, frameA, 182, 152, 108);
        drawInkDiamond(inkVc, baseMat, 0.0F, -69.3F, 3.0F, 0.0F, headA, 146, 36, 36);

        drawInkRect(inkVc, baseMat, -60.0F, -39.0F, 60.0F, -38.0F, 0.0F, ruleA, 196, 170, 128);
        for (int i = 0; i < 3; i++) {
            float ry = -7.0F + i * 31.0F;
            drawInkRect(inkVc, baseMat, -60.0F, ry, 60.0F, ry + 1.0F, 0.0F, ruleA, 196, 170, 128);
        }

        drawScaledText(poseStack, buffers, font, header, 0.0F, -94.0F, 1.30F, 118.0F, true, (headA << 24) | 0x922424);

        drawScaledText(poseStack, buffers, font, "致开发者：", -59.0F, -51.0F, 0.88F, 94.0F, false, (numA << 24) | 0x76563A);
        for (int i = 0; i < notes.length; i++) {
            float ty = -21.5F + i * 31.0F;
            drawScaledText(poseStack, buffers, font, notes[i], -57.0F, ty, 1.24F, 114.0F, false, (bodyA << 24) | 0x3E291C);
        }

        String pageNum = "— " + (activePageIdx * 2 + 1) + " —";
        drawScaledText(poseStack, buffers, font, pageNum, 0.0F, 89.0F, 0.86F, 64.0F, true, (numA << 24) | 0x846848);
        poseStack.popPose();
    }

    /** 右页渲染（屏幕右侧 = ModelPart {@code left_pages}）：边框、口头禅批复框与「Lovin」名章。 */
    private static void renderRightCatchphrasePage(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float coverAngleDeg,
            int activePageIdx,
            boolean isClimaxPage,
            String phrase,
            float stampAge,
            float frameAlpha,
            float stampOpacity
    ) {
        int frameA = Mth.clamp((int) (frameAlpha * 155.0F), 0, 255);
        int tagA = Mth.clamp((int) (frameAlpha * 188.0F), 0, 255);
        if (frameA <= 4) {
            return;
        }

        Font font = Minecraft.getInstance().font;
        poseStack.pushPose();
        poseStack.translate(-2.0F / 16.0F, -1.0F / 16.0F, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(coverAngleDeg));
        poseStack.translate(-PAGE_CENTER_X_UNITS / 16.0F, -5.02F / 16.0F, 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.scale(PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE);

        Matrix4f baseMat = poseStack.last().pose();
        VertexConsumer inkVc = buffers.getBuffer(RenderType.text(TEXTURE));
        drawPageInkFrame(inkVc, baseMat, -1, frameA);
        drawInkRect(inkVc, baseMat, -42.0F, -74.0F, 42.0F, -72.8F, 0.0F, frameA, 182, 152, 108);

        drawScaledText(poseStack, buffers, font, "· 作者批复 ·", 0.0F, -92.5F, 0.96F, 108.0F, true, (tagA << 24) | 0x8A483E);
        String pageNum = "— " + (activePageIdx * 2 + 2) + " —";
        drawScaledText(poseStack, buffers, font, pageNum, 0.0F, 89.0F, 0.86F, 64.0F, true, (tagA << 24) | 0x846848);

        boolean showStamp = phrase != null && !phrase.isEmpty() && stampAge >= 0.0F && stampOpacity > 0.02F;
        if (showStamp) {
            float pop = 1.0F;
            float stampAlpha = stampOpacity;
            float popDur = isClimaxPage ? 0.20F : 0.14F;
            if (stampAge < popDur) {
                float u = stampAge / popDur;
                float startScale = isClimaxPage ? 1.72F : 1.42F;
                pop = Mth.lerp(SkyblockIntroTimeline.easeOutCubic(u), startScale, 1.0F);
                stampAlpha *= Mth.clamp(u * 1.6F, 0.0F, 1.0F);
            }
            int inkA = Mth.clamp((int) (stampAlpha * 244.0F), 0, 255);
            int redA = Mth.clamp((int) (stampAlpha * (isClimaxPage ? 240.0F : 218.0F)), 0, 255);
            int sealBgA = Mth.clamp((int) (stampAlpha * 218.0F), 0, 255);
            if (inkA > 4) {
                poseStack.pushPose();
                float tilt = isClimaxPage ? -6.0F : ((activePageIdx % 2 == 0) ? -4.0F : 4.2F);
                poseStack.translate(0.0F, -2.0F, -0.35F);
                poseStack.mulPose(Axis.ZP.rotationDegrees(tilt));
                float climaxScaleBoost = isClimaxPage ? 1.06F : 1.0F;
                poseStack.scale(pop * climaxScaleBoost, pop * climaxScaleBoost, 1.0F);

                Matrix4f stampMat = poseStack.last().pose();
                VertexConsumer stampVc = buffers.getBuffer(RenderType.text(TEXTURE));

                float outerBorder = isClimaxPage ? 2.9F : 2.1F;
                drawInkBorder(stampVc, stampMat, -58.0F, -28.0F, 58.0F, 22.0F, outerBorder, 0.0F, redA, 168, 30, 32);
                drawInkBorder(stampVc, stampMat, -54.0F, -24.2F, 54.0F, 18.2F, 0.95F, 0.0F, (int) (redA * 0.72F), 168, 30, 32);

                drawInkRect(stampVc, stampMat, 16.0F, 31.0F, 58.0F, 47.0F, 0.0F, sealBgA, 172, 34, 34);
                drawInkBorder(stampVc, stampMat, 17.7F, 32.7F, 56.3F, 45.3F, 0.85F, -0.15F, inkA, 255, 246, 230);

                int phraseRgb = isClimaxPage ? 0xA8161C : 0x301C14;
                int phraseArgb = (inkA << 24) | phraseRgb;
                int textW = Math.max(16, font.width(phrase));
                float phraseScale = Math.min(isClimaxPage ? 2.95F : 2.65F, 98.0F / textW);
                drawScaledText(poseStack, buffers, font, phrase, 0.0F, -3.0F - 4.2F * phraseScale, phraseScale, 100.0F, true, phraseArgb);
                drawScaledText(poseStack, buffers, font, phrase, 0.45F, -3.0F - 4.2F * phraseScale, phraseScale, 100.0F, true, phraseArgb);

                drawScaledText(poseStack, buffers, font, "Lovin", 37.0F, 35.1F, 1.04F, 35.0F, true, (inkA << 24) | 0xFFF6E6);
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    private static float pageSurfaceZ(float canvasX, int spineSign) {
        float distPastHinge = canvasX * spineSign - PAGE_HINGE_CANVAS_X;
        return distPastHinge > 0.0F ? distPastHinge * PAGE_ARCH_TAN : 0.0F;
    }

    private static void drawPageInkFrame(VertexConsumer vc, Matrix4f mat, int spineSign, int alpha) {
        drawArchInkBorder(vc, mat, -80.0F, -108.0F, 80.0F, 108.0F, 1.15F, 0.0F, spineSign, alpha, 182, 152, 108);
        drawArchInkBorder(vc, mat, -76.6F, -104.6F, 76.6F, 104.6F, 0.65F, 0.0F, spineSign, (int) (alpha * 0.55F), 196, 170, 128);
        float s = 1.9F;
        drawArchInkRect(vc, mat, -80.0F - s, -108.0F - s, -80.0F + s, -108.0F + s, -0.05F, spineSign, alpha, 182, 152, 108);
        drawArchInkRect(vc, mat, 80.0F - s, -108.0F - s, 80.0F + s, -108.0F + s, -0.05F, spineSign, alpha, 182, 152, 108);
        drawArchInkRect(vc, mat, -80.0F - s, 108.0F - s, -80.0F + s, 108.0F + s, -0.05F, spineSign, alpha, 182, 152, 108);
        drawArchInkRect(vc, mat, 80.0F - s, 108.0F - s, 80.0F + s, 108.0F + s, -0.05F, spineSign, alpha, 182, 152, 108);
    }

    private static void drawArchInkBorder(VertexConsumer vc, Matrix4f mat,
                                          float x0, float y0, float x1, float y1,
                                          float t, float zOff, int spineSign, int a, int r, int g, int b) {
        drawArchInkRect(vc, mat, x0, y0, x1, y0 + t, zOff, spineSign, a, r, g, b);
        drawArchInkRect(vc, mat, x0, y1 - t, x1, y1, zOff, spineSign, a, r, g, b);
        drawArchInkRect(vc, mat, x0, y0 + t, x0 + t, y1 - t, zOff, spineSign, a, r, g, b);
        drawArchInkRect(vc, mat, x1 - t, y0 + t, x1, y1 - t, zOff, spineSign, a, r, g, b);
    }

    private static void drawArchInkRect(VertexConsumer vc, Matrix4f mat,
                                        float x0, float y0, float x1, float y1,
                                        float zOff, int spineSign, int a, int r, int g, int b) {
        float hingeX = spineSign * PAGE_HINGE_CANVAS_X;
        if (x0 < hingeX && x1 > hingeX) {
            drawSlopedInkQuad(vc, mat, x0, y0, hingeX, y1,
                    zOff + pageSurfaceZ(x0, spineSign), zOff + pageSurfaceZ(hingeX, spineSign), a, r, g, b);
            drawSlopedInkQuad(vc, mat, hingeX, y0, x1, y1,
                    zOff + pageSurfaceZ(hingeX, spineSign), zOff + pageSurfaceZ(x1, spineSign), a, r, g, b);
        } else {
            drawSlopedInkQuad(vc, mat, x0, y0, x1, y1,
                    zOff + pageSurfaceZ(x0, spineSign), zOff + pageSurfaceZ(x1, spineSign), a, r, g, b);
        }
    }

    private static void drawSlopedInkQuad(VertexConsumer vc, Matrix4f mat,
                                          float x0, float y0, float x1, float y1,
                                          float z0, float z1, int a, int r, int g, int b) {
        vc.vertex(mat, x0, y1, z0).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x1, y1, z1).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x1, y0, z1).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x0, y0, z0).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static void drawInkBorder(VertexConsumer vc, Matrix4f mat,
                                      float x0, float y0, float x1, float y1,
                                      float t, float z, int a, int r, int g, int b) {
        drawInkRect(vc, mat, x0, y0, x1, y0 + t, z, a, r, g, b);
        drawInkRect(vc, mat, x0, y1 - t, x1, y1, z, a, r, g, b);
        drawInkRect(vc, mat, x0, y0 + t, x0 + t, y1 - t, z, a, r, g, b);
        drawInkRect(vc, mat, x1 - t, y0 + t, x1, y1 - t, z, a, r, g, b);
    }

    private static void drawInkRect(VertexConsumer vc, Matrix4f mat,
                                    float x0, float y0, float x1, float y1,
                                    float z, int a, int r, int g, int b) {
        vc.vertex(mat, x0, y1, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x1, y1, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x1, y0, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, x0, y0, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static void drawInkDiamond(VertexConsumer vc, Matrix4f mat,
                                       float cx, float cy, float rad,
                                       float z, int a, int r, int g, int b) {
        vc.vertex(mat, cx, cy + rad, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, cx + rad, cy, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, cx, cy - rad, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(mat, cx - rad, cy, z).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static void drawScaledText(PoseStack poseStack, MultiBufferSource.BufferSource buffers,
                                       Font font, String text, float x, float y,
                                       float desiredScale, float maxWidth, boolean centered, int argb) {
        int rawW = Math.max(1, font.width(text));
        float scale = Math.min(desiredScale, maxWidth / rawW);
        poseStack.pushPose();
        poseStack.translate(x, y, -0.35F);
        poseStack.scale(scale, scale, 1.0F);
        float drawX = centered ? -rawW * 0.5F : 0.0F;
        font.drawInBatch(text, drawX, 0.0F, argb, false, poseStack.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        poseStack.popPose();
    }
}
