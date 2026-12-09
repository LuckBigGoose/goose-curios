package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.init.ModEffects;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public final class BondWillCloakRenderState {
    public static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    /** 服务端广播给追踪者的隐匿实体 ID 集合（原生 int 集合，消除每实体每帧 Integer 装箱）。 */
    private static final IntOpenHashSet SYNCED_CLOAKED_ENTITIES = new IntOpenHashSet();
    private static volatile boolean hasSyncedCloaked;

    private BondWillCloakRenderState() {
    }

    public static synchronized void setSyncedCloak(int entityId, boolean cloaked) {
        if (cloaked) {
            SYNCED_CLOAKED_ENTITIES.add(entityId);
        } else {
            SYNCED_CLOAKED_ENTITIES.remove(entityId);
        }
        hasSyncedCloaked = !SYNCED_CLOAKED_ENTITIES.isEmpty();
    }

    public static synchronized void removeEntity(int entityId) {
        if (!SYNCED_CLOAKED_ENTITIES.isEmpty()) {
            SYNCED_CLOAKED_ENTITIES.remove(entityId);
            hasSyncedCloaked = !SYNCED_CLOAKED_ENTITIES.isEmpty();
        }
    }

    public static synchronized void clear() {
        SYNCED_CLOAKED_ENTITIES.clear();
        hasSyncedCloaked = false;
    }

    public static boolean shouldCloak(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (hasSyncedCloaked) {
            synchronized (BondWillCloakRenderState.class) {
                if (SYNCED_CLOAKED_ENTITIES.contains(entity.getId())) {
                    return true;
                }
            }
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
