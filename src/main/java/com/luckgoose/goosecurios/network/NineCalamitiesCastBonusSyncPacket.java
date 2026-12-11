package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

/** 九魔·九厄施法共振同步数据包（S → C，使用 int 位掩码表示激活的 SpellType 流派）。 */
public record NineCalamitiesCastBonusSyncPacket(long until, int typeMask) {

    public static void encode(NineCalamitiesCastBonusSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeLong(msg.until);
        buf.writeVarInt(msg.typeMask);
    }

    public static NineCalamitiesCastBonusSyncPacket decode(FriendlyByteBuf buf) {
        return new NineCalamitiesCastBonusSyncPacket(buf.readLong(), buf.readVarInt());
    }
}
