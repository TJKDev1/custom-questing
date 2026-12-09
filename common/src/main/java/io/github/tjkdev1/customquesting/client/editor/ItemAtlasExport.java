package io.github.tjkdev1.customquesting.client.editor;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import io.github.tjkdev1.customquesting.client.render.ItemIconSheet;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

// Renders every item's default stack into editor-data/item-atlas-<n>.png and writes item-atlas.json. It draws for at
// most BUDGET_NANOS per client tick, so the game keeps running, and writes the images off the render thread.
public final class ItemAtlasExport {
    static final int ICON_SIZE = 32;
    // 64 by 64 icons make a 2048 by 2048 image: 16 MB while it's in memory, and within every GPU's texture size limit.
    static final int COLUMNS = 64;
    static final int ROWS = 64;
    static final int ICONS_PER_IMAGE = COLUMNS * ROWS;
    // Half a frame at 60 frames per second.
    private static final long BUDGET_NANOS = 8_000_000;
    private static final int PLACEHOLDER_MAGENTA = 0xFFFF00FF;
    private static final int PLACEHOLDER_BLACK = 0xFF000000;
    private static final Logger LOGGER = LogUtils.getLogger();

    private static @Nullable ItemAtlasExport running;

    private final Minecraft minecraft;
    private final Path folder;
    private final List<ResourceLocation> ids;
    private final List<ItemStack> stacks;
    private final Consumer<Component> feedback;
    private final Consumer<Component> error;
    private final long start = System.nanoTime();
    private final List<CompletableFuture<Void>> writes = new ArrayList<>();
    private final List<Failure> failures = new ArrayList<>();
    private final ItemAtlasProgress progress;
    private @Nullable ItemIconSheet sheet;

    private ItemAtlasExport(Minecraft minecraft, Path folder, Consumer<Component> feedback, Consumer<Component> error) {
        this.minecraft = minecraft;
        this.folder = folder;
        this.feedback = feedback;
        this.error = error;
        ids = new ArrayList<>();
        stacks = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = item.getDefaultInstance();
            if (!stack.isEmpty()) {
                ids.add(BuiltInRegistries.ITEM.getKey(item));
                stacks.add(stack);
            }
        }
        progress = new ItemAtlasProgress(stacks.size());
    }

    public static boolean isRunning() {
        return running != null;
    }

    // Returns how many icons it will render.
    public static int start(Minecraft minecraft, Path folder, Consumer<Component> feedback, Consumer<Component> error) {
        if (running != null) {
            throw new IllegalStateException("An item atlas export is already running");
        }
        var export = new ItemAtlasExport(minecraft, folder, feedback, error);
        running = export;
        return export.stacks.size();
    }

    // Not @HotPath: with no export running it reads one field. It does more only while an export the player started
    // is rendering, and that work is the export's, limited to BUDGET_NANOS per tick.
    public static void tick() {
        ItemAtlasExport export = running;
        if (export == null || export.progress.isDone()) {
            return;
        }
        try {
            export.step();
        } catch (RuntimeException e) {
            running = null;
            if (export.sheet != null) {
                export.sheet.close();
            }
            throw e;
        }
    }

    private void step() {
        int imageStart = progress.imageStart();
        List<ItemStack> page = stacks.subList(imageStart, imageStart + progress.imageSize());
        if (sheet == null) {
            sheet = new ItemIconSheet(minecraft, COLUMNS, Math.ceilDiv(page.size(), COLUMNS), ICON_SIZE);
        }
        int drawn = sheet.draw(page, progress.nextCell(), System.nanoTime() + BUDGET_NANOS, (e, cell) -> {
            failures.add(new Failure(ids.get(imageStart + cell), e));
            progress.fail(cell);
        });
        if (progress.advance(drawn)) {
            NativeImage image = sheet.download();
            sheet.close();
            sheet = null;
            int[] placeholders = progress.takePlaceholders();
            Path file = folder.resolve(imageName(imageStart / ICONS_PER_IMAGE));
            writes.add(CompletableFuture.runAsync(() -> writeImage(image, placeholders, file), Util.ioPool()));
        }
        if (progress.isDone()) {
            finish();
        }
    }

    // Logs and files are written on the IO pool, off the tick. The export stays running until they're written, so a
    // second export can't write the same files meanwhile.
    private void finish() {
        ItemAtlas atlas = atlas(ids);
        List<Failure> failed = List.copyOf(failures);
        CompletableFuture<Void> unused = CompletableFuture.allOf(writes.toArray(new CompletableFuture<?>[0]))
                .thenRunAsync(
                        () -> {
                            failed.forEach(failure -> LOGGER.warn(
                                    "Item {} threw while rendering its icon; the atlas has a placeholder",
                                    failure.id(),
                                    failure.exception()));
                            writeIndex(folder, atlas);
                        },
                        Util.ioPool())
                .whenCompleteAsync(
                        (ignored, thrown) -> {
                            running = null;
                            if (thrown != null) {
                                error.accept(writeFailedMessage(folder, thrown));
                            } else {
                                feedback.accept(writtenMessage(atlas, failed.size(), System.nanoTime() - start));
                            }
                        },
                        minecraft);
    }

    static void writeIndex(Path folder, ItemAtlas atlas) {
        try {
            Files.writeString(folder.resolve("item-atlas.json"), EditorExportCommand.json(ItemAtlas.CODEC, atlas));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static Component writtenMessage(ItemAtlas atlas, int failures, long nanos) {
        String seconds = String.format(Locale.ROOT, "%.1f", nanos / 1e9);
        int icons = atlas.items().size();
        int images = atlas.images().size();
        return failures == 0
                ? Component.translatable("customquesting.command.editor.exported_icons", icons, images, seconds)
                : Component.translatable(
                        "customquesting.command.editor.exported_icons_failed", icons, images, seconds, failures);
    }

    // CompletableFuture wraps what a stage threw in a CompletionException.
    static Component writeFailedMessage(Path folder, Throwable thrown) {
        Throwable cause = thrown.getCause() != null ? thrown.getCause() : thrown;
        return Component.translatable(
                "customquesting.command.editor.write_failed", folder.toString(), cause.toString());
    }

    static ItemAtlas atlas(List<ResourceLocation> ids) {
        var items = new LinkedHashMap<ResourceLocation, ItemAtlas.Icon>();
        for (int i = 0; i < ids.size(); i++) {
            items.put(ids.get(i), icon(i));
        }
        List<String> images = new ArrayList<>();
        for (int i = 0; i < Math.ceilDiv(ids.size(), ICONS_PER_IMAGE); i++) {
            images.add(imageName(i));
        }
        return new ItemAtlas(ICON_SIZE, images, items);
    }

    private static ItemAtlas.Icon icon(int index) {
        int cell = index % ICONS_PER_IMAGE;
        return new ItemAtlas.Icon(index / ICONS_PER_IMAGE, cell % COLUMNS * ICON_SIZE, cell / COLUMNS * ICON_SIZE);
    }

    private record Failure(ResourceLocation id, RuntimeException exception) {}

    private static String imageName(int image) {
        return "item-atlas-" + image + ".png";
    }

    // Placeholders are cells within this image.
    static void writeImage(NativeImage image, int[] placeholders, Path file) {
        try (image) {
            unpremultiply(image);
            for (int cell : placeholders) {
                ItemAtlas.Icon icon = icon(cell);
                drawPlaceholder(image, icon.x(), icon.y());
            }
            image.writeToFile(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Translucent items blend with SRC_ALPHA, ONE_MINUS_SRC_ALPHA over the transparent target, which leaves color
    // multiplied by alpha. PNG stores it unmultiplied.
    private static void unpremultiply(NativeImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getPixelRGBA(x, y);
                int alpha = pixel >>> 24;
                if (alpha != 0 && alpha != 255) {
                    image.setPixelRGBA(
                            x,
                            y,
                            alpha << 24
                                    | unpremultiply(pixel >>> 16 & 0xFF, alpha) << 16
                                    | unpremultiply(pixel >>> 8 & 0xFF, alpha) << 8
                                    | unpremultiply(pixel & 0xFF, alpha));
                }
            }
        }
    }

    private static int unpremultiply(int channel, int alpha) {
        return Math.min(255, (channel * 255 + alpha / 2) / alpha);
    }

    // The missing texture's magenta and black checks.
    private static void drawPlaceholder(NativeImage image, int x, int y) {
        int half = ICON_SIZE / 2;
        image.fillRect(x, y, ICON_SIZE, ICON_SIZE, PLACEHOLDER_BLACK);
        image.fillRect(x, y, half, half, PLACEHOLDER_MAGENTA);
        image.fillRect(x + half, y + half, half, half, PLACEHOLDER_MAGENTA);
    }
}
