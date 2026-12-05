package com.luckgoose.goosecurios.compat.slashblade;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 寸鞘·明镜见切饰品客户端演出设置管理器（持久化在 ItemStack NBT 中，并可压缩为 11-bit 位掩码同步）。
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
            PARRY_VFX_MASTER,
            PERFECT_VFX,
            PRECISE_VFX,
            NORMAL_VFX,
            PERFECT_SOUND,
            PRECISE_SOUND,
            NORMAL_SOUND,
            STACK_CHIME_SOUND,
            HUD_DISPLAY,
            SIMPLIFY_ALL_VFX,
            TARGET_ECHO_VFX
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

    private IaijutsuSettings() {
    }

    public static boolean isParryVfxMasterEnabled(ItemStack stack) {
        return getBoolean(stack, PARRY_VFX_MASTER);
    }

    public static boolean isPerfectVfxEnabled(ItemStack stack) {
        return getBoolean(stack, PERFECT_VFX);
    }

    public static boolean isPreciseVfxEnabled(ItemStack stack) {
        return getBoolean(stack, PRECISE_VFX);
    }

    public static boolean isNormalVfxEnabled(ItemStack stack) {
        return getBoolean(stack, NORMAL_VFX);
    }

    public static boolean isPerfectSoundEnabled(ItemStack stack) {
        return getBoolean(stack, PERFECT_SOUND);
    }

    public static boolean isPreciseSoundEnabled(ItemStack stack) {
        return getBoolean(stack, PRECISE_SOUND);
    }

    public static boolean isNormalSoundEnabled(ItemStack stack) {
        return getBoolean(stack, NORMAL_SOUND);
    }

    public static boolean isStackChimeSoundEnabled(ItemStack stack) {
        return getBoolean(stack, STACK_CHIME_SOUND);
    }

    public static boolean isHudDisplayEnabled(ItemStack stack) {
        return getBoolean(stack, HUD_DISPLAY);
    }

    public static boolean isSimplifyAllVfxEnabled(ItemStack stack) {
        return getBoolean(stack, SIMPLIFY_ALL_VFX);
    }

    public static boolean isTargetEchoVfxEnabled(ItemStack stack) {
        return getBoolean(stack, TARGET_ECHO_VFX);
    }

    public static void setParryVfxMasterEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, PARRY_VFX_MASTER, enabled);
    }

    public static void setPerfectVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, PERFECT_VFX, enabled);
    }

    public static void setPreciseVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, PRECISE_VFX, enabled);
    }

    public static void setNormalVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, NORMAL_VFX, enabled);
    }

    public static void setPerfectSoundEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, PERFECT_SOUND, enabled);
    }

    public static void setPreciseSoundEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, PRECISE_SOUND, enabled);
    }

    public static void setNormalSoundEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, NORMAL_SOUND, enabled);
    }

    public static void setStackChimeSoundEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, STACK_CHIME_SOUND, enabled);
    }

    public static void setHudDisplayEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, HUD_DISPLAY, enabled);
    }

    public static void setSimplifyAllVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, SIMPLIFY_ALL_VFX, enabled);
    }

    public static void setTargetEchoVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, TARGET_ECHO_VFX, enabled);
    }

    public static void writeDefaultsIfMissing(ItemStack stack) {
        CompoundTag settings = getOrCreateSettings(stack);
        for (String key : ORDERED_KEYS) {
            if (!settings.contains(key)) {
                settings.putBoolean(key, defaultValueForKey(key));
            }
        }
    }

    public static CompoundTag copySettings(ItemStack stack) {
        writeDefaultsIfMissing(stack);
        return getOrCreateSettings(stack).copy();
    }

    public static int maskOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return DEFAULT_MASK;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(ROOT, CompoundTag.TAG_COMPOUND)) {
            return DEFAULT_MASK;
        }
        return maskOf(tag.getCompound(ROOT));
    }

    public static int maskOf(CompoundTag settings) {
        if (settings == null) {
            return DEFAULT_MASK;
        }
        CompoundTag source = settings.contains(ROOT, CompoundTag.TAG_COMPOUND)
                ? settings.getCompound(ROOT)
                : settings;
        int mask = 0;
        for (int i = 0; i < ORDERED_KEYS.size(); i++) {
            String key = ORDERED_KEYS.get(i);
            boolean enabled = source.contains(key) ? source.getBoolean(key) : defaultValueForKey(key);
            if (enabled) {
                mask |= (1 << i);
            }
        }
        return mask;
    }

    public static void applyMask(ItemStack stack, int mask) {
        int clamped = mask & VALID_MASK;
        CompoundTag target = getOrCreateSettings(stack);
        for (int i = 0; i < ORDERED_KEYS.size(); i++) {
            target.putBoolean(ORDERED_KEYS.get(i), (clamped & (1 << i)) != 0);
        }
    }

    public static boolean isParryVfxMasterEnabled(int mask) {
        return (mask & BIT_PARRY_VFX_MASTER) != 0;
    }

    public static boolean isVfxEnabledForGrade(int mask, boolean perfect, boolean precise) {
        if (!isParryVfxMasterEnabled(mask)) {
            return false;
        }
        if (perfect) {
            return (mask & BIT_PERFECT_VFX) != 0;
        }
        if (precise) {
            return (mask & BIT_PRECISE_VFX) != 0;
        }
        return (mask & BIT_NORMAL_VFX) != 0;
    }

    public static boolean isSoundEnabledForGrade(int mask, boolean perfect, boolean precise) {
        if (perfect) {
            return (mask & BIT_PERFECT_SOUND) != 0;
        }
        if (precise) {
            return (mask & BIT_PRECISE_SOUND) != 0;
        }
        return (mask & BIT_NORMAL_SOUND) != 0;
    }

    public static boolean isPerfectSoundEnabled(int mask) {
        return (mask & BIT_PERFECT_SOUND) != 0;
    }

    public static boolean isNormalSoundEnabled(int mask) {
        return (mask & BIT_NORMAL_SOUND) != 0;
    }

    public static boolean isStackChimeSoundEnabled(int mask) {
        return (mask & BIT_STACK_CHIME_SOUND) != 0;
    }

    public static boolean isHudDisplayEnabled(int mask) {
        return (mask & BIT_HUD_DISPLAY) != 0;
    }

    public static boolean isSimplifyAllVfxEnabled(int mask) {
        return (mask & BIT_SIMPLIFY_ALL_VFX) != 0;
    }

    public static boolean isTargetEchoVfxEnabled(int mask) {
        return isParryVfxMasterEnabled(mask) && (mask & BIT_TARGET_ECHO_VFX) != 0;
    }

    private static boolean defaultValueForKey(String key) {
        return !SIMPLIFY_ALL_VFX.equals(key);
    }

    private static boolean getBoolean(ItemStack stack, String key) {
        CompoundTag settings = getOrCreateSettings(stack);
        if (!settings.contains(key)) {
            settings.putBoolean(key, defaultValueForKey(key));
        }
        return settings.getBoolean(key);
    }

    private static void setBoolean(ItemStack stack, String key, boolean enabled) {
        getOrCreateSettings(stack).putBoolean(key, enabled);
    }

    private static CompoundTag getOrCreateSettings(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (!tag.contains(ROOT, CompoundTag.TAG_COMPOUND)) {
            tag.put(ROOT, new CompoundTag());
        }
        return tag.getCompound(ROOT);
    }
}
