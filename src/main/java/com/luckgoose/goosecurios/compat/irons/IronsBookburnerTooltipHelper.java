package com.luckgoose.goosecurios.compat.irons;

import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.item.Scroll;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/**
 * 焚书者的舌钉客户端法术 Tooltip 施法时间打标辅助类（仅在 {@code irons_spellbooks} 加载时由客户端 Mixin / 事件调用）。
 * <ul>
 *   <li>需吟唱法术（{@link CastType#LONG} 且基础吟唱 &gt; 0）：显示金色 {@code 瞬间施法} + {@code (2s吟唱 +90%)}，
 *       吟唱缩减逆转后的时间直接体现在括号内；增伤触及上限时以特殊亮紫色高亮数值；</li>
 *   <li>非吟唱法术（原生 {@link CastType#INSTANT}、{@link CastType#CONTINUOUS} 及 0 吟唱法术）：
 *       保留原施法方式并追加 {@code (非吟唱 -60%)}。</li>
 * </ul>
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
    private static final String IRONS_CAST_LONG_KEY = "tooltip.irons_spellbooks.cast_long";
    private static final String IRONS_CAST_CONTINUOUS_KEY = "tooltip.irons_spellbooks.cast_continuous";
    private static final String IRONS_SCROLL_TOOLTIP_KEY = "tooltip.irons_spellbooks.scroll_tooltip";
    private static final String IRONS_MANA_COST_KEY = "tooltip.irons_spellbooks.mana_cost";
    private static final String IRONS_MANA_COST_PER_SEC_KEY = "tooltip.irons_spellbooks.mana_cost_per_second";
    private static final String IRONS_COOLDOWN_KEY = "tooltip.irons_spellbooks.cooldown_length_seconds";
    private static final String IRONS_NONE_SPELL_ID = "irons_spellbooks:none";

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

    record ResolvedSpell(AbstractSpell spell, int effectiveLevel, boolean isScroll) {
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
            double rawCtr = readCastTimeReductionSafe(entity);
            int invertedTicks = BookburnerState.computeInvertedCastTimeTicks(rawBaseTicks, rawCtr, safeParams);
            return buildChantedCastTimeComponent(invertedTicks, safeParams);
        }
        if (spell == null && castType == CastType.LONG) {
            return Component.empty().append(
                    Component.translatable(IRONS_CAST_INSTANT_KEY).withStyle(CHANTED_INSTANT_COLOR));
        }
        return buildNonChantedCastTimeComponent(castType, castTime, safeParams);
    }

    /**
     * 构建需吟唱法术的施法时间行：{@code 瞬间施法 (2s吟唱 +90%)}。
     * 外层使用空根组件包裹已显式着色的子组件，避免调用方后续 {@code .withStyle(ChatFormatting.BLUE)} 覆盖配色。
     */
    public static MutableComponent buildChantedCastTimeComponent(int effectiveCastTicks,
                                                                 @Nullable BookburnerState.Params params) {
        BookburnerState.Params safeParams = params != null ? params : BookburnerState.Params.defaults();
        int safeTicks = Math.max(0, effectiveCastTicks);
        String timeStr = formatTicksAsTime(safeTicks);
        BookburnerState.CastTimeBonusInfo bonusInfo = BookburnerState.evaluateCastTimeBonus(safeTicks, safeParams);
        ChatFormatting bonusColor = bonusInfo.capped() ? BONUS_CAPPED_COLOR : BONUS_NORMAL_COLOR;
        MutableComponent bonusComponent = Component.literal("+" + formatPercent(bonusInfo.bonusRatio()))
                .withStyle(bonusColor);
        MutableComponent tag = Component.translatable(
                        KEY_CHANTED_TAG,
                        Component.literal(timeStr),
                        bonusComponent)
                .withStyle(TAG_BASE_COLOR);
        MutableComponent instant = Component.translatable(IRONS_CAST_INSTANT_KEY)
                .withStyle(CHANTED_INSTANT_COLOR);
        return Component.empty().append(instant).append(tag);
    }

    /**
     * 构建非吟唱法术（原生瞬发、持续引导或 0 吟唱法术）的施法时间行：
     * {@code 瞬间施法 (非吟唱 -60%)} / {@code 持续时间：5s (非吟唱 -60%)}。
     */
    public static MutableComponent buildNonChantedCastTimeComponent(CastType castType, String castTime,
                                                                    @Nullable BookburnerState.Params params) {
        BookburnerState.Params safeParams = params != null ? params : BookburnerState.Params.defaults();
        MutableComponent base = castType == CastType.CONTINUOUS
                ? Component.translatable(IRONS_CAST_CONTINUOUS_KEY, castTime).withStyle(NON_CHANTED_CAST_COLOR)
                : Component.translatable(IRONS_CAST_INSTANT_KEY).withStyle(NON_CHANTED_CAST_COLOR);
        MutableComponent tag = buildNonChantedTag(safeParams);
        return Component.empty().append(base).append(tag);
    }

    /**
     * 客户端 {@link ItemTooltipEvent}（{@code EventPriority.LOW}）跨版本兜底：
     * <ol>
     *   <li>若 {@code IronsTooltipsUtilsMixin} 已完成打标则直接跳过；</li>
     *   <li>若 Tooltip 中仍存在未改造的原版施法时间行（如更高版本 Iron's Spells 改写方法名），原地替换为打标版本；</li>
     *   <li>若 Iron's Spells 对原生 {@link CastType#INSTANT} 省略施法时间行，在对应位置补入 {@code 瞬间施法 (非吟唱 -60%)}。</li>
     * </ol>
     */
    public static void onItemTooltip(ItemTooltipEvent event) {
        onItemTooltip(event, event != null ? event.getEntity() : null);
    }

    public static void onItemTooltip(ItemTooltipEvent event, @Nullable LivingEntity fallbackViewer) {
        if (event == null || !BookburnerState.isClientLocalEquipped()) {
            return;
        }
        List<Component> tooltip = event.getToolTip();
        ItemStack stack = event.getItemStack();
        if (tooltip == null || tooltip.isEmpty() || stack == null || stack.isEmpty()) {
            return;
        }
        if (containsBookburnerTag(tooltip)) {
            return;
        }
        LivingEntity viewer = event.getEntity() != null ? event.getEntity() : fallbackViewer;
        ResolvedSpell resolved = resolveSpellSafe(stack, viewer, tooltip);
        if (resolved == null) {
            return;
        }
        applyTooltipFallback(tooltip, resolved.spell(), resolved.effectiveLevel(), viewer,
                resolved.isScroll(), BookburnerState.getClientParams());
    }

    static boolean applyTooltipFallback(List<Component> tooltip, AbstractSpell spell, int spellLevel,
                                        @Nullable LivingEntity entity, boolean isScroll,
                                        @Nullable BookburnerState.Params params) {
        if (tooltip == null || tooltip.isEmpty() || spell == null || containsBookburnerTag(tooltip)) {
            return false;
        }
        int existingCastIdx = findVanillaCastTimeLineIndex(tooltip);
        if (existingCastIdx >= 0) {
            Component existingLine = tooltip.get(existingCastIdx);
            String indent = extractLeadingSpaces(existingLine);
            if (indent.isEmpty()) {
                indent = " ";
            }
            String timeArg = extractFirstStringArg(existingLine);
            if (timeArg == null || timeArg.isEmpty()) {
                int ticks = spell.getCastType() == CastType.CONTINUOUS
                        ? Math.max(0, spell.getEffectiveCastTime(Math.max(1, spellLevel), entity))
                        : Math.max(0, spell.getCastTime(Math.max(1, spellLevel)));
                timeArg = formatTicksAsTime(ticks);
            }
            MutableComponent replacement = Component.literal(indent)
                    .append(formatCastTimeComponent(spell, spellLevel, entity, spell.getCastType(), timeArg, params));
            tooltip.set(existingCastIdx, replacement);
            return true;
        }
        if (spell.getCastType() == CastType.INSTANT) {
            int insertIdx = isScroll ? findScrollInsertIndex(tooltip) : findActiveInsertIndex(tooltip);
            if (insertIdx >= 0) {
                String indent = isScroll ? " " : extractLeadingSpaces(tooltip.get(insertIdx)) + " ";
                MutableComponent instantLine = Component.literal(indent)
                        .append(buildNonChantedCastTimeComponent(CastType.INSTANT, "0s", params));
                tooltip.add(insertIdx, instantLine);
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static ResolvedSpell resolveSpellSafe(ItemStack stack, @Nullable LivingEntity entity,
                                                  List<Component> tooltip) {
        boolean isScroll = isScrollItemSafe(stack);
        if (!isScroll && findActiveInsertIndex(tooltip) < 0 && findVanillaCastTimeLineIndex(tooltip) < 0) {
            return null;
        }
        ResolvedSpell fromContainer = resolveFromSpellContainer(stack, entity, isScroll);
        if (fromContainer != null) {
            return fromContainer;
        }
        if (!isScroll) {
            return resolveSelectedSpellFromManager(entity);
        }
        return null;
    }

    private static boolean isScrollItemSafe(ItemStack stack) {
        try {
            return stack.getItem() instanceof Scroll;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private static ResolvedSpell resolveFromSpellContainer(ItemStack stack, @Nullable LivingEntity entity,
                                                           boolean isScroll) {
        try {
            if (!ISpellContainer.isSpellContainer(stack)) {
                return null;
            }
            ISpellContainer container = ISpellContainer.get(stack);
            if (container == null || container.isEmpty()) {
                return null;
            }
            List<?> activeSpells = container.getActiveSpells();
            if (activeSpells == null || activeSpells.isEmpty()) {
                return null;
            }
            if (!isScroll && activeSpells.size() != 1) {
                return null;
            }
            return extractResolvedSpell(activeSpells.get(0), entity, isScroll);
        } catch (LinkageError | RuntimeException ignored) {
            return resolveFromSpellContainerReflective(stack, entity, isScroll);
        }
    }

    @Nullable
    private static ResolvedSpell resolveFromSpellContainerReflective(ItemStack stack, @Nullable LivingEntity entity,
                                                                     boolean isScroll) {
        try {
            Method isContainer = ISpellContainer.class.getMethod("isSpellContainer", ItemStack.class);
            if (!Boolean.TRUE.equals(isContainer.invoke(null, stack))) {
                return null;
            }
            Method getMethod = ISpellContainer.class.getMethod("get", ItemStack.class);
            Object container = getMethod.invoke(null, stack);
            if (container == null) {
                return null;
            }
            Method isEmpty = container.getClass().getMethod("isEmpty");
            if (Boolean.TRUE.equals(isEmpty.invoke(container))) {
                return null;
            }
            try {
                Method activeMethod = container.getClass().getMethod("getActiveSpells");
                Object activeObj = activeMethod.invoke(container);
                if (activeObj instanceof List<?> list && !list.isEmpty()) {
                    if (!isScroll && list.size() != 1) {
                        return null;
                    }
                    return extractResolvedSpell(list.get(0), entity, isScroll);
                }
            } catch (NoSuchMethodException ignored) {
            }
            if (!isScroll) {
                Method countMethod = container.getClass().getMethod("getActiveSpellCount");
                Object countObj = countMethod.invoke(container);
                if (!(countObj instanceof Integer count) || count != 1) {
                    return null;
                }
            }
            Method getAt = container.getClass().getMethod("getSpellAtIndex", int.class);
            return extractResolvedSpell(getAt.invoke(container, 0), entity, isScroll);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static ResolvedSpell resolveSelectedSpellFromManager(@Nullable LivingEntity entity) {
        try {
            Class<?> clientMagicData = Class.forName("io.redspace.ironsspellbooks.player.ClientMagicData");
            Object manager = clientMagicData.getMethod("getSpellSelectionManager").invoke(null);
            if (manager == null) {
                return null;
            }
            try {
                Object selected = manager.getClass().getMethod("getSelectedSpellData").invoke(manager);
                ResolvedSpell resolved = extractResolvedSpell(selected, entity, false);
                if (resolved != null) {
                    return resolved;
                }
            } catch (NoSuchMethodException ignored) {
            }
            try {
                Object selection = manager.getClass().getMethod("getSelection").invoke(manager);
                return extractResolvedSpell(selection, entity, false);
            } catch (NoSuchMethodException ignored) {
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    static ResolvedSpell extractResolvedSpell(@Nullable Object holder, @Nullable LivingEntity entity,
                                              boolean isScroll) {
        return extractResolvedSpell(holder, entity, isScroll, 0);
    }

    @Nullable
    private static ResolvedSpell extractResolvedSpell(@Nullable Object holder, @Nullable LivingEntity entity,
                                                      boolean isScroll, int depth) {
        if (holder == null || depth > 3) {
            return null;
        }
        try {
            if (holder instanceof SpellData spellData) {
                return wrapResolvedSpell(spellData.getSpell(), spellData.getLevel(), entity, isScroll);
            }
        } catch (LinkageError | RuntimeException ignored) {
        }
        try {
            Object spellObj = holder.getClass().getMethod("getSpell").invoke(holder);
            if (spellObj instanceof AbstractSpell spell) {
                Object lvlObj = holder.getClass().getMethod("getLevel").invoke(holder);
                int rawLvl = lvlObj instanceof Integer i ? i : 1;
                return wrapResolvedSpell(spell, rawLvl, entity, isScroll);
            }
        } catch (Throwable ignored) {
        }
        try {
            Object nested = holder.getClass().getMethod("spellData").invoke(holder);
            if (nested != null && nested != holder) {
                return extractResolvedSpell(nested, entity, isScroll, depth + 1);
            }
        } catch (Throwable ignored) {
        }
        try {
            Field spellDataField = holder.getClass().getField("spellData");
            Object nested = spellDataField.get(holder);
            if (nested != null && nested != holder) {
                return extractResolvedSpell(nested, entity, isScroll, depth + 1);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static ResolvedSpell wrapResolvedSpell(@Nullable AbstractSpell spell, int rawLevel,
                                                   @Nullable LivingEntity entity, boolean isScroll) {
        if (spell == null) {
            return null;
        }
        String spellId = spell.getSpellId();
        if (IRONS_NONE_SPELL_ID.equals(spellId)) {
            return null;
        }
        int effectiveLevel;
        try {
            effectiveLevel = spell.getLevelFor(rawLevel, entity);
        } catch (Throwable ignored) {
            effectiveLevel = rawLevel;
        }
        return new ResolvedSpell(spell, Math.max(1, effectiveLevel), isScroll);
    }

    private static MutableComponent buildNonChantedTag(BookburnerState.Params params) {
        double penalty = Math.max(0.0D, Math.min(1.0D, params.nonChantedDamagePenalty()));
        if (penalty <= 1.0E-5D) {
            return Component.translatable(KEY_NON_CHANTED_TAG_ZERO).withStyle(TAG_BASE_COLOR);
        }
        MutableComponent penaltyComponent = Component.literal("-" + formatPercent(penalty))
                .withStyle(PENALTY_COLOR);
        return Component.translatable(KEY_NON_CHANTED_TAG, penaltyComponent).withStyle(TAG_BASE_COLOR);
    }

    static double readCastTimeReductionSafe(@Nullable LivingEntity entity) {
        if (entity != null) {
            try {
                if (AttributeRegistry.CAST_TIME_REDUCTION.isPresent()) {
                    double value = entity.getAttributeValue(AttributeRegistry.CAST_TIME_REDUCTION.get());
                    if (Double.isFinite(value)) {
                        return value;
                    }
                }
            } catch (Throwable ignored) {
            }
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
        if (Math.abs(rounded2 - Math.rint(rounded2)) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.0f%s", rounded2, suffix);
        }
        double rounded1 = Math.rint(rounded2 * 10.0D) / 10.0D;
        if (Math.abs(rounded2 - rounded1) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.1f%s", rounded2, suffix);
        }
        return String.format(Locale.ROOT, "%.2f%s", rounded2, suffix);
    }

    static String formatPercent(double ratio) {
        double pct = Math.max(0.0D, ratio) * 100.0D;
        double rounded1 = Math.rint(pct * 10.0D) / 10.0D;
        if (Math.abs(rounded1 - Math.rint(rounded1)) <= 1.0E-4D) {
            return String.format(Locale.ROOT, "%.0f%%", rounded1);
        }
        return String.format(Locale.ROOT, "%.1f%%", rounded1);
    }

    private static boolean containsBookburnerTag(List<? extends Component> lines) {
        for (Component line : lines) {
            if (containsAnyTranslationKey(line, KEY_CHANTED_TAG, KEY_NON_CHANTED_TAG, KEY_NON_CHANTED_TAG_ZERO)) {
                return true;
            }
        }
        return false;
    }

    private static int findVanillaCastTimeLineIndex(List<? extends Component> lines) {
        for (int i = 1; i < lines.size(); i++) {
            if (containsAnyTranslationKey(lines.get(i),
                    IRONS_CAST_LONG_KEY, IRONS_CAST_CONTINUOUS_KEY, IRONS_CAST_INSTANT_KEY)) {
                return i;
            }
        }
        return -1;
    }

    private static int findScrollInsertIndex(List<Component> lines) {
        for (int i = 1; i < lines.size(); i++) {
            if (containsAnyTranslationKey(lines.get(i), IRONS_SCROLL_TOOLTIP_KEY)) {
                if (i > 1 && isBlankLine(lines.get(i - 1))) {
                    return i - 1;
                }
                return i;
            }
        }
        for (int i = 1; i < lines.size(); i++) {
            if (containsAnyTranslationKey(lines.get(i),
                    IRONS_MANA_COST_KEY, IRONS_MANA_COST_PER_SEC_KEY, IRONS_COOLDOWN_KEY)) {
                return i;
            }
        }
        return -1;
    }

    private static int findActiveInsertIndex(List<? extends Component> lines) {
        for (int i = 1; i < lines.size(); i++) {
            if (containsAnyTranslationKey(lines.get(i),
                    IRONS_MANA_COST_KEY, IRONS_MANA_COST_PER_SEC_KEY, IRONS_COOLDOWN_KEY)) {
                return i;
            }
        }
        return -1;
    }

    @Nullable
    private static String extractFirstStringArg(Component component) {
        if (component == null) {
            return null;
        }
        if (component.getContents() instanceof TranslatableContents translatable) {
            Object[] args = translatable.getArgs();
            if (args.length > 0 && args[0] != null) {
                return args[0] instanceof Component c ? c.getString() : args[0].toString();
            }
        }
        for (Component sibling : component.getSiblings()) {
            String found = extractFirstStringArg(sibling);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static String extractLeadingSpaces(@Nullable Component component) {
        if (component == null) {
            return "";
        }
        String text = component.getString();
        int count = 0;
        while (count < text.length() && text.charAt(count) == ' ') {
            count++;
        }
        return count > 0 ? text.substring(0, count) : "";
    }

    private static boolean isBlankLine(Component component) {
        return component != null && component.getSiblings().isEmpty() && component.getString().isEmpty();
    }

    private static boolean containsAnyTranslationKey(Component component, String... keys) {
        if (component == null) {
            return false;
        }
        if (component.getContents() instanceof TranslatableContents translatable) {
            String key = translatable.getKey();
            for (String candidate : keys) {
                if (candidate.equals(key)) {
                    return true;
                }
            }
        }
        for (Component sibling : component.getSiblings()) {
            if (containsAnyTranslationKey(sibling, keys)) {
                return true;
            }
        }
        return false;
    }
}
