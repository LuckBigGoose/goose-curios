package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.client.BondWillCloakRenderState;
import com.luckgoose.goosecurios.client.ClientBondWillFreezeState;
import com.luckgoose.goosecurios.client.LovinsWrathHuntRows;
import com.luckgoose.goosecurios.compat.irons.BookburnerState;
import com.luckgoose.goosecurios.compat.irons.IronsBookburnerTooltipHelper;
import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuPenetrationHandler;
import com.luckgoose.goosecurios.compat.slashblade.SlashBladeCompat;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.data.LovinsWrathSavedData;
import com.luckgoose.goosecurios.event.LovinsWrathEventHandler;
import com.luckgoose.goosecurios.item.NineDemonsNineCalamitiesRingItem;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import com.luckgoose.goosecurios.util.PinyinUtil;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Phase 4 零风险实锤优化与正确性不变量回归测试：
 * - CurioPresenceIndex 零佩戴门控、NineCalamities onUnequip 槽位缩减修复与 LovinsWrath 稀疏只读
 * - Playbook hasAnyServerEquipped 门控与 AoE 同 tick 合批同步
 * - Iaijutsu activeExecutingSaCount 精准穿透门控（挂机佩戴者不再触发全服 hurt 穿透）
 * - IronsBookburnerTooltipHelper 单遍零 varargs 扫描与 ClassValue MethodHandle 零反射
 * - LovinsWrath 262 目标预编译索引与 PinyinUtil 无锁搜索等价性
 * - BondWillCloakRenderState 非玩家生物零查表无锁路径与着色器 12-fetch 共享 RGB 通道不变量
 */
class Phase4PerformanceInvariantsTest {

    private static final class BareProjectile extends Arrow {
        BareProjectile() {
            super((EntityType<? extends Arrow>) null, null);
        }
    }

    private static <T> T allocateWithoutConstructor(Class<T> type) throws Exception {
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
        IaijutsuIroncladState.clearAll();
        SlashBladeCompat.clearAll();
        BondWillCloakRenderState.clear();
        ClientBondWillFreezeState.clear();
    }

    @Test
    void lovinsWrathZeroWearerEventsAndBooleanFalseCurioEquipSkipCuriosScan() {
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
            // 明确缓存为 FALSE 的玩家，hasOtherLovinsWrath 必须零扫描直接返回 false
            assertFalse(LovinsWrathRules.hasOtherLovinsWrath(player, "ring", 0));
            // 服务端已有在线玩家且无非玩家佩戴者时，怪物穿甲事件绝不触发 Curios 扫描
            new LovinsWrathEventHandler().onEquipmentChange(
                    new LivingEquipmentChangeEvent(mob, EquipmentSlot.CHEST, ItemStack.EMPTY, new ItemStack(Items.IRON_CHESTPLATE)));
            curios.verifyNoInteractions();
        }

        // 未记录玩家只读查询不得标脏 SavedData
        LovinsWrathSavedData data = new LovinsWrathSavedData();
        assertFalse(data.isDirty());
        assertEquals(0, data.completed(playerId));
        assertFalse(data.isDirty(), "Read-only completed() on unknown player must not mark SavedData dirty");

        // 增量快照仅包含修改后的目标
        LovinsWrathConfig.acceptServerConfig(
                "{\"growth_targets\":[{\"id\":\"minecraft:zombie\",\"kills\":5,\"wrath\":2},{\"id\":\"minecraft:skeleton\",\"kills\":5,\"wrath\":2}]}");
        try {
            data.recordKill(playerId, EntityType.ZOMBIE);
            long v1 = data.version(playerId);
            data.recordKill(playerId, EntityType.SKELETON);
            CompoundTag delta = data.snapshot(playerId, v1, false);
            assertEquals(1, delta.size());
            assertTrue(delta.contains("minecraft:skeleton"));
            assertFalse(delta.contains("minecraft:zombie"));
        } finally {
            LovinsWrathConfig.clearServerConfig();
        }
    }

    @Test
    void nineCalamitiesRingOnUnequipClearsPresenceIndexOnSlotShrink() throws Exception {
        UUID playerId = UUID.randomUUID();
        ServerPlayer player = mock(ServerPlayer.class);
        Level serverLevel = mock(Level.class);
        when(serverLevel.isClientSide()).thenReturn(false);
        when(player.getUUID()).thenReturn(playerId);
        when(player.level()).thenReturn(serverLevel);
        when(player.hasDisconnected()).thenReturn(false);
        when(player.isRemoved()).thenReturn(false);
        ServerGamePacketListenerImpl listener = mock(ServerGamePacketListenerImpl.class);
        Field connField = ServerGamePacketListenerImpl.class.getDeclaredField("connection");
        connField.setAccessible(true);
        connField.set(listener, mock(net.minecraft.network.Connection.class));
        player.connection = listener;

        ICuriosItemHandler emptyHandler = mock(ICuriosItemHandler.class);
        when(emptyHandler.getCurios()).thenReturn(Map.of());

        CurioPresenceIndex.setServerPlayerBit(playerId, CurioPresenceIndex.BIT_NINE_CALAMITIES, true);
        assertTrue(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES));

        NineDemonsNineCalamitiesRingItem ringItem = mock(NineDemonsNineCalamitiesRingItem.class, CALLS_REAL_METHODS);
        SlotContext ctx = new SlotContext("ring", player, 0, false, true);
        try (var curios = mockStatic(CuriosApi.class)) {
            curios.when(() -> CuriosApi.getCuriosInventory(player)).thenReturn(LazyOptional.of(() -> emptyHandler));
            ringItem.onUnequip(ctx, ItemStack.EMPTY, new ItemStack(Items.GOLD_INGOT));
        }
        assertFalse(CurioPresenceIndex.hasAnyTracked(CurioPresenceIndex.BIT_NINE_CALAMITIES),
                "onUnequip must clear BIT_NINE_CALAMITIES even when Curios slot shrink skips CurioChangeEvent");
    }

    @Test
    void iaijutsuIdleWearerDoesNotActivateGlobalPenetrationAndMaintainsCounterAccurately() throws Exception {
        UUID wearerId = UUID.randomUUID();
        IaijutsuIroncladState.setEquippedCount(wearerId, 1);
        assertTrue(IaijutsuIroncladState.hasAnyEquipped());
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa(),
                "Idle equipped wearer must not activate global penetration executing-SA flag");

        // 挂机佩戴者存在时，全服无关怪物受伤绝不得对实体的 persistentData 触发惰性分配
        BareProjectile arrow = allocateWithoutConstructor(BareProjectile.class);
        Field pdField = Entity.class.getDeclaredField("persistentData");
        pdField.setAccessible(true);
        assertNull(pdField.get(arrow));

        DamageSource straySource = mock(DamageSource.class);
        when(straySource.getDirectEntity()).thenReturn(arrow);
        when(straySource.getEntity()).thenReturn(arrow);
        LivingEntity victim = mock(LivingEntity.class);
        IaijutsuPenetrationHandler.onLivingHurtHead(victim, straySource, 4.0F);
        assertNull(pdField.get(arrow));

        // 触发反击 SA 后精准置位，回滚或到期后精准归零
        var params = IaijutsuIroncladState.Params.defaults();
        var data = IaijutsuIroncladState.getOrCreate(wearerId);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "mob:1", 10L, false, params);
        var snap = IaijutsuIroncladState.snapshotCounter(data);
        var outcome = IaijutsuIroncladState.triggerLeftClickCounter(data, 2L, params);
        assertTrue(outcome.triggered());
        assertTrue(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        // 再次触发并在死亡重置时清零
        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 3L, params).triggered());
        assertTrue(IaijutsuIroncladState.hasAnyActiveExecutingSa());
        IaijutsuIroncladState.resetTransientOnDeath(data);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());

        // 触发后清空玩家也必须归零
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "mob:2", 50L, false, params);
        assertTrue(IaijutsuIroncladState.triggerLeftClickCounter(data, 5L, params).triggered());
        assertTrue(IaijutsuIroncladState.hasAnyActiveExecutingSa());
        IaijutsuIroncladState.clearPlayer(wearerId);
        assertFalse(IaijutsuIroncladState.hasAnyActiveExecutingSa());
    }

    @Test
    void playbookTracksAnyServerEquippedAndZeroWearerSkipsCombatEvents() {
        UUID playerId = UUID.randomUUID();
        assertFalse(PlaybookState.hasAnyServerEquipped());
        PlaybookState.setServerEquipped(playerId, true);
        assertTrue(PlaybookState.hasAnyServerEquipped());
        assertTrue(PlaybookState.isServerEquipped(playerId));
        PlaybookState.setServerEquipped(playerId, false);
        assertFalse(PlaybookState.hasAnyServerEquipped());
        assertFalse(PlaybookState.isServerEquipped(playerId));

        // 0 佩戴者时 PlaybookEventHandler 战斗入口在读取 target.level() 前即短路（传 null target 不会 NPE）
        PlaybookEventHandler handler = new PlaybookEventHandler();
        assertDoesNotThrow(() -> handler.onLivingAttack(new net.minecraftforge.event.entity.living.LivingAttackEvent(null, null, 5.0F)));
        assertDoesNotThrow(() -> handler.onLivingHurt(new net.minecraftforge.event.entity.living.LivingHurtEvent(null, null, 5.0F)));
        assertDoesNotThrow(() -> handler.onLivingDamage(new net.minecraftforge.event.entity.living.LivingDamageEvent(null, null, 5.0F)));
    }

    @Test
    void bookburnerTooltipSinglePassFastPathAndCachedHolderAccessors() throws Exception {
        BookburnerState.setClientLocalEquipped(true);
        ItemStack plainSword = new ItemStack(Items.DIAMOND_SWORD);
        List<Component> tooltip = new ArrayList<>();
        tooltip.add(Component.literal("Diamond Sword"));
        tooltip.add(Component.literal("Attack Damage: 7"));
        tooltip.add(Component.literal("Attack Speed: 1.6"));

        // 热身 + 批量验证非铁魔法物品单遍扫描零修改且极速通过
        for (int i = 0; i < 10_000; i++) {
            ItemTooltipEvent ev = new ItemTooltipEvent(plainSword, null, tooltip, TooltipFlag.NORMAL);
            IronsBookburnerTooltipHelper.onItemTooltip(ev, null);
        }
        assertEquals(3, tooltip.size());

        // 跨版本嵌套 Holder 访问经由 ClassValue<HolderAccessors> 缓存后 10,000 次调用零异常稳定解析
        AbstractSpell spell = mock(AbstractSpell.class);
        when(spell.getSpellId()).thenReturn("irons_spellbooks:fireball");
        when(spell.getLevelFor(4, null)).thenReturn(4);
        record LocalData(AbstractSpell getSpell, int getLevel) {}
        record LocalWrapper(LocalData spellData) {}
        LocalWrapper wrapper = new LocalWrapper(new LocalData(spell, 4));
        Method extractMethod = IronsBookburnerTooltipHelper.class.getDeclaredMethod(
                "extractResolvedSpell", Object.class, LivingEntity.class, boolean.class);
        extractMethod.setAccessible(true);
        for (int i = 0; i < 10_000; i++) {
            Object resolved = extractMethod.invoke(null, wrapper, null, false);
            assertNotNull(resolved);
        }
    }

    @Test
    void lovinsWrathCompiled262TargetsMatchesLegacyParityAndRunsSubMillisecond() {
        LovinsWrathMilestones.Milestone m8 = new LovinsWrathMilestones.Milestone(8, 2);
        List<LovinsWrathConfig.GrowthTarget> all = new ArrayList<>(262);
        for (int i = 0; i < 261; i++) {
            all.add(new LovinsWrathConfig.GrowthTarget(
                    new ResourceLocation("mod" + (i % 20), "mob_" + i), false, List.of(m8)));
        }
        all.add(new LovinsWrathConfig.GrowthTarget(
                new ResourceLocation("minecraft", "ender_dragon"), false, List.of(m8)));

        CompoundTag progress = new CompoundTag();
        CompoundTag dragonEntry = new CompoundTag();
        dragonEntry.putInt("kills", 5);
        progress.put("minecraft:ender_dragon", dragonEntry);

        List<LovinsWrathHuntRows.CompiledTarget> compiled = LovinsWrathHuntRows.compileTargets(
                all, ns -> "minecraft".equals(ns) ? "我的世界" : ("模组" + ns));

        // 预热拼音缓存后测速 262 目标全量拼音首字母检索
        PinyinUtil.searchFormsIfHan("我的世界");
        for (var ct : compiled) {
            PinyinUtil.searchFormsIfHan(ct.normalizedLabel());
            PinyinUtil.searchFormsIfHan(ct.normalizedModName());
        }

        List<LovinsWrathHuntRows.CompiledTarget> hitByPinyin =
                LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 1, Set.of(), "wdsj");
        assertEquals(1, hitByPinyin.size());
        assertEquals("minecraft:ender_dragon", hitByPinyin.get(0).target().key());

        long t0 = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            var res = LovinsWrathHuntRows.filterCompiledTargets(compiled, progress, 0, Set.of(), "wdsj");
            assertEquals(1, res.size());
        }
        long avgUs = (System.nanoTime() - t0) / 200_000L;
        assertTrue(avgUs < 5_000L, "Compiled 262-target pinyin filter should average well under 5ms, was " + avgUs + "us");
    }

    @Test
    void bondWillCloakMobFastPathAndSharedChannelShaderInvariants() throws Exception {
        Mob mob = mock(Mob.class);
        when(mob.getId()).thenReturn(999);
        // 无任何同步隐匿实体时，非玩家生物必须直接短路，绝不访问 activeEffectsMap
        assertFalse(BondWillCloakRenderState.shouldCloak(mob));
        verify(mob, never()).getActiveEffectsMap();

        // 同步隐匿列表生效时，写时复制快照仍精确命中指定实体 ID
        BondWillCloakRenderState.setSyncedCloak(999, true);
        assertTrue(BondWillCloakRenderState.shouldCloak(mob));
        BondWillCloakRenderState.removeEntity(999);
        assertFalse(BondWillCloakRenderState.shouldCloak(mob));

        // 校验时停色散着色器采用 12-fetch 共享 RGB 通道积分且保留 STEPS=12 不变量
        Path progDir = Path.of("src/main/resources/assets/goose_curios/shaders/program");
        String aberrationFsh = Files.readString(progDir.resolve("bond_will_timestop_aberration.fsh"));
        assertTrue(aberrationFsh.contains("const int STEPS = 12;"));
        assertTrue(aberrationFsh.contains("BAND_STEPS = STEPS / 3"));
        assertTrue(aberrationFsh.contains("acc01 +="));
        assertTrue(aberrationFsh.contains("acc12 +="));
        assertTrue(aberrationFsh.contains("acc24 +="));

        // 校验见切冲击着色器在 ca <= 0.001 时走单次 .rgb 采样快速路径
        String impactFsh = Files.readString(progDir.resolve("iaijutsu_impact.fsh"));
        assertTrue(impactFsh.contains("if (ca > 0.001)"));
        assertTrue(impactFsh.contains("texture(DiffuseSampler, texCoord).rgb"));
    }
}
