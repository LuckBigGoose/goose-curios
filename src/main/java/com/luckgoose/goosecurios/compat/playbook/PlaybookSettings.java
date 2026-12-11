package com.luckgoose.goosecurios.compat.playbook;

import com.luckgoose.goosecurios.util.BitmaskSettings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 倦怠剧场的千面戏谱客户端演出与音效设置（10-bit）。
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
            WORN_MASK, TRANSFORM_VFX_MASTER, MASK_EQUIP_HUD, BODY_AFTERIMAGE_TEAR,
            FACE_CHANGE_FLASH, TRANSFORM_CAMERA_SHAKE, FINALE_STAGE_VFX,
            FINALE_SCREEN_FEEDBACK, SOUND_EFFECTS, HUD_DISPLAY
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

    public static final BitmaskSettings SCHEMA = new BitmaskSettings(ROOT, ORDERED_KEYS, DEFAULT_MASK);

    private PlaybookSettings() {
    }

    public static int maskOf(ItemStack stack) { return SCHEMA.maskOf(stack); }
    public static int maskOf(CompoundTag tag) { return SCHEMA.maskOf(tag); }
    public static void applyMask(ItemStack stack, int mask) { SCHEMA.applyMask(stack, mask); }
    public static void writeDefaultsIfMissing(ItemStack stack) { SCHEMA.writeDefaultsIfMissing(stack); }
    public static CompoundTag copySettings(ItemStack stack) { return SCHEMA.copySettings(stack); }

    public static boolean isWornMaskEnabled(int mask) { return (mask & BIT_WORN_MASK) != 0; }
    public static boolean isTransformVfxMasterEnabled(int mask) { return (mask & BIT_TRANSFORM_VFX_MASTER) != 0; }
    public static boolean isMaskEquipHudEnabled(int mask) { return isTransformVfxMasterEnabled(mask) && (mask & BIT_MASK_EQUIP_HUD) != 0; }
    public static boolean isBodyAfterimageTearEnabled(int mask) { return isTransformVfxMasterEnabled(mask) && (mask & BIT_BODY_AFTERIMAGE_TEAR) != 0; }
    public static boolean isFaceChangeFlashEnabled(int mask) { return isTransformVfxMasterEnabled(mask) && (mask & BIT_FACE_CHANGE_FLASH) != 0; }
    public static boolean isTransformCameraShakeEnabled(int mask) { return isTransformVfxMasterEnabled(mask) && (mask & BIT_TRANSFORM_CAMERA_SHAKE) != 0; }
    public static boolean isFinaleStageVfxEnabled(int mask) { return (mask & BIT_FINALE_STAGE_VFX) != 0; }
    public static boolean isFinaleScreenFeedbackEnabled(int mask) { return (mask & BIT_FINALE_SCREEN_FEEDBACK) != 0; }
    public static boolean isSoundEffectsEnabled(int mask) { return (mask & BIT_SOUND_EFFECTS) != 0; }
    public static boolean isHudDisplayEnabled(int mask) { return (mask & BIT_HUD_DISPLAY) != 0; }
}
