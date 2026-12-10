package io.github.tjkdev1.customquesting.progress;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JavaOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.progress.TeamProgress.QuestTasks;
import io.github.tjkdev1.customquesting.quest.Entry;
import io.github.tjkdev1.customquesting.quest.Quest;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Every team's progress, every player's reward claims and last known team, saved with the overworld
// as data/customquesting_progress.dat.
//
// The file lists each quest id, key and reward once, in the ids and rewards tables, and teams and players refer to
// them by index in int arrays. The main thread encodes the save, and for 500 teams that each completed 10,000 quests,
// writing one string per entry took about three times as long as indexes and made a file twice the size. The file
// uses lists, not maps keyed by id, because DFU's map codec decodes into an array map, which takes quadratic time.
public final class ProgressStore extends SavedData {
    public static final String NAME = "customquesting_progress";
    private static final Logger LOGGER = LoggerFactory.getLogger(ProgressStore.class);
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
                    RewardData.CODEC
                            .listOf()
                            .optionalFieldOf("rewards", List.of())
                            .forGetter(Data::rewards),
                    TeamData.CODEC.listOf().optionalFieldOf("teams", List.of()).forGetter(Data::teams),
                    ClaimData.CODEC
                            .listOf()
                            .optionalFieldOf("claims", List.of())
                            .forGetter(Data::claims),
                    LastTeamData.CODEC
                            .listOf()
                            .optionalFieldOf("last_teams", List.of())
                            .forGetter(Data::lastTeams),
                    FingerprintData.CODEC
                            .listOf()
                            .optionalFieldOf("fingerprints", List.of())
                            .forGetter(Data::fingerprints))
            .apply(instance, Data::new));
    // The fields that set a task's target: count, and the amount, levels and value of fluid, energy, xp and stat tasks.
    private static final Set<String> TARGET_FIELDS = Set.of("count", "amount", "levels", "value");

    private final Object2ObjectOpenHashMap<UUID, TeamProgress> teams = new Object2ObjectOpenHashMap<>();
    private final Object2ObjectOpenHashMap<UUID, PlayerClaims> claims = new Object2ObjectOpenHashMap<>();
    // The team each player was last seen in, so that a player keeps their team's progress if the team mod goes away.
    private final Object2ObjectOpenHashMap<UUID, UUID> lastTeams = new Object2ObjectOpenHashMap<>();
    // Each task's fingerprint, by quest id and task id, as of the last book the progress was migrated to.
    private final Object2ObjectOpenHashMap<ResourceLocation, Object2IntOpenHashMap<String>> fingerprints =
            new Object2ObjectOpenHashMap<>();
    // Not saved.
    private @Nullable QuestIndex migrated;
    // Not saved. The server's, once get has seen the server. A filter that names a data pack registry entry, such as an
    // enchantment, encodes only through them.
    private HolderLookup.Provider registries = HolderLookup.Provider.create(Stream.empty());
    // Not saved. The frontier each online player's tasks were started from, which a team change, merge or book update
    // can leave behind the team's current one.
    final Object2ObjectOpenHashMap<UUID, QuestStates.Frontier> started = new Object2ObjectOpenHashMap<>();

    public ProgressStore() {}

    public static ProgressStore get(MinecraftServer server) {
        ProgressStore store = get(server.overworld().getDataStorage(), file(server));
        store.registries = server.registryAccess();
        return store;
    }

    // file is where storage keeps the store, which DimensionDataStorage doesn't tell us.
    public static ProgressStore get(DimensionDataStorage storage, Path file) {
        // Vanilla's DataFixTypes would run Minecraft's data fixers on our tag. Both loaders accept null and skip
        // them: NeoForge patches DimensionDataStorage, and Fabric API's PersistentStateManagerMixin does the same.
        return storage.computeIfAbsent(new Factory<>(() -> create(file), (tag, registries) -> load(tag), null), NAME);
    }

    public static Path file(MinecraftServer server) {
        return DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT))
                .resolve("data")
                .resolve(NAME + ".dat");
    }

    static Path backupFile(Path file) {
        return file.resolveSibling(file.getFileName() + ".bak");
    }

    // DimensionDataStorage calls this when the file is missing, and also when reading it failed, after logging why.
    // Starting empty in the second case would save over the players' progress, so it throws instead, every time the
    // store is asked for, until someone fixes or replaces the file.
    static ProgressStore create(Path file) {
        if (Files.exists(file)) {
            throw new IllegalStateException("Couldn't read quest progress from " + file
                    + "; the reason is logged above. Fix the file or replace it with "
                    + backupFile(file).getFileName()
                    + ". Until then, progress isn't loaded or saved, so the file stays as it is.");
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

    public PlayerClaims claims(UUID player) {
        PlayerClaims playerClaims = claims.get(player);
        if (playerClaims == null) {
            playerClaims = new PlayerClaims(this);
            claims.put(player, playerClaims);
        }
        return playerClaims;
    }

    public Optional<UUID> lastTeam(UUID player) {
        return Optional.ofNullable(lastTeams.get(player));
    }

    // The team whose progress the player works on: the one they were last seen in, or their team of one.
    UUID teamOf(UUID player) {
        return lastTeams.getOrDefault(player, player);
    }

    // The player works on the team's progress from now on. The progress of the team they were in stays with it.
    public void join(UUID player, UUID team) {
        if (!team.equals(lastTeams.put(player, team))) {
            setDirty();
        }
    }

    // The player starts a team of one, whose id is the player's, with a copy of the team's progress. It replaces the
    // progress the player's team of one had before they joined.
    public void leave(UUID player, UUID team) {
        if (team.equals(player)) {
            throw new IllegalArgumentException("Player " + player + " can't leave their own team of one");
        }
        TeamProgress copy = new TeamProgress(this);
        TeamProgress left = teams.get(team);
        if (left != null) {
            copy.merge(left);
        }
        teams.put(player, copy);
        lastTeams.put(player, player);
        setDirty();
    }

    // Moves from's progress into into's, taking the higher count of each task. The from team no longer exists.
    public void merge(UUID from, UUID into) {
        if (from.equals(into)) {
            throw new IllegalArgumentException("Team " + from + " can't merge with itself");
        }
        TeamProgress merged = teams.remove(from);
        if (merged != null) {
            team(into).merge(merged);
            setDirty();
        }
    }

    // Moves progress and claims under each quest's previous_ids to its id, and drops the counts of each task whose
    // fingerprint changed. Progress under ids that left the book stays, unused, in case they come back. It runs when
    // progress is first used with a new index, not on load: the store lives with the overworld, which doesn't exist
    // yet at the first data pack load. Returns false if the progress was already migrated to the index.
    public boolean migrate(QuestIndex index) {
        if (index == migrated) {
            return false;
        }
        migrated = index;
        RegistryOps<Object> ops = registries.createSerializationContext(JavaOps.INSTANCE);
        for (int quest = 0; quest < index.size(); quest++) {
            ResourceLocation id = index.id(quest);
            Quest definition = index.quest(quest);
            for (ResourceLocation previous : definition.previousIds()) {
                // An id still in the book belongs to another quest now.
                if (index.indexOf(previous) < 0) {
                    move(previous, id, definition);
                }
            }
            for (Entry<?> task : definition.tasks()) {
                int fingerprint = fingerprint(task, ops);
                Object2IntOpenHashMap<String> known =
                        fingerprints.computeIfAbsent(id, unused -> new Object2IntOpenHashMap<>(2));
                if (known.containsKey(task.id()) && known.getInt(task.id()) == fingerprint) {
                    continue;
                }
                if (known.containsKey(task.id())) {
                    for (TeamProgress team : teams.values()) {
                        team.resetTask(id, task.id());
                    }
                }
                known.put(task.id(), fingerprint);
                setDirty();
            }
        }
        return true;
    }

    boolean isMigratedTo(QuestIndex index) {
        return index == migrated;
    }

    private void move(ResourceLocation from, ResourceLocation to, Quest definition) {
        Object2IntOpenHashMap<String> moved = fingerprints.remove(from);
        if (moved != null) {
            fingerprints.putIfAbsent(to, moved);
            setDirty();
        }
        for (TeamProgress team : teams.values()) {
            team.move(from, to);
        }
        for (PlayerClaims player : claims.values()) {
            for (Entry<?> reward : definition.rewards()) {
                for (RewardKey key : RewardKey.of(from, reward)) {
                    if (player.claimed.remove(key)) {
                        player.claimed.add(new RewardKey(to, key.reward()));
                        setDirty();
                    }
                }
            }
        }
    }

    // The task's type and fields, without its target. Map, List, String and number hash codes are specified by their
    // classes and ignore key order, so a task keeps its fingerprint across runs.
    static <V> int fingerprint(Entry<V> task, RegistryOps<Object> ops) {
        Map<?, ?> fields = new HashMap<>((Map<?, ?>)
                task.type().codec().codec().encodeStart(ops, task.value()).getOrThrow());
        fields.keySet().removeAll(TARGET_FIELDS);
        return 31 * task.type().id().hashCode() + fields.hashCode();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return (CompoundTag) CODEC.encodeStart(NbtOps.INSTANCE, toData()).getOrThrow();
    }

    // SavedData.save writes the file only if the store is dirty. The backup runs where the write runs, right before
    // it, so a write still queued on NeoForge's IO worker is never copied half-written.
    @Override
    public void save(File file, HolderLookup.Provider registries) {
        if (isDirty()) {
            Path path = file.toPath();
            Platform.CURRENT.runAfterSavedDataWrites(() -> backUp(path));
        }
        super.save(file, registries);
    }

    // Vanilla, which Fabric runs, writes the file in place, so a failed write can leave it cut short. Only a file that
    // reads as NBT is copied. The copy goes to a synced temporary file that then replaces the backup in one move, so
    // the backup always holds a whole earlier save. Nothing is thrown: on NeoForge it would stop the IO worker's chain.
    static void backUp(Path file) {
        if (!Files.exists(file)) {
            return;
        }
        Path backup = backupFile(file);
        try {
            byte[] bytes = Files.readAllBytes(file);
            NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap());
            Path temporary =
                    Files.createTempFile(file.getParent(), backup.getFileName().toString(), ".tmp");
            try {
                try (FileOutputStream out = new FileOutputStream(temporary.toFile())) {
                    out.write(bytes);
                    out.getFD().sync();
                }
                Files.move(temporary, backup, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.error("Couldn't back up {} to {}; the previous backup is kept", file, backup, e);
        }
    }

    private Data toData() {
        Table<ResourceLocation> ids = new Table<>();
        Table<RewardKey> rewards = new Table<>();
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
        List<ClaimData> claimData = new ArrayList<>(claims.size());
        for (Map.Entry<UUID, PlayerClaims> player : claims.entrySet()) {
            IntList claimed = new IntArrayList(player.getValue().claimed.size());
            for (RewardKey reward : player.getValue().claimed) {
                claimed.add(rewards.indexOf(reward));
            }
            claimData.add(new ClaimData(player.getKey(), claimed));
        }
        List<RewardData> rewardData = new ArrayList<>(rewards.values.size());
        for (RewardKey reward : rewards.values) {
            rewardData.add(new RewardData(ids.indexOf(reward.quest()), reward.reward()));
        }
        List<LastTeamData> lastTeamData = new ArrayList<>(lastTeams.size());
        for (Map.Entry<UUID, UUID> player : lastTeams.entrySet()) {
            lastTeamData.add(new LastTeamData(player.getKey(), player.getValue()));
        }
        List<FingerprintData> fingerprintData = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Object2IntOpenHashMap<String>> quest : fingerprints.entrySet()) {
            int questIndex = ids.indexOf(quest.getKey());
            for (Object2IntMap.Entry<String> task : quest.getValue().object2IntEntrySet()) {
                fingerprintData.add(new FingerprintData(questIndex, task.getKey(), task.getIntValue()));
            }
        }
        return new Data(FORMAT, ids.values, rewardData, teamData, claimData, lastTeamData, fingerprintData);
    }

    // Every team gets its ids from the table, so a quest's id takes memory once, not once per team.
    private static ProgressStore fromData(Data data) {
        List<ResourceLocation> ids = data.ids();
        List<RewardKey> rewards = new ArrayList<>(data.rewards().size());
        for (RewardData reward : data.rewards()) {
            rewards.add(new RewardKey(entry(ids, reward.quest(), "ids"), reward.reward()));
        }
        ProgressStore store = new ProgressStore();
        for (TeamData teamData : data.teams()) {
            if (store.teams.containsKey(teamData.id())) {
                throw new IllegalStateException("Quest progress lists team " + teamData.id() + " twice");
            }
            TeamProgress team = store.team(teamData.id());
            team.completed.addAll(entries(ids, teamData.completed(), "ids"));
            for (TaskData task : teamData.tasks()) {
                QuestTasks questTasks = team.questTasks(entry(ids, task.quest(), "ids"));
                questTasks.counts.put(task.task(), task.count());
                if (!task.keys().isEmpty()) {
                    questTasks.seenKeys.put(task.task(), new ObjectOpenHashSet<>(entries(ids, task.keys(), "ids")));
                }
            }
        }
        for (ClaimData claimData : data.claims()) {
            if (store.claims.containsKey(claimData.player())) {
                throw new IllegalStateException(
                        "Quest progress lists the claims of player " + claimData.player() + " twice");
            }
            PlayerClaims playerClaims = store.claims(claimData.player());
            playerClaims.claimed.addAll(entries(rewards, claimData.rewards(), "rewards"));
        }
        for (LastTeamData lastTeam : data.lastTeams()) {
            if (store.lastTeams.put(lastTeam.player(), lastTeam.team()) != null) {
                throw new IllegalStateException(
                        "Quest progress lists the last team of player " + lastTeam.player() + " twice");
            }
        }
        for (FingerprintData fingerprint : data.fingerprints()) {
            store.fingerprints
                    .computeIfAbsent(entry(ids, fingerprint.quest(), "ids"), unused -> new Object2IntOpenHashMap<>(2))
                    .put(fingerprint.task(), fingerprint.fingerprint());
        }
        return store;
    }

    // Adding these to a hash set all at once sizes the set first. Added one by one, in the order of the set they were
    // saved from, they cluster while the set grows: loading 100 teams that each completed 10,000 quests took 2.6 s
    // instead of 58 ms.
    private static <T> List<T> entries(List<T> table, IntList indexes, String name) {
        List<T> entries = new ArrayList<>(indexes.size());
        for (int i = 0; i < indexes.size(); i++) {
            entries.add(entry(table, indexes.getInt(i), name));
        }
        return entries;
    }

    private static <T> T entry(List<T> table, int index, String name) {
        if (index < 0 || index >= table.size()) {
            throw new IllegalStateException("Quest progress refers to entry " + index + " of " + name + ", which has "
                    + table.size() + " entries");
        }
        return table.get(index);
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

    private record Data(
            int format,
            List<ResourceLocation> ids,
            List<RewardData> rewards,
            List<TeamData> teams,
            List<ClaimData> claims,
            List<LastTeamData> lastTeams,
            List<FingerprintData> fingerprints) {}

    private record RewardData(int quest, String reward) {
        static final Codec<RewardData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.INT.fieldOf("quest").forGetter(RewardData::quest),
                        Codec.STRING.fieldOf("reward").forGetter(RewardData::reward))
                .apply(instance, RewardData::new));
    }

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

    private record ClaimData(UUID player, IntList rewards) {
        static final Codec<ClaimData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        UUIDUtil.CODEC.fieldOf("player").forGetter(ClaimData::player),
                        INDEXES.fieldOf("rewards").forGetter(ClaimData::rewards))
                .apply(instance, ClaimData::new));
    }

    private record FingerprintData(int quest, String task, int fingerprint) {
        static final Codec<FingerprintData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.INT.fieldOf("quest").forGetter(FingerprintData::quest),
                        Codec.STRING.fieldOf("task").forGetter(FingerprintData::task),
                        Codec.INT.fieldOf("fingerprint").forGetter(FingerprintData::fingerprint))
                .apply(instance, FingerprintData::new));
    }

    private record LastTeamData(UUID player, UUID team) {
        static final Codec<LastTeamData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        UUIDUtil.CODEC.fieldOf("player").forGetter(LastTeamData::player),
                        UUIDUtil.CODEC.fieldOf("team").forGetter(LastTeamData::team))
                .apply(instance, LastTeamData::new));
    }
}
