package com.luckgoose.goosecurios.compat.tacz.bondwill;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/**
 * 邦德的意志设置管理器
 * 
 * <p>管理邦德的意志饰品的客户端特效配置
 * 
 * <p>配置项：
 * <ul>
 *   <li>TimeStopDesaturation：时停降饱和度（灰度效果）</li>
 *   <li>TimeStopDistortion：时停扭曲（模糊效果）</li>
 *   <li>ShotSound：射击冲击音效</li>
 *   <li>ShotEffect：射击冲击特效</li>
 *   <li>HitboxDisplay：爆头准星辅助</li>
 * </ul>
 * 
 * <p>存储方式：通过NBT存储在ItemStack上，每个物品独立配置
 * 
 * @author luckgoose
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

    private BondWillSettings() {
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
        if (settings == null || settings.isEmpty()) {
            return DEFAULT_MASK;
        }
        CompoundTag source = settings.contains(ROOT, CompoundTag.TAG_COMPOUND)
                ? settings.getCompound(ROOT)
                : settings;
        int mask = 0;
        if (readBoolean(source, TIME_STOP_DESATURATION)) mask |= BIT_TIME_STOP_DESATURATION;
        if (readBoolean(source, TIME_STOP_DISTORTION)) mask |= BIT_TIME_STOP_DISTORTION;
        if (readBoolean(source, SHOT_SOUND)) mask |= BIT_SHOT_SOUND;
        if (readBoolean(source, SHOT_EFFECT)) mask |= BIT_SHOT_EFFECT;
        if (readBooleanDefaultFalse(source, HITBOX_DISPLAY)) mask |= BIT_HITBOX_DISPLAY;
        return mask;
    }

    public static void applyMask(ItemStack stack, int mask) {
        int masked = mask & VALID_MASK;
        CompoundTag target = getOrCreateSettings(stack);
        target.putBoolean(TIME_STOP_DESATURATION, (masked & BIT_TIME_STOP_DESATURATION) != 0);
        target.putBoolean(TIME_STOP_DISTORTION, (masked & BIT_TIME_STOP_DISTORTION) != 0);
        target.putBoolean(SHOT_SOUND, (masked & BIT_SHOT_SOUND) != 0);
        target.putBoolean(SHOT_EFFECT, (masked & BIT_SHOT_EFFECT) != 0);
        target.putBoolean(HITBOX_DISPLAY, (masked & BIT_HITBOX_DISPLAY) != 0);
    }

    public static boolean isTimeStopDesaturationEnabled(int mask) {
        return (mask & BIT_TIME_STOP_DESATURATION) != 0;
    }

    public static boolean isTimeStopDistortionEnabled(int mask) {
        return (mask & BIT_TIME_STOP_DISTORTION) != 0;
    }

    public static boolean isShotSoundEnabled(int mask) {
        return (mask & BIT_SHOT_SOUND) != 0;
    }

    public static boolean isShotEffectEnabled(int mask) {
        return (mask & BIT_SHOT_EFFECT) != 0;
    }

    public static boolean isHitboxDisplayEnabled(int mask) {
        return (mask & BIT_HITBOX_DISPLAY) != 0;
    }

    public static boolean isTimeStopDesaturationEnabled(ItemStack stack) {
        return getBoolean(stack, TIME_STOP_DESATURATION, true);
    }

    public static boolean isTimeStopDistortionEnabled(ItemStack stack) {
        return getBoolean(stack, TIME_STOP_DISTORTION, true);
    }

    public static boolean isShotSoundEnabled(ItemStack stack) {
        return getBoolean(stack, SHOT_SOUND, true);
    }

    public static boolean isShotEffectEnabled(ItemStack stack) {
        return getBoolean(stack, SHOT_EFFECT, true);
    }

    public static boolean isHitboxDisplayEnabled(ItemStack stack) {
        return getBoolean(stack, HITBOX_DISPLAY, false);
    }

    public static void setTimeStopDesaturationEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, TIME_STOP_DESATURATION, enabled);
    }

    public static void setTimeStopDistortionEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, TIME_STOP_DISTORTION, enabled);
    }

    public static void setShotSoundEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, SHOT_SOUND, enabled);
    }

    public static void setShotEffectEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, SHOT_EFFECT, enabled);
    }

    public static void setHitboxDisplayEnabled(ItemStack stack, boolean enabled) {
        setBoolean(stack, HITBOX_DISPLAY, enabled);
    }

    public static void writeDefaultsIfMissing(ItemStack stack) {
        CompoundTag settings = getOrCreateSettings(stack);
        putDefault(settings, TIME_STOP_DESATURATION);
        putDefault(settings, TIME_STOP_DISTORTION);
        putDefault(settings, SHOT_SOUND);
        putDefault(settings, SHOT_EFFECT);
        putDefaultFalse(settings, HITBOX_DISPLAY);
    }

    public static CompoundTag copySettings(ItemStack stack) {
        CompoundTag copy = new CompoundTag();
        copy.putBoolean(TIME_STOP_DESATURATION, isTimeStopDesaturationEnabled(stack));
        copy.putBoolean(TIME_STOP_DISTORTION, isTimeStopDistortionEnabled(stack));
        copy.putBoolean(SHOT_SOUND, isShotSoundEnabled(stack));
        copy.putBoolean(SHOT_EFFECT, isShotEffectEnabled(stack));
        copy.putBoolean(HITBOX_DISPLAY, isHitboxDisplayEnabled(stack));
        return copy;
    }

    public static void applySettings(ItemStack stack, CompoundTag settings) {
        // 修复：处理嵌套的BondWillSettings结构
        CompoundTag source = settings.contains(ROOT, CompoundTag.TAG_COMPOUND) ? settings.getCompound(ROOT) : settings;
        
        CompoundTag target = getOrCreateSettings(stack);
        target.putBoolean(TIME_STOP_DESATURATION, readBoolean(source, TIME_STOP_DESATURATION));
        target.putBoolean(TIME_STOP_DISTORTION, readBoolean(source, TIME_STOP_DISTORTION));
        target.putBoolean(SHOT_SOUND, readBoolean(source, SHOT_SOUND));
        target.putBoolean(SHOT_EFFECT, readBoolean(source, SHOT_EFFECT));
        target.putBoolean(HITBOX_DISPLAY, readBooleanDefaultFalse(source, HITBOX_DISPLAY));
    }

    private static boolean getBoolean(ItemStack stack, String key, boolean defaultValue) {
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

    private static void putDefault(CompoundTag settings, String key) {
        if (!settings.contains(key)) {
            settings.putBoolean(key, true);
        }
    }

    private static void putDefaultFalse(CompoundTag settings, String key) {
        if (!settings.contains(key)) {
            settings.putBoolean(key, false);
        }
    }

    private static boolean readBoolean(CompoundTag settings, String key) {
        return !settings.contains(key) || settings.getBoolean(key);
    }

    private static boolean readBooleanDefaultFalse(CompoundTag settings, String key) {
        return settings.contains(key) && settings.getBoolean(key);
    }
}

