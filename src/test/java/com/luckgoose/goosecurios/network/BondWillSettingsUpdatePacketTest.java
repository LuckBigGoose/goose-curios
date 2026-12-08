package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.item.BondWillItem;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BondWillSettingsUpdatePacketTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private ItemStack ring() {
        // Exercise the real settings NBT without registering another item in the game registry.
        ItemStack stack = mock(ItemStack.class);
        BondWillItem item = mock(BondWillItem.class);
        var tag = new net.minecraft.nbt.CompoundTag();
        when(stack.getItem()).thenReturn(item);
        when(stack.getTag()).thenReturn(tag);
        when(stack.getOrCreateTag()).thenReturn(tag);
        return stack;
    }

    private static final class Menu extends AbstractContainerMenu {
        Menu(SimpleContainer contents) {
            super(null, 12);
            for (int i = 0; i < contents.getContainerSize(); i++) {
                addSlot(new Slot(contents, i, 0, 0));
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }

        @Override
        public boolean stillValid(Player player) { return true; }
    }

    @Test
    void updatesOnlyClickedContainerSlotEvenWhenOtherRingsExist() {
        SimpleContainer contents = new SimpleContainer(3);
        ItemStack first = ring();
        ItemStack clicked = ring();
        contents.setItem(0, first);
        contents.setItem(2, clicked);
        Menu menu = new Menu(contents);
        assertTrue(new BondWillSettingsUpdatePacket(12, 2, 16).applyToMenu(menu, null));
        assertFalse(first.getOrCreateTag().contains(BondWillSettings.ROOT));
        var settings = clicked.getOrCreateTag().getCompound(BondWillSettings.ROOT);
        assertTrue(settings.getBoolean(BondWillSettings.HITBOX_DISPLAY));
        assertFalse(settings.getBoolean(BondWillSettings.SHOT_SOUND));
    }

    @Test
    void rapidUpdatesRetainLastChoice() {
        SimpleContainer contents = new SimpleContainer(1);
        ItemStack clicked = ring();
        contents.setItem(0, clicked);
        Menu menu = new Menu(contents);
        assertTrue(new BondWillSettingsUpdatePacket(12, 0, 0).applyToMenu(menu, null));
        assertTrue(new BondWillSettingsUpdatePacket(12, 0, 31).applyToMenu(menu, null));
        assertTrue(new BondWillSettingsUpdatePacket(12, 0, 4).applyToMenu(menu, null));
        var settings = clicked.getOrCreateTag().getCompound(BondWillSettings.ROOT);
        assertTrue(settings.getBoolean(BondWillSettings.SHOT_SOUND));
        assertFalse(settings.getBoolean(BondWillSettings.SHOT_EFFECT));
        assertFalse(settings.getBoolean(BondWillSettings.HITBOX_DISPLAY));
    }

    @Test
    void rejectsResultSlotsAndMerchantResultSlots() {
        ItemStack resultRing = ring();
        ResultSlot resultSlot = mock(ResultSlot.class);
        when(resultSlot.getItem()).thenReturn(resultRing);
        when(resultSlot.mayPickup(any())).thenReturn(true);

        ItemStack merchantRing = ring();
        MerchantResultSlot merchantSlot = mock(MerchantResultSlot.class);
        when(merchantSlot.getItem()).thenReturn(merchantRing);
        when(merchantSlot.mayPickup(any())).thenReturn(true);

        AbstractContainerMenu menu = new AbstractContainerMenu(null, 12) {
            {
                addSlot(resultSlot);
                addSlot(merchantSlot);
            }

            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        };

        assertFalse(new BondWillSettingsUpdatePacket(12, 0, 16).applyToMenu(menu, null));
        assertFalse(new BondWillSettingsUpdatePacket(12, 1, 16).applyToMenu(menu, null));
        assertFalse(resultRing.getOrCreateTag().contains(BondWillSettings.ROOT));
        assertFalse(merchantRing.getOrCreateTag().contains(BondWillSettings.ROOT));
    }

    @Test
    void packetRoundTripPreservesContainerSlotAndEveryToggle() {
        for (int mask = 0; mask < 32; mask++) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var packet = new BondWillSettingsUpdatePacket(12, 42, mask);
                BondWillSettingsUpdatePacket.encode(packet, buffer);
                assertEquals(3, buffer.readableBytes());
                assertEquals(packet, BondWillSettingsUpdatePacket.decode(buffer));
            } finally {
                buffer.release();
            }
        }
    }

    @Test
    void allowsBoundCurioSlotRejectsSpectatorAndSkipsNoOpWrite() {
        ItemStack boundRing = ring();
        top.theillusivec4.curios.common.inventory.CurioSlot boundCurioSlot =
                mock(top.theillusivec4.curios.common.inventory.CurioSlot.class);
        when(boundCurioSlot.getItem()).thenReturn(boundRing);
        when(boundCurioSlot.mayPickup(any())).thenReturn(false);

        AbstractContainerMenu menu = new AbstractContainerMenu(null, 12) {
            {
                addSlot(boundCurioSlot);
            }

            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        };

        Player spectator = mock(Player.class);
        when(spectator.isSpectator()).thenReturn(true);
        assertFalse(new BondWillSettingsUpdatePacket(12, 0, 16).applyToMenu(menu, spectator));

        Player survivor = mock(Player.class);
        when(survivor.isSpectator()).thenReturn(false);
        assertTrue(new BondWillSettingsUpdatePacket(12, 0, 16).applyToMenu(menu, survivor));
        // 重复提交相同位掩码应返回 false，跳过无意义的全容器广播
        assertFalse(new BondWillSettingsUpdatePacket(12, 0, 16).applyToMenu(menu, survivor));
    }
}
