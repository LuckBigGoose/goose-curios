package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 倦怠剧场的千面戏谱：玩家佩戴面具状态与变身/变脸特效广播包（S → C，面向追踪者与本人）。
 */
public record PlaybookMaskSyncPacket(
        UUID playerUuid,
        boolean equipped,
        int styleOrdinal,
        int previousStyleOrdinal,
        Action action,
        int settingsMask
) {

    public PlaybookMaskSyncPacket(
            UUID playerUuid,
            boolean equipped,
            int styleOrdinal,
            int previousStyleOrdinal,
            Action action
    ) {
        this(playerUuid, equipped, styleOrdinal, previousStyleOrdinal, action, PlaybookSettings.DEFAULT_MASK);
    }

    public enum Action {
        /** 静默同步（登录、切维度、重生、进入视距追踪、设置实时同步） */
        SYNC,
        /** 刚佩戴千面戏谱：触发完整变身与戴面具动画特效 */
        EQUIP,
        /** 刚卸下千面戏谱：触发卸面残影与撕裂离场特效 */
        UNEQUIP,
        /** 切换或激活对应战斗流派：触发戏剧变脸与残影闪烁特效 */
        FACE_CHANGE;
        static final Action[] VALUES = values();
    }

    public static void encode(PlaybookMaskSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.playerUuid);
        buf.writeBoolean(msg.equipped);
        buf.writeVarInt(msg.styleOrdinal);
        buf.writeVarInt(msg.previousStyleOrdinal);
        buf.writeByte(msg.action.ordinal());
        buf.writeVarInt(msg.settingsMask & PlaybookSettings.VALID_MASK);
    }

    public static PlaybookMaskSyncPacket decode(FriendlyByteBuf buf) {
        UUID uuid = buf.readUUID();
        boolean equipped = buf.readBoolean();
        int styleOrd = buf.readVarInt();
        int prevStyleOrd = buf.readVarInt();
        int actionOrd = Math.max(0, Math.min(Action.VALUES.length - 1, buf.readUnsignedByte()));
        int mask = buf.readVarInt() & PlaybookSettings.VALID_MASK;
        return new PlaybookMaskSyncPacket(uuid, equipped, styleOrd, prevStyleOrd, Action.VALUES[actionOrd], mask);
    }

    public static void handle(PlaybookMaskSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlers.handlePlaybookMaskSync(msg)));
        ctx.setPacketHandled(true);
    }
}
