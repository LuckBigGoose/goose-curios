package com.luckgoose.goosecurios.compat.tacz;

import com.luckgoose.goosecurios.effect.BondVanishingEffect;
import com.luckgoose.goosecurios.item.BondWillItem;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

    @Test
    void activateStealthThrottlesEffectRefreshAndReportsOnlyActualTransitions() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        MobEffect effect = new BondVanishingEffect();
        ServerPlayer player = mock(ServerPlayer.class);

        // 首次进入隐身：施加 20 tick 效果并返回 true
        when(player.getEffect(effect)).thenReturn(null);
        when(player.addEffect(any(MobEffectInstance.class))).thenReturn(true);
        assertTrue(BondWillState.activateStealth(player, effect));
        ArgumentCaptor<MobEffectInstance> captor = ArgumentCaptor.forClass(MobEffectInstance.class);
        verify(player, times(1)).addEffect(captor.capture());
        assertEquals(20, captor.getValue().getDuration());

        // 剩余 > 10 tick：跳过重复施加且返回 false
        when(player.getEffect(effect)).thenReturn(new MobEffectInstance(effect, 15));
        assertFalse(BondWillState.activateStealth(player, effect));
        verify(player, times(1)).addEffect(any(MobEffectInstance.class));

        // 剩余 <= 10 tick：续期到 20 tick，但因已处于隐身仍返回 false
        when(player.getEffect(effect)).thenReturn(new MobEffectInstance(effect, 10));
        assertFalse(BondWillState.activateStealth(player, effect));
        verify(player, times(2)).addEffect(any(MobEffectInstance.class));

        // 取消隐身仅在实际移除效果时返回 true
        when(player.removeEffect(effect)).thenReturn(true, false);
        assertTrue(BondWillState.cancelStealth(player, effect));
        assertFalse(BondWillState.cancelStealth(player, effect));
    }

    @Test
    void zeroBonusShotContextPreservesCombatVersionForKillClear() {
        UUID id = UUID.randomUUID();
        long latestVersion = 0L;
        try {
            long firstVersion = BondWillState.markDamageDealt(id, 100);
            latestVersion = firstVersion;
            BondWillState.putShotContext(id, 999L, 0.0D, firstVersion, false, 100);

            BondWillState.ShotContext context = BondWillState.getShotContext(id, 999L, 101);
            assertNotNull(context);
            assertEquals(0.0D, context.bonus(), 1.0E-9D);
            assertEquals(firstVersion, context.combatVersion());
            assertFalse(context.timeStop());

            // 若之后产生新的战斗记录，旧射击不会误清较新的战斗状态
            long secondVersion = BondWillState.markDamageDealt(id, 102);
            latestVersion = secondVersion;
            assertNotEquals(firstVersion, secondVersion);
            BondWillState.clearCombatHistory(id, firstVersion);
            assertNotNull(BondWillState.getShotContext(id, 999L, 102));
        } finally {
            BondWillState.clearShotContexts(id);
            if (latestVersion != 0L) {
                BondWillState.clearCombatHistory(id, latestVersion);
            }
        }
    }
}
