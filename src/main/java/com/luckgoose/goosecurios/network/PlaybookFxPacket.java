package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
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
        FINALE_RETRACT;
        static final Kind[] VALUES = values();
    }

    public static void encode(PlaybookFxPacket msg, FriendlyByteBuf buf) {
        buf.writeByte(msg.kind.ordinal());
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeInt(msg.rgbColor);
        buf.writeByte(msg.tierOrdinal);
        buf.writeVarInt(msg.targetEntityId + 1);
        buf.writeVarInt(msg.extraData);
        buf.writeVarInt(msg.actorEntityId + 1);
    }

    public static PlaybookFxPacket decode(FriendlyByteBuf buf) {
        int ord = Math.max(0, Math.min(Kind.VALUES.length - 1, buf.readUnsignedByte()));
        return new PlaybookFxPacket(
                Kind.VALUES[ord],
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt(),
                buf.readByte(),
                buf.readVarInt() - 1,
                buf.readVarInt(),
                buf.readVarInt() - 1
        );
    }

    public static void handle(PlaybookFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlers.handlePlaybookFx(msg)));
        ctx.setPacketHandled(true);
    }
}
