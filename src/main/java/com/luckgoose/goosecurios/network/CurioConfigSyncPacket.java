package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/**
 * 服务端配置同步包（S → C），确保联机客户端悬浮提示及客户端判定与服务端 TOML 一致。
 */
public record CurioConfigSyncPacket(
        IaijutsuIroncladState.Params iaijutsuParams,
        PlaybookState.Params playbookParams,
        NineCalamitiesConfig.Params nineCalamitiesParams,
        BondWillConfig.Params bondWillParams,
        CyberPsychosisConfig.Params cyberPsychosisParams
) {
    /** 记录每个玩家最近一次下发配置同步包的服务端 tick，避免登录/切维时多处理器同刻重复发送。 */
    private static final ConcurrentMap<UUID, Integer> LAST_SYNC_TICK = new ConcurrentHashMap<>();

    public CurioConfigSyncPacket(IaijutsuIroncladState.Params iaijutsuParams, PlaybookState.Params playbookParams) {
        this(iaijutsuParams, playbookParams, NineCalamitiesConfig.Params.defaults(),
                BondWillConfig.Params.defaults(), CyberPsychosisConfig.Params.defaults());
    }

    public CurioConfigSyncPacket(
            IaijutsuIroncladState.Params iaijutsuParams,
            PlaybookState.Params playbookParams,
            NineCalamitiesConfig.Params nineCalamitiesParams) {
        this(iaijutsuParams, playbookParams, nineCalamitiesParams,
                BondWillConfig.Params.defaults(), CyberPsychosisConfig.Params.defaults());
    }

    public static CurioConfigSyncPacket fromServerConfig() {
        return new CurioConfigSyncPacket(
                IaijutsuIroncladState.Params.fromConfig(),
                PlaybookState.Params.fromConfig(CombatStyleAvailability.activeCount()),
                NineCalamitiesConfig.Params.fromConfig(),
                BondWillConfig.Params.fromConfig(),
                CyberPsychosisConfig.Params.fromConfig()
        );
    }

    public static void sendTo(ServerPlayer player) {
        sendTo(player, false);
    }

    public static void sendTo(ServerPlayer player, boolean force) {
        if (!ModNetwork.isRealClientPlayer(player)) {
            return;
        }
        int tick = player.server != null ? player.server.getTickCount() : -1;
        if (!force && tick >= 0) {
            Integer last = LAST_SYNC_TICK.put(player.getUUID(), tick);
            if (last != null && last == tick) {
                return;
            }
        } else if (tick >= 0) {
            LAST_SYNC_TICK.put(player.getUUID(), tick);
        }
        ModNetwork.sendToPlayer(player, fromServerConfig());
    }

    public static void clearSyncCache(UUID uuid) {
        LAST_SYNC_TICK.remove(uuid);
    }

    public static void clearAllSyncCache() {
        LAST_SYNC_TICK.clear();
    }

    public static void encode(CurioConfigSyncPacket packet, FriendlyByteBuf buf) {
        IaijutsuIroncladState.Params ip = packet.iaijutsuParams != null
                ? packet.iaijutsuParams : IaijutsuIroncladState.Params.defaults();
        buf.writeDouble(ip.pressurePerSecond());
        buf.writeVarInt(ip.guardPressureGain());
        buf.writeVarInt(ip.maxPressureStacks());
        buf.writeDouble(ip.sheathedSpeedPerStack());
        buf.writeVarInt(ip.rankPointsPerSecond());
        buf.writeVarInt(ip.perfectGuardRankHoldTicks());
        buf.writeVarInt(ip.preciseGuardRankHoldTicks());
        buf.writeDouble(ip.aggroRadius());
        buf.writeVarInt(ip.aggroIntervalTicks());
        buf.writeDouble(ip.guardMoveSpeedMultiplier());
        buf.writeDouble(ip.guardFacingAngleDegrees());
        buf.writeVarInt(ip.perfectWindowTicks());
        buf.writeVarInt(ip.preciseWindowTicks());
        buf.writeVarInt(ip.followUpSafetyTicks());
        buf.writeVarInt(ip.emptyReleaseCooldownTicks());
        buf.writeVarInt(ip.perfectParryStunTicks());
        buf.writeVarInt(ip.preciseParryStunTicks());
        buf.writeVarInt(ip.sameSourceParryMinIntervalTicks());
        buf.writeVarInt(ip.continuousStreamSuppressTicks());
        buf.writeDouble(ip.preciseDamageReduction());
        buf.writeDouble(ip.normalDamageReduction());
        buf.writeVarInt(ip.normalGuardMaxHits());
        buf.writeVarInt(ip.counterLeftClickWindowTicks());
        buf.writeDouble(ip.perfectDamageBonusPerStack());
        buf.writeDouble(ip.preciseDamageBonusPerStack());
        buf.writeDouble(ip.perfectCounterSaSpeedBonus());
        buf.writeDouble(ip.preciseCounterSaSpeedBonus());
        buf.writeDouble(ip.chainDamageBonusPerSuccess());
        buf.writeVarInt(ip.maxChainBonusCount());
        buf.writeVarInt(ip.counterSaBuffTicks());
        buf.writeVarInt(ip.staggerDurationTicks());
        buf.writeDouble(ip.staggerExtraDamage());
        buf.writeDouble(ip.unguardedExtraDamage());
        buf.writeVarInt(ip.autoPressureMaxStacks());
        buf.writeVarInt(ip.naturalPreciseWindowStepStacks());
        buf.writeVarInt(ip.naturalPreciseWindowBonusTicks());
        buf.writeVarInt(ip.extraPerfectWindowStepStacks());
        buf.writeVarInt(ip.extraPerfectWindowBonusTicks());
        buf.writeDouble(ip.unguardedPressureDamageReductionPerStack());

        PlaybookState.Params pp = packet.playbookParams != null
                ? packet.playbookParams : PlaybookState.Params.defaults();
        buf.writeVarInt(pp.actWindowTicks());
        buf.writeVarInt(pp.minSwitchTicks());
        buf.writeVarInt(pp.graceSameStyleActs());
        buf.writeVarInt(pp.decayIdleTicks());
        buf.writeVarInt(pp.decayStepTicks());
        buf.writeVarInt(pp.finaleRequiredStyles());
        buf.writeVarInt(pp.encoreDurationTicks());
        buf.writeDouble(pp.tierBBonus());
        buf.writeDouble(pp.tierABonus());
        buf.writeDouble(pp.tierSBonus());
        buf.writeDouble(pp.tierSsBonus());
        buf.writeDouble(pp.tierSssBonus());
        buf.writeDouble(pp.fatiguePenaltyPerAct());
        buf.writeDouble(pp.minFatigueMultiplier());
        buf.writeDouble(pp.variationSpeedSBonus());
        buf.writeDouble(pp.variationSpeedSsBonus());
        buf.writeVarInt(pp.variationSpeedTicks());
        buf.writeDouble(pp.variationSsMissingHealRatio());
        buf.writeVarInt(pp.peakDamageMemoryTicks());
        buf.writeDouble(pp.peakSampleOverkillCapRatio());
        buf.writeDouble(pp.echoTargetMaxHpCapRatio());
        buf.writeDouble(pp.echoFloorB());
        buf.writeDouble(pp.echoFloorA());
        buf.writeDouble(pp.echoFloorS());
        buf.writeDouble(pp.echoFloorSs());
        buf.writeDouble(pp.finaleBurstRatio());
        buf.writeVarInt(pp.finaleCooldownTicks());
        buf.writeDouble(pp.finaleManaRestoreRatio());
        buf.writeVarInt(pp.finaleSoulRestoreAmount());
        buf.writeDouble(pp.minMeleeAttackStrength());
        buf.writeDouble(pp.minArrowSpeed());
        buf.writeBoolean(pp.quickSwapNoWindupEnabled());
        buf.writeVarInt(pp.quickSwapMinTier().ordinal());
        buf.writeVarInt(pp.quickSwapWindowTicks());

        NineCalamitiesConfig.Params np = packet.nineCalamitiesParams != null
                ? packet.nineCalamitiesParams : NineCalamitiesConfig.Params.defaults();
        buf.writeVarInt(np.maxWands());
        buf.writeDouble(np.firstWandBonusPercent());
        buf.writeDouble(np.bonusDecayPerWandPercent());
        buf.writeDouble(np.minWandBonusPercent());
        buf.writeDouble(np.castBonusPerLayerPercent());
        buf.writeVarInt(np.castBonusDurationTicks());
        buf.writeDouble(np.primaryDamageMultiplier());
        buf.writeDouble(np.secondaryDamageMultiplier());
        buf.writeDouble(np.secondarySoulCostMultiplier());
        List<String> blacklist = new ArrayList<>(np.focusBlacklist());
        int blCount = Math.min(256, blacklist.size());
        buf.writeVarInt(blCount);
        for (int i = 0; i < blCount; i++) {
            buf.writeUtf(blacklist.get(i), 128);
        }

        BondWillConfig.Params bp = packet.bondWillParams != null
                ? packet.bondWillParams : BondWillConfig.Params.defaults();
        buf.writeDouble(bp.bonusPerSecond());
        buf.writeDouble(bp.maxBonus());
        buf.writeVarInt(bp.outOfCombatTicks());
        buf.writeDouble(bp.aimingProgressThreshold());
        buf.writeDouble(bp.cooldownDamageReduction());
        buf.writeDouble(bp.timeStopRadius());
        buf.writeVarInt(bp.timeStopDuration());

        CyberPsychosisConfig.Params cp = packet.cyberPsychosisParams != null
                ? packet.cyberPsychosisParams : CyberPsychosisConfig.Params.defaults();
        buf.writeDouble(cp.initialChance());
        buf.writeDouble(cp.chanceIncrement());
        buf.writeDouble(cp.maxChance());
        buf.writeDouble(cp.luckPerPenaltyStep());
        buf.writeDouble(cp.initialChanceReductionPerStep());
        buf.writeVarInt(cp.resetAfterTicks());
    }

    public static CurioConfigSyncPacket decode(FriendlyByteBuf buf) {
        IaijutsuIroncladState.Params ip = new IaijutsuIroncladState.Params(
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble()
        );
        PlaybookState.Params pp = new PlaybookState.Params(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readBoolean(),
                decodePlaybookTier(buf.readVarInt()),
                buf.readVarInt()
        );
        int maxWands = buf.readVarInt();
        double firstWandBonus = buf.readDouble();
        double bonusDecay = buf.readDouble();
        double minWandBonus = buf.readDouble();
        double castBonusPerLayer = buf.readDouble();
        int castBonusDuration = buf.readVarInt();
        double primaryDmgMult = buf.readDouble();
        double secondaryDmgMult = buf.readDouble();
        double secondarySoulMult = buf.readDouble();
        int blCount = Math.max(0, Math.min(256, buf.readVarInt()));
        List<String> blacklist = new ArrayList<>(blCount);
        for (int i = 0; i < blCount; i++) {
            blacklist.add(buf.readUtf(128));
        }
        NineCalamitiesConfig.Params np = new NineCalamitiesConfig.Params(
                maxWands,
                firstWandBonus,
                bonusDecay,
                minWandBonus,
                castBonusPerLayer,
                castBonusDuration,
                primaryDmgMult,
                secondaryDmgMult,
                secondarySoulMult,
                NineCalamitiesConfig.Params.normalizeBlacklist(blacklist)
        );
        BondWillConfig.Params bp = new BondWillConfig.Params(
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt()
        );
        CyberPsychosisConfig.Params cp = new CyberPsychosisConfig.Params(
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt()
        );
        return new CurioConfigSyncPacket(ip, pp, np, bp, cp);
    }

    private static PlaybookState.Tier decodePlaybookTier(int ordinal) {
        PlaybookState.Tier[] values = PlaybookState.Tier.VALUES;
        if (ordinal < 0 || ordinal >= values.length) {
            return PlaybookState.Tier.A;
        }
        return values[ordinal];
    }

    public static void handle(CurioConfigSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCurioConfigSync(packet)));
        ctx.setPacketHandled(true);
    }
}
