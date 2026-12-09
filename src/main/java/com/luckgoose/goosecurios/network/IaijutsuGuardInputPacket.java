package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 寸鞘·明镜见切输入同步包（C → S）：右键架刀按下/松开 + 3 秒窗口内左键触发反击 SA。
 */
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
        Action[] actions = Action.VALUES;
        int ord = Math.max(0, Math.min(actions.length - 1, buf.readUnsignedByte()));
        return new IaijutsuGuardInputPacket(actions[ord], buf.readVarLong());
    }

    public static void handle(IaijutsuGuardInputPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player != null) {
                IaijutsuEventHandler.handleGuardInput(player, packet.action, packet.inputId);
            }
        });
        ctx.setPacketHandled(true);
    }
}
