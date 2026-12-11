package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import net.minecraft.network.FriendlyByteBuf;

/** 焚书者的舌钉客户端佩戴状态与服务端配置同步数据包（S → C）。 */
public record BookburnerSyncPacket(boolean equipped, BookburnerState.Params params) {

    public BookburnerSyncPacket {
        if (params == null) params = BookburnerState.Params.defaults();
    }

    public static BookburnerSyncPacket of(boolean equipped, BookburnerState.Params params) {
        return new BookburnerSyncPacket(equipped, params);
    }

    public static BookburnerSyncPacket inactive(BookburnerState.Params params) {
        return new BookburnerSyncPacket(false, params);
    }

    public static void encode(BookburnerSyncPacket packet, FriendlyByteBuf buf) {
        RecordCodec.encode(packet, buf);
    }

    public static BookburnerSyncPacket decode(FriendlyByteBuf buf) {
        return RecordCodec.decode(BookburnerSyncPacket.class, buf);
    }
}
