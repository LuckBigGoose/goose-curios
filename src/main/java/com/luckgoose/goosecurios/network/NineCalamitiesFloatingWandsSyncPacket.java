package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 九魔·九厄：玩家背后悬浮副魔杖阵列、联合吟唱进度与齐射爆发特效同步包（S → C，面向追踪者与本人）。
 *
 * <p>协议 v31：布尔标志打包为 1 字节，支持 {@code wandsIncluded = false} 的轻量增量同步（法杖未变时免序列化 ItemStack+NBT）。
 */
public record NineCalamitiesFloatingWandsSyncPacket(
        UUID playerUuid,
        boolean active,
        List<FloatingWandEntry> wands,
        boolean chanting,
        boolean channeling,
        int chantTotalTicks,
        int chantElapsedTicks,
        boolean burstTriggered,
        int burstCount,
        boolean wandsIncluded
) {

    public static final int MAX_FLOATING_WANDS = 8;

    private static final int FLAG_ACTIVE = 1 << 0;
    private static final int FLAG_WANDS_INCLUDED = 1 << 1;
    private static final int FLAG_CHANTING = 1 << 2;
    private static final int FLAG_CHANNELING = 1 << 3;
    private static final int FLAG_BURST = 1 << 4;

    public NineCalamitiesFloatingWandsSyncPacket(
            UUID playerUuid,
            boolean active,
            List<FloatingWandEntry> wands,
            boolean chanting,
            boolean channeling,
            int chantTotalTicks,
            int chantElapsedTicks,
            boolean burstTriggered,
            int burstCount
    ) {
        this(playerUuid, active, wands, chanting, channeling, chantTotalTicks, chantElapsedTicks, burstTriggered, burstCount, true);
    }

    public record FloatingWandEntry(
            int hotbarSlot,
            ItemStack wandStack,
            int spellColorRgb
    ) {
    }

    public static void encode(NineCalamitiesFloatingWandsSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeUUID(msg.playerUuid);
        boolean includeWands = msg.wandsIncluded && msg.active;
        int flags = (msg.active ? FLAG_ACTIVE : 0)
                | (includeWands ? FLAG_WANDS_INCLUDED : 0)
                | (msg.chanting ? FLAG_CHANTING : 0)
                | (msg.channeling ? FLAG_CHANNELING : 0)
                | (msg.burstTriggered ? FLAG_BURST : 0);
        buf.writeByte(flags);
        if (includeWands) {
            List<FloatingWandEntry> list = msg.wands == null ? List.of() : msg.wands;
            int count = Math.min(MAX_FLOATING_WANDS, list.size());
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                FloatingWandEntry entry = list.get(i);
                buf.writeVarInt(entry.hotbarSlot());
                buf.writeItem(entry.wandStack() == null ? ItemStack.EMPTY : entry.wandStack());
                buf.writeInt(entry.spellColorRgb());
            }
        }
        if (msg.chanting) {
            buf.writeVarInt(Math.max(0, msg.chantTotalTicks));
            buf.writeVarInt(Math.max(0, msg.chantElapsedTicks));
        }
        if (msg.burstTriggered) {
            buf.writeVarInt(Math.max(0, msg.burstCount));
        }
    }

    public static NineCalamitiesFloatingWandsSyncPacket decode(FriendlyByteBuf buf) {
        UUID uuid = buf.readUUID();
        int flags = buf.readUnsignedByte();
        boolean active = (flags & FLAG_ACTIVE) != 0;
        boolean wandsIncluded = (flags & FLAG_WANDS_INCLUDED) != 0;
        boolean chanting = (flags & FLAG_CHANTING) != 0;
        boolean channeling = (flags & FLAG_CHANNELING) != 0;
        boolean burst = (flags & FLAG_BURST) != 0;
        List<FloatingWandEntry> entries;
        if (wandsIncluded) {
            int count = Math.max(0, Math.min(MAX_FLOATING_WANDS, buf.readVarInt()));
            entries = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int slot = buf.readVarInt();
                ItemStack stack = buf.readItem();
                int color = buf.readInt();
                entries.add(new FloatingWandEntry(slot, stack, color));
            }
        } else {
            entries = List.of();
        }
        int chantTotal = chanting ? Math.max(0, buf.readVarInt()) : 0;
        int chantElapsed = chanting ? Math.max(0, buf.readVarInt()) : 0;
        int burstCount = burst ? Math.max(0, buf.readVarInt()) : 0;
        return new NineCalamitiesFloatingWandsSyncPacket(
                uuid, active, entries, chanting, channeling, chantTotal, chantElapsed, burst, burstCount,
                !active || wandsIncluded
        );
    }

    public static void handle(NineCalamitiesFloatingWandsSyncPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientPacketHandlers.handleNineCalamitiesFloatingWands(msg)));
        ctx.setPacketHandled(true);
    }
}
