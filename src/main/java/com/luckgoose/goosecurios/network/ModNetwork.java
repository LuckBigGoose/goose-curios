package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.data.LovinsWrathProgressSync;
import com.luckgoose.goosecurios.skyblockintro.SkyblockIntroServerHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** 网络通道管理器。 */
public class ModNetwork {

    private static final String PROTOCOL_VERSION = "37";
    private static final Logger LOGGER = LoggerFactory.getLogger(ModNetwork.class);

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GooseCuriosMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int nextId = 0;

    private static <T> void s2c(Class<T> type,
                                BiConsumer<T, FriendlyByteBuf> encode,
                                Function<FriendlyByteBuf, T> decode,
                                Supplier<Consumer<T>> clientHandler) {
        CHANNEL.registerMessage(nextId++, type, encode, decode, (msg, ctxSup) -> {
            NetworkEvent.Context ctx = ctxSup.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> clientHandler.get().accept(msg)));
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static <T> void c2s(Class<T> type,
                                BiConsumer<T, FriendlyByteBuf> encode,
                                Function<FriendlyByteBuf, T> decode,
                                BiConsumer<T, ServerPlayer> serverHandler) {
        CHANNEL.registerMessage(nextId++, type, encode, decode, (msg, ctxSup) -> {
            NetworkEvent.Context ctx = ctxSup.get();
            ctx.enqueueWork(() -> {
                ServerPlayer sender = ctx.getSender();
                if (sender != null) {
                    serverHandler.accept(msg, sender);
                }
            });
            ctx.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void register() {
        nextId = 0;
        try {
            s2c(ShortStatusMessagePacket.class, ShortStatusMessagePacket::encode, ShortStatusMessagePacket::decode,
                    () -> m -> ClientPacketHandlers.handleShortStatusMessage(m.message(), m.durationTicks()));
            s2c(NineCalamitiesCastBonusSyncPacket.class, NineCalamitiesCastBonusSyncPacket::encode, NineCalamitiesCastBonusSyncPacket::decode,
                    () -> m -> ClientPacketHandlers.handleNineCalamitiesCastBonus(m.until(), m.typeMask()));
            s2c(BondWillSyncPacket.class, BondWillSyncPacket::encode, BondWillSyncPacket::decode,
                    () -> m -> ClientPacketHandlers.handleBondWill(m.progress(), m.bonus(), m.maxBonus(),
                            m.active(), m.equipped(), m.cooldownTicks(), m.timeStopActive(), m.timeStopCountdownProgress(), m.settingsMask()));
            s2c(BondWillFreezeSyncPacket.class, BondWillFreezeSyncPacket::encode, BondWillFreezeSyncPacket::decode,
                    () -> m -> ClientPacketHandlers.handleBondWillFreeze(m.entityId(), m.entityUuid(), m.frozen(),
                            m.x(), m.y(), m.z(), m.xRot(), m.yRot()));
            s2c(BondWillImpactPacket.class, BondWillImpactPacket::encode, BondWillImpactPacket::decode,
                    () -> m -> ClientPacketHandlers.handleBondWillImpact(m.entityId(), m.shooterEntityId(), m.progress()));
            c2s(CurioSettingsUpdatePacket.class, CurioSettingsUpdatePacket::encode, CurioSettingsUpdatePacket::decode,
                    CurioSettingsUpdatePacket::handleOnServer);
            s2c(LovinsWrathConfigPacket.class, LovinsWrathConfigPacket::encode, LovinsWrathConfigPacket::decode,
                    () -> m -> ClientPacketHandlers.handleLovinsWrathConfig(m.json()));
            c2s(LovinsWrathProgressRequest.class, LovinsWrathProgressRequest::encode, LovinsWrathProgressRequest::decode,
                    (m, p) -> LovinsWrathProgressSync.handle(p, m));
            s2c(LovinsWrathProgressPacket.class, LovinsWrathProgressPacket::encode, LovinsWrathProgressPacket::decode,
                    () -> ClientPacketHandlers::handleLovinsWrathProgress);
            s2c(LovinsWrathSummaryPacket.class, LovinsWrathSummaryPacket::encode, LovinsWrathSummaryPacket::decode,
                    () -> m -> ClientPacketHandlers.handleLovinsWrathSummary(m.wrath(), m.completed()));
            s2c(IaijutsuSyncPacket.class, IaijutsuSyncPacket::encode, IaijutsuSyncPacket::decode,
                    () -> ClientPacketHandlers::handleIaijutsuSync);
            c2s(IaijutsuGuardInputPacket.class, IaijutsuGuardInputPacket::encode, IaijutsuGuardInputPacket::decode,
                    (m, p) -> IaijutsuEventHandler.handleGuardInput(p, m.action(), m.inputId()));
            s2c(IaijutsuFxPacket.class, IaijutsuFxPacket::encode, IaijutsuFxPacket::decode,
                    () -> ClientPacketHandlers::handleIaijutsuFx);
            s2c(BookburnerSyncPacket.class, BookburnerSyncPacket::encode, BookburnerSyncPacket::decode,
                    () -> ClientPacketHandlers::handleBookburnerSync);
            s2c(BookburnerFxPacket.class, BookburnerFxPacket::encode, BookburnerFxPacket::decode,
                    () -> ClientPacketHandlers::handleBookburnerFx);
            s2c(PlaybookSyncPacket.class, PlaybookSyncPacket::encode, PlaybookSyncPacket::decode,
                    () -> ClientPacketHandlers::handlePlaybookSync);
            s2c(PlaybookFxPacket.class, PlaybookFxPacket::encode, PlaybookFxPacket::decode,
                    () -> ClientPacketHandlers::handlePlaybookFx);
            s2c(CurioConfigSyncPacket.class, CurioConfigSyncPacket::encode, CurioConfigSyncPacket::decode,
                    () -> ClientPacketHandlers::handleCurioConfigSync);
            s2c(BondWillCloakSyncPacket.class, BondWillCloakSyncPacket::encode, BondWillCloakSyncPacket::decode,
                    () -> m -> ClientPacketHandlers.handleBondWillCloak(m.entityId(), m.cloaked()));
            s2c(PlaybookMaskSyncPacket.class, PlaybookMaskSyncPacket::encode, PlaybookMaskSyncPacket::decode,
                    () -> ClientPacketHandlers::handlePlaybookMaskSync);
            s2c(NineCalamitiesFloatingWandsSyncPacket.class, NineCalamitiesFloatingWandsSyncPacket::encode, NineCalamitiesFloatingWandsSyncPacket::decode,
                    () -> ClientPacketHandlers::handleNineCalamitiesFloatingWands);
            s2c(SkyblockIntroStartPacket.class, SkyblockIntroStartPacket::encode, SkyblockIntroStartPacket::decode,
                    () -> ClientPacketHandlers::handleSkyblockIntroStart);
            c2s(SkyblockIntroFinishedPacket.class, SkyblockIntroFinishedPacket::encode, SkyblockIntroFinishedPacket::decode,
                    SkyblockIntroServerHandler::handleClientFinished);
            LOGGER.info("Successfully registered {} network packets", nextId);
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
