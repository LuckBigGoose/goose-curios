package com.luckgoose.goosecurios.compat.tacz.bondwill;

import com.luckgoose.goosecurios.util.BitmaskSettings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 邦德的意志客户端特效位掩码设置（5-bit）。
 */
public final class BondWillSettings {
    public static final String ROOT = "BondWillSettings";
    public static final String TIME_STOP_DESATURATION = "TimeStopDesaturation";
    public static final String TIME_STOP_DISTORTION = "TimeStopDistortion";
    public static final String SHOT_SOUND = "ShotSound";
    public static final String SHOT_EFFECT = "ShotEffect";
    public static final String HITBOX_DISPLAY = "HitboxDisplay";

    public static final int BIT_TIME_STOP_DESATURATION = 1 << 0;
    public static final int BIT_TIME_STOP_DISTORTION = 1 << 1;
    public static final int BIT_SHOT_SOUND = 1 << 2;
    public static final int BIT_SHOT_EFFECT = 1 << 3;
    public static final int BIT_HITBOX_DISPLAY = 1 << 4;
    public static final int VALID_MASK = 0x1F;
    public static final int DEFAULT_MASK = BIT_TIME_STOP_DESATURATION | BIT_TIME_STOP_DISTORTION
            | BIT_SHOT_SOUND | BIT_SHOT_EFFECT;

    public static final BitmaskSettings SCHEMA = new BitmaskSettings(
            ROOT,
            List.of(TIME_STOP_DESATURATION, TIME_STOP_DISTORTION, SHOT_SOUND, SHOT_EFFECT, HITBOX_DISPLAY),
            DEFAULT_MASK
    );

    private BondWillSettings() {
    }

    public static int maskOf(ItemStack stack) { return SCHEMA.maskOf(stack); }
    public static int maskOf(CompoundTag tag) { return SCHEMA.maskOf(tag); }
    public static void applyMask(ItemStack stack, int mask) { SCHEMA.applyMask(stack, mask); }
    public static void applyMask(CompoundTag target, int mask) { SCHEMA.applyMask(target, mask); }
    public static void writeDefaultsIfMissing(ItemStack stack) { SCHEMA.writeDefaultsIfMissing(stack); }
    public static CompoundTag copySettings(ItemStack stack) { return SCHEMA.copySettings(stack); }

    public static boolean isTimeStopDesaturationEnabled(int mask) { return (mask & BIT_TIME_STOP_DESATURATION) != 0; }
    public static boolean isTimeStopDistortionEnabled(int mask) { return (mask & BIT_TIME_STOP_DISTORTION) != 0; }
    public static boolean isShotSoundEnabled(int mask) { return (mask & BIT_SHOT_SOUND) != 0; }
    public static boolean isShotEffectEnabled(int mask) { return (mask & BIT_SHOT_EFFECT) != 0; }
    public static boolean isHitboxDisplayEnabled(int mask) { return (mask & BIT_HITBOX_DISPLAY) != 0; }
}
