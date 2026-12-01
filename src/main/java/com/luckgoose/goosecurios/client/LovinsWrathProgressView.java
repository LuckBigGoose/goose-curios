package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** Per-screen data; partial snapshots are never displayed as complete records. */
public final class LovinsWrathProgressView {
    public enum Result { IGNORED, WAITING, UPDATED, RESYNC, UNAVAILABLE }

    private final UUID viewId;
    private CompoundTag progress = new CompoundTag();
    private CompoundTag pending;
    private long version = -1;
    private long pendingVersion;
    private long pendingBase;
    private boolean pendingFull;
    private String pendingRevision;
    private int nextPart;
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
    public boolean ready() { return version >= 0 && !unavailable; }
    public boolean unavailable() { return unavailable; }
    public int wrath() { return wrath; }
    public int completed() { return completed; }

    public Result accept(LovinsWrathProgressPacket message) {
        if (!viewId.equals(message.viewId())) {
            return Result.IGNORED;
        }
        if (message.version() < 0) {
            unavailable = true;
            pending = null;
            return Result.UNAVAILABLE;
        }
        if (message.version() < version) {
            return Result.IGNORED;
        }
        if (message.part() == 0) {
            if (!message.full() && (!ready() || message.baseVersion() != version
                    || !message.configRevision().equals(configRevision))) {
                pending = null;
                return Result.RESYNC;
            }
            pending = message.full() ? new CompoundTag() : progress.copy();
            pendingVersion = message.version();
            pendingBase = message.baseVersion();
            pendingFull = message.full();
            pendingRevision = message.configRevision();
            nextPart = 0;
        }
        if (pending == null || nextPart != message.part() || pendingVersion != message.version()
                || pendingBase != message.baseVersion() || pendingFull != message.full()
                || !pendingRevision.equals(message.configRevision())) {
            pending = null;
            return Result.RESYNC;
        }
        for (String key : message.progress().getAllKeys()) {
            // Replace whole target state, rather than recursively merging old claimed thresholds.
            pending.put(key, message.progress().getCompound(key).copy());
        }
        nextPart++;
        if (!message.last()) {
            return Result.WAITING;
        }
        progress = pending;
        pending = null;
        version = message.version();
        configRevision = message.configRevision();
        wrath = message.wrath();
        completed = message.completed();
        unavailable = false;
        return Result.UPDATED;
    }
}
