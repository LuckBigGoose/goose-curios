package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.combat.CombatStyleAvailability;
import com.luckgoose.goosecurios.compat.playbook.PlaybookState;
import com.luckgoose.goosecurios.compat.slashblade.IaijutsuIroncladState;
import com.luckgoose.goosecurios.config.BondWillConfig;
import com.luckgoose.goosecurios.config.CyberPsychosisConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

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
    public CurioConfigSyncPacket {
        if (iaijutsuParams == null) iaijutsuParams = IaijutsuIroncladState.Params.defaults();
        if (playbookParams == null) playbookParams = PlaybookState.Params.defaults();
        if (nineCalamitiesParams == null) nineCalamitiesParams = NineCalamitiesConfig.Params.defaults();
        if (bondWillParams == null) bondWillParams = BondWillConfig.Params.defaults();
        if (cyberPsychosisParams == null) cyberPsychosisParams = CyberPsychosisConfig.Params.defaults();
    }

    public CurioConfigSyncPacket(IaijutsuIroncladState.Params iaijutsuParams, PlaybookState.Params playbookParams) {
        this(iaijutsuParams, playbookParams, null, null, null);
    }

    public CurioConfigSyncPacket(IaijutsuIroncladState.Params iaijutsuParams, PlaybookState.Params playbookParams,
                                 NineCalamitiesConfig.Params nineCalamitiesParams) {
        this(iaijutsuParams, playbookParams, nineCalamitiesParams, null, null);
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
        if (ModNetwork.isRealClientPlayer(player)) {
            ModNetwork.sendToPlayer(player, fromServerConfig());
        }
    }

    public static void encode(CurioConfigSyncPacket packet, FriendlyByteBuf buf) {
        RecordCodec.encode(packet, buf);
    }

    public static CurioConfigSyncPacket decode(FriendlyByteBuf buf) {
        return RecordCodec.decode(CurioConfigSyncPacket.class, buf);
    }
}
