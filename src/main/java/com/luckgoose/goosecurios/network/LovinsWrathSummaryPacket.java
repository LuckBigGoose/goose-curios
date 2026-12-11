package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

public record LovinsWrathSummaryPacket(int wrath, int completed) {
    public static void encode(LovinsWrathSummaryPacket message, FriendlyByteBuf buffer) {
        buffer.writeVarInt(message.wrath);
        buffer.writeVarInt(message.completed);
    }

    public static LovinsWrathSummaryPacket decode(FriendlyByteBuf buffer) {
        return new LovinsWrathSummaryPacket(buffer.readVarInt(), buffer.readVarInt());
    }
}
