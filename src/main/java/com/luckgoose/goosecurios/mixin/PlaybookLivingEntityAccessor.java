package com.luckgoose.goosecurios.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 暴露 {@link LivingEntity} 的攻击冷却计时器与物品使用剩余时长字段，供千面戏谱切招无前摇机制双端使用。
 */
@Mixin(LivingEntity.class)
public interface PlaybookLivingEntityAccessor {

    @Accessor("attackStrengthTicker")
    int goose_curios$getAttackStrengthTicker();

    @Accessor("attackStrengthTicker")
    void goose_curios$setAttackStrengthTicker(int value);

    @Accessor("useItemRemaining")
    int goose_curios$getUseItemRemaining();

    @Accessor("useItemRemaining")
    void goose_curios$setUseItemRemaining(int value);
}
