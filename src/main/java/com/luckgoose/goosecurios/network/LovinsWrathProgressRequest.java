package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.item.LovinsWrathItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

public record LovinsWrathProgressRequest(UUID viewId, int action, int containerId, int slotIndex,
                                         boolean inventory, String curioIdentifier, boolean cosmetic) {
    public static final int OPEN = 0;
    public static final int CLOSE = 1;

    public LovinsWrathProgressRequest(UUID viewId, int action, int containerId, int slotIndex, boolean inventory) {
        this(viewId, action, containerId, slotIndex, inventory, "", false);
    }

    public LovinsWrathProgressRequest withAction(int newAction) {
        return new LovinsWrathProgressRequest(viewId, newAction, containerId, slotIndex, inventory, curioIdentifier, cosmetic);
    }

    public static void encode(LovinsWrathProgressRequest message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.viewId);
        buffer.writeByte(message.action);
        buffer.writeVarInt(message.containerId);
        buffer.writeVarInt(message.slotIndex);
        buffer.writeBoolean(message.inventory);
        buffer.writeUtf(message.curioIdentifier, 256);
        buffer.writeBoolean(message.cosmetic);
    }

    public static LovinsWrathProgressRequest decode(FriendlyByteBuf buffer) {
        return new LovinsWrathProgressRequest(buffer.readUUID(), buffer.readUnsignedByte(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readUtf(256), buffer.readBoolean());
    }

    public ItemStack resolve(Player player) {
        if (slotIndex < 0 || (inventory && !curioIdentifier.isEmpty())) {
            return ItemStack.EMPTY;
        }
        if (!curioIdentifier.isEmpty()) {
            ItemStack stack = CuriosApi.getCuriosInventory(player).resolve()
                    .flatMap(handler -> handler.getStacksHandler(curioIdentifier))
                    .map(handler -> cosmetic ? handler.getCosmeticStacks() : handler.getStacks())
                    .filter(handler -> slotIndex < handler.getSlots())
                    .map(handler -> handler.getStackInSlot(slotIndex))
                    .orElse(ItemStack.EMPTY);
            return isLovin(stack) ? stack : ItemStack.EMPTY;
        }
        if (cosmetic) {
            return ItemStack.EMPTY;
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (containerId != menu.containerId || !menu.stillValid(player)) {
            return ItemStack.EMPTY;
        }
        ItemStack stack;
        if (inventory) {
            if (slotIndex >= player.getInventory().getContainerSize()) return ItemStack.EMPTY;
            stack = player.getInventory().getItem(slotIndex);
        } else {
            if (slotIndex >= menu.slots.size()) return ItemStack.EMPTY;
            stack = menu.getSlot(slotIndex).getItem();
        }
        return isLovin(stack) ? stack : ItemStack.EMPTY;
    }

    private static boolean isLovin(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof LovinsWrathItem;
    }
}
