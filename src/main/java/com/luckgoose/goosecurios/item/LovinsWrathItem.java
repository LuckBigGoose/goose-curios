package com.luckgoose.goosecurios.item;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.luckgoose.goosecurios.advancement.GooseAdvancements;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.init.ModItems;
import com.luckgoose.goosecurios.util.ClientUtils;
import com.luckgoose.goosecurios.util.CurioPresenceIndex;
import com.luckgoose.goosecurios.util.LovinsWrathRules;
import com.luckgoose.goosecurios.util.LovinsWrathAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.util.thread.EffectiveSide;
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
    private static final String NBT_COMPLETED = "LovinsWrathCompleted";

    private static final Style NAME_STYLE = Style.EMPTY.withColor(ChatFormatting.DARK_RED);

    public LovinsWrathItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(this.getDescriptionId()).setStyle(NAME_STYLE);
    }

    @Override
    public void onEquip(SlotContext slotContext, ItemStack prevStack, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity != null && !slotContext.cosmetic() && !entity.level().isClientSide()) {
            if (!prevStack.is(this)) {
                boolean droppedCurio = LovinsWrathRules.dropOtherCurios(entity, slotContext.identifier(), slotContext.index());
                boolean droppedArmor = LovinsWrathRules.dropInvalidArmor(entity);
                if (droppedCurio || droppedArmor) {
                    // 成就：脱去旧物
                    GooseAdvancements.trigger(entity, GooseAdvancements.LOVIN_SHED);
                }
            }
            if (entity instanceof net.minecraft.server.level.ServerPlayer sp) {
                CurioPresenceIndex.refreshServerPlayer(sp);
            } else {
                CurioPresenceIndex.setNonPlayerLovinsWrath(entity.getUUID(), true);
            }
            clampHealth(entity);
        }
    }

    @Override
    public void onUnequip(SlotContext slotContext, ItemStack newStack, ItemStack stack) {
        LivingEntity entity = slotContext.entity();
        if (entity != null && !slotContext.cosmetic() && !entity.level().isClientSide() && !newStack.is(this)) {
            if (entity instanceof net.minecraft.server.level.ServerPlayer sp) {
                CurioPresenceIndex.refreshServerPlayerExcluding(sp, slotContext.identifier(), slotContext.index());
            } else {
                CurioPresenceIndex.setNonPlayerLovinsWrath(entity.getUUID(),
                        (CurioPresenceIndex.scanCurioMaskExcluding(entity, slotContext.identifier(), slotContext.index())
                                & CurioPresenceIndex.BIT_LOVINS_WRATH) != 0);
            }
            clampHealth(entity);
        }
    }

    /** 最大生命值降低后立刻钳制当前血量，避免残留隐藏超额生命值。 */
    public static void clampHealth(LivingEntity entity) {
        if (entity == null || entity.level() == null || entity.level().isClientSide()) {
            return;
        }
        float maxHealth = entity.getMaxHealth();
        if (entity.getHealth() > maxHealth) {
            entity.setHealth(maxHealth);
        }
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        // Slot tags and validators are checked by Curios before equipping.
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

        boolean client = level != null
                ? level.isClientSide()
                : FMLEnvironment.dist.isClient() && EffectiveSide.get().isClient();
        boolean detailed = client && isShiftKeyDownClient();
        if (detailed) {
            addDetailedEffects(tooltip);
        } else {
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1"));
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3"));
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4"));
        }
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.wrath",
                client ? ClientUtils.getLovinsWrathWrath() : getKillPoints(stack)));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.completed",
                client ? ClientUtils.getLovinsWrathCompleted() : getCompletedMilestones(stack), LovinsWrathConfig.milestoneCount()));
        tooltip.add(Component.empty());
        if (!detailed) {
            tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.hold_shift"));
        }
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.open_records"));
    }

    private static boolean isShiftKeyDownClient() {
        return FMLEnvironment.dist.isClient()
                && ClientUtils.isShiftKeyDown();
    }

    private void addDetailedEffects(List<Component> tooltip) {
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.1.detail"));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.3.detail1"));
        tooltip.add(Component.translatable(LovinsWrathConfig.blockIronsSpellsDamage()
                ? "tooltip.goose_curios.lovins_wrath.ability.3.detail"
                : "tooltip.goose_curios.lovins_wrath.ability.3.weapons_only"));
        tooltip.add(Component.empty());
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail1"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail2"));
        tooltip.add(Component.translatable("tooltip.goose_curios.lovins_wrath.ability.4.detail3"));
    }

    public static boolean isLovinsWrath(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ModItems.LOVINS_WRATH.get());
    }

    public static int getKillPoints(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(NBT_KILL_POINTS, Tag.TAG_INT)) {
            return LovinsWrathConfig.initialWrath();
        }
        return Math.max(0, tag.getInt(NBT_KILL_POINTS));
    }

    public static void setSummary(ItemStack stack, int wrath, int completed) {
        CompoundTag tag = stack.getOrCreateTag();
        if (!tag.contains(NBT_KILL_POINTS, Tag.TAG_INT) || tag.getInt(NBT_KILL_POINTS) != wrath) {
            tag.putInt(NBT_KILL_POINTS, wrath);
        }
        if (!tag.contains(NBT_COMPLETED, Tag.TAG_INT) || tag.getInt(NBT_COMPLETED) != completed) {
            tag.putInt(NBT_COMPLETED, completed);
        }
    }

    public static int getCompletedMilestones(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        return tag == null ? 0 : Math.max(0, tag.getInt(NBT_COMPLETED));
    }
}
