package io.github.tjkdev1.customquesting.client.ui;

import io.github.tjkdev1.customquesting.client.render.CanvasScreen;
import io.github.tjkdev1.customquesting.client.render.QuestCanvas;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

// The toolkit spike's test screen, opened by a key that exists only in development runs. See issue #9.
public final class UiTestScreen extends CanvasScreen {
    private static final int ROW_COUNT = 10_000;
    private static final int ROW_HEIGHT = 12;
    private static final int MARGIN = 8;
    private static final int HEADER_HEIGHT = 24;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int MUTED_TEXT_COLOR = 0xFF9098A0;
    private static final int STRIPE_COLOR = 0x20FFFFFF;

    private final String[] rowLabels = new String[ROW_COUNT];
    private final ScrollList list = new ScrollList(ROW_HEIGHT, this::renderRow);
    private final DrawTimer drawTimer = new DrawTimer(System.nanoTime());
    private String titleText = "";
    private String drawTimeLabel = "";

    public UiTestScreen() {
        super(Component.translatable("customquesting.screen.ui_test.title"));
        for (int row = 0; row < ROW_COUNT; row++) {
            rowLabels[row] = Integer.toString(row + 1);
        }
        list.setRowCount(ROW_COUNT);
    }

    @Override
    protected void init() {
        titleText = title.getString();
        list.setBounds(MARGIN, HEADER_HEIGHT, width / 2 - MARGIN / 2, height - MARGIN);
    }

    @Override
    protected void render(QuestCanvas canvas, int mouseX, int mouseY) {
        long start = System.nanoTime();
        list.render(canvas);
        long end = System.nanoTime();
        canvas.text(titleText, MARGIN, MARGIN, TEXT_COLOR);
        canvas.text(drawTimeLabel, width / 2, MARGIN, MUTED_TEXT_COLOR);
        // Rebuilt once a second, not every frame, so the label's own cost stays out of the measurement.
        if (drawTimer.record(end - start, end)) {
            drawTimeLabel = I18n.get("customquesting.screen.ui_test.draw_time", drawTimer.averageMicros());
        }
    }

    private void renderRow(QuestCanvas canvas, int row, int left, int top, int right) {
        if (row % 2 == 1) {
            canvas.fill(left, top, right, top + ROW_HEIGHT, STRIPE_COLOR);
        }
        canvas.text(rowLabels[row], left + 4, top + 2, TEXT_COLOR);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return list.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return list.mouseClicked(mouseX, mouseY) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return list.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return list.mouseReleased() || super.mouseReleased(mouseX, mouseY, button);
    }
}
