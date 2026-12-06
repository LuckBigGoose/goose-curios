package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

/**
 * 寸鞘·明镜见切与倦怠剧场的千面戏谱服务端配置同步包（S → C），确保联机客户端悬浮提示与服务端 TOML 一致。
 */
public record CurioConfigSyncPacket(
        IaijutsuIroncladState.Params iaijutsuParams,
        PlaybookState.Params playbookParams,
        NineCalamitiesConfig.Params nineCalamitiesParams
) {

    public CurioConfigSyncPacket(IaijutsuIroncladState.Params iaijutsuParams, PlaybookState.Params playbookParams) {
        this(iaijutsuParams, playbookParams, NineCalamitiesConfig.Params.defaults());
    }

    public static CurioConfigSyncPacket fromServerConfig() {
        return new CurioConfigSyncPacket(
                IaijutsuIroncladState.Params.fromConfig(),
                PlaybookState.Params.fromConfig(CombatStyleAvailability.activeCount()),
                NineCalamitiesConfig.Params.fromConfig()
        );
    }

    public static void sendTo(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), fromServerConfig());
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

        NineCalamitiesConfig.Params np = packet.nineCalamitiesParams != null
                ? packet.nineCalamitiesParams : NineCalamitiesConfig.Params.defaults();
        buf.writeVarInt(np.maxWands());
        buf.writeDouble(np.firstWandBonusPercent());
        buf.writeDouble(np.bonusDecayPerWandPercent());
        buf.writeDouble(np.minWandBonusPercent());
        buf.writeDouble(np.castBonusPerWandPercent());
        buf.writeVarInt(np.castBonusDurationTicks());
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
                buf.readDouble()
        );
        NineCalamitiesConfig.Params np = new NineCalamitiesConfig.Params(
                buf.readVarInt(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readDouble(),
                buf.readVarInt()
        );
        return new CurioConfigSyncPacket(ip, pp, np);
    }

    public static void handle(CurioConfigSyncPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleCurioConfigSync(packet)));
        ctx.setPacketHandled(true);
    }
}
