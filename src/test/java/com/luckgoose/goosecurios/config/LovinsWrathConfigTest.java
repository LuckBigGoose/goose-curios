package com.luckgoose.goosecurios.config;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LovinsWrathConfigTest {
    @Test
    void parsesAndSortsMilestonesForEachTarget() {
        var targets = LovinsWrathConfig.parseGrowthTargets(List.of(
                JsonParser.parseString("""
                        {"id":"minecraft:zombie","kills":10,"wrath":5}
                        """),
                JsonParser.parseString("""
                        {"id":"minecraft:zombie","kills":3,"wrath":1}
                        """),
                JsonParser.parseString("""
                        {"id":"#minecraft:skeletons","kills":20,"wrath":7}
                        """)));
        assertEquals(2, targets.size());
        assertEquals("minecraft:zombie", targets.get(0).key());
        assertEquals(3, targets.get(0).milestones().get(0).kills());
        assertEquals(10, targets.get(0).milestones().get(1).kills());
        assertEquals("#minecraft:skeletons", targets.get(1).key());
    }

    @Test
    void nonObjectEntriesAreSafelyIgnoredWithoutBreakingValidTargets() {
        var targets = LovinsWrathConfig.parseGrowthTargets(List.of(
                JsonParser.parseString("\"minecraft:zombie\""),
                JsonParser.parseString("{\"id\":\"minecraft:wither\",\"kills\":1,\"wrath\":25}")));
        assertEquals(1, targets.size());
        assertEquals("minecraft:wither", targets.get(0).key());
        assertEquals(25, targets.get(0).milestones().get(0).wrath());
    }

    @Test
    void invalidAndDuplicateMilestonesDoNotBreakValidOnes() {
        var targets = LovinsWrathConfig.parseGrowthTargets(List.of(
                JsonParser.parseString("""
                        {"id":"minecraft:zombie","kills":2,"wrath":3}
                        """),
                JsonParser.parseString("""
                        {"id":"minecraft:zombie","kills":2,"wrath":99}
                        """),
                JsonParser.parseString("""
                        {"id":"minecraft:skeleton","kills":0,"wrath":3}
                        """),
                JsonParser.parseString("""
                        {"id":"minecraft:skeleton","kills":1.5,"wrath":3}
                        """),
                JsonParser.parseString("null")));
        assertEquals(1, targets.size());
        assertEquals(1, targets.get(0).milestones().size());
        assertEquals(3, targets.get(0).milestones().get(0).wrath());
    }

    @Test
    void preparingConfigDoesNotResolveAttributesBeforeModRegistration() throws Exception {
        var bonus = new Gson().fromJson("{\"mode\":\"all\"}", LovinsWrathConfig.AttributeBonus.class);
        var prepare = bonus.getClass().getDeclaredMethod("prepare");
        prepare.setAccessible(true);
        prepare.invoke(bonus);
        var attributes = bonus.getClass().getDeclaredField("attributes");
        attributes.setAccessible(true);
        assertNull(attributes.get(bonus));
        assertTrue(bonus.attributes().isEmpty());
    }

    @Test
    void absentNullAndEmptyCustomListsNeverGrantImplicitAttributes() throws Exception {
        for (String json : List.of("{}", "{\"custom\":null}", "{\"custom\":[]}",
                "{\"mode\":\"all\",\"blacklist\":[],\"base_percent\":1000}")) {
            var bonus = new Gson().fromJson(json, LovinsWrathConfig.AttributeBonus.class);
            var prepare = bonus.getClass().getDeclaredMethod("prepare");
            prepare.setAccessible(true);
            prepare.invoke(bonus);
            assertTrue(bonus.attributes().isEmpty(), json);
        }
    }

    @Test
    void omittedGrowthAndAttributeSettingsStayEmpty() throws Exception {
        Class<?> type = Class.forName(LovinsWrathConfig.class.getName() + "$ConfigData");
        var prepare = type.getDeclaredMethod("prepare");
        prepare.setAccessible(true);
        var attributeBonus = type.getDeclaredField("attribute_bonus");
        attributeBonus.setAccessible(true);
        var growthTargets = type.getDeclaredField("growthTargets");
        growthTargets.setAccessible(true);
        for (String json : List.of("{}", "{\"attribute_bonus\":null,\"growth_targets\":null}",
                "{\"attribute_bonus\":{\"custom\":[]},\"growth_targets\":[]}")) {
            Object config = new Gson().fromJson(json, type);
            prepare.invoke(config);
            assertTrue(((LovinsWrathConfig.AttributeBonus) attributeBonus.get(config)).attributes().isEmpty(), json);
            assertTrue(((List<?>) growthTargets.get(config)).isEmpty(), json);
        }
    }

    @Test
    void onlyExplicitlyListedAttributesResolve() throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var bonus = new Gson().fromJson("""
                {"mode":"all","blacklist":["minecraft:generic.max_health"],"custom":[
                  {"id":"minecraft:generic.max_health","base_percent":25},
                  {"id":"goose_curios:missing_attribute"},
                  null
                ]}
                """, LovinsWrathConfig.AttributeBonus.class);
        var prepare = bonus.getClass().getDeclaredMethod("prepare");
        prepare.setAccessible(true);
        prepare.invoke(bonus);
        var attributes = bonus.attributes();
        assertEquals(1, attributes.size());
        assertEquals("minecraft:generic.max_health", attributes.get(0).id().toString());
        assertEquals(25.0D, attributes.get(0).scale().basePercent());
        assertFalse(attributes.stream().anyMatch(attribute -> attribute.id().toString().equals("minecraft:generic.attack_damage")));

        var targets = LovinsWrathConfig.parseGrowthTargets(List.of(
                JsonParser.parseString("{\"id\":\"minecraft:zombie\",\"kills\":10,\"wrath\":5}")));
        assertTrue(targets.get(0).matches(net.minecraft.world.entity.EntityType.ZOMBIE));
        assertFalse(targets.get(0).matches(net.minecraft.world.entity.EntityType.SKELETON));
    }
}
