package io.github.tjkdev1.customquesting.client.book;

import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.client.theme.Theme;
import io.github.tjkdev1.customquesting.client.ui.MarkupLayoutCache;
import io.github.tjkdev1.customquesting.client.ui.MarkupSources;
import io.github.tjkdev1.customquesting.client.ui.MarkupView;
import io.github.tjkdev1.customquesting.client.ui.Scrollbar;
import io.github.tjkdev1.customquesting.client.ui.Scroller;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestText;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// The selected quest's details, drawn over the right side of the map so the map stays visible. The header holds the
// icon, title, subtitle and a close button; the description scrolls below it. See docs/DESIGN.md#screen.
final class QuestPanel {
    static final int WIDTH = 180;
    private static final int PADDING = 6;
    private static final int GAP = 4;
    private static final int ICON_SIZE = 16;
    // A line of vanilla's 8-pixel-tall glyphs and a 4-pixel margin.
    private static final int LINE = 12;
    private static final int HEADER_HEIGHT = 2 * LINE;
    private static final int LINES_PER_WHEEL_STEP = 3;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int MUTED_TEXT_COLOR = 0xFF9098A0;

    private final Theme theme;
    private final MarkupSources sources;
    private final MarkupLayoutCache layouts;
    private final MarkupView description;
    private final Runnable close;
    private final Consumer<ResourceLocation> selectQuest;
    private final Scroller scroller = new Scroller();
    private final Scrollbar scrollbar = new Scrollbar(scroller);
    private String closeText = "";
    private int closeWidth;
    private @Nullable ResourceLocation id;
    private @Nullable Quest quest;
    private String title = "";
    private String subtitle = "";
    private String descriptionText = "";
    // One instance while the quest is shown, for hold to ponder. See docs/COMPAT.md#hold-to-ponder.
    private ItemStack icon = ItemStack.EMPTY;
    private int left;
    private int top;
    private int right;
    private int bottom;
    private boolean iconHovered;

    // close runs when the player closes the panel, and selectQuest when they click a link to a quest.
    QuestPanel(
            Theme theme,
            MarkupSources sources,
            MarkupLayoutCache layouts,
            Runnable close,
            Consumer<ResourceLocation> selectQuest) {
        this.theme = theme;
        this.sources = sources;
        this.layouts = layouts;
        this.close = close;
        this.selectQuest = selectQuest;
        description = new MarkupView(sources, TEXT_COLOR);
    }

    void setCloseText(String text) {
        closeText = text;
        closeWidth = width(text);
    }

    void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        int border = theme.panel().border();
        scrollbar.setBounds(right - border - Scrollbar.WIDTH, bodyTop(), bottom - border);
    }

    // Showing the quest already shown keeps the scroll position.
    void show(ResourceLocation shownId, Quest shown) {
        if (shownId.equals(id) && shown.equals(quest)) {
            return;
        }
        id = shownId;
        quest = shown;
        title = shown.title().toComponent().getString();
        QuestText sub = shown.subtitle();
        subtitle = sub == null ? "" : sub.toComponent().getString();
        QuestText text = shown.description();
        descriptionText = text == null ? "" : text.toComponent().getString();
        ResourceLocation item = shown.icon();
        icon = item == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(item));
        scroller.scrollTo(0);
    }

    boolean isInside(double mouseX, double mouseY) {
        return mouseX >= left && mouseX < right && mouseY >= top && mouseY < bottom;
    }

    private int bodyTop() {
        return top + theme.panel().border() + PADDING + HEADER_HEIGHT + GAP;
    }

    private int bodyBottom() {
        return bottom - theme.panel().border() - PADDING;
    }

    private int textLeft() {
        return left + theme.panel().border() + PADDING;
    }

    private int textRight() {
        return right - theme.panel().border() - Scrollbar.WIDTH - GAP;
    }

    private int closeLeft() {
        return right - theme.panel().border() - PADDING - closeWidth;
    }

    private int headerTop() {
        return top + theme.panel().border() + PADDING;
    }

    private int width(String text) {
        float width = 0;
        for (int i = 0; i < text.length(); i = text.offsetByCodePoints(i, 1)) {
            width += sources.advance(text.codePointAt(i), false);
        }
        return Math.round(width);
    }

    void render(QuestCanvas canvas, int mouseX, int mouseY) {
        theme.panel().draw(canvas, left, top, right, bottom);
        int headerTop = headerTop();
        int textLeft = textLeft();
        if (!icon.isEmpty()) {
            canvas.item(icon, textLeft, headerTop);
            textLeft += ICON_SIZE + GAP;
        }
        iconHovered = !icon.isEmpty()
                && mouseX >= textLeft()
                && mouseX < textLeft() + ICON_SIZE
                && mouseY >= headerTop
                && mouseY < headerTop + ICON_SIZE;
        canvas.pushScissor(textLeft, headerTop, closeLeft() - GAP, headerTop + HEADER_HEIGHT);
        canvas.text(title, textLeft, headerTop, TEXT_COLOR);
        if (!subtitle.isEmpty()) {
            canvas.text(subtitle, textLeft, headerTop + LINE, MUTED_TEXT_COLOR);
        }
        canvas.popScissor();
        canvas.text(closeText, closeLeft(), headerTop, MUTED_TEXT_COLOR);

        int bodyTop = bodyTop();
        int bodyBottom = bodyBottom();
        description.show(layouts.layout(descriptionText, textRight() - textLeft()));
        scroller.resize(bodyBottom - bodyTop, description.height());
        boolean overBody = mouseX >= textLeft() && mouseX < textRight() && mouseY >= bodyTop && mouseY < bodyBottom;
        canvas.pushScissor(textLeft(), bodyTop, textRight(), bodyBottom);
        description.render(
                canvas,
                textLeft(),
                bodyTop - scroller.offset(),
                overBody ? mouseX : Integer.MIN_VALUE,
                overBody ? mouseY : Integer.MIN_VALUE);
        canvas.popScissor();
        scrollbar.render(canvas);
        description.renderTooltip(canvas, mouseX, mouseY);
        if (iconHovered) {
            canvas.itemTooltip(icon, mouseX, mouseY);
        }
    }

    // Every click inside the panel is the panel's, so none reaches the map below it.
    boolean mouseClicked(double mouseX, double mouseY) {
        if (!isInside(mouseX, mouseY)) {
            return false;
        }
        int headerTop = headerTop();
        if (mouseX >= closeLeft()
                && mouseX < closeLeft() + closeWidth
                && mouseY >= headerTop
                && mouseY < headerTop + LINE) {
            close.run();
        } else if (!scrollbar.mouseClicked(mouseX, mouseY) && mouseY >= bodyTop() && mouseY < bodyBottom()) {
            description
                    .linkAt(textLeft(), bodyTop() - scroller.offset(), mouseX, mouseY)
                    .ifPresent(selectQuest);
        }
        return true;
    }

    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isInside(mouseX, mouseY)) {
            return false;
        }
        scroller.scrollBy((int) Math.round(-amount * LINES_PER_WHEEL_STEP * LINE));
        return true;
    }

    boolean mouseDragged(double mouseY) {
        return scrollbar.mouseDragged(mouseY);
    }

    boolean mouseReleased() {
        return scrollbar.mouseReleased();
    }
}
