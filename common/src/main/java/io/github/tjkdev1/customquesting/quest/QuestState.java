package io.github.tjkdev1.customquesting.quest;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum QuestState implements StringRepresentable {
    LOCKED("locked"),
    AVAILABLE("available"),
    IN_PROGRESS("in_progress"),
    UNCLAIMED("unclaimed"),
    COMPLETE("complete"),
    // Shown only to operators, for a quest the loader skipped. See docs/FORMAT.md#bad-data.
    ERROR("error");

    public static final Codec<QuestState> CODEC = StringRepresentable.fromEnum(QuestState::values);

    private final String name;

    QuestState(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
