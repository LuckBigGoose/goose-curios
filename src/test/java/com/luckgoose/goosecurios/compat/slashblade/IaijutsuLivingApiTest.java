package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IaijutsuLivingApiTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void tearDown() {
        IaijutsuEventHandler.clearTauntLeasesForTest();
        IaijutsuIroncladState.clearAll();
        IaijutsuPoseController.clear();
    }

    @Test
    void livingWearerFriendlyChecksTauntLeaseAndPenetrationOwnerProtectionWorkCleanly() {
        ServerLevel level = mock(ServerLevel.class);
        MinecraftServer server = mock(MinecraftServer.class);
        PlayerList playerList = mock(PlayerList.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(500L);
        when(level.getDifficulty()).thenReturn(Difficulty.NORMAL);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(level.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(playerList);

        UUID ownerUuid = UUID.randomUUID();
        UUID maidUuid = UUID.randomUUID();
        UUID sisterUuid = UUID.randomUUID();

        Player owner = mock(Player.class);
        when(owner.getUUID()).thenReturn(ownerUuid);

        LivingEntity maid = mock(LivingEntity.class, withSettings().extraInterfaces(OwnableEntity.class));
        when(maid.getUUID()).thenReturn(maidUuid);
        when(maid.getId()).thenReturn(202);
        when(maid.level()).thenReturn(level);
        when(maid.isAlive()).thenReturn(true);
        when(maid.canBeSeenAsEnemy()).thenReturn(true);
        when(maid.getBoundingBox()).thenReturn(new AABB(-0.3D, 0.0D, -0.3D, 0.3D, 1.5D, 0.3D));
        when(((OwnableEntity) maid).getOwnerUUID()).thenReturn(ownerUuid);
        when(level.getEntity(maidUuid)).thenReturn(maid);

        LivingEntity sister = mock(LivingEntity.class, withSettings().extraInterfaces(OwnableEntity.class));
        when(sister.getUUID()).thenReturn(sisterUuid);
        when(((OwnableEntity) sister).getOwnerUUID()).thenReturn(ownerUuid);

        Monster zombie = mock(Monster.class);
        when(zombie.getUUID()).thenReturn(UUID.randomUUID());
        when(zombie.level()).thenReturn(level);
        when(zombie.isAlive()).thenReturn(true);
        when(zombie.isRemoved()).thenReturn(false);
        when(zombie.isNoAi()).thenReturn(false);
        when(zombie.canAttack(maid)).thenReturn(true);
        when(zombie.distanceToSqr(maid)).thenReturn(64.0D);

        // 1. 友方识别：主人与同主人同伴均受保护，敌对怪物不受保护
        assertTrue(IaijutsuEventHandler.isFriendlyAttacker(maid, owner));
        assertTrue(IaijutsuEventHandler.isFriendlyAttacker(maid, sister));
        assertFalse(IaijutsuEventHandler.isFriendlyAttacker(maid, zombie));

        // 2. 分层穿透安全边界：女仆的反击 SA 绝不穿透其主人与同主人同伴
        IaijutsuPenetrationHandler.PenetrationPolicy policy = IaijutsuPenetrationHandler.PenetrationPolicy.defaults();
        assertTrue(IaijutsuPenetrationHandler.isTargetProtectedForAttacker(owner, maid, policy));
        assertTrue(IaijutsuPenetrationHandler.isTargetProtectedForAttacker(sister, maid, policy));
        assertFalse(IaijutsuPenetrationHandler.isTargetProtectedForAttacker(zombie, maid, policy));

        // 3. 嘲讽租约完整支持通过 ServerLevel.getEntity(uuid) 解析非玩家活体
        when(level.getEntitiesOfClass(eq(Mob.class), any(AABB.class), any())).thenReturn(List.of(zombie));
        IaijutsuEventHandler.attractNearbyHostileAggro(maid, 16.0D, 10);

        LivingChangeTargetEvent switchToOwner = new LivingChangeTargetEvent(
                zombie, owner, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(switchToOwner, entity -> entity == maid);
        assertSame(maid, switchToOwner.getNewTarget(),
                "Active taunt lease on non-player living wearer must hold mob aggro");

        IaijutsuEventHandler.clearTauntLeasesForPlayer(maidUuid);
        LivingChangeTargetEvent afterClear = new LivingChangeTargetEvent(
                zombie, owner, LivingChangeTargetEvent.LivingTargetType.MOB_TARGET);
        IaijutsuEventHandler.handleLivingChangeTarget(afterClear, entity -> entity == maid);
        assertSame(owner, afterClear.getNewTarget());
    }

    @Test
    void directYUpMotionSpaceDrivesThirdPersonGuardPoseForExternalRenderers() {
        LivingEntity maid = mock(LivingEntity.class);
        when(maid.getId()).thenReturn(303);
        ItemStack blade = mock(ItemStack.class);

        IaijutsuPoseController.setEntityGuarding(303, true);
        IaijutsuPoseController.triggerClashReaction(303, false, false, true);

        Matrix4f motionSpace = new Matrix4f().identity().scale(0.882F * 0.125F);
        IaijutsuPoseController.beginExternalBladeLayerRender(maid, motionSpace);

        PoseStack poseStack = new PoseStack();
        poseStack.translate(0.25F, 0.85F, 0.0F);
        Matrix4f sheathedPose = new Matrix4f(poseStack.last().pose());

        assertTrue(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade", poseStack));
        assertNotEquals(sheathedPose, poseStack.last().pose());
        IaijutsuPoseController.popGuardBladeTransform(poseStack);
        assertEquals(sheathedPose, poseStack.last().pose());

        assertFalse(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "sheath", poseStack));
        IaijutsuPoseController.endBladeLayerRender();
    }

    @Test
    void proxyRegistrationAndTargetStaggerQueryWorkAndCleanUpProperly() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(1000L);
        when(level.dimension()).thenReturn(Level.OVERWORLD);

        UUID maidUuid = UUID.randomUUID();
        UUID proxyUuid = UUID.randomUUID();
        UUID enemyUuid = UUID.randomUUID();

        LivingEntity maid = mock(LivingEntity.class);
        when(maid.getUUID()).thenReturn(maidUuid);
        when(maid.level()).thenReturn(level);
        when(maid.isAlive()).thenReturn(true);

        LivingEntity proxy = mock(LivingEntity.class);
        when(proxy.getUUID()).thenReturn(proxyUuid);
        when(proxy.level()).thenReturn(level);
        when(proxy.isAlive()).thenReturn(true);

        LivingEntity enemy = mock(LivingEntity.class);
        when(enemy.getUUID()).thenReturn(enemyUuid);
        when(enemy.level()).thenReturn(level);

        assertFalse(IaijutsuLivingApi.isTargetStaggered(enemy));
        IaijutsuIroncladState.applyTargetStagger(enemyUuid, Level.OVERWORLD, 1000L, 12);
        assertTrue(IaijutsuLivingApi.isTargetStaggered(enemy));

        IaijutsuLivingApi.registerProxyEntity(proxy, maid);
        assertSame(maid, IaijutsuEventHandler.resolveCanonicalWearer(proxy));

        IaijutsuLivingApi.clearExternalWearer(maid);
        assertSame(proxy, IaijutsuEventHandler.resolveCanonicalWearer(proxy),
                "Clearing external wearer must also clear its proxy binding");
    }

    @Test
    void virtualExternalWearerActivatesWithoutCuriosAndCleansUpWhenRequiredOrDisabled() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenReturn(2000L);
        when(level.dimension()).thenReturn(Level.OVERWORLD);

        UUID maidUuid = UUID.randomUUID();
        LivingEntity maid = mock(LivingEntity.class);
        when(maid.getUUID()).thenReturn(maidUuid);
        when(maid.getId()).thenReturn(404);
        when(maid.level()).thenReturn(level);
        when(maid.isAlive()).thenReturn(true);
        when(maid.getMainHandItem()).thenReturn(ItemStack.EMPTY);
        when(maid.getCapability(any())).thenReturn(net.minecraftforge.common.util.LazyOptional.empty());
        when(maid.getCapability(any(), any())).thenReturn(net.minecraftforge.common.util.LazyOptional.empty());

        // 1. requireCurio = true (default 3-arg & explicit 4-arg) rejects a maid without Curios slots
        assertFalse(IaijutsuLivingApi.syncExternalWearer(maid, true, true));
        assertFalse(IaijutsuLivingApi.isExternalWearerActive(maid));

        // 2. requireCurio = false activates cleanly without Curios slots and defaults settings mask
        assertTrue(IaijutsuLivingApi.syncExternalWearer(maid, true, true, false));
        assertTrue(IaijutsuLivingApi.isExternalWearerActive(maid));
        assertTrue(IaijutsuLivingApi.getStateSnapshot(maid).active());
        assertEquals(IaijutsuSettings.DEFAULT_MASK, IaijutsuIroncladState.getOrCreate(maidUuid).equippedSettingsMask());

        // 3. Equipment refresh flag does not evict a virtual external wearer
        IaijutsuIroncladState.requestEquipmentRefresh(maidUuid);
        assertTrue(IaijutsuLivingApi.syncExternalWearer(maid, true, true, false));
        assertTrue(IaijutsuLivingApi.isExternalWearerActive(maid));

        // 4. Switching requireCurio back to true immediately clears the virtual wearer
        assertFalse(IaijutsuLivingApi.syncExternalWearer(maid, true, true, true));
        assertFalse(IaijutsuLivingApi.isExternalWearerActive(maid));
        assertFalse(IaijutsuLivingApi.getStateSnapshot(maid).active());

        // 5. Re-activating and then disabling clears cleanly
        assertTrue(IaijutsuLivingApi.syncExternalWearer(maid, true, true, false));
        assertTrue(IaijutsuLivingApi.isExternalWearerActive(maid));
        assertFalse(IaijutsuLivingApi.syncExternalWearer(maid, false, true, false));
        assertFalse(IaijutsuLivingApi.isExternalWearerActive(maid));
    }
}
