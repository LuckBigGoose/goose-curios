package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.item.CyberPsychosisItem;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.SlotContext;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CyberPsychosisStateTest {

    @Test
    void oneShotContextCanOnlyBeCommittedOnce() {
        UUID playerId = UUID.randomUUID();
        long shotKey = 42L;

        try {
            CyberPsychosisState.ShotContext first = CyberPsychosisState.putShotContext(
                    playerId, shotKey, true, 0.10D, false, 100);
            CyberPsychosisState.ShotContext repeated = CyberPsychosisState.putShotContext(
                    playerId, shotKey, false, 0.20D, false, 101);

            assertSame(first, repeated);
            assertSame(first, CyberPsychosisState.commitShotContext(playerId, shotKey, 102));
            assertNull(CyberPsychosisState.commitShotContext(playerId, shotKey, 103));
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

    @Test
    void itemCallbacksRequestDeferredRefreshWithoutClearingPendingFlagOnZeroCount() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        UUID playerId = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(playerId);
        CyberPsychosisItem item = mock(CyberPsychosisItem.class, CALLS_REAL_METHODS);
        SlotContext slot = new SlotContext("head", player, 0, false, true);

        try {
            CyberPsychosisState.setEquippedCount(playerId, 1, 0.10D);
            item.onUnequip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            assertTrue(CyberPsychosisState.isEquipped(playerId));
            assertTrue(CyberPsychosisState.consumeEquipmentRefresh(playerId));
            assertFalse(CyberPsychosisState.consumeEquipmentRefresh(playerId));

            item.onEquip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            CyberPsychosisState.setEquippedCount(playerId, 0, 0.10D);
            assertFalse(CyberPsychosisState.isEquipped(playerId));
            assertTrue(CyberPsychosisState.consumeEquipmentRefresh(playerId));
            assertFalse(CyberPsychosisState.consumeEquipmentRefresh(playerId));
        } finally {
            CyberPsychosisState.clear(playerId);
        }
    }
}
