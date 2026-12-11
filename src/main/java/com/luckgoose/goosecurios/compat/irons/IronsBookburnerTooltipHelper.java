package com.luckgoose.goosecurios.compat.irons;

import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.item.Scroll;
import io.redspace.ironsspellbooks.item.SpellBook;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * 焚书者的舌钉客户端法术 Tooltip 施法时间打标辅助类（直接调用 Iron's Spells 3.1.7+ API，零反射）。
 */
public final class IronsBookburnerTooltipHelper {

    public static final ChatFormatting CHANTED_INSTANT_COLOR = ChatFormatting.GOLD;
    public static final ChatFormatting NON_CHANTED_CAST_COLOR = ChatFormatting.BLUE;
    public static final ChatFormatting TAG_BASE_COLOR = ChatFormatting.GRAY;
    public static final ChatFormatting BONUS_NORMAL_COLOR = ChatFormatting.GREEN;
    public static final ChatFormatting BONUS_CAPPED_COLOR = ChatFormatting.LIGHT_PURPLE;
    public static final ChatFormatting PENALTY_COLOR = ChatFormatting.RED;

    public static final String KEY_CHANTED_TAG = "tooltip.goose_curios.bookburner.spell.chanted_tag";
    public static final String KEY_NON_CHANTED_TAG = "tooltip.goose_curios.bookburner.spell.non_chanted_tag";
    public static final String KEY_NON_CHANTED_TAG_ZERO = "tooltip.goose_curios.bookburner.spell.non_chanted_tag_zero";

    private static final String IRONS_CAST_INSTANT_KEY = "ui.irons_spellbooks.cast_instant";
    private static final String IRONS_CAST_CONTINUOUS_KEY = "tooltip.irons_spellbooks.cast_continuous";
    private static final String IRONS_SCROLL_TOOLTIP_KEY = "tooltip.irons_spellbooks.scroll_tooltip";
    private static final String IRONS_MANA_COST_KEY = "tooltip.irons_spellbooks.mana_cost";
    private static final String IRONS_MANA_COST_PER_SEC_KEY = "tooltip.irons_spellbooks.mana_cost_per_second";
    private static final String IRONS_COOLDOWN_KEY = "tooltip.irons_spellbooks.cooldown_length_seconds";
    private static final String IRONS_NONE_SPELL_ID = "irons_spellbooks:none";

    private static final int KEY_FLAG_BOOKBURNER = 1 << 0;
    private static final int KEY_FLAG_ACTIVE_SPELL = 1 << 1;
    private static final int KEY_FLAG_SCROLL_HEADER = 1 << 2;

    record ResolvedSpell(AbstractSpell spell, int effectiveLevel, boolean isScroll) {}

    private static final class CastTimeContext {
        AbstractSpell spell;
        int spellLevel = 1;
        LivingEntity entity;

        void clear() {
            spell = null;
            spellLevel = 1;
            entity = null;
        }
    }

    private static final ThreadLocal<CastTimeContext> CONTEXT = ThreadLocal.withInitial(CastTimeContext::new);

    private IronsBookburnerTooltipHelper() {
    }

    public static void recordCastTimeContext(AbstractSpell spell, int spellLevel, LivingEntity entity) {
        CastTimeContext ctx = CONTEXT.get();
        ctx.spell = spell;
        ctx.spellLevel = Math.max(1, spellLevel);
        ctx.entity = entity;
    }

    public static void clearCastTimeContext() {
        CONTEXT.get().clear();
    }

    public static MutableComponent formatCapturedCastTime(CastType castType, String castTime) {
        CastTimeContext ctx = CONTEXT.get();
        AbstractSpell spell = ctx.spell;
        int spellLevel = ctx.spellLevel;
        LivingEntity entity = ctx.entity;
        ctx.clear();
        if (spell != null && spell.getCastType() != castType) {
            spell = null;
            entity = null;
        }
        return formatCastTimeComponent(spell, spellLevel, entity, castType, castTime, BookburnerState.getClientParams());
    }

    public static MutableComponent formatCastTimeComponent(@Nullable AbstractSpell spell, int spellLevel,
                                                           @Nullable LivingEntity entity,
                                                           CastType castType, String castTime,
                                                           @Nullable BookburnerState.Params params) {
        BookburnerState.Params safeParams = params != null ? params : BookburnerState.getClientParams();
        if (spell != null && IronsBookburnerBridge.isChantedLongSpell(spell, spellLevel)) {
            int rawBaseTicks = Math.max(0, spell.getCastTime(Math.max(1, spellLevel)));
            int invertedTicks = BookburnerState.computeInvertedCastTimeTicks(rawBaseTicks, readCastTimeReductionSafe(entity), safeParams);
            return buildChantedCastTimeComponent(invertedTicks, safeParams);
        }
        if (spell == null && castType == CastType.LONG) {
            return Component.empty().append(Component.translatable(IRONS_CAST_INSTANT_KEY).withStyle(CHANTED_INSTANT_COLOR));
        }
        return buildNonChantedCastTimeComponent(castType, castTime, safeParams);
    }

    public static MutableComponent buildChantedCastTimeComponent(int effectiveCastTicks,
                                                                 @Nullable BookburnerState.Params params) {
        BookburnerState.Params safeParams = params != null ? params : BookburnerState.Params.defaults();
        int safeTicks = Math.max(0, effectiveCastTicks);
        BookburnerState.CastTimeBonusInfo bonusInfo = BookburnerState.evaluateCastTimeBonus(safeTicks, safeParams);
        MutableComponent bonusComp = Component.literal("+" + formatPercent(bonusInfo.bonusRatio()))
                .withStyle(bonusInfo.capped() ? BONUS_CAPPED_COLOR : BONUS_NORMAL_COLOR);
        MutableComponent tag = Component.translatable(KEY_CHANTED_TAG, Component.literal(formatTicksAsTime(safeTicks)), bonusComp)
                .withStyle(TAG_BASE_COLOR);
        return Component.empty()
                .append(Component.translatable(IRONS_CAST_INSTANT_KEY).withStyle(CHANTED_INSTANT_COLOR))
                .append(tag);
    }

    public static MutableComponent buildNonChantedCastTimeComponent(CastType castType, String castTime,
                                                                    @Nullable BookburnerState.Params params) {
        BookburnerState.Params safeParams = params != null ? params : BookburnerState.Params.defaults();
        MutableComponent base = castType == CastType.CONTINUOUS
                ? Component.translatable(IRONS_CAST_CONTINUOUS_KEY, castTime).withStyle(NON_CHANTED_CAST_COLOR)
                : Component.translatable(IRONS_CAST_INSTANT_KEY).withStyle(NON_CHANTED_CAST_COLOR);
        return Component.empty().append(base).append(buildNonChantedTag(safeParams));
    }

    /**
     * P5: 非铁魔法物品在遍历 Tooltip 行之前直接 O(1) 短路；仅对原生 INSTANT 法术补入非吟唱减伤行。
     */
    public static void onItemTooltip(ItemTooltipEvent event, @Nullable LivingEntity fallbackViewer) {
        if (event == null || !BookburnerState.isClientLocalEquipped()) {
            return;
        }
        try {
            List<Component> tooltip = event.getToolTip();
            ItemStack stack = event.getItemStack();
            if (tooltip == null || tooltip.isEmpty() || stack == null || stack.isEmpty()) {
                return;
            }
            boolean isScroll = stack.getItem() instanceof Scroll;
            boolean isSpellItem = isScroll || stack.getItem() instanceof SpellBook
                    || (stack.hasTag() && ISpellContainer.isSpellContainer(stack));
            if (!isSpellItem) {
                return;
            }
            int activeInsertIdx = -1;
            for (int i = 0, n = tooltip.size(); i < n; i++) {
                int mask = classifyLineKeys(tooltip.get(i));
                if ((mask & KEY_FLAG_BOOKBURNER) != 0) {
                    return;
                }
                if (i >= 1 && activeInsertIdx < 0 && (mask & KEY_FLAG_ACTIVE_SPELL) != 0) {
                    activeInsertIdx = i;
                }
            }
            if (!isScroll && activeInsertIdx < 0) {
                return;
            }
            LivingEntity viewer = event.getEntity() != null ? event.getEntity() : fallbackViewer;
            ResolvedSpell resolved = resolveSpell(stack, viewer, isScroll);
            if (resolved != null) {
                insertInstantCastLine(tooltip, resolved.spell(), resolved.isScroll(), BookburnerState.getClientParams(), activeInsertIdx);
            }
        } finally {
            clearCastTimeContext();
        }
    }

    static boolean applyTooltipFallback(List<Component> tooltip, AbstractSpell spell, int spellLevel,
                                        @Nullable LivingEntity entity, boolean isScroll,
                                        @Nullable BookburnerState.Params params) {
        if (tooltip == null || tooltip.isEmpty() || spell == null) {
            return false;
        }
        int activeInsertIdx = -1;
        for (int i = 0, n = tooltip.size(); i < n; i++) {
            int mask = classifyLineKeys(tooltip.get(i));
            if ((mask & KEY_FLAG_BOOKBURNER) != 0) {
                return false;
            }
            if (i >= 1 && activeInsertIdx < 0 && (mask & KEY_FLAG_ACTIVE_SPELL) != 0) {
                activeInsertIdx = i;
            }
        }
        return insertInstantCastLine(tooltip, spell, isScroll, params, activeInsertIdx);
    }

    private static boolean insertInstantCastLine(List<Component> tooltip, AbstractSpell spell, boolean isScroll,
                                                 @Nullable BookburnerState.Params params, int activeInsertIdx) {
        if (spell.getCastType() != CastType.INSTANT) {
            return false;
        }
        int insertIdx = isScroll ? findScrollInsertIndex(tooltip, activeInsertIdx) : activeInsertIdx;
        if (insertIdx < 0) {
            return false;
        }
        String indent = isScroll ? " " : extractLeadingSpaces(tooltip.get(insertIdx)) + " ";
        tooltip.add(insertIdx, Component.literal(indent)
                .append(buildNonChantedCastTimeComponent(CastType.INSTANT, "0s", params)));
        return true;
    }

    @Nullable
    private static ResolvedSpell resolveSpell(ItemStack stack, @Nullable LivingEntity entity, boolean isScroll) {
        if (ISpellContainer.isSpellContainer(stack)) {
            ISpellContainer container = ISpellContainer.get(stack);
            if (container != null && !container.isEmpty()) {
                List<SpellData> activeSpells = container.getActiveSpells();
                if (activeSpells != null && !activeSpells.isEmpty() && (isScroll || activeSpells.size() == 1)) {
                    return extractResolvedSpell(activeSpells.get(0), entity, isScroll);
                }
            }
        }
        if (!isScroll) {
            SpellSelectionManager manager = ClientMagicData.getSpellSelectionManager();
            if (manager != null) {
                return extractResolvedSpell(manager.getSelectedSpellData(), entity, false);
            }
        }
        return null;
    }

    @Nullable
    static ResolvedSpell extractResolvedSpell(@Nullable SpellData spellData, @Nullable LivingEntity entity, boolean isScroll) {
        return spellData == null ? null : extractResolvedSpell(spellData.getSpell(), spellData.getLevel(), entity, isScroll);
    }

    @Nullable
    static ResolvedSpell extractResolvedSpell(@Nullable AbstractSpell spell, int rawLevel,
                                              @Nullable LivingEntity entity, boolean isScroll) {
        if (spell == null || IRONS_NONE_SPELL_ID.equals(spell.getSpellId())) {
            return null;
        }
        return new ResolvedSpell(spell, Math.max(1, spell.getLevelFor(rawLevel, entity)), isScroll);
    }

    private static MutableComponent buildNonChantedTag(BookburnerState.Params params) {
        double penalty = Math.max(0.0D, Math.min(1.0D, params.nonChantedDamagePenalty()));
        if (penalty <= 1.0E-5D) {
            return Component.translatable(KEY_NON_CHANTED_TAG_ZERO).withStyle(TAG_BASE_COLOR);
        }
        return Component.translatable(KEY_NON_CHANTED_TAG,
                Component.literal("-" + formatPercent(penalty)).withStyle(PENALTY_COLOR)).withStyle(TAG_BASE_COLOR);
    }

    static double readCastTimeReductionSafe(@Nullable LivingEntity entity) {
        if (entity != null && AttributeRegistry.CAST_TIME_REDUCTION.isPresent()) {
            double value = entity.getAttributeValue(AttributeRegistry.CAST_TIME_REDUCTION.get());
            if (Double.isFinite(value)) return value;
        }
        return 1.0D;
    }

    static String formatTicksAsTime(int ticks) {
        double value = Math.max(0, ticks) / 20.0D;
        String suffix = "s";
        if (value > 60.0D) {
            value /= 60.0D;
            suffix = "m";
        }
        double rounded2 = Math.rint(value * 100.0D) / 100.0D;
        if (Math.abs(rounded2 - Math.rint(rounded2)) <= 1.0E-4D) return String.format(Locale.ROOT, "%.0f%s", rounded2, suffix);
        double rounded1 = Math.rint(rounded2 * 10.0D) / 10.0D;
        if (Math.abs(rounded2 - rounded1) <= 1.0E-4D) return String.format(Locale.ROOT, "%.1f%s", rounded2, suffix);
        return String.format(Locale.ROOT, "%.2f%s", rounded2, suffix);
    }

    static String formatPercent(double ratio) {
        double pct = Math.max(0.0D, ratio) * 100.0D;
        double rounded1 = Math.rint(pct * 10.0D) / 10.0D;
        return Math.abs(rounded1 - Math.rint(rounded1)) <= 1.0E-4D
                ? String.format(Locale.ROOT, "%.0f%%", rounded1)
                : String.format(Locale.ROOT, "%.1f%%", rounded1);
    }

    private static int classifyLineKeys(@Nullable Component component) {
        if (component == null) return 0;
        int mask = 0;
        if (component.getContents() instanceof TranslatableContents translatable) {
            String key = translatable.getKey();
            if (KEY_CHANTED_TAG.equals(key) || KEY_NON_CHANTED_TAG.equals(key) || KEY_NON_CHANTED_TAG_ZERO.equals(key)) {
                return KEY_FLAG_BOOKBURNER;
            }
            if (IRONS_MANA_COST_KEY.equals(key) || IRONS_MANA_COST_PER_SEC_KEY.equals(key) || IRONS_COOLDOWN_KEY.equals(key)) {
                mask |= KEY_FLAG_ACTIVE_SPELL;
            } else if (IRONS_SCROLL_TOOLTIP_KEY.equals(key)) {
                mask |= KEY_FLAG_SCROLL_HEADER;
            }
        }
        List<Component> siblings = component.getSiblings();
        for (int i = 0, n = siblings.size(); i < n; i++) {
            int childMask = classifyLineKeys(siblings.get(i));
            if ((childMask & KEY_FLAG_BOOKBURNER) != 0) return KEY_FLAG_BOOKBURNER;
            mask |= childMask;
        }
        return mask;
    }

    private static int findScrollInsertIndex(List<Component> lines, int fallbackActiveIdx) {
        for (int i = 1, n = lines.size(); i < n; i++) {
            if ((classifyLineKeys(lines.get(i)) & KEY_FLAG_SCROLL_HEADER) != 0) {
                return (i > 1 && lines.get(i - 1).getSiblings().isEmpty() && lines.get(i - 1).getString().isEmpty())
                        ? i - 1 : i;
            }
        }
        return fallbackActiveIdx;
    }

    private static String extractLeadingSpaces(@Nullable Component component) {
        if (component == null) return "";
        String text = component.getString();
        int count = 0;
        while (count < text.length() && text.charAt(count) == ' ') count++;
        return count > 0 ? text.substring(0, count) : "";
    }
}
