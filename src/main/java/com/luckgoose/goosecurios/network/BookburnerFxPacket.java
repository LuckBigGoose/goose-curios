package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 焚书者的舌钉客户端视觉与冲击演出数据包（S→C）
 */
public record BookburnerFxPacket(
        Kind kind,
        int actorEntityId,
        double x,
        double y,
        double z,
        float intensity
) {

    public enum Kind {
        COOLDOWN_BORROW,
        POINT_BLANK_DETONATION,
        SPELL_FIZZLE;
        static final Kind[] VALUES = values();
    }

    public static BookburnerFxPacket cooldownBorrow(int actorEntityId, double x, double y, double z, float intensity) {
        return new BookburnerFxPacket(Kind.COOLDOWN_BORROW, actorEntityId, x, y, z, intensity);
    }

    public static BookburnerFxPacket pointBlank(int actorEntityId, double x, double y, double z, float intensity) {
        return new BookburnerFxPacket(Kind.POINT_BLANK_DETONATION, actorEntityId, x, y, z, intensity);
    }

    public static BookburnerFxPacket fizzle(int actorEntityId, double x, double y, double z) {
        return new BookburnerFxPacket(Kind.SPELL_FIZZLE, actorEntityId, x, y, z, 1.0F);
    }

    public static void encode(BookburnerFxPacket packet, FriendlyByteBuf buf) {
        buf.writeByte(packet.kind.ordinal());
        buf.writeVarInt(packet.actorEntityId);
        buf.writeDouble(packet.x);
        buf.writeDouble(packet.y);
        buf.writeDouble(packet.z);
        buf.writeFloat(packet.intensity);
    }

    public static BookburnerFxPacket decode(FriendlyByteBuf buf) {
        Kind[] kinds = Kind.VALUES;
        int ord = Math.max(0, Math.min(kinds.length - 1, buf.readUnsignedByte()));
        return new BookburnerFxPacket(
                kinds[ord],
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readFloat()
        );
    }

    public static void handle(BookburnerFxPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBookburnerFx(packet)));
        ctx.setPacketHandled(true);
    }
}
