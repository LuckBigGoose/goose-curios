package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;

public final class LovinsWrathClientState {
    private record Snapshot(boolean ready, int wrath, int completed) {
        private static final Snapshot EMPTY = new Snapshot(false, 0, 0);
    }

    private static volatile Snapshot state = Snapshot.EMPTY;

    private LovinsWrathClientState() {
    }

    public static void update(int newWrath, int newCompleted) {
        state = new Snapshot(true, Math.max(0, newWrath), Math.max(0, newCompleted));
    }

    public static int wrath() {
        Snapshot current = state;
        return current.ready() ? current.wrath() : LovinsWrathConfig.initialWrath();
    }

    public static int completed() {
        return state.completed();
    }

    public static void clear() {
        state = Snapshot.EMPTY;
    }
}
