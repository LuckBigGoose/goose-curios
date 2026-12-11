package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

/**
 * 千面戏谱 14 条水平实体切片故障撕裂渲染器（含 Oculus/Iris 光影兼容与方块遮挡剔除）。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookSliceTearRenderer {

    private static final float SHADER_GAIN = 1.4F;
    private static final float DEPTH_BIAS = -0.05F;
    private static final long CLOCK = System.currentTimeMillis();

    private static RenderTarget scratch;
    private static int maxDrawBuffers = -1;
    private static final int[] SCRATCH_VIEW = new int[4];
    private static final Matrix4f SCRATCH_MVP = new Matrix4f();
    private static final Matrix4f SCRATCH_SAVED_PROJ = new Matrix4f();
    private static final Matrix4f SCRATCH_ORTHO = new Matrix4f();
    private static final Vector4f SCRATCH_V0 = new Vector4f();
    private static final Vector4f SCRATCH_V1 = new Vector4f();

    @FunctionalInterface
    public interface SingleRender {
        void render(MultiBufferSource bufferSource);
    }

    private PlaybookSliceTearRenderer() {
    }

    public static void clear() {
        reclaimIdleScratch();
    }

    static void reclaimIdleScratch() {
        RenderTarget toDestroy = scratch;
        scratch = null;
        if (toDestroy != null) {
            if (RenderSystem.isOnRenderThread()) {
                toDestroy.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
            }
        }
    }

    public static void renderTorn(PoseStack pose, MultiBufferSource bufs, Entity who,
                                  float topY, float botY, float intensity, int slices,
                                  long seed, float dispScale, SingleRender singleRender) {
        if (PlaybookOculusCompat.isShadowPass() || PlaybookFxOverlay.isMasking()) {
            singleRender.render(bufs);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean inGui = mc.screen != null;
        Matrix4f mvp = SCRATCH_MVP.set(RenderSystem.getProjectionMatrix());
        if (inGui) {
            mvp.mul(RenderSystem.getModelViewMatrix());
        }
        mvp.mul(pose.last().pose());
        Vector4f topV = mvp.transform(SCRATCH_V0.set(0.0F, topY, 0.0F, 1.0F));
        Vector4f botV = mvp.transform(SCRATCH_V1.set(0.0F, botY, 0.0F, 1.0F));
        if (topV.w <= 0.0F || botV.w <= 0.0F) {
            singleRender.render(bufs);
            return;
        }

        boolean oculus = PlaybookOculusCompat.LOADED;
        int fbW;
        int fbH;
        if (oculus) {
            int[] view = viewport();
            fbW = view[2];
            fbH = view[3];
        } else {
            RenderTarget main = mc.getMainRenderTarget();
            fbW = main.width;
            fbH = main.height;
        }
        if (fbW <= 0 || fbH <= 0) {
            singleRender.render(bufs);
            return;
        }

        float topPix = (topV.y / topV.w + 1.0F) * 0.5F * (float) fbH;
        float botPix = (botV.y / botV.w + 1.0F) * 0.5F * (float) fbH;
        Vector3f leftV = mc.gameRenderer.getMainCamera().getLeftVector();
        float rx = inGui ? 1.0F : -leftV.x();
        float rz = inGui ? 0.0F : -leftV.z();
        float midY = (topY + botY) * 0.5F;

        Vector4f centerV = mvp.transform(SCRATCH_V0.set(0.0F, midY, 0.0F, 1.0F));
        Vector4f offsetV = mvp.transform(SCRATCH_V1.set(rx, midY, rz, 1.0F));
        float pixPerWorld = 0.0F;
        float centerPixX = fbW * 0.5F;
        if (centerV.w > 0.0F && offsetV.w > 0.0F) {
            float centerNdcX = centerV.x / centerV.w;
            centerPixX = (centerNdcX + 1.0F) * 0.5F * (float) fbW;
            pixPerWorld = Math.abs(offsetV.x / offsetV.w - centerNdcX) * 0.5F * (float) fbW;
        }

        float quadZ = 0.0F;
        if (PlaybookOculusCompat.isShaderPackActive()) {
            Vector4f at = pose.last().pose().transform(SCRATCH_V0.set(0.0F, midY, 0.0F, 1.0F));
            at.z += DEPTH_BIAS;
            Vector4f clip = RenderSystem.getProjectionMatrix().transform(at);
            if (clip.w > 0.0F) {
                quadZ = -1000.0F * Mth.clamp(clip.z / clip.w, -0.999F, 0.999F);
            }
        }

        if (PlaybookFxOverlay.active()) {
            PlaybookFxOverlay.protect(who);
            float ppw = pixPerWorld;
            float cpx = centerPixX;
            float qz = quadZ;
            Matrix4f keepPose = new Matrix4f(pose.last().pose());
            Matrix3f keepNormal = new Matrix3f(pose.last().normal());
            PlaybookFxOverlay.defer(() -> {
                pose.pushPose();
                int verts;
                try {
                    pose.last().pose().set(keepPose);
                    pose.last().normal().set(keepNormal);
                    verts = fillScratch(fbW, fbH, bufs, singleRender);
                } finally {
                    pose.popPose();
                }
                if (verts != 0) {
                    composite(mc, who, topPix, botPix, cpx, fbW, fbH, intensity, slices, seed, dispScale,
                            ppw, rx, rz, inGui, topY, botY, qz);
                }
            });
        } else if (fillScratch(fbW, fbH, bufs, singleRender) == 0) {
            singleRender.render(bufs);
        } else {
            composite(mc, who, topPix, botPix, centerPixX, fbW, fbH, intensity, slices, seed, dispScale,
                    pixPerWorld, rx, rz, inGui, topY, botY, quadZ);
        }
    }

    private static int fillScratch(int fbW, int fbH, MultiBufferSource bufs, SingleRender singleRender) {
        Minecraft mc = Minecraft.getInstance();
        boolean oculus = PlaybookOculusCompat.LOADED;
        int[] view = oculus ? viewport() : null;
        int prevFbo = oculus ? GL11.glGetInteger(36006) : 0;
        if (oculus && prevFbo == 0) {
            prevFbo = mc.getMainRenderTarget().frameBufferId;
        }
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);

        // 先在原 FBO 上冲刷待提交批次，再创建/resize TextureTarget（其 clear()->unbindWrite() 会切到 FBO 0）
        MultiBufferSource.BufferSource shared = bufs instanceof MultiBufferSource.BufferSource bs ? bs : null;
        if (shared != null && !PlaybookFxOverlay.isOpen()) {
            shared.endBatch();
        }
        if (oculus) {
            PlaybookAlphaBufferSource.flushPending();
            unmaskFully();
        }

        if (scratch == null) {
            scratch = new TextureTarget(fbW, fbH, true, Minecraft.ON_OSX);
            scratch.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        } else if (scratch.width != fbW || scratch.height != fbH) {
            scratch.resize(fbW, fbH, Minecraft.ON_OSX);
        }

        int before = PlaybookAlphaBufferSource.drawnVertices();
        scratch.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        scratch.clear(Minecraft.ON_OSX);
        scratch.bindWrite(true);

        try {
            if (oculus) {
                PlaybookAlphaBufferSource own = PlaybookAlphaBufferSource.offscreen();
                PlaybookAlphaBufferSource.fillingScratch(true);
                try {
                    singleRender.render(own);
                } finally {
                    try {
                        own.flush();
                    } catch (Exception ignored) {
                        PlaybookAlphaBufferSource.clear();
                    }
                    PlaybookAlphaBufferSource.fillingScratch(false);
                }
            } else {
                singleRender.render(bufs);
                if (shared != null) {
                    shared.endBatch();
                }
            }
        } finally {
            if (oculus) {
                GlStateManager._glBindFramebuffer(36160, prevFbo);
                RenderSystem.viewport(view[0], view[1], fbW, fbH);
            } else {
                mc.getMainRenderTarget().bindWrite(true);
            }
            if (scissorWasEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
        }

        return oculus ? (PlaybookAlphaBufferSource.drawnVertices() - before) : -1;
    }

    private static void composite(Minecraft mc, Entity who, float topPix, float botPix, float centerPixX, int fbW, int fbH,
                                  float intensity, int slices, long seed, float dispScale,
                                  float pixPerWorld, float rx, float rz, boolean inGui,
                                  float topY, float botY, float quadZ) {
        long now = System.currentTimeMillis();
        float maxDispPx = 1.3F * intensity * dispScale * pixPerWorld;
        boolean[] bandVisible = null;
        if (!inGui && who != null && mc.level != null) {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double ox;
            double oy;
            double oz;
            if (who instanceof Player) {
                float pt = mc.getPartialTick();
                ox = Mth.lerp(pt, who.xOld, who.getX());
                oy = Mth.lerp(pt, who.yOld, who.getY());
                oz = Mth.lerp(pt, who.zOld, who.getZ());
            } else {
                Vec3 origin = who.position();
                ox = origin.x;
                oy = origin.y;
                oz = origin.z;
            }
            // 先以头/胸/脚 3 点快速探测：全可见则直接放行（42 -> 3 次射线）；有遮挡时始终保留左右肩探测防栅栏/立柱误裁
            double midY = oy + (botY + topY) * 0.50D;
            boolean seeBot = pointSeen(who, cam, ox, oy + botY + (topY - botY) * 0.15D, oz);
            boolean seeMid = pointSeen(who, cam, ox, midY, oz);
            boolean seeTop = pointSeen(who, cam, ox, oy + botY + (topY - botY) * 0.85D, oz);
            if (!seeBot || !seeMid || !seeTop) {
                boolean anyVisible = seeBot || seeMid || seeTop;
                double sideX = 0.0D;
                double sideZ = 0.0D;
                double dx = ox - cam.x;
                double dz = oz - cam.z;
                double horizLen = Math.hypot(dx, dz);
                if (horizLen > 1.0E-4D) {
                    sideX = (-dz / horizLen) * 0.42D;
                    sideZ = (dx / horizLen) * 0.42D;
                    if (!anyVisible) {
                        anyVisible = pointSeen(who, cam, ox + sideX, midY, oz + sideZ)
                                || pointSeen(who, cam, ox - sideX, midY, oz - sideZ);
                    }
                }
                if (!anyVisible) {
                    return;
                }
                bandVisible = new boolean[slices];
                boolean anyBand = false;
                for (int i = 0; i < slices; i++) {
                    float mid = ((float) i + 0.5F) / (float) slices;
                    double sy = oy + botY + (topY - botY) * mid;
                    boolean vis = pointSeen(who, cam, ox, sy, oz)
                            || (sideX != 0.0D || sideZ != 0.0D)
                            && (pointSeen(who, cam, ox + sideX, sy, oz + sideZ)
                            || pointSeen(who, cam, ox - sideX, sy, oz - sideZ));
                    bandVisible[i] = vis;
                    if (vis) {
                        anyBand = true;
                    }
                }
                if (!anyBand) {
                    return;
                }
            }
        }

        // ghostPass 已改为 depthMask(false)，此处不再重复 refreshWorldDepth()，既省去 1 次全屏深度 Blit 又完整保留 maskEntities() 的前景遮罩
        Matrix4f savedProj = SCRATCH_SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
        VertexSorting savedSort = RenderSystem.getVertexSorting();
        boolean scissorWasEnabled = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        try {
            Matrix4f ortho = SCRATCH_ORTHO.setOrtho(0.0F, (float) fbW, (float) fbH, 0.0F, 1000.0F, 3000.0F);
            RenderSystem.setProjectionMatrix(ortho, VertexSorting.ORTHOGRAPHIC_Z);

            mv.setIdentity();
            mv.translate(0.0F, 0.0F, -2000.0F);
            RenderSystem.applyModelViewMatrix();

            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableCull();
            if (PlaybookFxOverlay.isOpen()) {
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(GL11.GL_LESS);
                GL11.glEnable(GL11.GL_DEPTH_TEST);
                GL11.glDepthFunc(GL11.GL_LESS);
            } else {
                RenderSystem.disableDepthTest();
            }
            RenderSystem.depthMask(false);

            boolean shaders = PlaybookOculusCompat.isShaderPackActive();
            ShaderInstance blit = mc.gameRenderer.getShader("position_tex");
            RenderSystem.setShader(blit != null ? () -> blit : GameRenderer::getPositionTexShader);
            if (shaders) {
                RenderSystem.setShaderColor(SHADER_GAIN, SHADER_GAIN, SHADER_GAIN, 1.0F);
            } else {
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (PlaybookOculusCompat.LOADED) {
                unmaskFully();
            }

            RenderSystem.setShaderTexture(0, scratch.getColorTextureId());
            buf.begin(Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            float halfBand = 0.5F / (float) slices;

            // 将 14 条切片水平范围裁剪至玩家投影宽（含披风/手持武器/装备外延），消除 85-95% 全屏透明空白片元填充
            float halfBandPx = pixPerWorld > 1.0F ? Math.max(pixPerWorld * 1.45F, 64.0F) : (float) fbW;
            float srcX0 = Math.max(0.0F, centerPixX - halfBandPx);
            float srcX1 = Math.min((float) fbW, centerPixX + halfBandPx);
            if (srcX1 <= srcX0 + 1.0F) {
                srcX0 = 0.0F;
                srcX1 = (float) fbW;
            }
            float u0 = srcX0 / (float) fbW;
            float u1 = srcX1 / (float) fbW;

            for (int i = 0; i < slices; i++) {
                if (bandVisible == null || bandVisible[i]) {
                    float mid = ((float) i + 0.5F) / (float) slices;
                    float y0Fb = Mth.lerp(mid - halfBand, botPix, topPix);
                    float y1Fb = Mth.lerp(mid + halfBand, botPix, topPix);
                    float yLoFb = Math.min(y0Fb, y1Fb);
                    float yHiFb = Math.max(y0Fb, y1Fb);
                    float screenY0 = (float) fbH - yHiFb;
                    float screenY1 = (float) fbH - yLoFb;
                    float v0 = yLoFb / (float) fbH;
                    float v1 = yHiFb / (float) fbH;
                    float dx = waveform(i, seed, now) * maxDispPx;
                    float x0 = srcX0 + dx;
                    float x1 = srcX1 + dx;

                    buf.vertex(x0, screenY0, quadZ).uv(u0, v1).endVertex();
                    buf.vertex(x0, screenY1, quadZ).uv(u0, v0).endVertex();
                    buf.vertex(x1, screenY1, quadZ).uv(u1, v0).endVertex();
                    buf.vertex(x1, screenY0, quadZ).uv(u1, v1).endVertex();
                }
            }

            int[] savedDraw = clampToFirstDrawBuffer();
            try {
                BufferUploader.drawWithShader(buf.end());
            } finally {
                if (savedDraw != null) {
                    GL20.glDrawBuffers(savedDraw);
                }
            }
        } finally {
            if (buf.building()) {
                try {
                    buf.discard();
                } catch (Exception ignored) {
                }
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (scissorWasEnabled) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedProj, savedSort);
        }
    }

    private static int[] viewport() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, SCRATCH_VIEW);
        return SCRATCH_VIEW;
    }

    private static void unmaskFully() {
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableScissor();
        GL11.glColorMask(true, true, true, true);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    private static int[] clampToFirstDrawBuffer() {
        if (!PlaybookOculusCompat.LOADED || PlaybookFxOverlay.isOpen()) {
            return null;
        }
        int bound = GL11.glGetInteger(36006);
        if (bound == 0 || bound == Minecraft.getInstance().getMainRenderTarget().frameBufferId) {
            return null;
        }
        if (maxDrawBuffers < 0) {
            maxDrawBuffers = Math.min(8, GL11.glGetInteger(34852));
        }
        int[] bufs = new int[maxDrawBuffers];
        int used = 0;
        for (int i = 0; i < maxDrawBuffers; i++) {
            bufs[i] = GL11.glGetInteger(34853 + i);
            if (bufs[i] != 0) {
                used = i + 1;
            }
        }
        if (used > 1 && bufs[0] != 0) {
            GL20.glDrawBuffers(new int[]{bufs[0]});
            return bufs;
        }
        return null;
    }

    private static boolean pointSeen(Entity who, Vec3 cam, double x, double y, double z) {
        Vec3 to = new Vec3(x, y, z);
        BlockHitResult hit = who.level().clip(new ClipContext(cam, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who));
        return hit.getType() == HitResult.Type.MISS;
    }

    public static float waveform(int slice, long seed, long timeMs) {
        long h = seed * 31436001L ^ (long) (slice + 1) * -7046029254386353131L;
        h ^= h >>> 33;
        h *= -49064778989728563L;
        h ^= h >>> 33;
        h *= -4265267296055464877L;
        h ^= h >>> 33;
        float phase = (float) (h >>> 11 & 0xFFFFFL) / 1048575.0F;
        float t = (float) (timeMs - CLOCK) / 1000.0F;
        float sign = (slice & 1) == 0 ? 1.0F : -1.0F;
        float swing = Mth.sin(t * 14.0F + phase * 6.28F);
        float drift = Mth.sin(t * 6.0F + phase * 3.14F);
        float amp = 0.75F + 0.25F * Math.abs(drift);
        float v = sign * amp + swing * 0.25F;
        if (((seed + slice + timeMs / 55L) & 7L) == 0L) {
            v *= 1.5F;
        }
        if (((h >>> 7) & 15L) == 0L) {
            v = -v;
        }
        return v;
    }
}
