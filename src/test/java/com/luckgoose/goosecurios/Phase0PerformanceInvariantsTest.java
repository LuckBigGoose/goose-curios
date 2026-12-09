package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.luckgoose.goosecurios.client.PlaybookMaskTransformClient;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.util.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class Phase0PerformanceInvariantsTest {

    private static final class BareEntity extends Entity {
        BareEntity() {
            super(null, null);
        }

        @Override
        protected void defineSynchedData() {
        }

        @Override
        protected void readAdditionalSaveData(CompoundTag tag) {
        }

        @Override
        protected void addAdditionalSaveData(CompoundTag tag) {
        }
    }

    private static BareEntity allocateBareEntity() throws Exception {
        Class<?> objenesisCls = Class.forName("org.objenesis.ObjenesisStd");
        Object objenesis = objenesisCls.getDeclaredConstructor().newInstance();
        Method newInstance = objenesisCls.getMethod("newInstance", Class.class);
        return (BareEntity) newInstance.invoke(objenesis, BareEntity.class);
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        CurioPresenceIndex.clearServer();
        IaijutsuIroncladState.clearAll();
        SlashBladeCompat.clearAll();
        IaijutsuPoseController.clear();
        PlaybookMaskTransformClient.clear();
    }

    @Test
    void curioPresenceIndexMaintainsGlobalBitRefCountsAccurately() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID mob = UUID.randomUUID();

        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));

        CurioPresenceIndex.setServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
        CurioPresenceIndex.setServerPlayerBit(p2, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
        CurioPresenceIndex.setServerPlayerBit(p2, CurioPresenceIndex.BIT_NINE_CALAMITIES, true);
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));
        assertEquals(Boolean.TRUE, CurioPresenceIndex.getCachedServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH));
        assertEquals(Boolean.FALSE, CurioPresenceIndex.getCachedServerPlayerBit(p1, CurioPresenceIndex.BIT_NINE_CALAMITIES));

        // Unequip p1 -> p2 still holds BIT_LOVINS_WRATH
        CurioPresenceIndex.setServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH, false);
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));

        // Non-player wearer adds refcount
        CurioPresenceIndex.setNonPlayerLovinsWrath(mob, true);
        assertTrue(CurioPresenceIndex.isNonPlayerLovinsWrathTracked(mob));

        // Remove p2 -> BIT_NINE_CALAMITIES clears, BIT_LOVINS_WRATH still held by mob
        CurioPresenceIndex.removeServerPlayer(p2);
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));

        // Remove mob -> BIT_LOVINS_WRATH clears completely
        CurioPresenceIndex.setNonPlayerLovinsWrath(mob, false);
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));
    }

    @Test
    void entityPersistentDataPeekDoesNotAllocateCompoundTagOnFreshRealEntity() throws Exception {
        BareEntity fresh = allocateBareEntity();
        Field pdField = Entity.class.getDeclaredField("persistentData");
        pdField.setAccessible(true);
        assertNull(pdField.get(fresh), "Fresh entity should start with null persistentData");

        assertNull(EntityPersistentDataPeek.peek(fresh), "peek() must not allocate persistentData");
        assertNull(pdField.get(fresh), "persistentData must remain null after peek()");

        // Even when penetration hook inspects a normal arrow hit with 0 wearers, persistentData must stay null!
        DamageSource normalSource = mock(DamageSource.class);
        when(normalSource.getDirectEntity()).thenReturn(fresh);
        when(normalSource.getEntity()).thenReturn(fresh);
        LivingEntity victim = mock(LivingEntity.class);

        IaijutsuPenetrationHandler.onLivingHurtHead(victim, normalSource, 5.0F);
        assertNull(pdField.get(fresh), "onLivingHurtHead with 0 wearers must not lazily allocate persistentData on real Entity");
    }

    @Test
    void iaijutsuPoseControllerIgnoresIdleGuardFalseAndPrunesAfterSheathe() throws Exception {
        assertFalse(IaijutsuPoseController.hasActiveStances());

        // Redundant guard=false for untracked entity should not allocate a tracker
        IaijutsuPoseController.setEntityGuarding(42, false);
        assertFalse(IaijutsuPoseController.hasActiveStances());

        // Guarding then releasing starts sheathe transition
        IaijutsuPoseController.setEntityGuarding(42, true);
        assertTrue(IaijutsuPoseController.hasActiveStances());
        IaijutsuPoseController.setEntityGuarding(42, false);

        // Invoke private samplePose with future timestamp past SHEATHE_DURATION_MS -> tracker pruned
        Field mapField = IaijutsuPoseController.class.getDeclaredField("ENTITY_STANCES");
        mapField.setAccessible(true);
        @SuppressWarnings("unchecked")
        var stances = (java.util.Map<Integer, Object>) mapField.get(null);
        Object tracker = stances.get(42);
        assertNotNull(tracker);

        Method samplePose = IaijutsuPoseController.class.getDeclaredMethod(
                "samplePose", int.class, tracker.getClass(), long.class);
        samplePose.setAccessible(true);
        samplePose.invoke(null, 42, tracker, System.currentTimeMillis() + 5000L);

        assertFalse(IaijutsuPoseController.hasActiveStances(), "Idle stance tracker must be pruned after sheathe completes");
    }

    @Test
    void playbookMaskTransformClientTracksActiveTransformsAndCachesSteadySamples() {
        UUID playerUuid = UUID.randomUUID();
        assertFalse(PlaybookMaskTransformClient.hasAnyActiveTransform());

        // Sync steady equipped state (no active transform)
        PlaybookMaskSyncPacket sync = new PlaybookMaskSyncPacket(
                playerUuid,
                true,
                2,
                2,
                PlaybookMaskSyncPacket.Action.SYNC,
                PlaybookSettings.DEFAULT_MASK
        );
        PlaybookMaskTransformClient.acceptSync(sync);
        assertFalse(PlaybookMaskTransformClient.hasAnyActiveTransform());

        PlaybookMaskTransformClient.MaskRenderSample s1 =
                PlaybookMaskTransformClient.resolveHeadMask(playerUuid, System.currentTimeMillis());
        PlaybookMaskTransformClient.MaskRenderSample s2 =
                PlaybookMaskTransformClient.resolveHeadMask(playerUuid, System.currentTimeMillis() + 100L);
        assertNotNull(s1);
        assertSame(s1, s2, "Steady-state resolveHeadMask should return cached MaskRenderSample without allocating");

        // Trigger FACE_CHANGE -> activeTransformCount increments, expires after duration
        PlaybookMaskSyncPacket faceChange = new PlaybookMaskSyncPacket(
                playerUuid,
                true,
                3,
                2,
                PlaybookMaskSyncPacket.Action.FACE_CHANGE,
                PlaybookSettings.DEFAULT_MASK
        );
        PlaybookMaskTransformClient.acceptSync(faceChange);
        assertTrue(PlaybookMaskTransformClient.hasAnyActiveTransform());

        // Query after duration -> expires and decrements counter to 0
        assertNull(PlaybookMaskTransformClient.getActiveTransform(playerUuid, System.currentTimeMillis() + 10_000L));
        assertFalse(PlaybookMaskTransformClient.hasAnyActiveTransform());
    }

    @Test
    void curioPresenceIndexIgnoresFakePlayersAndDoesNotLeakMask() {
        FakePlayer fake = mock(FakePlayer.class);
        UUID fakeId = UUID.randomUUID();
        when(fake.getUUID()).thenReturn(fakeId);
        when(fake.hasDisconnected()).thenReturn(false);
        when(fake.isRemoved()).thenReturn(false);

        CurioPresenceIndex.refreshServerPlayer(fake);
        assertNull(CurioPresenceIndex.getCachedServerPlayerBit(fakeId, CurioPresenceIndex.BIT_LOVINS_WRATH),
                "FakePlayer must never be inserted into SERVER_PLAYER_MASKS");
        assertFalse(CurioPresenceIndex.hasTrackedPlayers());
    }

    @Test
    void iaijutsuPoseControllerIgnoresBrokenClashOnUntrackedEntityAndResetsGuardStack() throws Exception {
        // Untracked entity receiving keepStance=false normal clash must not allocate a dead tracker
        IaijutsuPoseController.triggerClashReaction(77, false, false, false);
        assertFalse(IaijutsuPoseController.hasActiveStances());

        // Simulate leaked blade guard push depth recovering cleanly in endBladeLayerRender()
        IaijutsuPoseController.setEntityGuarding(77, true);
        IaijutsuPoseController.pushBladeRenderGuard(net.minecraft.world.item.ItemStack.EMPTY, "blade", new com.mojang.blaze3d.vertex.PoseStack());
        IaijutsuPoseController.endBladeLayerRender();
        Field depthField = IaijutsuPoseController.class.getDeclaredField("bladeRenderPushDepth");
        depthField.setAccessible(true);
        assertEquals(0, depthField.getInt(null), "endBladeLayerRender must reset leaked bladeRenderPushDepth");
    }
}
