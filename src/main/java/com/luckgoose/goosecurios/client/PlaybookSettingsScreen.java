package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.compat.playbook.PlaybookSettings;
import com.luckgoose.goosecurios.item.ThousandMasksPlaybookItem;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.network.PlaybookSettingsUpdatePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 倦怠剧场的千面戏谱：面具佩戴、变身变脸、终幕演出与音效 HUD 设置界面（双翼 3D 战术悬浮卡片风格，鎏金紫剧场主题）。
 */
public class PlaybookSettingsScreen extends Screen {
    private static final String PREFIX = "gui.goose_curios.playbook_settings.";

    // Shared obsidian tactical card skeleton + Stage Gold & Theater Amethyst palette
    private static final int CARD_BG = 0xFF0E0D15;
    private static final int CARD_BG_TOP = 0xFF161322;
    private static final int CARD_BORDER = 0xFF2E2840;
    private static final int CARD_BEVEL = 0xFF534870;
    private static final int DIVIDER = 0xFF252035;
    private static final int ROW_BG = 0xFF151320;
    private static final int ROW_HOVER = 0xFF211D32;
    private static final int SLOT_BG = 0xFF0A0910;
    private static final int BTN_BG = 0xFF14121F;
    private static final int BTN_HOVER = 0xFF231E34;
    private static final int ACCENT = 0xFFE8B84B;
    private static final int ACCENT_SOFT = 0xFF2D2212;
    private static final int ACCENT_TEXT = 0xFF1A1205;
    private static final int VIOLET = 0xFFC084FC;
    private static final int COMPLETE = 0xFF6EE7B7;
    private static final int COMPLETE_SOFT = 0xFF132D26;
    private static final int MUTED_OVERRIDE = 0xFF555066;
    private static final int TEXT = 0xFFF0EDF5;
    private static final int MUTED = 0xFFA49DB5;
    private static final int DIM = 0xFF6B657E;
    private static final int LED_EMPTY = 0xFF221E30;

    private static final int[][] NAV_GLYPHS = {
            {1, 1, 1, 1, 0, 1, 1, 1, 1}, // ALL
            {0, 1, 0, 1, 1, 1, 0, 1, 0}, // MASK FX
            {1, 0, 1, 0, 1, 1, 1, 0, 1}, // STAGE & HUD
            {1, 0, 1, 0, 1, 0, 1, 0, 1}, // BACK
    };

    enum SettingOption {
        WORN_MASK("01", "worn_mask", "worn_mask_hint", 1, true, false),
        TRANSFORM_VFX_MASTER("02", "transform_vfx_master", "transform_vfx_master_hint", 1, true, false),
        MASK_EQUIP_HUD("03", "mask_equip_hud", "mask_equip_hud_hint", 1, true, true),
        BODY_AFTERIMAGE_TEAR("04", "body_afterimage_tear", "body_afterimage_tear_hint", 1, true, true),
        FACE_CHANGE_FLASH("05", "face_change_flash", "face_change_flash_hint", 1, true, true),
        TRANSFORM_CAMERA_SHAKE("06", "transform_camera_shake", "transform_camera_shake_hint", 1, true, true),
        FINALE_STAGE_VFX("07", "finale_stage_vfx", "finale_stage_vfx_hint", 2, true, false),
        FINALE_SCREEN_FEEDBACK("08", "finale_screen_feedback", "finale_screen_feedback_hint", 2, true, false),
        SOUND_EFFECTS("09", "sound_effects", "sound_effects_hint", 2, true, false),
        HUD_DISPLAY("10", "hud_display", "hud_display_hint", 2, true, false);

        final String code;
        final String labelKey;
        final String hintKey;
        final int categoryTab;
        final boolean defaultValue;
        final boolean controlledByTransformMaster;
        final Component labelComponent;
        final Component hintComponent;

        static final SettingOption[] VALUES = values();

        SettingOption(String code, String labelKey, String hintKey, int categoryTab,
                      boolean defaultValue, boolean controlledByTransformMaster) {
            this.code = code;
            this.labelKey = labelKey;
            this.hintKey = hintKey;
            this.categoryTab = categoryTab;
            this.defaultValue = defaultValue;
            this.controlledByTransformMaster = controlledByTransformMaster;
            this.labelComponent = Component.translatable(PREFIX + labelKey);
            this.hintComponent = Component.translatable(PREFIX + hintKey);
        }

        boolean isEnabled(ItemStack stack) {
            return switch (this) {
                case WORN_MASK -> PlaybookSettings.isWornMaskEnabled(stack);
                case TRANSFORM_VFX_MASTER -> PlaybookSettings.isTransformVfxMasterEnabled(stack);
                case MASK_EQUIP_HUD -> PlaybookSettings.isMaskEquipHudEnabled(stack);
                case BODY_AFTERIMAGE_TEAR -> PlaybookSettings.isBodyAfterimageTearEnabled(stack);
                case FACE_CHANGE_FLASH -> PlaybookSettings.isFaceChangeFlashEnabled(stack);
                case TRANSFORM_CAMERA_SHAKE -> PlaybookSettings.isTransformCameraShakeEnabled(stack);
                case FINALE_STAGE_VFX -> PlaybookSettings.isFinaleStageVfxEnabled(stack);
                case FINALE_SCREEN_FEEDBACK -> PlaybookSettings.isFinaleScreenFeedbackEnabled(stack);
                case SOUND_EFFECTS -> PlaybookSettings.isSoundEffectsEnabled(stack);
                case HUD_DISPLAY -> PlaybookSettings.isHudDisplayEnabled(stack);
            };
        }

        void setEnabled(ItemStack stack, boolean enabled) {
            switch (this) {
                case WORN_MASK -> PlaybookSettings.setWornMaskEnabled(stack, enabled);
                case TRANSFORM_VFX_MASTER -> PlaybookSettings.setTransformVfxMasterEnabled(stack, enabled);
                case MASK_EQUIP_HUD -> PlaybookSettings.setMaskEquipHudEnabled(stack, enabled);
                case BODY_AFTERIMAGE_TEAR -> PlaybookSettings.setBodyAfterimageTearEnabled(stack, enabled);
                case FACE_CHANGE_FLASH -> PlaybookSettings.setFaceChangeFlashEnabled(stack, enabled);
                case TRANSFORM_CAMERA_SHAKE -> PlaybookSettings.setTransformCameraShakeEnabled(stack, enabled);
                case FINALE_STAGE_VFX -> PlaybookSettings.setFinaleStageVfxEnabled(stack, enabled);
                case FINALE_SCREEN_FEEDBACK -> PlaybookSettings.setFinaleScreenFeedbackEnabled(stack, enabled);
                case SOUND_EFFECTS -> PlaybookSettings.setSoundEffectsEnabled(stack, enabled);
                case HUD_DISPLAY -> PlaybookSettings.setHudDisplayEnabled(stack, enabled);
            }
        }
    }

    private final Screen parent;
    private final ItemStack stack;
    private final AbstractContainerMenu menu;
    private final Slot slot;
    private final int serverSlotIndex;
    private final TacticalPanelTarget panelTarget = new TacticalPanelTarget();

    private int tab;
    private boolean use3D = true;
    private boolean spacious = true;
    private int stageW;
    private int topX, topY, topW, topH;
    private int leftX, coreY, leftW, coreH;
    private int navTopY, navCardH, navGap;
    private int mainX, mainY, mainW, mainH;
    private int listTop, listBottom;
    private int totalContentHeight;
    private double scroll;
    private double scrollTarget;
    private boolean draggingScrollbar;

    private Rect resetButtonRect = new Rect(0, 0, 0, 0);
    private final List<RowLayout> visibleRows = new ArrayList<>();

    private float elapsedSeconds;
    private float tabTransition = 1.0F;
    private float activeRatioAnim;
    private final float[] navHoverAnim = new float[4];
    private final float[] navActiveAnim = {1.0F, 0.0F, 0.0F, 0.0F};
    private final float[] rowHoverAnim = new float[SettingOption.VALUES.length];
    private final float[] toggleAnim = new float[SettingOption.VALUES.length];
    private final boolean[] cachedOptionEnabled = new boolean[SettingOption.VALUES.length];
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

    public PlaybookSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        this(parent, menu, slot, slot != null ? slot.index : -1);
    }

    public PlaybookSettingsScreen(Screen parent, AbstractContainerMenu menu, Slot slot, int serverSlotIndex) {
        super(Component.translatable("item.goose_curios.thousand_masks_playbook"));
        this.parent = parent;
        this.menu = menu;
        this.slot = slot;
        this.serverSlotIndex = serverSlotIndex;
        ItemStack source = slot != null ? slot.getItem() : ItemStack.EMPTY;
        this.stack = source != null ? source.copy() : ItemStack.EMPTY;
        if (!this.stack.isEmpty()) {
            PlaybookSettings.writeDefaultsIfMissing(this.stack);
        }
        refreshOptionCache();
        syncInitialToggleAnimations();
    }

    ItemStack getConfiguredStack() {
        return stack;
    }

    private void refreshOptionCache() {
        boolean def = true;
        for (SettingOption option : SettingOption.VALUES) {
            boolean on = stack.isEmpty() ? option.defaultValue : option.isEnabled(stack);
            cachedOptionEnabled[option.ordinal()] = on;
            if (on != option.defaultValue) {
                def = false;
            }
        }
        boolean masterOn = cachedOptionEnabled[SettingOption.TRANSFORM_VFX_MASTER.ordinal()];
        int active = 0;
        for (SettingOption option : SettingOption.VALUES) {
            if (cachedOptionEnabled[option.ordinal()] && (!option.controlledByTransformMaster || masterOn)) {
                active++;
            }
        }
        cachedEffectiveEnabledCount = active;
        cachedDefaultProfile = def;
    }

    private void syncInitialToggleAnimations() {
        for (SettingOption option : SettingOption.VALUES) {
            toggleAnim[option.ordinal()] = cachedOptionEnabled[option.ordinal()] ? 1.0F : 0.0F;
        }
        activeRatioAnim = (float) cachedEffectiveEnabledCount / SettingOption.VALUES.length;
    }

    @Override
    protected void init() {
        clearWidgets();
        panelTarget.invalidateCache();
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

        int headerBottom = 43;
        listTop = headerBottom + 6;
        listBottom = Math.max(listTop, mainH - 18);

        int resetW = Math.max(48, font.width(Component.translatable(PREFIX + "reset")) + 12);
        resetButtonRect = new Rect(mainW - 10 - resetW, 17, resetW, 15);
    }

    private void rebuildRows() {
        visibleRows.clear();
        List<SettingOption> options = optionsForTab(tab);
        int rowH = spacious ? 32 : 28;
        int rowGap = spacious ? 5 : 4;
        int y = 1;
        for (SettingOption option : options) {
            visibleRows.add(new RowLayout(option, y, rowH));
            y += rowH + rowGap;
        }
        totalContentHeight = Math.max(0, y - (options.isEmpty() ? 0 : rowGap) + 2);
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    static List<SettingOption> optionsForTab(int tab) {
        List<SettingOption> result = new ArrayList<>();
        for (SettingOption option : SettingOption.VALUES) {
            if (tab == 0 || option.categoryTab == tab) {
                result.add(option);
            }
        }
        return List.copyOf(result);
    }

    private void rebuildProjections() {
        float focal = Math.max(360.0F, Math.max(stageW, 340) * 1.08F);
        float baseLeftYaw = use3D ? 10.0F + tiltOffsetX : 0.0F;
        float baseMainYaw = use3D ? -6.5F + tiltOffsetX : 0.0F;
        float basePitch = use3D ? 1.1F + tiltOffsetY : 0.0F;

        float topIn = entranceCurve(0.00F);
        topProjection = TacticalPanelProjection.reuseOrCreate(topProjection, width, height,
                topX - (1.0F - topIn) * 18.0F, topY - (1.0F - topIn) * 6.0F,
                topW, topH, 1.0F, 0.5F,
                baseLeftYaw + (use3D ? (1.0F - topIn) * 8.0F : 0.0F), basePitch, focal);

        float coreIn = entranceCurve(0.04F);
        coreProjection = TacticalPanelProjection.reuseOrCreate(coreProjection, width, height,
                leftX - (1.0F - coreIn) * 20.0F, coreY,
                leftW, coreH, 1.0F, 0.5F,
                baseLeftYaw + (use3D ? (1.0F - coreIn) * 8.0F : 0.0F), basePitch, focal);

        int backY = Math.max(navTopY + 3 * (navCardH + navGap), coreY + mainH - navCardH);
        for (int i = 0; i < 4; i++) {
            int y = i == 3 ? backY : navTopY + i * (navCardH + navGap);
            float navIn = entranceCurve(0.08F + i * 0.035F);
            float slideRight = navHoverAnim[i] * 3.0F + navActiveAnim[i] * 4.5F;
            float navYaw = baseLeftYaw
                    + (use3D ? (1.0F - navIn) * 9.0F - navHoverAnim[i] * 1.4F - navActiveAnim[i] * 1.6F : 0.0F);
            navProjections[i] = TacticalPanelProjection.reuseOrCreate(navProjections[i], width, height,
                    leftX - (1.0F - navIn) * 22.0F + slideRight, y,
                    leftW, navCardH, 1.0F, 0.5F, navYaw, basePitch, focal);
        }

        float mainIn = entranceCurve(0.05F);
        float tabEase = easeOutCubic(tabTransition);
        float mainOffsetX = (1.0F - mainIn) * 24.0F + (1.0F - tabEase) * 10.0F;
        float mainOffsetY = (1.0F - tabEase) * 7.0F;
        float mainYaw = baseMainYaw
                - (use3D ? (1.0F - mainIn) * 8.0F + (1.0F - tabEase) * 5.0F : 0.0F);
        mainProjection = TacticalPanelProjection.reuseOrCreate(mainProjection, width, height,
                mainX + mainOffsetX, mainY + mainOffsetY, mainW, mainH,
                0.0F, 0.5F, mainYaw, basePitch, focal);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.player.containerMenu != menu
                || slot == null || !(slot.getItem().getItem() instanceof ThousandMasksPlaybookItem)) {
            onClose();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float dt = updateMotion(mouseX, mouseY);
        rebuildProjections();

        graphics.fillGradient(0, 0, width, height, 0xCC07060D, 0xD80D0B18);
        int bgGlowW = Math.min(width, stageW + 140);
        int bgGlowX = (width - bgGlowW) / 2;
        graphics.fillGradient(bgGlowX, Math.max(0, topY - 24), bgGlowX + bgGlowW,
                Math.min(height, mainY + mainH + 24), 0x16C084FC, 0x00000000);

        TacticalPanelProjection.LocalPoint mainLocal = mainProjection.hitTest(mouseX, mouseY);
        int localMx = mainLocal != null ? (int) mainLocal.x() : -10000;
        int localMy = mainLocal != null ? (int) mainLocal.y() : -10000;

        float fast = 1.0F - (float) Math.exp(-dt * 16.0F);
        boolean resetHovered = resetButtonRect.contains(localMx, localMy);
        resetHoverAnim = approach(resetHoverAnim, resetHovered ? 1.0F : 0.0F, fast, 1.0E-3F);

        int hoveredRowIndex = -1;
        if (localMx >= 8 && localMx < mainW - 10 && localMy >= listTop && localMy < listBottom) {
            double contentY = localMy - listTop + scroll;
            for (RowLayout row : visibleRows) {
                if (contentY >= row.y() && contentY < row.y() + row.height()) {
                    hoveredRowIndex = row.option().ordinal();
                    break;
                }
            }
        }
        for (int i = 0; i < rowHoverAnim.length; i++) {
            float target = i == hoveredRowIndex ? 1.0F : 0.0F;
            rowHoverAnim[i] = approach(rowHoverAnim[i], target, fast, 1.0E-3F);
        }

        final int hoveredRow = hoveredRowIndex;
        int backY = Math.max(navTopY + 3 * (navCardH + navGap), coreY + mainH - navCardH);
        panelTarget.beginFrame(graphics, minecraft, use3D);
        try {
            float topAlpha = 0.94F * entranceCurve(0.00F);
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    0, topX, topY, 0L, false,
                    topProjection, -4.0F, 6.0F, topAlpha, use3D,
                    (ox, oy) -> drawTopIdentityCard(graphics, ox, oy));

            long coreKey = 17L;
            coreKey = TacticalPanelTarget.mixKey(coreKey, cachedEffectiveEnabledCount);
            coreKey = TacticalPanelTarget.mixBool(coreKey, cachedDefaultProfile);
            coreKey = TacticalPanelTarget.mixBool(coreKey, cachedOptionEnabled[SettingOption.TRANSFORM_VFX_MASTER.ordinal()]);
            coreKey = TacticalPanelTarget.mixKey(coreKey, hoveredRow);
            coreKey = TacticalPanelTarget.mixQuantized(coreKey, activeRatioAnim, 1000.0F);
            for (float ta : toggleAnim) {
                coreKey = TacticalPanelTarget.mixQuantized(coreKey, ta, 500.0F);
            }
            coreKey = TacticalPanelTarget.mixKey(coreKey, leftW);
            coreKey = TacticalPanelTarget.mixKey(coreKey, coreH);
            float coreAlpha = 0.94F * entranceCurve(0.04F);
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    1, leftX, coreY, coreKey, true,
                    coreProjection, -5.0F, 7.0F, coreAlpha, use3D,
                    (ox, oy) -> drawCoreCard(graphics, ox, oy, hoveredRow));

            for (int i = 0; i < 4; i++) {
                final int idx = i;
                int slotY = i == 3 ? backY : navTopY + i * (navCardH + navGap);
                long navKey = 31L;
                navKey = TacticalPanelTarget.mixKey(navKey, i);
                navKey = TacticalPanelTarget.mixKey(navKey, tab);
                navKey = TacticalPanelTarget.mixQuantized(navKey, navHoverAnim[i], 500.0F);
                navKey = TacticalPanelTarget.mixQuantized(navKey, navActiveAnim[i], 500.0F);
                navKey = TacticalPanelTarget.mixKey(navKey, leftW);
                navKey = TacticalPanelTarget.mixKey(navKey, navCardH);
                float navAlpha = 0.93F * entranceCurve(0.08F + i * 0.035F);
                panelTarget.renderCachedCard(graphics, minecraft, width, height,
                        2 + i, leftX, slotY, navKey, true,
                        navProjections[i], -4.0F, 6.0F, navAlpha, use3D,
                        (ox, oy) -> drawNavCard(graphics, ox, oy, idx));
            }

            long mainKey = 53L;
            mainKey = TacticalPanelTarget.mixKey(mainKey, tab);
            mainKey = TacticalPanelTarget.mixKey(mainKey, cachedEffectiveEnabledCount);
            mainKey = TacticalPanelTarget.mixBool(mainKey, cachedDefaultProfile);
            mainKey = TacticalPanelTarget.mixBool(mainKey, draggingScrollbar);
            mainKey = TacticalPanelTarget.mixKey(mainKey, (int) scroll);
            mainKey = TacticalPanelTarget.mixQuantized(mainKey, resetHoverAnim, 500.0F);
            for (int i = 0; i < SettingOption.VALUES.length; i++) {
                mainKey = TacticalPanelTarget.mixBool(mainKey, cachedOptionEnabled[i]);
                mainKey = TacticalPanelTarget.mixQuantized(mainKey, rowHoverAnim[i], 500.0F);
                mainKey = TacticalPanelTarget.mixQuantized(mainKey, toggleAnim[i], 500.0F);
            }
            mainKey = TacticalPanelTarget.mixKey(mainKey, mainW);
            mainKey = TacticalPanelTarget.mixKey(mainKey, mainH);
            float mainAlpha = 0.95F * entranceCurve(0.05F) * (0.35F + 0.65F * easeOutCubic(tabTransition));
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    6, mainX, mainY, mainKey, true,
                    mainProjection, 6.0F, 8.0F, mainAlpha, use3D,
                    (ox, oy) -> drawMainCard(graphics, ox, oy));
        } finally {
            panelTarget.endFrame(minecraft);
        }
    }

    private static float approach(float current, float target, float factor, float epsilon) {
        float next = current + (target - current) * factor;
        return Math.abs(target - next) <= epsilon ? target : next;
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
            float targetHover = hoveredNav == i ? 1.0F : 0.0F;
            float targetActive = (i < 3 && tab == i) ? 1.0F : 0.0F;
            navHoverAnim[i] = approach(navHoverAnim[i], targetHover, fast, 1.0E-3F);
            navActiveAnim[i] = approach(navActiveAnim[i], targetActive, smooth, 1.0E-3F);
        }

        for (int i = 0; i < SettingOption.VALUES.length; i++) {
            float targetToggle = cachedOptionEnabled[i] ? 1.0F : 0.0F;
            toggleAnim[i] = approach(toggleAnim[i], targetToggle, fast, 0.004F);
        }
        float targetRatio = (float) cachedEffectiveEnabledCount / SettingOption.VALUES.length;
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

    private void drawTopIdentityCard(GuiGraphics graphics, int ox, int oy) {
        drawCardFrame(graphics, ox, oy, topW, topH, true);
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, ox + 8, oy + 3);
        }
        drawFitted(graphics, Component.translatable("item.goose_curios.thousand_masks_playbook"),
                ox + 28, oy + 7, topW - 36, TEXT);
        graphics.fill(ox + 8, oy + 21, ox + topW - 10, oy + 22, DIVIDER);

        String holder = minecraft != null && minecraft.player != null ? minecraft.player.getName().getString() : "-";
        String slotTag = formatSlotTag();
        String syncTag = "SYNC // LIVE";
        float pulse = 0.70F + 0.30F * (float) Math.sin(elapsedSeconds * 3.5F);
        int syncColor = lerpColor(0xFF9C782D, ACCENT, pulse);

        int infoY = oy + 24;
        int syncW = scaledWidth(syncTag, 0.72F);
        int leftAvail = Math.max(20, topW - 18 - syncW - 10);
        drawIdentityMeta(graphics, ox + 8, infoY, leftAvail, holder, slotTag, 0.72F);
        int dotX = ox + topW - 8 - syncW - 6;
        graphics.fill(dotX, infoY + 1, dotX + 3, infoY + 4, syncColor);
        drawScaledString(graphics, syncTag, ox + topW - 8 - syncW, infoY, syncColor, 0.72F);
    }

    private void drawIdentityMeta(GuiGraphics graphics, int x, int y, int maxWidth,
                                  String holder, String slotTag, float scale) {
        String holderLabel = "HOLDER";
        String slotLabel = "SLOT";
        String sep = " // ";
        int holderLabelW = scaledWidth(holderLabel, scale);
        int slotLabelW = scaledWidth(slotLabel, scale);
        int sepW = scaledWidth(sep, scale);
        int gap = 7;

        int cursor = x;
        int maxRight = x + maxWidth;

        if (cursor + holderLabelW <= maxRight) {
            drawScaledString(graphics, holderLabel, cursor, y, ACCENT, scale);
            cursor += holderLabelW;
        }
        if (cursor + sepW <= maxRight) {
            drawScaledString(graphics, sep, cursor, y, DIM, scale);
            cursor += sepW;
        }

        int slotBlockMin = gap + slotLabelW + sepW + Math.min(scaledWidth(slotTag, scale), 34);
        int holderBudget = Math.max(12, maxRight - cursor - slotBlockMin);
        int holderNatural = scaledWidth(holder, scale);
        if (holderNatural <= holderBudget) {
            drawScaledString(graphics, holder, cursor, y, TEXT, scale);
            cursor += holderNatural;
        } else {
            drawScaledFitted(graphics, holder, cursor, y, holderBudget, TEXT, scale);
            cursor += holderBudget;
        }

        cursor += gap;
        if (cursor + slotLabelW >= maxRight) {
            return;
        }
        drawScaledString(graphics, slotLabel, cursor, y, ACCENT, scale);
        cursor += slotLabelW;
        if (cursor + sepW >= maxRight) {
            return;
        }
        drawScaledString(graphics, sep, cursor, y, DIM, scale);
        cursor += sepW;

        int slotAvail = maxRight - cursor;
        if (slotAvail > 4) {
            drawScaledFitted(graphics, slotTag, cursor, y, slotAvail, TEXT, scale);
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

    private void drawCoreCard(GuiGraphics graphics, int ox, int oy, int hoveredRowIndex) {
        drawCardFrame(graphics, ox, oy, leftW, coreH, true);
        drawAccentBadge(graphics, ox, oy, "MASKS // CORE");

        int enabled = effectiveEnabledCount();
        int total = SettingOption.VALUES.length;
        boolean defaultProfile = isDefaultProfile();

        int labelY = oy + 19;
        drawScaledString(graphics, Component.translatable(PREFIX + "active_label").getString(), ox + 9, labelY, MUTED, 0.78F);
        String profileLabel = Component.translatable(PREFIX + "profile_label").getString();
        drawScaledString(graphics, profileLabel, ox + leftW - 9 - scaledWidth(profileLabel, 0.78F), labelY, MUTED, 0.78F);

        int numY = oy + 29;
        String numStr = Integer.toString(enabled);
        drawScaledString(graphics, numStr, ox + 9, numY, TEXT, 1.55F);
        drawScaledString(graphics, " / " + total, ox + 9 + scaledWidth(numStr, 1.55F), numY + 4, MUTED, 0.90F);

        String profileValue = Component.translatable(PREFIX + (defaultProfile ? "profile_default" : "profile_custom")).getString();
        drawScaledString(graphics, profileValue, ox + leftW - 9 - font.width(profileValue), numY + 4,
                defaultProfile ? COMPLETE : ACCENT, 1.0F);

        int barY = oy + coreH - 12;
        if (coreH >= 64) {
            drawScaledString(graphics, "MODULES", ox + 9, barY - 8, DIM, 0.72F);
            String pctText = Math.round(activeRatioAnim * 100.0F) + "%";
            drawScaledString(graphics, pctText, ox + leftW - 9 - scaledWidth(pctText, 0.75F), barY - 8, TEXT, 0.75F);
        }
        drawModuleLedBar(graphics, ox + 9, barY, leftW - 18, 5, hoveredRowIndex);
    }

    private void drawModuleLedBar(GuiGraphics graphics, int x, int y, int w, int h, int hoveredRowIndex) {
        SettingOption[] all = SettingOption.VALUES;
        int segments = all.length;
        int gap = 2;
        int segW = Math.max(3, (w - gap * (segments - 1)) / segments);
        boolean transformMasterOn = isOptionEnabled(SettingOption.TRANSFORM_VFX_MASTER);
        for (int i = 0; i < segments; i++) {
            int sx = x + i * (segW + gap);
            int right = i == segments - 1 ? x + w : Math.min(x + w, sx + segW);
            boolean muted = all[i].controlledByTransformMaster && !transformMasterOn;
            float on = muted ? 0.0F : toggleAnim[i];
            int litColor = optionAccent(all[i]);
            int fill = lerpColor(LED_EMPTY, litColor, on);
            if (i == hoveredRowIndex) {
                fill = lerpColor(fill, 0xFFFFFFFF, 0.25F);
            }
            graphics.fill(sx, y, right, y + h, fill);
        }
    }

    private static int optionAccent(SettingOption option) {
        return switch (option) {
            case WORN_MASK, FINALE_STAGE_VFX -> ACCENT;
            case TRANSFORM_VFX_MASTER, MASK_EQUIP_HUD, BODY_AFTERIMAGE_TEAR,
                    FACE_CHANGE_FLASH, TRANSFORM_CAMERA_SHAKE -> VIOLET;
            default -> COMPLETE;
        };
    }

    private void drawNavCard(GuiGraphics graphics, int ox, int oy, int index) {
        float h = navHoverAnim[index];
        float a = navActiveAnim[index];

        int bg = lerpColor(lerpColor(CARD_BG, BTN_HOVER, h), ACCENT_SOFT, a);
        int border = lerpColor(lerpColor(CARD_BORDER, CARD_BEVEL, h), ACCENT, a);
        int accentBar = lerpColor(lerpColor(CARD_BORDER, CARD_BEVEL, h), ACCENT, a);

        graphics.fill(ox, oy, ox + leftW, oy + navCardH, bg);
        drawOutline(graphics, ox, oy, leftW, navCardH, border);
        graphics.fill(ox, oy, ox + 3, oy + navCardH, accentBar);

        String titleKey = switch (index) {
            case 0 -> "tab_all";
            case 1 -> "tab_mask_vfx";
            case 2 -> "tab_stage_hud";
            default -> "back";
        };
        String subCode = switch (index) {
            case 0 -> "01 // ALL FX";
            case 1 -> "02 // MASK FX";
            case 2 -> "03 // STAGE & HUD";
            default -> "ESC // BACK";
        };

        int textX = ox + 10;
        int textMaxW = leftW - 30;
        int titleColor = lerpColor(TEXT, 0xFFFFFFFF, Math.max(h, a));
        if (navCardH >= 24) {
            drawScaledString(graphics, subCode, textX, oy + 4, lerpColor(DIM, ACCENT, a), 0.72F);
            drawFitted(graphics, Component.translatable(PREFIX + titleKey), textX, oy + navCardH - 12, textMaxW, titleColor);
        } else {
            drawFitted(graphics, Component.translatable(PREFIX + titleKey), textX, oy + (navCardH - 8) / 2, textMaxW, titleColor);
        }

        drawDotGlyph(graphics, ox + leftW - 15, oy + (navCardH - 9) / 2, NAV_GLYPHS[index],
                lerpColor(lerpColor(DIM, MUTED, h), ACCENT, a));
    }

    private void drawMainCard(GuiGraphics graphics, int ox, int oy) {
        drawCardFrame(graphics, ox, oy, mainW, mainH, true);
        drawAccentBadge(graphics, ox, oy, String.format(Locale.ROOT, "MODULE // 0%d", tab + 1));

        String headerTitleKey = switch (tab) {
            case 1 -> "tab_mask_vfx";
            case 2 -> "tab_stage_hud";
            default -> "tab_all";
        };
        drawFitted(graphics, Component.translatable(PREFIX + headerTitleKey),
                ox + 10, oy + 20, Math.max(40, resetButtonRect.x() - 18), TEXT);

        boolean isDefault = isDefaultProfile();
        int resetBg = lerpColor(isDefault ? BTN_BG : ACCENT_SOFT, BTN_HOVER, resetHoverAnim);
        int resetBorder = lerpColor(isDefault ? CARD_BORDER : ACCENT, isDefault ? CARD_BEVEL : 0xFFFFFFFF, resetHoverAnim * 0.65F);
        int rx = ox + resetButtonRect.x();
        int ry = oy + resetButtonRect.y();
        graphics.fill(rx, ry, rx + resetButtonRect.w(), ry + resetButtonRect.h(), resetBg);
        drawOutline(graphics, rx, ry, resetButtonRect.w(), resetButtonRect.h(), resetBorder);
        Component resetText = Component.translatable(PREFIX + "reset");
        int rtw = font.width(resetText);
        graphics.drawString(font, resetText, rx + (resetButtonRect.w() - rtw) / 2, ry + 4,
                isDefault ? lerpColor(MUTED, TEXT, resetHoverAnim) : lerpColor(ACCENT, 0xFFFFFFFF, resetHoverAnim), false);

        graphics.fill(ox + 9, oy + 43, ox + mainW - 9, oy + 44, DIVIDER);

        int viewTop = oy + listTop;
        int viewBottom = oy + listBottom;
        int contentLeft = ox + 9;
        int contentRight = ox + mainW - (maxScroll() > 0 ? 15 : 9);
        int contentW = Math.max(40, contentRight - contentLeft);

        if (viewBottom > viewTop) {
            graphics.enableScissor(ox + 1, viewTop, ox + mainW - 1, viewBottom);
            for (RowLayout row : visibleRows) {
                int ryRow = viewTop + row.y() - (int) scroll;
                if (ryRow + row.height() < viewTop || ryRow > viewBottom) {
                    continue;
                }
                drawSettingRow(graphics, row.option(), contentLeft, ryRow, contentW, row.height());
            }
            graphics.disableScissor();
        }

        if (maxScroll() > 0 && viewBottom > viewTop) {
            int trackX = ox + mainW - 8;
            int visible = viewBottom - viewTop;
            int handle = Math.min(visible, Math.max(12, visible * visible / Math.max(1, totalContentHeight)));
            int hy = viewTop + (int) ((visible - handle) * scroll / maxScroll());
            graphics.fill(trackX, viewTop, trackX + 3, viewBottom, LED_EMPTY);
            graphics.fill(trackX, hy, trackX + 3, hy + handle, draggingScrollbar ? ACCENT : MUTED);
        }

        graphics.fill(ox + 9, oy + mainH - 18, ox + mainW - 9, oy + mainH - 17, DIVIDER);
        String footerHint = Component.translatable(PREFIX + "footer").getString();
        String pageIndex = String.format(Locale.ROOT, "%02d / 03", tab + 1);
        int pageW = scaledWidth(pageIndex, 0.80F);
        drawScaledFitted(graphics, footerHint, ox + 10, oy + mainH - 12,
                Math.max(30, mainW - 24 - pageW), DIM, 0.78F);
        drawScaledString(graphics, pageIndex, ox + mainW - 10 - pageW, oy + mainH - 12, MUTED, 0.80F);
    }

    private void drawSettingRow(GuiGraphics graphics, SettingOption option, int x, int y, int w, int h) {
        int idx = option.ordinal();
        float hover = rowHoverAnim[idx];
        float on = toggleAnim[idx];
        boolean masterMuted = option.controlledByTransformMaster && !isOptionEnabled(SettingOption.TRANSFORM_VFX_MASTER);
        int activeAccent = optionAccent(option);
        int effectiveAccent = masterMuted ? MUTED_OVERRIDE : activeAccent;

        int bg = lerpColor(ROW_BG, ROW_HOVER, hover);
        int baseBorder = lerpColor(CARD_BORDER, masterMuted ? CARD_BORDER : 0xFF3E3156, on * 0.65F);
        int border = lerpColor(baseBorder, lerpColor(CARD_BEVEL, effectiveAccent, on * 0.45F), hover);
        int strip = lerpColor(DIM, effectiveAccent, on);

        graphics.fill(x, y, x + w, y + h, bg);
        drawOutline(graphics, x, y, w, h, border);
        graphics.fill(x, y, x + 2, y + h, strip);

        drawScaledString(graphics, option.code, x + 8, y + 7, lerpColor(DIM, effectiveAccent, on * 0.8F), 0.78F);

        int switchW = 28;
        int switchH = 12;
        int switchX = x + w - 10 - switchW;
        int switchY = y + (h - switchH) / 2;

        boolean enabled = isOptionEnabled(option);
        Component stateLabel = masterMuted
                ? Component.translatable(PREFIX + "master_off")
                : Component.translatable(PREFIX + (enabled ? "on" : "off"));
        int stateW = font.width(stateLabel);
        int stateX = switchX - 8 - stateW;
        int stateY = y + (h - 8) / 2;
        int stateColor = masterMuted ? DIM : lerpColor(DIM, activeAccent, on);
        graphics.drawString(font, stateLabel, stateX, stateY, stateColor, false);

        int trackBg = lerpColor(SLOT_BG, masterMuted ? 0xFF191624 : COMPLETE_SOFT, on);
        int trackBorder = lerpColor(CARD_BORDER, effectiveAccent, on * 0.85F);
        graphics.fill(switchX, switchY, switchX + switchW, switchY + switchH, trackBg);
        drawOutline(graphics, switchX, switchY, switchW, switchH, trackBorder);

        int thumbW = 10;
        int thumbH = switchH - 4;
        int thumbTravel = switchW - 4 - thumbW;
        int thumbX = switchX + 2 + Math.round(thumbTravel * on);
        int thumbY = switchY + 2;
        int thumbColor = lerpColor(MUTED, effectiveAccent, on);
        graphics.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, thumbColor);

        int textX = x + 24;
        int textMaxW = Math.max(30, stateX - textX - 10);
        int titleY = h >= 31 ? y + 5 : y + 4;
        int hintY = h >= 31 ? y + 18 : y + 15;
        int titleCol = masterMuted ? lerpColor(MUTED, TEXT, hover * 0.6F) : lerpColor(TEXT, 0xFFFFFFFF, hover);
        drawFitted(graphics, option.labelComponent, textX, titleY, textMaxW, titleCol);
        drawScaledFitted(graphics, option.hintComponent.getString(),
                textX, hintY, textMaxW, masterMuted ? DIM : MUTED, 0.82F);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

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
                double lx = local.x();
                double ly = local.y();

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
                            toggleOption(row.option());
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
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if ((key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) && listBottom > listTop) {
            scrollTarget = Mth.clamp(scrollTarget + (key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1) * (listBottom - listTop), 0, maxScroll());
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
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
    public boolean isPauseScreen() {
        return false;
    }

    void toggleOption(SettingOption option) {
        if (stack.isEmpty()) {
            return;
        }
        option.setEnabled(stack, !option.isEnabled(stack));
        refreshOptionCache();
        notifyChanged();
    }

    void resetDefaults() {
        if (stack.isEmpty()) {
            return;
        }
        boolean changed = false;
        for (SettingOption option : SettingOption.VALUES) {
            if (option.isEnabled(stack) != option.defaultValue) {
                option.setEnabled(stack, option.defaultValue);
                changed = true;
            }
        }
        if (changed) {
            refreshOptionCache();
            notifyChanged();
        }
    }

    boolean isOptionEnabled(SettingOption option) {
        return cachedOptionEnabled[option.ordinal()];
    }

    int effectiveEnabledCount() {
        return cachedEffectiveEnabledCount;
    }

    boolean isDefaultProfile() {
        return cachedDefaultProfile;
    }

    private void notifyChanged() {
        int mask = PlaybookSettings.maskOf(stack);
        if (slot instanceof CurioSlot) {
            PlaybookClientDisplay.acceptSettingsMask(mask);
            if (minecraft != null && minecraft.player != null) {
                PlaybookMaskTransformClient.acceptLocalSettingsMask(minecraft.player.getUUID(), mask);
            }
        }
        if (minecraft != null && minecraft.player != null && minecraft.player.containerMenu == menu
                && slot != null && serverSlotIndex >= 0) {
            ModNetwork.CHANNEL.sendToServer(new PlaybookSettingsUpdatePacket(menu.containerId, serverSlotIndex, mask));
        }
    }

    private void playClickSound() {
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private int maxScroll() {
        return Math.max(0, totalContentHeight - Math.max(0, listBottom - listTop));
    }

    private void dragScrollbar(double localY) {
        int visible = listBottom - listTop;
        int max = maxScroll();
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

    static float easeOutCubic(float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        float inv = 1.0F - c;
        return 1.0F - inv * inv * inv;
    }

    private void drawCardFrame(GuiGraphics graphics, int x, int y, int w, int h, boolean accentTopLeft) {
        graphics.fillGradient(x, y, x + w, y + h, CARD_BG_TOP, CARD_BG);
        drawOutline(graphics, x, y, w, h, CARD_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + 2, 0x18FFFFFF);
        if (accentTopLeft) {
            graphics.fill(x, y, x + Math.min(28, w), y + 1, ACCENT);
            graphics.fill(x, y, x + 1, y + Math.min(18, h), ACCENT);
        }
        graphics.fill(x + w - 7, y + h - 1, x + w, y + h, CARD_BEVEL);
        graphics.fill(x + w - 1, y + h - 7, x + w, y + h, CARD_BEVEL);
    }

    private void drawAccentBadge(GuiGraphics graphics, int ox, int oy, String text) {
        int w = scaledWidth(text, 0.72F) + 10;
        graphics.fill(ox, oy, ox + w, oy + 11, ACCENT);
        drawScaledString(graphics, text, ox + 5, oy + 3, ACCENT_TEXT, 0.72F);
    }

    private void drawDotGlyph(GuiGraphics graphics, int x, int y, int[] cells, int color) {
        for (int i = 0; i < 9; i++) {
            int gx = x + (i % 3) * 3;
            int gy = y + (i / 3) * 3;
            graphics.fill(gx, gy, gx + 2, gy + 2, cells[i] != 0 ? color : 0xFF1F1B2E);
        }
    }

    private void drawOutline(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        if (maxWidth <= 0) {
            return;
        }
        String raw = text.getString();
        if (font.width(raw) <= maxWidth) {
            graphics.drawString(font, text, x, y, color, false);
            return;
        }
        String ellipsis = "...";
        int cut = Math.max(0, maxWidth - font.width(ellipsis));
        graphics.drawString(font, font.plainSubstrByWidth(raw, cut) + ellipsis, x, y, color, false);
    }

    private int scaledWidth(String text, float scale) {
        return Math.round(font.width(text) * scale);
    }

    private void drawScaledString(GuiGraphics graphics, String text, int x, int y, int color, float scale) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }

    private void drawScaledFitted(GuiGraphics graphics, String text, int x, int y, int maxWidth, int color, float scale) {
        if (maxWidth <= 0 || text == null || text.isEmpty()) {
            return;
        }
        int unscaledMax = Math.max(1, (int) (maxWidth / scale));
        String fitted = text;
        if (font.width(text) > unscaledMax) {
            String ellipsis = "...";
            int cut = Math.max(0, unscaledMax - font.width(ellipsis));
            fitted = font.plainSubstrByWidth(text, cut) + ellipsis;
        }
        drawScaledString(graphics, fitted, x, y, color, scale);
    }

    private static int lerpColor(int a, int b, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int aa = (a >>> 24) & 0xFF, ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * c) << 24)
                | ((int) (ar + (br - ar) * c) << 16)
                | ((int) (ag + (bg - ag) * c) << 8)
                | (int) (ab + (bb - ab) * c);
    }

    private record Rect(int x, int y, int w, int h) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private record RowLayout(SettingOption option, int y, int height) {
    }
}
