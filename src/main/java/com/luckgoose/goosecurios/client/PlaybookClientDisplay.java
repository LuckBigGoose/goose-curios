package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * 倦怠剧场的千面戏谱客户端 HUD（仿《焚书者的舌钉》单根 82×6 复合分格条 + 极简阶位百分比）与聚光波纹渲染器
 */
public final class PlaybookClientDisplay {

    private static final int MAX_RINGS = 16;

    private static boolean equipped;
    private static PlaybookState.Tier tier = PlaybookState.Tier.NONE;
    private static int currentStyleOrdinal = -1;
    private static int litCount;
    private static int packedLitStyles;
    private static int finaleRequiredStyles = 4;
    private static int sameStyleActs;
    private static int graceActs = 2;
    private static int patienceTicks;
    private static int maxPatienceTicks = 48;
    private static int encoreTicks;
    private static int maxEncoreTicks = 120;
    private static float currentMultiplier = 1.0F;

    private static float smoothedHudY = -1.0F;
    private static final List<SpotlightRing> RINGS = new ArrayList<>();

    private static final class SpotlightRing {
        final Vec3 center;
        final float startRadius;
        final float endRadius;
        final int maxTicks;
        final int r;
        final int g;
        final int b;
        int age;

        SpotlightRing(Vec3 center, float startRadius, float endRadius, int maxTicks, int r, int g, int b) {
            this.center = center;
            this.startRadius = startRadius;
            this.endRadius = endRadius;
            this.maxTicks = maxTicks;
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    private PlaybookClientDisplay() {
    }

    public static void acceptSync(PlaybookSyncPacket packet) {
        equipped = packet.equipped();
        PlaybookState.Tier[] tiers = PlaybookState.Tier.VALUES;
        tier = tiers[Mth.clamp(packet.tierOrdinal(), 0, tiers.length - 1)];
        currentStyleOrdinal = packet.currentStyleOrdinal();
        litCount = Math.max(0, packet.litCount());
        packedLitStyles = packet.packedLitStyles();
        finaleRequiredStyles = Mth.clamp(packet.finaleRequiredStyles(), 2, 6);
        sameStyleActs = Math.max(0, packet.sameStyleActs());
        graceActs = Math.max(1, packet.graceActs());
        patienceTicks = Math.max(0, packet.patienceTicks());
        maxPatienceTicks = Math.max(1, packet.maxPatienceTicks());
        encoreTicks = Math.max(0, packet.encoreTicks());
        maxEncoreTicks = Math.max(1, packet.maxEncoreTicks());
        currentMultiplier = packet.currentMultiplier();
    }

    public static void acceptFx(PlaybookFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !GooseClientConfig.PLAYBOOK_VFX_ENABLED.get()) {
            return;
        }
        Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
        int rgb = packet.rgbColor() & 0xFFFFFF;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        switch (packet.kind()) {
            case VARIATION_SPARK -> addRing(new SpotlightRing(pos, 0.20F, 1.35F, 8, r, g, b));
            case SPOTLIGHT_ECHO -> {
                addRing(new SpotlightRing(pos, 0.25F, 1.75F, 10, 255, 232, 145));
                addRing(new SpotlightRing(pos.add(0.0D, 0.06D, 0.0D), 0.16F, 1.20F, 9, r, g, b));
            }
            case GRAND_FINALE -> {
                addRing(new SpotlightRing(pos, 0.35F, 3.10F, 15, 255, 220, 100));
                addRing(new SpotlightRing(pos.add(0.0D, 0.08D, 0.0D), 0.22F, 2.20F, 13, 194, 102, 255));
            }
            case FATIGUE_BUZZ -> addRing(new SpotlightRing(pos, 0.45F, 1.15F, 8, 175, 48, 48));
        }
    }

    private static void addRing(SpotlightRing ring) {
        if (RINGS.size() >= MAX_RINGS) {
            RINGS.remove(0);
        }
        RINGS.add(ring);
    }

    public static void clear() {
        equipped = false;
        tier = PlaybookState.Tier.NONE;
        currentStyleOrdinal = -1;
        litCount = 0;
        packedLitStyles = 0;
        sameStyleActs = 0;
        patienceTicks = 0;
        encoreTicks = 0;
        currentMultiplier = 1.0F;
        smoothedHudY = -1.0F;
        RINGS.clear();
    }

    public static void tick() {
        if (patienceTicks > 0) {
            patienceTicks--;
        }
        if (encoreTicks > 0) {
            encoreTicks--;
        }
        Iterator<SpotlightRing> it = RINGS.iterator();
        while (it.hasNext()) {
            SpotlightRing ring = it.next();
            ring.age++;
            if (ring.age >= ring.maxTicks) {
                it.remove();
            }
        }
    }

    public static boolean isClientEquipped() {
        return equipped;
    }

    public static void addTooltip(ItemTooltipEvent event) {
        if (!equipped || !ModItems.THOUSAND_MASKS_PLAYBOOK.isPresent()) {
            return;
        }
        if (!event.getItemStack().is(ModItems.THOUSAND_MASKS_PLAYBOOK.get())) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Component.empty());
        appendLiveStatusTooltip(tooltip);
    }

    public static void appendLiveStatusTooltip(List<Component> tooltip) {
        if (!equipped) {
            return;
        }
        String tierStr = tier == PlaybookState.Tier.NONE ? "-" : tier.label();
        ChatFormatting tierFmt = formattingForTier(tier);
        String multStr = String.format(Locale.ROOT, "×%.2f", currentMultiplier);
        ChatFormatting multFmt = currentMultiplier < 0.999F ? ChatFormatting.RED
                : (currentMultiplier > 1.001F ? ChatFormatting.GOLD : ChatFormatting.GRAY);

        tooltip.add(Component.translatable("tooltip.goose_curios.playbook.live_status",
                Component.literal(tierStr).withStyle(tierFmt),
                Component.literal(litCount + " / " + finaleRequiredStyles).withStyle(ChatFormatting.AQUA),
                Component.literal(multStr).withStyle(multFmt)));

        if (litCount > 0) {
            MutableComponent masksLine = Component.translatable("tooltip.goose_curios.playbook.live_masks");
            for (int i = 0; i < litCount; i++) {
                CombatStyle st = CombatStyle.byOrdinal(PlaybookSyncPacket.unpackLitStyleOrdinal(packedLitStyles, i));
                if (st != null) {
                    if (i > 0) {
                        masksLine.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    masksLine.append(Component.translatable(st.translationKey())
                            .withStyle(style -> style.withColor(st.colorRgb())));
                }
            }
            tooltip.add(masksLine);
        }
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped) {
            smoothedHudY = -1.0F;
            return;
        }
        if (!GooseClientConfig.PLAYBOOK_HUD_ENABLED.get()) {
            smoothedHudY = -1.0F;
            return;
        }

        boolean encore = tier == PlaybookState.Tier.SSS && encoreTicks > 0;
        if (currentStyleOrdinal < 0 && tier == PlaybookState.Tier.NONE && !encore) {
            smoothedHudY = -1.0F;
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();

        boolean fatigued = !encore && sameStyleActs > graceActs;
        boolean graceWarning = !encore && !fatigued && sameStyleActs == graceActs && patienceTicks > 0;

        // 构建底部极简阶位与百分比文案（起手 +0% 不显示文字；倦怠仅显示红色 -XX%；增益显示 SS · +70%）
        String bonusText = null;
        int textCol = 0xFFFFC875;
        long deltaPct = Math.round((currentMultiplier - 1.0F) * 100.0F);
        if (fatigued || deltaPct < 0L) {
            bonusText = deltaPct + "%";
            textCol = 0xFFFF6E63;
        } else if (tier != PlaybookState.Tier.NONE && deltaPct > 0L) {
            bonusText = tier.label() + " · +" + deltaPct + "%";
            textCol = switch (tier) {
                case B, A -> 0xFFFFC875;
                case S -> 0xFFFFDB70;
                case SS -> 0xFFF2A6FF;
                case SSS -> 0xFFFFE680;
                default -> 0xFFFFC875;
            };
        }

        int barW = 82;
        int barH = 6;
        int totalHudHeight = bonusText != null ? (barH + 10) : (barH + 1);
        int preferredY = height / 2 + 16 + GooseClientConfig.PLAYBOOK_HUD_Y_OFFSET.get();
        int allocatedY = CrosshairHudLayout.allocate(preferredY, totalHudHeight);

        if (smoothedHudY < 0.0F || Math.abs(allocatedY - smoothedHudY) > 48.0F) {
            smoothedHudY = allocatedY;
        } else {
            smoothedHudY = Mth.lerp(0.45F, smoothedHudY, allocatedY);
        }

        int curY = Math.round(smoothedHudY);
        int x = width / 2 - barW / 2;
        int innerX = x + 1;
        int innerY = curY + 1;
        int innerW = barW - 2;
        int innerH = barH - 2;

        // 外框与底板（仿焚书者舌钉危险红框 / 熔金框 / 常态深暗框）
        int borderCol = fatigued ? 0xDDFF4D38
                : (encore ? 0xEEFFE066 : (graceWarning ? 0xCCEB9438 : 0x992D2238));
        g.fill(x - 1, curY - 1, x + barW + 1, curY + barH + 1, borderCol);
        g.fill(x, curY, x + barW, curY + barH, 0xCC0E0914);

        // 1. 底层：固定等宽离散剧目格（不随倒计时缩短，清晰展示已点亮几幕及流派色彩）
        int slots = Mth.clamp(finaleRequiredStyles, 2, 6);
        int gap = 1;
        int totalGap = gap * (slots - 1);
        int segW = Math.max(2, (innerW - totalGap) / slots);

        for (int i = 0; i < slots; i++) {
            int sx = innerX + i * (segW + gap);
            int sr = (i == slots - 1) ? (innerX + innerW) : Math.min(innerX + innerW, sx + segW);
            g.fill(sx, innerY, sr, innerY + innerH, 0x66261B30);

            int styleOrd = (i < litCount) ? PlaybookSyncPacket.unpackLitStyleOrdinal(packedLitStyles, i) : -1;
            CombatStyle litStyle = CombatStyle.byOrdinal(styleOrd);
            if (litStyle != null) {
                if (fatigued) {
                    int fillCol = (styleOrd == currentStyleOrdinal) ? 0xFFE6352B : 0xAA8C2626;
                    g.fill(sx, innerY, sr, innerY + innerH, fillCol);
                } else {
                    int fillCol = 0xFF000000 | (litStyle.colorRgb() & 0xFFFFFF);
                    g.fill(sx, innerY, sr, innerY + innerH, fillCol);
                    if (styleOrd == currentStyleOrdinal && !encore) {
                        g.fill(sx, innerY, sr, innerY + 1, 0xEEFFFFFF);
                    }
                }
            }
        }

        // 2. 透明遮盖层 A：常态/宽限期下的同流派耐看度余量（左亮右暗帷幕 + 1px 游标线，复刻焚书者技法）
        if (!encore && !fatigued && patienceTicks > 0) {
            float ratio = Mth.clamp((patienceTicks - partialTick) / (float) maxPatienceTicks, 0.0F, 1.0F);
            int timeW = Mth.clamp(Math.round(innerW * ratio), 0, innerW);
            if (timeW > 0) {
                int activeVeil = graceWarning ? 0x34FFB870 : 0x2CFFEAB3;
                g.fill(innerX, innerY, innerX + timeW, innerY + innerH, activeVeil);
            }
            if (timeW < innerW) {
                g.fill(innerX + timeW, innerY, innerX + innerW, innerY + innerH, 0x7A07040B);
            }
            if (timeW > 0 && timeW < innerW) {
                int cursorCol = graceWarning ? 0xD0FFA64D : 0xB8FFE094;
                g.fill(innerX + timeW - 1, innerY, innerX + timeW, innerY + innerH, cursorCol);
            }
        }

        // 3. 透明遮盖层 B：SSS 返场独奏熔金辉光遮罩（随 6 秒返场倒计时平滑收缩）
        if (encore) {
            float encoreRatio = Mth.clamp((encoreTicks - partialTick) / (float) maxEncoreTicks, 0.0F, 1.0F);
            int goldW = Mth.clamp(Math.round(innerW * encoreRatio), 0, innerW);
            if (goldW > 0) {
                g.fill(innerX, innerY, innerX + goldW, innerY + innerH, 0x5EFFE259);
                g.fill(innerX, innerY, innerX + goldW, innerY + 1, 0xC8FFF6AD);
                if (goldW < innerW) {
                    g.fill(innerX + goldW - 1, innerY, innerX + goldW, innerY + innerH, 0xDDFFE670);
                }
            }
            if (goldW < innerW) {
                g.fill(innerX + goldW, innerY, innerX + innerW, innerY + innerH, 0x7807040B);
            }
        }

        // 4. 底部 0.80F 极简阶位与百分比文字
        if (bonusText != null) {
            PoseStack pose = g.pose();
            pose.pushPose();
            float scale = 0.80F;
            int tw = Math.round(mc.font.width(bonusText) * scale);
            pose.translate(width / 2.0F - tw / 2.0F, curY + barH + 3, 0.0F);
            pose.scale(scale, scale, 1.0F);
            g.drawString(mc.font, bonusText, 0, 0, textCol, true);
            pose.popPose();
        }
    }

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || RINGS.isEmpty()) {
            return;
        }
        if (!GooseClientConfig.PLAYBOOK_VFX_ENABLED.get()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        float partialTick = event.getPartialTick();
        PoseStack poseStack = event.getPoseStack();

        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        for (SpotlightRing ring : RINGS) {
            float t = Mth.clamp((ring.age + partialTick) / (float) ring.maxTicks, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t);
            float radius = Mth.lerp(ease, ring.startRadius, ring.endRadius);
            float thickness = Mth.lerp(t, 0.14F, 0.04F);
            int alpha = Mth.clamp((int) ((1.0F - t) * 195.0F), 0, 255);
            if (alpha <= 2) {
                continue;
            }

            poseStack.pushPose();
            poseStack.translate(ring.center.x - camPos.x, ring.center.y - camPos.y, ring.center.z - camPos.z);
            Matrix4f mat = poseStack.last().pose();

            int segments = 24;
            float rIn = Math.max(0.02F, radius - thickness);
            for (int i = 0; i < segments; i++) {
                float a0 = (float) (i * Math.PI * 2.0D / segments);
                float a1 = (float) ((i + 1) * Math.PI * 2.0D / segments);
                float c0 = Mth.cos(a0);
                float s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1);
                float s1 = Mth.sin(a1);

                buffer.vertex(mat, c0 * rIn, 0.0F, s0 * rIn).color(ring.r, ring.g, ring.b, alpha).endVertex();
                buffer.vertex(mat, c0 * radius, 0.0F, s0 * radius).color(ring.r, ring.g, ring.b, alpha).endVertex();
                buffer.vertex(mat, c1 * radius, 0.0F, s1 * radius).color(ring.r, ring.g, ring.b, alpha).endVertex();
                buffer.vertex(mat, c1 * rIn, 0.0F, s1 * rIn).color(ring.r, ring.g, ring.b, alpha).endVertex();
            }
            poseStack.popPose();
        }

        tesselator.end();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static ChatFormatting formattingForTier(PlaybookState.Tier t) {
        return switch (t) {
            case NONE -> ChatFormatting.DARK_GRAY;
            case B -> ChatFormatting.GREEN;
            case A -> ChatFormatting.AQUA;
            case S -> ChatFormatting.YELLOW;
            case SS -> ChatFormatting.LIGHT_PURPLE;
            case SSS -> ChatFormatting.GOLD;
        };
    }
}
