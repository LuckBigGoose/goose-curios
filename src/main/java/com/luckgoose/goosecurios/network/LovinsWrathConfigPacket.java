package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LovinsWrathConfigPacket(String json) {
    public static void encode(LovinsWrathConfigPacket message, FriendlyByteBuf buffer) {
        buffer.writeUtf(message.json(), 262144);
    }

    public static LovinsWrathConfigPacket decode(FriendlyByteBuf buffer) {
        return new LovinsWrathConfigPacket(buffer.readUtf(262144));
    }

    public static void handle(LovinsWrathConfigPacket message, Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlerInvoker.invoke("handleLovinsWrathConfig",
                        new Class<?>[]{String.class}, message.json())));
        context.get().setPacketHandled(true);
    }
}
