package com.luckgoose.goosecurios.client;

import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.ISpell;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import com.luckgoose.goosecurios.init.ModItems;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Locale;

/**
 * 九魔·九厄客户端显示管理器：
 * <ul>
 *   <li>右下角极简双层精密动效 HUD（参考寸鞘·明镜见切风格，接入 {@link BottomRightHudLayout} 自动避让）：
 *       上槽为 9 格浮杖共鸣阵 / 联合吟唱流光进度条，下细槽为施法共振时长与层数条；</li>
 *   <li>物品悬浮提示（Shift 实时展示有效魔杖、就绪浮杖与预计联合吟唱时长）。</li>
 * </ul>
 */
public final class NineCalamitiesClientDisplay {

    private static final int BAR_W = 74;
    private static final int PRIMARY_BAR_H = 6;
    private static final int BAR_GAP = 2;
    private static final int RESONANCE_BAR_H = 3;
    private static final int TOTAL_HUD_H = PRIMARY_BAR_H + BAR_GAP + RESONANCE_BAR_H;

    // 同步态（由服务端浮杖包推送）
    private static boolean localChantActive;
    private static boolean localChanneling;
    private static int localChantTotalTicks;
    private static float localChantElapsed;

    // 60fps+ 阻尼谐振弹簧、扫光、闪边与震颤动效状态（对齐寸鞘·明镜见切手感）
    private static long lastFrameNanos;
    private static float animTime;
    private static float hudScale = 1.0F;
    private static float hudScaleVel;
    private static float shakeAmp;
    private static float shakePhase;
    private static float sweepProgress;
    private static float rimFlashAlpha;
    private static int rimFlashColor = 0xFFE3A8FF;
    private static int lastReadyFloatingCount;
    private static int popSegmentIndex = -1;
    private static float popSegmentTimer;
    private static float smoothedHudY = -1.0F;

    // 20TPS 客户端 tick 快照缓存，避免 144FPS renderHud 逐帧扫描 Curios 与 9 格快捷栏
    private static boolean hudSnapshotVisible;
    private static int hudMaxSlots = 9;
    private static int hudUniqueHotbarWands;
    private static int hudReadyFloatingCount;
    private static final int[] hudFloatingColors = new int[9];
    private static boolean hudMainHasReadyFocus;
    private static int hudMainColorRgb = 0xD65CFF;
    private static long hudRemainingResTicks;
    private static int hudCastLayers;
    private static int hudCastDurationTicks = 1;

    private NineCalamitiesClientDisplay() {
    }

    public static boolean isLocalMainHandStack(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getMainHandItem() == stack;
    }

    public static void acceptLocalChantSync(boolean active, boolean chanting, boolean channeling,
                                            int chantTotalTicks, int chantElapsedTicks, int floatingCount) {
        boolean wasChanting = localChantActive;
        localChantActive = active && chanting;
        localChanneling = active && channeling;
        localChantTotalTicks = Math.max(0, chantTotalTicks);
        localChantElapsed = localChantActive ? Math.max(0, chantElapsedTicks) : 0.0F;

        if (!wasChanting && localChantActive) {
            hudScale = 0.90F;
            hudScaleVel = 2.8F;
            rimFlashAlpha = 0.58F;
            rimFlashColor = 0xFFD98CFF;
        }
        if (active && floatingCount > lastReadyFloatingCount) {
            popSegmentIndex = floatingCount; // 0 为主手，1..N 为浮杖
            popSegmentTimer = 1.0F;
            hudScale = Math.max(hudScale, 1.06F);
        }
        lastReadyFloatingCount = active ? floatingCount : 0;
    }

    public static void notifyLocalVolleyBurst(int burstCount) {
        float boost = burstCount >= 4 ? 1.22F : 1.15F;
        hudScale = Math.max(hudScale, boost);
        hudScaleVel = -1.1F;
        sweepProgress = 0.01F;
        rimFlashAlpha = burstCount >= 4 ? 0.95F : 0.76F;
        rimFlashColor = burstCount >= 4 ? 0xFFFFE57A : 0xFFE39CFF;
        shakeAmp = Math.max(shakeAmp, burstCount >= 4 ? 1.6F : 0.9F);
    }

    public static void notifyLocalResonanceUpdated(int prevLayers, int curLayers) {
        if (curLayers > prevLayers) {
            hudScale = Math.max(hudScale, 1.08F);
            sweepProgress = Math.max(sweepProgress, 0.01F);
            rimFlashAlpha = Math.max(rimFlashAlpha, 0.62F);
            rimFlashColor = 0xFFFFD86B;
        }
    }

    public static void clear() {
        localChantActive = false;
        localChanneling = false;
        localChantTotalTicks = 0;
        localChantElapsed = 0.0F;
        lastFrameNanos = 0L;
        animTime = 0.0F;
        hudScale = 1.0F;
        hudScaleVel = 0.0F;
        shakeAmp = 0.0F;
        shakePhase = 0.0F;
        sweepProgress = 0.0F;
        rimFlashAlpha = 0.0F;
        lastReadyFloatingCount = 0;
        popSegmentIndex = -1;
        popSegmentTimer = 0.0F;
        smoothedHudY = -1.0F;
        hudSnapshotVisible = false;
        hudUniqueHotbarWands = 0;
        hudReadyFloatingCount = 0;
        hudMainHasReadyFocus = false;
        hudRemainingResTicks = 0L;
        hudCastLayers = 0;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.isPaused()) {
            return;
        }
        if (localChantActive) {
            localChantElapsed = Math.min(Math.max(1, localChantTotalTicks) + 40.0F, localChantElapsed + 1.0F);
            if (!player.isUsingItem() && localChantElapsed > 3.0F) {
                localChantActive = false;
                localChanneling = false;
                localChantElapsed = 0.0F;
            }
        }
        refreshHudSnapshot(player);
    }

    private static void refreshHudSnapshot(Player player) {
        if (!GooseClientConfig.nineCalamitiesHudEnabled()) {
            hudSnapshotVisible = false;
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!NineCalamitiesEventHandler.isGoetyWand(mainHand)
                || !NineCalamitiesEventHandler.hasNineCalamitiesRing(player)) {
            hudSnapshotVisible = false;
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        hudMaxSlots = Mth.clamp(params.maxWands(), 1, 9);
        hudUniqueHotbarWands = NineCalamitiesEventHandler.getWandTypeCount(player, params);
        List<NineCalamitiesVolleyManager.ResolvedFloatingWand> floatingWands =
                NineCalamitiesVolleyManager.collectFloatingWands(player, params);
        int count = Math.min(hudFloatingColors.length, floatingWands.size());
        hudReadyFloatingCount = count;
        for (int i = 0; i < count; i++) {
            hudFloatingColors[i] = floatingWands.get(i).spellColorRgb();
        }
        if (count > lastReadyFloatingCount) {
            popSegmentIndex = Math.min(hudMaxSlots - 1, count);
            popSegmentTimer = 1.0F;
            hudScale = Math.max(hudScale, 1.05F);
        }
        lastReadyFloatingCount = count;

        boolean mainReady = false;
        int mainRgb = 0xD65CFF;
        if (mainHand.getItem() instanceof IWand mainWand) {
            ISpell mainSpell = mainWand.getSpell(mainHand);
            mainRgb = NineCalamitiesVolleyManager.colorForWandAndSpell(mainWand, mainSpell);
            mainReady = mainSpell != null && !mainWand.isOnCooldown(player, mainHand);
        }
        hudMainHasReadyFocus = mainReady;
        hudMainColorRgb = mainRgb;

        long rem = NineCalamitiesEventHandler.getCastBonusRemainingTicks(player);
        hudRemainingResTicks = rem;
        hudCastLayers = rem > 0L ? NineCalamitiesEventHandler.getActiveCastBonusLayerCount(player) : 0;
        hudCastDurationTicks = Math.max(1, params.castBonusDurationTicks());
        hudSnapshotVisible = true;
    }

    /**
     * 添加物品提示信息（按住 Shift 时显示当前有效魔杖与就绪悬浮浮杖）
     */
    public static void addTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!stack.is(ModItems.NINE_DEMONS_NINE_CALAMITIES.get())) {
            return;
        }
        if (!Screen.hasShiftDown()) {
            return;
        }
        Player player = event.getEntity();
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Component.empty());
        if (player == null) {
            tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.current.unavailable")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        int maxFloating = Math.max(0, params.maxWands() - 1);
        int readyFloating = NineCalamitiesVolleyManager.collectFloatingWands(player, params).size();
        int previewChantTicks = NineCalamitiesVolleyManager.computePreviewMaxChantTicks(player, params);
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.current.floating",
                readyFloating, maxFloating, seconds(previewChantTicks)).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /**
     * 渲染右下角极简动效 HUD（主手持魔杖且佩戴九魔·九厄时显示）。
     */
    public static void renderHud(RenderGuiEvent.Post event) {
        if (!hudSnapshotVisible) {
            smoothedHudY = -1.0F;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || !GooseClientConfig.nineCalamitiesHudEnabled()) {
            return;
        }
        if (!NineCalamitiesEventHandler.isGoetyWand(player.getMainHandItem())) {
            hudSnapshotVisible = false;
            smoothedHudY = -1.0F;
            return;
        }

        updateMotion();
        GuiGraphics graphics = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();

        int maxSlots = hudMaxSlots;
        int uniqueHotbarWands = hudUniqueHotbarWands;
        int readyFloatingCount = hudReadyFloatingCount;
        boolean mainHasReadyFocus = hudMainHasReadyFocus;
        int mainColorRgb = hudMainColorRgb;
        long remainingResTicks = hudRemainingResTicks;
        int castLayers = hudCastLayers;
        float resRatio = remainingResTicks > 0L
                ? Mth.clamp(Math.max(0.0F, remainingResTicks - partialTick) / hudCastDurationTicks, 0.0F, 1.0F)
                : 0.0F;

        boolean chantingNow = localChantActive && (player.isUsingItem() || localChantElapsed <= 2.0F);
        float chantRatio = 0.0F;
        if (chantingNow) {
            if (localChanneling || localChantTotalTicks <= 0) {
                chantRatio = 1.0F;
            } else {
                chantRatio = Mth.clamp((localChantElapsed + partialTick) / localChantTotalTicks, 0.0F, 1.0F);
            }
        }

        int yOffset = GooseClientConfig.nineCalamitiesHudYOffset();
        int preferredY = height - 46 - TOTAL_HUD_H + yOffset;
        int allocatedY = BottomRightHudLayout.allocate(preferredY, TOTAL_HUD_H);
        if (smoothedHudY < 0.0F || Math.abs(allocatedY - smoothedHudY) > 64.0F) {
            smoothedHudY = allocatedY;
        } else {
            smoothedHudY = Mth.lerp(0.32F, smoothedHudY, allocatedY);
        }

        int x = Mth.clamp(width - BAR_W - 10, 6, Math.max(6, width - BAR_W - 6));
        int y = Mth.clamp(Math.round(smoothedHudY), 6, Math.max(6, height - TOTAL_HUD_H - 6));

        float extraTremorX = 0.0F;
        if (chantingNow && (localChanneling || chantRatio > 0.72F)) {
            float strength = localChanneling ? 0.55F : (chantRatio - 0.72F) * 2.4F;
            extraTremorX = Mth.sin(animTime * 58.0F) * strength;
        }
        float sx = Mth.sin(shakePhase * 1.1F) * shakeAmp + extraTremorX;
        float sy = Mth.cos(shakePhase * 1.7F) * shakeAmp * 0.45F;

        boolean fullArrayReady = mainHasReadyFocus && (1 + readyFloatingCount) >= maxSlots;
        int borderCol;
        int glowCol = 0;
        if (chantingNow) {
            float pulse = 0.24F + 0.22F * Mth.sin(animTime * (localChanneling ? 12.0F : 9.0F));
            borderCol = localChanneling ? 0xFFFFE680 : lerpColor(0xFFD87BFF, 0xFFFFF0A8, chantRatio);
            glowCol = withAlpha(localChanneling ? 0xFFE270 : 0xD86BFF, pulse + 0.16F * chantRatio);
        } else if (fullArrayReady) {
            float pulse = 0.20F + 0.16F * Mth.sin(animTime * 6.5F);
            borderCol = 0xFFFFDF7A;
            glowCol = withAlpha(0xFFD86B, pulse);
        } else if (readyFloatingCount > 0) {
            borderCol = 0xDDA86EFF;
            glowCol = 0x2C9E5CFF;
        } else {
            borderCol = 0xAA4A3F5E;
        }

        PoseStack pose = graphics.pose();
        pose.pushPose();
        float centerX = x + BAR_W * 0.5F;
        float centerY = y + TOTAL_HUD_H * 0.5F;
        pose.translate(centerX + sx, centerY + sy, 0.0F);
        pose.scale(hudScale, hudScale, 1.0F);
        pose.translate(-centerX, -centerY, 0.0F);

        // ===== 上槽：9 格浮杖共鸣阵 / 联合吟唱条（74×6） =====
        if ((glowCol >>> 24) > 2) {
            graphics.fill(x - 2, y - 2, x + BAR_W + 2, y + PRIMARY_BAR_H + 2, glowCol);
        }
        graphics.fill(x - 1, y - 1, x + BAR_W + 1, y + PRIMARY_BAR_H + 1, borderCol);
        graphics.fill(x, y, x + BAR_W, y + PRIMARY_BAR_H, 0xD8090D14);

        int ix = x + 1;
        int iy = y + 1;
        int innerW = BAR_W - 2;
        int innerH = PRIMARY_BAR_H - 2;

        if (chantingNow) {
            int fillW = Math.round(innerW * chantRatio);
            if (fillW > 0) {
                int leftCol = localChanneling ? 0xFFE63E7A : 0xFF9B38F5;
                int rightCol = localChanneling ? 0xFFFFF5B8 : 0xFFFFB8F0;
                fillHorizontalGradient(graphics, ix, iy, fillW, innerH, leftCol, rightCol);
                if (localChanneling) {
                    float wave = 0.5F + 0.5F * Mth.sin(animTime * 16.0F);
                    graphics.fill(ix, iy, ix + fillW, iy + innerH, withAlpha(0xFFF6D6, 0.14F + 0.22F * wave));
                }
                if (fillW > 2) {
                    graphics.fill(ix + fillW - 2, iy, ix + fillW, iy + innerH, 0xFFFFFFFF);
                }
            }
        } else {
            int segGap = 1;
            int coolingUniqueSlots = Math.max(0, uniqueHotbarWands - 1 - readyFloatingCount);
            for (int i = 0; i < maxSlots; i++) {
                int segX = ix + (i * innerW) / maxSlots;
                int nextX = ix + ((i + 1) * innerW) / maxSlots;
                int segR = Math.max(segX + 1, i == maxSlots - 1 ? ix + innerW : nextX - segGap);

                if (i == 0) {
                    // 第 0 格：主手魔杖（有聚晶且就绪为璀璨金紫，否则暗灰）
                    int col = mainHasReadyFocus
                            ? (0xFF000000 | brighten(mainColorRgb, 0.35F))
                            : 0x664A4258;
                    graphics.fill(segX, iy, segR, iy + innerH, col);
                    if (mainHasReadyFocus) {
                        graphics.fill(segX, iy, segR, iy + 1, 0xCCFFF8DC);
                    }
                } else if (i <= readyFloatingCount) {
                    // 第 1..readyFloatingCount 格：就绪悬浮副魔杖（按流派色点亮，冷却转好时格段弹跳高光）
                    int wandRgb = hudFloatingColors[i - 1];
                    boolean popping = i == popSegmentIndex && popSegmentTimer > 0.05F;
                    int baseCol = 0xFF000000 | wandRgb;
                    int col = popping ? lerpColor(baseCol, 0xFFFFFFFF, popSegmentTimer) : baseCol;
                    int extraY = popping && popSegmentTimer > 0.35F ? 1 : 0;
                    graphics.fill(segX, iy - extraY, segR, iy + innerH + extraY, col);
                } else if (i <= readyFloatingCount + coolingUniqueSlots) {
                    // 快捷栏中已携带的唯一魔杖，但处于冷却或未嵌聚晶：暗紫提示槽
                    graphics.fill(segX, iy, segR, iy + innerH, 0x77432F5C);
                } else {
                    // 未携带槽位
                    graphics.fill(segX, iy, segR, iy + innerH, 0x551D2330);
                }
            }
        }

        // 水平高光扫光动效
        if (sweepProgress > 0.0F && sweepProgress < 1.0F) {
            int centerPx = ix - 8 + Math.round(sweepProgress * (innerW + 18));
            int sweepL = Math.max(ix, centerPx - 6);
            int sweepR = Math.min(ix + innerW, centerPx + 6);
            if (sweepR > sweepL) {
                graphics.fill(sweepL, iy, sweepR, iy + innerH, 0x66FFFFFF);
                int coreL = Math.max(ix, centerPx - 2);
                int coreR = Math.min(ix + innerW, centerPx + 2);
                if (coreR > coreL) {
                    graphics.fill(coreL, iy, coreR, iy + innerH, 0xCCFFFFFF);
                }
            }
        }

        // 外框瞬时高光闪边
        if (rimFlashAlpha > 0.02F) {
            int flashCol = withAlpha(rimFlashColor, rimFlashAlpha * 0.92F);
            graphics.fill(x - 1, y - 1, x + BAR_W + 1, y, flashCol);
            graphics.fill(x - 1, y + PRIMARY_BAR_H, x + BAR_W + 1, y + PRIMARY_BAR_H + 1, flashCol);
            graphics.fill(x - 1, y - 1, x, y + PRIMARY_BAR_H + 1, flashCol);
            graphics.fill(x + BAR_W, y - 1, x + BAR_W + 1, y + PRIMARY_BAR_H + 1, flashCol);
        }

        // ===== 下细槽：施法共振（效果2）剩余时长与层数流光条（74×3） =====
        int ry = y + PRIMARY_BAR_H + BAR_GAP;
        boolean resActive = castLayers > 0 && resRatio > 0.005F;
        int resBorder = resActive ? 0xCCFF9E75 : 0x66342F42;
        graphics.fill(x - 1, ry - 1, x + BAR_W + 1, ry + RESONANCE_BAR_H + 1, resBorder);
        graphics.fill(x, ry, x + BAR_W, ry + RESONANCE_BAR_H, 0xC8090D14);
        if (resActive) {
            int rFillW = Math.max(1, Math.round(innerW * resRatio));
            int leftCol = castLayers >= 3 ? 0xFFFF4E78 : 0xFFD64590;
            int rightCol = castLayers >= 3 ? 0xFFFFF09C : 0xFFFFC978;
            fillHorizontalGradient(graphics, ix, ry + 1, rFillW, Math.max(1, RESONANCE_BAR_H - 2), leftCol, rightCol);
            // 用细腻高光刻度标示当前施法共振叠层数
            int maxTicks = Math.min(castLayers, maxSlots);
            for (int l = 1; l < maxTicks; l++) {
                int tickX = ix + (l * innerW) / maxSlots;
                if (tickX < ix + rFillW) {
                    graphics.fill(tickX, ry, tickX + 1, ry + RESONANCE_BAR_H, 0xCCFFFFFF);
                }
            }
        }

        pose.popPose();
    }

    private static void updateMotion() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L
                ? 0.016F
                : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        lastFrameNanos = now;
        animTime += dt;

        float acc = (1.0F - hudScale) * 185.0F - hudScaleVel * 16.5F;
        hudScaleVel += acc * dt;
        hudScale = Mth.clamp(hudScale + hudScaleVel * dt, 0.80F, 1.30F);
        if (Math.abs(1.0F - hudScale) < 0.0015F && Math.abs(hudScaleVel) < 0.004F) {
            hudScale = 1.0F;
            hudScaleVel = 0.0F;
        }

        shakePhase += dt * 54.0F;
        shakeAmp *= (float) Math.exp(-dt * 8.5D);
        if (shakeAmp < 0.02F) {
            shakeAmp = 0.0F;
        }

        if (sweepProgress > 0.0F) {
            sweepProgress += dt * 2.7F;
            if (sweepProgress >= 1.0F) {
                sweepProgress = 0.0F;
            }
        }
        rimFlashAlpha = Math.max(0.0F, rimFlashAlpha - dt * 2.8F);
        popSegmentTimer = Math.max(0.0F, popSegmentTimer - dt * 3.8F);
    }

    private static void fillHorizontalGradient(GuiGraphics graphics, int x, int y, int width, int height,
                                               int leftArgb, int rightArgb) {
        if (width <= 0 || height <= 0) {
            return;
        }
        graphics.flush();
        Matrix4f pose = graphics.pose().last().pose();
        int aL = (leftArgb >>> 24) & 0xFF, rL = (leftArgb >>> 16) & 0xFF, gL = (leftArgb >>> 8) & 0xFF, bL = leftArgb & 0xFF;
        int aR = (rightArgb >>> 24) & 0xFF, rR = (rightArgb >>> 16) & 0xFF, gR = (rightArgb >>> 8) & 0xFF, bR = rightArgb & 0xFF;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            buf.vertex(pose, x, y + height, 0.0F).color(rL, gL, bL, aL).endVertex();
            buf.vertex(pose, x + width, y + height, 0.0F).color(rR, gR, bR, aR).endVertex();
            buf.vertex(pose, x + width, y, 0.0F).color(rR, gR, bR, aR).endVertex();
            buf.vertex(pose, x, y, 0.0F).color(rL, gL, bL, aL).endVertex();
            tess.end();
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.disableBlend();
        }
    }

    private static int brighten(int rgb, float amount) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Mth.clamp(Math.round(r + (255 - r) * amount), 0, 255);
        g = Mth.clamp(Math.round(g + (255 - g) * amount), 0, 255);
        b = Mth.clamp(Math.round(b + (255 - b) * amount), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int rgbOrArgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
    }

    private static int lerpColor(int a, int b, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * c) << 24)
                | ((int) (ar + (br - ar) * c) << 16)
                | ((int) (ag + (bg - ag) * c) << 8)
                | (int) (ab + (bb - ab) * c);
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.2f", value * 100.0D);
    }

    private static String seconds(long ticks) {
        return String.format(Locale.ROOT, "%.2f", ticks / 20.0D);
    }
}
