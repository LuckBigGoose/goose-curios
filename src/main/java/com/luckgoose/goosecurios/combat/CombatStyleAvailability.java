package com.luckgoose.goosecurios.combat;

import net.minecraftforge.fml.ModList;

public final class CombatStyleAvailability {

    private static volatile int cachedMask = -1;

    private CombatStyleAvailability() {
    }

    public static int activeMask() {
        int mask = cachedMask;
        if (mask >= 0) {
            return mask;
        }
        synchronized (CombatStyleAvailability.class) {
            if (cachedMask < 0) {
                cachedMask = detectActiveMask();
            }
            return cachedMask;
        }
    }

    public static int activeCount() {
        return Integer.bitCount(activeMask());
    }

    public static boolean isActive(int mask, CombatStyle style) {
        return (mask & (1 << style.ordinal())) != 0;
    }

    private static int detectActiveMask() {
        int mask = bit(CombatStyle.VANILLA_MELEE) | bit(CombatStyle.VANILLA_ARROW);
        ModList mods = ModList.get();
        if (mods.isLoaded("tacz")) {
            mask |= bit(CombatStyle.TACZ);
        }
        if (mods.isLoaded("irons_spellbooks")) {
            mask |= bit(CombatStyle.IRONS_SPELLS);
        }
        if (mods.isLoaded("goety")) {
            mask |= bit(CombatStyle.GOETY_FOCUS);
        }
        if (mods.isLoaded("slashblade")) {
            mask |= bit(CombatStyle.SLASHBLADE);
        }
        return mask;
    }

    private static int bit(CombatStyle style) {
        return 1 << style.ordinal();
    }
}
