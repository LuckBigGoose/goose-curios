package com.luckgoose.goosecurios.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * 通用 ItemStack NBT 布尔设置位掩码模式（零修改只读、按位同步、按序持久化）。
 */
public final class BitmaskSettings {
    private final String root;
    private final List<String> orderedKeys;
    private final int validMask;
    private final int defaultMask;

    public BitmaskSettings(String root, List<String> orderedKeys, int defaultMask) {
        this.root = root;
        this.orderedKeys = List.copyOf(orderedKeys);
        this.validMask = (1 << this.orderedKeys.size()) - 1;
        this.defaultMask = defaultMask & this.validMask;
    }

    public String root() { return root; }
    public List<String> orderedKeys() { return orderedKeys; }
    public int validMask() { return validMask; }
    public int defaultMask() { return defaultMask; }

    public boolean defaultForIndex(int index) {
        return (defaultMask & (1 << index)) != 0;
    }

    public int maskOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return defaultMask;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(root, CompoundTag.TAG_COMPOUND)) {
            return defaultMask;
        }
        return maskOf(tag.getCompound(root));
    }

    public int maskOf(CompoundTag settings) {
        if (settings == null || settings.isEmpty()) {
            return defaultMask;
        }
        CompoundTag source = settings.contains(root, CompoundTag.TAG_COMPOUND)
                ? settings.getCompound(root)
                : settings;
        int mask = 0;
        for (int i = 0; i < orderedKeys.size(); i++) {
            String key = orderedKeys.get(i);
            boolean on = source.contains(key) ? source.getBoolean(key) : defaultForIndex(i);
            if (on) {
                mask |= (1 << i);
            }
        }
        return mask;
    }

    public boolean getBit(ItemStack stack, int bitIndex) {
        return (maskOf(stack) & (1 << bitIndex)) != 0;
    }

    public void setBit(ItemStack stack, int bitIndex, boolean enabled) {
        getOrCreateRoot(stack).putBoolean(orderedKeys.get(bitIndex), enabled);
    }

    public void applyMask(ItemStack stack, int mask) {
        applyMask(getOrCreateRoot(stack), mask);
    }

    public void applyMask(CompoundTag target, int mask) {
        int clamped = mask & validMask;
        for (int i = 0; i < orderedKeys.size(); i++) {
            target.putBoolean(orderedKeys.get(i), (clamped & (1 << i)) != 0);
        }
    }

    public void writeDefaultsIfMissing(ItemStack stack) {
        CompoundTag target = getOrCreateRoot(stack);
        for (int i = 0; i < orderedKeys.size(); i++) {
            String key = orderedKeys.get(i);
            if (!target.contains(key)) {
                target.putBoolean(key, defaultForIndex(i));
            }
        }
    }

    public CompoundTag copySettings(ItemStack stack) {
        CompoundTag copy = new CompoundTag();
        applyMask(copy, maskOf(stack));
        return copy;
    }

    private CompoundTag getOrCreateRoot(ItemStack stack) {
        CompoundTag tag = stack.getOrCreateTag();
        if (!tag.contains(root, CompoundTag.TAG_COMPOUND)) {
            tag.put(root, new CompoundTag());
        }
        return tag.getCompound(root);
    }
}
