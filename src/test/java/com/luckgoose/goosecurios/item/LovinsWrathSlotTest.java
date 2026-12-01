package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.eventbus.api.Event;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.event.CurioEquipEvent;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.common.inventory.DynamicStackHandler;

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
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(wearer)).thenReturn(false);
            var first = new CurioEquipEvent(stack, context);
            handler.onCurioEquip(first);
            assertEquals(Event.Result.DEFAULT, first.getResult());
            var blockedElsewhere = new CurioEquipEvent(stack, context);
            blockedElsewhere.setResult(Event.Result.DENY);
            handler.onCurioEquip(blockedElsewhere);
            assertEquals(Event.Result.DENY, blockedElsewhere.getResult());
            rules.when(() -> LovinsWrathRules.hasLovinsWrath(wearer)).thenReturn(true);
            var duplicate = new CurioEquipEvent(stack, context);
            handler.onCurioEquip(duplicate);
            assertEquals(Event.Result.DENY, duplicate.getResult());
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
}
