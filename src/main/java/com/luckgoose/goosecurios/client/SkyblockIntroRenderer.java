package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;

/**
 * 空岛入场动画全场景 3D 渲染器：
 * <ul>
 *   <li>第一幕：双手托起精装典籍翻页批复，大鹅突袭拍碎书本并炸出书页与鹅毛；</li>
 *   <li>第二幕：深空全景一镜到底——晃晃击裂并撕开空间裂隙揪出寰宇星蛆，抛给大鹅回旋飞踢击穿地球，星球四层崩解后推入核心；</li>
 *   <li>第三幕：柔边体积云海穿云俯冲与收尾标题卡。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroRenderer {

    public static final ResourceLocation PLANET_ALBEDO =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/planet_a1_albedo.png");
    public static final ResourceLocation CLOUD_PUFF =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/cloud_puff.png");
    public static final ResourceLocation GOOSE_FEATHER =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/goose_feather.png");
    public static final ResourceLocation BURST_PAGE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/burst_page.png");
    public static final ResourceLocation GLOW_SOFT =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/glow_soft.png");
    public static final ResourceLocation SPACE_SHATTER =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/space_shatter.png");
    public static final ResourceLocation SPACE_SHATTER_MASK =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/space_shatter_mask.png");

    // 第一幕专用正面柔和主/辅光，保证倾斜书页与大鹅受光均衡
    private static final Vector3f ACT1_LIGHT_0 = new Vector3f(0.28F, 0.65F, 0.70F).normalize();
    private static final Vector3f ACT1_LIGHT_1 = new Vector3f(-0.35F, 0.55F, 0.76F).normalize();

    private static final float PLANET_TILT_Z = 10.5F;
    private static final float PLANET_TILT_X = 12.0F;

    // 第二幕深空场景锚点
    private static final float STAGE_CENTER_X = 0.0F;
    private static final float STAGE_CENTER_Y = -0.35F;
    private static final float STAGE_CENTER_Z = -4.80F;

    private static final float HUANG_X = -1.04F;
    private static final float HUANG_Y = -1.08F;
    private static final float HUANG_Z = -4.90F;

    private static final float RIFT_X = -2.14F;
    private static final float RIFT_Y = -0.14F;
    private static final float RIFT_Z = -4.98F;

    private static final float GOOSE_X = 1.12F;
    private static final float GOOSE_Y = -0.96F;
    private static final float GOOSE_Z = -4.75F;

    // 大鹅回旋飞踢左脚掌命中点
    private static final float KICK_FOOT_X = 0.729F;
    private static final float KICK_FOOT_Y = 0.282F;
    private static final float KICK_FOOT_Z = -4.954F;

    private static final float EARTH_X = 0.0F;
    private static final float EARTH_Y = 0.45F;
    private static final float EARTH_Z = -23.50F;

    // 飞踢命中点至地球球心的弹道方向与地表入点/法线
    private static final float KICK_DIR_X;
    private static final float KICK_DIR_Y;
    private static final float KICK_DIR_Z;
    private static final float ENTRY_WORLD_X;
    private static final float ENTRY_WORLD_Y;
    private static final float ENTRY_WORLD_Z;
    private static final float ENTRY_NORM_X;
    private static final float ENTRY_NORM_Y;
    private static final float ENTRY_NORM_Z;

    private static final float RIFT_YAW_DEG = 68.0F;
    private static final float RIFT_YAW_COS = (float) Math.cos(Math.toRadians(RIFT_YAW_DEG));
    private static final float RIFT_YAW_SIN = (float) Math.sin(Math.toRadians(RIFT_YAW_DEG));

    static {
        float vx = EARTH_X - KICK_FOOT_X;
        float vy = EARTH_Y - KICK_FOOT_Y;
        float vz = EARTH_Z - KICK_FOOT_Z;
        float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        KICK_DIR_X = vx / vLen;
        KICK_DIR_Y = vy / vLen;
        KICK_DIR_Z = vz / vLen;

        float ocX = KICK_FOOT_X - EARTH_X;
        float ocY = KICK_FOOT_Y - EARTH_Y;
        float ocZ = KICK_FOOT_Z - EARTH_Z;
        float b = ocX * KICK_DIR_X + ocY * KICK_DIR_Y + ocZ * KICK_DIR_Z;
        float r = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS;
        float c = ocX * ocX + ocY * ocY + ocZ * ocZ - r * r;
        float disc = (float) Math.sqrt(Math.max(0.01F, b * b - c));
        float sEntry = -b - disc;

        ENTRY_WORLD_X = KICK_FOOT_X + KICK_DIR_X * sEntry;
        ENTRY_WORLD_Y = KICK_FOOT_Y + KICK_DIR_Y * sEntry;
        ENTRY_WORLD_Z = KICK_FOOT_Z + KICK_DIR_Z * sEntry;

        float enx = ENTRY_WORLD_X - EARTH_X;
        float eny = ENTRY_WORLD_Y - EARTH_Y;
        float enz = ENTRY_WORLD_Z - EARTH_Z;
        float enl = (float) Math.sqrt(enx * enx + eny * eny + enz * enz);
        ENTRY_NORM_X = enx / enl;
        ENTRY_NORM_Y = eny / enl;
        ENTRY_NORM_Z = enz / enl;
    }

    private static final Matrix4f SCRATCH_PERSP = new Matrix4f();
    private static final BlendMode VANILLA_BLEND_OPAQUE = new BlendMode();
    private static final BlendMode VANILLA_BLEND_ALPHA = new BlendMode(770, 771, 32774);
    private static final Matrix4f SCRATCH_SAVED_PROJ = new Matrix4f();
    private static final Matrix4f SCRATCH_CAM_INV = new Matrix4f();
    private static final Matrix4f SCRATCH_IDENTITY = new Matrix4f();
    private static final PoseStack SCRATCH_POSE = new PoseStack();
    private static final Quaternionf SCRATCH_QUAT = new Quaternionf();
    private static final Vector3f SCRATCH_AXIS = new Vector3f();
    private static final Vector3f SCRATCH_VEC = new Vector3f();
    private static final Vector3f SCRATCH_SPARK_PT = new Vector3f();
    private static final Vector3f SCRATCH_ARC_A = new Vector3f();
    private static final Vector3f SCRATCH_ARC_B = new Vector3f();
    private static final Vector4f SCRATCH_V4 = new Vector4f();
    private static final Vector4f SCRATCH_V4_B = new Vector4f();
    private static final float[] SCRATCH_CAM = new float[8];
    private static final float[] SCRATCH_HAND_POS = new float[3];
    private static final float[] SCRATCH_HAND_WORLD = new float[]{-1.86F, -0.14F, -4.82F};
    private static final float[] LAST_RELEASE_POS = new float[]{-0.81F, 0.12F, -4.54F};
    private static boolean hasCapturedReleasePos = false;

    private SkyblockIntroRenderer() {
    }

    public static void renderCutscenePre(GuiGraphics guiGraphics, float partialTick) {
        SkyblockIntroClientController.State state = SkyblockIntroClientController.getState();
        if (state == SkyblockIntroClientController.State.IDLE
                || state == SkyblockIntroClientController.State.TITLE_ONLY) {
            return;
        }
        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        if (state == SkyblockIntroClientController.State.PENDING_READY) {
            guiGraphics.fill(0, 0, width, height, 0xFF000000);
            return;
        }

        float t = SkyblockIntroClientController.getTimelineSeconds();
        SkyblockIntroTimeline.Stage stage = SkyblockIntroTimeline.stageAt(t);

        if (stage == SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE
                || stage == SkyblockIntroTimeline.Stage.ACT2_PANORAMIC_THROW
                || stage == SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER) {
            renderOpaque3DStage(guiGraphics, width, height, t, stage);
        } else if (stage == SkyblockIntroTimeline.Stage.ACT3_CLOUD_AND_LANDING) {
            float cloudAlpha = SkyblockIntroTimeline.softCloudLayerAlpha(t);
            if (cloudAlpha > 0.004F) {
                renderAct3SoftCloudDive(width, height, t, cloudAlpha);
            }
        }

        float smashFlash = SkyblockIntroTimeline.bookSmashTransitionFlash(t);
        if (smashFlash > 0.004F) {
            renderRadialFlash2D(guiGraphics, width, height, smashFlash,
                    0.98F, 0.90F, 0.72F, 1.0F, 0.99F, 0.94F);
        }

        float actionFlash = SkyblockIntroTimeline.punchOrKickFlash(t);
        if (actionFlash > 0.004F) {
            renderRadialFlash2D(guiGraphics, width, height, actionFlash,
                    0.78F, 0.92F, 1.0F, 1.0F, 0.98F, 0.96F);
        }

        float blastFlash = SkyblockIntroTimeline.planetExplosionFlash(t);
        if (blastFlash > 0.004F) {
            renderRadialFlash2D(guiGraphics, width, height, blastFlash,
                    1.00F, 0.62F, 0.22F, 1.00F, 0.97F, 0.88F);
        }

        float portalFlash = SkyblockIntroTimeline.dotToCloudPortalFlashAlpha(t);
        if (portalFlash > 0.004F) {
            renderRadialFlash2D(guiGraphics, width, height, portalFlash,
                    1.00F, 0.86F, 0.56F, 1.00F, 0.99F, 0.95F);
        }
    }

    public static void renderOverlayPost(GuiGraphics guiGraphics) {
        SkyblockIntroClientController.State state = SkyblockIntroClientController.getState();
        if (state == SkyblockIntroClientController.State.IDLE
                || state == SkyblockIntroClientController.State.PENDING_READY) {
            return;
        }
        int width = guiGraphics.guiWidth();
        int height = guiGraphics.guiHeight();
        float t = SkyblockIntroClientController.getTimelineSeconds();

        float letterbox = SkyblockIntroTimeline.letterboxWeight(t);
        if (letterbox > 0.005F && state == SkyblockIntroClientController.State.PLAYING) {
            int barH = Math.max(1, Math.round(height * 0.072F * letterbox));
            guiGraphics.fill(0, 0, width, barH, 0xFF000000);
            guiGraphics.fill(0, height - barH, width, height, 0xFF000000);
        }

        if (state == SkyblockIntroClientController.State.PLAYING
                && SkyblockIntroClientController.isSkipAllowed()
                && t > 0.75F && t < SkyblockIntroTimeline.ESTABLISH_END) {
            renderSkipHint(guiGraphics, width, height, SkyblockIntroClientController.getSkipHoldProgress());
        }

        if (t >= SkyblockIntroTimeline.TITLE_START && t < SkyblockIntroTimeline.TITLE_END) {
            renderEndTitleCard(guiGraphics, width, height, t);
        }
    }

    private static void renderOpaque3DStage(GuiGraphics guiGraphics, int width, int height,
                                            float t, SkyblockIntroTimeline.Stage stage) {
        drawStageBackdrop(guiGraphics, width, height, t, stage);

        SCRATCH_SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        PoseStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushPose();
        mvStack.setIdentity();
        RenderSystem.applyModelViewMatrix();

        float aspect = (float) width / (float) Math.max(1, height);
        float fovDeg = computeStageFovDeg(t, stage);
        // near=0.20F 提高深度缓冲精度，减少模型与碎块 Z-fighting
        SCRATCH_PERSP.identity().setPerspective((float) Math.toRadians(fovDeg), aspect, 0.20F, 180.0F);
        RenderSystem.setProjectionMatrix(SCRATCH_PERSP, VertexSorting.DISTANCE_TO_ORIGIN);

        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);

        SCRATCH_POSE.setIdentity();
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();

        try {
            if (stage == SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE) {
                hasCapturedReleasePos = false;
                renderAct1BookAndGooseScene(SCRATCH_POSE, buffers, t);
            } else {
                renderAct2UnifiedSpaceScene(SCRATCH_POSE, buffers, t);
            }
        } finally {
            buffers.endBatch();
            SCRATCH_POSE.setIdentity();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            mvStack.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(SCRATCH_SAVED_PROJ, savedSorting);
            Lighting.setupFor3DItems();
        }
    }

    private static float computeStageFovDeg(float t, SkyblockIntroTimeline.Stage stage) {
        if (stage == SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE) {
            float smashKick = 0.0F;
            if (t >= SkyblockIntroTimeline.GOOSE_SMASH_IMPACT) {
                float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT, SkyblockIntroTimeline.ACT1_BOOK_END);
                smashKick = (1.0F - SkyblockIntroTimeline.easeOutCubic(u)) * 8.0F;
            }
            return 58.0F + smashKick;
        }
        float swingU = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.PANORAMA_START, SkyblockIntroTimeline.PANORAMA_SETTLE));
        float ripFocus = (float) Math.sin(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START, SkyblockIntroTimeline.MAGGOT_TOSS_TIME) * Math.PI) * 3.2F;
        float dollyRaw = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.COMET_SHOT_START, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME);
        float dollyU = (float) Math.pow(dollyRaw, 0.72D);
        float hitstopCrunch = (t >= SkyblockIntroTimeline.GOOSE_KICK_TIME && t < SkyblockIntroTimeline.COMET_SHOT_START)
                ? 8.5F * SkyblockIntroTimeline.easeOutQuint(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_KICK_TIME, SkyblockIntroTimeline.GOOSE_KICK_TIME + 0.05F))
                : 0.0F;
        float speedRushFov = (t >= SkyblockIntroTimeline.COMET_SHOT_START && t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME)
                ? (float) Math.pow(Math.sin(dollyRaw * Math.PI), 0.65D) * 33.0F
                : 0.0F;
        float preBlastHold = (t >= SkyblockIntroTimeline.BLACK_CRACK_START && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME)
                ? SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.BLACK_CRACK_START, SkyblockIntroTimeline.WORLD_SHATTER_TIME)) * 3.2F
                : 0.0F;
        float baseFov = Mth.lerp(swingU, 58.0F, 50.0F) - ripFocus;
        baseFov = Mth.lerp(dollyU, baseFov, 46.0F) - hitstopCrunch + speedRushFov - preBlastHold;

        float punchKick = 0.0F;
        if (t >= SkyblockIntroTimeline.RIFT_PUNCH_TIME && t < SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.28F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME, SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.28F);
            punchKick = d * d * 5.2F;
        }
        float ripKick = 0.0F;
        if (t >= SkyblockIntroTimeline.RIFT_RIP_START + 0.04F && t < SkyblockIntroTimeline.RIFT_RIP_START + 0.34F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START + 0.04F, SkyblockIntroTimeline.RIFT_RIP_START + 0.34F);
            ripKick = d * d * 4.2F;
        }
        float impactSlamFov = 0.0F;
        if (t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME && t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.26F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.26F);
            impactSlamFov = d * d * 7.5F;
        }
        float shatterKick = 0.0F;
        if (t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.95F) {
            float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.95F);
            shatterKick = (1.0F - SkyblockIntroTimeline.easeOutCubic(u)) * 7.5F;
        }
        float coreDiveFov = SkyblockIntroTimeline.easeInOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CORE_DIVE_START, SkyblockIntroTimeline.ACT2_END)) * 38.0F;
        return baseFov - punchKick - ripKick - impactSlamFov + shatterKick + coreDiveFov;
    }

    private static void drawStageBackdrop(GuiGraphics guiGraphics, int width, int height,
                                          float t, SkyblockIntroTimeline.Stage stage) {
        if (stage == SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE) {
            guiGraphics.fillGradient(0, 0, width, height, 0xFF1A151D, 0xFF0A080C);
            float openBlack = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, 0.0F, 0.35F));
            if (openBlack > 0.005F) {
                guiGraphics.fill(0, 0, width, height, (Math.round(openBlack * 255.0F) << 24));
            }
            return;
        }
        float spaceU = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.PANORAMA_START, SkyblockIntroTimeline.RIFT_PUNCH_TIME));
        float shatterFlash = 0.0F;
        if (t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.10F && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.72F) {
            float peak = 1.0F - Math.abs(t - (SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.05F)) / 0.68F;
            shatterFlash = Mth.clamp(peak, 0.0F, 1.0F);
        }
        int topR = Mth.clamp(Math.round(Mth.lerp(spaceU, 22.0F, 2.0F) + shatterFlash * 205.0F), 0, 255);
        int topG = Mth.clamp(Math.round(Mth.lerp(spaceU, 17.0F, 3.0F) + shatterFlash * 155.0F), 0, 255);
        int topB = Mth.clamp(Math.round(Mth.lerp(spaceU, 27.0F, 7.0F) + shatterFlash * 88.0F), 0, 255);
        int botR = Mth.clamp(Math.round(Mth.lerp(spaceU, 10.0F, 2.0F) + shatterFlash * 195.0F), 0, 255);
        int botG = Mth.clamp(Math.round(Mth.lerp(spaceU, 8.0F, 3.0F) + shatterFlash * 138.0F), 0, 255);
        int botB = Mth.clamp(Math.round(Mth.lerp(spaceU, 13.0F, 7.0F) + shatterFlash * 72.0F), 0, 255);
        guiGraphics.fillGradient(0, 0, width, height,
                0xFF000000 | (topR << 16) | (topG << 8) | topB,
                0xFF000000 | (botR << 16) | (botG << 8) | botB);
    }

    // =========================================================================
    // 第一幕：第一人称托书翻阅与大鹅拍碎书本
    // =========================================================================

    private static void renderAct1BookAndGooseScene(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float t
    ) {
        RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);

        float shakeAmp = 0.0F;
        if (t >= SkyblockIntroTimeline.GOOSE_SMASH_IMPACT) {
            float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_SMASH_IMPACT, SkyblockIntroTimeline.ACT1_BOOK_END);
            shakeAmp = (1.0F - u) * (1.0F - u) * 0.12F;
        } else if (t >= SkyblockIntroTimeline.GOOSE_HONK_TIME) {
            shakeAmp = 0.018F;
        }

        poseStack.pushPose();
        try {
            if (shakeAmp > 1e-4F) {
                poseStack.translate((float) Math.sin(t * 95.0F) * shakeAmp, (float) Math.cos(t * 112.0F) * shakeAmp, 0.0F);
            }

            SkyblockIntroBookModel.renderHeldBook(
                    poseStack,
                    buffers,
                    t,
                    SkyblockIntroClientController.getActiveCatchphrases(),
                    SkyblockIntroClientController.getActivePageWindows());

            SkyblockIntroGooseModel.renderGooseRaid(poseStack, buffers, t);

            if (t >= SkyblockIntroTimeline.GOOSE_SMASH_IMPACT) {
                float burstAge = t - SkyblockIntroTimeline.GOOSE_SMASH_IMPACT;
                renderBookSmashBurst(poseStack, burstAge, 1.0F);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderBookSmashBurst(PoseStack poseStack, float ageSec, float alphaScale) {
        if (ageSec < 0.0F || alphaScale <= 0.01F) {
            return;
        }
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);

        // 36 张翻飞书页（双折弧度）
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, BURST_PAGE);

        float pageFade = (1.0F - SkyblockIntroTimeline.span(ageSec, 1.5F, 3.0F)) * alphaScale;
        if (pageFade > 0.01F) {
            for (int i = 0; i < scene.burstPages.length; i++) {
                SkyblockIntroPlanetA1.BurstItem p = scene.burstPages[i];
                float dist = (float) Math.pow(ageSec, 0.72D) * p.speed * 1.45F;
                float px = p.dirX * dist + (float) Math.sin(ageSec * 4.5F + p.phase) * p.driftAmp;
                float py = -0.14F + p.dirY * dist - ageSec * ageSec * 0.16F;
                float pz = -1.45F + p.dirZ * dist * 0.9F;
                poseStack.pushPose();
                poseStack.translate(px, py, pz);
                poseStack.mulPose(Axis.YP.rotationDegrees(ageSec * p.spinSpeed));
                poseStack.mulPose(Axis.XP.rotationDegrees(ageSec * p.spinSpeed * 0.65F + p.phase * 40.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(ageSec * 3.8F + p.phase) * 24.0F));
                Matrix4f mat = poseStack.last().pose();
                float hw = p.size * 0.54F;
                float hh = p.size * 0.68F;
                float curlZ = hw * 0.24F;
                float u0 = (i % 2 == 0) ? 0.0F : 0.5F;
                float uMid = u0 + 0.25F;
                float u1 = u0 + 0.5F;
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
                addTexturedQuad(buf, mat,
                        -hw, -hh, curlZ, 0.0F, -hh, 0.0F, 0.0F, hh, 0.0F, -hw, hh, curlZ,
                        u0, 1.0F, uMid, 0.0F, 1.0F, 0.99F, 0.96F, pageFade);
                addTexturedQuad(buf, mat,
                        0.0F, -hh, 0.0F, hw, -hh, curlZ, hw, hh, curlZ, 0.0F, hh, 0.0F,
                        uMid, 1.0F, u1, 0.0F, 0.96F, 0.94F, 0.90F, pageFade);
                BufferUploader.drawWithShader(buf.end());
                poseStack.popPose();
            }
        }

        // 28 片雪白鹅毛
        RenderSystem.setShaderTexture(0, GOOSE_FEATHER);
        float featherFade = (1.0F - SkyblockIntroTimeline.span(ageSec, 2.0F, 3.8F)) * alphaScale;
        if (featherFade > 0.01F) {
            for (SkyblockIntroPlanetA1.BurstItem f : scene.gooseFeathers) {
                float dist = (float) Math.pow(ageSec, 0.65D) * f.speed * 1.15F;
                float fx = f.dirX * dist + (float) Math.sin(ageSec * 3.1F + f.phase) * f.driftAmp * 1.35F;
                float fy = -0.10F + f.dirY * dist - ageSec * 0.12F;
                float fz = -1.35F + f.dirZ * dist * 0.85F;
                poseStack.pushPose();
                poseStack.translate(fx, fy, fz);
                poseStack.mulPose(Axis.YP.rotationDegrees((float) Math.sin(ageSec * 2.9F + f.phase) * 52.0F + ageSec * f.spinSpeed * 0.35F));
                poseStack.mulPose(Axis.XP.rotationDegrees((float) Math.cos(ageSec * 2.4F + f.phase) * 28.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(ageSec * 3.5F + f.phase) * 38.0F + ageSec * f.spinSpeed * 0.25F));
                Matrix4f mat = poseStack.last().pose();
                float hs = f.size * 0.62F;
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
                addTexturedQuad(buf, mat, -hs, -hs, 0, hs, -hs, 0, hs, hs, 0, -hs, hs, 0,
                        0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, featherFade);
                BufferUploader.drawWithShader(buf.end());
                poseStack.popPose();
            }
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    // =========================================================================
    // 第二幕：深空全景一镜到底（空间裂隙、星蛆接力飞踢、星球四层崩解与穿核）
    // =========================================================================

    private static float planetYawDeg(float t) {
        return -38.0F + (t - SkyblockIntroTimeline.COMET_SHOT_START) * 6.5F;
    }

    /** 计算第二幕连续相机参数：{@code out = [camX, camY, camZ, lookX, lookY, lookZ, rollDeg, shakeAmp]}。 */
    private static void computeAct2Camera(float t, float[] out) {
        float camX, camY, camZ;
        float lookX, lookY, lookZ;
        float rollDeg = 0.0F;

        if (t < SkyblockIntroTimeline.PANORAMA_SETTLE) {
            float swingU = SkyblockIntroTimeline.easeOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.PANORAMA_START, SkyblockIntroTimeline.PANORAMA_SETTLE));
            float orbitRad = (float) Math.toRadians(Mth.lerp(swingU, -78.0F, 0.0F));
            float orbitDist = Mth.lerp(swingU, 2.55F, -STAGE_CENTER_Z);
            camX = STAGE_CENTER_X + (float) Math.sin(orbitRad) * orbitDist;
            camY = Mth.lerp(swingU, 0.14F, 0.0F);
            camZ = STAGE_CENTER_Z + (float) Math.cos(orbitRad) * orbitDist;
            lookX = 0.0F;
            lookY = Mth.lerp(swingU, -0.32F, 0.0F);
            lookZ = STAGE_CENTER_Z;
            rollDeg = Mth.lerp(swingU, -8.5F, 0.0F);
        } else if (t < SkyblockIntroTimeline.COMET_SHOT_START) {
            float focusRift = (float) Math.sin(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.10F, SkyblockIntroTimeline.MAGGOT_TOSS_TIME) * Math.PI);
            float panToGoose = SkyblockIntroTimeline.easeInOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_TOSS_TIME, SkyblockIntroTimeline.GOOSE_KICK_TIME));
            camX = -focusRift * 0.34F + Mth.lerp(panToGoose, 0.0F, 0.14F);
            camY = -focusRift * 0.05F + Mth.lerp(panToGoose, 0.0F, 0.06F);
            camZ = -focusRift * 0.36F + Mth.lerp(panToGoose, 0.0F, -0.15F);
            lookX = -focusRift * 0.42F + Mth.lerp(panToGoose, 0.0F, 0.10F);
            lookY = -focusRift * 0.06F;
            lookZ = STAGE_CENTER_Z;
            rollDeg = focusRift * 2.2F - panToGoose * 1.6F;
        } else if (t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME) {
            float rawU = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.COMET_SHOT_START, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME);
            float dollyU = (float) Math.pow(rawU, 0.72D);
            camX = Mth.lerp(dollyU, 0.14F, EARTH_X);
            camY = Mth.lerp(dollyU, 0.06F, EARTH_Y);
            camZ = Mth.lerp(dollyU, -0.15F, EARTH_Z + 10.20F);
            lookX = Mth.lerp(dollyU, 0.10F, EARTH_X);
            lookY = Mth.lerp(dollyU, 0.0F, EARTH_Y);
            lookZ = Mth.lerp(dollyU, STAGE_CENTER_Z, EARTH_Z);
            rollDeg = Mth.lerp(dollyU, -1.6F, 0.0F) + (float) Math.sin(rawU * Math.PI) * 8.5F;
        } else if (t < SkyblockIntroTimeline.WORLD_SHATTER_TIME) {
            float holdU = SkyblockIntroTimeline.easeInOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME, SkyblockIntroTimeline.WORLD_SHATTER_TIME));
            float orbitRad = (float) Math.toRadians(holdU * 8.0F);
            float dist = Mth.lerp(holdU, 10.20F, 9.65F);
            camX = EARTH_X + (float) Math.sin(orbitRad) * dist;
            camY = EARTH_Y + holdU * 0.24F;
            camZ = EARTH_Z + (float) Math.cos(orbitRad) * dist;
            lookX = EARTH_X;
            lookY = EARTH_Y;
            lookZ = EARTH_Z;
            rollDeg = holdU * 1.8F;
        } else {
            float pullU = SkyblockIntroTimeline.easeOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME, SkyblockIntroTimeline.CORE_DIVE_START));
            float diveRaw = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CORE_DIVE_START, SkyblockIntroTimeline.ACT2_END);
            float diveU = diveRaw * diveRaw * (0.45F + 0.55F * diveRaw);

            float orbitDeg = Mth.lerp(pullU, 8.0F, 18.0F) * (1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(diveRaw, 0.0F, 0.72F)));
            float orbitRad = (float) Math.toRadians(orbitDeg);
            float wideDist = Mth.lerp(pullU, 9.65F, 13.40F);
            float camDist = Mth.lerp(diveU, wideDist, 0.42F);

            camX = EARTH_X + (float) Math.sin(orbitRad) * camDist;
            camY = EARTH_Y + Mth.lerp(pullU, 0.24F, 0.72F) * (1.0F - diveU);
            camZ = EARTH_Z + (float) Math.cos(orbitRad) * camDist;
            lookX = EARTH_X;
            lookY = EARTH_Y;
            lookZ = EARTH_Z;
            rollDeg = Mth.lerp(pullU, 1.8F, 3.2F) * (1.0F - diveU) + SkyblockIntroTimeline.easeInOutCubic(diveRaw) * 15.0F;
        }

        float shakeAmp = 0.0F;
        if (t >= SkyblockIntroTimeline.RIFT_PUNCH_TIME && t < SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.34F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME, SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.34F);
            shakeAmp = Math.max(shakeAmp, d * d * 0.17F);
        }
        if (t >= SkyblockIntroTimeline.RIFT_RIP_START + 0.06F && t < SkyblockIntroTimeline.RIFT_RIP_START + 0.42F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START + 0.06F, SkyblockIntroTimeline.RIFT_RIP_START + 0.42F);
            shakeAmp = Math.max(shakeAmp, d * d * 0.12F);
        }
        if (t >= SkyblockIntroTimeline.GOOSE_KICK_TIME && t < SkyblockIntroTimeline.GOOSE_KICK_TIME + 0.34F) {
            float d = 1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_KICK_TIME, SkyblockIntroTimeline.GOOSE_KICK_TIME + 0.34F);
            shakeAmp = Math.max(shakeAmp, d * d * 0.27F);
        }
        if (t >= SkyblockIntroTimeline.COMET_SHOT_START && t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME) {
            float rushU = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.COMET_SHOT_START, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME);
            shakeAmp = Math.max(shakeAmp, 0.032F + 0.048F * rushU * rushU);
        }
        if (t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME) {
            float impactRecoil = (1.0F - SkyblockIntroTimeline.easeOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.36F))) * 0.28F;
            float exitRecoil = (t >= SkyblockIntroTimeline.MAGGOT_EXIT_TIME && t < SkyblockIntroTimeline.MAGGOT_EXIT_TIME + 0.38F)
                    ? (1.0F - SkyblockIntroTimeline.easeOutCubic(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_EXIT_TIME, SkyblockIntroTimeline.MAGGOT_EXIT_TIME + 0.38F))) * 0.18F
                    : 0.0F;
            float preShatterCrack = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME, SkyblockIntroTimeline.WORLD_SHATTER_TIME);
            shakeAmp = Math.max(shakeAmp, Math.max(impactRecoil, exitRecoil) + 0.014F + 0.085F * preShatterCrack * preShatterCrack);
        } else if (t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.85F) {
            float d = 1.0F - (t - SkyblockIntroTimeline.WORLD_SHATTER_TIME) / 0.85F;
            shakeAmp = Math.max(shakeAmp, 0.25F * d * d);
        } else if (t >= SkyblockIntroTimeline.CORE_DIVE_START + 0.45F && t < SkyblockIntroTimeline.ACT2_END) {
            float diveTremor = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CORE_DIVE_START + 0.45F, SkyblockIntroTimeline.ACT2_END);
            shakeAmp = Math.max(shakeAmp, (float) Math.sin(diveTremor * Math.PI) * 0.022F);
        }

        out[0] = camX;
        out[1] = camY;
        out[2] = camZ;
        out[3] = lookX;
        out[4] = lookY;
        out[5] = lookZ;
        out[6] = rollDeg;
        out[7] = shakeAmp;
    }

    private static void renderAct2UnifiedSpaceScene(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float t
    ) {
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        computeAct2Camera(t, SCRATCH_CAM);
        float camX = SCRATCH_CAM[0];
        float camY = SCRATCH_CAM[1];
        float camZ = SCRATCH_CAM[2];
        float lookX = SCRATCH_CAM[3];
        float lookY = SCRATCH_CAM[4];
        float lookZ = SCRATCH_CAM[5];
        float rollDeg = SCRATCH_CAM[6];
        float shakeAmp = SCRATCH_CAM[7];

        float shakeX = (float) Math.sin(t * 92.0F) * shakeAmp;
        float shakeY = (float) Math.cos(t * 114.0F) * shakeAmp;

        // 右手法则相机旋转（保证 pose() 与 normal() 正交一致）
        float fx = lookX - camX;
        float fy = lookY - camY;
        float fz = lookZ - camZ;
        float fLen = Math.max(1e-5F, (float) Math.sqrt(fx * fx + fy * fy + fz * fz));
        fx /= fLen;
        fy /= fLen;
        fz /= fLen;
        float horizLen = (float) Math.sqrt(fx * fx + fz * fz);
        float camYawDeg = (float) Math.toDegrees(Math.atan2(fx, -fz));
        float camPitchDeg = (float) Math.toDegrees(-Math.atan2(fy, Math.max(1e-5F, horizLen)));

        poseStack.pushPose();
        try {
            poseStack.translate(shakeX, shakeY, 0.0F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(rollDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(camPitchDeg));
            poseStack.mulPose(Axis.YP.rotationDegrees(camYawDeg));

            // 1. 深空星场
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees((t - SkyblockIntroTimeline.PANORAMA_START) * 1.8F));
            renderStarfield(poseStack, scene, t);
            poseStack.popPose();

            SCRATCH_VEC.set(ENTRY_NORM_X, ENTRY_NORM_Y, ENTRY_NORM_Z).mul(poseStack.last().normal()).normalize();
            float viewImpX = SCRATCH_VEC.x();
            float viewImpY = SCRATCH_VEC.y();
            float viewImpZ = SCRATCH_VEC.z();

            poseStack.translate(-camX, -camY, -camZ);

            // 2. 地球系统
            renderEarthSystemInWorld(poseStack, scene, t, viewImpX, viewImpY, viewImpZ);

            // 3. 前景不透明角色与待掏出的星蛆先写深度，再绘空间裂隙以实现真实前后遮挡
            boolean foregroundVisible = camZ > HUANG_Z + 0.55F;
            if (foregroundVisible) {
                RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);

                boolean trackHand = t >= SkyblockIntroTimeline.RIFT_PUNCH_TIME
                        && t <= SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.04F;
                if (trackHand) {
                    SCRATCH_CAM_INV.set(poseStack.last().pose()).invert();
                }
                SkyblockIntroHuangModel.renderHuangPanoramic(
                        poseStack, buffers, t,
                        HUANG_X, HUANG_Y, HUANG_Z,
                        192.0F, 0.72F,
                        false,
                        trackHand ? SCRATCH_HAND_POS : null);
                if (trackHand) {
                    SCRATCH_VEC.set(SCRATCH_HAND_POS[0], SCRATCH_HAND_POS[1], SCRATCH_HAND_POS[2]);
                    SCRATCH_CAM_INV.transformPosition(SCRATCH_VEC);
                    SCRATCH_HAND_WORLD[0] = SCRATCH_VEC.x();
                    SCRATCH_HAND_WORLD[1] = SCRATCH_VEC.y();
                    SCRATCH_HAND_WORLD[2] = SCRATCH_VEC.z();
                    if (t >= SkyblockIntroTimeline.MAGGOT_TOSS_TIME - 0.15F
                            && (!hasCapturedReleasePos || t <= SkyblockIntroTimeline.MAGGOT_TOSS_TIME)) {
                        LAST_RELEASE_POS[0] = SCRATCH_HAND_WORLD[0];
                        LAST_RELEASE_POS[1] = SCRATCH_HAND_WORLD[1];
                        LAST_RELEASE_POS[2] = SCRATCH_HAND_WORLD[2];
                        hasCapturedReleasePos = true;
                    }
                }

                SkyblockIntroGooseModel.renderGoosePanoramic(
                        poseStack, buffers, t,
                        GOOSE_X, GOOSE_Y, GOOSE_Z,
                        0.35F);

                if (t >= SkyblockIntroTimeline.RIFT_RIP_START + 0.22F && t < SkyblockIntroTimeline.MAGGOT_TOSS_TIME) {
                    renderMaggotRiftExtraction(poseStack, buffers, t,
                            SCRATCH_HAND_WORLD[0], SCRATCH_HAND_WORLD[1], SCRATCH_HAND_WORLD[2]);
                }
            }

            // 4. 星蛆高抛、飞踢顿帧与高速直击弹道
            if (t >= SkyblockIntroTimeline.MAGGOT_TOSS_TIME && t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.02F) {
                renderMaggotFlightAndPierce(poseStack, buffers, t, camZ);
            }

            // 5. 前景半透明特效（空间裂隙、旋踢光弧、踢击星芒、书页余韵）
            if (foregroundVisible) {
                renderShatteredSpaceRift(poseStack, t, RIFT_X, RIFT_Y, RIFT_Z, camX, camY, camZ);
                renderGooseSpinKickArc(poseStack, t);
                if (t >= SkyblockIntroTimeline.GOOSE_KICK_TIME) {
                    renderKickImpactVfx(poseStack, t, KICK_FOOT_X, KICK_FOOT_Y, KICK_FOOT_Z);
                }

                float bookBurstAge = t - SkyblockIntroTimeline.GOOSE_SMASH_IMPACT;
                if (bookBurstAge > 0.0F && bookBurstAge < 2.6F) {
                    float burstFade = (1.0F - SkyblockIntroTimeline.span(bookBurstAge, 1.4F, 2.6F)) * 0.80F;
                    poseStack.pushPose();
                    poseStack.translate(0.0F, 0.10F, -3.2F);
                    poseStack.scale(1.50F, 1.50F, 1.50F);
                    renderBookSmashBurst(poseStack, bookBurstAge, burstFade);
                    poseStack.popPose();
                }
            }

            // 6. 地球正面撞击与背面贯通爆发
            if (t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.25F) {
                renderSurfaceImpactBlast(poseStack, t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME,
                        ENTRY_WORLD_X, ENTRY_WORLD_Y, ENTRY_WORLD_Z,
                        ENTRY_NORM_X, ENTRY_NORM_Y, ENTRY_NORM_Z, 1.05F);
            }
            if (t >= SkyblockIntroTimeline.MAGGOT_EXIT_TIME && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.35F) {
                renderBacksidePierceBurst(poseStack, t);
            }

            // 7. 核爆闪芒
            float shatterU = t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME
                    ? SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME, SkyblockIntroTimeline.DOT_ZOOM_START + 0.35F)
                    : 0.0F;
            float dotZoom = SkyblockIntroTimeline.easeInQuart(
                    SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.DOT_ZOOM_START, SkyblockIntroTimeline.ACT2_END));
            renderAxialDetonationBurst(poseStack, t, shatterU, dotZoom);

            // 8. 2D 屏幕速度线（追击冲刺与穿核阶段）
            if ((t >= SkyblockIntroTimeline.COMET_SHOT_START && t < SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.08F)
                    || (t >= SkyblockIntroTimeline.CORE_DIVE_START + 0.65F && t < SkyblockIntroTimeline.ACT2_END - 0.10F)) {
                renderDiveSpeedLinesScreenLocked(poseStack.last().pose(), t);
            }
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * 三段式动态 3D 空间裂隙（{@code space_shatter.png} + {@code space_shatter_mask.png}）：
     * 一拳砸裂 → 双手撕开（含视差渊底与 3D 碎晶）→ 拉链合拢愈合。
     */
    private static void renderShatteredSpaceRift(
            PoseStack poseStack, float t, float rx, float ry, float rz,
            float camX, float camY, float camZ
    ) {
        if (t < SkyblockIntroTimeline.RIFT_PUNCH_TIME - 0.01F || t > SkyblockIntroTimeline.RIFT_HEAL_END + 0.34F) {
            return;
        }
        float localTime = Math.max(0.0F, t - SkyblockIntroTimeline.RIFT_PUNCH_TIME);
        float ageRip = Math.max(0.0F, t - SkyblockIntroTimeline.RIFT_RIP_START);
        float portalSeed = 3.7F;

        float stage1U = SkyblockIntroTimeline.easeOutQuint(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME, SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.16F));
        float stage2U = SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START, SkyblockIntroTimeline.MAGGOT_GRAB_TIME));
        float shock1U = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_PUNCH_TIME, SkyblockIntroTimeline.RIFT_PUNCH_TIME + 0.38F);
        float shock2U = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_RIP_START, SkyblockIntroTimeline.RIFT_RIP_START + 0.44F);
        float healU = 0.0F;
        if (t >= SkyblockIntroTimeline.RIFT_HEAL_START) {
            float closeBody = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_HEAL_START, SkyblockIntroTimeline.RIFT_HEAL_END);
            float closeTail = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.RIFT_HEAL_END, SkyblockIntroTimeline.RIFT_HEAL_END + 0.32F);
            healU = (t <= SkyblockIntroTimeline.RIFT_HEAL_END) ? closeBody : (1.0F + closeTail * 0.55F);
        }

        ShaderInstance darkShader = SkyblockIntroShaders.getRiftDarkShader();
        ShaderInstance energyShader = SkyblockIntroShaders.getRiftEnergyShader();

        // Bounded local eye slope in the rift's rotated frame for interior crimson-vein parallax.
        float toCamX = camX - rx;
        float toCamY = camY - ry;
        float toCamZ = camZ - rz;
        float localCamX = toCamX * RIFT_YAW_COS - toCamZ * RIFT_YAW_SIN;
        float localCamZSigned = toCamX * RIFT_YAW_SIN + toCamZ * RIFT_YAW_COS;
        float side = localCamZSigned >= 0.0F ? 1.0F : -1.0F;
        float slopeDenom = Math.max(Math.abs(localCamZSigned), 1.0F);
        float viewSlopeX = Mth.clamp(localCamX / slopeDenom, -2.0F, 2.0F);
        float viewSlopeY = Mth.clamp(toCamY / slopeDenom, -2.0F, 2.0F);

        float scaleX = 1.38F;
        float scaleY = 1.56F;
        float scaleZ = 1.00F;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        poseStack.pushPose();
        try {
            poseStack.translate(rx, ry, rz);
            poseStack.mulPose(Axis.YP.rotationDegrees(RIFT_YAW_DEG));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-3.0F));
            poseStack.scale(scaleX, scaleY, scaleZ);
            Matrix4f baseMat = poseStack.last().pose();

            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();

            if (darkShader != null && energyShader != null) {
                float faceZ = side * 0.014F;
                RenderSystem.setShaderTexture(0, SPACE_SHATTER);
                RenderSystem.setShaderTexture(1, SPACE_SHATTER_MASK);

                // Pass 0: base fracture artwork & opaque parallax abyss (normal alpha)
                darkShader.safeGetUniform("EnergyPass").set(0.0F);
                darkShader.safeGetUniform("PortalParams").set(localTime, stage1U, stage2U, healU);
                darkShader.safeGetUniform("PortalSeed").set(portalSeed);
                darkShader.safeGetUniform("CutProgress").set(shock1U, shock2U);
                darkShader.safeGetUniform("PortalView").set(viewSlopeX, viewSlopeY);
                RenderSystem.setShader(() -> darkShader);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                buf.vertex(baseMat, -1.5F, -1.5F, faceZ).uv(-1.5F, -1.5F).endVertex();
                buf.vertex(baseMat,  1.5F, -1.5F, faceZ).uv( 1.5F, -1.5F).endVertex();
                buf.vertex(baseMat,  1.5F,  1.5F, faceZ).uv( 1.5F,  1.5F).endVertex();
                buf.vertex(baseMat, -1.5F,  1.5F, faceZ).uv(-1.5F,  1.5F).endVertex();
                BufferUploader.drawWithShader(buf.end());

                // Pass 1: crimson vein pulse, cyan edge shimmer, shockwaves & seal flash (additive)
                energyShader.safeGetUniform("EnergyPass").set(1.0F);
                energyShader.safeGetUniform("PortalParams").set(localTime, stage1U, stage2U, healU);
                energyShader.safeGetUniform("PortalSeed").set(portalSeed);
                energyShader.safeGetUniform("CutProgress").set(shock1U, shock2U);
                energyShader.safeGetUniform("PortalView").set(viewSlopeX, viewSlopeY);
                RenderSystem.setShader(() -> energyShader);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                buf.vertex(baseMat, -1.5F, -1.5F, faceZ).uv(-1.5F, -1.5F).endVertex();
                buf.vertex(baseMat,  1.5F, -1.5F, faceZ).uv( 1.5F, -1.5F).endVertex();
                buf.vertex(baseMat,  1.5F,  1.5F, faceZ).uv( 1.5F,  1.5F).endVertex();
                buf.vertex(baseMat, -1.5F,  1.5F, faceZ).uv(-1.5F,  1.5F).endVertex();
                BufferUploader.drawWithShader(buf.end());
            }

            // 重置 Mojang BlendMode 缓存回标准 Alpha 混合
            VANILLA_BLEND_OPAQUE.apply();
            VANILLA_BLEND_ALPHA.apply();
            RenderSystem.defaultBlendFunc();

            float pullBack = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(healU, 0.0F, 0.92F)) * 0.92F;
            float shardVis = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(healU, 0.68F, 1.15F));

            // 22 片外围 3D 翻飞碎晶
            if (shardVis > 0.02F && stage1U > 0.02F) {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                for (int i = 0; i < 22; i++) {
                    boolean secondWave = (i >= 10);
                    float waveAge = secondWave ? ageRip : localTime;
                    if (waveAge <= 0.005F) {
                        continue;
                    }
                    float s = i * 23.17F + portalSeed;
                    float pop = SkyblockIntroTimeline.easeOutQuint(Math.min(1.0F, waveAge / 0.12F));
                    float travel = SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, waveAge * (secondWave ? 1.45F : 1.25F)));
                    double ang = riftHash(s + 1.0F) * Math.PI * 2.0D;
                    float rDist = (0.28F + travel * (secondWave ? 0.88F : 0.68F) * (0.55F + riftHash(s + 4.0F) * 0.65F)) * pullBack;
                    float gx = (float) Math.cos(ang) * rDist * 0.82F;
                    float gy = (float) Math.sin(ang) * rDist * 0.96F - waveAge * waveAge * 0.04F * pullBack;
                    float gz = -(0.12F + travel * (0.24F + riftHash(s + 9.0F) * 0.45F)) * pullBack;

                    poseStack.pushPose();
                    poseStack.translate(gx, gy, gz);
                    poseStack.scale(1.0F / scaleX, 1.0F / scaleY, 1.0F / scaleZ);
                    float spin = (130.0F + riftHash(s + 13.0F) * 220.0F) * ((i % 2 == 0) ? 1.0F : -1.0F);
                    poseStack.mulPose(Axis.YP.rotationDegrees(waveAge * spin + riftHash(s + 17.0F) * 180.0F));
                    poseStack.mulPose(Axis.XP.rotationDegrees(waveAge * spin * 0.70F + riftHash(s + 21.0F) * 180.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(riftHash(s + 25.0F) * 360.0F));
                    Matrix4f sm = poseStack.last().pose();

                    float sz = (0.032F + riftHash(s + 29.0F) * 0.048F) * pop * (0.35F + 0.65F * pullBack);
                    float glint = 0.65F + 0.35F * Math.abs((float) Math.sin(waveAge * 11.0F + s));
                    float a = (0.72F + 0.24F * glint) * shardVis;
                    float skewX = (riftHash(s + 33.0F) - 0.5F) * sz * 0.85F;
                    buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                    buf.vertex(sm, -sz * 0.90F, -sz * 0.42F, 0.0F).color(0.92F, 1.00F, 1.00F, a).endVertex();
                    buf.vertex(sm,  sz * 0.98F, -sz * 0.16F, 0.0F).color(0.32F, 0.92F, 1.00F, a * 0.92F).endVertex();
                    buf.vertex(sm,  skewX,       sz * 0.94F, 0.0F).color(0.70F, 0.98F, 1.00F, a * 0.96F).endVertex();
                    BufferUploader.drawWithShader(buf.end());
                    poseStack.popPose();
                }
            }

            // 14 枚红青像素方块火花
            if (ageRip > 0.02F && shardVis > 0.02F) {
                float cubePop = SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, ageRip * 2.2F));
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i < 14; i++) {
                    float s = i * 31.7F + 9.2F;
                    double ang = riftHash(s + 2.0F) * Math.PI * 2.0D;
                    float dist = (0.24F + cubePop * (0.34F + riftHash(s + 5.0F) * 0.48F)) * pullBack;
                    float lx = (float) Math.cos(ang) * dist * 0.78F;
                    float ly = (float) Math.sin(ang) * dist * 0.94F + (float) Math.sin(localTime * 3.4F + i) * 0.015F;
                    float lz = -(0.06F + riftHash(s + 8.0F) * 0.28F) * pullBack;
                    baseMat.transformPosition(lx, ly, lz, SCRATCH_SPARK_PT);
                    float hs = (0.016F + (i % 3) * 0.006F) * cubePop * (0.35F + 0.65F * pullBack);
                    float cx = SCRATCH_SPARK_PT.x(), cy = SCRATCH_SPARK_PT.y(), cz = SCRATCH_SPARK_PT.z();
                    boolean red = (i % 2 == 0);
                    float cr = red ? 1.00F : 0.34F;
                    float cg = red ? 0.14F : 0.95F;
                    float cb = red ? 0.24F : 1.00F;
                    float a = 0.94F * shardVis * cubePop;
                    buf.vertex(cx - hs, cy - hs, cz).color(cr, cg, cb, a).endVertex();
                    buf.vertex(cx + hs, cy - hs, cz).color(cr, cg, cb, a).endVertex();
                    buf.vertex(cx + hs, cy + hs, cz).color(cr, cg, cb, a).endVertex();
                    buf.vertex(cx - hs, cy - hs, cz).color(cr, cg, cb, a).endVertex();
                    buf.vertex(cx + hs, cy + hs, cz).color(cr, cg, cb, a).endVertex();
                    buf.vertex(cx - hs, cy + hs, cz).color(cr, cg, cb, a).endVertex();
                }
                BufferUploader.drawWithShader(buf.end());
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            VANILLA_BLEND_OPAQUE.apply();
            VANILLA_BLEND_ALPHA.apply();
            RenderSystem.defaultBlendFunc();
            poseStack.popPose();
        }
    }

    private static float riftHash(float value) {
        double n = Math.sin(value * 12.9898D) * 43758.5453D;
        return (float) (n - Math.floor(n));
    }

    /** 渲染从空间裂隙内部拽出寰宇星蛆的过程。 */
    private static void renderMaggotRiftExtraction(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float t,
            float handX,
            float handY,
            float handZ
    ) {
        float extractStart = SkyblockIntroTimeline.RIFT_RIP_START + 0.22F;
        float grabLock = SkyblockIntroTimeline.MAGGOT_GRAB_TIME + 0.04F;
        float snapFree = SkyblockIntroTimeline.RIFT_HEAL_START + 0.04F;

        float emergeU = SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(t, extractStart, grabLock));
        float yankU = SkyblockIntroTimeline.span(t, grabLock, snapFree);

        // 起点置于裂隙平面后方 (-0.18 * normal)，未钻出部分由裂隙渊底深度遮挡
        float insideX = RIFT_X - 0.18F * RIFT_YAW_SIN;
        float insideY = RIFT_Y + 0.01F;
        float insideZ = RIFT_Z - 0.18F * RIFT_YAW_COS;

        float mx, my, mz;
        float stretchX = 1.0F;
        float stretchYZ = 1.0F;
        float wriggle;
        float magScale;
        if (t < grabLock) {
            mx = Mth.lerp(emergeU, insideX, handX);
            my = Mth.lerp(emergeU, insideY, handY) + (float) Math.sin(emergeU * Math.PI) * 0.025F;
            mz = Mth.lerp(emergeU, insideZ, handZ);
            float squeeze = (float) Math.sin(emergeU * Math.PI);
            stretchX = 1.0F + squeeze * 0.28F;
            stretchYZ = 1.0F - squeeze * 0.18F;
            magScale = Mth.lerp(emergeU, 0.20F, 0.54F);
            wriggle = 1.35F;
        } else {
            float resist = (float) Math.sin(yankU * Math.PI) * (1.0F - yankU) * 0.11F;
            mx = Mth.lerp(resist, handX, RIFT_X);
            my = Mth.lerp(resist, handY, RIFT_Y);
            mz = Mth.lerp(resist, handZ, RIFT_Z);
            float pullStrain = (float) Math.sin(yankU * Math.PI) * (1.0F - yankU * 0.5F);
            stretchX = 1.0F + pullStrain * 0.16F;
            stretchYZ = 1.0F - pullStrain * 0.09F;
            magScale = 0.54F;
            wriggle = 1.45F - yankU * 0.35F;
        }

        poseStack.pushPose();
        try {
            poseStack.translate(mx, my, mz);
            poseStack.mulPose(Axis.YP.rotationDegrees(72.0F + (float) Math.sin(t * 18.0F) * 18.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-24.0F + (float) Math.cos(t * 22.0F) * 16.0F));
            poseStack.scale(stretchX, stretchYZ, stretchYZ);
            SkyblockIntroMaggotModel.renderMaggot(
                    poseStack, buffers, t, wriggle, 0.86F, magScale, true);
        } finally {
            poseStack.popPose();
        }
    }

    /** 渲染大鹅空中回旋飞踢的炽金腿部光弧。 */
    private static void renderGooseSpinKickArc(PoseStack poseStack, float t) {
        float start = SkyblockIntroTimeline.MAGGOT_TOSS_TIME + 0.36F;
        float end = SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END + 0.22F;
        if (t < start || t > end) {
            return;
        }
        float u = SkyblockIntroTimeline.span(t, start, SkyblockIntroTimeline.GOOSE_KICK_TIME);
        float fadeOut = 1.0F - SkyblockIntroTimeline.easeOutCubic(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END, end));
        float alpha = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, start, start + 0.10F)) * fadeOut;
        if (alpha <= 0.02F) {
            return;
        }

        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        poseStack.pushPose();
        try {
            poseStack.translate(0.84F, 0.24F, -4.74F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(-24.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(78.0F));
            float spinHeadDeg = -140.0F + SkyblockIntroTimeline.easeInOutCubic(u) * 400.0F;
            poseStack.mulPose(Axis.ZP.rotationDegrees(spinHeadDeg));
            Matrix4f mat = poseStack.last().pose();

            int segs = 28;
            float sweepRad = (float) Math.toRadians(210.0D);
            float rIn = 0.44F;
            float rOut = 0.78F;
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i < segs; i++) {
                float f0 = i / (float) segs;
                float f1 = (i + 1) / (float) segs;
                float a0 = -sweepRad * (1.0F - f0);
                float a1 = -sweepRad * (1.0F - f1);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float w0 = rOut - (rOut - rIn) * (1.0F - f0 * 0.85F);
                float w1 = rOut - (rOut - rIn) * (1.0F - f1 * 0.85F);
                float al0 = f0 * f0 * alpha * 0.88F;
                float al1 = f1 * f1 * alpha * 0.88F;
                // 金白旋风刀光弧
                buf.vertex(mat, c0 * rIn, s0 * rIn, 0).color(1.0F, 0.78F, 0.34F, al0 * 0.25F).endVertex();
                buf.vertex(mat, c0 * w0,  s0 * w0,  0).color(1.0F, 0.96F, 0.82F, al0).endVertex();
                buf.vertex(mat, c1 * w1,  s1 * w1,  0).color(1.0F, 0.96F, 0.82F, al1).endVertex();
                buf.vertex(mat, c0 * rIn, s0 * rIn, 0).color(1.0F, 0.78F, 0.34F, al0 * 0.25F).endVertex();
                buf.vertex(mat, c1 * w1,  s1 * w1,  0).color(1.0F, 0.96F, 0.82F, al1).endVertex();
                buf.vertex(mat, c1 * rIn, s1 * rIn, 0).color(1.0F, 0.78F, 0.34F, al1 * 0.25F).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
        } finally {
            poseStack.popPose();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
        }
    }

    /** 渲染星蛆高抛、飞踢顿帧压扁及加速直击地球的弹道与激波尾流。 */
    private static void renderMaggotFlightAndPierce(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffers,
            float t,
            float camZ
    ) {
        if (t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.02F) {
            return;
        }
        float mx, my, mz;
        float spinX, spinY, spinZ;
        float scaleX = 0.56F, scaleY = 0.56F, scaleZ = 0.56F;
        float wriggle;
        float curl;

        if (t < SkyblockIntroTimeline.GOOSE_KICK_TIME) {
            float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_TOSS_TIME, SkyblockIntroTimeline.GOOSE_KICK_TIME);
            float p0x = LAST_RELEASE_POS[0], p0y = LAST_RELEASE_POS[1], p0z = LAST_RELEASE_POS[2];
            float p1x = (p0x + KICK_FOOT_X) * 0.5F;
            float p1y = Math.max(p0y, KICK_FOOT_Y) + 1.05F;
            float p1z = (p0z + KICK_FOOT_Z) * 0.5F + 0.08F;
            float inv = 1.0F - u;
            mx = inv * inv * p0x + 2.0F * inv * u * p1x + u * u * KICK_FOOT_X;
            my = inv * inv * p0y + 2.0F * inv * u * p1y + u * u * KICK_FOOT_Y;
            mz = inv * inv * p0z + 2.0F * inv * u * p1z + u * u * KICK_FOOT_Z;
            spinY = 75.0F + u * 380.0F;
            spinX = u * 520.0F;
            spinZ = -20.0F + u * 240.0F;
            wriggle = 1.10F;
            curl = 0.90F;
        } else if (t < SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END) {
            float vib = (float) Math.sin(t * 145.0F) * 0.025F;
            mx = KICK_FOOT_X + vib;
            my = KICK_FOOT_Y - vib * 0.6F;
            mz = KICK_FOOT_Z;
            spinY = 95.0F;
            spinX = 24.0F;
            spinZ = -18.0F;
            scaleX = 0.78F;
            scaleY = 0.78F;
            scaleZ = 0.28F;
            wriggle = 0.15F;
            curl = 1.15F;
        } else {
            float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.GOOSE_KICK_HITSTOP_END, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME);
            float s = u * (0.62F + 0.38F * u);
            mx = Mth.lerp(s, KICK_FOOT_X, ENTRY_WORLD_X);
            my = Mth.lerp(s, KICK_FOOT_Y, ENTRY_WORLD_Y);
            mz = Mth.lerp(s, KICK_FOOT_Z, ENTRY_WORLD_Z);
            spinY = 95.0F + u * 1850.0F;
            spinX = u * 2700.0F;
            spinZ = u * 1240.0F;
            scaleX = Mth.lerp(u, 0.48F, 0.52F);
            scaleY = Mth.lerp(u, 0.48F, 0.52F);
            scaleZ = Mth.lerp(u, 1.38F, 1.62F);
            wriggle = 0.14F;
            curl = 0.92F;

            // 尾迹起点裁剪于相机前方 >= 1.35 格处，避免穿近裁剪面
            float tailS = Math.max(0.0F, s - 0.46F);
            float minCamS = Mth.clamp(((camZ - 1.35F) - KICK_FOOT_Z) / (ENTRY_WORLD_Z - KICK_FOOT_Z), 0.0F, s);
            tailS = Math.max(tailS, minCamS);
            float tsx = Mth.lerp(tailS, KICK_FOOT_X, ENTRY_WORLD_X);
            float tsy = Mth.lerp(tailS, KICK_FOOT_Y, ENTRY_WORLD_Y);
            float tsz = Mth.lerp(tailS, KICK_FOOT_Z, ENTRY_WORLD_Z);
            renderStraightCometTail(poseStack, tsx, tsy, tsz, mx, my, mz, t, 1.35F);

            RenderSystem.enableBlend();
            setAdditiveBlend();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            for (int b = 0; b < 3; b++) {
                float triggerU = 0.06F + b * 0.24F;
                if (u > triggerU) {
                    float bu = Mth.clamp((u - triggerU) / 0.34F, 0.0F, 1.0F);
                    float bAlpha = (1.0F - bu) * (1.0F - bu) * 0.85F;
                    if (bAlpha > 0.02F) {
                        float bs = triggerU * (0.62F + 0.38F * triggerU);
                        float bx = Mth.lerp(bs, KICK_FOOT_X, ENTRY_WORLD_X);
                        float by = Mth.lerp(bs, KICK_FOOT_Y, ENTRY_WORLD_Y);
                        float bz = Mth.lerp(bs, KICK_FOOT_Z, ENTRY_WORLD_Z);
                        if (bz < camZ - 0.55F) {
                            poseStack.pushPose();
                            poseStack.translate(bx, by, bz);
                            float bRad = 0.36F + SkyblockIntroTimeline.easeOutCubic(bu) * 2.15F;
                            drawGlowingOrbitRing(poseStack, bRad, 0.085F * (1.0F - bu * 0.35F), 0.0F, 0.0F,
                                    0.85F, 0.96F, 1.00F, bAlpha);
                            poseStack.popPose();
                        }
                    }
                }
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
        }

        RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);
        poseStack.pushPose();
        try {
            poseStack.translate(mx, my, mz);
            poseStack.mulPose(Axis.YP.rotationDegrees(spinY));
            poseStack.mulPose(Axis.XP.rotationDegrees(spinX));
            poseStack.mulPose(Axis.ZP.rotationDegrees(spinZ));
            poseStack.scale(scaleX / 0.56F, scaleY / 0.56F, scaleZ / 0.56F);
            SkyblockIntroMaggotModel.renderMaggot(poseStack, buffers, t, wriggle, curl, 0.56F, true);
        } finally {
            poseStack.popPose();
        }
    }

    /** 屏幕周缘 360° 径向速度线（基于地球球心 NDC 投影与屏幕宽高比）。 */
    private static void renderDiveSpeedLinesScreenLocked(Matrix4f worldViewMat, float t) {
        boolean corePlunge = t >= SkyblockIntroTimeline.CORE_DIVE_START;
        float alpha;
        if (!corePlunge) {
            float rushU = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.COMET_SHOT_START, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME);
            alpha = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(rushU, 0.0F, 0.14F))
                    * (1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME - 0.06F, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME + 0.08F)));
        } else {
            float plungeU = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CORE_DIVE_START + 0.65F, SkyblockIntroTimeline.ACT2_END - 0.10F);
            alpha = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(plungeU, 0.0F, 0.28F))
                    * (1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(plungeU, 0.78F, 1.0F))) * 0.72F;
        }
        if (alpha <= 0.02F) {
            return;
        }

        SCRATCH_V4_B.set(EARTH_X, EARTH_Y, EARTH_Z, 1.0F).mul(worldViewMat);
        float viewDist = -SCRATCH_V4_B.z();
        if (viewDist <= 0.25F) {
            return;
        }
        SCRATCH_V4.set(SCRATCH_V4_B).mul(SCRATCH_PERSP);
        if (SCRATCH_V4.w() <= 0.05F) {
            return;
        }
        float centerNdcX = SCRATCH_V4.x() / SCRATCH_V4.w();
        float centerNdcY = SCRATCH_V4.y() / SCRATCH_V4.w();

        float aspect = Math.max(0.5F, SCRATCH_PERSP.m11() / Math.max(1e-4F, SCRATCH_PERSP.m00()));
        float refRadius = corePlunge ? 1.10F : SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS;
        float earthRadY = (refRadius / viewDist) * SCRATCH_PERSP.m11();
        float safeBase = corePlunge
                ? Mth.clamp(earthRadY * 0.85F + 0.14F, 0.50F, 0.72F)
                : Mth.clamp(earthRadY * 1.12F + 0.08F, 0.38F, 0.70F);

        SCRATCH_IDENTITY.identity();
        RenderSystem.setProjectionMatrix(SCRATCH_IDENTITY, VertexSorting.DISTANCE_TO_ORIGIN);

        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < 48; i++) {
            double ang = (Math.PI * 2.0D * i) / 48.0D + (i % 3) * 0.035D;
            float ca = (float) Math.cos(ang);
            float sa = (float) Math.sin(ang);
            float dirX = ca / aspect;
            float dirY = sa;
            float edgeScaleX = Math.abs(dirX) > 1e-4F ? (1.05F / Math.abs(dirX)) : 99.0F;
            float edgeScaleY = Math.abs(dirY) > 1e-4F ? (1.05F / Math.abs(dirY)) : 99.0F;
            float screenEdgeR = Math.min(edgeScaleX, edgeScaleY);
            float perpX = -sa / aspect;
            float perpY = ca;

            float speed = corePlunge ? 4.8F : 4.2F;
            float pulse = (t * speed + i * 0.217F) % 1.0F;
            float rushOut = pulse * pulse;
            float startMin = Math.min(safeBase, screenEdgeR * 0.62F);
            float rInner = Mth.lerp(rushOut, startMin, screenEdgeR * 0.96F) + (i % 4) * 0.045F;
            float streakLen = (0.34F + (i % 3) * 0.16F) * (0.65F + 0.55F * pulse);
            float rOuter = Math.max(rInner + streakLen, screenEdgeR * 1.15F);
            float halfW = ((i % 4 == 0) ? 0.0068F : ((i % 2 == 0) ? 0.0044F : 0.0028F)) * (0.70F + 0.45F * pulse);

            float env = (float) Math.sin(pulse * Math.PI);
            float aOuter = alpha * env * ((i % 4 == 0) ? 0.85F : 0.56F);
            float rCol, gCol, bCol, tipR, tipG, tipB;
            if (corePlunge) {
                rCol = 1.00F;
                gCol = (i % 3 == 0) ? 0.94F : 0.74F;
                bCol = (i % 3 == 0) ? 0.72F : 0.28F;
                tipR = 1.00F; tipG = 0.62F; tipB = 0.18F;
            } else {
                rCol = (i % 3 == 0) ? 0.96F : 0.60F;
                gCol = (i % 3 == 0) ? 0.99F : 0.92F;
                bCol = 1.00F;
                tipR = 0.45F; tipG = 0.88F; tipB = 1.00F;
            }

            float tipX = centerNdcX + dirX * rInner;
            float tipY = centerNdcY + dirY * rInner;
            float outX = centerNdcX + dirX * rOuter;
            float outY = centerNdcY + dirY * rOuter;

            buf.vertex(SCRATCH_IDENTITY, outX - perpX * halfW, outY - perpY * halfW, 0.0F).color(rCol, gCol, bCol, aOuter).endVertex();
            buf.vertex(SCRATCH_IDENTITY, outX + perpX * halfW, outY + perpY * halfW, 0.0F).color(rCol, gCol, bCol, aOuter).endVertex();
            buf.vertex(SCRATCH_IDENTITY, tipX, tipY, 0.0F).color(tipR, tipG, tipB, 0.0F).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        RenderSystem.setProjectionMatrix(SCRATCH_PERSP, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    private static void renderKickImpactVfx(PoseStack poseStack, float t, float kx, float ky, float kz) {
        float age = t - SkyblockIntroTimeline.GOOSE_KICK_TIME;
        if (age < 0.0F || age > 0.52F) {
            return;
        }
        float u = SkyblockIntroTimeline.easeOutCubic(age / 0.52F);
        float alpha = 1.0F - u;

        poseStack.pushPose();
        try {
            poseStack.translate(kx, ky, kz);
            RenderSystem.enableBlend();
            setAdditiveBlend();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();

            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, GLOW_SOFT);
            Matrix4f mat = poseStack.last().pose();
            float s = 0.80F + u * 1.35F;
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
            addTexturedQuad(buf, mat, -s, -s, 0, s, -s, 0, s, s, 0, -s, s, 0,
                    0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 0.95F, 0.74F, alpha * 0.96F);
            BufferUploader.drawWithShader(buf.end());

            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            SCRATCH_AXIS.set(KICK_DIR_X, KICK_DIR_Y, KICK_DIR_Z).normalize();
            SCRATCH_QUAT.identity().rotationTo(0.0F, 0.0F, 1.0F, SCRATCH_AXIS.x(), SCRATCH_AXIS.y(), SCRATCH_AXIS.z());
            poseStack.mulPose(SCRATCH_QUAT);
            Matrix4f kickMat = poseStack.last().pose();
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i < 12; i++) {
                double ang = (Math.PI * 2.0D * i) / 12.0D + 0.14D;
                float ca = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                float px = -sn, py = ca;
                float len = (0.35F + u * 1.45F) * ((i % 2 == 0) ? 1.15F : 0.72F);
                float hw = ((i % 2 == 0) ? 0.065F : 0.036F) * (1.0F - u * 0.55F);
                buf.vertex(kickMat, -px * hw, -py * hw, 0.0F).color(1.0F, 0.98F, 0.86F, alpha * 0.96F).endVertex();
                buf.vertex(kickMat,  px * hw,  py * hw, 0.0F).color(1.0F, 0.98F, 0.86F, alpha * 0.96F).endVertex();
                buf.vertex(kickMat, ca * len, sn * len, 0.0F).color(1.0F, 0.78F, 0.34F, 0.0F).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
            if (age < 0.24F) {
                float ru = SkyblockIntroTimeline.easeOutCubic(age / 0.24F);
                float ra = (1.0F - ru) * (1.0F - ru) * 0.92F;
                drawGlowingOrbitRing(poseStack, 0.14F + ru * 0.85F, 0.022F * (1.0F - ru * 0.5F),
                        0.0F, 0.0F, 1.0F, 0.95F, 0.74F, ra);
            }
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            poseStack.popPose();
        }
    }

    /** 渲染星蛆高速飞行的抛物面激波罩、轴向尾丝与柔光尾焰。 */
    private static void renderStraightCometTail(PoseStack poseStack,
                                                float sx, float sy, float sz,
                                                float hx, float hy, float hz,
                                                float t, float intensity) {
        if (intensity <= 0.01F) {
            return;
        }
        float dx = hx - sx;
        float dy = hy - sy;
        float dz = hz - sz;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.05F) {
            return;
        }
        float dirX = dx / len;
        float dirY = dy / len;
        float dirZ = dz / len;

        // 构造正交于飞行轴的两条单位基底 (u1, u2)
        float refX = Math.abs(dirY) < 0.9F ? 0.0F : 1.0F;
        float refY = Math.abs(dirY) < 0.9F ? 1.0F : 0.0F;
        float refZ = 0.0F;
        float u1x = dirY * refZ - dirZ * refY;
        float u1y = dirZ * refX - dirX * refZ;
        float u1z = dirX * refY - dirY * refX;
        float u1l = Math.max(1e-4F, (float) Math.sqrt(u1x * u1x + u1y * u1y + u1z * u1z));
        u1x /= u1l; u1y /= u1l; u1z /= u1l;
        float u2x = dirY * u1z - dirZ * u1y;
        float u2y = dirZ * u1x - dirX * u1z;
        float u2z = dirX * u1y - dirY * u1x;

        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        Matrix4f mat = poseStack.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        // 1. 抛物面激波罩
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int radialSegs = 24;
        int rings = 6;
        float noseAdvance = 0.24F;
        float coneLen = Math.min(len * 0.65F, 1.85F);
        float maxConeR = 0.56F;
        for (int r = 0; r < rings; r++) {
            float f0 = r / (float) rings;
            float f1 = (r + 1) / (float) rings;
            float d0 = noseAdvance - f0 * coneLen;
            float d1 = noseAdvance - f1 * coneLen;
            float rad0 = maxConeR * (float) Math.sqrt(f0);
            float rad1 = maxConeR * (float) Math.sqrt(f1);
            float a0 = (float) Math.sin(f0 * Math.PI) * (1.0F - f0 * 0.45F) * 0.34F * intensity;
            float a1 = (float) Math.sin(f1 * Math.PI) * (1.0F - f1 * 0.45F) * 0.34F * intensity;
            float r0Col = Mth.lerp(f0, 0.96F, 0.36F);
            float g0Col = Mth.lerp(f0, 0.99F, 0.88F);
            float r1Col = Mth.lerp(f1, 0.96F, 0.36F);
            float g1Col = Mth.lerp(f1, 0.99F, 0.88F);

            float c0x = hx + dirX * d0, c0y = hy + dirY * d0, c0z = hz + dirZ * d0;
            float c1x = hx + dirX * d1, c1y = hy + dirY * d1, c1z = hz + dirZ * d1;
            for (int j = 0; j < radialSegs; j++) {
                double th0 = (Math.PI * 2.0D * j) / radialSegs;
                double th1 = (Math.PI * 2.0D * (j + 1)) / radialSegs;
                float ca0 = (float) Math.cos(th0), sa0 = (float) Math.sin(th0);
                float ca1 = (float) Math.cos(th1), sa1 = (float) Math.sin(th1);
                float n0x = u1x * ca0 + u2x * sa0, n0y = u1y * ca0 + u2y * sa0, n0z = u1z * ca0 + u2z * sa0;
                float n1x = u1x * ca1 + u2x * sa1, n1y = u1y * ca1 + u2y * sa1, n1z = u1z * ca1 + u2z * sa1;

                float p00x = c0x + n0x * rad0, p00y = c0y + n0y * rad0, p00z = c0z + n0z * rad0;
                float p01x = c0x + n1x * rad0, p01y = c0y + n1y * rad0, p01z = c0z + n1z * rad0;
                float p10x = c1x + n0x * rad1, p10y = c1y + n0y * rad1, p10z = c1z + n0z * rad1;
                float p11x = c1x + n1x * rad1, p11y = c1y + n1y * rad1, p11z = c1z + n1z * rad1;

                buf.vertex(mat, p00x, p00y, p00z).color(r0Col, g0Col, 1.0F, a0).endVertex();
                buf.vertex(mat, p01x, p01y, p01z).color(r0Col, g0Col, 1.0F, a0).endVertex();
                buf.vertex(mat, p11x, p11y, p11z).color(r1Col, g1Col, 1.0F, a1).endVertex();
                buf.vertex(mat, p00x, p00y, p00z).color(r0Col, g0Col, 1.0F, a0).endVertex();
                buf.vertex(mat, p11x, p11y, p11z).color(r1Col, g1Col, 1.0F, a1).endVertex();
                buf.vertex(mat, p10x, p10y, p10z).color(r1Col, g1Col, 1.0F, a1).endVertex();
            }
        }

        // 2. 平行飞行轴的等离子尾丝
        for (int i = 0; i < 16; i++) {
            double ang = (Math.PI * 2.0D * i) / 16.0D + t * 2.4D;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float rad = 0.14F + (i % 4) * 0.085F;
            float ox = (u1x * ca + u2x * sa) * rad;
            float oy = (u1y * ca + u2y * sa) * rad;
            float oz = (u1z * ca + u2z * sa) * rad;
            float phase = (t * 6.0F + i * 0.237F) % 1.0F;
            float distHead = phase * Math.min(len * 0.78F, 2.2F);
            float segLen = 0.42F + (i % 3) * 0.22F;
            float x0 = hx - dirX * distHead + ox;
            float y0 = hy - dirY * distHead + oy;
            float z0 = hz - dirZ * distHead + oz;
            float x1 = x0 - dirX * segLen;
            float y1 = y0 - dirY * segLen;
            float z1 = z0 - dirZ * segLen;
            float px = -u1x * sa + u2x * ca;
            float py = -u1y * sa + u2y * ca;
            float pz = -u1z * sa + u2z * ca;
            float hw = 0.014F;
            float fa = (1.0F - phase) * (float) Math.sin(phase * Math.PI) * 0.78F * intensity;
            buf.vertex(mat, x0 - px * hw, y0 - py * hw, z0 - pz * hw).color(0.92F, 0.98F, 1.0F, fa).endVertex();
            buf.vertex(mat, x0 + px * hw, y0 + py * hw, z0 + pz * hw).color(0.92F, 0.98F, 1.0F, fa).endVertex();
            buf.vertex(mat, x1, y1, z1).color(0.38F, 0.88F, 1.0F, 0.0F).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());

        // 3. 面向相机的柔光尾焰
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLOW_SOFT);
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        int puffs = 14;
        for (int i = 0; i < puffs; i++) {
            float f = i / (float) (puffs - 1); // 0=紧贴星蛆后方, 1=尾端
            float dist = f * Math.min(len * 0.85F, 3.2F);
            float px = hx - dirX * dist;
            float py = hy - dirY * dist;
            float pz = hz - dirZ * dist;
            float size = Mth.lerp(f, 1.18F, 0.34F);
            float a = (1.0F - f) * (1.0F - f) * 0.42F * intensity;
            float cr = Mth.lerp(f, 0.88F, 0.34F);
            float cg = Mth.lerp(f, 0.97F, 0.82F);
            addBillboardGlow(buf, mat, px, py, pz, rx, ry, rz, ux, uy, uz, size, cr, cg, 1.0F, a);
        }
        BufferUploader.drawWithShader(buf.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    /** 地球背面贯通爆发特效（位于地球背面后方，经深度测试从轮廓边缘喷出）。 */
    private static void renderBacksidePierceBurst(PoseStack poseStack, float t) {
        float age = t - SkyblockIntroTimeline.MAGGOT_EXIT_TIME;
        if (age < 0.0F || age > 1.05F) {
            return;
        }
        float burstU = SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, age / 0.55F));
        float fade = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(age, 0.30F, 1.05F));
        if (fade <= 0.01F) {
            return;
        }

        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        poseStack.pushPose();
        try {
            poseStack.translate(EARTH_X, EARTH_Y, EARTH_Z - SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS - 0.55F);
            Matrix4f mat = poseStack.last().pose();
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();

            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, GLOW_SOFT);
            float haloR = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (1.35F + burstU * 1.45F);
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
            addTexturedQuad(buf, mat, -haloR, -haloR, 0, haloR, -haloR, 0, haloR, haloR, 0, -haloR, haloR, 0,
                    0.0F, 1.0F, 1.0F, 0.0F, 1.00F, 0.56F, 0.16F, fade * 0.90F);
            float innerR = haloR * 0.72F;
            addTexturedQuad(buf, mat, -innerR, -innerR, 0.02F, innerR, -innerR, 0.02F, innerR, innerR, 0.02F, -innerR, innerR, 0.02F,
                    0.0F, 1.0F, 1.0F, 0.0F, 1.00F, 0.96F, 0.80F, fade * 0.86F);
            BufferUploader.drawWithShader(buf.end());

            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i < 12; i++) {
                double ang = (Math.PI * 2.0D * i) / 12.0D + 0.18D;
                float ca = (float) Math.cos(ang);
                float sa = (float) Math.sin(ang);
                float px = -sa, py = ca;
                float rIn = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * 0.85F;
                float rOut = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * ((i % 2 == 0 ? 2.55F : 2.00F) * (0.45F + 0.55F * burstU));
                float hw = (i % 2 == 0 ? 0.34F : 0.20F) * (1.0F - burstU * 0.30F);
                float aIn = fade * (i % 2 == 0 ? 0.90F : 0.65F);
                buf.vertex(mat, ca * rIn - px * hw, sa * rIn - py * hw, 0.01F).color(1.00F, 0.94F, 0.72F, aIn).endVertex();
                buf.vertex(mat, ca * rIn + px * hw, sa * rIn + py * hw, 0.01F).color(1.00F, 0.94F, 0.72F, aIn).endVertex();
                buf.vertex(mat, ca * rOut, sa * rOut, 0.01F).color(1.00F, 0.44F, 0.10F, 0.0F).endVertex();
            }
            for (int i = 0; i < 18; i++) {
                double ang = (Math.PI * 2.0D * i) / 18.0D + (i % 3) * 0.13D;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                float px = -sa, py = ca;
                float rStart = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (0.95F + burstU * (0.85F + (i % 4) * 0.38F));
                float len = 0.65F + (i % 3) * 0.42F;
                float hw = 0.055F * (1.0F - burstU * 0.45F);
                float zBack = -0.35F - burstU * (1.8F + (i % 5) * 0.55F);
                float a = fade * 0.92F;
                buf.vertex(mat, ca * (rStart + len) - px * hw, sa * (rStart + len) - py * hw, zBack).color(1.00F, 0.90F, 0.58F, a).endVertex();
                buf.vertex(mat, ca * (rStart + len) + px * hw, sa * (rStart + len) + py * hw, zBack).color(1.00F, 0.90F, 0.58F, a).endVertex();
                buf.vertex(mat, ca * rStart, sa * rStart, zBack + 0.6F).color(1.00F, 0.36F, 0.06F, 0.0F).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());

            if (age < 0.58F) {
                float ru = SkyblockIntroTimeline.easeOutCubic(age / 0.58F);
                float rad = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (1.02F + ru * 2.15F);
                float a = (1.0F - ru) * (1.0F - ru) * 0.92F;
                drawGlowingOrbitRing(poseStack, rad, 0.032F * (1.0F - ru * 0.5F), 0.0F, 0.0F, 1.00F, 0.86F, 0.50F, a);
            }
        } finally {
            poseStack.popPose();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
        }
    }

    /** 渲染地球系统：四层同心结构（地壳板块、熔岩地幔、液态外核、实体内核）、碎屑、电弧、核心日冕与冲击波环。 */
    private static void renderEarthSystemInWorld(
            PoseStack poseStack,
            SkyblockIntroPlanetA1 scene,
            float t,
            float viewImpX,
            float viewImpY,
            float viewImpZ
    ) {
        boolean impacted = t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME;
        boolean shattered = t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME;
        float crackProgress = impacted
                ? SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.MAGGOT_IMPACT_TIME, SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.08F))
                : 0.0F;
        float blackCrack = impacted
                ? SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.BLACK_CRACK_START, SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.04F))
                : 0.0F;
        float shatterU = shattered
                ? SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME, SkyblockIntroTimeline.CORE_DIVE_START)
                : 0.0F;
        float diveLinear = shattered
                ? SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CORE_DIVE_START, SkyblockIntroTimeline.ACT2_END)
                : 0.0F;
        float gentleDrift = diveLinear * diveLinear * 0.45F;
        float dotZoom = SkyblockIntroTimeline.easeInQuart(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.DOT_ZOOM_START, SkyblockIntroTimeline.ACT2_END));

        poseStack.pushPose();
        try {
            poseStack.translate(EARTH_X, EARTH_Y, EARTH_Z);
            poseStack.mulPose(Axis.ZP.rotationDegrees(PLANET_TILT_Z));
            poseStack.mulPose(Axis.XP.rotationDegrees(PLANET_TILT_X));
            poseStack.mulPose(Axis.YP.rotationDegrees(planetYawDeg(t)));

            renderA1TectonicPlates(poseStack, scene, t, crackProgress, blackCrack, shatterU, gentleDrift,
                    viewImpX, viewImpY, viewImpZ);

            if (shattered) {
                renderInnerMantleChunks(poseStack, scene, t, shatterU, gentleDrift);
                renderSolidInnerCore(poseStack, scene, t, shatterU, diveLinear);
                renderLiquidOuterCore(poseStack, t, shatterU, diveLinear);
                renderDebrisShards(poseStack, scene, shatterU, gentleDrift);
                renderShatterCoreArcs(poseStack, t, shatterU, diveLinear);
            }

            renderCenterSurvivingStarlight(poseStack, shatterU, diveLinear, dotZoom, t);

            if (shattered) {
                renderOrbitalRings(poseStack, t, shatterU, gentleDrift, diveLinear);
            }
        } finally {
            poseStack.popPose();
        }
    }

    private static void renderSurfaceImpactBlast(
            PoseStack poseStack, float t, float eventTime,
            float wx, float wy, float wz,
            float nx, float ny, float nz,
            float scaleBoost
    ) {
        float age = t - eventTime;
        if (age < 0.0F || age > 1.70F) {
            return;
        }
        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        poseStack.pushPose();
        try {
            poseStack.translate(wx + nx * 0.10F, wy + ny * 0.10F, wz + nz * 0.10F);
            SCRATCH_AXIS.set(nx, ny, nz).normalize();
            SCRATCH_QUAT.identity().rotationTo(0.0F, 0.0F, 1.0F, SCRATCH_AXIS.x(), SCRATCH_AXIS.y(), SCRATCH_AXIS.z());
            poseStack.mulPose(SCRATCH_QUAT);

            float coreFade = 1.0F - SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(age, 0.0F, 1.25F));
            if (coreFade > 0.01F) {
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, GLOW_SOFT);
                Matrix4f mat = poseStack.last().pose();
                float s = (1.50F + age * 1.40F) * scaleBoost;
                Tesselator tess = Tesselator.getInstance();
                BufferBuilder buf = tess.getBuilder();
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
                addTexturedQuad(buf, mat, -s, -s, 0.05F, s, -s, 0.05F, s, s, 0.05F, -s, s, 0.05F,
                        0.0F, 1.0F, 1.0F, 0.0F, 1.00F, 0.80F, 0.42F, coreFade * 0.96F);
                BufferUploader.drawWithShader(buf.end());
            }

            if (age < 0.65F) {
                float su = SkyblockIntroTimeline.easeOutCubic(age / 0.65F);
                float sa = (1.0F - su) * (1.0F - su);
                Matrix4f mat = poseStack.last().pose();
                Tesselator tess = Tesselator.getInstance();
                BufferBuilder buf = tess.getBuilder();
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i < 10; i++) {
                    double ang = (Math.PI * 2.0D * i) / 10.0D + 0.25D;
                    float ca = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                    float px = -sn, py = ca;
                    float len = (0.65F + su * 2.40F) * ((i % 2 == 0) ? 1.15F : 0.72F) * scaleBoost;
                    float hw = ((i % 2 == 0) ? 0.14F : 0.08F) * (1.0F - su * 0.45F);
                    buf.vertex(mat, -px * hw, -py * hw, 0.06F).color(1.00F, 0.96F, 0.82F, sa * 0.95F).endVertex();
                    buf.vertex(mat,  px * hw,  py * hw, 0.06F).color(1.00F, 0.96F, 0.82F, sa * 0.95F).endVertex();
                    buf.vertex(mat, ca * len, sn * len, 0.06F).color(1.00F, 0.44F, 0.10F, 0.0F).endVertex();
                }
                BufferUploader.drawWithShader(buf.end());
            }
            if (age < 0.42F) {
                RenderSystem.setShader(GameRenderer::getPositionColorShader);
                float ru = SkyblockIntroTimeline.easeOutCubic(age / 0.42F);
                float radius = (0.28F + ru * 2.55F) * scaleBoost;
                float alpha = (1.0F - ru) * (1.0F - ru) * 0.92F;
                drawGlowingOrbitRing(poseStack, radius, 0.024F * (1.0F - ru * 0.5F), 0.0F, 0.0F, 1.00F, 0.84F, 0.46F, alpha);
            }
        } finally {
            poseStack.popPose();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
        }
    }

    /** 计算垂直于相机视线轴的侧向飞散单位向量，敞开正中内核视野。 */
    private static void computeLateralSplashDir(
            float dx, float dy, float dz, float seed01,
            float camAxisX, float camAxisY, float camAxisZ,
            Vector3f out
    ) {
        float dot = dx * camAxisX + dy * camAxisY + dz * camAxisZ;
        float px = dx - camAxisX * dot;
        float py = dy - camAxisY * dot;
        float pz = dz - camAxisZ * dot;
        float plen = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (plen > 0.12F) {
            out.set(px / plen, py / plen, pz / plen);
            return;
        }
        // 极轴碎块回退：构造正交于视线轴的确定性周向方向
        float ax = Math.abs(camAxisY) < 0.9F ? 0.0F : 1.0F;
        float ay = Math.abs(camAxisY) < 0.9F ? 1.0F : 0.0F;
        float az = 0.0F;
        float u1x = ay * camAxisZ - az * camAxisY;
        float u1y = az * camAxisX - ax * camAxisZ;
        float u1z = ax * camAxisY - ay * camAxisX;
        float u1l = Math.max(1e-4F, (float) Math.sqrt(u1x * u1x + u1y * u1y + u1z * u1z));
        u1x /= u1l; u1y /= u1l; u1z /= u1l;
        float u2x = camAxisY * u1z - camAxisZ * u1y;
        float u2y = camAxisZ * u1x - camAxisX * u1z;
        float u2z = camAxisX * u1y - camAxisY * u1x;
        double ang = seed01 * Math.PI * 2.0D;
        float ca = (float) Math.cos(ang);
        float sa = (float) Math.sin(ang);
        out.set(u1x * ca + u2x * sa, u1y * ca + u2y * sa, u1z * ca + u2z * sa).normalize();
    }

    private static void renderA1TectonicPlates(
            PoseStack poseStack,
            SkyblockIntroPlanetA1 scene,
            float t,
            float crackProgress,
            float blackCrack,
            float shatterU,
            float splashAccel,
            float viewImpX,
            float viewImpY,
            float viewImpZ
    ) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.setShaderTexture(0, PLANET_ALBEDO);

        ShaderInstance shader = SkyblockIntroShaders.getPlanetShader();
        boolean useCustom = (shader != null);
        if (useCustom) {
            shader.safeGetUniform("TimeSec").set(t);
            shader.safeGetUniform("CrackProgress").set(shatterU > 0.0F ? 1.0F : crackProgress);
            shader.safeGetUniform("BlackCrack").set(shatterU > 0.0F ? 0.0F : blackCrack);
            shader.safeGetUniform("ShatterAmount").set(shatterU);
            shader.safeGetUniform("ImpactDir").set(viewImpX, viewImpY, viewImpZ);
            RenderSystem.setShader(() -> shader);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        }

        // 视线轴在行星局部坐标中的方向（正交 normal 矩阵第 2 列对应视角 +Z）
        Matrix3f planetNorm = poseStack.last().normal();
        float camAxisX = planetNorm.m02();
        float camAxisY = planetNorm.m12();
        float camAxisZ = planetNorm.m22();

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        VertexFormat fmt = useCustom
                ? DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL
                : DefaultVertexFormat.POSITION_TEX_COLOR;

        for (SkyblockIntroPlanetA1.TectonicPlate plate : scene.plates) {
            float axisDot = plate.dirX * camAxisX + plate.dirY * camAxisY + plate.dirZ * camAxisZ;
            float axisProx = Math.abs(axisDot);
            float pierceDelay = (1.0F - axisProx) * 0.16F + plate.waveDelay * 0.08F;
            float localU = Math.max(0.0F, shatterU - pierceDelay);
            float tx = 0.0F, ty = 0.0F, tz = 0.0F;
            float spinDeg = 0.0F;

            if (localU > 0.0F) {
                float tierDistBoost = (plate.layerTier == 0) ? 1.24F : ((plate.layerTier == 1) ? 0.96F : 0.72F);
                float slowExpand = (SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, localU * 1.15F)) * 2.15F
                        + localU * 1.15F + splashAccel * 2.8F) * plate.speedScale * tierDistBoost;
                tx = plate.dirX * slowExpand;
                ty = plate.dirY * slowExpand;
                tz = plate.dirZ * slowExpand;

                float craterPeel = Math.max(0.0F, axisDot) * (slowExpand * 0.78F + splashAccel * 3.2F);
                if (craterPeel > 0.001F) {
                    computeLateralSplashDir(plate.dirX, plate.dirY, plate.dirZ, plate.seed01,
                            camAxisX, camAxisY, camAxisZ, SCRATCH_VEC);
                    tx += SCRATCH_VEC.x() * craterPeel;
                    ty += SCRATCH_VEC.y() * craterPeel;
                    tz += SCRATCH_VEC.z() * craterPeel;
                }
                spinDeg = (float) Math.pow(localU, 0.88D) * plate.spinSpeedDeg * 1.25F
                        + splashAccel * plate.spinSpeedDeg * 4.5F;
            } else if (blackCrack > 0.02F) {
                float swell = blackCrack * blackCrack * (plate.layerTier == 0 ? 0.068F : 0.036F)
                        + (float) Math.sin(t * 72.0F + plate.seed01 * 20.0F) * blackCrack * 0.012F;
                tx = plate.dirX * swell;
                ty = plate.dirY * swell;
                tz = plate.dirZ * swell;
            }

            poseStack.pushPose();
            poseStack.translate(tx, ty, tz);
            if (Math.abs(spinDeg) > 1e-3F) {
                poseStack.translate(plate.centerX, plate.centerY, plate.centerZ);
                SCRATCH_AXIS.set(plate.spinAxisX, plate.spinAxisY, plate.spinAxisZ);
                SCRATCH_QUAT.identity().fromAxisAngleDeg(SCRATCH_AXIS, spinDeg);
                poseStack.mulPose(SCRATCH_QUAT);
                poseStack.translate(-plate.centerX, -plate.centerY, -plate.centerZ);
            }

            Matrix4f mat = poseStack.last().pose();
            Matrix3f normMat = poseStack.last().normal();

            buf.begin(VertexFormat.Mode.TRIANGLES, fmt);
            for (SkyblockIntroPlanetA1.Tri tri : plate.outerTris) {
                emitPlanetTri(buf, mat, normMat, tri, 0.0F, plate.seed01, 1.0F, useCustom);
            }
            if (shatterU > 0.0F || blackCrack > 0.02F) {
                for (SkyblockIntroPlanetA1.Tri tri : plate.wallTris) {
                    emitPlanetTri(buf, mat, normMat, tri, 1.0F, plate.seed01, 1.0F, useCustom);
                }
                for (SkyblockIntroPlanetA1.Tri tri : plate.innerTris) {
                    emitPlanetTri(buf, mat, normMat, tri, 1.0F, plate.seed01, 1.0F, useCustom);
                }
            }
            BufferUploader.drawWithShader(buf.end());
            poseStack.popPose();
        }
    }

    /** 渲染 76 块内部岩块（中层熔岩地幔与贴核晶屑）。 */
    private static void renderInnerMantleChunks(
            PoseStack poseStack,
            SkyblockIntroPlanetA1 scene,
            float t,
            float shatterU,
            float splashAccel
    ) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.setShaderTexture(0, PLANET_ALBEDO);

        ShaderInstance shader = SkyblockIntroShaders.getPlanetShader();
        boolean useCustom = (shader != null);
        if (useCustom) {
            shader.safeGetUniform("TimeSec").set(t);
            shader.safeGetUniform("CrackProgress").set(1.0F);
            shader.safeGetUniform("BlackCrack").set(0.0F);
            shader.safeGetUniform("ShatterAmount").set(shatterU);
            RenderSystem.setShader(() -> shader);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        }

        Matrix3f planetNorm = poseStack.last().normal();
        float camAxisX = planetNorm.m02();
        float camAxisY = planetNorm.m12();
        float camAxisZ = planetNorm.m22();

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        VertexFormat fmt = useCustom
                ? DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL
                : DefaultVertexFormat.POSITION_TEX_COLOR;

        for (SkyblockIntroPlanetA1.MantleChunk chunk : scene.innerChunks) {
            boolean isCore = chunk.surfaceKind < 0.75F;
            float axisDot = chunk.dirX * camAxisX + chunk.dirY * camAxisY + chunk.dirZ * camAxisZ;
            float pierceDelay = (1.0F - Math.abs(axisDot)) * 0.12F + chunk.waveDelay * 0.10F;
            float localU = Math.max(0.0F, shatterU - pierceDelay);
            if (localU <= 0.0F) {
                continue;
            }
            float layerStretch = isCore ? 0.34F : 1.05F;
            float slowExpand = (SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, localU * 1.05F)) * 1.45F
                    + localU * 0.72F + splashAccel * (isCore ? 0.65F : 1.85F)) * chunk.speedScale * layerStretch;
            float tx = chunk.dirX * slowExpand;
            float ty = chunk.dirY * slowExpand;
            float tz = chunk.dirZ * slowExpand;

            float coreWindow = (!isCore && axisDot > 0.38F)
                    ? (axisDot * (1.25F * SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, localU * 1.2F)) + splashAccel * 1.6F))
                    : 0.0F;
            if (coreWindow > 0.001F) {
                computeLateralSplashDir(chunk.dirX, chunk.dirY, chunk.dirZ, chunk.seed01,
                        camAxisX, camAxisY, camAxisZ, SCRATCH_VEC);
                tx += SCRATCH_VEC.x() * coreWindow;
                ty += SCRATCH_VEC.y() * coreWindow;
                tz += SCRATCH_VEC.z() * coreWindow;
            }
            float spinDeg = (float) Math.pow(localU, 0.90D) * chunk.spinSpeedDeg * 1.3F
                    + splashAccel * chunk.spinSpeedDeg * 4.0F;

            poseStack.pushPose();
            poseStack.translate(tx, ty, tz);
            if (Math.abs(spinDeg) > 1e-3F) {
                poseStack.translate(chunk.centerX, chunk.centerY, chunk.centerZ);
                SCRATCH_AXIS.set(chunk.spinAxisX, chunk.spinAxisY, chunk.spinAxisZ);
                SCRATCH_QUAT.identity().fromAxisAngleDeg(SCRATCH_AXIS, spinDeg);
                poseStack.mulPose(SCRATCH_QUAT);
                poseStack.translate(-chunk.centerX, -chunk.centerY, -chunk.centerZ);
            }

            Matrix4f mat = poseStack.last().pose();
            Matrix3f normMat = poseStack.last().normal();
            buf.begin(VertexFormat.Mode.TRIANGLES, fmt);
            for (SkyblockIntroPlanetA1.Tri tri : chunk.tris) {
                emitPlanetTri(buf, mat, normMat, tri, chunk.surfaceKind, chunk.seed01, 1.0F, useCustom);
            }
            BufferUploader.drawWithShader(buf.end());
            poseStack.popPose();
        }
    }

    private static void emitPlanetTri(BufferBuilder buf, Matrix4f mat, Matrix3f normMat,
                                      SkyblockIntroPlanetA1.Tri tri, float surfaceKind,
                                      float seed01, float alpha, boolean useCustom) {
        if (useCustom) {
            buf.vertex(mat, tri.x0, tri.y0, tri.z0).uv(tri.u0, tri.v0).color(tri.f0, surfaceKind, seed01, alpha).normal(normMat, tri.nx0, tri.ny0, tri.nz0).endVertex();
            buf.vertex(mat, tri.x1, tri.y1, tri.z1).uv(tri.u1, tri.v1).color(tri.f1, surfaceKind, seed01, alpha).normal(normMat, tri.nx1, tri.ny1, tri.nz1).endVertex();
            buf.vertex(mat, tri.x2, tri.y2, tri.z2).uv(tri.u2, tri.v2).color(tri.f2, surfaceKind, seed01, alpha).normal(normMat, tri.nx2, tri.ny2, tri.nz2).endVertex();
        } else {
            float r = surfaceKind > 0.25F ? 0.35F : 1.0F;
            float g = surfaceKind > 0.25F ? 0.78F : 1.0F;
            float b = 1.0F;
            buf.vertex(mat, tri.x0, tri.y0, tri.z0).uv(tri.u0, tri.v0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, tri.x1, tri.y1, tri.z1).uv(tri.u1, tri.v1).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, tri.x2, tri.y2, tri.z2).uv(tri.u2, tri.v2).color(r, g, b, alpha).endVertex();
        }
    }

    /** 渲染 80 面 3D 实体内核球。 */
    private static void renderSolidInnerCore(
            PoseStack poseStack,
            SkyblockIntroPlanetA1 scene,
            float t,
            float shatterU,
            float diveLinear
    ) {
        if (shatterU <= 0.001F) {
            return;
        }
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.setShaderTexture(0, PLANET_ALBEDO);

        ShaderInstance shader = SkyblockIntroShaders.getPlanetShader();
        boolean useCustom = (shader != null);
        if (useCustom) {
            shader.safeGetUniform("TimeSec").set(t);
            shader.safeGetUniform("CrackProgress").set(1.0F);
            shader.safeGetUniform("BlackCrack").set(0.0F);
            shader.safeGetUniform("ShatterAmount").set(shatterU);
            RenderSystem.setShader(() -> shader);
        } else {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        }

        float pop = SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(shatterU, 0.0F, 0.14F));
        float pulse = 1.0F + 0.055F * (float) Math.sin(t * 7.8F) + diveLinear * diveLinear * 0.24F;
        float sc = Math.max(0.05F, pop * pulse);

        poseStack.pushPose();
        try {
            poseStack.mulPose(Axis.YP.rotationDegrees(t * 36.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(t * 22.0F));
            poseStack.scale(sc, sc, sc);

            Matrix4f mat = poseStack.last().pose();
            Matrix3f normMat = poseStack.last().normal();
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();
            VertexFormat fmt = useCustom
                    ? DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL
                    : DefaultVertexFormat.POSITION_TEX_COLOR;
            buf.begin(VertexFormat.Mode.TRIANGLES, fmt);
            for (SkyblockIntroPlanetA1.Tri tri : scene.innerCoreSphere) {
                emitPlanetTri(buf, mat, normMat, tri, 0.40F, 0.50F, 1.0F, useCustom);
            }
            BufferUploader.drawWithShader(buf.end());
        } finally {
            poseStack.popPose();
        }
    }

    /** 渲染液态外核：5 条旋绕炽金熔融流带与 36 枚熔液光团。 */
    private static void renderLiquidOuterCore(PoseStack poseStack, float t, float shatterU, float diveLinear) {
        if (shatterU <= 0.005F) {
            return;
        }
        float appear = SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(shatterU, 0.01F, 0.18F));
        float alpha = appear * (1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(diveLinear, 0.85F, 1.0F)));
        if (alpha <= 0.01F) {
            return;
        }

        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        int segs = 40;
        for (int ribbon = 0; ribbon < 5; ribbon++) {
            float tiltX = (ribbon - 2) * 34.0F + 18.0F;
            float tiltZ = ribbon * 44.0F - 24.0F;
            float spinSpeed = (ribbon % 2 == 0 ? 1.0F : -1.0F) * (46.0F + ribbon * 12.0F);
            float baseR = 0.94F + ribbon * 0.12F + shatterU * 0.16F + diveLinear * 0.12F;

            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(tiltZ));
            poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
            poseStack.mulPose(Axis.ZP.rotationDegrees(t * spinSpeed));
            Matrix4f mat = poseStack.last().pose();

            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (int s = 0; s < segs; s++) {
                double a0 = (Math.PI * 2.0D * s) / segs;
                double a1 = (Math.PI * 2.0D * (s + 1)) / segs;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
                float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float w0 = 0.65F + 0.35F * (float) Math.sin(a0 * 3.0D + t * 5.2D + ribbon * 1.7D);
                float w1 = 0.65F + 0.35F * (float) Math.sin(a1 * 3.0D + t * 5.2D + ribbon * 1.7D);
                float z0 = (float) Math.sin(a0 * 2.0D - t * 4.0D + ribbon) * 0.11F;
                float z1 = (float) Math.sin(a1 * 2.0D - t * 4.0D + ribbon) * 0.11F;

                float rMid0 = baseR + (w0 - 0.65F) * 0.16F;
                float rMid1 = baseR + (w1 - 0.65F) * 0.16F;
                float halfW0 = 0.085F * w0;
                float halfW1 = 0.085F * w1;
                float al0 = alpha * (0.28F + 0.42F * w0);
                float al1 = alpha * (0.28F + 0.42F * w1);

                // 外层琥珀金液态流带
                buf.vertex(mat, c0 * (rMid0 - halfW0), s0 * (rMid0 - halfW0), z0).color(1.00F, 0.72F, 0.12F, al0 * 0.25F).endVertex();
                buf.vertex(mat, c0 * rMid0,            s0 * rMid0,            z0).color(1.00F, 0.94F, 0.48F, al0).endVertex();
                buf.vertex(mat, c1 * rMid1,            s1 * rMid1,            z1).color(1.00F, 0.94F, 0.48F, al1).endVertex();
                buf.vertex(mat, c0 * (rMid0 - halfW0), s0 * (rMid0 - halfW0), z0).color(1.00F, 0.72F, 0.12F, al0 * 0.25F).endVertex();
                buf.vertex(mat, c1 * rMid1,            s1 * rMid1,            z1).color(1.00F, 0.94F, 0.48F, al1).endVertex();
                buf.vertex(mat, c1 * (rMid1 - halfW1), s1 * (rMid1 - halfW1), z1).color(1.00F, 0.72F, 0.12F, al1 * 0.25F).endVertex();

                buf.vertex(mat, c0 * rMid0,            s0 * rMid0,            z0).color(1.00F, 0.94F, 0.48F, al0).endVertex();
                buf.vertex(mat, c0 * (rMid0 + halfW0), s0 * (rMid0 + halfW0), z0).color(1.00F, 0.64F, 0.08F, al0 * 0.20F).endVertex();
                buf.vertex(mat, c1 * (rMid1 + halfW1), s1 * (rMid1 + halfW1), z1).color(1.00F, 0.64F, 0.08F, al1 * 0.20F).endVertex();
                buf.vertex(mat, c0 * rMid0,            s0 * rMid0,            z0).color(1.00F, 0.94F, 0.48F, al0).endVertex();
                buf.vertex(mat, c1 * (rMid1 + halfW1), s1 * (rMid1 + halfW1), z1).color(1.00F, 0.64F, 0.08F, al1 * 0.20F).endVertex();
                buf.vertex(mat, c1 * rMid1,            s1 * rMid1,            z1).color(1.00F, 0.94F, 0.48F, al1).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
            poseStack.popPose();
        }

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLOW_SOFT);
        Matrix4f mat = poseStack.last().pose();
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < 36; i++) {
            double lat = ((i % 7) - 3) * 0.26D;
            double lon = (Math.PI * 2.0D * i) / 36.0D + t * (1.35D + (i % 4) * 0.28D);
            float rad = 0.96F + (i % 5) * 0.11F + shatterU * 0.18F;
            float clat = (float) Math.cos(lat);
            float gx = (float) (Math.cos(lon) * clat) * rad;
            float gy = (float) Math.sin(lat) * rad;
            float gz = (float) (Math.sin(lon) * clat) * rad;
            float sz = (i % 3 == 0) ? 0.52F : 0.34F;
            float shimmer = 0.65F + 0.35F * (float) Math.sin(t * 9.0F + i * 1.7F);
            addBillboardGlow(buf, mat, gx, gy, gz, rx, ry, rz, ux, uy, uz,
                    sz, 1.00F, 0.78F, 0.18F, alpha * shimmer * 0.46F);
        }
        BufferUploader.drawWithShader(buf.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    /** 渲染核爆后向外扩散的主/次级羽化冲击波环。 */
    private static void renderOrbitalRings(PoseStack poseStack, float t,
                                           float shatterU, float splashAccel, float splashLinear) {
        float age = t - SkyblockIntroTimeline.WORLD_SHATTER_TIME;
        if (age <= 0.001F || age > 3.60F) {
            return;
        }
        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        if (age < 2.85F) {
            float u1 = Mth.clamp(age / 2.85F, 0.0F, 1.0F);
            float r1 = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (0.90F + SkyblockIntroTimeline.easeOutCubic(u1) * 7.8F + u1 * 3.8F);
            float w1 = 0.095F + u1 * 0.24F;
            float a1 = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(u1, 0.0F, 0.06F))
                    * (float) Math.pow(1.0F - u1, 1.45D) * 0.88F;
            if (a1 > 0.01F) {
                drawGlowingOrbitRing(poseStack, r1, w1, 34.0F, 18.0F + age * 12.0F, 1.00F, 0.96F, 0.86F, a1);
            }
        }

        float age2 = age - 0.14F;
        if (age2 > 0.0F && age2 < 3.25F) {
            float u2 = Mth.clamp(age2 / 3.25F, 0.0F, 1.0F);
            float r2 = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (0.78F + SkyblockIntroTimeline.easeOutCubic(u2) * 6.8F + u2 * 3.2F);
            float w2 = 0.11F + u2 * 0.26F;
            float a2 = SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(u2, 0.0F, 0.08F))
                    * (float) Math.pow(1.0F - u2, 1.35D) * 0.80F;
            if (a2 > 0.01F) {
                drawGlowingOrbitRing(poseStack, r2, w2, -38.0F, -24.0F - age2 * 9.0F, 1.00F, 0.56F, 0.16F, a2);
            }
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    /** 绘制三段羽化柔边光环（内羽化 → 亮核 → 外羽化）。 */
    private static void drawGlowingOrbitRing(PoseStack poseStack, float radius, float halfWidth,
                                             float tiltXDeg, float rotZDeg,
                                             float r, float g, float b, float alpha) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.XP.rotationDegrees(tiltXDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rotZDeg));
        Matrix4f mat = poseStack.last().pose();

        int segs = 96;
        float rInnerFade = Math.max(0.05F, radius - halfWidth * 1.85F);
        float rCoreIn = Math.max(0.05F, radius - halfWidth * 0.28F);
        float rCoreOut = radius + halfWidth * 0.28F;
        float rOuterFade = radius + halfWidth * 1.45F;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0D * i) / segs;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segs;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            // 内羽化拖尾 (0 -> alpha)
            buf.vertex(mat, c0 * rInnerFade, s0 * rInnerFade, 0).color(r, g, b, 0.0F).endVertex();
            buf.vertex(mat, c0 * rCoreIn,    s0 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rCoreIn,    s1 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c0 * rInnerFade, s0 * rInnerFade, 0).color(r, g, b, 0.0F).endVertex();
            buf.vertex(mat, c1 * rCoreIn,    s1 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rInnerFade, s1 * rInnerFade, 0).color(r, g, b, 0.0F).endVertex();
            // 锐利亮核 (alpha -> alpha)
            buf.vertex(mat, c0 * rCoreIn,    s0 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c0 * rCoreOut,   s0 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rCoreOut,   s1 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c0 * rCoreIn,    s0 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rCoreOut,   s1 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rCoreIn,    s1 * rCoreIn,    0).color(r, g, b, alpha).endVertex();
            // 外羽化前锋 (alpha -> 0)
            buf.vertex(mat, c0 * rCoreOut,   s0 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c0 * rOuterFade, s0 * rOuterFade, 0).color(r, g, b, 0.0F).endVertex();
            buf.vertex(mat, c1 * rOuterFade, s1 * rOuterFade, 0).color(r, g, b, 0.0F).endVertex();
            buf.vertex(mat, c0 * rCoreOut,   s0 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, c1 * rOuterFade, s1 * rOuterFade, 0).color(r, g, b, 0.0F).endVertex();
            buf.vertex(mat, c1 * rCoreOut,   s1 * rCoreOut,   0).color(r, g, b, alpha).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
        poseStack.popPose();
    }

    /** 渲染核爆初瞬的中心光球与径向光针。 */
    private static void renderAxialDetonationBurst(PoseStack poseStack, float t, float shatterU, float dotZoom) {
        float flareAlpha = 0.0F;
        if (t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.12F && t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 1.15F) {
            if (t < SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.08F) {
                flareAlpha = SkyblockIntroTimeline.easeOutCubic(
                        SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.12F, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.08F));
            } else {
                flareAlpha = 1.0F - SkyblockIntroTimeline.easeOutCubic(
                        SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.08F, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 1.15F));
            }
        }
        flareAlpha *= 0.92F;
        if (flareAlpha <= 0.01F) {
            return;
        }
        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        Matrix4f mat = poseStack.last().pose();
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLOW_SOFT);
        float coreSize = 8.5F + shatterU * 5.0F;
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
        addBillboardGlow(buf, mat, EARTH_X, EARTH_Y, EARTH_Z, rx, ry, rz, ux, uy, uz,
                coreSize * 1.45F, 1.00F, 0.56F, 0.16F, flareAlpha * 0.65F);
        addBillboardGlow(buf, mat, EARTH_X, EARTH_Y, EARTH_Z, rx, ry, rz, ux, uy, uz,
                coreSize * 0.62F, 1.00F, 0.96F, 0.82F, flareAlpha * 0.94F);
        BufferUploader.drawWithShader(buf.end());

        float rayFade = flareAlpha * (1.0F - SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.12F, SkyblockIntroTimeline.WORLD_SHATTER_TIME + 0.85F));
        if (rayFade > 0.02F) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            float rayReach = (4.2F + shatterU * 6.5F) * (0.45F + 0.55F * rayFade);
            for (int i = 0; i < 12; i++) {
                double ang = (Math.PI * 2.0D * i) / 12.0D + 0.12D;
                float ca = (float) Math.cos(ang);
                float sa = (float) Math.sin(ang);
                float dx = rx * ca + ux * sa;
                float dy = ry * ca + uy * sa;
                float dz = rz * ca + uz * sa;
                float px = -rx * sa + ux * ca;
                float py = -ry * sa + uy * ca;
                float pz = -rz * sa + uz * ca;
                float len = rayReach * ((i % 2 == 0) ? 1.20F : 0.78F);
                float hw = (i % 2 == 0) ? 0.14F : 0.08F;
                float a = rayFade * ((i % 2 == 0) ? 0.80F : 0.52F);
                buf.vertex(mat, EARTH_X - px * hw, EARTH_Y - py * hw, EARTH_Z - pz * hw).color(1.00F, 0.96F, 0.82F, a).endVertex();
                buf.vertex(mat, EARTH_X + px * hw, EARTH_Y + py * hw, EARTH_Z + pz * hw).color(1.00F, 0.96F, 0.82F, a).endVertex();
                buf.vertex(mat, EARTH_X + dx * len, EARTH_Y + dy * len, EARTH_Z + dz * len).color(1.00F, 0.42F, 0.08F, 0.0F).endVertex();
            }
            BufferUploader.drawWithShader(buf.end());
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    /** 渲染飞散的 180 枚火星、余烬与黑岩微方块碎屑。 */
    private static void renderDebrisShards(PoseStack poseStack, SkyblockIntroPlanetA1 scene,
                                           float shatterU, float splashAccel) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f mat = poseStack.last().pose();
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        float slowTravel = SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, shatterU * 1.15F)) * 1.20F + shatterU * 0.95F + splashAccel * 1.85F;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < scene.debrisShards.length; i++) {
            SkyblockIntroPlanetA1.DebrisShard ds = scene.debrisShards[i];
            float sx = ds.startX + ds.dirX * ds.speed * slowTravel;
            float sy = ds.startY + ds.dirY * ds.speed * slowTravel;
            float sz = ds.startZ + ds.dirZ * ds.speed * slowTravel;
            float hs = ds.size * 0.5F;
            int kind = i % 5;
            float cr = (kind == 0) ? 1.00F : ((kind == 1 || kind == 2) ? 1.00F : 0.09F);
            float cg = (kind == 0) ? 0.94F : ((kind == 1 || kind == 2) ? 0.46F : 0.07F);
            float cb = (kind == 0) ? 0.62F : ((kind == 1 || kind == 2) ? 0.10F : 0.08F);
            float a = 0.92F;
            float ax = sx - rx * hs - ux * hs, ay = sy - ry * hs - uy * hs, az = sz - rz * hs - uz * hs;
            float bx = sx + rx * hs - ux * hs, by = sy + ry * hs - uy * hs, bz = sz + rz * hs - uz * hs;
            float cx = sx + rx * hs + ux * hs, cy = sy + ry * hs + uy * hs, cz = sz + rz * hs + uz * hs;
            float dx = sx - rx * hs + ux * hs, dy = sy - ry * hs + uy * hs, dz = sz - rz * hs + uz * hs;
            buf.vertex(mat, ax, ay, az).color(cr, cg, cb, a).endVertex();
            buf.vertex(mat, bx, by, bz).color(cr, cg, cb, a).endVertex();
            buf.vertex(mat, cx, cy, cz).color(cr, cg, cb, a).endVertex();
            buf.vertex(mat, ax, ay, az).color(cr, cg, cb, a).endVertex();
            buf.vertex(mat, cx, cy, cz).color(cr, cg, cb, a).endVertex();
            buf.vertex(mat, dx, dy, dz).color(cr, cg, cb, a).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    /** 渲染连接实体内核至熔岩地幔的 18 道炽金能量电弧。 */
    private static void renderShatterCoreArcs(PoseStack poseStack, float t, float shatterU, float splashLinear) {
        if (shatterU <= 0.01F || splashLinear > 0.65F) {
            return;
        }
        float appear = SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(shatterU, 0.01F, 0.14F));
        float fade = 1.0F - SkyblockIntroTimeline.smoothstep(SkyblockIntroTimeline.span(splashLinear, 0.05F, 0.65F));
        float alpha = appear * fade;
        if (alpha <= 0.02F) {
            return;
        }

        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f mat = poseStack.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        int tickPhase = (int) (t * 14.0F);
        float maxReach = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (0.95F + shatterU * 1.35F);
        for (int i = 0; i < 18; i++) {
            float flicker = 0.45F + 0.55F * Math.abs((float) Math.sin(t * 19.0F + i * 2.13F));
            if (flicker < 0.52F) {
                continue;
            }
            double yDir = 1.0D - (i + 0.5D) * (2.0D / 18.0D);
            double radXZ = Math.sqrt(Math.max(0.0D, 1.0D - yDir * yDir));
            double th = 2.3999632D * i + tickPhase * 0.03D;
            float dx = (float) (Math.cos(th) * radXZ);
            float dy = (float) yDir;
            float dz = (float) (Math.sin(th) * radXZ);

            // 正交抖动基底
            float refX = Math.abs(dy) < 0.85F ? 0.0F : 1.0F;
            float refY = Math.abs(dy) < 0.85F ? 1.0F : 0.0F;
            float p1x = dy * 0.0F - dz * refY;
            float p1y = dz * refX - dx * 0.0F;
            float p1z = dx * refY - dy * refX;
            float p1l = Math.max(1e-4F, (float) Math.sqrt(p1x * p1x + p1y * p1y + p1z * p1z));
            p1x /= p1l; p1y /= p1l; p1z /= p1l;
            float p2x = dy * p1z - dz * p1y;
            float p2y = dz * p1x - dx * p1z;
            float p2z = dx * p1y - dy * p1x;

            float reach = maxReach * (0.68F + (i % 4) * 0.14F);
            int segs = 6;
            float prevX = dx * 0.25F, prevY = dy * 0.25F, prevZ = dz * 0.25F;
            for (int s = 1; s <= segs; s++) {
                float f = s / (float) segs;
                float rDist = Mth.lerp(f, 0.25F, reach);
                float midEnv = (float) Math.sin(f * Math.PI);
                float j1 = (float) Math.sin(tickPhase * 1.7F + i * 5.3F + s * 3.1F) * 0.34F * midEnv;
                float j2 = (float) Math.cos(tickPhase * 2.1F + i * 3.7F + s * 4.3F) * 0.34F * midEnv;
                float curX = dx * rDist + p1x * j1 + p2x * j2;
                float curY = dy * rDist + p1y * j1 + p2y * j2;
                float curZ = dz * rDist + p1z * j1 + p2z * j2;
                float a0 = alpha * flicker * (1.0F - (s - 1) / (float) segs * 0.72F) * 0.72F;
                float a1 = alpha * flicker * (1.0F - f * 0.85F) * 0.72F;
                float w0 = 0.036F * (1.0F - (s - 1) / (float) segs * 0.65F);
                float w1 = 0.036F * (1.0F - f * 0.75F);
                // 转换至视角空间并沿屏幕法向展宽，保持任意角度线宽一致
                mat.transformPosition(prevX, prevY, prevZ, SCRATCH_ARC_A);
                mat.transformPosition(curX, curY, curZ, SCRATCH_ARC_B);
                float sdx = SCRATCH_ARC_B.x() - SCRATCH_ARC_A.x();
                float sdy = SCRATCH_ARC_B.y() - SCRATCH_ARC_A.y();
                float sLen = (float) Math.sqrt(sdx * sdx + sdy * sdy);
                if (sLen > 1e-4F) {
                    float nx = -sdy / sLen;
                    float ny = sdx / sLen;
                    float ax = SCRATCH_ARC_A.x(), ay = SCRATCH_ARC_A.y(), az = SCRATCH_ARC_A.z();
                    float bx = SCRATCH_ARC_B.x(), by = SCRATCH_ARC_B.y(), bz = SCRATCH_ARC_B.z();
                    buf.vertex(ax - nx * w0, ay - ny * w0, az).color(1.00F, 0.92F, 0.56F, a0).endVertex();
                    buf.vertex(ax + nx * w0, ay + ny * w0, az).color(1.00F, 0.92F, 0.56F, a0).endVertex();
                    buf.vertex(bx + nx * w1, by + ny * w1, bz).color(1.00F, 0.38F, 0.08F, a1).endVertex();
                    buf.vertex(ax - nx * w0, ay - ny * w0, az).color(1.00F, 0.92F, 0.56F, a0).endVertex();
                    buf.vertex(bx + nx * w1, by + ny * w1, bz).color(1.00F, 0.38F, 0.08F, a1).endVertex();
                    buf.vertex(bx - nx * w1, by - ny * w1, bz).color(1.00F, 0.38F, 0.08F, a1).endVertex();
                }
                prevX = curX; prevY = curY; prevZ = curZ;
            }
        }
        BufferUploader.drawWithShader(buf.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    /** 渲染包裹 3D 实体内核球的炽金日冕与光晕。 */
    private static void renderCenterSurvivingStarlight(
            PoseStack poseStack, float shatterU, float diveLinear, float dotZoom, float t
    ) {
        if (shatterU <= 0.001F) {
            return;
        }
        RenderSystem.enableBlend();
        setAdditiveBlend();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, GLOW_SOFT);

        Matrix4f mat = poseStack.last().pose();
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);

        float blastHalo = (1.0F - SkyblockIntroTimeline.easeOutCubic(Math.min(1.0F, shatterU * 2.2F))) * 0.90F;
        if (blastHalo > 0.01F) {
            addBillboardGlow(buf, mat, 0, 0, 0, rx, ry, rz, ux, uy, uz,
                    5.0F + shatterU * 3.8F, 1.00F, 0.68F, 0.22F, blastHalo * 0.72F);
        }

        float coreAppear = SkyblockIntroTimeline.easeOutCubic(SkyblockIntroTimeline.span(shatterU, 0.0F, 0.16F));
        float pulse = 0.93F + 0.07F * (float) Math.sin(t * 7.5F);
        float plungeBoost = 1.0F + dotZoom * dotZoom * 8.0F;
        float outerCorona = (2.65F + diveLinear * 0.65F) * pulse * plungeBoost;
        float innerCorona = (1.65F + diveLinear * 0.35F) * pulse * plungeBoost;
        addBillboardGlow(buf, mat, 0, 0, 0, rx, ry, rz, ux, uy, uz,
                outerCorona, 1.00F, 0.72F, 0.20F, 0.52F * coreAppear);
        addBillboardGlow(buf, mat, 0, 0, 0, rx, ry, rz, ux, uy, uz,
                innerCorona, 1.00F, 0.97F, 0.84F, 0.74F * coreAppear);

        BufferUploader.drawWithShader(buf.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    private static void renderStarfield(PoseStack poseStack, SkyblockIntroPlanetA1 scene, float t) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Matrix4f mat = poseStack.last().pose();
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20();
        float ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz));
        float ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        rx /= rl; ry /= rl; rz /= rl;
        ux /= ul; uy /= ul; uz /= ul;

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (SkyblockIntroPlanetA1.Star s : scene.stars) {
            float tw = 0.75F + 0.25F * (float) Math.sin(t * 2.6F + s.twinklePhase);
            float a = Mth.clamp(s.brightness * tw, 0.0F, 1.0F);
            float hs = s.size * 0.5F;
            float ax = s.x - rx * hs - ux * hs, ay = s.y - ry * hs - uy * hs, az = s.z - rz * hs - uz * hs;
            float bx = s.x + rx * hs - ux * hs, by = s.y + ry * hs - uy * hs, bz = s.z + rz * hs - uz * hs;
            float cx = s.x + rx * hs + ux * hs, cy = s.y + ry * hs + uy * hs, cz = s.z + rz * hs + uz * hs;
            float dx = s.x - rx * hs + ux * hs, dy = s.y - ry * hs + uy * hs, dz = s.z - rz * hs + uz * hs;
            buf.vertex(mat, ax, ay, az).color(s.r, s.g, s.b, a).endVertex();
            buf.vertex(mat, bx, by, bz).color(s.r, s.g, s.b, a).endVertex();
            buf.vertex(mat, cx, cy, cz).color(s.r, s.g, s.b, a).endVertex();
            buf.vertex(mat, ax, ay, az).color(s.r, s.g, s.b, a).endVertex();
            buf.vertex(mat, cx, cy, cz).color(s.r, s.g, s.b, a).endVertex();
            buf.vertex(mat, dx, dy, dz).color(s.r, s.g, s.b, a).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    // =========================================================================
    // 第三幕：柔边体积云雾穿云与鹅毛飘落
    // =========================================================================

    private static void renderAct3SoftCloudDive(int width, int height, float t, float cloudAlpha) {
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        float u = SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.CLOUD_DIVE_START, SkyblockIntroTimeline.CLOUD_CLEAR_TIME + 0.35F);

        SCRATCH_SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
        VertexSorting savedSorting = RenderSystem.getVertexSorting();
        PoseStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushPose();
        mvStack.setIdentity();
        RenderSystem.applyModelViewMatrix();

        float aspect = (float) width / (float) Math.max(1, height);
        float fovDeg = Mth.lerp(SkyblockIntroTimeline.easeOutCubic(u), 74.0F, 62.0F);
        SCRATCH_PERSP.identity().setPerspective((float) Math.toRadians(fovDeg), aspect, 0.08F, 80.0F);
        RenderSystem.setProjectionMatrix(SCRATCH_PERSP, VertexSorting.DISTANCE_TO_ORIGIN);

        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();

        SCRATCH_POSE.setIdentity();
        PoseStack poseStack = SCRATCH_POSE;
        try {
            float flyAdvance = SkyblockIntroTimeline.easeOutCubic(u) * 19.5F;
            float partScale = 1.0F + SkyblockIntroTimeline.easeInOutCubic(u) * 0.95F;

            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, CLOUD_PUFF);
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder buf = tess.getBuilder();

            for (int i = scene.cloudPuffs.length - 1; i >= 0; i--) {
                SkyblockIntroPlanetA1.SoftCloudPuff cp = scene.cloudPuffs[i];
                float z = cp.baseZ + flyAdvance;
                if (z > 0.6F || z < -24.0F) {
                    continue;
                }
                float nearOpen = SkyblockIntroTimeline.span(z, -4.2F, 0.4F);
                float nearFade = 1.0F - SkyblockIntroTimeline.span(z, -2.4F, 0.55F);
                float farFade = SkyblockIntroTimeline.span(z, -23.5F, -15.0F);
                float a = Mth.clamp(cloudAlpha * cp.alphaScale * nearFade * farFade, 0.0F, 0.92F);
                if (a <= 0.01F) {
                    continue;
                }
                float spread = partScale + nearOpen * 1.45F;
                float px = cp.baseX * spread + cp.radialX * (nearOpen * 0.85F);
                float py = cp.baseY * spread + cp.radialY * (nearOpen * 0.65F);

                poseStack.pushPose();
                poseStack.translate(px, py, z);
                poseStack.mulPose(Axis.ZP.rotationDegrees(cp.rollDeg));
                Matrix4f mat = poseStack.last().pose();
                float hw = cp.width * 0.5F;
                float hh = cp.height * 0.5F;
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
                addTexturedQuad(buf, mat, -hw, -hh, 0, hw, -hh, 0, hw, hh, 0, -hw, hh, 0,
                        0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, a);
                BufferUploader.drawWithShader(buf.end());
                poseStack.popPose();
            }

            RenderSystem.setShaderTexture(0, GOOSE_FEATHER);
            for (int i = 0; i < 7; i++) {
                SkyblockIntroPlanetA1.BurstItem f = scene.gooseFeathers[i];
                float z = -2.0F - i * 2.2F + flyAdvance * 0.95F;
                if (z > 0.2F || z < -18.0F) {
                    continue;
                }
                float fa = (1.0F - SkyblockIntroTimeline.span(z, -1.6F, 0.2F)) * cloudAlpha * 0.85F;
                if (fa <= 0.01F) {
                    continue;
                }
                float fx = f.dirX * (2.6F + u * 1.8F) + (float) Math.sin(t * 2.6F + f.phase) * 0.35F;
                float fy = f.dirY * (1.8F + u * 1.2F) - u * 0.75F;
                poseStack.pushPose();
                poseStack.translate(fx, fy, z);
                poseStack.mulPose(Axis.YP.rotationDegrees((float) Math.sin(t * 2.4F + f.phase) * 48.0F));
                poseStack.mulPose(Axis.XP.rotationDegrees((float) Math.cos(t * 2.1F + f.phase) * 24.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(t * 2.8F + f.phase) * 35.0F + i * 28.0F));
                Matrix4f mat = poseStack.last().pose();
                float hs = 0.24F;
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR);
                addTexturedQuad(buf, mat, -hs, -hs, 0, hs, -hs, 0, hs, hs, 0, -hs, hs, 0,
                        0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, fa);
                BufferUploader.drawWithShader(buf.end());
                poseStack.popPose();
            }
        } finally {
            SCRATCH_POSE.setIdentity();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            mvStack.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(SCRATCH_SAVED_PROJ, savedSorting);
        }
    }

    // =========================================================================
    // 2D 柔光转场、跳过条与收尾标题卡
    // =========================================================================

    private static void renderRadialFlash2D(GuiGraphics guiGraphics, int width, int height, float alpha,
                                            float edgeR, float edgeG, float edgeB,
                                            float centerR, float centerG, float centerB) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        float cx = width * 0.5F;
        float cy = height * 0.5F;
        float rad = (float) Math.hypot(cx, cy) * 1.15F;
        int segs = 28;
        float edgeAlpha = alpha * 0.88F;

        Matrix4f mat = guiGraphics.pose().last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0D * i) / segs;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segs;
            buf.vertex(mat, cx, cy, 0).color(centerR, centerG, centerB, alpha).endVertex();
            buf.vertex(mat, cx + (float) Math.cos(a0) * rad, cy + (float) Math.sin(a0) * rad, 0)
                    .color(edgeR, edgeG, edgeB, edgeAlpha).endVertex();
            buf.vertex(mat, cx + (float) Math.cos(a1) * rad, cy + (float) Math.sin(a1) * rad, 0)
                    .color(edgeR, edgeG, edgeB, edgeAlpha).endVertex();
        }
        BufferUploader.drawWithShader(buf.end());
        RenderSystem.enableDepthTest();
    }

    private static void renderSkipHint(GuiGraphics guiGraphics, int width, int height, float holdProgress) {
        Font font = Minecraft.getInstance().font;
        String hint = "按住 Space / ESC 跳过";
        int textW = font.width(hint);
        int x = width - textW - 16;
        int y = height - Math.round(height * 0.072F) - 18;
        int textAlpha = holdProgress > 0.01F ? 235 : 140;
        guiGraphics.drawString(font, hint, x, y, (textAlpha << 24) | 0xE6F2FF, true);

        int barW = textW;
        int barY = y + 11;
        guiGraphics.fill(x, barY, x + barW, barY + 2, 0x44FFFFFF);
        if (holdProgress > 0.005F) {
            int fillW = Math.max(1, Math.round(barW * Mth.clamp(holdProgress, 0.0F, 1.0F)));
            guiGraphics.fill(x, barY, x + fillW, barY + 2, 0xEEF5C96B);
        }
    }

    private static void renderEndTitleCard(GuiGraphics guiGraphics, int width, int height, float t) {
        String title = SkyblockIntroClientController.getActiveEndTitle();
        String subtitle = SkyblockIntroClientController.getActiveEndSubtitle();
        if ((title == null || title.isEmpty()) && (subtitle == null || subtitle.isEmpty())) {
            return;
        }
        float fadeIn = SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.TITLE_START, SkyblockIntroTimeline.TITLE_START + 0.65F));
        float fadeOut = 1.0F - SkyblockIntroTimeline.smoothstep(
                SkyblockIntroTimeline.span(t, SkyblockIntroTimeline.TITLE_END - 0.85F, SkyblockIntroTimeline.TITLE_END));
        float alpha = fadeIn * fadeOut;
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a <= 4) {
            return;
        }

        Font font = Minecraft.getInstance().font;
        int cx = width / 2;
        int cy = Math.round(height * 0.28F);

        if (title != null && !title.isEmpty()) {
            PoseStack ps = guiGraphics.pose();
            ps.pushPose();
            ps.translate(cx, cy, 0.0F);
            ps.scale(1.65F, 1.65F, 1.0F);
            int tw = font.width(title);
            guiGraphics.drawString(font, title, -tw / 2, -5, (a << 24) | 0xFFFBF0, true);
            ps.popPose();
        }

        int subWidth = (subtitle != null && !subtitle.isEmpty()) ? font.width(subtitle) : 0;
        float targetHalf = Math.max(72.0F, Math.min(118.0F, subWidth * 0.48F));
        int lineHalf = Math.round(targetHalf * fadeIn);
        if (lineHalf > 2) {
            int lineAlpha = Mth.clamp(Math.round(alpha * 185.0F), 0, 255);
            guiGraphics.fill(cx - lineHalf, cy + 12, cx + lineHalf, cy + 13, (lineAlpha << 24) | 0xF5C96B);
        }

        if (subtitle != null && !subtitle.isEmpty()) {
            int subA = Mth.clamp(Math.round(alpha * 225.0F), 0, 255);
            guiGraphics.drawString(font, subtitle, cx - subWidth / 2, cy + 18, (subA << 24) | 0xE6F2FF, true);
        }
    }

    private static void addTexturedQuad(BufferBuilder buf, Matrix4f mat,
                                        float x0, float y0, float z0,
                                        float x1, float y1, float z1,
                                        float x2, float y2, float z2,
                                        float x3, float y3, float z3,
                                        float u0, float vBottom, float u1, float vTop,
                                        float r, float g, float b, float a) {
        buf.vertex(mat, x0, y0, z0).uv(u0, vBottom).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, z1).uv(u1, vBottom).color(r, g, b, a).endVertex();
        buf.vertex(mat, x2, y2, z2).uv(u1, vTop).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0, y0, z0).uv(u0, vBottom).color(r, g, b, a).endVertex();
        buf.vertex(mat, x2, y2, z2).uv(u1, vTop).color(r, g, b, a).endVertex();
        buf.vertex(mat, x3, y3, z3).uv(u0, vTop).color(r, g, b, a).endVertex();
    }

    private static void addBillboardGlow(BufferBuilder buf, Matrix4f mat,
                                         float cx, float cy, float cz,
                                         float rx, float ry, float rz,
                                         float ux, float uy, float uz,
                                         float size, float r, float g, float b, float a) {
        float hs = size * 0.5F;
        float ax = cx - rx * hs - ux * hs, ay = cy - ry * hs - uy * hs, az = cz - rz * hs - uz * hs;
        float bx = cx + rx * hs - ux * hs, by = cy + ry * hs - uy * hs, bz = cz + rz * hs - uz * hs;
        float cxp = cx + rx * hs + ux * hs, cyp = cy + ry * hs + uy * hs, czp = cz + rz * hs + uz * hs;
        float dx = cx - rx * hs + ux * hs, dy = cy - ry * hs + uy * hs, dz = cz - rz * hs + uz * hs;
        addTexturedQuad(buf, mat, ax, ay, az, bx, by, bz, cxp, cyp, czp, dx, dy, dz,
                0.0F, 1.0F, 1.0F, 0.0F, r, g, b, a);
    }

    private static void setAdditiveBlend() {
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
    }
}
