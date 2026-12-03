package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 焚书者的舌钉客户端状态同步数据包（S→C）
 */
public record BookburnerSyncPacket(
        boolean equipped,
        int overheatStacks,
        int maxOverheatStacks,
        int overheatTicks,
        int maxOverheatTicks,
        float overloadShield,
        int shieldTicks,
        int maxShieldTicks,
        float lastMultiplier,
        int bonusHoldTicks
) {

    public static BookburnerSyncPacket inactive() {
        return new BookburnerSyncPacket(false, 0, 6, 0, 100, 0.0F, 0, 70, 1.0F, 0);
    }

    public static BookburnerSyncPacket fromState(boolean equipped,
                                                 BookburnerState.PlayerData data,
                                                 BookburnerState.Params params) {
        return new BookburnerSyncPacket(
                equipped,
                data.overheatStacks(),
                params.maxOverheatStacks(),
                data.overheatTicksRemaining(),
                params.overheatDurationTicks(),
                data.overloadShield(),
                data.shieldTicksRemaining(),
                params.shieldDurationTicks(),
                data.lastMultiplier(),
                data.bonusHoldTicks()
        );
    }

    public static void encode(BookburnerSyncPacket packet, FriendlyByteBuf buf) {
        buf.writeBoolean(packet.equipped);
        buf.writeVarInt(packet.overheatStacks);
        buf.writeVarInt(packet.maxOverheatStacks);
        buf.writeVarInt(packet.overheatTicks);
        buf.writeVarInt(packet.maxOverheatTicks);
        buf.writeFloat(packet.overloadShield);
        buf.writeVarInt(packet.shieldTicks);
        buf.writeVarInt(packet.maxShieldTicks);
        buf.writeFloat(packet.lastMultiplier);
        buf.writeVarInt(packet.bonusHoldTicks);
    }

    public static BookburnerSyncPacket decode(FriendlyByteBuf buf) {
        return new BookburnerSyncPacket(
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt()
        );
    }

    public static void handle(BookburnerSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBookburnerSync(packet)));
        ctx.setPacketHandled(true);
    }
}
