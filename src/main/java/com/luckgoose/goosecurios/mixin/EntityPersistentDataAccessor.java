package com.luckgoose.goosecurios.mixin;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 零分配只读访问 Forge 追加在 {@link Entity} 上的 {@code persistentData} 字段，
 * 避免对无自定义数据的普通实体调用 {@link Entity#getPersistentData()} 触发惰性 {@link CompoundTag} 分配与永久膨胀。
 */
@Mixin(Entity.class)
public interface EntityPersistentDataAccessor {

    @Accessor(value = "persistentData", remap = false)
    @Nullable
    CompoundTag goose_curios$getExistingPersistentData();
}
