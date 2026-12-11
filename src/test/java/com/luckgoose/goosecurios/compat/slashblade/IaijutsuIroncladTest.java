package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.compat.playbook.PlaybookRoughBladeBridge;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.AutoGuardMode;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.GuardGrade;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Params;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.Phase;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState.PlayerData;
import com.luckgoose.goosecurios.network.IaijutsuFxPacket;
import com.luckgoose.goosecurios.network.IaijutsuGuardInputPacket;
import com.luckgoose.goosecurios.network.CurioSettingsUpdatePacket;
import com.luckgoose.goosecurios.network.CurioConfigSyncPacket;
import com.luckgoose.goosecurios.network.IaijutsuSyncPacket;
import io.netty.buffer.Unpooled;
import mods.flammpfeil.slashblade.capability.concentrationrank.ConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.BladeStandEntity;
import mods.flammpfeil.slashblade.event.Scheduler;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.timers.TimerQueue;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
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

    @BeforeAll
    static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    private final Params params = Params.defaults();

    @AfterEach
    void cleanup() {
        IaijutsuIroncladState.clearAll();
    }

    @Test
    void sheathedAutoPressureCapsAt6WithoutSpeedBonusWhileParryOverchargesTo10AndRaisesRankContinuously() {
        PlayerData data = new PlayerData();
        assertEquals(0.0D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);
        assertEquals(6, params.computeEffectivePerfectWindowTicks(0));
        assertEquals(11, params.computeEffectivePreciseWindowTicks(0));

        // 纳刀 10 秒（200 tick）：自然回复封顶 3 层，移速加成为 0，精准格挡窗口延长至 17 tick，评分持续上涨
        int rankIn10s = 0;
        for (int t = 0; t < 200; t++) {
            rankIn10s += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(3, data.stacks(params.maxPressureStacks()));
        assertEquals(3.0D, data.pressure(), 1.0E-6D);
        assertEquals(0.0D, IaijutsuIroncladState.computeSheathedSpeedBonus(data, params), 1.0E-6D);
        assertEquals(6, params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks())));
        assertEquals(17, params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks())));
        assertEquals(10 * params.rankPointsPerSecond(), rankIn10s);

        // 达到 3 层自然上限后评分仍持续攀升，剑势不再自然增长
        int extraRank = 0;
        for (int t = 0; t < 40; t++) {
            extraRank += IaijutsuIroncladState.tick(data, true, params).rankPointsToGrant();
        }
        assertEquals(3, data.stacks(params.maxPressureStacks()));
        assertEquals(2 * params.rankPointsPerSecond(), extraRank);

        // 额外 2 层（4~5 层）需通过完美/精准格挡叠加（3 -> 4 -> 5），且纳刀保留已获取的额外层数不回退
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(4, data.stacks(params.maxPressureStacks()));
        assertEquals(8, params.computeEffectivePerfectWindowTicks(4));
        assertEquals(19, params.computeEffectivePreciseWindowTicks(4));

        // 3 秒反击窗过期回到 IDLE 后，继续纳刀 2 秒仍保持 4 层不掉层也不自动涨到 5 层
        for (int t = 0; t < params.counterLeftClickWindowTicks() + 40; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertEquals(Phase.IDLE, data.phase());
        assertEquals(4, data.stacks(params.maxPressureStacks()));

        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(5, data.stacks(params.maxPressureStacks()));
        assertEquals(10, params.computeEffectivePerfectWindowTicks(5));
        assertEquals(21, params.computeEffectivePreciseWindowTicks(5));
    }

    @Test
    void threeTierGuardGrantsPressureAndRankAndScalesPerfectAndPreciseLeftClickSa() {
        // 1) Perfect Guard (0 ~ 0.30s = 6t): 0 stacks -> gains +1 stack & SSS 3s hold, 100% immunity; Left-Click -> 3.0x Perfect SA +60% speed
        PlayerData perfData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(perfData, 1L, params));
        IaijutsuIroncladState.tick(perfData, true, params); // elapsed = 1 < 6
        var perfOut = IaijutsuIroncladState.evaluateIncomingHit(perfData, true, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, perfOut.grade());
        assertEquals(0.0D, perfOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(1, perfData.stacks(params.maxPressureStacks()));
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

        // 2) Precise Guard (0.30 ~ 0.55s + bonus): 2 stacks -> gains +1 stack (3) & SS 3s hold, 80% reduction (0.20x); Left-Click -> 4.0x SA +40% speed
        PlayerData precData = new PlayerData();
        for (int t = 0; t < 40; t++) {
            IaijutsuIroncladState.tick(precData, true, params);
        }
        assertEquals(2, precData.stacks(params.maxPressureStacks()));
        assertTrue(IaijutsuIroncladState.tryStartGuard(precData, 2L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(precData, true, params); // elapsed = 6, in [6, effectivePrecise)
        }
        var precOut = IaijutsuIroncladState.evaluateIncomingHit(precData, true, true, params);
        assertEquals(GuardGrade.PRECISE_GUARD, precOut.grade());
        assertEquals(0.20D, precOut.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(3, precData.stacks(params.maxPressureStacks()));
        assertEquals(params.preciseGuardRankHoldTicks(), precOut.rankHoldTicksGranted());
        assertEquals(params.preciseGuardRankHoldTicks(), precData.rankHoldTicksRemaining());
        assertTrue(precData.hurtSoundMuteTicks() > 0);

        var precLeft = IaijutsuIroncladState.triggerLeftClickCounter(precData, params);
        assertTrue(precLeft.triggered());
        assertFalse(precLeft.perfectSaFreeAndCrit());
        assertEquals(4.0D, precLeft.multiplier(), 1.0E-6D);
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
        assertEquals(3, data.stacks(params.maxPressureStacks()));

        // 1st Perfect Guard: 3 -> 4 stacks, chain = 0 -> 1 + 4*2.0 = 9.0x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        var firstOut = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(4, data.stacks(params.maxPressureStacks()));
        assertEquals(0, data.activeChainBonusCount());
        assertEquals(9.0D, firstOut.previewCounterMultiplier(), 1.0E-6D);

        // Re-guard consumes current counter chance -> 2nd Perfect Guard: 4 -> 5 stacks, chain = 1 (+150% -> x2.5): 11.0 * 2.5 = 27.5x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        assertEquals(0, data.counterWindowTicksRemaining());
        assertEquals(1, data.pendingChainBonusCount());
        var secondOut = IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(5, data.stacks(params.maxPressureStacks()));
        assertEquals(1, data.activeChainBonusCount());
        assertEquals(27.5D, secondOut.previewCounterMultiplier(), 1.0E-6D);

        // Re-guard again -> 3rd Precise Guard -> chain = 2 (+300% -> x4.0): (1 + 5*1.0) * (1 + 2*1.5) = 6.0 * 4.0 = 24.0x
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 3L, params));
        int effPerfectAt5 = params.computeEffectivePerfectWindowTicks(data.stacks(params.maxPressureStacks()));
        for (int t = 0; t < effPerfectAt5; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params);
        assertEquals(2, data.activeChainBonusCount());

        var cashIn = IaijutsuIroncladState.triggerLeftClickCounter(data, params);
        assertTrue(cashIn.triggered());
        assertEquals(24.0D, cashIn.multiplier(), 1.0E-6D);
        assertEquals(0.0D, data.pressure(), 1.0E-6D);

        // Falling into Normal Guard (after effective precise window) clears stacked chain bonus
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 4L, params));
        IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params); // Perfect #1
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 5L, params)); // stakes pendingChain = 1
        int effPreciseAfter1 = params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks()));
        for (int t = 0; t < effPreciseAfter1; t++) {
            IaijutsuIroncladState.tick(data, true, params); // hold past effective Y into Normal Guard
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
        assertEquals(3, data.stacks(params.maxPressureStacks()));

        // Hold into Normal Guard and take N-1 (1) hit -> release & re-guard refreshes hit counter!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 1L, params));
        int effPreciseAt3 = params.computeEffectivePreciseWindowTicks(data.stacks(params.maxPressureStacks()));
        for (int t = 0; t < effPreciseAt3; t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        assertFalse(IaijutsuIroncladState.evaluateIncomingHit(data, true, true, params).brokeIntoStagger());
        assertEquals(1, data.normalBlockHitsThisStance());

        // Release and wait out brief anti-macro release cooldown -> re-guard starts fresh at 0 hits!
        IaijutsuIroncladState.releaseGuard(data, params);
        assertEquals(Phase.IDLE, data.phase());
        assertEquals(0, data.normalBlockHitsThisStance());
        assertEquals(3, data.stacks(params.maxPressureStacks()), "Releasing guard does not penalize pressure");
        for (int t = 0; t < params.emptyReleaseCooldownTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }

        // Now hold Normal Guard for all N = 2 hits without releasing -> breaks into 2.0s (40t) Stagger & clears pressure!
        assertTrue(IaijutsuIroncladState.tryStartGuard(data, 2L, params));
        for (int t = 0; t < effPreciseAt3; t++) {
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
        assertEquals(4, data.stacks(params.maxPressureStacks()));
        assertEquals(Phase.COUNTER_READY, data.phase());

        var snap = IaijutsuIroncladState.snapshotCounter(data);
        var outcome = IaijutsuIroncladState.triggerLeftClickCounter(data, 11L, params);
        assertTrue(outcome.triggered());
        assertEquals(0.0D, data.pressure(), 1.0E-6D);
        assertEquals(11L, data.activeInputId());

        IaijutsuIroncladState.rollbackTriggeredSa(data, snap);
        assertEquals(Phase.COUNTER_READY, data.phase());
        assertEquals(4, data.stacks(params.maxPressureStacks()));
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

            CurioSettingsUpdatePacket updatePkt = new CurioSettingsUpdatePacket(
                    CurioSettingsUpdatePacket.Kind.IAIJUTSU, 3, 12, customMask);
            CurioSettingsUpdatePacket.encode(updatePkt, buf);
            assertEquals(updatePkt, CurioSettingsUpdatePacket.decode(buf));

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
        Mockito.doAnswer(inv -> {
            Object target = inv.getArgument(0);
            Class<?> cls = target instanceof Class<?> c ? c : target.getClass();
            for (Method m : cls.getDeclaredMethods()) {
                if (m.isAnnotationPresent(net.minecraftforge.eventbus.api.SubscribeEvent.class)
                        && m.getParameterCount() == 1) {
                    registeredEventTypes.add(m.getParameterTypes()[0].getName());
                }
            }
            return null;
        }).when(mockBus).register(Mockito.any());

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

    @Test
    void perfectCounterSaBypassesDoArtsAndUnusableOrNoIntentSaFallsBackToRapidSlash() {
        ResourceLocation noneId = new ResourceLocation("slashblade", "none");
        ResourceLocation rapidSlashId = new ResourceLocation("slashblade", "rapid_slash");
        ResourceLocation justCombo = new ResourceLocation("slashblade", "judgement_cut_just");
        ResourceLocation normalCombo = new ResourceLocation("slashblade", "judgement_cut");
        ResourceLocation customCombo = new ResourceLocation("slashblade", "custom_override_sa");
        LivingEntity wearer = Mockito.mock(LivingEntity.class);

        // 1. 标准 SlashArts（含原版拔刀剑与无锋道全部 SA）：完美反击直接读取 getComboStateJust/getComboState，不调用 doArts
        SlashArts standardArts = new SlashArts(e -> normalCombo).setComboStateJust(e -> justCombo);
        SlashArts spiedStandard = Mockito.spy(standardArts);

        var perfectResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                true, spiedStandard, wearer, true, noneId, rapidSlashId);
        assertEquals(justCombo, perfectResult.comboId());
        assertTrue(perfectResult.usedOwnSa());
        Mockito.verify(spiedStandard, Mockito.never()).doArts(Mockito.any(), Mockito.any());

        // 2. 精准反击（perfectSa=false）：仍走 doArts(Success)，保留无锋道剑意校验、消耗与红字提示
        var preciseResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                true, spiedStandard, wearer, false, noneId, rapidSlashId);
        assertEquals(normalCombo, preciseResult.comboId());
        assertTrue(preciseResult.usedOwnSa());
        Mockito.verify(spiedStandard).doArts(SlashArts.ArtsType.Success, wearer);

        // 3. 精准反击时剑意不足（doArts 返回 NONE）：保留 doArts 调用以触发无锋道红字提示，并回退为迅冲斩（不扣 SA 消耗）
        SlashArts noIntentArts = Mockito.spy(new SlashArts(e -> normalCombo) {
            @Override
            public ResourceLocation doArts(ArtsType type, LivingEntity entity) {
                return noneId;
            }
        });
        var lowIntentResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                true, noIntentArts, wearer, false, noneId, rapidSlashId);
        assertEquals(rapidSlashId, lowIntentResult.comboId());
        assertFalse(lowIntentResult.usedOwnSa());
        Mockito.verify(noIntentArts).doArts(SlashArts.ArtsType.Success, wearer);

        // 4. 断刀 / 封刀 / 未附魔（canUseOwnSa=false）或无 SA 拔刀剑（arts=null）：直接回退迅冲斩，不调用 doArts
        SlashArts brokenBladeArts = Mockito.spy(new SlashArts(e -> normalCombo).setComboStateJust(e -> justCombo));
        var brokenResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                false, brokenBladeArts, wearer, false, noneId, rapidSlashId);
        assertEquals(rapidSlashId, brokenResult.comboId());
        assertFalse(brokenResult.usedOwnSa());
        Mockito.verify(brokenBladeArts, Mockito.never()).doArts(Mockito.any(), Mockito.any());

        var noSaResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                true, null, wearer, true, noneId, rapidSlashId);
        assertEquals(rapidSlashId, noSaResult.comboId());
        assertFalse(noSaResult.usedOwnSa());

        // 5. 第三方拔刀附属覆写 doArts 且标准 getter 返回 NONE 时，完美反击能安全回退至覆写的 doArts
        SlashArts customOverrideArts = new SlashArts(e -> noneId) {
            @Override
            public ResourceLocation doArts(ArtsType type, LivingEntity entity) {
                return type == ArtsType.Jackpot ? customCombo : noneId;
            }
        };
        var customResult = SlashBladeIaijutsuBridge.resolveCounterSaCombo(
                true, customOverrideArts, wearer, true, noneId, rapidSlashId);
        assertEquals(customCombo, customResult.comboId());
        assertTrue(customResult.usedOwnSa());
    }

    @Test
    void moltenAffixReentrantInFireIsCanceledDuringGuardedOuterAttackAndCleanedUp() {
        java.util.UUID defenderId = java.util.UUID.randomUUID();
        LivingEntity defender = Mockito.mock(LivingEntity.class);
        Mockito.when(defender.getUUID()).thenReturn(defenderId);

        LivingEntity other = Mockito.mock(LivingEntity.class);
        Mockito.when(other.getUUID()).thenReturn(java.util.UUID.randomUUID());

        DamageSource outerMobAttack = Mockito.mock(DamageSource.class);
        Mockito.when(outerMobAttack.is(DamageTypes.IN_FIRE)).thenReturn(false);

        DamageSource moltenReentrantInFire = Mockito.mock(DamageSource.class);
        Mockito.when(moltenReentrantInFire.is(DamageTypes.IN_FIRE)).thenReturn(true);
        Mockito.when(moltenReentrantInFire.getEntity()).thenReturn(null);
        Mockito.when(moltenReentrantInFire.getDirectEntity()).thenReturn(null);

        try {
            // 无外层格挡帧时，不拦截普通环境 in_fire
            assertFalse(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(defender, moltenReentrantInFire, 12.0F, 100L));

            // 推入外层格挡帧（精准/普通格挡待 LOW 结算）：同目标、同 tick、同伤害值的无归属重入 in_fire 必须拦截
            IaijutsuEventHandler.pushActiveGuardAttackFrame(defenderId, outerMobAttack, 12.0F, 100L);
            assertTrue(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(defender, moltenReentrantInFire, 12.0F, 100L));
            // 外层攻击源本身、其他目标、不同伤害值、或非 IN_FIRE 绝不误杀
            assertFalse(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(defender, outerMobAttack, 12.0F, 100L));
            assertFalse(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(other, moltenReentrantInFire, 12.0F, 100L));
            assertFalse(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(defender, moltenReentrantInFire, 1.0F, 100L));

            // 弹出外层帧后立即恢复，不泄漏
            IaijutsuEventHandler.popActiveGuardAttackFrame(defender, outerMobAttack);
            assertFalse(IaijutsuEventHandler.shouldCancelReentrantMoltenFire(defender, moltenReentrantInFire, 12.0F, 100L));
        } finally {
            IaijutsuEventHandler.clearActiveGuardAttackFrames();
        }
    }

    @Test
    void bladeStandEntityDetectionRecognizesBladeStandsOnly() {
        BladeStandEntity stand = Mockito.mock(BladeStandEntity.class);
        Entity nonStand = Mockito.mock(Entity.class);
        assertTrue(SlashBladeIaijutsuBridge.isBladeStandEntity(stand));
        assertFalse(SlashBladeIaijutsuBridge.isBladeStandEntity(nonStand));
        assertFalse(SlashBladeIaijutsuBridge.isBladeStandEntity(null));
    }

    @Test
    void autoPerfectGuardLuckgooseTriggersFromIdleBackArcAndContinuousStreamWhenHoldingBlade() {
        PlayerData data = new PlayerData();
        String boss = "mob:boss";

        // 1. 持刀且处于 IDLE、背面受击、连续高频流压制：仍自动触发完美格挡并可弹反投射物
        assertTrue(IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, false, boss, 100L, true, AutoGuardMode.PERFECT, params));
        var first = IaijutsuIroncladState.evaluateIncomingHit(
                data, true, false, boss, 100L, true, AutoGuardMode.PERFECT, params);
        assertEquals(GuardGrade.PERFECT_GUARD, first.grade());
        assertFalse(first.followUpAutoParry());
        assertEquals(0.0D, first.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(Phase.COUNTER_READY, data.phase());
        assertEquals(GuardGrade.PERFECT_GUARD, data.primedCounterGrade());
        assertEquals(params.guardPressureGain(), data.stacks(params.maxPressureStacks()));

        // 2. 连击保护窗内快速续击：自动偏折（0 伤、不刷层、保持完美格挡反击态）
        var followUp = IaijutsuIroncladState.evaluateIncomingHit(
                data, true, false, boss, 102L, true, AutoGuardMode.PERFECT, params);
        assertEquals(GuardGrade.PERFECT_GUARD, followUp.grade());
        assertTrue(followUp.followUpAutoParry());
        assertEquals(0.0D, followUp.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(GuardGrade.PERFECT_GUARD, data.primedCounterGrade());

        // 3. 过了同源冷却且仍在反击窗口内再次受击：自动续防叠加连段
        for (int t = 0; t < params.sameSourceParryMinIntervalTicks(); t++) {
            IaijutsuIroncladState.tick(data, true, params);
        }
        var chained = IaijutsuIroncladState.evaluateIncomingHit(
                data, true, false, boss, 100L + params.sameSourceParryMinIntervalTicks(), true, AutoGuardMode.PERFECT, params);
        assertEquals(GuardGrade.PERFECT_GUARD, chained.grade());
        assertFalse(chained.followUpAutoParry());
        assertEquals(1, chained.chainBonusCount());
        assertEquals(GuardGrade.PERFECT_GUARD, data.primedCounterGrade());

        // 4. 左键反击直接打出完美反击 SA
        var counter = IaijutsuIroncladState.triggerLeftClickCounter(data, params);
        assertTrue(counter.triggered());
        assertEquals(GuardGrade.PERFECT_GUARD, counter.grade());
        assertTrue(counter.perfectSaFreeAndCrit());

        // 5. 未手持拔刀剑时绝不生效
        PlayerData unarmed = new PlayerData();
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(
                unarmed, false, true, boss, 200L, false, AutoGuardMode.PERFECT, params));
        var unarmedOut = IaijutsuIroncladState.evaluateIncomingHit(
                unarmed, false, true, boss, 200L, false, AutoGuardMode.PERFECT, params);
        assertEquals(GuardGrade.NONE, unarmedOut.grade());
        assertEquals(1.0D, unarmedOut.incomingDamageMultiplier(), 1.0E-6D);
    }

    @Test
    void autoPreciseGuardHuanghuangTriggersPreciseGuardWithoutPerfectReflection() {
        PlayerData data = new PlayerData();
        String boss = "mob:boss";
        double expectedIncoming = 1.0D - params.preciseDamageReduction();

        // 1. 持刀且处于 IDLE、背面受击、连续高频流压制：自动触发精准格挡且绝不按完美格挡弹反投射物
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(
                data, true, true, boss, 100L, false, AutoGuardMode.PRECISE, params));
        var first = IaijutsuIroncladState.evaluateIncomingHit(
                data, true, false, boss, 100L, true, AutoGuardMode.PRECISE, params);
        assertEquals(GuardGrade.PRECISE_GUARD, first.grade());
        assertFalse(first.followUpAutoParry());
        assertEquals(expectedIncoming, first.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(Phase.COUNTER_READY, data.phase());
        assertEquals(GuardGrade.PRECISE_GUARD, data.primedCounterGrade());
        assertEquals(params.guardPressureGain(), data.stacks(params.maxPressureStacks()));

        // 2. 短间隔连击：保持精准格挡减伤，不升级为完美格挡也不降级破防
        var rapid = IaijutsuIroncladState.evaluateIncomingHit(
                data, true, false, boss, 102L, true, AutoGuardMode.PRECISE, params);
        assertEquals(GuardGrade.PRECISE_GUARD, rapid.grade());
        assertFalse(rapid.followUpAutoParry());
        assertFalse(rapid.brokeIntoStagger());
        assertEquals(expectedIncoming, rapid.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(GuardGrade.PRECISE_GUARD, data.primedCounterGrade());

        // 3. 即使手动正处于完美窗内架刀，huanghuang 模式下仍稳定判定为精准格挡
        PlayerData manualGuard = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(manualGuard, 1L, params));
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(
                manualGuard, true, true, boss, 120L, false, AutoGuardMode.PRECISE, params));
        var forcedPrecise = IaijutsuIroncladState.evaluateIncomingHit(
                manualGuard, true, true, boss, 120L, false, AutoGuardMode.PRECISE, params);
        assertEquals(GuardGrade.PRECISE_GUARD, forcedPrecise.grade());
        assertEquals(GuardGrade.PRECISE_GUARD, manualGuard.primedCounterGrade());

        // 4. 左键反击打出精准反击 SA（非完美免消耗必暴）
        var counter = IaijutsuIroncladState.triggerLeftClickCounter(data, params);
        assertTrue(counter.triggered());
        assertEquals(GuardGrade.PRECISE_GUARD, counter.grade());
        assertFalse(counter.perfectSaFreeAndCrit());

        // 5. 未手持拔刀剑时绝不生效
        PlayerData unarmed = new PlayerData();
        var unarmedOut = IaijutsuIroncladState.evaluateIncomingHit(
                unarmed, false, true, boss, 200L, false, AutoGuardMode.PRECISE, params);
        assertEquals(GuardGrade.NONE, unarmedOut.grade());
        assertEquals(1.0D, unarmedOut.incomingDamageMultiplier(), 1.0E-6D);
    }

    @Test
    void autoGuardModePersistsAcrossUnequipAndClearsOnLogoutOrClearAll() {
        java.util.UUID playerId = java.util.UUID.randomUUID();
        IaijutsuIroncladState.setEquippedCount(playerId, 1);
        IaijutsuIroncladState.setAutoGuardMode(playerId, AutoGuardMode.PERFECT);
        assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(playerId));

        // 摘下饰品保留模式（仅在再次佩戴且手持拔刀剑时生效）
        IaijutsuIroncladState.setEquippedCount(playerId, 0);
        assertEquals(AutoGuardMode.PERFECT, IaijutsuIroncladState.getAutoGuardMode(playerId));

        // 登出清理（clearPlayer）移除模式
        IaijutsuIroncladState.clearPlayer(playerId);
        assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(playerId));

        // 停服清理（clearAll）移除模式
        IaijutsuIroncladState.setAutoGuardMode(playerId, AutoGuardMode.PRECISE);
        IaijutsuIroncladState.clearAll();
        assertEquals(AutoGuardMode.NONE, IaijutsuIroncladState.getAutoGuardMode(playerId));
    }

    @Test
    void roughBladeSa20OptionBDecisionBoostTagsSkillMessageAndDelayedDriveWindow() {
        ResourceLocation ownCombo = new ResourceLocation("slashblade", "judgement_cut_slash_just");
        ResourceLocation rapidSlash = new ResourceLocation("slashblade", "rapid_slash");
        SlashArts dummyArts = new SlashArts(e -> ownCombo);

        var ownSaRes = new SlashBladeIaijutsuBridge.CounterSaResolution(ownCombo, true);
        var fallbackRes = new SlashBladeIaijutsuBridge.CounterSaResolution(rapidSlash, false);

        // 1. 仅当已加载无锋道 + 完美反击 + 释放自身 SA 时启用方案 B SA 2.0 增幅
        assertTrue(SlashBladeIaijutsuBridge.shouldApplyRoughBladeSa20(true, true, ownSaRes, dummyArts));
        assertFalse(SlashBladeIaijutsuBridge.shouldApplyRoughBladeSa20(false, true, ownSaRes, dummyArts));
        assertFalse(SlashBladeIaijutsuBridge.shouldApplyRoughBladeSa20(true, false, ownSaRes, dummyArts));
        assertFalse(SlashBladeIaijutsuBridge.shouldApplyRoughBladeSa20(true, true, fallbackRes, dummyArts));
        assertFalse(SlashBladeIaijutsuBridge.shouldApplyRoughBladeSa20(true, true, ownSaRes, null));

        // 2. boost2=16 / boost3=21 写入与精准/回退前清理无残留
        CompoundTag nbt = new CompoundTag();
        ServerPlayer player = Mockito.mock(ServerPlayer.class);
        Mockito.when(player.getPersistentData()).thenReturn(nbt);

        PlaybookRoughBladeBridge.applySa20BoostTags(player);
        assertEquals(16, nbt.getInt(PlaybookRoughBladeBridge.BOOST2_TAG));
        assertEquals(21, nbt.getInt(PlaybookRoughBladeBridge.BOOST3_TAG));

        PlaybookRoughBladeBridge.clearSa20BoostTags(player);
        assertFalse(nbt.contains(PlaybookRoughBladeBridge.BOOST2_TAG));
        assertFalse(nbt.contains(PlaybookRoughBladeBridge.BOOST3_TAG));

        // 3. 深红加粗 "<SA名称> 2.0" 提示构造
        MutableComponent msg = PlaybookRoughBladeBridge.buildSa20SkillMessage(Component.literal("次元斩"));
        assertNotNull(msg);
        assertEquals("次元斩 2.0", msg.getString());
        assertTrue(msg.getStyle().isBold());
        assertEquals(ChatFormatting.DARK_RED.getColor(), msg.getStyle().getColor().getValue());
        assertNull(PlaybookRoughBladeBridge.buildSa20SkillMessage(null));

        // 4. OnCharge2 延迟大剑气（如无锋道 ZJ +54t）放行窗与清理
        java.util.UUID wearerId = java.util.UUID.randomUUID();
        try {
            assertFalse(SlashBladeIaijutsuBridge.isWithinSa20DelayedDriveWindow(wearerId, 100L));
            SlashBladeIaijutsuBridge.markSa20DelayedDriveWindow(wearerId, 100L);
            assertTrue(SlashBladeIaijutsuBridge.isWithinSa20DelayedDriveWindow(wearerId, 154L));
            assertTrue(SlashBladeIaijutsuBridge.isWithinSa20DelayedDriveWindow(wearerId, 180L));
            assertFalse(SlashBladeIaijutsuBridge.isWithinSa20DelayedDriveWindow(wearerId, 181L));

            SlashBladeIaijutsuBridge.markSa20DelayedDriveWindow(wearerId, 200L);
            SlashBladeIaijutsuBridge.clearPlayer(wearerId);
            assertFalse(SlashBladeIaijutsuBridge.isWithinSa20DelayedDriveWindow(wearerId, 210L));
        } finally {
            SlashBladeIaijutsuBridge.clearAll();
        }
    }

    @Test
    void holdAutoGuardPreservesGradeResetsCounterWindowWithoutStackOrChainAndExpiresWithCounter() {
        String beamSource = "mob:laser-boss";

        // 1. 完美格挡按住右键持续自动续挡：保持完美等级（0 伤 + 弹反投射物）、重置 3s 反击时间、不加剑势、不提倍率、免疫高频流降级
        PlayerData perfectData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(perfectData, 1L, params));
        var firstPerfect = IaijutsuIroncladState.evaluateIncomingHit(
                perfectData, true, true, beamSource, 100L, false, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, firstPerfect.grade());
        assertFalse(firstPerfect.holdAutoGuard());
        assertEquals(params.guardPressureGain(), firstPerfect.newlyGainedStacks());
        assertTrue(perfectData.isHoldAutoGuardActive());
        assertTrue(perfectData.isInGuardStance());
        int stacksAfterFirst = perfectData.stacks(params.maxPressureStacks());

        for (int t = 0; t < 30; t++) {
            IaijutsuIroncladState.tick(perfectData, true, params);
        }
        assertEquals(params.counterLeftClickWindowTicks() - 30, perfectData.counterWindowTicksRemaining());
        assertTrue(perfectData.isHoldAutoGuardActive());
        // 即使处于同源高频持续流压制下，按住续挡仍保持完美格挡与投射物弹反
        assertTrue(IaijutsuIroncladState.willReflectIncomingProjectile(
                perfectData, true, true, beamSource, 130L, true, AutoGuardMode.NONE, params));
        var holdPerfect = IaijutsuIroncladState.evaluateIncomingHit(
                perfectData, true, true, beamSource, 130L, true, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, holdPerfect.grade());
        assertTrue(holdPerfect.holdAutoGuard());
        assertTrue(holdPerfect.followUpAutoParry());
        assertEquals(0, holdPerfect.newlyGainedStacks(), "Hold auto-guard must not grant extra +2 stacks");
        assertEquals(stacksAfterFirst, perfectData.stacks(params.maxPressureStacks()));
        assertEquals(0, holdPerfect.chainBonusCount(), "Hold auto-guard must not increment chain multiplier");
        assertEquals(0, perfectData.activeChainBonusCount());
        assertEquals(0.0D, holdPerfect.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(params.counterLeftClickWindowTicks(), perfectData.counterWindowTicksRemaining(),
                "Hold auto-guard must reset counter window ticks to full");

        // 反击时间自然耗尽后自动续挡同步终止（防止长时间按住右键无限无敌）
        for (int t = 0; t < params.counterLeftClickWindowTicks(); t++) {
            IaijutsuIroncladState.tick(perfectData, true, params);
        }
        assertEquals(Phase.IDLE, perfectData.phase());
        assertFalse(perfectData.guardInputHeld());
        assertFalse(perfectData.isHoldAutoGuardActive());
        assertFalse(perfectData.isInGuardStance());

        // 2. 精准格挡按住右键持续自动续挡：保持精准等级（80% 减伤、不弹反投射物、静音受击）、重置反击时间、不加剑势/倍率、免疫高频流降级
        PlayerData preciseData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(preciseData, 2L, params));
        for (int t = 0; t < params.perfectWindowTicks(); t++) {
            IaijutsuIroncladState.tick(preciseData, true, params);
        }
        var firstPrecise = IaijutsuIroncladState.evaluateIncomingHit(
                preciseData, true, true, beamSource, 200L, false, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.PRECISE_GUARD, firstPrecise.grade());
        assertTrue(preciseData.isHoldAutoGuardActive());
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(
                preciseData, true, true, beamSource, 201L, false, AutoGuardMode.NONE, params),
                "Precise hold auto-guard must never reflect projectiles even inside follow-up safety window");

        for (int t = 0; t < 25; t++) {
            IaijutsuIroncladState.tick(preciseData, true, params);
        }
        var holdPrecise = IaijutsuIroncladState.evaluateIncomingHit(
                preciseData, true, true, beamSource, 225L, true, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.PRECISE_GUARD, holdPrecise.grade());
        assertTrue(holdPrecise.holdAutoGuard());
        assertTrue(holdPrecise.followUpAutoParry());
        assertEquals(0, holdPrecise.newlyGainedStacks());
        assertEquals(0, holdPrecise.chainBonusCount());
        assertEquals(1.0D - params.preciseDamageReduction(), holdPrecise.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(params.counterLeftClickWindowTicks(), preciseData.counterWindowTicksRemaining());
        assertEquals(3, preciseData.hurtSoundMuteTicks());

        // 3. 松开右键退出持续续挡：保留剩余反击窗口、无空架冷却，之后再次按右键可正常叠续防倍率
        IaijutsuIroncladState.releaseGuard(preciseData, 3L, params);
        assertFalse(preciseData.guardInputHeld());
        assertFalse(preciseData.isHoldAutoGuardActive());
        assertFalse(preciseData.isInGuardStance());
        assertEquals(Phase.COUNTER_READY, preciseData.phase());
        assertEquals(params.counterLeftClickWindowTicks(), preciseData.counterWindowTicksRemaining());
        assertEquals(0, preciseData.guardCooldownTicks());

        assertTrue(IaijutsuIroncladState.tryStartGuard(preciseData, 4L, params));
        var chained = IaijutsuIroncladState.evaluateIncomingHit(
                preciseData, true, true, "mob:other", 260L, false, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.PERFECT_GUARD, chained.grade());
        assertEquals(1, chained.chainBonusCount(), "Releasing and re-guarding must still build chain multiplier");

        // 4. 按住续挡期间被背击：打破续挡与反击窗，承受 +50% 未格挡伤害并清空全部剑势（每层减免 5%）
        int stacksBeforeBackHit = preciseData.stacks(params.maxPressureStacks());
        var backHit = IaijutsuIroncladState.evaluateIncomingHit(
                preciseData, true, false, "mob:flanker", 270L, false, AutoGuardMode.NONE, true, params);
        assertEquals(GuardGrade.NONE, backHit.grade());
        assertEquals(stacksBeforeBackHit, backHit.clearedPressureStacks());
        assertEquals(0.0D, preciseData.pressure(), 1.0E-6D);
        assertEquals(IaijutsuIroncladState.computeUnguardedIncomingMultiplier(stacksBeforeBackHit, params),
                backHit.incomingDamageMultiplier(), 1.0E-6D);
        assertEquals(Phase.IDLE, preciseData.phase());
        assertFalse(preciseData.isInGuardStance());

        // 5. 按住续挡期间直接左键反击：立刻退出架势并发动反击 SA
        PlayerData counterData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(counterData, 5L, params));
        IaijutsuIroncladState.evaluateIncomingHit(
                counterData, true, true, "mob:a", 300L, false, AutoGuardMode.NONE, true, params);
        assertTrue(counterData.isHoldAutoGuardActive());
        IaijutsuSyncPacket encoded = IaijutsuSyncPacket.fromState(true, true, counterData, params);
        assertTrue(encoded.holdAutoGuard());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        IaijutsuSyncPacket.encode(encoded, buf);
        IaijutsuSyncPacket decoded = IaijutsuSyncPacket.decode(buf);
        assertTrue(decoded.holdAutoGuard());

        var counterOut = IaijutsuIroncladState.triggerLeftClickCounter(counterData, 6L, params);
        assertTrue(counterOut.triggered());
        assertFalse(counterData.guardInputHeld());
        assertFalse(counterData.isInGuardStance());

        // 6. 外部 AI（如女仆，allowHoldAutoGuard = false）：弹反成功后维持默认松手行为
        PlayerData maidData = new PlayerData();
        assertTrue(IaijutsuIroncladState.tryStartGuard(maidData, 7L, params));
        var maidParry = IaijutsuIroncladState.evaluateIncomingHit(
                maidData, true, true, "mob:a", 400L, false, AutoGuardMode.NONE, false, params);
        assertEquals(GuardGrade.PERFECT_GUARD, maidParry.grade());
        assertFalse(maidData.guardInputHeld());
        assertFalse(maidData.isHoldAutoGuardActive());
        assertFalse(maidData.isInGuardStance());
    }

    @Test
    void tieredGuardWindowsClearPressureMitigationConfigSyncAndTooltipsMatchSpec() {
        Params d = Params.defaults();

        // 1. 默认初始窗口：完美 0.30s (6t)、精准 0.30~0.55s (11t)；自然上限 3 层，额外上限 2 层（总上限 5 层）
        assertEquals(6, d.perfectWindowTicks());
        assertEquals(11, d.preciseWindowTicks());
        assertEquals(3, d.effectiveAutoPressureCap());
        assertEquals(2, d.effectiveExtraPressureCap());
        assertEquals(5, d.maxPressureStacks());
        assertEquals(1, d.guardPressureGain());
        assertEquals(2.00D, d.perfectDamageBonusPerStack(), 1.0E-6D);
        assertEquals(1.00D, d.preciseDamageBonusPerStack(), 1.0E-6D);
        assertEquals(1.50D, d.chainDamageBonusPerSuccess(), 1.0E-6D);
        assertEquals(0.10D, d.unguardedPressureDamageReductionPerStack(), 1.0E-6D);

        // 2. 分段延长公式：自然剑势每 1 层只加精准窗 +2t (0.10s)，额外剑势每 1 层加完美窗 +2t (0.10s，精准窗顺延不被挤占)
        assertEquals(6, d.computeEffectivePerfectWindowTicks(0));
        assertEquals(11, d.computeEffectivePreciseWindowTicks(0));
        // 自然 1 层：精准延至 13t (0.65s)
        assertEquals(6, d.computeEffectivePerfectWindowTicks(1));
        assertEquals(13, d.computeEffectivePreciseWindowTicks(1));
        // 自然满 3 层：完美仍为 6t (0.30s)，精准延长至 17t (0.85s)
        assertEquals(6, d.computeEffectivePerfectWindowTicks(3));
        assertEquals(17, d.computeEffectivePreciseWindowTicks(3));
        // 额外 1 层（总 4 层）：完美延长至 8t (0.40s)，精准顺延至 19t (0.95s)
        assertEquals(8, d.computeEffectivePerfectWindowTicks(4));
        assertEquals(19, d.computeEffectivePreciseWindowTicks(4));
        // 额外满 2 层（总 5 层）：完美延长至 10t (0.50s)，精准顺延至 21t (1.05s)
        assertEquals(10, d.computeEffectivePerfectWindowTicks(5));
        assertEquals(21, d.computeEffectivePreciseWindowTicks(5));

        // 3. 实战受击窗口边界校验（3 层自然满时第 6 tick 为精准而非完美，第 16 tick 仍为精准；5 层满势时第 9 tick 为完美，第 20 tick 为精准，第 21 tick 为普通）
        PlayerData p3 = new PlayerData();
        p3.pressure = 3.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(p3, 1L, d));
        for (int i = 0; i < 6; i++) IaijutsuIroncladState.tick(p3, true, d);
        var hitAt6 = IaijutsuIroncladState.evaluateIncomingHit(p3, true, true, "mob:1", 10L, false, d);
        assertEquals(GuardGrade.PRECISE_GUARD, hitAt6.grade());

        PlayerData p3Late = new PlayerData();
        p3Late.pressure = 3.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(p3Late, 2L, d));
        for (int i = 0; i < 16; i++) IaijutsuIroncladState.tick(p3Late, true, d);
        var hitAt16 = IaijutsuIroncladState.evaluateIncomingHit(p3Late, true, true, "mob:1", 20L, false, d);
        assertEquals(GuardGrade.PRECISE_GUARD, hitAt16.grade());

        PlayerData p5 = new PlayerData();
        p5.pressure = 5.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(p5, 3L, d));
        for (int i = 0; i < 9; i++) IaijutsuIroncladState.tick(p5, true, d);
        var hit5Perf = IaijutsuIroncladState.evaluateIncomingHit(p5, true, true, "mob:1", 30L, false, d);
        assertEquals(GuardGrade.PERFECT_GUARD, hit5Perf.grade());

        PlayerData p5Prec = new PlayerData();
        p5Prec.pressure = 5.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(p5Prec, 4L, d));
        for (int i = 0; i < 20; i++) IaijutsuIroncladState.tick(p5Prec, true, d);
        var hit5Prec = IaijutsuIroncladState.evaluateIncomingHit(p5Prec, true, true, "mob:1", 40L, false, d);
        assertEquals(GuardGrade.PRECISE_GUARD, hit5Prec.grade());

        PlayerData p5Norm = new PlayerData();
        p5Norm.pressure = 5.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(p5Norm, 5L, d));
        for (int i = 0; i < 21; i++) IaijutsuIroncladState.tick(p5Norm, true, d);
        var hit5Norm = IaijutsuIroncladState.evaluateIncomingHit(p5Norm, true, true, "mob:1", 50L, false, d);
        assertEquals(GuardGrade.NORMAL_GUARD, hit5Norm.grade());

        // 4. 持刀未格挡 / 架刀遭背袭：清空全部剑势并按层独立减伤（每层 10%）
        PlayerData unguarded0 = new PlayerData();
        var ug0 = IaijutsuIroncladState.evaluateIncomingHit(unguarded0, true, true, "mob:2", 60L, false, d);
        assertEquals(GuardGrade.NONE, ug0.grade());
        assertEquals(0, ug0.clearedPressureStacks());
        assertEquals(1.50D, ug0.incomingDamageMultiplier(), 1.0E-4D);

        PlayerData unguarded3 = new PlayerData();
        unguarded3.pressure = 3.4D;
        var ug3 = IaijutsuIroncladState.evaluateIncomingHit(unguarded3, true, true, "mob:2", 70L, false, d);
        assertEquals(3, ug3.clearedPressureStacks());
        assertEquals(0.0D, unguarded3.pressure(), 1.0E-6D);
        assertEquals(1.50D * 0.70D, ug3.incomingDamageMultiplier(), 1.0E-4D);

        PlayerData backHit5 = new PlayerData();
        backHit5.pressure = 5.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(backHit5, 6L, d));
        var bh5 = IaijutsuIroncladState.evaluateIncomingHit(backHit5, true, false, "mob:2", 80L, false, d);
        assertEquals(GuardGrade.NONE, bh5.grade());
        assertEquals(5, bh5.clearedPressureStacks());
        assertEquals(0.0D, backHit5.pressure(), 1.0E-6D);
        assertEquals(1.50D * 0.50D, bh5.incomingDamageMultiplier(), 1.0E-4D);

        // 5. CurioConfigSyncPacket 完整同步全部可配置窗口与清势减伤参数
        Params custom = new Params(
                d.pressurePerSecond(), d.guardPressureGain(), d.maxPressureStacks(), d.sheathedSpeedPerStack(),
                d.rankPointsPerSecond(), d.perfectGuardRankHoldTicks(), d.preciseGuardRankHoldTicks(),
                d.aggroRadius(), d.aggroIntervalTicks(), d.guardMoveSpeedMultiplier(), d.guardFacingAngleDegrees(),
                d.perfectWindowTicks(), d.preciseWindowTicks(), d.followUpSafetyTicks(),
                d.emptyReleaseCooldownTicks(), d.perfectParryStunTicks(), d.preciseParryStunTicks(),
                d.sameSourceParryMinIntervalTicks(), d.continuousStreamSuppressTicks(),
                d.preciseDamageReduction(), d.normalDamageReduction(), d.normalGuardMaxHits(),
                d.counterLeftClickWindowTicks(), d.perfectDamageBonusPerStack(), d.preciseDamageBonusPerStack(),
                d.perfectCounterSaSpeedBonus(), d.preciseCounterSaSpeedBonus(),
                d.chainDamageBonusPerSuccess(), d.maxChainBonusCount(), d.counterSaBuffTicks(),
                d.staggerDurationTicks(), d.staggerExtraDamage(), d.unguardedExtraDamage(),
                5, 3, 2, 1, 2, 0.08D);
        FriendlyByteBuf cfgBuf = new FriendlyByteBuf(Unpooled.buffer());
        CurioConfigSyncPacket.encode(new CurioConfigSyncPacket(custom, com.luckgoose.goosecurios.compat.playbook.PlaybookState.Params.defaults()), cfgBuf);
        CurioConfigSyncPacket cfgDecoded = CurioConfigSyncPacket.decode(cfgBuf);
        Params synced = cfgDecoded.iaijutsuParams();
        assertEquals(5, synced.autoPressureMaxStacks());
        assertEquals(3, synced.naturalPreciseWindowStepStacks());
        assertEquals(2, synced.naturalPreciseWindowBonusTicks());
        assertEquals(1, synced.extraPerfectWindowStepStacks());
        assertEquals(2, synced.extraPerfectWindowBonusTicks());
        assertEquals(0.08D, synced.unguardedPressureDamageReductionPerStack(), 1.0E-6D);

        // 6. 物品详情提示：展示额外上限、分段拓窗说明与清势减伤子行；配置关闭时优雅切换/隐藏
        List<Component> linesOn = new ArrayList<>();
        com.luckgoose.goosecurios.item.IaijutsuIroncladItem.addDetailedTooltip(linesOn, d);
        assertTrue(linesOn.stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail2".equals(tc.getKey())));
        assertTrue(linesOn.stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail2_sub".equals(tc.getKey())));

        Params bonusesOff = new Params(
                d.pressurePerSecond(), d.guardPressureGain(), d.maxPressureStacks(), d.sheathedSpeedPerStack(),
                d.rankPointsPerSecond(), d.perfectGuardRankHoldTicks(), d.preciseGuardRankHoldTicks(),
                d.aggroRadius(), d.aggroIntervalTicks(), d.guardMoveSpeedMultiplier(), d.guardFacingAngleDegrees(),
                d.perfectWindowTicks(), d.preciseWindowTicks(), d.followUpSafetyTicks(),
                d.emptyReleaseCooldownTicks(), d.perfectParryStunTicks(), d.preciseParryStunTicks(),
                d.sameSourceParryMinIntervalTicks(), d.continuousStreamSuppressTicks(),
                d.preciseDamageReduction(), d.normalDamageReduction(), d.normalGuardMaxHits(),
                d.counterLeftClickWindowTicks(), d.perfectDamageBonusPerStack(), d.preciseDamageBonusPerStack(),
                d.perfectCounterSaSpeedBonus(), d.preciseCounterSaSpeedBonus(),
                d.chainDamageBonusPerSuccess(), d.maxChainBonusCount(), d.counterSaBuffTicks(),
                d.staggerDurationTicks(), d.staggerExtraDamage(), d.unguardedExtraDamage(),
                6, 2, 0, 2, 0, 0.0D);
        List<Component> linesOff = new ArrayList<>();
        com.luckgoose.goosecurios.item.IaijutsuIroncladItem.addDetailedTooltip(linesOff, bonusesOff);
        assertFalse(linesOff.stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "tooltip.goose_curios.iaijutsu_ironclad.ability.1.detail2".equals(tc.getKey())));
        assertTrue(linesOff.stream().anyMatch(c -> c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                && "tooltip.goose_curios.iaijutsu_ironclad.ability.4.detail2_sub_clear_only".equals(tc.getKey())));

        // 7. 对外活体快照（供 TLM 女仆等外部 AI 使用）同样上报分段动态生效格挡窗口与自然上限
        assertEquals(5, IaijutsuLivingApi.StateSnapshot.INACTIVE.maxStacks());
        assertEquals(6, IaijutsuLivingApi.StateSnapshot.INACTIVE.perfectWindowTicks());
        assertEquals(11, IaijutsuLivingApi.StateSnapshot.INACTIVE.preciseWindowTicks());
        assertEquals(3, IaijutsuLivingApi.StateSnapshot.INACTIVE.autoPressureCap());
        IaijutsuPenetrationHandler.PenetrationPolicy defaultPolicy = IaijutsuPenetrationHandler.PenetrationPolicy.defaults();
        PlayerData maidData = new PlayerData();
        maidData.pressure = 0.0D;
        IaijutsuLivingApi.StateSnapshot snap0 = IaijutsuLivingApi.buildStateSnapshot(maidData, d, defaultPolicy);
        assertEquals(6, snap0.perfectWindowTicks());
        assertEquals(11, snap0.preciseWindowTicks());

        maidData.pressure = 3.0D;
        IaijutsuLivingApi.StateSnapshot snap3 = IaijutsuLivingApi.buildStateSnapshot(maidData, d, defaultPolicy);
        assertEquals(6, snap3.perfectWindowTicks());
        assertEquals(17, snap3.preciseWindowTicks());

        maidData.pressure = 5.0D;
        IaijutsuLivingApi.StateSnapshot snap5 = IaijutsuLivingApi.buildStateSnapshot(maidData, d, defaultPolicy);
        assertEquals(10, snap5.perfectWindowTicks());
        assertEquals(21, snap5.preciseWindowTicks());

        // 8. 投射物弹反预判同步遵循额外剑势延长后的完美格挡窗口
        PlayerData projData = new PlayerData();
        projData.pressure = 5.0D;
        assertTrue(IaijutsuIroncladState.tryStartGuard(projData, 50L, d));
        for (int t = 0; t < 9; t++) {
            IaijutsuIroncladState.tick(projData, true, true, d);
        }
        assertEquals(9, projData.guardElapsedTicks());
        assertTrue(IaijutsuIroncladState.willReflectIncomingProjectile(
                projData, true, true, "arrow", 509L, false, AutoGuardMode.NONE, d));
        projData.pressure = 3.0D;
        assertFalse(IaijutsuIroncladState.willReflectIncomingProjectile(
                projData, true, true, "arrow", 509L, false, AutoGuardMode.NONE, d));

        // 9. 完美格挡清除所有负面 Buff（仅移除 HARMFUL，保留增益与中性效果），默认配置开启
        assertTrue(Boolean.TRUE.equals(
                com.luckgoose.goosecurios.config.IaijutsuIroncladConfig.PERFECT_GUARD_CLEARS_HARMFUL_EFFECTS.getDefault()));
        List<net.minecraft.world.effect.MobEffectInstance> mixedEffects = List.of(
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 200, 1),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WITHER, 120, 0),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 100, 2),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS, 100, 0),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS, 80, 0),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 200, 1),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST, 200, 1),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, 100, 0),
                new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.BAD_OMEN, 600, 0)
        );
        List<net.minecraft.world.effect.MobEffect> toClear = IaijutsuEventHandler.collectHarmfulEffects(mixedEffects);
        assertEquals(5, toClear.size());
        assertTrue(toClear.contains(net.minecraft.world.effect.MobEffects.POISON));
        assertTrue(toClear.contains(net.minecraft.world.effect.MobEffects.WITHER));
        assertTrue(toClear.contains(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN));
        assertTrue(toClear.contains(net.minecraft.world.effect.MobEffects.WEAKNESS));
        assertTrue(toClear.contains(net.minecraft.world.effect.MobEffects.DARKNESS));
        assertFalse(toClear.contains(net.minecraft.world.effect.MobEffects.REGENERATION));
        assertFalse(toClear.contains(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST));
        assertFalse(toClear.contains(net.minecraft.world.effect.MobEffects.GLOWING));
        assertFalse(toClear.contains(net.minecraft.world.effect.MobEffects.BAD_OMEN));
    }

    @Test
    void slashBladeCritRandomBoundClampAndDamageSafetyPreventBoundMustBePositiveAndOverflow() throws Exception {
        // 1. 校验 EntityDrive 与 EntityAbstractSummonedSword Mixin 的暴击随机上界钳位：
        //    负数（如附属扣减导致）与 int 溢出（Mth.ceil(> 2^31) == Integer.MIN_VALUE -> -1073741822）均钳位至 1（nextInt(1) 恒为 0）
        Class<?> driveMixin = Class.forName("com.luckgoose.goosecurios.mixin.slashblade.SlashBladeDrivePenetrationMixin");
        Method driveClamp = driveMixin.getDeclaredMethod("goose_curios$clampDriveCriticalRandomBound", int.class);
        driveClamp.setAccessible(true);
        Object driveInstance = Mockito.mock(driveMixin, Mockito.CALLS_REAL_METHODS);
        assertEquals(1, driveClamp.invoke(driveInstance, 0));
        assertEquals(1, driveClamp.invoke(driveInstance, -1));
        assertEquals(1, driveClamp.invoke(driveInstance, -1073741822));
        assertEquals(1, driveClamp.invoke(driveInstance, Integer.MIN_VALUE));
        assertEquals(1, driveClamp.invoke(driveInstance, 1));
        assertEquals(52, driveClamp.invoke(driveInstance, 52));
        assertEquals(Integer.MAX_VALUE, driveClamp.invoke(driveInstance, Integer.MAX_VALUE));

        Class<?> swordMixin = Class.forName("com.luckgoose.goosecurios.mixin.slashblade.SlashBladeSummonedSwordPenetrationMixin");
        Method swordClamp = swordMixin.getDeclaredMethod("goose_curios$clampSummonedSwordCriticalRandomBound", int.class);
        swordClamp.setAccessible(true);
        Object swordInstance = Mockito.mock(swordMixin, Mockito.CALLS_REAL_METHODS);
        assertEquals(1, swordClamp.invoke(swordInstance, 0));
        assertEquals(1, swordClamp.invoke(swordInstance, -4));
        assertEquals(1, swordClamp.invoke(swordInstance, -1073741822));
        assertEquals(Integer.MAX_VALUE, swordClamp.invoke(swordInstance, Integer.MAX_VALUE));

        // 2. 校验 SlashBladeIaijutsuBridge 原生必暴安全门槛：正常正伤开启原生暴击，负伤/非有限/超 1e9 跳过原生 setIsCritical
        assertTrue(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(0.0D));
        assertTrue(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(1.5D));
        assertTrue(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(999_999_999.0D));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(-0.01D));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(-10.0D));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(Double.NaN));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(Double.POSITIVE_INFINITY));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(Double.NEGATIVE_INFINITY));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(SlashBladeIaijutsuBridge.MAX_SAFE_NATIVE_CRIT_DAMAGE));
        assertFalse(SlashBladeIaijutsuBridge.isSafeForNativeSummonedSwordCrit(3.0E9D));

        // 3. 校验 IaijutsuEventHandler.scaleDamageSafely：高倍率不溢出为 +Infinity，不放大负伤或 NaN
        assertEquals(25.0F, IaijutsuEventHandler.scaleDamageSafely(10.0F, 2.5D), 1.0E-4F);
        assertEquals(0.0F, IaijutsuEventHandler.scaleDamageSafely(10.0F, 0.0D), 1.0E-4F);
        assertEquals(Float.MAX_VALUE, IaijutsuEventHandler.scaleDamageSafely(Float.MAX_VALUE * 0.8F, 2.5D));
        assertEquals(-5.0F, IaijutsuEventHandler.scaleDamageSafely(-5.0F, 3.0D), 1.0E-4F);
        assertTrue(Float.isNaN(IaijutsuEventHandler.scaleDamageSafely(Float.NaN, 2.0D)));
        assertEquals(12.0F, IaijutsuEventHandler.scaleDamageSafely(12.0F, Double.NaN), 1.0E-4F);

        // 4. 校验 IaijutsuPenetrationHandler 拒绝 NaN/Infinity 防止异常血量污染
        LivingEntity dummyTarget = Mockito.mock(LivingEntity.class);
        DamageSource dummySource = Mockito.mock(DamageSource.class);
        Mockito.when(dummyTarget.isAlive()).thenReturn(true);
        Mockito.when(dummyTarget.getHealth()).thenReturn(100.0F);
        assertFalse(IaijutsuPenetrationHandler.applyResidualHealthDelta(dummyTarget, dummySource, 100.0F, Float.NaN, true, false));
        assertFalse(IaijutsuPenetrationHandler.applyResidualHealthDelta(dummyTarget, dummySource, 100.0F, Float.POSITIVE_INFINITY, true, false));
        assertFalse(IaijutsuPenetrationHandler.applyResidualHealthDelta(dummyTarget, dummySource, Float.NaN, 10.0F, true, false));
        Mockito.verify(dummyTarget, Mockito.never()).setHealth(Mockito.anyFloat());
    }
}
