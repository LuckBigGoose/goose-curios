package com.luckgoose.goosecurios.network;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 玩家发包连接守卫（独立于 {@link ModNetwork#CHANNEL} 静态初始化，便于单元测试与零开销短路假人）。
 *
 * <p>Forge 1.20.1 的 {@code PacketDistributor.PLAYER} 会直接调用 {@code player.connection.connection.send(packet)}，
 * 绕过 {@code FakePlayerNetHandler.send} 的空实现并持续向静态 {@code DUMMY_CONNECTION.queue} 堆积数据包；
 * 自定义无连接假人更会直接抛出 NPE。此处统一拦截假人与未连接/已断线玩家。
 */
public final class PlayerNetworkGuard {

    private PlayerNetworkGuard() {
    }

    public static boolean isRealClientPlayer(@Nullable ServerPlayer player) {
        return player != null
                && !(player instanceof FakePlayer)
                && player.connection != null
                && player.connection.connection != null;
    }

    public static void sendToPlayer(@Nullable ServerPlayer player, @Nullable Object packet) {
        if (packet == null || !isRealClientPlayer(player)) {
            return;
        }
        ModNetwork.sendToRealPlayer(player, packet);
    }
}
