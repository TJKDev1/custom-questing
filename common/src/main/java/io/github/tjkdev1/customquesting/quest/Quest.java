package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec2;
import org.jspecify.annotations.Nullable;

public record Quest(
        QuestText title,
        @Nullable QuestText subtitle,
        @Nullable ResourceLocation icon,
        Vec2 position,
        @Nullable String shape,
        float size,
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
    private static final Codec<Vec2> POSITION = Codec.FLOAT
            .listOf()
            .comapFlatMap(
                    xy -> xy.size() == 2
                            ? DataResult.success(new Vec2(xy.get(0), xy.get(1)))
                            : DataResult.error(() -> "Position must have x and y, not " + xy.size() + " numbers"),
                    position -> List.of(position.x, position.y));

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
                                Fields.optional("position", POSITION, Vec2.ZERO).forGetter(Quest::position),
                                Fields.optional("shape", Fields.KEY)
                                        .forGetter(quest -> Optional.ofNullable(quest.shape)),
                                Fields.optional("size", ExtraCodecs.POSITIVE_FLOAT, 1.0F)
                                        .forGetter(Quest::size),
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

    // Progress and claims are keyed by these ids, so a task and a reward can't share one either.
    private static DataResult<Quest> checkUniqueIds(Quest quest) {
        Set<String> seen = new HashSet<>();
        String tasks = findDuplicate("tasks", quest.tasks, seen);
        String duplicate = tasks != null ? tasks : findDuplicate("rewards", quest.rewards, seen);
        return duplicate == null ? DataResult.success(quest) : DataResult.error(() -> duplicate);
    }

    private static @Nullable String findDuplicate(String list, List<Entry<?>> entries, Set<String> seen) {
        for (int i = 0; i < entries.size(); i++) {
            String id = entries.get(i).id();
            if (!seen.add(id)) {
                return list + ": " + i + ": id: " + DecodeError.Reason.DUPLICATE_ID.message(id);
            }
        }
        return null;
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
