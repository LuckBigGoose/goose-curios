package com.luckgoose.goosecurios.item;

import com.luckgoose.goosecurios.util.ClientUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.loading.FMLEnvironment;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import java.util.List;
import java.util.Locale;

/**
 * 鹅饰品公共基类：统一名称配色、右键佩戴、单件互斥检查、客户端 Shift 判定与数值格式化。
 */
public abstract class BaseGooseCurioItem extends Item implements ICurioItem {

    private static final Style[] STYLES = buildStyles();

    private static Style[] buildStyles() {
        ChatFormatting[] vals = ChatFormatting.values();
        Style[] arr = new Style[vals.length];
        for (int i = 0; i < vals.length; i++) {
            arr[i] = Style.EMPTY.withColor(vals[i]);
        }
        return arr;
    }

    protected BaseGooseCurioItem(Properties properties) {
        super(properties);
    }

    protected ChatFormatting nameColor() {
        return ChatFormatting.RED;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(this.getDescriptionId()).setStyle(STYLES[nameColor().ordinal()]);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack);
    }

    protected boolean canEquipUnique(SlotContext slotContext) {
        LivingEntity entity = slotContext.entity();
        if (entity == null) {
            return true;
        }
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.findCurios(this).stream().noneMatch(existing ->
                        !(existing.slotContext().identifier().equals(slotContext.identifier())
                                && existing.slotContext().index() == slotContext.index())))
                .orElse(true);
    }

    protected static boolean isShiftDownClient() {
        return FMLEnvironment.dist.isClient() && ClientUtils.isShiftKeyDown();
    }

    protected static void addTranslationLines(List<Component> tooltip, String... keys) {
        for (String key : keys) {
            tooltip.add(key.isEmpty() ? Component.empty() : Component.translatable(key));
        }
    }

    protected static String formatCompactNumber(double value) {
        if (Math.abs(value - Math.rint(value)) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
        double rounded1 = Math.rint(value * 10.0D) / 10.0D;
        if (Math.abs(value - rounded1) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    protected static String formatDurationSeconds(int ticks) {
        double sec = ticks / 20.0D;
        if (Math.abs(sec - Math.rint(sec)) < 1.0E-4D) {
            return String.format(Locale.ROOT, "%.1f", sec);
        }
        String twoDec = String.format(Locale.ROOT, "%.2f", sec);
        return twoDec.endsWith("0") ? twoDec.substring(0, twoDec.length() - 1) : twoDec;
    }

    protected static Component coloredPercent(double ratio, ChatFormatting color) {
        return Component.literal(formatCompactNumber(ratio * 100.0D) + "%").withStyle(color);
    }
}
