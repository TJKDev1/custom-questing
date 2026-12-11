package io.github.tjkdev1.customquesting;

import io.github.tjkdev1.customquesting.compat.Integrations;
import io.github.tjkdev1.customquesting.network.CheckmarkClick;
import io.github.tjkdev1.customquesting.network.ClaimRequest;
import io.github.tjkdev1.customquesting.network.HandInRequest;
import io.github.tjkdev1.customquesting.network.OpenChapter;
import io.github.tjkdev1.customquesting.network.ProgressUpdate;
import io.github.tjkdev1.customquesting.network.QuestCompleted;
import io.github.tjkdev1.customquesting.network.ServerBoundPayloads;
import io.github.tjkdev1.customquesting.pack.QuestLoader;
import io.github.tjkdev1.customquesting.platform.Platform;
import io.github.tjkdev1.customquesting.progress.ProgressSync;
import io.github.tjkdev1.customquesting.progress.QuestStates;
import io.github.tjkdev1.customquesting.progress.RewardClaims;
import io.github.tjkdev1.customquesting.quest.QuestIndex;
import io.github.tjkdev1.customquesting.quest.RewardType;
import io.github.tjkdev1.customquesting.quest.TaskType;
import io.github.tjkdev1.customquesting.quest.TypeRegistry;
import io.github.tjkdev1.customquesting.reward.AdvancementReward;
import io.github.tjkdev1.customquesting.reward.ChoiceReward;
import io.github.tjkdev1.customquesting.reward.CommandReward;
import io.github.tjkdev1.customquesting.reward.EffectReward;
import io.github.tjkdev1.customquesting.reward.ItemReward;
import io.github.tjkdev1.customquesting.reward.LootTableReward;
import io.github.tjkdev1.customquesting.reward.RandomReward;
import io.github.tjkdev1.customquesting.reward.XpReward;
import io.github.tjkdev1.customquesting.task.CheckmarkTask;
import io.github.tjkdev1.customquesting.task.ItemTask;
import io.github.tjkdev1.customquesting.task.Submissions;
import io.github.tjkdev1.customquesting.task.XpTask;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CustomQuesting {
    public static final String MOD_ID = "customquesting";
    public static final ResourceLocation QUEST_COMPLETED_SOUND =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "quest.completed");
    public static final ResourceLocation REWARDS_READY_SOUND =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "quest.rewards_ready");
    // Registered whatever the book file says, so a world keeps its copies when book_item is turned off. Using one
    // opens the book only while book_item is on.
    public static final ResourceLocation BOOK_ITEM = ResourceLocation.fromNamespaceAndPath(MOD_ID, "quest_book");

    private static final Logger LOGGER = LoggerFactory.getLogger(CustomQuesting.class);

    private static @Nullable QuestLoader loader;

    private CustomQuesting() {}

    public static void init(QuestLoader loader) {
        CustomQuesting.loader = loader;
        Platform platform = Platform.CURRENT;
        platform.registerSoundEvent(QUEST_COMPLETED_SOUND);
        platform.registerSoundEvent(REWARDS_READY_SOUND);
        platform.registerClientBound(QuestCompleted.TYPE, QuestCompleted.STREAM_CODEC);
        platform.registerItem(BOOK_ITEM, () -> new Item(new Item.Properties().stacksTo(1)));
        LOGGER.info(
                "Custom Questing loaded on {} with integrations for {}",
                platform.loaderName(),
                Integrations.load(platform.modVersions(), platform::compareVersions));
        ServerBoundPayloads.register(
                ClaimRequest.TYPE,
                ClaimRequest.STREAM_CODEC,
                (payload, player) ->
                        new RewardClaims(player.server, loader::index).claim(player, payload.quest(), payload.picks()));
        ServerBoundPayloads.register(CheckmarkClick.TYPE, CheckmarkClick.STREAM_CODEC, (payload, player) -> {
            QuestStates states = QuestStates.of(player.server, loader.index());
            CheckmarkTask.click(player, loader.index(), states, payload.quest(), payload.task());
        });
        platform.registerClientBound(ProgressUpdate.TYPE, ProgressUpdate.STREAM_CODEC);
        ServerBoundPayloads.register(OpenChapter.TYPE, OpenChapter.STREAM_CODEC, ProgressSync::opened);
        ServerBoundPayloads.register(HandInRequest.TYPE, HandInRequest.STREAM_CODEC, (payload, player) -> {
            QuestStates states = QuestStates.of(player.server, loader.index());
            Submissions.handIn(player, loader.index(), states, payload.quest(), payload.task());
        });
    }

    // For integrations, which can't reach the loader module's QuestLoader.
    public static QuestIndex index() {
        if (loader == null) {
            throw new IllegalStateException("Custom Questing hasn't initialized");
        }
        return loader.index();
    }

    public static TypeRegistry<TaskType<?>> taskTypes() {
        TypeRegistry<TaskType<?>> types = new TypeRegistry<>();
        types.register(CheckmarkTask.TYPE);
        types.register(ItemTask.TYPE);
        types.register(XpTask.TYPE);
        return types;
    }

    public static TypeRegistry<RewardType<?>> rewardTypes() {
        TypeRegistry<RewardType<?>> types = new TypeRegistry<>();
        types.register(ItemReward.TYPE);
        types.register(XpReward.TYPE);
        types.register(LootTableReward.TYPE);
        types.register(CommandReward.TYPE);
        types.register(AdvancementReward.TYPE);
        types.register(EffectReward.TYPE);
        types.register(ChoiceReward.ID, ChoiceReward::type);
        types.register(RandomReward.ID, RandomReward::type);
        return types;
    }
}
