package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.network.BookburnerFxPacket;
import com.luckgoose.goosecurios.network.BookburnerSyncPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 焚书者的舌钉客户端状态同步与世界空间视觉特效渲染器（无 HUD）
 */
public final class BookburnerClientDisplay {

    private static final int MAX_RINGS = 18;
    private static final List<BlastRing> BLAST_RINGS = new ArrayList<>();

    private BookburnerClientDisplay() {
    }

    public static void acceptSync(BookburnerSyncPacket packet) {
        BookburnerState.setClientLocalEquipped(packet.equipped());
        BookburnerState.setClientSyncedParams(packet.params());
    }

    public static void acceptFx(BookburnerFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !GooseClientConfig.bookburnerVfxEnabled()) {
            return;
        }
        Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
        switch (packet.kind()) {
            case COOLDOWN_BORROW -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                BLAST_RINGS.add(new BlastRing(pos, 0.35F, 2.05F, 11, 255, 48, 56));
            }
            case POINT_BLANK_DETONATION -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                float maxR = Mth.clamp(2.2F + packet.intensity() * 0.85F, 2.0F, 3.8F);
                BLAST_RINGS.add(new BlastRing(pos, 0.30F, maxR, 11, 255, 128, 42));
            }
            case SPELL_FIZZLE -> {
                if (BLAST_RINGS.size() >= MAX_RINGS) {
                    BLAST_RINGS.remove(0);
                }
                BLAST_RINGS.add(new BlastRing(pos, 0.85F, 0.12F, 8, 130, 145, 175));
            }
        }
    }

    public static void clear() {
        BookburnerState.setClientLocalEquipped(false);
        BLAST_RINGS.clear();
    }

    public static void tick() {
        if (BLAST_RINGS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) {
            return;
        }
        Iterator<BlastRing> it = BLAST_RINGS.iterator();
        while (it.hasNext()) {
            BlastRing ring = it.next();
            ring.age++;
            if (ring.age >= ring.maxAge) {
                it.remove();
            }
        }
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BLAST_RINGS.isEmpty()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        try {
            Matrix4f matrix = poseStack.last().pose();

            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);

            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (BlastRing ring : BLAST_RINGS) {
                ring.render(matrix, buf, camPos, partialTick);
            }
            tess.end();
        } finally {
            if (buf.building()) {
                try {
                    buf.discard();
                } catch (Exception ignored) {
                }
            }
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            poseStack.popPose();
        }
    }

    private static final class BlastRing {
        private static final int SEGMENTS = 24;
        private final Vec3 center;
        private final float startRadius;
        private final float endRadius;
        private final int maxAge;
        private final int r, g, b;
        private int age;

        private BlastRing(Vec3 center, float startRadius, float endRadius, int maxAge, int r, int g, int b) {
            this.center = center;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.maxAge = maxAge;
            this.r = r;
            this.g = g;
            this.b = b;
        }

        private void render(Matrix4f matrix, BufferBuilder buf, Vec3 camPos, float partialTick) {
            float t = Mth.clamp((age + partialTick) / maxAge, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = Mth.lerp(ease, startRadius, endRadius);
            float width = Math.max(0.06F, 0.24F * (1.0F - t));
            int alpha = Mth.clamp(Math.round(215.0F * (1.0F - t)), 0, 255);
            if (alpha <= 2) {
                return;
            }

            float cx = (float) (center.x - camPos.x);
            float cy = (float) (center.y - camPos.y);
            float cz = (float) (center.z - camPos.z);
            float rIn = Math.max(0.02F, radius - width);
            float rOut = radius + width;

            final float step = Mth.TWO_PI / SEGMENTS;
            float c0 = 1.0F;
            float s0 = 0.0F;
            int outerAlpha = alpha / 3;
            for (int i = 0; i < SEGMENTS; i++) {
                float a1 = step * (i + 1);
                float c1 = Mth.cos(a1);
                float s1 = Mth.sin(a1);

                buf.vertex(matrix, cx + c0 * rIn, cy, cz + s0 * rIn).color(255, 240, 220, alpha).endVertex();
                buf.vertex(matrix, cx + c0 * rOut, cy, cz + s0 * rOut).color(r, g, b, outerAlpha).endVertex();
                buf.vertex(matrix, cx + c1 * rOut, cy, cz + s1 * rOut).color(r, g, b, outerAlpha).endVertex();
                buf.vertex(matrix, cx + c1 * rIn, cy, cz + s1 * rIn).color(255, 240, 220, alpha).endVertex();

                c0 = c1;
                s0 = s1;
            }
        }
    }
}
