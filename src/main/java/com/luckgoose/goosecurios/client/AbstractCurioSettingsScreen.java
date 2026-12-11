package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.network.CurioSettingsUpdatePacket;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.util.BitmaskSettings;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.luckgoose.goosecurios.client.TacticalUiDraw.*;

/**
 * 统一双翼 3D 战术悬浮卡片饰品设置基类（邦德/见切/千面戏谱共享布局、投影、动画、滚轮、滚动条与实时同步）。
 */
abstract class AbstractCurioSettingsScreen extends Screen {

    record Theme(
            int cardBg, int cardBgTop, int cardBorder, int cardBevel, int divider,
            int rowBg, int rowHover, int slotBg, int btnBg, int btnHover,
            int accent, int accentSoft, int accentText, int complete, int completeSoft,
            int profileCustomColor, int mutedOverride, int text, int muted, int dim, int ledEmpty,
            int backdropTop, int backdropBottom, int bgGlow, int syncPulseLow,
            int activeRowBorder, int mutedTrackBg, int glyphEmpty
    ) {}

    record OptionDef(
            String code, String labelKey, String hintKey, int categoryTab,
            int bitIndex, boolean defaultValue, boolean controlledByMaster, int accentColor,
            Component labelComponent, Component hintComponent
    ) {
        static OptionDef of(String prefix, String code, String labelKey, String hintKey, int categoryTab,
                            int bitIndex, boolean defaultValue, boolean controlledByMaster, int accentColor) {
            return new OptionDef(code, labelKey, hintKey, categoryTab, bitIndex, defaultValue, controlledByMaster,
                    accentColor, Component.translatable(prefix + labelKey), Component.translatable(prefix + hintKey));
        }
    }

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private record RowLayout(int optionIndex, OptionDef option, int y, int height) {}

    protected final Screen parent;
    protected final ItemStack stack;
    protected final AbstractContainerMenu menu;
    protected final Slot slot;
    protected final int serverSlotIndex;
    private final TacticalPanelTarget panelTarget = new TacticalPanelTarget();

    private final Theme theme;
    private final String prefix;
    private final String itemLangKey;
    private final String coreBadge;
    private final String[] navTitleKeys;
    private final String[] navSubCodes;
    private final int[][] navGlyphs;
    private final BitmaskSettings schema;
    private final CurioSettingsUpdatePacket.Kind packetKind;
    private final Class<? extends Item> itemClass;
    private final OptionDef[] options;
    private final int masterOptionIndex;

    private int tab;
    private boolean use3D = true;
    private boolean spacious = true;
    private int stageW;
    private int topX, topY, topW, topH;
    private int leftX, coreY, leftW, coreH;
    private int navTopY, navCardH, navGap;
    private int mainX, mainY, mainW, mainH;
    int listTop, listBottom;
    private int totalContentHeight;
    double scroll;
    private double scrollTarget;
    private boolean draggingScrollbar;

    private Rect resetButtonRect = new Rect(0, 0, 0, 0);
    private final List<RowLayout> visibleRows = new ArrayList<>();

    private float elapsedSeconds;
    private float tabTransition = 1.0F;
    private float activeRatioAnim;
    private final float[] navHoverAnim = new float[4];
    private final float[] navActiveAnim = {1.0F, 0.0F, 0.0F, 0.0F};
    private final float[] rowHoverAnim;
    private final float[] toggleAnim;
    private final boolean[] cachedOptionEnabled;
    private int cachedEffectiveEnabledCount;
    private boolean cachedDefaultProfile;
    private float resetHoverAnim;
    private float tiltOffsetX;
    private float tiltOffsetY;
    private long lastFrameNanos;
    private boolean enteredOnce;

    private TacticalPanelProjection topProjection;
    private TacticalPanelProjection coreProjection;
    private final TacticalPanelProjection[] navProjections = new TacticalPanelProjection[4];
    private TacticalPanelProjection mainProjection;

    protected AbstractCurioSettingsScreen(
            Screen parent, AbstractContainerMenu menu, Slot slot, int serverSlotIndex,
            Theme theme, String prefix, String itemLangKey, String coreBadge,
            String[] navTitleKeys, String[] navSubCodes, int[][] navGlyphs,
            BitmaskSettings schema, CurioSettingsUpdatePacket.Kind packetKind,
            Class<? extends Item> itemClass, OptionDef[] options, int masterOptionIndex) {
        super(Component.translatable(itemLangKey));
        this.parent = parent;
        this.menu = menu;
        this.slot = slot;
        this.serverSlotIndex = serverSlotIndex;
        this.theme = theme;
        this.prefix = prefix;
        this.itemLangKey = itemLangKey;
        this.coreBadge = coreBadge;
        this.navTitleKeys = navTitleKeys;
        this.navSubCodes = navSubCodes;
        this.navGlyphs = navGlyphs;
        this.schema = schema;
        this.packetKind = packetKind;
        this.itemClass = itemClass;
        this.options = options;
        this.masterOptionIndex = masterOptionIndex;
        this.rowHoverAnim = new float[options.length];
        this.toggleAnim = new float[options.length];
        this.cachedOptionEnabled = new boolean[options.length];

        ItemStack source = slot != null ? slot.getItem() : ItemStack.EMPTY;
        this.stack = source != null ? source.copy() : ItemStack.EMPTY;
        if (!this.stack.isEmpty()) {
            schema.writeDefaultsIfMissing(this.stack);
        }
        refreshOptionCache();
        for (int i = 0; i < options.length; i++) {
            toggleAnim[i] = cachedOptionEnabled[i] ? 1.0F : 0.0F;
        }
        activeRatioAnim = options.length > 0 ? (float) cachedEffectiveEnabledCount / options.length : 0.0F;
    }

    ItemStack getConfiguredStack() { return stack; }

    protected void onClientSettingsChanged(int mask) {}

    private void refreshOptionCache() {
        boolean def = true;
        int mask = stack.isEmpty() ? schema.defaultMask() : schema.maskOf(stack);
        for (int i = 0; i < options.length; i++) {
            boolean on = (mask & (1 << options[i].bitIndex())) != 0;
            cachedOptionEnabled[i] = on;
            if (on != options[i].defaultValue()) {
                def = false;
            }
        }
        boolean masterOn = masterOptionIndex < 0 || cachedOptionEnabled[masterOptionIndex];
        int active = 0;
        for (int i = 0; i < options.length; i++) {
            if (cachedOptionEnabled[i] && (!options[i].controlledByMaster() || masterOn)) {
                active++;
            }
        }
        cachedEffectiveEnabledCount = active;
        cachedDefaultProfile = def;
    }

    @Override
    protected void init() {
        clearWidgets();
        computeLayout();
        if (!enteredOnce) {
            enteredOnce = true;
            elapsedSeconds = 0.0F;
            tabTransition = 1.0F;
            activeRatioAnim = 0.0F;
            lastFrameNanos = 0L;
        }
        rebuildRows();
        rebuildProjections();
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void computeLayout() {
        use3D = width >= 430 && height >= 230;
        spacious = width >= 540 && height >= 300;
        int outerPadX = spacious ? 28 : 16;
        int outerPadY = spacious ? 22 : 14;
        stageW = Math.min(548, Math.max(250, width - outerPadX * 2));
        int stageH = Math.min(316, Math.max(168, height - outerPadY * 2));
        int stageLeft = (width - stageW) / 2;
        int stageTop = (height - stageH) / 2;

        topH = 34;
        topW = Math.min(stageW, Math.max(232, stageW * 58 / 100));
        topX = stageLeft;
        topY = stageTop;

        int topGap = stageH >= 275 ? 16 : stageH >= 225 ? 11 : 7;
        int bodyTop = topY + topH + topGap;
        int bodyH = Math.max(110, stageH - topH - topGap);
        int colGap = spacious ? 24 : use3D ? 16 : 8;
        leftW = Math.min(144, Math.max(106, stageW * 26 / 100));
        leftX = stageLeft;
        coreY = bodyTop;

        int coreGap = bodyH >= 225 ? 13 : bodyH >= 180 ? 9 : 5;
        navGap = bodyH >= 225 ? 8 : bodyH >= 180 ? 6 : 3;
        int minNavTotal = 4 * 16 + 3 * navGap;
        coreH = Math.min(82, Math.max(46, Math.min(bodyH * 34 / 100, bodyH - minNavTotal - coreGap)));

        navTopY = coreY + coreH + coreGap;
        int availNavH = Math.max(64, (coreY + bodyH) - navTopY);
        navCardH = Math.min(31, Math.max(15, (availNavH - navGap * 3) / 4));

        mainX = leftX + leftW + colGap;
        mainY = bodyTop;
        mainW = Math.max(136, stageW - leftW - colGap);
        mainH = bodyH;

        listTop = 49;
        listBottom = Math.max(listTop, mainH - 18);

        int resetW = Math.max(48, font.width(Component.translatable(prefix + "reset")) + 12);
        resetButtonRect = new Rect(mainW - 10 - resetW, 17, resetW, 15);
    }

    private void rebuildRows() {
        visibleRows.clear();
        int rowH = spacious ? 32 : 28;
        int rowGap = spacious ? 5 : 4;
        int y = 1;
        for (int i = 0; i < options.length; i++) {
            if (tab == 0 || options[i].categoryTab() == tab) {
                visibleRows.add(new RowLayout(i, options[i], y, rowH));
                y += rowH + rowGap;
            }
        }
        totalContentHeight = Math.max(0, y - (visibleRows.isEmpty() ? 0 : rowGap) + 2);
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    static List<OptionDef> filterOptionsForTab(OptionDef[] all, int tab) {
        List<OptionDef> res = new ArrayList<>();
        for (OptionDef opt : all) {
            if (tab == 0 || opt.categoryTab() == tab) {
                res.add(opt);
            }
        }
        return List.copyOf(res);
    }

    private void rebuildProjections() {
        float focal = Math.max(360.0F, Math.max(stageW, 340) * 1.08F);
        float baseLeftYaw = use3D ? 10.0F + tiltOffsetX : 0.0F;
        float baseMainYaw = use3D ? -6.5F + tiltOffsetX : 0.0F;
        float basePitch = use3D ? 1.1F + tiltOffsetY : 0.0F;

        float topIn = entranceCurve(0.00F);
        topProjection = TacticalPanelProjection.reuseOrCreate(topProjection, width, height,
                topX - (1.0F - topIn) * 18.0F, topY - (1.0F - topIn) * 6.0F,
                topW, topH, 1.0F, 0.5F, baseLeftYaw + (use3D ? (1.0F - topIn) * 8.0F : 0.0F), basePitch, focal);

        float coreIn = entranceCurve(0.04F);
        coreProjection = TacticalPanelProjection.reuseOrCreate(coreProjection, width, height,
                leftX - (1.0F - coreIn) * 20.0F, coreY,
                leftW, coreH, 1.0F, 0.5F, baseLeftYaw + (use3D ? (1.0F - coreIn) * 8.0F : 0.0F), basePitch, focal);

        int backY = Math.max(navTopY + 3 * (navCardH + navGap), coreY + mainH - navCardH);
        for (int i = 0; i < 4; i++) {
            int y = i == 3 ? backY : navTopY + i * (navCardH + navGap);
            float navIn = entranceCurve(0.08F + i * 0.035F);
            float slideRight = navHoverAnim[i] * 3.0F + navActiveAnim[i] * 4.5F;
            float navYaw = baseLeftYaw
                    + (use3D ? (1.0F - navIn) * 9.0F - navHoverAnim[i] * 1.4F - navActiveAnim[i] * 1.6F : 0.0F);
            navProjections[i] = TacticalPanelProjection.reuseOrCreate(navProjections[i], width, height,
                    leftX - (1.0F - navIn) * 22.0F + slideRight, y, leftW, navCardH, 1.0F, 0.5F, navYaw, basePitch, focal);
        }

        float mainIn = entranceCurve(0.05F);
        float tabEase = easeOutCubic(tabTransition);
        float mainYaw = baseMainYaw - (use3D ? (1.0F - mainIn) * 8.0F + (1.0F - tabEase) * 5.0F : 0.0F);
        mainProjection = TacticalPanelProjection.reuseOrCreate(mainProjection, width, height,
                mainX + (1.0F - mainIn) * 24.0F + (1.0F - tabEase) * 10.0F,
                mainY + (1.0F - tabEase) * 7.0F, mainW, mainH, 0.0F, 0.5F, mainYaw, basePitch, focal);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.player.containerMenu != menu
                || slot == null || !itemClass.isInstance(slot.getItem().getItem())) {
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float dt = updateMotion(mouseX, mouseY);
        rebuildProjections();

        graphics.fillGradient(0, 0, width, height, theme.backdropTop(), theme.backdropBottom());
        int bgGlowW = Math.min(width, stageW + 140);
        int bgGlowX = (width - bgGlowW) / 2;
        graphics.fillGradient(bgGlowX, Math.max(0, topY - 24), bgGlowX + bgGlowW,
                Math.min(height, mainY + mainH + 24), theme.bgGlow(), 0x00000000);

        TacticalPanelProjection.LocalPoint mainLocal = mainProjection.hitTest(mouseX, mouseY);
        int localMx = mainLocal != null ? (int) mainLocal.x() : -10000;
        int localMy = mainLocal != null ? (int) mainLocal.y() : -10000;

        float fast = 1.0F - (float) Math.exp(-dt * 16.0F);
        resetHoverAnim = approach(resetHoverAnim, resetButtonRect.contains(localMx, localMy) ? 1.0F : 0.0F, fast, 1.0E-3F);

        int hoveredRowIndex = -1;
        if (localMx >= 8 && localMx < mainW - 10 && localMy >= listTop && localMy < listBottom) {
            double contentY = localMy - listTop + scroll;
            for (RowLayout row : visibleRows) {
                if (contentY >= row.y() && contentY < row.y() + row.height()) {
                    hoveredRowIndex = row.optionIndex();
                    break;
                }
            }
        }
        for (int i = 0; i < rowHoverAnim.length; i++) {
            rowHoverAnim[i] = approach(rowHoverAnim[i], i == hoveredRowIndex ? 1.0F : 0.0F, fast, 1.0E-3F);
        }

        final int hoveredRow = hoveredRowIndex;
        panelTarget.beginFrame(graphics, minecraft, use3D);
        try {
            panelTarget.renderCard(graphics, minecraft, width, height, topProjection,
                    -4.0F, 6.0F, 0.94F * entranceCurve(0.00F), use3D,
                    (ox, oy) -> drawTopIdentityCard(graphics, ox, oy));
            panelTarget.renderCard(graphics, minecraft, width, height, coreProjection,
                    -5.0F, 7.0F, 0.94F * entranceCurve(0.04F), use3D,
                    (ox, oy) -> drawCoreCard(graphics, ox, oy, hoveredRow));
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                panelTarget.renderCard(graphics, minecraft, width, height, navProjections[i],
                        -4.0F, 6.0F, 0.93F * entranceCurve(0.08F + i * 0.035F), use3D,
                        (ox, oy) -> drawNavCard(graphics, ox, oy, idx));
            }
            float mainAlpha = 0.95F * entranceCurve(0.05F) * (0.35F + 0.65F * easeOutCubic(tabTransition));
            panelTarget.renderCard(graphics, minecraft, width, height, mainProjection,
                    6.0F, 8.0F, mainAlpha, use3D,
                    (ox, oy) -> drawMainCard(graphics, ox, oy));
        } finally {
            panelTarget.endFrame(minecraft);
        }
    }

    private float updateMotion(int mouseX, int mouseY) {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016F : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        lastFrameNanos = now;
        elapsedSeconds += dt;
        tabTransition = Math.min(1.0F, tabTransition + dt / 0.24F);

        int hoveredNav = -1;
        for (int i = 0; i < 4; i++) {
            if (navProjections[i] != null && navProjections[i].hitTest(mouseX, mouseY) != null) {
                hoveredNav = i;
                break;
            }
        }
        float smooth = 1.0F - (float) Math.exp(-dt * 12.0F);
        float fast = 1.0F - (float) Math.exp(-dt * 16.0F);
        float targetX = use3D && width > 0 ? Mth.clamp(((float) mouseX / width - 0.5F) * 2.0F, -1.0F, 1.0F) * 2.2F : 0.0F;
        float targetY = use3D && height > 0 ? Mth.clamp(((float) mouseY / height - 0.5F) * 2.0F, -1.0F, 1.0F) * -1.4F : 0.0F;
        tiltOffsetX = approach(tiltOffsetX, targetX, smooth, 1.0E-3F);
        tiltOffsetY = approach(tiltOffsetY, targetY, smooth, 1.0E-3F);

        for (int i = 0; i < 4; i++) {
            navHoverAnim[i] = approach(navHoverAnim[i], hoveredNav == i ? 1.0F : 0.0F, fast, 1.0E-3F);
            navActiveAnim[i] = approach(navActiveAnim[i], (i < 3 && tab == i) ? 1.0F : 0.0F, smooth, 1.0E-3F);
        }
        for (int i = 0; i < options.length; i++) {
            toggleAnim[i] = approach(toggleAnim[i], cachedOptionEnabled[i] ? 1.0F : 0.0F, fast, 0.004F);
        }
        float targetRatio = options.length > 0 ? (float) cachedEffectiveEnabledCount / options.length : 0.0F;
        activeRatioAnim = approach(activeRatioAnim, targetRatio, 1.0F - (float) Math.exp(-dt * 8.0F), 5.0E-4F);

        if (!draggingScrollbar) {
            scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
            scroll += (scrollTarget - scroll) * fast;
            if (Math.abs(scrollTarget - scroll) < 0.15D) {
                scroll = scrollTarget;
            }
        }
        return dt;
    }

    private void drawTopIdentityCard(GuiGraphics g, int ox, int oy) {
        drawFrame(g, ox, oy, topW, topH, true);
        if (!stack.isEmpty()) {
            g.renderItem(stack, ox + 8, oy + 3);
        }
        drawFitted(g, font, Component.translatable(itemLangKey), ox + 28, oy + 7, topW - 36, theme.text());
        g.fill(ox + 8, oy + 21, ox + topW - 10, oy + 22, theme.divider());

        String holder = minecraft != null && minecraft.player != null ? minecraft.player.getName().getString() : "-";
        String slotTag = formatSlotTag();
        String syncTag = "SYNC // LIVE";
        float pulse = 0.70F + 0.30F * (float) Math.sin(elapsedSeconds * 3.5F);
        int syncColor = lerpColor(theme.syncPulseLow(), theme.accent(), pulse);

        int infoY = oy + 24;
        int syncW = scaledWidth(font, syncTag, 0.72F);
        drawIdentityMeta(g, ox + 8, infoY, Math.max(20, topW - 18 - syncW - 10), holder, slotTag, 0.72F);
        int dotX = ox + topW - 8 - syncW - 6;
        g.fill(dotX, infoY + 1, dotX + 3, infoY + 4, syncColor);
        drawScaledString(g, font, syncTag, ox + topW - 8 - syncW, infoY, syncColor, 0.72F);
    }

    private void drawIdentityMeta(GuiGraphics g, int x, int y, int maxWidth, String holder, String slotTag, float scale) {
        String holderLabel = "HOLDER", slotLabel = "SLOT", sep = " // ";
        int holderLabelW = scaledWidth(font, holderLabel, scale);
        int slotLabelW = scaledWidth(font, slotLabel, scale);
        int sepW = scaledWidth(font, sep, scale);
        int cursor = x, maxRight = x + maxWidth;
        if (cursor + holderLabelW <= maxRight) {
            drawScaledString(g, font, holderLabel, cursor, y, theme.accent(), scale);
            cursor += holderLabelW;
        }
        if (cursor + sepW <= maxRight) {
            drawScaledString(g, font, sep, cursor, y, theme.dim(), scale);
            cursor += sepW;
        }
        int slotBlockMin = 7 + slotLabelW + sepW + Math.min(scaledWidth(font, slotTag, scale), 34);
        int holderBudget = Math.max(12, maxRight - cursor - slotBlockMin);
        int holderNatural = scaledWidth(font, holder, scale);
        if (holderNatural <= holderBudget) {
            drawScaledString(g, font, holder, cursor, y, theme.text(), scale);
            cursor += holderNatural;
        } else {
            drawScaledFitted(g, font, holder, cursor, y, holderBudget, theme.text(), scale);
            cursor += holderBudget;
        }
        cursor += 7;
        if (cursor + slotLabelW >= maxRight) return;
        drawScaledString(g, font, slotLabel, cursor, y, theme.accent(), scale);
        cursor += slotLabelW;
        if (cursor + sepW >= maxRight) return;
        drawScaledString(g, font, sep, cursor, y, theme.dim(), scale);
        cursor += sepW;
        if (maxRight - cursor > 4) {
            drawScaledFitted(g, font, slotTag, cursor, y, maxRight - cursor, theme.text(), scale);
        }
    }

    private String formatSlotTag() {
        if (slot instanceof CurioSlot curioSlot) {
            return "CURIOS:" + curioSlot.getIdentifier().toUpperCase(Locale.ROOT) + "[" + curioSlot.getSlotIndex() + "]";
        }
        if (slot != null && slot.container instanceof Inventory) {
            return "INV[" + slot.getContainerSlot() + "]";
        }
        return "SLOT[" + (slot != null ? slot.index : 0) + "]";
    }

    private void drawCoreCard(GuiGraphics g, int ox, int oy, int hoveredRowIndex) {
        drawFrame(g, ox, oy, leftW, coreH, true);
        drawAccentBadge(g, font, ox, oy, coreBadge, theme.accent(), theme.accentText());

        int labelY = oy + 19;
        drawScaledString(g, font, Component.translatable(prefix + "active_label").getString(), ox + 9, labelY, theme.muted(), 0.78F);
        String profileLabel = Component.translatable(prefix + "profile_label").getString();
        drawScaledString(g, font, profileLabel, ox + leftW - 9 - scaledWidth(font, profileLabel, 0.78F), labelY, theme.muted(), 0.78F);

        int numY = oy + 29;
        String numStr = Integer.toString(cachedEffectiveEnabledCount);
        drawScaledString(g, font, numStr, ox + 9, numY, theme.text(), 1.55F);
        drawScaledString(g, font, " / " + options.length, ox + 9 + scaledWidth(font, numStr, 1.55F), numY + 4, theme.muted(), 0.90F);

        String profileValue = Component.translatable(prefix + (cachedDefaultProfile ? "profile_default" : "profile_custom")).getString();
        drawScaledString(g, font, profileValue, ox + leftW - 9 - font.width(profileValue), numY + 4,
                cachedDefaultProfile ? theme.complete() : theme.profileCustomColor(), 1.0F);

        int barY = oy + coreH - 12;
        if (coreH >= 64) {
            drawScaledString(g, font, "MODULES", ox + 9, barY - 8, theme.dim(), 0.72F);
            String pctText = Math.round(activeRatioAnim * 100.0F) + "%";
            drawScaledString(g, font, pctText, ox + leftW - 9 - scaledWidth(font, pctText, 0.75F), barY - 8, theme.text(), 0.75F);
        }
        int gap = 2, w = leftW - 18, x = ox + 9;
        int segW = Math.max(3, (w - gap * (options.length - 1)) / Math.max(1, options.length));
        boolean masterOn = masterOptionIndex < 0 || cachedOptionEnabled[masterOptionIndex];
        for (int i = 0; i < options.length; i++) {
            int sx = x + i * (segW + gap);
            int right = i == options.length - 1 ? x + w : Math.min(x + w, sx + segW);
            float on = (options[i].controlledByMaster() && !masterOn) ? 0.0F : toggleAnim[i];
            int fill = lerpColor(theme.ledEmpty(), options[i].accentColor(), on);
            if (i == hoveredRowIndex) fill = lerpColor(fill, 0xFFFFFFFF, 0.25F);
            g.fill(sx, barY, right, barY + 5, fill);
        }
    }

    private void drawNavCard(GuiGraphics g, int ox, int oy, int index) {
        float h = navHoverAnim[index], a = navActiveAnim[index];
        int bg = lerpColor(lerpColor(theme.cardBg(), theme.btnHover(), h), theme.accentSoft(), a);
        int border = lerpColor(lerpColor(theme.cardBorder(), theme.cardBevel(), h), theme.accent(), a);
        g.fill(ox, oy, ox + leftW, oy + navCardH, bg);
        drawOutline(g, ox, oy, leftW, navCardH, border);
        g.fill(ox, oy, ox + 3, oy + navCardH, border);

        int textX = ox + 10, textMaxW = leftW - 30;
        int titleColor = lerpColor(theme.text(), 0xFFFFFFFF, Math.max(h, a));
        Component title = Component.translatable(prefix + navTitleKeys[index]);
        if (navCardH >= 24) {
            drawScaledString(g, font, navSubCodes[index], textX, oy + 4, lerpColor(theme.dim(), theme.accent(), a), 0.72F);
            drawFitted(g, font, title, textX, oy + navCardH - 12, textMaxW, titleColor);
        } else {
            drawFitted(g, font, title, textX, oy + (navCardH - 8) / 2, textMaxW, titleColor);
        }
        drawDotGlyph(g, ox + leftW - 15, oy + (navCardH - 9) / 2, navGlyphs[index],
                lerpColor(lerpColor(theme.dim(), theme.muted(), h), theme.accent(), a), theme.glyphEmpty());
    }

    private void drawMainCard(GuiGraphics g, int ox, int oy) {
        drawFrame(g, ox, oy, mainW, mainH, true);
        drawAccentBadge(g, font, ox, oy, String.format(Locale.ROOT, "MODULE // 0%d", tab + 1), theme.accent(), theme.accentText());
        drawFitted(g, font, Component.translatable(prefix + navTitleKeys[tab]),
                ox + 10, oy + 20, Math.max(40, resetButtonRect.x() - 18), theme.text());

        int resetBg = lerpColor(cachedDefaultProfile ? theme.btnBg() : theme.accentSoft(), theme.btnHover(), resetHoverAnim);
        int resetBorder = lerpColor(cachedDefaultProfile ? theme.cardBorder() : theme.accent(),
                cachedDefaultProfile ? theme.cardBevel() : 0xFFFFFFFF, resetHoverAnim * 0.65F);
        int rx = ox + resetButtonRect.x(), ry = oy + resetButtonRect.y();
        g.fill(rx, ry, rx + resetButtonRect.w(), ry + resetButtonRect.h(), resetBg);
        drawOutline(g, rx, ry, resetButtonRect.w(), resetButtonRect.h(), resetBorder);
        Component resetText = Component.translatable(prefix + "reset");
        g.drawString(font, resetText, rx + (resetButtonRect.w() - font.width(resetText)) / 2, ry + 4,
                cachedDefaultProfile ? lerpColor(theme.muted(), theme.text(), resetHoverAnim)
                        : lerpColor(theme.accent(), 0xFFFFFFFF, resetHoverAnim), false);

        g.fill(ox + 9, oy + 43, ox + mainW - 9, oy + 44, theme.divider());

        int viewTop = oy + listTop, viewBottom = oy + listBottom;
        int contentLeft = ox + 9, contentW = Math.max(40, (ox + mainW - (maxScroll() > 0 ? 15 : 9)) - contentLeft);
        if (viewBottom > viewTop) {
            g.enableScissor(ox + 1, viewTop, ox + mainW - 1, viewBottom);
            for (RowLayout row : visibleRows) {
                int ryRow = viewTop + row.y() - (int) scroll;
                if (ryRow + row.height() >= viewTop && ryRow <= viewBottom) {
                    drawSettingRow(g, row.optionIndex(), row.option(), contentLeft, ryRow, contentW, row.height());
                }
            }
            g.disableScissor();
        }
        if (maxScroll() > 0 && viewBottom > viewTop) {
            int trackX = ox + mainW - 8, visible = viewBottom - viewTop;
            int handle = Math.min(visible, Math.max(12, visible * visible / Math.max(1, totalContentHeight)));
            int hy = viewTop + (int) ((visible - handle) * scroll / maxScroll());
            g.fill(trackX, viewTop, trackX + 3, viewBottom, theme.ledEmpty());
            g.fill(trackX, hy, trackX + 3, hy + handle, draggingScrollbar ? theme.accent() : theme.muted());
        }

        g.fill(ox + 9, oy + mainH - 18, ox + mainW - 9, oy + mainH - 17, theme.divider());
        String pageIndex = String.format(Locale.ROOT, "%02d / 03", tab + 1);
        int pageW = scaledWidth(font, pageIndex, 0.80F);
        drawScaledFitted(g, font, Component.translatable(prefix + "footer").getString(),
                ox + 10, oy + mainH - 12, Math.max(30, mainW - 24 - pageW), theme.dim(), 0.78F);
        drawScaledString(g, font, pageIndex, ox + mainW - 10 - pageW, oy + mainH - 12, theme.muted(), 0.80F);
    }

    private void drawSettingRow(GuiGraphics g, int idx, OptionDef option, int x, int y, int w, int h) {
        float hover = rowHoverAnim[idx], on = toggleAnim[idx];
        boolean masterMuted = option.controlledByMaster() && masterOptionIndex >= 0 && !cachedOptionEnabled[masterOptionIndex];
        int activeAccent = option.accentColor();
        int effectiveAccent = masterMuted ? theme.mutedOverride() : activeAccent;

        int baseBorder = lerpColor(theme.cardBorder(), masterMuted ? theme.cardBorder() : theme.activeRowBorder(), on * 0.65F);
        int border = lerpColor(baseBorder, lerpColor(theme.cardBevel(), effectiveAccent, on * 0.45F), hover);
        g.fill(x, y, x + w, y + h, lerpColor(theme.rowBg(), theme.rowHover(), hover));
        drawOutline(g, x, y, w, h, border);
        g.fill(x, y, x + 2, y + h, lerpColor(theme.dim(), effectiveAccent, on));
        drawScaledString(g, font, option.code(), x + 8, y + 7, lerpColor(theme.dim(), effectiveAccent, on * 0.8F), 0.78F);

        int switchW = 28, switchH = 12, switchX = x + w - 10 - switchW, switchY = y + (h - switchH) / 2;
        Component stateLabel = masterMuted
                ? Component.translatable(prefix + "master_off")
                : Component.translatable(prefix + (cachedOptionEnabled[idx] ? "on" : "off"));
        int stateX = switchX - 8 - font.width(stateLabel);
        g.drawString(font, stateLabel, stateX, y + (h - 8) / 2,
                masterMuted ? theme.dim() : lerpColor(theme.dim(), activeAccent, on), false);

        g.fill(switchX, switchY, switchX + switchW, switchY + switchH,
                lerpColor(theme.slotBg(), masterMuted ? theme.mutedTrackBg() : theme.completeSoft(), on));
        drawOutline(g, switchX, switchY, switchW, switchH, lerpColor(theme.cardBorder(), effectiveAccent, on * 0.85F));
        int thumbX = switchX + 2 + Math.round((switchW - 14) * on);
        g.fill(thumbX, switchY + 2, thumbX + 10, switchY + switchH - 2, lerpColor(theme.muted(), effectiveAccent, on));

        int textX = x + 24, textMaxW = Math.max(30, stateX - textX - 10);
        int titleCol = masterMuted ? lerpColor(theme.muted(), theme.text(), hover * 0.6F) : lerpColor(theme.text(), 0xFFFFFFFF, hover);
        drawFitted(g, font, option.labelComponent(), textX, h >= 31 ? y + 5 : y + 4, textMaxW, titleCol);
        drawScaledFitted(g, font, option.hintComponent().getString(), textX, h >= 31 ? y + 18 : y + 15,
                textMaxW, masterMuted ? theme.dim() : theme.muted(), 0.82F);
    }

    private void drawFrame(GuiGraphics g, int x, int y, int w, int h, boolean accentTopLeft) {
        drawCardFrame(g, x, y, w, h, accentTopLeft, theme.cardBgTop(), theme.cardBg(), theme.cardBorder(), theme.cardBevel(), theme.accent());
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        for (int i = 0; i < 4; i++) {
            if (navProjections[i] != null && navProjections[i].hitTest(mouseX, mouseY) != null) {
                playClickSound();
                if (i == 3) {
                    onClose();
                } else if (tab != i) {
                    tab = i;
                    tabTransition = 0.0F;
                    scroll = 0;
                    scrollTarget = 0;
                    rebuildRows();
                }
                return true;
            }
        }
        if (mainProjection != null) {
            TacticalPanelProjection.LocalPoint local = mainProjection.hitTest(mouseX, mouseY);
            if (local != null) {
                double lx = local.x(), ly = local.y();
                if (resetButtonRect.contains(lx, ly)) {
                    playClickSound();
                    resetDefaults();
                    return true;
                }
                if (ly >= listTop && ly < listBottom && lx >= 8 && lx < mainW - 2) {
                    if (lx >= mainW - 10 && maxScroll() > 0) {
                        draggingScrollbar = true;
                        dragScrollbar(ly);
                        return true;
                    }
                    double contentY = ly - listTop + scroll;
                    for (RowLayout row : visibleRows) {
                        if (contentY >= row.y() && contentY < row.y() + row.height()) {
                            playClickSound();
                            toggleOptionIndex(row.optionIndex());
                            return true;
                        }
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (draggingScrollbar && button == 0 && mainProjection != null) {
            TacticalPanelProjection.LocalPoint local = mainProjection.unproject(mouseX, mouseY);
            if (local != null) {
                dragScrollbar(local.y());
                return true;
            }
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mainProjection != null && mainProjection.hitTest(mouseX, mouseY) != null && maxScroll() > 0) {
            scrollTarget = Mth.clamp(scrollTarget - delta * 24.0D, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE || (minecraft != null && minecraft.options.keyInventory.matches(key, scanCode))) {
            onClose();
            return true;
        }
        if ((key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) && listBottom > listTop) {
            scrollTarget = Mth.clamp(scrollTarget + (key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1) * (listBottom - listTop), 0, maxScroll());
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void removed() {
        panelTarget.close();
        super.removed();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(minecraft.player != null && minecraft.player.containerMenu == menu ? parent : null);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    void toggleOptionIndex(int index) {
        if (stack.isEmpty() || index < 0 || index >= options.length) return;
        int bit = options[index].bitIndex();
        schema.setBit(stack, bit, !schema.getBit(stack, bit));
        refreshOptionCache();
        notifyChanged();
    }

    void resetDefaults() {
        if (stack.isEmpty()) return;
        if (schema.maskOf(stack) != schema.defaultMask()) {
            schema.applyMask(stack, schema.defaultMask());
            refreshOptionCache();
            notifyChanged();
        }
    }

    boolean isOptionIndexEnabled(int index) { return cachedOptionEnabled[index]; }
    int effectiveEnabledCount() { return cachedEffectiveEnabledCount; }
    boolean isDefaultProfile() { return cachedDefaultProfile; }

    private void notifyChanged() {
        int mask = schema.maskOf(stack);
        if (slot instanceof CurioSlot) {
            onClientSettingsChanged(mask);
        }
        if (minecraft != null && minecraft.player != null && minecraft.player.containerMenu == menu
                && slot != null && serverSlotIndex >= 0) {
            ModNetwork.CHANNEL.sendToServer(new CurioSettingsUpdatePacket(packetKind, menu.containerId, serverSlotIndex, mask));
        }
    }

    private void playClickSound() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    int maxScroll() { return Math.max(0, totalContentHeight - Math.max(0, listBottom - listTop)); }

    void dragScrollbar(double localY) {
        int visible = listBottom - listTop, max = maxScroll();
        if (visible <= 0 || max <= 0) {
            scroll = 0;
            scrollTarget = 0;
            return;
        }
        int handle = Math.min(visible, Math.max(12, visible * visible / Math.max(1, totalContentHeight)));
        int track = Math.max(1, visible - handle);
        scroll = Mth.clamp((localY - listTop - handle / 2.0D) / track, 0.0D, 1.0D) * max;
        scrollTarget = scroll;
    }

    private float entranceCurve(float delaySeconds) {
        return easeOutCubic((elapsedSeconds - delaySeconds) / 0.28F);
    }
}
