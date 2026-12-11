package com.luckgoose.goosecurios.data;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.network.LovinsWrathProgressRequest;
import com.luckgoose.goosecurios.network.LovinsWrathSummaryPacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** 仅服务端主线程调用的界面进度订阅：打开时按版本变化推送单包完整快照。 */
public final class LovinsWrathProgressSync {
    private static final Map<UUID, Subscription> VIEWS = new HashMap<>();
    private static final Map<UUID, FullSyncStamp> LAST_FULL_SYNC = new HashMap<>();
    private static final int MIN_FULL_SYNC_INTERVAL_TICKS = 20;

    private record FullSyncStamp(int tick, String configRevision) {}

    private LovinsWrathProgressSync() {
    }

    public static void handle(ServerPlayer player, LovinsWrathProgressRequest request) {
        Subscription current = VIEWS.get(player.getUUID());
        if (request.action() == LovinsWrathProgressRequest.CLOSE) {
            if (current != null && current.request.viewId().equals(request.viewId())) {
                VIEWS.remove(player.getUUID());
            }
            return;
        }
        if (request.action() == LovinsWrathProgressRequest.OPEN && player.getServer() != null) {
            VIEWS.put(player.getUUID(), new Subscription(request));
        }
    }

    public static void tick(MinecraftServer server) {
        tick(server, ModNetwork::sendToPlayer);
    }

    static void tick(MinecraftServer server, BiConsumer<ServerPlayer, LovinsWrathProgressPacket> sender) {
        if (VIEWS.isEmpty() || server.getTickCount() % 5 != 0) {
            return;
        }
        var iterator = VIEWS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Subscription sub = entry.getValue();
            if (player == null) {
                iterator.remove();
                continue;
            }
            ItemStack stack = sub.request.resolve(player);
            if (stack.isEmpty()) {
                sender.accept(player, LovinsWrathProgressPacket.unavailable(sub.request.viewId()));
                iterator.remove();
                continue;
            }
            LovinsWrathSavedData data = LovinsWrathSavedData.get(server);
            UUID playerId = player.getUUID();
            long version = data.ensuredVersion(playerId);
            String revision = LovinsWrathConfig.revision();
            boolean revisionChanged = !revision.equals(sub.configRevision);
            if (!revisionChanged && sub.version == version) {
                continue;
            }
            if (sub.version < 0L) {
                FullSyncStamp last = LAST_FULL_SYNC.get(playerId);
                if (last != null && revision.equals(last.configRevision())
                        && server.getTickCount() - last.tick() < MIN_FULL_SYNC_INTERVAL_TICKS) {
                    continue;
                }
            }
            LovinsWrathSavedData.ViewSyncData syncData = data.buildSyncSnapshot(playerId);
            sender.accept(player, new LovinsWrathProgressPacket(
                    sub.request.viewId(), syncData.version(), revision,
                    syncData.wrath(), syncData.completed(), syncData.snapshot()));
            if (sub.version < 0L || revisionChanged) {
                LAST_FULL_SYNC.put(playerId, new FullSyncStamp(server.getTickCount(), revision));
            }
            sub.version = syncData.version();
            sub.configRevision = revision;
        }
    }

    public static void sendSummary(ServerPlayer player) {
        if (!ModNetwork.isRealClientPlayer(player) || player.server == null) {
            return;
        }
        int[] summary = LovinsWrathSavedData.get(player.server).peekSummary(player.getUUID());
        ModNetwork.sendToPlayer(player, new LovinsWrathSummaryPacket(summary[0], summary[1]));
    }

    public static void remove(UUID player) {
        VIEWS.remove(player);
        LAST_FULL_SYNC.remove(player);
    }

    public static void clear() {
        VIEWS.clear();
        LAST_FULL_SYNC.clear();
    }

    private static final class Subscription {
        private final LovinsWrathProgressRequest request;
        private long version = -1L;
        private String configRevision = "";

        private Subscription(LovinsWrathProgressRequest request) {
            this.request = request;
        }
    }
}
