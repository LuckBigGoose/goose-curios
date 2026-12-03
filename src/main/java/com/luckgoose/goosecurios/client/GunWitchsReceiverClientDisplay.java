package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.receiver.ReceiverHooks;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.network.ReceiverFxPacket;
import com.luckgoose.goosecurios.network.ReceiverSyncPacket;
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
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 枪巫的机匣客户端准星双轨状态条（上轨枪系充能/节拍，下轨越冷膛温与红温刻度）及轻量化波纹渲染器
 */
public final class GunWitchsReceiverClientDisplay {

    private static final int MAX_RINGS = 16;

    private static boolean equipped;
    private static int gunCategoryOrdinal = -1;
    private static boolean validOffhandFocus;
    private static boolean matchingStaff;
    private static float primaryRatio;
    private static boolean activeOrReady;
    private static int markStacks;
    private static float breechHeatRatio;
    private static boolean inRedline;
    private static boolean beamChanneling;
    private static int spellColorRgb = 0x62E6D8;
    private static int meltdownTicks;
    private static int maxMeltdownTicks = 60;

    private static int edgePulseTicks;
    private static int edgePulseColor = 0xD92020;
    private static final int EDGE_PULSE_MAX = 8;
    private static final List<ArcaneWaveRing> RINGS = new ArrayList<>();

    private GunWitchsReceiverClientDisplay() {
    }

    public static void acceptSync(ReceiverSyncPacket packet) {
        equipped = packet.equipped();
        gunCategoryOrdinal = packet.gunCategoryOrdinal();
        validOffhandFocus = packet.validOffhandFocus();
        matchingStaff = packet.matchingStaff();
        primaryRatio = Mth.clamp(packet.primaryRatio(), 0.0F, 1.0F);
        activeOrReady = packet.activeOrReady();
        markStacks = Math.max(0, packet.markOrFocusStacks());
        breechHeatRatio = Mth.clamp(packet.breechHeatRatio(), 0.0F, 1.0F);
        inRedline = packet.inRedline();
        beamChanneling = packet.beamChanneling();
        spellColorRgb = packet.spellColorRgb() & 0xFFFFFF;
        meltdownTicks = Math.max(0, packet.meltdownTicks());
        maxMeltdownTicks = Math.max(1, packet.maxMeltdownTicks());

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && equipped && beamChanneling) {
            ReceiverHooks.setClientBeamChannelPlayer(mc.player.getUUID());
        } else {
            ReceiverHooks.setClientBeamChannelPlayer(null);
        }
        ReceiverHooks.setClientTracerRgb((equipped && validOffhandFocus && meltdownTicks <= 0) ? spellColorRgb : -1);
    }

    public static void acceptFx(ReceiverFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (packet.kind() == ReceiverFxPacket.Kind.FAST_RELOAD_SNAP) {
            if (ModList.get().isLoaded("tacz")) {
                TaczClientCompat.snapReloadAnimation(mc.player);
            }
            return;
        }
        if (!GooseClientConfig.RECEIVER_VFX_ENABLED.get()) {
            return;
        }

        Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
        int rgb = packet.rgbColor() & 0xFFFFFF;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        switch (packet.kind()) {
            case SPELL_IMPACT -> addRing(new ArcaneWaveRing(pos, 0.22F, Math.max(1.2F, packet.radius()), 9, r, g, b));
            case GRAND_OVERLOAD_IMPACT -> {
                float outer = Math.max(2.2F, packet.radius());
                addRing(new ArcaneWaveRing(pos, 0.30F, outer, 13, 255, 222, 102));
                addRing(new ArcaneWaveRing(pos.add(0.0D, 0.05D, 0.0D), 0.18F, outer * 0.74F, 11, r, g, b));
            }
            case OVERDRAW_PULSE -> {
                edgePulseTicks = EDGE_PULSE_MAX;
                edgePulseColor = 0xC81922;
            }
            case BACKFIRE_JAM -> {
                addRing(new ArcaneWaveRing(pos, 0.20F, Math.max(1.5F, packet.radius()), 12, 255, 62, 46));
                if (mc.player.position().distanceToSqr(pos) <= 9.0D) {
                    edgePulseTicks = EDGE_PULSE_MAX;
                    edgePulseColor = 0xE03224;
                }
            }
            default -> {
            }
        }
    }

    private static void addRing(ArcaneWaveRing ring) {
        if (RINGS.size() >= MAX_RINGS) {
            RINGS.remove(0);
        }
        RINGS.add(ring);
    }

    public static void clear() {
        equipped = false;
        gunCategoryOrdinal = -1;
        validOffhandFocus = false;
        matchingStaff = false;
        primaryRatio = 0.0F;
        activeOrReady = false;
        markStacks = 0;
        breechHeatRatio = 0.0F;
        inRedline = false;
        beamChanneling = false;
        meltdownTicks = 0;
        edgePulseTicks = 0;
        RINGS.clear();
        ReceiverHooks.setClientBeamChannelPlayer(null);
        ReceiverHooks.setClientTracerRgb(-1);
    }

    public static void tick() {
        if (meltdownTicks > 0) {
            meltdownTicks--;
        }
        if (edgePulseTicks > 0) {
            edgePulseTicks--;
        }
        Iterator<ArcaneWaveRing> it = RINGS.iterator();
        while (it.hasNext()) {
            ArcaneWaveRing ring = it.next();
            ring.age++;
            if (ring.age >= ring.maxAge) {
                it.remove();
            }
        }
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        if (edgePulseTicks > 0 && GooseClientConfig.RECEIVER_VFX_ENABLED.get()) {
            renderScreenEdgePulse(g, width, height, event.getPartialTick());
        }

        if (!GooseClientConfig.RECEIVER_HUD_ENABLED.get()) {
            return;
        }

        int barW = 84;
        int x = width / 2 - barW / 2;
        int preferredY = height / 2 + 16;
        int innerX = x + 1;
        int innerW = barW - 2;

        // 炸膛融毁锁枪警示条
        if (meltdownTicks > 0) {
            int barH = 7;
            int y = CrosshairHudLayout.allocate(preferredY, barH + 1);
            g.fill(x - 1, y - 1, x + barW + 1, y + barH + 1, 0xEEFF3B2E);
            g.fill(x, y, x + barW, y + barH, 0xDD140507);
            int fillW = Mth.clamp(Math.round(innerW * ((float) meltdownTicks / maxMeltdownTicks)), 0, innerW);
            if (fillW > 0) {
                g.fill(innerX, y + 1, innerX + fillW, y + barH - 1, 0xFFE6392E);
                g.fill(innerX, y + 1, innerX + fillW, y + 2, 0xCCFF9E8A);
            }
            return;
        }

        boolean holdingGun = ModList.get().isLoaded("tacz") && TaczClientCompat.mainhandHoldGun(mc.player);
        if (!holdingGun || (!validOffhandFocus && breechHeatRatio <= 0.01F)) {
            return;
        }
        if (primaryRatio <= 0.005F && !activeOrReady && markStacks <= 0 && breechHeatRatio <= 0.01F) {
            return;
        }

        boolean showHeat = breechHeatRatio > 0.01F;
        int barH = showHeat ? 9 : 6;
        int y = CrosshairHudLayout.allocate(preferredY, barH + 1);
        int borderCol = inRedline
                ? 0xEEFF5E3A
                : (activeOrReady
                        ? (matchingStaff ? 0xEEFFE066 : 0xCC98F5EA)
                        : (matchingStaff ? 0xAA9E7B2F : 0x9924303C));
        g.fill(x - 1, y - 1, x + barW + 1, y + barH + 1, borderCol);
        g.fill(x, y, x + barW, y + barH, 0xCC0B1016);

        // 上轨（4px）：枪系充能 / 快拔就绪 / 弹痕节拍
        int topY = y + 1;
        int topH = 4;
        int fillW = primaryRatio > 0.005F
                ? Mth.clamp(Math.round(innerW * primaryRatio), 2, innerW)
                : (activeOrReady ? innerW : 0);
        if (fillW > 0) {
            int fillCol = 0xFF000000 | brightenColor(spellColorRgb, activeOrReady ? 1.18F : 0.95F);
            int topRim = activeOrReady ? 0xEEFFF6C0 : (0xBB000000 | brightenColor(spellColorRgb, 1.32F));
            g.fill(innerX, topY, innerX + fillW, topY + topH, fillCol);
            g.fill(innerX, topY, innerX + fillW, topY + 1, topRim);
        }
        if (markStacks > 0) {
            float stackFrac = Mth.clamp(markStacks / 10.0F, 0.12F, 1.0F);
            int mW = Mth.clamp(Math.round(innerW * stackFrac), 2, innerW);
            g.fill(innerX, topY, innerX + mW, topY + topH, 0x45FFD052);
        }

        // 下轨（2px）：越冷膛温进度条 + 60% 红温狂热分界刻度线
        if (showHeat) {
            int heatY = y + 6;
            int heatW = Mth.clamp(Math.round(innerW * breechHeatRatio), 1, innerW);
            int heatCol = inRedline ? 0xFFFF4D2E : 0xFFFFAE38;
            g.fill(innerX, heatY, innerX + heatW, heatY + 2, heatCol);
            int redlineX = innerX + Math.round(innerW * 0.60F);
            g.fill(redlineX, heatY - 1, redlineX + 1, heatY + 2, 0xCCFFFFFF);
        }
    }

    private static int brightenColor(int rgb, float factor) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static void renderScreenEdgePulse(GuiGraphics g, int width, int height, float partialTick) {
        float ratio = Mth.clamp((edgePulseTicks - partialTick) / EDGE_PULSE_MAX, 0.0F, 1.0F);
        int alpha = Mth.clamp(Math.round(ratio * ratio * 95.0F), 0, 120);
        if (alpha <= 2) {
            return;
        }
        int rgb = edgePulseColor & 0xFFFFFF;
        int solid = (alpha << 24) | rgb;
        int band = Math.max(16, Math.round(height * 0.15F));
        g.fillGradient(0, 0, width, band, solid, rgb);
        g.fillGradient(0, height - band, width, height, rgb, solid);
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
        for (ArcaneWaveRing ring : RINGS) {
            ring.render(matrix, buf, camPos, partialTick);
        }
        tess.end();

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        poseStack.popPose();
    }

    private static final class ArcaneWaveRing {
        private static final int SEGMENTS = 24;
        private final Vec3 center;
        private final float startRadius;
        private final float endRadius;
        private final int maxAge;
        private final int r, g, b;
        private int age;

        private ArcaneWaveRing(Vec3 center, float startRadius, float endRadius, int maxAge, int r, int g, int b) {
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
            float width = Math.max(0.05F, 0.20F * (1.0F - t));
            int alpha = Mth.clamp(Math.round(200.0F * (1.0F - t)), 0, 255);
            if (alpha <= 2) {
                return;
            }

            float cx = (float) (center.x - camPos.x);
            float cy = (float) (center.y + 0.05D - camPos.y);
            float cz = (float) (center.z - camPos.z);
            float rIn = Math.max(0.02F, radius - width);
            float rOut = radius + width;

            for (int i = 0; i < SEGMENTS; i++) {
                float a0 = Mth.TWO_PI * i / SEGMENTS;
                float a1 = Mth.TWO_PI * (i + 1) / SEGMENTS;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                buf.vertex(matrix, cx + c0 * rIn, cy, cz + s0 * rIn).color(245, 248, 255, alpha).endVertex();
                buf.vertex(matrix, cx + c0 * rOut, cy, cz + s0 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rOut, cy, cz + s1 * rOut).color(r, g, b, alpha / 3).endVertex();
                buf.vertex(matrix, cx + c1 * rIn, cy, cz + s1 * rIn).color(245, 248, 255, alpha).endVertex();
            }
        }
    }
}
