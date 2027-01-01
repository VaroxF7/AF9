package com.ashfall.core.machine.console;

import com.ashfall.core.ui.Widget;
import com.ashfall.core.ui.WidgetGroup;

/**
 * A console page with the player inventory below it and a panel on each side of the inventory: the process left, the system
 * right, both drawn from the page's console. Used by the lithography machines, the Particle Accelerator, the Void Miners
 * and the Space Elevator.
 */
public class SidePanelsPage extends WidgetGroup {

    /** Makes a side panel: the process (system false) or the system panel, at the given bounds. */
    @FunctionalInterface
    public interface PanelFactory<C> {

        Widget create(C console, boolean system, int x, int y, int width, int height);
    }

    private static final int INVENTORY_WIDTH = 162, INVENTORY_HEIGHT = 76, GAP = 4;

    public final int inventoryX, inventoryY;

    /**
     * @param page        the page, with one console of the type in it, which the panels read
     * @param consoleType the console's class
     */
    public <C extends ConsoleWidget> SidePanelsPage(Widget page, Class<C> consoleType, PanelFactory<C> panels) {
        super(0, 0, page.getSize().width, page.getSize().height + GAP + INVENTORY_HEIGHT);
        int width = page.getSize().width;
        inventoryX = (width - INVENTORY_WIDTH) / 2;
        inventoryY = page.getSize().height + GAP;
        addWidget(page);
        C console = consoleType.isInstance(page) ? consoleType.cast(page) :
                ((WidgetGroup) page).getWidgetsByType(consoleType).getFirst();
        int right = inventoryX + INVENTORY_WIDTH + GAP;
        // drawn before the page, so what the page opens covers them
        addWidget(0, panels.create(console, false, 0, inventoryY, inventoryX - GAP, INVENTORY_HEIGHT));
        addWidget(1, panels.create(console, true, right, inventoryY, width - right, INVENTORY_HEIGHT));
    }
}
