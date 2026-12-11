package com.luckgoose.goosecurios.network;

import net.minecraft.network.FriendlyByteBuf;

/** 寸鞘·明镜见切输入同步包（C → S）。 */
public record IaijutsuGuardInputPacket(Action action, long inputId) {

    public enum Action {
        GUARD_DOWN,
        GUARD_UP,
        TRIGGER_COUNTER;
        static final Action[] VALUES = values();
    }

    public static IaijutsuGuardInputPacket guardDown(long inputId) {
        return new IaijutsuGuardInputPacket(Action.GUARD_DOWN, inputId);
    }

    public static IaijutsuGuardInputPacket guardUp(long inputId) {
        return new IaijutsuGuardInputPacket(Action.GUARD_UP, inputId);
    }

    public static IaijutsuGuardInputPacket triggerCounter(long inputId) {
        return new IaijutsuGuardInputPacket(Action.TRIGGER_COUNTER, inputId);
    }

    public static void encode(IaijutsuGuardInputPacket packet, FriendlyByteBuf buf) {
        buf.writeByte(packet.action.ordinal());
        buf.writeVarLong(packet.inputId);
    }

    public static IaijutsuGuardInputPacket decode(FriendlyByteBuf buf) {
        int ord = Math.max(0, Math.min(Action.VALUES.length - 1, buf.readUnsignedByte()));
        return new IaijutsuGuardInputPacket(Action.VALUES[ord], buf.readVarLong());
    }
}
