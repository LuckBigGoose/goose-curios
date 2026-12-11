package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.init.ModEffects;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** 客户端主线程邦德隐匿渲染集合（零锁零克隆）。 */
public final class BondWillCloakRenderState {
    public static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");

    private static final IntOpenHashSet SYNCED_CLOAKED_ENTITIES = new IntOpenHashSet();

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
        if (!SYNCED_CLOAKED_ENTITIES.isEmpty()) {
            SYNCED_CLOAKED_ENTITIES.remove(entityId);
        }
    }

    public static void clear() {
        SYNCED_CLOAKED_ENTITIES.clear();
    }

    public static boolean shouldCloak(LivingEntity entity) {
        if (entity == null) return false;
        if (!SYNCED_CLOAKED_ENTITIES.isEmpty() && SYNCED_CLOAKED_ENTITIES.contains(entity.getId())) {
            return true;
        }
        if (!(entity instanceof Player)) return false;
        return !entity.getActiveEffectsMap().isEmpty()
                && entity.hasEffect(ModEffects.BOND_VANISHING.get());
    }

    public static float handAlpha() { return 0.22F; }
    public static float red() { return 0.55F; }
    public static float green() { return 0.78F; }
    public static float blue() { return 0.95F; }
    public static ResourceLocation cloakTexture() { return WHITE_TEXTURE; }
    public static int light() { return LightTexture.pack(8, 8); }
}
