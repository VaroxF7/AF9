package com.af9.core.datacenter;

import com.af9.core.AF9Core;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.gui.UITemplate;

import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.util.DrawerHelper;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.gregtechceu.gtceu.api.gui.widget.SlotWidget;
import com.lowdragmc.lowdraglib.gui.widget.Widget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The screen of a server rack (of a tall rack: all six bays, the upper half's first): one row a bay, with the module's face in the middle, a heat bar and a cooling bar on the
 * left and its buttons on the right (switch on or off, open the module's own screen, overclock), then the rack's readings
 * and the player's inventory. A module's screen is a second page of the same window ({@link Pager}): clicking
 * an installed module with an empty hand opens the window on its page.
 * <p>
 * The module screens are placeholders: they show what the module does to the rack and say that its function is not built yet.
 */
@SuppressWarnings("removal") // new ResourceLocation(ns, path) is the only constructor on 1.20.1
public final class RackUI {

    private RackUI() {}

    public static final int WIDTH = 176;
    private static final int TOP = 20, ROW = 22;
    private static final int BAR_HEAT = 9, BAR_COOL = 19, FACE = 31, FACE_W = 86;
    private static final int BTN_POWER = 120, BTN_OPEN = 136, BTN_OC = 152;
    /** The outline of the module under the cursor: light grey at about a third opacity. */
    private static final int HOVER = 0x60D2D2D2;

    /** Client: the page the next screen of a rack at this position opens on (set by the packet that precedes the window). */
    private static final Map<BlockPos, Integer> PENDING = new HashMap<>();

    public static void setPendingPage(BlockPos pos, int page) {
        PENDING.put(pos.immutable(), page);
    }

    private static int takePendingPage(BlockPos pos) {
        Integer page = PENDING.remove(pos);
        return page == null ? -1 : page;
    }

    public static ResourceLocation moduleTexture(RackModuleType type) {
        return new ResourceLocation(AF9Core.MOD_ID, "textures/entity/rack/" + type.id + ".png");
    }

    // ---- the window ------------------------------------------------------------------------------------------

    public static ModularUI create(ServerRackMachine rack, Player player) {
        // a tall rack (two racks stacked) shows all its bays, the upper half's first; a row is a bay of one of the halves
        List<ServerRackMachine> halves = rack.halves();
        int rows = halves.size() * ServerRackMachine.SLOTS;
        int row = rows > ServerRackMachine.SLOTS ? 19 : ROW;
        int infoY = TOP + rows * row + 4;
        int invY = infoY + 40;
        int height = invY + 76 + 8;
        ModularUI ui = new ModularUI(WIDTH, height, rack, player).background(GuiTextures.BACKGROUND);

        Pager pager = new Pager(rows, i -> halves.get(i / ServerRackMachine.SLOTS).moduleAt(i % ServerRackMachine.SLOTS));
        WidgetGroup main = new WidgetGroup(0, 0, WIDTH, height);
        main.addWidget(new LabelWidget(8, 6, () -> Component.translatable(halves.size() > 1 ? "af9.datacenter.ui.tall_rack" :
                "block.gtceu.server_rack").getString()));
        for (int i = 0; i < rows; i++) {
            ServerRackMachine half = halves.get(i / ServerRackMachine.SLOTS);
            int slot = i % ServerRackMachine.SLOTS;
            int page = i;
            int y = TOP + i * row;
            int h = row - 3;
            int by = y + (h - 14) / 2;
            // heat of the module, and the cooling fluid of its half of the rack
            main.addWidget(new Bar(BAR_HEAT, y, 7, h, () -> half.slotHeat(slot) / 12F, 0xFFE8743B,
                    () -> List.of(Component.translatable("af9.datacenter.ui.bar_heat", half.slotHeat(slot)))));
            main.addWidget(new Bar(BAR_COOL, y, 7, h, () -> half.coolantMb() / (float) ServerRackMachine.COOLANT_CAPACITY,
                    0xFF2FD0C0, () -> List.of(Component.translatable("af9.datacenter.ui.bar_cool",
                            fmt(half.coolantMb()), fmt(ServerRackMachine.COOLANT_CAPACITY)))));
            main.addWidget(new Face(FACE, y, FACE_W, h, half, slot));
            BooleanSupplier has = () -> half.moduleAt(slot) != null;
            main.addWidget(new Button(BTN_POWER, by, 14, 14, has,
                    () -> half.isEnabled(slot) ? "I" : "O", () -> half.isEnabled(slot) ? 0xFF2E7D32 : 0xFF8E2A2A,
                    null, () -> half.setEnabled(slot, !half.isEnabled(slot)),
                    Component.translatable("af9.datacenter.ui.power")));
            main.addWidget(new Button(BTN_OPEN, by, 14, 14, has, () -> ">", () -> 0xFF5A5F66,
                    () -> pager.show(page), null, Component.translatable("af9.datacenter.ui.open")));
            main.addWidget(new Button(BTN_OC, by, 20, 14,
                    () -> half.moduleAt(slot) == RackModuleType.COMPUTING, () -> "OC" + half.ocLevel(slot),
                    () -> half.isOverclocked(slot) ? 0xFFB26A00 : 0xFF5A5F66, null,
                    () -> half.setOcLevel(slot, nextOc(half, slot)),
                    Component.translatable("af9.datacenter.ui.overclock")));
        }
        main.addWidget(new LabelWidget(8, infoY, () -> {
            float hottest = 0F;
            boolean overheated = false;
            for (ServerRackMachine half : halves) {
                hottest = Math.max(hottest, half.temperature());
                overheated |= half.isOverheated();
            }
            String note = overheated ? Component.translatable("af9.datacenter.ui.overheated").getString() : "";
            boolean computing = false;
            for (ServerRackMachine half : halves) {
                for (int b = 0; b < half.slots; b++) computing |= half.moduleAt(b) == RackModuleType.COMPUTING;
            }
            int pct = halves.get(halves.size() - 1).computingPercent();
            if (computing && pct < 100 && !overheated) {
                note = Component.translatable("af9.datacenter.ui.computing_pct", pct).getString();
            }
            return Component.translatable("af9.datacenter.ui.heat", String.format(Locale.ROOT, "%.0f", hottest), note)
                    .getString();
        }));
        main.addWidget(new LabelWidget(8, infoY + 10, () -> {
            int cool = 0, hot = 0, use = 0;
            for (ServerRackMachine half : halves) {
                cool += half.coolantMb();
                hot += half.hotMb();
                use = Math.max(use, half.coolantUse());
            }
            return Component.translatable("af9.datacenter.ui.cooling", fmt(cool), fmt(hot), fmt(use)).getString();
        }));
        main.addWidget(new LabelWidget(8, infoY + 20, () -> {
            int provided = 0;
            for (ServerRackMachine half : halves) provided += half.cuTotal();
            return Component.translatable("af9.datacenter.ui.network", rack.networkUsed(), rack.networkTotal(), provided)
                    .getString();
        }));
        main.addWidget(new LabelWidget(8, infoY + 30, () -> powerLine(halves)));
        WidgetGroup inventory = UITemplate.bindPlayerInventory(player.getInventory(), GuiTextures.SLOT, 7, invY, true);
        pager.main = main;
        pager.inventory = inventory;
        ui.widget(main);
        ui.widget(inventory);

        for (int i = 0; i < rows; i++) {
            ServerRackMachine half = halves.get(i / ServerRackMachine.SLOTS);
            int slot = i % ServerRackMachine.SLOTS;
            WidgetGroup page = modulePage(half, halves, slot, i, height, pager);
            pager.pages[i] = page;
            ui.widget(page);
            WidgetGroup storage = storagePage(half, halves, slot, i, height, pager);
            pager.storagePages[i] = storage;
            ui.widget(storage);
        }
        ui.widget(new Gate(pager));
        pager.show(player.level().isClientSide ? takePendingPage(rack.getPos()) : -1);
        return ui;
    }

    /** "Power: 24 EU/t, running" / "no power" / "standby", of the whole (tall) rack. */
    private static String powerLine(List<ServerRackMachine> halves) {
        int draw = 0;
        boolean all = true, any = false;
        for (ServerRackMachine half : halves) {
            draw += half.powerDraw();
            any |= half.powerDraw() > 0;
            all &= half.hasPower();
        }
        String state = Component.translatable(!any ? (all ? "af9.datacenter.ui.power_standby" : "af9.datacenter.ui.power_none") :
                all ? "af9.datacenter.ui.power_on" : "af9.datacenter.ui.power_off").getString();
        return Component.translatable("af9.datacenter.ui.power_line", draw, state).getString();
    }

    /** The overclock level a click on the OC button gives: one up, back to 0 after the highest. */
    private static int nextOc(ServerRackMachine rack, int slot) {
        RackModuleType type = rack.moduleAt(slot);
        if (type == null) return 0;
        int next = rack.ocLevel(slot) + 1;
        return next > type.maxOc() ? 0 : next;
    }

    private static String ampsLine(RackModuleType type, int level) {
        return Component.translatable("af9.datacenter.ui.amps", type.amps(level), GTValues.VNF[type.tier(level)],
                fmt((int) type.ownEut(level))).getString();
    }

    private static Component bayTitle(ServerRackMachine rack, int slot, int bayNumber) {
        RackModuleType type = rack.moduleAt(slot);
        return Component.literal((type == null ? Component.translatable("af9.datacenter.ui.empty_bay") : type.displayName())
                .getString() + "  (" + Component.translatable("af9.datacenter.ui.bay", bayNumber + 1).getString() + ")");
    }

    /** The switch buttons of a module page (back, on / off, and overclock for the Computing Module). */
    private static void pageButtons(WidgetGroup page, ServerRackMachine rack, int slot, int x, int y, Pager pager) {
        page.addWidget(new Button(x, y, 14, 14, () -> true, () -> "<", () -> 0xFF5A5F66, () -> pager.show(-1), null,
                Component.translatable("af9.datacenter.ui.back")));
        BooleanSupplier has = () -> rack.moduleAt(slot) != null;
        page.addWidget(new Button(x + 18, y, 14, 14, has, () -> rack.isEnabled(slot) ? "I" : "O",
                () -> rack.isEnabled(slot) ? 0xFF2E7D32 : 0xFF8E2A2A, null,
                () -> rack.setEnabled(slot, !rack.isEnabled(slot)), Component.translatable("af9.datacenter.ui.power")));
        page.addWidget(new Button(x + 36, y, 22, 14, () -> rack.moduleAt(slot) == RackModuleType.COMPUTING, () -> "OC" + rack.ocLevel(slot),
                () -> rack.isOverclocked(slot) ? 0xFFB26A00 : 0xFF5A5F66, null,
                () -> rack.setOcLevel(slot, nextOc(rack, slot)),
                Component.translatable("af9.datacenter.ui.overclock")));
    }

    /** The load, power and computing-unit lines every module page has. */
    private static void loadLabels(WidgetGroup page, ServerRackMachine rack, int slot, int y) {
        page.addWidget(new LabelWidget(8, y, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == null) return "";
            return Component.translatable("af9.datacenter.ui.module_load", rack.slotHeat(slot),
                    type.heat * type.heatFactor(rack.ocLevel(slot))).getString();
        }));
        page.addWidget(new LabelWidget(8, y + 10, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == null) return "";
            int level = rack.ocLevel(slot);
            return Component.translatable("af9.datacenter.ui.module_power_line", fmt((int) type.totalEut(level)),
                    GTValues.VNF[RackModuleType.BASE_TIER], ampsLine(type, level)).getString();
        }));
        page.addWidget(new LabelWidget(8, y + 20, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == null) return "";
            int level = rack.ocLevel(slot);
            if (type.provides > 0) {
                int full = type.provides * type.outputFactor(level);
                return Component.translatable("af9.datacenter.ui.module_provides_pct", full * rack.computingPercent() / 100,
                        full, rack.computingPercent()).getString();
            }
            return Component.translatable("af9.datacenter.ui.module_uses", type.uses).getString();
        }));
        // the overclock scale of the Computing Module: every level, the current one marked
        for (int level = 0; level <= RackModuleType.MAX_OC; level++) {
            int l = level;
            page.addWidget(new LabelWidget(8, y + 70 + 10 * level, () -> {
                RackModuleType type = rack.moduleAt(slot);
                if (type == null || type.maxOc() == 0) return "";
                return (rack.ocLevel(slot) == l ? "> " : "  ") + Component.translatable("af9.datacenter.ui.oc_level", l,
                        ampsLine(type, l), type.outputFactor(l)).getString();
            }));
        }
    }

    /** The module's own screen: what it does to the rack, its switches, and (for the placeholders) that its function is not built yet. */
    private static WidgetGroup modulePage(ServerRackMachine rack, List<ServerRackMachine> halves, int slot, int bayNumber,
                                          int height, Pager pager) {
        WidgetGroup page = new WidgetGroup(0, 0, WIDTH, height);
        page.addWidget(new LabelWidget(8, 6, () -> bayTitle(rack, slot, bayNumber).getString()));
        page.addWidget(new Face(8, 20, 160, 40, rack, slot));
        pageButtons(page, rack, slot, 8, 66, pager);
        // the Hosting Module's mode: Crafting Calculation (an AE2 crafting CPU) or the placeholder
        page.addWidget(new Button(66, 66, 104, 14, () -> rack.moduleAt(slot) == RackModuleType.HOSTING,
                () -> Component.translatable("af9.datacenter.ui.hosting_mode." + rack.hostingMode(slot)).getString(),
                () -> rack.hostingMode(slot) == 0 ? 0xFF1565C0 : 0xFF5A5F66, null,
                () -> rack.setHostingMode(slot, 1 - rack.hostingMode(slot)),
                Component.translatable("af9.datacenter.ui.hosting_mode")));
        loadLabels(page, rack, slot, 84);
        page.addWidget(new LabelWidget(8, 114, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == RackModuleType.HOSTING) {
                return Component.translatable("af9.datacenter.ui.hosting." + rack.hostingMode(slot) + ".0").getString();
            }
            return type == null ? "" : Component.translatable("af9.datacenter.ui.placeholder." + type.id + ".0").getString();
        }));
        page.addWidget(new LabelWidget(8, 124, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == RackModuleType.HOSTING) {
                return Component.translatable("af9.datacenter.ui.hosting." + rack.hostingMode(slot) + ".1").getString();
            }
            return type == null ? "" : Component.translatable("af9.datacenter.ui.placeholder." + type.id + ".1").getString();
        }));
        page.addWidget(new LabelWidget(8, 144, () -> {
            RackModuleType type = rack.moduleAt(slot);
            if (type == null || type == RackModuleType.NETWORK || type == RackModuleType.COMPUTING || type.coProcessors() > 0 || (type == RackModuleType.HOSTING && rack.hostingMode(slot) == 0)) return "";
            return Component.translatable("af9.datacenter.ui.placeholder").getString();
        }).setTextColor(0xFFB26A00));
        // the Network Module's page also says how the rack stands with AE2
        page.addWidget(new LabelWidget(8, 134, () -> rack.moduleAt(slot) != RackModuleType.NETWORK ? "" :
                Component.translatable(rack.meOnline() ? "af9.datacenter.ui.me_online" : "af9.datacenter.ui.me_offline")
                        .getString()));
        page.addWidget(new LabelWidget(8, 144, () -> {
            if (rack.moduleAt(slot) != RackModuleType.NETWORK) return "";
            int running = rack.runningNetworkModules();
            return Component.translatable("af9.datacenter.ui.me_serves", rack.storageBays(),
                    running * RackModuleType.STORAGE_PER_NETWORK, running).getString();
        }));
        return page;
    }

    /** The Storage Bay Module's screen: its cell slots (AE2 storage cells), switches and the player's inventory below. */
    private static WidgetGroup storagePage(ServerRackMachine rack, List<ServerRackMachine> halves, int slot, int bayNumber,
                                           int height, Pager pager) {
        WidgetGroup page = new WidgetGroup(0, 0, WIDTH, height);
        page.addWidget(new LabelWidget(8, 6, () -> bayTitle(rack, slot, bayNumber).getString()));
        page.addWidget(new Face(8, 18, 66, 22, rack, slot));
        pageButtons(page, rack, slot, 82, 22, pager);
        for (int i = 0; i < RackModuleType.CELL_SLOTS; i++) {
            // every bay's cell slots exist in the screen at once: a shift-click only goes into the slots of the bay whose page
            // is open (the client tells the server the page, see Gate), never into another bay's (hidden) slots
            page.addWidget(new SlotWidget(rack.cells, slot * RackModuleType.CELL_SLOTS + i, 8 + (i % 5) * 18,
                    46 + (i / 5) * 18, true, true) {

                @Override
                public boolean canMergeSlot(ItemStack stack) {
                    return pager.current == bayNumber && super.canMergeSlot(stack);
                }
            }.setBackgroundTexture(GuiTextures.SLOT));
        }
        page.addWidget(new LabelWidget(104, 48, () -> Component.translatable("af9.datacenter.ui.cells").getString()));
        page.addWidget(new LabelWidget(104, 58, () -> Component.translatable(rack.meOnline() ? "af9.datacenter.ui.me_online" :
                "af9.datacenter.ui.me_offline").getString()));
        loadLabels(page, rack, slot, 86);
        page.addWidget(new LabelWidget(8, 116, () -> {
            if (rack.isRunning(slot)) {
                return rack.meMounted(slot) ? Component.translatable("af9.datacenter.ui.storage_mounted").getString() :
                        Component.translatable("af9.datacenter.ui.storage_not_mounted").getString();
            }
            return Component.translatable("af9.datacenter.ui.storage_offline").getString();
        }).setTextColor(0xFFB26A00));
        return page;
    }

    private static String fmt(int n) {
        return NumberFormat.getIntegerInstance(Locale.US).format(n);
    }

    /**
     * Which page is showing: the rack's (-1) or a module's (its row). A module has the standard page, a Storage Bay its own with
     * the cell slots; the player's inventory shows on the rack's page and on a Storage Bay's. Runs on the client; the server's
     * copy only matters for the slots.
     */
    private static final class Pager {

        WidgetGroup main, inventory;
        final WidgetGroup[] pages, storagePages;
        private final java.util.function.IntFunction<RackModuleType> modules;
        int current = -1;

        Pager(int rows, java.util.function.IntFunction<RackModuleType> modules) {
            pages = new WidgetGroup[rows];
            storagePages = new WidgetGroup[rows];
            this.modules = modules;
        }

        void show(int page) {
            current = page;
            refresh();
        }

        /** Also after a bay's module changed while the screen is open (the Gate calls it every tick). */
        void refresh() {
            boolean storage = current >= 0 && current < pages.length && modules.apply(current) == RackModuleType.STORAGE;
            if (main != null) main.setVisible(current < 0);
            if (inventory != null) inventory.setVisible(current < 0 || storage);
            for (int i = 0; i < pages.length; i++) {
                boolean here = i == current;
                boolean isStorage = here && modules.apply(i) == RackModuleType.STORAGE;
                if (pages[i] != null) pages[i].setVisible(here && !isStorage);
                if (storagePages[i] != null) storagePages[i].setVisible(isStorage);
            }
        }
    }

    /** Re-runs the page switch every tick, so a module that is taken out or put in while a page is open changes the page. */
    private static final class Gate extends Widget {

        private final Pager pager;

        /** Client: the page last told to the server. */
        private int sent = -2;

        Gate(Pager pager) {
            super(0, 0, 1, 1);
            this.pager = pager;
        }

        @Override
        public void updateScreen() {
            super.updateScreen();
            pager.refresh();
            // the server builds the same screen but does not know which page the client has open: it needs it to route shift-clicks
            if (isRemote() && pager.current != sent) {
                sent = pager.current;
                int page = sent;
                writeClientAction(1, buf -> buf.writeVarInt(page + 1));
            }
        }

        @Override
        public void handleClientAction(int id, FriendlyByteBuf buf) {
            if (id == 1) {
                int page = buf.readVarInt() - 1;
                if (page >= -1 && page < pager.pages.length) pager.current = page;
            } else {
                super.handleClientAction(id, buf);
            }
        }
    }

    // ---- widgets ---------------------------------------------------------------------------------------------

    /** A vertical gauge. */
    private static final class Bar extends Widget {

        private final Supplier<Float> fraction;
        private final int color;
        private final Supplier<List<Component>> tip;

        Bar(int x, int y, int w, int h, Supplier<Float> fraction, int color, Supplier<List<Component>> tip) {
            super(x, y, w, h);
            this.fraction = fraction;
            this.color = color;
            this.tip = tip;
        }

        @Override
        public List<Component> getTooltipTexts() {
            return new ArrayList<>(tip.get());
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int x = getPositionX(), y = getPositionY(), w = getSizeWidth(), h = getSizeHeight();
            DrawerHelper.drawSolidRect(graphics, x, y, w, h, 0xFF1B1D20);
            float f = Math.max(0F, Math.min(1F, fraction.get()));
            int fill = Math.round((h - 2) * f);
            if (fill > 0) DrawerHelper.drawSolidRect(graphics, x + 1, y + h - 1 - fill, w - 2, fill, color);
            DrawerHelper.drawBorder(graphics, x, y, w, h, 0xFF55595F, 1);
        }
    }

    /** What sits in a bay: the module's face, or a dark empty bay; dimmed when switched off, red when the rack overheated. */
    private static final class Face extends Widget {

        private final ServerRackMachine rack;
        private final int slot;

        Face(int x, int y, int w, int h, ServerRackMachine rack, int slot) {
            super(x, y, w, h);
            this.rack = rack;
            this.slot = slot;
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            int x = getPositionX(), y = getPositionY(), w = getSizeWidth(), h = getSizeHeight();
            DrawerHelper.drawSolidRect(graphics, x, y, w, h, 0xFF14161A);
            RackModuleType type = rack.moduleAt(slot);
            if (type != null) {
                graphics.blit(moduleTexture(type), x, y, w, h, 0F, 0F, 96, 32, 96, 32);
                if (!rack.isEnabled(slot)) DrawerHelper.drawSolidRect(graphics, x, y, w, h, 0xA0000000);
                else if (!rack.hasPower()) DrawerHelper.drawSolidRect(graphics, x, y, w, h, 0x70000000);
                else if (rack.isOverheated()) DrawerHelper.drawSolidRect(graphics, x, y, w, h, 0x70C62828);
            }
            DrawerHelper.drawBorder(graphics, x, y, w, h, 0xFF55595F, 1);
            // the module under the cursor: a thin, nearly transparent grey outline
            if (type != null && isMouseOverElement(mouseX, mouseY)) {
                DrawerHelper.drawBorder(graphics, x - 1, y - 1, w + 2, h + 2, HOVER, 1);
            }
        }
    }

    /** A flat button that shows only while its bay holds a module; runs {@code client} here and {@code server} on the server. */
    private static final class Button extends Widget {

        private static final int ACTION = 1;
        private final BooleanSupplier shown;
        private final Supplier<String> label;
        private final IntSupplier fill;
        private final Runnable client, server;

        Button(int x, int y, int w, int h, BooleanSupplier shown, Supplier<String> label, IntSupplier fill,
               Runnable client, Runnable server, Component tooltip) {
            super(x, y, w, h);
            this.shown = shown;
            this.label = label;
            this.fill = fill;
            this.client = client;
            this.server = server;
            setHoverTooltips(tooltip);
        }

        @Override
        public List<Component> getTooltipTexts() {
            return shown.getAsBoolean() ? super.getTooltipTexts() : List.of();
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public void drawInBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
            if (!shown.getAsBoolean()) return;
            int x = getPositionX(), y = getPositionY(), w = getSizeWidth(), h = getSizeHeight();
            DrawerHelper.drawSolidRect(graphics, x, y, w, h, fill.getAsInt());
            DrawerHelper.drawBorder(graphics, x, y, w, h, isMouseOverElement(mouseX, mouseY) ? 0xFFFFFFFF : 0xFF2B2E33, 1);
            var font = Minecraft.getInstance().font;
            String text = label.get();
            graphics.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, 0xFFFFFFFF, false);
        }

        @Override
        @OnlyIn(Dist.CLIENT)
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!shown.getAsBoolean() || !isMouseOverElement(mouseX, mouseY)) return false;
            playButtonClickSound();
            if (client != null) client.run();
            if (server != null) writeClientAction(ACTION, buffer -> {});
            return true;
        }

        @Override
        public void handleClientAction(int id, FriendlyByteBuf buffer) {
            if (id == ACTION) {
                if (server != null) server.run();
            } else {
                super.handleClientAction(id, buffer);
            }
        }
    }
}
