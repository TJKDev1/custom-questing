package io.github.tjkdev1.customquesting.progress;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.progress.TeamProgress.QuestTasks;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

// Every team's progress, saved with the overworld as data/customquesting_progress.dat.
//
// The file lists each quest id and key once, in the ids table, and teams refer to them by index in int arrays. The
// main thread encodes the save, and for 500 teams that each completed 10,000 quests, writing one string per entry took
// about three times as long as indexes and made a file twice the size. The file uses lists, not maps keyed by id,
// because DFU's map codec decodes into an array map, which takes quadratic time.
public final class ProgressStore extends SavedData {
    public static final String NAME = "customquesting_progress";
    static final int FORMAT = 1;

    private static final MapCodec<Integer> FORMAT_CODEC =
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("format");
    private static final Codec<IntList> INDEXES =
            Codec.INT_STREAM.xmap(stream -> IntArrayList.wrap(stream.toArray()), IntList::intStream);
    private static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    FORMAT_CODEC.forGetter(Data::format),
                    ResourceLocation.CODEC
                            .listOf()
                            .optionalFieldOf("ids", List.of())
                            .forGetter(Data::ids),
                    TeamData.CODEC.listOf().optionalFieldOf("teams", List.of()).forGetter(Data::teams))
            .apply(instance, Data::new));

    private final Object2ObjectOpenHashMap<UUID, TeamProgress> teams = new Object2ObjectOpenHashMap<>();

    ProgressStore() {}

    public static ProgressStore get(MinecraftServer server) {
        Path file = DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT))
                .resolve("data")
                .resolve(NAME + ".dat");
        // Vanilla's DataFixTypes would run Minecraft's data fixers on our tag. Both loaders accept null and skip
        // them: NeoForge patches DimensionDataStorage, and Fabric API's PersistentStateManagerMixin does the same.
        return server.overworld()
                .getDataStorage()
                .computeIfAbsent(new Factory<>(() -> create(file), (tag, registries) -> load(tag), null), NAME);
    }

    // DimensionDataStorage calls this when the file is missing, and also when reading it failed, after logging why.
    // Starting empty in the second case would save over the players' progress, so it throws instead, every time the
    // store is asked for, until someone fixes or replaces the file.
    static ProgressStore create(Path file) {
        if (Files.exists(file)) {
            throw new IllegalStateException("Couldn't read quest progress from " + file
                    + "; the reason is logged above. Fix the file or replace it with " + file.getFileName()
                    + ".bak. Until then, progress isn't loaded or saved, so the file stays as it is.");
        }
        return new ProgressStore();
    }

    static ProgressStore load(CompoundTag tag) {
        int format = FORMAT_CODEC
                .codec()
                .parse(NbtOps.INSTANCE, tag)
                .getOrThrow(message -> new IllegalStateException("Quest progress has no valid format: " + message));
        if (format > FORMAT) {
            throw new IllegalStateException("Quest progress was saved in format " + format
                    + " by a newer version of Custom Questing. This version reads format " + FORMAT
                    + " and won't load it, so the newer progress isn't lost.");
        }
        Data data = CODEC.parse(NbtOps.INSTANCE, tag)
                .getOrThrow(message -> new IllegalStateException("Couldn't read quest progress: " + message));
        return fromData(data);
    }

    public TeamProgress team(UUID team) {
        TeamProgress progress = teams.get(team);
        if (progress == null) {
            progress = new TeamProgress(this);
            teams.put(team, progress);
        }
        return progress;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, toData()).getOrThrow();
    }

    private Data toData() {
        Table<ResourceLocation> ids = new Table<>();
        List<TeamData> teamData = new ArrayList<>(teams.size());
        for (Map.Entry<UUID, TeamProgress> team : teams.entrySet()) {
            IntList completed = new IntArrayList(team.getValue().completed.size());
            for (ResourceLocation quest : team.getValue().completed) {
                completed.add(ids.indexOf(quest));
            }
            List<TaskData> tasks = new ArrayList<>();
            for (Map.Entry<ResourceLocation, QuestTasks> quest :
                    team.getValue().tasks.entrySet()) {
                int questIndex = ids.indexOf(quest.getKey());
                for (Object2LongMap.Entry<String> task : quest.getValue().counts.object2LongEntrySet()) {
                    IntList keys = new IntArrayList();
                    ObjectOpenHashSet<ResourceLocation> seen =
                            quest.getValue().seenKeys.get(task.getKey());
                    if (seen != null) {
                        for (ResourceLocation key : seen) {
                            keys.add(ids.indexOf(key));
                        }
                    }
                    tasks.add(new TaskData(questIndex, task.getKey(), task.getLongValue(), keys));
                }
            }
            teamData.add(new TeamData(team.getKey(), completed, tasks));
        }
        return new Data(FORMAT, ids.values, teamData);
    }

    // Every team gets its ids from the table, so a quest's id takes memory once, not once per team.
    private static ProgressStore fromData(Data data) {
        List<ResourceLocation> ids = data.ids();
        ProgressStore store = new ProgressStore();
        for (TeamData teamData : data.teams()) {
            TeamProgress team = store.team(teamData.id());
            for (int i = 0; i < teamData.completed().size(); i++) {
                team.completed.add(ids.get(teamData.completed().getInt(i)));
            }
            for (TaskData task : teamData.tasks()) {
                QuestTasks questTasks = team.questTasks(ids.get(task.quest()));
                questTasks.counts.put(task.task(), task.count());
                if (!task.keys().isEmpty()) {
                    ObjectOpenHashSet<ResourceLocation> seen =
                            new ObjectOpenHashSet<>(task.keys().size());
                    for (int i = 0; i < task.keys().size(); i++) {
                        seen.add(ids.get(task.keys().getInt(i)));
                    }
                    questTasks.seenKeys.put(task.task(), seen);
                }
            }
        }
        return store;
    }

    private static final class Table<T> {
        private final List<T> values = new ArrayList<>();
        private final Object2IntOpenHashMap<T> indexes = new Object2IntOpenHashMap<>();

        private Table() {
            indexes.defaultReturnValue(-1);
        }

        private int indexOf(T value) {
            int index = indexes.getInt(value);
            if (index == -1) {
                index = values.size();
                values.add(value);
                indexes.put(value, index);
            }
            return index;
        }
    }

    private record Data(int format, List<ResourceLocation> ids, List<TeamData> teams) {}

    private record TeamData(UUID id, IntList completed, List<TaskData> tasks) {
        static final Codec<TeamData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        UUIDUtil.CODEC.fieldOf("id").forGetter(TeamData::id),
                        INDEXES.optionalFieldOf("completed", IntList.of()).forGetter(TeamData::completed),
                        TaskData.CODEC
                                .listOf()
                                .optionalFieldOf("tasks", List.of())
                                .forGetter(TeamData::tasks))
                .apply(instance, TeamData::new));
    }

    // keys is empty for tasks that aren't distinct.
    private record TaskData(int quest, String task, long count, IntList keys) {
        static final Codec<TaskData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.INT.fieldOf("quest").forGetter(TaskData::quest),
                        Codec.STRING.fieldOf("task").forGetter(TaskData::task),
                        Codec.LONG.fieldOf("count").forGetter(TaskData::count),
                        INDEXES.optionalFieldOf("keys", IntList.of()).forGetter(TaskData::keys))
                .apply(instance, TaskData::new));
    }
}
