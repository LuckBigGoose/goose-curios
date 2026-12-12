package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.init.ModSounds;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.SkyblockIntroFinishedPacket;
import com.luckgoose.goosecurios.network.SkyblockIntroStartPacket;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 空岛入场动画客户端状态机：负责加载界面等待、时间轴推进、音效调度、长按跳过、输入/HUD 锁定及第三幕相机接管。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroClientController {

    public enum State {
        IDLE,
        PENDING_READY,
        PLAYING,
        TITLE_ONLY
    }

    private static final float SKIP_HOLD_SECONDS = 0.65F;
    private static final long READY_SETTLE_MS = 320L;
    private static final long READY_MAX_WAIT_MS = 2800L;

    private static State state = State.IDLE;
    private static int sessionId = 0;
    private static double anchorX;
    private static double anchorY;
    private static double anchorZ;
    private static float anchorYaw;
    private static float anchorPitch;

    private static long pendingStartNanos;
    private static long screenClearedNanos;
    private static long playStartNanos;
    private static float currentTimeSec;
    private static long lastTickNanos;
    private static float skipHoldSec;
    private static boolean sentFinishPacket;
    private static boolean skipAllowed = true;
    private static float audioVolume = 1.0F;

    private static String[] activeCatchphrases = {"有空再改", "啥意思", "这是设定", "不重要", "不想改", "再说吧", "修不了"};
    private static String activeEndTitle = "Chapter of Yuusha 3";
    private static String activeEndSubtitle = "祝你所向披靡，或者至少带回一个好听的故事。";
    private static SkyblockIntroTimeline.PageWindow[] activePageWindows =
            SkyblockIntroTimeline.computeCatchphraseWindows(7);

    private static boolean playedBookOpen;
    private static final boolean[] playedPageFlip = new boolean[12];
    private static final boolean[] playedPageStamp = new boolean[12];
    private static boolean playedGooseHonk;
    private static boolean playedBookSmash;
    private static boolean playedRiftPunch;
    private static boolean playedRiftRip;
    private static boolean playedRiftHeal;
    private static boolean playedMaggotGrab;
    private static boolean playedMaggotToss;
    private static boolean playedGooseKick;
    private static boolean playedMaggotImpact;
    private static boolean playedMaggotExit;
    private static boolean playedWorldShatter;
    private static boolean playedCloudReveal;
    private static final List<SoundInstance> ACTIVE_SOUNDS = new ArrayList<>(12);

    private SkyblockIntroClientController() {
    }

    public static State getState() {
        return state;
    }

    public static float getTimelineSeconds() {
        return currentTimeSec;
    }

    public static boolean isCutsceneBlocking() {
        return state == State.PENDING_READY || state == State.PLAYING;
    }

    public static boolean isInputLocked() {
        return state == State.PENDING_READY || state == State.PLAYING;
    }

    public static boolean isSkipAllowed() {
        return skipAllowed;
    }

    public static float getSkipHoldProgress() {
        return Mth.clamp(skipHoldSec / SKIP_HOLD_SECONDS, 0.0F, 1.0F);
    }

    public static String[] getActiveCatchphrases() {
        return activeCatchphrases;
    }

    public static String getActiveEndTitle() {
        return activeEndTitle;
    }

    public static String getActiveEndSubtitle() {
        return activeEndSubtitle;
    }

    public static SkyblockIntroTimeline.PageWindow[] getActivePageWindows() {
        return activePageWindows;
    }

    public static void acceptStartPacket(SkyblockIntroStartPacket packet) {
        if (packet == null) {
            return;
        }
        if (!packet.replay() && !GooseClientConfig.skyblockIntroEnabled()) {
            ModNetwork.CHANNEL.sendToServer(new SkyblockIntroFinishedPacket(packet.sessionId(), true));
            return;
        }

        stopAllSounds();
        sessionId = packet.sessionId();
        anchorX = packet.anchorX();
        anchorY = packet.anchorY();
        anchorZ = packet.anchorZ();
        anchorYaw = packet.anchorYaw();
        anchorPitch = packet.anchorPitch();
        sentFinishPacket = false;
        skipHoldSec = 0.0F;
        currentTimeSec = 0.0F;

        snapshotConfig();
        resetAudioCues();

        long now = System.nanoTime();
        pendingStartNanos = now;
        screenClearedNanos = 0L;
        lastTickNanos = now;
        state = State.PENDING_READY;

        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        // 预热静态几何缓存
        SkyblockIntroPlanetA1.get();
    }

    private static void snapshotConfig() {
        skipAllowed = GooseClientConfig.skyblockIntroAllowSkip();
        audioVolume = (float) Mth.clamp(GooseClientConfig.skyblockIntroAudioVolume(), 0.0D, 2.0D);
        List<? extends String> cfgPages = GooseClientConfig.skyblockIntroBookPages();
        if (cfgPages != null && !cfgPages.isEmpty()) {
            int n = Math.min(12, cfgPages.size());
            activeCatchphrases = new String[n];
            for (int i = 0; i < n; i++) {
                String s = cfgPages.get(i);
                activeCatchphrases[i] = (s == null || s.isBlank()) ? "有空再改" : s;
            }
        } else {
            activeCatchphrases = new String[]{"有空再改", "啥意思", "这是设定", "不重要", "不想改", "再说吧", "修不了"};
        }
        String endTitle = GooseClientConfig.skyblockIntroEndTitle();
        activeEndTitle = endTitle == null ? "" : endTitle;
        String endSub = GooseClientConfig.skyblockIntroEndSubtitle();
        activeEndSubtitle = endSub == null ? "" : endSub;
        activePageWindows = SkyblockIntroTimeline.computeCatchphraseWindows(activeCatchphrases.length);
    }

    private static void resetAudioCues() {
        playedBookOpen = false;
        for (int i = 0; i < playedPageFlip.length; i++) {
            playedPageFlip[i] = false;
            playedPageStamp[i] = false;
        }
        playedGooseHonk = false;
        playedBookSmash = false;
        playedRiftPunch = false;
        playedRiftRip = false;
        playedRiftHeal = false;
        playedMaggotGrab = false;
        playedMaggotToss = false;
        playedGooseKick = false;
        playedMaggotImpact = false;
        playedMaggotExit = false;
        playedWorldShatter = false;
        playedCloudReveal = false;
    }

    public static void clear() {
        stopAllSounds();
        state = State.IDLE;
        sessionId = 0;
        currentTimeSec = 0.0F;
        skipHoldSec = 0.0F;
        sentFinishPacket = false;
    }

    public static void tick() {
        if (state == State.IDLE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            clear();
            return;
        }

        if (state == State.PENDING_READY) {
            long now = System.nanoTime();
            long pendingElapsedMs = (now - pendingStartNanos) / 1_000_000L;
            if (mc.screen == null) {
                if (screenClearedNanos == 0L) {
                    screenClearedNanos = now;
                }
                long clearedMs = (now - screenClearedNanos) / 1_000_000L;
                if (clearedMs >= READY_SETTLE_MS || pendingElapsedMs >= READY_MAX_WAIT_MS) {
                    beginPlayback(now);
                }
            } else if (pendingElapsedMs >= READY_MAX_WAIT_MS) {
                mc.setScreen(null);
                beginPlayback(now);
            }
            lockPlayerLook(mc.player);
            return;
        }

        if (state == State.PLAYING) {
            lockPlayerLook(mc.player);
            if (mc.options.getCameraType() != CameraType.FIRST_PERSON) {
                mc.options.setCameraType(CameraType.FIRST_PERSON);
            }
        }
    }

    private static void beginPlayback(long nowNanos) {
        playStartNanos = nowNanos;
        lastTickNanos = nowNanos;
        currentTimeSec = 0.0F;
        skipHoldSec = 0.0F;
        state = State.PLAYING;
    }

    private static void lockPlayerLook(LocalPlayer player) {
        player.setYRot(anchorYaw);
        player.yRotO = anchorYaw;
        player.yHeadRot = anchorYaw;
        player.yHeadRotO = anchorYaw;
        player.setXRot(anchorPitch);
        player.xRotO = anchorPitch;
    }

    public static void advanceFrameAndRenderPost(RenderGuiEvent.Post event) {
        if (state == State.IDLE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            clear();
            return;
        }

        long now = System.nanoTime();
        float dt = Math.min(0.05F, Math.max(0.0F, (now - lastTickNanos) * 1.0E-9F));
        lastTickNanos = now;

        if (state == State.PLAYING) {
            currentTimeSec = Math.max(0.0F, (now - playStartNanos) * 1.0E-9F);
            updateSkipHold(mc, dt);
            if (state != State.PLAYING) {
                return;
            }
            triggerAudioCues(currentTimeSec);
            if (currentTimeSec >= SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS) {
                finishCutscene(false);
            }
        } else if (state == State.TITLE_ONLY) {
            currentTimeSec = Math.max(0.0F, (now - playStartNanos) * 1.0E-9F);
            if (currentTimeSec >= SkyblockIntroTimeline.TITLE_END) {
                state = State.IDLE;
                return;
            }
        }

        SkyblockIntroRenderer.renderCutscenePre(event.getGuiGraphics(), event.getPartialTick());
        SkyblockIntroRenderer.renderOverlayPost(event.getGuiGraphics());
    }

    private static void updateSkipHold(Minecraft mc, float dt) {
        if (!skipAllowed || currentTimeSec < 0.40F) {
            skipHoldSec = 0.0F;
            return;
        }
        long window = mc.getWindow().getWindow();
        boolean holding = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_SPACE)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_ESCAPE);
        if (holding) {
            skipHoldSec += dt;
            if (skipHoldSec >= SKIP_HOLD_SECONDS) {
                finishCutscene(true);
            }
        } else {
            skipHoldSec = Math.max(0.0F, skipHoldSec - dt * 2.5F);
        }
    }

    private static void finishCutscene(boolean skipped) {
        if (!sentFinishPacket) {
            sentFinishPacket = true;
            ModNetwork.CHANNEL.sendToServer(new SkyblockIntroFinishedPacket(sessionId, skipped));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) {
            lockPlayerLook(mc.player);
        }
        if (skipped) {
            stopAllSounds();
            state = State.IDLE;
            skipHoldSec = 0.0F;
        } else {
            state = State.TITLE_ONLY;
            skipHoldSec = 0.0F;
        }
    }

    private static void triggerAudioCues(float t) {
        if (audioVolume <= 0.005F) {
            return;
        }
        if (!playedBookOpen && t >= 0.12F) {
            playedBookOpen = true;
            playUiSound(ModSounds.SKYBLOCK_INTRO_PAGE_TURN.get(), 0.90F, 0.78F);
        }

        int pageTotal = activePageWindows.length;
        for (int i = 0; i < pageTotal && i < playedPageFlip.length; i++) {
            SkyblockIntroTimeline.PageWindow w = activePageWindows[i];
            boolean isClimax = (i == pageTotal - 1) && pageTotal > 1;
            float escalate = pageTotal > 2 ? Mth.clamp(i / (float) (pageTotal - 2), 0.0F, 1.0F) : 0.0F;
            if (!playedPageFlip[i] && w.flipDuration() > 0.001F && t >= w.startTime()) {
                playedPageFlip[i] = true;
                float flipPitch = isClimax ? 1.18F : (0.94F + escalate * 0.42F);
                float flipGain = isClimax ? 0.98F : (0.78F + escalate * 0.18F);
                playUiSound(ModSounds.SKYBLOCK_INTRO_PAGE_TURN.get(), flipPitch, flipGain);
            }
            if (!playedPageStamp[i] && t >= w.stampTime()) {
                playedPageStamp[i] = true;
                float stampPitch = isClimax ? 0.72F : (0.96F + escalate * 0.24F);
                float stampGain = isClimax ? 1.18F : (0.78F + escalate * 0.22F);
                playUiSound(ModSounds.SKYBLOCK_INTRO_STAMP.get(), stampPitch, stampGain);
            }
        }

        if (!playedGooseHonk && t >= SkyblockIntroTimeline.GOOSE_HONK_TIME) {
            playedGooseHonk = true;
            playUiSound(ModSounds.SKYBLOCK_INTRO_GOOSE_HONK.get(), 1.0F, 1.0F);
        }

        if (!playedBookSmash && t >= SkyblockIntroTimeline.GOOSE_SMASH_IMPACT - 0.02F) {
            playedBookSmash = true;
            playUiSound(ModSounds.SKYBLOCK_INTRO_BOOK_SMASH.get(), 1.0F, 1.0F);
        }

        if (!playedRiftPunch && t >= SkyblockIntroTimeline.RIFT_PUNCH_TIME) {
            playedRiftPunch = true;
            playUiSound(SoundEvents.GLASS_BREAK, 0.72F, 1.15F);
            playUiSound(SoundEvents.GENERIC_EXPLODE, 1.35F, 0.55F);
        }

        if (!playedRiftRip && t >= SkyblockIntroTimeline.RIFT_RIP_START + 0.08F) {
            playedRiftRip = true;
            playUiSound(SoundEvents.GLASS_BREAK, 1.08F, 0.95F);
            playUiSound(SoundEvents.ENDERMAN_TELEPORT, 0.55F, 0.85F);
        }

        if (!playedMaggotGrab && t >= SkyblockIntroTimeline.MAGGOT_GRAB_TIME) {
            playedMaggotGrab = true;
            playUiSound(SoundEvents.SLIME_SQUISH, 1.25F, 0.92F);
        }

        if (!playedRiftHeal && t >= SkyblockIntroTimeline.RIFT_HEAL_START + 0.08F) {
            playedRiftHeal = true;
            playUiSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.48F, 0.62F);
            playUiSound(SoundEvents.ENDERMAN_TELEPORT, 1.42F, 0.42F);
        }

        if (!playedMaggotToss && t >= SkyblockIntroTimeline.MAGGOT_TOSS_TIME) {
            playedMaggotToss = true;
            playUiSound(SoundEvents.SNOWBALL_THROW, 0.85F, 0.95F);
        }

        if (!playedGooseKick && t >= SkyblockIntroTimeline.GOOSE_KICK_TIME) {
            playedGooseKick = true;
            playUiSound(SoundEvents.PLAYER_ATTACK_CRIT, 0.85F, 1.15F);
            playUiSound(SoundEvents.TRIDENT_THROW, 1.18F, 1.05F);
            playUiSound(ModSounds.SKYBLOCK_INTRO_GOOSE_KICK_HONK.get(), 1.0F, 0.96F);
        }

        if (!playedMaggotImpact && t >= SkyblockIntroTimeline.MAGGOT_IMPACT_TIME - 0.02F) {
            playedMaggotImpact = true;
            playUiSound(SoundEvents.GENERIC_EXPLODE, 0.80F, 0.92F);
            playUiSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F, 0.88F);
        }

        if (!playedMaggotExit && t >= SkyblockIntroTimeline.MAGGOT_EXIT_TIME - 0.02F) {
            playedMaggotExit = true;
            playUiSound(SoundEvents.GENERIC_EXPLODE, 1.12F, 0.86F);
            playUiSound(SoundEvents.GLASS_BREAK, 0.62F, 0.95F);
        }

        if (!playedWorldShatter && t >= SkyblockIntroTimeline.WORLD_SHATTER_TIME - 0.04F) {
            playedWorldShatter = true;
            playUiSound(ModSounds.SKYBLOCK_INTRO_PLANET_SHATTER.get(), 1.0F, 1.0F);
        }

        if (!playedCloudReveal && t >= SkyblockIntroTimeline.DOT_ZOOM_START) {
            playedCloudReveal = true;
            playUiSound(ModSounds.SKYBLOCK_INTRO_VOID_FOCUS.get(), 1.0F, 0.95F);
        }
    }

    private static void playUiSound(SoundEvent sound, float pitch, float baseGain) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getSoundManager() == null) {
            return;
        }
        SoundInstance inst = SimpleSoundInstance.forUI(sound, pitch, baseGain * audioVolume);
        ACTIVE_SOUNDS.add(inst);
        mc.getSoundManager().play(inst);
    }

    private static void stopAllSounds() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) {
            for (int i = 0; i < ACTIVE_SOUNDS.size(); i++) {
                mc.getSoundManager().stop(ACTIVE_SOUNDS.get(i));
            }
        }
        ACTIVE_SOUNDS.clear();
    }

    @Nullable
    public static SkyblockIntroTimeline.CameraDivePose sampleLiveCameraDive(float partialTick) {
        if (state != State.PLAYING || currentTimeSec < SkyblockIntroTimeline.CLOUD_DIVE_START) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        double eyeY = player != null ? (anchorY + player.getEyeHeight()) : (anchorY + 1.62D);
        return SkyblockIntroTimeline.computeWorldDivePose(
                currentTimeSec, anchorX, eyeY, anchorZ, anchorYaw, anchorPitch);
    }

    public static void applyCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        SkyblockIntroTimeline.CameraDivePose pose = sampleLiveCameraDive((float) event.getPartialTick());
        if (pose == null) {
            return;
        }
        event.setYaw(pose.yaw());
        event.setPitch(pose.pitch());
        event.setRoll(pose.roll());
    }

    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!isInputLocked()) {
            return;
        }
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (isCutsceneBlocking()) {
            event.setCanceled(true);
        }
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (isCutsceneBlocking()) {
            event.setCanceled(true);
        }
    }
}
