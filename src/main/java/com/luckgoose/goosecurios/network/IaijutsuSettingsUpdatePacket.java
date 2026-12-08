package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 寸鞘·明镜见切饰品设置实时保存包（C → S）。
 */
public record IaijutsuSettingsUpdatePacket(int containerId, int slotIndex, int settingsMask) {

    public static void encode(IaijutsuSettingsUpdatePacket message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.containerId());
        buffer.writeVarInt(message.slotIndex());
        buffer.writeVarInt(message.settingsMask() & IaijutsuSettings.VALID_MASK);
    }

    public static IaijutsuSettingsUpdatePacket decode(FriendlyByteBuf buffer) {
        return new IaijutsuSettingsUpdatePacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt()
        );
    }

    public static void handle(IaijutsuSettingsUpdatePacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && message.applyToMenu(player.containerMenu, player)) {
                player.containerMenu.broadcastChanges();
                IaijutsuEventHandler.syncEquippedSettings(player);
            }
        });
        context.setPacketHandled(true);
    }

    boolean applyToMenu(AbstractContainerMenu menu, Player player) {
        if (player != null && player.isSpectator()) {
            return false;
        }
        if (containerId != menu.containerId || slotIndex < 0 || slotIndex >= menu.slots.size()
                || (settingsMask & ~IaijutsuSettings.VALID_MASK) != 0 || !menu.stillValid(player)) {
            return false;
        }
        Slot slot = menu.getSlot(slotIndex);
        if (slot instanceof ResultSlot || slot instanceof MerchantResultSlot) {
            return false;
        }
        ItemStack stack = slot.getItem();
        boolean isCurioSlot = slot instanceof top.theillusivec4.curios.common.inventory.CurioSlot;
        if (stack.isEmpty() || !(stack.getItem() instanceof IaijutsuIroncladItem)
                || (!isCurioSlot && !slot.mayPickup(player))) {
            return false;
        }
        if (stack.getTag() != null && stack.getTag().contains(IaijutsuSettings.ROOT)
                && IaijutsuSettings.maskOf(stack) == settingsMask) {
            return false;
        }
        IaijutsuSettings.applyMask(stack, settingsMask);
        slot.setChanged();
        return true;
    }
}
