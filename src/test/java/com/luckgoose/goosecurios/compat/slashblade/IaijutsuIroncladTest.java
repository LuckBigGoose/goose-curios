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
import mods.flammpfeil.slashblade.capability.concentrationrank.ConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.Scheduler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.timers.TimerQueue;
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
    void sheathedStateGrants5PercentSpeedPerStackUpTo10StacksAndRaisesRankContinuously() {
        PlayerData data = new PlayerData();
        assertEquals(0.0D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);

        int rankIn10s = 0;
        for (int t = 0; t < 200; t++) {
            rankIn10s += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(10, data.stacks(params.maxPressureStacks()));
        assertEquals(0.50D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);
        assertEquals(10 * params.rankPointsPerSecond(), rankIn10s);

        // Rank continues climbing even after max 10 pressure stacks
        int extraRank = 0;
        for (int t = 0; t < 40; t++) {
            extraRank += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(2 * params.rankPointsPerSecond(), extraRank);
    }

    @Test
    void threeTierGuardGrantsPressureAndRankAndScalesPerfectAndPreciseLeftClickSa() {
        // 1) Perfect Guard (0 ~ 0.35s = 7t): 0 stacks -> gains +2 stacks & SSS 3s hold, 100% immunity; Left-Click -> 3.0x Perfect SA +60% speed
        PlayerData perfData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(perfData, 1L, params));
        IaijutsuIroncladState.tick(perfData, true, params); // elapsed = 1 < 7
        var perfOut = IaijutsuIroncladState.evaluateIncomingHit(perfData, true, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, perfOut.grade());
        assertEquals(0.0D, perfOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(2, perfData.stacks(params.maxPressureStacks()));
        assertEquals(params.perfectGuardRankHoldTicks(), perfOut.rankHoldTicksGranted());
        assertEquals(params.perfectGuardRankHoldTicks(), perfData.rankHoldTicksRemaining());
        assertEquals(Phase.COUNTER_READY, perfData.phase());
        assertEquals(60, perfData.counterWindowTicksRemaining());

        var perfLeft = IaijutsuIroncladState.triggerLeftClickCounter(perfData, params);
        assertTrue(perfLeft.triggered());
        assertTrue(perfLeft.perfectSaFreeAndCrit());
        assertEquals(3.0D, perfLeft.multiplier(), 1.0E-6D);
        assertEquals(0.60D, perfLeft.saSpeedBonus(), 1.0E-6D);
        assertEquals(0.0D, perfData.pressure(), 1.0E-6D);

        // 2) Precise Guard (0.35 ~ 0.60s = [7, 12)): 2 stacks -> gains +2 stacks (4) & SS 3s hold, 80% reduction (0.20x); Left-Click -> 3.0x SA +40% speed
        PlayerData precData = new PlayerData();
        for (int t = 0; t < 40; t++) {
            IaijutsuIroncladState.tick(precData, true, params);
        }
        assertEquals(2, precData.stacks(params.maxPressureStacks()));
        assertTrue(IaijutsuIroncladState.tryStartGuard(precData, 2L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(precData, true, params); // elapsed = 7, in [7, 12)
        }
        var precOut = IaijutsuIroncladState.evaluateIncomingHit(precData, true, true, params);
        assertEquals(GuardGrade.PRECISE_GUARD, precOut.grade());
        assertEquals(0.20D, precOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(4, precData.stacks(params.maxPressureStacks()));
        assertEquals(params.preciseGuardRankHoldTicks(), precOut.rankHoldTicksGranted());
        assertEquals(params.preciseGuardRankHoldTicks(), precData.rankHoldTicksRemaining());
        assertTrue(precData.hurtSoundMuteTicks() > 0);

        var precLeft = IaijutsuIroncladState.triggerLeftClickCounter(precData, params);
        assertTrue(precLeft.triggered());
        assertFalse(precLeft.perfectSaFreeAndCrit());
        assertEquals(3.0D, precLeft.multiplier(), 1.0E-6D);
        assertEquals(0.40D, precLeft.saSpeedBonus(), 1.0E-6D);
        assertEquals(0.0D, precData.pressure(), 1.0E-6D);

        // 3) Normal Guard (>= 0.60s = 12t): 60% reduction (0.40x), no stack gain, no rank hold grant, no Left-Click counter
        PlayerData normData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(normData, 3L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(normData, true, params); // elapsed = 12 >= Y
        }
        var normOut = IaijutsuIroncladState.evaluateIncomingHit(normData, true, true, params);
        assertEquals(GuardGrade.NORMAL_GUARD, normOut.grade());
        assertEquals(0.40D, normOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(0, normData.stacks(params.maxPressureStacks()));
        assertEquals(0, normOut.rankHoldTicksGranted());
        assertEquals(Phase.GUARDING, normData.phase());
        assertFalse(IaijutsuIroncladState.triggerLeftClickCounter(normData, params).triggered());
    }

    @Test
    void independentMultiplierChainBonusStacksOnPerfectOrPreciseAndClearsOtherwise() {
        PlayerData data = new PlayerData();
        for (int t = 0; t < 200; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(10, data.stacks(params.maxPressureStacks()));

        // 1st Perfect Guard -> 11.0x (chain = 0)
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(0, data.activeChainBonusCount());

        // Re-guard consumes current counter chance -> 2nd Perfect Guard -> chain = 1 (+120% -> x2.2): 11.0 * 2.2 = 24.2x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        assertEquals(0, data.counterWindowTicksRemaining());
        assertEquals(1, data.pendingChainBonusCount());
        var secondOut = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(1, data.activeChainBonusCount());
        assertEquals(24.2D, secondOut.previewCounterMultiplier(), 1.0E-6D);

        // Re-guard again -> 3rd Precise Guard -> chain = 2 (+240% -> x3.4): (1 + 10*0.5) * (1 + 2*1.2) = 6.0 * 3.4 = 20.4x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 3L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(2, data.activeChainBonusCount());

        var cashIn = IaijutsuIroncladState.triggerLeftClickCounter(data, params);
        assertTrue(cashIn.triggered());
        assertEquals(20.4D, cashIn.multiplier(), 1.0E-6D);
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

        // Hold into Normal Guard and take N-1 (1) hit -> release & re-guard refreshes hit counter!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger());
        assertEquals(1, data.normalBlockHitsThisStance());

        // Release and wait out brief anti-macro release cooldown -> re-guard starts fresh at 0 hits!
        IaijutsuIroncladState.releaseGuard(data, params);
        assertEquals(Phase.IDLE, data.phase());
        assertEquals(0, data.normalBlockHitsThisStance());
        assertEquals(4, data.stacks(params.maxPressureStacks()), "Releasing guard does not penalize pressure");
        for (int t = 0; t < params.emptyReleaseCooldownTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }

        // Now hold Normal Guard for all N = 2 hits without releasing -> breaks into 2.0s (40t) Stagger & clears pressure!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger()); // hit 1
        var secondHit = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params); // hit 2 -> BREAK!
        assertTrue(secondHit.brokeIntoStagger());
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

        // Unguarded hit & Back-hit while guarding both deal +50% (1.50x) without triggering 2.0s Stagger
        assertEquals(1.50D, IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).incomingDamageMultiplier(), 1.0E-6D);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        var backHit = IaijutsuIroncladState.evaluateIncomingHit(data, true, false, params);
        assertEquals(1.50D, backHit.incomingDamageMultiplier(), 1.0E-6D);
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
    void shortParryTargetStaggerGivesShortPerfectAndEvenShorterPreciseDurations() {
        assertEquals(12, params.perfectParryStunTicks());
        assertEquals(6, params.preciseParryStunTicks());
        assertTrue(params.preciseParryStunTicks() < params.perfectParryStunTicks());

        java.util.UUID mobId = java.util.UUID.randomUUID();
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 100L));

        IaijutsuIroncladState.applyTargetStagger(mobId, 100L, params.perfectParryStunTicks());
        assertTrue(IaijutsuIroncladState.isTargetStaggered(mobId, 100L));
        assertTrue(IaijutsuIroncladState.isTargetStaggered(mobId, 111L));
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 112L));

        IaijutsuIroncladState.applyTargetStagger(mobId, 200L, params.preciseParryStunTicks());
        assertTrue(IaijutsuIroncladState.isTargetStaggered(mobId, 205L));
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 206L));

        IaijutsuIroncladState.applyTargetStagger(mobId, 300L, 12);
        IaijutsuIroncladState.clearTargetStagger(mobId);
        assertFalse(IaijutsuIroncladState.isTargetStaggered(mobId, 302L));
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
        assertEquals(2, data.stacks(params.maxPressureStacks()));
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
        assertEquals(2, data.stacks(params.maxPressureStacks()), "Same-source rapid hit must not farm pressure");
        assertEquals(0, data.activeChainBonusCount(), "Same-source rapid hit must not farm chain bonus");

        // t=104 同源第 3 击（18t 内达到 3 个不同 tick）：激活高频持续流压制！此时仍在最后 1t 逃脱保护内
        IaijutsuIroncladState.tick(data, true, params); // followUp 3 -> 2
        IaijutsuIroncladState.tick(data, true, params); // followUp 2 -> 1
        boolean stream3 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 104L, params);
        assertTrue(stream3, "3 distinct hit ticks within 18 ticks must flag continuous stream");
        var hit3 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 104L, stream3, params);
        assertTrue(hit3.followUpAutoParry());
        assertEquals(2, data.stacks(params.maxPressureStacks()));

        // t=106 保护期归零，玩家仍站在持续伤害里硬架：强制降级为普通格挡，连吃 2 下破防失衡！
        IaijutsuIroncladState.tick(data, true, params); // followUp 1 -> 0
        IaijutsuIroncladState.tick(data, true, params);
        boolean stream4 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 106L, params);
        assertTrue(stream4);
        var hit4 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 106L, stream4, params);
        assertEquals(GuardGrade.NORMAL_GUARD, hit4.grade());
        assertEquals(0.40D, hit4.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(0, data.pendingChainBonusCount());
        assertFalse(hit4.brokeIntoStagger());

        boolean stream5 = IaijutsuIroncladState.recordIncomingSourceHit(data, voidBlossom, 108L, params);
        var hit5 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, voidBlossom, 108L, stream5, params);
        assertEquals(GuardGrade.NORMAL_GUARD, hit5.grade());
        assertTrue(hit5.brokeIntoStagger(), "Standing in continuous stream should break guard into Stagger");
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
        // 1. SA 触发失败时回滚快照，不吞掉剑势、续防倍率与反击机会
        PlayerData data = new PlayerData();
        for (int t = 0; t < 80; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 10L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(6, data.stacks(params.maxPressureStacks()));
        assertEquals(Phase.COUNTER_READY, data.phase());

        var snap = IaijutsuIroncladState.snapshotCounter(data);
        var outcome = IaijutsuIroncladState.triggerLeftClickCounter(data, 11L, params);
        assertTrue(outcome.triggered());
        assertEquals(0.0D, data.pressure(), 1.0E-6D);
        assertEquals(11L, data.activeInputId());

        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertEquals(Phase.COUNTER_READY, data.phase());
        assertEquals(6, data.stacks(params.maxPressureStacks()));
        assertEquals(GuardGrade.PERFECT_GUARD, data.primedCounterGrade());
        assertEquals(11L, data.activeInputId(), "Rollback must keep monotonic activeInputId so client sync does not drop later expiry packets");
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
    }

    @Test
    void packetsCleanLocalizationAndAssetsAreValid() throws Exception {
        PlayerData data = new PlayerData();
        for (int t = 0; t < 60; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 99L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);

        int customMask = (IaijutsuSettings.DEFAULT_MASK | IaijutsuSettings.BIT_SIMPLIFY_ALL_VFX)
                & ~IaijutsuSettings.BIT_PRECISE_VFX
                & ~IaijutsuSettings.BIT_TARGET_ECHO_VFX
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

            // Verify per-tier VFX master override, default-on target echo, default-off simplify toggle & independent audio/HUD bitmask rules
            assertFalse(IaijutsuSettings.isSimplifyAllVfxEnabled(IaijutsuSettings.DEFAULT_MASK));
            assertTrue(IaijutsuSettings.isTargetEchoVfxEnabled(IaijutsuSettings.DEFAULT_MASK));
            assertTrue(IaijutsuSettings.isSimplifyAllVfxEnabled(customMask));
            assertFalse(IaijutsuSettings.isTargetEchoVfxEnabled(customMask));
            assertTrue(IaijutsuSettings.isVfxEnabledForGrade(customMask, true, false));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(customMask, false, true));
            assertTrue(IaijutsuSettings.isVfxEnabledForGrade(customMask, false, false));
            assertFalse(IaijutsuSettings.isStackChimeSoundEnabled(customMask));
            assertTrue(IaijutsuSettings.isHudDisplayEnabled(customMask));
            int masterOffMask = IaijutsuSettings.DEFAULT_MASK & ~IaijutsuSettings.BIT_PARRY_VFX_MASTER;
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, true, false));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, false, true));
            assertFalse(IaijutsuSettings.isVfxEnabledForGrade(masterOffMask, false, false));
            assertFalse(IaijutsuSettings.isTargetEchoVfxEnabled(masterOffMask));
            assertTrue(IaijutsuSettings.isSoundEnabledForGrade(masterOffMask, true, false));

            // Verify legacy NBT missing TargetEchoVfx smoothly defaults to enabled without altering prior bits
            CompoundTag legacyTag = new CompoundTag();
            legacyTag.putBoolean(IaijutsuSettings.PARRY_VFX_MASTER, true);
            legacyTag.putBoolean(IaijutsuSettings.PERFECT_VFX, true);
            legacyTag.putBoolean(IaijutsuSettings.SIMPLIFY_ALL_VFX, true);
            int legacyMask = IaijutsuSettings.maskOf(legacyTag);
            assertTrue(IaijutsuSettings.isTargetEchoVfxEnabled(legacyMask));
            assertTrue(IaijutsuSettings.isSimplifyAllVfxEnabled(legacyMask));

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
        var itemMcmeta = GsonHelper.parse(Files.readString(resRoot.resolve("textures/item/iaijutsu_ironclad.png.mcmeta")));
        var animFrames = itemMcmeta.getAsJsonObject("animation").getAsJsonArray("frames");
        assertEquals(16, animFrames.size());
        for (int i = 0; i < animFrames.size(); i++) {
            int frameIdx = animFrames.get(i).getAsJsonObject().get("index").getAsInt();
            assertTrue(frameIdx >= 0 && frameIdx < itemImg.getHeight() / itemImg.getWidth(), "frame index out of bounds: " + frameIdx);
        }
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
    void tieredConcentrationRankSaSpeedSteppingAndConditionalTooltipsWorkCleanly() {
        // 1. 释放反击 SA 出鞘挥砍期间不叠加纳刀剑势与纳刀评分，离刀/失衡均复位冻结态与保鲜计时
        PlayerData data = new PlayerData();
        data.setRankFrozen(true);
        data.setRankHoldTicksRemaining(40);
        var saTick = IaijutsuIroncladState.tick(data, true, true, params);
        assertEquals(0, saTick.newlyGainedStacks());
        assertEquals(0, saTick.rankPointsToGrant());
        assertEquals(0.0D, data.pressure(), 1.0E-6D);
        assertEquals(39, data.rankHoldTicksRemaining());
        IaijutsuIroncladState.tick(data, false, false, params);
        assertFalse(data.isRankFrozen());
        assertEquals(0, data.rankHoldTicksRemaining());

        // 2. 分级评分维持：纳刀自动涨分严格封顶 S(1574) 并保底不衰减
        final long[] simTime = {100L};
        final int[] syncCount = {0};
        ConcentrationRank rank = new ConcentrationRank() {
            @Override
            public void addRankPoint(LivingEntity user, long point) {
                long t = simTime[0];
                ConcentrationRanks prev = getRank(t);
                setRawRankPoint(Math.min(getMaxCapacity(), Math.max(0L, point + getRankPoint(t))));
                setLastUpdte(t);
                if (prev.level < getRank(t).level) {
                    setLastRankRise(t);
                }
                syncCount[0]++;
            }
        };
        ServerPlayer dummyPlayer = null;
        long sCeiling = SlashBladeIaijutsuBridge.sCeilingPoints(rank);
        long ssTarget = SlashBladeIaijutsuBridge.ssTargetPoints(rank);
        long sssTarget = SlashBladeIaijutsuBridge.sssTargetPoints(rank);
        assertEquals(1574L, sCeiling);
        assertEquals(1649L, ssTarget);
        assertEquals(1799L, sssTarget);

        boolean frozen = false;
        for (int step = 0; step < 140; step++) {
            simTime[0] += 2L;
            frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(
                    rank, dummyPlayer, simTime[0], frozen, 15, false, step % 5 == 0);
        }
        assertTrue(frozen);
        assertEquals(sCeiling, rank.getRawRankPoint(), "Auto sheathed climb must strictly cap at S (1574)");
        assertEquals(IConcentrationRank.ConcentrationRanks.S, rank.getRank(simTime[0]));

        // 到达 S 后非心跳帧不浪费同步包，心跳帧正常保活且不衰减
        int syncAtS = syncCount[0];
        simTime[0] += 1L;
        frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(rank, dummyPlayer, simTime[0], frozen, 15, false, false);
        assertTrue(frozen);
        assertEquals(syncAtS, syncCount[0]);
        simTime[0] += 10L;
        frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(rank, dummyPlayer, simTime[0], frozen, 0, false, true);
        assertTrue(frozen);
        assertEquals(syncAtS + 1, syncCount[0]);
        assertEquals(sCeiling, rank.getRankPoint(simTime[0]));

        // 3. 精准格挡：在拔刀剑原版受击扣 -300 后恢复并直接抬升至 SS(1649)，保持 3 秒后衰减回落至 S(1574) 止跌
        rank.setRawRankPoint(1400L); // A
        rank.setLastUpdte(simTime[0]);
        long prePrecise = SlashBladeIaijutsuBridge.readEffectiveConcentrationPoint(rank, simTime[0], true);
        rank.addRankPoint(dummyPlayer, -rank.getUnitCapacity()); // 模拟原版 RankPointHandler -300 -> 1100
        SlashBladeIaijutsuBridge.restoreAndElevateConcentration(rank, dummyPlayer, simTime[0], prePrecise, SlashBladeCompat.RankTarget.SS);
        assertEquals(ssTarget, rank.getRawRankPoint());
        assertEquals(IConcentrationRank.ConcentrationRanks.SS, rank.getRank(simTime[0]));
        assertEquals(simTime[0], rank.getLastRankRise());

        // 3 秒(60t)保鲜期内稳固在 SS
        frozen = true;
        for (int t = 0; t < 60; t++) {
            simTime[0] += 1L;
            frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(rank, dummyPlayer, simTime[0], frozen, 0, true, t % 10 == 0);
        }
        assertTrue(frozen);
        assertEquals(ssTarget, rank.getRankPoint(simTime[0]));

        // 3 秒结束后开始自然衰减，经过 80t 必然回落并精确锁止于 S(1574)
        for (int t = 0; t < 80; t++) {
            simTime[0] += 1L;
            frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(rank, dummyPlayer, simTime[0], frozen, 0, false, t % 10 == 0);
        }
        assertTrue(frozen);
        assertEquals(sCeiling, rank.getRawRankPoint(), "SS decay must stop cleanly at S floor (1574)");
        assertEquals(IConcentrationRank.ConcentrationRanks.S, rank.getRank(simTime[0]));

        // 4. 完美格挡直达 SSS(1799)，且已有 SSS 时再触发精准格挡绝不向下覆盖为 SS；未破防普通格挡保分
        SlashBladeIaijutsuBridge.restoreAndElevateConcentration(rank, dummyPlayer, simTime[0], sCeiling, SlashBladeCompat.RankTarget.SSS);
        assertEquals(sssTarget, rank.getRawRankPoint());
        assertEquals(IConcentrationRank.ConcentrationRanks.SSS, rank.getRank(simTime[0]));

        SlashBladeIaijutsuBridge.restoreAndElevateConcentration(rank, dummyPlayer, simTime[0], sssTarget, SlashBladeCompat.RankTarget.SS);
        assertEquals(sssTarget, rank.getRawRankPoint(), "Precise guard must never downgrade existing SSS to SS");

        long preNormal = SlashBladeIaijutsuBridge.readEffectiveConcentrationPoint(rank, simTime[0], true);
        rank.addRankPoint(dummyPlayer, -rank.getUnitCapacity()); // 模拟普通格挡吃残伤 -300
        SlashBladeIaijutsuBridge.restoreAndElevateConcentration(rank, dummyPlayer, simTime[0], preNormal, SlashBladeCompat.RankTarget.PRESERVE);
        assertEquals(sssTarget, rank.getRawRankPoint(), "Non-breaking normal guard must preserve rank");

        // 保鲜期结束后 SSS 自然衰减至 S(1574) 且心跳保持同步不提前隐藏
        frozen = true;
        int syncBeforeDecay = syncCount[0];
        for (int t = 0; t < 240; t++) {
            simTime[0] += 1L;
            frozen = SlashBladeIaijutsuBridge.maintainConcentrationRank(rank, dummyPlayer, simTime[0], frozen, 0, false, t % 10 == 0);
        }
        assertTrue(frozen);
        assertEquals(sCeiling, rank.getRawRankPoint());
        assertTrue(syncCount[0] >= syncBeforeDecay + 20, "Heartbeat sync must fire during SSS->S decay so HUD stays visible");

        // 5. 客户端分级冻结镜像：S 及以内冻结，超出 S 且保鲜结束时放行衰减并在 S(1574) 锁止
        ConcentrationRank clientRank = new ConcentrationRank();
        clientRank.setRawRankPoint(ssTarget);
        clientRank.setLastUpdte(1000L);
        assertTrue(SlashBladeIaijutsuBridge.applyClientConcentrationFreeze(clientRank, 1005L, true, true));
        assertEquals(ssTarget, clientRank.getRankPoint(1005L));
        assertFalse(SlashBladeIaijutsuBridge.applyClientConcentrationFreeze(clientRank, 1025L, false, false));
        assertEquals(ssTarget - 20L, clientRank.getRankPoint(1025L));
        assertTrue(SlashBladeIaijutsuBridge.applyClientConcentrationFreeze(clientRank, 1100L, false, false));
        assertEquals(sCeiling, clientRank.getRawRankPoint());

        // 6. 反击 SA 逐帧步进提速：完美(+60% = 20t 补 12 步)、精准(+40% = 20t 补 8 步)、0% 提速(0 步)，每 tick 至多补 1 步绝不跳帧
        PlayerData perfSaData = new PlayerData();
        IaijutsuIroncladState.tryStartGuard(perfSaData, 1L, params);
        IaijutsuIroncladState.evaluateIncomingHit(perfSaData, true, true, params);
        IaijutsuIroncladState.triggerLeftClickCounter(perfSaData, 2L, params);
        int perfExtra = 0;
        for (int t = 0; t < 20; t++) {
            int step = IaijutsuIroncladState.tick(perfSaData, true, true, params).extraSaSteps();
            assertTrue(step == 0 || step == 1);
            perfExtra += step;
        }
        assertEquals(12, perfExtra, "+60% Perfect SA speed must produce exactly 12 extra virtual steps over 20 ticks");

        PlayerData precSaData = new PlayerData();
        IaijutsuIroncladState.tryStartGuard(precSaData, 3L, params);
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(precSaData, true, params);
        }
        IaijutsuIroncladState.evaluateIncomingHit(precSaData, true, true, params);
        IaijutsuIroncladState.triggerLeftClickCounter(precSaData, 4L, params);
        int precExtra = 0;
        for (int t = 0; t < 20; t++) {
            int step = IaijutsuIroncladState.tick(precSaData, true, true, params).extraSaSteps();
            assertTrue(step == 0 || step == 1);
            precExtra += step;
        }
        assertEquals(8, precExtra, "+40% Precise SA speed must produce exactly 8 extra virtual steps over 20 ticks");

        // 7. 物品提示条件显示：提速 > 0 时使用 *_sub_speed，提速 = 0 时自动切换为不带提速的 *_sub
        assertEquals("tooltip.goose_curios.iaijutsu_ironclad.ability.3.perfect_sub_speed",
                IaijutsuIroncladState.resolvePerfectSubTooltipKey(params));
        assertEquals("tooltip.goose_curios.iaijutsu_ironclad.ability.3.precise_sub_speed",
                IaijutsuIroncladState.resolvePreciseSubTooltipKey(params));

        Params zeroSpeedParams = new Params(
                params.pressurePerSecond(), params.guardPressureGain(), params.maxPressureStacks(),
                params.sheathedSpeedPerStack(), params.rankPointsPerSecond(),
                params.perfectGuardRankHoldTicks(), params.preciseGuardRankHoldTicks(),
                params.aggroRadius(), params.aggroIntervalTicks(),
                params.guardMoveSpeedMultiplier(), params.guardFacingAngleDegrees(),
                params.perfectWindowTicks(), params.preciseWindowTicks(), params.followUpSafetyTicks(),
                params.emptyReleaseCooldownTicks(),
                params.perfectParryStunTicks(), params.preciseParryStunTicks(),
                params.sameSourceParryMinIntervalTicks(), params.continuousStreamSuppressTicks(),
                params.preciseDamageReduction(), params.normalDamageReduction(), params.normalGuardMaxHits(),
                params.counterLeftClickWindowTicks(), params.perfectDamageBonusPerStack(), params.preciseDamageBonusPerStack(),
                0.0D, 0.0D,
                params.chainDamageBonusPerSuccess(), params.maxChainBonusCount(), params.counterSaBuffTicks(),
                params.staggerDurationTicks(), params.staggerExtraDamage(), params.unguardedExtraDamage()
        );
        assertEquals("tooltip.goose_curios.iaijutsu_ironclad.ability.3.perfect_sub",
                IaijutsuIroncladState.resolvePerfectSubTooltipKey(zeroSpeedParams));
        assertEquals("tooltip.goose_curios.iaijutsu_ironclad.ability.3.precise_sub",
                IaijutsuIroncladState.resolvePreciseSubTooltipKey(zeroSpeedParams));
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

    @Test
    void rollbackSyncCrossDimensionStaggerContinuousPreviewAndAddonEntityCritFallbackWork() {
        // 1. 回滚保留单调 activeInputId，后续自然过期同步包仍携带最新 inputId 避免客户端误判为过期旧包而卡死在 COUNTER_READY
        PlayerData data = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 10L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);

        long clientActiveInputId = 11L;
        var snap = IaijutsuIroncladState.snapshotCounter(data);
        IaijutsuIroncladState.triggerLeftClickCounter(data, clientActiveInputId, params);
        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertEquals(clientActiveInputId, data.activeInputId());
        IaijutsuSyncPacket rollbackPkt = IaijutsuSyncPacket.fromState(true, true, data, params, IaijutsuSettings.DEFAULT_MASK);
        assertEquals(Phase.COUNTER_READY.ordinal(), rollbackPkt.phaseOrdinal());
        assertEquals(clientActiveInputId, rollbackPkt.inputId());

        for (int t = 0; t <= params.counterLeftClickWindowTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(Phase.IDLE, data.phase());
        IaijutsuSyncPacket expiredPkt = IaijutsuSyncPacket.fromState(true, true, data, params, IaijutsuSettings.DEFAULT_MASK);
        assertEquals(Phase.IDLE.ordinal(), expiredPkt.phaseOrdinal());
        assertEquals(clientActiveInputId, expiredPkt.inputId(),
                "Expired IDLE sync packet after rollback must still match client activeInputId");

        // 2. wouldRecordAsContinuousStream 无副作用预判：多次预判不污染历史，且在第 3 次独立 tick 命中时与实际记录一致
        PlayerData streamData = new PlayerData();
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(streamData, "owner:laser", 100L, params));
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(streamData, "owner:laser", 102L, params));
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(streamData, "owner:laser", 104L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(streamData, "owner:laser", 100L, params));
        assertFalse(IaijutsuIroncladState.recordIncomingSourceHit(streamData, "owner:laser", 102L, params));
        assertTrue(IaijutsuIroncladState.wouldRecordAsContinuousStream(streamData, "owner:laser", 104L, params));
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(streamData, "owner:laser", 102L, params));
        assertTrue(IaijutsuIroncladState.recordIncomingSourceHit(streamData, "owner:laser", 104L, params));

        // 3. 附属 SA 实体识别与兜底暴击倍率：直接继承 SlashBlade Projectile（未实现 IShootable）也可识别并应用 1.5x 兜底暴击
        mods.flammpfeil.slashblade.entity.Projectile addonBladeProj =
                Mockito.mock(mods.flammpfeil.slashblade.entity.Projectile.class);
        assertTrue(SlashBladeIaijutsuBridge.isSlashBladeCombatEntity(addonBladeProj));

        Entity taggedEntity = Mockito.mock(Entity.class);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        tag.putDouble("goose_curios_iaijutsu_sa_mult", 4.0D);
        tag.putBoolean("goose_curios_iaijutsu_sa_crit_fallback", true);
        Mockito.when(taggedEntity.getPersistentData()).thenReturn(tag);

        DamageSource taggedSrc = Mockito.mock(DamageSource.class);
        Mockito.when(taggedSrc.getDirectEntity()).thenReturn(taggedEntity);
        assertTrue(SlashBladeIaijutsuBridge.isCounterSaEntity(taggedSrc));
        assertEquals(6.0D, SlashBladeIaijutsuBridge.getCounterSaEntityMultiplier(taggedSrc), 1.0E-6D);

        CompoundTag zeroStackTag = new CompoundTag();
        zeroStackTag.putBoolean("goose_curios_iaijutsu_sa_counter", true);
        Mockito.when(taggedEntity.getPersistentData()).thenReturn(zeroStackTag);
        assertTrue(SlashBladeIaijutsuBridge.isCounterSaEntity(taggedSrc),
                "0-stack counter SA entity must still be recognized via COUNTER_SA_TAG");
        assertEquals(1.0D, SlashBladeIaijutsuBridge.getCounterSaEntityMultiplier(taggedSrc), 1.0E-6D);
    }

    @Test
    void duplicateGuardDownDeathResetSuperSaQueueRemovalAndClientReadOnlyComboPeekWork() throws Exception {
        // 1. 重复 GUARD_DOWN 在预置冷却 > 0 时仍保持 GUARDING 且 guardInputHeld == true
        PlayerData data = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        assertTrue(data.guardCooldownTicks() > 0);
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params),
                "Duplicate GUARD_DOWN while GUARDING must preserve guard even with pre-armed cooldown");
        assertEquals(Phase.GUARDING, data.phase());
        assertTrue(data.guardInputHeld());
        assertEquals(2L, data.activeInputId());

        // 2. resetTransientOnDeath 清空同源高频历史与上次弹反源记录
        IaijutsuIroncladState.recordIncomingSourceHit(data, "owner:boss", 100L, params);
        IaijutsuIroncladState.recordIncomingSourceHit(data, "owner:boss", 102L, params);
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "owner:boss", 102L, false, params);
        assertTrue(IaijutsuIroncladState.wouldRecordAsContinuousStream(data, "owner:boss", 104L, params));
        IaijutsuIroncladState.resetTransientOnDeath(data);
        assertFalse(IaijutsuIroncladState.wouldRecordAsContinuousStream(data, "owner:boss", 104L, params),
                "Death reset must clear sourceHitHistories");
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 3L, params));
        var postDeathParry = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, "owner:boss", 104L, false, params);
        assertEquals(GuardGrade.PERFECT_GUARD, postDeathParry.grade(),
                "Death reset must clear lastParrySourceKey/lastParrySuccessTick");

        // 3. SuperSlashArts 封锁直接从 Scheduler 的 TimerQueue 移除 sendPartical 与 chargeSuperSA，不泄漏远期条目
        Scheduler scheduler = new Scheduler();
        scheduler.schedule("sendPartical", 500L, (e, q, t) -> {});
        scheduler.schedule("chargeSuperSA", 520L, (e, q, t) -> {});
        scheduler.schedule("keepMe", 530L, (e, q, t) -> {});
        SlashBladeIaijutsuBridge.cancelSuperSaTimers(scheduler);
        var queueField = Scheduler.class.getDeclaredField("queue");
        queueField.setAccessible(true);
        TimerQueue<?> timerQueue = (TimerQueue<?>) queueField.get(scheduler);
        assertFalse(timerQueue.getEventsIds().contains("sendPartical"));
        assertFalse(timerQueue.getEventsIds().contains("chargeSuperSA"));
        assertTrue(timerQueue.getEventsIds().contains("keepMe"));

        // 4. 客户端只读判断绝不调用会修改状态的 resolvCurrentComboState
        ISlashBladeState bladeState = Mockito.mock(ISlashBladeState.class);
        LivingEntity entity = Mockito.mock(LivingEntity.class);
        ResourceLocation standbyId = new ResourceLocation("slashblade", "standby");
        Mockito.when(bladeState.peekCurrentComboStateTicks(entity)).thenReturn(java.util.Map.entry(0, standbyId));
        Mockito.when(bladeState.getComboSeq()).thenReturn(standbyId);
        assertEquals(standbyId, SlashBladeIaijutsuBridge.resolveComboId(bladeState, entity, true));
        Mockito.verify(bladeState, Mockito.never()).resolvCurrentComboState(Mockito.any());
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

    @Test
    void deadZoneAutoDeflectsWithoutRewardUnequipPreservesStaggerAndDeathResetsInputId() {
        // 1. [followUpSafetyTicks=5, sameSourceParryMinIntervalTicks=8) 区间离散快招：自动偏折（0 伤害、无续防奖励），不漏全伤
        PlayerData data = new PlayerData();
        String boss = "owner:fast-combo";
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 10L, params));
        boolean cs1 = IaijutsuIroncladState.recordIncomingSourceHit(data, boss, 100L, params);
        assertFalse(cs1);
        var h1 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, boss, 100L, cs1, params);
        assertEquals(GuardGrade.PERFECT_GUARD, h1.grade());
        assertEquals(0, data.activeChainBonusCount());

        // 推进 6 tick（超过 followUpSafetyTicks=5 但 < sameSourceParryMinIntervalTicks=8）后新起手格挡
        for (int i = 0; i < 6; i++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 11L, params));
        // 仅 1 次命中 + 1 次 t=106 命中，不是持续流（continuousStreamSuppressed == false）
        boolean cs2 = IaijutsuIroncladState.recordIncomingSourceHit(data, boss, 106L, params);
        assertFalse(cs2);
        var h2 = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, boss, 106L, cs2, params);
        assertTrue(h2.followUpAutoParry(), "Discrete rapid hit inside [5, 8) dead zone must auto-deflect cleanly");
        assertEquals(0.0D, h2.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(0, data.activeChainBonusCount(), "Dead-zone auto-deflect must not farm chain stacks");

        // 2. 破防失衡期间摘下饰品保留失衡易伤倒计时，防止切饰品逃避破防惩罚
        java.util.UUID wearer = java.util.UUID.randomUUID();
        IaijutsuIroncladState.setEquippedCount(wearer, 1);
        PlayerData vData = IaijutsuIroncladState.getOrCreate(wearer);
        // 打满普通格挡破防进入 VULNERABLE
        assertTrue(IaijutsuIroncladState.tryStartGuard(vData, 1L, params));
        for (int t = 0; t < params.preciseWindowTicks(); t++) {
            IaijutsuIroncladState.tick(vData, true, params);
        }
        IaijutsuIroncladState.evaluateIncomingHit(vData, true, true, params);
        IaijutsuIroncladState.evaluateIncomingHit(vData, true, true, params);
        assertEquals(Phase.VULNERABLE, vData.phase());
        int remainTicks = vData.vulnerableTicksRemaining();
        assertTrue(remainTicks > 0);

        IaijutsuIroncladState.setEquippedCount(wearer, 0);
        assertFalse(IaijutsuIroncladState.isEquipped(wearer));
        assertTrue(IaijutsuIroncladState.isUnequippedVulnerable(wearer));
        for (int i = 0; i < remainTicks; i++) {
            IaijutsuIroncladState.tickUnequippedVulnerable(wearer);
        }
        assertFalse(IaijutsuIroncladState.isUnequippedVulnerable(wearer));

        // 3. 死亡重置将 activeInputId 归零，避免客户端重连/重生后 inputId 错位被静默丢弃
        vData.setActiveInputId(999L);
        IaijutsuIroncladState.resetTransientOnDeath(vData);
        assertEquals(0L, vData.activeInputId());
    }
}
