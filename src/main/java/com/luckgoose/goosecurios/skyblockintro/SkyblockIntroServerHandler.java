package com.luckgoose.goosecurios.skyblockintro;

import com.luckgoose.goosecurios.command.SkyblockIntroCommands;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.SkyblockIntroFinishedPacket;
import com.luckgoose.goosecurios.network.SkyblockIntroStartPacket;
import de.melanx.skyblockbuilder.util.WorldUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * CY3 空岛首次入场动画服务端调度器：
 * <ul>
 *   <li>直接通过 {@link WorldUtil#isSkyblock(net.minecraft.world.level.Level)} 识别空岛世界类型；</li>
 *   <li>在 {@link PlayerEvent.PlayerLoggedInEvent} 延迟 {@value #TRIGGER_DELAY_TICKS} tick 再抓取玩家坐标，
 *       避开 {@code SkyblockBuilder} 在 {@code EventPriority.LOWEST} 中的出生岛传送竞争；</li>
 *   <li>播片期间锚定玩家并阻断伤害与怪物索敌，附带超时自愈与登出/死亡/切维/关服全路径清理。</li>
 * </ul>
 */
public final class SkyblockIntroServerHandler {

    public static final String NBT_SEEN_KEY = "goose_curios_skyblock_intro_seen";
    static final int TRIGGER_DELAY_TICKS = 2;
    static final int MAX_SESSION_TICKS = 40 * 20;

    private static final class PendingTrigger {
        int remainingTicks;

        PendingTrigger(int remainingTicks) {
            this.remainingTicks = remainingTicks;
        }
    }

    private record ActiveSession(
            int sessionId,
            double anchorX,
            double anchorY,
            double anchorZ,
            float anchorYaw,
            float anchorPitch,
            long expireTick
    ) {}

    private static final Map<UUID, PendingTrigger> PENDING_TRIGGERS = new HashMap<>();
    private static final Map<UUID, ActiveSession> ACTIVE_SESSIONS = new HashMap<>();
    private static final List<UUID> SCRATCH_UUIDS = new ArrayList<>();
    private static int nextSessionId = 1;
    private static long serverTickCounter = 0L;

    public static boolean hasSeenIntro(Player player) {
        if (player == null) {
            return false;
        }
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return persisted.getBoolean(NBT_SEEN_KEY);
    }

    public static void setSeenIntro(Player player, boolean seen) {
        if (player == null) {
            return;
        }
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(NBT_SEEN_KEY, seen);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    public static boolean isPlayerInIntro(UUID uuid) {
        return uuid != null && (ACTIVE_SESSIONS.containsKey(uuid) || PENDING_TRIGGERS.containsKey(uuid));
    }

    public static boolean triggerReplay(ServerPlayer player) {
        if (player == null || !ModNetwork.isRealClientPlayer(player)) {
            return false;
        }
        PENDING_TRIGGERS.remove(player.getUUID());
        startSession(player, true);
        return true;
    }

    public static void resetSeen(ServerPlayer player) {
        if (player != null) {
            setSeenIntro(player, false);
        }
    }

    public static void handleClientFinished(SkyblockIntroFinishedPacket packet, ServerPlayer player) {
        if (player == null || packet == null) {
            return;
        }
        ActiveSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null || session.sessionId() != packet.sessionId()) {
            return;
        }
        ACTIVE_SESSIONS.remove(player.getUUID());
        releasePlayerCleanly(player, session);
    }

    static void clearAllState() {
        PENDING_TRIGGERS.clear();
        ACTIVE_SESSIONS.clear();
        SCRATCH_UUIDS.clear();
        serverTickCounter = 0L;
    }

    private static void startSession(ServerPlayer player, boolean replay) {
        UUID uuid = player.getUUID();
        int sessionId = nextSessionId++;
        if (nextSessionId <= 0) {
            nextSessionId = 1;
        }
        double ax = player.getX();
        double ay = player.getY();
        double az = player.getZ();
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        ActiveSession session = new ActiveSession(
                sessionId, ax, ay, az, yaw, pitch, serverTickCounter + MAX_SESSION_TICKS);
        ACTIVE_SESSIONS.put(uuid, session);
        player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        player.fallDistance = 0.0F;
        ModNetwork.sendToPlayer(player, new SkyblockIntroStartPacket(sessionId, ax, ay, az, yaw, pitch, replay));
    }

    private static void releasePlayerCleanly(ServerPlayer player, ActiveSession session) {
        player.fallDistance = 0.0F;
        player.setDeltaMovement(0.0D, 0.0D, 0.0D);
        double dx = player.getX() - session.anchorX();
        double dy = player.getY() - session.anchorY();
        double dz = player.getZ() - session.anchorZ();
        if (dx * dx + dy * dy + dz * dz > 0.0625D) {
            player.connection.teleport(session.anchorX(), session.anchorY(), session.anchorZ(),
                    session.anchorYaw(), session.anchorPitch());
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        SkyblockIntroCommands.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) {
            return;
        }
        if (!ModNetwork.isRealClientPlayer(sp)) {
            return;
        }
        if (!WorldUtil.isSkyblock(sp.serverLevel())) {
            return;
        }
        if (hasSeenIntro(sp)) {
            return;
        }
        // 推迟 2 tick 再启动，确保 SkyblockBuilder 在 EventPriority.LOWEST 完成出生岛传送与朝向落位
        PENDING_TRIGGERS.put(sp.getUUID(), new PendingTrigger(TRIGGER_DELAY_TICKS));
    }

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        if (hasSeenIntro(event.getOriginal())) {
            setSeenIntro(event.getEntity(), true);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PENDING_TRIGGERS.remove(uuid);
        ACTIVE_SESSIONS.remove(uuid);
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID uuid = event.getEntity().getUUID();
        PENDING_TRIGGERS.remove(uuid);
        ACTIVE_SESSIONS.remove(uuid);
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            UUID uuid = sp.getUUID();
            PENDING_TRIGGERS.remove(uuid);
            ACTIVE_SESSIONS.remove(uuid);
        }
    }

    @SubscribeEvent
    public void onLivingAttack(LivingAttackEvent event) {
        if (!ACTIVE_SESSIONS.isEmpty() || !PENDING_TRIGGERS.isEmpty()) {
            if (event.getEntity() instanceof ServerPlayer sp && isPlayerInIntro(sp.getUUID())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onLivingHurt(LivingHurtEvent event) {
        if (!ACTIVE_SESSIONS.isEmpty() || !PENDING_TRIGGERS.isEmpty()) {
            if (event.getEntity() instanceof ServerPlayer sp && isPlayerInIntro(sp.getUUID())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (!ACTIVE_SESSIONS.isEmpty() || !PENDING_TRIGGERS.isEmpty()) {
            LivingEntity newTarget = event.getNewTarget();
            if (newTarget instanceof ServerPlayer sp && isPlayerInIntro(sp.getUUID())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        serverTickCounter++;
        if (PENDING_TRIGGERS.isEmpty() && ACTIVE_SESSIONS.isEmpty()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            clearAllState();
            return;
        }

        // 1. 推进延迟触发队列
        if (!PENDING_TRIGGERS.isEmpty()) {
            try {
                Iterator<Map.Entry<UUID, PendingTrigger>> it = PENDING_TRIGGERS.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, PendingTrigger> entry = it.next();
                    PendingTrigger pending = entry.getValue();
                    if (--pending.remainingTicks <= 0) {
                        SCRATCH_UUIDS.add(entry.getKey());
                        it.remove();
                    }
                }
                for (int i = 0; i < SCRATCH_UUIDS.size(); i++) {
                    ServerPlayer sp = server.getPlayerList().getPlayer(SCRATCH_UUIDS.get(i));
                    if (sp != null && sp.isAlive() && !sp.hasDisconnected()
                            && WorldUtil.isSkyblock(sp.serverLevel()) && !hasSeenIntro(sp)) {
                        setSeenIntro(sp, true);
                        startSession(sp, false);
                    }
                }
            } finally {
                SCRATCH_UUIDS.clear();
            }
        }

        // 2. 维护活跃播片玩家的锚定保护与超时兜底
        if (!ACTIVE_SESSIONS.isEmpty()) {
            Iterator<Map.Entry<UUID, ActiveSession>> it = ACTIVE_SESSIONS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, ActiveSession> entry = it.next();
                ActiveSession session = entry.getValue();
                ServerPlayer sp = server.getPlayerList().getPlayer(entry.getKey());
                if (sp == null || !sp.isAlive() || sp.hasDisconnected()) {
                    it.remove();
                    continue;
                }
                if (serverTickCounter >= session.expireTick()) {
                    it.remove();
                    releasePlayerCleanly(sp, session);
                    continue;
                }
                sp.fallDistance = 0.0F;
                sp.setDeltaMovement(0.0D, 0.0D, 0.0D);
                double dx = sp.getX() - session.anchorX();
                double dy = sp.getY() - session.anchorY();
                double dz = sp.getZ() - session.anchorZ();
                if (dx * dx + dy * dy + dz * dz > 0.25D) {
                    sp.connection.teleport(session.anchorX(), session.anchorY(), session.anchorZ(),
                            session.anchorYaw(), session.anchorPitch());
                }
            }
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        clearAllState();
    }
}
