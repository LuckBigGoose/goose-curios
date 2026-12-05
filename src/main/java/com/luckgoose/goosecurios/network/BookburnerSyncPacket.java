package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 焚书者的舌钉客户端佩戴状态与服务端配置同步数据包（S→C）
 */
public record BookburnerSyncPacket(
        boolean equipped,
        BookburnerState.Params params
) {

    public static BookburnerSyncPacket of(boolean equipped, BookburnerState.Params params) {
        return new BookburnerSyncPacket(equipped, params != null ? params : BookburnerState.Params.defaults());
    }

    public static BookburnerSyncPacket inactive(BookburnerState.Params params) {
        return of(false, params);
    }

    public static void encode(BookburnerSyncPacket packet, FriendlyByteBuf buf) {
        buf.writeBoolean(packet.equipped);
        BookburnerState.Params p = packet.params != null ? packet.params : BookburnerState.Params.defaults();
        buf.writeDouble(p.castTimeBonusStepSeconds());
        buf.writeDouble(p.castTimeBonusPerStep());
        buf.writeDouble(p.maxCastTimeBonus());
        buf.writeDouble(p.castTimeReductionInvertRatio());
        buf.writeDouble(p.peakRangeBlocks());
        buf.writeDouble(p.pointBlankPeakBonus());
        buf.writeDouble(p.maxEffectiveRangeBlocks());
        buf.writeDouble(p.edgeMinMultiplier());
        buf.writeDouble(p.maxAllowedCooldownReduction());
        buf.writeDouble(p.cooldownBorrowStepSeconds());
        buf.writeDouble(p.hpCostPerCooldownStep());
        buf.writeDouble(p.nonChantedDamagePenalty());
        buf.writeVarInt(p.maxStackedCooldownTicks());
    }

    public static BookburnerSyncPacket decode(FriendlyByteBuf buf) {
        boolean equipped = buf.readBoolean();
        BookburnerState.Params params = new BookburnerState.Params(
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt()
        );
        return new BookburnerSyncPacket(equipped, params);
    }

    public static void handle(BookburnerSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBookburnerSync(packet)));
        ctx.setPacketHandled(true);
    }
}
