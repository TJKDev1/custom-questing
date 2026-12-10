package io.github.tjkdev1.customquesting.quest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Unit;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.task.TaskShape;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;

// Writes the book of docs/DESIGN.md#scale: 10,000 quests in 200 chapters. The same seed writes the same files.
// Chapters run from 10 to 90 quests, mostly chains with some branches and joins, and an occasional link to an earlier
// chapter.
public final class ScaleFixture {
    public static final String NAMESPACE = "scalepack";
    static final int CHAPTERS = 200;
    public static final int QUESTS = 10_000;

    // No task or reward type is registered yet. These read and write the fields the generated files use, so decoding
    // reads every field; each task and reward issue replaces its stand-in with the real type.
    public static final TypeRegistry<TaskType<?>> TASK_TYPES = new TypeRegistry<>();
    public static final TypeRegistry<RewardType<?>> REWARD_TYPES = new TypeRegistry<>();
    private static final TaskType<Counted> ITEM_TASK =
            new TaskType<>(type("item"), Counted.codec("item"), new TaskShape.Manual<>(), false, List.of());
    private static final TaskType<Counted> KILL_TASK =
            new TaskType<>(type("kill"), Counted.codec("entity"), new TaskShape.Manual<>(), false, List.of());
    private static final TaskType<Unit> CHECKMARK_TASK =
            new TaskType<>(type("checkmark"), MapCodec.unit(Unit.INSTANCE), new TaskShape.Manual<>(), false, List.of());
    private static final RewardType<Counted> ITEM_REWARD =
            new RewardType<>(type("item"), Counted.codec("item"), false, List.of());
    private static final RewardType<Integer> XP_REWARD =
            new RewardType<>(type("xp"), Codec.INT.fieldOf("points"), false, List.of());

    static {
        TASK_TYPES.register(ITEM_TASK);
        TASK_TYPES.register(KILL_TASK);
        TASK_TYPES.register(CHECKMARK_TASK);
        REWARD_TYPES.register(ITEM_REWARD);
        REWARD_TYPES.register(XP_REWARD);
    }

    private static final String[] WORDS = {
        "iron",
        "gold",
        "copper",
        "stone",
        "deep",
        "nether",
        "end",
        "river",
        "forest",
        "farm",
        "mine",
        "forge",
        "tower",
        "bridge",
        "machine",
        "engine",
        "power",
        "storage",
        "crystal",
        "ancient",
        "basic",
        "advanced",
        "first",
        "steam",
        "wind",
        "water",
        "fire",
        "light",
        "dark",
        "spell",
        "rune",
        "seed",
        "crop",
        "animal",
        "trade",
        "village",
        "portal",
        "dragon",
        "the",
        "a",
        "of",
        "with",
        "for",
        "your",
        "build",
        "craft",
        "find",
        "collect",
        "upgrade",
        "explore",
        "automate",
        "smelt",
        "brew",
        "enchant",
        "tame",
        "breed",
        "fish",
        "dig",
        "plant",
        "grow"
    };
    private static final String[] ITEMS = {
        "minecraft:iron_ingot", "minecraft:gold_ingot", "minecraft:diamond", "minecraft:oak_log",
                "minecraft:cobblestone",
        "minecraft:redstone", "minecraft:wheat", "minecraft:bread", "minecraft:iron_pickaxe", "minecraft:furnace",
        "minecraft:blaze_rod", "minecraft:ender_pearl", "minecraft:obsidian", "minecraft:glass", "minecraft:book"
    };
    private static final String[] ENTITIES = {
        "minecraft:zombie",
        "minecraft:skeleton",
        "minecraft:creeper",
        "minecraft:spider",
        "minecraft:blaze",
        "minecraft:enderman",
        "minecraft:wither_skeleton",
        "minecraft:ghast"
    };
    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Random random;
    private final Codec<Quest> questCodec = Quest.codec(TASK_TYPES, REWARD_TYPES, false);

    private ScaleFixture(long seed) {
        random = new Random(seed);
    }

    // Arguments: the pack folder to write into, and the seed.
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        new ScaleFixture(Long.parseLong(args[1])).write(Path.of(args[0]));
    }

    private static ResourceLocation type(String path) {
        return ResourceLocation.fromNamespaceAndPath("customquesting", path);
    }

    static ResourceLocation chapterId(int chapter) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, String.format(Locale.ROOT, "chapter_%03d", chapter));
    }

    private static ResourceLocation questId(int chapter, int quest) {
        return chapterId(chapter).withSuffix(String.format(Locale.ROOT, "/quest_%03d", quest));
    }

    private void write(Path pack) {
        PackMetadataSection metadata = new PackMetadataSection(
                Component.literal("Custom Questing scale fixture"),
                SharedConstants.getCurrentVersion().getPackVersion(PackType.SERVER_DATA),
                Optional.empty());
        JsonObject mcmeta = new JsonObject();
        mcmeta.add(
                "pack",
                PackMetadataSection.CODEC
                        .encodeStart(JsonOps.INSTANCE, metadata)
                        .getOrThrow());
        try {
            Files.writeString(
                    createParent(pack.resolve("pack.mcmeta")), GSON.toJson(mcmeta) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        Path data = pack.resolve("data").resolve(NAMESPACE).resolve("customquesting");
        Book book = new Book(FormatVersion.CURRENT, false, null, Claim.MANUAL, List.of(), true, true, false);
        CanonicalWriter.write(createParent(data.resolve("book/main.json")), "book.json", Book.CODEC, book);

        int[] sizes = chapterSizes();
        for (int chapter = 0; chapter < CHAPTERS; chapter++) {
            String name = chapterId(chapter).getPath();
            CanonicalWriter.write(
                    createParent(data.resolve("chapter/" + name + ".json")),
                    "chapter.json",
                    Chapter.CODEC,
                    chapter(chapter));
            for (int quest = 0; quest < sizes[chapter]; quest++) {
                CanonicalWriter.write(
                        createParent(
                                data.resolve("quest/" + questId(chapter, quest).getPath() + ".json")),
                        "quest.json",
                        questCodec,
                        quest(chapter, quest, sizes));
            }
        }
    }

    // Pairs of chapters share 100 quests, so the book holds exactly QUESTS.
    private int[] chapterSizes() {
        int[] sizes = new int[CHAPTERS];
        int average = QUESTS / CHAPTERS;
        for (int chapter = 0; chapter < CHAPTERS; chapter += 2) {
            int spread = random.nextInt(41);
            sizes[chapter] = average + spread;
            sizes[chapter + 1] = average - spread;
        }
        return sizes;
    }

    private Chapter chapter(int chapter) {
        return new Chapter(
                FormatVersion.CURRENT,
                null,
                chapter,
                new QuestText.Literal(title()),
                ResourceLocation.parse(pick(ITEMS)),
                random.nextInt(2) == 0 ? new QuestText.Literal(paragraph(1 + random.nextInt(2))) : null,
                null,
                List.of());
    }

    private Quest quest(int chapter, int quest, int[] sizes) {
        int roll = random.nextInt(100);
        Visibility visibility = roll < 88
                ? Visibility.VISIBLE
                : roll < 94 ? Visibility.LOCKED : roll < 98 ? Visibility.HIDDEN : Visibility.SECRET;
        return new Quest(
                new QuestText.Literal(title()),
                random.nextInt(100) < 15 ? new QuestText.Literal(capitalize(words(3 + random.nextInt(4)))) : null,
                random.nextInt(100) < 70 ? ResourceLocation.parse(pick(ITEMS)) : null,
                new Quest.Position((quest % 12) * 2, (quest / 12) * 2),
                null,
                random.nextInt(100) < 5 ? 1.5F : 1.0F,
                dependencies(chapter, quest, sizes),
                visibility,
                random.nextInt(100) < 70 ? new QuestText.Literal(description()) : null,
                random.nextInt(100) < 5 ? Quest.TasksRequired.ANY : Quest.TasksRequired.ALL,
                tasks(),
                rewards(),
                random.nextInt(100) < 3,
                null,
                List.of(),
                null);
    }

    // Most quests follow one of the few before them. A chapter's first quest follows the end of the one before.
    private Dependencies dependencies(int chapter, int quest, int[] sizes) {
        List<ResourceLocation> quests = new ArrayList<>();
        if (quest == 0) {
            if (chapter > 0 && random.nextInt(100) < 70) {
                quests.add(questId(chapter - 1, sizes[chapter - 1] - 1));
            }
            return new Dependencies.All(quests);
        }
        int roll = random.nextInt(100);
        if (roll < 5) {
            return new Dependencies.All(quests);
        }
        int wanted = roll < 80 ? 1 : roll < 93 ? 2 : 3;
        int window = Math.min(quest, wanted == 1 ? 6 : 10);
        while (quests.size() < Math.min(wanted, window)) {
            ResourceLocation dependency = questId(chapter, quest - 1 - random.nextInt(window));
            if (!quests.contains(dependency)) {
                quests.add(dependency);
            }
        }
        if (chapter > 0 && random.nextInt(100) < 3) {
            int earlier = random.nextInt(chapter);
            quests.add(questId(earlier, random.nextInt(sizes[earlier])));
        }
        if (quests.size() >= 2 && random.nextInt(100) < 20) {
            return random.nextBoolean()
                    ? new Dependencies.Any(quests)
                    : new Dependencies.CountOf(quests.size() - 1, quests);
        }
        return new Dependencies.All(quests);
    }

    private List<Entry<?>> tasks() {
        int roll = random.nextInt(100);
        int count = roll < 60 ? 1 : roll < 90 ? 2 : 3;
        List<Entry<?>> tasks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String id = "task" + (i + 1);
            int type = random.nextInt(100);
            if (type < 60) {
                tasks.add(new Entry<>(id, ITEM_TASK, counted(ITEMS, 64)));
            } else if (type < 80) {
                tasks.add(new Entry<>(id, KILL_TASK, counted(ENTITIES, 20)));
            } else {
                tasks.add(new Entry<>(id, CHECKMARK_TASK, Unit.INSTANCE));
            }
        }
        return tasks;
    }

    private List<Entry<?>> rewards() {
        int roll = random.nextInt(100);
        int count = roll < 20 ? 0 : roll < 80 ? 1 : 2;
        List<Entry<?>> rewards = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String id = "reward" + (i + 1);
            if (random.nextBoolean()) {
                rewards.add(new Entry<>(id, XP_REWARD, 10 * (1 + random.nextInt(50))));
            } else {
                rewards.add(new Entry<>(id, ITEM_REWARD, counted(ITEMS, 16)));
            }
        }
        return rewards;
    }

    private Counted counted(String[] ids, int maxCount) {
        return new Counted(ResourceLocation.parse(pick(ids)), 1 + random.nextInt(maxCount));
    }

    private String title() {
        return capitalize(words(2 + random.nextInt(3)));
    }

    // Most descriptions are one or two sentences; one in ten is a long guide.
    private String description() {
        return paragraph(random.nextInt(10) == 0 ? 4 + random.nextInt(5) : 1 + random.nextInt(2));
    }

    private String paragraph(int sentences) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < sentences; i++) {
            if (i > 0) {
                text.append(' ');
            }
            text.append(sentence());
        }
        return text.toString();
    }

    private String sentence() {
        return capitalize(words(6 + random.nextInt(9))) + ".";
    }

    private String words(int count) {
        StringBuilder text = new StringBuilder(pick(WORDS));
        for (int i = 1; i < count; i++) {
            text.append(' ').append(pick(WORDS));
        }
        return text.toString();
    }

    private static String capitalize(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private String pick(String[] values) {
        return values[random.nextInt(values.length)];
    }

    private static Path createParent(Path file) {
        try {
            Files.createDirectories(file.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file;
    }

    // A thing by id and how many: an item task's item, a kill task's entity, an item reward's stack.
    record Counted(ResourceLocation id, int count) {
        static MapCodec<Counted> codec(String field) {
            return RecordCodecBuilder.mapCodec(instance -> instance.group(
                            Identified.CODEC.fieldOf(field).forGetter(counted -> new Identified(counted.id)),
                            Codec.INT.optionalFieldOf("count", 1).forGetter(Counted::count))
                    .apply(instance, (identified, count) -> new Counted(identified.id, count)));
        }
    }

    private record Identified(ResourceLocation id) {
        static final Codec<Identified> CODEC = RecordCodecBuilder.create(
                instance -> instance.group(ResourceLocation.CODEC.fieldOf("id").forGetter(Identified::id))
                        .apply(instance, Identified::new));
    }
}
