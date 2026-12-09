package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public record LovinsWrathProgressPacket(UUID viewId, long baseVersion, long version,
                                       String configRevision, boolean full, int part, boolean last,
                                       int wrath, int completed, CompoundTag progress) {
    private static final int TARGETS_PER_PACKET = 64;

    public static List<LovinsWrathProgressPacket> split(UUID viewId, long baseVersion, long version,
                                                      String revision, boolean full, int wrath, int completed,
                                                      CompoundTag progress) {
        List<String> keys = new ArrayList<>(progress.getAllKeys());
        keys.sort(null);
        int parts = Math.max(1, (keys.size() + TARGETS_PER_PACKET - 1) / TARGETS_PER_PACKET);
        List<LovinsWrathProgressPacket> packets = new ArrayList<>(parts);
        for (int part = 0; part < parts; part++) {
            CompoundTag chunk = new CompoundTag();
            int end = Math.min(keys.size(), (part + 1) * TARGETS_PER_PACKET);
            for (int i = part * TARGETS_PER_PACKET; i < end; i++) {
                String k = keys.get(i);
                chunk.put(k, progress.getCompound(k));
            }
            packets.add(new LovinsWrathProgressPacket(viewId, baseVersion, version, revision, full,
                    part, part == parts - 1, wrath, completed, chunk));
        }
        return packets;
    }

    public static LovinsWrathProgressPacket unavailable(UUID viewId) {
        return new LovinsWrathProgressPacket(viewId, -1, -1, "", true, 0, true, 0, 0, new CompoundTag());
    }

    public static void encode(LovinsWrathProgressPacket message, FriendlyByteBuf buffer) {
        buffer.writeUUID(message.viewId);
        buffer.writeLong(message.baseVersion);
        buffer.writeLong(message.version);
        buffer.writeUtf(message.configRevision, 64);
        buffer.writeBoolean(message.full);
        buffer.writeVarInt(message.part);
        buffer.writeBoolean(message.last);
        buffer.writeVarInt(message.wrath);
        buffer.writeVarInt(message.completed);
        buffer.writeNbt(message.progress);
    }

    public static LovinsWrathProgressPacket decode(FriendlyByteBuf buffer) {
        UUID view = buffer.readUUID();
        long base = buffer.readLong();
        long version = buffer.readLong();
        String revision = buffer.readUtf(64);
        boolean full = buffer.readBoolean();
        int part = buffer.readVarInt();
        boolean last = buffer.readBoolean();
        int wrath = buffer.readVarInt();
        int completed = buffer.readVarInt();
        CompoundTag progress = buffer.readNbt();
        return new LovinsWrathProgressPacket(view, base, version, revision, full, part, last,
                wrath, completed, progress == null ? new CompoundTag() : progress);
    }

    public static void handle(LovinsWrathProgressPacket message, Supplier<NetworkEvent.Context> supplier) {
        supplier.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleLovinsWrathProgress(message)));
        supplier.get().setPacketHandled(true);
    }
}
