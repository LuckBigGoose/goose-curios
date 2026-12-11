package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

public record LovinsWrathConfigPacket(String json) {
    public static void encode(LovinsWrathConfigPacket message, FriendlyByteBuf buffer) {
        buffer.writeUtf(message.json(), 262144);
    }

    public static LovinsWrathConfigPacket decode(FriendlyByteBuf buffer) {
        return new LovinsWrathConfigPacket(buffer.readUtf(262144));
    }
}
