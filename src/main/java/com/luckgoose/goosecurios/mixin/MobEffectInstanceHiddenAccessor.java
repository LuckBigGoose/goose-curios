package com.luckgoose.goosecurios.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取原版 {@link MobEffectInstance#hiddenEffect} 链表节点：
 * 当 Boss 拥有常驻星灵之力（如 2e9 tick）且在战斗中触发更高阶短时抗性（如复仇暴君 226 级 / 60t）时，
 * 原版会自动把底层的常驻星灵之力压入 {@code hiddenEffect} 保存；读取该字段即可精准剥离临时战斗抗性并保留主线防跳级门槛。
 */
@Mixin(MobEffectInstance.class)
public interface MobEffectInstanceHiddenAccessor {

    @Accessor("hiddenEffect")
    @Nullable
    MobEffectInstance goose_curios$getHiddenEffect();
}
