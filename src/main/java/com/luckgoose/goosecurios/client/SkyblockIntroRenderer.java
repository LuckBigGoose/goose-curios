package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.shaders.BlendMode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;

/** 空岛入场动画全场景 3D 渲染器：GPU 静态 VBO/LUT 驱动星球与星场，合批渲染全部前景与空间特效。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroRenderer {

    public static final ResourceLocation PLANET_ALBEDO = tex("planet_a1_albedo.png"), CLOUD_PUFF = tex("cloud_puff.png");
    public static final ResourceLocation GOOSE_FEATHER = tex("goose_feather.png"), BURST_PAGE = tex("burst_page.png");
    public static final ResourceLocation GLOW_SOFT = tex("glow_soft.png"), SPACE_SHATTER = tex("space_shatter.png");
    public static final ResourceLocation SPACE_SHATTER_MASK = tex("space_shatter_mask.png");

    private static ResourceLocation tex(String n) { return new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/cutscene/" + n); }

    private static final Vector3f ACT1_LIGHT_0 = new Vector3f(0.28F, 0.65F, 0.70F).normalize();
    private static final Vector3f ACT1_LIGHT_1 = new Vector3f(-0.35F, 0.55F, 0.76F).normalize();
    private static final float STAGE_CENTER_Z = -4.80F, HUANG_X = -1.04F, HUANG_Y = -1.08F, HUANG_Z = -4.90F;
    private static final float RIFT_X = -2.14F, RIFT_Y = -0.14F, RIFT_Z = -4.98F, GOOSE_X = 1.12F, GOOSE_Y = -0.96F, GOOSE_Z = -4.75F;
    private static final float KICK_FOOT_X = 0.729F, KICK_FOOT_Y = 0.282F, KICK_FOOT_Z = -4.954F, EARTH_X = 0.0F, EARTH_Y = 0.45F, EARTH_Z = -23.50F;
    private static final float RIFT_YAW_DEG = 68.0F;
    private static final float RIFT_YAW_COS = (float) Math.cos(Math.toRadians(RIFT_YAW_DEG)), RIFT_YAW_SIN = (float) Math.sin(Math.toRadians(RIFT_YAW_DEG));
    private static final float KICK_DIR_X, KICK_DIR_Y, KICK_DIR_Z, ENTRY_WORLD_X, ENTRY_WORLD_Y, ENTRY_WORLD_Z, ENTRY_NORM_X, ENTRY_NORM_Y, ENTRY_NORM_Z;

    private static final int TRIG_SEGS = 72, RIBBON_SEGS = 40;
    private static final float[] COS72 = new float[TRIG_SEGS + 1], SIN72 = new float[TRIG_SEGS + 1];
    private static final float[] RIBBON_COS = new float[RIBBON_SEGS + 1], RIBBON_SIN = new float[RIBBON_SEGS + 1];
    private static final float[][] ORBIT_RINGS = {
            {0.00F, 2.85F, 0.90F, 7.8F, 3.8F, 0.095F, 0.24F,  34.0F,  18.0F, 12.0F, 1.00F, 0.96F, 0.86F, 0.88F, 1.45F, 0.06F},
            {0.14F, 3.25F, 0.78F, 6.8F, 3.2F, 0.110F, 0.26F, -38.0F, -24.0F, -9.0F, 1.00F, 0.56F, 0.16F, 0.80F, 1.35F, 0.08F}
    };

    static {
        float vx = EARTH_X - KICK_FOOT_X, vy = EARTH_Y - KICK_FOOT_Y, vz = EARTH_Z - KICK_FOOT_Z, vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        KICK_DIR_X = vx / vl; KICK_DIR_Y = vy / vl; KICK_DIR_Z = vz / vl;
        float ox = KICK_FOOT_X - EARTH_X, oy = KICK_FOOT_Y - EARTH_Y, oz = KICK_FOOT_Z - EARTH_Z, b = ox * KICK_DIR_X + oy * KICK_DIR_Y + oz * KICK_DIR_Z;
        float pr = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS, sE = -b - (float) Math.sqrt(Math.max(0.01F, b * b - (ox * ox + oy * oy + oz * oz - pr * pr)));
        ENTRY_WORLD_X = KICK_FOOT_X + KICK_DIR_X * sE; ENTRY_WORLD_Y = KICK_FOOT_Y + KICK_DIR_Y * sE; ENTRY_WORLD_Z = KICK_FOOT_Z + KICK_DIR_Z * sE;
        float ex = ENTRY_WORLD_X - EARTH_X, ey = ENTRY_WORLD_Y - EARTH_Y, ez = ENTRY_WORLD_Z - EARTH_Z, el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
        ENTRY_NORM_X = ex / el; ENTRY_NORM_Y = ey / el; ENTRY_NORM_Z = ez / el;
        for (int i = 0; i <= TRIG_SEGS; i++) { double a = (Math.PI * 2.0D * i) / TRIG_SEGS; COS72[i] = (float) Math.cos(a); SIN72[i] = (float) Math.sin(a); }
        for (int i = 0; i <= RIBBON_SEGS; i++) { double a = (Math.PI * 2.0D * i) / RIBBON_SEGS; RIBBON_COS[i] = (float) Math.cos(a); RIBBON_SIN[i] = (float) Math.sin(a); }
    }

    private static final BlendMode VANILLA_BLEND_OPAQUE = new BlendMode(), VANILLA_BLEND_ALPHA = new BlendMode(770, 771, 32774);
    private static final Matrix4f SCRATCH_PERSP = new Matrix4f(), SCRATCH_SAVED_PROJ = new Matrix4f(), SCRATCH_CAM_INV = new Matrix4f(), SCRATCH_IDENTITY = new Matrix4f();
    private static final PoseStack SCRATCH_POSE = new PoseStack();
    private static final Quaternionf SCRATCH_QUAT = new Quaternionf();
    private static final Vector3f SCRATCH_AXIS = new Vector3f(), SCRATCH_VEC = new Vector3f(), SCRATCH_ARC_A = new Vector3f(), SCRATCH_ARC_B = new Vector3f();
    private static final Vector4f SCRATCH_V4 = new Vector4f(), SCRATCH_V4_B = new Vector4f();
    private static final float[] SCRATCH_CAM = new float[8], SCRATCH_BASIS = new float[6], SCRATCH_HAND = new float[3];
    private static final float[] SCRATCH_HAND_WORLD = {-1.86F, -0.14F, -4.82F}, LAST_RELEASE_POS = {-0.81F, 0.12F, -4.54F};
    private static boolean hasCapturedReleasePos;
    private static VertexBuffer planetVbo, starVbo;
    private static int planetLutTexId = -1;

    private SkyblockIntroRenderer() {}

    // =========================================================================
    // GPU 静态 VBO/LUT 生命周期管理
    // =========================================================================

    private static void ensureGpuAssets(SkyblockIntroPlanetA1 scene) {
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        if (planetVbo == null) {
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR_NORMAL);
            int pid = 0;
            for (SkyblockIntroPlanetA1.TectonicPlate p : scene.plates) {
                emitStaticTris(buf, p.outerTris(), 0, pid);
                emitStaticTris(buf, p.wallTris(), 255, pid);
                emitStaticTris(buf, p.innerTris(), 255, pid++);
            }
            for (SkyblockIntroPlanetA1.MantleChunk c : scene.innerChunks) emitStaticTris(buf, c.tris(), Math.round(c.surfaceKind() * 255.0F), pid++);
            emitStaticTris(buf, scene.innerCoreSphere, Math.round(0.40F * 255.0F), pid);
            planetVbo = uploadStaticVbo(buf);
        }
        if (planetLutTexId < 0) {
            planetLutTexId = TextureUtil.generateTextureId();
            GlStateManager._bindTexture(planetLutTexId);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0); GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0); GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_BASE_LEVEL, 0);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, SkyblockIntroPlanetA1.LUT_WIDTH, 4, 0, GL11.GL_RGBA, GL11.GL_FLOAT, scene.buildKinematicsLut());
            GlStateManager._bindTexture(0);
        }
        if (starVbo == null) {
            buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            for (SkyblockIntroPlanetA1.Star s : scene.stars) {
                float len = Math.max(1e-4F, (float) Math.sqrt(s.x() * s.x() + s.y() * s.y() + s.z() * s.z()));
                orthonormalBasis(s.x() / len, s.y() / len, s.z() / len, SCRATCH_BASIS);
                addBillboardCol(buf, null, s.x(), s.y(), s.z(), SCRATCH_BASIS, s.size() * 0.5F, s.r(), s.g(), s.b(), Mth.clamp(s.brightness() * 0.88F, 0.0F, 1.0F));
            }
            starVbo = uploadStaticVbo(buf);
        }
    }

    private static VertexBuffer uploadStaticVbo(BufferBuilder buf) {
        VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind(); vbo.upload(buf.end()); VertexBuffer.unbind();
        return vbo;
    }

    private static void emitStaticTris(BufferBuilder buf, SkyblockIntroPlanetA1.Tri[] tris, int kindByte, int pid) {
        for (SkyblockIntroPlanetA1.Tri t : tris) {
            buf.vertex(t.x0(), t.y0(), t.z0()).uv(t.u0(), t.v0()).color(Math.round(t.f0() * 255.0F), kindByte, pid, 255).normal(t.nx0(), t.ny0(), t.nz0()).endVertex();
            buf.vertex(t.x1(), t.y1(), t.z1()).uv(t.u1(), t.v1()).color(Math.round(t.f1() * 255.0F), kindByte, pid, 255).normal(t.nx1(), t.ny1(), t.nz1()).endVertex();
            buf.vertex(t.x2(), t.y2(), t.z2()).uv(t.u2(), t.v2()).color(Math.round(t.f2() * 255.0F), kindByte, pid, 255).normal(t.nx2(), t.ny2(), t.nz2()).endVertex();
        }
    }

    /** 播片结束、登出或着色器重载时释放全部 GPU VBO、LUT 纹理及几何缓存。 */
    public static void releaseGpuResources() {
        if (!RenderSystem.isOnRenderThread()) { RenderSystem.recordRenderCall(SkyblockIntroRenderer::releaseGpuResources); return; }
        if (planetVbo != null) { planetVbo.close(); planetVbo = null; }
        if (starVbo != null) { starVbo.close(); starVbo = null; }
        if (planetLutTexId >= 0) { TextureUtil.releaseTextureId(planetLutTexId); planetLutTexId = -1; }
        SkyblockIntroPlanetA1.release();
    }

    // =========================================================================
    // 入口与舞台编排
    // =========================================================================

    public static void renderCutscenePre(GuiGraphics g, float partialTick) {
        var state = SkyblockIntroClientController.getState();
        if (state == SkyblockIntroClientController.State.IDLE || state == SkyblockIntroClientController.State.TITLE_ONLY) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (w <= 0 || h <= 0) return;
        if (state == SkyblockIntroClientController.State.PENDING_READY) { g.fill(0, 0, w, h, 0xFF000000); return; }

        float t = SkyblockIntroClientController.getTimelineSeconds();
        Stage stage = stageAt(t);
        if (stage == Stage.ACT1_BOOK_AND_GOOSE || stage == Stage.ACT2_PANORAMIC_THROW || stage == Stage.ACT2_PLANET_SHATTER) {
            renderOpaque3DStage(g, w, h, t, stage);
        } else if (stage == Stage.ACT3_CLOUD_AND_LANDING) {
            float ca = softCloudLayerAlpha(t);
            if (ca > 0.004F) renderAct3SoftCloudDive(w, h, t, ca);
        }
        renderFlashIfVisible(g, w, h, bookSmashTransitionFlash(t), 0.98F, 0.90F, 0.72F, 1.0F, 0.99F, 0.94F);
        renderFlashIfVisible(g, w, h, punchOrKickFlash(t), 0.78F, 0.92F, 1.0F, 1.0F, 0.98F, 0.96F);
        renderFlashIfVisible(g, w, h, planetExplosionFlash(t), 1.00F, 0.62F, 0.22F, 1.00F, 0.97F, 0.88F);
        renderFlashIfVisible(g, w, h, dotToCloudPortalFlashAlpha(t), 1.00F, 0.86F, 0.56F, 1.00F, 0.99F, 0.95F);
    }

    public static void renderOverlayPost(GuiGraphics g) {
        var state = SkyblockIntroClientController.getState();
        if (state == SkyblockIntroClientController.State.IDLE || state == SkyblockIntroClientController.State.PENDING_READY) return;
        int w = g.guiWidth(), h = g.guiHeight();
        float t = SkyblockIntroClientController.getTimelineSeconds(), lb = letterboxWeight(t);
        if (lb > 0.005F && state == SkyblockIntroClientController.State.PLAYING) {
            int barH = Math.max(1, Math.round(h * 0.072F * lb));
            g.fill(0, 0, w, barH, 0xFF000000); g.fill(0, h - barH, w, h, 0xFF000000);
        }
        if (state == SkyblockIntroClientController.State.PLAYING && SkyblockIntroClientController.isSkipAllowed() && t > 0.75F && t < ESTABLISH_END) {
            renderSkipHint(g, w, h, SkyblockIntroClientController.getSkipHoldProgress());
        }
        if (t >= TITLE_START && t < TITLE_END) renderEndTitleCard(g, w, h, t);
    }

    private static VertexSorting beginPerspective3D(int w, int h, float fovDeg, float near, float far) {
        SCRATCH_SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
        VertexSorting saved = RenderSystem.getVertexSorting();
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose(); mv.setIdentity(); RenderSystem.applyModelViewMatrix();
        SCRATCH_PERSP.identity().setPerspective((float) Math.toRadians(fovDeg), (float) w / (float) Math.max(1, h), near, far);
        RenderSystem.setProjectionMatrix(SCRATCH_PERSP, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        SCRATCH_POSE.setIdentity();
        return saved;
    }

    private static void endPerspective3D(VertexSorting saved, boolean restoreLights) {
        SCRATCH_POSE.setIdentity(); endVfx(); RenderSystem.disableBlend(); RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.getModelViewStack().popPose(); RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(SCRATCH_SAVED_PROJ, saved);
        if (restoreLights) Lighting.setupFor3DItems();
    }

    private static void renderOpaque3DStage(GuiGraphics g, int w, int h, float t, Stage stage) {
        drawStageBackdrop(g, w, h, t, stage);
        VertexSorting saved = beginPerspective3D(w, h, computeStageFovDeg(t, stage), 0.20F, 180.0F);
        RenderSystem.enableDepthTest(); RenderSystem.depthMask(true);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        try {
            if (stage == Stage.ACT1_BOOK_AND_GOOSE) { hasCapturedReleasePos = false; renderAct1BookAndGooseScene(SCRATCH_POSE, buffers, t); }
            else renderAct2UnifiedSpaceScene(SCRATCH_POSE, buffers, t);
        } finally { buffers.endBatch(); endPerspective3D(saved, true); }
    }

    private static float decaySq(float t, float start, float dur, float amp) {
        if (t < start || t >= start + dur) return 0.0F;
        float d = 1.0F - span(t, start, start + dur);
        return d * d * amp;
    }

    private static float computeStageFovDeg(float t, Stage stage) {
        if (stage == Stage.ACT1_BOOK_AND_GOOSE) {
            return 58.0F + (t >= GOOSE_SMASH_IMPACT ? (1.0F - easeOutCubic(span(t, GOOSE_SMASH_IMPACT, ACT1_BOOK_END))) * 8.0F : 0.0F);
        }
        float swingU = easeOutCubic(span(t, PANORAMA_START, PANORAMA_SETTLE)), dollyRaw = span(t, COMET_SHOT_START, MAGGOT_IMPACT_TIME);
        float baseFov = Mth.lerp((float) Math.pow(dollyRaw, 0.72D), Mth.lerp(swingU, 58.0F, 50.0F) - (float) Math.sin(span(t, RIFT_RIP_START, MAGGOT_TOSS_TIME) * Math.PI) * 3.2F, 46.0F)
                - ((t >= GOOSE_KICK_TIME && t < COMET_SHOT_START) ? 8.5F * easeOutQuint(span(t, GOOSE_KICK_TIME, GOOSE_KICK_TIME + 0.05F)) : 0.0F)
                + ((t >= COMET_SHOT_START && t < MAGGOT_IMPACT_TIME) ? (float) Math.pow(Math.sin(dollyRaw * Math.PI), 0.65D) * 33.0F : 0.0F)
                - ((t >= BLACK_CRACK_START && t < WORLD_SHATTER_TIME) ? smoothstep(span(t, BLACK_CRACK_START, WORLD_SHATTER_TIME)) * 3.2F : 0.0F);
        float shKick = (t >= WORLD_SHATTER_TIME && t < WORLD_SHATTER_TIME + 0.95F) ? (1.0F - easeOutCubic(span(t, WORLD_SHATTER_TIME, WORLD_SHATTER_TIME + 0.95F))) * 7.5F : 0.0F;
        return baseFov - decaySq(t, RIFT_PUNCH_TIME, 0.28F, 5.2F) - decaySq(t, RIFT_RIP_START + 0.04F, 0.30F, 4.2F)
                - decaySq(t, MAGGOT_IMPACT_TIME, 0.26F, 7.5F) + shKick + easeInOutCubic(span(t, CORE_DIVE_START, ACT2_END)) * 38.0F;
    }

    private static void drawStageBackdrop(GuiGraphics g, int w, int h, float t, Stage stage) {
        if (stage == Stage.ACT1_BOOK_AND_GOOSE) {
            g.fillGradient(0, 0, w, h, 0xFF1A151D, 0xFF0A080C);
            float ob = 1.0F - smoothstep(span(t, 0.0F, 0.35F));
            if (ob > 0.005F) g.fill(0, 0, w, h, Math.round(ob * 255.0F) << 24);
            return;
        }
        float su = smoothstep(span(t, PANORAMA_START, RIFT_PUNCH_TIME));
        float sf = (t >= WORLD_SHATTER_TIME - 0.10F && t < WORLD_SHATTER_TIME + 0.72F) ? Mth.clamp(1.0F - Math.abs(t - (WORLD_SHATTER_TIME + 0.05F)) / 0.68F, 0.0F, 1.0F) : 0.0F;
        g.fillGradient(0, 0, w, h, packRgb(Mth.lerp(su, 22, 2) + sf * 205, Mth.lerp(su, 17, 3) + sf * 155, Mth.lerp(su, 27, 7) + sf * 88),
                packRgb(Mth.lerp(su, 10, 2) + sf * 195, Mth.lerp(su, 8, 3) + sf * 138, Mth.lerp(su, 13, 7) + sf * 72));
    }

    private static int packRgb(float r, float g, float b) {
        return 0xFF000000 | (Mth.clamp(Math.round(r), 0, 255) << 16) | (Mth.clamp(Math.round(g), 0, 255) << 8) | Mth.clamp(Math.round(b), 0, 255);
    }

    // =========================================================================
    // 第一幕：第一人称托书与大鹅拍碎书本
    // =========================================================================

    private static void renderAct1BookAndGooseScene(PoseStack ps, MultiBufferSource.BufferSource buffers, float t) {
        RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);
        float shake = t >= GOOSE_SMASH_IMPACT ? decaySq(t, GOOSE_SMASH_IMPACT, ACT1_BOOK_END - GOOSE_SMASH_IMPACT, 0.12F) : (t >= GOOSE_HONK_TIME ? 0.018F : 0.0F);
        ps.pushPose();
        try {
            if (shake > 1e-4F) ps.translate((float) Math.sin(t * 95.0F) * shake, (float) Math.cos(t * 112.0F) * shake, 0.0F);
            SkyblockIntroBookModel.renderHeldBook(ps, buffers, t, SkyblockIntroClientController.getActiveCatchphrases(), SkyblockIntroClientController.getActivePageWindows());
            SkyblockIntroGooseModel.renderGooseRaid(ps, buffers, t);
            if (t >= GOOSE_SMASH_IMPACT) renderBookSmashBurst(ps, t - GOOSE_SMASH_IMPACT, 1.0F);
        } finally { ps.popPose(); }
    }

    private static void renderBookSmashBurst(PoseStack ps, float age, float alphaScale) {
        if (age < 0.0F || alphaScale <= 0.01F) return;
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        float pFade = (1.0F - span(age, 1.5F, 3.0F)) * alphaScale;
        if (pFade > 0.01F) {
            BufferBuilder buf = beginTex(BURST_PAGE, false);
            float powAge = (float) Math.pow(age, 0.72D) * 1.45F;
            for (int i = 0; i < scene.burstPages.length; i++) {
                var p = scene.burstPages[i];
                float dist = powAge * p.speed(), hw = p.size() * 0.54F, hh = p.size() * 0.68F, cz = hw * 0.24F, u0 = (i % 2 == 0) ? 0.0F : 0.5F;
                ps.pushPose();
                ps.translate(p.dirX() * dist + (float) Math.sin(age * 4.5F + p.phase()) * p.driftAmp(), -0.14F + p.dirY() * dist - age * age * 0.16F, -1.45F + p.dirZ() * dist * 0.9F);
                mulEuler(ps, age * p.spinSpeed(), age * p.spinSpeed() * 0.65F + p.phase() * 40.0F, (float) Math.sin(age * 3.8F + p.phase()) * 24.0F);
                Matrix4f mat = ps.last().pose();
                addQuadTex(buf, mat, -hw, -hh, cz, 0, -hh, 0, 0, hh, 0, -hw, hh, cz, u0, 1, u0 + 0.25F, 0, 1.0F, 0.99F, 0.96F, pFade);
                addQuadTex(buf, mat, 0, -hh, 0, hw, -hh, cz, hw, hh, cz, 0, hh, 0, u0 + 0.25F, 1, u0 + 0.5F, 0, 0.96F, 0.94F, 0.90F, pFade);
                ps.popPose();
            }
            flushEnd(buf);
        }
        float fFade = (1.0F - span(age, 2.0F, 3.8F)) * alphaScale;
        if (fFade > 0.01F) {
            BufferBuilder buf = beginTex(GOOSE_FEATHER, false);
            float powAge = (float) Math.pow(age, 0.65D) * 1.15F;
            for (var f : scene.gooseFeathers) {
                float dist = powAge * f.speed(), hs = f.size() * 0.62F;
                ps.pushPose();
                ps.translate(f.dirX() * dist + (float) Math.sin(age * 3.1F + f.phase()) * f.driftAmp() * 1.35F, -0.10F + f.dirY() * dist - age * 0.12F, -1.35F + f.dirZ() * dist * 0.85F);
                mulEuler(ps, (float) Math.sin(age * 2.9F + f.phase()) * 52.0F + age * f.spinSpeed() * 0.35F, (float) Math.cos(age * 2.4F + f.phase()) * 28.0F,
                        (float) Math.sin(age * 3.5F + f.phase()) * 38.0F + age * f.spinSpeed() * 0.25F);
                addQuadTex(buf, ps.last().pose(), -hs, -hs, 0, hs, -hs, 0, hs, hs, 0, -hs, hs, 0, 0, 1, 1, 0, 1, 1, 1, fFade);
                ps.popPose();
            }
            flushEnd(buf);
        }
    }

    // =========================================================================
    // 第二幕：深空全景一镜到底
    // =========================================================================

    private static void computeAct2Camera(float t, float[] out) {
        float cx, cy, cz, lx, ly, lz, roll;
        if (t < PANORAMA_SETTLE) {
            float u = easeOutCubic(span(t, PANORAMA_START, PANORAMA_SETTLE)), rad = (float) Math.toRadians(Mth.lerp(u, -78, 0)), d = Mth.lerp(u, 2.55F, -STAGE_CENTER_Z);
            cx = (float) Math.sin(rad) * d; cy = Mth.lerp(u, 0.14F, 0); cz = STAGE_CENTER_Z + (float) Math.cos(rad) * d;
            lx = 0; ly = Mth.lerp(u, -0.32F, 0); lz = STAGE_CENTER_Z; roll = Mth.lerp(u, -8.5F, 0);
        } else if (t < COMET_SHOT_START) {
            float fr = (float) Math.sin(span(t, RIFT_PUNCH_TIME - 0.10F, MAGGOT_TOSS_TIME) * Math.PI), pan = easeInOutCubic(span(t, MAGGOT_TOSS_TIME, GOOSE_KICK_TIME));
            cx = -fr * 0.34F + pan * 0.14F; cy = -fr * 0.05F + pan * 0.06F; cz = -fr * 0.36F - pan * 0.15F;
            lx = -fr * 0.42F + pan * 0.10F; ly = -fr * 0.06F; lz = STAGE_CENTER_Z; roll = fr * 2.2F - pan * 1.6F;
        } else if (t < MAGGOT_IMPACT_TIME) {
            float rawU = span(t, COMET_SHOT_START, MAGGOT_IMPACT_TIME), u = (float) Math.pow(rawU, 0.72D);
            cx = Mth.lerp(u, 0.14F, EARTH_X); cy = Mth.lerp(u, 0.06F, EARTH_Y); cz = Mth.lerp(u, -0.15F, EARTH_Z + 10.20F);
            lx = Mth.lerp(u, 0.10F, EARTH_X); ly = Mth.lerp(u, 0, EARTH_Y); lz = Mth.lerp(u, STAGE_CENTER_Z, EARTH_Z);
            roll = Mth.lerp(u, -1.6F, 0) + (float) Math.sin(rawU * Math.PI) * 8.5F;
        } else if (t < WORLD_SHATTER_TIME) {
            float u = easeInOutCubic(span(t, MAGGOT_IMPACT_TIME, WORLD_SHATTER_TIME)), rad = (float) Math.toRadians(u * 8.0F), d = Mth.lerp(u, 10.20F, 9.65F);
            cx = EARTH_X + (float) Math.sin(rad) * d; cy = EARTH_Y + u * 0.24F; cz = EARTH_Z + (float) Math.cos(rad) * d;
            lx = EARTH_X; ly = EARTH_Y; lz = EARTH_Z; roll = u * 1.8F;
        } else {
            float pU = easeOutCubic(span(t, WORLD_SHATTER_TIME, CORE_DIVE_START)), dRaw = span(t, CORE_DIVE_START, ACT2_END), dU = dRaw * dRaw * (0.45F + 0.55F * dRaw);
            float rad = (float) Math.toRadians(Mth.lerp(pU, 8, 18) * (1.0F - smoothstep(span(dRaw, 0, 0.72F)))), d = Mth.lerp(dU, Mth.lerp(pU, 9.65F, 13.40F), 0.42F);
            cx = EARTH_X + (float) Math.sin(rad) * d; cy = EARTH_Y + Mth.lerp(pU, 0.24F, 0.72F) * (1.0F - dU); cz = EARTH_Z + (float) Math.cos(rad) * d;
            lx = EARTH_X; ly = EARTH_Y; lz = EARTH_Z; roll = Mth.lerp(pU, 1.8F, 3.2F) * (1.0F - dU) + easeInOutCubic(dRaw) * 15.0F;
        }
        float sh = Math.max(decaySq(t, RIFT_PUNCH_TIME, 0.34F, 0.17F), Math.max(decaySq(t, RIFT_RIP_START + 0.06F, 0.36F, 0.12F), decaySq(t, GOOSE_KICK_TIME, 0.34F, 0.27F)));
        if (t >= COMET_SHOT_START && t < MAGGOT_IMPACT_TIME) { float r = span(t, COMET_SHOT_START, MAGGOT_IMPACT_TIME); sh = Math.max(sh, 0.032F + 0.048F * r * r); }
        if (t >= MAGGOT_IMPACT_TIME && t < WORLD_SHATTER_TIME) {
            float imp = (1.0F - easeOutCubic(span(t, MAGGOT_IMPACT_TIME, MAGGOT_IMPACT_TIME + 0.36F))) * 0.28F;
            float ext = (t >= MAGGOT_EXIT_TIME && t < MAGGOT_EXIT_TIME + 0.38F) ? (1.0F - easeOutCubic(span(t, MAGGOT_EXIT_TIME, MAGGOT_EXIT_TIME + 0.38F))) * 0.18F : 0.0F;
            float pre = span(t, MAGGOT_IMPACT_TIME, WORLD_SHATTER_TIME);
            sh = Math.max(sh, Math.max(imp, ext) + 0.014F + 0.085F * pre * pre);
        } else if (t >= WORLD_SHATTER_TIME && t < WORLD_SHATTER_TIME + 0.85F) sh = Math.max(sh, decaySq(t, WORLD_SHATTER_TIME, 0.85F, 0.25F));
        else if (t >= CORE_DIVE_START + 0.45F && t < ACT2_END) sh = Math.max(sh, (float) Math.sin(span(t, CORE_DIVE_START + 0.45F, ACT2_END) * Math.PI) * 0.022F);
        out[0] = cx; out[1] = cy; out[2] = cz; out[3] = lx; out[4] = ly; out[5] = lz; out[6] = roll; out[7] = sh;
    }

    private static void renderAct2UnifiedSpaceScene(PoseStack ps, MultiBufferSource.BufferSource buffers, float t) {
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        ensureGpuAssets(scene);
        computeAct2Camera(t, SCRATCH_CAM);
        float camX = SCRATCH_CAM[0], camY = SCRATCH_CAM[1], camZ = SCRATCH_CAM[2];
        float fx = SCRATCH_CAM[3] - camX, fy = SCRATCH_CAM[4] - camY, fz = SCRATCH_CAM[5] - camZ, fl = Math.max(1e-5F, (float) Math.sqrt(fx * fx + fy * fy + fz * fz));
        fx /= fl; fy /= fl; fz /= fl;

        ps.pushPose();
        try {
            ps.translate((float) Math.sin(t * 92.0F) * SCRATCH_CAM[7], (float) Math.cos(t * 114.0F) * SCRATCH_CAM[7], 0.0F);
            ps.mulPose(Axis.ZP.rotationDegrees(SCRATCH_CAM[6]));
            ps.mulPose(Axis.XP.rotationDegrees((float) Math.toDegrees(-Math.atan2(fy, Math.max(1e-5F, (float) Math.sqrt(fx * fx + fz * fz))))));
            ps.mulPose(Axis.YP.rotationDegrees((float) Math.toDegrees(Math.atan2(fx, -fz))));

            ps.pushPose(); ps.mulPose(Axis.YP.rotationDegrees((t - PANORAMA_START) * 1.8F)); renderStarfield(ps); ps.popPose();
            SCRATCH_VEC.set(ENTRY_NORM_X, ENTRY_NORM_Y, ENTRY_NORM_Z).mul(ps.last().normal()).normalize();
            float viX = SCRATCH_VEC.x(), viY = SCRATCH_VEC.y(), viZ = SCRATCH_VEC.z();
            ps.translate(-camX, -camY, -camZ);

            renderEarthSystemInWorld(ps, scene, t, viX, viY, viZ);
            boolean fg = camZ > HUANG_Z + 0.55F;
            if (fg) {
                RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);
                boolean track = t >= RIFT_PUNCH_TIME && t <= MAGGOT_TOSS_TIME + 0.04F;
                if (track) SCRATCH_CAM_INV.set(ps.last().pose()).invert();
                SkyblockIntroHuangModel.renderHuangPanoramic(ps, buffers, t, HUANG_X, HUANG_Y, HUANG_Z, 192.0F, 0.72F, track ? SCRATCH_HAND : null);
                if (track) {
                    SCRATCH_VEC.set(SCRATCH_HAND[0], SCRATCH_HAND[1], SCRATCH_HAND[2]); SCRATCH_CAM_INV.transformPosition(SCRATCH_VEC);
                    SCRATCH_HAND_WORLD[0] = SCRATCH_VEC.x(); SCRATCH_HAND_WORLD[1] = SCRATCH_VEC.y(); SCRATCH_HAND_WORLD[2] = SCRATCH_VEC.z();
                    if (t >= MAGGOT_TOSS_TIME - 0.15F && (!hasCapturedReleasePos || t <= MAGGOT_TOSS_TIME)) {
                        System.arraycopy(SCRATCH_HAND_WORLD, 0, LAST_RELEASE_POS, 0, 3); hasCapturedReleasePos = true;
                    }
                }
                SkyblockIntroGooseModel.renderGoosePanoramic(ps, buffers, t, GOOSE_X, GOOSE_Y, GOOSE_Z, 0.35F);
                if (t >= RIFT_RIP_START + 0.22F && t < MAGGOT_TOSS_TIME) {
                    renderMaggotRiftExtraction(ps, buffers, t, SCRATCH_HAND_WORLD[0], SCRATCH_HAND_WORLD[1], SCRATCH_HAND_WORLD[2]);
                }
            }
            if (t >= MAGGOT_TOSS_TIME && t < MAGGOT_IMPACT_TIME + 0.02F) renderMaggotFlightAndPierce(ps, buffers, t, camZ);
            if (fg) {
                renderShatteredSpaceRift(ps, t, RIFT_X, RIFT_Y, RIFT_Z, camX, camY, camZ);
                renderGooseSpinKickArc(ps, t);
                if (t >= GOOSE_KICK_TIME) renderRadialImpact(ps, t - GOOSE_KICK_TIME, 0.52F, KICK_FOOT_X, KICK_FOOT_Y, KICK_FOOT_Z, KICK_DIR_X, KICK_DIR_Y, KICK_DIR_Z, true);
                float bAge = t - GOOSE_SMASH_IMPACT;
                if (bAge > 0.0F && bAge < 2.6F) {
                    ps.pushPose(); ps.translate(0.0F, 0.10F, -3.2F); ps.scale(1.50F, 1.50F, 1.50F);
                    renderBookSmashBurst(ps, bAge, (1.0F - span(bAge, 1.4F, 2.6F)) * 0.80F); ps.popPose();
                }
            }
            if (t >= MAGGOT_IMPACT_TIME && t < WORLD_SHATTER_TIME + 0.25F) {
                renderRadialImpact(ps, t - MAGGOT_IMPACT_TIME, 1.70F, ENTRY_WORLD_X, ENTRY_WORLD_Y, ENTRY_WORLD_Z, ENTRY_NORM_X, ENTRY_NORM_Y, ENTRY_NORM_Z, false);
            }
            if (t >= MAGGOT_EXIT_TIME && t < WORLD_SHATTER_TIME + 0.35F) renderBacksidePierceBurst(ps, t);
            renderAxialDetonationBurst(ps, t, t >= WORLD_SHATTER_TIME ? span(t, WORLD_SHATTER_TIME, DOT_ZOOM_START + 0.35F) : 0.0F);
            if ((t >= COMET_SHOT_START && t < MAGGOT_IMPACT_TIME + 0.08F) || (t >= CORE_DIVE_START + 0.65F && t < ACT2_END - 0.10F)) {
                renderDiveSpeedLinesScreenLocked(ps.last().pose(), t);
            }
        } finally { ps.popPose(); }
    }

    // =========================================================================
    // 空间裂隙、星蛆提取/飞踢弹道与撞击特效
    // =========================================================================

    private static void renderShatteredSpaceRift(PoseStack ps, float t, float rx, float ry, float rz, float camX, float camY, float camZ) {
        if (t < RIFT_PUNCH_TIME - 0.01F || t > RIFT_HEAL_END + 0.34F) return;
        float locT = Math.max(0.0F, t - RIFT_PUNCH_TIME), ageRip = Math.max(0.0F, t - RIFT_RIP_START);
        float s1U = easeOutQuint(span(t, RIFT_PUNCH_TIME, RIFT_PUNCH_TIME + 0.16F)), s2U = easeOutCubic(span(t, RIFT_RIP_START, MAGGOT_GRAB_TIME));
        float sh1 = span(t, RIFT_PUNCH_TIME, RIFT_PUNCH_TIME + 0.38F), sh2 = span(t, RIFT_RIP_START, RIFT_RIP_START + 0.44F);
        float healU = t < RIFT_HEAL_START ? 0.0F : (t <= RIFT_HEAL_END ? span(t, RIFT_HEAL_START, RIFT_HEAL_END) : 1.0F + span(t, RIFT_HEAL_END, RIFT_HEAL_END + 0.32F) * 0.55F);
        float dx = camX - rx, dy = camY - ry, dz = camZ - rz, lcz = dx * RIFT_YAW_SIN + dz * RIFT_YAW_COS, den = Math.max(Math.abs(lcz), 1.0F);
        float viewX = Mth.clamp((dx * RIFT_YAW_COS - dz * RIFT_YAW_SIN) / den, -2.0F, 2.0F), viewY = Mth.clamp(dy / den, -2.0F, 2.0F);
        float scX = 1.38F, scY = 1.56F;
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        ps.pushPose();
        try {
            ps.translate(rx, ry, rz); mulEuler(ps, RIFT_YAW_DEG, 0, -3.0F); ps.scale(scX, scY, 1.0F);
            Matrix4f baseMat = ps.last().pose();
            beginVfx(false);
            ShaderInstance dSh = SkyblockIntroShaders.getRiftDarkShader(), eSh = SkyblockIntroShaders.getRiftEnergyShader();
            if (dSh != null && eSh != null) {
                float fz = (lcz >= 0.0F ? 1.0F : -1.0F) * 0.014F;
                RenderSystem.setShaderTexture(0, SPACE_SHATTER); RenderSystem.setShaderTexture(1, SPACE_SHATTER_MASK);
                for (int pass = 0; pass < 2; pass++) {
                    ShaderInstance sh = pass == 0 ? dSh : eSh;
                    sh.safeGetUniform("EnergyPass").set((float) pass); sh.safeGetUniform("PortalParams").set(locT, s1U, s2U, healU);
                    sh.safeGetUniform("PortalSeed").set(3.7F); sh.safeGetUniform("CutProgress").set(sh1, sh2); sh.safeGetUniform("PortalView").set(viewX, viewY);
                    RenderSystem.setShader(() -> sh);
                    buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                    vtx(buf, baseMat, -1.5F, -1.5F, fz).uv(-1.5F, -1.5F).endVertex(); vtx(buf, baseMat,  1.5F, -1.5F, fz).uv( 1.5F, -1.5F).endVertex();
                    vtx(buf, baseMat,  1.5F,  1.5F, fz).uv( 1.5F,  1.5F).endVertex(); vtx(buf, baseMat, -1.5F,  1.5F, fz).uv(-1.5F,  1.5F).endVertex();
                    flush(buf);
                }
                RenderSystem.setShaderTexture(1, 0);
            }
            resetVanillaBlend();

            float pull = 1.0F - smoothstep(span(healU, 0.0F, 0.92F)) * 0.92F, vis = 1.0F - smoothstep(span(healU, 0.68F, 1.15F));
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            if (vis > 0.02F && s1U > 0.02F) {
                boolean began = false;
                for (int i = 0; i < 22; i++) {
                    boolean w2 = i >= 10; float wa = w2 ? ageRip : locT;
                    if (wa <= 0.005F) continue;
                    if (!began) { buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR); began = true; }
                    float s = i * 23.17F + 3.7F, pop = easeOutQuint(Math.min(1.0F, wa / 0.12F)), tr = easeOutCubic(Math.min(1.0F, wa * (w2 ? 1.45F : 1.25F)));
                    double ang = riftHash(s + 1) * Math.PI * 2.0D;
                    float rd = (0.28F + tr * (w2 ? 0.88F : 0.68F) * (0.55F + riftHash(s + 4) * 0.65F)) * pull;
                    ps.pushPose();
                    ps.translate((float) Math.cos(ang) * rd * 0.82F, (float) Math.sin(ang) * rd * 0.96F - wa * wa * 0.04F * pull, -(0.12F + tr * (0.24F + riftHash(s + 9) * 0.45F)) * pull);
                    ps.scale(1.0F / scX, 1.0F / scY, 1.0F);
                    float sp = (130.0F + riftHash(s + 13) * 220.0F) * ((i % 2 == 0) ? 1.0F : -1.0F);
                    mulEuler(ps, wa * sp + riftHash(s + 17) * 180.0F, wa * sp * 0.70F + riftHash(s + 21) * 180.0F, riftHash(s + 25) * 360.0F);
                    Matrix4f sm = ps.last().pose();
                    float sz = (0.032F + riftHash(s + 29) * 0.048F) * pop * (0.35F + 0.65F * pull);
                    float a = (0.72F + 0.24F * (0.65F + 0.35F * Math.abs((float) Math.sin(wa * 11.0F + s)))) * vis;
                    vtx(buf, sm, -sz * 0.90F, -sz * 0.42F, 0).color(0.92F, 1.00F, 1.00F, a).endVertex();
                    vtx(buf, sm,  sz * 0.98F, -sz * 0.16F, 0).color(0.32F, 0.92F, 1.00F, a * 0.92F).endVertex();
                    vtx(buf, sm, (riftHash(s + 33) - 0.5F) * sz * 0.85F, sz * 0.94F, 0).color(0.70F, 0.98F, 1.00F, a * 0.96F).endVertex();
                    ps.popPose();
                }
                if (began) flush(buf);
            }
            if (ageRip > 0.02F && vis > 0.02F) {
                float pop = easeOutCubic(Math.min(1.0F, ageRip * 2.2F));
                buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i < 14; i++) {
                    float s = i * 31.7F + 9.2F, dist = (0.24F + pop * (0.34F + riftHash(s + 5) * 0.48F)) * pull;
                    double ang = riftHash(s + 2) * Math.PI * 2.0D;
                    baseMat.transformPosition((float) Math.cos(ang) * dist * 0.78F, (float) Math.sin(ang) * dist * 0.94F + (float) Math.sin(locT * 3.4F + i) * 0.015F, -(0.06F + riftHash(s + 8) * 0.28F) * pull, SCRATCH_VEC);
                    float hs = (0.016F + (i % 3) * 0.006F) * pop * (0.35F + 0.65F * pull), cx = SCRATCH_VEC.x(), cy = SCRATCH_VEC.y(), cz = SCRATCH_VEC.z();
                    boolean red = i % 2 == 0;
                    quadCol2(buf, null, cx - hs, cy - hs, cz, cx + hs, cy - hs, cz, cx + hs, cy + hs, cz, cx - hs, cy + hs, cz,
                            red ? 1.00F : 0.34F, red ? 0.14F : 0.95F, red ? 0.24F : 1.00F, 0.94F * vis * pop,
                            red ? 1.00F : 0.34F, red ? 0.14F : 0.95F, red ? 0.24F : 1.00F, 0.94F * vis * pop);
                }
                flush(buf);
            }
        } finally { endVfx(); resetVanillaBlend(); ps.popPose(); }
    }

    private static float riftHash(float v) { double n = Math.sin(v * 12.9898D) * 43758.5453D; return (float) (n - Math.floor(n)); }

    private static void renderMaggotRiftExtraction(PoseStack ps, MultiBufferSource.BufferSource buffers, float t, float hx, float hy, float hz) {
        float lock = MAGGOT_GRAB_TIME + 0.04F, mx, my, mz, stX, stYZ, wr, ms;
        if (t < lock) {
            float u = easeOutCubic(span(t, RIFT_RIP_START + 0.22F, lock)), sq = (float) Math.sin(u * Math.PI);
            mx = Mth.lerp(u, RIFT_X - 0.18F * RIFT_YAW_SIN, hx); my = Mth.lerp(u, RIFT_Y + 0.01F, hy) + sq * 0.025F; mz = Mth.lerp(u, RIFT_Z - 0.18F * RIFT_YAW_COS, hz);
            stX = 1.0F + sq * 0.28F; stYZ = 1.0F - sq * 0.18F; ms = Mth.lerp(u, 0.20F, 0.54F); wr = 1.35F;
        } else {
            float u = span(t, lock, RIFT_HEAL_START + 0.04F), res = (float) Math.sin(u * Math.PI) * (1.0F - u) * 0.11F, str = (float) Math.sin(u * Math.PI) * (1.0F - u * 0.5F);
            mx = Mth.lerp(res, hx, RIFT_X); my = Mth.lerp(res, hy, RIFT_Y); mz = Mth.lerp(res, hz, RIFT_Z);
            stX = 1.0F + str * 0.16F; stYZ = 1.0F - str * 0.09F; ms = 0.54F; wr = 1.45F - u * 0.35F;
        }
        ps.pushPose();
        try {
            ps.translate(mx, my, mz); mulEuler(ps, 72.0F + (float) Math.sin(t * 18.0F) * 18.0F, 0, -24.0F + (float) Math.cos(t * 22.0F) * 16.0F);
            ps.scale(stX, stYZ, stYZ);
            SkyblockIntroMaggotModel.renderMaggot(ps, buffers, t, wr, 0.86F, ms, true);
        } finally { ps.popPose(); }
    }

    private static void renderGooseSpinKickArc(PoseStack ps, float t) {
        float start = MAGGOT_TOSS_TIME + 0.36F, end = GOOSE_KICK_HITSTOP_END + 0.22F;
        if (t < start || t > end) return;
        float alpha = smoothstep(span(t, start, start + 0.10F)) * (1.0F - easeOutCubic(span(t, GOOSE_KICK_HITSTOP_END, end)));
        if (alpha <= 0.02F) return;
        ps.pushPose();
        try {
            ps.translate(0.84F, 0.24F, -4.74F); ps.mulPose(Axis.ZP.rotationDegrees(-24.0F)); ps.mulPose(Axis.XP.rotationDegrees(78.0F));
            ps.mulPose(Axis.ZP.rotationDegrees(-140.0F + easeInOutCubic(span(t, start, GOOSE_KICK_TIME)) * 400.0F));
            Matrix4f mat = ps.last().pose();
            BufferBuilder buf = beginCol(true);
            float sweep = (float) Math.toRadians(210.0D), rIn = 0.44F, rOut = 0.78F;
            for (int i = 0; i < 28; i++) {
                float f0 = i / 28.0F, f1 = (i + 1) / 28.0F, a0 = -sweep * (1.0F - f0), a1 = -sweep * (1.0F - f1);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float w0 = rOut - (rOut - rIn) * (1.0F - f0 * 0.85F), w1 = rOut - (rOut - rIn) * (1.0F - f1 * 0.85F);
                quadRibbon(buf, mat, c0 * rIn, s0 * rIn, 0, c0 * w0, s0 * w0, 0, c1 * w1, s1 * w1, 0, c1 * rIn, s1 * rIn, 0,
                        1.0F, 0.78F, 0.34F, f0 * f0 * alpha * 0.22F, f1 * f1 * alpha * 0.22F, 1.0F, 0.96F, 0.82F, f0 * f0 * alpha * 0.88F, f1 * f1 * alpha * 0.88F);
            }
            flushEnd(buf);
        } finally { ps.popPose(); }
    }

    private static void renderMaggotFlightAndPierce(PoseStack ps, MultiBufferSource.BufferSource buffers, float t, float camZ) {
        float mx, my, mz, sX, sY, sZ, scX = 0.56F, scY = 0.56F, scZ = 0.56F, wr, curl;
        if (t < GOOSE_KICK_TIME) {
            float u = span(t, MAGGOT_TOSS_TIME, GOOSE_KICK_TIME), inv = 1.0F - u;
            float p0x = LAST_RELEASE_POS[0], p0y = LAST_RELEASE_POS[1], p0z = LAST_RELEASE_POS[2];
            mx = inv * inv * p0x + inv * u * (p0x + KICK_FOOT_X) + u * u * KICK_FOOT_X;
            my = inv * inv * p0y + 2.0F * inv * u * (Math.max(p0y, KICK_FOOT_Y) + 1.05F) + u * u * KICK_FOOT_Y;
            mz = inv * inv * p0z + 2.0F * inv * u * ((p0z + KICK_FOOT_Z) * 0.5F + 0.08F) + u * u * KICK_FOOT_Z;
            sY = 75.0F + u * 380.0F; sX = u * 520.0F; sZ = -20.0F + u * 240.0F; wr = 1.10F; curl = 0.90F;
        } else if (t < GOOSE_KICK_HITSTOP_END) {
            float vib = (float) Math.sin(t * 145.0F) * 0.025F;
            mx = KICK_FOOT_X + vib; my = KICK_FOOT_Y - vib * 0.6F; mz = KICK_FOOT_Z;
            sY = 95.0F; sX = 24.0F; sZ = -18.0F; scX = scY = 0.78F; scZ = 0.28F; wr = 0.15F; curl = 1.15F;
        } else {
            float u = span(t, GOOSE_KICK_HITSTOP_END, MAGGOT_IMPACT_TIME), s = u * (0.62F + 0.38F * u);
            mx = Mth.lerp(s, KICK_FOOT_X, ENTRY_WORLD_X); my = Mth.lerp(s, KICK_FOOT_Y, ENTRY_WORLD_Y); mz = Mth.lerp(s, KICK_FOOT_Z, ENTRY_WORLD_Z);
            sY = 95.0F + u * 1850.0F; sX = u * 2700.0F; sZ = u * 1240.0F; scX = scY = Mth.lerp(u, 0.48F, 0.52F); scZ = Mth.lerp(u, 1.38F, 1.62F); wr = 0.14F; curl = 0.92F;

            float tailS = Math.max(Math.max(0.0F, s - 0.46F), Mth.clamp(((camZ - 1.35F) - KICK_FOOT_Z) / (ENTRY_WORLD_Z - KICK_FOOT_Z), 0.0F, s));
            renderStraightCometTail(ps, Mth.lerp(tailS, KICK_FOOT_X, ENTRY_WORLD_X), Mth.lerp(tailS, KICK_FOOT_Y, ENTRY_WORLD_Y), Mth.lerp(tailS, KICK_FOOT_Z, ENTRY_WORLD_Z), mx, my, mz, t, 1.35F);

            BufferBuilder buf = null;
            for (int b = 0; b < 3; b++) {
                float trig = 0.06F + b * 0.24F;
                if (u <= trig) continue;
                float bu = Mth.clamp((u - trig) / 0.34F, 0.0F, 1.0F), a = (1.0F - bu) * (1.0F - bu) * 0.85F;
                float bs = trig * (0.62F + 0.38F * trig), bz = Mth.lerp(bs, KICK_FOOT_Z, ENTRY_WORLD_Z);
                if (a <= 0.02F || bz >= camZ - 0.55F) continue;
                if (buf == null) buf = beginCol(true);
                ps.pushPose();
                ps.translate(Mth.lerp(bs, KICK_FOOT_X, ENTRY_WORLD_X), Mth.lerp(bs, KICK_FOOT_Y, ENTRY_WORLD_Y), bz);
                appendFeatheredRing(buf, ps.last().pose(), 0.36F + easeOutCubic(bu) * 2.15F, 0.085F * (1.0F - bu * 0.35F), 0.85F, 0.96F, 1.00F, a);
                ps.popPose();
            }
            if (buf != null) flushEnd(buf);
        }
        RenderSystem.setShaderLights(ACT1_LIGHT_0, ACT1_LIGHT_1);
        ps.pushPose();
        try {
            ps.translate(mx, my, mz); mulEuler(ps, sY, sX, sZ); ps.scale(scX / 0.56F, scY / 0.56F, scZ / 0.56F);
            SkyblockIntroMaggotModel.renderMaggot(ps, buffers, t, wr, curl, 0.56F, true);
        } finally { ps.popPose(); }
    }

    private static void renderStraightCometTail(PoseStack ps, float sx, float sy, float sz, float hx, float hy, float hz, float t, float intensity) {
        float dx = hx - sx, dy = hy - sy, dz = hz - sz, len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (intensity <= 0.01F || len < 0.05F) return;
        float dirX = dx / len, dirY = dy / len, dirZ = dz / len;
        orthonormalBasis(dirX, dirY, dirZ, SCRATCH_BASIS);
        float u1x = SCRATCH_BASIS[0], u1y = SCRATCH_BASIS[1], u1z = SCRATCH_BASIS[2], u2x = SCRATCH_BASIS[3], u2y = SCRATCH_BASIS[4], u2z = SCRATCH_BASIS[5];
        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = beginCol(true);
        float coneLen = Math.min(len * 0.65F, 1.85F);
        for (int r = 0; r < 6; r++) {
            float f0 = r / 6.0F, f1 = (r + 1) / 6.0F, d0 = 0.24F - f0 * coneLen, d1 = 0.24F - f1 * coneLen;
            float rad0 = 0.56F * (float) Math.sqrt(f0), rad1 = 0.56F * (float) Math.sqrt(f1);
            float a0 = (float) Math.sin(f0 * Math.PI) * (1.0F - f0 * 0.45F) * 0.34F * intensity, a1 = (float) Math.sin(f1 * Math.PI) * (1.0F - f1 * 0.45F) * 0.34F * intensity;
            float r0c = Mth.lerp(f0, 0.96F, 0.36F), g0c = Mth.lerp(f0, 0.99F, 0.88F), r1c = Mth.lerp(f1, 0.96F, 0.36F), g1c = Mth.lerp(f1, 0.99F, 0.88F);
            float c0x = hx + dirX * d0, c0y = hy + dirY * d0, c0z = hz + dirZ * d0, c1x = hx + dirX * d1, c1y = hy + dirY * d1, c1z = hz + dirZ * d1;
            for (int j = 0; j < 24; j++) {
                int i0 = j * 3, i1 = i0 + 3;
                float n0x = u1x * COS72[i0] + u2x * SIN72[i0], n0y = u1y * COS72[i0] + u2y * SIN72[i0], n0z = u1z * COS72[i0] + u2z * SIN72[i0];
                float n1x = u1x * COS72[i1] + u2x * SIN72[i1], n1y = u1y * COS72[i1] + u2y * SIN72[i1], n1z = u1z * COS72[i1] + u2z * SIN72[i1];
                quadCol2(buf, mat, c0x + n0x * rad0, c0y + n0y * rad0, c0z + n0z * rad0, c0x + n1x * rad0, c0y + n1y * rad0, c0z + n1z * rad0,
                        c1x + n1x * rad1, c1y + n1y * rad1, c1z + n1z * rad1, c1x + n0x * rad1, c1y + n0y * rad1, c1z + n0z * rad1, r0c, g0c, 1, a0, r1c, g1c, 1, a1);
            }
        }
        for (int i = 0; i < 16; i++) {
            double ang = (Math.PI * 2.0D * i) / 16.0D + t * 2.4D;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), rad = 0.14F + (i % 4) * 0.085F;
            float ph = (t * 6.0F + i * 0.237F) % 1.0F, dH = ph * Math.min(len * 0.78F, 2.2F), sLen = 0.42F + (i % 3) * 0.22F;
            float x0 = hx - dirX * dH + (u1x * ca + u2x * sa) * rad, y0 = hy - dirY * dH + (u1y * ca + u2y * sa) * rad, z0 = hz - dirZ * dH + (u1z * ca + u2z * sa) * rad;
            float px = (-u1x * sa + u2x * ca) * 0.014F, py = (-u1y * sa + u2y * ca) * 0.014F, pz = (-u1z * sa + u2z * ca) * 0.014F;
            float fa = (1.0F - ph) * (float) Math.sin(ph * Math.PI) * 0.78F * intensity;
            vtx(buf, mat, x0 - px, y0 - py, z0 - pz).color(0.92F, 0.98F, 1.0F, fa).endVertex();
            vtx(buf, mat, x0 + px, y0 + py, z0 + pz).color(0.92F, 0.98F, 1.0F, fa).endVertex();
            vtx(buf, mat, x0 - dirX * sLen, y0 - dirY * sLen, z0 - dirZ * sLen).color(0.38F, 0.88F, 1.0F, 0.0F).endVertex();
        }
        flush(buf);

        buf = beginTex(GLOW_SOFT, true);
        extractBillboardBasis(mat, SCRATCH_BASIS);
        for (int i = 0; i < 14; i++) {
            float f = i / 13.0F, dist = f * Math.min(len * 0.85F, 3.2F);
            addBillboardTex(buf, mat, hx - dirX * dist, hy - dirY * dist, hz - dirZ * dist, SCRATCH_BASIS,
                    Mth.lerp(f, 1.18F, 0.34F), Mth.lerp(f, 0.88F, 0.34F), Mth.lerp(f, 0.97F, 0.82F), 1.0F, (1.0F - f) * (1.0F - f) * 0.42F * intensity);
        }
        flushEnd(buf);
        RenderSystem.disableBlend();
    }

    private static void renderRadialImpact(PoseStack ps, float age, float maxAge, float x, float y, float z, float nx, float ny, float nz, boolean kick) {
        if (age < 0.0F || age > maxAge) return;
        ps.pushPose();
        try {
            ps.translate(kick ? x : x + nx * 0.10F, kick ? y : y + ny * 0.10F, kick ? z : z + nz * 0.10F);
            if (!kick) { SCRATCH_AXIS.set(nx, ny, nz).normalize(); ps.mulPose(SCRATCH_QUAT.identity().rotationTo(0, 0, 1, SCRATCH_AXIS.x(), SCRATCH_AXIS.y(), SCRATCH_AXIS.z())); }
            float u = easeOutCubic(Math.min(1.0F, age / maxAge)), coreFade = kick ? (1.0F - u) : (1.0F - easeOutCubic(span(age, 0.0F, 1.25F)));
            if (coreFade > 0.01F) {
                BufferBuilder buf = beginTex(GLOW_SOFT, true);
                float s = kick ? (0.80F + u * 1.35F) : ((1.50F + age * 1.40F) * 1.05F), zO = kick ? 0.0F : 0.05F;
                addQuadTex(buf, ps.last().pose(), -s, -s, zO, s, -s, zO, s, s, zO, -s, s, zO, 0, 1, 1, 0, 1.0F, kick ? 0.95F : 0.80F, kick ? 0.74F : 0.42F, coreFade * 0.96F);
                flushEnd(buf);
            }
            if (kick) { SCRATCH_AXIS.set(nx, ny, nz).normalize(); ps.mulPose(SCRATCH_QUAT.identity().rotationTo(0, 0, 1, SCRATCH_AXIS.x(), SCRATCH_AXIS.y(), SCRATCH_AXIS.z())); }
            float rayEnd = kick ? maxAge : 0.65F;
            if (age < rayEnd) {
                Matrix4f m = ps.last().pose();
                BufferBuilder buf = beginCol(true);
                float su = easeOutCubic(age / rayEnd), sa = kick ? (1.0F - su) * 0.96F : (1.0F - su) * (1.0F - su) * 0.95F;
                appendStarburstRays(buf, m, kick ? 12 : 10, kick ? 0.14F : 0.25F, kick ? 0.0F : 0.06F, 0.0F,
                        kick ? (0.35F + su * 1.45F) : (0.65F + su * 2.40F) * 1.05F, 1.15F, 0.72F,
                        (kick ? 0.065F : 0.14F) * (1.0F - su * (kick ? 0.55F : 0.45F)), (kick ? 0.036F : 0.08F) * (1.0F - su * (kick ? 0.55F : 0.45F)),
                        1.0F, kick ? 0.98F : 0.96F, kick ? 0.86F : 0.82F, sa, sa, 1.0F, kick ? 0.78F : 0.44F, kick ? 0.34F : 0.10F);
                float ringEnd = kick ? 0.24F : 0.42F;
                if (age < ringEnd) {
                    float ru = easeOutCubic(age / ringEnd);
                    appendFeatheredRing(buf, m, kick ? (0.14F + ru * 0.85F) : (0.28F + ru * 2.55F) * 1.05F,
                            (kick ? 0.022F : 0.024F) * (1.0F - ru * 0.5F), 1.0F, kick ? 0.95F : 0.84F, kick ? 0.74F : 0.46F, (1.0F - ru) * (1.0F - ru) * 0.92F);
                }
                flushEnd(buf);
            }
        } finally { ps.popPose(); }
    }

    private static void renderBacksidePierceBurst(PoseStack ps, float t) {
        float age = t - MAGGOT_EXIT_TIME;
        if (age < 0.0F || age > 1.05F) return;
        float bu = easeOutCubic(Math.min(1.0F, age / 0.55F)), fade = 1.0F - smoothstep(span(age, 0.30F, 1.05F));
        if (fade <= 0.01F) return;
        ps.pushPose();
        try {
            float pr = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS, hR = pr * (1.35F + bu * 1.45F), iR = hR * 0.72F;
            ps.translate(EARTH_X, EARTH_Y, EARTH_Z - pr - 0.55F);
            Matrix4f mat = ps.last().pose();
            BufferBuilder buf = beginTex(GLOW_SOFT, true);
            addQuadTex(buf, mat, -hR, -hR, 0, hR, -hR, 0, hR, hR, 0, -hR, hR, 0, 0, 1, 1, 0, 1.00F, 0.56F, 0.16F, fade * 0.90F);
            addQuadTex(buf, mat, -iR, -iR, 0.02F, iR, -iR, 0.02F, iR, iR, 0.02F, -iR, iR, 0.02F, 0, 1, 1, 0, 1.00F, 0.96F, 0.80F, fade * 0.86F);
            flush(buf);

            buf = beginCol(true);
            appendStarburstRays(buf, mat, 12, 0.18F, 0.01F, pr * 0.85F, pr * (0.45F + 0.55F * bu), 2.55F, 2.00F,
                    0.34F * (1.0F - bu * 0.30F), 0.20F * (1.0F - bu * 0.30F), 1.00F, 0.94F, 0.72F, fade * 0.90F, fade * 0.65F, 1.00F, 0.44F, 0.10F);
            for (int i = 0; i < 18; i++) {
                double ang = (Math.PI * 2.0D * i) / 18.0D + (i % 3) * 0.13D;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), rS = pr * (0.95F + bu * (0.85F + (i % 4) * 0.38F)), rE = rS + 0.65F + (i % 3) * 0.42F;
                float hw = 0.055F * (1.0F - bu * 0.45F), zB = -0.35F - bu * (1.8F + (i % 5) * 0.55F);
                vtx(buf, mat, ca * rE + sa * hw, sa * rE - ca * hw, zB).color(1.00F, 0.90F, 0.58F, fade * 0.92F).endVertex();
                vtx(buf, mat, ca * rE - sa * hw, sa * rE + ca * hw, zB).color(1.00F, 0.90F, 0.58F, fade * 0.92F).endVertex();
                vtx(buf, mat, ca * rS, sa * rS, zB + 0.6F).color(1.00F, 0.36F, 0.06F, 0.0F).endVertex();
            }
            if (age < 0.58F) {
                float ru = easeOutCubic(age / 0.58F);
                appendFeatheredRing(buf, mat, pr * (1.02F + ru * 2.15F), 0.032F * (1.0F - ru * 0.5F), 1.00F, 0.86F, 0.50F, (1.0F - ru) * (1.0F - ru) * 0.92F);
            }
            flushEnd(buf);
        } finally { ps.popPose(); }
    }

    // =========================================================================
    // 地球系统（单次 GPU 静态 VBO + LUT Draw Call）与深空星场
    // =========================================================================

    private static void renderEarthSystemInWorld(PoseStack ps, SkyblockIntroPlanetA1 scene, float t, float viX, float viY, float viZ) {
        boolean impacted = t >= MAGGOT_IMPACT_TIME, shattered = t >= WORLD_SHATTER_TIME;
        float crack = impacted ? smoothstep(span(t, MAGGOT_IMPACT_TIME, WORLD_SHATTER_TIME - 0.08F)) : 0.0F;
        float bCrack = impacted ? smoothstep(span(t, BLACK_CRACK_START, WORLD_SHATTER_TIME - 0.04F)) : 0.0F;
        float shU = shattered ? span(t, WORLD_SHATTER_TIME, CORE_DIVE_START) : 0.0F, diveLin = shattered ? span(t, CORE_DIVE_START, ACT2_END) : 0.0F;
        float drift = diveLin * diveLin * 0.45F, dotZoom = easeInQuart(span(t, DOT_ZOOM_START, ACT2_END));

        ps.pushPose();
        try {
            ps.translate(EARTH_X, EARTH_Y, EARTH_Z);
            ps.mulPose(Axis.ZP.rotationDegrees(10.5F)); ps.mulPose(Axis.XP.rotationDegrees(12.0F));
            ps.mulPose(Axis.YP.rotationDegrees(-38.0F + (t - COMET_SHOT_START) * 6.5F));

            ShaderInstance sh = SkyblockIntroShaders.getPlanetShader();
            if (sh != null && planetVbo != null && planetLutTexId >= 0) {
                RenderSystem.enableDepthTest(); RenderSystem.depthMask(true); RenderSystem.disableBlend(); RenderSystem.enableCull();
                RenderSystem.setShaderTexture(0, PLANET_ALBEDO); RenderSystem.setShaderTexture(1, planetLutTexId);
                Matrix3f pn = ps.last().normal();
                sh.safeGetUniform("TimeSec").set(t); sh.safeGetUniform("CrackProgress").set(shU > 0.0F ? 1.0F : crack);
                sh.safeGetUniform("BlackCrack").set(shU > 0.0F ? 0.0F : bCrack); sh.safeGetUniform("ShatterAmount").set(shU);
                sh.safeGetUniform("ImpactDir").set(viX, viY, viZ); sh.safeGetUniform("AnimExtra").set(drift, diveLin, shattered ? 1.0F : 0.0F, 0.0F);
                sh.safeGetUniform("CamAxis").set(pn.m02(), pn.m12(), pn.m22());
                planetVbo.bind(); planetVbo.drawWithShader(ps.last().pose(), SCRATCH_PERSP, sh); VertexBuffer.unbind();
                RenderSystem.setShaderTexture(1, 0); resetVanillaBlend(); RenderSystem.disableBlend();
            }
            if (shattered) {
                renderLiquidOuterCore(ps, t, shU, diveLin);
                renderDebrisShards(ps, scene, shU, drift);
                renderShatterCoreArcs(ps, t, shU, diveLin);
            }
            renderCenterSurvivingStarlight(ps, shU, diveLin, dotZoom, t);
            if (shattered) renderOrbitalRings(ps, t);
        } finally { ps.popPose(); }
    }

    private static void renderLiquidOuterCore(PoseStack ps, float t, float shU, float diveLin) {
        if (shU <= 0.005F) return;
        float alpha = easeOutCubic(span(shU, 0.01F, 0.18F)) * (1.0F - smoothstep(span(diveLin, 0.85F, 1.0F)));
        if (alpha <= 0.01F) return;
        BufferBuilder buf = beginCol(true);
        for (int rb = 0; rb < 5; rb++) {
            float spd = (rb % 2 == 0 ? 1.0F : -1.0F) * (46.0F + rb * 12.0F), baseR = 0.94F + rb * 0.12F + shU * 0.16F + diveLin * 0.12F;
            ps.pushPose();
            ps.mulPose(Axis.ZP.rotationDegrees(rb * 44.0F - 24.0F)); ps.mulPose(Axis.XP.rotationDegrees((rb - 2) * 34.0F + 18.0F)); ps.mulPose(Axis.ZP.rotationDegrees(t * spd));
            Matrix4f mat = ps.last().pose();
            for (int s = 0; s < RIBBON_SEGS; s++) {
                double a0 = (Math.PI * 2.0D * s) / RIBBON_SEGS, a1 = (Math.PI * 2.0D * (s + 1)) / RIBBON_SEGS;
                float c0 = RIBBON_COS[s], s0 = RIBBON_SIN[s], c1 = RIBBON_COS[s + 1], s1 = RIBBON_SIN[s + 1];
                float w0 = 0.65F + 0.35F * (float) Math.sin(a0 * 3.0D + t * 5.2D + rb * 1.7D), w1 = 0.65F + 0.35F * (float) Math.sin(a1 * 3.0D + t * 5.2D + rb * 1.7D);
                float z0 = (float) Math.sin(a0 * 2.0D - t * 4.0D + rb) * 0.11F, z1 = (float) Math.sin(a1 * 2.0D - t * 4.0D + rb) * 0.11F;
                float r0 = baseR + (w0 - 0.65F) * 0.16F, r1 = baseR + (w1 - 0.65F) * 0.16F, hw0 = 0.085F * w0, hw1 = 0.085F * w1;
                float al0 = alpha * (0.28F + 0.42F * w0), al1 = alpha * (0.28F + 0.42F * w1);
                quadRibbon(buf, mat, c0 * (r0 - hw0), s0 * (r0 - hw0), z0, c0 * r0, s0 * r0, z0, c1 * r1, s1 * r1, z1, c1 * (r1 - hw1), s1 * (r1 - hw1), z1,
                        1.0F, 0.72F, 0.12F, al0 * 0.25F, al1 * 0.25F, 1.0F, 0.94F, 0.48F, al0, al1);
                quadRibbon(buf, mat, c0 * r0, s0 * r0, z0, c0 * (r0 + hw0), s0 * (r0 + hw0), z0, c1 * (r1 + hw1), s1 * (r1 + hw1), z1, c1 * r1, s1 * r1, z1,
                        1.0F, 0.94F, 0.48F, al0, al1, 1.0F, 0.64F, 0.08F, al0 * 0.20F, al1 * 0.20F);
            }
            ps.popPose();
        }
        flush(buf);

        buf = beginTex(GLOW_SOFT, true);
        Matrix4f mat = ps.last().pose();
        extractBillboardBasis(mat, SCRATCH_BASIS);
        for (int i = 0; i < 36; i++) {
            double lat = ((i % 7) - 3) * 0.26D, lon = (Math.PI * 2.0D * i) / 36.0D + t * (1.35D + (i % 4) * 0.28D);
            float rad = 0.96F + (i % 5) * 0.11F + shU * 0.18F, cl = (float) Math.cos(lat);
            addBillboardTex(buf, mat, (float) (Math.cos(lon) * cl) * rad, (float) Math.sin(lat) * rad, (float) (Math.sin(lon) * cl) * rad,
                    SCRATCH_BASIS, (i % 3 == 0) ? 0.52F : 0.34F, 1.00F, 0.78F, 0.18F, alpha * (0.65F + 0.35F * (float) Math.sin(t * 9.0F + i * 1.7F)) * 0.46F);
        }
        flushEnd(buf);
    }

    private static void renderOrbitalRings(PoseStack ps, float t) {
        float baseAge = t - WORLD_SHATTER_TIME;
        if (baseAge <= 0.001F || baseAge > 3.60F) return;
        BufferBuilder buf = null;
        float pr = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS;
        for (float[] r : ORBIT_RINGS) {
            float age = baseAge - r[0];
            if (age <= 0.0F || age >= r[1]) continue;
            float u = Mth.clamp(age / r[1], 0.0F, 1.0F), a = smoothstep(span(u, 0.0F, r[15])) * (float) Math.pow(1.0F - u, r[14]) * r[13];
            if (a <= 0.01F) continue;
            if (buf == null) buf = beginCol(true);
            ps.pushPose();
            ps.mulPose(Axis.XP.rotationDegrees(r[7])); ps.mulPose(Axis.ZP.rotationDegrees(r[8] + age * r[9]));
            appendFeatheredRing(buf, ps.last().pose(), pr * (r[2] + easeOutCubic(u) * r[3] + u * r[4]), r[5] + u * r[6], r[10], r[11], r[12], a);
            ps.popPose();
        }
        if (buf != null) flushEnd(buf);
    }

    private static void renderAxialDetonationBurst(PoseStack ps, float t, float shU) {
        if (t < WORLD_SHATTER_TIME - 0.12F || t >= WORLD_SHATTER_TIME + 1.15F) return;
        float fa = (t < WORLD_SHATTER_TIME + 0.08F ? easeOutCubic(span(t, WORLD_SHATTER_TIME - 0.12F, WORLD_SHATTER_TIME + 0.08F))
                : 1.0F - easeOutCubic(span(t, WORLD_SHATTER_TIME + 0.08F, WORLD_SHATTER_TIME + 1.15F))) * 0.92F;
        if (fa <= 0.01F) return;
        Matrix4f mat = ps.last().pose();
        extractBillboardBasis(mat, SCRATCH_BASIS);
        BufferBuilder buf = beginTex(GLOW_SOFT, true);
        float cs = 8.5F + shU * 5.0F;
        addBillboardTex(buf, mat, EARTH_X, EARTH_Y, EARTH_Z, SCRATCH_BASIS, cs * 1.45F, 1.00F, 0.56F, 0.16F, fa * 0.65F);
        addBillboardTex(buf, mat, EARTH_X, EARTH_Y, EARTH_Z, SCRATCH_BASIS, cs * 0.62F, 1.00F, 0.96F, 0.82F, fa * 0.94F);
        flushEnd(buf);

        float rf = fa * (1.0F - span(t, WORLD_SHATTER_TIME + 0.12F, WORLD_SHATTER_TIME + 0.85F));
        if (rf > 0.02F) {
            buf = beginCol(true);
            float reach = (4.2F + shU * 6.5F) * (0.45F + 0.55F * rf);
            float rx = SCRATCH_BASIS[0], ry = SCRATCH_BASIS[1], rz = SCRATCH_BASIS[2], ux = SCRATCH_BASIS[3], uy = SCRATCH_BASIS[4], uz = SCRATCH_BASIS[5];
            for (int i = 0; i < 12; i++) {
                double ang = (Math.PI * 2.0D * i) / 12.0D + 0.12D;
                float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), hw = (i % 2 == 0) ? 0.14F : 0.08F, len = reach * ((i % 2 == 0) ? 1.20F : 0.78F);
                float px = (-rx * sa + ux * ca) * hw, py = (-ry * sa + uy * ca) * hw, pz = (-rz * sa + uz * ca) * hw, a = rf * ((i % 2 == 0) ? 0.80F : 0.52F);
                vtx(buf, mat, EARTH_X - px, EARTH_Y - py, EARTH_Z - pz).color(1.00F, 0.96F, 0.82F, a).endVertex();
                vtx(buf, mat, EARTH_X + px, EARTH_Y + py, EARTH_Z + pz).color(1.00F, 0.96F, 0.82F, a).endVertex();
                vtx(buf, mat, EARTH_X + (rx * ca + ux * sa) * len, EARTH_Y + (ry * ca + uy * sa) * len, EARTH_Z + (rz * ca + uz * sa) * len).color(1.00F, 0.42F, 0.08F, 0.0F).endVertex();
            }
            flushEnd(buf);
        }
    }

    private static void renderDebrisShards(PoseStack ps, SkyblockIntroPlanetA1 scene, float shU, float splashAccel) {
        Matrix4f mat = ps.last().pose();
        extractBillboardBasis(mat, SCRATCH_BASIS);
        float travel = easeOutCubic(Math.min(1.0F, shU * 1.15F)) * 1.20F + shU * 0.95F + splashAccel * 1.85F;
        BufferBuilder buf = beginCol(false);
        for (int i = 0; i < scene.debrisShards.length; i++) {
            var ds = scene.debrisShards[i];
            int k = i % 5;
            addBillboardCol(buf, mat, ds.startX() + ds.dirX() * ds.speed() * travel, ds.startY() + ds.dirY() * ds.speed() * travel,
                    ds.startZ() + ds.dirZ() * ds.speed() * travel, SCRATCH_BASIS, ds.size() * 0.5F,
                    k <= 2 ? 1.00F : 0.09F, k == 0 ? 0.94F : (k <= 2 ? 0.46F : 0.07F), k == 0 ? 0.62F : (k <= 2 ? 0.10F : 0.08F), 0.92F);
        }
        flushEnd(buf);
    }

    private static void renderShatterCoreArcs(PoseStack ps, float t, float shU, float splashLin) {
        if (shU <= 0.01F || splashLin > 0.65F) return;
        float alpha = easeOutCubic(span(shU, 0.01F, 0.14F)) * (1.0F - smoothstep(span(splashLin, 0.05F, 0.65F)));
        if (alpha <= 0.02F) return;
        Matrix4f mat = ps.last().pose();
        BufferBuilder buf = beginCol(true);
        int tp = (int) (t * 14.0F);
        float maxReach = SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS * (0.95F + shU * 1.35F);
        for (int i = 0; i < 18; i++) {
            float fl = 0.45F + 0.55F * Math.abs((float) Math.sin(t * 19.0F + i * 2.13F));
            if (fl < 0.52F) continue;
            double yd = 1.0D - (i + 0.5D) * (2.0D / 18.0D), rxz = Math.sqrt(Math.max(0.0D, 1.0D - yd * yd)), th = 2.3999632D * i + tp * 0.03D;
            float dx = (float) (Math.cos(th) * rxz), dy = (float) yd, dz = (float) (Math.sin(th) * rxz);
            orthonormalBasis(dx, dy, dz, SCRATCH_BASIS);
            float reach = maxReach * (0.68F + (i % 4) * 0.14F), px = dx * 0.25F, py = dy * 0.25F, pz = dz * 0.25F;
            for (int s = 1; s <= 6; s++) {
                float f = s / 6.0F, rd = Mth.lerp(f, 0.25F, reach), env = (float) Math.sin(f * Math.PI) * 0.34F;
                float j1 = (float) Math.sin(tp * 1.7F + i * 5.3F + s * 3.1F) * env, j2 = (float) Math.cos(tp * 2.1F + i * 3.7F + s * 4.3F) * env;
                float cx = dx * rd + SCRATCH_BASIS[0] * j1 + SCRATCH_BASIS[3] * j2, cy = dy * rd + SCRATCH_BASIS[1] * j1 + SCRATCH_BASIS[4] * j2, cz = dz * rd + SCRATCH_BASIS[2] * j1 + SCRATCH_BASIS[5] * j2;
                mat.transformPosition(px, py, pz, SCRATCH_ARC_A); mat.transformPosition(cx, cy, cz, SCRATCH_ARC_B);
                float sdx = SCRATCH_ARC_B.x() - SCRATCH_ARC_A.x(), sdy = SCRATCH_ARC_B.y() - SCRATCH_ARC_A.y(), sl = (float) Math.sqrt(sdx * sdx + sdy * sdy);
                if (sl > 1e-4F) {
                    float nx = -sdy / sl, ny = sdx / sl, w0 = 0.036F * (1.0F - (s - 1) / 6.0F * 0.65F), w1 = 0.036F * (1.0F - f * 0.75F);
                    float a0 = alpha * fl * (1.0F - (s - 1) / 6.0F * 0.72F) * 0.72F, a1 = alpha * fl * (1.0F - f * 0.85F) * 0.72F;
                    float ax = SCRATCH_ARC_A.x(), ay = SCRATCH_ARC_A.y(), az = SCRATCH_ARC_A.z(), bx = SCRATCH_ARC_B.x(), by = SCRATCH_ARC_B.y(), bz = SCRATCH_ARC_B.z();
                    quadCol2(buf, null, ax - nx * w0, ay - ny * w0, az, ax + nx * w0, ay + ny * w0, az, bx + nx * w1, by + ny * w1, bz, bx - nx * w1, by - ny * w1, bz,
                            1.00F, 0.92F, 0.56F, a0, 1.00F, 0.38F, 0.08F, a1);
                }
                px = cx; py = cy; pz = cz;
            }
        }
        flushEnd(buf);
    }

    private static void renderCenterSurvivingStarlight(PoseStack ps, float shU, float diveLin, float dotZoom, float t) {
        if (shU <= 0.001F) return;
        Matrix4f mat = ps.last().pose();
        extractBillboardBasis(mat, SCRATCH_BASIS);
        BufferBuilder buf = beginTex(GLOW_SOFT, true);
        float bh = (1.0F - easeOutCubic(Math.min(1.0F, shU * 2.2F))) * 0.90F;
        if (bh > 0.01F) addBillboardTex(buf, mat, 0, 0, 0, SCRATCH_BASIS, 5.0F + shU * 3.8F, 1.00F, 0.68F, 0.22F, bh * 0.72F);
        float ca = easeOutCubic(span(shU, 0.0F, 0.16F)), sc = (0.93F + 0.07F * (float) Math.sin(t * 7.5F)) * (1.0F + dotZoom * dotZoom * 8.0F);
        addBillboardTex(buf, mat, 0, 0, 0, SCRATCH_BASIS, (2.65F + diveLin * 0.65F) * sc, 1.00F, 0.72F, 0.20F, 0.52F * ca);
        addBillboardTex(buf, mat, 0, 0, 0, SCRATCH_BASIS, (1.65F + diveLin * 0.35F) * sc, 1.00F, 0.97F, 0.84F, 0.74F * ca);
        flushEnd(buf);
    }

    private static void renderStarfield(PoseStack ps) {
        ShaderInstance shader = GameRenderer.getPositionColorShader();
        if (shader == null || starVbo == null) return;
        beginVfx(false); starVbo.bind(); starVbo.drawWithShader(ps.last().pose(), SCRATCH_PERSP, shader); VertexBuffer.unbind(); endVfx();
    }

    private static void renderDiveSpeedLinesScreenLocked(Matrix4f worldViewMat, float t) {
        boolean plunge = t >= CORE_DIVE_START;
        float pu = plunge ? span(t, CORE_DIVE_START + 0.65F, ACT2_END - 0.10F) : span(t, COMET_SHOT_START, MAGGOT_IMPACT_TIME);
        float alpha = plunge ? smoothstep(span(pu, 0, 0.28F)) * (1.0F - smoothstep(span(pu, 0.78F, 1))) * 0.72F
                : smoothstep(span(pu, 0, 0.14F)) * (1.0F - smoothstep(span(t, MAGGOT_IMPACT_TIME - 0.06F, MAGGOT_IMPACT_TIME + 0.08F)));
        if (alpha <= 0.02F) return;
        SCRATCH_V4_B.set(EARTH_X, EARTH_Y, EARTH_Z, 1.0F).mul(worldViewMat);
        float vd = -SCRATCH_V4_B.z();
        if (vd <= 0.25F) return;
        SCRATCH_V4.set(SCRATCH_V4_B).mul(SCRATCH_PERSP);
        if (SCRATCH_V4.w() <= 0.05F) return;
        float cx = SCRATCH_V4.x() / SCRATCH_V4.w(), cy = SCRATCH_V4.y() / SCRATCH_V4.w();
        float aspect = Math.max(0.5F, SCRATCH_PERSP.m11() / Math.max(1e-4F, SCRATCH_PERSP.m00()));
        float eRadY = ((plunge ? 1.10F : SkyblockIntroPlanetA1.PLANET_OUTER_RADIUS) / vd) * SCRATCH_PERSP.m11();
        float safeBase = plunge ? Mth.clamp(eRadY * 0.85F + 0.14F, 0.50F, 0.72F) : Mth.clamp(eRadY * 1.12F + 0.08F, 0.38F, 0.70F);

        RenderSystem.setProjectionMatrix(SCRATCH_IDENTITY.identity(), VertexSorting.DISTANCE_TO_ORIGIN);
        BufferBuilder buf = beginCol(true);
        RenderSystem.disableDepthTest();
        for (int i = 0; i < 48; i++) {
            double ang = (Math.PI * 2.0D * i) / 48.0D + (i % 3) * 0.035D;
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang), dx = ca / aspect, dy = sa, px = -sa / aspect, py = ca;
            float edgeR = Math.min(Math.abs(dx) > 1e-4F ? 1.05F / Math.abs(dx) : 99.0F, Math.abs(dy) > 1e-4F ? 1.05F / Math.abs(dy) : 99.0F);
            float pulse = (t * (plunge ? 4.8F : 4.2F) + i * 0.217F) % 1.0F;
            float rIn = Mth.lerp(pulse * pulse, Math.min(safeBase, edgeR * 0.62F), edgeR * 0.96F) + (i % 4) * 0.045F;
            float rOut = Math.max(rIn + (0.34F + (i % 3) * 0.16F) * (0.65F + 0.55F * pulse), edgeR * 1.15F);
            float hw = ((i % 4 == 0) ? 0.0068F : ((i % 2 == 0) ? 0.0044F : 0.0028F)) * (0.70F + 0.45F * pulse);
            float aOut = alpha * (float) Math.sin(pulse * Math.PI) * ((i % 4 == 0) ? 0.85F : 0.56F);
            float rC = plunge ? 1.00F : ((i % 3 == 0) ? 0.96F : 0.60F), gC = plunge ? ((i % 3 == 0) ? 0.94F : 0.74F) : ((i % 3 == 0) ? 0.99F : 0.92F), bC = plunge ? ((i % 3 == 0) ? 0.72F : 0.28F) : 1.00F;
            float ox = cx + dx * rOut, oy = cy + dy * rOut;
            buf.vertex(ox - px * hw, oy - py * hw, 0).color(rC, gC, bC, aOut).endVertex();
            buf.vertex(ox + px * hw, oy + py * hw, 0).color(rC, gC, bC, aOut).endVertex();
            buf.vertex(cx + dx * rIn, cy + dy * rIn, 0).color(plunge ? 1.0F : 0.45F, plunge ? 0.62F : 0.88F, plunge ? 0.18F : 1.0F, 0).endVertex();
        }
        flushEnd(buf);
        RenderSystem.setProjectionMatrix(SCRATCH_PERSP, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.enableDepthTest();
    }

    // =========================================================================
    // 第三幕：柔边体积云海穿云（2 次合批 Draw Call）
    // =========================================================================

    private static void renderAct3SoftCloudDive(int w, int h, float t, float cloudAlpha) {
        SkyblockIntroPlanetA1 scene = SkyblockIntroPlanetA1.get();
        float u = span(t, CLOUD_DIVE_START, CLOUD_CLEAR_TIME + 0.35F);
        VertexSorting saved = beginPerspective3D(w, h, Mth.lerp(easeOutCubic(u), 74.0F, 62.0F), 0.08F, 80.0F);
        try {
            float adv = easeOutCubic(u) * 19.5F, pScale = 1.0F + easeInOutCubic(u) * 0.95F;
            BufferBuilder buf = null;
            for (int i = scene.cloudPuffs.length - 1; i >= 0; i--) {
                var cp = scene.cloudPuffs[i];
                float z = cp.baseZ() + adv;
                if (z > 0.6F || z < -24.0F) continue;
                float a = Mth.clamp(cloudAlpha * cp.alphaScale() * (1.0F - span(z, -2.4F, 0.55F)) * span(z, -23.5F, -15.0F), 0.0F, 0.92F);
                if (a <= 0.01F) continue;
                if (buf == null) buf = beginTex(CLOUD_PUFF, false);
                float nOpen = span(z, -4.2F, 0.4F), sp = pScale + nOpen * 1.45F, hw = cp.width() * 0.5F, hh = cp.height() * 0.5F;
                SCRATCH_POSE.pushPose();
                SCRATCH_POSE.translate(cp.baseX() * sp + cp.radialX() * nOpen * 0.85F, cp.baseY() * sp + cp.radialY() * nOpen * 0.65F, z);
                SCRATCH_POSE.mulPose(Axis.ZP.rotationDegrees(cp.rollDeg()));
                addQuadTex(buf, SCRATCH_POSE.last().pose(), -hw, -hh, 0, hw, -hh, 0, hw, hh, 0, -hw, hh, 0, 0, 1, 1, 0, 1, 1, 1, a);
                SCRATCH_POSE.popPose();
            }
            if (buf != null) flushEnd(buf);

            buf = null;
            for (int i = 0; i < 7; i++) {
                var f = scene.gooseFeathers[i];
                float z = -2.0F - i * 2.2F + adv * 0.95F;
                if (z > 0.2F || z < -18.0F) continue;
                float fa = (1.0F - span(z, -1.6F, 0.2F)) * cloudAlpha * 0.85F;
                if (fa <= 0.01F) continue;
                if (buf == null) buf = beginTex(GOOSE_FEATHER, false);
                SCRATCH_POSE.pushPose();
                SCRATCH_POSE.translate(f.dirX() * (2.6F + u * 1.8F) + (float) Math.sin(t * 2.6F + f.phase()) * 0.35F, f.dirY() * (1.8F + u * 1.2F) - u * 0.75F, z);
                mulEuler(SCRATCH_POSE, (float) Math.sin(t * 2.4F + f.phase()) * 48.0F, (float) Math.cos(t * 2.1F + f.phase()) * 24.0F, (float) Math.sin(t * 2.8F + f.phase()) * 35.0F + i * 28.0F);
                addQuadTex(buf, SCRATCH_POSE.last().pose(), -0.24F, -0.24F, 0, 0.24F, -0.24F, 0, 0.24F, 0.24F, 0, -0.24F, 0.24F, 0, 0, 1, 1, 0, 1, 1, 1, fa);
                SCRATCH_POSE.popPose();
            }
            if (buf != null) flushEnd(buf);
        } finally { endPerspective3D(saved, false); }
    }

    // =========================================================================
    // 2D 柔光转场、跳过条与标题卡
    // =========================================================================

    private static void renderFlashIfVisible(GuiGraphics g, int w, int h, float a, float eR, float eG, float eB, float cR, float cG, float cB) {
        if (a <= 0.004F) return;
        BufferBuilder buf = beginCol(false);
        RenderSystem.disableDepthTest();
        float cx = w * 0.5F, cy = h * 0.5F, rad = (float) Math.hypot(cx, cy) * 1.15F, eA = a * 0.88F;
        Matrix4f mat = g.pose().last().pose();
        for (int i = 0; i < 28; i++) {
            double a0 = (Math.PI * 2.0D * i) / 28.0D, a1 = (Math.PI * 2.0D * (i + 1)) / 28.0D;
            vtx(buf, mat, cx, cy, 0).color(cR, cG, cB, a).endVertex();
            vtx(buf, mat, cx + (float) Math.cos(a0) * rad, cy + (float) Math.sin(a0) * rad, 0).color(eR, eG, eB, eA).endVertex();
            vtx(buf, mat, cx + (float) Math.cos(a1) * rad, cy + (float) Math.sin(a1) * rad, 0).color(eR, eG, eB, eA).endVertex();
        }
        flushEnd(buf);
        RenderSystem.enableDepthTest();
    }

    private static void renderSkipHint(GuiGraphics g, int w, int h, float p) {
        Font font = Minecraft.getInstance().font;
        String hint = "按住 Space / ESC 跳过";
        int tw = font.width(hint), x = w - tw - 16, y = h - Math.round(h * 0.072F) - 18;
        g.drawString(font, hint, x, y, ((p > 0.01F ? 235 : 140) << 24) | 0xE6F2FF, true);
        g.fill(x, y + 11, x + tw, y + 13, 0x44FFFFFF);
        if (p > 0.005F) g.fill(x, y + 11, x + Math.max(1, Math.round(tw * Mth.clamp(p, 0.0F, 1.0F))), y + 13, 0xEEF5C96B);
    }

    private static void renderEndTitleCard(GuiGraphics g, int w, int h, float t) {
        String title = SkyblockIntroClientController.getActiveEndTitle(), sub = SkyblockIntroClientController.getActiveEndSubtitle();
        if ((title == null || title.isEmpty()) && (sub == null || sub.isEmpty())) return;
        float fi = smoothstep(span(t, TITLE_START, TITLE_START + 0.65F)), alpha = fi * (1.0F - smoothstep(span(t, TITLE_END - 0.85F, TITLE_END)));
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        if (a <= 4) return;
        Font font = Minecraft.getInstance().font;
        int cx = w / 2, cy = Math.round(h * 0.28F);
        if (title != null && !title.isEmpty()) {
            PoseStack ps = g.pose(); ps.pushPose(); ps.translate(cx, cy, 0); ps.scale(1.65F, 1.65F, 1);
            g.drawString(font, title, -font.width(title) / 2, -5, (a << 24) | 0xFFFBF0, true); ps.popPose();
        }
        int sw = (sub != null && !sub.isEmpty()) ? font.width(sub) : 0, lh = Math.round(Math.max(72.0F, Math.min(118.0F, sw * 0.48F)) * fi);
        if (lh > 2) g.fill(cx - lh, cy + 12, cx + lh, cy + 13, (Mth.clamp(Math.round(alpha * 185.0F), 0, 255) << 24) | 0xF5C96B);
        if (sw > 0) g.drawString(font, sub, cx - sw / 2, cy + 18, (Mth.clamp(Math.round(alpha * 225.0F), 0, 255) << 24) | 0xE6F2FF, true);
    }

    // =========================================================================
    // 零分配顶点发射与公共特效基元
    // =========================================================================

    private static VertexConsumer vtx(BufferBuilder buf, Matrix4f m, float x, float y, float z) {
        return m == null ? buf.vertex(x, y, z) : buf.vertex(
                Math.fma(m.m00(), x, Math.fma(m.m10(), y, Math.fma(m.m20(), z, m.m30()))),
                Math.fma(m.m01(), x, Math.fma(m.m11(), y, Math.fma(m.m21(), z, m.m31()))),
                Math.fma(m.m02(), x, Math.fma(m.m12(), y, Math.fma(m.m22(), z, m.m32()))));
    }

    private static void mulEuler(PoseStack ps, float yDeg, float xDeg, float zDeg) {
        if (yDeg != 0) ps.mulPose(Axis.YP.rotationDegrees(yDeg));
        if (xDeg != 0) ps.mulPose(Axis.XP.rotationDegrees(xDeg));
        if (zDeg != 0) ps.mulPose(Axis.ZP.rotationDegrees(zDeg));
    }

    private static void beginVfx(boolean additive) {
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        if (additive) RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        else RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false); RenderSystem.disableCull();
    }

    private static void endVfx() { RenderSystem.depthMask(true); RenderSystem.enableCull(); RenderSystem.defaultBlendFunc(); }
    private static void resetVanillaBlend() { VANILLA_BLEND_OPAQUE.apply(); VANILLA_BLEND_ALPHA.apply(); RenderSystem.defaultBlendFunc(); }

    private static BufferBuilder beginCol(boolean additive) {
        beginVfx(additive); RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buf = Tesselator.getInstance().getBuilder(); buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR); return buf;
    }

    private static BufferBuilder beginTex(ResourceLocation tex, boolean additive) {
        beginVfx(additive); RenderSystem.setShader(GameRenderer::getPositionTexColorShader); RenderSystem.setShaderTexture(0, tex);
        BufferBuilder buf = Tesselator.getInstance().getBuilder(); buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX_COLOR); return buf;
    }

    private static void flush(BufferBuilder buf) { BufferUploader.drawWithShader(buf.end()); }
    private static void flushEnd(BufferBuilder buf) { BufferUploader.drawWithShader(buf.end()); endVfx(); }

    private static void extractBillboardBasis(Matrix4f mat, float[] out) {
        float rx = mat.m00(), ry = mat.m10(), rz = mat.m20(), ux = mat.m01(), uy = mat.m11(), uz = mat.m21();
        float rl = Math.max(1e-4F, (float) Math.sqrt(rx * rx + ry * ry + rz * rz)), ul = Math.max(1e-4F, (float) Math.sqrt(ux * ux + uy * uy + uz * uz));
        out[0] = rx / rl; out[1] = ry / rl; out[2] = rz / rl; out[3] = ux / ul; out[4] = uy / ul; out[5] = uz / ul;
    }

    private static void orthonormalBasis(float dx, float dy, float dz, float[] out) {
        float refX = Math.abs(dy) < 0.85F ? 0.0F : 1.0F, refY = Math.abs(dy) < 0.85F ? 1.0F : 0.0F;
        float u1x = -dz * refY, u1y = dz * refX, u1z = dx * refY - dy * refX, l = Math.max(1e-4F, (float) Math.sqrt(u1x * u1x + u1y * u1y + u1z * u1z));
        u1x /= l; u1y /= l; u1z /= l;
        out[0] = u1x; out[1] = u1y; out[2] = u1z; out[3] = dy * u1z - dz * u1y; out[4] = dz * u1x - dx * u1z; out[5] = dx * u1y - dy * u1x;
    }

    private static void quadCol2(BufferBuilder buf, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                                 float x2, float y2, float z2, float x3, float y3, float z3, float r0, float g0, float b0, float a0, float r1, float g1, float b1, float a1) {
        vtx(buf, m, x0, y0, z0).color(r0, g0, b0, a0).endVertex(); vtx(buf, m, x1, y1, z1).color(r0, g0, b0, a0).endVertex(); vtx(buf, m, x2, y2, z2).color(r1, g1, b1, a1).endVertex();
        vtx(buf, m, x0, y0, z0).color(r0, g0, b0, a0).endVertex(); vtx(buf, m, x2, y2, z2).color(r1, g1, b1, a1).endVertex(); vtx(buf, m, x3, y3, z3).color(r1, g1, b1, a1).endVertex();
    }

    private static void quadRibbon(BufferBuilder buf, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                                   float x2, float y2, float z2, float x3, float y3, float z3, float r0, float g0, float b0, float a00, float a01, float r1, float g1, float b1, float a10, float a11) {
        vtx(buf, m, x0, y0, z0).color(r0, g0, b0, a00).endVertex(); vtx(buf, m, x1, y1, z1).color(r1, g1, b1, a10).endVertex(); vtx(buf, m, x2, y2, z2).color(r1, g1, b1, a11).endVertex();
        vtx(buf, m, x0, y0, z0).color(r0, g0, b0, a00).endVertex(); vtx(buf, m, x2, y2, z2).color(r1, g1, b1, a11).endVertex(); vtx(buf, m, x3, y3, z3).color(r0, g0, b0, a01).endVertex();
    }

    private static void addBillboardCol(BufferBuilder buf, Matrix4f m, float cx, float cy, float cz, float[] b, float hs, float r, float g, float bl, float a) {
        float rx = b[0] * hs, ry = b[1] * hs, rz = b[2] * hs, ux = b[3] * hs, uy = b[4] * hs, uz = b[5] * hs;
        quadCol2(buf, m, cx - rx - ux, cy - ry - uy, cz - rz - uz, cx + rx - ux, cy + ry - uy, cz + rz - uz,
                cx + rx + ux, cy + ry + uy, cz + rz + uz, cx - rx + ux, cy - ry + uy, cz - rz + uz, r, g, bl, a, r, g, bl, a);
    }

    private static void addQuadTex(BufferBuilder buf, Matrix4f mat, float x0, float y0, float z0, float x1, float y1, float z1,
                                   float x2, float y2, float z2, float x3, float y3, float z3, float u0, float vBot, float u1, float vTop, float r, float g, float b, float a) {
        vtx(buf, mat, x0, y0, z0).uv(u0, vBot).color(r, g, b, a).endVertex(); vtx(buf, mat, x1, y1, z1).uv(u1, vBot).color(r, g, b, a).endVertex(); vtx(buf, mat, x2, y2, z2).uv(u1, vTop).color(r, g, b, a).endVertex();
        vtx(buf, mat, x0, y0, z0).uv(u0, vBot).color(r, g, b, a).endVertex(); vtx(buf, mat, x2, y2, z2).uv(u1, vTop).color(r, g, b, a).endVertex(); vtx(buf, mat, x3, y3, z3).uv(u0, vTop).color(r, g, b, a).endVertex();
    }

    private static void addBillboardTex(BufferBuilder buf, Matrix4f mat, float cx, float cy, float cz, float[] b, float size, float r, float g, float bl, float a) {
        float hs = size * 0.5F, rx = b[0] * hs, ry = b[1] * hs, rz = b[2] * hs, ux = b[3] * hs, uy = b[4] * hs, uz = b[5] * hs;
        addQuadTex(buf, mat, cx - rx - ux, cy - ry - uy, cz - rz - uz, cx + rx - ux, cy + ry - uy, cz + rz - uz,
                cx + rx + ux, cy + ry + uy, cz + rz + uz, cx - rx + ux, cy - ry + uy, cz - rz + uz, 0, 1, 1, 0, r, g, bl, a);
    }

    private static void appendStarburstRays(BufferBuilder buf, Matrix4f mat, int count, float phase, float zOff, float rIn, float lenBase,
                                            float evenMul, float oddMul, float hwEven, float hwOdd, float r0, float g0, float b0, float aEven, float aOdd, float r1, float g1, float b1) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count + phase;
            float ca = (float) Math.cos(ang), sn = (float) Math.sin(ang);
            float len = lenBase * ((i % 2 == 0) ? evenMul : oddMul), hw = (i % 2 == 0) ? hwEven : hwOdd, a = (i % 2 == 0) ? aEven : aOdd;
            vtx(buf, mat, ca * rIn + sn * hw, sn * rIn - ca * hw, zOff).color(r0, g0, b0, a).endVertex();
            vtx(buf, mat, ca * rIn - sn * hw, sn * rIn + ca * hw, zOff).color(r0, g0, b0, a).endVertex();
            vtx(buf, mat, ca * len, sn * len, zOff).color(r1, g1, b1, 0.0F).endVertex();
        }
    }

    private static void appendFeatheredRing(BufferBuilder buf, Matrix4f mat, float radius, float halfWidth, float r, float g, float b, float a) {
        float r0 = Math.max(0.05F, radius - halfWidth * 1.85F), r1 = Math.max(0.05F, radius - halfWidth * 0.28F);
        float r2 = radius + halfWidth * 0.28F, r3 = radius + halfWidth * 1.45F;
        for (int i = 0; i < TRIG_SEGS; i++) {
            float c0 = COS72[i], s0 = SIN72[i], c1 = COS72[i + 1], s1 = SIN72[i + 1];
            quadCol2(buf, mat, c0 * r0, s0 * r0, 0, c1 * r0, s1 * r0, 0, c1 * r1, s1 * r1, 0, c0 * r1, s0 * r1, 0, r, g, b, 0, r, g, b, a);
            quadCol2(buf, mat, c0 * r1, s0 * r1, 0, c1 * r1, s1 * r1, 0, c1 * r2, s1 * r2, 0, c0 * r2, s0 * r2, 0, r, g, b, a, r, g, b, a);
            quadCol2(buf, mat, c0 * r2, s0 * r2, 0, c1 * r2, s1 * r2, 0, c1 * r3, s1 * r3, 0, c0 * r3, s0 * r3, 0, r, g, b, a, r, g, b, 0);
        }
    }
}
