package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.config.LovinsWrathConfig.AttributeScale;
import com.luckgoose.goosecurios.config.LovinsWrathConfig.ConfiguredAttribute;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathAttributesTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void oldSnapshotRemovesDeletedAttributeAfterConfigChange() {
        AttributeMap player = new AttributeMap(AttributeSupplier.builder().add(Attributes.MAX_HEALTH, 20).build());
        CompoundTag current = new CompoundTag();
        var bonus = new ConfiguredAttribute(new ResourceLocation("minecraft:generic.max_health"), Attributes.MAX_HEALTH,
                net.minecraft.network.chat.Component.literal("Health"),
                new AttributeScale(100, 50, -1, AttributeModifier.Operation.MULTIPLY_BASE), UUID.randomUUID());
        LovinsWrathAttributes.write(current, List.of(bonus), 2, "old");
        CompoundTag previous = current.copy();
        player.addTransientAttributeModifiers(LovinsWrathAttributes.read(current));
        assertEquals(60, player.getValue(Attributes.MAX_HEALTH));

        LovinsWrathAttributes.write(current, List.of(), 2, "new");
        player.removeAttributeModifiers(LovinsWrathAttributes.read(previous));
        player.addTransientAttributeModifiers(LovinsWrathAttributes.read(current));
        assertEquals(20, player.getValue(Attributes.MAX_HEALTH));
        assertFalse(LovinsWrathAttributes.read(previous).isEmpty());
        assertTrue(LovinsWrathAttributes.read(current).isEmpty());
    }

    @Test
    void changingOperationDoesNotLeavePreviousModifierBehind() {
        AttributeMap player = new AttributeMap(AttributeSupplier.builder().add(Attributes.MAX_HEALTH, 20).build());
        CompoundTag current = new CompoundTag();
        var old = new ConfiguredAttribute(new ResourceLocation("minecraft:generic.max_health"), Attributes.MAX_HEALTH,
                net.minecraft.network.chat.Component.literal("Health"),
                new AttributeScale(100, 0, -1, AttributeModifier.Operation.MULTIPLY_BASE), UUID.randomUUID());
        var updated = new ConfiguredAttribute(old.id(), old.attribute(), old.label(),
                new AttributeScale(50, 0, -1, AttributeModifier.Operation.MULTIPLY_TOTAL), UUID.randomUUID());
        LovinsWrathAttributes.write(current, List.of(old), 0, "old");
        player.addTransientAttributeModifiers(LovinsWrathAttributes.read(current));
        CompoundTag previous = current.copy();
        LovinsWrathAttributes.write(current, List.of(updated), 0, "new");
        player.removeAttributeModifiers(LovinsWrathAttributes.read(previous));
        player.addTransientAttributeModifiers(LovinsWrathAttributes.read(current));
        assertEquals(30, player.getValue(Attributes.MAX_HEALTH));
        player.removeAttributeModifiers(LovinsWrathAttributes.read(current));
        assertEquals(20, player.getValue(Attributes.MAX_HEALTH));
    }

    @Test
    void configuredCapBelowBaseIsStillHonoredAndHugeGrowthStaysFinite() {
        var capped = new AttributeScale(1000, 500, 100, AttributeModifier.Operation.MULTIPLY_BASE);
        assertEquals(100, capped.value(0));
        assertEquals(100, capped.value(100));
        var huge = new AttributeScale(Double.MAX_VALUE, Double.MAX_VALUE, -1, AttributeModifier.Operation.MULTIPLY_BASE);
        assertTrue(Double.isFinite(huge.value(Integer.MAX_VALUE)));
    }
}
