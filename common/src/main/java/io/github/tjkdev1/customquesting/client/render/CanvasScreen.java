package io.github.tjkdev1.customquesting.client.render;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

// A vanilla screen that hands its subclasses a QuestCanvas instead of GuiGraphics.
public abstract class CanvasScreen extends Screen {
    private @Nullable GuiGraphicsCanvas canvas;

    protected CanvasScreen(Component title) {
        super(title);
    }

    @Override
    public final void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // Screen.font is set when the screen opens, after the constructor runs.
        if (canvas == null) {
            canvas = new GuiGraphicsCanvas(font);
        }
        canvas.begin(graphics);
        try {
            render(canvas, mouseX, mouseY);
        } finally {
            canvas.end();
        }
    }

    protected abstract void render(QuestCanvas canvas, int mouseX, int mouseY);
}
