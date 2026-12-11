package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CurioSettingsUpdatePacketTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Item mockItemFor(CurioSettingsUpdatePacket.Kind kind) {
        return switch (kind) {
            case BOND_WILL -> mock(BondWillItem.class);
            case IAIJUTSU -> mock(IaijutsuIroncladItem.class);
            case PLAYBOOK -> mock(ThousandMasksPlaybookItem.class);
        };
    }

    private static ItemStack mockStack(Item item, CompoundTag tag) {
        ItemStack stack = mock(ItemStack.class);
        when(stack.isEmpty()).thenReturn(false);
        when(stack.getItem()).thenReturn(item);
        when(stack.getTag()).thenReturn(tag);
        when(stack.getOrCreateTag()).thenReturn(tag);
        return stack;
    }

    private static AbstractContainerMenu menuWith(int containerId, Slot slot, boolean valid) {
        AbstractContainerMenu menu = new AbstractContainerMenu(null, containerId) {
            @Override
            public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
            @Override
            public boolean stillValid(Player p) { return valid; }
        };
        menu.slots.add(slot);
        return menu;
    }

    @ParameterizedTest
    @EnumSource(CurioSettingsUpdatePacket.Kind.class)
    void wireRoundTripAndValidUpdateWorksForAllKinds(CurioSettingsUpdatePacket.Kind kind) {
        int altMask = kind.schema.defaultMask() ^ 1;
        CurioSettingsUpdatePacket pkt = new CurioSettingsUpdatePacket(kind, 7, 0, altMask);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        CurioSettingsUpdatePacket.encode(pkt, buf);
        assertEquals(pkt, CurioSettingsUpdatePacket.decode(buf));

        CompoundTag tag = new CompoundTag();
        ItemStack stack = mockStack(mockItemFor(kind), tag);
        Slot slot = mock(Slot.class);
        when(slot.getItem()).thenReturn(stack);
        when(slot.mayPickup(any())).thenReturn(true);
        Player player = mock(Player.class);

        AbstractContainerMenu menu = menuWith(7, slot, true);
        assertTrue(pkt.applyToMenu(menu, player));
        assertEquals(altMask, kind.schema.maskOf(stack));
        verify(slot).setChanged();

        // Identical mask on already-tagged stack is rejected as no-op
        assertFalse(pkt.applyToMenu(menu, player));
    }

    @ParameterizedTest
    @EnumSource(CurioSettingsUpdatePacket.Kind.class)
    void curioSlotAllowedEvenWhenMayPickupIsFalse(CurioSettingsUpdatePacket.Kind kind) {
        CompoundTag tag = new CompoundTag();
        ItemStack stack = mockStack(mockItemFor(kind), tag);
        CurioSlot curioSlot = mock(CurioSlot.class);
        when(curioSlot.getItem()).thenReturn(stack);
        when(curioSlot.mayPickup(any())).thenReturn(false);
        Player player = mock(Player.class);

        int altMask = kind.schema.defaultMask() ^ 1;
        CurioSettingsUpdatePacket pkt = new CurioSettingsUpdatePacket(kind, 3, 0, altMask);
        assertTrue(pkt.applyToMenu(menuWith(3, curioSlot, true), player));
        assertEquals(altMask, kind.schema.maskOf(stack));
    }

    @Test
    void rejectsSpectatorInvalidMaskWrongContainerUnpickupableAndResultSlots() {
        CompoundTag tag = new CompoundTag();
        ItemStack stack = mockStack(mock(BondWillItem.class), tag);
        Slot normalSlot = mock(Slot.class);
        when(normalSlot.getItem()).thenReturn(stack);
        when(normalSlot.mayPickup(any())).thenReturn(true);

        Player player = mock(Player.class);
        AbstractContainerMenu menu = menuWith(5, normalSlot, true);

        // Spectator rejected
        when(player.isSpectator()).thenReturn(true);
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, 0).applyToMenu(menu, player));
        when(player.isSpectator()).thenReturn(false);

        // Wrong container / out-of-range slot / out-of-range mask bits / invalid menu rejected
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 6, 0, 0).applyToMenu(menu, player));
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 9, 0).applyToMenu(menu, player));
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, BondWillSettings.VALID_MASK + 1).applyToMenu(menu, player));
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, 0).applyToMenu(menuWith(5, normalSlot, false), player));

        // Wrong item class rejected
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.PLAYBOOK, 5, 0, 0).applyToMenu(menu, player));
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.IAIJUTSU, 5, 0, 0).applyToMenu(menu, player));

        // Non-curio slot that cannot be picked up rejected
        when(normalSlot.mayPickup(any())).thenReturn(false);
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, 0).applyToMenu(menu, player));

        // ResultSlot and MerchantResultSlot rejected
        ResultSlot resultSlot = mock(ResultSlot.class);
        when(resultSlot.getItem()).thenReturn(stack);
        when(resultSlot.mayPickup(any())).thenReturn(true);
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, 0).applyToMenu(menuWith(5, resultSlot, true), player));

        MerchantResultSlot merchantSlot = mock(MerchantResultSlot.class);
        when(merchantSlot.getItem()).thenReturn(stack);
        when(merchantSlot.mayPickup(any())).thenReturn(true);
        assertFalse(new CurioSettingsUpdatePacket(CurioSettingsUpdatePacket.Kind.BOND_WILL, 5, 0, 0).applyToMenu(menuWith(5, merchantSlot, true), player));

        // Sanity: schemas expose distinct bit widths
        assertEquals(0x1F, BondWillSettings.VALID_MASK);
        assertEquals(0x7FF, IaijutsuSettings.VALID_MASK);
        assertEquals(0x3FF, PlaybookSettings.VALID_MASK);
    }
}
