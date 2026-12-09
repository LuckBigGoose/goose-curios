package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.advancement.CurioEventTrigger;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.playbook.PlaybookStyleResolver;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.compat.tacz.CyberPsychosisState;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillTimeStopManager;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.network.BondWillSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import com.luckgoose.goosecurios.util.ClientUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Phase 2 回归与性能不变量测试：协议 v31 紧凑编解码、增量同步抑制、预编译规则集、
 * 原始 long 射击键、二级索引进度触发器与零反射客户端桥。
 */
class Phase2CombatAndNetworkTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void bondWillSyncPacketV31RoundTripsAllSettingsAndCompactTimeStop() {
        for (int mask = 0; mask <= BondWillSettings.VALID_MASK; mask++) {
            BondWillSyncPacket idle = new BondWillSyncPacket(0.45F, 0.90F, 2.00F, true, true, 37, false, 0.9F, mask);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            BondWillSyncPacket.encode(idle, buf);
            int compactBytes = buf.readableBytes();
            BondWillSyncPacket decoded = BondWillSyncPacket.decode(buf);
            assertEquals(0.45F, decoded.progress(), 1.0E-6F);
            assertEquals(0.90F, decoded.bonus(), 1.0E-6F);
            assertEquals(2.00F, decoded.maxBonus(), 1.0E-6F);
            assertTrue(decoded.active());
            assertTrue(decoded.equipped());
            assertEquals(37, decoded.cooldownTicks());
            assertFalse(decoded.timeStopActive());
            assertEquals(0.0F, decoded.timeStopCountdownProgress(), 1.0E-6F);
            assertEquals(mask, decoded.settingsMask());

            BondWillSyncPacket ts = new BondWillSyncPacket(1.0F, 2.0F, 2.0F, true, true, 0, true, 0.625F, mask);
            FriendlyByteBuf tsBuf = new FriendlyByteBuf(Unpooled.buffer());
            BondWillSyncPacket.encode(ts, tsBuf);
            assertEquals(compactBytes + 4, tsBuf.readableBytes(), "timeStopActive should add exactly 4 bytes for countdown");
            BondWillSyncPacket tsDecoded = BondWillSyncPacket.decode(tsBuf);
            assertTrue(tsDecoded.timeStopActive());
            assertEquals(0.625F, tsDecoded.timeStopCountdownProgress(), 1.0E-6F);
            assertEquals(mask, tsDecoded.settingsMask());
        }

        // Legacy CompoundTag constructor parity
        CompoundTag nested = new CompoundTag();
        CompoundTag inner = new CompoundTag();
        inner.putBoolean(BondWillSettings.TIME_STOP_DESATURATION, false);
        inner.putBoolean(BondWillSettings.TIME_STOP_DISTORTION, true);
        inner.putBoolean(BondWillSettings.SHOT_SOUND, false);
        inner.putBoolean(BondWillSettings.SHOT_EFFECT, true);
        inner.putBoolean(BondWillSettings.HITBOX_DISPLAY, true);
        nested.put(BondWillSettings.ROOT, inner);
        BondWillSyncPacket fromTag = new BondWillSyncPacket(0.5F, 1.0F, 2.0F, false, true, 12, false, 0.0F, nested);
        int expectedMask = BondWillSettings.BIT_TIME_STOP_DISTORTION
                | BondWillSettings.BIT_SHOT_EFFECT
                | BondWillSettings.BIT_HITBOX_DISPLAY;
        assertEquals(expectedMask, fromTag.settingsMask());
    }

    @Test
    void bondWillDeltaSuppressionSkipsIdenticalSnapshots() {
        UUID playerId = UUID.randomUUID();
        try {
            BondWillState.SyncSnapshot snapA = new BondWillState.SyncSnapshot(
                    Float.floatToRawIntBits(0.0F), Float.floatToRawIntBits(0.0F),
                    Float.floatToRawIntBits(2.0F), 0x7A, 0, 0);
            BondWillState.SyncSnapshot snapB = new BondWillState.SyncSnapshot(
                    Float.floatToRawIntBits(0.25F), Float.floatToRawIntBits(0.5F),
                    Float.floatToRawIntBits(2.0F), 0x7B, 0, 0);
            assertTrue(BondWillState.shouldSendSync(playerId, snapA, false));
            assertFalse(BondWillState.shouldSendSync(playerId, snapA, false));
            assertTrue(BondWillState.shouldSendSync(playerId, snapA, true));
            assertTrue(BondWillState.shouldSendSync(playerId, snapB, false));
            assertFalse(BondWillState.shouldSendSync(playerId, snapB, false));
            BondWillState.clearSyncCache(playerId);
            assertTrue(BondWillState.shouldSendSync(playerId, snapB, false));
        } finally {
            BondWillState.clearAll();
        }
    }

    @Test
    void nineCalamitiesDeltaPacketOmitsItemStacksWhenUnchanged() {
        UUID playerUuid = UUID.randomUUID();
        ItemStack stackA = new ItemStack(Items.BLAZE_ROD);
        stackA.getOrCreateTag().putString("focus", "goety:soul_bolt_focus");
        ItemStack stackB = new ItemStack(Items.STICK);
        stackB.getOrCreateTag().putString("focus", "goety:fireball_focus");

        NineCalamitiesFloatingWandsSyncPacket full = new NineCalamitiesFloatingWandsSyncPacket(
                playerUuid, true,
                List.of(new FloatingWandEntry(1, stackA, 0xFF6B35), new FloatingWandEntry(3, stackB, 0x6DE6FF)),
                true, false, 40, 10, false, 0, true
        );
        NineCalamitiesFloatingWandsSyncPacket delta = new NineCalamitiesFloatingWandsSyncPacket(
                playerUuid, true,
                List.of(),
                true, true, 40, 20, true, 2, false
        );

        FriendlyByteBuf fullBuf = new FriendlyByteBuf(Unpooled.buffer());
        NineCalamitiesFloatingWandsSyncPacket.encode(full, fullBuf);
        int fullBytes = fullBuf.readableBytes();
        NineCalamitiesFloatingWandsSyncPacket fullDecoded = NineCalamitiesFloatingWandsSyncPacket.decode(fullBuf);
        assertTrue(fullDecoded.wandsIncluded());
        assertEquals(2, fullDecoded.wands().size());

        FriendlyByteBuf deltaBuf = new FriendlyByteBuf(Unpooled.buffer());
        NineCalamitiesFloatingWandsSyncPacket.encode(delta, deltaBuf);
        int deltaBytes = deltaBuf.readableBytes();
        NineCalamitiesFloatingWandsSyncPacket deltaDecoded = NineCalamitiesFloatingWandsSyncPacket.decode(deltaBuf);
        assertFalse(deltaDecoded.wandsIncluded());
        assertTrue(deltaDecoded.active());
        assertTrue(deltaDecoded.wands().isEmpty());
        assertTrue(deltaDecoded.chanting());
        assertTrue(deltaDecoded.channeling());
        assertEquals(40, deltaDecoded.chantTotalTicks());
        assertEquals(20, deltaDecoded.chantElapsedTicks());
        assertTrue(deltaDecoded.burstTriggered());
        assertEquals(2, deltaDecoded.burstCount());
        assertTrue(deltaBytes < fullBytes / 2, "Delta packet (" + deltaBytes + "B) should be <50% of full packet (" + fullBytes + "B)");
    }

    @Test
    void compiledEntityRuleSetMatchesLegacyParity() {
        List<String> rules = List.of(
                "dummmmmmy:target_dummy",
                "  IllageAndSpillage:Magispeller ",
                "cataclysm:*",
                "zombie",
                ":skeleton",
                ""
        );
        IaijutsuIroncladConfig.CompiledEntityRuleSet compiled =
                IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(rules);

        List<ResourceLocation> probes = List.of(
                new ResourceLocation("dummmmmmy", "target_dummy"),
                new ResourceLocation("illageandspillage", "magispeller"),
                new ResourceLocation("cataclysm", "ignis"),
                new ResourceLocation("cataclysm", "ender_guardian"),
                new ResourceLocation("minecraft", "zombie"),
                new ResourceLocation("minecraft", "skeleton"),
                new ResourceLocation("goety", "apostle")
        );
        for (ResourceLocation probe : probes) {
            assertEquals(
                    IaijutsuIroncladConfig.matchesEntityRule(probe, rules),
                    compiled.matches(probe),
                    "Mismatch for " + probe
            );
        }
        assertFalse(compiled.matches(new ResourceLocation("minecraft", "zombie")),
                "Unqualified 'zombie' rule must stay false matching legacy matchesEntityRule");
        assertFalse(compiled.matches(new ResourceLocation("minecraft", "skeleton")),
                "Unqualified ':skeleton' rule must stay false matching legacy matchesEntityRule");

        IaijutsuIroncladConfig.CompiledEntityRuleSet star =
                IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(List.of("*"));
        assertTrue(star.matches(new ResourceLocation("minecraft", "pig")));
        assertFalse(IaijutsuIroncladConfig.CompiledEntityRuleSet.EMPTY.matches(new ResourceLocation("minecraft", "pig")));
    }

    @Test
    void cyberPsychosisPrimitiveLongShotKeysAndMergedCommit() {
        UUID playerId = UUID.randomUUID();
        long shotId = 1234567890123L;
        try {
            CyberPsychosisState.clearAll();
            assertFalse(CyberPsychosisState.hasAnyEquipped());
            CyberPsychosisState.setEquippedCount(playerId, 1, 0.15D);
            assertTrue(CyberPsychosisState.hasAnyEquipped());

            Object created = CyberPsychosisState.putShotContext(
                    playerId, shotId, true, 0.15D, false, 100);
            Object dup = CyberPsychosisState.putShotContext(
                    playerId, shotId, false, 0.99D, true, 101);
            assertSame(created, dup);
            assertSame(created, CyberPsychosisState.getShotContext(playerId, shotId, 102));

            // Merged commit: first pellet succeeds, subsequent pellets return null
            Object committed = CyberPsychosisState.commitShotContext(playerId, shotId, 103);
            assertSame(created, committed);
            assertNull(CyberPsychosisState.commitShotContext(playerId, shotId, 104));

            // Expiry cleanup removes stale shot
            CyberPsychosisState.cleanupShotContexts(1000);
            assertNull(CyberPsychosisState.getShotContext(playerId, shotId, 1001));
        } finally {
            CyberPsychosisState.clearAll();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void curioEventTriggerIndexesByEventAndSkipsUnmatched() {
        CurioEventTrigger trigger = new CurioEventTrigger();
        ServerPlayer player = mock(ServerPlayer.class);
        PlayerAdvancements advancements = mock(PlayerAdvancements.class);
        when(player.getAdvancements()).thenReturn(advancements);

        CriterionTrigger.Listener<CurioEventTrigger.Instance> listenerA = mock(CriterionTrigger.Listener.class);
        when(listenerA.getTriggerInstance()).thenReturn(new CurioEventTrigger.Instance(ContextAwarePredicate.ANY, "event_alpha"));
        CriterionTrigger.Listener<CurioEventTrigger.Instance> listenerB = mock(CriterionTrigger.Listener.class);
        when(listenerB.getTriggerInstance()).thenReturn(new CurioEventTrigger.Instance(ContextAwarePredicate.ANY, "event_beta"));

        trigger.addPlayerListener(advancements, listenerA);
        trigger.addPlayerListener(advancements, listenerB);

        // Unmatched event: neither listener fires
        trigger.trigger(player, "event_gamma");
        verify(listenerA, never()).run(Mockito.any());
        verify(listenerB, never()).run(Mockito.any());

        // Matching event: only listenerA fires
        trigger.trigger(player, "event_alpha");
        verify(listenerA, times(1)).run(advancements);
        verify(listenerB, never()).run(Mockito.any());

        // After removal: listenerA no longer fires
        trigger.removePlayerListener(advancements, listenerA);
        trigger.trigger(player, "event_alpha");
        verify(listenerA, times(1)).run(advancements);
    }

    @Test
    void playbookClassificationReturnsStaticSingletonsAndClientUtilsSafeHeadless() {
        for (CombatStyle style : CombatStyle.VALUES) {
            PlaybookStyleResolver.Classification first = PlaybookStyleResolver.Classification.active(style);
            PlaybookStyleResolver.Classification second = PlaybookStyleResolver.Classification.active(style);
            assertNotNull(first);
            assertSame(first, second, "Classification.active should return static singleton for " + style);
            assertEquals(style, first.style());
        }
        assertFalse(ClientUtils.isShiftKeyDown());
        assertFalse(ClientUtils.isIaijutsuEquipped());
        assertEquals(0, ClientUtils.getLovinsWrathWrath());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void bondWillTimeStopDoesNotTreatVanillaPigsAsTouhouMaid() throws Exception {
        net.minecraft.world.entity.Entity pig = mock(net.minecraft.world.entity.Entity.class);
        when(pig.getType()).thenReturn((net.minecraft.world.entity.EntityType) net.minecraft.world.entity.EntityType.PIG);
        java.lang.reflect.Method isMaid = BondWillTimeStopManager.class.getDeclaredMethod(
                "isTouhouMaid", net.minecraft.world.entity.Entity.class);
        isMaid.setAccessible(true);
        boolean result = (boolean) isMaid.invoke(null, pig);
        assertFalse(result, "Vanilla EntityType.PIG must not be mistaken for touhou_little_maid:maid when mod is absent");
    }

    @Test
    void iaijutsuTotemCheckReturnOnOtherThreadDoesNotCorruptServerDepth() throws Exception {
        // Trigger ACTIVE_HURT_FRAME_COUNT > 0 via reflection so onTotemCheckHead enters
        java.lang.reflect.Field hurtField = IaijutsuPenetrationHandler.class.getDeclaredField("ACTIVE_HURT_FRAME_COUNT");
        hurtField.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger activeHurt = (java.util.concurrent.atomic.AtomicInteger) hurtField.get(null);
        java.lang.reflect.Field totemField = IaijutsuPenetrationHandler.class.getDeclaredField("ACTIVE_TOTEM_CHECK_COUNT");
        totemField.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger activeTotem = (java.util.concurrent.atomic.AtomicInteger) totemField.get(null);

        activeHurt.incrementAndGet();
        try {
            IaijutsuPenetrationHandler.onTotemCheckHead();
            assertEquals(1, activeTotem.get());

            // Another thread with depth == 0 calling onTotemCheckReturn must NOT decrement activeTotem
            Thread stray = new Thread(IaijutsuPenetrationHandler::onTotemCheckReturn);
            stray.start();
            stray.join(5000L);
            assertEquals(1, activeTotem.get(), "Mismatched thread return must not zero ACTIVE_TOTEM_CHECK_COUNT");

            IaijutsuPenetrationHandler.onTotemCheckReturn();
            assertEquals(0, activeTotem.get());
        } finally {
            activeHurt.set(0);
            activeTotem.set(0);
            IaijutsuPenetrationHandler.cleanupLeakedThreadLocals();
        }
    }
}
