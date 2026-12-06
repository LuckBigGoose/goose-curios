package com.luckgoose.goosecurios.mixin;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 寸鞘·明镜见切反击 SA 受控穿透所需的原版 {@link LivingEntity} 底层访问器。
 */
@Mixin(LivingEntity.class)
public interface LivingEntityPenetrationAccessor {

    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> goose_curios$getDataHealthId() {
        throw new AssertionError("Mixin accessor not transformed");
    }

    @Invoker("actuallyHurt")
    void goose_curios$invokeActuallyHurt(DamageSource source, float amount);

    @Invoker("checkTotemDeathProtection")
    boolean goose_curios$invokeCheckTotemDeathProtection(DamageSource source);
}
