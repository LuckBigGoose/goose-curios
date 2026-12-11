package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 倦怠剧场的千面戏谱客户端佩戴/变身/变脸核心状态机与 HUD/扭曲/镜震特效调度器。
 *
 * <p>千面戏谱的佩戴、卸下与战斗变脸演出层级：
 * <ul>
 *   <li>第一人称佩戴面具飞入面部动画（0~600ms 三次缓出滑入放大 + 460~940ms 故障扫描带 + 600~940ms 三层色差抖动相位锁定）</li>
 *   <li>全屏 30 条高速运动线与紫靛戏剧渐变扭曲叠加层（1200ms 三角包络）</li>
 *   <li>同步相机多频三轴震动（Pitch/Yaw/Roll）</li>
 *   <li>供第三人称模型震颤、左右 6 道半透明残影、14 条水平切片撕裂及第一人称手部残影共用的统一进度与曲线函数</li>
 *   <li>切换流派时触发干脆利落的【戏剧变脸】过渡（不遮挡第一人称战斗视野，第三人称与多人视角完整可见变脸残影与切片闪烁）</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class PlaybookMaskTransformClient {

    public static final long EQUIP_DURATION_MS = 1200L;
    public static final long UNEQUIP_DURATION_MS = 1200L;
    public static final long FACE_CHANGE_DURATION_MS = 520L;

    public static final long HUD_EQUIP_SLIDE_MS = 600L;
    public static final long HUD_EQUIP_PHASE_MS = 340L;
    public static final long HUD_EQUIP_TOTAL_MS = HUD_EQUIP_SLIDE_MS + HUD_EQUIP_PHASE_MS;
    public static final long HUD_GLITCH_LEAD_MS = 140L;

    public enum TransformKind {
        NONE,
        EQUIP,
        UNEQUIP,
        FACE_CHANGE
    }

    public record ActiveTransform(
            TransformKind kind,
            long elapsedMs,
            long durationMs,
            float progress,
            int previousStyleOrdinal,
            int targetStyleOrdinal
    ) {
        public boolean isFullTransform() {
            return kind == TransformKind.EQUIP || kind == TransformKind.UNEQUIP;
        }
    }

    public record MaskRenderSample(int styleOrdinal, float alpha, float popScale) {
    }

    public static final class PlayerMaskState {
        boolean equipped;
        int currentStyleOrdinal = -1;
        int previousStyleOrdinal = -1;
        TransformKind activeKind = TransformKind.NONE;
        long transformStartMs = -1L;
        long transformDurationMs = EQUIP_DURATION_MS;
        int settingsMask = PlaybookSettings.DEFAULT_MASK;
    }

    private static final Map<UUID, PlayerMaskState> STATES = new ConcurrentHashMap<>();

    private static final int STEADY_SAMPLE_OFFSET = 1; // index 0 = ordinal -1
    private static final MaskRenderSample[] STEADY_SAMPLES;

    static {
        int count = CombatStyle.values().length + STEADY_SAMPLE_OFFSET;
        STEADY_SAMPLES = new MaskRenderSample[count];
        for (int i = 0; i < count; i++) {
            STEADY_SAMPLES[i] = new MaskRenderSample(i - STEADY_SAMPLE_OFFSET, 1.0F, 1.0F);
        }
    }

    private static volatile int activeTransformCount = 0;
    private static long hudEquipStartMs = -1L;
    private static int hudEquipStyleOrdinal = -1;
    private static long faceChangeEdgeStartMs = -1L;
    private static int faceChangeEdgeRgb = 0xC266FF;
    private static ItemStack cachedDummyStack;

    private PlaybookMaskTransformClient() {
    }

    public static boolean hasAnyState() {
        return !STATES.isEmpty();
    }

    public static boolean hasAnyActiveTransform() {
        return activeTransformCount > 0;
    }

    public static boolean hasAnyHudEffect() {
        return activeTransformCount > 0 || hudEquipStartMs >= 0L || faceChangeEdgeStartMs >= 0L;
    }

    /** 客户端 tick 周期过期清理：防止视锥外远端玩家、关闭 VFX 或 F5 第三人称时活跃计数与 HUD 计时器长期滞留。 */
    public static void tick() {
        PlaybookFxOverlay.tickIdleReclaim();
        if (!hasAnyHudEffect()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (activeTransformCount > 0) {
            for (Map.Entry<UUID, PlayerMaskState> entry : STATES.entrySet()) {
                PlayerMaskState state = entry.getValue();
                if (state.activeKind != TransformKind.NONE && state.transformStartMs >= 0L) {
                    getActiveTransform(entry.getKey(), now);
                }
            }
        }
        if (hudEquipStartMs >= 0L) {
            long elapsed = now - hudEquipStartMs;
            if (elapsed < 0L || elapsed >= HUD_EQUIP_TOTAL_MS) {
                hudEquipStartMs = -1L;
            }
        }
        if (faceChangeEdgeStartMs >= 0L) {
            long elapsed = now - faceChangeEdgeStartMs;
            if (elapsed < 0L || elapsed >= 260L) {
                faceChangeEdgeStartMs = -1L;
            }
        }
    }

    private static MaskRenderSample steadySample(int styleOrdinal) {
        int idx = styleOrdinal + STEADY_SAMPLE_OFFSET;
        if (idx >= 0 && idx < STEADY_SAMPLES.length) {
            return STEADY_SAMPLES[idx];
        }
        return new MaskRenderSample(styleOrdinal, 1.0F, 1.0F);
    }

    private static void setActiveTransform(PlayerMaskState state, TransformKind kind, long startMs, long durationMs) {
        boolean wasActive = state.activeKind != TransformKind.NONE && state.transformStartMs >= 0L;
        boolean nowActive = kind != TransformKind.NONE && startMs >= 0L;
        state.activeKind = kind;
        state.transformStartMs = startMs;
        state.transformDurationMs = durationMs;
        if (!wasActive && nowActive) {
            activeTransformCount++;
        } else if (wasActive && !nowActive) {
            activeTransformCount = Math.max(0, activeTransformCount - 1);
        }
    }

    private static void clearActiveTransform(PlayerMaskState state) {
        setActiveTransform(state, TransformKind.NONE, -1L, state.transformDurationMs);
    }

    public static void clear() {
        STATES.clear();
        activeTransformCount = 0;
        hudEquipStartMs = -1L;
        hudEquipStyleOrdinal = -1;
        faceChangeEdgeStartMs = -1L;
        PlaybookFxOverlay.clear();
        PlaybookSliceTearRenderer.clear();
        PlaybookPlayerTransformRenderer.clear();
        PlaybookAlphaBufferSource.clear();
    }

    public static void removePlayer(UUID uuid) {
        if (uuid != null) {
            PlayerMaskState removed = STATES.remove(uuid);
            if (removed != null && removed.activeKind != TransformKind.NONE && removed.transformStartMs >= 0L) {
                activeTransformCount = Math.max(0, activeTransformCount - 1);
            }
        }
    }

    public static int getPlayerSettingsMask(UUID uuid) {
        if (uuid == null) {
            return PlaybookSettings.DEFAULT_MASK;
        }
        PlayerMaskState state = STATES.get(uuid);
        return state != null ? state.settingsMask : PlaybookSettings.DEFAULT_MASK;
    }

    public static void acceptLocalSettingsMask(UUID uuid, int mask) {
        if (uuid == null) {
            return;
        }
        int clamped = mask & PlaybookSettings.VALID_MASK;
        PlayerMaskState state = STATES.computeIfAbsent(uuid, k -> new PlayerMaskState());
        state.settingsMask = clamped;
        if (!PlaybookSettings.isTransformVfxMasterEnabled(clamped)) {
            clearActiveTransform(state);
        }
        if (!PlaybookSettings.isMaskEquipHudEnabled(clamped)) {
            hudEquipStartMs = -1L;
        }
        if (!PlaybookSettings.isFaceChangeFlashEnabled(clamped)) {
            faceChangeEdgeStartMs = -1L;
        }
    }

    public static void acceptSync(PlaybookMaskSyncPacket packet) {
        UUID uuid = packet.playerUuid();
        PlayerMaskState state = STATES.computeIfAbsent(uuid, k -> new PlayerMaskState());
        long now = System.currentTimeMillis();

        state.equipped = packet.equipped();
        state.currentStyleOrdinal = packet.styleOrdinal();
        int settingsMask = packet.settingsMask() & PlaybookSettings.VALID_MASK;
        state.settingsMask = settingsMask;

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = mc != null && mc.player != null && mc.player.getUUID().equals(uuid);

        switch (packet.action()) {
            case SYNC -> {
                state.previousStyleOrdinal = packet.styleOrdinal();
                if (!packet.equipped() || !PlaybookSettings.isTransformVfxMasterEnabled(settingsMask)) {
                    clearActiveTransform(state);
                }
                if (isLocal && !PlaybookSettings.isMaskEquipHudEnabled(settingsMask)) {
                    hudEquipStartMs = -1L;
                }
                if (isLocal && !PlaybookSettings.isFaceChangeFlashEnabled(settingsMask)) {
                    faceChangeEdgeStartMs = -1L;
                }
            }
            case EQUIP -> {
                state.previousStyleOrdinal = packet.previousStyleOrdinal();
                if (PlaybookSettings.isTransformVfxMasterEnabled(settingsMask)) {
                    setActiveTransform(state, TransformKind.EQUIP, now, EQUIP_DURATION_MS);
                    if (isLocal && PlaybookSettings.isMaskEquipHudEnabled(settingsMask)) {
                        hudEquipStartMs = now;
                        hudEquipStyleOrdinal = packet.styleOrdinal();
                    } else if (isLocal) {
                        hudEquipStartMs = -1L;
                    }
                } else {
                    clearActiveTransform(state);
                    if (isLocal) {
                        hudEquipStartMs = -1L;
                    }
                }
            }
            case UNEQUIP -> {
                state.previousStyleOrdinal = packet.previousStyleOrdinal();
                if (PlaybookSettings.isTransformVfxMasterEnabled(settingsMask)) {
                    setActiveTransform(state, TransformKind.UNEQUIP, now, UNEQUIP_DURATION_MS);
                } else {
                    clearActiveTransform(state);
                }
                if (isLocal) {
                    hudEquipStartMs = -1L;
                }
            }
            case FACE_CHANGE -> {
                state.previousStyleOrdinal = packet.previousStyleOrdinal();
                if (PlaybookSettings.isFaceChangeFlashEnabled(settingsMask)) {
                    setActiveTransform(state, TransformKind.FACE_CHANGE, now, FACE_CHANGE_DURATION_MS);
                    if (isLocal) {
                        faceChangeEdgeStartMs = now;
                        CombatStyle st = CombatStyle.byOrdinal(packet.styleOrdinal());
                        faceChangeEdgeRgb = st != null ? st.colorRgb() : 0xC266FF;
                    }
                } else {
                    clearActiveTransform(state);
                    if (isLocal) {
                        faceChangeEdgeStartMs = -1L;
                    }
                }
            }
        }
    }

    @Nullable
    public static ActiveTransform getActiveTransform(UUID uuid) {
        if (activeTransformCount <= 0 || STATES.isEmpty()) {
            return null;
        }
        return getActiveTransform(uuid, System.currentTimeMillis());
    }

    @Nullable
    public static ActiveTransform getActiveTransform(UUID uuid, long nowMs) {
        if (activeTransformCount <= 0 || STATES.isEmpty()) {
            return null;
        }
        PlayerMaskState state = STATES.get(uuid);
        if (state == null || state.activeKind == TransformKind.NONE || state.transformStartMs < 0L) {
            return null;
        }
        long elapsed = nowMs - state.transformStartMs;
        if (elapsed < 0L || elapsed > state.transformDurationMs) {
            clearActiveTransform(state);
            return null;
        }
        float progress = (float) elapsed / (float) Math.max(1L, state.transformDurationMs);
        return new ActiveTransform(
                state.activeKind,
                elapsed,
                state.transformDurationMs,
                Mth.clamp(progress, 0.0F, 1.0F),
                state.previousStyleOrdinal,
                state.currentStyleOrdinal
        );
    }

    @Nullable
    public static MaskRenderSample resolveHeadMask(UUID uuid, long nowMs) {
        if (STATES.isEmpty()) {
            return null;
        }
        PlayerMaskState state = STATES.get(uuid);
        if (state == null || !PlaybookSettings.isWornMaskEnabled(state.settingsMask)) {
            return null;
        }
        ActiveTransform tx = activeTransformCount > 0 ? getActiveTransform(uuid, nowMs) : null;
        if (tx == null) {
            if (!state.equipped) {
                return null;
            }
            return steadySample(state.currentStyleOrdinal);
        }

        float p = tx.progress();
        return switch (tx.kind()) {
            case EQUIP -> {
                if (!PlaybookSettings.isTransformVfxMasterEnabled(state.settingsMask)) {
                    yield steadySample(tx.targetStyleOrdinal());
                }
                float alpha;
                if (p < 0.28F) {
                    alpha = Mth.clamp(p / 0.28F, 0.25F, 1.0F);
                } else if (p < 0.60F) {
                    int frame = (int) (nowMs / 40L);
                    float fp = (p - 0.28F) / 0.32F;
                    if (fp < 0.35F) {
                        alpha = frame % 4 == 0 ? 0.35F : 1.0F;
                    } else if (fp < 0.70F) {
                        alpha = frame % 3 == 0 ? 0.55F : 1.0F;
                    } else {
                        alpha = 1.0F;
                    }
                } else {
                    alpha = 1.0F;
                }
                float pop = p < 0.25F ? 1.0F + 0.08F * Mth.sin((p / 0.25F) * Mth.PI) : 1.0F;
                yield (alpha == 1.0F && pop == 1.0F)
                        ? steadySample(tx.targetStyleOrdinal())
                        : new MaskRenderSample(tx.targetStyleOrdinal(), alpha, pop);
            }
            case UNEQUIP -> {
                if (!PlaybookSettings.isTransformVfxMasterEnabled(state.settingsMask)) {
                    yield null;
                }
                float alpha = unequipMaskAlpha(p, nowMs);
                if (alpha <= 0.01F) {
                    yield null;
                }
                yield alpha == 1.0F
                        ? steadySample(tx.previousStyleOrdinal())
                        : new MaskRenderSample(tx.previousStyleOrdinal(), alpha, 1.0F);
            }
            case FACE_CHANGE -> {
                if (!PlaybookSettings.isFaceChangeFlashEnabled(state.settingsMask)) {
                    yield steadySample(tx.targetStyleOrdinal());
                }
                boolean showNew = showNewMaskDuringTransition(p, tx.elapsedMs());
                int style = showNew ? tx.targetStyleOrdinal() : tx.previousStyleOrdinal();
                float pop = 1.0F + 0.11F * Mth.sin(p * Mth.PI);
                yield new MaskRenderSample(style, 1.0F, pop);
            }
            case NONE -> state.equipped ? steadySample(state.currentStyleOrdinal) : null;
        };
    }

    /**
     * 卸面阶段的面具闪烁渐隐曲线。
     */
    public static float unequipMaskAlpha(float progress, long nowMs) {
        if (progress < 0.30F) {
            return 1.0F;
        }
        if (progress < 0.60F) {
            int frame = (int) (nowMs / 40L);
            float fp = (progress - 0.30F) / 0.30F;
            if (fp < 0.35F) {
                return frame % 4 == 0 ? 0.0F : 1.0F;
            }
            if (fp < 0.70F) {
                return frame % 3 == 0 ? 1.0F : 0.0F;
            }
            return frame % 5 == 0 ? 1.0F : 0.0F;
        }
        float t = (progress - 0.60F) / 0.35F;
        return t >= 1.0F ? 0.0F : 1.0F - t;
    }

    /**
     * 三段式变身震颤强度包络（0~0.25 抬升，0.25~0.60 峰值，0.60~1.0 衰减）。
     */
    public static float vibrationAmplitude(float progress) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p < 0.25F) {
            return 0.5F + 1.5F * (p / 0.25F);
        }
        if (p < 0.60F) {
            return 2.0F;
        }
        return 2.0F * Math.max(0.0F, 1.0F - (p - 0.60F) / 0.40F);
    }

    /**
     * 左右残影扩散与回拢曲线（0~0.3 三次缓出展开，0.3~0.6 呼吸悬停，0.6~1.0 三次缓入回拢）。
     */
    public static float ghostSpreadFactor(float progress) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p < 0.30F) {
            float u = 1.0F - (p / 0.30F);
            return 1.0F - u * u * u;
        }
        if (p < 0.60F) {
            float breath = Mth.sin(((p - 0.30F) / 0.30F) * Mth.PI) * 0.08F;
            return 1.0F - breath;
        }
        float t = (p - 0.60F) / 0.40F;
        return Math.max(0.0F, 1.0F - t * t * t);
    }

    /**
     * 残影透明度包络（中段高频脉冲闪烁，尾段回拢提亮）。
     */
    public static float ghostBaseAlpha(float progress, long elapsedMs) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p < 0.30F) {
            return 0.25F + 0.25F * (p / 0.30F);
        }
        if (p < 0.60F) {
            float pulse = 0.40F + 0.60F * Mth.abs(Mth.sin((float) elapsedMs * 0.055F));
            return (0.50F + 0.20F * ((p - 0.30F) / 0.30F)) * pulse;
        }
        float t = (p - 0.60F) / 0.40F;
        return 0.70F + 0.25F * t;
    }

    /**
     * 水平切片撕裂包络（0.6~0.7 骤升，0.7~0.92 满幅，0.92~1.0 极速收束）。
     */
    public static float tearIntensity(float progress) {
        if (progress < 0.60F) {
            return 0.0F;
        }
        if (progress < 0.70F) {
            return (progress - 0.60F) / 0.10F;
        }
        if (progress < 0.92F) {
            return 1.0F;
        }
        return Math.max(0.0F, 1.0F - (progress - 0.92F) / 0.08F);
    }

    /**
     * 变身中段旧/新脸谱加速交替闪烁判定。
     */
    public static boolean showNewMaskDuringTransition(float progress, long elapsedMs) {
        if (progress < 0.30F) {
            return false;
        }
        if (progress >= 0.60F) {
            return true;
        }
        int frame = (int) ((float) elapsedMs / 25.0F);
        float fp = (progress - 0.30F) / 0.30F;
        if (fp < 0.35F) {
            return frame % 5 == 0;
        }
        if (fp < 0.65F) {
            return frame % 2 == 0;
        }
        return frame % 5 != 0;
    }

    public static void applyCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (activeTransformCount <= 0 || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        if (!PlaybookSettings.isTransformCameraShakeEnabled(getPlayerSettingsMask(player.getUUID()))) {
            return;
        }
        ActiveTransform tx = getActiveTransform(player.getUUID());
        if (tx == null || !tx.isFullTransform()) {
            return;
        }
        float progress = tx.progress();
        float intensity = (1.0F - Math.abs(2.0F * progress - 1.0F)) * (tx.kind() == TransformKind.EQUIP ? 0.50F : 0.34F);
        float time = (float) tx.elapsedMs() / 50.0F;
        float shakePitch = Mth.sin(time * 15.0F) * intensity * 2.0F;
        float shakeYaw = Mth.cos(time * 17.0F) * intensity * 1.5F;
        float shakeRoll = Mth.sin(time * 13.0F) * intensity * 3.0F;
        event.setPitch(event.getPitch() + shakePitch);
        event.setYaw(event.getYaw() + shakeYaw);
        event.setRoll(event.getRoll() + shakeRoll);
    }

    public static void renderHudEffects(RenderGuiEvent.Post event) {
        if (!hasAnyHudEffect() || !GooseClientConfig.playbookVfxEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        long now = System.currentTimeMillis();
        int settingsMask = getPlayerSettingsMask(player.getUUID());

        // 1. 全屏变身运动线 + 紫靛渐变扭曲层（仅佩戴 / 卸下完整变身时生效）
        if (PlaybookSettings.isMaskEquipHudEnabled(settingsMask)) {
            ActiveTransform tx = getActiveTransform(player.getUUID(), now);
            if (tx != null && tx.isFullTransform()) {
                float intensity = 1.0F - Math.abs(2.0F * tx.progress() - 1.0F);
                if (tx.kind() == TransformKind.UNEQUIP) {
                    intensity *= 0.72F;
                }
                renderDistortionEffect(g, intensity, tx.elapsedMs());
            }

            // 2. 第一人称佩戴 3D 戏剧面具飞入 + 故障扫描带 + 三层色差锁定动画
            if (hudEquipStartMs >= 0L) {
                if (mc.options.getCameraType().isFirstPerson()) {
                    drawFirstPersonMaskEquip(g, now);
                } else {
                    long elapsed = now - hudEquipStartMs;
                    if (elapsed < 0L || elapsed >= HUD_EQUIP_TOTAL_MS) {
                        hudEquipStartMs = -1L;
                    }
                }
            }
        } else {
            hudEquipStartMs = -1L;
        }

        // 3. 战斗变脸瞬间：清爽不遮挡准心的流派色调边缘闪脉 + 微幅扫描线（260ms）
        if (faceChangeEdgeStartMs >= 0L) {
            if (PlaybookSettings.isFaceChangeFlashEnabled(settingsMask)) {
                drawFaceChangeEdgeFlash(g, now);
            } else {
                faceChangeEdgeStartMs = -1L;
            }
        }
    }

    private static void renderDistortionEffect(GuiGraphics graphics, float intensity, long elapsed) {
        if (intensity <= 0.005F) {
            return;
        }
        int w = graphics.guiWidth();
        int h = graphics.guiHeight();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        renderMotionLines(graphics, w, h, intensity, elapsed);
        renderDistortionOverlay(graphics, w, h, intensity);

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
    }

    private static void renderMotionLines(GuiGraphics graphics, int width, int height, float intensity, long elapsed) {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        Matrix4f matrix = graphics.pose().last().pose();
        int numLines = 30;
        float time = (float) elapsed / 200.0F;
        buffer.begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        for (int i = 0; i < numLines; i++) {
            float y = (float) i / (float) numLines * (float) height;
            float lineHeight = 2.0F;
            float offset = Mth.sin(time + (float) i * 0.5F) * 50.0F * intensity;
            float length = (float) width * (0.3F + Mth.sin(time + (float) i * 0.3F) * 0.2F);
            float startX = (float) width * 0.5F + offset - length * 0.5F;
            if ((i & 1) == 0) {
                startX = (float) width - startX - length;
            }
            float alpha = 0.30F * intensity * (0.5F + 0.5F * Mth.sin(time + (float) i));
            float brightness = 0.80F + 0.20F * Mth.sin(time * 2.0F + (float) i);
            buffer.vertex(matrix, startX, y, 0.0F).color(brightness, brightness, brightness, alpha).endVertex();
            buffer.vertex(matrix, startX + length, y, 0.0F).color(brightness, brightness, brightness, alpha).endVertex();
            buffer.vertex(matrix, startX + length, y + lineHeight, 0.0F).color(brightness, brightness, brightness, alpha).endVertex();
            buffer.vertex(matrix, startX, y + lineHeight, 0.0F).color(brightness, brightness, brightness, alpha).endVertex();
        }

        BufferUploader.drawWithShader(buffer.end());
    }

    private static void renderDistortionOverlay(GuiGraphics graphics, int width, int height, float intensity) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        Matrix4f matrix = graphics.pose().last().pose();
        buffer.begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float alpha = 0.20F * intensity;
        buffer.vertex(matrix, 0.0F, 0.0F, 0.0F).color(0.5F, 0.2F, 0.8F, alpha).endVertex();
        buffer.vertex(matrix, (float) width, 0.0F, 0.0F).color(0.5F, 0.2F, 0.8F, alpha).endVertex();
        buffer.vertex(matrix, (float) width, (float) height * 0.5F, 0.0F).color(0.3F, 0.1F, 0.6F, alpha * 0.5F).endVertex();
        buffer.vertex(matrix, 0.0F, (float) height * 0.5F, 0.0F).color(0.3F, 0.1F, 0.6F, alpha * 0.5F).endVertex();

        buffer.vertex(matrix, 0.0F, (float) height * 0.5F, 0.0F).color(0.2F, 0.3F, 0.7F, alpha * 0.5F).endVertex();
        buffer.vertex(matrix, (float) width, (float) height * 0.5F, 0.0F).color(0.2F, 0.3F, 0.7F, alpha * 0.5F).endVertex();
        buffer.vertex(matrix, (float) width, (float) height, 0.0F).color(0.1F, 0.2F, 0.5F, alpha).endVertex();
        buffer.vertex(matrix, 0.0F, (float) height, 0.0F).color(0.1F, 0.2F, 0.5F, alpha).endVertex();
        BufferUploader.drawWithShader(buffer.end());
    }

    private static void drawFirstPersonMaskEquip(GuiGraphics g, long now) {
        long elapsed = now - hudEquipStartMs;
        if (elapsed < 0L || elapsed > HUD_EQUIP_TOTAL_MS) {
            hudEquipStartMs = -1L;
            return;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();

        // 故障扫描带（460ms ~ 940ms）
        long dt = elapsed - (HUD_EQUIP_SLIDE_MS - HUD_GLITCH_LEAD_MS);
        if (dt >= 0L) {
            float totalBandMs = (float) (HUD_EQUIP_PHASE_MS + HUD_GLITCH_LEAD_MS);
            float dp = (float) dt / totalBandMs;
            float fade = Math.min((float) dt / 90.0F, 1.0F) * (1.0F - dp);
            int fc = (int) (dt / 15L);
            int bands = 3 + fc % 3;
            for (int i = 0; i < bands; i++) {
                int seed = fc * 7919 + i * 104729;
                int by = Math.floorMod(seed, Math.max(1, h));
                int bh = 2 + Math.floorMod(seed >> 4, 8);
                int ba = (int) ((float) (90 + Math.floorMod(seed >> 8, 90)) * fade);
                if (ba > 0) {
                    g.fill(0, by, w, by + bh, ba << 24);
                    g.fill(0, by + bh, w, by + bh + 1, ((ba / 2) << 24) | 0x9A9A9A);
                }
            }
        }

        BakedModel maskModel = PlaybookMaskModels.getBakedModel(hudEquipStyleOrdinal);
        if (maskModel == null) {
            return;
        }

        if (elapsed < HUD_EQUIP_SLIDE_MS) {
            float t = (float) elapsed / (float) HUD_EQUIP_SLIDE_MS;
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float x = Mth.lerp(ease, (float) w * 0.72F, (float) w * 0.50F);
            float y = Mth.lerp(ease, (float) h * 1.08F, (float) h * 0.56F);
            float scale = Mth.lerp(ease, 4.0F, 15.0F);
            float rot = Mth.lerp(ease, -28.0F, 0.0F);
            drawGui3DMask(g, maskModel, x, y, 200.0F, scale, rot, 1.0F, 1.0F, 1.0F, 1.0F);
        } else {
            long pt = elapsed - HUD_EQUIP_SLIDE_MS;
            float gt = (float) pt / (float) HUD_EQUIP_PHASE_MS;
            int fc = (int) (pt / 15L);
            boolean visible = (fc % 3 == 0) || ((fc % 2 == 0) && (pt % 100L > 70L));
            if (visible) {
                float cx = (float) w * 0.50F;
                float cy = (float) h * 0.56F;
                float scale = 15.0F + gt * 3.0F;
                float jx = Mth.sin((float) pt * 1.7F) * (1.0F - gt) * 12.0F;
                float jy = Mth.cos((float) pt * 2.3F) * (1.0F - gt) * 6.0F;
                drawGui3DMask(g, maskModel, cx - jx, cy + jy, 180.0F, scale, -2.0F, 0.45F, 0.45F, 0.55F, 0.85F);
                drawGui3DMask(g, maskModel, cx + jx, cy - jy, 190.0F, scale, 2.0F, 0.82F, 0.78F, 0.92F, 0.90F);
                drawGui3DMask(g, maskModel, cx + jx * 0.3F, cy + jy * 0.3F, 200.0F, scale, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
    }

    private static void drawGui3DMask(GuiGraphics g, BakedModel model,
                                      float x, float y, float z,
                                      float scale, float rotDeg,
                                      float r, float gr, float b, float alpha) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.ZP.rotationDegrees(rotDeg));
        pose.scale(scale, scale, 1.0F);
        pose.mulPoseMatrix(new Matrix4f().scaling(1.0F, -1.0F, 1.0F));
        pose.scale(16.0F, 16.0F, 16.0F);

        boolean flatLight = !model.usesBlockLight();
        if (flatLight) {
            Lighting.setupForFlatItems();
        }

        RenderSystem.setShaderColor(r, gr, b, alpha);
        try {
            Minecraft.getInstance().getItemRenderer().render(
                    dummyStack(),
                    ItemDisplayContext.GUI,
                    false,
                    pose,
                    g.bufferSource(),
                    LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY,
                    model
            );
            g.flush();
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (flatLight) {
                Lighting.setupFor3DItems();
            }
            pose.popPose();
        }
    }

    private static void drawFaceChangeEdgeFlash(GuiGraphics g, long now) {
        long elapsed = now - faceChangeEdgeStartMs;
        long duration = 260L;
        if (elapsed < 0L || elapsed >= duration) {
            faceChangeEdgeStartMs = -1L;
            return;
        }
        float p = (float) elapsed / (float) duration;
        float env = Mth.sin(p * Mth.PI);
        int w = g.guiWidth();
        int h = g.guiHeight();
        int r = (faceChangeEdgeRgb >> 16) & 0xFF;
        int gr = (faceChangeEdgeRgb >> 8) & 0xFF;
        int b = faceChangeEdgeRgb & 0xFF;
        int edge = Math.max(14, Math.min(w, h) / 10);
        int a = Mth.clamp(Math.round(env * 52.0F), 0, 72);
        if (a <= 2) {
            return;
        }

        Matrix4f mat = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // Left edge
        buf.vertex(mat, 0, 0, 0).color(r, gr, b, a).endVertex();
        buf.vertex(mat, 0, h, 0).color(r, gr, b, a).endVertex();
        buf.vertex(mat, edge, h, 0).color(r, gr, b, 0).endVertex();
        buf.vertex(mat, edge, 0, 0).color(r, gr, b, 0).endVertex();
        // Right edge
        buf.vertex(mat, w - edge, 0, 0).color(r, gr, b, 0).endVertex();
        buf.vertex(mat, w - edge, h, 0).color(r, gr, b, 0).endVertex();
        buf.vertex(mat, w, h, 0).color(r, gr, b, a).endVertex();
        buf.vertex(mat, w, 0, 0).color(r, gr, b, a).endVertex();
        tess.end();
        RenderSystem.disableBlend();
    }

    public static ItemStack dummyStack() {
        if (cachedDummyStack == null || cachedDummyStack.isEmpty()) {
            cachedDummyStack = ModItems.THOUSAND_MASKS_PLAYBOOK.isPresent()
                    ? new ItemStack(ModItems.THOUSAND_MASKS_PLAYBOOK.get())
                    : ItemStack.EMPTY;
        }
        return cachedDummyStack;
    }
}
