package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

public record BondWillImpactPacket(int entityId, int shooterEntityId, float progress) {

    public static void encode(BondWillImpactPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId + 1);
        buf.writeVarInt(msg.shooterEntityId + 1);
        buf.writeFloat(msg.progress);
    }

    public static BondWillImpactPacket decode(FriendlyByteBuf buf) {
        return new BondWillImpactPacket(buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readFloat());
    }
}
