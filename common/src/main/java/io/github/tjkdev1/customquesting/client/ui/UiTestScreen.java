package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.CanvasScreen;
import io.github.tjkdev1.customquesting.client.render.GlyphAdvances;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import io.github.tjkdev1.customquesting.client.theme.ThemeLoader;
import net.minecraft.Util;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// The toolkit spike's test screen, opened by a key that exists only in development runs. See issue #9.
public final class UiTestScreen extends CanvasScreen {
    private static final int ROW_COUNT = 10_000;
    private static final int ROW_HEIGHT = 12;
    private static final int MARGIN = 8;
    private static final int HEADER_HEIGHT = 24;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int MUTED_TEXT_COLOR = 0xFF9098A0;
    private static final int STRIPE_COLOR = 0x20FFFFFF;
    private static final ResourceLocation FRAME_SPRITE =
            ResourceLocation.withDefaultNamespace("advancements/task_frame_obtained");
    private static final ResourceLocation BOX_SPRITE =
            ResourceLocation.withDefaultNamespace("advancements/box_obtained");
    private static final int FRAME_SIZE = 26;
    private static final int ITEM_INSET = 5;
    private static final int ITEM_SIZE = 16;
    private static final int BOX_WIDTH = 96;
    private static final int BOX_BORDER = 3;
    private static final int RAY_COUNT = 24;
    private static final int RAY_LENGTH = 36;
    private static final float CLICK_VOLUME = 0.25F;

    private final String[] rowLabels = new String[ROW_COUNT];
    private final ScrollList list = new ScrollList(
            ROW_HEIGHT,
            this::renderRow,
            this::rowClicked,
            () -> UiSound.play(
                    ThemeLoader.INSTANCE.find(ThemeLoader.DEFAULT).sounds().click(), CLICK_VOLUME));
    private final TextArea textArea;
    private final DrawTimer drawTimer = new DrawTimer(System.nanoTime());
    private final ItemStack item = new ItemStack(Items.DIAMOND);
    private final float[] rayX = new float[RAY_COUNT];
    private final float[] rayY = new float[RAY_COUNT];
    private int demoLeft;
    private int fanX;
    private int fanY;
    private String titleText = "";
    private String drawTimeLabel = "";

    public UiTestScreen(GlyphAdvances widths, TextClipboard clipboard, ResourceLocation font) {
        super(Component.translatable("customquesting.screen.ui_test.title"), font);
        for (int row = 0; row < ROW_COUNT; row++) {
            rowLabels[row] = Integer.toString(row + 1);
        }
        list.setRowCount(ROW_COUNT);
        textArea = new TextArea(widths, clipboard);
        textArea.setText(I18n.get("customquesting.screen.ui_test.sample_text"));
    }

    @Override
    protected void init() {
        titleText = title.getString();
        list.setBounds(MARGIN, HEADER_HEIGHT, width / 2 - MARGIN / 2, height - MARGIN);
        demoLeft = width / 2 + MARGIN / 2;
        fanX = demoLeft + RAY_LENGTH;
        fanY = HEADER_HEIGHT + FRAME_SIZE * 2 + MARGIN + RAY_LENGTH;
        for (int ray = 0; ray < RAY_COUNT; ray++) {
            double angle = 2 * Math.PI * ray / RAY_COUNT;
            rayX[ray] = fanX + (float) (RAY_LENGTH * Math.cos(angle));
            rayY[ray] = fanY + (float) (RAY_LENGTH * Math.sin(angle));
        }
        textArea.setBounds(demoLeft, fanY + RAY_LENGTH + MARGIN, width - MARGIN, height - MARGIN);
    }

    @Override
    protected void render(QuestCanvas canvas, int mouseX, int mouseY) {
        long start = System.nanoTime();
        list.render(canvas);
        textArea.render(canvas, Util.getMillis());
        long end = System.nanoTime();
        canvas.text(titleText, MARGIN, MARGIN, TEXT_COLOR);
        canvas.text(drawTimeLabel, demoLeft, MARGIN, MUTED_TEXT_COLOR);
        renderDemo(canvas, mouseX, mouseY);
        // Rebuilt once a second, not every frame, so the label's own cost stays out of the measurement.
        if (drawTimer.record(end - start, end)) {
            drawTimeLabel = I18n.get("customquesting.screen.ui_test.draw_time", drawTimer.averageMicros());
        }
    }

    // One of each QuestCanvas operation, to check by eye at every GUI scale.
    private void renderDemo(QuestCanvas canvas, int mouseX, int mouseY) {
        canvas.sprite(FRAME_SPRITE, demoLeft, HEADER_HEIGHT, FRAME_SIZE, FRAME_SIZE, 0xFFFFFFFF);
        int itemX = demoLeft + ITEM_INSET;
        int itemY = HEADER_HEIGHT + ITEM_INSET;
        canvas.item(item, itemX, itemY);
        canvas.nineSlice(
                BOX_SPRITE, demoLeft + FRAME_SIZE + MARGIN, HEADER_HEIGHT, BOX_WIDTH, FRAME_SIZE * 2, BOX_BORDER);
        for (int ray = 0; ray < RAY_COUNT; ray++) {
            canvas.line(fanX, fanY, rayX[ray], rayY[ray], TEXT_COLOR);
        }
        if (mouseX >= itemX && mouseX < itemX + ITEM_SIZE && mouseY >= itemY && mouseY < itemY + ITEM_SIZE) {
            canvas.itemTooltip(item, mouseX, mouseY);
        }
    }

    private void renderRow(QuestCanvas canvas, int row, int left, int top, int right) {
        if (row % 2 == 1) {
            canvas.fill(left, top, right, top + ROW_HEIGHT, STRIPE_COLOR);
        }
        canvas.text(rowLabels[row], left + 4, top + 2, TEXT_COLOR);
    }

    private void rowClicked(int row) {
        textArea.setFocused(false);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        return textArea.keyPressed(key, modifiers) || super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        return textArea.charTyped(c) || super.charTyped(c, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return list.mouseScrolled(mouseX, mouseY, scrollY)
                || textArea.mouseScrolled(mouseX, mouseY, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (list.mouseClicked(mouseX, mouseY)) {
            textArea.setFocused(false);
            return true;
        }
        return textArea.mouseClicked(mouseX, mouseY, hasShiftDown(), Util.getMillis())
                || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return list.mouseDragged(mouseY)
                || textArea.mouseDragged(mouseX, mouseY)
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean list = this.list.mouseReleased();
        return textArea.mouseReleased() || list || super.mouseReleased(mouseX, mouseY, button);
    }
}
