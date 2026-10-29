package com.luckgoose.goosecurios.event;

import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NineCalamitiesSyncTest {
    @Test
    void expiredEffectKeepsVersionAndAcceptsNextCastWhileHudWasHidden() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Level level = mock(Level.class);
        when(level.getGameTime()).thenReturn(100L);
        Player server = mock(Player.class);
        Player client = mock(Player.class);
        CompoundTag serverData = new CompoundTag();
        CompoundTag clientData = new CompoundTag();
        when(server.level()).thenReturn(level);
        when(client.level()).thenReturn(level);
        when(server.getPersistentData()).thenReturn(serverData);
        when(client.getPersistentData()).thenReturn(clientData);
        NineCalamitiesEventHandler.syncCastBonus(server, 110L, List.of("necromancy"), 20L);
        NineCalamitiesEventHandler.syncCastBonus(client, 110L, List.of("necromancy"), 20L);

        when(level.getGameTime()).thenReturn(120L);
        assertEquals(0, NineCalamitiesEventHandler.getCastBonusRemainingTicks(server));
        Method next = NineCalamitiesEventHandler.class.getDeclaredMethod("nextCastBonusVersion", Player.class);
        next.setAccessible(true);
        long version = (long) next.invoke(null, server);
        assertEquals(21L, version);
        NineCalamitiesEventHandler.syncCastBonus(client, 220L, List.of("wind"), version);
        assertEquals(100L, NineCalamitiesEventHandler.getCastBonusRemainingTicks(client));
        assertEquals(1, NineCalamitiesEventHandler.getCastBonusLayerCount(client));
    }
}
