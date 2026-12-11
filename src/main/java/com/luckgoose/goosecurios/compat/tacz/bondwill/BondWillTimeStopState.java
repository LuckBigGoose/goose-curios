package com.luckgoose.goosecurios.compat.tacz.bondwill;

import com.luckgoose.goosecurios.config.BondWillConfig;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.util.Mth;

import java.util.UUID;

/** 邦德的意志服务端主线程时停剩余时长表（原始 int 零装箱）。 */
public final class BondWillTimeStopState {
    private static final Object2IntOpenHashMap<UUID> REMAINING_TICKS = new Object2IntOpenHashMap<>();

    static {
        REMAINING_TICKS.defaultReturnValue(0);
    }

    private BondWillTimeStopState() {
    }

    public static boolean isTimeStopActive(UUID uuid) {
        return !REMAINING_TICKS.isEmpty() && REMAINING_TICKS.containsKey(uuid);
    }

    public static boolean hasAnyTimeStopActive() {
        return !REMAINING_TICKS.isEmpty();
    }

    public static boolean start(UUID uuid) {
        if (REMAINING_TICKS.containsKey(uuid)) {
            return false;
        }
        REMAINING_TICKS.put(uuid, BondWillConfig.Params.fromConfig().timeStopDuration());
        return true;
    }

    public static boolean tick(UUID uuid) {
        int ticks = REMAINING_TICKS.getInt(uuid);
        if (ticks <= 0) return false;
        if (ticks <= 1) {
            REMAINING_TICKS.removeInt(uuid);
            return true;
        }
        REMAINING_TICKS.put(uuid, ticks - 1);
        return false;
    }

    public static void clear(UUID uuid) { REMAINING_TICKS.removeInt(uuid); }
    public static void clearAll() { REMAINING_TICKS.clear(); }
    public static int getRemainingTicks(UUID uuid) { return REMAINING_TICKS.getInt(uuid); }

    public static float getCountdownProgress(UUID uuid) {
        int duration = BondWillConfig.Params.fromConfig().timeStopDuration();
        return duration <= 0 ? 0.0F : Mth.clamp(getRemainingTicks(uuid) / (float) duration, 0.0F, 1.0F);
    }
}
