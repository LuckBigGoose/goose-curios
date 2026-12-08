package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 枪巫的机匣世界视觉波纹与免拉栓/极速换弹动画收束包（S → C）
 */
public record ReceiverFxPacket(
        Kind kind,
        double x,
        double y,
        double z,
        int rgbColor,
        float radius
) {

    public enum Kind {
        SPELL_IMPACT,
        GRAND_OVERLOAD_IMPACT,
        OVERDRAW_PULSE,
        BACKFIRE_JAM,
        FAST_RELOAD_SNAP
    }

    public static void encode(ReceiverFxPacket msg, FriendlyByteBuf buf) {
        buf.writeEnum(msg.kind);
        buf.writeDouble(msg.x);
        buf.writeDouble(msg.y);
        buf.writeDouble(msg.z);
        buf.writeInt(msg.rgbColor);
        buf.writeFloat(msg.radius);
    }

    public static ReceiverFxPacket decode(FriendlyByteBuf buf) {
        return new ReceiverFxPacket(
                buf.readEnum(Kind.class),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readInt(),
                buf.readFloat()
        );
    }

    public static void handle(ReceiverFxPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handleReceiverFx",
                new Class<?>[]{ReceiverFxPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
