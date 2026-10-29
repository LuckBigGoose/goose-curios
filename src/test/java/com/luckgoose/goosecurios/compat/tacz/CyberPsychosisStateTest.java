package com.luckgoose.goosecurios.compat.tacz;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CyberPsychosisStateTest {

    @Test
    void oneShotContextCanOnlyBeCommittedOnce() {
        UUID playerId = UUID.randomUUID();
        String shotKey = "shot:42";

        try {
            CyberPsychosisState.ShotContext first = CyberPsychosisState.putShotContext(
                    playerId, shotKey, true, 0.10D, 100);
            CyberPsychosisState.ShotContext repeated = CyberPsychosisState.putShotContext(
                    playerId, shotKey, false, 0.20D, 101);

            assertSame(first, repeated);
            assertTrue(CyberPsychosisState.tryCommitShot(playerId, shotKey, 102));
            assertFalse(CyberPsychosisState.tryCommitShot(playerId, shotKey, 103));
        } finally {
            CyberPsychosisState.clear(playerId);
        }
    }

    @Test
    void staleCleanupKeepsSeenPlayersAndRemovesExpiredPlayers() {
        UUID playerId = UUID.randomUUID();

        try {
            CyberPsychosisState.setEquippedCount(playerId, 1, 0.10D);
            CyberPsychosisState.markSeen(playerId, 100);

            CyberPsychosisState.cleanupStaleData(110, 10);
            assertTrue(CyberPsychosisState.isEquipped(playerId));

            CyberPsychosisState.cleanupStaleData(111, 10);
            assertFalse(CyberPsychosisState.isEquipped(playerId));
        } finally {
            CyberPsychosisState.clear(playerId);
        }
    }
}
