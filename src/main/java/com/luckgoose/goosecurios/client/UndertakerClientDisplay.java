package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.malum.MalumCompat;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.network.UndertakerFxPacket;
import com.luckgoose.goosecurios.network.UndertakerSyncPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 葬仪师的提灯客户端极简 HUD（单根送葬奏鸣层数条 + 持续时间半透明遮盖）与魂阵爆破波纹渲染器
 */
public final class UndertakerClientDisplay {

    private static final int MAX_RINGS = 28;

    private static boolean equipped;
    private static int cadenceStacks;
    private static int maxCadenceStacks = 8;
    private static int cadenceTicks;
    private static int maxCadenceTicks = 160;
    private static float attackSpeedBonus;
    private static float armorPenetration;

    private static final List<SoulRing> RINGS = new ArrayList<>();

    private UndertakerClientDisplay() {
    }

    public static void acceptSync(UndertakerSyncPacket packet) {
        equipped = packet.equipped();
        cadenceStacks = Math.max(0, packet.cadenceStacks());
        maxCadenceStacks = Math.max(1, packet.maxCadenceStacks());
        cadenceTicks = Math.max(0, packet.cadenceTicks());
        maxCadenceTicks = Math.max(1, packet.maxCadenceTicks());
        attackSpeedBonus = Math.max(0.0F, packet.attackSpeedBonus());
        armorPenetration = Math.max(0.0F, packet.armorPenetration());
    }

    public static void acceptFx(UndertakerFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        // 原版精魂 2 格吸附轨迹同步不受自定义光环特效开关限制
        if (packet.kind() == UndertakerFxPacket.Kind.SPIRIT_ATTRACT) {
            MalumCompat.activateClientNativeAttract(mc.level, packet.spiritEntityId(), packet.ownerEntityId());
            return;
        }

        if (!GooseClientConfig.UNDERTAKER_VFX_ENABLED.get()) {
            return;
        }
        Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
        int rgb = packet.rgbColor();
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        switch (packet.kind()) {
            case SPIRIT_DETONATE -> {
                float outerR = Mth.clamp(packet.radiusOrIntensity() * 0.62F, 2.4F, 4.9F);
                pushRing(new SoulRing(pos.add(0.0D, 0.12D, 0.0D), 0.32F, outerR, 12, r, g, b));
                int r2 = Math.min(255, r + 45);
                int g2 = Math.min(255, g + 45);
                int b2 = Math.min(255, b + 45);
                pushRing(new SoulRing(pos.add(0.0D, 0.24D, 0.0D), 0.22F, outerR * 0.68F, 9, r2, g2, b2));
            }
            case HOST_DEVOUR -> pushRing(new SoulRing(pos, 1.95F, 0.20F, 11, 245, 38, 56));
            default -> {
            }
        }
    }

    private static void pushRing(SoulRing ring) {
        if (RINGS.size() >= MAX_RINGS) {
            RINGS.remove(0);
        }
        RINGS.add(ring);
    }

    public static void clear() {
        equipped = false;
        cadenceStacks = 0;
        cadenceTicks = 0;
        attackSpeedBonus = 0.0F;
        armorPenetration = 0.0F;
        RINGS.clear();
    }

    public static void tick() {
        if (cadenceTicks > 0) {
            cadenceTicks--;
            if (cadenceTicks <= 0) {
                cadenceStacks = 0;
            }
        }
        Iterator<SoulRing> ringIt = RINGS.iterator();
        while (ringIt.hasNext()) {
            SoulRing ring = ringIt.next();
            ring.age++;
            if (ring.age >= ring.maxAge) {
                ringIt.remove();
            }
        }
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped || !GooseClientConfig.UNDERTAKER_HUD_ENABLED.get()) {
            return;
        }
        if (cadenceStacks <= 0 || cadenceTicks <= 0) {
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        long spdPct = Math.round(attackSpeedBonus * 100.0D);
        long penPct = Math.round(armorPenetration * 100.0D);
        boolean hasText = spdPct > 0 || penPct > 0;

        int barW = 82;
        int barH = 6;
        int x = width / 2 - barW / 2;
        int curY = CrosshairHudLayout.allocate(height / 2 + 28, hasText ? (barH + 10) : (barH + 1));
        int innerX = x + 1;
        int innerY = curY + 1;
        int innerW = barW - 2;
        int innerH = barH - 2;

        boolean fullStacks = cadenceStacks >= maxCadenceStacks;
        int borderCol = fullStacks ? 0xDDDF78FF : 0xAA4A245E;
        g.fill(x - 1, curY - 1, x + barW + 1, curY + barH + 1, borderCol);
        g.fill(x, curY, x + barW, curY + barH, 0xCC0D0714);

        // 底层：离散送葬奏鸣层数格
        int gap = 1;
        int totalGap = gap * (maxCadenceStacks - 1);
        int segW = Math.max(2, (innerW - totalGap) / maxCadenceStacks);
        for (int i = 0; i < maxCadenceStacks; i++) {
            int sx = innerX + i * (segW + gap);
            int sr = (i == maxCadenceStacks - 1) ? (innerX + innerW) : Math.min(innerX + innerW, sx + segW);
            g.fill(sx, innerY, sr, innerY + innerH, 0x66251636);
            if (i < cadenceStacks) {
                float progress = maxCadenceStacks <= 1 ? 1.0F : (float) i / (maxCadenceStacks - 1);
                int fillCol = sampleMalumGradient(progress);
                g.fill(sx, innerY, sr, innerY + innerH, fillCol);
            }
        }

        // 同条半透明时间遮盖层
        float timeRatio = Mth.clamp((float) cadenceTicks / maxCadenceTicks, 0.0F, 1.0F);
        int timeW = Mth.clamp(Math.round(innerW * timeRatio), 0, innerW);
        if (timeW > 0) {
            g.fill(innerX, innerY, innerX + timeW, innerY + innerH, 0x30F4C6FF);
        }
        if (timeW < innerW) {
            g.fill(innerX + timeW, innerY, innerX + innerW, innerY + innerH, 0x8406030A);
        }
        if (timeW > 0 && timeW < innerW) {
            g.fill(innerX + timeW - 1, innerY, innerX + timeW, innerY + innerH, 0xC0F5B8FF);
        }

        if (hasText) {
            String bonusText = "+" + spdPct + "%  ·  " + penPct + "%";
            PoseStack pose = g.pose();
            pose.pushPose();
            float scale = 0.78F;
            int tw = Math.round(mc.font.width(bonusText) * scale);
            pose.translate(width / 2.0F - tw / 2.0F, curY + barH + 3, 0.0F);
            pose.scale(scale, scale, 1.0F);
            int textCol = fullStacks ? 0xFFF2A6FF : 0xFFD9B3FF;
            g.drawString(mc.font, bonusText, 0, 0, textCol, true);
            pose.popPose();
        }
    }

    private static int sampleMalumGradient(float t) {
        int r, g, b;
        if (t < 0.5F) {
            float u = t * 2.0F;
            r = Math.round(Mth.lerp(u, 168.0F, 245.0F));
            g = Math.round(Mth.lerp(u, 62.0F, 108.0F));
            b = Math.round(Mth.lerp(u, 245.0F, 198.0F));
        } else {
            float u = (t - 0.5F) * 2.0F;
            r = Math.round(Mth.lerp(u, 245.0F, 82.0F));
            g = Math.round(Mth.lerp(u, 108.0F, 228.0F));
            b = Math.round(Mth.lerp(u, 198.0F, 255.0F));
        }
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || RINGS.isEmpty()) {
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
        Matrix4f matrix = poseStack.last().pose();

        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (SoulRing ring : RINGS) {
            ring.render(matrix, buf, camPos, partialTick);
        }
        tess.end();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }

    private static final class SoulRing {
        private static final int SEGMENTS = 24;
        private final Vec3 center;
        private final float startRadius;
        private final float endRadius;
        private final int maxAge;
        private final int r, g, b;
        private int age;

        private SoulRing(Vec3 center, float startRadius, float endRadius, int maxAge, int r, int g, int b) {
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
            float halfW = Math.max(0.05F, 0.22F * (1.0F - t));
            int alpha = Mth.clamp(Math.round(210.0F * (1.0F - t)), 0, 255);
            if (alpha <= 2) {
                return;
            }
            float cx = (float) (center.x - camPos.x);
            float cy = (float) (center.y - camPos.y);
            float cz = (float) (center.z - camPos.z);
            float rIn = Math.max(0.02F, radius - halfW);
            float rOut = radius + halfW;

            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = Mth.TWO_PI * i / SEGMENTS;
                float a1 = Mth.TWO_PI * (i + 1) / SEGMENTS;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                buf.vertex(matrix, cx + c0 * rIn, cy, cz + s0 * rIn).color(255, 240, 255, alpha).endVertex();
                buf.vertex(matrix, cx + c0 * rOut, cy, cz + s0 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rOut, cy, cz + s1 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rIn, cy, cz + s1 * rIn).color(255, 240, 255, alpha).endVertex();
            }
        }
    }
}
