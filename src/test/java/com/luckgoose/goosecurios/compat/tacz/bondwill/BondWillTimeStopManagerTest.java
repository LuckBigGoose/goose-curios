package com.luckgoose.goosecurios.compat.tacz.bondwill;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BondWillTimeStopManagerTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @SuppressWarnings("unchecked")
    private static <T> Map<UUID, T> state(String name) throws Exception {
        Field field = BondWillTimeStopManager.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<UUID, T>) field.get(null);
    }

    @AfterEach
    void clear() throws Exception {
        state("INSTANCES").clear();
        state("FROZEN").clear();
    }

    private Mob mob() {
        Level level = mock(Level.class);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        Mob mob = mock(Mob.class);
        when(mob.level()).thenReturn(level);
        when(mob.getUUID()).thenReturn(UUID.randomUUID());
        when(mob.position()).thenReturn(Vec3.ZERO);
        when(mob.getDeltaMovement()).thenReturn(new Vec3(0.2, -0.1, 0));
        when(mob.isAlive()).thenReturn(true);
        doReturn(EntityType.ZOMBIE).when(mob).getType();
        when(mob.getPassengers()).thenReturn(List.of());
        return mob;
    }

    @Test
    void freezingAndUnloadingNeverChangesPersistentAiOrGravityFlags() {
        Mob mob = mob();
        Vec3 originalMotion = mob.getDeltaMovement();
        BondWillTimeStopManager.freezeEntity(mob);
        assertTrue(BondWillTimeStopManager.shouldCancelEntityTick(mob));
        verify(mob).setDeltaMovement(Vec3.ZERO);
        BondWillTimeStopManager.onEntityLeave(mob);
        assertFalse(BondWillTimeStopManager.shouldCancelEntityTick(mob));
        verify(mob).setDeltaMovement(originalMotion);
        verify(mob, never()).setNoAi(anyBoolean());
        verify(mob, never()).setNoGravity(anyBoolean());
    }

    @Test
    void remainingOverlappingInstanceKeepsSameSnapshotUntilLastInstanceEnds() throws Exception {
        Mob mob = mob();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Map<UUID, BondWillTimeStopInstance> instances = state("INSTANCES");
        instances.put(first, new BondWillTimeStopInstance(first, Level.OVERWORLD, Vec3.ZERO, 30));
        instances.put(second, new BondWillTimeStopInstance(second, Level.OVERWORLD, Vec3.ZERO, 30));
        BondWillFrozenEntityState snapshot = mock(BondWillFrozenEntityState.class);
        when(snapshot.dimension()).thenReturn(Level.OVERWORLD);
        when(snapshot.resolve(any())).thenReturn(mob);
        when(snapshot.motion()).thenReturn(new Vec3(1, 0, 0));
        Map<UUID, BondWillFrozenEntityState> frozen = state("FROZEN");
        frozen.put(mob.getUUID(), snapshot);
        MinecraftServer server = mock(MinecraftServer.class);
        when(server.getLevel(Level.OVERWORLD)).thenReturn(mock(ServerLevel.class));
        ServerPlayer player = mock(ServerPlayer.class);
        Field serverField = ServerPlayer.class.getField("server");
        serverField.setAccessible(true);
        serverField.set(player, server);
        when(player.getUUID()).thenReturn(first);

        BondWillTimeStopManager.removeInstance(player);
        assertSame(snapshot, frozen.get(mob.getUUID()));
        verify(mob, never()).setDeltaMovement(any());
        when(player.getUUID()).thenReturn(second);
        BondWillTimeStopManager.removeInstance(player);
        assertTrue(frozen.isEmpty());
        verify(mob).setDeltaMovement(new Vec3(1, 0, 0));
    }

    @Test
    void idlePlayerDoesNotResolveAnyFrozenEntities() throws Exception {
        BondWillFrozenEntityState snapshot = mock(BondWillFrozenEntityState.class);
        state("FROZEN").put(UUID.randomUUID(), snapshot);
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        BondWillTimeStopManager.removeInstance(player);
        verifyNoInteractions(snapshot);
    }

    @Test
    void deadEntitiesAreAllowedToFinishTheirDeathTick() {
        Mob mob = mob();
        BondWillTimeStopManager.freezeEntity(mob);
        when(mob.isAlive()).thenReturn(false);
        assertFalse(BondWillTimeStopManager.shouldCancelEntityTick(mob));
    }
}
