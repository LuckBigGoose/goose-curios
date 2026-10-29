package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.item.BondWillItem;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.SlotContext;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BondWillEquipmentTest {
    @Test
    void itemCallbacksDoNotDoubleCountOrClearRemainingRing() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        UUID id = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(id);
        BondWillItem item = mock(BondWillItem.class, CALLS_REAL_METHODS);
        SlotContext slot = new SlotContext("ring", player, 0, false, true);
        try {
            BondWillState.setEquippedCount(id, 2);
            item.onEquip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            BondWillState.setEquippedCount(id, 1);
            item.onUnequip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            assertTrue(BondWillState.isEquipped(id));
            BondWillState.setEquippedCount(id, 0);
            item.onUnequip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            assertFalse(BondWillState.isEquipped(id));
            item.onEquip(slot, ItemStack.EMPTY, ItemStack.EMPTY);
            assertFalse(BondWillState.isEquipped(id));
            assertTrue(BondWillState.consumeEquipmentRefresh(id));
            assertFalse(BondWillState.consumeEquipmentRefresh(id));
        } finally {
            BondWillState.setEquippedCount(id, 0);
            BondWillState.consumeEquipmentRefresh(id);
        }
    }
}
