package io.github.tjkdev1.customquesting.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.ItemFilter;
import io.github.tjkdev1.customquesting.quest.SubmissionTask;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.resource.ResourceType;
import java.util.HashSet;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;

public final class ItemTask {
    // Writes a store in the minecraft namespace without it, as in "inventory", so that saving a quest gives back the
    // canonical file.
    private static final Codec<ResourceLocation> STORE = Codec.STRING.comapFlatMap(
            ResourceLocation::read, id -> id.getNamespace().equals("minecraft") ? id.getPath() : id.toString());
    private static final Codec<List<ResourceLocation>> STORES = ExtraCodecs.nonEmptyList(STORE.listOf())
            .validate(stores -> new HashSet<>(stores).size() == stores.size()
                    ? DataResult.success(stores)
                    : DataResult.error(() -> "List a store once: " + stores));
    public static final TaskType<SubmissionTask<ItemFilter>> TYPE = new TaskType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "item"),
            SubmissionTask.codec(
                    ResourceType.ITEM.filter(),
                    Fields.optional("count", Fields.POSITIVE_INT, 1),
                    Fields.optional("from", STORES, List.of(ResourceType.INVENTORY))),
            new TaskShape.Submission<>(ResourceType.ITEM),
            false,
            List.of());

    private ItemTask() {}
}
