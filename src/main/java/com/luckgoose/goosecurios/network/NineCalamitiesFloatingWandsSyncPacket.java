package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 九魔·九厄：玩家背后悬浮副魔杖阵列、联合吟唱进度与齐射爆发特效同步包（S → C，面向追踪者与本人）。
 */
public record NineCalamitiesFloatingWandsSyncPacket(
        UUID playerUuid,
        boolean active,
        List<FloatingWandEntry> wands,
        boolean chanting,
        boolean channeling,
        int chantTotalTicks,
        int chantElapsedTicks,
        boolean burstTriggered,
        int burstCount
) {

    public static final int MAX_FLOATING_WANDS = 8;

    public record FloatingWandEntry(
            int hotbarSlot,
            ItemStack wandStack,
            int spellColorRgb
    ) {
    }

    public static void encode(NineCalamitiesFloatingWandsSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.playerUuid);
        buf.writeBoolean(msg.active);
        List<FloatingWandEntry> list = msg.wands == null ? List.of() : msg.wands;
        int count = Math.min(MAX_FLOATING_WANDS, list.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            FloatingWandEntry entry = list.get(i);
            buf.writeVarInt(entry.hotbarSlot());
            buf.writeItem(entry.wandStack() == null ? ItemStack.EMPTY : entry.wandStack());
            buf.writeInt(entry.spellColorRgb());
        }
        buf.writeBoolean(msg.chanting);
        buf.writeBoolean(msg.channeling);
        buf.writeVarInt(Math.max(0, msg.chantTotalTicks));
        buf.writeVarInt(Math.max(0, msg.chantElapsedTicks));
        buf.writeBoolean(msg.burstTriggered);
        buf.writeVarInt(Math.max(0, msg.burstCount));
    }

    public static NineCalamitiesFloatingWandsSyncPacket decode(FriendlyByteBuf buf) {
        UUID uuid = buf.readUUID();
        boolean active = buf.readBoolean();
        int count = Math.max(0, Math.min(MAX_FLOATING_WANDS, buf.readVarInt()));
        List<FloatingWandEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int slot = buf.readVarInt();
            ItemStack stack = buf.readItem();
            int color = buf.readInt();
            entries.add(new FloatingWandEntry(slot, stack, color));
        }
        boolean chanting = buf.readBoolean();
        boolean channeling = buf.readBoolean();
        int chantTotal = Math.max(0, buf.readVarInt());
        int chantElapsed = Math.max(0, buf.readVarInt());
        boolean burst = buf.readBoolean();
        int burstCount = Math.max(0, buf.readVarInt());
        return new NineCalamitiesFloatingWandsSyncPacket(
                uuid, active, entries, chanting, channeling, chantTotal, chantElapsed, burst, burstCount
        );
    }

    public static void handle(NineCalamitiesFloatingWandsSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlerInvoker.invoke(
                        "handleNineCalamitiesFloatingWands",
                        new Class<?>[]{NineCalamitiesFloatingWandsSyncPacket.class},
                        msg
                )));
        ctx.setPacketHandled(true);
    }
}
