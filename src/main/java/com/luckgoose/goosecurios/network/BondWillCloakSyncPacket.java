package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

/** 邦德的意志隐匿状态同步数据包（S → C）。 */
public record BondWillCloakSyncPacket(int entityId, boolean cloaked) {

    public static void encode(BondWillCloakSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.cloaked);
    }

    public static BondWillCloakSyncPacket decode(FriendlyByteBuf buf) {
        return new BondWillCloakSyncPacket(buf.readVarInt(), buf.readBoolean());
    }
}
