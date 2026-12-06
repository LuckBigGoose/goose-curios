package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.malum.UndertakerEventHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 葬仪师的提灯空挥蓄力横扫通知数据包（C → S）
 *
 * <p>当玩家手持灵灾镰刀在空气中满蓄力横扫时发送，使远离 Boss 碰撞箱时也能引爆周围悬浮精魂。
 */
public record UndertakerSweepPacket(float clientChargeScale) {

    public static void encode(UndertakerSweepPacket msg, FriendlyByteBuf buf) {
        buf.writeFloat(msg.clientChargeScale);
    }

    public static UndertakerSweepPacket decode(FriendlyByteBuf buf) {
        return new UndertakerSweepPacket(buf.readFloat());
    }

    public static void handle(UndertakerSweepPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            // 葬仪师的提灯暂未完成，功能代码先注释停用
            // ServerPlayer sender = ctx.getSender();
            // if (sender != null) {
            //     UndertakerEventHandler.handleAirSweepRequest(sender, msg.clientChargeScale());
            // }
        });
        ctx.setPacketHandled(true);
    }
}
