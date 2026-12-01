package com.luckgoose.goosecurios.data;

import com.google.gson.Gson;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.network.LovinsWrathProgressRequest;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LovinsWrathProgressSyncTest {
    private Field cached;
    private Object oldConfig;
    private MinecraftServer server;
    private ServerPlayer player;
    private SimpleContainer contents;
    private final AtomicInteger tick = new AtomicInteger();
    private final List<LovinsWrathProgressPacket> packets = new ArrayList<>();
    private final UUID playerId = UUID.randomUUID();

    @BeforeEach
    void setup() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        LovinsWrathProgressSync.clear();
        LovinsWrathConfig.clearServerConfig();
        cached = LovinsWrathConfig.class.getDeclaredField("cachedConfig");
        cached.setAccessible(true);
        oldConfig = cached.get(null);
        Class<?> type = Class.forName(LovinsWrathConfig.class.getName() + "$ConfigData");
        Object config = new Gson().fromJson("{\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":100,\"wrath\":5}]}", type);
        var prepare = type.getDeclaredMethod("prepare");
        prepare.setAccessible(true);
        prepare.invoke(config);
        cached.set(null, config);
        server = mock(MinecraftServer.class);
        player = mock(ServerPlayer.class);
        PlayerList players = mock(PlayerList.class);
        when(server.getTickCount()).thenAnswer(call -> tick.get());
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayer(playerId)).thenReturn(player);
        when(player.getServer()).thenReturn(server);
        when(player.getUUID()).thenReturn(playerId);
        contents = new SimpleContainer(1);
        ItemStack ring = mock(ItemStack.class);
        when(ring.getItem()).thenReturn(mock(LovinsWrathItem.class));
        contents.setItem(0, ring);
        player.containerMenu = new Menu(contents);
    }

    @AfterEach
    void cleanup() throws Exception {
        LovinsWrathProgressSync.clear();
        cached.set(null, oldConfig);
        LovinsWrathConfig.clearServerConfig();
    }

    private void flush(int atTick) {
        tick.set(atTick);
        LovinsWrathProgressSync.tick(server, (recipient, packet) -> {
            assertSame(player, recipient);
            packets.add(packet);
        });
    }

    private LovinsWrathProgressRequest request(UUID view, int action) {
        return new LovinsWrathProgressRequest(view, action, 12, 0, false);
    }

    @Test
    void sendsOnlyWhileOpenCoalescesChangesAndStopsOnClose() {
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        try (var mocked = mockStatic(LovinsWrathSavedData.class)) {
            mocked.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            data.recordKill(playerId, EntityType.ZOMBIE);
            flush(5);
            assertTrue(packets.isEmpty());
            UUID view = UUID.randomUUID();
            LovinsWrathProgressSync.handle(player, request(view, LovinsWrathProgressRequest.OPEN));
            flush(10);
            assertEquals(1, packets.size());
            assertTrue(packets.get(0).full());
            flush(15);
            assertEquals(1, packets.size());
            data.recordKill(playerId, EntityType.ZOMBIE);
            data.recordKill(playerId, EntityType.ZOMBIE);
            flush(16);
            assertEquals(1, packets.size());
            flush(20);
            assertEquals(2, packets.size());
            assertFalse(packets.get(1).full());
            assertEquals(3, packets.get(1).progress().getCompound("minecraft:zombie").getInt("kills"));
            LovinsWrathProgressSync.handle(player, request(view, LovinsWrathProgressRequest.CLOSE));
            data.recordKill(playerId, EntityType.ZOMBIE);
            flush(25);
            assertEquals(2, packets.size());
        }
    }

    @Test
    void oldCloseDoesNotCloseNewViewAndRemovingItemEndsSubscription() {
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        try (var mocked = mockStatic(LovinsWrathSavedData.class)) {
            mocked.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            UUID old = UUID.randomUUID();
            UUID current = UUID.randomUUID();
            LovinsWrathProgressSync.handle(player, request(old, LovinsWrathProgressRequest.OPEN));
            LovinsWrathProgressSync.handle(player, request(current, LovinsWrathProgressRequest.OPEN));
            LovinsWrathProgressSync.handle(player, request(old, LovinsWrathProgressRequest.CLOSE));
            flush(5);
            assertEquals(current, packets.get(0).viewId());
            contents.setItem(0, ItemStack.EMPTY);
            flush(10);
            assertEquals(-1, packets.get(1).version());
            flush(15);
            assertEquals(2, packets.size());
        }
    }

    @Test
    void expiredViewStopsSendingAndKeepAliveReestablishesOpenScreen() {
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        try (var mocked = mockStatic(LovinsWrathSavedData.class)) {
            mocked.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            UUID view = UUID.randomUUID();
            LovinsWrathProgressSync.handle(player, request(view, LovinsWrathProgressRequest.OPEN));
            flush(205);
            assertTrue(packets.isEmpty());
            assertTrue(new LovinsWrathProgressRequest(view, 0, 13, 0, false).resolve(player).isEmpty());

            data.recordKill(playerId, EntityType.ZOMBIE);
            LovinsWrathProgressSync.handle(player, request(view, LovinsWrathProgressRequest.KEEP_ALIVE));
            flush(210);
            assertEquals(1, packets.size());
            assertTrue(packets.get(0).full());
            assertEquals(view, packets.get(0).viewId());
            assertEquals(1, packets.get(0).progress().getCompound("minecraft:zombie").getInt("kills"));

            UUID stale = UUID.randomUUID();
            LovinsWrathProgressSync.handle(player, request(stale, LovinsWrathProgressRequest.KEEP_ALIVE));
            data.recordKill(playerId, EntityType.ZOMBIE);
            flush(215);
            assertEquals(2, packets.size());
            assertEquals(view, packets.get(1).viewId());
        }
    }

    @Test
    void forceEquippedCustomCurioReceivesProgressAndStopsAfterRemoval() {
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        ICuriosItemHandler inventory = mock(ICuriosItemHandler.class);
        ICurioStacksHandler handler = mock(ICurioStacksHandler.class);
        IDynamicStackHandler stacks = mock(IDynamicStackHandler.class);
        ItemStack equipped = contents.getItem(0);
        contents.setItem(0, ItemStack.EMPTY);
        when(inventory.getStacksHandler("other")).thenReturn(Optional.of(handler));
        when(handler.getStacks()).thenReturn(stacks);
        when(stacks.getSlots()).thenReturn(2);
        when(stacks.getStackInSlot(1)).thenReturn(equipped);
        try (var api = mockStatic(CuriosApi.class); var storage = mockStatic(LovinsWrathSavedData.class)) {
            api.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> inventory));
            storage.when(() -> LovinsWrathSavedData.get(server)).thenReturn(data);
            data.recordKill(playerId, EntityType.ZOMBIE);
            var request = new LovinsWrathProgressRequest(UUID.randomUUID(), LovinsWrathProgressRequest.OPEN,
                    999, 1, false, "other", false);
            LovinsWrathProgressSync.handle(player, request);
            flush(5);
            assertEquals(1, packets.size());
            assertTrue(packets.get(0).full());
            assertEquals(1, packets.get(0).progress().getCompound("minecraft:zombie").getInt("kills"));
            data.recordKill(playerId, EntityType.ZOMBIE);
            flush(10);
            assertEquals(2, packets.size());
            assertFalse(packets.get(1).full());
            assertEquals(2, packets.get(1).progress().getCompound("minecraft:zombie").getInt("kills"));
            when(stacks.getStackInSlot(1)).thenReturn(ItemStack.EMPTY);
            flush(15);
            assertEquals(-1, packets.get(2).version());
            flush(20);
            assertEquals(3, packets.size());
            verify(stacks, never()).extractItem(anyInt(), anyInt(), anyBoolean());
        }
    }

    private static class Menu extends AbstractContainerMenu {
        Menu(SimpleContainer container) {
            super(null, 12);
            addSlot(new Slot(container, 0, 0, 0));
        }
        @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
        @Override public boolean stillValid(Player player) { return true; }
    }
}
