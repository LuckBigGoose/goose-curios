package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/** 短消息通知数据包（S → C）。 */
public record ShortStatusMessagePacket(Component message, int durationTicks) {

    public static void encode(ShortStatusMessagePacket msg, FriendlyByteBuf buf) {
        buf.writeComponent(msg.message);
        buf.writeVarInt(msg.durationTicks);
    }

    public static ShortStatusMessagePacket decode(FriendlyByteBuf buf) {
        return new ShortStatusMessagePacket(buf.readComponent(), buf.readVarInt());
    }
}
