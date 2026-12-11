package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 寸鞘·明镜见切三阶格挡火花、姿态与动作同步数据包（S → C）
 */
public record IaijutsuFxPacket(
        Kind kind,
        int actorEntityId,
        double x,
        double y,
        double z,
        float yaw,
        float impactPower,
        byte flags,
        String comboId
) {

    public static final byte FLAG_PERFECT = 1;
    public static final byte FLAG_PRECISE = 2;
    public static final byte FLAG_FULL_STACK_AZURE = 4;
    public static final byte FLAG_FOLLOW_UP_AUTO = 8;
    public static final byte FLAG_KEEP_GUARD_STANCE = 16;

    public enum Kind {
        SYNC_MOTION,
        GUARD_STANCE,
        GUARD_CLASH,
        GUARD_BROKEN,
        TARGET_ECHO;
        static final Kind[] VALUES = values();
    }

    public static IaijutsuFxPacket syncMotion(int actorEntityId, String comboId) {
        return syncMotion(actorEntityId, comboId, 0.0F);
    }

    public static IaijutsuFxPacket syncMotion(int actorEntityId, String comboId, float saSpeedBonus) {
        return new IaijutsuFxPacket(Kind.SYNC_MOTION, actorEntityId, 0.0D, 0.0D, 0.0D, 0.0F,
                Math.max(0.0F, saSpeedBonus), (byte) 0, comboId == null ? "" : comboId);
    }

    public static IaijutsuFxPacket guardStance(int actorEntityId, boolean guarding) {
        return new IaijutsuFxPacket(Kind.GUARD_STANCE, actorEntityId, 0.0D, 0.0D, 0.0D, 0.0F,
                guarding ? 1.0F : 0.0F, (byte) (guarding ? 1 : 0), "");
    }

    public static IaijutsuFxPacket guardClash(int actorEntityId, double x, double y, double z,
                                              float impactYawDeg, float damageAmount,
                                              GuardGrade grade, boolean fullStackAzure,
                                              boolean followUpAuto, boolean keepGuardStance) {
        int f = (grade == GuardGrade.PERFECT_GUARD ? FLAG_PERFECT : 0)
                | (grade == GuardGrade.PRECISE_GUARD ? FLAG_PRECISE : 0)
                | (fullStackAzure ? FLAG_FULL_STACK_AZURE : 0)
                | (followUpAuto ? FLAG_FOLLOW_UP_AUTO : 0)
                | (keepGuardStance ? FLAG_KEEP_GUARD_STANCE : 0);
        return new IaijutsuFxPacket(
                Kind.GUARD_CLASH, actorEntityId, x, y, z, impactYawDeg, damageAmount, (byte) f, ""
        );
    }

    public static IaijutsuFxPacket guardBroken(int actorEntityId, double x, double y, double z) {
        return new IaijutsuFxPacket(Kind.GUARD_BROKEN, actorEntityId, x, y, z, 0.0F, 0.0F, (byte) 0, "");
    }

    public static IaijutsuFxPacket targetEcho(int targetEntityId, boolean perfect, boolean fullStackAzure) {
        int f = (perfect ? FLAG_PERFECT : FLAG_PRECISE)
                | (fullStackAzure ? FLAG_FULL_STACK_AZURE : 0);
        return new IaijutsuFxPacket(Kind.TARGET_ECHO, targetEntityId, 0.0D, 0.0D, 0.0D, 0.0F,
                perfect ? 1.0F : 0.75F, (byte) f, "");
    }

    public boolean isPerfect() {
        return (flags & FLAG_PERFECT) != 0;
    }

    public boolean isPrecise() {
        return (flags & FLAG_PRECISE) != 0;
    }

    public boolean isFullStackAzure() {
        return (flags & FLAG_FULL_STACK_AZURE) != 0;
    }

    public boolean isFollowUpAuto() {
        return (flags & FLAG_FOLLOW_UP_AUTO) != 0;
    }

    public boolean keepGuardStance() {
        return (flags & FLAG_KEEP_GUARD_STANCE) != 0;
    }

    public static void encode(IaijutsuFxPacket packet, FriendlyByteBuf buf) {
        buf.writeByte(packet.kind.ordinal());
        buf.writeVarInt(packet.actorEntityId);
        switch (packet.kind) {
            case GUARD_STANCE, TARGET_ECHO -> buf.writeByte(packet.flags);
            case SYNC_MOTION -> {
                buf.writeFloat(packet.impactPower);
                buf.writeUtf(packet.comboId == null ? "" : packet.comboId, 128);
            }
            case GUARD_BROKEN -> {
                buf.writeDouble(packet.x);
                buf.writeDouble(packet.y);
                buf.writeDouble(packet.z);
            }
            case GUARD_CLASH -> {
                buf.writeDouble(packet.x);
                buf.writeDouble(packet.y);
                buf.writeDouble(packet.z);
                buf.writeFloat(packet.yaw);
                buf.writeFloat(packet.impactPower);
                buf.writeByte(packet.flags);
            }
        }
    }

    public static IaijutsuFxPacket decode(FriendlyByteBuf buf) {
        Kind[] kinds = Kind.VALUES;
        int ord = Math.max(0, Math.min(kinds.length - 1, buf.readUnsignedByte()));
        Kind kind = kinds[ord];
        int actorId = buf.readVarInt();
        return switch (kind) {
            case GUARD_STANCE -> {
                byte f = buf.readByte();
                yield new IaijutsuFxPacket(kind, actorId, 0.0D, 0.0D, 0.0D, 0.0F, (f & 1) != 0 ? 1.0F : 0.0F, f, "");
            }
            case TARGET_ECHO -> {
                byte f = buf.readByte();
                yield new IaijutsuFxPacket(kind, actorId, 0.0D, 0.0D, 0.0D, 0.0F, (f & FLAG_PERFECT) != 0 ? 1.0F : 0.75F, f, "");
            }
            case SYNC_MOTION -> new IaijutsuFxPacket(kind, actorId, 0.0D, 0.0D, 0.0D, 0.0F,
                    buf.readFloat(), (byte) 0, buf.readUtf(128));
            case GUARD_BROKEN -> new IaijutsuFxPacket(kind, actorId,
                    buf.readDouble(), buf.readDouble(), buf.readDouble(), 0.0F, 0.0F, (byte) 0, "");
            case GUARD_CLASH -> new IaijutsuFxPacket(kind, actorId,
                    buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readFloat(), buf.readFloat(), buf.readByte(), "");
        };
    }

    public static void handle(IaijutsuFxPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleIaijutsuFx(packet)));
        ctx.setPacketHandled(true);
    }
}
