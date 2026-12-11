package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record BondWillImpactPacket(int entityId, int shooterEntityId, float progress) {

    public static void encode(BondWillImpactPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId + 1);
        buf.writeVarInt(msg.shooterEntityId + 1);
        buf.writeFloat(msg.progress);
    }

    public static BondWillImpactPacket decode(FriendlyByteBuf buf) {
        return new BondWillImpactPacket(buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readFloat());
    }

    public static void handle(BondWillImpactPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBondWillImpact(msg.entityId, msg.shooterEntityId, msg.progress)
        ));
        ctx.get().setPacketHandled(true);
    }
}
