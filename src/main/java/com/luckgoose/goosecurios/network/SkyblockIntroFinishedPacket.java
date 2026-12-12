package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

/**
 * 客户端 → 服务端：通知服务端空岛入场动画已播放完毕（或已跳过），请求解除无敌与锚点锁定。
 */
public record SkyblockIntroFinishedPacket(
        int sessionId,
        boolean skipped
) {

    public static void encode(SkyblockIntroFinishedPacket packet, FriendlyByteBuf buf) {
        RecordCodec.encode(packet, buf);
    }

    public static SkyblockIntroFinishedPacket decode(FriendlyByteBuf buf) {
        return RecordCodec.decode(SkyblockIntroFinishedPacket.class, buf);
    }
}
