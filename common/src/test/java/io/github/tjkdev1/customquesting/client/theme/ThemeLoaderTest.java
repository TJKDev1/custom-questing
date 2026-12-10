package io.github.tjkdev1.customquesting.client.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JavaOps;
import io.github.tjkdev1.customquesting.quest.QuestState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ThemeLoaderTest {
    private static final String DEFAULT_FILE = "customquesting/customquesting/theme/default.json";
    private static final ResourceLocation DARK = ResourceLocation.fromNamespaceAndPath("examplepack", "dark");

    @TempDir
    Path root;

    // The mod's own resources sit below a resource pack, as in a client.
    private Path mod;
    private Path pack;
    private ThemeLoader loader;

    @BeforeEach
    void createPacks() throws IOException {
        mod = root.resolve("mod");
        pack = root.resolve("pack");
        write(mod, DEFAULT_FILE, ThemeTest.defaultTheme());
        Files.createDirectories(pack);
        loader = new ThemeLoader();
    }

    @Test
    void findBeforeTheFirstReloadIsABug() {
        assertThrows(IllegalStateException.class, () -> loader.find(ThemeLoader.DEFAULT));
    }

    @Test
    void defaultThemeComesFromTheModsFile() {
        load();

        assertEquals(0xFFE8A33D, color(ThemeLoader.DEFAULT, QuestState.AVAILABLE));
    }

    @Test
    void resourcePackOverridesOneValueOfTheDefaultTheme() throws IOException {
        write(pack, DEFAULT_FILE, "{\"states\":{\"available\":{\"color\":\"#3DA3E8\"}}}");
        load();

        Theme.NodeStyle available = loader.find(ThemeLoader.DEFAULT).style(QuestState.AVAILABLE);
        assertEquals(0xFF3DA3E8, available.color());
        assertEquals(ResourceLocation.fromNamespaceAndPath("customquesting", "theme/shape/circle"), available.shape());
        assertEquals(0xFF6B7280, color(ThemeLoader.DEFAULT, QuestState.LOCKED));
    }

    @Test
    void otherThemeTakesMissingValuesFromTheDefaultTheme() throws IOException {
        write(pack, DEFAULT_FILE, "{\"states\":{\"locked\":{\"color\":\"#111111\"}}}");
        write(
                pack,
                "examplepack/customquesting/theme/dark.json",
                "{\"states\":{\"complete\":{\"color\":\"#222222\"}}}");
        load();

        assertEquals(0xFF222222, color(DARK, QuestState.COMPLETE));
        assertEquals(0xFF111111, color(DARK, QuestState.LOCKED));
        assertEquals(0xFFE8A33D, color(DARK, QuestState.AVAILABLE));
    }

    @Test
    void themeNamesItsOwnSoundAndKeepsTheOthers() throws IOException {
        write(
                pack,
                "examplepack/customquesting/theme/dark.json",
                "{\"sounds\":{\"quest_completed\":\"examplepack:chime\"}}");
        load();

        Theme.Sounds sounds = loader.find(DARK).sounds();
        assertEquals(ResourceLocation.fromNamespaceAndPath("examplepack", "chime"), sounds.questCompleted());
        assertEquals(ResourceLocation.withDefaultNamespace("ui.button.click"), sounds.click());
    }

    @Test
    void unknownThemeIsTheDefaultTheme() {
        load();

        assertSame(loader.find(ThemeLoader.DEFAULT), loader.find(DARK));
    }

    @Test
    void brokenOverrideIsSkippedAndTheCopyBelowStays() throws IOException {
        write(pack, DEFAULT_FILE, "{\"states\":{\"available\":{\"color\":\"blue\"}}}");
        load();

        assertEquals(0xFFE8A33D, color(ThemeLoader.DEFAULT, QuestState.AVAILABLE));
    }

    @Test
    void themeThatIsNotJsonFallsBackToTheDefaultTheme() throws IOException {
        write(pack, "examplepack/customquesting/theme/dark.json", "{\"states\":");
        load();

        assertSame(loader.find(ThemeLoader.DEFAULT), loader.find(DARK));
    }

    @Test
    void themeThatIsNotAnObjectFallsBackToTheDefaultTheme() throws IOException {
        write(pack, "examplepack/customquesting/theme/dark.json", "[]");
        load();

        assertSame(loader.find(ThemeLoader.DEFAULT), loader.find(DARK));
    }

    @Test
    void packThatFiltersOutTheDefaultThemeGetsTheCopyInTheModsJar() throws IOException {
        Files.writeString(
                pack.resolve("pack.mcmeta"),
                "{\"filter\":{\"block\":[{\"namespace\":\"customquesting\",\"path\":\"customquesting/theme/default.json\"}]}}");
        write(pack, DEFAULT_FILE, "{\"states\":{\"locked\":{\"color\":\"#111111\"}}}");
        write(
                pack,
                "examplepack/customquesting/theme/dark.json",
                "{\"states\":{\"complete\":{\"color\":\"#222222\"}}}");
        load();

        assertEquals(0xFF111111, color(ThemeLoader.DEFAULT, QuestState.LOCKED));
        assertEquals(0xFFE8A33D, color(ThemeLoader.DEFAULT, QuestState.AVAILABLE));
        assertEquals(0xFF222222, color(DARK, QuestState.COMPLETE));
        assertEquals(0xFF111111, color(DARK, QuestState.LOCKED));
    }

    @Test
    void defaultThemeUsesTheDefaultFont() {
        load();

        assertEquals(Style.DEFAULT_FONT, loader.find(ThemeLoader.DEFAULT).font());
    }

    @Test
    void themeUsesAFontThatAPackShips() throws IOException {
        write(pack, "examplepack/font/serif.json", "{\"providers\":[]}");
        write(pack, "examplepack/customquesting/theme/dark.json", "{\"font\":\"examplepack:serif\"}");
        load();

        assertEquals(
                ResourceLocation.fromNamespaceAndPath("examplepack", "serif"),
                loader.find(DARK).font());
    }

    @Test
    void fontThatNoPackShipsFallsBackToTheDefaultFont() throws IOException {
        write(pack, "examplepack/customquesting/theme/dark.json", "{\"font\":\"examplepack:serif\"}");
        load();

        assertEquals(Style.DEFAULT_FONT, loader.find(DARK).font());
        assertEquals(0xFFE8A33D, color(DARK, QuestState.AVAILABLE));
    }

    @Test
    void overlayMergesObjectsAndReplacesOtherValues() {
        assertEquals(
                Map.of("a", Map.of("b", 1, "c", 3), "d", List.of(3), "e", 5),
                ThemeLoader.overlay(
                                json(Map.of("a", Map.of("b", 1, "c", 2), "d", List.of(1, 2), "e", Map.of("f", 4))),
                                json(Map.of("a", Map.of("c", 3), "d", List.of(3), "e", 5)))
                        .getValue());
    }

    private static Dynamic<Object> json(Object value) {
        return new Dynamic<>(JavaOps.INSTANCE, value);
    }

    private int color(ResourceLocation theme, QuestState state) {
        return loader.find(theme).style(state).color();
    }

    private void load() {
        try (CloseableResourceManager resources = new MultiPackResourceManager(
                PackType.CLIENT_RESOURCES, List.of(pack("mod", mod), pack("pack", pack)))) {
            loader.apply(loader.prepare(resources, InactiveProfiler.INSTANCE), resources, InactiveProfiler.INSTANCE);
        }
    }

    private static PathPackResources pack(String id, Path directory) {
        return new PathPackResources(
                new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty()), directory);
    }

    private static void write(Path pack, String path, String content) throws IOException {
        Path file = pack.resolve("assets").resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
