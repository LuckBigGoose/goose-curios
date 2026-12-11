package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 寸鞘·明镜见切动态状态同步数据包（S → C；7 项配置派生上限由客户端结合 CurioConfigSyncPacket 本地计算）。
 */
public record IaijutsuSyncPacket(
        boolean equipped,
        boolean holdingBlade,
        byte phaseOrdinal,
        float pressure,
        int guardElapsedTicks,
        int normalBlockHits,
        int counterWindowTicksRemaining,
        int vulnerableTicksRemaining,
        int guardCooldownTicks,
        byte primedGradeOrdinal,
        int chainBonusCount,
        long inputId,
        int settingsMask,
        int rankHoldTicksRemaining,
        boolean holdAutoGuard
) {

    public static IaijutsuSyncPacket inactive() {
        return new IaijutsuSyncPacket(
                false, false, (byte) 0, 0.0F,
                0, 0, 0, 0, 0, (byte) 0, 0, 0L,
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
        return new IaijutsuSyncPacket(
                equipped,
                holdingBlade,
                (byte) data.phase().ordinal(),
                (float) data.pressure(),
                data.guardElapsedTicks(),
                data.normalBlockHitsThisStance(),
                data.counterWindowTicksRemaining(),
                data.vulnerableTicksRemaining(),
                data.guardCooldownTicks(),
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
        buf.writeVarInt(packet.guardElapsedTicks);
        buf.writeVarInt(packet.normalBlockHits);
        buf.writeVarInt(packet.counterWindowTicksRemaining);
        buf.writeVarInt(packet.vulnerableTicksRemaining);
        buf.writeVarInt(packet.guardCooldownTicks);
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
                buf.readByte(),
                buf.readVarInt(),
                buf.readVarLong(),
                buf.readVarInt() & IaijutsuSettings.VALID_MASK,
                Math.max(0, buf.readVarInt()),
                (flags & 4) != 0
        );
    }
}
