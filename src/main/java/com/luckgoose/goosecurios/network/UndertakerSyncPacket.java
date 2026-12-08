package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 葬仪师的提灯状态同步数据包（S → C）
 */
public record UndertakerSyncPacket(
        boolean equipped,
        int cadenceStacks,
        int maxCadenceStacks,
        int cadenceTicks,
        int maxCadenceTicks,
        float attackSpeedBonus,
        float armorPenetration
) {

    public static void encode(UndertakerSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.equipped);
        buf.writeVarInt(msg.cadenceStacks);
        buf.writeVarInt(msg.maxCadenceStacks);
        buf.writeVarInt(msg.cadenceTicks);
        buf.writeVarInt(msg.maxCadenceTicks);
        buf.writeFloat(msg.attackSpeedBonus);
        buf.writeFloat(msg.armorPenetration);
    }

    public static UndertakerSyncPacket decode(FriendlyByteBuf buf) {
        return new UndertakerSyncPacket(
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readFloat()
        );
    }

    public static void handle(UndertakerSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handleUndertakerSync",
                new Class<?>[]{UndertakerSyncPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
