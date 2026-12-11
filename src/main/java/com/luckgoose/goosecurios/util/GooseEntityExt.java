package com.luckgoose.goosecurios.util;

import org.jetbrains.annotations.Nullable;

/**
 * 服务端/双端通用实体侵入式热状态扩展接口（由 {@code GooseEntityAttachmentMixin} 实现在 {@code Entity} 上）：
 * 将高频战斗/法术实体元数据从全局 {@code ConcurrentHashMap<UUID/Integer, ...>} 迁移为实体对象字段直读（~0.5ns），
 * 消除 UUID/Integer 装箱与哈希查表，并在实体销毁时随 GC 自动回收零泄漏。
 *
 * <p>在无 Mixin 注入的纯单元测试 Mock 实体上会自动回退到外置缓存表，保持 100% 兼容。
 */
public interface GooseEntityExt {
    @Nullable
    Object goose_curios$getSecondaryEntityTag();

    void goose_curios$setSecondaryEntityTag(@Nullable Object tag);

    @Nullable
    Object goose_curios$getVictimIFrameState();

    void goose_curios$setVictimIFrameState(@Nullable Object state);

    @Nullable
    Object goose_curios$getCounterSaMeta();

    void goose_curios$setCounterSaMeta(@Nullable Object meta);

    @Nullable
    Object goose_curios$getEntityOriginSpell();

    void goose_curios$setEntityOriginSpell(@Nullable Object originSpell);
}
