package com.luckgoose.goosecurios.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkyblockIntroTimelineTest {

    @Test
    void stagesProgressMonotonicallyAcrossFullSequence() {
        assertEquals(SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE, SkyblockIntroTimeline.stageAt(0.0F));
        assertEquals(SkyblockIntroTimeline.Stage.ACT1_BOOK_AND_GOOSE, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.GOOSE_SMASH_IMPACT));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PANORAMIC_THROW, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.PANORAMA_START));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PANORAMIC_THROW, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.PANORAMA_SETTLE));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PANORAMIC_THROW, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.RIFT_PUNCH_TIME));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PANORAMIC_THROW, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.GOOSE_KICK_TIME));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.PLANET_SCENE_START));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.MAGGOT_IMPACT_TIME));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.MAGGOT_EXIT_TIME));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.SPLASH_OUT_START));
        assertEquals(SkyblockIntroTimeline.Stage.ACT2_PLANET_SHATTER, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.DOT_ZOOM_START + 0.5F));
        assertEquals(SkyblockIntroTimeline.Stage.ACT3_CLOUD_AND_LANDING, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.CLOUD_DIVE_START));
        assertEquals(SkyblockIntroTimeline.Stage.ACT3_CLOUD_AND_LANDING, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.ESTABLISH_END));
        assertEquals(SkyblockIntroTimeline.Stage.TITLE_ONLY, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS));
        assertEquals(SkyblockIntroTimeline.Stage.FINISHED, SkyblockIntroTimeline.stageAt(SkyblockIntroTimeline.TITLE_END + 0.1F));
    }

    @Test
    void catchphraseWindowsDelayFirstStampAndAccelerateCleanly() {
        for (int count : new int[]{1, 4, 7}) {
            SkyblockIntroTimeline.PageWindow[] windows = SkyblockIntroTimeline.computeCatchphraseWindows(count);
            assertEquals(count, windows.length);
            assertEquals(SkyblockIntroTimeline.CATCHPHRASE_START, windows[0].startTime(), 1e-4F);
            assertEquals(SkyblockIntroTimeline.CATCHPHRASE_END, windows[count - 1].endTime(), 1e-4F);
            // First page must wait cleanly after book open before stamping the right-page reply
            assertTrue(windows[0].stampTime() >= windows[0].startTime() + 0.20F,
                    "Page 0 stamp must not appear simultaneously with book opening");
            for (int i = 0; i < count; i++) {
                SkyblockIntroTimeline.PageWindow w = windows[i];
                assertTrue(w.endTime() > w.startTime());
                assertTrue(w.stampTime() >= w.startTime() && w.stampTime() <= w.endTime());
                if (i > 0) {
                    assertEquals(windows[i - 1].endTime(), w.startTime(), 1e-4F);
                    assertTrue(w.flipDuration() > 0.0F);
                }
            }
            if (count >= 4) {
                for (int i = 1; i < count - 1; i++) {
                    float prevDur = windows[i - 1].endTime() - windows[i - 1].startTime();
                    float currDur = windows[i].endTime() - windows[i].startTime();
                    assertTrue(currDur < prevDur, "Expected accelerating cadence at page " + i);
                }
                float preClimaxDur = windows[count - 2].endTime() - windows[count - 2].startTime();
                float climaxDur = windows[count - 1].endTime() - windows[count - 1].startTime();
                assertTrue(preClimaxDur >= 0.50F);
                assertTrue(climaxDur >= 0.50F && climaxDur <= 1.25F);
            }
        }
    }

    @Test
    void transitionAlphasStayBoundedAndHitExpectedEndpoints() {
        assertEquals(0.0F, SkyblockIntroTimeline.bookSmashTransitionFlash(0.0F), 1e-5F);
        float smashPeak = SkyblockIntroTimeline.bookSmashTransitionFlash(SkyblockIntroTimeline.GOOSE_SMASH_IMPACT + 0.14F);
        assertTrue(smashPeak > 0.45F && smashPeak <= 1.0F);
        assertEquals(0.0F, SkyblockIntroTimeline.bookSmashTransitionFlash(SkyblockIntroTimeline.GOOSE_SMASH_IMPACT + 1.0F), 1e-5F);

        assertTrue(SkyblockIntroTimeline.punchOrKickFlash(SkyblockIntroTimeline.RIFT_PUNCH_TIME) > 0.35F);
        assertTrue(SkyblockIntroTimeline.punchOrKickFlash(SkyblockIntroTimeline.GOOSE_KICK_TIME) > 0.45F);
        assertEquals(0.0F, SkyblockIntroTimeline.punchOrKickFlash(0.0F), 1e-5F);

        assertTrue(SkyblockIntroTimeline.planetExplosionFlash(SkyblockIntroTimeline.MAGGOT_IMPACT_TIME) > 0.45F);
        assertTrue(SkyblockIntroTimeline.planetExplosionFlash(SkyblockIntroTimeline.MAGGOT_EXIT_TIME) > 0.38F);
        assertTrue(SkyblockIntroTimeline.planetExplosionFlash(SkyblockIntroTimeline.WORLD_SHATTER_TIME) > 0.80F);
        assertEquals(0.0F, SkyblockIntroTimeline.planetExplosionFlash(SkyblockIntroTimeline.DOT_ZOOM_START), 1e-5F);

        assertEquals(0.0F, SkyblockIntroTimeline.dotToCloudPortalFlashAlpha(SkyblockIntroTimeline.ACT2_END - 1.0F), 1e-5F);
        assertEquals(1.0F, SkyblockIntroTimeline.dotToCloudPortalFlashAlpha(SkyblockIntroTimeline.ACT2_END), 1e-4F);
        assertEquals(0.0F, SkyblockIntroTimeline.dotToCloudPortalFlashAlpha(SkyblockIntroTimeline.ACT2_END + 1.0F), 1e-5F);

        assertEquals(0.0F, SkyblockIntroTimeline.softCloudLayerAlpha(SkyblockIntroTimeline.CLOUD_DIVE_START - 0.1F), 1e-5F);
        assertEquals(1.0F, SkyblockIntroTimeline.softCloudLayerAlpha(SkyblockIntroTimeline.CLOUD_DIVE_START + 0.1F), 1e-5F);
        assertEquals(0.0F, SkyblockIntroTimeline.softCloudLayerAlpha(SkyblockIntroTimeline.ESTABLISH_END), 1e-5F);
        assertEquals(0.0F, SkyblockIntroTimeline.letterboxWeight(SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS), 1e-5F);
    }

    @Test
    void worldDiveCameraPerformsContinuousFrontToBackSpiralWithoutMidFlightStops() {
        double eyeX = 5.5D, eyeY = 67.62D, eyeZ = 4.5D;
        float yaw = 180.0F, pitch = 4.0F;

        SkyblockIntroTimeline.CameraDivePose start = SkyblockIntroTimeline.computeWorldDivePose(
                SkyblockIntroTimeline.CLOUD_DIVE_START, eyeX, eyeY, eyeZ, yaw, pitch);
        assertTrue(start.y() >= eyeY + 34.0D, "Act III should start high overhead");
        assertTrue(Math.hypot(start.x() - eyeX, start.z() - eyeZ) >= 24.0D, "Act III should start far out");
        assertEquals(yaw + 180.0F, start.yaw(), 1e-3F, "Act III should begin viewing player from the front");
        assertTrue(start.detached());

        double prevDist = Double.MAX_VALUE;
        for (int i = 0; i <= 20; i++) {
            float t = SkyblockIntroTimeline.CLOUD_DIVE_START
                    + (SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS - SkyblockIntroTimeline.CLOUD_DIVE_START) * (i / 20.0F);
            SkyblockIntroTimeline.CameraDivePose p = SkyblockIntroTimeline.computeWorldDivePose(t, eyeX, eyeY, eyeZ, yaw, pitch);
            double dist = Math.sqrt((p.x() - eyeX) * (p.x() - eyeX)
                    + (p.y() - eyeY) * (p.y() - eyeY)
                    + (p.z() - eyeZ) * (p.z() - eyeZ));
            assertTrue(dist <= prevDist + 1e-5D, "Spiral distance must monotonically converge at sample " + i);
            prevDist = dist;
        }

        // Near end (u=0.92), camera must already be rotated cleanly behind player's back
        float behindT = SkyblockIntroTimeline.CLOUD_DIVE_START
                + (SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS - SkyblockIntroTimeline.CLOUD_DIVE_START) * 0.92F;
        SkyblockIntroTimeline.CameraDivePose behind = SkyblockIntroTimeline.computeWorldDivePose(behindT, eyeX, eyeY, eyeZ, yaw, pitch);
        assertEquals(yaw, behind.yaw(), 1e-2F, "Camera should finish rotating behind player before entering eyes");

        SkyblockIntroTimeline.CameraDivePose end = SkyblockIntroTimeline.computeWorldDivePose(
                SkyblockIntroTimeline.TOTAL_CUTSCENE_SECONDS, eyeX, eyeY, eyeZ, yaw, pitch);
        assertEquals(eyeX, end.x(), 1e-5D);
        assertEquals(eyeY, end.y(), 1e-5D);
        assertEquals(eyeZ, end.z(), 1e-5D);
        assertEquals(yaw, end.yaw(), 1e-4F);
        assertEquals(pitch, end.pitch(), 1e-4F);
        assertEquals(0.0F, end.roll(), 1e-4F);
        assertFalse(end.detached());
    }
}
