package com.luckgoose.goosecurios.compat.playbook;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 倦怠剧场的千面戏谱饰品客户端演出与音效设置管理器（持久化在 ItemStack NBT 中，并可压缩为 10-bit 位掩码同步）。
 */
public final class PlaybookSettings {
    public static final String ROOT = "PlaybookSettings";

    public static final String WORN_MASK = "WornMask";
    public static final String TRANSFORM_VFX_MASTER = "TransformVfxMaster";
    public static final String MASK_EQUIP_HUD = "MaskEquipHud";
    public static final String BODY_AFTERIMAGE_TEAR = "BodyAfterimageTear";
    public static final String FACE_CHANGE_FLASH = "FaceChangeFlash";
    public static final String TRANSFORM_CAMERA_SHAKE = "TransformCameraShake";
    public static final String FINALE_STAGE_VFX = "FinaleStageVfx";
    public static final String FINALE_SCREEN_FEEDBACK = "FinaleScreenFeedback";
    public static final String SOUND_EFFECTS = "SoundEffects";
    public static final String HUD_DISPLAY = "HudDisplay";

    public static final List<String> ORDERED_KEYS = List.of(
            WORN_MASK,
            TRANSFORM_VFX_MASTER,
            MASK_EQUIP_HUD,
            BODY_AFTERIMAGE_TEAR,
            FACE_CHANGE_FLASH,
            TRANSFORM_CAMERA_SHAKE,
            FINALE_STAGE_VFX,
            FINALE_SCREEN_FEEDBACK,
            SOUND_EFFECTS,
            HUD_DISPLAY
    );

    public static final int BIT_WORN_MASK = 1 << 0;
    public static final int BIT_TRANSFORM_VFX_MASTER = 1 << 1;
    public static final int BIT_MASK_EQUIP_HUD = 1 << 2;
    public static final int BIT_BODY_AFTERIMAGE_TEAR = 1 << 3;
    public static final int BIT_FACE_CHANGE_FLASH = 1 << 4;
    public static final int BIT_TRANSFORM_CAMERA_SHAKE = 1 << 5;
    public static final int BIT_FINALE_STAGE_VFX = 1 << 6;
    public static final int BIT_FINALE_SCREEN_FEEDBACK = 1 << 7;
    public static final int BIT_SOUND_EFFECTS = 1 << 8;
    public static final int BIT_HUD_DISPLAY = 1 << 9;

    public static final int VALID_MASK = (1 << ORDERED_KEYS.size()) - 1;
    public static final int DEFAULT_MASK = VALID_MASK;

    private PlaybookSettings() {
    }

    public static boolean isWornMaskEnabled(ItemStack stack) {
        return getBoolean(stack, WORN_MASK);
    }

    public static boolean isTransformVfxMasterEnabled(ItemStack stack) {
        return getBoolean(stack, TRANSFORM_VFX_MASTER);
    }

    public static boolean isMaskEquipHudEnabled(ItemStack stack) {
        return getBoolean(stack, MASK_EQUIP_HUD);
    }

    public static boolean isBodyAfterimageTearEnabled(ItemStack stack) {
        return getBoolean(stack, BODY_AFTERIMAGE_TEAR);
    }

    public static boolean isFaceChangeFlashEnabled(ItemStack stack) {
        return getBoolean(stack, FACE_CHANGE_FLASH);
    }

    public static boolean isTransformCameraShakeEnabled(ItemStack stack) {
        return getBoolean(stack, TRANSFORM_CAMERA_SHAKE);
    }

    public static boolean isFinaleStageVfxEnabled(ItemStack stack) {
        return getBoolean(stack, FINALE_STAGE_VFX);
    }

    public static boolean isFinaleScreenFeedbackEnabled(ItemStack stack) {
        return getBoolean(stack, FINALE_SCREEN_FEEDBACK);
    }

    public static boolean isSoundEffectsEnabled(ItemStack stack) {
        return getBoolean(stack, SOUND_EFFECTS);
    }

    public static boolean isHudDisplayEnabled(ItemStack stack) {
        return getBoolean(stack, HUD_DISPLAY);
    }

    public static void setWornMaskEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, WORN_MASK, enabled);
    }

    public static void setTransformVfxMasterEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, TRANSFORM_VFX_MASTER, enabled);
    }

    public static void setMaskEquipHudEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, MASK_EQUIP_HUD, enabled);
    }

    public static void setBodyAfterimageTearEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, BODY_AFTERIMAGE_TEAR, enabled);
    }

    public static void setFaceChangeFlashEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, FACE_CHANGE_FLASH, enabled);
    }

    public static void setTransformCameraShakeEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, TRANSFORM_CAMERA_SHAKE, enabled);
    }

    public static void setFinaleStageVfxEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, FINALE_STAGE_VFX, enabled);
    }

    public static void setFinaleScreenFeedbackEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, FINALE_SCREEN_FEEDBACK, enabled);
    }

    public static void setSoundEffectsEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, SOUND_EFFECTS, enabled);
    }

    public static void setHudDisplayEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, HUD_DISPLAY, enabled);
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
        CompoundTag copy = new CompoundTag();
        for (String key : ORDERED_KEYS) {
            copy.putBoolean(key, getBoolean(stack, key));
        }
        return copy;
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

    public static boolean isWornMaskEnabled(int mask) {
        return (mask & BIT_WORN_MASK) != 0;
    }

    public static boolean isTransformVfxMasterEnabled(int mask) {
        return (mask & BIT_TRANSFORM_VFX_MASTER) != 0;
    }

    public static boolean isMaskEquipHudEnabled(int mask) {
        return isTransformVfxMasterEnabled(mask) && (mask & BIT_MASK_EQUIP_HUD) != 0;
    }

    public static boolean isBodyAfterimageTearEnabled(int mask) {
        return isTransformVfxMasterEnabled(mask) && (mask & BIT_BODY_AFTERIMAGE_TEAR) != 0;
    }

    public static boolean isFaceChangeFlashEnabled(int mask) {
        return isTransformVfxMasterEnabled(mask) && (mask & BIT_FACE_CHANGE_FLASH) != 0;
    }

    public static boolean isTransformCameraShakeEnabled(int mask) {
        return isTransformVfxMasterEnabled(mask) && (mask & BIT_TRANSFORM_CAMERA_SHAKE) != 0;
    }

    public static boolean isFinaleStageVfxEnabled(int mask) {
        return (mask & BIT_FINALE_STAGE_VFX) != 0;
    }

    public static boolean isFinaleScreenFeedbackEnabled(int mask) {
        return (mask & BIT_FINALE_SCREEN_FEEDBACK) != 0;
    }

    public static boolean isSoundEffectsEnabled(int mask) {
        return (mask & BIT_SOUND_EFFECTS) != 0;
    }

    public static boolean isHudDisplayEnabled(int mask) {
        return (mask & BIT_HUD_DISPLAY) != 0;
    }

    private static boolean defaultValueForKey(String key) {
        return true;
    }

    private static boolean getBoolean(ItemStack stack, String key) {
        boolean defaultValue = defaultValueForKey(key);
        if (stack == null || stack.isEmpty()) {
            return defaultValue;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(ROOT, CompoundTag.TAG_COMPOUND)) {
            return defaultValue;
        }
        CompoundTag settings = tag.getCompound(ROOT);
        return settings.contains(key) ? settings.getBoolean(key) : defaultValue;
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
