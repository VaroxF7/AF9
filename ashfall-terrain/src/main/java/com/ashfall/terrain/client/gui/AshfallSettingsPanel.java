package com.ashfall.terrain.client.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import com.ashfall.terrain.config.AshfallCategory;
import com.ashfall.terrain.config.AshfallConfig;
import com.ashfall.terrain.config.SettingEntry;

/**
 * Embeddable, scrollable GT:NH 2.9 Novigen settings panel.
 * Can be hosted inside {@link AshfallSettingsScreen} or embedded directly as a page inside the Noviux mod.
 */
public class AshfallSettingsPanel {

    private static final int ROW_HEIGHT = 26;
    private static final int TAB_HEIGHT = 20;

    private int x;
    private int y;
    private int width;
    private int height;

    private AshfallCategory activeCategory = AshfallCategory.SETTINGS;
    private String searchQuery = "";
    private double scrollOffset = 0.0;

    private final Map<String, Object> pendingValues = new HashMap<>();
    private final List<AbstractWidget> managedWidgets = new ArrayList<>();
    private final List<RowEntry> visibleRows = new ArrayList<>();

    private Screen hostScreen;
    private Consumer<AbstractWidget> widgetAdder;
    private Consumer<AbstractWidget> widgetRemover;
    private EditBox searchBox;

    public AshfallSettingsPanel(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        loadPendingFromConfig();
    }

    public void loadPendingFromConfig() {
        pendingValues.clear();
        for (SettingEntry<?> entry : AshfallConfig.getAllEntries()) {
            pendingValues.put(entry.getKey(), entry.get());
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        rebuildWidgets();
    }

    public void mount(Screen host, Consumer<AbstractWidget> adder, Consumer<AbstractWidget> remover) {
        this.hostScreen = host;
        this.widgetAdder = adder;
        this.widgetRemover = remover;
        rebuildWidgets();
    }

    public AshfallCategory getActiveCategory() {
        return activeCategory;
    }

    public void setActiveCategory(AshfallCategory category) {
        this.activeCategory = category;
        this.scrollOffset = 0.0;
        rebuildWidgets();
    }

    public void resetCategory() {
        for (SettingEntry<?> entry : AshfallConfig.getEntries(activeCategory)) {
            pendingValues.put(entry.getKey(), entry.getDefaultValue());
        }
        rebuildWidgets();
    }

    public void resetAllToDefaults() {
        for (SettingEntry<?> entry : AshfallConfig.getAllEntries()) {
            pendingValues.put(entry.getKey(), entry.getDefaultValue());
        }
        rebuildWidgets();
    }

    public void saveToConfig() {
        for (SettingEntry<?> entry : AshfallConfig.getAllEntries()) {
            Object val = pendingValues.get(entry.getKey());
            if (val != null) {
                applyTyped(entry, val);
            }
        }
        AshfallConfig.saveToSpec();
    }

    @SuppressWarnings("unchecked")
    private static <T> void applyTyped(SettingEntry<T> entry, Object value) {
        entry.set((T) value);
    }

    public boolean hasUnsavedChanges() {
        for (SettingEntry<?> entry : AshfallConfig.getAllEntries()) {
            Object pending = pendingValues.get(entry.getKey());
            Object current = entry.get();
            if (pending == null) continue;
            if (pending instanceof Float pf && current instanceof Float cf) {
                if (Math.abs(pf - cf) > 1e-5f) return true;
            } else if (!pending.equals(current)) {
                return true;
            }
        }
        return false;
    }

    private void clearManagedWidgets() {
        if (widgetRemover != null) {
            for (AbstractWidget w : managedWidgets) {
                widgetRemover.accept(w);
            }
        }
        managedWidgets.clear();
        visibleRows.clear();
    }

    private void addWidget(AbstractWidget w) {
        managedWidgets.add(w);
        if (widgetAdder != null) {
            widgetAdder.accept(w);
        }
    }

    public void rebuildWidgets() {
        if (hostScreen == null || widgetAdder == null) return;
        Font font = Minecraft.getInstance().font;
        clearManagedWidgets();

        // Category Tabs
        AshfallCategory[] categories = AshfallCategory.values();
        int tabCount = categories.length;
        int tabGap = 3;
        int totalTabWidth = width - 4;
        int tabWidth = Math.max(48, (totalTabWidth - tabGap * (tabCount - 1)) / tabCount);
        int tabX = x + 2;
        int tabY = y;

        for (AshfallCategory cat : categories) {
            boolean selected = cat == activeCategory;
            Component label = Component.literal(cat.getDisplayName())
                    .withStyle(selected ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
            Button tabBtn = Button.builder(label, btn -> setActiveCategory(cat))
                    .bounds(tabX, tabY, tabWidth, TAB_HEIGHT)
                    .tooltip(Tooltip.create(Component.literal(cat.getDescription())))
                    .build();
            tabBtn.active = !selected;
            addWidget(tabBtn);
            tabX += tabWidth + tabGap;
        }

        // Search box
        int searchY = y + TAB_HEIGHT + 6;
        String prevQuery = searchQuery;
        searchBox = new EditBox(font, x + 2, searchY, width - 4, 18, Component.literal("Search settings..."));
        searchBox.setHint(Component.literal("Search settings..."));
        searchBox.setValue(prevQuery);
        searchBox.setResponder(q -> {
            if (!q.equals(searchQuery)) {
                searchQuery = q;
                scrollOffset = 0.0;
                rebuildRowsOnly();
            }
        });
        addWidget(searchBox);

        rebuildRowsOnly();
    }

    private void rebuildRowsOnly() {
        if (hostScreen == null || widgetAdder == null) return;
        // Remove everything except the tabs and search box (keep first tabCount + 1 widgets)
        int fixedCount = AshfallCategory.values().length + 1;
        while (managedWidgets.size() > fixedCount) {
            AbstractWidget w = managedWidgets.remove(managedWidgets.size() - 1);
            if (widgetRemover != null) {
                widgetRemover.accept(w);
            }
        }
        visibleRows.clear();

        List<SettingEntry<?>> source = searchQuery.isBlank()
                ? AshfallConfig.getEntries(activeCategory)
                : filterAllEntries(searchQuery);

        int listTop = getListTop();
        int listBottom = getListBottom();
        int listHeight = Math.max(20, listBottom - listTop);
        int maxScroll = Math.max(0, source.size() * ROW_HEIGHT - listHeight);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
        if (scrollOffset < 0) scrollOffset = 0;

        Font font = Minecraft.getInstance().font;
        int rowWidth = width - 14;

        for (int i = 0; i < source.size(); i++) {
            SettingEntry<?> entry = source.get(i);
            int rowY = (int) (listTop + i * ROW_HEIGHT - scrollOffset);
            boolean inView = rowY + ROW_HEIGHT > listTop && rowY < listBottom;
            RowEntry row = new RowEntry(entry, rowY);
            visibleRows.add(row);

            if (!inView) continue;

            int resetSize = 20;
            int resetX = x + rowWidth - resetSize;
            int controlY = rowY + 3;

            Button resetBtn = Button.builder(Component.literal("R"), btn -> {
                pendingValues.put(entry.getKey(), entry.getDefaultValue());
                rebuildRowsOnly();
            }).bounds(resetX, controlY, resetSize, 20)
                    .tooltip(Tooltip.create(Component.literal("Reset to GT:NH 2.9 default: " + entry.getDefaultValue())))
                    .build();
            resetBtn.active = !isPendingDefault(entry);
            addWidget(resetBtn);

            if (entry.getValueType() == SettingEntry.ValueType.BOOLEAN) {
                boolean val = Boolean.TRUE.equals(pendingValues.get(entry.getKey()));
                Button toggle = Button.builder(boolLabel(val), btn -> {
                    boolean next = !Boolean.TRUE.equals(pendingValues.get(entry.getKey()));
                    pendingValues.put(entry.getKey(), next);
                    btn.setMessage(boolLabel(next));
                    resetBtn.active = !isPendingDefault(entry);
                }).bounds(resetX - 94, controlY, 90, 20).build();
                addWidget(toggle);
            } else {
                int editWidth = 62;
                int sliderWidth = Math.max(60, Math.min(125, rowWidth - 220));
                int editX = resetX - editWidth - 4;
                int sliderX = editX - sliderWidth - 4;

                double min = entry.getMinValue();
                double max = entry.getMaxValue();
                double cur = ((Number) pendingValues.get(entry.getKey())).doubleValue();

                EditBox numBox = new EditBox(font, editX, controlY + 1, editWidth, 18, Component.literal(entry.getName()));
                numBox.setValue(formatNumber(entry, cur));

                NumericSlider slider = new NumericSlider(
                        sliderX, controlY, sliderWidth, 20,
                        entry, min, max, cur,
                        newVal -> {
                            storeNumber(entry, newVal);
                            numBox.setValue(formatNumber(entry, newVal));
                            resetBtn.active = !isPendingDefault(entry);
                        });

                numBox.setResponder(text -> {
                    try {
                        double parsed = Double.parseDouble(text.trim());
                        double clamped = Math.max(min, Math.min(max, parsed));
                        storeNumber(entry, clamped);
                        slider.syncFromExternal(clamped);
                        resetBtn.active = !isPendingDefault(entry);
                    } catch (NumberFormatException ignored) {
                    }
                });

                addWidget(slider);
                addWidget(numBox);
            }
        }
    }

    private List<SettingEntry<?>> filterAllEntries(String query) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<SettingEntry<?>> out = new ArrayList<>();
        for (SettingEntry<?> e : AshfallConfig.getAllEntries()) {
            if (e.getName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getKey().toLowerCase(Locale.ROOT).contains(q)
                    || e.getComment().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(e);
            }
        }
        return out;
    }

    private boolean isPendingDefault(SettingEntry<?> entry) {
        Object val = pendingValues.get(entry.getKey());
        if (val instanceof Float f && entry.getDefaultValue() instanceof Float d) {
            return Math.abs(f - d) < 1e-5f;
        }
        return entry.getDefaultValue().equals(val);
    }

    private void storeNumber(SettingEntry<?> entry, double val) {
        if (entry.getValueType() == SettingEntry.ValueType.INTEGER) {
            pendingValues.put(entry.getKey(), (int) Math.round(val));
        } else {
            pendingValues.put(entry.getKey(), (float) val);
        }
    }

    private static String formatNumber(SettingEntry<?> entry, double val) {
        if (entry.getValueType() == SettingEntry.ValueType.INTEGER) {
            return Integer.toString((int) Math.round(val));
        }
        if (Math.abs(val) >= 100.0) {
            return String.format(Locale.ROOT, "%.1f", val);
        }
        return String.format(Locale.ROOT, "%.2f", val);
    }

    private static Component boolLabel(boolean val) {
        return Component.literal(val ? "ON" : "OFF")
                .withStyle(val ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private int getListTop() {
        return y + TAB_HEIGHT + 30;
    }

    private int getListBottom() {
        return y + height - 4;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (mouseX < x || mouseX > x + width || mouseY < getListTop() || mouseY > getListBottom()) {
            return false;
        }
        int totalRows = searchQuery.isBlank()
                ? AshfallConfig.getEntries(activeCategory).size()
                : filterAllEntries(searchQuery).size();
        int listHeight = Math.max(20, getListBottom() - getListTop());
        int maxScroll = Math.max(0, totalRows * ROW_HEIGHT - listHeight);
        if (maxScroll <= 0) return false;

        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - delta * 18.0));
        rebuildRowsOnly();
        return true;
    }

    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Font font = Minecraft.getInstance().font;
        int listTop = getListTop();
        int listBottom = getListBottom();

        // Subtle panel background
        g.fill(x, listTop - 2, x + width, listBottom + 2, 0x66000000);

        SettingEntry<?> hoveredEntry = null;
        int labelMaxX = x + width - 220;

        for (RowEntry row : visibleRows) {
            int ry = row.y;
            if (ry + ROW_HEIGHT <= listTop || ry >= listBottom) continue;

            boolean hovered = mouseX >= x && mouseX <= x + width && mouseY >= ry && mouseY < ry + ROW_HEIGHT;
            if (hovered) {
                g.fill(x + 2, ry, x + width - 10, ry + ROW_HEIGHT - 1, 0x33FFFFFF);
                hoveredEntry = row.entry;
            }

            String title = row.entry.getName();
            if (row.entry.isRequiresRestart()) {
                title = title + " *";
            }
            int color = isPendingDefault(row.entry) ? 0xFFE0E0E0 : 0xFFFFD866;
            String trimmed = font.plainSubstrByWidth(title, Math.max(40, labelMaxX - (x + 8)));
            g.text(font, trimmed, x + 8, ry + 8, color, false);
        }

        // Scrollbar
        int totalHeight = visibleRows.size() * ROW_HEIGHT;
        int viewHeight = Math.max(20, listBottom - listTop);
        if (totalHeight > viewHeight) {
            int barX = x + width - 6;
            g.fill(barX, listTop, barX + 4, listBottom, 0x44000000);
            int thumbH = Math.max(16, (int) ((double) viewHeight * viewHeight / totalHeight));
            int maxScroll = totalHeight - viewHeight;
            int thumbY = listTop + (int) ((scrollOffset / maxScroll) * (viewHeight - thumbH));
            g.fill(barX, thumbY, barX + 4, thumbY + thumbH, 0xAAFFFFFF);
        }

        // Hover tooltip
        if (hoveredEntry != null && hostScreen != null && mouseX < labelMaxX) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(hoveredEntry.getName()).withStyle(ChatFormatting.YELLOW));
            lines.add(Component.literal(hoveredEntry.getComment()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("Default: " + hoveredEntry.getDefaultValue()).withStyle(ChatFormatting.AQUA));
            if (hoveredEntry.isRequiresRestart()) {
                lines.add(Component.literal("* Requires world/game restart to take effect").withStyle(ChatFormatting.GOLD));
            }
            g.setTooltipForNextFrame(font, lines, java.util.Optional.empty(), mouseX, mouseY);
        }
    }

    private record RowEntry(SettingEntry<?> entry, int y) {}

    private static final class NumericSlider extends AbstractSliderButton {

        private final SettingEntry<?> entry;
        private final double min;
        private final double max;
        private final Consumer<Double> onChange;

        NumericSlider(
                int x, int y, int width, int height,
                SettingEntry<?> entry, double min, double max, double initial,
                Consumer<Double> onChange) {
            super(x, y, width, height, Component.empty(), normalize(initial, min, max));
            this.entry = entry;
            this.min = min;
            this.max = max;
            this.onChange = onChange;
            updateMessage();
        }

        private static double normalize(double val, double min, double max) {
            if (max <= min) return 0.0;
            return Math.max(0.0, Math.min(1.0, (val - min) / (max - min)));
        }

        void syncFromExternal(double val) {
            this.value = normalize(val, min, max);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            double real = min + this.value * (max - min);
            setMessage(Component.literal(formatNumber(entry, real)));
        }

        @Override
        protected void applyValue() {
            double real = min + this.value * (max - min);
            onChange.accept(real);
        }
    }
}
