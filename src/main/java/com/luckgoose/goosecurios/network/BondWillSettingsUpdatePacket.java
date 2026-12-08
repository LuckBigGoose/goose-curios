package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.item.BondWillItem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public record BondWillSettingsUpdatePacket(int containerId, int slotIndex, int settingsMask) {
    private static final List<String> KEYS = List.of(
            BondWillSettings.TIME_STOP_DESATURATION,
            BondWillSettings.TIME_STOP_DISTORTION,
            BondWillSettings.SHOT_SOUND,
            BondWillSettings.SHOT_EFFECT,
            BondWillSettings.HITBOX_DISPLAY);
    private static final int VALID_MASK = (1 << KEYS.size()) - 1;

    public BondWillSettingsUpdatePacket(int containerId, int slotIndex, CompoundTag settings) {
        this(containerId, slotIndex, maskOf(settings));
    }

    private static int maskOf(CompoundTag settings) {
        int mask = 0;
        for (int index = 0; index < KEYS.size(); index++) {
            if (settings.getBoolean(KEYS.get(index))) {
                mask |= 1 << index;
            }
        }
        return mask;
    }

    public static void encode(BondWillSettingsUpdatePacket message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.containerId());
        buffer.writeVarInt(message.slotIndex());
        buffer.writeByte(message.settingsMask());
    }

    public static BondWillSettingsUpdatePacket decode(FriendlyByteBuf buffer) {
        return new BondWillSettingsUpdatePacket(buffer.readVarInt(), buffer.readVarInt(), buffer.readUnsignedByte());
    }

    public static void handle(BondWillSettingsUpdatePacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && message.applyToMenu(player.containerMenu, player)) {
                player.containerMenu.broadcastChanges();
            }
        });
        context.setPacketHandled(true);
    }

    boolean applyToMenu(AbstractContainerMenu menu, Player player) {
        if (player != null && player.isSpectator()) {
            return false;
        }
        if (containerId != menu.containerId || slotIndex < 0 || slotIndex >= menu.slots.size()
                || (settingsMask & ~VALID_MASK) != 0 || !menu.stillValid(player)) {
            return false;
        }
        Slot slot = menu.getSlot(slotIndex);
        if (slot instanceof ResultSlot || slot instanceof MerchantResultSlot) {
            return false;
        }
        ItemStack stack = slot.getItem();
        boolean isCurioSlot = slot instanceof top.theillusivec4.curios.common.inventory.CurioSlot;
        if (stack.isEmpty() || !(stack.getItem() instanceof BondWillItem)
                || (!isCurioSlot && !slot.mayPickup(player))) {
            return false;
        }
        if (stack.getTag() != null && stack.getTag().contains(BondWillSettings.ROOT)
                && maskOf(BondWillSettings.copySettings(stack)) == settingsMask) {
            return false;
        }
        CompoundTag settings = new CompoundTag();
        for (int index = 0; index < KEYS.size(); index++) {
            settings.putBoolean(KEYS.get(index), (settingsMask & (1 << index)) != 0);
        }
        BondWillSettings.applySettings(stack, settings);
        slot.setChanged();
        return true;
    }
}
