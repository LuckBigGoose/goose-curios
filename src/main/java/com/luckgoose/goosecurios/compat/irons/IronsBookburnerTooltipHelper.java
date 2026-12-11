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

    /** 跨版本静态反射句柄缓存：启动/首次命中探测一次，彻底消除 60-240Hz Tooltip 渲染中的 Class.forName / getMethod / 异常控制流。 */
    private static volatile boolean clientManagerProbed;
    @Nullable
    private static java.lang.invoke.MethodHandle mhGetSpellSelectionManager;

    private static final class ManagerAccessors {
        @Nullable final java.lang.invoke.MethodHandle getSelectedSpellData;
        @Nullable final java.lang.invoke.MethodHandle getSelection;

        ManagerAccessors(@Nullable java.lang.invoke.MethodHandle getSelectedSpellData,
                         @Nullable java.lang.invoke.MethodHandle getSelection) {
            this.getSelectedSpellData = getSelectedSpellData;
            this.getSelection = getSelection;
        }
    }

    private static final ClassValue<ManagerAccessors> MANAGER_ACCESSORS = new ClassValue<>() {
        @Override
        protected ManagerAccessors computeValue(Class<?> type) {
            return new ManagerAccessors(
                    findZeroArgObjectMethod(type, "getSelectedSpellData"),
                    findZeroArgObjectMethod(type, "getSelection")
            );
        }
    };

    private static final class HolderAccessors {
        @Nullable final java.lang.invoke.MethodHandle getSpell;
        @Nullable final java.lang.invoke.MethodHandle getLevel;
        @Nullable final java.lang.invoke.MethodHandle spellDataMethod;
        @Nullable final java.lang.invoke.MethodHandle spellDataField;

        HolderAccessors(@Nullable java.lang.invoke.MethodHandle getSpell,
                        @Nullable java.lang.invoke.MethodHandle getLevel,
                        @Nullable java.lang.invoke.MethodHandle spellDataMethod,
                        @Nullable java.lang.invoke.MethodHandle spellDataField) {
            this.getSpell = getSpell;
            this.getLevel = getLevel;
            this.spellDataMethod = spellDataMethod;
            this.spellDataField = spellDataField;
        }
    }

    private static final ClassValue<HolderAccessors> HOLDER_ACCESSORS = new ClassValue<>() {
        @Override
        protected HolderAccessors computeValue(Class<?> type) {
            java.lang.invoke.MethodHandle getSpell = findZeroArgObjectMethod(type, "getSpell");
            java.lang.invoke.MethodHandle getLevel = getSpell != null ? findZeroArgObjectMethod(type, "getLevel") : null;
            java.lang.invoke.MethodHandle sdMethod = findZeroArgObjectMethod(type, "spellData");
            java.lang.invoke.MethodHandle sdField = null;
            if (sdMethod == null) {
                try {
                    Field f = type.getField("spellData");
                    f.setAccessible(true);
                    sdField = java.lang.invoke.MethodHandles.lookup().unreflectGetter(f)
                            .asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class));
                } catch (Throwable ignored) {
                }
            }
            return new HolderAccessors(getSpell, getLevel, sdMethod, sdField);
        }
    };

    private static volatile boolean containerStaticProbed;
    @Nullable
    private static java.lang.invoke.MethodHandle mhContainerIsSpellContainer;
    @Nullable
    private static java.lang.invoke.MethodHandle mhContainerGet;

    private static final class ContainerAccessors {
        @Nullable final java.lang.invoke.MethodHandle isEmpty;
        @Nullable final java.lang.invoke.MethodHandle getActiveSpells;
        @Nullable final java.lang.invoke.MethodHandle getActiveSpellCount;
        @Nullable final java.lang.invoke.MethodHandle getSpellAtIndex;

        ContainerAccessors(@Nullable java.lang.invoke.MethodHandle isEmpty,
                           @Nullable java.lang.invoke.MethodHandle getActiveSpells,
                           @Nullable java.lang.invoke.MethodHandle getActiveSpellCount,
                           @Nullable java.lang.invoke.MethodHandle getSpellAtIndex) {
            this.isEmpty = isEmpty;
            this.getActiveSpells = getActiveSpells;
            this.getActiveSpellCount = getActiveSpellCount;
            this.getSpellAtIndex = getSpellAtIndex;
        }
    }

    private static final ClassValue<ContainerAccessors> CONTAINER_ACCESSORS = new ClassValue<>() {
        @Override
        protected ContainerAccessors computeValue(Class<?> type) {
            java.lang.invoke.MethodHandle getAt = null;
            try {
                Method m = type.getMethod("getSpellAtIndex", int.class);
                m.setAccessible(true);
                getAt = java.lang.invoke.MethodHandles.lookup().unreflect(m)
                        .asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class, int.class));
            } catch (Throwable ignored) {
            }
            return new ContainerAccessors(
                    findZeroArgObjectMethod(type, "isEmpty"),
                    findZeroArgObjectMethod(type, "getActiveSpells"),
                    findZeroArgObjectMethod(type, "getActiveSpellCount"),
                    getAt
            );
        }
    };

    @Nullable
    private static java.lang.invoke.MethodHandle findZeroArgObjectMethod(Class<?> type, String name) {
        try {
            Method m = type.getMethod(name);
            m.setAccessible(true);
            return java.lang.invoke.MethodHandles.lookup().unreflect(m)
                    .asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class));
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static java.lang.invoke.MethodHandle getSpellSelectionManagerHandle() {
        if (!clientManagerProbed) {
            try {
                Class<?> clientMagicData = Class.forName("io.redspace.ironsspellbooks.player.ClientMagicData");
                Method m = clientMagicData.getMethod("getSpellSelectionManager");
                mhGetSpellSelectionManager = java.lang.invoke.MethodHandles.publicLookup().unreflect(m)
                        .asType(java.lang.invoke.MethodType.methodType(Object.class));
            } catch (Throwable ignored) {
                mhGetSpellSelectionManager = null;
            }
            clientManagerProbed = true;
        }
        return mhGetSpellSelectionManager;
    }

    private static void ensureContainerStaticHandles() {
        if (containerStaticProbed) {
            return;
        }
        try {
            Method isC = ISpellContainer.class.getMethod("isSpellContainer", ItemStack.class);
            mhContainerIsSpellContainer = java.lang.invoke.MethodHandles.publicLookup().unreflect(isC)
                    .asType(java.lang.invoke.MethodType.methodType(Object.class, ItemStack.class));
            Method getM = ISpellContainer.class.getMethod("get", ItemStack.class);
            mhContainerGet = java.lang.invoke.MethodHandles.publicLookup().unreflect(getM)
                    .asType(java.lang.invoke.MethodType.methodType(Object.class, ItemStack.class));
        } catch (Throwable ignored) {
            mhContainerIsSpellContainer = null;
            mhContainerGet = null;
        }
        containerStaticProbed = true;
    }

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
        try {
            List<Component> tooltip = event.getToolTip();
            ItemStack stack = event.getItemStack();
            if (tooltip == null || tooltip.isEmpty() || stack == null || stack.isEmpty()) {
                return;
            }
            boolean isScroll = isScrollItemSafe(stack);
            // 单遍无 varargs 扫描：同时定位已有打标、原版施法时间行与活跃法术插入点，非铁魔法物品零分配快速退出
            int existingCastIdx = -1;
            int activeInsertIdx = -1;
            for (int i = 0, n = tooltip.size(); i < n; i++) {
                int mask = classifyLineKeys(tooltip.get(i));
                if ((mask & KEY_FLAG_BOOKBURNER) != 0) {
                    return;
                }
                if (i >= 1) {
                    if (existingCastIdx < 0 && (mask & KEY_FLAG_VANILLA_CAST) != 0) {
                        existingCastIdx = i;
                    }
                    if (activeInsertIdx < 0 && (mask & KEY_FLAG_ACTIVE_SPELL) != 0) {
                        activeInsertIdx = i;
                    }
                }
            }
            if (!isScroll && activeInsertIdx < 0 && existingCastIdx < 0) {
                return;
            }
            LivingEntity viewer = event.getEntity() != null ? event.getEntity() : fallbackViewer;
            ResolvedSpell resolved = resolveSpellAfterScan(stack, viewer, isScroll);
            if (resolved == null) {
                return;
            }
            applyTooltipFallbackScanned(tooltip, resolved.spell(), resolved.effectiveLevel(), viewer,
                    resolved.isScroll(), BookburnerState.getClientParams(), existingCastIdx, activeInsertIdx);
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
        int existingCastIdx = -1;
        int activeInsertIdx = -1;
        for (int i = 0, n = tooltip.size(); i < n; i++) {
            int mask = classifyLineKeys(tooltip.get(i));
            if ((mask & KEY_FLAG_BOOKBURNER) != 0) {
                return false;
            }
            if (i >= 1) {
                if (existingCastIdx < 0 && (mask & KEY_FLAG_VANILLA_CAST) != 0) {
                    existingCastIdx = i;
                }
                if (activeInsertIdx < 0 && (mask & KEY_FLAG_ACTIVE_SPELL) != 0) {
                    activeInsertIdx = i;
                }
            }
        }
        return applyTooltipFallbackScanned(tooltip, spell, spellLevel, entity, isScroll, params, existingCastIdx, activeInsertIdx);
    }

    private static boolean applyTooltipFallbackScanned(List<Component> tooltip, AbstractSpell spell, int spellLevel,
                                                       @Nullable LivingEntity entity, boolean isScroll,
                                                       @Nullable BookburnerState.Params params,
                                                       int existingCastIdx, int activeInsertIdx) {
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
            int insertIdx = isScroll ? findScrollInsertIndex(tooltip, activeInsertIdx) : activeInsertIdx;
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
    private static ResolvedSpell resolveSpellAfterScan(ItemStack stack, @Nullable LivingEntity entity,
                                                       boolean isScroll) {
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
        ensureContainerStaticHandles();
        if (mhContainerIsSpellContainer == null || mhContainerGet == null) {
            return null;
        }
        try {
            if (!Boolean.TRUE.equals(mhContainerIsSpellContainer.invokeExact(stack))) {
                return null;
            }
            Object container = mhContainerGet.invokeExact(stack);
            if (container == null) {
                return null;
            }
            ContainerAccessors acc = CONTAINER_ACCESSORS.get(container.getClass());
            if (acc.isEmpty != null && Boolean.TRUE.equals(acc.isEmpty.invokeExact(container))) {
                return null;
            }
            if (acc.getActiveSpells != null) {
                Object activeObj = acc.getActiveSpells.invokeExact(container);
                if (activeObj instanceof List<?> list && !list.isEmpty()) {
                    if (!isScroll && list.size() != 1) {
                        return null;
                    }
                    return extractResolvedSpell(list.get(0), entity, isScroll);
                }
            }
            if (!isScroll && acc.getActiveSpellCount != null) {
                Object countObj = acc.getActiveSpellCount.invokeExact(container);
                if (!(countObj instanceof Integer count) || count != 1) {
                    return null;
                }
            }
            if (acc.getSpellAtIndex != null) {
                return extractResolvedSpell(acc.getSpellAtIndex.invokeExact(container, 0), entity, isScroll);
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static ResolvedSpell resolveSelectedSpellFromManager(@Nullable LivingEntity entity) {
        java.lang.invoke.MethodHandle getManager = getSpellSelectionManagerHandle();
        if (getManager == null) {
            return null;
        }
        try {
            Object manager = getManager.invokeExact();
            if (manager == null) {
                return null;
            }
            ManagerAccessors acc = MANAGER_ACCESSORS.get(manager.getClass());
            if (acc.getSelectedSpellData != null) {
                Object selected = acc.getSelectedSpellData.invokeExact(manager);
                ResolvedSpell resolved = extractResolvedSpell(selected, entity, false);
                if (resolved != null) {
                    return resolved;
                }
            }
            if (acc.getSelection != null) {
                Object selection = acc.getSelection.invokeExact(manager);
                return extractResolvedSpell(selection, entity, false);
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
        HolderAccessors acc = HOLDER_ACCESSORS.get(holder.getClass());
        if (acc.getSpell != null) {
            try {
                Object spellObj = acc.getSpell.invokeExact(holder);
                if (spellObj instanceof AbstractSpell spell) {
                    Object lvlObj = acc.getLevel != null ? acc.getLevel.invokeExact(holder) : null;
                    int rawLvl = lvlObj instanceof Integer i ? i : 1;
                    return wrapResolvedSpell(spell, rawLvl, entity, isScroll);
                }
            } catch (Throwable ignored) {
            }
        }
        if (acc.spellDataMethod != null) {
            try {
                Object nested = acc.spellDataMethod.invokeExact(holder);
                if (nested != null && nested != holder) {
                    return extractResolvedSpell(nested, entity, isScroll, depth + 1);
                }
            } catch (Throwable ignored) {
            }
        }
        if (acc.spellDataField != null) {
            try {
                Object nested = acc.spellDataField.invokeExact(holder);
                if (nested != null && nested != holder) {
                    return extractResolvedSpell(nested, entity, isScroll, depth + 1);
                }
            } catch (Throwable ignored) {
            }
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

    private static final int KEY_FLAG_BOOKBURNER = 1 << 0;
    private static final int KEY_FLAG_VANILLA_CAST = 1 << 1;
    private static final int KEY_FLAG_ACTIVE_SPELL = 1 << 2;
    private static final int KEY_FLAG_SCROLL_HEADER = 1 << 3;

    private static int classifyLineKeys(@Nullable Component component) {
        if (component == null) {
            return 0;
        }
        int mask = 0;
        if (component.getContents() instanceof TranslatableContents translatable) {
            String key = translatable.getKey();
            if (KEY_CHANTED_TAG.equals(key)
                    || KEY_NON_CHANTED_TAG.equals(key)
                    || KEY_NON_CHANTED_TAG_ZERO.equals(key)) {
                return KEY_FLAG_BOOKBURNER;
            }
            if (IRONS_CAST_LONG_KEY.equals(key)
                    || IRONS_CAST_CONTINUOUS_KEY.equals(key)
                    || IRONS_CAST_INSTANT_KEY.equals(key)) {
                mask |= KEY_FLAG_VANILLA_CAST;
            } else if (IRONS_MANA_COST_KEY.equals(key)
                    || IRONS_MANA_COST_PER_SEC_KEY.equals(key)
                    || IRONS_COOLDOWN_KEY.equals(key)) {
                mask |= KEY_FLAG_ACTIVE_SPELL;
            } else if (IRONS_SCROLL_TOOLTIP_KEY.equals(key)) {
                mask |= KEY_FLAG_SCROLL_HEADER;
            }
        }
        List<Component> siblings = component.getSiblings();
        for (int i = 0, n = siblings.size(); i < n; i++) {
            int childMask = classifyLineKeys(siblings.get(i));
            if ((childMask & KEY_FLAG_BOOKBURNER) != 0) {
                return KEY_FLAG_BOOKBURNER;
            }
            mask |= childMask;
        }
        return mask;
    }

    private static int findScrollInsertIndex(List<Component> lines, int fallbackActiveIdx) {
        for (int i = 1, n = lines.size(); i < n; i++) {
            if ((classifyLineKeys(lines.get(i)) & KEY_FLAG_SCROLL_HEADER) != 0) {
                if (i > 1 && isBlankLine(lines.get(i - 1))) {
                    return i - 1;
                }
                return i;
            }
        }
        return fallbackActiveIdx;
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
}
