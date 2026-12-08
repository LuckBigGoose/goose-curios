package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 葬仪师的提灯世界特效与客户端原版精魂吸附同步数据包（S → C）
 */
public record UndertakerFxPacket(
        Kind kind,
        double x,
        double y,
        double z,
        float radiusOrIntensity,
        int rgbColor,
        int spiritEntityId,
        int ownerEntityId
) {

    public enum Kind {
        SPIRIT_ATTRACT,
        SPIRIT_DETONATE,
        HOST_DEVOUR
    }

    public static void encode(UndertakerFxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeFloat(msg.radiusOrIntensity);
        buf.writeInt(msg.rgbColor);
        buf.writeVarInt(msg.spiritEntityId);
        buf.writeVarInt(msg.ownerEntityId);
    }

    public static UndertakerFxPacket decode(FriendlyByteBuf buf) {
        return new UndertakerFxPacket(
                buf.readEnum(Kind.class),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat(),
                buf.readInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public static void handle(UndertakerFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handleUndertakerFx",
                new Class<?>[]{UndertakerFxPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
