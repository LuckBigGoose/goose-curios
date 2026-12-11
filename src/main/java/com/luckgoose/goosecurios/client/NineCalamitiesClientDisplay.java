package com.luckgoose.goosecurios.client;

import com.Polarice3.Goety.api.items.magic.IFocus;
import com.Polarice3.Goety.api.items.magic.IWand;
import com.Polarice3.Goety.api.magic.IChargingSpell;
import com.Polarice3.Goety.api.magic.ISpell;
import com.Polarice3.Goety.utils.SEHelper;
import com.luckgoose.goosecurios.config.GooseClientConfig;
import com.luckgoose.goosecurios.config.NineCalamitiesConfig;
import com.luckgoose.goosecurios.event.NineCalamitiesEventHandler;
import com.luckgoose.goosecurios.event.NineCalamitiesFormationMath;
import com.luckgoose.goosecurios.event.NineCalamitiesVolleyManager;
import com.luckgoose.goosecurios.init.ModItems;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 九魔·九厄客户端显示管理器：
 * <ul>
 *   <li>右下角千面戏谱同款极简无框 HUD（零底框、零格框、零文字/数值，接入 {@link BottomRightHudLayout} 自动避让）：
 *       上排按快捷栏原始顺序直绘聚晶图集精灵（支持真像素级透明冷却回充与本体加法白闪），
 *       当前主手所在格原位平滑放大至原生 16×16 锐利尺寸并配唯一 1px 金标，
 *       下排单根紧贴图标宽度的 5px 流光条复用展示施法共振时长与联合吟唱/光束引导；</li>
 *   <li>物品悬浮提示（Shift 实时展示当前就绪浮杖与预计联合吟唱时长）。</li>
 * </ul>
 */
public final class NineCalamitiesClientDisplay {

    private static final int MAX_SUPPORTED_SLOTS = 9;
    private static final float MAIN_ICON_SIZE = 16.0F; // 原生 1:1 像素尺寸，零畸变
    private static final int FLOW_BAR_H = 5;
    private static final int TOTAL_HUD_H = 23;

    private enum SlotState {
        READY,
        COOLING,
        INACTIVE
    }

    private static final class HudEntry {
        int hotbarSlot = -1;
        SlotState state = SlotState.INACTIVE;
        ItemStack iconStack = ItemStack.EMPTY;
        @Nullable
        Item cooldownFocusItem;
        int spellColorRgb = 0xD65CFF;
        boolean charging;
        boolean mainHand;

        void set(int hotbarSlot, SlotState state, ItemStack iconStack,
                 @Nullable Item cooldownFocusItem, int spellColorRgb, boolean charging, boolean mainHand) {
            this.hotbarSlot = hotbarSlot;
            this.state = state;
            this.iconStack = iconStack;
            this.cooldownFocusItem = cooldownFocusItem;
            this.spellColorRgb = spellColorRgb;
            this.charging = charging;
            this.mainHand = mainHand;
        }
    }

    // 同步态（由服务端浮杖包推送）
    private static boolean localChantActive;
    private static boolean localChanneling;
    private static int localChantTotalTicks;
    private static float localChantElapsed;

    // 60fps+ 阻尼谐振弹簧、原位放大过渡、扫光、闪边与震颤动效状态
    private static long lastFrameNanos;
    private static float animTime;
    private static float hudScale = 1.0F;
    private static float hudScaleVel;
    private static float shakeAmp;
    private static float shakePhase;
    private static float sweepProgress;
    private static float rimFlashAlpha;
    private static int rimFlashColor = 0xFFE3A8FF;
    private static int lastReadyFloatingCount;
    private static float smoothedHudY = -1.0F;

    /** 按快捷栏槽位 0..8 记录的主手原位放大平滑权重（0=副杖，1=主手原生 16px）。 */
    private static final float[] HOTBAR_MAIN_WEIGHT = new float[MAX_SUPPORTED_SLOTS];
    /** 按快捷栏槽位 0..8 记录的冷却转好瞬间弹跳白闪计时器。 */
    private static final float[] HOTBAR_POP_TIMER = new float[MAX_SUPPORTED_SLOTS];
    private static final SlotState[] PREV_HOTBAR_STATE = new SlotState[MAX_SUPPORTED_SLOTS];

    // 20TPS 客户端 tick 快照缓存（零逐帧分配）
    private static boolean hudSnapshotVisible;
    private static int hudMaxSlots = MAX_SUPPORTED_SLOTS;
    private static int hudEntryCount;
    private static int hudReadyFloatingCount;
    private static int hudMainHotbarSlot = -1;
    private static boolean hudMainReady;
    private static final HudEntry[] HUD_ENTRIES = createEntryArray();
    private static long hudRemainingResTicks;
    private static int hudCastLayers;
    private static int hudCastDurationTicks = 1;

    // 客户端快捷栏与戒指佩戴脏检测缓存：稳态持杖时跳过 2 次 Curios 扫描、3 次快捷栏遍历与 ~40 对象分配
    private static final ItemStack[] STEADY_STACKS = new ItemStack[MAX_SUPPORTED_SLOTS];
    private static final net.minecraft.nbt.CompoundTag[] STEADY_TAGS = new net.minecraft.nbt.CompoundTag[MAX_SUPPORTED_SLOTS];
    private static final Item[] STEADY_FOCUS_ITEMS = new Item[MAX_SUPPORTED_SLOTS];
    private static boolean steadyPopulated;
    private static int steadyMainSlot = -1;
    private static int steadyCooldownMask;
    private static int steadyMaxSlots = -1;
    private static NineCalamitiesConfig.Params steadyParams;
    private static long ringCheckTick = Long.MIN_VALUE;
    private static boolean cachedHasRing;

    private NineCalamitiesClientDisplay() {
    }

    private static HudEntry[] createEntryArray() {
        HudEntry[] arr = new HudEntry[MAX_SUPPORTED_SLOTS];
        for (int i = 0; i < MAX_SUPPORTED_SLOTS; i++) {
            arr[i] = new HudEntry();
        }
        return arr;
    }

    public static boolean isLocalMainHandStack(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getMainHandItem() == stack;
    }

    public static void acceptLocalChantSync(boolean active, boolean chanting, boolean channeling,
                                            int chantTotalTicks, int chantElapsedTicks, int floatingCount) {
        boolean wasChanting = localChantActive;
        boolean wasChanneling = localChanneling;
        if (active) {
            cachedHasRing = true;
            ringCheckTick = Long.MIN_VALUE;
        }
        localChantActive = active && chanting;
        localChanneling = active && channeling;
        localChantTotalTicks = Math.max(0, chantTotalTicks);
        localChantElapsed = localChantActive ? Math.max(0, chantElapsedTicks) : 0.0F;

        if (!wasChanting && localChantActive) {
            hudScale = 0.93F;
            hudScaleVel = 2.4F;
            rimFlashAlpha = 0.52F;
            rimFlashColor = 0xFFD98CFF;
        }
        if (!wasChanneling && localChanneling) {
            sweepProgress = 0.01F;
            rimFlashAlpha = Math.max(rimFlashAlpha, 0.76F);
            rimFlashColor = 0xFFFFE57A;
        }
        if (active && floatingCount > lastReadyFloatingCount) {
            hudScale = Math.max(hudScale, 1.05F);
        }
        lastReadyFloatingCount = active ? floatingCount : 0;
    }

    public static void notifyLocalVolleyBurst(int burstCount) {
        float boost = burstCount >= 4 ? 1.15F : 1.10F;
        hudScale = Math.max(hudScale, boost);
        hudScaleVel = -0.95F;
        sweepProgress = 0.01F;
        rimFlashAlpha = burstCount >= 4 ? 0.90F : 0.72F;
        rimFlashColor = burstCount >= 4 ? 0xFFFFE57A : 0xFFE39CFF;
        shakeAmp = Math.max(shakeAmp, burstCount >= 4 ? 1.25F : 0.75F);
    }

    public static void notifyLocalResonanceUpdated(int prevLayers, int curLayers) {
        if (curLayers > prevLayers) {
            hudScale = Math.max(hudScale, 1.06F);
            sweepProgress = Math.max(sweepProgress, 0.01F);
            rimFlashAlpha = Math.max(rimFlashAlpha, 0.60F);
            rimFlashColor = 0xFFFFD86B;
        }
    }

    public static void clear() {
        localChantActive = false;
        localChanneling = false;
        localChantTotalTicks = 0;
        localChantElapsed = 0.0F;
        lastFrameNanos = 0L;
        animTime = 0.0F;
        hudScale = 1.0F;
        hudScaleVel = 0.0F;
        shakeAmp = 0.0F;
        shakePhase = 0.0F;
        sweepProgress = 0.0F;
        rimFlashAlpha = 0.0F;
        lastReadyFloatingCount = 0;
        smoothedHudY = -1.0F;
        hudSnapshotVisible = false;
        hudEntryCount = 0;
        hudReadyFloatingCount = 0;
        hudMainHotbarSlot = -1;
        hudMainReady = false;
        hudRemainingResTicks = 0L;
        hudCastLayers = 0;
        steadyPopulated = false;
        steadyMainSlot = -1;
        steadyCooldownMask = 0;
        steadyMaxSlots = -1;
        steadyParams = null;
        ringCheckTick = Long.MIN_VALUE;
        cachedHasRing = false;
        for (int i = 0; i < MAX_SUPPORTED_SLOTS; i++) {
            HOTBAR_MAIN_WEIGHT[i] = 0.0F;
            HOTBAR_POP_TIMER[i] = 0.0F;
            PREV_HOTBAR_STATE[i] = null;
            STEADY_STACKS[i] = null;
            STEADY_TAGS[i] = null;
            STEADY_FOCUS_ITEMS[i] = null;
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.isPaused()) {
            return;
        }
        if (localChantActive) {
            localChantElapsed = Math.min(Math.max(1, localChantTotalTicks) + 40.0F, localChantElapsed + 1.0F);
            if (!player.isUsingItem() && localChantElapsed > 3.0F) {
                localChantActive = false;
                localChanneling = false;
                localChantElapsed = 0.0F;
                NineCalamitiesVolleyManager.clearClientState();
            }
        }
        refreshHudSnapshot(player);
    }

    private static void refreshHudSnapshot(Player player) {
        if (!GooseClientConfig.nineCalamitiesHudEnabled()) {
            hudSnapshotVisible = false;
            steadyPopulated = false;
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!NineCalamitiesEventHandler.isGoetyWand(mainHand)) {
            hudSnapshotVisible = false;
            steadyPopulated = false;
            return;
        }
        long gameTime = player.level() != null ? player.level().getGameTime() : 0L;
        if (ringCheckTick == Long.MIN_VALUE || Math.abs(gameTime - ringCheckTick) >= 4L) {
            cachedHasRing = NineCalamitiesEventHandler.hasNineCalamitiesRing(player);
            ringCheckTick = gameTime;
        }
        if (!cachedHasRing) {
            hudSnapshotVisible = false;
            steadyPopulated = false;
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        int maxSlots = Mth.clamp(params.maxWands(), 1, MAX_SUPPORTED_SLOTS);
        int mainSlot = Mth.clamp(player.getInventory().selected, 0, MAX_SUPPORTED_SLOTS - 1);

        // 零分配稳态校验：快捷栏 9 格栈、NBT、聚晶引用、冷却位掩码与配置均未变时仅刷新施法共振倒计时
        int cdMask = 0;
        boolean same = steadyPopulated
                && hudSnapshotVisible
                && steadyMainSlot == mainSlot
                && steadyMaxSlots == maxSlots
                && steadyParams == params;
        com.Polarice3.Goety.common.capabilities.soulenergy.FocusCooldown focusCooldown = null;
        boolean focusCooldownResolved = false;
        var invItems = player.getInventory().items;
        for (int s = 0; s < NineCalamitiesFormationMath.HOTBAR_SIZE; s++) {
            ItemStack st = invItems.get(s);
            net.minecraft.nbt.CompoundTag tag = st.isEmpty() ? null : st.getTag();
            Item focusItem = null;
            if (NineCalamitiesVolleyManager.isWandStack(st)) {
                ItemStack focus = IWand.getFocus(st);
                if (focus != null && !focus.isEmpty()) {
                    focusItem = focus.getItem();
                    if (!focusCooldownResolved) {
                        focusCooldownResolved = true;
                        try {
                            focusCooldown = SEHelper.getFocusCoolDown(player);
                        } catch (Throwable ignored) {
                            focusCooldown = null;
                        }
                    }
                    if (focusCooldown != null && focusCooldown.isOnCooldown(focusItem)) {
                        cdMask |= (1 << s);
                    }
                }
            }
            if (same && (STEADY_STACKS[s] != st || STEADY_TAGS[s] != tag || STEADY_FOCUS_ITEMS[s] != focusItem)) {
                same = false;
            }
            STEADY_STACKS[s] = st;
            STEADY_TAGS[s] = tag;
            STEADY_FOCUS_ITEMS[s] = focusItem;
        }
        if (same && steadyCooldownMask == cdMask) {
            long rem = NineCalamitiesEventHandler.getCastBonusRemainingTicks(player);
            hudRemainingResTicks = rem;
            hudCastLayers = rem > 0L ? NineCalamitiesEventHandler.getActiveCastBonusLayerCount(player) : 0;
            hudCastDurationTicks = Math.max(1, params.castBonusDurationTicks());
            return;
        }
        steadyMainSlot = mainSlot;
        steadyCooldownMask = cdMask;
        steadyMaxSlots = maxSlots;
        steadyParams = params;
        steadyPopulated = true;

        hudMaxSlots = maxSlots;
        boolean wasVisible = hudSnapshotVisible;
        hudMainHotbarSlot = mainSlot;
        if (!wasVisible) {
            for (int i = 0; i < MAX_SUPPORTED_SLOTS; i++) {
                HOTBAR_MAIN_WEIGHT[i] = (i == mainSlot) ? 1.0F : 0.0F;
            }
        }

        String mainWandId = getItemId(mainHand);
        String mainFocusId = null;
        ItemStack mainIcon = mainHand;
        Item mainCdFocus = null;
        int mainRgb = 0xD65CFF;
        boolean mainCharging = false;
        SlotState mainState = SlotState.INACTIVE;
        if (mainHand.getItem() instanceof IWand mainWand) {
            ItemStack mainFocus = IWand.getFocus(mainHand);
            ISpell mainSpell = mainWand.getSpell(mainHand);
            mainRgb = NineCalamitiesVolleyManager.colorForWandAndSpell(mainWand, mainSpell);
            if (mainFocus != null && !mainFocus.isEmpty() && mainFocus.getItem() instanceof IFocus && mainSpell != null) {
                mainFocusId = getItemId(mainFocus);
                mainIcon = mainFocus;
                mainCdFocus = mainFocus.getItem();
                mainCharging = mainSpell instanceof IChargingSpell;
                mainState = mainWand.isOnCooldown(player, mainHand) ? SlotState.COOLING : SlotState.READY;
            }
        }
        hudMainReady = (mainState == SlotState.READY);

        List<NineCalamitiesVolleyManager.ResolvedFloatingWand> readyFloating =
                NineCalamitiesVolleyManager.collectFloatingWands(player, params);
        hudReadyFloatingCount = readyFloating.size();

        NineCalamitiesVolleyManager.ResolvedFloatingWand[] readyBySlot =
                new NineCalamitiesVolleyManager.ResolvedFloatingWand[NineCalamitiesFormationMath.HOTBAR_SIZE];
        Set<String> usedWandIds = new HashSet<>(10);
        Set<String> usedFocusIds = new HashSet<>(10);
        if (!mainWandId.isEmpty()) {
            usedWandIds.add(mainWandId);
        }
        if (mainFocusId != null && !mainFocusId.isEmpty()) {
            usedFocusIds.add(mainFocusId);
        }
        for (NineCalamitiesVolleyManager.ResolvedFloatingWand rf : readyFloating) {
            int s = rf.hotbarSlot();
            if (s >= 0 && s < NineCalamitiesFormationMath.HOTBAR_SIZE) {
                readyBySlot[s] = rf;
                usedWandIds.add(rf.wandItemId());
                usedFocusIds.add(rf.focusItemId());
            }
        }

        int maxSecondaries = Math.max(0, maxSlots - 1);
        int secondaryWritten = 0;
        int entryCount = 0;
        SlotState[] currentStates = new SlotState[MAX_SUPPORTED_SLOTS];

        for (int s = 0; s < NineCalamitiesFormationMath.HOTBAR_SIZE; s++) {
            if (s == mainSlot) {
                HUD_ENTRIES[entryCount++].set(s, mainState, mainIcon, mainCdFocus, mainRgb, mainCharging, true);
                currentStates[s] = mainState;
                continue;
            }
            if (secondaryWritten >= maxSecondaries) {
                continue;
            }
            NineCalamitiesVolleyManager.ResolvedFloatingWand rf = readyBySlot[s];
            if (rf != null) {
                HUD_ENTRIES[entryCount++].set(
                        s, SlotState.READY, rf.focusStack(), rf.focusStack().getItem(),
                        rf.spellColorRgb(), rf.spell() instanceof IChargingSpell, false
                );
                currentStates[s] = SlotState.READY;
                secondaryWritten++;
                continue;
            }
            ItemStack st = player.getInventory().items.get(s);
            if (!NineCalamitiesVolleyManager.isWandStack(st)) {
                continue;
            }
            IWand wand = (IWand) st.getItem();
            ItemStack focus = IWand.getFocus(st);
            ISpell spell = wand.getSpell(st);
            if (focus == null || focus.isEmpty() || !(focus.getItem() instanceof IFocus) || spell == null) {
                continue;
            }
            String wandId = getItemId(st);
            String focusId = getItemId(focus);
            if (wandId.isEmpty() || focusId.isEmpty() || params.isFocusBlacklisted(focusId)) {
                continue;
            }
            if (!wand.isOnCooldown(player, st) || usedWandIds.contains(wandId) || usedFocusIds.contains(focusId)) {
                continue;
            }
            usedWandIds.add(wandId);
            usedFocusIds.add(focusId);
            HUD_ENTRIES[entryCount++].set(
                    s, SlotState.COOLING, focus, focus.getItem(),
                    NineCalamitiesVolleyManager.colorForWandAndSpell(wand, spell),
                    spell instanceof IChargingSpell, false
            );
            currentStates[s] = SlotState.COOLING;
            secondaryWritten++;
        }

        hudEntryCount = entryCount;
        for (int s = 0; s < MAX_SUPPORTED_SLOTS; s++) {
            SlotState cur = currentStates[s];
            SlotState prev = PREV_HOTBAR_STATE[s];
            if (prev == SlotState.COOLING && cur == SlotState.READY) {
                HOTBAR_POP_TIMER[s] = 1.0F;
                if (s != mainSlot) {
                    hudScale = Math.max(hudScale, 1.04F);
                }
            }
            PREV_HOTBAR_STATE[s] = cur;
        }
        lastReadyFloatingCount = hudReadyFloatingCount;

        long rem = NineCalamitiesEventHandler.getCastBonusRemainingTicks(player);
        hudRemainingResTicks = rem;
        hudCastLayers = rem > 0L ? NineCalamitiesEventHandler.getActiveCastBonusLayerCount(player) : 0;
        hudCastDurationTicks = Math.max(1, params.castBonusDurationTicks());
        hudSnapshotVisible = true;
    }

    /**
     * 添加物品提示信息（按住 Shift 时显示当前就绪悬浮浮杖与联合吟唱时长）
     */
    public static void addTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (!stack.is(ModItems.NINE_DEMONS_NINE_CALAMITIES.get())) {
            return;
        }
        if (!Screen.hasShiftDown()) {
            return;
        }
        Player player = event.getEntity();
        List<Component> tooltip = event.getToolTip();
        tooltip.add(Component.empty());
        if (player == null) {
            tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.current.unavailable")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        NineCalamitiesConfig.Params params = NineCalamitiesConfig.getClientParams();
        int maxFloating = Math.max(0, params.maxWands() - 1);
        int readyFloating = NineCalamitiesVolleyManager.collectFloatingWands(player, params).size();
        int previewChantTicks = NineCalamitiesVolleyManager.computePreviewMaxChantTicks(player, params);
        tooltip.add(Component.translatable("tooltip.goose_curios.nine_calamities.current.floating",
                readyFloating, maxFloating, seconds(previewChantTicks)).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /**
     * 渲染右下角千面戏谱同款极简无框 HUD（真精灵透明冷却 + 主手原生 16×16 原位放大 + 紧贴宽度单根 5px 流光条）。
     */
    public static void renderHud(RenderGuiEvent.Post event) {
        if (!hudSnapshotVisible || hudEntryCount <= 0) {
            smoothedHudY = -1.0F;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || !GooseClientConfig.nineCalamitiesHudEnabled()) {
            return;
        }
        if (!NineCalamitiesEventHandler.isGoetyWand(player.getMainHandItem())) {
            hudSnapshotVisible = false;
            smoothedHudY = -1.0F;
            return;
        }

        updateMotion();
        GuiGraphics graphics = event.getGuiGraphics();
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();
        float partialTick = event.getPartialTick();

        int count = hudEntryCount;
        float baseSize = count <= 6 ? 12.0F : 10.0F;
        float gap = count <= 6 ? 2.0F : 1.0F;
        float extraMainW = MAIN_ICON_SIZE - baseSize;

        float totalIconW = 0.0F;
        for (int i = 0; i < count; i++) {
            int slot = HUD_ENTRIES[i].hotbarSlot;
            float w = (slot >= 0 && slot < MAX_SUPPORTED_SLOTS) ? HOTBAR_MAIN_WEIGHT[slot] : 0.0F;
            totalIconW += baseSize + extraMainW * w;
        }
        if (count > 1) {
            totalIconW += (count - 1) * gap;
        }

        // 进度条宽度自然贴合最左/最右聚晶的视觉外沿（抵消 16×16 贴图两侧 ~1.5px 透明边）
        int barW = Math.max(46, Math.round(totalIconW) - 2);
        int panelH = TOTAL_HUD_H;

        long remainingResTicks = hudRemainingResTicks;
        int castLayers = hudCastLayers;
        float resRatio = remainingResTicks > 0L
                ? Mth.clamp(Math.max(0.0F, remainingResTicks - partialTick) / hudCastDurationTicks, 0.0F, 1.0F)
                : 0.0F;

        boolean chantingNow = localChantActive && (player.isUsingItem() || localChantElapsed <= 2.0F);
        float chantRatio = 0.0F;
        if (chantingNow) {
            if (localChanneling || localChantTotalTicks <= 0) {
                chantRatio = 1.0F;
            } else {
                chantRatio = Mth.clamp((localChantElapsed + partialTick) / localChantTotalTicks, 0.0F, 1.0F);
            }
        }
        boolean fullArrayReady = hudMainReady && (1 + hudReadyFloatingCount) >= hudMaxSlots;

        int yOffset = GooseClientConfig.nineCalamitiesHudYOffset();
        int preferredY = screenH - 46 - panelH + yOffset;
        int allocatedY = BottomRightHudLayout.allocate(preferredY, panelH);
        if (smoothedHudY < 0.0F || Math.abs(allocatedY - smoothedHudY) > 64.0F) {
            smoothedHudY = allocatedY;
        } else {
            smoothedHudY = Mth.lerp(0.32F, smoothedHudY, allocatedY);
        }

        int leftX = Mth.clamp(screenW - barW - 10, 6, Math.max(6, screenW - barW - 6));
        int topY = Mth.clamp(Math.round(smoothedHudY), 6, Math.max(6, screenH - panelH - 6));

        float extraTremorX = 0.0F;
        if (chantingNow && (localChanneling || chantRatio > 0.72F)) {
            float strength = localChanneling ? 0.45F : (chantRatio - 0.72F) * 2.0F;
            extraTremorX = Mth.sin(animTime * 56.0F) * strength;
        }
        float sx = Mth.sin(shakePhase * 1.1F) * shakeAmp + extraTremorX;
        float sy = Mth.cos(shakePhase * 1.7F) * shakeAmp * 0.45F;

        int barY = topY + panelH - FLOW_BAR_H;
        // 聚晶贴图底边含 ~2px 透明区，将精灵底边落在 barY - 1 让可见圆环紧贴进度条上方（零悬空）
        float spriteBottomY = barY - 1.0F;

        PoseStack pose = graphics.pose();
        pose.pushPose();
        float pivotX = leftX + barW * 0.5F;
        float pivotY = topY + panelH * 0.5F;
        pose.translate(pivotX + sx, pivotY + sy, 0.0F);
        pose.scale(hudScale, hudScale, 1.0F);
        pose.translate(-pivotX, -pivotY, 0.0F);

        // ===== 上排：无框原位放大漂浮聚晶（直绘 TextureAtlasSprite，真透明冷却 + 本体加法白闪，零脏黑块） =====
        float cursorX = leftX + (barW - totalIconW) * 0.5F;
        for (int i = 0; i < count; i++) {
            HudEntry e = HUD_ENTRIES[i];
            int slot = e.hotbarSlot;
            float w = (slot >= 0 && slot < MAX_SUPPORTED_SLOTS) ? HOTBAR_MAIN_WEIGHT[slot] : 0.0F;
            float pop = (slot >= 0 && slot < MAX_SUPPORTED_SLOTS) ? HOTBAR_POP_TIMER[slot] : 0.0F;

            float cellW = baseSize + extraMainW * w;
            float drawSize = (baseSize + (MAIN_ICON_SIZE - baseSize) * w) * (1.0F + pop * 0.14F);
            float ix = cursorX + (cellW - drawSize) * 0.5F;
            float beamBob = (chantingNow && localChanneling && e.charging) ? Mth.sin(animTime * 10.0F) * 0.85F : 0.0F;
            float popLift = pop > 0.01F ? -Mth.sin(pop * Mth.PI) * 2.0F : 0.0F;
            // 主手在放大时稍微多上抬 0.5px，视觉重心更稳
            float iy = spriteBottomY - drawSize - 0.5F * w + beamBob + popLift;

            renderFocusEntry(graphics, mc, player, e, ix, iy, drawSize, w, pop, chantingNow && localChanneling);

            // 仅当前主手正下方绘制 1 条克制的 1px 亮金短标（对齐千面戏谱只标当前流派的克制，绝不画花哨杂色条）
            if (w > 0.45F) {
                int markerW = Math.max(5, Math.round(6.0F * w));
                int markerX = Math.round(cursorX + (cellW - markerW) * 0.5F);
                int markerY = barY - 2;
                int markerCol = e.state == SlotState.INACTIVE
                        ? withAlpha(0x8C7A52, 0.65F * w)
                        : withAlpha(0xFFE680, 0.94F * w);
                graphics.fill(markerX, markerY, markerX + markerW, markerY + 1, markerCol);
            }

            cursorX += cellW + gap;
        }

        // ===== 下排：紧贴图标宽度的单根 5px 千面戏谱流光条 =====
        drawUnifiedFlowBar(graphics, leftX, barY, barW, FLOW_BAR_H,
                chantingNow, localChanneling, chantRatio, castLayers, resRatio, fullArrayReady);

        pose.popPose();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 使用物品图集 {@link TextureAtlasSprite} 渲染单枚聚晶：
     * <ul>
     *   <li>就绪态：原生清晰全彩 + 轻微 1px 贴形阴影，冷却转好瞬间沿本体像素加法白闪；</li>
     *   <li>冷却态：真像素级半透明幽灵态（绝无脏黑块/方框），下半部分随冷却进度自下而上平滑恢复全彩；</li>
     *   <li>若遇 3D 自定义模型则安全回退 {@code renderFakeItem}。</li>
     * </ul>
     */
    private static void renderFocusEntry(GuiGraphics g, Minecraft mc, Player player, HudEntry e,
                                         float x, float y, float size, float mainWeight, float pop,
                                         boolean activeChanneling) {
        if (e.iconStack.isEmpty()) {
            return;
        }
        TextureAtlasSprite sprite = resolveFlatItemSprite(mc, player, e.iconStack);
        if (sprite == null) {
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(x, y, 0.0F);
            pose.scale(size / 16.0F, size / 16.0F, 1.0F);
            g.renderFakeItem(e.iconStack, 0, 0);
            pose.popPose();
            return;
        }

        int tint = mc.getItemColors().getColor(e.iconStack, 0);
        int tr = tint == -1 ? 255 : ((tint >> 16) & 0xFF);
        int tg = tint == -1 ? 255 : ((tint >> 8) & 0xFF);
        int tb = tint == -1 ? 255 : (tint & 0xFF);

        // 像素对齐坐标，避免 16×16 贴图产生亚像素模糊
        float px = Math.round(x);
        float py = Math.round(y);
        float ps = Math.round(size);

        g.flush();
        Matrix4f mat = g.pose().last().pose();
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, sprite.atlasLocation());
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        Tesselator tess = Tesselator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        try {
            buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            if (e.state == SlotState.READY) {
                // 精致 1px 贴形软阴影（让无框聚晶在任意亮/暗游戏场景中都清晰立体）
                emitSpriteQuad(buf, mat, px, py + 1.0F, px + ps, py + ps + 1.0F, u0, v0, u1, v1, 8, 6, 16, 108);
                emitSpriteQuad(buf, mat, px, py, px + ps, py + ps, u0, v0, u1, v1, tr, tg, tb, 255);
            } else if (e.state == SlotState.COOLING) {
                float cdRatio = resolveCooldownPercent(player, e.cooldownFocusItem);
                // 上半未恢复区：极干净的冷紫半透明幽灵态；下半已恢复区：原位自下而上平滑恢复色彩
                float splitY = py + ps * cdRatio;
                float vSplit = Mth.lerp(cdRatio, v0, v1);
                int ghostR = Math.round(tr * 0.58F);
                int ghostG = Math.round(tg * 0.54F);
                int ghostB = Math.round(tb * 0.70F);
                if (cdRatio > 0.01F) {
                    emitSpriteQuad(buf, mat, px, py, px + ps, splitY, u0, v0, u1, vSplit, ghostR, ghostG, ghostB, 86);
                }
                if (cdRatio < 0.99F) {
                    int recR = Math.round(tr * 0.86F);
                    int recG = Math.round(tg * 0.84F);
                    int recB = Math.round(tb * 0.92F);
                    emitSpriteQuad(buf, mat, px, splitY, px + ps, py + ps, u0, vSplit, u1, v1, recR, recG, recB, 212);
                }
            } else {
                // 未嵌聚晶主手魔杖：柔和低透明展示
                emitSpriteQuad(buf, mat, px, py, px + ps, py + ps, u0, v0, u1, v1,
                        Math.round(tr * 0.65F), Math.round(tg * 0.62F), Math.round(tb * 0.72F), 135);
            }
            tess.end();

            // 冷却转好瞬间或持续光束激活中：仅沿聚晶本体像素叠加柔和加法高光（零方框溢色）
            float additiveAlpha = 0.0F;
            int ar = 255, ag = 250, ab = 232;
            if (e.state == SlotState.READY && pop > 0.04F) {
                additiveAlpha = pop * 0.62F;
            } else if (e.state == SlotState.READY && activeChanneling && e.charging) {
                additiveAlpha = 0.16F + 0.16F * Mth.sin(animTime * 12.0F);
                ar = 255;
                ag = 242;
                ab = 180;
            } else if (e.state == SlotState.READY && mainWeight > 0.75F && activeChanneling) {
                additiveAlpha = 0.10F;
            }
            if (additiveAlpha > 0.02F) {
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                int aa = Mth.clamp(Math.round(additiveAlpha * 255.0F), 0, 255);
                buf.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                emitSpriteQuad(buf, mat, px, py, px + ps, py + ps, u0, v0, u1, v1, ar, ag, ab, aa);
                tess.end();
                RenderSystem.defaultBlendFunc();
            }
        } finally {
            if (buf.building()) {
                buf.discard();
            }
            RenderSystem.defaultBlendFunc();
        }

        // 光束 / 持续引导副聚晶：就绪时右上角贴边 1 颗细腻 1×1 亮青金星点（不突兀）
        if (e.state == SlotState.READY && e.charging) {
            int sx = Math.round(px + ps - 3.0F);
            int sy = Math.round(py + 1.0F);
            int coreCol = activeChanneling ? 0xFFFFF6B0 : 0xFF8CF6FF;
            int haloCol = activeChanneling ? 0x66FFE270 : 0x557CEEFF;
            g.fill(sx - 1, sy, sx + 2, sy + 1, haloCol);
            g.fill(sx, sy - 1, sx + 1, sy + 2, haloCol);
            g.fill(sx, sy, sx + 1, sy + 1, coreCol);
        }
    }

    @Nullable
    private static TextureAtlasSprite resolveFlatItemSprite(Minecraft mc, Player player, ItemStack stack) {
        try {
            BakedModel model = mc.getItemRenderer().getModel(stack, player.level(), player, 0);
            if (model == null || model.isCustomRenderer()) {
                return null;
            }
            TextureAtlasSprite sprite = model.getParticleIcon(ModelData.EMPTY);
            if (sprite == null || MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
                return null;
            }
            return sprite;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void emitSpriteQuad(BufferBuilder buf, Matrix4f mat,
                                       float x0, float y0, float x1, float y1,
                                       float u0, float v0, float u1, float v1,
                                       int r, int g, int b, int a) {
        buf.vertex(mat, x0, y1, 0.0F).uv(u0, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0.0F).uv(u1, v1).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y0, 0.0F).uv(u1, v0).color(r, g, b, a).endVertex();
        buf.vertex(mat, x0, y0, 0.0F).uv(u0, v0).color(r, g, b, a).endVertex();
    }

    /**
     * 绘制千面戏谱同款精炼 5px 流光条：深邃诡厄紫金配色，去除浑浊外框光晕与空槽杂线。
     */
    private static void drawUnifiedFlowBar(GuiGraphics g, int x, int y, int barW, int barH,
                                           boolean chanting, boolean channeling, float chantRatio,
                                           int castLayers, float resRatio, boolean fullArrayReady) {
        boolean resActive = !chanting && castLayers > 0 && resRatio > 0.005F;
        boolean highRes = resActive && castLayers >= 3;

        int borderCol;
        int glowCol = 0;
        if (chanting && channeling) {
            float pulse = 0.14F + 0.12F * Mth.sin(animTime * 11.0F);
            borderCol = 0xF0FFE478;
            glowCol = withAlpha(0xFFD660, pulse);
        } else if (chanting) {
            borderCol = lerpColor(0xE0C87AFF, 0xF5FFE88A, chantRatio);
            if (chantRatio > 0.65F) {
                glowCol = withAlpha(0xC86EFF, (chantRatio - 0.65F) * 0.45F);
            }
        } else if (highRes) {
            borderCol = 0xE6F2CA5E;
        } else if (resActive) {
            borderCol = 0xCCB67CE8;
        } else if (fullArrayReady) {
            borderCol = 0xAAFFE07A;
        } else {
            borderCol = 0x884A3E66;
        }

        if ((glowCol >>> 24) > 2) {
            g.fill(x - 2, y - 2, x + barW + 2, y + barH + 2, glowCol);
        }
        g.fill(x - 1, y - 1, x + barW + 1, y + barH + 1, borderCol);
        g.fill(x, y, x + barW, y + barH, 0xD80A0812);

        int ix = x + 1;
        int iy = y + 1;
        int innerW = barW - 2;
        int innerH = barH - 2;
        g.fill(ix, iy, ix + innerW, iy + innerH, 0x5A1C1628);

        if (chanting) {
            int fillW = Math.max(1, Math.round(innerW * chantRatio));
            int leftCol = channeling ? 0xFFDC3272 : 0xFF7B2CE0;
            int rightCol = channeling ? 0xFFFFF0A2 : 0xFFFFE078;
            fillHorizontalGradient(g, ix, iy, fillW, innerH, leftCol, rightCol);
            drawFlowingLuster(g, ix, iy, fillW, innerH, channeling ? 0xFFFDF0 : 0xFFFFFF,
                    channeling ? 0.36F : 0.26F, channeling ? 2.2F : 1.75F);
            g.fill(ix, iy, ix + fillW, iy + 1, withAlpha(0xFFFFFF, channeling ? 0.44F : 0.32F));
            if (fillW > 1) {
                g.fill(ix + fillW - 1, iy, ix + fillW, iy + innerH, 0xF0FFFFFF);
            }
        } else if (resActive) {
            int fillW = Math.max(1, Math.round(innerW * resRatio));
            int leftCol = highRes ? 0xFFB8296E : 0xFF6E24C9;
            int rightCol = highRes ? 0xFFFFD85E : 0xFFD67BFF;
            fillHorizontalGradient(g, ix, iy, fillW, innerH, leftCol, rightCol);
            drawFlowingLuster(g, ix, iy, fillW, innerH, highRes ? 0xFFFDF0 : 0xFFFFFF,
                    highRes ? 0.30F : 0.22F, highRes ? 1.9F : 1.4F);
            g.fill(ix, iy, ix + fillW, iy + 1, 0x44FFFFFF);
            if (fillW > 1) {
                g.fill(ix + fillW - 1, iy, ix + fillW, iy + innerH, 0xE8FFFFFF);
            }
            // 仅在已填充段内用极细暗线轻刻当前叠层分段，空槽保持纯净无杂线
            int notchMax = Math.max(castLayers, 2);
            if (castLayers > 1) {
                for (int k = 1; k < notchMax; k++) {
                    int tx = ix + Math.round(innerW * (k / (float) notchMax));
                    if (tx > ix + 1 && tx < ix + fillW - 1) {
                        g.fill(tx, iy, tx + 1, iy + innerH, 0x7A090612);
                    }
                }
            }
        }

        if (sweepProgress > 0.0F && sweepProgress < 1.0F) {
            int centerPx = ix - 6 + Math.round(sweepProgress * (innerW + 14));
            int sweepL = Math.max(ix, centerPx - 5);
            int sweepR = Math.min(ix + innerW, centerPx + 5);
            if (sweepR > sweepL) {
                g.fill(sweepL, iy, sweepR, iy + innerH, 0x52FFFFFF);
                int coreL = Math.max(ix, centerPx - 1);
                int coreR = Math.min(ix + innerW, centerPx + 2);
                if (coreR > coreL) {
                    g.fill(coreL, iy, coreR, iy + innerH, 0xB8FFFFFF);
                }
            }
        }

        if (rimFlashAlpha > 0.02F) {
            int flashCol = withAlpha(rimFlashColor, rimFlashAlpha * 0.88F);
            g.fill(x - 1, y - 1, x + barW + 1, y, flashCol);
            g.fill(x - 1, y + barH, x + barW + 1, y + barH + 1, flashCol);
            g.fill(x - 1, y - 1, x, y + barH + 1, flashCol);
            g.fill(x + barW, y - 1, x + barW + 1, y + barH + 1, flashCol);
        }
    }

    private static void drawFlowingLuster(GuiGraphics g, int x, int y, int fillW, int height,
                                          int rgb, float alpha, float speed) {
        if (fillW < 5 || alpha <= 0.02F) {
            return;
        }
        float phase = (animTime * speed) % 1.45F;
        if (phase > 1.0F) {
            return;
        }
        int bandCenter = x - 4 + Math.round(phase * (fillW + 8));
        int l = Math.max(x, bandCenter - 4);
        int r = Math.min(x + fillW, bandCenter + 4);
        if (r > l) {
            g.fill(l, y, r, y + height, withAlpha(rgb, alpha * 0.50F));
            int cl = Math.max(x, bandCenter - 1);
            int cr = Math.min(x + fillW, bandCenter + 2);
            if (cr > cl) {
                g.fill(cl, y, cr, y + height, withAlpha(rgb, alpha));
            }
        }
    }

    private static float resolveCooldownPercent(Player player, @Nullable Item focusItem) {
        if (player == null || focusItem == null) {
            return 1.0F;
        }
        try {
            return Mth.clamp(SEHelper.getFocusCoolDown(player).getCooldownPercent(focusItem), 0.0F, 1.0F);
        } catch (Throwable ignored) {
            return 1.0F;
        }
    }

    private static void updateMotion() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L
                ? 0.016F
                : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0F, 0.001F, 0.05F);
        lastFrameNanos = now;
        animTime += dt;

        float acc = (1.0F - hudScale) * 185.0F - hudScaleVel * 16.5F;
        hudScaleVel += acc * dt;
        hudScale = Mth.clamp(hudScale + hudScaleVel * dt, 0.86F, 1.22F);
        if (Math.abs(1.0F - hudScale) < 0.0015F && Math.abs(hudScaleVel) < 0.004F) {
            hudScale = 1.0F;
            hudScaleVel = 0.0F;
        }

        shakePhase += dt * 54.0F;
        shakeAmp *= (float) Math.exp(-dt * 8.5D);
        if (shakeAmp < 0.02F) {
            shakeAmp = 0.0F;
        }

        if (sweepProgress > 0.0F) {
            sweepProgress += dt * 2.6F;
            if (sweepProgress >= 1.0F) {
                sweepProgress = 0.0F;
            }
        }
        rimFlashAlpha = Math.max(0.0F, rimFlashAlpha - dt * 2.8F);

        float weightLerp = Math.min(1.0F, dt * 16.0F);
        for (int i = 0; i < MAX_SUPPORTED_SLOTS; i++) {
            float target = (i == hudMainHotbarSlot) ? 1.0F : 0.0F;
            HOTBAR_MAIN_WEIGHT[i] += (target - HOTBAR_MAIN_WEIGHT[i]) * weightLerp;
            if (Math.abs(target - HOTBAR_MAIN_WEIGHT[i]) < 0.004F) {
                HOTBAR_MAIN_WEIGHT[i] = target;
            }
            if (HOTBAR_POP_TIMER[i] > 0.0F) {
                HOTBAR_POP_TIMER[i] = Math.max(0.0F, HOTBAR_POP_TIMER[i] - dt * 3.6F);
            }
        }
    }

    private static void fillHorizontalGradient(GuiGraphics graphics, int x, int y, int width, int height,
                                               int leftArgb, int rightArgb) {
        if (width <= 0 || height <= 0) {
            return;
        }
        Matrix4f pose = graphics.pose().last().pose();
        int aL = (leftArgb >>> 24) & 0xFF, rL = (leftArgb >>> 16) & 0xFF, gL = (leftArgb >>> 8) & 0xFF, bL = leftArgb & 0xFF;
        int aR = (rightArgb >>> 24) & 0xFF, rR = (rightArgb >>> 16) & 0xFF, gR = (rightArgb >>> 8) & 0xFF, bR = rightArgb & 0xFF;
        com.mojang.blaze3d.vertex.VertexConsumer vc = graphics.bufferSource().getBuffer(net.minecraft.client.renderer.RenderType.gui());
        vc.vertex(pose, x, y, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x, y + height, 0.0F).color(rL, gL, bL, aL).endVertex();
        vc.vertex(pose, x + width, y + height, 0.0F).color(rR, gR, bR, aR).endVertex();
        vc.vertex(pose, x + width, y, 0.0F).color(rR, gR, bR, aR).endVertex();
    }

    private static String getItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null ? key.toString() : "";
    }

    private static int withAlpha(int rgbOrArgb, float alpha) {
        int a = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
        return (a << 24) | (rgbOrArgb & 0x00FFFFFF);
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

    private static String seconds(long ticks) {
        return String.format(Locale.ROOT, "%.2f", ticks / 20.0D);
    }
}
