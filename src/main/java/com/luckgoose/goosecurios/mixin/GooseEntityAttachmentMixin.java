package com.luckgoose.goosecurios.mixin;

import com.luckgoose.goosecurios.util.GooseEntityExt;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * 通用实体侵入式热状态字段 Mixin：为高频战斗与法术追踪提供 O(1) L1 字段访问，零额外装箱与全局 Map 竞争。
 */
@Mixin(Entity.class)
public abstract class GooseEntityAttachmentMixin implements GooseEntityExt {

    @Unique
    @Nullable
    private Object goose_curios$secondaryEntityTag;

    @Unique
    @Nullable
    private Object goose_curios$victimIFrameState;

    @Unique
    @Nullable
    private Object goose_curios$counterSaMeta;

    @Unique
    @Nullable
    private Object goose_curios$entityOriginSpell;

    @Override
    @Nullable
    public Object goose_curios$getSecondaryEntityTag() {
        return this.goose_curios$secondaryEntityTag;
    }

    @Override
    public void goose_curios$setSecondaryEntityTag(@Nullable Object tag) {
        this.goose_curios$secondaryEntityTag = tag;
    }

    @Override
    @Nullable
    public Object goose_curios$getVictimIFrameState() {
        return this.goose_curios$victimIFrameState;
    }

    @Override
    public void goose_curios$setVictimIFrameState(@Nullable Object state) {
        this.goose_curios$victimIFrameState = state;
    }

    @Override
    @Nullable
    public Object goose_curios$getCounterSaMeta() {
        return this.goose_curios$counterSaMeta;
    }

    @Override
    public void goose_curios$setCounterSaMeta(@Nullable Object meta) {
        this.goose_curios$counterSaMeta = meta;
    }

    @Override
    @Nullable
    public Object goose_curios$getEntityOriginSpell() {
        return this.goose_curios$entityOriginSpell;
    }

    @Override
    public void goose_curios$setEntityOriginSpell(@Nullable Object originSpell) {
        this.goose_curios$entityOriginSpell = originSpell;
    }
}
