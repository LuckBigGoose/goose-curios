package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.GooseCuriosMod;
import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.network.LovinsWrathProgressRequest;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.common.inventory.CosmeticCurioSlot;
import top.theillusivec4.curios.common.inventory.CurioSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class LovinsWrathScreen extends Screen {
    private static final String PREFIX = "gui.goose_curios.lovins_wrath.";
    private static final ResourceLocation ICONS = new ResourceLocation(GooseCuriosMod.MOD_ID, "textures/gui/lovins_wrath_icons.png");
    private static final int ICON_TEX_W = 128;
    private static final int ICON_TEX_H = 32;

    // Crimson Wrath tactical palette
    private static final int CARD_BG = 0xFF0D1015;
    private static final int CARD_BG_TOP = 0xFF131720;
    private static final int CARD_BORDER = 0xFF2B313C;
    private static final int CARD_BEVEL = 0xFF475060;
    private static final int DIVIDER = 0xFF232833;
    private static final int ROW_BG = 0xFF151922;
    private static final int ROW_HOVER = 0xFF202735;
    private static final int ROW_EXPANDED = 0xFF181D27;
    private static final int SLOT_BG = 0xFF0A0C11;
    private static final int BTN_BG = 0xFF141820;
    private static final int BTN_HOVER = 0xFF212836;
    private static final int ACCENT = 0xFFFF4D5A;
    private static final int ACCENT_SOFT = 0xFF33171D;
    private static final int ACCENT_TEXT = 0xFF140708;
    private static final int COMPLETE = 0xFF6EE7B7;
    private static final int TEXT = 0xFFE9EDF2;
    private static final int MUTED = 0xFF9AA3B2;
    private static final int DIM = 0xFF646E7E;
    private static final int LED_EMPTY = 0xFF222731;
    private static final int DROPDOWN_BG = 0xFF0B0E14;

    private static final int[][] NAV_GLYPHS = {
            {0, 1, 0, 1, 1, 1, 0, 1, 0}, // HUNTS
            {0, 0, 1, 0, 1, 1, 1, 1, 1}, // ATTRIBUTES
            {1, 1, 1, 1, 0, 1, 0, 1, 0}, // PACT
            {1, 0, 1, 0, 1, 0, 1, 0, 1}, // BACK
    };

    private static final Map<String, String> MOD_DISPLAY_NAME_CACHE = new ConcurrentHashMap<>();

    private final Screen parent;
    private final AbstractContainerMenu menu;
    private final Slot slot;
    private final TacticalPanelTarget panelTarget = new TacticalPanelTarget();

    private final Set<String> expanded = new HashSet<>();
    private final Set<String> selectedMods = new LinkedHashSet<>();
    private final List<Entry> entries = new ArrayList<>();
    private List<LovinsWrathHuntRows.ModOption> modOptions = List.of();

    private ItemStack displayed = ItemStack.EMPTY;
    private String revision = "";
    private LovinsWrathProgressView progressView;
    private LovinsWrathProgressRequest request;
    private int heartbeatTicks;
    private int summaryWrath = -1;
    private int summaryCompleted = -1;

    private int tab;
    private int filter;
    private String searchQuery = "";
    private int searchCursor;
    private boolean searchFocused;
    private boolean modDropdownOpen;
    private double modDropdownScroll;
    private double modDropdownScrollTarget;
    private int tickCounter;

    // Layout geometry (GUI units)
    private boolean use3D = true;
    private int stageW;
    private int topX, topY, topW, topH;
    private int leftX, coreY, leftW, coreH;
    private int navTopY, navCardH, navGap;
    private int mainX, mainY, mainW, mainH;
    private int toolbarTop, toolbarBottom;
    private int listTop;
    private int listBottom;
    private int totalContentHeight;
    private double scroll;
    private double scrollTarget;
    private boolean draggingScrollbar;

    // Toolbar hit-rects (main-card-local)
    private final Rect[] filterRects = {new Rect(0, 0, 0, 0), new Rect(0, 0, 0, 0), new Rect(0, 0, 0, 0)};
    private Rect modButtonRect = new Rect(0, 0, 0, 0);
    private Rect searchBoxRect = new Rect(0, 0, 0, 0);
    private Rect searchClearRect = new Rect(0, 0, 0, 0);
    private Rect dropdownRect = new Rect(0, 0, 0, 0);
    private Rect dropdownResetRect = new Rect(0, 0, 0, 0);

    // Rich motion state (entrance stagger, tab transition, nav hover/slide, dropdown unfold, LED & row hover)
    private float elapsedSeconds;
    private float tabTransition = 1.0F;
    private float contentFade = 1.0F;
    private float ledReveal;
    private float coreRatioAnim;
    private float dropdownAnim;
    private final float[] navHoverAnim = new float[4];
    private final float[] navActiveAnim = {1.0F, 0.0F, 0.0F, 0.0F};
    private final float[] filterHoverAnim = new float[3];
    private float[] rowHoverAnim = new float[0];
    private int cachedHuntTargetCount;
    private int cachedPactEntryCount;
    private List<FormattedCharSequence> cachedCovenantLines = List.of();
    private int cachedCovenantWrapW = -1;
    private final Map<String, Float> tierRevealAnim = new HashMap<>();
    private float tiltOffsetX;
    private float tiltOffsetY;
    private long lastFrameNanos;
    private boolean enteredOnce;

    // Cached projections from the active frame
    private TacticalPanelProjection topProjection;
    private TacticalPanelProjection coreProjection;
    private final TacticalPanelProjection[] navProjections = new TacticalPanelProjection[4];
    private TacticalPanelProjection mainProjection;

    // Screen-space tooltip captured during card drawing
    private List<Component> pendingTooltip;

    public LovinsWrathScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        super(Component.translatable("item.goose_curios.lovins_wrath"));
        this.parent = parent;
        this.menu = menu;
        this.slot = slot;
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
            contentFade = 1.0F;
            ledReveal = 0.0F;
            coreRatioAnim = 0.0F;
            lastFrameNanos = 0L;
        }
        if (request == null) {
            requestProgress();
        }
        rebuildProjections();
        refresh();
        rebuildRows();
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void computeLayout() {
        use3D = width >= 430 && height >= 230;
        boolean spacious = width >= 540 && height >= 300;
        int outerPadX = spacious ? 28 : 16;
        int outerPadY = spacious ? 22 : 14;
        stageW = Math.min(576, Math.max(250, width - outerPadX * 2));
        int stageH = Math.min(338, Math.max(168, height - outerPadY * 2));
        int stageLeft = (width - stageW) / 2;
        int stageTop = (height - stageH) / 2;

        topH = 34;
        topW = Math.min(stageW, Math.max(226, stageW * 54 / 100));
        topX = stageLeft;
        topY = stageTop;

        int topGap = stageH >= 285 ? 16 : stageH >= 230 ? 11 : 7;
        int bodyTop = topY + topH + topGap;
        int bodyH = Math.max(110, stageH - topH - topGap);
        int colGap = spacious ? 24 : use3D ? 16 : 8;
        leftW = Math.min(144, Math.max(106, stageW * 26 / 100));
        leftX = stageLeft;
        coreY = bodyTop;

        int coreGap = bodyH >= 230 ? 13 : bodyH >= 180 ? 9 : 5;
        navGap = bodyH >= 230 ? 8 : bodyH >= 180 ? 6 : 3;
        int minNavTotal = 4 * 16 + 3 * navGap;
        coreH = Math.min(84, Math.max(46, Math.min(bodyH * 33 / 100, bodyH - minNavTotal - coreGap)));

        navTopY = coreY + coreH + coreGap;
        int availNavH = Math.max(64, (coreY + bodyH) - navTopY);
        navCardH = Math.min(31, Math.max(15, (availNavH - navGap * 3) / 4));

        mainX = leftX + leftW + colGap;
        mainY = bodyTop;
        mainW = Math.max(136, stageW - leftW - colGap);
        mainH = bodyH;

        computeMainCardMetrics();
    }

    private void computeMainCardMetrics() {
        int headerBottom = 43;
        toolbarTop = headerBottom + 1;
        if (tab == 0) {
            int pad = 9;
            int y1 = toolbarTop + 4;
            int btnH = 16;
            int gap = 4;
            int w0 = Math.max(38, font.width("01 " + Component.translatable(PREFIX + "all").getString()) + 10);
            int w1 = Math.max(44, font.width("02 " + Component.translatable(PREFIX + "pending").getString()) + 10);
            int w2 = Math.max(44, font.width("03 " + Component.translatable(PREFIX + "completed").getString()) + 10);
            filterRects[0] = new Rect(pad, y1, w0, btnH);
            filterRects[1] = new Rect(filterRects[0].right() + gap, y1, w1, btnH);
            filterRects[2] = new Rect(filterRects[1].right() + gap, y1, w2, btnH);

            int modW = Math.min(116, Math.max(76, font.width(modDropdownLabel()) + 26));
            int afterFilters = filterRects[2].right() + gap + 2;
            int singleLineSearchW = mainW - pad - (afterFilters + modW + gap);
            if (singleLineSearchW >= 78) {
                modButtonRect = new Rect(afterFilters, y1, modW, btnH);
                searchBoxRect = new Rect(modButtonRect.right() + gap, y1, singleLineSearchW, btnH);
                toolbarBottom = y1 + btnH + 5;
            } else {
                int y2 = y1 + btnH + 4;
                int row2ModW = Math.min(modW, Math.max(74, (mainW - pad * 2 - gap) * 44 / 100));
                modButtonRect = new Rect(pad, y2, row2ModW, btnH);
                searchBoxRect = new Rect(modButtonRect.right() + gap, y2,
                        Math.max(40, mainW - pad - (modButtonRect.right() + gap)), btnH);
                toolbarBottom = y2 + btnH + 5;
            }
            searchClearRect = new Rect(searchBoxRect.right() - 13, searchBoxRect.y() + 2, 11, searchBoxRect.h() - 4);
            updateDropdownRect();
            listTop = toolbarBottom + 4;
        } else {
            toolbarBottom = headerBottom;
            listTop = headerBottom + 5;
        }
        listBottom = Math.max(listTop, mainH - 18);
    }

    private void updateDropdownRect() {
        int dropW = Math.min(mainW - 18, Math.max(132, modButtonRect.w() + 18));
        int dropX = Math.min(modButtonRect.x(), Math.max(9, mainW - 9 - dropW));
        int visibleItems = Math.min(6, Math.max(1, modOptions.size()));
        int dropH = 18 + visibleItems * 17 + 4;
        int maxDropH = Math.max(38, mainH - (modButtonRect.bottom() + 8));
        dropH = Math.min(dropH, maxDropH);
        dropdownRect = new Rect(dropX, modButtonRect.bottom() + 3, dropW, dropH);
        int resetW = font.width(Component.translatable(PREFIX + "mod_reset")) + 8;
        dropdownResetRect = new Rect(dropdownRect.right() - resetW - 4, dropdownRect.y() + 2, resetW, 13);
    }

    private void rebuildProjections() {
        float focal = Math.max(360.0F, Math.max(stageW, 340) * 1.08F);
        float baseLeftYaw = use3D ? 10.0F + tiltOffsetX : 0.0F;
        float baseMainYaw = use3D ? -6.5F + tiltOffsetX : 0.0F;
        float basePitch = use3D ? 1.1F + tiltOffsetY : 0.0F;

        // Staggered 3D entrance curves (matching the crisp floating arrival in the reference video)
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

        // Main card combines entrance + snappy 3D tab-switch pulse
        float mainIn = entranceCurve(0.05F);
        float tabEase = easeOutCubic(tabTransition);
        float mainOffsetX = (1.0F - mainIn) * 24.0F + (1.0F - tabEase) * 10.0F;
        float mainOffsetY = (1.0F - tabEase) * 7.0F;
        float mainYaw = baseMainYaw
                - (use3D ? (1.0F - mainIn) * 8.0F + (1.0F - tabEase) * 5.0F : 0.0F);
        mainProjection = TacticalPanelProjection.reuseOrCreate(mainProjection, width, height,
                mainX + mainOffsetX, mainY + mainOffsetY,
                mainW, mainH, 0.0F, 0.5F, mainYaw, basePitch, focal);
    }

    private float entranceCurve(float delaySec) {
        return easeOutCubic(Mth.clamp((elapsedSeconds - delaySec) / 0.28F, 0.0F, 1.0F));
    }

    static float easeOutCubic(float t) {
        float clamped = Mth.clamp(t, 0.0F, 1.0F);
        float inv = 1.0F - clamped;
        return 1.0F - inv * inv * inv;
    }

    @Override
    public void tick() {
        tickCounter++;
        if (minecraft == null || minecraft.player == null || minecraft.player.containerMenu != menu
                || !LovinsWrathItem.isLovinsWrath(slot.getItem())) {
            onClose();
            return;
        }
        if (request != null && (progressView == null || !progressView.unavailable()) && ++heartbeatTicks >= 100) {
            heartbeatTicks = 0;
            sendAction(LovinsWrathProgressRequest.KEEP_ALIVE);
        }
        refresh();
    }

    private void requestProgress() {
        UUID viewId = UUID.randomUUID();
        progressView = new LovinsWrathProgressView(viewId);
        heartbeatTicks = 0;
        if (slot instanceof CurioSlot curioSlot) {
            request = new LovinsWrathProgressRequest(viewId, LovinsWrathProgressRequest.OPEN, menu.containerId,
                    curioSlot.getSlotIndex(), false, curioSlot.getIdentifier(),
                    curioSlot instanceof CosmeticCurioSlot || curioSlot.isCosmetic());
            sendAction(LovinsWrathProgressRequest.OPEN);
            return;
        }
        int inventoryIndex = -1;
        if (minecraft != null && minecraft.player != null) {
            for (int i = 0; i < minecraft.player.getInventory().getContainerSize(); i++) {
                if (minecraft.player.getInventory().getItem(i) == slot.getItem()) {
                    inventoryIndex = i;
                    break;
                }
            }
        }
        int slotIndex = slot.index;
        if (inventoryIndex < 0 && parent instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
            // Creative catalog entries are previews, not server-owned items.
            slotIndex = -1;
        }
        request = new LovinsWrathProgressRequest(viewId, LovinsWrathProgressRequest.OPEN, menu.containerId,
                inventoryIndex >= 0 ? inventoryIndex : slotIndex, inventoryIndex >= 0);
        sendAction(LovinsWrathProgressRequest.OPEN);
    }

    private void sendAction(int action) {
        if (request != null && minecraft != null && minecraft.getConnection() != null) {
            ModNetwork.CHANNEL.sendToServer(request.withAction(action));
        }
    }

    public void acceptProgress(LovinsWrathProgressPacket packet) {
        if (progressView == null) {
            return;
        }
        var result = progressView.accept(packet);
        if (result == LovinsWrathProgressView.Result.RESYNC) {
            requestProgress();
        } else if (result == LovinsWrathProgressView.Result.UPDATED) {
            LovinsWrathClientState.update(progressView.wrath(), progressView.completed());
            if (ledReveal < 0.25F) {
                ledReveal = 0.0F;
            }
        }
        if (result == LovinsWrathProgressView.Result.UPDATED
                || result == LovinsWrathProgressView.Result.UNAVAILABLE
                || result == LovinsWrathProgressView.Result.RESYNC) {
            if (!refresh()) {
                rebuildRows();
            }
        }
    }

    private boolean refresh() {
        ItemStack current = slot.getItem();
        String currentRevision = LovinsWrathConfig.revision();
        int wrath = LovinsWrathClientState.wrath();
        int completed = LovinsWrathClientState.completed();
        if (!ItemStack.matches(current, displayed) || !revision.equals(currentRevision)
                || wrath != summaryWrath || completed != summaryCompleted) {
            displayed = current.copy();
            revision = currentRevision;
            summaryWrath = wrath;
            summaryCompleted = completed;
            modOptions = LovinsWrathHuntRows.modOptions(LovinsWrathConfig.growthTargets(), LovinsWrathScreen::resolveModDisplayName);
            selectedMods.retainAll(modOptions.stream().map(LovinsWrathHuntRows.ModOption::id).toList());
            computeMainCardMetrics();
            rebuildRows();
            return true;
        }
        return false;
    }

    private void rebuildRows() {
        entries.clear();
        totalContentHeight = 0;
        cachedHuntTargetCount = 0;
        cachedPactEntryCount = 0;
        cachedCovenantWrapW = -1;
        cachedCovenantLines = List.of();
        if (tab == 0) {
            buildHunts();
        } else if (tab == 1) {
            buildAttributes();
        } else {
            buildRules();
        }
        rowHoverAnim = new float[entries.size()];
        scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void addEntry(Entry entry) {
        entries.add(entry);
        if (entry.kind() == EntryKind.HUNT_TARGET) {
            cachedHuntTargetCount++;
        } else if (entry.kind() == EntryKind.PACT_ROW) {
            cachedPactEntryCount += entry.pactSlots().size();
        }
        totalContentHeight = entry.y() + entry.height() + 4;
    }

    private List<LovinsWrathHuntRows.CompiledTarget> compiledHuntTargets = List.of();
    private String compiledHuntRevision = "";
    private String compiledHuntLang = "";

    private List<LovinsWrathHuntRows.CompiledTarget> ensureCompiledHuntTargets() {
        String lang = minecraft != null && minecraft.getLanguageManager() != null
                ? minecraft.getLanguageManager().getSelected()
                : "";
        if (!revision.equals(compiledHuntRevision) || !lang.equals(compiledHuntLang)) {
            compiledHuntTargets = LovinsWrathHuntRows.compileTargets(
                    LovinsWrathConfig.growthTargets(), LovinsWrathScreen::resolveModDisplayName);
            compiledHuntRevision = revision;
            compiledHuntLang = lang;
            // 在后台守护线程预热 262 目标的 ICU4J 拼音索引，首次中文搜索零冻结
            List<String> texts = new ArrayList<>(compiledHuntTargets.size() + 32);
            Set<String> seenMod = new java.util.HashSet<>();
            for (int i = 0, n = compiledHuntTargets.size(); i < n; i++) {
                LovinsWrathHuntRows.CompiledTarget ct = compiledHuntTargets.get(i);
                texts.add(ct.normalizedLabel());
                if (seenMod.add(ct.normalizedModName())) {
                    texts.add(ct.normalizedModName());
                }
            }
            com.luckgoose.goosecurios.util.PinyinUtil.prewarmAsync(texts);
        }
        return compiledHuntTargets;
    }

    private static String formatTwoDigit(int idx) {
        return idx < 10 ? "0" + idx : Integer.toString(idx);
    }

    private void buildHunts() {
        if (progressView == null || !progressView.ready()
                || !revision.equals(progressView.configRevision())) {
            return;
        }
        CompoundTag progress = progressView.progress();
        List<LovinsWrathHuntRows.CompiledTarget> list = LovinsWrathHuntRows.filterCompiledTargets(
                ensureCompiledHuntTargets(), progress, filter, selectedMods, searchQuery);
        int idx = 0;
        for (int i = 0, n = list.size(); i < n; i++) {
            LovinsWrathHuntRows.CompiledTarget compiled = list.get(i);
            LovinsWrathConfig.GrowthTarget target = compiled.target();
            idx++;
            int kills = LovinsWrathMilestones.kills(progress, target.key());
            LovinsWrathMilestones.Milestone next = LovinsWrathHuntRows.findNextUnclaimedMilestone(target, progress);
            boolean done = next == null;
            int claimedCount = filter == 2 ? LovinsWrathHuntRows.countClaimedMilestones(target, progress) : 0;
            Component detail = filter == 2
                    ? Component.translatable(PREFIX + "claimed_count", claimedCount, target.milestones().size())
                    : done ? Component.translatable(PREFIX + "all_claimed")
                    : Component.translatable(PREFIX + "next", Math.min(kills, next.kills()), next.kills(), next.wrath());
            double barProgress = filter == 2
                    ? LovinsWrathHuntRows.completedRatio(target, progress)
                    : LovinsWrathHuntRows.nextCompletion(target, progress);
            String modName = compiled.modDisplayName();
            String pctText = filter == 2
                    ? Math.round(barProgress * 100.0D) + "%"
                    : done ? "MAX" : Math.round(barProgress * 100.0D) + "%";
            Component labelComp = compiled.labelComponent();
            List<Component> tooltip = List.of(
                    labelComp,
                    Component.literal(target.key() + " · " + modName),
                    detail
            );
            addEntry(new Entry(EntryKind.HUNT_TARGET, totalContentHeight, 40,
                    formatTwoDigit(idx),
                    labelComp, detail, modName, target.tag() ? "TAG" : target.key(), pctText,
                    barProgress, done, target.key(), tooltip, List.of()));
            if (expanded.contains(target.key())) {
                int tierIdx = 0;
                for (var milestone : LovinsWrathHuntRows.milestones(target, progress, filter)) {
                    tierIdx++;
                    boolean claimed = LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills());
                    addEntry(new Entry(EntryKind.HUNT_TIER, totalContentHeight - 1, 19,
                            formatTwoDigit(tierIdx),
                            Component.translatable(PREFIX + "threshold", milestone.kills()),
                            Component.translatable(PREFIX + (claimed ? "claimed" : "reward"), milestone.wrath()),
                            "", target.key(), "", -1.0D, claimed, target.key(), List.of(), List.of()));
                }
            }
        }
    }

    private void buildAttributes() {
        int wrath = LovinsWrathClientState.wrath();
        int idx = 0;
        for (var attribute : LovinsWrathConfig.attributes()) {
            idx++;
            var scale = attribute.scale();
            double value = attribute.displayValue(wrath);
            Component limit = scale.hasLimit() ? Component.literal(scale.formatLimit())
                    : Component.translatable("tooltip.goose_curios.lovins_wrath.growth.unlimited");
            String opKey = scale.operation().name().toLowerCase(Locale.ROOT);
            String opBadge = scale.operation().name();
            Component formula = Component.translatable(PREFIX + "formula", scale.format(scale.basePercent()),
                    scale.format(scale.perWrathPercent()), wrath);
            Component opDesc = Component.translatable(PREFIX + "operation." + opKey);
            double ratio = scale.hasLimit()
                    ? (scale.limit() > 0.0D ? Math.min(1.0D, value / scale.limit()) : 1.0D)
                    : Math.min(1.0D, 0.25D + wrath / 100.0D);
            boolean capped = scale.hasLimit() && value >= scale.limit();
            List<Component> tooltip = List.of(
                    attribute.label(),
                    Component.literal(attribute.id().toString()),
                    formula,
                    Component.translatable(PREFIX + "limit", limit),
                    opDesc
            );
            addEntry(new Entry(EntryKind.ATTRIBUTE, totalContentHeight, 48,
                    String.format(Locale.ROOT, "%02d", idx),
                    attribute.label(), formula, opBadge, attribute.id().toString(),
                    "+" + attribute.format(value), ratio, capped, limit.getString(), tooltip, List.of()));
        }
    }

    private void buildRules() {
        Component covenantDesc = Component.translatable(PREFIX
                + (LovinsWrathConfig.blockIronsSpellsDamage() ? "covenant_desc_irons" : "covenant_desc"));
        int wrapW = Math.max(80, mainW - 32);
        List<FormattedCharSequence> wrapped = font.split(covenantDesc, wrapW);
        int descH = 18 + Math.max(1, wrapped.size()) * 10 + 6;
        addEntry(new Entry(EntryKind.COVENANT_BANNER, totalContentHeight, descH,
                "", Component.literal("SPECIAL // COVENANT"), covenantDesc,
                "", "", "", -1.0D, false, null, List.of(), List.of()));

        addAllowedSection("WEAPONS", "weapons", LovinsWrathConfig.allowedWeapons(), false);
        addAllowedSection("ARMOR", "armor", LovinsWrathConfig.allowedArmor(), false);
        addAllowedSection("CURIOS", "curios", LovinsWrathConfig.allowedCurios(), true);
    }

    private void addAllowedSection(String code, String category, List<String> rawEntries, boolean includeSelf) {
        List<PactSlot> slots = new ArrayList<>();
        if (includeSelf) {
            slots.add(new PactSlot(displayed.getHoverName(), Component.translatable(PREFIX + "self"),
                    displayed, false, true));
        }
        for (String entry : rawEntries) {
            String value = entry.trim();
            boolean tag = value.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? value.substring(1).trim() : value);
            ItemStack icon = !tag && id != null
                    ? BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY)
                    : ItemStack.EMPTY;
            boolean gun = !icon.isEmpty() && ModList.get().isLoaded("tacz") && TaczClientCompat.isGun(icon);
            Component label = gun ? Component.translatable(PREFIX + "tacz_guns")
                    : icon.isEmpty() ? Component.literal(value) : icon.getHoverName();
            Component detail = Component.literal(value);
            if (gun) {
                icon = TaczClientCompat.representativeGun(icon);
            }
            slots.add(new PactSlot(label, detail, icon, tag, false));
        }
        if (slots.isEmpty()) {
            slots.add(new PactSlot(Component.translatable(PREFIX + "none"), Component.empty(),
                    ItemStack.EMPTY, false, false));
        }
        addEntry(new Entry(EntryKind.PACT_HEADER, totalContentHeight + 2, 16,
                "", Component.translatable(PREFIX + category), Component.empty(),
                code, "", slots.size() + "", -1.0D, false, null, List.of(), List.of()));
        int cols = mainW >= 230 ? 2 : 1;
        for (int i = 0; i < slots.size(); i += cols) {
            List<PactSlot> rowSlots = slots.subList(i, Math.min(slots.size(), i + cols));
            addEntry(new Entry(EntryKind.PACT_ROW, totalContentHeight, 28,
                    "", Component.empty(), Component.empty(), "", "", "", -1.0D, false, null, List.of(), rowSlots));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Compute dt & update all smooth UI animations
        float dt = computeDeltaTime();
        int hoveredNav = findHoveredNav(mouseX, mouseY);
        updateAnimations(dt, mouseX, mouseY, hoveredNav);
        rebuildProjections();
        pendingTooltip = null;

        // Smooth backdrop fade-in (mirrors reference video's soft dimming transition)
        float bgFade = easeOutCubic(Mth.clamp(elapsedSeconds / 0.22F, 0.0F, 1.0F));
        int topBg = withAlpha(0x090B0F, (int) (0xCC * bgFade));
        int botBg = withAlpha(0x05070A, (int) (0xE6 * bgFade));
        graphics.fillGradient(0, 0, width, height, topBg, botBg);

        // Exact panel-local hover coordinates via homography inverse
        TacticalPanelProjection.LocalPoint mainLocal = mainProjection.hitTest(mouseX, mouseY);
        int mainMx = mainLocal != null ? (int) Math.floor(mainLocal.x()) : -999;
        int mainMy = mainLocal != null ? (int) Math.floor(mainLocal.y()) : -999;

        // Smooth toolbar filter button hover interpolation
        float hoverLerp = 1.0F - (float) Math.exp(-dt * 16.0F);
        for (int i = 0; i < 3; i++) {
            float target = tab == 0 && filterRects[i].contains(mainMx, mainMy) ? 1.0F : 0.0F;
            filterHoverAnim[i] = approach(filterHoverAnim[i], target, hoverLerp, 1.0E-3F);
        }

        int backY = Math.max(navTopY + 3 * (navCardH + navGap), coreY + mainH - navCardH);
        panelTarget.beginFrame(graphics, minecraft, use3D);
        try {
            // 1. Top-Left 3D Identity Card（含实时脉冲呼吸灯与 3D 物品图标，始终重绘）
            float topAlpha = 0.94F * entranceCurve(0.00F);
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    0, topX, topY, 0L, false,
                    topProjection, -5.0F, 7.0F, topAlpha, use3D,
                    (ox, oy) -> drawTopIdentityCard(graphics, ox, oy));

            // 2. Left WRATH // CORE 3D Card（静态脏键缓存，稳态跳过 2D 光栅化）
            long coreKey = 17L;
            coreKey = TacticalPanelTarget.mixKey(coreKey, LovinsWrathClientState.wrath());
            coreKey = TacticalPanelTarget.mixKey(coreKey, LovinsWrathClientState.completed());
            coreKey = TacticalPanelTarget.mixKey(coreKey, LovinsWrathConfig.milestoneCount());
            coreKey = TacticalPanelTarget.mixQuantized(coreKey, coreRatioAnim, 1000.0F);
            coreKey = TacticalPanelTarget.mixKey(coreKey, leftW);
            coreKey = TacticalPanelTarget.mixKey(coreKey, coreH);
            float coreAlpha = 0.94F * entranceCurve(0.04F);
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    1, leftX, coreY, coreKey, true,
                    coreProjection, -5.0F, 7.0F, coreAlpha, use3D,
                    (ox, oy) -> drawCoreCard(graphics, ox, oy));

            // 3. Left Module Switcher 3D Cards（静态脏键缓存）
            for (int i = 0; i < 4; i++) {
                final int index = i;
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
                        (ox, oy) -> drawNavCard(graphics, ox, oy, index));
            }

            // 4. Right Main Hero 3D Card（含 3D 物品、搜索光标与悬停提示，保持每帧直绘于独立槽位）
            float mainAlpha = 0.95F * entranceCurve(0.05F) * (0.35F + 0.65F * easeOutCubic(tabTransition));
            panelTarget.renderCachedCard(graphics, minecraft, width, height,
                    6, mainX, mainY, 0L, false,
                    mainProjection, 6.0F, 8.0F, mainAlpha, use3D,
                    (ox, oy) -> drawMainCard(graphics, ox, oy, mainMx, mainMy, hoverLerp));
        } finally {
            panelTarget.endFrame(minecraft);
        }

        // 5. Screen-space floating tooltip
        if (pendingTooltip != null && !pendingTooltip.isEmpty()) {
            graphics.renderComponentTooltip(font, pendingTooltip, mouseX, mouseY);
        }
    }

    private float computeDeltaTime() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016F : Math.min(0.05F, (now - lastFrameNanos) / 1.0E9F);
        lastFrameNanos = now;
        return dt;
    }

    private int findHoveredNav(int mouseX, int mouseY) {
        for (int i = 0; i < 4; i++) {
            if (navProjections[i] != null && navProjections[i].hitTest(mouseX, mouseY) != null) {
                return i;
            }
        }
        return -1;
    }

    private void updateAnimations(float dt, int mouseX, int mouseY, int hoveredNav) {
        elapsedSeconds += dt;
        tabTransition = Math.min(1.0F, tabTransition + dt / 0.22F);
        contentFade = Math.min(1.0F, contentFade + dt / 0.18F);
        ledReveal = Math.min(1.0F, ledReveal + dt / 0.42F);

        float smooth = 1.0F - (float) Math.exp(-dt * 12.0F);
        float fast = 1.0F - (float) Math.exp(-dt * 18.0F);

        // Smooth mouse-tracking 3D tilt (responsive and clearly noticeable like the reference video)
        float targetX = use3D && width > 0 ? ((mouseX / (float) width) - 0.5F) * 6.5F : 0.0F;
        float targetY = use3D && height > 0 ? -((mouseY / (float) height) - 0.5F) * 4.5F : 0.0F;
        tiltOffsetX = approach(tiltOffsetX, targetX, smooth, 1.0E-3F);
        tiltOffsetY = approach(tiltOffsetY, targetY, smooth, 1.0E-3F);

        // Left module switcher smooth hover & active slide/glow transitions
        for (int i = 0; i < 4; i++) {
            float targetHover = hoveredNav == i ? 1.0F : 0.0F;
            float targetActive = (i < 3 && tab == i) ? 1.0F : 0.0F;
            navHoverAnim[i] = approach(navHoverAnim[i], targetHover, fast, 1.0E-3F);
            navActiveAnim[i] = approach(navActiveAnim[i], targetActive, smooth, 1.0E-3F);
        }

        // Core LED progress bar smooth fill animation
        int totalMs = LovinsWrathConfig.milestoneCount();
        float targetCoreRatio = totalMs > 0 ? (float) Math.min(1.0D, (double) LovinsWrathClientState.completed() / totalMs) : 0.0F;
        coreRatioAnim = approach(coreRatioAnim, targetCoreRatio, 1.0F - (float) Math.exp(-dt * 8.0F), 5.0E-4F);

        // Mod dropdown smooth unfold/fold animation
        float dropTarget = (tab == 0 && modDropdownOpen) ? 1.0F : 0.0F;
        dropdownAnim = approach(dropdownAnim, dropTarget, fast, 0.005F);

        // Smooth inertial scrolling
        if (!draggingScrollbar) {
            scrollTarget = Mth.clamp(scrollTarget, 0, maxScroll());
            scroll += (scrollTarget - scroll) * fast;
            if (Math.abs(scrollTarget - scroll) < 0.15D) {
                scroll = scrollTarget;
            }
        }
        modDropdownScrollTarget = Mth.clamp(modDropdownScrollTarget, 0, maxDropdownScroll());
        modDropdownScroll += (modDropdownScrollTarget - modDropdownScroll) * fast;
        if (Math.abs(modDropdownScrollTarget - modDropdownScroll) < 0.15D) {
            modDropdownScroll = modDropdownScrollTarget;
        }

        // Smooth tier reveal animation for newly expanded targets; prune finished entries so steady-state is zero-alloc
        if (!tierRevealAnim.isEmpty()) {
            var it = tierRevealAnim.entrySet().iterator();
            while (it.hasNext()) {
                var e = it.next();
                float next = e.getValue() + dt / 0.20F;
                if (next >= 1.0F) {
                    it.remove();
                } else {
                    e.setValue(next);
                }
            }
        }
    }

    private static float approach(float current, float target, float factor, float eps) {
        float diff = target - current;
        if (Math.abs(diff) <= eps) {
            return target;
        }
        return current + diff * factor;
    }

    private void drawTopIdentityCard(GuiGraphics graphics, int ox, int oy) {
        drawCardFrame(graphics, ox, oy, topW, topH, true);
        graphics.renderItem(displayed, ox + 8, oy + 3);
        drawFitted(graphics, Component.translatable("item.goose_curios.lovins_wrath"),
                ox + 28, oy + 7, topW - 36, TEXT);
        graphics.fill(ox + 8, oy + 21, ox + topW - 10, oy + 22, DIVIDER);

        String holder = minecraft != null && minecraft.player != null ? minecraft.player.getName().getString() : "-";
        String slotTag = formatSlotTag();
        boolean lost = progressView != null && progressView.unavailable();
        boolean live = progressView != null && progressView.ready() && revision.equals(progressView.configRevision());
        String syncTag = lost ? "SYNC // LOST" : live ? "SYNC // LIVE" : "SYNC // LOAD";
        float pulse = 0.70F + 0.30F * (float) Math.sin(elapsedSeconds * 3.5F);
        int syncColor = lost ? 0xFFF87171 : lerpColor(0xFF9E333C, ACCENT, pulse);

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

        // Draw HOLDER // <holder>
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

        // Draw SLOT // <slotTag>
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
        return request != null && request.inventory() ? "INV[" + request.slotIndex() + "]" : "SLOT[" + slot.index + "]";
    }

    private void drawCoreCard(GuiGraphics graphics, int ox, int oy) {
        drawCardFrame(graphics, ox, oy, leftW, coreH, true);
        drawAccentBadge(graphics, ox, oy, "WRATH // CORE");

        int wrath = LovinsWrathClientState.wrath();
        int completed = LovinsWrathClientState.completed();
        int total = LovinsWrathConfig.milestoneCount();
        int pct = (int) Math.round(coreRatioAnim * 100.0F);

        int labelY = oy + 19;
        drawScaledString(graphics, Component.translatable(PREFIX + "current_wrath").getString(), ox + 9, labelY, MUTED, 0.78F);
        String msLabel = Component.translatable(PREFIX + "milestones_label").getString();
        drawScaledString(graphics, msLabel, ox + leftW - 9 - scaledWidth(msLabel, 0.78F), labelY, MUTED, 0.78F);

        int numY = oy + 29;
        drawScaledString(graphics, Integer.toString(wrath), ox + 9, numY, TEXT, 1.55F);
        String ratioText = completed + " / " + total;
        drawScaledString(graphics, ratioText, ox + leftW - 9 - font.width(ratioText), numY + 4, TEXT, 1.0F);

        int barY = oy + coreH - 12;
        drawScaledString(graphics, "PROGRESS", ox + 9, barY - 8, DIM, 0.72F);
        String pctText = pct + "%";
        drawScaledString(graphics, pctText, ox + leftW - 9 - scaledWidth(pctText, 0.75F), barY - 8, TEXT, 0.75F);
        drawLedBar(graphics, ox + 9, barY, leftW - 18, 5, 10, coreRatioAnim, total > 0 && completed >= total);
    }

    private void drawNavCard(GuiGraphics graphics, int ox, int oy, int index) {
        float h = navHoverAnim[index];
        float a = navActiveAnim[index];

        int bg = lerpColor(lerpColor(CARD_BG, BTN_HOVER, h), ACCENT_SOFT, a);
        int border = lerpColor(lerpColor(CARD_BORDER, CARD_BEVEL, h), ACCENT, a);
        graphics.fill(ox, oy, ox + leftW, oy + navCardH, bg);
        drawOutline(graphics, ox, oy, leftW, navCardH, border);
        int barW = a > 0.5F ? 3 : 2;
        graphics.fill(ox, oy, ox + barW, oy + navCardH, lerpColor(CARD_BEVEL, ACCENT, Math.max(a, h * 0.55F)));

        String titleKey = switch (index) {
            case 0 -> PREFIX + "hunts";
            case 1 -> PREFIX + "attributes";
            case 2 -> PREFIX + "rules";
            default -> PREFIX + "back";
        };
        String subLabel = switch (index) {
            case 0 -> "HUNTS";
            case 1 -> "ATTRIBUTES";
            case 2 -> "PACT";
            default -> "BACK // ESC";
        };

        int textX = ox + 10;
        int avail = Math.max(20, leftW - 30);
        int titleColor = lerpColor(TEXT, 0xFFFFFFFF, Math.max(a, h));
        int subColor = lerpColor(DIM, ACCENT, a);
        if (navCardH >= 25) {
            drawFitted(graphics, Component.translatable(titleKey), textX, oy + 4, avail, titleColor);
            drawScaledFitted(graphics, subLabel, textX, oy + 15, avail, subColor, 0.72F);
        } else {
            drawFitted(graphics, Component.translatable(titleKey), textX, oy + (navCardH - 8) / 2, avail, titleColor);
        }

        // Signature 3x3 dot-matrix indicator on right with smooth glow transition
        drawDotMatrix(graphics, ox + leftW - 15, oy + (navCardH - 8) / 2, NAV_GLYPHS[index], a, h);
    }

    private void drawMainCard(GuiGraphics graphics, int ox, int oy, int localMx, int localMy, float hoverLerp) {
        drawCardFrame(graphics, ox, oy, mainW, mainH, false);

        // Subtle animated top accent sweep when switching tabs
        if (tabTransition < 0.99F) {
            float sweep = easeOutCubic(tabTransition);
            int sw = Math.max(18, (int) (mainW * (1.0F - sweep * 0.65F)));
            int sx = ox + (int) ((mainW - sw) * sweep);
            int sweepColor = lerpColor(CARD_BORDER, ACCENT, 1.0F - sweep);
            graphics.fill(sx, oy, sx + sw, oy + 2, sweepColor);
        }

        String badge = tab == 0 ? "HUNTS" : tab == 1 ? "ATTRIBUTES" : "PACT";
        drawAccentBadge(graphics, ox, oy, badge);

        String counter = tab == 0 ? countHuntTargets() + " TARGETS"
                : tab == 1 ? entries.size() + " MODIFIERS"
                : countPactEntries() + " ENTRIES";
        int chipW = scaledWidth(counter, 0.75F) + 8;
        int chipX = ox + mainW - 9 - chipW;
        int chipY = oy + 4;
        graphics.fill(chipX, chipY, chipX + chipW, chipY + 11, SLOT_BG);
        drawOutline(graphics, chipX, chipY, chipW, 11, CARD_BORDER);
        drawScaledString(graphics, counter, chipX + 4, chipY + 3, MUTED, 0.75F);

        // Header title & subtitle
        Component cardTitle = Component.translatable(PREFIX + (tab == 0 ? "hunts_title" : tab == 1 ? "attributes_title" : "rules_title"));
        String subtitle = tab == 0 ? "BOUNTY // MILESTONES" : tab == 1 ? "STATISTICS // SCALING" : "COVENANT // ALLOWLIST";
        drawScaledString(graphics, cardTitle.getString(), ox + 10, oy + 18, 0xFFFFFFFF, 1.15F);
        drawScaledString(graphics, subtitle, ox + 10, oy + 31, ACCENT, 0.75F);
        graphics.fill(ox + 9, oy + 42, ox + mainW - 9, oy + 43, DIVIDER);

        if (tab == 0) {
            drawHuntsToolbar(graphics, ox, oy, localMx, localMy);
        }

        // Scrollable content area
        boolean dropdownBlocksList = tab == 0 && dropdownAnim > 0.05F && dropdownRect.contains(localMx, localMy);
        float ledScale = easeOutCubic(ledReveal);
        if (listBottom > listTop) {
            graphics.enableScissor(ox + 7, oy + listTop, ox + mainW - 7, oy + listBottom);
            if (entries.isEmpty()) {
                drawEmptyState(graphics, ox, oy);
            } else {
                int entrySlideOffset = (int) ((1.0F - easeOutCubic(contentFade)) * 6.0F);
                for (int idx = 0; idx < entries.size(); idx++) {
                    Entry entry = entries.get(idx);
                    int ry = listTop + entry.y() - (int) scroll + entrySlideOffset;
                    if (ry + entry.height() < listTop || ry > listBottom) {
                        continue;
                    }
                    boolean hovered = !dropdownBlocksList
                            && localMx >= 9 && localMx < mainW - 12
                            && localMy >= Math.max(ry, listTop) && localMy < Math.min(ry + entry.height(), listBottom);
                    float hVal = idx < rowHoverAnim.length ? rowHoverAnim[idx] : 0.0F;
                    hVal += ((hovered ? 1.0F : 0.0F) - hVal) * hoverLerp;
                    if (idx < rowHoverAnim.length) {
                        rowHoverAnim[idx] = hVal;
                    }
                    drawEntry(graphics, ox, oy + ry, entry, hovered, hVal, ledScale, localMx, localMy - ry);
                }
            }
            graphics.disableScissor();
        }

        // Scrollbar
        if (maxScroll() > 0 && listBottom > listTop) {
            int visible = listBottom - listTop;
            int trackX = ox + mainW - 7;
            int handle = Math.min(visible, Math.max(12, visible * visible / Math.max(1, totalContentHeight)));
            int hy = oy + listTop + (int) ((visible - handle) * scroll / maxScroll());
            graphics.fill(trackX, oy + listTop, trackX + 3, oy + listBottom, LED_EMPTY);
            graphics.fill(trackX, hy, trackX + 3, hy + handle, draggingScrollbar ? ACCENT : MUTED);
        }

        // Footer strip
        graphics.fill(ox + 9, oy + mainH - 18, ox + mainW - 9, oy + mainH - 17, DIVIDER);
        Component footerHint = Component.translatable(PREFIX + "footer_hunts");
        String pageIndex = String.format(Locale.ROOT, "%02d / 03", tab + 1);
        int pageW = scaledWidth(pageIndex, 0.80F);
        drawScaledFitted(graphics, footerHint.getString(), ox + 10, oy + mainH - 12,
                Math.max(30, mainW - 24 - pageW), DIM, 0.78F);
        drawScaledString(graphics, pageIndex, ox + mainW - 10 - pageW, oy + mainH - 12, MUTED, 0.80F);

        // Animated Mod Multi-Select Dropdown
        if (tab == 0 && dropdownAnim > 0.01F) {
            drawModDropdown(graphics, ox, oy, localMx, localMy, easeOutCubic(dropdownAnim));
        }
    }

    private void drawHuntsToolbar(GuiGraphics graphics, int ox, int oy, int localMx, int localMy) {
        graphics.fill(ox + 1, oy + toolbarTop, ox + mainW - 1, oy + toolbarBottom, 0xFF0A0D12);
        graphics.fill(ox + 9, oy + toolbarBottom, ox + mainW - 9, oy + toolbarBottom + 1, DIVIDER);

        String[] keys = {"all", "pending", "completed"};
        for (int i = 0; i < 3; i++) {
            Rect r = filterRects[i];
            boolean active = filter == i;
            float h = filterHoverAnim[i];
            int bg = active ? ACCENT_SOFT : lerpColor(BTN_BG, BTN_HOVER, h);
            int border = active ? ACCENT : lerpColor(CARD_BORDER, CARD_BEVEL, h);
            graphics.fill(ox + r.x(), oy + r.y(), ox + r.right(), oy + r.bottom(), bg);
            drawOutline(graphics, ox + r.x(), oy + r.y(), r.w(), r.h(), border);
            if (active) {
                graphics.fill(ox + r.x(), oy + r.bottom() - 2, ox + r.right(), oy + r.bottom(), ACCENT);
            }
            String num = "0" + (i + 1) + " ";
            int nx = ox + r.x() + 5;
            int ty = oy + r.y() + 4;
            graphics.drawString(font, num, nx, ty, active ? ACCENT : DIM, false);
            graphics.drawString(font, Component.translatable(PREFIX + keys[i]), nx + font.width(num), ty,
                    active ? 0xFFFFFFFF : TEXT, false);
        }

        // Mod multi-select button
        boolean modActive = !selectedMods.isEmpty() || modDropdownOpen;
        boolean modOver = modButtonRect.contains(localMx, localMy);
        graphics.fill(ox + modButtonRect.x(), oy + modButtonRect.y(), ox + modButtonRect.right(), oy + modButtonRect.bottom(),
                modActive ? ACCENT_SOFT : modOver ? BTN_HOVER : BTN_BG);
        drawOutline(graphics, ox + modButtonRect.x(), oy + modButtonRect.y(), modButtonRect.w(), modButtonRect.h(),
                modActive ? ACCENT : modOver ? CARD_BEVEL : CARD_BORDER);
        if (!selectedMods.isEmpty()) {
            graphics.fill(ox + modButtonRect.x(), oy + modButtonRect.bottom() - 2,
                    ox + modButtonRect.right(), oy + modButtonRect.bottom(), ACCENT);
        }
        drawIcon(graphics, 4, 1, ox + modButtonRect.x() + 4, oy + modButtonRect.y() + 4, 8, modActive ? ACCENT : MUTED);
        drawFitted(graphics, Component.literal(modDropdownLabel()),
                ox + modButtonRect.x() + 14, oy + modButtonRect.y() + 4,
                Math.max(10, modButtonRect.w() - 26), modActive ? 0xFFFFFFFF : TEXT);
        drawIcon(graphics, modDropdownOpen ? 3 : 2, 0,
                ox + modButtonRect.right() - 11, oy + modButtonRect.y() + 4, 8, modActive ? ACCENT : MUTED);

        // Search input box
        boolean searchOver = searchBoxRect.contains(localMx, localMy);
        graphics.fill(ox + searchBoxRect.x(), oy + searchBoxRect.y(), ox + searchBoxRect.right(), oy + searchBoxRect.bottom(), SLOT_BG);
        drawOutline(graphics, ox + searchBoxRect.x(), oy + searchBoxRect.y(), searchBoxRect.w(), searchBoxRect.h(),
                searchFocused ? ACCENT : searchOver ? CARD_BEVEL : CARD_BORDER);
        drawIcon(graphics, 0, 0, ox + searchBoxRect.x() + 4, oy + searchBoxRect.y() + 4, 8, searchFocused ? ACCENT : MUTED);

        int textStartX = ox + searchBoxRect.x() + 14;
        int textAvail = Math.max(10, searchBoxRect.w() - (searchQuery.isEmpty() ? 18 : 28));
        int textY = oy + searchBoxRect.y() + 4;
        if (searchQuery.isEmpty() && !searchFocused) {
            drawFitted(graphics, Component.translatable(PREFIX + "search_placeholder"), textStartX, textY, textAvail, DIM);
        } else {
            String visibleQuery = visibleSearchSegment(textAvail);
            graphics.drawString(font, visibleQuery, textStartX, textY, 0xFFFFFFFF, false);
            if (searchFocused && (tickCounter / 8) % 2 == 0) {
                int caretOffset = Math.min(textAvail, font.width(visibleQuery.substring(0,
                        Math.min(visibleQuery.length(), Math.max(0, searchCursor - searchScrollOffset(textAvail))))));
                graphics.fill(textStartX + caretOffset, textY - 1, textStartX + caretOffset + 1, textY + 9, ACCENT);
            }
        }
        if (!searchQuery.isEmpty()) {
            boolean clearOver = searchClearRect.contains(localMx, localMy);
            drawIcon(graphics, 1, 0, ox + searchClearRect.x() + 2, oy + searchClearRect.y() + 2, 7,
                    clearOver ? ACCENT : MUTED);
        }
    }

    private void drawModDropdown(GuiGraphics graphics, int ox, int oy, int localMx, int localMy, float progress) {
        int dx = ox + dropdownRect.x();
        int dy = oy + dropdownRect.y();
        int dw = dropdownRect.w();
        int dh = Math.max(18, Math.round(dropdownRect.h() * progress));

        graphics.fill(dx + 2, dy + 2, dx + dw + 2, dy + dh + 2, 0x88000000);
        graphics.fill(dx, dy, dx + dw, dy + dh, DROPDOWN_BG);
        drawOutline(graphics, dx, dy, dw, dh, CARD_BEVEL);
        graphics.fill(dx, dy, dx + Math.min(dw, 22), dy + 1, ACCENT);

        drawScaledString(graphics, "MOD FILTER", dx + 6, dy + 5, DIM, 0.72F);
        boolean resetOver = dropdownResetRect.contains(localMx, localMy);
        drawScaledString(graphics, Component.translatable(PREFIX + "mod_reset").getString(),
                ox + dropdownResetRect.x() + 2, dy + 5, resetOver ? 0xFFFFFFFF : ACCENT, 0.76F);
        graphics.fill(dx + 4, dy + 16, dx + dw - 4, dy + 17, DIVIDER);

        int listY = dy + 18;
        int listH = Math.max(0, dh - 20);
        if (listH <= 0) {
            return;
        }
        graphics.enableScissor(dx + 1, listY, dx + dw - 1, listY + listH);
        int itemH = 17;
        for (int i = 0; i < modOptions.size(); i++) {
            LovinsWrathHuntRows.ModOption option = modOptions.get(i);
            int iy = listY + i * itemH - (int) modDropdownScroll;
            if (iy + itemH < listY || iy > listY + listH) {
                continue;
            }
            boolean selected = selectedMods.contains(option.id());
            boolean over = localMx >= dropdownRect.x() + 1 && localMx < dropdownRect.right() - 1
                    && localMy >= Math.max(iy - oy, dropdownRect.y() + 18)
                    && localMy < Math.min(iy - oy + itemH, dropdownRect.y() + dh - 2);
            if (selected) {
                graphics.fill(dx + 1, iy, dx + dw - 1, iy + itemH, ACCENT_SOFT);
            } else if (over) {
                graphics.fill(dx + 1, iy, dx + dw - 1, iy + itemH, ROW_HOVER);
            }
            graphics.fill(dx + 4, iy + itemH - 1, dx + dw - 4, iy + itemH, 0xFF171B23);

            int cbX = dx + 6;
            int cbY = iy + 4;
            graphics.fill(cbX, cbY, cbX + 9, cbY + 9, selected ? ACCENT : SLOT_BG);
            drawOutline(graphics, cbX, cbY, 9, 9, selected ? ACCENT : CARD_BEVEL);
            if (selected) {
                drawIcon(graphics, 4, 0, cbX + 1, cbY + 1, 7, ACCENT_TEXT);
            }

            String countStr = Integer.toString(option.count());
            int countW = scaledWidth(countStr, 0.78F);
            int nameX = cbX + 13;
            int nameAvail = Math.max(12, dw - (nameX - dx) - countW - 10);
            drawFitted(graphics, Component.literal(option.displayName()), nameX, iy + 5, nameAvail,
                    selected ? 0xFFFFFFFF : TEXT);
            drawScaledString(graphics, countStr, dx + dw - 6 - countW, iy + 5, MUTED, 0.78F);
        }
        graphics.disableScissor();
    }

    private void drawEmptyState(GuiGraphics graphics, int ox, int oy) {
        String key = "empty";
        if (tab == 0 && progressView != null) {
            if (progressView.unavailable()) {
                key = "unavailable";
            } else if (!progressView.ready() || !revision.equals(progressView.configRevision())) {
                key = "loading";
            } else if (!selectedMods.isEmpty() || !searchQuery.isBlank()) {
                key = "no_match";
            }
        }
        int boxX = ox + 12;
        int boxY = oy + listTop + 8;
        int boxW = mainW - 24;
        int boxH = Math.min(56, Math.max(30, listBottom - listTop - 16));
        graphics.fill(boxX, boxY, boxX + boxW, boxY + boxH, 0xFF0E1117);
        drawOutline(graphics, boxX, boxY, boxW, boxH, "unavailable".equals(key) ? ACCENT : CARD_BORDER);
        if ("unavailable".equals(key)) {
            drawIcon(graphics, 5, 1, boxX + 8, boxY + (boxH - 10) / 2, 10, ACCENT);
            drawFitted(graphics, Component.translatable(PREFIX + key), boxX + 22, boxY + (boxH - 8) / 2, boxW - 30, TEXT);
        } else {
            Component msg = Component.translatable(PREFIX + key);
            int mw = Math.min(boxW - 16, font.width(msg));
            drawFitted(graphics, msg, boxX + (boxW - mw) / 2, boxY + (boxH - 8) / 2, boxW - 16, MUTED);
        }
    }

    private void drawEntry(GuiGraphics graphics, int ox, int y, Entry entry, boolean hovered,
                           float hoverAnim, float ledScale, int localMx, int relY) {
        int rx = ox + 9;
        int rw = mainW - 20;
        switch (entry.kind()) {
            case HUNT_TARGET -> drawHuntTargetRow(graphics, rx, y, rw, entry, hovered, hoverAnim, ledScale);
            case HUNT_TIER -> drawHuntTierRow(graphics, rx, y, rw, entry);
            case ATTRIBUTE -> drawAttributeRow(graphics, rx, y, rw, entry, hovered, hoverAnim, ledScale);
            case COVENANT_BANNER -> drawCovenantBanner(graphics, rx, y, rw, entry);
            case PACT_HEADER -> drawPactHeader(graphics, rx, y, rw, entry);
            case PACT_ROW -> drawPactSlotsRow(graphics, rx, y, rw, entry, hovered, localMx - 9, relY);
        }
    }

    private void drawHuntTargetRow(GuiGraphics graphics, int x, int y, int w, Entry entry,
                                   boolean hovered, float hoverAnim, float ledScale) {
        boolean isExpanded = entry.key() != null && expanded.contains(entry.key());
        int baseBg = isExpanded ? ROW_EXPANDED : ROW_BG;
        int bg = lerpColor(baseBg, ROW_HOVER, hoverAnim);
        int border = isExpanded ? ACCENT : lerpColor(CARD_BORDER, CARD_BEVEL, hoverAnim);
        graphics.fill(x, y, x + w, y + entry.height(), bg);
        drawOutline(graphics, x, y, w, entry.height(), border);
        if (hoverAnim > 0.05F && !isExpanded) {
            graphics.fill(x, y, x + 2, y + entry.height(), lerpColor(CARD_BEVEL, ACCENT, hoverAnim));
        }

        drawScaledString(graphics, entry.index(), x + 6, y + 6, DIM, 0.80F);
        int nameX = x + 20;

        int toggleSize = 11;
        int toggleX = x + w - 6 - toggleSize;
        int toggleY = y + 5;
        graphics.fill(toggleX, toggleY, toggleX + toggleSize, toggleY + toggleSize, SLOT_BG);
        drawOutline(graphics, toggleX, toggleY, toggleSize, toggleSize, isExpanded ? ACCENT : border);
        drawIcon(graphics, isExpanded ? 6 : 5, 0, toggleX + 2, toggleY + 2, 7, isExpanded ? ACCENT : MUTED);

        int pctW = scaledWidth(entry.rightValue(), 0.82F);
        int pctX = toggleX - 5 - pctW;
        drawScaledString(graphics, entry.rightValue(), pctX, y + 6, entry.highlight() ? COMPLETE : ACCENT, 0.82F);

        int titleAvail = Math.max(24, pctX - nameX - 6);
        int rawTitleW = font.width(entry.title());
        int nameW = Math.min(titleAvail, rawTitleW);
        drawFittedWithWidth(graphics, entry.title(), nameX, y + 5, titleAvail, entry.highlight() ? COMPLETE : TEXT, rawTitleW);

        int pillX = nameX + nameW + 5;
        int pillW = scaledWidth(entry.badge(), 0.72F) + 6;
        if (!entry.badge().isEmpty() && pillX + pillW < pctX - 4) {
            graphics.fill(pillX, y + 5, pillX + pillW, y + 14, 0xFF1F2430);
            drawOutline(graphics, pillX, y + 5, pillW, 9, CARD_BORDER);
            drawScaledString(graphics, entry.badge(), pillX + 3, y + 7, MUTED, 0.72F);
            int idX = pillX + pillW + 4;
            int idAvail = pctX - idX - 4;
            if (idAvail > 32) {
                drawScaledFitted(graphics, entry.subId(), idX, y + 7, idAvail, DIM, 0.72F);
            }
        }

        drawFitted(graphics, entry.detail(), nameX, y + 17, Math.max(20, w - 30), MUTED);
        drawLedBar(graphics, nameX, y + 30, Math.max(24, w - 26), 5, 16, entry.progress() * ledScale, entry.highlight());

        if (hovered && !entry.tooltip().isEmpty()) {
            pendingTooltip = entry.tooltip();
        }
    }

    private void drawHuntTierRow(GuiGraphics graphics, int x, int y, int w, Entry entry) {
        float reveal = easeOutCubic(tierRevealAnim.getOrDefault(entry.key(), 1.0F));
        int slideX = Math.round((1.0F - reveal) * -8.0F);
        int ix = x + 12 + slideX;
        int iw = Math.max(24, w - 12);
        graphics.fill(ix, y, ix + iw, y + entry.height(), entry.highlight() ? 0xFF12181B : 0xFF0E1117);
        drawOutline(graphics, ix, y, iw, entry.height(), 0xFF212631);
        graphics.fill(ix, y, ix + 2, y + entry.height(), ACCENT);

        drawScaledString(graphics, entry.index(), ix + 6, y + 6, DIM, 0.75F);
        int dotColor = entry.highlight() ? COMPLETE : DIM;
        graphics.fill(ix + 18, y + 8, ix + 21, y + 11, dotColor);

        int rewardW = font.width(entry.detail());
        int rewardX = ix + iw - 6 - rewardW;
        graphics.drawString(font, entry.detail(), rewardX, y + 6, entry.highlight() ? COMPLETE : ACCENT, false);
        drawFitted(graphics, entry.title(), ix + 25, y + 6, Math.max(20, rewardX - (ix + 25) - 8),
                entry.highlight() ? TEXT : MUTED);
    }

    private void drawAttributeRow(GuiGraphics graphics, int x, int y, int w, Entry entry,
                                  boolean hovered, float hoverAnim, float ledScale) {
        int bg = lerpColor(ROW_BG, ROW_HOVER, hoverAnim);
        int border = lerpColor(CARD_BORDER, CARD_BEVEL, hoverAnim);
        graphics.fill(x, y, x + w, y + entry.height(), bg);
        drawOutline(graphics, x, y, w, entry.height(), border);
        if (hoverAnim > 0.05F) {
            graphics.fill(x, y, x + 2, y + entry.height(), lerpColor(CARD_BEVEL, ACCENT, hoverAnim));
        }

        drawScaledString(graphics, entry.index(), x + 6, y + 6, DIM, 0.80F);
        int contentX = x + 20;

        int bonusW = scaledWidth(entry.rightValue(), 1.05F);
        int bonusX = x + w - 7 - bonusW;
        drawScaledString(graphics, entry.rightValue(), bonusX, y + 5, ACCENT, 1.05F);

        int labelAvail = Math.max(20, bonusX - contentX - 6);
        int rawLabelW = font.width(entry.title());
        int labelW = Math.min(labelAvail, rawLabelW);
        drawFittedWithWidth(graphics, entry.title(), contentX, y + 5, labelAvail, TEXT, rawLabelW);

        int opX = contentX + labelW + 5;
        int opW = scaledWidth(entry.badge(), 0.68F) + 6;
        if (opX + opW < bonusX - 4) {
            graphics.fill(opX, y + 5, opX + opW, y + 14, SLOT_BG);
            drawOutline(graphics, opX, y + 5, opW, 9, CARD_BORDER);
            drawScaledString(graphics, entry.badge(), opX + 3, y + 7, MUTED, 0.68F);
        }

        String limitStr = "LIMIT: " + entry.key();
        int limitW = scaledWidth(limitStr, 0.72F);
        drawScaledFitted(graphics, entry.subId(), contentX, y + 16, Math.max(20, w - 34 - limitW), DIM, 0.72F);
        drawScaledString(graphics, limitStr, x + w - 7 - limitW, y + 16, MUTED, 0.72F);

        drawLedBar(graphics, contentX, y + 25, Math.max(24, w - 27), 5, 16, entry.progress() * ledScale, entry.highlight());
        drawScaledFitted(graphics, entry.detail().getString(), contentX, y + 35, Math.max(24, w - 27), MUTED, 0.75F);

        if (hovered && !entry.tooltip().isEmpty()) {
            pendingTooltip = entry.tooltip();
        }
    }

    private void drawCovenantBanner(GuiGraphics graphics, int x, int y, int w, Entry entry) {
        graphics.fill(x, y, x + w, y + entry.height(), SLOT_BG);
        drawOutline(graphics, x, y, w, entry.height(), CARD_BORDER);
        graphics.fill(x, y, x + 2, y + entry.height(), ACCENT);

        drawIcon(graphics, 5, 1, x + 7, y + 5, 8, ACCENT);
        drawScaledString(graphics, entry.title().getString(), x + 18, y + 6, ACCENT, 0.78F);

        int wrapW = Math.max(60, w - 16);
        if (cachedCovenantWrapW != wrapW) {
            cachedCovenantWrapW = wrapW;
            cachedCovenantLines = font.split(entry.detail(), wrapW);
        }
        int ly = y + 17;
        for (FormattedCharSequence line : cachedCovenantLines) {
            graphics.drawString(font, line, x + 8, ly, TEXT, false);
            ly += 10;
        }
    }

    private void drawPactHeader(GuiGraphics graphics, int x, int y, int w, Entry entry) {
        graphics.fill(x, y + 3, x + 2, y + 12, ACCENT);
        graphics.drawString(font, entry.title(), x + 6, y + 4, TEXT, false);
        int codeX = x + 10 + font.width(entry.title());
        drawScaledString(graphics, "// " + entry.badge(), codeX, y + 5, DIM, 0.76F);
        String cnt = entry.rightValue() + " ITEM(S)";
        drawScaledString(graphics, cnt, x + w - scaledWidth(cnt, 0.74F), y + 5, DIM, 0.74F);
    }

    private void drawPactSlotsRow(GuiGraphics graphics, int x, int y, int w, Entry entry,
                                  boolean rowHovered, int relX, int relY) {
        int cols = mainW >= 230 ? 2 : 1;
        int gap = 6;
        int cellW = cols == 2 ? (w - gap) / 2 : w;
        for (int c = 0; c < entry.pactSlots().size(); c++) {
            PactSlot ps = entry.pactSlots().get(c);
            int cx = x + c * (cellW + gap);
            boolean over = rowHovered
                    && relX >= c * (cellW + gap) && relX < c * (cellW + gap) + cellW
                    && relY >= 0 && relY < entry.height();
            graphics.fill(cx, y, cx + cellW, y + entry.height(), over ? ROW_HOVER : SLOT_BG);
            drawOutline(graphics, cx, y, cellW, entry.height(), over ? ACCENT : CARD_BORDER);

            int textX = cx + 6;
            if (!ps.icon().isEmpty()) {
                graphics.renderItem(ps.icon(), cx + 5, y + 6);
                textX = cx + 25;
            } else if (ps.isTag()) {
                graphics.fill(cx + 5, y + 6, cx + 21, y + 22, 0xFF141822);
                drawOutline(graphics, cx + 5, y + 6, 16, 16, CARD_BORDER);
                drawIcon(graphics, 3, 1, cx + 8, y + 9, 10, ACCENT);
                textX = cx + 25;
            }
            int avail = Math.max(12, cellW - (textX - cx) - 5);
            drawFitted(graphics, ps.label(), textX, y + 5, avail, TEXT);
            if (!ps.detail().getString().isEmpty()) {
                drawScaledFitted(graphics, ps.detail().getString(), textX, y + 16, avail,
                        ps.isSelf() ? ACCENT : DIM, 0.74F);
            }
            if (over) {
                List<Component> tip = new ArrayList<>();
                tip.add(ps.label());
                if (!ps.detail().getString().isEmpty()) {
                    tip.add(ps.detail());
                }
                pendingTooltip = tip;
            }
        }
    }

    private void drawCardFrame(GuiGraphics graphics, int ox, int oy, int w, int h, boolean bevelLeft) {
        graphics.fillGradient(ox, oy, ox + w, oy + h, CARD_BG_TOP, CARD_BG);
        drawOutline(graphics, ox, oy, w, h, CARD_BORDER);
        if (bevelLeft) {
            graphics.fill(ox, oy, ox + 2, oy + h, CARD_BEVEL);
        } else {
            graphics.fill(ox + w - 2, oy, ox + w, oy + h, CARD_BEVEL);
        }
        graphics.fill(ox, oy, ox + Math.min(20, w), oy + 2, ACCENT);
        graphics.fill(ox + w - 9, oy + h - 1, ox + w, oy + h, CARD_BEVEL);
        graphics.fill(ox + w - 1, oy + h - 9, ox + w, oy + h, CARD_BEVEL);
    }

    private void drawAccentBadge(GuiGraphics graphics, int ox, int oy, String text) {
        int bw = scaledWidth(text, 0.76F) + 12;
        int bh = 12;
        graphics.fill(ox, oy, ox + bw, oy + bh, ACCENT);
        drawScaledString(graphics, text, ox + 6, oy + 3, ACCENT_TEXT, 0.76F);
    }

    private void drawLedBar(GuiGraphics graphics, int x, int y, int width, int height, int segments, double ratio, boolean complete) {
        int gap = 2;
        int segCount = Math.max(4, Math.min(segments, (width + gap) / 4));
        int filled = (int) Math.round(Mth.clamp(ratio, 0.0D, 1.0D) * segCount);
        int color = complete ? COMPLETE : ACCENT;
        for (int i = 0; i < segCount; i++) {
            int sx0 = x + i * width / segCount;
            int sx1 = x + (i + 1) * width / segCount - gap;
            if (sx1 <= sx0) {
                sx1 = sx0 + 1;
            }
            graphics.fill(sx0, y, sx1, y + height, i < filled ? color : LED_EMPTY);
        }
    }

    private void drawDotMatrix(GuiGraphics graphics, int x, int y, int[] pattern, float activeAnim, float hoverAnim) {
        float glow = Math.max(activeAnim, hoverAnim * 0.45F);
        int litColor = lerpColor(0xFF6A7385, ACCENT, glow);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                int v = pattern[r * 3 + c];
                int color = v == 0 ? 0xFF222731 : litColor;
                int px = x + c * 3;
                int py = y + r * 3;
                graphics.fill(px, py, px + 2, py + 2, color);
            }
        }
    }

    private void drawIcon(GuiGraphics graphics, int col, int row, int x, int y, int size, int argb) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >>> 16) & 0xFF) / 255.0F;
        float g = ((argb >>> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(r, g, b, a);
        graphics.blit(ICONS, x, y, size, size, col * 16.0F, row * 16.0F, 16, 16, ICON_TEX_W, ICON_TEX_H);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void drawOutline(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static int lerpColor(int from, int to, float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        int a = (int) Mth.lerp(c, (from >>> 24) & 0xFF, (to >>> 24) & 0xFF);
        int r = (int) Mth.lerp(c, (from >>> 16) & 0xFF, (to >>> 16) & 0xFF);
        int g = (int) Mth.lerp(c, (from >>> 8) & 0xFF, (to >>> 8) & 0xFF);
        int b = (int) Mth.lerp(c, from & 0xFF, to & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int withAlpha(int rgb, int alpha) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y, int available, int color) {
        if (available <= 0) {
            return;
        }
        drawFittedWithWidth(graphics, text, x, y, available, color, font.width(text));
    }

    private void drawFittedWithWidth(GuiGraphics graphics, Component text, int x, int y, int available, int color, int measuredWidth) {
        if (available <= 0) {
            return;
        }
        if (measuredWidth <= available) {
            graphics.drawString(font, text, x, y, color, false);
        } else {
            graphics.drawString(font, font.plainSubstrByWidth(text.getString(), Math.max(0, available - font.width("..."))) + "...", x, y, color, false);
        }
    }

    private void drawScaledString(GuiGraphics graphics, String text, int x, int y, int color, float scale) {
        if (scale == 1.0F) {
            graphics.drawString(font, text, x, y, color, false);
            return;
        }
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        graphics.drawString(font, text, 0, 0, color, false);
        pose.popPose();
    }

    private void drawScaledFitted(GuiGraphics graphics, String text, int x, int y, int available, int color, float scale) {
        if (available <= 0) {
            return;
        }
        int unscaledAvail = (int) Math.floor(available / scale);
        String clipped = font.width(text) <= unscaledAvail
                ? text
                : font.plainSubstrByWidth(text, Math.max(0, unscaledAvail - font.width("..."))) + "...";
        drawScaledString(graphics, clipped, x, y, color, scale);
    }

    private int scaledWidth(String text, float scale) {
        return (int) Math.ceil(font.width(text) * scale);
    }

    private String modDropdownLabel() {
        if (selectedMods.isEmpty()) {
            return Component.translatable(PREFIX + "mod_all").getString();
        }
        if (selectedMods.size() == 1) {
            String only = selectedMods.iterator().next();
            return Component.translatable(PREFIX + "mod_single", resolveModDisplayName(only)).getString();
        }
        return Component.translatable(PREFIX + "mod_selected", selectedMods.size()).getString();
    }

    private int countHuntTargets() {
        return cachedHuntTargetCount;
    }

    private int countPactEntries() {
        return cachedPactEntryCount;
    }

    private static String resolveModDisplayName(String namespace) {
        if ("minecraft".equals(namespace)) {
            return "Minecraft";
        }
        return MOD_DISPLAY_NAME_CACHE.computeIfAbsent(namespace, ns ->
                ModList.get().getModContainerById(ns)
                        .map(container -> container.getModInfo().getDisplayName())
                        .orElse(ns));
    }

    private int maxScroll() {
        int visible = listBottom - listTop;
        return visible <= 0 ? 0 : Math.max(0, totalContentHeight - visible);
    }

    private int maxDropdownScroll() {
        int listH = Math.max(0, dropdownRect.h() - 20);
        return Math.max(0, modOptions.size() * 17 - listH);
    }

    private void dragScrollbar(double localY) {
        int visible = listBottom - listTop;
        if (visible <= 0) {
            scroll = 0;
            scrollTarget = 0;
            return;
        }
        scroll = Mth.clamp((localY - listTop) / visible, 0, 1) * maxScroll();
        scrollTarget = scroll;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        TacticalPanelProjection.LocalPoint local = mainProjection != null ? mainProjection.hitTest(mouseX, mouseY) : null;
        if (local != null) {
            if (tab == 0 && modDropdownOpen && dropdownRect.contains(local.x(), local.y())) {
                modDropdownScrollTarget = Mth.clamp(modDropdownScrollTarget - delta * 22.0D, 0, maxDropdownScroll());
                return true;
            }
            if (local.y() >= listTop && local.y() < listBottom) {
                scrollTarget = Mth.clamp(scrollTarget - delta * 36.0D, 0, maxScroll());
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) {
            return super.mouseClicked(mouseX, mouseY, button);
        }

        // Check left 3D module switcher cards
        for (int i = 0; i < 4; i++) {
            if (navProjections[i] != null && navProjections[i].hitTest(mouseX, mouseY) != null) {
                modDropdownOpen = false;
                searchFocused = false;
                if (i == 3) {
                    onClose();
                } else if (tab != i) {
                    tab = i;
                    scroll = 0;
                    scrollTarget = 0;
                    tabTransition = 0.0F;
                    contentFade = 0.0F;
                    ledReveal = 0.0F;
                    computeMainCardMetrics();
                    rebuildRows();
                }
                return true;
            }
        }

        TacticalPanelProjection.LocalPoint local = mainProjection != null ? mainProjection.hitTest(mouseX, mouseY) : null;
        if (local == null) {
            modDropdownOpen = false;
            searchFocused = false;
            return super.mouseClicked(mouseX, mouseY, button);
        }

        double lx = local.x();
        double ly = local.y();

        // Active Mod Multi-Select Dropdown consumes clicks first
        if (tab == 0 && modDropdownOpen) {
            if (dropdownRect.contains(lx, ly)) {
                searchFocused = false;
                if (dropdownResetRect.contains(lx, ly)) {
                    selectedMods.clear();
                    scroll = 0;
                    scrollTarget = 0;
                    contentFade = 0.0F;
                    computeMainCardMetrics();
                    rebuildRows();
                    return true;
                }
                int listY = dropdownRect.y() + 18;
                if (ly >= listY && ly < dropdownRect.bottom() - 2) {
                    int idx = (int) ((ly - listY + modDropdownScroll) / 17.0D);
                    if (idx >= 0 && idx < modOptions.size()) {
                        String id = modOptions.get(idx).id();
                        if (!selectedMods.add(id)) {
                            selectedMods.remove(id);
                        }
                        scroll = 0;
                        scrollTarget = 0;
                        contentFade = 0.0F;
                        computeMainCardMetrics();
                        rebuildRows();
                    }
                }
                return true;
            }
            if (!modButtonRect.contains(lx, ly)) {
                modDropdownOpen = false;
            }
        }

        // Hunts toolbar controls
        if (tab == 0) {
            for (int i = 0; i < 3; i++) {
                if (filterRects[i].contains(lx, ly)) {
                    searchFocused = false;
                    modDropdownOpen = false;
                    if (filter != i) {
                        filter = i;
                        scroll = 0;
                        scrollTarget = 0;
                        contentFade = 0.0F;
                        ledReveal = 0.0F;
                        rebuildRows();
                    }
                    return true;
                }
            }
            if (modButtonRect.contains(lx, ly)) {
                searchFocused = false;
                modDropdownOpen = !modDropdownOpen;
                modDropdownScrollTarget = Mth.clamp(modDropdownScrollTarget, 0, maxDropdownScroll());
                return true;
            }
            if (!searchQuery.isEmpty() && searchClearRect.contains(lx, ly)) {
                searchQuery = "";
                searchCursor = 0;
                searchFocused = true;
                scroll = 0;
                scrollTarget = 0;
                rebuildRows();
                return true;
            }
            if (searchBoxRect.contains(lx, ly)) {
                modDropdownOpen = false;
                searchFocused = true;
                searchCursor = searchQuery.length();
                return true;
            }
        }

        searchFocused = false;

        // Scrollbar drag or Hunt row toggle
        if (ly >= listTop && ly < listBottom && lx >= 8 && lx < mainW - 2) {
            if (lx >= mainW - 10 && maxScroll() > 0) {
                draggingScrollbar = true;
                dragScrollbar(ly);
                return true;
            }
            double contentY = ly - listTop + scroll;
            for (Entry entry : entries) {
                if (contentY >= entry.y() && contentY < entry.y() + entry.height()) {
                    if (entry.kind() == EntryKind.HUNT_TARGET && entry.key() != null) {
                        if (expanded.add(entry.key())) {
                            tierRevealAnim.put(entry.key(), 0.0F);
                        } else {
                            expanded.remove(entry.key());
                        }
                        rebuildRows();
                        return true;
                    }
                    break;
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
    public boolean charTyped(char codePoint, int modifiers) {
        if (tab == 0 && searchFocused && SharedConstants.isAllowedChatCharacter(codePoint)) {
            insertSearchText(Character.toString(codePoint));
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (modDropdownOpen) {
                modDropdownOpen = false;
                return true;
            }
            if (searchFocused) {
                searchFocused = false;
                return true;
            }
            onClose();
            return true;
        }

        if (tab == 0 && searchFocused) {
            if (Screen.isPaste(key) && minecraft != null) {
                insertSearchText(minecraft.keyboardHandler.getClipboard());
                return true;
            }
            if (Screen.isCopy(key) && minecraft != null) {
                minecraft.keyboardHandler.setClipboard(searchQuery);
                return true;
            }
            if (Screen.isSelectAll(key)) {
                searchCursor = searchQuery.length();
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (searchCursor > 0 && !searchQuery.isEmpty()) {
                    searchQuery = searchQuery.substring(0, searchCursor - 1) + searchQuery.substring(searchCursor);
                    searchCursor--;
                    scroll = 0;
                    scrollTarget = 0;
                    rebuildRows();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_DELETE) {
                if (searchCursor < searchQuery.length()) {
                    searchQuery = searchQuery.substring(0, searchCursor) + searchQuery.substring(searchCursor + 1);
                    scroll = 0;
                    scrollTarget = 0;
                    rebuildRows();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_LEFT) {
                searchCursor = Math.max(0, searchCursor - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_RIGHT) {
                searchCursor = Math.min(searchQuery.length(), searchCursor + 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_HOME) {
                searchCursor = 0;
                return true;
            }
            if (key == GLFW.GLFW_KEY_END) {
                searchCursor = searchQuery.length();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
                return true;
            }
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

    private void insertSearchText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        String filtered = SharedConstants.filterText(text);
        if (filtered.isEmpty()) {
            return;
        }
        int remaining = Math.max(0, 64 - searchQuery.length());
        if (remaining == 0) {
            return;
        }
        if (filtered.length() > remaining) {
            filtered = filtered.substring(0, remaining);
        }
        searchCursor = Mth.clamp(searchCursor, 0, searchQuery.length());
        searchQuery = searchQuery.substring(0, searchCursor) + filtered + searchQuery.substring(searchCursor);
        searchCursor += filtered.length();
        scroll = 0;
        scrollTarget = 0;
        rebuildRows();
    }

    private int searchScrollOffset(int availableWidth) {
        if (font.width(searchQuery) <= availableWidth) {
            return 0;
        }
        int start = Math.min(searchCursor, searchQuery.length());
        while (start > 0 && font.width(searchQuery.substring(start - 1, searchCursor)) <= availableWidth) {
            start--;
        }
        return start;
    }

    private String visibleSearchSegment(int availableWidth) {
        int start = searchScrollOffset(availableWidth);
        return font.plainSubstrByWidth(searchQuery.substring(start), availableWidth);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        sendAction(LovinsWrathProgressRequest.CLOSE);
        panelTarget.close();
        super.removed();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(minecraft.player != null && minecraft.player.containerMenu == menu ? parent : null);
        }
    }

    private enum EntryKind { HUNT_TARGET, HUNT_TIER, ATTRIBUTE, COVENANT_BANNER, PACT_HEADER, PACT_ROW }

    private record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean contains(double px, double py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private record PactSlot(Component label, Component detail, ItemStack icon, boolean isTag, boolean isSelf) {
    }

    private record Entry(EntryKind kind, int y, int height, String index, Component title, Component detail,
                         String badge, String subId, String rightValue, double progress, boolean highlight,
                         String key, List<Component> tooltip, List<PactSlot> pactSlots) {
    }
}
