package io.github.tjkdev1.customquesting.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.network.ChapterManifest;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.progress.ProgressStore;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.quest.DecodeError;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.ItemFilter;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import io.github.tjkdev1.customquesting.reward.ItemReward;
import io.github.tjkdev1.customquesting.reward.RandomReward;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

// Each loader registers these through a @GameTestGenerator method and passes its empty structure, the QuestLoader it
// registered and its config folder. The tests copy format/fixtures/ into the pack folder as data/examplepack/, so each
// runs in a batch of its own.
public final class QuestReloadGameTests {
    private static final String BATCH = "customquesting_questreload_";
    private static final String NAMESPACE = "examplepack";
    private static final String ENCHANTED = "enchantedpack";
    // The task and reward types the canonical pack uses that no mod registers yet, by the list they're in. Each task
    // and reward issue removes its types; when the list is empty, delete it.
    private static final Set<String> UNREGISTERED = Set.of(
            "tasks customquesting:advancement",
            "tasks customquesting:block",
            "tasks customquesting:break",
            "tasks customquesting:breed",
            "tasks customquesting:brew",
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
            "tasks customquesting:xp");

    private QuestReloadGameTests() {}

    // openChannels lets a test player receive the mod's payloads, as a client with the mod would.
    public static List<TestFunction> create(
            String emptyStructure, QuestLoader loader, Path configDirectory, Consumer<ServerPlayer> openChannels) {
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
                        helper -> questReloadChangesOnlyTheEditedQuestsChapter(helper, configDirectory)),
                test(
                        emptyStructure,
                        "reloadsmoveprogresstoarenamedquest",
                        helper -> reloadsMoveProgressToARenamedQuest(helper, loader)),
                test(
                        emptyStructure,
                        "enchanteditemrewardloadsatbothreloads",
                        helper -> enchantedItemRewardLoadsAtBothReloads(helper, loader)),
                test(
                        emptyStructure,
                        "itemfilternamingenchantmentsloads",
                        helper -> itemFilterNamingEnchantmentsLoads(helper, configDirectory)),
                test(
                        emptyStructure,
                        "questreloadsendsamanifestwithonlytheeditedchaptershashchanged",
                        helper -> questReloadSendsAManifestWithOnlyTheEditedChaptersHashChanged(
                                helper, loader, openChannels, QuestReloadGameTests::runReloadCommand)),
                test(
                        emptyStructure,
                        "watchedreloadsendsamanifestwithonlytheeditedchaptershashchanged",
                        helper -> questReloadSendsAManifestWithOnlyTheEditedChaptersHashChanged(
                                helper, loader, openChannels, loader::reloadChanged)));
    }

    private static TestFunction test(String emptyStructure, String name, Consumer<GameTestHelper> body) {
        return new TestFunction(BATCH + name, "questreload." + name, emptyStructure, 400, 0L, true, body);
    }

    // A full reload through the loader each loader registered, with the types registered in the game. Linking reports
    // a skipped dependency for each quest that depends on one skipped for its type.
    private static void canonicalPackHasOnlyUnregisteredTypeErrors(GameTestHelper helper, QuestLoader loader) {
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = copyCanonicalPack(loader.folder());
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        QuestIndex index = loader.index();
        int skipped = 0;
        for (Map.Entry<ResourceLocation, DecodeError> entry : loader.errors().entrySet()) {
            if (!entry.getKey().getNamespace().equals(NAMESPACE)) {
                continue;
            }
            DecodeError error = entry.getValue();
            String list = error.path().split("/", -1)[1];
            if (error.reason() != DecodeError.Reason.UNKNOWN_TYPE
                    || !UNREGISTERED.contains(list + " " + error.value())) {
                throw new GameTestAssertException("Expected no error in " + entry.getKey() + ", but got " + error.path()
                        + " " + error.reason() + " " + error.value());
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
                    throw new GameTestAssertException("Expected no problem in " + index.id(quest) + ", but got "
                            + problem.path() + " " + problem.reason());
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
        helper.succeed();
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
        TestReloads.waitFor(server, load(loader, server));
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
                        NAMESPACE, path.substring("customquesting/quest/".length(), path.length() - ".json".length()));
                error = index.problems(index.indexOf(id)).getFirst();
            } else {
                error = loader.errors().get(file);
                if (error == null) {
                    throw new GameTestAssertException("Expected " + file + " to be skipped");
                }
            }
            // The codecs report a wrong JSON type as invalid_value; see docs/FORMAT.md#bad-data.
            String codecReason = reason.equals("wrong_type") ? "invalid_value" : reason;
            helper.assertValueEqual(error.path(), expected.get("path").getAsString(), file + " path");
            helper.assertValueEqual(error.translationKey(), "customquesting.error." + codecReason, file + " reason");
        });
        helper.assertValueEqual(
                Set.copyOf(loader.errors().keySet()),
                fixtures.keySet().stream()
                        .filter(file -> !file.getPath().endsWith("/unknown_dependency.json"))
                        .collect(Collectors.toSet()),
                "the files with errors");
        deleteTree(pack);
        helper.succeed();
    }

    // Edits one quest, runs the quest-only reload, then checks that a full load of the same files gives the same book.
    private static void questReloadChangesOnlyTheEditedQuestsChapter(GameTestHelper helper, Path configDirectory) {
        MinecraftServer server = helper.getLevel().getServer();
        Types types = placeholderTypes();
        QuestLoader loader = types.loader(configDirectory);
        Path pack = copyCanonicalPack(loader.folder());
        TestReloads.waitFor(server, load(loader, server));
        Path wood = pack.resolve("customquesting/quest/getting_started/wood.json");
        write(wood, read(wood).replace("\"Punch a Tree\"", "\"Punch Two Trees\""));
        helper.assertValueEqual(
                loader.reloadChanged(),
                Set.of(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "getting_started")),
                "the changed chapters");
        helper.assertValueEqual(
                quest(loader, "getting_started/wood").title().toComponent().getString(),
                "Punch Two Trees",
                "the edited title");
        QuestLoader fresh = types.loader(configDirectory);
        TestReloads.waitFor(server, load(fresh, server));
        helper.assertValueEqual(quests(fresh), quests(loader), "the quests after a full load");
        deleteTree(pack);
        helper.succeed();
    }

    // Renames a quest that an online player's team completed, first with /reload and then with a quest-only reload.
    // The store is read directly, because QuestStates.of migrates too. Fabric migrates after /reload in a server task
    // that runs after the reload's future completes, so the first check waits for it. The files go in examplepack and
    // only they're deleted: the server's resource manager lists namespaces once per /reload, and the other tests need
    // examplepack among them.
    private static void reloadsMoveProgressToARenamedQuest(GameTestHelper helper, QuestLoader loader) {
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = loader.folder().resolve("data").resolve(NAMESPACE);
        Path chapter = pack.resolve("customquesting/chapter/start.json");
        Path quests = pack.resolve("customquesting/quest/start");
        write(chapter, "{\"format\": 1, \"title\": \"Start\"}");
        write(quests.resolve("a.json"), "{\"title\": \"A\"}");
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        ServerPlayer player = TestPlayers.join(server);
        QuestStates states = QuestStates.of(server, loader.index());
        UUID team = states.team(player.getUUID());
        states.complete(team, loader.index().indexOf(renamed("a")));
        delete(quests.resolve("a.json"));
        write(quests.resolve("b.json"), "{\"title\": \"A\", \"previous_ids\": [\"" + renamed("a") + "\"]}");
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        ProgressStore.get(server).team(team).isComplete(renamed("b")),
                        "Expected /reload to move the progress to the renamed quest"))
                .thenExecute(() -> {
                    delete(quests.resolve("b.json"));
                    write(quests.resolve("c.json"), "{\"title\": \"A\", \"previous_ids\": [\"" + renamed("b") + "\"]}");
                    loader.reloadChanged(server);
                    helper.assertTrue(
                            ProgressStore.get(server).team(team).isComplete(renamed("c")),
                            "Expected the quest-only reload to move the progress to the renamed quest");
                    TestPlayers.leave(player);
                    delete(chapter);
                    deleteTree(quests);
                    loader.reloadChanged(server);
                })
                .thenSucceed();
    }

    private static ResourceLocation renamed(String quest) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, "start/" + quest);
    }

    // Enchantments are a data pack registry, so the reward decodes only with the registries of the data pack load. The
    // QuestLoader that NeoForge or Fabric runs gets them at a full reload and keeps them for the quest-only reload and
    // for in-game edits.
    private static void enchantedItemRewardLoadsAtBothReloads(GameTestHelper helper, QuestLoader loader) {
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = loader.folder().resolve("data").resolve(ENCHANTED);
        deleteTree(pack);
        Path sword = pack.resolve("customquesting/quest/enchanted/sword.json");
        create(pack.resolve("customquesting/chapter/enchanted.json"), "{\"format\":1,\"title\":\"Enchanted\"}");
        create(sword, enchantedSword(3));
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        helper.assertValueEqual(sharpness(server, loader), 3, "the sharpness level after a full reload");
        write(sword, enchantedSword(4));
        loader.reloadChanged(server);
        helper.assertValueEqual(sharpness(server, loader), 4, "the sharpness level after a quest-only reload");
        ResourceLocation file =
                ResourceLocation.fromNamespaceAndPath(ENCHANTED, "customquesting/quest/enchanted/sword.json");
        String canonical = loader.canonical(file, enchantedSword(5), server.registryAccess())
                .left()
                .orElseThrow(() -> new GameTestAssertException("Expected an in-game edit of " + file + " to decode"));
        helper.assertValueEqual(
                loader.canonical(file, canonical, server.registryAccess()),
                Either.left(canonical),
                "the edit written again");
        helper.assertTrue(canonical.contains("\"minecraft:sharpness\": 5"), "the edit keeps Sharpness V");
        deleteTree(pack);
        loader.reloadChanged(server);
        helper.succeed();
    }

    private static String enchantedSword(int level) {
        return "{\"title\":\"Sword\",\"rewards\":[{\"id\":\"sword\",\"type\":\"customquesting:item\","
                + "\"item\":{\"id\":\"minecraft:iron_sword\",\"components\":{\"minecraft:enchantments\":"
                + "{\"levels\":{\"minecraft:sharpness\":" + level + "}}}}}]}";
    }

    private static int sharpness(MinecraftServer server, QuestLoader loader) {
        ResourceLocation file =
                ResourceLocation.fromNamespaceAndPath(ENCHANTED, "customquesting/quest/enchanted/sword.json");
        DecodeError error = loader.errors().get(file);
        if (error != null) {
            throw new GameTestAssertException("Expected " + file + " to load, but got " + error.path() + " "
                    + error.reason() + " " + error.value());
        }
        QuestIndex index = loader.index();
        Quest quest = index.quest(index.indexOf(ResourceLocation.fromNamespaceAndPath(ENCHANTED, "enchanted/sword")));
        if (!(quest.rewards().getFirst().value() instanceof ItemReward reward)) {
            throw new GameTestAssertException("Expected an item reward in " + file);
        }
        // Null if the patch doesn't set the component, empty if it removes it.
        Optional<? extends ItemEnchantments> enchantments =
                reward.item().components().get(DataComponents.ENCHANTMENTS);
        if (enchantments == null || enchantments.isEmpty()) {
            throw new GameTestAssertException("Expected enchantments on the reward in " + file);
        }
        return enchantments.get().getLevel(enchantment(server, Enchantments.SHARPNESS));
    }

    // No task type the mod registers reads an item filter yet, so this test's loader has a type that is only a filter.
    private static void itemFilterNamingEnchantmentsLoads(GameTestHelper helper, Path configDirectory) {
        MinecraftServer server = helper.getLevel().getServer();
        var types = new Types(new TypeRegistry<>(), new TypeRegistry<>());
        types.tasks()
                .register(new TaskType<>(
                        ResourceLocation.fromNamespaceAndPath(ENCHANTED, "filter"),
                        ItemFilter.CODEC.fieldOf("item"),
                        new TaskShape.Manual<>(),
                        false,
                        List.of()));
        QuestLoader loader = types.loader(configDirectory);
        Path pack = loader.folder().resolve("data").resolve(ENCHANTED);
        deleteTree(pack);
        create(pack.resolve("customquesting/chapter/enchanted.json"), "{\"format\":1,\"title\":\"Enchanted\"}");
        create(
                pack.resolve("customquesting/quest/enchanted/filters.json"),
                "{\"title\":\"Filters\",\"tasks\":["
                        + "{\"id\":\"components\",\"type\":\"enchantedpack:filter\",\"item\":"
                        + "{\"id\":\"minecraft:iron_sword\",\"components\":"
                        + "{\"minecraft:enchantments\":{\"levels\":{\"minecraft:sharpness\":2}}}}},"
                        + "{\"id\":\"predicate\",\"type\":\"enchantedpack:filter\",\"item\":"
                        + "{\"predicate\":{\"predicates\":{\"minecraft:enchantments\":"
                        + "[{\"enchantments\":\"minecraft:sharpness\",\"levels\":{\"min\":2}}]}}}}]}");
        TestReloads.waitFor(server, load(loader, server));
        helper.assertValueEqual(loader.errors(), Map.of(), "the files with errors");
        QuestIndex index = loader.index();
        Quest quest = index.quest(index.indexOf(ResourceLocation.fromNamespaceAndPath(ENCHANTED, "enchanted/filters")));
        ItemStack sharp = new ItemStack(Items.IRON_SWORD);
        sharp.enchant(enchantment(server, Enchantments.SHARPNESS), 2);
        ItemStack blunt = new ItemStack(Items.IRON_SWORD);
        for (Entry<?> task : quest.tasks()) {
            ItemFilter filter = (ItemFilter) task.value();
            helper.assertTrue(filter.test(sharp), task.id() + " matches a sword with Sharpness II");
            helper.assertFalse(filter.test(blunt), task.id() + " matches a sword without enchantments");
        }
        deleteTree(pack);
        helper.succeed();
    }

    // Uses the loader each loader registered, reloaded as an operator or the singleplayer PackWatcher would. The game
    // registers no task types yet and skips every canonical quest, so the test edits a quest without tasks.
    private static void questReloadSendsAManifestWithOnlyTheEditedChaptersHashChanged(
            GameTestHelper helper,
            QuestLoader loader,
            Consumer<ServerPlayer> openChannels,
            Consumer<MinecraftServer> reload) {
        MinecraftServer server = helper.getLevel().getServer();
        Path pack = copyCanonicalPack(loader.folder());
        Path edited = pack.resolve("customquesting/quest/getting_started/sync.json");
        create(edited, "{\"title\": \"Before\"}");
        ServerPlayer player = TestPlayers.join(server);
        openChannels.accept(player);
        TestReloads.waitFor(
                server, server.reloadResources(server.getPackRepository().getSelectedIds()));
        Map<ResourceLocation, Long> before = hashes(lastManifest(player));
        write(edited, "{\"title\": \"After\"}");
        reload.accept(server);
        Map<ResourceLocation, Long> after = hashes(lastManifest(player));
        helper.assertValueEqual(after.keySet(), before.keySet(), "the chapters in the manifest");
        helper.assertValueEqual(
                before.keySet().stream()
                        .filter(chapter -> !Objects.equals(before.get(chapter), after.get(chapter)))
                        .collect(Collectors.toSet()),
                Set.of(ResourceLocation.fromNamespaceAndPath(NAMESPACE, "getting_started")),
                "the chapters whose hash changed");
        TestPlayers.leave(player);
        deleteTree(pack);
        helper.succeed();
    }

    private static Holder<Enchantment> enchantment(MinecraftServer server, ResourceKey<Enchantment> key) {
        return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    private static void runReloadCommand(MinecraftServer server) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "customquesting reload");
    }

    // The last manifest sent to the player since the previous call.
    private static ChapterManifest lastManifest(ServerPlayer player) {
        ChapterManifest last = null;
        for (Object message : TestPlayers.received(player)) {
            if (message instanceof ClientboundCustomPayloadPacket packet
                    && packet.payload() instanceof ChapterManifest manifest) {
                last = manifest;
            }
        }
        if (last == null) {
            throw new GameTestAssertException("Expected a chapter manifest to be sent");
        }
        return last;
    }

    private static Map<ResourceLocation, Long> hashes(ChapterManifest manifest) {
        Map<ResourceLocation, Long> hashes = new HashMap<>();
        manifest.chapters().forEach(chapter -> hashes.put(chapter.id(), chapter.hash()));
        return hashes;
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
            types.tasks()
                    .register(new TaskType<>(
                            typeId(fragment),
                            MapCodec.unit(Unit.INSTANCE),
                            new TaskShape.Manual<>(),
                            false,
                            List.of()));
        }
        // choice and random keep their real types, so the nested rewards decode and the nesting rules apply.
        for (Path fragment : jsonFiles(schema.resolve("reward"))) {
            ResourceLocation id = typeId(fragment);
            if (!id.equals(ChoiceReward.ID) && !id.equals(RandomReward.ID)) {
                types.rewards().register(new RewardType<>(id, MapCodec.unit(Unit.INSTANCE), false, List.of()));
            }
        }
        types.rewards().register(ChoiceReward.ID, ChoiceReward::type);
        types.rewards().register(RandomReward.ID, RandomReward::type);
        return types;
    }

    private static ResourceLocation typeId(Path fragment) {
        String file = fragment.getFileName().toString();
        return ResourceLocation.fromNamespaceAndPath("customquesting", file.substring(0, file.length() - 5));
    }

    // The loader's reload with no other listeners to wait for. The server's data packs reload first: a resource manager
    // lists each pack's namespaces when it opens, so data/examplepack/ is missing from it unless an earlier batch
    // reloaded after copying the pack, and the order of batches changes as tests are added.
    private static CompletableFuture<Void> load(QuestLoader loader, MinecraftServer server) {
        return server.reloadResources(server.getPackRepository().getSelectedIds())
                .thenCompose(unused -> loader.listener(server.registryAccess())
                        .reload(
                                CompletableFuture::completedFuture,
                                server.getResourceManager(),
                                InactiveProfiler.INSTANCE,
                                InactiveProfiler.INSTANCE,
                                Util.backgroundExecutor(),
                                server));
    }

    private static Quest quest(QuestLoader loader, String path) {
        QuestIndex index = loader.index();
        return index.quest(index.indexOf(ResourceLocation.fromNamespaceAndPath(NAMESPACE, path)));
    }

    private static Map<ResourceLocation, Quest> quests(QuestLoader loader) {
        QuestIndex index = loader.index();
        Map<ResourceLocation, Quest> quests = new HashMap<>();
        for (int quest = 0; quest < index.size(); quest++) {
            quests.put(index.id(quest), index.quest(quest));
        }
        return quests;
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

    private static void create(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, json);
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
    // timestamps. A new file keeps the time it was written at.
    private static void write(Path file, String json) {
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                Files.writeString(file, json);
                return;
            }
            FileTime before = Files.getLastModifiedTime(file);
            Files.writeString(file, json);
            Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 1000));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void delete(Path file) {
        try {
            Files.delete(file);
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
