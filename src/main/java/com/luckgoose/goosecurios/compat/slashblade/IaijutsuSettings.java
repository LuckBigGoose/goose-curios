package com.luckgoose.goosecurios.compat.slashblade;

import com.luckgoose.goosecurios.util.BitmaskSettings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 寸鞘·明镜见切客户端演出设置（11-bit）。
 */
public final class IaijutsuSettings {
    public static final String ROOT = "IaijutsuSettings";
    public static final String PARRY_VFX_MASTER = "ParryVfxMaster";
    public static final String PERFECT_VFX = "PerfectVfx";
    public static final String PRECISE_VFX = "PreciseVfx";
    public static final String NORMAL_VFX = "NormalVfx";
    public static final String PERFECT_SOUND = "PerfectSound";
    public static final String PRECISE_SOUND = "PreciseSound";
    public static final String NORMAL_SOUND = "NormalSound";
    public static final String STACK_CHIME_SOUND = "StackChimeSound";
    public static final String HUD_DISPLAY = "HudDisplay";
    public static final String SIMPLIFY_ALL_VFX = "SimplifyAllVfx";
    public static final String TARGET_ECHO_VFX = "TargetEchoVfx";

    public static final List<String> ORDERED_KEYS = List.of(
            PARRY_VFX_MASTER, PERFECT_VFX, PRECISE_VFX, NORMAL_VFX,
            PERFECT_SOUND, PRECISE_SOUND, NORMAL_SOUND, STACK_CHIME_SOUND,
            HUD_DISPLAY, SIMPLIFY_ALL_VFX, TARGET_ECHO_VFX
    );

    public static final int BIT_PARRY_VFX_MASTER = 1 << 0;
    public static final int BIT_PERFECT_VFX = 1 << 1;
    public static final int BIT_PRECISE_VFX = 1 << 2;
    public static final int BIT_NORMAL_VFX = 1 << 3;
    public static final int BIT_PERFECT_SOUND = 1 << 4;
    public static final int BIT_PRECISE_SOUND = 1 << 5;
    public static final int BIT_NORMAL_SOUND = 1 << 6;
    public static final int BIT_STACK_CHIME_SOUND = 1 << 7;
    public static final int BIT_HUD_DISPLAY = 1 << 8;
    public static final int BIT_SIMPLIFY_ALL_VFX = 1 << 9;
    public static final int BIT_TARGET_ECHO_VFX = 1 << 10;

    public static final int VALID_MASK = (1 << ORDERED_KEYS.size()) - 1;
    public static final int DEFAULT_MASK = VALID_MASK & ~BIT_SIMPLIFY_ALL_VFX;

    public static final BitmaskSettings SCHEMA = new BitmaskSettings(ROOT, ORDERED_KEYS, DEFAULT_MASK);

    private IaijutsuSettings() {
    }

    public static int maskOf(ItemStack stack) { return SCHEMA.maskOf(stack); }
    public static int maskOf(CompoundTag tag) { return SCHEMA.maskOf(tag); }
    public static void applyMask(ItemStack stack, int mask) { SCHEMA.applyMask(stack, mask); }
    public static void writeDefaultsIfMissing(ItemStack stack) { SCHEMA.writeDefaultsIfMissing(stack); }
    public static CompoundTag copySettings(ItemStack stack) { return SCHEMA.copySettings(stack); }

    public static boolean isParryVfxMasterEnabled(int mask) { return (mask & BIT_PARRY_VFX_MASTER) != 0; }
    public static boolean isVfxEnabledForGrade(int mask, boolean perfect, boolean precise) {
        if (!isParryVfxMasterEnabled(mask)) return false;
        return perfect ? (mask & BIT_PERFECT_VFX) != 0
                : precise ? (mask & BIT_PRECISE_VFX) != 0
                : (mask & BIT_NORMAL_VFX) != 0;
    }
    public static boolean isSoundEnabledForGrade(int mask, boolean perfect, boolean precise) {
        return perfect ? (mask & BIT_PERFECT_SOUND) != 0
                : precise ? (mask & BIT_PRECISE_SOUND) != 0
                : (mask & BIT_NORMAL_SOUND) != 0;
    }
    public static boolean isPerfectSoundEnabled(int mask) { return (mask & BIT_PERFECT_SOUND) != 0; }
    public static boolean isNormalSoundEnabled(int mask) { return (mask & BIT_NORMAL_SOUND) != 0; }
    public static boolean isStackChimeSoundEnabled(int mask) { return (mask & BIT_STACK_CHIME_SOUND) != 0; }
    public static boolean isHudDisplayEnabled(int mask) { return (mask & BIT_HUD_DISPLAY) != 0; }
    public static boolean isSimplifyAllVfxEnabled(int mask) { return (mask & BIT_SIMPLIFY_ALL_VFX) != 0; }
    public static boolean isTargetEchoVfxEnabled(int mask) {
        return isParryVfxMasterEnabled(mask) && (mask & BIT_TARGET_ECHO_VFX) != 0;
    }
}
