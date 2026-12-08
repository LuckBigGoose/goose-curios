package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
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
        int tierOrdinal,
        int targetEntityId,
        int extraData,
        int actorEntityId
) {

    public PlaybookFxPacket(Kind kind, double x, double y, double z, int rgbColor, int tierOrdinal) {
        this(kind, x, y, z, rgbColor, tierOrdinal, -1, 0, -1);
    }

    public PlaybookFxPacket(Kind kind, double x, double y, double z, int rgbColor, int tierOrdinal, int targetEntityId) {
        this(kind, x, y, z, rgbColor, tierOrdinal, targetEntityId, 0, -1);
    }

    public PlaybookFxPacket(Kind kind, double x, double y, double z, int rgbColor, int tierOrdinal,
                            int targetEntityId, int extraData) {
        this(kind, x, y, z, rgbColor, tierOrdinal, targetEntityId, extraData, -1);
    }

    public enum Kind {
        VARIATION_SPARK,
        SPOTLIGHT_ECHO,
        GRAND_FINALE,
        FATIGUE_BUZZ,
        FINALE_MASK_FLIP,
        FINALE_RETRACT
    }

    public static void encode(PlaybookFxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeInt(msg.rgbColor);
        buf.writeVarInt(msg.tierOrdinal);
        buf.writeVarInt(msg.targetEntityId);
        buf.writeVarInt(msg.extraData);
        buf.writeVarInt(msg.actorEntityId);
    }

    public static PlaybookFxPacket decode(FriendlyByteBuf buf) {
        return new PlaybookFxPacket(
                buf.readEnum(Kind.class),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void handle(PlaybookFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handlePlaybookFx",
                new Class<?>[]{PlaybookFxPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
