package com.luckgoose.goosecurios.client;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class LovinsWrathScreenLayoutTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        LovinsWrathClientState.clear();
    }

    @Test
    void tinyViewportNeverProducesNanScrollOrNegativeMaxScroll() throws Exception {
        LovinsWrathScreen screen = new LovinsWrathScreen(null, mock(AbstractContainerMenu.class), mock(Slot.class));
        Field listTop = LovinsWrathScreen.class.getDeclaredField("listTop");
        Field listBottom = LovinsWrathScreen.class.getDeclaredField("listBottom");
        Field scroll = LovinsWrathScreen.class.getDeclaredField("scroll");
        Method maxScroll = LovinsWrathScreen.class.getDeclaredMethod("maxScroll");
        Method dragScrollbar = LovinsWrathScreen.class.getDeclaredMethod("dragScrollbar", double.class);
        listTop.setAccessible(true);
        listBottom.setAccessible(true);
        scroll.setAccessible(true);
        maxScroll.setAccessible(true);
        dragScrollbar.setAccessible(true);

        listTop.setInt(screen, 106);
        listBottom.setInt(screen, 106);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 106.0D);
        double currentScroll = scroll.getDouble(screen);
        assertTrue(Double.isFinite(currentScroll));
        assertEquals(0.0D, currentScroll);

        listBottom.setInt(screen, 90);
        assertEquals(0, (int) maxScroll.invoke(screen));
        dragScrollbar.invoke(screen, 100.0D);
        assertEquals(0.0D, scroll.getDouble(screen));
    }

    @Test
    void clientStateSnapshotClampsAndClearsAtomically() {
        LovinsWrathClientState.update(42, 7);
        assertEquals(42, LovinsWrathClientState.wrath());
        assertEquals(7, LovinsWrathClientState.completed());

        LovinsWrathClientState.update(-5, -3);
        assertEquals(0, LovinsWrathClientState.wrath());
        assertEquals(0, LovinsWrathClientState.completed());

        LovinsWrathClientState.clear();
        assertEquals(0, LovinsWrathClientState.completed());
    }
}
