package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 枪巫的机匣状态同步数据包（S → C）：同步枪系进度、越冷膛温比例、红温状态、真身光束保活与炸膛锁
 */
public record ReceiverSyncPacket(
        boolean equipped,
        int gunCategoryOrdinal,
        boolean validOffhandFocus,
        boolean matchingStaff,
        float primaryRatio,
        boolean activeOrReady,
        int markOrFocusStacks,
        float breechHeatRatio,
        boolean inRedline,
        boolean beamChanneling,
        int spellColorRgb,
        int meltdownTicks,
        int maxMeltdownTicks
) {

    public static ReceiverSyncPacket empty() {
        return new ReceiverSyncPacket(false, -1, false, false, 0.0F, false, 0, 0.0F, false, false, 0x62E6D8, 0, 60);
    }

    public static void encode(ReceiverSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.equipped);
        buf.writeVarInt(msg.gunCategoryOrdinal);
        buf.writeBoolean(msg.validOffhandFocus);
        buf.writeBoolean(msg.matchingStaff);
        buf.writeFloat(msg.primaryRatio);
        buf.writeBoolean(msg.activeOrReady);
        buf.writeVarInt(msg.markOrFocusStacks);
        buf.writeFloat(msg.breechHeatRatio);
        buf.writeBoolean(msg.inRedline);
        buf.writeBoolean(msg.beamChanneling);
        buf.writeInt(msg.spellColorRgb);
        buf.writeVarInt(msg.meltdownTicks);
        buf.writeVarInt(msg.maxMeltdownTicks);
    }

    public static ReceiverSyncPacket decode(FriendlyByteBuf buf) {
        return new ReceiverSyncPacket(
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readFloat(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void handle(ReceiverSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handleReceiverSync",
                new Class<?>[]{ReceiverSyncPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
