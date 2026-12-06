package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.combat.CombatStyle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlaybookSingularityMathTest {

    @Test
    void stageUnfurlsStaggeredOrbitsSteadyThenRetractsFlippedMasksToZero() {
        float total = 120.0F;
        float delayedZero = PlaybookSingularityRenderer.stageRadiusFactor(1.0F, total, 2.0F, false);
        float earlyUnfurl = PlaybookSingularityRenderer.stageRadiusFactor(1.0F, total, 0.0F, false);
        float unfurled = PlaybookSingularityRenderer.stageRadiusFactor(7.0F, total, 0.0F, false);
        float midOrbit = PlaybookSingularityRenderer.stageRadiusFactor(60.0F, total, 1.1F, true);
        float drawBack = PlaybookSingularityRenderer.stageRadiusFactor(112.5F, total, 0.0F, true);
        float flippedEnd = PlaybookSingularityRenderer.stageRadiusFactor(total, total, 0.0F, true);
        float blankEnd = PlaybookSingularityRenderer.stageRadiusFactor(total, total, 0.0F, false);

        assertEquals(0.0F, delayedZero, 0.0001F);
        assertTrue(earlyUnfurl > 0.08F && earlyUnfurl < 1.0F);
        assertEquals(1.0F, unfurled, 0.001F);
        assertEquals(1.0F, midOrbit, 0.001F);
        assertTrue(drawBack > 1.0F && drawBack <= 1.061F);
        assertEquals(0.0F, flippedEnd, 0.0001F);
        assertEquals(1.0F, blankEnd, 0.001F);

        float prev = drawBack;
        for (int t = 113; t <= 120; t++) {
            float cur = PlaybookSingularityRenderer.stageRadiusFactor(t, total, 0.0F, true);
            assertTrue(cur <= prev + 1.0E-4F && cur >= 0.0F);
            prev = cur;
        }
    }

    @Test
    void threadPulsesTravelInwardTowardTargetAndFinishAtZero() {
        for (int seed = 0; seed < 24; seed++) {
            float f0 = PlaybookSingularityRenderer.threadPulseFraction(0.0F, seed, -1.0F);
            float f1 = PlaybookSingularityRenderer.threadPulseFraction(0.25F, seed, -1.0F);
            if (f0 > 0.05F) {
                assertTrue(f1 < f0);
            }

            float prev = 1.0F;
            for (int step = 0; step <= 100; step++) {
                float c = PlaybookSingularityRenderer.threadPulseFraction(12.0F, seed, step / 100.0F);
                assertTrue(c >= 0.0F && c <= prev + 1.0E-5F);
                prev = c;
            }
            assertEquals(0.0F, prev, 0.0001F);
        }
    }

    @Test
    void swappedStylePaletteMatchesExpectedColors() {
        assertEquals(0xDCE6F2, CombatStyle.VANILLA_MELEE.colorRgb());
        assertEquals(0x52E68C, CombatStyle.VANILLA_ARROW.colorRgb());
        assertEquals(0xFF4D6A, CombatStyle.TACZ.colorRgb());
        assertEquals(0xFFB338, CombatStyle.IRONS_SPELLS.colorRgb());
        assertEquals(0xC266FF, CombatStyle.GOETY_FOCUS.colorRgb());
        assertEquals(0x4DC8FF, CombatStyle.SLASHBLADE.colorRgb());
    }

    @Test
    void finaleFeedbackCurvesStayRestrainedAndWellBounded() {
        assertEquals(1.0F, PlaybookFinaleFeedback.distanceFactor(4.0D), 0.0001F);
        assertEquals(0.0F, PlaybookFinaleFeedback.distanceFactor(40.0D), 0.0001F);
        assertTrue(PlaybookFinaleFeedback.distanceFactor(20.0D) > 0.3F);

        assertEquals(0.0F, PlaybookFinaleFeedback.evaluateChromaticCurve(0.0F, false), 0.0001F);
        assertEquals(0.0F, PlaybookFinaleFeedback.evaluateChromaticCurve(1.0F, true), 0.0001F);
        float unfurlPeak = PlaybookFinaleFeedback.evaluateChromaticCurve(0.16F, false);
        float retractPeak = PlaybookFinaleFeedback.evaluateChromaticCurve(0.14F, true);
        assertTrue(unfurlPeak > 0.010F && unfurlPeak < 0.020F);
        assertTrue(retractPeak > unfurlPeak && retractPeak < 0.020F);

        assertTrue(PlaybookFinaleFeedback.evaluateShockwaveRadius(0.8F, false)
                > PlaybookFinaleFeedback.evaluateShockwaveRadius(0.2F, false));
        assertTrue(PlaybookFinaleFeedback.evaluateShockwaveRadius(0.8F, true)
                < PlaybookFinaleFeedback.evaluateShockwaveRadius(0.2F, true));
    }

    @Test
    void finaleStageMatchingIsolatesMultiplePlaybookWearersOnSameBoss() {
        // Player 10 and Player 20 both targeting Boss 99 must never collide
        assertTrue(PlaybookSingularityRenderer.matchesStage(10, 99, 10, 99, false));
        assertFalse(PlaybookSingularityRenderer.matchesStage(10, 99, 20, 99, false));
        assertFalse(PlaybookSingularityRenderer.matchesStage(10, 99, 20, 99, true));

        // Same player targeting a different boss does not match unless wildcard target is allowed
        assertFalse(PlaybookSingularityRenderer.matchesStage(10, 99, 10, 100, false));
        assertTrue(PlaybookSingularityRenderer.matchesStage(10, 99, 10, -1, true));
        assertFalse(PlaybookSingularityRenderer.matchesStage(10, 99, 20, -1, true));

        // Legacy packets with actorEntityId == -1 match targetEntityId cleanly
        assertTrue(PlaybookSingularityRenderer.matchesStage(10, 99, -1, 99, false));
        assertTrue(PlaybookSingularityRenderer.matchesStage(-1, 99, 10, 99, false));
    }
}
