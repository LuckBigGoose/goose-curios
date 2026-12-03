package com.luckgoose.goosecurios.compat.malum;

import com.luckgoose.goosecurios.compat.malum.UndertakerState.Instance;
import com.luckgoose.goosecurios.compat.malum.UndertakerState.Params;
import com.luckgoose.goosecurios.compat.malum.UndertakerState.SpiritChainKind;
import com.luckgoose.goosecurios.network.UndertakerFxPacket;
import com.luckgoose.goosecurios.network.UndertakerSweepPacket;
import com.luckgoose.goosecurios.network.UndertakerSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.CombatRules;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class UndertakerLanternTest {

    private final Params params = Params.defaults();

    @Test
    void livingSoulExtractionAppliesToAllCreaturesSolelyByEightPercentMaxHealth() {
        Instance inst = new Instance();
        UUID zombieId = UUID.randomUUID();
        UUID bossId = UUID.randomUUID();

        assertFalse(inst.onScytheHitTarget(zombieId, 1.0D, 20.0D, 10L, params).triggered());
        var zombieExtract = inst.onScytheHitTarget(zombieId, 1.0D, 20.0D, 20L, params);
        assertTrue(zombieExtract.triggered());
        assertEquals(2, zombieExtract.spiritsToSpawn());
        assertTrue(inst.didExtractFromTargetOnTick(zombieId, 20L));
        assertFalse(inst.didExtractFromTargetOnTick(zombieId, 21L));

        for (int i = 0; i < 6; i++) {
            var res = inst.onScytheHitTarget(bossId, 5.0D, 500.0D, 100L + i * 10L, params);
            assertFalse(res.triggered());
        }
        var bossExtract = inst.onScytheHitTarget(bossId, 10.0D, 500.0D, 170L, params);
        assertTrue(bossExtract.triggered());
        assertEquals(2, bossExtract.spiritsToSpawn());

        assertFalse(inst.onScytheHitTarget(bossId, 50.0D, 500.0D, 172L, params).triggered());
        assertTrue(inst.onScytheHitTarget(bossId, 50.0D, 500.0D, 180L, params).triggered());
    }

    @Test
    void spiritPickupCadenceAndArmorPenetrationMatchVanillaCombatRules() {
        Instance inst = new Instance();
        for (int i = 1; i <= 10; i++) {
            inst.onCollectSpirit(params);
        }
        assertEquals(8, inst.cadenceStacks());
        assertEquals(0.64D, inst.currentAttackSpeedBonus(params), 1.0E-5D);
        assertEquals(0.60D, inst.currentArmorPenetration(params), 1.0E-5D);

        float raw = 24.0F;
        float armor = 20.0F;
        float toughness = 8.0F;
        double pen = inst.currentArmorPenetration(params);
        float expectedPostArmor = CombatRules.getDamageAfterAbsorb(
                raw, (float) (armor * (1.0D - pen)), (float) (toughness * (1.0D - pen)));
        float adjustedPreArmor = UndertakerState.applyArmorPenetrationToPreArmorDamage(raw, armor, toughness, pen);
        float actualPostArmor = CombatRules.getDamageAfterAbsorb(adjustedPreArmor, armor, toughness);
        assertEquals(expectedPostArmor, actualPostArmor, 1.0E-3F);

        for (int t = 0; t < params.cadenceDurationTicks(); t++) {
            inst.tick(t);
        }
        assertEquals(0, inst.cadenceStacks());
        assertEquals(0.0D, inst.currentAttackSpeedBonus(params), 1.0E-5D);
        assertEquals(0.0D, inst.currentArmorPenetration(params), 1.0E-5D);
    }

    @Test
    void allNineMalumSpiritsHaveDistinctMappingsAndDetonationEvaluations() {
        // Distinct 1-to-1 mapping for all 9 Malum spirit types
        assertEquals(SpiritChainKind.WICKED, SpiritChainKind.fromSpiritIdentifier("wicked"));
        assertEquals(SpiritChainKind.SACRED, SpiritChainKind.fromSpiritIdentifier("sacred"));
        assertEquals(SpiritChainKind.ARCANE, SpiritChainKind.fromSpiritIdentifier("arcane"));
        assertEquals(SpiritChainKind.INFERNAL, SpiritChainKind.fromSpiritIdentifier("infernal"));
        assertEquals(SpiritChainKind.EARTHEN, SpiritChainKind.fromSpiritIdentifier("earthen"));
        assertEquals(SpiritChainKind.AERIAL, SpiritChainKind.fromSpiritIdentifier("aerial"));
        assertEquals(SpiritChainKind.AQUEOUS, SpiritChainKind.fromSpiritIdentifier("aqueous"));
        assertEquals(SpiritChainKind.ELDRITCH, SpiritChainKind.fromSpiritIdentifier("eldritch"));
        assertEquals(SpiritChainKind.UMBRAL, SpiritChainKind.fromSpiritIdentifier("umbral"));

        // 1. Wicked: 2 spirits on 1 stack -> 3 stacks (-45% armor, +24% damage taken)
        var wicked = UndertakerState.evaluateWickedChain(2, 1, 20.0D, params);
        assertEquals(30.0F, wicked.burstDamage(), 1.0E-4F);
        assertEquals(3, wicked.stacksAdded());
        assertEquals(0.45D, wicked.totalArmorReduction(), 1.0E-5D);
        assertEquals(0.24D, wicked.totalVulnerability(), 1.0E-5D);

        // 2. Sacred: heals 5% Max HP + 2.0 per spirit, caps target % HP damage at 90 per spirit
        var sacred = UndertakerState.evaluateSacredChain(2, 40.0D, 20000.0D, params);
        assertEquals(8.0F, sacred.playerHeal(), 1.0E-4F);
        assertEquals(2, sacred.cleanseCount());
        assertEquals(180.0F, sacred.targetRadiantDamage(), 1.0E-4F);

        // 3. Arcane: (6 + 20 * 1.65) * 3 = 117
        var arcane = UndertakerState.evaluateArcaneChain(3, 20.0D, params);
        assertEquals(117.0F, arcane.bombardDamage(), 1.0E-4F);

        // 4. Infernal: 20 * 1.10 * 2 = 44 base + burning target missing 400 HP * 3% = 12 * 2 = 24 -> 68
        var infernal = UndertakerState.evaluateInfernalChain(2, 20.0D, 600.0D, 1000.0D, true, params);
        assertEquals(68.0F, infernal.totalDamage(), 1.0E-4F);
        assertEquals(12, infernal.burnSeconds());

        // 5. Earthen: 20 * 0.90 * 2 = 36 dmg, shield = 40 * 8% * 2 = 6.4 (cap 40 * 40% = 16.0)
        var earthen = UndertakerState.evaluateEarthenChain(2, 20.0D, 40.0D, params);
        assertEquals(36.0F, earthen.quakeDamage(), 1.0E-4F);
        assertEquals(6.4F, earthen.shieldGrant(), 1.0E-4F);
        assertEquals(16.0F, earthen.maxShieldCap(), 1.0E-4F);

        // 6. Aerial: 20 * 0.85 * 2 = 34 dmg, +24% speed at 2 stacks
        var aerial = UndertakerState.evaluateAerialChain(2, 0, 20.0D, params);
        assertEquals(34.0F, aerial.galeDamage(), 1.0E-4F);
        assertEquals(2, aerial.newSpeedStacks());
        assertEquals(0.24D, aerial.totalSpeedBonus(), 1.0E-5D);

        // 7. Aqueous: 20 * 0.80 * 2 = 32 dmg, -30% enemy attack & speed at 2 stacks
        var aqueous = UndertakerState.evaluateAqueousChain(2, 0, 20.0D, params);
        assertEquals(32.0F, aqueous.tideDamage(), 1.0E-4F);
        assertEquals(2, aqueous.newChillStacks());
        assertEquals(0.30D, aqueous.weakenSlowRatio(), 1.0E-5D);

        // 8. Eldritch: 20 * 1.25 * 2 = 50 dmg, 100t Silence/Wither/Echoing Arcana
        var eldritch = UndertakerState.evaluateEldritchChain(2, 20.0D, params);
        assertEquals(50.0F, eldritch.eldritchDamage(), 1.0E-4F);
        assertEquals(100, eldritch.effectDurationTicks());

        // 9. Umbral: (20 * 2.20 + min(160, 1000 * 0.04)) * 1 = 44 + 40 = 84 dmg
        var umbral = UndertakerState.evaluateUmbralChain(1, 20.0D, 1000.0D, params);
        assertEquals(84.0F, umbral.umbralDamage(), 1.0E-4F);
        assertEquals(100, umbral.effectDurationTicks());

        // Host Devour
        var devour = UndertakerState.evaluateHostDevour(1000.0D, 0, params);
        assertEquals(25.0F, devour.healAmount(), 1.0E-4F);
        assertEquals(1, devour.newFrenzyStacks());
    }

    @Test
    void networkPacketsLangCopyForAllNineSpiritsAndTextureAreValid() throws Exception {
        FriendlyByteBuf buf1 = new FriendlyByteBuf(Unpooled.buffer());
        UndertakerSyncPacket syncIn = new UndertakerSyncPacket(true, 5, 8, 110, 160, 0.40F, 0.375F);
        UndertakerSyncPacket.encode(syncIn, buf1);
        assertEquals(syncIn, UndertakerSyncPacket.decode(buf1));

        FriendlyByteBuf buf2 = new FriendlyByteBuf(Unpooled.buffer());
        UndertakerFxPacket fxIn = new UndertakerFxPacket(
                UndertakerFxPacket.Kind.SPIRIT_ATTRACT, 10.5D, 64.2D, -22.8D, 1.0F, 0xFF66CC, 42, 7);
        UndertakerFxPacket.encode(fxIn, buf2);
        assertEquals(fxIn, UndertakerFxPacket.decode(buf2));

        FriendlyByteBuf buf3 = new FriendlyByteBuf(Unpooled.buffer());
        UndertakerSweepPacket sweepIn = new UndertakerSweepPacket(0.95F);
        UndertakerSweepPacket.encode(sweepIn, buf3);
        assertEquals(0.95F, UndertakerSweepPacket.decode(buf3).clientChargeScale(), 1.0E-5F);

        Path langDir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(langDir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(langDir.resolve("en_us.json")));
        var zhKeys = zh.keySet().stream().filter(k -> k.contains("undertaker")).collect(Collectors.toSet());
        var enKeys = en.keySet().stream().filter(k -> k.contains("undertaker")).collect(Collectors.toSet());
        assertEquals(zhKeys, enKeys);

        // Verify all 9 spirit tooltip keys exist
        for (String s : new String[]{"wicked", "sacred", "arcane", "infernal", "earthen", "aerial", "aqueous", "eldritch", "umbral"}) {
            assertTrue(zhKeys.contains("tooltip.goose_curios.undertaker.spirit." + s), "Missing spirit tooltip: " + s);
        }

        for (String key : zhKeys) {
            String zv = zh.get(key).getAsString();
            String ev = en.get(key).getAsString();
            assertFalse(zv.isBlank(), key);
            assertFalse(ev.isBlank(), key);
            assertFalse(zv.contains("滑步"), "Should not mention 滑步 in " + key);
            assertFalse(zv.contains("命中"), "Combo hit trigger should be removed in " + key);
            assertEquals(zv.split("%s", -1).length, ev.split("%s", -1).length, "Placeholder mismatch in " + key);
        }

        Path texPath = Path.of("src/main/resources/assets/goose_curios/textures/item/undertaker_lantern.png");
        BufferedImage img = ImageIO.read(texPath.toFile());
        assertEquals(32, img.getWidth());
        assertEquals(384, img.getHeight());
    }
}
