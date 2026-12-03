package com.luckgoose.goosecurios.compat.malum;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * 灵灾（Malum）软依赖隔离门面：未安装 Malum 时全部安全降级为空操作，绝不触发类加载异常。
 */
public final class MalumCompat {

    private static final String MOD_ID = "malum";

    private MalumCompat() {
    }

    public static boolean isLoaded() {
        ModList list = ModList.get();
        return list != null && list.isLoaded(MOD_ID);
    }

    public static void registerIfLoaded() {
        if (isLoaded()) {
            MalumUndertakerBridge.init();
        }
    }

    public static boolean isHoldingScythe(LivingEntity entity) {
        return isLoaded() && MalumUndertakerBridge.isHoldingMalumScythe(entity);
    }

    public static boolean canScytheSweep(LivingEntity entity) {
        return isLoaded() && MalumUndertakerBridge.canScytheSweep(entity);
    }

    public static boolean isScytheDamage(DamageSource source, LivingEntity attacker) {
        return isLoaded() && MalumUndertakerBridge.isScytheAttack(source, attacker);
    }

    public static void spawnExtractedSpirits(ServerLevel level,
                                             ServerPlayer owner,
                                             LivingEntity target,
                                             int count,
                                             UndertakerState.Instance state,
                                             UndertakerState.Params params) {
        if (isLoaded()) {
            MalumUndertakerBridge.spawnBattlefieldSpirits(level, owner, target, target.position(), count, state, params);
        }
    }

    public static int detonateNearbySpirits(ServerLevel level,
                                            ServerPlayer owner,
                                            Vec3 originPos,
                                            @Nullable LivingEntity primaryHitTarget,
                                            UndertakerState.Params params) {
        if (!isLoaded()) {
            return 0;
        }
        return MalumUndertakerBridge.detonateNearbySpirits(level, owner, originPos, primaryHitTarget, params);
    }

    public static void tickServerLevel(ServerLevel level, UndertakerState.Params params) {
        if (isLoaded()) {
            MalumUndertakerBridge.tickServerLevel(level, params);
        }
    }

    public static void clearPlayerSpirits(Player player) {
        if (isLoaded()) {
            MalumUndertakerBridge.clearPlayerSpirits(player);
        }
    }

    public static void activateClientNativeAttract(Level clientLevel, int spiritEntityId, int ownerEntityId) {
        if (isLoaded()) {
            MalumUndertakerBridge.activateClientNativeAttract(clientLevel, spiritEntityId, ownerEntityId);
        }
    }
}
