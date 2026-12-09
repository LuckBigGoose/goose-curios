package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 邦德的意志状态同步网络包（协议 v31：3 个状态位 + 5 个设置位打包为单字节，零 CompoundTag 分配）。
 *
 * @author luckgoose
 */
public class BondWillSyncPacket {

    private static final int FLAG_ACTIVE = 1 << 0;
    private static final int FLAG_EQUIPPED = 1 << 1;
    private static final int FLAG_TIME_STOP = 1 << 2;
    private static final int SETTINGS_SHIFT = 3;

    /** 蓄力进度：0.0（未蓄力）到1.0（满蓄力） */
    private final float progress;

    /** 当前伤害加成百分比（例如0.5表示50%加成） */
    private final float bonus;

    /** 最大伤害加成百分比 */
    private final float maxBonus;

    /** 是否处于隐身状态 */
    private final boolean active;

    /** 是否装备邦德的意志 */
    private final boolean equipped;

    /** 冷却剩余时间（游戏刻） */
    private final int cooldownTicks;

    /** 时停是否激活 */
    private final boolean timeStopActive;

    /** 时停倒计时进度：0.0（刚开始）到1.0（即将结束） */
    private final float timeStopCountdownProgress;

    /** 客户端显示设置 5-bit 位掩码 */
    private final int settingsMask;

    public BondWillSyncPacket(float progress, float bonus, float maxBonus, boolean active) {
        this(progress, bonus, maxBonus, active, active, 0);
    }

    public BondWillSyncPacket(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks) {
        this(progress, bonus, maxBonus, active, equipped, cooldownTicks, false, 0.0F, BondWillSettings.DEFAULT_MASK);
    }

    public BondWillSyncPacket(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks, boolean timeStopActive, float timeStopCountdownProgress) {
        this(progress, bonus, maxBonus, active, equipped, cooldownTicks, timeStopActive, timeStopCountdownProgress, BondWillSettings.DEFAULT_MASK);
    }

    public BondWillSyncPacket(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks, boolean timeStopActive, float timeStopCountdownProgress, CompoundTag settings) {
        this(progress, bonus, maxBonus, active, equipped, cooldownTicks, timeStopActive, timeStopCountdownProgress,
                BondWillSettings.maskOf(settings));
    }

    public BondWillSyncPacket(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks, boolean timeStopActive, float timeStopCountdownProgress, int settingsMask) {
        this.progress = progress;
        this.bonus = bonus;
        this.maxBonus = maxBonus;
        this.active = active;
        this.equipped = equipped;
        this.cooldownTicks = cooldownTicks;
        this.timeStopActive = timeStopActive;
        this.timeStopCountdownProgress = timeStopActive ? timeStopCountdownProgress : 0.0F;
        this.settingsMask = settingsMask & BondWillSettings.VALID_MASK;
    }

    public float progress() { return progress; }
    public float bonus() { return bonus; }
    public float maxBonus() { return maxBonus; }
    public boolean active() { return active; }
    public boolean equipped() { return equipped; }
    public int cooldownTicks() { return cooldownTicks; }
    public boolean timeStopActive() { return timeStopActive; }
    public float timeStopCountdownProgress() { return timeStopCountdownProgress; }
    public int settingsMask() { return settingsMask; }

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
