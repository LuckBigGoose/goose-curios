package com.luckgoose.goosecurios.compat.receiver;

import com.luckgoose.goosecurios.init.ModItems;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

/**
 * 枪巫的机匣轻量静态桥接钩子（供服务端/客户端与诡厄 Mixin 安全无反射访问，严禁引入纯客户端类）
 */
public final class ReceiverHooks {

    private static final ThreadLocal<LivingEntity> OVERRIDE_SPELL_TARGET = new ThreadLocal<>();
    private static final ThreadLocal<BlockHitResult> OVERRIDE_BLOCK_HIT = new ThreadLocal<>();

    @Nullable
    private static volatile UUID clientBeamChannelPlayerUuid;
    private static volatile int clientTracerRgb = -1;

    private ReceiverHooks() {
    }

    public static boolean isReceiverEquipped(LivingEntity entity) {
        if (entity == null || !ModItems.GUN_WITCHS_RECEIVER.isPresent()) {
            return false;
        }
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .map(handler -> !handler.findCurios(ModItems.GUN_WITCHS_RECEIVER.get()).isEmpty())
                .orElse(false);
    }

    public static void pushSpellOverrides(@Nullable LivingEntity target, @Nullable BlockHitResult blockHit) {
        if (target != null) {
            OVERRIDE_SPELL_TARGET.set(target);
        } else {
            OVERRIDE_SPELL_TARGET.remove();
        }
        if (blockHit != null) {
            OVERRIDE_BLOCK_HIT.set(blockHit);
        } else {
            OVERRIDE_BLOCK_HIT.remove();
        }
    }

    public static void clearSpellOverrides() {
        OVERRIDE_SPELL_TARGET.remove();
        OVERRIDE_BLOCK_HIT.remove();
    }

    @Nullable
    public static LivingEntity peekSpellTargetOverride() {
        LivingEntity t = OVERRIDE_SPELL_TARGET.get();
        return (t != null && t.isAlive()) ? t : null;
    }

    @Nullable
    public static BlockHitResult peekSpellBlockHitOverride() {
        return OVERRIDE_BLOCK_HIT.get();
    }

    public static void setClientBeamChannelPlayer(@Nullable UUID playerUuid) {
        clientBeamChannelPlayerUuid = playerUuid;
    }

    public static void setClientTracerRgb(int rgb) {
        clientTracerRgb = rgb;
    }

    public static int getClientTracerRgb() {
        return clientTracerRgb;
    }

    /**
     * 供 GoetyMobUtilMixin#isSpellCasting 调用：使玩家真身发射的腐化光束/灾厄死亡激光在枪火维持期内不断裂！
     */
    public static boolean isGunBeamChanneling(@Nullable LivingEntity caster) {
        if (caster == null || !caster.isAlive()) {
            return false;
        }
        if (caster.level().isClientSide()) {
            UUID cid = clientBeamChannelPlayerUuid;
            return cid != null && cid.equals(caster.getUUID());
        }
        GunWitchsReceiverState.PlayerInstance st = GunWitchsReceiverState.getIfPresent(caster.getUUID());
        return st != null && st.isGunBeamChannelActive();
    }
}
