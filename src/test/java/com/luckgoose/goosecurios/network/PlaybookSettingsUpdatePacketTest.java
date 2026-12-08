package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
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

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlaybookSettingsUpdatePacketTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private ItemStack playbook() {
        ItemStack stack = mock(ItemStack.class);
        ThousandMasksPlaybookItem item = mock(ThousandMasksPlaybookItem.class);
        CompoundTag tag = new CompoundTag();
        when(stack.getItem()).thenReturn(item);
        when(stack.getTag()).thenReturn(tag);
        when(stack.getOrCreateTag()).thenReturn(tag);
        return stack;
    }

    private static final class Menu extends AbstractContainerMenu {
        Menu(SimpleContainer contents) {
            super(null, 19);
            for (int i = 0; i < contents.getContainerSize(); i++) {
                addSlot(new Slot(contents, i, 0, 0));
            }
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player player) {
            return true;
        }
    }

    @Test
    void updatesOnlyClickedContainerSlotEvenWhenOtherPlaybooksExist() {
        SimpleContainer contents = new SimpleContainer(3);
        ItemStack first = playbook();
        ItemStack clicked = playbook();
        contents.setItem(0, first);
        contents.setItem(2, clicked);
        Menu menu = new Menu(contents);

        int mask = PlaybookSettings.BIT_WORN_MASK | PlaybookSettings.BIT_HUD_DISPLAY;
        assertTrue(new PlaybookSettingsUpdatePacket(19, 2, mask).applyToMenu(menu, null));
        assertFalse(first.getOrCreateTag().contains(PlaybookSettings.ROOT));
        assertEquals(mask, PlaybookSettings.maskOf(clicked));
        assertTrue(PlaybookSettings.isWornMaskEnabled(clicked));
        assertTrue(PlaybookSettings.isHudDisplayEnabled(clicked));
        assertFalse(PlaybookSettings.isTransformVfxMasterEnabled(clicked));
        assertFalse(PlaybookSettings.isSoundEffectsEnabled(clicked));
    }

    @Test
    void rapidUpdatesRetainLastChoiceAndRejectInvalidMaskOrWrongContainer() {
        SimpleContainer contents = new SimpleContainer(1);
        ItemStack clicked = playbook();
        contents.setItem(0, clicked);
        Menu menu = new Menu(contents);

        assertFalse(new PlaybookSettingsUpdatePacket(99, 0, PlaybookSettings.DEFAULT_MASK).applyToMenu(menu, null));
        assertFalse(new PlaybookSettingsUpdatePacket(19, 0, PlaybookSettings.VALID_MASK + 1).applyToMenu(menu, null));

        assertTrue(new PlaybookSettingsUpdatePacket(19, 0, 0).applyToMenu(menu, null));
        assertTrue(new PlaybookSettingsUpdatePacket(19, 0, PlaybookSettings.VALID_MASK).applyToMenu(menu, null));
        int finalMask = PlaybookSettings.BIT_SOUND_EFFECTS | PlaybookSettings.BIT_FINALE_STAGE_VFX;
        assertTrue(new PlaybookSettingsUpdatePacket(19, 0, finalMask).applyToMenu(menu, null));
        assertEquals(finalMask, PlaybookSettings.maskOf(clicked));
    }

    @Test
    void rejectsResultSlotsAndMerchantResultSlots() {
        ItemStack resultPlaybook = playbook();
        ResultSlot resultSlot = mock(ResultSlot.class);
        when(resultSlot.getItem()).thenReturn(resultPlaybook);
        when(resultSlot.mayPickup(any())).thenReturn(true);

        ItemStack merchantPlaybook = playbook();
        MerchantResultSlot merchantSlot = mock(MerchantResultSlot.class);
        when(merchantSlot.getItem()).thenReturn(merchantPlaybook);
        when(merchantSlot.mayPickup(any())).thenReturn(true);

        AbstractContainerMenu menu = new AbstractContainerMenu(null, 19) {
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

        assertFalse(new PlaybookSettingsUpdatePacket(19, 0, 0).applyToMenu(menu, null));
        assertFalse(new PlaybookSettingsUpdatePacket(19, 1, 0).applyToMenu(menu, null));
        assertFalse(resultPlaybook.getOrCreateTag().contains(PlaybookSettings.ROOT));
        assertFalse(merchantPlaybook.getOrCreateTag().contains(PlaybookSettings.ROOT));
    }

    @Test
    void packetRoundTripsPreserveAllTenSettingsBits() {
        int[] samples = {
                0,
                PlaybookSettings.BIT_WORN_MASK,
                PlaybookSettings.BIT_TRANSFORM_VFX_MASTER | PlaybookSettings.BIT_FACE_CHANGE_FLASH,
                PlaybookSettings.BIT_FINALE_STAGE_VFX | PlaybookSettings.BIT_SOUND_EFFECTS | PlaybookSettings.BIT_HUD_DISPLAY,
                PlaybookSettings.VALID_MASK
        };
        for (int mask : samples) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var update = new PlaybookSettingsUpdatePacket(19, 37, mask);
                PlaybookSettingsUpdatePacket.encode(update, buf);
                assertEquals(update, PlaybookSettingsUpdatePacket.decode(buf));
            } finally {
                buf.release();
            }

            FriendlyByteBuf syncBuf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var sync = new PlaybookSyncPacket(true, 3, 2, 3, 0x123, 4, 1, 2, 32, 48, 0, 120, 1.4F, mask);
                PlaybookSyncPacket.encode(sync, syncBuf);
                assertEquals(sync, PlaybookSyncPacket.decode(syncBuf));
            } finally {
                syncBuf.release();
            }

            FriendlyByteBuf maskBuf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                var maskPkt = new PlaybookMaskSyncPacket(
                        UUID.randomUUID(), true, 4, 1, PlaybookMaskSyncPacket.Action.FACE_CHANGE, mask);
                PlaybookMaskSyncPacket.encode(maskPkt, maskBuf);
                assertEquals(maskPkt, PlaybookMaskSyncPacket.decode(maskBuf));
            } finally {
                maskBuf.release();
            }
        }
    }

    @Test
    void allowsBoundCurioSlotRejectsSpectatorInvalidDecodedMaskAndNoOpWrite() {
        ItemStack boundBook = playbook();
        top.theillusivec4.curios.common.inventory.CurioSlot boundCurioSlot =
                mock(top.theillusivec4.curios.common.inventory.CurioSlot.class);
        when(boundCurioSlot.getItem()).thenReturn(boundBook);
        when(boundCurioSlot.mayPickup(any())).thenReturn(false);

        AbstractContainerMenu menu = new AbstractContainerMenu(null, 19) {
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
        assertFalse(new PlaybookSettingsUpdatePacket(19, 0, PlaybookSettings.BIT_WORN_MASK).applyToMenu(menu, spectator));

        // 原始字节流包含越界位时 decode 不再悄悄吞掉，交由 applyToMenu 明确拒绝
        FriendlyByteBuf raw = new FriendlyByteBuf(Unpooled.buffer());
        try {
            raw.writeVarInt(19);
            raw.writeVarInt(0);
            raw.writeVarInt(PlaybookSettings.VALID_MASK + 1);
            PlaybookSettingsUpdatePacket decoded = PlaybookSettingsUpdatePacket.decode(raw);
            assertEquals(PlaybookSettings.VALID_MASK + 1, decoded.settingsMask());
            assertFalse(decoded.applyToMenu(menu, null));
        } finally {
            raw.release();
        }

        Player survivor = mock(Player.class);
        when(survivor.isSpectator()).thenReturn(false);
        assertTrue(new PlaybookSettingsUpdatePacket(19, 0, PlaybookSettings.BIT_WORN_MASK).applyToMenu(menu, survivor));
        assertFalse(new PlaybookSettingsUpdatePacket(19, 0, PlaybookSettings.BIT_WORN_MASK).applyToMenu(menu, survivor));
    }
}
