package com.luckgoose.goosecurios.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 罪业怒火进度快照数据包（S → C，单包完整发送，避免分片/增量状态机）。 */
public record LovinsWrathProgressPacket(UUID viewId, long version, String configRevision,
                                        int wrath, int completed, CompoundTag progress) {

    public static LovinsWrathProgressPacket unavailable(UUID viewId) {
        return new LovinsWrathProgressPacket(viewId, -1L, "", 0, 0, new CompoundTag());
    }

    public static void encode(LovinsWrathProgressPacket message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.viewId);
        buffer.writeLong(message.version);
        buffer.writeUtf(message.configRevision, 64);
        buffer.writeVarInt(message.wrath);
        buffer.writeVarInt(message.completed);
        buffer.writeNbt(message.progress);
    }

    public static LovinsWrathProgressPacket decode(FriendlyByteBuf buffer) {
        UUID view = buffer.readUUID();
        long version = buffer.readLong();
        String revision = buffer.readUtf(64);
        int wrath = buffer.readVarInt();
        int completed = buffer.readVarInt();
        CompoundTag progress = buffer.readNbt();
        return new LovinsWrathProgressPacket(view, version, revision, wrath, completed,
                progress == null ? new CompoundTag() : progress);
    }
}
