package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.mixin.client.PlaybookItemInHandInvoker;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import org.lwjgl.opengl.GL11;

import java.util.UUID;

/**
 * 千面戏谱变身/变脸的第三人称玩家震颤、左右 6 道半透明残影（含脸谱残影）、14 条水平切片撕裂
 * 以及第一人称手部震颤与 3 对手部残影。
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookPlayerTransformRenderer {

    private static final float[] SIDES = {-1.0F, 1.0F};
    private static final int GHOST_COUNT = 3;
    private static final int TEAR_SLICES = 14;
    /** P6: 单帧完整切片+6残影玩家并发上限（本地玩家始终优先，防止多人大团战帧率雪崩）。 */
    private static final int MAX_FULL_TRANSFORMS_PER_FRAME = 4;
    private static final java.util.Set<UUID> FRAME_TRANSFORM_PLAYERS = new java.util.HashSet<>(8);
    private static float lastFramePartialTick = -1.0F;
    private static long lastFrameNanos;
    private static final float TEAR_TOP_Y = 1.95F;
    private static final float TEAR_BOT_Y = -0.05F;
    private static final float HAND_SPREAD = 0.085F;
    private static final float HAND_SHAKE_SCALE = 0.22F;
    private static final long HAND_SETTLE_MS = 1360L;

    private static boolean slicing = false;
    private static RenderTarget depthHold;
    private static final int[] HOLD_VIEW = new int[4];
    private static int heldFbo = -1;
    private static boolean depthBlitProbed;
    private static boolean depthBlitSupported = true;
    private static int lastProbedFbo = -1;
    private static boolean lastShaderPackState;
    private static long localHandStartMs = -1L;

    private PlaybookPlayerTransformRenderer() {
    }

    public static boolean isSlicing() {
        return slicing;
    }

    public static void clear() {
        slicing = false;
        localHandStartMs = -1L;
        heldFbo = -1;
        depthBlitProbed = false;
        depthBlitSupported = true;
        lastProbedFbo = -1;
        RenderTarget toDestroy = depthHold;
        depthHold = null;
        if (toDestroy != null) {
            if (RenderSystem.isOnRenderThread()) {
                toDestroy.destroyBuffers();
            } else {
                RenderSystem.recordRenderCall(toDestroy::destroyBuffers);
            }
        }
    }

    private static boolean shouldRenderBodyTransform(UUID playerUuid, PlaybookMaskTransformClient.ActiveTransform tx) {
        int mask = PlaybookMaskTransformClient.getPlayerSettingsMask(playerUuid);
        if (!PlaybookSettings.isBodyAfterimageTearEnabled(mask)) {
            return false;
        }
        return tx.kind() != PlaybookMaskTransformClient.TransformKind.FACE_CHANGE
                || PlaybookSettings.isFaceChangeFlashEnabled(mask);
    }

    public static void onRenderPlayerPreHighest(RenderPlayerEvent.Pre event) {
        if (!PlaybookMaskTransformClient.hasAnyActiveTransform()
                || slicing || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Player player = event.getEntity();
        if (!(player instanceof AbstractClientPlayer)) {
            return;
        }
        PlaybookMaskTransformClient.ActiveTransform tx = PlaybookMaskTransformClient.getActiveTransform(player.getUUID());
        if (tx == null || !shouldRenderBodyTransform(player.getUUID(), tx)) {
            return;
        }
        float amp = PlaybookMaskTransformClient.vibrationAmplitude(tx.progress());
        if (!tx.isFullTransform()) {
            amp *= 0.55F;
        }
        float t = (float) tx.elapsedMs() / 30.0F;
        event.getPoseStack().translate(
                Mth.sin(t * 45.0F) * 0.04F * amp,
                Mth.sin(t * 50.0F) * 0.015F * amp,
                Mth.cos(t * 40.0F) * 0.04F * amp
        );
    }

    public static void onRenderPlayerPreLow(RenderPlayerEvent.Pre event) {
        if (!PlaybookMaskTransformClient.hasAnyActiveTransform()
                || slicing || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Player player = event.getEntity();
        if (!(player instanceof AbstractClientPlayer)) {
            return;
        }
        PlaybookMaskTransformClient.ActiveTransform tx = PlaybookMaskTransformClient.getActiveTransform(player.getUUID());
        if (tx == null || !shouldRenderBodyTransform(player.getUUID(), tx)) {
            return;
        }
        float intensity = PlaybookMaskTransformClient.tearIntensity(tx.progress());
        if (intensity <= 0.001F || PlaybookOculusCompat.isShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.cameraEntity != null && mc.screen == null && mc.cameraEntity.distanceToSqr(player) > 4096.0D) {
            return;
        }
        if (!tryAcquireFrameTransformSlot(mc, player, event.getPartialTick())) {
            return;
        }

        event.setCanceled(true);
        drawAfterimages(player, event.getPoseStack(), event.getMultiBufferSource(),
                event.getPackedLight(), event.getRenderer(), tx);

        PoseStack pose = event.getPoseStack();
        PlayerRenderer pr = event.getRenderer();
        int light = event.getPackedLight();
        float pt = event.getPartialTick();
        float entityYaw = Mth.lerp(pt, player.yRotO, player.getYRot());
        UUID uid = player.getUUID();
        long seed = uid.getMostSignificantBits() ^ uid.getLeastSignificantBits();
        float dispScale = tx.isFullTransform() ? 1.0F : 0.55F;

        PlaybookSliceTearRenderer.renderTorn(
                pose, event.getMultiBufferSource(), player,
                TEAR_TOP_Y, TEAR_BOT_Y, intensity, TEAR_SLICES, seed, dispScale,
                bufs -> renderPlayerOnce(pr, player, entityYaw, pt, pose, bufs, light)
        );
    }

    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (!PlaybookMaskTransformClient.hasAnyActiveTransform()
                || slicing || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Player player = event.getEntity();
        if (!(player instanceof AbstractClientPlayer)) {
            return;
        }
        PlaybookMaskTransformClient.ActiveTransform tx = PlaybookMaskTransformClient.getActiveTransform(player.getUUID());
        if (tx == null || !shouldRenderBodyTransform(player.getUUID(), tx)) {
            return;
        }
        if (!tryAcquireFrameTransformSlot(Minecraft.getInstance(), player, event.getPartialTick())) {
            return;
        }
        drawAfterimages(player, event.getPoseStack(), event.getMultiBufferSource(),
                event.getPackedLight(), event.getRenderer(), tx);
    }

    private static boolean tryAcquireFrameTransformSlot(Minecraft mc, Player player, float partialTick) {
        long now = System.nanoTime();
        if (partialTick != lastFramePartialTick || now - lastFrameNanos > 4_000_000L) {
            FRAME_TRANSFORM_PLAYERS.clear();
            lastFramePartialTick = partialTick;
            lastFrameNanos = now;
        }
        UUID id = player.getUUID();
        if (player == mc.player || FRAME_TRANSFORM_PLAYERS.contains(id)) {
            FRAME_TRANSFORM_PLAYERS.add(id);
            return true;
        }
        if (FRAME_TRANSFORM_PLAYERS.size() >= MAX_FULL_TRANSFORMS_PER_FRAME) {
            return false;
        }
        FRAME_TRANSFORM_PLAYERS.add(id);
        return true;
    }

    public static void onRenderHandHigh(RenderHandEvent event) {
        if (!PlaybookMaskTransformClient.hasAnyActiveTransform() && localHandStartMs < 0L) {
            return;
        }
        if (!GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        int settingsMask = PlaybookMaskTransformClient.getPlayerSettingsMask(player.getUUID());
        if (!PlaybookSettings.isBodyAfterimageTearEnabled(settingsMask)) {
            localHandStartMs = -1L;
            return;
        }
        long now = System.currentTimeMillis();
        PlaybookMaskTransformClient.ActiveTransform tx = PlaybookMaskTransformClient.getActiveTransform(player.getUUID(), now);

        long elapsed;
        float scaleFactor = 1.0F;
        if (tx != null && tx.isFullTransform()) {
            localHandStartMs = now - tx.elapsedMs();
            elapsed = tx.elapsedMs();
        } else if (tx != null && tx.kind() == PlaybookMaskTransformClient.TransformKind.FACE_CHANGE
                && PlaybookSettings.isFaceChangeFlashEnabled(settingsMask)) {
            elapsed = tx.elapsedMs();
            scaleFactor = 0.45F;
        } else {
            if (localHandStartMs < 0L || now - localHandStartMs >= HAND_SETTLE_MS) {
                localHandStartMs = -1L;
                return;
            }
            elapsed = now - localHandStartMs;
        }

        float amp;
        if (elapsed < 300L) {
            amp = 0.5F + 1.5F * ((float) elapsed / 300.0F);
        } else if (elapsed < 720L) {
            amp = 2.0F;
        } else {
            amp = 2.0F * Math.max(0.0F, 1.0F - (float) (elapsed - 720L) / 640.0F);
        }
        amp *= scaleFactor;
        float t = (float) elapsed / 30.0F;
        event.getPoseStack().translate(
                Mth.sin(t * 45.0F) * 0.04F * amp * HAND_SHAKE_SCALE,
                Mth.sin(t * 50.0F) * 0.015F * amp * HAND_SHAKE_SCALE,
                Mth.cos(t * 40.0F) * 0.04F * amp * HAND_SHAKE_SCALE
        );
    }

    public static void onRenderHandLowest(RenderHandEvent event) {
        if (!PlaybookMaskTransformClient.hasAnyActiveTransform()
                || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (event.getHand() == net.minecraft.world.InteractionHand.OFF_HAND && event.getItemStack().isEmpty()) {
            return;
        }
        PlaybookMaskTransformClient.ActiveTransform tx = PlaybookMaskTransformClient.getActiveTransform(player.getUUID());
        if (tx == null || !shouldRenderBodyTransform(player.getUUID(), tx)) {
            return;
        }
        float progress = tx.progress();
        float spread = handSpread(progress) * (tx.isFullTransform() ? 1.0F : 0.48F);
        float baseAlpha = PlaybookMaskTransformClient.ghostBaseAlpha(progress, tx.elapsedMs())
                * (tx.isFullTransform() ? 1.0F : 0.60F);
        if (spread < 0.001F || baseAlpha < 0.01F) {
            return;
        }

        ResourceLocation skin = player.getSkinTextureLocation();
        RenderType itemType = ItemBlockRenderTypes.getRenderType(event.getItemStack(), true);
        PlaybookItemInHandInvoker invoker = (PlaybookItemInHandInvoker) mc.gameRenderer.itemInHandRenderer;
        PoseStack src = event.getPoseStack();
        PoseStack reusablePose = new PoseStack();

        for (int i = 0; i < GHOST_COUNT; i++) {
            float ratio = 1.0F - (float) i / (float) GHOST_COUNT;
            float d = spread * ratio;
            float a = baseAlpha * ratio;
            if (d < 0.001F || a < 0.01F) {
                continue;
            }
            for (float side : SIDES) {
                reusablePose.pushPose();
                try {
                    reusablePose.last().pose().set(src.last().pose());
                    reusablePose.last().normal().set(src.last().normal());
                    reusablePose.translate(d * side, 0.0F, 0.0F);
                    applyHandGhostJitter(reusablePose, tx.elapsedMs(), progress, d * side);
                    invoker.goose_curios$renderArmWithItem(
                            player,
                            event.getPartialTick(),
                            event.getInterpolatedPitch(),
                            event.getHand(),
                            event.getSwingProgress(),
                            event.getItemStack(),
                            event.getEquipProgress(),
                            reusablePose,
                            new HandGhostBufferSource(event.getMultiBufferSource(), skin, itemType, a),
                            event.getPackedLight()
                    );
                } catch (Exception ignored) {
                } finally {
                    reusablePose.popPose();
                }
            }
        }
    }

    private static void renderPlayerOnce(PlayerRenderer pr, Player p, float entityYaw, float partialTick,
                                         PoseStack pose, MultiBufferSource bufs, int light) {
        if (!(p instanceof AbstractClientPlayer cp)) {
            return;
        }
        slicing = true;
        try {
            pr.render(cp, entityYaw, partialTick, pose, bufs, light);
        } finally {
            slicing = false;
        }
    }

    private static void drawAfterimages(Player player, PoseStack pose, MultiBufferSource bufs, int light,
                                        PlayerRenderer pr, PlaybookMaskTransformClient.ActiveTransform tx) {
        if (PlaybookOculusCompat.isShadowPass() || PlaybookFxOverlay.isMasking()) {
            return;
        }

        float maxDist = tx.isFullTransform() ? 1.20F : 0.68F;
        float dist = maxDist * PlaybookMaskTransformClient.ghostSpreadFactor(tx.progress());
        float baseAlpha = PlaybookMaskTransformClient.ghostBaseAlpha(tx.progress(), tx.elapsedMs())
                * (tx.isFullTransform() ? 1.0F : 0.78F);

        int ghostMaskStyle = resolveGhostMaskStyle(tx);
        float tintR = 1.0F;
        float tintG = 1.0F;
        float tintB = 1.0F;
        if (tx.kind() == PlaybookMaskTransformClient.TransformKind.FACE_CHANGE) {
            CombatStyle st = CombatStyle.byOrdinal(tx.targetStyleOrdinal());
            if (st != null) {
                int rgb = st.colorRgb();
                tintR = Mth.lerp(0.32F, 1.0F, ((rgb >> 16) & 0xFF) / 255.0F);
                tintG = Mth.lerp(0.32F, 1.0F, ((rgb >> 8) & 0xFF) / 255.0F);
                tintB = Mth.lerp(0.32F, 1.0F, (rgb & 0xFF) / 255.0F);
            }
        }

        final float r = tintR;
        final float g = tintG;
        final float b = tintB;
        if (PlaybookFxOverlay.active()) {
            // 光影延迟路径下不在此处调用 resetGlForTranslucent / bs.endBatch()，避免打断主场景实体合批
            PlaybookFxOverlay.protect(player);
            PoseStack snap = new PoseStack();
            snap.last().pose().set(pose.last().pose());
            snap.last().normal().set(pose.last().normal());
            PlaybookFxOverlay.defer(() -> ghostPass(snap, bufs, pr, player, light, dist, baseAlpha, tx, ghostMaskStyle, r, g, b));
            return;
        }
        resetGlForTranslucent(bufs);
        if (PlaybookOculusCompat.LOADED && !PlaybookOculusCompat.isShaderPackActive()) {
            boolean held = keepDepth();
            if (!held) {
                noDepthWrites();
            }
            try {
                ghostPass(pose, bufs, pr, player, light, dist, baseAlpha, tx, ghostMaskStyle, r, g, b);
            } finally {
                if (held) {
                    putDepthBack();
                } else {
                    restoreDepthWrites();
                }
            }
        } else {
            ghostPass(pose, bufs, pr, player, light, dist, baseAlpha, tx, ghostMaskStyle, r, g, b);
        }
        RenderSystem.disableBlend();
    }

    private static int resolveGhostMaskStyle(PlaybookMaskTransformClient.ActiveTransform tx) {
        return switch (tx.kind()) {
            case EQUIP -> tx.targetStyleOrdinal();
            case UNEQUIP -> tx.previousStyleOrdinal();
            case FACE_CHANGE -> PlaybookMaskTransformClient.showNewMaskDuringTransition(tx.progress(), tx.elapsedMs())
                    ? tx.targetStyleOrdinal()
                    : tx.previousStyleOrdinal();
            case NONE -> tx.targetStyleOrdinal();
        };
    }

    private static void ghostPass(PoseStack pose, MultiBufferSource bufs, PlayerRenderer pr, Player player,
                                  int light, float dist, float baseAlpha,
                                  PlaybookMaskTransformClient.ActiveTransform tx,
                                  int ghostMaskStyle, float r, float g, float b) {
        if (!(player instanceof AbstractClientPlayer cp)) {
            return;
        }
        // 将皮肤查询、模型动画计算与设置查询提升至 6 道残影循环外（6x 减少每帧模型骨骼更新与查表）
        PlayerInfo info = null;
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (conn != null) {
            info = conn.getPlayerInfo(cp.getUUID());
        }
        ResourceLocation tex;
        boolean slim;
        if (info != null) {
            tex = info.getSkinLocation();
            slim = "slim".equals(info.getModelName());
        } else {
            tex = DefaultPlayerSkin.getDefaultSkin(cp.getUUID());
            slim = "slim".equals(DefaultPlayerSkin.getSkinModelName(cp.getUUID()));
        }

        PlayerRenderer realPr = pickPlayerRenderer(slim);
        PlayerModel<AbstractClientPlayer> model = realPr != null ? realPr.getModel() : pr.getModel();
        setupPlayerModel(model, cp);
        animateModel(model, cp, player);

        boolean renderGhostMask = PlaybookSettings.isWornMaskEnabled(
                PlaybookMaskTransformClient.getPlayerSettingsMask(player.getUUID()))
                && model.head.visible && !BondWillCloakRenderState.shouldCloak(cp);
        float yaw = player.yBodyRot;
        float yawRad = (float) Math.toRadians(yaw);
        float cosYaw = Mth.cos(yawRad);
        float sinYaw = Mth.sin(yawRad);

        boolean oculus = PlaybookOculusCompat.LOADED;
        boolean overlayDepthProtected = PlaybookFxOverlay.isOpen();
        if (overlayDepthProtected) {
            // 半透明残影仅做深度测试不写深度缓冲，保护世界与前景实体深度不被污染，免去切片阶段第二次全屏深度 Blit
            RenderSystem.depthMask(false);
            GL11.glDepthMask(false);
        }
        RenderType ghostRt = oculus ? PlaybookAlphaBufferSource.ghostType(tex) : RenderType.entityTranslucent(tex);
        PlaybookAlphaBufferSource sharedOculusBuf = oculus ? PlaybookAlphaBufferSource.plain(1.0F) : null;
        try {
            for (int i = 0; i < GHOST_COUNT; i++) {
                float ratio = 1.0F - (float) i / (float) GHOST_COUNT;
                float d = dist * ratio;
                float a = baseAlpha * ratio;
                if (d < 0.01F || a < 0.01F) {
                    continue;
                }
                for (float side : SIDES) {
                    float offX = d * side;
                    pose.pushPose();
                    try {
                        pose.translate(offX * cosYaw, 0.0F, offX * sinYaw);
                        applyGhostVibration(pose, tx, offX);
                        applyPlayerTransform(pose, yaw);

                        MultiBufferSource targetBuf = oculus ? sharedOculusBuf : bufs;
                        VertexConsumer vc = targetBuf.getBuffer(ghostRt);
                        model.renderToBuffer(pose, vc, light, OverlayTexture.NO_OVERLAY, r, g, b, a);
                        if (renderGhostMask) {
                            PlaybookMaskHeadLayer.renderMaskOnHeadPart(pose, model.head, targetBuf, light, ghostMaskStyle, r, g, b, a, 1.0F);
                        }
                    } finally {
                        pose.popPose();
                    }
                }
            }
        } finally {
            if (sharedOculusBuf != null) {
                sharedOculusBuf.flush();
            }
            if (overlayDepthProtected) {
                RenderSystem.depthMask(true);
                GL11.glDepthMask(true);
            }
        }
    }

    private static void resetGlForTranslucent(MultiBufferSource bufs) {
        if (PlaybookOculusCompat.LOADED && bufs instanceof MultiBufferSource.BufferSource bs) {
            bs.endBatch();
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        if (PlaybookOculusCompat.LOADED) {
            RenderSystem.blendFuncSeparate(
                    GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
        }
    }

    private static boolean keepDepth() {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, HOLD_VIEW);
        int w = HOLD_VIEW[2];
        int h = HOLD_VIEW[3];
        if (w <= 0 || h <= 0) {
            return false;
        }
        int fbo = GL11.glGetInteger(36006);
        boolean shaderActive = PlaybookOculusCompat.isShaderPackActive();
        if (shaderActive != lastShaderPackState || fbo != lastProbedFbo) {
            lastShaderPackState = shaderActive;
            lastProbedFbo = fbo;
            depthBlitProbed = false;
            depthBlitSupported = true;
        }
        if (!depthBlitSupported) {
            return false;
        }
        if (depthHold == null) {
            depthHold = new TextureTarget(w, h, true, Minecraft.ON_OSX);
        } else if (depthHold.width != w || depthHold.height != h) {
            depthHold.resize(w, h, Minecraft.ON_OSX);
        }
        boolean blitted = blitDepth(fbo, depthHold.frameBufferId, w, h);
        GlStateManager._glBindFramebuffer(36160, fbo);
        RenderSystem.viewport(HOLD_VIEW[0], HOLD_VIEW[1], w, h);
        if (!blitted) {
            heldFbo = -1;
            return false;
        }
        heldFbo = fbo;
        return true;
    }

    private static void putDepthBack() {
        if (heldFbo >= 0 && depthHold != null) {
            blitDepth(depthHold.frameBufferId, heldFbo, HOLD_VIEW[2], HOLD_VIEW[3]);
            GlStateManager._glBindFramebuffer(36160, heldFbo);
            RenderSystem.viewport(HOLD_VIEW[0], HOLD_VIEW[1], HOLD_VIEW[2], HOLD_VIEW[3]);
            heldFbo = -1;
        }
    }

    public static void resetBlitProbe() {
        depthBlitProbed = false;
        depthBlitSupported = true;
        lastProbedFbo = -1;
    }

    private static boolean blitDepth(int from, int to, int w, int h) {
        if (!depthBlitSupported) {
            return false;
        }
        RenderSystem.disableScissor();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        RenderSystem.depthMask(false);
        RenderSystem.depthMask(true);
        GL11.glDepthMask(true);
        if (!depthBlitProbed) {
            for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                // drain once at first probe
            }
            GlStateManager._glBindFramebuffer(36008, from);
            GlStateManager._glBindFramebuffer(36009, to);
            GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
            depthBlitProbed = true;
            if (GL11.glGetError() != GL11.GL_NO_ERROR) {
                depthBlitSupported = false;
                for (int i = 0; i < 16 && GL11.glGetError() != GL11.GL_NO_ERROR; i++) {
                    // drain remaining GL errors
                }
                return false;
            }
            return true;
        }
        GlStateManager._glBindFramebuffer(36008, from);
        GlStateManager._glBindFramebuffer(36009, to);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        return true;
    }

    private static void noDepthWrites() {
        RenderSystem.depthMask(true);
        GL11.glDepthMask(false);
    }

    private static void restoreDepthWrites() {
        RenderSystem.depthMask(false);
        RenderSystem.depthMask(true);
    }

    private static PlayerRenderer pickPlayerRenderer(boolean slim) {
        EntityRenderer<? extends Player> r = Minecraft.getInstance().getEntityRenderDispatcher().getSkinMap().get(slim ? "slim" : "default");
        return r instanceof PlayerRenderer pr ? pr : null;
    }

    private static void applyGhostVibration(PoseStack pose, PlaybookMaskTransformClient.ActiveTransform tx, float seed) {
        float amp = PlaybookMaskTransformClient.vibrationAmplitude(tx.progress());
        if (!tx.isFullTransform()) {
            amp *= 0.60F;
        }
        float t = (float) tx.elapsedMs() / 30.0F + seed;
        pose.translate(
                Mth.sin(t * 40.0F) * 0.04F * amp,
                Mth.sin(t * 45.0F) * 0.015F * amp,
                Mth.cos(t * 35.0F) * 0.04F * amp
        );
    }

    private static void applyPlayerTransform(PoseStack pose, float yaw) {
        pose.mulPose(Axis.YP.rotationDegrees(180.0F - yaw));
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.scale(0.9375F, 0.9375F, 0.9375F);
        pose.translate(0.0F, -1.501F, 0.0F);
    }

    private static void setupPlayerModel(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer cp) {
        model.young = cp.isBaby();
        model.crouching = cp.isCrouching();
        model.riding = cp.isPassenger();
        model.swimAmount = cp.getSwimAmount(Minecraft.getInstance().getPartialTick());
        model.hat.visible = true;
        model.jacket.visible = true;
        model.leftPants.visible = true;
        model.rightPants.visible = true;
        model.leftSleeve.visible = true;
        model.rightSleeve.visible = true;
    }

    private static void animateModel(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer cp, Player player) {
        float pt = Minecraft.getInstance().getPartialTick();
        float swing = player.walkAnimation.position(pt);
        float swingAmt = player.walkAnimation.speed(pt);
        float age = (float) player.tickCount + pt;
        float headYaw = Mth.wrapDegrees(Mth.rotLerp(pt, player.yHeadRotO, player.yHeadRot) - player.yBodyRot);
        float headPitch = Mth.lerp(pt, player.xRotO, player.getXRot());
        model.prepareMobModel(cp, swing, swingAmt, pt);
        model.setupAnim(cp, swing, swingAmt, age, headYaw, headPitch);
    }

    private static float handSpread(float p) {
        if (p < 0.30F) {
            float u = p / 0.30F - 1.0F;
            return HAND_SPREAD * (u * u * u + 1.0F);
        }
        if (p < 0.60F) {
            return HAND_SPREAD * (1.0F - Mth.sin((p - 0.30F) / 0.30F * Mth.PI) * 0.08F);
        }
        float t = Math.min(1.0F, (p - 0.60F) / 0.2333333F);
        return HAND_SPREAD * (1.0F - t * t * t);
    }

    private static void applyHandGhostJitter(PoseStack pose, long elapsed, float p, float seed) {
        float amp = PlaybookMaskTransformClient.vibrationAmplitude(p);
        float t = (float) elapsed / 30.0F + seed * 40.0F;
        pose.translate(
                Mth.sin(t * 40.0F) * 0.04F * amp * HAND_SHAKE_SCALE,
                Mth.sin(t * 45.0F) * 0.015F * amp * HAND_SHAKE_SCALE,
                Mth.cos(t * 35.0F) * 0.04F * amp * HAND_SHAKE_SCALE
        );
    }

    private record HandGhostBufferSource(MultiBufferSource sink, ResourceLocation skin, RenderType itemType, float alpha)
            implements MultiBufferSource {
        @Override
        public VertexConsumer getBuffer(RenderType type) {
            if (type == RenderType.entitySolid(skin)) {
                return new FadeVertexConsumer(sink.getBuffer(RenderType.entityTranslucentCull(skin)), alpha);
            }
            if (type == RenderType.entityTranslucent(skin)) {
                return new FadeVertexConsumer(sink.getBuffer(RenderType.entityTranslucent(skin)), alpha);
            }
            if (type == itemType) {
                return new FadeVertexConsumer(sink.getBuffer(Sheets.translucentCullBlockSheet()), alpha);
            }
            return DropVertexConsumer.INSTANCE;
        }
    }

    private record FadeVertexConsumer(VertexConsumer to, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            to.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            to.color(r, g, b, Mth.clamp(Math.round(a * alpha), 0, 255));
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            to.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            to.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            to.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            to.normal(x, y, z);
            return this;
        }

        @Override
        public void endVertex() {
            to.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            to.defaultColor(r, g, b, Mth.clamp(Math.round(a * alpha), 0, 255));
        }

        @Override
        public void unsetDefaultColor() {
            to.unsetDefaultColor();
        }
    }

    private enum DropVertexConsumer implements VertexConsumer {
        INSTANCE;

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }
}
