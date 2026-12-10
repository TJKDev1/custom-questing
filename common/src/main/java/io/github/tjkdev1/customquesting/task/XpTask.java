package io.github.tjkdev1.customquesting.task;

import com.mojang.serialization.MapCodec;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.resource.ResourceType;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;

// Has no from field: levels have one store.
public final class XpTask {
    public static final TaskType<SubmissionTask<Unit>> TYPE = new TaskType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "xp"),
            SubmissionTask.codec(
                    ResourceType.XP.filter(),
                    Fields.required("levels", Fields.POSITIVE_INT),
                    MapCodec.unit(List.of(ResourceType.LEVELS))),
            new TaskShape.Submission<>(ResourceType.XP),
            false,
            List.of());

    private XpTask() {}
}
