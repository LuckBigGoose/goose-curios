package com.luckgoose.goosecurios.network;

import com.luckgoose.goosecurios.client.ClientPacketHandlers;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 邦德的意志射击冲击特效触发数据包
 * 
 * <p>服务端→客户端：通知客户端播放射击冲击特效
 * 
 * <p>触发时机：
 * <ul>
 *   <li>TACZ枪械命中实体时</li>
 *   <li>邦德的意志饰品激活状态</li>
 *   <li>客户端特效配置已启用</li>
 * </ul>
 * 
 * <p>特效内容：
 * <ul>
 *   <li>视觉：后处理着色器扭曲 + 3D冲击波圆环</li>
 *   <li>音效：爆裂音效（BOND_WILL_BOOM）</li>
 * </ul>
 * 
 * @author luckgoose
 */
public class BondWillImpactPacket {
    /** 被命中的实体ID（-1表示本地玩家） */
    private final int entityId;

    /** 开火者实体ID（-1表示本地触发或旧协议兼容） */
    private final int shooterEntityId;
    
    /** 蓄力进度（0.0-1.0，影响特效强度） */
    private final float progress;

    public BondWillImpactPacket(int entityId, float progress) {
        this(entityId, -1, progress);
    }

    public BondWillImpactPacket(int entityId, int shooterEntityId, float progress) {
        this.entityId = entityId;
        this.shooterEntityId = shooterEntityId;
        this.progress = progress;
    }

    public int getEntityId() {
        return entityId;
    }

    public int getShooterEntityId() {
        return shooterEntityId;
    }

    public float getProgress() {
        return progress;
    }

    public static void encode(BondWillImpactPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId + 1);
        buf.writeVarInt(msg.shooterEntityId + 1);
        buf.writeFloat(msg.progress);
    }

    public static BondWillImpactPacket decode(FriendlyByteBuf buf) {
        return new BondWillImpactPacket(buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readFloat());
    }

    public static void handle(BondWillImpactPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(
                Dist.CLIENT,
                () -> () -> ClientPacketHandlers.handleBondWillImpact(msg.entityId, msg.shooterEntityId, msg.progress)
        ));
        ctx.get().setPacketHandled(true);
    }
}
