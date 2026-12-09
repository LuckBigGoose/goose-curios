package com.luckgoose.goosecurios.util;

import com.luckgoose.goosecurios.mixin.EntityPersistentDataAccessor;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

/**
 * 零分配探查实体已存在的 {@code persistentData}（不触发 Forge 惰性 {@code new CompoundTag()} 分配）。
 * <ul>
 *   <li>正式游戏运行态：经由 {@link EntityPersistentDataAccessor} 直接字段读取（1 条指令，零分配）。</li>
 *   <li>单元测试 Mockito Mock：通过 {@link ClassValue} 一次性缓存判定，安全回退至 {@link Entity#getPersistentData()}。</li>
 *   <li>无 Mixin 的真实实体实例（如微基准）：通过 {@code invokeExact} {@link MethodHandle} 直接读取底层字段。</li>
 * </ul>
 */
public final class EntityPersistentDataPeek {

    @Nullable
    private static final MethodHandle RAW_FIELD_GETTER = resolveRawGetter();
    private static final ClassValue<Boolean> IS_MOCK_CLASS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            String name = type.getName();
            return name.contains("MockitoMock") || name.contains("$ByteBuddy$");
        }
    };

    private EntityPersistentDataPeek() {
    }

    @Nullable
    private static MethodHandle resolveRawGetter() {
        try {
            Field f = Entity.class.getDeclaredField("persistentData");
            f.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(f)
                    .asType(MethodType.methodType(CompoundTag.class, Entity.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    public static CompoundTag peek(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof EntityPersistentDataAccessor accessor) {
            return accessor.goose_curios$getExistingPersistentData();
        }
        if (IS_MOCK_CLASS.get(entity.getClass())) {
            return entity.getPersistentData();
        }
        if (RAW_FIELD_GETTER != null) {
            try {
                return (CompoundTag) RAW_FIELD_GETTER.invokeExact(entity);
            } catch (Throwable ignored) {
            }
        }
        return entity.getPersistentData();
    }
}
