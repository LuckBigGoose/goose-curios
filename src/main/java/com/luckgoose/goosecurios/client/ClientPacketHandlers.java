package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * 客户端数据包处理器
 *
 * @author luckgoose
 */
public final class ClientPacketHandlers {

    private ClientPacketHandlers() {
    }

    public static void handleShortStatusMessage(Component message, int durationTicks) {
        ShortStatusMessageClient.show(message, durationTicks);
    }

    public static void handleLovinsWrathConfig(String json) {
        com.luckgoose.goosecurios.config.LovinsWrathConfig.acceptServerConfig(json);
    }

    public static void handleLovinsWrathSummary(int wrath, int completed) {
        LovinsWrathClientState.update(wrath, completed);
    }

    public static void handleLovinsWrathProgress(com.luckgoose.goosecurios.network.LovinsWrathProgressPacket packet) {
        if (Minecraft.getInstance().screen instanceof LovinsWrathScreen screen) {
            screen.acceptProgress(packet);
        }
    }

    public static void handleNineCalamitiesCastBonus(long until, List<String> types, long version) {
        if (Minecraft.getInstance().player != null) {
            int prevLayers = NineCalamitiesEventHandler.getCastBonusLayerCount(Minecraft.getInstance().player);
            NineCalamitiesEventHandler.syncCastBonus(Minecraft.getInstance().player, until, types, version);
            int curLayers = NineCalamitiesEventHandler.getCastBonusLayerCount(Minecraft.getInstance().player);
            NineCalamitiesClientDisplay.notifyLocalResonanceUpdated(prevLayers, curLayers);
        }
    }

    public static void handleNineCalamitiesFloatingWands(com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket packet) {
        NineCalamitiesFloatingWandRenderer.acceptSync(packet);
    }

    public static void handleBondWill(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks, boolean timeStopActive, float timeStopCountdownProgress, CompoundTag settings) {
        BondWillClientDisplay.set(progress, bonus, maxBonus, active, equipped, cooldownTicks, timeStopActive, timeStopCountdownProgress, settings);
    }

    public static void handleBondWill(float progress, float bonus, float maxBonus, boolean active, boolean equipped, int cooldownTicks, boolean timeStopActive, float timeStopCountdownProgress, int settingsMask) {
        BondWillClientDisplay.set(progress, bonus, maxBonus, active, equipped, cooldownTicks, timeStopActive, timeStopCountdownProgress, settingsMask);
    }

    public static void handleBondWillImpact(int entityId, int shooterEntityId, float progress) {
        BondWillImpactEffects.play(entityId, shooterEntityId, progress);
    }

    public static void handleBondWillFreeze(int entityId, UUID entityUuid, boolean frozen, double x, double y, double z, float xRot, float yRot) {
        ClientBondWillFreezeState.sync(entityId, entityUuid, frozen, x, y, z, xRot, yRot);
    }

    public static void handleBondWillCloak(int entityId, boolean cloaked) {
        BondWillCloakRenderState.setSyncedCloak(entityId, cloaked);
    }

    public static void handleIaijutsuSync(com.luckgoose.goosecurios.network.IaijutsuSyncPacket packet) {
        IaijutsuClientDisplay.acceptSync(packet);
    }

    public static void handleIaijutsuFx(com.luckgoose.goosecurios.network.IaijutsuFxPacket packet) {
        IaijutsuVfxRenderer.acceptFx(packet);
    }

    public static void handleBookburnerSync(com.luckgoose.goosecurios.network.BookburnerSyncPacket packet) {
        BookburnerClientDisplay.acceptSync(packet);
    }

    public static void handleBookburnerFx(com.luckgoose.goosecurios.network.BookburnerFxPacket packet) {
        BookburnerClientDisplay.acceptFx(packet);
    }

    public static void handleUndertakerSync(com.luckgoose.goosecurios.network.UndertakerSyncPacket packet) {
        // 葬仪师的提灯暂未完成，功能代码先注释停用
        // UndertakerClientDisplay.acceptSync(packet);
    }

    public static void handleUndertakerFx(com.luckgoose.goosecurios.network.UndertakerFxPacket packet) {
        // 葬仪师的提灯暂未完成，功能代码先注释停用
        // UndertakerClientDisplay.acceptFx(packet);
    }

    public static void handleReceiverSync(com.luckgoose.goosecurios.network.ReceiverSyncPacket packet) {
        // 枪巫的机匣暂未完成，功能代码先注释停用
        // GunWitchsReceiverClientDisplay.acceptSync(packet);
    }

    public static void handleReceiverFx(com.luckgoose.goosecurios.network.ReceiverFxPacket packet) {
        // 枪巫的机匣暂未完成，功能代码先注释停用
        // GunWitchsReceiverClientDisplay.acceptFx(packet);
    }

    public static void handlePlaybookSync(com.luckgoose.goosecurios.network.PlaybookSyncPacket packet) {
        PlaybookClientDisplay.acceptSync(packet);
    }

    public static void handlePlaybookFx(com.luckgoose.goosecurios.network.PlaybookFxPacket packet) {
        PlaybookClientDisplay.acceptFx(packet);
    }

    public static void handlePlaybookMaskSync(com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket packet) {
        PlaybookMaskTransformClient.acceptSync(packet);
    }

    public static void handleCurioConfigSync(com.luckgoose.goosecurios.network.CurioConfigSyncPacket packet) {
        com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.setClientParams(packet.iaijutsuParams());
        com.luckgoose.goosecurios.compat.playbook.PlaybookState.setClientParams(packet.playbookParams());
        com.luckgoose.goosecurios.config.NineCalamitiesConfig.setClientSyncedParams(packet.nineCalamitiesParams());
        com.luckgoose.goosecurios.config.BondWillConfig.setClientSyncedParams(packet.bondWillParams());
        com.luckgoose.goosecurios.config.CyberPsychosisConfig.setClientSyncedParams(packet.cyberPsychosisParams());
    }
}
