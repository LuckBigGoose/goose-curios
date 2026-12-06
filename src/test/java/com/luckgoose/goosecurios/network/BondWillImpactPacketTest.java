package com.luckgoose.goosecurios.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BondWillImpactPacketTest {

    @Test
    void roundTripPreservesTargetShooterAndProgress() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BondWillImpactPacket packet = new BondWillImpactPacket(42, 7, 0.98F);
            BondWillImpactPacket.encode(packet, buffer);

            BondWillImpactPacket decoded = BondWillImpactPacket.decode(buffer);
            assertEquals(42, decoded.getEntityId());
            assertEquals(7, decoded.getShooterEntityId());
            assertEquals(0.98F, decoded.getProgress(), 1.0E-6F);
        } finally {
            buffer.release();
        }
    }

    @Test
    void legacyTwoArgConstructorDefaultsShooterIdToMinusOne() {
        BondWillImpactPacket packet = new BondWillImpactPacket(19, 1.0F);
        assertEquals(19, packet.getEntityId());
        assertEquals(-1, packet.getShooterEntityId());
        assertEquals(1.0F, packet.getProgress(), 1.0E-6F);
    }
}
