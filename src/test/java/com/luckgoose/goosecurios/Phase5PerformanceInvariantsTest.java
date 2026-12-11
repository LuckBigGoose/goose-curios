package com.luckgoose.goosecurios;

import com.luckgoose.goosecurios.client.IaijutsuCameraMotion;
import com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.compat.tacz.BondWillState;
import com.luckgoose.goosecurios.config.IaijutsuIroncladConfig;
import com.luckgoose.goosecurios.event.GoetyEventBridge;
import com.luckgoose.goosecurios.network.BondWillFreezeSyncPacket;
import com.luckgoose.goosecurios.network.BondWillImpactPacket;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookFxPacket;
import com.luckgoose.goosecurios.network.PlaybookMaskSyncPacket;
import com.luckgoose.goosecurios.network.PlaybookSyncPacket;
import com.luckgoose.goosecurios.util.GooseEntityExt;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 5 架构级性能优化不变量与回归测试：
 * <ul>
 *   <li>ASM {@code @SubscribeEvent} 真实 Forge EventBus 注册与派发验证（排除内部类可见性/IllegalAccessError 隐患）</li>
 *   <li>{@link BondWillState} 单一 {@code PlayerData} 结构体状态机完整性、计数与清理验证</li>
 *   <li>{@link PlaybookEventHandler} 与 {@link IaijutsuEventHandler} 状态跃迁 + 客户端时钟预测节流验证</li>
 *   <li>紧凑网络包编码字节收缩与全字段无损往返验证（{@code -1} 负值、解冻短包、按 {@code Kind} 条件编码）</li>
 *   <li>{@link TacticalPanelTarget} 零额外显存屏幕图集脏卡片缓存命中/重叠回退验证</li>
 *   <li>{@link IaijutsuIroncladState} 非 String {@code Object} 攻击源键（UUID 等零字符串拼接）兼容验证</li>
 *   <li>{@link GooseEntityExt} 侵入式扩展接口完整性与 {@link IaijutsuCameraMotion} 空闲短路验证</li>
 * </ul>
 */
class Phase5PerformanceInvariantsTest {

    @AfterEach
    void cleanup() {
        BondWillState.clearAll();
        IaijutsuCameraMotion.reset();
        IaijutsuIroncladConfig.invalidateConfigCache();
    }

    @Test
    void asmEventListenersGenerateRealForgeAsmHandlersAndDispatchCleanly() throws Exception {
        Class<?> goetyCls = GoetyEventBridge.GoetyAsmListener.class;
        Class<?> pbGoetyCls = Class.forName("com.luckgoose.goosecurios.compat.playbook.PlaybookGoetyBridge$GoetyAsmListener");
        Class<?> ironsCls = Class.forName("com.luckgoose.goosecurios.compat.irons.IronsBookburnerBridge$IronsAsmListener");
        Class<?> sbCls = Class.forName("com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge$SlashBladeForgeAsmListener");

        Constructor<?> goetyCtor = goetyCls.getDeclaredConstructors()[0];
        goetyCtor.setAccessible(true);
        Constructor<?> pbCtor = pbGoetyCls.getDeclaredConstructor();
        pbCtor.setAccessible(true);
        Constructor<?> ironsCtor = ironsCls.getDeclaredConstructor();
        ironsCtor.setAccessible(true);
        Constructor<?> sbCtor = sbCls.getDeclaredConstructor();
        sbCtor.setAccessible(true);

        Object[] instances = {
                goetyCtor.newInstance((Object) null),
                pbCtor.newInstance(),
                ironsCtor.newInstance(),
                sbCtor.newInstance()
        };

        // 1. 验证全部 4 个 ASM 监听器类及其外围桥接类均为 public，并用真实 Forge ASMEventHandler 生成每个方法的 ASM 字节码封装
        int totalAsmMethods = 0;
        for (Object instance : instances) {
            Class<?> cls = instance.getClass();
            assertTrue(Modifier.isPublic(cls.getModifiers()), "ASM listener must be public: " + cls.getName());
            assertTrue(Modifier.isPublic(cls.getDeclaringClass().getModifiers()),
                    "Enclosing bridge must be public for ASM handler access: " + cls.getDeclaringClass().getName());
            int subCount = 0;
            for (Method m : cls.getDeclaredMethods()) {
                if (m.isAnnotationPresent(SubscribeEvent.class)) {
                    assertTrue(Modifier.isPublic(m.getModifiers()), "ASM handler method must be public: " + m);
                    assertFalse(Modifier.isStatic(m.getModifiers()), "Instance ASM handler method must not be static: " + m);
                    assertEquals(1, m.getParameterCount(), "ASM handler method must take 1 Event arg: " + m);
                    // 直接驱动 Forge 真实 ASMEventHandler 字节码生成（与运行时 MinecraftForge.EVENT_BUS.register 完全一致）
                    var asmFactory = new net.minecraftforge.eventbus.ClassLoaderFactory();
                    var asmHandler = new net.minecraftforge.eventbus.ASMEventHandler(asmFactory, instance, m, false);
                    if (m.getParameterTypes()[0] == TickEvent.ServerTickEvent.class) {
                        assertDoesNotThrow(() -> asmHandler.invoke(
                                new TickEvent.ServerTickEvent(TickEvent.Phase.END, () -> false, null)));
                    }
                    subCount++;
                    totalAsmMethods++;
                }
            }
            assertTrue(subCount >= 2, "Expected >=2 @SubscribeEvent methods on " + cls.getName());
        }
        assertEquals(16, totalAsmMethods, "Expected 2+4+7+3 = 16 ASM @SubscribeEvent handlers across 4 bridges");
    }

    @Test
    void bondWillConsolidatedPlayerDataPreservesLifecycleAndCounts() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        assertFalse(BondWillState.hasAnyEquipped());
        assertFalse(BondWillState.hasAnyPendingOrActiveWork());

        BondWillState.setEquippedCount(p1, 1);
        assertTrue(BondWillState.hasAnyEquipped());
        assertTrue(BondWillState.isEquipped(p1));
        assertFalse(BondWillState.isEquipped(p2));

        // 重复设置 >0 不重复递增计数
        BondWillState.setEquippedCount(p1, 2);
        BondWillState.setEquippedCount(p1, 0);
        assertFalse(BondWillState.hasAnyEquipped());
        assertFalse(BondWillState.isEquipped(p1));

        // 战斗版本、延迟暴露与射击上下文
        long ver = BondWillState.markDamageDealt(p1, 100);
        BondWillState.schedulePendingExposed(p1, ver, 105);
        assertFalse(BondWillState.consumeDuePendingExposed(p1, 104));
        assertTrue(BondWillState.consumeDuePendingExposed(p1, 105));
        assertFalse(BondWillState.consumeDuePendingExposed(p1, 106));

        BondWillState.putShotContext(p1, 777L, 0.45D, ver, true, 100);
        assertNotNull(BondWillState.getShotContext(p1, 777L, 120));
        BondWillState.cleanupShotContexts(800);
        assertNull(BondWillState.getShotContext(p1, 777L, 800));

        // 过期清理后空条目自动移除
        BondWillState.cleanupStaleData(5000, 1000);
        assertFalse(BondWillState.hasAnyPendingOrActiveWork());
    }

    @Test
    void compactWirePacketsRoundTripAndShrinkPayloadSize() throws Exception {
        // 1. BondWillFreezeSyncPacket: unfreeze 省略 32 字节坐标与旋转
        UUID uid = UUID.randomUUID();
        BondWillFreezeSyncPacket frozenPkt = new BondWillFreezeSyncPacket(42, uid, true, 1.5, 64.0, -3.25, 12.5F, -90.0F);
        BondWillFreezeSyncPacket unfrozenPkt = new BondWillFreezeSyncPacket(42, uid, false, 0, 0, 0, 0, 0);
        FriendlyByteBuf bufF = new FriendlyByteBuf(Unpooled.buffer());
        FriendlyByteBuf bufU = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BondWillFreezeSyncPacket.encode(frozenPkt, bufF);
            BondWillFreezeSyncPacket.encode(unfrozenPkt, bufU);
            assertEquals(32, bufF.readableBytes() - bufU.readableBytes(),
                    "Unfreeze packet should omit 3 doubles + 2 floats (32 bytes)");
            BondWillFreezeSyncPacket decF = BondWillFreezeSyncPacket.decode(bufF);
            BondWillFreezeSyncPacket decU = BondWillFreezeSyncPacket.decode(bufU);
            var fFrozen = BondWillFreezeSyncPacket.class.getDeclaredField("frozen");
            var fX = BondWillFreezeSyncPacket.class.getDeclaredField("x");
            var fUuid = BondWillFreezeSyncPacket.class.getDeclaredField("entityUuid");
            fFrozen.setAccessible(true);
            fX.setAccessible(true);
            fUuid.setAccessible(true);
            assertTrue((Boolean) fFrozen.get(decF));
            assertEquals(1.5, (Double) fX.get(decF), 1.0E-6);
            assertFalse((Boolean) fFrozen.get(decU));
            assertEquals(uid, fUuid.get(decU));
        } finally {
            bufF.release();
            bufU.release();
        }

        // 2. IaijutsuFxPacket: GUARD_STANCE / TARGET_ECHO 仅 3-5 字节（原 ~42 字节）
        IaijutsuFxPacket stance = IaijutsuFxPacket.guardStance(99, true);
        IaijutsuFxPacket echo = IaijutsuFxPacket.targetEcho(100, true, true);
        IaijutsuFxPacket motion = IaijutsuFxPacket.syncMotion(99, "slashblade:judgement_cut", 0.6F);
        IaijutsuFxPacket broken = IaijutsuFxPacket.guardBroken(99, 10.0, 20.0, 30.0);
        IaijutsuFxPacket clash = IaijutsuFxPacket.guardClash(99, 1.0, 2.0, 3.0, 45.0F, 12.0F,
                IaijutsuIroncladState.GuardGrade.PERFECT_GUARD, true, false, true);
        FriendlyByteBuf bufFx = new FriendlyByteBuf(Unpooled.buffer());
        try {
            IaijutsuFxPacket.encode(stance, bufFx);
            assertTrue(bufFx.readableBytes() <= 8, "GUARD_STANCE packet should be compact, was " + bufFx.readableBytes());
            assertEquals(stance, IaijutsuFxPacket.decode(bufFx));
            bufFx.clear();

            IaijutsuFxPacket.encode(echo, bufFx);
            assertTrue(bufFx.readableBytes() <= 8, "TARGET_ECHO packet should be compact, was " + bufFx.readableBytes());
            assertEquals(echo, IaijutsuFxPacket.decode(bufFx));
            bufFx.clear();

            IaijutsuFxPacket.encode(motion, bufFx);
            assertEquals(motion, IaijutsuFxPacket.decode(bufFx));
            bufFx.clear();

            IaijutsuFxPacket.encode(broken, bufFx);
            assertEquals(broken, IaijutsuFxPacket.decode(bufFx));
            bufFx.clear();

            IaijutsuFxPacket.encode(clash, bufFx);
            assertEquals(clash, IaijutsuFxPacket.decode(bufFx));
        } finally {
            bufFx.release();
        }

        // 3. PlaybookSyncPacket / PlaybookMaskSyncPacket / PlaybookFxPacket / BondWillImpactPacket 负值 -1 单字节编码往返
        PlaybookSyncPacket pbEmpty = PlaybookSyncPacket.empty();
        PlaybookMaskSyncPacket pbMask = new PlaybookMaskSyncPacket(uid, true, -1, -1,
                PlaybookMaskSyncPacket.Action.SYNC, PlaybookSettings.DEFAULT_MASK);
        PlaybookFxPacket pbFx = new PlaybookFxPacket(PlaybookFxPacket.Kind.SPOTLIGHT_ECHO, 1, 2, 3, 0xFF00AA, 3, -1, 0, -1);
        BondWillImpactPacket bwImp = new BondWillImpactPacket(-1, -1, 0.75F);
        FriendlyByteBuf bufOther = new FriendlyByteBuf(Unpooled.buffer());
        try {
            PlaybookSyncPacket.encode(pbEmpty, bufOther);
            assertEquals(pbEmpty, PlaybookSyncPacket.decode(bufOther));
            bufOther.clear();

            PlaybookMaskSyncPacket.encode(pbMask, bufOther);
            assertEquals(pbMask, PlaybookMaskSyncPacket.decode(bufOther));
            bufOther.clear();

            PlaybookFxPacket.encode(pbFx, bufOther);
            assertEquals(pbFx, PlaybookFxPacket.decode(bufOther));
            bufOther.clear();

            BondWillImpactPacket.encode(bwImp, bufOther);
            assertEquals(6, bufOther.readableBytes(), "Impact packet with -1/-1 should encode as 1+1+4=6 bytes");
            BondWillImpactPacket decImp = BondWillImpactPacket.decode(bufOther);
            assertEquals(-1, decImp.getEntityId());
            assertEquals(-1, decImp.getShooterEntityId());
            assertEquals(0.75F, decImp.getProgress(), 1.0E-6F);
        } finally {
            bufOther.release();
        }
    }

    @Test
    void playbookAndIaijutsuSyncSuppressSteadyCountdownsAndTriggerOnTransitions() throws Exception {
        // 1. Playbook: 稳态倒计时每 tick 递减 1 时不重复发包，直到 40 tick 漂移校准或离散状态跳变
        PlaybookSyncPacket basePb = new PlaybookSyncPacket(
                true, 3, 1, 2, 0x21, 4, 1, 2, 48, 48, 0, 100, 1.35F, PlaybookSettings.DEFAULT_MASK, true, 30);
        Method pbShouldSend = PlaybookEventHandler.class.getDeclaredMethod(
                "shouldSendPlaybookSync",
                Class.forName("com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler$SentSyncState"),
                PlaybookSyncPacket.class, long.class, boolean.class);
        pbShouldSend.setAccessible(true);
        Constructor<?> pbSentCtor = Class.forName(
                "com.luckgoose.goosecurios.compat.playbook.PlaybookEventHandler$SentSyncState")
                .getDeclaredConstructor(PlaybookSyncPacket.class, long.class);
        pbSentCtor.setAccessible(true);
        Object sentPb = pbSentCtor.newInstance(basePb, 1000L);

        // 3 tick 后 patience=45, quickSwap=27（与客户端预测完全吻合）-> 不发包
        PlaybookSyncPacket tick3Pb = new PlaybookSyncPacket(
                true, 3, 1, 2, 0x21, 4, 1, 2, 45, 48, 0, 100, 1.35F, PlaybookSettings.DEFAULT_MASK, true, 27);
        assertFalse((Boolean) pbShouldSend.invoke(null, sentPb, tick3Pb, 1003L, false));

        // 阶位变化（离散跃迁）-> 立即发包
        PlaybookSyncPacket tierUpPb = new PlaybookSyncPacket(
                true, 4, 1, 2, 0x21, 4, 1, 2, 45, 48, 0, 100, 1.50F, PlaybookSettings.DEFAULT_MASK, true, 27);
        assertTrue((Boolean) pbShouldSend.invoke(null, sentPb, tierUpPb, 1003L, false));

        // 耐看度倒计时被重置（跳变）-> 立即发包
        PlaybookSyncPacket resetPatiencePb = new PlaybookSyncPacket(
                true, 3, 1, 2, 0x21, 4, 1, 2, 48, 48, 0, 100, 1.35F, PlaybookSettings.DEFAULT_MASK, true, 27);
        assertTrue((Boolean) pbShouldSend.invoke(null, sentPb, resetPatiencePb, 1003L, false));

        // 达到 40 tick 漂移校准阈值且倒计时活跃 -> 发包校准
        PlaybookSyncPacket tick40Pb = new PlaybookSyncPacket(
                true, 3, 1, 2, 0x21, 4, 1, 2, 8, 48, 0, 100, 1.35F, PlaybookSettings.DEFAULT_MASK, false, 0);
        assertTrue((Boolean) pbShouldSend.invoke(null, sentPb, tick40Pb, 1040L, false));

        // 2. Iaijutsu: 反击窗口/冷却倒计时稳态递减与纳刀充能平滑推进时不刷屏，跨层/切换阶段立即发包
        Method iaiShouldSend = IaijutsuEventHandler.class.getDeclaredMethod(
                "shouldSendIaijutsuSync",
                Class.forName("com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler$SentSyncState"),
                IaijutsuSyncPacket.class, long.class, boolean.class, double.class, int.class);
        iaiShouldSend.setAccessible(true);
        Constructor<?> iaiSentCtor = Class.forName(
                "com.luckgoose.goosecurios.compat.slashblade.IaijutsuEventHandler$SentSyncState")
                .getDeclaredConstructor(IaijutsuSyncPacket.class, long.class);
        iaiSentCtor.setAccessible(true);

        IaijutsuSyncPacket baseIai = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.COUNTER_READY.ordinal(),
                2.0F, 5, 0, 6, 11, 0, 2, 60, 60, 0, 40, 0, 10,
                (byte) IaijutsuIroncladState.GuardGrade.PERFECT_GUARD.ordinal(), 1, 7L,
                IaijutsuSettings.DEFAULT_MASK, 60, false);
        Object sentIai = iaiSentCtor.newInstance(baseIai, 2000L);

        // 6 tick 后 counterWindow=54, rankHold=54 -> 客户端已精确预测 -> 抑制发包
        IaijutsuSyncPacket tick6Iai = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.COUNTER_READY.ordinal(),
                2.0F, 5, 0, 6, 11, 0, 2, 54, 60, 0, 40, 0, 10,
                (byte) IaijutsuIroncladState.GuardGrade.PERFECT_GUARD.ordinal(), 1, 7L,
                IaijutsuSettings.DEFAULT_MASK, 54, false);
        assertFalse((Boolean) iaiShouldSend.invoke(null, sentIai, tick6Iai, 2006L, false, 1.0D, 3));

        // 纳刀平滑充能（0.0 -> 0.30 @ 6 ticks, rate=1.0/s）-> 抑制发包；跨整层（0.0 -> 1.0）-> 立即发包
        IaijutsuSyncPacket chargeStart = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.IDLE.ordinal(),
                0.0F, 5, 0, 6, 11, 0, 2, 0, 60, 0, 40, 0, 10,
                (byte) IaijutsuIroncladState.GuardGrade.NONE.ordinal(), 0, 7L,
                IaijutsuSettings.DEFAULT_MASK, 0, false);
        Object sentCharge = iaiSentCtor.newInstance(chargeStart, 3000L);
        IaijutsuSyncPacket chargeMid = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.IDLE.ordinal(),
                0.30F, 5, 0, 6, 11, 0, 2, 0, 60, 0, 40, 0, 10,
                (byte) IaijutsuIroncladState.GuardGrade.NONE.ordinal(), 0, 7L,
                IaijutsuSettings.DEFAULT_MASK, 0, false);
        assertFalse((Boolean) iaiShouldSend.invoke(null, sentCharge, chargeMid, 3006L, false, 1.0D, 3));

        IaijutsuSyncPacket chargeCross = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.IDLE.ordinal(),
                1.00F, 5, 0, 6, 11, 0, 2, 0, 60, 0, 40, 0, 10,
                (byte) IaijutsuIroncladState.GuardGrade.NONE.ordinal(), 0, 7L,
                IaijutsuSettings.DEFAULT_MASK, 0, false);
        assertTrue((Boolean) iaiShouldSend.invoke(null, sentCharge, chargeCross, 3020L, false, 1.0D, 3));
    }

    @Test
    void iaijutsuObjectSourceKeySupportsUuidWithoutStringAllocation() {
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.PlayerData data = new IaijutsuIroncladState.PlayerData();
        UUID bossUuid = UUID.randomUUID();
        UUID otherUuid = UUID.randomUUID();

        // 连续 3 个独立 tick 来自同一 UUID -> 判定为同源高频持续伤害流
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 100L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 102L, params));
        assertTrue(IaijutsuIroncladState.recordIncomingSourceHit(data, bossUuid, 104L, params));
        // 不同 UUID 不受干扰
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(data, otherUuid, 105L, params));
    }

    @Test
    void tacticalPanelAtlasCacheDetectsHitsOverlapAndInvalidation() throws Exception {
        Class<?> targetCls = Class.forName("com.luckgoose.goosecurios.client.TacticalPanelTarget");
        Constructor<?> ctor = targetCls.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object target = ctor.newInstance();

        Method canUse = targetCls.getDeclaredMethod(
                "canUseAtlasSlot", int.class, int.class, int.class, int.class, int.class, int.class, int.class);
        Method isHit = targetCls.getDeclaredMethod(
                "isSlotCacheHit", int.class, int.class, int.class, int.class, int.class, long.class);
        Method record = targetCls.getDeclaredMethod(
                "recordSlotState", int.class, int.class, int.class, int.class, int.class, long.class, boolean.class);
        Method invalidate = targetCls.getDeclaredMethod("invalidateCache");
        canUse.setAccessible(true);
        isHit.setAccessible(true);
        record.setAccessible(true);
        invalidate.setAccessible(true);

        // 槽位 1（CoreCard）与槽位 6（MainCard）不重叠且在屏幕边界内
        assertTrue((Boolean) canUse.invoke(target, 1, 40, 80, 120, 70, 640, 360));
        record.invoke(target, 1, 40, 80, 120, 70, 12345L, true);
        assertTrue((Boolean) isHit.invoke(target, 1, 40, 80, 120, 70, 12345L));
        assertFalse((Boolean) isHit.invoke(target, 1, 40, 80, 120, 70, 99999L));

        // 槽位 6 不重叠 -> 允许图集；若与槽位 1 重叠 -> 拒绝图集防止互写
        assertTrue((Boolean) canUse.invoke(target, 6, 180, 80, 360, 220, 640, 360));
        assertFalse((Boolean) canUse.invoke(target, 6, 150, 80, 360, 220, 640, 360));
        // 越界屏幕 -> 拒绝图集
        assertFalse((Boolean) canUse.invoke(target, 2, 600, 80, 120, 30, 640, 360));

        // 失效后命中归零
        invalidate.invoke(target);
        assertFalse((Boolean) isHit.invoke(target, 1, 40, 80, 120, 70, 12345L));
    }

    @Test
    void iaijutsuConfigCachedBooleansAndCameraIdleGateWork() {
        assertTrue(IaijutsuIroncladConfig.perfectGuardClearsHarmfulEffects());
        assertTrue(IaijutsuIroncladConfig.preciseGuardBlocksOnHitHarmfulEffects());
        IaijutsuIroncladConfig.invalidateConfigCache();
        assertTrue(IaijutsuIroncladConfig.perfectGuardClearsHarmfulEffects());

        IaijutsuCameraMotion.reset();
        assertFalse(IaijutsuCameraMotion.isActive());
        assertEquals(4 * 2, GooseEntityExt.class.getDeclaredMethods().length,
                "GooseEntityExt should expose getter+setter for all 4 server entity hot slots");
    }
}
