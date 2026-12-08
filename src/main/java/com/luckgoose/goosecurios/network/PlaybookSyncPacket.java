package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 倦怠剧场的千面戏谱状态同步数据包（S → C）
 */
public record PlaybookSyncPacket(
        boolean equipped,
        int tierOrdinal,
        int currentStyleOrdinal,
        int litCount,
        int packedLitStyles,
        int finaleRequiredStyles,
        int sameStyleActs,
        int graceActs,
        int patienceTicks,
        int maxPatienceTicks,
        int encoreTicks,
        int maxEncoreTicks,
        float currentMultiplier,
        int settingsMask,
        boolean quickSwapReady,
        int quickSwapTicks
) {

    public PlaybookSyncPacket(
            boolean equipped,
            int tierOrdinal,
            int currentStyleOrdinal,
            int litCount,
            int packedLitStyles,
            int finaleRequiredStyles,
            int sameStyleActs,
            int graceActs,
            int patienceTicks,
            int maxPatienceTicks,
            int encoreTicks,
            int maxEncoreTicks,
            float currentMultiplier
    ) {
        this(equipped, tierOrdinal, currentStyleOrdinal, litCount, packedLitStyles,
                finaleRequiredStyles, sameStyleActs, graceActs, patienceTicks, maxPatienceTicks,
                encoreTicks, maxEncoreTicks, currentMultiplier, PlaybookSettings.DEFAULT_MASK, false, 0);
    }

    public PlaybookSyncPacket(
            boolean equipped,
            int tierOrdinal,
            int currentStyleOrdinal,
            int litCount,
            int packedLitStyles,
            int finaleRequiredStyles,
            int sameStyleActs,
            int graceActs,
            int patienceTicks,
            int maxPatienceTicks,
            int encoreTicks,
            int maxEncoreTicks,
            float currentMultiplier,
            int settingsMask
    ) {
        this(equipped, tierOrdinal, currentStyleOrdinal, litCount, packedLitStyles,
                finaleRequiredStyles, sameStyleActs, graceActs, patienceTicks, maxPatienceTicks,
                encoreTicks, maxEncoreTicks, currentMultiplier, settingsMask, false, 0);
    }

    public static PlaybookSyncPacket empty() {
        return new PlaybookSyncPacket(false, 0, -1, 0, 0, 4, 0, 2, 0, 48, 0, 120, 1.0F,
                PlaybookSettings.DEFAULT_MASK, false, 0);
    }

    public static int packLitStyles(int litCount, java.util.function.IntUnaryOperator ordinalLookup) {
        int packed = 0;
        int n = Math.min(6, Math.max(0, litCount));
        for (int i = 0; i < n; i++) {
            int ord = ordinalLookup.applyAsInt(i);
            int nibble = (ord >= 0 && ord < 15) ? (ord + 1) : 0;
            packed |= (nibble & 0xF) << (i * 4);
        }
        return packed;
    }

    public static int unpackLitStyleOrdinal(int packedLitStyles, int index) {
        if (index < 0 || index >= 6) {
            return -1;
        }
        int nibble = (packedLitStyles >>> (index * 4)) & 0xF;
        return nibble == 0 ? -1 : (nibble - 1);
    }

    public static void encode(PlaybookSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.equipped);
        buf.writeVarInt(msg.tierOrdinal);
        buf.writeVarInt(msg.currentStyleOrdinal);
        buf.writeVarInt(msg.litCount);
        buf.writeInt(msg.packedLitStyles);
        buf.writeVarInt(msg.finaleRequiredStyles);
        buf.writeVarInt(msg.sameStyleActs);
        buf.writeVarInt(msg.graceActs);
        buf.writeVarInt(msg.patienceTicks);
        buf.writeVarInt(msg.maxPatienceTicks);
        buf.writeVarInt(msg.encoreTicks);
        buf.writeVarInt(msg.maxEncoreTicks);
        buf.writeFloat(msg.currentMultiplier);
        buf.writeVarInt(msg.settingsMask & PlaybookSettings.VALID_MASK);
        buf.writeBoolean(msg.quickSwapReady);
        buf.writeVarInt(Math.max(0, msg.quickSwapTicks));
    }

    public static PlaybookSyncPacket decode(FriendlyByteBuf buf) {
        return new PlaybookSyncPacket(
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readVarInt() & PlaybookSettings.VALID_MASK,
                buf.readBoolean(),
                Math.max(0, buf.readVarInt())
        );
    }

    public static void handle(PlaybookSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandlerInvoker.invoke(
                "handlePlaybookSync",
                new Class<?>[]{PlaybookSyncPacket.class},
                msg
        )));
        ctx.setPacketHandled(true);
    }
}
