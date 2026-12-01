package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.LovinsWrathProgressView;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathProgressPacketTest {
    private static CompoundTag target(int kills) {
        CompoundTag target = new CompoundTag();
        target.putInt("kills", kills);
        CompoundTag claimed = new CompoundTag();
        claimed.putBoolean("10", true);
        target.put("claimed", claimed);
        return target;
    }

    private static LovinsWrathProgressPacket roundTrip(LovinsWrathProgressPacket packet) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LovinsWrathProgressPacket.encode(packet, buffer);
            return LovinsWrathProgressPacket.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    @Test
    void threeHundredTargetsArriveInChunksAndSubsequentUpdateOnlyContainsOneTarget() {
        UUID session = UUID.randomUUID();
        CompoundTag progress = new CompoundTag();
        for (int i = 0; i < 300; i++) {
            progress.put("example:creature_" + i, target(10));
        }
        var packets = LovinsWrathProgressPacket.split(session, -1, 300, "rules", true, 300, 300, progress);
        assertEquals(5, packets.size());
        LovinsWrathProgressView view = new LovinsWrathProgressView(session);
        int fullBytes = 0;
        for (var packet : packets) {
            assertTrue(packet.progress().size() <= 64);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                LovinsWrathProgressPacket.encode(packet, buffer);
                fullBytes += buffer.readableBytes();
                var decoded = LovinsWrathProgressPacket.decode(buffer);
                assertEquals(packet, decoded);
                var result = view.accept(decoded);
                if (packet.last()) {
                    assertEquals(LovinsWrathProgressView.Result.UPDATED, result);
                } else {
                    assertEquals(LovinsWrathProgressView.Result.WAITING, result);
                    assertFalse(view.ready());
                }
            } finally {
                buffer.release();
            }
        }
        assertEquals(progress, view.progress());
        CompoundTag delta = new CompoundTag();
        delta.put("example:creature_1", target(15));
        var packet = LovinsWrathProgressPacket.split(session, 300, 301, "rules", false, 300, 300, delta).get(0);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LovinsWrathProgressPacket.encode(packet, buffer);
            int deltaBytes = buffer.readableBytes();
            assertTrue(deltaBytes * 50 < fullBytes);
            System.out.printf("Lovin progress payload: 300-target full=%d bytes, one-target delta=%d bytes%n", fullBytes, deltaBytes);
        } finally {
            buffer.release();
        }
        assertEquals(LovinsWrathProgressView.Result.UPDATED, view.accept(roundTrip(packet)));
        assertEquals(300, view.progress().size());
        assertEquals(15, view.progress().getCompound("example:creature_1").getInt("kills"));
        assertEquals(10, view.progress().getCompound("example:creature_2").getInt("kills"));
    }

    @Test
    void oldScreenPacketsAreIgnoredAndRevisionGapsRequireFullResync() {
        UUID session = UUID.randomUUID();
        var view = new LovinsWrathProgressView(session);
        var full = LovinsWrathProgressPacket.split(session, -1, 1, "rules", true, 5, 1, new CompoundTag()).get(0);
        assertEquals(LovinsWrathProgressView.Result.UPDATED, view.accept(full));
        var wrongSession = LovinsWrathProgressPacket.split(UUID.randomUUID(), 1, 2, "rules", false, 6, 2, new CompoundTag()).get(0);
        assertEquals(LovinsWrathProgressView.Result.IGNORED, view.accept(wrongSession));
        var missingDelta = LovinsWrathProgressPacket.split(session, 2, 3, "rules", false, 7, 3, new CompoundTag()).get(0);
        assertEquals(LovinsWrathProgressView.Result.RESYNC, view.accept(missingDelta));
        assertEquals(5, view.wrath());
        assertEquals(LovinsWrathProgressView.Result.UNAVAILABLE, view.accept(LovinsWrathProgressPacket.unavailable(session)));
        assertFalse(view.ready());
    }

    @Test
    void configurationFullSnapshotReplacesOldTargetsEvenAtSameProgressVersion() {
        UUID session = UUID.randomUUID();
        var view = new LovinsWrathProgressView(session);
        CompoundTag old = new CompoundTag();
        old.put("example:removed", target(10));
        view.accept(LovinsWrathProgressPacket.split(session, -1, 1, "old", true, 5, 1, old).get(0));
        assertEquals(LovinsWrathProgressView.Result.UPDATED, view.accept(
                LovinsWrathProgressPacket.split(session, 1, 1, "new", true, 5, 0, new CompoundTag()).get(0)));
        assertTrue(view.progress().isEmpty());
        assertEquals(0, view.completed());
    }

    @Test
    void requestAndSummaryPacketsRoundTrip() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var request = new LovinsWrathProgressRequest(UUID.randomUUID(), LovinsWrathProgressRequest.OPEN, 12, 3, true);
            LovinsWrathProgressRequest.encode(request, buffer);
            assertEquals(request, LovinsWrathProgressRequest.decode(buffer));
            var summary = new LovinsWrathSummaryPacket(500, 42);
            LovinsWrathSummaryPacket.encode(summary, buffer);
            assertEquals(summary, LovinsWrathSummaryPacket.decode(buffer));
        } finally {
            buffer.release();
        }
    }
}
