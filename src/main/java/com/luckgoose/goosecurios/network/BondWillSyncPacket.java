package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record BondWillSyncPacket(
        float progress,
        float bonus,
        float maxBonus,
        boolean active,
        boolean equipped,
        int cooldownTicks,
        boolean timeStopActive,
        float timeStopCountdownProgress,
        int settingsMask
) {
    private static final int FLAG_ACTIVE = 1 << 0;
    private static final int FLAG_EQUIPPED = 1 << 1;
    private static final int FLAG_TIME_STOP = 1 << 2;
    private static final int SETTINGS_SHIFT = 3;

    public BondWillSyncPacket {
        timeStopCountdownProgress = timeStopActive ? timeStopCountdownProgress : 0.0F;
        settingsMask = settingsMask & BondWillSettings.VALID_MASK;
    }

    public static void encode(BondWillSyncPacket msg, FriendlyByteBuf buf) {
        int packedFlags = (msg.active ? FLAG_ACTIVE : 0)
                | (msg.equipped ? FLAG_EQUIPPED : 0)
                | (msg.timeStopActive ? FLAG_TIME_STOP : 0)
                | ((msg.settingsMask & BondWillSettings.VALID_MASK) << SETTINGS_SHIFT);
        buf.writeByte(packedFlags);
        buf.writeFloat(msg.progress);
        buf.writeFloat(msg.bonus);
        buf.writeFloat(msg.maxBonus);
        buf.writeVarInt(msg.cooldownTicks);
        if (msg.timeStopActive) {
            buf.writeFloat(msg.timeStopCountdownProgress);
        }
    }

    public static BondWillSyncPacket decode(FriendlyByteBuf buf) {
        int packedFlags = buf.readUnsignedByte();
        boolean active = (packedFlags & FLAG_ACTIVE) != 0;
        boolean equipped = (packedFlags & FLAG_EQUIPPED) != 0;
        boolean timeStopActive = (packedFlags & FLAG_TIME_STOP) != 0;
        int settingsMask = (packedFlags >>> SETTINGS_SHIFT) & BondWillSettings.VALID_MASK;
        float progress = buf.readFloat();
        float bonus = buf.readFloat();
        float maxBonus = buf.readFloat();
        int cooldownTicks = buf.readVarInt();
        float timeStopCountdownProgress = timeStopActive ? buf.readFloat() : 0.0F;
        return new BondWillSyncPacket(progress, bonus, maxBonus, active, equipped, cooldownTicks,
                timeStopActive, timeStopCountdownProgress, settingsMask);
    }

    public static void handle(BondWillSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlers.handleBondWill(
                        msg.progress, msg.bonus, msg.maxBonus, msg.active, msg.equipped,
                        msg.cooldownTicks, msg.timeStopActive, msg.timeStopCountdownProgress, msg.settingsMask
                )));
        ctx.get().setPacketHandled(true);
    }
}
