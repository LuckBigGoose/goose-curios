package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 寸鞘·明镜见切状态同步数据包（S → C）
 */
public record IaijutsuSyncPacket(
        boolean equipped,
        boolean holdingBlade,
        byte phaseOrdinal,
        float pressure,
        int maxStacks,
        int guardElapsedTicks,
        int perfectWindowTicks,
        int preciseWindowTicks,
        int normalBlockHits,
        int normalGuardMaxHits,
        int counterWindowTicksRemaining,
        int counterWindowMaxTicks,
        int vulnerableTicksRemaining,
        int vulnerableMaxTicks,
        int guardCooldownTicks,
        int guardCooldownMaxTicks,
        byte primedGradeOrdinal,
        int chainBonusCount,
        long inputId,
        int settingsMask,
        int rankHoldTicksRemaining,
        boolean holdAutoGuard
) {

    public IaijutsuSyncPacket(
            boolean equipped,
            boolean holdingBlade,
            byte phaseOrdinal,
            float pressure,
            int maxStacks,
            int guardElapsedTicks,
            int perfectWindowTicks,
            int preciseWindowTicks,
            int normalBlockHits,
            int normalGuardMaxHits,
            int counterWindowTicksRemaining,
            int counterWindowMaxTicks,
            int vulnerableTicksRemaining,
            int vulnerableMaxTicks,
            int guardCooldownTicks,
            int guardCooldownMaxTicks,
            byte primedGradeOrdinal,
            int chainBonusCount,
            long inputId,
            int settingsMask,
            int rankHoldTicksRemaining
    ) {
        this(equipped, holdingBlade, phaseOrdinal, pressure, maxStacks,
                guardElapsedTicks, perfectWindowTicks, preciseWindowTicks, normalBlockHits, normalGuardMaxHits,
                counterWindowTicksRemaining, counterWindowMaxTicks, vulnerableTicksRemaining, vulnerableMaxTicks,
                guardCooldownTicks, guardCooldownMaxTicks, primedGradeOrdinal, chainBonusCount,
                inputId, settingsMask, rankHoldTicksRemaining, false);
    }

    public static IaijutsuSyncPacket inactive() {
        return new IaijutsuSyncPacket(
                false, false, (byte) 0, 0.0F, 5,
                0, 6, 11, 0, 2,
                0, 60, 0, 40, 0, 10, (byte) 0, 0, 0L,
                IaijutsuSettings.DEFAULT_MASK, 0, false
        );
    }

    public static IaijutsuSyncPacket fromState(boolean equipped, boolean holdingBlade,
                                               IaijutsuIroncladState.PlayerData data,
                                               IaijutsuIroncladState.Params params) {
        return fromState(equipped, holdingBlade, data, params, IaijutsuSettings.DEFAULT_MASK);
    }

    public static IaijutsuSyncPacket fromState(boolean equipped, boolean holdingBlade,
                                               IaijutsuIroncladState.PlayerData data,
                                               IaijutsuIroncladState.Params params,
                                               int settingsMask) {
        int curStacks = data.stacks(params.maxPressureStacks());
        return new IaijutsuSyncPacket(
                equipped,
                holdingBlade,
                (byte) data.phase().ordinal(),
                (float) data.pressure(),
                params.maxPressureStacks(),
                data.guardElapsedTicks(),
                params.computeEffectivePerfectWindowTicks(curStacks),
                params.computeEffectivePreciseWindowTicks(curStacks),
                data.normalBlockHitsThisStance(),
                Math.max(1, params.normalGuardMaxHits()),
                data.counterWindowTicksRemaining(),
                Math.max(1, params.counterLeftClickWindowTicks()),
                data.vulnerableTicksRemaining(),
                Math.max(1, params.staggerDurationTicks()),
                data.guardCooldownTicks(),
                Math.max(1, params.emptyReleaseCooldownTicks()),
                (byte) data.primedCounterGrade().ordinal(),
                data.activeChainBonusCount(),
                data.activeInputId(),
                settingsMask & IaijutsuSettings.VALID_MASK,
                Math.max(0, data.rankHoldTicksRemaining()),
                data.isHoldAutoGuardActive()
        );
    }

    public static void encode(IaijutsuSyncPacket packet, FriendlyByteBuf buf) {
        int flags = (packet.equipped ? 1 : 0)
                | (packet.holdingBlade ? 2 : 0)
                | (packet.holdAutoGuard ? 4 : 0);
        buf.writeByte(flags);
        buf.writeByte(packet.phaseOrdinal);
        buf.writeFloat(packet.pressure);
        buf.writeVarInt(packet.maxStacks);
        buf.writeVarInt(packet.guardElapsedTicks);
        buf.writeVarInt(packet.perfectWindowTicks);
        buf.writeVarInt(packet.preciseWindowTicks);
        buf.writeVarInt(packet.normalBlockHits);
        buf.writeVarInt(packet.normalGuardMaxHits);
        buf.writeVarInt(packet.counterWindowTicksRemaining);
        buf.writeVarInt(packet.counterWindowMaxTicks);
        buf.writeVarInt(packet.vulnerableTicksRemaining);
        buf.writeVarInt(packet.vulnerableMaxTicks);
        buf.writeVarInt(packet.guardCooldownTicks);
        buf.writeVarInt(packet.guardCooldownMaxTicks);
        buf.writeByte(packet.primedGradeOrdinal);
        buf.writeVarInt(packet.chainBonusCount);
        buf.writeVarLong(packet.inputId);
        buf.writeVarInt(packet.settingsMask & IaijutsuSettings.VALID_MASK);
        buf.writeVarInt(Math.max(0, packet.rankHoldTicksRemaining));
    }

    public static IaijutsuSyncPacket decode(FriendlyByteBuf buf) {
        int flags = buf.readUnsignedByte();
        return new IaijutsuSyncPacket(
                (flags & 1) != 0,
                (flags & 2) != 0,
                buf.readByte(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readByte(),
                buf.readVarInt(),
                buf.readVarLong(),
                buf.readVarInt() & IaijutsuSettings.VALID_MASK,
                Math.max(0, buf.readVarInt()),
                (flags & 4) != 0
        );
    }

    public static void handle(IaijutsuSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleIaijutsuSync(packet)));
        ctx.setPacketHandled(true);
    }
}
