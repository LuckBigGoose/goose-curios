package com.luckgoose.goosecurios.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 统一的 {@link LivingEntity} 原版字段/方法访问器（合并原 3 份独立 Accessor Mixin）。
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

    @Accessor("lastHurt")
    float goose_curios$getLastHurt();

    @Accessor("lastHurt")
    void goose_curios$setLastHurt(float lastHurt);

    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> goose_curios$getDataHealthId() {
        throw new AssertionError("Mixin accessor not transformed");
    }

    @Invoker("actuallyHurt")
    void goose_curios$invokeActuallyHurt(DamageSource source, float amount);

    @Invoker("checkTotemDeathProtection")
    boolean goose_curios$invokeCheckTotemDeathProtection(DamageSource source);

    @Accessor("attackStrengthTicker")
    int goose_curios$getAttackStrengthTicker();

    @Accessor("attackStrengthTicker")
    void goose_curios$setAttackStrengthTicker(int value);

    @Accessor("useItemRemaining")
    int goose_curios$getUseItemRemaining();

    @Accessor("useItemRemaining")
    void goose_curios$setUseItemRemaining(int value);
}
