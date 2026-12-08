package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IaijutsuSettingsUpdatePacketTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static ItemStack ironclad() {
        ItemStack stack = mock(ItemStack.class);
        IaijutsuIroncladItem item = mock(IaijutsuIroncladItem.class);
        CompoundTag tag = new CompoundTag();
        when(stack.getItem()).thenReturn(item);
        when(stack.getTag()).thenReturn(tag);
        when(stack.getOrCreateTag()).thenReturn(tag);
        return stack;
    }

    @Test
    void allowsBoundCurioSlotRejectsSpectatorInvalidDecodedMaskAndNoOpWrite() {
        ItemStack boundStack = ironclad();
        CurioSlot boundCurioSlot = mock(CurioSlot.class);
        when(boundCurioSlot.getItem()).thenReturn(boundStack);
        when(boundCurioSlot.mayPickup(any())).thenReturn(false);

        AbstractContainerMenu menu = new AbstractContainerMenu(null, 21) {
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
        assertFalse(new IaijutsuSettingsUpdatePacket(21, 0, IaijutsuSettings.BIT_HUD_DISPLAY).applyToMenu(menu, spectator));

        FriendlyByteBuf raw = new FriendlyByteBuf(Unpooled.buffer());
        try {
            raw.writeVarInt(21);
            raw.writeVarInt(0);
            raw.writeVarInt(IaijutsuSettings.VALID_MASK + 1);
            IaijutsuSettingsUpdatePacket decoded = IaijutsuSettingsUpdatePacket.decode(raw);
            assertEquals(IaijutsuSettings.VALID_MASK + 1, decoded.settingsMask());
            assertFalse(decoded.applyToMenu(menu, null));
        } finally {
            raw.release();
        }

        Player survivor = mock(Player.class);
        when(survivor.isSpectator()).thenReturn(false);
        assertTrue(new IaijutsuSettingsUpdatePacket(21, 0, IaijutsuSettings.BIT_HUD_DISPLAY).applyToMenu(menu, survivor));
        assertFalse(new IaijutsuSettingsUpdatePacket(21, 0, IaijutsuSettings.BIT_HUD_DISPLAY).applyToMenu(menu, survivor));
    }
}
