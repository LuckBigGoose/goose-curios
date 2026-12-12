package com.luckgoose.goosecurios.skyblockintro;

import com.luckgoose.goosecurios.command.SkyblockIntroCommands;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.SkyblockIntroFinishedPacket;
import com.luckgoose.goosecurios.network.SkyblockIntroStartPacket;
import de.melanx.skyblockbuilder.util.WorldUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 空岛首次入场动画服务端调度器（登录延迟触发、播片期锚定防伤与全路径清理）。 */
public final class SkyblockIntroServerHandler {

    public static final String NBT_SEEN_KEY = "goose_curios_skyblock_intro_seen";
    static final int TRIGGER_DELAY_TICKS = 2, MAX_SESSION_TICKS = 40 * 20;

    private static final class Session {
        int remainingDelay, sessionId;
        double anchorX, anchorY, anchorZ;
        float anchorYaw, anchorPitch;
        long expireTick;
        Session(int delay) { this.remainingDelay = delay; }
        void activate(int id, ServerPlayer p, long expire) {
            remainingDelay = 0; sessionId = id; expireTick = expire;
            anchorX = p.getX(); anchorY = p.getY(); anchorZ = p.getZ(); anchorYaw = p.getYRot(); anchorPitch = p.getXRot();
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final List<UUID> SCRATCH_READY = new ArrayList<>();
    private static int nextSessionId = 1;
    private static long serverTickCounter;

    public static boolean hasSeenIntro(Player p) {
        return p != null && p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(NBT_SEEN_KEY);
    }

    public static void setSeenIntro(Player p, boolean seen) {
        if (p == null) return;
        CompoundTag root = p.getPersistentData(), persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(NBT_SEEN_KEY, seen);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    public static boolean isPlayerInIntro(UUID uuid) { return uuid != null && SESSIONS.containsKey(uuid); }
    public static void resetSeen(ServerPlayer p) { if (p != null) setSeenIntro(p, false); }

    public static boolean triggerReplay(ServerPlayer p) {
        if (p == null || !ModNetwork.isRealClientPlayer(p)) return false;
        startSession(p, true);
        return true;
    }

    public static void handleClientFinished(SkyblockIntroFinishedPacket pkt, ServerPlayer p) {
        if (p == null || pkt == null) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || s.sessionId != pkt.sessionId()) return;
        SESSIONS.remove(p.getUUID());
        releasePlayer(p, s);
    }

    static void clearAllState() { SESSIONS.clear(); SCRATCH_READY.clear(); serverTickCounter = 0L; }

    private static void startSession(ServerPlayer p, boolean replay) {
        if (nextSessionId <= 0) nextSessionId = 1;
        int id = nextSessionId++;
        Session s = SESSIONS.computeIfAbsent(p.getUUID(), k -> new Session(0));
        s.activate(id, p, serverTickCounter + MAX_SESSION_TICKS);
        p.setDeltaMovement(0, 0, 0); p.fallDistance = 0.0F;
        ModNetwork.sendToPlayer(p, new SkyblockIntroStartPacket(id, s.anchorX, s.anchorY, s.anchorZ, s.anchorYaw, s.anchorPitch, replay));
    }

    private static void releasePlayer(ServerPlayer p, Session s) {
        p.fallDistance = 0.0F; p.setDeltaMovement(0, 0, 0);
        snapBackIfDrifted(p, s, 0.0625D);
    }

    private static void snapBackIfDrifted(ServerPlayer p, Session s, double maxDistSq) {
        double dx = p.getX() - s.anchorX, dy = p.getY() - s.anchorY, dz = p.getZ() - s.anchorZ;
        if (dx * dx + dy * dy + dz * dz > maxDistSq) p.connection.teleport(s.anchorX, s.anchorY, s.anchorZ, s.anchorYaw, s.anchorPitch);
    }

    private static void cancelIfInIntro(Event e, Entity ent) {
        if (!SESSIONS.isEmpty() && ent instanceof ServerPlayer sp && SESSIONS.containsKey(sp.getUUID())) e.setCanceled(true);
    }

    @SubscribeEvent public void onRegisterCommands(RegisterCommandsEvent e) { SkyblockIntroCommands.register(e.getDispatcher()); }
    @SubscribeEvent public void onPlayerClone(PlayerEvent.Clone e) { if (hasSeenIntro(e.getOriginal())) setSeenIntro(e.getEntity(), true); }
    @SubscribeEvent public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent e) { SESSIONS.remove(e.getEntity().getUUID()); }
    @SubscribeEvent public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent e) { SESSIONS.remove(e.getEntity().getUUID()); }
    @SubscribeEvent public void onLivingDeath(LivingDeathEvent e) { if (e.getEntity() instanceof ServerPlayer sp) SESSIONS.remove(sp.getUUID()); }
    @SubscribeEvent public void onLivingAttack(LivingAttackEvent e) { cancelIfInIntro(e, e.getEntity()); }
    @SubscribeEvent public void onLivingHurt(LivingHurtEvent e) { cancelIfInIntro(e, e.getEntity()); }
    @SubscribeEvent public void onLivingChangeTarget(LivingChangeTargetEvent e) { cancelIfInIntro(e, e.getNewTarget()); }
    @SubscribeEvent public void onServerStopping(ServerStoppingEvent e) { clearAllState(); }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && ModNetwork.isRealClientPlayer(sp)
                && WorldUtil.isSkyblock(sp.serverLevel()) && !hasSeenIntro(sp)) {
            SESSIONS.put(sp.getUUID(), new Session(TRIGGER_DELAY_TICKS));
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        serverTickCounter++;
        if (SESSIONS.isEmpty()) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) { clearAllState(); return; }
        try {
            Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, Session> entry = it.next();
                Session s = entry.getValue();
                if (s.sessionId == 0) {
                    if (--s.remainingDelay <= 0) { SCRATCH_READY.add(entry.getKey()); it.remove(); }
                    continue;
                }
                ServerPlayer sp = server.getPlayerList().getPlayer(entry.getKey());
                if (sp == null || !sp.isAlive() || sp.hasDisconnected()) it.remove();
                else if (serverTickCounter >= s.expireTick) { it.remove(); releasePlayer(sp, s); }
                else { sp.fallDistance = 0.0F; sp.setDeltaMovement(0, 0, 0); snapBackIfDrifted(sp, s, 0.25D); }
            }
            for (int i = 0; i < SCRATCH_READY.size(); i++) {
                ServerPlayer sp = server.getPlayerList().getPlayer(SCRATCH_READY.get(i));
                if (sp != null && sp.isAlive() && !sp.hasDisconnected() && WorldUtil.isSkyblock(sp.serverLevel()) && !hasSeenIntro(sp)) {
                    setSeenIntro(sp, true);
                    startSession(sp, false);
                }
            }
        } finally {
            SCRATCH_READY.clear();
        }
    }
}
