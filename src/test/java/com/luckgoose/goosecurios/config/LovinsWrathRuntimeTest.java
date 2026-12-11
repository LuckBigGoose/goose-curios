package com.luckgoose.goosecurios.config;

import com.google.gson.Gson;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathConfigPacket;
import com.luckgoose.goosecurios.util.LovinsWrathAttributes;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathRuntimeTest {
    @Test
    void completedRewardRecalculatesUpAndDownAfterReloadAndRestart() throws Exception {
        install("{\"initial_wrath\":2,\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":1,\"wrath\":1}]}");
        assertEquals(1, data.recordKill(playerId, EntityType.ZOMBIE));
        var saved = data.save(new net.minecraft.nbt.CompoundTag());
        install("{\"initial_wrath\":2,\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":1,\"wrath\":3}]}");
        data = LovinsWrathSavedData.load(saved);
        assertEquals(5, data.wrath(playerId));
        assertEquals(1, data.completed(playerId));
        assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        install("{\"initial_wrath\":0,\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":1,\"wrath\":2}]}");
        data.refreshAllRecords();
        assertEquals(2, data.wrath(playerId));
        ItemStack stack = new ItemStack(Items.STICK);
        data.updateSummary(stack, playerId);
        assertEquals(2, LovinsWrathItem.getKillPoints(stack));
    }

    @Test
    void completingAndCancelingOneOrAllMilestonesUpdatesRewardsAndDelta() throws Exception {
        install("""
                {"initial_wrath":2,"growth_targets":[
                  {"id":"minecraft:zombie","kills":10,"wrath":3},
                  {"id":"minecraft:zombie","kills":20,"wrath":5},
                  {"id":"minecraft:skeleton","kills":5,"wrath":7}
                ]}
                """);
        var all = LovinsWrathConfig.growthTargets();
        var zombie = List.of(all.get(0));
        assertEquals(1, data.setMilestones(playerId, zombie, 10, true));
        assertEquals(5, data.wrath(playerId));
        assertEquals(0, data.setMilestones(playerId, zombie, 10, true));
        assertEquals(5, data.wrath(playerId));
        assertEquals(2, data.setMilestones(playerId, all, null, true));
        assertEquals(17, data.wrath(playerId));
        assertEquals(1, data.setMilestones(playerId, zombie, 10, false));
        assertEquals(14, data.wrath(playerId));
        var snap = data.snapshot(playerId);
        assertEquals(9, snap.getCompound("minecraft:zombie").getInt("kills"));
        assertFalse(snap.getCompound("minecraft:zombie").getCompound("claimed").getBoolean("10"));
        assertTrue(snap.getCompound("minecraft:zombie").getCompound("claimed").getBoolean("20"));
        assertEquals(3, data.recordKill(playerId, EntityType.ZOMBIE));
        assertEquals(17, data.wrath(playerId));
        assertEquals(3, data.setMilestones(playerId, all, null, false));
        assertEquals(2, data.wrath(playerId));
        assertEquals(0, data.completed(playerId));
        snap = data.snapshot(playerId);
        assertEquals(2, snap.size());
        assertEquals(0, snap.getCompound("minecraft:zombie").getInt("kills"));
        assertTrue(snap.getCompound("minecraft:zombie").getCompound("claimed").isEmpty());
        assertEquals(0, data.setMilestones(playerId, all, null, false));
        data = LovinsWrathSavedData.load(data.save(new net.minecraft.nbt.CompoundTag()));
        assertEquals(2, data.wrath(playerId));
        assertEquals(0, data.completed(playerId));
    }

    @Test
    void invalidServerConfigIsIgnoredAndSyncJsonIsCompact() throws Exception {
        install("{\"initial_wrath\":9,\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":2,\"wrath\":4}]}");
        String syncJson = LovinsWrathConfig.serverJson();
        assertFalse(syncJson.contains("\n"));
        LovinsWrathConfig.acceptServerConfig(syncJson);
        assertDoesNotThrow(() -> LovinsWrathConfig.acceptServerConfig("{broken"));
        assertDoesNotThrow(() -> LovinsWrathConfig.acceptServerConfig("[]"));
        assertEquals(9, LovinsWrathConfig.initialWrath());
    }

    @Test
    void saturatedWrathStillReportsMilestoneClaimed() throws Exception {
        install("""
                {"initial_wrath":2147483647,"growth_targets":[
                  {"id":"minecraft:zombie","kills":1,"wrath":5}
                ]}
                """);
        var result = data.recordKillWithResult(playerId, EntityType.ZOMBIE);
        assertTrue(result.claimed());
        assertEquals(5, result.reward());
        assertEquals(Integer.MAX_VALUE, data.wrath(playerId));
        assertEquals(1, data.completed(playerId));
    }

    @Test
    void cancelingWithoutProgressLeavesNoRecordBehind() throws Exception {
        install("{\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":10,\"wrath\":3}]}");
        var all = LovinsWrathConfig.growthTargets();
        UUID stranger = UUID.randomUUID();
        assertEquals(0, data.setMilestones(stranger, all, null, false));
        assertTrue(data.save(new net.minecraft.nbt.CompoundTag()).getList("records", 10).isEmpty());

        long version = data.version(playerId);
        assertEquals(0, data.setMilestones(playerId, all, 10, false));
        assertEquals(version, data.version(playerId));
        assertTrue(data.snapshot(playerId).isEmpty());
    }

    @Test
    void explicitReloadPreservesOldConfigOnFailureAndUpdatesOnSuccess() throws Exception {
        install("{\"initial_wrath\":7}");
        var path = java.nio.file.Path.of("test-lovins-wrath.json");
        try (var files = org.mockito.Mockito.mockStatic(java.nio.file.Files.class)) {
            files.when(() -> java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8))
                    .thenReturn("{broken");
            assertFalse(LovinsWrathConfig.reload(path));
            assertEquals(7, LovinsWrathConfig.initialWrath());
            files.when(() -> java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8))
                    .thenReturn("null");
            assertFalse(LovinsWrathConfig.reload(path));
            assertEquals(7, LovinsWrathConfig.initialWrath());
            files.when(() -> java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8))
                    .thenReturn("{\"initial_wrath\":3,\"block_irons_spells_damage\":true}");
            assertTrue(LovinsWrathConfig.reload(path));
            assertEquals(3, LovinsWrathConfig.initialWrath());
            assertTrue(LovinsWrathConfig.blockIronsSpellsDamage());
        }
    }

    @Test
    void unfinishedFilterRanksNextMilestoneCompletionAndHidesCompletedTiers() throws Exception {
        install("""
                {"growth_targets":[
                  {"id":"minecraft:skeleton","kills":100,"wrath":1},
                  {"id":"minecraft:zombie","kills":10,"wrath":1},
                  {"id":"minecraft:zombie","kills":100,"wrath":1},
                  {"id":"minecraft:slime","kills":1,"wrath":1}
                ]}
                """);
        data.setMilestones(playerId, List.of(LovinsWrathConfig.growthTargets().get(1)), 10, true);
        for (int i = 0; i < 60; i++) data.recordKill(playerId, EntityType.ZOMBIE);
        data.recordKill(playerId, EntityType.SLIME);
        var progress = data.snapshot(playerId);
        var compiled = com.luckgoose.goosecurios.client.LovinsWrathHuntRows.compileTargets(LovinsWrathConfig.growthTargets(), java.util.function.Function.identity());
        var pending = com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, java.util.Set.of(), "");
        assertEquals(List.of("minecraft:zombie", "minecraft:skeleton"), pending.stream().map(c -> c.target().key()).toList());
        assertEquals(List.of(100), com.luckgoose.goosecurios.client.LovinsWrathHuntRows
                .milestones(pending.get(0).target(), progress, 1).stream().map(LovinsWrathMilestones.Milestone::kills).toList());
        assertEquals(List.of("minecraft:zombie", "minecraft:slime"),
                com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 2, java.util.Set.of(), "")
                        .stream().map(c -> c.target().key()).toList());
    }

    @Test
    void pendingOrderUsesRatiosAndChangesWhenTheNextTierChanges() throws Exception {
        install("""
                {"growth_targets":[
                  {"id":"minecraft:skeleton","kills":100,"wrath":1},
                  {"id":"minecraft:zombie","kills":10,"wrath":1},
                  {"id":"minecraft:zombie","kills":100,"wrath":1},
                  {"id":"minecraft:slime","kills":10,"wrath":1}
                ]}
                """);
        for (int i = 0; i < 60; i++) data.recordKill(playerId, EntityType.SKELETON);
        for (int i = 0; i < 9; i++) data.recordKill(playerId, EntityType.ZOMBIE);
        var configured = LovinsWrathConfig.growthTargets();
        var compiled = com.luckgoose.goosecurios.client.LovinsWrathHuntRows.compileTargets(configured, java.util.function.Function.identity());
        var progress = data.snapshot(playerId);
        var rows = com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, java.util.Set.of(), "");
        assertEquals(List.of("minecraft:zombie", "minecraft:skeleton", "minecraft:slime"),
                rows.stream().map(c -> c.target().key()).toList());
        assertEquals(0.9D, com.luckgoose.goosecurios.client.LovinsWrathHuntRows.nextCompletion(rows.get(0).target(), progress));
        data.recordKill(playerId, EntityType.ZOMBIE);
        progress = data.snapshot(playerId);
        rows = com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, java.util.Set.of(), "");
        assertEquals(List.of("minecraft:skeleton", "minecraft:zombie", "minecraft:slime"),
                rows.stream().map(c -> c.target().key()).toList());
        assertEquals(configured, com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 0, java.util.Set.of(), "")
                .stream().map(com.luckgoose.goosecurios.client.LovinsWrathHuntRows.CompiledTarget::target).toList());
        var empty = new net.minecraft.nbt.CompoundTag();
        assertEquals(configured, com.luckgoose.goosecurios.client.LovinsWrathHuntRows.filterCompiledTargets(compiled, empty, 1, java.util.Set.of(), "")
                .stream().map(com.luckgoose.goosecurios.client.LovinsWrathHuntRows.CompiledTarget::target).toList());
    }

    @Test
    void loadedConfigAndRepeatedInitializationNeverAccessTheFilesystem() throws Exception {
        install("""
                {"initial_wrath":7,"growth_targets":[{"id":"minecraft:zombie","kills":2,"wrath":5}]}
                """);
        String revision = LovinsWrathConfig.revision();
        try (var files = org.mockito.Mockito.mockStatic(java.nio.file.Files.class)) {
            for (int i = 0; i < 1000; i++) {
                LovinsWrathConfig.load();
                assertEquals(7, LovinsWrathConfig.initialWrath());
                assertEquals(revision, LovinsWrathConfig.revision());
                assertEquals(1, LovinsWrathConfig.matchingGrowthTargets(EntityType.ZOMBIE).size());
                assertFalse(LovinsWrathConfig.serverJson().isEmpty());
            }
            files.verifyNoInteractions();
        }
    }

    @Test
    void additionUsesFlatValuesAndStacksWithMultiplication() throws Exception {
        install("""
                {"attribute_bonus":{"custom":[
                  {"id":"minecraft:generic.armor","operation":"addition",
                   "base_value":4,"per_wrath_value":0.5,"max_value":20},
                  {"id":"minecraft:generic.armor","operation":"multiply_base",
                   "base_percent":100,"per_wrath_percent":0}
                ]}}
                """);
        var attributes = LovinsWrathConfig.attributes();
        assertEquals(2, attributes.size());
        var additive = attributes.get(0);
        assertEquals(net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION, additive.modifier(10).getOperation());
        assertEquals(9.0D, additive.modifier(10).getAmount());
        assertEquals(20.0D, additive.modifier(100).getAmount());
        assertEquals("9.00", additive.format(additive.displayValue(10)));
        assertEquals("20.00", additive.formatLimit());
        assertEquals("100.00%", attributes.get(1).format(attributes.get(1).displayValue(10)));
        var player = new net.minecraft.world.entity.ai.attributes.AttributeMap(
                net.minecraft.world.entity.ai.attributes.AttributeSupplier.builder()
                        .add(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR, 0).build());
        var tag = new net.minecraft.nbt.CompoundTag();
        LovinsWrathAttributes.write(tag, attributes, 10, "addition-test");
        var modifiers = LovinsWrathAttributes.read(tag);
        player.addTransientAttributeModifiers(modifiers);
        assertEquals(18.0D, player.getValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR));
        player.removeAttributeModifiers(modifiers);
        assertEquals(0.0D, player.getValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR));
        String json = LovinsWrathConfig.serverJson();
        install(json);
        assertEquals(9.0D, LovinsWrathConfig.attributes().get(0).modifier(10).getAmount());
    }

    @Test
    void additionAliasDoesNotReusePercentageDefaults() throws Exception {
        install("""
                {"attribute_bonus":{"custom":[
                  {"id":"minecraft:generic.armor","operation":"add"},
                  {"id":"minecraft:generic.max_health","operation":"addition","base_value":4,"max_value":2}
                ]}}
                """);
        var attributes = LovinsWrathConfig.attributes();
        assertEquals(0.0D, attributes.get(0).modifier(100).getAmount());
        assertEquals(2.0D, attributes.get(1).modifier(0).getAmount());
    }

    @Test
    void additionAcceptsLegacyFieldsAndPreservesThemAcrossServerSync() throws Exception {
        install("""
                {"attribute_bonus":{"custom":[
                  {"id":"minecraft:generic.armor","operation":"addition",
                   "base_percent":0,"per_wrath_percent":1,"max_percent":1000}
                ]}}
                """);
        var attribute = LovinsWrathConfig.attributes().get(0);
        assertEquals(1.0D, attribute.modifier(1).getAmount());
        assertEquals(1000.0D, attribute.modifier(2000).getAmount());
        assertEquals("1.00", attribute.format(attribute.displayValue(1)));
        assertEquals("1000.00", attribute.formatLimit());
        String json = LovinsWrathConfig.serverJson();
        install("{}");
        LovinsWrathConfig.acceptServerConfig(json);
        assertEquals(1.0D, LovinsWrathConfig.attributes().get(0).modifier(1).getAmount());
        assertEquals(1000.0D, LovinsWrathConfig.attributes().get(0).scale().limit());
    }

    @Test
    void explicitValueFieldsOverrideLegacyFieldsIncludingZeroAndUnlimited() throws Exception {
        install("""
                {"attribute_bonus":{"custom":[
                  {"id":"minecraft:generic.armor","operation":"addition",
                   "base_percent":99,"per_wrath_percent":99,"max_percent":1,
                   "base_value":0,"per_wrath_value":2,"max_value":-1},
                  {"id":"minecraft:generic.max_health","operation":"multiply_base"}
                ]}}
                """);
        var attributes = LovinsWrathConfig.attributes();
        assertEquals(4.0D, attributes.get(0).modifier(2).getAmount());
        assertFalse(attributes.get(0).scale().hasLimit());
        assertEquals(15.0D, attributes.get(1).modifier(1).getAmount());
    }

    private Field cached;
    private Object previous;
    private LovinsWrathSavedData data;
    private UUID playerId;

    @BeforeEach
    void setUp() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        cached = LovinsWrathConfig.class.getDeclaredField("cachedConfig");
        cached.setAccessible(true);
        previous = cached.get(null);
        LovinsWrathConfig.clearServerConfig();
        data = new LovinsWrathSavedData();
        playerId = UUID.randomUUID();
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
        assertEquals(0, data.recordKill(playerId, EntityType.SKELETON));
        assertNull(stack.getTag());
        assertFalse(data.isDirty());
        data.updateSummary(stack, playerId);
        var beforeKill = stack.copy();
        assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        assertFalse(data.updateSummary(stack, playerId));
        assertTrue(ItemStack.matches(beforeKill, stack));
        assertEquals(3, LovinsWrathItem.getKillPoints(stack));
        assertEquals(5, data.recordKill(playerId, EntityType.ZOMBIE));
        data.updateSummary(stack, playerId);
        assertEquals(8, LovinsWrathItem.getKillPoints(stack));
        assertEquals(1, LovinsWrathItem.getCompletedMilestones(stack));
        ItemStack completed = stack.copy();
        var saved = data.save(new net.minecraft.nbt.CompoundTag());
        data.setDirty(false);
        for (int i = 0; i < 10; i++) {
            assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        }
        assertEquals(8, LovinsWrathItem.getKillPoints(stack));
        assertFalse(data.isDirty());
        assertEquals(saved, data.save(new net.minecraft.nbt.CompoundTag()));
        assertTrue(ItemStack.matches(completed, stack), "Completed hunts must not trigger Curios NBT synchronization");
    }

    @Test
    void oldItemProgressIsNotImportedAndRemovedTargetsDoNotCountAsCompleted() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":1,"wrath":2}]}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        stack.getOrCreateTag().putInt(LovinsWrathItem.NBT_KILL_POINTS, 99);
        stack.getOrCreateTag().putInt("LovinsWrathKills", 100);
        stack.getOrCreateTag().put("LovinsWrathMilestones", new net.minecraft.nbt.CompoundTag());
        assertEquals(2, data.recordKill(playerId, EntityType.ZOMBIE));
        data.updateSummary(stack, playerId);
        assertEquals(2, LovinsWrathItem.getKillPoints(stack));
        assertFalse(stack.getTag().contains("LovinsWrathKills"));
        assertFalse(stack.getTag().contains("LovinsWrathMilestones"));
        assertEquals(1, LovinsWrathItem.getCompletedMilestones(stack));
        install("{}");
        data.updateSummary(stack, playerId);
        assertEquals(0, LovinsWrathItem.getCompletedMilestones(stack));
        assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        assertEquals(0, LovinsWrathItem.getKillPoints(stack));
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
            assertEquals(2, data.recordKill(playerId, EntityType.ZOMBIE));
            var exactProgress = data.snapshot(playerId).getCompound("minecraft:zombie").copy();
            assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
            assertEquals(4, data.recordKill(playerId, EntityType.ZOMBIE));
            assertEquals(exactProgress, data.snapshot(playerId).getCompound("minecraft:zombie"));
            data.updateSummary(stack, playerId);
            ItemStack completed = stack.copy();
            assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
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
        assertEquals(2, data.recordKill(playerId, EntityType.ZOMBIE));
        install("""
                {"growth_targets":[
                  {"id":"minecraft:zombie","kills":1,"wrath":99},
                  {"id":"minecraft:zombie","kills":3,"wrath":5}
                ]}
                """);
        assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        assertEquals(5, data.recordKill(playerId, EntityType.ZOMBIE));
        assertEquals(104, data.wrath(playerId));
        assertEquals(3, LovinsWrathMilestones.kills(data.snapshot(playerId), "minecraft:zombie"));
    }

    @Test
    void rewardRefreshesAttributeSnapshotWithoutWaitingForAnItemTick() throws Exception {
        install("""
                {"growth_targets":[{"id":"minecraft:zombie","kills":1,"wrath":5}],
                 "attribute_bonus":{"custom":[{"id":"minecraft:generic.max_health","base_percent":25,"per_wrath_percent":10}]}}
                """);
        ItemStack stack = new ItemStack(Items.STICK);
        assertTrue(LovinsWrathItem.needsAttributeRefresh(stack));
        data.updateSummary(stack, playerId);
        assertFalse(LovinsWrathItem.needsAttributeRefresh(stack));
        var previous = stack.getTag().copy();
        assertEquals(5, data.recordKill(playerId, EntityType.ZOMBIE));
        data.updateSummary(stack, playerId);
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

    @Test
    void progressFollowsPlayerAcrossRingsDeathAndWorldReload() throws Exception {
        install("""
                {"initial_wrath":3,"growth_targets":[{"id":"minecraft:zombie","kills":2,"wrath":5}]}
                """);
        ItemStack firstRing = new ItemStack(Items.STICK);
        data.updateSummary(firstRing, playerId);
        data.recordKill(playerId, EntityType.ZOMBIE);
        ItemStack replacementRing = new ItemStack(Items.STICK);
        data.updateSummary(replacementRing, playerId);
        // A new player entity after death still uses the same persistent UUID.
        var saved = data.save(new net.minecraft.nbt.CompoundTag());
        var bytes = new java.io.ByteArrayOutputStream();
        net.minecraft.nbt.NbtIo.write(saved, new java.io.DataOutputStream(bytes));
        data = LovinsWrathSavedData.load(net.minecraft.nbt.NbtIo.read(new java.io.DataInputStream(
                new java.io.ByteArrayInputStream(bytes.toByteArray()))));
        assertEquals(5, data.recordKill(playerId, EntityType.ZOMBIE));
        data.updateSummary(replacementRing, playerId);
        assertEquals(8, LovinsWrathItem.getKillPoints(replacementRing));
        assertEquals(1, LovinsWrathItem.getCompletedMilestones(replacementRing));
        UUID otherPlayer = UUID.randomUUID();
        data.updateSummary(replacementRing, otherPlayer);
        assertEquals(3, LovinsWrathItem.getKillPoints(replacementRing));
        assertEquals(0, LovinsWrathItem.getCompletedMilestones(replacementRing));
        data.updateSummary(firstRing, playerId);
        assertEquals(8, LovinsWrathItem.getKillPoints(firstRing));
        assertEquals(0, data.recordKill(playerId, EntityType.ZOMBIE));
        assertEquals(2, data.save(new net.minecraft.nbt.CompoundTag()).getList("records", 10).size());
    }

    @Test
    void deltaContainsOnlyChangedTargetAndCoalescesRepeatedKills() throws Exception {
        install("""
                {"growth_targets":[
                  {"id":"minecraft:zombie","kills":100,"wrath":5},
                  {"id":"minecraft:skeleton","kills":100,"wrath":5}
                ]}
                """);
        data.recordKill(playerId, EntityType.SKELETON);
        long baseline = data.version(playerId);
        for (int i = 0; i < 10; i++) {
            data.recordKill(playerId, EntityType.ZOMBIE);
        }
        var snap = data.snapshot(playerId);
        assertEquals(2, snap.size());
        assertEquals(10, snap.getCompound("minecraft:zombie").getInt("kills"));
        assertEquals(1, snap.getCompound("minecraft:skeleton").getInt("kills"));
        assertTrue(data.version(playerId) > baseline);
    }
}
