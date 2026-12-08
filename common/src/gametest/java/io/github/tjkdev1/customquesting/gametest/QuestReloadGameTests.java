package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.profiling.InactiveProfiler;
import org.jspecify.annotations.Nullable;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure, the QuestLoader it
// registered and its config folder. The tests copy format/fixtures/ into the pack folder as data/examplepack/, so each
// runs in a batch of its own.
public final class QuestReloadGameTests {
    private static final String BATCH = "customquesting_questreload_";
    private static final String NAMESPACE = "examplepack";
    // The task and reward types the canonical pack uses that no mod registers yet, by the list they're in. Each task
    // and reward issue removes its types; when the list is empty, delete it.
    private static final Set<String> UNREGISTERED = Set.of(
            "tasks customquesting:advancement",
            "tasks customquesting:block",
            "tasks customquesting:break",
            "tasks customquesting:breed",
            "tasks customquesting:brew",
            "tasks customquesting:checkmark",
            "tasks customquesting:craft",
            "tasks customquesting:criterion",
            "tasks customquesting:enchant",
            "tasks customquesting:energy",
            "tasks customquesting:fish",
            "tasks customquesting:fluid",
            "tasks customquesting:interact",
            "tasks customquesting:item",
            "tasks customquesting:kill",
            "tasks customquesting:location",
            "tasks customquesting:observe",
            "tasks customquesting:stat",
            "tasks customquesting:tame",
            "tasks customquesting:trade",
            "tasks customquesting:use",
            "tasks customquesting:xp",
            "rewards customquesting:advancement",
            "rewards customquesting:choice",
            "rewards customquesting:command",
            "rewards customquesting:effect",
            "rewards customquesting:item",
            "rewards customquesting:loot_table",
            "rewards customquesting:random",
            "rewards customquesting:xp");

    private QuestReloadGameTests() {}

    public static List<TestFunction> create(String emptyStructure, QuestLoader loader, Path configDirectory) {
        return List.of(
                test(
                        emptyStructure,
                        "canonicalpackhasonlyunregisteredtypeerrors",
                        helper -> canonicalPackHasOnlyUnregisteredTypeErrors(helper, loader)),
                test(
                        emptyStructure,
                        "invalidfixturesareskippedattheirpath",
                        helper -> invalidFixturesAreSkippedAtTheirPath(helper, configDirectory)),
                test(
                        emptyStructure,
                        "questreloadchangesonlytheeditedquestschapter",
                        helper -> questReloadChangesOnlyTheEditedQuestsChapter(helper, configDirectory)));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH + name, "questreload." + name, emptyStructure, 400, 0L, true, body);
    }

    // A full reload through the loader each loader registered, with the types registered in the game. Linking reports
    // a skipped dependency for each quest that depends on one skipped for its type.
    private static void canonicalPackHasOnlyUnregisteredTypeErrors(GameTestHelper helper, QuestLoader loader) {
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = copyCanonicalPack(loader.folder());
        CompletableFuture<Void> reload =
                server.reloadResources(server.getPackRepository().getSelectedIds());
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(reload))
                .thenExecute(() -> {
                    QuestIndex index = loader.index();
                    int skipped = 0;
                    for (Map.Entry<ResourceLocation, DecodeError> entry :
                            loader.errors().entrySet()) {
                        if (!entry.getKey().getNamespace().equals(NAMESPACE)) {
                            continue;
                        }
                        DecodeError error = entry.getValue();
                        String list = error.path().split("/", -1)[1];
                        if (error.reason() != DecodeError.Reason.UNKNOWN_TYPE
                                || !UNREGISTERED.contains(list + " " + error.value())) {
                            throw new GameTestAssertException("Expected no error in " + entry.getKey() + ", but got "
                                    + error.path() + " " + error.reason() + " " + error.value());
                        }
                        skipped++;
                    }
                    int linked = 0;
                    for (int quest = 0; quest < index.size(); quest++) {
                        if (!index.id(quest).getNamespace().equals(NAMESPACE)) {
                            continue;
                        }
                        linked++;
                        for (DecodeError problem : index.problems(quest)) {
                            if (problem.reason() != DecodeError.Reason.SKIPPED_DEPENDENCY) {
                                throw new GameTestAssertException("Expected no problem in " + index.id(quest)
                                        + ", but got " + problem.path() + " " + problem.reason());
                            }
                        }
                    }
                    long quests = jsonFiles(fixtures().resolve("canonical/data/examplepack/customquesting/quest"))
                            .size();
                    helper.assertValueEqual(linked + skipped, (int) quests, "the canonical quests linked or skipped");
                    helper.assertValueEqual(
                            index.chaptersOf(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "main"))
                                    .size(),
                            3,
                            "the canonical chapters");
                    deleteTree(pack);
                })
                .thenSucceed();
    }

    // Uses its own loader, with a placeholder for every type that has a schema fragment, as FixtureDecodeTest does,
    // so the loader reaches the error each fixture is about. Each invalid quest goes into a canonical chapter.
    private static void invalidFixturesAreSkippedAtTheirPath(GameTestHelper helper, Path configDirectory) {
        MinecraftServer server = helper.getLevel().getServer();
        QuestLoader loader = placeholderTypes().loader(configDirectory);
        Path pack = copyCanonicalPack(loader.folder());
        Path invalid = fixtures().resolve("invalid");
        Map<ResourceLocation, Path> fixtures = new HashMap<>();
        for (Path fixture : jsonFiles(invalid)) {
            String name = fixture.getFileName().toString();
            if (name.endsWith(".expected.json")) {
                continue;
            }
            String kind = invalid.relativize(fixture).getName(0).toString();
            String path = kind.equals("quest") ? "quest/getting_started/" + name : kind + "/" + name;
            copy(fixture, pack.resolve("customquesting").resolve(path));
            fixtures.put(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "customquesting/" + path), fixture);
        }
        CompletableFuture<Void> load = load(loader, server);
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(load))
                .thenExecute(() -> {
                    QuestIndex index = loader.index();
                    fixtures.forEach((file, fixture) -> {
                        JsonObject expected = JsonParser.parseString(read(fixture.resolveSibling(
                                        fixture.getFileName().toString().replace(".json", ".expected.json"))))
                                .getAsJsonObject();
                        String reason = expected.get("reason").getAsString();
                        DecodeError error;
                        if (reason.equals("unknown_dependency")) {
                            String path = file.getPath();
                            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(
                                    NAMESPACE,
                                    path.substring("customquesting/quest/".length(), path.length() - ".json".length()));
                            error = index.problems(index.indexOf(id)).getFirst();
                        } else {
                            error = loader.errors().get(file);
                            if (error == null) {
                                throw new GameTestAssertException("Expected " + file + " to be skipped");
                            }
                        }
                        // The codecs report a wrong JSON type as invalid_value; see docs/FORMAT.md#bad-data.
                        String codecReason = reason.equals("wrong_type") ? "invalid_value" : reason;
                        helper.assertValueEqual(
                                error.path(), expected.get("path").getAsString(), file + " path");
                        helper.assertValueEqual(
                                error.translationKey(), "customquesting.error." + codecReason, file + " reason");
                    });
                    helper.assertValueEqual(
                            Set.copyOf(loader.errors().keySet()),
                            fixtures.keySet().stream()
                                    .filter(file -> !file.getPath().endsWith("/unknown_dependency.json"))
                                    .collect(Collectors.toSet()),
                            "the files with errors");
                    deleteTree(pack);
                })
                .thenSucceed();
    }

    // Edits one quest, runs the quest-only reload, then checks that a full load of the same files gives the same book.
    private static void questReloadChangesOnlyTheEditedQuestsChapter(GameTestHelper helper, Path configDirectory) {
        MinecraftServer server = helper.getLevel().getServer();
        Types types = placeholderTypes();
        QuestLoader loader = types.loader(configDirectory);
        Path pack = copyCanonicalPack(loader.folder());
        State state = new State(load(loader, server));
        helper.startSequence()
                .thenWaitUntil(() -> waitFor(state.load))
                .thenExecute(() -> {
                    Path wood = pack.resolve("customquesting/quest/getting_started/wood.json");
                    write(wood, read(wood).replace("\"Punch a Tree\"", "\"Punch Two Trees\""));
                    helper.assertValueEqual(
                            loader.reloadChanged(),
                            Set.of(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "getting_started")),
                            "the changed chapters");
                    helper.assertValueEqual(
                            quest(loader, "getting_started/wood")
                                    .title()
                                    .toComponent()
                                    .getString(),
                            "Punch Two Trees",
                            "the edited title");
                    state.afterQuestReload = quests(loader);
                    state.fresh = types.loader(configDirectory);
                    state.load = load(state.fresh, server);
                })
                .thenWaitUntil(() -> waitFor(state.load))
                .thenExecute(() -> {
                    helper.assertValueEqual(
                            quests(state.fresh), state.afterQuestReload, "the quests after a full load");
                    deleteTree(pack);
                })
                .thenSucceed();
    }

    // Steps of a GameTest sequence run one after another on the server thread.
    private static final class State {
        private CompletableFuture<Void> load;
        private Map<ResourceLocation, Quest> afterQuestReload = Map.of();
        private @Nullable QuestLoader fresh;

        private State(CompletableFuture<Void> load) {
            this.load = load;
        }
    }

    private record Types(TypeRegistry<TaskType<?>> tasks, TypeRegistry<RewardType<?>> rewards) {
        QuestLoader loader(Path configDirectory) {
            return new QuestLoader(configDirectory, tasks, rewards);
        }
    }

    private static Types placeholderTypes() {
        var types = new Types(new TypeRegistry<>(), new TypeRegistry<>());
        Path schema = fixtures().resolveSibling("schema");
        for (Path fragment : jsonFiles(schema.resolve("task"))) {
            types.tasks().register(new TaskType<>(typeId(fragment), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        }
        for (Path fragment : jsonFiles(schema.resolve("reward"))) {
            types.rewards()
                    .register(new RewardType<>(typeId(fragment), MapCodec.unit(Unit.INSTANCE), false, List.of()));
        }
        return types;
    }

    private static ResourceLocation typeId(Path fragment) {
        String file = fragment.getFileName().toString();
        return ResourceLocation.fromNamespaceAndPath("customquesting", file.substring(0, file.length() - 5));
    }

    // The loader's reload with no other listeners to wait for.
    private static CompletableFuture<Void> load(QuestLoader loader, MinecraftServer server) {
        return loader.reload(
                CompletableFuture::completedFuture,
                server.getResourceManager(),
                InactiveProfiler.INSTANCE,
                InactiveProfiler.INSTANCE,
                Util.backgroundExecutor(),
                server);
    }

    private static Quest quest(QuestLoader loader, String path) {
        QuestIndex index = loader.index();
        return index.quest(index.indexOf(ResourceLocation.fromNamespaceAndPath(NAMESPACE, path)));
    }

    private static Map<ResourceLocation, Quest> quests(@Nullable QuestLoader loader) {
        if (loader == null) {
            throw new IllegalStateException("The full load starts before this step");
        }
        QuestIndex index = loader.index();
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        for (int quest = 0; quest < index.size(); quest++) {
            quests.put(index.id(quest), index.quest(quest));
        }
        return quests;
    }

    private static void waitFor(CompletableFuture<Void> reload) {
        if (!reload.isDone()) {
            throw new GameTestAssertException("Waiting for the reload");
        }
        reload.join();
    }

    // The GameTest server runs in a folder inside the repository, such as neoforge/build/run/gameTest.
    private static Path fixtures() {
        for (@Nullable Path folder = Path.of("").toAbsolutePath(); folder != null; folder = folder.getParent()) {
            Path fixtures = folder.resolve("format/fixtures");
            if (Files.isDirectory(fixtures)) {
                return fixtures;
            }
        }
        throw new IllegalStateException(
                "No format/fixtures/ above " + Path.of("").toAbsolutePath());
    }

    // Replaces data/examplepack/ in the pack folder with the canonical pack's.
    private static Path copyCanonicalPack(Path folder) {
        Path pack = folder.resolve("data").resolve(NAMESPACE);
        deleteTree(pack);
        Path canonical = fixtures().resolve("canonical/data").resolve(NAMESPACE);
        for (Path file : jsonFiles(canonical)) {
            copy(file, pack.resolve(canonical.relativize(file).toString()));
        }
        return pack;
    }

    private static List<Path> jsonFiles(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> file.toString().endsWith(".json")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void copy(Path from, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Files.copy(from, to);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The new modification time is a second after the old one, so the change shows even on file systems with coarse
    // timestamps.
    private static void write(Path file, String json) {
        try {
            FileTime before = Files.getLastModifiedTime(file);
            Files.writeString(file, json);
            Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 1000));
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
