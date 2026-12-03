package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 倦怠剧场的千面戏谱视效反馈包（S → C）
 */
public record PlaybookFxPacket(
        Kind kind,
        double x,
        double y,
        double z,
        int rgbColor,
        int tierOrdinal
) {

    public enum Kind {
        VARIATION_SPARK,
        SPOTLIGHT_ECHO,
        GRAND_FINALE,
        FATIGUE_BUZZ
    }

    public static void encode(PlaybookFxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeInt(msg.rgbColor);
        buf.writeVarInt(msg.tierOrdinal);
    }

    public static PlaybookFxPacket decode(FriendlyByteBuf buf) {
        return new PlaybookFxPacket(
                buf.readEnum(Kind.class),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt(),
                buf.readVarInt()
        );
    }

    public static void handle(PlaybookFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketHandlerInvoker.invoke(
                "handlePlaybookFx",
                new Class<?>[]{PlaybookFxPacket.class},
                msg
        ));
        ctx.setPacketHandled(true);
    }
}
