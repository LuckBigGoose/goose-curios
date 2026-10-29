package com.luckgoose.goosecurios.compat.tacz;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CyberPsychosisMathTest {

    private static final double EPSILON = 1.0E-9D;

    @Test
    void positiveLuckCanCreateNegativeInitialScore() {
        assertEquals(-0.10D,
                CyberPsychosisMath.getInitialScore(0.10D, 0.80D, 2.0D, 1.0D, 0.10D),
                EPSILON);
    }

    @Test
    void negativeLuckRaisesInitialScoreButCannotExceedMaxChance() {
        assertEquals(0.20D,
                CyberPsychosisMath.getInitialScore(0.10D, 0.80D, -1.0D, 1.0D, 0.10D),
                EPSILON);
        assertEquals(0.80D,
                CyberPsychosisMath.getInitialScore(0.10D, 0.80D, -10.0D, 1.0D, 0.10D),
                EPSILON);
    }

    @Test
    void fractionalNegativeLuckDoesNotGrantAFullStep() {
        assertEquals(0.10D,
                CyberPsychosisMath.getInitialScore(0.10D, 0.80D, -0.99D, 1.0D, 0.10D),
                EPSILON);
    }

    @Test
    void negativeScoreNeedsTwoMissesBeforeThirdShotCanRoll() {
        double score = CyberPsychosisMath.getInitialScore(
                0.10D, 0.80D, 2.0D, 1.0D, 0.10D);
        assertEquals(0.0D, CyberPsychosisMath.getRollChance(score, 0.80D), EPSILON);

        score = CyberPsychosisMath.increaseScore(score, score, 0.10D, 0.80D);
        assertEquals(0.0D, score, EPSILON);
        assertEquals(0.0D, CyberPsychosisMath.getRollChance(score, 0.80D), EPSILON);

        score = CyberPsychosisMath.increaseScore(score, score, 0.10D, 0.80D);
        assertEquals(0.10D, score, EPSILON);
        assertEquals(0.10D, CyberPsychosisMath.getRollChance(score, 0.80D), EPSILON);
    }

    @Test
    void rollChanceAlwaysHonorsBounds() {
        assertEquals(0.0D, CyberPsychosisMath.getRollChance(-10.0D, 0.80D), EPSILON);
        assertEquals(0.80D, CyberPsychosisMath.getRollChance(10.0D, 0.80D), EPSILON);
    }

    @Test
    void timeoutIncludesExactConfiguredBoundary() {
        assertFalse(CyberPsychosisMath.isExpired(100, 299, 200));
        assertTrue(CyberPsychosisMath.isExpired(100, 300, 200));
    }
}
