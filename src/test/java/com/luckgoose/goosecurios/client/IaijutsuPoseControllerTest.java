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
