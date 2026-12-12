package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 服务端 → 客户端：通知客户端启动空岛入场过场动画，并携带服务端已落位的出生岛锚点坐标与朝向。
 */
public record SkyblockIntroStartPacket(
        int sessionId,
        double anchorX,
        double anchorY,
        double anchorZ,
        float anchorYaw,
        float anchorPitch,
        boolean replay
) {

    public static void encode(SkyblockIntroStartPacket packet, FriendlyByteBuf buf) {
        RecordCodec.encode(packet, buf);
    }

    public static SkyblockIntroStartPacket decode(FriendlyByteBuf buf) {
        return RecordCodec.decode(SkyblockIntroStartPacket.class, buf);
    }
}
