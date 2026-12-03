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
        ModList mods = ModList.get();
        if (mods == null) {
            return CombatStyle.VALUES.length;
        }
        return Integer.bitCount(activeMask());
    }

    public static boolean isActive(int mask, CombatStyle style) {
        return (mask & style.bit()) != 0;
    }

    public static int resolveEffectiveFinaleTarget(int configuredTarget, int availableStyles) {
        int safeAvailable = Math.max(2, availableStyles);
        int clampedConfig = Math.max(2, Math.min(CombatStyle.VALUES.length, configuredTarget));
        return Math.min(clampedConfig, safeAvailable);
    }

    private static int detectActiveMask() {
        int mask = CombatStyle.VANILLA_MELEE.bit() | CombatStyle.VANILLA_ARROW.bit();
        ModList mods = ModList.get();
        if (mods == null) {
            for (CombatStyle style : CombatStyle.VALUES) {
                mask |= style.bit();
            }
            return mask;
        }
        if (mods.isLoaded("tacz")) {
            mask |= CombatStyle.TACZ.bit();
        }
        if (mods.isLoaded("irons_spellbooks")) {
            mask |= CombatStyle.IRONS_SPELLS.bit();
        }
        if (mods.isLoaded("goety") || mods.isLoaded("eidolon") || mods.isLoaded("wizards_reborn")) {
            mask |= CombatStyle.GOETY_FOCUS.bit();
        }
        if (mods.isLoaded("slashblade")) {
            mask |= CombatStyle.SLASHBLADE.bit();
        }
        return mask;
    }
}
