package com.luckgoose.goosecurios.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SkyblockIntroPacketCodecTest {

    @Test
    void startPacketRoundTripsThroughFriendlyByteBuf() {
        SkyblockIntroStartPacket original = new SkyblockIntroStartPacket(
                42, 5.5D, 66.0D, 4.5D, 180.0F, -3.5F, true);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        SkyblockIntroStartPacket.encode(original, buf);
        SkyblockIntroStartPacket decoded = SkyblockIntroStartPacket.decode(buf);
        assertEquals(original, decoded);
    }

    @Test
    void finishedPacketRoundTripsThroughFriendlyByteBuf() {
        SkyblockIntroFinishedPacket original = new SkyblockIntroFinishedPacket(42, true);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        SkyblockIntroFinishedPacket.encode(original, buf);
        SkyblockIntroFinishedPacket decoded = SkyblockIntroFinishedPacket.decode(buf);
        assertEquals(original, decoded);
    }
}
