package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuSettings;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class IaijutsuClientInputBufferTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void cleanupClientState() {
        IaijutsuClientDisplay.resetStateForTest();
        IaijutsuIroncladState.clearClientParams();
    }

    @Test
    void freshPressStartsGuardImmediatelyAndBuffersAcrossCooldownAndStaggerExpiry() {
        IaijutsuClientInputBuffer buf = new IaijutsuClientInputBuffer();

        // 1. 常规空闲且冷却就绪：当 tick 立即举刀
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
        assertFalse(buf.isTapParryLatched());

        // 松开于完美窗口外（>= 5t）：立即收刀
        assertEquals(IaijutsuClientInputBuffer.Action.STOP_GUARD,
                buf.step(false, true, false, true, 6, 5, false));

        // 2. 冷却结束前 3 tick 提前按下并按住右键：不得吞键，冷却归零瞬间无缝举刀
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, false, 0, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, false, 0, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, false, 0, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));

        // 3. 破防失衡（vulnerable）结束前 2 tick 新按下右键：失衡结束瞬间无缝举刀
        buf.reset();
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, true, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, true, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
    }

    @Test
    void tapParryLatchesFullPerfectWindowAndConvertsSmoothlyToHoldOrParryClear() {
        IaijutsuClientInputBuffer buf = new IaijutsuClientInputBuffer();

        // 轻点 1 tick 即松手：自动锁存至完整 5 tick 完美窗口结束再收刀
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, true, 1, 5, false));
        assertTrue(buf.isTapParryLatched());
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, true, 2, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, true, 4, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.STOP_GUARD,
                buf.step(false, true, false, true, 5, 5, false));
        assertFalse(buf.isTapParryLatched());

        // 轻点锁存期内重新按住右键：无缝衔接持续长按（不触发早退）
        buf.reset();
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, true, 1, 5, false));
        assertTrue(buf.isTapParryLatched());
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, true, 2, 5, false));
        assertFalse(buf.isTapParryLatched());
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, true, 6, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.STOP_GUARD,
                buf.step(false, true, false, true, 7, 5, false));

        // 轻点锁存期内切槽或打开界面：立即退出架刀
        buf.reset();
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, true, 1, 5, false));
        assertEquals(IaijutsuClientInputBuffer.Action.STOP_GUARD,
                buf.step(false, false, false, true, 2, 5, false));
        assertFalse(buf.isTapParryLatched());
    }

    @Test
    void holdingOldRightClickAcrossParryOrGuardBreakNeverAutoConsumesCounterWindow() {
        IaijutsuClientInputBuffer buf = new IaijutsuClientInputBuffer();

        // 按住右键进入架刀并弹反成功：调用 onParryOrInterrupt 后继续按住旧右键，不得自动再次举刀吞掉反击窗
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
        buf.onParryOrInterrupt();
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(true, true, false, false, 0, 5, true));

        // 松手后再次按下右键：立即续防举刀
        assertEquals(IaijutsuClientInputBuffer.Action.NONE,
                buf.step(false, true, false, false, 0, 5, true));
        assertEquals(IaijutsuClientInputBuffer.Action.START_GUARD,
                buf.step(true, true, false, false, 0, 5, true));
    }

    @Test
    void hitlagDurationsDifferentiatePrecisePerfectApexAndUnderdampedCameraReboundsCrisply() {
        long preciseNs = IaijutsuHitlagManager.resolveFreezeDurationNanos(false, true, false, false);
        long perfectNs = IaijutsuHitlagManager.resolveFreezeDurationNanos(true, false, false, false);
        long apexNs = IaijutsuHitlagManager.resolveFreezeDurationNanos(true, false, true, false);
        long simplePreciseNs = IaijutsuHitlagManager.resolveFreezeDurationNanos(false, true, false, true);
        long simplePerfectNs = IaijutsuHitlagManager.resolveFreezeDurationNanos(true, false, false, true);

        assertEquals(55_000_000L, preciseNs);
        assertEquals(120_000_000L, perfectNs);
        assertEquals(140_000_000L, apexNs);
        assertEquals(45_000_000L, simplePreciseNs);
        assertEquals(95_000_000L, simplePerfectNs);
        assertTrue(simplePreciseNs < simplePerfectNs);
        assertTrue(preciseNs < perfectNs && perfectNs < apexNs);

        // 欠阻尼二阶镜头弹簧（zeta = 0.5）：受负向初速度脉冲后应先明显负偏，随后越过零点轻微正向回弹并快速收敛归零
        float offset = 0.0F;
        float vel = -36.0F;
        float minOffset = 0.0F;
        float maxRebound = 0.0F;
        for (int frame = 0; frame < 90; frame++) {
            float[] next = IaijutsuCameraMotion.integrateSpring(offset, vel, 1.0F / 60.0F);
            offset = next[0];
            vel = next[1];
            minOffset = Math.min(minOffset, offset);
            maxRebound = Math.max(maxRebound, offset);
        }
        assertTrue(minOffset < -1.0F, "Camera spring must kick sharply on clash impulse");
        assertTrue(maxRebound > 0.10F, "Underdamped spring (zeta=0.5) must have crisp rebound overshoot");
        assertTrue(Math.abs(offset) < 0.02F, "Camera spring must settle cleanly to rest within 1.5s");
    }

    @Test
    void parryEchoExpandsThenShrinksSmoothlyAndParticleCountsStayCleanAndBounded() {
        // 1. 被弹反目标白影曲线：起点 1.00 -> 26% 处放大至峰值 1.38 -> 终点平滑缩回 1.00 且透明度归零
        IaijutsuParryEchoRenderer.Sample start = IaijutsuParryEchoRenderer.sampleCurve(0.0F, 1.38F, 0.78F);
        IaijutsuParryEchoRenderer.Sample peak = IaijutsuParryEchoRenderer.sampleCurve(0.26F, 1.38F, 0.78F);
        IaijutsuParryEchoRenderer.Sample midShrink = IaijutsuParryEchoRenderer.sampleCurve(0.63F, 1.38F, 0.78F);
        IaijutsuParryEchoRenderer.Sample end = IaijutsuParryEchoRenderer.sampleCurve(1.0F, 1.38F, 0.78F);

        assertEquals(1.0F, start.scale(), 1.0E-4F);
        assertEquals(0.0F, start.alpha(), 1.0E-4F);
        assertEquals(1.38F, peak.scale(), 1.0E-4F);
        assertTrue(peak.alpha() > 0.55F);
        assertTrue(midShrink.scale() > 1.05F && midShrink.scale() < 1.36F);
        assertEquals(1.0F, end.scale(), 1.0E-4F);
        assertEquals(0.0F, end.alpha(), 1.0E-4F);

        // 2. 简化版与完整版火星数量均严格封顶，高伤 Boss 攻击也不会堆叠糊屏
        int[] simpleBoss = IaijutsuParryParticleEngine.computeParticleCounts(40.0F, true, true, true, true);
        int[] fullBoss = IaijutsuParryParticleEngine.computeParticleCounts(40.0F, true, true, true, false);
        int simpleTotal = simpleBoss[0] + simpleBoss[1] + simpleBoss[2];
        int fullTotal = fullBoss[0] + fullBoss[1] + fullBoss[2];

        assertTrue(simpleTotal <= 23, "Simplified particle count must stay crisp and compact: " + simpleTotal);
        assertTrue(fullTotal <= 34, "Full particle count must stay clean without clutter: " + fullTotal);
        assertTrue(simpleTotal < fullTotal, "Simplified mode must remain lighter than full mode");
    }

    @Test
    void settingsScreenPlacesTargetEchoToggleInsideParryVfxTabUnderVfxMaster() {
        List<AbstractCurioSettingsScreen.OptionDef> parryVfxTab = IaijutsuSettingsScreen.optionsForTab(1);
        AbstractCurioSettingsScreen.OptionDef targetEcho = parryVfxTab.stream()
                .filter(o -> "target_echo_vfx".equals(o.labelKey()))
                .findFirst().orElse(null);
        assertNotNull(targetEcho, "Target echo option must appear under the Parry VFX tab");
        assertEquals(6, parryVfxTab.size());
        assertTrue(targetEcho.defaultValue());
        assertTrue(targetEcho.controlledByMaster());
        assertEquals(IaijutsuSettings.ORDERED_KEYS.size(), IaijutsuSettingsScreen.optionsForTab(0).size());
    }

    @Test
    void staleCounterReadySyncDoesNotRevertChainGuardAndClientParamsAndDesyncHealWork() {
        // 1. 续防发起 GUARD_DOWN(6) 后，迟到的旧包 COUNTER_READY(5) 绝不可把客户端打回 COUNTER_READY 或清空 predictedGuarding
        IaijutsuClientDisplay.setClientPredictionForTest(6L, IaijutsuIroncladState.Phase.GUARDING, true);
        IaijutsuSyncPacket staleCounterReady = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.COUNTER_READY.ordinal(),
                8.0F, 0, 0, 55, 0, 0,
                (byte) IaijutsuIroncladState.GuardGrade.PERFECT_GUARD.ordinal(),
                1, 5L, IaijutsuSettings.DEFAULT_MASK, 60, false);
        IaijutsuClientDisplay.acceptSync(staleCounterReady);
        assertEquals(IaijutsuIroncladState.Phase.GUARDING, IaijutsuClientDisplay.getServerPhaseForTest());
        assertTrue(IaijutsuClientDisplay.isPredictedGuardingForTest());

        // 匹配最新 inputId = 6 的 COUNTER_READY(6) 则正常接受
        IaijutsuSyncPacket freshCounterReady = new IaijutsuSyncPacket(
                true, true, (byte) IaijutsuIroncladState.Phase.COUNTER_READY.ordinal(),
                10.0F, 0, 0, 60, 0, 0,
                (byte) IaijutsuIroncladState.GuardGrade.PERFECT_GUARD.ordinal(),
                2, 6L, IaijutsuSettings.DEFAULT_MASK, 60, false);
        IaijutsuClientDisplay.acceptSync(freshCounterReady);
        assertEquals(IaijutsuIroncladState.Phase.COUNTER_READY, IaijutsuClientDisplay.getServerPhaseForTest());
        assertFalse(IaijutsuClientDisplay.isPredictedGuardingForTest());

        // 2. 摘下饰品（!equipped）时复位 activeInputId = 0
        IaijutsuClientDisplay.acceptSync(IaijutsuSyncPacket.inactive());
        assertEquals(0L, IaijutsuClientDisplay.getActiveInputIdForTest());

        // 3. 卡在 GUARDING 时的自愈判定与节流
        assertTrue(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.GUARDING, false, false, false, 0));
        assertFalse(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.GUARDING, false, false, false, 5));
        assertFalse(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.GUARDING, true, false, false, 0));
        assertFalse(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.GUARDING, false, true, false, 0));
        assertFalse(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.GUARDING, false, false, true, 0));
        // 按住续挡态服务端滞留而客户端未按右键时同样自愈补发 GUARD_UP
        assertTrue(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.COUNTER_READY, false, true, false, false, false, 0));
        assertFalse(IaijutsuClientDisplay.shouldSendDesyncGuardUp(
                true, IaijutsuIroncladState.Phase.COUNTER_READY, false, true, true, true, false, 0));

        // 4. 客户端保鲜时长读取服务端同步的 getClientParams() 而非本地配置
        IaijutsuIroncladState.Params d = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.Params custom = new IaijutsuIroncladState.Params(
                d.pressurePerSecond(), d.guardPressureGain(), d.maxPressureStacks(),
                d.sheathedSpeedPerStack(), d.rankPointsPerSecond(),
                123, 89,
                d.aggroRadius(), d.aggroIntervalTicks(),
                0.72D, d.guardFacingAngleDegrees(),
                d.perfectWindowTicks(), d.preciseWindowTicks(), d.followUpSafetyTicks(),
                d.emptyReleaseCooldownTicks(), d.perfectParryStunTicks(), d.preciseParryStunTicks(),
                d.sameSourceParryMinIntervalTicks(), d.continuousStreamSuppressTicks(),
                d.preciseDamageReduction(), d.normalDamageReduction(), d.normalGuardMaxHits(),
                d.counterLeftClickWindowTicks(), d.perfectDamageBonusPerStack(), d.preciseDamageBonusPerStack(),
                d.perfectCounterSaSpeedBonus(), d.preciseCounterSaSpeedBonus(),
                d.chainDamageBonusPerSuccess(), d.maxChainBonusCount(), d.counterSaBuffTicks(),
                d.staggerDurationTicks(), d.staggerExtraDamage(), d.unguardedExtraDamage());
        IaijutsuIroncladState.setClientParams(custom);
        assertEquals(123, IaijutsuClientDisplay.resolveConfiguredRankHoldTicks(true));
        assertEquals(89, IaijutsuClientDisplay.resolveConfiguredRankHoldTicks(false));
        assertEquals(0.72D, IaijutsuIroncladState.getClientParams().guardMoveSpeedMultiplier(), 1.0E-6D);
    }

    @Test
    void rankAnchoredGaugeUsesSilverFullPressureBluePerfectAndGoldPrecise() {
        // 1. 满值剑势为金属银色（R/G/B 接近中性灰银，不再是高饱和亮青蓝）
        int silverMid = IaijutsuClientDisplay.FULL_PRESSURE_SILVER_MID;
        int sr = (silverMid >>> 16) & 0xFF;
        int sg = (silverMid >>> 8) & 0xFF;
        int sb = silverMid & 0xFF;
        assertTrue(Math.abs(sb - sr) <= 24 && Math.abs(sg - sr) <= 16,
                "Full pressure silver must stay near-neutral metallic silver, not cyan/blue");

        // 2. 架刀前摇窗口：完美窗口 = 蓝色渐变，精准窗口 = 金色渐变
        int[] perfectGuardGrad = IaijutsuClientDisplay.resolveGuardWindowGradient(true);
        int[] preciseGuardGrad = IaijutsuClientDisplay.resolveGuardWindowGradient(false);
        assertTrue((perfectGuardGrad[0] & 0xFF) > ((perfectGuardGrad[0] >>> 16) & 0xFF),
                "Perfect guard window gradient must be blue-dominant");
        assertTrue(((preciseGuardGrad[0] >>> 16) & 0xFF) > (preciseGuardGrad[0] & 0xFF),
                "Precise guard window gradient must be gold-dominant");

        // 3. 格挡成功反击窗口：完美 = 蓝色渐变（续防更亮），精准 = 金色渐变
        int[] perfectCounterGrad = IaijutsuClientDisplay.resolveCounterWindowGradient(true, 0);
        int[] perfectChainGrad = IaijutsuClientDisplay.resolveCounterWindowGradient(true, 1);
        int[] preciseCounterGrad = IaijutsuClientDisplay.resolveCounterWindowGradient(false, 0);
        assertTrue((perfectCounterGrad[0] & 0xFF) > ((perfectCounterGrad[0] >>> 16) & 0xFF),
                "Perfect counter bar must be blue-dominant");
        assertTrue((perfectChainGrad[0] & 0xFF) > ((perfectChainGrad[0] >>> 16) & 0xFF),
                "Chained perfect counter bar must remain blue-dominant");
        assertNotEquals(perfectCounterGrad[0], perfectChainGrad[0],
                "Chained perfect counter bar should visually brighten");
        assertTrue(((preciseCounterGrad[0] >>> 16) & 0xFF) > (preciseCounterGrad[0] & 0xFF),
                "Precise counter bar must be gold-dominant");
    }

    @Test
    void settingsMenuCleanupAndSyncPacketDynamicGuardWindowsMatchSpec() {
        // 1. 设置界面已彻底清理废弃雷达开关，Audio & HUD 分页仅保留 5 项、总计 11 项
        List<AbstractCurioSettingsScreen.OptionDef> audioHudTab = IaijutsuSettingsScreen.optionsForTab(2);
        assertEquals(5, audioHudTab.size());
        assertEquals(11, IaijutsuSettings.ORDERED_KEYS.size());

        // 2. 客户端根据同步的 pressure + Params 实时计算生效的完美与精准窗口
        IaijutsuIroncladState.Params params = IaijutsuIroncladState.Params.defaults();
        IaijutsuIroncladState.PlayerData data = new IaijutsuIroncladState.PlayerData();

        assertEquals(6, params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks())));
        assertEquals(11, params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks())));

        // 纳刀 3 秒蓄满自然上限 3 层（每层精准窗 +0.1s = +2t -> 11 + 6 = 17t）
        for (int i = 0; i < 60; i++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(6, params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks())));
        assertEquals(17, params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks())));

        // 两次弹反获得 +2 层额外剑势（总 5 层满势：完美窗 +0.2s = 10t，精准窗顺延至 21t）
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(10, params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks())));
        assertEquals(21, params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks())));
    }
}
