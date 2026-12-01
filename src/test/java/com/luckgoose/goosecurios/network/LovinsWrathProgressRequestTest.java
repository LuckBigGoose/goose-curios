package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.item.LovinsWrathItem;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.LazyOptional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LovinsWrathProgressRequestTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private ItemStack boundItem() {
        ItemStack stack = mock(ItemStack.class);
        when(stack.getItem()).thenReturn(mock(LovinsWrathItem.class));
        CompoundTag tag = new CompoundTag();
        ListTag enchantments = new ListTag();
        CompoundTag enchantment = new CompoundTag();
        enchantment.putString("id", "enigmaticlegacy:eternal_binding");
        enchantment.putShort("lvl", (short) 1);
        enchantments.add(enchantment);
        tag.put("Enchantments", enchantments);
        when(stack.getTag()).thenReturn(tag);
        return stack;
    }

    private LovinsWrathProgressRequest curio(String identifier, int index, boolean cosmetic) {
        return new LovinsWrathProgressRequest(UUID.randomUUID(), LovinsWrathProgressRequest.OPEN,
                999, index, false, identifier, cosmetic);
    }

    @Test
    void boundCurioInCustomSlotCanBeReadWithoutMenuSlotOrUnequipPermission() {
        Player player = mock(Player.class);
        ICuriosItemHandler inventory = mock(ICuriosItemHandler.class);
        ICurioStacksHandler slots = mock(ICurioStacksHandler.class);
        IDynamicStackHandler stacks = mock(IDynamicStackHandler.class);
        ItemStack bound = boundItem();
        CompoundTag original = bound.getTag().copy();
        when(inventory.getStacksHandler("other")).thenReturn(Optional.of(slots));
        when(slots.getStacks()).thenReturn(stacks);
        when(stacks.getSlots()).thenReturn(3);
        when(stacks.getStackInSlot(2)).thenReturn(bound);
        try (var api = mockStatic(CuriosApi.class)) {
            api.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> inventory));
            assertSame(bound, curio("other", 2, false).resolve(player));
            assertEquals(original, bound.getTag());
            verify(stacks, never()).extractItem(anyInt(), anyInt(), anyBoolean());
            verify(stacks, never()).setStackInSlot(anyInt(), any());
        }
    }

    @Test
    void unknownOutOfRangeAndUnequippedCuriosCannotAuthorizeAView() {
        Player player = mock(Player.class);
        ICuriosItemHandler inventory = mock(ICuriosItemHandler.class);
        ICurioStacksHandler slots = mock(ICurioStacksHandler.class);
        IDynamicStackHandler stacks = mock(IDynamicStackHandler.class);
        when(inventory.getStacksHandler("other")).thenReturn(Optional.of(slots));
        when(inventory.getStacksHandler("missing")).thenReturn(Optional.empty());
        when(slots.getStacks()).thenReturn(stacks);
        when(stacks.getSlots()).thenReturn(1);
        when(stacks.getStackInSlot(0)).thenReturn(ItemStack.EMPTY);
        try (var api = mockStatic(CuriosApi.class)) {
            api.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> inventory));
            assertTrue(curio("other", -1, false).resolve(player).isEmpty());
            assertTrue(curio("other", 1, false).resolve(player).isEmpty());
            assertTrue(curio("missing", 0, false).resolve(player).isEmpty());
            assertTrue(curio("other", 0, false).resolve(player).isEmpty());
            assertTrue(new LovinsWrathProgressRequest(UUID.randomUUID(), 0, 0, 0, true, "other", false)
                    .resolve(player).isEmpty());
            verify(stacks, never()).getStackInSlot(1);
        }
    }

    @Test
    void cosmeticAndFunctionalSlotsAreResolvedSeparately() {
        Player player = mock(Player.class);
        ICuriosItemHandler inventory = mock(ICuriosItemHandler.class);
        ICurioStacksHandler slots = mock(ICurioStacksHandler.class);
        IDynamicStackHandler functional = mock(IDynamicStackHandler.class);
        IDynamicStackHandler cosmetic = mock(IDynamicStackHandler.class);
        ItemStack bound = boundItem();
        when(inventory.getStacksHandler("charm")).thenReturn(Optional.of(slots));
        when(slots.getStacks()).thenReturn(functional);
        when(slots.getCosmeticStacks()).thenReturn(cosmetic);
        when(functional.getSlots()).thenReturn(1);
        when(cosmetic.getSlots()).thenReturn(1);
        when(functional.getStackInSlot(0)).thenReturn(ItemStack.EMPTY);
        when(cosmetic.getStackInSlot(0)).thenReturn(bound);
        try (var api = mockStatic(CuriosApi.class)) {
            api.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> inventory));
            assertTrue(curio("charm", 0, false).resolve(player).isEmpty());
            assertSame(bound, curio("charm", 0, true).resolve(player));
        }
    }

    @Test
    void readOnlyMenuRequestDoesNotRequirePickupPermission() {
        Player player = mock(Player.class);
        AbstractContainerMenu menu = spy(new AbstractContainerMenu(null, 12) {
            @Override public ItemStack quickMoveStack(Player owner, int index) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(Player owner) { return true; }
        });
        player.containerMenu = menu;
        Slot slot = mock(Slot.class);
        ItemStack bound = boundItem();
        menu.slots.add(slot);
        when(menu.stillValid(player)).thenReturn(true);
        when(menu.getSlot(0)).thenReturn(slot);
        when(slot.getItem()).thenReturn(bound);
        when(slot.mayPickup(player)).thenReturn(false);
        var request = new LovinsWrathProgressRequest(UUID.randomUUID(), 0, menu.containerId, 0, false);
        assertSame(bound, request.resolve(player));
        verify(slot, never()).mayPickup(player);
        when(menu.stillValid(player)).thenReturn(false);
        assertTrue(request.resolve(player).isEmpty());
    }

    @Test
    void curioLocationSurvivesPacketRoundTripHeartbeatAndClose() {
        for (boolean cosmetic : new boolean[]{false, true}) {
            var request = curio("custom_accessory", 2, cosmetic);
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                LovinsWrathProgressRequest.encode(request, buffer);
                assertEquals(request, LovinsWrathProgressRequest.decode(buffer));
                var heartbeat = request.withAction(LovinsWrathProgressRequest.KEEP_ALIVE);
                assertEquals(request.curioIdentifier(), heartbeat.curioIdentifier());
                assertEquals(request.slotIndex(), heartbeat.slotIndex());
                assertEquals(cosmetic, heartbeat.cosmetic());
                assertEquals(request, heartbeat.withAction(LovinsWrathProgressRequest.OPEN));
                assertEquals(request.curioIdentifier(), request.withAction(LovinsWrathProgressRequest.CLOSE).curioIdentifier());
            } finally {
                buffer.release();
            }
        }
    }
}
