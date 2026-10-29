package com.luckgoose.goosecurios.client;

import com.luckgoose.goosecurios.config.LovinsWrathConfig;
import com.luckgoose.goosecurios.item.LovinsWrathItem;
import com.luckgoose.goosecurios.util.LovinsWrathMilestones;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    public LovinsWrathScreen(Screen parent, AbstractContainerMenu menu, Slot slot) {
        super(Component.translatable(PREFIX + "title"));
        this.parent = parent;
        this.menu = menu;
        this.slot = slot;
    }

    @Override
    protected void init() {
        panelWidth = Math.min(500, width - 16);
        panelHeight = Math.min(350, height - 16);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        listTop = top + 98;
        listBottom = top + panelHeight - 34;
        buildControls();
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
        refresh();
    }

    private void refresh() {
        ItemStack current = slot.getItem();
        String currentRevision = LovinsWrathConfig.revision();
        if (!ItemStack.matches(current, displayed) || !revision.equals(currentRevision)) {
            displayed = current.copy();
            revision = currentRevision;
            summary = Component.translatable(PREFIX + "summary", LovinsWrathItem.getKillPoints(displayed),
                    LovinsWrathItem.getCompletedMilestones(displayed), LovinsWrathConfig.milestoneCount());
            rebuildRows();
        }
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
        CompoundTag progress = LovinsWrathItem.milestoneProgress(displayed);
        for (LovinsWrathConfig.GrowthTarget target : LovinsWrathConfig.growthTargets()) {
            int kills = LovinsWrathMilestones.kills(progress, target.key());
            var next = target.milestones().stream()
                    .filter(value -> !LovinsWrathMilestones.isClaimed(progress, target.key(), value.kills()))
                    .findFirst().orElse(null);
            boolean done = next == null;
            if ((filter == 1 && done) || (filter == 2 && !done)) {
                continue;
            }
            Component detail = done ? Component.translatable(PREFIX + "all_claimed")
                    : Component.translatable(PREFIX + "next", Math.min(kills, next.kills()), next.kills(), next.wrath());
            EntityType<?> type = target.tag() ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(target.id()).orElse(null);
            SpawnEggItem egg = type == null ? null : SpawnEggItem.byId(type);
            ItemStack icon = egg == null ? displayed : new ItemStack(egg);
            rows.add(new Row(target.label(), detail, List.of(Component.literal(target.key())), icon,
                    done ? 1 : Math.min(1, (double) kills / next.kills()), done, target.key()));
            if (expanded.contains(target.key())) {
                for (var milestone : target.milestones()) {
                    boolean claimed = LovinsWrathMilestones.isClaimed(progress, target.key(), milestone.kills());
                    rows.add(new Row(Component.translatable(PREFIX + "threshold", milestone.kills()),
                            Component.translatable(PREFIX + (claimed ? "claimed" : "reward"), milestone.wrath()),
                            List.of(), ItemStack.EMPTY, -1, claimed, null));
                }
            }
        }
    }

    private void buildAttributes() {
        int wrath = LovinsWrathItem.getKillPoints(displayed);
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
            Component label = icon.isEmpty() ? Component.literal(value) : icon.getHoverName();
            rows.add(new Row(label, Component.literal(value), List.of(label, Component.literal(value)), icon, -1, false, null));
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
            drawFitted(graphics, Component.translatable(PREFIX + (tab == 1 ? "attribute_scope" : "rule_scope")),
                    left + 12, top + 76, panelWidth - 24, MUTED);
        }
        Row hovered = null;
        graphics.enableScissor(left + 8, listTop, left + panelWidth - 8, listBottom);
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, Component.translatable(PREFIX + "empty"), width / 2, listTop + 16, MUTED);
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
        if (maxScroll() > 0) {
            int visible = listBottom - listTop;
            int handle = Math.max(12, visible * visible / (rows.size() * ROW_HEIGHT));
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
        return Math.max(0, rows.size() * ROW_HEIGHT - (listBottom - listTop));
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
            if (index < rows.size() && rows.get(index).target() != null) {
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
        scroll = Mth.clamp((y - listTop) / (listBottom - listTop), 0, 1) * maxScroll();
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
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP) {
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
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(minecraft.player != null && minecraft.player.containerMenu == menu ? parent : null);
        }
    }

    private record Row(Component title, Component detail, List<Component> tooltip, ItemStack icon,
                       double progress, boolean complete, String target) {
    }
}
