package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.util.BitmaskSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 统一饰品设置实时保存包（C → S），替代邦德/见切/戏谱三份同构包。
 */
public record CurioSettingsUpdatePacket(Kind kind, int containerId, int slotIndex, int settingsMask) {

    public enum Kind {
        BOND_WILL(BondWillSettings.SCHEMA, BondWillItem.class,
                p -> BondWillState.requestSettingsRefresh(p.getUUID())),
        IAIJUTSU(IaijutsuSettings.SCHEMA, IaijutsuIroncladItem.class,
                IaijutsuEventHandler::syncEquippedSettings),
        PLAYBOOK(PlaybookSettings.SCHEMA, ThousandMasksPlaybookItem.class,
                PlaybookEventHandler::syncEquippedSettings);

        static final Kind[] VALUES = values();
        final BitmaskSettings schema;
        final Class<? extends Item> itemClass;
        final Consumer<ServerPlayer> onSynced;

        Kind(BitmaskSettings schema, Class<? extends Item> itemClass, Consumer<ServerPlayer> onSynced) {
            this.schema = schema;
            this.itemClass = itemClass;
            this.onSynced = onSynced;
        }
    }

    public static void encode(CurioSettingsUpdatePacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind.ordinal());
        buf.writeVarInt(msg.containerId);
        buf.writeVarInt(msg.slotIndex);
        buf.writeVarInt(msg.settingsMask & msg.kind.schema.validMask());
    }

    public static CurioSettingsUpdatePacket decode(FriendlyByteBuf buf) {
        int ord = buf.readUnsignedByte();
        Kind kind = ord < Kind.VALUES.length ? Kind.VALUES[ord] : Kind.BOND_WILL;
        return new CurioSettingsUpdatePacket(kind, buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(CurioSettingsUpdatePacket msg, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null && msg.applyToMenu(player.containerMenu, player)) {
                player.containerMenu.broadcastChanges();
                msg.kind.onSynced.accept(player);
            }
        });
        ctx.setPacketHandled(true);
    }

    boolean applyToMenu(AbstractContainerMenu menu, Player player) {
        if ((player != null && player.isSpectator())
                || containerId != menu.containerId || slotIndex < 0 || slotIndex >= menu.slots.size()
                || (settingsMask & ~kind.schema.validMask()) != 0 || !menu.stillValid(player)) {
            return false;
        }
        Slot slot = menu.getSlot(slotIndex);
        if (slot instanceof ResultSlot || slot instanceof MerchantResultSlot) {
            return false;
        }
        ItemStack stack = slot.getItem();
        boolean isCurioSlot = slot instanceof CurioSlot;
        if (stack.isEmpty() || !kind.itemClass.isInstance(stack.getItem())
                || (!isCurioSlot && !slot.mayPickup(player))) {
            return false;
        }
        if (stack.getTag() != null && stack.getTag().contains(kind.schema.root())
                && kind.schema.maskOf(stack) == settingsMask) {
            return false;
        }
        kind.schema.applyMask(stack, settingsMask);
        slot.setChanged();
        return true;
    }
}
