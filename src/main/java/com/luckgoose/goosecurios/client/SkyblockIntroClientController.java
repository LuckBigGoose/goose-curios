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
import java.util.function.Supplier;

import static com.luckgoose.goosecurios.client.SkyblockIntroTimeline.*;

/** 空岛入场动画客户端状态机（加载等待、时间轴推进、声明式音效调度、跳过控制与第三幕相机接管）。 */
@OnlyIn(Dist.CLIENT)
public final class SkyblockIntroClientController {

    public enum State { IDLE, PENDING_READY, PLAYING, TITLE_ONLY }
    private record AudioCue(float time, Supplier<SoundEvent> sound, float pitch, float gain) {}

    private static final float SKIP_HOLD_SECONDS = 0.65F, WORLD_PREWARM_SECONDS = 1.00F;
    private static final long READY_SETTLE_MS = 320L, READY_MAX_WAIT_MS = 2800L;
    private static final String[] DEFAULT_PAGES = {"有空再改", "啥意思", "这是设定", "不重要", "不想改", "再说吧", "修不了"};

    private static final class AudioCues {
        static final AudioCue[] FIXED = {
                new AudioCue(0.12F, ModSounds.SKYBLOCK_INTRO_PAGE_TURN, 0.90F, 0.78F),
                new AudioCue(GOOSE_HONK_TIME, ModSounds.SKYBLOCK_INTRO_GOOSE_HONK, 1.00F, 1.00F),
                new AudioCue(GOOSE_SMASH_IMPACT - 0.02F, ModSounds.SKYBLOCK_INTRO_BOOK_SMASH, 1.00F, 1.00F),
                new AudioCue(RIFT_PUNCH_TIME, () -> SoundEvents.GLASS_BREAK, 0.72F, 1.15F),
                new AudioCue(RIFT_PUNCH_TIME, () -> SoundEvents.GENERIC_EXPLODE, 1.35F, 0.55F),
                new AudioCue(RIFT_RIP_START + 0.08F, () -> SoundEvents.GLASS_BREAK, 1.08F, 0.95F),
                new AudioCue(RIFT_RIP_START + 0.08F, () -> SoundEvents.ENDERMAN_TELEPORT, 0.55F, 0.85F),
                new AudioCue(MAGGOT_GRAB_TIME, () -> SoundEvents.SLIME_SQUISH, 1.25F, 0.92F),
                new AudioCue(RIFT_HEAL_START + 0.08F, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.48F, 0.62F),
                new AudioCue(RIFT_HEAL_START + 0.08F, () -> SoundEvents.ENDERMAN_TELEPORT, 1.42F, 0.42F),
                new AudioCue(MAGGOT_TOSS_TIME, () -> SoundEvents.SNOWBALL_THROW, 0.85F, 0.95F),
                new AudioCue(GOOSE_KICK_TIME, () -> SoundEvents.PLAYER_ATTACK_CRIT, 0.85F, 1.15F),
                new AudioCue(GOOSE_KICK_TIME, () -> SoundEvents.TRIDENT_THROW, 1.18F, 1.05F),
                new AudioCue(GOOSE_KICK_TIME, ModSounds.SKYBLOCK_INTRO_GOOSE_KICK_HONK, 1.00F, 0.96F),
                new AudioCue(MAGGOT_IMPACT_TIME - 0.02F, () -> SoundEvents.GENERIC_EXPLODE, 0.80F, 0.92F),
                new AudioCue(MAGGOT_IMPACT_TIME - 0.02F, () -> SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F, 0.88F),
                new AudioCue(MAGGOT_EXIT_TIME - 0.02F, () -> SoundEvents.GENERIC_EXPLODE, 1.12F, 0.86F),
                new AudioCue(MAGGOT_EXIT_TIME - 0.02F, () -> SoundEvents.GLASS_BREAK, 0.62F, 0.95F),
                new AudioCue(WORLD_SHATTER_TIME - 0.04F, ModSounds.SKYBLOCK_INTRO_PLANET_SHATTER, 1.00F, 1.00F),
                new AudioCue(DOT_ZOOM_START, ModSounds.SKYBLOCK_INTRO_VOID_FOCUS, 1.00F, 0.95F)
        };
    }

    private static State state = State.IDLE;
    private static int sessionId, playedCueMask, playedFlipMask, playedStampMask;
    private static double anchorX, anchorY, anchorZ;
    private static float anchorYaw, anchorPitch, currentTimeSec, skipHoldSec, audioVolume = 1.0F;
    private static long pendingStartNanos, screenClearedNanos, playStartNanos, lastTickNanos;
    private static boolean sentFinishPacket, skipAllowed = true;
    private static String[] activeCatchphrases = DEFAULT_PAGES;
    private static String activeEndTitle = "Chapter of Yuusha 3", activeEndSubtitle = "祝你所向披靡，或者至少带回一个好听的故事。";
    private static PageWindow[] activePageWindows = computeCatchphraseWindows(7);
    private static final List<SoundInstance> ACTIVE_SOUNDS = new ArrayList<>(12);

    private SkyblockIntroClientController() {}

    public static State getState() { return state; }
    public static float getTimelineSeconds() { return currentTimeSec; }
    public static boolean isCutsceneBlocking() { return state == State.PENDING_READY || state == State.PLAYING; }
    public static boolean isInputLocked() { return isCutsceneBlocking(); }
    public static boolean isSkipAllowed() { return skipAllowed; }
    public static float getSkipHoldProgress() { return Mth.clamp(skipHoldSec / SKIP_HOLD_SECONDS, 0.0F, 1.0F); }
    public static String[] getActiveCatchphrases() { return activeCatchphrases; }
    public static String getActiveEndTitle() { return activeEndTitle; }
    public static String getActiveEndSubtitle() { return activeEndSubtitle; }
    public static PageWindow[] getActivePageWindows() { return activePageWindows; }

    /** 第一、二幕不透明全屏期间跳过世界与 Oculus 光影渲染，末段留出 1s 预热空岛区块。 */
    public static boolean shouldSuppressWorldRender() {
        return state == State.PENDING_READY || (state == State.PLAYING && currentTimeSec < ACT2_END - WORLD_PREWARM_SECONDS);
    }

    public static void acceptStartPacket(SkyblockIntroStartPacket p) {
        if (p == null) return;
        if (!p.replay() && !GooseClientConfig.skyblockIntroEnabled()) {
            ModNetwork.CHANNEL.sendToServer(new SkyblockIntroFinishedPacket(p.sessionId(), true));
            return;
        }
        stopAllSounds();
        sessionId = p.sessionId(); anchorX = p.anchorX(); anchorY = p.anchorY(); anchorZ = p.anchorZ();
        anchorYaw = p.anchorYaw(); anchorPitch = p.anchorPitch();
        sentFinishPacket = false; skipHoldSec = currentTimeSec = 0.0F; playedCueMask = playedFlipMask = playedStampMask = 0;

        skipAllowed = GooseClientConfig.skyblockIntroAllowSkip();
        audioVolume = (float) Mth.clamp(GooseClientConfig.skyblockIntroAudioVolume(), 0.0D, 2.0D);
        List<? extends String> cfgPages = GooseClientConfig.skyblockIntroBookPages();
        if (cfgPages != null && !cfgPages.isEmpty()) {
            activeCatchphrases = new String[Math.min(12, cfgPages.size())];
            for (int i = 0; i < activeCatchphrases.length; i++) {
                String s = cfgPages.get(i);
                activeCatchphrases[i] = (s == null || s.isBlank()) ? "有空再改" : s;
            }
        } else {
            activeCatchphrases = DEFAULT_PAGES;
        }
        String et = GooseClientConfig.skyblockIntroEndTitle(), es = GooseClientConfig.skyblockIntroEndSubtitle();
        activeEndTitle = et == null ? "" : et; activeEndSubtitle = es == null ? "" : es;
        activePageWindows = computeCatchphraseWindows(activeCatchphrases.length);

        long now = System.nanoTime();
        pendingStartNanos = lastTickNanos = now; screenClearedNanos = 0L; state = State.PENDING_READY;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) mc.options.setCameraType(CameraType.FIRST_PERSON);
        SkyblockIntroPlanetA1.get();
    }

    public static void clear() {
        stopAllSounds();
        SkyblockIntroRenderer.releaseGpuResources();
        state = State.IDLE; sessionId = 0; currentTimeSec = skipHoldSec = 0.0F; sentFinishPacket = false;
    }

    public static void tick() {
        if (state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) { clear(); return; }
        if (state == State.PENDING_READY) {
            long now = System.nanoTime(), elapsedMs = (now - pendingStartNanos) / 1_000_000L;
            if (mc.screen == null) {
                if (screenClearedNanos == 0L) screenClearedNanos = now;
                if ((now - screenClearedNanos) / 1_000_000L >= READY_SETTLE_MS || elapsedMs >= READY_MAX_WAIT_MS) beginPlayback(now);
            } else if (elapsedMs >= READY_MAX_WAIT_MS) {
                mc.setScreen(null); beginPlayback(now);
            }
            lockPlayerLook(mc.player);
        } else if (state == State.PLAYING) {
            lockPlayerLook(mc.player);
            if (mc.options.getCameraType() != CameraType.FIRST_PERSON) mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
    }

    private static void beginPlayback(long now) { playStartNanos = lastTickNanos = now; currentTimeSec = skipHoldSec = 0.0F; state = State.PLAYING; }

    private static void lockPlayerLook(LocalPlayer p) {
        p.setYRot(anchorYaw); p.yRotO = p.yHeadRot = p.yHeadRotO = anchorYaw;
        p.setXRot(anchorPitch); p.xRotO = anchorPitch;
    }

    public static void advanceFrameAndRenderPost(RenderGuiEvent.Post event) {
        if (state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) { clear(); return; }
        long now = System.nanoTime();
        float dt = Math.min(0.05F, Math.max(0.0F, (now - lastTickNanos) * 1.0E-9F));
        lastTickNanos = now;

        if (state == State.PLAYING) {
            currentTimeSec = Math.max(0.0F, (now - playStartNanos) * 1.0E-9F);
            if (!skipAllowed || currentTimeSec < 0.40F) skipHoldSec = 0.0F;
            else if (InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_SPACE) || InputConstants.isKeyDown(mc.getWindow().getWindow(), GLFW.GLFW_KEY_ESCAPE)) {
                if ((skipHoldSec += dt) >= SKIP_HOLD_SECONDS) { finishCutscene(true); return; }
            } else skipHoldSec = Math.max(0.0F, skipHoldSec - dt * 2.5F);
            triggerAudioCues(currentTimeSec);
            if (currentTimeSec >= TOTAL_CUTSCENE_SECONDS) finishCutscene(false);
        } else if (state == State.TITLE_ONLY) {
            currentTimeSec = Math.max(0.0F, (now - playStartNanos) * 1.0E-9F);
            if (currentTimeSec >= TITLE_END) { state = State.IDLE; return; }
        }
        SkyblockIntroRenderer.renderCutscenePre(event.getGuiGraphics(), event.getPartialTick());
        SkyblockIntroRenderer.renderOverlayPost(event.getGuiGraphics());
    }

    private static void finishCutscene(boolean skipped) {
        if (!sentFinishPacket) {
            sentFinishPacket = true;
            ModNetwork.CHANNEL.sendToServer(new SkyblockIntroFinishedPacket(sessionId, skipped));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) lockPlayerLook(mc.player);
        SkyblockIntroRenderer.releaseGpuResources();
        skipHoldSec = 0.0F;
        if (skipped) { stopAllSounds(); state = State.IDLE; } else state = State.TITLE_ONLY;
    }

    private static void triggerAudioCues(float t) {
        if (audioVolume <= 0.005F) return;
        int n = activePageWindows.length;
        for (int i = 0; i < n && i < 12; i++) {
            int bit = 1 << i; PageWindow w = activePageWindows[i];
            boolean climax = (i == n - 1) && n > 1;
            float esc = n > 2 ? Mth.clamp(i / (float) (n - 2), 0.0F, 1.0F) : 0.0F;
            if ((playedFlipMask & bit) == 0 && w.flipDuration() > 0.001F && t >= w.startTime()) {
                playedFlipMask |= bit;
                playUiSound(ModSounds.SKYBLOCK_INTRO_PAGE_TURN.get(), climax ? 1.18F : 0.94F + esc * 0.42F, climax ? 0.98F : 0.78F + esc * 0.18F);
            }
            if ((playedStampMask & bit) == 0 && t >= w.stampTime()) {
                playedStampMask |= bit;
                playUiSound(ModSounds.SKYBLOCK_INTRO_STAMP.get(), climax ? 0.72F : 0.96F + esc * 0.24F, climax ? 1.18F : 0.78F + esc * 0.22F);
            }
        }
        AudioCue[] cues = AudioCues.FIXED;
        for (int i = 0; i < cues.length; i++) {
            int bit = 1 << i; AudioCue c = cues[i];
            if ((playedCueMask & bit) == 0 && t >= c.time()) { playedCueMask |= bit; playUiSound(c.sound().get(), c.pitch(), c.gain()); }
        }
    }

    private static void playUiSound(SoundEvent sound, float pitch, float gain) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getSoundManager() == null) return;
        SoundInstance inst = SimpleSoundInstance.forUI(sound, pitch, gain * audioVolume);
        ACTIVE_SOUNDS.add(inst);
        mc.getSoundManager().play(inst);
    }

    private static void stopAllSounds() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSoundManager() != null) for (int i = 0; i < ACTIVE_SOUNDS.size(); i++) mc.getSoundManager().stop(ACTIVE_SOUNDS.get(i));
        ACTIVE_SOUNDS.clear();
    }

    @Nullable
    public static CameraDivePose sampleLiveCameraDive(float partialTick) {
        if (state != State.PLAYING || currentTimeSec < CLOUD_DIVE_START) return null;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc != null ? mc.player : null;
        return computeWorldDivePose(currentTimeSec, anchorX, anchorY + (p != null ? p.getEyeHeight() : 1.62D), anchorZ, anchorYaw, anchorPitch);
    }

    public static void applyCameraAngles(ViewportEvent.ComputeCameraAngles e) {
        CameraDivePose pose = sampleLiveCameraDive((float) e.getPartialTick());
        if (pose != null) { e.setYaw(pose.yaw()); e.setPitch(pose.pitch()); e.setRoll(pose.roll()); }
    }

    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!isInputLocked()) return;
        var in = e.getInput();
        in.forwardImpulse = in.leftImpulse = 0.0F;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
    }

    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre e) { if (isCutsceneBlocking()) e.setCanceled(true); }
    public static void onRenderHand(RenderHandEvent e) { if (isCutsceneBlocking()) e.setCanceled(true); }
}
