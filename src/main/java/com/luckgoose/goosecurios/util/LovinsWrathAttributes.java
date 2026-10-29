package com.luckgoose.goosecurios.util;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luckgoose.goosecurios.config.LovinsWrathConfig.ConfiguredAttribute;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

public final class LovinsWrathAttributes {
    public static final String SNAPSHOT = "LovinsWrathAttributes";
    public static final String REVISION = "LovinsWrathRulesRevision";
    public static final String WRATH = "LovinsWrathAppliedWrath";

    private LovinsWrathAttributes() {
    }

    public static void write(CompoundTag tag, List<ConfiguredAttribute> attributes, int wrath, String revision) {
        ListTag saved = new ListTag();
        for (ConfiguredAttribute attribute : attributes) {
            CompoundTag entry = attribute.modifier(wrath).save();
            entry.putString("Attribute", attribute.id().toString());
            saved.add(entry);
        }
        tag.put(SNAPSHOT, saved);
        tag.putString(REVISION, revision);
        tag.putInt(WRATH, wrath);
    }

    // Curios asks for the previous stack's modifiers when removing them. Keep the
    // exact applied set so a config reload can remove deleted attributes and operations.
    public static Multimap<Attribute, AttributeModifier> read(CompoundTag tag) {
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        for (Tag value : tag.getList(SNAPSHOT, Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) value;
            ResourceLocation id = ResourceLocation.tryParse(entry.getString("Attribute"));
            Attribute attribute = id == null ? null : ForgeRegistries.ATTRIBUTES.getValue(id);
            AttributeModifier modifier = AttributeModifier.load(entry);
            if (attribute != null && modifier != null) {
                modifiers.put(attribute, modifier);
            }
        }
        return modifiers;
    }
}
