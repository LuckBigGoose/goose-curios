package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.client.CrosshairHudLayout;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.Params;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.PlayerData;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.Tier;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ThousandMasksPlaybookTest {

    private final Params params = Params.defaults();

    @AfterEach
    void cleanup() {
        PlaybookState.clearAll();
    }

    @Test
    void twoStyleAlternationCapsAtTierSWhileThreeStyleRotationReachesTierSS() {
        PlayerData data = new PlayerData();
        long tick = 100L;

        // Cold open with SlashBlade: 1st mask lit, Tier NONE (1.00x)
        var h1 = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.NONE, h1.tierAfterHit());
        assertEquals(1.00F, h1.damageMultiplier(), 1.0E-4F);
        assertEquals(1, data.litCount());

        // Swap to TACZ -> B (+15%)
        tick += 10L;
        var h2 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 500.0F, 10000.0F, 1, tick, params);
        assertTrue(h2.variationTriggered());
        assertEquals(Tier.B, h2.tierAfterHit());
        assertEquals(1.15F, h2.damageMultiplier(), 1.0E-4F);
        assertEquals(2, data.litCount());

        // Alternate back to SlashBlade -> A (+25%)
        tick += 10L;
        var h3 = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.A, h3.tierAfterHit());
        assertEquals(1.25F, h3.damageMultiplier(), 1.0E-4F);

        // Alternate back to TACZ -> S (+40%), and further 2-style ping-pong stays capped at S!
        tick += 10L;
        var h4 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.S, h4.tierAfterHit());
        assertEquals(1.40F, h4.damageMultiplier(), 1.0E-4F);

        tick += 10L;
        var h5 = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.S, h5.tierAfterHit());
        assertEquals(2, data.litCount());

        // Introduce 3rd distinct style (Iron's Spells): recent 3 acts are [TACZ, SLASHBLADE, IRONS_SPELLS] -> unlocks SS (+70%)!
        tick += 10L;
        var h6 = PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.SS, h6.tierAfterHit());
        assertEquals(1.70F, h6.damageMultiplier(), 1.0E-4F);
        assertEquals(3, data.litCount());

        // Continuing 3-style rotation (TACZ -> [SLASHBLADE, IRONS_SPELLS, TACZ]) keeps SS (+70%)
        tick += 10L;
        var h7 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.SS, h7.tierAfterHit());

        // Reverting to 2-style ping-pong (IRONS_SPELLS -> [IRONS_SPELLS, TACZ, IRONS_SPELLS]) drops ceiling back to S!
        tick += 10L;
        var h8 = PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 500.0F, 10000.0F, 1, tick, params);
        assertEquals(Tier.S, h8.tierAfterHit());
    }

    @Test
    void fourStylesTriggerGrandFinaleAndSixSecondFatigueImmuneEncoreBeforeSettlingToS() {
        PlayerData data = new PlayerData();
        long tick = 200L;

        PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 1000.0F, 20000.0F, 10, tick, params);
        tick += 8L;
        PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 400.0F, 20000.0F, 10, tick, params);
        tick += 8L;
        PlaybookState.onActiveHit(data, CombatStyle.GOETY_FOCUS, 300.0F, 20000.0F, 10, tick, params);
        tick += 8L;

        // 4th distinct style lights the 4th mask -> triggers SSS Grand Finale (1000 * 1.2 = 1200 burst) & 120t Encore!
        var finaleHit = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 250.0F, 20000.0F, 10, tick, params);
        assertTrue(finaleHit.finaleTriggered());
        assertEquals(Tier.SSS, finaleHit.tierAfterHit());
        assertEquals(2.00F, finaleHit.damageMultiplier(), 1.0E-4F);
        assertEquals(1200.0F, finaleHit.finaleBurstDamage(), 1.0E-3F);
        assertTrue(data.isEncoreActive(tick));

        // Spamming TACZ continuously for 5 seconds (100 ticks > 4 acts) during Encore: zero Aesthetic Fatigue, stays 2.00x!
        for (int i = 1; i <= 10; i++) {
            long shotTick = tick + i * 10L;
            assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.TACZ, shotTick, params));
            var encoreShot = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 250.0F, 20000.0F, 10, shotTick, params);
            assertFalse(encoreShot.fatigued());
            assertEquals(2.00F, encoreShot.damageMultiplier(), 1.0E-4F);
        }

        // Encore expires at tick + 120: gently settles to Tier S (+40%), resets masks to current style (1/4)
        long endTick = tick + params.encoreDurationTicks();
        assertTrue(PlaybookState.tick(data, endTick, params));
        assertFalse(data.isEncoreActive(endTick));
        assertEquals(Tier.S, data.tier());
        assertEquals(1, data.litCount());
        assertEquals(CombatStyle.TACZ, data.currentStyle());
    }

    @Test
    void multiHitWithinActWindowNeverFatiguesWhileOverstayingAppliesFatigueDamagePenalty() {
        PlayerData data = new PlayerData();
        long start = 500L;

        // 12 shotgun pellets or rapid hits within the 24-tick (1.2s) Act 1 window: all count as Act 1!
        for (int p = 0; p < 12; p++) {
            var res = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 80.0F, 5000.0F, 2, start + p, params);
            assertFalse(res.fatigued());
            assertEquals(1, data.sameStyleActs());
        }
        assertEquals(48 - 11, data.remainingPatienceTicks(start + 11L, params));

        // At +24 ticks: enters Grace Act 2 (still 100% damage, 24 ticks of patience left)
        long act2Tick = start + 24L;
        assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.TACZ, act2Tick, params));
        var act2 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 80.0F, 5000.0F, 2, act2Tick, params);
        assertFalse(act2.fatigued());
        assertEquals(2, data.sameStyleActs());
        assertEquals(24, data.remainingPatienceTicks(act2Tick, params));
        assertEquals(1.00F, act2.damageMultiplier(), 1.0E-4F);

        // At +48 ticks: enters Act 3 -> Fatigue stack 1 (0.75x damage)
        long act3Tick = start + 48L;
        assertTrue(PlaybookState.wouldHitBeFatigued(data, CombatStyle.TACZ, act3Tick, params));
        var act3 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 80.0F, 5000.0F, 2, act3Tick, params);
        assertTrue(act3.fatigued());
        assertEquals(0.75F, act3.damageMultiplier(), 1.0E-4F);

        // Act 4 -> 0.50x; Act 5 & Act 6 -> clamped at 0.25x floor
        var act4 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 80.0F, 5000.0F, 2, start + 72L, params);
        assertEquals(0.50F, act4.damageMultiplier(), 1.0E-4F);
        var act6 = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 80.0F, 5000.0F, 2, start + 120L, params);
        assertEquals(0.25F, act6.damageMultiplier(), 1.0E-4F);

        // Switching style immediately clears Fatigue and triggers Variation!
        assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.VANILLA_MELEE, start + 128L, params));
        var recovery = PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 200.0F, 5000.0F, 2, start + 128L, params);
        assertFalse(recovery.fatigued());
        assertTrue(recovery.variationTriggered());
        assertEquals(1, data.sameStyleActs());
        assertEquals(Tier.B, recovery.tierAfterHit());
    }

    @Test
    void spotlightEchoCompensatesWeakSecondaryStylesWithoutExponentialFeedbackOrOverkillCheese() {
        PlayerData data = new PlayerData();

        // Cheese guard: hitting a 50 HP zombie for 999,999 raw overkill caps sample at 50 * 2.0 = 100
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 999_999.0F, 50.0F, 1, 10L, params);
        assertEquals(100.0F, data.currentPeakRawDamage(10L), 1.0E-3F);

        // Against a 10,000 HP Boss: main style hits for 1,000 raw damage -> peak becomes 1,000
        PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 1000.0F, 10000.0F, 99, 20L, params);
        assertEquals(1000.0F, data.currentPeakRawDamage(20L), 1.0E-3F);

        // Swap to unupgraded Goety wand (only 40 raw damage) -> reaches Tier S (40% floor = 400 target damage)
        var swap = PlaybookState.onActiveHit(data, CombatStyle.GOETY_FOCUS, 40.0F, 10000.0F, 99, 30L, params);
        assertEquals(Tier.S, swap.tierAfterHit());
        assertEquals(400.0F, swap.echoFloorTargetDamage(), 1.0E-3F);

        // Actual dealt damage after 1.40x multiplier is 56 -> Spotlight Echo fills 400 - 56 = 344!
        float echo = PlaybookState.computeSpotlightEchoDamage(swap.echoFloorTargetDamage(), 56.0F, 10000.0F, params);
        assertEquals(344.0F, echo, 1.0E-3F);

        // Strong dual-spec hit already dealing 900 (> 400 floor) receives 0 extra Echo (no double-dipping)
        assertEquals(0.0F, PlaybookState.computeSpotlightEchoDamage(400.0F, 900.0F, 10000.0F, params), 1.0E-4F);

        // Target Max HP cap: against a 200 HP mob, 25% Max HP cap clamps 344 echo to 50
        assertEquals(50.0F, PlaybookState.computeSpotlightEchoDamage(400.0F, 10.0F, 200.0F, params), 1.0E-3F);
    }

    @Test
    void meleeSwingTokenDebounceAndIdleDecayBehaveCleanly() {
        PlayerData data = new PlayerData();
        data.recordValidMeleeSwing(100L, 5);
        assertTrue(data.hasValidMeleeSwing(101L));
        assertTrue(data.consumeValidMeleeSwing(101L, 99)); // Works even if primary target dodged and cleave hit #99
        assertFalse(data.consumeValidMeleeSwing(101L, 5)); // Single-use token blocks passive Moonstone procs

        // Available style fallback clamp
        assertEquals(2, CombatStyleAvailability.resolveEffectiveFinaleTarget(4, 2));
        assertEquals(4, CombatStyleAvailability.resolveEffectiveFinaleTarget(4, 6));

        // Idle decay steps down after 160 ticks every 40 ticks
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 1000.0F, 1, 200L, params);
        PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 100.0F, 1000.0F, 1, 210L, params);
        PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 100.0F, 1000.0F, 1, 220L, params);
        assertEquals(Tier.S, data.tier());

        assertFalse(PlaybookState.tick(data, 220L + 159L, params));
        assertTrue(PlaybookState.tick(data, 220L + 160L, params)); // S -> A
        assertEquals(Tier.A, data.tier());
        assertTrue(PlaybookState.tick(data, 220L + 200L, params)); // A -> B
        assertEquals(Tier.B, data.tier());
        assertTrue(PlaybookState.tick(data, 220L + 240L, params)); // B -> NONE & full reset
        assertEquals(Tier.NONE, data.tier());
        assertNull(data.currentStyle());
    }

    @Test
    void packetsRoundTripAndAssetsAndTranslationsAreValid() throws Exception {
        int packed = PlaybookSyncPacket.packLitStyles(4, idx -> switch (idx) {
            case 0 -> CombatStyle.SLASHBLADE.ordinal();
            case 1 -> CombatStyle.IRONS_SPELLS.ordinal();
            case 2 -> CombatStyle.GOETY_FOCUS.ordinal();
            default -> CombatStyle.TACZ.ordinal();
        });
        assertEquals(CombatStyle.SLASHBLADE.ordinal(), PlaybookSyncPacket.unpackLitStyleOrdinal(packed, 0));
        assertEquals(CombatStyle.IRONS_SPELLS.ordinal(), PlaybookSyncPacket.unpackLitStyleOrdinal(packed, 1));
        assertEquals(CombatStyle.GOETY_FOCUS.ordinal(), PlaybookSyncPacket.unpackLitStyleOrdinal(packed, 2));
        assertEquals(CombatStyle.TACZ.ordinal(), PlaybookSyncPacket.unpackLitStyleOrdinal(packed, 3));
        assertEquals(-1, PlaybookSyncPacket.unpackLitStyleOrdinal(packed, 4));

        PlaybookSyncPacket sync = new PlaybookSyncPacket(true, Tier.SS.ordinal(),
                CombatStyle.GOETY_FOCUS.ordinal(), 3, packed, 4, 1, 2, 36, 48, 0, 120, 1.70F);
        PlaybookFxPacket fx = new PlaybookFxPacket(PlaybookFxPacket.Kind.FINALE_MASK_FLIP,
                12.5D, 65.0D, -8.25D, 0x4DC8FF, CombatStyle.SLASHBLADE.ordinal(), 42, 3, 77);
        PlaybookFxPacket legacyFx = new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO,
                1.0D, 2.0D, 3.0D, 0xFFE680, Tier.S.ordinal(), 42, 0);
        assertEquals(-1, legacyFx.actorEntityId());
        CurioConfigSyncPacket cfgSync = new CurioConfigSyncPacket(
                IaijutsuIroncladState.Params.defaults(), Params.defaults());

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            PlaybookSyncPacket.encode(sync, buf);
            assertEquals(sync, PlaybookSyncPacket.decode(buf));

            PlaybookFxPacket.encode(fx, buf);
            PlaybookFxPacket decodedFx = PlaybookFxPacket.decode(buf);
            assertEquals(fx, decodedFx);
            assertEquals(77, decodedFx.actorEntityId());

            PlaybookFxPacket.encode(legacyFx, buf);
            assertEquals(legacyFx, PlaybookFxPacket.decode(buf));

            CurioConfigSyncPacket.encode(cfgSync, buf);
            assertEquals(cfgSync, CurioConfigSyncPacket.decode(buf));
        } finally {
            buf.release();
        }

        // Lang parity check
        Path langDir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(langDir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(langDir.resolve("en_us.json")));
        var zhKeys = zh.keySet().stream()
                .filter(k -> k.contains("playbook") || k.startsWith("style.goose_curios."))
                .collect(Collectors.toSet());
        var enKeys = en.keySet().stream()
                .filter(k -> k.contains("playbook") || k.startsWith("style.goose_curios."))
                .collect(Collectors.toSet());
        assertFalse(zhKeys.isEmpty());
        assertEquals(zhKeys, enKeys);
        for (String key : zhKeys) {
            assertFalse(zh.get(key).getAsString().isBlank(), key);
            assertFalse(en.get(key).getAsString().isBlank(), key);
            assertEquals(zh.get(key).getAsString().split("%s", -1).length,
                    en.get(key).getAsString().split("%s", -1).length, key);
        }

        // Charm tag & model & animated texture check
        var charmTag = GsonHelper.parse(Files.readString(Path.of("src/main/resources/data/curios/tags/items/charm.json")));
        assertTrue(charmTag.getAsJsonArray("values").toString().contains("goose_curios:thousand_masks_playbook"));
        assertTrue(Files.exists(Path.of("src/main/resources/assets/goose_curios/models/item/thousand_masks_playbook.json")));

        Path texDir = Path.of("src/main/resources/assets/goose_curios/textures/item");
        BufferedImage img = ImageIO.read(texDir.resolve("thousand_masks_playbook.png").toFile());
        assertNotNull(img);
        assertEquals(32, img.getWidth());
        assertEquals(576, img.getHeight());
        assertEquals(0, (img.getRGB(0, 0) >>> 24) & 0xFF, "Outer background must be fully transparent");
        var mcmeta = GsonHelper.parse(Files.readString(texDir.resolve("thousand_masks_playbook.png.mcmeta")));
        assertTrue(mcmeta.getAsJsonObject("animation").get("frametime").getAsInt() > 0);
    }

    @Test
    void crosshairHudLayoutKeepsSoloPositionAndAutomaticallyDodgesMultipleActiveHuds() {
        int center = 240;

        // Solo HUD keeps its exact preferred Y
        CrosshairHudLayout.beginFrame();
        assertEquals(center + 16, CrosshairHudLayout.allocate(center + 16, 16));

        // Pure bar (Gun-Witch's Receiver: height 7 at +16) + Playbook (+16, height 16) -> tucks cleanly at +27
        CrosshairHudLayout.beginFrame();
        assertEquals(center + 16, CrosshairHudLayout.allocate(center + 16, 7));
        assertEquals(center + 27, CrosshairHudLayout.allocate(center + 16, 16));

        // Three simultaneous HUDs (Bookburner + Playbook + Undertaker): zero overlap across all three
        CrosshairHudLayout.beginFrame();
        int bookburnerY = CrosshairHudLayout.allocate(center + 16, 16); // claims [255, 272]
        int playbookY = CrosshairHudLayout.allocate(center + 16, 16);   // shifts to 276, claims [275, 292]
        int undertakerY = CrosshairHudLayout.allocate(center + 28, 16); // shifts below playbook to 296
        assertEquals(center + 16, bookburnerY);
        assertTrue(playbookY >= bookburnerY + 16 + 3);
        assertTrue(undertakerY >= playbookY + 16 + 3);
    }

    @Test
    void advancingActOrExitingEncoreNeverLocksOutWeaponSwitchingAndRoughBladeCapsSafely() {
        PlayerData data = new PlayerData();
        long start = 1000L;

        // Enter TACZ at tick 1000: within minSwitchTicks (6t), switching is debounced
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, start, params);
        assertFalse(PlaybookState.willTriggerVariation(data, CombatStyle.SLASHBLADE, start + 3L, params));
        var debounced = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, start + 3L, params);
        assertFalse(debounced.variationTriggered());
        assertEquals(CombatStyle.TACZ, data.currentStyle());

        // Cross into Act 2 at +24t, then switch 1 tick later (+25t): must NOT be locked out!
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, start + 24L, params);
        assertEquals(2, data.sameStyleActs());
        assertTrue(PlaybookState.willTriggerVariation(data, CombatStyle.SLASHBLADE, start + 25L, params));
        assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.SLASHBLADE, start + 25L, params));

        // Cross into Act 3 (Fatigue) at +48t, then switch 1 tick later (+49t): immediately clears fatigue!
        var fatiguedHit = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, start + 48L, params);
        assertTrue(fatiguedHit.fatigued());
        assertTrue(PlaybookState.willTriggerVariation(data, CombatStyle.SLASHBLADE, start + 49L, params));
        assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.SLASHBLADE, start + 49L, params));
        var immediateRecovery = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, start + 49L, params);
        assertTrue(immediateRecovery.variationTriggered());
        assertFalse(immediateRecovery.fatigued());
        assertEquals(CombatStyle.SLASHBLADE, data.currentStyle());

        // Trigger Grand Finale (TACZ + SLASHBLADE already lit; IRONS_SPELLS = 3rd, GOETY_FOCUS = 4th) ->
        // let Encore expire -> switching 1 tick after Encore exit must NOT be locked out!
        long t = start + 60L;
        PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 200.0F, 5000.0F, 1, t, params);
        t += 10L;
        var finale = PlaybookState.onActiveHit(data, CombatStyle.GOETY_FOCUS, 200.0F, 5000.0F, 1, t, params);
        assertTrue(finale.finaleTriggered());
        long encoreEnd = t + params.encoreDurationTicks();
        assertTrue(PlaybookState.tick(data, encoreEnd, params));
        assertEquals(Tier.S, data.tier());
        assertTrue(PlaybookState.willTriggerVariation(data, CombatStyle.TACZ, encoreEnd + 1L, params));
        var postEncoreSwap = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 200.0F, 5000.0F, 1, encoreEnd + 1L, params);
        assertTrue(postEncoreSwap.variationTriggered());
        assertEquals(CombatStyle.TACZ, data.currentStyle());

        // Issue 4: RoughBlade restoration never lowers overcharged Sword Intent
        assertEquals(130, PlaybookRoughBladeBridge.computeRestoredSwordIntent(80, 200.0D, 0.25D));
        assertEquals(200, PlaybookRoughBladeBridge.computeRestoredSwordIntent(180, 200.0D, 0.25D));
        assertEquals(350, PlaybookRoughBladeBridge.computeRestoredSwordIntent(350, 200.0D, 0.50D));

        // Issue 11: Playbook config cache invalidation works cleanly when unloaded
        PlaybookState.invalidateConfigCache();
        assertEquals(Params.defaults(), Params.fromConfig(4));
    }
}
