package io.github.tjkdev1.customquesting.client.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.tjkdev1.customquesting.client.render.RecordingCanvas;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

class UiTestScreenTest {
    private static final int TEXT = 0xFFE0E0E0;
    private static final int STRIPE = 0x20FFFFFF;
    private static final int THUMB = 0xA0FFFFFF;

    // The screen shows a diamond, and items exist only once the registries are bootstrapped.
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final UiTestScreen screen = new UiTestScreen(codePoint -> 6, new MemoryClipboard(), Style.DEFAULT_FONT);

    UiTestScreenTest() {
        screen.width = 427;
        screen.height = 240;
        screen.init();
    }

    // The list is 208 pixels tall: 18 rows of 12 pixels, 9 of them striped. Around them are the panel, the scissor
    // push and pop, and the scrollbar track and thumb. The unfocused text area draws its panel, scissor and the two
    // lines its sample text wraps to, here the untranslated key. Then come the screen's two header lines, and the
    // demo's sprite, item, nine-slice and 24 lines.
    @Test
    void tenThousandRowListDrawsOnlyVisibleRows() {
        RecordingCanvas canvas = render();

        assertEquals(66, canvas.calls().size());
        List<RecordingCanvas.Text> texts = canvas.texts();
        assertEquals(20, texts.size());
        assertEquals(new RecordingCanvas.Text("1", 12, 26, TEXT), texts.get(0));
        assertEquals(
                new RecordingCanvas.Fill(8, 36, 205, 48, STRIPE), canvas.calls().get(3));
        assertEquals(new RecordingCanvas.Text("18", 12, 230, TEXT), texts.get(17));
    }

    @Test
    void wheelOverTheListScrollsIt() {
        assertTrue(screen.mouseScrolled(20, 100, 0, -1));

        RecordingCanvas canvas = render();
        assertEquals(
                new RecordingCanvas.Fill(8, 24, 205, 36, STRIPE), canvas.calls().get(2));
        assertEquals(new RecordingCanvas.Text("4", 12, 26, TEXT), canvas.texts().get(0));
    }

    @Test
    void textAreaDrawsBelowTheDemo() {
        RecordingCanvas canvas = render();

        assertEquals(
                new RecordingCanvas.Fill(217, 164, 419, 232, 0xC0101418),
                canvas.calls().get(32));
        assertEquals(
                new RecordingCanvas.PlainText("customquesting.screen.ui_test.s", 221, 168, TEXT),
                canvas.plainTexts().get(0));
    }

    @Test
    void wheelOverTheTextAreaIsHandledByIt() {
        assertTrue(screen.mouseScrolled(300, 200, 0, -1));
    }

    @Test
    void inputOutsideBothWidgetsIsNotHandled() {
        assertFalse(screen.mouseScrolled(4, 100, 0, -1));
        assertFalse(screen.mouseDragged(4, 100, 0, 0, 10));
        assertFalse(screen.mouseReleased(4, 100, 0));
        assertFalse(screen.charTyped('a', 0));
    }

    @Test
    void keysAreNotHandledWhileTheTextAreaIsUnfocused() {
        assertFalse(screen.keyPressed(InputConstants.KEY_A, 0, 0));
        assertFalse(screen.keyPressed(InputConstants.KEY_RIGHT, 0, 0));
    }

    @Test
    void scrollbarFollowsPressAndDragUntilRelease() {
        assertTrue(screen.mouseClicked(207, 128, 0));
        assertEquals(new RecordingCanvas.Fill(205, 124, 209, 132, THUMB), thumb());

        assertTrue(screen.mouseDragged(207, 228, 0, 0, 100));
        assertEquals(new RecordingCanvas.Fill(205, 224, 209, 232, THUMB), thumb());

        assertTrue(screen.mouseReleased(207, 228, 0));
        assertFalse(screen.mouseDragged(207, 28, 0, 0, -200));
        assertEquals(new RecordingCanvas.Fill(205, 224, 209, 232, THUMB), thumb());
    }

    @Test
    void demoDrawsEachCanvasOperation() {
        List<RecordingCanvas.Call> calls = render().calls();

        RecordingCanvas.Item item = (RecordingCanvas.Item) calls.get(40);
        assertEquals(
                new RecordingCanvas.Sprite(
                        ResourceLocation.withDefaultNamespace("advancements/task_frame_obtained"),
                        217,
                        24,
                        26,
                        26,
                        0xFFFFFFFF),
                calls.get(39));
        assertEquals(new RecordingCanvas.Item(item.stack(), 222, 29), item);
        assertEquals(
                new RecordingCanvas.NineSlice(
                        ResourceLocation.withDefaultNamespace("advancements/box_obtained"), 251, 24, 96, 52, 3),
                calls.get(41));
        assertEquals(new RecordingCanvas.Line(253, 120, 289, 120, TEXT), calls.get(42));
        assertEquals(new RecordingCanvas.Line(253, 120, 253, 156, TEXT), calls.get(42 + 6));
        assertEquals(new RecordingCanvas.Line(253, 120, 217, 120, TEXT), calls.get(42 + 12));
    }

    @Test
    void hoveringTheItemDrawsItsTooltipWithTheSameStack() {
        RecordingCanvas first = render(224, 40);
        RecordingCanvas second = render(224, 40);

        RecordingCanvas.ItemTooltip tooltip = (RecordingCanvas.ItemTooltip) last(first);
        assertEquals(224, tooltip.mouseX());
        assertEquals(40, tooltip.mouseY());
        assertSame(((RecordingCanvas.Item) first.calls().get(40)).stack(), tooltip.stack());
        assertSame(tooltip.stack(), ((RecordingCanvas.ItemTooltip) last(second)).stack());
    }

    @Test
    void itemTooltipShowsFromTheItemsTopLeftPixel() {
        assertInstanceOf(RecordingCanvas.ItemTooltip.class, last(render(222, 29)));
    }

    @Test
    void itemTooltipStaysHiddenOffTheItem() {
        assertInstanceOf(RecordingCanvas.Line.class, last(render(238, 40)));
        assertInstanceOf(RecordingCanvas.Line.class, last(render(224, 45)));
    }

    // The list draws its scrollbar track and then the thumb right after leaving its scissor area.
    private RecordingCanvas.Call thumb() {
        List<RecordingCanvas.Call> calls = render().calls();
        return calls.get(calls.indexOf(new RecordingCanvas.PopScissor()) + 2);
    }

    private static RecordingCanvas.Call last(RecordingCanvas canvas) {
        return canvas.calls().get(canvas.calls().size() - 1);
    }

    private RecordingCanvas render() {
        return render(0, 0);
    }

    private RecordingCanvas render(int mouseX, int mouseY) {
        RecordingCanvas canvas = new RecordingCanvas();
        screen.render(canvas, mouseX, mouseY);
        return canvas;
    }
}
