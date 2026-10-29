package com.luckgoose.goosecurios.config;

import com.google.gson.Gson;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathConfigPacket;
import com.luckgoose.goosecurios.util.LovinsWrathAttributes;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathRuntimeTest {
    private Field cached;
    private Object previous;

    @BeforeEach
    void setUp() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        cached = LovinsWrathConfig.class.getDeclaredField("cachedConfig");
        cached.setAccessible(true);
        previous = cached.get(null);
        LovinsWrathConfig.clearServerConfig();
    }

    @AfterEach
    void restore() throws Exception {
        cached.set(null, previous);
        LovinsWrathConfig.clearServerConfig();
    }

    private void install(String json) throws Exception {
        Class<?> type = Class.forName(LovinsWrathConfig.class.getName() + "$ConfigData");
        Object config = new Gson().fromJson(json, type);
        var prepare = type.getDeclaredMethod("prepare");
        prepare.setAccessible(true);
        prepare.invoke(config);
        cached.set(null, config);
    }

    @Test
    void unlistedKillDoesNotWriteAnyDataAndMilestoneOnlyPaysOnce() throws Exception {
        install("""
                {"initial_wrath":3,"growth_targets":[{"id":"minecraft:zombie","kills":2,"wrath":5}]}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.SKELETON));
        assertNull(stack.getTag());
        assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(3, LovinsWrathItem.getKillPoints(stack));
        assertEquals(5, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(8, LovinsWrathItem.getKillPoints(stack));
        assertEquals(1, LovinsWrathItem.getCompletedMilestones(stack));
        ItemStack completed = stack.copy();
        for (int i = 0; i < 10; i++) {
            assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        }
        assertEquals(8, LovinsWrathItem.getKillPoints(stack));
        assertEquals(2, LovinsWrathItem.getKills(stack));
        assertTrue(ItemStack.matches(completed, stack), "Completed hunts must not trigger Curios NBT synchronization");
    }

    @Test
    void legacyWrathSurvivesAndRemovedTargetsDoNotCountAsCompleted() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":1,"wrath":2}]}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        stack.getOrCreateTag().putInt(LovinsWrathItem.NBT_KILL_POINTS, 99);
        stack.getOrCreateTag().putInt(LovinsWrathItem.NBT_KILLS, 100);
        assertEquals(2, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(101, LovinsWrathItem.getKillPoints(stack));
        assertEquals(101, LovinsWrathItem.getKills(stack));
        assertEquals(1, LovinsWrathItem.getCompletedMilestones(stack));
        install("{}");
        assertEquals(0, LovinsWrathItem.getCompletedMilestones(stack));
        assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(101, LovinsWrathItem.getKillPoints(stack));
    }

    @Test
    void duplicateAttributesKeepFirstEntryAndConfigPacketPreservesServerRules() throws Exception {
        install("""
                {"allowed_weapons":["minecraft:diamond_sword"],"attribute_bonus":{"custom":[
                  {"id":"minecraft:generic.max_health","base_percent":25},
                  {"id":"minecraft:generic.max_health","base_percent":999}
                ]}}
                """);
        assertEquals(1, LovinsWrathConfig.attributes().size());
        assertEquals(25, LovinsWrathConfig.attributes().get(0).scale().basePercent());
        String revision = LovinsWrathConfig.revision();
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LovinsWrathConfigPacket.encode(new LovinsWrathConfigPacket(LovinsWrathConfig.serverJson()), buffer);
            String decoded = LovinsWrathConfigPacket.decode(buffer).json();
            install("{}");
            LovinsWrathConfig.acceptServerConfig(decoded);
            assertEquals(revision, LovinsWrathConfig.revision());
            assertTrue(LovinsWrathConfig.isAllowedWeapon(new ItemStack(Items.DIAMOND_SWORD)));
            assertFalse(LovinsWrathConfig.isAllowedWeapon(new ItemStack(Items.WOODEN_SWORD)));
            LovinsWrathConfig.clearServerConfig();
            assertTrue(LovinsWrathConfig.attributes().isEmpty());
        } finally {
            buffer.release();
        }
    }

    @Test
    void exactTargetIndexIsReplacedOnConfigReload() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":2,"wrath":1}]}
                """);
        var first = LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE);
        assertEquals(1, first.size());
        assertSame(first, LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE));
        assertTrue(LovinsWrathConfig.matchingGrowthTargets(EntityType.SKELETON).isEmpty());
        install("""
                {"growth_targets":[{"id":"minecraft:skeleton","kills":3,"wrath":2}]}
                """);
        assertTrue(LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE).isEmpty());
        assertEquals(1, LovinsWrathConfig.matchingGrowthTargets(EntityType.SKELETON).size());
    }

    @Test
    void overlappingTagStillAdvancesAfterExactTargetCompletesAndTagReloadIsVisible() throws Exception {
        var tagKey = TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("goose_curios:test_hunt"));
        var holder = EntityType.ZOMBIE.builtInRegistryHolder();
        var previousTags = holder.tags().toList();
        try {
            install("""
                    {"growth_targets":[
                      {"id":"minecraft:zombie","kills":1,"wrath":2},
                      {"id":"#goose_curios:test_hunt","kills":3,"wrath":4}
                    ]}
                    """);
            assertEquals(1, LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE).size());
            holder.bindTags(List.of(tagKey));
            assertEquals(2, LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE).size());
            ItemStack stack = new ItemStack(Items.STICK);
            assertEquals(2, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
            var exactProgress = LovinsWrathItem.milestoneProgress(stack).getCompound("minecraft:zombie").copy();
            assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
            assertEquals(4, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
            assertEquals(exactProgress, LovinsWrathItem.milestoneProgress(stack).getCompound("minecraft:zombie"));
            ItemStack completed = stack.copy();
            assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
            assertTrue(ItemStack.matches(completed, stack));
            holder.bindTags(previousTags);
            assertEquals(1, LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE).size());
        } finally {
            holder.bindTags(previousTags);
        }
    }

    @Test
    void addingMilestoneResumesCappedProgressWithoutPayingOldRewardAgain() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":1,"wrath":2}]}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        assertEquals(2, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        install("""
                {"growth_targets":[
                  {"id":"minecraft:zombie","kills":1,"wrath":99},
                  {"id":"minecraft:zombie","kills":3,"wrath":5}
                ]}
                """);
        assertEquals(0, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(5, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(7, LovinsWrathItem.getKillPoints(stack));
        assertEquals(3, LovinsWrathMilestones.kills(LovinsWrathItem.milestoneProgress(stack), "minecraft:zombie"));
    }

    @Test
    void rewardRefreshesAttributeSnapshotWithoutWaitingForAnItemTick() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":1,"wrath":5}],
                 "attribute_bonus":{"custom":[{"id":"minecraft:generic.max_health","base_percent":25,"per_wrath_percent":10}]}}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        assertTrue(LovinsWrathItem.needsAttributeRefresh(stack));
        LovinsWrathItem.refreshAttributes(stack);
        assertFalse(LovinsWrathItem.needsAttributeRefresh(stack));
        var previous = stack.getTag().copy();
        assertEquals(5, LovinsWrathItem.recordKill(stack, EntityType.ZOMBIE));
        assertEquals(5, stack.getTag().getInt(LovinsWrathAttributes.WRATH));
        assertEquals(0.25, LovinsWrathAttributes.read(previous).values().iterator().next().getAmount());
        assertEquals(0.75, LovinsWrathAttributes.read(stack.getTag()).values().iterator().next().getAmount());
        var after = stack.getTag().copy();
        LovinsWrathItem.refreshAttributes(stack);
        assertEquals(after, stack.getTag());
        install("{}");
        assertTrue(LovinsWrathItem.needsAttributeRefresh(stack));
        LovinsWrathItem.refreshAttributes(stack);
        assertTrue(LovinsWrathAttributes.read(stack.getTag()).isEmpty());
        assertFalse(LovinsWrathItem.needsAttributeRefresh(stack));
    }
}
