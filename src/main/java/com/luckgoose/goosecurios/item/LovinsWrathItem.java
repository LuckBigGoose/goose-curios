package com.luckgoose.goosecurios.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.luckgoose.goosecurios.util.LovinsWrathAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;
import java.util.UUID;

/**
 * lovin的愤怒 - 限甲、限饰品、限武器并随击杀成长的契约饰品。
 */
public class LovinsWrathItem extends Item implements ICurioItem {
    public static final String NBT_KILL_POINTS = "LovinsWrathKillPoints";
    public static final String NBT_KILLS = "LovinsWrathKills";
    public static final String NBT_MILESTONES = "LovinsWrathMilestones";
    private static final String NBT_COMPLETED = "LovinsWrathCompleted";

    public LovinsWrathItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return super.getName(stack).copy().withStyle(ChatFormatting.DARK_RED);
    }

    @Override
    public void onEquip(SlotContext slotContext, ItemStack prevStack, ItemStack stack) {
        if (!slotContext.entity().level().isClientSide() && !prevStack.is(this)) {
            LovinsWrathRules.dropOtherCurios(slotContext.entity(), slotContext.identifier(), slotContext.index());
            LovinsWrathRules.dropInvalidArmor(slotContext.entity());
        }
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        return LovinsWrathRules.RING_SLOT.equals(slotContext.identifier());
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
    }

    public static boolean needsAttributeRefresh(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null || !tag.contains(LovinsWrathAttributes.SNAPSHOT, Tag.TAG_LIST)
                || !LovinsWrathConfig.revision().equals(tag.getString(LovinsWrathAttributes.REVISION))
                || tag.getInt(LovinsWrathAttributes.WRATH) != getKillPoints(stack);
    }

    public static boolean refreshAttributes(ItemStack stack) {
        if (!needsAttributeRefresh(stack)) {
            return false;
        }
        String revision = LovinsWrathConfig.revision();
        int wrath = getKillPoints(stack);
        CompoundTag tag = stack.getOrCreateTag();
        boolean rulesChanged = !revision.equals(tag.getString(LovinsWrathAttributes.REVISION));
        tag.putInt(NBT_COMPLETED, countCompleted(stack));
        LovinsWrathAttributes.write(tag, LovinsWrathConfig.attributes(), wrath, revision);
        return rulesChanged;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(SlotContext slotContext, UUID uuid, ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(LovinsWrathAttributes.SNAPSHOT, Tag.TAG_LIST)) {
            return LovinsWrathAttributes.read(tag);
        }
        Multimap<Attribute, AttributeModifier> modifiers = HashMultimap.create();
        int points = getKillPoints(stack);
        for (LovinsWrathConfig.ConfiguredAttribute attribute : LovinsWrathConfig.attributes()) {
            modifiers.put(attribute.attribute(), attribute.modifier(points));
        }
        return modifiers;
    }

    @Override
    public List<Component> getAttributesTooltip(List<Component> tooltips, ItemStack stack) {
        return List.of();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.lore.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.lore.2"));
        tooltip.add(Component.empty());

        boolean detailed = level != null && level.isClientSide && isShiftKeyDownClient();
        if (detailed) {
            addDetailedEffects(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4"));
        }
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.wrath", getKillPoints(stack)));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.completed",
                getCompletedMilestones(stack), LovinsWrathConfig.milestoneCount()));
        tooltip.add(Component.empty());
        if (!detailed) {
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.hold_shift"));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.open_records"));
    }

    private static boolean isShiftKeyDownClient() {
        return net.minecraftforge.fml.loading.FMLEnvironment.dist.isClient()
                && ClientUtils.isShiftKeyDown();
    }

    private void addDetailedEffects(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1.detail"));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3.detail"));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail3"));
    }

    public static boolean isLovinsWrath(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.LOVINS_WRATH.get());
    }

    public static int getKills(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, tag.getInt(NBT_KILLS));
    }

    public static int getKillPoints(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(NBT_KILL_POINTS, Tag.TAG_INT)) {
            return LovinsWrathConfig.initialWrath();
        }
        return Math.max(0, tag.getInt(NBT_KILL_POINTS));
    }

    public static int recordKill(ItemStack stack, EntityType<?> type) {
        List<LovinsWrathConfig.GrowthTarget> targets = LovinsWrathConfig.matchingGrowthTargets(type);
        if (targets.isEmpty()) {
            return 0;
        }
        int points = getKillPoints(stack);
        int previousPoints = points;
        CompoundTag progress = milestoneProgress(stack);
        boolean claimed = false;
        boolean changed = false;
        for (LovinsWrathConfig.GrowthTarget target : targets) {
            var result = LovinsWrathMilestones.advanceWithResult(progress, target.key(), target.milestones());
            changed |= result.changed();
            claimed |= result.reward() > 0;
            points = LovinsWrathMilestones.saturatingAdd(points, result.reward());
        }
        if (!changed) {
            return 0;
        }
        CompoundTag tag = stack.getOrCreateTag();
        tag.put(NBT_MILESTONES, progress);
        tag.putInt(NBT_KILLS, LovinsWrathMilestones.saturatingAdd(getKills(stack), 1));
        tag.putInt(NBT_KILL_POINTS, points);
        if (claimed) {
            tag.putInt(NBT_COMPLETED, countCompleted(stack));
            refreshAttributes(stack);
        }
        return points - previousPoints;
    }

    public static CompoundTag milestoneProgress(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? new CompoundTag() : tag.getCompound(NBT_MILESTONES);
    }

    public static int getCompletedMilestones(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.contains(NBT_COMPLETED, Tag.TAG_INT)
                && LovinsWrathConfig.revision().equals(tag.getString(LovinsWrathAttributes.REVISION))) {
            return tag.getInt(NBT_COMPLETED);
        }
        return countCompleted(stack);
    }

    private static int countCompleted(ItemStack stack) {
        CompoundTag progress = milestoneProgress(stack);
        int completed = 0;
        for (LovinsWrathConfig.GrowthTarget target : LovinsWrathConfig.growthTargets()) {
            for (LovinsWrathMilestones.Milestone milestone : target.milestones()) {
                if (LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills())) {
                    completed++;
                }
            }
        }
        return completed;
    }
}
