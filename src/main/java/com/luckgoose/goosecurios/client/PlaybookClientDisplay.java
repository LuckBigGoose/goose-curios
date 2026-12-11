package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookQuickSwapHooks;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 千面戏谱客户端 HUD 与终幕特效调度器。
 */
public final class PlaybookClientDisplay {

    private static final ResourceLocation MASKS_TEXTURE =
            new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/gui/playbook_masks.png");
    private static final int TEX_W = 256;
    private static final int TEX_H = 64;
    private static final int LARGE_MASK_SIZE = 24;
    private static final int SMALL_MASK_TEX_SIZE = 12;
    private static final int LARGE_CRACK_U = 6 * LARGE_MASK_SIZE;
    private static final int LARGE_EMPTY_U = 7 * LARGE_MASK_SIZE;
    private static final int SMALL_ROW_V = 24;
    private static final int SMALL_UNLIT_U = 6 * SMALL_MASK_TEX_SIZE;
    private static final int SMALL_CRACK_U = 7 * SMALL_MASK_TEX_SIZE;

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
    private static int settingsMask = PlaybookSettings.DEFAULT_MASK;

    private static PlaybookState.Tier displayTier = PlaybookState.Tier.NONE;
    private static int displayStyleOrdinal = -1;
    private static int displayLitCount;
    private static int displayPackedLitStyles;
    private static int displayFinaleRequired = 4;
    private static int displaySameStyleActs;
    private static int displayGraceActs = 2;
    private static int displayPatienceTicks;
    private static int displayMaxPatienceTicks = 48;
    private static int displayEncoreTicks;
    private static int displayMaxEncoreTicks = 120;

    private static long lastFrameNanos;
    private static float animTime;
    private static float smoothedHudY = -1.0F;
    private static float smoothedMasksOffset = -1.0F;
    private static float hudAlpha;
    private static float hudSlideY = 6.0F;
    private static float hudScale = 1.0F;
    private static float hudScaleVel;
    private static float tierPopScale = 1.0F;
    private static float tierPopVel;
    private static float tierFlashAlpha;
    private static float shakeAmp;
    private static float shakePhase;
    private static float sweepProgress;
    private static int sweepColor = 0xFFFFFFFF;
    private static float rimFlashAlpha;
    private static int rimFlashColor = 0xFFFFE57A;

    private static int previousMaskStyle = -1;
    private static int activeMaskStyle = -1;
    private static float maskFlipProgress;
    private static float maskFlashAlpha;

    private static final float[] SLOT_POP_TIMERS = new float[6];

    private PlaybookClientDisplay() {
    }

    public static void acceptSettingsMask(int mask) {
        settingsMask = mask & PlaybookSettings.VALID_MASK;
        if (!PlaybookSettings.isFinaleStageVfxEnabled(settingsMask)) {
            PlaybookSingularityRenderer.clear();
        }
        if (!PlaybookSettings.isFinaleScreenFeedbackEnabled(settingsMask)) {
            PlaybookFinaleFeedback.clear();
        }
    }

    public static int getSettingsMask() {
        return settingsMask;
    }

    public static boolean isHudEnabled() {
        return GooseClientConfig.playbookHudEnabled()
                && PlaybookSettings.isHudDisplayEnabled(settingsMask);
    }

    public static boolean isFinaleStageVfxEnabled() {
        return GooseClientConfig.playbookVfxEnabled()
                && PlaybookSettings.isFinaleStageVfxEnabled(settingsMask);
    }

    public static boolean isFinaleScreenFeedbackEnabled() {
        return GooseClientConfig.playbookVfxEnabled()
                && PlaybookSettings.isFinaleScreenFeedbackEnabled(settingsMask);
    }

    public static void acceptSync(PlaybookSyncPacket packet) {
        boolean wasActive = isLiveCombatActive();
        PlaybookState.Tier prevTier = tier;
        int prevStyle = currentStyleOrdinal;
        int prevLitCount = litCount;
        int prevPacked = packedLitStyles;
        int prevSameActs = sameStyleActs;
        boolean prevEncore = tier == PlaybookState.Tier.SSS && encoreTicks > 0;
        boolean prevFatigued = !prevEncore && sameStyleActs > graceActs;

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
        acceptSettingsMask(equipped ? packet.settingsMask() : PlaybookSettings.DEFAULT_MASK);
        boolean wasMeleeQuickSwapReady = PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.VANILLA_MELEE);
        PlaybookState.syncClientLocalQuickSwap(equipped, currentStyleOrdinal, packet.quickSwapReady(), packet.quickSwapTicks());
        if (!wasMeleeQuickSwapReady && PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.VANILLA_MELEE)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                PlaybookQuickSwapHooks.primeFullMeleeIfHolding(mc.player);
            }
        }

        if (!equipped) {
            PlaybookQuickSwapHooks.clearAllClient();
            resetMotionState();
            return;
        }

        boolean nowActive = isLiveCombatActive();
        boolean nowEncore = tier == PlaybookState.Tier.SSS && encoreTicks > 0;
        boolean nowFatigued = !nowEncore && sameStyleActs > graceActs;

        if (nowActive) {
            snapshotDisplayState();
            int curColor = colorForStyleOrdinal(currentStyleOrdinal);

            if (!wasActive) {
                previousMaskStyle = currentStyleOrdinal;
                activeMaskStyle = currentStyleOrdinal;
                maskFlipProgress = 0.0F;
                maskFlashAlpha = 0.72F;
                hudScale = 1.10F;
                hudScaleVel = -0.9F;
                rimFlashAlpha = 0.65F;
                rimFlashColor = 0xFF000000 | curColor;
                if (litCount > 0) {
                    SLOT_POP_TIMERS[0] = 1.0F;
                }
            } else {
                if (currentStyleOrdinal >= 0 && prevStyle >= 0 && currentStyleOrdinal != prevStyle) {
                    previousMaskStyle = prevStyle;
                    activeMaskStyle = currentStyleOrdinal;
                    maskFlipProgress = 0.001F;
                    maskFlashAlpha = 0.85F;
                    hudScale = Math.max(hudScale, 1.13F);
                    hudScaleVel = -1.1F;
                    sweepProgress = 0.01F;
                    sweepColor = 0xFF000000 | brighten(curColor, 1.25F);
                    rimFlashAlpha = Math.max(rimFlashAlpha, 0.82F);
                    rimFlashColor = 0xFF000000 | brighten(curColor, 1.20F);
                } else if (currentStyleOrdinal >= 0 && activeMaskStyle != currentStyleOrdinal) {
                    previousMaskStyle = currentStyleOrdinal;
                    activeMaskStyle = currentStyleOrdinal;
                }
            }

            int slots = Math.min(6, Math.max(litCount, 0));
            for (int i = 0; i < slots; i++) {
                int newOrd = PlaybookSyncPacket.unpackLitStyleOrdinal(packedLitStyles, i);
                int oldOrd = i < prevLitCount ? PlaybookSyncPacket.unpackLitStyleOrdinal(prevPacked, i) : -1;
                if (newOrd >= 0 && (i >= prevLitCount || newOrd != oldOrd)) {
                    SLOT_POP_TIMERS[i] = 1.0F;
                }
            }

            if (tier.ordinal() > prevTier.ordinal()) {
                boolean isSss = tier == PlaybookState.Tier.SSS;
                tierPopScale = isSss ? 1.58F : 1.42F;
                tierPopVel = isSss ? -2.4F : -1.9F;
                tierFlashAlpha = 1.0F;
                if (isSss) {
                    hudScale = 1.24F;
                    hudScaleVel = -1.5F;
                    sweepProgress = 0.01F;
                    sweepColor = 0xFFFFEE88;
                    rimFlashAlpha = 1.0F;
                    rimFlashColor = 0xFFFFEA80;
                    shakeAmp = Math.max(shakeAmp, 1.15F);
                    maskFlashAlpha = 1.0F;
                    for (int i = 0; i < slots; i++) {
                        SLOT_POP_TIMERS[i] = 1.0F;
                    }
                }
            } else if (tier.ordinal() < prevTier.ordinal()) {
                tierPopScale = 0.82F;
                tierPopVel = 1.4F;
            }

            if (prevEncore && !nowEncore) {
                hudScale = 0.94F;
                hudScaleVel = 0.8F;
            }

            if (nowFatigued && (!prevFatigued || sameStyleActs > prevSameActs)) {
                triggerFatigueRecoil();
            }
        }
    }

    public static void acceptFx(PlaybookFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        if (equipped && isLiveCombatActive() && packet.kind() == PlaybookFxPacket.Kind.SPOTLIGHT_ECHO
                && (packet.actorEntityId() < 0 || (mc.player != null && packet.actorEntityId() == mc.player.getId()))
                && tier.ordinal() == packet.tierOrdinal()) {
            hudScale = Math.max(hudScale, 1.10F);
            hudScaleVel = Math.min(hudScaleVel, -0.7F);
            sweepProgress = 0.01F;
            sweepColor = 0xFFFFF0A6;
            rimFlashAlpha = Math.max(rimFlashAlpha, 0.78F);
            rimFlashColor = 0xFFFFE680;
            maskFlashAlpha = Math.max(maskFlashAlpha, 0.65F);
        }

        if (!isFinaleStageVfxEnabled()) {
            return;
        }
        switch (packet.kind()) {
            case GRAND_FINALE -> {
                Vec3 pos = new Vec3(packet.x(), packet.y(), packet.z());
                int duration = packet.extraData() > 0 ? packet.extraData() : Math.max(20, maxEncoreTicks);
                PlaybookSingularityRenderer.spawn(pos, packet.actorEntityId(), packet.targetEntityId(), duration);
            }
            case FINALE_MASK_FLIP -> PlaybookSingularityRenderer.flipMask(
                    packet.actorEntityId(), packet.targetEntityId(), packet.extraData(), packet.tierOrdinal(), packet.rgbColor());
            case FINALE_RETRACT -> PlaybookSingularityRenderer.retractEarly(
                    packet.actorEntityId(), packet.targetEntityId(), packet.extraData());
            default -> {
            }
        }
    }

    private static void triggerFatigueRecoil() {
        hudScale = 0.88F;
        hudScaleVel = 2.1F;
        tierPopScale = 0.80F;
        tierPopVel = 1.8F;
        shakeAmp = Math.max(shakeAmp, 3.6F);
        rimFlashAlpha = 0.92F;
        rimFlashColor = 0xFFFF3648;
    }

    private static boolean isLiveCombatActive() {
        boolean encore = tier == PlaybookState.Tier.SSS && encoreTicks > 0;
        return currentStyleOrdinal >= 0 || tier != PlaybookState.Tier.NONE || encore;
    }

    private static void snapshotDisplayState() {
        displayTier = tier;
        displayStyleOrdinal = currentStyleOrdinal;
        displayLitCount = litCount;
        displayPackedLitStyles = packedLitStyles;
        displayFinaleRequired = finaleRequiredStyles;
        displaySameStyleActs = sameStyleActs;
        displayGraceActs = graceActs;
        displayPatienceTicks = patienceTicks;
        displayMaxPatienceTicks = maxPatienceTicks;
        displayEncoreTicks = encoreTicks;
        displayMaxEncoreTicks = maxEncoreTicks;
    }

    private static void resetMotionState() {
        smoothedHudY = -1.0F;
        smoothedMasksOffset = -1.0F;
        hudAlpha = 0.0F;
        hudSlideY = 6.0F;
        hudScale = 1.0F;
        hudScaleVel = 0.0F;
        tierPopScale = 1.0F;
        tierPopVel = 0.0F;
        tierFlashAlpha = 0.0F;
        shakeAmp = 0.0F;
        shakePhase = 0.0F;
        sweepProgress = 0.0F;
        rimFlashAlpha = 0.0F;
        previousMaskStyle = -1;
        activeMaskStyle = -1;
        maskFlipProgress = 0.0F;
        maskFlashAlpha = 0.0F;
        Arrays.fill(SLOT_POP_TIMERS, 0.0F);
        lastFrameNanos = 0L;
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
        settingsMask = PlaybookSettings.DEFAULT_MASK;
        displayTier = PlaybookState.Tier.NONE;
        displayStyleOrdinal = -1;
        displayLitCount = 0;
        displayPackedLitStyles = 0;
        displaySameStyleActs = 0;
        displayPatienceTicks = 0;
        displayEncoreTicks = 0;
        PlaybookState.clearClientLocalQuickSwap();
        PlaybookQuickSwapHooks.clearAllClient();
        resetMotionState();
        PlaybookSingularityRenderer.clear();
        PlaybookFinaleFeedback.clear();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            PlaybookQuickSwapHooks.pruneInactiveRangedBoost(mc.player);
        }
        if (mc == null || !mc.isPaused()) {
            if (patienceTicks > 0) {
                patienceTicks--;
            }
            if (encoreTicks > 0) {
                encoreTicks--;
            }
            PlaybookState.tickClientLocalQuickSwap();
            if (isLiveCombatActive()) {
                displayPatienceTicks = patienceTicks;
                displayEncoreTicks = encoreTicks;
            }
        }
        PlaybookSingularityRenderer.tick();
        PlaybookFinaleFeedback.tick();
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

    private static void updateMotion(boolean liveActive) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L
                ? 0.016F
                : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        lastFrameNanos = now;
        animTime += dt;

        if (liveActive) {
            hudAlpha = Math.min(1.0F, hudAlpha + dt * 7.5F);
            hudSlideY = Mth.lerp(Math.min(1.0F, dt * 14.0F), hudSlideY, 0.0F);
        } else {
            hudAlpha = Math.max(0.0F, hudAlpha - dt * 4.5F);
            hudSlideY = Mth.lerp(Math.min(1.0F, dt * 10.0F), hudSlideY, 4.0F);
            if (hudAlpha <= 0.005F) {
                hudAlpha = 0.0F;
                smoothedHudY = -1.0F;
                smoothedMasksOffset = -1.0F;
            }
        }

        float acc = (1.0F - hudScale) * 190.0F - hudScaleVel * 16.5F;
        hudScaleVel += acc * dt;
        hudScale = Mth.clamp(hudScale + hudScaleVel * dt, 0.78F, 1.32F);
        if (Math.abs(1.0F - hudScale) < 0.0015F && Math.abs(hudScaleVel) < 0.004F) {
            hudScale = 1.0F;
            hudScaleVel = 0.0F;
        }

        float tAcc = (1.0F - tierPopScale) * 235.0F - tierPopVel * 17.5F;
        tierPopVel += tAcc * dt;
        tierPopScale = Mth.clamp(tierPopScale + tierPopVel * dt, 0.75F, 1.70F);
        if (Math.abs(1.0F - tierPopScale) < 0.0015F && Math.abs(tierPopVel) < 0.004F) {
            tierPopScale = 1.0F;
            tierPopVel = 0.0F;
        }

        if (maskFlipProgress > 0.0F) {
            maskFlipProgress += dt * 4.6F;
            if (maskFlipProgress >= 1.0F) {
                maskFlipProgress = 0.0F;
                previousMaskStyle = activeMaskStyle;
            }
        }

        shakePhase += dt * 56.0F;
        shakeAmp *= (float) Math.exp(-dt * 8.5D);
        if (shakeAmp < 0.02F) {
            shakeAmp = 0.0F;
        }

        if (sweepProgress > 0.0F) {
            sweepProgress += dt * 2.85F;
            if (sweepProgress >= 1.0F) {
                sweepProgress = 0.0F;
            }
        }

        rimFlashAlpha = Math.max(0.0F, rimFlashAlpha - dt * 2.8F);
        tierFlashAlpha = Math.max(0.0F, tierFlashAlpha - dt * 3.4F);
        maskFlashAlpha = Math.max(0.0F, maskFlashAlpha - dt * 3.2F);

        for (int i = 0; i < SLOT_POP_TIMERS.length; i++) {
            if (SLOT_POP_TIMERS[i] > 0.0F) {
                SLOT_POP_TIMERS[i] = Math.max(0.0F, SLOT_POP_TIMERS[i] - dt * 3.4F);
            }
        }
    }

    public static void renderHud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !equipped || !isHudEnabled()) {
            smoothedHudY = -1.0F;
            smoothedMasksOffset = -1.0F;
            hudAlpha = 0.0F;
            lastFrameNanos = 0L;
            return;
        }

        boolean liveActive = isLiveCombatActive();
        if (!liveActive && hudAlpha <= 0.005F) {
            lastFrameNanos = 0L;
            smoothedHudY = -1.0F;
            smoothedMasksOffset = -1.0F;
            return;
        }

        updateMotion(liveActive);
        if (hudAlpha <= 0.005F) {
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();

        PlaybookState.Tier renderTier = liveActive ? tier : displayTier;
        int renderStyleOrd = liveActive ? currentStyleOrdinal : displayStyleOrdinal;
        int renderLitCount = liveActive ? litCount : displayLitCount;
        int renderPacked = liveActive ? packedLitStyles : displayPackedLitStyles;
        int slots = Mth.clamp(liveActive ? finaleRequiredStyles : displayFinaleRequired, 2, 6);
        int renderSameActs = liveActive ? sameStyleActs : displaySameStyleActs;
        int renderGraceActs = Math.max(1, liveActive ? graceActs : displayGraceActs);
        int renderPatience = liveActive ? patienceTicks : displayPatienceTicks;
        int renderMaxPatience = Math.max(1, liveActive ? maxPatienceTicks : displayMaxPatienceTicks);
        int renderEncore = liveActive ? encoreTicks : displayEncoreTicks;
        int renderMaxEncore = Math.max(1, liveActive ? maxEncoreTicks : displayMaxEncoreTicks);

        boolean encore = renderTier == PlaybookState.Tier.SSS && renderEncore > 0;
        boolean fatigued = !encore && renderSameActs > renderGraceActs;
        boolean graceWarning = !encore && !fatigued && renderSameActs == renderGraceActs && renderPatience > 0;
        float patienceRatio = Mth.clamp(Math.max(0.0F, renderPatience - (liveActive ? partialTick : 0.0F)) / renderMaxPatience, 0.0F, 1.0F);
        float encoreRatio = Mth.clamp(Math.max(0.0F, renderEncore - (liveActive ? partialTick : 0.0F)) / renderMaxEncore, 0.0F, 1.0F);

        int smallDrawSize = slots <= 4 ? 12 : (slots == 5 ? 10 : 9);
        int smallGap = slots <= 3 ? 4 : (slots == 4 ? 2 : 1);
        int masksTotalW = slots * smallDrawSize + (slots - 1) * smallGap;
        int rightW = Math.max(74, 20 + masksTotalW);
        int maskGap = 4;
        int panelW = LARGE_MASK_SIZE + maskGap + rightW;
        int panelH = 26;

        int yOffset = GooseClientConfig.playbookHudYOffset();
        int preferredY = height - 48 - panelH + yOffset;
        int allocatedY = BottomRightHudLayout.allocate(preferredY, panelH);

        if (smoothedHudY < 0.0F || Math.abs(allocatedY - smoothedHudY) > 64.0F) {
            smoothedHudY = allocatedY;
        } else {
            smoothedHudY = Mth.lerp(0.32F, smoothedHudY, allocatedY);
        }

        int panelX = Mth.clamp(width - panelW - 10, 6, Math.max(6, width - panelW - 6));
        int panelY = Mth.clamp(Math.round(smoothedHudY + hudSlideY), 6, Math.max(6, height - panelH - 6));

        float extraTremorX = 0.0F;
        if (fatigued) {
            extraTremorX = Mth.sin(animTime * 58.0F) * 1.15F;
        } else if (graceWarning && patienceRatio < 0.32F) {
            extraTremorX = Mth.sin(animTime * 46.0F) * 0.45F;
        }
        float sx = Mth.sin(shakePhase * 1.1F) * shakeAmp + extraTremorX;
        float sy = Mth.cos(shakePhase * 1.7F) * shakeAmp * 0.45F;

        int styleRgb = colorForStyleOrdinal(renderStyleOrd);
        float alpha = hudAlpha;

        PoseStack pose = g.pose();
        pose.pushPose();
        float pivotX = panelX + panelW * 0.5F;
        float pivotY = panelY + panelH * 0.5F;
        pose.translate(pivotX + sx, pivotY + sy, 0.0F);
        pose.scale(hudScale, hudScale, 1.0F);
        pose.translate(-pivotX, -pivotY, 0.0F);

        int bigMaskX = panelX;
        int bigMaskY = panelY + 1;
        drawLargeOperaMask(g, bigMaskX, bigMaskY, renderStyleOrd, encore, fatigued, alpha);

        int rightX = panelX + LARGE_MASK_SIZE + maskGap;
        int topRowY = panelY + 1;
        String gradeLabel = resolveGradeLabel(renderTier, fatigued);
        float gradeBaseScale = resolveGradeBaseScale(renderTier, fatigued);
        int gradeGap = renderTier == PlaybookState.Tier.SSS ? 3 : 4;
        float targetMasksOffset = Math.round(mc.font.width(gradeLabel) * gradeBaseScale) + gradeGap;
        if (smoothedMasksOffset < 0.0F) {
            smoothedMasksOffset = targetMasksOffset;
        } else {
            smoothedMasksOffset = Mth.lerp(0.28F, smoothedMasksOffset, targetMasksOffset);
        }
        int masksStartX = rightX + Math.round(smoothedMasksOffset);
        drawGradeLabel(g, mc, rightX, topRowY + 6.0F, gradeLabel, gradeBaseScale, renderTier, encore, fatigued, alpha);
        drawSmallOperaMasks(g, masksStartX, topRowY, slots, smallDrawSize, smallGap,
                renderLitCount, renderPacked, renderStyleOrd, encore, fatigued, alpha);

        int barX = rightX;
        int barY = panelY + 18;
        int barW = rightW;
        int barH = 5;
        drawPatienceFlowBar(g, barX, barY, barW, barH, styleRgb, renderGraceActs,
                patienceRatio, encoreRatio, encore, fatigued, graceWarning, alpha);

        pose.popPose();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void drawLargeOperaMask(GuiGraphics g, int x, int y,
                                           int currentOrd,
                                           boolean encore, boolean fatigued,
                                           float alpha) {
        float cx = x + LARGE_MASK_SIZE * 0.5F;
        float cy = y + LARGE_MASK_SIZE * 0.5F;

        int drawOrd = currentOrd;
        float flipScaleX = 1.0F;
        float flipBoostY = 1.0F;
        if (maskFlipProgress > 0.0F && maskFlipProgress < 1.0F) {
            if (maskFlipProgress < 0.5F) {
                drawOrd = previousMaskStyle >= 0 ? previousMaskStyle : currentOrd;
                float u = maskFlipProgress * 2.0F;
                flipScaleX = Math.max(0.06F, Mth.cos(u * Mth.HALF_PI));
                flipBoostY = 1.0F + 0.06F * u;
            } else {
                drawOrd = activeMaskStyle >= 0 ? activeMaskStyle : currentOrd;
                float u = (maskFlipProgress - 0.5F) * 2.0F;
                float overshoot = 1.0F + 0.12F * Mth.sin(u * Mth.PI) * (1.0F - u);
                flipScaleX = Math.max(0.06F, Mth.sin(u * Mth.HALF_PI) * overshoot);
                flipBoostY = 1.0F + 0.06F * (1.0F - u);
            }
        }

        int spriteU = (drawOrd >= 0 && drawOrd < CombatStyle.VALUES.length)
                ? drawOrd * LARGE_MASK_SIZE
                : LARGE_EMPTY_U;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0.0F);
        pose.scale(flipScaleX, flipBoostY, 1.0F);
        pose.translate(-LARGE_MASK_SIZE * 0.5F, -LARGE_MASK_SIZE * 0.5F, 0.0F);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        float tintR = 1.0F;
        float tintG = 1.0F;
        float tintB = 1.0F;
        if (fatigued) {
            float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
            tintR = 0.88F + 0.12F * beat;
            tintG = 0.56F - 0.10F * beat;
            tintB = 0.58F - 0.10F * beat;
        } else if (encore) {
            float shimmer = 0.08F * (0.5F + 0.5F * Mth.sin(animTime * 9.0F));
            tintR = 1.0F;
            tintG = 0.96F + shimmer * 0.5F;
            tintB = 0.86F + shimmer;
        }

        RenderSystem.setShaderColor(tintR, tintG, tintB, alpha);
        g.blit(MASKS_TEXTURE, 0, 0, LARGE_MASK_SIZE, LARGE_MASK_SIZE,
                spriteU, 0.0F, LARGE_MASK_SIZE, LARGE_MASK_SIZE, TEX_W, TEX_H);

        if (fatigued) {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
            g.blit(MASKS_TEXTURE, 0, 0, LARGE_MASK_SIZE, LARGE_MASK_SIZE,
                    LARGE_CRACK_U, 0.0F, LARGE_MASK_SIZE, LARGE_MASK_SIZE, TEX_W, TEX_H);
        }

        if (maskFlashAlpha > 0.03F) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(1.0F, 0.98F, 0.90F, maskFlashAlpha * 0.55F * alpha);
            g.blit(MASKS_TEXTURE, 0, 0, LARGE_MASK_SIZE, LARGE_MASK_SIZE,
                    spriteU, 0.0F, LARGE_MASK_SIZE, LARGE_MASK_SIZE, TEX_W, TEX_H);
            RenderSystem.defaultBlendFunc();
        }

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        pose.popPose();
    }

    private static String resolveGradeLabel(PlaybookState.Tier renderTier, boolean fatigued) {
        if (fatigued) {
            return renderTier == PlaybookState.Tier.NONE ? "×" : renderTier.label();
        }
        return renderTier == PlaybookState.Tier.NONE ? "—" : renderTier.label();
    }

    private static float resolveGradeBaseScale(PlaybookState.Tier renderTier, boolean fatigued) {
        if (renderTier == PlaybookState.Tier.SSS) {
            return 0.96F;
        }
        return (!fatigued && renderTier == PlaybookState.Tier.NONE) ? 1.00F : 1.04F;
    }

    private static void drawGradeLabel(GuiGraphics g, Minecraft mc, int leftEdgeX, float centerY,
                                       String label, float baseScale,
                                       PlaybookState.Tier renderTier, boolean encore, boolean fatigued,
                                       float alpha) {
        int mainRgb;
        int glowRgb;
        if (fatigued) {
            float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
            mainRgb = lerpColor(0xFFE63946, 0xFFFF9EA6, beat * 0.55F) & 0xFFFFFF;
            glowRgb = 0xFF2B3A;
        } else if (renderTier == PlaybookState.Tier.NONE) {
            mainRgb = 0x7A708C;
            glowRgb = 0x2E2640;
        } else {
            switch (renderTier) {
                case B -> {
                    mainRgb = 0x6BF0AE;
                    glowRgb = 0x26C47E;
                }
                case A -> {
                    mainRgb = 0x72E4FF;
                    glowRgb = 0x2BA8F0;
                }
                case S -> {
                    mainRgb = 0xFFE266;
                    glowRgb = 0xFFAE24;
                }
                case SS -> {
                    mainRgb = 0xF596FF;
                    glowRgb = 0xC84DFF;
                }
                case SSS -> {
                    float shimmer = 0.5F + 0.5F * Mth.sin(animTime * 10.0F);
                    mainRgb = lerpColor(0xFFFFDF6B, 0xFFFFFBE0, shimmer * 0.65F) & 0xFFFFFF;
                    glowRgb = 0xFFCC33;
                }
                default -> {
                    mainRgb = 0xC5D0DE;
                    glowRgb = 0x556070;
                }
            }
        }

        if (tierFlashAlpha > 0.03F && !fatigued) {
            mainRgb = lerpColor(0xFF000000 | mainRgb, 0xFFFFFFFF, tierFlashAlpha * 0.72F) & 0xFFFFFF;
        }

        float scale = baseScale * tierPopScale;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(leftEdgeX, centerY, 0.0F);
        pose.scale(scale, scale, 1.0F);

        if (renderTier.ordinal() >= PlaybookState.Tier.S.ordinal() || fatigued) {
            float glowAlpha = (encore ? 0.42F : (fatigued ? 0.36F : 0.26F)) * alpha;
            int glowCol = withAlpha(glowRgb, glowAlpha);
            if ((glowCol >>> 24) > 4) {
                g.drawString(mc.font, label, -1, -4, glowCol, false);
                g.drawString(mc.font, label, 1, -4, glowCol, false);
                g.drawString(mc.font, label, 0, -5, glowCol, false);
                g.drawString(mc.font, label, 0, -3, glowCol, false);
            }
        }

        int textCol = withAlpha(mainRgb, alpha);
        if ((textCol >>> 24) > 4) {
            g.drawString(mc.font, label, 0, -4, textCol, true);
        }
        pose.popPose();
    }

    private static void drawSmallOperaMasks(GuiGraphics g, int startX, int y,
                                            int slots, int drawSize, int gap,
                                            int curLitCount, int packedStyles, int curStyleOrd,
                                            boolean encore, boolean fatigued, float alpha) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, MASKS_TEXTURE);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        int verticalOffset = (12 - drawSize) / 2;
        Matrix4f mat = g.pose().last().pose();
        float invTexW = 1.0F / TEX_W;
        float invTexH = 1.0F / TEX_H;
        float v0 = SMALL_ROW_V * invTexH;
        float v1 = (SMALL_ROW_V + SMALL_MASK_TEX_SIZE) * invTexH;
        float crackU0 = SMALL_CRACK_U * invTexW;
        float crackU1 = (SMALL_CRACK_U + SMALL_MASK_TEX_SIZE) * invTexW;
        float unlitU0 = SMALL_UNLIT_U * invTexW;
        float unlitU1 = (SMALL_UNLIT_U + SMALL_MASK_TEX_SIZE) * invTexW;
        int alphaByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        int unlitAlphaByte = Mth.clamp(Math.round(0.88F * alpha * 255.0F), 0, 255);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        boolean anyPopFlash = false;
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < slots; i++) {
                int sx = startX + i * (drawSize + gap);
                int sy = y + verticalOffset;
                int styleOrd = i < curLitCount ? PlaybookSyncPacket.unpackLitStyleOrdinal(packedStyles, i) : -1;
                boolean lit = styleOrd >= 0 && styleOrd < CombatStyle.VALUES.length;
                boolean isCurrent = lit && styleOrd == curStyleOrd;

                float pop = i < SLOT_POP_TIMERS.length ? SLOT_POP_TIMERS[i] : 0.0F;
                float liftY = pop > 0.01F ? -Mth.sin(pop * Mth.PI) * 2.2F : 0.0F;
                if (encore && lit) {
                    liftY += Mth.sin(animTime * 8.0F - i * 0.85F) * 0.75F;
                }
                float half = drawSize * 0.5F * (1.0F + pop * 0.22F);
                float mcx = sx + drawSize * 0.5F;
                float mcy = sy + drawSize * 0.5F + liftY;
                float x0 = mcx - half, x1 = mcx + half, y0 = mcy - half, y1 = mcy + half;

                if (lit) {
                    float u0 = (styleOrd * SMALL_MASK_TEX_SIZE) * invTexW;
                    float u1 = ((styleOrd + 1) * SMALL_MASK_TEX_SIZE) * invTexW;
                    int r = 255, gr = 255, b = 255, a = alphaByte;
                    if (fatigued) {
                        if (isCurrent) {
                            gr = 148;
                            b = 148;
                        } else {
                            r = 148;
                            gr = 128;
                            b = 138;
                            a = Mth.clamp(Math.round(alpha * 0.82F * 255.0F), 0, 255);
                        }
                    }
                    emitHudTexturedQuad(buf, mat, x0, y0, x1, y1, u0, v0, u1, v1, r, gr, b, a);
                    if (fatigued && isCurrent) {
                        emitHudTexturedQuad(buf, mat, x0, y0, x1, y1, crackU0, v0, crackU1, v1, 255, 255, 255, alphaByte);
                    }
                    if (pop > 0.04F) {
                        anyPopFlash = true;
                    }
                } else {
                    emitHudTexturedQuad(buf, mat, x0, y0, x1, y1, unlitU0, v0, unlitU1, v1, 255, 255, 255, unlitAlphaByte);
                }
            }
            tess.end();

            if (anyPopFlash) {
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (int i = 0; i < slots; i++) {
                    float pop = i < SLOT_POP_TIMERS.length ? SLOT_POP_TIMERS[i] : 0.0F;
                    if (pop <= 0.04F) {
                        continue;
                    }
                    int styleOrd = i < curLitCount ? PlaybookSyncPacket.unpackLitStyleOrdinal(packedStyles, i) : -1;
                    if (styleOrd < 0 || styleOrd >= CombatStyle.VALUES.length) {
                        continue;
                    }
                    int sx = startX + i * (drawSize + gap);
                    int sy = y + verticalOffset;
                    float liftY = -Mth.sin(pop * Mth.PI) * 2.2F;
                    if (encore) {
                        liftY += Mth.sin(animTime * 8.0F - i * 0.85F) * 0.75F;
                    }
                    float half = drawSize * 0.5F * (1.0F + pop * 0.22F);
                    float mcx = sx + drawSize * 0.5F;
                    float mcy = sy + drawSize * 0.5F + liftY;
                    float u0 = (styleOrd * SMALL_MASK_TEX_SIZE) * invTexW;
                    float u1 = ((styleOrd + 1) * SMALL_MASK_TEX_SIZE) * invTexW;
                    int fa = Mth.clamp(Math.round(pop * 0.65F * alpha * 255.0F), 0, 255);
                    emitHudTexturedQuad(buf, mat, mcx - half, mcy - half, mcx + half, mcy + half,
                            u0, v0, u1, v1, 255, 250, 235, fa);
                }
                tess.end();
            }
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.defaultBlendFunc();
        }

        for (int i = 0; i < slots; i++) {
            int sx = startX + i * (drawSize + gap);
            int sy = y + verticalOffset;
            int styleOrd = i < curLitCount ? PlaybookSyncPacket.unpackLitStyleOrdinal(packedStyles, i) : -1;
            boolean lit = styleOrd >= 0 && styleOrd < CombatStyle.VALUES.length;
            boolean isCurrent = lit && styleOrd == curStyleOrd;
            if (isCurrent && !encore) {
                int markerCol = fatigued
                        ? withAlpha(0xFF424E, 0.92F * alpha)
                        : withAlpha(brighten(colorForStyleOrdinal(styleOrd), 1.25F), 0.90F * alpha);
                g.fill(sx + 2, sy + drawSize + 1, sx + drawSize - 2, sy + drawSize + 2, markerCol);
            } else if (encore && lit) {
                int goldDot = withAlpha(0xFFE97A, (0.65F + 0.35F * Mth.sin(animTime * 8.0F - i)) * alpha);
                g.fill(sx + 2, sy + drawSize + 1, sx + drawSize - 2, sy + drawSize + 2, goldDot);
            }
        }
    }

    private static void emitHudTexturedQuad(BufferBuilder buf, Matrix4f mat,
                                            float x0, float y0, float x1, float y1,
                                            float u0, float v0, float u1, float v1,
                                            int r, int g, int b, int a) {
        buf.vertex(mat, x0, y1, 0.0F).uv(u0, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0.0F).uv(u1, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y0, 0.0F).uv(u1, v0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0, y0, 0.0F).uv(u0, v0).color(r, g, b, a).endVertex();
    }

    private static void drawPatienceFlowBar(GuiGraphics g, int x, int y, int barW, int barH,
                                            int styleRgb, int curGraceActs,
                                            float patienceRatio, float encoreRatio,
                                            boolean encore, boolean fatigued, boolean graceWarning,
                                            float alpha) {
        int borderCol;
        int glowCol = 0;

        if (encore) {
            float pulse = 0.24F + 0.22F * Mth.sin(animTime * 8.0F);
            borderCol = withAlpha(0xFFE678, 0.96F * alpha);
            glowCol = withAlpha(0xFFE066, pulse * alpha);
        } else if (fatigued) {
            float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
            borderCol = withAlpha(0xE83344, 0.96F * alpha);
            glowCol = withAlpha(0xE83144, (0.22F + beat * 0.42F) * alpha);
        } else if (graceWarning) {
            float pulse = 0.22F + 0.16F * Mth.sin(animTime * 11.0F);
            borderCol = withAlpha(0xFF9C42, 0.92F * alpha);
            glowCol = withAlpha(0xFF8C32, pulse * alpha);
        } else {
            int mutedStyle = lerpColor(0xFF3A344D, 0xFF000000 | styleRgb, 0.48F);
            borderCol = withAlpha(mutedStyle, 0.85F * alpha);
        }

        if ((glowCol >>> 24) > 2) {
            g.fill(x - 2, y - 2, x + barW + 2, y + barH + 2, glowCol);
        }
        g.fill(x - 1, y - 1, x + barW + 1, y + barH + 1, borderCol);
        g.fill(x, y, x + barW, y + barH, withAlpha(0x0A0812, 0.86F * alpha));

        int ix = x + 1;
        int iy = y + 1;
        int innerW = barW - 2;
        int innerH = barH - 2;

        g.fill(ix, iy, ix + innerW, iy + innerH, withAlpha(0x21192D, 0.45F * alpha));

        if (encore) {
            int fillW = Math.round(innerW * encoreRatio);
            if (fillW > 0) {
                fillHorizontalGradient(g, ix, iy, fillW, innerH,
                        withAlpha(0xE69E1E, alpha), withAlpha(0xFFFFF4A8, alpha));
                drawFlowingLuster(g, ix, iy, fillW, innerH, 0xFFFDF0, 0.42F * alpha, 2.2F);
                g.fill(ix, iy, ix + fillW, iy + 1, withAlpha(0xFFFBE0, 0.55F * alpha));
                if (fillW > 2) {
                    g.fill(ix + fillW - 2, iy, ix + fillW, iy + innerH, withAlpha(0xFFFFFF, 0.96F * alpha));
                }
            }
        } else if (fatigued) {
            float beat = (float) Math.pow(Math.max(0.0F, Mth.sin(animTime * 7.5F)), 4.0D);
            fillHorizontalGradient(g, ix, iy, innerW, innerH,
                    withAlpha(0x8C1422, alpha), withAlpha(0xFF3E4E, alpha));
            if (beat > 0.04F) {
                g.fill(ix, iy, ix + innerW, iy + innerH, withAlpha(0xFFD0D6, beat * 0.52F * alpha));
            }
            drawFlowingLuster(g, ix, iy, innerW, innerH, 0xFF8896, 0.28F * alpha, 1.8F);
        } else {
            int fillW = Math.round(innerW * patienceRatio);
            if (fillW > 0) {
                int leftCol;
                int rightCol;
                if (graceWarning) {
                    leftCol = withAlpha(0xD9651E, alpha);
                    rightCol = withAlpha(0xFFD978, alpha);
                } else {
                    leftCol = withAlpha(darken(styleRgb, 0.62F), alpha);
                    rightCol = withAlpha(brighten(styleRgb, 1.18F), alpha);
                }
                fillHorizontalGradient(g, ix, iy, fillW, innerH, leftCol, rightCol);
                drawFlowingLuster(g, ix, iy, fillW, innerH,
                        graceWarning ? 0xFFF0B8 : 0xFFFFFF, 0.34F * alpha, 1.55F);
                g.fill(ix, iy, ix + fillW, iy + 1, withAlpha(0xFFFFFF, 0.36F * alpha));
                if (fillW > 1) {
                    g.fill(ix + fillW - 1, iy, ix + fillW, iy + innerH, withAlpha(0xFFFFFF, 0.95F * alpha));
                }
            }

            if (curGraceActs > 1) {
                for (int a = 1; a < curGraceActs; a++) {
                    int tickX = ix + Math.round(innerW * (a / (float) curGraceActs));
                    if (tickX > ix && tickX < ix + innerW - 1) {
                        boolean covered = tickX < ix + fillW;
                        g.fill(tickX, iy, tickX + 1, iy + innerH,
                                withAlpha(covered ? 0x090710 : 0xA89EC0, (covered ? 0.52F : 0.34F) * alpha));
                    }
                }
            }
        }

        if (sweepProgress > 0.0F && sweepProgress < 1.0F) {
            int centerPx = ix - 8 + Math.round(sweepProgress * (innerW + 18));
            int sweepL = Math.max(ix, centerPx - 7);
            int sweepR = Math.min(ix + innerW, centerPx + 7);
            if (sweepR > sweepL) {
                g.fill(sweepL, iy, sweepR, iy + innerH, withAlpha(sweepColor, 0.45F * alpha));
                int coreL = Math.max(ix, centerPx - 2);
                int coreR = Math.min(ix + innerW, centerPx + 2);
                if (coreR > coreL) {
                    g.fill(coreL, iy, coreR, iy + innerH, withAlpha(0xFFFFFF, 0.85F * alpha));
                }
            }
        }

        if (rimFlashAlpha > 0.02F) {
            int flashCol = withAlpha(rimFlashColor, rimFlashAlpha * 0.92F * alpha);
            g.fill(x - 1, y - 1, x + barW + 1, y, flashCol);
            g.fill(x - 1, y + barH, x + barW + 1, y + barH + 1, flashCol);
            g.fill(x - 1, y - 1, x, y + barH + 1, flashCol);
            g.fill(x + barW, y - 1, x + barW + 1, y + barH + 1, flashCol);
        }
    }

    private static void drawFlowingLuster(GuiGraphics g, int x, int y, int fillW, int height,
                                          int rgb, float alpha, float speed) {
        if (fillW < 4 || alpha <= 0.02F) {
            return;
        }
        float phase = (animTime * speed) % 1.45F;
        if (phase > 1.0F) {
            return;
        }
        int bandCenter = x - 4 + Math.round(phase * (fillW + 8));
        int l = Math.max(x, bandCenter - 5);
        int r = Math.min(x + fillW, bandCenter + 5);
        if (r > l) {
            g.fill(l, y, r, y + height, withAlpha(rgb, alpha * 0.55F));
            int cl = Math.max(x, bandCenter - 2);
            int cr = Math.min(x + fillW, bandCenter + 2);
            if (cr > cl) {
                g.fill(cl, y, cr, y + height, withAlpha(rgb, alpha));
            }
        }
    }

    private static void fillHorizontalGradient(GuiGraphics g, int x, int y, int width, int height,
                                               int leftArgb, int rightArgb) {
        if (width <= 0 || height <= 0) {
            return;
        }
        org.joml.Matrix4f pose = g.pose().last().pose();
        int aL = (leftArgb >>> 24) & 0xFF, rL = (leftArgb >>> 16) & 0xFF, gL = (leftArgb >>> 8) & 0xFF, bL = leftArgb & 0xFF;
        int aR = (rightArgb >>> 24) & 0xFF, rR = (rightArgb >>> 16) & 0xFF, gR = (rightArgb >>> 8) & 0xFF, bR = rightArgb & 0xFF;
        com.mojang.blaze3d.vertex.VertexConsumer vc = g.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        vc.vertex(pose, x, y, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x, y + height, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x + width, y + height, 0.0F).color(rR, gR, bR, aR).endVertex();
        vc.vertex(pose, x + width, y, 0.0F).color(rR, gR, bR, aR).endVertex();
    }

    private static int colorForStyleOrdinal(int ordinal) {
        CombatStyle st = CombatStyle.byOrdinal(ordinal);
        return st != null ? (st.colorRgb() & 0xFFFFFF) : 0xD4B8FF;
    }

    private static int withAlpha(int rgbOrArgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
    }

    private static int brighten(int rgb, float factor) {
        int r = Mth.clamp(Math.round(((rgb >> 16) & 0xFF) * factor), 0, 255);
        int g = Mth.clamp(Math.round(((rgb >> 8) & 0xFF) * factor), 0, 255);
        int b = Mth.clamp(Math.round((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int darken(int rgb, float factor) {
        return brighten(rgb, Mth.clamp(factor, 0.0F, 1.0F));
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

    public static void renderWorld(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || PlaybookSingularityRenderer.isEmpty()) {
            return;
        }
        if (!isFinaleStageVfxEnabled()) {
            return;
        }
        PlaybookSingularityRenderer.render(event.getPoseStack(), event.getCamera(), event.getPartialTick());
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
