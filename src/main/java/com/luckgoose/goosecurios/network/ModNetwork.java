package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.GooseCuriosMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * 网络通道管理器
 *
 * @author luckgoose
 */
public class ModNetwork {

    private static final String PROTOCOL_VERSION = "30";
    private static final Logger LOGGER = LoggerFactory.getLogger(ModNetwork.class);

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GooseCuriosMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    public static void register() {
        int id = 0;
        try {
            CHANNEL.registerMessage(id++, ShortStatusMessagePacket.class,
                    ShortStatusMessagePacket::encode,
                    ShortStatusMessagePacket::decode,
                    ShortStatusMessagePacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, NineCalamitiesCastBonusSyncPacket.class,
                    NineCalamitiesCastBonusSyncPacket::encode,
                    NineCalamitiesCastBonusSyncPacket::decode,
                    NineCalamitiesCastBonusSyncPacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BondWillSyncPacket.class,
                    BondWillSyncPacket::encode,
                    BondWillSyncPacket::decode,
                    BondWillSyncPacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BondWillFreezeSyncPacket.class,
                    BondWillFreezeSyncPacket::encode,
                    BondWillFreezeSyncPacket::decode,
                    BondWillFreezeSyncPacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BondWillImpactPacket.class,
                    BondWillImpactPacket::encode,
                    BondWillImpactPacket::decode,
                    BondWillImpactPacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BondWillSettingsUpdatePacket.class,
                    BondWillSettingsUpdatePacket::encode,
                    BondWillSettingsUpdatePacket::decode,
                    BondWillSettingsUpdatePacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, LovinsWrathConfigPacket.class,
                    LovinsWrathConfigPacket::encode,
                    LovinsWrathConfigPacket::decode,
                    LovinsWrathConfigPacket::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, LovinsWrathProgressRequest.class,
                    LovinsWrathProgressRequest::encode, LovinsWrathProgressRequest::decode,
                    LovinsWrathProgressRequest::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, LovinsWrathProgressPacket.class,
                    LovinsWrathProgressPacket::encode, LovinsWrathProgressPacket::decode,
                    LovinsWrathProgressPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, LovinsWrathSummaryPacket.class,
                    LovinsWrathSummaryPacket::encode, LovinsWrathSummaryPacket::decode,
                    LovinsWrathSummaryPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, IaijutsuSyncPacket.class,
                    IaijutsuSyncPacket::encode, IaijutsuSyncPacket::decode,
                    IaijutsuSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, IaijutsuGuardInputPacket.class,
                    IaijutsuGuardInputPacket::encode, IaijutsuGuardInputPacket::decode,
                    IaijutsuGuardInputPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, IaijutsuFxPacket.class,
                    IaijutsuFxPacket::encode, IaijutsuFxPacket::decode,
                    IaijutsuFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, IaijutsuSettingsUpdatePacket.class,
                    IaijutsuSettingsUpdatePacket::encode, IaijutsuSettingsUpdatePacket::decode,
                    IaijutsuSettingsUpdatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, BookburnerSyncPacket.class,
                    BookburnerSyncPacket::encode, BookburnerSyncPacket::decode,
                    BookburnerSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BookburnerFxPacket.class,
                    BookburnerFxPacket::encode, BookburnerFxPacket::decode,
                    BookburnerFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, UndertakerSyncPacket.class,
                    UndertakerSyncPacket::encode, UndertakerSyncPacket::decode,
                    UndertakerSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, UndertakerFxPacket.class,
                    UndertakerFxPacket::encode, UndertakerFxPacket::decode,
                    UndertakerFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, UndertakerSweepPacket.class,
                    UndertakerSweepPacket::encode, UndertakerSweepPacket::decode,
                    UndertakerSweepPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, ReceiverSyncPacket.class,
                    ReceiverSyncPacket::encode, ReceiverSyncPacket::decode,
                    ReceiverSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, ReceiverFxPacket.class,
                    ReceiverFxPacket::encode, ReceiverFxPacket::decode,
                    ReceiverFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, PlaybookSyncPacket.class,
                    PlaybookSyncPacket::encode, PlaybookSyncPacket::decode,
                    PlaybookSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, PlaybookFxPacket.class,
                    PlaybookFxPacket::encode, PlaybookFxPacket::decode,
                    PlaybookFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, CurioConfigSyncPacket.class,
                    CurioConfigSyncPacket::encode, CurioConfigSyncPacket::decode,
                    CurioConfigSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, BondWillCloakSyncPacket.class,
                    BondWillCloakSyncPacket::encode, BondWillCloakSyncPacket::decode,
                    BondWillCloakSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, PlaybookMaskSyncPacket.class,
                    PlaybookMaskSyncPacket::encode, PlaybookMaskSyncPacket::decode,
                    PlaybookMaskSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(id++, PlaybookSettingsUpdatePacket.class,
                    PlaybookSettingsUpdatePacket::encode, PlaybookSettingsUpdatePacket::decode,
                    PlaybookSettingsUpdatePacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
            CHANNEL.registerMessage(id++, NineCalamitiesFloatingWandsSyncPacket.class,
                    NineCalamitiesFloatingWandsSyncPacket::encode, NineCalamitiesFloatingWandsSyncPacket::decode,
                    NineCalamitiesFloatingWandsSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            LOGGER.info("Successfully registered {} network packets", id);
        } catch (Exception e) {
            LOGGER.error("Failed to register network packets", e);
            throw new RuntimeException("Network packet registration failed", e);
        }
    }

    public static boolean isRealClientPlayer(@Nullable ServerPlayer player) {
        return PlayerNetworkGuard.isRealClientPlayer(player);
    }

    public static void sendToPlayer(@Nullable ServerPlayer player, Object packet) {
        if (packet == null || !PlayerNetworkGuard.isRealClientPlayer(player)) {
            return;
        }
        sendToRealPlayer(player, packet);
    }

    static void sendToRealPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
