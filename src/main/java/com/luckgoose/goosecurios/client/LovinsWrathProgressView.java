package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** 客户端当前界面的罪业怒火进度快照状态。 */
public final class LovinsWrathProgressView {
    public enum Result { IGNORED, UPDATED, UNAVAILABLE }

    private final UUID viewId;
    private CompoundTag progress = new CompoundTag();
    private long version = -1L;
    private String configRevision = "";
    private int wrath;
    private int completed;
    private boolean unavailable;

    public LovinsWrathProgressView(UUID viewId) {
        this.viewId = viewId;
    }

    public UUID viewId() { return viewId; }
    public CompoundTag progress() { return progress; }
    public String configRevision() { return configRevision; }
    public boolean ready() { return version >= 0L && !unavailable; }
    public boolean unavailable() { return unavailable; }
    public int wrath() { return wrath; }
    public int completed() { return completed; }

    public Result accept(LovinsWrathProgressPacket message) {
        if (!viewId.equals(message.viewId())) {
            return Result.IGNORED;
        }
        if (message.version() < 0L) {
            unavailable = true;
            return Result.UNAVAILABLE;
        }
        if (message.version() < version) {
            return Result.IGNORED;
        }
        progress = message.progress().copy();
        version = message.version();
        configRevision = message.configRevision();
        wrath = message.wrath();
        completed = message.completed();
        unavailable = false;
        return Result.UPDATED;
    }
}
