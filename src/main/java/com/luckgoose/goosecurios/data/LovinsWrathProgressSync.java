package com.luckgoose.goosecurios.data;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.network.LovinsWrathProgressRequest;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.LovinsWrathSummaryPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Server-thread-only subscriptions; no progress is broadcast to nearby players. */
public final class LovinsWrathProgressSync {
    private static final Map<UUID, Subscription> VIEWS = new HashMap<>();
    /** 记录每个玩家最近一次全量下发的服务端 tick 与配置版本，限制高频 OPEN 刷包触发全量同步。 */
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
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        if (request.action() != LovinsWrathProgressRequest.OPEN
                && request.action() != LovinsWrathProgressRequest.KEEP_ALIVE) {
            return;
        }
        if (request.action() == LovinsWrathProgressRequest.KEEP_ALIVE) {
            if (current != null && current.request.viewId().equals(request.viewId())) {
                current.expires = server.getTickCount() + 200;
            } else if (current == null) {
                // Re-establish an expired subscription if the client screen is still open.
                VIEWS.put(player.getUUID(), new Subscription(request, server.getTickCount() + 200));
            }
        } else if (request.action() == LovinsWrathProgressRequest.OPEN) {
            // Coalesce repeated open requests: the next five-tick flush handles only the latest.
            VIEWS.put(player.getUUID(), new Subscription(request, server.getTickCount() + 200));
        }
    }

    public static void tick(MinecraftServer server) {
        tick(server, LovinsWrathProgressSync::send);
    }

    static void tick(MinecraftServer server, BiConsumer<ServerPlayer, LovinsWrathProgressPacket> sender) {
        if (VIEWS.isEmpty() || server.getTickCount() % 5 != 0) {
            return;
        }
        var iterator = VIEWS.entrySet().iterator();
        while (iterator.hasNext()) {
            var view = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(view.getKey());
            Subscription subscription = view.getValue();
            if (player == null || server.getTickCount() > subscription.expires) {
                iterator.remove();
                continue;
            }
            ItemStack stack = subscription.request.resolve(player);
            if (stack.isEmpty()) {
                sender.accept(player, LovinsWrathProgressPacket.unavailable(subscription.request.viewId()));
                iterator.remove();
                continue;
            }
            LovinsWrathSavedData data = LovinsWrathSavedData.get(server);
            UUID playerId = player.getUUID();
            data.ensurePlayer(playerId);
            String revision = LovinsWrathConfig.revision();
            boolean full = !revision.equals(subscription.configRevision);
            long version = data.version(playerId);
            if (!full && subscription.version == version) {
                continue;
            }
            if (full && subscription.version < 0) {
                FullSyncStamp lastFull = LAST_FULL_SYNC.get(playerId);
                if (lastFull != null && revision.equals(lastFull.configRevision())
                        && server.getTickCount() - lastFull.tick() < MIN_FULL_SYNC_INTERVAL_TICKS) {
                    continue;
                }
            }
            var progress = data.snapshot(playerId, subscription.version, full);
            for (var packet : LovinsWrathProgressPacket.split(subscription.request.viewId(),
                    subscription.version, version, revision, full, data.wrath(playerId),
                    data.completed(playerId), progress)) {
                sender.accept(player, packet);
            }
            if (full) {
                LAST_FULL_SYNC.put(playerId, new FullSyncStamp(server.getTickCount(), revision));
            }
            subscription.version = version;
            subscription.configRevision = revision;
        }
    }

    private static void send(ServerPlayer player, LovinsWrathProgressPacket packet) {
        ModNetwork.sendToPlayer(player, packet);
    }

    public static void sendSummary(ServerPlayer player) {
        if (!ModNetwork.isRealClientPlayer(player) || player.server == null) {
            return;
        }
        LovinsWrathSavedData data = LovinsWrathSavedData.get(player.server);
        data.ensurePlayer(player.getUUID());
        ModNetwork.sendToPlayer(player,
                new LovinsWrathSummaryPacket(data.wrath(player.getUUID()), data.completed(player.getUUID())));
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
        private int expires;
        private long version = -1;
        private String configRevision = "";

        private Subscription(LovinsWrathProgressRequest request, int expires) {
            this.request = request;
            this.expires = expires;
        }
    }
}
