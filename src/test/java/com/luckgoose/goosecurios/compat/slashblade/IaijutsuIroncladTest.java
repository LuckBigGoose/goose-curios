package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Params;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Phase;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.PlayerData;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.IaijutsuGuardInputPacket;
import com.luckgoose.goosecurios.network.IaijutsuSettingsUpdatePacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.GsonHelper;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class IaijutsuIroncladTest {

    private final Params params = Params.defaults();

    @AfterEach
    void cleanup() {
        IaijutsuIroncladState.clearAll();
    }

    @Test
    void sheathedStateGrants10PercentSpeedPerStackAndRaisesRankContinuously() {
        PlayerData data = new PlayerData();
        assertEquals(0.0D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);

        int rankIn5s = 0;
        for (int t = 0; t < 100; t++) {
            rankIn5s += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(5, data.stacks(params.maxPressureStacks()));
        assertEquals(0.50D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);
        assertEquals(5 * params.rankPointsPerSecond(), rankIn5s);

        // Rank continues climbing toward SSS even after max 5 pressure stacks
        int extraRank = 0;
        for (int t = 0; t < 40; t++) {
            extraRank += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(2 * params.rankPointsPerSecond(), extraRank);
    }

    @Test
    void threeTierGuardGrantsPressureAndRankAndScalesPerfectAndPreciseLeftClickSa() {
        // 1) Perfect Guard (0 ~ X): 0 stacks -> gains +1 stack & +300 rank, 100% immunity; Left-Click -> 1 + 1*100% = 2.0x Perfect SA
        PlayerData perfData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(perfData, 1L, params));
        IaijutsuIroncladState.tick(perfData, true, params); // elapsed = 1 < 5
        var perfOut = IaijutsuIroncladState.evaluateIncomingHit(perfData, true, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, perfOut.grade());
        assertEquals(0.0D, perfOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(1, perfData.stacks(params.maxPressureStacks()));
        assertEquals(params.perfectGuardRankGain(), perfOut.rankPointsToGrant());
        assertEquals(Phase.COUNTER_READY, perfData.phase());
        assertEquals(60, perfData.counterWindowTicksRemaining());

        var perfLeft = IaijutsuIroncladState.triggerLeftClickCounter(perfData, params);
        assertTrue(perfLeft.triggered());
        assertTrue(perfLeft.perfectSaFreeAndCrit());
        assertEquals(2.0D, perfLeft.multiplier(), 1.0E-6D);
        assertEquals(0.0D, perfData.pressure(), 1.0E-6D);

        // 2) Precise Guard (X ~ Y): 2 stacks -> gains +1 stack (3) & +150 rank, 75% reduction (0.25x); Left-Click -> 1 + 3*50% = 2.5x SA
        PlayerData precData = new PlayerData();
        for (int t = 0; t < 40; t++) {
            IaijutsuIroncladState.tick(precData, true, params);
        }
        assertEquals(2, precData.stacks(params.maxPressureStacks()));
        assertTrue(IaijutsuIroncladState.tryStartGuard(precData, 2L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(precData, true, params); // elapsed = 5, in [5, 12)
        }
        var precOut = IaijutsuIroncladState.evaluateIncomingHit(precData, true, true, params);
        assertEquals(GuardGrade.PRECISE_GUARD, precOut.grade());
        assertEquals(0.25D, precOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(3, precData.stacks(params.maxPressureStacks()));
        assertEquals(params.preciseGuardRankGain(), precOut.rankPointsToGrant());
        assertTrue(precData.hurtSoundMuteTicks() > 0);

        var precLeft = IaijutsuIroncladState.triggerLeftClickCounter(precData, params);
        assertTrue(precLeft.triggered());
        assertFalse(precLeft.perfectSaFreeAndCrit());
        assertEquals(2.5D, precLeft.multiplier(), 1.0E-6D);
        assertEquals(0.0D, precData.pressure(), 1.0E-6D);

        // 3) Normal Guard (>= Y): 50% reduction (0.50x), no stack gain, no rank gain, no Left-Click counter
        PlayerData normData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(normData, 3L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(normData, true, params); // elapsed = 12 >= Y
        }
        var normOut = IaijutsuIroncladState.evaluateIncomingHit(normData, true, true, params);
        assertEquals(GuardGrade.NORMAL_GUARD, normOut.grade());
        assertEquals(0.50D, normOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(0, normData.stacks(params.maxPressureStacks()));
        assertEquals(0, normOut.rankPointsToGrant());
        assertEquals(Phase.GUARDING, normData.phase());
        assertFalse(IaijutsuIroncladState.triggerLeftClickCounter(normData, params).triggered());
    }

    @Test
    void independentMultiplierChainBonusStacksOnPerfectOrPreciseAndClearsOtherwise() {
        PlayerData data = new PlayerData();
        for (int t = 0; t < 100; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(5, data.stacks(params.maxPressureStacks()));

        // 1st Perfect Guard -> 6.0x (chain = 0)
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(0, data.activeChainBonusCount());

        // Re-guard consumes current counter chance -> 2nd Perfect Guard -> chain = 1 (+100% -> x2): 6.0 * 2.0 = 12.0x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        assertEquals(0, data.counterWindowTicksRemaining());
        assertEquals(1, data.pendingChainBonusCount());
        var secondOut = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(1, data.activeChainBonusCount());
        assertEquals(12.0D, secondOut.previewCounterMultiplier(), 1.0E-6D);

        // Re-guard again -> 3rd Precise Guard -> chain = 2 (+200% -> x3): (1 + 5*0.5) * (1 + 2*1.0) = 3.5 * 3.0 = 10.5x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 3L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(2, data.activeChainBonusCount());

        var cashIn = IaijutsuIroncladState.triggerLeftClickCounter(data, params);
        assertTrue(cashIn.triggered());
        assertEquals(10.5D, cashIn.multiplier(), 1.0E-6D);
        assertEquals(0.0D, data.pressure(), 1.0E-6D);

        // Falling into Normal Guard (after Y seconds) clears stacked chain bonus
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params); // Perfect #1
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 5L, params)); // stakes pendingChain = 1
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params); // hold past Y into Normal Guard
        }
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(0, data.activeChainBonusCount());
        assertEquals(0, data.pendingChainBonusCount());
    }

    @Test
    void normalGuardAllowsReleaseRefreshAtNMinus1AndStaggersWithPressureClearAnd200ExtraDamageAtNHits() {
        PlayerData data = new PlayerData();
        for (int t = 0; t < 80; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(4, data.stacks(params.maxPressureStacks()));

        // Hold into Normal Guard and take N-1 (2) hits -> release & re-guard refreshes hit counter!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger());
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger());
        assertEquals(2, data.normalBlockHitsThisStance());

        // Release and wait out brief anti-macro release cooldown -> re-guard starts fresh at 0 hits!
        IaijutsuIroncladState.releaseGuard(data, params);
        assertEquals(Phase.IDLE, data.phase());
        assertEquals(0, data.normalBlockHitsThisStance());
        assertEquals(4, data.stacks(params.maxPressureStacks()), "Releasing guard does not penalize pressure");
        for (int t = 0; t < params.emptyReleaseCooldownTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }

        // Now hold Normal Guard for all N = 3 hits without releasing -> breaks into 2.0s (40t) Stagger & clears pressure!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger()); // hit 1
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger()); // hit 2
        var thirdHit = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params); // hit 3 -> BREAK!
        assertTrue(thirdHit.brokeIntoStagger());
        assertEquals(Phase.VULNERABLE, data.phase());
        assertEquals(40, data.vulnerableTicksRemaining());
        assertEquals(0.0D, data.pressure(), 1.0E-6D, "Stagger break clears all Sword Pressure");
        assertFalse(IaijutsuIroncladState.tryStartGuard(data, 3L, params));

        // During Stagger, incoming damage is increased by +200% (3.0x multiplier)
        var staggerHit = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(3.00D, staggerHit.incomingDamageMultiplier(), 1.0E-6D);

        for (int t = 0; t < params.staggerDurationTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(Phase.IDLE, data.phase());

        // Unguarded hit & Back-hit while guarding both deal +30% (1.30x) without triggering 2.0s Stagger
        assertEquals(1.30D, IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).incomingDamageMultiplier(), 1.0E-6D);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        var backHit = IaijutsuIroncladState.evaluateIncomingHit(data, true, false, params);
        assertEquals(1.30D, backHit.incomingDamageMultiplier(), 1.0E-6D);
        assertFalse(backHit.brokeIntoStagger());
        assertEquals(Phase.GUARDING, data.phase());
    }

    @Test
    void emptyGuardCooldownPreArmsOnStartTicksAfterReleaseAndClearsOnPerfectOrPrecise() {
        PlayerData data = new PlayerData();
        // 起手瞬间即预置空架冷却（默认 10t），按住架刀期间不倒计时
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 10L, params));
        assertEquals(params.emptyReleaseCooldownTicks(), data.guardCooldownTicks());
        for (int t = 0; t < 4; t++) {
            IaijutsuIroncladState.tick(data, true, params);
            assertEquals(params.emptyReleaseCooldownTicks(), data.guardCooldownTicks(),
                    "Holding guard must freeze pre-armed cooldown");
        }

        // 空架松手后才开始逐 tick 倒计时，冷却期内拒绝连点右键重新举刀
        IaijutsuIroncladState.releaseGuard(data, 11L, params);
        assertEquals(Phase.IDLE, data.phase());
        assertEquals(11L, data.activeInputId());
        assertEquals(params.emptyReleaseCooldownTicks(), data.guardCooldownTicks());
        assertFalse(IaijutsuIroncladState.tryStartGuard(data, 12L, params));

        for (int t = 0; t < params.emptyReleaseCooldownTicks() - 1; t++) {
            IaijutsuIroncladState.tick(data, true, params);
            assertFalse(IaijutsuIroncladState.tryStartGuard(data, 13L + t, params));
        }
        IaijutsuIroncladState.tick(data, true, params);
        assertEquals(0, data.guardCooldownTicks());

        // 完美格挡立即清零预置冷却
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 30L, params));
        assertEquals(params.emptyReleaseCooldownTicks(), data.guardCooldownTicks());
        assertEquals(GuardGrade.PERFECT_GUARD,
                IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).grade());
        assertEquals(0, data.guardCooldownTicks());

        // 精准格挡同样立即清零预置冷却，支持无缝续防
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 31L, params));
        assertEquals(params.emptyReleaseCooldownTicks(), data.guardCooldownTicks());
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(GuardGrade.PRECISE_GUARD,
                IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).grade());
        assertEquals(0, data.guardCooldownTicks());
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 32L, params));
    }

    @Test
    void perfectParryTargetStaggerTracksDurationAndExpiresCleanly() {
        java.util.UUID mobId = java.util.UUID.randomUUID();
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 100L));

        IaijutsuIroncladState.applyTargetStagger(mobId, 100L, params.perfectParryStunTicks());
        assertTrue(IaijutsuIroncladState.isTargetStaggered(mobId, 100L));
        assertEquals(0L, IaijutsuIroncladState.getTargetStaggerElapsed(mobId, 100L));
        assertTrue(IaijutsuIroncladState.isTargetStaggered(mobId, 124L));
        assertEquals(24L, IaijutsuIroncladState.getTargetStaggerElapsed(mobId, 124L));
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 125L));
        assertEquals(-1L, IaijutsuIroncladState.getTargetStaggerElapsed(mobId, 125L));

        IaijutsuIroncladState.applyTargetStagger(mobId, 200L, 20);
        IaijutsuIroncladState.clearTargetStagger(mobId);
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 205L));
    }

    @Test
    void highFrequencyContinuousStreamCannotFarmInfinitePerfectParriesWhileLegitCombosStillChain() {
        // 1. 模拟虚空之花等高频持续伤害流（每 2 tick 判一次伤，含玩家疯狂连点右键）
        PlayerData data = new PlayerData();
        String voidBlossom = "owner:void-blossom-1";

        // t=100 首击完美格挡（允许弹开首击，并获得 5t = 0.25s 逃脱保护）
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        boolean stream1 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 100L, params);
        assertFalse(stream1);
        var hit1 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 100L, stream1, params);
        assertEquals(GuardGrade.PERFECT_GUARD, hit1.grade());
        assertFalse(hit1.followUpAutoParry());
        assertEquals(1, data.stacks(params.maxPressureStacks()));
        assertEquals(0, data.activeChainBonusCount());

        // t=101 玩家试图立刻狂点右键刷连完美：进入架刀但不会抹除 0.25s 保护，也不会让同源极速连击白嫖完美
        IaijutsuIroncladState.tick(data, true, params); // followUp 5 -> 4
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));

        // t=102 同源第 2 击：间隔仅 2t < 8t，在保护期内仅作无收益自动偏折
        IaijutsuIroncladState.tick(data, true, params); // followUp 4 -> 3
        boolean stream2 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 102L, params);
        assertFalse(stream2);
        var hit2 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 102L, stream2, params);
        assertTrue(hit2.followUpAutoParry());
        assertEquals(0, hit2.newlyGainedStacks());
        assertEquals(1, data.stacks(params.maxPressureStacks()), "Same-source rapid hit must not farm pressure");
        assertEquals(0, data.activeChainBonusCount(), "Same-source rapid hit must not farm chain bonus");

        // t=104 同源第 3 击（18t 内达到 3 个不同 tick）：激活高频持续流压制！此时仍在最后 1t 逃脱保护内
        IaijutsuIroncladState.tick(data, true, params); // followUp 3 -> 2
        IaijutsuIroncladState.tick(data, true, params); // followUp 2 -> 1
        boolean stream3 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 104L, params);
        assertTrue(stream3, "3 distinct hit ticks within 18 ticks must flag continuous stream");
        var hit3 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 104L, stream3, params);
        assertTrue(hit3.followUpAutoParry());
        assertEquals(1, data.stacks(params.maxPressureStacks()));

        // t=106 保护期归零，玩家仍站在持续伤害里硬架：强制降级为普通格挡，连吃 3 下破防失衡！
        IaijutsuIroncladState.tick(data, true, params); // followUp 1 -> 0
        IaijutsuIroncladState.tick(data, true, params);
        boolean stream4 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 106L, params);
        assertTrue(stream4);
        var hit4 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 106L, stream4, params);
        assertEquals(GuardGrade.NORMAL_GUARD, hit4.grade());
        assertEquals(0.50D, hit4.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(0, data.pendingChainBonusCount());
        assertFalse(hit4.brokeIntoStagger());

        boolean stream5 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 108L, params);
        var hit5 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 108L, stream5, params);
        assertEquals(GuardGrade.NORMAL_GUARD, hit5.grade());
        assertFalse(hit5.brokeIntoStagger());

        boolean stream6 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 110L, params);
        var hit6 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 110L, stream6, params);
        assertEquals(GuardGrade.NORMAL_GUARD, hit6.grade());
        assertTrue(hit6.brokeIntoStagger(), "Standing in continuous stream should break guard into Stagger");
        assertEquals(Phase.VULNERABLE, data.phase());
        assertEquals(0.0D, data.pressure(), 1.0E-6D);

        // 2. 合法 Boss 三连斩（间隔 0.5s = 10t：200, 210, 220）：绝不误判，三次均可完美续防
        PlayerData comboData = new PlayerData();
        String swordBoss = "owner:sword-boss";
        long[] comboTicks = {200L, 210L, 220L};
        for (int i = 0; i < comboTicks.length; i++) {
            long t = comboTicks[i];
            assertTrue(IaijutsuIroncladState.tryStartGuard(comboData, 10L + i, params));
            boolean cs = IaijutsuIroncladState.recordIncomingSourceHit(comboData, swordBoss, t, params);
            assertFalse(cs, "0.5s combo swing #" + (i + 1) + " must not be flagged as continuous stream");
            var out = IaijutsuIroncladState.evaluateIncomingHit(comboData, true, true, swordBoss, t, cs, params);
            assertEquals(GuardGrade.PERFECT_GUARD, out.grade());
            assertFalse(out.followUpAutoParry());
            assertEquals(i, comboData.activeChainBonusCount());
            for (int k = 0; k < 6; k++) {
                IaijutsuIroncladState.tick(comboData, true, params);
            }
        }

        // 3. 同 tick 附带双段伤害（物理+魔法）去重：不误判高频流
        PlayerData dualData = new PlayerData();
        String elemBoss = "owner:elem-boss";
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(dualData, elemBoss, 300L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(dualData, elemBoss, 300L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(dualData, elemBoss, 312L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(dualData, elemBoss, 312L, params));

        // 4. 孢子/荆棘/毒云/吐息等持续区域伤害 ID 与实体类型过滤校验（不得误伤凋灵之首/火球/含 rot 词根直击）
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("void_spore"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("void_thorn"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("dragon_breath"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("wither"));
        assertTrue(IaijutsuEventHandler.isDotDamageTypeId("scarlet_rot"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("wither_skull"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("fireball"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("pyrotechnic"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("spore_cloud"));
        assertTrue(IaijutsuEventHandler.isContinuousHazardEntityId("poison_aura"));
        assertFalse(IaijutsuEventHandler.isDotDamageTypeId("mob_attack"));
        assertFalse(IaijutsuEventHandler.isContinuousHazardEntityId("petal_blade"));

        // 5. 合法 0.4s（8t）快节奏三连斩（t = 0, 8, 16）与 sameSourceParryMinIntervalTicks=8 对齐，不误判为高频持续流
        PlayerData fastCombo = new PlayerData();
        String fastBoss = "owner:fast-boss";
        long[] fastTicks = {400L, 408L, 416L};
        for (int i = 0; i < fastTicks.length; i++) {
            long t = fastTicks[i];
            assertTrue(IaijutsuIroncladState.tryStartGuard(fastCombo, 40L + i, params));
            boolean cs = IaijutsuIroncladState.recordIncomingSourceHit(fastCombo, fastBoss, t, params);
            assertFalse(cs, "0.4s combo swing #" + (i + 1) + " must not trigger continuous-stream lockout");
            var out = IaijutsuIroncladState.evaluateIncomingHit(fastCombo, true, true, fastBoss, t, cs, params);
            assertEquals(GuardGrade.PERFECT_GUARD, out.grade());
            assertEquals(i, fastCombo.activeChainBonusCount());
            for (int k = 0; k < 6; k++) {
                IaijutsuIroncladState.tick(fastCombo, true, params);
            }
        }
    }

    @Test
    void counterRollbackSaComboExtensionProjectileReflectPredictionAndStaggerPruneWorkCleanly() {
        // 1. SA 触发失败时回滚快照，不吞掉剑压、续防倍率与反击机会
        PlayerData data = new PlayerData();
        for (int t = 0; t < 80; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 10L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(5, data.stacks(params.maxPressureStacks()));
        assertEquals(Phase.COUNTER_READY, data.phase());

        var snap = IaijutsuIroncladState.snapshotCounter(data);
        var outcome = IaijutsuIroncladState.triggerLeftClickCounter(data, 11L, params);
        assertTrue(outcome.triggered());
        assertEquals(0.0D, data.pressure(), 1.0E-6D);
        assertEquals(11L, data.activeInputId());

        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertEquals(Phase.COUNTER_READY, data.phase());
        assertEquals(5, data.stacks(params.maxPressureStacks()));
        assertEquals(GuardGrade.PERFECT_GUARD, data.primedCounterGrade());
        assertEquals(10L, data.activeInputId());
        assertFalse(data.isExecutingSaAuthorized());

        // 2. 长 SA 连段（> 50t）期间刀刃未归鞘时维持近战增伤授权，并在安全上限后正常收尾
        var realTrigger = IaijutsuIroncladState.triggerLeftClickCounter(data, 12L, params);
        assertTrue(realTrigger.triggered());
        for (int t = 0; t < 90; t++) {
            IaijutsuIroncladState.tick(data, true, true, params);
        }
        assertTrue(data.isExecutingSaAuthorized(), "Long SA combo still executing must keep counter buff alive past 50t");
        assertEquals(realTrigger.multiplier(), IaijutsuIroncladState.resolveCounterStrike(data).multiplier(), 1.0E-6D);
        // 刀刃归鞘后 2 tick 内自然结束
        IaijutsuIroncladState.tick(data, true, false, params);
        IaijutsuIroncladState.tick(data, true, false, params);
        assertFalse(data.isExecutingSaAuthorized());

        // 3. ProjectileImpactEvent 前置完美弹反预测：完美窗口内且正面返回 true，精准/普通/背面返回 false
        PlayerData projData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(projData, 20L, params));
        assertTrue(IaijutsuIroncladState.willReflectIncomingProjectile(projData, true, true, "owner:skeleton", 100L, false, params));
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(projData, true, false, "owner:skeleton", 100L, false, params));
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(projData, true, true, "owner:skeleton", 100L, true, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(projData, true, params);
        }
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(projData, true, true, "owner:skeleton", 105L, false, params));

        // 4. 定期清理已过期的硬直目标，防止刷怪卸载造成 UUID 泄漏
        java.util.UUID expiredMob = java.util.UUID.randomUUID();
        java.util.UUID activeMob = java.util.UUID.randomUUID();
        IaijutsuIroncladState.applyTargetStagger(expiredMob, 100L, 20);
        IaijutsuIroncladState.applyTargetStagger(activeMob, 115L, 30);
        IaijutsuIroncladState.pruneExpiredStaggeredTargets(125L);
        assertFalse(IaijutsuIroncladState.isTargetStaggered(expiredMob, 125L));
        assertTrue(IaijutsuIroncladState.isTargetStaggered(activeMob, 125L));
    }

    @Test
    void packetsCleanLocalizationAndAssetsAreValid() throws Exception {
        PlayerData data = new PlayerData();
        for (int t = 0; t < 60; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 99L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);

        int customMask = IaijutsuSettings.DEFAULT_MASK
                & ~IaijutsuSettings.BIT_PRECISE_VFX
                & ~IaijutsuSettings.BIT_STACK_CHIME_SOUND;
        IaijutsuSyncPacket sync = IaijutsuSyncPacket.fromState(true, true, data, params, customMask);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            IaijutsuSyncPacket.encode(sync, buf);
            IaijutsuSyncPacket decodedSync = IaijutsuSyncPacket.decode(buf);
            assertEquals(sync, decodedSync);
            assertEquals(customMask, decodedSync.settingsMask());

            IaijutsuSettingsUpdatePacket updatePkt = new IaijutsuSettingsUpdatePacket(3, 12, customMask);
            IaijutsuSettingsUpdatePacket.encode(updatePkt, buf);
            assertEquals(updatePkt, IaijutsuSettingsUpdatePacket.decode(buf));

            // Verify per-tier VFX master override & independent audio/HUD bitmask rules
            assertTrue(IaijutsuSettings.isVfxEnabledForGrade(customMask, true, false));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(customMask, false, true));
            assertTrue(IaijutsuSettings.isVfxEnabledForGrade(customMask, false, false));
            assertFalse(IaijutsuSettings.isStackChimeSoundEnabled(customMask));
            assertTrue(IaijutsuSettings.isHudDisplayEnabled(customMask));
            int masterOffMask = IaijutsuSettings.DEFAULT_MASK & ~IaijutsuSettings.BIT_PARRY_VFX_MASTER;
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, true, false));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, false, true));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, false, false));
            assertTrue(IaijutsuSettings.isSoundEnabledForGrade(masterOffMask, true, false));

            for (IaijutsuGuardInputPacket.Action action : IaijutsuGuardInputPacket.Action.values()) {
                IaijutsuGuardInputPacket pkt = new IaijutsuGuardInputPacket(action, 77L);
                IaijutsuGuardInputPacket.encode(pkt, buf);
                assertEquals(pkt, IaijutsuGuardInputPacket.decode(buf));
            }

            IaijutsuFxPacket clash = IaijutsuFxPacket.guardClash(
                    42, 10.5D, 65.2D, -3.4D, 90.0F, 12.0F,
                    GuardGrade.PERFECT_GUARD, true, false, false);
            IaijutsuFxPacket.encode(clash, buf);
            IaijutsuFxPacket decodedClash = IaijutsuFxPacket.decode(buf);
            assertEquals(clash, decodedClash);
            assertTrue(decodedClash.isPerfect());
            assertFalse(decodedClash.keepGuardStance());
        } finally {
            buf.release();
        }

        Path langDir = Path.of("src/main/resources/assets/goose_curios/lang");
        var zh = GsonHelper.parse(Files.readString(langDir.resolve("zh_cn.json")));
        var en = GsonHelper.parse(Files.readString(langDir.resolve("en_us.json")));
        assertEquals("寸鞘·明镜见切", zh.get("item.goose_curios.iaijutsu_ironclad").getAsString());
        var zhKeys = zh.keySet().stream().filter(k -> k.contains("iaijutsu")).collect(Collectors.toSet());
        var enKeys = en.keySet().stream().filter(k -> k.contains("iaijutsu")).collect(Collectors.toSet());
        assertFalse(zhKeys.isEmpty());
        assertEquals(zhKeys, enKeys);
        assertTrue(zhKeys.stream().noneMatch(k -> k.startsWith("hud.goose_curios.iaijutsu_ironclad")));
        for (String key : zhKeys) {
            String zhVal = zh.get(key).getAsString();
            String enVal = en.get(key).getAsString();
            assertFalse(zhVal.isBlank(), key);
            assertFalse(enVal.isBlank(), key);
            assertEquals(zhVal.split("%s", -1).length, enVal.split("%s", -1).length, key);
        }

        Path resRoot = Path.of("src/main/resources/assets/goose_curios");
        BufferedImage itemImg = ImageIO.read(resRoot.resolve("textures/item/iaijutsu_ironclad.png").toFile());
        assertNotNull(itemImg);
        assertEquals(32, itemImg.getWidth());
        assertEquals(512, itemImg.getHeight());
        for (int i = 1; i <= 3; i++) {
            assertTrue(Files.isRegularFile(resRoot.resolve("sounds/iaijutsu_ironclad/guard_normal_" + i + ".ogg")));
            assertTrue(Files.isRegularFile(resRoot.resolve("sounds/iaijutsu_ironclad/guard_precise_" + i + ".ogg")));
            assertTrue(Files.isRegularFile(resRoot.resolve("sounds/iaijutsu_ironclad/guard_perfect_" + i + ".ogg")));
        }
        assertFalse(Files.exists(resRoot.resolve("sounds/iaijutsu")));
        assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/clash_flash.png")));
        assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/streak_head.png")));
        assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/ember_shard.png")));
        for (int i = 0; i < 4; i++) {
            assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/glint_" + i + ".png")));
        }
        for (int i = 0; i < 5; i++) {
            assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/burst/core_cross_" + i + ".png")));
            assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/burst/aura_cross_" + i + ".png")));
        }
        for (int v = 0; v < 2; v++) {
            for (int f = 0; f < 8; f++) {
                assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/burst/core_wave_" + v + "_" + f + ".png")));
                assertTrue(Files.isRegularFile(resRoot.resolve("textures/particle/iaijutsu_ironclad/burst/aura_wave_" + v + "_" + f + ".png")));
            }
        }
        assertFalse(Files.exists(resRoot.resolve("textures/particle/iaijutsu")));
        assertFalse(Files.exists(resRoot.resolve("textures/gui/iaijutsu_shield.png")));
        assertFalse(Files.exists(resRoot.resolve("textures/gui/iaijutsu_shield_red.png")));
    }

    @Test
    void slashBladeBridgeLoadsAndRegistersCleanlyWhenPerformSlashArtOrEventsAreMissing() throws Exception {
        byte[] bridgeBytes = readClassBytes("com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge");
        String rawPoolText = new String(bridgeBytes, StandardCharsets.ISO_8859_1);
        assertFalse(rawPoolText.contains("Lmods/flammpfeil/slashblade/event/SlashBladeEvent$PerformSlashArtEvent;"));
        assertFalse(rawPoolText.contains("Lmods/flammpfeil/slashblade/event/SlashBladeEvent$ChargeActionEvent;"));
        assertFalse(rawPoolText.contains("Lmods/flammpfeil/slashblade/event/handler/InputCommandEvent;"));

        List<String> pre1963Registered = verifyBridgeUnderBlockedClasses(Set.of(
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$PerformSlashArtEvent"
        ));
        assertTrue(pre1963Registered.contains("mods.flammpfeil.slashblade.event.SlashBladeEvent$ChargeActionEvent"));
        assertTrue(pre1963Registered.contains("mods.flammpfeil.slashblade.event.SlashBladeEvent$DoSlashEvent"));
        assertTrue(pre1963Registered.contains("mods.flammpfeil.slashblade.event.handler.InputCommandEvent"));
        assertFalse(pre1963Registered.contains("mods.flammpfeil.slashblade.event.SlashBladeEvent$PerformSlashArtEvent"));

        List<String> minimalRegistered = verifyBridgeUnderBlockedClasses(Set.of(
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$PerformSlashArtEvent",
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$ChargeActionEvent",
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$UpdateEvent",
                "mods.flammpfeil.slashblade.event.SlashBladeEvent$DoSlashEvent",
                "mods.flammpfeil.slashblade.event.handler.InputCommandEvent",
                "mods.flammpfeil.slashblade.event.InputCommandEvent",
                "mods.flammpfeil.slashblade.util.AttackManager"
        ));
        assertTrue(minimalRegistered.contains("net.minecraftforge.event.entity.EntityJoinLevelEvent"));
        assertTrue(minimalRegistered.contains("net.minecraftforge.event.TickEvent$ServerTickEvent"));
    }

    @SuppressWarnings("unchecked")
    private static List<String> verifyBridgeUnderBlockedClasses(Set<String> blockedClassNames) throws Exception {
        ClassLoader parent = IaijutsuIroncladTest.class.getClassLoader();
        ClassLoader isolatedLoader = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (blockedClassNames.contains(name)) {
                    throw new ClassNotFoundException("Simulated missing SlashBlade class: " + name);
                }
                if (name.startsWith("com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge")) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        byte[] bytes;
                        try {
                            bytes = readClassBytes(name);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                        loaded = defineClass(name, bytes, 0, bytes.length);
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
                return super.loadClass(name, resolve);
            }
        };

        Class<?> bridgeCls = Class.forName(
                "com.luckgoose.goosecurios.compat.slashblade.SlashBladeIaijutsuBridge", true, isolatedLoader);
        assertTrue(bridgeCls.getDeclaredMethods().length > 0);
        assertTrue(bridgeCls.getDeclaredFields().length > 0);

        List<String> registeredEventTypes = new ArrayList<>();
        IEventBus mockBus = Mockito.mock(IEventBus.class);
        Mockito.doAnswer(inv -> {
            Class<?> evtClass = inv.getArgument(2);
            registeredEventTypes.add(evtClass.getName());
            return null;
        }).when(mockBus).addListener(
                Mockito.any(EventPriority.class), Mockito.anyBoolean(), Mockito.any(Class.class), Mockito.any(Consumer.class));

        Method registerEvents = bridgeCls.getDeclaredMethod("registerEvents", IEventBus.class);
        registerEvents.setAccessible(true);
        assertDoesNotThrow(() -> registerEvents.invoke(null, mockBus));
        return registeredEventTypes;
    }

    private static byte[] readClassBytes(String binaryName) throws IOException {
        String resource = binaryName.replace('.', '/') + ".class";
        try (InputStream in = IaijutsuIroncladTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing class resource: " + resource);
            return in.readAllBytes();
        }
    }
}
