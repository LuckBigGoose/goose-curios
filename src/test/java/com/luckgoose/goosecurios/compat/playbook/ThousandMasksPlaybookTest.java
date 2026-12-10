package com.luckgoose.goosecurios.compat.playbook;

import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.api.magic.ISummonSpell;
import com.Polarice3.Goety.common.entities.projectiles.GroundProjectile;
import com.Polarice3.Goety.common.entities.projectiles.TangleEntity;
import com.Polarice3.Goety.utils.ModDamageSource;
import com.Polarice3.Goety.utils.NoKnockBackDamageSource;
import com.luckgoose.goosecurios.client.CrosshairHudLayout;
import com.luckgoose.goosecurios.client.PlaybookMaskModels;
import com.luckgoose.goosecurios.client.PlaybookMaskTransformClient;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.Params;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.PlayerData;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState.Tier;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.mixin.PlaybookLivingEntityAccessor;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ThousandMasksPlaybookTest {

    private final Params params = Params.defaults();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        PlaybookState.clearAll();
        PlaybookState.clearClientLocalQuickSwap();
        PlaybookQuickSwapHooks.clearAllServer();
        PlaybookQuickSwapHooks.clearAllClient();
        PlaybookQuickSwapHooks.clearIronsCastTimeSkipped();
        PlaybookGoetyBridge.clearAll();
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
                CombatStyle.GOETY_FOCUS.ordinal(), 3, packed, 4, 1, 2, 36, 48, 0, 120, 1.70F,
                PlaybookSettings.DEFAULT_MASK, true, 95);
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

    @Test
    void maskSyncPacketAndOperaMaskModelsAndTransformCurvesAreValid() throws Exception {
        java.util.UUID playerUuid = java.util.UUID.randomUUID();
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (PlaybookMaskSyncPacket.Action action : PlaybookMaskSyncPacket.Action.values()) {
                PlaybookMaskSyncPacket pkt = new PlaybookMaskSyncPacket(
                        playerUuid, action != PlaybookMaskSyncPacket.Action.UNEQUIP,
                        CombatStyle.SLASHBLADE.ordinal(), CombatStyle.TACZ.ordinal(), action);
                PlaybookMaskSyncPacket.encode(pkt, buf);
                assertEquals(pkt, PlaybookMaskSyncPacket.decode(buf));
            }
        } finally {
            buf.release();
        }

        // Verify worn mask style persists through idle combat decay, and clears on unequip
        PlayerData data = PlaybookState.getOrCreate(playerUuid);
        PlaybookState.setServerEquipped(playerUuid, true);
        data.setWornMaskStyleOrdinal(CombatStyle.TACZ.ordinal());
        data.resetAll();
        assertEquals(CombatStyle.TACZ.ordinal(), data.wornMaskStyleOrdinal());
        PlaybookState.setServerEquipped(playerUuid, false);
        assertEquals(-1, data.wornMaskStyleOrdinal());

        // Verify all 6 combat style opera masks + blank mask JSON models (MC-style low-element), 32x32 1:1 textures, and .bbmodel sources
        Path modelDir = Path.of("src/main/resources/assets/goose_curios/models/item/playbook_mask");
        Path texDir = Path.of("src/main/resources/assets/goose_curios/textures/item/playbook_mask");
        Path bbDir = Path.of("blockbench/playbook_masks");
        String[] maskIds = {
                "blank",
                CombatStyle.VANILLA_MELEE.id(),
                CombatStyle.VANILLA_ARROW.id(),
                CombatStyle.TACZ.id(),
                CombatStyle.IRONS_SPELLS.id(),
                CombatStyle.GOETY_FOCUS.id(),
                CombatStyle.SLASHBLADE.id()
        };
        for (String id : maskIds) {
            Path jsonPath = modelDir.resolve(id + ".json");
            assertTrue(Files.exists(jsonPath), "Missing mask model: " + jsonPath);
            var json = GsonHelper.parse(Files.readString(jsonPath));
            assertEquals("1.9.0", json.get("format_version").getAsString(), id);
            assertEquals("goose_curios:item/playbook_mask/" + id,
                    json.getAsJsonObject("textures").get("0").getAsString(), id);
            int elemCount = json.getAsJsonArray("elements").size();
            assertTrue(elemCount >= 15 && elemCount <= 26,
                    "Expected sculpted 3D mask element count (15..26) for " + id + ", got " + elemCount);

            Path pngPath = texDir.resolve(id + ".png");
            assertTrue(Files.exists(pngPath), "Missing mask texture: " + pngPath);
            BufferedImage png = ImageIO.read(pngPath.toFile());
            assertNotNull(png, id);
            assertEquals(64, png.getWidth(), id);
            assertEquals(64, png.getHeight(), id);

            assertTrue(Files.exists(bbDir.resolve(id + ".bbmodel")), "Missing .bbmodel: " + id);
        }

        assertEquals(PlaybookMaskModels.BLANK_MODEL, PlaybookMaskModels.modelLocationForStyle(-1));
        for (CombatStyle style : CombatStyle.VALUES) {
            assertEquals("goose_curios:item/playbook_mask/" + style.id(),
                    PlaybookMaskModels.modelLocationForStyle(style.ordinal()).toString());
        }

        // Verify Playbook mask transform curves
        assertEquals(0.5F, PlaybookMaskTransformClient.vibrationAmplitude(0.0F), 1.0E-4F);
        assertEquals(2.0F, PlaybookMaskTransformClient.vibrationAmplitude(0.45F), 1.0E-4F);
        assertEquals(0.0F, PlaybookMaskTransformClient.vibrationAmplitude(1.0F), 1.0E-4F);

        assertEquals(0.0F, PlaybookMaskTransformClient.ghostSpreadFactor(0.0F), 1.0E-4F);
        assertTrue(PlaybookMaskTransformClient.ghostSpreadFactor(0.30F) > 0.90F);
        assertEquals(0.0F, PlaybookMaskTransformClient.ghostSpreadFactor(1.0F), 1.0E-4F);

        assertEquals(0.0F, PlaybookMaskTransformClient.tearIntensity(0.59F), 1.0E-4F);
        assertEquals(1.0F, PlaybookMaskTransformClient.tearIntensity(0.80F), 1.0E-4F);
        assertEquals(0.0F, PlaybookMaskTransformClient.tearIntensity(1.0F), 1.0E-4F);

        assertFalse(PlaybookMaskTransformClient.showNewMaskDuringTransition(0.10F, 120L));
        assertTrue(PlaybookMaskTransformClient.showNewMaskDuringTransition(0.70F, 840L));
        assertEquals(1.0F, PlaybookMaskTransformClient.unequipMaskAlpha(0.15F, 100L), 1.0E-4F);
        assertEquals(0.0F, PlaybookMaskTransformClient.unequipMaskAlpha(0.98F, 100L), 1.0E-4F);
    }

    @Test
    void quickSwapNoWindupRespectsConfigurableTierThresholdSingleUseWindowAndClientMirror() {
        PlayerData data = new PlayerData();
        long tick = 500L;

        // 1. Default minTier = A: cold open (NONE) and first swap (B) do NOT arm quick-swap
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params);
        assertEquals(Tier.NONE, data.tier());
        assertFalse(data.isQuickSwapReady(tick));
        assertFalse(data.canQuickSwapTo(CombatStyle.TACZ, tick));

        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, tick, params);
        assertEquals(Tier.B, data.tier());
        assertFalse(data.isQuickSwapReady(tick));

        // 2. Reaching Tier A arms quick-swap for 120 ticks for ALL OTHER styles, NEVER for currentStyle
        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params);
        assertEquals(Tier.A, data.tier());
        assertTrue(data.isQuickSwapReady(tick));
        assertEquals(120, data.remainingQuickSwapTicks(tick));
        assertFalse(data.canQuickSwapTo(CombatStyle.VANILLA_MELEE, tick));
        assertTrue(data.canQuickSwapTo(CombatStyle.TACZ, tick));
        assertTrue(data.canQuickSwapTo(CombatStyle.VANILLA_ARROW, tick));
        assertTrue(data.canQuickSwapTo(CombatStyle.IRONS_SPELLS, tick));
        assertTrue(data.canQuickSwapTo(CombatStyle.GOETY_FOCUS, tick));
        assertTrue(data.canQuickSwapTo(CombatStyle.SLASHBLADE, tick));

        // 3. Single-use consumption prevents same-style or repeated instant spam
        assertFalse(data.consumeQuickSwap(CombatStyle.VANILLA_MELEE, tick + 2L));
        assertTrue(data.consumeQuickSwap(CombatStyle.TACZ, tick + 2L));
        assertFalse(data.isQuickSwapReady(tick + 2L));
        assertFalse(data.consumeQuickSwap(CombatStyle.IRONS_SPELLS, tick + 3L));

        // 4. Landing the next hit at Tier S refreshes quick-swap; expiry tick clears it cleanly
        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, tick, params);
        assertEquals(Tier.S, data.tier());
        assertTrue(data.isQuickSwapReady(tick));
        assertFalse(PlaybookState.tick(data, tick + 119L, params));
        assertTrue(data.isQuickSwapReady(tick + 119L));
        assertFalse(PlaybookState.tick(data, tick + 120L, params));
        assertFalse(data.isQuickSwapReady(tick + 120L));
        assertEquals(0, data.remainingQuickSwapTicks(tick + 120L));

        // 5. Fatigued hits never refresh quick-swap window, and dropping below minTier clears it immediately
        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params); // S (120t window)
        assertEquals(120, data.remainingQuickSwapTicks(tick));
        tick += 48L;
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params); // Act 3 -> A (fatigued, NOT refreshed!)
        assertEquals(Tier.A, data.tier());
        assertTrue(data.isQuickSwapReady(tick));
        assertEquals(72, data.remainingQuickSwapTicks(tick));
        tick += 24L;
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params); // Act 4 -> B (< A)
        assertEquals(Tier.B, data.tier());
        assertFalse(data.isQuickSwapReady(tick));

        // 6. Configurable minTier = B and disabled toggle
        Params tierBParams = new Params(
                params.actWindowTicks(), params.minSwitchTicks(), params.graceSameStyleActs(),
                params.decayIdleTicks(), params.decayStepTicks(), params.finaleRequiredStyles(), params.encoreDurationTicks(),
                params.tierBBonus(), params.tierABonus(), params.tierSBonus(), params.tierSsBonus(), params.tierSssBonus(),
                params.fatiguePenaltyPerAct(), params.minFatigueMultiplier(),
                params.variationSpeedSBonus(), params.variationSpeedSsBonus(), params.variationSpeedTicks(),
                params.variationSsMissingHealRatio(), params.peakDamageMemoryTicks(), params.peakSampleOverkillCapRatio(),
                params.echoTargetMaxHpCapRatio(), params.echoFloorB(), params.echoFloorA(), params.echoFloorS(), params.echoFloorSs(),
                params.finaleBurstRatio(), params.finaleCooldownTicks(), params.finaleManaRestoreRatio(), params.finaleSoulRestoreAmount(),
                params.minMeleeAttackStrength(), params.minArrowSpeed(),
                true, Tier.B, 60
        );
        PlayerData dataB = new PlayerData();
        PlaybookState.onActiveHit(dataB, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, 100L, tierBParams);
        assertFalse(dataB.isQuickSwapReady(100L));
        PlaybookState.onActiveHit(dataB, CombatStyle.TACZ, 100.0F, 5000.0F, 1, 110L, tierBParams);
        assertEquals(Tier.B, dataB.tier());
        assertTrue(dataB.isQuickSwapReady(110L));
        assertEquals(60, dataB.remainingQuickSwapTicks(110L));

        Params disabledParams = new Params(
                params.actWindowTicks(), params.minSwitchTicks(), params.graceSameStyleActs(),
                params.decayIdleTicks(), params.decayStepTicks(), params.finaleRequiredStyles(), params.encoreDurationTicks(),
                params.tierBBonus(), params.tierABonus(), params.tierSBonus(), params.tierSsBonus(), params.tierSssBonus(),
                params.fatiguePenaltyPerAct(), params.minFatigueMultiplier(),
                params.variationSpeedSBonus(), params.variationSpeedSsBonus(), params.variationSpeedTicks(),
                params.variationSsMissingHealRatio(), params.peakDamageMemoryTicks(), params.peakSampleOverkillCapRatio(),
                params.echoTargetMaxHpCapRatio(), params.echoFloorB(), params.echoFloorA(), params.echoFloorS(), params.echoFloorSs(),
                params.finaleBurstRatio(), params.finaleCooldownTicks(), params.finaleManaRestoreRatio(), params.finaleSoulRestoreAmount(),
                params.minMeleeAttackStrength(), params.minArrowSpeed(),
                false, Tier.NONE, 120
        );
        PlayerData dataDisabled = new PlayerData();
        PlaybookState.onActiveHit(dataDisabled, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, 100L, disabledParams);
        PlaybookState.onActiveHit(dataDisabled, CombatStyle.TACZ, 100.0F, 5000.0F, 1, 110L, disabledParams);
        PlaybookState.onActiveHit(dataDisabled, CombatStyle.IRONS_SPELLS, 100.0F, 5000.0F, 1, 120L, disabledParams);
        assertFalse(dataDisabled.isQuickSwapReady(120L));

        // 7. Client-local mirror ticks down and respects same-style exclusion & single-use consumption
        PlaybookState.syncClientLocalQuickSwap(true, CombatStyle.SLASHBLADE.ordinal(), true, 3);
        assertFalse(PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.SLASHBLADE));
        assertTrue(PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.TACZ));
        PlaybookState.tickClientLocalQuickSwap();
        PlaybookState.tickClientLocalQuickSwap();
        assertTrue(PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.TACZ));
        PlaybookState.tickClientLocalQuickSwap();
        assertFalse(PlaybookState.isClientLocalQuickSwapReadyFor(CombatStyle.TACZ));

        PlaybookState.syncClientLocalQuickSwap(true, CombatStyle.GOETY_FOCUS.ordinal(), true, 20);
        assertTrue(PlaybookState.consumeClientLocalQuickSwap(CombatStyle.VANILLA_ARROW));
        assertFalse(PlaybookState.consumeClientLocalQuickSwap(CombatStyle.IRONS_SPELLS));

        // 8. Detailed tooltip reflects configured quick-swap tier and disabled state
        List<Component> defaultLines = new ArrayList<>();
        ThousandMasksPlaybookItem.addDetailedTooltip(defaultLines, params);
        assertTrue(defaultLines.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents tc
                && "tooltip.goose_curios.playbook.ability.1.detail4".equals(tc.getKey())));

        List<Component> disabledLines = new ArrayList<>();
        ThousandMasksPlaybookItem.addDetailedTooltip(disabledLines, disabledParams);
        assertFalse(disabledLines.stream().anyMatch(c -> c.getContents() instanceof TranslatableContents tc
                && tc.getKey().startsWith("tooltip.goose_curios.playbook.ability.1.detail4")));
    }

    @Test
    void explicitQuickSwapBypassesDebounceAfterSameTickAndFatigueNeverRearmsExpiredQuickSwap() {
        PlayerData data = new PlayerData();
        long tick = 2000L;

        // Build up to Tier A (VANILLA_MELEE -> TACZ -> VANILLA_MELEE)
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params);
        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, tick, params);
        tick += 10L;
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, tick, params);
        assertEquals(Tier.A, data.tier());
        assertTrue(data.isQuickSwapReady(tick));

        // Consume quick-swap toward SLASHBLADE on the same tick
        assertTrue(data.consumeQuickSwap(CombatStyle.SLASHBLADE, tick));

        // Exact same tick (nowTick == styleEnteredTick): still guarded against dual-hit exploit
        assertFalse(PlaybookState.willTriggerVariation(data, CombatStyle.SLASHBLADE, tick, params));
        var sameTickHit = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, tick, params);
        assertFalse(sameTickHit.variationTriggered());
        assertEquals(CombatStyle.VANILLA_MELEE, data.currentStyle());

        // Different un-swapped style (GOETY_FOCUS) at +2 ticks (< minSwitchTicks=6): still debounced!
        assertFalse(PlaybookState.willTriggerVariation(data, CombatStyle.GOETY_FOCUS, tick + 2L, params));

        // Explicit quick-swap target style (SLASHBLADE) at +2 ticks (< minSwitchTicks=6): bypasses debounce!
        assertTrue(PlaybookState.willTriggerVariation(data, CombatStyle.SLASHBLADE, tick + 2L, params));
        assertFalse(PlaybookState.wouldHitBeFatigued(data, CombatStyle.SLASHBLADE, tick + 2L, params));
        var fastFollowUp = PlaybookState.onActiveHit(data, CombatStyle.SLASHBLADE, 100.0F, 5000.0F, 1, tick + 2L, params);
        assertTrue(fastFollowUp.variationTriggered());
        assertEquals(CombatStyle.SLASHBLADE, data.currentStyle());
        assertEquals(Tier.SS, fastFollowUp.tierAfterHit());

        // Enter SSS Encore (4th style IRONS_SPELLS), then quick-swap into TACZ at +1 tick during Encore
        tick += 12L;
        var finale = PlaybookState.onActiveHit(data, CombatStyle.IRONS_SPELLS, 100.0F, 5000.0F, 1, tick, params);
        assertTrue(finale.finaleTriggered());
        assertTrue(data.consumeQuickSwap(CombatStyle.TACZ, tick + 1L));
        assertTrue(PlaybookState.willTriggerVariation(data, CombatStyle.TACZ, tick + 1L, params));
        var encoreQuickSwap = PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, tick + 1L, params);
        assertTrue(encoreQuickSwap.variationTriggered());
        assertEquals(CombatStyle.TACZ, data.currentStyle());

        // Expired quick-swap must NOT be re-armed by a fatigued hit even if tier remains >= minTier (A)
        PlayerData fatigueData = new PlayerData();
        long t = 4000L;
        PlaybookState.onActiveHit(fatigueData, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, t, params);
        PlaybookState.onActiveHit(fatigueData, CombatStyle.TACZ, 100.0F, 5000.0F, 1, t + 10L, params);
        PlaybookState.onActiveHit(fatigueData, CombatStyle.IRONS_SPELLS, 100.0F, 5000.0F, 1, t + 20L, params); // B -> S (3 distinct)
        assertEquals(Tier.S, fatigueData.tier());
        assertTrue(fatigueData.consumeQuickSwap(CombatStyle.GOETY_FOCUS, t + 21L));
        assertFalse(fatigueData.isQuickSwapReady(t + 21L));
        // Overstay IRONS_SPELLS into Act 3 (fatigued, S -> A >= minTier): must NOT re-arm quick-swap!
        var fatigued = PlaybookState.onActiveHit(fatigueData, CombatStyle.IRONS_SPELLS, 100.0F, 5000.0F, 1, t + 70L, params);
        assertTrue(fatigued.fatigued());
        assertEquals(Tier.A, fatigued.tierAfterHit());
        assertFalse(fatigueData.isQuickSwapReady(t + 70L));
    }

    @Test
    void quickSwapHooksFilterMeleeWeaponsHandleRangedReleaseAndIsolateGoetyChargingSessions() {
        // 1. White Blade item filter rejects non-weapons/bows/crossbows and accepts real melee weapons
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(ItemStack.EMPTY));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.APPLE)));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.STONE)));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.STICK)));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.BOOK)));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.BOW)));
        assertFalse(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.CROSSBOW)));
        assertTrue(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.IRON_SWORD)));
        assertTrue(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.NETHERITE_AXE)));
        assertTrue(PlaybookQuickSwapHooks.isValidMeleeQuickSwapItem(new ItemStack(Items.TRIDENT)));

        // 2. Ranged release decision: early release consumes, manual full charge preserves, expiry reverts boost
        UUID uuid = UUID.randomUUID();
        AtomicLong gameTime = new AtomicLong(1000L);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenAnswer(inv -> gameTime.get());

        ServerPlayer player = mock(ServerPlayer.class, withSettings().extraInterfaces(PlaybookLivingEntityAccessor.class));
        when(player.getUUID()).thenReturn(uuid);
        when(player.level()).thenReturn(level);
        when(((PlaybookLivingEntityAccessor) player).goose_curios$getUseItemRemaining()).thenReturn(72000);

        PlaybookState.setServerEquipped(uuid, true);
        PlayerData data = PlaybookState.getOrCreate(uuid);
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, 960L, params);
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, 970L, params);
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, 980L, params);
        assertTrue(PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW));

        ItemStack bow = new ItemStack(Items.BOW);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(bow);

        // Case A: Early release after 4 ticks -> skippedWindup=true, boosted to full charge (72000 - 20)
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, bow, 20);
        gameTime.set(1004L);
        var earlyDecision = PlaybookQuickSwapHooks.prepareRangedRelease(player, bow, 72000 - 24, 20, 72000);
        assertTrue(earlyDecision.skippedWindup());
        assertEquals(72000 - 24, earlyDecision.adjustedTimeLeft());

        // Case B: Manual full draw (25 real ticks >= 20) -> skippedWindup=false (no wasted consumption!)
        gameTime.set(1010L);
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, bow, 20);
        gameTime.set(1035L);
        var manualFull = PlaybookQuickSwapHooks.prepareRangedRelease(player, bow, 72000 - 45, 20, 72000);
        assertFalse(manualFull.skippedWindup());
        assertEquals(72000 - 45, manualFull.adjustedTimeLeft());

        // Case C: Quick-swap expires mid-draw (at tick 980 + 120 = 1100) -> reverts +20 boost ticks!
        gameTime.set(1095L);
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, bow, 20);
        gameTime.set(1101L); // realElapsed=6, expired!
        var expiredDecision = PlaybookQuickSwapHooks.prepareRangedRelease(player, bow, 72000 - 26, 20, 72000);
        assertFalse(expiredDecision.skippedWindup());
        assertEquals(72000 - 6, expiredDecision.adjustedTimeLeft());

        // 3. TACZ raw cooldown & Iron's original cast-time ThreadLocal guards
        assertFalse(PlaybookQuickSwapHooks.isReadingRawTaczDrawCooldown());
        long measured = PlaybookQuickSwapHooks.readRawTaczDrawCooldown(() -> {
            assertTrue(PlaybookQuickSwapHooks.isReadingRawTaczDrawCooldown());
            return 450L;
        });
        assertEquals(450L, measured);
        assertFalse(PlaybookQuickSwapHooks.isReadingRawTaczDrawCooldown());

        assertFalse(PlaybookQuickSwapHooks.isMeasuringIronsOriginalCastTime());
        int castTicks = PlaybookQuickSwapHooks.measureIronsOriginalCastTime(() -> {
            assertTrue(PlaybookQuickSwapHooks.isMeasuringIronsOriginalCastTime());
            return 30;
        });
        assertEquals(30, castTicks);
        assertFalse(PlaybookQuickSwapHooks.isMeasuringIronsOriginalCastTime());
        PlaybookQuickSwapHooks.markIronsCastTimeSkipped(player);
        assertTrue(PlaybookQuickSwapHooks.consumeIronsCastTimeSkipped(player));
        assertFalse(PlaybookQuickSwapHooks.consumeIronsCastTimeSkipped(player));

        // 4. Goety charging bypass latches on first useTick and never leaks across interrupted casts
        ItemStack wand = new ItemStack(Items.BLAZE_ROD);
        ItemStack otherWand = new ItemStack(Items.STICK);
        gameTime.set(1200L);
        when(player.isUsingItem()).thenReturn(false);
        when(player.getUseItem()).thenReturn(ItemStack.EMPTY);
        when(player.getTicksUsingItem()).thenReturn(0);
        PlaybookQuickSwapHooks.armGoetyChargingBypass(player, wand, 20);

        // Two ticks later, server enters startUsingItem & onUseTick (tick 1)
        gameTime.set(1202L);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(wand);
        when(player.getTicksUsingItem()).thenReturn(1);
        assertTrue(PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(player, wand, 20));

        // Same cast session continues at tick 5 (now=1206, ticksUsing=5 -> startTick=1201)
        gameTime.set(1206L);
        when(player.getTicksUsingItem()).thenReturn(5);
        assertTrue(PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(player, wand, 20));

        // Different wand stack cannot reuse the armed session
        assertFalse(PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(player, otherWand, 20));

        // Re-arm and simulate interruption + new cast 5 ticks later: startTick shifted -> must NOT leak!
        gameTime.set(1300L);
        when(player.getTicksUsingItem()).thenReturn(1);
        PlaybookQuickSwapHooks.armGoetyChargingBypass(player, wand, 20);
        assertTrue(PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(player, wand, 20));
        gameTime.set(1308L);
        when(player.getTicksUsingItem()).thenReturn(1); // New cast started at 1307 vs old 1299!
        assertFalse(PlaybookQuickSwapHooks.shouldBypassGoetyChargingCastUp(player, wand, 20));
    }

    @Test
    void finaleBlankMasksBlockConsecutiveSameStyleAaaaAndAllowAlternatingAbab() {
        // 首张空白面具不限流派
        assertTrue(PlaybookEventHandler.canFlipFinaleMask(-1, CombatStyle.TACZ));
        assertTrue(PlaybookEventHandler.canFlipFinaleMask(-1, CombatStyle.SLASHBLADE));

        // 模拟 A -> A -> A -> A：连续同一流派禁止翻开
        int last = CombatStyle.TACZ.ordinal();
        assertFalse(PlaybookEventHandler.canFlipFinaleMask(last, CombatStyle.TACZ));
        assertFalse(PlaybookEventHandler.canFlipFinaleMask(last, null));

        // 模拟 A -> B -> A -> B：不同流派交替翻开全部放行
        CombatStyle[] sequence = {
                CombatStyle.TACZ, CombatStyle.SLASHBLADE,
                CombatStyle.TACZ, CombatStyle.SLASHBLADE,
                CombatStyle.IRONS_SPELLS, CombatStyle.GOETY_FOCUS,
                CombatStyle.IRONS_SPELLS, CombatStyle.TACZ
        };
        int curLast = -1;
        for (CombatStyle next : sequence) {
            assertTrue(PlaybookEventHandler.canFlipFinaleMask(curLast, next));
            curLast = next.ordinal();
            assertFalse(PlaybookEventHandler.canFlipFinaleMask(curLast, next));
        }
    }

    @Test
    void customBowSubclassSkipsSuperReleaseUsingStillConsumesQuickSwapAndPrunesLeak() {
        UUID uuid = UUID.randomUUID();
        AtomicLong gameTime = new AtomicLong(2000L);
        Level level = mock(Level.class);
        when(level.isClientSide()).thenReturn(false);
        when(level.getGameTime()).thenAnswer(inv -> gameTime.get());

        ServerPlayer player = mock(ServerPlayer.class, withSettings().extraInterfaces(PlaybookLivingEntityAccessor.class));
        when(player.getUUID()).thenReturn(uuid);
        when(player.level()).thenReturn(level);
        when(((PlaybookLivingEntityAccessor) player).goose_curios$getUseItemRemaining()).thenReturn(72000);

        PlaybookState.setServerEquipped(uuid, true);
        PlayerData data = PlaybookState.getOrCreate(uuid);
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, 1960L, params);
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, 1970L, params);
        PlaybookState.onActiveHit(data, CombatStyle.VANILLA_MELEE, 100.0F, 5000.0F, 1, 1980L, params);
        assertTrue(PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW));

        ItemStack spellBow = new ItemStack(Items.BOW);
        when(player.isUsingItem()).thenReturn(true);
        when(player.getUseItem()).thenReturn(spellBow);

        // 1. 模拟勇3 SpellBow：拉弓触发 BowItem.use() 推进 20t，松手跳过 super.releaseUsing 直接发 ArrowLooseEvent
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, spellBow, 20);
        assertTrue(PlaybookQuickSwapHooks.hasActiveRangedBoost(player, spellBow));
        gameTime.set(2003L);
        int stopDur = PlaybookQuickSwapHooks.onRangedUseStop(player, spellBow, 72000 - 23);
        assertEquals(72000 - 23, stopDur);
        // 避免触发网络发送，使用无音效配置掩码
        data.setEquippedSettingsMask(0);
        try (var ev = mockStatic(PlaybookEventHandler.class)) {
            int adjustedCharge = PlaybookQuickSwapHooks.onArrowLoose(player, spellBow, 23, true);
            assertEquals(23, adjustedCharge);
            assertFalse(PlaybookQuickSwapHooks.hasActiveRangedBoost(player, spellBow));
            assertFalse(PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW),
                    "Custom BowItem subclass firing ArrowLooseEvent must consume quick-swap");
        }

        // 2. 重新充能并在切槽取消拉弓后验证 pruneInactiveRangedBoost 清理残留且不误耗
        PlaybookState.onActiveHit(data, CombatStyle.TACZ, 100.0F, 5000.0F, 1, 2020L, params);
        assertTrue(PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW));
        gameTime.set(2022L);
        PlaybookQuickSwapHooks.beginRangedQuickDraw(player, spellBow, 20);
        assertTrue(PlaybookQuickSwapHooks.hasActiveRangedBoost(player, spellBow));
        when(player.isUsingItem()).thenReturn(false);
        PlaybookQuickSwapHooks.pruneInactiveRangedBoost(player);
        assertFalse(PlaybookQuickSwapHooks.hasActiveRangedBoost(player, spellBow));
        assertTrue(PlaybookQuickSwapHooks.isQuickSwapReady(player, CombatStyle.VANILLA_ARROW));
    }

    @Test
    void malumScytheMeleeAndAscensionSweepAreRecognizedWithoutStealingSwingTokenOrCheesingUncharged() {
        ServerPlayer player = mock(ServerPlayer.class);
        LivingEntity primaryTarget = mock(LivingEntity.class);
        LivingEntity sweepTarget = mock(LivingEntity.class);
        when(primaryTarget.getId()).thenReturn(101);
        when(sweepTarget.getId()).thenReturn(102);

        Holder<DamageType> scytheMeleeType = mockDamageTypeHolder("malum", "scythe_melee");
        Holder<DamageType> scytheSweepType = mockDamageTypeHolder("malum", "scythe_sweep");
        Holder<DamageType> voodooType = mockDamageTypeHolder("malum", "voodoo");

        // Lodestone 的 DamageTypeHelper.create(level, key, player) 会将 directEntity 置为 null、causingEntity 置为 player
        DamageSource scytheMelee = new DamageSource(scytheMeleeType, null, player);
        DamageSource scytheSweep = new DamageSource(scytheSweepType, null, player);
        DamageSource voodoo = new DamageSource(voodooType, null, player);

        assertNull(scytheMelee.getDirectEntity());
        assertSame(player, PlaybookStyleResolver.resolveAttackingPlayer(scytheMelee));
        assertTrue(PlaybookStyleResolver.requiresMeleeSwingToken(scytheMelee));
        assertFalse(PlaybookStyleResolver.requiresMeleeSwingToken(scytheSweep));

        PlayerData data = new PlayerData();
        long tick = 3000L;

        // 1. 满蓄左键灵灾镰刀（crude_scythe / soul_stained_steel_scythe / edge_of_deliverance）：
        //    即使副目标的 scythe_sweep 在主目标 scythe_melee 结算前嵌套触发，也不得抢走令牌，主目标稳定识别为白刃
        data.recordValidMeleeSwing(tick, 101);
        var nestedSweepCls = PlaybookStyleResolver.classify(player, sweepTarget, scytheSweep, data, tick, params, true);
        assertEquals(PlaybookStyleResolver.Kind.PASSIVE_PROC, nestedSweepCls.kind());
        assertTrue(data.hasValidMeleeSwing(tick), "Nested left-click scythe_sweep must not consume validMeleeSwing");

        var primaryMeleeCls = PlaybookStyleResolver.classify(player, primaryTarget, scytheMelee, data, tick, params, true);
        assertEquals(PlaybookStyleResolver.Kind.ACTIVE_STYLE, primaryMeleeCls.kind());
        assertEquals(CombatStyle.VANILLA_MELEE, primaryMeleeCls.style());
        assertFalse(data.hasValidMeleeSwing(tick));

        // 2. 未满蓄左键连点：即使周边触发 scythe_sweep 也必须全部归为 PASSIVE，不能绕过 0.8 蓄力门槛
        tick += 10L;
        data.recordAnyMeleeAttackTick(tick);
        assertEquals(PlaybookStyleResolver.Kind.PASSIVE_PROC,
                PlaybookStyleResolver.classify(player, primaryTarget, scytheMelee, data, tick, params, true).kind());
        assertEquals(PlaybookStyleResolver.Kind.PASSIVE_PROC,
                PlaybookStyleResolver.classify(player, sweepTarget, scytheSweep, data, tick, params, true).kind());

        // 3. 右键「升天」附魔斩击（无 AttackEntityEvent，直接发出 malum:scythe_sweep 且 direct==null）：
        //    识别为白刃，且伴随的 direct==null voodoo 不误进 ACTIVE
        tick += 10L;
        var ascensionCls = PlaybookStyleResolver.classify(player, primaryTarget, scytheSweep, data, tick, params, true);
        assertEquals(PlaybookStyleResolver.Kind.ACTIVE_STYLE, ascensionCls.kind());
        assertEquals(CombatStyle.VANILLA_MELEE, ascensionCls.style());
        assertNotEquals(PlaybookStyleResolver.Kind.ACTIVE_STYLE,
                PlaybookStyleResolver.classify(player, primaryTarget, voodoo, data, tick, params, true).kind());
    }

    @Test
    void goetyNoKnockBackBreathEntitiesAndSyncSpellScopeAreRecognizedWhileSummonsAndArmorThornsStayExcluded() {
        UUID uuid = UUID.randomUUID();
        Level level = mock(Level.class);
        when(level.getGameTime()).thenReturn(4000L);
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(uuid);
        when(player.level()).thenReturn(level);
        LivingEntity mobTarget = mock(LivingEntity.class);
        LivingEntity summonMob = mock(LivingEntity.class);

        PlaybookState.setServerEquipped(uuid, true);

        // 1. goety:fire_breath_focus 使用 NoKnockBackDamageSource（source.getEntity() 为 null，direct/owner 均为 player）
        Holder<DamageType> fireBreathHolder = mockDamageTypeHolder("goety", "fire_breath");
        NoKnockBackDamageSource fireBreathSource = new NoKnockBackDamageSource(fireBreathHolder, player, player);
        assertNull(fireBreathSource.getEntity());
        assertSame(player, PlaybookStyleResolver.resolveAttackingPlayer(fireBreathSource));
        assertSame(player, PlaybookGoetyBridge.resolveAttackingPlayer(fireBreathSource));
        assertTrue(PlaybookGoetyBridge.isGoetySpellDamage(
                player, fireBreathSource, 4000L, new ResourceLocation("goety", "fire_breath"), null));

        // 2. 实体型 NoKnockBackDamageSource（如 IceBouquet / AcidPool / FireTornado）：direct 为法术实体，owner 为 player
        GroundProjectile iceBouquet = mock(GroundProjectile.class);
        when(iceBouquet.getOwner()).thenReturn(player);
        Holder<DamageType> iceBouquetHolder = mockDamageTypeHolder("goety", "ice_bouquet");
        NoKnockBackDamageSource iceBouquetSource = new NoKnockBackDamageSource(iceBouquetHolder, iceBouquet, player);
        assertNull(iceBouquetSource.getEntity());
        assertSame(player, PlaybookGoetyBridge.resolveAttackingPlayer(iceBouquetSource));
        assertTrue(PlaybookGoetyBridge.isGoetySpellDamage(
                player, iceBouquetSource, 4000L, new ResourceLocation("goety", "ice_bouquet"), "goety"));

        // 3. 召唤物触发的 NoKnockBackDamageSource（direct 为非玩家生物）绝不误归属玩家
        NoKnockBackDamageSource summonBreath = new NoKnockBackDamageSource(fireBreathHolder, summonMob, player);
        assertNull(PlaybookGoetyBridge.resolveAttackingPlayer(summonBreath));
        assertFalse(PlaybookGoetyBridge.isGoetySpellDamage(
                player, summonBreath, 4000L, new ResourceLocation("goety", "fire_breath"), null));

        // 4. EntangleVines（TangleEntity 使用 thorns(this)）可解析归属，且玩家护甲真荆棘仍被排除
        TangleEntity tangle = mock(TangleEntity.class);
        when(tangle.getOwner()).thenReturn(player);
        Holder<DamageType> thornsHolder = mockDamageTypeHolder(DamageTypes.THORNS);
        DamageSource vineThorns = new DamageSource(thornsHolder, tangle, tangle);
        assertSame(player, PlaybookGoetyBridge.resolveAttackingPlayer(vineThorns));

        DamageSource armorThorns = new DamageSource(thornsHolder, player, player);
        assertEquals(PlaybookStyleResolver.Kind.EXCLUDED,
                PlaybookStyleResolver.classify(player, mobTarget, armorThorns, new PlayerData(), 4000L, params, false).kind());

        // 5. 同步施法作用域：QuakingSpell / PrismaBeamSpell 的 mobAttack 及 TelekinesisSpell 的无实体 flyIntoWall 均识别为诡术；
        //    召唤类法术 ISummonSpell 不得进入作用域
        ISpell combatSpell = mock(ISpell.class);
        ISummonSpell summonSpell = mock(ISummonSpell.class);
        assertFalse(PlaybookGoetyBridge.enterActiveSpellScope(player, summonSpell));

        Holder<DamageType> mobAttackHolder = mockDamageTypeHolder(DamageTypes.MOB_ATTACK);
        DamageSource quakingHit = new DamageSource(mobAttackHolder, player, player);
        Holder<DamageType> flyIntoWallHolder = mockDamageTypeHolder(DamageTypes.FLY_INTO_WALL);
        DamageSource telekinesisWall = new DamageSource(flyIntoWallHolder);

        assertFalse(PlaybookGoetyBridge.isGoetySpellDamage(
                player, quakingHit, 4000L, DamageTypes.MOB_ATTACK.location(), null));
        assertTrue(PlaybookGoetyBridge.enterActiveSpellScope(player, combatSpell));
        try {
            assertTrue(PlaybookGoetyBridge.isGoetySpellDamage(
                    player, quakingHit, 4000L, DamageTypes.MOB_ATTACK.location(), null));
            assertSame(player, PlaybookGoetyBridge.resolveAttackingPlayer(telekinesisWall));
            assertTrue(PlaybookGoetyBridge.isGoetySpellDamage(
                    player, telekinesisWall, 4000L, DamageTypes.FLY_INTO_WALL.location(), null));
        } finally {
            PlaybookGoetyBridge.exitActiveSpellScope();
        }
        assertFalse(PlaybookGoetyBridge.isGoetySpellDamage(
                player, quakingHit, 4000L, DamageTypes.MOB_ATTACK.location(), null));
        assertNull(PlaybookGoetyBridge.resolveAttackingPlayer(telekinesisWall));
    }

    @SuppressWarnings("unchecked")
    private static Holder<DamageType> mockDamageTypeHolder(String namespace, String path) {
        return mockDamageTypeHolder(ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation(namespace, path)));
    }

    @SuppressWarnings("unchecked")
    private static Holder<DamageType> mockDamageTypeHolder(ResourceKey<DamageType> key) {
        Holder<DamageType> holder = mock(Holder.class);
        DamageType type = new DamageType(key.location().getPath(), 0.1F);
        when(holder.value()).thenReturn(type);
        when(holder.unwrapKey()).thenReturn(java.util.Optional.of(key));
        when(holder.is(key)).thenReturn(true);
        return holder;
    }
}
