package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.advancement.CurioEventTrigger;
import com.luckgoose.goosecurios.client.BondWillCloakRenderState;
import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import com.luckgoose.goosecurios.client.IaijutsuCameraMotion;
import com.luckgoose.goosecurios.client.IaijutsuPoseController;
import com.luckgoose.goosecurios.client.LovinsWrathHuntRows;
import com.luckgoose.goosecurios.client.PlaybookMaskTransformClient;
import com.luckgoose.goosecurios.client.TacticalPanelProjection;
import com.luckgoose.goosecurios.combat.CombatStyle;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerTooltipHelper;
import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.compat.playbook.PlaybookStyleResolver;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.compat.tacz.CyberPsychosisState;
import com.luckgoose.goosecurios.compat.tacz.bondwill.BondWillSettings;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.item.BondWillItem;
import com.luckgoose.goosecurios.item.BookburnerTongueStudItem;
import com.luckgoose.goosecurios.item.CyberPsychosisItem;
import com.luckgoose.goosecurios.item.GunWitchsReceiverItem;
import com.luckgoose.goosecurios.item.IaijutsuIroncladItem;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.item.NineDemonsNineCalamitiesRingItem;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.item.UndertakerLanternItem;
import com.luckgoose.goosecurios.network.BondWillFreezeSyncPacket;
import com.luckgoose.goosecurios.network.BondWillImpactPacket;
import com.luckgoose.goosecurios.network.BondWillSyncPacket;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket;
import com.luckgoose.goosecurios.network.NineCalamitiesFloatingWandsSyncPacket.FloatingWandEntry;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.EntityPersistentDataPeek;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import com.luckgoose.goosecurios.util.PinyinUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 行为级性能与正确性回归测试（不绑定内部私有字段名、反射数量或实现细节）。
 */
class PerformanceRegressionTest {

    private static final class BareProjectile extends Arrow {
        BareProjectile() {
            super((EntityType<? extends Arrow>) null, null);
        }
    }

    private static <T> T allocateBare(Class<T> type) throws Exception {
        Class<?> objenesisCls = Class.forName("org.objenesis.ObjenesisStd");
        Object objenesis = objenesisCls.getDeclaredConstructor().newInstance();
        Method newInstance = objenesisCls.getMethod("newInstance", Class.class);
        return type.cast(newInstance.invoke(objenesis, type));
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanup() {
        CurioPresenceIndex.clearServer();
        PlaybookState.clearAll();
        BookburnerState.clearAll();
        BondWillState.clearAll();
        CyberPsychosisState.clearAll();
        IaijutsuIroncladState.clearAll();
        SlashBladeIaijutsuBridge.clearAll();
        IaijutsuPoseController.clear();
        IaijutsuCameraMotion.reset();
        PlaybookMaskTransformClient.clear();
        BondWillCloakRenderState.clear();
        ClientBondWillFreezeState.clear();
    }

    @Test
    void curioPresenceIndexTracksWearersAndIgnoresFakePlayers() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID mob = UUID.randomUUID();

        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));
        CurioPresenceIndex.setServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
        CurioPresenceIndex.setServerPlayerBit(p2, CurioPresenceIndex.BIT_LOVINS_WRATH, true);
        CurioPresenceIndex.setServerPlayerBit(p2, CurioPresenceIndex.BIT_NINE_CALAMITIES, true);
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));
        assertEquals(Boolean.TRUE, CurioPresenceIndex.getCachedServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH));
        assertEquals(Boolean.FALSE, CurioPresenceIndex.getCachedServerPlayerBit(p1, CurioPresenceIndex.BIT_NINE_CALAMITIES));

        CurioPresenceIndex.setServerPlayerBit(p1, CurioPresenceIndex.BIT_LOVINS_WRATH, false);
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));

        CurioPresenceIndex.setNonPlayerLovinsWrath(mob, true);
        CurioPresenceIndex.removeServerPlayer(p2);
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));

        CurioPresenceIndex.setNonPlayerLovinsWrath(mob, false);
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_LOVINS_WRATH));

        FakePlayer fake = mock(FakePlayer.class);
        UUID fakeId = UUID.randomUUID();
        when(fake.getUUID()).thenReturn(fakeId);
        when(fake.hasDisconnected()).thenReturn(false);
        when(fake.isRemoved()).thenReturn(false);
        CurioPresenceIndex.refreshServerPlayer(fake);
        assertNull(CurioPresenceIndex.getCachedServerPlayerBit(fakeId, CurioPresenceIndex.BIT_LOVINS_WRATH));
    }

    @Test
    void persistentDataPeekAndIdleIaijutsuDoNotAllocatePersistentData() throws Exception {
        BareProjectile arrow = allocateBare(BareProjectile.class);
        Field pdField = Entity.class.getDeclaredField("persistentData");
        pdField.setAccessible(true);
        assertNull(pdField.get(arrow));
        assertNull(EntityPersistentDataPeek.peek(arrow));
        assertNull(pdField.get(arrow));

        UUID wearerId = UUID.randomUUID();
        IaijutsuIroncladState.setEquippedCount(wearerId, 1);
        assertTrue(IaijutsuIroncladState.hasAnyEquipped());
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        DamageSource straySource = mock(DamageSource.class);
        when(straySource.getDirectEntity()).thenReturn(arrow);
        when(straySource.getEntity()).thenReturn(arrow);
        IaijutsuPenetrationHandler.onLivingHurtHead(mock(LivingEntity.class), straySource, 4.0F);
        assertNull(pdField.get(arrow));

        var params = IaijutsuIroncladState.Params.defaults();
        var data = IaijutsuIroncladState.getOrCreate(wearerId);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "mob:1", 10L, false, params);
        var snap = IaijutsuIroncladState.snapshotCounter(data);
        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 2L, params).triggered());
        assertTrue(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 3L, params).triggered());
        IaijutsuIroncladState.resetTransientOnDeath(data);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "mob:2", 50L, false, params);
        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 5L, params).triggered());
        IaijutsuIroncladState.clearPlayer(wearerId);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());
    }

    @Test
    void iaijutsuObjectSourceKeyAndPoseControllerIdleGatesWork() {
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.PlayerData data = new IaijutsuIroncladState.PlayerData();
        UUID bossUuid = UUID.randomUUID();
        UUID otherUuid = UUID.randomUUID();
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 100L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 102L, params));
        assertTrue(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 104L, params));
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(data, otherUuid, 105L, params));

        assertFalse(IaijutsuPoseController.hasActiveStances());
        IaijutsuPoseController.setEntityGuarding(42, false);
        IaijutsuPoseController.triggerClashReaction(77, false, false, false);
        assertFalse(IaijutsuPoseController.hasActiveStances());
        assertFalse(IaijutsuCameraMotion.isActive());
    }

    @Test
    void compiledEntityRuleSetMatchesExactWildcardAndRejectsUnqualified() {
        List<String> rules = List.of(
                "dummmmmmy:target_dummy",
                "  IllageAndSpillage:Magispeller ",
                "cataclysm:*",
                "zombie",
                ":skeleton",
                ""
        );
        var compiled = IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(rules);
        assertTrue(compiled.matches(new ResourceLocation("dummmmmmy", "target_dummy")));
        assertTrue(compiled.matches(new ResourceLocation("illageandspillage", "magispeller")));
        assertTrue(compiled.matches(new ResourceLocation("cataclysm", "ignis")));
        assertFalse(compiled.matches(new ResourceLocation("minecraft", "zombie")));
        assertFalse(compiled.matches(new ResourceLocation("minecraft", "skeleton")));
        assertFalse(compiled.matches(new ResourceLocation("goety", "apostle")));
        assertTrue(IaijutsuIroncladConfig.CompiledEntityRuleSet.compile(List.of("*"))
                .matches(new ResourceLocation("minecraft", "pig")));
        assertFalse(IaijutsuIroncladConfig.CompiledEntityRuleSet.EMPTY
                .matches(new ResourceLocation("minecraft", "pig")));
    }

    @Test
    void bondWillAndCyberStateLifecycleAndPacketsRoundTrip() {
        UUID p1 = UUID.randomUUID();
        assertFalse(BondWillState.hasAnyEquipped());
        BondWillState.setEquippedCount(p1, 1);
        assertTrue(BondWillState.isEquipped(p1));
        BondWillState.setEquippedCount(p1, 2);
        BondWillState.setEquippedCount(p1, 0);
        assertFalse(BondWillState.hasAnyEquipped());

        long ver = BondWillState.markDamageDealt(p1, 100);
        BondWillState.schedulePendingExposed(p1, ver, 105);
        assertFalse(BondWillState.consumeDuePendingExposed(p1, 104));
        assertTrue(BondWillState.consumeDuePendingExposed(p1, 105));
        BondWillState.putShotContext(p1, 777L, 0.45D, ver, true, 100);
        assertNotNull(BondWillState.getShotContext(p1, 777L, 120));
        BondWillState.cleanupShotContexts(800);
        assertNull(BondWillState.getShotContext(p1, 777L, 800));

        BondWillState.SyncSnapshot snapA = new BondWillState.SyncSnapshot(
                Float.floatToRawIntBits(0.0F), Float.floatToRawIntBits(0.0F),
                Float.floatToRawIntBits(2.0F), 0x7A, 0, 0);
        assertTrue(BondWillState.shouldSendSync(p1, snapA, false));
        assertFalse(BondWillState.shouldSendSync(p1, snapA, false));
        assertTrue(BondWillState.shouldSendSync(p1, snapA, true));

        CyberPsychosisState.setEquippedCount(p1, 1, 0.15D);
        Object created = CyberPsychosisState.putShotContext(p1, 123456L, true, 0.15D, false, 100);
        assertSame(created, CyberPsychosisState.commitShotContext(p1, 123456L, 101));
        assertNull(CyberPsychosisState.commitShotContext(p1, 123456L, 102));

        // Compact wire round-trips
        for (int mask = 0; mask <= BondWillSettings.VALID_MASK; mask++) {
            BondWillSyncPacket idle = new BondWillSyncPacket(0.45F, 0.90F, 2.00F, true, true, 37, false, 0.9F, mask);
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            BondWillSyncPacket.encode(idle, buf);
            int compactBytes = buf.readableBytes();
            BondWillSyncPacket dec = BondWillSyncPacket.decode(buf);
            assertEquals(mask, dec.settingsMask());
            assertFalse(dec.timeStopActive());
            buf.release();

            BondWillSyncPacket ts = new BondWillSyncPacket(1.0F, 2.0F, 2.0F, true, true, 0, true, 0.625F, mask);
            FriendlyByteBuf tsBuf = new FriendlyByteBuf(Unpooled.buffer());
            BondWillSyncPacket.encode(ts, tsBuf);
            assertEquals(compactBytes + 4, tsBuf.readableBytes());
            assertEquals(0.625F, BondWillSyncPacket.decode(tsBuf).timeStopCountdownProgress(), 1.0E-6F);
            tsBuf.release();
        }

        UUID uid = UUID.randomUUID();
        FriendlyByteBuf bufF = new FriendlyByteBuf(Unpooled.buffer());
        FriendlyByteBuf bufU = new FriendlyByteBuf(Unpooled.buffer());
        BondWillFreezeSyncPacket.encode(new BondWillFreezeSyncPacket(42, uid, true, 1.5, 64.0, -3.25, 12.5F, -90.0F), bufF);
        BondWillFreezeSyncPacket.encode(new BondWillFreezeSyncPacket(42, uid, false, 0, 0, 0, 0, 0), bufU);
        assertEquals(32, bufF.readableBytes() - bufU.readableBytes());
        bufF.release();
        bufU.release();

        FriendlyByteBuf bufFx = new FriendlyByteBuf(Unpooled.buffer());
        IaijutsuFxPacket stance = IaijutsuFxPacket.guardStance(99, true);
        IaijutsuFxPacket.encode(stance, bufFx);
        assertTrue(bufFx.readableBytes() <= 8);
        assertEquals(stance, IaijutsuFxPacket.decode(bufFx));
        bufFx.clear();
        IaijutsuFxPacket clash = IaijutsuFxPacket.guardClash(99, 1, 2, 3, 45F, 12F,
                IaijutsuIroncladState.GuardGrade.PERFECT_GUARD, true, false, true);
        IaijutsuFxPacket.encode(clash, bufFx);
        assertEquals(clash, IaijutsuFxPacket.decode(bufFx));
        bufFx.clear();
        PlaybookSyncPacket pbEmpty = PlaybookSyncPacket.empty();
        PlaybookSyncPacket.encode(pbEmpty, bufFx);
        assertEquals(pbEmpty, PlaybookSyncPacket.decode(bufFx));
        bufFx.clear();
        PlaybookMaskSyncPacket pbMask = new PlaybookMaskSyncPacket(uid, true, -1, -1,
                PlaybookMaskSyncPacket.Action.SYNC, PlaybookSettings.DEFAULT_MASK);
        PlaybookMaskSyncPacket.encode(pbMask, bufFx);
        assertEquals(pbMask, PlaybookMaskSyncPacket.decode(bufFx));
        bufFx.clear();
        PlaybookFxPacket pbFx = new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO, 1, 2, 3, 0xFF00AA, 3, -1, 0, -1);
        PlaybookFxPacket.encode(pbFx, bufFx);
        assertEquals(pbFx, PlaybookFxPacket.decode(bufFx));
        bufFx.clear();
        BondWillImpactPacket bwImp = new BondWillImpactPacket(-1, -1, 0.75F);
        BondWillImpactPacket.encode(bwImp, bufFx);
        assertEquals(6, bufFx.readableBytes());
        BondWillImpactPacket decImp = BondWillImpactPacket.decode(bufFx);
        assertEquals(-1, decImp.entityId());
        assertEquals(0.75F, decImp.progress(), 1.0E-6F);
        bufFx.release();
    }

    @Test
    void nineCalamitiesDeltaPacketAndUnequipClearWork() throws Exception {
        UUID playerUuid = UUID.randomUUID();
        ItemStack stackA = new ItemStack(Items.BLAZE_ROD);
        stackA.getOrCreateTag().putString("focus", "goety:soul_bolt_focus");
        NineCalamitiesFloatingWandsSyncPacket full = new NineCalamitiesFloatingWandsSyncPacket(
                playerUuid, true, List.of(new FloatingWandEntry(1, stackA, 0xFF6B35)),
                true, false, 40, 10, false, 0, true);
        NineCalamitiesFloatingWandsSyncPacket delta = new NineCalamitiesFloatingWandsSyncPacket(
                playerUuid, true, List.of(), true, true, 40, 20, true, 2, false);
        FriendlyByteBuf fullBuf = new FriendlyByteBuf(Unpooled.buffer());
        FriendlyByteBuf deltaBuf = new FriendlyByteBuf(Unpooled.buffer());
        NineCalamitiesFloatingWandsSyncPacket.encode(full, fullBuf);
        NineCalamitiesFloatingWandsSyncPacket.encode(delta, deltaBuf);
        assertTrue(deltaBuf.readableBytes() < fullBuf.readableBytes());
        assertFalse(NineCalamitiesFloatingWandsSyncPacket.decode(deltaBuf).wandsIncluded());
        fullBuf.release();
        deltaBuf.release();

        ServerPlayer player = mock(ServerPlayer.class);
        Level serverLevel = mock(Level.class);
        when(serverLevel.isClientSide()).thenReturn(false);
        when(player.getUUID()).thenReturn(playerUuid);
        when(player.level()).thenReturn(serverLevel);
        ServerGamePacketListenerImpl listener = mock(ServerGamePacketListenerImpl.class);
        Field connField = ServerGamePacketListenerImpl.class.getDeclaredField("connection");
        connField.setAccessible(true);
        connField.set(listener, mock(net.minecraft.network.Connection.class));
        player.connection = listener;
        ICuriosItemHandler emptyHandler = mock(ICuriosItemHandler.class);
        when(emptyHandler.getCurios()).thenReturn(Map.of());

        CurioPresenceIndex.setServerPlayerBit(playerUuid, CurioPresenceIndex.BIT_NINE_CALAMITIES, true);
        NineDemonsNineCalamitiesRingItem ringItem = mock(NineDemonsNineCalamitiesRingItem.class, CALLS_REAL_METHODS);
        try (var curios = mockStatic(CuriosApi.class)) {
            curios.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> emptyHandler));
            ringItem.onUnequip(new SlotContext("ring", player, 0, false, true), ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT));
        }
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));
    }

    @Test
    void playbookZeroWearerTransformAndBookburnerTooltipFastPathWork() {
        UUID playerId = UUID.randomUUID();
        PlaybookState.setServerEquipped(playerId, true);
        assertTrue(PlaybookState.hasAnyServerEquipped());
        PlaybookState.setServerEquipped(playerId, false);
        assertFalse(PlaybookState.hasAnyServerEquipped());

        PlaybookEventHandler handler = new PlaybookEventHandler();
        assertDoesNotThrow(() -> handler.onLivingAttack(new LivingAttackEvent(null, null, 5.0F)));
        assertDoesNotThrow(() -> handler.onLivingHurt(new LivingHurtEvent(null, null, 5.0F)));
        assertDoesNotThrow(() -> handler.onLivingDamage(new LivingDamageEvent(null, null, 5.0F)));

        for (CombatStyle style : CombatStyle.VALUES) {
            assertEquals(style, PlaybookStyleResolver.Classification.active(style).style());
        }

        PlaybookMaskTransformClient.acceptSync(new PlaybookMaskSyncPacket(
                playerId, true, 3, 2, PlaybookMaskSyncPacket.Action.FACE_CHANGE, PlaybookSettings.DEFAULT_MASK));
        assertTrue(PlaybookMaskTransformClient.hasAnyActiveTransform());
        assertNull(PlaybookMaskTransformClient.getActiveTransform(playerId, System.currentTimeMillis() + 10_000L));
        assertFalse(PlaybookMaskTransformClient.hasAnyActiveTransform());

        BookburnerState.setClientLocalEquipped(true);
        List<Component> tooltip = new ArrayList<>(List.of(Component.literal("Diamond Sword")));
        IronsBookburnerTooltipHelper.onItemTooltip(
                new ItemTooltipEvent(new ItemStack(Items.DIAMOND_SWORD), null, tooltip, TooltipFlag.NORMAL), null);
        assertEquals(1, tooltip.size());
    }

    @Test
    void lovinsWrathSparseReadCompiledSearchAndZeroWearerSkipWork() {
        UUID playerId = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        Level serverLevel = mock(Level.class);
        when(serverLevel.isClientSide()).thenReturn(false);
        when(player.getUUID()).thenReturn(playerId);
        when(player.level()).thenReturn(serverLevel);
        CurioPresenceIndex.setServerPlayerBit(playerId, CurioPresenceIndex.BIT_LOVINS_WRATH, false);

        Mob mob = mock(Mob.class);
        when(mob.level()).thenReturn(serverLevel);
        when(mob.getUUID()).thenReturn(UUID.randomUUID());
        try (var curios = mockStatic(CuriosApi.class)) {
            assertFalse(LovinsWrathRules.hasOtherLovinsWrath(player, "ring", 0));
            new LovinsWrathEventHandler().onEquipmentChange(
                    new LivingEquipmentChangeEvent(mob, EquipmentSlot.CHEST, ItemStack.EMPTY, new ItemStack(Items.IRON_CHESTPLATE)));
            curios.verifyNoInteractions();
        }

        LovinsWrathSavedData savedData = new LovinsWrathSavedData();
        assertEquals(0, savedData.completed(playerId));
        assertFalse(savedData.isDirty());

        LovinsWrathMilestones.Milestone m10 = new LovinsWrathMilestones.Milestone(10, 1);
        LovinsWrathConfig.GrowthTarget tLow = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "zombie"), false, List.of(m10));
        LovinsWrathConfig.GrowthTarget tHigh = new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "ender_dragon"), false, List.of(m10));
        CompoundTag progress = new CompoundTag();
        CompoundTag highTag = new CompoundTag();
        highTag.putInt("kills", 8);
        progress.put(tHigh.key(), highTag);

        var compiled = LovinsWrathHuntRows.compileTargets(
                List.of(tLow, tHigh), ns -> "我的世界");
        var pending = LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, Set.of(), "");
        assertEquals(List.of(tHigh.key(), tLow.key()), pending.stream().map(c -> c.target().key()).toList());
        var byPinyin = LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, Set.of(), "wdsj");
        assertEquals(2, byPinyin.size());
        assertEquals(PinyinUtil.toPinyin("末影龙"), PinyinUtil.searchForms("末影龙").full());
    }

    @Test
    @SuppressWarnings("unchecked")
    void curioEventTriggerCloakFastPathProjectionAndItemsWork() {
        CurioEventTrigger trigger = new CurioEventTrigger();
        ServerPlayer player = mock(ServerPlayer.class);
        PlayerAdvancements adv = mock(PlayerAdvancements.class);
        when(player.getAdvancements()).thenReturn(adv);
        CriterionTrigger.Listener<CurioEventTrigger.Instance> listenerA = mock(CriterionTrigger.Listener.class);
        when(listenerA.getTriggerInstance()).thenReturn(new CurioEventTrigger.Instance(ContextAwarePredicate.ANY, "event_alpha"));
        trigger.addPlayerListener(adv, listenerA);
        trigger.trigger(player, "event_other");
        verify(listenerA, never()).run(Mockito.any());
        trigger.trigger(player, "event_alpha");
        verify(listenerA, times(1)).run(adv);

        Mob mob = mock(Mob.class);
        when(mob.getId()).thenReturn(999);
        assertFalse(BondWillCloakRenderState.shouldCloak(mob));
        verify(mob, never()).getActiveEffectsMap();
        BondWillCloakRenderState.setSyncedCloak(999, true);
        assertTrue(BondWillCloakRenderState.shouldCloak(mob));

        TacticalPanelProjection p = new TacticalPanelProjection(640, 360, 120, 60, 260, 200, 0.0F, 0.5F, -6.5F, 1.1F, 520.0F);
        TacticalPanelProjection.LocalPoint screen = p.project(130.0F, 95.0F);
        TacticalPanelProjection.LocalPoint back = p.unproject(screen.x(), screen.y());
        assertNotNull(back);
        assertEquals(130.0D, back.x(), 1.0E-3D);
        assertEquals(95.0D, back.y(), 1.0E-3D);

        assertFalse(ClientUtils.isShiftKeyDown());
        assertEquals(BondWillConfig.Params.defaults(), BondWillConfig.Params.fromConfig());
        assertEquals(CyberPsychosisConfig.Params.defaults(), CyberPsychosisConfig.Params.fromConfig());
        assertTrue(GooseClientConfig.bondWillHeadshotGuide());

        List<Item> items = List.of(
                mock(BondWillItem.class, CALLS_REAL_METHODS),
                mock(BookburnerTongueStudItem.class, CALLS_REAL_METHODS),
                mock(CyberPsychosisItem.class, CALLS_REAL_METHODS),
                mock(GunWitchsReceiverItem.class, CALLS_REAL_METHODS),
                mock(IaijutsuIroncladItem.class, CALLS_REAL_METHODS),
                mock(LovinsWrathItem.class, CALLS_REAL_METHODS),
                mock(NineDemonsNineCalamitiesRingItem.class, CALLS_REAL_METHODS),
                mock(ThousandMasksPlaybookItem.class, CALLS_REAL_METHODS),
                mock(UndertakerLanternItem.class, CALLS_REAL_METHODS)
        );
        for (Item item : items) {
            Component first = item.getName(ItemStack.EMPTY);
            Component second = item.getName(ItemStack.EMPTY);
            assertNotSame(first, second);
            assertNotNull(first.getStyle().getColor());
        }
        assertEquals(ChatFormatting.DARK_RED.getColor(),
                mock(LovinsWrathItem.class, CALLS_REAL_METHODS).getName(ItemStack.EMPTY).getStyle().getColor().getValue());

        List<Component> undertakerTip = new ArrayList<>();
        assertDoesNotThrow(() -> mock(UndertakerLanternItem.class, CALLS_REAL_METHODS)
                .appendHoverText(ItemStack.EMPTY, null, undertakerTip, TooltipFlag.NORMAL));
        assertFalse(undertakerTip.isEmpty());
        List<Component> receiverTip = new ArrayList<>();
        assertDoesNotThrow(() -> mock(GunWitchsReceiverItem.class, CALLS_REAL_METHODS)
                .appendHoverText(ItemStack.EMPTY, null, receiverTip, TooltipFlag.NORMAL));
        assertFalse(receiverTip.isEmpty());
    }
}
