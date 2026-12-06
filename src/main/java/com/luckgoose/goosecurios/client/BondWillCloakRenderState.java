package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.init.ModEffects;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BondWillCloakRenderState {
    public static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    /** 服务端广播给追踪者的隐匿实体 ID 集合（多人模式下其他玩家收不到自定义药水效果同步）。 */
    private static final Set<Integer> SYNCED_CLOAKED_ENTITIES = ConcurrentHashMap.newKeySet();

    private BondWillCloakRenderState() {
    }

    public static void setSyncedCloak(int entityId, boolean cloaked) {
        if (cloaked) {
            SYNCED_CLOAKED_ENTITIES.add(entityId);
        } else {
            SYNCED_CLOAKED_ENTITIES.remove(entityId);
        }
    }

    public static void removeEntity(int entityId) {
        SYNCED_CLOAKED_ENTITIES.remove(entityId);
    }

    public static void clear() {
        SYNCED_CLOAKED_ENTITIES.clear();
    }

    public static boolean shouldCloak(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return SYNCED_CLOAKED_ENTITIES.contains(entity.getId())
                || entity.hasEffect(ModEffects.BOND_VANISHING.get());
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
