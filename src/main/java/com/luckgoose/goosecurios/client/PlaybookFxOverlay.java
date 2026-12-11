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
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.util.ArrayList;
import java.util.List;

/**
 * 光影兼容离屏叠加管线：当 Oculus/Iris 光影包启用时，将千面戏谱的半透明残影与切片撕裂延迟渲染至独立 FBO，
 * 并在 {@code GameRenderer.renderLevel} 末尾叠加回主帧缓冲，避免破坏光影 G-Buffer。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookFxOverlay {

    private static RenderTarget target;
    private static boolean pending;
    private static int depth;
    private static int savedFbo;
    private static boolean inWorld;
    private static final int[] VIEW = new int[4];
    private static final List<Runnable> DEFERRED = new ArrayList<>();
    private static Matrix4f worldProj;
    private static VertexSorting worldSorting;
    private static final int[] PROTECTED_IDS = new int[8];
    private static int protectedCount;
    private static double maxProtectedCamDistSq;
    private static long lastUsedMs;
    private static final long IDLE_FBO_RECLAIM_MS = 10_000L;
    private static boolean masking;
    private static boolean worldDepthBlitProbed;
    private static boolean worldDepthBlitSupported = true;
    private static int lastProbedSavedFbo = -1;
    private static boolean lastShaderPackState;
    private static final Matrix4f SCRATCH_SAVED_PROJ = new Matrix4f();
    private static final Matrix4f SCRATCH_ORTHO = new Matrix4f();

    private PlaybookFxOverlay() {
    }

    public static boolean active() {
        return inWorld && PlaybookOculusCompat.isShaderPackActive();
    }

    public static void openWorldPass() {
        inWorld = true;
    }

    public static boolean isOpen() {
        return depth > 0;
    }

    public static boolean isMasking() {
        return masking;
    }

    public static void defer(Runnable job) {
        if (worldProj == null) {
            worldProj = new Matrix4f(RenderSystem.getProjectionMatrix());
            worldSorting = RenderSystem.getVertexSorting();
        }
        DEFERRED.add(job);
    }

    public static void protect(Entity entity) {
        if (entity == null || protectedCount >= PROTECTED_IDS.length) {
            return;
        }
        int id = entity.getId();
        for (int i = 0; i < protectedCount; i++) {
            if (PROTECTED_IDS[i] == id) {
                return;
            }
        }
        PROTECTED_IDS[protectedCount++] = id;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null) {
            Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
            double dSq = entity.distanceToSqr(eye);
            if (dSq > maxProtectedCamDistSq) {
                maxProtectedCamDistSq = dSq;
            }
        }
    }

    /** 空闲超过 10 秒后自动释放离屏全分辨率 FBO，归还 59-132MB 闲置显存。 */
    public static void tickIdleReclaim() {
        if (target == null || pending || inWorld || !DEFERRED.isEmpty()) {
            return;
        }
        if (lastUsedMs > 0L && (System.currentTimeMillis() - lastUsedMs) >= IDLE_FBO_RECLAIM_MS) {
            lastUsedMs = 0L;
            RenderTarget toDestroy = target;
            target = null;
            if (RenderSystem.isOnRenderThread()) {
                toDestroy.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
            }
            PlaybookSliceTearRenderer.reclaimIdleScratch();
        }
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (PlaybookOculusCompat.OCULUS_LOADED
                && !DEFERRED.isEmpty()
                && event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            runDeferred();
        }
    }

    public static void flushToScreen() {
        runDeferred();
        depth = 0;
        if (pending && target != null) {
            pending = false;
            stamp();
        }
        worldProj = null;
        worldSorting = null;
        protectedCount = 0;
        maxProtectedCamDistSq = 0.0D;
        inWorld = false;
    }

    public static void refreshWorldDepth() {
        if (isOpen()) {
            copyWorldDepth();
        }
    }

    public static void clear() {
        DEFERRED.clear();
        pending = false;
        depth = 0;
        protectedCount = 0;
        worldProj = null;
        worldSorting = null;
        inWorld = false;
        worldDepthBlitProbed = false;
        worldDepthBlitSupported = true;
        lastProbedSavedFbo = -1;
        RenderTarget toDestroy = target;
        target = null;
        if (toDestroy != null) {
            if (RenderSystem.isOnRenderThread()) {
                toDestroy.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
            }
        }
    }

    private static void begin() {
        if (!active()) {
            return;
        }
        if (depth > 0) {
            depth++;
            return;
        }
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEW);
        int w = VIEW[2];
        int h = VIEW[3];
        if (w <= 0 || h <= 0) {
            return;
        }
        savedFbo = GL11.glGetInteger(36006);
        if (target == null) {
            target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        } else if (target.width != w || target.height != h) {
            target.resize(w, h, Minecraft.ON_OSX);
        }

        if (!pending) {
            pending = true;
            lastUsedMs = System.currentTimeMillis();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableScissor();
            GL11.glColorMask(true, true, true, true);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            target.clear(Minecraft.ON_OSX);
        }
        target.bindWrite(true);
        depth = 1;
    }

    private static void end() {
        if (depth != 0 && --depth <= 0) {
            GlStateManager._glBindFramebuffer(36160, savedFbo);
            RenderSystem.viewport(VIEW[0], VIEW[1], VIEW[2], VIEW[3]);
        }
    }

    private static void runDeferred() {
        if (DEFERRED.isEmpty()) {
            return;
        }
        begin();
        if (!isOpen()) {
            DEFERRED.clear();
            return;
        }
        copyWorldDepth();
        maskEntities();

        Matrix4f savedProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting savedSort = RenderSystem.getVertexSorting();
        if (worldProj != null) {
            RenderSystem.setProjectionMatrix(worldProj, worldSorting);
        }

        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA,
                SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);

        try {
            for (int i = 0; i < DEFERRED.size(); i++) {
                DEFERRED.get(i).run();
            }
        } finally {
            DEFERRED.clear();
            try {
                PlaybookAlphaBufferSource.flushPending();
            } catch (Exception ignored) {
                PlaybookAlphaBufferSource.clear();
            }
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedProj, savedSort);
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            end();
        }
    }

    private static void maskEntities() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        float pt = mc.getPartialTick();
        // 仅遮罩确实位于相机前方且距离近于（或接近）被保护玩家的实体，跳过身后与玩家后方 90%+ 无关实体重绘
        double maxDist = maxProtectedCamDistSq > 0.0D ? Math.min(24.0D, Math.sqrt(maxProtectedCamDistSq) + 2.5D) : 24.0D;
        double maxDistSq = maxDist * maxDist;
        org.joml.Vector3f lookVec = camera.getLookVector();
        double fwdX = lookVec.x();
        double fwdY = lookVec.y();
        double fwdZ = lookVec.z();

        PoseStack pose = new PoseStack();
        pose.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
        pose.mulPose(Axis.YP.rotationDegrees(camera.getYRot() + 180.0F));
        AABB around = new AABB(
                eye.x - maxDist, eye.y - Math.min(16.0D, maxDist), eye.z - maxDist,
                eye.x + maxDist, eye.y + Math.min(16.0D, maxDist), eye.z + maxDist
        );
        GL20.glDrawBuffers(GL11.GL_NONE);
        GL11.glDepthRange(0.0D, 0.0D);
        RenderSystem.depthMask(true);
        GL11.glDepthMask(true);
        masking = true;
        PlaybookAlphaBufferSource src = PlaybookAlphaBufferSource.mask();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        int drawn = 0;
        try {
            for (Entity e : mc.level.getEntities((Entity) null, around, ent ->
                    ent instanceof LivingEntity
                            && (ent != camera.getEntity() || camera.isDetached())
                            && !isProtected(ent))) {
                if (drawn >= 16) {
                    break;
                }
                double rx = Mth.lerp(pt, e.xOld, e.getX()) - eye.x;
                double ry = Mth.lerp(pt, e.yOld, e.getY()) - eye.y;
                double rz = Mth.lerp(pt, e.zOld, e.getZ()) - eye.z;
                if (rx * rx + ry * ry + rz * rz > maxDistSq) {
                    continue;
                }
                // 相机后方实体不可能遮挡画面前景
                if (rx * fwdX + (ry + e.getBbHeight() * 0.5D) * fwdY + rz * fwdZ <= -1.0D) {
                    continue;
                }
                pose.pushPose();
                try {
                    dispatcher.render(e, rx, ry, rz, e.getViewYRot(pt), pt, pose, src, 15728880);
                    drawn++;
                } catch (Exception ignored) {
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            try {
                src.flush();
            } catch (Exception ignored) {
                PlaybookAlphaBufferSource.clear();
            }
            masking = false;
            if (target != null && target.frameBufferId > 0) {
                target.bindWrite(true);
            }
            GL11.glDepthRange(0.0D, 1.0D);
            GL20.glDrawBuffers(36064);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static boolean isProtected(Entity entity) {
        int id = entity.getId();
        for (int i = 0; i < protectedCount; i++) {
            if (PROTECTED_IDS[i] == id) {
                return true;
            }
        }
        return false;
    }

    public static void resetBlitProbe() {
        worldDepthBlitProbed = false;
        worldDepthBlitSupported = true;
        lastProbedSavedFbo = -1;
    }

    private static void copyWorldDepth() {
        boolean shaderActive = PlaybookOculusCompat.isShaderPackActive();
        if (shaderActive != lastShaderPackState || savedFbo != lastProbedSavedFbo) {
            lastShaderPackState = shaderActive;
            lastProbedSavedFbo = savedFbo;
            worldDepthBlitProbed = false;
            worldDepthBlitSupported = true;
        }
        if (!worldDepthBlitSupported || target == null || target.frameBufferId <= 0 || savedFbo <= 0 || VIEW[2] <= 0 || VIEW[3] <= 0) {
            return;
        }
        if (!worldDepthBlitProbed) {
            for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                // drain once during initial probe
            }
            GlStateManager._glBindFramebuffer(36008, savedFbo);
            GlStateManager._glBindFramebuffer(36009, target.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0, 0, VIEW[2], VIEW[3], 0, 0, VIEW[2], VIEW[3], GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            worldDepthBlitProbed = true;
            if (GL11.glGetError() != GL11.GL_NO_ERROR) {
                worldDepthBlitSupported = false;
                for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                    // drain
                }
            }
            target.bindWrite(true);
            return;
        }
        GlStateManager._glBindFramebuffer(36008, savedFbo);
        GlStateManager._glBindFramebuffer(36009, target.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, VIEW[2], VIEW[3], 0, 0, VIEW[2], VIEW[3], GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        target.bindWrite(true);
    }

    private static void stamp() {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        main.bindWrite(true);
        int w = main.width;
        int h = main.height;

        Matrix4f savedProj = SCRATCH_SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
        VertexSorting savedSort = RenderSystem.getVertexSorting();
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        try {
            RenderSystem.setProjectionMatrix(
                    SCRATCH_ORTHO.setOrtho(0.0F, w, h, 0.0F, 1000.0F, 3000.0F),
                    VertexSorting.ORTHOGRAPHIC_Z
            );
            mv.setIdentity();
            mv.translate(0.0F, 0.0F, -2000.0F);
            RenderSystem.applyModelViewMatrix();

            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.disableCull();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);

            ShaderInstance blit = mc.gameRenderer.getShader("position_tex");
            RenderSystem.setShader(blit != null ? () -> blit : GameRenderer::getPositionTexShader);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());

            buf.begin(Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            buf.vertex(0.0D, 0.0D, 0.0D).uv(0.0F, 1.0F).endVertex();
            buf.vertex(0.0D, h, 0.0D).uv(0.0F, 0.0F).endVertex();
            buf.vertex(w, h, 0.0D).uv(1.0F, 0.0F).endVertex();
            buf.vertex(w, 0.0D, 0.0D).uv(1.0F, 1.0F).endVertex();
            BufferUploader.drawWithShader(buf.end());
        } finally {
            if (buf.building()) {
                try {
                    buf.discard();
                } catch (Exception ignored) {
                }
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.setShaderTexture(0, 0);
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(savedProj, savedSort);
        }
    }
}
