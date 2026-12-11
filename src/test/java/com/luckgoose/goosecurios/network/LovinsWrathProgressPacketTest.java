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
    void threeHundredTargetsRoundTripInSingleSnapshotPacket() {
        UUID session = UUID.randomUUID();
        CompoundTag progress = new CompoundTag();
        for (int i = 0; i < 300; i++) {
            progress.put("example:creature_" + i, target(10));
        }
        var packet = new LovinsWrathProgressPacket(session, 300L, "rules", 300, 300, progress);
        var decoded = roundTrip(packet);
        assertEquals(packet, decoded);

        LovinsWrathProgressView view = new LovinsWrathProgressView(session);
        assertEquals(LovinsWrathProgressView.Result.UPDATED, view.accept(decoded));
        assertTrue(view.ready());
        assertEquals(progress, view.progress());

        progress.put("example:creature_1", target(15));
        var updated = new LovinsWrathProgressPacket(session, 301L, "rules", 300, 300, progress);
        assertEquals(LovinsWrathProgressView.Result.UPDATED, view.accept(roundTrip(updated)));
        assertEquals(300, view.progress().size());
        assertEquals(15, view.progress().getCompound("example:creature_1").getInt("kills"));
        assertEquals(10, view.progress().getCompound("example:creature_2").getInt("kills"));
    }

    @Test
    void oldScreenAndStaleVersionPacketsAreIgnoredAndUnavailableClearsReady() {
        UUID session = UUID.randomUUID();
        var view = new LovinsWrathProgressView(session);
        assertEquals(LovinsWrathProgressView.Result.UPDATED,
                view.accept(new LovinsWrathProgressPacket(session, 2L, "rules", 5, 1, new CompoundTag())));
        assertEquals(LovinsWrathProgressView.Result.IGNORED,
                view.accept(new LovinsWrathProgressPacket(UUID.randomUUID(), 3L, "rules", 6, 2, new CompoundTag())));
        assertEquals(LovinsWrathProgressView.Result.IGNORED,
                view.accept(new LovinsWrathProgressPacket(session, 1L, "rules", 4, 0, new CompoundTag())));
        assertEquals(5, view.wrath());
        assertEquals(LovinsWrathProgressView.Result.UNAVAILABLE,
                view.accept(LovinsWrathProgressPacket.unavailable(session)));
        assertFalse(view.ready());
    }

    @Test
    void configurationSnapshotReplacesOldTargetsEvenAtSameProgressVersion() {
        UUID session = UUID.randomUUID();
        var view = new LovinsWrathProgressView(session);
        CompoundTag old = new CompoundTag();
        old.put("example:removed", target(10));
        view.accept(new LovinsWrathProgressPacket(session, 1L, "old", 5, 1, old));
        assertEquals(LovinsWrathProgressView.Result.UPDATED,
                view.accept(new LovinsWrathProgressPacket(session, 1L, "new", 5, 0, new CompoundTag())));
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
