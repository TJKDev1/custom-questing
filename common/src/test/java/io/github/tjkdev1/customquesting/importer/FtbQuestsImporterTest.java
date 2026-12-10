package io.github.tjkdev1.customquesting.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import io.github.tjkdev1.customquesting.quest.Book;
import io.github.tjkdev1.customquesting.quest.Chapter;
import io.github.tjkdev1.customquesting.quest.Dependencies;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestText;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.quest.Visibility;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FtbQuestsImporterTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final HolderLookup.Provider REGISTRIES =
            HolderLookup.Provider.create(Stream.of(BuiltInRegistries.ITEM.asLookup()));
    private static final Codec<Quest> QUEST = Quest.codec(new TypeRegistry<>(), new TypeRegistry<>(), false);

    @TempDir
    private Path pack;

    private Path data;
    private FtbQuestsImporter.Result result;

    @BeforeEach
    void importFixture() throws URISyntaxException {
        result = FtbQuestsImporter.run(source(), pack, REGISTRIES);
        data = pack.resolve("data/ftbquests/customquesting");
    }

    private static Path source() throws URISyntaxException {
        return Path.of(
                FtbQuestsImporterTest.class.getResource("/ftbquests/quests").toURI());
    }

    private static <A> A read(Path file, Codec<A> codec) {
        try {
            return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(Files.readString(file)))
                    .getOrThrow();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Quest quest(String path) {
        return read(data.resolve("quest/" + path + ".json"), QUEST);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("ftbquests", path);
    }

    @Test
    void chaptersKeepTheirOrderGroupTitleAndIcon() {
        Chapter first = read(data.resolve("chapter/getting_started.json"), Chapter.CODEC);
        Chapter second = read(data.resolve("chapter/mining.json"), Chapter.CODEC);
        Book book = read(data.resolve("book/quests.json"), Book.CODEC);

        assertEquals(new QuestText.Literal("Getting Started"), first.title());
        assertEquals(new QuestText.Literal("Your first steps"), first.description());
        assertEquals(ResourceLocation.withDefaultNamespace("oak_log"), first.icon());
        assertEquals(0, first.order());
        assertNull(first.group());
        assertEquals(new QuestText.Literal("Mining"), second.title());
        assertEquals(1, second.order());
        assertEquals(
                List.of(new Book.ChapterGroup("industry", new QuestText.Literal("Industry"), null)),
                book.chapterGroups());
        assertEquals("industry", second.group());
        assertEquals(id("quests"), first.book());
        assertEquals(id("quests"), second.book());
        assertEquals(2, result.chapters());
        assertEquals(5, result.quests());
    }

    @Test
    void questsKeepPositionShapeSizeAndText() {
        Quest quest = quest("getting_started/punch_a_tree");

        assertEquals(new QuestText.Literal("Punch a Tree"), quest.title());
        assertEquals(new QuestText.Literal("Wood first"), quest.subtitle());
        assertEquals(ResourceLocation.withDefaultNamespace("oak_log"), quest.icon());
        assertEquals(new Quest.Position(0, 0), quest.position());
        assertEquals("rounded_square", quest.shape());
        assertEquals(1.5, quest.size());
        assertEquals(new QuestText.Literal("""
                        Every journey starts with **wood**.

                        Hold *left click* on a log. Don't use 2\\*2 \\<tricks>.

                        <image:ftbquests:textures/logo.png width=50>"""), quest.description());
        assertEquals(
                new Quest.Position(2.1, -0.5),
                quest("getting_started/stone_age").position());
    }

    @Test
    void dependenciesAndVisibilityConvert() {
        assertEquals(Visibility.VISIBLE, quest("getting_started/punch_a_tree").visibility());

        Quest hidden = quest("getting_started/stone_age");
        assertEquals(new Dependencies.All(List.of(id("getting_started/punch_a_tree"))), hidden.dependencies());
        assertEquals(Visibility.HIDDEN, hidden.visibility());

        Quest secret = quest("getting_started/stone_age_2");
        assertEquals(
                new Dependencies.Any(List.of(id("getting_started/punch_a_tree"), id("getting_started/stone_age"))),
                secret.dependencies());
        assertEquals(Visibility.SECRET, secret.visibility());
        assertNull(secret.icon());
        assertNull(secret.shape());

        Quest iron = quest("mining/iron");
        assertEquals(
                new Dependencies.CountOf(
                        1, List.of(id("getting_started/stone_age"), id("getting_started/stone_age_2"))),
                iron.dependencies());
        assertEquals(true, iron.optional());
        assertEquals("diamond", iron.shape());
    }

    @Test
    void legacyInlineTextConverts() {
        Quest diamonds = quest("mining/diamonds");

        assertEquals(new QuestText.Literal("Diamonds"), diamonds.title());
        assertEquals(new QuestText.Literal("Find diamonds."), diamonds.description());
    }

    @Test
    void packWithABookGetsNoSecondBookAndNoGroups(@TempDir Path packWithBook) throws IOException, URISyntaxException {
        Files.createDirectories(packWithBook.resolve("data/examplepack/customquesting/book"));

        FtbQuestsImporter.Result imported = FtbQuestsImporter.run(source(), packWithBook, REGISTRIES);

        Path written = packWithBook.resolve("data/ftbquests/customquesting");
        Chapter mining = read(written.resolve("chapter/mining.json"), Chapter.CODEC);
        assertFalse(Files.exists(written.resolve("book")));
        assertEquals(
                0,
                read(written.resolve("chapter/getting_started.json"), Chapter.CODEC)
                        .order());
        assertEquals(1, mining.order());
        assertNull(mining.book());
        assertNull(mining.group());
        assertTrue(imported.report()
                .contains("chapter_groups.snbt: 1 chapter groups not converted:"
                        + " the pack already has a book, and a pack has only one"));
    }

    @Test
    void namesWindowsReservesGetATrailingUnderscore(@TempDir Path source) throws IOException {
        Files.createDirectories(source.resolve("chapters"));
        Files.writeString(source.resolve("chapters/tools.snbt"), """
                { id: "1000000000000001", quests: [{ id: "1000000000000002", title: "Aux" }] }""");

        FtbQuestsImporter.run(source, pack.resolve("reserved"), REGISTRIES);

        assertTrue(Files.exists(pack.resolve("reserved/data/ftbquests/customquesting/quest/tools/aux_.json")));
    }

    @Test
    void idThatIsntHexStopsTheImportAndNamesTheFile(@TempDir Path source) throws IOException {
        Files.createDirectories(source.resolve("chapters"));
        Files.writeString(source.resolve("chapters/tools.snbt"), """
                { id: "1000000000000001", quests: [{ id: "not hex" }] }""");

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> FtbQuestsImporter.run(source, pack.resolve("broken"), REGISTRIES));

        assertEquals("chapters/tools.snbt: id not hex isn't hex", failure.getMessage());
    }

    @Test
    void dependencyIdThatIsntHexStopsTheImport(@TempDir Path source) throws IOException {
        Files.createDirectories(source.resolve("chapters"));
        Files.writeString(source.resolve("chapters/tools.snbt"), """
                { id: "1000000000000001", quests: [{ id: "1000000000000002", dependencies: ["zz"] }] }""");

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> FtbQuestsImporter.run(source, pack.resolve("broken"), REGISTRIES));

        assertEquals("chapters/tools.snbt: id zz isn't hex", failure.getMessage());
    }

    @Test
    void questIdUsedTwiceStopsTheImport(@TempDir Path source) throws IOException {
        Files.createDirectories(source.resolve("chapters"));
        Files.writeString(source.resolve("chapters/tools.snbt"), """
                { id: "1000000000000001", quests: [{ id: "1000000000000002" }, { id: "1000000000000002" }] }""");

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> FtbQuestsImporter.run(source, pack.resolve("broken"), REGISTRIES));

        assertEquals("chapters/tools.snbt: quest id 1000000000000002 is used twice", failure.getMessage());
    }

    @Test
    void emptyGroupMeansTheDefaultGroup(@TempDir Path source) throws IOException {
        Files.createDirectories(source.resolve("chapters"));
        Files.writeString(source.resolve("chapters/tools.snbt"), """
                { id: "1000000000000001", group: "", quests: [{ id: "1000000000000002", title: "Pick" }] }""");

        FtbQuestsImporter.run(source, pack.resolve("grouped"), REGISTRIES);

        assertTrue(Files.exists(pack.resolve("grouped/data/ftbquests/customquesting/quest/tools/pick.json")));
    }

    @Test
    void reportListsEverythingNotConvertedExactly() {
        assertEquals(
                List.of(
                        "data.snbt: field default_consume_items not converted",
                        "data.snbt: field progression_mode not converted",
                        "lang/de_de.snbt: not converted; only en_us was",
                        "chapter_groups.snbt, group 5A1B2C3D4E5F6071: field disable_toast not converted",
                        "chapters/getting_started.snbt, quest 2000000000000001 (ftbquests:getting_started/punch_a_tree):"
                                + " 1 tasks not converted",
                        "chapters/getting_started.snbt, quest 2000000000000001 (ftbquests:getting_started/punch_a_tree):"
                                + " description: page break became a blank line",
                        "chapters/getting_started.snbt, quest 2000000000000001 (ftbquests:getting_started/punch_a_tree):"
                                + " description: image ftbquests:textures/logo.png kept only its width",
                        "chapters/getting_started.snbt, quest 2000000000000003 (ftbquests:getting_started/stone_age_2):"
                                + " dependency on chapter 1000000000000002 not converted",
                        "chapters/getting_started.snbt, quest 2000000000000003 (ftbquests:getting_started/stone_age_2):"
                                + " field can_repeat not converted",
                        "chapters/getting_started.snbt, quest 2000000000000003 (ftbquests:getting_started/stone_age_2):"
                                + " icon components not converted",
                        "chapters/getting_started.snbt, quest 2000000000000003 (ftbquests:getting_started/stone_age_2):"
                                + " icon ftbquests:custom_icon isn't an item in this game",
                        "chapters/getting_started.snbt, quest 2000000000000003 (ftbquests:getting_started/stone_age_2):"
                                + " shape gear not converted",
                        "chapters/mining.snbt: title: & codes other than &l, &o and &r dropped",
                        "chapters/mining.snbt: 1 images not converted",
                        "chapters/mining.snbt, quest 3000000000000002 (ftbquests:mining/diamonds):"
                                + " title: raw JSON text lost its formatting",
                        "chapters/mining.snbt, quest 3000000000000002 (ftbquests:mining/diamonds):"
                                + " description: & codes other than &l, &o and &r dropped"),
                result.report());
    }
}
