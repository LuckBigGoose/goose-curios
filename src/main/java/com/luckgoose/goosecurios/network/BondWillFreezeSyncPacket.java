package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 邦德的意志时停冻结同步数据包（S → C）。 */
public record BondWillFreezeSyncPacket(int entityId, UUID entityUuid, boolean frozen,
                                       double x, double y, double z, float xRot, float yRot) {

    public static void encode(BondWillFreezeSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeUUID(msg.entityUuid);
        buf.writeBoolean(msg.frozen);
        if (msg.frozen) {
            buf.writeDouble(msg.x);
            buf.writeDouble(msg.y);
            buf.writeDouble(msg.z);
            buf.writeFloat(msg.xRot);
            buf.writeFloat(msg.yRot);
        }
    }

    public static BondWillFreezeSyncPacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        UUID uuid = buf.readUUID();
        if (!buf.readBoolean()) {
            return new BondWillFreezeSyncPacket(entityId, uuid, false, 0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
        }
        return new BondWillFreezeSyncPacket(entityId, uuid, true,
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat());
    }
}
