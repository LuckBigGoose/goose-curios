package com.luckgoose.goosecurios.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class IaijutsuPoseControllerTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void tearDown() {
        IaijutsuPoseController.clear();
    }

    @Test
    void pushAndPopTransformsBladePartsAndPreservesSheath() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getId()).thenReturn(42);
        ItemStack blade = mock(ItemStack.class);

        IaijutsuPoseController.triggerClashReaction(42, false, false, true);
        IaijutsuPoseController.beginBladeLayerRenderContext(entity, true);

        PoseStack poseStack = new PoseStack();
        IaijutsuPoseController.captureChestSpaceAfterSetUserPose(poseStack);

        poseStack.translate(-0.25F, 0.15F, -0.40F);
        Matrix4f sheathedPose = new Matrix4f(poseStack.last().pose());

        assertTrue(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade", poseStack));
        Matrix4f raisedPose = new Matrix4f(poseStack.last().pose());
        assertNotEquals(sheathedPose, raisedPose, "Active guard must move blade mesh out of sheathed pose");

        // Re-entrant nested render path (e.g., optimized wrapper delegating to vanilla renderOverrided) must not double-apply
        assertFalse(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade", poseStack));
        assertEquals(raisedPose, poseStack.last().pose(), "Nested guard transform must be skipped");

        IaijutsuPoseController.popGuardBladeTransform(poseStack);
        assertEquals(sheathedPose, poseStack.last().pose(), "Popping guard transform must restore exact sheathed pose");

        // Subsequent luminous blade pass in the same LayerMainBlade block must transform cleanly again
        assertTrue(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade_luminous", poseStack));
        IaijutsuPoseController.popGuardBladeTransform(poseStack);
        assertEquals(sheathedPose, poseStack.last().pose());

        // Sheath parts must remain anchored at the hip
        assertFalse(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "sheath", poseStack));
        assertFalse(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "sheath_luminous", poseStack));
        assertEquals(sheathedPose, poseStack.last().pose());

        IaijutsuPoseController.endBladeLayerRender();
        assertFalse(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade", poseStack));
    }

    @Test
    void thirdPersonGuardTransformUsesCapturedChestSpace() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getId()).thenReturn(77);
        ItemStack blade = mock(ItemStack.class);

        IaijutsuPoseController.triggerClashReaction(77, false, false, true);
        IaijutsuPoseController.beginBladeLayerRenderContext(entity, false);

        PoseStack poseStack = new PoseStack();
        poseStack.translate(0.1F, 0.2F, 0.3F);
        IaijutsuPoseController.captureChestSpaceAfterSetUserPose(poseStack);

        Matrix4f sheathedPose = new Matrix4f(poseStack.last().pose());
        assertTrue(IaijutsuPoseController.pushGuardBladeTransformIfActive(blade, "blade_damaged", poseStack));
        assertNotEquals(sheathedPose, poseStack.last().pose());

        IaijutsuPoseController.popGuardBladeTransform(poseStack);
        assertEquals(sheathedPose, poseStack.last().pose());
        IaijutsuPoseController.endBladeLayerRender();
    }

    @Test
    void consecutiveParriesUseVariedDirectionsAndHoldAutoGuardReturnsToGuardUntilReleased() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getId()).thenReturn(99);
        ItemStack blade = mock(ItemStack.class);

        IaijutsuPoseController.beginBladeLayerRenderContext(entity, true);
        PoseStack baseStack = new PoseStack();
        IaijutsuPoseController.captureChestSpaceAfterSetUserPose(baseStack);

        int prevVariant = -1;
        java.util.Set<Integer> seenVariants = new java.util.HashSet<>();
        java.util.List<Matrix4f> peakPoses = new java.util.ArrayList<>();
        long t = 10_000L;

        // 连续 6 次按住续挡弹刀：相邻两次绝不重复同一方向变体，且实测峰值姿态矩阵各不相同
        for (int i = 0; i < 6; i++) {
            long hitTime = t + i * 320L;
            IaijutsuPoseController.triggerClashReactionAt(99, true, false, true, i > 0, 6.0F + i * 3.0F, hitTime);
            if (i == 0) {
                IaijutsuPoseController.captureChestSpaceAfterSetUserPose(baseStack);
            }
            int curVariant = IaijutsuPoseController.getLastDeflectVariantForTest(99);
            assertTrue(curVariant >= 0 && curVariant < 5);
            if (prevVariant >= 0) {
                assertNotEquals(prevVariant, curVariant, "Consecutive parries must not repeat identical clash variant");
            }
            prevVariant = curVariant;
            seenVariants.add(curVariant);

            PoseStack sampleStack = new PoseStack();
            assertTrue(IaijutsuPoseController.pushGuardBladeTransformAt(blade, "blade", sampleStack, hitTime + 80L));
            peakPoses.add(new Matrix4f(sampleStack.last().pose()));
            IaijutsuPoseController.popGuardBladeTransform(sampleStack);
        }
        assertTrue(seenVariants.size() >= 3, "Multiple parries should cover varied sword deflection angles");
        for (int i = 1; i < peakPoses.size(); i++) {
            assertNotEquals(peakPoses.get(i - 1), peakPoses.get(i),
                    "Consecutive peak deflect matrices must visually differ");
        }

        // 按住右键续挡（keepStance=true）：弹刀结束后应回到横刀架势（activeWeight=1, deflectFactor=0），不会直接归鞘
        long lastHit = t + 5 * 320L;
        assertEquals(1.0F, IaijutsuPoseController.getActiveWeightAtForTest(99, lastHit + 400L), 1.0E-3F);
        assertEquals(0.0F, IaijutsuPoseController.getDeflectFactorAtForTest(99, lastHit + 400L), 1.0E-3F);

        // 松开右键或反击窗到期（setEntityGuarding false）：从横刀架势平滑归鞘至 0
        IaijutsuPoseController.setEntityGuardingAt(99, false, lastHit + 450L);
        assertEquals(0.0F, IaijutsuPoseController.getActiveWeightAtForTest(99, lastHit + 800L), 1.0E-3F);

        // 普通格挡连续受击同样在 3 套沉刀受震变体间不重复切换
        int prevRecoil = -1;
        for (int i = 0; i < 4; i++) {
            IaijutsuPoseController.triggerClashReactionAt(99, false, false, true, false, 5.0F + i * 4.0F, 20_000L + i * 250L);
            int curRecoil = IaijutsuPoseController.getLastRecoilVariantForTest(99);
            assertTrue(curRecoil >= 0 && curRecoil < 3);
            if (prevRecoil >= 0) {
                assertNotEquals(prevRecoil, curRecoil, "Consecutive normal blocks must vary recoil direction");
            }
            prevRecoil = curRecoil;
        }

        IaijutsuPoseController.endBladeLayerRender();
    }

    @Test
    void mixinsConfigRegistersSlashBladeAndBelatedGiftGuardMixins() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("goose_curios.mixins.json")) {
            assertNotNull(in, "goose_curios.mixins.json must exist on test classpath");
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"slashblade.LayerMainBladeGuardMixin\""));
            assertTrue(json.contains("\"slashblade.LayerSlashBladeGuardMixin\""));
            assertTrue(json.contains("\"slashblade.BladeRenderStateGuardMixin\""));
            assertTrue(json.contains("\"belatedgift.BelatedGiftBladeRenderMixin\""));
        }
    }
}
