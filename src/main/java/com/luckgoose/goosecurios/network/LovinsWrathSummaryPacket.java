package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LovinsWrathSummaryPacket(int wrath, int completed) {
    public static void encode(LovinsWrathSummaryPacket message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.wrath);
        buffer.writeVarInt(message.completed);
    }

    public static LovinsWrathSummaryPacket decode(FriendlyByteBuf buffer) {
        return new LovinsWrathSummaryPacket(buffer.readVarInt(), buffer.readVarInt());
    }

    public static void handle(LovinsWrathSummaryPacket message, Supplier<NetworkEvent.Context> supplier) {
        supplier.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlerInvoker.invoke("handleLovinsWrathSummary",
                        new Class<?>[]{int.class, int.class}, message.wrath, message.completed)));
        supplier.get().setPacketHandled(true);
    }
}
