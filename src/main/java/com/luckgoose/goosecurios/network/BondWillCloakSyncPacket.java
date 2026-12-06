package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 邦德的意志隐匿状态同步数据包（S → C，广播给所有追踪该玩家的客户端，修复多人模式无法对他人隐身）。
 */
public record BondWillCloakSyncPacket(int entityId, boolean cloaked) {

    public static void encode(BondWillCloakSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.cloaked);
    }

    public static BondWillCloakSyncPacket decode(FriendlyByteBuf buf) {
        return new BondWillCloakSyncPacket(buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(BondWillCloakSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlerInvoker.invoke("handleBondWillCloak",
                        new Class<?>[]{int.class, boolean.class},
                        msg.entityId, msg.cloaked)));
        ctx.setPacketHandled(true);
    }
}
