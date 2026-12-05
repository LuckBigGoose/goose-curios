package com.luckgoose.goosecurios.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取原版 {@link LivingEntity#lastHurt}，确保寸鞘·明镜见切的无敌帧伤害门槛与原版受击判定严格同步。
 */
@Mixin(LivingEntity.class)
public interface LivingEntityLastHurtAccessor {

    @Accessor("lastHurt")
    float goose_curios$getLastHurt();

    @Accessor("lastHurt")
    void goose_curios$setLastHurt(float lastHurt);
}
