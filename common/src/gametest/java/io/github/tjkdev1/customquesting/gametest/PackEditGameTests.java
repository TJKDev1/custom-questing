package io.github.tjkdev1.customquesting.gametest;

import io.github.tjkdev1.customquesting.network.FileEdit;
import io.github.tjkdev1.customquesting.network.FileEditResult;
import io.github.tjkdev1.customquesting.network.FileEditResult.Outcome;
import io.github.tjkdev1.customquesting.pack.PackEditor;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.StringJoiner;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.util.profiling.InactiveProfiler;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure and config folder.
// Each test has its own loader and editor, and its own namespace in the pack folder, so they run in the shared batch.
// A batch of their own would change the order of the batches, and QuestReloadGameTests depends on it.
public final class PackEditGameTests {
    private static final String BATCH = "customquesting";
    private static final String CHAPTER = "{\"format\":1,\"title\":\"Edits\"}";

    private PackEditGameTests() {}

    public static List<TestFunction> create(String emptyStructure, Path configDirectory) {
        return List.of(
                test(
                        emptyStructure,
                        "acceptededitiswrittenloggedandreloaded",
                        helper -> acceptedEditIsWrittenLoggedAndReloaded(helper, configDirectory)),
                test(
                        emptyStructure,
                        "editwithoutpermissionisrejected",
                        helper -> editWithoutPermissionIsRejected(helper, configDirectory)),
                test(
                        emptyStructure,
                        "editsoverratelimitarerejected",
                        helper -> editsOverRateLimitAreRejected(helper, configDirectory)),
                test(
                        emptyStructure,
                        "toolargeeditisrejected",
                        helper -> tooLargeEditIsRejected(helper, configDirectory)),
                test(
                        emptyStructure,
                        "editoutsidequestfilesisrejected",
                        helper -> editOutsideQuestFilesIsRejected(helper, configDirectory)),
                test(
                        emptyStructure,
                        "invalideditisrejectedwithitsdecodeerror",
                        helper -> invalidEditIsRejectedWithItsDecodeError(helper, configDirectory)),
                test(
                        emptyStructure,
                        "staleeditisrejectedwiththecurrentfile",
                        helper -> staleEditIsRejectedWithTheCurrentFile(helper, configDirectory)));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH, "packedit." + name, emptyStructure, 1200, 0L, true, body);
    }

    private static void acceptedEditIsWrittenLoggedAndReloaded(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_accepted", true);
        ResourceLocation chapter = edits.file("chapter/edits.json");
        ResourceLocation quest = edits.file("quest/edits/first.json");
        edits.thenAfterLoad(() -> {
                    edits.send(new FileEdit(chapter, "", CHAPTER));
                    edits.send(new FileEdit(quest, "", "{ \"title\" : \"First\" }"));
                })
                .thenWaitUntil(() -> edits.awaitResults(2))
                .thenExecute(() -> {
                    edits.assertOutcome(0, Outcome.ACCEPTED);
                    edits.assertOutcome(1, Outcome.ACCEPTED);
                    helper.assertValueEqual(
                            edits.read("quest/edits/first.json"), "{\n  \"title\": \"First\"\n}\n", "the written file");
                    helper.assertTrue(
                            edits.loader
                                            .index()
                                            .indexOf(ResourceLocation.fromNamespaceAndPath(
                                                    edits.namespace, "edits/first"))
                                    >= 0,
                            "Expected the quest-only reload to load the new quest");
                    String log = read(PackEditor.log(helper.getLevel().getServer()));
                    String line = edits.player.getGameProfile().getName() + " " + edits.player.getUUID() + " " + quest;
                    helper.assertTrue(log.contains(line + "\n"), "Expected the edit log to have " + line);
                    String base =
                            PackEditor.hash(edits.read("chapter/edits.json").getBytes(StandardCharsets.UTF_8));
                    edits.send(new FileEdit(chapter, base, "{\"format\":1,\"title\":\"Renamed\"}"));
                })
                .thenWaitUntil(() -> edits.awaitResults(3))
                .thenExecute(() -> {
                    edits.assertOutcome(2, Outcome.ACCEPTED);
                    helper.assertValueEqual(
                            edits.read("chapter/edits.json"),
                            "{\n  \"format\": 1,\n  \"title\": \"Renamed\"\n}\n",
                            "the rewritten chapter");
                    edits.close();
                })
                .thenSucceed();
    }

    private static void editWithoutPermissionIsRejected(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_permission", false);
        ResourceLocation chapter = edits.file("chapter/edits.json");
        edits.thenAfterLoad(() -> {
                    edits.send(new FileEdit(chapter, "", CHAPTER));
                    edits.assertOutcome(0, Outcome.NO_PERMISSION);
                    helper.assertFalse(Files.exists(edits.path("chapter/edits.json")), "the chapter was written");
                    edits.close();
                })
                .thenSucceed();
    }

    private static void editsOverRateLimitAreRejected(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_rate", true);
        ResourceLocation other = edits.file("recipe/iron.json");
        edits.thenAfterLoad(() -> {
                    for (int edit = 0; edit <= PackEditor.MAX_EDITS; edit++) {
                        edits.send(new FileEdit(other, "", "{}"));
                    }
                    edits.assertOutcome(PackEditor.MAX_EDITS - 1, Outcome.NOT_A_QUEST_FILE);
                    edits.assertOutcome(PackEditor.MAX_EDITS, Outcome.RATE_LIMITED);
                    edits.close();
                })
                .thenSucceed();
    }

    private static void tooLargeEditIsRejected(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_size", true);
        ResourceLocation quest = edits.file("quest/edits/long.json");
        // About 60,000 bytes as sent. Canonical form puts each dependency on its own indented line, about 90,000 bytes.
        StringJoiner dependencies = new StringJoiner(",", "{\"title\":\"Long\",\"dependencies\":[", "]}");
        for (int dependency = 0; dependency < 6000; dependency++) {
            dependencies.add("\"e:d" + dependency + "\"");
        }
        String content = dependencies.toString();
        edits.thenAfterLoad(() -> {
                    helper.assertTrue(
                            content.length() < FileEdit.MAX_BYTES, "Expected the sent content to be under the limit");
                    edits.send(new FileEdit(quest, "", content));
                    edits.assertOutcome(0, Outcome.TOO_LARGE);
                    edits.close();
                })
                .thenSucceed();
    }

    private static void editOutsideQuestFilesIsRejected(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_path", true);
        ResourceLocation escaping = edits.file("quest/../../../../../escaped.json");
        edits.thenAfterLoad(() -> {
                    edits.send(new FileEdit(escaping, "", CHAPTER));
                    edits.assertOutcome(0, Outcome.NOT_A_QUEST_FILE);
                    edits.close();
                })
                .thenSucceed();
    }

    private static void invalidEditIsRejectedWithItsDecodeError(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_invalid", true);
        ResourceLocation quest = edits.file("quest/edits/untitled.json");
        edits.thenAfterLoad(() -> {
                    edits.send(new FileEdit(quest, "", "{}"));
                    edits.assertOutcome(0, Outcome.INVALID);
                    Component message = edits.results.getFirst().message();
                    if (!(message.getContents() instanceof TranslatableContents outer)
                            || !(outer.getArgs()[1] instanceof Component reason)
                            || !(reason.getContents() instanceof TranslatableContents inner)) {
                        throw new GameTestAssertException("Expected a translated decode error, got " + message);
                    }
                    helper.assertValueEqual(inner.getKey(), "customquesting.error.missing_field", "the decode error");
                    helper.assertFalse(Files.exists(edits.path("quest/edits/untitled.json")), "the quest was written");
                    edits.close();
                })
                .thenSucceed();
    }

    private static void staleEditIsRejectedWithTheCurrentFile(GameTestHelper helper, Path configDirectory) {
        Edits edits = new Edits(helper, configDirectory, "edittest_stale", true);
        String current = "{\"format\":1,\"title\":\"Changed on disk\"}";
        edits.write("chapter/edits.json", current);
        ResourceLocation chapter = edits.file("chapter/edits.json");
        String base = PackEditor.hash(CHAPTER.getBytes(StandardCharsets.UTF_8));
        edits.thenAfterLoad(() -> edits.send(new FileEdit(chapter, base, CHAPTER)))
                .thenWaitUntil(() -> edits.awaitResults(1))
                .thenExecute(() -> {
                    edits.assertOutcome(0, Outcome.STALE);
                    helper.assertValueEqual(edits.results.getFirst().current(), current, "the current file");
                    helper.assertValueEqual(edits.read("chapter/edits.json"), current, "the file on disk");
                    edits.close();
                })
                .thenSucceed();
    }

    // A loader, an editor whose replies are kept, and a player who joined, with or without the edit permission.
    // Steps of a GameTest sequence run one after another on the server thread.
    private static final class Edits {
        private final GameTestHelper helper;
        private final String namespace;
        private final Path folder;
        private final QuestLoader loader;
        private final PackEditor editor;
        private final ServerPlayer player;
        private final List<FileEditResult> results = new ArrayList<>();
        private CompletableFuture<Void> load = CompletableFuture.completedFuture(null);

        private Edits(GameTestHelper helper, Path configDirectory, String namespace, boolean permitted) {
            this.helper = helper;
            this.namespace = namespace;
            MinecraftServer server = helper.getLevel().getServer();
            loader = new QuestLoader(configDirectory, new TypeRegistry<>(), new TypeRegistry<>());
            folder = loader.folder().resolve("data").resolve(namespace);
            deleteTree(folder);
            editor = new PackEditor(loader, (to, result) -> results.add(result));
            player = TestPlayers.join(server);
            if (permitted) {
                server.getPlayerList()
                        .getOps()
                        .add(new ServerOpListEntry(player.getGameProfile(), Commands.LEVEL_GAMEMASTERS, false));
            }
        }

        // The quest-only reload looks files up in the packs of the loader's last data pack load. Every edit here
        // creates its files after that load, so the reload finds them without the server's resources reloading.
        private GameTestSequence thenAfterLoad(Runnable step) {
            MinecraftServer server = helper.getLevel().getServer();
            load = loader.listener(server.registryAccess())
                    .reload(
                            CompletableFuture::completedFuture,
                            server.getResourceManager(),
                            InactiveProfiler.INSTANCE,
                            InactiveProfiler.INSTANCE,
                            Util.backgroundExecutor(),
                            server);
            return helper.startSequence()
                    .thenWaitUntil(() -> {
                        if (!load.isDone()) {
                            throw new GameTestAssertException("Waiting for the load");
                        }
                        load.join();
                    })
                    .thenExecute(step);
        }

        private void send(FileEdit edit) {
            editor.edit(edit, player);
        }

        private void awaitResults(int count) {
            if (results.size() < count) {
                throw new GameTestAssertException("Waiting for " + count + " edit results");
            }
        }

        private void assertOutcome(int index, Outcome outcome) {
            helper.assertValueEqual(results.get(index).outcome(), outcome, "the outcome of edit " + index);
        }

        private ResourceLocation file(String path) {
            return ResourceLocation.fromNamespaceAndPath(namespace, "customquesting/" + path);
        }

        private Path path(String path) {
            return folder.resolve("customquesting").resolve(path);
        }

        private void write(String path, String content) {
            Path file = path(path);
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private String read(String path) {
            return PackEditGameTests.read(path(path));
        }

        private void close() {
            MinecraftServer server = helper.getLevel().getServer();
            server.getPlayerList().getOps().remove(player.getGameProfile());
            TestPlayers.leave(player);
            deleteTree(folder);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deleteTree(Path folder) {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
