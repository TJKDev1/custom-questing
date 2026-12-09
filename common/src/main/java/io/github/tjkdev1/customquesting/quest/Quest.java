package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import io.github.tjkdev1.customquesting.reward.RandomReward;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

public record Quest(
        QuestText title,
        @Nullable QuestText subtitle,
        @Nullable ResourceLocation icon,
        Position position,
        @Nullable String shape,
        double size,
        Dependencies dependencies,
        Visibility visibility,
        @Nullable QuestText description,
        TasksRequired tasksRequired,
        List<Entry<?>> tasks,
        List<Entry<?>> rewards,
        boolean optional,
        @Nullable Claim claim,
        List<ResourceLocation> previousIds,
        @Nullable String notes) {
    // Doubles, not floats, read a JSON number as JavaScript does, so the canonical writer gives it back unchanged.
    private static final Codec<Double> POSITIVE_DOUBLE = Codec.DOUBLE.validate(
            size -> size > 0 ? DataResult.success(size) : DataResult.error(() -> "Value must be positive: " + size));

    // A quest file has no experimental field of its own, so the book's flag reaches the codec here.
    public static Codec<Quest> codec(
            TypeRegistry<TaskType<?>> taskTypes, TypeRegistry<RewardType<?>> rewardTypes, boolean experimental) {
        return Fields.validate(
                RecordCodecBuilder.create(instance -> instance.group(
                                Fields.required("title", QuestText.CODEC).forGetter(Quest::title),
                                Fields.optional("subtitle", QuestText.CODEC)
                                        .forGetter(quest -> Optional.ofNullable(quest.subtitle)),
                                Fields.optional("icon", ResourceLocation.CODEC)
                                        .forGetter(quest -> Optional.ofNullable(quest.icon)),
                                Fields.optional("position", Position.CODEC, Position.ORIGIN)
                                        .forGetter(Quest::position),
                                Fields.optional("shape", Fields.KEY)
                                        .forGetter(quest -> Optional.ofNullable(quest.shape)),
                                Fields.optional("size", POSITIVE_DOUBLE, 1.0).forGetter(Quest::size),
                                Fields.optional("dependencies", Dependencies.CODEC, new Dependencies.All(List.of()))
                                        .forGetter(Quest::dependencies),
                                Fields.optional("visibility", Visibility.CODEC, Visibility.VISIBLE)
                                        .forGetter(Quest::visibility),
                                Fields.optional("description", QuestText.CODEC)
                                        .forGetter(quest -> Optional.ofNullable(quest.description)),
                                Fields.optional("tasks_required", TasksRequired.CODEC, TasksRequired.ALL)
                                        .forGetter(Quest::tasksRequired),
                                Fields.optional("tasks", taskTypes.entries(experimental), List.of())
                                        .forGetter(Quest::tasks),
                                Fields.optional("rewards", rewardTypes.entries(experimental), List.of())
                                        .forGetter(Quest::rewards),
                                Fields.optional("optional", Codec.BOOL, false).forGetter(Quest::optional),
                                Fields.optional("claim", Claim.CODEC)
                                        .forGetter(quest -> Optional.ofNullable(quest.claim)),
                                Fields.optional("previous_ids", Fields.questIds(), List.of())
                                        .forGetter(Quest::previousIds),
                                Fields.optional("notes", Codec.STRING)
                                        .forGetter(quest -> Optional.ofNullable(quest.notes)))
                        .apply(
                                instance,
                                (title,
                                        subtitle,
                                        icon,
                                        position,
                                        shape,
                                        size,
                                        dependencies,
                                        visibility,
                                        description,
                                        tasksRequired,
                                        tasks,
                                        rewards,
                                        optional,
                                        claim,
                                        previousIds,
                                        notes) -> new Quest(
                                        title,
                                        subtitle.orElse(null),
                                        icon.orElse(null),
                                        position,
                                        shape.orElse(null),
                                        size,
                                        dependencies,
                                        visibility,
                                        description.orElse(null),
                                        tasksRequired,
                                        tasks,
                                        rewards,
                                        optional,
                                        claim.orElse(null),
                                        previousIds,
                                        notes.orElse(null)))),
                Quest::checkUniqueIds);
    }

    // Notes are for authors, so players never receive them.
    public Quest withoutNotes() {
        return new Quest(
                title,
                subtitle,
                icon,
                position,
                shape,
                size,
                dependencies,
                visibility,
                description,
                tasksRequired,
                tasks,
                rewards,
                optional,
                claim,
                previousIds,
                null);
    }

    // Progress and claims are keyed by these ids, so a task and a reward can't share one either. The rewards inside
    // choice and random rewards share the quest's ids too.
    private static DataResult<Quest> checkUniqueIds(Quest quest) {
        Set<String> seen = new HashSet<>();
        String tasks = findDuplicate("tasks", quest.tasks, seen);
        String duplicate = tasks != null ? tasks : findDuplicate("rewards", quest.rewards, seen);
        return duplicate == null ? DataResult.success(quest) : DataResult.error(() -> duplicate);
    }

    private static @Nullable String findDuplicate(String list, List<Entry<?>> entries, Set<String> seen) {
        for (int i = 0; i < entries.size(); i++) {
            String duplicate = findDuplicate(list + ": " + i, entries.get(i), seen);
            if (duplicate != null) {
                return duplicate;
            }
        }
        return null;
    }

    private static @Nullable String findDuplicate(String path, Entry<?> entry, Set<String> seen) {
        if (!seen.add(entry.id())) {
            return path + ": id: " + DecodeError.Reason.DUPLICATE_ID.message(entry.id());
        }
        return switch (entry.value()) {
            case ChoiceReward choice -> findDuplicate(path + ": rewards", choice.rewards(), seen);
            case RandomReward random -> {
                for (int i = 0; i < random.rewards().size(); i++) {
                    String duplicate = findDuplicate(
                            path + ": rewards: " + i + ": reward",
                            random.rewards().get(i).reward(),
                            seen);
                    if (duplicate != null) {
                        yield duplicate;
                    }
                }
                yield null;
            }
            default -> null;
        };
    }

    // Vec2 has no equals(Object), so it can't serve as a record field or a codec default.
    public record Position(double x, double y) {
        public static final Position ORIGIN = new Position(0, 0);
        public static final Codec<Position> CODEC = Codec.DOUBLE
                .listOf()
                .comapFlatMap(
                        xy -> xy.size() == 2
                                ? DataResult.success(new Position(xy.get(0), xy.get(1)))
                                : DataResult.error(() -> "Position must have x and y, not " + xy.size() + " numbers"),
                        position -> List.of(position.x, position.y));
    }

    public enum TasksRequired implements StringRepresentable {
        ALL("all"),
        ANY("any");

        static final Codec<TasksRequired> CODEC = StringRepresentable.fromEnum(TasksRequired::values);

        private final String name;

        TasksRequired(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
