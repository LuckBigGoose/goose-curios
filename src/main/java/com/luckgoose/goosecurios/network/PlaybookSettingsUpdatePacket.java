package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.function.Supplier;

/**
 * 倦怠剧场的千面戏谱设置实时保存包（C → S）。
 */
public record PlaybookSettingsUpdatePacket(int containerId, int slotIndex, int settingsMask) {

    public static void encode(PlaybookSettingsUpdatePacket message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.containerId());
        buffer.writeVarInt(message.slotIndex());
        buffer.writeVarInt(message.settingsMask() & PlaybookSettings.VALID_MASK);
    }

    public static PlaybookSettingsUpdatePacket decode(FriendlyByteBuf buffer) {
        return new PlaybookSettingsUpdatePacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt()
        );
    }

    public static void handle(PlaybookSettingsUpdatePacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null && message.applyToMenu(player.containerMenu, player)) {
                player.containerMenu.broadcastChanges();
                PlaybookEventHandler.syncEquippedSettings(player);
            }
        });
        context.setPacketHandled(true);
    }

    boolean applyToMenu(AbstractContainerMenu menu, Player player) {
        if ((player != null && player.isSpectator())
                || containerId != menu.containerId || slotIndex < 0 || slotIndex >= menu.slots.size()
                || (settingsMask & ~PlaybookSettings.VALID_MASK) != 0 || !menu.stillValid(player)) {
            return false;
        }
        Slot slot = menu.getSlot(slotIndex);
        if (slot instanceof ResultSlot || slot instanceof MerchantResultSlot) {
            return false;
        }
        ItemStack stack = slot.getItem();
        boolean isCurioSlot = slot instanceof CurioSlot;
        if (stack.isEmpty() || !(stack.getItem() instanceof ThousandMasksPlaybookItem)
                || (!isCurioSlot && !slot.mayPickup(player))) {
            return false;
        }
        if (stack.getTag() != null
                && stack.getTag().contains(PlaybookSettings.ROOT)
                && PlaybookSettings.maskOf(stack) == settingsMask) {
            return false;
        }
        PlaybookSettings.applyMask(stack, settingsMask);
        slot.setChanged();
        return true;
    }
}
