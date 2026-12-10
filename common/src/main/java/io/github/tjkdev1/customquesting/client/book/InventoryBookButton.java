package io.github.tjkdev1.customquesting.client.book;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.client.sync.SyncedBook;
import io.github.tjkdev1.customquesting.quest.Book;
import java.util.Optional;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

// Sits right of the recipe book button in the survival inventory. Opening the recipe book moves the inventory
// without running init again, so the button works out its x from the recipe book on every call.
public final class InventoryBookButton extends ImageButton {
    private static final WidgetSprites SPRITES = new WidgetSprites(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "book/inventory_button"),
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "book/inventory_button_highlighted"));
    // InventoryScreen's imageWidth. Its recipe book button is 20 by 18 at x 104 and y height / 2 - 22.
    private static final int INVENTORY_WIDTH = 176;
    private static final int LEFT = 126;
    private static final int WIDTH = 20;
    private static final int HEIGHT = 18;

    private final InventoryScreen screen;

    private InventoryBookButton(InventoryScreen screen) {
        super(
                0,
                screen.height / 2 - 22,
                WIDTH,
                HEIGHT,
                SPRITES,
                button -> QuestBookScreen.open(Book::inventoryButton),
                Component.translatable("customquesting.screen.book.open"));
        this.screen = screen;
        setTooltip(Tooltip.create(getMessage()));
    }

    // Empty unless the screen is the survival inventory and the book file allows the button.
    public static Optional<InventoryBookButton> of(Screen screen) {
        return QuestBookScreen.allows(SyncedBook.current().orElse(null), Book::inventoryButton)
                        && screen instanceof InventoryScreen inventory
                ? Optional.of(new InventoryBookButton(inventory))
                : Optional.empty();
    }

    @Override
    public int getX() {
        return screen.getRecipeBookComponent().updateScreenPosition(screen.width, INVENTORY_WIDTH) + LEFT;
    }
}
