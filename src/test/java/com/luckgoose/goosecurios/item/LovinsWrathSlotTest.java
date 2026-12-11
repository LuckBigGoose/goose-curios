package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioEquipEvent;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;
import top.theillusivec4.curios.common.inventory.DynamicStackHandler;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LovinsWrathSlotTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void customSlotUsesCuriosValidatorWithoutItemHardCodedRingRestriction() {
        LovinsWrathItem item = mock(LovinsWrathItem.class, CALLS_REAL_METHODS);
        ItemStack stack = mock(ItemStack.class);
        LivingEntity wearer = mock(LivingEntity.class);
        SlotContext context = new SlotContext("other", wearer, 0, false, true);
        assertTrue(item.canEquip(context, stack));
        assertTrue(item.canEquipFromUse(context, stack));
        DynamicStackHandler handler = new DynamicStackHandler(1, index -> context);
        ICurio curio = mock(ICurio.class);
        when(curio.canEquip(context)).thenAnswer(call -> item.canEquip(context, stack));
        try (var api = mockStatic(CuriosApi.class)) {
            api.when(() -> CuriosApi.getCurio(stack)).thenReturn(LazyOptional.of(() -> curio));
            api.when(() -> CuriosApi.isStackValid(context, stack)).thenReturn(true);
            assertTrue(handler.isItemValid(0, stack));
            api.when(() -> CuriosApi.isStackValid(context, stack)).thenReturn(false);
            assertFalse(handler.isItemValid(0, stack));
        }
    }

    @Test
    void customSlotEventRetainsSingleItemRestrictionWithoutForcingAllow() {
        ItemStack stack = mock(ItemStack.class);
        LivingEntity wearer = mock(LivingEntity.class);
        SlotContext context = new SlotContext("custom_accessory", wearer, 2, false, true);
        var handler = new LovinsWrathEventHandler();
        try (var items = mockStatic(LovinsWrathItem.class); var rules = mockStatic(LovinsWrathRules.class)) {
            items.when(() -> LovinsWrathItem.isLovinsWrath(stack)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.hasOtherLovinsWrath(wearer, "custom_accessory", 2)).thenReturn(false);
            var first = new CurioEquipEvent(stack, context);
            handler.onCurioEquip(first);
            assertEquals(Event.Result.DEFAULT, first.getResult());
            var blockedElsewhere = new CurioEquipEvent(stack, context);
            blockedElsewhere.setResult(Event.Result.DENY);
            handler.onCurioEquip(blockedElsewhere);
            assertEquals(Event.Result.DENY, blockedElsewhere.getResult());
            rules.when(() -> LovinsWrathRules.hasOtherLovinsWrath(wearer, "custom_accessory", 2)).thenReturn(true);
            var duplicate = new CurioEquipEvent(stack, context);
            handler.onCurioEquip(duplicate);
            assertEquals(Event.Result.DENY, duplicate.getResult());
        }
    }

    @Test
    void keepInventoryDeathCloneDoesNotSelfDenyLovinsWrathAndStillBlocksSecondRing() {
        UUID playerId = UUID.randomUUID();
        ServerPlayer oldPlayer = mock(ServerPlayer.class);
        ServerPlayer newPlayer = mock(ServerPlayer.class);
        when(oldPlayer.getUUID()).thenReturn(playerId);
        when(newPlayer.getUUID()).thenReturn(playerId);

        ItemStack lovinStack = mock(ItemStack.class);
        ItemStack forbiddenStack = new ItemStack(Items.GOLD_INGOT);
        ItemStack emptyStack = ItemStack.EMPTY;

        IDynamicStackHandler ringStacks = mock(IDynamicStackHandler.class);
        when(ringStacks.getSlots()).thenReturn(2);
        when(ringStacks.getStackInSlot(0)).thenReturn(emptyStack);
        when(ringStacks.getStackInSlot(1)).thenReturn(emptyStack);

        ICurioStacksHandler ringHandler = mock(ICurioStacksHandler.class);
        when(ringHandler.getStacks()).thenReturn(ringStacks);

        ICuriosItemHandler newCurios = mock(ICuriosItemHandler.class);
        when(newCurios.getCurios()).thenReturn(Map.of("ring", ringHandler));

        LovinsWrathEventHandler handler = new LovinsWrathEventHandler();
        CurioPresenceIndex.Events presenceEvents = new CurioPresenceIndex.Events();
        try (var api = mockStatic(CuriosApi.class);
             var items = mockStatic(LovinsWrathItem.class);
             var cfg = mockStatic(LovinsWrathConfig.class)) {
            api.when(() -> CuriosApi.getCuriosInventory(newPlayer)).thenReturn(LazyOptional.of(() -> newCurios));
            items.when(() -> LovinsWrathItem.isLovinsWrath(lovinStack)).thenReturn(true);
            items.when(() -> LovinsWrathItem.isLovinsWrath(forbiddenStack)).thenReturn(false);
            items.when(() -> LovinsWrathItem.isLovinsWrath(emptyStack)).thenReturn(false);
            cfg.when(() -> LovinsWrathConfig.isAllowedCurio(forbiddenStack)).thenReturn(false);

            // 模拟死亡前旧玩家在 CurioPresenceIndex 留有 BIT_LOVINS_WRATH 缓存
            CurioPresenceIndex.setServerPlayerBit(playerId, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
            assertEquals(Boolean.TRUE, CurioPresenceIndex.getCachedServerPlayerBit(playerId, CurioPresenceIndex.BIT_LOVINS_WRATH));

            // 1. PlayerEvent.Clone HIGHEST 阶段先清掉旧玩家 UUID 的残留缓存
            presenceEvents.onPlayerClonePre(new PlayerEvent.Clone(newPlayer, oldPlayer, true));
            assertNull(CurioPresenceIndex.getCachedServerPlayerBit(playerId, CurioPresenceIndex.BIT_LOVINS_WRATH));

            // 2. 即使缓存尚未刷新（或极端情况下仍残留 TRUE），克隆期间 Curios 校验新玩家 ring#0 放入「罪业怒火」也绝不自拒
            CurioPresenceIndex.setServerPlayerBit(playerId, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
            SlotContext ring0 = new SlotContext("ring", newPlayer, 0, false, true);
            CurioEquipEvent cloneEquip = new CurioEquipEvent(lovinStack, ring0);
            handler.onCurioEquip(cloneEquip);
            assertEquals(Event.Result.DEFAULT, cloneEquip.getResult(),
                    "Cloning Lovin's Wrath into new player's empty ring#0 must never self-deny");

            // 3. 放入 ring#0 之后，原地复验 ring#0 仍允许，但尝试在 ring#1 佩戴第二枚「罪业怒火」或非白名单饰品必须拒绝
            when(ringStacks.getStackInSlot(0)).thenReturn(lovinStack);
            assertFalse(LovinsWrathRules.hasOtherLovinsWrath(newPlayer, "ring", 0));
            assertTrue(LovinsWrathRules.hasOtherLovinsWrath(newPlayer, "ring", 1));

            SlotContext ring1 = new SlotContext("ring", newPlayer, 1, false, true);
            CurioEquipEvent duplicateEquip = new CurioEquipEvent(lovinStack, ring1);
            handler.onCurioEquip(duplicateEquip);
            assertEquals(Event.Result.DENY, duplicateEquip.getResult(),
                    "Second Lovin's Wrath in another slot must still be denied");

            CurioEquipEvent forbiddenEquip = new CurioEquipEvent(forbiddenStack, ring1);
            handler.onCurioEquip(forbiddenEquip);
            assertEquals(Event.Result.DENY, forbiddenEquip.getResult(),
                    "Non-whitelisted curio in another slot must still be denied");
        } finally {
            CurioPresenceIndex.clearServer();
        }
    }

    @Test
    void nullEntityAndCosmeticSlotsAreSafelyIgnoredInEquipChecks() {
        ItemStack stack = mock(ItemStack.class);
        LivingEntity wearer = mock(LivingEntity.class);
        var handler = new LovinsWrathEventHandler();
        LovinsWrathItem item = mock(LovinsWrathItem.class, CALLS_REAL_METHODS);

        SlotContext nullEntity = new SlotContext("ring", null, 0, false, true);
        var nullEvent = new CurioEquipEvent(stack, nullEntity);
        assertDoesNotThrow(() -> handler.onCurioEquip(nullEvent));
        assertEquals(Event.Result.DEFAULT, nullEvent.getResult());
        assertDoesNotThrow(() -> item.onEquip(nullEntity, ItemStack.EMPTY, stack));

        SlotContext cosmetic = new SlotContext("ring", wearer, 0, true, true);
        try (var items = mockStatic(LovinsWrathItem.class); var rules = mockStatic(LovinsWrathRules.class)) {
            items.when(() -> LovinsWrathItem.isLovinsWrath(stack)).thenReturn(false);
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(wearer)).thenReturn(true);
            rules.when(() -> LovinsWrathRules.isAllowedCurio(stack)).thenReturn(false);
            var cosmeticEvent = new CurioEquipEvent(stack, cosmetic);
            handler.onCurioEquip(cosmeticEvent);
            assertEquals(Event.Result.DEFAULT, cosmeticEvent.getResult());
            assertDoesNotThrow(() -> item.onEquip(cosmetic, ItemStack.EMPTY, stack));
            rules.verify(() -> LovinsWrathRules.dropOtherCurios(any(), any(), anyInt()), never());
        }
    }

    @Test
    void onUnequipClampsExcessHealthOnServerOnly() {
        LovinsWrathItem item = mock(LovinsWrathItem.class, CALLS_REAL_METHODS);
        LivingEntity wearer = mock(LivingEntity.class);
        Level serverLevel = mock(Level.class);
        when(serverLevel.isClientSide()).thenReturn(false);
        when(wearer.level()).thenReturn(serverLevel);
        when(wearer.getMaxHealth()).thenReturn(20.0F);
        when(wearer.getHealth()).thenReturn(35.0F);

        ItemStack oldStack = mock(ItemStack.class);
        ItemStack emptyNew = mock(ItemStack.class);
        when(emptyNew.is(item)).thenReturn(false);
        SlotContext ctx = new SlotContext("ring", wearer, 0, false, true);

        item.onUnequip(ctx, emptyNew, oldStack);
        verify(wearer).setHealth(20.0F);

        clearInvocations(wearer);
        ItemStack sameNew = mock(ItemStack.class);
        when(sameNew.is(item)).thenReturn(true);
        item.onUnequip(ctx, sameNew, oldStack);
        verify(wearer, never()).setHealth(anyFloat());

        SlotContext cosmetic = new SlotContext("ring", wearer, 0, true, true);
        item.onUnequip(cosmetic, emptyNew, oldStack);
        verify(wearer, never()).setHealth(anyFloat());

        Level clientLevel = mock(Level.class);
        when(clientLevel.isClientSide()).thenReturn(true);
        when(wearer.level()).thenReturn(clientLevel);
        item.onUnequip(ctx, emptyNew, oldStack);
        verify(wearer, never()).setHealth(anyFloat());

        when(wearer.level()).thenReturn(serverLevel);
        when(wearer.getHealth()).thenReturn(15.0F);
        item.onUnequip(ctx, emptyNew, oldStack);
        verify(wearer, never()).setHealth(anyFloat());
    }

    @Test
    void onEquipClampsExcessHealthOnFreshEquipAndAttributeRefresh() {
        LovinsWrathItem item = mock(LovinsWrathItem.class, CALLS_REAL_METHODS);
        LivingEntity wearer = mock(LivingEntity.class);
        Level serverLevel = mock(Level.class);
        when(serverLevel.isClientSide()).thenReturn(false);
        when(wearer.level()).thenReturn(serverLevel);
        when(wearer.getMaxHealth()).thenReturn(20.0F);
        when(wearer.getHealth()).thenReturn(30.0F);

        ItemStack stack = mock(ItemStack.class);
        ItemStack emptyPrev = mock(ItemStack.class);
        when(emptyPrev.is(item)).thenReturn(false);
        ItemStack samePrev = mock(ItemStack.class);
        when(samePrev.is(item)).thenReturn(true);
        SlotContext ctx = new SlotContext("ring", wearer, 0, false, true);

        try (var rules = mockStatic(LovinsWrathRules.class)) {
            rules.when(() -> LovinsWrathRules.dropOtherCurios(wearer, "ring", 0)).thenReturn(false);
            rules.when(() -> LovinsWrathRules.dropInvalidArmor(wearer)).thenReturn(false);

            item.onEquip(ctx, emptyPrev, stack);
            verify(wearer, times(1)).setHealth(20.0F);
            rules.verify(() -> LovinsWrathRules.dropOtherCurios(wearer, "ring", 0), times(1));

            // 相同戒指属性刷新触发重装备时，不重复掉落饰品/护甲，但仍须钳制超额生命值
            item.onEquip(ctx, samePrev, stack);
            verify(wearer, times(2)).setHealth(20.0F);
            rules.verify(() -> LovinsWrathRules.dropOtherCurios(wearer, "ring", 0), times(1));
        }
    }
}
