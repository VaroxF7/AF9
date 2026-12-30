package com.ashfall.quests.client;

import com.ashfall.quests.model.QuestDefinition;
import com.ashfall.quests.model.QuestIcon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Minecraft 26.4.1 {@link Toast} notification rendered with {@link GuiGraphicsExtractor}
 * when a quest is completed.
 */
public final class QuestToast implements Toast {

    private static final long DISPLAY_DURATION_MS = 4500L;

    private final String title;
    private final ItemStack iconStack;
    private Toast.Visibility wantedVisibility = Toast.Visibility.SHOW;

    public QuestToast(QuestDefinition quest) {
        this.title = AshfallQuestsClientState.resolveText(quest.displayTitle());
        this.iconStack = resolveIconStack(quest.effectiveIcon());
    }

    @Override
    public Toast.Visibility getWantedVisibility() {
        return wantedVisibility;
    }

    @Override
    public void update(ToastManager manager, long timeSinceLastVisible) {
        double mult = manager.getNotificationDisplayTimeMultiplier();
        this.wantedVisibility = timeSinceLastVisible >= (long) (DISPLAY_DURATION_MS * mult)
                ? Toast.Visibility.HIDE
                : Toast.Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, Font font, long timeSinceLastVisible) {
        int w = width();
        int h = height();
        // Sleek Ashfall dark obsidian card with amber/gold accent bar
        gui.fill(0, 0, w, h, 0xEE181A20);
        gui.outline(0, 0, w, h, 0xFFD99B26);
        gui.fill(0, 0, 3, h, 0xFFF5B731);

        gui.fakeItem(iconStack, 8, (h - 16) / 2);
        gui.text(font, "Quest Completed!", 30, 6, 0xFFF5B731, false);
        String clipped = font.plainSubstrByWidth(title, w - 36);
        gui.text(font, clipped, 30, 18, 0xFFF0F2F5, false);
    }

    public static ItemStack resolveIconStack(QuestIcon icon) {
        if (icon instanceof QuestIcon.ItemIcon ii) {
            Identifier id = Identifier.tryParse(ii.itemId());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                return new ItemStack(BuiltInRegistries.ITEM.getValue(id));
            }
        }
        return new ItemStack(Items.BOOK);
    }
}
