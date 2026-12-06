package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * 千面戏谱【终幕谢礼】空间错落面具、单根细丝与翻面替换渲染器。
 */
public final class PlaybookSingularityRenderer {

    private static final int MAX_INSTANCES = 4;
    private static final int MASK_COUNT = PlaybookEventHandler.FINALE_MASK_COUNT;
    private static final float UNFURL_DURATION_TICKS = 7.0F;
    private static final float UNFURL_STAGGER_STEP = 0.55F;
    private static final float RETRACT_TICKS = 10.0F;
    private static final float FLIP_TICKS = 8.0F;
    private static final float MAX_RENDER_DIST_SQ = 96.0F * 96.0F;

    private static final float[] LAYOUT_ANGLE_OFFSETS = {
            0.00F, 0.84F, 1.52F, 2.38F, 3.10F, 3.96F, 4.72F, 5.56F
    };
    private static final float[] LAYOUT_RADII = {
            2.05F, 3.65F, 2.55F, 4.25F, 2.25F, 3.85F, 2.90F, 4.45F
    };
    private static final float[] LAYOUT_HEIGHTS = {
            -0.22F, 1.52F, 0.36F, 2.05F, 0.90F, -0.06F, 1.72F, 0.50F
    };
    private static final float[] LAYOUT_SIZES = {
            0.70F, 0.90F, 0.76F, 0.94F, 0.68F, 0.86F, 0.82F, 0.88F
    };
    private static final float[] LAYOUT_ORBIT_SPEEDS = {
            0.0046F, 0.0031F, 0.0041F, 0.0027F, 0.0044F, 0.0030F, 0.0037F, 0.0026F
    };
    private static final float[] LAYOUT_ORBIT_TILTS = {
            0.22F, -0.34F, 0.28F, -0.38F, -0.24F, 0.32F, -0.26F, 0.36F
    };
    private static final float[] LAYOUT_BASE_ROLLS = {
            -0.09F, 0.11F, 0.07F, -0.10F, 0.08F, -0.12F, -0.07F, 0.09F
    };
    private static final int[] UNFURL_BLOOM_RANK = {
            0, 4, 2, 6, 1, 5, 3, 7
    };

    private static final ResourceLocation MASKS_TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/gui/playbook_masks.png");
    private static final float TEX_W = 256.0F;
    private static final float TEX_H = 64.0F;
    private static final float LARGE_MASK_PX = 24.0F;
    private static final int BLANK_MASK_COL = 7;

    private static final List<FinaleStage> ACTIVE = new ArrayList<>();
    private static final List<StageRing> RINGS = new ArrayList<>();
    private static final Vector3f CAM_LEFT = new Vector3f();
    private static final Vector3f CAM_UP = new Vector3f();
    private static final MaskSample[] SAMPLE_POOL = new MaskSample[MASK_COUNT];
    private static final MaskSample[] SORT_BUFFER = new MaskSample[MASK_COUNT];

    static {
        for (int i = 0; i < MASK_COUNT; i++) {
            SAMPLE_POOL[i] = new MaskSample();
        }
    }

    private static final class StageRing {
        Vec3 center;
        final int targetEntityId;
        final float startRadius;
        final float endRadius;
        final float tiltX;
        final float tiltZ;
        final int r;
        final int g;
        final int b;
        final float peakAlpha;
        final float thickness;
        final int maxTicks;
        int age;

        StageRing(Vec3 center, int targetEntityId, float startRadius, float endRadius,
                  float tiltX, float tiltZ, int r, int g, int b, float peakAlpha, float thickness, int maxTicks) {
            this.center = center;
            this.targetEntityId = targetEntityId;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.tiltX = tiltX;
            this.tiltZ = tiltZ;
            this.r = r;
            this.g = g;
            this.b = b;
            this.peakAlpha = peakAlpha;
            this.thickness = thickness;
            this.maxTicks = Math.max(2, maxTicks);
        }

        void updateCenter(ClientLevel level, float partialTick) {
            if (level == null || targetEntityId < 0) {
                return;
            }
            Entity target = level.getEntity(targetEntityId);
            if (target != null && target.isAlive()) {
                Vec3 pos = target.getPosition(partialTick);
                this.center = new Vec3(pos.x, pos.y + target.getBbHeight() * 0.52D, pos.z);
            }
        }
    }

    private static final class MaskSlot {
        final float baseAngle;
        final float orbitRadius;
        final float baseY;
        final float baseSize;
        final float orbitSpeed;
        final float orbitTilt;
        final float baseRoll;
        final float unfurlDelay;
        final float driftPhase;
        final int seed;
        int styleOrdinal = -1;
        int colorRgb = 0xE6E2D8;
        float flipAge = -1.0F;

        MaskSlot(float baseAngle, float orbitRadius, float baseY, float baseSize,
                 float orbitSpeed, float orbitTilt, float baseRoll,
                 float unfurlDelay, float driftPhase, int seed) {
            this.baseAngle = baseAngle;
            this.orbitRadius = orbitRadius;
            this.baseY = baseY;
            this.baseSize = baseSize;
            this.orbitSpeed = orbitSpeed;
            this.orbitTilt = orbitTilt;
            this.baseRoll = baseRoll;
            this.unfurlDelay = unfurlDelay;
            this.driftPhase = driftPhase;
            this.seed = seed;
        }
    }

    private static final class MaskSample {
        int spriteCol;
        int colorRgb;
        boolean flipped;
        Vec3 relPos = Vec3.ZERO;
        float size;
        float scaleX;
        float roll;
        float alpha;
        float threadFade;
        float unfurlFlash;
        float retractWake;
        float auraStrength;
        float flipBurst;
        float camDistSq;
        int seed;
    }

    private static final class FinaleStage {
        final int actorEntityId;
        final int targetEntityId;
        final MaskSlot[] slots = new MaskSlot[MASK_COUNT];
        Vec3 center;
        float entityScale = 1.0F;
        int age;
        int totalTicks;
        boolean retractAnticipationFired;
        boolean retractSnapFired;

        FinaleStage(Vec3 initialCenter, int actorEntityId, int targetEntityId, int durationTicks, int seed) {
            this.center = initialCenter;
            this.actorEntityId = actorEntityId;
            this.targetEntityId = targetEntityId;
            this.totalTicks = Math.max(20, durationTicks);
            float baseRot = Math.floorMod(seed, 360) * Mth.DEG_TO_RAD;
            for (int i = 0; i < MASK_COUNT; i++) {
                this.slots[i] = new MaskSlot(
                        baseRot + LAYOUT_ANGLE_OFFSETS[i],
                        LAYOUT_RADII[i],
                        LAYOUT_HEIGHTS[i],
                        LAYOUT_SIZES[i],
                        LAYOUT_ORBIT_SPEEDS[i],
                        LAYOUT_ORBIT_TILTS[i],
                        LAYOUT_BASE_ROLLS[i],
                        UNFURL_BLOOM_RANK[i] * UNFURL_STAGGER_STEP,
                        i * 1.37F,
                        seed + i * 79 + 19
                );
            }
        }

        void updateTargetCenter(ClientLevel level, float partialTick) {
            if (level == null || targetEntityId < 0) {
                return;
            }
            Entity target = level.getEntity(targetEntityId);
            if (target != null && target.isAlive()) {
                Vec3 pos = target.getPosition(partialTick);
                this.center = new Vec3(pos.x, pos.y + target.getBbHeight() * 0.52D, pos.z);
                this.entityScale = Mth.clamp(target.getBbWidth() * 0.72F, 1.0F, 2.2F);
            }
        }

        void triggerFlip(int slotIndex, int styleOrdinal, int rgb) {
            if (slotIndex < 0 || slotIndex >= slots.length) {
                return;
            }
            MaskSlot slot = slots[slotIndex];
            slot.styleOrdinal = styleOrdinal;
            slot.colorRgb = rgb & 0xFFFFFF;
            slot.flipAge = 0.0F;
        }

        void triggerEarlyRetract(int remainTicks) {
            int desiredEnd = this.age + Math.max(6, remainTicks);
            if (desiredEnd < this.totalTicks) {
                this.totalTicks = desiredEnd;
            }
        }

        int flippedCount() {
            int c = 0;
            for (MaskSlot slot : slots) {
                if (slot.styleOrdinal >= 0 && slot.styleOrdinal < CombatStyle.VALUES.length) {
                    c++;
                }
            }
            return c;
        }

        float retractStartTick() {
            return Math.max(UNFURL_DURATION_TICKS, totalTicks - RETRACT_TICKS);
        }
    }

    private PlaybookSingularityRenderer() {
    }

    public static void spawn(Vec3 center, int targetEntityId, int durationTicks) {
        spawn(center, -1, targetEntityId, durationTicks);
    }

    public static void spawn(Vec3 center, int actorEntityId, int targetEntityId, int durationTicks) {
        ACTIVE.removeIf(stage -> targetEntityId >= 0
                && matchesStage(stage.actorEntityId, stage.targetEntityId, actorEntityId, targetEntityId, false));
        if (ACTIVE.size() >= MAX_INSTANCES) {
            ACTIVE.remove(0);
        }
        int seed = (int) (System.nanoTime() ^ (targetEntityId * 2654435761L) ^ (actorEntityId * 1597334677L));
        FinaleStage stage = new FinaleStage(center, actorEntityId, targetEntityId, durationTicks, seed);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null) {
            stage.updateTargetCenter(mc.level, 1.0F);
        }
        ACTIVE.add(stage);
        RINGS.add(new StageRing(stage.center, targetEntityId, 0.35F, 3.65F * stage.entityScale,
                0.24F, -0.18F, 138, 92, 255, 0.85F, 0.085F, 9));
        RINGS.add(new StageRing(stage.center, targetEntityId, 0.25F, 2.75F * stage.entityScale,
                -0.28F, 0.22F, 118, 232, 255, 0.70F, 0.050F, 7));
        PlaybookFinaleFeedback.triggerUnfurl(stage.center);
    }

    public static void flipMask(int targetEntityId, int slotIndex, int styleOrdinal, int rgbColor) {
        flipMask(-1, targetEntityId, slotIndex, styleOrdinal, rgbColor);
    }

    public static void flipMask(int actorEntityId, int targetEntityId, int slotIndex, int styleOrdinal, int rgbColor) {
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            FinaleStage stage = ACTIVE.get(i);
            if (matchesStage(stage.actorEntityId, stage.targetEntityId, actorEntityId, targetEntityId, true)) {
                stage.triggerFlip(slotIndex, styleOrdinal, rgbColor);
                PlaybookFinaleFeedback.triggerMaskFlip(stage.center);
                return;
            }
        }
    }

    public static void retractEarly(int targetEntityId, int remainTicks) {
        retractEarly(-1, targetEntityId, remainTicks);
    }

    public static void retractEarly(int actorEntityId, int targetEntityId, int remainTicks) {
        for (FinaleStage stage : ACTIVE) {
            if (matchesStage(stage.actorEntityId, stage.targetEntityId, actorEntityId, targetEntityId, false)) {
                stage.triggerEarlyRetract(remainTicks);
            }
        }
    }

    static boolean matchesStage(int stageActorId, int stageTargetId,
                                int actorEntityId, int targetEntityId,
                                boolean allowWildcardTarget) {
        boolean targetMatches = stageTargetId == targetEntityId || (allowWildcardTarget && targetEntityId < 0);
        if (!targetMatches) {
            return false;
        }
        if (actorEntityId < 0 || stageActorId < 0) {
            return true;
        }
        return stageActorId == actorEntityId;
    }

    public static void clear() {
        ACTIVE.clear();
        RINGS.clear();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.isPaused()) {
            return;
        }
        Iterator<FinaleStage> it = ACTIVE.iterator();
        while (it.hasNext()) {
            FinaleStage stage = it.next();
            stage.age++;
            for (MaskSlot slot : stage.slots) {
                if (slot.flipAge >= 0.0F && slot.flipAge < FLIP_TICKS) {
                    slot.flipAge += 1.0F;
                }
            }
            int flipped = stage.flippedCount();
            if (!stage.retractAnticipationFired && stage.age >= stage.retractStartTick()) {
                stage.retractAnticipationFired = true;
                if (flipped > 0) {
                    PlaybookFinaleFeedback.triggerRetractAnticipation(stage.center, flipped);
                    RINGS.add(new StageRing(stage.center, stage.targetEntityId,
                            3.30F * stage.entityScale, 0.28F,
                            0.18F, 0.20F, 148, 108, 255, 0.72F, 0.060F, 9));
                }
            }
            if (!stage.retractSnapFired && stage.age >= stage.totalTicks - 1) {
                stage.retractSnapFired = true;
                if (flipped > 0) {
                    PlaybookFinaleFeedback.triggerRetractSnap(stage.center, flipped);
                    RINGS.add(new StageRing(stage.center, stage.targetEntityId,
                            0.22F, 2.55F * stage.entityScale,
                            -0.20F, 0.16F, 255, 214, 118, 0.88F, 0.075F, 7));
                    RINGS.add(new StageRing(stage.center, stage.targetEntityId,
                            0.18F, 1.85F * stage.entityScale,
                            0.30F, -0.22F, 160, 116, 255, 0.70F, 0.045F, 6));
                }
            }
            if (stage.age >= stage.totalTicks) {
                it.remove();
            }
        }
        Iterator<StageRing> ringIt = RINGS.iterator();
        while (ringIt.hasNext()) {
            StageRing ring = ringIt.next();
            ring.age++;
            if (ring.age >= ring.maxTicks) {
                ringIt.remove();
            }
        }
    }

    public static boolean isEmpty() {
        return ACTIVE.isEmpty() && RINGS.isEmpty();
    }

    public static float stageRadiusFactor(float ageTicks, float totalTicks, float unfurlDelay, boolean flipped) {
        if (totalTicks <= 1.0F) {
            return 0.0F;
        }
        float localAge = ageTicks - unfurlDelay;
        if (localAge <= 0.0F) {
            return 0.0F;
        }
        float retractStart = Math.max(UNFURL_DURATION_TICKS, totalTicks - RETRACT_TICKS);
        if (ageTicks >= retractStart) {
            float u = Mth.clamp((ageTicks - retractStart) / Math.max(1.0F, totalTicks - retractStart), 0.0F, 1.0F);
            if (!flipped) {
                return 1.0F;
            }
            if (u < 0.25F) {
                float p = u / 0.25F;
                return 1.0F + 0.06F * Mth.sin(p * Mth.HALF_PI);
            }
            float p = (u - 0.25F) / 0.75F;
            float easeIn = p * p * p;
            return Math.max(0.0F, 1.06F * (1.0F - easeIn));
        }
        if (localAge < UNFURL_DURATION_TICKS) {
            float u = localAge / UNFURL_DURATION_TICKS;
            float easeOut = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
            return Mth.lerp(easeOut, 0.08F, 1.0F);
        }
        return 1.0F;
    }

    public static float threadPulseFraction(float ageTicks, int seed, float retractProgress) {
        float phase = Math.floorMod(seed * 31, 101) / 101.0F;
        if (retractProgress >= 0.0F) {
            return 1.0F - Mth.clamp((retractProgress + phase * 0.12F) / 0.85F, 0.0F, 1.0F);
        }
        float cycle = ageTicks * 0.052F + phase;
        return 1.0F - (cycle - (float) Math.floor(cycle));
    }

    public static void render(PoseStack poseStack, Camera camera, float partialTick) {
        if (isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }

        Vec3 camPos = camera.getPosition();
        CAM_LEFT.set(1.0F, 0.0F, 0.0F).rotate(camera.rotation());
        CAM_UP.set(0.0F, 1.0F, 0.0F).rotate(camera.rotation());

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();

        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();

        try {
            for (FinaleStage stage : ACTIVE) {
                stage.updateTargetCenter(level, partialTick);
                if (stage.center.distanceToSqr(camPos) > MAX_RENDER_DIST_SQ) {
                    continue;
                }
                renderStage(mat, tess, buf, camPos, stage, partialTick);
            }
            if (!RINGS.isEmpty()) {
                renderRings(mat, tess, buf, level, camPos, partialTick);
            }
        } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    private static void renderStage(Matrix4f mat, Tesselator tess, BufferBuilder buf,
                                    Vec3 camPos, FinaleStage stage, float partialTick) {
        float ageF = stage.age + partialTick;
        float retractStart = Math.max(UNFURL_DURATION_TICKS, stage.totalTicks - RETRACT_TICKS);
        float retractProg = ageF >= retractStart
                ? Mth.clamp((ageF - retractStart) / Math.max(1.0F, stage.totalTicks - retractStart), 0.0F, 1.0F)
                : -1.0F;
        Vec3 coreRel = stage.center.subtract(camPos);

        int visibleCount = sampleSlots(stage, camPos, ageF, partialTick, retractProg);
        if (visibleCount <= 0) {
            return;
        }

        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < visibleCount; i++) {
            emitSingleSilkThread(buf, mat, coreRel, SAMPLE_POOL[i]);
        }
        tess.end();

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < visibleCount; i++) {
            MaskSample s = SAMPLE_POOL[i];
            emitThreadPulses(buf, mat, coreRel, s, ageF, retractProg);
            if (s.unfurlFlash > 0.02F) {
                emitUnfurlTipFlare(buf, mat, coreRel, s);
            }
            if (s.retractWake > 0.02F) {
                emitRetractWake(buf, mat, coreRel, s);
            }
            if (s.flipBurst > 0.02F) {
                emitFlipCrossFlash(buf, mat, s);
            }
        }
        tess.end();

        System.arraycopy(SAMPLE_POOL, 0, SORT_BUFFER, 0, visibleCount);
        Arrays.sort(SORT_BUFFER, 0, visibleCount, Comparator.comparingDouble(s -> -s.camDistSq));

        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, MASKS_TEXTURE);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < visibleCount; i++) {
            if (SORT_BUFFER[i].auraStrength > 0.02F) {
                emitMaskQuad(buf, mat, SORT_BUFFER[i], true);
            }
        }
        tess.end();

        RenderSystem.defaultBlendFunc();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < visibleCount; i++) {
            emitMaskQuad(buf, mat, SORT_BUFFER[i], false);
        }
        tess.end();
    }

    private static int sampleSlots(FinaleStage stage, Vec3 camPos, float ageF, float partialTick, float retractProg) {
        int count = 0;
        for (MaskSlot slot : stage.slots) {
            boolean flipped = slot.styleOrdinal >= 0 && slot.styleOrdinal < CombatStyle.VALUES.length;
            float localAge = ageF - slot.unfurlDelay;
            if (localAge <= 0.0F) {
                continue;
            }
            float rFactor = stageRadiusFactor(ageF, stage.totalTicks, slot.unfurlDelay, flipped);
            if (rFactor <= 0.015F) {
                continue;
            }

            float angle = slot.baseAngle + ageF * slot.orbitSpeed;
            float radialBreath = 1.0F + 0.022F * Mth.sin(ageF * 0.036F + slot.driftPhase);
            float radius = slot.orbitRadius * stage.entityScale * rFactor * (retractProg >= 0.0F ? 1.0F : radialBreath);
            float tiltWave = Mth.sin(angle + slot.driftPhase) * slot.orbitTilt;
            float bob = Mth.sin(ageF * 0.032F + slot.driftPhase) * 0.11F;
            float yUnfurl = localAge < UNFURL_DURATION_TICKS
                    ? (1.0F - (1.0F - localAge / UNFURL_DURATION_TICKS) * (1.0F - localAge / UNFURL_DURATION_TICKS))
                    : 1.0F;
            float yPull = (retractProg >= 0.25F && flipped)
                    ? Math.max(0.0F, 1.0F - (float) Math.pow((retractProg - 0.25F) / 0.75F, 2.6D))
                    : 1.0F;
            float blankSink = (retractProg >= 0.0F && !flipped) ? -0.18F * retractProg : 0.0F;
            float yOff = ((slot.baseY + tiltWave) * stage.entityScale + bob) * yUnfurl * yPull + blankSink;

            Vec3 worldPos = stage.center.add(Mth.cos(angle) * radius, yOff, Mth.sin(angle) * radius);
            Vec3 relPos = worldPos.subtract(camPos);
            float camDistSq = (float) relPos.lengthSqr();
            if (camDistSq < 0.25F) {
                continue;
            }

            float baseSize = slot.baseSize * (0.86F + 0.14F * stage.entityScale);
            float size = baseSize;
            float alpha = 1.0F;

            if (localAge < UNFURL_DURATION_TICKS) {
                float u = localAge / UNFURL_DURATION_TICKS;
                float ease = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
                size = baseSize * Mth.lerp(ease, 0.26F, 1.0F);
                alpha = Mth.clamp(u * 1.5F, 0.0F, 1.0F);
            } else if (retractProg >= 0.0F) {
                if (flipped) {
                    if (retractProg > 0.55F) {
                        float u = (retractProg - 0.55F) / 0.45F;
                        size = baseSize * Mth.lerp(u * u, 1.0F, 0.18F);
                        alpha = 1.0F - u * u * u;
                    }
                } else {
                    alpha = Math.max(0.0F, 1.0F - retractProg * 1.45F);
                }
            }

            if (camDistSq < 1.2F) {
                alpha *= Mth.clamp((Mth.sqrt(camDistSq) - 0.5F) / 0.6F, 0.0F, 1.0F);
            }
            if (alpha <= 0.02F) {
                continue;
            }

            int spriteCol = flipped ? slot.styleOrdinal : BLANK_MASK_COL;
            float scaleX = 1.0F;
            float flipBurst = 0.0F;
            float auraStrength = flipped ? 0.36F : 0.08F;

            if (slot.flipAge >= 0.0F && slot.flipAge < FLIP_TICKS) {
                float ft = Mth.clamp((slot.flipAge + partialTick) / FLIP_TICKS, 0.0F, 1.0F);
                size *= 1.0F + 0.34F * Mth.sin(ft * Mth.PI);
                if (ft < 0.5F) {
                    spriteCol = BLANK_MASK_COL;
                    scaleX = Math.max(0.05F, Mth.cos(ft * Mth.PI));
                } else {
                    spriteCol = slot.styleOrdinal;
                    float u = (ft - 0.5F) * 2.0F;
                    float overshoot = 1.0F + 0.12F * Mth.sin(u * Mth.PI) * (1.0F - u);
                    scaleX = Math.max(0.05F, Mth.sin(u * Mth.HALF_PI) * overshoot);
                }
                if (ft > 0.35F) {
                    float bt = (ft - 0.35F) / 0.65F;
                    flipBurst = Mth.sin(bt * Mth.PI);
                    auraStrength = Math.max(auraStrength, 0.36F + 0.50F * flipBurst);
                }
            }

            if (retractProg >= 0.0F && flipped) {
                auraStrength = Math.max(auraStrength, 0.36F + 0.42F * retractProg);
            }

            MaskSample sample = SAMPLE_POOL[count++];
            sample.spriteCol = spriteCol;
            sample.colorRgb = flipped ? slot.colorRgb : 0xDCD6EC;
            sample.flipped = flipped;
            sample.relPos = relPos;
            sample.size = size;
            sample.scaleX = scaleX;
            sample.roll = slot.baseRoll + Mth.sin(ageF * 0.028F + slot.driftPhase) * 0.065F;
            sample.alpha = alpha;
            sample.threadFade = alpha * Mth.clamp(rFactor * 2.0F, 0.0F, 1.0F);
            sample.unfurlFlash = localAge < UNFURL_DURATION_TICKS
                    ? (1.0F - localAge / UNFURL_DURATION_TICKS) * alpha
                    : 0.0F;
            sample.retractWake = (retractProg >= 0.25F && flipped)
                    ? Mth.sin(((retractProg - 0.25F) / 0.75F) * Mth.PI) * alpha
                    : 0.0F;
            sample.auraStrength = auraStrength;
            sample.flipBurst = flipBurst;
            sample.camDistSq = camDistSq;
            sample.seed = slot.seed;
        }
        return count;
    }

    private static void emitSingleSilkThread(BufferBuilder buf, Matrix4f mat, Vec3 coreRel, MaskSample sample) {
        Vec3 dir = sample.relPos.subtract(coreRel);
        if (dir.lengthSqr() < 0.04D) {
            return;
        }
        int alpha = clampAlpha((sample.flipped ? 220.0F : 180.0F) * sample.threadFade);
        emitStraightRibbon(buf, mat, coreRel, sample.relPos, 0.0062F, 102, 60, 198, alpha, alpha);
    }

    private static void emitThreadPulses(BufferBuilder buf, Matrix4f mat, Vec3 coreRel,
                                         MaskSample sample, float ageF, float retractProg) {
        Vec3 dir = sample.relPos.subtract(coreRel);
        double dist = dir.length();
        if (dist < 0.20D) {
            return;
        }
        float effectiveRetract = sample.flipped ? retractProg : -1.0F;
        double tailLen = Math.min(0.16D, 0.85D / dist);

        int sr = (sample.colorRgb >> 16) & 0xFF;
        int sg = (sample.colorRgb >> 8) & 0xFF;
        int sb = sample.colorRgb & 0xFF;
        int haloR = sample.flipped ? (sr * 6 + 95 * 4) / 10 : 95;
        int haloG = sample.flipped ? (sg * 6 + 220 * 4) / 10 : 220;
        int haloB = sample.flipped ? (sb * 6 + 255 * 4) / 10 : 255;

        float frac = threadPulseFraction(ageF, sample.seed, effectiveRetract);
        if (frac <= 0.01F) {
            return;
        }
        Vec3 head = coreRel.add(dir.scale(frac));
        if (head.lengthSqr() < 0.36D) {
            return;
        }
        float fade = sample.threadFade;
        if (head.lengthSqr() < 1.96D) {
            fade *= Mth.clamp((float) ((head.length() - 0.6D) / 0.8D), 0.0F, 1.0F);
        }
        Vec3 tail = coreRel.add(dir.scale(Math.min(1.0D, frac + tailLen)));

        emitStraightRibbon(buf, mat, head, tail, 0.0095F, haloR, haloG, haloB,
                clampAlpha(76.0F * fade), 0);
        emitStraightRibbon(buf, mat, head, tail, 0.0038F, 224, 246, 255,
                clampAlpha(215.0F * fade), 0);
    }

    private static void emitUnfurlTipFlare(BufferBuilder buf, Matrix4f mat, Vec3 coreRel, MaskSample sample) {
        Vec3 dir = sample.relPos.subtract(coreRel);
        double dist = dir.length();
        if (dist < 0.20D) {
            return;
        }
        Vec3 tail = coreRel.add(dir.scale(Math.max(0.0D, 1.0D - Math.min(0.42D, 1.15D / dist))));
        float f = sample.unfurlFlash;
        emitStraightRibbon(buf, mat, sample.relPos, tail, 0.020F, 150, 128, 255, clampAlpha(135.0F * f), 0);
        emitStraightRibbon(buf, mat, sample.relPos, tail, 0.007F, 224, 246, 255, clampAlpha(220.0F * f), 0);
    }

    private static void emitRetractWake(BufferBuilder buf, Matrix4f mat, Vec3 coreRel, MaskSample sample) {
        Vec3 dir = sample.relPos.subtract(coreRel);
        double dist = dir.length();
        if (dist < 0.15D) {
            return;
        }
        int r = (sample.colorRgb >> 16) & 0xFF;
        int g = (sample.colorRgb >> 8) & 0xFF;
        int b = sample.colorRgb & 0xFF;
        double wakeScale = 1.0D + Math.min(0.55D, 1.35D / dist);
        Vec3 wakeTail = coreRel.add(dir.scale(wakeScale));
        float w = sample.retractWake;
        emitStraightRibbon(buf, mat, sample.relPos, wakeTail, 0.032F, r, g, b, clampAlpha(155.0F * w), 0);
        emitStraightRibbon(buf, mat, sample.relPos, wakeTail, 0.011F, 255, 248, 232, clampAlpha(215.0F * w), 0);
    }

    private static void renderRings(Matrix4f mat, Tesselator tess, BufferBuilder buf,
                                    ClientLevel level, Vec3 camPos, float partialTick) {
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (StageRing ring : RINGS) {
            ring.updateCenter(level, partialTick);
            if (ring.center.distanceToSqr(camPos) > MAX_RENDER_DIST_SQ) {
                continue;
            }
            float p = Mth.clamp((ring.age + partialTick) / ring.maxTicks, 0.0F, 1.0F);
            boolean shrinking = ring.endRadius < ring.startRadius;
            float eased = shrinking ? (p * p) : (1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p));
            float radius = Mth.lerp(eased, ring.startRadius, ring.endRadius);
            float fade = shrinking
                    ? Mth.sin(p * Mth.PI) * ring.peakAlpha
                    : (1.0F - p) * (1.0F - p) * ring.peakAlpha;
            if (fade <= 0.02F || radius <= 0.05F) {
                continue;
            }
            emitTiltedRing(buf, mat, ring.center.subtract(camPos), radius, ring.thickness * (0.65F + 0.35F * (1.0F - p)),
                    ring.tiltX, ring.tiltZ, ring.r, ring.g, ring.b, clampAlpha(255.0F * fade));
        }
        tess.end();
    }

    private static void emitTiltedRing(BufferBuilder buf, Matrix4f mat, Vec3 center, float radius, float halfWidth,
                                       float tiltX, float tiltZ, int r, int g, int b, int alpha) {
        if (alpha <= 2) {
            return;
        }
        int segs = 36;
        float rIn = Math.max(0.02F, radius - halfWidth);
        float rOut = radius + halfWidth;
        float cx = Mth.cos(tiltX);
        float sx = Mth.sin(tiltX);
        float cz = Mth.cos(tiltZ);
        float sz = Mth.sin(tiltZ);

        for (int i = 0; i < segs; i++) {
            float a0 = (i / (float) segs) * Mth.TWO_PI;
            float a1 = ((i + 1) / (float) segs) * Mth.TWO_PI;
            Vec3 p0In = ringPoint(center, a0, rIn, cx, sx, cz, sz);
            Vec3 p0Mid = ringPoint(center, a0, radius, cx, sx, cz, sz);
            Vec3 p0Out = ringPoint(center, a0, rOut, cx, sx, cz, sz);
            Vec3 p1In = ringPoint(center, a1, rIn, cx, sx, cz, sz);
            Vec3 p1Mid = ringPoint(center, a1, radius, cx, sx, cz, sz);
            Vec3 p1Out = ringPoint(center, a1, rOut, cx, sx, cz, sz);

            buf.vertex(mat, (float) p0In.x, (float) p0In.y, (float) p0In.z).color(r, g, b, 0).endVertex();
            buf.vertex(mat, (float) p0Mid.x, (float) p0Mid.y, (float) p0Mid.z).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, (float) p1Mid.x, (float) p1Mid.y, (float) p1Mid.z).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, (float) p1In.x, (float) p1In.y, (float) p1In.z).color(r, g, b, 0).endVertex();

            buf.vertex(mat, (float) p0Mid.x, (float) p0Mid.y, (float) p0Mid.z).color(r, g, b, alpha).endVertex();
            buf.vertex(mat, (float) p0Out.x, (float) p0Out.y, (float) p0Out.z).color(r, g, b, 0).endVertex();
            buf.vertex(mat, (float) p1Out.x, (float) p1Out.y, (float) p1Out.z).color(r, g, b, 0).endVertex();
            buf.vertex(mat, (float) p1Mid.x, (float) p1Mid.y, (float) p1Mid.z).color(r, g, b, alpha).endVertex();
        }
    }

    private static Vec3 ringPoint(Vec3 center, float angle, float radius,
                                  float cosX, float sinX, float cosZ, float sinZ) {
        double lx = Mth.cos(angle) * radius;
        double lz = Mth.sin(angle) * radius;
        double y1 = -lz * sinX;
        double z1 = lz * cosX;
        double x2 = lx * cosZ - y1 * sinZ;
        double y2 = lx * sinZ + y1 * cosZ;
        return new Vec3(center.x + x2, center.y + y2, center.z + z1);
    }

    private static void emitFlipCrossFlash(BufferBuilder buf, Matrix4f mat, MaskSample sample) {
        int r = (sample.colorRgb >> 16) & 0xFF;
        int g = (sample.colorRgb >> 8) & 0xFF;
        int b = sample.colorRgb & 0xFF;
        float bInt = sample.flipBurst * sample.alpha;
        float len = sample.size * (0.85F + 0.65F * sample.flipBurst);
        float w = sample.size * 0.10F;

        Vec3 left = new Vec3(CAM_LEFT.x, CAM_LEFT.y, CAM_LEFT.z);
        Vec3 up = new Vec3(CAM_UP.x, CAM_UP.y, CAM_UP.z);

        emitStarRay(buf, mat, sample.relPos, left, up, len, w * 1.4F, r, g, b, clampAlpha(150.0F * bInt));
        emitStarRay(buf, mat, sample.relPos, left, up, len * 0.70F, w * 0.55F, 255, 252, 240, clampAlpha(230.0F * bInt));
        emitStarRay(buf, mat, sample.relPos, up, left, len * 0.85F, w * 1.3F, r, g, b, clampAlpha(140.0F * bInt));
        emitStarRay(buf, mat, sample.relPos, up, left, len * 0.62F, w * 0.50F, 255, 252, 240, clampAlpha(220.0F * bInt));
    }

    private static void emitStarRay(BufferBuilder buf, Matrix4f mat, Vec3 center,
                                    Vec3 axis, Vec3 perp, float halfLen, float halfWidth,
                                    int r, int g, int b, int alpha) {
        if (alpha <= 2) {
            return;
        }
        Vec3 tipPos = center.add(axis.scale(halfLen));
        Vec3 tipNeg = center.subtract(axis.scale(halfLen));
        Vec3 sidePos = center.add(perp.scale(halfWidth));
        Vec3 sideNeg = center.subtract(perp.scale(halfWidth));

        buf.vertex(mat, (float) center.x, (float) center.y, (float) center.z).color(r, g, b, alpha).endVertex();
        buf.vertex(mat, (float) sidePos.x, (float) sidePos.y, (float) sidePos.z).color(r, g, b, 0).endVertex();
        buf.vertex(mat, (float) tipPos.x, (float) tipPos.y, (float) tipPos.z).color(r, g, b, 0).endVertex();
        buf.vertex(mat, (float) sideNeg.x, (float) sideNeg.y, (float) sideNeg.z).color(r, g, b, 0).endVertex();

        buf.vertex(mat, (float) center.x, (float) center.y, (float) center.z).color(r, g, b, alpha).endVertex();
        buf.vertex(mat, (float) sideNeg.x, (float) sideNeg.y, (float) sideNeg.z).color(r, g, b, 0).endVertex();
        buf.vertex(mat, (float) tipNeg.x, (float) tipNeg.y, (float) tipNeg.z).color(r, g, b, 0).endVertex();
        buf.vertex(mat, (float) sidePos.x, (float) sidePos.y, (float) sidePos.z).color(r, g, b, 0).endVertex();
    }

    private static void emitStraightRibbon(BufferBuilder buf, Matrix4f mat, Vec3 p0, Vec3 p1,
                                           float halfWidth, int r, int g, int b, int a0, int a1) {
        if (a0 <= 1 && a1 <= 1) {
            return;
        }
        Vec3 dir = p1.subtract(p0);
        if (dir.lengthSqr() < 1.0E-6D) {
            return;
        }
        Vec3 mid = p0.add(p1).scale(0.5D);
        Vec3 side = dir.cross(mid);
        if (side.lengthSqr() < 1.0E-6D) {
            side = dir.cross(new Vec3(0.0D, 1.0D, 0.0D));
        }
        if (side.lengthSqr() < 1.0E-6D) {
            side = new Vec3(1.0D, 0.0D, 0.0D);
        } else {
            side = side.normalize();
        }
        Vec3 w = side.scale(halfWidth);

        buf.vertex(mat, (float) (p0.x - w.x), (float) (p0.y - w.y), (float) (p0.z - w.z)).color(r, g, b, a0).endVertex();
        buf.vertex(mat, (float) (p0.x + w.x), (float) (p0.y + w.y), (float) (p0.z + w.z)).color(r, g, b, a0).endVertex();
        buf.vertex(mat, (float) (p1.x + w.x), (float) (p1.y + w.y), (float) (p1.z + w.z)).color(r, g, b, a1).endVertex();
        buf.vertex(mat, (float) (p1.x - w.x), (float) (p1.y - w.y), (float) (p1.z - w.z)).color(r, g, b, a1).endVertex();
    }

    private static void emitMaskQuad(BufferBuilder buf, Matrix4f mat, MaskSample sample, boolean auraPass) {
        float halfW = sample.size * (auraPass ? 0.58F : 0.50F) * sample.scaleX;
        float halfH = sample.size * (auraPass ? 0.58F : 0.50F);

        float cosR = Mth.cos(sample.roll);
        float sinR = Mth.sin(sample.roll);
        float rx = (CAM_LEFT.x * cosR + CAM_UP.x * sinR) * halfW;
        float ry = (CAM_LEFT.y * cosR + CAM_UP.y * sinR) * halfW;
        float rz = (CAM_LEFT.z * cosR + CAM_UP.z * sinR) * halfW;
        float ux = (CAM_UP.x * cosR - CAM_LEFT.x * sinR) * halfH;
        float uy = (CAM_UP.y * cosR - CAM_LEFT.y * sinR) * halfH;
        float uz = (CAM_UP.z * cosR - CAM_LEFT.z * sinR) * halfH;

        float cx = (float) sample.relPos.x;
        float cy = (float) sample.relPos.y;
        float cz = (float) sample.relPos.z;

        int col = Mth.clamp(sample.spriteCol, 0, BLANK_MASK_COL);
        float u0 = (col * LARGE_MASK_PX) / TEX_W;
        float u1 = ((col + 1) * LARGE_MASK_PX) / TEX_W;
        float v0 = 0.0F;
        float v1 = LARGE_MASK_PX / TEX_H;

        int r, g, b, a;
        if (auraPass) {
            r = (sample.colorRgb >> 16) & 0xFF;
            g = (sample.colorRgb >> 8) & 0xFF;
            b = sample.colorRgb & 0xFF;
            a = clampAlpha(175.0F * sample.auraStrength * sample.alpha);
        } else {
            r = 255;
            g = 255;
            b = 255;
            a = clampAlpha(255.0F * sample.alpha);
        }

        buf.vertex(mat, cx - rx + ux, cy - ry + uy, cz - rz + uz).uv(u0, v0).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx - rx - ux, cy - ry - uy, cz - rz - uz).uv(u0, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx - ux, cy + ry - uy, cz + rz - uz).uv(u1, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, cx + rx + ux, cy + ry + uy, cz + rz + uz).uv(u1, v0).color(r, g, b, a).endVertex();
    }

    private static int clampAlpha(float alpha) {
        return Mth.clamp(Math.round(alpha), 0, 255);
    }
}
