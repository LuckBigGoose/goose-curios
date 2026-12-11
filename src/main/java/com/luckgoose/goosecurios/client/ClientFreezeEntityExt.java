package com.luckgoose.goosecurios.client;

import org.jetbrains.annotations.Nullable;

/**
 * 客户端实体冻结侵入式鸭子接口（由 {@code BondWillEntityClientFreezeMixin} 实现在 {@code Entity} 上）：
 * 将时停期间每实体每帧 3–6 次 {@code ConcurrentHashMap<UUID, FrozenSnapshot>} 查找收敛为单次 L1 字段读（~0.5ns），
 * 并在同帧内实现阴影/主通道锁态去重。
 */
public interface ClientFreezeEntityExt {
    @Nullable
    Object goose_curios$getFreezeSnapshot();

    void goose_curios$setFreezeSnapshot(@Nullable Object snapshot);

    long goose_curios$getFreezeLockFrame();

    void goose_curios$setFreezeLockFrame(long frameToken);
}
