package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.network.LovinsWrathProgressPacket;
import com.luckgoose.goosecurios.network.LovinsWrathProgressRequest;
import com.luckgoose.goosecurios.network.ModNetwork;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.common.inventory.CurioSlot;
import top.theillusivec4.curios.common.inventory.CosmeticCurioSlot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class LovinsWrathScreen extends Screen {
    private static final String PREFIX = "gui.goose_curios.lovins_wrath.";
    private static final int ROW_HEIGHT = 38;
    private static final int TEXT = 0xFFE8E8E8;
    private static final int MUTED = 0xFFAAAAAA;
    private static final int ACCENT = 0xFFE75B61;
    private static final int COMPLETE = 0xFF81C995;
    private final Screen parent;
    private final AbstractContainerMenu menu;
    private final Slot slot;
    private final Set<String> expanded = new HashSet<>();
    private ItemStack displayed = ItemStack.EMPTY;
    private String revision = "";
    private final List<Row> rows = new ArrayList<>();
    private int tab;
    private int filter;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private int listTop;
    private int listBottom;
    private double scroll;
    private boolean draggingScrollbar;
    private Component summary = Component.empty();
    private LovinsWrathProgressView progressView;
    private LovinsWrathProgressRequest request;
    private int heartbeatTicks;
    private int summaryWrath = -1;
    private int summaryCompleted = -1;

    public LovinsWrathScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.menu = menu;
        this.slot = slot;
    }

    @Override
    protected void init() {
        panelWidth = Math.max(0, Math.min(500, width - 16));
        panelHeight = Math.max(0, Math.min(350, height - 16));
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        listTop = top + 98;
        listBottom = Math.max(listTop, top + panelHeight - 34);
        buildControls();
        if (request == null) {
            requestProgress();
        }
        refresh();
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void buildControls() {
        clearWidgets();
        int tabWidth = (panelWidth - 24) / 3;
        String[] tabs = {"hunts", "attributes", "rules"};
        for (int i = 0; i < tabs.length; i++) {
            int selected = i;
            Button button = Button.builder(Component.translatable(PREFIX + tabs[i]), value -> {
                tab = selected;
                scroll = 0;
                buildControls();
                rebuildRows();
            }).bounds(left + 10 + i * (tabWidth + 2), top + 45, tabWidth, 20).build();
            button.active = tab != i;
            addRenderableWidget(button);
        }
        if (tab == 0) {
            String[] filters = {"all", "pending", "completed"};
            for (int i = 0; i < filters.length; i++) {
                int selected = i;
                Button button = Button.builder(Component.translatable(PREFIX + filters[i]), value -> {
                    filter = selected;
                    scroll = 0;
                    buildControls();
                    rebuildRows();
                }).bounds(left + 10 + i * (tabWidth + 2), top + 70, tabWidth, 20).build();
                button.active = filter != i;
                addRenderableWidget(button);
            }
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), value -> onClose())
                .bounds(left + (panelWidth - 90) / 2, top + panelHeight - 26, 90, 20).build());
    }

    @Override
    public void tick() {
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
            summary = Component.translatable(PREFIX + "summary", wrath, completed, LovinsWrathConfig.milestoneCount());
            rebuildRows();
            return true;
        }
        return false;
    }

    private void rebuildRows() {
        rows.clear();
        if (tab == 0) {
            buildHunts();
        } else if (tab == 1) {
            buildAttributes();
        } else {
            buildRules();
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void buildHunts() {
        if (progressView == null || !progressView.ready()
                || !revision.equals(progressView.configRevision())) {
            return;
        }
        CompoundTag progress = progressView.progress();
        for (LovinsWrathConfig.GrowthTarget target : LovinsWrathHuntRows.targets(LovinsWrathConfig.growthTargets(), progress, filter)) {
            int kills = LovinsWrathMilestones.kills(progress, target.key());
            var next = target.milestones().stream()
                    .filter(value -> !LovinsWrathMilestones.isClaimed(progress, target.key(), value.kills()))
                    .findFirst().orElse(null);
            boolean done = next == null;
            int claimedCount = filter == 2 ? LovinsWrathHuntRows.milestones(target, progress, 2).size() : 0;
            Component detail = filter == 2 ? Component.translatable(PREFIX + "claimed_count",
                    claimedCount, target.milestones().size())
                    : done ? Component.translatable(PREFIX + "all_claimed")
                    : Component.translatable(PREFIX + "next", Math.min(kills, next.kills()), next.kills(), next.wrath());
            double barProgress = filter == 2
                    ? (target.milestones().isEmpty() ? 1.0D : (double) claimedCount / target.milestones().size())
                    : LovinsWrathHuntRows.nextCompletion(target, progress);
            rows.add(new Row(target.label(), detail, List.of(Component.literal(target.key())), ItemStack.EMPTY,
                    barProgress, done, target.key()));
            if (expanded.contains(target.key())) {
                for (var milestone : LovinsWrathHuntRows.milestones(target, progress, filter)) {
                    boolean claimed = LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills());
                    rows.add(new Row(Component.translatable(PREFIX + "threshold", milestone.kills()),
                            Component.translatable(PREFIX + (claimed ? "claimed" : "reward"), milestone.wrath()),
                            List.of(), ItemStack.EMPTY, -1, claimed, null));
                }
            }
        }
    }

    private void buildAttributes() {
        int wrath = LovinsWrathClientState.wrath();
        for (var attribute : LovinsWrathConfig.attributes()) {
            var scale = attribute.scale();
            Component limit = scale.hasLimit() ? Component.literal(scale.formatLimit())
                    : Component.translatable("tooltip.goose_curios.lovins_wrath.growth.unlimited");
            List<Component> details = List.of(Component.literal(attribute.id().toString()),
                    Component.translatable(PREFIX + "formula", scale.format(scale.basePercent()),
                            scale.format(scale.perWrathPercent()), wrath),
                    Component.translatable(PREFIX + "limit", limit),
                    Component.translatable(PREFIX + "operation." + scale.operation().name().toLowerCase(java.util.Locale.ROOT)));
            rows.add(new Row(attribute.label(), Component.translatable(PREFIX + "bonus", attribute.format(attribute.displayValue(wrath))),
                    details, ItemStack.EMPTY, -1, false, null));
        }
    }

    private void buildRules() {
        addAllowed("weapons", LovinsWrathConfig.allowedWeapons(), false);
        addAllowed("armor", LovinsWrathConfig.allowedArmor(), false);
        addAllowed("curios", LovinsWrathConfig.allowedCurios(), true);
    }

    private void addAllowed(String category, List<String> entries, boolean includeSelf) {
        rows.add(new Row(Component.translatable(PREFIX + category), Component.empty(), List.of(), ItemStack.EMPTY, -1, false, null));
        if (includeSelf) {
            rows.add(new Row(displayed.getHoverName(), Component.translatable(PREFIX + "self"), List.of(), displayed, -1, false, null));
        }
        if (entries.isEmpty() && !includeSelf) {
            rows.add(new Row(Component.translatable(PREFIX + "none"), Component.empty(), List.of(), ItemStack.EMPTY, -1, false, null));
        }
        for (String entry : entries) {
            String value = entry.trim();
            boolean tag = value.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? value.substring(1).trim() : value);
            ItemStack icon = !tag && id != null ? BuiltInRegistries.ITEM.getOptional(id)
                    .map(ItemStack::new).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
            boolean gun = !icon.isEmpty() && net.minecraftforge.fml.ModList.get().isLoaded("tacz")
                    && TaczClientCompat.isGun(icon);
            Component label = gun ? Component.translatable(PREFIX + "tacz_guns")
                    : icon.isEmpty() ? Component.literal(value) : icon.getHoverName();
            Component detail = icon.isEmpty() ? Component.empty() : Component.literal(value);
            if (gun) {
                icon = TaczClientCompat.representativeGun(icon);
            }
            rows.add(new Row(label, detail, List.of(), icon, -1, false, null));
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xF0202023);
        graphics.fill(left, top, left + panelWidth, top + 2, ACCENT);
        graphics.renderItem(displayed, left + 10, top + 12);
        drawFitted(graphics, title, left + 32, top + 10, panelWidth - 42, TEXT);
        drawFitted(graphics, summary, left + 32, top + 26, panelWidth - 42, MUTED);
        if (tab != 0) {
            drawFitted(graphics, Component.translatable(PREFIX + (tab == 1 ? "attribute_scope"
                            : LovinsWrathConfig.blockIronsSpellsDamage() ? "rule_scope" : "rule_scope_weapons_only")),
                    left + 12, top + 76, panelWidth - 24, MUTED);
        }
        Row hovered = null;
        if (listBottom > listTop) {
            graphics.enableScissor(left + 8, listTop, left + panelWidth - 8, listBottom);
            if (rows.isEmpty()) {
                String label = "empty";
                if (tab == 0 && progressView != null) {
                    if (progressView.unavailable()) {
                        label = "unavailable";
                    } else if (!progressView.ready() || !revision.equals(progressView.configRevision())) {
                        label = "loading";
                    }
                }
                drawFitted(graphics, Component.translatable(PREFIX + label), left + 16, listTop + 16, panelWidth - 32, MUTED);
            }
            int first = Math.max(0, (int) scroll / ROW_HEIGHT);
            int last = Math.min(rows.size(), first + (listBottom - listTop) / ROW_HEIGHT + 2);
            for (int index = first; index < last; index++) {
                Row row = rows.get(index);
                int y = listTop + index * ROW_HEIGHT - (int) scroll;
                boolean over = mouseX >= left + 8 && mouseX < left + panelWidth - 16
                        && mouseY >= Math.max(y, listTop) && mouseY < Math.min(y + ROW_HEIGHT - 2, listBottom);
                graphics.fill(left + 8, y, left + panelWidth - 16, y + ROW_HEIGHT - 2,
                        over ? 0xFF38383E : (index % 2 == 0 ? 0xFF29292D : 0xFF242428));
                int textX = left + 16;
                if (!row.icon().isEmpty()) {
                    graphics.renderItem(row.icon(), textX, y + 8);
                    textX += 24;
                }
                int available = left + panelWidth - 32 - textX;
                drawFitted(graphics, row.title(), textX, y + 5, available, row.complete() ? COMPLETE : TEXT);
                drawFitted(graphics, row.detail(), textX, y + 18, available, MUTED);
                if (row.target() != null) {
                    graphics.drawString(font, expanded.contains(row.target()) ? "-" : "+", left + panelWidth - 28, y + 5, MUTED, false);
                }
                if (row.progress() >= 0) {
                    int barWidth = left + panelWidth - 26 - textX;
                    graphics.fill(textX, y + 31, textX + barWidth, y + 33, 0xFF444448);
                    graphics.fill(textX, y + 31, textX + (int) (barWidth * row.progress()), y + 33, row.complete() ? COMPLETE : ACCENT);
                }
                if (over) {
                    hovered = row;
                }
            }
            graphics.disableScissor();
        }
        if (maxScroll() > 0) {
            int visible = listBottom - listTop;
            int handle = Math.min(visible, Math.max(12, visible * visible / (rows.size() * ROW_HEIGHT)));
            int y = listTop + (int) ((visible - handle) * scroll / maxScroll());
            graphics.fill(left + panelWidth - 12, listTop, left + panelWidth - 9, listBottom, 0xFF444448);
            graphics.fill(left + panelWidth - 12, y, left + panelWidth - 9, y + handle, MUTED);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hovered != null) {
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(hovered.title());
            if (!hovered.detail().getString().isEmpty()) {
                tooltip.add(hovered.detail());
            }
            tooltip.addAll(hovered.tooltip());
            graphics.renderComponentTooltip(font, tooltip, mouseX, mouseY);
        }
    }

    private void drawFitted(GuiGraphics graphics, Component text, int x, int y, int available, int color) {
        if (font.width(text) <= available) {
            graphics.drawString(font, text, x, y, color, false);
        } else {
            graphics.drawString(font, font.plainSubstrByWidth(text.getString(), Math.max(0, available - font.width("..."))) + "...", x, y, color, false);
        }
    }

    private int maxScroll() {
        int visible = listBottom - listTop;
        return visible <= 0 ? 0 : Math.max(0, rows.size() * ROW_HEIGHT - visible);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (x >= left && x < left + panelWidth && y >= listTop && y < listBottom) {
            scroll = Mth.clamp(scroll - delta * ROW_HEIGHT, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(x, y, delta);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && y >= listTop && y < listBottom && x >= left + 8 && x < left + panelWidth - 8) {
            if (x >= left + panelWidth - 16 && maxScroll() > 0) {
                draggingScrollbar = true;
                dragScrollbar(y);
                return true;
            }
            int index = (int) (y - listTop + scroll) / ROW_HEIGHT;
            if (index >= 0 && index < rows.size() && rows.get(index).target() != null) {
                String target = rows.get(index).target();
                if (!expanded.add(target)) {
                    expanded.remove(target);
                }
                rebuildRows();
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    private void dragScrollbar(double y) {
        int visible = listBottom - listTop;
        if (visible <= 0) {
            scroll = 0;
            return;
        }
        scroll = Mth.clamp((y - listTop) / visible, 0, 1) * maxScroll();
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (draggingScrollbar && button == 0) {
            dragScrollbar(y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        draggingScrollbar = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if ((key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) && listBottom > listTop) {
            scroll = Mth.clamp(scroll + (key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1) * (listBottom - listTop), 0, maxScroll());
            return true;
        }
        if (minecraft != null && minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        sendAction(LovinsWrathProgressRequest.CLOSE);
        super.removed();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(minecraft.player != null && minecraft.player.containerMenu == menu ? parent : null);
        }
    }

    private record Row(Component title, Component detail, List<Component> tooltip, ItemStack icon,
                       double progress, boolean complete, String target) {
    }
}
