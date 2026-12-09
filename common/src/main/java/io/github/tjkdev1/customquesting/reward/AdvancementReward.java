package io.github.tjkdev1.customquesting.reward;

import io.github.tjkdev1.customquesting.CustomQuesting;
import io.github.tjkdev1.customquesting.quest.Fields;
import io.github.tjkdev1.customquesting.quest.RewardType;
import java.util.List;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public record AdvancementReward(ResourceLocation advancement) implements Reward {
    public static final RewardType<AdvancementReward> TYPE = new RewardType<>(
            ResourceLocation.fromNamespaceAndPath(CustomQuesting.MOD_ID, "advancement"),
            Fields.required("advancement", ResourceLocation.CODEC)
                    .xmap(AdvancementReward::new, AdvancementReward::advancement),
            false,
            List.of());

    private static final Logger LOGGER = LoggerFactory.getLogger(AdvancementReward.class);

    // Advancements reload with data packs, after quests may have loaded, so the id is checked when the reward is given.
    // Grants the remaining criteria, as /advancement grant does.
    @Override
    public void give(ServerPlayer player, ResourceLocation quest) {
        AdvancementHolder holder = player.server.getAdvancements().get(advancement);
        if (holder == null) {
            LOGGER.warn("Skipped an advancement reward of quest {}: advancement {} doesn't exist", quest, advancement);
            return;
        }
        PlayerAdvancements advancements = player.getAdvancements();
        for (String criterion : advancements.getOrStartProgress(holder).getRemainingCriteria()) {
            advancements.award(holder, criterion);
        }
    }
}
