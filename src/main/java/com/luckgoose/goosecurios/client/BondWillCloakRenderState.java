package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.init.ModEffects;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public final class BondWillCloakRenderState {
    public static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    /** 服务端广播给追踪者的隐匿实体 ID 集合（写时复制快照，渲染线程 100% 无锁读取，消除每实体每帧装箱与类锁竞争）。 */
    private static final IntOpenHashSet SYNCED_CLOAKED_ENTITIES = new IntOpenHashSet();
    private static volatile IntOpenHashSet syncedSnapshot = new IntOpenHashSet(0);
    private static volatile boolean hasSyncedCloaked;

    private BondWillCloakRenderState() {
    }

    public static synchronized void setSyncedCloak(int entityId, boolean cloaked) {
        boolean changed = cloaked
                ? SYNCED_CLOAKED_ENTITIES.add(entityId)
                : SYNCED_CLOAKED_ENTITIES.remove(entityId);
        if (changed) {
            syncedSnapshot = SYNCED_CLOAKED_ENTITIES.isEmpty()
                    ? new IntOpenHashSet(0)
                    : SYNCED_CLOAKED_ENTITIES.clone();
            hasSyncedCloaked = !SYNCED_CLOAKED_ENTITIES.isEmpty();
        }
    }

    public static void removeEntity(int entityId) {
        if (!hasSyncedCloaked) {
            return;
        }
        synchronized (BondWillCloakRenderState.class) {
            if (SYNCED_CLOAKED_ENTITIES.remove(entityId)) {
                syncedSnapshot = SYNCED_CLOAKED_ENTITIES.isEmpty()
                        ? new IntOpenHashSet(0)
                        : SYNCED_CLOAKED_ENTITIES.clone();
                hasSyncedCloaked = !SYNCED_CLOAKED_ENTITIES.isEmpty();
            }
        }
    }

    public static synchronized void clear() {
        if (!SYNCED_CLOAKED_ENTITIES.isEmpty() || hasSyncedCloaked) {
            SYNCED_CLOAKED_ENTITIES.clear();
            syncedSnapshot = new IntOpenHashSet(0);
            hasSyncedCloaked = false;
        }
    }

    public static boolean shouldCloak(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (hasSyncedCloaked && syncedSnapshot.contains(entity.getId())) {
            return true;
        }
        // 原版不会把非玩家实体的药水效果同步到客户端，仅玩家自身可能携带本地 BOND_VANISHING 效果；
        // 对占渲染量 99%+ 的非玩家生物零查表直接短路。
        if (!(entity instanceof net.minecraft.world.entity.player.Player)) {
            return false;
        }
        return !entity.getActiveEffectsMap().isEmpty()
                && entity.hasEffect(ModEffects.BOND_VANISHING.get());
    }

    public static float handAlpha() {
        return 0.22F;
    }

    public static float red() {
        return 0.55F;
    }

    public static float green() {
        return 0.78F;
    }

    public static float blue() {
        return 0.95F;
    }

    public static ResourceLocation cloakTexture() {
        return WHITE_TEXTURE;
    }

    public static int light() {
        return LightTexture.pack(8, 8);
    }
}
