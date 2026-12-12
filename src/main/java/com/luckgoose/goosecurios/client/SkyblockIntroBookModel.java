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

import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;

/** 第一幕第一人称双手托书翻阅渲染器（精装典籍 + 左右页排版 + Slim Alex 双臂）。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroBookModel {

    public static final ResourceLocation TEXTURE = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/author_book.png");
    public static final ResourceLocation AUTHOR_SKIN = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/author_skin.png");

    private static final float WHITE_U = 252.0F / 256.0F, WHITE_V = 252.0F / 256.0F;
    private static final float PAGE_ARCH_RAD = rad(11.0F), PAGE_ARCH_TAN = (float) Math.tan(PAGE_ARCH_RAD);
    private static final float PAGE_CANVAS_SCALE = 1.0F / 160.0F, PAGE_CENTER_X = 10.55F, PAGE_HINGE_X = 65.5F;

    private static final String[] LEFT_HEADERS = {
            "玩家反馈 #01", "BUG 报告 #42", "平衡性建议 #88", "性能报告 #114", "联机报错 #514", "玩家联名 #777", "崩溃日志 #999"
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

    private static ModelPart bookRootPart, leftCover, rightCover, turningPageInner, turningPageMid, turningPageOuter, ribbonUpper, ribbonTip;
    private static ModelPart leftArmPart, rightArmPart;

    private SkyblockIntroBookModel() {}

    static float rad(float deg) { return (float) Math.toRadians(deg); }

    /** 公共声明式 ModelPart 盒表构建器，行格式：{u, v, x, y, z, w, h, d [, deform | dx, dy, dz]}。 */
    static PartDefinition addBoxes(PartDefinition parent, String name, PartPose pose, float[]... boxes) {
        CubeListBuilder b = CubeListBuilder.create();
        for (float[] r : boxes) {
            b.texOffs((int) r[0], (int) r[1]);
            if (r.length == 8) b.addBox(r[2], r[3], r[4], r[5], r[6], r[7]);
            else if (r.length == 9) b.addBox(r[2], r[3], r[4], r[5], r[6], r[7], new CubeDeformation(r[8]));
            else b.addBox(r[2], r[3], r[4], r[5], r[6], r[7], new CubeDeformation(r[8], r[9], r[10]));
        }
        return parent.addOrReplaceChild(name, b, pose);
    }

    private static void addBookSide(PartDefinition spine, String side, boolean left, int cv, int pv, float tabZ) {
        float ox = left ? -22 : 0, cH = left ? -22 : 17, cV = left ? -22 : 20, cl = left ? -23 : 22;
        PartDefinition cov = addBoxes(spine, side + "_cover", PartPose.offset(left ? -2 : 2, -1, 0),
                new float[]{0, cv, ox, -1, -15, 22, 2, 30}, new float[]{108, cv, cH, -1, -15, 5, 2, 2, 0.18F},
                new float[]{126, cv, cV, -1, -13, 2, 2, 3, 0.16F}, new float[]{108, cv + 6, cH, -1, 13, 5, 2, 2, 0.18F},
                new float[]{126, cv + 8, cV, -1, 10, 2, 2, 3, 0.16F}, new float[]{140, cv, cV, -1, -3, 2, 2, 6, 0.20F},
                new float[]{160, cv, cl, -1, -2, 1, 2, 4, 0.08F}, new float[]{174, cv, cl, -1, -1, 1, 2, 2, 0.24F});
        PartDefinition pg = addBoxes(cov, side + "_pages", PartPose.offset(0, -1, 0),
                new float[]{0, pv, left ? -20 : 4, -4, -13, 16, 4, 26},
                new float[]{154, pv, left ? -4 : 0, -2, -13, 4, 2, 26, -0.05F},
                new float[]{184, cv, left ? -20.8F : 18.8F, -2, tabZ, 2, 1, 4, -0.15F});
        addBoxes(pg, side + "_page_arch_inner", PartPose.offsetAndRotation(left ? -4 : 4, -4, 0, 0, 0, left ? PAGE_ARCH_RAD : -PAGE_ARCH_RAD),
                new float[]{88, pv, left ? 0 : -5, 0, -13, 5, 2, 26, 0.03F, -0.015F, -0.02F});
    }

    private static void ensureBuilt() {
        if (bookRootPart != null) return;
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition bookRoot = mesh.getRoot().addOrReplaceChild("book_root", CubeListBuilder.create(), PartPose.ZERO);
        PartDefinition spine = addBoxes(bookRoot, "spine", PartPose.ZERO,
                new float[]{0, 0, -2, -2, -15, 4, 2, 30}, new float[]{70, 0, -2, -3.7F, -13, 4, 2.7F, 26},
                new float[]{134, 0, -2, -1.5F, -10, 4, 2, 2, 0.15F}, new float[]{134, 6, -2, -1.5F, -4, 4, 2, 2, 0.15F},
                new float[]{134, 12, -2, -1.5F, 2, 4, 2, 2, 0.15F}, new float[]{134, 18, -2, -1.5F, 8, 4, 2, 2, 0.15F},
                new float[]{150, 0, -2, -3, -14, 4, 1, 2}, new float[]{150, 6, -2, -3, 12, 4, 1, 2});
        addBookSide(spine, "left", true, 34, 104, -7);
        addBookSide(spine, "right", false, 68, 138, 3);

        PartDefinition tIn = addBoxes(spine, "turning_page_inner", PartPose.offset(0, -4.90F, 0), new float[]{0, 174, 0, -0.1F, -13, 5, 0.2F, 26});
        PartDefinition tMid = addBoxes(tIn, "turning_page_mid", PartPose.offset(5, 0, 0), new float[]{68, 174, 0, -0.1F, -13, 7, 0.2F, 26});
        addBoxes(tMid, "turning_page_outer", PartPose.offset(7, 0, 0), new float[]{136, 174, 0, -0.1F, -13, 8, 0.2F, 26});
        PartDefinition rUp = addBoxes(spine, "ribbon_upper", PartPose.offset(0, -3.5F, 13), new float[]{166, 0, -1, -0.5F, 0, 2, 1, 6, -0.25F});
        addBoxes(rUp, "ribbon_tip", PartPose.offset(0, 0, 6),
                new float[]{186, 0, -1, -0.5F, -0.6F, 2, 1, 5.6F, -0.25F}, new float[]{204, 0, -1, -0.5F, 4.5F, 2, 1, 2, -0.15F});

        bookRootPart = LayerDefinition.create(mesh, 256, 256).bakeRoot();
        ModelPart sp = bookRootPart.getChild("book_root").getChild("spine");
        leftCover = sp.getChild("left_cover"); rightCover = sp.getChild("right_cover");
        turningPageInner = sp.getChild("turning_page_inner");
        turningPageMid = turningPageInner.getChild("turning_page_mid");
        turningPageOuter = turningPageMid.getChild("turning_page_outer");
        ribbonUpper = sp.getChild("ribbon_upper"); ribbonTip = ribbonUpper.getChild("ribbon_tip");

        MeshDefinition armMesh = new MeshDefinition();
        addBoxes(armMesh.getRoot(), "left_arm", PartPose.ZERO,
                new float[]{32, 48, -1.5F, -2, -2, 3, 12, 4}, new float[]{48, 48, -1.5F, -2, -2, 3, 12, 4, 0.25F});
        addBoxes(armMesh.getRoot(), "right_arm", PartPose.ZERO,
                new float[]{40, 16, -1.5F, -2, -2, 3, 12, 4}, new float[]{40, 32, -1.5F, -2, -2, 3, 12, 4, 0.25F});
        ModelPart arms = LayerDefinition.create(armMesh, 64, 64).bakeRoot();
        leftArmPart = arms.getChild("left_arm"); rightArmPart = arms.getChild("right_arm");
    }

    public static void renderHeldBook(PoseStack ps, MultiBufferSource.BufferSource buffers,
                                      float t, String[] catchphrases, PageWindow[] windows) {
        if (t > GOOSE_SMASH_IMPACT + 0.05F) return;
        ensureBuilt();

        float openP = easeOutCubic(span(t, 0.05F, BOOK_OPEN_END));
        int activeIdx = 0, total = Math.max(1, windows.length);
        float flipP = 0.0F, stampAge = -1.0F;
        String curPhrase = catchphrases.length > 0 ? catchphrases[0] : "有空再改";
        if (t >= CATCHPHRASE_START && windows.length > 0) {
            for (int i = 0; i < windows.length; i++) {
                PageWindow w = windows[i];
                if (t >= w.startTime() && (t < w.endTime() || i == windows.length - 1)) {
                    activeIdx = i;
                    curPhrase = catchphrases[Math.min(i, catchphrases.length - 1)];
                    if (w.flipDuration() > 0.001F) {
                        float fp = span(t, w.startTime(), w.startTime() + w.flipDuration());
                        if (fp > 0.001F && fp < 0.999F) flipP = fp;
                    }
                    stampAge = t - w.stampTime();
                    break;
                }
            }
        }
        int prevIdx = Math.max(0, activeIdx - 1);
        String prevPhrase = catchphrases.length > 0 ? catchphrases[Math.min(prevIdx, catchphrases.length - 1)] : curPhrase;
        float gooseReact = smoothstep(span(t, GOOSE_ENTER_START, GOOSE_GLARE_START));
        float recoil = easeInQuart(span(t, GOOSE_SMASH_IMPACT - 0.06F, GOOSE_SMASH_IMPACT + 0.04F));

        float coverDeg = Mth.lerp(openP, 78.0F, 18.0F);
        leftCover.zRot = rad(coverDeg); rightCover.zRot = -leftCover.zRot;
        ribbonUpper.xRot = rad(-26.0F + (float) Math.sin(t * 2.4F) * 3.5F);
        ribbonTip.xRot = rad(-16.0F + (float) Math.sin(t * 2.4F - 0.8F) * 5.0F);

        float turnAlpha = 0.0F;
        turningPageInner.visible = false;
        if (flipP > 0.005F && flipP < 0.992F && openP > 0.85F) {
            float e = easeInOutCubic(flipP), arch = (float) Math.sin(e * Math.PI);
            turningPageInner.zRot = rad(Mth.lerp(e, -151.0F, -29.0F));
            turningPageMid.zRot = rad(Mth.lerp(e, -11.0F, 11.0F) - arch * 12.0F);
            turningPageOuter.zRot = rad(-arch * 10.0F);
            turnAlpha = smoothstep(span(flipP, 0.005F, 0.10F)) * (1.0F - smoothstep(span(flipP, 0.78F, 0.99F)));
        }

        ps.pushPose();
        try {
            ps.translate(Mth.lerp(gooseReact, 0.0F, -0.36F),
                    Mth.lerp(openP, -0.78F, -0.06F) + (float) Math.sin(t * 2.0F) * 0.010F - recoil * 0.36F,
                    Mth.lerp(gooseReact, -1.64F, -1.80F) - recoil * 0.24F);
            ps.mulPose(Axis.YP.rotationDegrees(Mth.lerp(gooseReact, 0.0F, 7.5F)));
            renderAuthorHolderArms(ps, buffers, openP, flipP);

            ps.pushPose();
            ps.mulPose(Axis.XP.rotationDegrees(Mth.lerp(openP, 34.0F, 64.0F) - recoil * 24.0F));
            ps.mulPose(Axis.ZP.rotationDegrees((float) Math.cos(t * 1.3F) * 0.70F));
            ps.scale(-0.46F, -0.46F, 0.46F);
            bookRootPart.render(ps, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            buffers.endBatch();

            if (openP > 0.55F) {
                float ta = smoothstep(span(openP, 0.55F, 0.90F));
                boolean flipping = flipP > 0.001F && activeIdx > 0;
                int leftIdx = (flipping && flipP < 0.56F) ? prevIdx : activeIdx;
                renderLeftPage(ps, buffers, coverDeg, leftIdx, total > 1 && leftIdx == total - 1, ta);
                if (flipping && flipP < 0.15F) {
                    renderRightPage(ps, buffers, coverDeg, prevIdx, false, prevPhrase, 99.0F, ta, ta * (1.0F - smoothstep(span(flipP, 0.02F, 0.14F))));
                } else {
                    renderRightPage(ps, buffers, coverDeg, activeIdx, total > 1 && activeIdx == total - 1, curPhrase, stampAge, ta, ta);
                }
                buffers.endBatch();
            }
            if (turnAlpha > 0.01F) {
                turningPageInner.visible = true;
                turningPageInner.render(ps, buffers.getBuffer(RenderType.entityTranslucent(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, turnAlpha);
                turningPageInner.visible = false;
                buffers.endBatch();
            }
            ps.popPose();
        } finally {
            ps.popPose();
        }
    }

    private static void renderAuthorHolderArms(PoseStack ps, MultiBufferSource.BufferSource buffers, float openP, float flipP) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(AUTHOR_SKIN));
        float dropY = (1.0F - openP) * 0.16F, spreadX = Mth.lerp(openP, 0.56F, 0.926F);
        float fArc = (flipP > 0.01F && flipP < 0.99F) ? (float) Math.sin(flipP * Math.PI) : 0.0F;
        float fSweep = (flipP > 0.01F && flipP < 0.99F) ? (float) Math.sin(easeInOutCubic(flipP) * Math.PI) : 0.0F;
        renderArm(ps, vc, leftArmPart, -spreadX, -0.452F - dropY, 0.703F, -24.0F, 122.0F, 18.0F);
        renderArm(ps, vc, rightArmPart, spreadX - fSweep * 0.16F, -0.452F - dropY + fArc * 0.11F, 0.703F - fArc * 0.07F,
                24.0F + fSweep * 15.0F, 122.0F + fArc * 7.0F, -18.0F - fSweep * 6.0F);
        buffers.endBatch();
    }

    private static void renderArm(PoseStack ps, VertexConsumer vc, ModelPart arm, float x, float y, float z, float yaw, float pitch, float roll) {
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(Axis.YP.rotationDegrees(yaw)); ps.mulPose(Axis.XP.rotationDegrees(pitch)); ps.mulPose(Axis.ZP.rotationDegrees(roll));
        ps.scale(-0.90F, -0.90F, 0.90F);
        arm.render(ps, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }

    private static void pushPageCanvas(PoseStack ps, int side, float coverDeg) {
        ps.pushPose();
        ps.translate(side * (2.0F / 16.0F), -1.0F / 16.0F, 0.0F);
        ps.mulPose(Axis.ZP.rotationDegrees(-side * coverDeg));
        ps.translate(side * (PAGE_CENTER_X / 16.0F), -5.02F / 16.0F, 0.0F);
        ps.mulPose(Axis.XP.rotationDegrees(90.0F));
        ps.mulPose(Axis.YP.rotationDegrees(180.0F));
        ps.scale(PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE, PAGE_CANVAS_SCALE);
    }

    private static void renderLeftPage(PoseStack ps, MultiBufferSource.BufferSource buffers, float coverDeg, int activeIdx, boolean climax, float alpha) {
        int headA = Mth.clamp((int) (alpha * 232.0F), 0, 255);
        if (headA <= 4) return;
        int bodyA = Mth.clamp((int) (alpha * 224.0F), 0, 255), frameA = Mth.clamp((int) (alpha * 155.0F), 0, 255);
        int ruleA = Mth.clamp((int) (alpha * 168.0F), 0, 255), numA = Mth.clamp((int) (alpha * 175.0F), 0, 255);
        int idx = climax ? (LEFT_HEADERS.length - 1) : Mth.clamp(activeIdx, 0, LEFT_HEADERS.length - 2);

        Font font = Minecraft.getInstance().font;
        pushPageCanvas(ps, 1, coverDeg);
        Matrix4f m = ps.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(TEXTURE));
        drawPageFrame(vc, m, 1, frameA);
        inkRect(vc, m, -60, -70, -9.5F, -68.6F, 0, 0, frameA, 182, 152, 108);
        inkRect(vc, m, 9.5F, -70, 60, -68.6F, 0, 0, frameA, 182, 152, 108);
        inkQuadPts(vc, m, 0, -66.3F, 0, 3, -69.3F, 0, 0, -72.3F, 0, -3, -69.3F, 0, headA, 146, 36, 36);
        inkRect(vc, m, -60, -39, 60, -38, 0, 0, ruleA, 196, 170, 128);
        for (int i = 0; i < 3; i++) inkRect(vc, m, -60, -7 + i * 31, 60, -6 + i * 31, 0, 0, ruleA, 196, 170, 128);

        drawText(ps, buffers, font, LEFT_HEADERS[idx], 0, -94, 1.30F, 118, true, (headA << 24) | 0x922424);
        drawText(ps, buffers, font, "致开发者：", -59, -51, 0.88F, 94, false, (numA << 24) | 0x76563A);
        for (int i = 0; i < LEFT_NOTES[idx].length; i++) drawText(ps, buffers, font, LEFT_NOTES[idx][i], -57, -21.5F + i * 31, 1.24F, 114, false, (bodyA << 24) | 0x3E291C);
        drawText(ps, buffers, font, "— " + (activeIdx * 2 + 1) + " —", 0, 89, 0.86F, 64, true, (numA << 24) | 0x846848);
        ps.popPose();
    }

    private static void renderRightPage(PoseStack ps, MultiBufferSource.BufferSource buffers, float coverDeg, int activeIdx,
                                        boolean climax, String phrase, float stampAge, float frameAlpha, float stampOpacity) {
        int frameA = Mth.clamp((int) (frameAlpha * 155.0F), 0, 255);
        if (frameA <= 4) return;
        int tagA = Mth.clamp((int) (frameAlpha * 188.0F), 0, 255);
        Font font = Minecraft.getInstance().font;
        pushPageCanvas(ps, -1, coverDeg);
        Matrix4f m = ps.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(TEXTURE));
        drawPageFrame(vc, m, -1, frameA);
        inkRect(vc, m, -42, -74, 42, -72.8F, 0, 0, frameA, 182, 152, 108);
        drawText(ps, buffers, font, "· 作者批复 ·", 0, -92.5F, 0.96F, 108, true, (tagA << 24) | 0x8A483E);
        drawText(ps, buffers, font, "— " + (activeIdx * 2 + 2) + " —", 0, 89, 0.86F, 64, true, (tagA << 24) | 0x846848);

        if (phrase != null && !phrase.isEmpty() && stampAge >= 0.0F && stampOpacity > 0.02F) {
            float pop = 1.0F, sa = stampOpacity, popDur = climax ? 0.20F : 0.14F;
            if (stampAge < popDur) {
                float u = stampAge / popDur;
                pop = Mth.lerp(easeOutCubic(u), climax ? 1.72F : 1.42F, 1.0F);
                sa *= Mth.clamp(u * 1.6F, 0.0F, 1.0F);
            }
            int inkA = Mth.clamp((int) (sa * 244.0F), 0, 255);
            if (inkA > 4) {
                int redA = Mth.clamp((int) (sa * (climax ? 240.0F : 218.0F)), 0, 255), sealA = Mth.clamp((int) (sa * 218.0F), 0, 255);
                ps.pushPose();
                ps.translate(0.0F, -2.0F, -0.35F);
                ps.mulPose(Axis.ZP.rotationDegrees(climax ? -6.0F : ((activeIdx % 2 == 0) ? -4.0F : 4.2F)));
                float sc = pop * (climax ? 1.06F : 1.0F);
                ps.scale(sc, sc, 1.0F);
                Matrix4f sm = ps.last().pose();
                VertexConsumer svc = buffers.getBuffer(RenderType.text(TEXTURE));
                inkBorder(svc, sm, -58, -28, 58, 22, climax ? 2.9F : 2.1F, 0, 0, redA, 168, 30, 32);
                inkBorder(svc, sm, -54, -24.2F, 54, 18.2F, 0.95F, 0, 0, (int) (redA * 0.72F), 168, 30, 32);
                inkRect(svc, sm, 16, 31, 58, 47, 0, 0, sealA, 172, 34, 34);
                inkBorder(svc, sm, 17.7F, 32.7F, 56.3F, 45.3F, 0.85F, -0.15F, 0, inkA, 255, 246, 230);

                int argb = (inkA << 24) | (climax ? 0xA8161C : 0x301C14);
                float pSc = Math.min(climax ? 2.95F : 2.65F, 98.0F / Math.max(16, font.width(phrase)));
                drawText(ps, buffers, font, phrase, 0.0F, -3.0F - 4.2F * pSc, pSc, 100, true, argb);
                drawText(ps, buffers, font, phrase, 0.45F, -3.0F - 4.2F * pSc, pSc, 100, true, argb);
                drawText(ps, buffers, font, "Lovin", 37, 35.1F, 1.04F, 35, true, (inkA << 24) | 0xFFF6E6);
                ps.popPose();
            }
        }
        ps.popPose();
    }

    private static float pageZ(float cx, int side) {
        if (side == 0) return 0.0F;
        float d = cx * side - PAGE_HINGE_X;
        return d > 0.0F ? d * PAGE_ARCH_TAN : 0.0F;
    }

    private static void drawPageFrame(VertexConsumer vc, Matrix4f m, int side, int a) {
        inkBorder(vc, m, -80, -108, 80, 108, 1.15F, 0, side, a, 182, 152, 108);
        inkBorder(vc, m, -76.6F, -104.6F, 76.6F, 104.6F, 0.65F, 0, side, (int) (a * 0.55F), 196, 170, 128);
        for (float cx : new float[]{-80, 80}) for (float cy : new float[]{-108, 108}) inkRect(vc, m, cx - 1.9F, cy - 1.9F, cx + 1.9F, cy + 1.9F, -0.05F, side, a, 182, 152, 108);
    }

    private static void inkBorder(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float t, float zOff, int side, int a, int r, int g, int b) {
        inkRect(vc, m, x0, y0, x1, y0 + t, zOff, side, a, r, g, b);
        inkRect(vc, m, x0, y1 - t, x1, y1, zOff, side, a, r, g, b);
        inkRect(vc, m, x0, y0 + t, x0 + t, y1 - t, zOff, side, a, r, g, b);
        inkRect(vc, m, x1 - t, y0 + t, x1, y1 - t, zOff, side, a, r, g, b);
    }

    private static void inkRect(VertexConsumer vc, Matrix4f m, float x0, float y0, float x1, float y1, float zOff, int side, int a, int r, int g, int b) {
        float hx = side * PAGE_HINGE_X;
        if (side != 0 && x0 < hx && x1 > hx) {
            float z0 = zOff + pageZ(x0, side), zh = zOff + pageZ(hx, side), z1 = zOff + pageZ(x1, side);
            inkQuadPts(vc, m, x0, y1, z0, hx, y1, zh, hx, y0, zh, x0, y0, z0, a, r, g, b);
            inkQuadPts(vc, m, hx, y1, zh, x1, y1, z1, x1, y0, z1, hx, y0, zh, a, r, g, b);
        } else {
            float z0 = zOff + pageZ(x0, side), z1 = zOff + pageZ(x1, side);
            inkQuadPts(vc, m, x0, y1, z0, x1, y1, z1, x1, y0, z1, x0, y0, z0, a, r, g, b);
        }
    }

    private static void inkQuadPts(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                                   float x2, float y2, float z2, float x3, float y3, float z3, int a, int r, int g, int b) {
        vc.vertex(m, x0, y0, z0).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(m, x1, y1, z1).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(m, x2, y2, z2).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(m, x3, y3, z3).color(r, g, b, a).uv(WHITE_U, WHITE_V).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }

    private static void drawText(PoseStack ps, MultiBufferSource.BufferSource buffers, Font font,
                                 String text, float x, float y, float desiredScale, float maxW, boolean centered, int argb) {
        int rawW = Math.max(1, font.width(text));
        float sc = Math.min(desiredScale, maxW / rawW);
        ps.pushPose();
        ps.translate(x, y, -0.35F);
        ps.scale(sc, sc, 1.0F);
        font.drawInBatch(text, centered ? -rawW * 0.5F : 0.0F, 0.0F, argb, false, ps.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }
}
