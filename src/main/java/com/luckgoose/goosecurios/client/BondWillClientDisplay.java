package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.init.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * 邦德的意志客户端显示管理器
 * 
 * <p>管理客户端UI渲染和状态显示
 * 
 * <p>核心功能：
 * <ul>
 *   <li>状态管理：保存服务端同步的数据</li>
 *   <li>UI渲染：蓄力进度条、状态图标</li>
 *   <li>特效控制：根据设置控制特效开关</li>
 * </ul>
 * 
 * <p>颜色渐变：橙色→金色（4级渐变）
 * 
 * @author luckgoose
 */
public class BondWillClientDisplay {
    /** 进度条颜色数组：从深橙到金色的渐变 */
    private static final int[] PROGRESS_COLORS = {
            0xCC7A4A08,
            0xCCD18A16,
            0xCCE8C15A,
            0xCCFFB02E
    };
    
    /** 满蓄力颜色 */
    private static final int PROGRESS_FULL_COLOR = 0xFFFFE680;

    /** 蓄力进度 */
    private static float progress;
    
    /** 伤害加成 */
    private static float bonus;
    
    /** 最大加成 */
    private static float maxBonus;
    
    /** 是否隐身 */
    private static boolean active;
    private static boolean equipped;
    private static int cooldownTicks;
    private static boolean timeStopActive;
    private static float timeStopCountdownProgress;
    private static final ItemStack SETTINGS = new ItemStack(ModItems.BOND_WILL.get());

    // 缓存布尔开关与格式化字符串，避免 144FPS 逐帧读 NBT 与 String.format
    private static int cachedSettingsMask = -1;
    private static boolean cachedShotSound = true;
    private static boolean cachedShotEffect = true;
    private static boolean cachedTimeStopDesat = true;
    private static boolean cachedTimeStopDistort = true;
    private static boolean cachedHitboxDisplay = false;
    private static int cachedBonusBits = Integer.MIN_VALUE;
    private static int cachedMaxBonusBits = Integer.MIN_VALUE;
    private static String cachedBonusText = "0.00% / 0.00%";
    private static int cachedCooldownSec = -1;
    private static String cachedCooldownText = "";
    private static final Component READY_COMPONENT = Component.translatable("hud.goose_curios.bond_will.ready");

    public static void set(float value, float valueBonus, float valueMaxBonus, boolean valueActive) {
        set(value, valueBonus, valueMaxBonus, valueActive, valueActive, 0);
    }

    public static void set(float value, float valueBonus, float valueMaxBonus, boolean valueActive, boolean valueEquipped, int valueCooldownTicks) {
        set(value, valueBonus, valueMaxBonus, valueActive, valueEquipped, valueCooldownTicks, false, 0.0F, BondWillSettings.DEFAULT_MASK);
    }

    public static void set(float value, float valueBonus, float valueMaxBonus, boolean valueActive, boolean valueEquipped, int valueCooldownTicks, boolean valueTimeStopActive, float valueTimeStopCountdownProgress, CompoundTag settings) {
        set(value, valueBonus, valueMaxBonus, valueActive, valueEquipped, valueCooldownTicks,
                valueTimeStopActive, valueTimeStopCountdownProgress, BondWillSettings.maskOf(settings));
    }

    public static void set(float value, float valueBonus, float valueMaxBonus, boolean valueActive, boolean valueEquipped, int valueCooldownTicks, boolean valueTimeStopActive, float valueTimeStopCountdownProgress, int settingsMask) {
        progress = Math.max(0.0F, Math.min(1.0F, value));
        bonus = Math.max(0.0F, valueBonus);
        maxBonus = Math.max(0.0F, valueMaxBonus);
        active = valueActive;
        equipped = valueEquipped;
        cooldownTicks = Math.max(0, valueCooldownTicks);
        timeStopActive = valueTimeStopActive && equipped && active;
        timeStopCountdownProgress = Math.max(0.0F, Math.min(1.0F, valueTimeStopCountdownProgress));

        int masked = settingsMask & BondWillSettings.VALID_MASK;
        if (masked != cachedSettingsMask) {
            cachedSettingsMask = masked;
            cachedTimeStopDesat = BondWillSettings.isTimeStopDesaturationEnabled(masked);
            cachedTimeStopDistort = BondWillSettings.isTimeStopDistortionEnabled(masked);
            cachedShotSound = BondWillSettings.isShotSoundEnabled(masked);
            cachedShotEffect = BondWillSettings.isShotEffectEnabled(masked);
            cachedHitboxDisplay = BondWillSettings.isHitboxDisplayEnabled(masked);
            BondWillSettings.applyMask(SETTINGS, masked);
        }

        if (!equipped) {
            BondWillImpactEffects.clear();
            BondWillGrayPostEffect.clear();
            BondWillPostEffectCoordinator.clear(Minecraft.getInstance(),
                    BondWillPostEffectCoordinator.Effect.TIME_STOP_GRAY, BondWillPostEffectCoordinator.Effect.PUNCH);
        }
    }

    /**
     * 清理客户端状态（饰品摘除时调用）
     */
    public static void clear() {
        progress = 0.0F;
        bonus = 0.0F;
        maxBonus = 0.0F;
        active = false;
        equipped = false;
        cooldownTicks = 0;
        timeStopActive = false;
        timeStopCountdownProgress = 0.0F;
        cachedSettingsMask = -1;
        cachedShotSound = true;
        cachedShotEffect = true;
        cachedTimeStopDesat = true;
        cachedTimeStopDistort = true;
        cachedHitboxDisplay = false;
        BondWillImpactEffects.clear();
        BondWillGrayPostEffect.clear();
        BondWillPostEffectCoordinator.clear(Minecraft.getInstance(),
                    BondWillPostEffectCoordinator.Effect.TIME_STOP_GRAY, BondWillPostEffectCoordinator.Effect.PUNCH);
    }

    public static ItemStack settingsStack() {
        return SETTINGS;
    }

    public static boolean isShotSoundEnabled() {
        return equipped && cachedShotSound;
    }

    public static boolean isShotEffectEnabled() {
        return equipped && cachedShotEffect;
    }

    public static boolean isTimeStopDesaturationEnabled() {
        return equipped && cachedTimeStopDesat;
    }

    public static boolean isTimeStopDistortionEnabled() {
        return equipped && cachedTimeStopDistort;
    }

    public static boolean isHitboxDisplayEnabled() {
        return equipped && cachedHitboxDisplay;
    }

    public static boolean isEquipped() {
        return equipped;
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean canPlayImpact() {
        return equipped && active && progress >= 0.999F
                && (isShotEffectEnabled() || isShotSoundEnabled());
    }

    public static boolean isTimeStopActive() {
        return active && timeStopActive && (isTimeStopDesaturationEnabled() || isTimeStopDistortionEnabled());
    }

    public static void render(RenderGuiEvent.Post event) {
        if (!equipped && !active) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        renderStatus(event, minecraft);
        if (!active) {
            return;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        int barWidth = 74;
        int barHeight = 4;
        int x = width / 2 - barWidth / 2;
        int y = CrosshairHudLayout.allocate(height / 2 + 14, 15);
        float displayProgress = timeStopActive ? timeStopCountdownProgress : progress;
        int innerW = barWidth - 2;
        int filled = Math.round(innerW * displayProgress);
        int bBits = Float.floatToRawIntBits(bonus);
        int mBits = Float.floatToRawIntBits(maxBonus);
        if (bBits != cachedBonusBits || mBits != cachedMaxBonusBits) {
            cachedBonusBits = bBits;
            cachedMaxBonusBits = mBits;
            cachedBonusText = String.format(Locale.ROOT, "%.2f%% / %.2f%%", bonus * 100.0F, maxBonus * 100.0F);
        }
        int textWidth = minecraft.font.width(cachedBonusText);
        int textColor = getProgressColor(displayProgress);

        graphics.fill(x, y, x + barWidth, y + barHeight, 0x44000000);
        graphics.fill(x + 1, y + 1, x + barWidth - 1, y + barHeight - 1, 0x332A2A2A);
        if (filled > 0) {
            if (timeStopActive || progress >= 0.999F) {
                int solidColor = getProgressColor(timeStopActive ? displayProgress : progress);
                graphics.fill(x + 1, y + 1, x + 1 + filled, y + barHeight - 1, solidColor);
            } else {
                drawHorizontalGradientBar(graphics, x + 1, y + 1, innerW, filled, barHeight - 2);
            }
        }
        graphics.drawString(minecraft.font, cachedBonusText, width / 2 - textWidth / 2, y + 7, textColor, true);
    }

    /** 将原 72 次 1px fill() 合并为最多 3 段水平渐变 Quad 单次 Draw Call 提交。 */
    private static void drawHorizontalGradientBar(GuiGraphics graphics, int x0, int y0, int totalW, int filledW, int h) {
        graphics.flush();
        int spans = PROGRESS_COLORS.length - 1;
        float spanTotal = Math.max(1.0F, (float) totalW);
        Matrix4f pose = graphics.pose().last().pose();
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int s = 0; s < spans; s++) {
                float segStartPx = (s * spanTotal) / spans;
                float segEndPx = ((s + 1) * spanTotal) / spans;
                if (segStartPx >= filledW) {
                    break;
                }
                float drawEndPx = Math.min(filledW, segEndPx);
                if (drawEndPx <= segStartPx) {
                    continue;
                }
                int colL = PROGRESS_COLORS[s];
                float endFrac = (drawEndPx - segStartPx) / Math.max(1.0E-4F, segEndPx - segStartPx);
                int colR = endFrac >= 0.999F ? PROGRESS_COLORS[s + 1] : lerpColor(PROGRESS_COLORS[s], PROGRESS_COLORS[s + 1], endFrac);
                float xl = x0 + segStartPx;
                float xr = x0 + drawEndPx;
                float yb = y0 + h;
                int aL = (colL >>> 24) & 0xFF, rL = (colL >>> 16) & 0xFF, gL = (colL >>> 8) & 0xFF, bL = colL & 0xFF;
                int aR = (colR >>> 24) & 0xFF, rR = (colR >>> 16) & 0xFF, gR = (colR >>> 8) & 0xFF, bR = colR & 0xFF;
                buf.vertex(pose, xl, yb, 0.0F).color(rL, gL, bL, aL).endVertex();
                buf.vertex(pose, xr, yb, 0.0F).color(rR, gR, bR, aR).endVertex();
                buf.vertex(pose, xr, y0, 0.0F).color(rR, gR, bR, aR).endVertex();
                buf.vertex(pose, xl, y0, 0.0F).color(rL, gL, bL, aL).endVertex();
            }
            tess.end();
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.disableBlend();
        }
    }

    private static void renderStatus(RenderGuiEvent.Post event, Minecraft minecraft) {
        if (!equipped || !TaczClientCompat.mainhandHoldGun(minecraft.player)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        int x = width - 117;
        int y = BottomRightHudLayout.allocate(height - 58, 12);
        int textColor = cooldownTicks > 0 ? 0xFFFF7777 : 0xFFFFE680;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(0.75F, 0.75F, 1.0F);
        graphics.renderItem(SETTINGS, 0, 0);
        pose.popPose();
        if (cooldownTicks > 0) {
            int sec = Math.max(1, (cooldownTicks + 19) / 20);
            if (sec != cachedCooldownSec) {
                cachedCooldownSec = sec;
                cachedCooldownText = sec + "s";
            }
            graphics.drawString(minecraft.font, cachedCooldownText, x + 16, y + 2, textColor, true);
        } else {
            graphics.drawString(minecraft.font, READY_COMPONENT, x + 16, y + 2, textColor, true);
        }
    }

    private static int getProgressColor(float value) {
        float clamped = Math.max(0.0F, Math.min(1.0F, value));
        if (clamped >= 0.999F) {
            return PROGRESS_FULL_COLOR;
        }
        float scaled = clamped * (PROGRESS_COLORS.length - 1);
        int index = Math.min((int) scaled, PROGRESS_COLORS.length - 2);
        float local = scaled - index;
        return lerpColor(PROGRESS_COLORS[index], PROGRESS_COLORS[index + 1], local);
    }

    private static int lerpColor(int from, int to, float progress) {
        int alpha = lerp((from >>> 24) & 0xFF, (to >>> 24) & 0xFF, progress);
        int red = lerp((from >>> 16) & 0xFF, (to >>> 16) & 0xFF, progress);
        int green = lerp((from >>> 8) & 0xFF, (to >>> 8) & 0xFF, progress);
        int blue = lerp(from & 0xFF, to & 0xFF, progress);
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static int lerp(int from, int to, float progress) {
        return Math.round(from + (to - from) * progress);
    }

}

