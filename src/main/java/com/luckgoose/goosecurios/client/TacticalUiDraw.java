package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 共享战术 UI 与 HUD 绘制/插值原语（统一跨界面与跨 HUD 的重复颜色、渐变、缩放文字与卡片边框逻辑）。
 */
final class TacticalUiDraw {

    private TacticalUiDraw() {
    }

    static float easeOutCubic(float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv;
    }

    static float approach(float current, float target, float factor, float epsilon) {
        float next = current + (target - current) * factor;
        return Math.abs(target - next) <= epsilon ? target : next;
    }

    static int withAlpha(int rgbOrArgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
    }

    static int lerpColor(int a, int b, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * c) << 24)
                | ((int) (ar + (br - ar) * c) << 16)
                | ((int) (ag + (bg - ag) * c) << 8)
                | (int) (ab + (bb - ab) * c);
    }

    static int scaleRgb(int rgb, float factor) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    static void fillHorizontalGradient(GuiGraphics graphics, int x, int y, int width, int height,
                                       int leftArgb, int rightArgb) {
        if (width <= 0 || height <= 0) {
            return;
        }
        org.joml.Matrix4f pose = graphics.pose().last().pose();
        int aL = (leftArgb >>> 24) & 0xFF, rL = (leftArgb >>> 16) & 0xFF, gL = (leftArgb >>> 8) & 0xFF, bL = leftArgb & 0xFF;
        int aR = (rightArgb >>> 24) & 0xFF, rR = (rightArgb >>> 16) & 0xFF, gR = (rightArgb >>> 8) & 0xFF, bR = rightArgb & 0xFF;
        com.mojang.blaze3d.vertex.VertexConsumer vc = graphics.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        vc.vertex(pose, x, y, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x, y + height, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x + width, y + height, 0.0F).color(rR, gR, bR, aR).endVertex();
        vc.vertex(pose, x + width, y, 0.0F).color(rR, gR, bR, aR).endVertex();
    }

    static void fillHorizontalGradient(GuiGraphics graphics, int x, int y, int width, int height,
                                       int startColor, int endColor, int segments) {
        fillHorizontalGradient(graphics, x, y, width, height, startColor, endColor);
    }

    static void drawOutline(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    static void drawCardFrame(GuiGraphics graphics, int x, int y, int w, int h, boolean accentTopLeft,
                              int bgTop, int bgBottom, int border, int bevel, int accent) {
        graphics.fillGradient(x, y, x + w, y + h, bgTop, bgBottom);
        drawOutline(graphics, x, y, w, h, border);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0x18FFFFFF);
        if (accentTopLeft) {
            graphics.fill(x, y, x + Math.min(28, w), y + 1, accent);
            graphics.fill(x, y, x + 1, y + Math.min(18, h), accent);
        }
        graphics.fill(x + w - 7, y + h - 1, x + w, y + h, bevel);
        graphics.fill(x + w - 1, y + h - 7, x + w, y + h, bevel);
    }

    static void drawAccentBadge(GuiGraphics graphics, Font font, int ox, int oy, String text,
                                int accent, int accentText) {
        int w = scaledWidth(font, text, 0.72F) + 10;
        graphics.fill(ox, oy, ox + w, oy + 11, accent);
        drawScaledString(graphics, font, text, ox + 5, oy + 3, accentText, 0.72F);
    }

    static void drawDotGlyph(GuiGraphics graphics, int x, int y, int[] cells, int color, int emptyColor) {
        for (int i = 0; i < 9; i++) {
            int gx = x + (i % 3) * 3;
            int gy = y + (i / 3) * 3;
            graphics.fill(gx, gy, gx + 2, gy + 2, cells[i] != 0 ? color : emptyColor);
        }
    }

    static void drawFitted(GuiGraphics graphics, Font font, Component text, int x, int y, int maxWidth, int color) {
        if (maxWidth <= 0) {
            return;
        }
        String raw = text.getString();
        if (font.width(raw) <= maxWidth) {
            graphics.drawString(font, text, x, y, color, false);
            return;
        }
        String ellipsis = "...";
        int cut = Math.max(0, maxWidth - font.width(ellipsis));
        graphics.drawString(font, font.plainSubstrByWidth(raw, cut) + ellipsis, x, y, color, false);
    }

    static int scaledWidth(Font font, String text, float scale) {
        return Math.round(font.width(text) * scale);
    }

    static void drawScaledString(GuiGraphics graphics, Font font, String text, int x, int y, int color, float scale) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }

    static void drawScaledFitted(GuiGraphics graphics, Font font, String text, int x, int y,
                                 int maxWidth, int color, float scale) {
        if (maxWidth <= 0 || text == null || text.isEmpty()) {
            return;
        }
        int unscaledMax = Math.max(1, (int) (maxWidth / scale));
        String fitted = text;
        if (font.width(text) > unscaledMax) {
            String ellipsis = "...";
            int cut = Math.max(0, unscaledMax - font.width(ellipsis));
            fitted = font.plainSubstrByWidth(text, cut) + ellipsis;
        }
        drawScaledString(graphics, font, fitted, x, y, color, scale);
    }
}
